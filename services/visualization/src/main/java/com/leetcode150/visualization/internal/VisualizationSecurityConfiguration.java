package com.leetcode150.visualization.internal;

import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * Method security for the visualization endpoints (brief P3, D7 — the HTTP
 * filter chain itself is inherited from common-web's AcademySecurityConfiguration).
 */
@Configuration
@EnableMethodSecurity
public class VisualizationSecurityConfiguration {
}