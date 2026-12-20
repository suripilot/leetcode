package com.leetcode150.execution.internal.worker;

/**
 * The five judging verdicts (ADR-010 §6, brief P4 decision D6). Infrastructure
 * failures are NOT verdicts — they end the submission in {@code FAILED} status
 * with a message and no outbox event.
 */
public enum Verdict {
    ACCEPTED,
    WRONG_ANSWER,
    COMPILE_ERROR,
    TIME_LIMIT_EXCEEDED,
    RUNTIME_ERROR
}
