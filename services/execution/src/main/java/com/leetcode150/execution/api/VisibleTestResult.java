package com.leetcode150.execution.api;

/**
 * One visible test case result (brief P4, decisions D2/D6). Hidden cases
 * never appear here — {@code visible_results} stores exactly what the API
 * may return, and the API response carries visible cases only.
 */
public record VisibleTestResult(
        String id,
        boolean passed,
        Object actualOutput,
        Object expectedOutput) {
}
