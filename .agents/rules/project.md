# Krikbuzz Live — Project Rules & Locked API Contract

## Working Rules

1. No TODOs, stubs, dead buttons, mock data in the UI, or "coming soon" placeholders.
2. **Never change the API contract below.** Record unspecified design choices in `docs/DECISIONS.md`.
3. Build strictly in the phased order. A phase is done only when its tests pass and it is verified in the browser. Commit after each working step with conventional commit messages.
4. Use current stable library versions. Verify library and Gemini SDK APIs against official docs, not memory.
5. Secrets come only from environment variables. Commit `.env.example`, never `.env`.
6. Never claim something works without having run it. Report failures honestly.
7. AI (`com.google.genai:google-genai`) is server-side only, never on the live ball broadcast path, and never sets `temperature`, `top_p`, or `top_k`.
8. Scoring logic lives in pure Java classes with zero Spring dependencies and reconciles with stored balls.
9. Client clocks are never trusted for prediction locks or rate limits.

## Locked API Contract

| Endpoint | Access | Behaviour |
|---|---|---|
| `GET /api/health` | public | exactly `{"status":"ok"}` |
| `POST /api/auth/signup` `{email,password,name}` | public | `{"token":"...","user":{id,email,name,role}}` (always `FAN`, ignores `role` in body) |
| `POST /api/auth/login` `{email,password}` | public | `{"token":"...","user":{id,email,name,role}}` |
| `GET /api/matches` | public | match list, including id `demo` |
| `GET /api/matches/:id/balls?since=<seq>` | public | `{"balls":[...]}`, every ball with `seq > since`, ascending; `since` defaults to `0` |
| `WS /ws?matchId=<id>&since=<seq>` | public, read-only | replay then live; every ball is a JSON message with `"type":"ball"` and an increasing integer `"seq"` |
| `POST /api/matches/:id/predictions` `{innings,over,bucket}` | Bearer | `bucket` is `"0-5"`, `"6-10"`, or `"11+"` |
| `GET /api/matches/:id/leaderboard` | public | ranked list |
| `POST /api/matches/:id/chat` `{text}` | Bearer | `422` abuse, `429` rate limit |
| `GET /api/matches/:id/chat` | public | last 50 non-deleted messages |
| `POST /api/matches/:id/ask` `{question}` | Bearer | `{"answer":"..."}` |
| `POST /api/matches/:id/simulate` `{count?:1}` | **ADMIN only** | force the next ball(s) |

## Status Codes & Error Shape

- `400` invalid input
- `401` missing or bad token
- `403` wrong role / forbidden
- `404` unknown match
- `409` duplicate or locked
- `422` moderated content
- `429` rate limited

Error JSON shape:

```json
{"error":{"code":"...","message":"..."}}
```

No stack traces in HTTP responses.

## Architecture Conventions

- Backend packages under `com.krikbuzz`: `auth`, `match`, `scoring`, `simulator`, `realtime`, `prediction`, `chat`, `ai`, `common`.
- Native Spring WebSocket (`TextWebSocketHandler`), **no STOMP or SockJS**.
- Non-ball WebSocket message types: `commentary`, `chat`, `leaderboard`, `prediction_window`, `summary`, `presence`, `reaction`. None uses `"type":"ball"`.
- Single Docker image serves the React build from Spring Boot (single origin).
- `redis` Spring profile switches pub/sub, rate limiting, and simulator leadership to Redis; in-memory implementations share the same interfaces otherwise.
