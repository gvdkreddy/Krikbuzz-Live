package com.krikbuzz.match;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MatchRepository extends JpaRepository<MatchEntity, String> {
    @Modifying
    @Query("UPDATE MatchEntity m SET m.currentGameNo = :gameNo WHERE m.id = :matchId")
    void updateCurrentGameNo(@Param("matchId") String matchId, @Param("gameNo") int gameNo);
}
