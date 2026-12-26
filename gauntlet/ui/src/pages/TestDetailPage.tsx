import { useState } from 'react';
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, navigate, pathOf } from '../router.tsx';
import { useMeta, useToast, useViewerCaption } from '../context.tsx';
import { ConfirmDialog, CopyButton, ErrorState, HashTag, LoadingPage, PageHead, Switch, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { SourceBadge } from './TestsPage.tsx';
import { fmtInt, fmtTokens, prettyJson } from '../format.ts';
import type { ScorerSpec, TestDetail } from '../types.ts';
import { Jargon } from '../components/clarity/Jargon.tsx';
import { plainCaseName } from '../components/clarity/plain.ts';
import { CaseImages, VisionBadge } from '../components/VisionImage.tsx';
import { AboutTest, TestHero } from '../components/ExplainerCard.tsx';
import { LadderTestCard } from '../components/viz/LadderTestCard.tsx';
import { LevelCloseUpLauncher } from '../components/viz/LevelCloseUpLauncher.tsx';
import { isLadderTest } from '../ladders.ts';
import { CaseCloseUpHost, CaseExampleButton } from '../components/viz/CaseCloseUpLauncher.tsx';

export function describeScorer(s: ScorerSpec | undefined): string {
  if (!s) return '—';
  switch (s.type) {
    case 'exact':
      return `Exact match on the FINAL ANSWER line (normalise: ${s.normalize ?? 'trim'}).`;
    case 'number':
      return `Numeric match on the FINAL ANSWER line${s.tolerance ? ` within ${s.relative ? `${s.tolerance * 100}% relative` : `±${s.tolerance}`}` : ' (exact)'}.`;
    case 'choice':
      return 'Multiple choice: the letter on the FINAL ANSWER line.';
    case 'regex':
      return `Regular expression ${s.pattern ? `/${s.pattern}/${s.flags ?? ''}` : '(from each case)'} against ${s.fullText ? 'the full response' : 'the FINAL ANSWER line'}.`;
    case 'contains':
      return `Keyword presence over the full response${s.caseSensitive ? ' (case-sensitive)' : ''}.`;
    case 'sql':
      return `One SQLite query, run read-only on the live database and ${Math.max(0, s.databases.length - 1)} hidden copies; each scores the share of result rows matching the reference query (numbers ±${s.tolerance ?? 0.01}, order only when asked).`;
    case 'constraints':
      return `Machine-checked constraints; ${s.allOrNothing ? 'all must pass' : 'partial credit = fraction satisfied'}.`;
    case 'json':
      return `Structured JSON; ${s.allOrNothing ? 'all-or-nothing: every expected field must be exact' : 'partial credit per expected leaf field'}${s.unorderedArrays ? ', arrays unordered' : ''}${s.numberTolerance ? `, numbers ±${s.numberTolerance}` : ''}.`;
    case 'code-js':
      return `Generated JavaScript is executed against hidden unit tests in a sandbox (timeout ${s.timeoutMs ?? 2000} ms).`;
    case 'judge':
      return `LLM judge panel against a fixed rubric${s.passThreshold ? `; pass ≥ ${s.passThreshold}` : ''}.`;
    case 'judge-classify':
      return `LLM judge panel classifies the reply into ${s.labels.length} labels, each mapped to a score.`;
    case 'artifact':
      return `Extracts a ${s.format.toUpperCase()} artifact, runs ${s.checks?.length ?? 0} automated checks${s.rubric ? `, then a judge (weight ${s.judgeWeight ?? 0.5})` : ''}.`;
    case 'human':
      return 'Scored by humans in Blind Review (0–10).';
    case 'ladder':
      return s.answer === 'plan'
        ? 'Horizon ladder: the plan is replayed move by move; the proven minimum scores 1, a longer plan that solves it scores at most 0.25.'
        : s.answer === 'grid'
          ? 'Horizon ladder: the whole grid after FINAL ANSWER must match the unique solution (all or nothing).'
          : 'Horizon ladder: the exact whole number on the FINAL ANSWER line (any size, compared digit by digit).';
    case 'verifier':
      return `Checker "${s.verifier}": the JSON answer is replayed against the hidden facts of the case. Plans: a broken rule scores 0, the proven best 1, a workable but worse plan under 0.5; exact answers: share of checks right. Two answers in one reply score 0.`;
  }
}

function ExpectedView({ value }: { value: unknown }) {
  if (value === undefined) return <pre className="code">— (judged / human-scored)</pre>;
  const isConstraints = Array.isArray(value) && value.length > 0 && value.every((v) => v && typeof v === 'object' && 'check' in (v as object));
  if (isConstraints)
    return (
      <ul className="constraint-chips">
        {(value as Array<Record<string, unknown>>).map((c, i) => (
          <li key={i}>
            <b className="mono">{String(c.check)}</b>
            {Object.entries(c)
              .filter(([k]) => k !== 'check')
              .map(([k, v]) => (
                <span key={k}>
                  {k} <code>{Array.isArray(v) ? v.join(', ') : String(v)}</code>
                </span>
              ))}
          </li>
        ))}
      </ul>
    );
  return <pre className="code">{prettyJson(value)}</pre>;
}

export default function TestDetailPage({ testId }: { testId: string }) {
  useViewerCaption('One test up close: what the models are asked, how the answers are checked, and the exact prompts every model receives.', 'Answer keys stay hidden unless revealed');
  const { cat } = useMeta();
  const toast = useToast();
  const state = useAsync<TestDetail>(() => api.test(testId), [testId]);
  const [showKey, setShowKey] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);

  if (state.loading && !state.data) return <LoadingPage />;
  if (state.error && !state.data) return <ErrorState error={state.error} onRetry={state.reload} title="Couldn’t load this test" />;
  const d = state.data;
  if (!d) return null;
  const def = d.definition;
  const sum = d.summary;
  const info = cat(def.category);
  const isProgram = def.kind === 'program';
  const allPrompts = d.rendered.map((r) => `### ${r.caseId}\n${r.system ? `[system]\n${r.system}\n\n` : ''}${r.turns.map((t, i) => (r.turns.length > 1 ? `[turn ${i + 1}]\n${t}` : t)).join('\n\n')}`).join('\n\n');

  const remove = async () => {
    setBusy(true);
    try {
      await api.deleteTest(testId);
      toast.success(`Deleted ${def.name}.`);
      navigate('/tests');
    } catch (e) {
      toast.error(e, 'Could not delete');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page td">
      <PageHead
        eyebrow={
          <span className="row" style={{ gap: 6 }}>
            <Link to="/tests">Test library</Link>
            <Icon.ChevronRight style={{ width: 12, height: 12 }} />
            <Link to={`/tests?cat=${encodeURIComponent(def.category)}`}>{info.name}</Link>
          </span>
        }
        title={def.name}
        sub={d.explainer?.hook ?? def.hook ?? def.description}
        actions={
          <>
            {!isProgram && (
              <Link to={`/grade?test=${encodeURIComponent(testId)}`} className="btn">
                <Icon.Target /> Grade a reply
              </Link>
            )}
            {!isProgram && (
              <Link to={`/tests/new?from=${encodeURIComponent(testId)}`} className="btn">
                <Icon.Copy /> Duplicate
              </Link>
            )}
            {sum.source === 'custom' && (
              <>
                <Link to={pathOf('tests', testId, 'edit')} className="btn">
                  <Icon.Edit /> Edit
                </Link>
                <button className="btn ghost icon" aria-label="Delete test" title="Delete test" onClick={() => setConfirm(true)}>
                  <Icon.Trash />
                </button>
              </>
            )}
            <Link to={`/run/new?tests=${encodeURIComponent(testId)}`} className="btn primary">
              <Icon.Rocket /> Run this test
            </Link>
          </>
        }
      />

      <TestHero testId={testId} explainer={d.explainer} />

      {isLadderTest(testId) && <LadderTestCard testId={testId} detail={d} />}
      {isLadderTest(testId) && <LevelCloseUpLauncher testId={testId} />}
      {!isLadderTest(testId) && def.kind === 'prompt' && def.category === 'work' && (
        <section className="card lc-launch" aria-label="See one case up close">
          <div className="lc-launch-t">
            <b>See a case up close</b>
            <span className="muted">The documents, the model’s decisions drawn on them, and what each mistake would have cost.</span>
          </div>
          <CaseExampleButton testId={testId} cases={def.cases.length} />
          <CaseCloseUpHost />
        </section>
      )}

      <AboutTest testId={testId} explainer={d.explainer} description={def.description} />

      <section className="td-cases">
        <header className="td-cases-h">
          <div>
            <h2>
              {isProgram ? 'Game worlds' : 'Every question'} <span className="muted tnum">{d.rendered.length}</span>
            </h2>
            <p className="muted">{isProgram ? 'Each seed builds the same world for every model.' : 'The exact words every model receives.'}</p>
          </div>
          <div className="row wrap">
            {!isProgram && <CopyButton text={allPrompts} label="Copy all prompts" small={false} />}
            {!isProgram && (
              <label className={cx('key-toggle', showKey && 'on')} title="Hidden by default, since this screen may appear on video">
                {showKey ? <Icon.Eye /> : <Icon.EyeOff />}
                <span>Answer key</span>
                <Switch checked={showKey} onChange={setShowKey} label="Show answer key" />
              </label>
            )}
          </div>
        </header>
        <div className="card td-case-list">
          {d.rendered.map((r) => (
            <details key={`${r.caseId}-${showKey}`} className="td-case" open={showKey || d.rendered.length === 1}>
              <summary>
                <Icon.ChevronRight />
                <span className="td-case-n">
                  <Jargon dev={r.caseId} plain={plainCaseName(r.caseId)} />
                </span>
                <span className="td-case-p">{r.turns[0] ? r.turns[0].trim().split('\n')[0] : r.notes}</span>
                {r.turns.length > 1 && <span className="badge">{r.turns.length} turns</span>}
                {(r.images?.length ?? 0) > 0 && <VisionBadge label={r.images!.length > 1 ? `${r.images!.length} images` : 'Image'} />}
              </summary>
              <div className="td-case-b">
                {r.system && (
                  <div className="code-wrap">
                    <div className="mini-title">System prompt</div>
                    <pre className="code">{r.system}</pre>
                    <div className="copy">
                      <CopyButton text={r.system} iconOnly label="Copy system prompt" />
                    </div>
                  </div>
                )}
                {r.turns.map((turn, i) => (
                  <div key={i} className="stack" style={{ gap: 10 }}>
                    <CaseImages images={r.images} turn={i} caption="Sent with this message, before the text. Click to enlarge." />
                    <div className="code-wrap">
                      {(r.turns.length > 1 || r.system) && <div className="mini-title">{r.turns.length > 1 ? `Turn ${i + 1}` : 'Question'}</div>}
                      <pre className="code">{turn}</pre>
                      <div className="copy">
                        <CopyButton text={turn} iconOnly label={`Copy ${r.turns.length > 1 ? `turn ${i + 1}` : 'prompt'}`} />
                      </div>
                    </div>
                  </div>
                ))}
                {r.turns.length === 0 && r.notes && <p className="dim">{r.notes}</p>}
                {showKey && !isProgram && (
                  <div className="answer-key">
                    <div className="mini-title">
                      <Icon.Key style={{ width: 12, height: 12 }} /> Expected
                    </div>
                    <ExpectedView value={r.expected} />
                    {r.notes && (
                      <>
                        <div className="mini-title" style={{ marginTop: 10 }}>
                          Auditor notes
                        </div>
                        <p className="dim">{r.notes}</p>
                      </>
                    )}
                  </div>
                )}
              </div>
            </details>
          ))}
        </div>
      </section>

      <details className="td-more">
        <summary>
          <Icon.ChevronRight />
          <b>Test details</b>
          <span>
            {def.difficulty}, version {def.version}, the scorer and what makes it repeatable
          </span>
        </summary>
        <div className="td-more-b">
          <dl className="td-facts">
            <div data-dev>
              <dt>Id</dt>
              <dd className="mono">{def.id}</dd>
            </div>
            <div data-dev>
              <dt>Version and hash</dt>
              <dd>
                <span className="mono">v{def.version}</span> <HashTag value={sum.hash} label="Test hash" n={10} />
              </dd>
            </div>
            <div>
              <dt>Kind and difficulty</dt>
              <dd>
                {isProgram ? 'simulation' : 'prompt'}, {def.difficulty}
              </dd>
            </div>
            <div>
              <dt>Source</dt>
              <dd>
                {sum.source === 'builtin' ? 'built-in' : <SourceBadge source={sum.source} />}{' '}
                <span className="mono muted" data-dev>
                  {sum.file}
                </span>
              </dd>
            </div>
            <div data-dev>
              <dt>Estimate per question</dt>
              <dd className="tnum">
                {fmtTokens(sum.estimate?.inputTokens)} in · {fmtTokens(sum.estimate?.outputTokens)} out · {sum.estimate?.calls ?? 1} call{(sum.estimate?.calls ?? 1) === 1 ? '' : 's'}
                {(sum.imageCases ?? 0) > 0 && <span className="muted"> · plus image tokens, priced per vendor</span>}
              </dd>
            </div>
            <div data-dev>
              <dt>Limits</dt>
              <dd className="tnum">
                {def.maxOutputTokens === 'model-max' ? 'Each model’s maximum' : fmtInt(def.maxOutputTokens ?? 16000)} output tokens · {def.timeLimitSec ?? 600} s per question
                {def.kind === 'prompt' && def.answerWithinSec ? ` · ${def.answerWithinSec} s to answer (late = 0)` : ''}
              </dd>
            </div>
            {def.author && (
              <div>
                <dt>Author</dt>
                <dd>{def.author}</dd>
              </div>
            )}
            {(def.tags?.length ?? 0) > 0 && (
              <div data-dev>
                <dt>Tags</dt>
                <dd>{def.tags!.join(', ')}</dd>
              </div>
            )}
          </dl>
          <div className="td-two">
            <div className="stack">
              <h3>{isProgram ? `The simulation: ${d.program?.name ?? (def.kind === 'program' ? def.program : '')}` : 'The scorer'}</h3>
              {isProgram && d.program ? (
                <>
                  <p className="dim">{d.program.description}</p>
                  <p className="dim">
                    <strong>Scoring:</strong> {d.program.scoring}
                  </p>
                </>
              ) : (
                <p className="dim">{describeScorer(def.kind === 'prompt' ? def.scorer : undefined)}</p>
              )}
              <div className="code-wrap" data-dev>
                <pre className="code">{prettyJson(def.kind === 'prompt' ? def.scorer : { program: def.program, config: def.config ?? {}, seeds: def.seeds })}</pre>
                <div className="copy">
                  <CopyButton text={prettyJson(def.kind === 'prompt' ? def.scorer : { program: def.program, config: def.config, seeds: def.seeds })} iconOnly label="Copy config" />
                </div>
              </div>
            </div>
            <div className="stack" data-dev>
              <h3>Why results can be repeated</h3>
              <ul className="bullets">
                <li>Every prompt byte, the system prompt and preamble, each expected answer and the scorer config feed the test hash.</li>
                <li>Results record the hash they were produced with. If this test changes, older results are marked stale and excluded from the leaderboard.</li>
                <li>{isProgram ? 'Each seed generates an identical world for every model.' : 'Every model sees exactly these bytes — no per-model prompt tweaks.'}</li>
                {(sum.imageCases ?? 0) > 0 && <li>The bytes of every image are hashed too: replacing or re-rendering a picture changes the hash. Models without image input are skipped on picture cases, not scored as 0.</li>}
                {sum.source === 'private' && <li>This is a held-out test: it lives in the git-ignored tests/private/ folder and is never published, so it cannot leak into training data.</li>}
              </ul>
            </div>
          </div>
        </div>
      </details>

      <ConfirmDialog
        open={confirm}
        danger
        title="Delete this custom test?"
        confirmLabel="Delete test"
        busy={busy}
        onCancel={() => setConfirm(false)}
        onConfirm={remove}
        body={`${def.name} (${def.id}) will be removed from tests/custom/. Existing run results keep their snapshot but it will no longer appear in suites.`}
      />
    </div>
  );
}
