package com.leetcode150.learning.internal.web;

/**
 * One test case on the learning internal judging endpoint (brief P4, decision
 * D4): {@code GET /internal/v1/problems/{problemId}/judging} returns ALL cases
 * with the {@code hidden} flag intact — unlike the public catalog APIs, which
 * strip hidden cases via {@code HiddenTestCaseStripper}. This endpoint is the
 * execution service's judging-content source and is guarded by
 * {@code X-Service-Token} (see {@code ServiceTokenFilter}); it is never routed
 * through the gateway.
 */
public record JudgingTestCaseResponse(
        String id,
        Object input,
        Object expectedOutput,
        Boolean hidden) {
}
