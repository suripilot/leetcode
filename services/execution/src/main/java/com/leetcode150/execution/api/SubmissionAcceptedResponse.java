package com.leetcode150.execution.api;

import java.util.UUID;

/**
 * 202 body of POST /api/v1/submissions and POST /api/v1/executions (brief P4,
 * decision D2). One table, one id concept: the field is {@code submissionId}
 * for both endpoints (documented in the RUNBOOK).
 */
public record SubmissionAcceptedResponse(UUID submissionId, String status) {
}
