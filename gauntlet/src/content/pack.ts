/**
 * Content packs: one finished run, turned into everything a person or an AI assistant needs to write and post about it
 * (who won, the best moments, a draft script, title ideas, a description, the facts it may use, and what it must not say).
 *
 * Pure data in, data out, so the server, the MCP connection and the UI's demo mode all build the same pack.
 * Every number comes from the stored results; nothing here is written by a model.
 */
import type { CurrencySettings } from '../core/currency.ts';
import { formatMoney } from '../core/currency.ts';
import { buildCtx, idx, label, numberTokens, rankedOnTest, scoreWords, standings } from '../media/common.ts';
import type { StudioInput, StudioPayload } from '../media/types.ts';

export const PACK_FORMAT = 'gauntlet-content/1';
export const PACK_FILE = 'content.json';
export const INDEX_FILE = 'index.json';
export const GUIDE_FILE = 'START-HERE.md';

export interface PackStanding {
  rank: number;
  id: string;
  model: string;
  company: string;
  /** Out of 100. */
  score: number;
  /** What its answers cost in this run, in the owner's currency. Null when its answers were pasted in by hand. */
  cost: string | null;
  colour: string;
}

export interface PackMoment {
  title: string;
  why: string;
  /** The exact figures behind it, e.g. "Score gap: 18". */
  facts: string[];
  /** Opens the moment in Gauntlet, ready to record. */
  link: string;
  clipSeconds: number;
}

export interface PackImage {
  file: string;
  kind: 'thumbnail' | 'vertical';
  /** What is on it. */
  shows: string;
  width: number;
  height: number;
  url?: string;
}

export interface ContentPack {
  format: typeof PACK_FORMAT;
  runId: string;
  name: string;
  status: string;
  finishedAt: string | null;
  /** Sample data from the demo, never real results. */
  demo: boolean;
  /** False when something below must be fixed first. An assistant must not draft a post from a pack that isn't ready. */
  ready: boolean;
  /** Why it is not ready (empty when it is). */
  problems: string[];
  /** True statements a post should respect, e.g. "each question was asked once". */
  cautions: string[];
  headline: string;
  scoreName: string;
  standings: PackStanding[];
  tests: Array<{ name: string; question: string; winner: string; score: number }>;
  moments: PackMoment[];
  titles: string[];
  description: string;
  shortCaption: string;
  script: { markdown: string; text: string; seconds: number };
  images: PackImage[];
  links: { results: string; slides: string; studio: string };
  /** Every number the results can back up. A number in a post that isn't here must be removed. */
  allowedNumbers: string[];
  rules: string[];
}

/** What any writer (person or AI) must stick to. */
export const PACK_RULES: string[] = [
  'Show the owner every draft before it is posted. Never post on your own.',
  'Use only the facts and numbers in this pack. If a number is not in allowedNumbers, leave it out.',
  'Do not use a pack where ready is false or demo is true.',
  'Mention every caution that changes how a viewer should read the result.',
  'Say these are Gauntlet’s own tests. Never suggest the AI companies took part or agreed.',
];

export interface PackOptions {
  /** Where the dashboard is, e.g. "http://localhost:7777". */
  base: string;
  currency: CurrencySettings;
  images?: PackImage[];
  demo?: boolean;
}

type PackPayload = Pick<StudioPayload, 'highlights' | 'script' | 'markdown' | 'text' | 'allowedNumbers'>;

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;
const uniq = <T>(xs: T[]) => [...new Set(xs)];

export function buildPack(input: StudioInput, payload: PackPayload, opts: PackOptions): ContentPack {
  const ctx = buildCtx(input);
  const m = input.manifest;
  const base = opts.base.replace(/\/+$/, '');
  const scoreName = scoreWords(ctx).name;
  const st = standings(ctx);
  const byId = new Map(m.contestants.map((c) => [c.id, c]));
  const manual = ctx.manual;
  const rows: PackStanding[] = st.map((s, i) => {
    const c = byId.get(s.id);
    return {
      // Equal rounded scores share a place, so a post can't invent a winner out of a rounding difference.
      rank: st.findIndex((x) => idx(x.index) === idx(s.index)) + 1 || i + 1,
      id: s.id,
      model: label(ctx, s.id),
      company: c?.vendor ?? '',
      score: Number(idx(s.index)),
      cost: manual.has(s.id) ? null : formatMoney(s.costUsd, opts.currency),
      colour: c?.color ?? '#888888',
    };
  });
  const top = rows.filter((r) => r.rank === 1);

  // A lead smaller than the measuring error is not a win (same rule as Head to Head and the "photo finish" moment).
  const ciOf = (id: string) => input.leaderboard?.rows.find((r) => r.contestantId === id)?.indexCi95 ?? null;
  const [first, next] = st;
  const lead = first && next ? first.index - next.index : Infinity;
  const ciA = first ? ciOf(first.id) : null;
  const ciB = next ? ciOf(next.id) : null;
  const overlap = Boolean(ciA && ciB && ciA[0] <= ciB[1] && ciB[0] <= ciA[1]);
  const tooClose = lead < 2 || (lead <= 3 && overlap);

  // ── Can this be posted? ──
  const problems: string[] = [];
  if (opts.demo) problems.push('This is demo data, not real results.');
  if (m.status === 'running' || m.status === 'queued') problems.push('The run is still going.');
  else if (m.status !== 'completed') problems.push('The run stopped before every question was answered. Resume it in Gauntlet first.');
  if (!rows.length) problems.push('No AI model has a score in this run.');
  for (const [id, served] of Object.entries(m.servedAs ?? {})) {
    const name = [...m.contestants, ...m.judges].find((c) => c.id === id)?.label ?? id;
    problems.push(`${name} was really answered by ${served}, so its result carries the wrong name.`);
  }
  const broken = input.results.filter((r) => r.status === 'error' && !ctx.baseline.has(r.contestantId));
  if (broken.length) {
    const who = uniq(broken.map((r) => label(ctx, r.contestantId)));
    problems.push(`${plural(broken.length, 'answer')} failed for technical reasons (${who.join(', ')}). Resume the run to fill ${broken.length === 1 ? 'it' : 'them'} in.`);
  }

  // ── How a viewer should read it ──
  const cautions: string[] = [];
  const repeats = m.settings?.repeats ?? 1;
  if (repeats === 1) cautions.push('Each question was asked once, so treat small gaps between models as a tie.');
  if (m.tests.length < 5 && rows.length) cautions.push(`This was a small run (${plural(m.tests.length, 'test')}). Say “on these tests”, not “the best AI”.`);
  if (top.length > 1) cautions.push(`${top.map((r) => r.model).join(' and ')} tied for first. Do not name a single winner.`);
  else if (tooClose) cautions.push(`${rows[0]!.model} and ${rows[1]!.model} are too close to call. Do not say one beat the other.`);
  else if (overlap) cautions.push(`With this few questions, ${rows[0]!.model}’s lead over ${rows[1]!.model} could still be chance. Say “ahead on these tests”.`);
  if (manual.size) cautions.push(`${uniq([...manual].map((id) => label(ctx, id))).join(', ')}: answers were copied from a chat app by hand, so speed and cost are not comparable.`);
  const unpriced = m.contestants.filter((c) => !ctx.baseline.has(c.id) && !manual.has(c.id) && !c.pricing?.verifiedAt).map((c) => c.label);
  if (unpriced.length) cautions.push(`Prices not checked by the owner for ${unpriced.join(', ')}. Say “about” before any cost.`);
  if (m.contestants.some((c) => c.route)) cautions.push('Some models were reached through OpenRouter rather than their own company.');

  // ── Words ──
  const winner = top.length === 1 ? top[0]! : null;
  const second = winner ? rows.find((r) => r.rank > 1) : undefined;
  const headline = !rows.length
    ? 'No results yet'
    : winner
      ? second
        ? tooClose
          ? `${winner.model} on ${winner.score} and ${second.model} on ${second.score}: too close to call`
          : `${winner.model} wins with ${winner.score}, ahead of ${second.model} on ${second.score}`
        : `${winner.model} scores ${winner.score}`
      : `${top.map((r) => r.model).join(' and ')} tie on ${top[0]!.score}`;
  const moments: PackMoment[] = payload.highlights.slice(0, 8).map((h) => ({
    title: h.title,
    why: h.why,
    facts: h.evidence.map((e) => `${e.label}: ${e.display}`),
    link: `${base}/${h.link}`,
    clipSeconds: h.clipSec,
  }));
  const models = rows.map((r) => r.model);
  const nTests = plural(m.tests.length, 'test');
  const titles = uniq(
    [
      ...moments.slice(0, 3).map((x) => x.title),
      models.length > 1 ? `I gave ${models.length} AIs the same ${nTests}` : '',
      models.length === 2 ? `${models[0]} vs ${models[1]}: ${nTests}` : '',
      winner && models.length > 2 ? `Which AI won? ${models.length} models, ${nTests}` : '',
    ].filter(Boolean),
  );
  const how = `Every model got exactly the same questions in a fresh conversation, and every answer was marked out of 100.${repeats > 1 ? ` Each question was asked ${repeats} times.` : ''}`;
  const table = rows.map((r) => `${r.rank}. ${r.model} (${r.company}): ${r.score}`).join('\n');
  const description = rows.length
    ? [`${headline}.`, `${plural(models.length, 'AI model')}, ${nTests}. ${how}`, `${scoreName}, out of 100:\n${table}`, ...(cautions.length ? [`Good to know:\n${cautions.map((c) => `- ${c}`).join('\n')}`] : []), 'Tested with Gauntlet. Not sponsored by or connected to any of the AI companies.'].join('\n\n')
    : '';
  const shortCaption = moments[0] ? `${moments[0].title}. ${moments[0].why}` : headline;

  const info = new Map(input.tests.map((t) => [t.id, t]));
  const tests = m.tests.flatMap((t) => {
    const ranked = rankedOnTest(ctx, t.id);
    if (!ranked.length) return [];
    const best = Math.round(ranked[0]!.score * 100);
    const winners = ranked.filter((r) => (ranked[0]!.score - r.score) * 100 < 2).map((r) => label(ctx, r.id));
    return [{ name: info.get(t.id)?.name ?? t.name, question: info.get(t.id)?.hook ?? '', winner: best === 0 ? 'Nobody' : winners.length > 1 ? `Too close to call: ${winners.join(', ')}` : winners[0]!, score: best }];
  });

  return {
    format: PACK_FORMAT,
    runId: m.id,
    name: m.name || m.id,
    status: m.status,
    finishedAt: m.finishedAt ?? null,
    demo: Boolean(opts.demo),
    ready: problems.length === 0,
    problems,
    cautions,
    headline,
    scoreName,
    standings: rows,
    tests,
    moments,
    titles,
    description,
    shortCaption,
    script: { markdown: payload.markdown, text: payload.text, seconds: payload.script.estSec },
    images: opts.images ?? [],
    links: {
      results: `${base}/#/runs/${encodeURIComponent(m.id)}`,
      slides: `${base}/#/present/${encodeURIComponent(m.id)}`,
      studio: `${base}/#/studio/${encodeURIComponent(m.id)}`,
    },
    // The run's own numbers plus those in the lines written above (model names, places, prices in the owner's money).
    allowedNumbers: uniq([...payload.allowedNumbers, ...numberTokens([headline, description, shortCaption, ...titles, ...cautions, ...rows.map((r) => r.cost ?? ''), ...tests.map((t) => `${t.name} ${t.score}`), ...moments.flatMap((x) => x.facts)].join(' '))]),
    rules: PACK_RULES,
  };
}

/** The pack as one readable page: what a person opens first in the folder. */
export function packMarkdown(p: ContentPack): string {
  const list = (xs: string[]) => xs.map((x) => `- ${x}`).join('\n');
  const out = [`# ${p.name}`];
  if (p.demo) out.push('**Demo data — not real results**');
  out.push(p.ready ? '**Ready to use.**' : `**Not ready to post.**\n\n${list(p.problems)}`);
  out.push(`## The result\n\n${p.headline}.`);
  if (p.standings.length) out.push(`| Place | Model | Company | ${p.scoreName} | Cost |\n|---|---|---|---|---|\n${p.standings.map((r) => `| ${r.rank} | ${r.model} | ${r.company} | ${r.score} | ${r.cost ?? 'pasted by hand'} |`).join('\n')}`);
  if (p.cautions.length) out.push(`## Say this too\n\n${list(p.cautions)}`);
  if (p.moments.length) out.push(`## Best moments\n\n${p.moments.map((x, i) => `${i + 1}. **${x.title}** ${x.why} (${x.facts.join(', ')}) [Open it](${x.link})`).join('\n')}`);
  if (p.titles.length) out.push(`## Title ideas\n\n${list(p.titles)}`);
  if (p.description) out.push(`## Description\n\n${p.description}`);
  if (p.images.length) out.push(`## Pictures\n\n${p.images.map((x) => `- \`${x.file}\`: ${x.shows} (${x.width} × ${x.height})`).join('\n')}`);
  out.push(`## Rules\n\n${list(p.rules)}`, `The draft script is in \`script.md\`. The same facts for software are in \`${PACK_FILE}\`.`);
  return `${out.join('\n\n')}\n`;
}

/** One line per pack in the folder's index. */
export interface PackSummary {
  runId: string;
  name: string;
  finishedAt: string | null;
  ready: boolean;
  problems: string[];
  headline: string;
  /** Folder name inside the content folder. */
  folder: string;
  savedAt: string;
  images: number;
}

/** Folder name for a run: date, plain name, and the run's own ending so two runs never share one. */
export function packFolderName(p: Pick<ContentPack, 'runId' | 'name' | 'finishedAt'>): string {
  const day = (p.finishedAt ?? '').slice(0, 10) || 'undated';
  const slug = p.name
    .normalize('NFKD')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 48)
    .replace(/-+$/, '');
  return `${day}-${slug || 'run'}-${p.runId.replace(/[^A-Za-z0-9]/g, '').slice(-6).toLowerCase()}`;
}


/** GET /api/content */
export interface ContentStatus {
  folder: string;
  defaultFolder: string;
  auto: boolean;
  base: string;
  message: string;
  claudeCommand: string;
  mcpSettings: string;
  packs: Array<PackSummary & { path: string }>;
  /** Runs that could be saved but aren't yet. */
  unsaved: number;
  /** Packs being written right now (or about to be, just after a start). */
  saving: boolean;
}
