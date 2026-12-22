package com.anode.designer.token;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Asks Atlassian whose account a token belongs to: Jira GET /rest/api/3/myself, Confluence GET
 * /wiki/rest/api/user/current (Confluence may answer 200 with an anonymous user: only type=known with an accountId counts).
 * Unscoped tokens only: they work on the site URL with basic auth.
 */
@Component
public class AtlassianAccounts {

    /** The account a token authenticates as. */
    public record Account(String accountId, String displayName) {}

    private final RestClient http;
    private final boolean configured;

    public AtlassianAccounts(RestClient.Builder builder, @Value("${designer.atlassian.site-url:}") String siteUrl) {
        this.configured = !siteUrl.isBlank();
        this.http = builder.baseUrl(siteUrl).build();
    }

    /** Empty when Atlassian refuses the email/token pair (401, 403, anonymous user). */
    @SuppressWarnings("unchecked")
    public Optional<Account> whoAmI(Tool tool, String email, String token) {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Site Atlassian non configuré (designer.atlassian.site-url)");
        }
        String path = tool == Tool.JIRA ? "/rest/api/3/myself" : "/wiki/rest/api/user/current";
        Map<String, Object> body;
        try {
            body = http.get().uri(path).header("Authorization", basic(email, token)).header("Accept", "application/json")
                    .retrieve()
                    .onStatus(s -> s.value() == 401 || s.value() == 403, (req, res) -> { throw new Refused(); })
                    .body(Map.class);
        } catch (Refused e) {
            return Optional.empty();
        } catch (RestClientException e) {
            org.slf4j.LoggerFactory.getLogger(AtlassianAccounts.class).warn("{} : {}", tool.label(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, tool.label() + " injoignable, réessayez");
        }
        if (body == null || isBlank(body.get("accountId"))) {
            return Optional.empty();
        }
        if (tool == Tool.CONFLUENCE && !"known".equals(body.get("type"))) {
            return Optional.empty();
        }
        Object name = body.getOrDefault("displayName", body.get("publicName"));
        return Optional.of(new Account(String.valueOf(body.get("accountId")), name == null ? null : String.valueOf(name)));
    }

    static String basic(String email, String token) {
        return "Basic " + Base64.getEncoder().encodeToString((email + ":" + token).getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isBlank(Object value) {
        return value == null || String.valueOf(value).isBlank();
    }

    private static final class Refused extends RuntimeException {
        Refused() {
            super(null, null, false, false);
        }
    }
}
