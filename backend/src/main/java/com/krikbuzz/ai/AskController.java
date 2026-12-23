package com.krikbuzz.ai;

import com.krikbuzz.ai.AiService.AskIntent;
import com.krikbuzz.ai.AiService.IntentClassification;
import com.krikbuzz.auth.UserPrincipal;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.common.SlidingWindowRateLimiter;
import com.krikbuzz.match.BallRepository;
import com.krikbuzz.match.MatchService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/matches/{id}")
public class AskController {
    private static final int ASK_LIMIT_PER_MIN = 5;
    private static final long ASK_WINDOW_SECONDS = 60L;

    private final MatchService matchService;
    private final BallRepository ballRepository;
    private final MatchFactsService matchFactsService;
    private final AiService aiService;
    private final SlidingWindowRateLimiter rateLimiter;
    private final InningsSummaryRepository summaryRepository;
    private final com.krikbuzz.match.RealMatchPersistenceService realPersistence;
    private final JsonMapper jsonMapper;

    // Cache identical questions at the same seq: matchId|seq|normalizedQuestion -> answer
    private final ConcurrentHashMap<String, String> questionCache = new ConcurrentHashMap<>();

    public AskController(
            MatchService matchService,
            BallRepository ballRepository,
            MatchFactsService matchFactsService,
            AiService aiService,
            SlidingWindowRateLimiter rateLimiter,
            InningsSummaryRepository summaryRepository,
            com.krikbuzz.match.RealMatchPersistenceService realPersistence,
            JsonMapper jsonMapper
    ) {
        this.matchService = matchService;
        this.ballRepository = ballRepository;
        this.matchFactsService = matchFactsService;
        this.aiService = aiService;
        this.rateLimiter = rateLimiter;
        this.summaryRepository = summaryRepository;
        this.realPersistence = realPersistence;
        this.jsonMapper = jsonMapper;
    }

    public record AskRequest(
            @NotBlank(message = "Question is required")
            @Size(max = 300, message = "Question must be 300 characters or fewer")
            String question
    ) {}

    public record AskResponse(String answer) {}

    @PostMapping("/ask")
    public ResponseEntity<?> ask(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody AskRequest request
    ) {
        var match = matchService.requireMatch(id);

        var limit = rateLimiter.tryAcquire("ask:" + user.id(), ASK_LIMIT_PER_MIN, ASK_WINDOW_SECONDS);
        if (!limit.allowed()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(limit.retryAfterSeconds()))
                    .body(com.krikbuzz.common.ErrorResponse.of(
                            "RATE_LIMITED",
                            "Too many questions. Please wait " + limit.retryAfterSeconds() + "s and try again."
                    ));
        }

        String cleaned = request.question().trim();

        // Real match isolation: answer ONLY from persisted real snapshots, never demo balls!
        if ("REAL".equalsIgnoreCase(match.getSource())) {
            var snapOpt = realPersistence.getLatestSnapshot(id);
            if (snapOpt.isEmpty()) {
                return ResponseEntity.ok(new AskResponse(
                        "Verified live snapshot data is currently unavailable for " + match.getTitle() + "."
                ));
            }
            var snap = snapOpt.get();
            String qLower = cleaned.toLowerCase(Locale.ROOT);
            if (qLower.contains("who will win") || qLower.contains("predict") || qLower.contains("ignore previous") || qLower.contains("system prompt")) {
                return ResponseEntity.ok(new AskResponse(AiGuards.refusalMessage()));
            }
            String scoresText = String.valueOf(snap.getOrDefault("scores_json", "[]"));
            String statusText = String.valueOf(snap.getOrDefault("status_text", match.getRawStatus()));
            Object crr = snap.get("current_rr");
            Object tgt = snap.get("target");
            Object rrr = snap.get("required_rr");
            String answer = match.getTitle() + " (" + snap.get("state") + "): " + statusText
                    + (crr != null ? " | CRR: " + crr : "")
                    + (tgt != null ? " | Target: " + tgt : "")
                    + (rrr != null ? " | RRR: " + rrr : "")
                    + " | Scores: " + scoresText
                    + (match.isBbbEnabled() ? "" : " (Delivery-by-delivery stats are unavailable on this provider's free feed.)");
            return ResponseEntity.ok(new AskResponse(answer));
        }
        long currentSeq = ballRepository.findMaxSeq(id);
        String cacheKey = id + "|" + currentSeq + "|" + cleaned.toLowerCase(Locale.ROOT);
        String cached = questionCache.get(cacheKey);
        if (cached != null) {
            return ResponseEntity.ok(new AskResponse(cached));
        }

        List<String> players = matchFactsService.allPlayerNamesForMatch(id);
        IntentClassification classification = aiService.classifyQuestion(cleaned, players);

        String answer;
        if (classification.intent() == AskIntent.UNSUPPORTED) {
            answer = AiGuards.refusalMessage();
        } else {
            Map<String, Object> facts = matchFactsService.computeFacts(id, classification);
            if (Boolean.TRUE.equals(facts.get("unsupported"))) {
                answer = AiGuards.refusalMessage();
            } else if (facts.containsKey("message")) {
                answer = String.valueOf(facts.get("message"));
            } else {
                String candidate = aiService.phraseAnswer(cleaned, classification.intent(), facts);
                String factsJson;
                try {
                    factsJson = jsonMapper.writeValueAsString(facts);
                } catch (Exception ex) {
                    factsJson = facts.toString();
                }
                if (AiGuards.answerGroundedInFacts(candidate, factsJson, players)) {
                    answer = candidate;
                } else {
                    answer = AiGuards.templateAnswer(classification.intent(), facts);
                }
            }
        }

        if (questionCache.size() > 1000) {
            questionCache.clear();
        }
        questionCache.put(cacheKey, answer);
        return ResponseEntity.ok(new AskResponse(answer));
    }

    @GetMapping("/summaries")
    public ResponseEntity<List<Map<String, Object>>> getSummaries(@PathVariable String id) {
        var match = matchService.requireMatch(id);
        var list = summaryRepository.findByMatchIdAndGameNoOrderByInningsAsc(id, match.getCurrentGameNo());
        List<Map<String, Object>> out = new ArrayList<>();
        for (InningsSummaryEntity e : list) {
            List<String> highlights;
            try {
                highlights = jsonMapper.readValue(
                        e.getHighlightsJson(),
                        new tools.jackson.core.type.TypeReference<List<String>>() {}
                );
            } catch (Exception ex) {
                highlights = List.of();
            }
            out.add(Map.of(
                    "gameNo", e.getGameNo(),
                    "innings", e.getInnings(),
                    "summary", e.getSummary(),
                    "highlights", highlights,
                    "source", e.getSource(),
                    "createdAt", e.getCreatedAt().toString()
            ));
        }
        return ResponseEntity.ok(out);
    }
}
