package com.krikbuzz.simulator;

import com.krikbuzz.ai.AiService;
import com.krikbuzz.chat.ChatService;
import com.krikbuzz.match.BallMessage;
import com.krikbuzz.match.MatchService;
import com.krikbuzz.realtime.WebSocketHub;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class SimulateController {
    private final MatchSimulatorService simulatorService;
    private final MatchService matchService;
    private final ChatService chatService;
    private final WebSocketHub webSocketHub;
    private final AiService aiService;

    public SimulateController(
            MatchSimulatorService simulatorService,
            MatchService matchService,
            ChatService chatService,
            WebSocketHub webSocketHub,
            AiService aiService
    ) {
        this.simulatorService = simulatorService;
        this.matchService = matchService;
        this.chatService = chatService;
        this.webSocketHub = webSocketHub;
        this.aiService = aiService;
    }

    public record SimulateRequest(Integer count) {}

    @PostMapping("/api/matches/{id}/simulate")
    public ResponseEntity<Map<String, Object>> simulate(
            @PathVariable String id,
            @RequestBody(required = false) SimulateRequest request
    ) {
        matchService.requireMatch(id);
        int count = (request == null || request.count() == null) ? 1 : request.count();
        if (count < 1 || count > 24) {
            throw com.krikbuzz.common.ApiException.badRequest("INVALID_COUNT", "count must be between 1 and 24");
        }
        List<BallMessage> balls = simulatorService.stepMatch(id, count);
        return ResponseEntity.ok(Map.of("count", balls.size(), "balls", balls));
    }

    @PostMapping("/api/admin/simulator/pause")
    public ResponseEntity<Map<String, Object>> pause() {
        simulatorService.setPaused(true);
        return ResponseEntity.ok(Map.of("paused", true));
    }

    @PostMapping("/api/admin/simulator/resume")
    public ResponseEntity<Map<String, Object>> resume() {
        simulatorService.setPaused(false);
        return ResponseEntity.ok(Map.of("paused", false));
    }

    @PostMapping("/api/admin/users/{userId}/mute")
    public ResponseEntity<Map<String, Object>> muteUser(
            @PathVariable Long userId,
            @RequestBody Map<String, Boolean> body
    ) {
        boolean muted = Boolean.TRUE.equals(body.get("muted"));
        chatService.setUserMuted(userId, muted);
        return ResponseEntity.ok(Map.of("userId", userId, "muted", muted));
    }

    @GetMapping("/api/admin/status")
    public ResponseEntity<Map<String, Object>> adminStatus() {
        return ResponseEntity.ok(Map.of(
                "simulatorPaused", simulatorService.isPaused(),
                "simulatorLeader", simulatorService.isLeader(),
                "fencingToken", simulatorService.getFencingToken(),
                "wsConnections", webSocketHub.getTotalConnections(),
                "wsRooms", webSocketHub.getRoomCounts(),
                "ai", aiService.getUsage()
        ));
    }
}
