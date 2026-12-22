package com.anode.designer.publishing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.anode.designer.atlassian.AtlassianClient;
import com.anode.designer.token.Tool;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;

import tools.jackson.databind.JsonNode;

/**
 * Confluence pages and Jira issues written as the user. Endpoints: Confluence v2 pages (create, read, update by version),
 * v1 attachments (PUT creates or updates by file name), Jira v3 issues. [unverified against a real site: attachment PUT,
 * createmeta issue types of the target project.]
 */
@Component
public class AtlassianPublishing {

    /** A page's current version: number, when and by whom (account id) it was made. */
    public record PageVersion(String id, int number, Instant createdAt, String authorId, String webui) {}

    public record IssueTypes(String epicId, String storyId) {}

    private final AtlassianClient atlassian;

    public AtlassianPublishing(AtlassianClient atlassian) {
        this.atlassian = atlassian;
    }

    // ---------- Confluence ----------

    /** Empty when the page no longer exists (deleted in Confluence). */
    public Optional<PageVersion> page(String userSub, String pageId) {
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> {
            try {
                return Optional.of(version(http.get().uri("/wiki/api/v2/pages/{id}", pageId).retrieve().body(JsonNode.class)));
            } catch (HttpClientErrorException.NotFound e) {
                return Optional.<PageVersion>empty();
            }
        });
    }

    public PageVersion createPage(String userSub, String spaceId, String parentId, String title, String storage) {
        Map<String, Object> body = new LinkedHashMap<>(Map.of("spaceId", spaceId, "status", "current", "title", title,
                "body", Map.of("representation", "storage", "value", storage)));
        if (parentId != null) {
            body.put("parentId", parentId);
        }
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> version(http.post().uri("/wiki/api/v2/pages").body(body).retrieve().body(JsonNode.class)));
    }

    public PageVersion updatePage(String userSub, String pageId, int newVersion, String title, String storage) {
        Map<String, Object> body = Map.of("id", pageId, "status", "current", "title", title,
                "body", Map.of("representation", "storage", "value", storage),
                "version", Map.of("number", newVersion, "message", "Publié par Designer"));
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> version(http.put().uri("/wiki/api/v2/pages/{id}", pageId).body(body).retrieve().body(JsonNode.class)));
    }

    /** Creates or replaces an attachment of that name. */
    public void attach(String userSub, String pageId, String fileName, byte[] content) {
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return fileName;
            }
        });
        form.add("minorEdit", "true");
        atlassian.call(userSub, Tool.CONFLUENCE, http -> http.put().uri("/wiki/rest/api/content/{id}/child/attachment", pageId)
                .header("X-Atlassian-Token", "no-check").contentType(MediaType.MULTIPART_FORM_DATA).body(form).retrieve().toBodilessEntity());
    }

    /** Display name of an Atlassian account, or the id when unknown. */
    public String userName(String userSub, String accountId) {
        if (accountId == null) {
            return "quelqu'un";
        }
        try {
            return atlassian.call(userSub, Tool.CONFLUENCE, http -> http.get().uri("/wiki/rest/api/user?accountId={id}", accountId).retrieve()
                    .body(JsonNode.class).path("displayName").asString(accountId));
        } catch (RuntimeException e) {
            return accountId;
        }
    }

    private static PageVersion version(JsonNode page) {
        JsonNode v = page.path("version");
        Instant at = v.path("createdAt").isMissingNode() || v.path("createdAt").isNull() ? null : Instant.parse(v.path("createdAt").asString());
        return new PageVersion(page.path("id").asString(), v.path("number").asInt(1), at, v.path("authorId").asString(null),
                page.path("_links").path("webui").asString(""));
    }

    // ---------- Jira ----------

    /** The project's epic type (hierarchy level 1) and story type ("Story", else the first standard type). */
    public IssueTypes issueTypes(String userSub, String projectKey) {
        return atlassian.call(userSub, Tool.JIRA, http -> {
            JsonNode page = http.get().uri("/rest/api/3/issue/createmeta/{key}/issuetypes", projectKey).retrieve().body(JsonNode.class);
            JsonNode types = page.has("issueTypes") ? page.path("issueTypes") : page.path("values");
            String epic = null, story = null, standard = null;
            for (JsonNode t : types) {
                if (t.path("subtask").asBoolean(false)) {
                    continue;
                }
                int level = t.path("hierarchyLevel").asInt(0);
                if (level == 1 && epic == null) {
                    epic = t.path("id").asString();
                } else if (level == 0) {
                    if (story == null && t.path("name").asString("").equalsIgnoreCase("Story")) {
                        story = t.path("id").asString();
                    }
                    if (standard == null) {
                        standard = t.path("id").asString();
                    }
                }
            }
            if (epic == null || (story == null && standard == null)) {
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                        "Le projet Jira " + projectKey + " n'a pas de type de ticket Epic ou Story");
            }
            return new IssueTypes(epic, story != null ? story : standard);
        });
    }

    /** Creates an issue (parentKey: the epic of a story); returns its key. */
    public String createIssue(String userSub, String projectKey, String typeId, String summary, String markdown, String parentKey) {
        Map<String, Object> fields = new LinkedHashMap<>(Map.of("project", Map.of("key", projectKey), "issuetype", Map.of("id", typeId),
                "summary", summary, "description", adf(markdown)));
        if (parentKey != null) {
            fields.put("parent", Map.of("key", parentKey));
        }
        return atlassian.call(userSub, Tool.JIRA, http -> http.post().uri("/rest/api/3/issue").body(Map.of("fields", fields)).retrieve()
                .body(JsonNode.class).path("key").asString());
    }

    public void updateIssue(String userSub, String key, String summary, String markdown) {
        atlassian.call(userSub, Tool.JIRA, http -> http.put().uri("/rest/api/3/issue/{key}", key)
                .body(Map.of("fields", Map.of("summary", summary, "description", adf(markdown)))).retrieve().toBodilessEntity());
    }

    /** Minimal Atlassian Document Format: paragraphs, and "- " lines as bullet lists. */
    static Map<String, Object> adf(String markdown) {
        List<Object> content = new ArrayList<>();
        List<Object> bullets = null;
        for (String line : (markdown == null ? "" : markdown).split("\\n")) {
            String text = line.strip();
            if (text.startsWith("- ") || text.startsWith("* ")) {
                if (bullets == null) {
                    bullets = new ArrayList<>();
                    content.add(Map.of("type", "bulletList", "content", bullets));
                }
                bullets.add(Map.of("type", "listItem", "content", List.of(paragraph(text.substring(2).strip()))));
            } else {
                bullets = null;
                if (!text.isEmpty()) {
                    content.add(paragraph(text.replaceAll("^#+\\s*", "")));
                }
            }
        }
        return Map.of("type", "doc", "version", 1, "content", content);
    }

    private static Map<String, Object> paragraph(String text) {
        return Map.of("type", "paragraph", "content", List.of(Map.of("type", "text", "text", text)));
    }
}
