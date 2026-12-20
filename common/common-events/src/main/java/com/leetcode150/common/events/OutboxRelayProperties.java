package com.leetcode150.common.events;

import java.time.Duration;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration of the transactional-outbox relay (brief P2.5, decision D3). Bound
 * unconditionally so the writer and the relay share one validated schema; only the
 * relay bean is gated on {@code enabled}.
 */
@ConfigurationProperties(prefix = "leetcode150.events.outbox")
public class OutboxRelayProperties {

    /** SQL identifiers only — the schema is interpolated into relay SQL. */
    private static final Pattern SCHEMA_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private boolean enabled = false;

    private String topic;

    private String schema = "public";

    private int batchSize = 100;

    private Duration pollInterval = Duration.ofSeconds(2);

    private Duration publishTimeout = Duration.ofSeconds(10);

    public boolean isEnabled() {
        return this.enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getTopic() {
        return this.topic;
    }

    public void setTopic(String topic) {
        if (topic != null && topic.isBlank()) {
            throw new IllegalArgumentException("leetcode150.events.outbox.topic must not be blank");
        }
        this.topic = topic;
    }

    public String getSchema() {
        return this.schema;
    }

    public void setSchema(String schema) {
        if (schema == null || !SCHEMA_PATTERN.matcher(schema).matches()) {
            throw new IllegalArgumentException(
                    "leetcode150.events.outbox.schema must be a plain SQL identifier, got '" + schema + "'");
        }
        this.schema = schema;
    }

    public int getBatchSize() {
        return this.batchSize;
    }

    public void setBatchSize(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("leetcode150.events.outbox.batch-size must be within 1..1000");
        }
        this.batchSize = batchSize;
    }

    public Duration getPollInterval() {
        return this.pollInterval;
    }

    public void setPollInterval(Duration pollInterval) {
        if (pollInterval == null || pollInterval.isZero() || pollInterval.isNegative()) {
            throw new IllegalArgumentException("leetcode150.events.outbox.poll-interval must be positive");
        }
        this.pollInterval = pollInterval;
    }

    public Duration getPublishTimeout() {
        return this.publishTimeout;
    }

    public void setPublishTimeout(Duration publishTimeout) {
        if (publishTimeout == null || publishTimeout.isZero() || publishTimeout.isNegative()) {
            throw new IllegalArgumentException("leetcode150.events.outbox.publish-timeout must be positive");
        }
        this.publishTimeout = publishTimeout;
    }
}