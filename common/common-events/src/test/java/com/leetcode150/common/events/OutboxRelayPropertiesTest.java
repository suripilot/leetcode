package com.leetcode150.common.events;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OutboxRelayPropertiesTest {

    private final OutboxRelayProperties properties = new OutboxRelayProperties();

    @Test
    void defaultsAreDevSafe() {
        assertFalse(properties.isEnabled());
        assertNull(properties.getTopic());
        assertEquals("public", properties.getSchema());
        assertEquals(100, properties.getBatchSize());
        assertEquals(Duration.ofSeconds(2), properties.getPollInterval());
        assertEquals(Duration.ofSeconds(10), properties.getPublishTimeout());
    }

    @Test
    void schemaMustBeAPlainSqlIdentifier() {
        assertDoesNotThrow(() -> properties.setSchema("identity"));
        assertDoesNotThrow(() -> properties.setSchema("events_test"));
        assertThrows(IllegalArgumentException.class, () -> properties.setSchema("drop table"));
        assertThrows(IllegalArgumentException.class, () -> properties.setSchema("identity;--"));
        assertThrows(IllegalArgumentException.class, () -> properties.setSchema(null));
        assertThrows(IllegalArgumentException.class, () -> properties.setSchema(""));
    }

    @Test
    void batchSizeIsBounded() {
        assertThrows(IllegalArgumentException.class, () -> properties.setBatchSize(0));
        assertThrows(IllegalArgumentException.class, () -> properties.setBatchSize(1001));
        properties.setBatchSize(50);
        assertEquals(50, properties.getBatchSize());
    }

    @Test
    void intervalsMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> properties.setPollInterval(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> properties.setPollInterval(Duration.ofMillis(-1)));
        assertThrows(IllegalArgumentException.class, () -> properties.setPublishTimeout(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> properties.setPublishTimeout(null));
    }

    @Test
    void topicRejectsBlankButAcceptsNames() {
        assertThrows(IllegalArgumentException.class, () -> properties.setTopic("   "));
        properties.setTopic(EventTopics.USER_EVENTS);
        assertEquals("user-events", properties.getTopic());
    }
}