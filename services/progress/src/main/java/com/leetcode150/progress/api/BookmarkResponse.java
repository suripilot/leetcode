package com.leetcode150.progress.api;

import java.util.UUID;

/**
 * {@code POST /api/v1/progress/{problemId}/bookmark} (brief P4b, decision D7):
 * idempotent upsert result.
 */
public record BookmarkResponse(UUID problemId, boolean bookmarked) {
}
