package com.leetcode150.execution.internal;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.leetcode150.common.web.CorrelationIdClientHttpRequestInterceptor;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;

/**
 * Execution → learning internal judging client (brief P4, decision D4):
 * the {@code UserRoleClient} template exactly — constructor-injected
 * {@link RestClient} with explicit timeouts (2s connect / 3s read), the
 * common-web correlation-id interceptor (X-Correlation-Id outbound),
 * optional {@code X-Service-Token}, resilience4j circuit breaker, and
 * fail-closed behaviour.
 */
@Component
public class LearningJudgingClient {

    private static final Logger log = LoggerFactory.getLogger(LearningJudgingClient.class);

    private final RestClient restClient;
    private final CircuitBreaker circuitBreaker;

    public LearningJudgingClient(
            @Value("${leetcode150.services.learning.base-url:http://localhost:8083}") String baseUrl,
            @Value("${leetcode150.service.token:}") String serviceToken) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout((int) Duration.ofSeconds(2).toMillis());
        requestFactory.setReadTimeout((int) Duration.ofSeconds(3).toMillis());
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .requestInterceptors(interceptors -> interceptors.add(new CorrelationIdClientHttpRequestInterceptor()));
        if (serviceToken != null && !serviceToken.isBlank()) {
            builder.defaultHeader("X-Service-Token", serviceToken);
        }
        this.restClient = builder.build();
        this.circuitBreaker = CircuitBreaker.of("learningJudgingService", CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(20)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .build());
    }

    public JudgedContent fetchJudgingContent(UUID problemId) {
        return call(() -> restClient.get()
                .uri("/internal/v1/problems/{problemId}/judging", problemId)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JudgedContent.class));
    }

    private <T> T call(Supplier<T> operation) {
        try {
            return CircuitBreaker.decorateSupplier(circuitBreaker, operation).get();
        } catch (Exception e) {
            log.error("learning internal judging API call failed; failing closed", e);
            throw new LearningJudgingClientException("learning is unavailable", e);
        }
    }
}
