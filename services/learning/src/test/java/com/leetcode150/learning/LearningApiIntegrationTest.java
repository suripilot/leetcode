package com.leetcode150.learning;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P3 acceptance for the learning catalog APIs: AC1 (categories +
 * problems listing with filters), AC2 (Two Sum rich content with hidden test
 * cases stripped — decisions D3/D4), AC3 (unique partial index on published
 * content + PUBLISHED-only status filter), and the D7 security negatives
 * (401 without a JWT, 403 without PROBLEM_VIEW), plus Bean Validation on the
 * input surface.
 *
 * <p>No dependency injection is used: the API is probed over HTTP and the
 * database directly over plain JDBC against the same Testcontainers instance.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class LearningApiIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_learning")
            .withUsername("test")
            .withPassword("test");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String JWKS_KID = "p3-learning-test-kid";

    private static final UUID TWO_SUM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");
    private static final UUID HASHMAP_CATEGORY_ID =
            UUID.fromString("00000001-0000-4000-8000-000000000005");

    record HttpResult(int status, JsonNode body) {
    }

    static final KeyPair KEY_PAIR;
    static int jwksPort;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KEY_PAIR = generator.generateKeyPair();

            RSAKey jwk = new RSAKey.Builder((RSAPublicKey) KEY_PAIR.getPublic())
                    .keyID(JWKS_KID)
                    .algorithm(JWSAlgorithm.RS256)
                    .build();
            String jwksBody = JSON.writeValueAsString(new JWKSet(jwk).toJSONObject(true));

            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/oauth2/jwks", exchange -> {
                try {
                    byte[] bytes = jwksBody.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream output = exchange.getResponseBody()) {
                        output.write(bytes);
                    }
                } finally {
                    exchange.close();
                }
            });
            server.start();
            jwksPort = server.getAddress().getPort();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @org.springframework.test.context.DynamicPropertySource
    static void properties(org.springframework.test.context.DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://localhost:" + jwksPort + "/oauth2/jwks");
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResult get(String path, String... headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String body = response.body();
        JsonNode json = body.isBlank() ? JSON.nullNode() : JSON.readTree(body);
        return new HttpResult(response.statusCode(), json);
    }

    private String bearer(String permission) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issueTime(new Date())
                .expirationTime(new Date(System.currentTimeMillis() + 3_600_000L))
                .claim("roles", List.of("FREE_USER"))
                .claim("permissions", List.of(permission))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(JWKS_KID).build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
        return "Bearer " + jwt.serialize();
    }

    private String problemViewBearer() throws Exception {
        return bearer("PROBLEM_VIEW");
    }

    private void executeSql(String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private int queryCount(String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement();
             var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    // AC1 — categories and problems listing.

    @Test
    void categoriesServeAllTwentyThreeWithProblemCounts() throws Exception {
        HttpResult result = get("/api/v1/categories", "Authorization", problemViewBearer());

        assertEquals(200, result.status());
        assertEquals(23, result.body().size());
        long countSum = 0;
        int previousPosition = 0;
        for (JsonNode category : result.body()) {
            assertTrue(category.get("position").asInt() > previousPosition,
                    "categories must be ordered by position ascending");
            previousPosition = category.get("position").asInt();
            countSum += category.get("problemCount").asLong();
        }
        assertEquals(150, countSum, "problem counts must cover all 150 problems exactly once");

        JsonNode hashmap = null;
        for (JsonNode category : result.body()) {
            if ("hashmap".equals(category.get("slug").asText())) {
                hashmap = category;
            }
        }
        assertNotNull(hashmap, "hashmap category missing");
        assertTrue(hashmap.get("problemCount").asLong() > 0);
    }

    @Test
    void problemsListIsPagedAndOrderedByCategoryThenPosition() throws Exception {
        String bearer = problemViewBearer();

        HttpResult categories = get("/api/v1/categories", "Authorization", bearer);
        Map<UUID, Integer> categoryPositions = new HashMap<>();
        for (JsonNode category : categories.body()) {
            categoryPositions.put(UUID.fromString(category.get("id").asText()),
                    category.get("position").asInt());
        }

        HttpResult firstPage = get("/api/v1/problems", "Authorization", bearer);
        assertEquals(200, firstPage.status());
        assertEquals(150, firstPage.body().get("totalElements").asLong());
        assertEquals(50, firstPage.body().get("size").asInt());
        assertEquals(3, firstPage.body().get("totalPages").asInt());
        assertEquals(50, firstPage.body().get("content").size());

        HttpResult all = get("/api/v1/problems?size=150", "Authorization", bearer);
        assertEquals(150, all.body().get("content").size());
        int previousCategoryPosition = -1;
        int previousPosition = -1;
        for (JsonNode problem : all.body().get("content")) {
            int categoryPosition = categoryPositions.get(
                    UUID.fromString(problem.get("categoryId").asText()));
            int position = problem.get("position").asInt();
            assertTrue(categoryPosition > previousCategoryPosition
                            || (categoryPosition == previousCategoryPosition && position > previousPosition),
                    "problems must sort by category position then problem position");
            previousCategoryPosition = categoryPosition;
            previousPosition = position;
        }
    }

    @Test
    void problemsFiltersByCategorySlugAndDifficulty() throws Exception {
        String bearer = problemViewBearer();

        HttpResult hashmapOnly = get("/api/v1/problems?categorySlug=hashmap&size=150",
                "Authorization", bearer);
        assertEquals(200, hashmapOnly.status());
        assertTrue(hashmapOnly.body().get("content").size() > 0);
        boolean twoSumPresent = false;
        for (JsonNode problem : hashmapOnly.body().get("content")) {
            assertEquals(HASHMAP_CATEGORY_ID.toString(), problem.get("categoryId").asText());
            if ("two-sum".equals(problem.get("slug").asText())) {
                twoSumPresent = true;
            }
        }
        assertTrue(twoSumPresent, "two-sum must appear under the hashmap category");

        int expectedHashmapEasy = queryCount(
                "select count(*) from learning.problem p join learning.category c on c.id = p.category_id "
                        + "where c.slug = 'hashmap' and p.difficulty = 'EASY'");
        HttpResult hashmapEasy = get("/api/v1/problems?categorySlug=hashmap&difficulty=EASY&size=150",
                "Authorization", bearer);
        assertEquals(expectedHashmapEasy, hashmapEasy.body().get("totalElements").asInt());
        for (JsonNode problem : hashmapEasy.body().get("content")) {
            assertEquals(HASHMAP_CATEGORY_ID.toString(), problem.get("categoryId").asText());
            assertEquals("EASY", problem.get("difficulty").asText());
        }

        int expectedEasy = queryCount(
                "select count(*) from learning.problem where difficulty = 'EASY'");
        HttpResult easyOnly = get("/api/v1/problems?difficulty=EASY&size=150", "Authorization", bearer);
        assertEquals(expectedEasy, easyOnly.body().get("totalElements").asInt());
        for (JsonNode problem : easyOnly.body().get("content")) {
            assertEquals("EASY", problem.get("difficulty").asText());
        }
    }

    // AC2 — Two Sum rich content, hidden test cases stripped (D3/D4).

    @Test
    void twoSumDetailServesPublishedContentWithHiddenStripped() throws Exception {
        HttpResult result = get("/api/v1/problems/two-sum", "Authorization", problemViewBearer());

        assertEquals(200, result.status());
        JsonNode detail = result.body();
        assertEquals(TWO_SUM_ID.toString(), detail.get("id").asText());
        assertEquals("Two Sum", detail.get("title").asText());
        assertEquals("two-sum", detail.get("slug").asText());
        assertEquals("EASY", detail.get("difficulty").asText());
        assertEquals(HASHMAP_CATEGORY_ID.toString(), detail.get("categoryId").asText());
        assertEquals(44, detail.get("position").asInt());

        assertEquals(2, detail.get("topics").size());
        assertEquals("Array", detail.get("topics").get(0).get("name").asText());
        assertEquals("Hash Table", detail.get("topics").get(1).get("name").asText());

        JsonNode content = detail.get("content");
        assertNotNull(content);
        assertFalse(content.isNull(), "two-sum must have PUBLISHED content");
        assertEquals(1, content.get("version").asInt());
        assertEquals(4, content.get("explanation").get("paragraphs").size());
        assertEquals(4, content.get("explanation").get("hints").size());
        assertEquals(2, content.get("approaches").size());
        assertEquals("O(n^2)", content.get("approaches").get(0).get("timeComplexity").asText());
        assertEquals("O(n)", content.get("approaches").get(1).get("timeComplexity").asText());
        assertEquals(9, content.get("executionTrace").get("input").get("target").asInt());
        assertNotNull(content.get("complexityComparison"));

        // D3: exactly the 3 visible test cases; the 2 hidden ones never leave.
        JsonNode testCases = content.get("testCases");
        assertEquals(3, testCases.size());
        for (JsonNode testCase : testCases) {
            assertFalse(testCase.has("hidden") && testCase.get("hidden").asBoolean(),
                    "hidden test case leaked: " + testCase.get("id").asText());
        }
        assertEquals(4, content.get("knowledgeChecks").size());
        assertEquals("array-hashmap", content.get("visualization").get("primitiveName").asText());
    }

    @Test
    void detailForProblemWithoutPublishedContentHasNullContent() throws Exception {
        HttpResult result = get("/api/v1/problems/merge-sorted-array", "Authorization", problemViewBearer());

        assertEquals(200, result.status());
        assertTrue(result.body().get("content").isNull());
        assertEquals(0, result.body().get("topics").size());
    }

    @Test
    void unknownSlugIsNotFound() throws Exception {
        HttpResult result = get("/api/v1/problems/does-not-exist", "Authorization", problemViewBearer());

        assertEquals(404, result.status());
    }

    // AC3 — unique partial index + PUBLISHED-only status filter.

    @Test
    void draftContentIsNotServed() throws Exception {
        executeSql("""
                insert into learning.problem_content
                    (problem_id, version, status, explanation, approaches, test_cases, knowledge_checks)
                values ('00000002-0000-4000-8000-00000000002c', 2, 'DRAFT',
                    '{}'::jsonb, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb)
                """);

        HttpResult result = get("/api/v1/problems/two-sum", "Authorization", problemViewBearer());

        assertEquals(200, result.status());
        assertEquals(1, result.body().get("content").get("version").asInt(),
                "the DRAFT v2 row must not shadow the PUBLISHED v1 content");
    }

    @Test
    void secondPublishedVersionViolatesPartialUniqueIndex() {
        SQLException failure = assertThrows(SQLException.class, () -> executeSql("""
                insert into learning.problem_content
                    (problem_id, version, status, explanation, approaches, test_cases, knowledge_checks)
                values ('00000002-0000-4000-8000-00000000002c', 2, 'PUBLISHED',
                    '{}'::jsonb, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb)
                """));

        assertEquals("23505", failure.getSQLState(),
                "the unique partial index must allow only one PUBLISHED version per problem");
    }

    // D7 — security negatives.

    @Test
    void endpointsWithoutJwtAreUnauthorized() throws Exception {
        assertEquals(401, get("/api/v1/categories").status());
        assertEquals(401, get("/api/v1/problems").status());
        assertEquals(401, get("/api/v1/problems/two-sum").status());
    }

    @Test
    void endpointsWithoutProblemViewAreForbidden() throws Exception {
        String forbiddenBearer = bearer("USER_MANAGE");

        assertEquals(403, get("/api/v1/categories", "Authorization", forbiddenBearer).status());
        assertEquals(403, get("/api/v1/problems", "Authorization", forbiddenBearer).status());
        assertEquals(403, get("/api/v1/problems/two-sum", "Authorization", forbiddenBearer).status());
    }

    // Bean Validation on every input surface.

    @Test
    void invalidParametersAreBadRequest() throws Exception {
        String bearer = problemViewBearer();

        assertEquals(400, get("/api/v1/problems?difficulty=INVALID", "Authorization", bearer).status());
        assertEquals(400, get("/api/v1/problems?categorySlug=Hash_Table", "Authorization", bearer).status());
        assertEquals(400, get("/api/v1/problems?page=-1", "Authorization", bearer).status());
        assertEquals(400, get("/api/v1/problems?size=0", "Authorization", bearer).status());
        assertEquals(400, get("/api/v1/problems?size=151", "Authorization", bearer).status());
        assertEquals(400, get("/api/v1/problems/Two-Sum", "Authorization", bearer).status());
    }
}