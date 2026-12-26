/** Viewer Challenge — import viewer questions, review them, and write a private test. */
import { useMemo, useState } from 'react';
import { useAsync } from '../hooks.ts';
import { Link, setQuery, useRoute } from '../router.tsx';
import { useMeta, useToast, useViewerCaption } from '../context.tsx';
import { Callout, ConfirmDialog, Empty, ErrorState, Field, PageHead, SkeletonRows, Switch, Tabs, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtDate } from '../format.ts';
import { channelApi, type ChallengeItem, type ChallengePatch, type ChallengeQueue, type ChallengeWriteResult } from './channelApi.ts';
import './channel.css';

type Filter = 'pending' | 'approved' | 'rejected' | 'all';

const SAMPLE = `question,answer,answer_type,name,handle,notes
"How many r's are in the word ""strawberry""? Give a number.",3,number,Ada,@ada,Counted twice`;

function ItemCard({ item, season, onQueue }: { item: ChallengeItem; season: string; onQueue: (q: ChallengeQueue) => void }) {
  const toast = useToast();
  const [edit, setEdit] = useState<ChallengePatch>({});
  const [busy, setBusy] = useState(false);
  const v = { ...item, ...edit };
  const dirty = Object.keys(edit).length > 0;
  const act = async (patch: ChallengePatch, ok?: string) => {
    setBusy(true);
    try {
      onQueue(await channelApi.updateChallenge(season, item.id, { ...edit, ...patch }));
      setEdit({});
      if (ok) toast.success(ok);
    } catch (e) {
      toast.error(e, 'Not saved');
    } finally {
      setBusy(false);
    }
  };
  const remove = async () => {
    setBusy(true);
    try {
      onQueue(await channelApi.deleteChallenge(season, item.id));
    } catch (e) {
      toast.error(e);
    } finally {
      setBusy(false);
    }
  };
  const errors = item.issues.filter((i) => i.level === 'error');
  const keyError = errors.find((i) => i.code === 'missing-answer' || i.code === 'bad-number' || i.code === 'bad-choice')?.message;
  const [editing, setEditing] = useState(!!keyError && item.status === 'pending');
  return (
    <article className={cx('card ch-item', item.status)}>
      <p className="ch-q">{v.question}</p>
      <dl className="ch-facts">
        <div>
          <dt>Answer</dt>
          <dd>
            <b>{v.answer || 'missing'}</b>
          </dd>
        </div>
        <div>
          <dt>From</dt>
          <dd title={`Submitted ${fmtDate(item.submittedAt)}`}>
            {item.viewerHandle || item.viewerName || 'anonymous'}
            {!v.credit && ' (shown as anonymous)'}
          </dd>
        </div>
        {v.notes && (
          <div>
            <dt>Their note</dt>
            <dd>{v.notes}</dd>
          </div>
        )}
        {item.caseId && (
          <div data-dev>
            <dt>Case</dt>
            <dd className="mono">{item.caseId}</dd>
          </div>
        )}
      </dl>
      {item.issues.length > 0 && (
        <ul className="ch-issues">
          {item.issues.map((i, k) => (
            <li key={k} className={i.level}>
              {i.level === 'error' ? <Icon.X /> : <Icon.Alert />} {i.message}
            </li>
          ))}
        </ul>
      )}
      {editing && (
        <div className="ch-edit">
          <Field label="Question, exactly as the models will see it">
            <textarea className="textarea" rows={Math.min(8, Math.max(2, v.question.split('\n').length + 1))} value={v.question} onChange={(e) => setEdit({ ...edit, question: e.target.value })} />
          </Field>
          <div className="ch-item-grid">
            <Field label="Kind of answer">
              <select className="select" value={v.answerType} onChange={(e) => setEdit({ ...edit, answerType: e.target.value as ChallengeItem['answerType'] })}>
                <option value="exact">Word or phrase</option>
                <option value="number">Number</option>
                <option value="choice">Multiple choice</option>
              </select>
            </Field>
            <Field label="Right answer" hint="Never shown to the models." error={keyError}>
              <input className="input" value={v.answer} onChange={(e) => setEdit({ ...edit, answer: e.target.value })} />
            </Field>
            {v.answerType === 'exact' && (
              <Field label="Also accept" hint="Other spellings, separated by |">
                <input className="input" value={(v.alternatives ?? []).join(' | ')} onChange={(e) => setEdit({ ...edit, alternatives: e.target.value.split('|').map((s) => s.trim()).filter(Boolean) })} />
              </Field>
            )}
            <Field label="Credit">
              <input className="input" value={v.viewerHandle} placeholder="@handle" onChange={(e) => setEdit({ ...edit, viewerHandle: e.target.value })} />
            </Field>
            <div className="field">
              <span className="label">Show credit on screen</span>
              <span className="row" style={{ minHeight: 36 }}>
                <Switch checked={v.credit} onChange={(b) => setEdit({ ...edit, credit: b })} label="Show credit on screen" />
              </span>
            </div>
          </div>
        </div>
      )}
      <footer className="ch-item-foot">
        {dirty ? (
          <button className="btn" disabled={busy} onClick={() => void act({}, 'Saved')}>
            Save edits
          </button>
        ) : (
          <button className="btn ghost" onClick={() => setEditing((x) => !x)} aria-expanded={editing}>
            <Icon.Edit /> {editing ? 'Close' : 'Edit'}
          </button>
        )}
        <button className="btn ghost" disabled={busy} onClick={() => void remove()} aria-label="Delete this submission" title="Delete this submission">
          <Icon.Trash />
        </button>
        <span className="spacer" />
        {item.status !== 'pending' && (
          <button className="btn" disabled={busy} onClick={() => void act({ status: 'pending' })}>
            Review again
          </button>
        )}
        {item.status !== 'rejected' && (
          <button className="btn" disabled={busy} onClick={() => void act({ status: 'rejected' })}>
            <Icon.X /> Reject
          </button>
        )}
        {item.status !== 'approved' && (
          <button className="btn" disabled={busy} onClick={() => void act({ status: 'approved' }, 'Approved')}>
            <Icon.Check /> Approve
          </button>
        )}
      </footer>
    </article>
  );
}

export default function ChallengePage() {
  const { query } = useRoute();
  const { categories } = useMeta();
  const toast = useToast();
  const seasonParam = query.get('season') || undefined;
  const state = useAsync(() => channelApi.challenge(seasonParam), [seasonParam]);
  const [filter, setFilter] = useState<Filter>('pending');
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const [category, setCategory] = useState('');
  const [written, setWritten] = useState<ChallengeWriteResult | null>(null);
  const [confirmWrite, setConfirmWrite] = useState(false);
  const q = state.data?.queue;
  const counts = useMemo(() => {
    const items = q?.items ?? [];
    return { pending: items.filter((i) => i.status === 'pending').length, approved: items.filter((i) => i.status === 'approved').length, rejected: items.filter((i) => i.status === 'rejected').length, flagged: items.filter((i) => i.status === 'pending' && i.issues.length).length, all: items.length };
  }, [q]);
  useViewerCaption('Questions sent in by viewers: each one is checked for a clear answer, duplicates and give-aways before it joins a private test that no AI has ever seen.', q ? `${counts.approved} approved · ${counts.pending} waiting for review` : undefined);

  if (state.error) return <div className="page"><ErrorState error={state.error} onRetry={state.reload} /></div>;
  if (!q) return <div className="page"><SkeletonRows rows={10} /></div>;
  const season = q.season;
  const setQueue = (next: ChallengeQueue) => state.setData((d) => ({ seasons: d?.seasons ?? [], queue: next }));
  const shown = q.items.filter((i) => filter === 'all' || i.status === filter);

  const doImport = async () => {
    setBusy(true);
    try {
      const r = await channelApi.importChallenge(season, text);
      setQueue(r.queue);
      setText('');
      setFilter('pending');
      toast.success(`${r.added} added, ${r.skipped} skipped`, 'Imported');
      for (const e of r.errors.slice(0, 3)) toast.info(e);
    } catch (e) {
      toast.error(e, 'Import failed');
    } finally {
      setBusy(false);
    }
  };
  const readFile = (f: File | undefined) => {
    if (!f) return;
    void f.text().then(setText);
  };
  const write = async () => {
    setConfirmWrite(false);
    setBusy(true);
    try {
      const r = await channelApi.writeChallenge(season, category || undefined);
      setWritten(r);
      if (r.errors.length) toast.error(r.errors.join(' '), 'Not written');
      else toast.success(`${r.cases} questions in ${r.file}`, 'Private test written');
      state.reload();
    } catch (e) {
      toast.error(e);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page ch-page">
      <PageHead
        title="Viewer Challenge"
        sub="Viewers send questions. The ones you approve become a private test no AI has seen."
        actions={
          <>
            <Link to={`/slides/challenge?season=${encodeURIComponent(season)}`} className="btn">
              <Icon.Present /> Present
            </Link>
            <button className="btn primary" disabled={busy || counts.approved === 0} onClick={() => setConfirmWrite(true)}>
              <Icon.Lock /> Make the test ({counts.approved})
            </button>
          </>
        }
      />

      {written && !written.errors.length && (
        <Callout tone="info" icon={<Icon.Lock />}>
          <strong>Private test ready:</strong> {written.cases} questions, never published. <Link to={`/run/new`}>Run it now</Link>
          <span className="muted small" data-dev>
            {' '}
            {written.file} ({written.testId} v{written.version})
          </span>
        </Callout>
      )}

      <div className="ch-bar">
        <Tabs
          value={filter}
          onChange={setFilter}
          tabs={[
            { id: 'pending', label: 'To review', count: counts.pending },
            { id: 'approved', label: 'Approved', count: counts.approved },
            { id: 'rejected', label: 'Rejected', count: counts.rejected },
            { id: 'all', label: 'All', count: counts.all },
          ]}
        />
        <select className="select" value={season} onChange={(e) => setQuery({ season: e.target.value })} aria-label="Season">
          {[...new Set([season, ...(state.data?.seasons ?? [])])].map((s) => (
            <option key={s} value={s}>
              Season {s}
            </option>
          ))}
        </select>
      </div>

      <details className="card ch-more no-broadcast" open={counts.all === 0}>
        <summary>
          <Icon.Upload /> Add questions
        </summary>
        <div className="card-body stack">
          <p className="muted" style={{ margin: 0 }}>
            Export your Google Form as a CSV (Responses, then Download) and choose the file, or paste rows here.
          </p>
          <textarea className="textarea mono" rows={5} value={text} placeholder={SAMPLE} onChange={(e) => setText(e.target.value)} aria-label="Submissions to import" />
          <div className="row wrap" style={{ gap: 8 }}>
            <label className="btn">
              <Icon.Upload /> Choose file
              <input type="file" accept=".csv,.json,.txt,text/csv,application/json" hidden onChange={(e) => readFile(e.target.files?.[0])} />
            </label>
            <button className="btn" disabled={busy || !text.trim()} onClick={() => void doImport()}>
              Import
            </button>
          </div>
          <p className="muted small" style={{ margin: 0 }}>
            Columns: question, answer, answer type (exact, number or choice), name, handle, notes. A JSON list works too. Importing the same file twice skips what you already have. Every question is checked for a missing answer, an answer given away in the question, length, and copies of other questions or your own tests.
          </p>
        </div>
      </details>

      {shown.length === 0 ? (
        <Empty icon={<Icon.Inbox />} title={filter === 'pending' ? 'Nothing to review' : 'Nothing here'} />
      ) : (
        shown.map((i) => <ItemCard key={`${i.id}-${i.status}`} item={i} season={season} onQueue={setQueue} />)
      )}

      <ConfirmDialog
        open={confirmWrite}
        title="Make the private test?"
        confirmLabel="Make the test"
        onCancel={() => setConfirmWrite(false)}
        onConfirm={() => void write()}
        busy={busy}
        body={
          <div className="stack">
            <p>
              Saves {counts.approved} approved question{counts.approved === 1 ? '' : 's'}. Nothing is run and nothing is spent.
              {q.writtenVersion ? ` Version ${q.writtenVersion} was written ${fmtDate(q.writtenAt)}: if anything changed, the version goes up and old results stop counting.` : ''}
            </p>
            <Field label="Category">
              <select className="select" value={category || q.testId.split('.')[0]} onChange={(e) => setCategory(e.target.value)}>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </Field>
            <p className="muted small">
              File: <code>{q.testFile}</code>
            </p>
          </div>
        }
      />
    </div>
  );
}
