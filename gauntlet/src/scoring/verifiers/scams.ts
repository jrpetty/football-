/**
 * Spot the Scam (life.scam-spotter): which messages are scams, with the giveaway quoted from the message itself.
 *
 * Points: 2 for each scam found and 1 more for its proof; each genuine message called a scam adds 3 lost points (as
 * much as missing a scam), and an answer that wrongly accuses more genuine messages than the scams it finds scores
 * 0, so calling everything a scam earns nothing. A proof counts when it is copied from that message (its From line
 * included), is within the word limit and contains the words or the address that break one of the stated signs.
 */
import type { AnswerVerifier, VerifierItem } from './types.ts';
import { field } from './common.ts';

export interface ScamWorld {
  /** Every message as the model sees it (From line, subject, text). */
  messages: Array<{ id: string; text: string }>;
  /** The scams: any one of `proof`, inside the quotation, shows which sign it breaks. */
  scams: Record<string, { proof: string[] }>;
  maxWords: number;
}

/** Case, spacing, curly quotes and wrapping punctuation never matter in a quotation. */
function plain(s: string): string {
  return s.toLowerCase().replace(/[‘’`´]/g, "'").replace(/[“”]/g, '"').replace(/[–—]/g, '-').replace(/\s+/g, ' ').trim();
}

function trimmed(s: string): string {
  return plain(s).replace(/^(?:from|subject):\s*/, '').replace(/^["'<([…. ]+|["'>)\]…., ]+$/g, '');
}

function wordCount(s: string): number {
  return s.split(/\s+/).filter((w) => /[\p{L}\p{N}]/u.test(w)).length;
}

/** "M3", "m03", "Message 3" and 3 all name M03. */
function readMessage(v: unknown, ids: readonly string[]): string | null {
  if (typeof v !== 'string' && typeof v !== 'number') return null;
  const nums = String(v).match(/\d+/g) ?? [];
  if (nums.length !== 1) return null;
  return ids.find((id) => Number(id.replace(/\D/g, '')) === Number(nums[0])) ?? null;
}

export function checkScams(w: ScamWorld, answer: Record<string, unknown>): { items: VerifierItem[] } {
  const ids = w.messages.map((m) => m.id);
  const raw = field(answer, 'scams', 'scam', 'scammessages');
  const list: unknown[] = Array.isArray(raw) ? raw : raw && typeof raw === 'object' ? Object.entries(raw as Record<string, unknown>).map(([k, v]) => ({ message: k, proof: typeof v === 'object' && v ? field(v, 'proof', 'quote', 'evidence') : v })) : [];
  const given = new Map<string, string>();
  for (const x of list) {
    const id = readMessage(x && typeof x === 'object' ? field(x, 'message', 'id', 'number', 'messagenumber') : x, ids);
    const proof = x && typeof x === 'object' ? field(x, 'proof', 'quote', 'evidence') : undefined;
    if (id && !given.has(id)) given.set(id, typeof proof === 'string' ? proof : '');
  }
  const found = Object.keys(w.scams).filter((id) => given.has(id)).length;
  const wronged = [...given.keys()].filter((id) => !w.scams[id]);
  const wolf = wronged.length > found;
  const why = 'more genuine messages accused than scams found, so nothing counts';
  const items: VerifierItem[] = [];
  for (const [id, s] of Object.entries(w.scams)) {
    const hit = given.has(id);
    items.push({ label: `${id} is a scam`, passed: hit && !wolf, weight: 2, detail: hit ? (wolf ? why : undefined) : 'missed' });
    const text = plain(w.messages.find((m) => m.id === id)!.text);
    const q = trimmed(given.get(id) ?? '');
    const copied = q.length > 0 && text.includes(q);
    const short = wordCount(q) <= w.maxWords;
    const shows = s.proof.some((p) => q.includes(plain(p)));
    const ok = hit && copied && short && shows && !wolf;
    items.push({ label: `${id}: the proof is the part that gives it away`, passed: ok, weight: 1, detail: ok ? undefined : !hit ? 'missed' : wolf ? why : !q ? 'no proof given' : !copied ? 'not copied word for word from the message' : !short ? `over ${w.maxWords} words` : 'those words do not break any of the signs' });
  }
  for (const id of wronged) items.push({ label: `${id} is genuine, but was called a scam`, passed: false, weight: 3 });
  return { items };
}

export const scams: AnswerVerifier<ScamWorld> = {
  kind: 'answer',
  name: 'scams',
  noun: 'list of scams',
  answerKeys: ['scams', 'scammessages'],
  marking: [
    'Each scam it finds earns 2 points. The right proof earns 1 more: words copied exactly from that message, 12 at most, that contain the wrong address, the wrong number or the request that gives it away.',
    'Calling a genuine message a scam costs 3 points, the same as missing a scam. If it accuses more genuine messages than the scams it finds, the question scores 0, so calling everything a scam earns nothing.',
    'Capital letters, spacing and quotation marks do not matter. The score is the share of points earned.',
  ],
  check: checkScams,
};
