package com.krikbuzz.realtime;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Single-instance in-memory event bus (active whenever "redis" profile is not enabled).
 */
@Component
@Profile("!redis")
public class InMemoryMatchEventBus implements MatchEventBus {
    private final WebSocketHub hub;

    public InMemoryMatchEventBus(WebSocketHub hub) {
        this.hub = hub;
    }

    @Override
    public void publish(String matchId, String eventType, Long ballSeq, String payloadJson) {
        if ("ball".equals(eventType) && ballSeq != null) {
            hub.broadcastBall(matchId, ballSeq, payloadJson);
        } else if ("*".equals(matchId)) {
            hub.broadcastToAllRooms(payloadJson);
        } else {
            hub.broadcastEvent(matchId, payloadJson);
        }
    }
}
