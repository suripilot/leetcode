package com.leetcode150.visualization.api;

import java.util.UUID;

public record VisualizationSummary(
        UUID problemId,
        String primitive,
        int version,
        int stepCount) {
}