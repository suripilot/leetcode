package com.leetcode150.learning.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leetcode150.learning.api.CategoryResponse;
import com.leetcode150.learning.api.PageResponse;
import com.leetcode150.learning.api.ProblemSummary;

@Service
public class CatalogService {

    private final CategoryRepository categoryRepository;
    private final ProblemRepository problemRepository;

    public CatalogService(CategoryRepository categoryRepository,
                          ProblemRepository problemRepository) {
        this.categoryRepository = categoryRepository;
        this.problemRepository = problemRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        Map<UUID, Long> problemCounts = new HashMap<>();
        for (Object[] row : categoryRepository.countProblemsPerCategory()) {
            problemCounts.put((UUID) row[0], (Long) row[1]);
        }
        return categoryRepository.findAllByOrderByPositionAsc().stream()
                .map(category -> new CategoryResponse(
                        category.getId(),
                        category.getName(),
                        category.getSlug(),
                        category.getPosition(),
                        problemCounts.getOrDefault(category.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<ProblemSummary> listProblems(String categorySlug,
                                                     String difficulty,
                                                     int page,
                                                     int size) {
        Page<ProblemEntity> result =
                problemRepository.search(categorySlug, difficulty, PageRequest.of(page, size));
        return new PageResponse<>(
                result.getContent().stream().map(CatalogService::toSummary).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    static ProblemSummary toSummary(ProblemEntity problem) {
        return new ProblemSummary(
                problem.getId(),
                problem.getTitle(),
                problem.getSlug(),
                problem.getDifficulty().name(),
                problem.getCategoryId(),
                problem.getPosition());
    }
}