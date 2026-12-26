/**
 * Every job × every model: jobs down the side, models across (the ones ready for most jobs first), each square the
 * score with its verdict's icon. Squares a business can use are filled (green: ready, amber: with a human check);
 * the rest stay quiet, so the usable ones are what the eye finds. It is a real table, and on a phone it scrolls
 * inside its own box with the job names held in place.
 */
import { useMemo, type CSSProperties } from 'react';
import { Link } from '../../router.tsx';
import { cx } from '../../components/ui.tsx';
import { ExplainIcon } from '../../components/viz/ExplainIcon.tsx';
import { ModelMonogram } from '../../components/viz/ModelBadge.tsx';
import { SUITABILITY_LABEL, SUITABILITY_ORDER, type BusinessJobsView, type JobModelResult } from '../../../../src/core/business-jobs.ts';
import { SuitabilityIcon, pct } from './parts.tsx';

export function JobMatrix({ view }: { view: BusinessJobsView }) {
  const cell = (jobId: string, modelId: string): JobModelResult | undefined => view.results[jobId]?.find((r) => r.modelId === modelId);
  const models = useMemo(() => {
    const weight = (id: string) =>
      view.jobs.reduce((s, j) => {
        const r = cell(j.id, id);
        return s + (r ? (3 - SUITABILITY_ORDER.indexOf(r.verdict)) * 100 + (r.score ?? 0) : 0);
      }, 0);
    return view.models.slice().sort((a, b) => weight(b.id) - weight(a.id));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view]);
  return (
    <section className="card jm" aria-label="Every job and every model">
      <ul className="jm-key">
        {SUITABILITY_ORDER.map((v) => (
          <li key={v} className={`v-${v}`}>
            <span className="jm-cell" aria-hidden="true">
              <SuitabilityIcon verdict={v} />
            </span>
            {SUITABILITY_LABEL[v]}
          </li>
        ))}
      </ul>
      <div className="jm-scroll" tabIndex={0} role="region" aria-label="Every job and every model (scrolls sideways)">
        <table style={{ ['--n' as string]: Math.max(1, models.length) } as CSSProperties}>
          <caption className="sr-only">How suitable every model is for every business job, with its score</caption>
          <thead>
            <tr>
              <th scope="col" className="job">
                Job
              </th>
              {models.map((m) => (
                <th key={m.id} scope="col" title={m.vendor ? `${m.label} · ${m.vendor}` : m.label}>
                  <ModelMonogram label={m.label} color={m.color} size="sm" />
                  <span>{m.label}</span>
                </th>
              ))}
              {models.length === 0 && <th scope="col">Results</th>}
            </tr>
          </thead>
          <tbody>
            {view.jobs.map((j) => (
              <tr key={j.id}>
                <th scope="row" className="job">
                  <Link to={`/business/jobs?job=${j.id}`} title={j.what}>
                    <ExplainIcon name={j.icon} />
                    <b>{j.name}</b>
                  </Link>
                </th>
                {models.length === 0 && <td className="muted">Not tested yet</td>}
                {models.map((m) => {
                  const r = cell(j.id, m.id);
                  const v = r?.verdict ?? 'no-data';
                  const has = r?.score !== null && r?.score !== undefined;
                  const text = `${m.label} for “${j.name}”: ${SUITABILITY_LABEL[v]}${has ? `, ${pct(r!.score)} right` : ''}`;
                  return (
                    <td key={m.id}>
                      <Link to={`/business/jobs?job=${j.id}`} className={cx('jm-cell', `v-${v}`)} title={text} aria-label={text} tabIndex={-1}>
                        <SuitabilityIcon verdict={v} />
                        <span className="tnum">{has ? pct(r!.score) : '–'}</span>
                      </Link>
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
