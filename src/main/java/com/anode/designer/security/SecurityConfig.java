package com.anode.designer.security;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keycloak (realm agentforge) bearer tokens on /api: issuer and signature checked, no audience (aud is "account").
 * Admin pages need the realm role designer-admin. Profile local: every request runs as a fixed fake user.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain api(HttpSecurity http, LocalUser localUser) throws Exception {
        http.csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/config").permitAll()
                        .requestMatchers("/api/admin/**").hasRole(Users.ADMIN_ROLE)
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(SecurityConfig::authentication)));
        if (localUser.enabled()) {
            http.addFilterBefore(new LocalUserFilter(localUser), BearerTokenAuthenticationFilter.class);
        }
        return http.build();
    }

    static AbstractAuthenticationToken authentication(Jwt jwt) {
        List<GrantedAuthority> authorities = Users.roles(jwt).stream()
                .<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }

    /** designer.local-user.*: enabled only by the local profile (application-local.yml). */
    @ConfigurationProperties("designer.local-user")
    public record LocalUser(boolean enabled, String sub, String username, String name, String email, boolean admin) {

        Jwt jwt() {
            return Jwt.withTokenValue("local").header("alg", "none").subject(sub).issuedAt(Instant.now())
                    .claim("preferred_username", username).claim("name", name).claim("email", email)
                    .claim("realm_access", Map.of("roles", admin ? List.of(Users.ADMIN_ROLE) : List.of())).build();
        }
    }

    /** Local profile only: authenticates every request as the configured fake user. */
    static final class LocalUserFilter extends OncePerRequestFilter {

        private final LocalUser user;

        LocalUserFilter(LocalUser user) {
            this.user = user;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                SecurityContextHolder.getContext().setAuthentication(authentication(user.jwt()));
            }
            chain.doFilter(request, response);
        }
    }
}
