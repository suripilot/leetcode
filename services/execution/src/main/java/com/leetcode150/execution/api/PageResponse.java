package com.leetcode150.execution.api;

import java.util.List;

/**
 * Stable paged envelope — deliberately identical in shape to the learning
 * catalog's envelope (brief P4, decision D2: "flat pagination envelope
 * exactly like the learning catalog").
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
