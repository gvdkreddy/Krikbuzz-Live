package com.krikbuzz.auth;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;

    @Column(name = "is_muted", nullable = false)
    private boolean muted;

    @Column(length = 32)
    private String username;

    @Column(length = 280)
    private String bio;

    @Column(name = "avatar_preset", nullable = false, length = 32)
    private String avatarPreset = "initials";

    @Column(name = "favourite_team", length = 80)
    private String favouriteTeam;

    @Column(length = 64)
    private String country;

    @Column(name = "favourite_format", length = 16)
    private String favouriteFormat;

    @Column(name = "notifications_enabled", nullable = false)
    private boolean notificationsEnabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UserEntity() {}

    public UserEntity(String email, String passwordHash, String name, Role role) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.name = name;
        this.role = role;
        this.muted = false;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Role getRole() { return role; }
    public boolean isMuted() { return muted; }
    public void setMuted(boolean muted) { this.muted = muted; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public String getAvatarPreset() { return avatarPreset; }
    public void setAvatarPreset(String avatarPreset) { this.avatarPreset = avatarPreset; }
    public String getFavouriteTeam() { return favouriteTeam; }
    public void setFavouriteTeam(String favouriteTeam) { this.favouriteTeam = favouriteTeam; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getFavouriteFormat() { return favouriteFormat; }
    public void setFavouriteFormat(String favouriteFormat) { this.favouriteFormat = favouriteFormat; }
    public boolean isNotificationsEnabled() { return notificationsEnabled; }
    public void setNotificationsEnabled(boolean notificationsEnabled) { this.notificationsEnabled = notificationsEnabled; }
    public Instant getCreatedAt() { return createdAt; }
}
