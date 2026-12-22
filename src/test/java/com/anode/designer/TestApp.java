package com.anode.designer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Test wiring: one Postgres 17 container for the whole JVM (@ServiceConnection), and one local HTTP server playing the
 * AgentForge remote API (GET /agents answer set by tests) and the Atlassian site ({@link FakeAtlassian}).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestApp {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    /** JSON body of the fake AgentForge's GET /agents. */
    public static final AtomicReference<String> AGENTS = new AtomicReference<>("{\"data\":[]}");
    /** email:token pairs the fake Atlassian accepts; the token "anonymous" gets Confluence's 200-anonymous answer. */
    public static final Set<String> ATLASSIAN_ACCEPTED = FakeAtlassian.ACCEPTED;
    /** Run replies the fake AgentForge gives, in order: the agent's text, or "STATUS:<run status>" (e.g. PENDING_APPROVAL). */
    public static final java.util.Deque<String> AGENT_REPLIES = new java.util.concurrent.ConcurrentLinkedDeque<>();
    /** Runs received: agent, instructions, message, user. */
    public static final java.util.List<AgentRun> AGENT_RUNS = new java.util.concurrent.CopyOnWriteArrayList<>();

    public record AgentRun(String agent, String instructions, String message, String user) {}

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();
    private static HttpServer server;

    private static void agentForge(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (exchange.getRequestMethod().equals("GET")) {
            FakeAtlassian.send(exchange, 200, AGENTS.get());
            return;
        }
        String agent = java.net.URLDecoder.decode(path.split("/")[2], java.nio.charset.StandardCharsets.UTF_8);
        tools.jackson.databind.JsonNode body = JSON.readTree(exchange.getRequestBody().readAllBytes());
        AGENT_RUNS.add(new AgentRun(agent, body.path("instructions").asString(), body.path("message").asString(), body.path("user").asString(null)));
        String reply = AGENT_REPLIES.poll();
        if (reply == null) {
            FakeAtlassian.send(exchange, 500, "{\"error\":{\"message\":\"no reply queued\",\"type\":\"server_error\"}}");
            return;
        }
        if (reply.startsWith("SLOW:")) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            reply = reply.substring(5);
        }
        String status = reply.startsWith("STATUS:") ? reply.substring(7) : "COMPLETED";
        java.util.Map<String, Object> run = new java.util.LinkedHashMap<>();
        run.put("id", "run-" + AGENT_RUNS.size());
        run.put("status", status);
        run.put("responseText", reply.startsWith("STATUS:") ? "" : reply);
        run.put("promptTokens", 10);
        run.put("completionTokens", 5);
        run.put("toolCalls", 0);
        FakeAtlassian.send(exchange, 200, JSON.writeValueAsString(run));
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return POSTGRES;
    }

    /** Call from each test class's @DynamicPropertySource. */
    public static synchronized void properties(DynamicPropertyRegistry registry) throws IOException {
        if (server == null) {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/agents", TestApp::agentForge);
            server.createContext("/rest", FakeAtlassian::handle);
            server.createContext("/wiki", FakeAtlassian::handle);
            server.start();
        }
        String url = "http://localhost:" + server.getAddress().getPort();
        registry.add("agentforge.client.base-url", () -> url);
        registry.add("agentforge.client.api-key", () -> "af_test_key");
        registry.add("designer.atlassian.site-url", () -> url);
        registry.add("designer.token-key", () -> "test-token-key");
    }
}
