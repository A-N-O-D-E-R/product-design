package com.anode.designer.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** Created projects: rights pre-check, the creation saga against the fake Atlassian, failure and "Reprendre". */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestApp.class)
class CreationTest {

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

    void tokensFor(String sub, boolean atlassianAdmin) {
        String pair = sub + "@x.fr:tok";
        FakeAtlassian.ACCEPTED.add(pair);
        if (atlassianAdmin) {
            FakeAtlassian.ADMINS.add(pair);
        }
        tokens.save(sub, Tool.JIRA, sub + "@x.fr", "tok");
        tokens.save(sub, Tool.CONFLUENCE, sub + "@x.fr", "tok");
    }

    void completeTemplate() {
        jdbc.sql("update project_template set reference_jira_project_key = 'TPL', reference_space_key = 'TP', name_prefix = 'MED - '").update();
        jdbc.sql("insert into template_member (template_id, position, email) values (1, 0, 'b@x.fr'), (1, 1, 'ghost@x.fr')").update();
    }

    @BeforeEach
    void clean() {
        jdbc.sql("delete from project").update();
        jdbc.sql("delete from atlassian_token").update();
        jdbc.sql("delete from template_member").update();
        jdbc.sql("update project_template set reference_jira_project_key = null, reference_space_key = null, name_prefix = ''").update();
        FakeAtlassian.reset();
    }

    String waitWhileInProgress(String id) throws Exception {
        String body = "";
        for (int i = 0; i < 100; i++) {
            body = mvc.perform(get("/api/projects/" + id + "/creation").with(as("u1"))).andReturn().getResponse().getContentAsString();
            if (!body.contains("\"status\":\"IN_PROGRESS\"")) {
                return body;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Creation still in progress: " + body);
    }

    @Test
    void canCreateExplainsWhatIsMissing() throws Exception {
        mvc.perform(get("/api/projects/can-create").with(as("u1"))).andExpect(jsonPath("$.allowed").value(false))
                .andExpect(jsonPath("$.reasons[0]").value("Le modèle de projet n'est pas encore configuré (page Administration)"))
                .andExpect(jsonPath("$.reasons[1]").value("Renseignez vos jetons Jira et Confluence"));
        completeTemplate();
        tokensFor("u1", false);
        mvc.perform(get("/api/projects/can-create").with(as("u1"))).andExpect(jsonPath("$.allowed").value(false))
                .andExpect(jsonPath("$.reasons.length()").value(2))
                .andExpect(jsonPath("$.reasons[0]").value(org.hamcrest.Matchers.containsString("pas administrateur de Jira")));
        FakeAtlassian.ADMINS.add("u1@x.fr:tok");
        mvc.perform(get("/api/projects/can-create").with(as("u1"))).andExpect(jsonPath("$.allowed").value(true));
    }

    @Test
    void creationIsRefusedWithoutRightsAndWhenTheKeyIsTaken() throws Exception {
        completeTemplate();
        tokensFor("u1", false);
        mvc.perform(post("/api/projects").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"key\":\"NEW\"}"))
                .andExpect(status().isForbidden());
        FakeAtlassian.ADMINS.add("u1@x.fr:tok");
        mvc.perform(post("/api/projects").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"key\":\"PF\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("La clé PF est déjà prise dans Jira"));
        mvc.perform(post("/api/projects").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"key\":\"1BAD\"}"))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.sql("select count(*) from project").query(Integer.class).single()).isZero();
    }

    @Test
    void createsJiraProjectAndSpaceLikeTheReferences() throws Exception {
        completeTemplate();
        tokensFor("u1", true);
        String id = mvc.perform(post("/api/projects").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Portail\",\"description\":\"Le portail\",\"key\":\"new\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("CREATED")).andExpect(jsonPath("$.jiraProjectKey").value("NEW"))
                .andReturn().getResponse().getContentAsString().replaceAll(".*?\"id\":(\\d+).*", "$1");

        String creation = waitWhileInProgress(id);
        assertThat(creation).contains("\"status\":\"READY\"").doesNotContain("FAILED")
                .contains("2 page(s) copiée(s)", "1 attribution(s) de rôle refusée(s)", "Comptes Jira introuvables : ghost@x.fr");

        // Jira: created with the prefix and the template key, schemes assigned, roles copied, creator admin, members added.
        assertThat(FakeAtlassian.WRITES).contains("POST /rest/api/3/project", "PUT /rest/api/3/issuetypescheme/project",
                "PUT /rest/api/3/issuetypescreenscheme/project", "PUT /rest/api/3/workflowscheme/project",
                "PUT /rest/api/3/project/NEW/permissionscheme", "PUT /rest/api/3/project/NEW");
        assertThat(FakeAtlassian.roleActors("NEW", "10002")).contains("g:g-admins").anyMatch(a -> a.startsWith("u:acc-"));
        assertThat(FakeAtlassian.roleActors("NEW", "10003")).contains("g:g-users", "u:acc-ref", "u:acc-b");
        // Confluence: space, reference pages copied in order with their subpages, folder.
        assertThat(FakeAtlassian.topLevelTitles("NEW")).containsExactly("Cadre récapitulatif", "Architecture");
        assertThat(FakeAtlassian.hasPage("NEW", "Détail")).isTrue();
        assertThat(FakeAtlassian.WRITES).contains("POST /wiki/rest/api/space", "POST /wiki/api/v2/folders");
        mvc.perform(get("/api/projects/" + id).with(as("u1"))).andExpect(jsonPath("$.creationStatus").value("READY"));
    }

    @Test
    void aFailedStepStopsTheSagaAndResumeContinuesFromIt() throws Exception {
        completeTemplate();
        tokensFor("u1", true);
        FakeAtlassian.FAIL_ONCE.add("folder");
        String id = mvc.perform(post("/api/projects").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Portail\",\"key\":\"NEW\"}"))
                .andReturn().getResponse().getContentAsString().replaceAll(".*?\"id\":(\\d+).*", "$1");
        assertThat(waitWhileInProgress(id)).contains("\"status\":\"FAILED\"")
                .contains("\"step\":\"SPEC_FOLDER\",\"label\":\"Dossier des spécifications\",\"status\":\"FAILED\"")
                .contains("\"step\":\"MEMBERS\",\"label\":\"Membres du projet\",\"status\":\"PENDING\"");
        int jiraCreates = (int) FakeAtlassian.WRITES.stream().filter("POST /rest/api/3/project"::equals).count();

        // Another user resumes, with their own tokens: done steps are not run again.
        tokensFor("u2", true);
        mvc.perform(post("/api/projects/" + id + "/creation/resume").with(as("u2"))).andExpect(status().isOk());
        assertThat(waitWhileInProgress(id)).contains("\"status\":\"READY\"");
        assertThat(FakeAtlassian.WRITES.stream().filter("POST /rest/api/3/project"::equals).count()).isEqualTo(jiraCreates);
        assertThat(FakeAtlassian.topLevelTitles("NEW")).containsExactly("Cadre récapitulatif", "Architecture");
        mvc.perform(post("/api/projects/" + id + "/creation/resume").with(as("u2"))).andExpect(status().isConflict());
    }

    @Autowired
    ProjectCreation creation;

    @Test
    void aFailureOutsideTheStepsStillMarksTheCreationFailed() throws Exception {
        completeTemplate();
        tokensFor("u1", true);
        String id = mvc.perform(post("/api/projects").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Portail\",\"key\":\"NEW\"}"))
                .andReturn().getResponse().getContentAsString().replaceAll(".*?\"id\":(\\d+).*", "$1");
        waitWhileInProgress(id);
        // Back to "in progress", then the template is emptied: the run fails before any step.
        jdbc.sql("update project set creation_status = 'IN_PROGRESS'").update();
        jdbc.sql("update creation_step set status = 'PENDING' where step = 'MEMBERS'").update();
        jdbc.sql("update project_template set reference_jira_project_key = null").update();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/projects/" + id).with(as("u1")))
                .andExpect(status().isConflict());
        creation.run(Long.parseLong(id), "u1");
        assertThat(waitWhileInProgress(id)).contains("\"status\":\"FAILED\"")
                .contains("\"step\":\"MEMBERS\",\"label\":\"Membres du projet\",\"status\":\"FAILED\",\"error\":\"Le modèle de projet n'est plus complet\"");
    }

    @Test
    void aStepCanRunAgainAfterACrashMidStep() throws Exception {
        // Page copy fails after the first top-level page was copied: on resume, it is not copied twice.
        completeTemplate();
        tokensFor("u1", true);
        String id = mvc.perform(post("/api/projects").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Portail\",\"key\":\"NEW\"}"))
                .andReturn().getResponse().getContentAsString().replaceAll(".*?\"id\":(\\d+).*", "$1");
        waitWhileInProgress(id);
        jdbc.sql("update creation_step set status = 'PENDING' where step in ('CONFLUENCE_PAGES')").update();
        jdbc.sql("update project set creation_status = 'FAILED'").update();
        jdbc.sql("update creation_step set status = 'FAILED' where step = 'CONFLUENCE_PAGES'").update();
        mvc.perform(post("/api/projects/" + id + "/creation/resume").with(as("u1"))).andExpect(status().isOk());
        assertThat(waitWhileInProgress(id)).contains("\"status\":\"READY\"").contains("0 page(s) copiée(s)");
        assertThat(FakeAtlassian.topLevelTitles("NEW")).containsExactly("Cadre récapitulatif", "Architecture");
    }
}
