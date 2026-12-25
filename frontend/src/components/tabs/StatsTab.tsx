import {
  ResponsiveContainer,
  LineChart,
  Line,
  BarChart,
  Bar,
  AreaChart,
  Area,
  ReferenceLine,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
} from 'recharts';
import { useMatchStore } from '../../store/matchStore';
import type { MatchScorecard } from '../../types/api';

const ZONE_ANGLES: Record<string, number> = {
  long_on: 155,
  mid_on: 135,
  mid_wicket: 105,
  square_leg: 80,
  fine_leg: 40,
  third_man: -40,
  point: -80,
  cover: -115,
  mid_off: -145,
  long_off: -165,
};

function estimateWinProb(innings: number, runs: number, wickets: number, legalBalls: number, target: number | null): number {
  const remaining = Math.max(0, 120 - legalBalls);
  const wktsLeft = Math.max(0, 10 - wickets);
  const sigmoid = (x: number) => 1 / (1 + Math.exp(-x));
  if (innings === 1) {
    const par = 164;
    const proj = legalBalls === 0 ? par : runs + (8.2 / 6) * remaining * (0.45 + 0.055 * wktsLeft);
    return Math.round(Math.max(5, Math.min(95, sigmoid((proj - par) / 22) * 100)));
  }
  if (!target) return 50;
  const needed = target - runs;
  if (needed <= 0) return 100;
  if (wktsLeft === 0 || remaining === 0) return 0;
  const rrr = (needed * 6) / remaining;
  return Math.round(Math.max(2, Math.min(98, sigmoid((wktsLeft / 10) * 2.2 - (rrr - 8.2) * 0.42) * 100)));
}

export function StatsTab({ scorecard }: { scorecard: MatchScorecard | undefined }) {
  const balls = useMatchStore((s) => s.balls);

  if (!scorecard || scorecard.innings.length === 0) {
    return (
      <div className="surface-card rounded-2xl p-8 text-center text-sm text-[var(--text-secondary)]">
        Charts will populate as overs are completed.
      </div>
    );
  }

  const inn1 = scorecard.innings[0];
  const inn2 = scorecard.innings[1];
  const active = inn2 ?? inn1;

  const maxOvers = Math.max(inn1.overSummaries.length, inn2?.overSummaries.length ?? 0);
  const wormData = Array.from({ length: maxOvers }, (_, idx) => {
    const overNo = idx + 1;
    const o1 = inn1.overSummaries.find((o) => o.overNo === overNo);
    const o2 = inn2?.overSummaries.find((o) => o.overNo === overNo);
    return {
      over: `O${overNo}`,
      [inn1.battingTeamName]: o1?.cumulativeRuns,
      ...(inn2 ? { [inn2.battingTeamName]: o2?.cumulativeRuns } : {}),
    };
  });

  const manhattanData = active.overSummaries.map((o) => ({
    over: String(o.overNo),
    runs: o.runs,
    wickets: o.wickets,
  }));

  // Transparent heuristic momentum index per over: (runs - 8.0 par) - (6 * wickets)
  const momentumData = active.overSummaries.map((o) => ({
    over: `O${o.overNo}`,
    momentum: Number((o.runs - 8.0 - o.wickets * 6.0).toFixed(1)),
  }));

  const winPct = estimateWinProb(active.innings, active.runs, active.wickets, active.legalBalls, active.target);

  // Wagon wheel lines from stored shotZone values
  const wagonShots = balls.filter((b) => b.innings === active.innings && b.shotZone && b.runsBat > 0).slice(-60);

  return (
    <div className="space-y-4">
      {/* Win probability estimate */}
      <section className="surface-card rounded-2xl p-4">
        <div className="flex items-center justify-between text-xs mb-2">
          <span className="font-bold">Win Probability <span className="text-[var(--text-secondary)] font-normal">(Estimate)</span></span>
          <span className="tabular-nums font-bold">
            {active.battingTeamName} {winPct}% · {active.bowlingTeamName} {100 - winPct}%
          </span>
        </div>
        <div className="h-3 rounded-full overflow-hidden flex bg-[var(--bg-elevated)]">
          <div className="bg-emerald-500 transition-all duration-500" style={{ width: `${winPct}%` }} />
          <div className="bg-amber-400 transition-all duration-500" style={{ width: `${100 - winPct}%` }} />
        </div>
        <p className="text-[11px] text-[var(--text-secondary)] mt-1.5">
          Calculated locally from wickets in hand, runs, and balls remaining — for entertainment only.
        </p>
      </section>

      {/* Worm chart */}
      <section className="surface-card rounded-2xl p-4">
        <h3 className="text-sm font-bold mb-3">Worm — Cumulative Runs</h3>
        <div className="h-56 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={wormData}>
              <CartesianGrid strokeDasharray="3 3" stroke="rgba(148,163,184,0.18)" />
              <XAxis dataKey="over" tick={{ fontSize: 11, fill: '#94a3b8' }} />
              <YAxis tick={{ fontSize: 11, fill: '#94a3b8' }} />
              <Tooltip contentStyle={{ background: '#0e1623', border: '1px solid rgba(148,163,184,0.2)', borderRadius: 12 }} />
              <Line type="monotone" dataKey={inn1.battingTeamName} stroke="#10b981" strokeWidth={2.5} dot={false} />
              {inn2 && (
                <Line type="monotone" dataKey={inn2.battingTeamName} stroke="#f59e0b" strokeWidth={2.5} dot={false} />
              )}
            </LineChart>
          </ResponsiveContainer>
        </div>
      </section>

      {/* Manhattan chart */}
      <section className="surface-card rounded-2xl p-4">
        <h3 className="text-sm font-bold mb-3">Manhattan — Runs per Over ({active.battingTeamName})</h3>
        <div className="h-52 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={manhattanData}>
              <CartesianGrid strokeDasharray="3 3" stroke="rgba(148,163,184,0.18)" />
              <XAxis dataKey="over" tick={{ fontSize: 11, fill: '#94a3b8' }} />
              <YAxis tick={{ fontSize: 11, fill: '#94a3b8' }} />
              <Tooltip contentStyle={{ background: '#0e1623', border: '1px solid rgba(148,163,184,0.2)', borderRadius: 12 }} />
              <Bar dataKey="runs" fill="#10b981" radius={[6, 6, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </section>

      {/* Match Momentum Index */}
      {momentumData.length > 0 && (
        <section className="surface-card rounded-2xl p-4">
          <div className="flex flex-wrap items-baseline justify-between gap-2 mb-3">
            <h3 className="text-sm font-bold">Match Momentum Index ({active.battingTeamName})</h3>
            <span className="text-[10px] text-[var(--text-secondary)]">
              Heuristic estimate ((runs − 8) − 6×wkts) — not an official statistic
            </span>
          </div>
          <div className="h-48 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={momentumData}>
                <CartesianGrid strokeDasharray="3 3" stroke="rgba(148,163,184,0.18)" />
                <XAxis dataKey="over" tick={{ fontSize: 11, fill: '#94a3b8' }} />
                <YAxis tick={{ fontSize: 11, fill: '#94a3b8' }} />
                <ReferenceLine y={0} stroke="rgba(148,163,184,0.45)" strokeDasharray="3 3" />
                <Tooltip contentStyle={{ background: '#0e1623', border: '1px solid rgba(148,163,184,0.2)', borderRadius: 12 }} />
                <Area type="monotone" dataKey="momentum" stroke="#10b981" fill="rgba(16,185,129,0.22)" strokeWidth={2} />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </section>
      )}

      {/* Partnerships & Wagon Wheel */}
      <div className="grid sm:grid-cols-2 gap-4">
        <section className="surface-card rounded-2xl p-4">
          <h3 className="text-sm font-bold mb-3">Partnerships</h3>
          <div className="space-y-2.5 text-xs">
            {active.partnerships.map((p) => {
              const max = Math.max(1, ...active.partnerships.map((x) => x.runs));
              return (
                <div key={`${p.wicketNo}-${p.batter1}`}>
                  <div className="flex justify-between mb-1">
                    <span className="truncate">{p.batter1} &amp; {p.batter2}</span>
                    <span className="font-mono tabular-nums font-bold ml-2">{p.runs}({p.balls})</span>
                  </div>
                  <div className="h-2 rounded-full bg-[var(--bg-elevated)] overflow-hidden">
                    <div
                      className={`h-full ${p.active ? 'bg-emerald-400' : 'bg-emerald-600/70'}`}
                      style={{ width: `${Math.max(4, (p.runs / max) * 100)}%` }}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        </section>

        <section className="surface-card rounded-2xl p-4 flex flex-col items-center">
          <h3 className="text-sm font-bold self-start mb-2">Wagon Wheel ({wagonShots.length} shots)</h3>
          <svg viewBox="0 0 220 220" className="w-48 h-48" role="img" aria-label="Shot zone wagon wheel">
            <circle cx="110" cy="110" r="98" fill="rgba(16,185,129,0.08)" stroke="rgba(16,185,129,0.45)" strokeWidth="2" />
            <circle cx="110" cy="110" r="56" fill="none" stroke="rgba(148,163,184,0.28)" strokeDasharray="4 4" />
            <rect x="106" y="96" width="8" height="28" rx="2" fill="rgba(245,158,11,0.65)" />
            {wagonShots.map((b, i) => {
              const deg = ZONE_ANGLES[b.shotZone ?? ''] ?? 0;
              const rad = ((deg - 90) * Math.PI) / 180;
              const dist = b.runsBat === 6 ? 94 : b.runsBat === 4 ? 86 : b.runsBat >= 2 ? 62 : 42;
              const x2 = 110 + Math.cos(rad) * dist;
              const y2 = 110 + Math.sin(rad) * dist;
              const color = b.runsBat === 6 ? '#f59e0b' : b.runsBat === 4 ? '#10b981' : '#94a3b8';
              return <line key={`${b.seq}-${i}`} x1="110" y1="110" x2={x2} y2={y2} stroke={color} strokeWidth={b.runsBat >= 4 ? 2.2 : 1.2} opacity="0.82" />;
            })}
          </svg>
        </section>
      </div>
    </div>
  );
}
