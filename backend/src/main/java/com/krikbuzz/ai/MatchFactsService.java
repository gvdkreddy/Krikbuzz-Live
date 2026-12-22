package com.krikbuzz.ai;

import com.krikbuzz.ai.AiService.AskIntent;
import com.krikbuzz.ai.AiService.IntentClassification;
import com.krikbuzz.match.MatchService;
import com.krikbuzz.match.PlayerEntity;
import com.krikbuzz.match.PlayerRepository;
import com.krikbuzz.scoring.ScorecardModels.*;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Computes authoritative, verified cricket facts strictly in Java from DB state.
 * Gemini never writes SQL and never performs arithmetic.
 */
@Service
public class MatchFactsService {
    private final MatchService matchService;
    private final PlayerRepository playerRepository;

    public MatchFactsService(MatchService matchService, PlayerRepository playerRepository) {
        this.matchService = matchService;
        this.playerRepository = playerRepository;
    }

    public List<String> allPlayerNamesForMatch(String matchId) {
        var match = matchService.requireMatch(matchId);
        List<String> names = new ArrayList<>();
        playerRepository.findByTeamIdOrderByBattingOrderAsc(match.getTeamHomeId())
                .stream().map(PlayerEntity::getName).forEach(names::add);
        playerRepository.findByTeamIdOrderByBattingOrderAsc(match.getTeamAwayId())
                .stream().map(PlayerEntity::getName).forEach(names::add);
        return names;
    }

    public Map<String, Object> computeFacts(String matchId, IntentClassification classification) {
        MatchScorecard card = matchService.getScorecard(matchId);
        InningsCard active = card.innings().get(card.innings().size() - 1);
        if (classification.innings() != null && classification.innings() >= 1 && classification.innings() <= card.innings().size()) {
            active = card.innings().get(classification.innings() - 1);
        }

        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("matchId", matchId);
        facts.put("gameNo", card.gameNo());
        facts.put("innings", active.innings());
        facts.put("battingTeam", active.battingTeamName());
        facts.put("bowlingTeam", active.bowlingTeamName());

        AskIntent intent = classification.intent();
        if (intent == AskIntent.UNSUPPORTED) {
            facts.put("unsupported", true);
            return facts;
        }

        switch (intent) {
            case SCORE -> {
                facts.put("runs", active.runs());
                facts.put("wickets", active.wickets());
                facts.put("overs", active.overs());
                facts.put("runRate", active.runRate());
                if (active.target() != null) {
                    facts.put("target", active.target());
                    facts.put("requiredRunRate", active.requiredRunRate());
                    facts.put("runsNeeded", Math.max(0, active.target() - active.runs()));
                }
            }
            case RUN_RATE -> {
                facts.put("runs", active.runs());
                facts.put("wickets", active.wickets());
                facts.put("overs", active.overs());
                facts.put("runRate", active.runRate());
            }
            case REQUIRED_RATE -> {
                if (active.target() == null) {
                    facts.put("target", null);
                    facts.put("message", "There is no target yet because this is the first innings.");
                } else {
                    int remaining = Math.max(0, 120 - active.legalBalls());
                    facts.put("target", active.target());
                    facts.put("runsNeeded", Math.max(0, active.target() - active.runs()));
                    facts.put("ballsRemaining", remaining);
                    facts.put("requiredRunRate", active.requiredRunRate());
                }
            }
            case TOP_SCORER -> {
                BattingLine top = allBatting(card).stream()
                        .max(Comparator.comparingInt(BattingLine::runs).thenComparing(Comparator.comparingInt(BattingLine::balls).reversed()))
                        .orElse(null);
                if (top == null) {
                    facts.put("message", "No runs have been scored yet in this game.");
                } else {
                    facts.put("player", top.player());
                    facts.put("runs", top.runs());
                    facts.put("balls", top.balls());
                    facts.put("fours", top.fours());
                    facts.put("sixes", top.sixes());
                    facts.put("strikeRate", top.strikeRate());
                    facts.put("dismissal", top.dismissal());
                }
            }
            case BEST_BOWLER -> {
                BowlingLine best = allBowling(card).stream()
                        .max(Comparator.comparingInt(BowlingLine::wickets)
                                .thenComparing(Comparator.comparingInt(BowlingLine::runs).reversed()))
                        .orElse(null);
                if (best == null) {
                    facts.put("message", "No overs have been bowled yet in this game.");
                } else {
                    facts.put("bowler", best.bowler());
                    facts.put("wickets", best.wickets());
                    facts.put("runs", best.runs());
                    facts.put("overs", best.overs());
                    facts.put("economy", best.economy());
                }
            }
            case PLAYER_SCORE -> {
                String pName = classification.player1();
                if (pName == null) {
                    facts.put("unsupported", true);
                    break;
                }
                BattingLine bl = findBatting(card, pName);
                BowlingLine bw = findBowling(card, pName);
                if (bl == null && bw == null) {
                    facts.put("message", pName + " has not batted or bowled yet in the current game.");
                } else {
                    facts.put("player", bl != null ? bl.player() : bw.bowler());
                    if (bl != null) {
                        facts.put("battingRuns", bl.runs());
                        facts.put("battingBalls", bl.balls());
                        facts.put("fours", bl.fours());
                        facts.put("sixes", bl.sixes());
                        facts.put("strikeRate", bl.strikeRate());
                        facts.put("dismissal", bl.dismissal());
                    }
                    if (bw != null) {
                        facts.put("bowlingOvers", bw.overs());
                        facts.put("bowlingRuns", bw.runs());
                        facts.put("bowlingWickets", bw.wickets());
                        facts.put("economy", bw.economy());
                    }
                }
            }
            case PARTNERSHIP -> {
                if (active.partnerships().isEmpty()) {
                    facts.put("message", "No partnership has started yet.");
                } else {
                    Partnership p = active.partnerships().get(active.partnerships().size() - 1);
                    facts.put("batter1", p.batter1());
                    facts.put("batter2", p.batter2());
                    facts.put("runs", p.runs());
                    facts.put("balls", p.balls());
                    facts.put("wicketNo", p.wicketNo());
                }
            }
            case LAST_WICKET -> {
                if (active.fallOfWickets().isEmpty()) {
                    facts.put("playerOut", null);
                    facts.put("message", "No wickets have fallen yet in the current innings.");
                } else {
                    FallOfWicket f = active.fallOfWickets().get(active.fallOfWickets().size() - 1);
                    facts.put("playerOut", f.playerOut());
                    facts.put("bowler", f.bowler());
                    facts.put("dismissal", f.dismissal());
                    facts.put("scoreAtFall", f.runs() + "/" + f.wicketNo());
                    facts.put("overs", f.overs());
                }
            }
            case BOUNDARIES -> {
                if (classification.player1() != null) {
                    BattingLine bl = findBatting(card, classification.player1());
                    if (bl == null) {
                        facts.put("message", classification.player1() + " has not batted yet in this game.");
                        break;
                    }
                    facts.put("player", bl.player());
                    facts.put("fours", bl.fours());
                    facts.put("sixes", bl.sixes());
                    facts.put("totalBoundaries", bl.fours() + bl.sixes());
                } else {
                    int fours = active.batting().stream().mapToInt(BattingLine::fours).sum();
                    int sixes = active.batting().stream().mapToInt(BattingLine::sixes).sum();
                    facts.put("fours", fours);
                    facts.put("sixes", sixes);
                    facts.put("totalBoundaries", fours + sixes);
                }
            }
            case OVER_SUMMARY -> {
                if (active.overSummaries().isEmpty()) {
                    facts.put("message", "No deliveries have been bowled in this innings yet.");
                } else {
                    InningsCard finalActive = active;
                    Integer requestedOver = classification.overNo();
                    OverSummary os;
                    if (requestedOver != null && requestedOver == -1) {
                        // Sentinel for "previous over" / "last over"
                        int size = finalActive.overSummaries().size();
                        os = size >= 2 ? finalActive.overSummaries().get(size - 2) : finalActive.overSummaries().get(size - 1);
                    } else if (requestedOver != null) {
                        os = finalActive.overSummaries().stream()
                                .filter(o -> o.overNo() == requestedOver)
                                .findFirst()
                                .orElse(null);
                    } else {
                        os = finalActive.overSummaries().get(finalActive.overSummaries().size() - 1);
                    }
                    if (os == null) {
                        facts.put("message", "Over " + requestedOver + " has not been bowled yet.");
                    } else {
                        facts.put("overNo", os.overNo());
                        facts.put("bowler", os.bowler());
                        facts.put("runs", os.runs());
                        facts.put("wickets", os.wickets());
                        facts.put("cumulativeRuns", os.cumulativeRuns());
                        facts.put("cumulativeWickets", os.cumulativeWickets());
                    }
                }
            }
            case COMPARISON -> {
                if (classification.player1() == null || classification.player2() == null) {
                    facts.put("unsupported", true);
                    break;
                }
                BattingLine b1 = findBatting(card, classification.player1());
                BattingLine b2 = findBatting(card, classification.player2());
                if (b1 == null || b2 == null) {
                    facts.put("message", "One or both players have not batted yet in the current game.");
                } else {
                    facts.put("player1", b1.player());
                    facts.put("p1Runs", b1.runs());
                    facts.put("p1Balls", b1.balls());
                    facts.put("p1StrikeRate", b1.strikeRate());
                    facts.put("player2", b2.player());
                    facts.put("p2Runs", b2.runs());
                    facts.put("p2Balls", b2.balls());
                    facts.put("p2StrikeRate", b2.strikeRate());
                }
            }
            default -> facts.put("unsupported", true);
        }
        return facts;
    }

    public Map<String, Object> computeInningsSummaryFacts(String matchId, int gameNo, int inningsNo) {
        MatchScorecard card = matchService.getScorecard(matchId);
        InningsCard target = card.innings().stream()
                .filter(c -> c.innings() == inningsNo)
                .findFirst()
                .orElse(card.innings().get(0));

        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("matchId", matchId);
        facts.put("gameNo", gameNo);
        facts.put("innings", target.innings());
        facts.put("battingTeam", target.battingTeamName());
        facts.put("bowlingTeam", target.bowlingTeamName());
        facts.put("runs", target.runs());
        facts.put("wickets", target.wickets());
        facts.put("overs", target.overs());
        facts.put("runRate", target.runRate());
        facts.put("extras", target.extras().total());
        facts.put("endReason", target.endReason() != null ? target.endReason() : "Completed");
        int fours = target.batting().stream().mapToInt(BattingLine::fours).sum();
        int sixes = target.batting().stream().mapToInt(BattingLine::sixes).sum();
        facts.put("fours", fours);
        facts.put("sixes", sixes);

        target.batting().stream()
                .max(Comparator.comparingInt(BattingLine::runs))
                .ifPresent(top -> {
                    facts.put("topScorer", top.player());
                    facts.put("topScorerRuns", top.runs());
                    facts.put("topScorerBalls", top.balls());
                });
        target.bowling().stream()
                .max(Comparator.comparingInt(BowlingLine::wickets)
                        .thenComparing(Comparator.comparingInt(BowlingLine::runs).reversed()))
                .ifPresent(best -> {
                    facts.put("bestBowler", best.bowler());
                    facts.put("bestBowlerWickets", best.wickets());
                    facts.put("bestBowlerRuns", best.runs());
                    facts.put("bestBowlerOvers", best.overs());
                });
        return facts;
    }

    private List<BattingLine> allBatting(MatchScorecard card) {
        List<BattingLine> all = new ArrayList<>();
        for (InningsCard c : card.innings()) {
            all.addAll(c.batting());
        }
        return all;
    }

    private List<BowlingLine> allBowling(MatchScorecard card) {
        List<BowlingLine> all = new ArrayList<>();
        for (InningsCard c : card.innings()) {
            all.addAll(c.bowling());
        }
        return all;
    }

    private BattingLine findBatting(MatchScorecard card, String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return allBatting(card).stream()
                .filter(b -> b.player().equalsIgnoreCase(name) || b.player().toLowerCase(Locale.ROOT).contains(lower))
                .findFirst().orElse(null);
    }

    private BowlingLine findBowling(MatchScorecard card, String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return allBowling(card).stream()
                .filter(b -> b.bowler().equalsIgnoreCase(name) || b.bowler().toLowerCase(Locale.ROOT).contains(lower))
                .findFirst().orElse(null);
    }
}
