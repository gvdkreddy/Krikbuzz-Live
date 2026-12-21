package com.krikbuzz.match;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes real live & recent cricket matches from CricketData.org (free no-card API)
 * without modifying any locked Section 3 contract endpoints.
 */
@RestController
public class LiveCricketController {
    private final LiveCricketService liveCricketService;

    public LiveCricketController(LiveCricketService liveCricketService) {
        this.liveCricketService = liveCricketService;
    }

    @GetMapping("/api/live-cricket")
    public ResponseEntity<LiveCricketService.LiveCricketResponse> currentMatches() {
        return ResponseEntity.ok(liveCricketService.getCurrentMatches());
    }

    @GetMapping("/api/live-cricket/{matchId}")
    public ResponseEntity<LiveCricketService.RealMatchDetail> matchDetail(@org.springframework.web.bind.annotation.PathVariable String matchId) {
        return ResponseEntity.ok(liveCricketService.getMatchDetail(matchId));
    }
}
