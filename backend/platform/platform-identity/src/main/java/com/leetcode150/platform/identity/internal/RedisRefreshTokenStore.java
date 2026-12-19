package com.leetcode150.platform.identity.internal;

import java.time.Duration;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisRefreshTokenStore {

    private static final String KEY_PREFIX = "auth:refresh:";

    private final StringRedisTemplate redis;

    RedisRefreshTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void store(String tokenHash, UUID userId, Duration ttl) {
        redis.opsForValue().set(KEY_PREFIX + tokenHash, userId.toString(), ttl);
    }

    public boolean isActive(String tokenHash) {
        return Boolean.TRUE.equals(redis.hasKey(KEY_PREFIX + tokenHash));
    }

    public void revoke(String tokenHash) {
        redis.delete(KEY_PREFIX + tokenHash);
    }
}