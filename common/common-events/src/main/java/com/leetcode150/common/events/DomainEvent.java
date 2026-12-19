package com.leetcode150.common.events;

import java.time.Instant;
import java.util.UUID;

public interface DomainEvent {

    UUID eventId();

    String eventType();

    UUID aggregateId();

    Instant occurredAt();

    String correlationId();
}