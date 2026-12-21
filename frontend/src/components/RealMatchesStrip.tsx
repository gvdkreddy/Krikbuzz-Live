import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Globe, RefreshCw, ChevronRight } from 'lucide-react';
import { api } from '../lib/api';
import { RealMatchModal } from './RealMatchModal';
import type { RealMatch } from '../types/api';

export function RealMatchesStrip() {
  const [selectedMatch, setSelectedMatch] = useState<RealMatch | null>(null);

  const query = useQuery({
    queryKey: ['live-cricket'],
    queryFn: () => api.getLiveCricket(),
    staleTime: 180_000,
    refetchInterval: 180_000,
  });

  if (query.isLoading || !query.data) return null;
  const data = query.data;

  if (!data.configured) {
    return (
      <section className="surface-card rounded-2xl px-4 py-3 flex items-center justify-between gap-3 text-xs">
        <div className="flex items-center gap-2 text-[var(--text-secondary)] min-w-0">
          <Globe className="h-4 w-4 text-emerald-400 shrink-0" />
          <span className="truncate">
            Real live scores ready via <strong className="text-[var(--text-primary)]">CricketData.org</strong> (free, no card) — set <code className="font-mono text-emerald-400">CRICKETDATA_API_KEY</code> to enable.
          </span>
        </div>
      </section>
    );
  }

  return (
    <section className="space-y-2" aria-label="Real live cricket matches">
      <div className="flex items-center justify-between text-xs px-1">
        <span className="font-bold flex items-center gap-1.5">
          <Globe className="h-3.5 w-3.5 text-emerald-400" />
          Current &amp; Recent Matches — Tap to view scorecard
        </span>
        <div className="flex items-center gap-2 text-[var(--text-secondary)] tabular-nums">
          <span>{data.hitsUsedToday}/{data.hitsLimit} hits</span>
          <button
            type="button"
            onClick={() => void query.refetch()}
            aria-label="Refresh live scores"
            className="p-1 rounded hover:bg-white/10"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${query.isFetching ? 'animate-spin' : ''}`} />
          </button>
        </div>
      </div>

      {data.error && data.matches.length === 0 ? (
        <div className="surface-card rounded-xl px-4 py-2.5 text-xs text-amber-400">
          {data.error}
        </div>
      ) : (
        <div className="flex gap-2.5 overflow-x-auto hide-scrollbar pb-1">
          {data.matches.map((m) => {
            const isLive = m.matchStarted && !m.matchEnded;
            return (
              <button
                key={m.id}
                type="button"
                onClick={() => setSelectedMatch(m)}
                className="text-left surface-card hover:border-emerald-400/50 rounded-xl p-3 min-w-[240px] max-w-[270px] shrink-0 flex flex-col gap-1.5 transition cursor-pointer"
              >
                <div className="flex items-center justify-between text-[10px] font-bold uppercase tracking-wider w-full">
                  <span className="text-[var(--text-secondary)]">{m.matchType || 'MATCH'}</span>
                  <span className={isLive ? 'text-emerald-400' : 'text-[var(--text-secondary)]'}>
                    {isLive ? '● LIVE' : m.matchEnded ? 'RESULT' : 'UPCOMING'}
                  </span>
                </div>
                <div className="text-xs font-semibold line-clamp-1 w-full">{m.name}</div>
                {m.scores.length > 0 && (
                  <div className="space-y-0.5 text-[11px] font-mono tabular-nums w-full">
                    {m.scores.slice(-2).map((s, idx) => (
                      <div key={idx} className="flex justify-between gap-2">
                        <span className="truncate text-[var(--text-secondary)]">{s.inning}</span>
                        <strong className="shrink-0">{s.runs}/{s.wickets} ({s.overs})</strong>
                      </div>
                    ))}
                  </div>
                )}
                <div className="flex items-center justify-between gap-1 w-full mt-auto pt-0.5">
                  <span className="text-[11px] text-emerald-400/90 line-clamp-1">{m.status}</span>
                  <ChevronRight className="h-3.5 w-3.5 text-[var(--text-secondary)] shrink-0" />
                </div>
              </button>
            );
          })}
        </div>
      )}

      {selectedMatch && (
        <RealMatchModal match={selectedMatch} onClose={() => setSelectedMatch(null)} />
      )}
    </section>
  );
}
