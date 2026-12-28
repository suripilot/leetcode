package com.leetcode150.progress;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P4b Unit 1 read API (decision D7): {@code GET /api/v1/progress/summary}
 * and {@code GET /api/v1/progress/{problemId}} — owner-scoped aggregates, the
 * never-attempted default (status null + zeroed counters), the route-collision
 * contract (the literal {@code summary} segment wins over the {@code
 * {problemId}} UUID variable), and the security negatives (401 unauthenticated,
 * 403 without {@code PROBLEM_VIEW}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class ProgressApiIntegrationTest {

    private static final UUID TWO_SUM_ID = UUID.fromString("00000002-0000-4000-8000-00000000002c");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_progress_api_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                TestJwksServer::jwkSetUri);
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        DataSource dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
    }

    private record HttpResult(int status, String body) {

        JsonNode json() {
            return body == null || body.isBlank() ? JSON.nullNode() : JSON.readTree(body);
        }
    }

    /** Epoch seconds of an Instant node, whether the mapper emitted ISO-8601 or a number. */
    private static long epochSecondOf(JsonNode node) {
        return node.isString() ? Instant.parse(node.asString()).getEpochSecond() : node.asLong();
    }

    private HttpResult get(String path, String bearer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (bearer != null) {
            builder.header("Authorization", bearer);
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new HttpResult(response.statusCode(), response.body());
    }

    // ---- seed helpers: rows exactly as SubmissionEventApplier would write them ----

    private void seedState(UUID userId, UUID problemId, String status, int attempts, int acceptedCount,
            Instant lastSubmittedAt, Instant solvedAt) {
        jdbc.update("""
                INSERT INTO progress.user_problem_state
                    (user_id, problem_id, status, attempts, accepted_count, last_submitted_at, solved_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, now())
                """, userId, problemId, status, attempts, acceptedCount,
                lastSubmittedAt == null ? null : Timestamp.from(lastSubmittedAt),
                solvedAt == null ? null : Timestamp.from(solvedAt));
    }

    private void seedStreak(UUID userId, int current, int longest, LocalDate lastActive) {
        jdbc.update("""
                INSERT INTO progress.streak (user_id, current_streak, longest_streak, last_active_date, updated_at)
                VALUES (?, ?, ?, ?, now())
                """, userId, current, longest, lastActive == null ? null : java.sql.Date.valueOf(lastActive));
    }

    private void seedBookmark(UUID userId, UUID problemId) {
        jdbc.update("INSERT INTO progress.bookmark (user_id, problem_id, created_at) VALUES (?, ?, now())",
                userId, problemId);
    }

    // ---- summary ----

    @Test
    void summaryForAnInactiveUserIsZerosAndNullLastActiveDate() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");
        HttpResult result = get("/api/v1/progress/summary", bearer);
        assertEquals(200, result.status(), result.body());
        JsonNode json = result.json();
        assertEquals(0, json.path("solvedCount").asInt());
        assertEquals(0, json.path("attemptedCount").asInt());
        assertEquals(0, json.path("currentStreak").asInt());
        assertEquals(0, json.path("longestStreak").asInt());
        assertTrue(json.path("lastActiveDate").isNull());
    }

    @Test
    void summaryReflectsTheCallersOwnAggregatesAndStreak() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        seedState(userId, TWO_SUM_ID, "SOLVED", 3, 1, now, now);
        seedState(userId, UUID.randomUUID(), "SOLVED", 1, 1, now, now);
        seedState(userId, UUID.randomUUID(), "ATTEMPTED", 2, 0, now, null);
        seedStreak(userId, 3, 5, LocalDate.of(2026, 12, 26));

        String bearer = TestJwksServer.bearerForSubject(userId.toString(), "PROBLEM_VIEW");
        HttpResult result = get("/api/v1/progress/summary", bearer);
        assertEquals(200, result.status(), result.body());
        JsonNode json = result.json();
        assertEquals(2, json.path("solvedCount").asInt(), "SOLVED rows only");
        assertEquals(3, json.path("attemptedCount").asInt(), "every state row counts as attempted");
        assertEquals(3, json.path("currentStreak").asInt());
        assertEquals(5, json.path("longestStreak").asInt());
        assertEquals("2026-12-26", json.path("lastActiveDate").asString());
    }

    @Test
    void summaryIsOwnerScoped() throws Exception {
        UUID owner = UUID.randomUUID();
        Instant now = Instant.now();
        seedState(owner, TWO_SUM_ID, "SOLVED", 1, 1, now, now);
        seedStreak(owner, 1, 1, LocalDate.of(2026, 12, 26));

        // A different user sees their own (empty) aggregates, never the owner's.
        String otherBearer = TestJwksServer.bearer("PROBLEM_VIEW");
        HttpResult result = get("/api/v1/progress/summary", otherBearer);
        assertEquals(200, result.status(), result.body());
        assertEquals(0, result.json().path("solvedCount").asInt());
        assertEquals(0, result.json().path("attemptedCount").asInt());
    }

    // ---- per-problem ----

    @Test
    void perProblemDefaultsForANeverAttemptedProblem() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");
        HttpResult result = get("/api/v1/progress/" + UUID.randomUUID(), bearer);
        assertEquals(200, result.status(), result.body());
        JsonNode json = result.json();
        assertTrue(json.path("status").isNull(),
                "decision D7 default: status null when never attempted (documented)");
        assertEquals(0, json.path("attempts").asInt());
        assertEquals(0, json.path("acceptedCount").asInt());
        assertTrue(json.path("solvedAt").isNull());
        assertTrue(json.path("lastSubmittedAt").isNull());
        assertFalse(json.path("bookmarked").asBoolean());
    }

    @Test
    void perProblemReflectsOwnStateAndBookmark() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        seedState(userId, TWO_SUM_ID, "SOLVED", 3, 1, now, now);
        seedBookmark(userId, TWO_SUM_ID);

        String bearer = TestJwksServer.bearerForSubject(userId.toString(), "PROBLEM_VIEW");
        HttpResult result = get("/api/v1/progress/" + TWO_SUM_ID, bearer);
        assertEquals(200, result.status(), result.body());
        JsonNode json = result.json();
        assertEquals(TWO_SUM_ID.toString(), json.path("problemId").asString());
        assertEquals("SOLVED", json.path("status").asString());
        assertEquals(3, json.path("attempts").asInt());
        assertEquals(1, json.path("acceptedCount").asInt());
        // Format-agnostic: the mapper may emit ISO-8601 or epoch seconds.
        assertEquals(now.getEpochSecond(), epochSecondOf(json.path("solvedAt")));
        assertEquals(now.getEpochSecond(), epochSecondOf(json.path("lastSubmittedAt")));
        assertTrue(json.path("bookmarked").asBoolean());

        // Owner scoping: another user's view of the same problem is the default.
        HttpResult foreign = get("/api/v1/progress/" + TWO_SUM_ID, TestJwksServer.bearer("PROBLEM_VIEW"));
        assertEquals(200, foreign.status(), foreign.body());
        assertTrue(foreign.json().path("status").isNull());
        assertEquals(0, foreign.json().path("attempts").asInt());
        assertFalse(foreign.json().path("bookmarked").asBoolean());
    }

    // ---- route collision + security negatives ----

    @Test
    void literalSummaryWinsOverTheProblemIdVariable() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");

        // If "{problemId}" swallowed "summary", UUID conversion would fail → 400.
        HttpResult summary = get("/api/v1/progress/summary", bearer);
        assertEquals(200, summary.status(), summary.body());
        assertTrue(summary.json().has("solvedCount"), "the literal summary mapping must win");

        // A UUID-shaped segment still resolves to the per-problem handler.
        HttpResult problem = get("/api/v1/progress/" + TWO_SUM_ID, bearer);
        assertEquals(200, problem.status(), problem.body());
        assertEquals(TWO_SUM_ID.toString(), problem.json().path("problemId").asString());

        // A non-UUID literal is a conversion failure (400), not a summary hit.
        HttpResult notAUuid = get("/api/v1/progress/notes", bearer);
        assertEquals(400, notAUuid.status(), notAUuid.body());
    }

    @Test
    void unauthenticatedProbesAre401() throws Exception {
        assertEquals(401, get("/api/v1/progress/summary", null).status());
        assertEquals(401, get("/api/v1/progress/" + TWO_SUM_ID, null).status());
    }

    @Test
    void aTokenWithoutProblemViewIs403() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        assertEquals(403, get("/api/v1/progress/summary", bearer).status());
        assertEquals(403, get("/api/v1/progress/" + TWO_SUM_ID, bearer).status());
    }
}
