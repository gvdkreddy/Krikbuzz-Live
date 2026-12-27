package com.krikbuzz.match;

import com.krikbuzz.match.MatchDtos.MatchSummary;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MatchServiceRealSummaryTest {
    private final JsonMapper jsonMapper = new JsonMapper();

    private MatchEntity mockMatch(String id, String source, String status, String homeId, String awayId, int overs) {
        MatchEntity m = mock(MatchEntity.class);
        when(m.getId()).thenReturn(id);
        when(m.getSource()).thenReturn(source);
        when(m.getStatus()).thenReturn(status);
        when(m.getTitle()).thenReturn("Gujarat vs Mumbai");
        when(m.getVenue()).thenReturn("Ahmedabad");
        when(m.getOversLimit()).thenReturn(overs);
        when(m.getCurrentGameNo()).thenReturn(1);
        when(m.getTeamHomeId()).thenReturn(homeId);
        when(m.getTeamAwayId()).thenReturn(awayId);
        return m;
    }

    private TeamEntity mockTeam(String id, String name, String shortName, String color) {
        TeamEntity t = mock(TeamEntity.class);
        when(t.getId()).thenReturn(id);
        when(t.getName()).thenReturn(name);
        when(t.getShortName()).thenReturn(shortName);
        when(t.getPrimaryColor()).thenReturn(color);
        return t;
    }

    @Test
    void listMatchesPopulatesRealSummaryFromBatchSnapshotsWithoutTouchingBalls() {
        MatchRepository matchRepo = mock(MatchRepository.class);
        TeamRepository teamRepo = mock(TeamRepository.class);
        GameRepository gameRepo = mock(GameRepository.class);
        BallRepository ballRepo = mock(BallRepository.class);
        RealMatchPersistenceService realPersistence = mock(RealMatchPersistenceService.class);

        MatchEntity real = mockMatch("real-d3f357db", "REAL", "LIVE", "t_guj", "t_mum", 50);
        MatchEntity realEmpty = mockMatch("real-upcoming", "REAL", "UPCOMING", "t_guj", "t_mum", 20);
        TeamEntity guj = mockTeam("t_guj", "Gujarat", "GUJ", "#10b981");
        TeamEntity mum = mockTeam("t_mum", "Mumbai", "MUM", "#f59e0b");

        when(matchRepo.findAll()).thenReturn(List.of(real, realEmpty));
        when(teamRepo.findById("t_guj")).thenReturn(Optional.of(guj));
        when(teamRepo.findById("t_mum")).thenReturn(Optional.of(mum));

        Map<String, Object> snapRow = Map.of(
                "match_id", "real-d3f357db",
                "seq", 2L,
                "current_rr", 6.8,
                "target", 301,
                "required_rr", 7.2,
                "scores_json", """
                        [
                          {"runs":300,"wickets":7,"overs":50,"inning":"Mumbai Inning 1","runRate":6.0},
                          {"runs":298,"wickets":6,"overs":43.5,"inning":"Gujarat Inning 1","runRate":6.8}
                        ]
                        """
        );
        when(realPersistence.getLatestSnapshotsForAllMatches()).thenReturn(Map.of("real-d3f357db", snapRow));

        MatchService service = new MatchService(matchRepo, teamRepo, gameRepo, ballRepo, realPersistence, jsonMapper);
        List<MatchSummary> summaries = service.listMatches();

        assertEquals(2, summaries.size());

        MatchSummary liveSummary = summaries.get(0);
        assertEquals("real-d3f357db", liveSummary.id());
        assertEquals(2L, liveSummary.lastSeq());
        assertEquals(2, liveSummary.currentInnings());
        assertEquals(298, liveSummary.score().runs());
        assertEquals(6, liveSummary.score().wickets());
        assertEquals("43.5", liveSummary.score().overs());
        assertEquals(6.8, liveSummary.score().runRate());
        assertEquals(301, liveSummary.score().target());
        assertEquals(7.2, liveSummary.score().requiredRunRate());

        MatchSummary emptySummary = summaries.get(1);
        assertEquals(0L, emptySummary.lastSeq());
        assertEquals(1, emptySummary.currentInnings());
        assertEquals(0, emptySummary.score().runs());
        assertEquals("0.0", emptySummary.score().overs());

        verify(realPersistence, times(1)).getLatestSnapshotsForAllMatches();
        verifyNoInteractions(ballRepo);
    }

    @Test
    void getSummaryReadsSingleSnapshotForRealAndBallsForDemo() {
        MatchRepository matchRepo = mock(MatchRepository.class);
        TeamRepository teamRepo = mock(TeamRepository.class);
        GameRepository gameRepo = mock(GameRepository.class);
        BallRepository ballRepo = mock(BallRepository.class);
        RealMatchPersistenceService realPersistence = mock(RealMatchPersistenceService.class);

        MatchEntity real = mockMatch("real-123", "REAL", "LIVE", "t_a", "t_b", 50);
        MatchEntity demo = mockMatch("demo", "DEMO", "LIVE", "t_a", "t_b", 20);
        TeamEntity a = mockTeam("t_a", "Team A", "TA", "#111111");
        TeamEntity b = mockTeam("t_b", "Team B", "TB", "#222222");

        when(matchRepo.findById("real-123")).thenReturn(Optional.of(real));
        when(matchRepo.findById("demo")).thenReturn(Optional.of(demo));
        when(teamRepo.findById("t_a")).thenReturn(Optional.of(a));
        when(teamRepo.findById("t_b")).thenReturn(Optional.of(b));
        when(gameRepo.findByMatchIdAndGameNo("demo", 1)).thenReturn(Optional.empty());
        when(ballRepo.findByMatchIdAndGameNoOrderBySeqAsc("demo", 1)).thenReturn(List.of());
        when(ballRepo.findMaxSeq("demo")).thenReturn(42L);
        when(realPersistence.getLatestSnapshot("real-123")).thenReturn(Optional.of(Map.of(
                "match_id", "real-123",
                "seq", 5L,
                "current_rr", 6.83,
                "scores_json", """
                        [{"runs":164,"wickets":2,"overs":24,"inning":"Gujarat Inning 1","runRate":6.83}]
                        """
        )));

        MatchService service = new MatchService(matchRepo, teamRepo, gameRepo, ballRepo, realPersistence, jsonMapper);

        MatchSummary realSum = service.getSummary("real-123");
        assertEquals(5L, realSum.lastSeq());
        assertEquals(164, realSum.score().runs());
        assertEquals(2, realSum.score().wickets());
        assertEquals("24.0", realSum.score().overs());
        assertEquals(6.83, realSum.score().runRate());
        assertNull(realSum.score().target());

        MatchSummary demoSum = service.getSummary("demo");
        assertEquals(42L, demoSum.lastSeq());
        verify(ballRepo).findMaxSeq("demo");
        verify(realPersistence, never()).getLatestSnapshot("demo");
    }

    @Test
    void formatOversPreservesDecimalRepresentation() {
        assertEquals("0.0", MatchService.formatOvers(0.0));
        assertEquals("24.0", MatchService.formatOvers(24.0));
        assertEquals("43.5", MatchService.formatOvers(43.5));
        assertEquals("18.4", MatchService.formatOvers(18.4));
    }

    @Test
    void liveDetailCacheTtlIsAtLeastFifteenMinutesToProtectQuota() {
        assertTrue(LiveCricketService.LIVE_DETAIL_CACHE_SECONDS >= 900L);
    }
}
