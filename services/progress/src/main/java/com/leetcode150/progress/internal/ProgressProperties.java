package com.leetcode150.progress.internal;

import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binding of {@code leetcode150.progress.*} (brief P4b, decision D7). The
 * streak day boundary is evaluated in {@code streak-timezone} (config repo:
 * {@code UTC}).
 */
@ConfigurationProperties(prefix = "leetcode150.progress")
public class ProgressProperties {

    private ZoneId streakTimezone = ZoneId.of("UTC");

    public ZoneId getStreakTimezone() {
        return streakTimezone;
    }

    public void setStreakTimezone(ZoneId streakTimezone) {
        this.streakTimezone = streakTimezone;
    }
}
