package com.leetcode150.common.events;

import java.time.Instant;
import java.util.UUID;

public record NotificationRequestedEvent(
        UUID eventId,
        String eventType,
        UUID aggregateId,
        Instant occurredAt,
        String correlationId,
        UUID userId,
        String template,
        String subject,
        String body) implements DomainEvent {

    public static NotificationRequestedEvent of(UUID userId, String template, String subject, String body,
            String correlationId) {
        return new NotificationRequestedEvent(
                UUID.randomUUID(),
                "notification.requested",
                userId,
                Instant.now(),
                correlationId,
                userId,
                template,
                subject,
                body);
    }
}