package com.krikbuzz.match;

import com.krikbuzz.scoring.ScoreSnapshot;
import com.krikbuzz.scoring.ScorecardModels.MatchScorecard;

import java.util.List;

public final class MatchDtos {
    private MatchDtos() {}

    public record TeamView(String id, String name, String shortName, String primaryColor) {
        public static TeamView from(TeamEntity t) {
            return new TeamView(t.getId(), t.getName(), t.getShortName(), t.getPrimaryColor());
        }
    }

    public record MatchSummary(
            String id,
            String title,
            String venue,
            int oversLimit,
            String status,
            int currentGameNo,
            long lastSeq,
            int currentInnings,
            TeamView teamHome,
            TeamView teamAway,
            ScoreSnapshot score
    ) {}

    public record MatchListResponse(List<MatchSummary> matches) {}

    public record BallsResponse(List<BallMessage> balls) {}

    public record MatchDetailResponse(
            MatchSummary match,
            MatchScorecard scorecard
    ) {}
}
