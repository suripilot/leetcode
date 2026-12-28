package com.leetcode150.progress.internal;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Pure streak day-boundary logic (brief P4b, decision D7):
 * <ul>
 * <li>{@code today == lastActiveDate} → no-op (same-day solves count once),</li>
 * <li>{@code lastActiveDate == today - 1} → current + 1 (yesterday),</li>
 * <li>anything else (gap, or no prior activity) → reset to 1,</li>
 * <li>{@code longestStreak = max(longestStreak, currentStreak)}.</li>
 * </ul>
 * The day itself is computed in {@code leetcode150.progress.streak-timezone}
 * by the caller.
 */
public final class StreakCalculator {

    private StreakCalculator() {
    }

    public static StreakUpdate apply(LocalDate today, LocalDate lastActiveDate, int currentStreak,
            int longestStreak) {
        Objects.requireNonNull(today, "today must not be null");
        if (today.equals(lastActiveDate)) {
            return new StreakUpdate(currentStreak, Math.max(longestStreak, currentStreak), lastActiveDate);
        }
        int current = (lastActiveDate != null && lastActiveDate.equals(today.minusDays(1)))
                ? currentStreak + 1
                : 1;
        return new StreakUpdate(current, Math.max(longestStreak, current), today);
    }
}
