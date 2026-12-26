/**
 * Home: who is winning, what happened last, and the few things you come here to do. Before there are any
 * results it is a short set-up list instead (worked out from the real app: keys, runs, what has been opened).
 * The set-up list and next step hide in Broadcast mode.
 */
import type { ReactNode } from 'react';
import { MOCK, api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, pathOf } from '../router.tsx';
import { Icon } from '../components/icons.tsx';
import { Progress, RunStatusBadge, Skeleton, cx } from '../components/ui.tsx';
import { Standings, rankedRows } from '../components/leaderboard/Standings.tsx';
import { ModelStack } from '../components/viz/ModelBadge.tsx';
import { fmtIndex, fmtRelative, pluralize } from '../format.ts';
import { keysApi } from '../keys/keysApi.ts';
import { budgetApi, type BudgetStatus } from '../budget/budgetApi.ts';
import { money } from '../budget/BudgetParts.tsx';
import type { Leaderboard, ManualRequest, RunListItem } from '../types.ts';
import { deriveChecklist, type Checklist } from './checklist.ts';
import { hasSeen, useSimplePrefs } from './prefs.ts';

const ACTIONS: Array<{ to: string; title: string; text: string }> = [
  { to: '/versus', title: 'Compare two models', text: 'Side by side, question by question' },
  { to: '/present', title: 'Make a video', text: 'Full-screen slides, ready to record' },
  { to: '/business/jobs', title: 'Find a model for a job', text: 'Invoices, CVs, support emails and more' },
  { to: '/howto', title: 'Learn how it works', text: 'The full guide, in plain English' },
];

interface HomeBoard {
  lb: Leaderboard;
  /** Set when the standings come from one run, because the main set of tests has no results yet. */
  run?: { id: string; name: string };
}

/** The standings Home shows: the main set of tests, or else the newest finished run with a real model in it. */
async function homeBoard(): Promise<HomeBoard | null> {
  const core = await api.leaderboard('core').catch(() => null);
  if (core && rankedRows(core).length) return { lb: core };
  const runs = (await api.runs().catch(() => [])).filter((r) => r.status === 'completed').sort((a, b) => b.createdAt.localeCompare(a.createdAt));
  for (const r of runs.slice(0, 5)) {
    const lb = await api
      .run(r.id)
      .then((d) => d.leaderboard)
      .catch(() => null);
    if (lb && rankedRows(lb).length) return { lb, run: { id: r.id, name: r.name || r.id } };
  }
  return null;
}

/** The headline states the result, and says so when the top two are too close to separate. */
function headline(lb: Leaderboard): { title: string; sub: string } | null {
  const [a, b] = rankedRows(lb);
  if (!a) return null;
  const score = `${fmtIndex(a.index)} out of 100`;
  if (!b) return { title: `${a.label} leads`, sub: `${score}. Add another model to give it some competition.` };
  const overlap = !!a.indexCi95 && !!b.indexCi95 && a.indexCi95[0] <= b.indexCi95[1];
  const gap = fmtIndex((a.index ?? 0) - (b.index ?? 0));
  return {
    title: `${a.label} leads`,
    sub: overlap ? `${score}, ${gap} ahead of ${b.label}. That is close enough to be luck.` : `${score}, a clear ${gap} ahead of ${b.label}.`,
  };
}

export default function HomePage() {
  const setup = useAsync(() => keysApi.setup(), []);
  const runs = useAsync<RunListItem[]>(() => api.runs(), []);
  const inbox = useAsync<ManualRequest[]>(() => api.manualQueue(), []);
  const budgetState = useAsync<BudgetStatus>(() => budgetApi.get(), []);
  const board = useAsync<HomeBoard | null>(homeBoard, []);
  const budget = budgetState.data;
  const seenResults = useSimplePrefs(() => MOCK || hasSeen('results'));
  const seenPresenter = useSimplePrefs(() => !MOCK && hasSeen('presenter'));

  const list = deriveChecklist({
    anyKey: setup.data ? setup.data.anyKey : setup.error ? false : null,
    runs: runs.data ?? (runs.error ? [] : null),
    seenResults,
    seenPresenter,
  });
  const lb = board.data?.lb;
  const from = board.data?.run;
  const head = lb ? headline(lb) : null;
  const loading = board.loading && !board.data;

  return (
    <div className="page home-page">
      <header className="page-head home-head">
        <div className="titles">
          <h1>{loading ? <Skeleton h={44} w={360} /> : head ? head.title : 'Which AI is best?'}</h1>
          <p className="sub">{loading ? <Skeleton h={20} w={420} /> : head ? `${head.sub}${from ? ` From your run “${from.name}”.` : ''}` : 'Gauntlet asks every AI model the same questions, marks the answers fairly, and shows you who won.'}</p>
        </div>
        <div className="actions no-broadcast">
          {head && (
            <Link to={from ? pathOf('runs', from.id) : '/leaderboard'} className="btn lg">
              {from ? 'Full results' : 'Full leaderboard'}
            </Link>
          )}
          <Link to="/run/new" className={cx('btn lg', (head || list.steps[0]!.done) && 'primary')}>
            Run a test
          </Link>
        </div>
      </header>

      {loading ? <Skeleton h={420} r={12} /> : head && lb ? <Standings lb={lb} /> : <GettingStarted list={list} />}

      {head && list.next && (
        <p className="home-next no-broadcast">
          <span>
            Next step: <b>{list.next.title}</b>
          </span>
          <Link to={list.next.cta.to} className="btn sm">
            {list.next.cta.label}
          </Link>
        </p>
      )}

      <section className="home-facts" aria-label="At a glance">
        <LatestRun runs={runs.data} loading={runs.loading && !runs.data} />
        <Fact label={budget ? `Spent in ${budget.month.label}` : 'Spent this month'} value={budget ? money(budget.spentUsd) : budgetState.loading ? <Skeleton h={30} w={90} /> : '—'} to="/budget">
          {budget && budget.settings.monthlyUsd !== undefined ? (
            <>
              <Progress value={budget.fraction ?? 0} label="Share of this month’s budget used" />
              <span>of your {money(budget.settings.monthlyUsd)} limit</span>
            </>
          ) : (
            <span>No monthly limit set</span>
          )}
        </Fact>
        <Fact
          label="Copy & paste"
          value={inbox.data ? (inbox.data.length ? `${inbox.data.length} waiting` : 'All done') : <Skeleton h={30} w={90} />}
          to={inbox.data?.length ? '/inbox' : '/run/new?copy=1'}
        >
          <span>{inbox.data?.length ? 'Questions that need a chatbot’s reply pasted in' : 'Nothing is waiting for a pasted reply'}</span>
        </Fact>
      </section>

      <nav className="home-actions no-broadcast" aria-label="Things to do">
        {ACTIONS.map((c) => (
          <Link key={c.to} to={c.to}>
            <span>
              <b>{c.title}</b>
              <small>{c.text}</small>
            </span>
            <Icon.ChevronRight />
          </Link>
        ))}
      </nav>
    </div>
  );
}

/** Before the first results: the set-up steps, with the current one opened up. */
function GettingStarted({ list }: { list: Checklist }) {
  if (list.loading) return <Skeleton h={260} r={12} />;
  return (
    <section className="card home-start no-broadcast" aria-label="Getting started">
      <ol>
        {list.steps.map((s) => {
          const now = list.next?.id === s.id;
          return (
            <li key={s.id} className={cx(s.done && 'done', now && 'now')}>
              <span className="hs-mark" aria-hidden="true">
                {s.done ? <Icon.Check /> : s.n}
              </span>
              <div>
                <h3>{s.title}</h3>
                {now && <p>{s.why}</p>}
                <span className="sr-only">{s.done ? '(done)' : now ? '(next)' : '(to do)'}</span>
              </div>
              {!s.done && (
                <Link to={s.cta.to} className={now ? 'btn primary' : 'btn ghost'}>
                  {s.cta.label}
                </Link>
              )}
            </li>
          );
        })}
      </ol>
    </section>
  );
}

function Fact({ label, value, children, to }: { label: string; value: ReactNode; children?: ReactNode; to: string }) {
  return (
    <Link to={to} className="hf">
      <span className="hf-k">{label}</span>
      <span className="hf-v">{value}</span>
      <span className="hf-s">{children}</span>
    </Link>
  );
}

function LatestRun({ runs, loading }: { runs: RunListItem[] | undefined; loading: boolean }) {
  const latest = runs && runs.length ? [...runs].sort((a, b) => b.createdAt.localeCompare(a.createdAt))[0]! : null;
  if (!latest) {
    return (
      <Fact label="Latest run" value={loading ? <Skeleton h={30} w={140} /> : 'None yet'} to="/run/new?suite=quick-check&models=cheap">
        <span>Try the Quick Check: about 2p</span>
      </Fact>
    );
  }
  const live = latest.status === 'running' || latest.status === 'queued';
  return (
    <Fact label={live ? 'Running now' : 'Latest run'} value={<span className="hf-name">{latest.name || latest.id}</span>} to={live ? pathOf('runs', latest.id, 'live') : pathOf('runs', latest.id)}>
      {live && <Progress value={latest.totalJobs ? latest.completedJobs / latest.totalJobs : 0} label="Run progress" />}
      <span className="hf-run">
        <ModelStack models={latest.contestants} />
        {latest.status !== 'completed' && <RunStatusBadge status={latest.status} />}
        {!live && fmtRelative(latest.createdAt)}
        {live && `${pluralize(latest.totalJobs - latest.completedJobs, 'answer')} to go`}
      </span>
    </Fact>
  );
}
