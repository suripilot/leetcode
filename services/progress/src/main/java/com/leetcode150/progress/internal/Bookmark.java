package com.leetcode150.progress.internal;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * A user's bookmark on a problem (V3 migration, brief P4b decision D7).
 * {@code userId} / {@code problemId} are remote ids — no cross-DB FK.
 */
@Entity
@Table(name = "bookmark", schema = "progress")
@IdClass(Bookmark.Pk.class)
public class Bookmark {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "problem_id")
    private UUID problemId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Bookmark() {
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getProblemId() {
        return problemId;
    }

    public Instant getCreatedAt() {
        return createdAt;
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
