import type { RealMatchDetail, RealScore, RealScoreUpdateFrame, RealSnapshotRow } from '../types/api';

export interface MergedRealSnapshot {
  seq: number;
  state: string;
  status: string;
  scores: RealScore[];
  currentRunRate: number | null;
  target: number | null;
  requiredRunRate: number | null;
  fetchedAt: string;
  fromWs: boolean;
}

export interface ResolvedRealMatchLiveView {
  mergedSnapshots: MergedRealSnapshot[];
  latestLiveSnap: MergedRealSnapshot | null;
  usingSnapshot: boolean;
  effectiveScores: RealScore[];
  effectiveStatus: string;
  effectiveState: string;
  effectiveCrr: number | null;
  effectiveTarget: number | null;
  effectiveRrr: number | null;
  effectiveUpdatedAt: string | null;
  effectiveFreshness: string;
  isLive: boolean;
}

const STALE_AFTER_MS = 15 * 60 * 1000;

function parseTimestamp(iso: string | null | undefined): number {
  if (!iso) return Number.NaN;
  return Date.parse(iso);
}

/**
 * Merges persisted REST snapshots (snake_case) with live WebSocket score_update frames
 * (camelCase) deduped by sequence number, and selects whichever source (detail vs newest
 * snapshot) has the strictly newer `fetchedAt` timestamp so the scoreboard header never
 * displays stale metrics after a REST or WebSocket snapshot update.
 */
export function resolveRealMatchLiveView(
  internalMatchId: string,
  detail: RealMatchDetail | undefined,
  restSnapshots: RealSnapshotRow[],
  realScoreUpdates: RealScoreUpdateFrame[],
  nowMs: number = Date.now(),
): ResolvedRealMatchLiveView {
  const snapshotMap = new Map<number, MergedRealSnapshot>();

  for (const s of restSnapshots) {
    let parsed: RealScore[] = [];
    try {
      const raw = JSON.parse(s.scores_json);
      if (Array.isArray(raw)) parsed = raw as RealScore[];
    } catch {
      parsed = [];
    }
    snapshotMap.set(s.seq, {
      seq: s.seq,
      state: s.state,
      status: s.status_text || 'Status unavailable',
      scores: parsed,
      currentRunRate: s.current_rr ?? null,
      target: s.target ?? null,
      requiredRunRate: s.required_rr ?? null,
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
        currentRunRate: u.currentRunRate ?? null,
        target: u.target ?? null,
        requiredRunRate: u.requiredRunRate ?? null,
        fetchedAt: u.fetchedAt,
        fromWs: true,
      });
    }
  }

  const mergedSnapshots = Array.from(snapshotMap.values()).sort((a, b) => b.seq - a.seq);
  const latestLiveSnap = mergedSnapshots.length > 0 ? mergedSnapshots[0] : null;

  const snapTs = parseTimestamp(latestLiveSnap?.fetchedAt);
  const detailTs = parseTimestamp(detail?.fetchedAt);
  const usingSnapshot = Boolean(
    latestLiveSnap &&
      (!detail ||
        (!Number.isNaN(snapTs) && (Number.isNaN(detailTs) || snapTs > detailTs))),
  );

  const effectiveScores =
    usingSnapshot && latestLiveSnap && latestLiveSnap.scores.length > 0
      ? latestLiveSnap.scores
      : (detail?.scores ?? []);

  const effectiveStatus =
    usingSnapshot && latestLiveSnap && latestLiveSnap.status
      ? latestLiveSnap.status
      : (detail?.status || 'Status unavailable');

  const effectiveState =
    usingSnapshot && latestLiveSnap && latestLiveSnap.state
      ? latestLiveSnap.state
      : (detail?.state ?? '');

  const effectiveCrr = usingSnapshot && latestLiveSnap
    ? (latestLiveSnap.currentRunRate ?? detail?.currentRunRate ?? null)
    : (detail?.currentRunRate ?? null);

  const effectiveTarget = usingSnapshot && latestLiveSnap
    ? (latestLiveSnap.target ?? detail?.target ?? null)
    : (detail?.target ?? null);

  const effectiveRrr = usingSnapshot && latestLiveSnap
    ? (latestLiveSnap.requiredRunRate ?? detail?.requiredRunRate ?? null)
    : (detail?.requiredRunRate ?? null);

  const effectiveUpdatedAt =
    usingSnapshot && latestLiveSnap?.fetchedAt
      ? latestLiveSnap.fetchedAt
      : (detail?.fetchedAt ?? null);

  const isLive = effectiveState === 'LIVE';
  const updatedTs = parseTimestamp(effectiveUpdatedAt);
  let effectiveFreshness: string;
  if (!isLive) {
    effectiveFreshness = detail?.freshness && detail.freshness !== 'LIVE'
      ? detail.freshness
      : (effectiveState === 'UPCOMING' ? 'UPCOMING' : 'COMPLETED');
  } else if (!Number.isNaN(updatedTs) && nowMs - updatedTs > STALE_AFTER_MS) {
    effectiveFreshness = 'STALE';
  } else if (usingSnapshot) {
    effectiveFreshness = 'LIVE';
  } else {
    effectiveFreshness = detail?.freshness ?? 'LIVE';
  }

  return {
    mergedSnapshots,
    latestLiveSnap,
    usingSnapshot,
    effectiveScores,
    effectiveStatus,
    effectiveState,
    effectiveCrr,
    effectiveTarget,
    effectiveRrr,
    effectiveUpdatedAt,
    effectiveFreshness,
    isLive,
  };
}
