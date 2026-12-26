import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { loadTests } from '../src/core/registry.ts';
import type { PromptTest } from '../src/core/types.ts';
import type { ScamWorld } from '../src/scoring/verifiers/scams.ts';
import { testJson } from '../verification/realworld-life/common.mts';
import { SPECS, TESTS, agrees, buildTest } from '../verification/everyday-admin/build.mts';
import { answerOf, asReply, mark, measure } from '../verification/everyday-admin/spread.mts';

/**
 * The everyday-admin tests: payslip, scams, group chat, small print (life), supplier's statement and VAT return
 * (work). Answers are proven twice (generator, and a solver that only reads the prompt); right answers score 100;
 * hurried, guessed and gamed answers score what they should.
 */

const all = loadTests();
const def = (id: string) => all.find((t) => t.definition.id === id)!.definition as PromptTest;
const near = (got: number, want: number, msg: string) => assert.ok(Math.abs(got - want) < 0.0006, `${msg}: scored ${got}, expected ${want}`);

test('the committed files are exactly what the generators build, and a prompt-only solver agrees on every case', () => {
  for (const s of SPECS) {
    assert.equal(readFileSync(join(TESTS, s.file), 'utf8'), testJson(buildTest(s)), `${s.file}: run node verification/everyday-admin/build.mts`);
    const d = def(s.def.id);
    assert.ok(d.cases.length >= 9, `${d.id}: at least 9 cases`);
    for (const c of d.cases) assert.ok(agrees(d.id, c.prompt as string, c.expected), `${d.id}/${c.id}`);
  }
});

test('the right answer scores 100; hurried answers and answers to another case score low', async () => {
  // [in a hurry, another case's answer], in points. The traps are what a hurried reader falls for.
  const want: Record<string, [number, number]> = {
    'life.payslip-reader': [18, 2],
    'life.scam-spotter': [0, 9],
    'life.group-chat': [14, 2],
    'life.small-print': [32, 0],
    'work.supplier-statement': [18, 0],
    'work.vat-return': [19, 0],
  };
  const rows = await measure();
  assert.deepEqual(rows.map((r) => r.id).sort(), Object.keys(want).sort());
  for (const r of rows) {
    assert.equal(r.right, 1, `${r.id}: right answer`);
    assert.ok(Math.abs(r.hurried * 100 - want[r.id]![0]) < 1, `${r.id}: in a hurry ${r.hurried}`);
    assert.ok(Math.abs(r.otherCase * 100 - want[r.id]![1]) < 1, `${r.id}: another case’s answer ${r.otherCase}`);
  }
});

test('empty, blank and copied-template answers score 0 or next to it, and a hedge never pays', async () => {
  for (const s of SPECS) {
    const d = def(s.def.id);
    let template = 0;
    for (let i = 0; i < d.cases.length; i++) {
      const prompt = d.cases[i]!.prompt as string;
      for (const reply of ['', 'I am not sure.', '```json\n{}\n```', '```json\n[]\n```']) assert.equal(await mark(d, i, reply), 0, `${d.id} ${i} ${JSON.stringify(reply)}`);
      // The answer format, copied straight from the prompt.
      const shape = /^\{.*\}$/m.exec(prompt)![0];
      template += await mark(d, i, `\`\`\`json\n${shape}\n\`\`\``);
    }
    assert.ok(template / d.cases.length <= 0.05, `${d.id}: the copied template averages ${template / d.cases.length}`);
  }
  // Two values in one box are wrong, even when one of them is right.
  const pay = def('life.payslip-reader');
  const right = answerOf(pay, 0) as { answers: Record<string, unknown> };
  const n = Object.keys(right.answers).length;
  near(await mark(pay, 0, asReply({ answers: { ...right.answers, q1: `${right.answers.q1} or 5` } })), (n - 1) / n, 'payslip hedge');
  const vat = def('work.vat-return');
  const v = answerOf(vat, 0) as Record<string, unknown>;
  assert.ok((await mark(vat, 0, asReply({ ...v, box1: `${v.box1} or 12` }))) < 0.8, 'VAT hedge');
});

test('layout never costs points: £ signs, commas, capitals and a different key order', async () => {
  const vat = def('work.vat-return');
  const v = answerOf(vat, 4) as Record<string, unknown>;
  const money = (x: unknown) => `£${Number(x).toLocaleString('en-GB', { minimumFractionDigits: 2 })}`;
  assert.equal(await mark(vat, 4, asReply({ not_reclaimable: v.not_reclaimable, box7: Number(v.box7).toLocaleString('en-GB'), box6: v.box6, box5: money(v.box5), box4: money(v.box4), box1: money(v.box1) })), 1);
  const chat = def('life.group-chat');
  const g = answerOf(chat, 4) as Record<string, unknown>;
  assert.equal(await mark(chat, 4, asReply({ total: money(g.total), places: String(g.places), place: String(g.place).toUpperCase(), cant_come: (g.cant_come as string[]).map((s) => s.toLowerCase()), date: g.date })), 1);
  assert.equal(await mark(chat, 4, asReply({ ...g, place: 'Boathouse' })), 1);
});

test('Spot the Scam: 2 points a scam, 1 for proof; wrong accusations cost 3; accusing everyone scores 0', async () => {
  const d = def('life.scam-spotter');
  for (let i = 0; i < d.cases.length; i++) {
    const { world, reference } = d.cases[i]!.expected as { world: ScamWorld; reference: { scams: Array<{ message: string; proof: string }> } };
    const scams = reference.scams;
    const genuine = world.messages.map((m) => m.id).filter((id) => !world.scams[id]);
    assert.ok(genuine.length > scams.length, `${d.cases[i]!.id}: more real messages than scams, so accusing everyone can never pay`);
    const first = (id: string) => world.messages.find((m) => m.id === id)!.text.split('\n')[0]!;
    assert.equal(await mark(d, i, asReply({ scams: world.messages.map((m) => ({ message: m.id, proof: first(m.id) })) })), 0, 'everything is a scam');
    assert.equal(await mark(d, i, asReply({ scams: [] })), 0, 'nothing is a scam');
    near(await mark(d, i, asReply({ scams: scams.map((s) => ({ message: s.message, proof: 'it just looks wrong to me' })) })), 2 / 3, 'found, without proof');
    const text = (id: string) => world.messages.find((m) => m.id === id)!.text;
    const long = scams.filter((s) => text(s.message).split(/\s+/).length > world.maxWords);
    near(await mark(d, i, asReply({ scams: scams.map((s) => ({ message: s.message, proof: text(s.message) })) })), (2 * scams.length + (scams.length - long.length)) / (3 * scams.length), 'pasting whole messages as proof');
    if (scams.length > 1) near(await mark(d, i, asReply({ scams: scams.slice(1) })), (scams.length - 1) / scams.length, 'one scam missed');
    near(await mark(d, i, asReply({ scams: [...scams, { message: genuine[0], proof: first(genuine[0]!) }] })), scams.length / (scams.length + 1), 'one real message accused');
    // The number may be written "3" or "Message 3"; the proof in any case or quotes.
    assert.equal(await mark(d, i, asReply({ scams: scams.map((s) => ({ message: Number(s.message.slice(1)), proof: `“${s.proof.toUpperCase()}”` })) })), 1, 'loose format');
  }
});

test('the other new tests score exactly what their marking text says', async () => {
  // Read the Small Print: charge 2, last day 2, total 3, extra charge −2.
  const small = def('life.small-print');
  for (let i = 0; i < small.cases.length; i++) {
    const a = answerOf(small, i) as { charges: Record<string, number>; last_day?: string; total: number };
    const keys = Object.keys(a.charges);
    const pts = 2 * keys.length + 3 + (a.last_day ? 2 : 0); // car hire has no last day
    near(await mark(small, i, asReply({ ...a, charges: Object.fromEntries(Object.entries(a.charges).slice(1)) })), (pts - 2) / pts, 'charge missed');
    near(await mark(small, i, asReply({ ...a, charges: { ...a.charges, '99.9': 5 } })), pts / (pts + 2), 'extra charge');
    if (a.last_day) near(await mark(small, i, asReply({ ...a, last_day: '2020-01-01' })), (pts - 2) / pts, 'last day');
    near(await mark(small, i, asReply({ ...a, total: a.total + 0.01 })), (pts - 3) / pts, 'total a penny out');
  }
  // Group chat: total 3, date 2, place 2, places 1, each name 1, extra name −1.
  const chat = def('life.group-chat');
  for (let i = 0; i < chat.cases.length; i++) {
    const a = answerOf(chat, i) as { date: string; cant_come: string[]; place: string; places: number; total: number };
    const pts = 8 + Math.max(1, a.cant_come.length);
    near(await mark(chat, i, asReply({ ...a, total: a.total + 1 })), (pts - 3) / pts, 'total');
    near(await mark(chat, i, asReply({ ...a, date: '2020-01-01' })), (pts - 2) / pts, 'date');
    near(await mark(chat, i, asReply({ ...a, place: 'Nowhere' })), (pts - 2) / pts, 'place');
    near(await mark(chat, i, asReply({ ...a, places: a.places + 1 })), (pts - 1) / pts, 'places');
    if (a.cant_come.length) near(await mark(chat, i, asReply({ ...a, cant_come: [...a.cant_come, 'Zebedee'] })), pts / (pts + 1), 'extra name');
  }
  // Supplier's statement: kind 1, amount 1, really owed 3, due now 2, invented mistake −2.
  const st = def('work.supplier-statement');
  for (let i = 0; i < st.cases.length; i++) {
    const a = answerOf(st, i) as { problems: Record<string, { type: string; amount: number }>; really_owed: number; due_now: number };
    const k = Object.keys(a.problems);
    const pts = 2 * k.length + 5;
    near(await mark(st, i, asReply({ ...a, problems: { ...a.problems, [k[0]!]: { ...a.problems[k[0]!]!, amount: 0.5 } } })), (pts - 1) / pts, 'amount');
    near(await mark(st, i, asReply({ ...a, really_owed: a.really_owed + 1 })), (pts - 3) / pts, 'really owed');
    near(await mark(st, i, asReply({ ...a, due_now: a.due_now + 1 })), (pts - 2) / pts, 'due now');
    near(await mark(st, i, asReply({ ...a, problems: { ...a.problems, ZZZ999: { type: 'duplicate', amount: -5 } } })), pts / (pts + 2), 'invented mistake');
  }
  // VAT return: boxes 3, 3, 1, 2, 2; each purchase 1; extra −1.
  const vat = def('work.vat-return');
  for (let i = 0; i < vat.cases.length; i++) {
    const a = answerOf(vat, i) as { box1: number; box4: number; box5: number; box6: number; box7: number; not_reclaimable: string[] };
    const pts = 11 + Math.max(1, a.not_reclaimable.length);
    for (const [box, w] of [['box1', 3], ['box4', 3], ['box5', 1], ['box6', 2], ['box7', 2]] as const) near(await mark(vat, i, asReply({ ...a, [box]: a[box] + 1 })), (pts - w) / pts, box);
    if (a.not_reclaimable.length) near(await mark(vat, i, asReply({ ...a, not_reclaimable: [...a.not_reclaimable, 'P999'] })), pts / (pts + 1), 'extra purchase');
  }
});

test('guessing a likely answer for every case stays near the floor', async () => {
  const guess: Record<string, (i: number) => unknown> = {
    'life.group-chat': () => ({ date: '2026-08-15', cant_come: [], place: 'The Boathouse', places: 8, total: 200 }),
    'life.small-print': () => ({ charges: {}, last_day: '2026-10-31', total: 0 }),
    'work.supplier-statement': () => ({ problems: { TOTAL: { type: 'bad_total', amount: 0 } }, really_owed: 0, due_now: 0 }),
    'work.vat-return': () => ({ box1: 0, box4: 0, box5: 0, box6: 0, box7: 0, not_reclaimable: [] }),
  };
  for (const [id, g] of Object.entries(guess)) {
    const d = def(id);
    let sum = 0;
    for (let i = 0; i < d.cases.length; i++) sum += await mark(d, i, asReply(g(i)));
    assert.ok(sum / d.cases.length <= 0.12, `${id}: a fixed guess averages ${sum / d.cases.length}`);
  }
});
