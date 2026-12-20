package com.leetcode150.learning.internal;

/**
 * Raised by the internal judging endpoint when the problem is unknown or has
 * no PUBLISHED rich-content version (brief P4, decision D4: 404). Kept
 * separate from {@link ProblemNotFoundException} so the internal endpoint's
 * not-found semantics never touch the public catalog's slug-based flow.
 */
public class JudgingContentNotAvailableException extends RuntimeException {

    public JudgingContentNotAvailableException(String message) {
        super(message);
    }
}
