package com.leetcode150.progress.internal.messaging;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.leetcode150.common.events.EventTopics;
import com.leetcode150.common.events.SubmissionCompletedEvent;
import com.leetcode150.common.web.CorrelationIds;
import com.leetcode150.progress.internal.SubmissionEventApplier;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import tools.jackson.databind.ObjectMapper;

/**
 * Kafka consumer for {@code submission.completed} on
 * {@link EventTopics#SUBMISSION_EVENTS} (brief P4b, decision D7).
 * <p>
 * Per record: extracts the W3C {@code traceparent} header and continues the
 * producer's trace in a {@code consume submission-events} span (mirroring the
 * outbox relay's producer span), stamps the payload {@code correlationId}
 * into the MDC for the handling logs, then applies the event through
 * {@link SubmissionEventApplier} — dedupe + state/streak updates in one
 * transaction. No manual ack: the container commits the offset after the
 * listener returns and dedupe makes redelivery safe.
 */
@Component
public class SubmissionEventConsumer {

    public static final String SPAN_NAME = "consume " + EventTopics.SUBMISSION_EVENTS;

    private static final Logger log = LoggerFactory.getLogger(SubmissionEventConsumer.class);

    private static final TextMapGetter<Headers> HEADERS_GETTER = new TextMapGetter<>() {

        @Override
        public Iterable<String> keys(Headers carrier) {
            List<String> keys = new ArrayList<>();
            if (carrier != null) {
                carrier.forEach(header -> keys.add(header.key()));
            }
            return keys;
        }

        @Override
        public String get(Headers carrier, String key) {
            if (carrier == null) {
                return null;
            }
            Header header = carrier.lastHeader(key);
            return (header == null || header.value() == null)
                    ? null
                    : new String(header.value(), StandardCharsets.UTF_8);
        }
    };

    private final SubmissionEventApplier applier;

    private final ObjectMapper objectMapper;

    private final Tracer tracer;

    public SubmissionEventConsumer(SubmissionEventApplier applier, ObjectMapper objectMapper, Tracer tracer) {
        this.applier = applier;
        this.objectMapper = objectMapper;
        this.tracer = tracer;
    }

    @KafkaListener(topics = EventTopics.SUBMISSION_EVENTS, groupId = "${spring.kafka.consumer.group-id}")
    public void onSubmissionCompleted(ConsumerRecord<String, String> record) {
        Context parent = W3CTraceContextPropagator.getInstance().extract(Context.root(), record.headers(),
                HEADERS_GETTER);
        Span span = this.tracer.spanBuilder(SPAN_NAME)
                .setSpanKind(SpanKind.CONSUMER)
                .setParent(parent)
                .setAttribute("messaging.system", "kafka")
                .setAttribute("messaging.destination.name", EventTopics.SUBMISSION_EVENTS)
                .setAttribute("messaging.operation", "process")
                .startSpan();
        try (Scope scope = span.makeCurrent()) {
            if (record.key() != null) {
                span.setAttribute("messaging.message.key", record.key());
            }
            SubmissionCompletedEvent event = parse(record.value());
            if (event == null) {
                return;
            }
            span.setAttribute("messaging.message.id", event.eventId().toString());
            String previousCorrelationId = MDC.get(CorrelationIds.MDC_KEY);
            if (event.correlationId() != null && !event.correlationId().isBlank()) {
                MDC.put(CorrelationIds.MDC_KEY, event.correlationId());
                span.setAttribute(CorrelationIds.SPAN_ATTRIBUTE, event.correlationId());
            }
            try {
                boolean applied = this.applier.apply(event);
                if (applied) {
                    log.info("Processed submission.completed eventId={} submissionId={} problemId={} verdict={}",
                            event.eventId(), event.submissionId(), event.problemId(), event.verdict());
                }
                else {
                    log.info("Skipped duplicate submission.completed eventId={} submissionId={}",
                            event.eventId(), event.submissionId());
                }
            }
            finally {
                restoreCorrelationId(previousCorrelationId);
            }
        }
        catch (RuntimeException ex) {
            span.recordException(ex);
            span.setStatus(StatusCode.ERROR, String.valueOf(ex.getMessage()));
            throw ex;
        }
        finally {
            span.end();
        }
    }

    private SubmissionCompletedEvent parse(String payload) {
        if (payload == null || payload.isBlank()) {
            log.warn("Discarding empty submission-events payload");
            return null;
        }
        SubmissionCompletedEvent event;
        try {
            event = this.objectMapper.readValue(payload, SubmissionCompletedEvent.class);
        }
        catch (Exception ex) {
            log.error("Discarding unparseable submission-events payload: {}", ex.getMessage());
            return null;
        }
        if (event.eventId() == null || event.userId() == null || event.problemId() == null
                || event.verdict() == null || event.occurredAt() == null) {
            log.error("Discarding malformed submission.completed event eventId={}: missing required field",
                    event.eventId());
            return null;
        }
        return event;
    }

    private static void restoreCorrelationId(String previousCorrelationId) {
        if (previousCorrelationId == null) {
            MDC.remove(CorrelationIds.MDC_KEY);
        }
        else {
            MDC.put(CorrelationIds.MDC_KEY, previousCorrelationId);
        }
    }
}
