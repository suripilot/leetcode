package com.leetcode150.visualization.api;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The validated step sequence envelope (brief P3, D5): problemId + primitive
 * name + version + the ordered steps.
 */
public record StepSequenceResponse(
        UUID problemId,
        String primitive,
        int version,
        List<Map<String, Object>> steps) {
}