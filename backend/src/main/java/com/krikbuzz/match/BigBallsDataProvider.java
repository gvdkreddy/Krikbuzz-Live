package com.krikbuzz.match;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Big Balls Sports Data (bigballsdata.com) FREE-tier cricket adapter.
 * Verified free allowance: 1,000 req/day (2,000/day with GitHub linked), 100 req/min.
 * Strictly FREE endpoints ONLY:
 *   - GET /v1/matches?sport=cricket
 *   - GET /v1/cricket/matches
 *   - GET /v1/cricket/series
 * Paid-only endpoints NEVER called by this adapter:
 *   - /v1/cricket/matches/:id/deliveries (Pro+)
 *   - wss://api.bigballsdata.com/live (Pro+)
 */
@Service
public class BigBallsDataProvider implements CricketDataProvider {
    private static final Logger log = LoggerFactory.getLogger(BigBallsDataProvider.class);
    private static final String BASE_URL = "https://api.bigballsdata.com/v1";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter IST_DISPLAY = DateTimeFormatter.ofPattern("dd MMM, h:mm a 'IST'", Locale.ENGLISH);
    private static final DateTimeFormatter IST_DISPLAY_WITH_YEAR = DateTimeFormatter.ofPattern("dd MMM yyyy, h:mm a 'IST'", Locale.ENGLISH);

    private static final Set<ProviderCapability> FREE_CAPABILITIES = EnumSet.of(
            ProviderCapability.FIXTURES,
            ProviderCapability.LIVE_MATCH_LIST,
            ProviderCapability.LIVE_SCORE,
            ProviderCapability.LIVE_MATCH_STATE,
            ProviderCapability.SERIES_INFORMATION,
            ProviderCapability.TEAM_STATISTICS,
            ProviderCapability.HISTORICAL_RESULTS
    );

    private static final List<String> PAID_EXCLUDED = List.of(
            "GET /v1/cricket/matches/:id/deliveries (Pro+ ball-by-ball)",
            "wss://api.bigballsdata.com/live (Pro+ WebSocket feed)"
    );

    private final JsonMapper jsonMapper;
    private final ProviderQuotaManager quotaManager;
    private final RealMatchPersistenceService persistence;
    private final String apiKey;
    private final int dailyLimit;
    private final int minuteLimit;
    private final long cacheSeconds;
    private final HttpClient httpClient;

    private volatile Instant cachedAt = Instant.EPOCH;
    private volatile LiveCricketResponse cachedResponse;

    public BigBallsDataProvider(
            JsonMapper jsonMapper,
            ProviderQuotaManager quotaManager,
            RealMatchPersistenceService persistence,
            @Value("${app.bigballsdata.api-key:}") String apiKey,
            @Value("${app.bigballsdata.max-hits-per-day:950}") int dailyLimit,
            @Value("${app.bigballsdata.max-hits-per-minute:60}") int minuteLimit,
            @Value("${app.bigballsdata.cache-seconds:120}") long cacheSeconds
    ) {
        this.jsonMapper = jsonMapper;
        this.quotaManager = quotaManager;
        this.persistence = persistence;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.dailyLimit = Math.max(1, Math.min(dailyLimit, 2000));
        this.minuteLimit = Math.max(1, Math.min(minuteLimit, 100));
        this.cacheSeconds = Math.max(30L, cacheSeconds);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(6))
                .build();
    }

    @Override
    public String providerName() {
        return "bigballsdata.com";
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
        return 20; // Automatic high-quota (950/day) failover; CricketData.org leads with full scorecards/wickets/overs
    }

    @Override
    public int dailyLimit() {
        return dailyLimit;
    }

    @Override
    public int minuteLimit() {
        return minuteLimit;
    }

    @Override
    public ProviderHealthSnapshot healthSnapshot() {
        return quotaManager.buildSnapshot(
                providerName(), isConfigured(), false,
                dailyLimit, minuteLimit, FREE_CAPABILITIES, PAID_EXCLUDED,
                "Daily UTC reset (1,000 req/day free; 2,000/day with GitHub linked)",
                "https://bigballsdata.com/cricket-api",
                "Free tier excludes ball-by-ball deliveries and WebSocket live stream (Pro+ only)."
        );
    }

    @Override
    public LiveCricketResponse fetchCurrentMatches(boolean forceRefresh) {
        String todayIst = LocalDate.now(IST).toString();
        if (!isConfigured()) {
            return new LiveCricketResponse(
                    false, providerName(), todayIst, null, false, false,
                    0, dailyLimit, 0, 0, 0, false,
                    "Set BIGBALLSDATA_API_KEY (free key, 1,000-2,000 req/day, no card) to enable BigBallsData.",
                    List.of()
            );
        }

        Instant now = Instant.now();
        LiveCricketResponse cur = cachedResponse;
        if (!forceRefresh && cur != null && Duration.between(cachedAt, now).getSeconds() < cacheSeconds) {
            return copyFlags(cur, true, false, null, todayIst);
        }
        if (!quotaManager.tryReserve(providerName(), dailyLimit, minuteLimit)) {
            if (cur != null) {
                return copyFlags(cur, true, true, "BigBallsData quota or cooldown active; serving cached scores.", todayIst);
            }
            return new LiveCricketResponse(
                    true, providerName(), todayIst, null, false, true,
                    healthSnapshot().dailyUsed(), dailyLimit, 0, 0, 0, false,
                    "BigBallsData quota or cooldown active.", List.of()
            );
        }

        long t0 = System.currentTimeMillis();
        try {
            LocalDate today = LocalDate.parse(todayIst);
            String queryUrl = BASE_URL + "/cricket/matches"
                    + "?date_from=" + today.minusDays(2)
                    + "&date_to=" + today.plusDays(3)
                    + "&limit=100";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(queryUrl))
                    .header("x-api-key", apiKey)
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            long latency = System.currentTimeMillis() - t0;

            if (res.statusCode() == 429) {
                long retryAfter = ProviderQuotaManager.parseRetryAfterSeconds(res.headers().firstValue("Retry-After").orElse(""));
                quotaManager.recordFailure(providerName(), 429, "HTTP 429 Too Many Requests", retryAfter);
                return fallback(cur, todayIst, "BigBallsData rate-limited (429); cooling down.");
            }
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                quotaManager.recordFailure(providerName(), res.statusCode(), "HTTP " + res.statusCode(), 0L);
                return fallback(cur, todayIst, "BigBallsData returned HTTP " + res.statusCode());
            }

            Integer reportedUsed = parseDailyUsedFromHeaders(res.headers());
            quotaManager.recordSuccess(providerName(), latency, reportedUsed, dailyLimit);

            JsonNode root = jsonMapper.readTree(res.body());
            List<RealMatch> matches = parseMatchesResponse(root, LocalDate.parse(todayIst));
            if (matches.isEmpty()) {
                JsonNode arr = root.isArray() ? root : (root.path("data").isArray() ? root.path("data") : root.path("matches"));
                if (arr != null && arr.isArray() && !arr.isEmpty()) {
                    List<String> keys = new ArrayList<>();
                    arr.get(0).propertyNames().forEach(keys::add);
                    log.warn("BigBallsData returned {} items but 0 parsed matches; sample keys={}", arr.size(), keys);
                    return fallback(cur, todayIst, "BigBallsData response schema did not match expected fields.");
                }
            }
            int liveCount = (int) matches.stream().filter(m -> "LIVE".equals(m.state())).count();
            int todayCount = (int) matches.stream().filter(RealMatch::isTodayIst).count();

            try {
                persistence.persistAndBroadcastUpdates(matches, now);
            } catch (Exception ex) {
                log.debug("DB persistence skipped for BigBallsData update: {}", ex.getMessage());
            }

            LiveCricketResponse built = new LiveCricketResponse(
                    true, providerName(), todayIst, now.toString(), false, false,
                    healthSnapshot().dailyUsed(), dailyLimit, matches.size(), liveCount, todayCount,
                    false, null, matches
            );
            this.cachedAt = now;
            this.cachedResponse = built;
            return built;
        } catch (Exception ex) {
            quotaManager.recordFailure(providerName(), 0, ex.getMessage(), 0L);
            return fallback(cur, todayIst, "Could not reach BigBallsData right now.");
        }
    }

    @Override
    public RealMatchDetail fetchMatchDetail(String matchId) {
        String extId = matchId != null && matchId.startsWith("real-") ? matchId.substring(5) : String.valueOf(matchId);
        LiveCricketResponse cur = cachedResponse;
        RealMatch ref = cur == null ? null : cur.matches().stream().filter(m -> m.id().equals(extId)).findFirst().orElse(null);
        return new RealMatchDetail(
                extId, RealMatchPersistenceService.internalMatchId(extId),
                ref != null ? ref.name() : "Match",
                ref != null ? ref.tournament() : "",
                ref != null ? ref.matchType() : "",
                ref != null ? ref.state() : "UPCOMING",
                ref != null && "LIVE".equals(ref.state()) ? "LIVE" : "COMPLETED",
                ref != null ? ref.status() : "",
                null,
                ref != null ? ref.venue() : "",
                ref != null ? ref.date() : "",
                ref != null ? ref.dateTimeGMT() : null,
                ref != null ? ref.startTimeIst() : null,
                null, null,
                ref != null && ref.matchStarted(),
                ref != null && ref.matchEnded(),
                false,
                ref != null ? ref.teams() : List.of(),
                ref != null ? ref.scores() : List.of(),
                ref != null ? ref.currentRunRate() : null,
                ref != null ? ref.target() : null,
                ref != null ? ref.requiredRunRate() : null,
                List.of(),
                "Ball-by-ball and live WebSocket streams require a paid BigBallsData plan (excluded on free tier).",
                Instant.now().toString(),
                true,
                healthSnapshot().dailyUsed(),
                dailyLimit
        );
    }

    static Integer parseDailyUsedFromHeaders(HttpHeaders headers) {
        Integer limitDay = headers.firstValue("x-ratelimit-limit-day")
                .map(BigBallsDataProvider::safeInt).orElse(null);
        Integer remainingDay = headers.firstValue("x-ratelimit-remaining-day")
                .map(BigBallsDataProvider::safeInt).orElse(null);
        if (limitDay != null && remainingDay != null && limitDay > 0) {
            return Math.max(0, limitDay - remainingDay);
        }
        // Never fall back to generic X-RateLimit-Remaining — that is usually per-minute (e.g. 99/100)
        // and subtracting it from dailyLimit (950) falsely records ~851 daily hits on request #1.
        return null;
    }

    private static Integer safeInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    // Package-private for deterministic unit testing!
    static List<RealMatch> parseMatchesResponse(JsonNode root, LocalDate todayIst) {
        JsonNode arr = root.isArray() ? root
                : (root.path("data").isArray() ? root.path("data")
                : (root.path("matches").isArray() ? root.path("matches") : null));
        if (arr == null) {
            return List.of();
        }
        List<RealMatch> out = new ArrayList<>();
        for (JsonNode n : arr) {
            String id = firstNonBlank(textOf(n, "id"), textOf(n, "match_id"));
            if (id.isEmpty()) continue;

            // Official BigBallsData unified envelope uses `home`/`away` objects with {name, short_name, logo_url}.
            // Keep fallbacks for alternate cricket payloads (`home_team`/`homeTeam`/`team1`).
            JsonNode homeNode = n.path("home");
            JsonNode awayNode = n.path("away");
            String home = firstNonBlank(
                    textOf(homeNode, "name"),
                    textOf(n.path("home_team"), "name"),
                    textOf(n, "home_team"),
                    textOf(n, "homeTeam"),
                    textOf(n, "team1")
            );
            String homeShort = firstNonBlank(textOf(homeNode, "short_name"), textOf(homeNode, "shortName"), textOf(n.path("home_team"), "short_name"));
            String homeLogo = firstNonBlank(textOf(homeNode, "logo_url"), textOf(homeNode, "img"), textOf(n.path("home_team"), "logo_url"));

            String away = firstNonBlank(
                    textOf(awayNode, "name"),
                    textOf(n.path("away_team"), "name"),
                    textOf(n, "away_team"),
                    textOf(n, "awayTeam"),
                    textOf(n, "team2")
            );
            String awayShort = firstNonBlank(textOf(awayNode, "short_name"), textOf(awayNode, "shortName"), textOf(n.path("away_team"), "short_name"));
            String awayLogo = firstNonBlank(textOf(awayNode, "logo_url"), textOf(awayNode, "img"), textOf(n.path("away_team"), "logo_url"));

            String explicitName = firstNonBlank(textOf(n, "name"), textOf(n, "title"));
            String name = !explicitName.isEmpty()
                    ? explicitName
                    : (!home.isEmpty() && !away.isEmpty() ? home + " vs " + away : (!home.isEmpty() ? home : away));
            // Never emit broken blank "vs" placeholder fixtures!
            if (name.isBlank() || "vs".equalsIgnoreCase(name.trim())) {
                continue;
            }

            String leagueRaw = firstNonBlank(
                    textOf(n, "series"),
                    textOf(n.path("league"), "name"),
                    textOf(n, "league")
            );
            String series = formatLeagueSlug(leagueRaw);
            String formatRaw = firstNonBlank(textOf(n, "format"), textOf(n, "matchType"), inferFormatFromLeague(leagueRaw));
            String format = formatRaw.isEmpty() ? "t20" : formatRaw.toLowerCase(Locale.ROOT);

            String rawStatus = firstNonBlank(textOf(n, "status"), textOf(n, "state"));
            String lower = rawStatus.toLowerCase(Locale.ROOT);
            String state = (lower.contains("live") || lower.contains("in_progress") || lower.contains("in progress")) ? "LIVE"
                    : (lower.contains("abandon") || lower.contains("cancel") || lower.contains("no result") || lower.contains("postpone")) ? "ABANDONED"
                    : (lower.contains("complete") || lower.contains("final") || lower.contains("finished") || lower.contains("won")) ? "RESULT"
                    : "UPCOMING";

            String venue = firstNonBlank(textOf(n.path("venue"), "name"), textOf(n, "venue"));
            String gmt = firstNonBlank(
                    textOf(n, "kickoff_utc"),
                    textOf(n, "start_time"),
                    textOf(n, "dateTimeGMT"),
                    textOf(n, "date")
            );
            if (gmt.isEmpty() || "null".equalsIgnoreCase(gmt)) gmt = null;

            String dateIst = null;
            String startTimeIst = null;
            if (gmt != null) {
                try {
                    String iso = gmt.endsWith("Z") || gmt.contains("+") ? gmt : gmt + "Z";
                    Instant inst = Instant.parse(iso);
                    ZonedDateTime ist = inst.atZone(IST);
                    dateIst = ist.toLocalDate().toString();
                    DateTimeFormatter fmt = ist.getYear() != todayIst.getYear() ? IST_DISPLAY_WITH_YEAR : IST_DISPLAY;
                    startTimeIst = ist.format(fmt);
                } catch (Exception ignored) {
                    if (gmt.length() >= 10) dateIst = gmt.substring(0, 10);
                }
            }

            String explicitStatusText = firstNonBlank(textOf(n, "status_text"), textOf(n, "result"));
            String statusText = !explicitStatusText.isEmpty()
                    ? explicitStatusText
                    : switch (state) {
                        case "LIVE" -> "In progress";
                        case "RESULT" -> "Completed";
                        case "ABANDONED" -> "Cancelled / Abandoned";
                        default -> startTimeIst != null ? "Starts " + startTimeIst : "Scheduled";
                    };

            List<RealTeamInfo> teams = new ArrayList<>();
            if (!home.isBlank()) teams.add(new RealTeamInfo(home, homeShort, homeLogo.isEmpty() ? null : homeLogo));
            if (!away.isBlank()) teams.add(new RealTeamInfo(away, awayShort, awayLogo.isEmpty() ? null : awayLogo));

            // Parse honest aggregate score from `score: { home, away }` if present (never fabricate wickets/overs)
            List<RealScore> scores = new ArrayList<>();
            JsonNode scoreNode = n.path("score");
            if (scoreNode.isObject()) {
                if (scoreNode.hasNonNull("home") && scoreNode.get("home").isNumber() && !home.isBlank()) {
                    scores.add(new RealScore(scoreNode.get("home").asInt(), 0, 0.0, homeShort.isEmpty() ? home : homeShort, null));
                }
                if (scoreNode.hasNonNull("away") && scoreNode.get("away").isNumber() && !away.isBlank()) {
                    scores.add(new RealScore(scoreNode.get("away").asInt(), 0, 0.0, awayShort.isEmpty() ? away : awayShort, null));
                }
            }

            boolean isToday = "LIVE".equals(state) || (dateIst != null && dateIst.equals(todayIst.toString()));
            out.add(new RealMatch(
                    id, name, series, format, state, statusText, venue,
                    dateIst, gmt, dateIst, startTimeIst, isToday,
                    "LIVE".equals(state) || "RESULT".equals(state),
                    "RESULT".equals(state) || "ABANDONED".equals(state),
                    false, // Never claim BBB on free tier
                    teams, scores, null, null, null
            ));
        }
        // Sort LIVE first, then today IST, then upcoming ascending, then completed descending
        out.sort((a, b) -> {
            int rankA = matchSortRank(a);
            int rankB = matchSortRank(b);
            if (rankA != rankB) return Integer.compare(rankA, rankB);
            String ta = a.dateTimeGMT() != null ? a.dateTimeGMT() : "";
            String tb = b.dateTimeGMT() != null ? b.dateTimeGMT() : "";
            if ("RESULT".equals(a.state()) || "ABANDONED".equals(a.state())) {
                return tb.compareTo(ta); // most recent results first
            }
            return ta.compareTo(tb); // soonest upcoming first
        });
        return out;
    }

    private static int matchSortRank(RealMatch m) {
        if ("LIVE".equals(m.state())) return 0;
        if (m.isTodayIst() && "UPCOMING".equals(m.state())) return 1;
        if ("UPCOMING".equals(m.state())) return 2;
        if (m.isTodayIst()) return 3;
        return 4;
    }

    private static String textOf(JsonNode node, String field) {
        if (node == null || !node.isObject()) return "";
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull() || v.isObject() || v.isArray()) return "";
        String s = v.asText("").trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }

    private static String formatLeagueSlug(String slug) {
        if (slug == null || slug.isBlank()) return "";
        if (!slug.contains("-") && !slug.contains("_")) return slug;
        String[] parts = slug.replace('_', '-').split("-");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (sb.length() > 0) sb.append(' ');
            String lower = part.toLowerCase(Locale.ROOT);
            if (lower.equals("ipl") || lower.equals("t20") || lower.equals("t20i") || lower.equals("odi") || lower.equals("bbl") || lower.equals("psl") || lower.equals("cpl") || lower.equals("wc")) {
                sb.append(lower.toUpperCase(Locale.ROOT));
            } else {
                sb.append(Character.toUpperCase(lower.charAt(0))).append(lower.substring(1));
            }
        }
        return sb.toString();
    }

    private static String inferFormatFromLeague(String league) {
        if (league == null) return "";
        String l = league.toLowerCase(Locale.ROOT);
        if (l.contains("test")) return "test";
        if (l.contains("odi")) return "odi";
        if (l.contains("t20") || l.contains("ipl") || l.contains("bbl") || l.contains("psl") || l.contains("cpl")) return "t20";
        return "";
    }

    private LiveCricketResponse fallback(LiveCricketResponse cur, String todayIst, String err) {
        if (cur != null) {
            return copyFlags(cur, true, true, err, todayIst);
        }
        return new LiveCricketResponse(
                true, providerName(), todayIst, null, false, true,
                healthSnapshot().dailyUsed(), dailyLimit, 0, 0, 0, false, err, List.of()
        );
    }

    private LiveCricketResponse copyFlags(LiveCricketResponse c, boolean fromCache, boolean stale, String err, String todayIst) {
        return new LiveCricketResponse(
                c.configured(), c.provider(), todayIst, c.fetchedAt(), fromCache, stale,
                healthSnapshot().dailyUsed(), c.hitsLimit(), c.totalAvailable(),
                c.liveCount(), c.todayCount(), false, err, c.matches()
        );
    }
}
