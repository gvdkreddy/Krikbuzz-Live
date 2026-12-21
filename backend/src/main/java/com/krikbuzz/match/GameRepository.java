package com.krikbuzz.match;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface GameRepository extends JpaRepository<GameEntity, Long> {
    Optional<GameEntity> findByMatchIdAndGameNo(String matchId, int gameNo);
    Optional<GameEntity> findTopByMatchIdOrderByGameNoDesc(String matchId);
}
