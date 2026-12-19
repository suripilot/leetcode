package com.leetcode150.common.events;

import java.time.Instant;
import java.util.UUID;

public record UserRegisteredEvent(
        UUID eventId,
        String eventType,
        UUID aggregateId,
        Instant occurredAt,
        String correlationId,
        UUID userId,
        String email,
        String displayName) implements DomainEvent {

    public static UserRegisteredEvent of(UUID userId, String email, String displayName, String correlationId) {
        return new UserRegisteredEvent(
                UUID.randomUUID(),
                "user.registered",
                userId,
                Instant.now(),
                correlationId,
                userId,
                email,
                displayName);
    }
}