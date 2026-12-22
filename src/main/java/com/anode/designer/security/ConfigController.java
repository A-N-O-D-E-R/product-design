package com.anode.designer.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public: how the front signs in (Keycloak issuer and client), or null auth when the local fake user is on. */
@RestController
public class ConfigController {

    public record Auth(String authority, String clientId) {}

    public record Config(Auth auth) {}

    private final Config config;

    public ConfigController(SecurityConfig.LocalUser localUser,
                            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
                            @Value("${designer.auth.client-id}") String clientId) {
        this.config = new Config(localUser.enabled() ? null : new Auth(issuer, clientId));
    }

    @GetMapping("/api/config")
    public Config config() {
        return config;
    }
}
