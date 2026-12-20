package com.leetcode150.learning.internal;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.leetcode150.learning.api.CategoryResponse;
import com.leetcode150.learning.api.PageResponse;
import com.leetcode150.learning.api.ProblemSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CatalogServiceTest {

    private static final UUID ARRAY_CATEGORY_ID =
            UUID.fromString("00000001-0000-4000-8000-000000000001");
    private static final UUID HASHMAP_CATEGORY_ID =
            UUID.fromString("00000001-0000-4000-8000-000000000005");

    private CategoryRepository categoryRepository;
    private ProblemRepository problemRepository;
    private CatalogService service;

    @BeforeEach
    void setUp() {
        categoryRepository = mock(CategoryRepository.class);
        problemRepository = mock(ProblemRepository.class);
        service = new CatalogService(categoryRepository, problemRepository);
    }

    @Test
    void listCategoriesCarriesProblemCountsInPositionOrder() {
        when(categoryRepository.findAllByOrderByPositionAsc()).thenReturn(List.of(
                new CategoryEntity(ARRAY_CATEGORY_ID, "Array / String", "array-string", 1),
                new CategoryEntity(HASHMAP_CATEGORY_ID, "Hashmap", "hashmap", 5)));
        when(categoryRepository.countProblemsPerCategory()).thenReturn(List.<Object[]>of(
                new Object[] { HASHMAP_CATEGORY_ID, 12L }));

        List<CategoryResponse> categories = service.listCategories();

        assertEquals(2, categories.size());
        assertEquals(1, categories.get(0).position());
        assertEquals(0L, categories.get(0).problemCount());
        assertEquals(5, categories.get(1).position());
        assertEquals("hashmap", categories.get(1).slug());
        assertEquals(12L, categories.get(1).problemCount());
    }

    @Test
    void listProblemsDelegatesFiltersAndPagingAndMapsSummaries() {
        ProblemEntity first = new ProblemEntity(
                UUID.fromString("00000002-0000-4000-8000-000000000001"),
                "Merge Sorted Array", "merge-sorted-array", ProblemDifficulty.EASY,
                ARRAY_CATEGORY_ID, 1, "https://leetcode.com/problems/merge-sorted-array/");
        when(problemRepository.search("hashmap", "EASY", PageRequest.of(0, 50)))
                .thenReturn(new PageImpl<>(List.of(first), PageRequest.of(0, 50), 150));

        PageResponse<ProblemSummary> response = service.listProblems("hashmap", "EASY", 0, 50);

        assertEquals(0, response.page());
        assertEquals(50, response.size());
        assertEquals(150L, response.totalElements());
        assertEquals(3, response.totalPages());
        assertEquals(1, response.content().size());

        ProblemSummary summary = response.content().get(0);
        assertEquals("merge-sorted-array", summary.slug());
        assertEquals("EASY", summary.difficulty());
        assertEquals(ARRAY_CATEGORY_ID, summary.categoryId());
        assertEquals(1, summary.position());
    }

    @Test
    void listProblemsPassesNullFiltersThrough() {
        when(problemRepository.search(null, null, PageRequest.of(2, 25)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(2, 25), 0));

        PageResponse<ProblemSummary> response = service.listProblems(null, null, 2, 25);

        assertEquals(0L, response.totalElements());
        assertEquals(0, response.totalPages());
    }
}