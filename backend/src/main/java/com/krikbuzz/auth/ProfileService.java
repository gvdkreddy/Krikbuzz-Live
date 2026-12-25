package com.krikbuzz.auth;

import com.krikbuzz.auth.ProfileDtos.*;
import com.krikbuzz.chat.ChatMessageRepository;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.prediction.PredictionRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/**
 * Manages authenticated user profiles, safe public profiles, real prediction/chat stats,
 * and password changes without ever exposing sensitive fields or allowing role escalation.
 */
@Service
public class ProfileService {
    private final UserRepository userRepository;
    private final PredictionRepository predictionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final PasswordEncoder passwordEncoder;

    public ProfileService(
            UserRepository userRepository,
            PredictionRepository predictionRepository,
            ChatMessageRepository chatMessageRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.predictionRepository = predictionRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public PrivateProfileView getMyProfile(UserPrincipal principal) {
        UserEntity user = requireUser(principal.id());
        return toPrivateView(user, computeStats(user.getId()));
    }

    @Transactional(readOnly = true)
    public ProfileStatsView getMyStats(UserPrincipal principal) {
        UserEntity user = requireUser(principal.id());
        return computeStats(user.getId());
    }

    @Transactional
    public PrivateProfileView updateMyProfile(UserPrincipal principal, UpdateProfileRequest req) {
        UserEntity user = requireUser(principal.id());

        String name = clean(req.name());
        if (name == null || name.isBlank()) {
            throw ApiException.badRequest("INVALID_NAME", "Display name cannot be blank");
        }
        user.setName(name);

        String username = clean(req.username());
        if (username != null) {
            username = username.toLowerCase(Locale.ROOT);
            if (!username.matches("^[a-z0-9_]{3,32}$")) {
                throw ApiException.badRequest("INVALID_USERNAME",
                        "Username must be 3-32 characters using letters, numbers, or underscores");
            }
            if (userRepository.existsByUsernameIgnoreCaseAndIdNot(username, user.getId())) {
                throw ApiException.conflict("USERNAME_TAKEN", "That username is already taken");
            }
            user.setUsername(username);
        } else {
            user.setUsername(null);
        }

        user.setBio(clean(req.bio()));

        String preset = clean(req.avatarPreset());
        if (preset == null) {
            preset = "initials";
        } else {
            preset = preset.toLowerCase(Locale.ROOT);
            if (!ProfileDtos.ALLOWED_AVATAR_PRESETS.contains(preset)) {
                throw ApiException.badRequest("INVALID_AVATAR", "Unsupported avatar preset");
            }
        }
        user.setAvatarPreset(preset);

        user.setFavouriteTeam(clean(req.favouriteTeam()));
        user.setCountry(clean(req.country()));

        String format = clean(req.favouriteFormat());
        if (format != null) {
            format = format.toUpperCase(Locale.ROOT);
            if (!ProfileDtos.ALLOWED_FORMATS.contains(format)) {
                throw ApiException.badRequest("INVALID_FORMAT", "Favourite format must be TEST, ODI, or T20");
            }
        }
        user.setFavouriteFormat(format);

        if (req.notificationsEnabled() != null) {
            user.setNotificationsEnabled(req.notificationsEnabled());
        }

        userRepository.saveAndFlush(user);
        return toPrivateView(user, computeStats(user.getId()));
    }

    @Transactional
    public void changePassword(UserPrincipal principal, ChangePasswordRequest req) {
        UserEntity user = requireUser(principal.id());
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw ApiException.unauthorized("INVALID_PASSWORD", "Current password is incorrect");
        }
        if (req.newPassword().equals(req.currentPassword())) {
            throw ApiException.badRequest("PASSWORD_UNCHANGED", "New password must be different from your current password");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.saveAndFlush(user);
    }

    @Transactional(readOnly = true)
    public PublicProfileView getPublicProfile(String rawUsername) {
        String username = rawUsername == null ? "" : rawUsername.trim();
        if (username.isEmpty()) {
            throw ApiException.notFound("PROFILE_NOT_FOUND", "Profile not found");
        }
        UserEntity user = userRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> ApiException.notFound("PROFILE_NOT_FOUND", "No profile found for @" + username));
        ProfileStatsView stats = computeStats(user.getId());
        return new PublicProfileView(
                user.getName(),
                user.getUsername(),
                user.getBio(),
                user.getAvatarPreset(),
                user.getFavouriteTeam(),
                user.getCountry(),
                user.getFavouriteFormat(),
                user.getCreatedAt(),
                stats
        );
    }

    private ProfileStatsView computeStats(Long userId) {
        var row = predictionRepository.findUserPredictionStats(userId);
        long total = row != null && row.getTotalPredictions() != null ? row.getTotalPredictions() : 0L;
        long scored = row != null && row.getScoredPredictions() != null ? row.getScoredPredictions() : 0L;
        long exact = row != null && row.getExactHits() != null ? row.getExactHits() : 0L;
        long adjacent = row != null && row.getAdjacentHits() != null ? row.getAdjacentHits() : 0L;
        long points = row != null && row.getTotalPoints() != null ? row.getTotalPoints() : 0L;
        Double accuracy = scored > 0 ? Math.round((exact * 1000.0) / scored) / 10.0 : null;
        long chatSent = chatMessageRepository.countByUserIdAndDeletedFalse(userId);

        Integer rank = null;
        if (scored > 0) {
            List<PredictionRepository.LeaderboardRow> board = predictionRepository.findLeaderboard("demo");
            for (int i = 0; i < board.size(); i++) {
                if (userId.equals(board.get(i).getUserId())) {
                    rank = i + 1;
                    break;
                }
            }
        }
        return new ProfileStatsView(total, scored, exact, adjacent, points, accuracy, chatSent, rank);
    }

    private UserEntity requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("USER_NOT_FOUND", "Account not found"));
    }

    private static PrivateProfileView toPrivateView(UserEntity u, ProfileStatsView stats) {
        return new PrivateProfileView(
                u.getId(), u.getEmail(), u.getName(), u.getRole().name(),
                u.getUsername(), u.getBio(), u.getAvatarPreset(),
                u.getFavouriteTeam(), u.getCountry(), u.getFavouriteFormat(),
                u.isNotificationsEnabled(), u.isMuted(), u.getCreatedAt(), stats
        );
    }

    private static String clean(String input) {
        if (input == null) return null;
        String t = input.trim();
        return t.isEmpty() ? null : t;
    }
}
