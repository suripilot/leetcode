package com.leetcode150.identity.internal.rbac;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import com.leetcode150.common.web.CorrelationIds;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserRoleClientTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String USERS_PATH = "/internal/v1/users/";
    private static final Map<String, List<String>> PERMISSIONS_BY_ROLE = Map.of(
            "FREE_USER", List.of("PROBLEM_VIEW", "SOLUTION_SUBMIT", "SOLUTION_EXECUTE"),
            "SUPER_ADMIN", List.of("ROLE_MANAGE", "USER_MANAGE", "PROBLEM_VIEW"));

    private HttpServer server;
    private String baseUrl;
    private final Map<UUID, Set<String>> rolesByUser = new ConcurrentHashMap<>();
    private final AtomicInteger requestCount = new AtomicInteger();
    private volatile boolean failWith500;
    private volatile String lastServiceToken;
    private volatile String lastCorrelationId;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(USERS_PATH, exchange -> {
            try {
                requestCount.incrementAndGet();
                lastServiceToken = exchange.getRequestHeaders().getFirst("X-Service-Token");
                lastCorrelationId = exchange.getRequestHeaders().getFirst(CorrelationIds.HEADER);
                if (failWith500) {
                    exchange.sendResponseHeaders(500, -1);
                    return;
                }
                String path = exchange.getRequestURI().getPath();
                UUID userId = UUID.fromString(path.substring(USERS_PATH.length()).replaceAll("/roles$", ""));
                String method = exchange.getRequestMethod();
                if ("GET".equalsIgnoreCase(method)) {
                    respond(exchange, 200, snapshotJson(userId));
                } else if ("POST".equalsIgnoreCase(method)) {
                    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    String role = "FREE_USER";
                    if (!body.isBlank()) {
                        JsonNode node = JSON.readTree(body).get("role");
                        if (node != null && !node.isNull()) {
                            role = node.asText();
                        }
                    }
                    rolesByUser.computeIfAbsent(userId, key -> ConcurrentHashMap.newKeySet()).add(role);
                    respond(exchange, 200, snapshotJson(userId));
                } else {
                    exchange.sendResponseHeaders(405, -1);
                }
            } catch (Exception e) {
                try {
                    exchange.sendResponseHeaders(500, -1);
                } catch (IOException ignored) {
                    // connection already gone
                }
            } finally {
                exchange.close();
            }
        });
        server.start();
        baseUrl = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        MDC.remove(CorrelationIds.MDC_KEY);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private String snapshotJson(UUID userId) {
        Set<String> roles = rolesByUser.getOrDefault(userId, Set.of());
        Set<String> permissions = new LinkedHashSet<>();
        for (String role : roles) {
            permissions.addAll(PERMISSIONS_BY_ROLE.getOrDefault(role, List.of()));
        }
        return JSON.writeValueAsString(Map.of("roles", roles, "permissions", permissions));
    }

    private UserRoleClient client() {
        return new UserRoleClient(baseUrl, "dev-service-token");
    }

    @Test
    void fetchRolesReturnsSnapshotAndPropagatesServiceAndCorrelationHeaders() {
        UUID userId = UUID.randomUUID();
        rolesByUser.put(userId, new LinkedHashSet<>(Set.of("FREE_USER")));
        MDC.put(CorrelationIds.MDC_KEY, "corr-abc");

        UserRoleSnapshot snapshot = client().fetchRoles(userId);

        assertEquals(Set.of("FREE_USER"), snapshot.roles());
        assertEquals(Set.of("PROBLEM_VIEW", "SOLUTION_SUBMIT", "SOLUTION_EXECUTE"), snapshot.permissions());
        assertEquals("dev-service-token", lastServiceToken);
        assertEquals("corr-abc", lastCorrelationId);
    }

    @Test
    void assignDefaultRoleGrantsFreeUser() {
        UUID userId = UUID.randomUUID();

        client().assignDefaultRole(userId);

        assertEquals(Set.of("FREE_USER"), rolesByUser.get(userId));
    }

    @Test
    void assignRoleGrantsNamedRole() {
        UUID userId = UUID.randomUUID();

        client().assignRole(userId, "ADMIN");

        assertEquals(Set.of("ADMIN"), rolesByUser.get(userId));
    }

    @Test
    void serverErrorFailsClosed() {
        failWith500 = true;
        UUID userId = UUID.randomUUID();

        UserRoleClientException exception = assertThrows(UserRoleClientException.class,
                () -> client().fetchRoles(userId));

        assertTrue(exception.getMessage().contains("user-rbac"));
    }

    @Test
    void unreachableServerFailsClosed() {
        server.stop(0);

        assertThrows(UserRoleClientException.class, () -> client().fetchRoles(UUID.randomUUID()));
    }

    @Test
    void circuitBreakerOpensAfterRepeatedFailures() {
        failWith500 = true;
        UserRoleClient client = client();
        UUID userId = UUID.randomUUID();

        for (int i = 0; i < 5; i++) {
            assertThrows(UserRoleClientException.class, () -> client.fetchRoles(userId));
        }
        assertEquals(5, requestCount.get());

        assertThrows(UserRoleClientException.class, () -> client.fetchRoles(userId));
        assertEquals(5, requestCount.get());
    }
}