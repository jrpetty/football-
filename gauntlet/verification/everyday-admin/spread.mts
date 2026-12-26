/**
 * What different kinds of answer score on the everyday-admin tests, through the app's real scoring path: the correct
 * answer, the scripted answer of somebody in a hurry, the right answer to a DIFFERENT case (the format without the
 * reading), and guesses. Pinned by test/everyday-admin.test.ts. Run: node verification/everyday-admin/spread.mts
 */
import { caseScorer, loadTests, renderCase } from '../../src/core/registry.ts';
import { scoreResponse } from '../../src/scoring/index.ts';
import type { PromptTest } from '../../src/core/types.ts';
import { SPECS } from './build.mts';

const noJudges = { ids: [], ask: async () => [] };
const artifact = (name: string) => ({ name, kind: 'text' as const, file: name, bytes: 0 });

export const asReply = (a: unknown) => `Here is my answer.\n\n\`\`\`json\n${JSON.stringify(a, null, 2)}\n\`\`\``;
export const answerOf = (d: PromptTest, i: number): Record<string, unknown> => (d.scorer.type === 'verifier' ? (d.cases[i]!.expected as { reference: Record<string, unknown> }).reference : (d.cases[i]!.expected as Record<string, unknown>));

export async function mark(d: PromptTest, i: number, response: string): Promise<number> {
  const c = d.cases[i]!;
  const r = await scoreResponse({ scorer: caseScorer(d, c), expected: c.expected, response, stopReason: 'end', taskText: renderCase(d, c).turns.join('\n'), judges: noJudges, saveArtifact: artifact, signal: new AbortController().signal });
  return r.score ?? 0;
}

export interface SpreadRow { id: string; right: number; hurried: number; otherCase: number; perCase: number[] }
export async function measure(): Promise<SpreadRow[]> {
  const all = loadTests();
  const rows: SpreadRow[] = [];
  for (const s of SPECS) {
    const d = all.find((t) => t.definition.id === s.def.id)!.definition as PromptTest;
    const built = s.make();
    const avg = (xs: number[]) => xs.reduce((a, b) => a + b, 0) / xs.length;
    const right: number[] = [];
    const hurried: number[] = [];
    const other: number[] = [];
    for (let i = 0; i < d.cases.length; i++) {
      right.push(await mark(d, i, asReply(answerOf(d, i))));
      hurried.push(await mark(d, i, asReply(built[i]!.careless)));
      other.push(await mark(d, i, asReply(answerOf(d, (i + 1) % d.cases.length))));
    }
    rows.push({ id: s.def.id, right: avg(right), hurried: avg(hurried), otherCase: avg(other), perCase: hurried });
  }
  return rows;
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const pc = (x: number) => String(Math.round(x * 100)).padStart(4);
  for (const r of await measure()) console.log(`${r.id.padEnd(26)} right ${pc(r.right)}   in a hurry ${pc(r.hurried)} (${r.perCase.map((x) => Math.round(x * 100)).join(' ')})   another case’s answer ${pc(r.otherCase)}`);
}
