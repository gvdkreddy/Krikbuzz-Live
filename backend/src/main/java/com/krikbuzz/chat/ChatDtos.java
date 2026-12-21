package com.krikbuzz.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ChatDtos {
    private ChatDtos() {}

    public record PostChatRequest(
            @NotBlank(message = "Message cannot be empty")
            @Size(max = 300, message = "Message must be 300 characters or fewer")
            String text
    ) {}

    public record ChatMessageView(
            Long id,
            String matchId,
            Long userId,
            String userName,
            String text,
            Instant createdAt
    ) {
        public static ChatMessageView from(ChatMessageEntity e) {
            return new ChatMessageView(e.getId(), e.getMatchId(), e.getUserId(), e.getUserName(), e.getText(), e.getCreatedAt());
        }
    }

    public record ChatListResponse(List<ChatMessageView> messages) {}

    public record ReactionRequest(
            @NotBlank(message = "Emoji is required")
            String emoji
    ) {}
}
