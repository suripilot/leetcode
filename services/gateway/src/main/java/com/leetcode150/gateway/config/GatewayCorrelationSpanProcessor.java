package com.leetcode150.gateway.config;

import org.slf4j.MDC;

import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;

/**
 * Gateway counterpart of {@code common-web}'s {@code CorrelationSpanProcessor}
 * (brief P2.5, decision D6): copies the ambient {@code correlationId} MDC value onto
 * every started span as the {@code correlation.id} attribute.
 * <p>
 * Best effort on the reactive stack: MDC is thread-local and the gateway pipeline
 * hops threads, so gateway spans may not carry the attribute. The downstream servlet
 * services always do (their filters run on one thread per request), and Spring Cloud
 * Gateway propagates the trace context itself, so the end-to-end trace stays linked
 * regardless.
 */
public class GatewayCorrelationSpanProcessor implements SpanProcessor {

    static final String CORRELATION_MDC_KEY = "correlationId";
    static final String CORRELATION_ATTRIBUTE = "correlation.id";

    @Override
    public void onStart(Context parentContext, ReadWriteSpan span) {
        String correlationId = MDC.get(CORRELATION_MDC_KEY);
        if (correlationId != null && !correlationId.isBlank()) {
            span.setAttribute(CORRELATION_ATTRIBUTE, correlationId);
        }
    }

    @Override
    public boolean isStartRequired() {
        return true;
    }

    @Override
    public void onEnd(ReadableSpan span) {
        // Attributes are applied at start time; end time carries nothing new.
    }

    @Override
    public boolean isEndRequired() {
        return false;
    }
}