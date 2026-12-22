import { useEffect } from 'react';
import { useQuery } from '@tanstack/react-query';
import { X, MapPin, Calendar, RefreshCw, AlertCircle, Clock } from 'lucide-react';
import { api } from '../lib/api';
import type { RealMatch } from '../types/api';

interface RealMatchModalProps {
  match: RealMatch;
  onClose: () => void;
}

export function RealMatchModal({ match, onClose }: RealMatchModalProps) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const detailQuery = useQuery({
    queryKey: ['live-cricket-detail', match.id],
    queryFn: () => api.getLiveCricketDetail(match.id),
    staleTime: 300_000,
  });

  const detail = detailQuery.data;
  const teams = detail?.teams?.length ? detail.teams : match.teams;
  const scores = detail?.scores?.length ? detail.scores : match.scores;
  const state = detail?.state ?? match.state;
  const isLive = state === 'LIVE';
  const crr = detail?.currentRunRate ?? match.currentRunRate;
  const target = detail?.target ?? match.target;
  const rrr = detail?.requiredRunRate ?? match.requiredRunRate;
  const startTimeIst = detail?.startTimeIst ?? match.startTimeIst;
  const tournament = detail?.tournament || match.tournament;

  return (
    <div
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/75 backdrop-blur-sm p-2 sm:p-4"
      role="dialog"
      aria-modal="true"
      aria-label={match.name}
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="surface-card w-full max-w-3xl max-h-[90vh] rounded-2xl overflow-hidden flex flex-col">
        {/* Header */}
        <div className="px-4 py-3.5 border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]/60 flex items-start justify-between gap-3">
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2 text-[11px] font-bold uppercase tracking-wider mb-1">
              <span className="px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-400">REAL MATCH</span>
              <span className="text-[var(--text-secondary)]">{match.matchType || 'CRICKET'}</span>
              <span className={isLive ? 'text-emerald-400' : state === 'ABANDONED' ? 'text-slate-400' : 'text-amber-400'}>
                {isLive ? '● LIVE' : state}
              </span>
            </div>
            <h2 className="text-base sm:text-lg font-bold font-[var(--font-display)] leading-snug">{match.name}</h2>
            {tournament && <p className="text-xs text-emerald-400/90 mt-0.5">{tournament}</p>}
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-[var(--text-secondary)] mt-1">
              {match.venue && (
                <span className="inline-flex items-center gap-1">
                  <MapPin className="h-3.5 w-3.5 shrink-0" />
                  {match.venue}
                </span>
              )}
              {startTimeIst ? (
                <span className="inline-flex items-center gap-1" title={match.dateTimeGMT ? `UTC: ${match.dateTimeGMT}` : undefined}>
                  <Clock className="h-3.5 w-3.5 shrink-0" />
                  {startTimeIst}
                </span>
              ) : match.date ? (
                <span className="inline-flex items-center gap-1">
                  <Calendar className="h-3.5 w-3.5 shrink-0" />
                  {match.date}
                </span>
              ) : null}
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close match details"
            className="min-h-[42px] min-w-[42px] rounded-xl inline-flex items-center justify-center hover:bg-white/10 shrink-0"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* Scrollable body */}
        <div className="p-4 overflow-y-auto space-y-4">
          {/* Teams & scores summary */}
          <div className="surface-card rounded-xl p-3.5 space-y-2.5">
            {teams.length > 0 && (
              <div className="flex flex-wrap items-center gap-3">
                {teams.map((t, idx) => (
                  <div key={`${t.name}-${idx}`} className="inline-flex items-center gap-2 text-sm font-semibold">
                    {t.img && (
                      <img
                        src={t.img}
                        alt={t.name}
                        className="h-6 w-6 rounded-full object-cover border border-[var(--border-subtle)]"
                      />
                    )}
                    <span>{t.name}</span>
                    {t.shortName && <span className="text-[11px] text-[var(--text-secondary)] font-mono">({t.shortName})</span>}
                  </div>
                ))}
              </div>
            )}

            {scores.length > 0 ? (
              <div className="space-y-1.5 pt-2 border-t border-[var(--border-subtle)]">
                {scores.map((s, idx) => (
                  <div key={idx} className="flex items-center justify-between gap-2 text-sm font-mono tabular-nums">
                    <span className="text-[var(--text-secondary)] font-sans truncate">{s.inning}</span>
                    <div className="shrink-0 flex items-center gap-2">
                      <strong>{s.runs}/{s.wickets} ({s.overs} ov)</strong>
                      {s.runRate !== null && (
                        <span className="text-[11px] text-[var(--text-secondary)]">RR {s.runRate.toFixed(2)}</span>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            ) : (
              <p className="text-xs text-[var(--text-secondary)] pt-1 border-t border-[var(--border-subtle)]">
                Scores: Unavailable (match has not started or provider has not published scores yet).
              </p>
            )}

            {(crr !== null || target !== null || rrr !== null) && (
              <div className="flex flex-wrap gap-3 text-xs font-mono tabular-nums pt-1">
                {crr !== null && <span>CRR: <strong>{crr.toFixed(2)}</strong></span>}
                {target !== null && <span>Target: <strong className="text-amber-400">{target}</strong></span>}
                {rrr !== null && <span>RRR: <strong className="text-emerald-400">{rrr.toFixed(2)}</strong></span>}
              </div>
            )}

            <div className="text-sm font-semibold text-emerald-400">
              {detail?.status || match.status || 'Status unavailable'}
            </div>
            <div className="text-xs text-[var(--text-secondary)] flex flex-wrap gap-x-4 gap-y-1">
              <span>Toss: {detail?.tossWinner ? `${detail.tossWinner} elected to ${detail.tossChoice || 'play'}` : 'Unavailable'}</span>
              <span>Ball-by-ball: {match.bbbEnabled ? 'Supported' : 'Unavailable on free provider feed'}</span>
            </div>
          </div>

          {/* Detailed Scorecard */}
          {detailQuery.isLoading ? (
            <div className="space-y-2 animate-pulse">
              <div className="h-28 rounded-xl bg-[var(--bg-elevated)]" />
              <div className="h-24 rounded-xl bg-[var(--bg-elevated)]" />
            </div>
          ) : detailQuery.isError ? (
            <div className="surface-card rounded-xl p-4 text-center text-sm space-y-2">
              <AlertCircle className="h-6 w-6 text-red-400 mx-auto" />
              <p>Could not load match scorecard.</p>
              <button
                type="button"
                onClick={() => void detailQuery.refetch()}
                className="min-h-[40px] px-4 rounded-xl bg-emerald-500 text-slate-950 font-semibold text-xs inline-flex items-center gap-1.5"
              >
                <RefreshCw className="h-3.5 w-3.5" /> Retry
              </button>
            </div>
          ) : detail?.scorecard && detail.scorecard.length > 0 ? (
            detail.scorecard.map((inn, i) => (
              <div key={`${inn.inning}-${i}`} className="surface-card rounded-xl overflow-hidden">
                <h3 className="px-3.5 py-2.5 text-xs font-bold uppercase tracking-wider bg-[var(--bg-elevated)]/60 border-b border-[var(--border-subtle)]">
                  {inn.inning}
                </h3>

                {inn.batting.length > 0 && (
                  <div className="overflow-x-auto">
                    <table className="w-full text-xs">
                      <thead className="text-[var(--text-secondary)] text-[10px] uppercase border-b border-[var(--border-subtle)]">
                        <tr>
                          <th className="text-left py-2 px-3">Batter</th>
                          <th className="text-right py-2 px-2">R</th>
                          <th className="text-right py-2 px-2">B</th>
                          <th className="text-right py-2 px-2">4s</th>
                          <th className="text-right py-2 px-2">6s</th>
                          <th className="text-right py-2 px-3">SR</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--border-subtle)]">
                        {inn.batting.map((b, bi) => (
                          <tr key={`${b.batsman}-${bi}`}>
                            <td className="py-2 px-3">
                              <div className="font-semibold">{b.batsman}</div>
                              <div className="text-[10px] text-[var(--text-secondary)]">{b.dismissal}</div>
                            </td>
                            <td className="py-2 px-2 text-right font-bold tabular-nums">{b.runs}</td>
                            <td className="py-2 px-2 text-right tabular-nums text-[var(--text-secondary)]">{b.balls}</td>
                            <td className="py-2 px-2 text-right tabular-nums">{b.fours}</td>
                            <td className="py-2 px-2 text-right tabular-nums">{b.sixes}</td>
                            <td className="py-2 px-3 text-right font-mono tabular-nums text-[var(--text-secondary)]">{b.strikeRate.toFixed(1)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}

                {inn.bowling.length > 0 && (
                  <div className="overflow-x-auto border-t border-[var(--border-subtle)]">
                    <table className="w-full text-xs">
                      <thead className="text-[var(--text-secondary)] text-[10px] uppercase border-b border-[var(--border-subtle)]">
                        <tr>
                          <th className="text-left py-2 px-3">Bowler</th>
                          <th className="text-right py-2 px-2">O</th>
                          <th className="text-right py-2 px-2">M</th>
                          <th className="text-right py-2 px-2">R</th>
                          <th className="text-right py-2 px-2">W</th>
                          <th className="text-right py-2 px-3">Econ</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--border-subtle)]">
                        {inn.bowling.map((bw, bi) => (
                          <tr key={`${bw.bowler}-${bi}`}>
                            <td className="py-2 px-3 font-semibold">{bw.bowler}</td>
                            <td className="py-2 px-2 text-right font-mono tabular-nums">{bw.overs}</td>
                            <td className="py-2 px-2 text-right tabular-nums text-[var(--text-secondary)]">{bw.maidens}</td>
                            <td className="py-2 px-2 text-right tabular-nums">{bw.runs}</td>
                            <td className="py-2 px-2 text-right font-bold tabular-nums text-emerald-400">{bw.wickets}</td>
                            <td className="py-2 px-3 text-right font-mono tabular-nums text-[var(--text-secondary)]">{bw.economy.toFixed(2)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            ))
          ) : (
            <div className="surface-card rounded-xl p-4 text-xs text-[var(--text-secondary)]">
              Detailed player scorecard: <strong>Unavailable</strong>. {detail?.note || ''}
            </div>
          )}

          {detail && (
            <div className="text-[11px] text-right text-[var(--text-secondary)] tabular-nums">
              Source: cricketdata.org {detail.fromCache ? '(cached)' : '(fresh)'} · {detail.hitsUsedToday}/{detail.hitsLimit} daily hits
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
