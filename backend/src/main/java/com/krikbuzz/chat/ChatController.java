package com.krikbuzz.chat;

import com.krikbuzz.auth.UserPrincipal;
import com.krikbuzz.chat.ChatDtos.*;
import com.krikbuzz.common.ErrorResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/matches/{id}")
public class ChatController {
    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/chat")
    public ResponseEntity<ChatListResponse> getChat(@PathVariable String id) {
        return ResponseEntity.ok(new ChatListResponse(chatService.getRecentMessages(id)));
    }

    @PostMapping("/chat")
    public ResponseEntity<?> postChat(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody PostChatRequest request
    ) {
        var limit = chatService.checkRateLimit(id, user.id());
        if (!limit.allowed()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(limit.retryAfterSeconds()))
                    .body(ErrorResponse.of(
                            "RATE_LIMITED",
                            "Slow down — maximum 5 messages every 10 seconds. Retry in " + limit.retryAfterSeconds() + "s."
                    ));
        }
        ChatMessageView created = chatService.postMessage(id, user, request.text());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/chat/{messageId}")
    public ResponseEntity<Map<String, Object>> deleteChat(
            @PathVariable String id,
            @PathVariable Long messageId,
            @AuthenticationPrincipal UserPrincipal admin
    ) {
        chatService.deleteMessage(id, messageId, admin);
        return ResponseEntity.ok(Map.of("deleted", true, "messageId", messageId));
    }

    @PostMapping("/reactions")
    public ResponseEntity<Map<String, Object>> react(
            @PathVariable String id,
            @Valid @RequestBody ReactionRequest request
    ) {
        chatService.sendReaction(id, request.emoji());
        return ResponseEntity.ok(Map.of("ok", true));
    }
}
