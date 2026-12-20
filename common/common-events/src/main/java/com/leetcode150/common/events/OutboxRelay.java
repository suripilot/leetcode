package com.leetcode150.common.events;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;

/**
 * Transactional-outbox relay (brief P2.5, decision D3): claims pending rows in small
 * batches ({@code FOR UPDATE SKIP LOCKED}), publishes each to Kafka inside its own
 * producer span, injects the W3C {@code traceparent} header explicitly, and marks the
 * row {@code PUBLISHED} or {@code FAILED}. At-least-once: a crash between send and
 * mark re-publishes, so Phase 6 consumers dedupe by {@code eventId}.
 * <p>
 * The relay owns its transactions: the service's JPA transaction manager does not
 * expose its connection to JDBC, so a dedicated {@link DataSourceTransactionManager}
 * (deliberately not a bean) keeps claim and mark on one connection and holds the row
 * locks across the batch.
 */
public class OutboxRelay implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    static final String CORRELATION_ATTRIBUTE = "correlation.id";
    static final String TRACEPARENT_HEADER = "traceparent";

    private final JdbcTemplate jdbcTemplate;

    private final TransactionTemplate transactionTemplate;

    private final KafkaTemplate<String, String> kafkaTemplate;

    private final Tracer tracer;

    private final ObjectMapper objectMapper;

    private final OutboxRelayProperties properties;

    private final Counter publishedCounter;

    private final Counter failedCounter;

    private final String selectPendingSql;

    private final String markPublishedSql;

    private final String markFailedSql;

    private final ScheduledExecutorService scheduler;

    private volatile ScheduledFuture<?> scheduledFuture;

    private volatile boolean running;

    public OutboxRelay(DataSource dataSource, KafkaTemplate<String, String> kafkaTemplate, Tracer tracer,
            ObjectMapper objectMapper, OutboxRelayProperties properties, MeterRegistry meterRegistry) {
        Assert.notNull(dataSource, "dataSource must not be null");
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.transactionTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.kafkaTemplate = kafkaTemplate;
        this.tracer = tracer;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.publishedCounter = Counter.builder("leetcode150.outbox.events.published")
                .description("Outbox events published to Kafka")
                .register(meterRegistry);
        this.failedCounter = Counter.builder("leetcode150.outbox.events.failed")
                .description("Outbox events marked FAILED after a publish error")
                .register(meterRegistry);
        this.selectPendingSql = ("SELECT id, aggregate_id, event_type, payload_json FROM %s.outbox_event "
                + "WHERE status = 'PENDING' ORDER BY created_at LIMIT ? FOR UPDATE SKIP LOCKED")
                .formatted(properties.getSchema());
        this.markPublishedSql = "UPDATE %s.outbox_event SET status = ?, published_at = ? WHERE id = ?"
                .formatted(properties.getSchema());
        this.markFailedSql = "UPDATE %s.outbox_event SET status = ? WHERE id = ?"
                .formatted(properties.getSchema());
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "outbox-relay");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public void start() {
        this.scheduledFuture = this.scheduler.scheduleWithFixedDelay(this::pollSafely,
                this.properties.getPollInterval().toMillis(), this.properties.getPollInterval().toMillis(),
                TimeUnit.MILLISECONDS);
        this.running = true;
    }

    @Override
    public void stop() {
        this.running = false;
        if (this.scheduledFuture != null) {
            this.scheduledFuture.cancel(false);
        }
        this.scheduler.shutdown();
    }

    @Override
    public boolean isRunning() {
        return this.running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    private void pollSafely() {
        try {
            int published = pollOnce();
            if (published > 0) {
                log.info("Published {} outbox event(s) to topic {}", published, this.properties.getTopic());
            }
        }
        catch (RuntimeException ex) {
            log.error("Outbox relay poll failed", ex);
        }
    }

    /**
     * Claims one batch of pending rows and publishes each. Public for deterministic
     * tests; the scheduler calls the same method.
     *
     * @return the number of events published in this batch
     */
    public int pollOnce() {
        Integer published = this.transactionTemplate.execute(status -> publishBatch());
        return (published == null) ? 0 : published;
    }

    private int publishBatch() {
        List<OutboxRow> rows = this.jdbcTemplate.query(this.selectPendingSql,
                (rs, rowNum) -> new OutboxRow(rs.getObject("id", UUID.class),
                        rs.getObject("aggregate_id", UUID.class), rs.getString("event_type"),
                        rs.getString("payload_json")),
                this.properties.getBatchSize());
        int published = 0;
        for (OutboxRow row : rows) {
            try {
                publish(row);
                // java.sql.Timestamp: Spring JDBC cannot infer a SQL type for a bare
                // java.time.Instant parameter ("Can't infer the SQL type ...").
                this.jdbcTemplate.update(this.markPublishedSql, OutboxStatus.PUBLISHED.name(),
                        Timestamp.from(Instant.now()), row.id());
                published++;
                this.publishedCounter.increment();
            }
            catch (RuntimeException ex) {
                log.warn("Outbox event {} ({}) failed to publish; marking FAILED", row.id(), row.eventType(), ex);
                this.jdbcTemplate.update(this.markFailedSql, OutboxStatus.FAILED.name(), row.id());
                this.failedCounter.increment();
            }
        }
        return published;
    }

    private void publish(OutboxRow row) {
        Span span = this.tracer.spanBuilder("publish " + this.properties.getTopic())
                .setSpanKind(SpanKind.CLIENT)
                .setAttribute("messaging.system", "kafka")
                .setAttribute("messaging.destination.name", this.properties.getTopic())
                .setAttribute("messaging.operation", "publish")
                .startSpan();
        try (Scope scope = span.makeCurrent()) {
            String correlationId = correlationIdOf(row.payloadJson());
            if (correlationId != null) {
                span.setAttribute(CORRELATION_ATTRIBUTE, correlationId);
            }
            Map<String, String> carrier = new HashMap<>();
            W3CTraceContextPropagator.getInstance().inject(Context.current(), carrier, Map::put);
            ProducerRecord<String, String> record = new ProducerRecord<>(this.properties.getTopic(),
                    row.aggregateId().toString(), row.payloadJson());
            String traceParent = carrier.get(TRACEPARENT_HEADER);
            if (traceParent != null) {
                record.headers().add(TRACEPARENT_HEADER, traceParent.getBytes(StandardCharsets.UTF_8));
            }
            this.kafkaTemplate.send(record).get(this.properties.getPublishTimeout().toMillis(), TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            failSpan(span, ex);
            throw new IllegalStateException("Interrupted while publishing outbox event " + row.id(), ex);
        }
        catch (ExecutionException | TimeoutException ex) {
            failSpan(span, ex);
            throw new IllegalStateException("Kafka publish failed for outbox event " + row.id(), ex);
        }
        finally {
            span.end();
        }
    }

    private void failSpan(Span span, Throwable error) {
        span.recordException(error);
        span.setStatus(StatusCode.ERROR, String.valueOf(error.getMessage()));
    }

    /**
     * Best-effort: a missing or unparseable correlationId never blocks the publish.
     */
    private String correlationIdOf(String payloadJson) {
        try {
            JsonNode node = this.objectMapper.readTree(payloadJson).path("correlationId");
            return (node.isString() && !node.asString().isBlank()) ? node.asString() : null;
        }
        catch (RuntimeException ex) {
            return null;
        }
    }

    record OutboxRow(UUID id, UUID aggregateId, String eventType, String payloadJson) {
    }
}