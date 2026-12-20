package com.leetcode150.execution.internal;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leetcode150.common.web.CorrelationIds;

/**
 * Submission lifecycle on the API side (brief P4, decision D2): enqueue,
 * owner-scoped reads, own-submissions listing. The API never touches the
 * Docker client — judging happens in the worker profile (decision D3).
 */
@Service
public class ExecutionService {

    private final SubmissionRepository submissionRepository;
    private final LearningJudgingClient judgingClient;

    public ExecutionService(SubmissionRepository submissionRepository,
            LearningJudgingClient judgingClient) {
        this.submissionRepository = submissionRepository;
        this.judgingClient = judgingClient;
    }

    /**
     * Enqueue path (brief P4, decision D2): a fail-closed pre-check confirms
     * the problem has PUBLISHED judging content before the row is queued —
     * a missing/unreachable content source answers 422 instead of queueing a
     * doomed submission. The worker re-fetches the content at judge time
     * (decision D3), so this check never replaces the worker's fetch.
     */
    public Submission enqueue(UUID userId, UUID problemId, SubmissionMode mode, String language, String code) {
        try {
            judgingClient.fetchJudgingContent(problemId);
        } catch (LearningJudgingClientException e) {
            throw new ProblemNotJudgableException(e);
        }
        // The inbound CorrelationIdFilter always stamps an id into the MDC;
        // the worker later stamps the same id into logs and the event payload
        // (brief P4, decision D3 step 3).
        String correlationId = MDC.get(CorrelationIds.MDC_KEY);
        Submission submission = new Submission(UUID.randomUUID(), userId, problemId, mode,
                language.toLowerCase(Locale.ROOT), code, correlationId);
        return submissionRepository.save(submission);
    }

    @Transactional(readOnly = true)
    public Submission getForUser(UUID submissionId, UUID userId) {
        Optional<Submission> submission = submissionRepository.findByIdAndUserId(submissionId, userId);
        return submission.orElseThrow(() -> new SubmissionNotFoundException(submissionId));
    }

    @Transactional(readOnly = true)
    public Page<Submission> listForUser(UUID userId, UUID problemId, Pageable pageable) {
        if (problemId != null) {
            return submissionRepository.findByUserIdAndProblemIdOrderByCreatedAtDescIdDesc(userId, problemId,
                    pageable);
        }
        return submissionRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId, pageable);
    }
}
