package com.leetcode150.learning.internal.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.learning.internal.JudgingService;

/**
 * Internal judging-content endpoint (brief P4, decision D4): the execution
 * service's only source of test cases. Guarded by {@code ServiceTokenFilter}
 * (X-Service-Token) + the {@code /internal/v1/**} permit-path; NOT routed
 * through the gateway (the gateway only routes /api/v1/** and /oauth2/**).
 * No {@code @PreAuthorize} authority: the caller is a service, authenticated
 * by the shared service token, not a user JWT.
 */
@RestController
@RequestMapping("/internal/v1/problems")
public class InternalJudgingController {

    private final JudgingService judgingService;

    public InternalJudgingController(JudgingService judgingService) {
        this.judgingService = judgingService;
    }

    @GetMapping("/{problemId}/judging")
    public JudgingContentResponse judging(@PathVariable("problemId") UUID problemId) {
        return judgingService.judging(problemId);
    }
}
