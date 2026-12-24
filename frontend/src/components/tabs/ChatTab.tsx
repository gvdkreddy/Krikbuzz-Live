import React, { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Send, Trash2, VolumeX, ArrowDown } from 'lucide-react';
import { api, ApiClientError } from '../../lib/api';
import { useMatchStore } from '../../store/matchStore';

export function ChatTab({ matchId }: { matchId: string }) {
  const { user, openAuthModal, chatMessages, setChatMessages, appendChat, removeChat } = useMatchStore();
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [cooldownSec, setCooldownSec] = useState(0);
  const [isNearBottom, setIsNearBottom] = useState(true);
  const [unreadCount, setUnreadCount] = useState(0);
  const scrollContainerRef = useRef<HTMLDivElement>(null);
  const prevCountRef = useRef(0);
  const endRef = useRef<HTMLDivElement>(null);

  const chatQuery = useQuery({
    queryKey: ['chat', matchId],
    queryFn: () => api.getChat(matchId),
  });

  useEffect(() => {
    if (chatQuery.data?.messages) {
      setChatMessages(chatQuery.data.messages);
    }
  }, [chatQuery.data, setChatMessages]);

  useEffect(() => {
    if (cooldownSec <= 0) return;
    const t = setTimeout(() => setCooldownSec((c) => Math.max(0, c - 1)), 1000);
    return () => clearTimeout(t);
  }, [cooldownSec]);

  const handleScroll = () => {
    const el = scrollContainerRef.current;
    if (!el) return;
    const distance = el.scrollHeight - el.scrollTop - el.clientHeight;
    const near = distance < 80;
    setIsNearBottom(near);
    if (near) {
      setUnreadCount(0);
    }
  };

  const scrollToBottom = () => {
    endRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
    setIsNearBottom(true);
    setUnreadCount(0);
  };

  useEffect(() => {
    const delta = chatMessages.length - prevCountRef.current;
    prevCountRef.current = chatMessages.length;
    if (isNearBottom) {
      endRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
    } else if (delta > 0) {
      setUnreadCount((c) => c + delta);
    }
  }, [chatMessages.length, isNearBottom]);

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user) {
      openAuthModal('Sign in to chat live with other fans.');
      return;
    }
    const trimmed = text.trim();
    if (!trimmed) return;
    setSending(true);
    setError(null);
    try {
      const msg = await api.postChat(matchId, trimmed);
      appendChat(msg);
      setText('');
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.message);
        if (err.status === 429 && err.retryAfter) {
          setCooldownSec(err.retryAfter);
        }
      } else {
        setError('Could not send message.');
      }
    } finally {
      setSending(false);
    }
  };

  const handleDelete = async (messageId: number) => {
    try {
      await api.deleteChat(matchId, messageId);
      removeChat(messageId);
    } catch {
      setError('Failed to delete message.');
    }
  };

  const handleMute = async (userId: number) => {
    try {
      await api.adminMuteUser(userId, true);
      setError(`Muted user #${userId} from chat.`);
    } catch {
      setError('Failed to mute user.');
    }
  };

  return (
    <section className="surface-card rounded-2xl flex flex-col h-[56vh] min-h-[380px] max-h-[600px] overflow-hidden">
      <div className="px-4 py-3 border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]/50 flex items-center justify-between text-xs">
        <span className="font-bold text-sm">Fan Chat</span>
        <span className="text-[var(--text-secondary)]">5 msgs / 10s · Moderated</span>
      </div>

      <div className="relative flex-1 min-h-0 flex flex-col">
        <div
          ref={scrollContainerRef}
          onScroll={handleScroll}
          className="flex-1 overflow-y-auto px-4 py-3 space-y-2.5"
        >
        {chatQuery.isLoading && chatMessages.length === 0 ? (
          <div className="space-y-2 animate-pulse">
            {[1, 2, 3].map((i) => <div key={i} className="h-10 rounded-xl bg-[var(--bg-elevated)]" />)}
          </div>
        ) : chatMessages.length === 0 ? (
          <p className="text-sm text-[var(--text-secondary)] text-center py-8">
            No messages yet. Kick off the match banter!
          </p>
        ) : (
          chatMessages.map((m) => (
            <div key={m.id} className="flex items-start justify-between gap-2 text-sm group">
              <div className="min-w-0">
                <span className="font-bold text-emerald-400 mr-2 text-xs">{m.userName}</span>
                {/* Plain text rendering only — React auto-escapes HTML */}
                <span className="break-words">{m.text}</span>
              </div>
              {user?.role === 'ADMIN' && (
                <div className="flex items-center gap-1 shrink-0 opacity-70 group-hover:opacity-100">
                  <button
                    type="button"
                    aria-label="Delete message"
                    onClick={() => void handleDelete(m.id)}
                    className="p-1.5 rounded hover:bg-red-500/20 text-red-400"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    aria-label="Mute user"
                    onClick={() => void handleMute(m.userId)}
                    className="p-1.5 rounded hover:bg-amber-500/20 text-amber-400"
                  >
                    <VolumeX className="h-3.5 w-3.5" />
                  </button>
                </div>
              )}
            </div>
          ))
        )}
          <div ref={endRef} />
        </div>
        {!isNearBottom && unreadCount > 0 && (
          <button
            type="button"
            onClick={scrollToBottom}
            className="absolute bottom-3 left-1/2 -translate-x-1/2 min-h-[34px] px-3.5 rounded-full bg-emerald-500 text-slate-950 text-xs font-bold shadow-lg inline-flex items-center gap-1 hover:bg-emerald-400 transition"
          >
            <ArrowDown className="h-3.5 w-3.5" />
            {unreadCount} new {unreadCount === 1 ? 'message' : 'messages'}
          </button>
        )}
      </div>

      <form onSubmit={handleSend} className="p-3 border-t border-[var(--border-subtle)] space-y-2 bg-[var(--bg-elevated)]/30">
        {error && (
          <div role="alert" className="text-xs text-red-400 px-2">
            {error}
          </div>
        )}
        <div className="flex items-center gap-2">
          <input
            type="text"
            maxLength={300}
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder={user ? 'Share your take (max 300 chars)…' : 'Sign in to join fan chat…'}
            aria-label="Chat message"
            className="flex-1 min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-surface)] border border-[var(--border-subtle)] text-sm"
          />
          <button
            type="submit"
            disabled={sending || cooldownSec > 0}
            aria-label="Send message"
            className="min-h-[44px] min-w-[44px] px-3.5 rounded-xl bg-emerald-500 hover:bg-emerald-400 disabled:opacity-50 text-slate-950 font-bold inline-flex items-center justify-center gap-1 text-sm"
          >
            {cooldownSec > 0 ? `${cooldownSec}s` : <Send className="h-4 w-4" />}
          </button>
        </div>
        <div className="text-[11px] text-right text-[var(--text-secondary)] tabular-nums">
          {text.length}/300
        </div>
      </form>
    </section>
  );
}
