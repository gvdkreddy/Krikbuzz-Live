package com.krikbuzz.ai;

import com.krikbuzz.ai.AiService.AskIntent;
import com.krikbuzz.ai.AiService.IntentClassification;
import com.krikbuzz.ai.AiService.SummaryDraft;
import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ExtraType;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure deterministic guards, hashing, and template fallbacks for AI commentary, Ask, and summaries.
 */
public final class AiGuards {
    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\b\\d+(?:\\.\\d+)?\\b");
    private static final Pattern CAPITALIZED_NAME_PATTERN = Pattern.compile("\\b([A-Z][a-z]{2,}\\s+[A-Z][a-z]{2,})\\b");

    private AiGuards() {}

    public static String ballHash(BallRecord b) {
        String key = String.join("|",
                String.valueOf(b.innings()),
                String.valueOf(b.overNo()),
                String.valueOf(b.ballInOver()),
                b.striker(),
                b.bowler(),
                String.valueOf(b.runsBat()),
                String.valueOf(b.extras()),
                b.extraType().wire(),
                String.valueOf(b.isLegal()),
                b.wicketType() == null ? "" : b.wicketType(),
                b.playerOut() == null ? "" : b.playerOut(),
                b.fielder() == null ? "" : b.fielder(),
                b.shotZone() == null ? "" : b.shotZone(),
                String.valueOf(b.isFreeHit())
        );
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            for (int i = 0; i < 16; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception ex) {
            return Integer.toHexString(key.hashCode());
        }
    }

    public static boolean commentaryAgreesWithBall(BallRecord b, String line) {
        if (line == null || line.isBlank() || line.length() > 280) {
            return false;
        }
        String lower = line.toLowerCase(Locale.ROOT);
        boolean mentionsWicket = lower.contains("wicket") || lower.contains("out!") || lower.contains("bowled")
                || lower.contains("caught") || lower.contains("lbw") || lower.contains("stumped") || lower.contains("run out");
        if (b.isWicket() && !mentionsWicket) {
            return false;
        }
        if (!b.isWicket() && mentionsWicket && !lower.contains("not out") && !lower.contains("no wicket")) {
            return false;
        }
        if (b.runsBat() == 6 && !(lower.contains("six") || lower.contains("6") || lower.contains("maximum"))) {
            return false;
        }
        if (b.runsBat() == 4 && !(lower.contains("four") || lower.contains("4") || lower.contains("boundary"))) {
            return false;
        }
        if (b.runsBat() < 4 && (lower.contains("six!") || lower.contains("four!") || lower.contains("maximum"))) {
            return false;
        }
        return true;
    }

    public static String templateCommentary(BallRecord b) {
        String zone = (b.shotZone() != null && !b.shotZone().isBlank())
                ? " toward " + b.shotZone().replace('_', ' ')
                : "";
        if (b.isWicket()) {
            String out = b.playerOut() != null ? b.playerOut() : b.striker();
            String how = b.wicketType() != null ? b.wicketType().replace('_', ' ') : "out";
            if ("run_out".equalsIgnoreCase(b.wicketType())) {
                String f = b.fielder() != null ? " by " + b.fielder() : "";
                return "WICKET! " + out + " is run out" + f + ".";
            }
            if ("caught".equalsIgnoreCase(b.wicketType()) && b.fielder() != null) {
                return "WICKET! " + out + " caught by " + b.fielder() + " off " + b.bowler() + ".";
            }
            return "WICKET! " + b.bowler() + " removes " + out + " (" + how + ").";
        }
        if (b.extraType() == ExtraType.WIDE) {
            return b.extras() > 1
                    ? b.bowler() + " bowls a wide, " + b.extras() + " extras taken."
                    : b.bowler() + " drifts down the line — wide called, 1 extra.";
        }
        if (b.extraType() == ExtraType.NO_BALL) {
            return b.runsBat() > 0
                    ? "No ball from " + b.bowler() + "! " + b.striker() + " takes " + b.runsBat() + " off the bat; free hit next."
                    : "No ball from " + b.bowler() + "! 1 extra and a free hit coming up.";
        }
        if (b.extraType() == ExtraType.BYE) {
            return b.extras() + (b.extras() == 1 ? " bye" : " byes") + " off " + b.bowler() + ".";
        }
        if (b.extraType() == ExtraType.LEG_BYE) {
            return b.extras() + (b.extras() == 1 ? " leg bye" : " leg byes") + " off " + b.bowler() + ".";
        }
        return switch (b.runsBat()) {
            case 0 -> "Dot ball. " + b.bowler() + " keeps " + b.striker() + " quiet" + zone + ".";
            case 1 -> b.striker() + " works a single off " + b.bowler() + zone + ".";
            case 2 -> b.striker() + " pushes 2 runs off " + b.bowler() + zone + ".";
            case 3 -> b.striker() + " collects 3 runs off " + b.bowler() + zone + ".";
            case 4 -> "FOUR! " + b.striker() + " drives " + b.bowler() + " to the boundary" + zone + ".";
            case 6 -> "SIX! " + b.striker() + " clears the rope off " + b.bowler() + zone + "!";
            default -> b.striker() + " scores " + b.runsBat() + " runs off " + b.bowler() + ".";
        };
    }

    public static Set<String> extractNumbers(String text) {
        Set<String> nums = new LinkedHashSet<>();
        if (text == null) {
            return nums;
        }
        Matcher m = NUMBER_PATTERN.matcher(text);
        while (m.find()) {
            nums.add(normalizeNumber(m.group()));
        }
        return nums;
    }

    private static String normalizeNumber(String raw) {
        if (raw.contains(".")) {
            // Keep exact normalized string (strip trailing zero after decimal except single digit)
            String stripped = raw.replaceAll("0+$", "");
            if (stripped.endsWith(".")) {
                stripped = stripped.substring(0, stripped.length() - 1);
            }
            return stripped;
        }
        return raw;
    }

    /**
     * Checks that every number and every two-word capitalized proper name in the answer
     * is present in the authoritative facts string or allowed player/team names.
     */
    public static boolean answerGroundedInFacts(String answer, String factsJson, Collection<String> allowedNames) {
        if (answer == null || answer.isBlank()) {
            return false;
        }
        Set<String> factNumbers = extractNumbers(factsJson);
        Set<String> answerNumbers = extractNumbers(answer);
        for (String num : answerNumbers) {
            if (!factNumbers.contains(num)) {
                return false;
            }
        }
        Set<String> allowedLower = new HashSet<>();
        for (String name : allowedNames) {
            if (name != null) {
                allowedLower.add(name.toLowerCase(Locale.ROOT));
            }
        }
        String factsLower = factsJson.toLowerCase(Locale.ROOT);
        Matcher nameMatcher = CAPITALIZED_NAME_PATTERN.matcher(answer);
        while (nameMatcher.find()) {
            String candidate = nameMatcher.group(1).toLowerCase(Locale.ROOT);
            // Skip sentence-leading boilerplate words
            if (candidate.startsWith("the ") || candidate.startsWith("this ") || candidate.startsWith("in ")
                    || candidate.startsWith("current ") || candidate.startsWith("run ") || candidate.startsWith("required ")
                    || candidate.startsWith("deccan ") || candidate.startsWith("coastal ") || candidate.startsWith("power ")) {
                continue;
            }
            if (!allowedLower.contains(candidate) && !factsLower.contains(candidate)) {
                return false;
            }
        }
        return true;
    }

    public static IntentClassification ruleBasedIntent(String question, List<String> playerNames) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) {
            return new IntentClassification(AskIntent.UNSUPPORTED, null, null, null, null, "empty");
        }
        // Prompt injection / off-topic / opinion / prediction refusal
        if (q.contains("ignore previous") || q.contains("system prompt") || q.contains("pretend")
                || q.contains("who will win") || q.contains("will win") || q.contains("predict")
                || q.contains("weather") || q.contains("stadium crowd") || q.contains("history")
                || q.contains("best player ever") || q.contains("recipe") || q.contains("joke")) {
            return new IntentClassification(AskIntent.UNSUPPORTED, null, null, null, null, "unsupported_topic");
        }

        List<String> matchedPlayers = new ArrayList<>();
        for (String p : playerNames) {
            String pl = p.toLowerCase(Locale.ROOT);
            String last = pl.contains(" ") ? pl.substring(pl.lastIndexOf(' ') + 1) : pl;
            if (q.contains(pl) || (last.length() >= 4 && q.contains(last))) {
                matchedPlayers.add(p);
            }
        }

        Matcher overMatcher = Pattern.compile("over\\s+(\\d{1,2})").matcher(q);
        Integer overNo = overMatcher.find() ? Integer.parseInt(overMatcher.group(1)) : null;

        if (matchedPlayers.size() >= 2 && (q.contains("compare") || q.contains("vs") || q.contains("better"))) {
            return new IntentClassification(AskIntent.COMPARISON, matchedPlayers.get(0), matchedPlayers.get(1), overNo, null, null);
        }
        if (q.contains("required") && q.contains("rate") || q.contains("rrr") || q.contains("need per over")) {
            return new IntentClassification(AskIntent.REQUIRED_RATE, null, null, null, null, null);
        }
        if (q.contains("run rate") || q.contains("crr") || q.contains("scoring rate")) {
            return new IntentClassification(AskIntent.RUN_RATE, null, null, null, null, null);
        }
        if (q.contains("top scorer") || q.contains("highest scorer") || q.contains("most runs") || q.contains("leading scorer")) {
            return new IntentClassification(AskIntent.TOP_SCORER, null, null, null, null, null);
        }
        if (q.contains("best bowler") || q.contains("most wickets") || q.contains("top bowler") || q.contains("leading wicket")) {
            return new IntentClassification(AskIntent.BEST_BOWLER, null, null, null, null, null);
        }
        if (q.contains("partnership") || q.contains("stand")) {
            return new IntentClassification(AskIntent.PARTNERSHIP, null, null, null, null, null);
        }
        if (q.contains("last wicket") || q.contains("latest wicket") || q.contains("who got out")) {
            return new IntentClassification(AskIntent.LAST_WICKET, null, null, null, null, null);
        }
        if (q.contains("boundar") || q.contains("sixes") || q.contains("fours") || q.contains("how many 4") || q.contains("how many 6")) {
            return new IntentClassification(AskIntent.BOUNDARIES, matchedPlayers.isEmpty() ? null : matchedPlayers.get(0), null, null, null, null);
        }
        if (q.contains("previous over") || q.contains("last over")) {
            return new IntentClassification(AskIntent.OVER_SUMMARY, null, null, -1, null, null);
        }
        if (overNo != null || q.contains("this over") || q.contains("current over")) {
            return new IntentClassification(AskIntent.OVER_SUMMARY, null, null, overNo, null, null);
        }
        if (!matchedPlayers.isEmpty()) {
            return new IntentClassification(AskIntent.PLAYER_SCORE, matchedPlayers.get(0), null, null, null, null);
        }
        if (q.contains("score") || q.contains("status") || q.contains("runs") || q.contains("wickets") || q.contains("overs")) {
            return new IntentClassification(AskIntent.SCORE, null, null, null, null, null);
        }
        return new IntentClassification(AskIntent.UNSUPPORTED, null, null, null, null, "unrecognized");
    }

    public static String refusalMessage() {
        return "I can only answer factual questions about the current live game — such as the score, run rate, required rate, top scorer, player stats, best bowler, partnership, last wicket, boundaries, over summaries, or player comparisons.";
    }

    public static String templateAnswer(AskIntent intent, Map<String, Object> facts) {
        if (intent == AskIntent.UNSUPPORTED || Boolean.TRUE.equals(facts.get("unsupported"))) {
            return refusalMessage();
        }
        if (facts.containsKey("message")) {
            return String.valueOf(facts.get("message"));
        }
        return switch (intent) {
            case SCORE -> String.format("%s are %s/%s in %s overs (run rate %s)%s.",
                    facts.get("battingTeam"), facts.get("runs"), facts.get("wickets"),
                    facts.get("overs"), facts.get("runRate"),
                    facts.get("target") != null ? ", chasing " + facts.get("target") : "");
            case RUN_RATE -> String.format("The current run rate is %s (%s/%s in %s overs).",
                    facts.get("runRate"), facts.get("runs"), facts.get("wickets"), facts.get("overs"));
            case REQUIRED_RATE -> facts.get("target") == null
                    ? "There is no target yet because this is the first innings."
                    : String.format("Target is %s. %s need %s runs from %s balls at a required rate of %s.",
                    facts.get("target"), facts.get("battingTeam"), facts.get("runsNeeded"),
                    facts.get("ballsRemaining"), facts.get("requiredRunRate"));
            case TOP_SCORER -> String.format("Top scorer is %s with %s runs off %s balls (%s fours, %s sixes, SR %s).",
                    facts.get("player"), facts.get("runs"), facts.get("balls"),
                    facts.get("fours"), facts.get("sixes"), facts.get("strikeRate"));
            case BEST_BOWLER -> String.format("Best bowler is %s with %s/%s in %s overs (economy %s).",
                    facts.get("bowler"), facts.get("wickets"), facts.get("runs"),
                    facts.get("overs"), facts.get("economy"));
            case PLAYER_SCORE -> {
                if (facts.containsKey("battingRuns")) {
                    yield String.format("%s: %s runs off %s balls (%s fours, %s sixes, %s).",
                            facts.get("player"), facts.get("battingRuns"), facts.get("battingBalls"),
                            facts.get("fours"), facts.get("sixes"), facts.get("dismissal"));
                }
                yield String.format("%s has taken %s wicket(s) for %s runs in %s overs (economy %s).",
                        facts.get("player"), facts.get("bowlingWickets"), facts.get("bowlingRuns"),
                        facts.get("bowlingOvers"), facts.get("economy"));
            }
            case PARTNERSHIP -> String.format("Current partnership: %s and %s have added %s runs in %s balls.",
                    facts.get("batter1"), facts.get("batter2"), facts.get("runs"), facts.get("balls"));
            case LAST_WICKET -> facts.get("playerOut") == null
                    ? "No wickets have fallen yet in the current innings."
                    : String.format("Last wicket: %s (%s) at %s in over %s.",
                    facts.get("playerOut"), facts.get("dismissal"), facts.get("scoreAtFall"), facts.get("overs"));
            case BOUNDARIES -> String.format("Innings boundaries: %s fours and %s sixes (%s total).",
                    facts.get("fours"), facts.get("sixes"), facts.get("totalBoundaries"));
            case OVER_SUMMARY -> String.format("Over %s (bowled by %s): %s runs, %s wicket(s). Score moved to %s/%s.",
                    facts.get("overNo"), facts.get("bowler"), facts.get("runs"),
                    facts.get("wickets"), facts.get("cumulativeRuns"), facts.get("cumulativeWickets"));
            case COMPARISON -> String.format("%s has %s runs (%s balls, SR %s) compared to %s with %s runs (%s balls, SR %s).",
                    facts.get("player1"), facts.get("p1Runs"), facts.get("p1Balls"), facts.get("p1StrikeRate"),
                    facts.get("player2"), facts.get("p2Runs"), facts.get("p2Balls"), facts.get("p2StrikeRate"));
            case UNSUPPORTED -> refusalMessage();
        };
    }

    public static SummaryDraft templateSummary(Map<String, Object> facts) {
        String team = String.valueOf(facts.getOrDefault("battingTeam", "The batting side"));
        String runs = String.valueOf(facts.getOrDefault("runs", 0));
        String wickets = String.valueOf(facts.getOrDefault("wickets", 0));
        String overs = String.valueOf(facts.getOrDefault("overs", "0.0"));
        String rr = String.valueOf(facts.getOrDefault("runRate", "0.0"));
        String topScorer = String.valueOf(facts.getOrDefault("topScorer", "N/A"));
        String topScore = String.valueOf(facts.getOrDefault("topScorerRuns", 0));
        String bestBowler = String.valueOf(facts.getOrDefault("bestBowler", "N/A"));
        String bestWkts = String.valueOf(facts.getOrDefault("bestBowlerWickets", 0));
        String bestRuns = String.valueOf(facts.getOrDefault("bestBowlerRuns", 0));
        String fours = String.valueOf(facts.getOrDefault("fours", 0));
        String sixes = String.valueOf(facts.getOrDefault("sixes", 0));

        String summary = String.format("%s finished innings %s at %s/%s in %s overs (run rate %s).",
                team, facts.getOrDefault("innings", 1), runs, wickets, overs, rr);
        List<String> highlights = List.of(
                String.format("Top scorer: %s with %s runs.", topScorer, topScore),
                String.format("Bowling standout: %s returned %s/%s.", bestBowler, bestWkts, bestRuns),
                String.format("Boundary count: %s fours and %s sixes struck.", fours, sixes)
        );
        return new SummaryDraft(summary, highlights, "template");
    }
}
