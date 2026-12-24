# Krikbuzz Live — Real-Time Cricket Match Centre

A mobile-first real-time cricket match centre featuring **real-world cricket matches** (via CricketData.org) with a dedicated full Match Centre page, an isolated **DEMO** T20 live simulator for continuous ball-by-ball testing, gap-free native WebSocket replay, transactional over predictions, moderated fan chat, Redis multi-instance scaling, and grounded Gemini AI commentary / Q&A / innings summaries.

> **Repository:** [github.com/gvdkreddy/Krikbuzz-Live](https://github.com/gvdkreddy/Krikbuzz-Live)  
> **Deployment Config:** Free-tier Render Blueprint ([render.yaml](render.yaml)) + Neon PostgreSQL + optional Upstash Redis, plus multi-instance [docker-compose.yml](docker-compose.yml) (`postgres`, `redis`, `app-1`, `app-2`, `nginx`).

## Architecture

```mermaid
flowchart LR
    C["Fans & Load Test (Browser / Mobile / WS)"]
    LB["Nginx / Render Edge (HTTPS + WSS)"]
    A1["Spring Boot app-1 (Single Origin + React SPA)"]
    A2["Spring Boot app-2 (Single Origin + React SPA)"]
    PG["PostgreSQL 17 (Flyway V1-V3, Advisory Locks, Shared Quotas)"]
    RD["Redis 7 (Optional: Pub/Sub, Rate Limits, Leader Lock)"]
    CD["CricketData.org API (Real Matches & Scorecards)"]
    GM["Gemini API (Async Commentary, Mod, Ask, Summaries)"]

    C --> LB
    LB --> A1
    LB --> A2
    A1 --> PG
    A2 --> PG
    A1 <--> RD
    A2 <--> RD
    A1 -. "Leader Poller + Shared DB Quota" .-> CD
    A1 -. "Async Only, Fast-Model Failover" .-> GM
    A2 -. "Async Only" .-> GM
```

**Real Match Pipeline (Strict Source Separation):**
`CricketData.org` → `LiveCricketService` (IST conversion, pagination, deduplication, shared DB quota & 7-day finalized scorecard cache) → `RealMatchPersistenceService` (`pg_advisory_xact_lock`, content-hash idempotency, monotonic `real_match_snapshots`) → after-commit `score_update` broadcast → synchronized `WebSocketHub.registerAndReplayFrames` → `RealMatchPage` (`/match/real-<externalId>`).

**Demo Ball Pipeline (Never Mixed into Real Matches):**
`pg_advisory_xact_lock` → assign monotonic `seq` → commit ball + lock/settle predictions → publish (in-memory or Redis pub/sub with DB gap backfill) → single JSON serialization → `ConcurrentWebSocketSessionDecorator` bounded queues.

## Tech Stack

- **Backend:** Java 21, Spring Boot `4.2.1` (Spring Framework 7, Security 7, Jackson 3, Flyway `12.11`, native `TextWebSocketHandler` — no STOMP/SockJS), PostgreSQL 17, Redis 7, `com.google.genai:google-genai` `2.12.0`, Testcontainers `2.0.5`.
- **Frontend:** React 19, TypeScript (strict), Vite 6, Tailwind CSS v4, React Router, TanStack Query, Zustand, Recharts, Vitest, Playwright.
- **PWA:** Network-first Service Worker (`krikbuzz-live-v6`), installable manifest, offline fallback.
- **Deploy:** Single-origin multi-stage `Dockerfile` + `docker-compose.yml` + `render.yaml`.

## Key Features

1. **Real-World Matches & Dedicated Real Match Centre (`/match/real-<externalId>`):**
   - Paginated live, today (IST), upcoming, and completed matches from CricketData.org with IST timestamps and UTC tooltips.
   - Full innings scorecards (batting, bowling incl. `Wd`/`Nb`, derived extras, top batter / best bowler highlights, winner chip, Recharts player charts).
   - Live WebSocket `score_update` replay merged with REST snapshots (`WS Live` indicator), persistent fan chat, and grounded Ask the Match answered strictly from verified snapshots + cached scorecards.
   - Honest provider capability gating: free tier has `bbbEnabled: false`, so no fake deliveries are invented and over-by-over predictions link clearly to the `DEMO` arena.
2. **Real-Time Delivery & Gapless Reconnect:**
   - Native `/ws?matchId=<id>&since=<seq>` with buffering replay-then-live protocol (`registerAndReplay` for `DEMO` balls, `registerAndReplayFrames` for `REAL` snapshots).
   - Client duplicate suppression, gap backfill (demo only), `online`/`visibilitychange` auto-reconnect with jittered exponential backoff, ping/pong heartbeats.
3. **Auth, Roles & Security:**
   - BCrypt password hashing, signed JWT with expiry, `FAN` / `ADMIN` RBAC (signup ignores client `role`), fail-fast production secrets (`application-prod.yml`), CSP & security headers, auto-trusted `RENDER_EXTERNAL_URL` + `APP_ALLOWED_ORIGINS` WebSocket origins.
4. **Predictions & Leaderboard:**
   - Next-over buckets (`0-5`, `6-10`, `11+`), locked under the exact same advisory lock as ball commits, DB unique constraint (409 on duplicate/locked), idempotent `10 / 3 / 0` scoring, tie-break ranking, live leaderboard + signed-in user rank.
5. **Fan Chat & Moderation:**
   - After-commit WebSocket broadcast, `5` attempts per `10s` sliding window (`429` + `Retry-After`), multilingual EN/HI/TE obfuscation filter + Gemini moderation (`422` on abuse, safe fallback on AI outage), admin delete & mute.
6. **Grounded AI (Gemini with Failover):**
   - `GEMINI_FAST_MODEL` (`gemini-3.5-flash-lite`) and `GEMINI_SMART_MODEL` (`gemini-3.8-flash`) with automatic `smart → fast` failover on `503`/`429`/timeout, circuit breaker, RPM/RPD budgets, batched EN/HI/TE commentary, number/entity guard on Ask answers, innings summaries with 3 highlights, and deterministic template fallbacks.

## Quick Start

```bash
cp .env.example .env
# Edit .env with JWT_SECRET, ADMIN_EMAIL, ADMIN_PASSWORD, optional GEMINI_API_KEY & CRICKETDATA_API_KEY
docker compose up --build
```

Open `http://localhost:8080`. Health check: `GET /api/health` → `{"status":"ok"}`.

## Environment Variables

See [.env.example](.env.example). Secrets stay exclusively in `.env` (git-ignored) and are never exposed to the frontend.

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | PostgreSQL connection | local compose values |
| `SPRING_PROFILES_ACTIVE` | `default`, `redis`, or `prod` | `default` |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis connection (`redis` profile) | `localhost:6379` |
| `JWT_SECRET` | HMAC-SHA256 signing key (≥ 32 bytes; required in `prod`) | required in prod |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` / `ADMIN_NAME` | Seeded admin account (keep password private) | unset skips seed |
| `SIMULATOR_ENABLED` / `SIMULATOR_INTERVAL_MS` | Demo match simulator (500–3000 ms) | `true` / `2500` |
| `CRICKETDATA_API_KEY` | Real cricket API key (free tier, 100 hits/day) | empty |
| `CRICKETDATA_CACHE_SECONDS` / `CRICKETDATA_POLL_INTERVAL_MS` | Real-match cache & poll interval | `300` / `300000` |
| `CRICKETDATA_MAX_HITS_PER_DAY` | Shared PostgreSQL daily quota guard | `90` |
| `GEMINI_API_KEY` / `GEMINI_ENABLED` | Google Gen AI server-side key | empty / `true` |
| `GEMINI_FAST_MODEL` / `GEMINI_SMART_MODEL` | Fast & smart model IDs (with `smart → fast` failover) | `gemini-3.5-flash-lite` / `gemini-3.8-flash` |
| `APP_ALLOWED_ORIGINS` | Allowed CORS/WS origins (`RENDER_EXTERNAL_URL` auto-trusted) | `http://localhost:5173` |

## Free-Tier Multi-Provider Cricket Matrix

| Provider | Free Quota | Free Capabilities | Paid-Only Excluded | Status |
|---|---|---|---|---|
| **BigBallsData** (`bigballsdata.com`) | `1,000/day` (`2,000/day` w/ GitHub), `100/min` | Fixtures, live list/score/state, series, team stats, historical results | `/deliveries` (ball-by-ball) & `wss://.../live` (Pro+) | Implemented adapter & router priority 10 (needs free `BIGBALLSDATA_API_KEY`) |
| **CricketData.org** (`cricketdata.org`) | `100 hits/day` (`90` safety cap) | Fixtures, live list/score/state, scorecards, historical results | `match_bbb` (unavailable on free tier) | **Active & verified live** (`25` matches on `2026-12-24 IST`) |
| **Cricket Database** (`cricketdatabase.com`) | `50 calls/day` (current season / 30d) | Historical results, scorecards, player stats, series | Live endpoints (excluded on Free plan) | Implemented adapter for `/api/historical/player/{slug}/stats` (needs free `CRICKET_DATABASE_API_KEY`) |
| **Cricsheet** (`cricsheet.org`) | Unlimited static ZIP/JSON | Historical ball-by-ball & scorecard parser | Not a real-time API (offline only) | Implemented `ARCHIVE_ONLY` JSON parser (never shown as live) |

Observe live quota and health without exposing secrets at `GET /api/providers/health` (public) and `GET /api/admin/providers` (admin Console → **Cricket Data Providers**).

## Testing & Verified Local Results (2026-12-24)

```bash
# Backend unit + concurrency tests
cd backend && ./mvnw test -B

# Full backend verification incl. Failsafe ApiContractIT (requires Docker)
cd backend && ./mvnw verify -B

# Frontend unit tests + strict TypeScript + production build
cd frontend && npm run test && npm run build

# 50-client native WebSocket load test with forced reconnects
node load-test/load-test.mjs http://localhost:8080 50 15
```

| Verification | Result |
|---|---|
| Backend `./mvnw test -B` | **29/29 PASS** (scoring, predictions, moderation, rate limiter, AI guards, IST/real cricket normalization, multi-provider capability router/quota/429 cooldown/BigBallsData/CricketDatabase/Cricsheet parsers, WS concurrent replay for balls & real frames) |
| Frontend `npm run test && npm run build` | **4/4 Vitest PASS**, strict `tsc -b` + Vite build PASS |
| 50-client WS load test (`15s`, 10 forced reconnects) | **PASS** — `60` connections, `300` balls delivered, **`0` gaps, `0` duplicates, `0` order violations**, latency **`min 3 ms · p50 5 ms · p95 8 ms · p99 9 ms · max 9 ms`** |
| Live API & RBAC verification | `/api/health` `200`, signup role-escalation blocked (`FAN`), fan simulate `403`, admin real-match simulate `400 REAL_MATCH_PROTECTED`, real predict `409 REAL_BBB_UNAVAILABLE`, chat abuse `422`, chat rate limit `429`, grounded real Ask (`Daniel Sams 52 off 37`), off-topic refusal, demo scorecard reconciliation exact (`186+9=195`, `96+5=101`) |
| Live Real WS Replay | `WS /ws?matchId=real-...&since=0` replayed `score_update` (`scores` array, `crr`, `target`, `status`) before `presence`, plus synchronized `pong` |

## Rubric Feature Checklist

| Area | Points | Status |
|---|---|---|
| Real-time delivery | 20 | Implemented, concurrency-tested, & verified with 50-client load test (`p95 = 8 ms`) |
| AI functionality | 18 | Implemented, unit-tested, live-verified on real scorecard & demo refusal, with `smart → fast` failover |
| Predictions | 15 | Implemented, advisory-locked, DB unique-constrained, unit-tested, honestly gated on real `bbbEnabled: false` |
| Engineering quality | 15 | Single-origin build, Flyway V1–V3, Docker/Compose/Render Blueprint, CI, Failsafe `*IT.java`, docs |
| Live feed & data model | 12 | Real CricketData.org feed + full dedicated Real Match Centre + reconciled demo scorecard |
| Auth & roles | 10 | BCrypt, JWT, RBAC verified live, fail-fast `prod` profile |
| Chat & moderation | 10 | After-commit broadcast, `5/10s` sliding window, EN/HI/TE + Gemini mod (`422` & `429` verified live) |

## Documentation

- [docs/API.md](docs/API.md) — Locked REST & WebSocket contract
- [docs/DECISIONS.md](docs/DECISIONS.md) — Architecture & design choices
- [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) — 3-minute judge walkthrough
- [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) — Free-tier deployment guide (Render + Neon)

## Known Limitations (Honest Disclosure)

- **CricketData.org free tier:** `bbbEnabled: false` (no delivery-level ball-by-ball API), `extras`/`totals` return empty `{}` (extras derived strictly as `totalRuns - sum(batting.runs)` with bowler `wd`/`nb` sums), fall of wickets is unavailable, uncached `match_scorecard` costs ~10 of `100` daily hits (mitigated with 7-day PostgreSQL caching for finalized matches), and some smaller league fixtures return `Scorecard not found`.
- **Local environment gaps:** Docker and Playwright's Chromium binary are not installed locally, so `ApiContractIT` (Testcontainers), `docker compose up` (2-instance Redis mode), and automated Playwright browser E2E must be run in CI or a Docker-enabled host.
- **Web Push VAPID:** Push notifications are not enabled by default until VAPID keys are generated and configured.
- **Public live URL:** Needs final Render + Neon environment variable provisioning before submission (see [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md)).
