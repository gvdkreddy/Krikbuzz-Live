package com.krikbuzz.common;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Profile("!redis")
public class InMemorySlidingWindowRateLimiter implements SlidingWindowRateLimiter {
    private final ConcurrentHashMap<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    @Override
    public RateLimitResult tryAcquire(String key, int maxRequests, long windowSeconds) {
        long nowMs = System.currentTimeMillis();
        long windowMs = windowSeconds * 1000L;
        long cutoffMs = nowMs - windowMs;

        Deque<Long> deque = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && deque.peekFirst() <= cutoffMs) {
                deque.pollFirst();
            }
            if (deque.size() >= maxRequests) {
                long oldest = deque.peekFirst();
                long retryMs = (oldest + windowMs) - nowMs;
                long retrySeconds = Math.max(1L, (long) Math.ceil(retryMs / 1000.0));
                return RateLimitResult.deny(retrySeconds);
            }
            deque.addLast(nowMs);
            int remaining = Math.max(0, maxRequests - deque.size());
            return RateLimitResult.permit(remaining);
        }
    }
}
