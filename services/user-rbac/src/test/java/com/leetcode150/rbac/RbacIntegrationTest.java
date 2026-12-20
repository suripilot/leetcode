package com.leetcode150.rbac;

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
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.leetcode150.rbac.internal.AuditEventRepository;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class RbacIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_rbac")
            .withUsername("test")
            .withPassword("test");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SERVICE_TOKEN = "dev-service-token";
    private static final String JWKS_KID = "rbac-test-kid";
    private static final UUID ADMIN_USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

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

    @Autowired
    private AuditEventRepository auditEventRepository;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResult send(HttpRequest.Builder builder) throws Exception {
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String body = response.body();
        JsonNode json = body.isBlank() ? JSON.nullNode() : JSON.readTree(body);
        return new HttpResult(response.statusCode(), json);
    }

    private String bearer(List<String> roles, List<String> permissions) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(ADMIN_USER_ID.toString())
                .issueTime(new Date())
                .expirationTime(new Date(System.currentTimeMillis() + 3_600_000L))
                .claim("roles", roles)
                .claim("permissions", permissions)
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(JWKS_KID).build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
        return "Bearer " + jwt.serialize();
    }

    private String adminBearer() throws Exception {
        return bearer(List.of("SUPER_ADMIN"), List.of("ROLE_MANAGE", "USER_MANAGE"));
    }

    private String freeUserBearer() throws Exception {
        return bearer(List.of("FREE_USER"), List.of("PROBLEM_VIEW"));
    }

    private String internalPath(UUID userId) {
        return "/internal/v1/users/" + userId + "/roles";
    }

    private HttpResult get(String path, String... headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        return send(builder);
    }

    private HttpResult post(String path, String jsonBody, String... headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody));
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        return send(builder);
    }

    private HttpResult delete(String path, String... headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).DELETE();
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        return send(builder);
    }

    @Test
    void internalGetWithoutServiceTokenIsUnauthorized() throws Exception {
        assertEquals(401, get(internalPath(UUID.randomUUID())).status());
    }

    @Test
    void internalGetWithWrongServiceTokenIsUnauthorized() throws Exception {
        assertEquals(401, get(internalPath(UUID.randomUUID()), "X-Service-Token", "wrong-token").status());
    }

    @Test
    void internalGetWithServiceTokenReturnsEmptySnapshotForUnknownUser() throws Exception {
        HttpResult result = get(internalPath(UUID.randomUUID()), "X-Service-Token", SERVICE_TOKEN);

        assertEquals(200, result.status());
        assertTrue(result.body().get("roles").isEmpty());
        assertTrue(result.body().get("permissions").isEmpty());
    }

    @Test
    void internalPostAssignsDefaultRole() throws Exception {
        UUID userId = UUID.randomUUID();

        HttpResult assigned = post(internalPath(userId), "{}", "X-Service-Token", SERVICE_TOKEN);
        assertEquals(200, assigned.status());
        assertEquals("FREE_USER", assigned.body().get("roles").get(0).asText());

        HttpResult snapshot = get(internalPath(userId), "X-Service-Token", SERVICE_TOKEN);
        assertEquals(200, snapshot.status());
        assertEquals("FREE_USER", snapshot.body().get("roles").get(0).asText());
    }

    @Test
    void internalPostAssignsNamedRole() throws Exception {
        UUID userId = UUID.randomUUID();

        HttpResult result = post(internalPath(userId), "{\"role\":\"ADMIN\"}", "X-Service-Token", SERVICE_TOKEN);

        assertEquals(200, result.status());
        assertEquals("ADMIN", result.body().get("roles").get(0).asText());
    }

    @Test
    void internalPostUnknownRoleIsBadRequest() throws Exception {
        HttpResult result = post(internalPath(UUID.randomUUID()), "{\"role\":\"NOPE\"}",
                "X-Service-Token", SERVICE_TOKEN);

        assertEquals(400, result.status());
    }

    @Test
    void adminEndpointsWithoutJwtAreUnauthorized() throws Exception {
        assertEquals(401, get("/api/v1/admin/rbac/roles").status());
        assertEquals(401, get("/api/v1/admin/rbac/permissions").status());
    }

    @Test
    void adminEndpointsWithoutRoleManageAuthorityAreForbidden() throws Exception {
        assertEquals(403, get("/api/v1/admin/rbac/roles", "Authorization", freeUserBearer()).status());
        assertEquals(403, get("/api/v1/admin/rbac/users/" + UUID.randomUUID() + "/roles",
                "Authorization", freeUserBearer()).status());
    }

    @Test
    void adminCanListRolesAndPermissions() throws Exception {
        HttpResult roles = get("/api/v1/admin/rbac/roles", "Authorization", adminBearer());
        assertEquals(200, roles.status());
        assertEquals(6, roles.body().size());

        HttpResult permissions = get("/api/v1/admin/rbac/permissions", "Authorization", adminBearer());
        assertEquals(200, permissions.status());
        assertEquals(8, permissions.body().size());
    }

    @Test
    void adminAssignAndRevokeWriteAuditEvents() throws Exception {
        UUID userId = UUID.randomUUID();
        long auditsBefore = auditEventRepositoryCount();

        HttpResult assigned = post("/api/v1/admin/rbac/users/" + userId + "/roles", "{\"role\":\"ADMIN\"}",
                "Authorization", adminBearer());
        assertEquals(200, assigned.status());
        assertEquals("ADMIN", assigned.body().get("roles").get(0).asText());

        HttpResult snapshot = get("/api/v1/admin/rbac/users/" + userId + "/roles", "Authorization", adminBearer());
        assertEquals(200, snapshot.status());
        assertEquals("ADMIN", snapshot.body().get("roles").get(0).asText());

        assertEquals(204, delete("/api/v1/admin/rbac/users/" + userId + "/roles/ADMIN",
                "Authorization", adminBearer()).status());
        assertEquals(404, delete("/api/v1/admin/rbac/users/" + userId + "/roles/ADMIN",
                "Authorization", adminBearer()).status());

        assertEquals(auditsBefore + 2, auditEventRepositoryCount());
        assertTrue(auditEventRepository.findAll().stream()
                .anyMatch(event -> userId.toString().equals(event.getTarget())));
    }

    @Test
    void adminAssignUnknownRoleIsBadRequest() throws Exception {
        HttpResult result = post("/api/v1/admin/rbac/users/" + UUID.randomUUID() + "/roles",
                "{\"role\":\"NOPE\"}", "Authorization", adminBearer());

        assertEquals(400, result.status());
    }

    @Test
    void adminAssignBlankRoleIsBadRequest() throws Exception {
        HttpResult result = post("/api/v1/admin/rbac/users/" + UUID.randomUUID() + "/roles",
                "{\"role\":\"\"}", "Authorization", adminBearer());

        assertEquals(400, result.status());
    }

    private long auditEventRepositoryCount() {
        return auditEventRepository.count();
    }
}