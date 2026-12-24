package com.krikbuzz.match;

import com.krikbuzz.ai.AiService;
import com.krikbuzz.common.ErrorResponse;
import com.krikbuzz.realtime.WebSocketHub;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Secret-free provider health, free-tier quota telemetry, and historical player stats API.
 */
@RestController
public class ProviderObservabilityController {
    private final CricketProviderRouter router;
    private final CricketDatabaseProvider historicalDb;
    private final WebSocketHub webSocketHub;
    private final AiService aiService;
    private final long pollIntervalMs;

    public ProviderObservabilityController(
            CricketProviderRouter router,
            CricketDatabaseProvider historicalDb,
            WebSocketHub webSocketHub,
            AiService aiService,
            @Value("${app.cricketdata.poll-interval-ms:300000}") long pollIntervalMs
    ) {
        this.router = router;
        this.historicalDb = historicalDb;
        this.webSocketHub = webSocketHub;
        this.aiService = aiService;
        this.pollIntervalMs = pollIntervalMs;
    }

    @GetMapping("/api/providers/health")
    public ResponseEntity<Map<String, Object>> publicProviderHealth() {
        List<ProviderHealthSnapshot> all = router.getAllProviderHealth();
        long configuredCount = all.stream().filter(ProviderHealthSnapshot::configured).count();
        long healthyLiveCount = all.stream()
                .filter(s -> s.configured() && "HEALTHY".equals(s.status()) && s.capabilities().contains(ProviderCapability.LIVE_SCORE))
                .count();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("configuredProviders", configuredCount);
        body.put("healthyLiveProviders", healthyLiveCount);
        body.put("freeTierOnly", true);
        body.put("pollIntervalSeconds", pollIntervalMs / 1000L);
        body.put("providers", all);
        return ResponseEntity.ok(body);
    }

    @GetMapping("/api/admin/providers")
    public ResponseEntity<Map<String, Object>> adminProviderDashboard() {
        List<ProviderHealthSnapshot> all = router.getAllProviderHealth();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("pollIntervalSeconds", pollIntervalMs / 1000L);
        body.put("wsConnections", webSocketHub.getTotalConnections());
        body.put("wsRooms", webSocketHub.getRoomCounts());
        body.put("ai", aiService.getUsage());
        body.put("providers", all);
        return ResponseEntity.ok(body);
    }

    @GetMapping("/api/historical/player/{slug}/stats")
    public ResponseEntity<?> historicalPlayerStats(@PathVariable String slug) {
        if (!historicalDb.isConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ErrorResponse.of(
                            "PROVIDER_UNCONFIGURED",
                            "Set CRICKET_DATABASE_API_KEY (free, 50 calls/day, no card) to load historical player stats."
                    ));
        }
        return historicalDb.fetchPlayerStats(slug)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ErrorResponse.of("PLAYER_STATS_UNAVAILABLE", "No free-tier historical stats found for " + slug)));
    }
}
