package com.leetcode150.progress.internal;

import java.util.UUID;

/**
 * Unknown or foreign note id (brief P4b, decision D7): owner-scoped access
 * never distinguishes the two — both answer 404.
 */
public class NoteNotFoundException extends RuntimeException {

    public NoteNotFoundException(UUID noteId) {
        super("note not found: " + noteId);
    }
}
