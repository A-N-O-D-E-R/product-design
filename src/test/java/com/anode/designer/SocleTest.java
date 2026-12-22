package com.anode.designer;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestApp.class)
class SocleTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        TestApp.properties(registry);
    }

    @Autowired
    MockMvc mvc;

    static RequestPostProcessor user(boolean admin) {
        List<String> roles = admin ? List.of("designer-admin") : List.of();
        var post = jwt().jwt(j -> j.subject("sub-42").claim("preferred_username", "alice").claim("name", "Alice Martin")
                .claim("email", "alice@example.com").claim("realm_access", Map.of("roles", roles)));
        return admin ? post.authorities(new SimpleGrantedAuthority("ROLE_designer-admin")) : post.authorities(List.of());
    }

    @Test
    void apiNeedsAToken() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void meComesFromTheKeycloakToken() throws Exception {
        mvc.perform(get("/api/me").with(user(false))).andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value("sub-42"))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.name").value("Alice Martin"))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.admin").value(false));
        mvc.perform(get("/api/me").with(user(true))).andExpect(jsonPath("$.admin").value(true));
    }

    @Test
    void agentsStatusIsForAdminsAndNamesMissingAgents() throws Exception {
        TestApp.AGENTS.set("""
                {"data":[{"id":"a1","name":"designer-framing","model":"anthropic:claude-opus-5-5"},{"id":"a2","name":"other"}]}""");
        mvc.perform(get("/api/admin/agents").with(user(false))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/agents").with(user(true))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("framing"))
                .andExpect(jsonPath("$[0].state").value("FOUND"))
                .andExpect(jsonPath("$[0].model").value("anthropic:claude-opus-5-5"))
                .andExpect(jsonPath("$[1].state").value("MISSING"))
                .andExpect(jsonPath("$[1].message").value("Agent « designer-research » introuvable ou non publié pour cette clé"))
                .andExpect(jsonPath("$[2].state").value("MISSING"));
    }

    @Test
    void configTellsTheFrontHowToSignIn() throws Exception {
        mvc.perform(get("/api/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.auth.authority").value("http://localhost:8180/realms/agentforge"))
                .andExpect(jsonPath("$.auth.clientId").value("designer"));
    }

    @Test
    void deepLinksOfTheFrontGetIndexHtml() throws Exception {
        mvc.perform(get("/projets/12")).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl("/index.html"));
        mvc.perform(get("/assets/app.js")).andExpect(status().isNotFound());
    }

    @Test
    void unknownPathsAreNotApiErrors() throws Exception {
        mvc.perform(get("/api/nothing").with(user(false))).andExpect(status().isNotFound());
    }
}
