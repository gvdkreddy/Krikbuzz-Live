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
        <div role="status" className="surface-card rounded-md px-4 py-2.5 border-l-[3px] border-l-[var(--accent-turf)] text-sm font-semibold flex items-center gap-2">
          <Sparkles className="h-4 w-4 text-[var(--accent-turf)] shrink-0" />
          <span>{toast}</span>
        </div>
      )}

      {/* Active prediction window */}
      <section className="surface-card rounded-lg p-4 sm:p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-subtle)] pb-3">
          <div>
            <div className="text-[10px] font-bold uppercase tracking-[0.14em] text-[var(--accent-turf)]">Next Over Prediction</div>
            <h3 className="text-xl sm:text-2xl font-bold font-[var(--font-display)] uppercase tracking-wide mt-0.5">
              {win ? `Innings ${win.innings} · Over ${win.over}` : 'Loading window…'}
              {win && <span className="text-xs font-mono font-normal normal-case text-[var(--text-secondary)] ml-2">Game #{win.gameNo}</span>}
            </h3>
          </div>
          <span className="text-[10px] font-mono font-bold uppercase tracking-wider px-2 py-1 rounded-sm bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-[var(--text-secondary)]">
            Exact 10 · Close 3 · Miss 0
          </span>
        </div>

        {/* Current over progress bar showing lock countdown */}
        <div>
          <div className="flex justify-between text-[11px] text-[var(--text-secondary)] mb-1.5">
            <span>Locks on ball 1 of over {win?.over ?? '—'}</span>
            <span className="font-mono tabular-nums">{win?.currentOverLegalBalls ?? 0}/6 balls</span>
          </div>
          <div className="h-1.5 rounded-sm bg-[var(--bg-elevated)] overflow-hidden">
            <div
              className="h-full bg-[var(--accent-turf)] transition-all duration-300"
              style={{ width: `${progressPct}%` }}
            />
          </div>
        </div>

        {existingForTarget ? (
          <div className="rounded-md border-l-[3px] border-l-[var(--accent-turf)] bg-[var(--accent-turf-soft)] px-3.5 py-3 flex items-center gap-2.5 text-sm">
            <Lock className="h-4 w-4 text-[var(--accent-turf)] shrink-0" />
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
                className="min-h-[76px] rounded-md border border-[var(--border-subtle)] bg-[var(--bg-elevated)] hover:border-[var(--accent-turf)] hover:bg-[var(--accent-turf-soft)] disabled:opacity-50 transition flex flex-col items-center justify-center p-2 cursor-pointer"
              >
                <span className="text-2xl font-extrabold font-[var(--font-display)] tabular-nums tracking-wide">{b.label}</span>
                <span className="text-[10px] uppercase tracking-wider text-[var(--text-secondary)] mt-0.5">{b.sub}</span>
              </button>
            ))}
          </div>
        )}

        {feedback && (
          <div
            role="status"
            className={`rounded-md px-3.5 py-2 text-xs font-medium flex items-center gap-2 border ${
              feedback.kind === 'ok'
                ? 'bg-[var(--accent-turf-soft)] text-[var(--accent-turf)] border-[var(--accent-turf)]/40'
                : 'bg-[#D94C3D]/10 text-[var(--accent-wicket)] border-[#D94C3D]/35'
            }`}
          >
            {feedback.kind === 'ok' && <CheckCircle2 className="h-4 w-4 shrink-0" />}
            <span>{feedback.msg}</span>
          </div>
        )}
      </section>

      {/* Live Leaderboard */}
      <section className="surface-card rounded-lg overflow-hidden">
        <div className="px-4 py-2.5 flex items-center justify-between border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]">
          <div className="flex items-center gap-2 font-[var(--font-display)] text-base font-bold uppercase tracking-wide">
            <Trophy className="h-4 w-4 text-[var(--accent-amber)]" />
            Live Leaderboard
          </div>
          {user && (
            <button
              type="button"
              onClick={() => void shareResult()}
              className="min-h-[34px] px-2.5 rounded-md text-xs font-semibold border border-[var(--border-subtle)] hover:bg-[var(--bg-surface)] inline-flex items-center gap-1 transition"
            >
              <Share2 className="h-3.5 w-3.5" />
              {copied ? 'Copied!' : 'Share'}
            </button>
          )}
        </div>

        {lb?.leaderboard && lb.leaderboard.length > 0 ? (
          <>
            <div className="px-4 py-2 flex items-center justify-between text-[10px] font-mono uppercase tracking-wider text-[var(--text-secondary)] border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]/40">
              <div className="flex items-center gap-3">
                <span className="w-7 text-center">Pos</span>
                <span>Fan</span>
              </div>
              <div className="flex items-center gap-5">
                <span>Exact</span>
                <span className="w-14 text-right">Pts</span>
              </div>
            </div>
            <ol className="divide-y divide-[var(--border-subtle)]">
              {lb.leaderboard.map((row) => (
                <li
                  key={row.userId}
                  className={`px-4 py-2.5 flex items-center justify-between text-sm ${
                    user?.id === row.userId ? 'bg-[var(--accent-turf-soft)]' : ''
                  }`}
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <span className={`w-7 text-center font-mono font-bold text-xs tabular-nums ${row.rank <= 3 ? 'text-[var(--accent-amber)]' : 'text-[var(--text-secondary)]'}`}>
                      #{row.rank}
                    </span>
                    <span className="font-semibold truncate">{row.name}</span>
                  </div>
                  <div className="flex items-center gap-5 tabular-nums text-xs">
                    <span className="text-[var(--text-secondary)] font-mono">{row.exactHits}</span>
                    <span className="font-bold font-mono text-[var(--accent-turf)] text-sm w-14 text-right">{row.points} pts</span>
                  </div>
                </li>
              ))}
            </ol>
          </>
        ) : (
          <div className="p-6 text-center text-sm text-[var(--text-secondary)]">
            No scored predictions yet. Be the first on the board!
          </div>
        )}

        {lb?.currentUser && lb.currentUser.rank > 20 && (
          <div className="px-4 py-2.5 bg-[var(--accent-turf-soft)] border-t border-[var(--accent-turf)]/30 flex items-center justify-between text-sm">
            <span>Your rank: <strong className="font-mono">#{lb.currentUser.rank}</strong> ({lb.currentUser.name})</span>
            <strong className="font-mono tabular-nums text-[var(--accent-turf)]">{lb.currentUser.points} pts</strong>
          </div>
        )}
      </section>

      {/* User history */}
      {user && myPredsQuery.data && myPredsQuery.data.length > 0 && (
        <section className="surface-card rounded-lg p-4">
          <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-2">Your Predictions</h3>
          <div className="divide-y divide-[var(--border-subtle)] text-xs">
            {myPredsQuery.data.slice(0, 8).map((p) => (
              <div key={p.id} className="flex items-center justify-between py-2">
                <span className="tabular-nums font-mono">
                  G{p.gameNo} · Inn {p.innings} · O{p.over} — <strong className="text-[var(--text-primary)]">{p.bucket}</strong>
                </span>
                <span className={`font-semibold font-mono tabular-nums ${
                  p.status === 'SCORED'
                    ? (p.points === 10 ? 'text-[var(--accent-turf)]' : p.points === 3 ? 'text-[var(--accent-amber)]' : 'text-[var(--text-secondary)]')
                    : 'text-[var(--text-secondary)]'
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
