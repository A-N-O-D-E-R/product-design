package com.anode.designer.atlassian;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.anode.designer.token.Tool;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

/**
 * Jira and Confluence administration calls used to create a project from the Template, with the user's own token.
 * Endpoints from the template-feasibility research (documented in Atlassian's REST v3 / v1 / v2 specs); the ones marked
 * [unverified] were not tried against a real site yet.
 */
@Component
public class AtlassianAdmin {

    /** A project role of a Jira project and its actors (group ids, user account ids). */
    public record RoleActors(String roleId, String name, List<String> groupIds, List<String> accountIds) {}

    private static final Duration COPY_TIMEOUT = Duration.ofMinutes(5);

    private final AtlassianClient atlassian;

    public AtlassianAdmin(AtlassianClient atlassian) {
        this.atlassian = atlassian;
    }

    // ---------- rights ----------

    /** Global "Administer Jira": needed to create a project. */
    public boolean canAdministerJira(String userSub) {
        return atlassian.call(userSub, Tool.JIRA, http -> http.get().uri("/rest/api/3/mypermissions?permissions=ADMINISTER")
                .retrieve().body(JsonNode.class).path("permissions").path("ADMINISTER").path("havePermission").asBoolean(false));
    }

    /** "Create space" for the user, from the current user's operations. [unverified: expand=operations] */
    public boolean canCreateSpace(String userSub) {
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> {
            for (JsonNode op : http.get().uri("/wiki/rest/api/user/current?expand=operations").retrieve().body(JsonNode.class).path("operations")) {
                if ("create".equals(op.path("operation").asString()) && "space".equals(op.path("targetType").asString())) {
                    return true;
                }
            }
            return false;
        });
    }

    // ---------- Jira ----------

    public String myAccountId(String userSub) {
        return atlassian.call(userSub, Tool.JIRA, http -> http.get().uri("/rest/api/3/myself").retrieve().body(JsonNode.class)
                .path("accountId").asString());
    }

    /** The project with this key: id and name. */
    public Optional<AtlassianClient.JiraProject> jiraProject(String userSub, String key) {
        return atlassian.jiraProject(userSub, key);
    }

    public String createJiraProject(String userSub, String key, String name, String templateKey, String leadAccountId) {
        Map<String, Object> body = Map.of("key", key, "name", name, "projectTypeKey", "software",
                "projectTemplateKey", templateKey, "leadAccountId", leadAccountId, "assigneeType", "UNASSIGNED");
        return atlassian.call(userSub, Tool.JIRA, http -> http.post().uri("/rest/api/3/project").body(body).retrieve()
                .body(JsonNode.class).path("id").asString());
    }

    /**
     * Gives the new project the reference project's issue type, issue type screen and workflow schemes (cannot be passed
     * with the template key at creation), and its permission and notification schemes. Idempotent (assignments).
     */
    public void copySchemes(String userSub, String referenceKey, String referenceId, String newKey, String newId) {
        atlassian.call(userSub, Tool.JIRA, http -> {
            String issueTypeScheme = http.get().uri("/rest/api/3/issuetypescheme/project?projectId={id}", referenceId).retrieve()
                    .body(JsonNode.class).path("values").path(0).path("issueTypeScheme").path("id").asString(null);
            if (issueTypeScheme != null) {
                http.put().uri("/rest/api/3/issuetypescheme/project")
                        .body(Map.of("issueTypeSchemeId", issueTypeScheme, "projectId", newId)).retrieve().toBodilessEntity();
            }
            String screenScheme = http.get().uri("/rest/api/3/issuetypescreenscheme/project?projectId={id}", referenceId).retrieve()
                    .body(JsonNode.class).path("values").path(0).path("issueTypeScreenScheme").path("id").asString(null);
            if (screenScheme != null) {
                http.put().uri("/rest/api/3/issuetypescreenscheme/project")
                        .body(Map.of("issueTypeScreenSchemeId", screenScheme, "projectId", newId)).retrieve().toBodilessEntity();
            }
            // The default workflow scheme has no id: nothing to assign then.
            JsonNode workflowScheme = http.get().uri("/rest/api/3/workflowscheme/project?projectId={id}", referenceId).retrieve()
                    .body(JsonNode.class).path("values").path(0).path("workflowScheme").path("id");
            if (workflowScheme.isNumber() || (workflowScheme.isString() && !workflowScheme.asString().isBlank())) {
                http.put().uri("/rest/api/3/workflowscheme/project")
                        .body(Map.of("workflowSchemeId", workflowScheme.asString(), "projectId", newId)).retrieve().toBodilessEntity();
            }
            long permissionScheme = http.get().uri("/rest/api/3/project/{key}/permissionscheme", referenceKey).retrieve()
                    .body(JsonNode.class).path("id").asLong();
            http.put().uri("/rest/api/3/project/{key}/permissionscheme", newKey).body(Map.of("id", permissionScheme))
                    .retrieve().toBodilessEntity();
            JsonNode notificationScheme = http.get().uri("/rest/api/3/project/{key}/notificationscheme", referenceKey).retrieve()
                    .body(JsonNode.class).path("id");
            if (!notificationScheme.isMissingNode() && !notificationScheme.isNull()) {
                http.put().uri("/rest/api/3/project/{key}", newKey).body(Map.of("notificationScheme", notificationScheme.asLong()))
                        .retrieve().toBodilessEntity();
            }
            return null;
        });
    }

    public List<RoleActors> roles(String userSub, String projectKey) {
        return atlassian.call(userSub, Tool.JIRA, http -> {
            List<RoleActors> roles = new ArrayList<>();
            JsonNode byName = http.get().uri("/rest/api/3/project/{key}/role", projectKey).retrieve().body(JsonNode.class);
            for (Map.Entry<String, JsonNode> role : byName.properties()) {
                String url = role.getValue().asString();
                String roleId = url.substring(url.lastIndexOf('/') + 1);
                JsonNode actors = http.get().uri("/rest/api/3/project/{key}/role/{id}", projectKey, roleId).retrieve()
                        .body(JsonNode.class).path("actors");
                List<String> groups = new ArrayList<>();
                List<String> users = new ArrayList<>();
                for (JsonNode actor : actors) {
                    if (actor.path("actorGroup").has("groupId")) {
                        groups.add(actor.path("actorGroup").path("groupId").asString());
                    } else if (actor.path("actorUser").has("accountId")) {
                        users.add(actor.path("actorUser").path("accountId").asString());
                    }
                }
                roles.add(new RoleActors(roleId, role.getKey(), groups, users));
            }
            return roles;
        });
    }

    /** Adds actors to a project role (only those missing: adding an existing actor is an error in Jira). */
    public void addRoleActors(String userSub, String projectKey, RoleActors current, List<String> groupIds, List<String> accountIds) {
        List<String> groups = groupIds.stream().filter(g -> !current.groupIds().contains(g)).distinct().toList();
        List<String> users = accountIds.stream().filter(u -> !current.accountIds().contains(u)).distinct().toList();
        if (groups.isEmpty() && users.isEmpty()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        if (!groups.isEmpty()) {
            body.put("groupId", groups);
        }
        if (!users.isEmpty()) {
            body.put("user", users);
        }
        atlassian.call(userSub, Tool.JIRA, http -> http.post().uri("/rest/api/3/project/{key}/role/{id}", projectKey, current.roleId())
                .body(body).retrieve().toBodilessEntity());
    }

    public Optional<String> accountIdByEmail(String userSub, String email) {
        return atlassian.call(userSub, Tool.JIRA, http -> {
            JsonNode users = http.get().uri("/rest/api/3/user/search?query={q}", email).retrieve().body(JsonNode.class);
            return users.isEmpty() ? Optional.<String>empty() : Optional.of(users.get(0).path("accountId").asString());
        });
    }

    // ---------- Confluence ----------

    /** v2 space by key: id and home page id. */
    public Optional<SpaceHome> spaceHome(String userSub, String key) {
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> {
            JsonNode results = http.get().uri("/wiki/api/v2/spaces?keys={key}", key).retrieve().body(JsonNode.class).path("results");
            return results.isEmpty() ? Optional.<SpaceHome>empty()
                    : Optional.of(new SpaceHome(results.get(0).path("id").asString(), results.get(0).path("homepageId").asString(null)));
        });
    }

    public record SpaceHome(String id, String homepageId) {}

    /** v1 space creation (works on every tenant; default space permissions until the roles are copied). */
    public void createSpace(String userSub, String key, String name, String description) {
        Map<String, Object> body = Map.of("key", key, "name", name,
                "description", Map.of("plain", Map.of("value", description, "representation", "plain")));
        atlassian.call(userSub, Tool.CONFLUENCE, http -> http.post().uri("/wiki/rest/api/space").body(body).retrieve().toBodilessEntity());
    }

    /** Whether a page with this title exists in the space (makes page copies idempotent). */
    public boolean pageExists(String userSub, String spaceKey, String title) {
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> !http.get()
                .uri("/wiki/rest/api/content?spaceKey={s}&title={t}&type=page", spaceKey, title).retrieve()
                .body(JsonNode.class).path("results").isEmpty());
    }

    /** Copies a page and its descendants under a parent of another space, and waits for Confluence's long task. */
    public void copyPageTree(String userSub, String pageId, String destinationParentId) {
        Map<String, Object> body = Map.of("destinationPageId", destinationParentId, "copyDescendants", true, "copyAttachments", true,
                "copyPermissions", false, "copyProperties", true, "copyLabels", true, "copyCustomContents", true);
        String task = atlassian.call(userSub, Tool.CONFLUENCE, http -> http.post().uri("/wiki/rest/api/content/{id}/pagehierarchy/copy", pageId)
                .body(body).retrieve().body(JsonNode.class).path("id").asString());
        Instant deadline = Instant.now().plus(COPY_TIMEOUT);
        while (true) {
            JsonNode state = atlassian.call(userSub, Tool.CONFLUENCE, http -> http.get().uri("/wiki/rest/api/longtask/{id}", task)
                    .retrieve().body(JsonNode.class));
            if (state.path("finished").asBoolean(false)) {
                if (!state.path("successful").asBoolean(true)) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Copie de page refusée par Confluence : " + state.path("messages"));
                }
                return;
            }
            if (Instant.now().isAfter(deadline)) {
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Copie de page trop longue dans Confluence");
            }
            sleep(2000);
        }
    }

    /** Role assignments of a space (RBAC tenants): principal type and id, and role id. */
    public List<JsonNode> roleAssignments(String userSub, String spaceId) {
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> {
            List<JsonNode> all = new ArrayList<>();
            http.get().uri("/wiki/api/v2/spaces/{id}/role-assignments?limit=250", spaceId).retrieve().body(JsonNode.class)
                    .path("results").forEach(all::add);
            return all;
        });
    }

    /**
     * Applies role assignments one by one (Confluence rejects a whole batch on one bad entry, e.g. an inactive user).
     * Returns how many were refused.
     */
    public int assignRoles(String userSub, String spaceId, List<JsonNode> assignments) {
        int refused = 0;
        for (JsonNode assignment : assignments) {
            Map<String, Object> entry = Map.of("principal", Map.of("principalType", assignment.path("principal").path("principalType").asString(),
                    "principalId", assignment.path("principal").path("principalId").asString()), "roleId", assignment.path("roleId").asString());
            try {
                atlassian.call(userSub, Tool.CONFLUENCE, http -> http.post().uri("/wiki/api/v2/spaces/{id}/role-assignments", spaceId)
                        .body(List.of(entry)).retrieve().toBodilessEntity());
            } catch (ResponseStatusException e) {
                if (e.getStatusCode().value() == HttpStatus.FORBIDDEN.value()) {
                    throw e;
                }
                refused++;
            }
        }
        return refused;
    }

    public String createFolder(String userSub, String spaceId, String parentId, String title) {
        Map<String, Object> body = new LinkedHashMap<>(Map.of("spaceId", spaceId, "title", title));
        if (parentId != null) {
            body.put("parentId", parentId);
        }
        return atlassian.call(userSub, Tool.CONFLUENCE, http -> http.post().uri("/wiki/api/v2/folders").body(body).retrieve()
                .body(JsonNode.class).path("id").asString());
    }

    /** Ids of the top-level pages of a space (children of its home page), in Confluence's order. */
    public List<AtlassianClient.Page> topLevelPages(String userSub, String spaceId, String homepageId) {
        return atlassian.pages(userSub, spaceId).stream()
                .filter(p -> homepageId != null ? homepageId.equals(p.parentId()) : p.parentId() == null)
                .filter(p -> !p.id().equals(homepageId))
                .sorted((a, b) -> Integer.compare(a.position() == null ? 0 : a.position(), b.position() == null ? 0 : b.position()))
                .toList();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
