package com.krikbuzz.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface InningsSummaryRepository extends JpaRepository<InningsSummaryEntity, Long> {
    Optional<InningsSummaryEntity> findByMatchIdAndGameNoAndInnings(String matchId, int gameNo, int innings);
    List<InningsSummaryEntity> findByMatchIdAndGameNoOrderByInningsAsc(String matchId, int gameNo);
}
