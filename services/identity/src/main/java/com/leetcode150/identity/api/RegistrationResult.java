package com.leetcode150.identity.api;

import java.util.UUID;

public record RegistrationResult(UUID userId, String email) {
}