import { useEffect, useRef } from 'react';
import { api } from '../lib/api';
import { useMatchStore } from '../store/matchStore';
import type { BallMessage, ChatMessageView, InningsSummaryView, LeaderboardResponse, LiveCricketResponse, RealScoreUpdateFrame, TargetWindow } from '../types/api';

/**
 * Manages the native WebSocket connection to /ws?matchId=<id>&since=<seq>.
 * Features:
 * - Exponential backoff with jitter on disconnect
 * - Immediate reconnect on `online` and `visibilitychange` events
 * - Duplicate suppression and automatic REST gap backfill
 * - Live updates for ball, commentary, chat, leaderboard, prediction_window, summary, presence, reaction
 */
export function useMatchSocket(matchId: string) {
  const wsRef = useRef<WebSocket | null>(null);
  const retryAttemptRef = useRef(0);
  const reconnectTimerRef = useRef<number | null>(null);
  const closedIntentionallyRef = useRef(false);
  const gapFetchingRef = useRef(false);

  useEffect(() => {
    closedIntentionallyRef.current = false;
    const store = useMatchStore.getState();
    const replayBatch: BallMessage[] = [];
    let replayFlushTimer: number | null = null;

    const clearTimer = () => {
      if (reconnectTimerRef.current !== null) {
        window.clearTimeout(reconnectTimerRef.current);
        reconnectTimerRef.current = null;
      }
    };

    const scheduleReconnect = () => {
      if (closedIntentionallyRef.current) return;
      clearTimer();
      if (!navigator.onLine) {
        useMatchStore.getState().setConnectionState('offline');
        return;
      }
      useMatchStore.getState().setConnectionState('reconnecting');
      const attempt = retryAttemptRef.current++;
      const baseMs = Math.min(1000 * Math.pow(1.6, attempt), 15_000);
      const jitterMs = Math.random() * 500;
      reconnectTimerRef.current = window.setTimeout(connect, baseMs + jitterMs);
    };

    const isRealMatch = matchId.startsWith('real-');

    const backfillGap = async (fromSeq: number) => {
      if (gapFetchingRef.current || closedIntentionallyRef.current || isRealMatch) return;
      gapFetchingRef.current = true;
      try {
        const res = await api.getBalls(matchId, fromSeq);
        if (!closedIntentionallyRef.current) {
          useMatchStore.getState().ingestBalls(res.balls);
        }
      } catch {
        // retry on next ball or reconnect
      } finally {
        gapFetchingRef.current = false;
      }
    };

    const connect = () => {
      if (closedIntentionallyRef.current) return;
      clearTimer();
      if (wsRef.current && (wsRef.current.readyState === WebSocket.OPEN || wsRef.current.readyState === WebSocket.CONNECTING)) {
        return;
      }
      const lastSeq = useMatchStore.getState().lastSeq;
      const wsOverride = (import.meta.env.VITE_WS_BASE_URL ?? '').replace(/\/+$/, '');
      const apiOverride = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/+$/, '');
      let wsOrigin: string;
      if (wsOverride) {
        wsOrigin = wsOverride;
      } else if (apiOverride) {
        wsOrigin = apiOverride.replace(/^http/i, 'ws');
      } else {
        const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
        wsOrigin = `${protocol}//${window.location.host}`;
      }
      const url = `${wsOrigin}/ws?matchId=${encodeURIComponent(matchId)}&since=${lastSeq}`;

      const ws = new WebSocket(url);
      wsRef.current = ws;

      ws.onopen = () => {
        retryAttemptRef.current = 0;
        useMatchStore.getState().setConnectionState('live');
      };

      ws.onmessage = (event) => {
        try {
          const data = JSON.parse(event.data);
          const s = useMatchStore.getState();

          if (data.type === 'ball') {
            const ball = data as BallMessage;
            const prevSeq = s.lastSeq;
            if (prevSeq > 0 && ball.seq > prevSeq + 1) {
              void backfillGap(prevSeq);
            }
            const ballAgeMs = Date.now() - Date.parse(ball.createdAt);
            const isHistoricalReplay = Number.isFinite(ballAgeMs) && ballAgeMs > 5000;
            if (isHistoricalReplay) {
              // Batch historical replay balls so Zustand doesn't thrash thousands of re-renders on connect
              replayBatch.push(ball);
              if (replayFlushTimer === null) {
                replayFlushTimer = window.setTimeout(() => {
                  replayFlushTimer = null;
                  if (replayBatch.length > 0) {
                    const batch = replayBatch.splice(0, replayBatch.length);
                    useMatchStore.getState().ingestBalls(batch);
                  }
                }, 80);
              }
            } else {
              if (replayBatch.length > 0) {
                const batch = replayBatch.splice(0, replayBatch.length);
                s.ingestBalls(batch);
              }
              useMatchStore.getState().ingestBall(ball);
            }
          } else if (data.type === 'commentary') {
            const lang = data.lang === 'hi' || data.lang === 'te' ? data.lang : 'en';
            s.setCommentary(Number(data.seq), lang, String(data.line));
          } else if (data.type === 'chat') {
            if (data.action === 'delete' && data.messageId) {
              s.removeChat(Number(data.messageId));
            } else if (data.message) {
              s.appendChat(data.message as ChatMessageView);
            }
          } else if (data.type === 'leaderboard' && data.data) {
            s.setLeaderboard(data.data as LeaderboardResponse);
          } else if (data.type === 'prediction_window' && data.window) {
            s.setPredictionWindow(data.window as TargetWindow);
          } else if (data.type === 'summary' && data.summary) {
            s.addSummary(data.summary as InningsSummaryView);
          } else if (data.type === 'presence' && typeof data.count === 'number') {
            s.setPresenceCount(data.count);
          } else if (data.type === 'reaction' && data.emoji) {
            s.addReaction(String(data.emoji));
          } else if (data.type === 'real_matches' && data.data) {
            s.setRealMatches(data.data as LiveCricketResponse);
          } else if (data.type === 'score_update' && typeof data.seq === 'number') {
            s.ingestRealScoreUpdate(data as RealScoreUpdateFrame);
          }
        } catch {
          // ignore malformed frame
        }
      };

      ws.onclose = () => {
        wsRef.current = null;
        scheduleReconnect();
      };

      ws.onerror = () => {
        ws.close();
      };
    };

    const handleOnline = () => {
      retryAttemptRef.current = 0;
      connect();
    };

    const handleOffline = () => {
      useMatchStore.getState().setConnectionState('offline');
    };

    const handleVisibility = () => {
      if (document.visibilityState === 'visible') {
        if (!wsRef.current || wsRef.current.readyState !== WebSocket.OPEN) {
          retryAttemptRef.current = 0;
          connect();
        }
      }
    };

    if (!navigator.onLine) {
      store.setConnectionState('offline');
    } else {
      connect();
    }

    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    document.addEventListener('visibilitychange', handleVisibility);

    return () => {
      closedIntentionallyRef.current = true;
      clearTimer();
      if (replayFlushTimer !== null) {
        window.clearTimeout(replayFlushTimer);
        replayFlushTimer = null;
      }
      replayBatch.length = 0;
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      document.removeEventListener('visibilitychange', handleVisibility);
      if (wsRef.current) {
        wsRef.current.close();
        wsRef.current = null;
      }
    };
  }, [matchId]);
}
