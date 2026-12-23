package com.krikbuzz.scoring;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScoringEngineTest {

    private static BallRecord ball(
            long seq, int innings, int over, int ballInOver,
            String striker, String nonStriker, String bowler,
            int runsBat, int extras, ExtraType extraType,
            String wicketType, String playerOut, String fielder, boolean freeHit
    ) {
        return new BallRecord(
                "demo", 1, seq, innings, over, ballInOver,
                striker, nonStriker, bowler,
                runsBat, extras, extraType, extraType.isLegalDelivery(),
                wicketType, playerOut, fielder, "cover", freeHit, "line", Instant.now()
        );
    }

    @Test
    void runRateZeroWhenNoLegalBalls() {
        assertEquals("0.0", ScoringEngine.formatOvers(0));
        assertEquals(0.0, ScoringEngine.computeRunRate(0, 0));
        assertEquals(0.0, ScoringEngine.computeRunRate(1, 0)); // wide only
    }

    @Test
    void oversCountLegalBallsOnly() {
        assertEquals("0.1", ScoringEngine.formatOvers(1));
        assertEquals("0.5", ScoringEngine.formatOvers(5));
        assertEquals("1.0", ScoringEngine.formatOvers(6));
        assertEquals("4.3", ScoringEngine.formatOvers(27));
    }

    @Test
    void widesNoBallsByesLegByesAndRunOutRulesReconcile() {
        List<BallRecord> balls = List.of(
                // 1.1: legal 4
                ball(1, 1, 1, 1, "A", "B", "Bowler1", 4, 0, ExtraType.NONE, null, null, null, false),
                // wide (1 extra, illegal, charged to bowler)
                ball(2, 1, 1, 2, "A", "B", "Bowler1", 0, 1, ExtraType.WIDE, null, null, null, false),
                // no-ball with 2 bat runs (illegal, 3 total charged to bowler, 2 to batter, next ball free hit)
                ball(3, 1, 1, 3, "A", "B", "Bowler1", 2, 1, ExtraType.NO_BALL, null, null, null, false),
                // 1.2 (free hit): 1 bye (legal, NOT credited to batter, NOT charged to bowler)
                ball(4, 1, 1, 4, "A", "B", "Bowler1", 0, 1, ExtraType.BYE, null, null, null, true),
                // 1.3: 2 leg byes (legal, NOT credited to batter, NOT charged to bowler)
                ball(5, 1, 1, 5, "B", "A", "Bowler1", 0, 2, ExtraType.LEG_BYE, null, null, null, false),
                // 1.4: run out (NOT credited to bowler wickets!)
                ball(6, 1, 1, 6, "B", "A", "Bowler1", 0, 0, ExtraType.NONE, "run_out", "B", "Fielder1", false),
                // 1.5: caught (credited to bowler)
                ball(7, 1, 1, 7, "C", "A", "Bowler1", 0, 0, ExtraType.NONE, "caught", "C", "Fielder2", false),
                // 1.6: dot
                ball(8, 1, 1, 8, "D", "A", "Bowler1", 0, 0, ExtraType.NONE, null, null, null, false)
        );

        var card = ScoringEngine.buildInningsCard(1, "dcc", "DCC", "cst", "CST", balls, null, 20);
        // Total: 4 + 1 + (2+1) + 1 + 2 + 0 + 0 + 0 = 11
        assertEquals(11, card.runs());
        assertEquals(2, card.wickets());
        assertEquals("1.0", card.overs());
        assertEquals(6, card.legalBalls());
        assertEquals(11.0, card.runRate());

        // Extras: 1 wide + 1 no_ball + 1 bye + 2 leg_bye = 5
        assertEquals(5, card.extras().total());
        assertEquals(1, card.extras().wides());
        assertEquals(1, card.extras().noBalls());
        assertEquals(1, card.extras().byes());
        assertEquals(2, card.extras().legByes());

        // Batter A: 4 + 2 = 6 (NOT credited with bye/leg-bye)
        var batterA = card.batting().stream().filter(b -> b.player().equals("A")).findFirst().orElseThrow();
        assertEquals(6, batterA.runs());
        assertEquals(3, batterA.balls()); // 1.1 + no-ball + 1.2 bye (wides excluded)

        // Bowler1: charged 4 + 1 (wide) + 3 (nb+2) = 8; NOT charged 1 bye + 2 leg bye; only 1 wicket (caught, NOT run out)
        var bw = card.bowling().get(0);
        assertEquals(8, bw.runs());
        assertEquals(1, bw.wickets());
        assertEquals("1.0", bw.overs());
        assertEquals(1, bw.wides());
        assertEquals(1, bw.noBalls());

        // Reconciliation MUST balance
        assertTrue(card.reconciliation().balanced(), "Scorecard failed reconciliation: " + card.reconciliation());
        assertEquals(11, card.reconciliation().battingPlusExtras());
        assertEquals(11, card.reconciliation().bowlerPlusByesAndLegByes());
    }

    @Test
    void strikeRotationAndFreeHitCarryOver() {
        assertArrayEquals(new String[]{"B", "A"}, ScoringEngine.rotateStrikeAfterBall("A", "B", 1, false));
        assertArrayEquals(new String[]{"A", "B"}, ScoringEngine.rotateStrikeAfterBall("A", "B", 1, true));
        assertArrayEquals(new String[]{"B", "A"}, ScoringEngine.rotateStrikeAfterBall("A", "B", 2, true));

        assertTrue(ScoringEngine.nextBallIsFreeHit(false, ExtraType.NO_BALL));
        assertTrue(ScoringEngine.nextBallIsFreeHit(true, ExtraType.WIDE));
        assertTrue(ScoringEngine.nextBallIsFreeHit(true, ExtraType.NO_BALL));
        assertFalse(ScoringEngine.nextBallIsFreeHit(true, ExtraType.NONE));
        assertFalse(ScoringEngine.nextBallIsFreeHit(true, ExtraType.BYE));
    }

    @Test
    void penaltyRunsAddToTeamTotalWithoutCreditingBatterOrBowler() {
        List<BallRecord> balls = List.of(
                ball(1, 1, 1, 1, "A", "B", "Bowler1", 2, 0, ExtraType.NONE, null, null, null, false),
                ball(2, 1, 1, 2, "A", "B", "Bowler1", 0, 5, ExtraType.PENALTY, null, null, null, false),
                ball(3, 1, 1, 3, "A", "B", "Bowler1", 1, 0, ExtraType.NONE, null, null, null, false)
        );
        var card = ScoringEngine.buildInningsCard(1, "dcc", "DCC", "cst", "CST", balls, null, 20);
        assertEquals(8, card.runs());
        assertEquals(2, card.legalBalls()); // penalty is not a legal ball
        assertEquals("0.2", card.overs());
        assertEquals(5, card.extras().penalties());
        assertEquals(5, card.extras().total());
        assertEquals(3, card.batting().get(0).runs());
        assertEquals(2, card.batting().get(0).balls());
        assertEquals(3, card.bowling().get(0).runs());
        assertTrue(card.reconciliation().balanced(), "Penalty runs failed reconciliation: " + card.reconciliation());
    }

    @Test
    void inningsEndConditionsAndRequiredRate() {
        assertTrue(ScoringEngine.isInningsComplete(120, 10, 80, null, 20));
        assertTrue(ScoringEngine.isInningsComplete(150, 4, 120, null, 20));
        assertTrue(ScoringEngine.isInningsComplete(151, 2, 90, 151, 20));
        assertFalse(ScoringEngine.isInningsComplete(150, 2, 90, 151, 20));
        assertEquals(0.0, ScoringEngine.computeRequiredRunRate(151, 90, 151, 20));
        assertEquals(12.0, ScoringEngine.computeRequiredRunRate(120, 114, 132, 20)); // 12 off 6 balls
    }
}
