package com.leetcode150.visualization.internal;

import java.util.UUID;

public class VisualizationNotFoundException extends RuntimeException {

    public VisualizationNotFoundException(UUID problemId) {
        super("no published visualization for problem: " + problemId);
    }
}