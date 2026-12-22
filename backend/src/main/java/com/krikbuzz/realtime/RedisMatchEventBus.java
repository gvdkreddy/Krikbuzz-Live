package com.krikbuzz.realtime;

import com.krikbuzz.match.BallMessage;
import com.krikbuzz.match.MatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Multi-instance Redis pub/sub bus with seq gap backfill from PostgreSQL.
 * Because Redis pub/sub is at-most-once, each instance tracks the last seq
 * forwarded per match and loads any skipped deliveries from Postgres before
 * forwarding the newly arrived ball.
 */
@Component
@Profile("redis")
public class RedisMatchEventBus implements MatchEventBus, MessageListener {
    public static final String CHANNEL = "krikbuzz:match-events";
    private static final Logger log = LoggerFactory.getLogger(RedisMatchEventBus.class);

    private final StringRedisTemplate redisTemplate;
    private final WebSocketHub hub;
    private final MatchService matchService;
    private final JsonMapper jsonMapper;

    public RedisMatchEventBus(
            StringRedisTemplate redisTemplate,
            WebSocketHub hub,
            MatchService matchService,
            JsonMapper jsonMapper
    ) {
        this.redisTemplate = redisTemplate;
        this.hub = hub;
        this.matchService = matchService;
        this.jsonMapper = jsonMapper;
    }

    public record Envelope(String matchId, String eventType, Long ballSeq, String payloadJson) {}

    @Override
    public void publish(String matchId, String eventType, Long ballSeq, String payloadJson) {
        try {
            String envelope = jsonMapper.writeValueAsString(new Envelope(matchId, eventType, ballSeq, payloadJson));
            redisTemplate.convertAndSend(CHANNEL, envelope);
        } catch (Exception ex) {
            log.warn("Redis publish failed for match {} event {}, delivering locally: {}", matchId, eventType, ex.getMessage());
            deliverLocally(matchId, eventType, ballSeq, payloadJson);
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            String raw = new String(message.getBody(), StandardCharsets.UTF_8);
            Envelope env = jsonMapper.readValue(raw, Envelope.class);
            deliverLocally(env.matchId(), env.eventType(), env.ballSeq(), env.payloadJson());
        } catch (Exception ex) {
            log.warn("Failed to process Redis match event: {}", ex.getMessage());
        }
    }

    private synchronized void deliverLocally(String matchId, String eventType, Long ballSeq, String payloadJson) {
        if ("ball".equals(eventType) && ballSeq != null) {
            long lastSeq = hub.getLastSeenBroadcastSeq(matchId);
            if (lastSeq > 0 && ballSeq > lastSeq + 1) {
                log.info("Detected Redis pub/sub gap for match {} ({} -> {}), backfilling from DB", matchId, lastSeq, ballSeq);
                List<BallMessage> missing = matchService.getBallsSince(matchId, lastSeq);
                for (BallMessage m : missing) {
                    if (m.seq() < ballSeq) {
                        hub.broadcastBall(matchId, m.seq(), jsonMapper.writeValueAsString(m));
                    }
                }
            }
            hub.broadcastBall(matchId, ballSeq, payloadJson);
        } else if ("*".equals(matchId)) {
            hub.broadcastToAllRooms(payloadJson);
        } else {
            hub.broadcastEvent(matchId, payloadJson);
        }
    }
}
