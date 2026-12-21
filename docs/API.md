# Krikbuzz Live — API Contract

Base error format for all 4xx/5xx responses (no stack traces):

```json
{"error":{"code":"ERROR_CODE","message":"Human-readable message"}}
```

| Endpoint | Access | Notes |
|---|---|---|
| `GET /api/health` | Public | Returns exactly `{"status":"ok"}` |
| `POST /api/auth/signup` | Public | `{email,password,name}` → `{"token":"...","user":{id,email,name,role}}`. Always `FAN` (ignores `role`). `409` duplicate email (case-insensitive). Password min 8 chars. |
| `POST /api/auth/login` | Public | `{email,password}` → same shape. `401` invalid credentials. Throttled per `(email, ip)`. |
| `GET /api/matches` | Public | `{matches:[...]}` including `id: "demo"` |
| `GET /api/matches/:id` | Public | Match summary + full reconciled scorecard |
| `GET /api/matches/:id/balls?since=<seq>` | Public | `{"balls":[...]}` ascending, `seq > since` (`since` defaults to `0`). `404` unknown match. |
| `GET /api/matches/:id/scorecard` | Public | Batting/bowling cards, extras, FoW, partnerships, over summaries, `reconciliation` |
| `WS /ws?matchId=<id>&since=<seq>` | Public, read-only | Buffering replay-then-live. Ball frames always have `"type":"ball"` and strictly increasing `"seq"`. Other frame types: `commentary`, `chat`, `leaderboard`, `prediction_window`, `summary`, `presence`, `reaction`. |
| `GET /api/matches/:id/prediction-window` | Public | Open next-over target `{gameNo,innings,over,status,currentOverLegalBalls}` |
| `POST /api/matches/:id/predictions` | Bearer | `{innings,over,bucket}` (`"0-5"`, `"6-10"`, `"11+"`). `409` if locked or duplicate. |
| `GET /api/matches/:id/predictions/me` | Bearer | Recent predictions for current user |
| `GET /api/matches/:id/leaderboard` | Public | Top 20 + `currentUser` rank (when Bearer token sent) |
| `GET /api/matches/:id/chat` | Public | Last 50 non-deleted chat messages |
| `POST /api/matches/:id/chat` | Bearer | `{text}` (max 300 chars). `422` moderated abuse, `429` + `Retry-After` after 5 msgs / 10s. |
| `DELETE /api/matches/:id/chat/:messageId` | ADMIN | Soft-deletes message and broadcasts deletion |
| `POST /api/matches/:id/ask` | Bearer | `{question}` → `{"answer":"..."}`. 5/min/user. Grounded in Java DB facts. |
| `GET /api/matches/:id/summaries` | Public | Stored innings summaries for current game |
| `POST /api/matches/:id/reactions` | Public | `{emoji}` from allowed set; broadcasts `reaction` event |
| `POST /api/matches/:id/simulate` | **ADMIN** | `{count?:1}` forces next 1–24 deliveries. Fan gets `403`, unauth gets `401`. |
| `GET /api/admin/status` | ADMIN | Simulator state, leader lock/fencing token, WS connections, AI usage |
| `POST /api/admin/simulator/pause` / `resume` | ADMIN | Pause/resume auto-simulator |
| `POST /api/admin/users/:userId/mute` | ADMIN | `{muted:true|false}` |
