package com.krikbuzz.realtime;

import com.krikbuzz.match.MatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

/**
 * Native read-only Spring WebSocket handler at /ws?matchId=<id>&since=<seq>.
 * No STOMP or SockJS.
 */
@Component
public class KrikbuzzWebSocketHandler extends TextWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(KrikbuzzWebSocketHandler.class);

    private final WebSocketHub hub;
    private final MatchService matchService;
    private final com.krikbuzz.match.RealMatchPersistenceService realPersistence;
    private final tools.jackson.databind.json.JsonMapper jsonMapper;

    public KrikbuzzWebSocketHandler(
            WebSocketHub hub,
            MatchService matchService,
            com.krikbuzz.match.RealMatchPersistenceService realPersistence,
            tools.jackson.databind.json.JsonMapper jsonMapper
    ) {
        this.hub = hub;
        this.matchService = matchService;
        this.realPersistence = realPersistence;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        URI uri = session.getUri();
        if (uri == null) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        Map<String, String> params = UriComponentsBuilder.fromUri(uri).build().getQueryParams().toSingleValueMap();
        String matchId = params.getOrDefault("matchId", "demo").trim();
        long since = 0L;
        if (params.containsKey("since")) {
            try {
                since = Math.max(0L, Long.parseLong(params.get("since").trim()));
            } catch (NumberFormatException ex) {
                session.close(CloseStatus.BAD_DATA);
                return;
            }
        }
        com.krikbuzz.match.MatchEntity matchEntity;
        try {
            matchEntity = matchService.requireMatch(matchId);
        } catch (Exception ex) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Unknown match"));
            return;
        }

        session.getAttributes().put("matchId", matchId);
        final long finalSince = since;
        if ("REAL".equalsIgnoreCase(matchEntity.getSource())) {
            // Real match: replay persisted score snapshots (never fake balls!), then join live room
            hub.registerAndReplay(session, matchId, finalSince, s -> java.util.List.of());
            var snapshots = realPersistence.getLatestSnapshotsSince(matchId, finalSince);
            for (var snap : snapshots) {
                try {
                    String json = jsonMapper.writeValueAsString(Map.of(
                            "type", "score_update",
                            "source", "REAL",
                            "matchId", matchId,
                            "seq", snap.get("seq"),
                            "state", snap.getOrDefault("state", ""),
                            "status", snap.getOrDefault("status_text", ""),
                            "scoresJson", snap.getOrDefault("scores_json", "[]"),
                            "fetchedAt", String.valueOf(snap.get("fetched_at"))
                    ));
                    session.sendMessage(new TextMessage(json));
                } catch (Exception ignored) {}
            }
            return;
        }
        hub.registerAndReplay(session, matchId, finalSince, s -> matchService.getBallsSince(matchId, s));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // Read-only socket: ignore client frames (respond to minimal client ping text if sent)
        String payload = message.getPayload();
        if ("\"ping\"".equals(payload) || "ping".equals(payload)) {
            try {
                session.sendMessage(new TextMessage("{\"type\":\"pong\"}"));
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("WS transport error for session {}: {}", session.getId(), exception.getMessage());
        cleanup(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanup(session);
    }

    private void cleanup(WebSocketSession session) {
        Object matchId = session.getAttributes().get("matchId");
        if (matchId instanceof String id) {
            hub.removeSession(id, session.getId());
        }
    }
}
