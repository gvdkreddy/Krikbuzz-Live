# Free Deployment Guide — Neon PostgreSQL ONLY + Render Hosting

**Database Architecture:** **Neon PostgreSQL is the ONLY PostgreSQL database used by Krikbuzz Live.** Render hosts the Dockerized Spring Boot + React application ONLY (no Render PostgreSQL database is provisioned or required).

| Layer | Provider | Role | Card Required? |
|---|---|---|---|
| **Web Hosting (Docker + HTTPS + WSS)** | [Render](https://render.com) | Hosts single-origin Spring Boot + React SPA (`https://krikbuzz-live-7762.onrender.com`) | **No** |
| **PostgreSQL (ONLY Database)** | [Neon](https://neon.tech) | Persistent database (Flyway `V1–V4` auto-migrate on boot; no 30-day expiry) | **No** |
| **Redis (optional)** | [Upstash](https://upstash.com) | Pub/Sub, rate limits, leader lock (`REDIS_URL` auto-enables `redis` profile) | **No** |
| **Live Cricket Data** | [CricketData.org](https://cricketdata.org) / [BigBallsData](https://bigballsdata.com) | Free-tier real scores & scorecards | **No** |
| **AI (optional)** | [Google AI Studio](https://aistudio.google.com) | Free-tier `GEMINI_API_KEY` | **No** |

## Step 1 — Neon PostgreSQL Setup
1. Open your project at [console.neon.tech](https://console.neon.tech).
2. Copy the connection details:
   - **`DB_URL`**: `jdbc:postgresql://<your-neon-host>/neondb?sslmode=require` *(or paste the raw `postgresql://...` URI — `docker-entrypoint.sh` auto-converts it and strips `channel_binding=require` if present)*
   - **`DB_USERNAME`**: e.g. `neondb_owner`
   - **`DB_PASSWORD`**: your Neon password
3. **Safety:** Never drop or reset Neon. Flyway runs additive-only migrations (`V1`–`V4`) safely on startup while preserving all existing users, matches, predictions, and chat history.

## Step 2 — Configure Render Web Service (App Hosting Only)
1. In Render Dashboard → **krikbuzz-live → Environment**, set:
   - `SPRING_PROFILES_ACTIVE=prod`
   - `DB_URL=jdbc:postgresql://<your-neon-host>/neondb?sslmode=require`
   - `DB_USERNAME=<neon-user>`
   - `DB_PASSWORD=<neon-password>`
   - `DB_POOL_MAX=8`
   - `JWT_SECRET=<random 48+ char secret>`
   - `JAVA_OPTS=-XX:+UseSerialGC -Xmx350m -Xss512k`
   - `ADMIN_EMAIL`, `ADMIN_PASSWORD`
   - `CRICKETDATA_API_KEY`, `GEMINI_API_KEY` *(optional: `BIGBALLSDATA_API_KEY`, `CRICKET_DATABASE_API_KEY`, `REDIS_URL`)*
   - `APP_ALLOWED_ORIGINS` *(only needed if hosting frontend separately on Vercel)*
2. In **Settings → Health Check Path**, confirm `/api/health`.
3. Click **Save, rebuild, and deploy**.

> **Important:** Make sure there is NO leftover `DB_URL=jdbc:postgresql://127.0.0.1:5432/...` from a local `.env` file, and NO Render PostgreSQL database attached.

## Step 3 — Verify Production
```bash
curl https://krikbuzz-live-7762.onrender.com/api/health
# {"status":"ok"}

curl https://krikbuzz-live-7762.onrender.com/api/providers/health
node load-test/load-test.mjs https://krikbuzz-live-7762.onrender.com 50 30
```
