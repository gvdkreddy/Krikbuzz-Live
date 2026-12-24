package com.krikbuzz.match;

import java.util.List;
import java.util.Set;

/**
 * Provider-agnostic real-world cricket data models and adapter contract.
 * Real provider data is strictly isolated from the demo simulator.
 */
public interface CricketDataProvider {

    String providerName();

    boolean isConfigured();

    default Set<ProviderCapability> capabilities() {
        return Set.of();
    }

    default int priority() {
        return 100;
    }

    default int dailyLimit() {
        return 0;
    }

    default int minuteLimit() {
        return 60;
    }

    default ProviderHealthSnapshot healthSnapshot() {
        return new ProviderHealthSnapshot(
                providerName(), isConfigured(), isConfigured() ? "HEALTHY" : "UNCONFIGURED", true,
                dailyLimit(), 0, dailyLimit(), minuteLimit(), 0,
                capabilities(), List.of(), "Daily", null, null, null,
                0L, 0L, 0L, "", ""
        );
    }

    record RealTeamInfo(String name, String shortName, String img) {}

    record RealScore(
            int runs,
            int wickets,
            double overs,
            String inning,
            Double runRate
    ) {}

    record RealMatch(
            String id,
            String name,
            String tournament,
            String matchType,
            String state,           // LIVE | UPCOMING | RESULT | ABANDONED
            String status,
            String venue,
            String date,            // provider date field
            String dateTimeGMT,     // original UTC/GMT timestamp from provider
            String dateIst,         // YYYY-MM-DD in Asia/Kolkata
            String startTimeIst,    // human readable IST start time
            boolean isTodayIst,
            boolean matchStarted,
            boolean matchEnded,
            boolean bbbEnabled,
            List<RealTeamInfo> teams,
            List<RealScore> scores,
            Double currentRunRate,
            Integer target,
            Double requiredRunRate
    ) {}

    record LiveCricketResponse(
            boolean configured,
            String provider,
            String currentDateIst,
            String fetchedAt,
            boolean fromCache,
            boolean stale,
            int hitsUsedToday,
            int hitsLimit,
            int totalAvailable,
            int liveCount,
            int todayCount,
            boolean bbbSupportedOnTier,
            String error,
            List<RealMatch> matches
    ) {}

    record RealBattingRow(
            String batsman,
            String dismissal,
            int runs,
            int balls,
            int fours,
            int sixes,
            double strikeRate
    ) {}

    record RealBowlingRow(
            String bowler,
            double overs,
            int maidens,
            int runs,
            int wickets,
            int wides,
            int noBalls,
            double economy
    ) {}

    record RealInningsDetail(
            String inning,
            Integer totalRuns,
            Integer totalWickets,
            Double totalOvers,
            Integer derivedExtras,
            int wides,
            int noBalls,
            List<RealBattingRow> batting,
            List<RealBowlingRow> bowling
    ) {}

    record RealMatchDetail(
            String id,
            String internalMatchId,
            String name,
            String tournament,
            String matchType,
            String state,
            String freshness,
            String status,
            String matchWinner,
            String venue,
            String date,
            String dateTimeGMT,
            String startTimeIst,
            String tossWinner,
            String tossChoice,
            boolean matchStarted,
            boolean matchEnded,
            boolean bbbEnabled,
            List<RealTeamInfo> teams,
            List<RealScore> scores,
            Double currentRunRate,
            Integer target,
            Double requiredRunRate,
            List<RealInningsDetail> scorecard,
            String note,
            String fetchedAt,
            boolean fromCache,
            int hitsUsedToday,
            int hitsLimit
    ) {}

    LiveCricketResponse fetchCurrentMatches(boolean forceRefresh);

    RealMatchDetail fetchMatchDetail(String matchId);
}
