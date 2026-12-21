package com.krikbuzz.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SlidingWindowRateLimiterTest {

    @Test
    void allowsFiveThenRejectsSixthWithRetryAfter() {
        InMemorySlidingWindowRateLimiter limiter = new InMemorySlidingWindowRateLimiter();
        for (int i = 0; i < 5; i++) {
            var res = limiter.tryAcquire("chat:demo:user1", 5, 10);
            assertTrue(res.allowed(), "Message " + (i + 1) + " should be allowed");
        }
        var sixth = limiter.tryAcquire("chat:demo:user1", 5, 10);
        assertFalse(sixth.allowed(), "6th message in 10s must be rejected");
        assertTrue(sixth.retryAfterSeconds() >= 1);

        // Separate user or match is unaffected
        assertTrue(limiter.tryAcquire("chat:demo:user2", 5, 10).allowed());
    }
}
