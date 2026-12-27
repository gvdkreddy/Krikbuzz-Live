# Krikbuzz Live — System Architecture

This document explains **how Krikbuzz Live is engineered internally** — runtime topology, real-time delivery protocol, dual-pipeline isolation, multi-provider routing and quota accounting, concurrency invariants, AI grounding guardrails, security boundaries, failure modes, and the 512 MB production memory budget.

> For product overview, quick start, features, API table, environment setup, and test results, see [README.md](README.md).

---

## 1. Documentation Boundaries

| Document | Audience | Owns |
|---|---|---|
| [README.md](README.md) | Evaluators, users, contributors | Product overview, live link, features, quick start, API reference, env vars, test results |
| **ARCHITECTURE.md** *(this file)* | Technical judges, architects, maintainers | Topology, protocols, sequence flows, state machines, locking invariants, AI pipeline, memory budget, failure modes |
| [docs/API.md](docs/API.md) | Test suites & frontend clients | Exact REST/WebSocket request & response contracts |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Maintainers | Numbered architectural decision records (ADRs) |
| [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) | Operators | Step-by-step free-tier deployment guide (Render + Neon + Upstash) |
| [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) | Presenters | 3-minute live walkthrough script |

---

## 2. System Topology

Krikbuzz Live ships as a **single-origin container**: Spring Boot 4.2.1 serves both the compiled React 19 SPA static assets and the REST / native WebSocket endpoints on the same host and port.

```mermaid
flowchart LR
    subgraph Clients["Clients"]
        WEB["React 19 SPA (Desktop & Mobile)"]
        LT["Load Test (load-test/load-test.mjs)"]
        MON["UptimeRobot / GH Actions (GET & HEAD /api/health)"]
    end

    subgraph Runtime["Render Free Tier (512 MB RAM)"]
        SB["Spring Boot 4.2.1 (Tomcat max 24 threads)"]
        WS["WebSocketHub (Native TextWebSocketHandler)"]
        POL["RealMatchPoller (Leadership-Locked)"]
        SIM["MatchSimulatorService (DEMO only)"]
        AIO["AiOrchestrator (Async Pool)"]
    end

    subgraph Data["Managed Free-Tier Persistence"]
        NEON["Neon PostgreSQL 17 (Only DB, SSL, Flyway V1-V5)"]
        REDIS["Upstash Redis 7 (Optional: profile 'redis')"]
    end

    subgraph External["External APIs (Server-Side Only)"]
        CD["CricketData.org (Primary, priority 10)"]
        BB["BigBallsData (Failover, priority 20)"]
        CDB["Cricket Database (Historical only)"]
        CS["Cricsheet (Offline JSON parser)"]
        GEM["Gemini AI (smart -> fast failover)"]
    end

    WEB --> SB
    WEB <--> WS
    LT <--> WS
    MON --> SB
    SB --> NEON
    POL --> NEON
    SIM --> NEON
    SB <--> REDIS
    WS <--> REDIS
    POL --> CD
    POL -. "Failover" .-> BB
    SB -. "Historical Stats" .-> CDB
    SB -. "Offline Archive" .-> CS
    AIO -. "Async Only" .-> GEM
```

### Horizontal Scaling Mode (`docker-compose.yml`)
Under `docker-compose.yml`, two Spring Boot instances (`app-1`, `app-2`) sit behind `nginx` with WebSocket upgrade headers and share:
- **PostgreSQL 17:** single source of truth for balls, snapshots, predictions, quotas, and advisory locks.
- **Redis 7 (`redis` profile):** Pub/Sub event fan-out, sliding-window rate limits (`RedisSlidingWindowRateLimiter`), and simulator/poller leadership lease (`LeadershipLock`). Without `REDIS_URL`, clean in-memory implementations satisfy the exact same interfaces for single-instance deployment.

---

## 3. Strict Dual-Pipeline Isolation

Real cricket data and simulated demo deliveries share the same **transport and reliability primitives** (PostgreSQL persistence, monotonic sequence numbers, after-commit publishing, buffering WebSocket replay) while remaining **strictly isolated in domain, state, and UI**:

| Dimension | Real Match Pipeline (`source = 'REAL'`) | Demo Arena Pipeline (`source = 'DEMO'`) |
|---|---|---|
| Match ID format | `real-<externalId>` | `demo` |
| Data producer | `RealMatchPoller` → `CricketProviderRouter` | `MatchSimulatorService` (`SeededMatchScript`, 2.5 s) |
| Persisted events | `real_match_snapshots` (content-hash deduped) | `balls` (unique `(match_id, seq)`) |
| WS event frame | `type: "score_update"` | `type: "ball"` |
| Scoring / predictions | Disabled (`409 REAL_BBB_UNAVAILABLE` when `bbbEnabled: false`) | Full `ScoringEngine` + `10/3/0` predictions |
| Admin simulate | Blocked (`400 REAL_MATCH_PROTECTED`) | Allowed (`1–24` balls) |
| Frontend route & masthead | `/match/real-<externalId>/:tab` (`VERIFIED FEED`) | `/match/demo/:tab` (`SIMULATED DEMO`; hidden from homepage masthead) |

**Non-negotiable invariant:** missing upstream cricket data is surfaced as unavailable/stale — never filled in with simulated deliveries, fabricated extras, or invented player statistics.

---

## 4. Real-Time Delivery & Gap-Free Reconnect Protocol

Krikbuzz Live uses **native Spring WebSockets** (`TextWebSocketHandler`, no STOMP or SockJS) at `WS /ws?matchId=<id>&since=<seq>`.

### Synchronized Replay-Then-Live Protocol
To eliminate the classic race condition where a delivery commits between DB replay and live subscription (causing a missed ball) or broadcasts twice (causing duplicates):

```mermaid
sequenceDiagram
    participant C as Client (useMatchSocket)
    participant H as WebSocketHub
    participant DB as PostgreSQL

    C->>H: Connect /ws?matchId=demo&since=42
    H->>H: Register session in BUFFERING mode
    H->>DB: Query events with seq > 42 (ascending)
    DB-->>H: Balls 43..48
    H-->>C: Send replay frames 43..48
    Note over H: Any live ball 49 arriving mid-replay is queued in session buffer
    H->>H: Drain buffer (drop seq <= 48, send 49)
    H->>H: Switch session to LIVE mode
    H-->>C: Push live ball 50 (pre-serialized once)
```

### Delivery & Client Stability Guarantees
- **Commit-before-broadcast:** Balls (`MatchSimulatorService`), real snapshots (`RealMatchPersistenceService`), and chat messages (`ChatService`) publish to `RealtimePublisher` **only after** the database transaction commits (`TransactionSynchronization.afterCommit`).
- **Pre-serialized broadcast:** Each event is serialized to JSON **once** per tick and fanned out through bounded per-session `ConcurrentWebSocketSessionDecorator` queues (5 s send timeout, 256 KB buffer limit) so one slow mobile client cannot stall the room.
- **Client replay batching (`useMatchSocket.ts`):** Historical replay frames (age > 5 s) are buffered in an `80 ms` window and committed to Zustand via a single `ingestBalls(batch)` call. Together with decoupling `scorecard`/`summaries` TanStack Query keys from raw `lastSeq` (throttling scorecard refresh to `1.8 s`), this eliminated a `499`-request-in-`2 s` startup storm on `/api/matches/demo/summaries` (now `1` request).
- **Gap recovery:** If a client ever observes `ball.seq > lastSeq + 1`, it triggers a deduplicated REST backfill (`GET /api/matches/:id/balls?since=<lastSeq>`).
- **Real-match snapshot merging (`realSnapshotMerge.ts`):** Normalizes snake_case REST snapshots and camelCase WebSocket `score_update` frames by `seq`, selects whichever source (detail vs. newest snapshot) has the strictly newer `fetchedAt` timestamp for scores, status, `CRR`/`TGT`/`RRR`, and `Updated`, and marks live matches `STALE` after 15 minutes while preserving last-known-good scores.

---

## 5. Multi-Provider Free-Tier Architecture

`CricketProviderRouter` routes requests strictly by declared `ProviderCapability` flags so **paid-only endpoints are never called** and **historical-only sources are never treated as live feeds**.

### Routing & Failover Flow
1. Filter providers where `isConfigured() && capabilities().contains(capability)`.
2. Sort by explicit preference env (`CRICKET_PROVIDER_PRIMARY` / `SECONDARY`), then default `priority()`:
   - **`cricketdata.org` (`priority = 10`):** Primary live provider (`90/day` safety cap) — supplies full wickets, overs, toss, venue, and complete scorecards.
   - **`bigballsdata.com` (`priority = 20`):** Automatic high-quota failover (`950/day` cap, `100/min`) — parses the official unified envelope (`home`, `away`, `kickoff_utc`, `league`, `score`, `logo_url`).
   - **`cricketdatabase.com` (`priority = 40`):** Historical-only (`45/day` cap) for `/api/historical/player/{slug}/stats`.
   - **`cricsheet.org` (`priority = 99`):** `ARCHIVE_ONLY` offline JSON parser for historical datasets.
3. Skip providers in `QUOTA_EXHAUSTED` or `COOLDOWN` when another eligible provider exists.
4. Preserve `lastKnownGoodMatches` (marked `stale: true`) across transient outages or empty responses — never wipe a live scoreboard.

### Provider Health State Machine (`ProviderQuotaManager`)

```mermaid
stateDiagram-v2
    [*] --> UNCONFIGURED: No API key
    [*] --> ARCHIVE_ONLY: Static dataset parser
    [*] --> HEALTHY: Configured & quota available
    HEALTHY --> DEGRADED: Transient error (non-429)
    DEGRADED --> HEALTHY: Next request succeeds
    DEGRADED --> COOLDOWN: Exponential backoff window
    HEALTHY --> COOLDOWN: HTTP 429 (honors Retry-After)
    COOLDOWN --> HEALTHY: Window elapsed & request succeeds
    HEALTHY --> QUOTA_EXHAUSTED: dailyUsed >= dailyLimit
    QUOTA_EXHAUSTED --> HEALTHY: Daily reset rollover
```

### Key Safeguards
- **Atomic shared daily quota:** `provider_quota` table reserves slots via `UPDATE ... SET hits_used = hits_used + 1 WHERE hits_used < ?` before outbound HTTP calls.
- **No per-minute header poisoning:** `BigBallsDataProvider.parseDailyUsedFromHeaders(...)` ignores generic `X-RateLimit-Remaining` headers (which represent the 100/min window) and only syncs daily usage when both `x-ratelimit-limit-day` and `x-ratelimit-remaining-day` are present.
- **Never decrement usage:** `recordSuccess(...)` applies `Math.max` locally and `GREATEST(...)` in SQL so stale provider reports cannot reset consumed quota.
- **Schema-drift protection:** If a provider returns a non-empty JSON array that yields `0` parsed matches, it logs top-level property names (never secrets or bodies) and fails over instead of emitting blank `"vs"` cards.
- **Live & finalized scorecard cache:** `real_match_scorecard_cache` caches live CricketData.org scorecards for `15 min` (`LIVE_DETAIL_CACHE_SECONDS = 900L`, paired with `10 min` client refetch) and finalized scorecards for `7 days`, avoiding repeated ~10-hit calls across instances.

---

## 6. Data Model & Concurrency Invariants

All schema changes are strictly additive Flyway migrations (`V1`–`V5`) running against Neon PostgreSQL.

```mermaid
erDiagram
    USERS ||--o{ PREDICTIONS : places
    USERS ||--o{ CHAT_MESSAGES : sends
    USERS ||--o{ FOLLOWED_MATCHES : follows
    MATCHES ||--o{ GAMES : runs
    MATCHES ||--o{ BALLS : records
    MATCHES ||--o{ REAL_MATCH_SNAPSHOTS : captures
    MATCHES ||--o{ PREDICTIONS : tracks
    MATCHES ||--o{ CHAT_MESSAGES : hosts
    MATCHES ||--o{ FOLLOWED_MATCHES : bookmarked_in
    MATCHES ||--o{ COMMENTARY : annotates
    MATCHES ||--o{ INNINGS_SUMMARIES : summarizes
```

### Concurrency & Correctness Invariants
| Concern | Mechanism |
|---|---|
| Monotonic `seq` per match | Transaction-scoped `pg_advisory_xact_lock` + `UNIQUE (match_id, seq)` |
| Single simulator / poller writer | `LeadershipLock` with fencing token (Redis lease or in-memory singleton) |
| Duplicate prediction prevention | `UNIQUE (match_id, game_no, user_id, innings, over_no)` + advisory lock |
| Prediction lock fairness | Locks on the first legal ball of the target over; settled idempotently on over completion (`10` exact / `3` adjacent / `0` miss) |
| Real-match snapshot idempotency | Content-hash comparison avoids writing redundant `real_match_snapshots` rows |
| Real-match summary hydration | `GET /api/matches` batches `SELECT DISTINCT ON (match_id)` from `real_match_snapshots` (zero N+1, never scans `balls` for `source = 'REAL'`) |
| Async commentary persistence | `@Transactional` on `BallRepository.updateCommentary(...)` avoids `TransactionRequiredException` inside `@Async` |
| Pure scoring verification | `ScoringEngine` handles wides, no-balls, byes, leg-byes, penalties, free hits, strike rotation, run-outs, and innings rollover with zero DB/Spring coupling |

---

## 7. AI Intelligence & Grounding Pipeline

Gemini runs **exclusively server-side and asynchronously** — never blocking the live ball broadcast path.

1. **Instant baseline:** Every ball receives a synchronous deterministic line from `AiGuards.templateCommentary(ball)` (`< 1 ms`).
2. **Batched async enrichment (`AiOrchestrator`):** `@Async` groups up to `GEMINI_COMMENTARY_BATCH_SIZE` balls (default `20`), checks an L1/DB ball-hash cache first, and generates EN/HI/TE commentary in one batch call.
3. **Model failover (`GeminiAiService`):** Calls `smart` (`gemini-3.8-flash`) with automatic failover to `fast` (`gemini-3.5-flash-lite`) on `429` / `503` / timeout, guarded by a circuit breaker and RPM/RPD budgets.
4. **Fact-grounding guard (`AiGuards`):** Every AI commentary line, innings summary (3 highlights), and **Ask the Match** answer is validated against computed DB/scorecard facts (`MatchFactsService`) for allowed player names and numbers. Failed checks fall back cleanly to deterministic templates; unsupported questions (e.g., ball-by-ball queries on non-BBB real matches) are declined honestly.
5. **Chat moderation:** Synchronous `LocalModerationFilter` (EN/HI/TE profanity/spam/harassment) + bounded `1500 ms` Gemini moderation check; abusive input returns `422`.

---

## 8. Security & Access Control

- **Stateless JWT + BCrypt (cost 10):** `JwtAuthenticationFilter` parses `Authorization: Bearer <token>` and populates `ROLE_FAN` or `ROLE_ADMIN`. Signup always ignores any client-supplied `role`.
- **Route matrix (`SecurityConfig.java`):**
  - Public read-only: `GET` & `HEAD /api/health`, `/api/live-cricket/**`, `/api/providers/health`, `/api/historical/**`, `/api/users/*/profile`, match read endpoints, `/ws/**`, `/actuator/health/**`, `/actuator/info`.
  - Authenticated (`FAN` or `ADMIN`): `/api/users/me/**`, `POST` predictions/chat/ask.
  - Admin only (`ROLE_ADMIN`): `POST /api/matches/*/simulate`, `/api/admin/**`, `DELETE /api/matches/*/chat/*`, `/actuator/**`.
  - Default catch-all: `/api/**` requires authentication (`401` JSON `{"error":{"code":"UNAUTHORIZED",...}}`).
- **Why `HEAD /api/health` is explicitly permitted:** Uptime monitors such as UptimeRobot probe with `HEAD`; Spring MVC routes `HEAD` to `@GetMapping("/api/health")` (Tomcat strips the body on the wire), so permitting `HttpMethod.HEAD` for `/api/health` only resolves `401` without widening any other endpoint. Verified by `@WebMvcTest` in [HealthSecurityTest.java](backend/src/test/java/com/krikbuzz/auth/HealthSecurityTest.java).
- **HTTP hardening:** Strict CSP, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`, 64 KB form/multipart limits, stack traces disabled, and `LoginThrottleService` against brute-force logins.
- **PWA Service Worker safety (`frontend/public/sw.js` `krikbuzz-live-v12`):** Never caches `/api/` (except offline scorecard fallback) or `/ws`, never intercepts cross-origin assets (Google Fonts / team logos), and falls back to `index.html` only on `req.mode === 'navigate'`.

---

## 9. Production Runtime & 512 MB Memory Budget

Render's free tier enforces a **512 MB hard cgroup limit**. Defaults (`MaxRAMPercentage=75.0` with G1GC and 200 Tomcat threads) exceeded 600 MB RSS and triggered OOMKills.

| Subsystem | Setting | Ceiling / Measured |
|---|---|---|
| Garbage collector | `-XX:+UseSerialGC` | Minimal GC metadata overhead |
| Heap | `-Xms64m -Xmx220m` | `220 MB` max |
| Metaspace | `-XX:MaxMetaspaceSize=128m` | `128 MB` max |
| Code cache | `-XX:ReservedCodeCacheSize=48m` | `48 MB` max |
| Direct byte buffers | `-XX:MaxDirectMemorySize=32m` | `32 MB` max |
| Thread stacks | `-Xss256k`, Tomcat `max: 24`, `min-spare: 4` | `~8 MB` |
| Native allocator | `MALLOC_ARENA_MAX=2` | Prevents musl/native arena bloat |
| DB pool (`prod`) | Hikari `max: 5`, `min-idle: 1` | Lean Neon SSL footprint |
| Tiered compilation | `-XX:+TieredCompilation -XX:TieredStopAtLevel=1` | Faster boot, lower code-cache RAM |
| **Measured local RSS (`prod`)** | Warmed across `/`, `/api/matches`, scorecard, live-cricket, providers | **`316.5 MB`** (~195 MB headroom) |

[docker-entrypoint.sh](docker-entrypoint.sh) auto-normalizes raw `postgresql://` URIs into `jdbc:postgresql://`, strips `channel_binding=require`, auto-appends the `redis` profile when `REDIS_URL` is set, and fails fast in `prod` if `DB_URL` is missing.

---

## 10. Failure Mode Matrix

| Failure | System Response | User-Visible Impact |
|---|---|---|
| Upstream cricket API `429` | `COOLDOWN` honoring `Retry-After`; router fails over to next eligible provider | Seamless switch or last-known-good marked `stale: true` |
| Primary cricket API schema drift | Logs top-level JSON keys, skips blank `"vs"` cards, fails over | Real matches continue rendering from healthy provider |
| Provider unconfigured (`CRICKET_DATABASE_API_KEY` empty) | Returns `503 PROVIDER_UNCONFIGURED` | Honest unavailable notice, zero fabricated stats |
| WebSocket disconnects mid-over | Exponential backoff + jitter, immediate reconnect on `online`/`visibilitychange`, replay from `lastSeq` + REST backfill | `RECONNECTING` / `OFFLINE` pill; zero lost balls |
| Gemini `429` / `503` / timeout | `smart → fast` failover → circuit breaker → deterministic template | Uninterrupted commentary, Ask, and summaries |
| Slow client socket | Bounded per-session queue (`256 KB` / `5 s`) drops only offending session | Room broadcast latency stays unaffected |
| Missing `DB_URL` in `prod` | `docker-entrypoint.sh` exits immediately with clear error | Never silently falls back to localhost |
| Redis unavailable / omitted | Default in-memory implementations behind same interfaces | Single-instance mode stays fully functional |

---

## 11. Key Trade-Offs & Deliberate Decisions

- **Native WebSocket over STOMP/SockJS:** Smaller wire framing, zero protocol bloat, full control over buffering replay-then-live semantics, and exact conformance to the automated contract.
- **Single-origin Docker build over mandatory split hosting:** Zero CORS friction by default on Render; optional Vercel split-origin remains supported cleanly via `VITE_API_BASE_URL` / `VITE_WS_BASE_URL` and `APP_ALLOWED_ORIGINS`.
- **SerialGC + capped Metaspace over G1GC:** Trades peak multi-core throughput (irrelevant on 0.1 vCPU free tier) for deterministic memory ceilings safely under 512 MB.
- **Honest capability gating over synthetic parity:** Real matches never fabricate ball-by-ball deliveries, extras splits, FoW, or over predictions when free APIs omit them.
- **Editorial broadcast UI over template dashboards:** Flat Midnight Navy / Warm Ivory palette, tabular numerals, hairline fixture ledger, and strict separation of `DEMO` vs `REAL` branding.
