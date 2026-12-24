package com.krikbuzz.match;

import com.krikbuzz.match.CricketDataProvider.LiveCricketResponse;
import com.krikbuzz.match.CricketDataProvider.RealMatchDetail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Capability-aware multi-provider router with automatic quota-safe failover
 * and last-known-good scoreboard preservation across provider or DB outages.
 *
 * Strictly guarantees:
 * - Providers are ONLY invoked for capabilities declared on their free tier.
 * - Live match requests never route to historical-only providers (cricketdatabase.com / cricsheet.org).
 * - Last-known-good cached responses are never overwritten by transient empty/error responses.
 */
@Service
public class CricketProviderRouter {
    private static final Logger log = LoggerFactory.getLogger(CricketProviderRouter.class);

    private final List<CricketDataProvider> providers;
    private final String primaryName;
    private final String secondaryName;
    private final boolean failoverEnabled;

    private volatile LiveCricketResponse lastKnownGoodMatches;

    public CricketProviderRouter(
            List<CricketDataProvider> providers,
            @Value("${app.cricket.primary-provider:}") String primaryName,
            @Value("${app.cricket.secondary-provider:}") String secondaryName,
            @Value("${app.cricket.failover-enabled:true}") boolean failoverEnabled
    ) {
        this.providers = providers;
        this.primaryName = primaryName == null ? "" : primaryName.trim().toLowerCase(Locale.ROOT);
        this.secondaryName = secondaryName == null ? "" : secondaryName.trim().toLowerCase(Locale.ROOT);
        this.failoverEnabled = failoverEnabled;
    }

    public List<CricketDataProvider> selectProvidersFor(ProviderCapability capability) {
        List<CricketDataProvider> eligible = new ArrayList<>();
        for (CricketDataProvider p : providers) {
            if (p.isConfigured() && p.capabilities().contains(capability)) {
                eligible.add(p);
            }
        }
        eligible.sort(Comparator
                .comparingInt((CricketDataProvider p) -> preferenceRank(p.providerName()))
                .thenComparingInt(CricketDataProvider::priority));
        return eligible;
    }

    private int preferenceRank(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (!primaryName.isEmpty() && lower.contains(primaryName)) return 0;
        if (!secondaryName.isEmpty() && lower.contains(secondaryName)) return 1;
        return 2;
    }

    public LiveCricketResponse fetchCurrentMatches(boolean forceRefresh) {
        List<CricketDataProvider> candidates = selectProvidersFor(ProviderCapability.LIVE_SCORE);
        if (candidates.isEmpty()) {
            LiveCricketResponse lkg = lastKnownGoodMatches;
            if (lkg != null) {
                return markStale(lkg, "No configured live cricket provider available; showing last-known-good scores.");
            }
            return new LiveCricketResponse(
                    false, "none", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(),
                    null, false, false, 0, 0, 0, 0, 0, false,
                    "Configure CRICKETDATA_API_KEY (100/day free) or BIGBALLSDATA_API_KEY (1,000/day free) to enable live matches.",
                    List.of()
            );
        }

        LiveCricketResponse firstUsable = null;
        for (int i = 0; i < candidates.size(); i++) {
            CricketDataProvider p = candidates.get(i);
            ProviderHealthSnapshot snap = p.healthSnapshot();
            if (i > 0 && !failoverEnabled) {
                break;
            }
            if (("QUOTA_EXHAUSTED".equals(snap.status()) || "COOLDOWN".equals(snap.status())) && candidates.size() > 1) {
                log.debug("Skipping {} ({}) in favour of next eligible provider", p.providerName(), snap.status());
                continue;
            }
            LiveCricketResponse res = p.fetchCurrentMatches(forceRefresh);
            if (res != null && !res.matches().isEmpty()) {
                if (!res.stale()) {
                    lastKnownGoodMatches = res;
                    return res;
                }
                if (firstUsable == null) {
                    firstUsable = res;
                }
            } else if (firstUsable == null) {
                firstUsable = res;
            }
            if (!failoverEnabled) {
                break;
            }
        }

        if (firstUsable != null && !firstUsable.matches().isEmpty()) {
            if (lastKnownGoodMatches == null) {
                lastKnownGoodMatches = firstUsable;
            }
            return firstUsable;
        }
        if (lastKnownGoodMatches != null) {
            return markStale(lastKnownGoodMatches, "All live providers temporarily unavailable; preserving last-known-good scoreboard.");
        }
        return firstUsable != null ? firstUsable : candidates.get(0).fetchCurrentMatches(false);
    }

    public RealMatchDetail fetchMatchDetail(String matchId) {
        List<CricketDataProvider> candidates = selectProvidersFor(ProviderCapability.SCORECARD);
        // Never route live match detail to offline archive-only providers
        candidates.removeIf(p -> "ARCHIVE_ONLY".equals(p.healthSnapshot().status())
                || !p.capabilities().contains(ProviderCapability.LIVE_SCORE));
        if (candidates.isEmpty()) {
            return new RealMatchDetail(
                    matchId, RealMatchPersistenceService.internalMatchId(matchId),
                    "Match", "", "", "UPCOMING", "UNAVAILABLE", "", null, "", "",
                    null, null, null, null, false, false, false,
                    List.of(), List.of(), null, null, null, List.of(),
                    "No live scorecard provider is configured.", null, false, 0, 0
            );
        }
        return candidates.get(0).fetchMatchDetail(matchId);
    }

    public List<ProviderHealthSnapshot> getAllProviderHealth() {
        List<ProviderHealthSnapshot> out = new ArrayList<>(providers.size());
        for (CricketDataProvider p : providers) {
            out.add(p.healthSnapshot());
        }
        out.sort(Comparator.comparingInt((ProviderHealthSnapshot s) -> switch (s.status()) {
            case "HEALTHY" -> 0;
            case "DEGRADED" -> 1;
            case "COOLDOWN" -> 2;
            case "QUOTA_EXHAUSTED" -> 3;
            case "ARCHIVE_ONLY" -> 4;
            default -> 5;
        }).thenComparing(ProviderHealthSnapshot::name));
        return out;
    }

    private static LiveCricketResponse markStale(LiveCricketResponse c, String msg) {
        return new LiveCricketResponse(
                c.configured(), c.provider(), c.currentDateIst(), c.fetchedAt(),
                true, true, c.hitsUsedToday(), c.hitsLimit(), c.totalAvailable(),
                c.liveCount(), c.todayCount(), c.bbbSupportedOnTier(), msg, c.matches()
        );
    }
}
