package com.leetcode150.execution.internal;

/**
 * Fail-closed exception for the learning judging client (brief P4, decision
 * D4 — the {@code UserRoleClient} template). The worker maps this to a
 * FAILED submission; the API maps an enqueue-time fetch failure to 422.
 */
public class LearningJudgingClientException extends RuntimeException {

    public LearningJudgingClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
