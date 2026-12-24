package com.relayforge.api.service;

import com.relayforge.api.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;

@Service
public class RedisRateLimiter {

    public static final long WINDOW_SECONDS = 60L;
    private static final String KEY_PREFIX = "relayforge:ratelimit:";

    private static final DefaultRedisScript<List> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>(
            """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            end
            local ttl = redis.call('TTL', KEYS[1])
            return {current, ttl}
            """,
            List.class
    );

    private final StringRedisTemplate redisTemplate;
    private final int requestsPerMinute;
    private final Clock clock;

    @Autowired
    public RedisRateLimiter(
            StringRedisTemplate redisTemplate,
            @Value("${relayforge.rate-limit.requests-per-minute:60}") int requestsPerMinute
    ) {
        this(redisTemplate, requestsPerMinute, Clock.systemUTC());
    }

    RedisRateLimiter(StringRedisTemplate redisTemplate, int requestsPerMinute, Clock clock) {
        this.redisTemplate = redisTemplate;
        this.requestsPerMinute = requestsPerMinute;
        this.clock = clock;
    }

    public void checkLimit(String tenantId) {
        if (requestsPerMinute <= 0) {
            return;
        }

        String normalizedTenant = tenantId.trim();
        long window = clock.instant().getEpochSecond() / WINDOW_SECONDS;
        String key = KEY_PREFIX + normalizedTenant + ":" + window;

        @SuppressWarnings("unchecked")
        List<Object> result = redisTemplate.execute(
                RATE_LIMIT_SCRIPT,
                List.of(key),
                String.valueOf(WINDOW_SECONDS)
        );

        if (result == null || result.isEmpty()) {
            throw new IllegalStateException("Redis rate limit script returned empty result");
        }

        long currentCount = ((Number) result.get(0)).longValue();
        long ttl = result.size() > 1 && result.get(1) instanceof Number n ? n.longValue() : WINDOW_SECONDS;

        if (currentCount > requestsPerMinute) {
            long retryAfter = ttl > 0 ? ttl : WINDOW_SECONDS;
            throw new RateLimitExceededException(normalizedTenant, requestsPerMinute, retryAfter);
        }
    }
}
