package com.krikbuzz.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String allowedOrigins,
        Jwt jwt,
        Admin admin,
        Simulator simulator,
        Websocket websocket,
        Ai ai
) {
    public record Jwt(String secret, long expiryMinutes) {}
    public record Admin(String email, String password, String name) {}
    public record Simulator(boolean enabled, long intervalMs, long seed, String matchId) {
        public long effectiveIntervalMs() {
            return Math.min(Math.max(intervalMs, 500L), 3000L);
        }
    }
    public record Websocket(long sendTimeLimitMs, int sendBufferSizeLimitBytes, long heartbeatIntervalMs) {}
    public record Ai(
            boolean enabled,
            String apiKey,
            String fastModel,
            String smartModel,
            int requestsPerMinute,
            int requestsPerDay,
            long moderationTimeoutMs,
            int commentaryBatchSize,
            long requestTimeoutMs
    ) {
        public boolean hasApiKey() {
            return enabled && apiKey != null && !apiKey.isBlank();
        }
    }

    public List<String> allowedOriginList() {
        if (allowedOrigins == null || allowedOrigins.isBlank()) {
            return List.of();
        }
        return List.of(allowedOrigins.split(",")).stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
