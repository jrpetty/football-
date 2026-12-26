/** Episode presenter — pick a run to turn into a full-screen slide deck. */
import { useMemo } from 'react';
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, pathOf } from '../router.tsx';
import { Empty, ErrorState, PageHead, RunStatusBadge, SkeletonRows } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtCost, fmtDate, fmtInt, pluralize } from '../format.ts';
import type { RunListItem } from '../types.ts';

const SLIDES: Array<[string, string]> = [
  ['Title', 'the date and the line-up'],
  ['How scoring works', 'the rules in four short points'],
  ['Every test, twice', 'what it asks, then the results'],
  ['Standings', 'the overall race after each test'],
  ['The countdown', 'last place to first, one per key press'],
  ['The verdict', 'final table, categories, score against cost, medals, credits'],
];

const KEYS: Array<[string[], string]> = [
  [['→', 'Space'], 'Next slide or reveal'],
  [['←'], 'Back'],
  [['Home', 'End'], 'First or last slide'],
  [['A'], 'Auto-play'],
  [['S'], 'Sound effects'],
  [['F'], 'Full screen'],
  [['?'], 'All shortcuts'],
  [['Esc'], 'Leave'],
];

function RunRow({ r, first }: { r: RunListItem; first?: boolean }) {
  return (
    <Link to={pathOf('present', r.id)} className="pick-item" aria-label={`Present ${r.name}`}>
      <div className="pick-main">
        <div className="pick-name">
          {r.name || r.id}
          {r.status !== 'completed' && <RunStatusBadge status={r.status} />}
        </div>
        <div className="pick-meta tnum">
          {fmtDate(r.createdAt)} · {pluralize(r.testCount, 'test')} · {fmtCost(r.costUsd)}
          {r.completedJobs < r.totalJobs && ` · ${fmtInt(r.completedJobs)} of ${fmtInt(r.totalJobs)} answers in`}
        </div>
        <div className="pick-models">
          {r.contestants.map((c) => (
            <span key={c.id} style={{ ['--c' as string]: c.color }}>
              <i aria-hidden="true" />
              {c.label}
            </span>
          ))}
        </div>
      </div>
      <span className={first ? 'btn primary' : 'btn'}>
        <Icon.Present /> Present
      </span>
    </Link>
  );
}

export default function PresentPickerPage() {
  const runs = useAsync<RunListItem[]>(() => api.runs(), []);
  // Finished runs first (they make complete episodes), newest first within each group.
  const list = useMemo(
    () =>
      (runs.data ?? [])
        .filter((r) => r.completedJobs > 0)
        .sort((a, b) => Number(b.status === 'completed') - Number(a.status === 'completed') || b.createdAt.localeCompare(a.createdAt)),
    [runs.data],
  );
  const [latest, ...rest] = list;

  return (
    <div className="page">
      <PageHead title="Present a run" sub="Full-screen slides made from your results, ready to record." />
      {runs.loading && !runs.data ? (
        <SkeletonRows rows={5} h={64} />
      ) : runs.error && !runs.data ? (
        <ErrorState error={runs.error} onRetry={runs.reload} title="Couldn’t load runs" />
      ) : !latest ? (
        <Empty
          icon={<Icon.Present />}
          title="Run a test first"
          actions={
            <Link to="/run/new?suite=quick-check&models=cheap" className="btn primary">
              <Icon.Rocket /> Run a test
            </Link>
          }
        >
          The slides are built from a test’s results. The Quick Check takes a minute and costs about 2p.
        </Empty>
      ) : (
        <>
          <section className="card pick-first" aria-label="Latest run">
            <RunRow r={latest} first />
          </section>
          {rest.length > 0 && (
            <section className="card" aria-label="Earlier runs">
              <ul className="pick-list">
                {rest.map((r) => (
                  <li key={r.id}>
                    <RunRow r={r} />
                  </li>
                ))}
              </ul>
            </section>
          )}
          <details className="pick-help">
            <summary>
              <Icon.Keyboard /> What’s in the deck, and the keys
            </summary>
            <div className="pick-help-body">
              <div>
                <h3>The slides</h3>
                <ol>
                  {SLIDES.map(([t, d]) => (
                    <li key={t}>
                      <b>{t}</b>: {d}
                    </li>
                  ))}
                </ol>
              </div>
              <div>
                <h3>Keys</h3>
                <dl>
                  {KEYS.map(([k, v]) => (
                    <div key={v}>
                      <dt>
                        {k.map((x) => (
                          <kbd key={x}>{x}</kbd>
                        ))}
                      </dt>
                      <dd>{v}</dd>
                    </div>
                  ))}
                  <div>
                    <dt>
                      <code>?truth=1</code>
                    </dt>
                    <dd>Add to the address for the question the models disagreed on most, per test</dd>
                  </div>
                </dl>
              </div>
            </div>
          </details>
        </>
      )}
    </div>
  );
}
