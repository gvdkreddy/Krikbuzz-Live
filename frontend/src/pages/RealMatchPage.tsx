import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  ArrowLeft,
  Radio,
  ClipboardList,
  MessageSquare,
  Sparkles,
  BarChart3,
  Trophy,
  MapPin,
  Clock,
  RefreshCw,
  AlertTriangle,
  Info,
  Sun,
  Moon,
  LogIn,
  Users,
  Star,
} from 'lucide-react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
} from 'recharts';
import { api } from '../lib/api';
import { useMatchSocket } from '../hooks/useMatchSocket';
import { useMatchStore } from '../store/matchStore';
import { ChatTab } from '../components/tabs/ChatTab';
import { AskTab } from '../components/tabs/AskTab';
import { ProfileMenu } from '../components/ProfileMenu';
import type { RealScore } from '../types/api';

type RealTabId = 'updates' | 'scorecard' | 'chat' | 'ask' | 'stats' | 'predict';

const REAL_TABS: { id: RealTabId; label: string; mobileLabel: string; icon: typeof Radio }[] = [
  { id: 'updates', label: 'Updates', mobileLabel: 'Updates', icon: Radio },
  { id: 'scorecard', label: 'Scorecard', mobileLabel: 'Card', icon: ClipboardList },
  { id: 'chat', label: 'Chat', mobileLabel: 'Chat', icon: MessageSquare },
  { id: 'ask', label: 'Ask', mobileLabel: 'Ask', icon: Sparkles },
  { id: 'stats', label: 'Stats', mobileLabel: 'Stats', icon: BarChart3 },
  { id: 'predict', label: 'Predict', mobileLabel: 'Predict', icon: Trophy },
];

function RealTeamLogo({ name, img }: { name: string; img?: string | null }) {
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
        className="h-5 w-5 rounded-sm object-cover border border-[var(--border-subtle)] shrink-0"
      />
    );
  }
  return (
    <span
      aria-hidden="true"
      className="h-5 w-5 rounded-sm bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-[9px] font-mono font-bold inline-flex items-center justify-center shrink-0"
    >
      {initials}
    </span>
  );
}

export function RealMatchPage() {
  const navigate = useNavigate();
  const { matchId = '', tab } = useParams();
  const externalId = matchId.startsWith('real-') ? matchId.slice(5) : matchId;
  const internalMatchId = matchId.startsWith('real-') ? matchId : `real-${matchId}`;

  const initialTab: RealTabId =
    tab && REAL_TABS.some((t) => t.id === tab) ? (tab as RealTabId) : 'scorecard';
  const [activeTab, setActiveTab] = useState<RealTabId>(initialTab);
  const [selectedInnings, setSelectedInnings] = useState(0);

  const selectTab = (next: RealTabId) => {
    setActiveTab(next);
    navigate(`/match/real-${externalId}/${next}`, { replace: true });
  };

  useEffect(() => {
    if (tab && REAL_TABS.some((t) => t.id === tab)) {
      setActiveTab(tab as RealTabId);
    }
  }, [tab]);

  const queryClient = useQueryClient();
  const { connectionState, presenceCount, realScoreUpdates, theme, toggleTheme, user, openAuthModal, resetMatchData } =
    useMatchStore();

  const followsQuery = useQuery({
    queryKey: ['my-follows'],
    queryFn: () => api.getMyFollows(),
    enabled: Boolean(user),
  });
  const isFollowing = Boolean(followsQuery.data?.some((f) => f.matchId === internalMatchId));

  const toggleFollow = async () => {
    if (!user) {
      openAuthModal('Sign in to follow matches and track them on your profile.');
      return;
    }
    try {
      if (isFollowing) {
        await api.unfollowMatch(internalMatchId);
      } else {
        await api.followMatch(internalMatchId);
      }
      void queryClient.invalidateQueries({ queryKey: ['my-follows'] });
      void queryClient.invalidateQueries({ queryKey: ['my-profile'] });
    } catch {
      // ignore transient error
    }
  };

  useEffect(() => {
    resetMatchData();
  }, [internalMatchId, resetMatchData]);

  // Connect native WebSocket room specifically for this real match ID
  useMatchSocket(internalMatchId);

  const detailQuery = useQuery({
    queryKey: ['real-match-detail', externalId],
    queryFn: () => api.getLiveCricketDetail(externalId),
    refetchInterval: (q) => (q.state.data?.state === 'LIVE' ? 120_000 : false),
    staleTime: 60_000,
  });

  const snapshotsQuery = useQuery({
    queryKey: ['real-match-snapshots', externalId],
    queryFn: () => api.getLiveCricketSnapshots(externalId, 0),
    refetchInterval: 60_000,
  });

  const d = detailQuery.data;
  const restSnapshots = snapshotsQuery.data?.snapshots ?? [];
  // Merge REST persisted snapshots with live WebSocket score_update frames (deduped by seq)
  const snapshotMap = new Map<number, { seq: number; state: string; status: string; scores: RealScore[]; fetchedAt: string; fromWs: boolean }>();
  for (const s of restSnapshots) {
    let parsed: RealScore[] = [];
    try {
      parsed = JSON.parse(s.scores_json) as RealScore[];
    } catch {
      parsed = [];
    }
    snapshotMap.set(s.seq, {
      seq: s.seq,
      state: s.state,
      status: s.status_text || 'Status unavailable',
      scores: parsed,
      fetchedAt: s.fetched_at,
      fromWs: false,
    });
  }
  for (const u of realScoreUpdates) {
    if (u.matchId === internalMatchId) {
      snapshotMap.set(u.seq, {
        seq: u.seq,
        state: u.state,
        status: u.status || 'Status unavailable',
        scores: Array.isArray(u.scores) ? u.scores : [],
        fetchedAt: u.fetchedAt,
        fromWs: true,
      });
    }
  }
  const mergedSnapshots = Array.from(snapshotMap.values()).sort((a, b) => b.seq - a.seq);
  const latestLiveSnap = mergedSnapshots.length > 0 ? mergedSnapshots[0] : null;
  const effectiveScores = (latestLiveSnap && latestLiveSnap.fromWs && latestLiveSnap.scores.length > 0)
    ? latestLiveSnap.scores
    : (d?.scores ?? []);
  const effectiveStatus = (latestLiveSnap && latestLiveSnap.fromWs && latestLiveSnap.status)
    ? latestLiveSnap.status
    : (d?.status || 'Status unavailable');
  const isLive = (latestLiveSnap?.fromWs ? latestLiveSnap.state : d?.state) === 'LIVE';
  const freshness = d?.freshness ?? (isLive ? 'LIVE' : 'COMPLETED');

  const isDark = theme === 'dark';
  const chartColors = {
    primary: isDark ? '#B5C99A' : '#3D5A35',
    amber: isDark ? '#D8A95A' : '#A16207',
    red: isDark ? '#D94C3D' : '#C43D2F',
    steel: isDark ? '#929DA5' : '#4C5A64',
    grid: isDark ? 'rgba(241, 239, 232, 0.10)' : 'rgba(16, 24, 32, 0.10)',
    tooltipBg: isDark ? '#162B36' : '#FFFFFF',
    tooltipBorder: isDark ? 'rgba(241, 239, 232, 0.16)' : 'rgba(16, 24, 32, 0.16)',
    tooltipText: isDark ? '#F1EFE8' : '#101820',
  };
  const tooltipStyle = {
    background: chartColors.tooltipBg,
    border: `1px solid ${chartColors.tooltipBorder}`,
    borderRadius: 6,
    color: chartColors.tooltipText,
    fontSize: 12,
  };

  const statusBadgeClass =
    freshness === 'LIVE'
      ? 'bg-[#D94C3D] text-white border-[#D94C3D]'
      : freshness === 'STALE' || freshness === 'DELAYED'
        ? 'bg-[#D8A95A]/15 text-[var(--accent-amber)] border-[#D8A95A]/40'
        : 'bg-[var(--accent-turf-soft)] text-[var(--accent-turf)] border-[var(--accent-turf)]/35';

  const activeInn =
    d?.scorecard && d.scorecard.length > 0
      ? d.scorecard[Math.min(selectedInnings, d.scorecard.length - 1)]
      : null;

  const topBatter = activeInn?.batting?.length
    ? [...activeInn.batting].sort((a, b) => b.runs - a.runs)[0]
    : null;
  const bestBowler = activeInn?.bowling?.length
    ? [...activeInn.bowling].sort((a, b) => b.wickets - a.wickets || a.runs - b.runs)[0]
    : null;

  const batChartData = (activeInn?.batting ?? [])
    .filter((b) => b.runs > 0 || b.balls > 0)
    .slice(0, 8)
    .map((b) => ({
      name: b.batsman.split(' ').slice(-1)[0],
      runs: b.runs,
      fours: b.fours,
      sixes: b.sixes,
      strikeRate: Number(b.strikeRate.toFixed(1)),
    }));

  const bowlChartData = (activeInn?.bowling ?? [])
    .slice(0, 8)
    .map((bw) => ({
      name: bw.bowler.split(' ').slice(-1)[0],
      wickets: bw.wickets,
      runs: bw.runs,
      economy: Number(bw.economy.toFixed(2)),
    }));

  const inningsCompareData = (d?.scores ?? []).map((s) => ({
    inning: s.inning.replace(/\s*Inning\s*\d+/i, ''),
    runs: s.runs,
    wickets: s.wickets,
  }));

  return (
    <div className="min-h-screen flex flex-col pb-20 sm:pb-8">
      {/* Sticky full Real Match Broadcast Scoreboard Header */}
      <header className="sticky top-0 z-30 broadcast-bar">
        <div className="max-w-6xl mx-auto px-3 sm:px-5 pt-2.5 pb-3">
          {/* Top nav strip — zero collision down to 320px */}
          <div className="flex items-center justify-between gap-2 mb-2.5">
            <div className="flex items-center gap-2 min-w-0 shrink">
              <Link
                to="/"
                aria-label="Back to matches"
                className="min-h-[36px] px-2.5 rounded-md border border-[var(--border-subtle)] bg-[var(--bg-elevated)] inline-flex items-center gap-1.5 text-xs font-semibold hover:opacity-85 transition shrink-0 whitespace-nowrap"
              >
                <ArrowLeft className="h-3.5 w-3.5 shrink-0" />
                <span className="hidden sm:inline">Matches</span>
              </Link>
              <span className="hidden sm:block h-4 w-[3px] rounded-sm bg-[#D94C3D] shrink-0" aria-hidden="true" />
              <span className="hidden sm:inline-block px-1.5 py-0.5 rounded-sm bg-[var(--accent-turf-soft)] text-[var(--accent-turf)] border border-[var(--accent-turf)]/35 text-[10px] font-bold uppercase tracking-wider shrink-0 whitespace-nowrap">
                Verified Feed
              </span>
              <span className={`hidden min-[460px]:inline-flex px-1.5 py-0.5 rounded-sm text-[10px] font-bold uppercase tracking-wider border items-center gap-1 shrink-0 whitespace-nowrap ${statusBadgeClass}`}>
                {freshness === 'LIVE' && <span className="h-1.5 w-1.5 rounded-full bg-white" />}
                {freshness === 'LIVE' ? 'Live' : freshness}
              </span>
              <span className="hidden md:inline-flex items-center gap-1 text-[11px] font-mono tabular-nums text-[var(--text-secondary)] shrink-0">
                <Users className="h-3.5 w-3.5" /> {presenceCount}
              </span>
              <span className="hidden md:inline text-[11px] font-mono text-[var(--text-secondary)] shrink-0">
                WS: <strong className={connectionState === 'live' ? 'text-[var(--accent-turf)]' : 'text-[var(--accent-amber)]'}>{connectionState}</strong>
              </span>
            </div>

            <div className="flex items-center gap-1.5 shrink-0">
              <button
                type="button"
                onClick={() => void toggleFollow()}
                aria-label={isFollowing ? 'Unfollow match' : 'Follow match'}
                title={isFollowing ? 'Following match' : 'Follow match'}
                className={`min-h-[36px] min-w-[36px] rounded-md inline-flex items-center justify-center border transition shrink-0 ${
                  isFollowing
                    ? 'border-[#D8A95A]/60 bg-[#D8A95A]/15 text-[var(--accent-amber)]'
                    : 'border-[var(--border-subtle)] hover:bg-[var(--bg-elevated)] text-[var(--text-secondary)]'
                }`}
              >
                <Star className={`h-3.5 w-3.5 ${isFollowing ? 'fill-current' : ''}`} />
              </button>
              <button
                type="button"
                onClick={() => {
                  void detailQuery.refetch();
                  void snapshotsQuery.refetch();
                }}
                aria-label="Refresh match data"
                className="min-h-[36px] min-w-[36px] rounded-md inline-flex items-center justify-center border border-[var(--border-subtle)] hover:bg-[var(--bg-elevated)] transition shrink-0"
              >
                <RefreshCw className={`h-3.5 w-3.5 ${detailQuery.isFetching ? 'animate-spin' : ''}`} />
              </button>
              <button
                type="button"
                onClick={toggleTheme}
                aria-label="Toggle theme"
                className="min-h-[36px] min-w-[36px] rounded-md inline-flex items-center justify-center border border-[var(--border-subtle)] hover:bg-[var(--bg-elevated)] transition shrink-0"
              >
                {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
              </button>
              {user ? (
                <ProfileMenu />
              ) : (
                <button
                  type="button"
                  onClick={() => openAuthModal('Sign in to chat and ask questions about this match.')}
                  className="min-h-[36px] px-2.5 sm:px-3 rounded-md inline-flex items-center gap-1.5 text-[11px] sm:text-xs font-bold uppercase tracking-wider bg-[var(--text-primary)] text-[var(--bg-stadium)] hover:opacity-90 transition whitespace-nowrap shrink-0"
                >
                  <LogIn className="h-3.5 w-3.5 shrink-0" />
                  <span>Sign in</span>
                </button>
              )}
            </div>
          </div>

          {/* Mobile-only compact status line so badges never collide with nav buttons */}
          <div className="flex min-[460px]:hidden items-center gap-1.5 mb-2">
            <span className="px-1.5 py-0.5 rounded-sm bg-[var(--accent-turf-soft)] text-[var(--accent-turf)] border border-[var(--accent-turf)]/35 text-[9px] font-bold uppercase tracking-wider whitespace-nowrap">
              Verified Feed
            </span>
            <span className={`px-1.5 py-0.5 rounded-sm text-[9px] font-bold uppercase tracking-wider border inline-flex items-center gap-1 whitespace-nowrap ${statusBadgeClass}`}>
              {freshness === 'LIVE' && <span className="h-1.5 w-1.5 rounded-full bg-white" />}
              {freshness === 'LIVE' ? 'Live' : freshness}
            </span>
          </div>

          {/* Main Broadcast Scoreboard Band */}
          <div className="pt-2 border-t border-[var(--border-subtle)]">
            {detailQuery.isLoading && !d ? (
              <div className="h-20 animate-pulse rounded-md bg-[var(--bg-elevated)]" />
            ) : d ? (
              <div className="space-y-2">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div className="min-w-0">
                    <h1 className="text-lg sm:text-xl font-bold font-[var(--font-display)] uppercase tracking-wide leading-tight">
                      {d.name}
                    </h1>
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-[11px] text-[var(--text-secondary)] mt-0.5">
                      {d.tournament && <span className="text-[var(--accent-turf)] font-semibold">{d.tournament}</span>}
                      {d.startTimeIst && (
                        <span className="inline-flex items-center gap-1" title={d.dateTimeGMT ? `UTC: ${d.dateTimeGMT}` : undefined}>
                          <Clock className="h-3 w-3" /> {d.startTimeIst}
                        </span>
                      )}
                      {d.venue && (
                        <span className="inline-flex items-center gap-1 truncate">
                          <MapPin className="h-3 w-3" /> {d.venue}
                        </span>
                      )}
                    </div>
                  </div>
                  <div className="flex items-center gap-2.5">
                    {d.teams.map((t, i) => (
                      <span key={`${t.name}-${i}`} className="inline-flex items-center gap-1.5 text-xs font-bold uppercase tracking-wide">
                        <RealTeamLogo name={t.name} img={t.img} />
                        <span className="hidden sm:inline">{t.shortName || t.name}</span>
                      </span>
                    ))}
                  </div>
                </div>

                {/* Scores row */}
                <div className="flex flex-wrap items-end justify-between gap-3 pt-2 border-t border-[var(--border-subtle)]">
                  <div className="space-y-0.5">
                    {effectiveScores.length > 0 ? (
                      effectiveScores.map((s, idx) => (
                        <div key={idx} className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5 text-sm sm:text-base font-mono tabular-nums">
                          <span className="font-sans text-xs text-[var(--text-secondary)] truncate max-w-[160px] sm:max-w-none">{s.inning}</span>
                          <strong className="text-2xl sm:text-3xl font-extrabold font-[var(--font-display)] tracking-tight leading-none whitespace-nowrap">{s.runs}/{s.wickets}</strong>
                          <span className="text-xs text-[var(--text-secondary)] whitespace-nowrap">({s.overs} ov)</span>
                          {s.runRate !== null && (
                            <span className="text-[11px] text-[var(--text-secondary)] whitespace-nowrap">RR {s.runRate.toFixed(2)}</span>
                          )}
                        </div>
                      ))
                    ) : (
                      <p className="text-xs text-[var(--text-secondary)]">Scores unavailable from provider yet.</p>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-3 text-xs font-mono tabular-nums">
                    {d.currentRunRate !== null && (
                      <div><span className="text-[var(--text-secondary)] mr-1">CRR</span><strong>{d.currentRunRate.toFixed(2)}</strong></div>
                    )}
                    {d.target !== null && (
                      <div><span className="text-[var(--text-secondary)] mr-1">TGT</span><strong className="text-[var(--accent-amber)]">{d.target}</strong></div>
                    )}
                    {d.requiredRunRate !== null && (
                      <div><span className="text-[var(--text-secondary)] mr-1">RRR</span><strong className="text-[var(--accent-turf)]">{d.requiredRunRate.toFixed(2)}</strong></div>
                    )}
                  </div>
                </div>

                {/* Status / Toss / Updated */}
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs pt-1.5 border-t border-[var(--border-subtle)]">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-semibold text-[var(--accent-turf)]">{effectiveStatus}</span>
                    {d.matchWinner && (
                      <span className="px-2 py-0.5 rounded-sm text-[10px] font-bold uppercase tracking-wider bg-[#D8A95A]/15 text-[var(--accent-amber)] border border-[#D8A95A]/35">
                        Winner: {d.matchWinner}
                      </span>
                    )}
                  </div>
                  <div className="flex flex-wrap items-center gap-3 text-[11px] text-[var(--text-secondary)]">
                    <span>Toss: {d.tossWinner ? `${d.tossWinner} (${d.tossChoice || '—'})` : 'Unavailable'}</span>
                    {d.fetchedAt && <span className="font-mono">Updated {new Date(d.fetchedAt).toLocaleTimeString()}</span>}
                  </div>
                </div>
              </div>
            ) : (
              <p className="text-sm text-[var(--accent-wicket)]">Could not load match details.</p>
            )}
          </div>
        </div>
      </header>

      {/* Desktop horizontal tabs */}
      <nav aria-label="Real match sections" className="hidden sm:block border-b border-[var(--border-subtle)] bg-[var(--bg-surface)]">
        <div className="max-w-6xl mx-auto px-5 flex gap-1" role="tablist">
          {REAL_TABS.map((t) => {
            const Icon = t.icon;
            const selected = activeTab === t.id;
            return (
              <button
                key={t.id}
                role="tab"
                type="button"
                aria-selected={selected}
                onClick={() => selectTab(t.id)}
                className={`min-h-[44px] px-4 inline-flex items-center gap-2 text-xs font-bold uppercase tracking-wider border-b-2 transition ${
                  selected ? 'border-[#D94C3D] text-[var(--text-primary)]' : 'border-transparent text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
                }`}
              >
                <Icon className="h-3.5 w-3.5" aria-hidden="true" />
                {t.label}
              </button>
            );
          })}
        </div>
      </nav>

      {/* Main Content */}
      <main className="flex-1 max-w-6xl w-full mx-auto px-3 sm:px-5 pt-4">
        {/* Honest provider capability note */}
        {d && !d.bbbEnabled && (
          <div className="mb-4 rounded-md px-3.5 py-2.5 text-xs surface-card border-l-[3px] border-l-[var(--accent-turf)] text-[var(--text-secondary)] flex items-start gap-2">
            <Info className="h-4 w-4 shrink-0 mt-0.5 text-[var(--accent-turf)]" />
            <span>
              <strong className="text-[var(--text-primary)]">Verified Data Notice:</strong> Served by CricketData.org&apos;s free tier (live scores &amp; full scorecards where published; delivery-by-delivery ball feed is unavailable — no fake deliveries are generated).
            </span>
          </div>
        )}

        {/* SCORECARD TAB */}
        {activeTab === 'scorecard' && (
          <div className="space-y-4">
            {detailQuery.isLoading && !d ? (
              <div className="surface-card rounded-lg h-64 animate-pulse" />
            ) : !d?.scorecard || d.scorecard.length === 0 ? (
              <div className="surface-card rounded-lg p-8 text-center space-y-2">
                <AlertTriangle className="h-8 w-8 text-[var(--accent-amber)] mx-auto" />
                <p className="font-semibold text-sm">Detailed Scorecard Unavailable</p>
                <p className="text-xs text-[var(--text-secondary)] max-w-md mx-auto">
                  {d?.note || 'CricketData.org has not published a detailed batting/bowling scorecard for this fixture on the free tier. Live match status and team scores above remain verified.'}
                </p>
              </div>
            ) : (
              <>
                <div className="flex flex-wrap gap-2">
                  {d.scorecard.map((inn, idx) => (
                    <button
                      key={`${inn.inning}-${idx}`}
                      type="button"
                      onClick={() => setSelectedInnings(idx)}
                      className={`min-h-[40px] px-3.5 rounded-md text-xs font-bold transition ${
                        idx === selectedInnings
                          ? 'bg-[var(--text-primary)] text-[var(--bg-stadium)]'
                          : 'surface-card text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
                      }`}
                    >
                      {inn.inning}
                      {inn.totalRuns !== null ? ` — ${inn.totalRuns}/${inn.totalWickets ?? 0} (${inn.totalOvers ?? 0})` : ''}
                    </button>
                  ))}
                </div>

                {activeInn && (
                  <>
                    {/* Highlights */}
                    {(topBatter || bestBowler) && (
                      <div className="grid sm:grid-cols-2 gap-3">
                        {topBatter && (
                          <div className="surface-card rounded-lg p-3.5 flex items-center justify-between border-l-[3px] border-l-[var(--accent-turf)]">
                            <div>
                              <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--accent-turf)]">Top Batter</div>
                              <div className="font-bold text-sm mt-0.5">{topBatter.batsman}</div>
                              <div className="text-[11px] text-[var(--text-secondary)]">{topBatter.dismissal}</div>
                            </div>
                            <div className="text-right font-mono tabular-nums">
                              <div className="text-2xl font-extrabold font-[var(--font-display)]">{topBatter.runs}</div>
                              <div className="text-[11px] text-[var(--text-secondary)]">({topBatter.balls}b · SR {topBatter.strikeRate.toFixed(1)})</div>
                            </div>
                          </div>
                        )}
                        {bestBowler && (
                          <div className="surface-card rounded-lg p-3.5 flex items-center justify-between border-l-[3px] border-l-[var(--accent-wicket)]">
                            <div>
                              <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--accent-amber)]">Best Bowler</div>
                              <div className="font-bold text-sm mt-0.5">{bestBowler.bowler}</div>
                              <div className="text-[11px] text-[var(--text-secondary)]">Economy {bestBowler.economy.toFixed(2)}</div>
                            </div>
                            <div className="text-right font-mono tabular-nums">
                              <div className="text-2xl font-extrabold font-[var(--font-display)] text-[var(--accent-wicket)]">{bestBowler.wickets}/{bestBowler.runs}</div>
                              <div className="text-[11px] text-[var(--text-secondary)]">({bestBowler.overs} ov · {bestBowler.maidens}m)</div>
                            </div>
                          </div>
                        )}
                      </div>
                    )}

                    {/* Batting Table */}
                    <section className="surface-card rounded-lg overflow-hidden">
                      <h3 className="px-4 py-2.5 font-[var(--font-display)] text-base font-bold uppercase tracking-wide border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]">
                        Batting — {activeInn.inning}
                      </h3>
                      <div className="overflow-x-auto">
                        <table className="w-full text-xs sm:text-sm">
                          <thead className="text-[var(--text-secondary)] text-[10px] uppercase tracking-wider border-b border-[var(--border-subtle)]">
                            <tr>
                              <th className="text-left py-2.5 px-4">Batter</th>
                              <th className="text-right py-2.5 px-2">R</th>
                              <th className="text-right py-2.5 px-2">B</th>
                              <th className="text-right py-2.5 px-2">4s</th>
                              <th className="text-right py-2.5 px-2">6s</th>
                              <th className="text-right py-2.5 px-4">SR</th>
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-[var(--border-subtle)]">
                            {activeInn.batting.map((b, bi) => (
                              <tr key={`${b.batsman}-${bi}`}>
                                <td className="py-2.5 px-4">
                                  <div className="font-semibold">{b.batsman}</div>
                                  <div className="text-[11px] text-[var(--text-secondary)]">{b.dismissal}</div>
                                </td>
                                <td className="py-2.5 px-2 text-right font-mono font-bold tabular-nums">{b.runs}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums text-[var(--text-secondary)]">{b.balls}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums">{b.fours}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums">{b.sixes}</td>
                                <td className="py-2.5 px-4 text-right font-mono tabular-nums text-[var(--text-secondary)]">{b.strikeRate.toFixed(1)}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                      <div className="px-4 py-2.5 text-xs border-t border-[var(--border-subtle)] flex flex-wrap justify-between gap-2 bg-[var(--bg-elevated)]/60">
                        <span>
                          Extras:{' '}
                          <strong className="font-mono">{activeInn.derivedExtras !== null ? activeInn.derivedExtras : 'Unavailable'}</strong>{' '}
                          <span className="text-[var(--text-secondary)] font-mono">
                            (wd {activeInn.wides}, nb {activeInn.noBalls})
                          </span>
                        </span>
                        <span className="font-mono font-bold tabular-nums">
                          Total: {activeInn.totalRuns ?? '—'}/{activeInn.totalWickets ?? '—'} ({activeInn.totalOvers ?? '—'} ov)
                        </span>
                      </div>
                    </section>

                    {/* Bowling Table */}
                    <section className="surface-card rounded-lg overflow-hidden">
                      <h3 className="px-4 py-2.5 font-[var(--font-display)] text-base font-bold uppercase tracking-wide border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]">
                        Bowling
                      </h3>
                      <div className="overflow-x-auto">
                        <table className="w-full text-xs sm:text-sm">
                          <thead className="text-[var(--text-secondary)] text-[10px] uppercase tracking-wider border-b border-[var(--border-subtle)]">
                            <tr>
                              <th className="text-left py-2.5 px-4">Bowler</th>
                              <th className="text-right py-2.5 px-2">O</th>
                              <th className="text-right py-2.5 px-2">M</th>
                              <th className="text-right py-2.5 px-2">R</th>
                              <th className="text-right py-2.5 px-2">W</th>
                              <th className="text-right py-2.5 px-2">Wd</th>
                              <th className="text-right py-2.5 px-2">Nb</th>
                              <th className="text-right py-2.5 px-4">Econ</th>
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-[var(--border-subtle)]">
                            {activeInn.bowling.map((bw, bi) => (
                              <tr key={`${bw.bowler}-${bi}`}>
                                <td className="py-2.5 px-4 font-semibold">{bw.bowler}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums">{bw.overs}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums text-[var(--text-secondary)]">{bw.maidens}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums">{bw.runs}</td>
                                <td className={`py-2.5 px-2 text-right font-mono font-bold tabular-nums ${bw.wickets > 0 ? 'text-[var(--accent-wicket)]' : 'text-[var(--text-secondary)]'}`}>{bw.wickets}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums text-[var(--text-secondary)]">{bw.wides}</td>
                                <td className="py-2.5 px-2 text-right font-mono tabular-nums text-[var(--text-secondary)]">{bw.noBalls}</td>
                                <td className="py-2.5 px-4 text-right font-mono tabular-nums text-[var(--text-secondary)]">{bw.economy.toFixed(2)}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    </section>
                    <p className="text-[11px] text-[var(--text-secondary)] px-1">
                      Fall of wickets: Unavailable from CricketData.org free scorecard response.
                    </p>
                  </>
                )}
              </>
            )}
          </div>
        )}

        {/* UPDATES TAB (persisted real score snapshots merged with live WS score_update frames) */}
        {activeTab === 'updates' && (
          <div className="space-y-3">
            {mergedSnapshots.length === 0 ? (
              <div className="surface-card rounded-lg p-8 text-center text-sm text-[var(--text-secondary)]">
                No persisted score updates recorded yet for this match.
              </div>
            ) : (
              mergedSnapshots.map((s) => (
                <article key={s.seq} className="surface-card rounded-lg p-4 space-y-2">
                  <div className="flex items-center justify-between text-xs gap-2">
                    <span className="font-mono font-bold text-[var(--accent-turf)] inline-flex items-center gap-1.5">
                      Snapshot #{s.seq} · {s.state}
                      {s.fromWs && (
                        <span className="px-1.5 py-0.5 rounded-sm bg-[#D94C3D] text-white text-[9px] uppercase tracking-wider">
                          WS Live
                        </span>
                      )}
                    </span>
                    <span className="text-[var(--text-secondary)] font-mono tabular-nums">
                      {new Date(s.fetchedAt).toLocaleString()}
                    </span>
                  </div>
                  <p className="text-sm font-semibold">{s.status}</p>
                  {s.scores.length > 0 && (
                    <div className="space-y-1 text-xs font-mono tabular-nums pt-1.5 border-t border-[var(--border-subtle)]">
                      {s.scores.map((sc, i) => (
                        <div key={i} className="flex justify-between">
                          <span className="font-sans text-[var(--text-secondary)]">{sc.inning}</span>
                          <strong>{sc.runs}/{sc.wickets} ({sc.overs} ov)</strong>
                        </div>
                      ))}
                    </div>
                  )}
                </article>
              ))
            )}
          </div>
        )}

        {/* CHAT TAB — fully working real-match fan chat room */}
        {activeTab === 'chat' && <ChatTab matchId={internalMatchId} />}

        {/* ASK TAB — fully grounded in real match snapshots + real scorecard */}
        {activeTab === 'ask' && <AskTab matchId={internalMatchId} />}

        {/* STATS TAB — real charts built strictly from real scorecard */}
        {activeTab === 'stats' && (
          <div className="space-y-4">
            {!activeInn || (batChartData.length === 0 && bowlChartData.length === 0) ? (
              <div className="surface-card rounded-lg p-8 text-center text-sm text-[var(--text-secondary)]">
                Player charts are unavailable until CricketData.org publishes a scorecard for this fixture.
              </div>
            ) : (
              <>
                {inningsCompareData.length > 0 && (
                  <section className="surface-card rounded-lg p-4">
                    <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-3">Innings Totals Comparison</h3>
                    <div className="h-52">
                      <ResponsiveContainer width="100%" height="100%">
                        <BarChart data={inningsCompareData}>
                          <CartesianGrid strokeDasharray="3 3" stroke={chartColors.grid} />
                          <XAxis dataKey="inning" tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <YAxis tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <Tooltip contentStyle={tooltipStyle} />
                          <Bar dataKey="runs" fill={chartColors.primary} radius={[3, 3, 0, 0]} />
                        </BarChart>
                      </ResponsiveContainer>
                    </div>
                  </section>
                )}

                {batChartData.length > 0 && (
                  <section className="surface-card rounded-lg p-4">
                    <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-3">Batting Runs — {activeInn.inning}</h3>
                    <div className="h-56">
                      <ResponsiveContainer width="100%" height="100%">
                        <BarChart data={batChartData}>
                          <CartesianGrid strokeDasharray="3 3" stroke={chartColors.grid} />
                          <XAxis dataKey="name" tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <YAxis tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <Tooltip contentStyle={tooltipStyle} />
                          <Bar dataKey="runs" fill={chartColors.primary} radius={[3, 3, 0, 0]} />
                        </BarChart>
                      </ResponsiveContainer>
                    </div>
                  </section>
                )}

                {bowlChartData.length > 0 && (
                  <section className="surface-card rounded-lg p-4">
                    <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-3">Bowler Wickets — {activeInn.inning}</h3>
                    <div className="h-52">
                      <ResponsiveContainer width="100%" height="100%">
                        <BarChart data={bowlChartData}>
                          <CartesianGrid strokeDasharray="3 3" stroke={chartColors.grid} />
                          <XAxis dataKey="name" tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <Tooltip contentStyle={tooltipStyle} />
                          <Bar dataKey="wickets" fill={chartColors.red} radius={[3, 3, 0, 0]} />
                        </BarChart>
                      </ResponsiveContainer>
                    </div>
                  </section>
                )}

                {batChartData.length > 0 && (
                  <section className="surface-card rounded-lg p-4">
                    <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-3">Batter Strike Rate — {activeInn.inning}</h3>
                    <div className="h-52">
                      <ResponsiveContainer width="100%" height="100%">
                        <BarChart data={batChartData}>
                          <CartesianGrid strokeDasharray="3 3" stroke={chartColors.grid} />
                          <XAxis dataKey="name" tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <YAxis tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <Tooltip contentStyle={tooltipStyle} />
                          <Bar dataKey="strikeRate" fill={chartColors.amber} radius={[3, 3, 0, 0]} />
                        </BarChart>
                      </ResponsiveContainer>
                    </div>
                  </section>
                )}

                {bowlChartData.length > 0 && (
                  <section className="surface-card rounded-lg p-4">
                    <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-3">Bowler Economy — {activeInn.inning}</h3>
                    <div className="h-52">
                      <ResponsiveContainer width="100%" height="100%">
                        <BarChart data={bowlChartData}>
                          <CartesianGrid strokeDasharray="3 3" stroke={chartColors.grid} />
                          <XAxis dataKey="name" tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <YAxis tick={{ fontSize: 11, fill: chartColors.steel }} />
                          <Tooltip contentStyle={tooltipStyle} />
                          <Bar dataKey="economy" fill={chartColors.steel} radius={[3, 3, 0, 0]} />
                        </BarChart>
                      </ResponsiveContainer>
                    </div>
                  </section>
                )}

                <p className="text-[11px] text-[var(--text-secondary)] px-1">
                  Source: Verified CricketData.org scorecard{d?.fetchedAt ? ` (fetched ${new Date(d.fetchedAt).toLocaleString()})` : ''}. Delivery-level charts (Manhattan/worm/wagon wheel) require ball-by-ball feeds unavailable on the free tier.
                </p>
              </>
            )}
          </div>
        )}

        {/* PREDICT TAB — honest capability gating */}
        {activeTab === 'predict' && (
          <div className="surface-card rounded-lg p-6 text-center space-y-3">
            <Trophy className="h-9 w-9 text-[var(--accent-amber)] mx-auto" />
            <h3 className="text-xl font-bold font-[var(--font-display)] uppercase tracking-wide">Over-by-Over Predictions Unavailable for This Match</h3>
            <p className="text-sm text-[var(--text-secondary)] max-w-md mx-auto">
              Real over-by-over predictions lock on the first actual delivery of each over. CricketData.org&apos;s free feed does not provide delivery-level data (<code className="font-mono">bbbEnabled: false</code>), so predictions are disabled here rather than guessing.
            </p>
            <Link
              to="/match/demo/predict"
              className="inline-flex items-center justify-center min-h-[44px] px-5 rounded-md bg-[#D8A95A] text-[#101820] font-bold uppercase tracking-wider text-xs hover:opacity-90 transition"
            >
              Try Live Predictions in Simulated DEMO Arena
            </Link>
          </div>
        )}
      </main>

      {/* Mobile bottom tab bar */}
      <nav aria-label="Real match sections" className="sm:hidden fixed bottom-0 inset-x-0 z-30 border-t border-[var(--border-subtle)] bg-[var(--bg-surface)] pb-[env(safe-area-inset-bottom)]">
        <div className="flex overflow-x-auto hide-scrollbar" role="tablist">
          {REAL_TABS.map((t) => {
            const Icon = t.icon;
            const selected = activeTab === t.id;
            return (
              <button
                key={t.id}
                role="tab"
                type="button"
                aria-selected={selected}
                onClick={() => selectTab(t.id)}
                className={`min-h-[54px] flex-1 min-w-[66px] px-1.5 flex flex-col items-center justify-center gap-0.5 text-[10px] font-bold uppercase tracking-wide whitespace-nowrap border-t-2 transition ${
                  selected ? 'border-[#D94C3D] text-[var(--text-primary)]' : 'border-transparent text-[var(--text-secondary)]'
                }`}
              >
                <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{t.mobileLabel}</span>
              </button>
            );
          })}
        </div>
      </nav>
    </div>
  );
}
