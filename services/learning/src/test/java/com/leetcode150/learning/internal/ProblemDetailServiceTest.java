package com.leetcode150.learning.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.leetcode150.learning.api.ProblemDetailResponse;
import com.leetcode150.learning.api.PublishedContent;
import com.leetcode150.learning.api.TopicResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProblemDetailServiceTest {

    private static final UUID PROBLEM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");
    private static final UUID CATEGORY_ID =
            UUID.fromString("00000001-0000-4000-8000-000000000005");

    private ProblemRepository problemRepository;
    private TopicRepository topicRepository;
    private ProblemContentRepository problemContentRepository;
    private ProblemDetailService service;

    @BeforeEach
    void setUp() {
        problemRepository = mock(ProblemRepository.class);
        topicRepository = mock(TopicRepository.class);
        problemContentRepository = mock(ProblemContentRepository.class);
        service = new ProblemDetailService(problemRepository, topicRepository,
                problemContentRepository, new HiddenTestCaseStripper());
    }

    @Test
    void detailServesPublishedContentWithHiddenTestCasesStripped() {
        when(problemRepository.findBySlug("two-sum")).thenReturn(Optional.of(twoSum()));
        when(topicRepository.findTopicsForProblem(PROBLEM_ID)).thenReturn(List.of(
                new TopicEntity(UUID.fromString("00000003-0000-4000-8000-000000000001"),
                        "Array", "array"),
                new TopicEntity(UUID.fromString("00000003-0000-4000-8000-000000000002"),
                        "Hash Table", "hash-table")));
        ProblemContentEntity content = new ProblemContentEntity(
                PROBLEM_ID, 1, ContentStatus.PUBLISHED,
                Map.of("paragraphs", List.of("para"), "hints", List.of("hint")),
                List.of(Map.of("name", "Brute force: all pairs"),
                        Map.of("name", "One pass with a hashmap")),
                Map.of("input", Map.of("target", 9)),
                Map.of("optimized", Map.of("time", "O(n)")),
                List.of(testCase("tc-visible-1", false), testCase("tc-visible-2", false),
                        testCase("tc-visible-3", false), testCase("tc-hidden-1", true),
                        testCase("tc-hidden-2", true)),
                List.of(Map.of("id", "kc-1")),
                Map.of("primitiveName", "array-hashmap"));
        when(problemContentRepository.findByProblemIdAndStatus(PROBLEM_ID, ContentStatus.PUBLISHED))
                .thenReturn(Optional.of(content));

        ProblemDetailResponse detail = service.detail("two-sum");

        assertEquals("Two Sum", detail.title());
        assertEquals("two-sum", detail.slug());
        assertEquals("EASY", detail.difficulty());
        assertEquals(44, detail.position());
        assertEquals(CATEGORY_ID, detail.categoryId());
        assertEquals(List.of("Array", "Hash Table"),
                detail.topics().stream().map(TopicResponse::name).toList());

        PublishedContent published = detail.content();
        assertNotNull(published);
        assertEquals(1, published.version());
        assertEquals(2, published.approaches().size());
        assertEquals(3, published.testCases().size());
        assertTrue(published.testCases().stream()
                .noneMatch(testCase -> Boolean.TRUE.equals(testCase.get("hidden"))));
        assertEquals(1, published.knowledgeChecks().size());
        assertEquals("array-hashmap", published.visualization().get("primitiveName"));
    }

    @Test
    void detailReturnsNullContentWhenNothingIsPublished() {
        when(problemRepository.findBySlug("merge-sorted-array")).thenReturn(Optional.of(
                new ProblemEntity(UUID.fromString("00000002-0000-4000-8000-000000000001"),
                        "Merge Sorted Array", "merge-sorted-array", ProblemDifficulty.EASY,
                        UUID.fromString("00000001-0000-4000-8000-000000000001"), 1, null)));
        when(topicRepository.findTopicsForProblem(any(UUID.class))).thenReturn(List.of());
        when(problemContentRepository.findByProblemIdAndStatus(any(UUID.class), eq(ContentStatus.PUBLISHED)))
                .thenReturn(Optional.empty());

        ProblemDetailResponse detail = service.detail("merge-sorted-array");

        assertNull(detail.content());
        assertTrue(detail.topics().isEmpty());
    }

    @Test
    void unknownSlugThrowsProblemNotFound() {
        when(problemRepository.findBySlug("does-not-exist")).thenReturn(Optional.empty());

        assertThrows(ProblemNotFoundException.class, () -> service.detail("does-not-exist"));
    }

    private ProblemEntity twoSum() {
        return new ProblemEntity(PROBLEM_ID, "Two Sum", "two-sum", ProblemDifficulty.EASY,
                CATEGORY_ID, 44, "https://leetcode.com/problems/two-sum/");
    }

    private Map<String, Object> testCase(String id, boolean hidden) {
        Map<String, Object> testCase = new LinkedHashMap<>();
        testCase.put("id", id);
        testCase.put("hidden", hidden);
        return testCase;
    }
}