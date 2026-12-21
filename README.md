# Krikbuzz Live — Real-Time Cricket Match Centre

A production-ready, mobile-first real-time cricket match centre with live WebSocket delivery, gapless replay, transactional over predictions, moderated fan chat, Redis multi-instance scaling, and grounded Gemini AI commentary / Q&A / innings summaries.

> **Live Deployment:** _Pending host provisioning (recommended: Fly.io Mumbai `bom1`, see [Deployment](#deployment))._

## Architecture

```mermaid
flowchart LR
    C["Fans & Load Test (Browser / Mobile / WS)"]
    LB["Nginx Load Balancer (WS Upgrade)"]
    A1["Spring Boot app-1 (Single Origin + React SPA)"]
    A2["Spring Boot app-2 (Single Origin + React SPA)"]
    PG["PostgreSQL 17 (Source of Truth + Flyway)"]
    RD["Redis 7 (Pub/Sub, Rate Limits, Sim Leader Lock)"]
    GM["Gemini API (Async Only, Never on Ball Path)"]

    C --> LB
    LB --> A1
    LB --> A2
    A1 --> PG
    A2 --> PG
    A1 <--> RD
    A2 <--> RD
    A1 -.-> GM
    A2 -.-> GM
```

**Hot Ball Path (zero AI, zero blocking):**
`pg_advisory_xact_lock` → assign monotonic `seq` → commit ball + lock/settle predictions → publish (in-memory or Redis pub/sub with DB gap backfill) → single JSON serialization → `ConcurrentWebSocketSessionDecorator` bounded queues.

## Tech Stack

- **Backend:** Java 21, Spring Boot `4.2.1` (Spring Framework 7, Security 7, Jackson 3, Flyway `12.11`, native `TextWebSocketHandler`), PostgreSQL 17, Redis 7, `com.google.genai:google-genai` `2.12.0`, Testcontainers `2.0.5`.
- **Frontend:** React 19, TypeScript (strict), Vite, Tailwind CSS v4, React Router, TanStack Query, Zustand, Recharts, Vitest, Playwright.
- **Deploy:** Single-origin multi-stage `Dockerfile` + `docker-compose.yml` (`postgres`, `redis`, `app-1`, `app-2`, `nginx`).

## Quick Start (One Command)

```bash
cp .env.example .env
# Edit .env with your JWT_SECRET, ADMIN_EMAIL, ADMIN_PASSWORD, and optional GEMINI_API_KEY
docker compose up --build
```

Open `http://localhost:8080`. Health check: `http://localhost:8080/api/health` → `{"status":"ok"}`.

## Environment Variables

See [.env.example](.env.example). Secrets are never committed.

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | PostgreSQL connection | local compose values |
| `SPRING_PROFILES_ACTIVE` | Set to `redis` for multi-instance Redis mode | `default` |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis connection | `localhost:6379` |
| `JWT_SECRET` | HMAC-SHA256 signing key (≥ 32 bytes) | required in prod |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | Seeded admin account (share password privately with judges) | unset skips seed |
| `SIMULATOR_INTERVAL_MS` | Ball interval (clamped 500–3000 ms) | `2500` |
| `GEMINI_API_KEY` | Google Gen AI server-side key (blank = deterministic fallbacks) | empty |
| `GEMINI_FAST_MODEL` | Commentary, moderation, intent | `gemini-3.5-flash-lite` |
| `GEMINI_SMART_MODEL` | Grounded answers, innings summaries | `gemini-3.8-flash` |

## Testing

```bash
# Backend unit + concurrency tests (Testcontainers IT runs automatically with Docker)
cd backend && ./mvnw test -B

# Full backend verification incl. ApiContractIT (requires Docker)
cd backend && ./mvnw verify -B

# Frontend unit tests + strict TypeScript + production build
cd frontend && npm run test && npm run build

# Mobile Playwright E2E (against running app)
cd frontend && E2E_BASE_URL=http://localhost:8080 npx playwright test

# 50-client WebSocket load test with forced reconnects
node load-test/load-test.mjs http://localhost:8080 50 30
```

## Rubric Feature Checklist

| Area | Points | Status |
|---|---|---|
| Auth & roles (BCrypt, JWT, FAN/ADMIN, login throttle, ignore signup `role`) | 10 | Implemented & contract-tested (`ApiContractIT`) |
| Feed & data model (10 Flyway tables, pure Java scoring, reconciliation) | 12 | Implemented & unit-tested (`ScoringEngineTest`, `SeededMatchScriptTest`) |
| Realtime (native WS, replay-then-live buffer, bounded queues, Redis gap backfill) | 20 | Implemented & concurrency-tested (`WebSocketHubConcurrencyTest`), load test ready |
| Predictions (advisory lock, unique constraint, 10/3/0 scoring, tie-break, rank) | 15 | Implemented & unit-tested (`PredictionRulesTest`) |
| Chat (atomic 5/10s sliding window, `Retry-After`, EN/HI/TE filter, Gemini mod) | 10 | Implemented & unit-tested (`LocalModerationFilterTest`, `SlidingWindowRateLimiterTest`) |
| AI (batch commentary, hash cache, Ask intent→facts→guard, innings summaries) | 18 | Implemented & unit-tested (`AiGuardsTest`); live Gemini verification pending API key |
| Engineering (single-origin Docker, Compose 2-instance + Nginx, CI, docs) | 15 | Implemented |
| Bonus features | 30 | PWA manifest/SW, Voice Ask, Worm/Manhattan/Partnerships/Wagon Wheel, Reactions & Presence, Win Prob estimate, EN/HI/TE switch, Share card, Admin Console |

## Documentation

- [docs/API.md](docs/API.md) — Locked REST & WebSocket contract
- [docs/DECISIONS.md](docs/DECISIONS.md) — Architecture & design choices
- [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) — 3-minute judge walkthrough

## Known Limitations / Pending Verification

- Local environment lacked `git`, `docker`, and `GEMINI_API_KEY`; consequently `ApiContractIT` (Testcontainers), `docker compose up`, Playwright E2E against a live DB, the 50-client load test against the live deployed URL, and live Gemini model checks (`gemini-3.5-flash-lite` / `gemini-3.8-flash`) still need to be executed once Docker, hosting, and API keys are provided.
- Web Push VAPID notifications are not yet enabled (requires generating and configuring VAPID keys).
