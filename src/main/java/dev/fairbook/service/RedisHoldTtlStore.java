package dev.fairbook.service;

import java.time.Duration;

import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class RedisHoldTtlStore implements HoldTtlStore {

    private static final String KEY_PREFIX = "fairbook:hold:";

    private final StringRedisTemplate redis;

    public RedisHoldTtlStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void track(String holdId, Duration ttl) {
        redis.opsForValue().set(KEY_PREFIX + holdId, "HELD", ttl);
    }

    @Override
    public void clear(String holdId) {
        redis.delete(KEY_PREFIX + holdId);
    }
}
