package com.leetcode150.visualization.internal;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * Per-problem visualization content (brief P3, D5). {@code problemId} is a
 * plain remote reference to the learning service — no cross-database FK
 * (standing rule; brief P3, D6).
 */
@Entity
@Table(name = "visualization", schema = "visualization")
@IdClass(VisualizationEntity.Pk.class)
public class VisualizationEntity {

    @Id
    @Column(name = "problem_id")
    private UUID problemId;

    @Id
    @Column(name = "version")
    private int version;

    @Column(name = "primitive_id", nullable = false)
    private UUID primitiveId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ContentStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "steps", nullable = false)
    private List<Map<String, Object>> steps;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected VisualizationEntity() {
    }

    public VisualizationEntity(UUID problemId, int version, UUID primitiveId,
                               ContentStatus status, List<Map<String, Object>> steps) {
        this.problemId = problemId;
        this.version = version;
        this.primitiveId = primitiveId;
        this.status = status;
        this.steps = steps;
    }

    public UUID getProblemId() {
        return problemId;
    }

    public int getVersion() {
        return version;
    }

    public UUID getPrimitiveId() {
        return primitiveId;
    }

    public ContentStatus getStatus() {
        return status;
    }

    public List<Map<String, Object>> getSteps() {
        return steps;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public static class Pk implements Serializable {

        private UUID problemId;
        private int version;

        public Pk() {
        }

        public Pk(UUID problemId, int version) {
            this.problemId = problemId;
            this.version = version;
        }

        public UUID getProblemId() {
            return problemId;
        }

        public void setProblemId(UUID problemId) {
            this.problemId = problemId;
        }

        public int getVersion() {
            return version;
        }

        public void setVersion(int version) {
            this.version = version;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Pk other)) {
                return false;
            }
            return version == other.version && Objects.equals(problemId, other.problemId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(problemId, version);
        }
    }
}