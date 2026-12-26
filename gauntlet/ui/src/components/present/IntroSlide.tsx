/**
 * Presenter "What this test is" intro slide, shown before each test's results:
 * the explainer's hook as the headline, a real question from the test (answer
 * behind a click), the "how it's scored" strip, what a good score means, and —
 * only when this run recorded scores — how hard the test was for the models.
 */
import type { CategoryInfo, TestExplainer } from '../../types.ts';
import { cx } from '../ui.tsx';
import { ExplainIcon } from '../viz/ExplainIcon.tsx';
import { difficultyFromScores } from '../viz/DifficultyMeter.tsx';
import { SampleQuestion, useTestSample } from '../viz/SampleQuestion.tsx';
import '../../styles/explain.css';

export interface IntroSlideProps {
  testId: string;
  name: string;
  cat: CategoryInfo;
  /** 1-based position in the episode, and the episode's test count. */
  n: number;
  total: number;
  explainer: TestExplainer;
  /** Recorded scores (0..1) of the real models on this test in this run. */
  modelScores: Array<number | null | undefined>;
  /** Random Baseline score on this test in this run, when it took part. */
  randomScore: number | null;
}

/** Caption for the Presenter's "What you're seeing" strip. */
export function introCaption(p: Pick<IntroSlideProps, 'name' | 'n' | 'total' | 'modelScores'>): { text: string; fine: string } {
  const d = difficultyFromScores(p.modelScores);
  return {
    text: `What “${p.name}” asks the models, and how every answer is scored.`,
    fine: d
      ? `Difficulty = average score of the ${d.n} ${d.n === 1 ? 'model' : 'models'} on this run (below 40 hard, 70+ easy)`
      : 'Explainer written in plain English from the test’s real scoring rules',
  };
}

export function IntroSlide(p: IntroSlideProps) {
  const x = p.explainer;
  const sample = useTestSample(p.testId);
  const diff = difficultyFromScores(p.modelScores);
  const hookLen = x.hook.length;
  // Long explainers get a smaller type scale so the hook, the skill and the "why" all fit.
  const words = hookLen + x.whatItTests.length + x.whyHard.length;
  const dense = words > 290;
  // The longest ones keep the question and what it tests; "why it's hard" is on the test's own page.
  const packed = words > 430;
  return (
    <div className="s-intro">
      <div className="in-grid">
        <div className={cx('in-left', dense && 'dense')}>
          <h1 className={cx('in-hook', hookLen > 56 && 'long', hookLen > 84 && 'xlong')}>{x.hook}</h1>
          <p className="in-what">{x.whatItTests}</p>
          {x.whyHard && !packed && (
            <p className="in-why">
              <b>Why it’s hard for AI:</b> {x.whyHard}
            </p>
          )}
        </div>
        <div className="in-right">
          <SampleQuestion sample={sample.data} loading={sample.loading} size="slide" />
        </div>
      </div>
      <div className={cx('in-facts', !diff && 'no-diff')}>
        <section>
          <h2>How it’s scored</h2>
          <ul className={cx('in-steps', x.howScored.length > 3 && 'four')}>
            {x.howScored.map((s, i) => (
              <li key={i}>
                <ExplainIcon name={s.icon} />
                <span>{s.text}</span>
              </li>
            ))}
          </ul>
        </section>
        {diff && (
          <section className="in-diff">
            <h2>Difficulty</h2>
            <b className="in-lv">{diff.label}</b>
            <p>
              Average here <b className="tnum">{Math.round(diff.mean * 100)}</b>
              {typeof p.randomScore === 'number' && (
                <>
                  , random guessing <b className="tnum">{Math.round(p.randomScore * 100)}</b>
                </>
              )}
            </p>
          </section>
        )}
        <section>
          <h2>A good score</h2>
          <p>{x.goodScore}</p>
        </section>
      </div>
    </div>
  );
}
