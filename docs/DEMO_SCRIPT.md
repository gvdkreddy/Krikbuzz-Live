# Krikbuzz Live — 3-Minute Judge Demo Script

1. **Live Feed & Single-Origin Speed (0:00–0:35)**
   - Open the deployed URL on a mobile viewport (360–412px).
   - Point out the sticky stadium-at-night scoreboard, live connection pill with measured latency, active fan count, and last-6-balls strip.
   - Switch Dark/Light theme and show the commentary updating every 2.5s without flicker.

2. **Reconciliation & Scorecard (0:35–1:00)**
   - Tap **Scorecard** tab. Show batting, bowling, extras breakdown, fall of wickets, and the green **Reconciled** badge proving batting + extras == total and bowler runs + byes/leg-byes == total.

3. **Gapless Reconnect (1:00–1:25)**
   - Toggle DevTools Offline (or Airplane mode) for ~10s, then back Online.
   - Show pill transition `Live → Offline → Reconnecting → Live` and every missed ball replayed in exact order via `WS /ws?matchId=demo&since=<lastSeq>`.

4. **Predictions & Leaderboard (1:25–1:55)**
   - Sign up as a fan via the modal.
   - Open **Predict**, lock a bucket (`0–5`, `6–10`, or `11+`) for the next over. Try predicting again to show `409` duplicate rejection; note over-progress bar locks strictly on ball 1 of the target over on the server.

5. **Moderated Rate-Limited Fan Chat (1:55–2:20)**
   - Open **Chat**. Post `"that was a terrible shot"` (accepted cricket banter).
   - Post an obfuscated slur (rejected `422`).
   - Send 6 quick messages to trigger `429` with live `Retry-After` countdown.

6. **Grounded AI Ask & Stats (2:20–2:45)**
   - Open **Ask**: ask `"What is the current score?"` (grounded factual answer) and `"Who will win tomorrow?"` (polite refusal explaining supported intents).
   - Open **Stats**: show lazy-loaded Worm, Manhattan, Partnerships, Wagon Wheel from `shot_zone`, and Win Probability estimate.

7. **Admin Console & Scale Proof (2:45–3:00)**
   - Show a fan cannot call `POST /api/matches/demo/simulate` (`403`).
   - Log in as admin (credentials shared privately), open `/admin`, step 1 ball, and inspect WS connections + AI usage metrics.
   - Share the `load-test/load-test.mjs` 50-client report (0 gaps, 0 duplicates, 0 reordering, p95 < 300ms).
