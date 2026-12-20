package com.leetcode150.learning.internal.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.learning.api.PageResponse;
import com.leetcode150.learning.api.ProblemDetailResponse;
import com.leetcode150.learning.api.ProblemSummary;
import com.leetcode150.learning.internal.CatalogService;
import com.leetcode150.learning.internal.ProblemDetailService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/v1/problems")
@Validated
public class ProblemController {

    private final CatalogService catalogService;
    private final ProblemDetailService problemDetailService;

    ProblemController(CatalogService catalogService,
                      ProblemDetailService problemDetailService) {
        this.catalogService = catalogService;
        this.problemDetailService = problemDetailService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public PageResponse<ProblemSummary> problems(
            @RequestParam(name = "categorySlug", required = false)
            @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*", message = "categorySlug must be a lowercase slug")
            String categorySlug,
            @RequestParam(name = "difficulty", required = false)
            @Pattern(regexp = "EASY|MEDIUM|HARD", message = "difficulty must be EASY, MEDIUM or HARD")
            String difficulty,
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @RequestParam(name = "size", defaultValue = "50") @Min(1) @Max(150) int size) {
        return catalogService.listProblems(categorySlug, difficulty, page, size);
    }

    @GetMapping("/{slug}")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public ProblemDetailResponse problemDetail(
            @PathVariable("slug")
            @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*", message = "slug must be a lowercase slug")
            @Size(max = 100, message = "slug must be at most 100 characters")
            String slug) {
        return problemDetailService.detail(slug);
    }
}