package com.krikbuzz.scoring;

import java.time.Instant;

/**
 * Pure domain record representing a single cricket delivery.
 */
public record BallRecord(
        String matchId,
        int gameNo,
        long seq,
        int innings,
        int overNo,
        int ballInOver,
        String striker,
        String nonStriker,
        String bowler,
        int runsBat,
        int extras,
        ExtraType extraType,
        boolean isLegal,
        String wicketType,
        String playerOut,
        String fielder,
        String shotZone,
        boolean isFreeHit,
        String commentary,
        Instant createdAt
) {
    public int totalRuns() {
        return runsBat + extras;
    }

    public boolean isWicket() {
        return wicketType != null && !wicketType.isBlank();
    }

    public boolean isBowlerWicket() {
        if (!isWicket()) {
            return false;
        }
        return switch (wicketType.toLowerCase()) {
            case "run_out", "retired_hurt", "obstructing_field", "timed_out" -> false;
            default -> true;
        };
    }

    /**
     * Runs charged to the bowler for this delivery: bat runs plus wide/no-ball extras.
     * Byes and leg-byes are never charged to the bowler.
     */
    public int bowlerRunsCharged() {
        if (extraType == ExtraType.BYE || extraType == ExtraType.LEG_BYE || extraType == ExtraType.PENALTY) {
            return 0;
        }
        if (extraType == ExtraType.WIDE) {
            return extras;
        }
        if (extraType == ExtraType.NO_BALL) {
            return runsBat + extras;
        }
        return runsBat;
    }

    /**
     * Runs completed between the wickets (used for strike rotation).
     * For a wide, any runs above the 1-run penalty represent batters crossing.
     * For a no-ball, bat runs determine crossing.
     * For byes/leg-byes, extras represent batters crossing.
     */
    public int runsRunByBatters() {
        return switch (extraType) {
            case WIDE -> Math.max(0, extras - 1);
            case NO_BALL -> runsBat;
            case BYE, LEG_BYE -> extras;
            case PENALTY -> 0;
            case NONE -> runsBat;
        };
    }

    /**
     * Short display token for last-6-balls badges.
     */
    public String badge() {
        if (isWicket()) {
            return "W";
        }
        return switch (extraType) {
            case WIDE -> extras > 1 ? "Wd+" + (extras - 1) : "Wd";
            case NO_BALL -> runsBat > 0 ? "Nb+" + runsBat : "Nb";
            case BYE -> extras + "B";
            case LEG_BYE -> extras + "Lb";
            case PENALTY -> extras + "P";
            case NONE -> String.valueOf(runsBat);
        };
    }
}
