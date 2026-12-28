package com.leetcode150.progress.internal;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * Per-user, per-problem state (V1 baseline, brief P4b decision D7).
 * {@code problemId} is a REMOTE id — learning owns problems, there is no
 * cross-DB FK. The consumer writes this row with an atomic upsert
 * ({@link SubmissionEventApplier}); the API only reads it.
 */
@Entity
@Table(name = "user_problem_state", schema = "progress")
@IdClass(UserProblemState.Pk.class)
public class UserProblemState {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "problem_id")
    private UUID problemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private ProgressStatus status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "accepted_count", nullable = false)
    private int acceptedCount;

    @Column(name = "last_submitted_at")
    private Instant lastSubmittedAt;

    @Column(name = "solved_at")
    private Instant solvedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserProblemState() {
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getProblemId() {
        return problemId;
    }

    public ProgressStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public int getAcceptedCount() {
        return acceptedCount;
    }

    public Instant getLastSubmittedAt() {
        return lastSubmittedAt;
    }

    public Instant getSolvedAt() {
        return solvedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public static class Pk implements Serializable {

        private UUID userId;
        private UUID problemId;

        public Pk() {
        }

        public Pk(UUID userId, UUID problemId) {
            this.userId = userId;
            this.problemId = problemId;
        }

        public UUID getUserId() {
            return userId;
        }

        public void setUserId(UUID userId) {
            this.userId = userId;
        }

        public UUID getProblemId() {
            return problemId;
        }

        public void setProblemId(UUID problemId) {
            this.problemId = problemId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Pk other)) {
                return false;
            }
            return Objects.equals(userId, other.userId) && Objects.equals(problemId, other.problemId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, problemId);
        }
    }
}
