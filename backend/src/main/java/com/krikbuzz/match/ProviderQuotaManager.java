package com.krikbuzz.match;

import com.krikbuzz.common.SlidingWindowRateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Centralized per-provider quota, cooldown, latency, and health tracker.
 * - Shares daily quotas across instances via PostgreSQL (`provider_quota`) when available.
 * - Enforces minute-level limits via SlidingWindowRateLimiter (Redis-backed under `redis` profile).
 * - Never retries aggressively after HTTP 429: respects Retry-After or applies bounded exponential cooldown.
 * - Safe against transient DB outages: falls back to in-memory counters without wiping state.
 */
@Service
public class ProviderQuotaManager {
    private static final Logger log = LoggerFactory.getLogger(ProviderQuotaManager.class);

    private final RealMatchPersistenceService persistence;
    private final SlidingWindowRateLimiter rateLimiter;
    private final ConcurrentHashMap<String, ProviderState> states = new ConcurrentHashMap<>();

    public ProviderQuotaManager(
            RealMatchPersistenceService persistence,
            SlidingWindowRateLimiter rateLimiter
    ) {
        this.persistence = persistence;
        this.rateLimiter = rateLimiter;
    }

    public static final class ProviderState {
        volatile LocalDate localDayUtc = LocalDate.now(ZoneOffset.UTC);
        final AtomicInteger localDailyUsed = new AtomicInteger(0);
        final AtomicInteger localMinuteUsed = new AtomicInteger(0);
        volatile long minuteWindowStartMs = System.currentTimeMillis();
        volatile Instant cooldownUntil = Instant.EPOCH;
        volatile Instant lastSuccessAt = null;
        volatile Instant lastErrorAt = null;
        volatile String lastError = null;
        final AtomicLong errorCount = new AtomicLong(0);
        final AtomicLong rateLimit429Count = new AtomicLong(0);
        final AtomicLong totalLatencyMs = new AtomicLong(0);
        final AtomicLong latencySamples = new AtomicLong(0);
        final AtomicInteger consecutiveFailures = new AtomicInteger(0);

        synchronized void rollDayIfNeeded(ZoneId resetZone) {
            LocalDate today = LocalDate.now(resetZone);
            if (!today.equals(localDayUtc)) {
                localDayUtc = today;
                localDailyUsed.set(0);
            }
        }

        synchronized int recordMinutePeek() {
            long now = System.currentTimeMillis();
            if (now - minuteWindowStartMs >= 60_000L) {
                minuteWindowStartMs = now;
                localMinuteUsed.set(0);
            }
            return localMinuteUsed.get();
        }

        synchronized void bumpMinute() {
            recordMinutePeek();
            localMinuteUsed.incrementAndGet();
        }
    }

    private ProviderState state(String provider) {
        return states.computeIfAbsent(provider, k -> new ProviderState());
    }

    public boolean canRequest(String provider, int dailyLimit, int minuteLimit) {
        return canRequest(provider, dailyLimit, minuteLimit, ZoneOffset.UTC);
    }

    public boolean canRequest(String provider, int dailyLimit, int minuteLimit, ZoneId resetZone) {
        if (dailyLimit <= 0) return true; // Unlimited (e.g., offline archive)
        ProviderState s = state(provider);
        s.rollDayIfNeeded(resetZone);
        if (Instant.now().isBefore(s.cooldownUntil)) {
            return false;
        }
        int used = Math.max(s.localDailyUsed.get(), readDbDailyUsedSafe(provider, s.localDayUtc, dailyLimit));
        if (used >= dailyLimit) {
            return false;
        }
        return s.recordMinutePeek() < minuteLimit;
    }

    public boolean tryReserve(String provider, int dailyLimit, int minuteLimit) {
        return tryReserve(provider, dailyLimit, minuteLimit, ZoneOffset.UTC);
    }

    public synchronized boolean tryReserve(String provider, int dailyLimit, int minuteLimit, ZoneId resetZone) {
        if (dailyLimit <= 0) return true;
        ProviderState s = state(provider);
        s.rollDayIfNeeded(resetZone);
        if (Instant.now().isBefore(s.cooldownUntil)) {
            return false;
        }
        if (s.localDailyUsed.get() >= dailyLimit) {
            return false;
        }
        if (!rateLimiter.tryAcquire("provider-min:" + provider, Math.max(1, minuteLimit), 60).allowed()) {
            s.rateLimit429Count.incrementAndGet();
            return false;
        }
        boolean dbAllowed;
        try {
            dbAllowed = persistence != null
                    ? persistence.tryConsumeQuotaSlot(provider, s.localDayUtc, dailyLimit)
                    : (s.localDailyUsed.get() < dailyLimit);
        } catch (Exception ex) {
            // DB transient failure: enforce local daily guard cleanly rather than crashing
            log.debug("Quota DB check failed for {}, using local guard: {}", provider, ex.getMessage());
            dbAllowed = s.localDailyUsed.get() < dailyLimit;
        }
        if (!dbAllowed) {
            s.localDailyUsed.set(Math.max(s.localDailyUsed.get(), dailyLimit));
            return false;
        }
        s.localDailyUsed.incrementAndGet();
        s.bumpMinute();
        return true;
    }

    public void recordSuccess(String provider, long latencyMs, Integer reportedDailyUsed, Integer reportedDailyLimit) {
        recordSuccess(provider, latencyMs, reportedDailyUsed, reportedDailyLimit, ZoneOffset.UTC);
    }

    public void recordSuccess(String provider, long latencyMs, Integer reportedDailyUsed, Integer reportedDailyLimit, ZoneId resetZone) {
        ProviderState s = state(provider);
        s.rollDayIfNeeded(resetZone);
        s.consecutiveFailures.set(0);
        s.cooldownUntil = Instant.EPOCH;
        s.lastSuccessAt = Instant.now();
        s.lastError = null;
        if (latencyMs >= 0) {
            s.totalLatencyMs.addAndGet(latencyMs);
            s.latencySamples.incrementAndGet();
        }
        if (reportedDailyUsed != null) {
            // Never allow a provider-reported figure to accidentally reduce local usage
            s.localDailyUsed.accumulateAndGet(reportedDailyUsed, Math::max);
            try {
                if (persistence != null) {
                    int lim = reportedDailyLimit != null ? reportedDailyLimit : Math.max(s.localDailyUsed.get(), 1);
                    persistence.syncReportedQuota(provider, s.localDayUtc, s.localDailyUsed.get(), lim, true, null);
                }
            } catch (Exception ex) {
                log.debug("Skipping DB quota sync for {}: {}", provider, ex.getMessage());
            }
        }
    }

    public void recordFailure(String provider, int httpStatus, String message, Long retryAfterSeconds) {
        ProviderState s = state(provider);
        s.errorCount.incrementAndGet();
        s.lastErrorAt = Instant.now();
        s.lastError = message != null && message.length() > 180 ? message.substring(0, 180) : message;
        int consec = s.consecutiveFailures.incrementAndGet();
        if (httpStatus == 429) {
            s.rateLimit429Count.incrementAndGet();
            long waitSec = retryAfterSeconds != null && retryAfterSeconds > 0
                    ? Math.min(retryAfterSeconds, 3600L)
                    : Math.min(900L, 60L * (1L << Math.min(consec - 1, 4)));
            s.cooldownUntil = Instant.now().plusSeconds(waitSec);
            log.warn("Provider {} returned 429; cooling down for {}s (never retrying aggressively).", provider, waitSec);
        } else {
            long waitSec = Math.min(300L, 15L * (1L << Math.min(consec - 1, 4)));
            s.cooldownUntil = Instant.now().plusSeconds(waitSec);
        }
    }

    public ProviderHealthSnapshot buildSnapshot(
            String provider,
            boolean configured,
            boolean archiveOnly,
            int dailyLimit,
            int minuteLimit,
            Set<ProviderCapability> capabilities,
            java.util.List<String> paidOnlyExcluded,
            String resetPolicy,
            String docsUrl,
            String limitations
    ) {
        return buildSnapshot(provider, configured, archiveOnly, dailyLimit, minuteLimit,
                capabilities, paidOnlyExcluded, resetPolicy, docsUrl, limitations, ZoneOffset.UTC);
    }

    public ProviderHealthSnapshot buildSnapshot(
            String provider,
            boolean configured,
            boolean archiveOnly,
            int dailyLimit,
            int minuteLimit,
            Set<ProviderCapability> capabilities,
            java.util.List<String> paidOnlyExcluded,
            String resetPolicy,
            String docsUrl,
            String limitations,
            ZoneId resetZone
    ) {
        ProviderState s = state(provider);
        s.rollDayIfNeeded(resetZone);
        int dbUsed = dailyLimit > 0 ? readDbDailyUsedSafe(provider, s.localDayUtc, dailyLimit) : 0;
        int used = Math.max(s.localDailyUsed.get(), dbUsed);
        int remaining = dailyLimit > 0 ? Math.max(0, dailyLimit - used) : -1;
        long samples = s.latencySamples.get();
        long avgLat = samples > 0 ? s.totalLatencyMs.get() / samples : 0L;

        String status;
        if (archiveOnly) {
            status = "ARCHIVE_ONLY";
        } else if (!configured) {
            status = "UNCONFIGURED";
        } else if (dailyLimit > 0 && remaining == 0) {
            status = "QUOTA_EXHAUSTED";
        } else if (Instant.now().isBefore(s.cooldownUntil)) {
            status = "COOLDOWN";
        } else if (s.consecutiveFailures.get() > 0) {
            status = "DEGRADED";
        } else {
            status = "HEALTHY";
        }

        return new ProviderHealthSnapshot(
                provider, configured, status, true,
                dailyLimit, used, remaining, minuteLimit, s.recordMinutePeek(),
                capabilities, paidOnlyExcluded, resetPolicy,
                s.lastSuccessAt != null ? s.lastSuccessAt.toString() : null,
                s.lastErrorAt != null ? s.lastErrorAt.toString() : null,
                s.lastError, avgLat, s.errorCount.get(), s.rateLimit429Count.get(),
                docsUrl, limitations
        );
    }

    private int readDbDailyUsedSafe(String provider, LocalDate dateUtc, int defaultLimit) {
        if (persistence == null) return 0;
        try {
            return persistence.getQuota(provider, dateUtc, defaultLimit).hitsUsed();
        } catch (Exception ex) {
            return 0;
        }
    }

    public static long parseRetryAfterSeconds(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) return 0L;
        try {
            return Math.max(0L, Long.parseLong(headerValue.trim()));
        } catch (NumberFormatException ex) {
            try {
                Instant target = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
                        .parse(headerValue.trim(), Instant::from);
                return Math.max(0L, Duration.between(Instant.now(), target).getSeconds());
            } catch (Exception ignored) {
                return 0L;
            }
        }
    }
}
