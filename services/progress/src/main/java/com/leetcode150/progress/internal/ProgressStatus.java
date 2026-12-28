package com.leetcode150.progress.internal;

/**
 * {@code progress.user_problem_state.status} values (V1 baseline, decision D7).
 * The consumer sets ATTEMPTED on a non-accepted event and SOLVED on an
 * ACCEPTED one; SOLVED is sticky (a later failing submission never downgrades
 * it). REVIEW exists in the schema but is dormant in P4.
 */
public enum ProgressStatus {
    ATTEMPTED,
    SOLVED,
    REVIEW
}
