package com.krikbuzz.match;

import com.krikbuzz.realtime.RealtimePublisher;
import com.krikbuzz.realtime.WebSocketHub;
import com.krikbuzz.simulator.LeadershipLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Leader-elected scheduled real-world cricket poller.
 * - Performs one warm-up sync on startup so today's real matches are immediately persisted in PostgreSQL.
 * - Polls only when at least one WebSocket client is connected (protects free daily API quota).
 * - Uses LeadershipLock so only one backend instance polls in Redis multi-instance mode.
 * - Broadcasts updated real match data over WebSocket as type "real_matches" (never mixes with "ball").
 */
@Component
public class RealMatchPoller {
    private static final Logger log = LoggerFactory.getLogger(RealMatchPoller.class);

    private final CricketProviderRouter router;
    private final LeadershipLock leadershipLock;
    private final WebSocketHub webSocketHub;
    private final RealtimePublisher realtimePublisher;
    private final AtomicBoolean initialSyncDone = new AtomicBoolean(false);

    public RealMatchPoller(
            CricketProviderRouter router,
            LeadershipLock leadershipLock,
            WebSocketHub webSocketHub,
            RealtimePublisher realtimePublisher
    ) {
        this.router = router;
        this.leadershipLock = leadershipLock;
        this.webSocketHub = webSocketHub;
        this.realtimePublisher = realtimePublisher;
    }

    @Scheduled(
            fixedDelayString = "${app.cricketdata.poll-interval-ms:300000}",
            initialDelay = 6000
    )
    public void pollAndBroadcast() {
        if (router.selectProvidersFor(ProviderCapability.LIVE_SCORE).isEmpty()) {
            return;
        }
        boolean isInitial = initialSyncDone.compareAndSet(false, true);
        if (!isInitial && webSocketHub.getTotalConnections() == 0) {
            return;
        }
        LeadershipLock.Lease lease = leadershipLock.acquireOrRenew("real-cricket-poller", Duration.ofSeconds(30));
        if (!lease.leader()) {
            return;
        }
        try {
            var response = router.fetchCurrentMatches(false);
            if (!response.fromCache() && response.configured()) {
                realtimePublisher.publishRealMatches(response);
                log.debug("Broadcast real_matches update from {}: live={}, todayIST={}",
                        response.provider(), response.liveCount(), response.todayCount());
            }
        } catch (Exception ex) {
            log.warn("Real match poller error: {}", ex.getMessage());
        }
    }
}
