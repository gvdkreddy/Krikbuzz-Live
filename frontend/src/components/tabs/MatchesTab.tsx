import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Globe, MapPin, RefreshCw, Radio, ChevronRight } from 'lucide-react';
import { api } from '../../lib/api';
import { RealMatchModal } from '../RealMatchModal';
import type { MatchSummary, RealMatch } from '../../types/api';

interface MatchesTabProps {
  demoMatch: MatchSummary | undefined;
  onOpenDemo: () => void;
}

export function MatchesTab({ demoMatch, onOpenDemo }: MatchesTabProps) {
  const [filter, setFilter] = useState<'all' | 'live' | 'upcoming' | 'result'>('all');
  const [selectedMatch, setSelectedMatch] = useState<RealMatch | null>(null);

  const realQuery = useQuery({
    queryKey: ['live-cricket'],
    queryFn: () => api.getLiveCricket(),
    staleTime: 180_000,
    refetchInterval: 180_000,
  });

  const allReal = realQuery.data?.matches ?? [];
  const filtered = allReal.filter((m) => {
    if (filter === 'live') return m.matchStarted && !m.matchEnded;
    if (filter === 'upcoming') return !m.matchStarted;
    if (filter === 'result') return m.matchEnded;
    return true;
  });

  return (
    <div className="space-y-4">
      {/* Continuous live interactive match */}
      <section className="space-y-2">
        <h2 className="text-xs font-bold uppercase tracking-wider text-[var(--text-secondary)] px-1">
          Interactive Ball-by-Ball Arena
        </h2>
        <button
          type="button"
          onClick={onOpenDemo}
          className="w-full text-left surface-card hover:border-emerald-400/60 rounded-2xl p-4 flex items-center justify-between gap-3 transition border-l-4 border-l-emerald-400"
        >
          <div className="min-w-0 space-y-1">
            <div className="flex items-center gap-2 text-xs font-bold text-emerald-400">
              <Radio className="h-3.5 w-3.5" />
              <span>LIVE · 2.5s Ball-by-Ball · Predictions · Chat · Ask</span>
            </div>
            <div className="text-base font-bold font-[var(--font-display)] truncate">
              {demoMatch?.title ?? 'Deccan Comets vs Coastal Strikers'}
            </div>
            <div className="text-xs text-[var(--text-secondary)] font-mono tabular-nums">
              {demoMatch ? `${demoMatch.score.runs}/${demoMatch.score.wickets} (${demoMatch.score.overs} ov) · CRR ${demoMatch.score.runRate.toFixed(2)} · Game #${demoMatch.currentGameNo}` : 'Loading live stream…'}
            </div>
          </div>
          <ChevronRight className="h-5 w-5 text-emerald-400 shrink-0" />
        </button>
      </section>

      {/* Real matches from CricketData.org */}
      <section className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2 px-1">
          <h2 className="text-xs font-bold uppercase tracking-wider text-[var(--text-secondary)] flex items-center gap-1.5">
            <Globe className="h-3.5 w-3.5 text-emerald-400" />
            Current &amp; Recent Real Matches
          </h2>
          <div className="flex items-center gap-2">
            {realQuery.data && (
              <span className="text-[11px] text-[var(--text-secondary)] tabular-nums">
                {realQuery.data.hitsUsedToday}/{realQuery.data.hitsLimit} hits today
              </span>
            )}
            <button
              type="button"
              onClick={() => void realQuery.refetch()}
              aria-label="Refresh real matches"
              className="min-h-[34px] px-2.5 rounded-lg surface-card inline-flex items-center gap-1 text-xs font-semibold hover:bg-white/5"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${realQuery.isFetching ? 'animate-spin' : ''}`} />
              Refresh
            </button>
          </div>
        </div>

        <div className="flex gap-1.5 overflow-x-auto hide-scrollbar">
          {([
            ['all', 'All'],
            ['live', 'Live'],
            ['upcoming', 'Upcoming'],
            ['result', 'Results'],
          ] as const).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => setFilter(key)}
              className={`min-h-[36px] px-3.5 rounded-full text-xs font-bold transition ${
                filter === key
                  ? 'bg-emerald-500 text-slate-950'
                  : 'surface-card text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        {realQuery.isLoading ? (
          <div className="grid sm:grid-cols-2 gap-3 animate-pulse">
            {[1, 2, 3, 4].map((i) => <div key={i} className="surface-card rounded-2xl h-32" />)}
          </div>
        ) : !realQuery.data?.configured ? (
          <div className="surface-card rounded-2xl p-6 text-center text-sm text-[var(--text-secondary)]">
            Set <code className="font-mono text-emerald-400">CRICKETDATA_API_KEY</code> in <code className="font-mono">.env</code> to load real international and league matches.
          </div>
        ) : filtered.length === 0 ? (
          <div className="surface-card rounded-2xl p-6 text-center text-sm text-[var(--text-secondary)]">
            No {filter === 'all' ? '' : filter + ' '}matches returned right now by CricketData.org.
          </div>
        ) : (
          <div className="grid sm:grid-cols-2 gap-3">
            {filtered.map((m) => {
              const isLive = m.matchStarted && !m.matchEnded;
              return (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => setSelectedMatch(m)}
                  className="text-left surface-card hover:border-emerald-400/50 rounded-2xl p-4 flex flex-col gap-2 transition"
                >
                  <div className="flex items-center justify-between w-full text-[11px] font-bold uppercase tracking-wider">
                    <span className="text-[var(--text-secondary)]">{m.matchType || 'MATCH'} · {m.date}</span>
                    <span className={isLive ? 'text-emerald-400' : m.matchEnded ? 'text-amber-400' : 'text-sky-400'}>
                      {isLive ? '● LIVE' : m.matchEnded ? 'RESULT' : 'UPCOMING'}
                    </span>
                  </div>

                  <div className="font-bold text-sm leading-snug">{m.name}</div>

                  {m.scores.length > 0 && (
                    <div className="space-y-1 text-xs font-mono tabular-nums pt-1 border-t border-[var(--border-subtle)] w-full">
                      {m.scores.map((s, idx) => (
                        <div key={idx} className="flex justify-between gap-2">
                          <span className="truncate font-sans text-[var(--text-secondary)]">{s.inning}</span>
                          <strong className="shrink-0">{s.runs}/{s.wickets} ({s.overs})</strong>
                        </div>
                      ))}
                    </div>
                  )}

                  <div className="flex items-center justify-between gap-2 mt-auto pt-1 w-full">
                    <span className="text-xs font-semibold text-emerald-400 line-clamp-1">{m.status}</span>
                    <span className="text-[11px] text-[var(--text-secondary)] inline-flex items-center gap-0.5 shrink-0">
                      Scorecard <ChevronRight className="h-3.5 w-3.5" />
                    </span>
                  </div>
                  {m.venue && (
                    <div className="text-[11px] text-[var(--text-secondary)] inline-flex items-center gap-1 truncate w-full">
                      <MapPin className="h-3 w-3 shrink-0" />
                      <span className="truncate">{m.venue}</span>
                    </div>
                  )}
                </button>
              );
            })}
          </div>
        )}
      </section>

      {selectedMatch && (
        <RealMatchModal match={selectedMatch} onClose={() => setSelectedMatch(null)} />
      )}
    </div>
  );
}
