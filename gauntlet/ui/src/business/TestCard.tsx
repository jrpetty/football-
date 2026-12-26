/**
 * One test as a card: its real paperwork on top, its name and one-line question, the best score so far, and the
 * long text (what the AI does, how it is marked) behind "How it’s marked". Used by Business tests and Everyday Life.
 */
import type { ReactNode } from 'react';
import { Link, pathOf } from '../router.tsx';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import { CaseExampleButton } from '../components/viz/CaseCloseUpLauncher.tsx';
import { PaperThumb, useOpenExample } from './PaperThumb.tsx';

export interface TopScore {
  label: string;
  color?: string;
  /** 0..1 */
  score: number;
}

export function TestCard({ id, name, hook, tag, cases, kind, top, how, howLabel = 'How it’s marked' }: { id: string; name: string; hook?: string; tag?: ReactNode; cases: number; kind: 'prompt' | 'week' | 'agent'; top?: TopScore | null; how?: ReactNode; howLabel?: string }) {
  const openExample = useOpenExample();
  return (
    <article className="card pcard">
      {kind === 'prompt' ? (
        // The "See an example" button below does the same for keyboards and screen readers.
        <div className="bt-pic" onClick={() => openExample(id)}>
          <PaperThumb testId={id} />
        </div>
      ) : (
        <PaperThumb testId={id} kind={kind} className="bt-pic" />
      )}
      <div className="bt-body">
        <div className="bt-meta">
          {tag && <span>{tag}</span>}
          <span className="tnum">{kind === 'prompt' ? `${cases} cases` : `${cases} simulated runs`}</span>
        </div>
        <h3>{name}</h3>
        {hook && <p className="bt-hook">{hook}</p>}
        {top && (
          <p className="bt-top">
            <ModelMonogram label={top.label} color={top.color} size="sm" />
            <span>{top.label}</span>
            <b className="tnum">{Math.round(top.score * 100)}</b>
            <span className="muted">top score</span>
          </p>
        )}
        {how && (
          <details className="bt-how">
            <summary>{howLabel}</summary>
            <div>{how}</div>
          </details>
        )}
        <div className="bt-act">
          {kind === 'prompt' && <CaseExampleButton testId={id} cases={cases} />}
          <Link to={pathOf('tests', id)} className="btn sm ghost">
            See in depth
          </Link>
        </div>
      </div>
    </article>
  );
}
