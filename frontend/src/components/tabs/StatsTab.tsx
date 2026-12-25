import {
  ResponsiveContainer,
  LineChart,
  Line,
  BarChart,
  Bar,
  AreaChart,
  Area,
  Legend,
  ReferenceLine,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Cell,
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
  const theme = useMatchStore((s) => s.theme);
  const isDark = theme === 'dark';

  const palette = {
    primary: isDark ? '#B5C99A' : '#3D5A35',
    primaryFill: isDark ? 'rgba(181, 201, 154, 0.22)' : 'rgba(61, 90, 53, 0.16)',
    amber: isDark ? '#D8A95A' : '#A16207',
    steel: isDark ? '#929DA5' : '#4C5A64',
    grid: isDark ? 'rgba(241, 239, 232, 0.10)' : 'rgba(16, 24, 32, 0.10)',
    refLine: isDark ? 'rgba(241, 239, 232, 0.35)' : 'rgba(16, 24, 32, 0.35)',
    tooltipBg: isDark ? '#162B36' : '#FFFFFF',
    tooltipBorder: isDark ? 'rgba(241, 239, 232, 0.16)' : 'rgba(16, 24, 32, 0.16)',
    tooltipText: isDark ? '#F1EFE8' : '#101820',
  };

  if (!scorecard || scorecard.innings.length === 0) {
    return (
      <div className="surface-card rounded-lg p-8 text-center text-sm text-[var(--text-secondary)]">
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

  const manhattanData = active.overSummaries.map((o) => {
    const legalInOver = (o.badges ?? []).filter((b) => !b.startsWith('Wd') && !b.startsWith('Nb')).length;
    return {
      over: `O${o.overNo}`,
      runs: o.runs,
      wickets: o.wickets,
      legalBalls: legalInOver || 6,
    };
  });

  // Par-adjusted heuristic momentum index per over so incomplete current overs don't falsely dip below par
  const momentumData = active.overSummaries.map((o) => {
    const legal = (o.badges ?? []).filter((b) => !b.startsWith('Wd') && !b.startsWith('Nb')).length;
    const expectedRuns = legal > 0 && legal < 6 ? 8.0 * (legal / 6) : 8.0;
    return {
      over: `O${o.overNo}${legal > 0 && legal < 6 ? '*' : ''}`,
      momentum: Number((o.runs - expectedRuns - o.wickets * 6.0).toFixed(1)),
    };
  });

  const winPct = estimateWinProb(active.innings, active.runs, active.wickets, active.legalBalls, active.target);

  // Filter wagon wheel strictly to the current gameNo + innings so counts match plotted lines
  const currentGameNo = balls.reduce((max, b) => Math.max(max, b.gameNo), 0);
  const wagonShots = balls
    .filter((b) => b.gameNo === currentGameNo && b.innings === active.innings && b.shotZone && b.runsBat > 0)
    .slice(-60);

  const tooltipStyle = {
    background: palette.tooltipBg,
    border: `1px solid ${palette.tooltipBorder}`,
    borderRadius: 6,
    color: palette.tooltipText,
    fontSize: 12,
  };

  return (
    <div className="space-y-4">
      {/* Win probability estimate */}
      <section className="surface-card rounded-lg p-4">
        <div className="flex flex-wrap items-center justify-between gap-2 text-xs mb-2">
          <span className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide">
            Win Probability <span className="text-[var(--text-secondary)] font-sans text-[11px] font-normal normal-case">(Estimate)</span>
          </span>
          <span className="font-mono tabular-nums font-bold">
            {active.battingTeamName} {winPct}% · {active.bowlingTeamName} {100 - winPct}%
          </span>
        </div>
        <div className="h-2.5 rounded-sm overflow-hidden flex bg-[var(--bg-elevated)]">
          <div className="transition-all duration-500" style={{ width: `${winPct}%`, backgroundColor: palette.primary }} />
          <div className="transition-all duration-500" style={{ width: `${100 - winPct}%`, backgroundColor: palette.amber }} />
        </div>
        <p className="text-[11px] text-[var(--text-secondary)] mt-1.5">
          Calculated locally from wickets in hand, runs, and balls remaining — not an official probability.
        </p>
      </section>

      {/* Worm chart */}
      <section className="surface-card rounded-lg p-4">
        <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-3">Worm — Cumulative Runs</h3>
        <div className="h-56 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={wormData}>
              <CartesianGrid strokeDasharray="3 3" stroke={palette.grid} />
              <XAxis dataKey="over" tick={{ fontSize: 11, fill: palette.steel }} />
              <YAxis tick={{ fontSize: 11, fill: palette.steel }} />
              <Tooltip contentStyle={tooltipStyle} />
              <Legend wrapperStyle={{ fontSize: 11, color: palette.steel }} />
              <Line type="monotone" dataKey={inn1.battingTeamName} stroke={palette.primary} strokeWidth={2.5} dot={false} />
              {inn2 && (
                <Line type="monotone" dataKey={inn2.battingTeamName} stroke={palette.amber} strokeWidth={2.5} dot={false} />
              )}
            </LineChart>
          </ResponsiveContainer>
        </div>
      </section>

      {/* Manhattan chart */}
      <section className="surface-card rounded-lg p-4">
        <div className="flex flex-wrap items-baseline justify-between gap-2 mb-3">
          <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide">Manhattan — Runs per Over ({active.battingTeamName})</h3>
          <span className="text-[10px] font-mono text-[var(--text-secondary)] inline-flex items-center gap-1.5">
            <span className="inline-block h-2 w-2 rounded-sm bg-[#D94C3D]" /> Wicket over
          </span>
        </div>
        <div className="h-52 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={manhattanData}>
              <CartesianGrid strokeDasharray="3 3" stroke={palette.grid} />
              <XAxis dataKey="over" tick={{ fontSize: 11, fill: palette.steel }} />
              <YAxis tick={{ fontSize: 11, fill: palette.steel }} />
              <Tooltip contentStyle={tooltipStyle} />
              <Bar dataKey="runs" maxBarSize={36} radius={[3, 3, 0, 0]}>
                {manhattanData.map((entry, idx) => (
                  <Cell key={`m-${idx}`} fill={entry.wickets > 0 ? '#D94C3D' : palette.primary} />
                ))}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        </div>
      </section>

      {/* Match Momentum Index */}
      {momentumData.length > 0 && (
        <section className="surface-card rounded-lg p-4">
          <div className="flex flex-wrap items-baseline justify-between gap-2 mb-3">
            <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide">Match Momentum Index ({active.battingTeamName})</h3>
            <span className="text-[10px] font-mono text-[var(--text-secondary)]">
              Par-adjusted heuristic (* over in progress) — estimate only
            </span>
          </div>
          <div className="h-48 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={momentumData}>
                <CartesianGrid strokeDasharray="3 3" stroke={palette.grid} />
                <XAxis dataKey="over" tick={{ fontSize: 11, fill: palette.steel }} />
                <YAxis tick={{ fontSize: 11, fill: palette.steel }} />
                <ReferenceLine y={0} stroke={palette.refLine} strokeDasharray="3 3" />
                <Tooltip contentStyle={tooltipStyle} />
                <Area type="monotone" dataKey="momentum" stroke={palette.primary} fill={palette.primaryFill} strokeWidth={2} />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </section>
      )}

      {/* Partnerships & Wagon Wheel */}
      <div className="grid sm:grid-cols-2 gap-4">
        <section className="surface-card rounded-lg p-4">
          <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide mb-3">Partnerships</h3>
          <div className="space-y-2.5 text-xs">
            {active.partnerships.map((p) => {
              const max = Math.max(1, ...active.partnerships.map((x) => x.runs));
              return (
                <div key={`${p.wicketNo}-${p.batter1}`}>
                  <div className="flex justify-between mb-1">
                    <span className="truncate">{p.batter1} &amp; {p.batter2}</span>
                    <span className="font-mono tabular-nums font-bold ml-2">{p.runs}({p.balls})</span>
                  </div>
                  <div className="h-2 rounded-sm bg-[var(--bg-elevated)] overflow-hidden">
                    <div
                      className="h-full"
                      style={{
                        width: `${Math.max(4, (p.runs / max) * 100)}%`,
                        backgroundColor: p.active ? palette.primary : palette.steel,
                        opacity: p.active ? 1 : 0.65,
                      }}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        </section>

        <section className="surface-card rounded-lg p-4 flex flex-col items-center">
          <div className="self-start flex items-center justify-between w-full gap-2 mb-2">
            <h3 className="font-[var(--font-display)] text-base font-bold uppercase tracking-wide">
              Wagon Wheel ({wagonShots.length} shots)
            </h3>
            <span className="px-1.5 py-0.5 rounded-sm bg-[#D8A95A] text-[#101820] text-[9px] font-black uppercase tracking-wider">
              Simulated
            </span>
          </div>
          <svg viewBox="0 0 220 220" className="w-48 h-48" role="img" aria-label="Shot zone wagon wheel">
            <circle cx="110" cy="110" r="98" fill={palette.primaryFill} stroke={palette.primary} strokeOpacity="0.55" strokeWidth="1.5" />
            <circle cx="110" cy="110" r="56" fill="none" stroke={palette.steel} strokeOpacity="0.35" strokeDasharray="4 4" />
            <rect x="106" y="96" width="8" height="28" rx="1" fill={palette.amber} fillOpacity="0.7" />
            {wagonShots.map((b, i) => {
              const deg = ZONE_ANGLES[b.shotZone ?? ''] ?? 0;
              const rad = ((deg - 90) * Math.PI) / 180;
              const dist = b.runsBat === 6 ? 94 : b.runsBat === 4 ? 86 : b.runsBat >= 2 ? 62 : 42;
              const x2 = 110 + Math.cos(rad) * dist;
              const y2 = 110 + Math.sin(rad) * dist;
              const color = b.runsBat === 6 ? palette.amber : b.runsBat === 4 ? palette.primary : palette.steel;
              return <line key={`${b.seq}-${i}`} x1="110" y1="110" x2={x2} y2={y2} stroke={color} strokeWidth={b.runsBat >= 4 ? 2.2 : 1.2} opacity="0.88" />;
            })}
          </svg>
        </section>
      </div>
    </div>
  );
}
