package com.leetcode150.execution.internal;

import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * Method security for the execution endpoints (brief P4, decision D2 — the
 * HTTP filter chain itself is inherited from common-web's
 * AcademySecurityConfiguration).
 */
@Configuration
@EnableMethodSecurity
public class ExecutionSecurityConfiguration {
}
