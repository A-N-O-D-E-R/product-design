package com.anode.designer.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.anode.designer.FakeAtlassian;
import com.anode.designer.TestApp;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestApp.class)
class AnalysisTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        TestApp.properties(registry);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TokenService tokens;

    static RequestPostProcessor as(String sub) {
        return jwt().jwt(j -> j.subject(sub).claim("preferred_username", sub).claim("name", "User " + sub)
                .claim("realm_access", Map.of("roles", List.of()))).authorities(List.of());
    }

    static final String FOUND = """
            Relecture faite.

            ```json
            {"overview":"Deux pages globalement cohérentes, une règle de délai divergente.",
             "contradictions":[
              {"subject":"Terminologie","severity":"minor","explanation":"Deux termes pour le fournisseur.",
               "excerpts":[{"pageId":"p1","quote":"partenaire"}],"proposedRule":"Utiliser « fournisseur »."},
              {"subject":"Délai de validation","severity":"major","explanation":"48 h contre 5 jours.",
               "excerpts":[{"pageId":"p1","quote":"sous 48 h"},{"pageId":"p2","quote":"sous 5 jours"}],
               "proposedRule":"Les achats valident une inscription sous 48 h ouvrées."}]}
            ```""";

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from analysis").update();
        jdbc.sql("delete from atlassian_token").update();
        FakeAtlassian.reset();
        TestApp.AGENT_REPLIES.clear();
        TestApp.AGENT_RUNS.clear();
        FakeAtlassian.ACCEPTED.add("u1@x.fr:tok");
        tokens.save("u1", Tool.CONFLUENCE, "u1@x.fr", "tok");
    }

    String analyse() throws Exception {
        return mvc.perform(post("/api/analyses").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"spaceKey\":\"PF\",\"pageIds\":[\"p1\",\"p2\"]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void analysesSelectedPagesAndListsContradictionsMostSevereFirst() throws Exception {
        TestApp.AGENT_REPLIES.add(FOUND);
        String body = analyse();
        TestApp.AgentRun run = TestApp.AGENT_RUNS.getFirst();
        assertThat(run.agent()).isEqualTo("designer-analysis");
        assertThat(run.instructions()).contains("Relève toutes les contradictions").doesNotContain("<!--");
        assertThat(run.message()).contains("<page id=\"p1\" titre=\"Vision\">", "Contenu de Vision & règles.", "<page id=\"p2\" titre=\"Inscription\">");
        assertThat(body).contains("\"overview\":\"Deux pages globalement cohérentes", "\"spaceName\":\"Portail fournisseurs\"");
        String id = body.replaceAll(".*?\"id\":(\\d+).*", "$1");
        mvc.perform(get("/api/analyses/" + id).with(as("u2"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.contradictions[0].severity").value("MAJOR"))
                .andExpect(jsonPath("$.contradictions[0].excerpts.length()").value(2))
                .andExpect(jsonPath("$.contradictions[0].ruling").value("PENDING"))
                .andExpect(jsonPath("$.contradictions[1].severity").value("MINOR"))
                .andExpect(jsonPath("$.pages[0].truncated").value(false));
        mvc.perform(get("/api/analyses").with(as("u2"))).andExpect(jsonPath("$[0].contradictionCount").value(2))
                .andExpect(jsonPath("$[0].pendingCount").value(2)).andExpect(jsonPath("$[0].pageCount").value(2));
        mvc.perform(delete("/api/analyses/" + id).with(as("u2"))).andExpect(status().isNoContent());
        assertThat(jdbc.sql("select count(*) from excerpt").query(Integer.class).single()).isZero();
    }

    @Test
    void anExcerptFromAnUnknownPageIsRetriedThenRefused() throws Exception {
        String bad = FOUND.replace("\"pageId\":\"p2\"", "\"pageId\":\"p9\"");
        TestApp.AGENT_REPLIES.add(bad);
        TestApp.AGENT_REPLIES.add(bad);
        mvc.perform(post("/api/analyses").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content("{\"spaceKey\":\"PF\",\"pageIds\":[\"p1\",\"p2\"]}"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("page inconnue")));
        assertThat(TestApp.AGENT_RUNS).hasSize(2);
        assertThat(jdbc.sql("select count(*) from analysis").query(Integer.class).single()).isZero();
    }

    @Test
    void needsTheConfluenceTokenAndPagesOfTheSpace() throws Exception {
        mvc.perform(post("/api/analyses").with(as("u2")).contentType(MediaType.APPLICATION_JSON).content("{\"spaceKey\":\"PF\",\"pageIds\":[\"p1\"]}"))
                .andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.tool").value("CONFLUENCE"));
        mvc.perform(post("/api/analyses").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content("{\"spaceKey\":\"PF\",\"pageIds\":[\"t1\"]}"))
                .andExpect(status().isBadRequest());
        assertThat(TestApp.AGENT_RUNS).isEmpty();
    }

    @Test
    void rulingsThenACommentOnTheConcernedPages() throws Exception {
        TestApp.AGENT_REPLIES.add(FOUND);
        analyse();
        long major = jdbc.sql("select id from contradiction where severity = 'MAJOR'").query(Long.class).single();
        long minor = jdbc.sql("select id from contradiction where severity = 'MINOR'").query(Long.class).single();

        mvc.perform(post("/api/contradictions/" + major + "/comment").with(as("u1"))).andExpect(status().isConflict());
        mvc.perform(put("/api/contradictions/" + major + "/ruling").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"ruling\":\"MODIFIED\",\"retainedText\":\" \"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/contradictions/" + major + "/ruling").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ruling\":\"MODIFIED\",\"retainedText\":\"Validation sous 2 jours ouvrés <au plus>.\"}"))
                .andExpect(jsonPath("$.ruling").value("MODIFIED")).andExpect(jsonPath("$.ruledByName").value("User u1"));
        mvc.perform(put("/api/contradictions/" + minor + "/ruling").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"ruling\":\"ACCEPTED\"}")).andExpect(jsonPath("$.retainedText").value("Utiliser « fournisseur »."));

        mvc.perform(post("/api/contradictions/" + major + "/comment").with(as("u1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.commentPostedAt").isNotEmpty());
        assertThat(FakeAtlassian.COMMENTS).hasSize(2);
        assertThat(FakeAtlassian.COMMENTS.get(0)).startsWith("p1|").contains("Délai de validation", "Validation sous 2 jours ouvrés &lt;au plus&gt;.");
        assertThat(FakeAtlassian.COMMENTS.get(1)).startsWith("p2|");
        mvc.perform(post("/api/contradictions/" + major + "/comment").with(as("u1"))).andExpect(status().isConflict());
        assertThat(FakeAtlassian.COMMENTS).hasSize(2);
    }
}
