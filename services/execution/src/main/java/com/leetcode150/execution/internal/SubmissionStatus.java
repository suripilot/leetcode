package com.leetcode150.execution.internal;

/**
 * Submission lifecycle status (brief P4, decision D1). Infrastructure
 * failures end in FAILED (no outbox event); judging outcomes always end in
 * COMPLETED with a verdict (ADR-010 §6).
 */
public enum SubmissionStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED
}
