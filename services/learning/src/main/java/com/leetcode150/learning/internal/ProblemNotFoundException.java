package com.leetcode150.learning.internal;

public class ProblemNotFoundException extends RuntimeException {

    public ProblemNotFoundException(String slug) {
        super("problem not found: " + slug);
    }
}