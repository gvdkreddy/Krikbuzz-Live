import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { ArrowLeft, Pause, Play, StepForward, Activity, Cpu, Users } from 'lucide-react';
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
    </div>
  );
}
