package com.krikbuzz.match;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "matches")
public class MatchEntity {
    @Id
    @Column(length = 64)
    private String id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "team_home_id", nullable = false, length = 32)
    private String teamHomeId;

    @Column(name = "team_away_id", nullable = false, length = 32)
    private String teamAwayId;

    @Column(nullable = false, length = 200)
    private String venue;

    @Column(name = "overs_limit", nullable = false)
    private int oversLimit;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "current_game_no", nullable = false)
    private int currentGameNo;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public MatchEntity() {}

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getTeamHomeId() { return teamHomeId; }
    public String getTeamAwayId() { return teamAwayId; }
    public String getVenue() { return venue; }
    public int getOversLimit() { return oversLimit; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getCurrentGameNo() { return currentGameNo; }
    public void setCurrentGameNo(int currentGameNo) { this.currentGameNo = currentGameNo; }
    public Instant getCreatedAt() { return createdAt; }
}
