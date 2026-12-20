package com.leetcode150.learning.internal;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * Brief P3, decision D3: hidden test cases never leave the learning service.
 * Every public response strips entries flagged {@code hidden = true}; entries
 * without the flag, or flagged {@code hidden = false}, are visible.
 */
@Component
public class HiddenTestCaseStripper {

    public List<Map<String, Object>> stripHidden(List<Map<String, Object>> testCases) {
        if (testCases == null) {
            return List.of();
        }
        return testCases.stream()
                .filter(testCase -> !Boolean.TRUE.equals(testCase.get("hidden")))
                .toList();
    }
}