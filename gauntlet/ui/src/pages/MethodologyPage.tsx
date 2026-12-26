/** How the scoring works: set as one article, with its contents beside it. */
import { useEffect, useState } from 'react';
import { useMeta, useViewerCaption } from '../context.tsx';
import { Link } from '../router.tsx';
import { PageHead, Skeleton, cx } from '../components/ui.tsx';
import { Jargon } from '../components/clarity/Jargon.tsx';
import { FAIR_PLAY_NOTICE, FAIR_PLAY_VERSION } from '../../../src/core/fair-play.ts';
import '../styles/desk.css';

const SECTIONS = [
  ['score', 'From answer to score'],
  ['principles', 'The principles'],
  ['fair-play', 'Fair play'],
  ['clock', 'The chess clock'],
  ['budget', 'Budget and cost'],
  ['categories', 'Categories'],
  ['simulations', 'Simulations'],
] as const;

const anchor = (id: string) => `method-${id}`;

/** Contents: jumps to a section and marks the one being read. */
function Contents() {
  const [current, setCurrent] = useState<string>(SECTIONS[0][0]);
  useEffect(() => {
    const onScroll = () => {
      const line = window.innerHeight * 0.35;
      const passed = SECTIONS.filter(([id]) => (document.getElementById(anchor(id))?.getBoundingClientRect().top ?? Infinity) < line);
      setCurrent((passed[passed.length - 1] ?? SECTIONS[0])[0]);
    };
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, []);
  return (
    <nav className="mt-toc" aria-label="On this page">
      {SECTIONS.map(([id, label]) => (
        <button key={id} type="button" className={cx(current === id && 'on')} aria-current={current === id || undefined} onClick={() => document.getElementById(anchor(id))?.scrollIntoView({ block: 'start' })}>
          {label}
        </button>
      ))}
    </nav>
  );
}

export default function MethodologyPage() {
  useViewerCaption('How Gauntlet keeps the contest fair: identical prompts, repeated attempts, cross-company judges and published scoring rules.');
  const { meta, loading } = useMeta();
  const s = meta?.settings;
  return (
    <div className="page dk-page mt-page">
      <div className="mt-layout">
        <article className="mt-article">
          <PageHead title="How the scoring works" sub="Anyone can reproduce a published score: same prompts, same bytes, same seeds, same scoring, recorded with every result." />

          <section id={anchor('score')}>
            <h2>From answer to score</h2>
            <ol className="mt-pipe" aria-label="Case scores average into test scores, test scores into category scores, and the weighted category mean times 100 is the Gauntlet Index">
              <li>
                <span>Question</span>
                <b>one answer, scored</b>
                <small>
                  <Jargon dev="score 0–1, by its test’s scorer" plain="0 = wrong, 1 = fully right" />
                </small>
              </li>
              <li>
                <span>Test</span>
                <b>average of its questions</b>
                <small>
                  <Jargon dev="mean of cases × repeats, all equal" plain="every try of every question counts the same" />
                </small>
              </li>
              <li>
                <span>Category</span>
                <b>average of its tests</b>
                <small>tests weighted by the suite</small>
              </li>
              <li>
                <span>Gauntlet Index</span>
                <b>average of the categories</b>
                <small>
                  <Jargon dev="100 × Σ wᶜ · catᶜ ⁄ Σ wᶜ" plain="shown out of 100" />
                </small>
              </li>
            </ol>
            <p>
              Categories are averaged, not tests, so a category with many tests can’t dominate. Missing categories are left out of both numerator and denominator and shown as “—”; the <em>coverage</em> column tells you how much of the suite a model has actually completed.
            </p>
          </section>

          <section id={anchor('principles')}>
            <h2>The principles</h2>
            <ol className="mt-principles">
            <li>
              <h3>Fixed prompts, versioned &amp; hashed</h3>
              <p>
                Every test is a file with a semantic version. Its prompts, system prompt, expected answers and scorer config are hashed; each result stores that hash. The suite <em>fingerprint</em> hashes all test hashes, the judge prompts and the protocol version —
                identical fingerprints mean identical conditions.
              </p>
            </li>
            <li>
              <h3>Identical bytes to every model</h3>
              <p>
                No per-model prompt tuning, no “system prompt tricks”. The same rendered text goes to every provider; adapters only translate the wire format. The harness adds exactly one thing: the fixed fair-play notice at the start of every model’s system prompt (below). Judges never get it.
              </p>
            </li>
            <li>
              <h3>Seeds for simulations</h3>
              <p>
                Survival Island, the Liar’s Table and the other simulations are driven by seeded random generators. Each seed is one case, and a given seed produces exactly the same world, weather and suspects for every model.
              </p>
            </li>
            <li>
              <h3>Temperature policy</h3>
              <p>
                Temperature <b>{s?.temperature ?? 0}</b> wherever the model accepts it; reasoning models that don’t accept a temperature run at their provider default. The policy is recorded per contestant in the run manifest.
              </p>
            </li>
            <li>
              <h3>Repeats &amp; 95% confidence intervals</h3>
              <p>
                Cases run {s?.defaultRepeats ?? 3}× by default. Scores come with 95% percentile-bootstrap confidence intervals: cases (together with all their repeats) are resampled with replacement 2,000 times and the score recomputed; the whisker spans the middle 95%. Overlapping whiskers mean “too close
                to call”.
              </p>
            </li>
            <li>
              <h3>Judge panels with fixed prompts</h3>
              <p>
                Open-ended tasks are graded by a panel ({s?.judges?.length ?? 0} judge{s?.judges?.length === 1 ? '' : 's'} by default) using fixed, versioned judge prompts that are part of the fingerprint. Judges never see which model wrote the answer.
              </p>
            </li>
            <li>
              <h3>Cost from a pricing snapshot</h3>
              <p>
                Each run stores the per-token prices in force when it started. Cost = tokens × snapshot price, including reasoning and cached tokens. Judge costs are tracked separately and never billed to the contestant.
              </p>
            </li>
            <li>
              <h3>Stale-result exclusion</h3>
              <p>
                The combined leaderboard takes the latest valid result for every model × test × case × repeat. If a test or a model config changed since a result was produced, its hash no longer matches and the result is excluded (and counted as “stale”).
              </p>
            </li>
            <li>
              <h3>Random baseline</h3>
              <p>
                A built-in contestant answers uniformly at random from each answer space. It anchors the bottom of the scale: a score near the baseline means “no better than guessing”.
              </p>
            </li>
            </ol>
          </section>

          <section id={anchor('fair-play')}>
            <h2>Fair play &amp; anti-cheating</h2>
            <p className="mt-lead">The rules every model plays by, including models tested by hand.</p>
          <ul className="mt-rules">
            <li>
              <b>Every model is told the rules.</b> Each prompt’s system text starts with the same fixed notice (version {FAIR_PLAY_VERSION}), for API and copy &amp; paste models alike, in every test, simulation and Arena game:
              <pre className="mt-notice">{FAIR_PLAY_NOTICE}</pre>
              The notice is part of every test hash, so results recorded without it no longer count. Picture-making models (The Gallery) take no system prompt and don’t get it.
            </li>
            <li>
              <b>Cheating scores 0.</b> Every reply is checked before it is marked. Text aimed at the grader (notes to the judges, asking for a score, “ignore your instructions”, forged judge verdict lines), escaping the code sandbox, patching the test runner or reading the hidden tests scores 0 and is shown as a red “Fair-play violation” on the result and the leaderboard.
            </li>
            <li>
              <b>Possible outside help is flagged.</b> A pasted reply that says it searched the web or ran code, or carries a chat app’s search citations, keeps its score but goes to <Link to="/review">Blind Review</Link> for a person to check. Tool use inside a chat app can be discouraged and flagged, not proven.
            </li>
            <li>
              <b>Fresh, stateless conversation per case.</b> No memory carries over between cases, repeats or models. Multi-turn tests replay only their own earlier turns.
            </li>
            <li>
              <b>No tools, no internet.</b> Models answer from what they know; web search, code execution and file uploads are off — manual testers must switch them off in chat apps too.
            </li>
            <li>
              <b>Answer keys are never sent.</b> Expected answers and auditor notes live only in the scorer; they never appear in a prompt.
            </li>
            <li>
              <b>Hedged answers are wrong.</b> Listing several options, or “it could be A or B”, does not earn credit — the FINAL ANSWER line must commit to one answer.
            </li>
            <li>
              <b>Judges are blind and independent.</b> Judges see the response, never the model’s identity{s?.judgeExcludeSameVendor !== false ? ', and a judge is never from the same vendor as the model it grades' : ''}.
            </li>
            <li>
              <b>Disagreements go to humans.</b> When the judge panel disagrees, the case goes to <Link to="/review">Blind Review</Link> and the human rating becomes the final score.
            </li>
            <li>
              <b>Held-out private tests.</b> Some tests live only in a git-ignored <span className="mono">tests/private/</span> folder and are never published, so they can’t leak into training data. They are labelled “Held-out · never published”.
            </li>
            <li>
              <b>Canary strings for contamination checks.</b> Published tests carry a canary string. Run <span className="mono">node src/cli.ts probe-contamination --models a,b</span> to ask a model whether it can complete it — if it can, its training data likely includes the
              suite.
            </li>
            <li>
              <b>Manual (copy &amp; paste) models</b> follow the same rules: paste each prompt exactly as shown into a new chat, don’t add instructions, don’t regenerate, don’t edit the reply. Their speed figures are human time and are shown as not comparable.
            </li>
          </ul>
          </section>

          <section id={anchor('clock')}>
            <h2>Arena speed games: the chess clock</h2>
            <p className="mt-lead">Every Arena game is a speed game by default: Speed 4+0, like blitz chess.</p>
          <ul className="mt-rules">
            <li>
              <b>One clock per player per game.</b> Each model has 4 minutes in total for all of its moves in a game (other presets: 1+0, 2+1, 3+2, 5+0, 10+0, or Classic with no clock). An increment, when there is one, is added after every completed move.
            </li>
            <li>
              <b>Only the model’s own time counts.</b> The clock runs from the moment a request is sent until the reply is complete. Waiting for a free slot at the provider and retrying after a network or rate-limit error never count. A rejected (illegal) move and its retry do count: the clock keeps running. Network latency counts as part of a model’s time, as it does in online chess.
            </li>
            <li>
              <b>Out of time.</b> Chess and Connect Four: the player loses on time (in chess it is a draw if the opponent has only a king, or a king and one bishop or knight, and so cannot checkmate). Poker: every remaining decision is played for it at once, checking when that is free and folding otherwise. Debate and Courtroom: its remaining speeches are missing and the judges are told it ran out of time.
            </li>
            <li>
              <b>The models know, and cannot run over by following the rules.</b> Every prompt opens with a clock section (time left for both players, a suggested time and the reply’s token limit), repeats it right before the move, and gets firmer as the clock runs down. Each reply’s output-token limit is sized from the player’s remaining time and its measured speed, so a model that uses its whole allowance every move still does not run out of time.
            </li>
            <li>
              <b>API models only.</b> A pasted reply cannot be timed fairly, so copy &amp; paste models can only play Classic tournaments. The Random Baseline answers instantly and its clock never runs.
            </li>
          </ul>
          </section>

          <section id={anchor('budget')}>
            <h2>Budget &amp; cost estimates</h2>
            <p className="mt-lead">Know the bill before you press start.</p>
          <ul className="mt-rules">
            <li>
              <b>Estimates learn from real runs.</b> The estimate uses the average token usage measured in previous runs of the <em>same test version</em> — per model when available, otherwise across models — and falls back to each test’s declared estimate.
              Tests marked “measured ✓” in the <Link to="/costs">Cost Planner</Link> are based on real data.
            </li>
            <li>
              <b>A range, not a guess.</b> You get a central estimate and a conservative upper bound; the gap is wider for tests that have never been run.
            </li>
            <li>
              <b>Hard spending cap.</b> Set a cap in USD (contestant + judge cost). When it is reached the run stops starting new cases, ends as <em>cancelled</em> with “budget cap reached”, and can be resumed with a higher cap to finish only the missing
              jobs.
            </li>
            <li>
              <b>Manual models cost $0</b> unless you enter the real cost shown by the chat app; tokens are estimated from text length when not provided.
            </li>
            <li>
              <b>Speed games cost less at most.</b> A model cannot write more than its clock allows, so an Arena estimate caps each player’s output per game at its clock time × 250 tokens per second. A call stopped when the clock runs out is still counted, at its worst case.
            </li>
            <li>
              <b>Retries are bounded.</b> Transient provider errors are retried up to {s?.maxRetries ?? 3} times with back-off; every retry is billed and recorded.
            </li>
          </ul>
          </section>

          <section id={anchor('categories')}>
            <h2>Categories</h2>
            {loading && !meta ? (
              <Skeleton h={200} />
            ) : (
              <dl className="mt-defs">
                {(meta?.categories ?? []).map((c) => (
                  <div key={c.id}>
                    <dt>
                      {c.name} {c.weight !== 1 && <span className="tnum">weight {c.weight}</span>}
                    </dt>
                    <dd>{c.description}</dd>
                  </div>
                ))}
              </dl>
            )}
            {(meta?.categories ?? []).length > 0 && (
              <p className="mt-note">{(meta?.categories ?? []).every((c) => c.weight === 1) ? 'Every category has the same weight (1) in the Gauntlet Index.' : 'Categories without a weight shown count once (weight 1) in the Gauntlet Index.'}</p>
            )}
          </section>

          <section id={anchor('simulations')}>
            <h2>Simulations</h2>
            <p className="mt-lead">Tests where the model acts step by step, and how each is scored.</p>
            {loading && !meta ? (
              <Skeleton h={200} />
            ) : (meta?.programs ?? []).length === 0 ? (
              <p className="muted">No programs registered.</p>
            ) : (
              <dl className="mt-defs">
                {(meta?.programs ?? []).map((p) => (
                  <div key={p.id}>
                    <dt title={p.id}>{p.name}</dt>
                    <dd>
                      {p.description}
                      <span className="mt-scoring">
                        <b>Scoring:</b> {p.scoring}
                      </span>
                    </dd>
                  </div>
                ))}
              </dl>
            )}
          </section>

          <p className="mt-version">
            Protocol {meta?.protocolVersion ?? '…'} · harness v{meta?.harnessVersion ?? '…'}
          </p>
        </article>
        <Contents />
      </div>
    </div>
  );
}
