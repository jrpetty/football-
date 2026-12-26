/**
 * The Business Ladder (#/business/ladder): for one model, or 2–4 side by side, the whole ladder in one picture
 * (areas × levels), then each business area as its own ladder from Level 1 (bottom) to Level 5 (top) with every
 * test's score and 95% range, "coming soon" levels, and (for two or more models) paired comparisons in plain words.
 */
import { useMemo } from 'react';
import { useAsync } from '../hooks.ts';
import { Link, setQuery, useRoute } from '../router.tsx';
import { useViewerCaption } from '../context.tsx';
import { Empty, ErrorState, LoadingPage, PageHead, cx } from '../components/ui.tsx';
import { AreaIcon } from '../simple/icons.tsx';
import { businessApi } from './businessApi.ts';
import { DemoNote, LevelMatrix, LevelsExplained, ObjectivityPanel, ScenarioLadder, modelVar } from './LadderParts.tsx';
import { runBusinessHref } from './BusinessHomePage.tsx';
import './business.css';

export default function BusinessLadderPage() {
  const { query } = useRoute();
  const picked = useMemo(() => (query.get('models') ?? '').split(',').filter(Boolean).slice(0, 4), [query]);
  const state = useAsync(() => businessApi.ladder(picked.length > 1 ? picked : []), [picked.join(',')]);
  const view = state.data;
  const models = view?.models ?? [];
  // Rank by total height, then by mean level-1 score, so the default pick is the strongest climber.
  const ranked = useMemo(
    () =>
      models.slice().sort((a, b) => {
        const h = (m: typeof a) => m.scenarios.reduce((s, x) => s + x.height, 0);
        const l1 = (m: typeof a) => m.scenarios.reduce((s, x) => s + (x.levels[0]?.score ?? 0), 0);
        return h(b) - h(a) || l1(b) - l1(a);
      }),
    [models],
  );
  const selected = picked.filter((id) => models.some((m) => m.id === id));
  const shown = (selected.length ? selected : ranked[0] ? [ranked[0].id] : []).map((id) => models.find((m) => m.id === id)!);
  const toggle = (id: string) => {
    const cur = shown.map((m) => m.id);
    const next = cur.includes(id) ? cur.filter((x) => x !== id) : [...cur, id].slice(-4);
    setQuery({ models: next.join(',') || null });
  };

  useViewerCaption(
    shown.length > 1 ? 'Side by side on the Business Ladder: how far each model climbs in each business area. “Tied” means the gap is within the noise.' : 'The Business Ladder: how far up five levels of real company work a model can go, in six business areas.',
    'A level is reached when every test at it, and every level below, scores at least 70 · ranges are 95%',
  );

  if (state.loading && !view) return <LoadingPage />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  if (!view) return null;
  const def = view.definition;
  const single = shown.length === 1 ? shown[0]! : null;
  const reached = single ? single.scenarios.filter((s) => s.height > 0).length : 0;

  return (
    <div className="page biz-page biz-ladder-page" data-area="business">
      <PageHead
        title={def.title}
        sub={def.tagline}
        actions={
          <Link to={runBusinessHref(view)} className="btn biz-cta no-broadcast">
            Run the Business tests
          </Link>
        }
      />
      <DemoNote view={view} />

      {models.length === 0 ? (
        <Empty
          icon={<AreaIcon.Business />}
          title="No Business results yet"
          actions={
            <Link to={runBusinessHref(view)} className="btn biz-cta">
              Run the Business tests
            </Link>
          }
        >
          Run the Business tests with a few models and their ladders appear here.
        </Empty>
      ) : (
        <>
          <section className="card" aria-label="The whole ladder">
            <div className="biz-picker" role="group" aria-label="Models to show (pick up to four)">
              {ranked.map((m) => {
                const on = shown.some((x) => x.id === m.id);
                return (
                  <button key={m.id} type="button" className={cx('biz-model', on && 'on')} aria-pressed={on} onClick={() => toggle(m.id)} style={modelVar(m.color)} title={`Results for ${m.coverage.run} of ${m.coverage.built} Business tests`}>
                    <i />
                    {m.label}
                    {m.coverage.run < m.coverage.built && (
                      <span className="cov tnum">
                        {m.coverage.run}/{m.coverage.built} tests
                      </span>
                    )}
                  </button>
                );
              })}
              <span className="hint">Pick up to four to compare</span>
            </div>
            <LevelMatrix view={view} modelsFor={() => shown} showWho={shown.length > 1} />
          </section>

          <section className="biz-section" aria-labelledby="bl-detail">
            <div className="biz-section-head">
              <h2 id="bl-detail">Test by test</h2>
              {single ? (
                <p>
                  {single.label} reached at least Level 1 in {reached} of {def.scenarios.length} areas. The line on each bar is the pass mark, {def.passMark}; the shading is the 95% range.
                </p>
              ) : (
                <p>Compared on the same questions. “Ahead” means the whole 95% range of the gap is on one side of zero; anything less is a tie.</p>
              )}
            </div>
            <div className={cx('biz-grid', shown.length > 2 && 'wide')}>
              {def.scenarios.map((s) => (
                <ScenarioLadder key={s.id} view={view} scenario={s} models={shown} />
              ))}
            </div>
          </section>
        </>
      )}

      <div className="biz-notes">
        <LevelsExplained view={view} />
        <ObjectivityPanel />
      </div>
    </div>
  );
}
