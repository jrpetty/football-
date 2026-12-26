/**
 * The Head to Head Shorts card: a vertical 1080×1920 "A vs B" result. Like the
 * Studio cards (src/media/cards.ts) it is one self-contained HTML page (no
 * scripts, no external files, system fonts), so it renders identically in
 * headless Chrome (server PNG) and in the browser (preview and PNG fallback).
 */
import { money, pts } from '../media/common.ts';
import { cornerColors, hexRgb } from './colors.ts';
import type { VersusData, VersusFighter, VersusRound } from './types.ts';
import { nameOf, resultHeadline } from './words.ts';

/** Most round rows on the card. */
const MAX_ROWS = 8;

export const VERSUS_CARD = { width: 1080, height: 1920 } as const;

const DISPLAY = `'Arial Black', 'Segoe UI Black', 'Helvetica Neue', Impact, 'Inter', system-ui, sans-serif`;
const TEXT = `'Segoe UI', 'Inter', system-ui, -apple-system, 'Helvetica Neue', Arial, sans-serif`;

const esc = (s: unknown) =>
  String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');

/** Scale a font size down for long text. */
function fit(text: string, base: number, maxChars: number, min = base * 0.45): number {
  const len = [...text].length;
  return Math.round(Math.max(min, len > maxChars ? (base * maxChars) / len : base));
}

function slug(s: string): string {
  return s
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 40);
}

export function versusCardFileName(d: VersusData): string {
  return `versus-${slug(nameOf(d.a)) || 'a'}-vs-${slug(nameOf(d.b)) || 'b'}.png`;
}

const MARK = (size: number) =>
  `<svg width="${size}" height="${size}" viewBox="0 0 36 36" aria-hidden="true"><rect width="36" height="36" rx="8" fill="#f5f5f3"/><path d="M26 10.5 H13 A3 3 0 0 0 10 13.5 V22.5 A3 3 0 0 0 13 25.5 H26 V18 H18.5" fill="none" stroke="#0e0f11" stroke-width="4.2"/></svg>`;

/** Near-black or white, whichever has more contrast on the colour (large type on a solid block). */
function ink(color: string): string {
  const [r, g, b] = hexRgb(color).map((v) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  }) as [number, number, number];
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.179 ? '#0e0f11' : '#ffffff';
}

function corner(f: VersusFighter, color: string, side: 'a' | 'b', lost: boolean, rounds: number): string {
  const name = nameOf(f);
  return `<div class="corner ${side}${lost ? ' lost' : ''}" style="background:${color};color:${ink(color)}">
    <div class="nm disp" style="font-size:${fit(name, 72, 11, 38)}px">${esc(name)}</div>
    <div class="rounds disp">${rounds}</div>
  </div>`;
}

function row(r: VersusRound, ca: string, cb: string, h: number): string {
  const sa = r.a.score ?? 0;
  const sb = r.b.score ?? 0;
  const nameSize = Math.min(32, Math.round(h * 0.33));
  const num = Math.min(58, Math.round(h * 0.56));
  return `<div class="row" style="height:${h}px">
    <span class="sc disp${r.winner === 'b' ? ' dim' : ''}" style="font-size:${num}px">${pts(sa)}</span>
    <div class="mid">
      <div class="rt" style="font-size:${nameSize}px">${esc(r.testName)}</div>
      <div class="rb">
        <div class="tr l"><div class="fl${r.winner === 'b' ? ' dim' : ''}" style="width:${sa > 0 ? Math.max(1.5, sa * 100) : 0}%;background:${ca}"></div></div>
        <div class="tr r"><div class="fl${r.winner === 'a' ? ' dim' : ''}" style="width:${sb > 0 ? Math.max(1.5, sb * 100) : 0}%;background:${cb}"></div></div>
      </div>
    </div>
    <span class="sc r disp${r.winner === 'a' ? ' dim' : ''}" style="font-size:${num}px">${pts(sb)}</span>
  </div>`;
}

function stat(label: string, a: string, b: string, better: 'a' | 'b' | null): string {
  return `<div class="st"><div class="sv disp${better === 'b' ? ' dim' : ''}">${esc(a)}</div><div class="sl">${esc(label)}</div><div class="sv r disp${better === 'a' ? ' dim' : ''}">${esc(b)}</div></div>`;
}

const cmp = (a: number | null, b: number | null, higher: boolean): 'a' | 'b' | null => {
  if (a === null || b === null || a === b) return null;
  return (a > b) === higher ? 'a' : 'b';
};

export function renderVersusCardHtml(d: VersusData): string {
  const { width, height } = VERSUS_CARD;
  const col = cornerColors(d.a.color, d.b.color);
  const headline = resultHeadline(d);
  // Up to MAX_ROWS rounds stay readable on a phone; with more, show the most one-sided ones (in round order).
  const keep = new Set([...d.rounds].sort((x, y) => y.margin - x.margin).slice(0, MAX_ROWS).map((r) => r.testId));
  const shown = d.rounds.filter((r) => keep.has(r.testId));
  const more = d.rounds.length - shown.length;
  const rowH = shown.length ? Math.max(64, Math.min(104, Math.floor(690 / (shown.length + (more > 0 ? 1 : 0))))) : 0;
  const ta = d.totals.a;
  const tb = d.totals.b;
  const scope = d.scope.kind === 'run' ? d.scope.runName : 'All stored results';
  const body = `
  <div class="face">
    ${corner(d.a, col.a, 'a', d.winner === 'b', ta.roundsWon)}
    ${corner(d.b, col.b, 'b', d.winner === 'a', tb.roundsWon)}
    <div class="vs disp">vs</div>
  </div>
  <div class="wrap">
    <div class="head disp" style="font-size:${fit(headline, 92, 21, 46)}px">${esc(headline).replace(/(\d+–\d+)$/, '<span style="white-space:nowrap">$1</span>')}</div>
    <div class="rounds-list">
      ${shown.length ? shown.map((r) => row(r, col.a, col.b, rowH)).join('') : '<div class="more">These two models have no test in common yet.</div>'}
      ${more > 0 ? `<div class="more">The ${shown.length} most one-sided of ${d.rounds.length} rounds</div>` : ''}
    </div>
    <div class="stats">
      ${stat('Average score', ta.avgScore === null ? '–' : String(Math.round(ta.avgScore)), tb.avgScore === null ? '–' : String(Math.round(tb.avgScore)), cmp(ta.avgScore, tb.avgScore, true))}
      ${stat('Cost of these tests', ta.costUsd > 0 ? money(ta.costUsd) : 'not recorded', tb.costUsd > 0 ? money(tb.costUsd) : 'not recorded', ta.costUsd > 0 && tb.costUsd > 0 ? cmp(ta.costUsd, tb.costUsd, false) : null)}
    </div>
    <div class="foot">${MARK(44)}<b>Gauntlet</b><span>Out of 100. Less than ${d.tieMargin} points apart is a draw. ${esc(scope)}</span></div>
  </div>`;

  // Clear of the app's own buttons: nothing in the bottom 190px or the very top.
  const css = `
*{box-sizing:border-box;margin:0;padding:0}
html,body{width:${width}px;height:${height}px;overflow:hidden}
body{background:#0e0f11;color:#f5f5f3;font-family:${TEXT};-webkit-font-smoothing:antialiased}
.card{position:relative;width:${width}px;height:${height}px;overflow:hidden}
.disp{font-family:${DISPLAY};font-weight:900;letter-spacing:-.03em;line-height:.95}
.dim{opacity:.45}
.face{position:absolute;left:0;right:0;top:0;height:600px;display:flex}
.corner{flex:1;min-width:0;padding:130px 44px 44px;display:flex;flex-direction:column;justify-content:space-between}
.corner.a{padding-left:60px}
.corner.b{padding-right:60px;text-align:right}
.corner.lost .rounds{opacity:.5}
.rounds{font-size:290px;line-height:.76;letter-spacing:-.05em}
.nm{overflow-wrap:anywhere;display:-webkit-box;-webkit-line-clamp:3;-webkit-box-orient:vertical;overflow:hidden;line-height:1;padding-bottom:8px}
.vs{position:absolute;left:50%;bottom:0;transform:translateX(-50%);padding:16px 30px 20px;border-radius:16px 16px 0 0;background:#0e0f11;font-size:52px}
.wrap{position:absolute;left:60px;right:60px;top:640px;bottom:190px;display:flex;flex-direction:column;gap:24px}
.head{flex:none}
.rounds-list{flex:1;min-height:0;display:flex;flex-direction:column;justify-content:center}
.row{flex:none;display:flex;align-items:center;gap:26px;border-top:2px solid rgba(255,255,255,.12)}
.mid{flex:1;min-width:0;display:flex;flex-direction:column;gap:9px}
.rt{text-align:center;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.rb{display:flex;gap:6px}
.sc{width:118px;flex:none}
.sc.r{text-align:right}
.tr{flex:1;height:24px;border-radius:4px;background:rgba(255,255,255,.1);display:flex;overflow:hidden}
.tr.l{justify-content:flex-end}
.fl{height:100%;border-radius:4px}
.more{flex:none;font-size:28px;color:#b9bbbe;text-align:center;padding:14px}
.stats{flex:none}
.st{display:flex;align-items:center;gap:18px;border-top:2px solid rgba(255,255,255,.12);padding:16px 0}
.sv{flex:1;font-size:50px}
.sv.r{text-align:right}
.sl{font-size:30px;color:#b9bbbe}
.foot{flex:none;display:flex;align-items:center;gap:16px;font-size:24px;color:#b9bbbe;white-space:nowrap}
.foot b{font-size:32px;color:#f5f5f3}
.foot span{overflow:hidden;text-overflow:ellipsis;margin-left:auto}`;

  return `<!doctype html><html><head><meta charset="utf-8"><title>Gauntlet head to head</title><style>${css}</style></head><body><div class="card">${body}</div></body></html>`;
}
