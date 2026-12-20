package com.leetcode150.execution.internal.worker;

/**
 * Raw outcome of one sandbox run (brief P4, decision D5): which pipeline phase
 * produced it, the exec exit code, captured stdout/stderr, and whether the
 * worker had to kill the container on the wall-clock deadline. The verdict
 * mapping lives in {@link VerdictMapper} (pure, unit-tested); infrastructure
 * failures (file-transfer errors, daemon errors) end the submission FAILED —
 * they are never verdicts (ADR-010 §6).
 */
public record SandboxRunResult(Phase phase, int exitCode, String stdout, String stderr, boolean wallClockExceeded) {

    /**
     * Pipeline phase that produced the result: compile or test. File transfer
     * produces no result (bounded execs whose failures throw
     * {@link SandboxInfrastructureException}). Distinguishing phases
     * lets the worker map a non-zero exit to COMPILE_ERROR vs RUNTIME_ERROR.
     */
    public enum Phase {
        COMPILE,
        TEST
    }

    public static SandboxRunResult completed(Phase phase, int exitCode, String stdout, String stderr) {
        return new SandboxRunResult(phase, exitCode, stdout, stderr, false);
    }

    public static SandboxRunResult killed(Phase phase, String stdout, String stderr) {
        return new SandboxRunResult(phase, -1, stdout, stderr, true);
    }
}
