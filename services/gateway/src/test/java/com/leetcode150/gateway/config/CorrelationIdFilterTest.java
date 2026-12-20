package com.leetcode150.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Regression for F18 (revision 5): the response X-Correlation-Id must be
 * written before commit; the old post-commit .then() hook threw
 * UnsupportedOperationException on ReadOnlyHttpHeaders.
 */
class CorrelationIdFilterTest {

    @Test
    void setsResponseCorrelationIdBeforeCommitWithoutError() {
        CorrelationIdFilter filter = new CorrelationIdFilter();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/test").header(CorrelationIdFilter.HEADER, "cid-test").build());
        ServerWebExchange[] forwarded = new ServerWebExchange[1];

        filter.filter(exchange, ex -> {
            forwarded[0] = ex;
            return Mono.empty();
        }).block();
        exchange.getResponse().setComplete().block();

        assertEquals("cid-test", forwarded[0].getRequest().getHeaders().getFirst(CorrelationIdFilter.HEADER));
        assertEquals("cid-test", exchange.getResponse().getHeaders().getFirst(CorrelationIdFilter.HEADER));
    }
}
