package com.leetcode150.identity.internal.rbac;

import java.time.Duration;
import java.util.Map;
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

@Component
public class UserRoleClient {

    private static final Logger log = LoggerFactory.getLogger(UserRoleClient.class);

    private final RestClient restClient;
    private final CircuitBreaker circuitBreaker;

    public UserRoleClient(
            @Value("${leetcode150.services.user-rbac.base-url:http://localhost:8082}") String baseUrl,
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
        this.circuitBreaker = CircuitBreaker.of("userRoleService", CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(20)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .build());
    }

    public UserRoleSnapshot fetchRoles(UUID userId) {
        return call(() -> restClient.get()
                .uri("/internal/v1/users/{userId}/roles", userId)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(UserRoleSnapshot.class));
    }

    public void assignDefaultRole(UUID userId) {
        assignRole(userId, null);
    }

    public void assignRole(UUID userId, String roleName) {
        call(() -> {
            restClient.post()
                    .uri("/internal/v1/users/{userId}/roles", userId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(roleName == null ? Map.of() : Map.of("role", roleName))
                    .retrieve()
                    .toBodilessEntity();
            return null;
        });
    }

    private <T> T call(Supplier<T> operation) {
        try {
            return CircuitBreaker.decorateSupplier(circuitBreaker, operation).get();
        } catch (Exception e) {
            log.error("user-rbac internal API call failed; failing closed", e);
            throw new UserRoleClientException("user-rbac is unavailable", e);
        }
    }
}