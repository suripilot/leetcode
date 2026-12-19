package com.leetcode150.platform.identity.api;

import java.util.Set;
import java.util.UUID;

public record AuthResponse(
        UUID userId,
        String email,
        String displayName,
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresInSeconds,
        Set<String> roles) {
}