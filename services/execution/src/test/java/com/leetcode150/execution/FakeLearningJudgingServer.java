package com.leetcode150.execution;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.ObjectMapper;

/**
 * Test fixture: a stand-in for the learning internal judging endpoint
 * (brief P4, decision D4). Serves the seeded Two Sum content (3 visible +
 * 2 hidden cases — the exact shape V4__two_sum_content.sql seeds) for the
 * known problem id and answers 404 problem+json for anything else. It also
 * RECORDS the inbound headers of the last request so tests can assert the
 * execution side's outbound D4 contract (X-Service-Token + X-Correlation-Id).
 *
 * <p>
 * {@link #armFailAfterFirst(UUID)} arms a deterministic judge-time failure:
 * the enqueue pre-check is guaranteed to be the FIRST fetch for that problem
 * (nothing else fetches), so the worker's judge-time fetch — deterministically
 * the next one — answers 503 and the submission ends FAILED (infrastructure
 * failure, no outbox row). The arm is one-shot: it disarms after serving the
 * single failure.
 */
final class FakeLearningJudgingServer {

    static final String TWO_SUM_PROBLEM_ID = "00000002-0000-4000-8000-00000000002c";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicReference<String> LAST_SERVICE_TOKEN = new AtomicReference<>();
    private static final AtomicReference<String> LAST_CORRELATION_ID = new AtomicReference<>();

    /** Problems armed for a one-shot failure AFTER their first fetch. */
    private static final Set<UUID> ARMED = ConcurrentHashMap.newKeySet();
    /** Fetch count per problem, reset when the problem is armed. */
    private static final Map<UUID, Integer> FETCH_COUNTS = new ConcurrentHashMap<>();

    static int port;

    static {
        try {
            String content = JSON.writeValueAsString(Map.of(
                    "problemId", TWO_SUM_PROBLEM_ID,
                    "slug", "two-sum",
                    "entryMethod", "twoSum",
                    "testCases", List.of(
                            testCase("tc-visible-1", Map.of("nums", List.of(2, 7, 11, 15), "target", 9),
                                    List.of(0, 1), false),
                            testCase("tc-visible-2", Map.of("nums", List.of(3, 2, 4), "target", 6),
                                    List.of(1, 2), false),
                            testCase("tc-visible-3", Map.of("nums", List.of(3, 3), "target", 6),
                                    List.of(0, 1), false),
                            testCase("tc-hidden-1", Map.of("nums", List.of(1, 5, 8, 12), "target", 9),
                                    List.of(0, 2), true),
                            testCase("tc-hidden-2",
                                    Map.of("nums", List.of(-1, -2, -3, -4, -5), "target", -8),
                                    List.of(2, 4), true))));
            String notFound = """
                    {"type":"about:blank","title":"Not Found","status":404,\
                    "detail":"no judging content"}""";
            String unavailable = """
                    {"type":"about:blank","title":"Service Unavailable","status":503,\
                    "detail":"judging content temporarily unavailable"}""";

            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/internal/v1/problems/", exchange -> {
                try {
                    LAST_SERVICE_TOKEN.set(exchange.getRequestHeaders().getFirst("X-Service-Token"));
                    LAST_CORRELATION_ID.set(exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
                    String path = exchange.getRequestURI().getPath();
                    String prefix = "/internal/v1/problems/";
                    boolean known = path.equals(prefix + TWO_SUM_PROBLEM_ID + "/judging");
                    byte[] bytes;
                    int status;
                    if (!known) {
                        status = 404;
                        bytes = notFound.getBytes(StandardCharsets.UTF_8);
                    } else if (shouldFailArmed(UUID.fromString(TWO_SUM_PROBLEM_ID))) {
                        status = 503;
                        bytes = unavailable.getBytes(StandardCharsets.UTF_8);
                    } else {
                        status = 200;
                        bytes = content.getBytes(StandardCharsets.UTF_8);
                    }
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, bytes.length);
                    try (OutputStream output = exchange.getResponseBody()) {
                        output.write(bytes);
                    }
                } finally {
                    exchange.close();
                }
            });
            server.start();
            port = server.getAddress().getPort();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private FakeLearningJudgingServer() {
    }

    /**
     * Arms the one-shot failure for {@code problemId}: fetches after the first
     * one (the pre-check) answer 503 until the failure has been served once.
     */
    static void armFailAfterFirst(UUID problemId) {
        FETCH_COUNTS.put(problemId, 0);
        ARMED.add(problemId);
    }

    /** Disarms every arm and clears the recorded-header state. */
    static void reset() {
        ARMED.clear();
        FETCH_COUNTS.clear();
        LAST_SERVICE_TOKEN.set(null);
        LAST_CORRELATION_ID.set(null);
    }

    private static synchronized boolean shouldFailArmed(UUID problemId) {
        if (!ARMED.contains(problemId)) {
            FETCH_COUNTS.merge(problemId, 1, Integer::sum);
            return false;
        }
        int count = FETCH_COUNTS.merge(problemId, 1, Integer::sum);
        if (count > 1) {
            ARMED.remove(problemId); // one-shot: exactly one failing fetch
            return true;
        }
        return false;
    }

    private static Map<String, Object> testCase(String id, Map<String, Object> input, Object expectedOutput,
            boolean hidden) {
        return Map.of("id", id, "input", input, "expectedOutput", expectedOutput, "hidden", hidden);
    }

    static String baseUrl() {
        return "http://localhost:" + port;
    }

    static String lastServiceToken() {
        return LAST_SERVICE_TOKEN.get();
    }

    static String lastCorrelationId() {
        return LAST_CORRELATION_ID.get();
    }
}
