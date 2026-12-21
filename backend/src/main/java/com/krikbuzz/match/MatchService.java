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

import java.util.*;

@Service
public class MatchService {
    private final MatchRepository matchRepository;
    private final TeamRepository teamRepository;
    private final GameRepository gameRepository;
    private final BallRepository ballRepository;

    public MatchService(
            MatchRepository matchRepository,
            TeamRepository teamRepository,
            GameRepository gameRepository,
            BallRepository ballRepository
    ) {
        this.matchRepository = matchRepository;
        this.teamRepository = teamRepository;
        this.gameRepository = gameRepository;
        this.ballRepository = ballRepository;
    }

    public MatchEntity requireMatch(String matchId) {
        return matchRepository.findById(matchId)
                .orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "Unknown match: " + matchId));
    }

    @Transactional(readOnly = true)
    public List<MatchSummary> listMatches() {
        List<MatchEntity> matches = matchRepository.findAll();
        return matches.stream().map(this::buildSummary).toList();
    }

    @Transactional(readOnly = true)
    public MatchSummary getSummary(String matchId) {
        return buildSummary(requireMatch(matchId));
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

    private MatchSummary buildSummary(MatchEntity match) {
        TeamEntity home = teamRepository.findById(match.getTeamHomeId()).orElseThrow();
        TeamEntity away = teamRepository.findById(match.getTeamAwayId()).orElseThrow();
        long lastSeq = ballRepository.findMaxSeq(match.getId());
        MatchScorecard card = getScorecard(match.getId());
        InningsCard active = card.innings().get(card.innings().size() - 1);
        ScoreSnapshot snap = new ScoreSnapshot(
                active.runs(), active.wickets(), active.overs(),
                active.runRate(), active.target(), active.requiredRunRate()
        );
        return new MatchSummary(
                match.getId(),
                match.getTitle(),
                match.getVenue(),
                match.getOversLimit(),
                match.getStatus(),
                match.getCurrentGameNo(),
                lastSeq,
                active.innings(),
                TeamView.from(home),
                TeamView.from(away),
                snap
        );
    }
}
