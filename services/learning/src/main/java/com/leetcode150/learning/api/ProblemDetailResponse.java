package com.leetcode150.learning.api;

import java.util.List;
import java.util.UUID;

/**
 * Problem detail: catalog metadata + topics + the PUBLISHED rich-content
 * version when one exists (null otherwise; brief P3, D1/D2).
 */
public record ProblemDetailResponse(
        UUID id,
        String title,
        String slug,
        String difficulty,
        UUID categoryId,
        int position,
        String sourceUrl,
        List<TopicResponse> topics,
        PublishedContent content) {
}