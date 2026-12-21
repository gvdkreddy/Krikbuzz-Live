package com.krikbuzz.scoring;

/**
 * Transparent logistic win-probability estimate derived purely from match state.
 * Always labelled as an estimate in the UI.
 */
public final class WinProbabilityEstimator {
    private WinProbabilityEstimator() {}

    /**
     * Returns percentage chance (5.0 - 95.0) for the batting side in the current innings.
     */
    public static double battingTeamWinProbability(
            int innings,
            int runs,
            int wickets,
            int legalBalls,
            Integer target,
            int oversLimit
    ) {
        int totalBalls = oversLimit * 6;
        int ballsRemaining = Math.max(0, totalBalls - legalBalls);
        int wicketsInHand = Math.max(0, 10 - wickets);

        if (innings == 1) {
            double parPerOver = 8.2;
            double projected = legalBalls == 0
                    ? parPerOver * oversLimit
                    : runs + ((parPerOver / 6.0) * ballsRemaining * (0.45 + 0.055 * wicketsInHand));
            double diff = projected - (parPerOver * oversLimit);
            return clamp(sigmoid(diff / 22.0) * 100.0);
        }

        if (target == null) {
            return 50.0;
        }
        int needed = target - runs;
        if (needed <= 0) {
            return 100.0;
        }
        if (wicketsInHand == 0 || ballsRemaining == 0) {
            return 0.0;
        }
        double reqRate = (needed * 6.0) / ballsRemaining;
        double resourceScore = (wicketsInHand / 10.0) * 2.2 - (reqRate - 8.2) * 0.42;
        return clamp(sigmoid(resourceScore) * 100.0);
    }

    private static double sigmoid(double x) {
        return 1.0 / (1.0 + Math.exp(-x));
    }

    private static double clamp(double pct) {
        return ScoringEngine.roundTwo(Math.max(2.0, Math.min(98.0, pct)));
    }
}
