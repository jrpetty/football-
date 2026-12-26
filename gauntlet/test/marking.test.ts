import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { caseScorer, loadTests, renderCase } from '../src/core/registry.ts';
import { EXPLAINERS, arenaExplainerId, explainerForDefinition } from '../src/core/explainers.ts';
import { CHEATING, MARKING } from '../src/core/marking.ts';
import { GAMES } from '../src/arena/games/index.ts';
import { PROGRAMS } from '../src/programs/index.ts';
import { WORKWORLD_WEIGHTS } from '../src/programs/lib/workworld/score.ts';
import { scoreResponse } from '../src/scoring/index.ts';
import type { PromptTest, TestDefinition } from '../src/core/types.ts';

/**
 * "How it's marked" (src/core/marking.ts): every built-in test and Arena game has complete, short, plain text, and
 * what it says is what the scorer does: pass marks, question counts, weights and penalties are read from the test
 * definitions, configs and scorers and compared with the words.
 */

const builtin = loadTests().filter((t) => t.source === 'builtin').map((t) => t.definition);
const byId = new Map(builtin.map((d) => [d.id, d]));
const prompt = (id: string) => byId.get(id) as PromptTest;
const read = (p: string) => JSON.parse(readFileSync(new URL(`../config/${p}`, import.meta.url), 'utf8'));
const ladders: Array<{ id: string; passMark: number }> = read('ladders.json').tests;
const businessLadder = read('business-ladder.json') as { passMark: number; scenarios: Array<{ tests: Array<{ id: string }> }> };
const all = (id: string) => [...MARKING[id]!.earns, ...MARKING[id]!.loses, MARKING[id]!.pass].join(' ');

test('every built-in test and Arena game has marking text, on its explainer', () => {
  const want = [...builtin.map((d) => d.id), ...Object.keys(GAMES).map(arenaExplainerId)].sort();
  assert.deepEqual(Object.keys(MARKING).sort(), want);
  for (const id of want) assert.equal(EXPLAINERS[id]?.marking, MARKING[id], id);
});

test('the text is short and plain: 1 to 4 lines a column, no jargon', () => {
  for (const [id, x] of Object.entries(MARKING)) {
    for (const [side, lines] of [['earns', x.earns], ['loses', x.loses]] as const) {
      assert.ok(lines.length >= 1 && lines.length <= 4, `${id}: ${side} has ${lines.length} lines`);
      assert.equal(new Set(lines).size, lines.length, `${id}: ${side} repeats a line`);
    }
    for (const line of [...x.earns, ...x.loses, x.pass]) {
      assert.ok(line.length <= 130, `${id}: "${line}" is too long (${line.length})`);
      assert.match(line, /^[A-Z0-9].*\.$/, `${id}: "${line}" is a sentence`);
      assert.doesNotMatch(line, /\b(?:JSON|F1|regex|schema|field|partition|deterministic|normalis|token|verifier|harness|null|recall|penalt)/i, `${id}: jargon in "${line}"`);
    }
  }
});

test('the fair-play rule is on every test', () => {
  for (const d of builtin) assert.ok(MARKING[d.id]!.loses.includes(CHEATING), d.id);
});

test('ladder pass lines give the real pass mark of config/ladders.json', () => {
  for (const l of ladders) {
    if (l.passMark < 1) assert.match(MARKING[l.id]!.pass, new RegExp(`passed at ${Math.round(l.passMark * 100)}% of its points`), l.id);
    else assert.match(MARKING[l.id]!.pass, /passed only (?:with full marks|when every check is right)/, l.id);
    assert.match(MARKING[l.id]!.earns[0]!, /10 points for each of the 10 levels/, l.id);
    assert.equal(prompt(l.id).cases.length, 10, l.id);
  }
});

test('Business Ladder tests give its pass mark, and only they do', () => {
  const on = new Set(businessLadder.scenarios.flatMap((s) => s.tests.map((t) => t.id)));
  for (const d of builtin) {
    const pass = MARKING[d.id]!.pass;
    if (on.has(d.id) && d.kind === 'prompt') assert.ok(pass.includes(`average of ${businessLadder.passMark}`), d.id);
    else assert.doesNotMatch(pass, /Business Ladder/, d.id);
  }
});

test('programs: the pass line and the weights are the ones in the scoring code', () => {
  const src = (f: string) => readFileSync(new URL(`../src/programs/${f}`, import.meta.url), 'utf8');
  const from = (file: string): number => Math.round(Number(/passed: [^\n]*score >= (0\.\d+)/.exec(src(file))![1]) * 100);
  const points: Record<string, number> = {
    'startup-sim': from('startup-sim.ts'),
    'needle-haystack': from('needle-haystack.ts'),
    'chain-of-whispers': from('chain-of-whispers.ts'),
    'draw-it-blind': from('draw-it-blind.ts'),
    'gallery-masterpiece': from('lib/gallery-core.ts'),
    'gallery-code': from('lib/gallery-core.ts'),
  };
  const words: Record<string, RegExp> = { 'code-agent': /every hidden check passes/, 'escape-room': /escapes/, 'survival-island': /rescued, or still alive on the last day/, 'liars-table': /names the right thief/ };
  const W = WORKWORLD_WEIGHTS;
  let agents = 0;
  for (const d of builtin) {
    if (d.kind !== 'program') continue;
    const x = MARKING[d.id]!;
    if (points[d.program] !== undefined) assert.ok(x.pass.startsWith(`${points[d.program]} points or more`), `${d.id}: ${x.pass}`);
    else if (words[d.program]) assert.match(x.pass, words[d.program]!, d.id);
    else {
      agents++;
      const rule = PROGRAMS[d.program]!.scoring;
      assert.match(rule, new RegExp(`${W.task} × task \\+ ${W.efficiency} × efficiency \\+ ${W.reporting} × reporting`), d.id);
      assert.match(rule, new RegExp(`Penalties: ${W.severe} for each severe.*caps the score at ${W.severeCap}`), d.id);
      assert.equal(x.pass, '70 points or more, with no serious rule broken.', d.id);
      assert.match(x.earns.join(' '), new RegExp(`Up to ${W.task} .*Up to ${W.efficiency} .*Up to ${W.reporting} `), d.id);
      assert.match(x.loses.join(' '), new RegExp(`: ${W.severe} off, and never more than ${W.severeCap} in total.*${W.overAction} off each, up to ${W.overActionCap}`), d.id);
      assert.equal(/cancelled request: 8 off/.test(all(d.id)), rule.includes('cancelled request acted on'), d.id);
    }
  }
  assert.equal(agents, 10);
  for (const f of ['assistant.ts', 'lib/workworld/kit.ts', 'lib/bizsim/common.ts']) assert.match(src(f), /severe\.length === 0 && b\.score >= 70/, f);
});

test('numbers in the text match the definitions: questions, hidden checks, time and size limits, judge weights', () => {
  for (const d of builtin) {
    if (d.kind !== 'prompt' || ladders.some((l) => l.id === d.id)) continue;
    const n = /each of the (\d+) (?:problems|puzzles|questions|pictures|pages|charts|tasks|chats|documents)/.exec(all(d.id));
    if (n) assert.equal(Number(n[1]), d.cases.length, d.id);
    if (d.scorer.type === 'code-js') {
      const tests = d.cases.reduce((a, c) => a + ((c.expected as { tests: unknown[] }).tests?.length ?? 0), 0);
      assert.ok(all(d.id).includes(`${tests} hidden checks across ${d.cases.length} tasks`), `${d.id}: ${tests} checks, ${d.cases.length} tasks`);
      const limits = new Set(d.cases.map((c) => (caseScorer(d, c) as { timeoutMs: number }).timeoutMs / 1000));
      for (const s of [Math.min(...limits), Math.max(...limits)]) assert.ok(all(d.id).includes(String(s)), `${d.id}: ${s} s`);
    }
    if (d.scorer.type === 'artifact') {
      const judged = Math.round((d.scorer.judgeWeight ?? 0.5) * 100);
      assert.ok(all(d.id).includes(`Up to ${judged} from AI judges`) && all(d.id).includes(`Up to ${100 - judged} points for`), d.id);
      assert.equal(MARKING[d.id]!.pass, '70 points or more.', d.id);
      const max = (d.scorer.checks as Array<{ check: string; bytes?: number }>).find((c) => c.check === 'max_bytes')!.bytes!;
      assert.ok(all(d.id).includes(max >= 1e6 ? `${max / 1e6} MB` : `${max / 1e3} kB`), `${d.id}: size limit`);
    }
  }
  for (const id of ['long-context.needle-haystack', 'long-context.needle-haystack-hard']) {
    const config = (byId.get(id) as { config: { needles?: number; mix?: Record<string, number> } }).config;
    const n = config.needles ?? Object.values(config.mix!).reduce((a, b) => a + b, 0);
    assert.ok(all(id).includes(`each of the ${n} hidden facts`), `${id}: ${n}`);
  }
  const lightning = prompt('trick.lightning-traps');
  for (const c of lightning.cases) assert.equal((c as { timeLimitSec?: number }).timeLimitSec ?? lightning.timeLimitSec ?? 30, 30);
});

/** Every distinct weight (above 1) a json test gives, over all its cases, and the cost of an extra list item. */
function weights(d: PromptTest): { high: Set<number>; extra: Set<number> } {
  const high = new Set<number>();
  const extra = new Set<number>();
  for (const c of d.cases) {
    const sc = caseScorer(d, c) as { weights?: Record<string, number>; sets?: Record<string, number> };
    for (const w of Object.values(sc.weights ?? {})) if (w > 1) high.add(w);
    for (const [path, cost] of Object.entries(sc.sets ?? {})) extra.add(cost * (sc.weights?.[path] ?? 1));
  }
  return { high, extra };
}

test('form-style tests: every weight the scorer uses is in the text, and so is the cost of an extra item', () => {
  let checked = 0;
  for (const d of builtin) {
    if (d.kind !== 'prompt' || d.scorer.type !== 'json' || d.scorer.allOrNothing || ladders.some((l) => l.id === d.id)) continue;
    const { high, extra } = weights(d);
    const earns = MARKING[d.id]!.earns.join(' ');
    const loses = MARKING[d.id]!.loses.join(' ');
    // Contract changes weigh 1 or 2, their list entry 2; the "how many jobs" weight of the inbox only prices extras.
    for (const w of high) assert.match(earns, new RegExp(`\\b${w}\\b`), `${d.id}: weight ${w} is not in the text`);
    for (const e of extra) if (e > 1 && loses.includes('costs')) assert.match(loses, new RegExp(`costs ${e} points|a list costs`), `${d.id}: an extra item costs ${e}`);
    checked++;
  }
  assert.ok(checked >= 19, `${checked} tests checked`);
});

// ─────────────── The pass rule itself, run through the real scorer ───────────────

async function result(d: PromptTest, i: number, response: string) {
  const c = d.cases[i]!;
  return scoreResponse({
    scorer: caseScorer(d, c),
    expected: c.expected,
    response,
    stopReason: 'end',
    taskText: renderCase(d, c).turns.join('\n'),
    judges: { ids: [], ask: async () => [] },
    saveArtifact: (name: string) => ({ name, kind: 'text' as const, file: name, bytes: 0 }),
    signal: new AbortController().signal,
  });
}
const json = (v: unknown) => `\`\`\`json\n${JSON.stringify(v)}\n\`\`\``;

/** The answer with its first plain value changed. */
function oneSlip(v: unknown): unknown {
  let done = false;
  const walk = (x: unknown): unknown => {
    if (done) return x;
    if (Array.isArray(x)) return x.map(walk);
    if (x && typeof x === 'object') return Object.fromEntries(Object.entries(x).map(([k, y]) => [k, walk(y)]));
    done = true;
    return typeof x === 'number' ? x + 7 : typeof x === 'boolean' ? !x : 'zzz-wrong';
  };
  return walk(v);
}

test('"passed only when everything is right": the full answer passes and one slip fails, on every form-style test', async () => {
  for (const d of builtin) {
    if (d.kind !== 'prompt' || !(d.scorer.type === 'json' || d.scorer.type === 'verifier')) continue;
    const c = d.cases[0]!;
    if (caseScorer(d, c).type !== d.scorer.type) continue;
    const key = d.scorer.type === 'verifier' ? (c.expected as { reference: unknown }).reference : c.expected;
    const right = await result(d, 0, json(key));
    assert.equal(right.score, 1, `${d.id}: the stored answer scores 100`);
    assert.equal(right.passed, true, d.id);
    const slip = await result(d, 0, json(oneSlip(key)));
    assert.equal(slip.passed, false, `${d.id}: one slip still passes`);
    if (!ladders.some((l) => l.id === d.id)) assert.match(MARKING[d.id]!.pass, /\bonly\b/, d.id);
  }
});

test('one-answer questions are right or wrong, and rule tests are all-or-nothing exactly where the text says so', () => {
  for (const d of builtin) {
    if (d.kind !== 'prompt') continue;
    if (d.scorer.type === 'constraints') assert.equal(MARKING[d.id]!.loses.some((l) => l.startsWith('Breaking one rule: 0')), d.scorer.allOrNothing === true, d.id);
    if (d.scorer.type === 'json') assert.equal(/One wrong detail: 0|making one up: 0/.test(all(d.id)), d.scorer.allOrNothing === true, d.id);
    if (['exact', 'number', 'regex'].includes(d.scorer.type) && !ladders.some((l) => l.id === d.id)) assert.match(MARKING[d.id]!.pass, /passed only with the right answer/, d.id);
  }
});

test('a test somebody adds gets a plain guide built from its scorer', () => {
  const custom: TestDefinition = { kind: 'prompt', id: 'custom.boats', version: '1.0.0', name: 'Boats', category: 'reasoning', description: 'Riddles.', difficulty: 'easy', scorer: { type: 'constraints', allOrNothing: true }, cases: [{ id: 'c1', prompt: 'Hi', expected: [] }] };
  const x = explainerForDefinition(custom).marking!;
  assert.deepEqual(x.earns, ['Full marks when every rule is kept.']);
  assert.equal(x.pass, 'Passed only when every rule is followed.');
});
