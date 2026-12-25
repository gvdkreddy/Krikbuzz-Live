import { useMemo, useState } from 'react';
import { Sparkles, ChevronDown } from 'lucide-react';
import { api } from '../../lib/api';
import { useMatchStore, type CommentaryLang } from '../../store/matchStore';
import type { BallMessage } from '../../types/api';

const REACTIONS = ['🔥', '👏', '🏏', '😱', '💯', '🎉'];
const LANG_OPTIONS: { id: CommentaryLang; label: string }[] = [
  { id: 'en', label: 'EN' },
  { id: 'hi', label: 'हिं' },
  { id: 'te', label: 'తె' },
];

interface LiveTabProps {
  matchId: string;
  loading: boolean;
}

function outcomeBadge(b: BallMessage): { label: string; cls: string } {
  if (b.wicketType) return { label: 'W', cls: 'bg-[#D94C3D] text-white' };
  if (b.extraType === 'wide') return { label: b.extras > 1 ? `Wd+${b.extras - 1}` : 'Wd', cls: 'bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-subtle)]' };
  if (b.extraType === 'no_ball') return { label: b.runsBat > 0 ? `Nb+${b.runsBat}` : 'Nb', cls: 'bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-subtle)]' };
  if (b.extraType === 'bye') return { label: `${b.extras}B`, cls: 'bg-[var(--bg-elevated)] text-[var(--text-secondary)]' };
  if (b.extraType === 'leg_bye') return { label: `${b.extras}Lb`, cls: 'bg-[var(--bg-elevated)] text-[var(--text-secondary)]' };
  if (b.runsBat === 6) return { label: '6', cls: 'bg-[#D8A95A] text-[#101820]' };
  if (b.runsBat === 4) return { label: '4', cls: 'bg-[#B5C99A] text-[#101820]' };
  if (b.runsBat === 0) return { label: '0', cls: 'bg-transparent border border-[var(--border-subtle)] text-[var(--text-secondary)]' };
  return { label: String(b.runsBat), cls: 'bg-[var(--bg-elevated)] text-[var(--text-primary)]' };
}

export function LiveTab({ matchId, loading }: LiveTabProps) {
  const { balls, commentaryBySeq, lang, setLang, summaries, reactions, addReaction } = useMatchStore();
  const [visibleOvers, setVisibleOvers] = useState(5);

  const groupedOvers = useMemo(() => {
    const groups = new Map<string, { key: string; gameNo: number; innings: number; overNo: number; runs: number; wickets: number; balls: BallMessage[] }>();
    for (const b of balls) {
      const key = `${b.gameNo}-${b.innings}-${b.overNo}`;
      let g = groups.get(key);
      if (!g) {
        g = { key, gameNo: b.gameNo, innings: b.innings, overNo: b.overNo, runs: 0, wickets: 0, balls: [] };
        groups.set(key, g);
      }
      g.runs += b.runsBat + b.extras;
      if (b.wicketType) g.wickets++;
      g.balls.push(b);
    }
    return Array.from(groups.values())
      .map((g) => ({ ...g, balls: [...g.balls].sort((a, b) => b.seq - a.seq) }))
      .sort((a, b) => {
        if (b.gameNo !== a.gameNo) return b.gameNo - a.gameNo;
        if (b.innings !== a.innings) return b.innings - a.innings;
        return b.overNo - a.overNo;
      });
  }, [balls]);

  const sendReaction = async (emoji: string) => {
    addReaction(emoji);
    try {
      await api.react(matchId, emoji);
    } catch {
      // optimistic reaction still feels responsive
    }
  };

  if (loading && balls.length === 0) {
    return (
      <div className="space-y-3" aria-busy="true" aria-label="Loading live feed">
        {[1, 2, 3, 4].map((i) => (
          <div key={i} className="surface-card rounded-lg p-4 animate-pulse h-20" />
        ))}
      </div>
    );
  }

  const displayedOvers = groupedOvers.slice(0, visibleOvers);
  const hasMore = groupedOvers.length > visibleOvers;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 rounded-md border border-[var(--border-subtle)] bg-[var(--bg-surface)] text-xs">
        <span className="inline-flex items-center gap-2 text-[var(--text-secondary)]">
          <span className="px-1.5 py-0.5 rounded-sm bg-[#D8A95A] text-[#101820] text-[9px] font-black uppercase tracking-wider shrink-0">
            Simulated
          </span>
          <span>Isolated demo match feed — not an official real-world fixture.</span>
        </span>
      </div>

      {/* Reactions + commentary language bar */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="inline-flex items-center gap-0.5 rounded-md p-0.5 surface-card overflow-x-auto hide-scrollbar">
          {REACTIONS.map((emoji) => (
            <button
              key={emoji}
              type="button"
              onClick={() => void sendReaction(emoji)}
              aria-label={`React with ${emoji}`}
              className="min-h-[34px] min-w-[34px] rounded-sm hover:bg-[var(--bg-elevated)] transition text-sm inline-flex items-center justify-center"
            >
              {emoji}
            </button>
          ))}
        </div>

        <div className="inline-flex items-center rounded-md p-0.5 surface-card gap-0.5" role="group" aria-label="Commentary language">
          {LANG_OPTIONS.map((opt) => (
            <button
              key={opt.id}
              type="button"
              onClick={() => setLang(opt.id)}
              className={`min-h-[32px] px-2.5 rounded-sm text-xs font-bold transition ${
                lang === opt.id ? 'bg-[var(--text-primary)] text-[var(--bg-stadium)]' : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      {/* Floating reaction strip */}
      {reactions.length > 0 && (
        <div className="flex items-center gap-2 overflow-hidden min-h-[28px]" aria-hidden="true">
          {reactions.slice(-8).map((r) => (
            <span key={r.id} className="text-lg animate-bounce">
              {r.emoji}
            </span>
          ))}
        </div>
      )}

      {/* Innings summary highlight cards */}
      {summaries.length > 0 && (
        <div className="space-y-2">
          {summaries.map((s) => (
            <section key={`${s.gameNo}-${s.innings}`} className="surface-card rounded-lg p-4 border-l-[3px] border-l-[#D8A95A]">
              <div className="flex items-center gap-1.5 text-[var(--accent-amber)] text-[11px] font-bold uppercase tracking-wider mb-1">
                <Sparkles className="h-3.5 w-3.5" />
                Innings {s.innings} Summary
                <span className="ml-auto text-[10px] font-medium opacity-75">{s.source === 'gemini' ? 'AI' : 'Recap'}</span>
              </div>
              <p className="text-sm leading-relaxed">{s.summary}</p>
              <ul className="mt-2 space-y-1 text-xs text-[var(--text-secondary)] list-disc pl-4">
                {s.highlights.map((h, idx) => (
                  <li key={idx}>{h}</li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      )}

      {/* Empty state */}
      {displayedOvers.length === 0 ? (
        <div className="surface-card rounded-lg p-8 text-center">
          <p className="font-semibold">Waiting for the next delivery…</p>
          <p className="text-sm text-[var(--text-secondary)] mt-1">
            The match simulator broadcasts a fresh ball every 2.5 seconds.
          </p>
        </div>
      ) : (
        <div className="space-y-4">
          {displayedOvers.map((over) => (
            <section key={over.key} className="surface-card rounded-lg overflow-hidden">
              <div className="flex items-center justify-between px-4 py-2 bg-[var(--bg-elevated)] border-b border-[var(--border-subtle)] text-xs">
                <div className="flex items-center gap-2 font-bold uppercase tracking-wider">
                  <span className="text-[var(--accent-turf)] font-[var(--font-display)] text-sm">Over {over.overNo}</span>
                  <span className="text-[var(--text-secondary)] font-normal">Inn {over.innings}</span>
                </div>
                <div className="font-mono tabular-nums font-semibold">
                  {over.runs} run{over.runs === 1 ? '' : 's'}
                  {over.wickets > 0 && <span className="text-[#D94C3D] ml-2">{over.wickets} wkt</span>}
                </div>
              </div>

              <ul className="divide-y divide-[var(--border-subtle)]">
                {over.balls.map((b) => {
                  const badge = outcomeBadge(b);
                  const line =
                    commentaryBySeq[`${b.seq}:${lang}`] ??
                    commentaryBySeq[`${b.seq}:en`] ??
                    b.commentary ??
                    `${b.bowler} to ${b.striker}`;
                  return (
                    <li key={b.seq} className="px-4 py-3 flex items-start gap-3">
                      <div className="flex flex-col items-center gap-1 shrink-0 w-12">
                        <span className="text-[11px] font-mono tabular-nums text-[var(--text-secondary)]">
                          {b.overNo - 1}.{b.ballInOver}
                        </span>
                        <span className={`inline-flex items-center justify-center min-w-[32px] h-7 px-1.5 rounded-lg text-xs font-extrabold font-mono tabular-nums ${badge.cls}`}>
                          {badge.label}
                        </span>
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="text-xs font-semibold text-[var(--text-secondary)]">
                          {b.bowler} to <span className="text-[var(--text-primary)]">{b.striker}</span>
                          {b.isFreeHit && (
                            <span className="ml-2 text-[10px] font-bold text-amber-400 uppercase">Free Hit</span>
                          )}
                        </div>
                        <p className="text-sm mt-0.5 leading-snug">{line}</p>
                      </div>
                    </li>
                  );
                })}
              </ul>
            </section>
          ))}

          {hasMore && (
            <button
              type="button"
              onClick={() => setVisibleOvers((v) => v + 5)}
              className="w-full min-h-[44px] surface-card rounded-md inline-flex items-center justify-center gap-1.5 text-xs font-bold uppercase tracking-wider hover:bg-[var(--bg-elevated)] transition"
            >
              <ChevronDown className="h-4 w-4" />
              Show earlier overs ({groupedOvers.length - visibleOvers} more)
            </button>
          )}
        </div>
      )}
    </div>
  );
}
