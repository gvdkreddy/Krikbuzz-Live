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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fetches real live & recent cricket matches from CricketData.org (CricAPI free tier,
 * no credit card required, 100 hits/day). Strictly caches and enforces a daily cap so
 * the free quota is never exhausted. Returns zero mock data when unconfigured.
 */
@Service
public class LiveCricketService {
    private static final Logger log = LoggerFactory.getLogger(LiveCricketService.class);
    private static final String API_URL = "https://api.cricapi.com/v1/currentMatches";

    private final JsonMapper jsonMapper;
    private final String apiKey;
    private final long cacheTtlSeconds;
    private final int maxHitsPerDay;
    private final HttpClient httpClient;

    private volatile Instant cachedAt = Instant.EPOCH;
    private volatile LiveCricketResponse cachedResponse;
    private LocalDate quotaDate = LocalDate.now();
    private final AtomicInteger hitsToday = new AtomicInteger(0);

    public LiveCricketService(
            JsonMapper jsonMapper,
            @Value("${app.cricketdata.api-key:}") String apiKey,
            @Value("${app.cricketdata.cache-seconds:180}") long cacheTtlSeconds,
            @Value("${app.cricketdata.max-hits-per-day:90}") int maxHitsPerDay
    ) {
        this.jsonMapper = jsonMapper;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.cacheTtlSeconds = Math.max(60L, cacheTtlSeconds);
        this.maxHitsPerDay = Math.max(1, Math.min(maxHitsPerDay, 100));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public record RealTeamInfo(String name, String shortName, String img) {}
    public record RealScore(int runs, int wickets, double overs, String inning) {}
    public record RealMatch(
            String id,
            String name,
            String matchType,
            String status,
            String venue,
            String date,
            boolean matchStarted,
            boolean matchEnded,
            List<RealTeamInfo> teams,
            List<RealScore> scores
    ) {}
    public record LiveCricketResponse(
            boolean configured,
            String provider,
            String fetchedAt,
            boolean fromCache,
            int hitsUsedToday,
            int hitsLimit,
            String error,
            List<RealMatch> matches
    ) {}

    public LiveCricketResponse getCurrentMatches() {
        if (apiKey.isEmpty()) {
            return new LiveCricketResponse(
                    false,
                    "cricketdata.org",
                    null,
                    false,
                    0,
                    maxHitsPerDay,
                    "Set CRICKETDATA_API_KEY (free key, no card required) to stream real live match scores.",
                    List.of()
            );
        }

        Instant now = Instant.now();
        LiveCricketResponse current = cachedResponse;
        if (current != null && Duration.between(cachedAt, now).getSeconds() < cacheTtlSeconds) {
            return new LiveCricketResponse(
                    true, current.provider(), current.fetchedAt(), true,
                    current.hitsUsedToday(), current.hitsLimit(), null, current.matches()
            );
        }

        synchronized (this) {
            now = Instant.now();
            if (cachedResponse != null && Duration.between(cachedAt, now).getSeconds() < cacheTtlSeconds) {
                LiveCricketResponse c = cachedResponse;
                return new LiveCricketResponse(
                        true, c.provider(), c.fetchedAt(), true,
                        c.hitsUsedToday(), c.hitsLimit(), null, c.matches()
                );
            }
            rollDateIfNeeded();
            if (hitsToday.get() >= maxHitsPerDay) {
                if (cachedResponse != null) {
                    LiveCricketResponse c = cachedResponse;
                    return new LiveCricketResponse(
                            true, c.provider(), c.fetchedAt(), true,
                            hitsToday.get(), maxHitsPerDay, "Daily free quota reached; showing last cached scores.", c.matches()
                    );
                }
                return new LiveCricketResponse(
                        true, "cricketdata.org", null, false,
                        hitsToday.get(), maxHitsPerDay, "Daily free quota reached for today.", List.of()
                );
            }
            return fetchFresh(now);
        }
    }

    private LiveCricketResponse fetchFresh(Instant now) {
        try {
            String url = API_URL + "?apikey=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8) + "&offset=0";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            hitsToday.incrementAndGet();
            if (res.statusCode() != 200) {
                log.warn("CricketData.org returned HTTP {}", res.statusCode());
                return fallbackOnFailure("Upstream returned HTTP " + res.statusCode());
            }

            JsonNode root = jsonMapper.readTree(res.body());
            if (!"success".equalsIgnoreCase(root.path("status").asText())) {
                String reason = root.path("reason").asText("API returned non-success status");
                log.warn("CricketData.org error: {}", reason);
                return fallbackOnFailure(reason);
            }

            int reportedHits = root.path("info").path("hitsToday").asInt(hitsToday.get());
            int reportedLimit = root.path("info").path("hitsLimit").asInt(maxHitsPerDay);
            hitsToday.set(Math.max(hitsToday.get(), reportedHits));

            List<RealMatch> matches = new ArrayList<>();
            JsonNode data = root.path("data");
            if (data.isArray()) {
                for (JsonNode m : data) {
                    List<RealTeamInfo> teamInfos = new ArrayList<>();
                    JsonNode ti = m.path("teamInfo");
                    if (ti.isArray()) {
                        for (JsonNode t : ti) {
                            teamInfos.add(new RealTeamInfo(
                                    t.path("name").asText(""),
                                    t.path("shortname").asText(""),
                                    t.path("img").asText(null)
                            ));
                        }
                    } else if (m.path("teams").isArray()) {
                        for (JsonNode t : m.path("teams")) {
                            teamInfos.add(new RealTeamInfo(t.asText(""), "", null));
                        }
                    }

                    List<RealScore> scores = new ArrayList<>();
                    JsonNode sc = m.path("score");
                    if (sc.isArray()) {
                        for (JsonNode s : sc) {
                            scores.add(new RealScore(
                                    s.path("r").asInt(0),
                                    s.path("w").asInt(0),
                                    s.path("o").asDouble(0.0),
                                    s.path("inning").asText("")
                            ));
                        }
                    }

                    matches.add(new RealMatch(
                            m.path("id").asText(""),
                            m.path("name").asText(""),
                            m.path("matchType").asText(""),
                            m.path("status").asText(""),
                            m.path("venue").asText(""),
                            m.path("date").asText(""),
                            m.path("matchStarted").asBoolean(false),
                            m.path("matchEnded").asBoolean(false),
                            teamInfos,
                            scores
                    ));
                }
            }

            // Show live/in-progress matches first, then upcoming/recent (cap at 12 for crisp UI)
            matches.sort((a, b) -> {
                int rankA = (a.matchStarted() && !a.matchEnded()) ? 0 : (!a.matchStarted() ? 1 : 2);
                int rankB = (b.matchStarted() && !b.matchEnded()) ? 0 : (!b.matchStarted() ? 1 : 2);
                return Integer.compare(rankA, rankB);
            });
            if (matches.size() > 12) {
                matches = matches.subList(0, 12);
            }

            LiveCricketResponse built = new LiveCricketResponse(
                    true, "cricketdata.org", now.toString(), false,
                    reportedHits, reportedLimit, null, matches
            );
            this.cachedAt = now;
            this.cachedResponse = built;
            return built;
        } catch (Exception ex) {
            log.warn("Failed fetching CricketData.org live matches: {}", ex.getMessage());
            return fallbackOnFailure("Could not reach CricketData.org right now.");
        }
    }

    private LiveCricketResponse fallbackOnFailure(String reason) {
        if (cachedResponse != null) {
            LiveCricketResponse c = cachedResponse;
            return new LiveCricketResponse(
                    true, c.provider(), c.fetchedAt(), true,
                    hitsToday.get(), maxHitsPerDay, reason, c.matches()
            );
        }
        return new LiveCricketResponse(
                true, "cricketdata.org", null, false,
                hitsToday.get(), maxHitsPerDay, reason, List.of()
        );
    }

    private void rollDateIfNeeded() {
        LocalDate today = LocalDate.now();
        if (!today.equals(quotaDate)) {
            quotaDate = today;
            hitsToday.set(0);
        }
    }
}
