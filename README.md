# Krikbuzz Live — Real-Time Cricket Match Centre

A mobile-first, real-time cricket match centre styled with a **Sports Broadcasting × Cricket Editorial** visual identity — built with **Java 21 + Spring Boot 4.2.1**, **Neon PostgreSQL 17**, **Upstash Redis** (optional), **native WebSockets**, **Gemini AI**, and **React 19 + TypeScript** for **India AI Open Round 2**.

- **Live App:** [krikbuzz-live-7762.onrender.com](https://krikbuzz-live-7762.onrender.com)
- **Repository:** [github.com/gvdkreddy/Krikbuzz-Live](https://github.com/gvdkreddy/Krikbuzz-Live)
- **Deep System Design:** See [ARCHITECTURE.md](ARCHITECTURE.md) for topology diagrams, WebSocket replay protocol, multi-provider state machine, locking invariants, AI grounding, and the 512 MB memory budget.

---

## README vs ARCHITECTURE

- **`README.md` (this file):** Product overview, features, quick start, API summary, setup, testing, and limitations.
- **[ARCHITECTURE.md](ARCHITECTURE.md):** Engineering deep dive — Mermaid diagrams, dual-pipeline isolation, gap-free replay-then-live sequence flow, database ER model, concurrency invariants, security boundaries, failure-mode matrix, and trade-offs.

---

## Highlights & Current Status

| Area | Status | Summary |
|---|---|---|
| Live Deployment | **Live & Healthy** | Hosted on Render free tier (`512 MB RAM`, measured `316.5 MB RSS` locally under `prod` caps) |
| Database | **Neon PostgreSQL Only** | Flyway `V1–V5` additive migrations; Render DB removed from [render.yaml](render.yaml) |
| Real Matches | **Live-Verified** | Primary: **CricketData.org** (`90/day` cap) · Failover: **BigBallsData** (`950/day` cap) · Historical: **Cricket Database** & **Cricsheet** archive |
| Demo Arena | **Isolated & Interactive** | Fictional 2.5 s T20 simulator (`SIMULATED DEMO`) with ball-by-ball commentary, `10/3/0` over predictions, leaderboard & charts |
| Visual Identity | **Krikbuzz Broadcast** | Dark broadcast (`#101820` / `#1B2832` / `#F1EFE8` / `#D94C3D` / `#B5C99A` / `#D8A95A`) + light Warm Ivory editorial theme; `Barlow Condensed` + `Inter` + `JetBrains Mono` |
| User Profile & Community | **Complete & Tested** | `/profile`, `/profile/edit`, `/profile/settings`, `/u/:username`, 7 server-verified achievements, streaks, followed matches, prediction history |
| Uptime Monitoring | **Fixed (`GET` + `HEAD`)** | `/api/health` permits both `GET` and `HEAD` for UptimeRobot (`200 OK`); `.github/workflows/render-keepalive.yml` runs `*/10 * * * *` |
| Backend / Frontend Tests | **Green** | `44/44` backend unit & `@WebMvcTest` tests · `9/9` Vitest · `0` overflow across 11 viewports (`320px`–`1920px`) |

---

## Key Features

### Real Match Centre (`/match/real-<externalId>/:tab`)
- Broadcast scoreboard header with `VERIFIED FEED` badge, freshness state, WS status, **Follow Match** star toggle, team logos (with monogram `onError` fallback), IST kickoff time, venue, `CRR` / `TGT` / `RRR`, toss, and winner badge.
- **Tabs:** `Updates` (timestamp-merged REST + live WS `score_update` frames keeping `CRR`/`TGT`/`RRR`/`Updated` fresh and flagging `STALE` after 15 min), `Scorecard` (full batting/bowling tables, derived extras, `Wd`/`Nb`; 10-min live refetch), `Chat` (moderated fan room with monogram avatars & unread jump pill), `Ask` (grounded Q&A with voice input/TTS), `Stats` (5 theme-aware Recharts charts), and `Predict` (honestly gated when `bbbEnabled: false`).

### Demo Arena (`/match/demo/:tab`)
- Isolated simulated T20 match (`SIMULATED` banner; hidden from the homepage masthead) featuring reconciled scorecards (`* not out` legend), EN/HI/TE commentary, innings summaries, **Worm chart with legend**, **Manhattan chart with `#D94C3D` wicket-over bars**, **par-adjusted Momentum Index**, **win-probability estimate**, **`SIMULATED` Wagon Wheel**, over predictions (`0-5`, `6-10`, `11+`), and ranked leaderboard (`POS · FAN · EXACT · PTS`).

### Homepage Fixtures Ledger (`/`)
- Horizontal live ticker, asymmetric featured-match spotlight (dynamic `Source: <provider>` attribution), live team/series search, underline filters (`Today`, `Live`, `All`, `Upcoming`, `Results`), dense hairline Fixtures & Results ledger, and a separate `SIMULATED DEMO` arena callout.

### User Profile (`/profile`, `/profile/edit`, `/profile/settings`, `/u/:username`)
- Safe public profile sharing (excludes `email`, `id`, `role`, `muted`), 7 monogram avatar presets, team/format/country preferences, BCrypt-verified password change, followed matches, recent prediction history, exact-hit streaks, and 7 server-verified achievements (`First Call`, `Bullseye`, `Hat-Trick`, `Sharpshooter`, `Century Club`, `Crowd Voice`, `True Supporter`).

### Admin Console (`/admin`)
- Simulator controls (Pause / Resume / Step 1 Ball / Step 1 Over), WS room & leadership metrics, Gemini RPM/RPD & circuit breaker status, and secret-free **Cricket Data Providers** quota/health dashboard with `Sync Now`.

---

## Tech Stack

- **Backend:** Java 21 · Spring Boot 4.2.1 · Spring Security (JWT + BCrypt + RBAC) · Native WebSocket (`TextWebSocketHandler`) · Spring Data JPA · Flyway · Actuator · Google Gen AI Java SDK (`2.12.0`).
- **Frontend:** React 19 · TypeScript 5.7 (strict) · Vite 6.4 · Tailwind CSS 4.0 · React Router 7 · TanStack Query 5 · Zustand 5 · Recharts 2.15 · Lucide React.
- **Data & Infra:** Neon PostgreSQL 17 · Upstash Redis 7 (optional) · Docker · Render · optional Vercel split-origin · GitHub Actions.
- **Testing:** JUnit 5 · `@WebMvcTest` · Testcontainers (`ApiContractIT`) · Vitest 3.2 · Playwright / Headless Chrome · Node WS load test.

---

## Quick Start

### Local Development (Maven + Vite)

```bash
# 1. Copy env template and configure local Postgres + optional free API keys
cp .env.example .env

# 2. Build React frontend into Spring Boot static resources
cd frontend && npm install && npm run build
rm -rf ../backend/src/main/resources/static && mkdir -p ../backend/src/main/resources/static && cp -R dist/* ../backend/src/main/resources/static/

# 3. Package and run backend
cd ../backend && ./mvnw package -DskipTests -B
java -jar target/krikbuzz-live-backend-1.0.0.jar
```

Open `http://localhost:8080`. Health check: `http://localhost:8080/api/health` → `{"status":"ok"}`.

### Docker Compose (2-Instance + Redis + Nginx)

```bash
cp .env.example .env
docker compose up --build
```

### Free-Tier Cloud Deployment (Render + Neon)
See [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) and [render.yaml](render.yaml).
- **Database:** Neon PostgreSQL only (raw `postgresql://` or `jdbc:postgresql://` auto-normalized in [docker-entrypoint.sh](docker-entrypoint.sh)).
- **Render env tip:** Ensure Dashboard `JAVA_OPTS` matches the 512 MB caps in [render.yaml](render.yaml) (`-XX:+UseSerialGC -Xms64m -Xmx220m -XX:MaxMetaspaceSize=128m -XX:ReservedCodeCacheSize=48m -XX:MaxDirectMemorySize=32m -Xss256k -XX:+TieredCompilation -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError`).
- **Keep-alive:** Monitor `HEAD` or `GET https://krikbuzz-live-7762.onrender.com/api/health` with **UptimeRobot** every 5 minutes (primary). `.github/workflows/render-keepalive.yml` provides an additional `*/10 * * * *` scheduled backup ping.

---

## API Summary

Full request/response contracts live in [docs/API.md](docs/API.md).

| Method & Path | Access | Purpose |
|---|---|---|
| `GET` / `HEAD /api/health` | Public | Returns `200 OK` (`{"status":"ok"}`; empty body for `HEAD`) |
| `POST /api/auth/signup` · `POST /api/auth/login` | Public | Fan registration (`FAN` role forced) & JWT login |
| `GET /api/matches` · `/api/matches/:id/balls?since=` | Public | Match list & ascending replay deliveries |
| `GET /api/matches/:id/scorecard` · `/leaderboard` · `/chat` | Public | Reconciled scorecard, ranked leaderboard, fan chat |
| `WS /ws?matchId=<id>&since=<seq>` | Public | Native read-only WebSocket (replay then live) |
| `POST /api/matches/:id/predictions` · `/chat` · `/ask` | Bearer | Predictions (`0-5`/`6-10`/`11+`), moderated chat, grounded Ask |
| `GET` / `PUT /api/users/me` · `/stats` · `/predictions` · `/follows` | Bearer | Private profile, achievements, streaks, history, follows |
| `POST` / `DELETE /api/matches/:id/follow` | Bearer | Follow / unfollow a match |
| `POST /api/users/me/password` | Bearer | BCrypt-verified password change |
| `GET /api/users/:username/profile` | Public | Safe public fan profile |
| `GET /api/live-cricket` · `/:matchId` · `/:matchId/snapshots` | Public | Routed real matches, cached scorecards, persisted snapshots |
| `GET /api/providers/health` · `/api/historical/player/:slug/stats` | Public | Secret-free provider matrix & historical player stats |
| `POST /api/matches/:id/simulate` · `/api/admin/**` | **Admin** | Simulator controls, provider telemetry, sync, mute/delete |

---

## Environment Variables

Copy [.env.example](.env.example) to `.env` (git-ignored). Never commit real secrets.

| Variable | Purpose | Default / Note |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | Neon PostgreSQL connection (SSL) | Required in `prod` |
| `DB_POOL_MAX` / `DB_POOL_MIN` | Hikari connection pool | `5` / `1` in `prod` |
| `JAVA_OPTS` | 512 MB container JVM flags | SerialGC `-Xmx220m` caps |
| `SPRING_PROFILES_ACTIVE` | `default`, `prod`, `redis` | `prod,redis` auto-set with `REDIS_URL` |
| `REDIS_URL` | Optional Upstash TLS Redis URI | empty |
| `JWT_SECRET` | HMAC-SHA256 signing key (≥ 32 bytes) | Required in `prod` |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` / `ADMIN_NAME` | Seeded admin account | unset skips seed |
| `CRICKETDATA_API_KEY` | Primary free cricket feed (`90/day` cap) | empty |
| `BIGBALLSDATA_API_KEY` | Failover free cricket feed (`950/day` cap) | empty |
| `CRICKET_DATABASE_API_KEY` | Historical player stats (`45/day` cap) | empty |
| `GEMINI_API_KEY` / `GEMINI_FAST_MODEL` / `GEMINI_SMART_MODEL` | Server-side AI (`smart → fast` failover) | `gemini-3.5-flash-lite` / `gemini-3.8-flash` |
| `APP_ALLOWED_ORIGINS` | Optional extra CORS/WS origins (e.g. Vercel) | `RENDER_EXTERNAL_URL` auto-trusted |

---

## Repository Layout

```text
krikbuzz-live/
├── backend/              # Java 21 + Spring Boot 4.2.1 (98 main files, 12 test files)
├── frontend/             # React 19 + TypeScript + Vite 6 + Tailwind v4 (24 TS/TSX files)
├── .github/workflows/    # ci.yml & render-keepalive.yml
├── load-test/            # 50-client native WebSocket load test (load-test.mjs)
├── nginx/                # Load balancer config for 2-instance Compose
├── docs/                 # API.md, DECISIONS.md, DEMO_SCRIPT.md, FREE_DEPLOY.md
├── ARCHITECTURE.md       # Deep technical & system architecture guide
├── Dockerfile            # Single-origin multi-stage build (512 MB tuned)
├── docker-compose.yml    # Local 2-instance + Redis + Nginx cluster
└── render.yaml           # Neon-only Render Blueprint
```

---

## Testing & Verified Results

```bash
cd backend && ./mvnw test -B -Dtest="!ApiContractIT"     # Unit + @WebMvcTest security tests
cd backend && ./mvnw verify -B                           # Includes Docker Testcontainers ApiContractIT
cd frontend && npm run test && npm run build             # Vitest + strict tsc + Vite build
node load-test/load-test.mjs http://localhost:8080 50 15 # 50-client WS load test
```

| Check | Measured Result |
|---|---|
| Backend `./mvnw test -B -Dtest="!ApiContractIT"` | **`44/44` PASS** (`HealthSecurityTest`, `ProfileServiceTest`, `ProviderRouterAndQuotaTest`, `LiveCricketServiceTest`, `MatchServiceRealSummaryTest`, `ScoringEngineTest`, `AiGuardsTest`, `PredictionRulesTest`, `WebSocketHubConcurrencyTest`, `LocalModerationFilterTest`, `SlidingWindowRateLimiterTest`, `SeededMatchScriptTest`) |
| Frontend `npm run test && npm run build` | **`9/9` Vitest PASS** (`matchStore`, `realSnapshotMerge`) · strict `tsc -b` + Vite build PASS (`sw.js`: `krikbuzz-live-v12`) |
| 50-client WS Load Test (`15s`, 10 reconnects) | **`60` connections · `300` balls · `0` gaps / `0` dups / `0` order errors** · `p50 5 ms · p95 10 ms · max 11 ms` |
| 2-Pass Headless Chrome QA (`320px`–`1920px`) | **31 screenshots** · **`0` overflow across 11 viewports** · `0` `pageErrors` · `0` `TransactionRequiredException` · `homeSummariesCount: 1` (down from `499`) |
| 512 MB `prod` RSS Check | **Healthy** · **`316.5 MB RSS`** after warming real & demo endpoints |

---

## Known Limitations

- **Free-tier live ball-by-ball (`bbbEnabled: false`):** Neither CricketData.org nor BigBallsData provides live delivery-by-delivery streams on their free plans. Real matches display verified scorecards and `score_update` snapshots only.
- **CricketData.org free-tier quirks:** `extras`/`totals` return empty `{}` (derived cleanly as `totalRuns - sum(batting.runs)` with bowler `wd`/`nb`), fall of wickets is omitted, and uncached `match_scorecard` calls cost ~10 hits (mitigated with 15-min live + 7-day finalized DB caching and 10-min client refetch).
- **Demo replay volume:** Long-running `demo` match history (`38k+` balls in Neon) makes `WS /ws?matchId=demo&since=0` slow on full replay; incremental reconnects with `since=<lastSeq>` deliver live frames immediately.
- **No standalone `/teams` or `/players` routes:** Team and player statistics currently live inside match centres and scorecards.
- **Keep-alive cron behavior:** GitHub Actions `render-keepalive.yml` is scheduled at `*/10 * * * *`; scheduled GitHub runs are best-effort, so **UptimeRobot** (`HEAD /api/health`) is the recommended primary monitor.
- **Not run locally:** Docker image build, Testcontainers `ApiContractIT` (no local Docker daemon), and Lighthouse audit.
- **Minor cosmetic items:** One remaining console `404` during headless Chrome checks (likely `/favicon.ico`); cached Gemini commentary lines may occasionally echo an underscored shot zone (`long_off`); Web Push (VAPID) requires deployment key configuration.

---

## Documentation

- [ARCHITECTURE.md](ARCHITECTURE.md) — System design, diagrams, protocols & invariants
- [docs/API.md](docs/API.md) — Locked REST & WebSocket contract
- [docs/DECISIONS.md](docs/DECISIONS.md) — Architectural decision records
- [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) — 3-minute judge walkthrough
- [docs/FREE_DEPLOY.md](docs/FREE_DEPLOY.md) — Free-tier deployment guide (Render + Neon)
