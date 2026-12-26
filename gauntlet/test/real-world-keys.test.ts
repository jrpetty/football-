import { test } from 'node:test';
import assert from 'node:assert/strict';
import { caseScorer, loadTests, renderCase } from '../src/core/registry.ts';
import { compareJson } from '../src/scoring/json-compare.ts';
import { scoreResponse } from '../src/scoring/index.ts';
import type { PromptTest } from '../src/core/types.ts';
import { LOANS, PHONE, solveBills, solveEnergy, solveLoan, solveShopping } from '../verification/key-recheck/life.mts';
import { solveReorder, solveRoutes } from '../verification/key-recheck/operations.mts';
import * as paper from '../verification/key-recheck/paperwork.mts';

/**
 * Second opinions on the real-world answer keys: solvers that read only the prompt a model gets, and share no code
 * with the generators, must reach every stored answer (verification/key-recheck/). A changed prompt or key that the
 * two sides no longer agree on fails here.
 */

const all = loadTests();
const def = (id: string): PromptTest => {
  const d = all.find((t) => t.definition.id === id)!.definition;
  if (d.kind !== 'prompt') throw new Error(`${id} is not a prompt test`);
  return d;
};
type Any = any; // eslint-disable-line @typescript-eslint/no-explicit-any
const cases = (id: string): Array<{ id: string; prompt: string; expected: Any }> => def(id).cases as Any;

test('Split the Bills: balances and transfers re-derived from the prompt', () => {
  for (const c of cases('life.bill-split')) assert.deepEqual(solveBills(c.prompt), { balances: c.expected.world.balances, transfers: c.expected.world.transfers }, c.id);
});

test('energy and phone deals: every total and every winner re-derived', () => {
  for (const c of cases('life.tariff-chooser')) {
    const mine = c.id.startsWith('e') ? solveEnergy(c.prompt) : PHONE[c.id]!;
    const key = c.expected.reference;
    for (const [k, v] of Object.entries(key.totals as Record<string, number>)) assert.equal(mine[k], Math.round(v * 100), `${c.id} ${k}`);
    assert.equal(Object.keys(mine).reduce((a, b) => (mine[b]! < mine[a]! ? b : a)), key.cheapest, c.id);
  }
});

test('loan overpayments: every number re-derived, from the figures that are in the prompt', () => {
  for (const c of cases('life.loan-overpayment')) {
    const l = LOANS[c.id]!;
    const has = (s: string) => assert.ok(c.prompt.includes(s), `${c.id}: the prompt has no "${s}"`);
    has(`£${l.b.toLocaleString('en-GB')}`);
    has(l.pay.toLocaleString('en-GB', { minimumFractionDigits: 2 }));
    // l07 is a tracker: the prompt gives the Bank Rate and "1.10% above it".
    for (const [, rate] of l.rates) has(`${((c.id === 'l07' ? rate - 110 : rate) / 100).toFixed(2)}%`);
    const mine = solveLoan(l) as Record<string, unknown>;
    for (const [k, v] of Object.entries(c.expected.reference)) assert.equal(mine[k], v, `${c.id} ${k}`);
  }
});

test('recipe shopping: amounts needed and the cheapest basket re-derived', () => {
  const amounts = (xs: number[]) => [...xs].sort((a, b) => a - b);
  for (const c of cases('life.recipe-shopping')) {
    const r = solveShopping(c.id, c.prompt);
    assert.deepEqual(amounts(Object.values(r.needs)), amounts(c.expected.world.needs.map((n: { amount: number }) => n.amount)), c.id);
    assert.equal(r.cheapest, c.expected.optimum, c.id);
  }
});

test('stock orders and delivery routes: the best plan re-derived', () => {
  for (const c of cases('work.stock-reorder')) assert.equal(solveReorder(c.prompt), c.expected.optimum, c.id);
  for (const c of cases('work.delivery-routes')) assert.equal(solveRoutes(c.prompt), c.expected.optimum, c.id);
});

/** `pick` leaves out what the solver does not work out. */
const PAPERWORK: Array<[id: string, solve: (prompt: string) => unknown, pick?: (key: Any) => unknown]> = [
  ['work.invoice-read', paper.readInvoice, (k) => ({ ...k, supplier: null })],
  ['work.cv-read', paper.cvMonths, (k) => ({ relevant: k.relevant_experience_months, longest: k.longest_unbroken_relevant_months })],
  ['work.sheet-lookup', paper.readSheet],
  ['work.delivery-note', paper.checkDelivery],
  ['work.expense-audit', paper.auditExpenses],
  ['work.board-report', paper.boardReport],
  ['work.meeting-scheduler', paper.findSlots],
  ['work.crm-dedupe', paper.mergeCustomers],
  ['work.payroll-check', paper.runPayroll],
];
for (const [id, solve, pick] of PAPERWORK) {
  test(`${id}: every answer re-derived from the prompt`, () => {
    const d = def(id);
    for (const c of cases(id)) {
      const r = compareJson(pick ? pick(structuredClone(c.expected)) : c.expected, solve(c.prompt), { ...(d.scorer as Any), weights: undefined, aboveConstant: undefined });
      assert.equal(r.score, 1, `${c.id}: ${r.items.filter((i) => !i.passed).slice(0, 3).map((i) => `${i.label}: ${i.detail}`).join('; ')}`);
    }
  });
}

test('bank reconciliations tie out: every match adds up and the balance follows', () => {
  for (const c of cases('work.bank-reconciliation')) assert.deepEqual(paper.bankProblems(c.prompt, c.expected), [], c.id);
});

test('contract comparison: exactly the listed clauses differ between the two versions', () => {
  for (const c of cases('work.contract-redline')) {
    const r = paper.contractDifferences(c.prompt);
    const live = Object.keys(c.expected.changes).filter((k) => c.expected.changes[k].type !== 'deleted');
    assert.deepEqual([...r.changed].sort(), live.sort(), c.id);
  }
});

test('To-Dos From an Email: one answer for every job earns nothing', async () => {
  const d = def('work.email-actions');
  for (const c of d.cases) {
    const ids = Object.keys(c.expected as object);
    for (const same of [{ mine: false, due: null }, { mine: true, due: null }]) {
      const r = await scoreResponse({
        scorer: caseScorer(d, c),
        expected: c.expected,
        response: `\`\`\`json\n${JSON.stringify(Object.fromEntries(ids.map((k) => [k, same])))}\n\`\`\``,
        stopReason: 'end',
        taskText: renderCase(d, c).turns.join('\n'),
        judges: { ids: [], ask: async () => [] },
        saveArtifact: (name: string) => ({ name, kind: 'text' as const, file: name, bytes: 0 }),
        signal: new AbortController().signal,
      });
      assert.equal(r.score, 0, `${c.id} ${JSON.stringify(same)}`);
    }
  }
});
