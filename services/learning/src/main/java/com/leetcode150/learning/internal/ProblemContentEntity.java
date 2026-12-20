package com.leetcode150.learning.internal;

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

@Entity
@Table(name = "problem_content", schema = "learning")
@IdClass(ProblemContentEntity.Pk.class)
public class ProblemContentEntity {

    @Id
    @Column(name = "problem_id")
    private UUID problemId;

    @Id
    @Column(name = "version")
    private int version;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ContentStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "explanation", nullable = false)
    private Map<String, Object> explanation;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "approaches", nullable = false)
    private List<Map<String, Object>> approaches;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "execution_trace")
    private Map<String, Object> executionTrace;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "complexity_comparison")
    private Map<String, Object> complexityComparison;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "test_cases", nullable = false)
    private List<Map<String, Object>> testCases;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "knowledge_checks", nullable = false)
    private List<Map<String, Object>> knowledgeChecks;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "visualization")
    private Map<String, Object> visualization;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ProblemContentEntity() {
    }

    public ProblemContentEntity(UUID problemId, int version, ContentStatus status,
                                Map<String, Object> explanation,
                                List<Map<String, Object>> approaches,
                                Map<String, Object> executionTrace,
                                Map<String, Object> complexityComparison,
                                List<Map<String, Object>> testCases,
                                List<Map<String, Object>> knowledgeChecks,
                                Map<String, Object> visualization) {
        this.problemId = problemId;
        this.version = version;
        this.status = status;
        this.explanation = explanation;
        this.approaches = approaches;
        this.executionTrace = executionTrace;
        this.complexityComparison = complexityComparison;
        this.testCases = testCases;
        this.knowledgeChecks = knowledgeChecks;
        this.visualization = visualization;
    }

    public UUID getProblemId() {
        return problemId;
    }

    public int getVersion() {
        return version;
    }

    public ContentStatus getStatus() {
        return status;
    }

    public Map<String, Object> getExplanation() {
        return explanation;
    }

    public List<Map<String, Object>> getApproaches() {
        return approaches;
    }

    public Map<String, Object> getExecutionTrace() {
        return executionTrace;
    }

    public Map<String, Object> getComplexityComparison() {
        return complexityComparison;
    }

    public List<Map<String, Object>> getTestCases() {
        return testCases;
    }

    public List<Map<String, Object>> getKnowledgeChecks() {
        return knowledgeChecks;
    }

    public Map<String, Object> getVisualization() {
        return visualization;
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