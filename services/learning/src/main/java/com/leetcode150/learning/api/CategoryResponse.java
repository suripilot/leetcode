package com.leetcode150.learning.api;

import java.util.UUID;

public record CategoryResponse(
        UUID id,
        String name,
        String slug,
        int position,
        long problemCount) {
}