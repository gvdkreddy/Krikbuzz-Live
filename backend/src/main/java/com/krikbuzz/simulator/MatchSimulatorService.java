package com.krikbuzz.simulator;

import com.krikbuzz.ai.AiOrchestrator;
import com.krikbuzz.common.AppProperties;
import com.krikbuzz.match.*;
import com.krikbuzz.prediction.PredictionService;
import com.krikbuzz.realtime.RealtimePublisher;
import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ScoringEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Automated infinite T20 ball simulator.
 * - Order strictly: acquire DB lock -> assign seq -> commit ball & prediction lock/settle -> publish -> async AI.
 * - Resumes seamlessly from PostgreSQL on restart with zero duplicate or skipped seq.
 * - With two instances, RedisLeadershipLock guarantees exactly one instance ticks.
 */
@Service
public class MatchSimulatorService {
    private static final Logger log = LoggerFactory.getLogger(MatchSimulatorService.class);
    private static final Duration LEADER_TTL = Duration.ofSeconds(8);

    private final AppProperties properties;
    private final LeadershipLock leadershipLock;
    private final MatchRepository matchRepository;
    private final GameRepository gameRepository;
    private final PlayerRepository playerRepository;
    private final BallRepository ballRepository;
    private final MatchAdvisoryLock advisoryLock;
    private final MatchService matchService;
    private final PredictionService predictionService;
    private final RealtimePublisher realtimePublisher;
    private final AiOrchestrator aiOrchestrator;
    private final TransactionTemplate transactionTemplate;

    private final AtomicBoolean paused = new AtomicBoolean(false);
    private volatile boolean isCurrentlyLeader = false;
    private volatile long currentFencingToken = 0L;

    public MatchSimulatorService(
            AppProperties properties,
            LeadershipLock leadershipLock,
            MatchRepository matchRepository,
            GameRepository gameRepository,
            PlayerRepository playerRepository,
            BallRepository ballRepository,
            MatchAdvisoryLock advisoryLock,
            MatchService matchService,
            PredictionService predictionService,
            RealtimePublisher realtimePublisher,
            AiOrchestrator aiOrchestrator,
            TransactionTemplate transactionTemplate
    ) {
        this.properties = properties;
        this.leadershipLock = leadershipLock;
        this.matchRepository = matchRepository;
        this.gameRepository = gameRepository;
        this.playerRepository = playerRepository;
        this.ballRepository = ballRepository;
        this.advisoryLock = advisoryLock;
        this.matchService = matchService;
        this.predictionService = predictionService;
        this.realtimePublisher = realtimePublisher;
        this.aiOrchestrator = aiOrchestrator;
        this.transactionTemplate = transactionTemplate;
    }

    @Scheduled(
            fixedRateString = "${app.simulator.interval-ms:2500}",
            initialDelay = 2500
    )
    public void scheduledTick() {
        if (!properties.simulator().enabled() || paused.get()) {
            return;
        }
        String matchId = properties.simulator().matchId();
        LeadershipLock.Lease lease = leadershipLock.acquireOrRenew("sim:" + matchId, LEADER_TTL);
        if (!lease.leader()) {
            if (isCurrentlyLeader) {
                log.info("Lost simulator leadership for match {}", matchId);
            }
            isCurrentlyLeader = false;
            return;
        }
        if (!isCurrentlyLeader) {
            log.info("Acquired simulator leadership for match {} (fence={})", matchId, lease.fencingToken());
        }
        isCurrentlyLeader = true;
        currentFencingToken = lease.fencingToken();

        try {
            stepMatch(matchId, 1);
        } catch (Exception ex) {
            log.warn("Simulator tick failed for match {}: {}", matchId, ex.getMessage());
        }
    }

    public List<BallMessage> stepMatch(String matchId, int count) {
        int safeCount = Math.min(Math.max(count, 1), 24);
        List<BallMessage> produced = new ArrayList<>(safeCount);
        for (int i = 0; i < safeCount; i++) {
            CommitOutcome outcome = transactionTemplate.execute(status -> commitOneBall(matchId));
            if (outcome == null) {
                break;
            }
            // Publish ONLY after the DB transaction has committed.
            realtimePublisher.publishBall(outcome.ballMessage());
            predictionService.broadcastAfterCommit(matchId, outcome.settlement());
            produced.add(outcome.ballMessage());

            // AI is strictly asynchronous and never blocks the live ball feed.
            aiOrchestrator.onBallCommittedAsync(outcome.ballRecord(), outcome.ballRecord().commentary());
            if (outcome.inningsCompleted()) {
                aiOrchestrator.generateAndBroadcastInningsSummary(matchId, outcome.ballRecord().gameNo(), outcome.ballRecord().innings());
            }
        }
        return produced;
    }

    private record CommitOutcome(
            BallRecord ballRecord,
            BallMessage ballMessage,
            PredictionService.SettlementResult settlement,
            boolean inningsCompleted
    ) {}

    private CommitOutcome commitOneBall(String matchId) {
        // Strict serialization per match across all instances
        advisoryLock.lockMatch(matchId);

        MatchEntity match = matchService.requireMatch(matchId);
        if (!"DEMO".equalsIgnoreCase(match.getSource())) {
            throw com.krikbuzz.common.ApiException.badRequest(
                    "REAL_MATCH_PROTECTED",
                    "Refusing to generate simulated deliveries for a real-world match"
            );
        }
        final int initialGameNo = match.getCurrentGameNo();
        int gameNo = initialGameNo;
        GameEntity game = gameRepository.findByMatchIdAndGameNo(matchId, initialGameNo)
                .orElseGet(() -> gameRepository.save(new GameEntity(matchId, initialGameNo, match.getTeamHomeId())));

        List<BallRecord> gameBalls = ballRepository.findByMatchIdAndGameNoOrderBySeqAsc(matchId, gameNo)
                .stream().map(BallEntity::toRecord).toList();

        // Check if current game already completed; if so, start next game_no seamlessly with no break.
        if (isGameCompleted(gameBalls, match.getOversLimit())) {
            game.setStatus("COMPLETED");
            game.setEndedAt(Instant.now());
            gameRepository.save(game);

            gameNo = gameNo + 1;
            String nextBattingFirst = (gameNo % 2 == 1) ? match.getTeamHomeId() : match.getTeamAwayId();
            game = gameRepository.save(new GameEntity(matchId, gameNo, nextBattingFirst));
            match.setCurrentGameNo(gameNo);
            matchRepository.save(match);
            gameBalls = List.of();
        }

        String battingFirstTeam = game.getBattingFirstTeamId();
        String bowlingFirstTeam = match.getTeamHomeId().equals(battingFirstTeam)
                ? match.getTeamAwayId()
                : match.getTeamHomeId();

        List<String> battingFirstPlayers = playerRepository.findByTeamIdOrderByBattingOrderAsc(battingFirstTeam)
                .stream().map(PlayerEntity::getName).toList();
        List<String> bowlingFirstPlayers = playerRepository.findByTeamIdOrderByBattingOrderAsc(bowlingFirstTeam)
                .stream().map(PlayerEntity::getName).toList();

        long nextSeq = ballRepository.findMaxSeq(matchId) + 1;
        BallRecord generated = SeededMatchScript.generateNextBall(
                properties.simulator().seed(),
                matchId,
                gameNo,
                nextSeq,
                match.getOversLimit(),
                gameBalls,
                battingFirstPlayers,
                bowlingFirstPlayers
        );

        String instantLine = aiOrchestrator.instantCommentaryFor(generated);
        BallRecord withCommentary = new BallRecord(
                generated.matchId(), generated.gameNo(), generated.seq(),
                generated.innings(), generated.overNo(), generated.ballInOver(),
                generated.striker(), generated.nonStriker(), generated.bowler(),
                generated.runsBat(), generated.extras(), generated.extraType(),
                generated.isLegal(), generated.wicketType(), generated.playerOut(),
                generated.fielder(), generated.shotZone(), generated.isFreeHit(),
                instantLine, generated.createdAt()
        );

        ballRepository.saveAndFlush(BallEntity.fromRecord(withCommentary));

        List<BallRecord> updatedGameBalls = new ArrayList<>(gameBalls.size() + 1);
        updatedGameBalls.addAll(gameBalls);
        updatedGameBalls.add(withCommentary);

        // Compute innings completion & over completion
        int inn1Runs = updatedGameBalls.stream().filter(b -> b.innings() == 1).mapToInt(BallRecord::totalRuns).sum();
        List<BallRecord> activeInningsBalls = updatedGameBalls.stream()
                .filter(b -> b.innings() == withCommentary.innings()).toList();
        int activeRuns = activeInningsBalls.stream().mapToInt(BallRecord::totalRuns).sum();
        int activeWkts = (int) activeInningsBalls.stream().filter(BallRecord::isWicket).count();
        int activeLegal = (int) activeInningsBalls.stream().filter(BallRecord::isLegal).count();
        Integer target = withCommentary.innings() == 2 ? inn1Runs + 1 : null;

        boolean inningsCompleted = ScoringEngine.isInningsComplete(activeRuns, activeWkts, activeLegal, target, match.getOversLimit());
        boolean gameCompleted = withCommentary.innings() == 2 && inningsCompleted;
        int legalInOver = (int) activeInningsBalls.stream()
                .filter(b -> b.overNo() == withCommentary.overNo() && b.isLegal()).count();
        boolean overCompleted = withCommentary.isLegal() && legalInOver == 6;

        if (gameCompleted) {
            game.setStatus("COMPLETED");
            game.setEndedAt(Instant.now());
            if (target != null && activeRuns >= target) {
                game.setWinnerTeamId(bowlingFirstTeam);
            } else if (target != null && activeRuns < target - 1) {
                game.setWinnerTeamId(battingFirstTeam);
            }
            gameRepository.save(game);
        }

        // Lock & settle predictions in the exact same transaction!
        var settlement = predictionService.settleOnBallCommitted(
                match, withCommentary, activeInningsBalls, overCompleted, inningsCompleted, gameCompleted
        );
        BallMessage ballMessage = matchService.computeSingleBallMessage(match, updatedGameBalls, withCommentary);
        return new CommitOutcome(withCommentary, ballMessage, settlement, inningsCompleted);
    }

    private static boolean isGameCompleted(List<BallRecord> gameBalls, int oversLimit) {
        if (gameBalls.isEmpty()) {
            return false;
        }
        int inn1Runs = 0;
        int inn2Runs = 0;
        int inn2Wkts = 0;
        int inn2Legal = 0;
        boolean hasInn2 = false;
        for (BallRecord b : gameBalls) {
            if (b.innings() == 1) {
                inn1Runs += b.totalRuns();
            } else {
                hasInn2 = true;
                inn2Runs += b.totalRuns();
                if (b.isWicket()) inn2Wkts++;
                if (b.isLegal()) inn2Legal++;
            }
        }
        return hasInn2 && ScoringEngine.isInningsComplete(inn2Runs, inn2Wkts, inn2Legal, inn1Runs + 1, oversLimit);
    }

    public void setPaused(boolean value) {
        paused.set(value);
    }

    public boolean isPaused() {
        return paused.get();
    }

    public boolean isLeader() {
        return isCurrentlyLeader;
    }

    public long getFencingToken() {
        return currentFencingToken;
    }
}
