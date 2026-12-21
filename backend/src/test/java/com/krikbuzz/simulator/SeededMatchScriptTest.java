package com.krikbuzz.simulator;

import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ScoringEngine;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SeededMatchScriptTest {
    private static final List<String> TEAM_A = List.of(
            "A1", "A2", "A3", "A4", "A5", "A6", "A7", "A8", "A9", "A10", "A11"
    );
    private static final List<String> TEAM_B = List.of(
            "B1", "B2", "B3", "B4", "B5", "B6", "B7", "B8", "B9", "B10", "B11"
    );

    @Test
    void simulatesFullDeterministicGameWithFullReconciliation() {
        List<BallRecord> game1 = simulateFullGame(1);
        List<BallRecord> game5 = simulateFullGame(5); // same scriptIndex (5-1)%4 == (1-1)%4

        assertEquals(game1.size(), game5.size(), "Script pool size 4 should replay same ball count");
        for (int i = 0; i < game1.size(); i++) {
            assertEquals(game1.get(i).runsBat(), game5.get(i).runsBat());
            assertEquals(game1.get(i).extraType(), game5.get(i).extraType());
            assertEquals(game1.get(i).wicketType(), game5.get(i).wicketType());
        }

        var scorecard = ScoringEngine.buildMatchScorecard(
                "demo", 1, "dcc", "Deccan Comets", "cst", "Coastal Strikers", "dcc", game1, 20);
        assertEquals("COMPLETED", scorecard.status());
        assertEquals(2, scorecard.innings().size());
        for (var inn : scorecard.innings()) {
            assertTrue(inn.reconciliation().balanced(), "Innings " + inn.innings() + " unbalanced: " + inn.reconciliation());
        }
    }

    private List<BallRecord> simulateFullGame(int gameNo) {
        List<BallRecord> balls = new ArrayList<>();
        long seq = 1;
        for (int safety = 0; safety < 400; safety++) {
            BallRecord next = SeededMatchScript.generateNextBall(20261221L, "demo", gameNo, seq++, 20, balls, TEAM_A, TEAM_B);
            balls.add(next);
            int inn1Runs = balls.stream().filter(b -> b.innings() == 1).mapToInt(BallRecord::totalRuns).sum();
            int inn2Runs = balls.stream().filter(b -> b.innings() == 2).mapToInt(BallRecord::totalRuns).sum();
            int inn2Wkts = (int) balls.stream().filter(b -> b.innings() == 2 && b.isWicket()).count();
            int inn2Legal = (int) balls.stream().filter(b -> b.innings() == 2 && b.isLegal()).count();
            boolean hasInn2 = balls.stream().anyMatch(b -> b.innings() == 2);
            if (hasInn2 && ScoringEngine.isInningsComplete(inn2Runs, inn2Wkts, inn2Legal, inn1Runs + 1, 20)) {
                break;
            }
        }
        return balls;
    }
}
