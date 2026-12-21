package com.krikbuzz.match;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "games")
public class GameEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "game_no", nullable = false)
    private int gameNo;

    @Column(name = "batting_first_team_id", nullable = false, length = 32)
    private String battingFirstTeamId;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "winner_team_id", length = 32)
    private String winnerTeamId;

    @Column(name = "result_text", length = 255)
    private String resultText;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "ended_at")
    private Instant endedAt;

    public GameEntity() {}

    public GameEntity(String matchId, int gameNo, String battingFirstTeamId) {
        this.matchId = matchId;
        this.gameNo = gameNo;
        this.battingFirstTeamId = battingFirstTeamId;
        this.status = "LIVE";
        this.startedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public int getGameNo() { return gameNo; }
    public String getBattingFirstTeamId() { return battingFirstTeamId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getWinnerTeamId() { return winnerTeamId; }
    public void setWinnerTeamId(String winnerTeamId) { this.winnerTeamId = winnerTeamId; }
    public String getResultText() { return resultText; }
    public void setResultText(String resultText) { this.resultText = resultText; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getEndedAt() { return endedAt; }
    public void setEndedAt(Instant endedAt) { this.endedAt = endedAt; }
}
