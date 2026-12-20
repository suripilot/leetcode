package com.leetcode150.common.events;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.persistence.EntityManagerFactory;
import tools.jackson.databind.ObjectMapper;

/**
 * Registers the outbox writer unconditionally (it is a plain transactional insert and
 * harmless wherever {@code common-events} is on the classpath) and binds
 * {@link OutboxRelayProperties} so the schema is validated on every start. The relay
 * itself is gated in {@link OutboxRelayConfiguration}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OutboxRelayProperties.class)
public class OutboxEventsConfiguration {

    @Bean
    public OutboxEventWriter outboxEventWriter(EntityManagerFactory entityManagerFactory, ObjectMapper objectMapper,
            OutboxRelayProperties properties) {
        return new OutboxEventWriter(entityManagerFactory, objectMapper, properties);
    }
}