package com.krikbuzz.realtime;

import com.krikbuzz.common.AppProperties;
import com.krikbuzz.match.BallMessage;
import com.krikbuzz.scoring.ScoreSnapshot;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.*;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;

class WebSocketHubConcurrencyTest {

    @Test
    void replayDuringConcurrentLiveTrafficHasNoGapsDuplicatesOrReordering() throws Exception {
        AppProperties props = new AppProperties(
                "",
                new AppProperties.Jwt("secret-123456789012345678901234567890", 60),
                new AppProperties.Admin("a@b.c", "pw", "Admin"),
                new AppProperties.Simulator(false, 2500, 1L, "demo"),
                new AppProperties.Websocket(5000, 512_000, 20000),
                new AppProperties.Ai(false, "", "fast", "smart", 10, 100, 1500, 20, 5000)
        );
        JsonMapper mapper = new JsonMapper();
        WebSocketHub hub = new WebSocketHub(props, mapper, new SimpleMeterRegistry());

        RecordingSession session = new RecordingSession("s-1");
        CountDownLatch dbReadStarted = new CountDownLatch(1);
        CountDownLatch allowDbReadFinish = new CountDownLatch(1);

        // Live producer injects seq 4..20 concurrently while DB replay only returned 1..8
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> replayFuture = pool.submit(() ->
                hub.registerAndReplay(session, "demo", 0L, since -> {
                    dbReadStarted.countDown();
                    try {
                        allowDbReadFinish.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {}
                    return LongStream.rangeClosed(1, 8).mapToObj(WebSocketHubConcurrencyTest::sampleBall).toList();
                })
        );

        assertTrue(dbReadStarted.await(5, TimeUnit.SECONDS));
        for (long seq = 4; seq <= 20; seq++) {
            BallMessage ball = sampleBall(seq);
            hub.broadcastBall("demo", seq, mapper.writeValueAsString(ball));
        }
        allowDbReadFinish.countDown();
        replayFuture.get(5, TimeUnit.SECONDS);
        pool.shutdownNow();

        // Extract every delivered ball seq
        List<Long> receivedSeqs = new ArrayList<>();
        for (String payload : session.ballPayloads) {
            var node = mapper.readTree(payload);
            if ("ball".equals(node.path("type").asText())) {
                receivedSeqs.add(node.path("seq").asLong());
            }
        }

        List<Long> expected = LongStream.rangeClosed(1, 20).boxed().toList();
        assertEquals(expected, receivedSeqs, "Must contain 1..20 with zero gaps, duplicates, or reordering");
    }

    @Test
    void replayFramesForRealMatchDeliverOrderedSnapshotsAndPresenceWithoutConcurrentErrors() throws Exception {
        AppProperties props = new AppProperties(
                "",
                new AppProperties.Jwt("secret-123456789012345678901234567890", 60),
                new AppProperties.Admin("a@b.c", "pw", "Admin"),
                new AppProperties.Simulator(false, 2500, 1L, "demo"),
                new AppProperties.Websocket(5000, 512_000, 20000),
                new AppProperties.Ai(false, "", "fast", "smart", 10, 100, 1500, 20, 5000)
        );
        JsonMapper mapper = new JsonMapper();
        WebSocketHub hub = new WebSocketHub(props, mapper, new SimpleMeterRegistry());
        RecordingSession session = new RecordingSession("s-real-1");

        hub.registerAndReplayFrames(session, "real-xyz", 0L, since -> List.of(
                new WebSocketHub.ReplayFrame(1L, "{\"type\":\"score_update\",\"seq\":1}"),
                new WebSocketHub.ReplayFrame(2L, "{\"type\":\"score_update\",\"seq\":2}")
        ));

        List<Long> seqs = new ArrayList<>();
        boolean sawPresence = false;
        for (String payload : session.ballPayloads) {
            var node = mapper.readTree(payload);
            String type = node.path("type").asText();
            if ("score_update".equals(type)) {
                seqs.add(node.path("seq").asLong());
            } else if ("presence".equals(type)) {
                sawPresence = true;
            }
        }
        assertEquals(List.of(1L, 2L), seqs);
        assertTrue(sawPresence, "Should emit presence count once live");
        assertEquals(1, hub.getConnectionCount("real-xyz"));
    }

    private static BallMessage sampleBall(long seq) {
        return new BallMessage(
                "ball", "demo", 1, seq, 1, 1, 1,
                "Arjun", "Karthik", "Aditya",
                1, 0, "none", true, null, null, null, "cover", false, "Single",
                Instant.now(), new ScoreSnapshot((int) seq, 0, "0.1", 6.0, null, null)
        );
    }

    private static final class RecordingSession implements WebSocketSession {
        private final String id;
        private final Map<String, Object> attrs = new ConcurrentHashMap<>();
        final List<String> ballPayloads = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean open = true;

        RecordingSession(String id) { this.id = id; }

        @Override public String getId() { return id; }
        @Override public URI getUri() { return URI.create("ws://localhost/ws?matchId=demo"); }
        @Override public org.springframework.http.HttpHeaders getHandshakeHeaders() { return new org.springframework.http.HttpHeaders(); }
        @Override public Map<String, Object> getAttributes() { return attrs; }
        @Override public Principal getPrincipal() { return null; }
        @Override public java.net.InetSocketAddress getLocalAddress() { return null; }
        @Override public java.net.InetSocketAddress getRemoteAddress() { return null; }
        @Override public String getAcceptedProtocol() { return null; }
        @Override public void setTextMessageSizeLimit(int limit) {}
        @Override public int getTextMessageSizeLimit() { return 65536; }
        @Override public void setBinaryMessageSizeLimit(int limit) {}
        @Override public int getBinaryMessageSizeLimit() { return 65536; }
        @Override public List<WebSocketExtension> getExtensions() { return List.of(); }
        @Override public void sendMessage(WebSocketMessage<?> message) {
            if (message instanceof TextMessage tm) {
                ballPayloads.add(tm.getPayload());
            }
        }
        @Override public boolean isOpen() { return open; }
        @Override public void close() { open = false; }
        @Override public void close(CloseStatus status) { open = false; }
    }
}
