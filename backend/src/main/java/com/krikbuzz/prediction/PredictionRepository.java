package com.krikbuzz.prediction;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PredictionRepository extends JpaRepository<PredictionEntity, Long> {
    Optional<PredictionEntity> findByMatchIdAndGameNoAndUserIdAndInningsAndOverNo(
            String matchId, int gameNo, Long userId, int innings, int overNo);

    List<PredictionEntity> findByMatchIdAndGameNoAndInningsAndOverNoAndStatus(
            String matchId, int gameNo, int innings, int overNo, String status);

    List<PredictionEntity> findByMatchIdAndGameNoAndInningsAndOverNoGreaterThanAndStatus(
            String matchId, int gameNo, int innings, int overNo, String status);

    List<PredictionEntity> findTop30ByMatchIdAndUserIdOrderByCreatedAtDesc(String matchId, Long userId);

    List<PredictionEntity> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);

    List<PredictionEntity> findByUserIdAndStatusOrderByScoredAtAscIdAsc(Long userId, String status);

    @Query("""
            SELECT p.userId AS userId,
                   u.name AS userName,
                   SUM(COALESCE(p.points, 0)) AS points,
                   SUM(CASE WHEN p.points = 10 THEN 1 ELSE 0 END) AS exactHits,
                   COUNT(p.id) AS totalPredictions,
                   MAX(CASE WHEN COALESCE(p.points, 0) > 0 THEN p.scoredAt ELSE p.createdAt END) AS lastScoreAt
            FROM PredictionEntity p
            JOIN com.krikbuzz.auth.UserEntity u ON u.id = p.userId
            WHERE p.matchId = :matchId AND p.status = 'SCORED'
            GROUP BY p.userId, u.name
            ORDER BY SUM(COALESCE(p.points, 0)) DESC,
                     SUM(CASE WHEN p.points = 10 THEN 1 ELSE 0 END) DESC,
                     MAX(CASE WHEN COALESCE(p.points, 0) > 0 THEN p.scoredAt ELSE p.createdAt END) ASC
            """)
    List<LeaderboardRow> findLeaderboard(@Param("matchId") String matchId);

    interface LeaderboardRow {
        Long getUserId();
        String getUserName();
        Long getPoints();
        Long getExactHits();
        Long getTotalPredictions();
        java.time.Instant getLastScoreAt();
    }

    @Query("""
            SELECT COUNT(p.id) AS totalPredictions,
                   SUM(CASE WHEN p.status = 'SCORED' THEN 1 ELSE 0 END) AS scoredPredictions,
                   SUM(CASE WHEN p.status = 'SCORED' AND p.points = 10 THEN 1 ELSE 0 END) AS exactHits,
                   SUM(CASE WHEN p.status = 'SCORED' AND p.points = 3 THEN 1 ELSE 0 END) AS adjacentHits,
                   SUM(CASE WHEN p.status = 'SCORED' THEN COALESCE(p.points, 0) ELSE 0 END) AS totalPoints
            FROM PredictionEntity p
            WHERE p.userId = :userId
            """)
    UserPredictionStatsRow findUserPredictionStats(@Param("userId") Long userId);

    interface UserPredictionStatsRow {
        Long getTotalPredictions();
        Long getScoredPredictions();
        Long getExactHits();
        Long getAdjacentHits();
        Long getTotalPoints();
    }
}
