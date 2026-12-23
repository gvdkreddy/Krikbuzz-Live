package com.krikbuzz.match;

import com.krikbuzz.common.SlidingWindowRateLimiter;
import com.krikbuzz.match.CricketDataProvider.LiveCricketResponse;
import com.krikbuzz.match.CricketDataProvider.RealMatchDetail;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Exposes real live, today (IST), upcoming, and recent cricket matches
 * without modifying any locked Section 3 contract endpoints.
 * Public forced refreshes are strictly throttled to protect provider API quota.
 */
@RestController
public class LiveCricketController {
    private final CricketDataProvider provider;
    private final RealMatchPersistenceService persistence;
    private final SlidingWindowRateLimiter rateLimiter;

    public LiveCricketController(
            CricketDataProvider provider,
            RealMatchPersistenceService persistence,
            SlidingWindowRateLimiter rateLimiter
    ) {
        this.provider = provider;
        this.persistence = persistence;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/api/live-cricket")
    public ResponseEntity<LiveCricketResponse> currentMatches(
            @RequestParam(name = "refresh", defaultValue = "false") boolean refresh,
            HttpServletRequest http
    ) {
        boolean allowForce = false;
        if (refresh) {
            String ip = http.getHeader("X-Forwarded-For");
            ip = (ip != null && !ip.isBlank()) ? ip.split(",")[0].trim() : http.getRemoteAddr();
            // Strictly throttle public forced refreshes to 1 per 2 minutes per IP to protect provider quota
            allowForce = rateLimiter.tryAcquire("cricket-refresh:" + ip, 1, 120).allowed();
        }
        return ResponseEntity.ok(provider.fetchCurrentMatches(allowForce));
    }

    @GetMapping("/api/live-cricket/{matchId}")
    public ResponseEntity<RealMatchDetail> matchDetail(@PathVariable String matchId) {
        return ResponseEntity.ok(provider.fetchMatchDetail(matchId));
    }

    @GetMapping("/api/live-cricket/{matchId}/snapshots")
    public ResponseEntity<Map<String, Object>> snapshots(
            @PathVariable String matchId,
            @RequestParam(name = "since", defaultValue = "0") long since
    ) {
        String internalId = matchId.startsWith("real-") ? matchId : RealMatchPersistenceService.internalMatchId(matchId);
        List<Map<String, Object>> rows = persistence.getLatestSnapshotsSince(internalId, since);
        return ResponseEntity.ok(Map.of("matchId", internalId, "snapshots", rows));
    }

    @PostMapping("/api/admin/real-cricket/sync")
    public ResponseEntity<LiveCricketResponse> adminSync() {
        return ResponseEntity.ok(provider.fetchCurrentMatches(true));
    }
}
