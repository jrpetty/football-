import { existsSync, mkdirSync, readFileSync, readdirSync, renameSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { isAbsolute, join, relative, resolve, sep } from 'node:path';
import { loadSettings, updateSettings, writeJsonAtomic } from '../core/config.ts';
import { APP_ROOT, USER_DIR } from '../core/userdir.ts';
import { normalizeCurrency } from '../core/currency.ts';
import { DATA_DIR } from '../core/paths.ts';
import { isActive } from '../engine/runner.ts';
import { listRunIds, readManifest } from '../engine/store.ts';
import { cardSize, cardTitle, renderCardHtml } from '../media/cards.ts';
import { isBaselineId } from '../media/common.ts';
import { loadStudioInput, renderPng, studioPayload } from '../media/studio.ts';
import type { CardSpec, CardData } from '../media/types.ts';
import { folderGuide, type ConnectInfo } from './message.ts';
import { GUIDE_FILE, INDEX_FILE, PACK_FILE, buildPack, packFolderName, packMarkdown, type ContentPack, type PackImage, type PackSummary } from './pack.ts';

/**
 * The content folder: every finished run saved as a content pack (src/content/pack.ts) that any assistant on this
 * computer can pick up. It sits next to the owner's keys and runs, but holds neither: results, words and pictures only.
 * Pictures and text are written first and content.json last, so a pack that has content.json is complete.
 */

const INDEX_FORMAT = 'gauntlet-content-index/1';

/** Launcher that starts the MCP server. It lives in the user folder, so the link survives updating or moving Gauntlet. */
export const LAUNCHER_FILE = () => join(USER_DIR, 'connect.mjs');

export function defaultContentDir(): string {
  return process.env.GAUNTLET_CONTENT_DIR ? resolve(process.env.GAUNTLET_CONTENT_DIR) : join(USER_DIR, 'content');
}

export function contentDir(): string {
  const own = loadSettings().content?.folder;
  return own && isAbsolute(own) ? own : defaultContentDir();
}

/** Save every finished run by itself (on unless the owner turned it off). */
export function autoSave(): boolean {
  return loadSettings().content?.auto !== false;
}

let baseUrl = process.env.GAUNTLET_BASE_URL || 'http://localhost:7777';
export const contentBase = () => baseUrl;
export function setContentBase(url: string): void {
  baseUrl = url.replace(/\/+$/, '').replace('//127.0.0.1', '//localhost');
}

export function connectInfo(): ConnectInfo {
  return { folder: contentDir(), base: contentBase(), mcp: { command: process.execPath, args: [LAUNCHER_FILE()] } };
}

/** Empty, or already a Gauntlet content folder. */
function isOurs(dir: string): boolean {
  if (dir === resolve(defaultContentDir())) return true;
  try {
    if (!readdirSync(dir).length) return true;
    return (JSON.parse(readFileSync(join(dir, INDEX_FILE), 'utf8')) as { format?: string }).format === INDEX_FORMAT;
  } catch {
    return false;
  }
}

/** Change where packs go or whether they are saved by themselves. Returns a plain error, or null when saved. */
export function changeContentSettings(patch: { auto?: unknown; folder?: unknown }): string | null {
  const next = { ...loadSettings().content };
  if (patch.auto !== undefined) {
    if (typeof patch.auto !== 'boolean') return 'auto must be true or false';
    next.auto = patch.auto;
  }
  if (patch.folder !== undefined) {
    const f = typeof patch.folder === 'string' ? patch.folder.trim().replace(/^"(.*)"$/, '$1') : '';
    if (!f) delete next.folder;
    else {
      if (!isAbsolute(f)) return 'Type the whole folder path, for example C:\\Users\\you\\Documents\\Gauntlet content';
      let dir = resolve(f);
      // Somebody else's folder (a project, Documents…): keep to a "Gauntlet" folder inside it, so nothing there is overwritten.
      if (existsSync(dir) && !isOurs(dir)) dir = join(dir, 'Gauntlet');
      const within = (parent: string) => {
        const r = relative(parent, dir);
        return r === '' || (!r.startsWith('..') && !isAbsolute(r));
      };
      if (within(DATA_DIR) || within(join(APP_ROOT, 'src')) || dir === resolve(USER_DIR)) return 'Pick a folder outside Gauntlet’s own files.';
      try {
        mkdirSync(dir, { recursive: true });
        const probe = join(dir, `.gauntlet-${process.pid}.tmp`);
        writeFileSync(probe, '');
        rmSync(probe);
      } catch (e) {
        return `Gauntlet can’t write to that folder (${(e as Error).message}).`;
      }
      next.folder = dir;
    }
  }
  updateSettings({ content: Object.keys(next).length ? next : undefined });
  return null;
}

// ─────────────────────────────── Reading ───────────────────────────────

function readPack(dir: string): ContentPack | null {
  try {
    const p = JSON.parse(readFileSync(join(dir, PACK_FILE), 'utf8')) as ContentPack;
    return typeof p.runId === 'string' && Array.isArray(p.standings) ? p : null;
  } catch {
    return null;
  }
}

function scan(): Array<{ folder: string; pack: ContentPack; savedAt: string }> {
  const root = contentDir();
  if (!existsSync(root)) return [];
  const out: Array<{ folder: string; pack: ContentPack; savedAt: string }> = [];
  for (const d of readdirSync(root, { withFileTypes: true })) {
    if (!d.isDirectory()) continue;
    const pack = readPack(join(root, d.name));
    if (pack) out.push({ folder: d.name, pack, savedAt: statSync(join(root, d.name, PACK_FILE)).mtime.toISOString() });
  }
  return out.sort((a, b) => (b.pack.finishedAt ?? '').localeCompare(a.pack.finishedAt ?? '') || b.folder.localeCompare(a.folder));
}

const summaryOf = ({ folder, pack, savedAt }: { folder: string; pack: ContentPack; savedAt: string }): PackSummary => ({
  runId: pack.runId,
  name: pack.name,
  finishedAt: pack.finishedAt,
  ready: pack.ready,
  problems: pack.problems,
  headline: pack.headline,
  folder,
  savedAt,
  images: pack.images.length,
});

export function listPacks(): PackSummary[] {
  return scan().map(summaryOf);
}

/** The folder a run was saved in, or null. */
export function packDir(runId: string): string | null {
  const hit = scan().find((x) => x.pack.runId === runId);
  return hit ? join(contentDir(), hit.folder) : null;
}

/** Runs worth offering: finished or stopped, with at least one real model in them. */
export function contentRunIds(): string[] {
  return listRunIds().filter((id) => {
    const m = readManifest(id);
    return m && !isActive(id) && m.contestants.some((c) => !isBaselineId(c));
  });
}

/** The newest run that finished properly, else the newest one that has anything. */
export function newestContentRun(): string | null {
  const ids = contentRunIds();
  return ids.find((id) => readManifest(id)?.status === 'completed') ?? ids[0] ?? null;
}

/** One run's pack: the saved one with addresses for its pictures, or a fresh one without pictures. "latest" = newest run. */
export function getPack(id: string): ContentPack | null {
  const runId = id === 'latest' ? newestContentRun() : id;
  if (!runId || !/^[A-Za-z0-9_-]+$/.test(runId)) return null;
  const dir = packDir(runId);
  const saved = dir ? readPack(dir) : null;
  if (saved) return { ...saved, images: saved.images.map((x) => ({ ...x, url: `${contentBase()}/api/content/${encodeURIComponent(runId)}/${x.file}` })) };
  const input = loadStudioInput(runId);
  return input ? buildPack(input, studioPayload(input), { base: contentBase(), currency: normalizeCurrency(loadSettings().currency) }) : null;
}

/** A picture inside a saved pack, or null. Never a path outside the pack's images folder. */
export function packImage(runId: string, name: string): string | null {
  const dir = packDir(runId);
  if (!dir || !/^[a-z0-9][a-z0-9._-]*\.png$/i.test(name)) return null;
  const file = join(dir, 'images', name);
  return file.startsWith(join(dir, 'images') + sep) && existsSync(file) ? file : null;
}

// ─────────────────────────────── Writing ───────────────────────────────

/** A useful set, not everything: four thumbnails, the final table, the best moments, and up to three single tests. */
function packCards(data: CardData): CardSpec[] {
  if (!data.contestants.some((c) => !c.baseline && c.score !== null)) return [];
  const out: CardSpec[] = (['versus', 'bold', 'clean', 'neon'] as const).map((style) => ({ kind: 'thumbnail', style }));
  out.push({ kind: 'short-standings', style: 'versus' });
  const top = data.highlights.slice(0, 5);
  for (const h of top) out.push({ kind: 'short-highlight', style: 'versus', highlightId: h.id });
  const wanted = [...new Set([...top.map((h) => h.testId), ...data.tests.map((t) => t.id)])];
  const tests = wanted.filter((id) => data.tests.some((t) => t.id === id && t.results.length)).slice(0, 3);
  for (const testId of tests) out.push({ kind: 'short-test', style: 'versus', testId: testId! });
  return out;
}

function writeFolderFiles(): void {
  const root = contentDir();
  mkdirSync(root, { recursive: true });
  writeFileSync(join(root, GUIDE_FILE), folderGuide(connectInfo()));
  writeJsonAtomic(join(root, INDEX_FILE), { format: INDEX_FORMAT, updatedAt: new Date().toISOString(), packs: listPacks() });
}

const saving = new Map<string, Promise<PackSummary>>();
let catching = false;
/** The server calls this the moment it starts, so the page never says "nothing saved" while the first save is on its way. */
export function expectCatchUp(): void {
  catching = autoSave();
}
export const isSaving = () => catching || saving.size > 0;

/** Save (or refresh) one run's pack. Two requests for the same run share one save. */
export function savePack(runId: string): Promise<PackSummary> {
  const going = saving.get(runId);
  if (going) return going;
  const job = doSave(runId).finally(() => saving.delete(runId));
  saving.set(runId, job);
  return job;
}

async function doSave(runId: string): Promise<PackSummary> {
  const input = loadStudioInput(runId);
  if (!input) throw new Error('Run not found');
  const payload = studioPayload(input);
  const draft = buildPack(input, payload, { base: contentBase(), currency: normalizeCurrency(loadSettings().currency) });
  // A renamed or resumed run keeps its folder, so links an assistant already has stay good.
  const dir = packDir(runId) ?? join(contentDir(), packFolderName(draft));
  const imgDir = join(dir, 'images');
  mkdirSync(dir, { recursive: true });
  const next = join(dir, `.images-${process.pid}`);
  rmSync(next, { recursive: true, force: true });
  mkdirSync(next, { recursive: true });
  const images: PackImage[] = [];
  try {
    for (const [i, spec] of packCards(payload.cardData).entries()) {
      const { width, height } = cardSize(spec.kind);
      const png = await renderPng(renderCardHtml(payload.cardData, spec), width, height);
      if (!png) break; // No Chrome or Edge: the words still go out.
      // Short names: Windows limits a whole path to 260 characters.
      const name = `${String(i + 1).padStart(2, '0')}-${spec.kind}${spec.kind === 'thumbnail' ? `-${spec.style}` : ''}.png`;
      writeFileSync(join(next, name), png);
      images.push({ file: `images/${name}`, kind: spec.kind === 'thumbnail' ? 'thumbnail' : 'vertical', shows: cardTitle(payload.cardData, spec), width, height });
    }
    if (images.length || !existsSync(imgDir)) {
      rmSync(imgDir, { recursive: true, force: true });
      renameSync(next, imgDir);
    }
  } finally {
    rmSync(next, { recursive: true, force: true });
  }
  const pack: ContentPack = { ...draft, images };
  writeFileSync(join(dir, 'script.md'), pack.script.markdown);
  writeFileSync(join(dir, 'post.md'), packMarkdown(pack));
  writeJsonAtomic(join(dir, PACK_FILE), pack);
  writeFolderFiles();
  return listPacks().find((p) => p.runId === runId)!;
}

/** Called when a run ends. Never throws: a full disk must not spoil a finished run. */
export async function saveFinishedRun(runId: string, log: (line: string) => void = (l) => console.warn(l)): Promise<PackSummary | null> {
  try {
    if (!autoSave()) return null;
    const m = readManifest(runId);
    if (!m || m.status !== 'completed' || !m.contestants.some((c) => !isBaselineId(c))) return null;
    return await savePack(runId);
  } catch (e) {
    log(`[gauntlet] Could not save the content pack for ${runId}: ${(e as Error).message}`);
    return null;
  }
}

/**
 * On start: write the launcher and the folder's guide, then save packs for the newest finished runs that have none
 * (so linking an assistant for the first time gives it something to work with). `refresh` re-saves existing packs,
 * used after stored answers were marked again.
 */
export async function catchUp(opts: { newest?: number; refresh?: boolean } = {}): Promise<number> {
  let n = 0;
  try {
    if (!autoSave()) return 0;
    const have = new Set(listPacks().map((p) => p.runId));
    const done = contentRunIds().filter((id) => readManifest(id)?.status === 'completed');
    const todo = done.filter((id, i) => (have.has(id) ? opts.refresh : i < (opts.newest ?? 5)));
    catching = todo.length > 0;
    for (const id of todo) if (await saveFinishedRun(id)) n++;
  } finally {
    catching = false;
  }
  return n;
}

/** Settings the launcher must hand on so the tools read the same folders. API keys are deliberately not among them. */
const PASS_ON = ['GAUNTLET_USER_DIR', 'GAUNTLET_PORTABLE', 'GAUNTLET_DATA_DIR', 'GAUNTLET_USER_SETTINGS', 'GAUNTLET_CONTENT_DIR', 'GAUNTLET_CHROMIUM'];

export function launcherSource(env: NodeJS.ProcessEnv = process.env): string {
  const vars: Record<string, string> = { GAUNTLET_BASE_URL: contentBase() };
  for (const k of PASS_ON) if (env[k]) vars[k] = env[k]!;
  return `// Written by Gauntlet every time it starts, so your content assistant always reaches the newest copy. Don't edit.
import { existsSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
const app = ${JSON.stringify(join(APP_ROOT, 'src', 'mcp.ts'))};
if (!existsSync(app)) {
  console.error('Gauntlet has moved. Start it once and try again.');
  process.exit(1);
}
for (const [k, v] of Object.entries(${JSON.stringify(vars)})) process.env[k] ??= v;
await import(pathToFileURL(app).href);
`;
}

/** Write the launcher and the folder guide. Never throws. */
export function prepareContentLink(log: (line: string) => void = (l) => console.warn(l)): void {
  try {
    mkdirSync(USER_DIR, { recursive: true });
    writeFileSync(LAUNCHER_FILE(), launcherSource());
    writeFolderFiles();
  } catch (e) {
    log(`[gauntlet] Could not prepare the content folder: ${(e as Error).message}`);
  }
}
