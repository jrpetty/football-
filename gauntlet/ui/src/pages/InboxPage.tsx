/**
 * Manual Inbox: one question at a time. Copy it into any chatbot, paste the reply back, done; the rest wait in
 * the list beside it. Polls GET /api/manual every 2 s.
 */
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.ts';
import { copyText, useAsync, useInterval } from '../hooks.ts';
import { Link, pathOf, setQuery, useRoute } from '../router.tsx';
import { useToast } from '../context.tsx';
import { Callout, Empty, ErrorState, PageHead, Seg, SkeletonRows, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtInt, fmtRelative } from '../format.ts';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import type { ContestantView, ManualReply, ManualRequest, RunListItem } from '../types.ts';
import { VisionImage } from '../components/VisionImage.tsx';
import { manualImageUrl } from '../vision.ts';
import { GAMES } from '../../../src/arena/games/index.ts';
import { MANUAL_FAIR_PLAY_REMINDER } from '../../../src/core/fair-play.ts';
import { ImageReplyUpload } from '../gallery/ImageReplyUpload.tsx';
import { ReplyFiles, fileToReplyText } from '../grading/ReplyFiles.tsx';
import { BatchChooser, InboxHeadChip, InboxModelBar, ReassignPanel, choiceKey, isUnspecified } from '../manual-models/InboxModelBar.tsx';
import { mmApi, type ModelCatalog, type PendingChoiceView } from '../manual-models/mmApi.ts';
import { Fold } from './Fold.tsx';

/** Arena games whose seat-swapped pair shares hidden cards (duplicate poker): a remembering chat would leak them. */
const needsFreshChat = (req: ManualRequest) => req.testId.startsWith('arena.') && Boolean(GAMES[req.testId.slice(6)]?.sequentialPairs);
const FRESH_CHAT_WARNING = 'Use a brand-new chat for every decision. Remembering the other game’s cards breaks the duplicate format.';

interface Draft {
  text: string;
  inputTokens: string;
  outputTokens: string;
  reasoningTokens: string;
  costUsd: string;
}
const EMPTY: Draft = { text: '', inputTokens: '', outputTokens: '', reasoningTokens: '', costUsd: '' };
const DRAFT_KEY = 'gauntlet.inbox.drafts';

function loadDrafts(): Record<string, Draft> {
  try {
    return JSON.parse(window.localStorage.getItem(DRAFT_KEY) ?? '{}') as Record<string, Draft>;
  } catch {
    return {};
  }
}
function saveDrafts(d: Record<string, Draft>) {
  try {
    window.localStorage.setItem(DRAFT_KEY, JSON.stringify(d));
  } catch {
    /* ignore */
  }
}

const num = (s: string): number | undefined => {
  if (s.trim() === '') return undefined;
  const n = Number(s);
  return Number.isFinite(n) && n >= 0 ? n : undefined;
};
const badNum = (s: string) => s.trim() !== '' && num(s) === undefined;

/** What kind of reply a waiting question needs, when it isn't simply text ("Question 3", "Day 1", "picture reply"…). */
function kindNotes(req: ManualRequest): string[] {
  return [
    req.label && req.label !== 'response' && req.expects !== 'image' ? req.label : '',
    req.isContinuation ? 'multi-turn' : '',
    req.messages.some((m) => m.images?.length) ? 'has an image' : '',
    req.expects === 'image' ? 'picture reply' : '',
  ].filter(Boolean);
}

/** The question being worked on. */
function RequestCard({
  req,
  color,
  runName,
  draft,
  onDraft,
  onDone,
  autoFocus,
  contestant,
  catalog,
  choice,
  onChoice,
  reloadCatalog,
}: {
  req: ManualRequest;
  contestant?: ContestantView;
  catalog: ModelCatalog | null;
  choice?: PendingChoiceView;
  onChoice: () => void;
  reloadCatalog: () => void;
  color?: string;
  runName?: string;
  draft: Draft;
  onDraft: (d: Draft) => void;
  onDone: (id: string) => void;
  autoFocus: boolean;
}) {
  const toast = useToast();
  const [view, setView] = useState<'new' | 'same'>('new');
  const [copied, setCopied] = useState(false);
  /** Once copied, the next step (submitting) becomes the page's one filled button. */
  const [sent, setSent] = useState(false);
  const [failing, setFailing] = useState(false);
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const copyRef = useRef<HTMLButtonElement>(null);
  const replyRef = useRef<HTMLTextAreaElement>(null);
  const prompt = view === 'same' && req.isContinuation ? req.latestUserMessage : req.combinedPrompt;
  // The Gallery Masterpiece: the reply is a picture, uploaded instead of pasted.
  const picture = req.expects === 'image';
  // Images to attach: with "same chat" only the newest message's; otherwise every image in the conversation.
  const images = req.messages.flatMap((m, mi) => (view === 'same' && req.isContinuation && mi !== req.messages.length - 1 ? [] : (m.images ?? []).map((img, ii) => ({ img, mi, ii }))));

  useEffect(() => {
    if (autoFocus) copyRef.current?.focus({ preventScroll: false });
  }, [autoFocus]);

  const invalid = badNum(draft.inputTokens) || badNum(draft.outputTokens) || badNum(draft.reasoningTokens) || badNum(draft.costUsd);

  const submit = async () => {
    if (!draft.text.trim()) {
      toast.error('Paste the model’s full reply first.', 'Nothing to submit');
      return;
    }
    if (invalid) {
      toast.error('Token counts and cost must be non-negative numbers (or blank).');
      return;
    }
    setBusy(true);
    try {
      const reply: ManualReply = { text: draft.text, inputTokens: num(draft.inputTokens), outputTokens: num(draft.outputTokens), reasoningTokens: num(draft.reasoningTokens), costUsd: num(draft.costUsd) };
      await api.manualSubmit(req.id, reply);
      toast.success(`${req.contestantLabel} · ${req.testName} — graded exactly like an API reply.`, 'Reply recorded');
      onDone(req.id);
    } catch (e) {
      toast.error(e, 'Could not submit');
    } finally {
      setBusy(false);
    }
  };

  const fail = async () => {
    setBusy(true);
    try {
      await api.manualFail(req.id, reason.trim() || undefined);
      toast.info('Recorded as an error for this case.', 'Marked failed');
      onDone(req.id);
    } catch (e) {
      toast.error(e, 'Could not mark failed');
    } finally {
      setBusy(false);
    }
  };

  const hasReply = draft.text.trim() !== '';
  // Still asking which model this is: that comes first, so its button is the filled one.
  const asking = Boolean(catalog) && !choice && isUnspecified(req, contestant);
  const same = view === 'same' && req.isContinuation;

  const copy = async () => {
    if (!(await copyText(prompt))) {
      toast.error('Clipboard unavailable — select the text and copy manually.');
      return;
    }
    setCopied(true);
    setSent(true);
    window.setTimeout(() => setCopied(false), 1600);
    // Coming back from the chatbot, Ctrl+V lands in the reply box (not on touch screens, where it opens the keyboard).
    if (window.matchMedia('(pointer: fine)').matches) replyRef.current?.focus({ preventScroll: true });
  };

  return (
    <article className="card ib-card" aria-label={`${req.contestantLabel}: ${req.testName} ${req.caseId}`}>
      <InboxModelBar req={req} contestant={contestant} color={color} catalog={catalog} choice={choice} onChoice={onChoice} reloadCatalog={reloadCatalog} />

      <div className="ib-what">
        <h2>{req.testName}</h2>
        <span className="muted">{[req.caseId, ...kindNotes(req)].join(' · ')}</span>
        <span className="spacer" />
        <span className="muted nowrap" title={new Date(req.createdAt).toLocaleString()}>
          waiting {fmtRelative(req.createdAt).replace(' ago', '')}
        </span>
      </div>

      {needsFreshChat(req) && (
        <Callout tone="warn" icon={<Icon.Alert />}>
          <b>{FRESH_CHAT_WARNING}</b> The same deals are played in both games of the pairing with the seats swapped, so a chat that remembers one game knows the opponent’s cards in the other.
        </Callout>
      )}

      <div className={cx('ib-steps', picture && 'pic')}>
        <section className="ib-step" aria-label="Step 1: copy the question">
          <h3>
            <span className="ib-n">1</span>
            {picture ? 'Paste into a new chat in any picture-making app' : same ? 'Continue the same chat' : 'Paste into a new chat'}
          </h3>
          {!picture && (
            <p className="ib-rule" role="note">
              <Icon.Lock /> {MANUAL_FAIR_PLAY_REMINDER}
            </p>
          )}
          {req.isContinuation && (
            <Seg
              small
              label="Which prompt to copy"
              value={view}
              onChange={setView}
              options={[
                { value: 'new', label: 'New chat · full conversation', title: 'Includes the system prompt and every earlier turn' },
                { value: 'same', label: 'Same chat · latest message', title: 'Only the newest user message — use when the earlier turns are already in that chat' },
              ]}
            />
          )}
          <div className="ib-box">
            <pre tabIndex={0} aria-label="The question, exactly as it will be copied">
              {prompt}
            </pre>
            <div className="ib-boxfoot muted tnum">{fmtInt(prompt.length)} characters</div>
          </div>
          <button ref={copyRef} type="button" className={cx('btn lg block ib-go', !sent && !hasReply && !asking && 'primary', copied && 'copied')} onClick={() => void copy()}>
            {copied ? <Icon.Check /> : <Icon.Copy />} {copied ? 'Copied' : sent ? 'Copy again' : 'Copy question'}
          </button>
          {images.length > 0 && (
            <div className="ib-images">
              <p>
                <b>Attach {images.length === 1 ? 'this image' : `these ${images.length} images`} to the same message</b>
                <span className="muted"> before you send it: copy and paste, or download and upload.</span>
              </p>
              <div className="vi-row">
                {images.map(({ img, mi, ii }) => (
                  <VisionImage key={`${mi}-${ii}`} src={manualImageUrl(req.id, mi, ii, img)} name={img.name} width={img.width} height={img.height} size="md" actions />
                ))}
              </div>
            </div>
          )}
        </section>

        <section className="ib-step" aria-label="Step 2: paste the reply">
          {picture ? (
            <div className="ib-pic">
              <span className="ib-n">2</span>
              <ImageReplyUpload req={req} onDone={onDone} />
            </div>
          ) : (
            <>
              <h3>
                <span className="ib-n">2</span>
                <label htmlFor={`reply-${req.id}`}>Paste its whole reply here</label>
              </h3>
              <p className="ib-rule">Exactly as the chatbot wrote it.</p>
              <div className="ib-box">
                <textarea
                  ref={replyRef}
                  id={`reply-${req.id}`}
                  placeholder="Paste the reply…"
                  value={draft.text}
                  onChange={(e) => onDraft({ ...draft, text: e.target.value })}
                  onPaste={(e) => {
                    // Pasted files (pictures, games, PDFs…) are added to the reply as files (src/grading/attachments.ts).
                    const files = Array.from(e.clipboardData.files);
                    if (!files.length) return;
                    e.preventDefault();
                    void Promise.all(files.map(fileToReplyText)).then((rs) => {
                      const ok = rs.flatMap((r) => ('text' in r ? [r.text] : []));
                      const bad = rs.flatMap((r) => ('error' in r ? [r.error] : []));
                      if (bad.length) toast.error(bad.join(' '), 'File too big');
                      if (ok.length) onDraft({ ...draft, text: [draft.text.trim(), ...ok].filter(Boolean).join('\n\n') });
                    });
                  }}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) {
                      e.preventDefault();
                      void submit();
                    }
                  }}
                />
                <ReplyFiles text={draft.text} onAdd={(t) => onDraft({ ...draft, text: [draft.text.trim(), t].filter(Boolean).join('\n\n') })} />
              </div>
              <button type="button" className={cx('btn lg block ib-go', (sent || hasReply) && 'primary')} onClick={submit} disabled={busy || !hasReply} title="Ctrl or ⌘ + Enter">
                <Icon.Check /> Submit reply
              </button>
            </>
          )}
        </section>
      </div>

      <div className="ib-foot">
        {failing ? (
          <div className="ib-fail">
            <input className="input" placeholder="What went wrong? (e.g. the chat crashed)" value={reason} onChange={(e) => setReason(e.target.value)} aria-label="Failure reason" autoFocus />
            <button className="btn ghost" onClick={() => setFailing(false)}>
              Cancel
            </button>
            <button className="btn danger" onClick={fail} disabled={busy}>
              Record as failed
            </button>
          </div>
        ) : (
          <>
            {!picture && (
              <Fold title="Token counts and cost" hint="optional" className="ib-usage">
                <div className="ib-usage-grid">
                  {(
                    [
                      ['inputTokens', 'Input tokens'],
                      ['outputTokens', 'Output tokens'],
                      ['reasoningTokens', 'Reasoning tokens'],
                      ['costUsd', 'Cost (USD)'],
                    ] as const
                  ).map(([k, label]) => (
                    <label key={k} className="field">
                      <span className="label">{label}</span>
                      <input className={cx('input tnum', badNum(draft[k]) && 'invalid')} inputMode="decimal" placeholder="unknown" value={draft[k]} onChange={(e) => onDraft({ ...draft, [k]: e.target.value })} />
                    </label>
                  ))}
                </div>
                <p className="muted">Only fill these in if the chat app shows real numbers. Blank tokens are estimated from text length; blank cost is recorded as $0.</p>
              </Fold>
            )}
            <span className="spacer" />
            {runName && (
              <Link to={req.runId.startsWith('arena-') ? pathOf('arena', req.runId) : pathOf('runs', req.runId, 'live')} className="ib-run" title="Open the run this question belongs to">
                {runName}
              </Link>
            )}
            <button className="btn sm ghost" onClick={() => setFailing(true)}>
              Couldn’t get a reply?
            </button>
          </>
        )}
      </div>
    </article>
  );
}

/** One line in the list of waiting questions. */
function QueueRow({ req, color, contestant, choice, current, hasDraft, onOpen }: { req: ManualRequest; color?: string; contestant?: ContestantView; choice?: PendingChoiceView; current: boolean; hasDraft: boolean; onOpen: () => void }) {
  return (
    <button type="button" className="ib-row" aria-current={current || undefined} onClick={onOpen}>
      <ModelMonogram label={choice?.contestantLabel ?? req.contestantLabel} color={color} size="sm" title={choice?.contestantLabel ?? req.contestantLabel} />
      <span className="ib-row-main">
        <b>{req.testName}</b>
        <span className="ib-row-meta">
          <InboxHeadChip req={req} contestant={contestant} choice={choice} />
          {[req.caseId, ...kindNotes(req)].join(' · ')}
          {hasDraft && ' · reply not sent'}
        </span>
      </span>
    </button>
  );
}

export default function InboxPage() {
  const { query } = useRoute();
  const runFilter = query.get('run') ?? '';
  const modelFilter = query.get('model') ?? '';
  const [list, setList] = useState<ManualRequest[] | null>(null);
  const [error, setError] = useState<Error | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const [drafts, setDrafts] = useState<Record<string, Draft>>(loadDrafts);
  const [justDone, setJustDone] = useState(0);
  const meta = useAsync<[ContestantView[], RunListItem[]]>(() => Promise.all([api.contestants().catch(() => []), api.runs().catch(() => [])]), []);
  const colors = useMemo(() => new Map((meta.data?.[0] ?? []).map((c) => [c.id, c.color])), [meta.data]);
  const byId = useMemo(() => new Map((meta.data?.[0] ?? []).map((c) => [c.id, c])), [meta.data]);
  // Copy & paste models: the catalogue, and models picked for prompts that don't name one (src/manual-models/).
  const catalog = useAsync(() => mmApi.catalog(), []);
  const [choices, setChoices] = useState<Map<string, PendingChoiceView>>(new Map());
  const loadChoices = useCallback(() => {
    mmApi
      .choices()
      .then((l) => setChoices(new Map(l.map((c) => [choiceKey(c.runId, c.caseKey), c]))))
      .catch(() => undefined);
  }, []);
  const runNames = useMemo(() => new Map((meta.data?.[1] ?? []).map((r) => [r.id, r.name])), [meta.data]);

  const poll = useCallback(async () => {
    try {
      const l = await api.manualQueue();
      setList([...l].sort((a, b) => a.createdAt.localeCompare(b.createdAt)));
      setError(null);
      loadChoices();
    } catch (e) {
      setError(e instanceof Error ? e : new Error(String(e)));
    }
  }, [loadChoices]);
  useEffect(() => {
    void poll();
  }, [poll]);
  // A prompt of a model made moments ago (e.g. New Run's copy & paste mode) may not be in the model list yet.
  const unknownIds = [...new Set((list ?? []).map((r) => r.contestantId).filter((id) => meta.data && !byId.has(id)))].sort().join(',');
  const reloadedFor = useRef('');
  useEffect(() => {
    if (!unknownIds || reloadedFor.current === unknownIds) return;
    reloadedFor.current = unknownIds;
    meta.reload();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [unknownIds]);
  useInterval(() => void poll(), 2000);

  const filtered = useMemo(() => (list ?? []).filter((r) => (!runFilter || r.runId === runFilter) && (!modelFilter || r.contestantId === modelFilter)), [list, runFilter, modelFilter]);
  const runsInList = useMemo(() => [...new Set((list ?? []).map((r) => r.runId))], [list]);
  const modelsInList = useMemo(() => {
    const m = new Map<string, string>();
    for (const r of list ?? []) m.set(r.contestantId, r.contestantLabel);
    return [...m.entries()];
  }, [list]);

  // The question on the page: the chosen one, else the oldest.
  const current = filtered.find((r) => r.id === openId) ?? filtered[0] ?? null;
  const top = useRef<HTMLDivElement>(null);
  const open = (id: string) => {
    setOpenId(id);
    // On a narrow screen the list sits under the question, so bring the question back into view.
    if (top.current && top.current.getBoundingClientRect().top < 0) top.current.scrollIntoView({ block: 'start' });
  };

  const setDraft = (id: string, d: Draft) =>
    setDrafts((all) => {
      const next = { ...all, [id]: d };
      saveDrafts(next);
      return next;
    });
  const done = (id: string) => {
    setList((l) => (l ?? []).filter((r) => r.id !== id));
    setDrafts((all) => {
      const next = { ...all };
      delete next[id];
      saveDrafts(next);
      return next;
    });
    setOpenId(null);
    setJustDone((n) => n + 1);
  };

  const nameless = filtered.filter((r) => isUnspecified(r, byId.get(r.contestantId)) && !choices.has(choiceKey(r.runId, r.key)));
  const batch = <BatchChooser requests={nameless} catalog={catalog.data ?? null} onDone={loadChoices} reloadCatalog={catalog.reload} />;
  const currentNameless = current !== null && nameless.includes(current);

  return (
    <div className="page dk-page">
      <PageHead title="Copy a question, paste the answer" sub="Test any chatbot by hand. Replies are marked exactly like the automatic ones." />

      {error && !list ? (
        <ErrorState error={error} onRetry={poll} title="Couldn’t load the inbox" />
      ) : !list ? (
        <div className="card pad">
          <SkeletonRows rows={4} h={52} />
        </div>
      ) : !current ? (
        <div className="card">
          <Empty
            icon={<Icon.Inbox />}
            title={list.length ? 'Nothing matches these filters' : justDone ? 'All done' : 'Nothing to paste yet'}
            actions={
              list.length ? (
                <button className="btn" onClick={() => setQuery({ run: null, model: null })}>
                  Clear filters
                </button>
              ) : (
                <Link to="/run/new?copy=1" className="btn primary">
                  <Icon.Copy /> Start a copy &amp; paste test
                </Link>
              )
            }
          >
            {list.length ? 'Other questions are waiting in other runs or models.' : 'Start a copy & paste test and its questions appear here, one at a time.'}
          </Empty>
        </div>
      ) : (
        <div className="ib-layout" ref={top}>
          <div className="ib-main">
            {currentNameless && batch}
            <RequestCard
              key={current.id}
              req={current}
              color={colors.get(current.contestantId)}
              runName={runNames.get(current.runId)}
              draft={drafts[current.id] ?? EMPTY}
              onDraft={(d) => setDraft(current.id, d)}
              onDone={done}
              autoFocus={justDone > 0}
              contestant={byId.get(current.contestantId)}
              catalog={catalog.data ?? null}
              choice={choices.get(choiceKey(current.runId, current.key))}
              onChoice={loadChoices}
              reloadCatalog={catalog.reload}
            />
          </div>
          <aside className="ib-queue" aria-label="Waiting questions">
            <div className="ib-queue-head">
              <h2>
                Waiting <span className="tnum">{filtered.length}</span>
              </h2>
            </div>
            {(runsInList.length > 1 || modelsInList.length > 1 || runFilter || modelFilter) && (
              <div className="ib-filters">
                <select className="select" value={runFilter} onChange={(e) => setQuery({ run: e.target.value || null })} aria-label="Filter by run">
                  <option value="">All runs</option>
                  {runsInList.map((id) => (
                    <option key={id} value={id}>
                      {runNames.get(id) ?? id}
                    </option>
                  ))}
                </select>
                <select className="select" value={modelFilter} onChange={(e) => setQuery({ model: e.target.value || null })} aria-label="Filter by model">
                  <option value="">All models</option>
                  {modelsInList.map(([id, label]) => (
                    <option key={id} value={id}>
                      {label}
                    </option>
                  ))}
                </select>
              </div>
            )}
            <div className="ib-rows">
              {filtered.map((r) => (
                <QueueRow
                  key={r.id}
                  req={r}
                  color={colors.get(r.contestantId)}
                  contestant={byId.get(r.contestantId)}
                  choice={choices.get(choiceKey(r.runId, r.key))}
                  current={r.id === current.id}
                  hasDraft={Boolean(drafts[r.id]?.text.trim())}
                  onOpen={() => open(r.id)}
                />
              ))}
            </div>
            {!currentNameless && batch}
          </aside>
        </div>
      )}

      <div className="dk-folds">
        <Fold title="Fair-play rules" hint="paste exactly as shown, never regenerate, never edit">
          <ul className="dk-list">
            <li>
              Paste each question <strong>exactly as shown</strong>. It already starts with the fair-play rules every model gets, so the chat model is told not to use tools or outside help.
            </li>
            <li>Don’t add instructions, don’t regenerate, don’t edit the reply.</li>
            <li>Use a fresh chat unless the page says to continue the same one, with web search, code tools and memory turned off.</li>
            <li>A pasted reply that says it searched the web or ran code is flagged for you to check in Blind Review.</li>
          </ul>
        </Fold>
        <ReassignPanel catalog={catalog.data ?? null} reloadCatalog={catalog.reload} />
      </div>
    </div>
  );
}
