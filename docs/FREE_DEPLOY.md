# 100% Free Deployment (No Credit Card / Payment Method Needed)

This stack uses zero payment methods anywhere:

| Layer | Provider | Free Limits | Card Required? |
|---|---|---|---|
| **App Hosting (Docker + HTTPS + WSS)** | [Render](https://render.com) | 750 hrs/mo free, sleeps after 15 min idle (~30–60s cold start) | **No** |
| **PostgreSQL** | [Neon](https://neon.tech) | Free forever (no 30-day expiry unlike Render Postgres), scales to zero | **No** |
| **Redis (optional)** | [Upstash](https://upstash.com) | Free tier (`rediss://...`) — only needed if running `SPRING_PROFILES_ACTIVE=redis` | **No** |
| **Real Live Cricket Scores** | [CricketData.org](https://cricketdata.org) (CricAPI) | 100 hits/day lifetime free (app caches 180s & caps at 90/day) | **No** |
| **AI (optional)** | [Google AI Studio](https://aistudio.google.com) | Free tier `GEMINI_API_KEY` | **No** |

> **Note:** On Render's free tier, single-instance mode (`SPRING_PROFILES_ACTIVE=default`) is recommended so you stay well within 512 MB RAM and don't consume Upstash commands on idle ticks.

## Step 1 — Create Free PostgreSQL on Neon
1. Sign up at [neon.tech](https://neon.tech) (no card).
2. Create a project and database (e.g. `krikbuzz`).
3. Copy your host, username, and password, and format `DB_URL` as:
   ```text
   jdbc:postgresql://<your-neon-host>/krikbuzz?sslmode=require
   ```

## Step 2 — Get Free Live Cricket API Key (Optional but Recommended)
1. Sign up at [cricketdata.org](https://cricketdata.org) (no card).
2. Copy your GUID API key from the member dashboard.
3. Set `CRICKETDATA_API_KEY=<your-key>` — the **Real Live Matches** strip on the Live tab immediately switches from unconfigured to live scores (cached 3 minutes, capped at 90 hits/day so you never run out).

## Step 3 — Push Repo to GitHub & Deploy on Render
1. Push this repository to a GitHub repo.
2. Sign up at [render.com](https://render.com) with GitHub (no card).
3. Click **New → Blueprint** and select the repo (it reads [render.yaml](../render.yaml) automatically).
4. Fill in `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and optional `CRICKETDATA_API_KEY` / `GEMINI_API_KEY`.
5. Click **Apply** — Render builds the single-origin Docker image, runs Flyway migrations on Neon, and gives you a live `https://<app>.onrender.com` URL with WSS support.

## Step 4 — Verify Live URL
```bash
curl https://<app>.onrender.com/api/health
# {"status":"ok"}

curl https://<app>.onrender.com/api/live-cricket
node load-test/load-test.mjs https://<app>.onrender.com 50 30
```
