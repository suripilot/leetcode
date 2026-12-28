package com.leetcode150.progress.internal;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pure streak day-boundary logic (brief P4b, AC5 / decision D7 / ADR-010 §7):
 * same-day no-op, yesterday +1, gap reset to 1, first-ever solve → 1, and
 * longest = max tracking.
 */
class StreakCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 27);

    @Test
    void sameDaySolveIsANoOpOnTheStreak() {
        // Second solve on the same day: current stays, last_active_date stays.
        StreakUpdate update = StreakCalculator.apply(TODAY, TODAY, 4, 6);
        assertEquals(new StreakUpdate(4, 6, TODAY), update);
    }

    @Test
    void yesterdaySolveExtendsTheStreakByOne() {
        StreakUpdate update = StreakCalculator.apply(TODAY, TODAY.minusDays(1), 4, 6);
        assertEquals(new StreakUpdate(5, 6, TODAY), update);
    }

    @Test
    void aGapResetsTheStreakToOne() {
        // Last active two or more days ago: current resets to 1; a longer
        // historical streak is preserved.
        StreakUpdate update = StreakCalculator.apply(TODAY, TODAY.minusDays(2), 9, 12);
        assertEquals(new StreakUpdate(1, 12, TODAY), update);
    }

    @Test
    void firstEverSolveStartsAStreakOfOne() {
        StreakUpdate update = StreakCalculator.apply(TODAY, null, 0, 0);
        assertEquals(new StreakUpdate(1, 1, TODAY), update);
    }

    @Test
    void longestStreakTracksTheMaxOfCurrent() {
        // Building a new best: longest follows current up.
        StreakUpdate grown = StreakCalculator.apply(TODAY, TODAY.minusDays(1), 5, 5);
        assertEquals(new StreakUpdate(6, 6, TODAY), grown);
        // Resetting below a historical best: longest stays.
        StreakUpdate reset = StreakCalculator.apply(TODAY, TODAY.minusDays(3), 20, 20);
        assertEquals(new StreakUpdate(1, 20, TODAY), reset);
    }
}
