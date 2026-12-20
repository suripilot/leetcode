package com.leetcode150.learning.internal.web;

import java.util.List;
import java.util.UUID;

/**
 * Response body of the learning internal judging endpoint (brief P4, decision
 * D4): {@code GET /internal/v1/problems/{problemId}/judging}. Carries the
 * problem identity, the entry-method name (camelCase of the slug), and every
 * test case (hidden ones flagged). The execution worker consumes this to build
 * the sandbox run; the public catalog APIs are untouched and still strip
 * hidden cases.
 */
public record JudgingContentResponse(
        UUID problemId,
        String slug,
        String entryMethod,
        List<JudgingTestCaseResponse> testCases) {
}
