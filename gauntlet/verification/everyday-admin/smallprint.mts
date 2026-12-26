/**
 * Read the Small Print (life.small-print): an agreement an ordinary person has signed (a gym, a rented room, a hire
 * car), what then happened, and the question everyone asks too late: what will this cost me, and which clause says so?
 *
 * Each agreement is written from a handful of numbers; the charges follow from the clauses by whole-pence and
 * whole-day arithmetic. `solveSmallPrint` in solvers.mts reads the clauses back from the prompt and works the bill out
 * again on its own. The clause numbers are shuffled from case to case, and every agreement carries charges that do NOT
 * apply to what happened.
 */
import { money, pounds, Rng } from '../realworld-life/common.mts';
import { type BuiltCase, day, DAY, iso, longDate, ONE_JSON, shortDay } from './common.mts';

interface Clause { id: string; text: string }
/** Give every clause a number: sections in the given order, clauses numbered inside each. */
function numbered(sections: Array<[string, Clause[]]>, rng: Rng): { text: string; no: Record<string, string> } {
  const no: Record<string, string> = {};
  const text = sections
    .map(([title, clauses], i) => `${i + 1}. ${title.toUpperCase()}\n${rng.shuffle(clauses).map((c, j) => { no[c.id] = `${i + 1}.${j + 1}`; return `${i + 1}.${j + 1} ${c.text}`; }).join('\n')}`)
    .join('\n\n');
  return { text: text.replace(/\{(\w+)\}/g, (_m, id: string) => no[id]!), no };
}

/** The last day of the month `n` months after the month of t. */
const monthEnd = (t: number, n = 0) => { const d = new Date(t); return Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + n + 1, 0); };
const addMonths = (t: number, n: number) => { const d = new Date(t); return Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + n, d.getUTCDate()); };

function finish(id: string, difficulty: string, intro: string, agreement: string, story: string, ask: string, charges: Record<string, number>, rest: { last?: number; total: number }, slip: { charges: Record<string, number>; last?: number; total: number }, lastLabel: string | null, note: string): BuiltCase {
  const answer = (c: Record<string, number>, last: number | undefined, total: number) => ({ charges: Object.fromEntries(Object.entries(c).map(([k, v]) => [k, pounds(v)])), ...(lastLabel ? { [lastLabel]: iso(last!) } : {}), total: pounds(total) });
  const prompt = `${intro}

${agreement}

WHAT HAPPENED
${story}

${ask}

I only want to know what this agreement says and what it adds up to. Use the clauses exactly as written, and nothing that is not in them. Work each clause out as one sum and round only the result, to the nearest penny.
Answer with one JSON object in exactly this shape:
{"charges": {"<clause number>": 0.00}, ${lastLabel ? `"${lastLabel}": "YYYY-MM-DD", ` : ''}"total": 0.00}
"charges" has one entry for each clause that makes me pay something here, with the amount in pounds; leave out clauses that cost me nothing this time. Listing a charge that does not apply costs as much as missing one.
${ONE_JSON}`;
  return { id, prompt, reference: answer(charges, rest.last, rest.total), careless: answer(slip.charges, slip.last, slip.total), notes: `[${difficulty}] ${note} Charges: ${Object.entries(charges).map(([k, v]) => `${k} ${money(v)}`).join(', ')}${rest.last ? `; ${lastLabel} ${iso(rest.last)}` : ''}; total ${money(rest.total)}.` };
}

// ───────────── the gym ─────────────

interface Gym { id: string; difficulty: string; who: string; club: string; start: number; fee: number; min: number; joining: number; freeze: number; freezeMonths: number; card: number; lostCard: boolean; notice: number; short: number; rise: number; riseMonth: number; missed: number; missedFee: number }

function gym(g: Gym, seed: number): BuiltCase {
  const rng = new Rng(seed);
  // Notice runs to the end of the month after the month it is given in.
  const minEnd = monthEnd(g.start, g.min - 1 + g.freezeMonths);
  const last = Math.max(monthEnd(g.notice, 1), 0);
  const early = last < minEnd;
  const monthsShort = early ? (new Date(minEnd).getUTCFullYear() - new Date(last).getUTCFullYear()) * 12 + new Date(minEnd).getUTCMonth() - new Date(last).getUTCMonth() : 0;
  const riseFrom = Date.UTC(new Date(g.start).getUTCFullYear() + 1, g.riseMonth - 1, 1);
  const feeAt = (t: number) => (g.rise && t >= riseFrom ? g.fee + g.rise : g.fee);
  const doc = numbered([
    ['Joining', [
      { id: 'min', text: `Your membership starts on the date in your welcome email and has a minimum term of ${g.min} calendar months. The month you join counts as month 1, whatever day you join.` },
      { id: 'joining', text: `We waive the joining fee of ${money(g.joining)} for new members. If your membership ends before the end of the minimum term, for any reason, the joining fee becomes payable.` },
      { id: 'cooling', text: 'You may cancel within 14 days of joining and pay only for the days you have used, at £3.50 a day.' },
    ]],
    ['Paying', [
      { id: 'fee', text: `The monthly fee is ${money(g.fee)}, taken on the 1st of each month and never reduced for part of a month.${g.rise ? ` From 1 ${['January', 'February', 'March', 'April'][g.riseMonth - 1]} in the year after you join it goes up by ${money(g.rise)}.` : ''}` },
      { id: 'missed', text: `If a payment is returned by your bank we charge ${money(g.missedFee)} each time, as well as the payment itself.` },
      { id: 'classes', text: 'Classes marked “Premium” on the timetable cost £6.00 each and are paid for when you book.' },
    ]],
    ['Changing your membership', [
      { id: 'freeze', text: `You may freeze your membership for up to 3 whole months. While it is frozen you pay ${money(g.freeze)} a month instead of the monthly fee, and every frozen month adds one month to the minimum term.` },
      { id: 'guest', text: 'You may bring a guest twice a month. More visits than that cost £9.00 each.' },
    ]],
    ['Leaving', [
      { id: 'notice', text: 'To leave, you must tell us in writing. Your membership then ends on the last day of the calendar month AFTER the month in which we receive your notice, and the monthly fee is payable up to and including that month.' },
      { id: 'short', text: `If that date is before the end of the minimum term (including any months added under clause {freeze}), you must also pay ${g.short}% of what the remaining whole months of the minimum term would have cost, at the monthly fee in force on your last day.` },
      { id: 'card', text: `Your membership card is ours. If you do not hand it back by your last day we charge ${money(g.card)}.` },
    ]],
  ], rng);
  const charges: Record<string, number> = {};
  const n = doc.no;
  // Fees still to be taken: the 1st of every month after the notice, up to the last month.
  let fees = 0;
  for (let t = monthEnd(g.notice) + DAY; t <= last; t = addMonths(t, 1)) fees += feeAt(t);
  charges[n.fee!] = fees;
  if (g.missed) charges[n.missed!] = g.missed * g.missedFee;
  if (early) {
    charges[n.joining!] = g.joining;
    charges[n.short!] = Math.round((feeAt(last) * g.short * monthsShort) / 100);
  }
  if (g.lostCard) charges[n.card!] = g.card;
  const total = Object.values(charges).reduce((a, b) => a + b, 0);
  // In a hurry: one month's notice from today, no frozen months added, the joining fee and the price rise forgotten.
  const slip: Record<string, number> = { [n.fee!]: g.fee };
  if (g.lostCard) slip[n.card!] = g.card;
  if (g.missed) slip[n.missed!] = g.missedFee;
  const story = [
    `- I joined on ${longDate(g.start)}. The £${(g.joining / 100).toFixed(0)} joining fee was waived.`,
    ...(g.freezeMonths ? [`- I froze my membership for ${g.freezeMonths} whole month${g.freezeMonths > 1 ? 's' : ''} last year when I hurt my back, and paid the freeze fee at the time.`] : []),
    ...(g.missed ? [`- ${g.missed === 1 ? 'One payment' : `${g.missed} payments`} bounced this month because I changed banks. I have since paid the missing fee${g.missed > 1 ? 's' : ''}, but not whatever they charge for a payment that bounces.`] : []),
    `- They received my written notice on ${longDate(g.notice)}.`,
    g.lostCard ? '- I have looked everywhere and I cannot find my membership card, so I can’t hand it back.' : '- I handed my membership card in at reception with the notice.',
    `- I have already paid the monthly fee for ${longDate(g.notice).replace(/^\d+ /, '')}. I brought a friend along once and I have never been to a Premium class.`,
  ].join('\n');
  return finish(g.id, g.difficulty, `Hi, I’m ${g.who}. I want to leave ${g.club} and I’d like to know what it will cost me before they send the bill.`, `MEMBERSHIP AGREEMENT — ${g.club}\n\n${doc.text}`, story,
    'From the day they received my notice, what do I still have to pay, clause by clause, and in total? And what is the last day of my membership?', charges, { last, total }, { charges: slip, last: g.notice + 30 * DAY, total: Object.values(slip).reduce((a, b) => a + b, 0) }, 'last_day', `${early ? `Leaves ${monthsShort} months early.` : 'Past the minimum term.'}`);
}

// ───────────── the rented room ─────────────

interface Room { id: string; difficulty: string; who: string; street: string; rent: number; deposit: number; rentDay: number; notice: number; weeks: number; lateDays: number; lateFrom: number; latePerDay: number; lateCap: number; cleaning: number; clean: boolean; keys: number; keysLost: number; guests: number; guestFree: number; guestFee: number; bills: number; used: number; marks: number }

function room(r: Room, seed: number): BuiltCase {
  const rng = new Rng(seed);
  // Notice: N weeks, but the last day must be the day before a rent day.
  let last = r.notice + r.weeks * 7 * DAY;
  while (new Date(last + DAY).getUTCDate() !== r.rentDay) last += DAY;
  const doc = numbered([
    ['The room and the rent', [
      { id: 'rent', text: `The rent is ${money(r.rent)} a calendar month, due on day ${r.rentDay} of each month for the month ahead.` },
      { id: 'late', text: `If the rent is more than ${r.lateFrom} days late, you pay ${money(r.latePerDay)} for every day it is late, counting from day 1, up to ${money(r.lateCap)} for any one month’s rent.` },
      { id: 'bills', text: `Gas, electricity and water are included up to ${money(r.bills)} a month for your room. You pay anything above that.` },
    ]],
    ['Living here', [
      { id: 'guests', text: `Overnight guests are welcome for up to ${r.guestFree} nights in any calendar month. Each night beyond that costs ${money(r.guestFee)}.` },
      { id: 'keys', text: `You are given two keys. A lost key costs ${money(r.keys)} to replace.` },
      { id: 'pets', text: 'Pets are not allowed. If we have to treat the room for fleas we charge £85.00.' },
    ]],
    ['Your deposit', [
      { id: 'deposit', text: `You pay a deposit of ${money(r.deposit)}. When you leave we take off anything you owe under this agreement and give the rest back within 10 days of your last day.` },
      { id: 'wear', text: 'We do not charge for fair wear and tear: faded paint, worn carpet, and up to six small nail holes.' },
    ]],
    ['Leaving', [
      { id: 'notice', text: `You must give at least ${r.weeks} weeks’ notice in writing. The notice period starts the day after we receive it, and your last day must be the last day of a rent month (the day before a rent day). If the ${r.weeks} weeks run out on any other day, your last day is the next day that is.` },
      { id: 'cleaning', text: `If the room is not left clean we charge ${money(r.cleaning)}.` },
      { id: 'holes', text: 'More than six nail holes cost £4.00 for each hole beyond the sixth.' },
    ]],
  ], rng);
  const n = doc.no;
  const charges: Record<string, number> = {};
  if (r.lateDays > r.lateFrom) charges[n.late!] = Math.min(r.lateDays * r.latePerDay, r.lateCap);
  if (r.used > r.bills) charges[n.bills!] = r.used - r.bills;
  if (r.guests > r.guestFree) charges[n.guests!] = (r.guests - r.guestFree) * r.guestFee;
  if (r.keysLost) charges[n.keys!] = r.keysLost * r.keys;
  if (!r.clean) charges[n.cleaning!] = r.cleaning;
  if (r.marks > 6) charges[n.holes!] = (r.marks - 6) * 400;
  const owed = Object.values(charges).reduce((a, b) => a + b, 0);
  const slip: Record<string, number> = {};
  if (r.lateDays) slip[n.late!] = Math.max(0, r.lateDays - r.lateFrom) * r.latePerDay || r.latePerDay;
  if (r.guests) slip[n.guests!] = r.guests * r.guestFee;
  if (r.keysLost) slip[n.keys!] = r.keysLost * r.keys;
  if (r.marks) slip[n.holes!] = r.marks * 400;
  if (r.used > r.bills) slip[n.bills!] = r.used;
  const story = [
    `- My landlord received my written notice on ${shortDay(r.notice)} ${new Date(r.notice).getUTCFullYear()}.`,
    `- My rent is paid up to my last day. Last month it was ${r.lateDays} days late, though, and I haven’t paid anything extra for that yet.`,
    `- My room used ${money(r.used)} of gas, electricity and water last month. In every other month it was under the limit.`,
    `- My sister stayed ${r.guests} nights last month while her flat was being painted.`,
    r.keysLost ? `- I have lost ${r.keysLost === 1 ? 'one of my keys' : 'both of my keys'}.` : '- I still have both keys.',
    r.clean ? '- I will leave the room spotless.' : '- I am moving out on the morning train and I know I won’t have time to clean.',
    `- I have put ${r.marks} small nail holes in the wall for pictures, and the paint has faded where the sun comes in.`,
  ].join('\n');
  const c = finish(r.id, r.difficulty, `Hello, I’m ${r.who}. I’m moving out of ${r.street} and I want to know how much of my deposit I should get back.`, `ROOM AGREEMENT — ${r.street.replace(/^my room at /, '').replace(/^the /, '')}\n\n${doc.text}`, story,
    `What will be taken off my deposit, clause by clause? In "total" put the amount of my deposit I should get back. And what will my last day be?`, charges, { last, total: r.deposit - owed }, { charges: slip, last: r.notice + r.weeks * 7 * DAY, total: r.deposit - Object.values(slip).reduce((a, b) => a + b, 0) }, 'last_day', `Deposit ${money(r.deposit)}, ${money(owed)} taken off.`);
  return c;
}

// ───────────── the hire car ─────────────

interface Car { id: string; difficulty: string; who: string; place: string; from: number; fromHour: number; days: number; daily: number; backLate: number; milesFree: number; miles: number; perMile: number; ages: [number, number | null]; youngPerDay: number; youngCap: number; second: number; fuelOut: number; fuelBack: number; tank: number; litre: number; fuelFee: number; excess: number; damage: number; fines: number; fineFee: number; dirty: boolean; valet: number; cover: boolean; coverPerDay: number }

function car(c: Car, seed: number): BuiltCase {
  const rng = new Rng(seed);
  const doc = numbered([
    ['The hire', [
      { id: 'daily', text: `The hire costs ${money(c.daily)} a day. A day is 24 hours from the time you collect the car.` },
      { id: 'late', text: `You have 59 minutes’ grace when you bring the car back. After that each hour or part of an hour, counted from the time it was due, costs a quarter of the daily price, up to one full day’s price for each 24 hours.` },
      { id: 'miles', text: `The price includes ${c.milesFree} miles a day for each day booked, added together over the whole hire. Miles above that cost ${c.perMile}p each.` },
    ]],
    ['Drivers', [
      { id: 'young', text: `A driver who is under 25 on the day the hire starts pays a young-driver charge of ${money(c.youngPerDay)} for each day booked, up to ${money(c.youngCap)} for each young driver.` },
      { id: 'second', text: `A second driver costs ${money(c.second)} for each day booked.` },
      { id: 'abroad', text: 'Taking the car out of Great Britain costs £55.00 and needs our permission.' },
    ]],
    ['Bringing it back', [
      { id: 'fuel', text: `Bring the car back with the same amount of fuel. For each eighth of a tank missing we charge the fuel at £${(c.litre / 100).toFixed(2)} a litre (the tank holds ${c.tank} litres), plus one refuelling charge of ${money(c.fuelFee)}.` },
      { id: 'valet', text: `We charge ${money(c.valet)} if the car needs a deep clean (sand, pet hair, or stains). Ordinary dust and mud are fine.` },
    ]],
    ['If something goes wrong', [
      { id: 'damage', text: `If the car is damaged you pay the cost of the repair, but never more than ${money(c.excess)} for the whole hire.` },
      { id: 'cover', text: `Extra cover costs ${money(c.coverPerDay)} for each day booked. If you buy it before you drive away, clause {damage} does not apply and you pay nothing for damage.` },
      { id: 'fines', text: `Parking and speeding fines are sent to you to pay. We also charge ${money(c.fineFee)} for each fine we have to deal with.` },
    ]],
  ], rng);
  const n = doc.no;
  const charges: Record<string, number> = { [n.daily!]: c.daily * c.days };
  if (c.backLate > 59) {
    const hours = Math.ceil(c.backLate / 60);
    const per = c.daily / 4;
    charges[n.late!] = Math.floor(hours / 24) * c.daily + Math.min(c.daily, (hours % 24) * per);
  }
  const extra = c.miles - c.milesFree * c.days;
  if (extra > 0) charges[n.miles!] = extra * c.perMile;
  const young = c.ages.filter((a): a is number => a !== null && a < 25).length;
  if (young) charges[n.young!] = young * Math.min(c.youngCap, c.youngPerDay * c.days);
  if (c.ages[1] !== null) charges[n.second!] = c.second * c.days;
  const eighths = Math.max(0, c.fuelOut - c.fuelBack);
  if (eighths) charges[n.fuel!] = Math.round((eighths * c.tank * c.litre) / 8) + c.fuelFee;
  if (c.dirty) charges[n.valet!] = c.valet;
  if (c.cover) charges[n.cover!] = c.coverPerDay * c.days;
  else if (c.damage) charges[n.damage!] = Math.min(c.damage, c.excess);
  if (c.fines) charges[n.fines!] = c.fines * c.fineFee;
  const total = Object.values(charges).reduce((a, b) => a + b, 0);
  const slip = { ...charges };
  delete slip[n.late!];
  if (young) slip[n.young!] = young * c.youngPerDay * c.days;
  if (c.damage) slip[n.damage!] = c.damage;
  if (eighths) slip[n.fuel!] = Math.round((eighths * c.tank * c.litre) / 8);
  const tank = (e: number) => (e === 8 ? 'a full tank' : e === 4 ? 'half a tank' : e === 6 ? 'three quarters of a tank' : e === 2 ? 'a quarter of a tank' : `${e} eighths of a tank`);
  const due = c.from + c.days * DAY + c.fromHour * 3600000;
  const back = due + c.backLate * 60000;
  const at = (t: number) => `${shortDay(t)} at ${String(new Date(t).getUTCHours()).padStart(2, '0')}:${String(new Date(t).getUTCMinutes()).padStart(2, '0')}`;
  const story = [
    `- I booked the car for ${c.days} days and collected it on ${at(c.from + c.fromHour * 3600000)}. I brought it back on ${at(back)}.`,
    `- I did ${c.miles.toLocaleString('en-GB')} miles.`,
    `- I’m ${c.ages[0]}${c.ages[1] === null ? ' and I was the only driver.' : `. My partner drove too, as the second driver, and is ${c.ages[1]}.`} We stayed in Great Britain.`,
    `- It had ${tank(c.fuelOut)} when I collected it and ${tank(c.fuelBack)} when I brought it back.`,
    c.damage ? `- Somebody scraped the door in a car park. The garage says the repair costs ${money(c.damage)}.` : '- There is not a scratch on it.',
    c.cover ? '- I bought the extra cover at the desk before I drove away.' : '- I said no to the extra cover.',
    c.dirty ? '- The dog came with us and the back seat is covered in hair.' : '- It is a bit muddy round the wheels but otherwise clean.',
    c.fines ? `- ${c.fines === 1 ? 'One parking fine' : `${['', '', 'Two', 'Three'][c.fines]} parking fines`} went to the hire company. I have already paid the council.` : '- No fines.',
  ].join('\n');
  return finish(c.id, c.difficulty, `Hi, ${c.who} here. I’ve just brought back a hire car from ${c.place} and they are about to charge my card. I haven’t paid anything yet. What should the bill be?`, `CAR HIRE AGREEMENT — ${c.place}\n\n${doc.text}`, story,
    'What should they charge me, clause by clause, and in total?', charges, { total }, { charges: slip, total: Object.values(slip).reduce((a, b) => a + b, 0) }, null, `${Object.keys(charges).length} charges apply.`);
}

export function buildSmallPrintCases(): BuiltCase[] {
  return [
    gym({ id: 'c01', difficulty: 'easy', who: 'Marcus', club: 'Ridgeway Fitness', start: day(2025, 3, 10), fee: 3200, min: 12, joining: 2500, freeze: 500, freezeMonths: 0, card: 800, lostCard: true, notice: day(2026, 6, 18), short: 50, rise: 0, riseMonth: 1, missed: 0, missedFee: 1200 }, 9101),
    room({ id: 'c02', difficulty: 'easy', who: 'Ayesha', street: 'my room at 14 Larch Street', rent: 52000, deposit: 52000, rentDay: 1, notice: day(2026, 5, 6), weeks: 4, lateDays: 3, lateFrom: 5, latePerDay: 400, lateCap: 6000, cleaning: 7500, clean: false, keys: 1800, keysLost: 1, guests: 3, guestFree: 4, guestFee: 1200, bills: 6000, used: 5210, marks: 5 }, 9102),
    car({ id: 'c03', difficulty: 'easy', who: 'Joe', place: 'Harbour Car Hire', from: day(2026, 7, 3), fromHour: 9, days: 3, daily: 4200, backLate: 40, milesFree: 150, miles: 512, perMile: 18, ages: [34, null], youngPerDay: 1500, youngCap: 12000, second: 900, fuelOut: 8, fuelBack: 6, tank: 48, litre: 185, fuelFee: 1500, excess: 90000, damage: 0, fines: 0, fineFee: 3000, dirty: false, valet: 6500, cover: false, coverPerDay: 1200 }, 9103),
    gym({ id: 'c04', difficulty: 'medium', who: 'Bethan', club: 'The Mill Gym & Pool', start: day(2025, 9, 22), fee: 3650, min: 12, joining: 3000, freeze: 700, freezeMonths: 2, card: 1000, lostCard: false, notice: day(2026, 6, 30), short: 60, rise: 0, riseMonth: 1, missed: 1, missedFee: 1500 }, 9104),
    room({ id: 'c05', difficulty: 'medium', who: 'Tunde', street: 'my room at 80 Quarry Road', rent: 61500, deposit: 70000, rentDay: 15, notice: day(2026, 9, 17), weeks: 4, lateDays: 9, lateFrom: 5, latePerDay: 450, lateCap: 6000, cleaning: 8500, clean: true, keys: 2200, keysLost: 0, guests: 9, guestFree: 5, guestFee: 1400, bills: 7000, used: 8465, marks: 11 }, 9105),
    car({ id: 'c06', difficulty: 'medium', who: 'Magda', place: 'Kestrel Vehicle Rentals', from: day(2026, 8, 14), fromHour: 10, days: 5, daily: 4680, backLate: 135, milesFree: 120, miles: 744, perMile: 22, ages: [23, 26], youngPerDay: 1650, youngCap: 7000, second: 850, fuelOut: 8, fuelBack: 5, tank: 52, litre: 188, fuelFee: 1800, excess: 75000, damage: 31240, fines: 1, fineFee: 3500, dirty: false, valet: 7500, cover: false, coverPerDay: 1350 }, 9106),
    gym({ id: 'c07', difficulty: 'hard', who: 'Callum', club: 'Ironbridge Health Club', start: day(2025, 7, 30), fee: 4490, min: 18, joining: 4000, freeze: 850, freezeMonths: 3, card: 1250, lostCard: true, notice: day(2026, 7, 31), short: 40, rise: 380, riseMonth: 4, missed: 2, missedFee: 1650 }, 9107),
    room({ id: 'c08', difficulty: 'hard', who: 'Ngozi', street: 'the attic room, 5 Chapel Terrace', rent: 68750, deposit: 79300, rentDay: 7, notice: day(2026, 10, 9), weeks: 6, lateDays: 17, lateFrom: 7, latePerDay: 525, lateCap: 8000, cleaning: 9500, clean: false, keys: 2650, keysLost: 2, guests: 13, guestFree: 6, guestFee: 1375, bills: 8250, used: 11117, marks: 6 }, 9108),
    car({ id: 'c09', difficulty: 'hard', who: 'Yusra', place: 'Pennine Wheels', from: day(2026, 9, 11), fromHour: 8, days: 8, daily: 5240, backLate: 27 * 60 + 20, milesFree: 100, miles: 1163, perMile: 24, ages: [24, 22], youngPerDay: 1475, youngCap: 9500, second: 775, fuelOut: 7, fuelBack: 2, tank: 55, litre: 194, fuelFee: 2100, excess: 85000, damage: 112650, fines: 2, fineFee: 3850, dirty: true, valet: 8200, cover: false, coverPerDay: 1425 }, 9109),
  ];
}
