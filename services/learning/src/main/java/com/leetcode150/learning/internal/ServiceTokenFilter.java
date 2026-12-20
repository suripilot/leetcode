package com.leetcode150.learning.internal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Guards learning's {@code /internal/} endpoints (brief P4, decision D4) —
 * a verbatim copy of the user-rbac {@code ServiceTokenFilter} pattern: every
 * request under {@code /internal/} must present the shared {@code
 * X-Service-Token}; a missing/blank/wrong token is rejected with 401
 * problem+json before the request reaches any controller. The permit-path
 * ({@code /internal/v1/**}) comes from {@code config-repo/learning.yaml} and
 * is bound by common-web's {@code AcademySecurityConfiguration}.
 */
@Component
public class ServiceTokenFilter extends OncePerRequestFilter {

    static final String INTERNAL_PREFIX = "/internal/";
    static final String HEADER = "X-Service-Token";

    private final String expectedToken;

    ServiceTokenFilter(@Value("${leetcode150.service.token:}") String expectedToken) {
        this.expectedToken = expectedToken;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!request.getRequestURI().startsWith(INTERNAL_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        String presented = request.getHeader(HEADER);
        if (!matches(presented)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/problem+json");
            response.getWriter().write("""
                    {"type":"about:blank","title":"Unauthorized","status":401,\
                    "detail":"A valid X-Service-Token header is required"}""");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean matches(String presented) {
        if (expectedToken == null || expectedToken.isBlank() || presented == null || presented.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                presented.getBytes(StandardCharsets.UTF_8),
                expectedToken.getBytes(StandardCharsets.UTF_8));
    }
}
