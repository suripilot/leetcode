package com.leetcode150.platform.identity.api;

import java.util.UUID;

public record RegistrationResult(UUID userId, String email) {
}