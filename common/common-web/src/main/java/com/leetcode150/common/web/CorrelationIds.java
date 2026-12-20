package com.leetcode150.common.web;

public final class CorrelationIds {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    public static final String SPAN_ATTRIBUTE = "correlation.id";

    private CorrelationIds() {
    }
}