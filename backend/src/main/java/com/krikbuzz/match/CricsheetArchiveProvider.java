package com.krikbuzz.match;

import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Cricsheet (cricsheet.org) historical open-data JSON archive adapter.
 * - Free, unlimited bulk JSON downloads (no API key, no credit card).
 * - STRICTLY HISTORICAL / OFFLINE — never claims LIVE_SCORE or LIVE_MATCH_LIST!
 * - Provides a real parser for Cricsheet match JSON (`meta`, `info`, `innings`)
 *   for offline analytics and historical ball-by-ball verification.
 */
@Service
public class CricsheetArchiveProvider implements CricketDataProvider {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static final Set<ProviderCapability> CAPABILITIES = EnumSet.of(
            ProviderCapability.HISTORICAL_RESULTS,
            ProviderCapability.BALL_BY_BALL,
            ProviderCapability.SCORECARD
    );

    private final JsonMapper jsonMapper;

    public CricsheetArchiveProvider(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Override
    public String providerName() {
        return "cricsheet.org";
    }

    @Override
    public boolean isConfigured() {
        return true; // No API key required for Cricsheet open JSON format
    }

    @Override
    public Set<ProviderCapability> capabilities() {
        return CAPABILITIES;
    }

    @Override
    public int priority() {
        return 200; // Offline historical archive only
    }

    @Override
    public ProviderHealthSnapshot healthSnapshot() {
        return new ProviderHealthSnapshot(
                providerName(), true, "ARCHIVE_ONLY", true,
                0, 0, -1, 0, 0,
                CAPABILITIES,
                List.of("Not a real-time API — bulk historical ZIP/JSON downloads only"),
                "No daily quota (static open JSON archives)",
                null, null, null, 0L, 0L, 0L,
                "https://cricsheet.org/downloads/",
                "Historical ball-by-ball JSON archive only; NEVER displayed as live match data."
        );
    }

    @Override
    public LiveCricketResponse fetchCurrentMatches(boolean forceRefresh) {
        return new LiveCricketResponse(
                true, providerName(), LocalDate.now(IST).toString(), null,
                false, false, 0, 0, 0, 0, 0, true,
                "Cricsheet is an offline historical JSON dataset and never provides live scores.",
                List.of()
        );
    }

    @Override
    public RealMatchDetail fetchMatchDetail(String matchId) {
        return new RealMatchDetail(
                matchId, RealMatchPersistenceService.internalMatchId(matchId == null ? "archive" : matchId),
                "Cricsheet Historical Archive", "", "", "RESULT", "COMPLETED",
                "Offline historical archive (not live)", null, "", "",
                null, null, null, null, true, true, true,
                List.of(), List.of(), null, null, null, List.of(),
                "Download match JSON ZIPs from https://cricsheet.org/downloads/ to import historical ball-by-ball records.",
                null, true, 0, 0
        );
    }

    public record HistoricalDelivery(
            int innings,
            int overNo,
            int ballIndex,
            String batter,
            String bowler,
            int runsBatter,
            int runsExtras,
            int runsTotal,
            boolean isWicket,
            String wicketKind
    ) {}

    public record HistoricalMatchSummary(
            String matchType,
            String venue,
            List<String> teams,
            String winner,
            int totalDeliveries,
            int totalInnings,
            List<HistoricalDelivery> deliveries
    ) {}

    /**
     * Parses a genuine Cricsheet JSON match payload (`meta` / `info` / `innings`) into verified records.
     */
    public HistoricalMatchSummary parseMatchJson(String rawJson) {
        JsonNode root = jsonMapper.readTree(rawJson);
        JsonNode info = root.path("info");
        String matchType = info.path("match_type").asText("");
        String venue = info.path("venue").asText("");
        List<String> teams = new ArrayList<>();
        if (info.path("teams").isArray()) {
            for (JsonNode t : info.path("teams")) teams.add(t.asText(""));
        }
        String winner = info.path("outcome").path("winner").asText("");

        List<HistoricalDelivery> deliveries = new ArrayList<>();
        JsonNode inningsArr = root.path("innings");
        int innNum = 0;
        if (inningsArr.isArray()) {
            for (JsonNode inn : inningsArr) {
                innNum++;
                JsonNode overs = inn.path("overs");
                if (!overs.isArray()) continue;
                for (JsonNode ov : overs) {
                    int overNo = ov.path("over").asInt(0) + 1; // Cricsheet is 0-based
                    JsonNode dels = ov.path("deliveries");
                    if (!dels.isArray()) continue;
                    int idx = 0;
                    for (JsonNode d : dels) {
                        idx++;
                        JsonNode runs = d.path("runs");
                        boolean isWkt = d.path("wickets").isArray() && !d.path("wickets").isEmpty();
                        String wktKind = isWkt ? d.path("wickets").get(0).path("kind").asText("") : null;
                        deliveries.add(new HistoricalDelivery(
                                innNum, overNo, idx,
                                d.path("batter").asText(""),
                                d.path("bowler").asText(""),
                                runs.path("batter").asInt(0),
                                runs.path("extras").asInt(0),
                                runs.path("total").asInt(0),
                                isWkt, wktKind
                        ));
                    }
                }
            }
        }
        return new HistoricalMatchSummary(matchType, venue, teams, winner, deliveries.size(), innNum, deliveries);
    }
}
