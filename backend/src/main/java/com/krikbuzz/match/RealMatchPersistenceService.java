package com.krikbuzz.match;

import com.krikbuzz.match.CricketDataProvider.RealMatch;
import com.krikbuzz.match.CricketDataProvider.RealMatchDetail;
import com.krikbuzz.match.CricketDataProvider.RealTeamInfo;
import com.krikbuzz.realtime.RealtimePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Persists real-world cricket matches, monotonic score-update snapshots (idempotent via content hash),
 * shared daily API quota counters, and shared scorecard cache in PostgreSQL.
 * Guarantees ZERO mixing with simulated DEMO deliveries.
 */
@Service
public class RealMatchPersistenceService {
    private static final Logger log = LoggerFactory.getLogger(RealMatchPersistenceService.class);

    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;
    private final RealtimePublisher realtimePublisher;

    public RealMatchPersistenceService(
            JdbcTemplate jdbc,
            JsonMapper jsonMapper,
            TransactionTemplate transactionTemplate,
            RealtimePublisher realtimePublisher
    ) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
        this.transactionTemplate = transactionTemplate;
        this.realtimePublisher = realtimePublisher;
    }

    public static String internalMatchId(String externalId) {
        String safe = externalId.replaceAll("[^a-zA-Z0-9-]", "");
        String candidate = "real-" + safe;
        return candidate.length() <= 64 ? candidate : candidate.substring(0, 64);
    }

    public record QuotaState(int hitsUsed, int hitsLimit, Instant lastSuccessAt, String lastError) {}

    public QuotaState getQuota(String provider, LocalDate dateIst, int defaultLimit) {
        jdbc.update("""
                INSERT INTO provider_quota (provider, quota_date_ist, hits_used, hits_limit, updated_at)
                VALUES (?, ?, 0, ?, NOW())
                ON CONFLICT (provider, quota_date_ist) DO NOTHING
                """, provider, Date.valueOf(dateIst), defaultLimit);
        return jdbc.queryForObject("""
                SELECT hits_used, hits_limit, last_success_at, last_error
                FROM provider_quota WHERE provider = ? AND quota_date_ist = ?
                """, (rs, rowNum) -> {
            Timestamp ts = rs.getTimestamp("last_success_at");
            return new QuotaState(
                    rs.getInt("hits_used"),
                    rs.getInt("hits_limit"),
                    ts != null ? ts.toInstant() : null,
                    rs.getString("last_error")
            );
        }, provider, Date.valueOf(dateIst));
    }

    /**
     * Atomically reserves one upstream API hit slot in PostgreSQL (shared across all app instances).
     */
    public boolean tryConsumeQuotaSlot(String provider, LocalDate dateIst, int limit) {
        jdbc.update("""
                INSERT INTO provider_quota (provider, quota_date_ist, hits_used, hits_limit, updated_at)
                VALUES (?, ?, 0, ?, NOW())
                ON CONFLICT (provider, quota_date_ist) DO NOTHING
                """, provider, Date.valueOf(dateIst), limit);
        int updated = jdbc.update("""
                UPDATE provider_quota
                SET hits_used = hits_used + 1, updated_at = NOW()
                WHERE provider = ? AND quota_date_ist = ? AND hits_used < ?
                """, provider, Date.valueOf(dateIst), limit);
        return updated == 1;
    }

    public void syncReportedQuota(String provider, LocalDate dateIst, int reportedHits, int reportedLimit, boolean success, String error) {
        jdbc.update("""
                INSERT INTO provider_quota (provider, quota_date_ist, hits_used, hits_limit, last_success_at, last_error, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (provider, quota_date_ist) DO UPDATE SET
                    hits_used = GREATEST(provider_quota.hits_used, EXCLUDED.hits_used),
                    hits_limit = EXCLUDED.hits_limit,
                    last_success_at = CASE WHEN ? THEN NOW() ELSE provider_quota.last_success_at END,
                    last_error = ?,
                    updated_at = NOW()
                """,
                provider, Date.valueOf(dateIst), reportedHits, reportedLimit,
                success ? Timestamp.from(Instant.now()) : null, error,
                success, error);
    }

    public Optional<RealMatchDetail> getCachedScorecard(String externalId, long maxAgeSeconds) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT payload_json, fetched_at FROM real_match_scorecard_cache WHERE external_id = ?
                """, externalId);
        if (rows.isEmpty()) return Optional.empty();
        Map<String, Object> row = rows.get(0);
        Timestamp ts = (Timestamp) row.get("fetched_at");
        if (ts == null || Duration.between(ts.toInstant(), Instant.now()).getSeconds() > maxAgeSeconds) {
            return Optional.empty();
        }
        try {
            return Optional.of(jsonMapper.readValue((String) row.get("payload_json"), RealMatchDetail.class));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public void saveScorecardCache(String externalId, RealMatchDetail detail) {
        try {
            String json = jsonMapper.writeValueAsString(detail);
            jdbc.update("""
                    INSERT INTO real_match_scorecard_cache (external_id, payload_json, fetched_at)
                    VALUES (?, ?, NOW())
                    ON CONFLICT (external_id) DO UPDATE SET
                        payload_json = EXCLUDED.payload_json,
                        fetched_at = NOW()
                    """, externalId, json);
        } catch (Exception ex) {
            log.debug("Failed saving scorecard cache for {}: {}", externalId, ex.getMessage());
        }
    }

    public record SnapshotEvent(String matchId, long seq, String state, String status, String scoresJson,
                                Double crr, Integer target, Double rrr, Instant fetchedAt) {}

    /**
     * Upserts real matches into `matches` and records a new monotonic `real_match_snapshots` row
     * ONLY when the match's state/scores/status actually changed (idempotent ingestion).
     * Broadcasts committed updates strictly AFTER the DB transaction commits.
     */
    public int persistAndBroadcastUpdates(List<RealMatch> matches, Instant fetchedAt) {
        List<SnapshotEvent> committedEvents = new ArrayList<>();
        for (RealMatch m : matches) {
            try {
                SnapshotEvent ev = transactionTemplate.execute(status -> upsertOneMatch(m, fetchedAt));
                if (ev != null) {
                    committedEvents.add(ev);
                }
            } catch (Exception ex) {
                log.debug("Skipping persistence for real match {}: {}", m.id(), ex.getMessage());
            }
        }
        // Broadcast strictly AFTER each transaction has committed!
        for (SnapshotEvent ev : committedEvents) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("type", "score_update");
            payload.put("source", "REAL");
            payload.put("matchId", ev.matchId());
            payload.put("seq", ev.seq());
            payload.put("state", ev.state());
            payload.put("status", ev.status() != null ? ev.status() : "");
            payload.put("scores", parseScoresSafe(ev.scoresJson()));
            payload.put("currentRunRate", ev.crr());
            payload.put("target", ev.target());
            payload.put("requiredRunRate", ev.rrr());
            payload.put("fetchedAt", ev.fetchedAt().toString());
            realtimePublisher.publishScoreUpdate(ev.matchId(), payload);
        }
        return committedEvents.size();
    }

    private SnapshotEvent upsertOneMatch(RealMatch m, Instant fetchedAt) {
        String internalId = internalMatchId(m.id());
        // Acquire advisory lock per matchId so concurrent pollers assign strictly monotonic seq
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtext(?))", Object.class, "krikbuzz:" + internalId);

        String homeTeamId = upsertTeam(m.teams(), 0, m.name(), "#10b981");
        String awayTeamId = upsertTeam(m.teams(), 1, m.name(), "#f59e0b");

        Timestamp gmtTs = parseGmtTimestamp(m.dateTimeGMT());
        Date dateIst = m.dateIst() != null ? Date.valueOf(m.dateIst()) : null;

        jdbc.update("""
                INSERT INTO matches (
                    id, title, team_home_id, team_away_id, venue, overs_limit, status, current_game_no,
                    source, external_id, tournament, match_type, state, date_time_gmt, date_ist,
                    start_time_ist, bbb_enabled, raw_status, last_synced_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 1, 'REAL', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET
                    title = EXCLUDED.title,
                    venue = EXCLUDED.venue,
                    overs_limit = EXCLUDED.overs_limit,
                    status = EXCLUDED.status,
                    tournament = EXCLUDED.tournament,
                    match_type = EXCLUDED.match_type,
                    state = EXCLUDED.state,
                    date_time_gmt = EXCLUDED.date_time_gmt,
                    date_ist = EXCLUDED.date_ist,
                    start_time_ist = EXCLUDED.start_time_ist,
                    bbb_enabled = EXCLUDED.bbb_enabled,
                    raw_status = EXCLUDED.raw_status,
                    last_synced_at = EXCLUDED.last_synced_at
                """,
                internalId,
                truncate(m.name(), 200),
                homeTeamId,
                awayTeamId,
                truncate(m.venue() != null && !m.venue().isBlank() ? m.venue() : "Venue unavailable", 200),
                "odi".equalsIgnoreCase(m.matchType()) ? 50 : 20,
                m.state(),
                m.id(),
                truncate(m.tournament(), 255),
                truncate(m.matchType(), 16),
                m.state(),
                gmtTs,
                dateIst,
                truncate(m.startTimeIst(), 64),
                m.bbbEnabled(),
                m.status(),
                Timestamp.from(fetchedAt)
        );

        String scoresJson;
        try {
            scoresJson = jsonMapper.writeValueAsString(m.scores());
        } catch (Exception ex) {
            scoresJson = "[]";
        }
        String contentHash = sha256Short(m.state() + "|" + (m.status() == null ? "" : m.status()) + "|" + scoresJson);

        List<String> prevHash = jdbc.queryForList("""
                SELECT content_hash FROM real_match_snapshots
                WHERE match_id = ? ORDER BY seq DESC LIMIT 1
                """, String.class, internalId);
        if (!prevHash.isEmpty() && contentHash.equals(prevHash.get(0))) {
            return null; // Idempotent: unchanged state, do not emit duplicate snapshot
        }

        Long nextSeq = jdbc.queryForObject("""
                SELECT COALESCE(MAX(seq), 0) + 1 FROM real_match_snapshots WHERE match_id = ?
                """, Long.class, internalId);
        long seq = nextSeq != null ? nextSeq : 1L;

        jdbc.update("""
                INSERT INTO real_match_snapshots (
                    match_id, seq, content_hash, state, status_text, scores_json,
                    current_rr, target, required_rr, fetched_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                internalId, seq, contentHash, m.state(), m.status(), scoresJson,
                m.currentRunRate(), m.target(), m.requiredRunRate(), Timestamp.from(fetchedAt)
        );
        return new SnapshotEvent(internalId, seq, m.state(), m.status(), scoresJson,
                m.currentRunRate(), m.target(), m.requiredRunRate(), fetchedAt);
    }

    public List<Map<String, Object>> getLatestSnapshotsSince(String matchId, long since) {
        return jdbc.queryForList("""
                SELECT match_id, seq, state, status_text, scores_json, current_rr, target, required_rr, fetched_at
                FROM real_match_snapshots
                WHERE match_id = ? AND seq > ?
                ORDER BY seq ASC
                LIMIT 100
                """, matchId, Math.max(0L, since));
    }

    public Optional<Map<String, Object>> getLatestSnapshot(String matchId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT match_id, seq, state, status_text, scores_json, current_rr, target, required_rr, fetched_at
                FROM real_match_snapshots
                WHERE match_id = ?
                ORDER BY seq DESC LIMIT 1
                """, matchId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Map<String, Map<String, Object>> getLatestSnapshotsForAllMatches() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT DISTINCT ON (match_id)
                    match_id, seq, state, status_text, scores_json, current_rr, target, required_rr, fetched_at
                FROM real_match_snapshots
                ORDER BY match_id, seq DESC
                """);
        Map<String, Map<String, Object>> map = new HashMap<>(rows.size() * 2);
        for (Map<String, Object> row : rows) {
            Object id = row.get("match_id");
            if (id != null) {
                map.put(String.valueOf(id), row);
            }
        }
        return map;
    }

    private String upsertTeam(List<RealTeamInfo> teams, int idx, String fallbackName, String color) {
        String name = (teams != null && teams.size() > idx && !teams.get(idx).name().isBlank())
                ? teams.get(idx).name()
                : fallbackName + " T" + (idx + 1);
        String shortName = (teams != null && teams.size() > idx && teams.get(idx).shortName() != null && !teams.get(idx).shortName().isBlank())
                ? teams.get(idx).shortName()
                : name.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (shortName.length() > 6) shortName = shortName.substring(0, 6);
        String teamId = "t_" + sha256Short(name.toLowerCase(Locale.ROOT)).substring(0, 12);
        jdbc.update("""
                INSERT INTO teams (id, name, short_name, primary_color)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (id) DO NOTHING
                """, teamId, truncate(name, 120), shortName, color);
        return teamId;
    }

    private Object parseScoresSafe(String scoresJson) {
        try {
            return jsonMapper.readValue(scoresJson, List.class);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static Timestamp parseGmtTimestamp(String gmtRaw) {
        if (gmtRaw == null || gmtRaw.isBlank()) return null;
        try {
            LocalDateTime ldt = LocalDateTime.parse(gmtRaw.replace("Z", ""));
            return Timestamp.from(ldt.toInstant(ZoneOffset.UTC));
        } catch (Exception ex) {
            return null;
        }
    }

    private static String sha256Short(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (Exception ex) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
