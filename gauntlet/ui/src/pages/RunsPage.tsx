import { useMemo, useState } from 'react';
import { api, exportUrl } from '../api.ts';
import { useAsync, useInterval } from '../hooks.ts';
import { Link, navigate, pathOf } from '../router.tsx';
import { useToast, useViewerCaption } from '../context.tsx';
import { MoreMenu } from '../components/Menu.tsx';
import { ModelStack } from '../components/viz/ModelBadge.tsx';
import { ConfirmDialog, Empty, ErrorState, PageHead, Progress, RunStatusBadge, SkeletonRows, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { ResumeDialog } from '../components/ResumeDialog.tsx';
import { fmtCost, fmtDateTime, fmtInt, fmtRelative, pluralize } from '../format.ts';
import type { RunListItem, RunStatus } from '../types.ts';

const RESUMABLE: RunStatus[] = ['interrupted', 'cancelled', 'failed'];
const FILTERS: Array<{ id: 'all' | RunStatus; label: string }> = [
  { id: 'all', label: 'All' },
  { id: 'running', label: 'Running' },
  { id: 'completed', label: 'Completed' },
  { id: 'interrupted', label: 'Interrupted' },
  { id: 'failed', label: 'Failed' },
  { id: 'cancelled', label: 'Cancelled' },
];

export default function RunsPage() {
  useViewerCaption('Every benchmark run we have recorded: which models took part, how far each run got and what it cost.', 'Each run is pinned by a fingerprint of its exact tests and settings');
  const runs = useAsync<RunListItem[]>(() => api.runs(), []);
  const toast = useToast();
  const [confirm, setConfirm] = useState<RunListItem | null>(null);
  const [resuming, setResuming] = useState<RunListItem | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [filter, setFilter] = useState<'all' | RunStatus>('all');
  const [q, setQ] = useState('');

  const anyActive = (runs.data ?? []).some((r) => r.status === 'running' || r.status === 'queued');
  useInterval(() => runs.reload(), anyActive ? 4000 : null);

  const list = useMemo(() => {
    const needle = q.trim().toLowerCase();
    return (runs.data ?? []).filter(
      (r) =>
        (filter === 'all' || r.status === filter) &&
        (!needle || r.name.toLowerCase().includes(needle) || r.id.toLowerCase().includes(needle) || r.contestants.some((c) => c.label.toLowerCase().includes(needle))),
    );
  }, [runs.data, filter, q]);

  const spent = (runs.data ?? []).reduce((sum, r) => sum + (r.costUsd ?? 0), 0);
  // Only offer the statuses some run actually has.
  const filters = FILTERS.filter((f) => f.id === 'all' || (runs.data ?? []).some((r) => r.status === f.id));

  const remove = async () => {
    if (!confirm) return;
    setBusy(confirm.id);
    try {
      await api.deleteRun(confirm.id);
      toast.success(`Deleted “${confirm.name}”.`);
      runs.setData((xs) => (xs ?? []).filter((x) => x.id !== confirm.id));
      setConfirm(null);
    } catch (e) {
      toast.error(e, 'Could not delete run');
    } finally {
      setBusy(null);
    }
  };

  return (
    <div className="page">
      <PageHead
        title="Past runs"
        sub={runs.data?.length ? `${pluralize(runs.data.length, 'run')}, ${fmtCost(spent)} spent in total.` : 'Every test you run is saved here.'}
        actions={
          <Link to="/run/new" className="btn primary">
            <Icon.Plus /> New run
          </Link>
        }
      />

      {(runs.data ?? []).length > 0 && (
        <div className="runs-bar no-broadcast">
          {filters.length > 2 && (
            <div className="seg" role="group" aria-label="Filter by status">
              {filters.map((f) => (
                <button key={f.id} type="button" aria-pressed={filter === f.id} onClick={() => setFilter(f.id)}>
                  {f.label}
                </button>
              ))}
            </div>
          )}
          <div className="search">
            <Icon.Search />
            <input className="input" placeholder="Search runs or models" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search runs" />
          </div>
        </div>
      )}

      <section className="card">
        {runs.loading && !runs.data ? (
          <div className="card-body">
            <SkeletonRows rows={6} h={46} />
          </div>
        ) : runs.error && !runs.data ? (
          <div className="card-body">
            <ErrorState error={runs.error} onRetry={runs.reload} title="Couldn’t load runs" />
          </div>
        ) : (runs.data ?? []).length === 0 ? (
          <Empty
            icon={<Icon.History />}
            title="No runs yet"
            actions={
              <Link to="/run/new?suite=quick-check&models=cheap" className="btn primary">
                Run your first test
              </Link>
            }
          >
            Pick a set of tests and a few models, check the price, and press Start. The Quick Check costs about 2p.
          </Empty>
        ) : list.length === 0 ? (
          <Empty icon={<Icon.Filter />} title="No runs match">
            Try a different status or search.
          </Empty>
        ) : (
          <ul className="run-list">
            {list.map((r) => (
              <RunRow key={r.id} r={r} busy={busy === r.id} onResume={() => setResuming(r)} onDelete={() => setConfirm(r)} />
            ))}
          </ul>
        )}
      </section>

      {resuming && (
        <ResumeDialog
          open
          runId={resuming.id}
          runName={resuming.name}
          onClose={() => setResuming(null)}
          onResumed={() => {
            const id = resuming.id;
            setResuming(null);
            navigate(pathOf('runs', id, 'live'));
          }}
        />
      )}

      <ConfirmDialog
        open={!!confirm}
        danger
        title="Delete this run?"
        confirmLabel="Delete run"
        busy={busy === confirm?.id}
        onCancel={() => setConfirm(null)}
        onConfirm={remove}
        body={
          <>
            <p>
              <strong style={{ color: 'var(--text-1)' }}>{confirm?.name}</strong> and all {fmtInt(confirm?.completedJobs ?? 0)} of its results, transcripts and artifacts will be permanently deleted.
            </p>
            <p style={{ marginTop: 8 }}>Its results will also disappear from the combined leaderboard. This cannot be undone.</p>
          </>
        }
      />
    </div>
  );
}

/** One run: its name, who took part, what it cost, and the one thing you are most likely to do next. */
function RunRow({ r, busy, onResume, onDelete }: { r: RunListItem; busy: boolean; onResume: () => void; onDelete: () => void }) {
  const live = r.status === 'running' || r.status === 'queued';
  const finished = r.status === 'completed';
  const frac = r.totalJobs ? r.completedJobs / r.totalJobs : 0;
  return (
    <li className={cx('run-row', live && 'live')}>
      <div className="rl-main">
        <Link to={pathOf('runs', r.id)} className="rl-name">
          {r.name || r.id}
        </Link>
        <span className="rl-sub">
          {!finished && <RunStatusBadge status={r.status} />}
          <span title={fmtDateTime(r.createdAt)}>{fmtRelative(r.createdAt)}</span>
          <span>{pluralize(r.testCount, 'test')}</span>
          <span className="tnum">{finished ? `${fmtInt(r.completedJobs)} answers` : `${fmtInt(r.completedJobs)} of ${fmtInt(r.totalJobs)} answers`}</span>
        </span>
        {!finished && (
          <Progress value={frac} striped={live} color={r.status === 'failed' ? 'var(--bad)' : r.status === 'interrupted' ? 'var(--warn)' : undefined} label={`${r.completedJobs} of ${r.totalJobs} answers`} />
        )}
      </div>
      <ModelStack models={r.contestants} />
      <span className="rl-cost tnum">{fmtCost(r.costUsd)}</span>
      <div className="rl-actions">
        {live ? (
          <Link to={pathOf('runs', r.id, 'live')} className="btn sm live">
            <Icon.Broadcast /> Watch live
          </Link>
        ) : RESUMABLE.includes(r.status) ? (
          <button className="btn sm" onClick={onResume} disabled={busy} title="Finish the questions that are missing or went wrong">
            <Icon.Refresh /> Resume
          </button>
        ) : (
          <Link to={pathOf('present', r.id)} className="btn sm rl-present" title="Full-screen slides for recording" aria-label={`Present ${r.name}`}>
            <Icon.Present /> Present
          </Link>
        )}
        <MoreMenu label={`More actions for ${r.name}`}>
          <Link to={pathOf('runs', r.id)}>Open results</Link>
          {r.completedJobs > 0 && <Link to={pathOf('present', r.id)}>Present as slides</Link>}
          <a href={exportUrl(r.id, 'csv')} download={`${r.id}.csv`}>
            Download spreadsheet (CSV)
          </a>
          <a href={exportUrl(r.id, 'json')} download={`${r.id}.json`}>
            Download data (JSON)
          </a>
          <button type="button" className="danger" onClick={onDelete} disabled={live}>
            Delete run
          </button>
        </MoreMenu>
      </div>
    </li>
  );
}
