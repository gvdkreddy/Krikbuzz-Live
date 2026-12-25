package com.krikbuzz.auth;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "followed_matches", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "match_id"})
})
public class FollowedMatchEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public FollowedMatchEntity() {}

    public FollowedMatchEntity(Long userId, String matchId) {
        this.userId = userId;
        this.matchId = matchId;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getMatchId() { return matchId; }
    public Instant getCreatedAt() { return createdAt; }
}
