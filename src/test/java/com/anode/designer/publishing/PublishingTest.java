package com.anode.designer.publishing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.anode.designer.FakeAtlassian;
import com.anode.designer.TestApp;
import com.anode.designer.framing.Decision;
import com.anode.designer.framing.DecisionRepository;
import com.anode.designer.framing.Deliverable;
import com.anode.designer.framing.DeliverableRepository;
import com.anode.designer.framing.GlossaryRepository;
import com.anode.designer.framing.GlossaryTerm;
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

/** Publishing to the fake Confluence and Jira: parents created on demand, images, warnings, conflicts, recreation, backlog. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestApp.class)
class PublishingTest {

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
    DecisionRepository decisions;
    @Autowired
    DeliverableRepository deliverables;
    @Autowired
    GlossaryRepository glossary;
    @Autowired
    TokenService tokens;

    static final String MERMAID = "```mermaid\nstateDiagram-v2\n  A --> B\n```";
    static final String PNG = Base64.getEncoder().encodeToString(new byte[] {(byte) 0x89, 'P', 'N', 'G'});
    long projectId, prototypeId, pageId, epicId;

    static RequestPostProcessor as(String sub) {
        return jwt().jwt(j -> j.subject(sub).claim("preferred_username", sub).claim("name", "User " + sub)
                .claim("realm_access", Map.of("roles", List.of()))).authorities(List.of());
    }

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from project").update();
        jdbc.sql("delete from atlassian_token").update();
        FakeAtlassian.reset();
        FakeAtlassian.ACCEPTED.add("u1@x.fr:tok");
        tokens.save("u1", Tool.JIRA, "u1@x.fr", "tok");
        tokens.save("u1", Tool.CONFLUENCE, "u1@x.fr", "tok");

        Project p = new Project();
        p.setName("Portail");
        p.setKind(Project.Kind.LINKED);
        p.setJiraProjectKey("PF");
        p.setConfluenceSpaceKey("TP");
        p.setConfluenceSpaceId("s2");
        p.setPhase(Project.Phase.WRITING);
        p.setDestination("Specs V1");
        p.setCreatedBySub("u1");
        p.setCreatedAt(Instant.now());
        projectId = projects.save(p).getId();

        Decision d = new Decision();
        d.setProjectId(projectId);
        d.setTitle("Écran de suivi");
        d.setType(Decision.Type.PROTOTYPE);
        d.setQuestion("?");
        d.setStatus(Decision.Status.SETTLED);
        d.setSummary("Suivi en tableau.");
        d.setArtifact("| N° | Statut |\n|---|---|\n| 1 | livrée |\n\n" + MERMAID);
        d.setSettledAt(Instant.now());
        prototypeId = decisions.save(d).getId();

        GlossaryTerm t = new GlossaryTerm();
        t.setProjectId(projectId);
        t.setTerm("Fournisseur");
        t.setDefinition("Entreprise qui vend aux achats.");
        glossary.save(t);

        pageId = deliverable(Deliverable.Kind.PAGE, null, "Problème et solution", "## Parcours\n\n" + MERMAID).getId();
        epicId = deliverable(Deliverable.Kind.EPIC, null, "Inscription", "Inscription des fournisseurs.").getId();
        deliverable(Deliverable.Kind.STORY, epicId, "S'inscrire", "En tant que fournisseur, je veux m'inscrire.\n\nCritères d'acceptation :\n- Kbis\n- SIRET");
        deliverable(Deliverable.Kind.STORY, epicId, "Valider", "En tant qu'acheteur, je veux valider.\n\nCritères d'acceptation :\n- 48 h");
    }

    Deliverable deliverable(Deliverable.Kind kind, Long parent, String title, String body) {
        Deliverable d = new Deliverable();
        d.setProjectId(projectId);
        d.setKind(kind);
        d.setParentId(parent);
        d.setPosition((int) deliverables.count());
        d.setTitle(title);
        d.setBody(body);
        d.setStatus(Deliverable.Status.DRAFTED);
        return deliverables.save(d);
    }

    ResultActions publish(String kind, Long sourceId, boolean overwrite, List<String> images) throws Exception {
        String imgs = images == null ? "null" : "[" + String.join(",", images.stream().map(i -> i == null ? "null" : "\"" + i + "\"").toList()) + "]";
        return mvc.perform(post("/api/projects/" + projectId + "/publications").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"" + kind + "\",\"sourceId\":" + sourceId + ",\"overwrite\":" + overwrite + ",\"images\":" + imgs + "}"));
    }

    FakeAtlassian.Doc doc(String title) {
        return FakeAtlassian.DOCS.values().stream().filter(d -> d.title.equals(title)).findFirst().orElseThrow(() -> new AssertionError("no page " + title));
    }

    @Test
    void specPageGoesUnderTheSpecificationsPageWithItsDiagramAttached() throws Exception {
        publish("SPEC", pageId, false, List.of(PNG)).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.containsString("/wiki/spaces/x/pages/")))
                .andExpect(jsonPath("$.warnings.length()").value(0));
        FakeAtlassian.Doc root = doc("Spécifications — Portail");
        FakeAtlassian.Doc page = doc("Problème et solution — Portail");
        assertThat(root.parentId).isEqualTo("h2");
        assertThat(page.parentId).isEqualTo(root.id);
        assertThat(page.spaceId).isEqualTo("s2");
        assertThat(page.body).startsWith("<ac:structured-macro ac:name=\"info\">").contains("Page générée par Designer depuis le projet Portail",
                "<h2>Parcours</h2>", "ri:filename=\"diagramme-1.png\"", "Source du diagramme");
        assertThat(page.attachments).containsExactly("diagramme-1.png");

        // Republished: updated in place (version 2), the same page.
        publish("SPEC", pageId, false, List.of(PNG)).andExpect(status().isOk());
        assertThat(FakeAtlassian.DOCS.values().stream().filter(d -> d.title.startsWith("Problème")).count()).isEqualTo(1);
        assertThat(page.version).isEqualTo(2);
        mvc.perform(get("/api/projects/" + projectId + "/publications").with(as("u1"))).andExpect(jsonPath("$.length()").value(2));
    }

    @Autowired
    com.anode.designer.framing.MockupVersionRepository mockups;

    @Test
    void designPagesGoUnderTheConceptionPageWithTheMockupAttached() throws Exception {
        long system = deliverable(Deliverable.Kind.SYSTEM, null, "Système de design", "---\ncolors:\n  primary: \"#0e7490\"\n---\n\n# Système\n\nSobre.").getId();
        Deliverable surface = deliverable(Deliverable.Kind.SURFACE, null, "Inscription", "## Mission et public\nFournisseurs.");
        com.anode.designer.framing.MockupVersion v = new com.anode.designer.framing.MockupVersion();
        v.setDeliverableId(surface.getId());
        v.setVersion(1);
        v.setHtml("<!doctype html><html><body><form>Inscription</form></body></html>");
        v.setCreatedAt(Instant.now());
        mockups.save(v);

        mvc.perform(post("/api/projects/" + projectId + "/publications").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"DESIGN\",\"sourceId\":" + surface.getId() + ",\"overwrite\":false,\"images\":[],\"mockup\":\"" + PNG + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.warnings.length()").value(0));
        FakeAtlassian.Doc root = doc("Conception — Portail");
        FakeAtlassian.Doc brief = doc("Brief — Inscription — Portail");
        assertThat(brief.parentId).isEqualTo(root.id);
        assertThat(brief.body).contains("<h2>Mission et public</h2>", "<h2>Maquette</h2>", "ri:filename=\"maquette.png\"", "ri:filename=\"maquette.html\"");
        assertThat(brief.attachments).containsExactlyInAnyOrder("maquette.html", "maquette.png");

        publish("DESIGN", system, false, null).andExpect(status().isOk());
        FakeAtlassian.Doc sys = doc("Système de design — Portail");
        assertThat(sys.parentId).isEqualTo(root.id);
        assertThat(sys.body).contains("<h2>Jetons</h2>", "primary: &quot;#0e7490&quot;", "<h1>Système</h1>").doesNotContain("<hr");
        publish("DESIGN_ROOT", null, false, null).andExpect(status().isBadRequest());
        publish("DESIGN", pageId, false, null).andExpect(status().isNotFound());
    }

    @Test
    void glossaryAndPrototypeGoUnderTheMapAndAMissingImageIsAWarning() throws Exception {
        publish("GLOSSARY", null, false, null).andExpect(status().isOk());
        FakeAtlassian.Doc map = doc("Carte du cadrage — Portail");
        assertThat(map.body).contains("<h2>Destination</h2>", "Specs V1", "<strong>Écran de suivi</strong> : Suivi en tableau.");
        assertThat(doc("Glossaire — Portail").parentId).isEqualTo(map.id);
        assertThat(doc("Glossaire — Portail").body).contains("<td>Fournisseur</td>");

        publish("PROTOTYPE", prototypeId, false, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0]").value(org.hamcrest.Matchers.startsWith("Diagramme 1 non rendu")));
        FakeAtlassian.Doc proto = doc("Ébauche — Écran de suivi — Portail");
        assertThat(proto.parentId).isEqualTo(map.id);
        assertThat(proto.body).contains("Diagramme non rendu", "<![CDATA[stateDiagram-v2", "<strong>Décision :</strong> Suivi en tableau.");
        assertThat(proto.attachments).isEmpty();
    }

    @Test
    void aPageEditedInConfluenceIsOnlyOverwrittenAfterConfirmationAndADeletedOneIsRecreated() throws Exception {
        publish("MAP", null, false, null).andExpect(status().isOk());
        FakeAtlassian.Doc map = doc("Carte du cadrage — Portail");
        FakeAtlassian.editInConfluence(map.id);
        publish("MAP", null, false, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.editedInConfluence").value(true))
                .andExpect(jsonPath("$.editedBy").value("Marie Curie"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.compareUrl").value(org.hamcrest.Matchers.endsWith("selectedPageVersions=1&selectedPageVersions=2")))
                .andExpect(jsonPath("$.detail").value("La page « Carte du cadrage — Portail » a été modifiée dans Confluence par Marie Curie le 22/12/2026 à 11:00 (version 2)"));
        assertThat(map.version).isEqualTo(2);
        publish("MAP", null, true, null).andExpect(status().isOk());
        assertThat(map.version).isEqualTo(3);
        publish("MAP", null, false, null).andExpect(status().isOk());

        FakeAtlassian.DOCS.remove(map.id);
        publish("MAP", null, false, null).andExpect(status().isOk());
        assertThat(doc("Carte du cadrage — Portail").id).isNotEqualTo(map.id);
    }

    @Test
    void unreadableImagesAreRefusedBeforeAnythingIsPublished() throws Exception {
        publish("SPEC", pageId, false, List.of("pas du base64 !")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Image de diagramme illisible"));
        assertThat(FakeAtlassian.DOCS).isEmpty();
        assertThat(jdbc.sql("select count(*) from published_page").query(Integer.class).single()).isZero();
    }

    @Test
    void backlogEpicsAndStoriesCreatedThenUpdatedInJira() throws Exception {
        mvc.perform(post("/api/projects/" + projectId + "/backlog/publish").with(as("u1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(3)).andExpect(jsonPath("$.updated").value(0));
        assertThat(FakeAtlassian.ISSUES).hasSize(3);
        FakeAtlassian.Issue epic = FakeAtlassian.ISSUES.get("PF-1");
        assertThat(epic.typeId()).isEqualTo("4");
        assertThat(epic.summary()).isEqualTo("Inscription");
        assertThat(FakeAtlassian.ISSUES.get("PF-2").typeId()).isEqualTo("3");
        assertThat(FakeAtlassian.ISSUES.get("PF-2").parentKey()).isEqualTo("PF-1");
        assertThat(FakeAtlassian.ISSUES.get("PF-2").description()).contains("\"bulletList\"", "Kbis", "SIRET");

        jdbc.sql("update deliverable set title = 'Inscription en ligne' where id = ?").param(epicId).update();
        mvc.perform(post("/api/projects/" + projectId + "/backlog/publish").with(as("u1")))
                .andExpect(jsonPath("$.created").value(0)).andExpect(jsonPath("$.updated").value(3));
        assertThat(FakeAtlassian.ISSUES).hasSize(3);
        assertThat(FakeAtlassian.ISSUES.get("PF-1").summary()).isEqualTo("Inscription en ligne");
        assertThat(jdbc.sql("select count(*) from deliverable where jira_key is not null").query(Integer.class).single()).isEqualTo(3);
    }
}
