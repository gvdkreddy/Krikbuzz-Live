# Krikbuzz Live — Real-Time Cricket Match Centre

A mobile-first, real-time cricket match centre styled with a **Sports Broadcasting × Cricket Editorial** visual identity — built with **Java 21 + Spring Boot 4.2.1**, **Neon PostgreSQL 17**, **Redis 7** (optional Upstash), **native WebSockets**, **Gemini AI**, and **React 19 + TypeScript** for **India AI Open Round 2**.

- **Live Deployment:** [krikbuzz-live-7762.onrender.com](https://krikbuzz-live-7762.onrender.com)
- **Repository:** [github.com/gvdkreddy/Krikbuzz-Live](https://github.com/gvdkreddy/Krikbuzz-Live)
- **Latest Verified Commit:** `654b9a7` (`main`)
- **Live Data Philosophy:** Real matches come from free-tier cricket APIs through a capability-aware multi-provider router. **No paid APIs, no fabricated deliveries, no fake statistics, and strict isolation from the `DEMO` simulator.**

---

## Table of Contents

1. [Architecture](#architecture)
2. [Current Project Status](#current-project-status)
3. [Design Identity — Krikbuzz Broadcast](#design-identity--krikbuzz-broadcast)
4. [Free-Tier Multi-Provider Cricket Matrix](#free-tier-multi-provider-cricket-matrix)
5. [Tech Stack](#tech-stack)
6. [Key Features](#key-features)
7. [API Reference](#api-reference)
8. [Database Schema](#database-schema)
9. [Repository Structure](#repository-structure)
10. [Quick Start](#quick-start)
11. [Deployment & 512 MB Render Tuning](#deployment--512-mb-render-tuning)
12. [Environment Variables](#environment-variables)
13. [Testing & Verified Results](#testing--verified-results)
14. [Competition Rubric Checklist](#competition-rubric-checklist)
15. [Known Limitations & Honest Disclosures](#known-limitations--honest-disclosures)
16. [Documentation](#documentation)

---

## Architecture

```mermaid
flowchart LR
    C["Fans & Load Test (Browser / Mobile / Native WS)"]
    UR["UptimeRobot / GitHub Actions Keep-Alive (GET/HEAD /api/health)"]
    EDGE["Render Free Tier (512 MB RAM, Single Origin + React SPA)"]
    PG["Neon PostgreSQL 17 (Only DB, Flyway V1-V5, SSL)"]
    RD["Upstash Redis (Optional: Pub/Sub, Rate Limits, Leader Lock)"]
    R["CricketProviderRouter (Capability Registry + Quota Manager)"]
    CD["CricketData.org (Primary, priority 10, 90/day cap)"]
    BB["BigBallsData (Failover, priority 20, 950/day cap)"]
    CDB["Cricket Database (50/day free, historical only)"]
    CS["Cricsheet (Offline JSON archive parser)"]
    GM["Gemini AI (Async Only, smart -> fast Failover)"]

    C --> EDGE
    UR --> EDGE
    EDGE --> PG
    EDGE <--> RD
    EDGE --> R
    R -. "Primary Poller" .-> CD
    R -. "Auto Failover" .-> BB
    R -. "Historical Player Stats" .-> CDB
    R -. "Offline Parser" .-> CS
    EDGE -.-> GM
```

### Strict Dual-Pipeline Isolation

- **Real Match Pipeline (`source = 'REAL'`):**
  `CricketProviderRouter` → IST normalization, pagination & deduplication → `RealMatchPersistenceService` (`pg_advisory_xact_lock`, content-hash idempotency, monotonic `real_match_snapshots`) → after-commit `score_update` broadcast → synchronized `WebSocketHub.registerAndReplayFrames` → dedicated `RealMatchPage` (`/match/real-<externalId>`).
  *Never creates synthetic balls, never runs the simulator, and never enables ball-by-ball predictions when `bbbEnabled: false`.*

- **Demo Arena Pipeline (`matchId = 'demo'`, `source = 'DEMO'`):**
  `MatchSimulatorService` (fixed-seed repeatable T20 script, 2.5 s cadence) → `pg_advisory_xact_lock` → monotonic `seq` → atomic ball commit + prediction lock/settlement → publish (in-memory or Redis Pub/Sub with DB gap backfill) → single JSON serialization → bounded per-session queues (`ConcurrentWebSocketSessionDecorator`).
  *Clearly labeled `SIMULATED DEMO` everywhere in the UI and hidden from the homepage masthead.*

---

## Current Project Status

| Component | Status | Notes |
|---|---|---|
| Live Render Deployment | **Live & Healthy** | `https://krikbuzz-live-7762.onrender.com` (tuned to `316.5 MB RSS` locally under `prod` + 512 MB JVM caps) |
| Neon PostgreSQL Only | **Complete & Standardized** | Render DB removed from [render.yaml](render.yaml); `docker-entrypoint.sh` normalizes URIs, strips `channel_binding=require`, and fails fast in `prod` without `DB_URL` |
| Backend (`98` Java files, Spring Boot `4.2.1`) | **Complete & Tested** | `40/40` unit & `@WebMvcTest` security tests passing (incl. `GET`/`HEAD /api/health` and `401` checks) |
| Frontend (`24` TS/TSX files, React `19`, strict TS) | **Complete & Tested** | `5/5` Vitest tests passing; `tsc -b && vite build` clean (`sw.js`: `krikbuzz-live-v12`) |
| Krikbuzz Broadcast UI & Quality Gate | **Complete & Verified** | 2 full headless Chrome screenshot refinement passes, `0` horizontal overflow across 11 viewports (`320px`–`1920px`), `499`→`1` replay request-storm fix |
| Real Match Centre (`/match/real-<externalId>`) | **Complete & Live-Verified** | Full scorecards, derived extras, `Wd`/`Nb`, live WS `score_update` merge, chat, grounded Ask, 5 theme-aware Recharts charts, match follow toggle |
| Multi-Provider Free Cricket Layer | **Complete & Live-Verified** | `cricketdata.org` (`priority 10`, primary) + `bigballsdata.com` (`priority 20`, unified envelope parser + per-minute header fix) + `cricketdatabase.com` + `cricsheet.org` |
| User Profile, Achievements & Following | **Complete & Tested** | `/profile`, `/profile/edit`, `/profile/settings`, `/u/:username`, Flyway `V4`–`V5`, 7 server-verified achievements, streaks, followed matches |
| WebSocket Hub & Replay | **Complete & Load-Tested** | 50 concurrent clients, 10 forced reconnects, `0` gaps / `0` dups / `0` order errors, `p95 = 10 ms` |
| Admin Operations Console (`/admin`) | **Complete & Live-Verified** | Simulator controls, WS/AI telemetry, secret-free provider health/quota dashboard |
| Uptime Monitoring | **Fixed (`HEAD /api/health`)** | [SecurityConfig.java](backend/src/main/java/com/krikbuzz/auth/SecurityConfig.java) permits both `GET` and `HEAD /api/health` (`200 OK`); `.github/workflows/render-keepalive.yml` configured |

---

## Design Identity — Krikbuzz Broadcast

Rebuilt around an authoritative **Sports Broadcasting × Cricket Editorial** visual system (no glowing neon borders, no radial background blobs, no generic rounded SaaS card grids):

- **Color tokens** (`frontend/src/index.css`):
  - **Dark Broadcast:** Midnight Navy `#101820` canvas · Dark Surface `#1B2832` · Deep Blue-Charcoal `#162B36` · Warm Ivory `#F1EFE8` text · Cricket Red `#D94C3D` (restrained `LIVE` pill & wickets only) · Muted Pitch Lime `#B5C99A` (fours & primary series) · Muted Amber `#D8A95A` (sixes & `SIMULATED DEMO` badge) · Steel Grey `#929DA5`.
  - **Light Editorial:** Warm Ivory `#F1EFE8` paper canvas · Pure White `#FFFFFF` surfaces · Midnight Navy `#101820` ink · Pitch Green `#3D5A35` accents.
- **Typography:** `Barlow Condensed` (condensed uppercase broadcast headings & dominant scores), `Inter` (UI copy), `JetBrains Mono` (`tabular-nums` for runs, wickets, overs, run rates, points, rankings).
- **Layout:** Asymmetric featured-match masthead, horizontal broadcast ticker, live fixture search, dense hairline Fixtures & Results ledger, theme-aware Recharts analytics, `TeamLogo` monogram `onError` fallbacks, and zero collisions down to `320px`.

---

## Free-Tier Multi-Provider Cricket Matrix

Every provider declares explicit `ProviderCapability` flags. `CricketProviderRouter` enforces that **no paid-only endpoint is ever called** and **no historical-only source is ever routed as live data**.

| Provider | Priority | Free Quota (App Cap) | Free Capabilities | Paid-Only / Excluded | Status |
|---|---:|---|---|---|---|
| **CricketData.org** (`cricketdata.org`) | `10` | `100/day` (`90` cap) | `FIXTURES`, `LIVE_MATCH_LIST`, `LIVE_SCORE`, `LIVE_MATCH_STATE`, `SCORECARD`, `HISTORICAL_RESULTS` | `match_bbb`, FoW & extras split | **Primary, active & live** (`0` errors, `0` 429s) |
| **BigBallsData** (`bigballsdata.com`) | `20` | `1,000–2,000/day` (`950` cap), `100/min` | `FIXTURES`, `LIVE_MATCH_LIST`, `LIVE_SCORE`, `LIVE_MATCH_STATE`, `SERIES_INFORMATION`, `TEAM_STATISTICS`, `HISTORICAL_RESULTS` | `/v1/cricket/matches/:id/deliveries` & `wss://api.bigballsdata.com/live` (Pro+) | **Auto failover** (parses official `home`/`away`/`kickoff_utc`/`league`/`score` envelope) |
| **Cricket Database** (`cricketdatabase.com`) | `40` | `50/day` (`45` cap) | `HISTORICAL_RESULTS`, `SCORECARD`, `PLAYER_STATISTICS`, `SERIES_INFORMATION` | All live endpoints (excluded on Free plan) & >30d archive | Optional; returns `503` until `CRICKET_DATABASE_API_KEY` is set |
| **Cricsheet** (`cricsheet.org`) | `99` | Unlimited static ZIP/JSON | `HISTORICAL_RESULTS`, `SCORECARD`, `BALL_BY_BALL` (offline parser) | Not a real-time API | `ARCHIVE_ONLY` (pre-recorded historical JSON only; never shown as live) |

### Quota & Failure Protection

- **Shared DB Quota (`provider_quota` table):** Atomic daily slot reservation across instances (`IST` / `UTC` aligned) with safe in-memory fallback on transient DB errors.
- **Accurate Header Handling:** `BigBallsDataProvider` ignores generic per-minute `X-RateLimit-Remaining` headers (which previously subtracted `99` from `950` and falsely recorded `~851` hits on request #1) and only syncs daily usage when both `x-ratelimit-limit-day` and `x-ratelimit-remaining-day` are present.
- **Schema-Drift Guard:** If a provider returns a non-empty array with `0` parsed rows, it logs top-level field names and fails over cleanly instead of rendering blank `"vs"` fixtures.
- **Minute Rate Limiting:** Backed by `SlidingWindowRateLimiter` (Redis-backed under the `redis` profile).
- **HTTP `429` Handling:** Parses numeric or RFC-1123 `Retry-After` headers and places the provider in `COOLDOWN`.
- **Scorecard Caching:** Finalized real scorecards are cached for **7 days** in PostgreSQL (`real_match_scorecard_cache`).
- **Dynamic Attribution:** Featured Match displays the actual `data.provider` source (never hardcoded).
- **Public Refresh Guard:** `GET /api/live-cricket?refresh=true` is throttled to `1` forced refresh per `120s` per IP.

---

## Tech Stack

- **Backend:** Java `21`, Spring Boot `4.2.1` (WebMVC, Security, Validation, WebSocket `TextWebSocketHandler` — **no STOMP or SockJS**, Data JPA / Hibernate, Actuator), Neon PostgreSQL `17`, Flyway `12.11`, Redis `7` (optional Upstash), JJWT `0.13.0`, Google Gen AI Java SDK (`com.google.genai:google-genai` `2.12.0`).
- **Frontend:** React `19.0`, TypeScript `5.7` (strict), Vite `6.4`, Tailwind CSS `4.0`, React Router `7.2`, TanStack Query `5.66`, Zustand `5.0`, Recharts `2.15`, Lucide React.
- **Testing & CI:** JUnit 5, `@WebMvcTest` (`HealthSecurityTest`), Testcontainers (`ApiContractIT` via Failsafe), Vitest `3.2`, Playwright `1.50` + headless Chrome visual audits, 50-client Node load test (`load-test/load-test.mjs`), GitHub Actions (`ci.yml`, `render-keepalive.yml`).
- **Deployment:** Single-origin multi-stage `Dockerfile`, `render.yaml` (Neon-only app hosting), `frontend/vercel.json` (optional split-origin), `docker-compose.yml` (`postgres`, `redis`, `app-1`, `app-2`, `nginx`).

---

## Key Features

### Homepage & Fixtures Ledger (`/`)
- Clean broadcast masthead (**`DEMO` scoreboard is intentionally hidden on the homepage**), horizontal live ticker, asymmetric featured match spotlight with team logo monogram fallback, live team/series search, underline filters (`Today`, `Live`, `All`, `Upcoming`, `Results`), dense hairline Fixtures & Results ledger, and an isolated `SIMULATED DEMO` callout bar.

### Real Match Centre (`/match/real-<externalId>/:tab`)
- Sticky broadcast scoreboard with `VERIFIED FEED` badge, freshness pill, live WS state & presence count, **Follow Match** star toggle, team logos (with monogram fallback), IST start time, venue, `CRR` / `TGT` / `RRR`, toss, `Winner:` badge, and manual refresh.
- **Scorecard:** Innings switcher, top batter / best bowler highlights, batting & bowling tables (wickets colored `#D94C3D` only when `W > 0`), derived extras (`totalRuns - sum(batting.runs)` with bowler `wd`/`nb`).
- **Updates:** Merges REST-persisted `real_match_snapshots` with live WS `score_update` frames (deduped by `seq`).
- **Chat:** Real-time moderated fan room with monogram avatars, timestamps, smart scroll, and **`N new messages ↓`** jump pill.
- **Ask:** Grounded Q&A backed by persisted real snapshots + cached scorecards (tailored suggestions, voice input/TTS).
- **Stats:** 5 theme-aware Recharts charts (Innings Comparison, Batting Runs, Bowler Wickets, Batter Strike Rate, Bowler Economy).
- **Predict:** Honestly gated because free feeds have `bbbEnabled: false`, linking directly to `/match/demo/predict`.

### Demo Arena (`/match/demo/:tab`)
- Isolated 2.5s T20 simulator (`SIMULATED` banner on `Live` tab — `RealMatchesStrip` removed to prevent mixing real & demo data), full scoring engine, reconciled scorecards (`* not out` legend), **Worm chart with legend**, **Manhattan chart with `#D94C3D` wicket-over bars**, **par-adjusted Match Momentum Index** (`*` for in-progress over), **win-probability estimate**, **`SIMULATED` Wagon Wheel scoped to active `gameNo`**, EN/HI/TE commentary, innings summaries, `0-5` / `6-10` / `11+` predictions (`10/3/0` scoring), and leaderboard with `POS · FAN · EXACT · PTS` headers.

### User Profile, Achievements & Match Following (`/profile`, `/profile/edit`, `/profile/settings`, `/u/:username`)
- Full private profile + safe public profile (`email`, `id`, `role`, `muted` stripped), 7 monogram avatar presets, username/bio/team/format/country editing, BCrypt-verified password change, **recent prediction history**, **followed matches**, **exact-hit streaks** (`currentStreak` / `bestStreak`), and **7 server-verified achievements** (`First Call`, `Bullseye`, `Hat-Trick`, `Sharpshooter`, `Century Club`, `Crowd Voice`, `True Supporter`).

### Real-Time, AI & Security
- Native WebSocket at `/ws?matchId=<id>&since=<seq>` with buffering replay-then-live (`DEMO` balls + `REAL` score snapshots), `80ms` replay batching on the client, and throttled `1.8s` scorecard invalidation (eliminated the `499`-call `/summaries` replay storm).
- `BallRepository.updateCommentary` annotated with `@Transactional` (eliminated async `TransactionRequiredException`).
- Gemini AI (`gemini-3.5-flash-lite` / `gemini-3.8-flash`) with `smart → fast` failover, ball-hash caching, entity/number grounding guard, circuit breaker, and RPM/RPD budgets.
- BCrypt + JWT + RBAC (`FAN` / `ADMIN`), fail-fast `prod` secrets, CSP/security headers, and `sw.js` (`krikbuzz-live-v12`) ignoring cross-origin requests (fixed Google Fonts MIME error).

---

## API Reference

Locked contract endpoints (see [docs/API.md](docs/API.md)):

| Method & Path | Access | Description |
|---|---|---|
| `GET` / `HEAD /api/health` | Public | Returns `200 OK` with exact `{"status":"ok"}` (`HEAD` empty body on wire for UptimeRobot) |
| `POST /api/auth/signup` | Public | Register fan account (always creates `FAN`) |
| `POST /api/auth/login` | Public | Authenticate & receive Bearer JWT |
| `GET /api/matches` | Public | List matches (includes `demo` and persisted real matches) |
| `GET /api/matches/:id/balls?since=<seq>` | Public | Ascending deliveries with `seq > since` |
| `GET /api/matches/:id/scorecard` | Public | Derived & reconciled scorecard (`demo`) |
| `WS /ws?matchId=<id>&since=<seq>` | Public | Read-only native WS: replay then live |
| `POST /api/matches/:id/predictions` | Bearer | Place next-over prediction (`0-5`, `6-10`, `11+`); `409` on duplicate/locked or non-BBB real match |
| `GET /api/matches/:id/leaderboard` | Public | Ranked leaderboard + signed-in user rank |
| `GET /api/matches/:id/chat` | Public | Last 50 messages |
| `POST /api/matches/:id/chat` | Bearer | Post message (`422` abuse, `429` + `Retry-After` over 5/10s) |
| `POST /api/matches/:id/ask` | Bearer | Grounded match Q&A (`{"answer":"..."}`, 5/min/user) |
| `POST /api/matches/:id/simulate` | **Admin** | Force 1–24 demo balls (`400 REAL_MATCH_PROTECTED` on real matches) |

Profile, following, real-match & observability extensions:

| Method & Path | Access | Description |
|---|---|---|
| `GET` / `PUT /api/users/me` | Bearer | Private profile read / update (`role` & `email` locked) |
| `GET /api/users/me/stats` | Bearer | DB-computed prediction stats, streaks, rank & 7 achievements |
| `GET /api/users/me/predictions` | Bearer | Recent prediction history across matches |
| `GET /api/users/me/follows` | Bearer | List followed matches |
| `POST` / `DELETE /api/matches/:id/follow` | Bearer | Follow / unfollow a match |
| `POST /api/users/me/password` | Bearer | BCrypt-verified password change |
| `GET /api/users/:username/profile` | Public | Safe public fan profile (no `email`, `id`, `role`, `muted`) |
| `GET /api/live-cricket?refresh=false` | Public | Routed live/today(IST)/upcoming/completed matches (`refresh=true` throttled `1/120s` per IP) |
| `GET /api/live-cricket/:matchId` | Public | Match detail & scorecard (7-day DB cache for finalized matches) |
| `GET /api/live-cricket/:matchId/snapshots?since=<seq>` | Public | Persisted real `score_update` snapshots |
| `GET /api/providers/health` | Public | Secret-free provider matrix, status & remaining free quota |
| `GET /api/historical/player/:slug/stats` | Public | Historical player stats (`cricketdatabase.com`; `503` if unconfigured) |
| `GET /api/admin/providers` | **Admin** | Full provider telemetry, latency, error/`429` counts, WS & AI usage |
| `POST /api/admin/real-cricket/sync` | **Admin** | Immediate leader-safe real-match sync |
| `GET /api/admin/status` | **Admin** | Simulator state, fencing token, WS connections, AI usage |
| `POST /api/admin/simulator/pause` / `resume` | **Admin** | Control demo simulator |
| `DELETE /api/matches/:id/chat/:messageId` | **Admin** | Delete a chat message |
| `POST /api/admin/users/:userId/mute` | **Admin** | Mute/unmute a user from chat |

---

## Database Schema

Managed via Flyway migrations (`backend/src/main/resources/db/migration/`, additive-only):
- **`V1__init_schema.sql`** — `users`, `matches`, `teams`, `players`, `games`, `balls`, `commentary`, `predictions`, `chat_messages`, `innings_summaries`.
- **`V2__seed_demo_match.sql`** — Fictional `demo` T20 teams & 22 players.
- **`V3__real_matches_and_quotas.sql`** — Unified `matches.source` / `external_id` / IST columns, `real_match_snapshots`, `provider_quota`, `real_match_scorecard_cache`, `penalty` extra type support.
- **`V4__user_profile.sql`** — Additive-only `users` columns (`username`, `bio`, `avatar_preset`, `favourite_team`, `country`, `favourite_format`, `notifications_enabled`) and partial unique index on `LOWER(username)`.
- **`V5__followed_matches.sql`** — `followed_matches` join table (`user_id`, `match_id`, `created_at`).

---

## Repository Structure

```text
krikbuzz-live/
├── backend/                  # Spring Boot 4.2.1 (98 main Java files, 12 test files)
│   └── src/main/java/com/krikbuzz/
│       ├── ai/               # GeminiAiService (smart->fast failover), AskController, AiGuards, MatchFactsService
│       ├── auth/             # JWT, BCrypt, RBAC, SecurityConfig, ProfileController, ProfileService
│       ├── chat/             # After-commit chat, LocalModerationFilter (EN/HI/TE), mute/delete
│       ├── common/           # HealthController, AppProperties, SlidingWindowRateLimiter, SpaForwardController
│       ├── match/            # CricketProviderRouter, ProviderQuotaManager, FollowController, 4 provider adapters
│       ├── prediction/       # Advisory-locked predictions, 10/3/0 scoring, leaderboard
│       ├── realtime/         # Native WebSocketHub (buffering replay-then-live), Redis Pub/Sub
│       ├── scoring/          # Pure Java ScoringEngine, reconciliation, WinProbabilityEstimator
│       └── simulator/        # SeededMatchScript, leadership-locked MatchSimulatorService
├── frontend/                 # React 19 + TypeScript + Vite 6 + Tailwind v4 (24 TS/TSX files)
│   └── src/
│       ├── pages/            # MatchPage (Home/Demo), RealMatchPage (Real), ProfilePage, AdminPage
│       ├── components/       # ScoreboardHeader, ProfileMenu, ProfileAvatar, RealMatchesStrip, AuthModal, 7 tabs
│       ├── hooks/            # useMatchSocket (80ms replay batching, backoff, jitter, score_update)
│       └── store/            # Zustand matchStore (dedupe, aria-live, bounded memory)
├── .github/workflows/        # ci.yml & render-keepalive.yml
├── load-test/                # 50-client native WebSocket load test (load-test.mjs)
├── nginx/                    # Load balancer config with WebSocket upgrade headers
├── docs/                     # API.md, DECISIONS.md, DEMO_SCRIPT.md, FREE_DEPLOY.md
├── Dockerfile                # Multi-stage single-origin build (512 MB JVM tuned)
├── docker-compose.yml        # postgres + redis + app-1 + app-2 + nginx
└── render.yaml               # Neon-only free-tier Render Blueprint
```

---

## Quick Start

### Option 1 — Local Dev (Maven + Vite)

```bash
# 1. Start PostgreSQL 17 and load env vars from root .env
# 2. Build frontend into Spring Boot static resources
cd frontend && npm install && npm run build
rm -rf ../backend/src/main/resources/static && mkdir -p ../backend/src/main/resources/static && cp -R dist/* ../backend/src/main/resources/static/

# 3. Package & run backend
cd ../backend && ./mvnw package -DskipTests -B
java -jar target/krikbuzz-live-backend-1.0.0.jar
```

### Option 2 — Docker Compose (2-Instance + Redis + Nginx)

```bash
cp .env.example .env
# Set JWT_SECRET, ADMIN_EMAIL, ADMIN_PASSWORD, and optional free API keys
docker compose up --build
```

---

## Deployment & 512 MB Render Tuning

**Neon PostgreSQL is the ONLY database provider.** Render hosts the Web Service (`https://krikbuzz-live-7762.onrender.com`) only — no Render PostgreSQL database is provisioned in [render.yaml](render.yaml). See [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md).

- **512 MB free-tier JVM caps** ([Dockerfile](Dockerfile), [render.yaml](render.yaml), [application-prod.yml](backend/src/main/resources/application-prod.yml)):
  ```text
  JAVA_OPTS=-XX:+UseSerialGC -Xms64m -Xmx220m -XX:MaxMetaspaceSize=128m -XX:ReservedCodeCacheSize=48m -XX:MaxDirectMemorySize=32m -Xss256k -XX:+TieredCompilation -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError
  ```
  Paired with `MALLOC_ARENA_MAX=2`, Tomcat `max: 24` / `min-spare: 4`, and Hikari `DB_POOL_MAX=5` / `DB_POOL_MIN=1`. **Locally measured RSS under `SPRING_PROFILES_ACTIVE=prod`: `316.5 MB`** (~195 MB headroom under 512 MB).
- **Neon JDBC auto-normalization:** [docker-entrypoint.sh](docker-entrypoint.sh) accepts `jdbc:postgresql://...` or raw `postgresql://...`, strips `channel_binding=require`, and fails fast in `prod` if `DB_URL` is missing.
- **Upstash Redis (optional):** Setting `REDIS_URL` automatically appends the `redis` Spring profile.
- **Vercel Frontend (optional split-origin):** Root Directory = `frontend` ([frontend/vercel.json](frontend/vercel.json)) with `VITE_API_BASE_URL`, `VITE_WS_BASE_URL`, and `APP_ALLOWED_ORIGINS` on Render.
- **UptimeRobot keep-alive:** Both `GET` and `HEAD /api/health` return `200 OK` without auth (zero DB or cricket API quota usage). Note: GitHub Actions cron (`render-keepalive.yml`, currently `*/3 * * * *`) is best-effort and GitHub's documented minimum schedule interval is 5 minutes — UptimeRobot is recommended for reliable pings.

---

## Environment Variables

Copy [.env.example](.env.example) to `.env` (git-ignored). Secrets are never committed or sent to the frontend.

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | Neon PostgreSQL connection (SSL) | local fallback outside `prod` |
| `DB_POOL_MAX` / `DB_POOL_MIN` | Hikari pool size (free-tier tuned) | `5` / `1` in `prod` |
| `TOMCAT_MAX_THREADS` / `MIN_SPARE_THREADS` | Tomcat worker thread caps (`prod`) | `24` / `4` |
| `JAVA_OPTS` | JVM memory flags for 512 MB container | SerialGC `-Xmx220m` caps |
| `SPRING_PROFILES_ACTIVE` | `default`, `prod`, `redis` (`prod,redis` auto-set if `REDIS_URL` set) | `default` |
| `REDIS_URL` | Optional Upstash TLS Redis URI | empty |
| `JWT_SECRET` | HMAC-SHA256 signing key (≥ 32 bytes; required in `prod`) | dev fallback outside `prod` |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` / `ADMIN_NAME` | Seeded admin account | unset skips seed |
| `SIMULATOR_ENABLED` / `SIMULATOR_INTERVAL_MS` | Demo T20 simulator cadence | `true` / `2500` |
| `CRICKET_PROVIDER_PRIMARY` / `SECONDARY` | Optional explicit provider preference | auto (`cricketdata.org`→`bigballsdata.com`) |
| `CRICKET_PROVIDER_FAILOVER_ENABLED` | Auto-failover on quota exhaustion/cooldown/schema error | `true` |
| `CRICKETDATA_API_KEY` | Primary free key (`100 hits/day`, `90` cap) | empty |
| `BIGBALLSDATA_API_KEY` | Failover free key (`1,000–2,000 req/day`, `950` cap) | empty |
| `CRICKET_DATABASE_API_KEY` | Free historical/player-stats key (`50 calls/day`, `45` cap) | empty |
| `GEMINI_API_KEY` / `GEMINI_ENABLED` | Server-side Google Gen AI key | empty / `true` |
| `GEMINI_FAST_MODEL` / `GEMINI_SMART_MODEL` | Fast & smart model IDs (`smart → fast` failover) | `gemini-3.5-flash-lite` / `gemini-3.8-flash` |
| `APP_ALLOWED_ORIGINS` | Allowed CORS/WS origins (`RENDER_EXTERNAL_URL` auto-trusted) | `http://localhost:5173` |

---

## Testing & Verified Results

```bash
# Backend unit & WebMvc security tests (excludes Docker-only ApiContractIT)
cd backend && ./mvnw test -B -Dtest="!ApiContractIT"

# Full backend verification incl. Failsafe ApiContractIT (requires Docker)
cd backend && ./mvnw verify -B

# Frontend unit tests + strict TypeScript + production build
cd frontend && npm run test && npm run build

# 50-client native WebSocket load test with forced reconnects
node load-test/load-test.mjs http://localhost:8080 50 15
```

| Verification | Actual Measured Result |
|---|---|
| Backend `./mvnw test -B -Dtest="!ApiContractIT"` | **`40/40` PASS** (`HealthSecurityTest` 3, `ProfileServiceTest` 4, `ProviderRouterAndQuotaTest` 10 incl. unified envelope & per-minute header regression, `LiveCricketServiceTest` 6, `ScoringEngineTest` 6, `AiGuardsTest` 3, `PredictionRulesTest` 2, `WebSocketHubConcurrencyTest` 2, `LocalModerationFilterTest` 2, `SlidingWindowRateLimiterTest` 1, `SeededMatchScriptTest` 1) |
| Frontend `npm run test && npm run build` | **`5/5` Vitest PASS**, strict `tsc -b` + Vite build PASS (`assets/index-ckugEG33.js`, `sw.js`: `krikbuzz-live-v12`) |
| 50-client WS Load Test (`15s`, 10 forced reconnects) | **PASS** — `60` connections, `300` balls, **`0` gaps, `0` duplicates, `0` order errors**, `min 3 ms · p50 5 ms · p95 10 ms · p99 11 ms · max 11 ms` |
| 2-Pass Headless Chrome Visual & Viewport Audit | **PASS** — 31 screenshots captured across `/`, `/match/real-<id>`, `/match/demo/*`, `/profile`, `/admin`; **`0` horizontal overflow across all 11 viewports (`320×640` to `1920×1080`)**, **`0` `pageErrors`**, **`0` `TransactionRequiredException`**, **`homeSummariesCount: 1`** (down from `499`) |
| 512 MB `prod` Profile RSS Check | **PASS** — Booted cleanly with exact Render `JAVA_OPTS`; warmed `/`, `/api/matches`, `/api/matches/demo/scorecard`, `/api/live-cricket`, `/api/providers/health`; **measured RSS `316.5 MB`** |

---

## Competition Rubric Checklist

| Area | Weight | Evidence |
|---|---:|---|
| Real-time delivery | 20 | Native WS buffering replay-then-live (`DEMO` balls + `REAL` snapshots), `80ms` replay batching, 50-client load test (`p95 = 10 ms`, `0` gaps) |
| AI functionality | 18 | Grounded Ask (real scorecard + demo DB facts), batched EN/HI/TE commentary, innings summaries, number/entity guard, `smart → fast` failover |
| Predictions | 15 | Advisory lock + DB unique constraint, `10/3/0` scoring, leaderboard + user rank, streaks & 7 achievements, honest real-match gating |
| Engineering quality | 15 | Single-origin Docker, Neon-only DB, 512 MB Render tuning (`316.5 MB RSS`), Flyway `V1–V5`, multi-provider router/quota manager, 2-pass Chrome QA |
| Live feed & data model | 12 | `cricketdata.org` primary + `bigballsdata.com` unified-envelope failover + 2 historical adapters + full Real Match Centre |
| Authentication & security | 10 | BCrypt, JWT, RBAC, `GET`/`HEAD /api/health` (`HealthSecurityTest`), fail-fast `prod` profile, CSP/headers, zero secret exposure |
| Chat & moderation | 10 | After-commit broadcast, `5/10s` sliding window (`429` + `Retry-After`), EN/HI/TE filter + Gemini mod (`422`), smart scroll UX |

---

## Known Limitations & Honest Disclosures

- **Free-tier live ball-by-ball (`bbbEnabled: false`):** Neither CricketData.org nor BigBallsData provides live delivery-by-delivery streams on their free tiers. Real matches display verified scorecards and `score_update` snapshots only; ball-by-ball predictions and ball-level charts remain scoped to `SIMULATED DEMO`.
- **CricketData.org free-tier quirks:** `extras`/`totals` return `{}` (extras are derived strictly as `totalRuns - sum(batting.runs)` with bowler `wd`/`nb` sums); fall of wickets is omitted; uncached `match_scorecard` costs ~10 of `100` daily hits (mitigated with 7-day DB caching for finalized matches).
- **No dedicated `/teams` or `/players` pages:** Team and player details are currently displayed inside the match centres and scorecards rather than standalone directory routes.
- **GitHub Actions cron trigger:** `.github/workflows/render-keepalive.yml` is set to `*/3 * * * *`, which is below GitHub's documented 5-minute minimum; no `event=schedule` run has been observed yet (`workflow_dispatch` succeeded). Use **UptimeRobot** (`HEAD /api/health`, now `200 OK`) as the primary keep-alive.
- **Not run locally:** Docker image build, Testcontainers `ApiContractIT` (no local Docker daemon), and Lighthouse audit.
- **Minor cosmetic items:** One remaining console `404` during headless Chrome checks (likely `/favicon.ico`); cached Gemini commentary lines may occasionally echo an underscored shot zone (`long_off`); Web Push (VAPID) requires deployment key configuration.

---

## Documentation

- [docs/API.md](docs/API.md) — Locked REST & WebSocket contract
- [docs/DECISIONS.md](docs/DECISIONS.md) — Architecture & design decisions
- [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) — 3-minute judge walkthrough
- [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) — Free-tier deployment guide (Render + Neon)
