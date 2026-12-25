import { useEffect, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  ArrowLeft,
  Pencil,
  Settings,
  User,
  Trophy,
  Target,
  MessageSquare,
  Award,
  Check,
  Copy,
  ShieldCheck,
  LogOut,
  AlertTriangle,
  Globe,
  Calendar,
  Flame,
  Star,
} from 'lucide-react';
import { api, ApiClientError } from '../lib/api';
import { useMatchStore } from '../store/matchStore';
import { AVATAR_PRESETS, ProfileAvatar } from '../components/ProfileAvatar';
import type { AvatarPreset, FollowedMatchView, PredictionView, PrivateProfileView, ProfileStatsView, PublicProfileView } from '../types/api';

const TEAM_OPTIONS = [
  'India',
  'India Women',
  'Australia',
  'England',
  'South Africa',
  'New Zealand',
  'Pakistan',
  'Sri Lanka',
  'West Indies',
  'Bangladesh',
  'Afghanistan',
  'Mumbai Indians',
  'Chennai Super Kings',
  'Royal Challengers Bengaluru',
  'Kolkata Knight Riders',
  'Sunrisers Hyderabad',
  'Adelaide Strikers',
  'Sydney Thunder',
  'Deccan Chargers XI (DEMO)',
  'Coastal Hurricanes (DEMO)',
];

function StatsGrid({ stats }: { stats: ProfileStatsView }) {
  const accuracyDisplay = stats.accuracyPercent !== null ? `${stats.accuracyPercent.toFixed(1)}%` : '—';
  const rankDisplay = stats.leaderboardRank !== null ? `#${stats.leaderboardRank}` : 'Unranked';

  return (
    <section className="grid grid-cols-2 sm:grid-cols-4 gap-3" aria-label="Cricket activity statistics">
      <div className="surface-card rounded-2xl p-4 space-y-1">
        <div className="text-[11px] font-semibold text-[var(--text-secondary)] flex items-center gap-1.5">
          <Target className="h-3.5 w-3.5 text-emerald-400" /> Predictions
        </div>
        <div className="text-2xl font-black font-[var(--font-display)] tabular-nums">{stats.totalPredictions}</div>
        <div className="text-[10px] text-[var(--text-secondary)]">{stats.scoredPredictions} scored</div>
      </div>

      <div className="surface-card rounded-2xl p-4 space-y-1">
        <div className="text-[11px] font-semibold text-[var(--text-secondary)] flex items-center gap-1.5">
          <Trophy className="h-3.5 w-3.5 text-amber-400" /> Accuracy
        </div>
        <div className="text-2xl font-black font-[var(--font-display)] tabular-nums">{accuracyDisplay}</div>
        <div className="text-[10px] text-[var(--text-secondary)]">
          {stats.exactHits} exact · {stats.adjacentHits} close
        </div>
      </div>

      <div className="surface-card rounded-2xl p-4 space-y-1">
        <div className="text-[11px] font-semibold text-[var(--text-secondary)] flex items-center gap-1.5">
          <Award className="h-3.5 w-3.5 text-sky-400" /> Points &amp; Rank
        </div>
        <div className="text-2xl font-black font-[var(--font-display)] tabular-nums">{stats.totalPoints}</div>
        <div className="text-[10px] text-[var(--text-secondary)]">Demo board: {rankDisplay}</div>
      </div>

      <div className="surface-card rounded-2xl p-4 space-y-1">
        <div className="text-[11px] font-semibold text-[var(--text-secondary)] flex items-center gap-1.5">
          <MessageSquare className="h-3.5 w-3.5 text-emerald-400" /> Fan Chat
        </div>
        <div className="text-2xl font-black font-[var(--font-display)] tabular-nums">{stats.chatMessagesSent}</div>
        <div className="text-[10px] text-[var(--text-secondary)]">{stats.matchesFollowed} followed matches</div>
      </div>

      <div className="col-span-2 sm:col-span-4 surface-card rounded-2xl px-4 py-3 flex flex-wrap items-center justify-between gap-2 text-xs">
        <span className="inline-flex items-center gap-1.5 font-semibold">
          <Flame className="h-4 w-4 text-amber-400" />
          Exact-Hit Streak: <strong className="text-amber-300 tabular-nums">{stats.currentStreak}</strong>
          <span className="text-[var(--text-secondary)] font-normal">(Best: {stats.bestStreak})</span>
        </span>
        <span className="text-[11px] text-[var(--text-secondary)]">
          {stats.achievements.filter((a) => a.unlocked).length}/{stats.achievements.length} badges unlocked
        </span>
      </div>
    </section>
  );
}

function AchievementsSection({ stats }: { stats: ProfileStatsView }) {
  if (!stats.achievements || stats.achievements.length === 0) return null;
  return (
    <section className="surface-card rounded-2xl p-5 space-y-3">
      <h3 className="text-sm font-bold flex items-center gap-2">
        <Award className="h-4 w-4 text-amber-400" />
        Achievements (Server-Verified)
      </h3>
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
        {stats.achievements.map((a) => (
          <div
            key={a.id}
            className={`rounded-xl border p-3 text-xs space-y-0.5 ${
              a.unlocked
                ? 'border-emerald-500/40 bg-emerald-500/10'
                : 'border-[var(--border-subtle)] bg-[var(--bg-elevated)]/30 opacity-60'
            }`}
          >
            <div className="font-bold flex items-center justify-between gap-1">
              <span>{a.title}</span>
              {a.unlocked && <Check className="h-3.5 w-3.5 text-emerald-400 shrink-0" />}
            </div>
            <div className="text-[10px] text-[var(--text-secondary)] leading-snug">{a.description}</div>
          </div>
        ))}
      </div>
    </section>
  );
}

export function ProfilePage() {
  const { username: routeUsername } = useParams<{ username?: string }>();
  const location = useLocation();
  const isPublicMode = Boolean(routeUsername);

  if (isPublicMode && routeUsername) {
    return <PublicProfileViewPage username={routeUsername} />;
  }

  const mode: 'overview' | 'edit' | 'settings' = location.pathname.endsWith('/edit')
    ? 'edit'
    : location.pathname.endsWith('/settings')
      ? 'settings'
      : 'overview';

  return <PrivateProfileShell mode={mode} />;
}

function PublicProfileViewPage({ username }: { username: string }) {
  const query = useQuery<PublicProfileView, ApiClientError>({
    queryKey: ['public-profile', username],
    queryFn: () => api.getPublicProfile(username),
    retry: false,
  });

  const p = query.data;

  return (
    <div className="max-w-3xl mx-auto p-4 sm:p-6 space-y-5">
      <div className="flex items-center gap-3">
        <Link to="/" aria-label="Back to matches" className="min-h-[40px] min-w-[40px] rounded-xl surface-card inline-flex items-center justify-center hover:bg-white/5">
          <ArrowLeft className="h-4 w-4" />
        </Link>
        <div>
          <h1 className="text-lg font-bold font-[var(--font-display)]">Fan Profile</h1>
          <p className="text-[11px] text-[var(--text-secondary)]">Public view · private account details hidden</p>
        </div>
      </div>

      {query.isLoading ? (
        <div className="surface-card rounded-2xl h-44 animate-pulse" />
      ) : query.isError || !p ? (
        <div className="surface-card rounded-2xl p-8 text-center space-y-3">
          <AlertTriangle className="h-8 w-8 text-amber-400 mx-auto" />
          <p className="text-sm font-semibold">Profile Not Found</p>
          <p className="text-xs text-[var(--text-secondary)]">No public Krikbuzz Live fan profile exists for @{username}.</p>
        </div>
      ) : (
        <>
          <section className="surface-card rounded-2xl p-5 flex flex-col sm:flex-row sm:items-center gap-4">
            <ProfileAvatar name={p.name} preset={p.avatarPreset} size="xl" />
            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="text-xl font-black font-[var(--font-display)]">{p.name}</h2>
                <span className="text-xs font-mono text-emerald-400">@{p.username}</span>
              </div>
              {p.bio && <p className="text-sm text-[var(--text-secondary)]">{p.bio}</p>}
              <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-[var(--text-secondary)] pt-1">
                {p.favouriteTeam && <span>Supports: <strong className="text-[var(--text-primary)]">{p.favouriteTeam}</strong></span>}
                {p.favouriteFormat && <span>Format: <strong className="text-[var(--text-primary)]">{p.favouriteFormat}</strong></span>}
                {p.country && <span className="inline-flex items-center gap-1"><Globe className="h-3 w-3" /> {p.country}</span>}
                <span className="inline-flex items-center gap-1">
                  <Calendar className="h-3 w-3" /> Joined {new Date(p.createdAt).toLocaleDateString()}
                </span>
              </div>
            </div>
          </section>
          <StatsGrid stats={p.stats} />
          <AchievementsSection stats={p.stats} />
        </>
      )}
    </div>
  );
}

function PrivateProfileShell({ mode }: { mode: 'overview' | 'edit' | 'settings' }) {
  const { user, openAuthModal, logout, updateUserName } = useMatchStore();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const profileQuery = useQuery<PrivateProfileView, ApiClientError>({
    queryKey: ['my-profile'],
    queryFn: () => api.getMyProfile(),
    enabled: Boolean(user),
    retry: false,
  });

  if (!user) {
    return (
      <div className="min-h-screen flex items-center justify-center p-4">
        <div className="surface-card rounded-2xl p-6 max-w-md w-full text-center space-y-4">
          <User className="h-10 w-10 text-emerald-400 mx-auto" />
          <h1 className="text-xl font-bold font-[var(--font-display)]">Your Krikbuzz Profile</h1>
          <p className="text-sm text-[var(--text-secondary)]">
            Sign in to view your prediction stats, customize your avatar, and manage account settings.
          </p>
          <div className="flex gap-2 justify-center">
            <Link to="/" className="min-h-[44px] px-4 rounded-xl border border-[var(--border-subtle)] inline-flex items-center text-sm font-semibold">
              Back to Matches
            </Link>
            <button
              type="button"
              onClick={() => openAuthModal('Sign in to access your profile.')}
              className="min-h-[44px] px-4 rounded-xl bg-emerald-500 text-slate-950 text-sm font-bold"
            >
              Sign in
            </button>
          </div>
        </div>
      </div>
    );
  }

  const profile = profileQuery.data;

  const navItems: { id: 'overview' | 'edit' | 'settings'; label: string; to: string; icon: typeof User }[] = [
    { id: 'overview', label: 'Overview', to: '/profile', icon: User },
    { id: 'edit', label: 'Edit Profile', to: '/profile/edit', icon: Pencil },
    { id: 'settings', label: 'Settings', to: '/profile/settings', icon: Settings },
  ];

  return (
    <div className="max-w-4xl mx-auto p-4 sm:p-6 space-y-5 pb-16">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <Link to="/" aria-label="Back to matches" className="min-h-[40px] min-w-[40px] rounded-xl surface-card inline-flex items-center justify-center hover:bg-white/5">
            <ArrowLeft className="h-4 w-4" />
          </Link>
          <div>
            <h1 className="text-xl font-bold font-[var(--font-display)]">My Profile</h1>
            <p className="text-xs text-[var(--text-secondary)]">Personal stats, preferences &amp; account security</p>
          </div>
        </div>

        <nav aria-label="Profile sections" className="flex gap-1 p-1 rounded-xl surface-card">
          {navItems.map((n) => {
            const Icon = n.icon;
            const active = mode === n.id;
            return (
              <Link
                key={n.id}
                to={n.to}
                className={`min-h-[36px] px-3 rounded-lg inline-flex items-center gap-1.5 text-xs font-semibold transition ${
                  active ? 'bg-emerald-500 text-slate-950' : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                <span>{n.label}</span>
              </Link>
            );
          })}
        </nav>
      </div>

      {profileQuery.isLoading ? (
        <div className="space-y-3">
          <div className="surface-card rounded-2xl h-32 animate-pulse" />
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            {[1, 2, 3, 4].map((i) => <div key={i} className="surface-card rounded-2xl h-24 animate-pulse" />)}
          </div>
        </div>
      ) : profileQuery.isError || !profile ? (
        <div className="surface-card rounded-2xl p-6 text-center space-y-3">
          <AlertTriangle className="h-7 w-7 text-amber-400 mx-auto" />
          <p className="text-sm font-semibold">
            {profileQuery.error?.status === 401
              ? 'Your session has expired. Please sign in again.'
              : 'Could not load your profile right now.'}
          </p>
          <button
            type="button"
            onClick={() => (profileQuery.error?.status === 401 ? (logout(), openAuthModal('Please sign in again.')) : void profileQuery.refetch())}
            className="min-h-[40px] px-4 rounded-xl bg-emerald-500 text-slate-950 text-xs font-bold"
          >
            {profileQuery.error?.status === 401 ? 'Sign in' : 'Retry'}
          </button>
        </div>
      ) : mode === 'overview' ? (
        <OverviewSection profile={profile} />
      ) : mode === 'edit' ? (
        <EditProfileSection
          profile={profile}
          onSaved={(updated) => {
            queryClient.setQueryData(['my-profile'], updated);
            updateUserName(updated.name);
          }}
        />
      ) : (
        <AccountSettingsSection
          profile={profile}
          onToggleNotifications={async (enabled) => {
            const updated = await api.updateMyProfile({
              name: profile.name,
              username: profile.username ?? undefined,
              bio: profile.bio ?? undefined,
              avatarPreset: profile.avatarPreset,
              favouriteTeam: profile.favouriteTeam ?? undefined,
              country: profile.country ?? undefined,
              favouriteFormat: profile.favouriteFormat ?? undefined,
              notificationsEnabled: enabled,
            });
            queryClient.setQueryData(['my-profile'], updated);
          }}
          onSignOut={() => {
            logout();
            navigate('/');
          }}
        />
      )}
    </div>
  );
}

function OverviewSection({ profile }: { profile: PrivateProfileView }) {
  const [copied, setCopied] = useState(false);

  const followsQuery = useQuery<FollowedMatchView[]>({
    queryKey: ['my-follows'],
    queryFn: () => api.getMyFollows(),
  });

  const historyQuery = useQuery<PredictionView[]>({
    queryKey: ['my-prediction-history'],
    queryFn: () => api.getMyPredictionHistory(),
  });

  const copyLink = async () => {
    if (!profile.username) return;
    const url = `${window.location.origin}/u/${profile.username}`;
    try {
      await navigator.clipboard.writeText(url);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // ignore clipboard errors
    }
  };

  return (
    <div className="space-y-4">
      <section className="surface-card rounded-2xl p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex flex-col sm:flex-row sm:items-center gap-4 min-w-0">
          <ProfileAvatar name={profile.name} preset={profile.avatarPreset} size="xl" />
          <div className="min-w-0 space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-xl font-black font-[var(--font-display)] truncate">{profile.name}</h2>
              {profile.username && (
                <span className="text-xs font-mono text-emerald-400">@{profile.username}</span>
              )}
              <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold border ${
                profile.role === 'ADMIN'
                  ? 'bg-amber-400/15 text-amber-300 border-amber-400/30'
                  : 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30'
              }`}>
                {profile.role}
              </span>
            </div>
            <p className="text-xs text-[var(--text-secondary)]">
              {profile.bio || 'No bio added yet — personalize your fan profile in Edit Profile.'}
            </p>
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-[var(--text-secondary)] pt-1">
              <span>Joined {new Date(profile.createdAt).toLocaleDateString()}</span>
              {profile.muted && (
                <span className="text-red-400 font-semibold">Chat muted by admin</span>
              )}
            </div>
          </div>
        </div>

        <div className="flex flex-wrap gap-2 shrink-0">
          {profile.username && (
            <button
              type="button"
              onClick={() => void copyLink()}
              className="min-h-[40px] px-3.5 rounded-xl border border-[var(--border-subtle)] hover:bg-white/5 text-xs font-semibold inline-flex items-center gap-1.5"
            >
              {copied ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
              {copied ? 'Copied!' : 'Share link'}
            </button>
          )}
          <Link
            to="/profile/edit"
            className="min-h-[40px] px-4 rounded-xl bg-emerald-500 hover:bg-emerald-400 text-slate-950 text-xs font-bold inline-flex items-center gap-1.5"
          >
            <Pencil className="h-3.5 w-3.5" />
            Edit Profile
          </Link>
        </div>
      </section>

      <StatsGrid stats={profile.stats} />

      <AchievementsSection stats={profile.stats} />

      <div className="grid sm:grid-cols-2 gap-4">
        <section className="surface-card rounded-2xl p-5 space-y-2.5">
          <h3 className="text-sm font-bold flex items-center gap-2">
            <Star className="h-4 w-4 text-amber-400" />
            Followed Matches ({followsQuery.data?.length ?? 0})
          </h3>
          {followsQuery.isLoading ? (
            <div className="h-14 rounded-xl bg-[var(--bg-elevated)] animate-pulse" />
          ) : !followsQuery.data || followsQuery.data.length === 0 ? (
            <p className="text-xs text-[var(--text-secondary)]">
              Tap the star icon on any match to follow it here.
            </p>
          ) : (
            <ul className="space-y-1.5 text-xs">
              {followsQuery.data.slice(0, 6).map((f) => (
                <li key={f.matchId} className="flex items-center justify-between gap-2 py-1 border-b border-[var(--border-subtle)] last:border-0">
                  <Link
                    to={f.source === 'REAL' ? `/match/${f.matchId}` : `/match/${f.matchId}/live`}
                    className="font-semibold hover:text-emerald-400 truncate"
                  >
                    {f.title}
                  </Link>
                  <span className="text-[10px] font-mono text-[var(--text-secondary)] shrink-0">{f.source}</span>
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="surface-card rounded-2xl p-5 space-y-2.5">
          <h3 className="text-sm font-bold flex items-center gap-2">
            <Trophy className="h-4 w-4 text-emerald-400" />
            Recent Prediction History
          </h3>
          {historyQuery.isLoading ? (
            <div className="h-14 rounded-xl bg-[var(--bg-elevated)] animate-pulse" />
          ) : !historyQuery.data || historyQuery.data.length === 0 ? (
            <p className="text-xs text-[var(--text-secondary)]">
              No predictions submitted yet. Visit the DEMO arena to predict overs.
            </p>
          ) : (
            <ul className="space-y-1.5 text-xs">
              {historyQuery.data.slice(0, 6).map((p) => (
                <li key={p.id} className="flex items-center justify-between gap-2 py-1 border-b border-[var(--border-subtle)] last:border-0">
                  <span className="tabular-nums truncate">
                    {p.matchId} · I{p.innings} O{p.over} · <strong>{p.bucket}</strong>
                  </span>
                  <span className={`font-bold shrink-0 tabular-nums ${
                    p.status === 'SCORED'
                      ? (p.points === 10 ? 'text-emerald-400' : p.points === 3 ? 'text-amber-400' : 'text-[var(--text-secondary)]')
                      : 'text-sky-400'
                  }`}>
                    {p.status === 'SCORED' ? `+${p.points} (${p.actualRuns})` : p.status}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>

      <section className="surface-card rounded-2xl p-5 space-y-3">
        <h3 className="text-sm font-bold">Cricket Preferences</h3>
        <div className="grid sm:grid-cols-3 gap-3 text-sm">
          <div>
            <div className="text-[11px] text-[var(--text-secondary)]">Favourite Team</div>
            <div className="font-semibold mt-0.5">{profile.favouriteTeam || 'Not selected'}</div>
          </div>
          <div>
            <div className="text-[11px] text-[var(--text-secondary)]">Favourite Format</div>
            <div className="font-semibold mt-0.5">{profile.favouriteFormat || 'Not selected'}</div>
          </div>
          <div>
            <div className="text-[11px] text-[var(--text-secondary)]">Country</div>
            <div className="font-semibold mt-0.5">{profile.country || 'Not set'}</div>
          </div>
        </div>
        <div className="pt-2 border-t border-[var(--border-subtle)] flex items-center justify-between text-xs text-[var(--text-secondary)]">
          <span>
            Match alerts preference:{' '}
            <strong className={profile.notificationsEnabled ? 'text-emerald-400' : 'text-[var(--text-primary)]'}>
              {profile.notificationsEnabled ? 'Enabled' : 'Paused'}
            </strong>
          </span>
          {!profile.username && (
            <Link to="/profile/edit" className="text-emerald-400 font-semibold hover:underline">
              Set a username to enable public sharing →
            </Link>
          )}
        </div>
      </section>
    </div>
  );
}

function EditProfileSection({
  profile,
  onSaved,
}: {
  profile: PrivateProfileView;
  onSaved: (p: PrivateProfileView) => void;
}) {
  const [name, setName] = useState(profile.name);
  const [username, setUsername] = useState(profile.username ?? '');
  const [bio, setBio] = useState(profile.bio ?? '');
  const [avatarPreset, setAvatarPreset] = useState<AvatarPreset>(profile.avatarPreset);
  const [favouriteTeam, setFavouriteTeam] = useState(profile.favouriteTeam ?? '');
  const [country, setCountry] = useState(profile.country ?? '');
  const [favouriteFormat, setFavouriteFormat] = useState(profile.favouriteFormat ?? '');
  const [notificationsEnabled, setNotificationsEnabled] = useState(profile.notificationsEnabled);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedMsg, setSavedMsg] = useState<string | null>(null);

  useEffect(() => {
    setName(profile.name);
    setUsername(profile.username ?? '');
    setBio(profile.bio ?? '');
    setAvatarPreset(profile.avatarPreset);
    setFavouriteTeam(profile.favouriteTeam ?? '');
    setCountry(profile.country ?? '');
    setFavouriteFormat(profile.favouriteFormat ?? '');
    setNotificationsEnabled(profile.notificationsEnabled);
  }, [profile]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    setSavedMsg(null);
    try {
      const updated = await api.updateMyProfile({
        name: name.trim(),
        username: username.trim() || undefined,
        bio: bio.trim() || undefined,
        avatarPreset,
        favouriteTeam: favouriteTeam || undefined,
        country: country.trim() || undefined,
        favouriteFormat: favouriteFormat || undefined,
        notificationsEnabled,
      });
      onSaved(updated);
      setSavedMsg('Profile saved successfully.');
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Failed to update profile.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="surface-card rounded-2xl p-5 space-y-5">
      <div className="flex items-center gap-4">
        <ProfileAvatar name={name || profile.name} preset={avatarPreset} size="xl" />
        <div className="space-y-2 flex-1 min-w-0">
          <div className="text-xs font-bold">Choose Avatar Style</div>
          <div className="flex flex-wrap gap-2">
            {AVATAR_PRESETS.map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => setAvatarPreset(p.id)}
                className={`px-2.5 py-1.5 rounded-full text-[11px] font-semibold border transition inline-flex items-center gap-1.5 ${
                  avatarPreset === p.id
                    ? 'border-emerald-400 bg-emerald-500/15 text-emerald-300'
                    : 'border-[var(--border-subtle)] hover:bg-white/5 text-[var(--text-secondary)]'
                }`}
              >
                <span className={`h-3 w-3 rounded-full bg-gradient-to-br ${p.gradient}`} />
                {p.label}
              </button>
            ))}
          </div>
          <p className="text-[10px] text-[var(--text-secondary)]">
            Safe gradient initials presets (no external image storage required).
          </p>
        </div>
      </div>

      <div className="grid sm:grid-cols-2 gap-4">
        <div>
          <label htmlFor="prof-name" className="block text-xs font-semibold mb-1">Display Name *</label>
          <input
            id="prof-name"
            type="text"
            required
            maxLength={120}
            value={name}
            onChange={(e) => setName(e.target.value)}
            className="w-full min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          />
        </div>
        <div>
          <label htmlFor="prof-username" className="block text-xs font-semibold mb-1">Username (public URL handle)</label>
          <input
            id="prof-username"
            type="text"
            maxLength={32}
            pattern="^$|^[a-zA-Z0-9_]{3,32}$"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            placeholder="e.g. rohan_cricket"
            className="w-full min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm font-mono"
          />
        </div>
      </div>

      <div>
        <div className="flex justify-between mb-1">
          <label htmlFor="prof-bio" className="text-xs font-semibold">Short Bio</label>
          <span className="text-[11px] text-[var(--text-secondary)] tabular-nums">{bio.length}/280</span>
        </div>
        <textarea
          id="prof-bio"
          rows={3}
          maxLength={280}
          value={bio}
          onChange={(e) => setBio(e.target.value)}
          placeholder="Tell other fans what you love about cricket…"
          className="w-full rounded-xl px-3.5 py-2.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
        />
      </div>

      <div className="grid sm:grid-cols-3 gap-4">
        <div>
          <label htmlFor="prof-team" className="block text-xs font-semibold mb-1">Favourite Team</label>
          <select
            id="prof-team"
            value={favouriteTeam}
            onChange={(e) => setFavouriteTeam(e.target.value)}
            className="w-full min-h-[44px] rounded-xl px-3 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          >
            <option value="">None selected</option>
            {TEAM_OPTIONS.map((t) => <option key={t} value={t}>{t}</option>)}
          </select>
        </div>
        <div>
          <label htmlFor="prof-format" className="block text-xs font-semibold mb-1">Favourite Format</label>
          <select
            id="prof-format"
            value={favouriteFormat}
            onChange={(e) => setFavouriteFormat(e.target.value)}
            className="w-full min-h-[44px] rounded-xl px-3 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          >
            <option value="">None selected</option>
            <option value="TEST">Test</option>
            <option value="ODI">ODI</option>
            <option value="T20">T20</option>
          </select>
        </div>
        <div>
          <label htmlFor="prof-country" className="block text-xs font-semibold mb-1">Country</label>
          <input
            id="prof-country"
            type="text"
            maxLength={64}
            value={country}
            onChange={(e) => setCountry(e.target.value)}
            placeholder="e.g. India"
            className="w-full min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          />
        </div>
      </div>

      <label className="flex items-center gap-3 text-sm cursor-pointer">
        <input
          type="checkbox"
          checked={notificationsEnabled}
          onChange={(e) => setNotificationsEnabled(e.target.checked)}
          className="h-4 w-4 accent-emerald-500"
        />
        <span>Save match alert preference (Web Push requires VAPID configuration in deployment)</span>
      </label>

      {error && <div role="alert" className="rounded-xl border border-red-500/40 bg-red-500/10 px-3 py-2 text-xs text-red-400">{error}</div>}
      {savedMsg && <div role="status" className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-3 py-2 text-xs text-emerald-400">{savedMsg}</div>}

      <div className="flex justify-end gap-2">
        <Link to="/profile" className="min-h-[44px] px-4 rounded-xl border border-[var(--border-subtle)] inline-flex items-center text-sm font-semibold">
          Cancel
        </Link>
        <button
          type="submit"
          disabled={saving}
          className="min-h-[44px] px-5 rounded-xl bg-emerald-500 hover:bg-emerald-400 disabled:opacity-50 text-slate-950 font-bold text-sm"
        >
          {saving ? 'Saving…' : 'Save Changes'}
        </button>
      </div>
    </form>
  );
}

function AccountSettingsSection({
  profile,
  onToggleNotifications,
  onSignOut,
}: {
  profile: PrivateProfileView;
  onToggleNotifications: (enabled: boolean) => Promise<void>;
  onSignOut: () => void;
}) {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [pwMsg, setPwMsg] = useState<{ ok: boolean; text: string } | null>(null);

  const handlePasswordChange = async (e: React.FormEvent) => {
    e.preventDefault();
    setPwMsg(null);
    if (newPassword !== confirmPassword) {
      setPwMsg({ ok: false, text: 'New password and confirmation do not match.' });
      return;
    }
    setBusy(true);
    try {
      await api.changePassword(currentPassword, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      setPwMsg({ ok: true, text: 'Password updated successfully.' });
    } catch (err) {
      setPwMsg({ ok: false, text: err instanceof ApiClientError ? err.message : 'Could not update password.' });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4">
      <section className="surface-card rounded-2xl p-5 space-y-3">
        <h3 className="text-sm font-bold flex items-center gap-2">
          <ShieldCheck className="h-4 w-4 text-emerald-400" />
          Account Identity
        </h3>
        <div className="grid sm:grid-cols-2 gap-3 text-sm">
          <div>
            <div className="text-[11px] text-[var(--text-secondary)]">Email (locked to login identity)</div>
            <div className="font-mono text-xs mt-1 px-3 py-2.5 rounded-xl bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-[var(--text-secondary)]">
              {profile.email}
            </div>
          </div>
          <div>
            <div className="text-[11px] text-[var(--text-secondary)]">Account Role (server-managed)</div>
            <div className="font-bold text-xs mt-1 px-3 py-2.5 rounded-xl bg-[var(--bg-elevated)] border border-[var(--border-subtle)]">
              {profile.role}
            </div>
          </div>
        </div>
        <label className="flex items-center justify-between pt-2 text-sm cursor-pointer">
          <span>Match alert preference</span>
          <input
            type="checkbox"
            checked={profile.notificationsEnabled}
            onChange={(e) => void onToggleNotifications(e.target.checked)}
            className="h-4 w-4 accent-emerald-500"
          />
        </label>
      </section>

      <form onSubmit={handlePasswordChange} className="surface-card rounded-2xl p-5 space-y-3">
        <h3 className="text-sm font-bold">Change Password</h3>
        <div className="grid sm:grid-cols-3 gap-3">
          <input
            type="password"
            required
            autoComplete="current-password"
            placeholder="Current password"
            value={currentPassword}
            onChange={(e) => setCurrentPassword(e.target.value)}
            className="min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          />
          <input
            type="password"
            required
            minLength={8}
            autoComplete="new-password"
            placeholder="New password (min 8)"
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            className="min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          />
          <input
            type="password"
            required
            minLength={8}
            autoComplete="new-password"
            placeholder="Confirm new password"
            value={confirmPassword}
            onChange={(e) => setConfirmPassword(e.target.value)}
            className="min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          />
        </div>
        {pwMsg && (
          <div role="alert" className={`text-xs px-3 py-2 rounded-xl border ${
            pwMsg.ok ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-400' : 'border-red-500/40 bg-red-500/10 text-red-400'
          }`}>
            {pwMsg.text}
          </div>
        )}
        <button
          type="submit"
          disabled={busy}
          className="min-h-[42px] px-4 rounded-xl bg-emerald-500 hover:bg-emerald-400 disabled:opacity-50 text-slate-950 font-bold text-xs"
        >
          {busy ? 'Updating…' : 'Update Password'}
        </button>
      </form>

      <section className="surface-card rounded-2xl p-5 flex flex-wrap items-center justify-between gap-3">
        <div className="space-y-0.5 text-xs text-[var(--text-secondary)]">
          <strong className="text-[var(--text-primary)] block text-sm">Session &amp; Data</strong>
          <span>Self-service account deletion is not yet available (email verification flow required).</span>
        </div>
        <button
          type="button"
          onClick={onSignOut}
          className="min-h-[42px] px-4 rounded-xl border border-red-500/40 text-red-400 hover:bg-red-500/10 font-bold text-xs inline-flex items-center gap-1.5"
        >
          <LogOut className="h-3.5 w-3.5" />
          Sign Out
        </button>
      </section>
    </div>
  );
}
