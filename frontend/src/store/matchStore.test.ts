import { describe, expect, it, beforeEach } from 'vitest';
import { useMatchStore } from './matchStore';
import type { BallMessage, RealScoreUpdateFrame } from '../types/api';

function makeBall(seq: number, overrides: Partial<BallMessage> = {}): BallMessage {
  return {
    type: 'ball',
    matchId: 'demo',
    gameNo: 1,
    seq,
    innings: 1,
    overNo: Math.ceil(seq / 6),
    ballInOver: ((seq - 1) % 6) + 1,
    striker: 'Arjun Deshmukh',
    nonStriker: 'Karthikeya Rao',
    bowler: 'Aditya Sawant',
    runsBat: 1,
    extras: 0,
    extraType: 'none',
    isLegal: true,
    wicketType: null,
    playerOut: null,
    fielder: null,
    shotZone: 'cover',
    isFreeHit: false,
    commentary: 'Single taken.',
    createdAt: new Date().toISOString(),
    score: {
      runs: seq,
      wickets: 0,
      overs: `0.${seq % 6}`,
      runRate: 6.0,
      target: null,
      requiredRunRate: null,
    },
    ...overrides,
  };
}

describe('useMatchStore', () => {
  beforeEach(() => {
    useMatchStore.getState().resetMatchData();
  });

  it('deduplicates repeated seq values', () => {
    const store = useMatchStore.getState();
    store.ingestBall(makeBall(1));
    store.ingestBall(makeBall(1));
    store.ingestBall(makeBall(2));
    expect(useMatchStore.getState().balls.map((b) => b.seq)).toEqual([1, 2]);
  });

  it('announces wickets and boundaries via aria-live but not plain singles', () => {
    const store = useMatchStore.getState();
    store.ingestBall(makeBall(1, { runsBat: 1 }));
    expect(useMatchStore.getState().announcement).toBe('');

    store.ingestBall(makeBall(2, { runsBat: 6 }));
    expect(useMatchStore.getState().announcement).toContain('Six!');

    store.ingestBall(makeBall(3, { runsBat: 0, wicketType: 'bowled', playerOut: 'Arjun Deshmukh' }));
    expect(useMatchStore.getState().announcement).toContain('Wicket!');
  });

  it('ignores historical replay ball age when measuring live latency', () => {
    const store = useMatchStore.getState();
    const oldTs = new Date(Date.now() - 120_000).toISOString();
    store.ingestBall(makeBall(10, { createdAt: oldTs }));
    expect(useMatchStore.getState().latencyMs).toBeNull();
  });

  it('deduplicates and orders real score_update frames and clears on reset', () => {
    const store = useMatchStore.getState();
    const mk = (seq: number, status: string): RealScoreUpdateFrame => ({
      type: 'score_update',
      source: 'REAL',
      matchId: 'real-abc',
      seq,
      state: 'LIVE',
      status,
      scores: [{ runs: 10 * seq, wickets: 1, overs: seq, inning: 'IND Inning 1', runRate: 10 }],
      currentRunRate: 10,
      target: null,
      requiredRunRate: null,
      fetchedAt: new Date().toISOString(),
    });
    store.ingestRealScoreUpdate(mk(2, 'Update 2'));
    store.ingestRealScoreUpdate(mk(1, 'Update 1'));
    store.ingestRealScoreUpdate(mk(2, 'Duplicate Update 2'));

    const updates = useMatchStore.getState().realScoreUpdates;
    expect(updates.map((u) => u.seq)).toEqual([1, 2]);
    expect(updates[1].status).toBe('Update 2');
    expect(useMatchStore.getState().lastSeq).toBe(2);

    store.resetMatchData();
    expect(useMatchStore.getState().realScoreUpdates).toEqual([]);
    expect(useMatchStore.getState().lastSeq).toBe(0);
  });

  it('updates authenticated display name cleanly without altering role or email', () => {
    const store = useMatchStore.getState();
    store.setAuth('tok', { id: 1, email: 'fan@test.com', name: 'Old Name', role: 'FAN' });
    store.updateUserName('New Fan Name');
    expect(useMatchStore.getState().user).toEqual({
      id: 1,
      email: 'fan@test.com',
      name: 'New Fan Name',
      role: 'FAN',
    });
  });
});
