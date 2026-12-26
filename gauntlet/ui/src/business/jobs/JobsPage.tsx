/**
 * "Which model for this job?" (#/business/jobs): for business owners. The first page is every job × every model.
 * Pick a job ("Check supplier invoices before paying") and see every model ranked with a plain verdict (Ready, with
 * spot checks / Use with a human check / Not ready / Not enough data), how often it is right, its most common slip,
 * what a task costs and how long it takes; open a real case it did, or compare two models on the same case.
 *
 * Every figure comes from GET /api/business-jobs (src/core/business-jobs.ts: the published rule, the cluster
 * bootstrap, the scorer's own marks). Query: ?job=<id>, &compare=<a>,<b>.
 */
import { useEffect, useMemo, useState } from 'react';
import { useAsync } from '../../hooks.ts';
import { Link, setQuery, useRoute } from '../../router.tsx';
import { useViewerCaption } from '../../context.tsx';
import { ErrorState, LoadingPage, PageHead, Seg, cx } from '../../components/ui.tsx';
import { CaseCloseUpHost } from '../../components/viz/CaseCloseUpLauncher.tsx';
import { ModelMonogram } from '../../components/viz/ModelBadge.tsx';
import { businessApi } from '../businessApi.ts';
import { ruleInWords, tasksPerJob, type BusinessJob, type BusinessJobsView, type JobModelResult } from '../../../../src/core/business-jobs.ts';
import { Caveat, JobDemoNote, ScoreBar, SuitabilityBadge, costWords, modelStyle, secondsWords } from './parts.tsx';
import { JobCaseDialog } from './JobCase.tsx';
import { JobCompare } from './JobCompare.tsx';
import { JobMatrix } from './JobMatrix.tsx';
import { paperTestOf } from './JobBoard.tsx';
import { PaperThumb, useOpenExample } from '../PaperThumb.tsx';
import '../business.css';
import './jobs.css';

export default function JobsPage() {
  const route = useRoute();
  const openExample = useOpenExample();
  const state = useAsync(() => businessApi.jobs(), []);
  const view = state.data;
  const jobId = route.query.get('job');
  const job = view?.jobs.find((j) => j.id === jobId) ?? null;
  const compare = route.query.get('compare');

  useViewerCaption(
    job ? `Which AI model can ${job.name.toLowerCase()}? Every model ranked on Gauntlet’s tests for this job.` : 'Which AI model for this job? Pick a job your business does and see which models are ready for it.',
    'Marked by code against worked-out answers · never by AI judges',
  );
  useEffect(() => {
    if (job) window.scrollTo({ top: 0 });
  }, [job?.id]);

  if (state.loading && !view) return <LoadingPage />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  if (!view) return null;

  if (!job)
    return (
      <div className="page biz-page bj-page" data-area="business">
        <PageHead title="Which model for this job?" sub="Find your job, then look along the row for green." />
        <JobDemoNote view={view} />
        <JobMatrix view={view} />
        <Caveat view={view} />
        <HowWeDecide view={view} />
        <Elsewhere />
      </div>
    );

  const paper = paperTestOf(job, view);
  return (
    <div className="page biz-page bj-page" data-area="business">
      <header className="bj-top">
        <div>
          <nav className="bj-crumb no-broadcast" aria-label="Back">
            <Link to="/business/jobs">
              <span aria-hidden="true">←</span> All jobs
            </Link>
          </nav>
          <h1>{job.name}</h1>
          <p className="lede">{job.what}</p>
          <Caveat view={view} job={job} />
        </div>
        {paper && (
          <button type="button" className="bj-top-paper" onClick={() => openExample(paper)} aria-label={`See an example: ${view.tests[paper]?.name}`} title="See an example">
            <PaperThumb key={paper} testId={paper} />
          </button>
        )}
      </header>
      <JobDemoNote view={view} />
      <Seg
        label="How to show this job"
        value={compare ? 'compare' : 'rank'}
        options={[
          { value: 'rank', label: 'Every model, ranked' },
          { value: 'compare', label: 'Compare two models on this job' },
        ]}
        onChange={(v) => {
          if (v === 'rank') return setQuery({ compare: null });
          const two = (view.results[job.id] ?? []).filter((r) => r.answers > 0).slice(0, 2).map((r) => r.modelId);
          setQuery({ compare: two.length === 2 ? two.join(',') : 'pick' });
        }}
      />
      {compare ? <JobCompare view={view} job={job} pair={compare} /> : <RankedList view={view} job={job} />}
      <TestsBehind view={view} job={job} />
      <HowWeDecide view={view} />
      <Elsewhere />
      <CaseCloseUpHost />
    </div>
  );
}

function Elsewhere() {
  return (
    <p className="biz-apart">
      Built from the Business tests. <Link to="/business/tests">See every test</Link> <Link to="/business/results">Business results</Link> <Link to="/business/ladder">Business Ladder</Link>
    </p>
  );
}

// ───────────────────────────── one job, ranked ─────────────────────────────

function RankedList({ view, job }: { view: BusinessJobsView; job: BusinessJob }) {
  const rows = view.results[job.id] ?? [];
  const [open, setOpen] = useState<JobModelResult | null>(null);
  const ready = rows.filter((r) => r.verdict === 'ready').length;
  const headline = !rows.length
    ? 'No model has been tested on this job yet'
    : ready
      ? `${ready} of ${rows.length} models ${ready === 1 ? 'is' : 'are'} ready for this job, with spot checks`
      : rows.some((r) => r.verdict === 'check')
        ? 'No model is ready to work alone yet: have a person check'
        : 'No model is good enough for this job yet';
  return (
    <section className="card bj-ranked" aria-labelledby="bj-rank-h">
      <header className="biz-card-head">
        <h2 id="bj-rank-h">{headline}</h2>
      </header>
      <ol className="bj-rows">
        {rows.map((r, i) => (
          <ModelRow key={r.modelId} view={view} job={job} r={r} rank={i + 1} onSee={() => setOpen(r)} />
        ))}
      </ol>
      {open?.example && (
        <JobCaseDialog
          jobName={job.name}
          model={view.models.find((m) => m.id === open.modelId)!}
          testId={open.example.testId}
          testName={view.tests[open.example.testId]?.name ?? open.example.testId}
          program={view.tests[open.example.testId]?.kind === 'program'}
          answer={(view.answers[open.modelId]?.[open.example.testId] ?? []).find((a) => a.key === open.example!.key)!}
          note={open.example.note}
          onClose={() => setOpen(null)}
        />
      )}
    </section>
  );
}

function ModelRow({ view, job, r, rank, onSee }: { view: BusinessJobsView; job: BusinessJob; r: JobModelResult; rank: number; onSee: () => void }) {
  const m = view.models.find((x) => x.id === r.modelId);
  const cost = costWords(r.costPerTaskUsd);
  const total = tasksPerJob(job, view.tests);
  const slips = r.mistakes.filter((x) => !x.text.startsWith('Serious: '));
  const outOf = `${r.answers} ${r.answers > r.tasks ? 'attempts' : r.answers === 1 ? 'task' : 'tasks'}`;
  return (
    <li className={cx('bj-row', rank === 1 && 'first')} style={modelStyle(m)}>
      <span className="bj-rank tnum" aria-label={`Rank ${rank}`}>
        {rank}
      </span>
      <div className="bj-who">
        <ModelMonogram label={m?.label ?? r.modelId} color={m?.color} size="lg" />
        <div>
          <b>{m?.label ?? r.modelId}</b>
          <SuitabilityBadge verdict={r.verdict} size="sm" />
        </div>
      </div>
      <ScoreBar score={r.score} ci={r.ci95} />
      <div className="bj-fig">
        {cost ? (
          <>
            <b className="tnum">{cost.one}</b>
            <span>a task</span>
          </>
        ) : (
          <span>No cost recorded (copied by hand or free)</span>
        )}
      </div>
      <div className="bj-fig">
        <b className="tnum">{secondsWords(r.medianSec)}</b>
        <span>a task</span>
      </div>
      <div className="bj-go">
        {r.example && (
          <button type="button" className={cx('btn', rank === 1 && 'biz-cta')} onClick={onSee}>
            See it do this job
          </button>
        )}
      </div>
      <div className="bj-note-line">
        {r.severe.answers > 0 ? (
          <p className="bj-serious">
            <b>Serious:</b> {r.severe.rules.join('; ')}
          </p>
        ) : slips[0] ? (
          <p>
            <span className="muted">Most common slip:</span> {slips[0].text}{' '}
            <span className="muted tnum">
              ({slips[0].tasks} of {outOf})
            </span>
          </p>
        ) : (
          <p className="muted">{r.answers ? 'No mistakes recorded' : r.why}</p>
        )}
        <details>
          <summary>More about {m?.label ?? 'this model'}</summary>
          <div className="bj-more">
            <p>{r.why}</p>
            {slips.length > 0 && (
              <ul>
                {slips.map((x) => (
                  <li key={x.text}>
                    {capital(x.text)}{' '}
                    <span className="muted tnum">
                      in {x.tasks} of {outOf}
                    </span>
                  </li>
                ))}
              </ul>
            )}
            <p className="muted">
              {m?.vendor ? `Made by ${m.vendor}. ` : ''}
              {r.tasks} of {total} tasks marked
              {r.answers > r.tasks ? ` (${r.answers} attempts: some tasks were run more than once)` : ''}.{cost ? ` ${cost.thousand} per 1,000 tasks.` : ''}
              {r.missingTests.length ? ` Not run yet: ${r.missingTests.map((t) => view.tests[t]?.name ?? t).join(', ')}.` : ''}
              {r.example ? ` The example is from ${view.tests[r.example.testId]?.name ?? r.example.testId}. ${r.example.note}` : ''}
            </p>
          </div>
        </details>
      </div>
    </li>
  );
}

const capital = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);

// ───────────────────────────── the tests behind a job, and the rule ─────────────────────────────

function TestsBehind({ view, job }: { view: BusinessJobsView; job: BusinessJob }) {
  return (
    <section className="biz-section" aria-labelledby="bj-behind-h">
      <div className="biz-section-head">
        <h2 id="bj-behind-h">The tests behind this job</h2>
      </div>
      <ul className="bj-behind">
        {job.tests.map((t) => {
          const info = view.tests[t];
          return (
            <li key={t} className="card">
              <Link to={`/tests/${encodeURIComponent(t)}`}>
                <PaperThumb testId={t} kind={info?.kind === 'program' ? (/(week|month-end)/.test(t) ? 'week' : 'agent') : 'prompt'} />
                <span>
                  <b>{info?.name ?? t}</b>
                  <span className="muted tnum">
                    {info?.cases ?? 0} {info?.kind === 'program' ? 'simulated runs' : 'tasks'}
                  </span>
                </span>
              </Link>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

export function HowWeDecide({ view }: { view: BusinessJobsView }) {
  const words = useMemo(() => ruleInWords(view.rule), [view.rule]);
  return (
    <details className="collapse bj-how">
      <summary>How we decide</summary>
      <div className="inner">
        <p>The same rule for every model and every job, fixed in advance. Every answer is marked by code against a worked-out answer key, never by an AI judge.</p>
        <dl>
          {words.map((w) => (
            <div key={w.verdict}>
              <dt>
                <SuitabilityBadge verdict={w.verdict} />
              </dt>
              <dd>{w.text}</dd>
            </div>
          ))}
        </dl>
        <p className="muted">
          “Allowing for luck”: we re-draw the tasks a thousand times and keep the range the score stays in 95 times out of 100. A job’s score is the average of its tests, each test counting equally. Cost is the real API cost recorded for each task; speed is the typical time per task.{' '}
          <Link to="/methodology">Full method</Link>
        </p>
      </div>
    </details>
  );
}
