package com.leetcode150.common.events;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OutboxEventWriterTest {

    @Test
    void aggregateTypeIsDerivedFromTheEventTypePrefix() {
        assertEquals("User", OutboxEventWriter.aggregateTypeOf("user.registered"));
        assertEquals("Submission", OutboxEventWriter.aggregateTypeOf("submission.created"));
        assertEquals("Topic", OutboxEventWriter.aggregateTypeOf("topic"));
    }

    @Test
    void aggregateTypeRejectsMalformedEventTypes() {
        assertThrows(IllegalArgumentException.class, () -> OutboxEventWriter.aggregateTypeOf(".leading-dot"));
    }
}