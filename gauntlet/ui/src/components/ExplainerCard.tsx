/**
 * Plain-English test explainers in the app:
 *  - TestHero: the top of a test's page: a real question from it, and how every model did.
 *  - AboutTest: what it tests, why it is hard and how it is scored, in three short columns.
 *  - AboutTestPanel: the collapsible "About this test" panel in the result inspector.
 * The text comes from src/core/explainers.ts via GET /api/tests/:id (`explainer`).
 */
import { useEffect, useState } from 'react';
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import type { Leaderboard, SuiteView, TestExplainer } from '../types.ts';
import { SkeletonRows, cx } from './ui.tsx';
import { Link } from '../router.tsx';
import { ladderSpecOf } from '../ladders.ts';
import { RungThumb, hasRungThumb } from './viz/rung-thumbs/index.tsx';
import { PaperThumb } from '../business/PaperThumb.tsx';
import { MarkingGuide } from './MarkingGuide.tsx';
import { Icon } from './icons.tsx';
import { isBaseline } from './leaderboard/util.ts';
import { ExplainIcon } from './viz/ExplainIcon.tsx';
import { HowScoredStrip } from './viz/HowScoredStrip.tsx';
import { ScoreScale } from './viz/ScoreScale.tsx';
import { difficultyFromScores, type Difficulty } from './viz/DifficultyMeter.tsx';
import { SampleQuestion, useTestSample } from './viz/SampleQuestion.tsx';
import { DepthToggle } from './viz/DepthPanel.tsx';
import '../styles/explain.css';
import '../styles/tests.css';

/** Every model's recorded score on a test, from the first leaderboard (suite) that includes it. */
interface Recorded {
  suiteId: string;
  suiteName: string;
  rows: Array<{ id: string; label: string; color?: string; score: number; baseline: boolean }>;
  difficulty: Difficulty | null;
}

function suiteHas(s: SuiteView, testId: string): boolean {
  return s.tests.some((t) => t.id === testId);
}

async function recordedFor(testId: string): Promise<Recorded | null> {
  const suites = await api.suites();
  // Suites that list the test by name first; the catch-all "every test" suite last.
  const ordered = [...suites.filter((s) => suiteHas(s, testId)), ...suites.filter((s) => !suiteHas(s, testId) && s.tests.some((t) => t.id === '*'))];
  for (const s of ordered) {
    let lb: Leaderboard;
    try {
      lb = await api.leaderboard(s.id);
    } catch {
      continue;
    }
    const rows = lb.rows.filter((r) => typeof r.tests?.[testId]?.score === 'number');
    if (!rows.length) continue;
    const list = rows.map((r) => ({ id: r.contestantId, label: r.label, color: r.color, score: r.tests[testId]!.score as number, baseline: isBaseline(r) }));
    list.sort((x, y) => Number(x.baseline) - Number(y.baseline) || y.score - x.score);
    return { suiteId: s.id, suiteName: s.name, rows: list, difficulty: difficultyFromScores(list.filter((r) => !r.baseline).map((r) => r.score)) };
  }
  return null;
}

/** "How the models did": one bar per model in its own colour, best first, random guessing last. */
function ScoreBars({ rec, loading, goodScore }: { rec: Recorded | null; loading: boolean; goodScore: string }) {
  return (
    <section className="card pad td-scores" aria-label="How the models did">
      <header>
        <h2>How the models did</h2>
        {rec?.difficulty && (
          <span title={`Average score ${Math.round(rec.difficulty.mean * 100)} out of 100 across ${rec.difficulty.n} ${rec.difficulty.n === 1 ? 'model' : 'models'} on the ${rec.suiteName} leaderboard`}>
            {rec.difficulty.label} for today’s AI
          </span>
        )}
      </header>
      {loading && !rec ? (
        <SkeletonRows rows={5} h={28} />
      ) : rec ? (
        <ol>
          {rec.rows.map((r) => (
            <li key={r.id} className={cx(r.baseline && 'is-base')} style={{ ['--c' as string]: r.color ?? 'var(--text-3)' }}>
              <span className="td-who">{r.baseline ? 'Random guess' : r.label}</span>
              <span className="td-bar" aria-hidden="true">
                <i style={{ width: `${Math.max(0, Math.min(1, r.score)) * 100}%` }} />
              </span>
              <b className="tnum">{Math.round(r.score * 100)}</b>
            </li>
          ))}
        </ol>
      ) : (
        <p className="td-none">No results yet. Run this test and every model’s score appears here.</p>
      )}
      <p className="td-good">
        {goodScore}
        {rec && (
          <>
            {' '}
            <Link to={`/leaderboard?suite=${encodeURIComponent(rec.suiteId)}`}>{rec.suiteName} leaderboard</Link>
          </>
        )}
      </p>
    </section>
  );
}

/** Three levels of a ladder side by side: what "getting harder" looks like. */
function LadderPicture({ testId }: { testId: string }) {
  const rungs = ladderSpecOf(testId)?.rungs ?? [];
  return (
    <div className="td-rungs">
      {[1, 5, 10].map((lv) => (
        <figure key={lv}>
          <RungThumb testId={testId} level={lv} size={96} tone="broadcast" />
          <figcaption>
            <b>Level {lv}</b>
            {rungs[lv - 1] && <span>{rungs[lv - 1]}</span>}
          </figcaption>
        </figure>
      ))}
    </div>
  );
}

/** Business and Everyday Life questions are documents, so they are shown as documents. */
const isPaperTest = (id: string): boolean => /^(work|life)\./.test(id);

export function TestHero({ testId, explainer }: { testId: string; explainer: TestExplainer | undefined }) {
  const sample = useTestSample(explainer ? testId : null);
  const recorded = useAsync(() => (explainer ? recordedFor(testId).catch(() => null) : Promise.resolve(null)), [testId, !!explainer]);
  if (!explainer) return null;
  return (
    <div className="td-hero">
      <section className="card pad td-question">
        {hasRungThumb(testId) ? (
          <LadderPicture testId={testId} />
        ) : (
          sample.data &&
          !sample.data.images.some((i) => i.path) &&
          (isPaperTest(testId) ? (
              <PaperThumb testId={testId} kind={sample.data.kind === 'program' ? 'agent' : 'prompt'} className="td-paper" />
            ) : (
              <div className="td-pic" aria-hidden="true">
                <ExplainIcon name={explainer.icon} />
              </div>
            ))
        )}
        <SampleQuestion sample={sample.data} loading={sample.loading} />
        {sample.error && <p className="muted">Sample not available: {sample.error.message}</p>}
      </section>
      <ScoreBars rec={recorded.data ?? null} loading={recorded.loading} goodScore={explainer.goodScore} />
    </div>
  );
}

export function AboutTest({ testId, explainer, description }: { testId: string; explainer: TestExplainer | undefined; description: string }) {
  if (!explainer) return <p className="dim">{description}</p>;
  return (
    <section className="td-about" aria-label="About this test">
      <div className="td-cols">
        <div>
          <h3>What it tests</h3>
          <p>{explainer.whatItTests}</p>
        </div>
        {explainer.whyHard && (
          <div>
            <h3>Why it’s hard for AI</h3>
            <p>{explainer.whyHard}</p>
          </div>
        )}
      </div>
      <div className="td-marking">
        <h2>How it’s marked</h2>
        {explainer.marking ? <MarkingGuide marking={explainer.marking} /> : <HowScoredStrip steps={explainer.howScored} size="sm" title={null} />}
      </div>
      <DepthToggle testId={testId} />
      <details className="td-desc">
        <summary>
          <Icon.ChevronDown /> Full description
        </summary>
        <p>{description}</p>
        {explainer.generated && <p className="muted no-broadcast">The summary above was built from this description. Write a proper explainer in src/core/explainers.ts (see docs/ADDING_TESTS.md).</p>}
      </details>
    </section>
  );
}

const OPEN_KEY = 'gauntlet.aboutTest.open';

function readOpen(): boolean {
  try {
    return window.localStorage.getItem(OPEN_KEY) === '1';
  } catch {
    return false;
  }
}

let explainersOnce: Promise<Record<string, TestExplainer>> | null = null;

/** The explainer of a test or Arena game ("arena.<game>"): the shared list first, then the test itself (custom tests). */
async function loadExplainer(id: string): Promise<TestExplainer | null> {
  explainersOnce ??= api
    .explainers()
    .then((r) => r.explainers)
    .catch(() => {
      explainersOnce = null;
      return {};
    });
  const all = await explainersOnce;
  if (all[id]) return all[id]!;
  if (id.startsWith('arena.')) return null;
  return (await api.test(id).catch(() => null))?.explainer ?? null;
}

/** One test's marking rules, loaded when shown (test cards open it on request). */
export function MarkingFor({ testId }: { testId: string }) {
  const x = useAsync(() => loadExplainer(testId), [testId]);
  return x.data ? <MarkingGuide marking={x.data.marking} /> : null;
}

/**
 * Collapsible "About this test" panel (result inspector, Arena tournament page), with the model's mean
 * score on the 0–100 scale when one is given.
 */
export function AboutTestPanel({
  testId,
  model,
  randomScore,
  label = 'About this test',
}: {
  testId: string;
  model?: { label: string; color?: string; score: number | null };
  randomScore?: number | null;
  label?: string;
}) {
  const detail = useAsync(async () => ({ explainer: await loadExplainer(testId) }), [testId]);
  const [open, setOpen] = useState(readOpen);
  useEffect(() => {
    try {
      window.localStorage.setItem(OPEN_KEY, open ? '1' : '0');
    } catch {
      /* storage unavailable: the panel still works */
    }
  }, [open]);
  const x = detail.data?.explainer;
  if (!x) return null;
  return (
    <div className={cx('about-test', open && 'open')}>
      <button type="button" className="at-sum" aria-expanded={open} onClick={() => setOpen((o) => !o)}>
        <span className="at-icon" aria-hidden="true">
          <ExplainIcon name={x.icon} />
        </span>
        <span className="at-k">{label}</span>
        <span className="at-hook">{x.hook}</span>
        <Icon.ChevronDown className="at-chev" />
      </button>
      {open && (
        <div className="at-body">
          <p className="at-what">{x.whatItTests}</p>
          {x.marking ? <MarkingGuide marking={x.marking} /> : <HowScoredStrip steps={x.howScored} size="sm" />}
          {testId.startsWith('arena.') ? (
            // Arena games are won on points or chips, not scored 0–100.
            <p className="at-good">
              <b>What counts as good:</b> {x.goodScore}
            </p>
          ) : (
            <ScoreScale
              markers={[
                ...(model && typeof model.score === 'number' ? [{ kind: 'model' as const, value: model.score, label: model.label, color: model.color }] : []),
                ...(typeof randomScore === 'number' ? [{ kind: 'random' as const, value: randomScore, label: 'random guessing' }] : []),
              ]}
              goodScore={x.goodScore}
            />
          )}
          <DepthToggle testId={testId} />
        </div>
      )}
    </div>
  );
}
