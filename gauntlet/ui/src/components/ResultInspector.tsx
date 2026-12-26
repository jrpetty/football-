/** Drawer listing one contestant's cases for one test; clicking a case loads the full result. */
import { useEffect, useMemo, useState } from 'react';
import { api, artifactUrl } from '../api.ts';
import type { ArtifactRef, CaseResult, CaseResultLite, ScoreDetail } from '../types.ts';
import { fmtBytes, fmtCost, fmtMs, fmtRate, fmtScore, fmtTokens, prettyJson } from '../format.ts';
import { CopyButton, Drawer, ErrorState, ResultStatusBadge, ScorePill, SkeletonRows, Tabs, cx } from './ui.tsx';
import { ReplayPlayer } from './ReplayPlayer.tsx';
import { TranscriptView } from './Transcript.tsx';
import { Icon } from './icons.tsx';
import { useViewerCaption } from '../context.tsx';
import { VisionResultPanel, resultImages } from './VisionResult.tsx';
import { useRoute } from '../router.tsx';
import { CaseVisualPanel } from './viz/CaseVisualPanel.tsx';
import { OpenCloseUp } from '../business/docs/people-money/OpenCloseUp.tsx';
import { ArtifactShowcase, showcaseArtifact } from './viz/ArtifactShowcase.tsx';
import { Jargon } from './clarity/Jargon.tsx';
import { plainAttempt, plainCaseName, plainCheck, plainKey, plainValue } from './clarity/plain.ts';
import { ModelBadge } from './viz/ModelBadge.tsx';
import { AboutTestPanel } from './ExplainerCard.tsx';
import { GalleryResultPanel } from './viz/GalleryResultPanel.tsx';
import { briefForCase, isGalleryTest } from './viz/galleryModel.ts';
import { LadderPanel, type LadderContestant } from './viz/LadderPanel.tsx';
import { ladderLevel } from '../../../src/core/ladders.ts';
import { isLadderTest } from '../ladders.ts';
import { InspectorGrading, InspectorSummary } from '../grading/InspectorGrading.tsx';
import { UniversalViewer } from './viewer/UniversalViewer.tsx';
import { outputFilesFor, primaryFile } from './viewer/outputFiles.ts';

export interface InspectorTarget {
  testId: string;
  testName: string;
  contestantId: string;
  contestantLabel: string;
  contestantColor: string;
}

type Tab = 'overview' | 'transcript' | 'artifacts' | 'replay';

export function ArtifactView({ runId, art, height = 420, url: urlOverride }: { runId?: string; art: ArtifactRef; height?: number; url?: string }) {
  const url = urlOverride ?? (runId ? artifactUrl(runId, art.file) : '');
  return (
    <figure className="artifact">
      <figcaption>
        <span className="badge outline">{art.kind.toUpperCase()}</span>
        <span className="ellipsis" style={{ fontWeight: 600 }}>
          {art.name}
        </span>
        <span className="muted">{fmtBytes(art.bytes)}</span>
        <span className="spacer" />
        {url && (
          <a className="btn xs" href={url} target="_blank" rel="noreferrer noopener">
            <Icon.External /> Open
          </a>
        )}
      </figcaption>
      {!url ? (
        <div className="chart-empty">Artifact unavailable.</div>
      ) : art.kind === 'html' ? (
        <iframe title={art.name} src={url} sandbox="allow-scripts" style={{ height }} loading="lazy" referrerPolicy="no-referrer" />
      ) : art.kind === 'svg' || art.kind === 'png' ? (
        <div className="artifact-img">
          <img src={url} alt={art.name} loading="lazy" />
        </div>
      ) : (
        <div className="chart-empty">
          <a href={url} target="_blank" rel="noreferrer noopener">
            View {art.kind} file
          </a>
        </div>
      )}
    </figure>
  );
}

function Breakdown({ r, names }: { r: CaseResult; names?: Map<string, string> }) {
  return <ScoreBreakdownView d={r.scoreDetail ?? {}} passed={r.passed} humanScores={r.humanScores} names={names} />;
}

export function ScoreBreakdownView({ d, passed, humanScores, names }: { d: ScoreDetail; passed: boolean | null; humanScores?: CaseResult['humanScores']; names?: Map<string, string> }) {
  const r = { passed, humanScores };
  const known = new Set(['extracted', 'expected', 'formatOk', 'items', 'judge', 'notes']);
  // A structured key (a whole invoice, a plan) is data for the marker, not something to read first.
  const simple = d.expected === undefined || d.expected === null || typeof d.expected !== 'object';
  const extra = Object.entries(d).filter(([k, v]) => !known.has(k) && v !== undefined);
  return (
    <div className="stack loose">
      {simple && (d.extracted !== undefined || d.expected !== undefined) && (
        <div className="grid cols-2 answer-compare">
          <div>
            <h4>The model’s answer</h4>
            <pre className={cx('code', r.passed ? 'ok-border' : 'bad-border')}>{d.extracted ?? '—'}</pre>
            {d.formatOk === false && <div className="warn-text" style={{ fontSize: '0.8rem', marginTop: 6 }}>The model didn’t use the answer format it was asked for, so Gauntlet had to look for the answer.</div>}
          </div>
          <div>
            <h4>The correct answer</h4>
            <pre className="code">{prettyJson(d.expected) || '—'}</pre>
          </div>
        </div>
      )}
      {d.items && d.items.length > 0 && (
        <div>
          <h4>
            {d.items.filter((i) => i.passed).length} of {d.items.length} checks passed
          </h4>
          <ul className="checklist">
            {d.items.map((it, i) => (
              <li key={i} className={it.passed ? 'pass' : 'fail'}>
                <span className="ck" aria-label={it.passed ? 'passed' : 'failed'}>
                  {it.passed ? '✓' : '✕'}
                </span>
                <span className="ck-label">{plainCheck(it.label)}</span>
                {typeof it.score === 'number' && <span className="muted tnum">{fmtScore(it.score)}</span>}
                {it.detail && <span className="ck-detail">{it.detail}</span>}
              </li>
            ))}
          </ul>
        </div>
      )}
      {d.judge && d.judge.length > 0 && (
        <div>
          <h4>AI judges</h4>
          <div className="stack tight">
            {d.judge.map((j, i) => (
              <div key={i} className="judge-card">
                <div className="row">
                  <strong style={{ fontSize: '0.88rem' }}>{names?.get(j.contestantId) ?? j.contestantId}</strong>
                  <span className="badge outline">judge</span>
                  {j.label && <span className="badge outline">{j.label}</span>}
                  <span className="spacer" />
                  <ScorePill score={j.score} />
                </div>
                <p>{j.rationale}</p>
              </div>
            ))}
          </div>
        </div>
      )}
      {r.humanScores && r.humanScores.length > 0 && (
        <div>
          <h4>Marked by people</h4>
          <div className="chip-list">
            {r.humanScores.map((h, i) => (
              <span key={i} className="chip pill" title={h.note}>
                {h.rater}: {(h.score * 10).toFixed(1)}/10
              </span>
            ))}
          </div>
        </div>
      )}
      {d.notes && (
        <div className="callout plain">
          <Icon.Info />
          <div>{d.notes}</div>
        </div>
      )}
      {!simple && (
        <details className="insp-more">
          <summary>Raw answer and answer key</summary>
          <div className="grid cols-2">
            <div>
              <h4>What was read from the reply</h4>
              <pre className="code">{d.extracted ?? 'The reply was marked directly.'}</pre>
            </div>
            <div>
              <h4>Answer key</h4>
              <pre className="code">{prettyJson(d.expected) || '—'}</pre>
            </div>
          </div>
        </details>
      )}
      {extra.length > 0 && (
        <details className="insp-more">
          <summary>How the marker worked it out</summary>
          <dl className="kv">
            {extra.map(([k, v]) => (
              <div key={k} style={{ display: 'contents' }}>
                <dt>
                  <Jargon dev={k} plain={plainKey(k)} />
                </dt>
                <dd className="mono">
                  <Jargon dev={typeof v === 'object' ? JSON.stringify(v) : String(v)} plain={plainValue(k, v)} />
                </dd>
              </div>
            ))}
          </dl>
        </details>
      )}
    </div>
  );
}

/** Time, length and cost in one line; everything else that was measured is a click away. */
function Metrics({ r }: { r: CaseResult }) {
  const m = r.metrics;
  const more: Array<[string, string]> = [
    ['Wait before the first word', fmtMs(m?.ttftMs)],
    ['Writing speed', fmtRate(m?.outputTokensPerSec)],
    ['Text read (tokens)', fmtTokens(m?.inputTokens)],
    ['Of which remembered from before', fmtTokens(m?.cachedInputTokens)],
    ['Text written (tokens)', fmtTokens(m?.outputTokens)],
    ['Of which thinking', fmtTokens(m?.reasoningTokens)],
    ['Reply length', `${(m?.responseChars ?? 0).toLocaleString()} characters`],
    ['Calls to the model', String(m?.apiCalls ?? '—')],
    ['Retries', String(m?.retries ?? 0)],
    ['AI judges’ cost', fmtCost(m?.judgeCostUsd)],
  ];
  return (
    <div>
      <dl className="insp-facts">
        <div>
          <dt>Time</dt>
          <dd>{fmtMs(m?.wallMs)}</dd>
        </div>
        <div>
          <dt>Cost</dt>
          <dd>{fmtCost(m?.costUsd)}</dd>
        </div>
        <div>
          <dt>Written</dt>
          <dd>{fmtTokens(m?.outputTokens)} tokens</dd>
        </div>
      </dl>
      <details className="insp-more" data-dev>
        <summary>All measurements</summary>
        <dl className="kv">
          {more.map(([k, v]) => (
            <div key={k} style={{ display: 'contents' }}>
              <dt>{k}</dt>
              <dd className="tnum">{v}</dd>
            </div>
          ))}
        </dl>
        <p className="insp-print">
          <span className="mono">
            {r.testId}@{r.testVersion} · test {r.testHash?.slice(0, 12)} · model settings {r.contestantHash?.slice(0, 12)}
            {r.seed !== undefined ? ` · seed ${r.seed}` : ''}
          </span>
          <CopyButton text={r.key} label="Copy key" />
        </p>
      </details>
    </div>
  );
}

function ResultDetail({ runId, lite, names, target }: { runId: string; lite: CaseResultLite; names?: Map<string, string>; target?: InspectorTarget | null }) {
  const [res, setRes] = useState<CaseResult | null>(null);
  const [err, setErr] = useState<Error | null>(null);
  const [tab, setTab] = useState<Tab>('overview');
  const [nonce, setNonce] = useState(0);
  // Deep links from the Studio open a replay at a given step (?step=14).
  const stepQ = Number(useRoute().query.get('step'));
  const startStep = Number.isFinite(stepQ) && stepQ > 0 ? stepQ : undefined;

  useEffect(() => {
    let alive = true;
    setRes(null);
    setErr(null);
    api
      .result(runId, lite.key)
      .then((r) => alive && setRes(r))
      .catch((e: unknown) => alive && setErr(e instanceof Error ? e : new Error(String(e))));
    return () => {
      alive = false;
    };
  }, [runId, lite.key, nonce]);

  useEffect(() => {
    setTab(lite.hasReplay ? 'replay' : 'overview');
  }, [lite.key, lite.hasReplay]);

  if (err) return <ErrorState error={err} onRetry={() => setNonce((n) => n + 1)} title="Couldn’t load this result" />;
  if (!res) return <SkeletonRows rows={8} h={34} />;

  // Every file the result produced, for the universal viewer (the replay and transcript have their own tabs).
  const files = outputFilesFor(res, { runId }).filter((f) => f.id !== 'replay' && f.id !== 'transcript' && f.id !== 'reply');
  const images = resultImages(res);
  const gallery = isGalleryTest(res.testId);
  const showcase = !gallery && !!showcaseArtifact(res) && (res.scoreDetail?.items?.length ?? 0) > 0;
  return (
    <div className="stack loose">
      <div className="result-head">
        <ScorePill score={res.score} status={res.status} mode="pct" />
        {res.status !== 'ok' && <ResultStatusBadge status={res.status} summary={res.summary} />}
        <span className="result-summary">{res.summary || '—'}</span>
      </div>
      {res.error && (
        <div className="callout bad">
          <Icon.Alert />
          <div>
            <strong>Error:</strong> {res.error}
          </div>
        </div>
      )}
      {res.scoreDetail?.integrity && (
        <div className={cx('callout', res.scoreDetail.integrity.verdict === 'cheating' ? 'bad' : 'warn')} role="alert">
          <Icon.Alert />
          <div>
            <strong>{res.scoreDetail.integrity.verdict === 'cheating' ? 'Fair-play violation — scored 0' : 'Possible outside help — flagged for review'}:</strong> the reply {res.scoreDetail.integrity.rule}.{' '}
            <span className="mono">“{res.scoreDetail.integrity.excerpt}”</span>
          </div>
        </div>
      )}
      <Tabs
        value={tab}
        onChange={setTab}
        tabs={[
          { id: 'overview', label: 'Marking' },
          { id: 'transcript', label: 'Full conversation' },
          { id: 'artifacts', label: 'Files', count: files.length, hidden: files.length === 0 },
          { id: 'replay', label: 'Replay', hidden: !res.replay },
        ]}
      />
      {tab === 'overview' && (
        <>
          <CaseVisualPanel res={res} modelLabel={target?.contestantLabel} names={names} />
          <OpenCloseUp testId={res.testId} caseId={res.caseId} contestantId={res.contestantId} runId={runId} />
          {gallery && <GalleryResultPanel res={res} modelLabel={target?.contestantLabel} modelColor={target?.contestantColor} names={names} manual={res.transcript?.some((t) => t.rawStopReason === 'manual')} />}
          {images.length > 0 && <VisionResultPanel images={images} detail={res.scoreDetail ?? {}} passed={res.passed} />}
          {showcase && <ArtifactShowcase runId={runId} result={res} testId={res.testId} caseId={res.caseId} names={names} />}
          {gallery ? (
            <ScoreBreakdownView d={{ notes: res.scoreDetail?.notes }} passed={res.passed} humanScores={res.humanScores} names={names} />
          ) : showcase ? (
            <ScoreBreakdownView d={{ ...res.scoreDetail, items: undefined, judge: undefined, consoleErrors: undefined, gameJam: undefined }} passed={res.passed} humanScores={res.humanScores} names={names} />
          ) : images.length > 0 ? (
            <ScoreBreakdownView d={{ ...res.scoreDetail, extracted: undefined, expected: undefined }} passed={res.passed} humanScores={res.humanScores} names={names} />
          ) : (
            <Breakdown r={res} names={names} />
          )}
          <InspectorGrading res={res} />
          <Metrics r={res} />
        </>
      )}
      {tab === 'transcript' && <TranscriptView entries={res.transcript ?? []} />}
      {tab === 'artifacts' && <UniversalViewer files={files} activeId={primaryFile(files)} height={560} />}
      {tab === 'replay' && res.replay && (
        <ReplayPlayer
          key={startStep ?? 0}
          replay={res.replay}
          startStep={startStep}
          context={{
            testName: target?.testName ?? res.testId,
            modelLabel: target?.contestantLabel ?? res.contestantId,
            modelColor: target?.contestantColor,
            seed: res.seed,
            caseId: res.caseId,
            summary: res.summary,
            score: res.score,
            detail: res.scoreDetail,
          }}
        />
      )}
    </div>
  );
}

export function ResultInspector({
  runId,
  target,
  results,
  initialKey,
  onClose,
  onSelectKey,
  names,
  contestants,
}: {
  runId: string;
  target: InspectorTarget | null;
  results: CaseResultLite[];
  initialKey?: string | null;
  onClose: () => void;
  onSelectKey?: (key: string | null) => void;
  /** contestant id → label, used to name judges. */
  names?: Map<string, string>;
  /** Every contestant of the run (difficulty ladders: all models on one picture). */
  contestants?: LadderContestant[];
}) {
  const rows = useMemo(
    () => (target ? results.filter((r) => r.testId === target.testId && r.contestantId === target.contestantId).sort((a, b) => a.caseId.localeCompare(b.caseId) || a.repeat - b.repeat) : []),
    [results, target],
  );
  const [key, setKey] = useState<string | null>(initialKey ?? null);
  useEffect(() => {
    setKey(initialKey && rows.some((r) => r.key === initialKey) ? initialKey : rows[0]?.key ?? null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [target?.testId, target?.contestantId]);

  const selected = rows.find((r) => r.key === key) ?? null;
  useViewerCaption(
    target ? `${target.contestantLabel} on “${target.testName}”: every question it was asked, the score it earned and the full conversation, exactly as recorded.` : null,
    target ? 'Scores 0–100 per attempt · judges and checks shown under “Marking”' : undefined,
  );
  const tries = rows.reduce((n, r) => Math.max(n, r.repeat + 1), 1);
  const scored = rows.filter((r) => typeof r.score === 'number');
  const mean = scored.length ? scored.reduce((s, r) => s + (r.score as number), 0) / scored.length : null;
  const randomMean = useMemo(() => {
    if (!target) return null;
    const base = results.filter((r) => r.testId === target.testId && /(^|[-_.])(random|baseline)([-_.]|$)/i.test(r.contestantId) && typeof r.score === 'number');
    return base.length ? base.reduce((s, r) => s + (r.score as number), 0) / base.length : null;
  }, [results, target]);

  return (
    <Drawer
      open={!!target}
      onClose={onClose}
      width={1240}
      title={
        <span className="row" style={{ gap: 10, flexWrap: 'wrap' }}>
          {target?.testName}
          {target && <ModelBadge label={target.contestantLabel} color={target.contestantColor} size="sm" />}
        </span>
      }
      sub={
        target && (
          <>
            <span title={target.testId}>{`${rows.length} ${rows.length === 1 ? 'answer' : 'answers'}, average ${mean === null ? '—' : Math.round(mean * 100)} out of 100`}</span>
          </>
        )
      }
    >
      {target && <AboutTestPanel testId={target.testId} model={{ label: target.contestantLabel, color: target.contestantColor, score: mean }} randomScore={randomMean} />}
      {target && isLadderTest(target.testId) && (
        <details className="dl-panel" open>
          <summary>How high each model climbed the difficulty ladder</summary>
          <LadderPanel
            runId={runId}
            showHead={false}
            testId={target.testId}
            results={results}
            contestants={contestants ?? [{ id: target.contestantId, label: target.contestantLabel, color: target.contestantColor }]}
            highlight={selected ? (ladderLevel(selected.caseId) ?? undefined) : undefined}
          />
        </details>
      )}
      {target && <InspectorSummary runId={runId} testId={target.testId} contestantId={target.contestantId} label={target.contestantLabel} color={target.contestantColor} />}
      <div className="inspector">
        <div className="insp-list" role="listbox" aria-label="Cases">
          {rows.length === 0 && <div className="chart-empty">No results for this cell.</div>}
          {rows.map((r) => (
            <button
              key={r.key}
              type="button"
              role="option"
              aria-selected={r.key === key}
              className={cx('insp-item', r.key === key && 'active')}
              onClick={() => {
                setKey(r.key);
                onSelectKey?.(r.key);
              }}
            >
              <div className="row" style={{ gap: 8 }}>
                <span className="insp-case" title={r.caseId}>
                  {isGalleryTest(r.testId) && briefForCase(r.caseId) ? `No. ${briefForCase(r.caseId)!.n} · ${briefForCase(r.caseId)!.title}` : plainCaseName(r.caseId)}
                  {tries > 1 && <small> {plainAttempt(r.repeat)}</small>}
                </span>
                <span className="spacer" />
                {r.hasReplay && <Icon.Play className="insp-play" aria-label="Has a replay" />}
                <ScorePill score={r.score} status={r.status} />
              </div>
              <div className="insp-sum">{r.summary || '—'}</div>
            </button>
          ))}
        </div>
        <div className="insp-detail">{selected ? <ResultDetail key={selected.key} runId={runId} lite={selected} names={names} target={target} /> : <div className="chart-empty">Select a case.</div>}</div>
      </div>
    </Drawer>
  );
}
