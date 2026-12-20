package com.leetcode150.learning.api;

import java.util.List;

/**
 * Stable paged envelope — deliberately not Spring's {@code Page}, whose
 * serialization is unstable across versions.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}