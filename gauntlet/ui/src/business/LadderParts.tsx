/**
 * Building blocks of the Business area: the areas × levels matrix, the full ladder of one area for one model or
 * 2–4 side by side, score-with-range bars, and the closed "What each level means" / "How objective is this?" notes.
 * Every number comes from GET /api/business-ladder (src/core/business-ladder.ts); nothing is typed in.
 */
import type { CSSProperties, ReactNode } from 'react';
import { ExplainIcon } from '../components/viz/ExplainIcon.tsx';
import { Link, pathOf } from '../router.tsx';
import { cx } from '../components/ui.tsx';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import { pairedWords } from '../../../src/core/paired.ts';
import type { BusinessLadderView, LadderLevel, LadderLevelResult, LadderModelView, LadderScenario, LadderScenarioResult, PairedResult } from './businessApi.ts';

export const pts = (x: number | null | undefined): string => (x === null || x === undefined ? '—' : String(Math.round(x * 100)));

/** A model's colour as a CSS variable. */
export const modelVar = (color: string | undefined): CSSProperties => ({ ['--mc' as string]: color ?? 'var(--accent)' }) as CSSProperties;

/** A 0–100 track with the pass line at 70, the 95% range as a band and the score as a dot. */
export function ScoreRange({ score, ci, color, pass = 70, label, compact }: { score: number | null; ci: [number, number] | null; color?: string; pass?: number; label?: ReactNode; compact?: boolean }) {
  if (score === null) return <span className="biz-score none">not run</span>;
  const lo = ci ? ci[0] * 100 : score * 100;
  const hi = ci ? ci[1] * 100 : score * 100;
  const passed = score * 100 >= pass;
  return (
    <span className={cx('biz-score', compact && 'compact', passed ? 'pass' : 'fail')} style={color ? modelVar(color) : undefined} title={`${pts(score)} out of 100 · 95% range ${Math.round(lo)}–${Math.round(hi)} · pass mark ${pass}`}>
      {label && <span className="lbl">{label}</span>}
      <span className="num">{pts(score)}</span>
      <span className="track" aria-hidden="true">
        <span className="band" style={{ left: `${lo}%`, width: `${Math.max(1, hi - lo)}%` }} />
        <span className="passline" style={{ left: `${pass}%` }} />
        <span className="dot" style={{ left: `${score * 100}%` }} />
      </span>
      <span className="rng">
        {Math.round(lo)}–{Math.round(hi)}
      </span>
    </span>
  );
}

/**
 * The picture of the whole area: business areas down the side, the five levels across, one cell per level a model
 * was tested on. A filled cell is a level it reached, in the model's own colour; the figure is its score there.
 * One model per row (each area's best, or the one picked), or two to four stacked in every cell.
 */
export function LevelMatrix({ view, modelsFor, showWho }: { view: BusinessLadderView; modelsFor: (scenarioId: string) => LadderModelView[]; showWho?: boolean }) {
  const def = view.definition;
  return (
    <div className="lm-wrap">
      <table className="lm">
        <caption className="sr-only">How far up the five levels each business area has been climbed, with the score at each level</caption>
        <thead>
          <tr>
            <th scope="col" className="area">
              Business area
            </th>
            {def.levels.map((l) => (
              <th key={l.level} scope="col" className="lv" title={`${l.what} ${l.check}`}>
                <b>{l.level}</b>
                <span className="nm">{l.name}</span>
                <span className="ck">{l.check}</span>
              </th>
            ))}
            <th scope="col" className="top">
              Reached
            </th>
          </tr>
        </thead>
        <tbody>
          {def.scenarios.map((s) => {
            const rows = modelsFor(s.id).map((m) => ({ m, r: m.scenarios.find((x) => x.id === s.id)! }));
            return (
              <tr key={s.id}>
                <th scope="row" className="area">
                  <Link to={`/business/tests?scenario=${s.id}`}>
                    <ExplainIcon name={s.icon} />
                    <span>{s.name}</span>
                  </Link>
                </th>
                {def.levels.map((l) => {
                  const refs = s.tests.filter((t) => t.level === l.level);
                  const built = refs.filter((t) => view.tests[t.id]?.exists).length;
                  if (!built)
                    return (
                      <td key={l.level}>
                        <span className="lm-cell none" title={refs.length ? 'Coming soon' : 'No test planned at this level yet'}>
                          <span aria-hidden="true">–</span>
                          <span className="sr-only">{refs.length ? 'Coming soon' : 'No test planned yet'}</span>
                        </span>
                      </td>
                    );
                  if (!rows.length)
                    return (
                      <td key={l.level}>
                        <span className="lm-cell" title={`${built} test${built === 1 ? '' : 's'} built, no results yet`}>
                          <span className="sr-only">No results yet</span>
                        </span>
                      </td>
                    );
                  return (
                    <td key={l.level}>
                      {rows.map(({ m, r }) => {
                        const lv = r.levels.find((x) => x.level === l.level)!;
                        const on = r.height >= l.level;
                        const words = `${m.label}, Level ${l.level}: ${lv.score === null ? 'not run' : `${pts(lv.score)} out of 100`}${on ? ', reached' : ', not reached'}${lv.borderline ? ' (borderline)' : ''} · ${built} test${built === 1 ? '' : 's'}`;
                        return (
                          <span key={m.id} className={cx('lm-cell', on && 'on')} style={modelVar(m.color)} title={words}>
                            <span aria-hidden="true">{pts(lv.score)}</span>
                            <span className="sr-only">{words}</span>
                          </span>
                        );
                      })}
                    </td>
                  );
                })}
                <td className="top">
                  {rows.length === 0 && <span className="muted">No results yet</span>}
                  {rows.map(({ m, r }) => (
                    <span key={m.id} className="lm-top">
                      {showWho && <ModelMonogram label={m.label} color={m.color} size="sm" title={m.label} />}
                      <span className="t">
                        <b>{r.height > 0 ? `Level ${r.height}` : 'None yet'}</b>
                        {showWho && rows.length === 1 && <span>{m.label}</span>}
                      </span>
                    </span>
                  ))}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

/** What each level hands over, in full: behind a click, because the matrix heading already names them. */
export function LevelsExplained({ view }: { view: BusinessLadderView }) {
  const def = view.definition;
  return (
    <details className="collapse">
      <summary>What each level means</summary>
      <div className="inner">
        <dl className="biz-levels">
          {def.levels.map((l) => (
            <div key={l.level}>
              <dt>
                <b>{l.level}</b> {l.name}
              </dt>
              <dd>
                {l.what} <span className="muted">{l.check}</span>
              </dd>
            </div>
          ))}
        </dl>
        <p className="muted">A model reaches a level when it scores at least {def.passMark} on every test at that level and on every level below it.</p>
      </div>
    </details>
  );
}

export function heightWords(r: LadderScenarioResult, levels: LadderLevel[]): { title: string; note: string | null } {
  const name = (n: number) => levels.find((l) => l.level === n)?.name ?? '';
  const title = r.height > 0 ? `Reached Level ${r.height} · ${name(r.height)}` : r.stoppedBecause === 'not-run' || r.stoppedBecause === 'partial' ? 'Not run yet' : 'Not yet at Level 1';
  let note: string | null = null;
  if (r.stoppedBecause === 'partial') note = `Level ${r.stoppedAt} is only partly run`;
  else if (r.stoppedBecause === 'not-run' && r.height > 0) note = `Level ${r.stoppedAt} not run yet`;
  else if (r.justShort) note = `Just short of Level ${r.stoppedAt} (within the noise of 70)`;
  else if (r.borderline) note = 'Borderline: its range dips under 70';
  else if (r.height > 0 && r.height >= r.topBuilt) note = r.topBuilt < 5 ? `Top of what is built (Level ${r.topBuilt})` : 'The top of the ladder';
  return { title, note };
}

function statusChip(l: LadderLevelResult): ReactNode {
  switch (l.status) {
    case 'coming-soon':
      return <span className="biz-chip soon">Coming soon</span>;
    case 'not-run':
      return <span className="biz-chip muted">Not run</span>;
    case 'partial':
      return <span className="biz-chip muted">Partly run</span>;
    case 'passed':
      return <span className={cx('biz-chip', l.borderline ? 'warn' : 'good')}>{l.borderline ? 'Passed · borderline' : 'Passed'}</span>;
    case 'failed':
      return <span className={cx('biz-chip', l.justShort ? 'warn' : 'bad')}>{l.justShort ? 'Just short' : 'Below 70'}</span>;
  }
}

function verdictClass(r: PairedResult | null): string {
  return !r ? 'none' : r.verdict === 'a-ahead' ? 'a' : r.verdict === 'b-ahead' ? 'b' : 'tie';
}

/**
 * One business scenario as a ladder (Level 5 at the top, Level 1 at the bottom) for one model, or 2–4 models
 * side by side. The reached height is highlighted; levels with no test yet say "coming soon".
 */
export function ScenarioLadder({ view, scenario, models, slide }: { view: BusinessLadderView; scenario: LadderScenario; models: LadderModelView[]; slide?: boolean }) {
  const results = models.map((m) => ({ m, r: m.scenarios.find((s) => s.id === scenario.id)! }));
  const single = models.length === 1;
  const pair = models.length === 2 ? view.comparisons.find((c) => (c.a === models[0]!.id && c.b === models[1]!.id) || (c.a === models[1]!.id && c.b === models[0]!.id)) : undefined;
  const builtLevels = new Set(scenario.tests.filter((t) => view.tests[t.id]?.exists).map((t) => t.level)).size;
  const label = (id: string) => models.find((m) => m.id === id)?.label ?? id;
  return (
    <section className={cx('biz-ladder', slide && 'slide', single ? 'one' : 'many')} style={single ? modelVar(models[0]!.color) : undefined} aria-label={`${scenario.name} ladder`}>
      <header className="biz-ladder-head">
        <ExplainIcon name={scenario.icon} />
        <h3>{scenario.name}</h3>
      </header>
      <div className="biz-heights">
        {results.map(({ m, r }) => {
          const w = heightWords(r, view.definition.levels);
          return (
            <div key={m.id} className="biz-height" style={modelVar(m.color)}>
              {!single && (
                <span className="who">
                  <ModelMonogram label={m.label} color={m.color} size="sm" />
                  {m.label}
                </span>
              )}
              <span className="h">
                <b>{r.height}</b>
                <span>/ 5</span>
              </span>
              <span className="w">
                {(single || slide || r.height === 0) && <b>{w.title}</b>}
                {w.note && <span>{w.note}</span>}
              </span>
            </div>
          );
        })}
      </div>
      <ol className="biz-rungs" reversed>
        {[5, 4, 3, 2, 1].map((lv) => {
          const level = view.definition.levels.find((l) => l.level === lv)!;
          const per = results.map(({ m, r }) => ({ m, r, l: r.levels.find((x) => x.level === lv)! }));
          const soon = per[0]!.l.status === 'coming-soon';
          const reachedBy = per.filter(({ r }) => r.height >= lv && !soon);
          const planned = scenario.tests.filter((t) => t.level === lv && !view.tests[t.id]?.exists);
          const cmp = pair?.scenarios.find((s) => s.scenarioId === scenario.id)?.levels.find((x) => x.level === lv)?.result ?? null;
          return (
            <li key={lv} className={cx('biz-rung', soon && 'soon', reachedBy.length > 0 && 'reached')}>
              <span className="rung-lv" aria-label={`Level ${lv}`}>
                {lv}
              </span>
              <div className="rung-body">
                <div className="rung-title">
                  <b title={level.what}>{level.name}</b>
                  {single && !soon ? statusChip(per[0]!.l) : null}
                  {soon && <span className="rung-soon">{planned.length ? `Coming soon: ${planned.map((t) => view.tests[t.id]?.name ?? t.id).join(', ')}` : 'No test planned yet'}</span>}
                  {pair && cmp && <span className={cx('biz-verdict', verdictClass(cmp))}>{pairedWords(cmp, label(pair.a), label(pair.b))}</span>}
                </div>
                {soon ? null : single ? (
                  <ul className="rung-tests">
                    {per[0]!.l.tests
                      .filter((t) => t.exists)
                      .map((t) => (
                        <li key={t.id}>
                          <Link to={pathOf('tests', t.id)} className="tname">
                            {view.tests[t.id]?.name ?? t.id}
                          </Link>
                          <ScoreRange score={t.score} ci={t.ci95} color={models[0]!.color} pass={view.definition.passMark} />
                        </li>
                      ))}
                    {planned.length > 0 && <li className="more">Also coming: {planned.map((t) => view.tests[t.id]?.name ?? t.id).join(', ')}</li>}
                  </ul>
                ) : (
                  <div className="rung-compare">
                    {per.map(({ m, l }) => (
                      <ScoreRange key={m.id} score={l.score} ci={l.ci95} color={m.color} pass={view.definition.passMark} label={m.label} compact />
                    ))}
                  </div>
                )}
              </div>
            </li>
          );
        })}
      </ol>
      {!single && !slide && view.comparisons.length > 0 && (models.length > 2 || builtLevels > 1) && (
        <footer className="biz-pairs">
          {view.comparisons
            .filter((c) => models.some((m) => m.id === c.a) && models.some((m) => m.id === c.b))
            .map((c) => {
              const r = c.scenarios.find((s) => s.scenarioId === scenario.id)?.overall ?? null;
              return (
                <p key={`${c.a}-${c.b}`}>
                  <span className="muted">{models.length > 2 ? `${label(c.a)} v ${label(c.b)}:` : 'Whole area:'}</span> <span className={cx('biz-verdict', verdictClass(r))}>{r ? pairedWords(r, label(c.a), label(c.b)) : 'No shared questions'}</span>
                </p>
              );
            })}
        </footer>
      )}
    </section>
  );
}

/** "How objective is this?": the same text on the Business home and the ladder page, behind a click. */
export function ObjectivityPanel() {
  const items: Array<[string, string]> = [
    ['Marked by code', 'Every Business test is checked against answers worked out by a solver. No AI judges, no opinions.'],
    ['Same for every model', 'Identical prompts, the same output limit and the same rules. Speed is shown, never scored.'],
    ['Hard to game', 'Fresh documents from fixed seeds, so nothing can be memorised. Guessing, hedging and copying the question score nothing.'],
    ['Honest about luck', 'Every score has a 95% range. A gap inside the noise is called a tie, never a win.'],
  ];
  return (
    <details className="collapse">
      <summary>How objective is this?</summary>
      <div className="inner">
        <dl className="biz-facts">
          {items.map(([t, d]) => (
            <div key={t}>
              <dt>{t}</dt>
              <dd>{d}</dd>
            </div>
          ))}
        </dl>
      </div>
    </details>
  );
}

export function DemoNote({ view }: { view: BusinessLadderView | null | undefined }) {
  if (!view?.demo) return null;
  return (
    <div className="biz-demo" role="note">
      <b>Demo data — not real results</b> The models and scores are invented to show the page. Run the Business tests to see your own.
    </div>
  );
}
