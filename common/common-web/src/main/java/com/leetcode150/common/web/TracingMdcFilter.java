package com.leetcode150.common.web;

import java.io.IOException;

import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Publishes the active OpenTelemetry span's trace and span IDs into the MDC so every
 * log line of a request carries them (brief P2.5, decision D6). The micrometer
 * tracing bridge does not populate MDC on its own in Boot 4, hence this filter.
 * <p>
 * Must run <em>after</em> {@code CorrelationIdFilter} (order {@code HIGHEST_PRECEDENCE})
 * and after Boot's server observation filter (which wraps the remaining chain in
 * {@code observation.openScope()}, making the span current); registered at
 * {@code HIGHEST_PRECEDENCE + 2}.
 */
public class TracingMdcFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_MDC_KEY = "traceId";
    public static final String SPAN_ID_MDC_KEY = "spanId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        SpanContext spanContext = Span.current().getSpanContext();
        boolean published = false;
        if (spanContext.isValid()) {
            MDC.put(TRACE_ID_MDC_KEY, spanContext.getTraceId());
            MDC.put(SPAN_ID_MDC_KEY, spanContext.getSpanId());
            published = true;
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            if (published) {
                MDC.remove(TRACE_ID_MDC_KEY);
                MDC.remove(SPAN_ID_MDC_KEY);
            }
        }
    }
}