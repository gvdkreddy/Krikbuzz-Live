package com.krikbuzz.scoring;

import java.util.List;

public final class ScorecardModels {
    private ScorecardModels() {}

    public record BattingLine(
            String player,
            int runs,
            int balls,
            int fours,
            int sixes,
            double strikeRate,
            String dismissal,
            boolean notOut,
            int order
    ) {}

    public record BowlingLine(
            String bowler,
            String overs,
            int legalBalls,
            int maidens,
            int runs,
            int wickets,
            int wides,
            int noBalls,
            double economy
    ) {}

    public record ExtrasBreakdown(
            int total,
            int wides,
            int noBalls,
            int byes,
            int legByes,
            int penalties
    ) {}

    public record FallOfWicket(
            int wicketNo,
            int runs,
            String overs,
            String playerOut,
            String bowler,
            String dismissal
    ) {}

    public record Partnership(
            int wicketNo,
            String batter1,
            String batter2,
            int runs,
            int balls,
            boolean active
    ) {}

    public record OverSummary(
            int overNo,
            String bowler,
            int runs,
            int wickets,
            int cumulativeRuns,
            int cumulativeWickets,
            List<String> badges
    ) {}

    public record ReconciliationResult(
            boolean balanced,
            int totalRuns,
            int battingPlusExtras,
            int bowlerPlusByesAndLegByes,
            int totalLegalBalls,
            int battingBallsFaced
    ) {}

    public record InningsCard(
            int innings,
            String battingTeamId,
            String battingTeamName,
            String bowlingTeamId,
            String bowlingTeamName,
            int runs,
            int wickets,
            String overs,
            int legalBalls,
            double runRate,
            Integer target,
            Double requiredRunRate,
            boolean completed,
            String endReason,
            List<BattingLine> batting,
            List<BowlingLine> bowling,
            ExtrasBreakdown extras,
            List<FallOfWicket> fallOfWickets,
            List<Partnership> partnerships,
            List<OverSummary> overSummaries,
            ReconciliationResult reconciliation
    ) {}

    public record MatchScorecard(
            String matchId,
            int gameNo,
            String status,
            String resultText,
            int currentInnings,
            String currentStriker,
            String currentNonStriker,
            String currentBowler,
            boolean nextBallFreeHit,
            List<String> lastSixBadges,
            List<InningsCard> innings
    ) {}
}
