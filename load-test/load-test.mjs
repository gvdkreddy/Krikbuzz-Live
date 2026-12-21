#!/usr/bin/env node
/**
 * Krikbuzz Live Realtime Load Test
 * Opens N concurrent native WebSockets, forces reconnects mid-stream,
 * and measures latency, gaps, duplicates, and order violations.
 *
 * Usage:
 *   node load-test/load-test.mjs [BASE_URL] [CLIENTS] [DURATION_SECONDS]
 * Example:
 *   node load-test/load-test.mjs https://krikbuzz-live.fly.dev 50 30
 */

const baseUrl = (process.argv[2] || 'http://localhost:8080').replace(/\/+$/, '');
const clientCount = Math.max(1, parseInt(process.argv[3] || '50', 10));
const durationSec = Math.max(10, parseInt(process.argv[4] || '30', 10));
const matchId = process.env.MATCH_ID || 'demo';

const wsBase = baseUrl.replace(/^http/i, 'ws');

console.log(`Starting Krikbuzz Live load test`);
console.log(`  Target:   ${baseUrl} (WS: ${wsBase}/ws?matchId=${matchId})`);
console.log(`  Clients:  ${clientCount}`);
console.log(`  Duration: ${durationSec}s`);

const states = [];
const latencies = [];
let totalConnected = 0;
let reconnectEvents = 0;

function percentile(sorted, p) {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length));
  return sorted[idx];
}

async function getStartingSeq() {
  try {
    const res = await fetch(`${baseUrl}/api/matches/${encodeURIComponent(matchId)}/balls?since=0`);
    if (!res.ok) return 0;
    const data = await res.json();
    const balls = data.balls || [];
    return balls.length > 0 ? balls[balls.length - 1].seq : 0;
  } catch {
    return 0;
  }
}

function openClient(id, startSeq) {
  const st = {
    id,
    lastSeq: startSeq,
    received: [],
    seen: new Set(),
    duplicates: 0,
    gaps: 0,
    orderViolations: 0,
    ws: null,
    stopped: false,
  };
  states.push(st);

  const connect = () => {
    if (st.stopped) return;
    const url = `${wsBase}/ws?matchId=${encodeURIComponent(matchId)}&since=${st.lastSeq}`;
    const ws = new WebSocket(url);
    st.ws = ws;

    ws.addEventListener('open', () => {
      totalConnected++;
    });

    ws.addEventListener('message', (event) => {
      let msg;
      try {
        msg = JSON.parse(event.data);
      } catch {
        return;
      }
      if (msg.type !== 'ball') return;

      const seq = Number(msg.seq);
      if (st.seen.has(seq)) {
        st.duplicates++;
        return;
      }
      if (st.received.length > 0) {
        const prev = st.received[st.received.length - 1];
        if (seq < prev) st.orderViolations++;
        if (seq > prev + 1) st.gaps += (seq - prev - 1);
      }
      st.seen.add(seq);
      st.received.push(seq);
      if (seq > st.lastSeq) st.lastSeq = seq;

      if (msg.createdAt) {
        const latency = Date.now() - Date.parse(msg.createdAt);
        if (Number.isFinite(latency) && latency >= 0 && latency < 60_000) {
          latencies.push(latency);
        }
      }
    });

    ws.addEventListener('close', () => {
      if (!st.stopped) {
        reconnectEvents++;
        setTimeout(connect, 250 + Math.random() * 400);
      }
    });
  };

  connect();
}

const startSeq = await getStartingSeq();
console.log(`  Baseline seq: ${startSeq}\n`);

for (let i = 0; i < clientCount; i++) {
  openClient(i + 1, startSeq);
}

// Force 20% of clients to reconnect halfway through to verify gapless replay
setTimeout(() => {
  const dropCount = Math.max(1, Math.floor(clientCount * 0.2));
  console.log(`Forcing reconnect on ${dropCount} clients...`);
  for (let i = 0; i < dropCount; i++) {
    if (states[i]?.ws) {
      states[i].ws.close();
    }
  }
}, Math.floor((durationSec * 1000) / 2));

await new Promise((r) => setTimeout(r, durationSec * 1000));

for (const st of states) {
  st.stopped = true;
  try {
    st.ws?.close();
  } catch {
    // ignore
  }
}

latencies.sort((a, b) => a - b);
const totalDuplicates = states.reduce((acc, s) => acc + s.duplicates, 0);
const totalGaps = states.reduce((acc, s) => acc + s.gaps, 0);
const totalOrderViolations = states.reduce((acc, s) => acc + s.orderViolations, 0);
const totalDelivered = states.reduce((acc, s) => acc + s.received.length, 0);

const report = {
  target: baseUrl,
  clients: clientCount,
  durationSeconds: durationSec,
  connectionsOpened: totalConnected,
  reconnectEvents,
  totalBallMessagesDelivered: totalDelivered,
  gaps: totalGaps,
  duplicates: totalDuplicates,
  orderViolations: totalOrderViolations,
  latencyMs: {
    min: latencies[0] ?? 0,
    p50: percentile(latencies, 50),
    p95: percentile(latencies, 95),
    p99: percentile(latencies, 99),
    max: latencies[latencies.length - 1] ?? 0,
  },
  pass: totalGaps === 0 && totalDuplicates === 0 && totalOrderViolations === 0 && percentile(latencies, 95) <= 1000,
};

console.log('\n=== LOAD TEST REPORT ===');
console.log(JSON.stringify(report, null, 2));
process.exit(report.pass ? 0 : 1);
