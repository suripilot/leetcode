package com.leetcode150.common.events;

import java.time.Instant;
import java.util.UUID;

public record ProgressUpdatedEvent(
        UUID eventId,
        String eventType,
        UUID aggregateId,
        Instant occurredAt,
        String correlationId,
        UUID userId,
        UUID problemId,
        String status) implements DomainEvent {

    public static ProgressUpdatedEvent of(UUID userId, UUID problemId, String status, String correlationId) {
        return new ProgressUpdatedEvent(
                UUID.randomUUID(),
                "progress.updated",
                userId,
                Instant.now(),
                correlationId,
                userId,
                problemId,
                status);
    }
}