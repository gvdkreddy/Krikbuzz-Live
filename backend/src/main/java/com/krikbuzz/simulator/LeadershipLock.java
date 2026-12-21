package com.krikbuzz.simulator;

import java.time.Duration;

/**
 * Coordinates single-leader execution of the live ball simulator across app instances.
 * Default profile is always leader; "redis" profile uses an expiring lease with fencing tokens.
 */
public interface LeadershipLock {
    Lease acquireOrRenew(String name, Duration ttl);

    void release(String name);

    record Lease(boolean leader, long fencingToken) {
        public static Lease follower() {
            return new Lease(false, 0L);
        }
    }
}
