/**
 * "Standings after N of M tests": a bar race of every model's running
 * Gauntlet Index between the tests of an episode. The slide opens on the
 * previous standings, the bars grow (or shrink) to the new scores, then the
 * rows slide into their new order and the new leader and biggest mover are
 * called out. The numbers come from src/presenter/standings.ts, which uses the
 * leaderboard's own formula on the recorded per-test scores.
 */
import { useEffect, useState } from 'react';
import type { CSSProperties } from 'react';
import type { StandingsStep } from '../../../../src/presenter/standings.ts';
import { useElementSize, usePrefersReducedMotion } from '../../hooks.ts';
import { cx } from '../ui.tsx';
import { TweenNumber } from '../viz/TweenNumber.tsx';
import { RandomGuessLine } from '../viz/RandomGuessLine.tsx';
import { sfx } from './sfx.ts';
import { useAutoBusy } from './autoPace.ts';
import '../../styles/show.css';

export interface ShowModel {
  label: string;
  vendor: string;
  color: string;
  manual?: boolean;
}

type Phase = 'prev' | 'grow' | 'sorted' | 'called';
/** When each phase starts (ms after the slide appears). */
const AT = { grow: 650, sorted: 2150, called: 3050 };
export const STANDINGS_ANIM_MS = AT.called + 400;

export function StandingsSlide({ step, prevBaseline, models, testName }: { step: StandingsStep; prevBaseline: number | null; models: Map<string, ShowModel>; testName: string }) {
  const reduced = usePrefersReducedMotion();
  const [phase, setPhase] = useState<Phase>(reduced ? 'called' : 'prev');
  const first = step.step === 1;
  useAutoBusy(!reduced, STANDINGS_ANIM_MS, step.step);

  useEffect(() => {
    if (reduced) {
      setPhase('called');
      return;
    }
    setPhase('prev');
    const ts = [
      window.setTimeout(() => {
        setPhase('grow');
        sfx.tick();
        sfx.tick(0.11);
        sfx.tick(0.22);
      }, AT.grow),
      window.setTimeout(() => {
        setPhase('sorted');
        if (step.rows.some((r) => r.gained !== 0)) sfx.whoosh();
      }, AT.sorted),
      window.setTimeout(() => {
        setPhase('called');
        if (step.newLeader) sfx.ding();
        else if (step.mover) sfx.tick();
      }, AT.called),
    ];
    return () => ts.forEach((t) => window.clearTimeout(t));
  }, [reduced, step]);

  const n = step.rows.length;
  const [boardRef, boardSize] = useElementSize<HTMLDivElement>();
  const rowH = Math.max(44, Math.min(132, Math.floor((boardSize.height || 600) / Math.max(1, n))));
  // Order on screen: the previous standings until the rows re-sort.
  const prevOrder = first ? step.rows : [...step.rows].sort((a, b) => (a.prevRank ?? 999) - (b.prevRank ?? 999));
  const order = phase === 'prev' || phase === 'grow' ? prevOrder : step.rows;
  const pos = new Map(order.map((r, i) => [r.id, i]));
  const showNew = phase !== 'prev';
  const called = phase === 'called';
  const leader = step.leaderId ? models.get(step.leaderId) : undefined;
  const mover = step.mover ? models.get(step.mover.id) : undefined;
  const baseline = showNew || first ? step.baseline : (prevBaseline ?? step.baseline);

  return (
    <div className="s-standings">
      <div className="p-head sb-head">
        <div>
          <h1 className="p-title">{step.step === step.of ? 'The full picture' : <>After <span className="tnum">{step.step}</span> of <span className="tnum">{step.of}</span> tests</>}</h1>
          <div className="p-sub">
            Just played: <b>{testName}</b>
          </div>
        </div>
        <div className={cx('sb-calls', called && 'on')}>
          {leader && (
            <div className="sb-call">
              <span className="k">{first ? 'First leader' : step.newLeader ? 'New leader' : 'Still leading'}</span>
              <span className="v">{leader.label}</span>
            </div>
          )}
          {mover && step.mover && step.mover.id !== step.leaderId && (
            <div className="sb-call">
              <span className="k">Biggest climb</span>
              <span className="v">
                {mover.label}{' '}
                <span className="sb-up tnum" aria-label={`Up ${step.mover.places} ${step.mover.places === 1 ? 'place' : 'places'}`}>
                  ▲{step.mover.places}
                </span>
              </span>
            </div>
          )}
        </div>
      </div>

      <div className="sb-fit" ref={boardRef}>
      <div className="sb-board" style={{ height: n * rowH, ['--rh' as string]: `${rowH}px` } as CSSProperties}>
        <div className="sb-overlay" aria-hidden={baseline === null}>
          <span />
          <span />
          <div className="sb-ovtrack">
            <RandomGuessLine pct={baseline} label={false} />
          </div>
          <span />
          <span />
        </div>
        {step.rows.map((r) => {
          const m = models.get(r.id);
          const i = pos.get(r.id) ?? 0;
          const value = showNew ? r.index : r.prevIndex;
          const unscored = showNew && r.index === null;
          const isLead = called && r.id === step.leaderId;
          const rankShown = phase === 'sorted' || called ? r.rank : first ? null : r.prevRank;
          return (
            <div
              key={r.id}
              className={cx('sb-row', isLead && 'lead', r.index === null && 'none', called && step.mover?.id === r.id && 'moved')}
              style={{ transform: `translateY(${i * rowH}px)`, height: rowH, ['--c' as string]: m?.color ?? 'var(--text-3)' } as CSSProperties}
            >
              <span className="sb-rank tnum">{isLead ? <span className="pmedal gold md">1</span> : (rankShown ?? '–')}</span>
              <span className="sb-name">
                <b>
                  {m?.label ?? r.id}
                  {m?.manual ? '*' : ''}
                </b>
                {rowH >= 78 && <small>{m?.vendor}</small>}
              </span>
              {unscored ? (
                <span className="sb-none">Not scored yet</span>
              ) : (
                <span className="sb-track">
                  <i className="sb-fill" style={{ width: `${value ?? 0}%` }} />
                </span>
              )}
              <span className="sb-val tnum">{unscored ? '–' : <TweenNumber value={value ?? 0} decimals={1} durationMs={1300} />}</span>
              <span className={cx('sb-delta tnum', r.gained > 0 ? 'up' : r.gained < 0 ? 'down' : 'same', called && !first && 'on')}>
                {first ? '' : r.gained > 0 ? `▲${r.gained}` : r.gained < 0 ? `▼${-r.gained}` : ''}
              </span>
            </div>
          );
        })}
      </div>
      </div>
    </div>
  );
}
