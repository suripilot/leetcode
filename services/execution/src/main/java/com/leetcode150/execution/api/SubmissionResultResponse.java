package com.leetcode150.execution.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * GET /api/v1/submissions/{id} (and /executions/{id}) response (brief P4,
 * decision D2). While QUEUED/RUNNING the result fields (verdict,
 * visibleTests, message, executionTimeMs, completedAt) are null.
 * {@code executionTimeMs} is derived from started_at/completed_at at read
 * time (the D1 DDL has no dedicated column — see the P4 reply).
 */
public record SubmissionResultResponse(
        UUID submissionId,
        UUID problemId,
        String language,
        String mode,
        String status,
        String verdict,
        List<VisibleTestResult> visibleTests,
        String message,
        Long executionTimeMs,
        Instant createdAt,
        Instant completedAt) {
}
