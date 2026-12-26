/** The content agent link: packs, folder, settings, messages, tools. Isolated folders; no browser, no network, no model. */
import { after, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const box = mkdtempSync(join(tmpdir(), 'gauntlet-content-'));
process.env.GAUNTLET_DATA_DIR = join(box, 'data');
process.env.GAUNTLET_CONTENT_DIR = join(box, 'content');
process.env.GAUNTLET_USER_SETTINGS = join(box, 'settings.json');
process.env.GAUNTLET_NO_BROWSER = '1';
writeFileSync(process.env.GAUNTLET_USER_SETTINGS, '{}');

const { craftedRun } = await import('./helpers/studio-fixture.ts');
const { buildPack, packFolderName, packMarkdown, PACK_RULES } = await import('../src/content/pack.ts');
const { connectMessage, claudeAddCommand, mcpSettings, runMessage } = await import('../src/content/message.ts');
const store = await import('../src/content/store.ts');
const { handleMcp, TOOLS } = await import('../src/content/mcp.ts');
const { startServer } = await import('../src/server/index.ts');
const { studioPayload } = await import('../src/media/studio.ts');
const { numberTokens } = await import('../src/media/common.ts');
const { snapshotContestant, loadContestants } = await import('../src/core/config.ts');
const { DEFAULT_CURRENCY } = await import('../src/core/currency.ts');

after(() => rmSync(box, { recursive: true, force: true }));

const opts = { base: 'http://localhost:7777', currency: DEFAULT_CURRENCY };
type Input = ReturnType<typeof craftedRun>['input'];
const packOf = (change: (i: Input) => void = () => {}, o: Partial<Parameters<typeof buildPack>[2]> = {}) => {
  const { input } = craftedRun();
  input.manifest.status = 'completed';
  change(input);
  return buildPack(input, studioPayload(input), { ...opts, ...o });
};

/** Put the crafted run on disk so the store, routes and tools can find it. */
function saveRun(id: string, change: (m: Input['manifest']) => void = () => {}): void {
  const { input } = craftedRun();
  const m = { ...input.manifest, id, status: 'completed' as const, finishedAt: '2026-12-26T10:00:00.000Z' };
  change(m);
  const dir = join(box, 'data', 'runs', id);
  mkdirSync(join(dir, 'artifacts'), { recursive: true });
  writeFileSync(join(dir, 'manifest.json'), JSON.stringify(m));
  writeFileSync(join(dir, 'results.jsonl'), input.results.map((r) => JSON.stringify({ ...r, runId: id, transcript: [] })).join('\n') + '\n');
}

test('pack: every number in the words it offers is one the results can back up', () => {
  const p = packOf();
  assert.equal(p.ready, true, p.problems.join(' '));
  const allowed = new Set(p.allowedNumbers);
  for (const line of [p.headline, p.description, p.shortCaption, ...p.titles, ...p.cautions, p.script.text]) for (const n of numberTokens(line)) assert.ok(allowed.has(n), `${n} in: ${line.slice(0, 80)}`);
  assert.ok(p.moments.length > 0 && p.titles.length > 0);
  assert.ok(p.moments.every((x) => x.link.startsWith('http://localhost:7777/#/')));
  assert.ok(!p.standings.some((s) => /random/i.test(s.model)), 'the random baseline is not a contestant');
  assert.deepEqual(p.rules, PACK_RULES);
});

test('pack: anything that would mislead a viewer makes it not ready, with the reason', () => {
  const why = (change: (i: Input) => void) => packOf(change);
  let p = why((i) => void (i.manifest.status = 'cancelled'));
  assert.equal(p.ready, false);
  assert.match(p.problems.join(' '), /stopped before every question/);
  p = why((i) => void (i.manifest.servedAs = { [i.manifest.contestants[0]!.id]: 'other-model' }));
  assert.match(p.problems.join(' '), /really answered by other-model/);
  p = why((i) => void (i.results[0] = { ...i.results[0]!, status: 'error', score: null }));
  assert.match(p.problems.join(' '), /1 answer failed for technical reasons/);
  p = packOf(() => {}, { demo: true });
  assert.equal(p.ready, false);
  assert.match(packMarkdown(p), /Demo data — not real results/);
});

test('pack: a tie never becomes a single winner', () => {
  const p = packOf((i) => {
    const rows = i.leaderboard!.rows.filter((r) => typeof r.index === 'number' && !/random/i.test(r.contestantId));
    for (const r of rows) r.index = 70;
  });
  assert.match(p.headline, / tie on 70$/);
  assert.ok(p.standings.every((s) => s.rank === 1));
  assert.match(p.cautions.join(' '), /Do not name a single winner/);
});

test('pack: a lead smaller than the measuring error is not a win', () => {
  const two = (gap: number, half: number) =>
    packOf((i) => {
      const rows = i.leaderboard!.rows.filter((r) => typeof r.index === 'number' && !/random/i.test(r.contestantId)).sort((a, b) => (a.rank ?? 9) - (b.rank ?? 9));
      rows.forEach((r, k) => {
        r.index = 80 - gap * k;
        r.indexCi95 = [r.index - half, r.index + half];
      });
    });
  assert.match(two(1, 0.1).headline, /too close to call$/);
  assert.match(two(2.5, 4).headline, /too close to call$/);
  assert.match(two(2.5, 4).cautions.join(' '), /Do not say one beat the other/);
  assert.match(two(10, 1).headline, / wins with 80, ahead of /);
  assert.doesNotMatch(two(10, 1).cautions.join(' '), /chance|too close/);
  assert.match(two(10, 8).cautions.join(' '), /could still be chance/);
  for (const t of two(10, 1).titles) assert.doesNotMatch(t, /by [01] points/);
});

test('folder names are safe on Windows and never clash between runs', () => {
  const a = packFolderName({ runId: '20261226-101010-ab12', name: 'Core: “the big one” <v2>?', finishedAt: '2026-12-26T10:00:00Z' });
  assert.match(a, /^2026-12-26-core-the-big-one-v2-[a-z0-9]{6}$/);
  assert.notEqual(a, packFolderName({ runId: '20261226-101010-cd34', name: 'Core: “the big one” <v2>?', finishedAt: '2026-12-26T10:00:00Z' }));
});

test('messages: say where, how and the rules, and quote paths with spaces', () => {
  const c = { folder: 'C:\\Users\\Jo Smith\\content', base: 'http://localhost:7777', mcp: { command: 'C:\\Program Files\\nodejs\\node.exe', args: ['C:\\Users\\Jo Smith\\connect.mjs'] } };
  assert.equal(claudeAddCommand(c), 'claude mcp add --scope user gauntlet -- "C:\\Program Files\\nodejs\\node.exe" "C:\\Users\\Jo Smith\\connect.mjs"');
  const m = connectMessage(c);
  for (const s of [claudeAddCommand(c), c.folder, 'START-HERE.md', 'index.json', 'Never post anything yourself', 'Show me every draft']) assert.ok(m.includes(s), s);
  assert.deepEqual(JSON.parse(mcpSettings(c)), { mcpServers: { gauntlet: { command: c.mcp.command, args: c.mcp.args } } });
  assert.match(runMessage({ name: 'X', headline: 'Y wins', ready: false, problems: ['Still going.'] }, 'C:\\x'), /isn't ready to post yet: Still going\. Tell me what is missing instead of drafting/);
});

test('store: a finished run is saved by itself, keeps its folder when renamed, and baseline-only runs are left out', async () => {
  saveRun('20261226-100000-aaaa');
  saveRun('20261226-100001-bbbb', (m) => void (m.contestants = [snapshotContestant(loadContestants().find((c) => c.id === 'random-baseline')!)]));
  saveRun('20261226-100002-cccc', (m) => void (m.status = 'cancelled' as never));
  assert.equal(await store.saveFinishedRun('20261226-100001-bbbb'), null);
  assert.equal(await store.saveFinishedRun('20261226-100002-cccc'), null, 'unfinished runs are only saved on request');
  const first = (await store.saveFinishedRun('20261226-100000-aaaa'))!;
  const dir = join(box, 'content', first.folder);
  assert.deepEqual(readdirSync(dir).sort(), ['content.json', 'images', 'post.md', 'script.md']);
  const index = JSON.parse(readFileSync(join(box, 'content', 'index.json'), 'utf8')) as { packs: Array<{ runId: string }> };
  assert.deepEqual(index.packs.map((p) => p.runId), ['20261226-100000-aaaa']);
  assert.ok(existsSync(join(box, 'content', 'START-HERE.md')));
  saveRun('20261226-100000-aaaa', (m) => void (m.name = 'A new name'));
  const again = await store.savePack('20261226-100000-aaaa');
  assert.equal(again.folder, first.folder);
  assert.equal(again.name, 'A new name');
});

test('settings: a folder that already holds other files is never written over', () => {
  const project = join(box, 'my-project');
  mkdirSync(project);
  writeFileSync(join(project, 'index.json'), '{"mine":true}');
  assert.equal(store.changeContentSettings({ folder: project }), null);
  assert.equal(store.contentDir(), join(project, 'Gauntlet'));
  assert.equal(readFileSync(join(project, 'index.json'), 'utf8'), '{"mine":true}');
  assert.match(store.changeContentSettings({ folder: 'not/absolute' })!, /whole folder path/);
  assert.match(store.changeContentSettings({ folder: join(box, 'data', 'runs') })!, /outside Gauntlet/);
  assert.equal(store.changeContentSettings({ folder: '' }), null);
  assert.equal(store.contentDir(), join(box, 'content'));
});

test('web address: status, one pack, no way out of the pictures folder', async () => {
  const port = 20000 + Math.floor(Math.random() * 20000);
  const { url, close } = await startServer({ port, host: '127.0.0.1' });
  try {
    const get = async (p: string) => {
      const r = await fetch(url + p);
      return { status: r.status, body: (await r.json()) as Record<string, never> };
    };
    const s = await get('/api/content');
    assert.equal((s.body.packs as Array<{ runId: string }>)[0]!.runId, '20261226-100000-aaaa');
    assert.ok(!JSON.stringify(s.body).includes('.env'), 'never points at the key file');
    assert.equal((await get('/api/content/20261226-100000-aaaa')).body.format, 'gauntlet-content/1');
    assert.equal((await get('/api/content/nope')).status, 404);
    for (const f of ['..%2Fcontent.json', '%2e%2e', 'content.json']) assert.equal((await fetch(`${url}/api/content/20261226-100000-aaaa/images/${f}`)).status, 404, f);
    const bad = await fetch(`${url}/api/content/settings`, { method: 'PUT', headers: { origin: 'http://evil.example' }, body: '{"auto":false}' });
    assert.equal(bad.status, 403);
  } finally {
    await close();
  }
});

type Reply = { result?: { content: Array<{ text: string }>; isError?: boolean; tools?: unknown[]; protocolVersion?: string }; error?: { code: number } };
const call = async (name: string, args: object = {}) => ((await handleMcp({ jsonrpc: '2.0', id: 1, method: 'tools/call', params: { name, arguments: args } })) as Reply).result!;

test('tools: read results, compare, price; mistakes come back as plain messages', async () => {
  assert.equal(await handleMcp({ jsonrpc: '2.0', method: 'notifications/initialized' }), null);
  assert.equal(((await handleMcp({ jsonrpc: '2.0', id: 1, method: 'initialize', params: { protocolVersion: '1999-01-01' } })) as Reply).result!.protocolVersion, '2025-11-25');
  assert.equal(((await handleMcp({ jsonrpc: '2.0', id: 1, method: 'nope' })) as Reply).error!.code, -32601);
  const list = JSON.parse((await call('list_results')).content[0]!.text) as Array<{ run: string; ready: boolean }>;
  assert.deepEqual(list.map((x) => [x.run, x.ready]), [['20261226-100002-cccc', false], ['20261226-100000-aaaa', true]]);
  const pack = JSON.parse((await call('get_content')).content[0]!.text) as { ready: boolean; folder: string };
  assert.ok(pack.ready && pack.folder.startsWith(join(box, 'content')));
  assert.match((await call('get_thumbnail', { run: '20261226-100000-aaaa' })).content[0]!.text, /no pictures/);
  const price = JSON.parse((await call('price_a_test', { test_set: 'quick-check', models: ['Claude Opus 5.6'] })).content[0]!.text) as { started: boolean; toStart: string; notes: string[] };
  assert.equal(price.started, false);
  assert.match(price.toStart, /#\/run\/new\?suite=quick-check&models=claude-opus-5-6$/);
  const oops = await call('compare_models', { a: 'Claude', b: 'GPT' });
  assert.equal(oops.isError, true);
  assert.match(oops.content[0]!.text, /could be/);
});

test('tools: none can start a run, change settings or reach a key', () => {
  assert.deepEqual(TOOLS.map((t) => t.name), ['list_results', 'get_content', 'get_thumbnail', 'compare_models', 'list_tests_and_models', 'price_a_test']);
  for (const f of ['../src/content/mcp.ts', '../src/mcp.ts', '../src/content/store.ts']) {
    const src = readFileSync(new URL(f, import.meta.url), 'utf8');
    assert.doesNotMatch(src, /startRun|resumeRun|startTournament|createAdapter|loadEnvFile|core\/keys/, f);
  }
  const src = store.launcherSource({ GAUNTLET_ENV_FILE: '/secret/.env', ANTHROPIC_API_KEY: 'sk-ant-x', GAUNTLET_USER_DIR: '/u' });
  assert.doesNotMatch(src, /secret|sk-ant/);
  assert.match(src, /"GAUNTLET_USER_DIR":"\/u"/);
});

test('tools: the real program answers over stdin and keeps stdout clean', async () => {
  const p = spawn(process.execPath, [join(import.meta.dirname, '..', 'src', 'mcp.ts')], { env: process.env, stdio: ['pipe', 'pipe', 'ignore'] });
  let out = '';
  p.stdout.on('data', (d: Buffer) => (out += d.toString()));
  p.stdin.end(`${JSON.stringify({ jsonrpc: '2.0', id: 7, method: 'tools/list' })}\nnot json\n`);
  await new Promise((r) => p.on('close', r));
  const lines = out.trim().split('\n').map((l) => JSON.parse(l) as Reply & { id: number | null });
  assert.equal(lines.length, 2);
  assert.equal(lines.find((l) => l.id === 7)!.result!.tools!.length, 6);
});
