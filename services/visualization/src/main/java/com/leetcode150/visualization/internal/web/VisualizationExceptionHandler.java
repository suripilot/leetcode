package com.leetcode150.visualization.internal.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.leetcode150.visualization.internal.StepSchemaException;
import com.leetcode150.visualization.internal.VisualizationNotFoundException;

@RestControllerAdvice
public class VisualizationExceptionHandler {

    @ExceptionHandler(VisualizationNotFoundException.class)
    public ProblemDetail handleNotFound(VisualizationNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(StepSchemaException.class)
    public ProblemDetail handleSchemaFailure(StepSchemaException ex) {
        // Stored content failing validation is a server-side content defect —
        // the client gets a generic 500; the cause stays in the server logs.
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "stored visualization content failed schema validation");
    }
}