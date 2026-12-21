package com.krikbuzz.prediction;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

public final class PredictionDtos {
    private PredictionDtos() {}

    public record PlacePredictionRequest(
            @NotNull(message = "innings is required")
            @Min(value = 1, message = "innings must be 1 or 2")
            @Max(value = 2, message = "innings must be 1 or 2")
            Integer innings,

            @NotNull(message = "over is required")
            @Min(value = 1, message = "over must be between 1 and 20")
            @Max(value = 20, message = "over must be between 1 and 20")
            Integer over,

            @NotBlank(message = "bucket is required")
            String bucket
    ) {}

    public record PredictionView(
            Long id,
            String matchId,
            int gameNo,
            int innings,
            int over,
            String bucket,
            Integer actualRuns,
            String actualBucket,
            Integer points,
            String status,
            Instant createdAt,
            Instant scoredAt
    ) {
        public static PredictionView from(PredictionEntity e) {
            return new PredictionView(
                    e.getId(), e.getMatchId(), e.getGameNo(), e.getInnings(), e.getOverNo(),
                    e.getBucket(), e.getActualRuns(), e.getActualBucket(), e.getPoints(),
                    e.getStatus(), e.getCreatedAt(), e.getScoredAt()
            );
        }
    }

    public record LeaderboardEntry(
            int rank,
            Long userId,
            String name,
            long points,
            long exactHits,
            long totalPredictions
    ) {}

    public record LeaderboardResponse(
            String matchId,
            List<LeaderboardEntry> leaderboard,
            LeaderboardEntry currentUser
    ) {}
}
