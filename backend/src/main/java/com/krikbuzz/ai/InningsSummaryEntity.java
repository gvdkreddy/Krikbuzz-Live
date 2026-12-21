package com.krikbuzz.ai;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "innings_summaries")
public class InningsSummaryEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "game_no", nullable = false)
    private int gameNo;

    @Column(nullable = false)
    private int innings;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "highlights_json", nullable = false, columnDefinition = "TEXT")
    private String highlightsJson;

    @Column(nullable = false, length = 16)
    private String source;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public InningsSummaryEntity() {}

    public InningsSummaryEntity(String matchId, int gameNo, int innings, String summary, String highlightsJson, String source) {
        this.matchId = matchId;
        this.gameNo = gameNo;
        this.innings = innings;
        this.summary = summary;
        this.highlightsJson = highlightsJson;
        this.source = source;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public int getGameNo() { return gameNo; }
    public int getInnings() { return innings; }
    public String getSummary() { return summary; }
    public String getHighlightsJson() { return highlightsJson; }
    public String getSource() { return source; }
    public Instant getCreatedAt() { return createdAt; }
}
