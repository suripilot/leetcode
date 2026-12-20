package com.leetcode150.learning.internal.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.leetcode150.learning.internal.JudgingContentNotAvailableException;
import com.leetcode150.learning.internal.ProblemNotFoundException;

import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
public class LearningExceptionHandler {

    @ExceptionHandler(ProblemNotFoundException.class)
    public ProblemDetail handleProblemNotFound(ProblemNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(JudgingContentNotAvailableException.class)
    public ProblemDetail handleJudgingContentNotAvailable(JudgingContentNotAvailableException ex) {
        // Internal judging endpoint only (brief P4, decision D4): unknown
        // problem or no PUBLISHED content → 404. Additive — the public
        // catalog's ProblemNotFoundException flow is untouched.
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
        // Bean Validation on controller inputs (brief P3: validated inputs) —
        // the @Validated proxy path surfaces violations as this exception;
        // malformed requests must answer 400, never 500.
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "request validation failed: " + ex.getMessage());
    }
}