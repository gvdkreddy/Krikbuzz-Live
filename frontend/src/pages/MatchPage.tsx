import { Suspense, lazy, useEffect, useRef, useState } from 'react';
import { useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Radio, ClipboardList, Trophy, MessageSquare, Sparkles, BarChart3, Globe } from 'lucide-react';
import { api } from '../lib/api';
import { useMatchSocket } from '../hooks/useMatchSocket';
import { useMatchStore } from '../store/matchStore';
import { ScoreboardHeader } from '../components/ScoreboardHeader';
import { MatchesTab } from '../components/tabs/MatchesTab';
import { LiveTab } from '../components/tabs/LiveTab';
import { ScorecardTab } from '../components/tabs/ScorecardTab';
import { PredictTab } from '../components/tabs/PredictTab';
import { ChatTab } from '../components/tabs/ChatTab';
import { AskTab } from '../components/tabs/AskTab';

const StatsTab = lazy(() =>
  import('../components/tabs/StatsTab').then((m) => ({ default: m.StatsTab }))
);

type TabId = 'live' | 'matches' | 'scorecard' | 'predict' | 'chat' | 'ask' | 'stats';

const TABS: { id: TabId; label: string; mobileLabel: string; icon: typeof Radio }[] = [
  { id: 'matches', label: 'Matches', mobileLabel: 'Matches', icon: Globe },
  { id: 'live', label: 'Demo Live', mobileLabel: 'Live', icon: Radio },
  { id: 'scorecard', label: 'Scorecard', mobileLabel: 'Card', icon: ClipboardList },
  { id: 'predict', label: 'Predict', mobileLabel: 'Predict', icon: Trophy },
  { id: 'chat', label: 'Chat', mobileLabel: 'Chat', icon: MessageSquare },
  { id: 'ask', label: 'Ask', mobileLabel: 'Ask', icon: Sparkles },
  { id: 'stats', label: 'Stats', mobileLabel: 'Stats', icon: BarChart3 },
];

export function MatchPage() {
  const { matchId = 'demo', tab } = useParams();
  const initialTab: TabId =
    tab && TABS.some((t) => t.id === tab) ? (tab as TabId) : 'matches';
  const [activeTab, setActiveTab] = useState<TabId>(initialTab);
  const [lastUpdatedAt, setLastUpdatedAt] = useState<Date | null>(null);
  const queryClient = useQueryClient();
  const refetchTimerRef = useRef<number | null>(null);

  const announcement = useMatchStore((s) => s.announcement);
  const lastSeq = useMatchStore((s) => s.lastSeq);
  const setSummaries = useMatchStore((s) => s.setSummaries);
  const resetMatchData = useMatchStore((s) => s.resetMatchData);

  useEffect(() => {
    if (tab && TABS.some((t) => t.id === tab)) {
      setActiveTab(tab as TabId);
    }
  }, [tab]);

  useEffect(() => {
    resetMatchData();
  }, [matchId, resetMatchData]);

  useMatchSocket(matchId);

  const matchesQuery = useQuery({
    queryKey: ['matches'],
    queryFn: () => api.listMatches(),
    staleTime: 15_000,
  });

  // Stable query key (no lastSeq!) prevents request storms during WebSocket replay.
  const scorecardQuery = useQuery({
    queryKey: ['scorecard', matchId],
    queryFn: () => api.getScorecard(matchId),
    staleTime: 2500,
  });

  // Summaries are also pushed live over WebSocket; poll gently every 30s as backup.
  const summariesQuery = useQuery({
    queryKey: ['summaries', matchId],
    queryFn: () => api.getSummaries(matchId),
    staleTime: 30_000,
    refetchInterval: 30_000,
  });

  // Throttle scorecard invalidation to at most once every 1.8s when live balls arrive.
  useEffect(() => {
    if (lastSeq <= 0 || refetchTimerRef.current !== null) return;
    refetchTimerRef.current = window.setTimeout(() => {
      refetchTimerRef.current = null;
      void queryClient.invalidateQueries({ queryKey: ['scorecard', matchId] });
    }, 1800);
  }, [lastSeq, matchId, queryClient]);

  useEffect(() => {
    return () => {
      if (refetchTimerRef.current !== null) {
        window.clearTimeout(refetchTimerRef.current);
        refetchTimerRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    if (scorecardQuery.data) {
      setLastUpdatedAt(new Date());
    }
  }, [scorecardQuery.data]);

  useEffect(() => {
    if (summariesQuery.data) {
      setSummaries(summariesQuery.data);
    }
  }, [summariesQuery.data, setSummaries]);

  const match = matchesQuery.data?.matches.find((m) => m.id === matchId);

  return (
    <div className="min-h-screen flex flex-col pb-20 sm:pb-8">
      {/* Accessible screen-reader announcements ONLY for wickets, boundaries, and over totals */}
      <div className="sr-only" role="status" aria-live="polite" aria-atomic="true">
        {announcement}
      </div>

      <ScoreboardHeader
        match={match}
        scorecard={scorecardQuery.data}
        lastUpdatedAt={lastUpdatedAt}
        showDemoScoreboard={activeTab !== 'matches'}
      />

      {/* Desktop horizontal tabs */}
      <nav
        aria-label="Match sections"
        className="hidden sm:block border-b border-[var(--border-subtle)] bg-[var(--bg-surface)]"
      >
        <div className="max-w-6xl mx-auto px-4 flex gap-1 overflow-x-auto hide-scrollbar" role="tablist">
          {TABS.map((t) => {
            const Icon = t.icon;
            const selected = activeTab === t.id;
            return (
              <button
                key={t.id}
                role="tab"
                type="button"
                aria-selected={selected}
                onClick={() => setActiveTab(t.id)}
                className={`min-h-[44px] px-4 inline-flex items-center gap-2 text-xs font-bold uppercase tracking-wider whitespace-nowrap border-b-2 transition ${
                  selected
                    ? 'border-[#D94C3D] text-[var(--text-primary)]'
                    : 'border-transparent text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
                }`}
              >
                <Icon className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                {t.label}
              </button>
            );
          })}
        </div>
      </nav>

      <main className="flex-1 max-w-6xl w-full mx-auto px-3 sm:px-4 pt-5">
        <div role="tabpanel" aria-label={activeTab}>
          {activeTab === 'live' && (
            <LiveTab matchId={matchId} loading={scorecardQuery.isLoading} />
          )}
          {activeTab === 'matches' && (
            <MatchesTab demoMatch={match} onOpenDemo={() => setActiveTab('live')} />
          )}
          {activeTab === 'scorecard' && (
            <ScorecardTab
              scorecard={scorecardQuery.data}
              isLoading={scorecardQuery.isLoading}
              isError={scorecardQuery.isError}
              onRetry={() => void scorecardQuery.refetch()}
            />
          )}
          {activeTab === 'predict' && <PredictTab matchId={matchId} />}
          {activeTab === 'chat' && <ChatTab matchId={matchId} />}
          {activeTab === 'ask' && <AskTab matchId={matchId} />}
          {activeTab === 'stats' && (
            <Suspense
              fallback={<div className="surface-card rounded-lg h-64 animate-pulse" />}
            >
              <StatsTab scorecard={scorecardQuery.data} />
            </Suspense>
          )}
        </div>
      </main>

      {/* Mobile-first sticky bottom tab bar (44px+ touch targets, zero wrap) */}
      <nav
        aria-label="Match sections"
        className="sm:hidden fixed bottom-0 inset-x-0 z-30 border-t border-[var(--border-subtle)] bg-[var(--bg-surface)] pb-[env(safe-area-inset-bottom)]"
      >
        <div className="flex overflow-x-auto hide-scrollbar" role="tablist">
          {TABS.map((t) => {
            const Icon = t.icon;
            const selected = activeTab === t.id;
            return (
              <button
                key={t.id}
                role="tab"
                type="button"
                aria-selected={selected}
                onClick={() => setActiveTab(t.id)}
                className={`min-h-[54px] flex-1 min-w-[62px] px-1 flex flex-col items-center justify-center gap-0.5 text-[10px] font-bold uppercase tracking-wide whitespace-nowrap border-t-2 transition ${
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
