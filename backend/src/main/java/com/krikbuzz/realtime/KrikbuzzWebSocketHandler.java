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
            // Real match: replay persisted score snapshots inside buffering mode (never fake balls!), then go live.
            hub.registerAndReplayFrames(session, matchId, finalSince, s -> {
                var snapshots = realPersistence.getLatestSnapshotsSince(matchId, s);
                java.util.List<WebSocketHub.ReplayFrame> frames = new java.util.ArrayList<>(snapshots.size());
                for (var snap : snapshots) {
                    try {
                        long seq = ((Number) snap.get("seq")).longValue();
                        Object parsedScores;
                        try {
                            parsedScores = jsonMapper.readTree(String.valueOf(snap.getOrDefault("scores_json", "[]")));
                        } catch (Exception parseEx) {
                            parsedScores = java.util.List.of();
                        }
                        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
                        payload.put("type", "score_update");
                        payload.put("source", "REAL");
                        payload.put("matchId", matchId);
                        payload.put("seq", seq);
                        payload.put("state", snap.getOrDefault("state", ""));
                        payload.put("status", snap.getOrDefault("status_text", ""));
                        payload.put("scores", parsedScores);
                        payload.put("currentRunRate", snap.get("current_rr"));
                        payload.put("target", snap.get("target"));
                        payload.put("requiredRunRate", snap.get("required_rr"));
                        payload.put("fetchedAt", String.valueOf(snap.get("fetched_at")));
                        frames.add(new WebSocketHub.ReplayFrame(seq, jsonMapper.writeValueAsString(payload)));
                    } catch (Exception ex) {
                        log.debug("Skipping malformed snapshot during WS replay for {}: {}", matchId, ex.getMessage());
                    }
                }
                return frames;
            });
            return;
        }
        hub.registerAndReplay(session, matchId, finalSince, s -> matchService.getBallsSince(matchId, s));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // Read-only socket: ignore client frames (respond to minimal client ping text if sent)
        String payload = message.getPayload();
        if ("\"ping\"".equals(payload) || "ping".equals(payload)) {
            Object matchId = session.getAttributes().get("matchId");
            if (matchId instanceof String id) {
                hub.sendPong(id, session.getId());
            }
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
