export type Role = 'FAN' | 'ADMIN';

export interface UserView {
  id: number;
  email: string;
  name: string;
  role: Role;
}

export interface AuthResponse {
  token: string;
  user: UserView;
}

export interface TeamView {
  id: string;
  name: string;
  shortName: string;
  primaryColor: string;
}

export interface ScoreSnapshot {
  runs: number;
  wickets: number;
  overs: string;
  runRate: number;
  target: number | null;
  requiredRunRate: number | null;
}

export interface MatchSummary {
  id: string;
  title: string;
  venue: string;
  oversLimit: number;
  status: string;
  currentGameNo: number;
  lastSeq: number;
  currentInnings: number;
  teamHome: TeamView;
  teamAway: TeamView;
  score: ScoreSnapshot;
}

export interface BallMessage {
  type: 'ball';
  matchId: string;
  gameNo: number;
  seq: number;
  innings: number;
  overNo: number;
  ballInOver: number;
  striker: string;
  nonStriker: string;
  bowler: string;
  runsBat: number;
  extras: number;
  extraType: 'wide' | 'no_ball' | 'bye' | 'leg_bye' | 'none';
  isLegal: boolean;
  wicketType: string | null;
  playerOut: string | null;
  fielder: string | null;
  shotZone: string | null;
  isFreeHit: boolean;
  commentary: string | null;
  createdAt: string;
  score: ScoreSnapshot;
}

export interface BattingLine {
  player: string;
  runs: number;
  balls: number;
  fours: number;
  sixes: number;
  strikeRate: number;
  dismissal: string;
  notOut: boolean;
  order: number;
}

export interface BowlingLine {
  bowler: string;
  overs: string;
  legalBalls: number;
  maidens: number;
  runs: number;
  wickets: number;
  wides: number;
  noBalls: number;
  economy: number;
}

export interface ExtrasBreakdown {
  total: number;
  wides: number;
  noBalls: number;
  byes: number;
  legByes: number;
}

export interface FallOfWicket {
  wicketNo: number;
  runs: number;
  overs: string;
  playerOut: string;
  bowler: string;
  dismissal: string;
}

export interface Partnership {
  wicketNo: number;
  batter1: string;
  batter2: string;
  runs: number;
  balls: number;
  active: boolean;
}

export interface OverSummary {
  overNo: number;
  bowler: string;
  runs: number;
  wickets: number;
  cumulativeRuns: number;
  cumulativeWickets: number;
  badges: string[];
}

export interface ReconciliationResult {
  balanced: boolean;
  totalRuns: number;
  battingPlusExtras: number;
  bowlerPlusByesAndLegByes: number;
  totalLegalBalls: number;
  battingBallsFaced: number;
}

export interface InningsCard {
  innings: number;
  battingTeamId: string;
  battingTeamName: string;
  bowlingTeamId: string;
  bowlingTeamName: string;
  runs: number;
  wickets: number;
  overs: string;
  legalBalls: number;
  runRate: number;
  target: number | null;
  requiredRunRate: number | null;
  completed: boolean;
  endReason: string | null;
  batting: BattingLine[];
  bowling: BowlingLine[];
  extras: ExtrasBreakdown;
  fallOfWickets: FallOfWicket[];
  partnerships: Partnership[];
  overSummaries: OverSummary[];
  reconciliation: ReconciliationResult;
}

export interface MatchScorecard {
  matchId: string;
  gameNo: number;
  status: string;
  resultText: string | null;
  currentInnings: number;
  currentStriker: string | null;
  currentNonStriker: string | null;
  currentBowler: string | null;
  nextBallFreeHit: boolean;
  lastSixBadges: string[];
  innings: InningsCard[];
}

export interface TargetWindow {
  gameNo: number;
  innings: number;
  over: number;
  status: string;
  currentInnings: number | null;
  currentOver: number | null;
  currentOverLegalBalls: number;
}

export type PredictionBucket = '0-5' | '6-10' | '11+';

export interface PredictionView {
  id: number;
  matchId: string;
  gameNo: number;
  innings: number;
  over: number;
  bucket: PredictionBucket;
  actualRuns: number | null;
  actualBucket: string | null;
  points: number | null;
  status: 'PENDING' | 'SCORED' | 'VOID';
  createdAt: string;
  scoredAt: string | null;
}

export interface LeaderboardEntry {
  rank: number;
  userId: number;
  name: string;
  points: number;
  exactHits: number;
  totalPredictions: number;
}

export interface LeaderboardResponse {
  matchId: string;
  leaderboard: LeaderboardEntry[];
  currentUser: LeaderboardEntry | null;
}

export interface ChatMessageView {
  id: number;
  matchId: string;
  userId: number;
  userName: string;
  text: string;
  createdAt: string;
}

export interface InningsSummaryView {
  gameNo: number;
  innings: number;
  summary: string;
  highlights: string[];
  source: string;
  createdAt?: string;
}

export interface AdminStatus {
  simulatorPaused: boolean;
  simulatorLeader: boolean;
  fencingToken: number;
  wsConnections: number;
  wsRooms: Record<string, number>;
  ai: {
    enabled: boolean;
    configured: boolean;
    fastModel: string;
    smartModel: string;
    requestsLastMinute: number;
    requestsPerMinuteLimit: number;
    requestsToday: number;
    requestsPerDayLimit: number;
    circuitOpen: boolean;
    totalFailures: number;
    totalCalls: number;
  };
}

export interface RealTeamInfo {
  name: string;
  shortName: string;
  img: string | null;
}

export interface RealScore {
  runs: number;
  wickets: number;
  overs: number;
  inning: string;
  runRate: number | null;
}

export interface RealMatch {
  id: string;
  name: string;
  tournament: string;
  matchType: string;
  state: 'LIVE' | 'UPCOMING' | 'RESULT' | 'ABANDONED';
  status: string;
  venue: string;
  date: string | null;
  dateTimeGMT: string | null;
  dateIst: string | null;
  startTimeIst: string | null;
  isTodayIst: boolean;
  matchStarted: boolean;
  matchEnded: boolean;
  bbbEnabled: boolean;
  teams: RealTeamInfo[];
  scores: RealScore[];
  currentRunRate: number | null;
  target: number | null;
  requiredRunRate: number | null;
}

export interface LiveCricketResponse {
  configured: boolean;
  provider: string;
  currentDateIst: string;
  fetchedAt: string | null;
  fromCache: boolean;
  stale: boolean;
  hitsUsedToday: number;
  hitsLimit: number;
  totalAvailable: number;
  liveCount: number;
  todayCount: number;
  bbbSupportedOnTier: boolean;
  error: string | null;
  matches: RealMatch[];
}

export interface RealBattingRow {
  batsman: string;
  dismissal: string;
  runs: number;
  balls: number;
  fours: number;
  sixes: number;
  strikeRate: number;
}

export interface RealBowlingRow {
  bowler: string;
  overs: number;
  maidens: number;
  runs: number;
  wickets: number;
  wides: number;
  noBalls: number;
  economy: number;
}

export interface RealInningsDetail {
  inning: string;
  totalRuns: number | null;
  totalWickets: number | null;
  totalOvers: number | null;
  derivedExtras: number | null;
  wides: number;
  noBalls: number;
  batting: RealBattingRow[];
  bowling: RealBowlingRow[];
}

export interface RealMatchDetail {
  id: string;
  internalMatchId: string;
  name: string;
  tournament: string;
  matchType: string;
  state: 'LIVE' | 'UPCOMING' | 'RESULT' | 'ABANDONED';
  freshness: 'LIVE' | 'DELAYED' | 'STALE' | 'COMPLETED' | 'UPCOMING' | 'UNAVAILABLE';
  status: string;
  matchWinner: string | null;
  venue: string;
  date: string | null;
  dateTimeGMT: string | null;
  startTimeIst: string | null;
  tossWinner: string | null;
  tossChoice: string | null;
  matchStarted: boolean;
  matchEnded: boolean;
  bbbEnabled: boolean;
  teams: RealTeamInfo[];
  scores: RealScore[];
  currentRunRate: number | null;
  target: number | null;
  requiredRunRate: number | null;
  scorecard: RealInningsDetail[];
  note: string | null;
  fetchedAt: string | null;
  fromCache: boolean;
  hitsUsedToday: number;
  hitsLimit: number;
}

export interface RealSnapshotRow {
  match_id: string;
  seq: number;
  state: string;
  status_text: string | null;
  scores_json: string;
  current_rr: number | null;
  target: number | null;
  required_rr: number | null;
  fetched_at: string;
}

export interface RealScoreUpdateFrame {
  type: 'score_update';
  source: 'REAL';
  matchId: string;
  seq: number;
  state: string;
  status: string;
  scores: RealScore[];
  currentRunRate: number | null;
  target: number | null;
  requiredRunRate: number | null;
  fetchedAt: string;
}

export interface ProviderHealthSnapshot {
  name: string;
  configured: boolean;
  status: 'HEALTHY' | 'DEGRADED' | 'COOLDOWN' | 'QUOTA_EXHAUSTED' | 'UNCONFIGURED' | 'ARCHIVE_ONLY';
  freeTierOnly: boolean;
  dailyLimit: number;
  dailyUsed: number;
  dailyRemaining: number;
  minuteLimit: number;
  minuteUsed: number;
  capabilities: string[];
  paidOnlyExcluded: string[];
  resetPolicy: string;
  lastSuccessAt: string | null;
  lastErrorAt: string | null;
  lastError: string | null;
  avgLatencyMs: number;
  errorCount: number;
  rateLimit429Count: number;
  docsUrl: string;
  limitations: string;
}

export interface AdminProvidersResponse {
  pollIntervalSeconds: number;
  wsConnections: number;
  wsRooms: Record<string, number>;
  ai: AdminStatus['ai'];
  providers: ProviderHealthSnapshot[];
}

export type AvatarPreset = 'initials' | 'pitch' | 'floodlight' | 'blaze' | 'royal' | 'ember' | 'midnight';

export interface AchievementView {
  id: string;
  title: string;
  description: string;
  unlocked: boolean;
}

export interface FollowedMatchView {
  matchId: string;
  title: string;
  source: string;
  status: string;
  followedAt: string;
}

export interface ProfileStatsView {
  totalPredictions: number;
  scoredPredictions: number;
  exactHits: number;
  adjacentHits: number;
  totalPoints: number;
  accuracyPercent: number | null;
  chatMessagesSent: number;
  matchesFollowed: number;
  currentStreak: number;
  bestStreak: number;
  leaderboardRank: number | null;
  achievements: AchievementView[];
}

export interface PrivateProfileView {
  id: number;
  email: string;
  name: string;
  role: Role;
  username: string | null;
  bio: string | null;
  avatarPreset: AvatarPreset;
  favouriteTeam: string | null;
  country: string | null;
  favouriteFormat: 'TEST' | 'ODI' | 'T20' | null;
  notificationsEnabled: boolean;
  muted: boolean;
  createdAt: string;
  stats: ProfileStatsView;
}

export interface PublicProfileView {
  name: string;
  username: string;
  bio: string | null;
  avatarPreset: AvatarPreset;
  favouriteTeam: string | null;
  country: string | null;
  favouriteFormat: 'TEST' | 'ODI' | 'T20' | null;
  createdAt: string;
  stats: ProfileStatsView;
}

export interface UpdateProfileRequest {
  name: string;
  username?: string;
  bio?: string;
  avatarPreset: AvatarPreset;
  favouriteTeam?: string;
  country?: string;
  favouriteFormat?: string;
  notificationsEnabled: boolean;
}
