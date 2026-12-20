package com.leetcode150.common.web;

import org.slf4j.MDC;

import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;

/**
 * Copies the ambient {@code correlationId} MDC value onto every started span as the
 * {@code correlation.id} attribute (brief P2.5, decision D6), so a trace can be looked
 * up by the correlation ID carried on the inbound request. Registered as a plain
 * {@link SpanProcessor} bean; Boot's OpenTelemetry tracing auto-configuration collects
 * it into the {@code SdkTracerProvider}.
 */
public class CorrelationSpanProcessor implements SpanProcessor {

    @Override
    public void onStart(Context parentContext, ReadWriteSpan span) {
        String correlationId = MDC.get(CorrelationIds.MDC_KEY);
        if (correlationId != null && !correlationId.isBlank()) {
            span.setAttribute(CorrelationIds.SPAN_ATTRIBUTE, correlationId);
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