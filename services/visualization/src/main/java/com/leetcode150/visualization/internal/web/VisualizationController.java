package com.leetcode150.visualization.internal.web;

import java.util.List;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.visualization.api.PrimitiveResponse;
import com.leetcode150.visualization.api.StepSequenceResponse;
import com.leetcode150.visualization.api.VisualizationSummary;
import com.leetcode150.visualization.internal.VisualizationService;

@RestController
@RequestMapping("/api/v1/visualizations")
public class VisualizationController {

    private final VisualizationService visualizationService;

    VisualizationController(VisualizationService visualizationService) {
        this.visualizationService = visualizationService;
    }

    @GetMapping("/primitives")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public List<PrimitiveResponse> primitives() {
        return visualizationService.listPrimitives();
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public List<VisualizationSummary> summaries() {
        return visualizationService.listSummaries();
    }

    @GetMapping("/{problemId}/steps")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public StepSequenceResponse steps(@PathVariable("problemId") UUID problemId) {
        return visualizationService.steps(problemId);
    }
}