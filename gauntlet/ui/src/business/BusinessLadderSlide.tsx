/**
 * Presenter slide "How far up the ladder?" for a run that includes Business Ladder tests: the six business
 * scenarios as ladders for the run's top two models, computed from the run's own recorded results
 * with the same rules as the Business Ladder page (src/core/business-ladder.ts).
 */
import definitionJson from '../../../config/business-ladder.json';
import { buildBusinessLadderView, ladderTestIds, type BusinessLadderView, type LadderDefinition, type ModelClusters } from '../../../src/core/business-ladder.ts';
import type { CaseResultLite } from '../types.ts';
import { cx } from '../components/ui.tsx';

const definition = definitionJson as unknown as LadderDefinition;
const BUILT = new Set(definition.scenarios.flatMap((s) => s.tests.filter((t) => !t.planned).map((t) => t.id)));

export interface SlideContender {
  id: string;
  label: string;
  color: string;
  baseline: boolean;
}

/** True when the run recorded a score on any built Business Ladder test. */
export function runHasBusinessLadder(results: readonly CaseResultLite[]): boolean {
  return results.some((r) => BUILT.has(r.testId) && typeof r.score === 'number');
}

export function businessLadderFromRun(results: readonly CaseResultLite[], contenders: readonly SlideContender[], names: Record<string, string>, max = 2): BusinessLadderView {
  const clusters = new Map<string, ModelClusters>();
  for (const r of results) {
    if (!BUILT.has(r.testId) || typeof r.score !== 'number' || r.status === 'error' || r.status === 'cancelled' || r.reassignedTo) continue;
    const m = clusters.get(r.contestantId) ?? {};
    const t = (m[r.testId] ??= {});
    t[r.caseId] = [...(t[r.caseId] ?? []), r.score];
    clusters.set(r.contestantId, m);
  }
  const tests = Object.fromEntries(ladderTestIds(definition).map((id) => [id, { name: names[id] ?? id, exists: BUILT.has(id) }]));
  const all = contenders.filter((c) => !c.baseline && clusters.has(c.id)).map((c) => ({ id: c.id, label: c.label, color: c.color, clusters: clusters.get(c.id)! }));
  const view = buildBusinessLadderView({ definition, suiteId: 'run', tests, models: all });
  const rank = (id: string) => {
    const m = view.models.find((x) => x.id === id)!;
    return m.scenarios.reduce((s, x) => s + x.height * 10 + (x.levels[0]?.score ?? 0), 0);
  };
  const top = all.slice().sort((a, b) => rank(b.id) - rank(a.id)).slice(0, max);
  return buildBusinessLadderView({ definition, suiteId: 'run', tests, models: top, compare: top.length > 1 ? top.map((m) => m.id) : [] });
}

export function businessLadderHeadline(view: BusinessLadderView): string {
  if (!view.models.length) return 'Nobody has climbed yet';
  const total = (i: number) => view.models[i]!.scenarios.reduce((s, x) => s + x.height, 0);
  const best = view.models[0]!;
  const areas = best.scenarios.filter((s) => s.height > 0).length;
  if (total(0) === 0) return 'No model reached Level 1 yet';
  return `${best.label} reached Level 1 or higher in ${areas} of ${view.definition.scenarios.length} business areas`;
}

export function BusinessLadderSlide({ results, contenders, names }: { results: readonly CaseResultLite[]; contenders: readonly SlideContender[]; names: Record<string, string> }) {
  const view = businessLadderFromRun(results, contenders, names);
  const levels = Math.max(5, ...view.models.flatMap((m) => m.scenarios.flatMap((s) => s.levels.map((l) => l.level))));
  return (
    <div className="s-bizladder">
      <div className="p-head">
        <h1 className="p-title">{businessLadderHeadline(view)}</h1>
      </div>
      <div className="bl-table" style={{ ['--n' as string]: Math.max(1, view.models.length) }}>
        <div className="bl-row bl-head">
          <span />
          {view.models.map((m) => (
            <span key={m.id} className="bl-model" style={{ ['--c' as string]: m.color }}>
              <i aria-hidden="true" />
              {m.label}
            </span>
          ))}
        </div>
        {view.definition.scenarios.map((s) => (
          <div key={s.id} className="bl-row">
            <span className="bl-area">{s.name}</span>
            {view.models.map((m) => {
              const r = m.scenarios.find((x) => x.id === s.id);
              return (
                <span key={m.id} className="bl-cell" style={{ ['--c' as string]: m.color }} role="img" aria-label={`${m.label}: level ${r?.height ?? 0} of ${levels}`}>
                  <span className="bl-steps">
                    {Array.from({ length: levels }, (_, i) => {
                      const st = r?.levels.find((l) => l.level === i + 1)?.status;
                      return <i key={i} className={cx(i < (r?.height ?? 0) && 'on', st === 'coming-soon' && 'soon')} />;
                    })}
                  </span>
                  <b className="tnum">{r?.height ?? 0}</b>
                </span>
              );
            })}
          </div>
        ))}
      </div>
    </div>
  );
}
