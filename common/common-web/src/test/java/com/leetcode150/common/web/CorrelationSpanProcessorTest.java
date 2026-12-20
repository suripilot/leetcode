package com.leetcode150.common.web;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CorrelationSpanProcessorTest {

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();

    private final SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
            .addSpanProcessor(new CorrelationSpanProcessor())
            .addSpanProcessor(SimpleSpanProcessor.create(exporter))
            .build();

    private final Tracer tracer = tracerProvider.get("common-web-test");

    @AfterEach
    void tearDown() {
        tracerProvider.close();
        MDC.clear();
    }

    @Test
    void copiesCorrelationIdFromMdcOntoSpan() {
        MDC.put(CorrelationIds.MDC_KEY, "cid-span-processor-test");

        tracer.spanBuilder("test-span").startSpan().end();

        SpanData span = singleFinishedSpan();
        assertEquals("cid-span-processor-test",
                span.getAttributes().get(AttributeKey.stringKey(CorrelationIds.SPAN_ATTRIBUTE)));
    }

    @Test
    void setsNoAttributeWhenMdcHasNoCorrelationId() {
        MDC.remove(CorrelationIds.MDC_KEY);

        tracer.spanBuilder("test-span").startSpan().end();

        SpanData span = singleFinishedSpan();
        assertEquals(null, span.getAttributes().get(AttributeKey.stringKey(CorrelationIds.SPAN_ATTRIBUTE)));
    }

    @Test
    void setsNoAttributeForBlankCorrelationId() {
        MDC.put(CorrelationIds.MDC_KEY, "   ");

        tracer.spanBuilder("test-span").startSpan().end();

        SpanData span = singleFinishedSpan();
        assertEquals(null, span.getAttributes().get(AttributeKey.stringKey(CorrelationIds.SPAN_ATTRIBUTE)));
    }

    private SpanData singleFinishedSpan() {
        tracerProvider.forceFlush().join(10, TimeUnit.SECONDS);
        List<SpanData> spans = exporter.getFinishedSpanItems();
        assertEquals(1, spans.size());
        return spans.get(0);
    }
}