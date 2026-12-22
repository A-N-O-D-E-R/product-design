package com.anode.designer.project;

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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestApp.class)
class ProjectsTest {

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

    static RequestPostProcessor as(String sub, boolean admin) {
        var post = jwt().jwt(j -> j.subject(sub).claim("preferred_username", sub).claim("name", "User " + sub)
                .claim("realm_access", Map.of("roles", admin ? List.of("designer-admin") : List.of())));
        return admin ? post.authorities(new SimpleGrantedAuthority("ROLE_designer-admin")) : post.authorities(List.of());
    }

    static RequestPostProcessor as(String sub) {
        return as(sub, false);
    }

    /** Gives the user accepted Jira and Confluence tokens. */
    void tokensFor(String sub) {
        TestApp.ATLASSIAN_ACCEPTED.add(sub + "@x.fr:tok");
        tokens.save(sub, Tool.JIRA, sub + "@x.fr", "tok");
        tokens.save(sub, Tool.CONFLUENCE, sub + "@x.fr", "tok");
    }

    @BeforeEach
    void clean() {
        jdbc.sql("delete from project").update();
        jdbc.sql("delete from atlassian_token").update();
        jdbc.sql("delete from template_member").update();
        jdbc.sql("update project_template set reference_jira_project_key = null, reference_space_key = null, name_prefix = ''").update();
        com.anode.designer.FakeAtlassian.reset();
    }

    @Test
    void atlassianListsNeedTheUsersTokens() throws Exception {
        mvc.perform(get("/api/jira/projects").with(as("u1"))).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.tool").value("JIRA"));
        mvc.perform(get("/api/confluence/spaces").with(as("u1"))).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.tool").value("CONFLUENCE"));
    }

    @Test
    void listsJiraProjectsSpacesAndPagesWithTheUsersTokens() throws Exception {
        tokensFor("u1");
        mvc.perform(get("/api/jira/projects").with(as("u1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("TPL")).andExpect(jsonPath("$[1].key").value("PF"));
        // Two batches of spaces (cursor pagination), sorted by name.
        mvc.perform(get("/api/confluence/spaces").with(as("u1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].key").value("TP"));
        mvc.perform(get("/api/confluence/spaces/PF/pages").with(as("u1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[1].parentId").value("p1"))
                .andExpect(jsonPath("$[0].url").value(org.hamcrest.Matchers.endsWith("/wiki/spaces/PF/pages/p1")));
        mvc.perform(get("/api/confluence/spaces/NOPE/pages").with(as("u1"))).andExpect(status().isNotFound());
    }

    @Test
    void aTokenRevokedSinceItWasSavedIsMarkedRejectedAndAsksForANewOne() throws Exception {
        tokensFor("u1");
        TestApp.ATLASSIAN_ACCEPTED.clear();
        mvc.perform(get("/api/jira/projects").with(as("u1"))).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.tool").value("JIRA"));
        mvc.perform(get("/api/tokens").with(as("u1"))).andExpect(jsonPath("$[0].valid").value(false))
                .andExpect(jsonPath("$[1].valid").value(true));
    }

    @Test
    void linkedProjectIsStoredWithItsPagesListedOpenedAndDeleted() throws Exception {
        tokensFor("u1");
        String created = mvc.perform(post("/api/projects/linked").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":" Portail ","description":"Portail des fournisseurs","jiraProjectKey":"pf","spaceKey":"PF","pageIds":["p2","p1","p2"]}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("LINKED")).andExpect(jsonPath("$.creationStatus").value("READY"))
                .andExpect(jsonPath("$.phase").value("MAPPING")).andExpect(jsonPath("$.name").value("Portail"))
                .andExpect(jsonPath("$.jiraProjectKey").value("PF")).andExpect(jsonPath("$.confluenceSpaceKey").value("PF"))
                .andExpect(jsonPath("$.createdByName").value("User u1"))
                .andExpect(jsonPath("$.pages.length()").value(2))
                .andExpect(jsonPath("$.pages[0].title").value("Inscription")).andExpect(jsonPath("$.pages[1].title").value("Vision"))
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*?\"id\":(\\d+).*", "$1");

        // Shared: another user sees and opens it.
        mvc.perform(get("/api/projects").with(as("u2"))).andExpect(jsonPath("$[0].name").value("Portail"));
        mvc.perform(get("/api/projects/" + id).with(as("u2"))).andExpect(jsonPath("$.description").value("Portail des fournisseurs"));

        mvc.perform(delete("/api/projects/" + id).with(as("u2"))).andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/" + id).with(as("u1"))).andExpect(status().isNotFound());
        assertThat(jdbc.sql("select count(*) from project_page").query(Integer.class).single()).isZero();
    }

    @Test
    void linkingRefusesUnknownJiraProjectsAndPagesOutsideTheSpace() throws Exception {
        tokensFor("u1");
        mvc.perform(post("/api/projects/linked").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"jiraProjectKey\":\"NOPE\",\"spaceKey\":\"PF\",\"pageIds\":[\"p1\"]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Projet Jira introuvable : NOPE"));
        mvc.perform(post("/api/projects/linked").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"jiraProjectKey\":\"PF\",\"spaceKey\":\"PF\",\"pageIds\":[\"p9\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/projects/linked").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"jiraProjectKey\":\"PF\",\"spaceKey\":\"PF\",\"pageIds\":[]}"))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.sql("select count(*) from project").query(Integer.class).single()).isZero();
    }

    @Test
    void templateIsForAdminsAndItsReferencesAreChecked() throws Exception {
        mvc.perform(get("/api/admin/template").with(as("u1"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/template").with(as("a1", true))).andExpect(status().isOk())
                .andExpect(jsonPath("$.jiraTemplateKey").value("com.pyxis.greenhopper.jira:gh-simplified-kanban-classic"))
                .andExpect(jsonPath("$.specFolderName").value("Spécifications"))
                .andExpect(jsonPath("$.complete").value(false));

        tokensFor("a1");
        mvc.perform(put("/api/admin/template").with(as("a1", true)).contentType(MediaType.APPLICATION_JSON).content("""
                        {"referenceJiraProjectKey":"nope","jiraTemplateKey":"k","referenceSpaceKey":"TP","namePrefix":"MED - ","specFolderName":"Specs","members":[]}"""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Projet Jira de référence introuvable : NOPE"));
        mvc.perform(put("/api/admin/template").with(as("a1", true)).contentType(MediaType.APPLICATION_JSON).content("""
                        {"referenceJiraProjectKey":"tpl","jiraTemplateKey":"k","referenceSpaceKey":"TP","namePrefix":"MED - ","specFolderName":"Specs","members":[" b@x.fr ","","b@x.fr","c@x.fr"]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referenceJiraProjectKey").value("TPL")).andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.namePrefix").value("MED - ")).andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.updatedByName").value("User a1"));
        mvc.perform(get("/api/admin/template").with(as("a1", true))).andExpect(jsonPath("$.members[1]").value("c@x.fr"));
    }
}
