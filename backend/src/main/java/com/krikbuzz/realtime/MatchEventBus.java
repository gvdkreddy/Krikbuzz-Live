package com.krikbuzz.realtime;

/**
 * Pub/sub abstraction for match events.
 * Default profile uses in-memory dispatch; "redis" profile publishes through Redis pub/sub.
 */
public interface MatchEventBus {
    void publish(String matchId, String eventType, Long ballSeq, String payloadJson);
}
