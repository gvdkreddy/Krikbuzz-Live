import type { AvatarPreset } from '../types/api';

export const AVATAR_PRESETS: { id: AvatarPreset; label: string; gradient: string; text: string }[] = [
  { id: 'initials', label: 'Navy', gradient: 'from-[#162B36] to-[#101820]', text: 'text-[#F1EFE8]' },
  { id: 'pitch', label: 'Pitch', gradient: 'from-[#5A7550] to-[#3D5A35]', text: 'text-[#F1EFE8]' },
  { id: 'floodlight', label: 'Amber', gradient: 'from-[#D8A95A] to-[#A16207]', text: 'text-[#101820]' },
  { id: 'blaze', label: 'Cricket Red', gradient: 'from-[#D94C3D] to-[#9E2E22]', text: 'text-[#F1EFE8]' },
  { id: 'royal', label: 'Slate', gradient: 'from-[#3B5B6E] to-[#1B2832]', text: 'text-[#F1EFE8]' },
  { id: 'ember', label: 'Ivory', gradient: 'from-[#F1EFE8] to-[#D4CFC1]', text: 'text-[#101820]' },
  { id: 'midnight', label: 'Charcoal', gradient: 'from-[#2A3945] to-[#101820]', text: 'text-[#B5C99A]' },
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
