/** Grader — score a pasted reply against any prompt test case, no run needed. */
import { useEffect, useMemo, useRef, useState } from 'react';
import { api, gradedUrl } from '../api.ts';
import { copyText, useAsync } from '../hooks.ts';
import { Link, pathOf, setQuery, useRoute } from '../router.tsx';
import { useMeta, useToast } from '../context.tsx';
import { Callout, CopyButton, ErrorState, PageHead, Skeleton, SkeletonRows, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { ArtifactView, ScoreBreakdownView } from '../components/ResultInspector.tsx';
import { TranscriptView } from '../components/Transcript.tsx';
import { fmtCost, fmtPct } from '../format.ts';
import type { ContestantView, GradeResult, TestDetail, TestSummary } from '../types.ts';
import { VisionImage } from '../components/VisionImage.tsx';
import { VisionResultPanel } from '../components/VisionResult.tsx';
import { testImageUrl } from '../vision.ts';
import { GameJamShowcase } from '../components/viz/GameJamShowcase.tsx';
import { Fold } from './Fold.tsx';

export default function GradePage() {
  const { query } = useRoute();
  const { cat, categories } = useMeta();
  const toast = useToast();
  const testId = query.get('test') ?? '';
  const caseId = query.get('case') ?? '';
  const lists = useAsync<[TestSummary[], ContestantView[]]>(() => Promise.all([api.tests(), api.contestants().catch(() => [])]), []);
  const [detail, setDetail] = useState<TestDetail | null>(null);
  const [detailErr, setDetailErr] = useState<Error | null>(null);
  const [response, setResponse] = useState('');
  const [vendor, setVendor] = useState('');
  const [grading, setGrading] = useState(false);
  const [result, setResult] = useState<GradeResult | null>(null);

  const promptTests = useMemo(() => (lists.data?.[0] ?? []).filter((t) => t.kind === 'prompt'), [lists.data]);
  const vendors = useMemo(() => [...new Set((lists.data?.[1] ?? []).map((c) => c.vendor).filter(Boolean))], [lists.data]);
  const grouped = useMemo(() => {
    const order = new Map(categories.map((c, i) => [c.id, i]));
    const m = new Map<string, TestSummary[]>();
    for (const t of promptTests) m.set(t.category, [...(m.get(t.category) ?? []), t]);
    return [...m.entries()].sort((a, b) => (order.get(a[0]) ?? 99) - (order.get(b[0]) ?? 99));
  }, [promptTests, categories]);

  useEffect(() => {
    if (!testId) {
      setDetail(null);
      return;
    }
    let alive = true;
    setDetail(null);
    setDetailErr(null);
    api
      .test(testId)
      .then((d) => {
        if (!alive) return;
        setDetail(d);
        if (!caseId && d.rendered[0]) setQuery({ case: d.rendered[0].caseId });
      })
      .catch((e: unknown) => alive && setDetailErr(e instanceof Error ? e : new Error(String(e))));
    return () => {
      alive = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [testId]);

  useEffect(() => setResult(null), [testId, caseId]);

  const rendered = detail?.rendered.find((r) => r.caseId === caseId) ?? null;
  const fullPrompt = rendered ? [rendered.system ? `[System instructions]\n${rendered.system}` : '', ...rendered.turns].filter(Boolean).join('\n\n') : '';
  const scorerType = detail?.definition.kind === 'prompt' ? (detail.definition.cases.find((c) => c.id === caseId)?.scorer ?? detail.definition.scorer).type : null;

  const [copied, setCopied] = useState(false);
  const copy = async () => {
    if (!rendered) return;
    if (await copyText(rendered.turns.length > 1 ? rendered.turns[0]! : fullPrompt)) {
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1600);
    } else toast.error('Clipboard unavailable — select the text and copy manually.');
  };
  // The score lands below the boxes: bring it into view.
  const resultRef = useRef<HTMLElement>(null);
  useEffect(() => {
    if (result) resultRef.current?.scrollIntoView({ block: 'nearest' });
  }, [result]);

  const grade = async () => {
    if (!testId || !caseId || !response.trim()) return;
    setGrading(true);
    try {
      const r = await api.grade({ testId, caseId, response, vendor: vendor.trim() || undefined });
      setResult(r);
    } catch (e) {
      toast.error(e, 'Grading failed');
    } finally {
      setGrading(false);
    }
  };

  return (
    <div className="page dk-page">
      <PageHead title="Grade one answer" sub="Paste any reply and see its score. Nothing here counts on the leaderboard." />

      {lists.error && !lists.data ? (
        <ErrorState error={lists.error} onRetry={lists.reload} />
      ) : (
        <section className="card ib-card">
          <div className="ib-steps">
            <div className="ib-step">
              <h3>
                <span className="ib-n">1</span> Pick a question
              </h3>
              <div className="gd-pick">
                <select className="select" value={testId} onChange={(e) => setQuery({ test: e.target.value || null, case: null })} aria-label="Test">
                  <option value="">Choose a test…</option>
                  {grouped.map(([c, ts]) => (
                    <optgroup key={c} label={cat(c).name}>
                      {ts.map((t) => (
                        <option key={t.id} value={t.id}>
                          {t.name}
                        </option>
                      ))}
                    </optgroup>
                  ))}
                </select>
                <select className="select" value={caseId} onChange={(e) => setQuery({ case: e.target.value || null })} disabled={!detail} aria-label="Question">
                  {!detail && <option value="">Question</option>}
                  {(detail?.rendered ?? []).map((r) => (
                    <option key={r.caseId} value={r.caseId}>
                      {r.caseId}
                    </option>
                  ))}
                </select>
              </div>
              {detailErr ? (
                <Callout tone="bad">{detailErr.message}</Callout>
              ) : testId && !rendered ? (
                <SkeletonRows rows={4} h={40} />
              ) : (
                <>
                  {rendered && rendered.turns.length > 1 && <p className="ib-rule">{rendered.turns.length} messages: paste them one at a time into the same chat.</p>}
                  {(rendered?.images?.length ?? 0) > 0 && <p className="ib-rule">Attach the image with the question.</p>}
                  <div className="ib-box">
                    {!rendered ? (
                      <p className="gd-empty">The exact question appears here, ready to copy.</p>
                    ) : (
                      <div className="gd-turns">
                        {rendered.system && (
                          <Fold title="System prompt" hint="included when you copy">
                            <pre>{rendered.system}</pre>
                          </Fold>
                        )}
                        {rendered.turns.map((turn, i) => (
                          <div key={i}>
                            {rendered.turns.length > 1 && (
                              <div className="gd-turn">
                                <b>Message {i + 1}</b>
                                <CopyButton text={turn} label={`Copy message ${i + 1}`} />
                              </div>
                            )}
                            {(rendered.images ?? [])
                              .filter((img) => img.turn === i)
                              .map((img) => (
                                <VisionImage key={img.file} src={img.path ? testImageUrl(img.path) : ''} name={img.file.split('/').pop() ?? img.file} size="fill" actions caption="Send this image to the model together with the text below." className="grade-image" />
                              ))}
                            <pre>{turn}</pre>
                          </div>
                        ))}
                      </div>
                    )}
                    <div className="ib-boxfoot muted">{scorerType ? `Marked by: ${scorerType}` : 'Simulations need a live model, so they aren’t in the list.'}</div>
                  </div>
                  <button type="button" className={cx('btn lg block', copied && 'copied', 'ib-go')} disabled={!rendered} onClick={() => void copy()}>
                    {copied ? <Icon.Check /> : <Icon.Copy />} {copied ? 'Copied' : rendered && rendered.turns.length > 1 ? 'Copy message 1' : 'Copy question'}
                  </button>
                </>
              )}
            </div>

            <div className="ib-step">
              <h3>
                <span className="ib-n">2</span> <label htmlFor="g-reply">Paste the reply</label>
              </h3>
              <input className="input" list="g-vendors" placeholder="Which company’s model? (optional)" title="Judges from the same company are left out" aria-label="Company behind the model (optional): its own judges are left out" value={vendor} onChange={(e) => setVendor(e.target.value)} />
              <datalist id="g-vendors">
                {vendors.map((v) => (
                  <option key={v} value={v} />
                ))}
              </datalist>
              <div className="ib-box">
                <textarea
                  id="g-reply"
                  placeholder="Paste the whole reply, exactly as the model wrote it…"
                  value={response}
                  onChange={(e) => setResponse(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) {
                      e.preventDefault();
                      void grade();
                    }
                  }}
                />
              </div>
              <button className="btn lg block primary ib-go" onClick={grade} disabled={grading || !testId || !caseId || !response.trim()} title="Ctrl or ⌘ + Enter">
                <Icon.Target /> {grading ? 'Grading…' : 'Grade it'}
              </button>
            </div>
          </div>
        </section>
      )}

      {grading && !result && (
        <div className="card pad">
          <Skeleton h={60} />
        </div>
      )}
      {result && (
        <section className="card gd-result" ref={resultRef}>
          <div className={cx('gd-hero', result.outcome.score === null ? 'none' : result.outcome.passed ? 'pass' : 'fail')}>
            <span className="gd-score">{result.outcome.score === null ? '—' : fmtPct(result.outcome.score)}</span>
            <div>
              <p className="gd-verdict">
                {result.outcome.passed ? <Icon.Check /> : result.outcome.score === null ? <Icon.Eye /> : <Icon.X />}
                {result.outcome.pendingHuman ? 'Needs a human' : result.outcome.passed === null ? 'Not graded' : result.outcome.passed ? 'Passed' : 'Failed'}
              </p>
              <h2>{result.outcome.summary || '—'}</h2>
              <p className="muted">
                {testId} · {caseId} · judge cost {fmtCost(result.judgeCostUsd)} · grade {result.gradeId}
              </p>
            </div>
            <Link to={pathOf('tests', testId)} className="btn">
              View test
            </Link>
          </div>
          <div className="card-body stack loose">
            {(result.rendered.images?.length ?? 0) > 0 && (
              <VisionResultPanel images={(result.rendered.images ?? []).map((img) => ({ name: img.file.split('/').pop() ?? img.file, mediaType: 'image/png', path: img.path }))} detail={result.outcome.detail ?? {}} passed={result.outcome.passed} />
            )}
            {result.outcome.detail?.gameJam !== undefined && (
              <GameJamShowcase
                eyebrowPrefix="Grader"
                result={{ key: result.gradeId, runId: '', contestantId: 'pasted', testId, testVersion: '', testHash: '', contestantHash: '', caseId, repeat: 0, status: 'ok', score: result.outcome.score, passed: result.outcome.passed, summary: result.outcome.summary, scoreDetail: result.outcome.detail, metrics: { wallMs: 0, ttftMs: null, apiCalls: 0, inputTokens: 0, outputTokens: 0, reasoningTokens: 0, cachedInputTokens: 0, costUsd: 0, judgeCostUsd: result.judgeCostUsd, outputTokensPerSec: null, retries: 0, responseChars: 0 }, artifacts: result.artifacts, startedAt: '', finishedAt: '' }}
                urlFor={gradedUrl}
                names={new Map((lists.data?.[1] ?? []).map((c) => [c.id, c.label]))}
              />
            )}
            <ScoreBreakdownView
              d={(result.rendered.images?.length ?? 0) > 0 ? { ...result.outcome.detail, extracted: undefined, expected: undefined } : { ...(result.outcome.detail ?? {}), gameJam: undefined }}
              passed={result.outcome.passed}
              names={new Map((lists.data?.[1] ?? []).map((c) => [c.id, c.label]))}
            />
            {result.artifacts.length > 0 && (
              <div className="stack">
                <div className="mini-title">Artifacts</div>
                {result.artifacts.map((a) => (
                  <ArtifactView key={a.file} art={a} url={gradedUrl(a.file)} />
                ))}
              </div>
            )}
            {result.judgeTranscript.length > 0 && (
              <Fold title="Judge transcript" hint={`${result.judgeTranscript.length} call${result.judgeTranscript.length === 1 ? '' : 's'}`}>
                <TranscriptView entries={result.judgeTranscript} />
              </Fold>
            )}
          </div>
        </section>
      )}

      <p className="dk-foot">
        Same checks and same judge panel as a real run. To record results instead, add a copy &amp; paste model on the <Link to="/models">Models</Link> page and include it in a <Link to="/run/new">run</Link>.
      </p>
    </div>
  );
}
