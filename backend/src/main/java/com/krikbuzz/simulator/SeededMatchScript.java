package com.krikbuzz.simulator;

import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ExtraType;
import com.krikbuzz.scoring.ScoringEngine;

import java.time.Instant;
import java.util.*;

/**
 * Deterministic T20 ball generator using a fixed seed across a pool of 4 repeatable games
 * so AI commentary can be hash-cached across infinite loops.
 */
public final class SeededMatchScript {
    private static final int SCRIPT_POOL_SIZE = 4;
    private static final String[] SHOT_ZONES = {
            "cover", "mid_off", "mid_on", "mid_wicket", "square_leg", "fine_leg", "third_man", "point", "long_on", "long_off"
    };
    private static final String[] BOWLER_WICKET_TYPES = {"caught", "caught", "bowled", "lbw", "stumped", "hit_wicket"};

    private SeededMatchScript() {}

    public static BallRecord generateNextBall(
            long baseSeed,
            String matchId,
            int gameNo,
            long nextSeq,
            int oversLimit,
            List<BallRecord> gameBallsSoFar,
            List<String> battingFirstPlayers,
            List<String> bowlingFirstPlayers
    ) {
        int scriptIndex = Math.floorMod(gameNo - 1, SCRIPT_POOL_SIZE);
        // Derive a deterministic RNG seeded solely by (baseSeed, scriptIndex, ballIndexInGame)
        int ballIndex = gameBallsSoFar.size();
        Random rng = new Random(baseSeed ^ (scriptIndex * 1_000_003L) ^ (ballIndex * 9_973L));

        int inn1Runs = 0;
        List<BallRecord> inn1Balls = new ArrayList<>();
        List<BallRecord> inn2Balls = new ArrayList<>();
        for (BallRecord b : gameBallsSoFar) {
            if (b.innings() == 1) {
                inn1Balls.add(b);
                inn1Runs += b.totalRuns();
            } else {
                inn2Balls.add(b);
            }
        }

        int inn1Wkts = (int) inn1Balls.stream().filter(BallRecord::isWicket).count();
        int inn1Legal = (int) inn1Balls.stream().filter(BallRecord::isLegal).count();
        boolean inn1Done = ScoringEngine.isInningsComplete(inn1Runs, inn1Wkts, inn1Legal, null, oversLimit);

        int innings = inn1Done ? 2 : 1;
        List<BallRecord> activeBalls = innings == 1 ? inn1Balls : inn2Balls;
        List<String> batters = innings == 1 ? battingFirstPlayers : bowlingFirstPlayers;
        List<String> fielders = innings == 1 ? bowlingFirstPlayers : battingFirstPlayers;

        // Reconstruct current over, ballInOver, striker, nonStriker, freeHit, and dismissed players
        int legalSoFar = (int) activeBalls.stream().filter(BallRecord::isLegal).count();
        int overNo = (legalSoFar / 6) + 1;
        int ballsInCurrentOver = (int) activeBalls.stream().filter(b -> b.overNo() == overNo).count();
        int ballInOver = ballsInCurrentOver + 1;

        Set<String> dismissed = new HashSet<>();
        for (BallRecord b : activeBalls) {
            if (b.isWicket()) {
                dismissed.add(b.playerOut() != null ? b.playerOut() : b.striker());
            }
        }

        String striker = batters.get(0);
        String nonStriker = batters.get(1);
        int nextBatterIdx = 2;
        boolean freeHit = false;

        if (!activeBalls.isEmpty()) {
            BallRecord prev = activeBalls.get(activeBalls.size() - 1);
            striker = prev.striker();
            nonStriker = prev.nonStriker();
            freeHit = ScoringEngine.nextBallIsFreeHit(prev.isFreeHit(), prev.extraType());

            // Bring in next batter if previous ball was a wicket
            if (prev.isWicket()) {
                String out = prev.playerOut() != null ? prev.playerOut() : prev.striker();
                nextBatterIdx = findNextBatterIndex(batters, dismissed, striker, nonStriker);
                String incoming = batters.get(Math.min(nextBatterIdx, batters.size() - 1));
                if (out.equals(striker)) {
                    striker = incoming;
                } else {
                    nonStriker = incoming;
                }
            }

            boolean prevEndedOver = prev.isLegal()
                    && activeBalls.stream().filter(b -> b.overNo() == prev.overNo() && b.isLegal()).count() == 6;
            String[] rotated = ScoringEngine.rotateStrikeAfterBall(striker, nonStriker, prev.runsRunByBatters(), prevEndedOver);
            striker = rotated[0];
            nonStriker = rotated[1];
        }

        // Rotate bowler among the last 5 specialists/all-rounders in the fielding XI
        List<String> bowlingPool = fielders.subList(Math.max(0, fielders.size() - 5), fielders.size());
        String bowler = bowlingPool.get((overNo - 1) % bowlingPool.size());

        // Weighted realistic T20 outcome distribution
        double roll = rng.nextDouble();
        int runsBat = 0;
        int extras = 0;
        ExtraType extraType = ExtraType.NONE;
        String wicketType = null;
        String playerOut = null;
        String fielder = null;
        String shotZone = SHOT_ZONES[rng.nextInt(SHOT_ZONES.length)];

        // Slightly more aggressive scoring in death overs (16-20)
        double aggression = overNo >= 16 ? 0.04 : (overNo <= 6 ? 0.02 : 0.0);

        if (roll < 0.28 - aggression) {
            runsBat = 0; // dot
        } else if (roll < 0.62 - aggression) {
            runsBat = 1;
        } else if (roll < 0.72) {
            runsBat = 2;
        } else if (roll < 0.735) {
            runsBat = 3;
        } else if (roll < 0.845 + (aggression * 0.5)) {
            runsBat = 4;
        } else if (roll < 0.90 + aggression) {
            runsBat = 6;
        } else if (roll < 0.935) {
            extraType = ExtraType.WIDE;
            extras = rng.nextDouble() < 0.12 ? 2 : 1;
            shotZone = null;
        } else if (roll < 0.95) {
            extraType = ExtraType.NO_BALL;
            extras = 1;
            runsBat = rng.nextDouble() < 0.3 ? 4 : (rng.nextDouble() < 0.5 ? 1 : 0);
        } else if (roll < 0.96) {
            extraType = ExtraType.BYE;
            extras = rng.nextDouble() < 0.25 ? 2 : 1;
            shotZone = null;
        } else if (roll < 0.97) {
            extraType = ExtraType.LEG_BYE;
            extras = rng.nextDouble() < 0.25 ? 2 : 1;
            shotZone = null;
        } else {
            // Wicket delivery (on a free hit, only run-out can occur)
            if (freeHit) {
                wicketType = "run_out";
                playerOut = rng.nextBoolean() ? striker : nonStriker;
                fielder = fielders.get(rng.nextInt(fielders.size()));
                runsBat = rng.nextDouble() < 0.5 ? 1 : 0;
            } else {
                if (rng.nextDouble() < 0.15) {
                    wicketType = "run_out";
                    playerOut = rng.nextBoolean() ? striker : nonStriker;
                    fielder = fielders.get(rng.nextInt(fielders.size()));
                } else {
                    wicketType = BOWLER_WICKET_TYPES[rng.nextInt(BOWLER_WICKET_TYPES.length)];
                    playerOut = striker;
                    if ("caught".equals(wicketType)) {
                        fielder = fielders.get(rng.nextInt(fielders.size()));
                    } else if ("stumped".equals(wicketType)) {
                        fielder = fielders.get(Math.min(2, fielders.size() - 1));
                    }
                }
            }
        }

        boolean isLegal = extraType.isLegalDelivery();
        return new BallRecord(
                matchId,
                gameNo,
                nextSeq,
                innings,
                overNo,
                ballInOver,
                striker,
                nonStriker,
                bowler,
                runsBat,
                extras,
                extraType,
                isLegal,
                wicketType,
                playerOut,
                fielder,
                shotZone,
                freeHit,
                null,
                Instant.now()
        );
    }

    private static int findNextBatterIndex(List<String> batters, Set<String> dismissed, String striker, String nonStriker) {
        for (int i = 0; i < batters.size(); i++) {
            String candidate = batters.get(i);
            if (!dismissed.contains(candidate) && !candidate.equals(striker) && !candidate.equals(nonStriker)) {
                return i;
            }
        }
        return batters.size() - 1;
    }
}
