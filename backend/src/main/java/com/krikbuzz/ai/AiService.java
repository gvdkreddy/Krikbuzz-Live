package com.krikbuzz.ai;

import java.util.List;
import java.util.Map;

/**
 * Abstraction over Gemini AI so tests and no-key deployments run cleanly with deterministic fallbacks.
 */
public interface AiService {

    enum ModerationVerdict {
        ALLOW,
        BLOCK,
        UNCERTAIN
    }

    record ModerationResult(ModerationVerdict verdict, String reason, String source) {}

    record BallCommentaryInput(
            String ballHash,
            int innings,
            int overNo,
            int ballInOver,
            String striker,
            String bowler,
            int runsBat,
            int extras,
            String extraType,
            boolean isLegal,
            String wicketType,
            String playerOut,
            String fielder,
            String shotZone,
            boolean isFreeHit
    ) {}

    record CommentaryBatchItem(String ballHash, String en, String hi, String te) {}

    enum AskIntent {
        TOP_SCORER,
        PLAYER_SCORE,
        BEST_BOWLER,
        SCORE,
        RUN_RATE,
        REQUIRED_RATE,
        PARTNERSHIP,
        LAST_WICKET,
        BOUNDARIES,
        OVER_SUMMARY,
        COMPARISON,
        UNSUPPORTED
    }

    record IntentClassification(AskIntent intent, String player1, String player2, Integer overNo, Integer innings, String rawReason) {}

    record SummaryDraft(String summary, List<String> highlights, String source) {}

    record AiUsageSnapshot(
            boolean enabled,
            boolean configured,
            String fastModel,
            String smartModel,
            int requestsLastMinute,
            int requestsPerMinuteLimit,
            int requestsToday,
            int requestsPerDayLimit,
            boolean circuitOpen,
            long totalFailures,
            long totalCalls
    ) {}

    ModerationResult moderateChatMessage(String text);

    List<CommentaryBatchItem> generateCommentaryBatch(List<BallCommentaryInput> balls);

    IntentClassification classifyQuestion(String question, List<String> playerNames);

    String phraseAnswer(String question, AskIntent intent, Map<String, Object> facts);

    SummaryDraft generateInningsSummary(Map<String, Object> facts);

    AiUsageSnapshot getUsage();
}
