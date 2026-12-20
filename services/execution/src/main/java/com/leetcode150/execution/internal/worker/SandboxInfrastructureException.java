package com.leetcode150.execution.internal.worker;

/**
 * An infrastructure failure inside the sandbox pipeline (file transfer
 * failure, daemon error) — deliberately NOT a verdict (ADR-010 §6): the
 * worker ends the submission {@code FAILED} with the message and writes no
 * outbox row.
 */
public class SandboxInfrastructureException extends RuntimeException {

    public SandboxInfrastructureException(String message) {
        super(message);
    }

    public SandboxInfrastructureException(String message, Throwable cause) {
        super(message, cause);
    }
}
