/**
 * Gauntlet as tools for an AI assistant (Model Context Protocol, JSON-RPC over stdin/stdout; started by src/mcp.ts).
 *
 * Safe by design: it can look at results, save a content pack and price a test. It cannot start a run, spend
 * money, change settings or read an API key. To run something it returns a link that opens Gauntlet with everything
 * filled in, and the owner presses Start.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { loadContestants, loadProviders, loadSettings } from '../core/config.ts';
import { formatMoney, normalizeCurrency } from '../core/currency.ts';
import { isSwitchedOff, newestModels } from '../core/lifecycle.ts';
import { loadSuites } from '../core/registry.ts';
import type { RunRequest } from '../core/types.ts';
import { estimateRun, type RunEstimate } from '../engine/runner.ts';
import { listRuns } from '../engine/store.ts';
import { versusFor } from '../versus/server.ts';
import { resultHeadline, resultSub, roundVerdict } from '../versus/words.ts';
import { contentBase, contentDir, contentRunIds, getPack, listPacks, newestContentRun, packDir, savePack } from './store.ts';
import { PACK_RULES } from './pack.ts';

type Json = Record<string, unknown>;
type Content = { type: 'text'; text: string } | { type: 'image'; data: string; mimeType: string };
interface ToolResult {
  content: Content[];
  isError?: boolean;
}
interface Tool {
  name: string;
  title: string;
  description: string;
  inputSchema: Json;
  /** It may save the run's pack into the content folder first. */
  saves?: boolean;
  run: (args: Json) => Promise<ToolResult> | ToolResult;
}

const PROTOCOLS = ['2025-11-25', '2025-06-18', '2025-03-26', '2024-11-05'];

const text = (value: unknown): ToolResult => ({ content: [{ type: 'text', text: typeof value === 'string' ? value : JSON.stringify(value, null, 2) }] });
const outOf100 = (score: number | null) => (score === null ? null : Math.round(score * 100));
const str = (v: unknown) => (typeof v === 'string' ? v.trim() : '');
const runArg = { run: { type: 'string', description: 'Run id from list_results. Leave out for the newest run.' } };

function wantedRun(args: Json): string {
  const id = str(args.run) || 'latest';
  if (id !== 'latest') return id;
  const newest = newestContentRun();
  if (!newest) throw new Error('There are no finished runs with a real AI model yet. Run a test in Gauntlet first.');
  return newest;
}

function findModel(name: string) {
  const all = loadContestants();
  const n = name.toLowerCase();
  const hit = all.find((c) => c.id === name) ?? all.find((c) => c.label.toLowerCase() === n);
  if (hit) return hit;
  const near = all.filter((c) => c.label.toLowerCase().includes(n) || c.id.includes(n));
  if (near.length === 1) return near[0]!;
  throw new Error(near.length ? `"${name}" could be ${near.map((c) => c.label).join(', ')}. Use one of those names.` : `Gauntlet has no model called "${name}". See list_tests_and_models.`);
}

/** The open dashboard knows which keys are saved, so its price is the exact one; without it, the same sum is done here. */
async function price(req: RunRequest): Promise<RunEstimate> {
  try {
    const res = await fetch(`${contentBase()}/api/estimate`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(req), signal: AbortSignal.timeout(4000) });
    if (res.ok) return (await res.json()) as RunEstimate;
  } catch {
    // Gauntlet isn't open.
  }
  const est = await estimateRun(req);
  // This process never loads the owner's keys, so it can't know which are missing.
  return { ...est, warnings: est.warnings.filter((w) => !/API_KEY|no API key|No usable judge/i.test(w)) };
}

export const TOOLS: Tool[] = [
  {
    name: 'list_results',
    title: 'List results',
    description: 'Every Gauntlet run with results, newest first: its name, who won, and whether it is ready to make content from.',
    inputSchema: { type: 'object', properties: { limit: { type: 'integer', minimum: 1, maximum: 50, description: 'How many (default 10).' } } },
    run: (a) => {
      const limit = Math.min(50, Math.max(1, Number(a.limit) || 10));
      const packs = new Map(listPacks().map((p) => [p.runId, p]));
      const runs = new Map(listRuns().map((r) => [r.id, r]));
      const out = contentRunIds()
        .slice(0, limit)
        .map((id) => {
          const p = packs.get(id) ?? getPack(id);
          const folder = packs.get(id)?.folder;
          return { run: id, name: runs.get(id)?.name ?? id, finished: p?.finishedAt ?? null, ready: p?.ready ?? false, ...(p && !p.ready ? { problems: p.problems } : {}), result: p?.headline ?? '', folder: folder ? join(contentDir(), folder) : null };
        });
      return out.length ? text(out) : text('No finished runs with a real AI model yet.');
    },
  },
  {
    name: 'get_content',
    title: 'Get a content pack',
    description: 'Everything needed to write about one run: result, ranking, best moments, title ideas, description, draft script, picture files, cautions and rules. Use only these facts and numbers, and show the owner every draft before posting.',
    inputSchema: { type: 'object', properties: runArg },
    saves: true,
    run: async (a) => {
      const id = wantedRun(a);
      if (!packDir(id)) await savePack(id);
      const pack = getPack(id);
      if (!pack) throw new Error(`No run called "${id}". Use list_results to see them.`);
      return text({ ...pack, folder: packDir(id) });
    },
  },
  {
    name: 'get_thumbnail',
    title: 'See a thumbnail',
    description: 'Shows one picture from a run’s content pack and lists the files of all the others (thumbnails 1280×720, vertical cards 1080×1920).',
    inputSchema: { type: 'object', properties: { ...runArg, file: { type: 'string', description: 'A file from the list, e.g. "images/01-thumbnail-versus.png". Leave out for the first thumbnail.' } } },
    saves: true,
    run: async (a) => {
      const id = wantedRun(a);
      if (!packDir(id)) await savePack(id);
      const pack = getPack(id);
      const dir = packDir(id);
      if (!pack || !dir) throw new Error(`No run called "${id}". Use list_results to see them.`);
      if (!pack.images.length) return text('This pack has no pictures. Gauntlet needs Google Chrome or Microsoft Edge on this computer to draw them; the Studio page can also make them.');
      const want = str(a.file);
      const image = want ? pack.images.find((x) => x.file === want || x.file === `images/${want}`) : pack.images[0];
      if (!image) throw new Error(`No picture called "${want}". There are: ${pack.images.map((x) => x.file).join(', ')}`);
      return {
        content: [
          { type: 'image', data: readFileSync(join(dir, image.file)).toString('base64'), mimeType: 'image/png' },
          { type: 'text', text: JSON.stringify({ shown: join(dir, image.file), all: pack.images.map((x) => ({ file: join(dir, x.file), shows: x.shows, size: `${x.width}×${x.height}` })) }, null, 2) },
        ],
      };
    },
  },
  {
    name: 'compare_models',
    title: 'Compare two models',
    description: 'Two models head to head on every question both have answered: who wins, by how much, and on which tests.',
    inputSchema: { type: 'object', properties: { a: { type: 'string', description: 'First model, by name or id.' }, b: { type: 'string', description: 'Second model, by name or id.' }, run: { type: 'string', description: 'Only this run (default: all runs).' } }, required: ['a', 'b'] },
    run: (args) => {
      const a = findModel(str(args.a));
      const b = findModel(str(args.b));
      const d = versusFor(a.id, b.id, str(args.run) || undefined);
      if (!d.rounds.length) return text(`${a.label} and ${b.label} have not answered any of the same tests yet.`);
      return text({
        result: resultHeadline(d),
        detail: resultSub(d),
        tests: d.rounds.map((r) => ({ test: r.testName, [a.label]: outOf100(r.a.score), [b.label]: outOf100(r.b.score), verdict: roundVerdict(r, d) })),
        link: `${contentBase()}/#/versus?a=${encodeURIComponent(a.id)}&b=${encodeURIComponent(b.id)}`,
        rules: PACK_RULES,
      });
    },
  },
  {
    name: 'list_tests_and_models',
    title: 'List tests and models',
    description: 'The sets of tests and the AI models Gauntlet can use, for planning a video.',
    inputSchema: { type: 'object', properties: {} },
    run: () => {
      const providers = new Map(loadProviders().map((p) => [p.id, p.type]));
      const all = loadContestants().filter((c) => c.enabled && !isSwitchedOff(c) && !['mock', 'manual'].includes(providers.get(c.provider) ?? ''));
      const newest = newestModels(all);
      return text({
        testSets: loadSuites().map((s) => ({ id: s.id, name: s.name, about: s.description })),
        models: all.map((c) => ({ id: c.id, name: c.label, company: c.vendor, released: c.releaseDate ?? null, current: newest.has(c.id) })),
      });
    },
  },
  {
    name: 'price_a_test',
    title: 'Price a test',
    description: 'What a run would cost, without starting it. Returns a link that opens Gauntlet with the run filled in. Only the owner can start it.',
    inputSchema: { type: 'object', properties: { test_set: { type: 'string', description: 'Test set id, e.g. "quick-check" or "core".' }, models: { type: 'array', items: { type: 'string' }, minItems: 1, description: 'Model names or ids.' } }, required: ['test_set', 'models'] },
    run: async (a) => {
      const suite = loadSuites().find((s) => s.id === str(a.test_set) || s.name.toLowerCase() === str(a.test_set).toLowerCase());
      if (!suite) throw new Error(`No test set called "${str(a.test_set)}". See list_tests_and_models.`);
      const names = (Array.isArray(a.models) ? a.models : []).map(str).filter(Boolean);
      if (!names.length) throw new Error('Name at least one model.');
      const models = names.map(findModel);
      const est = await price({ suiteId: suite.id, contestantIds: models.map((m) => m.id) });
      const cur = normalizeCurrency(loadSettings().currency);
      return text({
        tests: suite.name,
        models: models.map((m) => m.label),
        likelyCost: formatMoney(est.estCostUsd, cur),
        upperCost: formatMoney(est.estCostUsdMax ?? est.estCostUsdHigh, cur),
        notes: est.warnings,
        started: false,
        toStart: `${contentBase()}/#/run/new?suite=${encodeURIComponent(suite.id)}&models=${models.map((m) => encodeURIComponent(m.id)).join(',')}`,
        next: 'Give the owner the cost and this link. Gauntlet must be open. They press Start.',
      });
    },
  },
];

interface Rpc {
  jsonrpc?: string;
  id?: string | number | null;
  method?: string;
  params?: Json;
}

const ok = (id: Rpc['id'], result: unknown) => ({ jsonrpc: '2.0', id: id ?? null, result });
const fail = (id: Rpc['id'], code: number, message: string) => ({ jsonrpc: '2.0', id: id ?? null, error: { code, message } });

/** Answer one message. Notifications (no id) get no answer: null. */
export async function handleMcp(msg: unknown): Promise<object | null> {
  if (!msg || typeof msg !== 'object' || Array.isArray(msg)) return fail(null, -32600, 'Invalid request');
  const { id, method, params = {} } = msg as Rpc;
  if (typeof method !== 'string') return id === undefined ? null : fail(id, -32600, 'Invalid request');
  if (id === undefined) return null;
  switch (method) {
    case 'initialize': {
      const asked = str(params.protocolVersion);
      return ok(id, {
        protocolVersion: PROTOCOLS.includes(asked) ? asked : PROTOCOLS[0],
        capabilities: { tools: {} },
        serverInfo: { name: 'gauntlet', title: 'Gauntlet', version: '1.0.0' },
        instructions: `Gauntlet tests AI models on this computer. Use list_results, then get_content, to turn a run into a video or post.\n${PACK_RULES.map((r) => `- ${r}`).join('\n')}`,
      });
    }
    case 'ping':
      return ok(id, {});
    case 'tools/list':
      return ok(id, { tools: TOOLS.map(({ run: _run, saves, ...t }) => ({ ...t, annotations: { readOnlyHint: !saves, destructiveHint: false, openWorldHint: false } })) });
    case 'tools/call': {
      const tool = TOOLS.find((t) => t.name === params.name);
      if (!tool) return fail(id, -32602, `Unknown tool: ${str(params.name)}`);
      try {
        return ok(id, await tool.run((params.arguments ?? {}) as Json));
      } catch (e) {
        return ok(id, { content: [{ type: 'text', text: (e as Error).message }], isError: true });
      }
    }
    default:
      return fail(id, -32601, `Method not found: ${method}`);
  }
}
