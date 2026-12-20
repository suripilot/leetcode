package com.leetcode150.execution.internal.worker;

import java.util.List;

import com.leetcode150.execution.internal.SubmissionMode;

/**
 * Everything the sandbox runner needs for one judging run (brief P4, decision
 * D5). {@code visibleCases} always goes to {@code /work/tests-visible.json};
 * {@code hiddenCases} is written to {@code /work/tests-hidden.json} only in
 * SUBMIT mode (empty for RUN — decision D6: RUN never requests hidden cases).
 */
public record SandboxRequest(
        String code,
        String entryMethod,
        List<SandboxTestCase> visibleCases,
        List<SandboxTestCase> hiddenCases,
        SubmissionMode mode) {

    /** One test case as it appears in the sandbox tests file. */
    public record SandboxTestCase(String id, Object input, Object expectedOutput) {
    }

    public boolean submitMode() {
        return mode == SubmissionMode.SUBMIT;
    }
}
