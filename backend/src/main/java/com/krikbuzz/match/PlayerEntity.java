package com.krikbuzz.match;

import jakarta.persistence.*;

@Entity
@Table(name = "players")
public class PlayerEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "team_id", nullable = false, length = 32)
    private String teamId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 32)
    private String role;

    @Column(name = "batting_order", nullable = false)
    private int battingOrder;

    @Column(name = "bowling_style", length = 64)
    private String bowlingStyle;

    public PlayerEntity() {}

    public Long getId() { return id; }
    public String getTeamId() { return teamId; }
    public String getName() { return name; }
    public String getRole() { return role; }
    public int getBattingOrder() { return battingOrder; }
    public String getBowlingStyle() { return bowlingStyle; }
}
