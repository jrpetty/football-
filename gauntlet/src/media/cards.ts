/**
 * Thumbnail and Shorts card templates. Each template is a self-contained HTML
 * page at a fixed pixel size (no scripts, no external requests, system fonts
 * only) so it renders identically in headless Chromium (PNG export on the
 * server) and in the browser (live preview, and the in-browser PNG fallback).
 */
import { buildCtx, isBaselineId, pts, rankedOnTest, standings } from './common.ts';
import { HIGHLIGHT_LABELS } from './highlights.ts';
import type { CardContestant, CardData, CardKind, CardSpec, CardStyle, Highlight, StudioInput } from './types.ts';

export const CARD_STYLES: Array<{ id: CardStyle; label: string; hint: string }> = [
  { id: 'versus', label: 'Versus', hint: 'The two models’ colours, side by side' },
  { id: 'bold', label: 'Bold', hint: 'Black and yellow, huge numbers' },
  { id: 'clean', label: 'Clean', hint: 'White paper, black ink' },
  { id: 'neon', label: 'Colour', hint: 'The winner’s colour, edge to edge' },
];

export const CARD_KINDS: Array<{ id: CardKind; label: string; hint: string }> = [
  { id: 'thumbnail', label: 'YouTube thumbnail', hint: '16:9 · 1280×720' },
  { id: 'short-standings', label: 'Final standings', hint: 'Vertical · 1080×1920' },
  { id: 'short-test', label: 'Test result', hint: 'Vertical · 1080×1920' },
  { id: 'short-question', label: 'Question card', hint: 'Vertical · 1080×1920' },
  { id: 'short-highlight', label: 'Best moment', hint: 'Vertical · 1080×1920' },
];

export function cardSize(kind: CardKind): { width: number; height: number } {
  return kind === 'thumbnail' ? { width: 1280, height: 720 } : { width: 1080, height: 1920 };
}

// ─────────────────────────────── Data ───────────────────────────────

export function cardData(input: StudioInput, highlights: Highlight[]): CardData {
  const ctx = buildCtx(input);
  const cats = new Map([...(input.leaderboard?.categories ?? []), ...input.categories].map((c) => [c.id, c]));
  const st = standings(ctx);
  const rows = input.leaderboard?.rows ?? [];
  const meanAll = (id: string): number | null => {
    const xs = input.results.filter((r) => r.contestantId === id && typeof r.score === 'number').map((r) => r.score as number);
    return xs.length ? (xs.reduce((a, b) => a + b, 0) / xs.length) * 100 : null;
  };
  const contestants: CardContestant[] = input.manifest.contestants.map((c) => {
    const row = rows.find((r) => r.contestantId === c.id);
    return { id: c.id, label: c.label, vendor: c.vendor, color: c.color, score: typeof row?.index === 'number' ? row.index : meanAll(c.id), baseline: ctx.baseline.has(c.id) };
  });
  const rank = new Map(st.map((s, i) => [s.id, i]));
  contestants.sort(
    (a, b) => Number(a.baseline) - Number(b.baseline) || (rank.get(a.id) ?? 99) - (rank.get(b.id) ?? 99) || (b.score ?? -1) - (a.score ?? -1) || a.id.localeCompare(b.id),
  );
  return {
    runId: input.manifest.id,
    runName: input.manifest.name || input.manifest.id,
    contestants,
    tests: ctx.tests.map((t) => ({
      id: t.id,
      name: t.name,
      hook: t.hook,
      categoryName: cats.get(t.category)?.name ?? t.category,
      categoryColor: cats.get(t.category)?.color ?? '#64748b',
      results: rankedOnTest(ctx, t.id, { includeBaseline: true }).map((r) => {
        const c = ctx.byId.get(r.id)!;
        return { id: r.id, label: c.label, color: c.color, score: Number(pts(r.score)) };
      }),
    })),
    highlights: highlights.slice(0, 12),
  };
}

/** The batch set used by "Export all": every thumbnail style, standings, one card per test, the top highlights. */
export function defaultCards(data: CardData, style: CardStyle = 'versus', headline?: string): CardSpec[] {
  const out: CardSpec[] = CARD_STYLES.map((s) => ({ kind: 'thumbnail' as const, style: s.id, headline }));
  out.push({ kind: 'short-standings', style });
  for (const t of data.tests) if (t.results.length) out.push({ kind: 'short-test', style, testId: t.id });
  for (const t of data.tests) if (t.results.length && t.hook) out.push({ kind: 'short-question', style, testId: t.id });
  for (const h of data.highlights.slice(0, 5)) out.push({ kind: 'short-highlight', style, highlightId: h.id });
  return out;
}

/** Windows-safe file name for a card. */
export function cardFileName(spec: CardSpec, i?: number): string {
  const subject = spec.testId ?? spec.highlightId ?? '';
  const slug = `${spec.kind}-${spec.style}${subject ? `-${subject}` : ''}`
    .toLowerCase()
    .replace(/[^a-z0-9.-]+/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-|-$/g, '')
    .slice(0, 90);
  return `${i !== undefined ? `${String(i + 1).padStart(2, '0')}-` : ''}${slug}.png`;
}

// ─────────────────────────────── Rendering helpers ───────────────────────────────

const esc = (s: unknown) =>
  String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');

function hexRgb(hex: string): [number, number, number] {
  const h = hex.replace('#', '');
  const full = h.length === 3 ? h.split('').map((c) => c + c).join('') : h.padEnd(6, '0').slice(0, 6);
  const n = parseInt(full, 16);
  return Number.isNaN(n) ? [100, 116, 139] : [(n >> 16) & 255, (n >> 8) & 255, n & 255];
}

/** Near-black or white, whichever has more contrast on the colour. */
function inkOn(hex: string): string {
  const [r, g, b] = hexRgb(hex).map((v) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  }) as [number, number, number];
  const L = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  return L > 0.179 ? '#0e0f11' : '#ffffff';
}

/** Scale a font size down for long text. */
function fit(text: string, base: number, maxChars: number, min = base * 0.4): number {
  const len = [...text].length;
  return Math.round(Math.max(min, len > maxChars ? (base * maxChars) / len : base));
}

/** Short name for big type: the first word, "Nova 3 Pro" → "Nova". */
export function shortName(label: string): string {
  return label.split(/\s+/)[0] ?? label;
}

const CROWN = (size: number, color = '#f2c14e') =>
  `<svg class="crown" width="${size}" height="${Math.round(size * 0.72)}" viewBox="0 0 100 72" aria-hidden="true"><path d="M6 72 L0 14 L28 40 L50 0 L72 40 L100 14 L94 72 Z" fill="${color}"/></svg>`;

/** The Gauntlet mark (as in ui/src/components/Brand.tsx), in one ink. */
const MARK = (size: number, tile: string, line: string) =>
  `<svg width="${size}" height="${size}" viewBox="0 0 36 36" aria-hidden="true"><rect width="36" height="36" rx="8" fill="${tile}"/><path d="M26 10.5 H13 A3 3 0 0 0 10 13.5 V22.5 A3 3 0 0 0 13 25.5 H26 V18 H18.5" fill="none" stroke="${line}" stroke-width="4.2"/></svg>`;

interface Theme {
  bg: string;
  fg: string;
  muted: string;
  accent: string;
  /** What sits on the accent colour. */
  onAccent: string;
  line: string;
  /** Track behind a bar. */
  track: string;
  /** True when the page itself is a model's colour, so bars must be ink. */
  flood?: boolean;
  display: string;
}

const DISPLAY = `'Arial Black', 'Segoe UI Black', 'Helvetica Neue', Impact, 'Inter', system-ui, sans-serif`;
const TEXT = `'Segoe UI', 'Inter', system-ui, -apple-system, 'Helvetica Neue', Arial, sans-serif`;

function theme(style: CardStyle, a?: string): Theme {
  switch (style) {
    case 'bold':
      return { bg: '#0a0a0a', fg: '#ffffff', muted: '#bdbdbd', accent: '#ffd60a', onAccent: '#0a0a0a', line: '#2e2e2e', track: '#262626', display: DISPLAY };
    case 'clean':
      return { bg: '#ffffff', fg: '#141517', muted: '#5b5e63', accent: '#141517', onAccent: '#ffffff', line: '#dededa', track: '#ececea', display: DISPLAY };
    case 'neon': {
      const bg = a ?? '#282a2e';
      const ink = inkOn(bg);
      const soft = ink === '#ffffff' ? '255,255,255' : '14,15,17';
      return { bg, fg: ink, muted: `rgba(${soft},.78)`, accent: ink, onAccent: bg, line: `rgba(${soft},.22)`, track: `rgba(${soft},.16)`, flood: true, display: DISPLAY };
    }
    default:
      return { bg: '#0e0f11', fg: '#f5f5f3', muted: '#b9bbbe', accent: '#f5f5f3', onAccent: '#0e0f11', line: 'rgba(255,255,255,.14)', track: 'rgba(255,255,255,.1)', display: DISPLAY };
  }
}

const brand = (t: Theme, size: number) => `<div class="brand">${MARK(size, t.accent, t.onAccent)}Gauntlet</div>`;

function page(width: number, height: number, t: Theme, css: string, body: string): string {
  return `<!doctype html><html><head><meta charset="utf-8"><title>Gauntlet card</title><style>
*{box-sizing:border-box;margin:0;padding:0}
html,body{width:${width}px;height:${height}px;overflow:hidden}
body{background:${t.bg};color:${t.fg};font-family:${TEXT};-webkit-font-smoothing:antialiased}
.card{position:relative;width:${width}px;height:${height}px;overflow:hidden}
.disp{font-family:${t.display};font-weight:900;letter-spacing:-.03em;line-height:.95}
.muted{color:${t.muted}}
.brand{position:absolute;display:flex;align-items:center;gap:14px;font-weight:700}
${css}
</style></head><body><div class="card">${body}</div></body></html>`;
}

// ─────────────────────────────── Templates ───────────────────────────────

function thumbnail(data: CardData, spec: CardSpec): string {
  const { width, height } = cardSize('thumbnail');
  const comps = data.contestants.filter((c) => !c.baseline);
  const a = comps.find((c) => c.id === spec.a) ?? comps[0] ?? data.contestants[0];
  const b = comps.find((c) => c.id === spec.b && c.id !== a?.id) ?? comps.find((c) => c.id !== a?.id) ?? data.contestants.find((c) => c.id !== a?.id);
  const aWins = !b || (a?.score ?? -1) >= (b.score ?? -1);
  // Two equal numbers on screen: nobody is crowned or dimmed.
  const tie = !!a && !!b && a.score !== null && b.score !== null && Math.round(a.score) === Math.round(b.score);
  const t = theme(spec.style, aWins ? a?.color : b?.color);
  if (!a) return page(width, height, t, '', `<div class="disp" style="font-size:90px;padding:80px">No results yet</div>`);
  const pt = (c: CardContestant | undefined) => (c && c.score !== null ? String(Math.round(c.score)) : '–');
  const words = spec.headline?.trim() || (b ? `${shortName(a.label)} vs ${shortName(b.label)}` : shortName(a.label));
  // Bold shouts: it is the one style in capitals.
  const headline = spec.style === 'bold' ? words.toUpperCase() : words;
  const hSize = fit(headline, 112, spec.style === 'bold' ? 13 : 15, 46);

  if (spec.style === 'versus' && b) {
    const half = (c: CardContestant, win: boolean) => {
      const ink = inkOn(c.color);
      return `<div class="half${win || tie ? '' : ' lose'}" style="background:${c.color};color:${ink}">
        <div class="score disp">${esc(pt(c))}</div>
        <div class="name disp" style="font-size:${fit(c.label, 56, 15, 28)}px">${win && !tie ? CROWN(58, ink) : ''}${esc(c.label)}</div>
      </div>`;
    };
    return page(
      width,
      height,
      t,
      `.head{position:absolute;left:44px;right:44px;top:0;height:170px;display:flex;align-items:center}
       .halves{position:absolute;left:0;right:0;top:170px;bottom:0;display:flex}
       .half{flex:1;min-width:0;padding:44px 44px 40px;display:flex;flex-direction:column;justify-content:space-between}
       .lose .score{opacity:.5}
       .score{font-size:350px;line-height:.78;letter-spacing:-.05em}
       .name{display:flex;align-items:center;gap:18px;white-space:nowrap}
       .brand{right:44px;top:62px;font-size:28px}`,
      `<div class="head disp" style="font-size:${hSize}px">${esc(headline)}</div>${brand(t, 40)}
       <div class="halves">${half(a, aWins)}${half(b, !aWins)}</div>`,
    );
  }

  // Bold / clean / colour: the headline, then the two scores standing on their bars.
  const col = (c: CardContestant, win: boolean) => `
    <div class="col${win || tie ? '' : ' lose'}">
      <div class="num disp" style="color:${spec.style === 'bold' && (win || tie) ? t.accent : t.fg}">${esc(pt(c))}</div>
      <div class="bar" style="background:${t.flood ? t.fg : c.color}"></div>
      <div class="lbl disp" style="font-size:${fit(c.label, 50, 15, 26)}px">${win && !tie ? CROWN(52, t.flood || spec.style === 'clean' ? t.fg : t.accent) : ''}${esc(c.label)}</div>
    </div>`;
  return page(
    width,
    height,
    t,
    `.head{position:absolute;top:48px;left:60px;right:60px}
     .row{position:absolute;left:60px;right:60px;bottom:56px;display:flex;align-items:flex-end;gap:60px}
     .col{flex:1;min-width:0;display:flex;flex-direction:column;gap:26px}
     .lose .num,.lose .lbl{opacity:.55}
     .num{font-size:320px;line-height:.78;letter-spacing:-.05em}
     .bar{height:26px;border-radius:4px}
     .lbl{display:flex;align-items:center;gap:16px;white-space:nowrap}
     .brand{right:60px;top:60px;font-size:28px}`,
    `<div class="head disp" style="font-size:${hSize}px">${esc(headline)}</div>
     <div class="row">${col(a, aWins)}${b ? col(b, !aWins) : ''}</div>${brand(t, 40)}`,
  );
}

/** Shared layout of the vertical cards: a small line, a big title, the body, the mark. Clear of the app buttons. */
function shortCss(t: Theme, tSize: number, css: string): string {
  return `.col{position:absolute;left:80px;right:80px;top:150px;bottom:300px;display:flex;flex-direction:column;justify-content:center;gap:56px}
     .eyebrow{font-size:36px;font-weight:600;color:${t.muted};margin-bottom:22px}
     .title{font-size:${tSize}px}
     .body{display:flex;flex-direction:column}
     .brand{left:80px;bottom:170px;font-size:38px}
     ${css}`;
}

function shortShell(t: Theme, eyebrow: string, title: string, inner: string, css: string, tSize = fit(title, 136, 13, 62)): string {
  const { width, height } = cardSize('short-standings');
  return page(
    width,
    height,
    t,
    shortCss(t, tSize, css),
    `<div class="col"><div><div class="eyebrow">${esc(eyebrow)}</div><div class="title disp">${esc(title)}</div></div>
     <div class="body">${inner}</div></div>${brand(t, 54)}`,
  );
}

function barRows(t: Theme, rows: Array<{ label: string; color: string; score: number | null; crown?: boolean; dim?: boolean }>): string {
  return rows
    .map(
      (r) => `<div class="brow${r.dim ? ' dim' : ''}">
        <div class="bmain">
          <div class="bname" style="font-size:${fit(r.label, 48, 18, 30)}px">${esc(r.label)}${r.crown ? CROWN(44, t.fg) : ''}</div>
          <div class="btrack"><div class="bfill" style="width:${r.score === null ? 0 : Math.max(1, r.score)}%;background:${t.flood ? t.fg : r.color}"></div></div>
        </div>
        <div class="bscore disp">${r.score === null ? '–' : Math.round(r.score)}</div>
      </div>`,
    )
    .join('');
}

const BAR_CSS = (t: Theme) => `.brow{display:flex;align-items:center;gap:36px;padding:22px 0;border-top:2px solid ${t.line}}
  .brow.dim{color:${t.muted}}
  .bmain{flex:1;min-width:0;display:flex;flex-direction:column;gap:14px}
  .bname{font-weight:700;letter-spacing:-.015em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;display:flex;align-items:center;gap:16px}
  .bname .crown{flex:none}
  .btrack{height:30px;border-radius:4px;background:${t.track};overflow:hidden}
  .bfill{height:100%;border-radius:4px}
  .bscore{font-size:104px;min-width:180px;text-align:right;line-height:.8}`;

function shortStandings(data: CardData, spec: CardSpec): string {
  const comps = data.contestants.filter((c) => !c.baseline).slice(0, 7);
  const t = theme(spec.style, comps[0]?.color);
  const base = data.contestants.find((c) => c.baseline);
  const rows = comps.map((c, i) => ({ label: c.label, color: c.color, score: c.score, crown: i === 0 }));
  const extra = base ? barRows(t, [{ label: 'Random guessing', color: '#8b8e93', score: base.score, dim: true }]) : '';
  return shortShell(t, data.runName, spec.headline?.trim() || 'Final standings', barRows(t, rows) + extra, BAR_CSS(t));
}

function shortTest(data: CardData, spec: CardSpec): string {
  const test = data.tests.find((x) => x.id === spec.testId) ?? data.tests[0];
  const t = theme(spec.style, test?.results[0]?.color);
  if (!test) return shortShell(t, data.runName, 'No tests', '', '');
  const rows = test.results.slice(0, 7).map((r, i) => {
    const dim = isBaselineId({ id: r.id, label: r.label });
    return { label: dim ? 'Random guessing' : r.label, color: dim ? '#8b8e93' : r.color, score: r.score, crown: i === 0 && r.score > (test.results[1]?.score ?? -1), dim };
  });
  const hook = test.hook ? `<div class="hook muted" style="font-size:${fit(test.hook, 44, 70, 32)}px">${esc(test.hook)}</div>` : '';
  return shortShell(t, test.categoryName, spec.headline?.trim() || test.name, hook + barRows(t, rows), `${BAR_CSS(t)} .hook{line-height:1.35;margin-bottom:36px}`);
}

function shortQuestion(data: CardData, spec: CardSpec): string {
  const test = data.tests.find((x) => x.id === spec.testId) ?? data.tests.find((x) => x.hook) ?? data.tests[0];
  const t = theme(spec.style, test?.results[0]?.color);
  if (!test) return shortShell(t, data.runName, 'No tests', '', '');
  const q = spec.headline?.trim() || test.hook || `Can AI beat ${test.name}?`;
  const res = test.results.filter((r) => !isBaselineId({ id: r.id, label: r.label })).slice(0, 6);
  const chips = res
    .map((r) => {
      const pass = r.score >= 50;
      return `<div class="qrow">
        <div class="mark" style="background:${pass ? '#0a8a0a' : '#d03b3b'}">${pass ? '✓' : '✗'}</div>
        <div class="qname" style="font-size:${fit(r.label, 50, 18, 30)}px">${t.flood ? '' : `<span class="dot" style="background:${r.color}"></span>`}${esc(r.label)}</div>
        <div class="qscore disp">${r.score}</div>
      </div>`;
    })
    .join('');
  return shortShell(
    t,
    test.name,
    q,
    `<div class="sub">We put it to ${res.length} AI ${res.length === 1 ? 'model' : 'models'}. Score out of 100:</div>${chips}`,
    `.sub{font-size:38px;color:${t.muted};margin-bottom:26px}
     .qrow{display:flex;align-items:center;gap:28px;padding:18px 0;border-top:2px solid ${t.line}}
     .mark{width:70px;height:70px;border-radius:50%;display:grid;place-items:center;color:#fff;font-size:42px;font-weight:900;flex:none}
     .qname{flex:1;min-width:0;font-weight:700;letter-spacing:-.015em;display:flex;align-items:center;gap:18px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
     .dot{width:26px;height:26px;border-radius:5px;flex:none}
     .qscore{font-size:88px;line-height:.8}`,
    fit(q, 116, 34, 60),
  );
}

function shortHighlight(data: CardData, spec: CardSpec): string {
  const h = data.highlights.find((x) => x.id === spec.highlightId) ?? data.highlights[0];
  const who = h ? data.contestants.find((c) => c.id === h.contestantIds[0]) : undefined;
  const t = theme(spec.style, who?.color);
  if (!h) return shortShell(t, data.runName, 'No highlights yet', '', '');
  const title = spec.headline?.trim() || h.title;
  const tiles = h.evidence
    .slice(0, 4)
    .map((e) => `<div class="tile"><div class="tv disp" style="font-size:${fit(e.display, 128, 5, 60)}px">${esc(e.display)}</div><div class="tl">${esc(e.label)}</div></div>`)
    .join('');
  return shortShell(
    t,
    HIGHLIGHT_LABELS[h.type],
    title,
    `<div class="why" style="font-size:${fit(h.why, 44, 150, 32)}px">${esc(h.why)}</div><div class="tiles">${tiles}</div>`,
    `.why{line-height:1.38;color:${t.muted}}
     .tiles{display:grid;grid-template-columns:1fr 1fr;gap:0 48px;margin-top:52px}
     .tile{padding:28px 0 34px;display:flex;flex-direction:column;gap:14px;border-top:2px solid ${t.line}}
     .tl{font-size:32px;line-height:1.25;color:${t.muted}}
     ${who && !t.flood ? `.title:before{content:"";display:block;width:180px;height:20px;border-radius:4px;background:${who.color};margin-bottom:44px}` : ''}
     ${spec.style === 'bold' ? `.title{color:${t.accent}}` : ''}`,
    fit(title, 116, 26, 62),
  );
}

export function renderCardHtml(data: CardData, spec: CardSpec): string {
  switch (spec.kind) {
    case 'thumbnail':
      return thumbnail(data, spec);
    case 'short-standings':
      return shortStandings(data, spec);
    case 'short-test':
      return shortTest(data, spec);
    case 'short-question':
      return shortQuestion(data, spec);
    case 'short-highlight':
      return shortHighlight(data, spec);
  }
}

export function cardTitle(data: CardData, spec: CardSpec): string {
  const kind = CARD_KINDS.find((k) => k.id === spec.kind)?.label ?? spec.kind;
  const subject =
    spec.kind === 'short-test' || spec.kind === 'short-question'
      ? data.tests.find((t) => t.id === spec.testId)?.name
      : spec.kind === 'short-highlight'
        ? data.highlights.find((h) => h.id === spec.highlightId)?.title
        : undefined;
  return subject ? `${kind}: ${subject}` : `${kind} (${CARD_STYLES.find((s) => s.id === spec.style)?.label ?? spec.style})`;
}
