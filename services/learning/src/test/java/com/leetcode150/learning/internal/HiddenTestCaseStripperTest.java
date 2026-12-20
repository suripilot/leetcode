package com.leetcode150.learning.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Brief P3, decision D3: hidden test cases never leave the learning service.
 */
class HiddenTestCaseStripperTest {

    private final HiddenTestCaseStripper stripper = new HiddenTestCaseStripper();

    @Test
    void stripsHiddenEntriesAndKeepsVisibleOnesInOrder() {
        List<Map<String, Object>> testCases = List.of(
                entry("tc-1", false),
                entry("tc-2", true),
                entry("tc-3", false),
                entry("tc-4", true));

        List<Map<String, Object>> visible = stripper.stripHidden(testCases);

        assertEquals(List.of("tc-1", "tc-3"),
                visible.stream().map(testCase -> testCase.get("id")).toList());
    }

    @Test
    void keepsEntriesWithoutHiddenFlag() {
        List<Map<String, Object>> testCases = List.of(
                Map.of("id", "tc-1"),
                entry("tc-2", false));

        assertEquals(2, stripper.stripHidden(testCases).size());
    }

    @Test
    void nullInputYieldsEmptyList() {
        assertEquals(List.of(), stripper.stripHidden(null));
    }

    private Map<String, Object> entry(String id, boolean hidden) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", id);
        entry.put("hidden", hidden);
        return entry;
    }
}