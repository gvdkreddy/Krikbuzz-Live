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

    @Column(nullable = false, length = 16)
    private String source = "DEMO";

    @Column(name = "external_id", length = 128)
    private String externalId;

    @Column(length = 255)
    private String tournament;

    @Column(name = "match_type", length = 16)
    private String matchType;

    @Column(nullable = false, length = 16)
    private String state = "LIVE";

    @Column(name = "date_time_gmt")
    private Instant dateTimeGmt;

    @Column(name = "date_ist")
    private java.time.LocalDate dateIst;

    @Column(name = "start_time_ist", length = 64)
    private String startTimeIst;

    @Column(name = "bbb_enabled", nullable = false)
    private boolean bbbEnabled;

    @Column(name = "raw_status", columnDefinition = "TEXT")
    private String rawStatus;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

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
    public String getSource() { return source; }
    public String getExternalId() { return externalId; }
    public String getTournament() { return tournament; }
    public String getMatchType() { return matchType; }
    public String getState() { return state; }
    public Instant getDateTimeGmt() { return dateTimeGmt; }
    public java.time.LocalDate getDateIst() { return dateIst; }
    public String getStartTimeIst() { return startTimeIst; }
    public boolean isBbbEnabled() { return bbbEnabled; }
    public String getRawStatus() { return rawStatus; }
    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
