package com.krikbuzz.match;

import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ScoreSnapshot;

import java.time.Instant;

/**
 * Wire JSON format for both REST replay (/balls) and WebSocket live/replay frames.
 * Always carries "type": "ball", camelCase ball fields, and a score snapshot.
 */
public record BallMessage(
        String type,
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
        String extraType,
        boolean isLegal,
        String wicketType,
        String playerOut,
        String fielder,
        String shotZone,
        boolean isFreeHit,
        String commentary,
        Instant createdAt,
        ScoreSnapshot score
) {
    public static BallMessage from(BallRecord r, ScoreSnapshot score) {
        return new BallMessage(
                "ball",
                r.matchId(),
                r.gameNo(),
                r.seq(),
                r.innings(),
                r.overNo(),
                r.ballInOver(),
                r.striker(),
                r.nonStriker(),
                r.bowler(),
                r.runsBat(),
                r.extras(),
                r.extraType().wire(),
                r.isLegal(),
                r.wicketType(),
                r.playerOut(),
                r.fielder(),
                r.shotZone(),
                r.isFreeHit(),
                r.commentary(),
                r.createdAt(),
                score
        );
    }
}
