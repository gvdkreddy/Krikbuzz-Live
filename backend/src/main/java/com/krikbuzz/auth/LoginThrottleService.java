package com.krikbuzz.auth;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Throttles repeated failed logins per (normalized email, client IP) so normal
 * multi-user test traffic originating from the same IP is never blocked.
 */
@Service
public class LoginThrottleService {
    static final int MAX_FAILED_ATTEMPTS = 10;
    static final long WINDOW_SECONDS = 300;

    private final ConcurrentHashMap<String, Deque<Long>> failures = new ConcurrentHashMap<>();

    public boolean isBlocked(String email, String ip) {
        String key = buildKey(email, ip);
        Deque<Long> deque = failures.get(key);
        if (deque == null) {
            return false;
        }
        long cutoff = Instant.now().getEpochSecond() - WINDOW_SECONDS;
        synchronized (deque) {
            prune(deque, cutoff);
            return deque.size() >= MAX_FAILED_ATTEMPTS;
        }
    }

    public void recordFailure(String email, String ip) {
        String key = buildKey(email, ip);
        long now = Instant.now().getEpochSecond();
        long cutoff = now - WINDOW_SECONDS;
        Deque<Long> deque = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            prune(deque, cutoff);
            deque.addLast(now);
        }
        // Keep map bounded in long-running processes
        if (failures.size() > 10_000) {
            failures.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    prune(e.getValue(), cutoff);
                    return e.getValue().isEmpty();
                }
            });
        }
    }

    public void clear(String email, String ip) {
        failures.remove(buildKey(email, ip));
    }

    public long retryAfterSeconds() {
        return 60;
    }

    private void prune(Deque<Long> deque, long cutoff) {
        while (!deque.isEmpty() && deque.peekFirst() < cutoff) {
            deque.pollFirst();
        }
    }

    private String buildKey(String email, String ip) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase();
        String safeIp = ip == null ? "unknown" : ip.trim();
        return normalizedEmail + "|" + safeIp;
    }
}
