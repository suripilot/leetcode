package com.leetcode150.platform.identity.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "leetcode150.security.lockout")
public record LockoutProperties(int maxFailedAttempts, Duration lockDuration) {
}