package com.leetcode150.learning.internal;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leetcode150.learning.internal.web.JudgingContentResponse;
import com.leetcode150.learning.internal.web.JudgingTestCaseResponse;

/**
 * Serves the judging content for the execution service (brief P4, decision
 * D4): the problem identity, the entry-method name, and ALL test cases with
 * the hidden flag intact. This is deliberately NOT routed through
 * {@link HiddenTestCaseStripper} — the worker needs the hidden cases to judge
 * SUBMIT-mode submissions; containment is enforced downstream (the execution
 * API never returns hidden data, decision D6). The endpoint is guarded by
 * {@code X-Service-Token} and is not reachable through the gateway.
 */
@Service
public class JudgingService {

    // Request-scoped INFO line: the ECS console layout stamps it with the MDC
    // correlationId/traceId (common-web) — P2.5/P3 precedent.
    private static final Logger log = LoggerFactory.getLogger(JudgingService.class);

    private final ProblemRepository problemRepository;
    private final ProblemContentRepository problemContentRepository;

    public JudgingService(ProblemRepository problemRepository,
            ProblemContentRepository problemContentRepository) {
        this.problemRepository = problemRepository;
        this.problemContentRepository = problemContentRepository;
    }

    @Transactional(readOnly = true)
    public JudgingContentResponse judging(UUID problemId) {
        ProblemEntity problem = problemRepository.findById(problemId)
                .orElseThrow(() -> new JudgingContentNotAvailableException(
                        "no judging content for problem: " + problemId));
        ProblemContentEntity content = problemContentRepository
                .findByProblemIdAndStatus(problemId, ContentStatus.PUBLISHED)
                .orElseThrow(() -> new JudgingContentNotAvailableException(
                        "no published judging content for problem: " + problemId));

        List<JudgingTestCaseResponse> testCases = content.getTestCases().stream()
                .map(JudgingService::toTestCase)
                .toList();
        String entryMethod = toEntryMethod(problem.getSlug());

        log.info("Served judging content problemId={} entryMethod={} caseCount={}",
                problemId, entryMethod, testCases.size());

        return new JudgingContentResponse(problem.getId(), problem.getSlug(), entryMethod, testCases);
    }

    private static JudgingTestCaseResponse toTestCase(Map<String, Object> raw) {
        return new JudgingTestCaseResponse(
                (String) raw.get("id"),
                raw.get("input"),
                raw.get("expectedOutput"),
                raw.get("hidden") instanceof Boolean hidden ? hidden : null);
    }

    /**
     * camelCase of a kebab-case slug: {@code two-sum} → {@code twoSum},
     * {@code merge-sorted-array} → {@code mergeSortedArray}. The seed catalog
     * uses lowercase kebab-case slugs; each segment is normalised to lowercase
     * before re-casing so the result is deterministic.
     */
    static String toEntryMethod(String slug) {
        String[] segments = slug.split("-");
        StringBuilder builder = new StringBuilder(segments[0].toLowerCase(Locale.ROOT));
        for (int i = 1; i < segments.length; i++) {
            String segment = segments[i].toLowerCase(Locale.ROOT);
            if (!segment.isEmpty()) {
                builder.append(Character.toUpperCase(segment.charAt(0))).append(segment.substring(1));
            }
        }
        return builder.toString();
    }
}
