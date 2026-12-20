package com.leetcode150.execution;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P4, decision D3 step 3 / AC4: the worker persists the verdict AND the
 * {@code SubmissionCompletedEvent} outbox row in ONE transaction; the
 * transactional-outbox relay (common-events, enabled exactly as
 * config-repo/execution.yaml enables it) publishes to Kafka with the W3C
 * {@code traceparent} header and the payload correlationId. Infrastructure
 * failures end the submission FAILED and publish NOTHING (no outbox row, no
 * Kafka record, no verdict-tagged counter increment).
 *
 * <p>Runs the full worker profile against a real Docker daemon + the real
 * sandbox image; learning is stood in by {@link FakeLearningJudgingServer}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("worker")
@Testcontainers
@Tag("integration")
class SubmissionEventsKafkaIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_execution")
            .withUsername("test")
            .withPassword("test");

    @Container
    // apache/kafka 3.9.x rejects Testcontainers 2.0.5's listener scheme; 4.3.1
    // boots with it (OutboxRelayIntegrationTest precedent).
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.1");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SERVICE_TOKEN = "test-service-token";
    private static final String SANDBOX_IMAGE = "leetcode150/execution-sandbox:latest";
    private static final String TOPIC = "submission-events";
    private static final String COUNTER = "leetcode150.execution.submissions";
    private static final UUID TWO_SUM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");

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
        // The relay exactly as config-repo/execution.yaml enables it (schema
        // execution comes from the test application.yml persistence topology).
        registry.add("leetcode150.events.outbox.enabled", () -> "true");
        registry.add("leetcode150.events.outbox.topic", () -> TOPIC);
        registry.add("leetcode150.events.outbox.poll-interval", () -> "200ms");
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        // Mirror config-repo/application.yaml (brief P2.5, D2 — dev samples
        // everything). The Boot-autoconfigured SDK's default ratio sampler
        // otherwise drops the relay's root producer span and the injected
        // traceparent loses the sampled flag (caught by kafka-race-fix.log:
        // flags 02 instead of 01/03; the common-events relay test is green
        // only because it hand-builds an always-on SDK).
        registry.add("management.tracing.sampling.probability", () -> "1.0");
    }

    @LocalServerPort
    private int port;

    @Autowired
    private MeterRegistry meterRegistry;

    private final HttpClient http = HttpClient.newHttpClient();
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        FakeLearningJudgingServer.reset();
        DataSource dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
    }

    private UUID submit(String bearer, String code, String correlationId) throws Exception {
        String body = """
                {"problemId": "%s", "language": "java", "code": %s}"""
                .formatted(TWO_SUM_ID, JSON.writeValueAsString(code));
        HttpRequest.Builder builder = HttpRequest
                .newBuilder(URI.create("http://localhost:" + port + "/api/v1/submissions"))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", "application/json")
                .header("Authorization", bearer)
                .header("X-Correlation-Id", correlationId);
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(202, response.statusCode(), response.body());
        JsonNode accepted = JSON.readTree(response.body());
        assertEquals("QUEUED", accepted.path("status").asString());
        return UUID.fromString(accepted.path("submissionId").asString());
    }

    private JsonNode awaitTerminal(String bearer, UUID submissionId) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(45));
        JsonNode last = null;
        while (Instant.now().isBefore(deadline)) {
            HttpRequest request = HttpRequest
                    .newBuilder(URI.create("http://localhost:" + port + "/api/v1/submissions/" + submissionId))
                    .header("Authorization", bearer)
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
            last = JSON.readTree(response.body());
            String status = last.path("status").asString();
            if ("COMPLETED".equals(status) || "FAILED".equals(status)) {
                return last;
            }
            Thread.sleep(250);
        }
        throw new AssertionError("submission " + submissionId + " did not reach a terminal status: " + last);
    }

    private ConsumerRecord<String, String> pollOne(KafkaConsumer<String, String> consumer) {
        Instant deadline = Instant.now().plusSeconds(20);
        while (Instant.now().isBefore(deadline)) {
            ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
            if (!records.isEmpty()) {
                return records.iterator().next();
            }
        }
        throw new AssertionError("no record consumed from " + TOPIC + " within the timeout");
    }

    private static KafkaConsumer<String, String> consumer() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "execution-ac4-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,
                org.apache.kafka.common.serialization.StringDeserializer.class.getName(),
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
                org.apache.kafka.common.serialization.StringDeserializer.class.getName()));
    }

    /** Total across all verdict/mode tag combinations (monotonic counter). */
    private int submissionsCounterCount() {
        return (int) meterRegistry.find(COUNTER).counters().stream()
                .mapToDouble(counter -> counter.count())
                .sum();
    }

    // ---- AC4 happy path: verdict + outbox row in one transaction → Kafka ----

    @Test
    void acceptedSubmissionIsRelayedToKafkaWithTraceparentAndCorrelationId() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        String correlationId = "cid-ac4-" + UUID.randomUUID();
        int counterBefore = submissionsCounterCount();

        UUID submissionId = submit(bearer, ACCEPTED_CODE, correlationId);
        JsonNode terminal = awaitTerminal(bearer, submissionId);
        assertEquals("COMPLETED", terminal.path("status").asString());
        assertEquals("ACCEPTED", terminal.path("verdict").asString());

        // The verdict-tagged counter incremented exactly once (D3: COMPLETED rows).
        assertEquals(counterBefore + 1, submissionsCounterCount());

        // The outbox row exists and the relay marks it PUBLISHED. The relay
        // is asynchronous: the row lands in the verdict's transaction, the
        // relay's NEXT poll (≤ poll-interval away) picks it up, and the
        // producer's FIRST send pays the Kafka bootstrap — so bound-wait for
        // PUBLISHED instead of reading the row once the instant the verdict
        // lands (caught by integration-exec4.log: PENDING vs PUBLISHED).
        Instant outboxDeadline = Instant.now().plusSeconds(30);
        String outboxStatus = null;
        String eventType = null;
        while (Instant.now().isBefore(outboxDeadline)) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT status, event_type FROM execution.outbox_event WHERE aggregate_id = ?", submissionId);
            assertEquals(1, rows.size(), "exactly one outbox row per completed submission");
            outboxStatus = (String) rows.get(0).get("status");
            eventType = (String) rows.get(0).get("event_type");
            if ("PUBLISHED".equals(outboxStatus)) {
                break;
            }
            Thread.sleep(250);
        }
        assertEquals("PUBLISHED", outboxStatus);
        assertEquals("submission.completed", eventType);

        // Consume the record: key = aggregateId, payload = the event, W3C
        // traceparent header present and sampled.
        try (KafkaConsumer<String, String> kafkaConsumer = consumer()) {
            kafkaConsumer.subscribe(List.of(TOPIC));
            ConsumerRecord<String, String> record = pollOne(kafkaConsumer);
            // The relay may have published earlier rows of this suite; keep
            // polling until OUR record arrives (the loop above returns the
            // first record — re-poll if it is not ours).
            Instant deadline = Instant.now().plusSeconds(20);
            while (!record.key().equals(submissionId.toString()) && Instant.now().isBefore(deadline)) {
                record = pollOne(kafkaConsumer);
            }
            assertEquals(submissionId.toString(), record.key(), "key must be the aggregateId");

            JsonNode payload = JSON.readTree(record.value());
            assertEquals("submission.completed", payload.path("eventType").asString());
            assertEquals(submissionId.toString(), payload.path("submissionId").asString());
            assertEquals(submissionId.toString(), payload.path("aggregateId").asString());
            assertEquals(TestJwksServer.subjectOf(bearer), payload.path("userId").asString());
            assertEquals(TWO_SUM_ID.toString(), payload.path("problemId").asString());
            assertEquals("java", payload.path("language").asString());
            assertEquals("ACCEPTED", payload.path("verdict").asString());
            // The stored correlationId rides the payload (worker MDC → event).
            assertEquals(correlationId, payload.path("correlationId").asString());

            Header traceparent = record.headers().lastHeader("traceparent");
            assertNotNull(traceparent, "the relay must inject a W3C traceparent header");
            String header = new String(traceparent.value(), StandardCharsets.UTF_8);
            assertTrue(header.matches("00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}"),
                    "unexpected traceparent: " + header);
            int flags = Integer.parseInt(header.substring(53, 55), 16);
            assertTrue((flags & 0x01) != 0, "traceparent must carry the sampled flag: " + header);
        }
    }

    // ---- AC4 negative: infrastructure failure publishes nothing ----

    @Test
    void infrastructureFailureEndsFailedAndPublishesNothing() throws Exception {
        String bearer = TestJwksServer.bearer("SOLUTION_SUBMIT");
        int counterBefore = submissionsCounterCount();

        // Deterministic judge-time outage: the enqueue pre-check is the FIRST
        // fetch for the problem (always 200), the worker's judge-time fetch is
        // the next one (503 once) → FAILED, no verdict, no outbox row.
        FakeLearningJudgingServer.armFailAfterFirst(TWO_SUM_ID);

        UUID submissionId = submit(bearer, ACCEPTED_CODE, "cid-failed-" + UUID.randomUUID());
        JsonNode terminal = awaitTerminal(bearer, submissionId);

        assertEquals("FAILED", terminal.path("status").asString());
        assertEquals("learning is unavailable", terminal.path("message").asString());
        assertTrue(terminal.path("verdict").isNull() || terminal.path("verdict").isMissingNode(),
                "FAILED rows carry no verdict");

        // No outbox row for FAILED (D3 step 3).
        Integer rowCount = jdbc.queryForObject(
                "SELECT count(*) FROM execution.outbox_event WHERE aggregate_id = ?", Integer.class, submissionId);
        assertEquals(0, rowCount, "FAILED must not write an outbox row");

        // No Kafka record for this submission within a bounded window, and no
        // verdict-tagged counter increment (FAILED rows are not counted).
        try (KafkaConsumer<String, String> kafkaConsumer = consumer()) {
            kafkaConsumer.subscribe(List.of(TOPIC));
            Instant deadline = Instant.now().plusSeconds(5);
            List<String> keys = new ArrayList<>();
            while (Instant.now().isBefore(deadline)) {
                ConsumerRecords<String, String> records = kafkaConsumer.poll(Duration.ofMillis(500));
                records.forEach(record -> keys.add(record.key()));
            }
            assertFalse(keys.contains(submissionId.toString()),
                    "FAILED must not publish anything, saw keys: " + keys);
        }
        assertEquals(counterBefore, submissionsCounterCount(), "FAILED rows are not counted");
    }
}
