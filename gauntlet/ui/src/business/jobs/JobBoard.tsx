/**
 * The first thing on the Business home: every job with the best model for it today, how often that model is right
 * and whether it can be trusted (GET /api/business-jobs), beside the real paperwork of the job under the pointer.
 */
import { useEffect, useMemo, useState } from 'react';
import { useAsync } from '../../hooks.ts';
import { Link } from '../../router.tsx';
import { ErrorState, SkeletonRows, cx } from '../../components/ui.tsx';
import { ExplainIcon } from '../../components/viz/ExplainIcon.tsx';
import { ModelMonogram } from '../../components/viz/ModelBadge.tsx';
import { SUITABILITY_LABEL, type BusinessJob, type BusinessJobsView } from '../../../../src/core/business-jobs.ts';
import { businessApi } from '../businessApi.ts';
import { docVisualFor } from '../docs/docVisuals.ts';
import { PaperThumb, useOpenExample } from '../PaperThumb.tsx';
import { SuitabilityBadge, modelStyle, pct } from './parts.tsx';
import './jobs.css';

/** The test whose documents stand for a job: its first ordinary test that is drawn as paperwork. */
export function paperTestOf(job: BusinessJob, view: BusinessJobsView): string | null {
  const drawn = job.tests.filter((t) => view.tests[t]?.kind === 'prompt' && docVisualFor(t));
  return drawn.find((t) => !t.endsWith('-ladder')) ?? drawn[0] ?? null;
}

const FIRST_SHOWN = 'supplier-invoices';

export function JobBoard() {
  const state = useAsync(() => businessApi.jobs(), []);
  const view = state.data;
  const openExample = useOpenExample();
  const [hover, setHover] = useState<string | null>(null);
  const [shownId, setShownId] = useState(FIRST_SHOWN);
  // A short pause before the picture changes, so sweeping the pointer down the list does not flicker.
  useEffect(() => {
    if (!hover) return;
    const t = setTimeout(() => setShownId(hover), 140);
    return () => clearTimeout(t);
  }, [hover]);
  const shown = useMemo(() => view?.jobs.find((j) => j.id === shownId) ?? view?.jobs[0] ?? null, [view, shownId]);
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  const paper = view && shown ? paperTestOf(shown, view) : null;
  return (
    <section className="card jb" aria-labelledby="jb-h">
      <div className="jb-main">
        <header className="jb-head">
          <h2 id="jb-h">Best model for each job</h2>
          <Link to="/business/jobs" className="btn sm">
            Every model, every job
          </Link>
        </header>
        {!view ? (
          <SkeletonRows rows={13} h={40} />
        ) : (
          <ul className="jb-rows">
            {view.jobs.map((j) => {
              const r = (view.results[j.id] ?? []).find((x) => x.verdict !== 'no-data') ?? null;
              const m = r ? view.models.find((x) => x.id === r.modelId) : undefined;
              return (
                <li key={j.id}>
                  <Link to={`/business/jobs?job=${j.id}`} className={cx('jb-row', shown?.id === j.id && 'on')} style={modelStyle(m)} onMouseEnter={() => setHover(j.id)} onFocus={() => setHover(j.id)} title={j.what}>
                    <ExplainIcon name={j.icon} />
                    <span className="job">{j.name}</span>
                    {r && m ? (
                      <>
                        <span className="who">
                          <ModelMonogram label={m.label} color={m.color} size="sm" />
                          <span>{m.label}</span>
                        </span>
                        <span className="track" aria-hidden="true">
                          <i style={{ width: `${(r.score ?? 0) * 100}%` }} />
                        </span>
                        <span className="score tnum">{pct(r.score)}</span>
                        <SuitabilityBadge verdict={r.verdict} size="sm" short />
                      </>
                    ) : (
                      <span className="who none">{SUITABILITY_LABEL['no-data']}</span>
                    )}
                  </Link>
                </li>
              );
            })}
          </ul>
        )}
      </div>
      {view && shown && paper && (
        <aside className="jb-paper" aria-label={`The paperwork for ${shown.name}`}>
          <PaperThumb key={paper} testId={paper} />
          <div className="cap">
            <b>{view.tests[paper]?.name}</b>
            <p>{shown.what}</p>
            <button type="button" className="btn sm" onClick={() => openExample(paper)}>
              See an example
            </button>
          </div>
        </aside>
      )}
    </section>
  );
}
