package com.krikbuzz.match;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PlayerRepository extends JpaRepository<PlayerEntity, Long> {
    List<PlayerEntity> findByTeamIdOrderByBattingOrderAsc(String teamId);
}
