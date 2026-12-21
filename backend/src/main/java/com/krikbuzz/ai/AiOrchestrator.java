package com.krikbuzz.ai;

import com.krikbuzz.ai.AiService.BallCommentaryInput;
import com.krikbuzz.ai.AiService.CommentaryBatchItem;
import com.krikbuzz.ai.AiService.SummaryDraft;
import com.krikbuzz.common.AppProperties;
import com.krikbuzz.match.BallRepository;
import com.krikbuzz.realtime.RealtimePublisher;
import com.krikbuzz.scoring.BallRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Coordinates async AI commentary batching, hash caching, commentary upgrades,
 * and innings summaries. Never invoked synchronously on the live ball broadcast path.
 */
@Service
public class AiOrchestrator {
    private static final Logger log = LoggerFactory.getLogger(AiOrchestrator.class);

    private final AiService aiService;
    private final CommentaryRepository commentaryRepository;
    private final InningsSummaryRepository summaryRepository;
    private final BallRepository ballRepository;
    private final MatchFactsService matchFactsService;
    private final RealtimePublisher realtimePublisher;
    private final JsonMapper jsonMapper;
    private final AppProperties properties;

    // Fast in-memory L1 cache for ballHash -> lang -> line
    private final ConcurrentHashMap<String, Map<String, String>> hashCache = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<PendingBall> pendingBatch = new ConcurrentLinkedDeque<>();
    private final Object batchLock = new Object();

    private record PendingBall(String matchId, long seq, String hash, BallRecord ball) {}

    public AiOrchestrator(
            AiService aiService,
            CommentaryRepository commentaryRepository,
            InningsSummaryRepository summaryRepository,
            BallRepository ballRepository,
            MatchFactsService matchFactsService,
            RealtimePublisher realtimePublisher,
            JsonMapper jsonMapper,
            AppProperties properties
    ) {
        this.aiService = aiService;
        this.commentaryRepository = commentaryRepository;
        this.summaryRepository = summaryRepository;
        this.ballRepository = ballRepository;
        this.matchFactsService = matchFactsService;
        this.realtimePublisher = realtimePublisher;
        this.jsonMapper = jsonMapper;
        this.properties = properties;
    }

    /**
     * Synchronously resolves the instant line for a ball (cached Gemini line if ready, else template).
     * Never blocks on network I/O.
     */
    public String instantCommentaryFor(BallRecord ball) {
        String hash = AiGuards.ballHash(ball);
        Map<String, String> cached = hashCache.get(hash);
        if (cached != null && cached.containsKey("en")) {
            return cached.get("en");
        }
        return AiGuards.templateCommentary(ball);
    }

    @Async
    public void onBallCommittedAsync(BallRecord ball, String instantLine) {
        String hash = AiGuards.ballHash(ball);
        // Check DB hash cache first
        if (!hashCache.containsKey(hash)) {
            commentaryRepository.findFirstByBallHashAndLangAndSource(hash, "en", "gemini")
                    .ifPresent(entity -> {
                        Map<String, String> langs = new ConcurrentHashMap<>();
                        langs.put("en", entity.getLine());
                        hashCache.put(hash, langs);
                    });
        }

        Map<String, String> cached = hashCache.get(hash);
        if (cached != null && cached.containsKey("en")) {
            String line = cached.get("en");
            persistCommentaryRecord(ball.matchId(), ball.seq(), hash, "en", line, "gemini");
            if (!line.equals(instantLine)) {
                ballRepository.updateCommentary(ball.matchId(), ball.seq(), line);
                realtimePublisher.publishCommentary(ball.matchId(), ball.seq(), line, "en", "gemini");
            }
            cached.forEach((lang, l) -> {
                if (!"en".equals(lang)) {
                    persistCommentaryRecord(ball.matchId(), ball.seq(), hash, lang, l, "gemini");
                    realtimePublisher.publishCommentary(ball.matchId(), ball.seq(), l, lang, "gemini");
                }
            });
            return;
        }

        // Persist baseline template immediately so every ball always has a stored line
        persistCommentaryRecord(ball.matchId(), ball.seq(), hash, "en", instantLine, "template");

        if (!properties.ai().hasApiKey()) {
            return;
        }

        List<PendingBall> toProcess = null;
        int batchSize = Math.max(5, properties.ai().commentaryBatchSize());
        synchronized (batchLock) {
            pendingBatch.addLast(new PendingBall(ball.matchId(), ball.seq(), hash, ball));
            if (pendingBatch.size() >= batchSize) {
                toProcess = new ArrayList<>(batchSize);
                for (int i = 0; i < batchSize && !pendingBatch.isEmpty(); i++) {
                    toProcess.add(pendingBatch.pollFirst());
                }
            }
        }
        if (toProcess != null && !toProcess.isEmpty()) {
            processCommentaryBatch(toProcess);
        }
    }

    private void processCommentaryBatch(List<PendingBall> batch) {
        Map<String, PendingBall> byHash = new LinkedHashMap<>();
        List<BallCommentaryInput> inputs = new ArrayList<>(batch.size());
        for (PendingBall pb : batch) {
            if (byHash.containsKey(pb.hash())) {
                continue;
            }
            byHash.put(pb.hash(), pb);
            BallRecord b = pb.ball();
            inputs.add(new BallCommentaryInput(
                    pb.hash(), b.innings(), b.overNo(), b.ballInOver(),
                    b.striker(), b.bowler(), b.runsBat(), b.extras(), b.extraType().wire(),
                    b.isLegal(), b.wicketType(), b.playerOut(), b.fielder(), b.shotZone(), b.isFreeHit()
            ));
        }

        List<CommentaryBatchItem> generated = aiService.generateCommentaryBatch(inputs);
        for (CommentaryBatchItem item : generated) {
            PendingBall pb = byHash.get(item.ballHash());
            if (pb == null) {
                continue;
            }
            if (AiGuards.commentaryAgreesWithBall(pb.ball(), item.en())) {
                Map<String, String> langs = hashCache.computeIfAbsent(pb.hash(), k -> new ConcurrentHashMap<>());
                langs.put("en", item.en());
                persistCommentaryRecord(pb.matchId(), pb.seq(), pb.hash(), "en", item.en(), "gemini");
                realtimePublisher.publishCommentary(pb.matchId(), pb.seq(), item.en(), "en", "gemini");
                if (item.hi() != null && !item.hi().isBlank()) {
                    langs.put("hi", item.hi());
                    persistCommentaryRecord(pb.matchId(), pb.seq(), pb.hash(), "hi", item.hi(), "gemini");
                    realtimePublisher.publishCommentary(pb.matchId(), pb.seq(), item.hi(), "hi", "gemini");
                }
                if (item.te() != null && !item.te().isBlank()) {
                    langs.put("te", item.te());
                    persistCommentaryRecord(pb.matchId(), pb.seq(), pb.hash(), "te", item.te(), "gemini");
                    realtimePublisher.publishCommentary(pb.matchId(), pb.seq(), item.te(), "te", "gemini");
                }
            }
        }
    }

    @Async
    public void generateAndBroadcastInningsSummary(String matchId, int gameNo, int innings) {
        try {
            if (summaryRepository.findByMatchIdAndGameNoAndInnings(matchId, gameNo, innings).isPresent()) {
                return;
            }
            Map<String, Object> facts = matchFactsService.computeInningsSummaryFacts(matchId, gameNo, innings);
            SummaryDraft draft = aiService.generateInningsSummary(facts);
            String factsJson = jsonMapper.writeValueAsString(facts);
            List<String> allowedNames = matchFactsService.allPlayerNamesForMatch(matchId);

            boolean valid = draft.highlights().size() == 3
                    && AiGuards.answerGroundedInFacts(draft.summary(), factsJson, allowedNames)
                    && draft.highlights().stream().allMatch(h -> AiGuards.answerGroundedInFacts(h, factsJson, allowedNames));
            if (!valid) {
                draft = AiGuards.templateSummary(facts);
            }

            String highlightsJson = jsonMapper.writeValueAsString(draft.highlights());
            InningsSummaryEntity entity = new InningsSummaryEntity(
                    matchId, gameNo, innings, draft.summary(), highlightsJson, draft.source()
            );
            summaryRepository.save(entity);

            realtimePublisher.publishSummary(matchId, Map.of(
                    "gameNo", gameNo,
                    "innings", innings,
                    "summary", draft.summary(),
                    "highlights", draft.highlights(),
                    "source", draft.source()
            ));
        } catch (Exception ex) {
            log.warn("Failed generating innings summary for {} game {} inn {}: {}", matchId, gameNo, innings, ex.getMessage());
        }
    }

    @Transactional
    protected void persistCommentaryRecord(String matchId, long seq, String hash, String lang, String line, String source) {
        commentaryRepository.findByMatchIdAndSeqAndLang(matchId, seq, lang)
                .ifPresentOrElse(
                        existing -> {
                            existing.setLine(line);
                            existing.setSource(source);
                            commentaryRepository.save(existing);
                        },
                        () -> commentaryRepository.save(new CommentaryEntity(matchId, seq, hash, lang, line, source))
                );
    }
}
