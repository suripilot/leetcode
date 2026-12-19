package com.leetcode150.platform.identity.api;

import java.util.UUID;

public record UserRegistered(UUID userId, String email, String displayName) {
}