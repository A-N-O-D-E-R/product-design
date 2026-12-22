package com.anode.designer;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Profile local: no Keycloak, every request is the fixed fake user (an admin). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(TestApp.class)
class LocalProfileTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        TestApp.properties(registry);
    }

    @Autowired
    MockMvc mvc;

    @Test
    void requestsRunAsTheLocalUser() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value("local-user"))
                .andExpect(jsonPath("$.name").value("Utilisateur local"))
                .andExpect(jsonPath("$.admin").value(true));
        mvc.perform(get("/api/admin/agents")).andExpect(status().isOk());
        mvc.perform(get("/api/config")).andExpect(jsonPath("$.auth").isEmpty());
    }
}
