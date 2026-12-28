package com.leetcode150.progress.api;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code GET /api/v1/progress/{problemId}} (brief P4b, decision D7).
 * {@code status} is null when the caller has never submitted for the problem
 * (no state row yet); counters are then 0 and the timestamps null.
 */
public record ProblemProgressResponse(
        UUID problemId,
        String status,
        int attempts,
        int acceptedCount,
        Instant solvedAt,
        Instant lastSubmittedAt,
        boolean bookmarked) {
}
