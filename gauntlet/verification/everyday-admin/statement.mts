/**
 * Check the Supplier's Statement (work.supplier-statement): a month-end statement from a supplier against the buyer's
 * own purchase ledger and post. Suppliers' statements are wrong surprisingly often: an invoice listed twice, a payment
 * or a credit note that never reached them, somebody else's invoice, two digits swapped, a total that does not add up.
 *
 * The statement is printed from a list of true events with errors planted into it; `solveStatement` in solvers.mts
 * reads both documents back and finds the errors on its own.
 */
import { money, pounds, Rng } from '../realworld-life/common.mts';
import { type BuiltCase, day, DAY, longDate, ONE_JSON, shortDay } from './common.mts';

type Problem = 'duplicate' | 'wrong_amount' | 'missing_payment' | 'missing_credit' | 'not_ours' | 'not_received' | 'missing_invoice' | 'bad_total';
interface Event { ref: string; kind: 'invoice' | 'credit' | 'payment'; t: number; pence: number; pays?: string[]; po?: string; note?: string }
interface Row { t: number; ref: string; what: string; pence: number }

interface Spec { id: string; difficulty: string; seed: number; buyer: string; account: string; otherAccount: string; supplier: string; code: string; asAt: number; terms: number; invoices: number; plant: Problem[]; decoys: Array<'same_amount' | 'old_format' | 'lump_payment' | 'disputed'> }

const ITEMS: Record<string, [number, number]> = { small: [4200, 38000], big: [41000, 265000] };

function swapDigits(pence: number, rng: Rng): number {
  const s = String(pence);
  const at = [...s].flatMap((c, i) => (i + 1 < s.length && c !== s[i + 1] && !(i === 0 && s[1] === '0') ? [i] : []));
  const i = rng.pick(at);
  return Number(s.slice(0, i) + s[i + 1] + s[i] + s.slice(i + 2));
}

function build(s: Spec): BuiltCase {
  const rng = new Rng(s.seed);
  const start = s.asAt - 75 * DAY;
  const used = new Set<number>();
  const amount = () => { let a = 0; do a = rng.int(...(rng.next() < 0.7 ? ITEMS.small! : ITEMS.big!)); while (used.has(a)); used.add(a); return a; };
  const work = (t: number) => { while (new Date(t).getUTCDay() % 6 === 0) t += DAY; return t; };
  let no = rng.int(3100, 7400);
  const invoices: Event[] = Array.from({ length: s.invoices }, (_, i) => {
    no += rng.int(3, 19);
    return { ref: `${s.code}${no}`, kind: 'invoice' as const, t: work(start + Math.round((i * 70) / s.invoices) * DAY), pence: amount(), po: `PO-${rng.int(1100, 9900)}` };
  });
  // The regular order that costs the same every time is not a duplicate.
  if (s.decoys.includes('same_amount')) invoices[4]!.pence = invoices[2]!.pence;
  const credits: Event[] = [];
  const creditNo = (n: number) => `${s.code}C${n}`;
  const credit = (of: Event, share: number) => { const c: Event = { ref: creditNo(rng.int(210, 890)), kind: 'credit', t: work(of.t + rng.int(4, 9) * DAY), pence: Math.round((of.pence * share) / 100), note: of.ref }; credits.push(c); return c; };
  credit(invoices[1]!, rng.pick([10, 15, 20]));
  const missingCredit = s.plant.includes('missing_credit') ? credit(invoices[s.invoices - 3]!, rng.pick([12, 25, 30])) : null;
  // Payments: the oldest invoices are paid, one BACS payment per invoice or one for several.
  const payments: Event[] = [];
  const nPaid = Math.floor(s.invoices * 0.45);
  const lump = s.decoys.includes('lump_payment') ? 3 : 1;
  for (let i = 0; i < nPaid; ) {
    const group = invoices.slice(i, i + (payments.length === 1 ? lump : 1));
    const offs = credits.filter((c) => c !== missingCredit && group.some((g) => g.ref === c.note));
    payments.push({ ref: `BACS ${rng.int(10200, 98800)}`, kind: 'payment', t: work(Math.max(...group.map((g) => g.t)) + rng.int(20, 27) * DAY), pence: group.reduce((x, g) => x + g.pence, 0) - offs.reduce((x, c) => x + c.pence, 0), pays: group.map((g) => g.ref) });
    i += group.length;
  }
  const paid = new Set(payments.flatMap((p) => p.pays!));
  // ── the supplier's version ──
  const problems: Record<string, { type: Problem; amount: number }> = {};
  const rows: Row[] = [];
  const show = (ref: string) => (s.decoys.includes('old_format') ? ref.replace(s.code, `${s.code}/0`) : ref);
  const open = invoices.filter((i) => !paid.has(i.ref));
  const free = [...open];
  const take = () => free.splice(rng.int(0, free.length - 1), 1)[0]!;
  const lost = s.plant.includes('missing_payment') ? payments[payments.length - 1]! : null;
  const wrong = s.plant.filter((p) => p === 'wrong_amount').map(() => take());
  const doubled = s.plant.includes('duplicate') ? take() : null;
  const unlisted = s.plant.includes('missing_invoice') ? take() : null;
  const ledgerHidden = s.plant.includes('not_received') ? take() : null;
  for (const i of invoices) {
    if (i === unlisted) { problems[i.ref] = { type: 'missing_invoice', amount: i.pence }; continue; }
    let p = i.pence;
    if (wrong.includes(i)) { p = swapDigits(i.pence, rng); problems[i.ref] = { type: 'wrong_amount', amount: i.pence - p }; }
    rows.push({ t: i.t, ref: show(i.ref), what: `Invoice, your order ${i.po}`, pence: p });
    if (i === doubled) { rows.push({ t: work(i.t + rng.int(6, 12) * DAY), ref: show(i.ref), what: `Invoice, your order ${i.po}`, pence: p }); problems[i.ref] = { type: 'duplicate', amount: -p }; }
    if (i === ledgerHidden) problems[i.ref] = { type: 'not_received', amount: -p };
  }
  let stranger: Row | null = null;
  if (s.plant.includes('not_ours')) {
    no += 23;
    const p = amount();
    stranger = { t: work(s.asAt - 12 * DAY), ref: show(`${s.code}${no}`), what: `Invoice, account ${s.otherAccount}, order ${rng.int(400, 990)}/B`, pence: p };
    rows.push(stranger);
    problems[`${s.code}${no}`] = { type: 'not_ours', amount: -p };
  }
  for (const c of credits) if (c === missingCredit) problems[c.ref] = { type: 'missing_credit', amount: -c.pence }; else rows.push({ t: c.t, ref: show(c.ref), what: `Credit note for ${show(c.note!)}`, pence: -c.pence });
  for (const p of payments) if (p === lost) problems[p.ref] = { type: 'missing_payment', amount: -p.pence }; else rows.push({ t: p.t, ref: p.ref, what: 'Payment received, thank you', pence: -p.pence });
  rows.sort((a, b) => a.t - b.t || (a.ref < b.ref ? -1 : 1));
  const adds = rows.reduce((x, r) => x + r.pence, 0);
  let printed = adds;
  if (s.plant.includes('bad_total')) { printed = adds + rng.pick([9000, 10000, 27000]); problems.TOTAL = { type: 'bad_total', amount: adds - printed }; }
  // ── our own papers ──
  const known = invoices.filter((i) => i !== ledgerHidden);
  const owe = known.reduce((x, i) => x + i.pence, 0) - credits.reduce((x, c) => x + c.pence, 0) - payments.reduce((x, p) => x + p.pence, 0);
  const total = printed + Object.values(problems).reduce((x, p) => x + p.amount, 0);
  if (owe !== total) throw new Error(`${s.id}: ${owe} vs ${total}`);
  const due = known.filter((i) => !paid.has(i.ref) && i.t + s.terms * DAY <= s.asAt).reduce((x, i) => x + i.pence, 0) - credits.filter((c) => !paid.has(c.note!) && known.find((i) => i.ref === c.note)!.t + s.terms * DAY <= s.asAt).reduce((x, c) => x + c.pence, 0);
  const ledger = [
    ...known.map((i) => ({ t: i.t, line: `Invoice ${i.ref} | our order ${i.po} | ${money(i.pence)}${s.decoys.includes('disputed') && i === invoices[3] ? ' | query with their driver about a broken pallet: settled, no money off' : ''}` })),
    ...credits.map((c) => ({ t: c.t, line: `Credit note ${c.ref} | for invoice ${c.note} | -${money(c.pence)}` })),
    ...payments.map((p) => ({ t: p.t, line: `Payment ${p.ref} | pays ${p.pays!.join(' + ')}${credits.some((c) => p.pays!.includes(c.note!)) ? ', less the credit note' : ''} | -${money(p.pence)}` })),
  ].sort((a, b) => a.t - b.t || (a.line < b.line ? -1 : 1));
  const d = (t: number) => shortDay(t).slice(4).padEnd(6);
  let run = 0;
  const prompt = `I do the books at ${s.buyer}. Our supplier ${s.supplier} has sent this month’s statement and it doesn’t agree with our records. Before I pay anything, please find every mistake and tell me what we really owe them.

STATEMENT from ${s.supplier}
Customer: ${s.buyer}, account ${s.account}     Statement date: ${longDate(s.asAt)}     Terms: ${s.terms} days from the invoice date
Date | Reference | Details | Charge | Credit
${rows.map((r) => { run += r.pence; return `${d(r.t)} | ${r.ref} | ${r.what} | ${r.pence >= 0 ? money(r.pence) : ''} | ${r.pence < 0 ? money(-r.pence) : ''}`; }).join('\n')}
AMOUNT DUE: ${money(printed)}

OUR PURCHASE LEDGER for ${s.supplier} (typed in from the paper invoices, the credit notes and our bank statement, and checked: where the two disagree, this is right)
Date | Entry
${ledger.map((l) => `${d(l.t)} | ${l.line}`).join('\n')}

THE KINDS OF MISTAKE
- duplicate: the statement charges the same invoice (same reference and same order number) twice. Two different invoices for the same amount are not a duplicate.
- wrong_amount: the invoice is on both lists but the statement has a different amount.
- missing_payment: we paid it, and the statement does not show the payment.
- missing_credit: we hold a credit note that the statement does not show.
- missing_invoice: we hold an invoice that the statement does not charge.
- not_ours: the statement line names another customer’s account.
- not_received: the statement charges our account for an invoice we have no record of. Until they send a copy we do not owe it.
- bad_total: the AMOUNT DUE is not what the statement’s own lines add up to. Use the reference "TOTAL" for this one.
${s.decoys.includes('old_format') ? `Their system prints references with “/0” after the letters, so ${show(`${s.code}1234`)} on the statement is ${s.code}1234 on the invoice. Use our way of writing them.\n` : ''}
Answer with one JSON object in exactly this shape:
{"problems": {"<reference>": {"type": "<kind of mistake>", "amount": 0.00}}, "really_owed": 0.00, "due_now": 0.00}
- problems: one entry per mistake, by its reference as written in our ledger (or, if we have no record of it, as the invoice number would be written there). "amount" is what has to be added to the AMOUNT DUE to put that mistake right: a minus number if the mistake makes the statement too high.
- really_owed: the whole balance we owe once every mistake is put right.
- due_now: how much of that is due by the statement date: unpaid invoices in our ledger whose date plus ${s.terms} days is on or before ${longDate(s.asAt)}, less any credit notes against those same invoices.
Listing something that is not a mistake costs as much as missing a real one.
${ONE_JSON}`;
  // In a hurry: finds only the amounts that differ, trusts the printed total for the rest.
  const slip: Record<string, { type: string; amount: number }> = {};
  for (const i of wrong) slip[i.ref] = { type: 'wrong_amount', amount: pounds(problems[i.ref]!.amount) };
  if (s.decoys.includes('same_amount')) slip[invoices[4]!.ref] = { type: 'duplicate', amount: pounds(-invoices[4]!.pence) };
  if (lost) slip[lost.ref] = { type: 'missing_payment', amount: pounds(lost.pence) };
  const guess = printed + Object.values(slip).reduce((x, p) => x + Math.round(p.amount * 100), 0);
  return {
    id: s.id,
    prompt,
    reference: { problems: Object.fromEntries(Object.entries(problems).map(([k, v]) => [k, { type: v.type, amount: pounds(v.amount) }])), really_owed: pounds(owe), due_now: pounds(due) },
    careless: { problems: slip, really_owed: pounds(guess), due_now: pounds(guess) },
    notes: `[${s.difficulty}] ${rows.length} statement lines, ${ledger.length} ledger lines, ${Object.keys(problems).length} mistakes: ${Object.entries(problems).map(([k, v]) => `${k} ${v.type} ${money(v.amount)}`).join('; ')}. Statement ${money(printed)}, really owed ${money(owe)}, due now ${money(due)}.`,
  };
}

export function buildStatementCases(): BuiltCase[] {
  const at = (m: number, dd: number) => day(2026, m, dd);
  return [
    build({ id: 'c01', difficulty: 'easy', seed: 611, buyer: 'Clover Lane Nursery', account: 'CLN01', otherAccount: 'CLB07', supplier: 'Brackwater Cleaning Supplies', code: 'BCS', asAt: at(4, 30), terms: 30, invoices: 7, plant: ['duplicate', 'missing_payment'], decoys: [] }),
    build({ id: 'c02', difficulty: 'easy', seed: 612, buyer: 'The Tin Whistle café', account: 'TTW14', otherAccount: 'TTG02', supplier: 'Marram Coast Fish', code: 'MCF', asAt: at(5, 31), terms: 30, invoices: 7, plant: ['wrong_amount', 'missing_credit'], decoys: [] }),
    build({ id: 'c03', difficulty: 'easy', seed: 613, buyer: 'Penhallow Joinery', account: 'PEN22', otherAccount: 'PEM20', supplier: 'Oxbow Timber Merchants', code: 'OTM', asAt: at(6, 30), terms: 30, invoices: 8, plant: ['not_ours', 'wrong_amount'], decoys: ['same_amount'] }),
    build({ id: 'c04', difficulty: 'medium', seed: 624, buyer: 'Sundial Physiotherapy', account: 'SUN08', otherAccount: 'SUR80', supplier: 'Calloway Medical Supplies', code: 'CMS', asAt: at(7, 31), terms: 30, invoices: 12, plant: ['duplicate', 'missing_credit', 'not_received', 'wrong_amount'], decoys: ['same_amount'] }),
    build({ id: 'c05', difficulty: 'medium', seed: 625, buyer: 'Rook & Daughter Bakery', account: 'RDB03', otherAccount: 'RDP30', supplier: 'Tollgate Flour Mills', code: 'TFM', asAt: at(8, 31), terms: 28, invoices: 12, plant: ['missing_payment', 'missing_invoice', 'bad_total'], decoys: ['same_amount', 'lump_payment'] }),
    build({ id: 'c06', difficulty: 'medium', seed: 626, buyer: 'Greenfinch Garden Design', account: 'GGD11', otherAccount: 'GGB17', supplier: 'Hollins Stone & Aggregates', code: 'HSA', asAt: at(9, 30), terms: 30, invoices: 13, plant: ['not_ours', 'duplicate', 'wrong_amount', 'missing_payment'], decoys: ['old_format', 'disputed'] }),
    build({ id: 'c07', difficulty: 'hard', seed: 637, buyer: 'Harrowgate Lane Garage', account: 'HLG45', otherAccount: 'HLC54', supplier: 'Vickers Row Motor Factors', code: 'VRM', asAt: at(10, 31), terms: 30, invoices: 22, plant: ['duplicate', 'wrong_amount', 'wrong_amount', 'missing_payment', 'missing_credit', 'not_received', 'bad_total'], decoys: ['same_amount', 'lump_payment', 'old_format', 'disputed'] }),
    build({ id: 'c08', difficulty: 'hard', seed: 638, buyer: 'Saltbox Street Hotel', account: 'SSH19', otherAccount: 'SHS91', supplier: 'Ferndown Linen Hire', code: 'FLH', asAt: at(11, 30), terms: 45, invoices: 24, plant: ['not_ours', 'duplicate', 'wrong_amount', 'wrong_amount', 'missing_payment', 'missing_credit', 'missing_invoice'], decoys: ['same_amount', 'lump_payment', 'disputed'] }),
    build({ id: 'c09', difficulty: 'hard', seed: 639, buyer: 'Quarry Bank Electrical', account: 'QBE72', otherAccount: 'QBF27', supplier: 'Northmoor Cable & Fixings', code: 'NCF', asAt: at(3, 31), terms: 30, invoices: 27, plant: ['not_ours', 'not_received', 'duplicate', 'wrong_amount', 'wrong_amount', 'missing_payment', 'missing_credit', 'missing_invoice', 'bad_total'], decoys: ['same_amount', 'lump_payment', 'old_format', 'disputed'] }),
  ];
}
