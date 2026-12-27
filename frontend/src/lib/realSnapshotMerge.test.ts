import { describe, expect, it } from 'vitest';
import { resolveRealMatchLiveView } from './realSnapshotMerge';
import type { RealMatchDetail, RealScoreUpdateFrame, RealSnapshotRow } from '../types/api';

function makeDetail(overrides: Partial<RealMatchDetail> = {}): RealMatchDetail {
  return {
    id: 'abc',
    internalMatchId: 'real-abc',
    name: 'Gujarat vs Mumbai',
    tournament: 'Vijay Hazare Trophy',
    matchType: 'odi',
    state: 'LIVE',
    freshness: 'LIVE',
    status: 'Gujarat opt to bat',
    matchWinner: null,
    venue: 'Ahmedabad',
    date: '2026-12-27',
    dateTimeGMT: '2026-12-27T03:30:00',
    startTimeIst: '27 Dec, 9:00 AM IST',
    tossWinner: 'Gujarat',
    tossChoice: 'bat',
    matchStarted: true,
    matchEnded: false,
    bbbEnabled: false,
    teams: [],
    scores: [{ runs: 164, wickets: 2, overs: 24, inning: 'Gujarat Inning 1', runRate: 6.83 }],
    currentRunRate: 6.83,
    target: null,
    requiredRunRate: null,
    scorecard: [],
    note: null,
    fetchedAt: '2026-12-27T06:15:00.000Z',
    fromCache: true,
    hitsUsedToday: 40,
    hitsLimit: 90,
    ...overrides,
  };
}

describe('resolveRealMatchLiveView', () => {
  const now = Date.parse('2026-12-27T06:45:00.000Z');

  it('prefers a strictly newer REST snapshot (snake_case) even when not from WebSocket', () => {
    const rest: RealSnapshotRow[] = [
      {
        match_id: 'real-abc',
        seq: 2,
        state: 'LIVE',
        status_text: 'Gujarat need 12 runs',
        scores_json: JSON.stringify([
          { runs: 298, wickets: 6, overs: 43.5, inning: 'Gujarat Inning 1', runRate: 6.8 },
        ]),
        current_rr: 6.8,
        target: 310,
        required_rr: 1.95,
        fetched_at: '2026-12-27T06:40:00.000Z',
      },
    ];

    const view = resolveRealMatchLiveView('real-abc', makeDetail(), rest, [], now);

    expect(view.usingSnapshot).toBe(true);
    expect(view.effectiveScores[0].runs).toBe(298);
    expect(view.effectiveScores[0].wickets).toBe(6);
    expect(view.effectiveStatus).toBe('Gujarat need 12 runs');
    expect(view.effectiveCrr).toBe(6.8);
    expect(view.effectiveTarget).toBe(310);
    expect(view.effectiveRrr).toBe(1.95);
    expect(view.effectiveUpdatedAt).toBe('2026-12-27T06:40:00.000Z');
    expect(view.effectiveFreshness).toBe('LIVE');
  });

  it('prefers newer WebSocket frame (camelCase) and deduplicates by seq ignoring other matches', () => {
    const rest: RealSnapshotRow[] = [
      {
        match_id: 'real-abc',
        seq: 2,
        state: 'LIVE',
        status_text: 'REST seq 2',
        scores_json: JSON.stringify([{ runs: 200, wickets: 3, overs: 30, inning: 'Gujarat Inning 1', runRate: 6.67 }]),
        current_rr: 6.67,
        target: null,
        required_rr: null,
        fetched_at: '2026-12-27T06:30:00.000Z',
      },
    ];
    const ws: RealScoreUpdateFrame[] = [
      {
        type: 'score_update',
        source: 'REAL',
        matchId: 'real-abc',
        seq: 2,
        state: 'LIVE',
        status: 'WS seq 2',
        scores: [{ runs: 204, wickets: 3, overs: 30.2, inning: 'Gujarat Inning 1', runRate: 6.72 }],
        currentRunRate: 6.72,
        target: null,
        requiredRunRate: null,
        fetchedAt: '2026-12-27T06:31:00.000Z',
      },
      {
        type: 'score_update',
        source: 'REAL',
        matchId: 'real-other',
        seq: 99,
        state: 'LIVE',
        status: 'Wrong match',
        scores: [{ runs: 999, wickets: 0, overs: 10, inning: 'Other', runRate: 99.9 }],
        currentRunRate: 99.9,
        target: null,
        requiredRunRate: null,
        fetchedAt: '2026-12-27T06:44:00.000Z',
      },
    ];

    const view = resolveRealMatchLiveView('real-abc', makeDetail(), rest, ws, now);

    expect(view.mergedSnapshots).toHaveLength(1);
    expect(view.effectiveScores[0].runs).toBe(204);
    expect(view.effectiveStatus).toBe('WS seq 2');
    expect(view.effectiveCrr).toBe(6.72);
    expect(view.effectiveUpdatedAt).toBe('2026-12-27T06:31:00.000Z');
  });

  it('keeps newer detail when persisted snapshot is older', () => {
    const rest: RealSnapshotRow[] = [
      {
        match_id: 'real-abc',
        seq: 1,
        state: 'LIVE',
        status_text: 'Older snapshot',
        scores_json: JSON.stringify([{ runs: 100, wickets: 1, overs: 15, inning: 'Gujarat Inning 1', runRate: 6.67 }]),
        current_rr: 6.67,
        target: null,
        required_rr: null,
        fetched_at: '2026-12-27T06:00:00.000Z',
      },
    ];

    const view = resolveRealMatchLiveView('real-abc', makeDetail(), rest, [], now);

    expect(view.usingSnapshot).toBe(false);
    expect(view.effectiveScores[0].runs).toBe(164);
    expect(view.effectiveCrr).toBe(6.83);
    expect(view.effectiveUpdatedAt).toBe('2026-12-27T06:15:00.000Z');
  });

  it('marks live match as STALE when effective timestamp exceeds 15 minutes', () => {
    const view = resolveRealMatchLiveView(
      'real-abc',
      makeDetail({ fetchedAt: '2026-12-27T06:00:00.000Z' }),
      [],
      [],
      now,
    );
    expect(view.effectiveFreshness).toBe('STALE');
  });
});
