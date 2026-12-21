import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Trophy, Lock, CheckCircle2, Sparkles, Share2 } from 'lucide-react';
import { api, ApiClientError } from '../../lib/api';
import { useMatchStore } from '../../store/matchStore';
import type { PredictionBucket } from '../../types/api';

const BUCKETS: { value: PredictionBucket; label: string; sub: string }[] = [
  { value: '0-5', label: '0–5', sub: 'Tight over' },
  { value: '6-10', label: '6–10', sub: 'Balanced over' },
  { value: '11+', label: '11+', sub: 'Big over' },
];

export function PredictTab({ matchId }: { matchId: string }) {
  const { user, openAuthModal, predictionWindow, setPredictionWindow, leaderboard, setLeaderboard } = useMatchStore();
  const queryClient = useQueryClient();
  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'ok' | 'err'; msg: string } | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const windowQuery = useQuery({
    queryKey: ['prediction-window', matchId],
    queryFn: () => api.getWindow(matchId),
    refetchInterval: 10_000,
  });

  const lbQuery = useQuery({
    queryKey: ['leaderboard', matchId, user?.id],
    queryFn: () => api.getLeaderboard(matchId),
    refetchInterval: 10_000,
  });

  const myPredsQuery = useQuery({
    queryKey: ['my-predictions', matchId, user?.id],
    queryFn: () => api.myPredictions(matchId),
    enabled: Boolean(user),
    refetchInterval: 5000,
  });

  useEffect(() => {
    if (windowQuery.data) setPredictionWindow(windowQuery.data);
  }, [windowQuery.data, setPredictionWindow]);

  useEffect(() => {
    if (lbQuery.data) setLeaderboard(lbQuery.data);
  }, [lbQuery.data, setLeaderboard]);

  // Show result toast when latest scored prediction changes
  const latestScored = myPredsQuery.data?.find((p) => p.status === 'SCORED');
  useEffect(() => {
    if (latestScored) {
      setToast(`Over ${latestScored.over}: ${latestScored.actualRuns} runs (${latestScored.actualBucket}) — +${latestScored.points} pts!`);
      const t = setTimeout(() => setToast(null), 5000);
      return () => clearTimeout(t);
    }
  }, [latestScored?.id, latestScored?.status]);

  const win = predictionWindow ?? windowQuery.data;
  const lb = lbQuery.data ?? leaderboard;

  const existingForTarget = myPredsQuery.data?.find(
    (p) => win && p.gameNo === win.gameNo && p.innings === win.innings && p.over === win.over
  );

  const submitBucket = async (bucket: PredictionBucket) => {
    if (!user) {
      openAuthModal('Sign in to lock your over prediction and climb the leaderboard.');
      return;
    }
    if (!win) return;
    setSubmitting(true);
    setFeedback(null);
    try {
      await api.placePrediction(matchId, win.innings, win.over, bucket);
      setFeedback({ kind: 'ok', msg: `Locked "${bucket}" for Innings ${win.innings}, Over ${win.over}!` });
      void queryClient.invalidateQueries({ queryKey: ['my-predictions', matchId] });
      void queryClient.invalidateQueries({ queryKey: ['leaderboard', matchId] });
    } catch (err) {
      setFeedback({
        kind: 'err',
        msg: err instanceof ApiClientError ? err.message : 'Failed to place prediction.',
      });
    } finally {
      setSubmitting(false);
    }
  };

  const shareResult = async () => {
    const rank = lb?.currentUser?.rank;
    const pts = lb?.currentUser?.points ?? 0;
    const text = `I'm ${rank ? `ranked #${rank} ` : ''}on Krikbuzz Live with ${pts} prediction points!`;
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // clipboard unavailable
    }
  };

  const progressPct = win ? Math.min(100, (win.currentOverLegalBalls / 6) * 100) : 0;

  return (
    <div className="space-y-4">
      {toast && (
        <div role="status" className="surface-card rounded-xl px-4 py-2.5 border-l-4 border-l-emerald-400 text-sm font-semibold flex items-center gap-2">
          <Sparkles className="h-4 w-4 text-emerald-400 shrink-0" />
          <span>{toast}</span>
        </div>
      )}

      {/* Active prediction window */}
      <section className="surface-card rounded-2xl p-4 sm:p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <div className="text-xs font-bold uppercase tracking-wider text-emerald-400">Next Over Prediction</div>
            <h3 className="text-lg sm:text-xl font-bold font-[var(--font-display)] mt-0.5">
              {win ? `Innings ${win.innings} · Over ${win.over}` : 'Loading window…'}
              {win && <span className="text-xs font-normal text-[var(--text-secondary)] ml-2">Game #{win.gameNo}</span>}
            </h3>
          </div>
          <span className="text-[11px] font-semibold px-2.5 py-1 rounded-full bg-emerald-500/15 text-emerald-400">
            Exact 10 · Adjacent 3 · Miss 0
          </span>
        </div>

        {/* Current over progress bar showing lock countdown */}
        <div>
          <div className="flex justify-between text-[11px] text-[var(--text-secondary)] mb-1">
            <span>Current over progress (locks on ball 1 of over {win?.over ?? '—'})</span>
            <span className="font-mono tabular-nums">{win?.currentOverLegalBalls ?? 0}/6 balls</span>
          </div>
          <div className="h-2 rounded-full bg-[var(--bg-elevated)] overflow-hidden">
            <div
              className="h-full bg-gradient-to-r from-emerald-500 to-amber-400 transition-all duration-300"
              style={{ width: `${progressPct}%` }}
            />
          </div>
        </div>

        {existingForTarget ? (
          <div className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 p-3.5 flex items-center gap-2.5 text-sm">
            <Lock className="h-4 w-4 text-emerald-400 shrink-0" />
            <span>
              Prediction locked: <strong>{existingForTarget.bucket} runs</strong> for Over {existingForTarget.over}. Wait for the over to finish!
            </span>
          </div>
        ) : (
          <div className="grid grid-cols-3 gap-2.5">
            {BUCKETS.map((b) => (
              <button
                key={b.value}
                type="button"
                disabled={submitting || !win}
                onClick={() => void submitBucket(b.value)}
                className="min-h-[72px] rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] hover:border-emerald-400 hover:bg-emerald-500/15 active:scale-[0.98] disabled:opacity-50 transition flex flex-col items-center justify-center p-2"
              >
                <span className="text-xl font-black font-[var(--font-display)] tabular-nums">{b.label}</span>
                <span className="text-[11px] text-[var(--text-secondary)] mt-0.5">{b.sub}</span>
              </button>
            ))}
          </div>
        )}

        {feedback && (
          <div
            role="status"
            className={`rounded-xl px-3.5 py-2 text-sm flex items-center gap-2 ${
              feedback.kind === 'ok'
                ? 'bg-emerald-500/15 text-emerald-400 border border-emerald-500/30'
                : 'bg-red-500/15 text-red-400 border border-red-500/30'
            }`}
          >
            {feedback.kind === 'ok' && <CheckCircle2 className="h-4 w-4 shrink-0" />}
            <span>{feedback.msg}</span>
          </div>
        )}
      </section>

      {/* Live Leaderboard */}
      <section className="surface-card rounded-2xl overflow-hidden">
        <div className="px-4 py-3 flex items-center justify-between border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]/50">
          <div className="flex items-center gap-2 text-sm font-bold">
            <Trophy className="h-4 w-4 text-amber-400" />
            Live Leaderboard
          </div>
          {user && (
            <button
              type="button"
              onClick={() => void shareResult()}
              className="min-h-[34px] px-2.5 rounded-lg text-xs font-semibold border border-[var(--border-subtle)] hover:bg-white/5 inline-flex items-center gap-1"
            >
              <Share2 className="h-3.5 w-3.5" />
              {copied ? 'Copied!' : 'Share'}
            </button>
          )}
        </div>

        {lb?.leaderboard && lb.leaderboard.length > 0 ? (
          <ol className="divide-y divide-[var(--border-subtle)]">
            {lb.leaderboard.map((row) => (
              <li
                key={row.userId}
                className={`px-4 py-2.5 flex items-center justify-between text-sm ${
                  user?.id === row.userId ? 'bg-emerald-500/10' : ''
                }`}
              >
                <div className="flex items-center gap-3 min-w-0">
                  <span className="w-6 text-center font-mono font-bold text-xs text-[var(--text-secondary)]">
                    #{row.rank}
                  </span>
                  <span className="font-semibold truncate">{row.name}</span>
                </div>
                <div className="flex items-center gap-3 tabular-nums text-xs">
                  <span className="text-[var(--text-secondary)]">{row.exactHits} exact</span>
                  <span className="font-bold text-emerald-400 text-sm">{row.points} pts</span>
                </div>
              </li>
            ))}
          </ol>
        ) : (
          <div className="p-6 text-center text-sm text-[var(--text-secondary)]">
            No scored predictions yet. Be the first on the board!
          </div>
        )}

        {lb?.currentUser && lb.currentUser.rank > 20 && (
          <div className="px-4 py-2.5 bg-emerald-500/15 border-t border-emerald-500/30 flex items-center justify-between text-sm">
            <span>Your rank: <strong>#{lb.currentUser.rank}</strong> ({lb.currentUser.name})</span>
            <strong className="text-emerald-400">{lb.currentUser.points} pts</strong>
          </div>
        )}
      </section>

      {/* User history */}
      {user && myPredsQuery.data && myPredsQuery.data.length > 0 && (
        <section className="surface-card rounded-2xl p-4">
          <h3 className="text-sm font-bold mb-2">Your Predictions</h3>
          <div className="space-y-1.5 text-xs">
            {myPredsQuery.data.slice(0, 8).map((p) => (
              <div key={p.id} className="flex items-center justify-between py-1.5 border-b border-[var(--border-subtle)] last:border-0">
                <span className="tabular-nums">
                  G{p.gameNo} · Inn {p.innings} · Over {p.over} — <strong>{p.bucket}</strong>
                </span>
                <span className={`font-semibold tabular-nums ${
                  p.status === 'SCORED'
                    ? (p.points === 10 ? 'text-emerald-400' : p.points === 3 ? 'text-amber-400' : 'text-[var(--text-secondary)]')
                    : 'text-sky-400'
                }`}>
                  {p.status === 'SCORED' ? `${p.actualRuns} runs (+${p.points})` : p.status}
                </span>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
