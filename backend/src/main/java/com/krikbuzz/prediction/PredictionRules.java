package com.krikbuzz.prediction;

import java.util.List;

/**
 * Pure Java prediction scoring and window rules.
 */
public final class PredictionRules {
    public static final String BUCKET_LOW = "0-5";
    public static final String BUCKET_MID = "6-10";
    public static final String BUCKET_HIGH = "11+";
    public static final List<String> VALID_BUCKETS = List.of(BUCKET_LOW, BUCKET_MID, BUCKET_HIGH);

    private PredictionRules() {}

    public static boolean isValidBucket(String bucket) {
        return bucket != null && VALID_BUCKETS.contains(bucket);
    }

    public static String bucketForRuns(int runs) {
        if (runs <= 5) {
            return BUCKET_LOW;
        }
        if (runs <= 10) {
            return BUCKET_MID;
        }
        return BUCKET_HIGH;
    }

    public static int pointsFor(String predictedBucket, String actualBucket) {
        int p = bucketIndex(predictedBucket);
        int a = bucketIndex(actualBucket);
        if (p < 0 || a < 0) {
            return 0;
        }
        int diff = Math.abs(p - a);
        if (diff == 0) {
            return 10;
        }
        if (diff == 1) {
            return 3;
        }
        return 0;
    }

    private static int bucketIndex(String bucket) {
        return switch (bucket) {
            case BUCKET_LOW -> 0;
            case BUCKET_MID -> 1;
            case BUCKET_HIGH -> 2;
            default -> -1;
        };
    }

    public record TargetWindow(int gameNo, int innings, int over, String status, Integer currentInnings, Integer currentOver, int currentOverLegalBalls) {}

    /**
     * Computes the open prediction window for the NEXT over:
     * - Before any ball in the current game: gameNo, innings=1, over=1.
     * - During over k (< oversLimit) of innings i: gameNo, innings=i, over=k+1.
     * - During last over of innings 1: gameNo, innings=2, over=1.
     * - During last over of innings 2: gameNo+1, innings=1, over=1.
     * - If innings 1 just completed early: gameNo, innings=2, over=1.
     * - If game just completed early: gameNo+1, innings=1, over=1.
     */
    public static TargetWindow computeTargetWindow(
            int currentGameNo,
            int latestInnings,
            int latestOverNo,
            int latestOverLegalBalls,
            boolean inningsCompleted,
            boolean gameCompleted,
            boolean hasAnyBallInGame,
            int oversLimit
    ) {
        if (!hasAnyBallInGame) {
            return new TargetWindow(currentGameNo, 1, 1, "OPEN", 1, 0, 0);
        }
        if (gameCompleted) {
            return new TargetWindow(currentGameNo + 1, 1, 1, "OPEN", latestInnings, latestOverNo, latestOverLegalBalls);
        }
        if (latestInnings == 1 && inningsCompleted) {
            return new TargetWindow(currentGameNo, 2, 1, "OPEN", 1, latestOverNo, latestOverLegalBalls);
        }
        if (latestOverNo < oversLimit) {
            return new TargetWindow(currentGameNo, latestInnings, latestOverNo + 1, "OPEN",
                    latestInnings, latestOverNo, latestOverLegalBalls);
        }
        if (latestInnings == 1) {
            return new TargetWindow(currentGameNo, 2, 1, "OPEN", 1, latestOverNo, latestOverLegalBalls);
        }
        return new TargetWindow(currentGameNo + 1, 1, 1, "OPEN", 2, latestOverNo, latestOverLegalBalls);
    }
}
