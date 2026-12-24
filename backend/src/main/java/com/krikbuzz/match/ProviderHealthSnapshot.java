package com.krikbuzz.match;

import java.util.List;
import java.util.Set;

/**
 * Secret-free operational health & free-tier quota telemetry for a cricket data provider.
 * Safe to expose to the admin observability console (and summarized on public /api/providers/health).
 */
public record ProviderHealthSnapshot(
        String name,
        boolean configured,
        String status,                  // HEALTHY | DEGRADED | COOLDOWN | QUOTA_EXHAUSTED | UNCONFIGURED | ARCHIVE_ONLY
        boolean freeTierOnly,
        int dailyLimit,
        int dailyUsed,
        int dailyRemaining,
        int minuteLimit,
        int minuteUsed,
        Set<ProviderCapability> capabilities,
        List<String> paidOnlyExcluded,
        String resetPolicy,
        String lastSuccessAt,
        String lastErrorAt,
        String lastError,
        long avgLatencyMs,
        long errorCount,
        long rateLimit429Count,
        String docsUrl,
        String limitations
) {}
