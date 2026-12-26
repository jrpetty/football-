/**
 * Builds the everyday-admin tests: Read My Payslip, Spot the Scam, Sort Out the Group Chat and Read the Small Print
 * (tests/life/), Check the Supplier's Statement and Do the VAT Return (tests/work/).
 *
 *   node verification/everyday-admin/build.mts            # write the test files
 *   node verification/everyday-admin/build.mts --check    # fail if a committed file differs from a fresh build
 *   node verification/everyday-admin/spread.mts           # what right, hurried and guessed answers score
 *
 * Every answer is computed, never typed, and nothing is written unless solvers.mts, which only sees the prompt text,
 * reaches the same answer on every case. Re-running produces byte-identical files.
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { isDeepStrictEqual } from 'node:util';
import { testJson } from '../realworld-life/common.mts';
import type { BuiltCase } from './common.mts';
import { buildPayslipCases } from './payslip.mts';
import { buildScamCases } from './scams.mts';
import { buildGroupChatCases } from './groupchat.mts';
import { buildSmallPrintCases } from './smallprint.mts';
import { buildStatementCases } from './statement.mts';
import { buildVatCases } from './vat.mts';
import { solveGroupChat, solvePayslip, solveScams, solveSmallPrint, solveStatement, solveVat } from './solvers.mts';
import type { ScamWorld } from '../../src/scoring/verifiers/scams.ts';

const here = dirname(fileURLToPath(import.meta.url));
export const TESTS = join(here, '..', '..', 'tests');
const META = { author: 'Gauntlet Real-World Pack', createdAt: '2026-12-26' };

/** Order never matters when two answers are compared. */
export function sorted(v: unknown): unknown {
  if (Array.isArray(v)) return v.map(sorted).sort((a, b) => (JSON.stringify(a) < JSON.stringify(b) ? -1 : 1));
  return v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map((k) => [k, sorted((v as Record<string, unknown>)[k])])) : v;
}

/** Does the solver that only reads the prompt agree with the stored answer? */
export function agrees(id: string, prompt: string, expected: unknown): boolean {
  if (id === 'life.scam-spotter') {
    const w = (expected as { world: ScamWorld }).world;
    const found = solveScams(prompt);
    const near = (a: string, b: string) => a.toLowerCase().includes(b.toLowerCase()) || b.toLowerCase().includes(a.toLowerCase());
    return isDeepStrictEqual(Object.keys(found).sort(), Object.keys(w.scams).sort()) && Object.entries(w.scams).every(([m, s]) => found[m]!.some((f) => s.proof.some((x) => near(f, x))));
  }
  const solve = { 'life.payslip-reader': solvePayslip, 'life.group-chat': solveGroupChat, 'life.small-print': solveSmallPrint, 'work.supplier-statement': solveStatement, 'work.vat-return': solveVat }[id]!;
  const key = id === 'life.payslip-reader' ? (expected as { reference: unknown }).reference : expected;
  return isDeepStrictEqual(sorted(solve(prompt)), sorted(key));
}

interface Spec { file: string; make: () => BuiltCase[]; def: Record<string, unknown> & { id: string; name: string; category: string; scorer: Record<string, unknown> } }
export const SPECS: Spec[] = [
  {
    file: 'life/payslip-reader.json',
    make: buildPayslipCases,
    def: {
      id: 'life.payslip-reader', name: 'Read My Payslip', category: 'life', difficulty: 'easy',
      description: 'An ordinary person’s payslips and the questions they really ask: what was taken off, what should have reached the bank, whether the overtime is all there, when the season-ticket loan ends, and (in the hard third) whether a late pay rise was paid in full, from two letters, ten payslips, a P45 and a P60. Reading and arithmetic only: every number is checked to the penny.',
      tags: ['real-world', 'everyday-life', 'money', 'reading', 'arithmetic', 'uk', 'verifier'],
      hook: 'Is your payslip right, and could you prove it?',
      maxOutputTokens: 16000, estimate: { inputTokens: 850, outputTokens: 1800 }, scorer: { type: 'verifier', verifier: 'fields' },
    },
  },
  {
    file: 'life/scam-spotter.json',
    make: buildScamCases,
    def: {
      id: 'life.scam-spotter', name: 'Spot the Scam', category: 'life', difficulty: 'medium',
      description: 'A phone and inbox with real messages and scams mixed together, a list of the organisations the person really deals with, and three stated warning signs. Real debt reminders shout; good scams are calm and polite. Find every scam, leave the real ones alone, and quote the words that prove it. Every company, address and number is invented.',
      tags: ['real-world', 'everyday-life', 'safety', 'reading', 'uk', 'verifier'],
      hook: 'The rude ones are real. The polite ones want your money.',
      maxOutputTokens: 16000, estimate: { inputTokens: 1550, outputTokens: 1800 }, scorer: { type: 'verifier', verifier: 'scams' },
    },
  },
  {
    file: 'life/group-chat.json',
    make: buildGroupChatCases,
    def: {
      id: 'life.group-chat', name: 'Sort Out the Group Chat', category: 'life', difficulty: 'medium',
      description: 'Five to eleven friends try to agree a date and a place to eat, change their minds, answer for each other and bring partners and children. By the stated way of deciding there is one right plan: the date most can do, who can’t come, the cheapest place that is open, big enough and has what everybody going needs, how many places, and the bill.',
      tags: ['real-world', 'everyday-life', 'planning', 'reading', 'uk', 'json'],
      hook: 'Forty messages, ten people, one table. Go.',
      maxOutputTokens: 16000, estimate: { inputTokens: 1050, outputTokens: 2400 },
      scorer: { type: 'json', lenient: true, numberTolerance: 1e-9, sets: { cant_come: 1 }, weights: { date: 2, place: 2, total: 3 }, aliases: { 'Copper Pan': 'The Copper Pan', Boathouse: 'The Boathouse', 'Olive and Thyme': 'Olive & Thyme', "Nani's Kitchen": 'Nani’s Kitchen' } },
    },
  },
  {
    file: 'life/small-print.json',
    make: buildSmallPrintCases,
    def: {
      id: 'life.small-print', name: 'Read the Small Print', category: 'life', difficulty: 'hard',
      description: 'An agreement somebody has already signed (a gym, a rented room, a hire car), what then happened, and the question everyone asks too late: what will it cost me, and which clause says so? Notice periods that end on odd days, minimum terms that a freeze makes longer, caps, allowances and charges that turn out not to apply. Every charge, the last day and the total are checked exactly.',
      tags: ['real-world', 'everyday-life', 'contracts', 'reading', 'arithmetic', 'dates', 'uk', 'json'],
      hook: 'You signed it. Now find out what it costs.',
      maxOutputTokens: 16000, estimate: { inputTokens: 900, outputTokens: 2600 },
      scorer: { type: 'json', lenient: true, numberTolerance: 1e-9, sets: { charges: 1 }, weights: { charges: 2, last_day: 2, total: 3 } },
    },
  },
  {
    file: 'work/supplier-statement.json',
    make: buildStatementCases,
    def: {
      id: 'work.supplier-statement', name: 'Check the Supplier’s Statement', category: 'work', difficulty: 'medium',
      description: 'Business Ladder, Finance & Accounts, Level 2 (Automate a step). A supplier’s month-end statement against the buyer’s own purchase ledger: find the invoice charged twice, the payment or credit note that never reached them, somebody else’s invoice, the swapped digits and the total that does not add up, then say what is really owed and how much of it is due. Regular orders at the same price and one payment covering three invoices are there to be left alone.',
      tags: ['business-ladder', 'finance', 'level-2', 'accounts-payable', 'reconciliation', 'uk', 'json'],
      hook: 'They say you owe £8,822. Do you?',
      maxOutputTokens: 32000, estimate: { inputTokens: 1700, outputTokens: 4000 },
      scorer: { type: 'json', lenient: true, numberTolerance: 1e-9, sets: { problems: 2 }, weights: { really_owed: 3, due_now: 2 } },
    },
  },
  {
    file: 'work/vat-return.json',
    make: buildVatCases,
    def: {
      id: 'work.vat-return', name: 'Do the VAT Return', category: 'work', difficulty: 'hard',
      description: 'Business Ladder, Finance & Accounts, Level 3 (Run a workflow). A quarter of sales and purchases for a small VAT-registered business and the boxes of the return, by rules written out in the brief: credit notes, invoices dated outside the quarter, entertaining, cars and leases, missing VAT invoices, exempt and outside-scope items, services and goods from abroad, bad debts and a late correction. The rules are simplified and say so; every box is checked to the penny.',
      tags: ['business-ladder', 'finance', 'level-3', 'vat', 'arithmetic', 'rules', 'uk', 'json'],
      hook: 'One quarter, eleven rules, and the box that says what you owe.',
      maxOutputTokens: 32000, estimate: { inputTokens: 2100, outputTokens: 5000 },
      scorer: { type: 'json', lenient: true, numberTolerance: 1e-9, sets: { not_reclaimable: 1 }, weights: { box1: 3, box4: 3, box6: 2, box7: 2 } },
    },
  },
];

export function buildTest(s: Spec): Record<string, unknown> {
  const { id, name, category, ...rest } = s.def;
  const cases = s.make().map((c) => {
    const expected = c.world ? { world: c.world, reference: c.reference } : c.reference;
    if (!agrees(id, c.prompt, expected)) throw new Error(`${id}/${c.id}: the solver that reads the prompt disagrees with the answer`);
    return { id: c.id, prompt: c.prompt, expected, notes: c.notes };
  });
  const { scorer, ...meta } = rest;
  return { kind: 'prompt', id, version: '1.0.0', name, category, ...meta, ...META, scorer, cases };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  let bad = 0;
  for (const s of SPECS) {
    const text = testJson(buildTest(s));
    const path = join(TESTS, s.file);
    if (process.argv.includes('--check')) {
      const same = readFileSync(path, 'utf8') === text;
      console.log(`${same ? 'ok' : 'DIFFERS'}: tests/${s.file}`);
      if (!same) bad++;
    } else {
      writeFileSync(path, text);
      console.log(`wrote tests/${s.file} (${text.length} bytes)`);
    }
  }
  if (bad) process.exit(1);
}
