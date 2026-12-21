package com.krikbuzz.prediction;

import com.krikbuzz.auth.UserPrincipal;
import com.krikbuzz.prediction.PredictionDtos.*;
import com.krikbuzz.prediction.PredictionRules.TargetWindow;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/matches/{id}")
public class PredictionController {
    private final PredictionService predictionService;

    public PredictionController(PredictionService predictionService) {
        this.predictionService = predictionService;
    }

    @GetMapping("/prediction-window")
    public ResponseEntity<TargetWindow> getWindow(@PathVariable String id) {
        return ResponseEntity.ok(predictionService.getCurrentWindow(id));
    }

    @PostMapping("/predictions")
    public ResponseEntity<PredictionView> place(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody PlacePredictionRequest request
    ) {
        PredictionView created = predictionService.placePrediction(id, user, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/predictions/me")
    public ResponseEntity<List<PredictionView>> myPredictions(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ResponseEntity.ok(predictionService.getMyPredictions(id, user));
    }

    @GetMapping("/leaderboard")
    public ResponseEntity<LeaderboardResponse> leaderboard(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ResponseEntity.ok(predictionService.getLeaderboard(id, user));
    }
}
