package com.leetcode150.rbac.internal;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceTokenFilterTest {

    private static final String INTERNAL_PATH = "/internal/v1/users/" + java.util.UUID.randomUUID() + "/roles";
    private static final String ADMIN_PATH = "/api/v1/admin/rbac/roles";

    private final ServiceTokenFilter filter = new ServiceTokenFilter("dev-service-token");

    @Test
    void nonInternalPathPassesWithoutToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", ADMIN_PATH);
        request.setRequestURI(ADMIN_PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void internalPathWithoutTokenIsUnauthorized() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", INTERNAL_PATH);
        request.setRequestURI(INTERNAL_PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNull(chain.getRequest());
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().contains("application/problem+json"));
        assertTrue(response.getContentAsString().contains("X-Service-Token"));
    }

    @Test
    void internalPathWithWrongTokenIsUnauthorized() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", INTERNAL_PATH);
        request.setRequestURI(INTERNAL_PATH);
        request.addHeader(ServiceTokenFilter.HEADER, "wrong-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNull(chain.getRequest());
        assertEquals(401, response.getStatus());
    }

    @Test
    void internalPathWithCorrectTokenPasses() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", INTERNAL_PATH);
        request.setRequestURI(INTERNAL_PATH);
        request.addHeader(ServiceTokenFilter.HEADER, "dev-service-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void blankExpectedTokenFailsClosed() throws Exception {
        ServiceTokenFilter unconfigured = new ServiceTokenFilter("");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", INTERNAL_PATH);
        request.setRequestURI(INTERNAL_PATH);
        request.addHeader(ServiceTokenFilter.HEADER, "dev-service-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        unconfigured.doFilter(request, response, chain);

        assertNull(chain.getRequest());
        assertEquals(401, response.getStatus());
    }

    @Test
    void blankPresentedTokenIsUnauthorized() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", INTERNAL_PATH);
        request.setRequestURI(INTERNAL_PATH);
        request.addHeader(ServiceTokenFilter.HEADER, "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNull(chain.getRequest());
        assertEquals(401, response.getStatus());
    }
}