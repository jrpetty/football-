/**
 * Business tests (#/business/tests): every Business test grouped by business area, easiest level first, each drawn
 * as its real paperwork with a worked example one click away. What the AI does and how it is marked (from the
 * test's hand-written explainer) sit behind "How it’s marked"; planned tests are named under their area.
 */
import { useEffect, type MouseEvent } from 'react';
import { useAsync } from '../hooks.ts';
import { Link, useRoute } from '../router.tsx';
import { useViewerCaption } from '../context.tsx';
import { ErrorState, LoadingPage, PageHead } from '../components/ui.tsx';
import { ExplainIcon } from '../components/viz/ExplainIcon.tsx';
import { businessApi } from './businessApi.ts';
import { DemoNote } from './LadderParts.tsx';
import { TestCard, type TopScore } from './TestCard.tsx';
import { runBusinessHref } from './BusinessHomePage.tsx';
import './business.css';
import { BusinessLaddersNote, LadderList } from '../components/leaderboard/LadderSuiteSoon.tsx';
import { LADDERS } from '../ladders.ts';
import { BUSINESS_LADDERS_SUITE_ID } from '../../../src/core/areas.ts';
import { api } from '../api.ts';
import { CaseCloseUpHost } from '../components/viz/CaseCloseUpLauncher.tsx';

const ladders = LADDERS.tests.filter((t) => t.area === 'business').map((t) => t.id);

export default function BusinessTestsPage() {
  const state = useAsync(() => businessApi.ladder(), []);
  // Which Business tests are prompt tests (their cases open in the close-up as "See an example").
  const kinds = useAsync(() => api.tests().then((ts) => new Map(ts.map((t) => [t.id, t]))), []);
  const view = state.data;
  const { query } = useRoute();
  const jump = query.get('scenario');
  useViewerCaption('Every Business test, by business area and level: what the AI has to do and exactly how it is marked.', 'Marked by machine against computed answers · no AI judges');
  // Scroll to a scenario when opened as #/business/tests?scenario=finance.
  useEffect(() => {
    if (view && jump) document.getElementById(`biz-${jump}`)?.scrollIntoView({ block: 'start' });
  }, [view, jump]);

  if (state.loading && !view) return <LoadingPage />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  if (!view) return null;
  const def = view.definition;
  /** The best mean score any model has on a test so far. */
  const topOf = (sid: string, testId: string): TopScore | null => {
    let top: TopScore | null = null;
    for (const m of view.models) {
      const x = m.scenarios.find((q) => q.id === sid)?.levels.flatMap((l) => l.tests).find((t) => t.id === testId);
      if (x && x.score !== null && (!top || x.score > top.score)) top = { label: m.label, color: m.color, score: x.score };
    }
    return top;
  };
  const jumpTo = (id: string) => (e: MouseEvent) => {
    e.preventDefault();
    document.getElementById(`biz-${id}`)?.scrollIntoView({ block: 'start' });
  };
  return (
    <div className="page biz-page biz-tests" data-area="business">
      <PageHead
        title="Business tests"
        sub="Real company jobs, easiest first. Open one to see the paperwork and a model’s answer."
        actions={
          <Link to={runBusinessHref(view)} className="btn biz-cta no-broadcast">
            Run the Business tests
          </Link>
        }
      />
      <DemoNote view={view} />
      <nav className="biz-jump no-broadcast" aria-label="Business areas">
        {def.scenarios.map((s) => (
          <a key={s.id} href={`#/business/tests?scenario=${s.id}`} onClick={jumpTo(s.id)}>
            <ExplainIcon name={s.icon} />
            {s.name}
          </a>
        ))}
        <a href="#/business/tests?scenario=ladders" onClick={jumpTo('ladders')}>
          <ExplainIcon name="ladder" />
          Difficulty ladders
        </a>
      </nav>
      {def.scenarios.map((s) => {
        const built = s.tests.filter((t) => view.tests[t.id]?.exists).sort((a, b) => a.level - b.level);
        const planned = s.tests.filter((t) => !view.tests[t.id]?.exists);
        const empty = def.levels.filter((l) => !s.tests.some((t) => t.level === l.level));
        return (
          <section key={s.id} id={`biz-${s.id}`} className="biz-section biz-scn" aria-labelledby={`h-${s.id}`}>
            <div className="biz-section-head">
              <h2 id={`h-${s.id}`}>{s.name}</h2>
              <p>{s.summary}</p>
            </div>
            <div className="bt-grid">
              {built.map((t) => {
                const info = view.tests[t.id]!;
                const lv = def.levels.find((l) => l.level === t.level)!;
                return (
                  <TestCard
                    key={t.id}
                    id={t.id}
                    name={info.name}
                    hook={info.hook}
                    tag={
                      <span title={`${lv.what} ${lv.check}`}>
                        Level {lv.level} · {lv.name}
                      </span>
                    }
                    cases={info.cases ?? 0}
                    kind={kinds.data?.get(t.id)?.kind === 'program' ? (t.level === 5 ? 'week' : 'agent') : 'prompt'}
                    top={topOf(s.id, t.id)}
                    how={
                      <>
                        <p>{info.whatItTests}</p>
                        <ul>
                          {(info.howScored ?? []).map((h) => (
                            <li key={h}>{h}</li>
                          ))}
                        </ul>
                      </>
                    }
                  />
                );
              })}
            </div>
            {(planned.length > 0 || empty.length > 0) && (
              <p className="biz-hint">
                {planned.length > 0 && `Coming soon: ${planned.map((t) => `${view.tests[t.id]?.name ?? t.id} (Level ${t.level})`).join(', ')}. `}
                {empty.length > 0 && `No test planned yet at ${empty.map((l) => `Level ${l.level}, ${l.name}`).join(' or ')}.`}
              </p>
            )}
          </section>
        );
      })}
      <section id="biz-ladders" className="biz-section biz-scn" aria-labelledby="h-ladders">
        <div className="biz-section-head row">
          <div>
            <h2 id="h-ladders">Difficulty ladders</h2>
            <p>{ladders.length} of these jobs, each in ten sizes from a handful of items to the full pile. A size is passed at 90% of its marks. They are separate from the five levels above.</p>
          </div>
          <Link to={`/business/results?suite=${BUSINESS_LADDERS_SUITE_ID}`} className="btn no-broadcast">
            See the heights
          </Link>
        </div>
        <details className="collapse biz-dladders">
          <summary>The {ladders.length} ladders, and what the blind test found</summary>
          <div className="inner">
            <BusinessLaddersNote />
            <LadderList ids={ladders} />
          </div>
        </details>
      </section>
      <CaseCloseUpHost />
    </div>
  );
}
