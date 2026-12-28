package com.leetcode150.progress.internal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * Method security for the progress endpoints (brief P4b, decision D7 — the
 * HTTP filter chain itself is inherited from common-web's
 * AcademySecurityConfiguration) and the {@code leetcode150.progress.*}
 * property binding.
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(ProgressProperties.class)
public class ProgressConfiguration {
}
