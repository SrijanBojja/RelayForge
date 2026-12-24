package com.relayforge.api.service;

import com.relayforge.api.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisRateLimiterTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    private final Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(1_700_000_100L), ZoneOffset.UTC);

    @Test
    void allowsRequestWithinLimitAndUsesExpectedWindowKey() {
        RedisRateLimiter rateLimiter = new RedisRateLimiter(redisTemplate, 60, fixedClock);
        long expectedWindow = 1_700_000_100L / 60L;
        String expectedKey = "relayforge:ratelimit:tenant-1:" + expectedWindow;

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of(expectedKey)), eq("60")))
                .thenReturn(List.of(1L, 60L));

        assertThatCode(() -> rateLimiter.checkLimit("  tenant-1  "))
                .doesNotThrowAnyException();

        verify(redisTemplate).execute(any(RedisScript.class), eq(List.of(expectedKey)), eq("60"));
    }

    @Test
    void allowsRequestExactlyAtLimit() {
        RedisRateLimiter rateLimiter = new RedisRateLimiter(redisTemplate, 60, fixedClock);
        long expectedWindow = 1_700_000_100L / 60L;
        String expectedKey = "relayforge:ratelimit:tenant-1:" + expectedWindow;

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of(expectedKey)), eq("60")))
                .thenReturn(List.of(60L, 42L));

        assertThatCode(() -> rateLimiter.checkLimit("tenant-1"))
                .doesNotThrowAnyException();
    }

    @Test
    void throwsRateLimitExceededWhenCountExceedsLimit() {
        RedisRateLimiter rateLimiter = new RedisRateLimiter(redisTemplate, 60, fixedClock);
        long expectedWindow = 1_700_000_100L / 60L;
        String expectedKey = "relayforge:ratelimit:tenant-1:" + expectedWindow;

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of(expectedKey)), eq("60")))
                .thenReturn(List.of(61L, 27L));

        assertThatThrownBy(() -> rateLimiter.checkLimit("tenant-1"))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(ex -> {
                    RateLimitExceededException rateEx = (RateLimitExceededException) ex;
                    assertThat(rateEx.getTenantId()).isEqualTo("tenant-1");
                    assertThat(rateEx.getLimit()).isEqualTo(60);
                    assertThat(rateEx.getRetryAfterSeconds()).isEqualTo(27L);
                });
    }

    @Test
    void fallsBackToWindowSecondsWhenTtlIsNegative() {
        RedisRateLimiter rateLimiter = new RedisRateLimiter(redisTemplate, 5, fixedClock);
        long expectedWindow = 1_700_000_100L / 60L;
        String expectedKey = "relayforge:ratelimit:tenant-1:" + expectedWindow;

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of(expectedKey)), eq("60")))
                .thenReturn(List.of(6L, -1L));

        assertThatThrownBy(() -> rateLimiter.checkLimit("tenant-1"))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(ex -> assertThat(((RateLimitExceededException) ex).getRetryAfterSeconds()).isEqualTo(60L));
    }
}
