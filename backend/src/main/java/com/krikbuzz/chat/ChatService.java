package com.krikbuzz.chat;

import com.krikbuzz.ai.AiService;
import com.krikbuzz.auth.UserEntity;
import com.krikbuzz.auth.UserPrincipal;
import com.krikbuzz.auth.UserRepository;
import com.krikbuzz.chat.ChatDtos.ChatMessageView;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.common.SlidingWindowRateLimiter;
import com.krikbuzz.match.MatchService;
import com.krikbuzz.realtime.RealtimePublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

@Service
public class ChatService {
    public static final int MAX_MESSAGES_PER_WINDOW = 5;
    public static final long WINDOW_SECONDS = 10L;
    private static final Set<String> ALLOWED_REACTIONS = Set.of("🔥", "👏", "🏏", "😱", "💯", "🎉");

    private final ChatMessageRepository chatRepository;
    private final UserRepository userRepository;
    private final MatchService matchService;
    private final SlidingWindowRateLimiter rateLimiter;
    private final LocalModerationFilter localFilter;
    private final AiService aiService;
    private final RealtimePublisher realtimePublisher;

    public ChatService(
            ChatMessageRepository chatRepository,
            UserRepository userRepository,
            MatchService matchService,
            SlidingWindowRateLimiter rateLimiter,
            LocalModerationFilter localFilter,
            AiService aiService,
            RealtimePublisher realtimePublisher
    ) {
        this.chatRepository = chatRepository;
        this.userRepository = userRepository;
        this.matchService = matchService;
        this.rateLimiter = rateLimiter;
        this.localFilter = localFilter;
        this.aiService = aiService;
        this.realtimePublisher = realtimePublisher;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageView> getRecentMessages(String matchId) {
        matchService.requireMatch(matchId);
        List<ChatMessageEntity> desc = chatRepository.findTop50ByMatchIdAndDeletedFalseOrderByCreatedAtDescIdDesc(matchId);
        List<ChatMessageView> out = new ArrayList<>(desc.size());
        for (ChatMessageEntity e : desc) {
            out.add(ChatMessageView.from(e));
        }
        Collections.reverse(out);
        return out;
    }

    public SlidingWindowRateLimiter.RateLimitResult checkRateLimit(String matchId, Long userId) {
        return rateLimiter.tryAcquire("chat:" + matchId + ":" + userId, MAX_MESSAGES_PER_WINDOW, WINDOW_SECONDS);
    }

    @Transactional
    public ChatMessageView postMessage(String matchId, UserPrincipal principal, String rawText) {
        matchService.requireMatch(matchId);

        UserEntity user = userRepository.findById(principal.id())
                .orElseThrow(() -> ApiException.unauthorized("USER_NOT_FOUND", "Account not found"));
        if (user.isMuted()) {
            throw ApiException.forbidden("USER_MUTED", "Your account has been muted from chat by an admin");
        }

        String trimmed = rawText == null ? "" : rawText.trim();
        if (trimmed.isEmpty()) {
            throw ApiException.badRequest("EMPTY_MESSAGE", "Message cannot be empty");
        }
        if (trimmed.length() > 300) {
            throw ApiException.badRequest("MESSAGE_TOO_LONG", "Message must be 300 characters or fewer");
        }

        // Stage 1: fast local multilingual obfuscation filter
        var localResult = localFilter.check(trimmed);
        if (localResult.blocked()) {
            throw ApiException.unprocessable("MODERATION_BLOCKED", "Message blocked by moderation filter");
        }

        // Stage 2: Gemini structured moderation (1.5s timeout; falls back to local result if unavailable)
        var aiResult = aiService.moderateChatMessage(trimmed);
        if (aiResult.verdict() == AiService.ModerationVerdict.BLOCK) {
            throw ApiException.unprocessable("MODERATION_BLOCKED", "Message blocked by moderation policy");
        }

        ChatMessageEntity saved = chatRepository.saveAndFlush(
                new ChatMessageEntity(matchId, user.getId(), user.getName(), trimmed)
        );
        ChatMessageView view = ChatMessageView.from(saved);
        runAfterCommit(() -> realtimePublisher.publishChat(matchId, view));
        return view;
    }

    @Transactional
    public void deleteMessage(String matchId, Long messageId, UserPrincipal admin) {
        matchService.requireMatch(matchId);
        ChatMessageEntity msg = chatRepository.findById(messageId)
                .orElseThrow(() -> ApiException.notFound("MESSAGE_NOT_FOUND", "Chat message not found"));
        if (!msg.getMatchId().equals(matchId)) {
            throw ApiException.notFound("MESSAGE_NOT_FOUND", "Chat message not found in this match");
        }
        msg.setDeleted(true);
        msg.setDeletedBy(admin.id());
        chatRepository.saveAndFlush(msg);
        runAfterCommit(() -> realtimePublisher.publishChatDeleted(matchId, messageId));
    }

    private static void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    @Transactional
    public void setUserMuted(Long userId, boolean muted) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        user.setMuted(muted);
        userRepository.save(user);
    }

    public void sendReaction(String matchId, String emoji) {
        matchService.requireMatch(matchId);
        if (!ALLOWED_REACTIONS.contains(emoji)) {
            throw ApiException.badRequest("INVALID_REACTION", "Unsupported reaction emoji");
        }
        realtimePublisher.publishReaction(matchId, emoji);
    }
}
