package com.krikbuzz.match;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.MatchDtos.*;
import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ScoreSnapshot;
import com.krikbuzz.scoring.ScorecardModels.InningsCard;
import com.krikbuzz.scoring.ScorecardModels.MatchScorecard;
import com.krikbuzz.scoring.ScoringEngine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.*;

@Service
public class MatchService {
    private final MatchRepository matchRepository;
    private final TeamRepository teamRepository;
    private final GameRepository gameRepository;
    private final BallRepository ballRepository;
    private final RealMatchPersistenceService realPersistence;
    private final JsonMapper jsonMapper;

    public MatchService(
            MatchRepository matchRepository,
            TeamRepository teamRepository,
            GameRepository gameRepository,
            BallRepository ballRepository,
            RealMatchPersistenceService realPersistence,
            JsonMapper jsonMapper
    ) {
        this.matchRepository = matchRepository;
        this.teamRepository = teamRepository;
        this.gameRepository = gameRepository;
        this.ballRepository = ballRepository;
        this.realPersistence = realPersistence;
        this.jsonMapper = jsonMapper;
    }

    public MatchEntity requireMatch(String matchId) {
        return matchRepository.findById(matchId)
                .orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "Unknown match: " + matchId));
    }

    @Transactional(readOnly = true)
    public List<MatchSummary> listMatches() {
        List<MatchEntity> matches = matchRepository.findAll();
        boolean hasReal = matches.stream().anyMatch(m -> "REAL".equalsIgnoreCase(m.getSource()));
        Map<String, Map<String, Object>> realSnapshots = hasReal
                ? realPersistence.getLatestSnapshotsForAllMatches()
                : Map.of();
        return matches.stream()
                .map(m -> buildSummary(m, realSnapshots.get(m.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public MatchSummary getSummary(String matchId) {
        MatchEntity match = requireMatch(matchId);
        Map<String, Object> realSnapshot = "REAL".equalsIgnoreCase(match.getSource())
                ? realPersistence.getLatestSnapshot(match.getId()).orElse(null)
                : null;
        return buildSummary(match, realSnapshot);
    }

    @Transactional(readOnly = true)
    public MatchScorecard getScorecard(String matchId) {
        MatchEntity match = requireMatch(matchId);
        int gameNo = match.getCurrentGameNo();
        GameEntity game = gameRepository.findByMatchIdAndGameNo(matchId, gameNo).orElse(null);
        String battingFirst = game != null ? game.getBattingFirstTeamId() : match.getTeamHomeId();
        TeamEntity home = teamRepository.findById(match.getTeamHomeId()).orElseThrow();
        TeamEntity away = teamRepository.findById(match.getTeamAwayId()).orElseThrow();
        List<BallRecord> balls = ballRepository.findByMatchIdAndGameNoOrderBySeqAsc(matchId, gameNo)
                .stream().map(BallEntity::toRecord).toList();
        return ScoringEngine.buildMatchScorecard(
                match.getId(), gameNo,
                home.getId(), home.getName(),
                away.getId(), away.getName(),
                battingFirst, balls, match.getOversLimit()
        );
    }

    @Transactional(readOnly = true)
    public List<BallMessage> getBallsSince(String matchId, long since) {
        MatchEntity match = requireMatch(matchId);
        long safeSince = Math.max(0L, since);
        List<BallEntity> entities = ballRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, safeSince);
        if (entities.isEmpty()) {
            return List.of();
        }
        // Group by (gameNo, innings) and compute accurate cumulative score snapshots per ball.
        // If replay starts mid-game, load earlier balls of the same game(s) so snapshots remain exact.
        Set<Integer> gamesNeeded = new LinkedHashSet<>();
        for (BallEntity e : entities) {
            gamesNeeded.add(e.getGameNo());
        }

        Map<Integer, List<BallRecord>> gameBalls = new HashMap<>();
        for (int gNo : gamesNeeded) {
            List<BallRecord> allForGame = ballRepository.findByMatchIdAndGameNoOrderBySeqAsc(matchId, gNo)
                    .stream().map(BallEntity::toRecord).toList();
            gameBalls.put(gNo, allForGame);
        }

        Map<Long, BallMessage> messagesBySeq = new HashMap<>(entities.size() * 2);
        for (Map.Entry<Integer, List<BallRecord>> entry : gameBalls.entrySet()) {
            List<BallRecord> inn1SoFar = new ArrayList<>();
            List<BallRecord> inn2SoFar = new ArrayList<>();
            int inn1Total = 0;
            for (BallRecord r : entry.getValue()) {
                ScoreSnapshot snap;
                if (r.innings() == 1) {
                    inn1SoFar.add(r);
                    inn1Total += r.totalRuns();
                    snap = ScoringEngine.snapshotAfterBalls(inn1SoFar, null, match.getOversLimit());
                } else {
                    inn2SoFar.add(r);
                    snap = ScoringEngine.snapshotAfterBalls(inn2SoFar, inn1Total + 1, match.getOversLimit());
                }
                if (r.seq() > safeSince) {
                    messagesBySeq.put(r.seq(), BallMessage.from(r, snap));
                }
            }
        }

        List<BallMessage> result = new ArrayList<>(entities.size());
        for (BallEntity e : entities) {
            BallMessage msg = messagesBySeq.get(e.getSeq());
            if (msg != null) {
                result.add(msg);
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public BallMessage toBallMessageWithSnapshot(MatchEntity match, BallRecord newBall) {
        List<BallRecord> gameBalls = ballRepository.findByMatchIdAndGameNoOrderBySeqAsc(match.getId(), newBall.gameNo())
                .stream().map(BallEntity::toRecord).toList();
        return computeSingleBallMessage(match, gameBalls, newBall);
    }

    public BallMessage computeSingleBallMessage(MatchEntity match, List<BallRecord> gameBallsIncludingNew, BallRecord targetBall) {
        int inn1Runs = 0;
        List<BallRecord> activeInningsBalls = new ArrayList<>();
        for (BallRecord r : gameBallsIncludingNew) {
            if (r.seq() > targetBall.seq()) {
                break;
            }
            if (r.innings() == 1) {
                inn1Runs += r.totalRuns();
            }
            if (r.innings() == targetBall.innings()) {
                activeInningsBalls.add(r);
            }
        }
        Integer target = targetBall.innings() == 2 ? inn1Runs + 1 : null;
        ScoreSnapshot snap = ScoringEngine.snapshotAfterBalls(activeInningsBalls, target, match.getOversLimit());
        return BallMessage.from(targetBall, snap);
    }

    private MatchSummary buildSummary(MatchEntity match, Map<String, Object> realSnapshot) {
        TeamEntity home = teamRepository.findById(match.getTeamHomeId()).orElseThrow();
        TeamEntity away = teamRepository.findById(match.getTeamAwayId()).orElseThrow();

        long lastSeq;
        int currentInnings;
        ScoreSnapshot snap;
        if ("REAL".equalsIgnoreCase(match.getSource())) {
            RealSnapshotView view = parseRealSnapshot(realSnapshot);
            lastSeq = view.lastSeq();
            currentInnings = view.currentInnings();
            snap = view.score();
        } else {
            lastSeq = ballRepository.findMaxSeq(match.getId());
            MatchScorecard card = getScorecard(match.getId());
            InningsCard active = card.innings().get(card.innings().size() - 1);
            currentInnings = active.innings();
            snap = new ScoreSnapshot(
                    active.runs(), active.wickets(), active.overs(),
                    active.runRate(), active.target(), active.requiredRunRate()
            );
        }

        return new MatchSummary(
                match.getId(),
                match.getTitle(),
                match.getVenue(),
                match.getOversLimit(),
                match.getStatus(),
                match.getCurrentGameNo(),
                lastSeq,
                currentInnings,
                TeamView.from(home),
                TeamView.from(away),
                snap
        );
    }

    private record RealSnapshotView(long lastSeq, int currentInnings, ScoreSnapshot score) {}

    @SuppressWarnings("unchecked")
    private RealSnapshotView parseRealSnapshot(Map<String, Object> row) {
        if (row == null || row.isEmpty()) {
            return new RealSnapshotView(0L, 1, new ScoreSnapshot(0, 0, "0.0", 0.0, null, null));
        }
        long seq = row.get("seq") instanceof Number n ? n.longValue() : 0L;
        Double crrCol = row.get("current_rr") instanceof Number n ? n.doubleValue() : null;
        Integer targetCol = row.get("target") instanceof Number n ? n.intValue() : null;
        Double rrrCol = row.get("required_rr") instanceof Number n ? n.doubleValue() : null;

        int runs = 0;
        int wickets = 0;
        String overs = "0.0";
        Double inningRr = null;
        int currentInnings = 1;

        Object scoresRaw = row.get("scores_json");
        if (scoresRaw instanceof String scoresJson && !scoresJson.isBlank()) {
            try {
                List<Map<String, Object>> list = jsonMapper.readValue(scoresJson, List.class);
                if (list != null && !list.isEmpty()) {
                    currentInnings = list.size();
                    Map<String, Object> latest = list.get(list.size() - 1);
                    if (latest != null) {
                        runs = latest.get("runs") instanceof Number n ? n.intValue() : 0;
                        wickets = latest.get("wickets") instanceof Number n ? n.intValue() : 0;
                        double oversVal = latest.get("overs") instanceof Number n ? n.doubleValue() : 0.0;
                        overs = formatOvers(oversVal);
                        inningRr = latest.get("runRate") instanceof Number n ? n.doubleValue() : null;
                    }
                }
            } catch (Exception ignored) {
                // Keep safe zero defaults if snapshot JSON is malformed
            }
        }
        double effectiveRr = crrCol != null ? crrCol : (inningRr != null ? inningRr : 0.0);
        return new RealSnapshotView(seq, currentInnings, new ScoreSnapshot(runs, wickets, overs, effectiveRr, targetCol, rrrCol));
    }

    static String formatOvers(double overs) {
        if (overs == Math.rint(overs)) {
            return String.format(Locale.ROOT, "%.1f", overs);
        }
        return BigDecimal.valueOf(overs).stripTrailingZeros().toPlainString();
    }
}
