import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { MapPin, RefreshCw, ChevronRight, Clock, AlertTriangle, Search, Play } from 'lucide-react';
import { api } from '../../lib/api';
import { useMatchStore } from '../../store/matchStore';
import type { MatchSummary, RealMatch } from '../../types/api';

interface MatchesTabProps {
  demoMatch: MatchSummary | undefined;
  onOpenDemo: () => void;
}

type FilterKey = 'today' | 'live' | 'all' | 'upcoming' | 'result';

function TeamLogo({ name, img }: { name: string; img?: string | null }) {
  const [failed, setFailed] = useState(false);
  const initials = name
    .replace(/\b(Women|Men|Under-19|U19)\b/gi, '')
    .trim()
    .split(/\s+/)
    .map((w) => w.replace(/[^a-zA-Z0-9]/g, ''))
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0]?.toUpperCase() ?? '')
    .join('') || 'TM';

  if (img && !failed) {
    return (
      <img
        src={img}
        alt={name}
        onError={() => setFailed(true)}
        className="h-6 w-6 rounded-sm object-cover border border-[var(--border-subtle)] shrink-0"
      />
    );
  }
  return (
    <span
      aria-hidden="true"
      className="h-6 w-6 rounded-sm bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-[10px] font-mono font-bold text-[var(--text-primary)] inline-flex items-center justify-center shrink-0"
    >
      {initials}
    </span>
  );
}

function formatInningLabel(raw: string, teams: { name: string; shortName?: string | null }[]): string {
  // CricketData.org sometimes returns "Team A,Team B Inning 1" or lowercase team names
  const cleaned = raw.replace(/\s*Inning\s*\d+/i, '').trim();
  const matched = teams.find((t) => cleaned.toLowerCase() === t.name.toLowerCase());
  if (matched) return matched.shortName || matched.name;
  if (cleaned.includes(',')) {
    const parts = cleaned.split(',').map((p) => p.trim()).filter(Boolean);
    const second = parts[parts.length - 1];
    const matchSecond = teams.find((t) => second.toLowerCase() === t.name.toLowerCase());
    return matchSecond ? (matchSecond.shortName || matchSecond.name) : second;
  }
  return cleaned
    .split(/\s+/)
    .map((w) => (w.length <= 3 ? w.toUpperCase() : w[0].toUpperCase() + w.slice(1)))
    .join(' ');
}

function stateLabel(m: RealMatch) {
  if (m.state === 'LIVE') {
    return (
      <span className="inline-flex items-center gap-1.5 px-1.5 py-0.5 rounded-sm bg-[#D94C3D] text-white text-[10px] font-bold uppercase tracking-wider">
        <span className="h-1.5 w-1.5 rounded-full bg-white" />
        Live
      </span>
    );
  }
  if (m.state === 'RESULT') {
    return <span className="text-[10px] font-bold uppercase tracking-wider text-[var(--accent-turf)]">Final</span>;
  }
  if (m.state === 'ABANDONED') {
    return <span className="text-[10px] font-bold uppercase tracking-wider text-[var(--text-secondary)]">No Result</span>;
  }
  return <span className="text-[10px] font-bold uppercase tracking-wider text-[var(--text-secondary)]">Scheduled</span>;
}

export function MatchesTab({ demoMatch, onOpenDemo }: MatchesTabProps) {
  const navigate = useNavigate();
  const [filter, setFilter] = useState<FilterKey>('today');
  const [search, setSearch] = useState('');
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

  const effectiveFilter: FilterKey =
    filter === 'today' && allReal.length > 0 && !allReal.some((m) => m.isTodayIst)
      ? 'all'
      : filter;

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return allReal.filter((m) => {
      if (effectiveFilter === 'live' && m.state !== 'LIVE') return false;
      if (effectiveFilter === 'today' && !m.isTodayIst) return false;
      if (effectiveFilter === 'upcoming' && m.state !== 'UPCOMING') return false;
      if (effectiveFilter === 'result' && m.state !== 'RESULT' && m.state !== 'ABANDONED') return false;
      if (!q) return true;
      return (
        m.name.toLowerCase().includes(q) ||
        m.tournament.toLowerCase().includes(q) ||
        m.venue.toLowerCase().includes(q) ||
        m.matchType.toLowerCase().includes(q)
      );
    });
  }, [allReal, effectiveFilter, search]);

  const liveCount = allReal.filter((m) => m.state === 'LIVE').length;
  const todayCount = allReal.filter((m) => m.isTodayIst).length;
  const upcomingCount = allReal.filter((m) => m.state === 'UPCOMING').length;
  const resultCount = allReal.filter((m) => m.state === 'RESULT' || m.state === 'ABANDONED').length;

  // Featured match: first LIVE match, else first today match with scores, else first filtered
  const featured =
    allReal.find((m) => m.state === 'LIVE') ??
    allReal.find((m) => m.isTodayIst && m.scores.length > 0) ??
    allReal[0] ??
    null;

  const tickerMatches = useMemo(() => {
    const liveOrToday = allReal.filter((m) => m.state === 'LIVE' || m.isTodayIst);
    return (liveOrToday.length > 0 ? liveOrToday : allReal).slice(0, 8);
  }, [allReal]);

  const ledgerMatches = featured && !search.trim()
    ? filtered.filter((m) => m.id !== featured.id)
    : filtered;

  return (
    <div className="space-y-6">
      {/* Broadcast Live Match Ticker */}
      {tickerMatches.length > 0 && (
        <section aria-label="Live score ticker" className="border-y border-[var(--border-subtle)] bg-[var(--bg-elevated)]/60 -mx-3 sm:mx-0">
          <div className="flex overflow-x-auto hide-scrollbar divide-x divide-[var(--border-subtle)]">
            {tickerMatches.map((m) => (
              <button
                key={`tick-${m.id}`}
                type="button"
                onClick={() => navigate(`/match/real-${m.id}`)}
                className="min-w-[205px] max-w-[240px] px-3.5 py-2.5 text-left hover:bg-[var(--bg-surface)] transition shrink-0 flex flex-col gap-1"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--text-secondary)] truncate">
                    {m.matchType || 'Match'}
                  </span>
                  {stateLabel(m)}
                </div>
                <div className="text-xs font-semibold truncate">{m.name.split(',')[0]}</div>
                {m.scores.length > 0 ? (
                  <div className="text-[11px] font-mono tabular-nums text-[var(--text-primary)] truncate">
                    {m.scores.slice(-1).map((s) => `${s.runs}/${s.wickets} (${s.overs})`).join('')}
                  </div>
                ) : (
                  <div className="text-[11px] text-[var(--text-secondary)] truncate">{m.startTimeIst || m.status}</div>
                )}
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Featured Match Masthead (Editorial Spotlight) */}
      {featured && (
        <section
          aria-label="Featured match"
          className="surface-card rounded-lg overflow-hidden border-l-4"
          style={{ borderLeftColor: featured.state === 'LIVE' ? '#D94C3D' : '#B5C99A' }}
        >
          <div className="grid md:grid-cols-[1.5fr_1fr] divide-y md:divide-y-0 md:divide-x divide-[var(--border-subtle)]">
            <button
              type="button"
              onClick={() => navigate(`/match/real-${featured.id}`)}
              className="p-5 sm:p-6 text-left hover:bg-[var(--bg-elevated)]/40 transition flex flex-col justify-between gap-4"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  {stateLabel(featured)}
                  <span className="text-[11px] font-semibold uppercase tracking-wider text-[var(--text-secondary)]">
                    Featured · {featured.matchType || 'Cricket'}
                  </span>
                </div>
                <span className="text-[11px] text-[var(--text-secondary)]">
                  Source: {data?.provider || 'Verified Feed'}
                </span>
              </div>

              <div>
                <h2 className="text-2xl sm:text-3xl font-extrabold font-[var(--font-display)] tracking-tight leading-none uppercase">
                  {featured.name.split(',')[0]}
                </h2>
                {featured.tournament && (
                  <p className="text-xs text-[var(--text-secondary)] mt-1.5">{featured.tournament}</p>
                )}
              </div>

              {featured.scores.length > 0 ? (
                <div className="space-y-1.5 pt-2 border-t border-[var(--border-subtle)]">
                  {featured.scores.map((s, idx) => (
                    <div key={idx} className="flex items-baseline justify-between gap-3">
                      <span className="text-xs font-medium text-[var(--text-secondary)] truncate">{s.inning}</span>
                      <span className="font-[var(--font-display)] text-3xl sm:text-4xl font-extrabold tabular-nums leading-none">
                        {s.runs}/{s.wickets}
                        <span className="text-sm font-mono font-medium text-[var(--text-secondary)] ml-1.5">
                          ({s.overs})
                        </span>
                      </span>
                    </div>
                  ))}
                </div>
              ) : (
                <p className="text-sm text-[var(--text-secondary)]">Scores will appear once play begins.</p>
              )}

              <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-[var(--border-subtle)]">
                <span className="text-sm font-semibold text-[var(--accent-turf)]">
                  {featured.status || 'Status unavailable'}
                </span>
                <span className="text-xs font-bold uppercase tracking-wider inline-flex items-center gap-1">
                  Open Match Centre <ChevronRight className="h-4 w-4" />
                </span>
              </div>
            </button>

            <div className="p-5 bg-[var(--bg-elevated)]/40 flex flex-col justify-between gap-4 text-xs">
              <div className="space-y-3">
                <div className="text-[10px] font-bold uppercase tracking-widest text-[var(--text-secondary)]">
                  Broadcast Details
                </div>
                {featured.teams.length > 0 && (
                  <div className="flex flex-wrap gap-3">
                    {featured.teams.map((t, i) => (
                      <div key={`${t.name}-${i}`} className="flex items-center gap-2 font-semibold">
                        <TeamLogo name={t.name} img={t.img} />
                        <span>{t.name}</span>
                      </div>
                    ))}
                  </div>
                )}
                <dl className="space-y-1.5 text-[var(--text-secondary)]">
                  {featured.startTimeIst && (
                    <div className="flex items-start gap-2">
                      <Clock className="h-3.5 w-3.5 mt-0.5 shrink-0" />
                      <dd>{featured.startTimeIst}</dd>
                    </div>
                  )}
                  {featured.venue && (
                    <div className="flex items-start gap-2">
                      <MapPin className="h-3.5 w-3.5 mt-0.5 shrink-0" />
                      <dd>{featured.venue}</dd>
                    </div>
                  )}
                </dl>
              </div>

              {(featured.currentRunRate !== null || featured.target !== null || featured.requiredRunRate !== null) && (
                <div className="grid grid-cols-3 gap-2 pt-3 border-t border-[var(--border-subtle)] font-mono tabular-nums">
                  <div>
                    <div className="text-[10px] text-[var(--text-secondary)] uppercase">CRR</div>
                    <div className="text-base font-bold text-[var(--text-primary)]">
                      {featured.currentRunRate !== null ? featured.currentRunRate.toFixed(2) : '—'}
                    </div>
                  </div>
                  <div>
                    <div className="text-[10px] text-[var(--text-secondary)] uppercase">TGT</div>
                    <div className="text-base font-bold text-[var(--accent-amber)]">
                      {featured.target ?? '—'}
                    </div>
                  </div>
                  <div>
                    <div className="text-[10px] text-[var(--text-secondary)] uppercase">RRR</div>
                    <div className="text-base font-bold text-[var(--accent-turf)]">
                      {featured.requiredRunRate !== null ? featured.requiredRunRate.toFixed(2) : '—'}
                    </div>
                  </div>
                </div>
              )}
            </div>
          </div>
        </section>
      )}

      {/* Fixture Index Header: Editorial underline filters + Search + Refresh */}
      <section className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-baseline gap-2.5">
            <h2 className="text-xl font-extrabold font-[var(--font-display)] uppercase tracking-wide">
              Fixtures &amp; Results
            </h2>
            {data?.currentDateIst && (
              <span className="text-xs text-[var(--text-secondary)] font-mono">{data.currentDateIst} IST</span>
            )}
          </div>
          <div className="flex flex-wrap items-center gap-2 text-[11px] text-[var(--text-secondary)] tabular-nums">
            {data && (
              <span>
                {data.fetchedAt ? `Updated ${new Date(data.fetchedAt).toLocaleTimeString()} · ` : ''}
                {data.hitsUsedToday}/{data.hitsLimit} hits
              </span>
            )}
            <button
              type="button"
              disabled={manualRefreshing}
              onClick={() => void handleManualRefresh()}
              aria-label="Refresh real matches"
              className="min-h-[34px] px-2.5 rounded-md border border-[var(--border-subtle)] bg-[var(--bg-surface)] inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--text-primary)] hover:bg-[var(--bg-elevated)] disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${manualRefreshing || realQuery.isFetching ? 'animate-spin' : ''}`} />
              Sync
            </button>
          </div>
        </div>

        {data?.stale && data.error && (
          <div role="status" className="rounded-md px-3.5 py-2 text-xs bg-[#D8A95A]/15 border border-[#D8A95A]/40 text-[#D8A95A] flex items-center gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0" />
            <span>Stale data notice: {data.error}</span>
          </div>
        )}

        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-[var(--border-subtle)]">
          <div className="flex gap-1 overflow-x-auto hide-scrollbar" role="tablist" aria-label="Match filters">
            {([
              ['today', `Today (${todayCount})`],
              ['live', `Live (${liveCount})`],
              ['all', `All (${allReal.length})`],
              ['upcoming', `Upcoming (${upcomingCount})`],
              ['result', `Results (${resultCount})`],
            ] as const).map(([key, label]) => (
              <button
                key={key}
                role="tab"
                type="button"
                aria-selected={effectiveFilter === key}
                onClick={() => setFilter(key)}
                className={`min-h-[40px] px-3 text-xs font-bold uppercase tracking-wider whitespace-nowrap border-b-2 transition ${
                  effectiveFilter === key
                    ? 'border-[#D94C3D] text-[var(--text-primary)]'
                    : 'border-transparent text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="relative mb-2 sm:mb-1.5 sm:w-56">
            <Search className="h-3.5 w-3.5 text-[var(--text-secondary)] absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Filter team or series…"
              aria-label="Filter matches"
              className="w-full min-h-[34px] pl-8 pr-2.5 rounded-md bg-[var(--bg-surface)] border border-[var(--border-subtle)] text-xs"
            />
          </div>
        </div>

        {/* Dense Broadcast Fixture Ledger */}
        {realQuery.isLoading && !data ? (
          <div className="space-y-2 animate-pulse">
            {[1, 2, 3, 4].map((i) => <div key={i} className="surface-card rounded-md h-20" />)}
          </div>
        ) : !data?.configured ? (
          <div className="surface-card rounded-md p-6 text-center text-sm text-[var(--text-secondary)]">
            Set <code className="font-mono text-[var(--accent-turf)]">CRICKETDATA_API_KEY</code> to load verified real-world matches.
          </div>
        ) : ledgerMatches.length === 0 ? (
          <div className="surface-card rounded-md p-6 text-center text-sm text-[var(--text-secondary)]">
            No matching fixtures found right now.
          </div>
        ) : (
          <div className="surface-card rounded-lg divide-y divide-[var(--border-subtle)] overflow-hidden">
            {ledgerMatches.map((m) => (
              <button
                key={m.id}
                type="button"
                onClick={() => navigate(`/match/real-${m.id}`)}
                className="w-full px-4 py-3.5 text-left hover:bg-[var(--bg-elevated)]/60 transition grid grid-cols-1 sm:grid-cols-[1.5fr_1fr_auto] items-center gap-3"
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    {stateLabel(m)}
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--text-secondary)]">
                      {m.matchType || 'Cricket'}{m.tournament ? ` · ${m.tournament}` : ''}
                    </span>
                  </div>
                  <div className="font-bold text-sm truncate">{m.name.split(',')[0]}</div>
                  <div className="text-xs text-[var(--accent-turf)] truncate">{m.status || 'Status unavailable'}</div>
                </div>

                <div className="font-mono text-xs tabular-nums space-y-0.5">
                  {m.scores.length > 0 ? (
                    m.scores.map((s, idx) => (
                      <div key={idx} className="flex justify-between sm:justify-end gap-3">
                        <span className="font-sans text-[var(--text-secondary)] truncate">{formatInningLabel(s.inning, m.teams)}</span>
                        <strong className="text-[var(--text-primary)] shrink-0">{s.runs}/{s.wickets} ({s.overs})</strong>
                      </div>
                    ))
                  ) : (
                    <div className="sm:text-right text-[var(--text-secondary)] font-sans text-[11px]">
                      {m.startTimeIst || 'Time TBA'}
                    </div>
                  )}
                </div>

                <ChevronRight className="hidden sm:block h-4 w-4 text-[var(--text-secondary)]" />
              </button>
            ))}
          </div>
        )}
      </section>

      {/* Isolated DEMO Ball-by-Ball Arena (Editorial Callout) */}
      <section className="pt-4 border-t border-[var(--border-subtle)]">
        <button
          type="button"
          onClick={onOpenDemo}
          className="w-full surface-card rounded-lg px-5 py-4 text-left hover:border-[var(--accent-amber)]/60 transition flex flex-wrap items-center justify-between gap-4 border-l-4"
          style={{ borderLeftColor: '#D8A95A' }}
        >
          <div className="space-y-1 min-w-0">
            <div className="flex items-center gap-2">
              <span className="px-1.5 py-0.5 rounded-sm bg-[#D8A95A] text-[#101820] text-[10px] font-black uppercase tracking-wider">
                Simulated Demo
              </span>
              <span className="text-[11px] text-[var(--text-secondary)]">
                Isolated 2.5s ball-by-ball engine · Predictions · Chat · Ask
              </span>
            </div>
            <div className="text-lg font-extrabold font-[var(--font-display)] uppercase tracking-wide truncate">
              {demoMatch?.title ?? 'Deccan Comets vs Coastal Strikers'}
            </div>
            <div className="text-xs font-mono tabular-nums text-[var(--text-secondary)]">
              {demoMatch
                ? `${demoMatch.score.runs}/${demoMatch.score.wickets} (${demoMatch.score.overs} ov) · CRR ${demoMatch.score.runRate.toFixed(2)} · Game #${demoMatch.currentGameNo}`
                : 'Loading simulator feed…'}
            </div>
          </div>
          <span className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[#D8A95A] text-[#101820] text-xs font-bold uppercase tracking-wider shrink-0">
            <Play className="h-3.5 w-3.5 fill-current" /> Open Arena
          </span>
        </button>
      </section>
    </div>
  );
}
