package com.krikbuzz.match;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class LiveCricketServiceTest {
    private final JsonMapper mapper = new JsonMapper();

    @Test
    void convertsGmtMidnightRolloverToIstToday() throws Exception {
        // 2026-12-21T20:00:00 GMT == 2026-12-22 01:30 AM IST
        String json = """
                {
                  "id": "m-1",
                  "name": "India vs Sri Lanka, 1st T20I, Sri Lanka tour of India, 2026",
                  "matchType": "t20",
                  "status": "India won by 5 wkts",
                  "venue": "Wankhede Stadium, Mumbai",
                  "date": "2026-12-21",
                  "dateTimeGMT": "2026-12-21T20:00:00",
                  "matchStarted": true,
                  "matchEnded": true,
                  "bbbEnabled": false,
                  "teamInfo": [
                    {"name": "India", "shortname": "IND", "img": "https://example.com/ind.png"},
                    {"name": "Sri Lanka", "shortname": "SL", "img": "https://example.com/sl.png"}
                  ],
                  "score": [
                    {"r": 168, "w": 6, "o": 20, "inning": "Sri Lanka Inning 1"},
                    {"r": 171, "w": 5, "o": 18.4, "inning": "India Inning 1"}
                  ]
                }
                """;
        var match = LiveCricketService.normalizeMatch(mapper.readTree(json), LocalDate.of(2026, 12, 22));
        assertNotNull(match);
        assertEquals("2026-12-22", match.dateIst());
        assertTrue(match.isTodayIst());
        assertEquals("2026-12-21T20:00:00", match.dateTimeGMT());
        assertTrue(match.startTimeIst().contains("IST"));
        assertEquals("Sri Lanka tour of India, 2026", match.tournament());
        assertEquals("RESULT", match.state());
        assertEquals(169, match.target());
        assertEquals(112, LiveCricketService.decimalOversToLegalBalls(18.4));
    }

    @Test
    void doesNotClassifyTbcZeroScoreMatchAsLive() throws Exception {
        String json = """
                {
                  "id": "m-tbc",
                  "name": "Tbc vs Tbc, 3rd Place Play-off, Demo Series",
                  "matchType": "t20",
                  "status": "Match starts at Dec 21, 02:30 GMT",
                  "date": "2026-12-21",
                  "dateTimeGMT": "2026-12-21T02:30:00",
                  "matchStarted": true,
                  "matchEnded": false,
                  "score": []
                }
                """;
        var match = LiveCricketService.normalizeMatch(mapper.readTree(json), LocalDate.of(2026, 12, 22));
        assertNotNull(match);
        assertEquals("UPCOMING", match.state());
        assertFalse(match.isTodayIst());
    }

    @Test
    void computesLiveChaseCrrTargetAndRrr() throws Exception {
        String json = """
                {
                  "id": "m-live",
                  "name": "South Africa Women vs India Women, 3rd ODI, India Women tour of South Africa, 2026",
                  "matchType": "odi",
                  "status": "South Africa Women need 205 runs",
                  "date": "2026-12-22",
                  "dateTimeGMT": "2026-12-22T12:00:00",
                  "matchStarted": true,
                  "matchEnded": false,
                  "score": [
                    {"r": 294, "w": 6, "o": 50, "inning": "India Women Inning 1"},
                    {"r": 90, "w": 2, "o": 20, "inning": "South Africa Women Inning 1"}
                  ]
                }
                """;
        var match = LiveCricketService.normalizeMatch(mapper.readTree(json), LocalDate.of(2026, 12, 22));
        assertNotNull(match);
        assertEquals("LIVE", match.state());
        assertTrue(match.isTodayIst());
        assertEquals(295, match.target());
        assertEquals(4.5, match.currentRunRate());
        assertEquals(6.83, match.requiredRunRate()); // 205 off 180 balls
    }

    @Test
    void infersOdiFormatAndRrrWhenProviderOmitsMatchType() throws Exception {
        String json = """
                {
                  "id": "m-live-empty-type",
                  "name": "South Africa Women vs India Women, 3rd ODI, India Women tour of South Africa, 2026",
                  "matchType": "",
                  "status": "South Africa Women need 205 runs",
                  "date": "2026-12-22",
                  "dateTimeGMT": "2026-12-22T12:00:00",
                  "matchStarted": true,
                  "matchEnded": false,
                  "score": [
                    {"r": 294, "w": 6, "o": 50, "inning": "India Women Inning 1"},
                    {"r": 90, "w": 2, "o": 15.3, "inning": "South Africa Women Inning 1"}
                  ]
                }
                """;
        var match = LiveCricketService.normalizeMatch(mapper.readTree(json), LocalDate.of(2026, 12, 22));
        assertNotNull(match);
        assertEquals("odi", match.matchType());
        assertEquals(295, match.target());
        assertNotNull(match.requiredRunRate());
    }

    @Test
    void classifiesNoResultAsAbandoned() throws Exception {
        String json = """
                {
                  "id": "m-rain",
                  "name": "Team A vs Team B, 2nd ODI, Tour 2026",
                  "matchType": "odi",
                  "status": "No result due to rain",
                  "date": "2026-12-18",
                  "matchStarted": true,
                  "matchEnded": true,
                  "score": []
                }
                """;
        var match = LiveCricketService.normalizeMatch(mapper.readTree(json), LocalDate.of(2026, 12, 22));
        assertNotNull(match);
        assertEquals("ABANDONED", match.state());
    }

    @Test
    void internalMatchIdIsStableAndBounded() {
        String id = RealMatchPersistenceService.internalMatchId("3ea967bb-e850-4e54-a8c7-8cd654e3af1d");
        assertTrue(id.startsWith("real-"));
        assertTrue(id.length() <= 64);
        assertEquals(id, RealMatchPersistenceService.internalMatchId("3ea967bb-e850-4e54-a8c7-8cd654e3af1d"));
    }
}
