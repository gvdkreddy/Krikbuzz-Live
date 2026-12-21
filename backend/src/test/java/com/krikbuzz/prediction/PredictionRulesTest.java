package com.krikbuzz.prediction;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PredictionRulesTest {

    @Test
    void bucketMappingAndScoring() {
        assertEquals("0-5", PredictionRules.bucketForRuns(0));
        assertEquals("0-5", PredictionRules.bucketForRuns(5));
        assertEquals("6-10", PredictionRules.bucketForRuns(6));
        assertEquals("6-10", PredictionRules.bucketForRuns(10));
        assertEquals("11+", PredictionRules.bucketForRuns(11));
        assertEquals("11+", PredictionRules.bucketForRuns(36));

        assertEquals(10, PredictionRules.pointsFor("0-5", "0-5"));
        assertEquals(3, PredictionRules.pointsFor("0-5", "6-10"));
        assertEquals(0, PredictionRules.pointsFor("0-5", "11+"));
        assertEquals(3, PredictionRules.pointsFor("11+", "6-10"));
        assertEquals(0, PredictionRules.pointsFor("11+", "0-5"));
    }

    @Test
    void targetWindowTransitions() {
        var beforeStart = PredictionRules.computeTargetWindow(1, 1, 0, 0, false, false, false, 20);
        assertEquals(1, beforeStart.gameNo());
        assertEquals(1, beforeStart.innings());
        assertEquals(1, beforeStart.over());

        var duringOver3 = PredictionRules.computeTargetWindow(1, 1, 3, 2, false, false, true, 20);
        assertEquals(1, duringOver3.innings());
        assertEquals(4, duringOver3.over());

        var lastOverInn1 = PredictionRules.computeTargetWindow(1, 1, 20, 4, false, false, true, 20);
        assertEquals(1, lastOverInn1.gameNo());
        assertEquals(2, lastOverInn1.innings());
        assertEquals(1, lastOverInn1.over());

        var lastOverInn2 = PredictionRules.computeTargetWindow(1, 2, 20, 3, false, false, true, 20);
        assertEquals(2, lastOverInn2.gameNo());
        assertEquals(1, lastOverInn2.innings());
        assertEquals(1, lastOverInn2.over());

        var earlyAllOutInn1 = PredictionRules.computeTargetWindow(1, 1, 14, 5, true, false, true, 20);
        assertEquals(1, earlyAllOutInn1.gameNo());
        assertEquals(2, earlyAllOutInn1.innings());
        assertEquals(1, earlyAllOutInn1.over());
    }
}
