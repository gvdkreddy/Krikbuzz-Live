package com.krikbuzz.scoring;

import com.krikbuzz.scoring.ScorecardModels.*;

import java.util.*;

/**
 * Pure Java cricket scoring engine. Zero Spring dependencies.
 * All totals, cards, extras, partnerships, fall of wickets and reconciliation
 * checks are derived strictly from the stored ball sequence.
 */
public final class ScoringEngine {
    public static final int DEFAULT_OVERS_LIMIT = 20;
    public static final int MAX_WICKETS = 10;

    private ScoringEngine() {}

    public static String formatOvers(int legalBalls) {
        int completedOvers = legalBalls / 6;
        int remBalls = legalBalls % 6;
        return completedOvers + "." + remBalls;
    }

    public static double roundTwo(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public static double computeRunRate(int runs, int legalBalls) {
        if (legalBalls <= 0) {
            return 0.0;
        }
        return roundTwo((runs * 6.0) / legalBalls);
    }

    public static Double computeRequiredRunRate(int runs, int legalBalls, Integer target, int oversLimit) {
        if (target == null) {
            return null;
        }
        int needed = target - runs;
        if (needed <= 0) {
            return 0.0;
        }
        int remainingBalls = Math.max(0, oversLimit * 6 - legalBalls);
        if (remainingBalls == 0) {
            return roundTwo(needed * 6.0);
        }
        return roundTwo((needed * 6.0) / remainingBalls);
    }

    public static boolean isInningsComplete(int runs, int wickets, int legalBalls, Integer target, int oversLimit) {
        if (wickets >= MAX_WICKETS) {
            return true;
        }
        if (legalBalls >= oversLimit * 6) {
            return true;
        }
        return target != null && runs >= target;
    }

    public static String inningsEndReason(int runs, int wickets, int legalBalls, Integer target, int oversLimit) {
        if (target != null && runs >= target) {
            return "Target chased";
        }
        if (wickets >= MAX_WICKETS) {
            return "All out";
        }
        if (legalBalls >= oversLimit * 6) {
            return "Overs completed";
        }
        return null;
    }

    public static ScoreSnapshot snapshotAfterBalls(List<BallRecord> inningsBalls, Integer target, int oversLimit) {
        int runs = 0;
        int wickets = 0;
        int legalBalls = 0;
        for (BallRecord b : inningsBalls) {
            runs += b.totalRuns();
            if (b.isWicket()) {
                wickets++;
            }
            if (b.isLegal()) {
                legalBalls++;
            }
        }
        return new ScoreSnapshot(
                runs,
                wickets,
                formatOvers(legalBalls),
                computeRunRate(runs, legalBalls),
                target,
                computeRequiredRunRate(runs, legalBalls, target, oversLimit)
        );
    }

    /**
     * Given the pre-ball state of an innings delivery, compute whether the NEXT delivery
     * will be a free hit. A no-ball grants a free hit; a wide or another no-ball bowled
     * on a free hit carries the free hit forward.
     */
    public static boolean nextBallIsFreeHit(boolean currentWasFreeHit, ExtraType extraType) {
        if (extraType == ExtraType.NO_BALL) {
            return true;
        }
        return currentWasFreeHit && extraType == ExtraType.WIDE;
    }

    /**
     * Computes new striker / non-striker pair after a delivery (before bringing in a new batter on wicket).
     */
    public static String[] rotateStrikeAfterBall(
            String striker,
            String nonStriker,
            int runsRunByBatters,
            boolean isOverEnd
    ) {
        String s = striker;
        String ns = nonStriker;
        if (runsRunByBatters % 2 == 1) {
            String tmp = s;
            s = ns;
            ns = tmp;
        }
        if (isOverEnd) {
            String tmp = s;
            s = ns;
            ns = tmp;
        }
        return new String[]{s, ns};
    }

    public static String formatDismissal(BallRecord b) {
        if (!b.isWicket()) {
            return "not out";
        }
        String type = b.wicketType().toLowerCase(Locale.ROOT);
        return switch (type) {
            case "bowled" -> "b " + b.bowler();
            case "lbw" -> "lbw b " + b.bowler();
            case "caught" -> (b.fielder() != null && !b.fielder().isBlank())
                    ? (b.fielder().equals(b.bowler())
                        ? "c & b " + b.bowler()
                        : "c " + b.fielder() + " b " + b.bowler())
                    : "c b " + b.bowler();
            case "stumped" -> (b.fielder() != null && !b.fielder().isBlank())
                    ? "st " + b.fielder() + " b " + b.bowler()
                    : "st b " + b.bowler();
            case "run_out" -> (b.fielder() != null && !b.fielder().isBlank())
                    ? "run out (" + b.fielder() + ")"
                    : "run out";
            case "hit_wicket" -> "hit wicket b " + b.bowler();
            default -> type.replace('_', ' ') + " b " + b.bowler();
        };
    }

    public static InningsCard buildInningsCard(
            int innings,
            String battingTeamId,
            String battingTeamName,
            String bowlingTeamId,
            String bowlingTeamName,
            List<BallRecord> balls,
            Integer target,
            int oversLimit
    ) {
        int totalRuns = 0;
        int totalWickets = 0;
        int totalLegalBalls = 0;
        int wides = 0;
        int noBalls = 0;
        int byes = 0;
        int legByes = 0;
        int penalties = 0;

        LinkedHashMap<String, MutableBatter> batters = new LinkedHashMap<>();
        LinkedHashMap<String, MutableBowler> bowlers = new LinkedHashMap<>();
        List<FallOfWicket> fow = new ArrayList<>();
        List<Partnership> partnerships = new ArrayList<>();
        LinkedHashMap<Integer, MutableOver> overs = new LinkedHashMap<>();

        String pBatter1 = null;
        String pBatter2 = null;
        int pRuns = 0;
        int pBalls = 0;
        int currentWicketNo = 1;

        for (BallRecord b : balls) {
            // Ensure batting order captures striker & non-striker as they appear
            MutableBatter striker = batters.computeIfAbsent(b.striker(), name -> new MutableBatter(name, batters.size() + 1));
            batters.computeIfAbsent(b.nonStriker(), name -> new MutableBatter(name, batters.size() + 1));
            MutableBowler bowler = bowlers.computeIfAbsent(b.bowler(), MutableBowler::new);

            if (pBatter1 == null) {
                pBatter1 = b.striker();
                pBatter2 = b.nonStriker();
            }

            totalRuns += b.totalRuns();
            pRuns += b.totalRuns();
            if (b.isLegal()) {
                totalLegalBalls++;
                pBalls++;
            }

            // Extras breakdown
            switch (b.extraType()) {
                case WIDE -> {
                    wides += b.extras();
                    bowler.wides += b.extras();
                }
                case NO_BALL -> {
                    noBalls += b.extras();
                    bowler.noBalls += b.extras();
                    striker.balls++;
                    striker.runs += b.runsBat();
                    if (b.runsBat() == 4) striker.fours++;
                    if (b.runsBat() == 6) striker.sixes++;
                }
                case BYE -> {
                    byes += b.extras();
                    striker.balls++;
                }
                case LEG_BYE -> {
                    legByes += b.extras();
                    striker.balls++;
                }
                case PENALTY -> {
                    // Penalty runs add to team total only (not batter runs/balls, not bowler runs)
                    penalties += b.extras();
                }
                case NONE -> {
                    striker.balls++;
                    striker.runs += b.runsBat();
                    if (b.runsBat() == 4) striker.fours++;
                    if (b.runsBat() == 6) striker.sixes++;
                }
            }

            // Bowler stats
            int bowlerRuns = b.bowlerRunsCharged();
            bowler.runs += bowlerRuns;
            if (b.isLegal()) {
                bowler.legalBalls++;
            }

            // Over tracking
            MutableOver mo = overs.computeIfAbsent(b.overNo(), k -> new MutableOver(k, b.bowler()));
            mo.runs += b.totalRuns();
            mo.bowlerRuns += bowlerRuns;
            if (b.isLegal()) {
                mo.legalBalls++;
            }
            if (b.isWicket()) {
                mo.wickets++;
            }
            mo.badges.add(b.badge());
            mo.cumulativeRuns = totalRuns;
            mo.cumulativeWickets = totalWickets + (b.isWicket() ? 1 : 0);

            // Wicket tracking
            if (b.isWicket()) {
                totalWickets++;
                if (b.isBowlerWicket()) {
                    bowler.wickets++;
                }
                String outName = (b.playerOut() != null && !b.playerOut().isBlank()) ? b.playerOut() : b.striker();
                MutableBatter outBatter = batters.computeIfAbsent(outName, name -> new MutableBatter(name, batters.size() + 1));
                outBatter.dismissal = formatDismissal(b);
                outBatter.notOut = false;

                fow.add(new FallOfWicket(
                        totalWickets,
                        totalRuns,
                        formatOvers(totalLegalBalls),
                        outName,
                        b.bowler(),
                        outBatter.dismissal
                ));
                partnerships.add(new Partnership(currentWicketNo, pBatter1, pBatter2, pRuns, pBalls, false));
                currentWicketNo++;
                pBatter1 = null;
                pBatter2 = null;
                pRuns = 0;
                pBalls = 0;
            }
        }

        // Active / unbroken partnership
        if (!balls.isEmpty() && (pRuns > 0 || pBalls > 0 || pBatter1 != null)) {
            if (pBatter1 == null) {
                BallRecord last = balls.get(balls.size() - 1);
                pBatter1 = last.striker();
                pBatter2 = last.nonStriker();
            }
            partnerships.add(new Partnership(currentWicketNo, pBatter1, pBatter2, pRuns, pBalls, true));
        }

        // Compute maidens: completed over (6 legal balls) with 0 runs charged to bowler
        for (MutableOver mo : overs.values()) {
            if (mo.legalBalls == 6 && mo.bowlerRuns == 0) {
                MutableBowler bw = bowlers.get(mo.bowler);
                if (bw != null) {
                    bw.maidens++;
                }
            }
        }

        List<BattingLine> battingLines = batters.values().stream()
                .sorted(Comparator.comparingInt(m -> m.order))
                .map(m -> new BattingLine(
                        m.name,
                        m.runs,
                        m.balls,
                        m.fours,
                        m.sixes,
                        m.balls > 0 ? roundTwo((m.runs * 100.0) / m.balls) : 0.0,
                        m.dismissal,
                        m.notOut,
                        m.order
                ))
                .toList();

        List<BowlingLine> bowlingLines = bowlers.values().stream()
                .map(m -> new BowlingLine(
                        m.name,
                        formatOvers(m.legalBalls),
                        m.legalBalls,
                        m.maidens,
                        m.runs,
                        m.wickets,
                        m.wides,
                        m.noBalls,
                        m.legalBalls > 0 ? roundTwo((m.runs * 6.0) / m.legalBalls) : 0.0
                ))
                .toList();

        List<OverSummary> overSummaries = overs.values().stream()
                .map(mo -> new OverSummary(
                        mo.overNo,
                        mo.bowler,
                        mo.runs,
                        mo.wickets,
                        mo.cumulativeRuns,
                        mo.cumulativeWickets,
                        List.copyOf(mo.badges)
                ))
                .toList();

        int extrasTotal = wides + noBalls + byes + legByes + penalties;
        ExtrasBreakdown extras = new ExtrasBreakdown(extrasTotal, wides, noBalls, byes, legByes, penalties);

        int battingRunsSum = battingLines.stream().mapToInt(BattingLine::runs).sum();
        int battingBallsSum = battingLines.stream().mapToInt(BattingLine::balls).sum();
        int bowlerRunsSum = bowlingLines.stream().mapToInt(BowlingLine::runs).sum();
        int noBallBallsCount = (int) balls.stream().filter(b -> b.extraType() == ExtraType.NO_BALL).count();

        ReconciliationResult reconciliation = new ReconciliationResult(
                (battingRunsSum + extrasTotal == totalRuns)
                        && (bowlerRunsSum + byes + legByes + penalties == totalRuns)
                        && (battingBallsSum - noBallBallsCount == totalLegalBalls),
                totalRuns,
                battingRunsSum + extrasTotal,
                bowlerRunsSum + byes + legByes + penalties,
                totalLegalBalls,
                battingBallsSum
        );

        boolean completed = isInningsComplete(totalRuns, totalWickets, totalLegalBalls, target, oversLimit);
        String endReason = inningsEndReason(totalRuns, totalWickets, totalLegalBalls, target, oversLimit);

        return new InningsCard(
                innings,
                battingTeamId,
                battingTeamName,
                bowlingTeamId,
                bowlingTeamName,
                totalRuns,
                totalWickets,
                formatOvers(totalLegalBalls),
                totalLegalBalls,
                computeRunRate(totalRuns, totalLegalBalls),
                target,
                computeRequiredRunRate(totalRuns, totalLegalBalls, target, oversLimit),
                completed,
                endReason,
                battingLines,
                bowlingLines,
                extras,
                fow,
                partnerships,
                overSummaries,
                reconciliation
        );
    }

    public static MatchScorecard buildMatchScorecard(
            String matchId,
            int gameNo,
            String homeId,
            String homeName,
            String awayId,
            String awayName,
            String battingFirstTeamId,
            List<BallRecord> gameBalls,
            int oversLimit
    ) {
        String secondId = homeId.equals(battingFirstTeamId) ? awayId : homeId;
        String firstName = homeId.equals(battingFirstTeamId) ? homeName : awayName;
        String secondName = homeId.equals(battingFirstTeamId) ? awayName : homeName;

        List<BallRecord> inn1Balls = gameBalls.stream().filter(b -> b.innings() == 1).toList();
        List<BallRecord> inn2Balls = gameBalls.stream().filter(b -> b.innings() == 2).toList();

        List<InningsCard> cards = new ArrayList<>();
        InningsCard card1 = buildInningsCard(1, battingFirstTeamId, firstName, secondId, secondName, inn1Balls, null, oversLimit);
        cards.add(card1);

        int currentInnings = 1;
        String status = "LIVE";
        String resultText = null;

        if (card1.completed() || !inn2Balls.isEmpty()) {
            int target = card1.runs() + 1;
            InningsCard card2 = buildInningsCard(2, secondId, secondName, battingFirstTeamId, firstName, inn2Balls, target, oversLimit);
            cards.add(card2);
            currentInnings = 2;
            if (card2.completed()) {
                status = "COMPLETED";
                if (card2.runs() >= target) {
                    int wktsLeft = MAX_WICKETS - card2.wickets();
                    resultText = secondName + " won by " + wktsLeft + " wicket" + (wktsLeft == 1 ? "" : "s");
                } else if (card2.runs() == card1.runs()) {
                    resultText = "Match tied";
                } else {
                    int margin = card1.runs() - card2.runs();
                    resultText = firstName + " won by " + margin + " run" + (margin == 1 ? "" : "s");
                }
            }
        }

        List<BallRecord> activeBalls = currentInnings == 2 ? inn2Balls : inn1Balls;
        String striker = null;
        String nonStriker = null;
        String bowler = null;
        boolean nextFreeHit = false;
        if (!activeBalls.isEmpty()) {
            BallRecord last = activeBalls.get(activeBalls.size() - 1);
            boolean overEnd = last.isLegal() && activeBalls.stream().filter(b -> b.overNo() == last.overNo() && b.isLegal()).count() == 6;
            String[] rotated = rotateStrikeAfterBall(last.striker(), last.nonStriker(), last.runsRunByBatters(), overEnd);
            striker = rotated[0];
            nonStriker = rotated[1];
            bowler = overEnd ? null : last.bowler();
            nextFreeHit = nextBallIsFreeHit(last.isFreeHit(), last.extraType());
        }

        List<String> lastSix = activeBalls.stream()
                .skip(Math.max(0, activeBalls.size() - 6))
                .map(BallRecord::badge)
                .toList();

        return new MatchScorecard(
                matchId,
                gameNo,
                status,
                resultText,
                currentInnings,
                striker,
                nonStriker,
                bowler,
                nextFreeHit,
                lastSix,
                cards
        );
    }

    private static final class MutableBatter {
        final String name;
        final int order;
        int runs;
        int balls;
        int fours;
        int sixes;
        String dismissal = "not out";
        boolean notOut = true;

        MutableBatter(String name, int order) {
            this.name = name;
            this.order = order;
        }
    }

    private static final class MutableBowler {
        final String name;
        int legalBalls;
        int maidens;
        int runs;
        int wickets;
        int wides;
        int noBalls;

        MutableBowler(String name) {
            this.name = name;
        }
    }

    private static final class MutableOver {
        final int overNo;
        final String bowler;
        int runs;
        int bowlerRuns;
        int legalBalls;
        int wickets;
        int cumulativeRuns;
        int cumulativeWickets;
        final List<String> badges = new ArrayList<>();

        MutableOver(int overNo, String bowler) {
            this.overNo = overNo;
            this.bowler = bowler;
        }
    }
}
