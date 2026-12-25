import { create } from 'zustand';
import type {
  BallMessage,
  ChatMessageView,
  InningsSummaryView,
  LeaderboardResponse,
  LiveCricketResponse,
  RealScoreUpdateFrame,
  TargetWindow,
  UserView,
} from '../types/api';

export type ConnectionState = 'live' | 'reconnecting' | 'offline';
export type CommentaryLang = 'en' | 'hi' | 'te';

interface FloatingReaction {
  id: string;
  emoji: string;
}

interface FlashEvent {
  id: number;
  label: string;
  kind: 'four' | 'six' | 'wicket';
}

interface MatchState {
  // Auth
  token: string | null;
  user: UserView | null;
  authModalOpen: boolean;
  authModalReason: string | null;

  // Theme & preferences
  theme: 'dark' | 'light';
  lang: CommentaryLang;

  // Live stream state
  connectionState: ConnectionState;
  latencyMs: number | null;
  presenceCount: number;
  lastSeq: number;
  balls: BallMessage[];
  commentaryBySeq: Record<string, string>; // `${seq}:${lang}` -> line
  chatMessages: ChatMessageView[];
  leaderboard: LeaderboardResponse | null;
  predictionWindow: TargetWindow | null;
  realMatches: LiveCricketResponse | null;
  realScoreUpdates: RealScoreUpdateFrame[];
  summaries: InningsSummaryView[];
  announcement: string;
  flashEvent: FlashEvent | null;
  reactions: FloatingReaction[];

  // Actions
  setAuth: (token: string, user: UserView) => void;
  updateUserName: (name: string) => void;
  logout: () => void;
  openAuthModal: (reason?: string) => void;
  closeAuthModal: () => void;
  toggleTheme: () => void;
  setLang: (lang: CommentaryLang) => void;
  setConnectionState: (s: ConnectionState) => void;
  setLatencyMs: (ms: number | null) => void;
  setPresenceCount: (count: number) => void;
  resetMatchData: () => void;
  ingestBall: (ball: BallMessage) => void;
  ingestBalls: (balls: BallMessage[]) => void;
  setCommentary: (seq: number, lang: CommentaryLang, line: string) => void;
  setChatMessages: (msgs: ChatMessageView[]) => void;
  appendChat: (msg: ChatMessageView) => void;
  removeChat: (messageId: number) => void;
  setLeaderboard: (lb: LeaderboardResponse) => void;
  setPredictionWindow: (w: TargetWindow) => void;
  setRealMatches: (rm: LiveCricketResponse) => void;
  ingestRealScoreUpdate: (update: RealScoreUpdateFrame) => void;
  addSummary: (s: InningsSummaryView) => void;
  setSummaries: (list: InningsSummaryView[]) => void;
  addReaction: (emoji: string) => void;
}

const MAX_CLIENT_BALLS = 300;
const MAX_CHAT_MESSAGES = 120;

function readInitialAuth(): { token: string | null; user: UserView | null } {
  try {
    const token = localStorage.getItem('kb_token');
    const rawUser = localStorage.getItem('kb_user');
    return { token, user: rawUser ? (JSON.parse(rawUser) as UserView) : null };
  } catch {
    return { token: null, user: null };
  }
}

function readInitialTheme(): 'dark' | 'light' {
  try {
    const saved = localStorage.getItem('kb_theme');
    return saved === 'light' ? 'light' : 'dark';
  } catch {
    return 'dark';
  }
}

function buildAnnouncement(ball: BallMessage): string | null {
  if (ball.wicketType) {
    return `Wicket! ${ball.playerOut ?? ball.striker} is out. Score ${ball.score.runs} for ${ball.score.wickets}.`;
  }
  if (ball.runsBat === 6) {
    return `Six! ${ball.striker} clears the rope. Score ${ball.score.runs} for ${ball.score.wickets}.`;
  }
  if (ball.runsBat === 4) {
    return `Four! Boundary by ${ball.striker}. Score ${ball.score.runs} for ${ball.score.wickets}.`;
  }
  if (ball.isLegal && ball.score.overs.endsWith('.0') && ball.score.overs !== '0.0') {
    return `End of over ${ball.overNo}. Score ${ball.score.runs} for ${ball.score.wickets}.`;
  }
  return null;
}

const initialAuth = readInitialAuth();

export const useMatchStore = create<MatchState>((set, get) => ({
  token: initialAuth.token,
  user: initialAuth.user,
  authModalOpen: false,
  authModalReason: null,

  theme: readInitialTheme(),
  lang: 'en',

  connectionState: 'reconnecting',
  latencyMs: null,
  presenceCount: 1,
  lastSeq: 0,
  balls: [],
  commentaryBySeq: {},
  chatMessages: [],
  leaderboard: null,
  predictionWindow: null,
  realMatches: null,
  realScoreUpdates: [],
  summaries: [],
  announcement: '',
  flashEvent: null,
  reactions: [],

  setAuth: (token, user) => {
    try {
      localStorage.setItem('kb_token', token);
      localStorage.setItem('kb_user', JSON.stringify(user));
    } catch {
      // ignore storage errors
    }
    set({ token, user, authModalOpen: false, authModalReason: null });
  },

  updateUserName: (name) => {
    const current = get().user;
    if (!current) return;
    const updated = { ...current, name };
    try {
      localStorage.setItem('kb_user', JSON.stringify(updated));
    } catch {
      // ignore storage errors
    }
    set({ user: updated });
  },

  logout: () => {
    try {
      localStorage.removeItem('kb_token');
      localStorage.removeItem('kb_user');
    } catch {
      // ignore
    }
    set({ token: null, user: null });
  },

  openAuthModal: (reason) => set({ authModalOpen: true, authModalReason: reason ?? null }),
  closeAuthModal: () => set({ authModalOpen: false, authModalReason: null }),

  toggleTheme: () => {
    const next = get().theme === 'dark' ? 'light' : 'dark';
    try {
      localStorage.setItem('kb_theme', next);
    } catch {
      // ignore
    }
    document.documentElement.classList.toggle('dark', next === 'dark');
    set({ theme: next });
  },

  setLang: (lang) => set({ lang }),
  setConnectionState: (connectionState) => set({ connectionState }),
  setLatencyMs: (latencyMs) => set({ latencyMs }),
  setPresenceCount: (presenceCount) => set({ presenceCount }),

  resetMatchData: () =>
    set({
      lastSeq: 0,
      latencyMs: null,
      balls: [],
      commentaryBySeq: {},
      chatMessages: [],
      leaderboard: null,
      predictionWindow: null,
      realScoreUpdates: [],
      summaries: [],
      announcement: '',
      flashEvent: null,
    }),

  ingestBall: (ball) => {
    const state = get();
    if (ball.seq <= state.lastSeq && state.balls.some((b) => b.seq === ball.seq)) {
      return; // duplicate
    }
    const now = Date.now();
    const ballTs = Date.parse(ball.createdAt);
    const rawDiff = Number.isFinite(ballTs) ? now - ballTs : null;
    // Only record network delivery latency for fresh live balls (ignore historical replay age)
    const measured = rawDiff !== null && rawDiff >= 0 && rawDiff < 5000 ? Math.max(1, rawDiff) : null;

    const merged = [...state.balls.filter((b) => b.seq !== ball.seq), ball]
      .sort((a, b) => a.seq - b.seq);
    const trimmed = merged.length > MAX_CLIENT_BALLS ? merged.slice(merged.length - MAX_CLIENT_BALLS) : merged;

    const commentaryBySeq = ball.commentary
      ? { ...state.commentaryBySeq, [`${ball.seq}:en`]: ball.commentary }
      : state.commentaryBySeq;

    const announcement = buildAnnouncement(ball);
    let flashEvent = state.flashEvent;
    if (ball.seq > state.lastSeq && state.lastSeq > 0) {
      if (ball.wicketType) {
        flashEvent = { id: ball.seq, label: 'WICKET!', kind: 'wicket' };
      } else if (ball.runsBat === 6) {
        flashEvent = { id: ball.seq, label: 'MAXIMUM! 6', kind: 'six' };
      } else if (ball.runsBat === 4) {
        flashEvent = { id: ball.seq, label: 'FOUR! 4', kind: 'four' };
      }
    }

    set({
      balls: trimmed,
      lastSeq: Math.max(state.lastSeq, ball.seq),
      latencyMs: measured ?? state.latencyMs,
      commentaryBySeq,
      announcement: announcement ?? state.announcement,
      flashEvent,
    });
  },

  ingestBalls: (incoming) => {
    if (incoming.length === 0) return;
    const state = get();
    const map = new Map<number, BallMessage>();
    for (const b of state.balls) map.set(b.seq, b);
    const commUpdates: Record<string, string> = { ...state.commentaryBySeq };
    let maxSeq = state.lastSeq;
    for (const b of incoming) {
      map.set(b.seq, b);
      if (b.seq > maxSeq) maxSeq = b.seq;
      if (b.commentary) commUpdates[`${b.seq}:en`] = b.commentary;
    }
    const sorted = Array.from(map.values()).sort((a, b) => a.seq - b.seq);
    const trimmed = sorted.length > MAX_CLIENT_BALLS ? sorted.slice(sorted.length - MAX_CLIENT_BALLS) : sorted;
    set({ balls: trimmed, lastSeq: maxSeq, commentaryBySeq: commUpdates });
  },

  setCommentary: (seq, lang, line) =>
    set((state) => ({
      commentaryBySeq: { ...state.commentaryBySeq, [`${seq}:${lang}`]: line },
    })),

  setChatMessages: (msgs) => set({ chatMessages: msgs.slice(-MAX_CHAT_MESSAGES) }),

  appendChat: (msg) =>
    set((state) => {
      if (state.chatMessages.some((m) => m.id === msg.id)) return state;
      return { chatMessages: [...state.chatMessages, msg].slice(-MAX_CHAT_MESSAGES) };
    }),

  removeChat: (messageId) =>
    set((state) => ({
      chatMessages: state.chatMessages.filter((m) => m.id !== messageId),
    })),

  setLeaderboard: (leaderboard) => set({ leaderboard }),
  setPredictionWindow: (predictionWindow) => set({ predictionWindow }),
  setRealMatches: (realMatches) => set({ realMatches }),

  ingestRealScoreUpdate: (update) =>
    set((state) => {
      if (state.realScoreUpdates.some((u) => u.matchId === update.matchId && u.seq === update.seq)) {
        return state;
      }
      const merged = [...state.realScoreUpdates, update]
        .sort((a, b) => a.seq - b.seq)
        .slice(-100);
      return {
        realScoreUpdates: merged,
        lastSeq: Math.max(state.lastSeq, update.seq),
      };
    }),

  addSummary: (summary) =>
    set((state) => {
      const filtered = state.summaries.filter(
        (s) => !(s.gameNo === summary.gameNo && s.innings === summary.innings)
      );
      return { summaries: [...filtered, summary].sort((a, b) => a.innings - b.innings) };
    }),

  setSummaries: (summaries) => set({ summaries }),

  addReaction: (emoji) => {
    const id = `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
    set((state) => ({ reactions: [...state.reactions.slice(-14), { id, emoji }] }));
    setTimeout(() => {
      set((state) => ({ reactions: state.reactions.filter((r) => r.id !== id) }));
    }, 2400);
  },
}));
