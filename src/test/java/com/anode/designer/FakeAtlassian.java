package com.anode.designer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A stateful fake of the Jira and Confluence REST endpoints the app uses, behind one router. Accepts the email:token pairs
 * in {@link #ACCEPTED} (401 otherwise); {@link #ADMINS} may administer Jira and create spaces. Reference fixtures: Jira
 * projects PF and TPL (TPL has schemes and role actors), Confluence spaces PF (pages without home page) and TP (home page
 * h2 with two top-level pages). {@link #FAIL_ONCE} makes a named route answer 500 once.
 */
public final class FakeAtlassian {

    public static final Set<String> ACCEPTED = ConcurrentHashMap.newKeySet();
    public static final Set<String> ADMINS = ConcurrentHashMap.newKeySet();
    public static final Set<String> FAIL_ONCE = ConcurrentHashMap.newKeySet();
    /** "METHOD path" of the calls that changed something, in order. */
    public static final List<String> WRITES = new CopyOnWriteArrayList<>();
    /** Confluence pages created by the app: id → document (versions, body, attachments). */
    public static final Map<String, Doc> DOCS = new ConcurrentHashMap<>();
    /** Jira issues created: key → (type id, summary, parent key, description JSON). */
    public static final Map<String, Issue> ISSUES = new java.util.concurrent.ConcurrentSkipListMap<>();
    public static final java.util.concurrent.atomic.AtomicReference<String> LAST_UPLOAD = new java.util.concurrent.atomic.AtomicReference<>();

    public static final class Doc {
        public String id, title, parentId, spaceId, body, authorId = "acc-app";
        public int version = 1;
        public final List<String> attachments = new CopyOnWriteArrayList<>();
    }

    public record Issue(String typeId, String summary, String parentKey, String description) {}

    /** Someone edits the page directly in Confluence. */
    public static void editInConfluence(String pageId) {
        Doc d = DOCS.get(pageId);
        d.version++;
        d.authorId = "acc-marie";
    }

    /** Footer comments posted: "pageId|storage html". */
    public static final List<String> COMMENTS = new CopyOnWriteArrayList<>();

    record JiraProject(String id, String key, String name) {}

    record Space(String id, String key, String name, String homepageId) {}

    record Page(String id, String title, String parentId, int position, String spaceId) {}

    static final Map<String, JiraProject> JIRA = new ConcurrentHashMap<>();
    /** project key → role id → actors ("g:<groupId>" or "u:<accountId>"). */
    static final Map<String, Map<String, Set<String>>> ROLES = new ConcurrentHashMap<>();
    static final Map<String, String> ROLE_NAMES = Map.of("10002", "Administrators", "10003", "Members");
    static final Map<String, Space> SPACES = new ConcurrentHashMap<>();
    static final List<Page> PAGES = new CopyOnWriteArrayList<>();
    static final Map<String, String> USERS_BY_EMAIL = Map.of("b@x.fr", "acc-b");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static int counter;

    private FakeAtlassian() {}

    public static synchronized void reset() {
        ACCEPTED.clear();
        ADMINS.clear();
        FAIL_ONCE.clear();
        WRITES.clear();
        COMMENTS.clear();
        DOCS.clear();
        ISSUES.clear();
        LAST_UPLOAD.set(null);
        JIRA.clear();
        JIRA.put("PF", new JiraProject("10001", "PF", "Portail fournisseurs"));
        JIRA.put("TPL", new JiraProject("10002", "TPL", "Modèle Jira"));
        ROLES.clear();
        ROLES.put("PF", roles());
        ROLES.put("TPL", roles());
        ROLES.get("TPL").get("10002").add("g:g-admins");
        ROLES.get("TPL").get("10003").addAll(List.of("g:g-users", "u:acc-ref"));
        SPACES.clear();
        SPACES.put("PF", new Space("s1", "PF", "Portail fournisseurs", null));
        SPACES.put("TP", new Space("s2", "TP", "Modèle", "h2"));
        PAGES.clear();
        PAGES.addAll(List.of(new Page("p1", "Vision", null, 0, "s1"), new Page("p2", "Inscription", "p1", 0, "s1"),
                new Page("p3", "Archive", null, 1, "s1"), new Page("h2", "Accueil", null, 0, "s2"),
                new Page("t1", "Cadre récapitulatif", "h2", 0, "s2"), new Page("t3", "Détail", "t1", 0, "s2"),
                new Page("t2", "Architecture", "h2", 1, "s2")));
    }

    static {
        reset();
    }

    private static Map<String, Set<String>> roles() {
        Map<String, Set<String>> roles = new ConcurrentHashMap<>();
        ROLE_NAMES.keySet().forEach(id -> roles.put(id, new LinkedHashSet<>()));
        return roles;
    }

    // ---------- router ----------

    static void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getRawQuery() == null ? "" : java.net.URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
        String pair = pair(exchange);
        byte[] raw = exchange.getRequestBody().readAllBytes();
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        JsonNode body = raw.length == 0 || type == null || !type.contains("json") ? null : JSON.readTree(raw);
        if (type != null && type.startsWith("multipart/")) {
            LAST_UPLOAD.set(new String(raw, StandardCharsets.ISO_8859_1));
        }
        if (!method.equals("GET")) {
            WRITES.add(method + " " + path);
        }
        // who-am-I answers differently for refused tokens (Confluence: 200 anonymous)
        if (path.equals("/wiki/rest/api/user/current") && pair.endsWith(":anonymous")) {
            send(exchange, 200, "{\"type\":\"anonymous\",\"displayName\":\"Anonymous\"}");
            return;
        }
        if (!ACCEPTED.contains(pair)) {
            send(exchange, 401, "{}");
            return;
        }
        synchronized (FakeAtlassian.class) {
            route(exchange, method, path, query, pair, body);
        }
    }

    private static void route(HttpExchange x, String method, String path, String query, String pair, JsonNode body) throws IOException {
        Matcher m;
        String email = pair.split(":")[0];
        // ----- Jira -----
        if (path.equals("/rest/api/3/myself")) {
            send(x, 200, "{\"accountId\":\"" + account(pair) + "\",\"displayName\":\"Jira " + email + "\"}");
        } else if (path.equals("/rest/api/3/mypermissions")) {
            send(x, 200, "{\"permissions\":{\"ADMINISTER\":{\"havePermission\":" + ADMINS.contains(pair) + "}}}");
        } else if (path.equals("/rest/api/3/project/search")) {
            send(x, 200, "{\"isLast\":true,\"values\":[" + String.join(",", JIRA.values().stream().map(FakeAtlassian::json).toList()) + "]}");
        } else if (path.equals("/rest/api/3/project") && method.equals("POST")) {
            String key = body.path("key").asString();
            JiraProject created = new JiraProject(String.valueOf(20000 + ++counter), key, body.path("name").asString());
            JIRA.put(key, created);
            ROLES.put(key, roles());
            send(x, 201, "{\"id\":" + created.id() + ",\"key\":\"" + key + "\"}");
        } else if ((m = match("/rest/api/3/project/([^/]+)/role/(\\d+)", path)) != null) {
            Set<String> actors = ROLES.get(m.group(1)).get(m.group(2));
            if (method.equals("POST")) {
                List<String> adding = new ArrayList<>();
                body.path("groupId").forEach(g -> adding.add("g:" + g.asString()));
                body.path("user").forEach(u -> adding.add("u:" + u.asString()));
                if (adding.stream().anyMatch(actors::contains)) {
                    send(x, 400, "{\"errorMessages\":[\"already a member\"]}");
                    return;
                }
                actors.addAll(adding);
            }
            send(x, 200, "{\"actors\":[" + String.join(",", actors.stream().map(a -> a.startsWith("g:")
                    ? "{\"actorGroup\":{\"groupId\":\"" + a.substring(2) + "\"}}" : "{\"actorUser\":{\"accountId\":\"" + a.substring(2) + "\"}}").toList()) + "]}");
        } else if ((m = match("/rest/api/3/project/([^/]+)/role", path)) != null) {
            String key = m.group(1);
            send(x, 200, "{" + String.join(",", ROLE_NAMES.entrySet().stream()
                    .map(r -> "\"" + r.getValue() + "\":\"http://jira/rest/api/3/project/" + key + "/role/" + r.getKey() + "\"").toList()) + "}");
        } else if ((m = match("/rest/api/3/project/([^/]+)/permissionscheme", path)) != null) {
            send(x, 200, "{\"id\":800}");
        } else if ((m = match("/rest/api/3/project/([^/]+)/notificationscheme", path)) != null) {
            send(x, 200, "{\"id\":900}");
        } else if ((m = match("/rest/api/3/project/([^/]+)", path)) != null) {
            JiraProject p = JIRA.get(m.group(1));
            if (method.equals("PUT")) {
                send(x, 200, "{}");
            } else {
                send(x, p == null ? 404 : 200, p == null ? "{}" : json(p));
            }
        } else if (path.equals("/rest/api/3/issuetypescheme/project")) {
            send(x, 200, method.equals("PUT") ? "{}" : "{\"values\":[{\"issueTypeScheme\":{\"id\":\"500\"}}]}");
        } else if (path.equals("/rest/api/3/issuetypescreenscheme/project")) {
            send(x, 200, method.equals("PUT") ? "{}" : "{\"values\":[{\"issueTypeScreenScheme\":{\"id\":\"600\"}}]}");
        } else if (path.equals("/rest/api/3/workflowscheme/project")) {
            send(x, 200, method.equals("PUT") ? "{}" : "{\"values\":[{\"workflowScheme\":{\"id\":700}}]}");
        } else if (path.equals("/rest/api/3/user/search")) {
            String id = USERS_BY_EMAIL.get(query.replaceAll(".*query=([^&]+).*", "$1"));
            send(x, 200, id == null ? "[]" : "[{\"accountId\":\"" + id + "\"}]");
        // ----- Confluence -----
        } else if (path.equals("/wiki/rest/api/user/current")) {
            send(x, 200, "{\"type\":\"known\",\"accountId\":\"acc-c\",\"displayName\":\"Confluence " + email + "\",\"operations\":["
                    + (ADMINS.contains(pair) ? "{\"operation\":\"create\",\"targetType\":\"space\"}" : "") + "]}");
        } else if (path.equals("/wiki/rest/api/space") && method.equals("POST")) {
            String n = String.valueOf(++counter);
            Space space = new Space("sn" + n, body.path("key").asString(), body.path("name").asString(), "hn" + n);
            SPACES.put(space.key(), space);
            PAGES.add(new Page(space.homepageId(), "Accueil " + space.name(), null, 0, space.id()));
            send(x, 200, "{\"id\":\"" + space.id() + "\",\"key\":\"" + space.key() + "\"}");
        } else if (path.equals("/wiki/rest/api/content")) {
            String spaceKey = query.replaceAll(".*spaceKey=([^&]+).*", "$1");
            String title = query.replaceAll(".*title=([^&]+).*", "$1");
            Space space = SPACES.get(spaceKey);
            boolean found = space != null && PAGES.stream().anyMatch(p -> p.spaceId().equals(space.id()) && p.title().equals(title));
            send(x, 200, "{\"results\":[" + (found ? "{\"id\":\"x\"}" : "") + "]}");
        } else if ((m = match("/wiki/rest/api/content/([^/]+)/pagehierarchy/copy", path)) != null) {
            if (failOnce("copy", x)) {
                return;
            }
            String destination = body.path("destinationPageId").asString();
            Space target = SPACES.values().stream().filter(s -> destination.equals(s.homepageId())).findFirst().orElseThrow();
            copyTree(m.group(1), destination, target.id());
            send(x, 200, "{\"id\":\"task-" + ++counter + "\"}");
        } else if (match("/wiki/rest/api/longtask/[^/]+", path) != null) {
            send(x, 200, "{\"finished\":true,\"successful\":true}");
        } else if ((m = match("/wiki/api/v2/spaces/([^/]+)/pages", path)) != null) {
            String spaceId = m.group(1);
            send(x, 200, "{\"results\":[" + String.join(",", PAGES.stream().filter(p -> p.spaceId().equals(spaceId)).map(p -> "{\"id\":\"" + p.id()
                    + "\",\"title\":\"" + p.title() + "\",\"parentId\":" + (p.parentId() == null ? "null" : "\"" + p.parentId() + "\"")
                    + ",\"position\":" + p.position() + ",\"_links\":{\"webui\":\"/spaces/" + spaceKey(spaceId) + "/pages/" + p.id() + "\"}}").toList()) + "],\"_links\":{}}");
        } else if ((m = match("/wiki/api/v2/spaces/([^/]+)/role-assignments", path)) != null) {
            if (method.equals("POST")) {
                boolean inactive = body.toString().contains("inactive");
                send(x, inactive ? 400 : 200, inactive ? "{\"errors\":[{\"title\":\"inactive user\"}]}" : "{}");
            } else {
                send(x, 200, m.group(1).equals("s2") ? "{\"results\":[{\"principal\":{\"principalType\":\"GROUP\",\"principalId\":\"g-conf\"},\"roleId\":\"r1\"},"
                        + "{\"principal\":{\"principalType\":\"USER\",\"principalId\":\"inactive\"},\"roleId\":\"r2\"}]}" : "{\"results\":[]}");
            }
        } else if (path.equals("/wiki/api/v2/spaces")) {
            if (query.contains("keys=")) {
                Space s = SPACES.get(query.replaceAll(".*keys=([^&]+).*", "$1"));
                send(x, 200, "{\"results\":[" + (s == null ? "" : json(s)) + "]}");
            } else if (!query.contains("cursor=")) {
                // Two batches: the client must follow _links.next.
                send(x, 200, "{\"results\":[" + json(SPACES.get("PF")) + "],\"_links\":{\"next\":\"/wiki/api/v2/spaces?limit=250&cursor=b2%3D\"}}");
            } else {
                send(x, 200, "{\"results\":[" + String.join(",", SPACES.values().stream().filter(s -> !s.key().equals("PF")).map(FakeAtlassian::json).toList()) + "],\"_links\":{}}");
            }
        } else if (path.equals("/wiki/api/v2/pages") && method.equals("POST")) {
            Doc d = new Doc();
            d.id = "pg" + ++counter;
            d.title = body.path("title").asString();
            d.parentId = body.path("parentId").asString(null);
            d.spaceId = body.path("spaceId").asString();
            d.body = body.path("body").path("value").asString();
            d.authorId = "acc-app";
            DOCS.put(d.id, d);
            send(x, 200, docJson(d));
        } else if ((m = match("/wiki/api/v2/pages/([^/]+)", path)) != null && DOCS.containsKey(m.group(1))) {
            Doc d = DOCS.get(m.group(1));
            if (method.equals("PUT")) {
                if (body.path("version").path("number").asInt() != d.version + 1) {
                    send(x, 409, "{\"errors\":[{\"title\":\"version\"}]}");
                    return;
                }
                d.version++;
                d.title = body.path("title").asString();
                d.body = body.path("body").path("value").asString();
                d.authorId = "acc-app";
            }
            send(x, 200, docJson(d));
        } else if ((m = match("/wiki/rest/api/content/([^/]+)/child/attachment", path)) != null && method.equals("PUT")) {
            String upload = LAST_UPLOAD.get();
            String name = upload.replaceAll("(?s).*filename=\"([^\"]+)\".*", "$1");
            DOCS.get(m.group(1)).attachments.add(name);
            send(x, 200, "{\"results\":[{\"title\":\"" + name + "\"}]}");
        } else if (path.equals("/wiki/rest/api/user")) {
            send(x, 200, "{\"displayName\":\"Marie Curie\"}");
        } else if ((m = match("/rest/api/3/issue/createmeta/([^/]+)/issuetypes", path)) != null) {
            send(x, 200, "{\"issueTypes\":[{\"id\":\"1\",\"name\":\"Sous-tâche\",\"subtask\":true,\"hierarchyLevel\":-1},"
                    + "{\"id\":\"2\",\"name\":\"Tâche\",\"subtask\":false,\"hierarchyLevel\":0},{\"id\":\"3\",\"name\":\"Story\",\"subtask\":false,\"hierarchyLevel\":0},"
                    + "{\"id\":\"4\",\"name\":\"Epic\",\"subtask\":false,\"hierarchyLevel\":1}]}");
        } else if (path.equals("/rest/api/3/issue") && method.equals("POST")) {
            JsonNode fields = body.path("fields");
            String key = fields.path("project").path("key").asString() + "-" + (ISSUES.size() + 1);
            ISSUES.put(key, new Issue(fields.path("issuetype").path("id").asString(), fields.path("summary").asString(),
                    fields.path("parent").path("key").asString(null), fields.path("description").toString()));
            send(x, 201, "{\"key\":\"" + key + "\"}");
        } else if ((m = match("/rest/api/3/issue/([^/]+)", path)) != null && method.equals("PUT")) {
            Issue old = ISSUES.get(m.group(1));
            JsonNode fields = body.path("fields");
            ISSUES.put(m.group(1), new Issue(old.typeId(), fields.path("summary").asString(), old.parentKey(), fields.path("description").toString()));
            send(x, 204, "");
        } else if ((m = match("/wiki/api/v2/pages/([^/]+)", path)) != null) {
            String id = m.group(1);
            Page page = PAGES.stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
            send(x, page == null ? 404 : 200, page == null ? "{}" : "{\"id\":\"" + id + "\",\"title\":\"" + page.title()
                    + "\",\"body\":{\"storage\":{\"value\":\"<h1>" + page.title() + "</h1><p>Contenu de " + page.title() + " &amp; règles.</p>\"}}}");
        } else if (path.equals("/wiki/api/v2/footer-comments") && method.equals("POST")) {
            COMMENTS.add(body.path("pageId").asString() + "|" + body.path("body").path("value").asString());
            send(x, 200, "{\"id\":\"cm" + ++counter + "\"}");
        } else if (path.equals("/wiki/api/v2/folders") && method.equals("POST")) {
            if (failOnce("folder", x)) {
                return;
            }
            send(x, 200, "{\"id\":\"f" + ++counter + "\"}");
        } else {
            send(x, 404, "{}");
        }
    }

    private static void copyTree(String pageId, String parentId, String spaceId) {
        Page source = PAGES.stream().filter(p -> p.id().equals(pageId)).findFirst().orElseThrow();
        String copyId = "c" + ++counter;
        int position = (int) PAGES.stream().filter(p -> parentId.equals(p.parentId())).count();
        PAGES.add(new Page(copyId, source.title(), parentId, position, spaceId));
        for (Page child : PAGES.stream().filter(p -> pageId.equals(p.parentId())).toList()) {
            copyTree(child.id(), copyId, spaceId);
        }
    }

    /** Titles of a space's pages under its home page, in order (for assertions). */
    public static List<String> topLevelTitles(String spaceKey) {
        Space space = SPACES.get(spaceKey);
        return PAGES.stream().filter(p -> p.spaceId().equals(space.id()) && space.homepageId().equals(p.parentId()))
                .sorted((a, b) -> Integer.compare(a.position(), b.position())).map(Page::title).toList();
    }

    public static Set<String> roleActors(String projectKey, String roleId) {
        return ROLES.get(projectKey).get(roleId);
    }

    public static boolean hasPage(String spaceKey, String title) {
        Space space = SPACES.get(spaceKey);
        return space != null && PAGES.stream().anyMatch(p -> p.spaceId().equals(space.id()) && p.title().equals(title));
    }

    private static boolean failOnce(String name, HttpExchange x) throws IOException {
        if (FAIL_ONCE.remove(name)) {
            send(x, 500, "{\"message\":\"panne simulée\"}");
            return true;
        }
        return false;
    }

    private static String docJson(Doc d) {
        return "{\"id\":\"" + d.id + "\",\"title\":\"" + d.title + "\",\"version\":{\"number\":" + d.version
                + ",\"createdAt\":\"2026-12-22T10:00:00Z\",\"authorId\":\"" + d.authorId + "\"},\"_links\":{\"webui\":\"/spaces/x/pages/" + d.id + "\"}}";
    }

    private static String spaceKey(String spaceId) {
        return SPACES.values().stream().filter(s -> s.id().equals(spaceId)).map(Space::key).findFirst().orElse("?");
    }

    static String account(String pair) {
        return "acc-" + Integer.toHexString(pair.hashCode());
    }

    private static Matcher match(String regex, String path) {
        Matcher m = Pattern.compile(regex).matcher(path);
        return m.matches() ? m : null;
    }

    private static String json(JiraProject p) {
        return "{\"id\":\"" + p.id() + "\",\"key\":\"" + p.key() + "\",\"name\":\"" + p.name() + "\"}";
    }

    private static String json(Space s) {
        return "{\"id\":\"" + s.id() + "\",\"key\":\"" + s.key() + "\",\"name\":\"" + s.name() + "\",\"homepageId\":"
                + (s.homepageId() == null ? "null" : "\"" + s.homepageId() + "\"") + "}";
    }

    private static String pair(HttpExchange exchange) {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (auth == null || !auth.startsWith("Basic ")) {
            return "";
        }
        return new String(Base64.getDecoder().decode(auth.substring(6)), StandardCharsets.UTF_8);
    }

    static void send(HttpExchange exchange, int status, String json) throws IOException {
        if (status == 204) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
