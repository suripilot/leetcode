package com.leetcode150.execution.internal;

import java.util.UUID;

/**
 * Raised when a submission id is unknown or belongs to another user (brief
 * P4, decision D2: foreign/unknown id → 404).
 */
public class SubmissionNotFoundException extends RuntimeException {

    public SubmissionNotFoundException(UUID submissionId) {
        super("Submission not found: " + submissionId);
    }
}
