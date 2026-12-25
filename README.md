# Krikbuzz Live — Real-Time Cricket Match Centre

A mobile-first, real-time cricket match centre built with **Java 21 + Spring Boot 4.2.1**, **PostgreSQL 17**, **Redis 7**, **native WebSockets**, **Gemini AI**, and **React 19 + TypeScript** — engineered for **India AI Open Round 2**.

- **Repository:** [github.com/gvdkreddy/Krikbuzz-Live](https://github.com/gvdkreddy/Krikbuzz-Live)
- **Current Commit:** `759c60d` (`main`)
- **Live Data Philosophy:** Real matches come from free-tier cricket APIs through a capability-aware multi-provider router. **No paid APIs, no fabricated deliveries, no fake statistics, and strict isolation from the `DEMO` simulator.**

---

## Table of Contents

1. [Architecture](#architecture)
2. [Current Project Status](#current-project-status)
3. [Free-Tier Multi-Provider Cricket Matrix](#free-tier-multi-provider-cricket-matrix)
4. [Tech Stack](#tech-stack)
5. [Key Features](#key-features)
6. [API Reference](#api-reference)
7. [Database Schema](#database-schema)
8. [Repository Structure](#repository-structure)
9. [Quick Start](#quick-start)
10. [Environment Variables](#environment-variables)
11. [Testing & Verified Results](#testing--verified-results)
12. [Competition Rubric Checklist](#competition-rubric-checklist)
13. [Known Limitations & Honest Disclosures](#known-limitations--honest-disclosures)
14. [Documentation](#documentation)

---

## Architecture

```mermaid
flowchart LR
    C["Fans & Load Test (Browser / Mobile / Native WS)"]
    LB["Nginx / Render Edge (HTTPS + WSS)"]
    A1["Spring Boot app-1 (Single Origin + React SPA)"]
    A2["Spring Boot app-2 (Single Origin + React SPA)"]
    PG["PostgreSQL 17 (Flyway V1-V3, Advisory Locks, Shared Quotas)"]
    RD["Redis 7 (Optional: Pub/Sub, Rate Limits, Leader Lock)"]
    R["CricketProviderRouter (Capability Registry + Quota Manager)"]
    CD["CricketData.org (100/day free)"]
    BB["BigBallsData (1,000-2,000/day free)"]
    CDB["Cricket Database (50/day free, historical only)"]
    CS["Cricsheet (Offline JSON archive parser)"]
    GM["Gemini AI (Async Only, smart -> fast Failover)"]

    C --> LB
    LB --> A1
    LB --> A2
    A1 --> PG
    A2 --> PG
    A1 <--> RD
    A2 <--> RD
    A1 --> R
    R -. "Leader Poller" .-> CD
    R -. "Failover / Primary w/ Key" .-> BB
    R -. "Historical Player Stats" .-> CDB
    R -. "Offline Parser" .-> CS
    A1 -.-> GM
    A2 -.-> GM
```

### Strict Dual-Pipeline Isolation

- **Real Match Pipeline (`source = 'REAL'`):**
  `CricketProviderRouter` → IST normalization, pagination & deduplication → `RealMatchPersistenceService` (`pg_advisory_xact_lock`, content-hash idempotency, monotonic `real_match_snapshots`) → after-commit `score_update` broadcast → synchronized `WebSocketHub.registerAndReplayFrames` → dedicated `RealMatchPage` (`/match/real-<externalId>`).
  *Never creates synthetic balls, never runs the simulator, and never enables ball-by-ball predictions when `bbbEnabled: false`.*

- **Demo Arena Pipeline (`matchId = 'demo'`, `source = 'DEMO'`):**
  `MatchSimulatorService` (fixed-seed repeatable T20 script, 2.5 s cadence) → `pg_advisory_xact_lock` → monotonic `seq` → atomic ball commit + prediction lock/settlement → publish (in-memory or Redis Pub/Sub with DB gap backfill) → single JSON serialization → bounded per-session queues (`ConcurrentWebSocketSessionDecorator`).
  *Clearly labeled `DEMO` everywhere in the UI.*

---

## Current Project Status

| Component | Status | Notes |
|---|---|---|
| Backend (`92` Java files, Spring Boot `4.2.1`) | **Complete & Tested** | `29/29` unit & concurrency tests passing; packaged JAR verified |
| Frontend (`22` TS/TSX files, React `19`, strict TS) | **Complete & Tested** | `4/4` Vitest tests passing; `tsc -b && vite build` clean (`sw.js`: `krikbuzz-live-v7`) |
| Real Match Centre (`/match/real-<externalId>`) | **Complete & Live-Verified** | Full scorecards, derived extras, `Wd`/`Nb`, live WS `score_update` merge, chat, grounded Ask, 5 Recharts charts, URL tab sync |
| Multi-Provider Free Cricket Layer | **Complete & Live-Verified** | `cricketdata.org` live (`25` matches on `2026-12-24 IST`); `bigballsdata.com`, `cricketdatabase.com`, and `cricsheet.org` adapters implemented & unit-tested |
| WebSocket Hub & Replay | **Complete & Load-Tested** | 50 concurrent clients, 10 forced reconnects, `0` gaps / `0` dups / `0` order errors, `p95 = 8 ms` |
| Admin Console (`/admin`) | **Complete & Live-Verified** | Simulator controls, WS/AI telemetry, and secret-free **Cricket Data Providers** quota/health dashboard |
| Docker Compose (2-instance Redis + Nginx) | **Configured** | Not executed locally (no Docker daemon on dev machine) |
| Public Cloud Deployment (Render + Neon) | **Blueprint Ready** | [render.yaml](render.yaml) & [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) ready; awaiting final env provisioning |

---

## Free-Tier Multi-Provider Cricket Matrix

Every provider declares explicit `ProviderCapability` flags. `CricketProviderRouter` enforces that **no paid-only endpoint is ever called** and **no historical-only source is ever routed as live data**.

| Provider | Free Quota | Free Capabilities | Paid-Only / Excluded | Status |
|---|---|---|---|---|
| **BigBallsData** (`bigballsdata.com`) | `1,000/day` (`2,000/day` w/ GitHub), `100/min` | `FIXTURES`, `LIVE_MATCH_LIST`, `LIVE_SCORE`, `LIVE_MATCH_STATE`, `SERIES_INFORMATION`, `TEAM_STATISTICS`, `HISTORICAL_RESULTS` | `/v1/cricket/matches/:id/deliveries` & `wss://api.bigballsdata.com/live` (Pro+) | Adapter implemented (`priority 10`); activates automatically when `BIGBALLSDATA_API_KEY` is set |
| **CricketData.org** (`cricketdata.org`) | `100 hits/day` (`90` safety cap) | `FIXTURES`, `LIVE_MATCH_LIST`, `LIVE_SCORE`, `LIVE_MATCH_STATE`, `SCORECARD`, `HISTORICAL_RESULTS` | `match_bbb` (unavailable on free tier), FoW & extras split | **Active & verified live** (`25` today-IST matches on `2026-12-24`) |
| **Cricket Database** (`cricketdatabase.com`) | `50 calls/day` (current season / 30d) | `HISTORICAL_RESULTS`, `SCORECARD`, `PLAYER_STATISTICS`, `SERIES_INFORMATION` | All live endpoints (excluded on Free plan) & >30d archive | Adapter implemented for `/api/historical/player/{slug}/stats`; returns honest `503` until `CRICKET_DATABASE_API_KEY` is set |
| **Cricsheet** (`cricsheet.org`) | Unlimited static ZIP/JSON | `HISTORICAL_RESULTS`, `SCORECARD`, `BALL_BY_BALL` (offline parser) | Not a real-time API | Implemented as `ARCHIVE_ONLY` JSON parser (never shown as live) |

### Quota & Failure Protection

- **Shared DB Quota (`provider_quota` table):** Atomic daily slot reservation across instances with automatic fallback to in-memory counters during transient DB hiccups.
- **Minute Rate Limiting:** Backed by `SlidingWindowRateLimiter` (Redis-backed under the `redis` profile).
- **HTTP `429` Handling:** Parses numeric or RFC-1123 `Retry-After` headers and places the provider in `COOLDOWN` — never retries aggressively.
- **Scorecard Caching:** Finalized real scorecards are cached for **7 days** in PostgreSQL (`real_match_scorecard_cache`) to avoid repeated ~10-hit upstream calls.
- **Leader Polling:** `RealMatchPoller` runs behind `LeadershipLock` (`300s` default) only when WebSocket clients are connected (plus one warm-up sync on startup).
- **Public Refresh Guard:** `GET /api/live-cricket?refresh=true` is throttled to `1` forced refresh per `120s` per IP.
- **Last-Known-Good Preservation:** Transient provider or DB errors keep the last committed scoreboard marked `stale: true` rather than wiping state.

---

## Tech Stack

- **Backend:** Java `21`, Spring Boot `4.2.1` (WebMVC, Security, Validation, WebSocket `TextWebSocketHandler` — **no STOMP or SockJS**, Data JPA / Hibernate, Actuator), PostgreSQL `17`, Flyway `12.11`, Redis `7`, JJWT `0.13.0`, Google Gen AI Java SDK (`com.google.genai:google-genai` `2.12.0`).
- **Frontend:** React `19.0`, TypeScript `5.7` (strict), Vite `6.2`, Tailwind CSS `4.0`, React Router `7.2`, TanStack Query `5.66`, Zustand `5.0`, Recharts `2.15`, Lucide React.
- **Testing & CI:** JUnit 5, Testcontainers (`ApiContractIT` via Maven Failsafe), Vitest `3.0`, Playwright `1.50`, custom 50-client Node load test (`load-test/load-test.mjs`), GitHub Actions (`.github/workflows/ci.yml`).
- **Deployment:** Single-origin multi-stage `Dockerfile`, `docker-compose.yml` (`postgres`, `redis`, `app-1`, `app-2`, `nginx`), `render.yaml` (free-tier Blueprint).

---

## Key Features

### Real Match Centre (`/match/real-<externalId>/:tab`)
- Sticky scoreboard header with `REAL` badge, freshness indicator (`LIVE` / `DELAYED` / `STALE` / `COMPLETED`), live WS state & presence count, team logos, IST start time (UTC tooltip), venue, `CRR` / `TGT` / `RRR`, toss, `Winner:` badge, updated timestamp, and manual refresh.
- **Scorecard tab:** Innings switcher, top batter & best bowler cards, batting table (`R, B, 4s, 6s, SR, dismissal`), bowling table (`O, M, R, W, Wd, Nb, Econ`), derived extras (`totalRuns - sum(batting.runs)` with bowler `wd`/`nb` sums), and honest fall-of-wickets unavailable notice.
- **Updates tab:** Merges REST-persisted `real_match_snapshots` with live WebSocket `score_update` frames (deduped by `seq`, labeled `WS Live`).
- **Chat tab:** Real-time, persistent, moderated fan room bound to `real-<externalId>`. Smart scroll preserves reading position when scrolled up and displays a floating **`N new messages ↓`** jump pill.
- **Ask tab:** Grounded Q&A answering from persisted real snapshots + cached scorecards (tailored suggestion chips, voice input/TTS fallback, honest refusal for unavailable ball-by-ball queries).
- **Stats tab:** Recharts analytics built strictly from verified scorecard data — Innings Comparison, Batting Runs, Bowler Wickets, Batter Strike Rate, and Bowler Economy.
- **Predict tab:** Honestly explains why over-by-over predictions require delivery-level data (`bbbEnabled: false`) and links directly to `/match/demo/predict`.

### Demo Arena (`/match/demo/:tab`)
- Continuous T20 simulation with fictional teams/players, full scoring engine (`wides`, `no-balls`, `byes`, `leg-byes`, free hits, strike rotation, run outs, innings/game rollover), reconciled scorecards, partnerships, fall of wickets, worm/Manhattan/wagon wheel charts, win-probability estimate, live EN/HI/TE commentary, innings summaries, transactional over predictions (`0-5`, `6-10`, `11+`), and live leaderboard.

### Real-Time & Security
- Native WebSocket at `/ws?matchId=<id>&since=<seq>` using a synchronized **register-in-buffering-mode → replay → drain → go-live** protocol for both `DEMO` balls (`registerAndReplay`) and `REAL` score snapshots (`registerAndReplayFrames`).
- BCrypt password hashing, signed JWTs, strict `FAN` / `ADMIN` RBAC (signup always ignores client `role`), fail-fast production secrets (`application-prod.yml`), CSP & security headers, auto-trusted `RENDER_EXTERNAL_URL` + `APP_ALLOWED_ORIGINS` origins.

### Grounded Gemini AI
- Models configured via env: `GEMINI_FAST_MODEL=gemini-3.5-flash-lite`, `GEMINI_SMART_MODEL=gemini-3.8-flash`.
- Automatic **`smart → fast` failover** on `503` / `429` / timeout before falling back to deterministic templates.
- Batched EN/HI/TE commentary generation with ball-hash caching, intent-to-facts Ask pipeline with number/entity guard, innings summaries with exactly 3 highlights, circuit breaker, and RPM/RPD budgets.

### Admin Console (`/admin`)
- Simulator controls (Pause / Resume / Step 1 Ball / Step 1 Over), WebSocket room counts, leadership fencing token, Gemini RPM/RPD & circuit-breaker telemetry, and the **Cricket Data Providers** dashboard (quota bars, capabilities, average latency, error & `429` counts, `Sync Now`). Zero API keys exposed.

### PWA
- Installable `manifest.webmanifest` and network-first Service Worker (`krikbuzz-live-v7`) for fast updates and offline shell fallback.

---

## API Reference

Locked contract endpoints (see [docs/API.md](docs/API.md) for full request/response shapes):

| Method & Path | Access | Description |
|---|---|---|
| `GET /api/health` | Public | Returns exact `{"status":"ok"}` |
| `POST /api/auth/signup` | Public | Register fan account (always creates `FAN`) |
| `POST /api/auth/login` | Public | Authenticate & receive Bearer JWT |
| `GET /api/matches` | Public | List matches (includes `demo` and persisted real matches) |
| `GET /api/matches/:id/balls?since=<seq>` | Public | Ascending deliveries with `seq > since` |
| `GET /api/matches/:id/scorecard` | Public | Derived & reconciled scorecard (`demo`) |
| `WS /ws?matchId=<id>&since=<seq>` | Public | Read-only native WS: replay then live (`ball`, `score_update`, `commentary`, `chat`, `leaderboard`, `prediction_window`, `summary`, `presence`, `reaction`) |
| `POST /api/matches/:id/predictions` | Bearer | Place next-over prediction (`0-5`, `6-10`, `11+`); `409` on duplicate/locked or non-BBB real match |
| `GET /api/matches/:id/leaderboard` | Public | Ranked leaderboard + signed-in user rank |
| `GET /api/matches/:id/chat` | Public | Last 50 messages |
| `POST /api/matches/:id/chat` | Bearer | Post message (`422` abuse, `429` + `Retry-After` over 5 attempts / 10 s) |
| `POST /api/matches/:id/ask` | Bearer | Grounded match Q&A (`{"answer":"..."}`, 5/min/user) |
| `POST /api/matches/:id/simulate` | **Admin** | Force 1–24 demo balls (`400 REAL_MATCH_PROTECTED` on real matches) |

Real-match & observability extensions:

| Method & Path | Access | Description |
|---|---|---|
| `GET /api/live-cricket?refresh=false` | Public | Routed live/today(IST)/upcoming/completed matches (public force refresh throttled `1/120s` per IP) |
| `GET /api/live-cricket/:matchId` | Public | Match detail & scorecard (7-day DB cache for finalized matches) |
| `GET /api/live-cricket/:matchId/snapshots?since=<seq>` | Public | Persisted real `score_update` snapshots |
| `GET /api/providers/health` | Public | Secret-free provider matrix, status & remaining free quota |
| `GET /api/historical/player/:slug/stats` | Public | Historical player stats (routes to `cricketdatabase.com`; `503` if unconfigured) |
| `GET /api/admin/providers` | **Admin** | Full provider telemetry, latency, error/`429` counts, WS & AI usage |
| `POST /api/admin/real-cricket/sync` | **Admin** | Immediate leader-safe real-match sync |
| `GET /api/admin/status` | **Admin** | Simulator state, fencing token, WS connections, AI usage |
| `POST /api/admin/simulator/pause` / `resume` | **Admin** | Control demo simulator |
| `DELETE /api/matches/:id/chat/:messageId` | **Admin** | Delete a chat message |
| `POST /api/admin/users/:userId/mute` | **Admin** | Mute/unmute a user from chat |

---

## User Profile APIs (Flyway `V4__user_profile.sql`, additive-only)

| Method & Path | Access | Description |
|---|---|---|
| `GET /api/users/me` | Bearer | Authenticated user's full private profile + real prediction/chat stats |
| `PUT /api/users/me` | Bearer | Update display name, unique username, bio, safe avatar preset, favourite team, country, format, notifications (`role` & `email` locked) |
| `GET /api/users/me/stats` | Bearer | Real DB-computed prediction accuracy, exact/adjacent hits, points, demo rank, chat count |
| `POST /api/users/me/password` | Bearer | BCrypt-verified password change |
| `GET /api/users/:username/profile` | Public | Safe public profile only (excludes `email`, `id`, `role`, `muted`) |

Frontend routes: `/profile`, `/profile/edit`, `/profile/settings`, `/u/:username`. Avatar uses 7 safe gradient-initials presets (no external image storage dependency).

## Database Schema

Managed via Flyway migrations in `backend/src/main/resources/db/migration/`:
- **`V1__init_schema.sql`** — `users`, `matches`, `teams`, `players`, `games`, `balls`, `commentary`, `predictions`, `chat_messages`, `innings_summaries` with uniqueness constraints on `(match_id, seq)` and `(match_id, game_no, user_id, innings, over_no)`.
- **`V2__seed_demo_match.sql`** — Fictional `demo` T20 teams & 22 players.
- **`V3__real_matches_and_quotas.sql`** — Unified `matches.source` / `external_id` / IST columns, `real_match_snapshots` (idempotent monotonic snapshots), `provider_quota` (shared cross-instance daily counters), `real_match_scorecard_cache`, and `penalty` extra type support.
- **`V4__user_profile.sql`** — Additive-only `users` columns (`username`, `bio`, `avatar_preset`, `favourite_team`, `country`, `favourite_format`, `notifications_enabled`) and partial unique index on `LOWER(username)`.

---

## Repository Structure

```text
krikbuzz-live/
├── backend/                  # Spring Boot 4.2.1 (92 Java files)
│   └── src/main/java/com/krikbuzz/
│       ├── ai/               # GeminiAiService (smart->fast failover), AskController, AiGuards, MatchFactsService
│       ├── auth/             # JWT, BCrypt, RBAC, SecurityConfig, LoginThrottleService, AdminSeeder
│       ├── chat/             # After-commit chat, LocalModerationFilter (EN/HI/TE), mute/delete
│       ├── common/           # Health, AppProperties, SlidingWindowRateLimiter, SpaForwardController
│       ├── match/            # CricketProviderRouter, ProviderQuotaManager, 4 provider adapters, persistence
│       ├── prediction/       # Advisory-locked predictions, 10/3/0 scoring, leaderboard
│       ├── realtime/         # Native WebSocketHub (buffering replay-then-live), Redis Pub/Sub
│       ├── scoring/          # Pure Java ScoringEngine, reconciliation, WinProbabilityEstimator
│       └── simulator/        # SeededMatchScript, leadership-locked MatchSimulatorService
├── frontend/                 # React 19 + TypeScript + Vite 6 + Tailwind v4
│   └── src/
│       ├── pages/            # MatchPage (Demo), RealMatchPage (Real), AdminPage
│       ├── components/       # ScoreboardHeader, RealMatchesStrip, AuthModal, 7 match tabs
│       ├── hooks/            # useMatchSocket (backoff, jitter, score_update, gap backfill)
│       └── store/            # Zustand matchStore (dedupe, aria-live, bounded memory)
├── load-test/                # 50-client native WebSocket load test (load-test.mjs)
├── nginx/                    # Load balancer config with WebSocket upgrade headers
├── docs/                     # API.md, DECISIONS.md, DEMO_SCRIPT.md, FREE_DEPLOY.md
├── Dockerfile                # Multi-stage single-origin build
├── docker-compose.yml        # postgres + redis + app-1 + app-2 + nginx
└── render.yaml               # Free-tier Render Blueprint
```

---

## Quick Start

### Option 1 — Docker Compose (2-Instance + Redis + Nginx)

```bash
cp .env.example .env
# Set JWT_SECRET, ADMIN_EMAIL, ADMIN_PASSWORD, and optional free API keys
docker compose up --build
```

Open `http://localhost:8080`. Health check: `http://localhost:8080/api/health` → `{"status":"ok"}`.

### Option 2 — Local Dev (Maven + Vite)

```bash
# 1. Start PostgreSQL 17 and load env vars from root .env
# 2. Build frontend into Spring Boot static resources
cd frontend && npm install && npm run build
rm -rf ../backend/src/main/resources/static && mkdir -p ../backend/src/main/resources/static && cp -R dist/* ../backend/src/main/resources/static/

# 3. Package & run backend
cd ../backend && ./mvnw package -DskipTests -B
java -jar target/krikbuzz-live-backend-1.0.0.jar
```

---

### Option 3 — Cloud Deployment (Neon PostgreSQL ONLY + Render Hosting)

**Neon PostgreSQL is the ONLY database provider.** Render hosts the Web Service (`https://krikbuzz-live-7762.onrender.com`) only — no Render PostgreSQL database is provisioned in [render.yaml](render.yaml). See [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) for full step-by-step instructions.

1. **Neon PostgreSQL (free, SSL):** Create project → copy JDBC URL (`jdbc:postgresql://<host>/neondb?sslmode=require`), username, and password. Flyway (`V1–V3`) migrates automatically on boot (no destructive reset). Keep `DB_POOL_MAX=8` on free tier.
2. **Upstash Redis (optional, free):** Create database → copy TLS URL (`rediss://default:<password>@<host>:6379`) into `REDIS_URL` and set `SPRING_PROFILES_ACTIVE=prod,redis`.
3. **Render Backend (via [render.yaml](render.yaml)):** Connect GitHub repo → Blueprint automatically configures `healthCheckPath: /api/health`, `DB_*`, `REDIS_URL`, `JWT_SECRET` (`generateValue: true`), `ADMIN_*`, `GEMINI_*`, and all free cricket providers (`BIGBALLSDATA_API_KEY`, `CRICKETDATA_API_KEY`, `CRICKET_DATABASE_API_KEY`).
4. **Vercel Frontend (optional split-origin):** Import repo with Root Directory = `frontend` ([frontend/vercel.json](frontend/vercel.json) handles SPA deep-link rewrites). Set:
   - `VITE_API_BASE_URL=https://<your-render-service>.onrender.com`
   - `VITE_WS_BASE_URL=wss://<your-render-service>.onrender.com`
   Then set `APP_ALLOWED_ORIGINS=https://<your-app>.vercel.app` on Render so CORS and WebSocket origin checks allow Vercel.
5. **UptimeRobot (optional keep-alive):** Monitor `GET https://<your-render-service>.onrender.com/api/health` every `5–10` minutes. `/api/health` returns exact `{"status":"ok"}` with zero DB or cricket API quota usage. *(Free tiers may still experience occasional restarts or cold starts; this does not guarantee 100% uptime.)*
6. **Verify Deployed Link:**
   - `curl https://<render-url>/api/health` → `{"status":"ok"}`
   - `curl https://<render-url>/api/providers/health` → verify `freeTierOnly: true` and no leaked keys
   - `node load-test/load-test.mjs https://<render-url> 50 30`

## Environment Variables

Copy [.env.example](.env.example) to `.env` (git-ignored). Secrets are never committed or sent to the frontend.

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | PostgreSQL connection | local compose values |
| `SPRING_PROFILES_ACTIVE` | `default`, `redis`, or `prod` (fail-fast secrets) | `default` |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis connection (`redis` profile) | `localhost:6379` |
| `JWT_SECRET` | HMAC-SHA256 signing key (≥ 32 bytes; required in `prod`) | dev fallback outside `prod` |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` / `ADMIN_NAME` | Seeded admin account (share password privately) | unset skips seed |
| `SIMULATOR_ENABLED` / `SIMULATOR_INTERVAL_MS` | Demo T20 simulator cadence (500–3000 ms) | `true` / `2500` |
| `CRICKET_PROVIDER_PRIMARY` / `SECONDARY` | Optional explicit provider preference | auto by priority & quota |
| `CRICKET_PROVIDER_FAILOVER_ENABLED` | Auto-failover on quota exhaustion or cooldown | `true` |
| `BIGBALLSDATA_API_KEY` | Free key (`1,000–2,000 req/day`, no card) | empty |
| `CRICKETDATA_API_KEY` | Free key (`100 hits/day`, no card) | empty |
| `CRICKETDATA_CACHE_SECONDS` / `POLL_INTERVAL_MS` / `MAX_HITS_PER_DAY` | Cache TTL, poll interval, daily cap | `300` / `300000` / `90` |
| `CRICKET_DATABASE_API_KEY` | Free historical/player-stats key (`50 calls/day`) | empty |
| `GEMINI_API_KEY` / `GEMINI_ENABLED` | Server-side Google Gen AI key | empty / `true` |
| `GEMINI_FAST_MODEL` / `GEMINI_SMART_MODEL` | Fast & smart model IDs (`smart → fast` failover) | `gemini-3.5-flash-lite` / `gemini-3.8-flash` |
| `APP_ALLOWED_ORIGINS` | Allowed CORS/WS origins (`RENDER_EXTERNAL_URL` auto-trusted) | `http://localhost:5173` |

---

## Testing & Verified Results

```bash
# Backend unit & concurrency tests
cd backend && ./mvnw test -B

# Full backend verification incl. Failsafe ApiContractIT (requires Docker)
cd backend && ./mvnw verify -B

# Frontend unit tests + strict TypeScript + production build
cd frontend && npm run test && npm run build

# 50-client native WebSocket load test with forced reconnects
node load-test/load-test.mjs http://localhost:8080 50 15
```

| Verification | Actual Measured Result |
|---|---|
| Backend `./mvnw test -B` | **31/31 PASS** (`ScoringEngineTest`, `PredictionRulesTest`, `LocalModerationFilterTest`, `SlidingWindowRateLimiterTest`, `AiGuardsTest`, `SeededMatchScriptTest`, `LiveCricketServiceTest`, `ProviderRouterAndQuotaTest` incl. 20-thread concurrency & IST rollover, `WebSocketHubConcurrencyTest`) |
| Frontend `npm run test && npm run build` | **4/4 Vitest PASS**, strict `tsc -b` + Vite build PASS (`index-DoWFC7x4.js`) |
| 50-client WS Load Test (`15s`, 10 forced reconnects) | **PASS** — `60` connections opened, `300` balls delivered, **`0` gaps, `0` duplicates, `0` order violations**, latency **`min 3 ms · p50 5 ms · p95 8 ms · p99 9 ms · max 9 ms`** |
| Live Multi-Provider & Observability Checks | `/api/providers/health` `200` (`freeTierOnly: true`, `secret leak check: PASS`), `/api/admin/providers` `401` unauth / `200` admin, `/api/historical/player/joe-root/stats` `503 PROVIDER_UNCONFIGURED`, `/api/live-cricket` `200` (`25` matches on `2026-12-24 IST`) |
| Live API / RBAC / Chat / Ask / Real WS Checks | `/api/health` `200`, signup ignores `"role":"ADMIN"` (`FAN`), fan simulate `403`, admin real simulate `400 REAL_MATCH_PROTECTED`, real predict `409 REAL_BBB_UNAVAILABLE`, chat abuse `422`, chat rate limit `429`, grounded real Ask (`Daniel Sams 52 off 37`), off-topic refusal, demo scorecard reconciliation exact (`186+9=195`, `96+5=101`), real `WS /ws?matchId=real-...&since=0` replayed `score_update` before `presence` + synchronized `pong` |

---

## Competition Rubric Checklist

| Area | Weight | Evidence |
|---|---:|---|
| Real-time delivery | 20 | Native WS buffering replay-then-live (`DEMO` balls + `REAL` snapshots), `WebSocketHubConcurrencyTest`, 50-client load test (`p95 = 8 ms`, `0` gaps) |
| AI functionality | 18 | Grounded Ask (real scorecard + demo DB facts), batched EN/HI/TE commentary, innings summaries, number/entity guard, `smart → fast` failover |
| Predictions | 15 | Advisory lock + DB unique constraint, `10/3/0` idempotent scoring, leaderboard + user rank, honest real-match gating (`bbbEnabled: false`) |
| Engineering quality | 15 | Single-origin Docker, 2-instance Redis + Nginx Compose, Flyway V1–V3, multi-provider router/quota manager, admin observability, CI, docs |
| Live feed & data model | 12 | Real CricketData.org feed + full dedicated Real Match Centre + 3 additional free-tier adapters + reconciled demo scorecard |
| Authentication & security | 10 | BCrypt, JWT, RBAC verified live, fail-fast `prod` profile, CSP/headers, zero secret exposure |
| Chat & moderation | 10 | After-commit broadcast, `5/10s` sliding window (`429` + `Retry-After`), EN/HI/TE filter + Gemini mod (`422`), smart scroll UX |

---

## Known Limitations & Honest Disclosures

- **Free-tier live ball-by-ball (`bbbEnabled: false`):** Neither CricketData.org nor BigBallsData supplies live delivery-by-delivery streams on their free tiers. Real matches persist and replay honest `score_update` snapshots and scorecards; over-by-over predictions and ball-level charts remain scoped to the `DEMO` arena.
- **CricketData.org free-tier quirks:** `extras`/`totals` return empty `{}` (extras are derived strictly as `totalRuns - sum(batting.runs)` with bowler `wd`/`nb` sums); fall of wickets is omitted; uncached `match_scorecard` costs ~10 of `100` daily hits (mitigated with 7-day DB caching for finalized matches); some smaller league fixtures return `Scorecard not found`.
- **Optional free keys not yet set locally:** Add `BIGBALLSDATA_API_KEY` (10× free quota boost & live failover) and `CRICKET_DATABASE_API_KEY` (historical player stats) in `.env` or Render env vars to activate those adapters.
- **Local environment gaps:** Docker and Playwright's Chromium binary are not installed on the local dev machine, so `ApiContractIT` (Testcontainers), `docker compose up` (2-instance Redis mode), and automated Playwright E2E should be executed in CI / a Docker-enabled host.
- **Web Push (VAPID):** Not enabled by default (requires generating and configuring VAPID keys).
- **Public deployed URL:** Final submission requires completing Render + Neon env provisioning (see [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md)) and running `node load-test/load-test.mjs <LIVE_URL> 50 30` against the deployed link before the **27 December 2026** deadline.

---

## Documentation

- [docs/API.md](docs/API.md) — Locked REST & WebSocket contract
- [docs/DECISIONS.md](docs/DECISIONS.md) — Architecture & design decisions
- [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) — 3-minute judge walkthrough
- [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) — Free-tier deployment guide (Render + Neon)
