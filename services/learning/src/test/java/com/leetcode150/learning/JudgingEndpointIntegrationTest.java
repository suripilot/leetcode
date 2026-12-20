package com.leetcode150.learning;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Producer-side contract test for the internal judging endpoint (brief P4,
 * decision D4; both-sides rule): the JSON emitted for the seeded Two Sum
 * content must be EXACTLY the shape the execution service's
 * {@code LearningJudgingClientContractTest} consumes. Also pins the
 * service-token gate (401 without/with a wrong token) and the 404 for an
 * unknown problem.
 *
 * <p>No JWT is involved: the endpoint is permit-pathed and guarded by
 * {@code ServiceTokenFilter} (X-Service-Token), never routed through the
 * gateway.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class JudgingEndpointIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_learning")
            .withUsername("test")
            .withPassword("test");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SERVICE_TOKEN = "learning-test-service-token";
    private static final UUID TWO_SUM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        // The permit-path normally comes from config-repo/learning.yaml (the
        // test context disables Config Server); the filter does the authn.
        registry.add("leetcode150.security.permit-paths[0]", () -> "/internal/v1/**");
        registry.add("leetcode150.service.token", () -> SERVICE_TOKEN);
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> getJudging(UUID problemId, String serviceToken) throws Exception {
        HttpRequest.Builder builder = HttpRequest
                .newBuilder(URI.create("http://localhost:" + port
                        + "/internal/v1/problems/" + problemId + "/judging"))
                .GET();
        if (serviceToken != null) {
            builder.header("X-Service-Token", serviceToken);
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void emittedJsonIsExactlyTheD4ContractShape() throws Exception {
        HttpResponse<String> response = getJudging(TWO_SUM_ID, SERVICE_TOKEN);
        assertEquals(200, response.statusCode(), response.body());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").contains("application/json"));

        JsonNode body = JSON.readTree(response.body());
        assertEquals(TWO_SUM_ID.toString(), body.path("problemId").asString());
        assertEquals("two-sum", body.path("slug").asString());
        // D4: the entry method is the camelCase of the slug.
        assertEquals("twoSum", body.path("entryMethod").asString());

        JsonNode testCases = body.path("testCases");
        assertTrue(testCases.isArray());
        assertEquals(5, testCases.size(), "the V4 seed carries 3 visible + 2 hidden cases");

        Set<String> visibleIds = new HashSet<>();
        Set<String> hiddenIds = new HashSet<>();
        for (JsonNode testCase : testCases) {
            String id = testCase.path("id").asString();
            boolean hidden = testCase.path("hidden").asBoolean();
            (hidden ? hiddenIds : visibleIds).add(id);
            // Every case carries an object input and an expected output.
            assertTrue(testCase.path("input").isObject(), id);
            assertTrue(testCase.path("input").has("nums"), id);
            assertTrue(testCase.path("input").has("target"), id);
            assertNotNull(testCase.path("expectedOutput"));
        }
        assertEquals(Set.of("tc-visible-1", "tc-visible-2", "tc-visible-3"), visibleIds);
        assertEquals(Set.of("tc-hidden-1", "tc-hidden-2"), hiddenIds);

        // The exact input/expected values the consumer contract test pins.
        JsonNode first = testCases.get(0);
        assertEquals("tc-visible-1", first.path("id").asString());
        assertEquals(9, first.path("input").path("target").asInt());
        assertEquals(2, first.path("input").path("nums").get(0).asInt());
        assertEquals(0, first.path("expectedOutput").get(0).asInt());
        assertEquals(1, first.path("expectedOutput").get(1).asInt());
        assertFalse(first.path("hidden").asBoolean());
    }

    @Test
    void missingServiceTokenIs401() throws Exception {
        HttpResponse<String> response = getJudging(TWO_SUM_ID, null);
        assertEquals(401, response.statusCode());
        assertTrue(response.body().contains("X-Service-Token"), response.body());
    }

    @Test
    void wrongServiceTokenIs401() throws Exception {
        HttpResponse<String> response = getJudging(TWO_SUM_ID, "not-the-token");
        assertEquals(401, response.statusCode());
    }

    @Test
    void blankServiceTokenIs401() throws Exception {
        HttpResponse<String> response = getJudging(TWO_SUM_ID, "   ");
        assertEquals(401, response.statusCode());
    }

    @Test
    void unknownProblemIs404() throws Exception {
        HttpResponse<String> response = getJudging(UUID.randomUUID(), SERVICE_TOKEN);
        assertEquals(404, response.statusCode());
        assertEquals(404, JSON.readTree(response.body()).path("status").asInt());
    }
}
