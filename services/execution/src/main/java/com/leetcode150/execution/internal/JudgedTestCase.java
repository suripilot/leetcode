package com.leetcode150.execution.internal;

/**
 * One test case from the learning internal judging endpoint (brief P4,
 * decision D4). Hidden cases carry the flag; the worker sends them to the
 * sandbox only in SUBMIT mode and only after all visible cases pass.
 */
public record JudgedTestCase(
        String id,
        Object input,
        Object expectedOutput,
        Boolean hidden) {
}
