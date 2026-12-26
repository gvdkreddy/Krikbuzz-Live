package com.krikbuzz.match;

import com.krikbuzz.common.InMemorySlidingWindowRateLimiter;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ProviderRouterAndQuotaTest {
    private final JsonMapper mapper = new JsonMapper();

    @Test
    void capabilityRoutingNeverSelectsHistoricalOnlyProvidersForLiveScores() {
        CricketDataProvider live = new StubProvider(
                "cricketdata.org", true, 20, "HEALTHY",
                EnumSet.of(ProviderCapability.LIVE_SCORE, ProviderCapability.SCORECARD),
                List.of(sampleMatch("m-1", "IND vs AUS"))
        );
        CricketDataProvider histOnly = new StubProvider(
                "cricketdatabase.com", true, 1, "HEALTHY",
                EnumSet.of(ProviderCapability.HISTORICAL_RESULTS, ProviderCapability.PLAYER_STATISTICS),
                List.of()
        );
        CricketDataProvider archive = new StubProvider(
                "cricsheet.org", true, 0, "ARCHIVE_ONLY",
                EnumSet.of(ProviderCapability.HISTORICAL_RESULTS, ProviderCapability.BALL_BY_BALL),
                List.of()
        );

        CricketProviderRouter router = new CricketProviderRouter(List.of(archive, histOnly, live), "", "", true);
        var selected = router.selectProvidersFor(ProviderCapability.LIVE_SCORE);
        assertEquals(1, selected.size());
        assertEquals("cricketdata.org", selected.get(0).providerName());
    }

    @Test
    void routerFailsOverWhenPrimaryIsQuotaExhaustedAndPreservesLastKnownGood() {
        CricketDataProvider exhaustedPrimary = new StubProvider(
                "bigballsdata.com", true, 10, "QUOTA_EXHAUSTED",
                EnumSet.of(ProviderCapability.LIVE_SCORE),
                List.of()
        );
        CricketDataProvider healthySecondary = new StubProvider(
                "cricketdata.org", true, 20, "HEALTHY",
                EnumSet.of(ProviderCapability.LIVE_SCORE),
                List.of(sampleMatch("live-9", "SA vs ENG"))
        );
        CricketProviderRouter router = new CricketProviderRouter(
                List.of(exhaustedPrimary, healthySecondary), "bigballsdata.com", "cricketdata.org", true);

        var res = router.fetchCurrentMatches(false);
        assertEquals("cricketdata.org", res.provider());
        assertEquals(1, res.matches().size());
        assertFalse(res.stale());
    }

    @Test
    void quotaManagerEnforcesCooldownOn429AndParsesRetryAfter() {
        ProviderQuotaManager qm = new ProviderQuotaManager(null, new InMemorySlidingWindowRateLimiter());
        assertTrue(qm.tryReserve("test-prov", 5, 10));
        qm.recordFailure("test-prov", 429, "Rate limited", 120L);
        assertFalse(qm.canRequest("test-prov", 5, 10));
        var snap = qm.buildSnapshot("test-prov", true, false, 5, 10,
                EnumSet.of(ProviderCapability.LIVE_SCORE), List.of(), "Daily", "", "");
        assertEquals("COOLDOWN", snap.status());
        assertEquals(1L, snap.rateLimit429Count());
        assertEquals(120L, ProviderQuotaManager.parseRetryAfterSeconds("120"));
    }

    @Test
    void quotaManagerPreventsConcurrentOverReservationAndNeverDecreasesUsage() throws Exception {
        ProviderQuotaManager qm = new ProviderQuotaManager(null, new InMemorySlidingWindowRateLimiter());
        int threads = 20;
        int limit = 5;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        var latch = new java.util.concurrent.CountDownLatch(1);
        var granted = new java.util.concurrent.atomic.AtomicInteger(0);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                try {
                    latch.await();
                    if (qm.tryReserve("conc-prov", limit, 100, java.time.ZoneId.of("Asia/Kolkata"))) {
                        granted.incrementAndGet();
                    }
                } catch (InterruptedException ignored) {}
            }));
        }
        latch.countDown();
        for (var f : futures) f.get();
        pool.shutdownNow();

        assertEquals(limit, granted.get(), "Exactly 5 of 20 concurrent reservations must succeed");
        // Provider reporting a lower figure must NEVER reduce local dailyUsed!
        qm.recordSuccess("conc-prov", 42L, 2, limit, java.time.ZoneId.of("Asia/Kolkata"));
        var snap = qm.buildSnapshot("conc-prov", true, false, limit, 100,
                EnumSet.of(ProviderCapability.LIVE_SCORE), List.of(), "Daily IST", "", "",
                java.time.ZoneId.of("Asia/Kolkata"));
        assertEquals(limit, snap.dailyUsed());
        assertEquals(0, snap.dailyRemaining());
        assertEquals("QUOTA_EXHAUSTED", snap.status());
        assertEquals(42L, snap.avgLatencyMs());
    }

    @Test
    void quotaManagerResetsDailyCounterWhenDayChanges() {
        ProviderQuotaManager qm = new ProviderQuotaManager(null, new InMemorySlidingWindowRateLimiter());
        var ist = java.time.ZoneId.of("Asia/Kolkata");
        assertTrue(qm.tryReserve("roll-prov", 1, 10, ist));
        assertFalse(qm.tryReserve("roll-prov", 1, 10, ist));
        // Simulate midnight rollover via ProviderState directly
        ProviderQuotaManager.ProviderState s = new ProviderQuotaManager.ProviderState();
        s.localDailyUsed.set(1);
        s.localDayUtc = LocalDate.now(ist).minusDays(1);
        s.rollDayIfNeeded(ist);
        assertEquals(0, s.localDailyUsed.get());
        assertEquals(LocalDate.now(ist), s.localDayUtc);
    }

    @Test
    void bigBallsDataIgnoresPerMinuteRateLimitHeaderForDailyUsage() {
        var perMinOnly = java.net.http.HttpHeaders.of(
                Map.of("X-RateLimit-Limit", List.of("100"), "X-RateLimit-Remaining", List.of("99")),
                (k, v) -> true
        );
        assertNull(BigBallsDataProvider.parseDailyUsedFromHeaders(perMinOnly),
                "Generic per-minute X-RateLimit-Remaining must never corrupt daily quota");

        var explicitDaily = java.net.http.HttpHeaders.of(
                Map.of("x-ratelimit-limit-day", List.of("1000"), "x-ratelimit-remaining-day", List.of("997")),
                (k, v) -> true
        );
        assertEquals(3, BigBallsDataProvider.parseDailyUsedFromHeaders(explicitDaily));
    }

    @Test
    void parsesOfficialBigBallsDataUnifiedEnvelopeAndSkipsBlankVsRows() throws Exception {
        String json = """
                {
                  "data": [
                    {
                      "id": "crk-201",
                      "sport": "cricket",
                      "league": "t20i-cricket",
                      "home": {"name": "India", "short_name": "IND", "logo_url": "https://cdn.example/ind.png"},
                      "away": {"name": "Australia", "short_name": "AUS", "logo_url": "https://cdn.example/aus.png"},
                      "kickoff_utc": "2026-12-26T13:30:00Z",
                      "status": "scheduled",
                      "score": {"home": null, "away": null}
                    },
                    {
                      "id": "crk-blank",
                      "sport": "cricket",
                      "status": "scheduled"
                    },
                    {
                      "id": "crk-2027",
                      "sport": "cricket",
                      "league": "odi-cricket",
                      "home": {"name": "B3 (sl)"},
                      "away": {"name": "A1 (ind)"},
                      "kickoff_utc": "2027-11-14T08:00:00Z",
                      "status": "scheduled"
                    }
                  ],
                  "meta": {"source": "api", "confidence": 0.95, "cached": false}
                }
                """;
        var matches = BigBallsDataProvider.parseMatchesResponse(mapper.readTree(json), LocalDate.of(2026, 12, 26));
        assertEquals(2, matches.size(), "Blank 'vs' row must be skipped");
        var m = matches.get(0);
        assertEquals("India vs Australia", m.name());
        assertEquals("T20I Cricket", m.tournament());
        assertEquals("t20", m.matchType());
        assertEquals("UPCOMING", m.state());
        assertTrue(m.isTodayIst());
        assertEquals("26 Dec, 7:00 PM IST", m.startTimeIst());
        assertEquals(2, m.teams().size());
        assertEquals("IND", m.teams().get(0).shortName());
        assertEquals("https://cdn.example/ind.png", m.teams().get(0).img());
        assertFalse(m.bbbEnabled());
        // Future-year fixture must include the year so 2027 never looks like last November
        assertEquals("14 Nov 2027, 1:30 PM IST", matches.get(1).startTimeIst());
    }

    @Test
    void parsesBigBallsDataFreeMatchPayloadWithoutClaimingBbb() throws Exception {
        String json = """
                {
                  "data": [
                    {
                      "id": "bbd-101",
                      "home_team": {"name": "Mumbai Indians"},
                      "away_team": {"name": "Chennai Super Kings"},
                      "series": "IPL 2027",
                      "format": "t20",
                      "status": "live",
                      "status_text": "MI batting",
                      "venue": {"name": "Wankhede Stadium"},
                      "start_time": "2026-12-24T14:00:00Z"
                    }
                  ]
                }
                """;
        var matches = BigBallsDataProvider.parseMatchesResponse(mapper.readTree(json), LocalDate.of(2026, 12, 24));
        assertEquals(1, matches.size());
        assertEquals("bbd-101", matches.get(0).id());
        assertEquals("LIVE", matches.get(0).state());
        assertFalse(matches.get(0).bbbEnabled());
        assertTrue(matches.get(0).isTodayIst());
    }

    @Test
    void parsesCricketDatabaseHistoricalResultsAsHistorical() throws Exception {
        String json = """
                {
                  "results": [
                    {"id": "2026-12-23-ind-v-sl", "title": "India vs Sri Lanka", "result": "India won by 6 wickets", "date": "2026-12-23"}
                  ]
                }
                """;
        var rows = CricketDatabaseProvider.parseYesterdayResults(mapper.readTree(json));
        assertEquals(1, rows.size());
        assertEquals(true, rows.get(0).get("historical"));
        assertEquals("cricketdatabase.com", rows.get(0).get("source"));
    }

    @Test
    void parsesCricsheetJsonDeliveriesAccurately() {
        String json = """
                {
                  "info": {
                    "match_type": "T20",
                    "venue": "MCG",
                    "teams": ["Australia", "India"],
                    "outcome": {"winner": "India"}
                  },
                  "innings": [
                    {
                      "team": "Australia",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            {"batter": "Head", "bowler": "Bumrah", "runs": {"batter": 4, "extras": 0, "total": 4}},
                            {"batter": "Head", "bowler": "Bumrah", "runs": {"batter": 0, "extras": 0, "total": 0}, "wickets": [{"kind": "bowled"}]}
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;
        CricsheetArchiveProvider p = new CricsheetArchiveProvider(mapper);
        var summary = p.parseMatchJson(json);
        assertEquals("T20", summary.matchType());
        assertEquals("India", summary.winner());
        assertEquals(2, summary.totalDeliveries());
        assertEquals(1, summary.deliveries().get(0).overNo()); // 0-based -> 1-based
        assertTrue(summary.deliveries().get(1).isWicket());
        assertEquals("bowled", summary.deliveries().get(1).wicketKind());
    }

    private static CricketDataProvider.RealMatch sampleMatch(String id, String name) {
        return new CricketDataProvider.RealMatch(
                id, name, "Series", "t20", "LIVE", "Live", "Venue",
                "2026-12-24", "2026-12-24T12:00:00", "2026-12-24", "24 Dec, 5:30 PM IST",
                true, true, false, false, List.of(), List.of(), 7.5, null, null
        );
    }

    private record StubProvider(
            String providerName,
            boolean isConfigured,
            int priority,
            String status,
            Set<ProviderCapability> capabilities,
            List<RealMatch> matches
    ) implements CricketDataProvider {
        @Override
        public ProviderHealthSnapshot healthSnapshot() {
            return new ProviderHealthSnapshot(
                    providerName, isConfigured, status, true,
                    100, 0, 100, 60, 0, capabilities, List.of(), "Daily",
                    null, null, null, 0L, 0L, 0L, "", ""
            );
        }

        @Override
        public LiveCricketResponse fetchCurrentMatches(boolean forceRefresh) {
            return new LiveCricketResponse(
                    isConfigured, providerName, "2026-12-24", "2026-12-24T12:00:00Z",
                    false, false, 1, 100, matches.size(), matches.size(), matches.size(),
                    false, null, matches
            );
        }

        @Override
        public RealMatchDetail fetchMatchDetail(String matchId) {
            throw new UnsupportedOperationException("not needed in stub");
        }
    }
}
