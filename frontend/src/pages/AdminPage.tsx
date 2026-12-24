import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { ArrowLeft, Pause, Play, StepForward, Activity, Cpu, Users, Globe, RefreshCw } from 'lucide-react';
import { api, ApiClientError } from '../lib/api';
import { useMatchStore } from '../store/matchStore';

export function AdminPage() {
  const { user, openAuthModal } = useMatchStore();
  const queryClient = useQueryClient();
  const [msg, setMsg] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const statusQuery = useQuery({
    queryKey: ['admin-status'],
    queryFn: () => api.adminStatus(),
    enabled: user?.role === 'ADMIN',
    refetchInterval: 4000,
  });

  const providersQuery = useQuery({
    queryKey: ['admin-providers'],
    queryFn: () => api.adminProviders(),
    enabled: user?.role === 'ADMIN',
    refetchInterval: 10000,
  });

  if (!user || user.role !== 'ADMIN') {
    return (
      <div className="min-h-screen flex items-center justify-center p-4">
        <div className="surface-card rounded-2xl p-6 max-w-md w-full text-center space-y-4">
          <h1 className="text-xl font-bold font-[var(--font-display)]">Admin Console</h1>
          <p className="text-sm text-[var(--text-secondary)]">
            Sign in with an administrator account to control the simulator and inspect live metrics.
          </p>
          <div className="flex gap-2 justify-center">
            <Link to="/" className="min-h-[44px] px-4 rounded-xl border border-[var(--border-subtle)] inline-flex items-center text-sm font-semibold">
              Back to Match
            </Link>
            <button
              type="button"
              onClick={() => openAuthModal('Administrator credentials required.')}
              className="min-h-[44px] px-4 rounded-xl bg-emerald-500 text-slate-950 text-sm font-bold"
            >
              Sign in
            </button>
          </div>
        </div>
      </div>
    );
  }

  const runAction = async (label: string, fn: () => Promise<unknown>) => {
    setBusy(true);
    setMsg(null);
    try {
      await fn();
      setMsg(label);
      void queryClient.invalidateQueries({ queryKey: ['admin-status'] });
    } catch (err) {
      setMsg(err instanceof ApiClientError ? err.message : 'Action failed.');
    } finally {
      setBusy(false);
    }
  };

  const status = statusQuery.data;

  return (
    <div className="max-w-4xl mx-auto p-4 sm:p-6 space-y-5">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-3">
          <Link to="/" aria-label="Back to match" className="min-h-[42px] min-w-[42px] rounded-xl surface-card inline-flex items-center justify-center">
            <ArrowLeft className="h-4 w-4" />
          </Link>
          <div>
            <h1 className="text-xl font-bold font-[var(--font-display)]">Admin Console</h1>
            <p className="text-xs text-[var(--text-secondary)]">Simulator, connections &amp; AI budget telemetry</p>
          </div>
        </div>
      </div>

      {/* Simulator Controls */}
      <section className="surface-card rounded-2xl p-5 space-y-4">
        <div className="flex items-center justify-between">
          <h2 className="text-sm font-bold flex items-center gap-2">
            <Activity className="h-4 w-4 text-emerald-400" />
            Match Simulator (`demo`)
          </h2>
          <span className={`px-2.5 py-1 rounded-full text-xs font-bold ${
            status?.simulatorPaused ? 'bg-amber-500/20 text-amber-400' : 'bg-emerald-500/20 text-emerald-400'
          }`}>
            {status?.simulatorPaused ? 'Paused' : 'Running'}
          </span>
        </div>

        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Simulator paused.', () => api.adminPause())}
            className="min-h-[44px] px-4 rounded-xl bg-amber-500 text-slate-950 font-bold text-sm inline-flex items-center gap-1.5"
          >
            <Pause className="h-4 w-4" /> Pause
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Simulator resumed.', () => api.adminResume())}
            className="min-h-[44px] px-4 rounded-xl bg-emerald-500 text-slate-950 font-bold text-sm inline-flex items-center gap-1.5"
          >
            <Play className="h-4 w-4" /> Resume
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Stepped 1 ball.', () => api.simulate('demo', 1))}
            className="min-h-[44px] px-4 rounded-xl surface-card hover:bg-white/5 font-semibold text-sm inline-flex items-center gap-1.5"
          >
            <StepForward className="h-4 w-4" /> Step 1 Ball
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Stepped 6 balls (1 over).', () => api.simulate('demo', 6))}
            className="min-h-[44px] px-4 rounded-xl surface-card hover:bg-white/5 font-semibold text-sm inline-flex items-center gap-1.5"
          >
            <StepForward className="h-4 w-4" /> Step 1 Over
          </button>
        </div>

        {msg && <p role="status" className="text-xs text-emerald-400">{msg}</p>}
      </section>

      {/* Metrics grid */}
      {status && (
        <div className="grid sm:grid-cols-2 gap-4">
          <section className="surface-card rounded-2xl p-5 space-y-2 text-sm">
            <h2 className="font-bold flex items-center gap-2">
              <Users className="h-4 w-4 text-emerald-400" />
              Realtime &amp; Leadership
            </h2>
            <div className="flex justify-between">
              <span className="text-[var(--text-secondary)]">WebSocket connections</span>
              <strong className="tabular-nums">{status.wsConnections}</strong>
            </div>
            <div className="flex justify-between">
              <span className="text-[var(--text-secondary)]">Simulator leader</span>
              <strong>{status.simulatorLeader ? 'YES' : 'STANDBY'}</strong>
            </div>
            <div className="flex justify-between">
              <span className="text-[var(--text-secondary)]">Fencing token</span>
              <strong className="font-mono">{status.fencingToken}</strong>
            </div>
          </section>

          <section className="surface-card rounded-2xl p-5 space-y-2 text-sm">
            <h2 className="font-bold flex items-center gap-2">
              <Cpu className="h-4 w-4 text-amber-400" />
              Gemini AI Usage
            </h2>
            <div className="flex justify-between">
              <span className="text-[var(--text-secondary)]">Mode</span>
              <strong>{status.ai.configured ? 'Live Gemini' : 'Template Fallback'}</strong>
            </div>
            <div className="flex justify-between">
              <span className="text-[var(--text-secondary)]">Fast / Smart</span>
              <span className="font-mono text-xs">{status.ai.fastModel} / {status.ai.smartModel}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-[var(--text-secondary)]">RPM / RPD</span>
              <strong className="tabular-nums">
                {status.ai.requestsLastMinute}/{status.ai.requestsPerMinuteLimit} · {status.ai.requestsToday}/{status.ai.requestsPerDayLimit}
              </strong>
            </div>
            <div className="flex justify-between">
              <span className="text-[var(--text-secondary)]">Circuit breaker</span>
              <strong className={status.ai.circuitOpen ? 'text-red-400' : 'text-emerald-400'}>
                {status.ai.circuitOpen ? 'OPEN' : 'CLOSED'}
              </strong>
            </div>
          </section>
        </div>
      )}

      {/* Multi-Provider Free-Tier Health & Quota Dashboard */}
      <section className="surface-card rounded-2xl p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-sm font-bold flex items-center gap-2">
              <Globe className="h-4 w-4 text-emerald-400" />
              Cricket Data Providers (Free Tiers Only)
            </h2>
            <p className="text-[11px] text-[var(--text-secondary)]">
              Poll interval: {providersQuery.data?.pollIntervalSeconds ?? 300}s · Shared DB quota protection · Zero paid endpoints called
            </p>
          </div>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Triggered real-match sync.', () => api.adminSyncRealMatches().then(() => providersQuery.refetch()))}
            className="min-h-[38px] px-3 rounded-xl surface-card hover:bg-white/5 text-xs font-semibold inline-flex items-center gap-1.5"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${providersQuery.isFetching ? 'animate-spin' : ''}`} />
            Sync Now
          </button>
        </div>

        <div className="grid sm:grid-cols-2 gap-3">
          {(providersQuery.data?.providers ?? []).map((p) => {
            const pct = p.dailyLimit > 0 ? Math.min(100, Math.round((p.dailyUsed / p.dailyLimit) * 100)) : 0;
            const badgeStyle =
              p.status === 'HEALTHY' ? 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30'
                : p.status === 'ARCHIVE_ONLY' ? 'bg-sky-500/15 text-sky-300 border-sky-400/30'
                : p.status === 'DEGRADED' || p.status === 'COOLDOWN' ? 'bg-amber-500/15 text-amber-400 border-amber-500/30'
                : p.status === 'QUOTA_EXHAUSTED' ? 'bg-red-500/15 text-red-400 border-red-500/30'
                : 'bg-slate-500/15 text-slate-400 border-slate-500/30';
            return (
              <div key={p.name} className="rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)]/40 p-3.5 space-y-2 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <strong className="text-sm">{p.name}</strong>
                  <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold border ${badgeStyle}`}>{p.status}</span>
                </div>
                {p.dailyLimit > 0 ? (
                  <div className="space-y-1">
                    <div className="flex justify-between text-[11px] tabular-nums">
                      <span className="text-[var(--text-secondary)]">Daily quota</span>
                      <strong>{p.dailyUsed}/{p.dailyLimit} ({p.dailyRemaining} left)</strong>
                    </div>
                    <div className="h-1.5 rounded-full bg-black/30 overflow-hidden">
                      <div
                        className={`h-full rounded-full ${pct >= 90 ? 'bg-red-400' : pct >= 70 ? 'bg-amber-400' : 'bg-emerald-400'}`}
                        style={{ width: `${pct}%` }}
                      />
                    </div>
                  </div>
                ) : (
                  <p className="text-[11px] text-sky-300">Unlimited static archive (offline JSON only)</p>
                )}
                <div className="flex flex-wrap gap-1">
                  {p.capabilities.slice(0, 6).map((cap) => (
                    <span key={cap} className="px-1.5 py-0.5 rounded bg-black/25 text-[9px] font-mono text-[var(--text-secondary)]">
                      {cap}
                    </span>
                  ))}
                </div>
                <div className="flex justify-between text-[10px] text-[var(--text-secondary)] tabular-nums">
                  <span>Avg: {p.avgLatencyMs}ms</span>
                  <span>Errors: {p.errorCount} · 429s: {p.rateLimit429Count}</span>
                </div>
                <p className="text-[10px] text-[var(--text-secondary)] leading-snug">{p.limitations}</p>
                {p.lastError && <p className="text-[10px] text-amber-400 truncate">Last error: {p.lastError}</p>}
              </div>
            );
          })}
        </div>
      </section>
    </div>
  );
}
