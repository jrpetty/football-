/**
 * A question set as a typed page (Everyday Life, and any prompt test with no drawing of its own): its headings, its
 * "a | b | c" tables and its lists, read from the prompt's own layout.
 */
import type { ReactNode } from 'react';
import './life.css';

/** The question as a typed page: headings, tables ("a | b | c") and lists read from the prompt's own layout. */
export function TypedPage({ text, lines = 60 }: { text: string; lines?: number }) {
  // The page ends where the instructions about the answer's format begin.
  const body = text.split(/\n(?=(?:Answer|Reply|Give your answer|Finish|End)\b[^\n]*(?:JSON|format)|```)/)[0]!;
  const out: ReactNode[] = [];
  let rows: string[][] = [];
  const flush = () => {
    if (!rows.length) return;
    const [head, ...rest] = rows;
    out.push(
      <table key={out.length}>
        <thead>
          <tr>
            {head!.map((c, i) => (
              <th key={i}>{c}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rest.map((r, i) => (
            <tr key={i}>
              {r.map((c, j) => (
                <td key={j}>{c}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>,
    );
    rows = [];
  };
  for (const raw of body.split('\n').slice(0, lines)) {
    const line = raw.trim();
    if (line.includes(' | ')) {
      if (!/^[\s|:-]+$/.test(line)) rows.push(line.replace(/^\||\|$/g, '').split('|').map((x) => x.trim()));
      continue;
    }
    flush();
    if (!line || /^```/.test(line)) continue;
    const k = out.length;
    if (/^#+ /.test(line)) out.push(<h5 key={k}>{line.replace(/^#+ /, '')}</h5>);
    else if (line.length < 90 && /^[A-Z][A-Z ,’'&/-]{4,}(?:\(.*\)|:)?$/.test(line)) out.push(<h5 key={k}>{line}</h5>);
    else if (/^[-•] /.test(line)) out.push(<p key={k} className="li">{line.slice(2)}</p>);
    else out.push(<p key={k}>{line}</p>);
  }
  flush();
  return <div className="tp-page">{out}</div>;
}
