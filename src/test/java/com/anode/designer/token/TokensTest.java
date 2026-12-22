package com.anode.designer.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
class TokensTest {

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
        return jwt().jwt(j -> j.subject(sub).claim("preferred_username", sub).claim("realm_access", Map.of("roles", List.of())))
                .authorities(List.of());
    }

    static String body(String email, String token) {
        return "{\"email\":\"" + email + "\",\"token\":\"" + token + "\"}";
    }

    @BeforeEach
    void clean() {
        jdbc.sql("delete from atlassian_token").update();
        TestApp.ATLASSIAN_ACCEPTED.clear();
    }

    @Test
    void noTokensAtFirst() throws Exception {
        mvc.perform(get("/api/tokens").with(as("u1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tool").value("JIRA")).andExpect(jsonPath("$[0].present").value(false))
                .andExpect(jsonPath("$[1].tool").value("CONFLUENCE")).andExpect(jsonPath("$[1].present").value(false));
    }

    @Test
    void refusedTokenIsNotStored() throws Exception {
        mvc.perform(put("/api/tokens/jira").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content(body("a@x.fr", "bad")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("jeton sans portée")));
        assertThat(jdbc.sql("select count(*) from atlassian_token").query(Integer.class).single()).isZero();
    }

    @Test
    void confluenceAnonymousAnswerIsARefusal() throws Exception {
        mvc.perform(put("/api/tokens/confluence").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content(body("a@x.fr", "anonymous")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void acceptedTokenIsEncryptedAndNeverReturned() throws Exception {
        TestApp.ATLASSIAN_ACCEPTED.add("a@x.fr:SECRET-JIRA-123");
        String response = mvc.perform(put("/api/tokens/jira").with(as("u1")).contentType(MediaType.APPLICATION_JSON)
                        .content(body(" a@x.fr ", " SECRET-JIRA-123 ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.present").value(true)).andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.email").value("a@x.fr")).andExpect(jsonPath("$.displayName").value("Jira a@x.fr"))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("SECRET");
        String stored = jdbc.sql("select token_encrypted from atlassian_token").query(String.class).single();
        assertThat(stored).doesNotContain("SECRET");
        assertThat(mvc.perform(get("/api/tokens").with(as("u1"))).andReturn().getResponse().getContentAsString()).doesNotContain("SECRET");
        assertThat(mvc.perform(get("/api/me").with(as("u1"))).andExpect(jsonPath("$.tokens[0].present").value(true))
                .andReturn().getResponse().getContentAsString()).doesNotContain("SECRET");
        assertThat(tokens.credentials("u1", Tool.JIRA).token()).isEqualTo("SECRET-JIRA-123");
    }

    @Test
    void checkMarksARevokedTokenRejectedAndAnActionThenNeedsANewOne() throws Exception {
        TestApp.ATLASSIAN_ACCEPTED.add("a@x.fr:tok");
        mvc.perform(put("/api/tokens/confluence").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content(body("a@x.fr", "tok")))
                .andExpect(jsonPath("$.displayName").value("Confluence a@x.fr"));
        mvc.perform(post("/api/tokens/confluence/check").with(as("u1"))).andExpect(jsonPath("$.valid").value(true));

        TestApp.ATLASSIAN_ACCEPTED.clear();
        mvc.perform(post("/api/tokens/confluence/check").with(as("u1")))
                .andExpect(jsonPath("$.present").value(true)).andExpect(jsonPath("$.valid").value(false));
        assertThatThrownBy(() -> tokens.credentials("u1", Tool.CONFLUENCE)).isInstanceOf(TokenRequiredException.class)
                .extracting(e -> ((TokenRequiredException) e).tool()).isEqualTo(Tool.CONFLUENCE);
    }

    @Test
    void tokensBelongToTheirUserAndCanBeDeleted() throws Exception {
        TestApp.ATLASSIAN_ACCEPTED.add("a@x.fr:tok");
        mvc.perform(put("/api/tokens/jira").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content(body("a@x.fr", "tok")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/tokens").with(as("u2"))).andExpect(jsonPath("$[0].present").value(false));
        mvc.perform(delete("/api/tokens/jira").with(as("u1"))).andExpect(status().isNoContent());
        mvc.perform(get("/api/tokens").with(as("u1"))).andExpect(jsonPath("$[0].present").value(false));
    }

    @Test
    void undecryptableTokenCountsAsMissing() throws Exception {
        TestApp.ATLASSIAN_ACCEPTED.add("a@x.fr:tok");
        mvc.perform(put("/api/tokens/jira").with(as("u1")).contentType(MediaType.APPLICATION_JSON).content(body("a@x.fr", "tok")));
        jdbc.sql("update atlassian_token set token_encrypted = 'AAAA'").update();
        mvc.perform(get("/api/tokens").with(as("u1"))).andExpect(jsonPath("$[0].present").value(false));
        assertThatThrownBy(() -> tokens.credentials("u1", Tool.JIRA)).isInstanceOf(TokenRequiredException.class);
    }

    @Test
    void unknownToolIs404() throws Exception {
        mvc.perform(delete("/api/tokens/github").with(as("u1"))).andExpect(status().isNotFound());
    }

    @Test
    void keyIsMandatoryOutsideLocal() {
        assertThatThrownBy(() -> new TokenCipher("", false)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DESIGNER_TOKEN_KEY");
        TokenCipher local = new TokenCipher("", true);
        assertThat(local.decrypt(local.encrypt("x"))).contains("x");
        assertThat(new TokenCipher("other", false).decrypt(local.encrypt("x"))).isEmpty();
    }
}
