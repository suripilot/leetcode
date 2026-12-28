package com.leetcode150.progress.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Per-user streak row (V1 baseline, brief P4b decision D7). One row per user,
 * keyed by {@code userId} (identity's user id — remote id, no cross-DB FK).
 * Written only by the consumer via {@link SubmissionEventApplier}; the API
 * reads it for the summary.
 */
@Entity
@Table(name = "streak", schema = "progress")
public class Streak {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "current_streak", nullable = false)
    private int currentStreak;

    @Column(name = "longest_streak", nullable = false)
    private int longestStreak;

    @Column(name = "last_active_date")
    private LocalDate lastActiveDate;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Streak() {
    }

    public UUID getUserId() {
        return userId;
    }

    public int getCurrentStreak() {
        return currentStreak;
    }

    public int getLongestStreak() {
        return longestStreak;
    }

    public LocalDate getLastActiveDate() {
        return lastActiveDate;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
