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

        // Real match isolation: answer ONLY from verified persisted real snapshot + cached real scorecard!
        if ("REAL".equalsIgnoreCase(match.getSource())) {
            String answer = answerRealMatchQuestion(match, cleaned);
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

    private String answerRealMatchQuestion(com.krikbuzz.match.MatchEntity match, String question) {
        String q = question.toLowerCase(Locale.ROOT);
        if (q.contains("who will win") || q.contains("predict") || q.contains("ignore previous") || q.contains("system prompt") || q.contains("weather")) {
            return AiGuards.refusalMessage();
        }
        if (q.contains("previous over") || q.contains("last over") || q.contains("this over") || q.contains("ball by ball")) {
            return "Ball-by-ball and over-by-over breakdown is unavailable for this real match because the CricketData.org free feed does not supply delivery-level data (bbbEnabled: false).";
        }

        String extId = match.getExternalId();
        var detailOpt = extId != null
                ? realPersistence.getCachedScorecard(extId, 86_400L * 7)
                : Optional.<com.krikbuzz.match.CricketDataProvider.RealMatchDetail>empty();
        var snapOpt = realPersistence.getLatestSnapshot(match.getId());

        if (detailOpt.isPresent() && !detailOpt.get().scorecard().isEmpty()) {
            var d = detailOpt.get();
            List<com.krikbuzz.match.CricketDataProvider.RealBattingRow> allBat = new ArrayList<>();
            List<com.krikbuzz.match.CricketDataProvider.RealBowlingRow> allBowl = new ArrayList<>();
            for (var inn : d.scorecard()) {
                allBat.addAll(inn.batting());
                allBowl.addAll(inn.bowling());
            }
            if (q.contains("top scorer") || q.contains("highest scorer") || q.contains("most runs") || q.contains("leading scorer")) {
                var top = allBat.stream().max(Comparator.comparingInt(com.krikbuzz.match.CricketDataProvider.RealBattingRow::runs)).orElse(null);
                if (top != null) {
                    return String.format("Top scorer in %s is %s with %d runs off %d balls (%d fours, %d sixes, SR %.2f).",
                            d.name(), top.batsman(), top.runs(), top.balls(), top.fours(), top.sixes(), top.strikeRate());
                }
            }
            if (q.contains("best bowler") || q.contains("most wickets") || q.contains("top bowler")) {
                var best = allBowl.stream()
                        .max(Comparator.comparingInt(com.krikbuzz.match.CricketDataProvider.RealBowlingRow::wickets)
                                .thenComparing(Comparator.comparingInt(com.krikbuzz.match.CricketDataProvider.RealBowlingRow::runs).reversed()))
                        .orElse(null);
                if (best != null) {
                    return String.format("Best bowler in %s is %s with %d/%d in %.1f overs (economy %.2f).",
                            d.name(), best.bowler(), best.wickets(), best.runs(), best.overs(), best.economy());
                }
            }
            if (q.contains("toss")) {
                return d.tossWinner() != null
                        ? d.tossWinner() + " won the toss and elected to " + (d.tossChoice() != null ? d.tossChoice() : "play") + "."
                        : "Toss information is unavailable for this match.";
            }
            if (q.contains("boundar") || q.contains("sixes") || q.contains("fours")) {
                int fours = allBat.stream().mapToInt(com.krikbuzz.match.CricketDataProvider.RealBattingRow::fours).sum();
                int sixes = allBat.stream().mapToInt(com.krikbuzz.match.CricketDataProvider.RealBattingRow::sixes).sum();
                return String.format("Verified match boundaries in %s: %d fours and %d sixes (%d total).", d.name(), fours, sixes, fours + sixes);
            }
            // Match specific player name mentioned in question
            for (var b : allBat) {
                if (b.batsman().length() >= 4 && q.contains(b.batsman().toLowerCase(Locale.ROOT))) {
                    return String.format("%s scored %d runs off %d balls (%d fours, %d sixes, SR %.2f, %s).",
                            b.batsman(), b.runs(), b.balls(), b.fours(), b.sixes(), b.strikeRate(), b.dismissal());
                }
            }
            for (var bw : allBowl) {
                if (bw.bowler().length() >= 4 && q.contains(bw.bowler().toLowerCase(Locale.ROOT))) {
                    return String.format("%s bowled %.1f overs: %d wicket(s) for %d runs (economy %.2f).",
                            bw.bowler(), bw.overs(), bw.wickets(), bw.runs(), bw.economy());
                }
            }
            // General score/status/result from verified scorecard
            StringBuilder sb = new StringBuilder(d.name()).append(" — ").append(d.status());
            for (var s : d.scores()) {
                sb.append(" | ").append(s.inning()).append(": ").append(s.runs()).append("/").append(s.wickets()).append(" (").append(s.overs()).append(")");
            }
            if (d.target() != null) sb.append(" | Target: ").append(d.target());
            if (d.currentRunRate() != null) sb.append(" | CRR: ").append(d.currentRunRate());
            if (d.requiredRunRate() != null) sb.append(" | RRR: ").append(d.requiredRunRate());
            return sb.toString();
        }

        if (snapOpt.isEmpty()) {
            return "Verified live data is currently unavailable for " + match.getTitle() + ".";
        }
        var snap = snapOpt.get();
        String statusText = String.valueOf(snap.getOrDefault("status_text", match.getRawStatus()));
        Object crr = snap.get("current_rr");
        Object tgt = snap.get("target");
        Object rrr = snap.get("required_rr");
        if (q.contains("top scorer") || q.contains("best bowler") || q.contains("wicket") || q.contains("boundar")) {
            return "Player-level stats are unavailable yet for " + match.getTitle() + ". Open the Scorecard tab once the provider publishes it. Current status: " + statusText;
        }
        return match.getTitle() + " (" + snap.get("state") + "): " + statusText
                + (crr != null ? " | CRR: " + crr : "")
                + (tgt != null ? " | Target: " + tgt : "")
                + (rrr != null ? " | RRR: " + rrr : "")
                + " | Scores: " + snap.getOrDefault("scores_json", "[]");
    }
}
