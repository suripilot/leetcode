package com.leetcode150.common.web;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TracingMdcFilterTest {

    // The SDK hands out a no-op tracer when the provider has no span processors,
    // so one must be registered even though this test never inspects exports.
    private final SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(InMemorySpanExporter.create()))
            .build();

    private final Tracer tracer = tracerProvider.get("common-web-test");

    private final TracingMdcFilter filter = new TracingMdcFilter();

    @AfterEach
    void tearDown() {
        tracerProvider.close();
        MDC.clear();
    }

    @Test
    void publishesTraceAndSpanIdsForTheDurationOfTheRequest() throws Exception {
        AtomicReference<String> traceIdDuringRequest = new AtomicReference<>();
        AtomicReference<String> spanIdDuringRequest = new AtomicReference<>();
        MockFilterChain chain = capturingChain(traceIdDuringRequest, spanIdDuringRequest);

        Span span = tracer.spanBuilder("request-span").startSpan();
        try (Scope scope = span.makeCurrent()) {
            filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);
        }
        finally {
            span.end();
        }

        assertEquals(span.getSpanContext().getTraceId(), traceIdDuringRequest.get());
        assertEquals(span.getSpanContext().getSpanId(), spanIdDuringRequest.get());
        assertNull(MDC.get(TracingMdcFilter.TRACE_ID_MDC_KEY));
        assertNull(MDC.get(TracingMdcFilter.SPAN_ID_MDC_KEY));
    }

    @Test
    void leavesMdcUntouchedWithoutAnActiveSpan() throws Exception {
        AtomicReference<String> traceIdDuringRequest = new AtomicReference<>();
        AtomicReference<String> spanIdDuringRequest = new AtomicReference<>();
        MockFilterChain chain = capturingChain(traceIdDuringRequest, spanIdDuringRequest);

        MDC.put(CorrelationIds.MDC_KEY, "cid-only");
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertNull(traceIdDuringRequest.get());
        assertNull(spanIdDuringRequest.get());
        assertEquals("cid-only", MDC.get(CorrelationIds.MDC_KEY),
                "the filter must not disturb other MDC entries");
    }

    private MockFilterChain capturingChain(AtomicReference<String> traceId, AtomicReference<String> spanId) {
        return new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
                traceId.set(MDC.get(TracingMdcFilter.TRACE_ID_MDC_KEY));
                spanId.set(MDC.get(TracingMdcFilter.SPAN_ID_MDC_KEY));
            }
        };
    }
}