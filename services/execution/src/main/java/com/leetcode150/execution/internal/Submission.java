package com.leetcode150.execution.internal;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One submission/execution row (brief P4, decision D1). {@code problemId} is
 * a REMOTE id — learning owns problems, there is no cross-DB FK.
 * {@code visibleResults} stores exactly what the API may return: visible
 * cases only (decision D6 containment).
 */
@Entity
@Table(name = "submission", schema = "execution")
public class Submission {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "problem_id", nullable = false)
    private UUID problemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 8)
    private SubmissionMode mode;

    @Column(name = "language", nullable = false, length = 16)
    private String language;

    @Column(name = "code", nullable = false)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private SubmissionStatus status;

    @Column(name = "verdict", length = 32)
    private String verdict;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "visible_results")
    private List<Map<String, Object>> visibleResults;

    @Column(name = "message")
    private String message;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Submission() {
    }

    public Submission(UUID id, UUID userId, UUID problemId, SubmissionMode mode,
                      String language, String code, String correlationId) {
        this.id = id;
        this.userId = userId;
        this.problemId = problemId;
        this.mode = mode;
        this.language = language;
        this.code = code;
        this.correlationId = correlationId;
        this.status = SubmissionStatus.QUEUED;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getProblemId() {
        return problemId;
    }

    public SubmissionMode getMode() {
        return mode;
    }

    public String getLanguage() {
        return language;
    }

    public String getCode() {
        return code;
    }

    public SubmissionStatus getStatus() {
        return status;
    }

    public void setStatus(SubmissionStatus status) {
        this.status = status;
    }

    public String getVerdict() {
        return verdict;
    }

    public void setVerdict(String verdict) {
        this.verdict = verdict;
    }

    public List<Map<String, Object>> getVisibleResults() {
        return visibleResults;
    }

    public void setVisibleResults(List<Map<String, Object>> visibleResults) {
        this.visibleResults = visibleResults;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
