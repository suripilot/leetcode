package com.leetcode150.rbac.internal.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.leetcode150.rbac.internal.RoleAssignmentNotFoundException;
import com.leetcode150.rbac.internal.UnknownRoleException;

@RestControllerAdvice
public class RbacExceptionHandler {

    @ExceptionHandler(UnknownRoleException.class)
    public ProblemDetail handleUnknownRole(UnknownRoleException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(RoleAssignmentNotFoundException.class)
    public ProblemDetail handleAssignmentNotFound(RoleAssignmentNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }
}