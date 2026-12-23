import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Globe, MapPin, RefreshCw, Radio, ChevronRight, Clock, AlertTriangle } from 'lucide-react';
import { api } from '../../lib/api';
import { useMatchStore } from '../../store/matchStore';
import { RealMatchModal } from '../RealMatchModal';
import type { MatchSummary, RealMatch } from '../../types/api';

interface MatchesTabProps {
  demoMatch: MatchSummary | undefined;
  onOpenDemo: () => void;
}

type FilterKey = 'today' | 'live' | 'all' | 'upcoming' | 'result';

export function MatchesTab({ demoMatch, onOpenDemo }: MatchesTabProps) {
  const [filter, setFilter] = useState<FilterKey>('today');
  const [selectedMatch, setSelectedMatch] = useState<RealMatch | null>(null);
  const [manualRefreshing, setManualRefreshing] = useState(false);

  const wsRealMatches = useMatchStore((s) => s.realMatches);
  const setRealMatches = useMatchStore((s) => s.setRealMatches);

  const realQuery = useQuery({
    queryKey: ['live-cricket'],
    queryFn: () => api.getLiveCricket(false),
    staleTime: 300_000,
    refetchInterval: 300_000,
  });

  useEffect(() => {
    if (realQuery.data) setRealMatches(realQuery.data);
  }, [realQuery.data, setRealMatches]);

  const data = wsRealMatches ?? realQuery.data;
  const allReal = data?.matches ?? [];

  const handleManualRefresh = async () => {
    setManualRefreshing(true);
    try {
      const fresh = await api.getLiveCricket(true);
      setRealMatches(fresh);
    } finally {
      setManualRefreshing(false);
    }
  };

  // Auto-fallback to 'all' if no matches strictly match today's IST date
  const effectiveFilter: FilterKey =
    filter === 'today' && allReal.length > 0 && !allReal.some((m) => m.isTodayIst)
      ? 'all'
      : filter;

  const filtered = allReal.filter((m) => {
    if (effectiveFilter === 'live') return m.state === 'LIVE';
    if (effectiveFilter === 'today') return m.isTodayIst;
    if (effectiveFilter === 'upcoming') return m.state === 'UPCOMING';
    if (effectiveFilter === 'result') return m.state === 'RESULT' || m.state === 'ABANDONED';
    return true;
  });

  const liveCount = allReal.filter((m) => m.state === 'LIVE').length;
  const todayCount = allReal.filter((m) => m.isTodayIst).length;
  const upcomingCount = allReal.filter((m) => m.state === 'UPCOMING').length;
  const resultCount = allReal.filter((m) => m.state === 'RESULT' || m.state === 'ABANDONED').length;

  return (
    <div className="space-y-4">
      {/* Real-world cricket matches */}
      <section className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2 px-1">
          <div>
            <h2 className="text-sm font-bold flex items-center gap-1.5">
              <Globe className="h-4 w-4 text-emerald-400" />
              Real Cricket Matches
              {data?.currentDateIst && (
                <span className="text-xs font-normal text-[var(--text-secondary)]">
                  · {data.currentDateIst} (IST)
                </span>
              )}
            </h2>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {data && (
              <span className="text-[11px] text-[var(--text-secondary)] tabular-nums">
                {data.fetchedAt ? `Updated ${new Date(data.fetchedAt).toLocaleTimeString()} · ` : ''}
                {data.hitsUsedToday}/{data.hitsLimit} hits · {data.totalAvailable} total
              </span>
            )}
            <button
              type="button"
              disabled={manualRefreshing}
              onClick={() => void handleManualRefresh()}
              aria-label="Refresh real matches"
              className="min-h-[36px] px-3 rounded-lg surface-card inline-flex items-center gap-1.5 text-xs font-semibold hover:bg-white/5 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${manualRefreshing || realQuery.isFetching ? 'animate-spin' : ''}`} />
              Refresh
            </button>
          </div>
        </div>

        {data?.stale && data.error && (
          <div role="status" className="rounded-xl px-3.5 py-2 text-xs bg-amber-500/15 border border-amber-400/40 text-amber-300 flex items-center gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0" />
            <span>Stale data notice: {data.error}</span>
          </div>
        )}

        <div className="flex gap-1.5 overflow-x-auto hide-scrollbar">
          {([
            ['today', `Today IST (${todayCount})`],
            ['live', `Live (${liveCount})`],
            ['all', `All (${allReal.length})`],
            ['upcoming', `Upcoming (${upcomingCount})`],
            ['result', `Results (${resultCount})`],
          ] as const).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => setFilter(key)}
              className={`min-h-[36px] px-3.5 rounded-full text-xs font-bold whitespace-nowrap transition ${
                effectiveFilter === key
                  ? 'bg-emerald-500 text-slate-950'
                  : 'surface-card text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        {realQuery.isLoading && !data ? (
          <div className="grid sm:grid-cols-2 gap-3 animate-pulse">
            {[1, 2, 3, 4].map((i) => <div key={i} className="surface-card rounded-2xl h-36" />)}
          </div>
        ) : !data?.configured ? (
          <div className="surface-card rounded-2xl p-6 text-center text-sm text-[var(--text-secondary)]">
            Set <code className="font-mono text-emerald-400">CRICKETDATA_API_KEY</code> in root <code className="font-mono">.env</code> to load live real-world cricket matches.
          </div>
        ) : filtered.length === 0 ? (
          <div className="surface-card rounded-2xl p-6 text-center text-sm text-[var(--text-secondary)]">
            No {effectiveFilter === 'all' ? '' : effectiveFilter + ' '}matches returned by CricketData.org right now.
          </div>
        ) : (
          <div className="grid sm:grid-cols-2 gap-3">
            {filtered.map((m) => {
              const isLive = m.state === 'LIVE';
              return (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => setSelectedMatch(m)}
                  className={`text-left surface-card hover:border-emerald-400/50 rounded-2xl p-4 flex flex-col gap-2 transition ${
                    isLive ? 'border-l-4 border-l-emerald-400' : ''
                  }`}
                >
                  <div className="flex items-center justify-between w-full text-[11px] font-bold uppercase tracking-wider gap-2">
                    <span className="text-[var(--text-secondary)] truncate">
                      {m.matchType || 'CRICKET'}{m.isTodayIst ? ' · TODAY' : ''}
                    </span>
                    <span className={
                      isLive ? 'text-emerald-400' : m.state === 'RESULT' ? 'text-amber-400' : m.state === 'ABANDONED' ? 'text-slate-400' : 'text-sky-400'
                    }>
                      {isLive ? '● LIVE' : m.state}
                    </span>
                  </div>

                  <div className="font-bold text-sm leading-snug">{m.name}</div>
                  {m.tournament && (
                    <div className="text-[11px] text-[var(--text-secondary)] line-clamp-1">{m.tournament}</div>
                  )}

                  {m.teams.length > 0 && (
                    <div className="flex flex-wrap items-center gap-2">
                      {m.teams.map((t, idx) => (
                        <span key={`${t.name}-${idx}`} className="inline-flex items-center gap-1.5 text-[11px] font-medium">
                          {t.img && <img src={t.img} alt={t.name} className="h-4 w-4 rounded-full object-cover" />}
                          <span>{t.shortName || t.name}</span>
                        </span>
                      ))}
                    </div>
                  )}

                  {m.scores.length > 0 ? (
                    <div className="space-y-1 text-xs font-mono tabular-nums pt-1.5 border-t border-[var(--border-subtle)] w-full">
                      {m.scores.map((s, idx) => (
                        <div key={idx} className="flex justify-between gap-2">
                          <span className="truncate font-sans text-[var(--text-secondary)]">{s.inning}</span>
                          <strong className="shrink-0">{s.runs}/{s.wickets} ({s.overs})</strong>
                        </div>
                      ))}
                      {(m.currentRunRate !== null || m.requiredRunRate !== null) && isLive && (
                        <div className="text-[10px] text-[var(--text-secondary)] flex gap-3 pt-0.5">
                          {m.currentRunRate !== null && <span>CRR {m.currentRunRate.toFixed(2)}</span>}
                          {m.target !== null && <span>TGT {m.target}</span>}
                          {m.requiredRunRate !== null && <span className="text-emerald-400">RRR {m.requiredRunRate.toFixed(2)}</span>}
                        </div>
                      )}
                    </div>
                  ) : (
                    <div className="text-[11px] text-[var(--text-secondary)] pt-1 border-t border-[var(--border-subtle)] w-full">
                      Scores unavailable yet
                    </div>
                  )}

                  <div className="flex items-center justify-between gap-2 mt-auto pt-1 w-full">
                    <span className="text-xs font-semibold text-emerald-400 line-clamp-1">{m.status || 'Unavailable'}</span>
                    <span className="text-[11px] text-[var(--text-secondary)] inline-flex items-center gap-0.5 shrink-0">
                      Details <ChevronRight className="h-3.5 w-3.5" />
                    </span>
                  </div>
                  <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-[var(--text-secondary)] w-full">
                    {m.startTimeIst && (
                      <span className="inline-flex items-center gap-1">
                        <Clock className="h-3 w-3 shrink-0" />
                        {m.startTimeIst}
                      </span>
                    )}
                    {m.venue && (
                      <span className="inline-flex items-center gap-1 truncate max-w-[65%]">
                        <MapPin className="h-3 w-3 shrink-0" />
                        <span className="truncate">{m.venue}</span>
                      </span>
                    )}
                  </div>
                </button>
              );
            })}
          </div>
        )}
      </section>

      {/* Clearly separated DEMO simulated arena */}
      <section className="space-y-2 pt-2 border-t border-[var(--border-subtle)]">
        <h2 className="text-xs font-bold uppercase tracking-wider text-[var(--text-secondary)] px-1 flex items-center gap-2">
          <span className="px-1.5 py-0.5 rounded bg-amber-400/20 text-amber-300 border border-amber-400/40 text-[9px] font-black">DEMO</span>
          Simulated Ball-by-Ball Testing Arena (Separate from Real Matches)
        </h2>
        <button
          type="button"
          onClick={onOpenDemo}
          className="w-full text-left surface-card hover:border-amber-400/60 rounded-2xl p-4 flex items-center justify-between gap-3 transition"
        >
          <div className="min-w-0 space-y-1">
            <div className="flex items-center gap-2 text-xs font-bold text-amber-400">
              <Radio className="h-3.5 w-3.5" />
              <span>SIMULATED DEMO · 2.5s Ball-by-Ball · Predictions · Chat · Ask</span>
            </div>
            <div className="text-base font-bold font-[var(--font-display)] truncate">
              {demoMatch?.title ?? 'Deccan Comets vs Coastal Strikers'}
            </div>
            <div className="text-xs text-[var(--text-secondary)] font-mono tabular-nums">
              {demoMatch ? `${demoMatch.score.runs}/${demoMatch.score.wickets} (${demoMatch.score.overs} ov) · CRR ${demoMatch.score.runRate.toFixed(2)} · Game #${demoMatch.currentGameNo}` : 'Loading demo stream…'}
            </div>
          </div>
          <ChevronRight className="h-5 w-5 text-amber-400 shrink-0" />
        </button>
      </section>

      {selectedMatch && (
        <RealMatchModal match={selectedMatch} onClose={() => setSelectedMatch(null)} />
      )}
    </div>
  );
}
