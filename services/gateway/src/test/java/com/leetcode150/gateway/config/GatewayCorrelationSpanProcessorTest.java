package com.leetcode150.gateway.config;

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

class GatewayCorrelationSpanProcessorTest {

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();

    private final SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
            .addSpanProcessor(new GatewayCorrelationSpanProcessor())
            .addSpanProcessor(SimpleSpanProcessor.create(exporter))
            .build();

    private final Tracer tracer = tracerProvider.get("gateway-test");

    @AfterEach
    void tearDown() {
        tracerProvider.close();
        MDC.clear();
    }

    @Test
    void copiesCorrelationIdFromMdcOntoSpan() {
        MDC.put(GatewayCorrelationSpanProcessor.CORRELATION_MDC_KEY, "cid-gateway-test");

        tracer.spanBuilder("gateway-span").startSpan().end();

        tracerProvider.forceFlush().join(10, TimeUnit.SECONDS);
        List<SpanData> spans = exporter.getFinishedSpanItems();
        assertEquals(1, spans.size());
        assertEquals("cid-gateway-test",
                spans.get(0).getAttributes().get(AttributeKey.stringKey(GatewayCorrelationSpanProcessor.CORRELATION_ATTRIBUTE)));
    }

    @Test
    void setsNoAttributeWhenMdcHasNoCorrelationId() {
        MDC.remove(GatewayCorrelationSpanProcessor.CORRELATION_MDC_KEY);

        tracer.spanBuilder("gateway-span").startSpan().end();

        tracerProvider.forceFlush().join(10, TimeUnit.SECONDS);
        List<SpanData> spans = exporter.getFinishedSpanItems();
        assertEquals(1, spans.size());
        assertEquals(null,
                spans.get(0).getAttributes().get(AttributeKey.stringKey(GatewayCorrelationSpanProcessor.CORRELATION_ATTRIBUTE)));
    }
}