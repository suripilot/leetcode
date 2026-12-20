package com.leetcode150.execution;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P4 acceptance for the execution API + worker, against a REAL Docker
 * daemon and the locally built sandbox image (AC1): the full pipeline
 * enqueue → claim → sandbox → verdict → owner-scoped read, the five verdicts,
 * the AC2 security suite (401/403/owner-scoping/Bean Validation), and the
 * AC3 containment proof over the SERIALIZED response.
 *
 * <p>The learning judging endpoint is stood in by {@link FakeLearningJudgingServer}
 * (D4 payload shape); the worker profile runs in the same context, exactly as
 * the production worker container does (minus the socket mount, which on this
 * host resolves via the named-pipe fallback).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("worker")
@Testcontainers
@Tag("integration")
class SubmissionApiIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_execution")
            .withUsername("test")
            .withPassword("test");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SERVICE_TOKEN = "test-service-token";
    private static final String SANDBOX_IMAGE = "leetcode150/execution-sandbox:latest";
    private static final UUID TWO_SUM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");
    private static final UUID UNKNOWN_PROBLEM_ID =
            UUID.fromString("00000009-0000-4000-8000-000000000009");
    private static final Duration JUDGE_TIMEOUT = Duration.ofSeconds(45);

    private static final String ACCEPTED_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    for (int i = 0; i < nums.length; i++) {
                        for (int j = i + 1; j < nums.length; j++) {
                            if (nums[i] + nums[j] == target) {
                                return new int[] { i, j };
                            }
                        }
                    }
                    return new int[0];
                }
            }""";

    private static final String WRONG_ANSWER_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    return new int[] { 0, 1 };
                }
            }""";

    private static final String COMPILE_ERROR_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    return // missing expression and semicolon
                }
            }""";

    private static final String RUNTIME_ERROR_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    int boom = nums[10]; // every visible case throws
                    return new int[] { boom, boom };
                }
            }""";

    private static final String INFINITE_LOOP_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    while (true) {
                        Thread.onSpinWait();
                    }
                }
            }""";

    /**
     * Passes every visible case (all length &lt;= 4) but returns a wrong
     * answer for any 5-element input — the only hidden case of that shape
     * ([-1..-5]/-8) fails; hiddenAllPassed=false, visible all pass.
     */
    private static final String HIDDEN_FAILURE_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    if (nums.length == 5) {
                        return new int[] { 0, 0 };
                    }
                    for (int i = 0; i < nums.length; i++) {
                        for (int j = i + 1; j < nums.length; j++) {
                            if (nums[i] + nums[j] == target) {
                                return new int[] { i, j };
                            }
                        }
                    }
                    return new int[0];
                }
            }""";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                TestJwksServer::jwkSetUri);
        registry.add("leetcode150.services.learning.base-url",
                FakeLearningJudgingServer::baseUrl);
        registry.add("leetcode150.service.token", () -> SERVICE_TOKEN);
        registry.add("leetcode150.execution.sandbox-image", () -> SANDBOX_IMAGE);
        registry.add("leetcode150.execution.poll-interval", () -> "200ms");
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    record HttpResult(int status, String body, String correlationHeader) {
        JsonNode json() {
            return body == null || body.isBlank() ? JSON.nullNode() : JSON.readTree(body);
        }
    }

    /** Enqueues + judges one submission; returns the terminal result JSON. */
    private record Judged(UUID submissionId, JsonNode terminal) {
    }

    @BeforeEach
    void resetFakeLearning() {
        FakeLearningJudgingServer.reset();
    }

    private HttpResult get(String path, String bearer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (bearer != null) {
            builder.header("Authorization", bearer);
        }
        return send(builder.build());
    }

    private HttpResult post(String path, String bearer, String jsonBody, String... extraHeaders) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .header("Content-Type", "application/json");
        if (bearer != null) {
            builder.header("Authorization", bearer);
        }
        for (int i = 0; i < extraHeaders.length; i += 2) {
            builder.header(extraHeaders[i], extraHeaders[i + 1]);
        }
        return send(builder.build());
    }

    private HttpResult send(HttpRequest request) throws Exception {
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        return new HttpResult(response.statusCode(), response.body(),
                response.headers().firstValue("X-Correlation-Id").orElse(null));
    }

    private static String body(UUID problemId, String language, String code) {
        return """
                {"problemId": "%s", "language": "%s", "code": %s}"""
                .formatted(problemId, language, JSON.writeValueAsString(code));
    }

    private Judged submitAndJudge(String bearer, String path, String code) throws Exception {
        HttpResult accepted = post(path, bearer, body(TWO_SUM_ID, "java", code));
        assertEquals(202, accepted.status(), "enqueue must answer 202, got: " + accepted.body());
        assertEquals("QUEUED", accepted.json().path("status").asString());
        UUID submissionId = UUID.fromString(accepted.json().path("submissionId").asString());
        return new Judged(submissionId, awaitTerminal(bearer, submissionId, JUDGE_TIMEOUT, path));
    }

    /**
     * Polls the owner-scoped result endpoint until a terminal status. The
     * endpoint must match the submission mode: SUBMIT rows live under
     * {@code /api/v1/submissions} (SOLUTION_SUBMIT), RUN rows under
     * {@code /api/v1/executions} (SOLUTION_EXECUTE) — both resolve the same
     * id space, each guarded by its own authority.
     */
    private JsonNode awaitTerminal(String bearer, UUID submissionId, Duration timeout, String basePath)
            throws Exception {
        Instant deadline = Instant.now().plus(timeout);
        JsonNode last = null;
        while (Instant.now().isBefore(deadline)) {
            HttpResult result = get(basePath + "/" + submissionId, bearer);
            assertEquals(200, result.status(), result.body());
            last = result.json();
            String status = last.path("status").asString();
            if ("COMPLETED".equals(status) || "FAILED".equals(status)) {
                return last;
            }
            Thread.sleep(250);
        }
        throw new AssertionError("submission " + submissionId + " did not reach a terminal status: " + last);
    }

    // ---- AC1: the five verdicts through the real pipeline ----

    @Test
    void acceptedVerdictFlowsEndToEndWithOutboundD4Headers() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        String correlationId = "cid-ac1-" + UUID.randomUUID();

        HttpResult accepted = post("/api/v1/submissions", bearer,
                body(TWO_SUM_ID, "java", ACCEPTED_CODE), "X-Correlation-Id", correlationId);
        assertEquals(202, accepted.status(), accepted.body());
        // The inbound correlation id is echoed on the response (common-web).
        assertEquals(correlationId, accepted.correlationHeader());
        UUID submissionId = UUID.fromString(accepted.json().path("submissionId").asString());
        assertEquals("QUEUED", accepted.json().path("status").asString());

        JsonNode terminal = awaitTerminal(bearer, submissionId, JUDGE_TIMEOUT, "/api/v1/submissions");

        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("ACCEPTED", terminal.path("verdict").asString());
        assertEquals("SUBMIT", terminal.path("mode").asString());
        assertTrue(terminal.path("message").isNull() || terminal.path("message").isMissingNode(),
                "ACCEPTED carries no message");
        JsonNode visibleTests = terminal.path("visibleTests");
        assertTrue(visibleTests.isArray());
        assertEquals(3, visibleTests.size());
        for (JsonNode row : visibleTests) {
            assertTrue(row.path("passed").asBoolean(), "every visible case must pass: " + row);
            assertTrue(row.path("id").asString().startsWith("tc-visible-"));
            assertNotNull(row.path("actualOutput"));
            assertNotNull(row.path("expectedOutput"));
        }
        assertNotNull(terminal.path("executionTimeMs"));

        // Outbound D4 contract: every judging fetch carried the shared service
        // token and the stored correlation id (worker MDC → interceptor).
        assertEquals(SERVICE_TOKEN, FakeLearningJudgingServer.lastServiceToken());
        assertEquals(correlationId, FakeLearningJudgingServer.lastCorrelationId());
    }

    @Test
    void runModeJudgesVisibleOnlyAndNeverSeesHidden() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_EXECUTE");
        Judged judged = submitAndJudge(bearer, "/api/v1/executions", ACCEPTED_CODE);

        JsonNode terminal = judged.terminal();
        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("ACCEPTED", terminal.path("verdict").asString());
        assertEquals("RUN", terminal.path("mode").asString());
        assertEquals(3, terminal.path("visibleTests").size());

        // RUN mode never receives hidden cases (D6) — nothing hidden can leak.
        assertFalse(terminal.toString().contains("tc-hidden"), terminal.toString());
    }

    @Test
    void wrongAnswerWhenAVisibleCaseFails() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        Judged judged = submitAndJudge(bearer, "/api/v1/submissions", WRONG_ANSWER_CODE);

        JsonNode terminal = judged.terminal();
        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("WRONG_ANSWER", terminal.path("verdict").asString());
        assertTrue(terminal.path("message").isNull() || terminal.path("message").isMissingNode(),
                "a visible failure carries no message");
        JsonNode visibleTests = terminal.path("visibleTests");
        assertEquals(3, visibleTests.size());
        assertTrue(visibleTests.get(0).path("passed").asBoolean(), "tc-visible-1 passes [0,1]");
        assertFalse(visibleTests.get(1).path("passed").asBoolean(), "tc-visible-2 fails");
    }

    @Test
    void compileErrorCarriesTheSanitizedCompilerOutput() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        Judged judged = submitAndJudge(bearer, "/api/v1/submissions", COMPILE_ERROR_CODE);

        JsonNode terminal = judged.terminal();
        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("COMPILE_ERROR", terminal.path("verdict").asString());
        assertTrue(terminal.path("visibleTests").isNull() || terminal.path("visibleTests").isMissingNode(),
                "no test phase ran");
        String message = terminal.path("message").asString();
        assertNotNull(message);
        assertTrue(message.toLowerCase().contains("error"), "javac output must surface: " + message);
    }

    @Test
    void runtimeErrorWhenAVisibleCaseThrows() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        Judged judged = submitAndJudge(bearer, "/api/v1/submissions", RUNTIME_ERROR_CODE);

        JsonNode terminal = judged.terminal();
        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("RUNTIME_ERROR", terminal.path("verdict").asString());
        // The harness names the VISIBLE case id on stderr (safe to surface).
        assertTrue(terminal.path("message").asString().contains("tc-visible-1"),
                terminal.path("message").asString());
    }

    @Test
    void timeLimitExceededOnAnInfiniteLoop() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        Judged judged = submitAndJudge(bearer, "/api/v1/submissions", INFINITE_LOOP_CODE);

        JsonNode terminal = judged.terminal();
        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("TIME_LIMIT_EXCEEDED", terminal.path("verdict").asString());
    }

    // ---- AC3: containment over the serialized response ----

    @Test
    void hiddenFailureYieldsTheFixedMessageAndLeaksNoHiddenData() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        Judged judged = submitAndJudge(bearer, "/api/v1/submissions", HIDDEN_FAILURE_CODE);

        JsonNode terminal = judged.terminal();
        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("WRONG_ANSWER", terminal.path("verdict").asString());
        // D6: the fixed containment message — no counts, no ids, no values.
        assertEquals("One or more hidden test cases failed", terminal.path("message").asString());

        String serialized = terminal.toString();
        assertFalse(serialized.contains("tc-hidden"), serialized);
        assertFalse(serialized.contains("1,5,8,12"), "hidden input must not leak: " + serialized);
        assertFalse(serialized.contains("-1,-2,-3"), "hidden input must not leak: " + serialized);
        assertFalse(serialized.contains("[0,2]"), "hidden expectedOutput must not leak: " + serialized);
        assertFalse(serialized.contains("[2,4]"), "hidden expectedOutput must not leak: " + serialized);
    }

    // ---- AC2: security suite ----

    @Test
    void unauthenticatedRequestsAre401() throws Exception {
        HttpResult post = post("/api/v1/submissions", null, body(TWO_SUM_ID, "java", ACCEPTED_CODE));
        assertEquals(401, post.status());
        HttpResult getResult = get("/api/v1/submissions/" + TWO_SUM_ID, null);
        assertEquals(401, getResult.status());
    }

    @Test
    void garbageTokenIs401() throws Exception {
        HttpResult result = get("/api/v1/submissions/" + TWO_SUM_ID, "Bearer not.a.jwt");
        assertEquals(401, result.status());
    }

    @Test
    void missingPermissionIs403() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");
        HttpResult result = post("/api/v1/submissions", bearer, body(TWO_SUM_ID, "java", ACCEPTED_CODE));
        assertEquals(403, result.status());
    }

    @Test
    void authoritiesAreEndpointSpecific() throws Exception {
        String executeOnly = TestJwksServer.bearer("SOLUTION_EXECUTE");
        String submitOnly = TestJwksServer.bearer("SOLUTION_SUBMIT");

        assertEquals(403, post("/api/v1/submissions", executeOnly,
                body(TWO_SUM_ID, "java", ACCEPTED_CODE)).status());
        assertEquals(403, post("/api/v1/executions", submitOnly,
                body(TWO_SUM_ID, "java", ACCEPTED_CODE)).status());
    }

    @Test
    void foreignSubmissionsAre404AndInvisibleInTheListing() throws Exception {
        String owner = TestJwksServer.bearer("SOLUTION_SUBMIT");
        String stranger = TestJwksServer.bearer("SOLUTION_SUBMIT");

        Judged judged = submitAndJudge(owner, "/api/v1/submissions", ACCEPTED_CODE);

        HttpResult foreign = get("/api/v1/submissions/" + judged.submissionId(), stranger);
        assertEquals(404, foreign.status(), "owner-scoped read must 404 foreign ids");

        HttpResult list = get("/api/v1/submissions?problemId=" + TWO_SUM_ID + "&size=100", stranger);
        assertEquals(200, list.status());
        for (JsonNode row : list.json().path("content")) {
            assertFalse(row.path("submissionId").asString().equals(judged.submissionId().toString()),
                    "the stranger's listing must not contain the foreign submission");
        }
    }

    @Test
    void unknownSubmissionIdIs404() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        HttpResult result = get("/api/v1/submissions/" + UUID.randomUUID(), bearer);
        assertEquals(404, result.status());
    }

    // ---- Bean Validation + malformed input ----

    @Test
    void malformedSubmissionIdIs400() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        HttpResult result = get("/api/v1/submissions/not-a-uuid", bearer);
        assertEquals(400, result.status());
    }

    @Test
    void bodyValidationRejectsBadInput() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");

        // language outside the P4 contract (java only)
        assertEquals(400, post("/api/v1/submissions", bearer,
                body(TWO_SUM_ID, "python", ACCEPTED_CODE)).status());
        // blank code
        assertEquals(400, post("/api/v1/submissions", bearer,
                body(TWO_SUM_ID, "java", "   ")).status());
        // missing problemId
        assertEquals(400, post("/api/v1/submissions", bearer,
                """
                {"language": "java", "code": "class Solution {}"}""").status());
    }

    @Test
    void unjudgableProblemIs422WithAGenericDetail() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        HttpResult result = post("/api/v1/submissions", bearer,
                body(UNKNOWN_PROBLEM_ID, "java", ACCEPTED_CODE));
        assertEquals(422, result.status(), result.body());
        assertEquals(422, result.json().path("status").asInt());
        // The cause (learning 404) must not leak into the response.
        assertFalse(result.body().contains("learning is unavailable"), result.body());
    }

    // ---- pagination ----

    @Test
    void paginationEnvelopeMatchesTheLearningCatalogShape() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        submitAndJudge(bearer, "/api/v1/submissions", ACCEPTED_CODE);
        submitAndJudge(bearer, "/api/v1/submissions", WRONG_ANSWER_CODE);

        HttpResult list = get("/api/v1/submissions?problemId=" + TWO_SUM_ID + "&page=0&size=1", bearer);
        assertEquals(200, list.status());
        JsonNode envelope = list.json();
        assertEquals(1, envelope.path("content").size());
        assertEquals(0, envelope.path("page").asInt());
        assertEquals(1, envelope.path("size").asInt());
        assertTrue(envelope.path("totalElements").asLong() >= 2);
        assertTrue(envelope.path("totalPages").asInt() >= 2);

        // Bounds: @Min(1) size, @Max(100) size, @Min(0) page.
        assertEquals(400, get("/api/v1/submissions?size=0", bearer).status());
        assertEquals(400, get("/api/v1/submissions?size=101", bearer).status());
        assertEquals(400, get("/api/v1/submissions?page=-1", bearer).status());
    }
}
