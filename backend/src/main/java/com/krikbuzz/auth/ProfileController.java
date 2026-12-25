package com.krikbuzz.auth;

import com.krikbuzz.auth.ProfileDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class ProfileController {
    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/me")
    public ResponseEntity<PrivateProfileView> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(profileService.getMyProfile(principal));
    }

    @PutMapping("/me")
    public ResponseEntity<PrivateProfileView> updateMe(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity.ok(profileService.updateMyProfile(principal, request));
    }

    @GetMapping("/me/stats")
    public ResponseEntity<ProfileStatsView> myStats(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(profileService.getMyStats(principal));
    }

    @GetMapping("/me/predictions")
    public ResponseEntity<java.util.List<com.krikbuzz.prediction.PredictionDtos.PredictionView>> myPredictionHistory(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(profileService.getMyPredictionHistory(principal));
    }

    @GetMapping("/me/follows")
    public ResponseEntity<java.util.List<FollowedMatchView>> myFollows(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(profileService.getMyFollowedMatches(principal));
    }

    @PostMapping("/me/password")
    public ResponseEntity<Map<String, Object>> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        profileService.changePassword(principal, request);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping("/{username}/profile")
    public ResponseEntity<PublicProfileView> publicProfile(@PathVariable String username) {
        return ResponseEntity.ok(profileService.getPublicProfile(username));
    }
}
