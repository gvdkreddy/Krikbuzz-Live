package com.krikbuzz.prediction;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "predictions")
public class PredictionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "game_no", nullable = false)
    private int gameNo;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private int innings;

    @Column(name = "over_no", nullable = false)
    private int overNo;

    @Column(nullable = false, length = 8)
    private String bucket;

    @Column(name = "actual_runs")
    private Integer actualRuns;

    @Column(name = "actual_bucket", length = 8)
    private String actualBucket;

    private Integer points;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "scored_at")
    private Instant scoredAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public PredictionEntity() {}

    public PredictionEntity(String matchId, int gameNo, Long userId, int innings, int overNo, String bucket) {
        this.matchId = matchId;
        this.gameNo = gameNo;
        this.userId = userId;
        this.innings = innings;
        this.overNo = overNo;
        this.bucket = bucket;
        this.status = "PENDING";
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public int getGameNo() { return gameNo; }
    public Long getUserId() { return userId; }
    public int getInnings() { return innings; }
    public int getOverNo() { return overNo; }
    public String getBucket() { return bucket; }
    public Integer getActualRuns() { return actualRuns; }
    public void setActualRuns(Integer actualRuns) { this.actualRuns = actualRuns; }
    public String getActualBucket() { return actualBucket; }
    public void setActualBucket(String actualBucket) { this.actualBucket = actualBucket; }
    public Integer getPoints() { return points; }
    public void setPoints(Integer points) { this.points = points; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getScoredAt() { return scoredAt; }
    public void setScoredAt(Instant scoredAt) { this.scoredAt = scoredAt; }
    public Instant getCreatedAt() { return createdAt; }
}
