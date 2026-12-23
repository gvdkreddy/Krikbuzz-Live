package com.krikbuzz.realtime;

import com.krikbuzz.match.BallMessage;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Map;

@Service
public class RealtimePublisher {
    private final MatchEventBus eventBus;
    private final JsonMapper jsonMapper;

    public RealtimePublisher(MatchEventBus eventBus, JsonMapper jsonMapper) {
        this.eventBus = eventBus;
        this.jsonMapper = jsonMapper;
    }

    public void publishBall(BallMessage ball) {
        String json = jsonMapper.writeValueAsString(ball);
        eventBus.publish(ball.matchId(), "ball", ball.seq(), json);
    }

    public void publishCommentary(String matchId, long seq, String line, String lang, String source) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "commentary",
                "matchId", matchId,
                "seq", seq,
                "line", line,
                "lang", lang,
                "source", source,
                "timestamp", Instant.now().toString()
        ));
        eventBus.publish(matchId, "commentary", null, json);
    }

    public void publishChat(String matchId, Object chatPayload) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "chat",
                "matchId", matchId,
                "message", chatPayload
        ));
        eventBus.publish(matchId, "chat", null, json);
    }

    public void publishChatDeleted(String matchId, long messageId) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "chat",
                "matchId", matchId,
                "action", "delete",
                "messageId", messageId
        ));
        eventBus.publish(matchId, "chat", null, json);
    }

    public void publishLeaderboard(String matchId, Object leaderboardPayload) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "leaderboard",
                "matchId", matchId,
                "data", leaderboardPayload
        ));
        eventBus.publish(matchId, "leaderboard", null, json);
    }

    public void publishPredictionWindow(String matchId, Object windowPayload) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "prediction_window",
                "matchId", matchId,
                "window", windowPayload
        ));
        eventBus.publish(matchId, "prediction_window", null, json);
    }

    public void publishSummary(String matchId, Object summaryPayload) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "summary",
                "matchId", matchId,
                "summary", summaryPayload
        ));
        eventBus.publish(matchId, "summary", null, json);
    }

    public void publishReaction(String matchId, String emoji) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "reaction",
                "matchId", matchId,
                "emoji", emoji,
                "timestamp", Instant.now().toString()
        ));
        eventBus.publish(matchId, "reaction", null, json);
    }

    public void publishRealMatches(Object realMatchesPayload) {
        String json = jsonMapper.writeValueAsString(Map.of(
                "type", "real_matches",
                "data", realMatchesPayload,
                "timestamp", Instant.now().toString()
        ));
        eventBus.publish("*", "real_matches", null, json);
    }

    public void publishScoreUpdate(String matchId, Object payload) {
        String json = jsonMapper.writeValueAsString(payload);
        eventBus.publish(matchId, "score_update", null, json);
    }
}
