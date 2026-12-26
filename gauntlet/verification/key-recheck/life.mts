/**
 * Second opinions on the Everyday Life answer keys (tests/life/): each solver reads the PROMPT TEXT the model gets
 * and works the answer out again with code that shares nothing with the generators in ../realworld-life/.
 * Where prose is too free to parse (loans, phone deals) the figures were read off the prompt by a person and typed
 * in below; `test/real-world-keys.test.ts` also checks that the loan figures typed here are the ones in the prompt.
 */

// ───────────── small exact tools ─────────────

const p = (s: string) => Math.round(Number(s.replace(/[£,]/g, '')) * 100);
const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const DAY = 86400000;
const gcd = (a: bigint, b: bigint): bigint => (b ? gcd(b, a % b) : a < 0n ? -a : a);
/** A running sum of exact fractions. */
class Frac {
  n = 0n;
  d = 1n;
  add(n: number | bigint, d: number | bigint = 1): this {
    const a = BigInt(n);
    const b = BigInt(d);
    this.n = this.n * b + a * this.d;
    this.d *= b;
    const g = gcd(this.n, this.d) || 1n;
    this.n /= g;
    this.d /= g;
    return this;
  }
  round(): number {
    const neg = this.n < 0n;
    const x = neg ? -this.n : this.n;
    const r = Number((2n * x + this.d) / (2n * this.d));
    return neg ? -r : r;
  }
}

// ───────────── Splitting the Bills ─────────────

export function solveBills(prompt: string): { balances: Record<string, number>; transfers: Array<{ from: string; to: string; amount: number }> } {
  const span = /settle up for \w+ (\d+ \w+) to \w+ (\d+ \w+) (\d{4})/.exec(prompt)!;
  const year = Number(span[3]);
  const date = (s: string) => {
    const m = /(\d+) (\w{3})/.exec(s)!;
    return Date.UTC(year, MON.indexOf(m[2]!), Number(m[1]));
  };
  const from = date(span[1]!);
  const to = date(span[2]!);
  const range = (s: string): [number, number] => {
    const [a, b] = s.split('–');
    return [date(a!), date(b!)];
  };
  interface P { name: string; room: number; live: [number, number]; studentUntil: number; netflix: boolean; away: [number, number] | null }
  const people: P[] = [];
  for (const line of prompt.slice(prompt.indexOf('Name | Room'), prompt.indexOf('A day counts')).split('\n').slice(1).filter(Boolean)) {
    const c = line.split(' | ');
    const until = /until \w+ (\d+ \w+)/.exec(c[3]!);
    people.push({
      name: c[0]!, room: Number(/(\d+) m²/.exec(c[1]!)![1]), live: range(c[2]!),
      studentUntil: !/^yes/.test(c[3]!) ? 0 : until ? date(until[1]!) : Infinity,
      netflix: c[4]!.startsWith('yes'), away: c[5] && c[5].includes('–') ? range(c[5]) : null,
    });
  }
  const bal = new Map(people.map((x) => [x.name, new Frac()]));
  const paid = (who: string, pence: number) => bal.get(who)!.add(pence);
  const owes = (who: string, n: number | bigint, d: number | bigint) => bal.get(who)!.add(-BigInt(n), d);
  const has = (r: [number, number], t: number) => t >= r[0] && t <= r[1];
  const inMonth = (t: number) => new Date(Date.UTC(new Date(t).getUTCFullYear(), new Date(t).getUTCMonth() + 1, 0)).getUTCDate();
  const rent0 = p(/Rent is £([\d,.]+) a/.exec(prompt)![1]!);
  const rise = /put the rent up to £([\d,.]+) a month from 1 (\w+)/.exec(prompt);
  const landlordPayer = /- (\w+) paid the landlord/.exec(prompt)![1]!;
  const orders = new Map([.../standing order on the 1st[^:]*: ([^\n]*)\./.exec(prompt)![1]!.matchAll(/(\w+) £([\d,]+\.\d\d)/g)].map((m) => [m[1]!, p(m[2]!)]));
  const bb = /Broadband is £([\d.]+)/.exec(prompt);
  const bbPayer = /- (\w+) paid the broadband/.exec(prompt)?.[1];
  const nf = /Netflix is £([\d.]+)/.exec(prompt);
  const nfRise = /Netflix put the price up to £([\d.]+) from the (\w+) charge/.exec(prompt);
  const nfPayer = /Netflix is on (\w+)’s card/.exec(prompt)?.[1];
  const ct = /Council tax is £([\d.]+) a day/.exec(prompt);
  const ctPayer = /- (\w+) paid the council tax/.exec(prompt)?.[1];
  for (let t = from; t <= to; t += DAY) {
    const d = new Date(t);
    const here = people.filter((x) => has(x.live, t));
    const dim = inMonth(t);
    const rent = rise && d.getUTCMonth() >= MON.indexOf(rise[2]!) ? p(rise[1]!) : rent0;
    const area = here.reduce((s, x) => s + x.room, 0);
    for (const x of here) owes(x.name, rent * x.room, dim * area);
    paid(landlordPayer, 0);
    bal.get(landlordPayer)!.add(rent, dim);
    if (bb) {
      for (const x of here) owes(x.name, p(bb[1]!), dim * here.length);
      bal.get(bbPayer!)!.add(p(bb[1]!), dim);
    }
    if (d.getUTCDate() === 1) {
      for (const x of here) if (orders.has(x.name)) {
        paid(x.name, orders.get(x.name)!);
        paid(landlordPayer, -orders.get(x.name)!);
      }
      if (nf) {
        const fee = nfRise && d.getUTCMonth() >= MON.indexOf(nfRise[2]!) ? p(nfRise[1]!) : p(nf[1]!);
        const share = here.filter((x) => x.netflix);
        for (const x of share) owes(x.name, fee, share.length);
        paid(nfPayer!, share.length ? fee : 0);
      }
    }
    if (ct) {
      const non = here.filter((x) => t > x.studentUntil);
      const tax = p(ct[1]!);
      if (non.length === 1) {
        owes(non[0]!.name, tax * 3, 4);
        bal.get(ctPayer!)!.add(tax * 3, 4);
      } else if (non.length) {
        for (const x of non) owes(x.name, tax, non.length);
        paid(ctPayer!, tax);
      }
    }
  }
  // Energy bills, with any correction in the closing note.
  const tail = prompt.slice(prompt.indexOf('BILLS AND WHO PAID'));
  for (const m of tail.matchAll(/- (?:Electricity and gas|Gas and electricity|Electricity|Energy), (\d+ \w+) – (\d+ \w+): £([\d,.]+), paid by (\w+)/g)) {
    let amount = p(m[3]!);
    const fix = new RegExp(`the ${m[1]!.split(' ')[1]}.${m[2]!.split(' ')[1]} (?:energy )?bill[^\\n]*?(?:real amount is|final bill was) £([\\d,.]+\\d)`).exec(tail);
    if (fix) amount = p(fix[1]!);
    paid(m[4]!, amount);
    const a = date(m[1]!);
    const b = date(m[2]!);
    const n = Math.round((b - a) / DAY) + 1;
    for (let t = a; t <= b; t += DAY) {
      const here = people.filter((x) => has(x.live, t));
      for (const x of here) owes(x.name, amount, n * here.length);
    }
  }
  const boiler = /invoice was £([\d.]+); the landlord covered £([\d.]+) and (\w+) paid the engineer the rest\. (\w+) admits/.exec(prompt);
  if (boiler) {
    const net = p(boiler[1]!) - p(boiler[2]!);
    paid(boiler[3]!, net);
    owes(boiler[4]!, net, 1);
  }
  for (const m of tail.matchAll(/- (\w+) already sent (\w+) £([\d,.]+)/g)) {
    paid(m[1]!, p(m[3]!));
    paid(m[2]!, -p(m[3]!));
  }
  // The shopping log.
  const lines = [...prompt.matchAll(/^(\d+) \| \w+ (\d+ \w+) \| (\w+) \| [^|]+ \| (-?)£([\d.]+) \| (.+)$/gm)];
  const dates = new Map(lines.map((m) => [m[1]!, date(m[2]!)]));
  for (const m of lines) {
    const amount = p(m[5]!) * (m[4] ? -1 : 1);
    const how = m[6]!;
    if (how.startsWith('personal')) continue;
    const ref = /refund of line (\d+)/.exec(how);
    const t = ref ? dates.get(ref[1]!)! : dates.get(m[1]!)!;
    const who = how.startsWith('household') ? people.filter((x) => has(x.live, t) && !(x.away && has(x.away, t))).map((x) => x.name) : how.replace(/ \(.*/, '').split(', ');
    paid(m[3]!, amount);
    for (const w of who) owes(w, amount, who.length);
  }
  const balances = Object.fromEntries(people.map((x) => [x.name, bal.get(x.name)!.round()]));
  const left = { ...balances };
  const transfers: Array<{ from: string; to: string; amount: number }> = [];
  for (;;) {
    const names = Object.keys(left).sort();
    const debtor = names.reduce((a, b) => (left[b]! < left[a]! ? b : a));
    const creditor = names.reduce((a, b) => (left[b]! > left[a]! ? b : a));
    const amount = Math.min(-left[debtor]!, left[creditor]!);
    if (amount <= 0) break;
    transfers.push({ from: debtor, to: creditor, amount });
    left[debtor]! += amount;
    left[creditor]! -= amount;
  }
  return { balances, transfers };
}

// ───────────── Cheapest Deal ─────────────

/** Energy cases: usage table and tariff table read from the prompt; totals in hundredths of a penny until each month is rounded. */
export function solveEnergy(prompt: string): Record<string, number> {
  const usage = [...prompt.matchAll(/^(\w+) (\d{4}) \((\d+) days\) \| (\d+)(?: \| (\d+))?(?: \| (\d+)%)?$/gm)].map((m) => {
    const hasGas = /\| Gas/.test(prompt);
    return { ym: Number(m[2]) * 12 + MON.indexOf(m[1]!.slice(0, 3)), days: Number(m[3]), kwh: { Electricity: Number(m[4]), Gas: hasGas ? Number(m[5]) : 0 }, night: Number(m[6] ?? 0) };
  });
  const out: Record<string, number> = {};
  let block = prompt.slice(prompt.indexOf('THE TARIFFS'), prompt.indexOf('HOW TO WORK'));
  // The only correction in the set (e06): the tracker's 25.90p belongs to July–September 2028, not April–June.
  if (/that 25\.90p\/kWh is for July–September 2028; April–June 2028 stays/.test(prompt)) block = block.replace(/(C\. Quarterly Tracker[\s\S]*?Electricity:[^\n]*?Jul 2028–Sep 2028 )[\d.]+p/, (_all, head: string) => `${head}25.90p`);
  const h = (s: string) => Math.round(Number(s) * 100); // pence → hundredths of a penny
  for (const t of block.split(/\n(?=[A-E]\. )/).slice(1)) {
    const vat = /EXCLUDE VAT/.test(t) ? 105 : 100;
    let total = 0;
    for (const fuel of ['Electricity', 'Gas'] as const) {
      const line = new RegExp(`${fuel}: ([^\\n]+)`).exec(t);
      if (!line) continue;
      const parts = line[1]!.split('; ').map((s) => {
        const span = /^(\w{3}) (\d{4})–(\w{3}) (\d{4}) /.exec(s);
        const rate = /(?:day )?([\d.]+)p\/kWh/.exec(s)!;
        const night = /night ([\d.]+)p\/kWh/.exec(s);
        return { a: span ? Number(span[2]) * 12 + MON.indexOf(span[1]!) : 0, b: span ? Number(span[4]) * 12 + MON.indexOf(span[3]!) : Infinity, day: h(rate[1]!), night: night ? h(night[1]!) : null, standing: h(/standing charge ([\d.]+)p/.exec(s)![1]!) };
      });
      for (const u of usage) {
        const r = parts.find((x) => u.ym >= x.a && u.ym <= x.b)!;
        // hundredths of a penny × 100 (percent shares) × 100 (VAT percent)
        const kwh = u.kwh[fuel];
        const energy = r.night === null ? kwh * 100 * r.day : kwh * u.night * r.night + kwh * (100 - u.night) * r.day;
        const x = (energy + u.days * r.standing * 100) * vat;
        total += Math.floor((2 * x + 1e6) / 2e6);
      }
    }
    const months = usage.length;
    const off = /£([\d.]+) off every month/.exec(t);
    if (off) total -= p(off[1]!) * months;
    const cash = /£(\d+) cashback/.exec(t);
    if (cash) total -= p(cash[1]!);
    const exit = /Exit fee £(\d+) per fuel.*if you leave before the (\d+) months/.exec(t);
    if (exit && months < Number(exit[2])) total += p(exit[1]!) * (/Gas:/.test(t) ? 2 : 1);
    out[t[0]!] = total;
  }
  return out;
}

/** Phone cases: figures read off the prompt by a person. `start` = calendar month (1–12) of bill 1; amounts in pence. */
interface Phone { start: number; once: number; monthly: number; rise?: number; promo?: [months: number, share: number]; perDay?: number[]; lines?: number }
const phone = (o: Phone, days: number[]): number => {
  let total = o.once + (o.perDay ?? []).reduce((s, d, i) => s + d * days[i]!, 0);
  let rises = 0;
  for (let m = 1; m <= 24; m++) {
    if ((o.start + m - 2) % 12 === 3 && m > 1) rises++;
    const bill = o.monthly + rises * (o.rise ?? 0);
    total += o.promo && m <= o.promo[0] ? bill * o.promo[1] : bill;
  }
  return total;
};
export const PHONE: Record<string, Record<string, number>> = {
  m01: { A: phone({ start: 1, once: 3000, monthly: 4200 }, []), B: phone({ start: 1, once: 69900, monthly: 1200 }, []), C: phone({ start: 1, once: 71900, monthly: 1050 }, []) },
  m02: { A: phone({ start: 11, once: 4900, monthly: 3800, rise: 180 }, []), B: phone({ start: 11, once: 62900, monthly: 1500, rise: 150, promo: [6, 0.5] }, []), C: phone({ start: 11, once: 48900, monthly: 1900 }, []) },
  // days: EU 4+5+3, USA 6+5
  m03: { A: phone({ start: 3, once: 0, monthly: 5400, rise: 200 }, []), B: phone({ start: 3, once: 9900, monthly: 4100, rise: 150, perDay: [225, 600] }, [12, 11]), C: phone({ start: 3, once: 74900, monthly: 1400, rise: 100, perDay: [0, 500] }, [12, 11]), D: phone({ start: 3, once: 74900, monthly: 800, perDay: [200, 750] }, [12, 11]) },
  // three people: 7 days in Majorca and 10 in Lisbon each (the note at the end moves the Florida trip to Lisbon)
  m04: { A: phone({ start: 9, once: 6000, monthly: (4500 + 1800) * 0.8, rise: 450, perDay: [0, 500] }, [51, 0]), B: phone({ start: 9, once: 79900, monthly: 3300, rise: 300, promo: [6, 0.5] }, []), C: phone({ start: 9, once: 0, monthly: 7800, perDay: [250, 600] }, [51, 0]) },
  // EU 3 + 4 days, rest of world 9 + 5; option D charges only the trips after month 12 (4 and 5 days)
  m05: { A: phone({ start: 2, once: 2900 - 12000 + 24 * 700, monthly: 4700, rise: 200, perDay: [0, 600] }, [7, 14]), B: phone({ start: 2, once: 8900, monthly: 1100, rise: 100, promo: [3, 0], perDay: [200, 500] }, [7, 14]), C: phone({ start: 2, once: 67900 - 15000, monthly: 1300 }, []), D: phone({ start: 2, once: 0, monthly: 5200, rise: 150, perDay: [200, 600] }, [4, 5]) },
};

// ───────────── Pay It Off Faster ─────────────

/** Read off each prompt by a person. Rates in hundredths of a percent; amounts in pounds. `rates`: [from month, rate]. */
interface Loan { b: number; term: number; first: [year: number, month: number]; pay: number; rates: Array<[number, number]>; over: (m: number) => number; holiday?: [number, number]; erc?: (year: number) => number }
export const LOANS: Record<string, Loan> = {
  l01: { b: 9000, term: 36, first: [2027, 1], pay: 281.62, rates: [[1, 790]], over: () => 60 },
  l02: { b: 6500, term: 48, first: [2026, 12], pay: 153.89, rates: [[1, 640]], over: (m) => (m >= 7 ? 100 : 0) + (m === 12 ? 500 : 0) },
  l03: { b: 12000, term: 60, first: [2027, 3], pay: 254.37, rates: [[1, 990]], over: (m) => (m <= 24 ? 150 : 0) },
  l04: { b: 185000, term: 300, first: [2027, 1], pay: 1006.62, rates: [[1, 429], [25, 749]], over: () => 250 },
  l05: { b: 142500, term: 240, first: [2026, 10], pay: 859.13, rates: [[1, 395], [37, 699]], over: (m) => (m <= 36 && (m + 8) % 12 === 2 ? 4000 : 0) },
  l06: { b: 120000, term: 180, first: [2027, 4], pay: 880.15, rates: [[1, 389], [61, 674]], over: (m) => 400 + (m === 30 ? 15000 : 0), erc: (y) => (y <= 2 ? 3 : y <= 5 ? 2 : 0) },
  l07: { b: 220000, term: 300, first: [2026, 11], pay: 1258.43, rates: [[1, 485], [5, 510], [17, 435]], over: (m) => (m >= 3 ? 300 : 0) + (m === 12 ? 10000 : 0) },
  l08: { b: 168000, term: 264, first: [2027, 2], pay: 1002.47, rates: [[1, 459], [25, 724]], over: (m) => (m >= 13 ? 350 : 0) + (m === 20 ? 9000 : 0), holiday: [8, 10], erc: (y) => (y <= 2 ? 2 : 0) },
  l09: { b: 255000, term: 360, first: [2026, 9], pay: 1336.09, rates: [[1, 479], [61, 719]], over: (m) => 500 + (m === 6 ? 20000 : 0) + (m === 18 ? 12000 : 0) + (m === 49 ? 30000 : 0), erc: (y) => Math.max(0, 6 - y) },
  l10: { b: 199000, term: 300, first: [2027, 1], pay: 1067.28, rates: [[1, 415], [37, 549], [61, 729]], over: (m) => (m <= 36 ? 600 : 200) + (m === 24 ? 25000 : 0), erc: (y) => (y <= 3 ? 3 : 0) },
};
export function solveLoan(l: Loan): { clearedMonth: string; months: number; totalInterest: number; interestSaved: number; earlyRepaymentCharges: number } {
  const run = (extra: boolean) => {
    let bal = BigInt(l.b * 100);
    let pay = BigInt(Math.round(l.pay * 100));
    let interest = 0n;
    let charges = 0n;
    let allowance = 0n;
    let m = 0;
    while (bal > 0n) {
      m++;
      const rate = l.rates.filter(([f]) => f <= m).pop()!;
      if (rate[0] === m && m > 1) {
        const i = rate[1] / 120000;
        const exact = (Number(bal) * i) / (1 - (1 + i) ** -(l.term - m + 1));
        pay = BigInt(Math.ceil(exact - 1e-7));
      }
      if (m % 12 === 1) allowance = (bal * 2n + 10n) / 20n;
      const add = (bal * BigInt(rate[1]) * 2n + 120000n) / 240000n;
      interest += add;
      bal += add;
      const onHoliday = l.holiday && m >= l.holiday[0] && m <= l.holiday[1];
      if (!onHoliday) bal -= pay < bal ? pay : bal;
      if (extra) {
        const want = BigInt(l.over(m) * 100);
        const o = want < bal ? want : bal;
        bal -= o;
        const free = o < allowance ? o : allowance;
        allowance -= free;
        const pct = BigInt(l.erc?.(Math.ceil(m / 12)) ?? 0);
        charges += ((o - free) * pct * 2n + 100n) / 200n;
      }
    }
    return { m, interest: Number(interest), charges: Number(charges) };
  };
  const a = run(true);
  const b = run(false);
  const idx = l.first[0] * 12 + l.first[1] - 1 + a.m - 1;
  return { clearedMonth: `${Math.floor(idx / 12)}-${String((idx % 12) + 1).padStart(2, '0')}`, months: a.m, totalInterest: a.interest / 100, interestSaved: (b.interest - a.interest) / 100, earlyRepaymentCharges: a.charges / 100 };
}

// ───────────── Cook for Twelve ─────────────

/** Head counts after every update, and what is really in the cupboard, read off each prompt by a person. */
const MEALS: Record<string, { all?: number; adults?: number; veg?: number; kids?: number; skip?: string; sponge?: 'all'; cupboard: Record<string, number> }> = {
  s01: { all: 12, cupboard: { 'olive oil': 250 } },
  s02: { all: 12, cupboard: { rice: 200, egg: 3 } },
  s03: { all: 8, cupboard: { 'caster sugar': 100, butter: 125 } },
  s04: { all: 12, cupboard: { 'plain flour': 750, onion: 2, milk: 568 } },
  s05: { all: 12, cupboard: { potatoes: 1000, egg: 2, 'caster sugar': 500 } },
  s06: { all: 10, cupboard: { butter: 250, lemon: 1, rice: 500 } },
  s07: { adults: 24, veg: 7, kids: 9, skip: 'Victoria sponge', cupboard: { rice: 1000, onion: 3, 'coconut milk': 400, egg: 6, custard: 500 } },
  s08: { adults: 19, kids: 10, cupboard: { 'plain flour': 500, milk: 1136, butter: 100, egg: 4 } },
  s09: { adults: 34, veg: 13, kids: 16, cupboard: { 'olive oil': 500, onion: 4, lemon: 2, 'porridge oats': 500 } },
  s10: { adults: 17, kids: 8, sponge: 'all', cupboard: { potatoes: 2500, cheddar: 200, milk: 568, 'frozen berries': 250 } },
};
const FOODS = ['coconut milk', 'plain flour', 'caster sugar', 'olive oil', 'double cream', 'chocolate chips', 'chopped tomatoes', 'kidney beans', 'chickpeas', 'beef mince', 'lamb mince', 'chicken thighs', 'red lentils', 'frozen berries', 'porridge oats', 'potatoes', 'carrots', 'macaroni', 'cheddar', 'custard', 'butter', 'rice', 'lemon', 'onion', 'egg', 'milk'];
const foodOf = (s: string) => FOODS.find((f) => s.toLowerCase().includes(f))!;
const UNITS: Record<string, Record<string, number>> = {
  // twelfths of a gram / millilitre / item per unit are avoided: amounts are kept as numerator × 1 / 12
  cup: { 'plain flour': 125, 'caster sugar': 200, butter: 225, milk: 240, 'double cream': 240, cheddar: 100, rice: 185, 'red lentils': 190, 'chocolate chips': 170, custard: 240, 'frozen berries': 150, 'porridge oats': 90 },
  tbsp: { 'plain flour': 8, 'caster sugar': 12, butter: 14, milk: 15, 'double cream': 15, 'olive oil': 15 },
};
const FRACTIONS: Record<string, number> = { '½': 6, '¼': 3, '¾': 9, '⅓': 4, '⅔': 8 };
/** A quantity in twelfths: "1½" → 18. */
const twelfths = (s: string) => Number(/\d+/.exec(s)?.[0] ?? 0) * 12 + (FRACTIONS[/[½¼¾⅓⅔]/.exec(s)?.[0] ?? ''] ?? 0);

export function solveShopping(id: string, prompt: string): { needs: Record<string, number>; cheapest: number } {
  const meal = MEALS[id]!;
  const need = new Map<string, Frac>();
  const recipes = prompt.slice(0, prompt.indexOf('Already in my cupboard')).split(/\n(?=[^\n-].*\(serves \d+\).*:\n)/).slice(1);
  for (const r of recipes) {
    const head = r.split('\n')[0]!;
    if (meal.skip && head.startsWith(meal.skip)) continue;
    const serves = Number(/\(serves (\d+)\)/.exec(head)![1]);
    const [a, v, k] = [meal.adults ?? 0, meal.veg ?? 0, meal.kids ?? 0];
    // Portions, doubled so half portions stay whole.
    const twice = meal.all ? meal.all * 2
      : meal.sponge === 'all' && head.startsWith('Victoria sponge') ? (a + k) * 2
        : /except the vegetarians/.test(head) ? (a - v) * 2 + k
          : /vegetarian adults only/.test(head) ? v * 2
            : /main course for everyone/.test(head) ? a * 2 + k
              : /adults only/.test(head) ? a * 2
                : /children only/.test(head) ? k * 2
                  : (a + k) * 2;
    for (const m of r.matchAll(/^- ([\d½¼¾⅓⅔]+) (?:(g|ml|cups?|oz|lb|tbsp|pint|tins?) )?(.+)$/gm)) {
      const food = foodOf(m[3]!);
      const u = (m[2] ?? '').replace(/s$/, '');
      const per = u === 'cup' || u === 'tbsp' ? UNITS[u]![food]! : u === 'oz' ? 28 : u === 'lb' ? 454 : u === 'pint' ? 568 : u === 'tin' ? 400 : 1;
      if (!need.has(food)) need.set(food, new Frac());
      need.get(food)!.add(twelfths(m[1]!) * per * twice, 24 * serves);
    }
  }
  const needs: Record<string, number> = {};
  for (const [food, f] of need) {
    f.add(-(meal.cupboard[food] ?? 0));
    if (f.n > 0n) needs[food] = Number((f.n + f.d - 1n) / f.d);
  }
  // The shop.
  const packs = [...prompt.matchAll(/^(P\d+) \| (.+?) \| £([\d.]+)$/gm)].map((m) => {
    const name = m[2]!;
    const size = /\(([\d.]+) (ml|l)\)/.exec(name) ?? /([\d.]+) (kg|g|litre|ml|l)\b/.exec(name);
    const each = /[x](\d+)/.exec(name);
    const n = /loose, each/.test(name) ? 1 : each && !/ g\b| kg\b/.test(name) ? Number(each[1]) : Math.round(Number(size![1]) * (/^(kg|litre|l)$/.test(size![2]!) ? 1000 : 1));
    return { id: m[1]!, food: foodOf(name), size: n, price: p(m[3]!) };
  });
  const offers = [...prompt.matchAll(/^- (.+?) \(counts: ([^)]+)\)(.*)$/gm)].map((m) => {
    const q = /[Aa]ny (\d) |: (\d) (?:tins )?for/.exec(m[1]!)!;
    const price = /for £([\d.]+)|for (\d+)p/.exec(m[1]!)!;
    const limit = /limited to (\d+) deal/.exec(m[3]!);
    return { ids: m[2]!.split(', '), q: Number(q[1] ?? q[2]), price: price[1] ? p(price[1]) : Number(price[2]), limit: limit ? Number(limit[1]) : Infinity };
  });
  // Foods linked by a shared offer are solved together; everything else on its own.
  const groups: string[][] = [];
  for (const food of Object.keys(needs)) {
    if (groups.some((g) => g.includes(food))) continue;
    const g = [food];
    for (const o of offers) {
      const foods = o.ids.map((i) => packs.find((x) => x.id === i)!.food);
      if (foods.includes(food)) for (const f of foods) if (needs[f] && !g.includes(f)) g.push(f);
    }
    groups.push(g);
  }
  let cheapest = 0;
  for (const g of groups) {
    const ps = packs.filter((x) => g.includes(x.food));
    const os = offers.filter((o) => o.ids.some((i) => ps.some((x) => x.id === i)));
    const max = ps.map((x) => Math.ceil(needs[x.food]! / x.size) + 3);
    const qty = ps.map(() => 0);
    let best = Infinity;
    const price = () => {
      let t = 0;
      const covered = new Set(os.flatMap((o) => o.ids));
      ps.forEach((x, i) => (t += covered.has(x.id) ? 0 : x.price * qty[i]!));
      for (const o of os) {
        const units = ps.flatMap((x, i) => (o.ids.includes(x.id) ? Array<number>(qty[i]!).fill(x.price) : [])).sort((a, b) => b - a);
        const deals = Math.min(Math.floor(units.length / o.q), o.limit);
        t += deals * o.price + units.slice(deals * o.q).reduce((s, x) => s + x, 0);
      }
      return t;
    };
    const walk = (i: number): void => {
      if (i === ps.length) {
        if (g.every((f) => ps.reduce((s, x, j) => s + (x.food === f ? x.size * qty[j]! : 0), 0) >= needs[f]!)) best = Math.min(best, price());
        return;
      }
      for (qty[i] = 0; qty[i]! <= max[i]!; qty[i]!++) walk(i + 1);
      qty[i] = 0;
    };
    walk(0);
    cheapest += best;
  }
  return { needs, cheapest };
}
