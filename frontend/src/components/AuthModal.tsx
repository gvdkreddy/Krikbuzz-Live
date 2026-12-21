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
      <div className="surface-card w-full max-w-md rounded-2xl p-6 relative">
        <button
          type="button"
          onClick={closeAuthModal}
          aria-label="Close sign in dialog"
          className="absolute right-4 top-4 h-11 w-11 inline-flex items-center justify-center rounded-xl hover:bg-white/10 transition"
        >
          <X className="h-5 w-5" />
        </button>

        <div className="flex items-center gap-2 text-emerald-400 mb-2">
          <ShieldCheck className="h-5 w-5" />
          <span className="text-xs font-semibold uppercase tracking-wider">Krikbuzz Account</span>
        </div>

        <h2 id="auth-modal-title" className="text-xl font-bold font-[var(--font-display)]">
          {mode === 'login' ? 'Sign in to join in' : 'Create your fan account'}
        </h2>
        {authModalReason && (
          <p className="text-sm text-[var(--text-secondary)] mt-1">{authModalReason}</p>
        )}

        <div className="grid grid-cols-2 gap-1 p-1 rounded-xl bg-black/20 mt-4">
          <button
            type="button"
            onClick={() => { setMode('login'); setError(null); }}
            className={`min-h-[44px] rounded-lg text-sm font-semibold transition ${
              mode === 'login' ? 'bg-emerald-500 text-slate-950' : 'text-[var(--text-secondary)]'
            }`}
          >
            Log in
          </button>
          <button
            type="button"
            onClick={() => { setMode('signup'); setError(null); }}
            className={`min-h-[44px] rounded-lg text-sm font-semibold transition ${
              mode === 'signup' ? 'bg-emerald-500 text-slate-950' : 'text-[var(--text-secondary)]'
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
                className="w-full min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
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
              className="w-full min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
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
              className="w-full min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
            />
          </div>

          {error && (
            <div role="alert" className="rounded-xl border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-400">
              {error}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting}
            className="w-full min-h-[44px] rounded-xl bg-emerald-500 hover:bg-emerald-400 disabled:opacity-50 text-slate-950 font-bold text-sm transition"
          >
            {submitting ? 'Please wait…' : mode === 'login' ? 'Log in' : 'Create account'}
          </button>
        </form>
      </div>
    </div>
  );
}
