package com.krikbuzz.common;

import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Atomic Redis sliding-window rate limiter implemented via Lua script on a sorted set.
 * Shared across all app instances.
 */
@Component
@Profile("redis")
public class RedisSlidingWindowRateLimiter implements SlidingWindowRateLimiter {
    private static final String LUA_SCRIPT = """
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local window = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])
            local member = ARGV[4]
            local cutoff = now - window

            redis.call('ZREMRANGEBYSCORE', key, '-inf', cutoff)
            local count = redis.call('ZCARD', key)
            if count >= limit then
                local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
                local retryMs = window
                if oldest[2] ~= nil then
                    retryMs = (tonumber(oldest[2]) + window) - now
                end
                if retryMs < 1000 then retryMs = 1000 end
                return {0, math.ceil(retryMs / 1000), 0}
            end
            redis.call('ZADD', key, now, member)
            redis.call('PEXPIRE', key, window)
            return {1, 0, limit - count - 1}
            """;

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<List> script;

    public RedisSlidingWindowRateLimiter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.script = new DefaultRedisScript<>();
        this.script.setScriptText(LUA_SCRIPT);
        this.script.setResultType(List.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public RateLimitResult tryAcquire(String key, int maxRequests, long windowSeconds) {
        long nowMs = System.currentTimeMillis();
        long windowMs = windowSeconds * 1000L;
        String member = nowMs + ":" + UUID.randomUUID();
        List<Long> res = redisTemplate.execute(
                script,
                List.of("krikbuzz:rl:" + key),
                String.valueOf(nowMs),
                String.valueOf(windowMs),
                String.valueOf(maxRequests),
                member
        );
        if (res == null || res.size() < 3) {
            return RateLimitResult.permit(maxRequests - 1);
        }
        boolean allowed = res.get(0) == 1L;
        long retryAfter = res.get(1);
        int remaining = res.get(2).intValue();
        return allowed ? RateLimitResult.permit(remaining) : RateLimitResult.deny(retryAfter);
    }
}
