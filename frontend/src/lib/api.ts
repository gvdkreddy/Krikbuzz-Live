import type {
  AdminProvidersResponse,
  AdminStatus,
  AuthResponse,
  BallMessage,
  ChatMessageView,
  FollowedMatchView,
  InningsSummaryView,
  LeaderboardResponse,
  LiveCricketResponse,
  MatchScorecard,
  MatchSummary,
  PredictionBucket,
  PredictionView,
  PrivateProfileView,
  ProfileStatsView,
  PublicProfileView,
  RealMatchDetail,
  RealSnapshotRow,
  TargetWindow,
  UpdateProfileRequest,
} from '../types/api';

export class ApiClientError extends Error {
  status: number;
  code: string;
  retryAfter?: number;

  constructor(status: number, code: string, message: string, retryAfter?: number) {
    super(message);
    this.status = status;
    this.code = code;
    this.retryAfter = retryAfter;
  }
}

function getToken(): string | null {
  try {
    return localStorage.getItem('kb_token');
  } catch {
    return null;
  }
}

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/+$/, '');

function apiUrl(path: string): string {
  return API_BASE ? `${API_BASE}${path}` : path;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = getToken();
  const headers = new Headers(init.headers);
  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }
  const res = await fetch(apiUrl(path), { ...init, headers });
  if (!res.ok) {
    let code = 'HTTP_' + res.status;
    let message = res.statusText || 'Request failed';
    try {
      const data = await res.json();
      if (data?.error?.code) code = data.error.code;
      if (data?.error?.message) message = data.error.message;
    } catch {
      // ignore non-JSON errors
    }
    const retryHeader = res.headers.get('Retry-After');
    const retryAfter = retryHeader ? parseInt(retryHeader, 10) : undefined;
    throw new ApiClientError(res.status, code, message, Number.isFinite(retryAfter) ? retryAfter : undefined);
  }
  return res.json() as Promise<T>;
}

export const api = {
  signup: (email: string, password: string, name: string) =>
    request<AuthResponse>('/api/auth/signup', {
      method: 'POST',
      body: JSON.stringify({ email, password, name }),
    }),

  login: (email: string, password: string) =>
    request<AuthResponse>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    }),

  listMatches: () => request<{ matches: MatchSummary[] }>('/api/matches'),

  getLiveCricket: (refresh = false) =>
    request<LiveCricketResponse>(`/api/live-cricket${refresh ? '?refresh=true' : ''}`),

  getLiveCricketDetail: (matchId: string) =>
    request<RealMatchDetail>(`/api/live-cricket/${encodeURIComponent(matchId)}`),

  getLiveCricketSnapshots: (matchId: string, since = 0) =>
    request<{ matchId: string; snapshots: RealSnapshotRow[] }>(
      `/api/live-cricket/${encodeURIComponent(matchId)}/snapshots?since=${since}`
    ),

  getBalls: (matchId: string, since = 0) =>
    request<{ balls: BallMessage[] }>(`/api/matches/${encodeURIComponent(matchId)}/balls?since=${since}`),

  getScorecard: (matchId: string) =>
    request<MatchScorecard>(`/api/matches/${encodeURIComponent(matchId)}/scorecard`),

  getWindow: (matchId: string) =>
    request<TargetWindow>(`/api/matches/${encodeURIComponent(matchId)}/prediction-window`),

  placePrediction: (matchId: string, innings: number, over: number, bucket: PredictionBucket) =>
    request<PredictionView>(`/api/matches/${encodeURIComponent(matchId)}/predictions`, {
      method: 'POST',
      body: JSON.stringify({ innings, over, bucket }),
    }),

  myPredictions: (matchId: string) =>
    request<PredictionView[]>(`/api/matches/${encodeURIComponent(matchId)}/predictions/me`),

  getLeaderboard: (matchId: string) =>
    request<LeaderboardResponse>(`/api/matches/${encodeURIComponent(matchId)}/leaderboard`),

  getChat: (matchId: string) =>
    request<{ messages: ChatMessageView[] }>(`/api/matches/${encodeURIComponent(matchId)}/chat`),

  postChat: (matchId: string, text: string) =>
    request<ChatMessageView>(`/api/matches/${encodeURIComponent(matchId)}/chat`, {
      method: 'POST',
      body: JSON.stringify({ text }),
    }),

  deleteChat: (matchId: string, messageId: number) =>
    request<{ deleted: boolean }>(`/api/matches/${encodeURIComponent(matchId)}/chat/${messageId}`, {
      method: 'DELETE',
    }),

  react: (matchId: string, emoji: string) =>
    request<{ ok: boolean }>(`/api/matches/${encodeURIComponent(matchId)}/reactions`, {
      method: 'POST',
      body: JSON.stringify({ emoji }),
    }),

  ask: (matchId: string, question: string) =>
    request<{ answer: string }>(`/api/matches/${encodeURIComponent(matchId)}/ask`, {
      method: 'POST',
      body: JSON.stringify({ question }),
    }),

  getSummaries: (matchId: string) =>
    request<InningsSummaryView[]>(`/api/matches/${encodeURIComponent(matchId)}/summaries`),

  simulate: (matchId: string, count = 1) =>
    request<{ count: number; balls: BallMessage[] }>(`/api/matches/${encodeURIComponent(matchId)}/simulate`, {
      method: 'POST',
      body: JSON.stringify({ count }),
    }),

  adminStatus: () => request<AdminStatus>('/api/admin/status'),
  adminProviders: () => request<AdminProvidersResponse>('/api/admin/providers'),
  adminSyncRealMatches: () => request<{ liveCount: number; todayCount: number }>('/api/admin/real-cricket/sync', { method: 'POST' }),
  adminPause: () => request<{ paused: boolean }>('/api/admin/simulator/pause', { method: 'POST' }),
  adminResume: () => request<{ paused: boolean }>('/api/admin/simulator/resume', { method: 'POST' }),
  adminMuteUser: (userId: number, muted: boolean) =>
    request<{ userId: number; muted: boolean }>(`/api/admin/users/${userId}/mute`, {
      method: 'POST',
      body: JSON.stringify({ muted }),
    }),

  getMyProfile: () => request<PrivateProfileView>('/api/users/me'),
  updateMyProfile: (body: UpdateProfileRequest) =>
    request<PrivateProfileView>('/api/users/me', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  getMyStats: () => request<ProfileStatsView>('/api/users/me/stats'),
  changePassword: (currentPassword: string, newPassword: string) =>
    request<{ ok: boolean }>('/api/users/me/password', {
      method: 'POST',
      body: JSON.stringify({ currentPassword, newPassword }),
    }),
  getPublicProfile: (username: string) =>
    request<PublicProfileView>(`/api/users/${encodeURIComponent(username)}/profile`),
  getMyPredictionHistory: () => request<PredictionView[]>('/api/users/me/predictions'),
  getMyFollows: () => request<FollowedMatchView[]>('/api/users/me/follows'),
  followMatch: (matchId: string) =>
    request<{ matchId: string; following: boolean }>(`/api/matches/${encodeURIComponent(matchId)}/follow`, {
      method: 'POST',
    }),
  unfollowMatch: (matchId: string) =>
    request<{ matchId: string; following: boolean }>(`/api/matches/${encodeURIComponent(matchId)}/follow`, {
      method: 'DELETE',
    }),
};
