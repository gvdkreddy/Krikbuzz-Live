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
}
