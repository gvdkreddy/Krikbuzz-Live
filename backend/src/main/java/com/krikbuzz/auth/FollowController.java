package com.krikbuzz.auth;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/matches/{id}/follow")
public class FollowController {
    private final ProfileService profileService;

    public FollowController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> follow(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        profileService.followMatch(principal, id);
        return ResponseEntity.ok(Map.of("matchId", id, "following", true));
    }

    @DeleteMapping
    public ResponseEntity<Map<String, Object>> unfollow(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        profileService.unfollowMatch(principal, id);
        return ResponseEntity.ok(Map.of("matchId", id, "following", false));
    }
}
