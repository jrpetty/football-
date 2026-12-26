/**
 * The scoreboard: who is winning, readable from across a room. One row per model, a bar in the model's own
 * colour and a big score. A thin line marks what pure guessing scores, so every bar has something to beat.
 */
import type { Leaderboard, LeaderboardRow } from '../../types.ts';
import { fmtIndex } from '../../format.ts';
import { ModelMonogram } from '../viz/ModelBadge.tsx';
import { isBaseline } from './util.ts';

export function rankedRows(lb: Leaderboard): LeaderboardRow[] {
  return lb.rows.filter((r) => !isBaseline(r) && typeof r.index === 'number').sort((a, b) => (a.rank ?? 99) - (b.rank ?? 99));
}

export function Standings({ lb, max = 6 }: { lb: Leaderboard; max?: number }) {
  const rows = rankedRows(lb).slice(0, max);
  const guess = lb.rows.find(isBaseline)?.index;
  if (!rows.length) return null;
  return (
    <div className="standings">
      <ol>
        {rows.map((r) => (
          <li key={r.contestantId} style={{ ['--c' as string]: r.color, ['--v' as string]: `${Math.max(0, Math.min(100, r.index ?? 0))}%` }}>
            <span className="st-rank">{r.rank}</span>
            <ModelMonogram label={r.label} color={r.color} />
            <span className="st-name">
              <b>{r.label}</b>
              <small>{r.vendor}</small>
            </span>
            <span className="st-track" aria-hidden="true">
              <i />
              {typeof guess === 'number' && <em style={{ left: `${Math.max(0, Math.min(100, guess))}%` }} />}
            </span>
            <span className="st-score">{fmtIndex(r.index)}</span>
          </li>
        ))}
      </ol>
      <p className="st-key">
        Average score out of 100 across every category.
        {typeof guess === 'number' && ` The line across each bar is pure guessing (${fmtIndex(guess)}).`}
      </p>
    </div>
  );
}
