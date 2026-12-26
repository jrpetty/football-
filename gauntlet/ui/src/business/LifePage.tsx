/**
 * Everyday Life (#/life): the personal-admin tests (`life.*`), kept apart from the benchmark with their own
 * results. Who is best at it so far, then every test drawn as its real question with an example one click away.
 */
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, href } from '../router.tsx';
import { useViewerCaption } from '../context.tsx';
import { DemoBanner, Empty, ErrorState, LoadingPage, PageHead } from '../components/ui.tsx';
import { MOCK } from '../api.ts';
import { AreaIcon } from '../simple/icons.tsx';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import { CaseCloseUpHost } from '../components/viz/CaseCloseUpLauncher.tsx';
import { LIFE_SUITE_ID, areaInfo, areaOfTest } from '../../../src/core/areas.ts';
import type { TestSummary } from '../types.ts';
import { isBaseline } from './docs/caseExamples.ts';
import { modelVar } from './LadderParts.tsx';
import { MarkingFor } from '../components/ExplainerCard.tsx';
import { TestCard, type TopScore } from './TestCard.tsx';
import './business.css';

export default function LifePage() {
  const state = useAsync<TestSummary[]>(() => api.tests(), []);
  // The page stands without results, so a failed leaderboard only leaves the scores out.
  const board = useAsync(() => api.leaderboard(LIFE_SUITE_ID).catch(() => null), []);
  const info = areaInfo('life');
  useViewerCaption('Everyday Life: the personal admin people ask an AI for help with, checked against exact answers.', 'Separate from the Gauntlet Index');
  if (state.loading && !state.data) return <LoadingPage />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  const tests = (state.data ?? []).filter((t) => areaOfTest(t) === 'life');
  const rows = (board.data?.rows ?? []).filter((r) => !isBaseline(r.contestantId) && r.index !== null && r.coverage > 0.999);
  const topOf = (id: string): TopScore | null => {
    let top: TopScore | null = null;
    for (const r of rows) {
      const s = r.tests[id]?.score;
      if (typeof s === 'number' && (!top || s > top.score)) top = { label: r.label, color: r.color, score: s };
    }
    return top;
  };
  return (
    <div className="page biz-page life-page" data-area="life">
      <PageHead
        title="Everyday Life"
        sub={info.blurb}
        actions={
          tests.length > 0 && (
            <Link to={href('/run/new', { tests: tests.map((t) => t.id).join(',') })} className="btn life-cta no-broadcast">
              Run the Everyday Life tests
            </Link>
          )
        }
      />
      <DemoBanner show={MOCK && tests.length > 0}>The models and scores are invented to show the page. Run the Everyday Life tests to see your own.</DemoBanner>
      {tests.length === 0 ? (
        <Empty icon={<AreaIcon.Life />} title="Everyday Life tests are on their way">
          Trip planning on a budget, splitting bills fairly, picking the cheapest tariff and more. They will appear here as soon as they are in the test library.
        </Empty>
      ) : (
        <>
          {rows.length > 0 ? (
            <section className="card life-board" aria-labelledby="life-h">
              <header className="biz-card-head">
                <h2 id="life-h">Scores so far</h2>
                <Link to={href('/leaderboard', { suite: LIFE_SUITE_ID })} className="btn sm">
                  Everyday Life results
                </Link>
              </header>
              <ol>
                {rows.slice(0, 6).map((r) => (
                  <li key={r.contestantId} style={modelVar(r.color)}>
                    <span className="who">
                      <ModelMonogram label={r.label} color={r.color} size="sm" />
                      <span>{r.label}</span>
                    </span>
                    <span className="track" aria-hidden="true">
                      <i style={{ width: `${r.index}%` }} />
                    </span>
                    <b className="tnum">{r.index!.toFixed(1)}</b>
                  </li>
                ))}
              </ol>
            </section>
          ) : (
            !board.loading && (
              <p className="biz-hint">
                No model has finished every Everyday Life test yet. <Link to={href('/leaderboard', { suite: LIFE_SUITE_ID })}>Everyday Life results</Link>
              </p>
            )
          )}
          <div className="bt-grid">
            {tests.map((t) => (
              <TestCard key={t.id} id={t.id} name={t.name} hook={t.hook} cases={t.caseCount} kind={t.kind === 'program' ? 'agent' : 'prompt'} top={topOf(t.id)} how={<><p>{t.description}</p><MarkingFor testId={t.id} /></>} />
            ))}
          </div>
        </>
      )}
      <CaseCloseUpHost />
    </div>
  );
}
