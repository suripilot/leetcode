package com.leetcode150.execution.internal.worker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.leetcode150.execution.internal.JudgedTestCase;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure outcome → verdict mapping (brief P4, decision D6; ADR-010 §6). Kept
 * free of Docker/Spring concerns so the mapping table is unit-testable:
 *
 * <ul>
 *   <li>compile phase: non-zero javac exit → {@code COMPILE_ERROR} with the
 *       sanitized compiler output truncated (~2000 chars — it is the user's
 *       own code, no hidden data can appear there); wall-clock exceeded →
 *       {@code TIME_LIMIT_EXCEEDED}.</li>
 *   <li>test phase: wall-clock exceeded → {@code TIME_LIMIT_EXCEEDED};
 *       exit 137 / OOM-kill → {@code RUNTIME_ERROR} ("memory limit
 *       exceeded"); harness exit 2 (a case threw) or any other non-zero →
 *       {@code RUNTIME_ERROR} with the first stderr line; exit 0 →
 *       {@code ACCEPTED} / {@code WRONG_ANSWER} per the aggregate.</li>
 * </ul>
 *
 * Containment (AC3): only entries whose id is a KNOWN VISIBLE case id are
 * ever carried out of the sandbox; hidden ids/inputs/expected values never
 * appear in a verdict, a message, or a persisted result. A hidden-phase
 * failure yields the fixed message {@value #HIDDEN_FAILURE_MESSAGE} — no
 * counts, no ids.
 */
public final class VerdictMapper {

    /** Fixed message for a hidden-test failure (D6): no counts, no ids. */
    static final String HIDDEN_FAILURE_MESSAGE = "One or more hidden test cases failed";

    private static final int MAX_MESSAGE_LENGTH = 2000;

    private VerdictMapper() {
    }

    /**
     * The judged outcome of one submission: verdict, the visible-case results
     * exactly as the API may return them (null when no test phase ran or the
     * harness produced nothing usable), and the user-facing message (null
     * when the verdict needs no explanation).
     */
    public record Judgement(Verdict verdict, List<Map<String, Object>> visibleResults, String message) {
    }

    /**
     * Maps a completed COMPILE-phase result. Returns {@code null} when the
     * compile succeeded (the caller proceeds to the test phase).
     */
    public static Judgement mapCompilePhase(SandboxRunResult compile) {
        if (compile.wallClockExceeded()) {
            return new Judgement(Verdict.TIME_LIMIT_EXCEEDED, null,
                    "Compilation exceeded the time limit");
        }
        if (compile.exitCode() != 0) {
            String output = compile.stdout() + "\n" + compile.stderr();
            return new Judgement(Verdict.COMPILE_ERROR, null, truncate(sanitize(output)));
        }
        return null;
    }

    /**
     * Maps a completed TEST-phase result against the problem's visible cases
     * (for the expectedOutput join and the containment filter).
     */
    public static Judgement mapTestPhase(SandboxRunResult test, List<JudgedTestCase> visibleCases,
            ObjectMapper objectMapper) {
        if (test.wallClockExceeded()) {
            return new Judgement(Verdict.TIME_LIMIT_EXCEEDED, null,
                    "Execution exceeded the time limit");
        }
        List<Map<String, Object>> visibleResults = extractVisibleResults(test.stdout(), visibleCases, objectMapper);

        int exit = test.exitCode();
        if (exit == 137) {
            // OOM-kill (or any SIGKILL the container received on its own):
            // D6 maps this to RUNTIME_ERROR with the fixed memory message.
            return new Judgement(Verdict.RUNTIME_ERROR, visibleResults, "memory limit exceeded");
        }

        JsonNode result = parseResultLine(test.stdout(), objectMapper);
        if (exit == 0 && result != null) {
            boolean allVisiblePassed = allPassed(visibleResults);
            JsonNode hiddenAllPassed = result.path("hiddenAllPassed");
            boolean hiddenFailed = hiddenAllPassed.isBoolean() && !hiddenAllPassed.asBoolean();
            if (!allVisiblePassed) {
                return new Judgement(Verdict.WRONG_ANSWER, visibleResults, null);
            }
            if (hiddenFailed) {
                // Fixed message only (D6): no hidden counts, no hidden ids.
                return new Judgement(Verdict.WRONG_ANSWER, visibleResults, HIDDEN_FAILURE_MESSAGE);
            }
            return new Judgement(Verdict.ACCEPTED, visibleResults, null);
        }

        // Harness exit 2 (a case threw) or any other non-zero / unparseable
        // output → RUNTIME_ERROR with the first stderr line (truncated).
        String message = firstLine(test.stderr());
        if (message == null || message.isBlank()) {
            message = "The judging harness failed (exit " + exit + ")";
        }
        return new Judgement(Verdict.RUNTIME_ERROR, visibleResults, truncate(message));
    }

    /**
     * Parses the harness result line from stdout and keeps ONLY entries whose
     * id is a known visible case (containment, D6): the harness never emits
     * hidden ids, and this filter makes any leak structurally impossible.
     * Each row is joined with the visible case's expectedOutput from the
     * judging content — exactly the {@code visible_results} JSONB shape the
     * API returns.
     */
    static List<Map<String, Object>> extractVisibleResults(String stdout, List<JudgedTestCase> visibleCases,
            ObjectMapper objectMapper) {
        JsonNode result = parseResultLine(stdout, objectMapper);
        if (result == null) {
            return null;
        }
        JsonNode visible = result.path("visible");
        if (!visible.isArray()) {
            return null;
        }
        Map<String, Object> expectedById = new LinkedHashMap<>();
        for (JudgedTestCase testCase : visibleCases) {
            expectedById.put(testCase.id(), testCase.expectedOutput());
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < visible.size(); i++) {
            JsonNode entry = visible.get(i);
            JsonNode idNode = entry.path("id");
            if (!idNode.isString() || !expectedById.containsKey(idNode.asString())) {
                continue; // unknown or hidden id — containment filter
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", idNode.asString());
            row.put("passed", entry.path("passed").asBoolean(false));
            row.put("actualOutput", entry.has("actualOutput")
                    ? objectMapper.treeToValue(entry.get("actualOutput"), Object.class)
                    : null);
            row.put("expectedOutput", expectedById.get(idNode.asString()));
            rows.add(row);
        }
        return rows;
    }

    private static boolean allPassed(List<Map<String, Object>> visibleResults) {
        if (visibleResults == null || visibleResults.isEmpty()) {
            return false;
        }
        for (Map<String, Object> row : visibleResults) {
            if (!Boolean.TRUE.equals(row.get("passed"))) {
                return false;
            }
        }
        return true;
    }

    private static JsonNode parseResultLine(String stdout, ObjectMapper objectMapper) {
        if (stdout == null || stdout.isBlank()) {
            return null;
        }
        // The harness prints the result JSON as its LAST stdout line; earlier
        // lines (if any) are ignored.
        String[] lines = stdout.strip().split("\n");
        String lastLine = lines[lines.length - 1].strip();
        try {
            JsonNode node = objectMapper.readTree(lastLine);
            return node.isObject() ? node : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Strips ANSI escapes and non-printable control characters (keeps \n\t). */
    static String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("\u001B\\[[0-9;]*[A-Za-z]", "")
                .replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]", "");
    }

    static String truncate(String message) {
        if (message == null) {
            return null;
        }
        String stripped = message.strip();
        if (stripped.length() <= MAX_MESSAGE_LENGTH) {
            return stripped.isEmpty() ? null : stripped;
        }
        return stripped.substring(0, MAX_MESSAGE_LENGTH) + "...";
    }

    static String firstLine(String stderr) {
        if (stderr == null) {
            return null;
        }
        String[] lines = stderr.strip().split("\n");
        for (String line : lines) {
            if (!line.isBlank()) {
                return line.strip();
            }
        }
        return null;
    }
}
