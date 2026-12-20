package com.leetcode150.learning.internal.web;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.learning.api.CategoryResponse;
import com.leetcode150.learning.internal.CatalogService;

@RestController
@RequestMapping("/api/v1/categories")
@Validated
public class CatalogController {

    private final CatalogService catalogService;

    CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public List<CategoryResponse> categories() {
        return catalogService.listCategories();
    }
}