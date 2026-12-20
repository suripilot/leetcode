package com.leetcode150.learning.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit suite for the slug → entry-method derivation (brief P4, decision D4):
 * the seed catalog uses lowercase kebab-case slugs; the judging contract
 * normalises each segment before re-casing so the result is deterministic.
 */
class JudgingServiceTest {

    @Test
    void twoSumSlugMapsToTheEntryMethod() {
        assertEquals("twoSum", JudgingService.toEntryMethod("two-sum"));
    }

    @Test
    void multiSegmentSlugsCamelCase() {
        assertEquals("mergeSortedArray", JudgingService.toEntryMethod("merge-sorted-array"));
        assertEquals("reverseInteger", JudgingService.toEntryMethod("reverse-integer"));
        assertEquals("longestSubstringWithoutRepeatingCharacters",
                JudgingService.toEntryMethod("longest-substring-without-repeating-characters"));
    }

    @Test
    void singleSegmentSlugsStayLowercase() {
        assertEquals("sum", JudgingService.toEntryMethod("sum"));
    }

    @Test
    void upperCaseSegmentsAreNormalisedBeforeReCasing() {
        assertEquals("twoSum", JudgingService.toEntryMethod("Two-Sum"));
        assertEquals("twoSum", JudgingService.toEntryMethod("TWO-SUM"));
    }

    @Test
    void emptySegmentsAreSkipped() {
        // split() drops trailing empties; interior empties are skipped too.
        assertEquals("aB", JudgingService.toEntryMethod("a-b-"));
        assertEquals("aB", JudgingService.toEntryMethod("a--b"));
    }
}
