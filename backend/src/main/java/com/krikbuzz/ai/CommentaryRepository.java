package com.krikbuzz.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CommentaryRepository extends JpaRepository<CommentaryEntity, Long> {
    Optional<CommentaryEntity> findFirstByBallHashAndLangAndSource(String ballHash, String lang, String source);
    Optional<CommentaryEntity> findByMatchIdAndSeqAndLang(String matchId, long seq, String lang);
    List<CommentaryEntity> findByMatchIdAndSeq(String matchId, long seq);
}
