import { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Globe, RefreshCw, ChevronRight, Clock } from 'lucide-react';
import { api } from '../lib/api';
import { useMatchStore } from '../store/matchStore';

export function RealMatchesStrip() {
  const navigate = useNavigate();
  const wsRealMatches = useMatchStore((s) => s.realMatches);
  const setRealMatches = useMatchStore((s) => s.setRealMatches);

  const query = useQuery({
    queryKey: ['live-cricket'],
    queryFn: () => api.getLiveCricket(false),
    staleTime: 300_000,
    refetchInterval: 300_000,
  });

  useEffect(() => {
    if (query.data) setRealMatches(query.data);
  }, [query.data, setRealMatches]);

  const data = wsRealMatches ?? query.data;
  if (!data) return null;

  if (!data.configured) {
    return (
      <section className="surface-card rounded-lg px-4 py-3 flex items-center gap-2 text-xs text-[var(--text-secondary)]">
        <Globe className="h-4 w-4 text-[var(--accent-turf)] shrink-0" />
        <span>
          Real live scores ready via <strong className="text-[var(--text-primary)]">CricketData.org</strong> — set <code className="font-mono text-[var(--accent-turf)]">CRICKETDATA_API_KEY</code> in root <code className="font-mono">.env</code>.
        </span>
      </section>
    );
  }

  // Prioritize LIVE and TODAY (IST) matches at the front of the Live tab strip
  const highlighted = data.matches.filter((m) => m.state === 'LIVE' || m.isTodayIst);
  const displayList = (highlighted.length > 0 ? highlighted : data.matches).slice(0, 10);

  return (
    <section className="space-y-2" aria-label="Real live cricket matches">
      <div className="flex items-center justify-between text-xs px-0.5">
        <span className="font-bold uppercase tracking-wider text-[11px] flex items-center gap-1.5">
          <Globe className="h-3.5 w-3.5 text-[var(--accent-turf)]" />
          Today&apos;s Real Matches ({data.liveCount} live · {data.todayCount} today IST)
        </span>
        <div className="flex items-center gap-2 text-[var(--text-secondary)] tabular-nums">
          <span className="font-mono text-[11px]">{data.hitsUsedToday}/{data.hitsLimit} hits</span>
          <button
            type="button"
            onClick={async () => {
              const fresh = await api.getLiveCricket(true);
              setRealMatches(fresh);
            }}
            aria-label="Refresh live scores"
            className="p-1 rounded-sm hover:bg-[var(--bg-elevated)] transition"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${query.isFetching ? 'animate-spin' : ''}`} />
          </button>
        </div>
      </div>

      {data.error && displayList.length === 0 ? (
        <div className="surface-card rounded-md px-4 py-2.5 text-xs text-[var(--accent-amber)]">
          {data.error}
        </div>
      ) : (
        <div className="flex gap-2 overflow-x-auto hide-scrollbar pb-1">
          {displayList.map((m) => {
            const isLive = m.state === 'LIVE';
            return (
              <button
                key={m.id}
                type="button"
                onClick={() => navigate(`/match/real-${m.id}`)}
                className={`text-left surface-card hover:bg-[var(--bg-elevated)] rounded-md p-3 min-w-[248px] max-w-[276px] shrink-0 flex flex-col gap-1.5 transition cursor-pointer ${
                  isLive ? 'border-l-[3px] border-l-[#D94C3D]' : ''
                }`}
              >
                <div className="flex items-center justify-between text-[10px] font-bold uppercase tracking-wider w-full">
                  <span className="text-[var(--text-secondary)]">{m.matchType || 'CRICKET'}</span>
                  {isLive ? (
                    <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-sm bg-[#D94C3D] text-white text-[9px] font-bold uppercase tracking-wider">
                      <span className="h-1 w-1 rounded-full bg-white" />
                      Live
                    </span>
                  ) : (
                    <span className={m.state === 'RESULT' ? 'text-[var(--accent-turf)]' : 'text-[var(--text-secondary)]'}>
                      {m.state === 'RESULT' ? 'Final' : m.state}
                    </span>
                  )}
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
                  <span className="text-[11px] text-[var(--accent-turf)] line-clamp-1">{m.status || 'Unavailable'}</span>
                  <ChevronRight className="h-3.5 w-3.5 text-[var(--text-secondary)] shrink-0" />
                </div>
                {m.startTimeIst && (
                  <span className="text-[10px] text-[var(--text-secondary)] inline-flex items-center gap-1">
                    <Clock className="h-3 w-3" /> {m.startTimeIst}
                  </span>
                )}
              </button>
            );
          })}
        </div>
      )}
    </section>
  );
}
