package com.leetcode150.common.events;

import org.springframework.orm.jpa.SharedEntityManagerCreator;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes domain events into the transactional outbox table inside the caller's
 * transaction, so the event row commits atomically with the aggregate state that
 * produced it (brief P2.5, decision D3).
 * <p>
 * The insert runs as a native statement through a shared, transactional
 * {@link EntityManager}: the payload is cast with {@code ?::jsonb} (no Hibernate type
 * mapping involved) and {@code created_at} is left to the table default. Services
 * must make the {@code outbox_event} table resolvable by setting
 * {@code leetcode150.events.outbox.schema} to their schema (same value the relay
 * polls).
 */
public class OutboxEventWriter {

    private static final String INSERT_SQL_TEMPLATE = """
            INSERT INTO %s.outbox_event (id, aggregate_type, aggregate_id, event_type, payload_json, status)
            VALUES (?, ?, ?, ?, ?::jsonb, ?)
            """;

    private final EntityManager entityManager;

    private final ObjectMapper objectMapper;

    private final String insertSql;

    public OutboxEventWriter(EntityManagerFactory entityManagerFactory, ObjectMapper objectMapper,
            OutboxRelayProperties properties) {
        this.entityManager = SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory);
        this.objectMapper = objectMapper;
        this.insertSql = INSERT_SQL_TEMPLATE.formatted(properties.getSchema());
    }

    /**
     * Persists the event's outbox row as {@code PENDING}. Must run inside an active
     * transaction (the shared EntityManager joins the ongoing one).
     */
    public void write(DomainEvent event) {
        String payloadJson = objectMapper.writeValueAsString(event);
        this.entityManager.createNativeQuery(this.insertSql)
                .setParameter(1, event.eventId())
                .setParameter(2, aggregateTypeOf(event.eventType()))
                .setParameter(3, event.aggregateId())
                .setParameter(4, event.eventType())
                .setParameter(5, payloadJson)
                .setParameter(6, OutboxStatus.PENDING.name())
                .executeUpdate();
    }

    /**
     * Derives the aggregate type from the event type's first segment:
     * {@code user.registered} becomes {@code User}.
     */
    static String aggregateTypeOf(String eventType) {
        int dot = eventType.indexOf('.');
        String prefix = (dot >= 0) ? eventType.substring(0, dot) : eventType;
        if (prefix.isEmpty()) {
            throw new IllegalArgumentException("Event type must have a non-empty aggregate prefix: " + eventType);
        }
        return Character.toUpperCase(prefix.charAt(0)) + prefix.substring(1);
    }
}