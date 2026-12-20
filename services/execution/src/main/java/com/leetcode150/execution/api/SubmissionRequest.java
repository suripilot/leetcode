package com.leetcode150.execution.api;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Brief P4, decision D2: body of POST /api/v1/submissions and
 * POST /api/v1/executions. The only supported language in P4 is Java
 * (case-insensitive; anything else is a 400 via Bean Validation).
 */
public record SubmissionRequest(
        @NotNull(message = "problemId is required")
        UUID problemId,

        @NotBlank(message = "language is required")
        @Pattern(regexp = "(?i)java", message = "language must be java")
        String language,

        @NotBlank(message = "code must not be blank")
        @Size(max = 65536, message = "code must be at most 65536 characters")
        String code) {
}
