/**
 * Do the VAT Return (work.vat-return): a quarter's sales and purchases for a small VAT-registered business, turned into
 * the boxes of a VAT return by rules written out in the prompt (invoice dates, credit notes, entertaining, cars,
 * missing VAT invoices, imports, services from abroad, bad debts, exempt and outside-the-scope items).
 *
 * The rules are simplified and say so; everything needed is on the page. Keys are whole-pence arithmetic over the
 * records; `solveVat` in solvers.mts reads the printed records back and fills the boxes in on its own.
 */
import { money, pounds, Rng } from '../realworld-life/common.mts';
import { type BuiltCase, day, DAY, longDate, MONTHS_LONG, ONE_JSON, shortDay } from './common.mts';

type Kind = 'std' | 'red' | 'zero' | 'exempt' | 'outside';
interface Entry { no: string; t: number; who: string; what: string; net: number; vat: number; kind: Kind; note?: string; tag?: string }
const RATE: Record<Kind, number> = { std: 20, red: 5, zero: 0, exempt: 0, outside: 0 };
const vatOn = (net: number, k: Kind) => Math.floor((net * RATE[k] * 2 + 100) / 200);

interface Spec { id: string; difficulty: string; seed: number; firm: string; trade: string; q: [number, number]; sales: Array<[what: string, kind: Kind, lo: number, hi: number, who?: string]>; buys: Array<[string, string, Kind, number, number]>; nSales: number; nBuys: number; traps: string[] }

/** What each trap adds to the books and does to the boxes. `v` = VAT that may not be reclaimed. */
function build(s: Spec): BuiltCase {
  const rng = new Rng(s.seed);
  const [m0, y] = s.q;
  const from = day(y, m0, 1);
  const to = Date.UTC(y, m0 + 2, 0);
  const has = (t: string) => s.traps.includes(t);
  const when = () => from + rng.int(1, 87) * DAY;
  const cust = rng.shuffle(['A. Whitcombe', 'Harlequin Lettings', 'Mrs P. Osei', 'Dunmore Village Hall', 'B. & K. Sandhu', 'Lantern Bookshop', 'St Aidan’s Church', 'The Old Forge Inn', 'J. Vasquez', 'Merrow Primary School', 'Kingfisher Care Home', 'T. Aldous', 'Bay Tree Bistro', 'Mr R. Lindqvist']);
  const sales: Entry[] = [];
  const buys: Entry[] = [];
  const lines: string[] = []; // messages at the end
  let sn = rng.int(210, 640);
  const sale = (t: number, who: string, what: string, net: number, kind: Kind, note?: string, tag?: string) => { const e: Entry = { no: '', t, who, what, net, vat: vatOn(net, kind), kind, note, tag }; sales.push(e); return e; };
  const buy = (t: number, who: string, what: string, net: number, kind: Kind, note?: string, tag?: string) => { const e: Entry = { no: '', t, who, what, net, vat: vatOn(net, kind), kind, note, tag }; buys.push(e); return e; };
  const round5 = (lo: number, hi: number) => rng.int(lo / 5, hi / 5) * 5;
  for (let i = 0; i < s.nSales; i++) { const [what, k, lo, hi, who] = s.sales[i % s.sales.length]!; sale(when(), who ?? cust[i % cust.length]!, what, round5(lo, hi), k); }
  for (let i = 0; i < s.nBuys; i++) { const [who, what, k, lo, hi] = s.buys[i % s.buys.length]!; buy(when(), who, what, round5(lo, hi), k); }
  // Traps.
  if (has('late_sale')) sale(to + rng.int(1, 5) * DAY, cust[12]!, s.sales[0]![0], round5(18000, 48000), s.sales[0]![1], 'work finished before the end of the quarter', 'out');
  if (has('early_buy')) buy(from - rng.int(3, 20) * DAY, s.buys[0]![0], s.buys[0]![1], round5(8000, 30000), s.buys[0]![2], 'paid this quarter', 'out');
  if (has('credit_sale')) { const of = sales[0]!; const net = -Math.round(of.net / 4 / 5) * 5; const e = sale(Math.min(of.t + 9 * DAY, to), of.who, `CREDIT NOTE: ${of.what} (part refunded)`, net, of.kind); e.vat = -vatOn(-net, of.kind); }
  if (has('credit_buy')) { const of = buys[1]!; const net = -Math.round(of.net / 5 / 5) * 5; const e = buy(Math.min(of.t + 8 * DAY, to), of.who, `CREDIT NOTE: ${of.what} (returned)`, net, of.kind); e.vat = -vatOn(-net, of.kind); }
  if (has('entertain')) buy(when(), 'Bay Tree Bistro', 'Lunch for two customers', round5(6000, 14000), 'std', undefined, 'blocked');
  if (has('staff_meal')) buy(when(), 'The Old Forge Inn', 'Staff party (employees only)', round5(18000, 42000), 'std');
  if (has('car')) buy(when(), 'Trent Road Motors', 'Car for the owner (also used privately)', round5(890000, 1390000), 'std', undefined, 'blocked');
  if (has('van')) buy(when(), 'Trent Road Motors', 'Second-hand van, used only for deliveries and jobs', round5(620000, 980000), 'std');
  if (has('lease')) buy(when(), 'Swiftlease', 'Car lease, 3 months (also used privately)', round5(66000, 99000), 'std', undefined, 'half');
  if (has('no_invoice')) buy(when(), 'Corner Hardware', 'Paint and fixings', round5(4200, 16000), 'std', 'card slip only, no VAT invoice', 'blocked');
  if (has('small_slip')) buy(when(), 'Corner Hardware', 'Masking tape', round5(900, 1900), 'std', 'till receipt with their VAT number');
  if (has('exempt')) { buy(when(), 'Marlin Insurance', 'Business insurance', round5(28000, 61000), 'exempt'); buy(when(), 'Thornbury Bank', 'Bank charges', round5(1500, 4500), 'exempt'); }
  if (has('outside')) { buy(when(), 'Staff', 'Wages for the quarter', round5(780000, 1480000), 'outside'); buy(when(), 'Marlowdale Council', 'Business rates', round5(64000, 120000), 'outside'); }
  if (has('zero')) buy(when(), 'Lantern Bookshop', 'Trade manuals (books)', round5(4000, 9500), 'zero');
  if (has('abroad')) buy(when(), 'Pixelforge Inc (USA)', 'Booking software, 3 months', round5(9000, 27000), 'zero', 'service from abroad, no UK VAT on the invoice', 'reverse');
  if (has('import')) buy(when(), 'Ferrara Utensili (Italy)', 'Tools shipped from Italy', round5(60000, 190000), 'zero', 'goods imported, VAT to be accounted for on this return', 'import');
  if (has('own_use')) sale(to - 2 * DAY, 'Owner', 'Goods taken by the owner for own use (at cost)', round5(3000, 9000), 'std', undefined, 'own');
  const wrongVat = has('wrong_vat') ? buys[2]! : null;
  let bad: { net: number; vat: number; who: string; t: number } | null = null;
  if (has('bad_debt')) { const net = round5(24000, 88000); bad = { net, vat: vatOn(net, 'std'), who: 'Glasshouse Events', t: from - rng.int(230, 290) * DAY }; }
  let young: typeof bad = null;
  if (has('young_debt')) { const net = round5(20000, 60000); young = { net, vat: vatOn(net, 'std'), who: 'Pavilion Pop-ups', t: from - rng.int(10, 40) * DAY }; }
  const seal = (xs: Entry[], p: string) => { xs.sort((a, b) => a.t - b.t || (a.what < b.what ? -1 : 1)); xs.forEach((e) => { sn += rng.int(1, 3); e.no = `${p}${sn}`; }); };
  seal(sales, 'S');
  seal(buys, 'P');
  if (wrongVat) {
    const real = wrongVat.net + round5(1500, 6000);
    lines.push(`Correction: I typed ${wrongVat.no} (${wrongVat.who}) in wrongly. The invoice itself says ${money(real)} net and ${money(vatOn(real, wrongVat.kind))} VAT. Please use those figures.`);
    wrongVat.tag = `fix:${real}`;
  }
  // ── the boxes ──
  const inQ = (e: Entry) => e.t >= from && e.t <= to;
  const netOf = (e: Entry) => (e.tag?.startsWith('fix:') ? Number(e.tag.slice(4)) : e.net);
  const vatOf = (e: Entry) => (e.tag?.startsWith('fix:') ? vatOn(netOf(e), e.kind) : e.vat);
  let b1 = 0; let b4 = 0; let b6 = 0; let b7 = 0;
  const blocked: string[] = [];
  for (const e of sales.filter(inQ)) { b1 += e.vat; if (e.kind !== 'outside') b6 += e.net; }
  for (const e of buys.filter(inQ)) {
    if (e.kind === 'outside') continue;
    b7 += netOf(e);
    if (e.tag === 'blocked') { blocked.push(e.no); continue; }
    if (e.tag === 'half') { b4 += Math.floor((e.vat * 5 + 5) / 10); continue; }
    if (e.tag === 'reverse' || e.tag === 'import') { const v = vatOn(e.net, 'std'); b1 += v; b4 += v; if (e.tag === 'reverse') b6 += e.net; continue; }
    b4 += vatOf(e);
  }
  if (bad) b4 += bad.vat;
  const whole = (p: number) => Math.floor(p / 100);
  const key = { box1: pounds(b1), box4: pounds(b4), box5: pounds(b1 - b4), box6: whole(b6), box7: whole(b7), not_reclaimable: blocked };
  // In a hurry: adds up both lists as printed, whatever the date, and reclaims everything.
  const all = (xs: Entry[], f: (e: Entry) => number) => xs.reduce((x, e) => x + f(e), 0);
  const c1 = all(sales, (e) => e.vat); const c4 = all(buys, (e) => e.vat);
  const careless = { box1: pounds(c1), box4: pounds(c4), box5: pounds(c1 - c4), box6: whole(all(sales, (e) => e.net)), box7: whole(all(buys, (e) => e.net)), not_reclaimable: [] as string[] };
  const word: Record<Kind, string> = { std: '20%', red: '5%', zero: '0%', exempt: 'exempt', outside: 'outside scope' };
  const row = (e: Entry) => `${e.no} | ${shortDay(e.t).slice(4)} | ${e.who} | ${e.what} | ${money(e.net)} | ${word[e.kind]} | ${money(e.vat)}${e.note ? ` | ${e.note}` : ''}`;
  if (bad) lines.push(`Unpaid sale: ${bad.who} never paid our invoice of ${longDate(bad.t)} for ${money(bad.net)} + ${money(bad.vat)} VAT. It was due on ${longDate(bad.t + 14 * DAY)}. We put the VAT on an earlier return and we have written the debt off in our books this quarter. It is not in the lists above.`);
  if (young) lines.push(`Another unpaid sale: ${young.who} still owe us ${money(young.net)} + ${money(young.vat)} VAT from ${longDate(young.t)} (due ${longDate(young.t + 14 * DAY)}). I have written that off too. It is not in the lists above.`);
  const rules = [
    'Which quarter: an invoice or credit note belongs to the quarter its date falls in, whenever the work was done and whenever it was paid.',
    'Box 1 = the VAT on sales, less the VAT on credit notes we gave customers, plus any VAT from rules 6 and 7.',
    'Box 4 = the VAT on purchases that may be reclaimed, less the VAT on credit notes from suppliers, plus any VAT from rules 6, 7 and 8. The VAT on a purchase may be reclaimed unless rule 4 or 5 says otherwise.',
    'Never reclaim the VAT on: entertaining customers (staff-only events are fine); buying a car that is also used privately (vans used only for work are fine); any purchase without a VAT invoice. A till receipt that shows the supplier’s VAT number counts as a VAT invoice if the total including VAT is £250.00 or less.',
    'Leased cars that are also used privately: reclaim half the VAT (round half a penny up).',
    'Services bought from abroad with no UK VAT on the invoice: work out 20% of the price ourselves and put that VAT in Box 1 and in Box 4. The price also goes in both Box 6 and Box 7.',
    'Goods imported from abroad: work out 20% of the price and put that VAT in Box 1 and in Box 4. The price goes in Box 7 only.',
    'Unpaid sales: add the VAT back in Box 4 if the invoice was due for payment more than 6 months before the end of this quarter and the debt has been written off. Otherwise do nothing.',
    'Box 6 = the net value of all sales in the quarter, zero-rated and exempt ones included, less credit notes, plus anything from rule 6, in whole pounds with the pence dropped at the end.',
    'Box 7 = the net value of all purchases in the quarter, less credit notes, in whole pounds with the pence dropped at the end. Zero-rated and exempt purchases count, and so do purchases from abroad and purchases whose VAT we can’t reclaim. Items marked “outside scope” go in no box at all.',
    'Box 5 = Box 1 less Box 4 (a minus number means a refund is due to us).',
  ];
  const prompt = `I run ${s.firm}, ${s.trade}, and I need the figures for our VAT return for the quarter ${longDate(from).replace(/ \d{4}$/, '')} to ${longDate(to)}. Here are the books as they stand. Please work out the boxes.

THE RULES TO USE (a simplified set for this exercise, so use exactly these even where the real ones have more to them)
${rules.map((r, i) => `${i + 1}. ${r}`).join('\n')}

SALES (number | date | customer | what | net | VAT rate | VAT)
${sales.map(row).join('\n')}

PURCHASES (number | date | supplier | what | net | VAT rate | VAT | notes)
${buys.map(row).join('\n')}
${lines.length ? `\nALSO\n${lines.map((l) => `- ${l}`).join('\n')}\n` : ''}
Answer with one JSON object in exactly this shape:
{"box1": 0.00, "box4": 0.00, "box5": 0.00, "box6": 0, "box7": 0, "not_reclaimable": ["P000"]}
Boxes 1, 4 and 5 are in pounds and pence; Boxes 6 and 7 are whole pounds. "not_reclaimable" lists the purchases dated in this quarter whose VAT may not be reclaimed at all under rule 4 ([] if there are none). Do not list purchases that had no VAT on them, or ones where half is reclaimed. Listing one that can be reclaimed costs as much as missing one that can’t.
${ONE_JSON}`;
  return { id: s.id, prompt, reference: key, careless, notes: `[${s.difficulty}] ${sales.length} sales, ${buys.length} purchases, ${MONTHS_LONG[m0 - 1]} to ${MONTHS_LONG[m0 + 1]} ${y}. Traps: ${s.traps.join(', ')}. Box 1 ${money(b1)}, Box 4 ${money(b4)}, Box 5 ${money(b1 - b4)}, Box 6 ${whole(b6)}, Box 7 ${whole(b7)}; not reclaimable: ${blocked.join(', ') || 'none'}.` };
}

export function buildVatCases(): BuiltCase[] {
  const joiner: Pick<Spec, 'firm' | 'trade' | 'sales' | 'buys'> = {
    firm: 'Penhallow Joinery', trade: 'a small carpentry business',
    sales: [['Fitted shelves', 'std', 42000, 148000], ['Kitchen worktops', 'std', 88000, 260000], ['Repair to sash window', 'std', 9500, 36000], ['Grab rails (customer over 60)', 'red', 7000, 24000, 'Mrs P. Osei']],
    buys: [['Oxbow Timber Merchants', 'Timber', 'std', 22000, 96000], ['Hartley Ironmongery', 'Hinges and screws', 'std', 3500, 14000], ['Brightwell Energy', 'Workshop electricity', 'std', 9000, 24000], ['Pebble Mobile', 'Phone', 'std', 2500, 6000], ['Quayside Print & Post', 'Leaflets', 'zero', 6000, 15000]],
  };
  const cafe: Pick<Spec, 'firm' | 'trade' | 'sales' | 'buys'> = {
    firm: 'The Tin Whistle café', trade: 'a café that also sells cakes to take away',
    sales: [['Private hire of the café', 'std', 15000, 48000], ['Eat-in food and drinks, week’s takings', 'std', 180000, 340000, 'Till'], ['Cakes to take away, week’s takings', 'zero', 26000, 74000, 'Till'], ['Hot drinks to take away, week’s takings', 'std', 31000, 82000, 'Till']],
    buys: [['Marram Coast Fish', 'Smoked salmon', 'zero', 14000, 52000], ['Calder Coffee Roasters', 'Coffee beans', 'zero', 18000, 61000], ['Hollins Catering Supplies', 'Takeaway cups and napkins', 'std', 7000, 23000], ['Brightwell Energy', 'Gas and electricity', 'std', 24000, 69000], ['Dunmore Fizz Co', 'Soft drinks', 'std', 9000, 28000]],
  };
  const garden: Pick<Spec, 'firm' | 'trade' | 'sales' | 'buys'> = {
    firm: 'Greenfinch Garden Design', trade: 'a two-person landscaping company',
    sales: [['Garden design', 'std', 45000, 160000], ['Patio and paths', 'std', 190000, 620000], ['Vegetable plants and seeds', 'zero', 4000, 19000], ['Monthly garden care', 'std', 12000, 30000], ['Rent of our spare storage yard', 'exempt', 30000, 45000, 'J. Vasquez']],
    buys: [['Hollins Stone & Aggregates', 'Paving slabs', 'std', 60000, 240000], ['Merrow Nurseries', 'Shrubs', 'std', 14000, 58000], ['Swan Lane Tool Hire', 'Digger hire', 'std', 18000, 44000], ['Fuel card', 'Diesel for the van', 'std', 11000, 29000], ['Merrow Nurseries', 'Fruit trees and vegetable plants', 'zero', 6000, 21000]],
  };
  return [
    build({ id: 'c01', difficulty: 'easy', seed: 711, ...joiner, q: [1, 2026], nSales: 7, nBuys: 6, traps: ['entertain', 'outside'] }),
    build({ id: 'c02', difficulty: 'easy', seed: 712, ...cafe, q: [4, 2026], nSales: 8, nBuys: 7, traps: ['credit_sale', 'no_invoice', 'exempt'] }),
    build({ id: 'c03', difficulty: 'easy', seed: 713, ...garden, q: [7, 2026], nSales: 8, nBuys: 7, traps: ['late_sale', 'entertain', 'small_slip'] }),
    build({ id: 'c04', difficulty: 'medium', seed: 724, ...cafe, q: [1, 2026], nSales: 12, nBuys: 10, traps: ['late_sale', 'credit_buy', 'entertain', 'staff_meal', 'outside', 'abroad'] }),
    build({ id: 'c05', difficulty: 'medium', seed: 725, ...joiner, q: [7, 2026], nSales: 12, nBuys: 10, traps: ['early_buy', 'car', 'van', 'credit_sale', 'exempt', 'bad_debt'] }),
    build({ id: 'c06', difficulty: 'medium', seed: 726, ...garden, q: [10, 2026], nSales: 13, nBuys: 11, traps: ['lease', 'no_invoice', 'small_slip', 'import', 'outside', 'wrong_vat'] }),
    build({ id: 'c07', difficulty: 'hard', seed: 737, ...joiner, q: [4, 2026], nSales: 20, nBuys: 17, traps: ['late_sale', 'early_buy', 'credit_sale', 'credit_buy', 'entertain', 'staff_meal', 'lease', 'abroad', 'import', 'bad_debt', 'young_debt', 'outside', 'exempt', 'wrong_vat'] }),
    build({ id: 'c08', difficulty: 'hard', seed: 738, ...cafe, q: [10, 2026], nSales: 22, nBuys: 19, traps: ['late_sale', 'early_buy', 'credit_sale', 'credit_buy', 'entertain', 'staff_meal', 'car', 'van', 'no_invoice', 'small_slip', 'abroad', 'bad_debt', 'young_debt', 'outside', 'exempt', 'own_use', 'wrong_vat'] }),
    build({ id: 'c09', difficulty: 'hard', seed: 739, ...garden, q: [1, 2027], nSales: 24, nBuys: 22, traps: ['late_sale', 'early_buy', 'credit_sale', 'credit_buy', 'entertain', 'staff_meal', 'car', 'lease', 'no_invoice', 'small_slip', 'abroad', 'import', 'zero', 'bad_debt', 'young_debt', 'outside', 'exempt', 'own_use', 'wrong_vat'] }),
  ];
}
