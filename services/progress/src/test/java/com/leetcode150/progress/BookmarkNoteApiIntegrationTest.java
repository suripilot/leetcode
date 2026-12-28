package com.leetcode150.progress;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P4b AC7 (decision D7): bookmark idempotent upsert/delete, notes CRUD
 * (create/list/update/delete), body validation (blank/oversized -> 400),
 * owner scoping (foreign/unknown note id -> 404), the route-collision
 * extension (literal {@code summary}/{@code notes} segments vs the
 * {@code {problemId}} UUID variable) and the security negatives (401
 * unauthenticated, 403 without {@code PROBLEM_VIEW}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class BookmarkNoteApiIntegrationTest {

    private static final UUID TWO_SUM_ID = UUID.fromString("00000002-0000-4000-8000-00000000002c");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_progress_ac7_test")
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

    private HttpResult send(String method, String path, String bearer, String jsonBody) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json");
        if (bearer != null) {
            builder.header("Authorization", bearer);
        }
        HttpRequest.BodyPublisher publisher = jsonBody == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(jsonBody);
        builder.method(method, publisher);
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new HttpResult(response.statusCode(), response.body());
    }

    // ---- seed helpers (rows exactly as the API/consumer would write them) ----

    private void seedBookmark(UUID userId, UUID problemId) {
        jdbc.update("INSERT INTO progress.bookmark (user_id, problem_id, created_at) VALUES (?, ?, now())",
                userId, problemId);
    }

    private int bookmarkRowCount(UUID userId, UUID problemId) {
        return jdbc.queryForObject("SELECT count(*) FROM progress.bookmark WHERE user_id = ? AND problem_id = ?",
                Integer.class, userId, problemId);
    }

    private void seedNote(UUID id, UUID userId, UUID problemId, String body, Instant createdAt) {
        jdbc.update("""
                INSERT INTO progress.note (id, user_id, problem_id, body, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, userId, problemId, body, Timestamp.from(createdAt), Timestamp.from(createdAt));
    }

    // ---- bookmarks ----

    @Test
    void bookmarkUpsertIsIdempotentAndFlipsThePerProblemFlag() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");
        String path = "/api/v1/progress/" + TWO_SUM_ID + "/bookmark";

        HttpResult first = send("POST", path, bearer, null);
        assertEquals(200, first.status(), first.body());
        assertEquals(TWO_SUM_ID.toString(), first.json().path("problemId").asString());
        assertTrue(first.json().path("bookmarked").asBoolean());

        HttpResult second = send("POST", path, bearer, null);
        assertEquals(200, second.status(), second.body());
        assertTrue(second.json().path("bookmarked").asBoolean());

        // The per-problem read API surfaces the flag (unit 1 contract kept).
        HttpResult perProblem = send("GET", "/api/v1/progress/" + TWO_SUM_ID, bearer, null);
        assertEquals(200, perProblem.status(), perProblem.body());
        assertTrue(perProblem.json().path("bookmarked").asBoolean());
    }

    @Test
    void bookmarkDeleteIsIdempotent() throws Exception {
        UUID userId = UUID.randomUUID();
        String bearer = TestJwksServer.bearerForSubject(userId.toString(), "PROBLEM_VIEW");
        String path = "/api/v1/progress/" + TWO_SUM_ID + "/bookmark";

        // Delete without a prior bookmark: still 204 (idempotent per AC7).
        assertEquals(204, send("DELETE", path, bearer, null).status());

        send("POST", path, bearer, null);
        assertEquals(1, bookmarkRowCount(userId, TWO_SUM_ID));

        assertEquals(204, send("DELETE", path, bearer, null).status());
        assertEquals(0, bookmarkRowCount(userId, TWO_SUM_ID));
        assertEquals(204, send("DELETE", path, bearer, null).status());

        HttpResult perProblem = send("GET", "/api/v1/progress/" + TWO_SUM_ID, bearer, null);
        assertEquals(200, perProblem.status(), perProblem.body());
        assertFalse(perProblem.json().path("bookmarked").asBoolean());
    }

    @Test
    void bookmarksAreOwnerScoped() throws Exception {
        UUID owner = UUID.randomUUID();
        seedBookmark(owner, TWO_SUM_ID);
        String ownerBearer = TestJwksServer.bearerForSubject(owner.toString(), "PROBLEM_VIEW");
        String otherBearer = TestJwksServer.bearer("PROBLEM_VIEW");

        // The other user sees no bookmark on the same problem...
        HttpResult foreignView = send("GET", "/api/v1/progress/" + TWO_SUM_ID, otherBearer, null);
        assertEquals(200, foreignView.status(), foreignView.body());
        assertFalse(foreignView.json().path("bookmarked").asBoolean());

        // ...and cannot delete the owner's bookmark.
        assertEquals(204, send("DELETE", "/api/v1/progress/" + TWO_SUM_ID + "/bookmark", otherBearer,
                null).status());
        assertTrue(send("GET", "/api/v1/progress/" + TWO_SUM_ID, ownerBearer, null).json()
                .path("bookmarked").asBoolean(), "owner's bookmark must survive a foreign delete");
    }

    // ---- notes ----

    @Test
    void noteCrudHappyPath() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");
        String createPath = "/api/v1/progress/" + TWO_SUM_ID + "/notes";

        HttpResult created = send("POST", createPath, bearer, "{\"body\":\"first thought\"}");
        assertEquals(201, created.status(), created.body());
        UUID noteId = UUID.fromString(created.json().path("noteId").asString());
        assertEquals(TWO_SUM_ID.toString(), created.json().path("problemId").asString());
        assertEquals("first thought", created.json().path("body").asString());
        assertFalse(created.json().path("createdAt").isNull());

        HttpResult list = send("GET", createPath, bearer, null);
        assertEquals(200, list.status(), list.body());
        assertEquals(1, list.json().size());
        assertEquals(noteId.toString(), list.json().get(0).path("noteId").asString());

        HttpResult updated = send("PUT", "/api/v1/progress/notes/" + noteId, bearer,
                "{\"body\":\"second thought\"}");
        assertEquals(200, updated.status(), updated.body());
        assertEquals("second thought", updated.json().path("body").asString());
        assertEquals(noteId.toString(), updated.json().path("noteId").asString());

        assertEquals(204, send("DELETE", "/api/v1/progress/notes/" + noteId, bearer, null).status());

        HttpResult afterDelete = send("GET", createPath, bearer, null);
        assertEquals(200, afterDelete.status(), afterDelete.body());
        assertEquals(0, afterDelete.json().size());
    }

    @Test
    void noteListIsOldestFirst() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherProblem = UUID.randomUUID();
        String bearer = TestJwksServer.bearerForSubject(userId.toString(), "PROBLEM_VIEW");
        UUID oldest = UUID.randomUUID();
        UUID middle = UUID.randomUUID();
        UUID newest = UUID.randomUUID();
        Instant base = Instant.now().minusSeconds(300);
        seedNote(oldest, userId, TWO_SUM_ID, "oldest", base);
        seedNote(middle, userId, TWO_SUM_ID, "middle", base.plusSeconds(60));
        seedNote(newest, userId, TWO_SUM_ID, "newest", base.plusSeconds(120));
        // A note on another problem must not leak into this listing.
        seedNote(UUID.randomUUID(), userId, otherProblem, "other problem", base);

        HttpResult list = send("GET", "/api/v1/progress/" + TWO_SUM_ID + "/notes", bearer, null);
        assertEquals(200, list.status(), list.body());
        List<String> ids = List.of(
                list.json().get(0).path("noteId").asString(),
                list.json().get(1).path("noteId").asString(),
                list.json().get(2).path("noteId").asString());
        assertEquals(List.of(oldest.toString(), middle.toString(), newest.toString()), ids);
    }

    @Test
    void blankAndOversizedBodiesAre400() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");
        String path = "/api/v1/progress/" + TWO_SUM_ID + "/notes";

        assertEquals(400, send("POST", path, bearer, "{\"body\":\"\"}").status(), "empty body -> 400");
        assertEquals(400, send("POST", path, bearer, "{\"body\":\"   \"}").status(), "blank body -> 400");
        assertEquals(400, send("POST", path, bearer, "{\"body\":\"" + "x".repeat(4001) + "\"}").status(),
                "4001 chars -> 400");
        // The DB CHECK boundary: exactly 4000 chars is valid.
        assertEquals(201, send("POST", path, bearer, "{\"body\":\"" + "x".repeat(4000) + "\"}").status(),
                "4000 chars is the valid upper boundary");
        // Same validation on update.
        HttpResult created = send("POST", path, bearer, "{\"body\":\"ok\"}");
        UUID noteId = UUID.fromString(created.json().path("noteId").asString());
        assertEquals(400, send("PUT", "/api/v1/progress/notes/" + noteId, bearer, "{\"body\":\"\"}").status());
        assertEquals(400, send("PUT", "/api/v1/progress/notes/" + noteId, bearer,
                "{\"body\":\"" + "x".repeat(4001) + "\"}").status());
    }

    @Test
    void foreignAndUnknownNoteIdsAre404() throws Exception {
        UUID owner = UUID.randomUUID();
        String ownerBearer = TestJwksServer.bearerForSubject(owner.toString(), "PROBLEM_VIEW");
        HttpResult created = send("POST", "/api/v1/progress/" + TWO_SUM_ID + "/notes", ownerBearer,
                "{\"body\":\"owner only\"}");
        assertEquals(201, created.status(), created.body());
        UUID noteId = UUID.fromString(created.json().path("noteId").asString());

        String otherBearer = TestJwksServer.bearer("PROBLEM_VIEW");
        assertEquals(404, send("PUT", "/api/v1/progress/notes/" + noteId, otherBearer,
                "{\"body\":\"hijack\"}").status(), "foreign note id -> 404");
        assertEquals(404, send("DELETE", "/api/v1/progress/notes/" + noteId, otherBearer,
                null).status(), "foreign note id -> 404");
        assertEquals(404, send("PUT", "/api/v1/progress/notes/" + UUID.randomUUID(), ownerBearer,
                "{\"body\":\"x\"}").status(), "unknown note id -> 404");
        assertEquals(404, send("DELETE", "/api/v1/progress/notes/" + UUID.randomUUID(), ownerBearer,
                null).status(), "unknown note id -> 404");

        // The owner can still reach their own note (the foreign writes changed nothing).
        HttpResult own = send("GET", "/api/v1/progress/" + TWO_SUM_ID + "/notes", ownerBearer, null);
        assertEquals(1, own.json().size());
        assertEquals("owner only", own.json().get(0).path("body").asString());
    }

    // ---- route collision extension + security negatives ----

    @Test
    void literalNotesSegmentsNeverCollideWithTheProblemIdVariable() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");

        // Bare /api/v1/progress/notes hits the {problemId} GET handler with a
        // non-UUID literal -> 400 conversion failure (unit 1 contract).
        assertEquals(400, send("GET", "/api/v1/progress/notes", bearer, null).status());

        // /api/v1/progress/notes/{noteId} resolves to the note handlers, not
        // the {problemId} routes: a valid UUID note id reaches the owner-scoped
        // lookup (unknown id -> 404, never a UUID-conversion 400).
        assertEquals(404, send("PUT", "/api/v1/progress/notes/" + UUID.randomUUID(), bearer,
                "{\"body\":\"x\"}").status());
        assertEquals(404, send("DELETE", "/api/v1/progress/notes/" + UUID.randomUUID(), bearer,
                null).status());

        // The literal summary segment still wins (unit 1 assertion, re-asserted
        // here so the collision contract lives in one place per slice).
        HttpResult summary = send("GET", "/api/v1/progress/summary", bearer, null);
        assertEquals(200, summary.status(), summary.body());
        assertTrue(summary.json().has("solvedCount"));

        // A UUID-shaped first segment still reaches {problemId} sub-resources:
        // GET .../{uuid}/notes answers the notes listing, not the per-problem GET.
        HttpResult notes = send("GET", "/api/v1/progress/" + TWO_SUM_ID + "/notes", bearer, null);
        assertEquals(200, notes.status(), notes.body());
        assertTrue(notes.json().isArray());
    }

    @Test
    void unauthenticatedBookmarkAndNoteProbesAre401() throws Exception {
        assertEquals(401, send("POST", "/api/v1/progress/" + TWO_SUM_ID + "/bookmark", null, null).status());
        assertEquals(401, send("DELETE", "/api/v1/progress/" + TWO_SUM_ID + "/bookmark", null, null).status());
        assertEquals(401, send("GET", "/api/v1/progress/" + TWO_SUM_ID + "/notes", null, null).status());
        assertEquals(401, send("POST", "/api/v1/progress/" + TWO_SUM_ID + "/notes", null,
                "{\"body\":\"x\"}").status());
        assertEquals(401, send("PUT", "/api/v1/progress/notes/" + UUID.randomUUID(), null,
                "{\"body\":\"x\"}").status());
        assertEquals(401, send("DELETE", "/api/v1/progress/notes/" + UUID.randomUUID(), null, null).status());
    }

    @Test
    void aTokenWithoutProblemViewGets403OnBookmarkAndNoteRoutes() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        assertEquals(403, send("POST", "/api/v1/progress/" + TWO_SUM_ID + "/bookmark", bearer, null).status());
        assertEquals(403, send("DELETE", "/api/v1/progress/" + TWO_SUM_ID + "/bookmark", bearer, null).status());
        assertEquals(403, send("GET", "/api/v1/progress/" + TWO_SUM_ID + "/notes", bearer, null).status());
        assertEquals(403, send("POST", "/api/v1/progress/" + TWO_SUM_ID + "/notes", bearer,
                "{\"body\":\"x\"}").status());
        assertEquals(403, send("PUT", "/api/v1/progress/notes/" + UUID.randomUUID(), bearer,
                "{\"body\":\"x\"}").status());
        assertEquals(403, send("DELETE", "/api/v1/progress/notes/" + UUID.randomUUID(), bearer, null).status());
    }

    @Test
    void noteIdsAreUniquePerCreate() throws Exception {
        String bearer = TestJwksServer.bearer("PROBLEM_VIEW");
        String path = "/api/v1/progress/" + TWO_SUM_ID + "/notes";
        UUID first = UUID.fromString(send("POST", path, bearer, "{\"body\":\"a\"}").json()
                .path("noteId").asString());
        UUID second = UUID.fromString(send("POST", path, bearer, "{\"body\":\"b\"}").json()
                .path("noteId").asString());
        assertNotEquals(first, second);
    }
}
