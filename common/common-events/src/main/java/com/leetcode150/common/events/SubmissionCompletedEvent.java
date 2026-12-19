package com.leetcode150.common.events;

import java.time.Instant;
import java.util.UUID;

public record SubmissionCompletedEvent(
        UUID eventId,
        String eventType,
        UUID aggregateId,
        Instant occurredAt,
        String correlationId,
        UUID submissionId,
        UUID userId,
        UUID problemId,
        String language,
        String verdict) implements DomainEvent {

    public static SubmissionCompletedEvent of(UUID submissionId, UUID userId, UUID problemId,
            String language, String verdict, String correlationId) {
        return new SubmissionCompletedEvent(
                UUID.randomUUID(),
                "submission.completed",
                submissionId,
                Instant.now(),
                correlationId,
                submissionId,
                userId,
                problemId,
                language,
                verdict);
    }
}