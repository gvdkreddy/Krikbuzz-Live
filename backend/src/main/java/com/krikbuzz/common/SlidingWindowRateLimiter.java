package com.krikbuzz.common;

/**
 * Atomic sliding-window rate limiter.
 * Default profile uses synchronized in-memory deques; "redis" profile uses a Lua script.
 */
public interface SlidingWindowRateLimiter {
    RateLimitResult tryAcquire(String key, int maxRequests, long windowSeconds);

    record RateLimitResult(boolean allowed, long retryAfterSeconds, int remaining) {
        public static RateLimitResult permit(int remaining) {
            return new RateLimitResult(true, 0L, remaining);
        }

        public static RateLimitResult deny(long retryAfterSeconds) {
            return new RateLimitResult(false, Math.max(1L, retryAfterSeconds), 0);
        }
    }
}
