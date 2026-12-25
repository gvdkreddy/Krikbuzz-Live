package com.krikbuzz.match;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface BallRepository extends JpaRepository<BallEntity, Long> {
    List<BallEntity> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long since);

    List<BallEntity> findByMatchIdAndGameNoOrderBySeqAsc(String matchId, int gameNo);

    List<BallEntity> findByMatchIdAndGameNoAndInningsOrderBySeqAsc(String matchId, int gameNo, int innings);

    List<BallEntity> findByMatchIdAndGameNoAndInningsAndOverNoOrderBySeqAsc(
            String matchId, int gameNo, int innings, int overNo);

    Optional<BallEntity> findByMatchIdAndSeq(String matchId, long seq);

    Optional<BallEntity> findTopByMatchIdOrderBySeqDesc(String matchId);

    @Query("SELECT COALESCE(MAX(b.seq), 0) FROM BallEntity b WHERE b.matchId = :matchId")
    long findMaxSeq(@Param("matchId") String matchId);

    @Transactional
    @Modifying
    @Query("UPDATE BallEntity b SET b.commentary = :commentary WHERE b.matchId = :matchId AND b.seq = :seq")
    int updateCommentary(@Param("matchId") String matchId, @Param("seq") long seq, @Param("commentary") String commentary);

    boolean existsByMatchIdAndGameNoAndInningsAndOverNo(String matchId, int gameNo, int innings, int overNo);
}
