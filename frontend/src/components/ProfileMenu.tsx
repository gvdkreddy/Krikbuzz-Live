import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { User, Pencil, Settings, Shield, LogOut, ChevronDown } from 'lucide-react';
import { useMatchStore } from '../store/matchStore';
import { ProfileAvatar } from './ProfileAvatar';

export function ProfileMenu() {
  const { user, logout } = useMatchStore();
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onOutside = (e: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const onEsc = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', onOutside);
    document.addEventListener('keydown', onEsc);
    return () => {
      document.removeEventListener('mousedown', onOutside);
      document.removeEventListener('keydown', onEsc);
    };
  }, [open]);

  if (!user) return null;

  return (
    <div ref={rootRef} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-expanded={open}
        aria-haspopup="menu"
        aria-label="Account menu"
        className="min-h-[36px] pl-1 pr-2 rounded-md inline-flex items-center gap-1.5 border border-[var(--border-subtle)] bg-[var(--bg-elevated)] hover:opacity-90 transition"
      >
        <ProfileAvatar name={user.name} size="sm" />
        <span className="hidden sm:inline text-xs font-semibold max-w-[92px] truncate">{user.name}</span>
        <ChevronDown className={`h-3.5 w-3.5 text-[var(--text-secondary)] transition ${open ? 'rotate-180' : ''}`} />
      </button>

      {open && (
        <div
          role="menu"
          className="absolute right-0 mt-2 w-52 rounded-lg surface-card border border-[var(--border-subtle)] py-1 z-50"
        >
          <div className="px-3.5 py-2 border-b border-[var(--border-subtle)]">
            <div className="text-xs font-bold truncate">{user.name}</div>
            <div className="text-[11px] text-[var(--text-secondary)] truncate">{user.email}</div>
          </div>

          <Link
            role="menuitem"
            to="/profile"
            onClick={() => setOpen(false)}
            className="flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium hover:bg-[var(--bg-elevated)] transition"
          >
            <User className="h-3.5 w-3.5 text-[var(--accent-turf)]" />
            My Profile
          </Link>
          <Link
            role="menuitem"
            to="/profile/edit"
            onClick={() => setOpen(false)}
            className="flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium hover:bg-[var(--bg-elevated)] transition"
          >
            <Pencil className="h-3.5 w-3.5 text-[var(--text-secondary)]" />
            Edit Profile
          </Link>
          <Link
            role="menuitem"
            to="/profile/settings"
            onClick={() => setOpen(false)}
            className="flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium hover:bg-[var(--bg-elevated)] transition"
          >
            <Settings className="h-3.5 w-3.5 text-[var(--text-secondary)]" />
            Account Settings
          </Link>

          {user.role === 'ADMIN' && (
            <Link
              role="menuitem"
              to="/admin"
              onClick={() => setOpen(false)}
              className="flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-[var(--accent-amber)] hover:bg-[#D8A95A]/10 transition"
            >
              <Shield className="h-3.5 w-3.5" />
              Admin Console
            </Link>
          )}

          <div className="border-t border-[var(--border-subtle)] mt-1 pt-1">
            <button
              role="menuitem"
              type="button"
              onClick={() => {
                setOpen(false);
                logout();
                navigate('/');
              }}
              className="w-full flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-[var(--accent-wicket)] hover:bg-[#D94C3D]/10 transition text-left"
            >
              <LogOut className="h-3.5 w-3.5" />
              Sign Out
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
