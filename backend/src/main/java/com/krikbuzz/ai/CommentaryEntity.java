package com.krikbuzz.ai;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "commentary")
public class CommentaryEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(nullable = false)
    private long seq;

    @Column(name = "ball_hash", nullable = false, length = 64)
    private String ballHash;

    @Column(nullable = false, length = 8)
    private String lang;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String line;

    @Column(nullable = false, length = 16)
    private String source;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public CommentaryEntity() {}

    public CommentaryEntity(String matchId, long seq, String ballHash, String lang, String line, String source) {
        this.matchId = matchId;
        this.seq = seq;
        this.ballHash = ballHash;
        this.lang = lang;
        this.line = line;
        this.source = source;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public long getSeq() { return seq; }
    public String getBallHash() { return ballHash; }
    public String getLang() { return lang; }
    public String getLine() { return line; }
    public void setLine(String line) { this.line = line; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Instant getCreatedAt() { return createdAt; }
}
