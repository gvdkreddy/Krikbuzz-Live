import { describe, expect, it, beforeEach } from 'vitest';
import { useMatchStore } from './matchStore';
import type { BallMessage } from '../types/api';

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
});
