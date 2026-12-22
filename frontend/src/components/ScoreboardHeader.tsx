import { Radio, Sun, Moon, Users, LogOut, LogIn, Shield } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useMatchStore } from '../store/matchStore';
import type { MatchScorecard, MatchSummary } from '../types/api';

interface ScoreboardProps {
  match: MatchSummary | undefined;
  scorecard: MatchScorecard | undefined;
  lastUpdatedAt: Date | null;
}

function ballBadgeClass(badge: string): string {
  if (badge === 'W') return 'bg-red-500 text-white border-red-400';
  if (badge === '6') return 'bg-amber-400 text-slate-950 border-amber-300';
  if (badge === '4') return 'bg-emerald-500 text-slate-950 border-emerald-400';
  if (badge.startsWith('Wd') || badge.startsWith('Nb')) return 'bg-sky-500/20 text-sky-300 border-sky-400/40';
  if (badge === '0') return 'bg-[var(--bg-elevated)] text-[var(--text-secondary)] border-[var(--border-subtle)]';
  return 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30';
}

export function ScoreboardHeader({ match, scorecard, lastUpdatedAt }: ScoreboardProps) {
  const {
    connectionState,
    latencyMs,
    presenceCount,
    balls,
    theme,
    toggleTheme,
    user,
    logout,
    openAuthModal,
    flashEvent,
  } = useMatchStore();

  const latestBall = balls.length > 0 ? balls[balls.length - 1] : null;
  const activeCard = scorecard?.innings?.[scorecard.innings.length - 1];

  const runs = latestBall?.score.runs ?? activeCard?.runs ?? match?.score.runs ?? 0;
  const wickets = latestBall?.score.wickets ?? activeCard?.wickets ?? match?.score.wickets ?? 0;
  const overs = latestBall?.score.overs ?? activeCard?.overs ?? match?.score.overs ?? '0.0';
  const runRate = latestBall?.score.runRate ?? activeCard?.runRate ?? match?.score.runRate ?? 0;
  const target = latestBall?.score.target ?? activeCard?.target ?? match?.score.target ?? null;
  const reqRate = latestBall?.score.requiredRunRate ?? activeCard?.requiredRunRate ?? match?.score.requiredRunRate ?? null;

  const strikerName = scorecard?.currentStriker ?? latestBall?.striker ?? '—';
  const nonStrikerName = scorecard?.currentNonStriker ?? latestBall?.nonStriker ?? '—';
  const bowlerName = scorecard?.currentBowler ?? latestBall?.bowler ?? '—';

  const strikerStats = activeCard?.batting.find((b) => b.player === strikerName);
  const nonStrikerStats = activeCard?.batting.find((b) => b.player === nonStrikerName);
  const bowlerStats = activeCard?.bowling.find((b) => b.bowler === bowlerName);

  const lastSix = scorecard?.lastSixBadges?.length
    ? scorecard.lastSixBadges
    : balls.slice(-6).map((b) => {
        if (b.wicketType) return 'W';
        if (b.extraType === 'wide') return b.extras > 1 ? `Wd+${b.extras - 1}` : 'Wd';
        if (b.extraType === 'no_ball') return b.runsBat > 0 ? `Nb+${b.runsBat}` : 'Nb';
        if (b.extraType === 'bye') return `${b.extras}B`;
        if (b.extraType === 'leg_bye') return `${b.extras}Lb`;
        return String(b.runsBat);
      });

  const connColor =
    connectionState === 'live'
      ? 'text-emerald-400 bg-emerald-500/15 border-emerald-500/30'
      : connectionState === 'reconnecting'
        ? 'text-amber-400 bg-amber-500/15 border-amber-500/30'
        : 'text-red-400 bg-red-500/15 border-red-500/30';

  const connLabel =
    connectionState === 'live' ? 'Live' : connectionState === 'reconnecting' ? 'Reconnecting' : 'Offline';

  return (
    <header className="sticky top-0 z-30 border-b border-[var(--border-subtle)] bg-[var(--bg-stadium)]/92 backdrop-blur-md">
      <div className="max-w-5xl mx-auto px-3 sm:px-4 pt-2.5 pb-2.5">
        {/* Top bar: brand + live pill + presence + theme + auth */}
        <div className="flex items-center justify-between gap-2 mb-2">
          <div className="flex items-center gap-2 min-w-0">
            <Link to="/" className="font-bold text-base sm:text-lg tracking-tight font-[var(--font-display)] flex items-center gap-1.5 shrink-0">
              <span className="inline-block h-2.5 w-2.5 rounded-full bg-emerald-400 shadow-[0_0_10px_#10b981]" />
              <span>Krikbuzz<span className="text-emerald-400">Live</span></span>
            </Link>
            <span className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold border ${connColor}`}>
              <Radio className="h-3 w-3" aria-hidden="true" />
              {connLabel}
              {latencyMs !== null && connectionState === 'live' && (
                <span className="font-mono tabular-nums opacity-85 ml-0.5">{latencyMs}ms</span>
              )}
            </span>
            <span className="hidden sm:inline-flex items-center gap-1 text-xs text-[var(--text-secondary)]">
              <Users className="h-3.5 w-3.5" aria-hidden="true" />
              <span className="tabular-nums">{presenceCount}</span>
            </span>
          </div>

          <div className="flex items-center gap-1.5">
            {user?.role === 'ADMIN' && (
              <Link
                to="/admin"
                aria-label="Admin console"
                className="min-h-[38px] px-2.5 rounded-lg inline-flex items-center gap-1 text-xs font-semibold border border-amber-400/40 text-amber-400 hover:bg-amber-400/10"
              >
                <Shield className="h-3.5 w-3.5" />
                <span className="hidden sm:inline">Admin</span>
              </Link>
            )}
            <button
              type="button"
              onClick={toggleTheme}
              aria-label={`Switch to ${theme === 'dark' ? 'light' : 'dark'} theme`}
              className="min-h-[38px] min-w-[38px] rounded-lg inline-flex items-center justify-center border border-[var(--border-subtle)] hover:bg-white/5 transition"
            >
              {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>
            {user ? (
              <button
                type="button"
                onClick={logout}
                aria-label="Log out"
                className="min-h-[38px] px-2.5 rounded-lg inline-flex items-center gap-1 text-xs font-medium border border-[var(--border-subtle)] hover:bg-white/5 transition"
              >
                <span className="hidden sm:inline max-w-[96px] truncate">{user.name}</span>
                <LogOut className="h-3.5 w-3.5" />
              </button>
            ) : (
              <button
                type="button"
                onClick={() => openAuthModal('Sign in to predict overs, chat live, and ask the match.')}
                className="min-h-[38px] px-3 rounded-lg inline-flex items-center gap-1.5 text-xs font-bold bg-emerald-500 text-slate-950 hover:bg-emerald-400 transition"
              >
                <LogIn className="h-3.5 w-3.5" />
                <span>Sign in</span>
              </button>
            )}
          </div>
        </div>

        {/* Sticky compact scoreboard */}
        <div className="surface-card rounded-2xl px-3.5 py-2.5 sm:px-4 sm:py-3 relative overflow-hidden">
          {flashEvent && (
            <div
              key={flashEvent.id}
              aria-hidden="true"
              className={`event-flash pointer-events-none absolute right-3 top-2 px-3 py-1 rounded-full text-xs font-black tracking-wider uppercase ${
                flashEvent.kind === 'wicket'
                  ? 'bg-red-500 text-white'
                  : flashEvent.kind === 'six'
                    ? 'bg-amber-400 text-slate-950'
                    : 'bg-emerald-400 text-slate-950'
              }`}
            >
              {flashEvent.label}
            </div>
          )}

          <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2 text-xs text-[var(--text-secondary)]">
                <span className="px-1.5 py-0.5 rounded bg-amber-400/20 text-amber-300 border border-amber-400/40 text-[9px] font-black uppercase tracking-wider">
                  DEMO
                </span>
                <span className="font-semibold text-emerald-400 uppercase tracking-wide">
                  {activeCard?.battingTeamName ?? match?.teamHome.name ?? 'Loading…'}
                </span>
                <span>vs {activeCard?.bowlingTeamName ?? match?.teamAway.shortName ?? ''}</span>
                {scorecard && (
                  <span className="hidden sm:inline opacity-75">• Game #{scorecard.gameNo} • Inn {scorecard.currentInnings}</span>
                )}
              </div>
              <div className="flex items-baseline gap-2.5 mt-0.5">
                <span className="text-3xl sm:text-4xl font-bold font-[var(--font-display)] tabular-nums tracking-tight">
                  {runs}/{wickets}
                </span>
                <span className="text-sm sm:text-base font-mono tabular-nums text-[var(--text-secondary)]">
                  ({overs})
                </span>
                {scorecard?.nextBallFreeHit && (
                  <span className="px-2 py-0.5 rounded text-[10px] font-black uppercase bg-amber-400/20 text-amber-300 border border-amber-400/40">
                    Free Hit
                  </span>
                )}
              </div>
            </div>

            <div className="flex items-center gap-3 text-xs sm:text-sm tabular-nums font-mono">
              <div>
                <span className="text-[var(--text-secondary)] mr-1">CRR</span>
                <span className="font-bold">{runRate.toFixed(2)}</span>
              </div>
              {target !== null && (
                <>
                  <div>
                    <span className="text-[var(--text-secondary)] mr-1">TGT</span>
                    <span className="font-bold text-amber-400">{target}</span>
                  </div>
                  <div>
                    <span className="text-[var(--text-secondary)] mr-1">RRR</span>
                    <span className="font-bold text-emerald-400">{(reqRate ?? 0).toFixed(2)}</span>
                  </div>
                </>
              )}
            </div>
          </div>

          {/* Batters, bowler, and last 6 balls */}
          <div className="mt-2 pt-2 border-t border-[var(--border-subtle)] flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2 text-xs">
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
              <span className="tabular-nums">
                <span className="font-semibold">{strikerName}*</span>{' '}
                <span className="text-[var(--text-secondary)]">
                  {strikerStats ? `${strikerStats.runs}(${strikerStats.balls})` : '0(0)'}
                </span>
              </span>
              <span className="tabular-nums opacity-85">
                <span className="font-medium">{nonStrikerName}</span>{' '}
                <span className="text-[var(--text-secondary)]">
                  {nonStrikerStats ? `${nonStrikerStats.runs}(${nonStrikerStats.balls})` : '0(0)'}
                </span>
              </span>
              <span className="text-[var(--text-secondary)] tabular-nums">
                Bowl: <span className="text-[var(--text-primary)] font-medium">{bowlerName}</span>{' '}
                {bowlerStats ? `${bowlerStats.wickets}/${bowlerStats.runs} (${bowlerStats.overs})` : ''}
              </span>
            </div>

            <div className="flex items-center gap-1" aria-label="Last 6 deliveries">
              {lastSix.map((badge, idx) => (
                <span
                  key={`${idx}-${badge}`}
                  className={`inline-flex items-center justify-center min-w-[26px] h-6 px-1 rounded-md border text-[11px] font-bold font-mono tabular-nums ${ballBadgeClass(badge)}`}
                >
                  {badge}
                </span>
              ))}
              {connectionState === 'offline' && lastUpdatedAt && (
                <span className="ml-2 text-[10px] text-amber-400">
                  Cached {lastUpdatedAt.toLocaleTimeString()}
                </span>
              )}
            </div>
          </div>
        </div>
      </div>
    </header>
  );
}
