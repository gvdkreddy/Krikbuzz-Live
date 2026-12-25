import { useState } from 'react';
import { CheckCircle2, AlertCircle, RefreshCw } from 'lucide-react';
import type { MatchScorecard } from '../../types/api';

interface ScorecardTabProps {
  scorecard: MatchScorecard | undefined;
  isLoading: boolean;
  isError: boolean;
  onRetry: () => void;
}

export function ScorecardTab({ scorecard, isLoading, isError, onRetry }: ScorecardTabProps) {
  const [selectedInnings, setSelectedInnings] = useState<number | null>(null);

  if (isLoading && !scorecard) {
    return (
      <div className="space-y-3" aria-busy="true">
        <div className="surface-card rounded-lg h-48 animate-pulse" />
        <div className="surface-card rounded-lg h-36 animate-pulse" />
      </div>
    );
  }

  if (isError && !scorecard) {
    return (
      <div className="surface-card rounded-lg p-6 text-center space-y-3">
        <AlertCircle className="h-8 w-8 text-[var(--accent-wicket)] mx-auto" />
        <p className="text-sm font-medium">Couldn't load the scorecard right now.</p>
        <button type="button" onClick={onRetry} className="min-h-[44px] px-4 rounded-md bg-[var(--text-primary)] text-[var(--bg-stadium)] font-bold uppercase tracking-wider text-xs inline-flex items-center gap-1.5">
          <RefreshCw className="h-4 w-4" /> Retry
        </button>
      </div>
    );
  }

  if (!scorecard || scorecard.innings.length === 0) {
    return (
      <div className="surface-card rounded-lg p-8 text-center text-sm text-[var(--text-secondary)]">
        Scorecard will appear as soon as the first delivery is bowled.
      </div>
    );
  }

  const activeIdx =
    selectedInnings !== null && selectedInnings < scorecard.innings.length
      ? selectedInnings
      : scorecard.innings.length - 1;
  const inn = scorecard.innings[activeIdx];

  return (
    <div className="space-y-4">
      {/* Innings selector */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="inline-flex gap-1.5">
          {scorecard.innings.map((c, idx) => (
            <button
              key={c.innings}
              type="button"
              onClick={() => setSelectedInnings(idx)}
              className={`min-h-[38px] px-3.5 rounded-md text-xs font-bold uppercase tracking-wider transition ${
                idx === activeIdx
                  ? 'bg-[var(--text-primary)] text-[var(--bg-stadium)]'
                  : 'surface-card text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
              }`}
            >
              {c.battingTeamName} {c.runs}/{c.wickets} ({c.overs})
            </button>
          ))}
        </div>

        <span className={`inline-flex items-center gap-1 text-[11px] font-bold uppercase tracking-wider px-2.5 py-1 rounded-sm ${
          inn.reconciliation.balanced
            ? 'bg-[var(--accent-turf-soft)] text-[var(--accent-turf)]'
            : 'bg-[#D94C3D]/15 text-[#D94C3D]'
        }`}>
          <CheckCircle2 className="h-3.5 w-3.5" />
          {inn.reconciliation.balanced ? 'Reconciled' : 'Check totals'}
        </span>
      </div>

      {/* Batting Table */}
      <section className="surface-card rounded-lg overflow-hidden">
        <div className="px-4 py-2.5 border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)] flex items-baseline justify-between gap-2">
          <h3 className="text-sm font-extrabold font-[var(--font-display)] uppercase tracking-wider">
            Batting — {inn.battingTeamName}
          </h3>
          <span className="text-[10px] font-mono text-[var(--text-secondary)]">* not out</span>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-xs sm:text-sm">
            <thead className="text-[var(--text-secondary)] text-[11px] uppercase tracking-wider border-b border-[var(--border-subtle)]">
              <tr>
                <th className="text-left py-2.5 px-4">Batter</th>
                <th className="text-right py-2.5 px-2">R</th>
                <th className="text-right py-2.5 px-2">B</th>
                <th className="text-right py-2.5 px-2">4s</th>
                <th className="text-right py-2.5 px-2">6s</th>
                <th className="text-right py-2.5 px-4">SR</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--border-subtle)]">
              {inn.batting.map((b) => (
                <tr key={b.player}>
                  <td className="py-2.5 px-4">
                    <div className="font-semibold">
                      {b.player} {b.notOut && <span className="text-[var(--accent-turf)]">*</span>}
                    </div>
                    <div className="text-[11px] text-[var(--text-secondary)]">{b.dismissal}</div>
                  </td>
                  <td className="py-2.5 px-2 text-right font-bold tabular-nums">{b.runs}</td>
                  <td className="py-2.5 px-2 text-right tabular-nums text-[var(--text-secondary)]">{b.balls}</td>
                  <td className="py-2.5 px-2 text-right tabular-nums">{b.fours}</td>
                  <td className="py-2.5 px-2 text-right tabular-nums">{b.sixes}</td>
                  <td className="py-2.5 px-4 text-right font-mono tabular-nums text-[var(--text-secondary)]">{b.strikeRate.toFixed(1)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="px-4 py-2.5 text-xs border-t border-[var(--border-subtle)] flex flex-wrap justify-between gap-2 bg-[var(--bg-elevated)]/30">
          <span>
            Extras: <strong>{inn.extras.total}</strong>{' '}
            <span className="text-[var(--text-secondary)]">
              (wd {inn.extras.wides}, nb {inn.extras.noBalls}, b {inn.extras.byes}, lb {inn.extras.legByes})
            </span>
          </span>
          <span className="font-bold tabular-nums">
            Total: {inn.runs}/{inn.wickets} ({inn.overs} ov)
          </span>
        </div>
      </section>

      {/* Bowling Table */}
      <section className="surface-card rounded-lg overflow-hidden">
        <h3 className="px-4 py-2.5 text-sm font-extrabold font-[var(--font-display)] uppercase tracking-wider border-b border-[var(--border-subtle)] bg-[var(--bg-elevated)]">
          Bowling — {inn.bowlingTeamName}
        </h3>
        <div className="overflow-x-auto">
          <table className="w-full text-xs sm:text-sm">
            <thead className="text-[var(--text-secondary)] text-[11px] uppercase tracking-wider border-b border-[var(--border-subtle)]">
              <tr>
                <th className="text-left py-2.5 px-4">Bowler</th>
                <th className="text-right py-2.5 px-2">O</th>
                <th className="text-right py-2.5 px-2">M</th>
                <th className="text-right py-2.5 px-2">R</th>
                <th className="text-right py-2.5 px-2">W</th>
                <th className="text-right py-2.5 px-4">Econ</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--border-subtle)]">
              {inn.bowling.map((bw) => (
                <tr key={bw.bowler}>
                  <td className="py-2.5 px-4 font-semibold">{bw.bowler}</td>
                  <td className="py-2.5 px-2 text-right font-mono tabular-nums">{bw.overs}</td>
                  <td className="py-2.5 px-2 text-right tabular-nums text-[var(--text-secondary)]">{bw.maidens}</td>
                  <td className="py-2.5 px-2 text-right tabular-nums">{bw.runs}</td>
                  <td className={`py-2.5 px-2 text-right font-mono font-bold tabular-nums ${bw.wickets > 0 ? 'text-[var(--accent-wicket)]' : 'text-[var(--text-secondary)]'}`}>{bw.wickets}</td>
                  <td className="py-2.5 px-4 text-right font-mono tabular-nums text-[var(--text-secondary)]">{bw.economy.toFixed(2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {/* Fall of wickets */}
      {inn.fallOfWickets.length > 0 && (
        <section className="surface-card rounded-lg p-4">
          <h3 className="text-sm font-bold mb-2">Fall of Wickets</h3>
          <div className="flex flex-wrap gap-2 text-xs">
            {inn.fallOfWickets.map((f) => (
              <span key={f.wicketNo} className="px-2.5 py-1.5 rounded-lg bg-[var(--bg-elevated)] border border-[var(--border-subtle)] tabular-nums">
                <strong>{f.runs}/{f.wicketNo}</strong> ({f.playerOut}, {f.overs})
              </span>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
