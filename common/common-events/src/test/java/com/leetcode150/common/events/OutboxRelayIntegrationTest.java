package com.leetcode150.common.events;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end relay round trip (brief P2.5, decision D3 / AC4): the relay publishes a
 * row to Kafka inside a producer span and injects the W3C {@code traceparent} header;
 * a raw consumer must see the header, and its trace ID must match the producer span's
 * trace (same trace the {@code correlation.id} attribute rides on).
 */
@Testcontainers
@Tag("integration")
class OutboxRelayIntegrationTest {

    private static final String SCHEMA = "events_test";
    private static final String TOPIC = "user-events";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_outbox_test")
            .withUsername("test")
            .withPassword("test");

    @Container
    // apache/kafka 3.9.x rejects Testcontainers 2.0.5's listener scheme ("advertised.listeners
    // cannot use the nonroutable meta-address 0.0.0.0"); 4.3.1 (the former :latest) boots with it.
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.1");

    private static DataSource dataSource;
    private static JdbcTemplate jdbc;
    private static SdkTracerProvider tracerProvider;
    private static InMemorySpanExporter spanExporter;
    private static Tracer tracer;
    private static OutboxRelay relay;

    record Fixture(UUID id, UUID aggregateId, String correlationId) {
    }

    @BeforeAll
    static void setUpAll() {
        dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        // Mirrors identity's V2__outbox_events.sql.
        jdbc.execute(("CREATE SCHEMA IF NOT EXISTS %s").formatted(SCHEMA));
        jdbc.execute(("CREATE TABLE %s.outbox_event ("
                + "id UUID PRIMARY KEY, "
                + "aggregate_type VARCHAR(64) NOT NULL, "
                + "aggregate_id UUID NOT NULL, "
                + "event_type VARCHAR(120) NOT NULL, "
                + "payload_json JSONB NOT NULL, "
                + "status VARCHAR(16) NOT NULL DEFAULT 'PENDING', "
                + "created_at TIMESTAMPTZ NOT NULL DEFAULT now(), "
                + "published_at TIMESTAMPTZ)").formatted(SCHEMA));
        jdbc.execute(("CREATE INDEX idx_outbox_pending ON %s.outbox_event (created_at) "
                + "WHERE status = 'PENDING'").formatted(SCHEMA));

        spanExporter = InMemorySpanExporter.create();
        tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(spanExporter))
                .build();
        tracer = tracerProvider.get("common-events-test");

        relay = new OutboxRelay(dataSource, kafkaTemplate(KAFKA.getBootstrapServers()), tracer,
                JsonMapper.builder().build(), properties(Duration.ofSeconds(10)), new SimpleMeterRegistry());
    }

    @BeforeEach
    void resetExportedSpans() {
        // Each test must only see its own producer spans: the unreachable-broker test
        // also ends a "publish <topic>" span (failed), and the JUnit method order is
        // not guaranteed — without the reset, findFirst() can pick the stale span.
        spanExporter.reset();
    }

    private static OutboxRelayProperties properties(Duration publishTimeout) {
        OutboxRelayProperties properties = new OutboxRelayProperties();
        properties.setSchema(SCHEMA);
        properties.setTopic(TOPIC);
        properties.setBatchSize(10);
        properties.setPublishTimeout(publishTimeout);
        return properties;
    }

    private static KafkaTemplate<String, String> kafkaTemplate(String bootstrapServers) {
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName(),
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName())));
    }

    private Fixture insertPendingRow() {
        UUID id = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        String correlationId = "cid-relay-integration";
        String payload = "{\"eventId\":\"" + id + "\",\"aggregateId\":\"" + aggregateId + "\","
                + "\"eventType\":\"user.registered\",\"occurredAt\":\"2026-12-20T00:00:00Z\","
                + "\"userId\":\"" + aggregateId + "\",\"email\":\"user@example.com\","
                + "\"displayName\":\"Test User\",\"correlationId\":\"" + correlationId + "\"}";
        jdbc.update(("INSERT INTO %s.outbox_event (id, aggregate_type, aggregate_id, event_type, payload_json, status) "
                + "VALUES (?, 'User', ?, 'user.registered', ?::jsonb, 'PENDING')").formatted(SCHEMA),
                id, aggregateId, payload);
        return new Fixture(id, aggregateId, correlationId);
    }

    @Test
    void relayPublishesWithTraceparentMatchingTheProducerSpanTrace() throws Exception {
        Fixture fixture = insertPendingRow();

        int published = relay.pollOnce();

        assertEquals(1, published);
        assertEquals("PUBLISHED", statusOf(fixture.id()));
        assertNotNull(publishedAtOf(fixture.id()));

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "relay-test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName(),
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName()))) {
            consumer.subscribe(List.of(TOPIC));
            ConsumerRecord<String, String> record = pollOne(consumer);

            assertEquals(fixture.aggregateId().toString(), record.key());
            assertTrue(record.value().contains(fixture.correlationId()));

            Header traceparent = record.headers().lastHeader(OutboxRelay.TRACEPARENT_HEADER);
            assertNotNull(traceparent, "the relay must inject a W3C traceparent header");
            String header = new String(traceparent.value(), StandardCharsets.UTF_8);
            // W3C: version-traceid-parentid-flags; flags is two hex chars and the contract is
            // the sampled bit (0x01). OTel SDK 1.68 also sets its random-trace-id bit (0x02)
            // on locally generated root spans, so the byte is typically "03" — assert the bit,
            // not the literal byte.
            assertTrue(header.matches("00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}"),
                    "unexpected traceparent: " + header);
            // Layout: "00-" (0-2) + traceId (3-34) + "-" (35) + parentId (36-51) + "-" (52) + flags (53-54).
            int flags = Integer.parseInt(header.substring(53, 55), 16);
            assertTrue((flags & 0x01) != 0, "traceparent must carry the sampled flag: " + header);
            String traceId = header.substring(3, 35);

            tracerProvider.forceFlush().join(10, TimeUnit.SECONDS);
            List<SpanData> spans = spanExporter.getFinishedSpanItems();
            SpanData producerSpan = spans.stream()
                    .filter(span -> span.getName().equals("publish " + TOPIC))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no producer span exported"));
            assertEquals(traceId, producerSpan.getTraceId(),
                    "the consumed traceparent must carry the producer span's trace");
            assertEquals(fixture.correlationId(),
                    producerSpan.getAttributes().get(AttributeKey.stringKey(OutboxRelay.CORRELATION_ATTRIBUTE)));
            assertEquals("kafka",
                    producerSpan.getAttributes().get(AttributeKey.stringKey("messaging.system")));
            assertEquals(TOPIC,
                    producerSpan.getAttributes().get(AttributeKey.stringKey("messaging.destination.name")));
        }
    }

    @Test
    void relayMarksTheRowFailedWhenTheBrokerIsUnreachable() {
        Fixture fixture = insertPendingRow();
        OutboxRelay brokenRelay = new OutboxRelay(dataSource, kafkaTemplate("localhost:1"), tracer,
                JsonMapper.builder().build(), properties(Duration.ofSeconds(2)), new SimpleMeterRegistry());

        int published = brokenRelay.pollOnce();

        assertEquals(0, published);
        assertEquals("FAILED", statusOf(fixture.id()));
    }

    private String statusOf(UUID id) {
        return jdbc.queryForObject(
                "SELECT status FROM %s.outbox_event WHERE id = ?".formatted(SCHEMA), String.class, id);
    }

    private Instant publishedAtOf(UUID id) {
        return jdbc.queryForObject(
                "SELECT published_at FROM %s.outbox_event WHERE id = ?".formatted(SCHEMA), Instant.class, id);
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
}