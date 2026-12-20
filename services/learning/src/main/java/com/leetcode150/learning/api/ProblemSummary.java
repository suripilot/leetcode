package com.leetcode150.learning.api;

import java.util.UUID;

public record ProblemSummary(
        UUID id,
        String title,
        String slug,
        String difficulty,
        UUID categoryId,
        int position) {
}