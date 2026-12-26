/**
 * Business home (#/business): which model suits which job, then how far up the five-level ladder AI has climbed in
 * each business area, and a call to run the Business tests with the Cost Planner's estimate.
 */
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, href } from '../router.tsx';
import { useViewerCaption } from '../context.tsx';
import { ErrorState, LoadingPage, PageHead, Skeleton } from '../components/ui.tsx';
import { CaseCloseUpHost } from '../components/viz/CaseCloseUpLauncher.tsx';
import { money } from '../money.ts';
import { BUSINESS_SUITE_ID } from '../../../src/core/areas.ts';
import { ladderTestIds } from '../../../src/core/business-ladder.ts';
import { businessApi, type BusinessLadderView, type LadderModelView } from './businessApi.ts';
import { DemoNote, LevelMatrix, LevelsExplained, ObjectivityPanel } from './LadderParts.tsx';
import { JobBoard } from './jobs/JobBoard.tsx';
import './business.css';

/** The built Business tests (ids). */
export function builtBusinessTests(view: BusinessLadderView): string[] {
  return ladderTestIds(view.definition).filter((id) => view.tests[id]?.exists);
}

/** New Run, preset to the Business suite when it exists, otherwise to the built Business tests. */
export function runBusinessHref(view: BusinessLadderView | null | undefined): string {
  if (!view || view.suiteId === BUSINESS_SUITE_ID) return `/run/new?suite=${BUSINESS_SUITE_ID}`;
  return `/run/new?tests=${builtBusinessTests(view).join(',')}`;
}

/** The model that climbed highest in one area (ties: the better scores on the way up). */
export function bestIn(view: BusinessLadderView, scenarioId: string): LadderModelView | null {
  let top: { m: LadderModelView; key: number } | null = null;
  for (const m of view.models) {
    const s = m.scenarios.find((x) => x.id === scenarioId);
    if (!s || !s.height) continue;
    const key = s.height * 100 + s.levels.reduce((a, l) => a + (l.score ?? 0), 0);
    if (!top || key > top.key) top = { m, key };
  }
  return top?.m ?? null;
}

export default function BusinessHomePage() {
  const state = useAsync(() => businessApi.ladder(), []);
  const view = state.data;
  const estimate = useAsync(async () => {
    if (!view) return null;
    const cs = (await api.contestants()).filter((c) => c.enabled && c.providerType !== 'manual' && c.providerType !== 'mock');
    if (!cs.length) return null;
    const req = view.suiteId === BUSINESS_SUITE_ID ? { suiteId: BUSINESS_SUITE_ID } : { testIds: builtBusinessTests(view) };
    const est = await api.estimate({ ...req, contestantIds: cs.map((c) => c.id), repeats: 1 }).catch(() => null);
    return est && est.jobs > 0 ? { usd: est.estCostUsd, models: cs.length } : null;
  }, [view]);

  useViewerCaption('Gauntlet Business: the jobs companies really hand to AI, from reading one invoice to running a whole department, on a five-level ladder.', 'Every Business test is machine-checked against computed answers · never part of the Gauntlet Index');

  if (state.loading && !view) return <LoadingPage />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  if (!view) return null;
  const ids = ladderTestIds(view.definition);
  const built = ids.filter((id) => view.tests[id]?.exists).length;

  return (
    <div className="page biz-page biz-home" data-area="business">
      <PageHead
        title="AI at work"
        sub="Which model to trust with which job, tested on realistic company paperwork."
        actions={
          <div className="biz-run no-broadcast">
            <Link to={runBusinessHref(view)} className="btn biz-cta">
              Run the Business tests
            </Link>
            <span className="est">
              {estimate.loading ? (
                <Skeleton w={150} h={12} />
              ) : estimate.data ? (
                `about ${money(estimate.data.usd)} for ${estimate.data.models} model${estimate.data.models === 1 ? '' : 's'}`
              ) : (
                <Link to={href('/costs', view.suiteId === BUSINESS_SUITE_ID ? { suite: BUSINESS_SUITE_ID } : undefined)}>Price a run first</Link>
              )}
            </span>
          </div>
        }
      />
      <DemoNote view={view} />
      <JobBoard />

      <section className="card" aria-labelledby="bh-ladder">
        <header className="biz-card-head">
          <div>
            <h2 id="bh-ladder">How far AI has climbed</h2>
            <p>Each step hands the AI more of the job. A filled step is one the area’s best model passed.</p>
          </div>
          <Link to="/business/ladder" className="btn sm">
            Business Ladder
          </Link>
        </header>
        <LevelMatrix
          view={view}
          showWho
          modelsFor={(id) => {
            const m = bestIn(view, id);
            return m ? [m] : [];
          }}
        />
      </section>

      <div className="biz-notes">
        <LevelsExplained view={view} />
        <ObjectivityPanel />
      </div>
      <p className="biz-apart">
        {built} tests in {view.definition.scenarios.length} business areas{ids.length > built ? `, ${ids.length - built} more coming soon` : ''}. Business has its own leaderboard and never feeds the Gauntlet Index. <Link to="/business/results">Business results</Link> <Link to="/leaderboard">Benchmark leaderboard</Link>
      </p>
      <CaseCloseUpHost />
    </div>
  );
}
