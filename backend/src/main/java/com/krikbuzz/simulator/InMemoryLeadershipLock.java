package com.krikbuzz.simulator;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@Profile("!redis")
public class InMemoryLeadershipLock implements LeadershipLock {
    @Override
    public Lease acquireOrRenew(String name, Duration ttl) {
        return new Lease(true, 1L);
    }

    @Override
    public void release(String name) {
        // single-instance no-op
    }
}
