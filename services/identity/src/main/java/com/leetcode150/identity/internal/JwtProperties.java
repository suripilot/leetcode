package com.leetcode150.identity.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "leetcode150.jwt")
public record JwtProperties(String issuer, Duration accessTokenTtl, Duration refreshTokenTtl) {
}