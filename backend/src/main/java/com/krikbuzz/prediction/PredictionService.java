package com.krikbuzz.prediction;

import com.krikbuzz.auth.UserPrincipal;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.*;
import com.krikbuzz.prediction.PredictionDtos.*;
import com.krikbuzz.prediction.PredictionRules.TargetWindow;
import com.krikbuzz.realtime.RealtimePublisher;
import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ScoringEngine;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class PredictionService {
    private final PredictionRepository predictionRepository;
    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;
    private final MatchAdvisoryLock advisoryLock;
    private final RealtimePublisher realtimePublisher;

    public PredictionService(
            PredictionRepository predictionRepository,
            MatchRepository matchRepository,
            BallRepository ballRepository,
            MatchAdvisoryLock advisoryLock,
            RealtimePublisher realtimePublisher
    ) {
        this.predictionRepository = predictionRepository;
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
        this.advisoryLock = advisoryLock;
        this.realtimePublisher = realtimePublisher;
    }

    @Transactional(readOnly = true)
    public TargetWindow getCurrentWindow(String matchId) {
        MatchEntity match = requireMatch(matchId);
        return computeWindowInternal(match);
    }

    @Transactional
    public PredictionView placePrediction(String matchId, UserPrincipal user, PlacePredictionRequest request) {
        if (!PredictionRules.isValidBucket(request.bucket())) {
            throw ApiException.badRequest("INVALID_BUCKET", "Bucket must be one of: 0-5, 6-10, 11+");
        }

        // Acquire the exact same advisory lock used when inserting balls so no late prediction can slip in.
        advisoryLock.lockMatch(matchId);
        MatchEntity match = requireMatch(matchId);
        if ("REAL".equalsIgnoreCase(match.getSource()) && !match.isBbbEnabled()) {
            throw ApiException.conflict(
                    "REAL_BBB_UNAVAILABLE",
                    "Over-by-over predictions require live ball-by-ball data, which is unavailable for this real match on the current free feed. Try the DEMO arena to test live over predictions."
            );
        }
        TargetWindow window = computeWindowInternal(match);

        int reqInnings = request.innings();
        int reqOver = request.over();

        if (reqInnings != window.innings() || reqOver != window.over()) {
            // Check whether the requested over has already started (locked) vs not open yet
            boolean alreadyStarted = ballRepository.existsByMatchIdAndGameNoAndInningsAndOverNo(
                    matchId, match.getCurrentGameNo(), reqInnings, reqOver);
            if (alreadyStarted || isEarlierThan(reqInnings, reqOver, window.innings(), window.over())) {
                throw ApiException.conflict("PREDICTION_LOCKED",
                        "Over " + reqOver + " of innings " + reqInnings + " is already locked");
            }
            throw ApiException.conflict("WINDOW_NOT_OPEN",
                    "Only the next over is open: innings " + window.innings() + ", over " + window.over());
        }

        // Double-check DB in case first ball of target over already exists in current gameNo
        if (window.gameNo() == match.getCurrentGameNo()
                && ballRepository.existsByMatchIdAndGameNoAndInningsAndOverNo(matchId, window.gameNo(), reqInnings, reqOver)) {
            throw ApiException.conflict("PREDICTION_LOCKED", "This over has already started and is locked");
        }

        if (predictionRepository.findByMatchIdAndGameNoAndUserIdAndInningsAndOverNo(
                matchId, window.gameNo(), user.id(), reqInnings, reqOver).isPresent()) {
            throw ApiException.conflict("DUPLICATE_PREDICTION", "You have already predicted this over");
        }

        PredictionEntity entity = new PredictionEntity(
                matchId, window.gameNo(), user.id(), reqInnings, reqOver, request.bucket()
        );
        try {
            entity = predictionRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.conflict("DUPLICATE_PREDICTION", "You have already predicted this over");
        }
        return PredictionView.from(entity);
    }

    /**
     * Called inside the same transaction as ball insertion (under MatchAdvisoryLock).
     * Idempotently scores completed overs and voids unstarted overs on early innings end.
     */
    public SettlementResult settleOnBallCommitted(
            MatchEntity match,
            BallRecord committedBall,
            List<BallRecord> activeInningsBalls,
            boolean overCompleted,
            boolean inningsCompleted,
            boolean gameCompleted
    ) {
        int gameNo = committedBall.gameNo();
        int innings = committedBall.innings();
        int overNo = committedBall.overNo();
        boolean scoredAny = false;

        if (overCompleted || inningsCompleted) {
            List<PredictionEntity> pending = predictionRepository
                    .findByMatchIdAndGameNoAndInningsAndOverNoAndStatus(
                            match.getId(), gameNo, innings, overNo, "PENDING");
            if (!pending.isEmpty()) {
                int overRuns = activeInningsBalls.stream()
                        .filter(b -> b.overNo() == overNo)
                        .mapToInt(BallRecord::totalRuns)
                        .sum();
                String actualBucket = PredictionRules.bucketForRuns(overRuns);
                Instant now = Instant.now();
                for (PredictionEntity p : pending) {
                    p.setActualRuns(overRuns);
                    p.setActualBucket(actualBucket);
                    p.setPoints(PredictionRules.pointsFor(p.getBucket(), actualBucket));
                    p.setStatus("SCORED");
                    p.setScoredAt(now);
                }
                predictionRepository.saveAll(pending);
                scoredAny = true;
            }
        }

        if (inningsCompleted) {
            List<PredictionEntity> unstarted = predictionRepository
                    .findByMatchIdAndGameNoAndInningsAndOverNoGreaterThanAndStatus(
                            match.getId(), gameNo, innings, overNo, "PENDING");
            if (!unstarted.isEmpty()) {
                Instant now = Instant.now();
                for (PredictionEntity p : unstarted) {
                    p.setStatus("VOID");
                    p.setPoints(0);
                    p.setScoredAt(now);
                }
                predictionRepository.saveAll(unstarted);
            }
        }

        int legalInOver = (int) activeInningsBalls.stream()
                .filter(b -> b.overNo() == overNo && b.isLegal())
                .count();
        TargetWindow window = PredictionRules.computeTargetWindow(
                gameNo, innings, overNo, legalInOver, inningsCompleted, gameCompleted, true, match.getOversLimit()
        );
        return new SettlementResult(scoredAny, window);
    }

    public record SettlementResult(boolean leaderboardChanged, TargetWindow nextWindow) {}

    @Transactional(readOnly = true)
    public LeaderboardResponse getLeaderboard(String matchId, UserPrincipal currentUser) {
        requireMatch(matchId);
        List<PredictionRepository.LeaderboardRow> rows = predictionRepository.findLeaderboard(matchId);
        List<LeaderboardEntry> top20 = new ArrayList<>();
        LeaderboardEntry userEntry = null;

        for (int i = 0; i < rows.size(); i++) {
            PredictionRepository.LeaderboardRow r = rows.get(i);
            LeaderboardEntry entry = new LeaderboardEntry(
                    i + 1,
                    r.getUserId(),
                    r.getUserName(),
                    r.getPoints() != null ? r.getPoints() : 0L,
                    r.getExactHits() != null ? r.getExactHits() : 0L,
                    r.getTotalPredictions() != null ? r.getTotalPredictions() : 0L
            );
            if (i < 20) {
                top20.add(entry);
            }
            if (currentUser != null && currentUser.id().equals(r.getUserId())) {
                userEntry = entry;
            }
        }
        return new LeaderboardResponse(matchId, top20, userEntry);
    }

    @Transactional(readOnly = true)
    public List<PredictionView> getMyPredictions(String matchId, UserPrincipal user) {
        requireMatch(matchId);
        return predictionRepository.findTop30ByMatchIdAndUserIdOrderByCreatedAtDesc(matchId, user.id())
                .stream().map(PredictionView::from).toList();
    }

    public void broadcastAfterCommit(String matchId, SettlementResult settlement) {
        realtimePublisher.publishPredictionWindow(matchId, settlement.nextWindow());
        if (settlement.leaderboardChanged()) {
            realtimePublisher.publishLeaderboard(matchId, getLeaderboard(matchId, null));
        }
    }

    private TargetWindow computeWindowInternal(MatchEntity match) {
        int gameNo = match.getCurrentGameNo();
        List<BallEntity> gameBalls = ballRepository.findByMatchIdAndGameNoOrderBySeqAsc(match.getId(), gameNo);
        if (gameBalls.isEmpty()) {
            return PredictionRules.computeTargetWindow(gameNo, 1, 0, 0, false, false, false, match.getOversLimit());
        }
        List<BallRecord> records = gameBalls.stream().map(BallEntity::toRecord).toList();
        BallRecord last = records.get(records.size() - 1);
        int inn1Runs = records.stream().filter(b -> b.innings() == 1).mapToInt(BallRecord::totalRuns).sum();
        List<BallRecord> activeBalls = records.stream().filter(b -> b.innings() == last.innings()).toList();
        int activeRuns = activeBalls.stream().mapToInt(BallRecord::totalRuns).sum();
        int activeWkts = (int) activeBalls.stream().filter(BallRecord::isWicket).count();
        int activeLegal = (int) activeBalls.stream().filter(BallRecord::isLegal).count();
        Integer target = last.innings() == 2 ? inn1Runs + 1 : null;
        boolean innDone = ScoringEngine.isInningsComplete(activeRuns, activeWkts, activeLegal, target, match.getOversLimit());
        boolean gameDone = last.innings() == 2 && innDone;
        int legalInOver = (int) activeBalls.stream().filter(b -> b.overNo() == last.overNo() && b.isLegal()).count();
        return PredictionRules.computeTargetWindow(
                gameNo, last.innings(), last.overNo(), legalInOver, innDone, gameDone, true, match.getOversLimit()
        );
    }

    private MatchEntity requireMatch(String matchId) {
        return matchRepository.findById(matchId)
                .orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "Unknown match: " + matchId));
    }

    private static boolean isEarlierThan(int innA, int overA, int innB, int overB) {
        if (innA != innB) {
            return innA < innB;
        }
        return overA < overB;
    }
}
