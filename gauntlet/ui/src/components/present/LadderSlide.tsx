/**
 * Presenter slide for a difficulty-ladder test (Horizon, Frontier Ladders, Business Ladders): "How high can it
 * climb?". Every model a tower that grows, on slide entry, to the highest level it passed reliably; the caption
 * says how the blind test went (what today's small, mid and top models were found to manage). Drawn only from the run's recorded results, with the test's pass mark (config/ladders.json).
 */
import type { CSSProperties } from 'react';
import type { CaseResultLite, TestDetail } from '../../types.ts';
import { cx } from '../ui.tsx';
import { inkOn } from '../clarity/plain.ts';
import { buildClimbers, ladderRungs, type LadderContestant } from '../viz/LadderPanel.tsx';
import { ladderClimbs } from '../../../../src/core/ladders.ts';
import { ladderRuleOf, ladderSpecOf, passMarkText } from '../../ladders.ts';

export function ladderSlideHeadline(testId: string, results: CaseResultLite[], contenders: LadderContestant[]): string {
  const real = new Set(contenders.filter((c) => !c.baseline).map((c) => c.id));
  const rule = ladderRuleOf(testId);
  const levels = rule.levels ?? 10;
  const climbs = ladderClimbs(results, testId, rule).filter((c) => real.has(c.contestantId));
  if (!climbs.length) return 'Nobody has climbed yet';
  const top = Math.max(...climbs.map((c) => c.height));
  const leaders = climbs.filter((c) => c.height === top).map((c) => contenders.find((x) => x.id === c.contestantId)?.label ?? c.contestantId);
  if (top === 0) return 'No model passed even the first level reliably';
  const who = leaders.length === 1 ? leaders[0] : leaders.length === 2 ? `${leaders[0]} and ${leaders[1]}` : `${leaders.length} models`;
  return top >= levels ? `${who} reached the top` : `${who} got highest: level ${top} of ${levels}`;
}

/**
 * The climb as a chart a phone can read: every model is a tower in its own colour, as tall as the highest level it
 * passed without missing one below. A dashed block is a lucky pass higher up ("once"), which does not count.
 */
export function LadderSlide({ testId, testName, detail, results, contenders }: { testId: string; testName: string; detail: TestDetail | null; results: CaseResultLite[]; contenders: LadderContestant[] }) {
  const spec = ladderSpecOf(testId);
  const { rungs, levels } = ladderRungs(testId, detail);
  const climbers = buildClimbers(testId, results, contenders, levels).sort((a, b) => Number(a.baseline) - Number(b.baseline) || b.climb.height - a.climb.height || (b.climb.score ?? 0) - (a.climb.score ?? 0));
  const top = Math.max(0, ...climbers.filter((c) => !c.baseline).map((c) => c.climb.height));
  return (
    <div className="s-ladder">
      <div className="p-head">
        <h1 className="p-title">{ladderSlideHeadline(testId, results, contenders)}</h1>
        <div className="p-sub" title={spec ? `What grows: ${spec.grows}` : undefined}>
          <b>{testName}</b>
          <span className="mo-sub">{spec && passMarkText(spec.passMark)}</span>
        </div>
      </div>
      <div className="cl" style={{ ['--n' as string]: climbers.length, ['--lv' as string]: levels } as CSSProperties}>
        <ol className="cl-levels">
          {rungs
            .map((label, i) => ({ label, lv: i + 1 }))
            .reverse()
            .map(({ label, lv }) => (
              <li key={lv} className={cx(lv > top && 'above')}>
                <b className="tnum">{lv}</b>
                <span>{label}</span>
              </li>
            ))}
        </ol>
        {climbers.map((c, i) => (
          <div key={c.id} className={cx('cl-col', c.baseline && 'is-base')} style={{ ['--c' as string]: c.baseline ? 'var(--text-3)' : c.color, ['--ci' as string]: inkOn(c.baseline ? '' : c.color), ['--h' as string]: c.climb.height, ['--i' as string]: i } as CSSProperties}>
            {c.climb.onceSolved.map((lv) => (
              <i key={lv} className="cl-once" style={{ ['--at' as string]: lv } as CSSProperties} title={`Passed level ${lv} once`}>
                <span>once</span>
              </i>
            ))}
            <div className="cl-tower" role="img" aria-label={`${c.label}: level ${c.climb.height} of ${levels}`}>
              <b className="tnum">{c.climb.height}</b>
            </div>
          </div>
        ))}
        <span />
        {climbers.map((c) => (
          <div key={c.id} className={cx('cl-name', c.baseline && 'is-base')}>
            {c.baseline ? 'Random guessing' : c.label}
          </div>
        ))}
      </div>
    </div>
  );
}
