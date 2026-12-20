package com.leetcode150.identity;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.sql.DataSource;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.leetcode150.identity.api.RegisterRequest;
import com.leetcode150.identity.internal.EmailSender;
import com.leetcode150.identity.internal.jwt.JwtSigningKey;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class IdentityIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_identity")
            .withUsername("test")
            .withPassword("test");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SERVICE_TOKEN = "dev-service-token";
    private static final String ADMIN_EMAIL = "root@leetcode150.test";
    private static final String ADMIN_PASSWORD = "Test-Bootstrap-Admin-2026!";
    private static final String PASSWORD = "Password123!";

    record CapturedMail(String to, String displayName, String token) {
    }

    record HttpResult(int status, JsonNode body) {
    }

    static final List<CapturedMail> CAPTURED_EMAILS = new CopyOnWriteArrayList<>();
    static final Map<UUID, Set<String>> RBAC_ROLES = new ConcurrentHashMap<>();
    static volatile boolean rbacDown;

    static final String VAULT_KID = "integration-test-kid";
    static final String VAULT_BASE64_KEY;
    static int vaultPort;
    static int rbacPort;

    static {
        try {
            KeyPair keyPair = JwtSigningKey.generateRsaKeyPair();
            VAULT_BASE64_KEY = JwtSigningKey.toBase64((RSAPrivateKey) keyPair.getPrivate());

            HttpServer vaultServer = HttpServer.create(new InetSocketAddress(0), 0);
            vaultServer.createContext("/v1/secret/data/identity-jwt", exchange -> {
                try {
                    if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                        Map<String, Object> data = new LinkedHashMap<>();
                        data.put("leetcode150.jwt.private-key", VAULT_BASE64_KEY);
                        data.put("leetcode150.jwt.key-id", VAULT_KID);
                        respondJson(exchange, 200,
                                JSON.writeValueAsString(Map.of("data", Map.of("data", data))));
                    } else {
                        exchange.sendResponseHeaders(500, -1);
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
            vaultServer.start();
            vaultPort = vaultServer.getAddress().getPort();

            HttpServer rbacServer = HttpServer.create(new InetSocketAddress(0), 0);
            rbacServer.createContext("/internal/v1/users/", exchange -> {
                try {
                    String presented = exchange.getRequestHeaders().getFirst("X-Service-Token");
                    if (!SERVICE_TOKEN.equals(presented)) {
                        exchange.sendResponseHeaders(401, -1);
                        return;
                    }
                    if (rbacDown) {
                        exchange.sendResponseHeaders(503, -1);
                        return;
                    }
                    UUID userId = UUID.fromString(
                            exchange.getRequestURI().getPath()
                                    .substring("/internal/v1/users/".length())
                                    .replaceAll("/roles$", ""));
                    if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                        respondJson(exchange, 200, snapshotJson(userId));
                    } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                        String role = "FREE_USER";
                        if (!body.isBlank()) {
                            JsonNode node = JSON.readTree(body).get("role");
                            if (node != null && !node.isNull()) {
                                role = node.asText();
                            }
                        }
                        RBAC_ROLES.computeIfAbsent(userId, key -> ConcurrentHashMap.newKeySet()).add(role);
                        respondJson(exchange, 200, snapshotJson(userId));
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
            rbacServer.start();
            rbacPort = rbacServer.getAddress().getPort();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.cloud.vault.uri", () -> "http://localhost:" + vaultPort);
        registry.add("leetcode150.services.user-rbac.base-url", () -> "http://localhost:" + rbacPort);
        // Mirrors config-repo/application.yaml, which tests do not load.
        registry.add("management.endpoints.web.exposure.include", () -> "health,info,prometheus,metrics");
    }

    @Autowired
    private DataSource dataSource;

    @TestConfiguration
    static class CapturingMailConfiguration {

        @Bean
        @Primary
        EmailSender capturingEmailSender() {
            return (to, displayName, token) -> CAPTURED_EMAILS.add(new CapturedMail(to, displayName, token));
        }
    }

    private static void respondJson(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static String snapshotJson(UUID userId) {
        Set<String> roles = RBAC_ROLES.getOrDefault(userId, Set.of());
        Set<String> permissions = new LinkedHashSet<>();
        for (String role : roles) {
            if ("SUPER_ADMIN".equals(role)) {
                permissions.addAll(List.of("ROLE_MANAGE", "USER_MANAGE", "PROBLEM_VIEW"));
            } else {
                permissions.addAll(List.of("PROBLEM_VIEW", "SOLUTION_SUBMIT", "SOLUTION_EXECUTE"));
            }
        }
        return JSON.writeValueAsString(Map.of("roles", roles, "permissions", permissions));
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResult send(HttpRequest.Builder builder) throws Exception {
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String body = response.body();
        JsonNode json = body.isBlank() ? JSON.nullNode() : JSON.readTree(body);
        return new HttpResult(response.statusCode(), json);
    }

    private HttpResult get(String path) throws Exception {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET());
    }

    private HttpResult post(String path, String jsonBody) throws Exception {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody)));
    }

    private String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@test.dev";
    }

    private HttpResult register(String email) throws Exception {
        return post("/api/v1/auth/register",
                JSON.writeValueAsString(new RegisterRequest(email, "Test User", PASSWORD)));
    }

    private String verificationToken(String email) {
        return CAPTURED_EMAILS.stream()
                .filter(mail -> mail.to().equals(email))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No verification email captured for " + email))
                .token();
    }

    private HttpResult verifyEmail(String email) throws Exception {
        return post("/api/v1/auth/verify-email?token=" + verificationToken(email), "");
    }

    private HttpResult login(String email, String password) throws Exception {
        return post("/api/v1/auth/login", JSON.writeValueAsString(Map.of("email", email, "password", password)));
    }

    private HttpResult refresh(String refreshToken) throws Exception {
        return post("/api/v1/auth/refresh", JSON.writeValueAsString(Map.of("refreshToken", refreshToken)));
    }

    @Test
    void registerRejectsInvalidPayload() throws Exception {
        HttpResult result = post("/api/v1/auth/register",
                "{\"email\":\"not-an-email\",\"displayName\":\"\",\"password\":\"short\"}");

        assertEquals(400, result.status());
    }

    @Test
    void registerCreatesPendingUserAndLoginRequiresVerification() throws Exception {
        String email = uniqueEmail("pending");

        HttpResult result = register(email);

        assertEquals(201, result.status());
        assertNotNull(result.body().get("userId"));
        assertEquals(email, result.body().get("email").asText());
        assertTrue(CAPTURED_EMAILS.stream().anyMatch(mail -> mail.to().equals(email)));

        HttpResult loginResult = login(email, PASSWORD);
        assertEquals(403, loginResult.status());
        assertEquals(403, loginResult.body().get("status").asInt());
        assertEquals("Email address is not verified", loginResult.body().get("detail").asText());
    }

    @Test
    void registerDuplicateEmailIsConflict() throws Exception {
        String email = uniqueEmail("dup");
        assertEquals(201, register(email).status());

        HttpResult result = register(email);

        assertEquals(409, result.status());
        assertEquals(409, result.body().get("status").asInt());
    }

    @Test
    void registerFailsClosedWhenRbacIsUnavailable() throws Exception {
        String email = uniqueEmail("failclosed");
        rbacDown = true;
        try {
            HttpResult result = register(email);
            assertEquals(503, result.status());
            assertEquals(503, result.body().get("status").asInt());
        } finally {
            rbacDown = false;
        }

        assertEquals(201, register(email).status());
    }

    @Test
    void verifyEmailIsSingleUse() throws Exception {
        String email = uniqueEmail("verify");
        register(email);

        assertEquals(204, verifyEmail(email).status());

        HttpResult replay = verifyEmail(email);
        assertEquals(401, replay.status());
        assertEquals(401, replay.body().get("status").asInt());

        assertEquals(401, post("/api/v1/auth/verify-email?token=invalid-token", "").status());
    }

    @Test
    void loginIssuesAccessTokenVerifiableThroughJwks() throws Exception {
        String email = uniqueEmail("token");
        HttpResult registration = register(email);
        assertEquals(201, registration.status());
        verifyEmail(email);

        HttpResult auth = login(email, PASSWORD);
        assertEquals(200, auth.status());
        assertEquals("Bearer", auth.body().get("tokenType").asText());
        assertEquals(900, auth.body().get("expiresInSeconds").asInt());
        assertEquals("FREE_USER", auth.body().get("roles").get(0).asText());

        SignedJWT jwt = SignedJWT.parse(auth.body().get("accessToken").asText());
        assertEquals(JWSAlgorithm.RS256, jwt.getHeader().getAlgorithm());

        HttpResult jwks = get("/oauth2/jwks");
        assertEquals(200, jwks.status());
        JsonNode jwk = jwks.body().get("keys").get(0);
        assertEquals(jwt.getHeader().getKeyID(), jwk.get("kid").asText());
        assertEquals("RSA", jwk.get("kty").asText());

        RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(
                new BigInteger(1, Base64.getUrlDecoder().decode(jwk.get("n").asText())),
                new BigInteger(1, Base64.getUrlDecoder().decode(jwk.get("e").asText()))));
        assertTrue(jwt.verify(new RSASSAVerifier(publicKey)));

        JWTClaimsSet claims = jwt.getJWTClaimsSet();
        assertEquals(registration.body().get("userId").asText(), claims.getSubject());
        assertEquals("https://identity.test", claims.getIssuer());
        assertEquals(email, claims.getStringClaim("email"));
        assertEquals(List.of("FREE_USER"), claims.getStringListClaim("roles"));
        assertFalse(claims.getStringListClaim("permissions").isEmpty());
    }

    @Test
    void jwksEndpointPublishesTheSigningKey() throws Exception {
        HttpResult result = get("/oauth2/jwks");

        assertEquals(200, result.status());
        JsonNode jwk = result.body().get("keys").get(0);
        assertEquals(VAULT_KID, jwk.get("kid").asText());
        assertEquals("RS256", jwk.get("alg").asText());
    }

    @Test
    void refreshTokenRotationAndReuseDetection() throws Exception {
        String email = uniqueEmail("refresh");
        register(email);
        verifyEmail(email);

        String firstRefresh = login(email, PASSWORD).body().get("refreshToken").asText();

        HttpResult rotated = refresh(firstRefresh);
        assertEquals(200, rotated.status());
        String secondRefresh = rotated.body().get("refreshToken").asText();
        assertFalse(secondRefresh.isBlank());

        assertEquals(401, refresh(firstRefresh).status());
        assertEquals(401, refresh(secondRefresh).status());
    }

    @Test
    void lockoutAfterFiveFailedLogins() throws Exception {
        String email = uniqueEmail("lockout");
        register(email);
        verifyEmail(email);

        for (int i = 0; i < 5; i++) {
            assertEquals(401, login(email, "WrongPass123!").status());
        }

        HttpResult result = login(email, PASSWORD);
        assertEquals(423, result.status());
        assertEquals(423, result.body().get("status").asInt());
    }

    @Test
    void loginFailsClosedWhenRbacGoesDown() throws Exception {
        String email = uniqueEmail("outage");
        register(email);
        verifyEmail(email);

        rbacDown = true;
        try {
            HttpResult result = login(email, PASSWORD);
            assertEquals(503, result.status());
            assertEquals(503, result.body().get("status").asInt());
        } finally {
            rbacDown = false;
        }

        HttpResult result = login(email, PASSWORD);
        assertEquals(200, result.status());
        assertFalse(result.body().get("accessToken").asText().isBlank());
    }

    @Test
    void bootstrapAdminIsSeededWithSuperAdminRole() throws Exception {
        HttpResult result = login(ADMIN_EMAIL, ADMIN_PASSWORD);

        assertEquals(200, result.status());
        assertEquals(ADMIN_EMAIL, result.body().get("email").asText());
        List<String> roles = new ArrayList<>();
        result.body().get("roles").forEach(node -> roles.add(node.asText()));
        assertTrue(roles.contains("SUPER_ADMIN"), "bootstrap admin should hold SUPER_ADMIN, got " + roles);
    }

    @Test
    void registerWritesUserRegisteredOutboxRowInSameTransaction() throws Exception {
        String email = uniqueEmail("outbox");
        HttpResult result = send(HttpRequest
                .newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/register"))
                .header("Content-Type", "application/json")
                .header("X-Correlation-Id", "cid-integration-outbox")
                .POST(HttpRequest.BodyPublishers.ofString(
                        JSON.writeValueAsString(new RegisterRequest(email, "Test User", PASSWORD)))));
        assertEquals(201, result.status());

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        // payload_json::text — JSONB arrives as a PGobject (not a String) via
        // queryForList otherwise.
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT status, event_type, aggregate_id, payload_json::text FROM identity.outbox_event WHERE aggregate_id = ?",
                UUID.fromString(result.body().get("userId").asText()));

        assertEquals(1, rows.size(), "registration must write exactly one outbox row");
        Map<String, Object> row = rows.get(0);
        assertEquals("PENDING", row.get("status"));
        assertEquals("user.registered", row.get("event_type"));
        JsonNode payload = JSON.readTree((String) row.get("payload_json"));
        assertEquals(email, payload.get("email").asText());
        assertEquals(result.body().get("userId").asText(), payload.get("userId").asText());
        assertEquals("cid-integration-outbox", payload.get("correlationId").asText());
    }

    @Test
    void actuatorMetricsEndpointsAreScrapeableAndOtherEndpointsStayClosed() throws Exception {
        HttpResponse<String> prometheus = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/prometheus")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, prometheus.statusCode());
        assertTrue(prometheus.body().contains("jvm_memory_used_bytes"),
                "prometheus scrape should expose JVM metrics");

        HttpResult metrics = get("/actuator/metrics");
        assertEquals(200, metrics.status());
        assertFalse(metrics.body().get("names").isEmpty());

        // Exposure review (brief P2.5, decision D2): only health/info/prometheus/metrics
        // are exposed. Anything else stays unreachable even unauthenticated — the
        // security layer (anyRequest().authenticated()) rejects with 401 before the
        // exposure layer's 404 is ever consulted.
        assertEquals(401, get("/actuator/env").status());
        assertEquals(401, get("/actuator/beans").status());
    }
}