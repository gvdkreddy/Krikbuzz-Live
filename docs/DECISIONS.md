# Architecture & Design Decisions

Decisions made where the specification left room for choice, keeping the simplest robust option.

## D1. Spring Boot 4.2.1 & Jackson 3
- **Choice:** Spring Boot `4.2.1` (latest stable as of Dec 2026) with Java 21 LTS, Tomcat 11+, `spring-boot-starter-webmvc`, `spring-boot-starter-flyway`, and Jackson 3 (`tools.jackson.databind.json.JsonMapper`).
- **Reason:** Uses current stable release line with Jakarta EE 11 and modular auto-configurations. Explicit `spring-boot-starter-flyway` avoids silent migration skipping.

## D2. Fictional Teams & Players for Match `demo`
- **Choice:** Two completely fictional T20 franchises with 11 fictional players each:
  - **Deccan Comets (DCC)** vs **Coastal Strikers (CST)**
  - Venue: **Harbourview Floodlight Arena**
- **Reason:** Avoids real teams, real players, and trademarked names while keeping authentic T20 balance (5–6 batters, 1 wicketkeeper, 2 all-rounders, 3–4 bowlers).

## D3. Repeatable Scripted Simulator Games
- **Choice:** Fixed seed (`SIMULATOR_SEED=20261221`) generates a pool of 4 deterministic T20 games (`scriptIndex = (gameNo - 1) % 4`) with realistic weighted delivery outcomes, free hits after no-balls, and complete dismissals.
- **Reason:** Allows commentary hash caching across loops while still varying match narratives. `seq` increases monotonically across loops and restarts; `game_no` increments for each new loop.

## D4. Ball JSON Field Naming & Score Snapshot
- **Choice:** Keep camelCase matching the database columns: `type`, `matchId`, `gameNo`, `seq`, `innings`, `overNo`, `ballInOver`, `striker`, `nonStriker`, `bowler`, `runsBat`, `extras`, `extraType`, `isLegal`, `wicketType`, `playerOut`, `fielder`, `shotZone`, `commentary`, `createdAt`, `score` (`{runs, wickets, overs, runRate, target, requiredRunRate}`).
- **Note:** `overs` is formatted as numeric/string display `X.Y` (e.g. `"4.3"`). `extraType` uses `"wide"`, `"no_ball"`, `"bye"`, `"leg_bye"`, `"none"`.

## D5. Prediction Window & Lock Semantics
- **Choice:** At any moment during a game, the open target window is the **next over**:
  - Before the first ball of innings 1 over 1: target is `(innings=1, over=1)`.
  - While over `k` (`1 <= k < 20`) of innings `i` is in progress: target is `(innings=i, over=k+1)`.
  - While over `20` of innings `1` is in progress: target is `(innings=2, over=1)`.
  - While over `20` of innings `2` is in progress: target is `(innings=1, over=1)` of the **next game** (`game_no + 1`).
  - If an innings ends early (all out or target chased) before over 20 finishes, the target advances immediately to `(innings=2, over=1)` (or next game `(innings=1, over=1)`). Any predictions placed for overs that never start are marked `VOID` and excluded from points.
- **Locking:** Uses a PostgreSQL transaction-scoped advisory lock (`pg_advisory_xact_lock(hashtext(matchId))`) for both ball insertion and prediction placement, guaranteeing strict serialization with zero race conditions across single or multiple app instances.

## D6. Chat & Ask Rate Limits
- **Choice:**
  - Chat: atomic sliding window of **5 messages / 10 seconds** per `(userId, matchId)` (Redis Lua sorted-set script under `redis` profile; synchronized `ArrayDeque` in-memory otherwise). Returns `429` with `Retry-After` in seconds.
  - Ask: **5 requests / 60 seconds** per `userId` using the same rate limiter abstraction.
  - Login throttling: **10 failed attempts / 5 minutes** per `(email, clientIp)` so normal automated test traffic from a single IP using valid credentials or different users is never blocked.

## D7. Leaderboard Tie-Breaking & Authenticated Rank
- **Choice:** Ranked by `points DESC`, `exactHits DESC`, `lastScoreAt ASC` (earliest to reach their current point total). `GET /api/matches/:id/leaderboard` returns top 20 entries plus `currentUser` (if a valid Bearer token is provided), `matchId`, and `gameNo`.

## D8. Hosting Recommendation
- **Choice:** Fly.io Mumbai (`bom1`) — always-on micro-VM, native WebSockets, sub-20ms India latency, no free-tier sleep/cold starts. Single-origin Docker image serves both REST/WS and the built React SPA.

## D9. Local Dev Profile & Test Strategy
- **Choice:** Default profile uses PostgreSQL + in-memory pub/sub/rate-limit/leader lock. `redis` profile swaps those three beans to Redis-backed implementations. A `dev-h2` profile is not used in production; H2 (PostgreSQL mode) is not substituted for contract tests — real PostgreSQL via Testcontainers is used in CI and whenever Docker is available.
- **Auth JWT Library:** `io.jsonwebtoken:jjwt-*` (`0.13.x`) using HMAC-SHA256 (`HS256`) with secret >= 32 bytes from `JWT_SECRET`.

## D10. Gemini AI Guardrails
- **Choice:** `AiService` interface with `GeminiAiService` (active when `GEMINI_ENABLED=true` and `GEMINI_API_KEY` is non-blank) and `FallbackAiService` / `FakeAiService`. No `temperature`, `top_p`, or `top_k` set on any request. Circuit breaker opens after 5 consecutive failures for 60s. RPM/RPD sliding counters enforce budget caps before calling Gemini.
- **Commentary validation:** Generated line must agree with the ball's run outcome (4/6/wicket indicators) and not contradict the actual wicket flag; otherwise the instant template line is kept.
- **Ask number/name guard:** Every standalone integer/decimal token and every player-name token in Gemini's phrased answer must appear in the computed Java facts payload; otherwise a deterministic template answer built directly from the facts is returned.
