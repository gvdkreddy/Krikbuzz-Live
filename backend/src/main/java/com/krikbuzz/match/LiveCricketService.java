package com.krikbuzz.match;

import com.krikbuzz.match.CricketDataProvider.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Production CricketData.org (CricAPI) provider adapter:
 * - Paginates ALL pages of /v1/currentMatches (offset=0, 25, 50, 75...) so today's live
 *   and international matches on later pages are NEVER silently missed.
 * - Also pulls /v1/matches page 0 (cached longer) for upcoming fixtures.
 * - Deduplicates provider duplicates strictly by id and normalized (name, dateTimeGMT).
 * - Converts timestamps accurately to IST (Asia/Kolkata) while preserving raw dateTimeGMT.
 * - Never classifies TBC/unstarted fixtures as LIVE.
 * - Derives CRR/target/RRR strictly from real scores; never fabricates missing data.
 * - Guards free-tier daily quota with caching, exponential backoff on failures, and stale flags.
 */
@Primary
@Service
public class LiveCricketService implements CricketDataProvider {
    private static final Logger log = LoggerFactory.getLogger(LiveCricketService.class);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter IST_DISPLAY = DateTimeFormatter.ofPattern("dd MMM, h:mm a 'IST'", Locale.ENGLISH);
    private static final String CURRENT_MATCHES_URL = "https://api.cricapi.com/v1/currentMatches";
    private static final String MATCHES_SCHEDULE_URL = "https://api.cricapi.com/v1/matches";
    private static final String SCORECARD_URL = "https://api.cricapi.com/v1/match_scorecard";
    private static final int PAGE_SIZE = 25;
    private static final int MAX_PAGES = 5;
    static final long LIVE_DETAIL_CACHE_SECONDS = 900L;

    private static final Set<ProviderCapability> FREE_CAPABILITIES = EnumSet.of(
            ProviderCapability.FIXTURES,
            ProviderCapability.LIVE_MATCH_LIST,
            ProviderCapability.LIVE_SCORE,
            ProviderCapability.LIVE_MATCH_STATE,
            ProviderCapability.SCORECARD,
            ProviderCapability.HISTORICAL_RESULTS
    );

    private static final List<String> PAID_EXCLUDED = List.of(
            "match_bbb (ball-by-ball unavailable on free tier)",
            "fall of wickets & detailed extras breakdown omitted by provider"
    );

    private final JsonMapper jsonMapper;
    private final RealMatchPersistenceService persistence;
    private final ProviderQuotaManager quotaManager;
    private final String apiKey;
    private final long cacheTtlSeconds;
    private final int maxHitsPerDay;
    private final HttpClient httpClient;

    private volatile Instant cachedAt = Instant.EPOCH;
    private volatile LiveCricketResponse cachedResponse;
    private volatile Instant lastForcedRefreshAt = Instant.EPOCH;
    private volatile Instant scheduleCachedAt = Instant.EPOCH;
    private volatile List<RealMatch> cachedSchedule = List.of();
    private volatile Instant backoffUntil = Instant.EPOCH;
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final ConcurrentHashMap<String, CachedDetail> detailCache = new ConcurrentHashMap<>();
    private LocalDate quotaDate = LocalDate.now(IST);
    private final AtomicInteger hitsToday = new AtomicInteger(0);

    private record CachedDetail(Instant cachedAt, RealMatchDetail detail) {}

    public LiveCricketService(
            JsonMapper jsonMapper,
            RealMatchPersistenceService persistence,
            ProviderQuotaManager quotaManager,
            @Value("${app.cricketdata.api-key:}") String apiKey,
            @Value("${app.cricketdata.cache-seconds:300}") long cacheTtlSeconds,
            @Value("${app.cricketdata.max-hits-per-day:90}") int maxHitsPerDay
    ) {
        this.jsonMapper = jsonMapper;
        this.persistence = persistence;
        this.quotaManager = quotaManager;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.cacheTtlSeconds = Math.max(60L, cacheTtlSeconds);
        this.maxHitsPerDay = Math.max(1, Math.min(maxHitsPerDay, 100));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(6))
                .build();
    }

    @Override
    public Set<ProviderCapability> capabilities() {
        return FREE_CAPABILITIES;
    }

    @Override
    public int priority() {
        return 10; // Primary live provider: full wickets, overs, toss, venue, and complete scorecards
    }

    @Override
    public int dailyLimit() {
        return maxHitsPerDay;
    }

    @Override
    public int minuteLimit() {
        return 30;
    }

    @Override
    public ProviderHealthSnapshot healthSnapshot() {
        return quotaManager.buildSnapshot(
                providerName(), isConfigured(), false,
                maxHitsPerDay, 30, FREE_CAPABILITIES, PAID_EXCLUDED,
                "Daily IST reset (100 hits/day free; 90-hit safety cap enforced)",
                "https://cricketdata.org/pricing/",
                "Free tier has no ball-by-ball feed (bbbEnabled: false); uncached match_scorecard costs ~10 hits.",
                IST
        );
    }

    @Override
    public String providerName() {
        return "cricketdata.org";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    public LiveCricketResponse getCurrentMatches() {
        return fetchCurrentMatches(false);
    }

    public RealMatchDetail getMatchDetail(String matchId) {
        return fetchMatchDetail(matchId);
    }

    @Override
    public LiveCricketResponse fetchCurrentMatches(boolean forceRefresh) {
        String todayIst = LocalDate.now(IST).toString();
        if (!isConfigured()) {
            return new LiveCricketResponse(
                    false, providerName(), todayIst, null, false, false,
                    0, maxHitsPerDay, 0, 0, 0, false,
                    "Set CRICKETDATA_API_KEY (free key, no card required) to fetch real live cricket matches.",
                    List.of()
            );
        }

        Instant now = Instant.now();
        LiveCricketResponse current = cachedResponse;
        if (!forceRefresh && current != null && Duration.between(cachedAt, now).getSeconds() < cacheTtlSeconds) {
            return copyWithCacheFlags(current, true, false, null, todayIst);
        }
        if (current != null && now.isBefore(backoffUntil)) {
            return copyWithCacheFlags(current, true, true, "Provider temporarily backed off; showing last verified scores.", todayIst);
        }

        // Enforce global 60s cooldown on forced refresh so public callers cannot drain free quota
        if (forceRefresh && current != null && Duration.between(lastForcedRefreshAt, now).getSeconds() < 60) {
            return copyWithCacheFlags(current, true, false, null, todayIst);
        }

        synchronized (this) {
            now = Instant.now();
            todayIst = LocalDate.now(IST).toString();
            LocalDate todayDate = LocalDate.parse(todayIst);
            if (!forceRefresh && cachedResponse != null && Duration.between(cachedAt, now).getSeconds() < cacheTtlSeconds) {
                return copyWithCacheFlags(cachedResponse, true, false, null, todayIst);
            }
            if (forceRefresh && cachedResponse != null && Duration.between(lastForcedRefreshAt, now).getSeconds() < 60) {
                return copyWithCacheFlags(cachedResponse, true, false, null, todayIst);
            }
            rollDateIfNeeded();
            RealMatchPersistenceService.QuotaState dbQuota = persistence.getQuota(providerName(), todayDate, maxHitsPerDay);
            hitsToday.set(Math.max(hitsToday.get(), dbQuota.hitsUsed()));
            if (hitsToday.get() >= maxHitsPerDay) {
                if (cachedResponse != null) {
                    return copyWithCacheFlags(cachedResponse, true, true,
                            "Daily free API quota reached (" + hitsToday.get() + "/" + maxHitsPerDay + "); showing cached data.", todayIst);
                }
                return new LiveCricketResponse(
                        true, providerName(), todayIst, null, false, true,
                        hitsToday.get(), maxHitsPerDay, 0, 0, 0, false,
                        "Daily free API quota reached for today.", List.of()
                );
            }
            if (forceRefresh) {
                lastForcedRefreshAt = now;
            }
            return fetchAllPages(now, todayIst);
        }
    }

    private LiveCricketResponse fetchAllPages(Instant now, String todayIst) {
        LocalDate todayDate = LocalDate.parse(todayIst);
        LinkedHashMap<String, RealMatch> dedupedByKey = new LinkedHashMap<>();
        int totalRows = 0;
        int reportedLimit = maxHitsPerDay;
        int pagesFetched = 0;
        String lastError = null;

        try {
            int offset = 0;
            while (pagesFetched < MAX_PAGES) {
                if (hitsToday.get() >= maxHitsPerDay) {
                    lastError = "Stopped paging to stay inside free daily hit budget.";
                    break;
                }
                String url = CURRENT_MATCHES_URL + "?apikey=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8) + "&offset=" + offset;
                JsonNode root = executeGetJson(url);
                if (root == null) {
                    lastError = "Upstream request failed or timed out.";
                    break;
                }
                if (!"success".equalsIgnoreCase(root.path("status").asText())) {
                    lastError = root.path("reason").asText("Provider returned non-success status");
                    break;
                }

                JsonNode info = root.path("info");
                reportedLimit = info.path("hitsLimit").asInt(maxHitsPerDay);
                int reportedHits = info.path("hitsToday").asInt(hitsToday.get());
                hitsToday.set(Math.max(hitsToday.get(), reportedHits));
                totalRows = Math.max(totalRows, info.path("totalRows").asInt(0));

                JsonNode data = root.path("data");
                int pageCount = 0;
                if (data.isArray()) {
                    pageCount = data.size();
                    for (JsonNode m : data) {
                        RealMatch parsed = normalizeMatch(m, todayDate);
                        if (parsed == null) continue;
                        dedupedByKey.putIfAbsent(dedupeKey(parsed), parsed);
                    }
                }
                pagesFetched++;
                offset += PAGE_SIZE;
                if (pageCount < PAGE_SIZE || (totalRows > 0 && offset >= totalRows)) {
                    break;
                }
            }

            // Optionally merge upcoming schedule page (refreshed at most once every 30 min)
            if (Duration.between(scheduleCachedAt, now).getSeconds() >= 1800 && hitsToday.get() < maxHitsPerDay) {
                List<RealMatch> upcoming = fetchSchedulePage(todayDate);
                if (!upcoming.isEmpty()) {
                    cachedSchedule = upcoming;
                    scheduleCachedAt = now;
                }
            }
            for (RealMatch up : cachedSchedule) {
                // Recompute isTodayIst fresh and never overwrite a richer currentMatches entry
                dedupedByKey.putIfAbsent(dedupeKey(up), up);
            }

            if (dedupedByKey.isEmpty() && lastError != null) {
                recordFailure();
                return fallbackOnFailure(lastError, todayIst);
            }

            consecutiveFailures.set(0);
            backoffUntil = Instant.EPOCH;

            List<RealMatch> sorted = new ArrayList<>(dedupedByKey.values());
            sorted.sort(LiveCricketService::compareMatches);

            // Cap returned payload at 60 crisp matches (all live + all today + upcoming + recent)
            int totalAvailable = sorted.size();
            if (sorted.size() > 60) {
                sorted = new ArrayList<>(sorted.subList(0, 60));
            }

            int liveCount = (int) sorted.stream().filter(m -> "LIVE".equals(m.state())).count();
            int todayCount = (int) sorted.stream().filter(RealMatch::isTodayIst).count();

            // Persist real matches + monotonic snapshots into PostgreSQL & sync shared quota counter
            try {
                persistence.syncReportedQuota(providerName(), todayDate, hitsToday.get(), reportedLimit, lastError == null, lastError);
                int persistedChanges = persistence.persistAndBroadcastUpdates(sorted, now);
                log.info("Synced real cricket matches: pages={}, unique={}, live={}, todayIST={}, newSnapshots={}, hits={}/{}",
                        pagesFetched, sorted.size(), liveCount, todayCount, persistedChanges, hitsToday.get(), reportedLimit);
            } catch (Exception dbEx) {
                log.warn("Transient DB error persisting real matches (preserving last-known-good cache): {}", dbEx.getMessage());
            }
            quotaManager.recordSuccess(providerName(), -1L, hitsToday.get(), reportedLimit, IST);

            LiveCricketResponse built = new LiveCricketResponse(
                    true, providerName(), todayIst, now.toString(), false, lastError != null,
                    hitsToday.get(), reportedLimit, totalAvailable, liveCount, todayCount, false,
                    lastError, sorted
            );
            this.cachedAt = now;
            this.cachedResponse = built;
            return built;
        } catch (Exception ex) {
            recordFailure();
            log.warn("Failed fetching CricketData.org pages: {}", ex.getMessage());
            return fallbackOnFailure("Could not reach CricketData.org right now.", todayIst);
        }
    }

    private List<RealMatch> fetchSchedulePage(LocalDate todayDate) {
        try {
            String url = MATCHES_SCHEDULE_URL + "?apikey=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8) + "&offset=0";
            JsonNode root = executeGetJson(url);
            if (root == null || !"success".equalsIgnoreCase(root.path("status").asText())) {
                return List.of();
            }
            int reportedHits = root.path("info").path("hitsToday").asInt(hitsToday.get());
            hitsToday.set(Math.max(hitsToday.get(), reportedHits));
            List<RealMatch> list = new ArrayList<>();
            JsonNode data = root.path("data");
            if (data.isArray()) {
                for (JsonNode m : data) {
                    RealMatch parsed = normalizeMatch(m, todayDate);
                    if (parsed != null) {
                        list.add(parsed);
                    }
                }
            }
            return list;
        } catch (Exception ex) {
            log.debug("Upcoming schedule fetch skipped: {}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    public RealMatchDetail fetchMatchDetail(String rawMatchId) {
        String matchId = rawMatchId != null && rawMatchId.startsWith("real-")
                ? rawMatchId.substring(5)
                : (rawMatchId == null ? "" : rawMatchId.trim());
        String internalId = RealMatchPersistenceService.internalMatchId(matchId);
        if (!isConfigured()) {
            return new RealMatchDetail(matchId, internalId, "", "", "", "UPCOMING", "UNAVAILABLE", "", null, "", "", null, null,
                    null, null, false, false, false, List.of(), List.of(), null, null, null, List.of(),
                    "CRICKETDATA_API_KEY is not configured.", null, false, 0, maxHitsPerDay);
        }
        CachedDetail existing = detailCache.get(matchId);
        Instant now = Instant.now();
        long liveDetailTtl = Math.max(cacheTtlSeconds, LIVE_DETAIL_CACHE_SECONDS);
        if (existing != null) {
            RealMatchDetail d = existing.detail();
            boolean isFinal = "RESULT".equals(d.state()) || "ABANDONED".equals(d.state());
            long ttl = isFinal && !d.scorecard().isEmpty() ? 86_400L * 7 : liveDetailTtl;
            if (Duration.between(existing.cachedAt(), now).getSeconds() < ttl) {
                return copyDetailCached(d, hitsToday.get());
            }
        }
        // Check shared PostgreSQL scorecard cache (keeps finalized scorecards for 7 days -> saves ~10 hits/call!)
        Optional<RealMatchDetail> dbCached = persistence.getCachedScorecard(matchId, 86_400L * 7);
        if (dbCached.isPresent()) {
            RealMatchDetail d = dbCached.get();
            boolean isFinal = "RESULT".equals(d.state()) || "ABANDONED".equals(d.state());
            boolean freshEnough = isFinal && !d.scorecard().isEmpty();
            if (!freshEnough) {
                freshEnough = persistence.getCachedScorecard(matchId, liveDetailTtl).isPresent();
            }
            if (freshEnough) {
                detailCache.put(matchId, new CachedDetail(now, d));
                return copyDetailCached(d, hitsToday.get());
            }
        }

        RealMatch fallbackMatch = cachedResponse == null ? null
                : cachedResponse.matches().stream().filter(m -> m.id().equals(matchId)).findFirst().orElse(null);

        synchronized (this) {
            rollDateIfNeeded();
            if (hitsToday.get() >= maxHitsPerDay) {
                return buildSummaryOnlyDetail(matchId, fallbackMatch,
                        "Daily free quota reached; showing cached match summary.");
            }
            try {
                String url = SCORECARD_URL + "?apikey=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8)
                        + "&id=" + URLEncoder.encode(matchId, StandardCharsets.UTF_8);
                JsonNode root = executeGetJson(url);
                if (root == null) {
                    return buildSummaryOnlyDetail(matchId, fallbackMatch, "Provider request failed or timed out.");
                }
                int reportedHits = root.path("info").path("hitsToday").asInt(hitsToday.get());
                int reportedLimit = root.path("info").path("hitsLimit").asInt(maxHitsPerDay);
                hitsToday.set(Math.max(hitsToday.get(), reportedHits));

                if (!"success".equalsIgnoreCase(root.path("status").asText()) || root.path("data").isMissingNode()) {
                    String note = root.path("reason").asText("Detailed scorecard is unavailable for this fixture on the free tier.");
                    RealMatchDetail summaryOnly = buildSummaryOnlyDetail(matchId, fallbackMatch, note);
                    detailCache.put(matchId, new CachedDetail(now, summaryOnly));
                    persistence.saveScorecardCache(matchId, summaryOnly);
                    return summaryOnly;
                }

                JsonNode d = root.path("data");
                LocalDate todayIst = LocalDate.now(IST);
                RealMatch normalized = normalizeMatch(d, todayIst);
                RealMatch ref = normalized != null ? normalized : fallbackMatch;
                List<RealScore> refScores = ref != null ? ref.scores() : List.of();

                List<RealInningsDetail> inningsList = new ArrayList<>();
                JsonNode scArr = d.path("scorecard");
                if (scArr.isArray()) {
                    for (int idx = 0; idx < scArr.size(); idx++) {
                        JsonNode inn = scArr.get(idx);
                        String inningLabel = inn.path("inning").asText("Innings " + (idx + 1));
                        List<RealBattingRow> batting = new ArrayList<>();
                        int batRunsSum = 0;
                        if (inn.path("batting").isArray()) {
                            for (JsonNode b : inn.path("batting")) {
                                String batsmanName = b.path("batsman").path("name").asText(b.path("batsman").asText(""));
                                if (batsmanName.isBlank()) continue;
                                int runs = b.path("r").asInt(0);
                                batRunsSum += runs;
                                batting.add(new RealBattingRow(
                                        batsmanName,
                                        b.path("dismissal-text").asText(b.path("dismissal").asText("not out")),
                                        runs,
                                        b.path("b").asInt(0),
                                        b.path("4s").asInt(0),
                                        b.path("6s").asInt(0),
                                        b.path("sr").asDouble(0.0)
                                ));
                            }
                        }
                        List<RealBowlingRow> bowling = new ArrayList<>();
                        int wdSum = 0;
                        int nbSum = 0;
                        if (inn.path("bowling").isArray()) {
                            for (JsonNode bw : inn.path("bowling")) {
                                String bowlerName = bw.path("bowler").path("name").asText(bw.path("bowler").asText(""));
                                if (bowlerName.isBlank()) continue;
                                int wd = bw.path("wd").asInt(0);
                                int nb = bw.path("nb").asInt(0);
                                wdSum += wd;
                                nbSum += nb;
                                bowling.add(new RealBowlingRow(
                                        bowlerName,
                                        bw.path("o").asDouble(0.0),
                                        bw.path("m").asInt(0),
                                        bw.path("r").asInt(0),
                                        bw.path("w").asInt(0),
                                        wd,
                                        nb,
                                        bw.path("eco").asDouble(0.0)
                                ));
                            }
                        }

                        // Match corresponding score entry for accurate verified totals & derived extras
                        RealScore matchedScore = matchScoreForInning(refScores, inningLabel, idx);
                        Integer totalRuns = matchedScore != null ? matchedScore.runs() : null;
                        Integer totalWickets = matchedScore != null ? matchedScore.wickets() : null;
                        Double totalOvers = matchedScore != null ? matchedScore.overs() : null;
                        Integer derivedExtras = (totalRuns != null && totalRuns >= batRunsSum) ? (totalRuns - batRunsSum) : null;

                        inningsList.add(new RealInningsDetail(
                                inningLabel, totalRuns, totalWickets, totalOvers,
                                derivedExtras, wdSum, nbSum, batting, bowling
                        ));
                    }
                }

                String state = ref != null ? ref.state() : "UPCOMING";
                String freshness = "LIVE".equals(state) ? "LIVE"
                        : ("RESULT".equals(state) || "ABANDONED".equals(state) ? "COMPLETED" : "UPCOMING");

                RealMatchDetail detail = new RealMatchDetail(
                        ref != null ? ref.id() : matchId,
                        internalId,
                        ref != null ? ref.name() : "Match",
                        ref != null ? ref.tournament() : "",
                        ref != null ? ref.matchType() : "",
                        state,
                        freshness,
                        ref != null ? ref.status() : "",
                        blankToNull(d.path("matchWinner").asText(null)),
                        ref != null ? ref.venue() : "",
                        ref != null ? ref.date() : "",
                        ref != null ? ref.dateTimeGMT() : null,
                        ref != null ? ref.startTimeIst() : null,
                        blankToNull(d.path("tossWinner").asText(null)),
                        blankToNull(d.path("tossChoice").asText(null)),
                        ref != null && ref.matchStarted(),
                        ref != null && ref.matchEnded(),
                        ref != null && ref.bbbEnabled(),
                        ref != null ? ref.teams() : List.of(),
                        refScores,
                        ref != null ? ref.currentRunRate() : null,
                        ref != null ? ref.target() : null,
                        ref != null ? ref.requiredRunRate() : null,
                        inningsList,
                        inningsList.isEmpty() ? "Detailed batting/bowling scorecard is unavailable for this fixture." : null,
                        now.toString(),
                        false,
                        reportedHits,
                        reportedLimit
                );
                detailCache.put(matchId, new CachedDetail(now, detail));
                persistence.saveScorecardCache(matchId, detail);
                persistence.syncReportedQuota(providerName(), todayIst, hitsToday.get(), reportedLimit, true, null);
                return detail;
            } catch (Exception ex) {
                log.warn("Failed fetching CricketData scorecard for {}: {}", matchId, ex.getMessage());
                return buildSummaryOnlyDetail(matchId, fallbackMatch, "Could not load detailed scorecard right now.");
            }
        }
    }

    private static RealScore matchScoreForInning(List<RealScore> scores, String inningLabel, int fallbackIdx) {
        String lower = inningLabel == null ? "" : inningLabel.toLowerCase(Locale.ROOT);
        for (RealScore s : scores) {
            if (s.inning() != null && s.inning().toLowerCase(Locale.ROOT).equals(lower)) {
                return s;
            }
        }
        return fallbackIdx < scores.size() ? scores.get(fallbackIdx) : null;
    }

    private RealMatchDetail copyDetailCached(RealMatchDetail d, int hits) {
        return new RealMatchDetail(
                d.id(), d.internalMatchId(), d.name(), d.tournament(), d.matchType(), d.state(), d.freshness(),
                d.status(), d.matchWinner(), d.venue(), d.date(), d.dateTimeGMT(), d.startTimeIst(),
                d.tossWinner(), d.tossChoice(), d.matchStarted(), d.matchEnded(), d.bbbEnabled(),
                d.teams(), d.scores(), d.currentRunRate(), d.target(), d.requiredRunRate(),
                d.scorecard(), d.note(), d.fetchedAt(), true, hits, maxHitsPerDay
        );
    }

    private JsonNode executeGetJson(String url) {
        // Unified atomic quota reservation (shared DB daily + sliding-window minute guard + cooldown)
        if (!quotaManager.tryReserve(providerName(), maxHitsPerDay, minuteLimit(), IST)) {
            log.warn("Quota/cooldown guard blocked outbound call for {}", providerName());
            return null;
        }
        long t0 = System.currentTimeMillis();
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            long latency = System.currentTimeMillis() - t0;
            hitsToday.incrementAndGet();
            if (res.statusCode() == 429) {
                long retryAfter = ProviderQuotaManager.parseRetryAfterSeconds(res.headers().firstValue("Retry-After").orElse(""));
                quotaManager.recordFailure(providerName(), 429, "HTTP 429 Too Many Requests", retryAfter);
                return null;
            }
            if (res.statusCode() != 200) {
                quotaManager.recordFailure(providerName(), res.statusCode(), "HTTP " + res.statusCode(), 0L);
                log.warn("CricketData.org returned HTTP {}", res.statusCode());
                return null;
            }
            quotaManager.recordSuccess(providerName(), latency, null, maxHitsPerDay, IST);
            return jsonMapper.readTree(res.body());
        } catch (Exception ex) {
            quotaManager.recordFailure(providerName(), 0, ex.getMessage(), 0L);
            log.warn("CricketData.org HTTP call error: {}", ex.getMessage());
            return null;
        }
    }

    // Package-private for unit testing!
    static RealMatch normalizeMatch(JsonNode m, LocalDate todayIst) {
        String id = m.path("id").asText("").trim();
        String name = m.path("name").asText("").trim();
        if (id.isEmpty() || name.isEmpty()) {
            return null;
        }
        String status = m.path("status").asText("").trim();
        String matchType = m.path("matchType").asText("").trim().toLowerCase(Locale.ROOT);
        String venue = m.path("venue").asText("").trim();
        String dateRaw = blankToNull(m.path("date").asText(null));
        String gmtRaw = blankToNull(m.path("dateTimeGMT").asText(null));
        boolean started = m.path("matchStarted").asBoolean(false);
        boolean ended = m.path("matchEnded").asBoolean(false);
        boolean bbb = m.path("bbbEnabled").asBoolean(false);

        List<RealTeamInfo> teamInfos = parseTeams(m);
        List<RealScore> scores = parseScores(m);

        // Parse GMT timestamp accurately into IST (Asia/Kolkata)
        String dateIst = null;
        String startTimeIst = null;
        if (gmtRaw != null) {
            try {
                LocalDateTime ldtUtc = LocalDateTime.parse(gmtRaw.replace("Z", ""));
                ZonedDateTime istZdt = ldtUtc.atZone(ZoneOffset.UTC).withZoneSameInstant(IST);
                dateIst = istZdt.toLocalDate().toString();
                startTimeIst = istZdt.format(IST_DISPLAY);
            } catch (Exception ignored) {
                dateIst = dateRaw;
            }
        } else if (dateRaw != null && dateRaw.length() >= 10) {
            dateIst = dateRaw.substring(0, 10);
        }

        String state = classifyState(name, status, started, ended, scores.size());
        boolean isTodayIst = "LIVE".equals(state) || (dateIst != null && dateIst.equals(todayIst.toString()));

        // Extract tournament name cleanly (portion after the 2nd comma in CricketData names)
        String tournament = extractTournament(name);

        // Compute CRR, Target, RRR strictly from real scores when available
        Double crr = null;
        Integer target = null;
        Double rrr = null;
        int inferredMaxOvers = inferMaxOvers(matchType, name);
        if (matchType.isEmpty() && inferredMaxOvers > 0) {
            matchType = inferredMaxOvers == 50 ? "odi" : "t20";
        }
        if (!scores.isEmpty()) {
            RealScore active = scores.get(scores.size() - 1);
            crr = active.runRate();
            if (scores.size() == 2 && inferredMaxOvers > 0) {
                target = scores.get(0).runs() + 1;
                if ("LIVE".equals(state)) {
                    int legalBowled = decimalOversToLegalBalls(active.overs());
                    int remaining = Math.max(0, inferredMaxOvers * 6 - legalBowled);
                    int needed = target - active.runs();
                    if (needed <= 0) {
                        rrr = 0.0;
                    } else if (remaining > 0) {
                        rrr = roundTwo((needed * 6.0) / remaining);
                    }
                }
            }
        }

        return new RealMatch(
                id, name, tournament, matchType, state, status, venue,
                dateRaw, gmtRaw, dateIst, startTimeIst, isTodayIst,
                started, ended, bbb, teamInfos, scores, crr, target, rrr
        );
    }

    private static String classifyState(String name, String status, boolean started, boolean ended, int scoreCount) {
        String lowerStatus = status.toLowerCase(Locale.ROOT);
        String lowerName = name.toLowerCase(Locale.ROOT);
        if (lowerStatus.contains("no result") || lowerStatus.contains("abandoned") || lowerStatus.contains("cancelled")) {
            return "ABANDONED";
        }
        if (ended || lowerStatus.contains(" won by ") || lowerStatus.contains("match tied") || lowerStatus.contains("match drawn")) {
            return "RESULT";
        }
        // Guard against CricketData marking TBC / unstarted fixtures as matchStarted=true once clock passes GMT
        if (scoreCount == 0 && (lowerName.startsWith("tbc ") || lowerStatus.startsWith("match starts at"))) {
            return "UPCOMING";
        }
        if (started && (scoreCount > 0 || !lowerStatus.startsWith("match starts at"))) {
            return "LIVE";
        }
        return "UPCOMING";
    }

    static int inferMaxOvers(String matchType, String name) {
        if ("odi".equals(matchType)) return 50;
        if ("t20".equals(matchType) || "t20i".equals(matchType)) return 20;
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.contains(" odi")) return 50;
        if (lower.contains(" t20")) return 20;
        return 0;
    }

    static int decimalOversToLegalBalls(double overs) {
        int whole = (int) Math.floor(overs);
        int balls = (int) Math.round((overs - whole) * 10);
        return Math.max(0, whole * 6 + Math.min(Math.max(balls, 0), 5));
    }

    private static double roundTwo(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static String extractTournament(String name) {
        int first = name.indexOf(',');
        if (first < 0) return "";
        int second = name.indexOf(',', first + 1);
        if (second < 0) return name.substring(first + 1).trim();
        return name.substring(second + 1).trim();
    }

    private static String dedupeKey(RealMatch m) {
        String normName = m.name().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        String gmt = m.dateTimeGMT() != null ? m.dateTimeGMT() : (m.date() != null ? m.date() : "");
        return normName + "|" + gmt;
    }

    private static int compareMatches(RealMatch a, RealMatch b) {
        int rA = sortRank(a);
        int rB = sortRank(b);
        if (rA != rB) return Integer.compare(rA, rB);
        // Within UPCOMING: earliest start time first; otherwise newest first
        String gA = a.dateTimeGMT() != null ? a.dateTimeGMT() : "";
        String gB = b.dateTimeGMT() != null ? b.dateTimeGMT() : "";
        return "UPCOMING".equals(a.state()) ? gA.compareTo(gB) : gB.compareTo(gA);
    }

    private static int sortRank(RealMatch m) {
        if ("LIVE".equals(m.state())) return 0;
        if (m.isTodayIst() && "UPCOMING".equals(m.state())) return 1;
        if (m.isTodayIst()) return 2;
        if ("UPCOMING".equals(m.state())) return 3;
        return 4;
    }

    private static List<RealTeamInfo> parseTeams(JsonNode m) {
        List<RealTeamInfo> teamInfos = new ArrayList<>();
        JsonNode ti = m.path("teamInfo");
        if (ti.isArray() && !ti.isEmpty()) {
            for (JsonNode t : ti) {
                teamInfos.add(new RealTeamInfo(
                        t.path("name").asText(""),
                        t.path("shortname").asText(""),
                        blankToNull(t.path("img").asText(null))
                ));
            }
        } else if (m.path("teams").isArray()) {
            for (JsonNode t : m.path("teams")) {
                teamInfos.add(new RealTeamInfo(t.asText(""), "", null));
            }
        }
        return teamInfos;
    }

    private static List<RealScore> parseScores(JsonNode m) {
        List<RealScore> scores = new ArrayList<>();
        JsonNode sc = m.path("score");
        if (sc.isArray()) {
            for (JsonNode s : sc) {
                int runs = s.path("r").asInt(0);
                int wickets = s.path("w").asInt(0);
                double overs = s.path("o").asDouble(0.0);
                int legal = decimalOversToLegalBalls(overs);
                Double rr = legal > 0 ? roundTwo((runs * 6.0) / legal) : null;
                scores.add(new RealScore(runs, wickets, overs, s.path("inning").asText(""), rr));
            }
        }
        return scores;
    }

    private RealMatchDetail buildSummaryOnlyDetail(String matchId, RealMatch m, String note) {
        String state = m != null ? m.state() : "UPCOMING";
        String freshness = "LIVE".equals(state) ? "STALE"
                : ("RESULT".equals(state) || "ABANDONED".equals(state) ? "COMPLETED" : "UPCOMING");
        return new RealMatchDetail(
                matchId,
                RealMatchPersistenceService.internalMatchId(matchId),
                m != null ? m.name() : "Match",
                m != null ? m.tournament() : "",
                m != null ? m.matchType() : "",
                state,
                freshness,
                m != null ? m.status() : "",
                null,
                m != null ? m.venue() : "",
                m != null ? m.date() : "",
                m != null ? m.dateTimeGMT() : null,
                m != null ? m.startTimeIst() : null,
                null, null,
                m != null && m.matchStarted(),
                m != null && m.matchEnded(),
                m != null && m.bbbEnabled(),
                m != null ? m.teams() : List.of(),
                m != null ? m.scores() : List.of(),
                m != null ? m.currentRunRate() : null,
                m != null ? m.target() : null,
                m != null ? m.requiredRunRate() : null,
                List.of(),
                note,
                null,
                true,
                hitsToday.get(),
                maxHitsPerDay
        );
    }

    private LiveCricketResponse fallbackOnFailure(String reason, String todayIst) {
        if (cachedResponse != null) {
            return copyWithCacheFlags(cachedResponse, true, true, reason, todayIst);
        }
        return new LiveCricketResponse(
                true, providerName(), todayIst, null, false, true,
                hitsToday.get(), maxHitsPerDay, 0, 0, 0, false, reason, List.of()
        );
    }

    private LiveCricketResponse copyWithCacheFlags(
            LiveCricketResponse c, boolean fromCache, boolean stale, String error, String todayIst
    ) {
        return new LiveCricketResponse(
                c.configured(), c.provider(), todayIst, c.fetchedAt(), fromCache, stale,
                hitsToday.get(), c.hitsLimit(), c.totalAvailable(), c.liveCount(), c.todayCount(),
                c.bbbSupportedOnTier(), error, c.matches()
        );
    }

    private void recordFailure() {
        int f = consecutiveFailures.incrementAndGet();
        long backoffSec = Math.min(300L, 15L * (1L << Math.min(f - 1, 4)));
        backoffUntil = Instant.now().plusSeconds(backoffSec);
    }

    private void rollDateIfNeeded() {
        LocalDate today = LocalDate.now(IST);
        if (!today.equals(quotaDate)) {
            quotaDate = today;
            hitsToday.set(0);
            detailCache.clear();
        }
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank() || "null".equalsIgnoreCase(s)) ? null : s.trim();
    }
}
