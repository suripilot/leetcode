package com.leetcode150.progress.api;

import java.time.Instant;
import java.util.UUID;

/**
 * A caller-owned note on a problem (brief P4b, decision D7).
 */
public record NoteResponse(
        UUID noteId,
        UUID problemId,
        String body,
        Instant createdAt,
        Instant updatedAt) {
}
