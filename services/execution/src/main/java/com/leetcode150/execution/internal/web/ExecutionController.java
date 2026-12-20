package com.leetcode150.execution.internal.web;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.common.web.CurrentUser;
import com.leetcode150.common.web.CurrentUserPrincipal;
import com.leetcode150.execution.api.PageResponse;
import com.leetcode150.execution.api.SubmissionAcceptedResponse;
import com.leetcode150.execution.api.SubmissionRequest;
import com.leetcode150.execution.api.SubmissionResultResponse;
import com.leetcode150.execution.api.VisibleTestResult;
import com.leetcode150.execution.internal.ExecutionService;
import com.leetcode150.execution.internal.Submission;
import com.leetcode150.execution.internal.SubmissionMode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Brief P4, decision D2: JWT-secured submission/execution API. Identities
 * come from the common-web {@code @CurrentUser} principal; every endpoint
 * carries an explicit {@code @PreAuthorize} authority.
 */
@RestController
@Validated
public class ExecutionController {

    // Request-scoped INFO line: the ECS console layout stamps it with the MDC
    // correlationId/traceId (common-web TracingMdcFilter) — P2.5/P3 precedent.
    private static final Logger log = LoggerFactory.getLogger(ExecutionController.class);

    private final ExecutionService executionService;

    public ExecutionController(ExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/api/v1/submissions")
    @PreAuthorize("hasAuthority('SOLUTION_SUBMIT')")
    public ResponseEntity<SubmissionAcceptedResponse> submit(
            @CurrentUser CurrentUserPrincipal user,
            @Valid @RequestBody SubmissionRequest request) {
        Submission submission = executionService.enqueue(user.userId(), request.problemId(),
                SubmissionMode.SUBMIT, request.language(), request.code());
        log.info("Enqueued submission id={} problemId={} mode=SUBMIT", submission.getId(), request.problemId());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new SubmissionAcceptedResponse(submission.getId(), submission.getStatus().name()));
    }

    @PostMapping("/api/v1/executions")
    @PreAuthorize("hasAuthority('SOLUTION_EXECUTE')")
    public ResponseEntity<SubmissionAcceptedResponse> execute(
            @CurrentUser CurrentUserPrincipal user,
            @Valid @RequestBody SubmissionRequest request) {
        Submission submission = executionService.enqueue(user.userId(), request.problemId(),
                SubmissionMode.RUN, request.language(), request.code());
        log.info("Enqueued execution id={} problemId={} mode=RUN", submission.getId(), request.problemId());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new SubmissionAcceptedResponse(submission.getId(), submission.getStatus().name()));
    }

    @GetMapping("/api/v1/submissions/{id}")
    @PreAuthorize("hasAuthority('SOLUTION_SUBMIT')")
    public SubmissionResultResponse submissionResult(
            @CurrentUser CurrentUserPrincipal user,
            @PathVariable("id") UUID id) {
        return toResult(executionService.getForUser(id, user.userId()));
    }

    @GetMapping("/api/v1/executions/{id}")
    @PreAuthorize("hasAuthority('SOLUTION_EXECUTE')")
    public SubmissionResultResponse executionResult(
            @CurrentUser CurrentUserPrincipal user,
            @PathVariable("id") UUID id) {
        return toResult(executionService.getForUser(id, user.userId()));
    }

    @GetMapping("/api/v1/submissions")
    @PreAuthorize("hasAuthority('SOLUTION_SUBMIT')")
    public PageResponse<SubmissionResultResponse> listSubmissions(
            @CurrentUser CurrentUserPrincipal user,
            @RequestParam(name = "problemId", required = false) UUID problemId,
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Submission> result = executionService.listForUser(user.userId(), problemId, pageable);
        return new PageResponse<>(result.getContent().stream().map(ExecutionController::toResult).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    private static SubmissionResultResponse toResult(Submission submission) {
        List<VisibleTestResult> visibleTests = submission.getVisibleResults() == null
                ? null
                : submission.getVisibleResults().stream()
                        .map(ExecutionController::toVisibleTest)
                        .toList();
        Long executionTimeMs = null;
        if (submission.getStartedAt() != null && submission.getCompletedAt() != null) {
            executionTimeMs = Duration.between(submission.getStartedAt(), submission.getCompletedAt()).toMillis();
        }
        return new SubmissionResultResponse(
                submission.getId(),
                submission.getProblemId(),
                submission.getLanguage(),
                submission.getMode().name(),
                submission.getStatus().name(),
                submission.getVerdict(),
                visibleTests,
                submission.getMessage(),
                executionTimeMs,
                submission.getCreatedAt(),
                submission.getCompletedAt());
    }

    @SuppressWarnings("unchecked")
    private static VisibleTestResult toVisibleTest(Map<String, Object> row) {
        return new VisibleTestResult(
                (String) row.get("id"),
                Boolean.TRUE.equals(row.get("passed")),
                row.get("actualOutput"),
                row.get("expectedOutput"));
    }
}
