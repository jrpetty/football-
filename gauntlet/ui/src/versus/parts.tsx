/**
 * Head to Head building blocks, shared by the page (/versus) and the Presenter
 * deck (/present/versus): the two-colour face-off, facing score bars, round
 * rows, the question that split the two models and the side-by-side facts.
 * Everything shown comes from GET /api/versus; missing data says "not recorded".
 */
import type { CSSProperties, ReactNode } from 'react';
import { cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtCost, fmtMs } from '../format.ts';
import { perM } from '../../../src/media/common.ts';
import { useCountUp } from '../hooks.ts';
import { inkOn } from '../components/clarity/plain.ts';
import { cornerColors } from '../../../src/versus/colors.ts';
import { contextWords, momentLine, nameOf, roundVerdict } from '../../../src/versus/words.ts';
import type { VersusAnswer, VersusData, VersusFighter, VersusRound, VersusTotals } from './client.ts';

export type Side = 'a' | 'b';
export interface Corners {
  a: string;
  b: string;
}

export function useCorners(d: VersusData): Corners {
  return cornerColors(d.a.color, d.b.color);
}

/** Counts up from 0 when it appears (the final value at once under reduced motion). */
export function CountUp({ value, ms = 900, delay = 0 }: { value: number; ms?: number; delay?: number }) {
  return <>{Math.round(useCountUp(value, ms, delay))}</>;
}

const sideVars = (color: string): CSSProperties => ({ ['--c' as string]: color, ['--ink' as string]: inkOn(color) });

// ───────────────────────────── Face-off + tale of the tape ─────────────────────────────

function priceText(f: VersusFighter, which: 'inputPerM' | 'outputPerM'): string {
  if (f.baseline) return 'free (no model)';
  if (f.manual) return 'not recorded';
  return f.pricing ? perM(f.pricing[which]) : 'not recorded';
}

/** What each model is: price and memory (the facts known before any test). */
export function tapeRows(d: VersusData): StatRow[] {
  return [
    { label: 'Price to read', hint: 'dollars per million tokens in', a: priceText(d.a, 'inputPerM'), b: priceText(d.b, 'inputPerM'), better: cheaper(d.a.pricing?.inputPerM, d.b.pricing?.inputPerM) },
    { label: 'Price to write', hint: 'dollars per million tokens out', a: priceText(d.a, 'outputPerM'), b: priceText(d.b, 'outputPerM'), better: cheaper(d.a.pricing?.outputPerM, d.b.pricing?.outputPerM) },
    { label: 'Memory', hint: 'the most text it can read at once', a: contextWords(d.a.contextWindow), b: contextWords(d.b.contextWindow), better: bigger(d.a.contextWindow, d.b.contextWindow) },
  ];
}

/** Facts side by side: A's value, what it is, B's value. The better of the two is in bold. */
export function CompareTable({ rows, label }: { rows: StatRow[]; label: string }) {
  return (
    <div className="vx-cmp" aria-label={label}>
      {rows.map((r) => (
        <div key={r.label} className="vx-cmp-row">
          <span className={cx('vx-cmp-v l', r.better === 'a' && 'best', r.a === 'not recorded' && 'nr')}>
            {r.a}
            {r.better === 'a' && <span className="sr-only"> (better)</span>}
          </span>
          <span className="vx-cmp-k">
            {r.label}
            <small>{r.hint}</small>
          </span>
          <span className={cx('vx-cmp-v r', r.better === 'b' && 'best', r.b === 'not recorded' && 'nr')}>
            {r.b}
            {r.better === 'b' && <span className="sr-only"> (better)</span>}
          </span>
        </div>
      ))}
    </div>
  );
}

function cheaper(a: number | undefined, b: number | undefined): Side | null {
  if (a === undefined || b === undefined || a === b) return null;
  return a < b ? 'a' : 'b';
}
function bigger(a: number | null, b: number | null): Side | null {
  if (!a || !b || a === b) return null;
  return a > b ? 'a' : 'b';
}

/** Two halves of solid colour, one per model, with the rounds each one has won. */
export function FaceOff({ d, colors, score = true }: { d: VersusData; colors: Corners; score?: boolean }) {
  const half = (side: Side) => {
    const f = d[side];
    return (
      <div className={cx('vx-half', `vx-${side}`, score && d.winner !== 'tie' && d.winner !== side && 'is-lost')} style={sideVars(colors[side])}>
        <div className="vx-id">
          <div className="vx-name">{nameOf(f)}</div>
          <div className="vx-vendor">{f.baseline ? 'Answers at random' : f.manual ? `${f.vendor || 'Chatbot'}, pasted by hand` : f.vendor || 'Vendor not recorded'}</div>
        </div>
        {score && (
          <div className="vx-won" aria-label={`${d.totals[side].roundsWon} rounds won`}>
            <CountUp value={d.totals[side].roundsWon} ms={900} />
          </div>
        )}
      </div>
    );
  };
  return (
    <div className="vx-face">
      {half('a')}
      <span className="vx-vs">vs</span>
      {half('b')}
    </div>
  );
}

// ───────────────────────────── Score bars ─────────────────────────────

/** Two bars growing out from the middle towards each model; the loser's bar is dimmed. */
export function FacingBars({ round, colors, big }: { round: VersusRound; colors: Corners; big?: boolean }) {
  const sa = round.a.score;
  const sb = round.b.score;
  return (
    <div className={cx('vx-bars', big && 'big')} role="img" aria-label={`Scores out of 100: ${sa === null ? 'not recorded' : Math.round(sa * 100)} versus ${sb === null ? 'not recorded' : Math.round(sb * 100)}`}>
      <span className={cx('vx-num l', round.winner === 'a' && 'win', round.winner === 'b' && 'lose')}>
        {sa === null ? '—' : <CountUp value={sa * 100} ms={900} />}
      </span>
      <div className="vx-track l">
        <div className={cx('vx-fill', round.winner === 'b' && 'dim')} style={{ width: `${Math.max(1, (sa ?? 0) * 100)}%`, background: colors.a }} />
      </div>
      <div className="vx-mid" aria-hidden="true" />
      <div className="vx-track r">
        <div className={cx('vx-fill', round.winner === 'a' && 'dim')} style={{ width: `${Math.max(1, (sb ?? 0) * 100)}%`, background: colors.b }} />
      </div>
      <span className={cx('vx-num r', round.winner === 'b' && 'win', round.winner === 'a' && 'lose')}>
        {sb === null ? '—' : <CountUp value={sb * 100} ms={900} />}
      </span>
    </div>
  );
}

// ───────────────────────────── Decisive moment ─────────────────────────────

/** The end of a quote (where the answer is), on one flowing line, for tight layouts. */
function tail(text: string, max: number): { text: string; cut: boolean } {
  const flat = text.replace(/\s*\n+\s*/g, ' ').trim();
  if (flat.length <= max) return { text: flat, cut: false };
  const s = flat.slice(flat.length - max);
  const sp = s.indexOf(' ');
  return { text: sp >= 0 && sp < 30 ? s.slice(sp + 1) : s, cut: true };
}

function AnswerBox({ who, ans, right, color, compact }: { who: string; ans: VersusAnswer; right: boolean; color: string; compact?: boolean }) {
  // Keep the end of the reply (where the answer is); a line clamp would cut the answer off instead.
  const q = tail(ans.quote, compact ? 130 : 200);
  return (
    <div className={cx('vx-ans', right ? 'right' : 'wrong')} style={sideVars(color)}>
      <span className="vx-mark" role="img" aria-label={right ? 'Right' : 'Wrong'}>
        {right ? <Icon.Check /> : <Icon.X />}
      </span>
      <div>
        <div className="vx-ans-who">{who}</div>
        {ans.extracted && <div className="vx-ans-final">{ans.extracted}</div>}
        {ans.quote ? (
          <p className="vx-ans-q">
            “{(ans.truncated || q.cut) && '…'}
            {q.text}”
          </p>
        ) : (
          <p className="vx-ans-q">Reply not recorded</p>
        )}
      </div>
    </div>
  );
}

export function DecisiveMoment({ round, d, colors, compact }: { round: VersusRound; d: VersusData; colors: Corners; compact?: boolean }) {
  const m = round.moment;
  if (!m) return <p className="vx-moment none">No single question split them: they were both right, both wrong, or earned partial credit on every one.</p>;
  return (
    <div className={cx('vx-moment', compact && 'compact')}>
      <div className="vx-moment-q" title={momentLine(round, d) ?? undefined}>
        <span className="k">The question that split them</span>
        {m.question && <p>{m.question}</p>}
        {m.expected && (
          <p className="vx-key">
            Correct answer: <b>{m.expected}</b>
          </p>
        )}
      </div>
      <div className="vx-moment-cols">
        <AnswerBox who={nameOf(d.a)} ans={m.a} right={m.right === 'a'} color={colors.a} compact={compact} />
        <AnswerBox who={nameOf(d.b)} ans={m.b} right={m.right === 'b'} color={colors.b} compact={compact} />
      </div>
    </div>
  );
}

// ───────────────────────────── Round card ─────────────────────────────

/** One round as a line that opens: the score bars, and inside them the question that split the two models. */
export function RoundRow({ round, index, d, colors, open }: { round: VersusRound; index: number; d: VersusData; colors: Corners; open?: boolean }) {
  return (
    <details className="vx-round" open={open}>
      <summary>
        <span className="vx-round-name">
          <span className="tnum">{index + 1}</span> {round.testName}
        </span>
        <FacingBars round={round} colors={colors} />
        <span className="vx-round-verdict">{roundVerdict(round, d)}</span>
        <Icon.ChevronDown className="vx-chev" />
      </summary>
      <div className="vx-round-body">
        <DecisiveMoment round={round} d={d} colors={colors} compact />
        <p className="vx-round-meta tnum">
          {round.categoryName} · {round.cases} {round.cases === 1 ? 'question' : 'questions'} both answered · cost {costText(round.a.costUsd, d.a)} vs {costText(round.b.costUsd, d.b)} · time {fmtMs(round.a.timeMs)} vs {fmtMs(round.b.timeMs)}
        </p>
      </div>
    </details>
  );
}

export function costText(usd: number, f: VersusFighter): string {
  if (usd > 0) return fmtCost(usd);
  return f.baseline ? 'free' : 'not recorded';
}

// ───────────────────────────── Scoreboard ─────────────────────────────

export interface StatRow {
  label: string;
  hint: string;
  a: ReactNode;
  b: ReactNode;
  better: Side | null;
}

function cmp(a: number | null, b: number | null, higherIsBetter: boolean): Side | null {
  if (a === null || b === null || Math.abs(a - b) < 1e-9) return null;
  return a > b === higherIsBetter ? 'a' : 'b';
}

export function statRows(d: VersusData): StatRow[] {
  const ta = d.totals.a;
  const tb = d.totals.b;
  const cost = (t: VersusTotals, f: VersusFighter) => (t.costUsd > 0 ? t.costUsd : null) ?? (f.baseline ? 0 : null);
  const ca = cost(ta, d.a);
  const cb = cost(tb, d.b);
  return [
    { label: 'Rounds won', hint: `out of ${d.rounds.length}${d.ties ? `, ${d.ties} drawn` : ''}`, a: ta.roundsWon, b: tb.roundsWon, better: cmp(ta.roundsWon, tb.roundsWon, true) },
    { label: 'Average score', hint: 'out of 100, across these tests', a: ta.avgScore === null ? 'not recorded' : Math.round(ta.avgScore), b: tb.avgScore === null ? 'not recorded' : Math.round(tb.avgScore), better: cmp(ta.avgScore, tb.avgScore, true) },
    { label: 'Total cost', hint: 'to run these tests once', a: ca === null ? 'not recorded' : ca === 0 ? 'free' : fmtCost(ca), b: cb === null ? 'not recorded' : cb === 0 ? 'free' : fmtCost(cb), better: ca && cb ? cmp(ca, cb, false) : null },
    { label: 'Total time', hint: 'one question after another', a: fmtMs(ta.timeMs), b: fmtMs(tb.timeMs), better: cmp(ta.timeMs, tb.timeMs, false) },
    { label: 'Writing speed', hint: 'tokens written per second', a: ta.tokensPerSec === null ? 'not recorded' : Math.round(ta.tokensPerSec), b: tb.tokensPerSec === null ? 'not recorded' : Math.round(tb.tokensPerSec), better: cmp(ta.tokensPerSec, tb.tokensPerSec, true) },
    { label: 'Value', hint: 'score points per dollar', a: ta.value === null ? 'not recorded' : Math.round(ta.value).toLocaleString('en-US'), b: tb.value === null ? 'not recorded' : Math.round(tb.value).toLocaleString('en-US'), better: cmp(ta.value, tb.value, true) },
  ];
}

/** A strip of small dots, one per round, coloured by who won it. */
export function RoundStrip({ d, colors, upto }: { d: VersusData; colors: Corners; upto?: number }) {
  return (
    <div className="vx-strip" aria-label="Who won each round">
      {d.rounds.map((r, i) => (
        <span
          key={r.testId}
          className={cx('vx-dot', r.winner === 'tie' && 'tie', upto !== undefined && i > upto && 'future', upto === i && 'now')}
          style={r.winner === 'tie' ? undefined : { background: colors[r.winner] }}
          title={`${r.testName}: ${r.winner === 'tie' ? 'draw' : `${nameOf(d[r.winner])} won`}`}
        />
      ))}
    </div>
  );
}
