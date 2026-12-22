package com.krikbuzz.match;

import com.krikbuzz.match.CricketDataProvider.LiveCricketResponse;
import com.krikbuzz.match.CricketDataProvider.RealMatchDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes real live, today (IST), upcoming, and recent cricket matches
 * without modifying any locked Section 3 contract endpoints.
 */
@RestController
public class LiveCricketController {
    private final CricketDataProvider provider;

    public LiveCricketController(CricketDataProvider provider) {
        this.provider = provider;
    }

    @GetMapping("/api/live-cricket")
    public ResponseEntity<LiveCricketResponse> currentMatches(
            @RequestParam(name = "refresh", defaultValue = "false") boolean refresh
    ) {
        return ResponseEntity.ok(provider.fetchCurrentMatches(refresh));
    }

    @GetMapping("/api/live-cricket/{matchId}")
    public ResponseEntity<RealMatchDetail> matchDetail(@PathVariable String matchId) {
        return ResponseEntity.ok(provider.fetchMatchDetail(matchId));
    }
}
