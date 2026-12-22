package com.anode.designer.security;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** Maps the Keycloak JWT to the signed-in user and its roles. */
@Component
public class Users {

    public static final String ADMIN_ROLE = "designer-admin";

    public CurrentUser current() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token)) {
            throw new IllegalStateException("No signed-in user");
        }
        return from(token.getToken());
    }

    public static CurrentUser from(Jwt jwt) {
        String username = jwt.getClaimAsString("preferred_username");
        String name = jwt.getClaimAsString("name");
        return new CurrentUser(jwt.getSubject(), username, name == null || name.isBlank() ? username : name,
                jwt.getClaimAsString("email"), roles(jwt).contains(ADMIN_ROLE));
    }

    /** Realm roles, from the realm_access.roles claim. */
    public static Collection<String> roles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream().map(String::valueOf).toList();
    }
}
