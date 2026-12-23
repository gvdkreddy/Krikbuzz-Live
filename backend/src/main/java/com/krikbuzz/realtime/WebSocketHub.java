package com.krikbuzz.realtime;

import com.krikbuzz.common.AppProperties;
import com.krikbuzz.match.BallMessage;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongFunction;

/**
 * Manages live WebSocket sessions per match with:
 * - Buffering replay-then-live protocol (zero gaps, duplicates, or reordering)
 * - Single JSON serialization per event fanned out to all sessions
 * - Per-session bounded queues (slow clients disconnect and replay on reconnect)
 * - Server ping/pong heartbeats & presence count broadcasts
 */
@Component
public class WebSocketHub {
    private static final Logger log = LoggerFactory.getLogger(WebSocketHub.class);

    private final ConcurrentHashMap<String, ConcurrentHashMap<String, ManagedSession>> rooms = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicLong> lastSeenBroadcastSeq = new ConcurrentHashMap<>();
    private final AppProperties properties;
    private final JsonMapper jsonMapper;
    private final Timer fanOutTimer;
    private final AtomicInteger totalConnections = new AtomicInteger(0);

    public WebSocketHub(AppProperties properties, JsonMapper jsonMapper, MeterRegistry meterRegistry) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.fanOutTimer = Timer.builder("krikbuzz.ws.fanout")
                .description("Time spent fanning out one serialized message to a match room")
                .register(meterRegistry);
        Gauge.builder("krikbuzz.ws.connections", totalConnections, AtomicInteger::get)
                .description("Active WebSocket connections")
                .register(meterRegistry);
    }

    public ManagedSession registerAndReplay(
            WebSocketSession rawSession,
            String matchId,
            long since,
            LongFunction<List<BallMessage>> dbReplayLoader
    ) {
        ConcurrentWebSocketSessionDecorator decorated = new ConcurrentWebSocketSessionDecorator(
                rawSession,
                (int) properties.websocket().sendTimeLimitMs(),
                properties.websocket().sendBufferSizeLimitBytes(),
                ConcurrentWebSocketSessionDecorator.OverflowStrategy.TERMINATE
        );
        ManagedSession managed = new ManagedSession(rawSession.getId(), matchId, rawSession, decorated);

        // Step 1: Register in BUFFERING mode so live broadcasts arriving during DB read are captured.
        rooms.computeIfAbsent(matchId, k -> new ConcurrentHashMap<>()).put(managed.id, managed);
        totalConnections.incrementAndGet();

        try {
            // Step 2: Load all committed balls with seq > since from DB.
            List<BallMessage> replayBalls = dbReplayLoader.apply(since);

            // Step 3: Send replay balls in ascending order directly on the synchronized raw socket
            // so large historical replays (?since=0) never overflow the live client's bounded buffer.
            for (BallMessage ball : replayBalls) {
                String json = jsonMapper.writeValueAsString(ball);
                managed.sendReplayBall(ball.seq(), json);
            }

            // Step 4 & 5: Drain buffer (dropping seq already sent) and transition atomically to LIVE mode.
            managed.flushBufferAndGoLive();
            broadcastPresence(matchId);
            return managed;
        } catch (Exception ex) {
            log.warn("Failed during WS replay for session {} match {}: {}", managed.id, matchId, ex.getMessage());
            removeSession(matchId, managed.id);
            closeQuietly(decorated, CloseStatus.SERVER_ERROR);
            return null;
        }
    }

    public record ReplayFrame(long seq, String json) {}

    public ManagedSession registerAndReplayFrames(
            WebSocketSession rawSession,
            String matchId,
            long since,
            LongFunction<List<ReplayFrame>> frameReplayLoader
    ) {
        ConcurrentWebSocketSessionDecorator decorated = new ConcurrentWebSocketSessionDecorator(
                rawSession,
                (int) properties.websocket().sendTimeLimitMs(),
                properties.websocket().sendBufferSizeLimitBytes(),
                ConcurrentWebSocketSessionDecorator.OverflowStrategy.TERMINATE
        );
        ManagedSession managed = new ManagedSession(rawSession.getId(), matchId, rawSession, decorated);

        // Step 1: Register in BUFFERING mode before loading snapshots from DB.
        rooms.computeIfAbsent(matchId, k -> new ConcurrentHashMap<>()).put(managed.id, managed);
        totalConnections.incrementAndGet();

        try {
            // Step 2 & 3: Send historical frames in ascending order safely under ManagedSession monitor.
            List<ReplayFrame> frames = frameReplayLoader.apply(since);
            for (ReplayFrame frame : frames) {
                managed.sendReplayBall(frame.seq(), frame.json());
            }
            // Step 4 & 5: Drain buffered live frames and transition atomically to LIVE mode.
            managed.flushBufferAndGoLive();
            broadcastPresence(matchId);
            return managed;
        } catch (Exception ex) {
            log.warn("Failed during WS frame replay for session {} match {}: {}", managed.id, matchId, ex.getMessage());
            removeSession(matchId, managed.id);
            closeQuietly(decorated, CloseStatus.SERVER_ERROR);
            return null;
        }
    }

    public void sendPong(String matchId, String sessionId) {
        ConcurrentHashMap<String, ManagedSession> room = rooms.get(matchId);
        if (room == null) return;
        ManagedSession session = room.get(sessionId);
        if (session != null) {
            session.deliverControl(new TextMessage("{\"type\":\"pong\"}"));
        }
    }

    public void removeSession(String matchId, String sessionId) {
        ConcurrentHashMap<String, ManagedSession> room = rooms.get(matchId);
        if (room != null) {
            ManagedSession removed = room.remove(sessionId);
            if (removed != null) {
                totalConnections.decrementAndGet();
                broadcastPresence(matchId);
            }
            if (room.isEmpty()) {
                rooms.remove(matchId, room);
            }
        }
    }

    public void broadcastBall(String matchId, long seq, String preSerializedJson) {
        long startNanos = System.nanoTime();
        lastSeenBroadcastSeq.computeIfAbsent(matchId, k -> new AtomicLong(0))
                .accumulateAndGet(seq, Math::max);

        ConcurrentHashMap<String, ManagedSession> room = rooms.get(matchId);
        if (room == null || room.isEmpty()) {
            return;
        }
        TextMessage message = new TextMessage(preSerializedJson);
        for (ManagedSession session : room.values()) {
            if (!session.deliverBall(seq, message)) {
                removeSession(matchId, session.id);
                closeQuietly(session.socket, CloseStatus.SESSION_NOT_RELIABLE);
            }
        }
        fanOutTimer.record(System.nanoTime() - startNanos, TimeUnit.NANOSECONDS);
    }

    public void broadcastEvent(String matchId, String preSerializedJson) {
        ConcurrentHashMap<String, ManagedSession> room = rooms.get(matchId);
        if (room == null || room.isEmpty()) {
            return;
        }
        TextMessage message = new TextMessage(preSerializedJson);
        for (ManagedSession session : room.values()) {
            if (!session.deliverControl(message)) {
                removeSession(matchId, session.id);
                closeQuietly(session.socket, CloseStatus.SESSION_NOT_RELIABLE);
            }
        }
    }

    public void broadcastToAllRooms(String preSerializedJson) {
        TextMessage message = new TextMessage(preSerializedJson);
        for (Map.Entry<String, ConcurrentHashMap<String, ManagedSession>> entry : rooms.entrySet()) {
            String matchId = entry.getKey();
            for (ManagedSession session : entry.getValue().values()) {
                if (!session.deliverControl(message)) {
                    removeSession(matchId, session.id);
                    closeQuietly(session.socket, CloseStatus.SESSION_NOT_RELIABLE);
                }
            }
        }
    }

    public long getLastSeenBroadcastSeq(String matchId) {
        AtomicLong counter = lastSeenBroadcastSeq.get(matchId);
        return counter != null ? counter.get() : 0L;
    }

    public void setLastSeenBroadcastSeq(String matchId, long seq) {
        lastSeenBroadcastSeq.computeIfAbsent(matchId, k -> new AtomicLong(0))
                .accumulateAndGet(seq, Math::max);
    }

    public int getConnectionCount(String matchId) {
        ConcurrentHashMap<String, ManagedSession> room = rooms.get(matchId);
        return room == null ? 0 : room.size();
    }

    public int getTotalConnections() {
        return totalConnections.get();
    }

    public Map<String, Integer> getRoomCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        rooms.forEach((k, v) -> counts.put(k, v.size()));
        return counts;
    }

    private void broadcastPresence(String matchId) {
        int count = getConnectionCount(matchId);
        if (count == 0) {
            return;
        }
        try {
            String json = jsonMapper.writeValueAsString(Map.of(
                    "type", "presence",
                    "matchId", matchId,
                    "count", count,
                    "timestamp", Instant.now().toString()
            ));
            broadcastEvent(matchId, json);
        } catch (Exception ex) {
            log.debug("Failed to broadcast presence: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${app.websocket.heartbeat-interval-ms:20000}")
    public void sendHeartbeats() {
        ByteBuffer payload = ByteBuffer.wrap(new byte[]{'p', 'i', 'n', 'g'});
        for (Map.Entry<String, ConcurrentHashMap<String, ManagedSession>> entry : rooms.entrySet()) {
            String matchId = entry.getKey();
            for (ManagedSession session : entry.getValue().values()) {
                try {
                    if (session.socket.isOpen()) {
                        session.socket.sendMessage(new PingMessage(payload.duplicate()));
                    } else {
                        removeSession(matchId, session.id);
                    }
                } catch (IOException | IllegalStateException ex) {
                    removeSession(matchId, session.id);
                    closeQuietly(session.socket, CloseStatus.SESSION_NOT_RELIABLE);
                }
            }
        }
    }

    private static void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (IOException | IllegalStateException ignored) {}
    }

    public static final class ManagedSession {
        final String id;
        final String matchId;
        final WebSocketSession rawSocket;
        final WebSocketSession socket;

        private boolean live = false;
        private long lastSeqSent = 0L;
        private final TreeMap<Long, TextMessage> bufferedBalls = new TreeMap<>();
        private final ArrayDeque<TextMessage> bufferedEvents = new ArrayDeque<>();

        ManagedSession(String id, String matchId, WebSocketSession rawSocket, WebSocketSession socket) {
            this.id = id;
            this.matchId = matchId;
            this.rawSocket = rawSocket;
            this.socket = socket;
        }

        synchronized void sendReplayBall(long seq, String json) throws IOException {
            if (seq <= lastSeqSent) {
                return;
            }
            if (!rawSocket.isOpen()) {
                throw new IOException("WebSocket closed during replay");
            }
            rawSocket.sendMessage(new TextMessage(json));
            lastSeqSent = seq;
        }

        synchronized void flushBufferAndGoLive() throws IOException {
            for (Map.Entry<Long, TextMessage> entry : bufferedBalls.entrySet()) {
                if (entry.getKey() > lastSeqSent) {
                    if (!rawSocket.isOpen()) {
                        throw new IOException("WebSocket closed during replay buffer flush");
                    }
                    rawSocket.sendMessage(entry.getValue());
                    lastSeqSent = entry.getKey();
                }
            }
            bufferedBalls.clear();
            while (!bufferedEvents.isEmpty()) {
                if (!rawSocket.isOpen()) {
                    throw new IOException("WebSocket closed during event buffer flush");
                }
                rawSocket.sendMessage(bufferedEvents.pollFirst());
            }
            live = true;
        }

        synchronized boolean deliverBall(long seq, TextMessage message) {
            if (!live) {
                bufferedBalls.put(seq, message);
                return true;
            }
            if (seq <= lastSeqSent) {
                return true;
            }
            try {
                if (!socket.isOpen()) {
                    return false;
                }
                socket.sendMessage(message);
                lastSeqSent = seq;
                return true;
            } catch (IOException | IllegalStateException ex) {
                return false;
            }
        }

        synchronized boolean deliverControl(TextMessage message) {
            if (!live) {
                if (bufferedEvents.size() < 64) {
                    bufferedEvents.addLast(message);
                }
                return true;
            }
            try {
                if (!socket.isOpen()) {
                    return false;
                }
                socket.sendMessage(message);
                return true;
            } catch (IOException | IllegalStateException ex) {
                return false;
            }
        }
    }
}
