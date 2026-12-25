package com.krikbuzz.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class ProfileDtos {
    private ProfileDtos() {}

    public static final Set<String> ALLOWED_AVATAR_PRESETS = Set.of(
            "initials", "pitch", "floodlight", "blaze", "royal", "ember", "midnight"
    );

    public static final Set<String> ALLOWED_FORMATS = Set.of("TEST", "ODI", "T20");

    public record AchievementView(
            String id,
            String title,
            String description,
            boolean unlocked
    ) {}

    public record FollowedMatchView(
            String matchId,
            String title,
            String source,
            String status,
            Instant followedAt
    ) {}

    public record ProfileStatsView(
            long totalPredictions,
            long scoredPredictions,
            long exactHits,
            long adjacentHits,
            long totalPoints,
            Double accuracyPercent,
            long chatMessagesSent,
            long matchesFollowed,
            int currentStreak,
            int bestStreak,
            Integer leaderboardRank,
            List<AchievementView> achievements
    ) {}

    /**
     * Private view returned ONLY to the authenticated owner via /api/users/me.
     * Never exposes passwordHash, JWT internals, or another user's private info.
     */
    public record PrivateProfileView(
            Long id,
            String email,
            String name,
            String role,
            String username,
            String bio,
            String avatarPreset,
            String favouriteTeam,
            String country,
            String favouriteFormat,
            boolean notificationsEnabled,
            boolean muted,
            Instant createdAt,
            ProfileStatsView stats
    ) {}

    /**
     * Public profile view returned via /api/users/{username}/profile.
     * Deliberately excludes email, id, role, muted flag, and notification settings.
     */
    public record PublicProfileView(
            String name,
            String username,
            String bio,
            String avatarPreset,
            String favouriteTeam,
            String country,
            String favouriteFormat,
            Instant createdAt,
            ProfileStatsView stats
    ) {}

    public record UpdateProfileRequest(
            @NotBlank(message = "Display name is required")
            @Size(min = 1, max = 120, message = "Display name must be between 1 and 120 characters")
            String name,

            @Pattern(regexp = "^$|^[a-zA-Z0-9_]{3,32}$",
                    message = "Username must be 3-32 characters using letters, numbers, or underscores")
            String username,

            @Size(max = 280, message = "Bio must be 280 characters or fewer")
            String bio,

            @Size(max = 32, message = "Invalid avatar selection")
            String avatarPreset,

            @Size(max = 80, message = "Favourite team name is too long")
            String favouriteTeam,

            @Size(max = 64, message = "Country name is too long")
            String country,

            @Size(max = 16, message = "Invalid format")
            String favouriteFormat,

            Boolean notificationsEnabled
    ) {}

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required")
            String currentPassword,

            @NotBlank(message = "New password is required")
            @Size(min = 8, max = 128, message = "New password must be at least 8 characters")
            String newPassword
    ) {}
}
