package com.leetcode150.progress;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * End-to-end consumer pipeline (brief P4b, AC5 / decision D7): a real Kafka
 * record on {@code submission-events} is consumed by the booted listener and
 * applied to Postgres — state + streak + dedupe in ONE transaction. Covers
 * ACCEPTED and non-ACCEPTED verdicts and the dedupe replay contract (same
 * {@code eventId} twice → state changes once). Kafka container:
 * {@code apache/kafka:4.3.1} only (OutboxRelayIntegrationTest note: 3.9.x
 * rejects Testcontainers 2.0.5's listener scheme).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class SubmissionConsumerIntegrationTest {

    private static final String TOPIC = "submission-events";
    private static final UUID TWO_SUM_ID = UUID.fromString("00000002-0000-4000-8000-00000000002c");

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_progress_test")
            .withUsername("test")
            .withPassword("test");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.1");

    private static JdbcTemplate jdbc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.consumer.group-id", () -> "progress-consumer-it-" + UUID.randomUUID());
        registry.add("spring.kafka.consumer.auto-offset-reset", () -> "earliest");
        // Flip the test application.yml default: this suite NEEDS the listener.
        registry.add("spring.kafka.listener.auto-startup", () -> "true");
    }

    @BeforeEach
    void setUp() {
        DataSource dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
    }

    /** Hand-built payload (OutboxRelayIntegrationTest precedent — no mapper round trip). */
    private static String payload(UUID eventId, UUID submissionId, UUID userId, String verdict,
            String correlationId, Instant occurredAt) {
        return """
                {"eventId": "%s", "eventType": "submission.completed", "aggregateId": "%s", \
                "occurredAt": "%s", "correlationId": "%s", "submissionId": "%s", \
                "userId": "%s", "problemId": "%s", "language": "java", "verdict": "%s"}"""
                .formatted(eventId, submissionId, occurredAt, correlationId, submissionId,
                        userId, TWO_SUM_ID, verdict);
    }

    private static void publish(String key, String json) throws Exception {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName(),
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName()))) {
            producer.send(new ProducerRecord<>(TOPIC, key, json)).get(20, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    /** Bounded wait until the dedupe row for {@code eventId} exists (listener applied it). */
    private static void awaitDedupe(UUID eventId) {
        Instant deadline = Instant.now().plusSeconds(30);
        while (Instant.now().isBefore(deadline)) {
            Integer count = jdbc.queryForObject(
                    "SELECT count(*) FROM progress.consumer_dedup WHERE event_id = ?", Integer.class, eventId);
            if (count != null && count == 1) {
                return;
            }
            sleep(250);
        }
        throw new AssertionError("event " + eventId + " was never applied (no consumer_dedup row)");
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static List<Map<String, Object>> stateRows(UUID userId) {
        return jdbc.queryForList(
                "SELECT * FROM progress.user_problem_state WHERE user_id = ? AND problem_id = ?",
                userId, TWO_SUM_ID);
    }

    @Test
    void acceptedEventUpdatesStateAndStreak() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        // Millisecond precision: Postgres TIMESTAMPTZ stores microseconds, so a
        // nanosecond-precision Instant would not round-trip byte-identical.
        Instant occurredAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);

        publish(submissionId.toString(),
                payload(eventId, submissionId, userId, "ACCEPTED", "cid-accepted-" + eventId, occurredAt));
        awaitDedupe(eventId);

        List<Map<String, Object>> rows = stateRows(userId);
        assertEquals(1, rows.size(), "exactly one state row per user+problem");
        Map<String, Object> row = rows.get(0);
        assertEquals("SOLVED", row.get("status"));
        assertEquals(1, ((Number) row.get("attempts")).intValue());
        assertEquals(1, ((Number) row.get("accepted_count")).intValue());
        assertNotNull(row.get("solved_at"));
        assertEquals(Timestamp.from(occurredAt), row.get("last_submitted_at"));

        Map<String, Object> streak = jdbc.queryForMap(
                "SELECT * FROM progress.streak WHERE user_id = ?", userId);
        assertEquals(1, ((Number) streak.get("current_streak")).intValue());
        assertEquals(1, ((Number) streak.get("longest_streak")).intValue());
        assertEquals(java.sql.Date.valueOf(occurredAt.atZone(ZoneOffset.UTC).toLocalDate()),
                streak.get("last_active_date"));
    }

    @Test
    void nonAcceptedEventRecordsAnAttemptWithoutTouchingTheStreak() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        publish(submissionId.toString(),
                payload(eventId, submissionId, userId, "WRONG_ANSWER", "cid-wrong-" + eventId, Instant.now()));
        awaitDedupe(eventId);

        List<Map<String, Object>> rows = stateRows(userId);
        assertEquals(1, rows.size());
        Map<String, Object> row = rows.get(0);
        assertEquals("ATTEMPTED", row.get("status"));
        assertEquals(1, ((Number) row.get("attempts")).intValue());
        assertEquals(0, ((Number) row.get("accepted_count")).intValue());
        assertNull(row.get("solved_at"), "a non-accepted event never sets solved_at");

        Integer streakRows = jdbc.queryForObject(
                "SELECT count(*) FROM progress.streak WHERE user_id = ?", Integer.class, userId);
        assertEquals(0, streakRows, "streaks are updated on ACCEPTED events only (decision D7)");
    }

    @Test
    void duplicateEventIdIsAppliedOnlyOnce() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String json = payload(eventId, submissionId, userId, "ACCEPTED", "cid-dedupe-" + eventId, Instant.now());

        // At-least-once redelivery: the SAME eventId arrives twice (both
        // records are on the topic BEFORE the fresh group reads from earliest,
        // so the listener sees them back-to-back on one partition).
        publish(submissionId.toString(), json);
        publish(submissionId.toString(), json);
        awaitDedupe(eventId);
        // The duplicate is consumed milliseconds after the first; a bounded
        // settle window gives it every chance to (wrongly) land.
        sleep(3000);

        Map<String, Object> row = stateRows(userId).get(0);
        assertEquals(1, ((Number) row.get("attempts")).intValue(), "the replayed event must not add attempts");
        assertEquals(1, ((Number) row.get("accepted_count")).intValue());
        Integer dedupRows = jdbc.queryForObject(
                "SELECT count(*) FROM progress.consumer_dedup WHERE event_id = ?", Integer.class, eventId);
        assertEquals(1, dedupRows, "consumer_dedup keeps exactly one row per eventId");
        Map<String, Object> streak = jdbc.queryForMap(
                "SELECT * FROM progress.streak WHERE user_id = ?", userId);
        assertEquals(1, ((Number) streak.get("current_streak")).intValue(),
                "the replayed accept must not extend the streak");
    }
}
