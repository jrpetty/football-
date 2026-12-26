/**
 * Read My Payslip (life.payslip-reader): an ordinary person's payslips, contract notes, P60 and P45, and the questions
 * people really ask about them. Every figure on the page is built here from the pay data, every answer is worked out
 * from the same data in whole pence, and `solvePayslip` in solvers.mts works each answer out again from the prompt text.
 *
 * The questions are reading and arithmetic only: how tax or National Insurance is worked out is never asked.
 */
import { money, pounds, Rng } from '../realworld-life/common.mts';
import type { FieldSpec } from '../../src/scoring/verifiers/fields.ts';
import { ONE_ANSWER } from '../realworld-life/common.mts';
import { type BuiltCase, fullMonth, MONTHS_LONG } from './common.mts';

interface Line { label: string; pence: number; note?: string }
interface Slip { month: number; year: number; pays: Line[]; deductions: Line[]; employerPension: number; paidOn: string; loanLeft?: number; net?: number }

const sum = (xs: Line[]) => xs.reduce((s, x) => s + x.pence, 0);
const gross = (s: Slip) => sum(s.pays);
const taken = (s: Slip) => sum(s.deductions);
const net = (s: Slip) => gross(s) - taken(s);

/** Realistic tax and National Insurance for the month (never asked about: they are printed, not worked out). */
function taxAndNi(g: number): { tax: number; ni: number } {
  const tax = Math.max(0, Math.floor(((g - 104750) * 20) / 100));
  const ni = Math.max(0, Math.round(((Math.min(g, 418900) - 104800) * 8) / 100));
  return { tax: tax - (tax % 20), ni };
}

function slip(month: number, year: number, pays: Line[], o: { pensionPct: number; employerPct: number; extra?: Line[]; paidOn: string; loanLeft?: number }): Slip {
  const g = sum(pays);
  const pension = Math.round((g * o.pensionPct) / 100);
  const { tax, ni } = taxAndNi(g);
  return { month, year, pays, deductions: [{ label: 'PAYE tax', pence: tax }, { label: 'National Insurance', pence: ni }, { label: `Pension (you, ${o.pensionPct}%)`, pence: pension }, ...(o.extra ?? [])], employerPension: Math.round((g * o.employerPct) / 100), paidOn: o.paidOn, loanLeft: o.loanLeft };
}

function show(s: Slip, who: string, employer: string, hideNet = false): string {
  const row = (l: Line) => `  ${l.label.padEnd(34)}${money(l.pence).padStart(11)}${l.note ? `   ${l.note}` : ''}`;
  return [
    `PAYSLIP — ${employer} — ${who} — ${MONTHS_LONG[s.month - 1]} ${s.year} (paid ${s.paidOn})`,
    'Payments',
    ...s.pays.map(row),
    'Deductions',
    ...s.deductions.map(row),
    ...(hideNet ? ['  (the bottom of this page is torn off: the total deductions and net pay are missing)'] : [`  ${'TOTAL PAYMENTS'.padEnd(34)}${money(gross(s)).padStart(11)}`, `  ${'NET PAY (into your bank)'.padEnd(34)}${money(s.net ?? net(s)).padStart(11)}`]),
    `Employer’s pension contribution (paid on top, not taken from your pay): ${money(s.employerPension)}`,
    ...(s.loanLeft !== undefined ? [`Season-ticket loan still to repay after this payslip: ${money(s.loanLeft)}`] : []),
  ].join('\n');
}

interface Q { text: string; label: string; kind: FieldSpec['kind']; value: number | string; careless?: number | string; choices?: Record<string, string> }

function build(id: string, difficulty: string, intro: string, docs: string[], qs: Q[], note: string): BuiltCase {
  const prompt = `${intro}

${docs.join('\n\n')}

QUESTIONS
${qs.map((q, i) => `q${i + 1}: ${q.text}`).join('\n')}

These are questions about what the papers say and the sums that follow from them; I don’t need advice. Money is in pounds and pence.
Answer in this JSON format (money and whole numbers as plain numbers):
\`\`\`json
{"answers": {${qs.map((q, i) => `"q${i + 1}": ${q.kind === 'money' ? '0.00' : q.kind === 'int' ? '0' : q.kind === 'month' ? '"YYYY-MM"' : '"<letter>"'}`).join(', ')}}}
\`\`\`
${ONE_ANSWER}`;
  const fields: FieldSpec[] = qs.map((q, i) => ({ path: `answers.q${i + 1}`, label: q.label, kind: q.kind, value: q.value, ...(q.choices ? { choices: q.choices } : {}) }));
  const out = (pick: (q: Q) => number | string) => ({ answers: Object.fromEntries(qs.map((q, i) => { const v = pick(q); return [`q${i + 1}`, q.kind === 'money' ? pounds(v as number) : v]; })) });
  return { id, prompt, world: { fields }, reference: out((q) => q.value), careless: out((q) => q.careless ?? q.value), notes: `[${difficulty}] ${note} Answers: ${qs.map((q, i) => `q${i + 1} ${q.kind === 'money' ? money(q.value as number) : q.value}`).join(', ')}.` };
}

export function buildPayslipCases(): BuiltCase[] {
  const out: BuiltCase[] = [];
  const paidOn = (m: number, y: number) => {
    const d = new Date(Date.UTC(y, m - 1, 28));
    while (d.getUTCDay() % 6 === 0) d.setUTCDate(d.getUTCDate() - 1);
    return `${d.getUTCDate()} ${MONTHS_LONG[m - 1]!.slice(0, 3)}`;
  };

  // ── Easy: one payslip, and what it adds up to ────────────────────────────────────────────────
  const easy: Array<[string, string, string, number, number, number, number]> = [
    // id, who, employer, monthly basic, rate for overtime (pence an hour), overtime hours x 2, month (2026)
    ['c01', 'Farah Siddiqui', 'Lakeside Garden Centre Ltd', 198750, 1910, 13, 5],
    ['c02', 'Tomasz Wrona', 'Harbour Street Dental', 224500, 2160, 9, 6],
    ['c03', 'Efua Boateng', 'Pennybridge Primary Trust', 187320, 1785, 17, 9],
  ];
  for (const [id, who, employer, basic, rate, half, m] of easy) {
    const rng = new Rng(7100 + m);
    const ot = Math.round((rate * half) / 2);
    const club = rng.pick([350, 500, 250]);
    const s = slip(m, 2026, [{ label: 'Basic pay', pence: basic }, { label: `Overtime ${half / 2} hours @ ${money(rate)}`, pence: ot }], { pensionPct: 5, employerPct: 3, extra: [{ label: 'Staff social club', pence: club }], paidOn: paidOn(m, 2026) });
    const pension = s.deductions[2]!.pence;
    out.push(build(id, 'easy', `Hi, I’m ${who.split(' ')[0]} and this is my first proper payslip. The bottom of it got torn off, so can you help me work a few things out?`, [show(s, who, employer, true)], [
      { text: 'How much was taken off my pay in total this month (all the deductions added up)?', label: 'total deductions', kind: 'money', value: taken(s), careless: taken(s) - club },
      { text: 'So how much should have gone into my bank account?', label: 'net pay', kind: 'money', value: net(s), careless: net(s) + club },
      { text: 'How much went into my pension altogether this month, counting my money and my employer’s?', label: 'pension, both parts', kind: 'money', value: pension + s.employerPension, careless: pension },
      { text: 'If I had done no overtime, how much would my total payments (before any deductions) have been?', label: 'payments without overtime', kind: 'money', value: basic },
    ], 'One payslip; the totals are torn off.'));
  }

  // ── Medium: two months side by side, the contract, the timesheet, a loan ─────────────────────
  const medium: Array<[string, string, string, number, number, number, number, number]> = [
    // id, who, employer, hourly rate, contracted hours a month, worked overtime x4, paid overtime x4, second month
    ['c04', 'Dilys Morgan', 'Cwm Valley Couriers Ltd', 1342, 151, 50, 26, 4],
    ['c05', 'Hassan Karimi', 'Northfield Leisure Centre', 1295, 160, 42, 30, 7],
    ['c06', 'Bronagh Kelly', 'Quayside Print & Post', 1418, 143, 58, 34, 10],
  ];
  for (const [id, who, employer, rate, hours, workedQ, paidQ, m] of medium) {
    const rng = new Rng(7200 + m);
    const basic = rate * hours;
    const otRate = Math.round(rate * 1.5);
    const otPay = (q: number) => Math.round((otRate * q) / 4);
    const prevQ = rng.int(8, 20);
    const instal = rng.pick([6250, 7400, 5850]);
    const left = instal * rng.int(4, 7) + rng.int(11, 38) * 100;
    const mk = (mm: number, q: number, loanLeft: number) => slip(mm, 2026, [{ label: `Basic pay ${hours} hours @ ${money(rate)}`, pence: basic }, { label: `Overtime ${q / 4} hours @ ${money(otRate)}`, pence: otPay(q) }], { pensionPct: 4, employerPct: 6, extra: [{ label: 'Season-ticket loan', pence: instal }], paidOn: paidOn(mm, 2026), loanLeft });
    const a = mk(m - 1, prevQ, left + instal);
    const b = mk(m, paidQ, left);
    const more = Math.ceil(left / instal);
    const lastMonth = m + more;
    const missing = otPay(workedQ) - otPay(paidQ);
    out.push(build(id, 'medium', `Hello, ${who.split(' ')[0]} here. I’ve got my last two payslips and my own note of the overtime I did. Something looks off with the latest one.`, [
      show(a, who, employer),
      show(b, who, employer),
      `MY NOTES\n- Overtime I worked that belongs on the ${MONTHS_LONG[m - 1]} payslip (my manager signed it off): ${[Math.floor(workedQ / 3) / 4, Math.floor(workedQ / 3) / 4, (workedQ - 2 * Math.floor(workedQ / 3)) / 4].map((h, i) => `week ${i + 1}: ${h} hours`).join('; ')}.\n- Overtime is paid at time and a half, which is the rate printed on the payslip.\n- The season-ticket loan comes off every payslip at the same amount until it is cleared; the last payment is whatever is left.`,
    ], [
      { text: `How many minutes of overtime are missing from the ${MONTHS_LONG[m - 1]} payslip (the time I worked minus the time I was paid for)?`, label: 'missing overtime (minutes)', kind: 'int', value: (workedQ - paidQ) * 15, careless: (workedQ - paidQ) / 4 },
      { text: 'How much overtime pay am I owed for those missing hours, before any deductions? Work out the overtime pay for all the hours I worked, rounded to the nearest penny, then take off the overtime pay on the payslip.', label: 'overtime owed', kind: 'money', value: missing, careless: Math.round((rate * (workedQ - paidQ)) / 4) },
      { text: `How much more (or less) went into my bank in ${MONTHS_LONG[m - 1]} than in ${MONTHS_LONG[m - 2]}? Give the difference as a positive number.`, label: 'change in net pay', kind: 'money', value: Math.abs(net(b) - net(a)), careless: Math.abs(gross(b) - gross(a)) },
      { text: `How much was taken off my pay in ${MONTHS_LONG[m - 1]} in total (all the deductions added up)?`, label: 'total deductions', kind: 'money', value: taken(b), careless: b.deductions[0]!.pence + b.deductions[1]!.pence },
      { text: 'Which month’s payslip will have the last season-ticket loan payment on it?', label: 'last loan month', kind: 'month', value: fullMonth(2026, lastMonth), careless: fullMonth(2026, lastMonth - 1) },
      { text: 'How much will that last loan payment be?', label: 'last loan payment', kind: 'money', value: left - instal * (more - 1), careless: instal },
    ], 'Two payslips, a timesheet and a loan running down.'));
  }

  // ── Hard: a year of paper: P45, a pay rise paid late, unpaid leave, P60 ──────────────────────
  const hard: Array<[string, string, string, string, number, number, number, number, number, number]> = [
    // id, who, old employer, new employer, old salary, new salary (from which month), rise month, months late, unpaid days, how much the arrears are short
    ['c07', 'Oluwaseun Adebayo', 'Tidewater Books Ltd', 'Fellside Housing Association', 2748000, 2836800, 7, 2, 3, 3700],
    ['c08', 'Marged Pritchard', 'Castle Walk Opticians', 'Seven Sisters Veterinary Group', 3126000, 3264000, 8, 3, 2, 11500],
    ['c09', 'Kamil Zielinski', 'Brackenbury Bakes Ltd', 'Larkhill Community College', 2904000, 3000000, 9, 2, 4, 1850],
  ];
  for (const [id, who, oldFirm, newFirm, oldSalary, newSalary, rise, late, unpaid, short] of hard) {
    const rng = new Rng(7300 + rise);
    // Started the new job on 1 June 2026 after a P45 (April and May in the old job).
    const p45Pay = rng.int(410000, 468000);
    const p45Tax = Math.round((p45Pay - 209500) * 0.2) - (Math.round((p45Pay - 209500) * 0.2) % 20);
    const oldM = Math.round(oldSalary / 12);
    const newM = Math.round(newSalary / 12);
    const day = Math.round(oldSalary / 260);
    const paidRise = rise + late; // the payslip that finally has the new salary, with the arrears
    const arrears = (newM - oldM) * late;
    const unpaidMonth = rise + 1 === paidRise ? rise : rise + 1;
    const slips: Slip[] = [];
    for (let k = 6; k <= 15; k++) {
      const m = ((k - 1) % 12) + 1;
      const y = 2026 + (k > 12 ? 1 : 0);
      const pays: Line[] = [{ label: 'Basic pay', pence: k >= paidRise ? newM : oldM }];
      if (k === paidRise) pays.push({ label: `Pay rise arrears (${late} months)`, pence: arrears - short }); // planted: paid short
      if (k === unpaidMonth) pays.push({ label: `Unpaid leave ${unpaid} days`, pence: -day * unpaid });
      slips.push(slip(m, y, pays, { pensionPct: 5, employerPct: 7, paidOn: paidOn(m, y) }));
    }
    const at = (k: number) => slips[k - 6]!;
    const yearGross = slips.reduce((s, x) => s + gross(x), 0);
    const yearTax = slips.reduce((s, x) => s + x.deductions[0]!.pence, 0);
    const yearPension = slips.reduce((s, x) => s + x.deductions[2]!.pence, 0);
    const nm = (k: number) => `${MONTHS_LONG[(k - 1) % 12]} ${2026 + (k > 12 ? 1 : 0)}`;
    // The P60 agrees with the payslips except where the question is about the gap.
    const p60Tax = yearTax + p45Tax;
    const summary = slips.map((s) => `  ${`${MONTHS_LONG[s.month - 1]!.slice(0, 3)} ${s.year}`.padEnd(10)}${money(gross(s)).padStart(11)}${money(s.deductions[0]!.pence).padStart(11)}${money(s.deductions[1]!.pence).padStart(11)}${money(s.deductions[2]!.pence).padStart(11)}${money(net(s)).padStart(12)}`).join('\n');
    out.push(build(id, 'hard', `Hi, I’m ${who}. I changed jobs last summer, got a pay rise that arrived late, and took some unpaid leave. I’ve put all the paperwork for the tax year (6 April 2026 to 5 April 2027) below. Can you check a few things for me?`, [
      `P45 from ${oldFirm} — leaving date 29 May 2026\n  Total pay in this employment this tax year: ${money(p45Pay)}\n  Total tax in this employment this tax year: ${money(p45Tax)}`,
      `LETTER from ${newFirm}, 1 June 2026\n  Your salary is ${money(oldSalary)} a year, paid in 12 equal monthly payments (rounded to the nearest penny).\n  Unpaid leave: one day’s pay is the yearly salary ÷ 260, rounded to the nearest penny.`,
      `LETTER from ${newFirm}, ${nm(paidRise - 1)}\n  We are pleased to confirm your new salary of ${money(newSalary)} a year with effect from 1 ${nm(rise)}. It will first appear on your ${nm(paidRise)} payslip, together with the arrears for the months in between: the difference between your new and old monthly pay for each month from ${nm(rise)} to ${nm(paidRise - 1)}.`,
      show(at(unpaidMonth), who, newFirm),
      show(at(paidRise), who, newFirm),
      `ALL MY PAYSLIPS FROM ${newFirm}, one line each\n  ${'Month'.padEnd(10)}${'Payments'.padStart(11)}${'Tax'.padStart(11)}${'Nat. Ins.'.padStart(11)}${'Pension'.padStart(11)}${'Net pay'.padStart(12)}\n${summary}`,
      `P60 from ${newFirm} for the tax year to 5 April 2027\n  Pay in this employment: ${money(yearGross)}     Tax in this employment: ${money(yearTax)}\n  Pay in previous employment: ${money(p45Pay)}     Tax in previous employment: ${money(p45Tax)}\n  Total for the year: pay ${money(yearGross + p45Pay)}, tax ${money(p60Tax)}`,
    ], [
      { text: `How much should the arrears on the ${nm(paidRise)} payslip have been, going by the letters?`, label: 'arrears due', kind: 'money', value: arrears, careless: arrears - short },
      { text: 'How much of that am I still owed (before deductions)?', label: 'arrears still owed', kind: 'money', value: short, careless: 0 },
      { text: `How much was one day of my unpaid leave worth, by the letter of 1 June 2026?`, label: 'one unpaid day', kind: 'money', value: day, careless: Math.round(oldM / 20) },
      { text: 'How much tax did I pay in the whole tax year, in both jobs together?', label: 'tax for the year, both jobs', kind: 'money', value: p60Tax, careless: yearTax },
      { text: `How much did I pay into my pension from June 2026 to March 2027 (my own contributions only)?`, label: 'own pension for the year', kind: 'money', value: yearPension },
      { text: 'What was my highest net pay in a single month, among the payslips listed?', label: 'highest net pay', kind: 'money', value: Math.max(...slips.map(net)) },
      { text: 'If the missing arrears are put right, what will “Total for the year: pay” come to once they are added (both jobs)?', label: 'corrected total pay', kind: 'money', value: yearGross + p45Pay + short, careless: yearGross + p45Pay },
    ], `A P45, two letters, ten payslips and a P60; the arrears were paid ${money(short)} short.`));
  }
  return out;
}
