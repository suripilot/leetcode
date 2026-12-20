package com.leetcode150.common.events;

import javax.sql.DataSource;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.util.Assert;

import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Tracer;
import tools.jackson.databind.ObjectMapper;

/**
 * Registers the outbox relay only when {@code leetcode150.events.outbox.enabled} is
 * true, so services carrying {@code common-events} without opting in keep their
 * context untouched.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "leetcode150.events.outbox", name = "enabled", havingValue = "true")
public class OutboxRelayConfiguration {

    @Bean
    public OutboxRelay outboxRelay(DataSource dataSource, KafkaTemplate<String, String> kafkaTemplate, Tracer tracer,
            ObjectMapper objectMapper, OutboxRelayProperties properties, MeterRegistry meterRegistry) {
        Assert.hasText(properties.getTopic(),
                "leetcode150.events.outbox.topic must be set when the relay is enabled");
        return new OutboxRelay(dataSource, kafkaTemplate, tracer, objectMapper, properties, meterRegistry);
    }
}