package com.krikbuzz.match;

import com.krikbuzz.scoring.BallRecord;
import com.krikbuzz.scoring.ExtraType;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "balls")
public class BallEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "game_no", nullable = false)
    private int gameNo;

    @Column(nullable = false)
    private long seq;

    @Column(nullable = false)
    private int innings;

    @Column(name = "over_no", nullable = false)
    private int overNo;

    @Column(name = "ball_in_over", nullable = false)
    private int ballInOver;

    @Column(nullable = false, length = 120)
    private String striker;

    @Column(name = "non_striker", nullable = false, length = 120)
    private String nonStriker;

    @Column(nullable = false, length = 120)
    private String bowler;

    @Column(name = "runs_bat", nullable = false)
    private int runsBat;

    @Column(nullable = false)
    private int extras;

    @Column(name = "extra_type", nullable = false, length = 16)
    private String extraType;

    @Column(name = "is_legal", nullable = false)
    private boolean isLegal;

    @Column(name = "wicket_type", length = 32)
    private String wicketType;

    @Column(name = "player_out", length = 120)
    private String playerOut;

    @Column(length = 120)
    private String fielder;

    @Column(name = "shot_zone", length = 32)
    private String shotZone;

    @Column(name = "is_free_hit", nullable = false)
    private boolean isFreeHit;

    @Column(columnDefinition = "TEXT")
    private String commentary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public BallEntity() {}

    public static BallEntity fromRecord(BallRecord r) {
        BallEntity e = new BallEntity();
        e.matchId = r.matchId();
        e.gameNo = r.gameNo();
        e.seq = r.seq();
        e.innings = r.innings();
        e.overNo = r.overNo();
        e.ballInOver = r.ballInOver();
        e.striker = r.striker();
        e.nonStriker = r.nonStriker();
        e.bowler = r.bowler();
        e.runsBat = r.runsBat();
        e.extras = r.extras();
        e.extraType = r.extraType().wire();
        e.isLegal = r.isLegal();
        e.wicketType = r.wicketType();
        e.playerOut = r.playerOut();
        e.fielder = r.fielder();
        e.shotZone = r.shotZone();
        e.isFreeHit = r.isFreeHit();
        e.commentary = r.commentary();
        e.createdAt = r.createdAt() != null ? r.createdAt() : Instant.now();
        return e;
    }

    public BallRecord toRecord() {
        return new BallRecord(
                matchId,
                gameNo,
                seq,
                innings,
                overNo,
                ballInOver,
                striker,
                nonStriker,
                bowler,
                runsBat,
                extras,
                ExtraType.fromWire(extraType),
                isLegal,
                wicketType,
                playerOut,
                fielder,
                shotZone,
                isFreeHit,
                commentary,
                createdAt
        );
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public int getGameNo() { return gameNo; }
    public long getSeq() { return seq; }
    public int getInnings() { return innings; }
    public int getOverNo() { return overNo; }
    public int getBallInOver() { return ballInOver; }
    public String getStriker() { return striker; }
    public String getNonStriker() { return nonStriker; }
    public String getBowler() { return bowler; }
    public int getRunsBat() { return runsBat; }
    public int getExtras() { return extras; }
    public String getExtraType() { return extraType; }
    public boolean isLegal() { return isLegal; }
    public String getWicketType() { return wicketType; }
    public String getPlayerOut() { return playerOut; }
    public String getFielder() { return fielder; }
    public String getShotZone() { return shotZone; }
    public boolean isFreeHit() { return isFreeHit; }
    public String getCommentary() { return commentary; }
    public void setCommentary(String commentary) { this.commentary = commentary; }
    public Instant getCreatedAt() { return createdAt; }
}
