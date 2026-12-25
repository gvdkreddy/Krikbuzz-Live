import { Radio, Sun, Moon, Users, LogIn } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useMatchStore } from '../store/matchStore';
import { ProfileMenu } from './ProfileMenu';
import type { MatchScorecard, MatchSummary } from '../types/api';

interface ScoreboardProps {
  match: MatchSummary | undefined;
  scorecard: MatchScorecard | undefined;
  lastUpdatedAt: Date | null;
  showDemoScoreboard?: boolean;
}

function ballBadgeClass(badge: string): string {
  if (badge === 'W') return 'bg-[#D94C3D] text-white border-[#D94C3D]';
  if (badge === '6') return 'bg-[#D8A95A] text-[#101820] border-[#D8A95A]';
  if (badge === '4') return 'bg-[#B5C99A] text-[#101820] border-[#B5C99A]';
  if (badge.startsWith('Wd') || badge.startsWith('Nb')) return 'bg-[var(--bg-elevated)] text-[var(--text-primary)] border-[var(--border-subtle)]';
  if (badge === '0') return 'bg-transparent text-[var(--text-secondary)] border-[var(--border-subtle)]';
  return 'bg-[var(--bg-elevated)] text-[var(--text-primary)] border-[var(--border-subtle)]';
}

export function ScoreboardHeader({ match, scorecard, lastUpdatedAt, showDemoScoreboard = true }: ScoreboardProps) {
  const {
    connectionState,
    latencyMs,
    presenceCount,
    balls,
    theme,
    toggleTheme,
    user,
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
      ? 'text-[#F1EFE8] bg-[#D94C3D] border-[#D94C3D]'
      : connectionState === 'reconnecting'
        ? 'text-[#101820] bg-[#D8A95A] border-[#D8A95A]'
        : 'text-[var(--text-secondary)] bg-[var(--bg-elevated)] border-[var(--border-subtle)]';

  const connLabel =
    connectionState === 'live' ? 'Live' : connectionState === 'reconnecting' ? 'Reconnecting' : 'Offline';

  return (
    <header className="sticky top-0 z-30 border-b border-[var(--border-subtle)] bg-[var(--bg-stadium)]">
      <div className="max-w-6xl mx-auto px-3 sm:px-4 pt-2 pb-2">
        {/* Top broadcast masthead — zero collision down to 320px */}
        <div className={`flex items-center justify-between gap-2 ${showDemoScoreboard ? 'pb-2 border-b border-[var(--border-subtle)]' : ''}`}>
          <div className="flex items-center gap-2 sm:gap-3 min-w-0 shrink">
            <Link to="/" className="font-extrabold text-base sm:text-xl tracking-tight font-[var(--font-display)] uppercase flex items-center gap-1.5 sm:gap-2 shrink-0 leading-none whitespace-nowrap">
              <span className="inline-block h-4 w-1.5 bg-[#D94C3D] rounded-[1px] shrink-0" aria-hidden="true" />
              <span>Krikbuzz<span className="text-[var(--accent-turf)] ml-1 font-bold">Live</span></span>
            </Link>
            {showDemoScoreboard && (
              <span className={`hidden min-[380px]:inline-flex items-center gap-1 px-1.5 sm:px-2 py-0.5 rounded-sm text-[10px] font-bold uppercase tracking-wider border shrink-0 whitespace-nowrap ${connColor}`}>
                <Radio className="h-2.5 w-2.5 shrink-0" aria-hidden="true" />
                <span>{connLabel}</span>
                {latencyMs !== null && connectionState === 'live' && (
                  <span className="hidden sm:inline font-mono tabular-nums opacity-90 ml-0.5">{latencyMs}ms</span>
                )}
              </span>
            )}
            {showDemoScoreboard && (
              <span className="hidden sm:inline-flex items-center gap-1 text-[11px] text-[var(--text-secondary)] font-mono shrink-0">
                <Users className="h-3 w-3" aria-hidden="true" />
                <span className="tabular-nums">{presenceCount}</span>
              </span>
            )}
          </div>

          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={toggleTheme}
              aria-label={`Switch to ${theme === 'dark' ? 'light' : 'dark'} theme`}
              className="min-h-[36px] min-w-[36px] rounded-md inline-flex items-center justify-center border border-[var(--border-subtle)] hover:bg-[var(--bg-elevated)] transition shrink-0"
            >
              {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>
            {user ? (
              <ProfileMenu />
            ) : (
              <button
                type="button"
                onClick={() => openAuthModal('Sign in to predict overs, chat live, and ask the match.')}
                className="min-h-[36px] px-2.5 sm:px-3 rounded-md inline-flex items-center gap-1.5 text-[11px] sm:text-xs font-bold uppercase tracking-wider bg-[var(--text-primary)] text-[var(--bg-stadium)] hover:opacity-90 transition whitespace-nowrap shrink-0"
              >
                <LogIn className="h-3.5 w-3.5 shrink-0" />
                <span>Sign in</span>
              </button>
            )}
          </div>
        </div>

        {/* Compact broadcast scoreboard strip — shown only inside the DEMO Match Centre */}
        {showDemoScoreboard && (
        <div className="pt-2.5 pb-1 relative">
          {flashEvent && (
            <div
              key={flashEvent.id}
              aria-hidden="true"
              className={`event-flash pointer-events-none absolute right-0 top-2 px-2.5 py-0.5 rounded-sm text-[11px] font-extrabold tracking-widest uppercase ${
                flashEvent.kind === 'wicket'
                  ? 'bg-[#D94C3D] text-white'
                  : flashEvent.kind === 'six'
                    ? 'bg-[#D8A95A] text-[#101820]'
                    : 'bg-[#B5C99A] text-[#101820]'
              }`}
            >
              {flashEvent.label}
            </div>
          )}

          <div className="flex flex-wrap items-end justify-between gap-x-6 gap-y-1.5">
            <div className="flex flex-wrap items-baseline gap-x-3 gap-y-0.5 min-w-0">
              <span className="px-1.5 py-0.5 rounded-sm bg-[#D8A95A] text-[#101820] text-[9px] font-black uppercase tracking-wider self-center">
                Demo
              </span>
              <span className="font-[var(--font-display)] text-lg sm:text-xl font-bold uppercase tracking-wide text-[var(--accent-turf)]">
                {activeCard?.battingTeamName ?? match?.teamHome.name ?? 'Loading…'}
              </span>
              <span className="font-[var(--font-display)] text-3xl sm:text-4xl font-extrabold tabular-nums leading-none tracking-tight">
                {runs}/{wickets}
              </span>
              <span className="text-xs sm:text-sm font-mono tabular-nums text-[var(--text-secondary)]">
                ({overs})
              </span>
              <span className="hidden sm:inline text-xs text-[var(--text-secondary)]">
                vs {activeCard?.bowlingTeamName ?? match?.teamAway.shortName ?? ''}
              </span>
              {scorecard?.nextBallFreeHit && (
                <span className="px-1.5 py-0.5 rounded-sm text-[10px] font-bold uppercase bg-[#D94C3D]/20 text-[#D94C3D] border border-[#D94C3D]/40">
                  Free Hit
                </span>
              )}
            </div>

            <div className="flex items-center gap-4 text-xs font-mono tabular-nums">
              <div>
                <span className="text-[var(--text-secondary)] mr-1">CRR</span>
                <strong className="text-[var(--text-primary)]">{runRate.toFixed(2)}</strong>
              </div>
              {target !== null && (
                <>
                  <div>
                    <span className="text-[var(--text-secondary)] mr-1">TGT</span>
                    <strong className="text-[var(--accent-amber)]">{target}</strong>
                  </div>
                  <div>
                    <span className="text-[var(--text-secondary)] mr-1">RRR</span>
                    <strong className="text-[var(--accent-turf)]">{(reqRate ?? 0).toFixed(2)}</strong>
                  </div>
                </>
              )}
            </div>
          </div>

          <div className="mt-2 pt-1.5 border-t border-[var(--border-subtle)] flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2 text-xs">
            <div className="flex flex-wrap items-center gap-x-4 gap-y-0.5 tabular-nums">
              <span>
                <span className="font-semibold">{strikerName}*</span>{' '}
                <span className="font-mono text-[var(--text-secondary)]">
                  {strikerStats ? `${strikerStats.runs}(${strikerStats.balls})` : '0(0)'}
                </span>
              </span>
              <span className="opacity-85">
                <span className="font-medium">{nonStrikerName}</span>{' '}
                <span className="font-mono text-[var(--text-secondary)]">
                  {nonStrikerStats ? `${nonStrikerStats.runs}(${nonStrikerStats.balls})` : '0(0)'}
                </span>
              </span>
              <span className="text-[var(--text-secondary)]">
                Bowl <span className="text-[var(--text-primary)] font-medium">{bowlerName}</span>{' '}
                <span className="font-mono">{bowlerStats ? `${bowlerStats.wickets}/${bowlerStats.runs} (${bowlerStats.overs})` : ''}</span>
              </span>
            </div>

            <div className="flex items-center gap-1" aria-label="Last 6 deliveries">
              {lastSix.map((badge, idx) => (
                <span
                  key={`${idx}-${badge}`}
                  className={`inline-flex items-center justify-center min-w-[26px] h-6 px-1 rounded-sm border text-[11px] font-bold font-mono tabular-nums ${ballBadgeClass(badge)}`}
                >
                  {badge}
                </span>
              ))}
              {connectionState === 'offline' && lastUpdatedAt && (
                <span className="ml-2 text-[10px] text-[#D8A95A]">
                  Cached {lastUpdatedAt.toLocaleTimeString()}
                </span>
              )}
            </div>
          </div>
        </div>
        )}
      </div>
    </header>
  );
}
