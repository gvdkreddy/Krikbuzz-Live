package com.krikbuzz.auth;

import com.krikbuzz.auth.ProfileDtos.*;
import com.krikbuzz.chat.ChatMessageRepository;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.MatchEntity;
import com.krikbuzz.match.MatchRepository;
import com.krikbuzz.prediction.PredictionDtos.PredictionView;
import com.krikbuzz.prediction.PredictionEntity;
import com.krikbuzz.prediction.PredictionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manages authenticated user profiles, safe public profiles, real prediction/chat stats,
 * deterministic achievements & streaks, match following, and password changes
 * without ever exposing sensitive fields or allowing role escalation.
 */
@Service
public class ProfileService {
    private final UserRepository userRepository;
    private final PredictionRepository predictionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final FollowedMatchRepository followedMatchRepository;
    private final MatchRepository matchRepository;
    private final PasswordEncoder passwordEncoder;

    public ProfileService(
            UserRepository userRepository,
            PredictionRepository predictionRepository,
            ChatMessageRepository chatMessageRepository,
            FollowedMatchRepository followedMatchRepository,
            MatchRepository matchRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.predictionRepository = predictionRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.followedMatchRepository = followedMatchRepository;
        this.matchRepository = matchRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public PrivateProfileView getMyProfile(UserPrincipal principal) {
        UserEntity user = requireUser(principal.id());
        return toPrivateView(user, computeStats(user));
    }

    @Transactional(readOnly = true)
    public ProfileStatsView getMyStats(UserPrincipal principal) {
        UserEntity user = requireUser(principal.id());
        return computeStats(user);
    }

    @Transactional(readOnly = true)
    public List<PredictionView> getMyPredictionHistory(UserPrincipal principal) {
        requireUser(principal.id());
        return predictionRepository.findTop50ByUserIdOrderByCreatedAtDesc(principal.id())
                .stream()
                .map(PredictionView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FollowedMatchView> getMyFollowedMatches(UserPrincipal principal) {
        requireUser(principal.id());
        List<FollowedMatchEntity> follows = followedMatchRepository.findByUserIdOrderByCreatedAtDesc(principal.id());
        List<FollowedMatchView> out = new ArrayList<>(follows.size());
        for (FollowedMatchEntity f : follows) {
            MatchEntity m = matchRepository.findById(f.getMatchId()).orElse(null);
            if (m != null) {
                out.add(new FollowedMatchView(m.getId(), m.getTitle(), m.getSource(), m.getStatus(), f.getCreatedAt()));
            }
        }
        return out;
    }

    @Transactional
    public void followMatch(UserPrincipal principal, String matchId) {
        requireUser(principal.id());
        matchRepository.findById(matchId)
                .orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "Unknown match: " + matchId));
        if (followedMatchRepository.existsByUserIdAndMatchId(principal.id(), matchId)) {
            return; // idempotent
        }
        try {
            followedMatchRepository.saveAndFlush(new FollowedMatchEntity(principal.id(), matchId));
        } catch (DataIntegrityViolationException ignored) {
            // concurrent follow — safe idempotent success
        }
    }

    @Transactional
    public void unfollowMatch(UserPrincipal principal, String matchId) {
        requireUser(principal.id());
        followedMatchRepository.findByUserIdAndMatchId(principal.id(), matchId)
                .ifPresent(followedMatchRepository::delete);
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
        return toPrivateView(user, computeStats(user));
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
        ProfileStatsView stats = computeStats(user);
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

    private ProfileStatsView computeStats(UserEntity user) {
        Long userId = user.getId();
        var row = predictionRepository.findUserPredictionStats(userId);
        long total = row != null && row.getTotalPredictions() != null ? row.getTotalPredictions() : 0L;
        long scored = row != null && row.getScoredPredictions() != null ? row.getScoredPredictions() : 0L;
        long exact = row != null && row.getExactHits() != null ? row.getExactHits() : 0L;
        long adjacent = row != null && row.getAdjacentHits() != null ? row.getAdjacentHits() : 0L;
        long points = row != null && row.getTotalPoints() != null ? row.getTotalPoints() : 0L;
        Double accuracy = scored > 0 ? Math.round((exact * 1000.0) / scored) / 10.0 : null;
        long chatSent = chatMessageRepository.countByUserIdAndDeletedFalse(userId);
        long followed = followedMatchRepository.countByUserId(userId);

        // Compute deterministic consecutive exact-hit streaks strictly from scored DB records
        int currentStreak = 0;
        int bestStreak = 0;
        List<PredictionEntity> scoredChrono = predictionRepository.findByUserIdAndStatusOrderByScoredAtAscIdAsc(userId, "SCORED");
        if (scoredChrono != null) {
            for (PredictionEntity p : scoredChrono) {
                if (Integer.valueOf(10).equals(p.getPoints())) {
                    currentStreak++;
                    if (currentStreak > bestStreak) {
                        bestStreak = currentStreak;
                    }
                } else {
                    currentStreak = 0;
                }
            }
        }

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

        // Evidence-backed achievements — evaluated dynamically from real DB records (no duplicate awards)
        List<AchievementView> achievements = List.of(
                new AchievementView("first_prediction", "First Call", "Submit your first over prediction", total >= 1),
                new AchievementView("first_exact", "Bullseye", "Nail an exact 10-point prediction", exact >= 1),
                new AchievementView("hot_streak_3", "Hat-Trick", "Hit 3 exact predictions in a row", bestStreak >= 3),
                new AchievementView("sharpshooter_5", "Sharpshooter", "Achieve 5+ exact predictions", exact >= 5),
                new AchievementView("century_club", "Century Club", "Earn 100+ total prediction points", points >= 100),
                new AchievementView("chat_voice", "Crowd Voice", "Send 5+ messages in fan chat", chatSent >= 5),
                new AchievementView("team_supporter", "True Supporter", "Set a favourite team on your profile",
                        user.getFavouriteTeam() != null && !user.getFavouriteTeam().isBlank())
        );

        return new ProfileStatsView(total, scored, exact, adjacent, points, accuracy, chatSent, followed,
                currentStreak, bestStreak, rank, achievements);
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
