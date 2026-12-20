package com.leetcode150.execution.internal.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.leetcode150.execution.internal.ProblemNotJudgableException;
import com.leetcode150.execution.internal.SubmissionNotFoundException;

import jakarta.validation.ConstraintViolationException;
import org.springframework.web.bind.MethodArgumentNotValidException;

/**
 * RFC 7807 problem+json errors for the execution API (brief P4, decision
 * D2): 400 validation / malformed input, 404 foreign/unknown id, 422
 * judging content unavailable (fail-closed, no internal detail leaks).
 */
@RestControllerAdvice
public class ExecutionExceptionHandler {

    @ExceptionHandler(SubmissionNotFoundException.class)
    public ProblemDetail handleSubmissionNotFound(SubmissionNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(ProblemNotJudgableException.class)
    public ProblemDetail handleProblemNotJudgable(ProblemNotJudgableException ex) {
        // Deliberately generic: the cause (learning 404/timeout/circuit
        // state) must not leak into the response (brief P4, decision D2).
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleBodyValidation(MethodArgumentNotValidException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "request validation failed: " + ex.getMessage());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
        // Bean Validation on controller inputs (the @Validated proxy path
        // surfaces violations as this exception); malformed requests must
        // answer 400, never 500.
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "request validation failed: " + ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "malformed request parameter: " + ex.getName());
    }
}
