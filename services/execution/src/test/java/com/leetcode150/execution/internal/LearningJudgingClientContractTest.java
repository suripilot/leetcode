package com.leetcode150.execution.internal;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract test, CONSUMER side (brief P4, decision D4; both-sides rule):
 * {@link JudgedContent}/{@link JudgedTestCase} must deserialize EXACTLY the
 * JSON shape the learning internal judging endpoint emits. The fixture below
 * is verbatim the shape the learning side's producer contract test asserts
 * ({@code JudgingEndpointIntegrationTest} in services/learning) — if either
 * side changes the payload, one of the two contract tests fails.
 */
class LearningJudgingClientContractTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static final UUID TWO_SUM_ID = UUID.fromString("00000002-0000-4000-8000-00000000002c");

    /** Verbatim D4 payload for the seeded Two Sum content (3 visible + 2 hidden). */
    private static final String FIXTURE = """
            {
              "problemId": "00000002-0000-4000-8000-00000000002c",
              "slug": "two-sum",
              "entryMethod": "twoSum",
              "testCases": [
                {"id": "tc-visible-1", "input": {"nums": [2, 7, 11, 15], "target": 9},
                 "expectedOutput": [0, 1], "hidden": false},
                {"id": "tc-visible-2", "input": {"nums": [3, 2, 4], "target": 6},
                 "expectedOutput": [1, 2], "hidden": false},
                {"id": "tc-visible-3", "input": {"nums": [3, 3], "target": 6},
                 "expectedOutput": [0, 1], "hidden": false},
                {"id": "tc-hidden-1", "input": {"nums": [1, 5, 8, 12], "target": 9},
                 "expectedOutput": [0, 2], "hidden": true},
                {"id": "tc-hidden-2", "input": {"nums": [-1, -2, -3, -4, -5], "target": -8},
                 "expectedOutput": [2, 4], "hidden": true}
              ]
            }""";

    @Test
    void deserializesTheD4PayloadCompletely() {
        JudgedContent content = MAPPER.readValue(FIXTURE, JudgedContent.class);

        assertEquals(TWO_SUM_ID, content.problemId());
        assertEquals("two-sum", content.slug());
        assertEquals("twoSum", content.entryMethod());
        assertNotNull(content.testCases());
        assertEquals(5, content.testCases().size());
    }

    @Test
    void hiddenFlagSurvivesDeserializationForBothGroups() {
        JudgedContent content = MAPPER.readValue(FIXTURE, JudgedContent.class);

        long visibleCount = content.testCases().stream().filter(testCase -> !Boolean.TRUE.equals(testCase.hidden()))
                .count();
        long hiddenCount = content.testCases().stream().filter(testCase -> Boolean.TRUE.equals(testCase.hidden()))
                .count();
        assertEquals(3, visibleCount);
        assertEquals(2, hiddenCount);
    }

    @Test
    void caseFieldsCarryIdInputAndExpectedOutput() {
        JudgedContent content = MAPPER.readValue(FIXTURE, JudgedContent.class);
        JudgedTestCase first = content.testCases().get(0);

        assertEquals("tc-visible-1", first.id());
        assertFalse(Boolean.TRUE.equals(first.hidden()));
        // input/expectedOutput stay untyped trees until the sandbox binds them
        // by name (the harness does the binding, decision D5).
        assertNotNull(first.input());
        assertNotNull(first.expectedOutput());
        assertTrue(first.input().toString().contains("nums"));
        assertTrue(first.input().toString().contains("target"));
    }

    @Test
    void theWorkerSplitsVisibleAndHiddenByTheFlag() {
        // The exact split SubmissionWorker.judge() performs — pinned here so a
        // payload-shape drift cannot silently invert the containment ordering.
        JudgedContent content = MAPPER.readValue(FIXTURE, JudgedContent.class);
        long visible = content.testCases().stream()
                .filter(testCase -> !Boolean.TRUE.equals(testCase.hidden()))
                .count();
        long hidden = content.testCases().stream()
                .filter(testCase -> Boolean.TRUE.equals(testCase.hidden()))
                .count();

        assertEquals(3, visible);
        assertEquals(2, hidden);
        assertEquals(5, visible + hidden);
    }
}
