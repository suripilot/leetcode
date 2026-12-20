package com.leetcode150.execution.internal;

/**
 * Raised when the problem cannot be judged because learning reports no
 * PUBLISHED content or the judging fetch fails (brief P4, decision D2:
 * 422, fail-closed, message must not leak internals).
 */
public class ProblemNotJudgableException extends RuntimeException {

    public ProblemNotJudgableException(Throwable cause) {
        super("Problem content is not available for judging", cause);
    }
}
