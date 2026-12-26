import { useMemo, useState } from 'react';
import { api, exportUrl } from '../api.ts';
import { useAsync, useInterval, useLocalStorage } from '../hooks.ts';
import { Link, navigate, pathOf, setQuery, useRoute } from '../router.tsx';
import { useMeta, useToast, useViewerCaption } from '../context.tsx';
import { Callout, CategoryChip, ConfirmDialog, ErrorState, HashTag, LoadingPage, ModelChip, PageHead, Progress, RunStatusBadge, Tabs } from '../components/ui.tsx';
import { RunLimitsChips } from '../components/SpendLimits.tsx';
import { Icon } from '../components/icons.tsx';
import { isBaseline } from '../components/leaderboard/util.ts';
import { MoreMenu } from '../components/Menu.tsx';
import { LeaderboardView } from '../components/leaderboard/LeaderboardView.tsx';
import { Jargon } from '../components/clarity/Jargon.tsx';
import { ResultsMatrix } from '../components/ResultsMatrix.tsx';
import { ResultInspector } from '../components/ResultInspector.tsx';
import { ResumeDialog } from '../components/ResumeDialog.tsx';
import type { InspectorTarget } from '../components/ResultInspector.tsx';
import { durationBetween, fmtCost, fmtDateTime, fmtInt, fmtMs, fmtPricePerM, pluralize, shortHash } from '../format.ts';
import type { RunDetail } from '../types.ts';
import { LiveRaceCard } from '../components/LiveRaceCard.tsx';
import { LiveWatchPanel } from '../components/live/LiveWatchPanel.tsx';
import { SummaryToolbar, TestSummaries } from '../grading/RunSummaries.tsx';
import { scoreNameFor } from '../../../src/core/areas.ts';

type Tab = 'leaderboard' | 'matrix' | 'config';

export default function RunDetailPage({ runId }: { runId: string }) {
  const { query } = useRoute();
  const { cat } = useMeta();
  const toast = useToast();
  const state = useAsync<RunDetail>(() => api.run(runId), [runId]);
  const [confirmCancel, setConfirmCancel] = useState(false);
  const [resumeOpen, setResumeOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [showSums, setShowSums] = useLocalStorage('gauntlet.run.summaries', false);
  const d = state.data;
  useInterval(() => state.reload(), d?.active ? 5000 : null);

  const tab = (query.get('tab') as Tab) || (d && d.results.length === 0 ? 'config' : 'leaderboard');
  const testQ = query.get('test');
  const conQ = query.get('c');
  const keyQ = query.get('key');

  const nContenders = (d?.manifest.contestants ?? []).filter((c) => !isBaseline({ contestantId: c.id, vendor: c.vendor, label: c.label })).length;
  const nTests = d?.manifest.tests.length ?? 0;
  useViewerCaption(
    !d
      ? null
      : tab === 'matrix'
        ? `Every result in this run: one row per test, one column per model. Green is mostly right, amber partly right, red mostly wrong; any cell opens the model’s actual answers.`
        : tab === 'config'
          ? 'The exact tests and model settings used in this run — each one pinned by a hash, so anyone can re-run it and get the same test.'
          : `The results of this run: ${nContenders} ${nContenders === 1 ? 'model' : 'models'} on ${nTests} ${nTests === 1 ? 'test' : 'tests'}, ranked by the ${scoreNameFor(d.manifest.tests)} — the average score out of 100 across every category.`,
    tab === 'matrix' ? 'Cells: average score out of 100 over every question and try' : tab === 'config' ? `Fingerprint ${shortHash(d?.manifest.fingerprint, 12)}` : 'Scores out of 100 · thin brackets = likely range',
  );

  const target: InspectorTarget | null = useMemo(() => {
    if (!d || !testQ || !conQ) return null;
    const t = d.manifest.tests.find((x) => x.id === testQ);
    const c = d.manifest.contestants.find((x) => x.id === conQ);
    if (!t || !c) return null;
    return { testId: t.id, testName: t.name, contestantId: c.id, contestantLabel: c.label, contestantColor: c.color };
  }, [d, testQ, conQ]);

  if (state.loading && !d) return <LoadingPage />;
  if (state.error && !d) return <ErrorState error={state.error} onRetry={state.reload} title="Couldn’t load this run" />;
  if (!d) return null;

  const m = d.manifest;
  const resumable = ['interrupted', 'cancelled', 'failed'].includes(m.status);
  const spendStop = m.stopReason === 'spend-limit' || /budget|spend limit/i.test(m.error ?? '');
  const dur = durationBetween(m.startedAt, m.finishedAt ?? (d.active ? new Date().toISOString() : undefined));

  const doCancel = async () => {
    setBusy(true);
    try {
      await api.cancelRun(runId);
      toast.info('Cancel requested — in-flight calls will finish, nothing new starts.');
      setConfirmCancel(false);
      state.reload();
    } catch (e) {
      toast.error(e, 'Could not cancel');
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="page">
      <PageHead
        title={
          <span className="row wrap" style={{ gap: 14 }}>
            {m.name || m.id} {m.status !== 'completed' && <RunStatusBadge status={m.status} stopReason={m.stopReason} lg />}
          </span>
        }
        sub={
          <>
            <span className="rd-facts tnum">
              {nContenders ? pluralize(nContenders, 'model') : 'Random guessing only'} · {pluralize(nTests, 'test')} · {fmtCost(d.progress.costUsd)} · {fmtMs(dur)} · {fmtDateTime(m.createdAt)}
            </span>
            {m.notes && <RunNotes text={m.notes} />}
          </>
        }
        actions={
          <>
            {d.active ? (
              <Link to={pathOf('runs', runId, 'live')} className="btn live">
                <Icon.Broadcast /> Watch live
              </Link>
            ) : (
              d.results.length > 0 && (
                <Link to={pathOf('present', runId)} className={resumable ? 'btn' : 'btn primary'} title="Full-screen slides for recording">
                  <Icon.Present /> Present
                </Link>
              )
            )}
            {resumable && (
              <button className="btn primary" onClick={() => setResumeOpen(true)} disabled={busy}>
                <Icon.Refresh /> Resume
              </button>
            )}
            {(d.active || m.status === 'running') && (
              <Link to={pathOf('runs', runId, 'watch')} className="btn" title="Every model's answer typing in live, with commentary: built for recording">
                <Icon.Eye /> Watch it think
              </Link>
            )}
            {d.results.some((r) => r.testId === 'creative.game-jam') && (
              <Link to={pathOf('runs', runId, 'jam')} className="btn" title="Every model's games as a wall of arcade cabinets">
                <Icon.Play /> Game Jam
              </Link>
            )}
            {m.tests.some((t) => t.id.startsWith('art.gallery-')) && (
              <Link to={pathOf('gallery', runId)} className="btn" title="Every painting of each commission on a museum wall">
                <Icon.Image /> The Gallery
              </Link>
            )}
            {!d.active && d.results.length > 0 && (
              <Link to={pathOf('studio', runId)} className="btn" title="Highlights, video script, thumbnails and OBS overlays for this run">
                <Icon.Clapper /> Studio
              </Link>
            )}
            {d.active && (
              <button className="btn danger" onClick={() => setConfirmCancel(true)}>
                <Icon.Stop /> Cancel
              </button>
            )}
            <MoreMenu label="More actions for this run">
              {m.status === 'completed' && <Link to={pathOf('runs', runId, 'live')}>Finish line</Link>}
              {d.active && d.results.length > 0 && <Link to={pathOf('present', runId)}>Present as slides</Link>}
              {d.active && d.results.length > 0 && <Link to={pathOf('studio', runId)}>Studio</Link>}
              <a href={exportUrl(runId, 'csv')} download={`${runId}.csv`}>
                Download spreadsheet (CSV)
              </a>
              <a href={exportUrl(runId, 'json')} download={`${runId}.json`}>
                Download data (JSON)
              </a>
            </MoreMenu>
          </>
        }
      />

      {Object.entries(m.servedAs ?? {}).map(([id, served]) => {
        const label = [...m.contestants, ...m.judges].find((c) => c.id === id)?.label ?? id.replace(/@judge$/, '');
        return (
          <Callout key={id} tone="warn" icon={<Icon.Alert />}>
            <b>{label} was not really {label}.</b> Its company answered with {served} instead. Don’t publish these results under the name {label}.
          </Callout>
        );
      })}
      {m.error && (
        <div className={spendStop ? 'callout warn run-error' : 'callout bad run-error'} role="alert">
          {spendStop ? <Icon.Dollar /> : <Icon.Alert />}
          <div className="stack tight" style={{ flex: 1 }}>
            <strong>{spendStop ? 'Stopped: your spending limit was reached (not a model failure)' : 'This run stopped with an error'}</strong>
            <span>{spendStop && m.settings?.maxCostUsd ? `The run had spent ${fmtCost(d.progress.costUsd)} of its ${fmtCost(m.settings.maxCostUsd)} limit and the money left could not pay for the next reply. Every finished result is kept; unfinished cases are not counted against any model.` : m.error}</span>
          </div>
          {resumable && (
            <button className="btn sm" onClick={() => setResumeOpen(true)}>
              <Icon.Refresh /> Resume{spendStop ? ' with a higher limit' : ''}
            </button>
          )}
        </div>
      )}

      {(m.status !== 'completed' || !!m.settings?.maxCostUsd) && (
        <section className="rd-meters" aria-label="Progress and spending">
          {m.status !== 'completed' && (
            <div>
              <p>
                <b className="tnum">{fmtInt(d.progress.completed)}</b> of {fmtInt(d.progress.total)} answers in
              </p>
              <Progress value={d.progress.total ? d.progress.completed / d.progress.total : 0} striped={d.active} label="Answers finished" />
            </div>
          )}
          {!!m.settings?.maxCostUsd && (
            <div>
              <p>
                <b className="tnum">{fmtCost(d.progress.costUsd)}</b> of the {fmtCost(m.settings.maxCostUsd)} limit spent
              </p>
              <Progress value={d.progress.costUsd / m.settings.maxCostUsd} color={d.progress.costUsd >= m.settings.maxCostUsd ? 'var(--warn)' : undefined} label="Spend against limit" />
            </div>
          )}
        </section>
      )}

      {d.active && <LiveRaceCard d={d} />}
      {(d.active || m.status === 'running' || m.status === 'queued') && <LiveWatchPanel runId={runId} />}
      <Tabs
        value={tab}
        onChange={(t) => setQuery({ tab: t })}
        tabs={[
          { id: 'leaderboard', label: 'Leaderboard' },
          { id: 'matrix', label: 'Every answer' },
          { id: 'config', label: 'Tests & models' },
        ]}
      />

      {tab === 'leaderboard' &&
        (d.leaderboard?.rows?.length ? (
          <LeaderboardView lb={d.leaderboard} />
        ) : (
          <div className="card">
            <div className="empty">
              <div className="art">
                <Icon.Trophy />
              </div>
              <h3>No scored results yet</h3>
              <p>Standings appear as soon as the first cases finish.</p>
            </div>
          </div>
        ))}

      {tab === 'matrix' && (
        <section className="card">
          <SummaryToolbar runId={runId} show={showSums} onShow={setShowSums} />
          <ResultsMatrix
            manifest={m}
            results={d.results}
            onCell={(testId, c) => setQuery({ test: testId, c, key: null })}
            belowTest={showSums ? (testId) => <TestSummaries runId={runId} testId={testId} contestants={m.contestants} /> : undefined}
          />
        </section>
      )}

      {tab === 'config' && (
        <div className="grid cols-2" style={{ alignItems: 'start' }}>
          <section className="card">
            <div className="card-head">
              <div className="t">
                <h2>Tests ({m.tests.length})</h2>
                <div className="desc">Saved exactly as they were when the run started.</div>
              </div>
            </div>
            <div className="table-wrap" style={{ maxHeight: 620 }}>
              <table className="table compact">
                <thead>
                  <tr>
                    <th>Test</th>
                    <th>Category</th>
                    <th className="num">Cases</th>
                    <th>Version</th>
                    <th>Hash</th>
                  </tr>
                </thead>
                <tbody>
                  {m.tests.map((t) => (
                    <tr key={t.id}>
                      <td>
                        <Link to={pathOf('tests', t.id)}>{t.name}</Link>
                        <div className="muted mono" style={{ fontSize: '0.74rem' }}>
                          {t.id}
                        </div>
                      </td>
                      <td>
                        <CategoryChip name={cat(t.category).name} color={cat(t.category).color} />
                      </td>
                      <td className="num">{t.caseIds.length}</td>
                      <td className="mono">{t.version}</td>
                      <td>
                        <HashTag value={t.hash} label="Test hash" />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
          <section className="card">
            <div className="card-head">
              <div className="t">
                <h2>Models ({m.contestants.length})</h2>
                <div className="desc">
                  Their settings and prices when the run started.
                  {m.contestants.some((c) => c.route) && ' Models marked “via OpenRouter” were reached through OpenRouter (its prices; their own leaderboard row).'}
                </div>
              </div>
            </div>
            <div className="table-wrap">
              <table className="table compact">
                <thead>
                  <tr>
                    <th>Model</th>
                    <th>Model id</th>
                    <th className="num">In / 1M</th>
                    <th className="num">Out / 1M</th>
                    <th>Options</th>
                    <th>Config</th>
                  </tr>
                </thead>
                <tbody>
                  {m.contestants.map((c) => (
                    <tr key={c.id}>
                      <td>
                        <ModelChip label={c.label} color={c.color} />
                        <div className="muted" style={{ fontSize: '0.74rem' }}>
                          {c.vendor} · {c.provider}
                        </div>
                        {c.route && (
                          <span className="badge info" title={`No ${c.route.provider} key when this run started: called through OpenRouter as ${c.route.slug} at OpenRouter’s price. Kept apart from direct results.`}>
                            via OpenRouter
                          </span>
                        )}
                      </td>
                      <td className="mono" style={{ fontSize: '0.8rem' }}>
                        {c.model}
                      </td>
                      <td className="num">{fmtPricePerM(c.pricing?.inputPerM)}</td>
                      <td className="num">{fmtPricePerM(c.pricing?.outputPerM)}</td>
                      <td style={{ fontSize: '0.8rem' }}>
                        {c.options?.effort ? `effort ${c.options.effort}` : ''}
                        {c.options?.supportsTemperature ? ` · temp ${c.options.temperature ?? m.settings.temperature}` : c.options ? ' · provider-default temp' : ''}
                      </td>
                      <td>
                        <HashTag value={c.configHash} label="Config hash" />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        </div>
      )}

      <details className="run-details">
        <summary>Run details</summary>
        <div className="manifest-grid">
          <div className="mf" data-dev>
            <span className="k">Run id</span>
            <span className="v mono">{m.id}</span>
          </div>
          <div className="mf" data-dev>
            <span className="k">Fingerprint</span>
            <span className="v">
              <HashTag value={m.fingerprint} label="Fingerprint" n={12} />
            </span>
          </div>
          <div className="mf">
            <span className="k">Set of tests</span>
            <span className="v">{m.suiteId ? `${m.suiteId}${m.suiteVersion ? ` @ ${m.suiteVersion}` : ''}` : 'hand-picked tests'}</span>
          </div>
          <div className="mf" data-dev>
            <span className="k">App version</span>
            <span className="v mono">
              v{m.harnessVersion} · protocol {m.settings?.protocolVersion ?? '—'}
            </span>
          </div>
          <div className="mf" data-dev>
            <span className="k">Git commit</span>
            <span className="v mono">{m.gitCommit ? shortHash(m.gitCommit, 10) : '—'}</span>
          </div>
          <div className="mf" data-dev>
            <span className="k">Environment</span>
            <span className="v mono">
              {m.node ?? '—'} · {m.platform ?? '—'}
            </span>
          </div>
          <div className="mf">
            <span className="k">Settings</span>
            <span className="v">
              <Jargon dev={`${m.settings?.repeats ?? 1}× repeats · concurrency ${m.settings?.concurrency ?? '—'} · temp ${m.settings?.temperature ?? 0}`} plain={`Every question asked ${m.settings?.repeats ?? 1} ${(m.settings?.repeats ?? 1) === 1 ? 'time' : 'times'}`} />
            </span>
          </div>
          <div className="mf">
            <span className="k">Limits</span>
            <RunLimitsChips limits={m.settings?.limits} maxCostUsd={m.settings?.maxCostUsd} />
          </div>
          <div className="mf" data-dev>
            <span className="k">Created</span>
            <span className="v">{fmtDateTime(m.createdAt)}</span>
          </div>
          <div className="mf">
            <span className="k">Started → finished</span>
            <span className="v">
              {fmtDateTime(m.startedAt)} → {m.finishedAt ? fmtDateTime(m.finishedAt) : d.active ? 'running' : '—'}
            </span>
          </div>
          <div className="mf">
            <span className="k">Judges</span>
            <span className="v chip-list">{m.judges?.length ? m.judges.map((j) => <ModelChip key={j.id} label={j.label} color={j.color} pill />) : '—'}</span>
          </div>
        </div>
      </details>

      <ResultInspector
        runId={runId}
        target={target}
        results={d.results}
        initialKey={keyQ}
        onClose={() => setQuery({ test: null, c: null, key: null })}
        onSelectKey={(key) => setQuery({ key })}
        names={new Map([...m.contestants, ...(m.judges ?? [])].map((c) => [c.id, c.label]))}
        contestants={m.contestants.map((c) => ({ id: c.id, label: c.label, color: c.color }))}
      />

      {resumeOpen && (
        <ResumeDialog
          open
          runId={runId}
          runName={m.name || runId}
          onClose={() => setResumeOpen(false)}
          onResumed={() => {
            setResumeOpen(false);
            navigate(pathOf('runs', runId, 'live'));
          }}
        />
      )}

      <ConfirmDialog
        open={confirmCancel}
        danger
        title="Cancel this run?"
        confirmLabel="Cancel run"
        busy={busy}
        onCancel={() => setConfirmCancel(false)}
        onConfirm={doCancel}
        body="In-flight calls finish and are recorded; no new jobs start. You can resume later to run only the missing jobs."
      />
    </div>
  );
}

/** The note saved with a run: two lines, and the rest on request. */
function RunNotes({ text }: { text: string }) {
  const [open, setOpen] = useState(false);
  const long = text.length > 150;
  return (
    <span className="rd-notes">
      <span className={long && !open ? 'clamped' : undefined}>{text}</span>
      {long && (
        <button type="button" className="link-btn no-broadcast" onClick={() => setOpen(!open)} aria-expanded={open}>
          {open ? 'Show less' : 'Read more'}
        </button>
      )}
    </span>
  );
}
