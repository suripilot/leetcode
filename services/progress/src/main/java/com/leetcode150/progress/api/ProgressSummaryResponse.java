package com.leetcode150.progress.api;

import java.time.LocalDate;

/**
 * {@code GET /api/v1/progress/summary} (brief P4b, decision D7): the caller's
 * own aggregates plus the streak row. A user with no activity gets zeros and
 * a null {@code lastActiveDate}.
 */
public record ProgressSummaryResponse(
        long solvedCount,
        long attemptedCount,
        int currentStreak,
        int longestStreak,
        LocalDate lastActiveDate) {
}
