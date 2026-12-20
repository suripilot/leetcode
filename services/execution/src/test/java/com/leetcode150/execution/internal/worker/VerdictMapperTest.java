package com.leetcode150.execution.internal.worker;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.leetcode150.execution.internal.JudgedTestCase;

import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit suite for the pure verdict mapping (brief P4, decision D6; ADR-010
 * §6): the full mapping table, the containment filter (hidden ids/values
 * never leave the sandbox), and the message sanitisation helpers.
 */
class VerdictMapperTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static final List<JudgedTestCase> VISIBLE_CASES = List.of(
            new JudgedTestCase("tc-visible-1", Map.of("nums", List.of(2, 7, 11, 15), "target", 9),
                    List.of(0, 1), false),
            new JudgedTestCase("tc-visible-2", Map.of("nums", List.of(3, 2, 4), "target", 6),
                    List.of(1, 2), false));

    // ---- compile phase ----

    @Test
    void compileSuccessMapsToNullSoTheCallerProceedsToTests() {
        assertNull(VerdictMapper.mapCompilePhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.COMPILE, 0, "", "")));
    }

    @Test
    void compileFailureMapsToCompileErrorWithSanitizedOutput() {
        SandboxRunResult run = SandboxRunResult.completed(SandboxRunResult.Phase.COMPILE, 1,
                "Solution.java:3: error: ';' expected", "[1;31mred[0m");
        VerdictMapper.Judgement judgement = VerdictMapper.mapCompilePhase(run);
        assertEquals(Verdict.COMPILE_ERROR, judgement.verdict());
        // ANSI escapes stripped, both streams joined.
        assertTrue(judgement.message().contains("Solution.java:3: error: ';' expected"));
        assertTrue(judgement.message().contains("red"));
        assertFalse(judgement.message().contains("["));
    }

    @Test
    void compileTimeoutMapsToTimeLimitExceeded() {
        VerdictMapper.Judgement judgement = VerdictMapper
                .mapCompilePhase(SandboxRunResult.killed(SandboxRunResult.Phase.COMPILE, "", ""));
        assertEquals(Verdict.TIME_LIMIT_EXCEEDED, judgement.verdict());
    }

    @Test
    void compileMessageIsTruncatedToTheSanitizedLimit() {
        String longOutput = "x".repeat(5000);
        VerdictMapper.Judgement judgement = VerdictMapper.mapCompilePhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.COMPILE, 1, longOutput, ""));
        assertEquals(Verdict.COMPILE_ERROR, judgement.verdict());
        assertTrue(judgement.message().length() <= 2003, "message must stay around the 2000-char limit");
        assertTrue(judgement.message().endsWith("..."));
    }

    // ---- test phase: verdicts ----

    @Test
    void allPassedMapsToAccepted() {
        String stdout = harnessLine(true, true, true);
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.TEST, 0, stdout, ""),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.ACCEPTED, judgement.verdict());
        assertNull(judgement.message());
        assertEquals(2, judgement.visibleResults().size());
        assertTrue(allPassed(judgement.visibleResults()));
    }

    @Test
    void visibleFailureMapsToWrongAnswerWithoutMessage() {
        String stdout = harnessLine(true, false, true);
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.TEST, 0, stdout, ""),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.WRONG_ANSWER, judgement.verdict());
        assertNull(judgement.message());
    }

    @Test
    void hiddenFailureMapsToWrongAnswerWithTheFixedContainmentMessage() {
        String stdout = harnessLine(true, true, false);
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.TEST, 0, stdout, ""),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.WRONG_ANSWER, judgement.verdict());
        // D6/AC3: fixed message — no counts, no ids, no values.
        assertEquals("One or more hidden test cases failed", judgement.message());
        assertFalse(judgement.message().contains("tc-hidden"));
    }

    @Test
    void exitCode137MapsToRuntimeErrorMemoryLimitExceeded() {
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.TEST, 137, "", ""),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.RUNTIME_ERROR, judgement.verdict());
        assertEquals("memory limit exceeded", judgement.message());
    }

    @Test
    void harnessExit2MapsToRuntimeErrorWithTheFirstStderrLine() {
        String stderr = "\nA hidden test case threw an exception\nstack trace line";
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.TEST, 2, "", stderr),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.RUNTIME_ERROR, judgement.verdict());
        assertEquals("A hidden test case threw an exception", judgement.message());
    }

    @Test
    void harnessCrashWithoutStderrGetsAGenericMessage() {
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.TEST, 1, "", ""),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.RUNTIME_ERROR, judgement.verdict());
        assertEquals("The judging harness failed (exit 1)", judgement.message());
    }

    @Test
    void testPhaseTimeoutMapsToTimeLimitExceeded() {
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.killed(SandboxRunResult.Phase.TEST, "", ""),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.TIME_LIMIT_EXCEEDED, judgement.verdict());
    }

    @Test
    void unparseableStdoutWithExitZeroIsARuntimeErrorNotAccepted() {
        VerdictMapper.Judgement judgement = VerdictMapper.mapTestPhase(
                SandboxRunResult.completed(SandboxRunResult.Phase.TEST, 0, "not json at all", ""),
                VISIBLE_CASES, MAPPER);
        assertEquals(Verdict.RUNTIME_ERROR, judgement.verdict());
    }

    // ---- containment (AC3) ----

    @Test
    void visibleResultsJoinExpectedOutputFromTheJudgingContent() {
        String stdout = harnessLine(true, true, true);
        List<Map<String, Object>> results = VerdictMapper
                .extractVisibleResults(stdout, VISIBLE_CASES, MAPPER);
        assertNotNull(results);
        Map<String, Object> first = results.get(0);
        assertEquals("tc-visible-1", first.get("id"));
        assertEquals(Boolean.TRUE, first.get("passed"));
        assertEquals(List.of(0, 1), first.get("actualOutput"));
        assertEquals(List.of(0, 1), first.get("expectedOutput"));
    }

    @Test
    void unknownOrHiddenIdsInHarnessOutputAreFilteredOut() {
        // Adversarial: a buggy/hostile harness row carries a hidden id —
        // the containment filter must drop it structurally. Single line:
        // the real harness emits the aggregate as its LAST stdout line.
        String stdout = "{\"visiblePassed\":1,\"visibleTotal\":1,\"hiddenAllPassed\":true,"
                + "\"visible\":[{\"id\":\"tc-visible-1\",\"passed\":true,\"actualOutput\":[0,1]},"
                + "{\"id\":\"tc-hidden-1\",\"passed\":false,\"actualOutput\":[9,9]}]}";
        List<Map<String, Object>> results = VerdictMapper
                .extractVisibleResults(stdout, VISIBLE_CASES, MAPPER);
        assertNotNull(results);
        assertEquals(1, results.size());
        assertEquals("tc-visible-1", results.get(0).get("id"));
    }

    @Test
    void missingVisibleArrayYieldsNullResults() {
        assertNull(VerdictMapper.extractVisibleResults("{\"hiddenAllPassed\":true}", VISIBLE_CASES, MAPPER));
        assertNull(VerdictMapper.extractVisibleResults("", VISIBLE_CASES, MAPPER));
    }

    // ---- helpers ----

    private static boolean allPassed(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            if (!Boolean.TRUE.equals(row.get("passed"))) {
                return false;
            }
        }
        return true;
    }

    /** Builds the harness's last-stdout-line aggregate for the given pass flags. */
    private static String harnessLine(boolean firstPassed, boolean secondPassed, boolean hiddenAllPassed) {
        return """
                {"visiblePassed":%d,"visibleTotal":2,"hiddenAllPassed":%s,"compileOk":true,\
                "visible":[{"id":"tc-visible-1","passed":%s,"actualOutput":[0,1]},\
                          {"id":"tc-visible-2","passed":%s,"actualOutput":[1,2]}]}"""
                .formatted((firstPassed ? 1 : 0) + (secondPassed ? 1 : 0),
                        hiddenAllPassed, firstPassed, secondPassed);
    }

    @Test
    void sanitizeStripsAnsiAndControlCharactersButKeepsNewlinesAndTabs() {
        assertEquals("a b\nc\td", VerdictMapper.sanitize("a [31mb[0m\nc\td"));
        assertEquals("", VerdictMapper.sanitize(null));
    }

    @Test
    void firstLineReturnsTheFirstNonBlankLine() {
        assertEquals("boom", VerdictMapper.firstLine("\n   \nboom\nmore"));
        assertNull(VerdictMapper.firstLine("  \n "));
        assertNull(VerdictMapper.firstLine(null));
    }

    @Test
    void truncateLeavesShortMessagesUntouched() {
        assertEquals("short", VerdictMapper.truncate("  short  "));
        assertNull(VerdictMapper.truncate("   "));
        assertNull(VerdictMapper.truncate(null));
    }

    @Test
    void wallClockKillsAreFlaggedOnTheResult() {
        SandboxRunResult killed = SandboxRunResult.killed(SandboxRunResult.Phase.TEST, "out", "err");
        assertTrue(killed.wallClockExceeded());
        assertEquals(-1, killed.exitCode());
    }
}
