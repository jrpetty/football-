/**
 * Everyday Life in the close-up and the Result Inspector: the question as a typed page, the model's JSON answer as a
 * readable sheet (what it said, in rows and small tables), and the scorer's own checks, the failed ones first.
 * Read only from the recorded reply and score detail; nothing is re-marked here.
 */
import { useMemo } from 'react';
import type { ReactNode } from 'react';
import type { CaseVisualInput } from '../../../../../src/presenter/visuals/common.ts';
import { humanize } from '../../../../../src/presenter/visuals/business.ts';
import type { KindProps } from '../../../components/viz/closeup/types.ts';
import { VizFrame } from '../../../components/viz/VizFrame.tsx';
import '../../../components/viz/closeup/closeup.css';
import type { DocEntry } from '../people-money/types.ts';
import { DocBeats, Paper, Tick } from '../people-money/kit.tsx';
import { TypedPage } from './TypedPage.tsx';
import './life.css';

type Json = null | string | number | boolean | Json[] | { [k: string]: Json };
interface Check {
  label: string;
  passed: boolean;
  detail?: string;
}

/** The last JSON object in a reply (fenced or bare); null when there is none. */
export function answerJson(reply: string): Json | null {
  const fenced = [...reply.matchAll(/```(?:json)?\s*([\s\S]*?)```/g)].map((m) => m[1]!);
  const bare = reply.includes('{') ? [reply.slice(reply.indexOf('{'), reply.lastIndexOf('}') + 1)] : [];
  for (const text of [...fenced.reverse(), ...bare]) {
    try {
      const v = JSON.parse(text) as Json;
      if (v && typeof v === 'object') return v;
    } catch {
      /* the next candidate */
    }
  }
  return null;
}

const isObj = (v: Json | undefined): v is { [k: string]: Json } => !!v && typeof v === 'object' && !Array.isArray(v);
const flat = (v: Json): string => (v === null ? 'none' : typeof v === 'boolean' ? (v ? 'yes' : 'no') : Array.isArray(v) ? v.map(flat).join(', ') || 'none' : isObj(v) ? Object.entries(v).map(([k, x]) => `${humanize(k)} ${flat(x)}`).join(', ') : typeof v === 'number' ? v.toLocaleString('en-GB', { maximumFractionDigits: 2, minimumFractionDigits: Number.isInteger(v) ? 0 : 2 }) : v);
const title = (k: string) => {
  // People and option letters are already names; field names are turned into words.
  const w = /^[A-Z][a-z]+$|^[A-Z0-9]{1,4}$/.test(k) ? k : humanize(k.replace(/([a-z])([A-Z])/g, (_, a: string, b: string) => `${a} ${b.toLowerCase()}`));
  return w.charAt(0).toUpperCase() + w.slice(1);
};

/** An answer object as a sheet; a value whose own check failed is marked in red (when the check names it). */
function Sheet({ value, failed }: { value: Json; failed: ReadonlySet<string> }) {
  const cell = (v: Json, path: string, key?: string) => (
    <td key={key} className={failed.has(path) || (Array.isArray(v) && [...failed].some((f) => f.startsWith(`${path}[`))) ? 'bad' : undefined}>
      {flat(v)}
    </td>
  );
  const block = (v: Json, path: string, name: string): ReactNode => {
    if (Array.isArray(v) && v.length && v.every(isObj)) {
      const cols = [...new Set(v.flatMap((x) => Object.keys(x)))];
      return (
        <div key={path}>
          {name && <h5>{title(name)}</h5>}
          <table>
            <thead>
              <tr>
                {cols.map((c) => (
                  <th key={c} scope="col">
                    {title(c)}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {v.map((x, i) => (
                <tr key={i}>
                  {cols.map((c) => cell(x[c] ?? null, `${path}[${i}].${c}`, c))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      );
    }
    if (!isObj(v)) return null;
    const here = (k: string) => (path ? `${path}.${k}` : k);
    const nested = (x: Json) => isObj(x) || (Array.isArray(x) && x.length > 0 && x.every(isObj));
    const rows = Object.entries(v).filter(([, x]) => !nested(x));
    return (
      <div key={path || 'root'} className={path ? undefined : 'lf-sheet'}>
        {name && <h5>{title(name)}</h5>}
        {rows.length > 0 && (
          <table>
            <tbody>
              {rows.map(([k, x]) => (
                <tr key={k}>
                  <th scope="row">{title(k)}</th>
                  {cell(x, here(k))}
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {Object.entries(v)
          .filter(([, x]) => nested(x))
          .map(([k, x]) => block(x, here(k), k))}
      </div>
    );
  };
  return <Paper>{Array.isArray(value) ? <div className="lf-sheet">{block(value, '', '')}</div> : block(value, '', '')}</Paper>;
}

const checksOf = (input: CaseVisualInput): Check[] => (input.detail.items ?? []).map((i) => ({ label: i.label, passed: !!i.passed, detail: i.detail }));
const failedPaths = (checks: Check[]) => new Set(checks.filter((c) => !c.passed).map((c) => c.label));
/** "balances.Mia" → "Balances, Mia"; the scorer's own sentences stay as they are. */
const checkName = (l: string) => (/^[\w$]+([.[][\w\]]+)*$/.test(l) ? l.split(/[.[\]]+/).filter(Boolean).map((x) => (/^\d+$/.test(x) ? `no. ${Number(x) + 1}` : title(x))).join(', ') : l);

function Checks({ checks, max = 8 }: { checks: Check[]; max?: number }) {
  const failed = checks.filter((c) => !c.passed);
  const shown = failed.length ? failed.slice(0, max) : checks.slice(0, max);
  const rest = checks.length - shown.length;
  if (!checks.length) return null;
  return (
    <ul className="lf-checks">
      {shown.map((c, i) => (
        <li key={i}>
          <Tick ok={c.passed} />
          <span>
            {checkName(c.label)}
            {c.detail && !c.passed && <small>{c.detail}</small>}
          </span>
        </li>
      ))}
      {rest > 0 && (
        <li className="muted">
          <span />
          <span>{failed.length > max ? `${failed.length - max} more wrong, ` : ''}{checks.length - failed.length > 0 && failed.length > 0 ? `${checks.length - failed.length} right` : `${rest} more`}</span>
        </li>
      )}
    </ul>
  );
}

const lastReply = (i: CaseVisualInput) => i.replies[i.replies.length - 1] ?? '';

function sentenceOf(checks: Check[]): string | null {
  if (!checks.length) return null;
  const right = checks.filter((c) => c.passed).length;
  return right === checks.length ? `All ${checks.length} checks passed.` : `${right} of ${checks.length} checks passed.`;
}

function LifeBeats(p: KindProps) {
  const text = p.q.turns[0] ?? '';
  const ans = useMemo(() => (p.a ? answerJson(lastReply(p.a)) : null), [p.a]);
  const checks = useMemo(() => (p.a ? checksOf(p.a) : []), [p.a]);
  const key = (p.q.expected as { reference?: Json } | undefined)?.reference ?? null;
  const sentence = sentenceOf(checks);
  return (
    <div className="pm-closeup lf-closeup">
      <DocBeats
        prompt={p.prompt}
        reply={p.reply}
        answerHead={p.answerHead}
        verdict={p.verdict}
        sentence={sentence}
        question={{ title: 'The question', alt: text.slice(0, 600), node: <TypedPage text={text} /> }}
        keyBeat={key && typeof key === 'object' ? { title: 'The correct answer', sub: 'From an exact calculator or search', alt: flat(key), node: <Sheet value={key} failed={new Set()} /> } : null}
        answer={
          p.a
            ? ans
              ? { title: 'The model’s answer', alt: flat(ans), node: <Sheet value={ans} failed={failedPaths(checks)} /> }
              : { title: 'The model’s answer', alt: 'No readable answer.', node: <p className="lc-empty">The reply has no answer in the form the question asked for.</p> }
            : null
        }
        result={p.a ? { title: 'The result', alt: sentence ?? '', node: <Checks checks={checks} /> } : null}
      />
    </div>
  );
}

export const LIFE_VISUAL: DocEntry = {
  family: 'extraction',
  caption: 'The model’s answer as a sheet, with every check it passed or failed.',
  build: (input) => {
    const ans = answerJson(lastReply(input));
    return ans ? { ans, checks: checksOf(input) } : null;
  },
  render: (model, mode, input) => {
    const { ans, checks } = model as { ans: Json; checks: Check[] };
    const right = checks.filter((c) => c.passed).length;
    return (
      <VizFrame
        mode={mode}
        tone={input.score === 1 ? 'good' : (input.score ?? 0) > 0 ? 'half' : 'bad'}
        className="pm-inline"
        eyebrow="The answer, checked against an exact result"
        headline={sentenceOf(checks) ?? 'The answer'}
        big={checks.length ? `${right}/${checks.length}` : undefined}
        bigSub="checks"
      >
        <div className="pm-doc-root pm-pile">
          <Sheet value={ans} failed={failedPaths(checks)} />
          <Checks checks={checks} />
        </div>
      </VizFrame>
    );
  },
  Beats: LifeBeats,
};
