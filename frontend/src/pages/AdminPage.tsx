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
        <div className="surface-card rounded-lg p-6 max-w-md w-full text-center space-y-4">
          <h1 className="text-2xl font-bold font-[var(--font-display)] uppercase tracking-wide">Admin Console</h1>
          <p className="text-sm text-[var(--text-secondary)]">
            Sign in with an administrator account to control the simulator and inspect live metrics.
          </p>
          <div className="flex gap-2 justify-center">
            <Link to="/" className="min-h-[44px] px-4 rounded-md border border-[var(--border-subtle)] inline-flex items-center text-xs font-bold uppercase tracking-wider hover:bg-[var(--bg-elevated)] transition">
              Back to Match
            </Link>
            <button
              type="button"
              onClick={() => openAuthModal('Administrator credentials required.')}
              className="min-h-[44px] px-4 rounded-md bg-[var(--text-primary)] text-[var(--bg-stadium)] text-xs font-bold uppercase tracking-wider hover:opacity-90 transition"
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
    <div className="max-w-5xl mx-auto p-4 sm:p-6 space-y-4">
      <div className="flex items-center justify-between gap-2 pb-3 border-b border-[var(--border-subtle)]">
        <div className="flex items-center gap-3">
          <Link to="/" aria-label="Back to match" className="min-h-[40px] min-w-[40px] rounded-md surface-card inline-flex items-center justify-center hover:bg-[var(--bg-elevated)] transition">
            <ArrowLeft className="h-4 w-4" />
          </Link>
          <div>
            <h1 className="text-2xl font-bold font-[var(--font-display)] uppercase tracking-wide leading-none">Admin Operations</h1>
            <p className="text-xs font-mono text-[var(--text-secondary)] mt-1">Simulator · Connections · Provider Quotas · AI Budget</p>
          </div>
        </div>
      </div>

      {/* Simulator Controls */}
      <section className="surface-card rounded-lg p-4 space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide flex items-center gap-2">
            <Activity className="h-4 w-4 text-[var(--accent-turf)]" />
            Match Simulator (<code className="font-mono text-xs normal-case">demo</code>)
          </h2>
          <span className={`px-2 py-0.5 rounded-sm text-[10px] font-bold uppercase tracking-wider border ${
            status?.simulatorPaused
              ? 'bg-[#D8A95A]/15 text-[var(--accent-amber)] border-[#D8A95A]/40'
              : 'bg-[var(--accent-turf-soft)] text-[var(--accent-turf)] border-[var(--accent-turf)]/40'
          }`}>
            {status?.simulatorPaused ? 'Paused' : 'Running'}
          </span>
        </div>

        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Simulator paused.', () => api.adminPause())}
            className="min-h-[40px] px-3.5 rounded-md bg-[#D8A95A] text-[#101820] font-bold uppercase tracking-wider text-xs inline-flex items-center gap-1.5 hover:opacity-90 transition"
          >
            <Pause className="h-3.5 w-3.5" /> Pause
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Simulator resumed.', () => api.adminResume())}
            className="min-h-[40px] px-3.5 rounded-md bg-[var(--text-primary)] text-[var(--bg-stadium)] font-bold uppercase tracking-wider text-xs inline-flex items-center gap-1.5 hover:opacity-90 transition"
          >
            <Play className="h-3.5 w-3.5" /> Resume
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Stepped 1 ball.', () => api.simulate('demo', 1))}
            className="min-h-[40px] px-3.5 rounded-md border border-[var(--border-subtle)] bg-[var(--bg-elevated)] hover:opacity-85 font-semibold text-xs inline-flex items-center gap-1.5 transition"
          >
            <StepForward className="h-3.5 w-3.5" /> Step 1 Ball
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Stepped 6 balls (1 over).', () => api.simulate('demo', 6))}
            className="min-h-[40px] px-3.5 rounded-md border border-[var(--border-subtle)] bg-[var(--bg-elevated)] hover:opacity-85 font-semibold text-xs inline-flex items-center gap-1.5 transition"
          >
            <StepForward className="h-3.5 w-3.5" /> Step 1 Over
          </button>
        </div>

        {msg && <p role="status" className="text-xs font-mono text-[var(--accent-turf)]">{msg}</p>}
      </section>

      {/* Metrics grid */}
      {status && (
        <div className="grid sm:grid-cols-2 gap-4">
          <section className="surface-card rounded-lg p-4 space-y-2 text-xs">
            <h2 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide flex items-center gap-2 border-b border-[var(--border-subtle)] pb-2">
              <Users className="h-4 w-4 text-[var(--accent-turf)]" />
              Realtime &amp; Leadership
            </h2>
            <div className="flex justify-between py-0.5">
              <span className="text-[var(--text-secondary)]">WebSocket connections</span>
              <strong className="font-mono tabular-nums">{status.wsConnections}</strong>
            </div>
            <div className="flex justify-between py-0.5">
              <span className="text-[var(--text-secondary)]">Simulator leader</span>
              <strong className="font-mono">{status.simulatorLeader ? 'YES' : 'STANDBY'}</strong>
            </div>
            <div className="flex justify-between py-0.5">
              <span className="text-[var(--text-secondary)]">Fencing token</span>
              <strong className="font-mono tabular-nums">{status.fencingToken}</strong>
            </div>
          </section>

          <section className="surface-card rounded-lg p-4 space-y-2 text-xs">
            <h2 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide flex items-center gap-2 border-b border-[var(--border-subtle)] pb-2">
              <Cpu className="h-4 w-4 text-[var(--accent-amber)]" />
              Gemini AI Usage
            </h2>
            <div className="flex justify-between py-0.5">
              <span className="text-[var(--text-secondary)]">Mode</span>
              <strong className="font-mono">{status.ai.configured ? 'Live Gemini' : 'Template Fallback'}</strong>
            </div>
            <div className="flex justify-between py-0.5">
              <span className="text-[var(--text-secondary)]">Fast / Smart</span>
              <span className="font-mono">{status.ai.fastModel} / {status.ai.smartModel}</span>
            </div>
            <div className="flex justify-between py-0.5">
              <span className="text-[var(--text-secondary)]">RPM / RPD</span>
              <strong className="font-mono tabular-nums">
                {status.ai.requestsLastMinute}/{status.ai.requestsPerMinuteLimit} · {status.ai.requestsToday}/{status.ai.requestsPerDayLimit}
              </strong>
            </div>
            <div className="flex justify-between py-0.5">
              <span className="text-[var(--text-secondary)]">Circuit breaker</span>
              <strong className={`font-mono ${status.ai.circuitOpen ? 'text-[var(--accent-wicket)]' : 'text-[var(--accent-turf)]'}`}>
                {status.ai.circuitOpen ? 'OPEN' : 'CLOSED'}
              </strong>
            </div>
          </section>
        </div>
      )}

      {/* Multi-Provider Free-Tier Health & Quota Dashboard */}
      <section className="surface-card rounded-lg p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-subtle)] pb-3">
          <div>
            <h2 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide flex items-center gap-2">
              <Globe className="h-4 w-4 text-[var(--accent-turf)]" />
              Cricket Data Providers (Free Tiers Only)
            </h2>
            <p className="text-[11px] font-mono text-[var(--text-secondary)]">
              Poll: {providersQuery.data?.pollIntervalSeconds ?? 300}s · Shared DB quota · Zero paid endpoints
            </p>
          </div>
          <button
            type="button"
            disabled={busy}
            onClick={() => void runAction('Triggered real-match sync.', () => api.adminSyncRealMatches().then(() => providersQuery.refetch()))}
            className="min-h-[36px] px-3 rounded-md border border-[var(--border-subtle)] bg-[var(--bg-elevated)] hover:opacity-85 text-xs font-bold uppercase tracking-wider inline-flex items-center gap-1.5 transition"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${providersQuery.isFetching ? 'animate-spin' : ''}`} />
            Sync Now
          </button>
        </div>

        <div className="grid sm:grid-cols-2 gap-3">
          {(providersQuery.data?.providers ?? []).map((p) => {
            const pct = p.dailyLimit > 0 ? Math.min(100, Math.round((p.dailyUsed / p.dailyLimit) * 100)) : 0;
            const badgeStyle =
              p.status === 'HEALTHY' ? 'bg-[var(--accent-turf-soft)] text-[var(--accent-turf)] border-[var(--accent-turf)]/40'
                : p.status === 'ARCHIVE_ONLY' ? 'bg-[var(--bg-elevated)] text-[var(--text-secondary)] border-[var(--border-subtle)]'
                : p.status === 'DEGRADED' || p.status === 'COOLDOWN' ? 'bg-[#D8A95A]/15 text-[var(--accent-amber)] border-[#D8A95A]/40'
                : p.status === 'QUOTA_EXHAUSTED' ? 'bg-[#D94C3D]/15 text-[var(--accent-wicket)] border-[#D94C3D]/40'
                : 'bg-[var(--bg-elevated)] text-[var(--text-secondary)] border-[var(--border-subtle)]';
            return (
              <div key={p.name} className="rounded-md border border-[var(--border-subtle)] bg-[var(--bg-elevated)]/50 p-3.5 space-y-2 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <strong className="font-[var(--font-display)] text-base uppercase tracking-wide">{p.name}</strong>
                  <span className={`px-1.5 py-0.5 rounded-sm text-[9px] font-mono font-bold uppercase tracking-wider border ${badgeStyle}`}>{p.status}</span>
                </div>
                {p.dailyLimit > 0 ? (
                  <div className="space-y-1">
                    <div className="flex justify-between text-[11px] font-mono tabular-nums">
                      <span className="text-[var(--text-secondary)]">Daily quota</span>
                      <strong>{p.dailyUsed}/{p.dailyLimit} ({p.dailyRemaining} left)</strong>
                    </div>
                    <div className="h-1.5 rounded-sm bg-[var(--bg-stadium)] overflow-hidden">
                      <div
                        className={`h-full ${pct >= 90 ? 'bg-[#D94C3D]' : pct >= 70 ? 'bg-[#D8A95A]' : 'bg-[var(--accent-turf)]'}`}
                        style={{ width: `${pct}%` }}
                      />
                    </div>
                  </div>
                ) : (
                  <p className="text-[11px] font-mono text-[var(--text-secondary)]">Unlimited static archive (offline JSON only)</p>
                )}
                <div className="flex flex-wrap gap-1">
                  {p.capabilities.slice(0, 6).map((cap) => (
                    <span key={cap} className="px-1.5 py-0.5 rounded-sm bg-[var(--bg-stadium)] border border-[var(--border-subtle)] text-[9px] font-mono text-[var(--text-secondary)]">
                      {cap}
                    </span>
                  ))}
                </div>
                <div className="flex justify-between text-[10px] font-mono text-[var(--text-secondary)] tabular-nums">
                  <span>Avg: {p.avgLatencyMs}ms</span>
                  <span>Errors: {p.errorCount} · 429s: {p.rateLimit429Count}</span>
                </div>
                <p className="text-[10px] text-[var(--text-secondary)] leading-snug">{p.limitations}</p>
                {p.lastError && <p className="text-[10px] text-[var(--accent-amber)] truncate">Last error: {p.lastError}</p>}
              </div>
            );
          })}
        </div>
      </section>
    </div>
  );
}
