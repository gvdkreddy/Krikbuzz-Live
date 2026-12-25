import React, { useState } from 'react';
import { X, ShieldCheck } from 'lucide-react';
import { api, ApiClientError } from '../lib/api';
import { useMatchStore } from '../store/matchStore';

export function AuthModal() {
  const { authModalOpen, authModalReason, closeAuthModal, setAuth } = useMatchStore();
  const [mode, setMode] = useState<'login' | 'signup'>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [name, setName] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  if (!authModalOpen) return null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const res =
        mode === 'login'
          ? await api.login(email.trim(), password)
          : await api.signup(email.trim(), password, name.trim());
      setAuth(res.token, res.user);
      setPassword('');
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.message);
      } else {
        setError('Unable to reach server. Please try again.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/70 backdrop-blur-sm p-3"
      role="dialog"
      aria-modal="true"
      aria-labelledby="auth-modal-title"
    >
      <div className="surface-card w-full max-w-md rounded-lg p-6 relative">
        <button
          type="button"
          onClick={closeAuthModal}
          aria-label="Close sign in dialog"
          className="absolute right-4 top-4 h-11 w-11 inline-flex items-center justify-center rounded-md hover:bg-[var(--bg-elevated)] transition"
        >
          <X className="h-5 w-5" />
        </button>

        <div className="flex items-center gap-2 text-[var(--accent-turf)] mb-2">
          <ShieldCheck className="h-4 w-4" />
          <span className="text-[11px] font-bold uppercase tracking-widest">Krikbuzz Account</span>
        </div>

        <h2 id="auth-modal-title" className="text-2xl font-extrabold font-[var(--font-display)] uppercase tracking-wide">
          {mode === 'login' ? 'Sign in to join in' : 'Create your fan account'}
        </h2>
        {authModalReason && (
          <p className="text-sm text-[var(--text-secondary)] mt-1">{authModalReason}</p>
        )}

        <div className="grid grid-cols-2 gap-1 p-1 rounded-md bg-[var(--bg-elevated)] mt-4">
          <button
            type="button"
            onClick={() => { setMode('login'); setError(null); }}
            className={`min-h-[42px] rounded-sm text-xs font-bold uppercase tracking-wider transition ${
              mode === 'login' ? 'bg-[var(--text-primary)] text-[var(--bg-stadium)]' : 'text-[var(--text-secondary)]'
            }`}
          >
            Log in
          </button>
          <button
            type="button"
            onClick={() => { setMode('signup'); setError(null); }}
            className={`min-h-[42px] rounded-sm text-xs font-bold uppercase tracking-wider transition ${
              mode === 'signup' ? 'bg-[var(--text-primary)] text-[var(--bg-stadium)]' : 'text-[var(--text-secondary)]'
            }`}
          >
            Sign up
          </button>
        </div>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3">
          {mode === 'signup' && (
            <div>
              <label htmlFor="auth-name" className="block text-xs font-medium text-[var(--text-secondary)] mb-1">
                Display Name
              </label>
              <input
                id="auth-name"
                type="text"
                required
                maxLength={120}
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="e.g. Rohan"
                className="w-full min-h-[44px] rounded-md px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
              />
            </div>
          )}

          <div>
            <label htmlFor="auth-email" className="block text-xs font-medium text-[var(--text-secondary)] mb-1">
              Email
            </label>
            <input
              id="auth-email"
              type="email"
              required
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="fan@example.com"
              className="w-full min-h-[44px] rounded-md px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
            />
          </div>

          <div>
            <label htmlFor="auth-password" className="block text-xs font-medium text-[var(--text-secondary)] mb-1">
              Password {mode === 'signup' && '(min 8 characters)'}
            </label>
            <input
              id="auth-password"
              type="password"
              required
              minLength={mode === 'signup' ? 8 : 1}
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="••••••••"
              className="w-full min-h-[44px] rounded-md px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
            />
          </div>

          {error && (
            <div role="alert" className="rounded-md border border-[#D94C3D]/40 bg-[#D94C3D]/10 px-3 py-2 text-sm text-[var(--accent-wicket)]">
              {error}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting}
            className="w-full min-h-[44px] rounded-md bg-[var(--text-primary)] hover:opacity-90 disabled:opacity-50 text-[var(--bg-stadium)] font-bold uppercase tracking-wider text-xs transition"
          >
            {submitting ? 'Please wait…' : mode === 'login' ? 'Log in' : 'Create account'}
          </button>
        </form>
      </div>
    </div>
  );
}
