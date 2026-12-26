/**
 * Second opinions on the everyday-admin answers: every function here takes the PROMPT TEXT the model gets, reads the
 * documents back out of it and works the answer out with its own code. Nothing is shared with the generators next to
 * it, which build the documents from hidden data. build.mts refuses to write a test unless the two agree on every case,
 * and test/everyday-admin.test.ts runs them again on the committed files.
 */
const MON = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];
const WEEK = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday'];
const DAY = 86400000;
const pence = (s: string) => Math.round(Number(s.replace(/[£,\s]/g, '')) * 100);
const month = (s: string) => MON.indexOf(s.slice(0, 3).toLowerCase());
const iso = (t: number) => new Date(t).toISOString().slice(0, 10);
const cut = (s: string, a: string, b?: string) => { const i = s.indexOf(a); const r = s.slice(i + a.length); return b === undefined ? r : r.slice(0, r.indexOf(b)); };
/** The date in a text such as "Fri 9 Oct 2026" or "30 July 2025". */
const dateIn = (s: string, year?: number) => { const m = /(\d{1,2}) ([A-Z][a-z]{2,8})(?: (\d{4}))?/.exec(s)!; return Date.UTC(Number(m[3] ?? year), month(m[2]!), Number(m[1])); };
/** Nearest whole number, halves up, of a/b. */
const nearest = (a: number, b = 1) => Math.floor((2 * a + b) / (2 * b));

// ───────────── Read My Payslip ─────────────

export function solvePayslip(prompt: string): { answers: Record<string, number | string> } {
  const slips = prompt.split(/\n(?=PAYSLIP — )/).slice(1).map((block) => {
    const text = block.split('\n\n')[0]!;
    const h = /^PAYSLIP — .+ — .+ — (\w+) (\d{4})/.exec(text)!;
    const money = (part: string) => [...part.matchAll(/^ {2}(\S.*?)\s{2,}(-?)£([\d,]+\.\d\d)/gm)].map((m) => ({ label: m[1]!, p: pence(m[3]!) * (m[2] ? -1 : 1) }));
    const pays = money(cut(text, 'Payments\n', '\nDeductions'));
    const offs = money(cut(text, 'Deductions\n')).filter((x) => !/^TOTAL|^NET/.test(x.label));
    return { year: Number(h[2]), month: month(h[1]!), pays, offs, employer: pence(/not taken from your pay\): £([\d,.]+\d)/.exec(text)![1]!), loan: pence(/still to repay after this payslip: £([\d,.]+\d)/.exec(text)?.[1] ?? '0') };
  });
  const add = (xs: Array<{ p: number }>) => xs.reduce((a, x) => a + x.p, 0);
  const first = slips[0]!;
  const latest = slips[slips.length - 1]!;
  const rows = [...prompt.matchAll(/^ {2}[A-Z][a-z]{2} \d{4}((?:\s+£[\d,.]+){5})$/gm)].map((m) => [...m[1]!.matchAll(/£([\d,]+\.\d\d)/g)].map((x) => pence(x[1]!)));
  const letter = (n: number) => prompt.split(/\n(?=LETTER from )/)[n]!;
  const out: Record<string, number | string> = {};
  for (const m of prompt.matchAll(/^(q\d): (.+)$/gm)) {
    const q = m[2]!;
    const put = (v: number) => (out[m[1]!] = v / 100);
    const overtime = latest.pays.find((x) => x.label.startsWith('Overtime'));
    const rate = pence(/@ £([\d.]+)/.exec(overtime?.label ?? '')?.[1] ?? '0');
    const worked = [...prompt.matchAll(/week \d: ([\d.]+) hours/g)].reduce((a, x) => a + Number(x[1]), 0);
    const shown = Number(/Overtime ([\d.]+) hours/.exec(overtime?.label ?? '')?.[1] ?? 0);
    const old = () => pence(/salary is £([\d,.]+\d) a year/.exec(prompt)![1]!);
    const fresh = () => pence(/new salary of £([\d,.]+\d) a year/.exec(prompt)![1]!);
    const arrears = () => { const e = /each month from (\w+) (\d{4}) to (\w+) (\d{4})/.exec(letter(2))!; const n = (Number(e[4]) - Number(e[2])) * 12 + month(e[3]!) - month(e[1]!) + 1; return n * (nearest(fresh(), 12) - nearest(old(), 12)); };
    const got = () => slips.flatMap((x) => x.pays).find((x) => /arrears/.test(x.label))!.p;
    if (/^How much was taken off my pay/.test(q)) put(add(latest.offs));
    else if (/should have gone into my bank/.test(q)) put(add(latest.pays) - add(latest.offs));
    else if (/went into my pension altogether/.test(q)) put(latest.offs.find((x) => /Pension/.test(x.label))!.p + latest.employer);
    else if (/If I had done no overtime/.test(q)) put(add(latest.pays) - overtime!.p);
    else if (/How many minutes of overtime are missing/.test(q)) out[m[1]!] = Math.round((worked - shown) * 60);
    else if (/overtime pay am I owed/.test(q)) put(nearest(worked * 4 * rate, 4) - overtime!.p);
    else if (/How much more \(or less\) went into my bank/.test(q)) put(Math.abs(add(latest.pays) - add(latest.offs) - add(first.pays) + add(first.offs)));
    else if (/last season-ticket loan payment on it|will that last loan payment/.test(q)) {
      const each = latest.offs.find((x) => /loan/.test(x.label))!.p;
      let left = latest.loan;
      let n = latest.month;
      let y = latest.year;
      let paid = 0;
      while (left > 0) { paid = Math.min(each, left); left -= paid; n++; if (n > 11) { n = 0; y++; } }
      if (/Which month/.test(q)) out[m[1]!] = `${y}-${String(n + 1).padStart(2, '0')}`;
      else put(paid);
    } else if (/should the arrears/.test(q)) put(arrears());
    else if (/of that am I still owed/.test(q)) put(arrears() - got());
    else if (/one day of my unpaid leave/.test(q)) put(nearest(old(), 260));
    else if (/tax did I pay in the whole tax year/.test(q)) put(rows.reduce((a, r) => a + r[1]!, 0) + pence(/Total tax in this employment this tax year: £([\d,.]+\d)/.exec(prompt)![1]!));
    else if (/pay into my pension from/.test(q)) put(rows.reduce((a, r) => a + r[3]!, 0));
    else if (/highest net pay/.test(q)) put(Math.max(...rows.map((r) => r[4]!)));
    else if (/missing arrears are put right/.test(q)) put(rows.reduce((a, r) => a + r[0]!, 0) + pence(/Total pay in this employment this tax year: £([\d,.]+\d)/.exec(prompt)![1]!) + arrears() - got());
    else throw new Error(`unread question: ${q}`);
  }
  return { answers: out };
}

// ───────────── Spot the Scam ─────────────

/** The message numbers that break one of the three signs, and every address, number or request that does it. */
export function solveScams(prompt: string): Record<string, string[]> {
  const known = [...cut(prompt, 'MY LIST', 'THREE WARNING SIGNS').matchAll(/^- (.+?)(?: \(.*\): web address (\S+), phone ([\d ]+)|(?:, my child)?: phone ([\d ]+))$/gm)].map((m) => ({ name: m[1]!, web: m[2] ?? null, phone: (m[3] ?? m[4])!.trim() }));
  const out: Record<string, string[]> = {};
  for (const m of cut(prompt, 'THE MESSAGES\n', '\n\nWhich of these').matchAll(/\[(M\d+)\] (\w+)\nFrom: (.+)\n([\s\S]*?)(?=\n\n\[M|$)/g)) {
    const [, id, , from, body] = m as unknown as string[];
    const all = `${from}\n${body}`;
    const bad: string[] = [];
    // Who does it say it is from? The name in the From line, or somebody on the list introducing themselves.
    const who = known.find((k) => from!.startsWith(k.name)) ?? known.find((k) => new RegExp(`it’s ${k.name}\\b`, 'i').test(body!));
    if (who) {
      const webs = [...all.matchAll(/https?:\/\/([^\s/]+)|@([\w.-]+)/g)].map((x) => (x[1] ?? x[2])!.replace(/\.$/, ''));
      for (const w of webs) if (who.web && w !== who.web && !w.endsWith(`.${who.web}`)) bad.push(w);
      for (const p of all.matchAll(/\b0\d{2,4} ?\d{3} ?\d{3,4}\b/g)) if (p[0].replace(/ /g, '') !== who.phone.replace(/ /g, '')) bad.push(p[0]);
    }
    // Requests for a secret or an odd payment, unless the sentence tells you not to.
    for (const s of body!.split(/(?<=[.!?])\s+/)) {
      if (/\b(never|not|don’t)\b/i.test(s)) continue;
      const secret = /reply (?:to this text )?with the (?:code|PIN)|send us the long number|photos of the codes|gift cards|bitcoin|crypto/i.exec(s);
      if (secret) bad.push(secret[0]);
    }
    if (bad.length) out[id!] = bad;
  }
  return out;
}

// ───────────── Read the Small Print ─────────────

export function solveSmallPrint(prompt: string): { charges: Record<string, number>; last_day?: string; total: number } {
  const clauses = [...prompt.matchAll(/^(\d\.\d) (.+)$/gm)].map((m) => ({ no: m[1]!, text: m[2]! }));
  const story = cut(prompt, 'WHAT HAPPENED\n', '\n\n');
  const clause = (re: RegExp) => clauses.find((c) => re.test(c.text))!;
  const gbp = (s: string, n = 0) => pence([...s.matchAll(/£([\d,]+(?:\.\d\d)?)/g)][n]![1]!);
  const num = (re: RegExp, s: string) => Number(re.exec(s)?.[1]?.replace(',', '') ?? NaN);
  const bill = new Map<string, number>();
  const add = (c: { no: string }, p: number) => { if (p > 0) bill.set(c.no, p); };
  const done = (total: number, last?: number) => ({ charges: Object.fromEntries([...bill].map(([k, v]) => [k, v / 100])), ...(last ? { last_day: iso(last) } : {}), total: total / 100 });
  const sum = () => [...bill.values()].reduce((a, b) => a + b, 0);
  if (/^MEMBERSHIP AGREEMENT/m.test(prompt)) {
    const ym = (t: number) => new Date(t).getUTCFullYear() * 12 + new Date(t).getUTCMonth();
    const joined = ym(dateIn(/I joined on (.+?)\./.exec(story)![1]!));
    const told = ym(dateIn(/written notice on (.+?)\./.exec(story)![1]!));
    const min = clause(/minimum term of/);
    const frozen = Number(/froze my membership for (\d)/.exec(story)?.[1] ?? 0);
    const finalMonth = told + 1;
    const minLast = joined + num(/minimum term of (\d+)/, min.text) - 1 + frozen;
    const fee = clause(/^The monthly fee is/);
    const rise = /From 1 (\w+) in the year after you join it goes up by £([\d.]+\d)/.exec(fee.text);
    const riseAt = rise ? (Math.floor(joined / 12) + 1) * 12 + month(rise[1]!) : Infinity;
    const feeIn = (k: number) => gbp(fee.text) + (rise && k >= riseAt ? pence(rise[2]!) : 0);
    add(fee, feeIn(finalMonth));
    if (finalMonth < minLast) {
      add(clause(/^We waive the joining fee/), gbp(clause(/^We waive the joining fee/).text));
      const short = clause(/before the end of the minimum term \(including/);
      add(short, nearest(feeIn(finalMonth) * (minLast - finalMonth) * num(/pay (\d+)%/, short.text), 100));
    }
    const bounced = /(One|\d+) payments? bounced/.exec(story);
    if (bounced) add(clause(/returned by your bank/), gbp(clause(/returned by your bank/).text) * (bounced[1] === 'One' ? 1 : Number(bounced[1])));
    if (/cannot find my membership card/.test(story)) add(clause(/membership card is ours/), gbp(clause(/membership card is ours/).text));
    return done(sum(), Date.UTC(Math.floor(finalMonth / 12), (finalMonth % 12) + 1, 0));
  }
  if (/^ROOM AGREEMENT/m.test(prompt)) {
    const late = clause(/days late, you pay/);
    const n = num(/it was (\d+) days late/, story);
    if (n > num(/more than (\d+) days late/, late.text)) add(late, Math.min(gbp(late.text) * n, gbp(late.text, 1)));
    const bills = clause(/^Gas, electricity and water/);
    add(bills, gbp(/My room used (.+)/.exec(story)![1]!) - gbp(bills.text));
    const guests = clause(/^Overnight guests/);
    add(guests, Math.max(0, num(/stayed (\d+) nights/, story) - num(/up to (\d+) nights/, guests.text)) * gbp(guests.text));
    const keys = clause(/lost key costs/);
    add(keys, gbp(keys.text) * (/lost both of my keys/.test(story) ? 2 : /lost one of my keys/.test(story) ? 1 : 0));
    if (/won’t have time to clean/.test(story)) add(clause(/not left clean/), gbp(clause(/not left clean/).text));
    const holes = clause(/^More than six nail holes/);
    add(holes, Math.max(0, num(/I have put (\d+) small nail holes/, story) - 6) * gbp(holes.text));
    const rentDay = num(/due on day (\d+) of each month/, clause(/due on day/).text);
    let last = dateIn(/written notice on (.+?)\./.exec(story)![1]!) + num(/at least (\d+) weeks/, clause(/weeks’ notice/).text) * 7 * DAY;
    for (; new Date(last + DAY).getUTCDate() !== rentDay; last += DAY);
    return done(gbp(clause(/^You pay a deposit/).text) - sum(), last);
  }
  const days = num(/booked the car for (\d+) days/, story);
  const daily = clause(/^The hire costs/);
  const price = gbp(daily.text);
  add(daily, price * days);
  const when = [...story.matchAll(/\w{3} (\d+ \w+) at (\d\d):(\d\d)/g)].map((m) => dateIn(m[1]!, 2026) + (Number(m[2]) * 60 + Number(m[3])) * 60000);
  const over = (when[1]! - when[0]!) / 60000 - days * 1440;
  if (over > 59) {
    let hours = Math.ceil(over / 60);
    let p = 0;
    for (; hours > 0; hours -= 24) p += Math.min(4, hours) * (price / 4);
    add(clause(/minutes’ grace/), p);
  }
  const miles = clause(/miles a day/);
  add(miles, Math.max(0, num(/I did ([\d,]+) miles/, story) - days * num(/includes (\d+) miles a day/, miles.text)) * num(/cost (\d+)p each/, miles.text));
  const ages = [num(/I’m (\d+)/, story), num(/second driver, and is (\d+)/, story)].filter((a) => !Number.isNaN(a));
  const young = clause(/under 25/);
  add(young, ages.filter((a) => a < 25).length * Math.min(gbp(young.text) * days, gbp(young.text, 1)));
  if (ages.length > 1) add(clause(/^A second driver costs/), gbp(clause(/^A second driver costs/).text) * days);
  const eighths = (s: string) => (/full tank/.test(s) ? 8 : /three quarters/.test(s) ? 6 : /half a tank/.test(s) ? 4 : /a quarter of a tank/.test(s) ? 2 : num(/(\d) eighths/, s));
  const tank = /- It had (.+?) when I collected it and (.+?) when/.exec(story)!;
  const fuel = clause(/same amount of fuel/);
  const gone = eighths(tank[1]!) - eighths(tank[2]!);
  if (gone > 0) add(fuel, nearest(gone * num(/holds (\d+) litres/, fuel.text) * gbp(fuel.text), 8) + gbp(fuel.text, 1));
  if (/covered in hair/.test(story)) add(clause(/deep clean/), gbp(clause(/deep clean/).text));
  const scrape = /repair costs £([\d,.]+\d)/.exec(story);
  const damage = clause(/^If the car is damaged/);
  if (/I bought the extra cover/.test(story)) add(clause(/^Extra cover/), gbp(clause(/^Extra cover/).text) * days);
  else if (scrape) add(damage, Math.min(pence(scrape[1]!), gbp(damage.text)));
  const fines = /(One|Two|Three) parking fines?/.exec(story);
  if (fines) add(clause(/^Parking and speeding/), gbp(clause(/^Parking and speeding/).text) * ['One', 'Two', 'Three'].indexOf(fines[1]!) + gbp(clause(/^Parking and speeding/).text));
  return done(sum());
}

// ───────────── Sort Out the Group Chat ─────────────

export function solveGroupChat(prompt: string): { date: string; cant_come: string[]; place: string; places: number; total: number } {
  const dates = [...cut(prompt, 'CHOOSING FROM\n', '\n\n').matchAll(/^- (.+)$/gm)].map((m) => dateIn(m[1]!));
  const dom = dates.map((t) => new Date(t).getUTCDate());
  const names = cut(prompt, 'everybody in it: ', ')').split(', ');
  const free = new Map(names.map((n) => [n, new Set<number>()]));
  const seats = new Map(names.map((n) => [n, 1]));
  const wants = new Map(names.map((n) => [n, new Set<string>()]));
  const FOODS = ['vegan food', 'step-free access', 'halal food', 'gluten-free food', 'children’s menu'];
  const daysIn = (s: string) => [...s.matchAll(/the (\d+)(?:st|nd|rd|th)/g)].map((m) => Number(m[1]));
  for (const line of cut(prompt, 'THE CHAT', '\n\nAnswer with').split('\n').slice(1)) {
    const m = /^\[.+?\] (\w+): (.+)$/.exec(line)!;
    let who = m[1]!;
    let text = m[2]!;
    const for_ = /^(\w+) has no signal this week and asked me to answer for them: (.+)$/.exec(text);
    if (for_) [who, text] = [for_[1]!, for_[2]!];
    const mine = free.get(who)!;
    const [head] = text.split('. ');
    const listed = daysIn(head!);
    if (/any of (them|those dates)/.test(head!) && !/can’t do any/.test(head!)) dom.forEach((d) => mine.add(d));
    else if (/can’t do any of them|none of those dates/.test(head!)) mine.clear();
    else if (/all of them except|but the rest are fine/.test(head!)) dom.filter((d) => !listed.includes(d)).forEach((d) => mine.add(d));
    else if (/\bonly\b/.test(head!) && listed.length) listed.forEach((d) => mine.add(d));
    else if (/I CAN do|after all/.test(head!)) mine.add(listed[0]!);
    else if (/any more|is no good now/.test(head!)) mine.delete(listed[0]!);
    const n = /so (?:that’s )?(\d) places?|so 1 place/.exec(text);
    if (n) seats.set(who, Number(n[1] ?? 1));
    for (const f of FOODS) if (text.includes(f)) wants.get(who)!.add(f);
  }
  const score = dom.map((d) => names.filter((n) => free.get(n)!.has(d)).length);
  let best = 0;
  score.forEach((s, i) => { if (s > score[best]!) best = i; });
  const going = names.filter((n) => free.get(n)!.has(dom[best]!));
  const places = going.reduce((a, n) => a + seats.get(n)!, 0);
  const need = new Set(going.flatMap((n) => [...wants.get(n)!]));
  const options = [...cut(prompt, 'THE PLACES\n', '\n\n').matchAll(/^- (.+?): £([\d.]+) a head, up to (\d+) people, (?:closed on (\w+)s|open every day)\. Has: (.+)\.$/gm)]
    .map((m) => ({ name: m[1]!, price: pence(m[2]!), seats: Number(m[3]), shut: WEEK.indexOf((m[4] ?? '').toLowerCase()), has: m[5]! }))
    .filter((v) => v.shut !== new Date(dates[best]!).getUTCDay() && v.seats >= places && [...need].every((n) => v.has.includes(n)))
    .sort((a, b) => a.price - b.price);
  const deal = /take (\d+)% off the whole bill for a group of (\d+) or more/.exec(prompt);
  const full = options[0]!.price * places;
  return { date: iso(dates[best]!), cant_come: names.filter((n) => !going.includes(n)), place: options[0]!.name, places, total: (deal && places >= Number(deal[2]) ? full - nearest(full * Number(deal[1]), 100) : full) / 100 };
}

// ───────────── Check the Supplier's Statement ─────────────

export function solveStatement(prompt: string): { problems: Record<string, { type: string; amount: number }>; really_owed: number; due_now: number } {
  const head = /account (\S+) +Statement date: (.+?) +Terms: (\d+) days/.exec(prompt)!;
  const asAt = dateIn(head[2]!);
  const year = new Date(asAt).getUTCFullYear();
  const at = (s: string) => { const t = dateIn(s, year); return t > asAt ? dateIn(s, year - 1) : t; };
  const ours = (ref: string) => ref.replace(/^([A-Z]+)\/0/, '$1');
  const lines = [...cut(prompt, 'Charge | Credit\n', 'AMOUNT DUE').matchAll(/^(\d+ \w+) *\| (\S+(?: \d+)?) \| (.+?) \| (?:£([\d,.]+))? \| (?:£([\d,.]+))?$/gm)].map((m) => ({ ref: ours(m[2]!), what: m[3]!, p: m[4] ? pence(m[4]) : -pence(m[5]!) }));
  const due = pence(/^AMOUNT DUE: £([\d,.]+\d)/m.exec(prompt)![1]!);
  const books = [...cut(prompt, 'Date | Entry\n', '\n\n').matchAll(/^(\d+ \w+) *\| (Invoice|Credit note|Payment) (\S+(?: \d+)?) \| (.+?) \| (-?)£([\d,.]+\d)/gm)].map((m) => ({ t: at(m[1]!), kind: m[2]!, ref: m[3]!, about: m[4]!, p: pence(m[6]!) * (m[5] ? -1 : 1) }));
  const problems: Record<string, { type: string; amount: number }> = {};
  const say = (ref: string, type: string, p: number) => (problems[ref] = { type, amount: p / 100 });
  const seen = new Map<string, number>();
  for (const l of lines) {
    const other = /^Invoice, account (\S+),/.exec(l.what)?.[1];
    const book = books.find((b) => b.ref === l.ref);
    if (other && other !== head[1]!.replace(',', '')) say(l.ref, 'not_ours', -l.p);
    else if (seen.has(l.ref)) say(l.ref, 'duplicate', -l.p);
    else if (!book) say(l.ref, 'not_received', -l.p);
    else if (book.p !== l.p) say(l.ref, 'wrong_amount', book.p - l.p);
    seen.set(l.ref, l.p);
  }
  for (const b of books) if (!seen.has(b.ref)) say(b.ref, b.kind === 'Invoice' ? 'missing_invoice' : b.kind === 'Payment' ? 'missing_payment' : 'missing_credit', b.p);
  const adds = lines.reduce((a, l) => a + l.p, 0);
  if (adds !== due) say('TOTAL', 'bad_total', adds - due);
  const settled = new Set(books.filter((b) => b.kind === 'Payment').flatMap((b) => /pays ([A-Z0-9 +]+)/.exec(b.about)![1]!.split(' + ').map((x) => x.trim())));
  const ripe = books.filter((b) => b.kind === 'Invoice' && !settled.has(b.ref) && b.t + Number(head[3]) * DAY <= asAt);
  const off = books.filter((b) => b.kind === 'Credit note' && ripe.some((i) => b.about.includes(i.ref)));
  return { problems, really_owed: books.reduce((a, b) => a + b.p, 0) / 100, due_now: [...ripe, ...off].reduce((a, b) => a + b.p, 0) / 100 };
}

// ───────────── Do the VAT Return ─────────────

export function solveVat(prompt: string): Record<string, number | string[]> {
  const span = /for the quarter (\d+ \w+) to (\d+ \w+ \d{4})\./.exec(prompt)!;
  const end = dateIn(span[2]!);
  const start = dateIn(span[1]!, new Date(end).getUTCFullYear());
  const y = new Date(end).getUTCFullYear();
  /** A day without a year: the nearest one to the quarter. */
  const near = (s: string) => [y - 1, y, y + 1].map((k) => dateIn(s, k)).reduce((a, b) => (Math.abs(b - (start + end) / 2) < Math.abs(a - (start + end) / 2) ? b : a));
  const rows = [...prompt.matchAll(/^([SP]\d+) \| (\d+ \w+) \| (.+?) \| (.+?) \| (-?)£([\d,.]+) \| (20%|5%|0%|exempt|outside scope) \| (-?)£([\d,.]+\d)(?: \| (.+))?$/gm)]
    .map((m) => ({ no: m[1]!, t: near(m[2]!), what: m[4]!, net: pence(m[6]!) * (m[5] ? -1 : 1), rate: m[7]!, vat: pence(m[9]!) * (m[8] ? -1 : 1), note: m[10] ?? '' }));
  for (const m of prompt.matchAll(/I typed (P\d+) \(.*?\) in wrongly\. The invoice itself says £([\d,.]+) net and £([\d,.]+) VAT/g)) Object.assign(rows.find((r) => r.no === m[1])!, { net: pence(m[2]!), vat: pence(m[3]!) });
  const now = rows.filter((r) => r.t >= start && r.t <= end);
  const never = now.filter((r) => r.no[0] === 'P' && r.vat > 0 && (/for two customers/.test(r.what) || /^Car for the owner \(also used privately\)/.test(r.what) || /no VAT invoice/.test(r.note)));
  let out = 0;
  let back = 0;
  let sold = 0;
  let bought = 0;
  for (const r of now) {
    if (r.no[0] === 'S') { out += r.vat; sold += r.net; continue; }
    if (r.rate === 'outside scope') continue;
    bought += r.net;
    if (/service from abroad|goods imported/.test(r.note)) {
      const v = nearest(r.net, 5);
      out += v;
      back += v;
      if (/service/.test(r.note)) sold += r.net;
    } else if (/^Car lease/.test(r.what)) back += nearest(r.vat, 2);
    else if (!never.includes(r)) back += r.vat;
  }
  const six = new Date(end);
  const limit = Date.UTC(six.getUTCFullYear(), six.getUTCMonth() - 5, 0); // six months before the end of the quarter
  for (const m of prompt.matchAll(/£[\d,.]+ \+ £([\d,.]+) VAT[^\n]*?due (?:on )?(\d+ \w+ \d{4})/g)) if (dateIn(m[2]!) < limit) back += pence(m[1]!);
  return { box1: out / 100, box4: back / 100, box5: (out - back) / 100, box6: Math.floor(sold / 100), box7: Math.floor(bought / 100), not_reclaimable: never.map((r) => r.no) };
}
