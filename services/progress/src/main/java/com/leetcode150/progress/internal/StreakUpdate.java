package com.leetcode150.progress.internal;

import java.time.LocalDate;

/**
 * Outcome of applying one ACCEPTED submission to a streak (decision D7).
 */
public record StreakUpdate(int currentStreak, int longestStreak, LocalDate lastActiveDate) {
}
