package com.krikbuzz.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface FollowedMatchRepository extends JpaRepository<FollowedMatchEntity, Long> {
    List<FollowedMatchEntity> findByUserIdOrderByCreatedAtDesc(Long userId);
    Optional<FollowedMatchEntity> findByUserIdAndMatchId(Long userId, String matchId);
    boolean existsByUserIdAndMatchId(Long userId, String matchId);
    long countByUserId(Long userId);
}
