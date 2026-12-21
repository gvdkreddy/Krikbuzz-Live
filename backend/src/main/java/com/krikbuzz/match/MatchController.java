package com.krikbuzz.match;

import com.krikbuzz.match.MatchDtos.*;
import com.krikbuzz.scoring.ScorecardModels.MatchScorecard;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/matches")
public class MatchController {
    private final MatchService matchService;

    public MatchController(MatchService matchService) {
        this.matchService = matchService;
    }

    @GetMapping
    public ResponseEntity<MatchListResponse> listMatches() {
        return ResponseEntity.ok(new MatchListResponse(matchService.listMatches()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<MatchDetailResponse> getMatch(@PathVariable String id) {
        MatchSummary summary = matchService.getSummary(id);
        MatchScorecard scorecard = matchService.getScorecard(id);
        return ResponseEntity.ok(new MatchDetailResponse(summary, scorecard));
    }

    @GetMapping("/{id}/balls")
    public ResponseEntity<BallsResponse> getBalls(
            @PathVariable String id,
            @RequestParam(name = "since", defaultValue = "0") long since
    ) {
        return ResponseEntity.ok(new BallsResponse(matchService.getBallsSince(id, since)));
    }

    @GetMapping("/{id}/scorecard")
    public ResponseEntity<MatchScorecard> getScorecard(@PathVariable String id) {
        return ResponseEntity.ok(matchService.getScorecard(id));
    }
}
