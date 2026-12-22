package com.anode.designer.atlassian;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import com.anode.designer.token.Credentials;
import com.anode.designer.token.TokenRequiredException;
import com.anode.designer.token.TokenService;
import com.anode.designer.token.Tool;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

/**
 * Jira and Confluence calls on behalf of one user, with that user's own token (basic auth on the site URL, unscoped
 * tokens). A 401 marks the token rejected and answers 428 so the user enters a new one; a 403 is Atlassian refusing the
 * action to this account.
 */
@Component
public class AtlassianClient {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AtlassianClient.class);

    public record JiraProject(String id, String key, String name) {}

    public record Space(String id, String key, String name) {}

    /** A Confluence page; parentId is null (or a non-page) for top-level pages. */
    public record Page(String id, String title, String parentId, Integer position, String url) {}

    private static final int MAX_BATCHES = 40;

    private final TokenService tokens;
    private final RestClient.Builder builder;
    private final String siteUrl;

    public AtlassianClient(TokenService tokens, RestClient.Builder builder, @Value("${designer.atlassian.site-url:}") String siteUrl) {
        this.tokens = tokens;
        this.builder = builder;
        this.siteUrl = siteUrl.replaceAll("/+$", "");
    }

    public List<JiraProject> jiraProjects(String userSub) {
        return call(userSub, Tool.JIRA, http -> {
            List<JiraProject> all = new ArrayList<>();
            for (int start = 0, batch = 0; batch < MAX_BATCHES; batch++) {
                JsonNode page = http.get().uri("/rest/api/3/project/search?startAt={s}&maxResults=50", start).retrieve().body(JsonNode.class);
                page.path("values").forEach(p -> all.add(jiraProject(p)));
                start += page.path("values").size();
                if (page.path("isLast").asBoolean(true) || page.path("values").isEmpty()) {
                    break;
                }
            }
            all.sort(Comparator.comparing(JiraProject::name, String.CASE_INSENSITIVE_ORDER));
            return all;
        });
    }

    public Optional<JiraProject> jiraProject(String userSub, String key) {
        return call(userSub, Tool.JIRA, http -> {
            try {
                return Optional.of(jiraProject(http.get().uri("/rest/api/3/project/{key}", key).retrieve().body(JsonNode.class)));
            } catch (HttpClientErrorException.NotFound e) {
                return Optional.empty();
            }
        });
    }

    public List<Space> spaces(String userSub) {
        return call(userSub, Tool.CONFLUENCE, http -> {
            List<Space> all = new ArrayList<>();
            follow(http, "/wiki/api/v2/spaces?limit=250", node -> all.add(space(node)));
            all.sort(Comparator.comparing(Space::name, String.CASE_INSENSITIVE_ORDER));
            return all;
        });
    }

    public Optional<Space> space(String userSub, String key) {
        return call(userSub, Tool.CONFLUENCE, http -> {
            JsonNode results = http.get().uri("/wiki/api/v2/spaces?keys={key}", key).retrieve().body(JsonNode.class).path("results");
            return results.isEmpty() ? Optional.<Space>empty() : Optional.of(space(results.get(0)));
        });
    }

    /** All current pages of a space, in no particular order (parentId and position give the tree). */
    public List<Page> pages(String userSub, String spaceId) {
        return call(userSub, Tool.CONFLUENCE, http -> {
            List<Page> all = new ArrayList<>();
            follow(http, "/wiki/api/v2/spaces/" + UriUtils.encodePathSegment(spaceId, StandardCharsets.UTF_8) + "/pages?limit=250&status=current", node -> all.add(new Page(
                    node.path("id").asString(), node.path("title").asString(), blankToNull(node.path("parentId").asString(null)),
                    node.path("position").isNumber() ? node.path("position").asInt() : null,
                    siteUrl + "/wiki" + node.path("_links").path("webui").asString(""))));
            return all;
        });
    }

    /** A page's text (storage format with the markup removed), for the agent. */
    public String pageText(String userSub, String pageId) {
        return call(userSub, Tool.CONFLUENCE, http -> {
            String storage = http.get().uri("/wiki/api/v2/pages/{id}?body-format=storage", pageId).retrieve().body(JsonNode.class)
                    .path("body").path("storage").path("value").asString("");
            return storage.replaceAll("(?i)</(p|h[1-6]|li|tr|div)>", "\n").replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]+>", " ")
                    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                    .replaceAll("[ \t]+", " ").replaceAll("\\n\\s*\\n+", "\n\n").strip();
        });
    }

    /** Adds a footer comment (storage-format HTML) at the bottom of a page, as the user. */
    public void footerComment(String userSub, String pageId, String storageHtml) {
        call(userSub, Tool.CONFLUENCE, http -> http.post().uri("/wiki/api/v2/footer-comments")
                .body(java.util.Map.of("pageId", pageId, "body", java.util.Map.of("representation", "storage", "value", storageHtml)))
                .retrieve().toBodilessEntity());
    }

    /** Runs Atlassian calls with the user's token for the tool, mapping Atlassian's refusals. */
    public <T> T call(String userSub, Tool tool, Function<RestClient, T> action) {
        if (siteUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Site Atlassian non configuré (designer.atlassian.site-url)");
        }
        Credentials credentials = tokens.credentials(userSub, tool);
        RestClient http = builder.clone().baseUrl(siteUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Basic " + Base64.getEncoder()
                        .encodeToString((credentials.email() + ":" + credentials.token()).getBytes(StandardCharsets.UTF_8)))
                .defaultHeader(HttpHeaders.ACCEPT, "application/json").build();
        try {
            return action.apply(http);
        } catch (HttpClientErrorException.Unauthorized e) {
            tokens.markRejected(userSub, tool);
            throw new TokenRequiredException(tool);
        } catch (HttpClientErrorException.Forbidden e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, tool.label() + " refuse cette action à votre compte");
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Introuvable dans " + tool.label());
        } catch (ResourceAccessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, tool.label() + " injoignable, réessayez plus tard");
        } catch (HttpStatusCodeException e) {
            // Atlassian's response body stays in the logs, not in the browser.
            log.warn("{} a répondu {} : {}", tool.label(), e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, tool.label() + " a refusé la demande (erreur " + e.getStatusCode().value() + ")");
        } catch (RestClientException e) {
            log.warn("{} : {}", tool.label(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, tool.label() + " : erreur de communication, réessayez");
        }
    }

    /** Confluence v2 cursor pagination: follows _links.next. */
    private void follow(RestClient http, String first, java.util.function.Consumer<JsonNode> each) {
        String next = first;
        for (int batch = 0; next != null && batch < MAX_BATCHES; batch++) {
            JsonNode page = http.get().uri(URI.create(siteUrl + next)).retrieve().body(JsonNode.class);
            page.path("results").forEach(each);
            next = blankToNull(page.path("_links").path("next").asString(null));
        }
    }

    private static JiraProject jiraProject(JsonNode p) {
        return new JiraProject(p.path("id").asString(), p.path("key").asString(), p.path("name").asString());
    }

    private static Space space(JsonNode s) {
        return new Space(s.path("id").asString(), s.path("key").asString(), s.path("name").asString());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
