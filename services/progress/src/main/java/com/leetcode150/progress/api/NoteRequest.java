package com.leetcode150.progress.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Note create/update body (brief P4b, decision D7): 1–4000 characters, the
 * same range the {@code progress.note} CHECK constraint enforces.
 */
public record NoteRequest(
        @NotBlank @Size(max = 4000) String body) {
}
