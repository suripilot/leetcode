package com.leetcode150.visualization;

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
import java.util.List;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P3 acceptance for the visualization APIs (AC4): the seeded primitives
 * and the Two Sum walkthrough are served validated and complete; DRAFT rows
 * never leave the service; the D7 security negatives (401 without a JWT, 403
 * without PROBLEM_VIEW) hold on every endpoint.
 *
 * <p>No dependency injection is used: the API is probed over HTTP and the
 * database directly over plain JDBC against the same Testcontainers instance.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class VisualizationApiIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_visualization")
            .withUsername("test")
            .withPassword("test");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String JWKS_KID = "p3-visualization-test-kid";

    private static final UUID TWO_SUM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");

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

    @Test
    void primitivesServeSeededArrayHashmap() throws Exception {
        HttpResult result = get("/api/v1/visualizations/primitives", "Authorization", problemViewBearer());

        assertEquals(200, result.status());
        assertEquals(1, result.body().size());
        JsonNode primitive = result.body().get(0);
        assertEquals("array-hashmap", primitive.get("name").asText());
        assertEquals("array-hashmap", primitive.get("spec").get("type").asText());
        assertEquals(3, primitive.get("spec").get("steps").size());
    }

    @Test
    void summariesListSeededWalkthrough() throws Exception {
        HttpResult result = get("/api/v1/visualizations", "Authorization", problemViewBearer());

        assertEquals(200, result.status());
        assertEquals(1, result.body().size());
        JsonNode summary = result.body().get(0);
        assertEquals(TWO_SUM_ID.toString(), summary.get("problemId").asText());
        assertEquals("array-hashmap", summary.get("primitive").asText());
        assertEquals(1, summary.get("version").asInt());
        assertEquals(5, summary.get("stepCount").asInt());
    }

    @Test
    void stepsServeValidatedSeededWalkthrough() throws Exception {
        HttpResult result = get("/api/v1/visualizations/" + TWO_SUM_ID + "/steps",
                "Authorization", problemViewBearer());

        assertEquals(200, result.status());
        JsonNode envelope = result.body();
        assertEquals(TWO_SUM_ID.toString(), envelope.get("problemId").asText());
        assertEquals("array-hashmap", envelope.get("primitive").asText());
        assertEquals(1, envelope.get("version").asInt());

        JsonNode steps = envelope.get("steps");
        assertEquals(5, steps.size());
        assertEquals("scan", steps.get(0).get("action").asText());
        assertEquals("array", steps.get(0).get("target").asText());
        assertEquals(0, steps.get(0).get("data").get("index").asInt());
        assertEquals(2, steps.get(0).get("data").get("value").asInt());
        assertEquals("lookup", steps.get(4).get("action").asText());
        assertEquals("hashmap", steps.get(4).get("target").asText());
        assertTrue(steps.get(4).get("data").get("hit").asBoolean());
        assertEquals(0, steps.get(4).get("data").get("foundAt").asInt());
        assertEquals(2, steps.get(4).get("data").get("result").size());
        assertEquals(0, steps.get(4).get("data").get("result").get(0).asInt());
        assertEquals(1, steps.get(4).get("data").get("result").get(1).asInt());
        for (JsonNode step : steps) {
            assertTrue(step.has("action") && step.has("target") && step.has("data"),
                    "every step must carry action, target and data");
            assertFalse(step.get("data").isNull());
        }
    }

    @Test
    void stepsForUnknownProblemAreNotFound() throws Exception {
        HttpResult result = get("/api/v1/visualizations/" + UUID.randomUUID() + "/steps",
                "Authorization", problemViewBearer());

        assertEquals(404, result.status());
    }

    @Test
    void draftVisualizationIsNotServed() throws Exception {
        executeSql("""
                insert into visualization.visualization
                    (problem_id, version, primitive_id, status, steps)
                values ('00000002-0000-4000-8000-00000000002c', 2,
                    '00000000-0000-0000-0000-000000000101', 'DRAFT',
                    '[{"action": "scan", "target": "array", "data": {}}]'::jsonb)
                """);

        HttpResult steps = get("/api/v1/visualizations/" + TWO_SUM_ID + "/steps",
                "Authorization", problemViewBearer());
        assertEquals(200, steps.status());
        assertEquals(1, steps.body().get("version").asInt(),
                "the DRAFT v2 row must not shadow the PUBLISHED v1 walkthrough");

        HttpResult summaries = get("/api/v1/visualizations", "Authorization", problemViewBearer());
        assertEquals(200, summaries.status());
        assertEquals(1, summaries.body().size(), "DRAFT rows must not appear in the summary list");
    }

    @Test
    void malformedProblemIdIsBadRequest() throws Exception {
        HttpResult result = get("/api/v1/visualizations/not-a-uuid/steps",
                "Authorization", problemViewBearer());

        assertEquals(400, result.status());
    }

    // D7 — security negatives.

    @Test
    void endpointsWithoutJwtAreUnauthorized() throws Exception {
        assertEquals(401, get("/api/v1/visualizations/primitives").status());
        assertEquals(401, get("/api/v1/visualizations").status());
        assertEquals(401, get("/api/v1/visualizations/" + TWO_SUM_ID + "/steps").status());
    }

    @Test
    void endpointsWithoutProblemViewAreForbidden() throws Exception {
        String forbiddenBearer = bearer("USER_MANAGE");

        assertEquals(403, get("/api/v1/visualizations/primitives", "Authorization", forbiddenBearer).status());
        assertEquals(403, get("/api/v1/visualizations", "Authorization", forbiddenBearer).status());
        assertEquals(403, get("/api/v1/visualizations/" + TWO_SUM_ID + "/steps",
                "Authorization", forbiddenBearer).status());
    }
}