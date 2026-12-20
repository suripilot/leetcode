package com.leetcode150.learning.api;

import java.util.List;
import java.util.Map;

/**
 * A PUBLISHED rich-content version (brief P3, D4 section mapping).
 * {@code testCases} only ever contains visible entries — hidden entries are
 * stripped before the response is built (brief P3, D3).
 */
public record PublishedContent(
        int version,
        Map<String, Object> explanation,
        List<Map<String, Object>> approaches,
        Map<String, Object> executionTrace,
        Map<String, Object> complexityComparison,
        List<Map<String, Object>> testCases,
        List<Map<String, Object>> knowledgeChecks,
        Map<String, Object> visualization) {
}