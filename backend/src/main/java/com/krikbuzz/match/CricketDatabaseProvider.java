package com.krikbuzz.match;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cricket Database API (cricketdatabase.com) FREE-tier historical/reference adapter.
 * Verified free allowance: 50 calls/day, no credit card, current season / last 30 days scope.
 * IMPORTANT: Free plan EXCLUDES live endpoints — this adapter deliberately does NOT declare
 * LIVE_SCORE or LIVE_MATCH_LIST and NEVER calls any paid live route.
 * Free endpoints used:
 *   - GET /v1/results/yesterday
 *   - GET /v1/matches/{id}/scorecard
 *   - GET /v1/players/{slug}/stats
 */
@Service
public class CricketDatabaseProvider implements CricketDataProvider {
    private static final Logger log = LoggerFactory.getLogger(CricketDatabaseProvider.class);
    private static final String BASE_URL = "https://api.cricketdatabase.com/v1";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static final Set<ProviderCapability> FREE_CAPABILITIES = EnumSet.of(
            ProviderCapability.HISTORICAL_RESULTS,
            ProviderCapability.SCORECARD,
            ProviderCapability.PLAYER_STATISTICS,
            ProviderCapability.SERIES_INFORMATION
    );

    private static final List<String> PAID_EXCLUDED = List.of(
            "Live match endpoints (excluded on Free plan)",
            "Archive depth older than 30 days / current season (paid archive tiers)"
    );

    private final JsonMapper jsonMapper;
    private final ProviderQuotaManager quotaManager;
    private final String apiKey;
    private final int dailyLimit;
    private final HttpClient httpClient;
    private final ConcurrentHashMap<String, CachedJson> playerStatsCache = new ConcurrentHashMap<>();

    private record CachedJson(Instant cachedAt, Map<String, Object> payload) {}

    public CricketDatabaseProvider(
            JsonMapper jsonMapper,
            ProviderQuotaManager quotaManager,
            @Value("${app.cricketdatabase.api-key:}") String apiKey,
            @Value("${app.cricketdatabase.max-hits-per-day:45}") int dailyLimit
    ) {
        this.jsonMapper = jsonMapper;
        this.quotaManager = quotaManager;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.dailyLimit = Math.max(1, Math.min(dailyLimit, 50));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(6))
                .build();
    }

    @Override
    public String providerName() {
        return "cricketdatabase.com";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    @Override
    public Set<ProviderCapability> capabilities() {
        return FREE_CAPABILITIES;
    }

    @Override
    public int priority() {
        return 50; // Historical/player stats reference provider
    }

    @Override
    public int dailyLimit() {
        return dailyLimit;
    }

    @Override
    public int minuteLimit() {
        return 20;
    }

    @Override
    public ProviderHealthSnapshot healthSnapshot() {
        return quotaManager.buildSnapshot(
                providerName(), isConfigured(), false,
                dailyLimit, 20, FREE_CAPABILITIES, PAID_EXCLUDED,
                "Daily reset (50 calls/day free, no credit card)",
                "https://cricketdatabase.com/documentation",
                "Historical results & player stats only on free tier; live endpoints are NOT included."
        );
    }

    @Override
    public LiveCricketResponse fetchCurrentMatches(boolean forceRefresh) {
        // Deliberately refuses to serve live matches — free tier excludes live endpoints.
        return new LiveCricketResponse(
                isConfigured(), providerName(), LocalDate.now(IST).toString(), null,
                false, false, healthSnapshot().dailyUsed(), dailyLimit,
                0, 0, 0, false,
                "Cricket Database API free plan does not include live endpoints; use it for historical results and player stats only.",
                List.of()
        );
    }

    @Override
    public RealMatchDetail fetchMatchDetail(String matchId) {
        String safeId = matchId == null ? "" : matchId.replaceAll("[^a-zA-Z0-9-]", "");
        return new RealMatchDetail(
                safeId, RealMatchPersistenceService.internalMatchId(safeId),
                "Historical Scorecard", "", "", "RESULT", "COMPLETED", "", null, "", "",
                null, null, null, null, true, true, false,
                List.of(), List.of(), null, null, null, List.of(),
                isConfigured()
                        ? "Use historical scorecard endpoint /v1/matches/{id}/scorecard with Cricket Database slug IDs."
                        : "Set CRICKET_DATABASE_API_KEY (free, 50 calls/day) to enable historical scorecards.",
                null, true, healthSnapshot().dailyUsed(), dailyLimit
        );
    }

    public Optional<Map<String, Object>> fetchPlayerStats(String playerSlug) {
        if (!isConfigured() || playerSlug == null || playerSlug.isBlank()) {
            return Optional.empty();
        }
        String key = playerSlug.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "-");
        CachedJson cached = playerStatsCache.get(key);
        if (cached != null && Duration.between(cached.cachedAt(), Instant.now()).getSeconds() < 86_400L) {
            return Optional.of(cached.payload());
        }
        if (!quotaManager.tryReserve(providerName(), dailyLimit, 20)) {
            return Optional.ofNullable(cached).map(CachedJson::payload);
        }
        long t0 = System.currentTimeMillis();
        try {
            String url = BASE_URL + "/players/" + URLEncoder.encode(key, StandardCharsets.UTF_8) + "/stats";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            long latency = System.currentTimeMillis() - t0;

            if (res.statusCode() == 429) {
                long retryAfter = ProviderQuotaManager.parseRetryAfterSeconds(res.headers().firstValue("Retry-After").orElse(""));
                quotaManager.recordFailure(providerName(), 429, "HTTP 429 rate limited", retryAfter);
                return Optional.ofNullable(cached).map(CachedJson::payload);
            }
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                quotaManager.recordFailure(providerName(), res.statusCode(), "HTTP " + res.statusCode(), 0L);
                return Optional.empty();
            }
            quotaManager.recordSuccess(providerName(), latency, null, dailyLimit);
            JsonNode node = jsonMapper.readTree(res.body());
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = jsonMapper.convertValue(node, Map.class);
            Map<String, Object> wrapped = new LinkedHashMap<>();
            wrapped.put("provider", providerName());
            wrapped.put("playerSlug", key);
            wrapped.put("fetchedAt", Instant.now().toString());
            wrapped.put("stats", parsed);
            playerStatsCache.put(key, new CachedJson(Instant.now(), wrapped));
            return Optional.of(wrapped);
        } catch (Exception ex) {
            quotaManager.recordFailure(providerName(), 0, ex.getMessage(), 0L);
            log.debug("Failed fetching player stats for {}: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    public List<Map<String, Object>> fetchYesterdayResults() {
        if (!isConfigured() || !quotaManager.tryReserve(providerName(), dailyLimit, 20)) {
            return List.of();
        }
        long t0 = System.currentTimeMillis();
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + "/results/yesterday"))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            long latency = System.currentTimeMillis() - t0;
            if (res.statusCode() == 429) {
                quotaManager.recordFailure(providerName(), 429, "HTTP 429",
                        ProviderQuotaManager.parseRetryAfterSeconds(res.headers().firstValue("Retry-After").orElse("")));
                return List.of();
            }
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                quotaManager.recordFailure(providerName(), res.statusCode(), "HTTP " + res.statusCode(), 0L);
                return List.of();
            }
            quotaManager.recordSuccess(providerName(), latency, null, dailyLimit);
            JsonNode root = jsonMapper.readTree(res.body());
            return parseYesterdayResults(root);
        } catch (Exception ex) {
            quotaManager.recordFailure(providerName(), 0, ex.getMessage(), 0L);
            return List.of();
        }
    }

    // Package-private for deterministic unit tests
    static List<Map<String, Object>> parseYesterdayResults(JsonNode root) {
        JsonNode arr = root.isArray() ? root : (root.path("results").isArray() ? root.path("results") : root.path("data"));
        if (arr == null || !arr.isArray()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode n : arr) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", n.path("id").asText(""));
            m.put("title", n.path("title").asText(n.path("name").asText("")));
            m.put("result", n.path("result").asText(n.path("status").asText("")));
            m.put("date", n.path("date").asText(""));
            m.put("source", "cricketdatabase.com");
            m.put("historical", true);
            out.add(m);
        }
        return out;
    }
}
