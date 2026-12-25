package com.krikbuzz.auth;

import com.krikbuzz.auth.ProfileDtos.ChangePasswordRequest;
import com.krikbuzz.auth.ProfileDtos.UpdateProfileRequest;
import com.krikbuzz.chat.ChatMessageRepository;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.MatchRepository;
import com.krikbuzz.prediction.PredictionEntity;
import com.krikbuzz.prediction.PredictionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProfileServiceTest {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private UserEntity makeUser(Long id, String email, String name, String rawPassword) throws Exception {
        UserEntity u = new UserEntity(email, encoder.encode(rawPassword), name, Role.FAN);
        Field f = UserEntity.class.getDeclaredField("id");
        f.setAccessible(true);
        f.set(u, id);
        return u;
    }

    private PredictionEntity scoredPrediction(int points) {
        PredictionEntity p = new PredictionEntity("demo", 1, 7L, 1, 1, "6-10");
        p.setPoints(points);
        p.setStatus("SCORED");
        return p;
    }

    private PredictionRepository.UserPredictionStatsRow statsRow(long total, long scored, long exact, long adj, long pts) {
        return new PredictionRepository.UserPredictionStatsRow() {
            @Override public Long getTotalPredictions() { return total; }
            @Override public Long getScoredPredictions() { return scored; }
            @Override public Long getExactHits() { return exact; }
            @Override public Long getAdjacentHits() { return adj; }
            @Override public Long getTotalPoints() { return pts; }
        };
    }

    @Test
    void returnsRealPredictionAndChatStatsAndStreaksAndAchievements() throws Exception {
        UserRepository users = mock(UserRepository.class);
        PredictionRepository preds = mock(PredictionRepository.class);
        ChatMessageRepository chats = mock(ChatMessageRepository.class);
        FollowedMatchRepository follows = mock(FollowedMatchRepository.class);
        MatchRepository matches = mock(MatchRepository.class);
        UserEntity u = makeUser(7L, "rohan@krikbuzz.local", "Rohan", "Password123!");
        u.setFavouriteTeam("India");

        when(users.findById(7L)).thenReturn(Optional.of(u));
        when(preds.findUserPredictionStats(7L)).thenReturn(statsRow(10, 8, 5, 2, 56));
        when(chats.countByUserIdAndDeletedFalse(7L)).thenReturn(15L);
        when(follows.countByUserId(7L)).thenReturn(3L);
        when(preds.findByUserIdAndStatusOrderByScoredAtAscIdAsc(7L, "SCORED")).thenReturn(List.of(
                scoredPrediction(10), scoredPrediction(10), scoredPrediction(10),
                scoredPrediction(3), scoredPrediction(10), scoredPrediction(10)
        ));
        when(preds.findLeaderboard("demo")).thenReturn(List.of(
                new PredictionRepository.LeaderboardRow() {
                    @Override public Long getUserId() { return 99L; }
                    @Override public String getUserName() { return "Other"; }
                    @Override public Long getPoints() { return 60L; }
                    @Override public Long getExactHits() { return 6L; }
                    @Override public Long getTotalPredictions() { return 8L; }
                    @Override public Instant getLastScoreAt() { return Instant.now(); }
                },
                new PredictionRepository.LeaderboardRow() {
                    @Override public Long getUserId() { return 7L; }
                    @Override public String getUserName() { return "Rohan"; }
                    @Override public Long getPoints() { return 56L; }
                    @Override public Long getExactHits() { return 5L; }
                    @Override public Long getTotalPredictions() { return 8L; }
                    @Override public Instant getLastScoreAt() { return Instant.now(); }
                }
        ));

        ProfileService svc = new ProfileService(users, preds, chats, follows, matches, encoder);
        var profile = svc.getMyProfile(new UserPrincipal(7L, "rohan@krikbuzz.local", "Rohan", Role.FAN));

        assertEquals(10L, profile.stats().totalPredictions());
        assertEquals(5L, profile.stats().exactHits());
        assertEquals(2L, profile.stats().adjacentHits());
        assertEquals(56L, profile.stats().totalPoints());
        assertEquals(62.5, profile.stats().accuracyPercent());
        assertEquals(15L, profile.stats().chatMessagesSent());
        assertEquals(3L, profile.stats().matchesFollowed());
        assertEquals(2, profile.stats().currentStreak());
        assertEquals(3, profile.stats().bestStreak());
        assertEquals(2, profile.stats().leaderboardRank());
        assertTrue(profile.stats().achievements().stream().anyMatch(a -> a.id().equals("hot_streak_3") && a.unlocked()));
        assertTrue(profile.stats().achievements().stream().anyMatch(a -> a.id().equals("sharpshooter_5") && a.unlocked()));
        assertTrue(profile.stats().achievements().stream().anyMatch(a -> a.id().equals("century_club") && !a.unlocked()));
        assertTrue(profile.stats().achievements().stream().anyMatch(a -> a.id().equals("team_supporter") && a.unlocked()));
    }

    @Test
    void updatesAllowedFieldsAndRejectsDuplicateUsernameOrInvalidPreset() throws Exception {
        UserRepository users = mock(UserRepository.class);
        PredictionRepository preds = mock(PredictionRepository.class);
        ChatMessageRepository chats = mock(ChatMessageRepository.class);
        FollowedMatchRepository follows = mock(FollowedMatchRepository.class);
        MatchRepository matches = mock(MatchRepository.class);
        UserEntity u = makeUser(5L, "fan@krikbuzz.local", "Fan", "Password123!");

        when(users.findById(5L)).thenReturn(Optional.of(u));
        when(users.existsByUsernameIgnoreCaseAndIdNot("taken_name", 5L)).thenReturn(true);
        when(users.existsByUsernameIgnoreCaseAndIdNot("virat_fan", 5L)).thenReturn(false);
        when(users.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(preds.findUserPredictionStats(5L)).thenReturn(statsRow(0, 0, 0, 0, 0));

        ProfileService svc = new ProfileService(users, preds, chats, follows, matches, encoder);
        UserPrincipal p = new UserPrincipal(5L, "fan@krikbuzz.local", "Fan", Role.FAN);

        ApiException dup = assertThrows(ApiException.class, () -> svc.updateMyProfile(p,
                new UpdateProfileRequest("Fan", "taken_name", "bio", "pitch", "India", "India", "T20", true)));
        assertEquals(409, dup.getStatus().value());

        ApiException badAvatar = assertThrows(ApiException.class, () -> svc.updateMyProfile(p,
                new UpdateProfileRequest("Fan", "virat_fan", "bio", "http://evil.png", "India", "India", "T20", true)));
        assertEquals(400, badAvatar.getStatus().value());

        var updated = svc.updateMyProfile(p,
                new UpdateProfileRequest("Rohan K", "Virat_Fan", "Test cricket lover", "floodlight", "India", "India", "t20", false));
        assertEquals("Rohan K", updated.name());
        assertEquals("virat_fan", updated.username());
        assertEquals("floodlight", updated.avatarPreset());
        assertEquals("T20", updated.favouriteFormat());
        assertFalse(updated.notificationsEnabled());
        assertEquals("fan@krikbuzz.local", updated.email());
        assertEquals("FAN", updated.role());
        assertNull(updated.stats().accuracyPercent());
    }

    @Test
    void changePasswordVerifiesCurrentPassword() throws Exception {
        UserRepository users = mock(UserRepository.class);
        UserEntity u = makeUser(3L, "a@b.com", "A", "OldPass123!");
        when(users.findById(3L)).thenReturn(Optional.of(u));
        ProfileService svc = new ProfileService(users, mock(PredictionRepository.class), mock(ChatMessageRepository.class),
                mock(FollowedMatchRepository.class), mock(MatchRepository.class), encoder);
        UserPrincipal p = new UserPrincipal(3L, "a@b.com", "A", Role.FAN);

        ApiException bad = assertThrows(ApiException.class,
                () -> svc.changePassword(p, new ChangePasswordRequest("WrongPass!", "NewPass123!")));
        assertEquals(401, bad.getStatus().value());

        svc.changePassword(p, new ChangePasswordRequest("OldPass123!", "NewPass123!"));
        assertTrue(encoder.matches("NewPass123!", u.getPasswordHash()));
    }

    @Test
    void publicProfileReturnsOnlyNonSensitiveFields() throws Exception {
        UserRepository users = mock(UserRepository.class);
        PredictionRepository preds = mock(PredictionRepository.class);
        ChatMessageRepository chats = mock(ChatMessageRepository.class);
        UserEntity u = makeUser(8L, "secret@private.com", "Priya", "Password123!");
        u.setUsername("priya_cric");
        u.setBio("All-rounder fan");
        u.setFavouriteTeam("India Women");
        when(users.findByUsernameIgnoreCase("priya_cric")).thenReturn(Optional.of(u));
        when(preds.findUserPredictionStats(8L)).thenReturn(statsRow(2, 2, 1, 1, 13));

        ProfileService svc = new ProfileService(users, preds, chats,
                mock(FollowedMatchRepository.class), mock(MatchRepository.class), encoder);
        var pub = svc.getPublicProfile("priya_cric");
        assertEquals("priya_cric", pub.username());
        assertEquals("Priya", pub.name());
        assertEquals("All-rounder fan", pub.bio());
        assertEquals(13L, pub.stats().totalPoints());
        assertEquals(50.0, pub.stats().accuracyPercent());
        assertFalse(pub.toString().contains("secret@private.com"));
    }
}
