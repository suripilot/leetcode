package com.leetcode150.progress;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.leetcode150.common.events.EventTopics;
import com.leetcode150.common.web.CorrelationIds;
import com.leetcode150.progress.internal.ProgressProperties;
import com.leetcode150.progress.internal.SubmissionEventApplier;
import com.leetcode150.progress.internal.messaging.SubmissionEventConsumer;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapSetter;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AC5 traceparent continuation (brief P4b, decision D7): the consumer span
 * {@code consume submission-events} joins the PRODUCER's trace. Hand-built
 * SDK + {@code InMemorySpanExporter} (OutboxRelayIntegrationTest precedent —
 * the booted app's SDK is not observable from a test), a real Kafka container
 * ({@code apache/kafka:4.3.1}) carrying the record with its injected W3C
 * {@code traceparent} header, and real Postgres for the applier. Also asserts
 * the payload {@code correlationId} lands in the MDC during handling and on
 * the consumer span.
 */
@Testcontainers
@Tag("integration")
class SubmissionEventConsumerTraceIntegrationTest {

    private static final UUID TWO_SUM_ID = UUID.fromString("00000002-0000-4000-8000-00000000002c");

    private static final TextMapSetter<Map<String, String>> MAP_SETTER =
            (carrier, key, value) -> carrier.put(key, value);

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_progress_trace_test")
            .withUsername("test")
            .withPassword("test");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.1");

    private static DataSource dataSource;
    private static JdbcTemplate jdbc;
    private static SdkTracerProvider tracerProvider;
    private static InMemorySpanExporter spanExporter;
    private static Tracer tracer;
    private static MdcCapturingApplier applier;
    private static SubmissionEventConsumer consumer;

    /** Captures the MDC correlationId the consumer stamps before applying. */
    static class MdcCapturingApplier extends SubmissionEventApplier {

        private volatile String capturedCorrelationId;

        MdcCapturingApplier(DataSource dataSource, ProgressProperties properties) {
            super(dataSource, properties);
        }

        @Override
        public boolean apply(com.leetcode150.common.events.SubmissionCompletedEvent event) {
            this.capturedCorrelationId = MDC.get(CorrelationIds.MDC_KEY);
            return super.apply(event);
        }
    }

    @BeforeAll
    static void setUpAll() {
        // Flyway applies the real V1–V3 migrations (same classpath location the
        // service uses; the schema is created by Flyway, as in production).
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("progress")
                .locations("classpath:db/migration")
                .load()
                .migrate();

        dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);

        spanExporter = InMemorySpanExporter.create();
        tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(spanExporter))
                .build();
        tracer = tracerProvider.get("progress-consumer-trace-it");

        applier = new MdcCapturingApplier(dataSource, new ProgressProperties());
        consumer = new SubmissionEventConsumer(applier, JsonMapper.builder().build(), tracer);
    }

    @BeforeEach
    void resetExporterAndMdc() {
        spanExporter.reset();
        MDC.remove(CorrelationIds.MDC_KEY);
        applier.capturedCorrelationId = null;
    }

    @Test
    void consumerSpanJoinsTheProducerTraceAndCarriesTheCorrelationId() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String correlationId = "cid-trace-" + eventId;
        Instant occurredAt = Instant.now();

        // Producer side: a root span whose context is injected into the W3C
        // traceparent header (the relay publishes inside its producer span).
        Span producerSpan = tracer.spanBuilder("judge submission")
                .setSpanKind(SpanKind.PRODUCER)
                .startSpan();
        Map<String, String> carrier = new HashMap<>();
        try (Scope scope = producerSpan.makeCurrent()) {
            W3CTraceContextPropagator.getInstance().inject(Context.current(), carrier, MAP_SETTER);
        }
        producerSpan.end();

        String traceparent = carrier.get("traceparent");
        assertNotNull(traceparent, "the producer must inject a traceparent header");
        assertTrue(traceparent.matches("00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}"),
                "unexpected traceparent: " + traceparent);

        String payload = """
                {"eventId": "%s", "eventType": "submission.completed", "aggregateId": "%s", \
                "occurredAt": "%s", "correlationId": "%s", "submissionId": "%s", \
                "userId": "%s", "problemId": "%s", "language": "java", "verdict": "ACCEPTED"}"""
                .formatted(eventId, submissionId, occurredAt, correlationId, submissionId,
                        userId, TWO_SUM_ID);
        List<Header> headers = List.of(new RecordHeader("traceparent",
                traceparent.getBytes(StandardCharsets.UTF_8)));

        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName(),
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName()))) {
            producer.send(new ProducerRecord<>(EventTopics.SUBMISSION_EVENTS, null, null,
                    submissionId.toString(), payload, headers)).get(20, TimeUnit.SECONDS);
        }

        // A raw consumer fetches the record exactly as the listener would.
        ConsumerRecord<String, String> record;
        try (KafkaConsumer<String, String> raw = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "progress-trace-it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName(),
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName()))) {
            raw.subscribe(List.of(EventTopics.SUBMISSION_EVENTS));
            record = pollUntilKey(raw, submissionId.toString());
        }

        // Handle the record through the production consumer component.
        consumer.onSubmissionCompleted(record);

        tracerProvider.forceFlush().join(10, TimeUnit.SECONDS);
        List<SpanData> spans = spanExporter.getFinishedSpanItems();

        SpanData consumerSpan = spans.stream()
                .filter(span -> span.getName().equals(SubmissionEventConsumer.SPAN_NAME))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no consumer span exported; spans: "
                        + spans.stream().map(SpanData::getName).toList()));

        // The contract: the consumer span JOINS the producer's trace.
        assertEquals(producerSpan.getSpanContext().getTraceId(), consumerSpan.getTraceId(),
                "the consumer span must carry the producer span's trace");
        assertEquals(producerSpan.getSpanContext().getSpanId(), consumerSpan.getParentSpanId(),
                "the consumer span's parent must be the producer span");
        assertEquals(SpanKind.CONSUMER, consumerSpan.getKind());

        // Messaging + correlation attributes on the consumer span.
        assertEquals("kafka", consumerSpan.getAttributes().get(AttributeKey.stringKey("messaging.system")));
        assertEquals(EventTopics.SUBMISSION_EVENTS,
                consumerSpan.getAttributes().get(AttributeKey.stringKey("messaging.destination.name")));
        assertEquals("process", consumerSpan.getAttributes().get(AttributeKey.stringKey("messaging.operation")));
        assertEquals(submissionId.toString(),
                consumerSpan.getAttributes().get(AttributeKey.stringKey("messaging.message.key")));
        assertEquals(eventId.toString(),
                consumerSpan.getAttributes().get(AttributeKey.stringKey("messaging.message.id")));
        assertEquals(correlationId,
                consumerSpan.getAttributes().get(AttributeKey.stringKey(CorrelationIds.SPAN_ATTRIBUTE)));

        // The payload correlationId rode the MDC during handling and was
        // restored (removed) afterwards.
        assertEquals(correlationId, applier.capturedCorrelationId,
                "the consumer must stamp the payload correlationId into the MDC");
        assertNull(MDC.get(CorrelationIds.MDC_KEY), "the MDC must be restored after handling");

        // The applier really wrote to Postgres (one transaction end to end).
        Integer attempts = jdbc.queryForObject(
                "SELECT attempts FROM progress.user_problem_state WHERE user_id = ? AND problem_id = ?",
                Integer.class, userId, TWO_SUM_ID);
        assertEquals(1, attempts);
        Integer currentStreak = jdbc.queryForObject(
                "SELECT current_streak FROM progress.streak WHERE user_id = ?", Integer.class, userId);
        assertEquals(1, currentStreak);
    }

    private static ConsumerRecord<String, String> pollUntilKey(KafkaConsumer<String, String> consumer, String key) {
        Instant deadline = Instant.now().plusSeconds(30);
        List<String> seen = new ArrayList<>();
        while (Instant.now().isBefore(deadline)) {
            ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
            for (ConsumerRecord<String, String> record : records) {
                seen.add(record.key());
                if (key.equals(record.key())) {
                    return record;
                }
            }
        }
        throw new AssertionError("no record with key " + key + " consumed; seen: " + seen);
    }
}
