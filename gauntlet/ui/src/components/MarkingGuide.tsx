/**
 * How a test is marked, in plain English: what earns points, what loses them and what counts as a pass.
 * The words come from src/core/marking.ts, through a test's explainer: <MarkingGuide marking={explainer.marking} />.
 * It draws no box of its own, so it can sit inside a card. Draws nothing without marking data.
 */
import type { Marking } from '../../../src/core/marking.ts';
import './marking-guide.css';

function Mark({ kind }: { kind: 'plus' | 'minus' }) {
  return (
    <svg className={`mg-mark mg-${kind}`} viewBox="0 0 16 16" aria-hidden="true">
      <path d={kind === 'plus' ? 'M8 3v10M3 8h10' : 'M3 8h10'} fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
    </svg>
  );
}

function Column({ title, kind, lines }: { title: string; kind: 'plus' | 'minus'; lines: string[] }) {
  return (
    <div className="mg-col">
      <h3>{title}</h3>
      <ul>
        {lines.map((line) => (
          <li key={line}>
            <Mark kind={kind} />
            <span>{line}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

export function MarkingGuide({ marking }: { marking: Marking | undefined }) {
  if (!marking) return null;
  return (
    <section className="mg" aria-label="How it’s marked">
      <div className="mg-cols">
        <Column title="Earns points" kind="plus" lines={marking.earns} />
        <Column title="Loses points" kind="minus" lines={marking.loses} />
      </div>
      <p className="mg-pass">
        <strong>What counts as a pass</strong>
        <span>{marking.pass}</span>
      </p>
    </section>
  );
}
