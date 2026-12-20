package com.leetcode150.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the gateway's correlation-aware {@link org.opentelemetry.sdk.trace.SpanProcessor}
 * with Boot's OpenTelemetry tracing auto-configuration (brief P2.5, decision D6).
 */
@Configuration(proxyBeanMethods = false)
public class GatewayObservabilityConfiguration {

    @Bean
    public GatewayCorrelationSpanProcessor gatewayCorrelationSpanProcessor() {
        return new GatewayCorrelationSpanProcessor();
    }
}