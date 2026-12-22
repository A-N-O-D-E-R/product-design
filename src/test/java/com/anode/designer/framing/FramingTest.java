package com.anode.designer.framing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.anode.designer.FakeAtlassian;
import com.anode.designer.TestApp;
import com.anode.designer.project.Project;
import com.anode.designer.project.ProjectRepository;
import com.anode.designer.token.TokenService;
import com.anode.designer.token.Tool;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The round engine against a fake AgentForge whose replies each test queues. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestApp.class)
class FramingTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        TestApp.properties(registry);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    ProjectRepository projects;
    @Autowired
    TokenService tokens;

    static final JsonMapper JSON = JsonMapper.builder().build();
    long projectId;

    static RequestPostProcessor as(String sub) {
        return jwt().jwt(j -> j.subject(sub).claim("preferred_username", sub).claim("name", "User " + sub)
                .claim("realm_access", Map.of("roles", List.of()))).authorities(List.of());
    }

    /** The agent's text: some prose, then the fenced JSON block. */
    static String reply(String json) {
        return "Voici la suite.\n\n```json\n" + json + "\n```";
    }

    static final String TWO_QUESTIONS = """
            {"intro":"Point de départ.","questions":[
             {"id":"q1","title":"Pour qui ?","category":"functional","multiple":false,"options":[{"label":"Fournisseurs","recommended":true},{"label":"Acheteurs"}]},
             {"id":"q2","title":"Quels canaux ?","category":"technical","multiple":true,"options":[{"label":"Web"},{"label":"Mobile"},{"label":"API"}]}]}""";

    static final String ONE_QUESTION = """
            {"questions":[{"id":"q1","title":"Qui valide ?","category":"functional","options":[{"label":"Les achats","recommended":true},{"label":"Personne"}]}]}""";

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from project").update();
        jdbc.sql("delete from atlassian_token").update();
        FakeAtlassian.reset();
        TestApp.AGENT_REPLIES.clear();
        TestApp.AGENT_RUNS.clear();
        Project p = new Project();
        p.setName("Portail fournisseurs");
        p.setDescription("Portail où les fournisseurs s'inscrivent.");
        p.setKind(Project.Kind.LINKED);
        p.setJiraProjectKey("PF");
        p.setConfluenceSpaceKey("PF");
        p.setConfluenceSpaceId("s1");
        p.setCreatedBySub("u1");
        p.setCreatedByName("User u1");
        p.setCreatedAt(Instant.now());
        p.addPage("p1", "Vision", "http://wiki/p1");
        projectId = projects.save(p).getId();
        FakeAtlassian.ACCEPTED.add("u1@x.fr:tok");
        tokens.save("u1", Tool.CONFLUENCE, "u1@x.fr", "tok");
    }

    String base() {
        return "/api/projects/" + projectId + "/framing";
    }

    ResultActions post(String user, String path) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(base() + path).with(as(user)));
    }

    ResultActions post(String user, String path, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(base() + path).with(as(user))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    JsonNode state(ResultActions result) throws Exception {
        return JSON.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    long decisionId(JsonNode state, String title) {
        for (JsonNode d : state.path("decisions")) {
            if (d.path("title").asString().equals(title)) {
                return d.path("id").asLong();
            }
        }
        throw new AssertionError("no decision " + title + " in " + state);
    }

    String answerOne(JsonNode state) {
        return "{\"answers\":[{\"questionId\":\"q1\",\"choices\":[0],\"other\":\"\"}]}";
    }

    @Test
    void aWholeFramingFromMappingToWriting() throws Exception {
        JsonNode s = state(mvc.perform(get(base()).with(as("u1"))));
        assertThat(s.path("phase").asString()).isEqualTo("MAPPING");
        assertThat(s.path("mappingStarted").asBoolean()).isFalse();

        // Mapping: one round of questions, then the proposed Map.
        TestApp.AGENT_REPLIES.add(reply(TWO_QUESTIONS));
        s = state(post("u1", "/mapping"));
        assertThat(s.path("current").path("kind").asString()).isEqualTo("MAPPING");
        assertThat(s.path("current").path("status").asString()).isEqualTo("OPEN");
        assertThat(s.path("current").path("reply").path("questions").size()).isEqualTo(2);
        assertThat(s.path("lock").path("mine").asBoolean()).isTrue();
        TestApp.AgentRun first = TestApp.AGENT_RUNS.getFirst();
        assertThat(first.agent()).isEqualTo("designer-framing");
        assertThat(first.user()).isEqualTo("u1");
        assertThat(first.instructions()).contains("## Cartographie", "## Format de la réponse").doesNotContain("<!--");
        assertThat(first.message()).contains("Portail fournisseurs (projet lié)", "Portail où les fournisseurs s'inscrivent.", "Commence la cartographie.");

        long roundId = s.path("current").path("id").asLong();
        post("u1", "/rounds/" + roundId + "/answers", "{\"answers\":[{\"questionId\":\"q1\",\"choices\":[0]}]}").andExpect(status().isBadRequest());
        TestApp.AGENT_REPLIES.add(reply("""
                {"intro":"Carte proposée.","map":{"destination":"Specs et backlog de la V1","notes":"Pas de paiement",
                 "decisions":[{"ref":"d1","title":"Utilisateurs","type":"grilling","question":"Qui utilise le portail ?","blockedBy":[]},
                              {"ref":"d2","title":"Signature","type":"research","question":"Quelle signature électronique ?","blockedBy":[]},
                              {"ref":"d3","title":"Accès SI","type":"task","question":"Obtenir l'accès à l'API achats","blockedBy":["d1"]},
                              {"ref":"d4","title":"Écran de suivi","type":"prototype","question":"À quoi ressemble le suivi ?","blockedBy":["d1"]},
                              {"ref":"d5","title":"Rejetée","type":"grilling","question":"?","blockedBy":[]}],
                 "fog":["Litiges","Notifications"],"outOfScope":[{"text":"Paiement en ligne","reason":"hors V1"}]}}"""));
        s = state(post("u1", "/rounds/" + roundId + "/answers",
                "{\"answers\":[{\"questionId\":\"q1\",\"choices\":[0]},{\"questionId\":\"q2\",\"choices\":[0,2],\"other\":\"et un export\"}]}"));
        assertThat(TestApp.AGENT_RUNS.get(1).message()).contains("• Pour qui ? → Fournisseurs", "• Quels canaux ? → Web ; API ; autre : et un export");
        assertThat(s.path("current").path("status").asString()).isEqualTo("PROPOSED");
        assertThat(s.path("current").path("reply").path("map").path("decisions").size()).isEqualTo(5);

        s = state(post("u1", "/map/validate", "{\"decisions\":[\"d1\",\"d2\",\"d3\",\"d4\"],\"fog\":[0,1],\"outOfScope\":[0]}"));
        assertThat(s.path("phase").asString()).isEqualTo("RESOLVING");
        assertThat(s.path("destination").asString()).isEqualTo("Specs et backlog de la V1");
        assertThat(s.path("decisions").size()).isEqualTo(4);
        assertThat(s.path("fog").size()).isEqualTo(2);
        assertThat(s.path("outOfScope").get(0).path("text").asString()).isEqualTo("Paiement en ligne");
        assertThat(s.path("lock").isNull()).isTrue();
        long d1 = decisionId(s, "Utilisateurs"), d2 = decisionId(s, "Signature"), d3 = decisionId(s, "Accès SI"), d4 = decisionId(s, "Écran de suivi");
        assertThat(s.path("frontier").toString()).isEqualTo("[" + d1 + "," + d2 + "]");

        // A blocked decision cannot be taken.
        post("u1", "/decisions/" + d3 + "/claim").andExpect(status().isConflict());

        // Grilling: a round, then a Summary with a Map update and a glossary term.
        TestApp.AGENT_REPLIES.add(reply(ONE_QUESTION));
        s = state(post("u1", "/decisions/" + d1 + "/claim"));
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("## Décision en cours : #" + d1 + " Utilisateurs (grilling)", "## Brouillard", "- Litiges");
        TestApp.AGENT_REPLIES.add(reply("""
                {"summary":"Le portail sert les fournisseurs ; les achats valident.","glossary":[{"term":"Fournisseur","definition":"Entreprise qui vend aux achats."}],
                 "mapUpdate":{"decisions":[{"ref":"n1","title":"Relances","type":"grilling","question":"Comment relancer ?","blockedBy":["#%d"]}],
                 "outOfScope":[],"fogCleared":["Litiges"]}}""".formatted(d1)));
        s = state(post("u1", "/rounds/" + s.path("current").path("id").asLong() + "/answers", answerOne(s)));
        assertThat(s.path("current").path("reply").path("summary").asString()).startsWith("Le portail");
        s = state(post("u1", "/decisions/" + d1 + "/summary/validate"));
        assertThat(s.path("current").path("status").asString()).isEqualTo("UPDATE_PENDING");
        assertThat(s.path("glossary").get(0).path("term").asString()).isEqualTo("Fournisseur");
        s = state(post("u1", "/map-update", "{\"decisions\":[\"n1\"],\"fog\":[0],\"outOfScope\":[]}"));
        assertThat(s.path("current").isNull()).isTrue();
        assertThat(s.path("fog").size()).isEqualTo(1);
        long n1 = decisionId(s, "Relances");
        assertThat(s.path("frontier").toString()).contains(String.valueOf(d2), String.valueOf(d3), String.valueOf(d4), String.valueOf(n1));
        assertThat(s.path("history").get(0).path("rounds").asInt()).isEqualTo(2);

        // Research: research agent, the project's pages as sources, "approfondir", then validated with its sources.
        TestApp.AGENT_REPLIES.add(reply("{\"summary\":\"Signature avancée suffisante.\",\"sources\":[{\"title\":\"Vision\",\"url\":\"http://wiki/p1\",\"supports\":\"contrats\"}]}"));
        s = state(post("u1", "/decisions/" + d2 + "/claim"));
        assertThat(TestApp.AGENT_RUNS.getLast().agent()).isEqualTo("designer-research");
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("### Vision (http://wiki/p1)", "Contenu de Vision & règles.");
        TestApp.AGENT_REPLIES.add(reply("{\"summary\":\"Signature avancée (eIDAS) suffisante.\",\"sources\":[{\"title\":\"eIDAS\",\"url\":\"http://eur-lex\",\"supports\":\"niveaux\"}]}"));
        s = state(post("u1", "/decisions/" + d2 + "/summary/revise"));
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("approfondir", "L'utilisateur a demandé de la revoir");
        s = state(post("u1", "/decisions/" + d2 + "/summary/validate"));
        assertThat(s.path("decisions").toString()).contains("\"sources\":[{\"title\":\"eIDAS\"");

        // Task: "Pas encore" puts it back; then "C'est fait" collects the result.
        TestApp.AGENT_REPLIES.add(reply("{\"intro\":\"Accès nécessaire.\",\"checklist\":[\"Demander un compte technique\"]}"));
        s = state(post("u1", "/decisions/" + d3 + "/claim"));
        assertThat(s.path("current").path("kind").asString()).isEqualTo("TASK");
        s = state(post("u1", "/decisions/" + d3 + "/task", "{\"outcome\":\"LATER\"}"));
        assertThat(s.path("frontier").toString()).contains(String.valueOf(d3));
        TestApp.AGENT_REPLIES.add(reply("{\"checklist\":[\"Demander un compte technique\"]}"));
        post("u1", "/decisions/" + d3 + "/claim").andExpect(status().isOk());
        TestApp.AGENT_REPLIES.add(reply("{\"summary\":\"Accès par compte technique et clé API.\"}"));
        s = state(post("u1", "/decisions/" + d3 + "/task", "{\"outcome\":\"DONE\"}"));
        assertThat(s.path("current").path("kind").asString()).isEqualTo("TASK_RESULT");
        state(post("u1", "/decisions/" + d3 + "/summary/validate"));

        // Prototype: an artifact to react to, then the settled version.
        TestApp.AGENT_REPLIES.add(reply("{\"artifact\":\"| N° | Statut |\\n|---|---|\",\"questions\":[{\"id\":\"q1\",\"title\":\"Elle convient ?\",\"options\":[{\"label\":\"Oui\",\"recommended\":true},{\"label\":\"Non\"}]}]}"));
        s = state(post("u1", "/decisions/" + d4 + "/claim"));
        TestApp.AGENT_REPLIES.add(reply("{\"summary\":\"Suivi en tableau.\",\"artifact\":\"```mermaid\\nstateDiagram-v2\\n```\"}"));
        state(post("u1", "/rounds/" + s.path("current").path("id").asLong() + "/answers", answerOne(s)));
        s = state(post("u1", "/decisions/" + d4 + "/summary/validate"));
        assertThat(s.path("decisions").toString()).contains("stateDiagram-v2");

        // Last decision, settled straight away by the agent.
        TestApp.AGENT_REPLIES.add(reply("{\"summary\":\"Relance automatique à J+3.\"}"));
        state(post("u1", "/decisions/" + n1 + "/claim"));
        s = state(post("u1", "/decisions/" + n1 + "/summary/validate"));

        // Design needs an empty Fog; it can be skipped straight to Writing.
        assertThat(s.path("canDesign").asBoolean()).isFalse();
        post("u1", "/design").andExpect(status().isConflict());
        post("u1", "/writing").andExpect(status().isConflict());
        jdbc.sql("update map_item set cleared = true").update();
        s = state(post("u1", "/design"));
        assertThat(s.path("phase").asString()).isEqualTo("DESIGN");
        s = state(post("u1", "/writing"));
        assertThat(s.path("phase").asString()).isEqualTo("WRITING");
        assertThat(s.path("history").size()).isEqualTo(5);
    }

    @Autowired
    DecisionRepository decisions;

    @Test
    void writingPlanThenPagesAndEpicsDraftedOneByOne() throws Exception {
        jdbc.sql("update project set phase = 'WRITING', destination = 'Specs V1'").update();
        Decision proto = new Decision();
        proto.setProjectId(projectId);
        proto.setTitle("Écran de suivi");
        proto.setType(Decision.Type.PROTOTYPE);
        proto.setQuestion("À quoi ressemble le suivi ?");
        proto.setStatus(Decision.Status.SETTLED);
        proto.setSummary("Suivi en tableau.");
        proto.setArtifact("| N° | Statut |");
        proto.setSettledAt(Instant.now());
        decisions.save(proto);

        TestApp.AGENT_REPLIES.add(reply("""
                {"intro":"Découpage.","plan":{"pages":[{"ref":"p1","title":"Problème et solution","purpose":"le besoin"},{"ref":"p2","title":"Tests","purpose":"tests"}],
                 "epics":[{"ref":"e1","title":"Inscription","purpose":"parcours d'inscription"}]}}"""));
        JsonNode s = state(post("u1", "/writing/plan"));
        assertThat(s.path("current").path("kind").asString()).isEqualTo("PLAN");
        assertThat(TestApp.AGENT_RUNS.getLast().instructions()).contains("## Rédaction : le plan");
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("## Ébauches validées", "| N° | Statut |", "Propose le plan de rédaction.");
        // The Mapping proposal endpoints do not touch the plan.
        post("u1", "/map/validate", "{\"decisions\":[]}").andExpect(status().isConflict());

        s = state(post("u1", "/writing/plan/validate", "{\"decisions\":[\"p1\",\"e1\"]}"));
        assertThat(s.path("deliverables").size()).isEqualTo(2);
        long page = s.path("deliverables").get(0).path("id").asLong(), epic = s.path("deliverables").get(1).path("id").asLong();
        assertThat(s.path("deliverables").get(1).path("kind").asString()).isEqualTo("EPIC");

        TestApp.AGENT_REPLIES.add(reply("{\"markdown\":\"## Problème\\nLes fournisseurs...\"}"));
        state(post("u1", "/deliverables/" + page + "/draft"));
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("Rédige la page « Problème et solution » : le besoin", "## Plan de rédaction", "- Epic « Inscription »");
        TestApp.AGENT_REPLIES.add(reply("{\"markdown\":\"## Problème\\nVersion 2.\"}"));
        s = state(post("u1", "/deliverables/" + page + "/revise"));
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("Les fournisseurs...", "L'utilisateur a demandé de la revoir");
        assertThat(s.path("current").path("sequence").asInt()).isEqualTo(2);
        s = state(post("u1", "/deliverables/" + page + "/validate"));
        assertThat(s.path("deliverables").get(0).path("status").asString()).isEqualTo("DRAFTED");
        assertThat(s.path("deliverables").get(0).path("body").asString()).contains("Version 2.");

        String twoStories = """
                {"markdown":"Inscription des fournisseurs.","stories":[
                 {"title":"S'inscrire","story":"En tant que fournisseur, je veux m'inscrire, afin de vendre.","acceptance":["Kbis demandé","SIRET vérifié"]},
                 {"title":"Valider","story":"En tant qu'acheteur, je veux valider, afin de contrôler.","acceptance":["Sous 48 h"]}]}""";
        TestApp.AGENT_REPLIES.add(reply(twoStories));
        state(post("u1", "/deliverables/" + epic + "/draft"));
        s = state(post("u1", "/deliverables/" + epic + "/validate"));
        assertThat(s.path("deliverables").size()).isEqualTo(4);
        assertThat(s.path("deliverables").toString()).contains("Critères d'acceptation :\\n- Kbis demandé\\n- SIRET vérifié");

        // Drafted again: the stories not yet in Jira are replaced.
        TestApp.AGENT_REPLIES.add(reply("""
                {"stories":[{"title":"S'inscrire en ligne","story":"En tant que fournisseur, je veux m'inscrire.","acceptance":["Formulaire"]}]}"""));
        state(post("u1", "/deliverables/" + epic + "/draft"));
        s = state(post("u1", "/deliverables/" + epic + "/validate"));
        assertThat(s.path("deliverables").size()).isEqualTo(3);
        assertThat(s.path("deliverables").toString()).contains("S'inscrire en ligne").doesNotContain("\"Valider\"");

        s = state(post("u1", "/finish"));
        assertThat(s.path("phase").asString()).isEqualTo("DONE");
    }

    static final String DESIGN_MD = "---\\nname: Portail\\ncolors:\\n  primary: \\\"#0e7490\\\"\\n  ink: \\\"#1c1917\\\"\\n---\\n\\n# Système de design : Portail";

    @Test
    void designFromProductToMockupAndLiveVariants() throws Exception {
        jdbc.sql("update project set phase = 'DESIGN', destination = 'Specs V1'").update();

        // Product: a round of questions, then PRODUCT.md.
        TestApp.AGENT_REPLIES.add(reply(ONE_QUESTION));
        JsonNode s = state(post("u1", "/design/product"));
        assertThat(s.path("current").path("kind").asString()).isEqualTo("PRODUCT");
        assertThat(TestApp.AGENT_RUNS.getLast().instructions()).contains("## Conception : le produit (PRODUCT.md)");
        long product = s.path("deliverables").get(0).path("id").asLong();
        post("u1", "/design/product").andExpect(status().isConflict());
        TestApp.AGENT_REPLIES.add(reply("{\"markdown\":\"# Produit\\n\\n## Utilisateurs\\nLes fournisseurs.\"}"));
        s = state(post("u1", "/rounds/" + s.path("current").path("id").asLong() + "/answers", answerOne(s)));
        assertThat(s.path("current").path("deliverableId").asLong()).isEqualTo(product);
        assertThat(s.path("current").path("sequence").asInt()).isEqualTo(2);
        mvc.perform(get(base() + "/design/product.md").with(as("u1"))).andExpect(status().isNotFound());
        s = state(post("u1", "/deliverables/" + product + "/validate"));
        mvc.perform(get(base() + "/design/product.md").with(as("u1"))).andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getResponse().getContentAsString()).contains("Les fournisseurs."))
                .andExpect(r -> assertThat(r.getResponse().getHeader("Content-Disposition")).contains("PRODUCT.md"));

        // Surfaces: a bad mode is sent back once; the kept surfaces come with the design System.
        TestApp.AGENT_REPLIES.add(reply("{\"surfaces\":[{\"ref\":\"s1\",\"title\":\"Inscription\",\"mode\":\"fancy\"}]}"));
        TestApp.AGENT_REPLIES.add(reply("""
                {"intro":"Deux écrans.","surfaces":[{"ref":"s1","title":"Inscription","purpose":"le fournisseur s'inscrit","mode":"operate"},
                 {"ref":"s2","title":"Accueil","purpose":"présenter","mode":"persuade"}]}"""));
        s = state(post("u1", "/design/surfaces"));
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("## Conception", "### Produit (PRODUCT.md)", "Les fournisseurs.", "operate, persuade");
        s = state(post("u1", "/design/surfaces/validate", "{\"decisions\":[\"s1\"]}"));
        long surface = deliverable(s, "SURFACE").path("id").asLong();
        long system = deliverable(s, "SYSTEM").path("id").asLong();
        assertThat(deliverable(s, "SURFACE").path("mode").asString()).isEqualTo("operate");
        // The System waits for a validated brief.
        post("u1", "/deliverables/" + system + "/draft").andExpect(status().isConflict());

        // Brief.
        TestApp.AGENT_REPLIES.add(reply("{\"markdown\":\"## Mission et public\\nFournisseurs pressés.\"}"));
        state(post("u1", "/deliverables/" + surface + "/draft"));
        assertThat(TestApp.AGENT_RUNS.getLast().instructions()).contains("## Conception : le brief d'une surface");
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("Conçois le brief de la surface « Inscription » : le fournisseur s'inscrit (mode operate)");
        s = state(post("u1", "/deliverables/" + surface + "/validate"));

        // System: DESIGN.md without tokens is sent back.
        TestApp.AGENT_REPLIES.add(reply("{\"markdown\":\"# Système sans jetons\"}"));
        TestApp.AGENT_REPLIES.add(reply("{\"markdown\":\"" + DESIGN_MD + "\"}"));
        state(post("u1", "/deliverables/" + system + "/draft"));
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("en-tête YAML");
        s = state(post("u1", "/deliverables/" + system + "/validate"));
        mvc.perform(get(base() + "/design/design.md").with(as("u1"))).andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getResponse().getContentAsString()).startsWith("---\nname: Portail"));

        // Mockup: saved straight away, scripts removed.
        TestApp.AGENT_REPLIES.add(reply("{\"html\":\"<!doctype html><html><body><header onclick=\\\"x()\\\">Portail</header><script>alert(1)</script>"
                + "<main><form id=\\\"f\\\">Inscription</form></main></body></html>\"}"));
        s = state(post("u1", "/deliverables/" + surface + "/mockup"));
        assertThat(s.path("current").isNull()).isTrue();
        assertThat(s.path("lock").isNull()).isTrue();
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("Fournisseurs pressés.", "primary: \"#0e7490\"");
        assertThat(deliverable(s, "SURFACE").path("mockups").size()).isEqualTo(1);
        String html = mvc.perform(get(base() + "/deliverables/" + surface + "/mockup").with(as("u1"))).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("<header>Portail</header>", "<form id=\"f\">").doesNotContain("<script", "onclick");

        // Live: variants of the form, one kept as version 2; then version 1 restored as version 3.
        TestApp.AGENT_REPLIES.add(reply("""
                {"intro":"Cyan et encre.","variants":[{"label":"Hiérarchie","html":"<form>A</form>"},{"label":"Densité","html":"<form>B</form>"},
                 {"label":"Couleur","html":"<form>C</form>"}]}"""));
        s = state(post("u1", "/deliverables/" + surface + "/variants",
                "{\"path\":\"main > form\",\"outerHtml\":\"<form id=\\\"f\\\">Inscription</form>\",\"action\":\"Plus affirmé\",\"prompt\":\"plus visible\"}"));
        assertThat(s.path("current").path("kind").asString()).isEqualTo("VARIANTS");
        assertThat(s.path("current").path("pick").path("path").asString()).isEqualTo("main > form");
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("Action : Plus affirmé", "Consigne de l'utilisateur : plus visible",
                "`main > form`", "<header>Portail</header>");
        post("u1", "/deliverables/" + surface + "/mockup").andExpect(status().isConflict());
        s = state(post("u1", "/deliverables/" + surface + "/variants/keep",
                "{\"choice\":1,\"html\":\"<!doctype html><html><body><main><form>B</form><img src=x onerror=alert(1)></main></body></html>\"}"));
        assertThat(s.path("current").isNull()).isTrue();
        JsonNode versions = deliverable(s, "SURFACE").path("mockups");
        assertThat(versions.get(1).path("origin").asString()).isEqualTo("Variante « Densité »");
        html = mvc.perform(get(base() + "/deliverables/" + surface + "/mockup").with(as("u1"))).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("<form>B</form>").doesNotContain("onerror");
        s = state(post("u1", "/deliverables/" + surface + "/mockup/restore?version=1"));
        assertThat(deliverable(s, "SURFACE").path("mockups").size()).isEqualTo(3);
        mvc.perform(get(base() + "/deliverables/" + surface + "/mockup?download=true").with(as("u1")))
                .andExpect(r -> assertThat(r.getResponse().getHeader("Content-Disposition")).contains("attachment"))
                .andExpect(r -> assertThat(r.getResponse().getContentAsString()).contains("<header>Portail</header>"));

        // Abandoning variants keeps the mockup as it is.
        TestApp.AGENT_REPLIES.add(reply("{\"variants\":[{\"label\":\"A\",\"html\":\"<p>a</p>\"},{\"label\":\"B\",\"html\":\"<p>b</p>\"},{\"label\":\"C\",\"html\":\"<p>c</p>\"}]}"));
        state(post("u1", "/deliverables/" + surface + "/variants", "{\"outerHtml\":\"<header>Portail</header>\",\"action\":\"Plus sobre\"}"));
        s = state(post("u1", "/deliverables/" + surface + "/variants/discard"));
        assertThat(deliverable(s, "SURFACE").path("mockups").size()).isEqualTo(3);

        // Writing: the design feeds the plan.
        s = state(post("u1", "/writing"));
        assertThat(s.path("phase").asString()).isEqualTo("WRITING");
        TestApp.AGENT_REPLIES.add(reply("{\"plan\":{\"pages\":[{\"ref\":\"p1\",\"title\":\"Problème\"}]}}"));
        state(post("u1", "/writing/plan"));
        assertThat(TestApp.AGENT_RUNS.getLast().message()).contains("### Surface « Inscription » (mode operate)", "### Système de design (DESIGN.md)")
                .doesNotContain("<form");
        s = state(post("u1", "/writing/plan/validate", "{\"decisions\":[\"p1\"]}"));
        assertThat(deliverable(s, "PAGE").path("title").asString()).isEqualTo("Problème");
    }

    @Test
    void designCanBeSkipped() throws Exception {
        jdbc.sql("update project set phase = 'DESIGN', destination = 'Specs V1'").update();
        JsonNode s = state(post("u1", "/writing"));
        assertThat(s.path("phase").asString()).isEqualTo("WRITING");
        post("u1", "/design/product").andExpect(status().isConflict());
    }

    @Test
    void mockupHtmlIsSanitized() {
        assertThat(MockupHtml.sanitize("<a href=\"javascript:alert(1)\" ONCLICK='x'>l</a><SCRIPT src=x></SCRIPT><iframe src=y></iframe>"
                + "<meta http-equiv=\"refresh\" content=\"0;url=z\"><base href=\"http://evil\"><p>ok</p>"))
                .isEqualTo("<a href=\"#\">l</a><p>ok</p>");
    }

    static JsonNode deliverable(JsonNode state, String kind) {
        for (JsonNode d : state.path("deliverables")) {
            if (d.path("kind").asString().equals(kind)) {
                return d;
            }
        }
        throw new AssertionError("no " + kind + " in " + state.path("deliverables"));
    }

    @Test
    void aDoubleSubmitMakesOneRoundOnly() throws Exception {
        TestApp.AGENT_REPLIES.add("SLOW:" + reply(TWO_QUESTIONS));
        TestApp.AGENT_REPLIES.add("SLOW:" + reply(TWO_QUESTIONS));
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var a = pool.submit(() -> post("u1", "/mapping").andReturn().getResponse().getStatus());
        var b = pool.submit(() -> post("u1", "/mapping").andReturn().getResponse().getStatus());
        assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 409);
        pool.shutdown();
        assertThat(jdbc.sql("select count(*) from framing_round").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void decisionsBlockingEachOtherAreSentBack() {
        AgentReply.NewDecision a = new AgentReply.NewDecision("a", "A", "grilling", "?", List.of("b"));
        AgentReply.NewDecision b = new AgentReply.NewDecision("b", "B", "grilling", "?", List.of("a"));
        AgentReply.NewDecision c = new AgentReply.NewDecision("c", "C", "grilling", "?", java.util.Arrays.asList((String) null));
        AgentReply reply = new AgentReply(null, null, null, null, null, null,
                new AgentReply.MapProposal("Dest", null, List.of(a, b, c), null, null), null, null, null, null, null, null, null, null);
        assertThat(reply.problems(FramingRound.Kind.MAPPING, java.util.Set.of()))
                .anyMatch(p -> p.contains("cycle")).anyMatch(p -> p.contains("blocage vide"));
    }

    @Test
    void oneRoundAtATimeOthersReadOnlyUntilReleased() throws Exception {
        TestApp.AGENT_REPLIES.add(reply(TWO_QUESTIONS));
        JsonNode s = state(post("u1", "/mapping"));
        long roundId = s.path("current").path("id").asLong();
        JsonNode other = state(mvc.perform(get(base()).with(as("u2"))));
        assertThat(other.path("lock").path("ownerName").asString()).isEqualTo("User u1");
        assertThat(other.path("lock").path("mine").asBoolean()).isFalse();
        post("u2", "/rounds/" + roundId + "/answers", "{\"answers\":[]}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("Ronde en cours par User u1")));

        state(post("u1", "/lock/release"));
        TestApp.AGENT_REPLIES.add(reply(ONE_QUESTION));
        s = state(post("u2", "/rounds/" + roundId + "/answers",
                "{\"answers\":[{\"questionId\":\"q1\",\"choices\":[1]},{\"questionId\":\"q2\",\"choices\":[1]}]}"));
        assertThat(s.path("lock").path("ownerName").asString()).isEqualTo("User u2");
    }

    @Test
    void aBadReplyIsRetriedOnceThenNothingIsSaved() throws Exception {
        TestApp.AGENT_REPLIES.add("Pas de JSON du tout.");
        TestApp.AGENT_REPLIES.add(reply(TWO_QUESTIONS));
        JsonNode s = state(post("u1", "/mapping"));
        assertThat(s.path("current").path("status").asString()).isEqualTo("OPEN");
        assertThat(TestApp.AGENT_RUNS).hasSize(2);
        assertThat(TestApp.AGENT_RUNS.get(1).message()).contains("Ta réponse précédente n'était pas utilisable", "le bloc JSON est illisible");

        long roundId = s.path("current").path("id").asLong();
        String answers = "{\"answers\":[{\"questionId\":\"q1\",\"choices\":[0]},{\"questionId\":\"q2\",\"choices\":[0]}]}";
        TestApp.AGENT_REPLIES.add(reply("{\"intro\":\"ni questions ni carte\"}"));
        TestApp.AGENT_REPLIES.add(reply("{\"questions\":[{\"id\":\"q1\",\"title\":\"Une seule option\",\"options\":[{\"label\":\"A\"}]}]}"));
        post("u1", "/rounds/" + roundId + "/answers", answers).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("de 2 à 6 options")));
        s = state(mvc.perform(get(base()).with(as("u1"))));
        assertThat(s.path("current").path("id").asLong()).isEqualTo(roundId);
        assertThat(s.path("current").path("status").asString()).isEqualTo("OPEN");
        assertThat(jdbc.sql("select count(*) from framing_round where answers is not null").query(Integer.class).single()).isZero();

        // "Réessayer" is the same action again.
        TestApp.AGENT_REPLIES.add(reply(ONE_QUESTION));
        s = state(post("u1", "/rounds/" + roundId + "/answers", answers));
        assertThat(s.path("current").path("sequence").asInt()).isEqualTo(2);
    }

    @Test
    void agentFailuresAreExplained() throws Exception {
        TestApp.AGENT_REPLIES.add("STATUS:PENDING_APPROVAL");
        post("u1", "/mapping").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("attend l'approbation d'un outil")));
        // No reply queued: the fake answers 500.
        post("u1", "/mapping").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Réessayez")));
        assertThat(jdbc.sql("select count(*) from framing_round").query(Integer.class).single()).isZero();
    }

    @Test
    void singleChoiceQuestionsTakeOneAnswer() throws Exception {
        TestApp.AGENT_REPLIES.add(reply(TWO_QUESTIONS));
        long roundId = state(post("u1", "/mapping")).path("current").path("id").asLong();
        post("u1", "/rounds/" + roundId + "/answers", "{\"answers\":[{\"questionId\":\"q1\",\"choices\":[0,1]},{\"questionId\":\"q2\",\"choices\":[0]}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Réponse invalide à « Pour qui ? »"));
        post("u1", "/rounds/" + roundId + "/answers", "{\"answers\":[{\"questionId\":\"q1\",\"choices\":[],\"other\":\"Les deux\"},{\"questionId\":\"q2\",\"choices\":[0]}]}")
                .andExpect(status().isBadGateway());
    }
}
