import type { AvatarPreset } from '../types/api';

export const AVATAR_PRESETS: { id: AvatarPreset; label: string; gradient: string; text: string }[] = [
  { id: 'initials', label: 'Classic', gradient: 'from-emerald-500 to-teal-700', text: 'text-slate-950' },
  { id: 'pitch', label: 'Pitch Green', gradient: 'from-lime-400 to-emerald-600', text: 'text-slate-950' },
  { id: 'floodlight', label: 'Floodlight', gradient: 'from-amber-300 to-orange-500', text: 'text-slate-950' },
  { id: 'blaze', label: 'Crimson', gradient: 'from-rose-400 to-red-600', text: 'text-white' },
  { id: 'royal', label: 'Royal Blue', gradient: 'from-sky-400 to-indigo-600', text: 'text-white' },
  { id: 'ember', label: 'Sunset', gradient: 'from-fuchsia-400 to-amber-500', text: 'text-slate-950' },
  { id: 'midnight', label: 'Midnight', gradient: 'from-slate-600 to-slate-900', text: 'text-emerald-300' },
];

function getInitials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'KB';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

interface ProfileAvatarProps {
  name: string;
  preset?: AvatarPreset | string | null;
  size?: 'sm' | 'md' | 'lg' | 'xl';
  className?: string;
}

const SIZE_MAP = {
  sm: 'h-7 w-7 text-[11px]',
  md: 'h-9 w-9 text-xs',
  lg: 'h-14 w-14 text-lg',
  xl: 'h-20 w-20 text-2xl',
};

export function ProfileAvatar({ name, preset = 'initials', size = 'md', className = '' }: ProfileAvatarProps) {
  const style = AVATAR_PRESETS.find((p) => p.id === preset) ?? AVATAR_PRESETS[0];
  return (
    <span
      aria-hidden="true"
      className={`inline-flex items-center justify-center rounded-full font-black font-[var(--font-display)] bg-gradient-to-br ${style.gradient} ${style.text} ring-1 ring-white/15 shrink-0 select-none ${SIZE_MAP[size]} ${className}`}
    >
      {getInitials(name)}
    </span>
  );
}
