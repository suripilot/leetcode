package com.leetcode150.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

class CorrelationIdClientHttpRequestInterceptorTest {

    private final CorrelationIdClientHttpRequestInterceptor interceptor =
            new CorrelationIdClientHttpRequestInterceptor();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void addsCorrelationIdFromMdcWhenHeaderAbsent() throws IOException {
        MDC.put(CorrelationIds.MDC_KEY, "corr-123");
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, "/internal/v1/users/u/roles");

        execute(request);

        assertThat(request.getHeaders().getFirst(CorrelationIds.HEADER)).isEqualTo("corr-123");
    }

    @Test
    void keepsExistingCorrelationHeader() throws IOException {
        MDC.put(CorrelationIds.MDC_KEY, "corr-mdc");
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, "/x");
        request.getHeaders().set(CorrelationIds.HEADER, "corr-inbound");

        execute(request);

        assertThat(request.getHeaders().getFirst(CorrelationIds.HEADER)).isEqualTo("corr-inbound");
    }

    @Test
    void omitsHeaderWhenMdcEmpty() throws IOException {
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, "/x");

        execute(request);

        assertThat(request.getHeaders().getFirst(CorrelationIds.HEADER)).isNull();
    }

    private void execute(MockClientHttpRequest request) throws IOException {
        AtomicReference<ClientHttpResponse> response = new AtomicReference<>();
        interceptor.intercept(request, new byte[0], (req, body) -> {
            ClientHttpResponse mocked = new MockClientHttpResponse(new byte[0], 200);
            response.set(mocked);
            return mocked;
        });
        assertThat(response.get()).isNotNull();
    }
}