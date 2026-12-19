package com.leetcode150.common.events;

import java.time.Instant;
import java.util.UUID;

public record ContentPublishedEvent(
        UUID eventId,
        String eventType,
        UUID aggregateId,
        Instant occurredAt,
        String correlationId,
        UUID problemId,
        int version) implements DomainEvent {

    public static ContentPublishedEvent of(UUID problemId, int version, String correlationId) {
        return new ContentPublishedEvent(
                UUID.randomUUID(),
                "content.published",
                problemId,
                Instant.now(),
                correlationId,
                problemId,
                version);
    }
}