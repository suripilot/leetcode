package com.leetcode150.visualization.api;

import java.util.Map;

public record PrimitiveResponse(
        String name,
        Map<String, Object> spec) {
}