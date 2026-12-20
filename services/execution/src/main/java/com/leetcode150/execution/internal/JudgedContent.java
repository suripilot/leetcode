package com.leetcode150.execution.internal;

import java.util.List;
import java.util.UUID;

/**
 * Payload of GET /internal/v1/problems/{problemId}/judging (brief P4,
 * decision D4): ALL test cases, hidden ones flagged. {@code entryMethod} is
 * the camelCase form of the problem slug ({@code two-sum} → {@code twoSum}).
 */
public record JudgedContent(
        UUID problemId,
        String slug,
        String entryMethod,
        List<JudgedTestCase> testCases) {
}
