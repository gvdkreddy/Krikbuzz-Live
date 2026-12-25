package com.krikbuzz.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessageEntity, Long> {
    List<ChatMessageEntity> findTop50ByMatchIdAndDeletedFalseOrderByCreatedAtDescIdDesc(String matchId);
    long countByUserIdAndDeletedFalse(Long userId);
}
