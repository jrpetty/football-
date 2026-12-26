/**
 * Second opinions on the Business paperwork tests: each solver reads the PROMPT TEXT the model gets and works the
 * answer out again. Nothing here is shared with the generators (which are in Python and JavaScript, in
 * ../realworld-work, ../realworld-l1 and ../realworld-ops). `test/real-world-keys.test.ts` runs every solver
 * against every stored key.
 */
const MON = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];
const DAY = 86400000;
const pence = (s: string) => Math.round(Number(s.replace(/[£€$,\s]/g, '')) * 100);
const monthNo = (s: string) => MON.indexOf(s.slice(0, 3).toLowerCase());
const iso = (t: number) => new Date(t).toISOString().slice(0, 10);
const between = (s: string, a: string, b: string) => s.slice(s.indexOf(a) + a.length, b ? s.indexOf(b, s.indexOf(a)) : undefined);
/** Round n/d to the nearest whole number, halves up (positive numbers). */
const halfUp = (n: number, d = 1) => Math.floor((2 * n + d) / (2 * d));

// ───────────── Read an Invoice ─────────────

export function readInvoice(prompt: string): Record<string, unknown> {
  const doc = between(prompt, '<<<\n', '\n>>>');
  const ocr = /OCR note/.test(prompt);
  const digits = (s: string) => (ocr ? s.replace(/[Oo]/g, '0').replace(/[lI]/g, '1') : s).replace(/\D/g, '');
  const us = /MM\/DD\/YYYY/.test(doc);
  const find = (re: RegExp) => re.exec(doc)?.[1]?.trim();
  const date = (s: string) => {
    const n = /(\d+)\/(\d+)\/(\d{4})/.exec(s);
    if (n) return Date.UTC(Number(n[3]), Number(us ? n[1] : n[2]) - 1, Number(us ? n[2] : n[1]));
    const w = /(\d+) (\w+) (\d{4})/.exec(s)!;
    return Date.UTC(Number(w[3]), monthNo(w[2]!), Number(w[1]));
  };
  const issued = date(find(/(?:Invoice Date|Date of invoice|Date)\s*:\s*(.+)/)!);
  const days = /(\d+) days (?:from|after)/.exec(between(doc, 'Terms', ''))?.[1] ?? /Payment terms: (\d+) days/.exec(doc)?.[1];
  const by = find(/Payment due by ([^\n.]+)/);
  const d = new Date(issued);
  const due = by ? date(by) : /end of the month following/.test(doc) ? Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + 2, 0) : issued + Number(days) * DAY;
  const lines = [...doc.matchAll(/^(?:(\d+)\. )?(\d+) \| (.+?) \| £([\d.,]+) \| (\d+)% \| £[\d.,]+$/gm)].map((m) => ({ no: m[1] ? Number(m[1]) : 0, qty: Number(m[2]), what: m[3]!, price: pence(m[4]!), rate: Number(m[5]) }));
  const amendments = [...doc.matchAll(/^AMENDMENT (\d+): (.+)$/gm)].map((m) => ({ no: Number(m[1]), text: m[2]! }));
  const cancelled = new Set(amendments.map((a) => /please ignore Amendment (\d+)/.exec(a.text)?.[1]).filter(Boolean).map(Number));
  for (const a of amendments) {
    if (cancelled.has(a.no)) continue;
    const line = lines.find((l) => l.no > 0 && l.no === Number(/line (\d+)/.exec(a.text)?.[1]));
    const qty = /should be (\d+), not (\d+)/.exec(a.text);
    const back = /you returned (\d+) of line/.exec(a.text);
    const price = /unit price on line \d+ \(.*\) should be £([\d.]+)/.exec(a.text);
    const delivery = /delivery charge should be £([\d.]+)/.exec(a.text);
    if (delivery) lines.find((l) => /Delivery/i.test(l.what))!.price = pence(delivery[1]!);
    else if (price) line!.price = pence(price[1]!);
    else if (back) line!.qty -= Number(back[1]);
    else if (qty) line!.qty = Number(qty[1]);
  }
  const net = (r: number) => lines.filter((l) => l.rate === r).reduce((s, l) => s + l.qty * l.price, 0);
  const vat20 = halfUp(net(20) * 20, 100);
  const vat5 = halfUp(net(5) * 5, 100);
  const total = net(20) + net(5) + net(0);
  const pay = /details have changed.*?sort code ([\d-]+), account (\d+)/.exec(doc) ?? /sort code ([\d-]+), account (\d+)/.exec(doc)!;
  const po = find(/Your (?:Order Ref|PO|Order(?: No)?|order ref)[^:]*:\s*([^\n]+)/i);
  return {
    supplier: null, // the registered name is checked against the letterhead separately
    invoice_number: `INV-${digits(find(/Invoice No: (?:INV-)?([^\s]+)/)!)}`,
    invoice_date: iso(issued), due_date: iso(due),
    net: total / 100, vat: (vat20 + vat5) / 100, gross: (total + vat20 + vat5) / 100,
    supplier_vat_number: `GB${digits(find(/VAT Reg No: GB ([^\n]*?)(?:\s{2,}|\n)/)!)}`,
    po_reference: po && /PO/.test(po) ? /PO-?\s?[\w-]+/.exec(po)![0] : null,
    bank_details_changed: /bank details have changed/.test(doc),
    sort_code: pay[1], account_number: pay[2],
    vat_breakdown: { standard_net: net(20) / 100, standard_vat: vat20 / 100, reduced_net: net(5) / 100, reduced_vat: vat5 / 100, zero_rated_net: net(0) / 100 },
  };
}

// ───────────── Read a CV (months only: the counting is where a key could be wrong) ─────────────

export function cvMonths(prompt: string): { relevant: number; longest: number } {
  const cv = between(prompt, '<<<\n', '\n>>>');
  const u = /CV updated (\w+) (\d{4})/.exec(cv)!;
  const now = Number(u[2]) * 12 + monthNo(u[1]!);
  const at = (s: string) => {
    if (/present/i.test(s)) return now;
    const n = /(\d\d)\/(\d{4})/.exec(s);
    if (n) return Number(n[2]) * 12 + Number(n[1]) - 1;
    const w = /([A-Za-z]+) (\d{4})/.exec(s)!;
    return Number(w[2]) * 12 + monthNo(w[1]!);
  };
  const cover = new Map<number, number>();
  for (const m of cv.matchAll(/^(\S.*?) — .*?, ((?:\w+ |\d\d\/)\d{4}) – ((?:\w+ |\d\d\/)\d{4}|Present)$/gm)) {
    const title = m[1]!;
    if (!/payroll|pensions/i.test(title) || /intern\b|work experience|voluntary/i.test(title)) continue;
    const w = /\(part-time/.test(title) ? 0.5 : 1;
    for (let k = at(m[2]!); k <= at(m[3]!); k++) cover.set(k, Math.max(cover.get(k) ?? 0, w));
  }
  let longest = 0;
  for (const k of cover.keys()) if (!cover.has(k - 1)) {
    let n = 0;
    while (cover.has(k + n)) n++;
    longest = Math.max(longest, n);
  }
  return { relevant: [...cover.values()].reduce((a, b) => a + b, 0), longest };
}

// ───────────── Read the Spreadsheet ─────────────

export function readSheet(prompt: string): Record<string, number | string> {
  const orders = new Map<string, { month: number; region: string; rep: string; product: string; qty: number; total: number; status: string }>();
  for (const row of between(prompt, '<<<\n', '\n>>>').split('\n').slice(1)) {
    const c = row.split(',');
    if (!/^\d+$/.test(c[0]!)) continue;
    const status = c[8] === 'Correction' ? 'Completed' : c[8]!;
    if (orders.has(c[0]!) && c[8] !== 'Correction') continue;
    orders.set(c[0]!, { month: Number(c[1]!.split('/')[1]), region: c[2]!, rep: c[3]!, product: c[4]!, qty: Number(c[5]), total: pence(c[7]!), status });
  }
  const all = [...orders.values()];
  const done = all.filter((o) => o.status === 'Completed');
  const sum = (xs: typeof all) => xs.reduce((s, o) => s + o.total, 0);
  const top = <T,>(xs: T[], score: (x: T) => number) => {
    const s = [...xs].sort((a, b) => score(b) - score(a));
    if (s.length > 1 && score(s[0]!) === score(s[1]!)) throw new Error('tie');
    return s[0]!;
  };
  const long = ['January', 'February', 'March', 'April', 'May', 'June', 'July'];
  const out: Record<string, number | string> = {};
  for (const m of prompt.matchAll(/^(q\d): (.+)$/gm)) {
    const q = m[2]!;
    const region = /(?:the |of the )(London|Midlands|North|Scotland|South West) region/.exec(q)?.[1];
    const here = region ? done.filter((o) => o.region === region) : done;
    let r: RegExpExecArray | null;
    if ((r = /units \(the Qty column\) of "([^"]+)" .* did (.+) sell/.exec(q))) out[m[1]!] = done.filter((o) => o.product === r![1] && o.rep === r![2]).reduce((s, o) => s + o.qty, 0);
    else if ((r = /dated in (\w+) 2026/.exec(q))) out[m[1]!] = sum(here.filter((o) => o.month === long.indexOf(r![1]!) + 1)) / 100;
    else if ((r = /have a Total of £([\d.]+) or more/.exec(q))) out[m[1]!] = here.filter((o) => o.total >= pence(r![1]!)).length;
    else if (/were Cancelled/.test(q)) out[m[1]!] = all.filter((o) => o.region === region && o.status === 'Cancelled').length;
    else if (/Which rep/.test(q)) out[m[1]!] = top([...new Set(done.map((o) => o.rep))], (x) => sum(done.filter((o) => o.rep === x)));
    else if (/In which month/.test(q)) out[m[1]!] = long[top([1, 2, 3, 4, 5, 6], (x) => sum(here.filter((o) => o.month === x))) - 1]!;
    else if ((r = /average Total \(£\) per Completed order for ([^?]+)\?/.exec(q))) {
      const mine = done.filter((o) => o.rep === r![1]);
      out[m[1]!] = halfUp(sum(mine), mine.length) / 100;
    } else if (/net sales/.test(q)) out[m[1]!] = (sum(here) - sum(all.filter((o) => o.region === region && o.status === 'Refunded'))) / 100;
    else if (/total value .* of all Completed/.test(q)) out[m[1]!] = sum(here) / 100;
    else throw new Error(`unread question: ${q}`);
  }
  return out;
}

// ───────────── Check the Delivery ─────────────

export function checkDelivery(prompt: string): { lines: Record<string, unknown>; not_ordered: string[] } {
  const [po, note, check] = [...prompt.matchAll(/<<<\n([\s\S]*?)\n>>>/g)].map((m) => m[1]!);
  const order = [...po!.matchAll(/^(\S+) \| (.+?) \| case of (\d+)(?: \((\d+) packs of (\d+)\))? \| (\d+) (each|cases?|packs?)$/gm)].map((m) => {
    const unit = m[7]!.startsWith('case') ? Number(m[3]) : m[7]!.startsWith('pack') ? Number(m[5]) : 1;
    return { sku: m[1]!, name: m[2]!, size: Number(m[3]), want: Number(m[6]) * unit };
  });
  const came = new Map<string, number>();
  const instead = new Map<string, string>();
  const strangers: string[] = [];
  const units = (s: string, size: number) => Number(/(\d+) cs/.exec(s)?.[1] ?? 0) * size + Number(/(\d+) ea/.exec(s)?.[1] ?? 0);
  for (const m of note!.matchAll(/^([A-Z0-9-]+) \| (.+?) \| (\d.*)$/gm)) {
    const line = order.find((o) => o.sku === m[1]);
    const sub = /SUBSTITUTE for (\S+)/.exec(m[3]!);
    if (sub) instead.set(sub[1]!, m[1]!);
    else if (line) came.set(line.sku, (came.get(line.sku) ?? 0) + units(m[3]!, line.size));
    else strangers.push(m[1]!);
  }
  const harm = new Map<string, number>();
  for (const l of check!.split('\n')) {
    const line = order.find((o) => l.includes(`${o.name}:`));
    if (!line) continue;
    const real = /actually received ([^,]+), not/.exec(l);
    const back = /driver took (\d+) ea back/.exec(l);
    const some = /: (\d+) damaged/.exec(l);
    if (real) came.set(line.sku, units(real[1]!, line.size));
    if (back) came.set(line.sku, came.get(line.sku)! - Number(back[1]));
    if (some) harm.set(line.sku, (harm.get(line.sku) ?? 0) + Number(some[1]));
    if (/one whole case/.test(l)) harm.set(line.sku, (harm.get(line.sku) ?? 0) + line.size);
  }
  return {
    lines: Object.fromEntries(order.map((o) => {
      const got = came.get(o.sku) ?? 0;
      return [o.sku, { received: got, damaged: harm.get(o.sku) ?? 0, short: Math.max(0, o.want - got), over: Math.max(0, got - o.want), substitute: instead.get(o.sku) ?? null }];
    })),
    not_ordered: strangers,
  };
}

// ───────────── Expense Policy Check ─────────────

export function auditExpenses(prompt: string): Record<string, unknown> {
  const eur = Math.round(Number(/€1 = £([\d.]+)/.exec(prompt)![1]) * 1000);
  const usd = Math.round(Number(/\$1 = £([\d.]+\d)/.exec(prompt)![1]) * 1000);
  const toGbp = (s: string) => (s[0] === '€' ? halfUp(pence(s) * eur, 1000) : s[0] === '$' ? halfUp(pence(s) * usd, 1000) : pence(s));
  const day = (s: string) => {
    const m = /(\d+) (\w{3}) (\d{4})/.exec(s)!;
    return Date.UTC(Number(m[3]), monthNo(m[2]!), Number(m[1]));
  };
  const register = between(prompt, 'Approvals register', '\nClaim ');
  const ent = new Map([...register.matchAll(/- (\S+) \(ENT\): approved by .+? for ([^,\n]+)(?:, up to £([\d.,]+\d))?/g)].map((m) => [m[1]!, { who: m[2]!.trim(), limit: m[3] ? pence(m[3]) : Infinity }]));
  const lateOk = new Set([...register.matchAll(/\(LATE\).*claim (C-\d+)/g)].map((m) => m[1]!));
  interface L { id: string; who: string; claim: string; submitted: number; when: number; merchant: string; what: string; raw: string; claimed: number; alcohol: number; vat: number; receipt: boolean; rest: string; paid: number; rule: string | null }
  const lines: L[] = [];
  const before = new Map<string, { year: number; miles: number }>();
  for (const block of prompt.split(/\n(?=Claim C-)/).slice(1)) {
    const h = /^Claim (C-\d+) — (.+?) \(.*?\), submitted (.+? \d{4})\. Business miles paid to this employee in tax year (\d{4})\/\d\d before this batch: ([\d,]+)/.exec(block)!;
    before.set(h[2]!, { year: Number(h[4]), miles: Number(h[5]!.replace(',', '')) });
    for (const m of block.matchAll(/^ {2}(L\d+) \| (.+? \d{4}) \| (.+?) \| (.+?) \| ([£€$][\d.,]+)(.*)$/gm)) {
      lines.push({ id: m[1]!, who: h[2]!, claim: h[1]!, submitted: day(h[3]!), when: day(m[2]!), merchant: m[3]!, what: m[4]!, raw: m[5]!, claimed: toGbp(m[5]!), alcohol: /includes alcohol ([£€$][\d.,]+\d)/.test(m[6]!) ? toGbp(/includes alcohol ([£€$][\d.,]+\d)/.exec(m[6]!)![1]!) : 0, vat: pence(/VAT £([\d.,]+\d)/.exec(m[6]!)?.[1] ?? '0'), receipt: /receipt attached/.test(m[6]!), rest: m[6]!, paid: 0, rule: null });
    }
  }
  const city = (l: L) => /, (London|Paris|Dublin|New York|[A-Z]\w+)$/.exec(l.merchant)?.[1] ?? '';
  const mealCap = (c: string) => ({ London: 4000, Paris: 4800, Dublin: 4400, 'New York': 6000 })[c] ?? 3000;
  const hotelCap = (c: string) => ({ London: 18000, Paris: 19000, Dublin: 17000, 'New York': 24000 })[c] ?? 12000;
  const nights = (l: L) => Number(/Hotel, (\d+) night/.exec(l.what)?.[1] ?? 0);
  const spent = new Map<string, number>();
  const seen = new Set<string>();
  const cut = (l: L, to: number, rule: string) => {
    if (to < l.paid) {
      l.paid = to;
      l.rule ??= rule;
    }
  };
  // Mileage first, in date order per person, so a split journey sees the right running total.
  const mileage = new Map<string, number>();
  const running = new Map<string, number>();
  const taxYear = (t: number) => {
    const d = new Date(t);
    return d.getUTCMonth() > 3 || (d.getUTCMonth() === 3 && d.getUTCDate() >= 6) ? d.getUTCFullYear() : d.getUTCFullYear() - 1;
  };
  const isLate = (l: L) => (l.submitted - l.when) / DAY > 60 && !lateOk.has(l.claim);
  const dupKey = (l: L) => [l.who, l.when, l.merchant, l.raw].join('|');
  for (const l of [...lines]) {
    const dup = seen.has(dupKey(l));
    seen.add(dupKey(l));
    l.paid = l.claimed;
    if (isLate(l)) cut(l, 0, 'LATE');
    else if (dup) cut(l, 0, 'DUPLICATE');
  }
  for (const l of [...lines].filter((x) => /^Mileage/.test(x.what)).sort((a, b) => a.when - b.when || (a.id < b.id ? -1 : 1))) {
    if (l.rule) continue; // a late or repeated journey is never paid, so it uses up no miles
    const k = `${l.who}|${taxYear(l.when)}`;
    const b = before.get(l.who)!;
    const sofar = running.get(k) ?? (b.year === taxYear(l.when) ? b.miles : 0);
    const miles = Number(/(\d+) miles/.exec(l.what)![1]);
    const riders = Number(/(\d+) colleagues? as/.exec(l.what)?.[1] ?? 0);
    const high = Math.max(0, Math.min(miles, 10000 - sofar));
    mileage.set(l.id, high * 45 + (miles - high) * 25 + miles * riders * 5);
    running.set(k, sofar + miles);
  }
  for (const l of lines) {
    if (l.rule) continue;
    if (/^Mileage/.test(l.what)) {
      const right = mileage.get(l.id)!;
      if (right < l.claimed) cut(l, right, 'MILEAGE_RATE');
      else l.paid = right;
      continue;
    }
    if (l.claimed >= 2500 && !l.receipt) {
      cut(l, 0, 'NO_RECEIPT');
      continue;
    }
    const people = Number(/, (\d+) people/.exec(l.what)?.[1] ?? 0);
    if (people) {
      const a = ent.get(/ref (\S+)/.exec(l.rest)?.[1] ?? '');
      const good = a && a.who === l.who ? a : null;
      cut(l, l.paid - (good ? Math.max(0, l.alcohol - 1500 * people) : l.alcohol), 'ALCOHOL');
      cut(l, good ? good.limit : 6000 * people, 'ENTERTAINMENT_CAP');
      continue;
    }
    cut(l, l.paid - l.alcohol, 'ALCOHOL');
    if (/^(Breakfast|Lunch|Dinner)/.test(l.what)) {
      const k = `${l.who}|${city(l)}|${l.when}`;
      const sleeps = lines.some((h) => nights(h) && h.who === l.who && city(h) === city(l) && l.when >= h.when && l.when < h.when + nights(h) * DAY);
      const left = mealCap(city(l)) + (sleeps ? 2000 : 0) - (spent.get(k) ?? 0);
      cut(l, Math.max(0, left), 'MEAL_CAP');
      spent.set(k, (spent.get(k) ?? 0) + l.paid);
    }
    if (nights(l)) cut(l, hotelCap(city(l)) * nights(l), 'HOTEL_CAP');
    const std = /standard fare for this journey £([\d.]+)/.exec(l.rest);
    if (/first class/.test(l.what) && std) cut(l, pence(std[1]!), 'RAIL_CLASS');
  }
  const people = [...new Set(lines.map((l) => l.who))];
  const total = (xs: L[]) => xs.reduce((s, l) => s + l.paid, 0) / 100;
  return {
    non_compliant: Object.fromEntries(lines.filter((l) => l.paid < l.claimed).map((l) => [l.id, { rule: l.rule, pay: l.paid / 100 }])),
    pay_by_employee: Object.fromEntries(people.map((w) => [w, total(lines.filter((l) => l.who === w))])),
    total_pay: total(lines),
    vat_reclaimable: lines.filter((l) => l.paid >= l.claimed && l.raw[0] === '£' && l.receipt && !/people/.test(l.what)).reduce((s, l) => s + l.vat, 0) / 100,
  };
}

// ───────────── Numbers for the Board ─────────────

export function boardReport(prompt: string): Record<string, number> {
  const day = (s: string) => {
    if (/^\d{4}-/.test(s)) return Date.parse(s);
    const n = /^(\d+)\/(\d+)\/(\d{4})/.exec(s);
    if (n) return Date.UTC(Number(n[3]), Number(n[2]) - 1, Number(n[1]));
    const w = /^(\d+) (\w+) (\d{4})/.exec(s);
    return w ? Date.UTC(Number(w[3]), monthNo(w[2]!), Number(w[1])) : NaN;
  };
  const [from, to, out] = [Date.UTC(2026, 6, 1), Date.UTC(2026, 8, 30), Date.UTC(2026, 9, 12)];
  const inQ = (t: number) => t >= from && t <= to;
  /** CSV with thousands separators inside money: glue "£7", "971.63" back together. */
  const cells = (line: string) => line.replace(/([£€]\d{1,3}),(\d{3}\b)/g, '$1$2').split(', ').map((x) => x.replace(/,$/, '').trim());
  const table = (name: string) => {
    const s = prompt.slice(prompt.indexOf(`EXPORT ${name}:`)).split('\n\n')[0]!.split('\n');
    const head = /\((.*)\)/.exec(s[0]!)![1]!.split(', ');
    return s.slice(1).filter(Boolean).map((l) => Object.fromEntries(cells(l).map((v, i) => [head[i] ?? `x${i}`, v])) as Record<string, string>);
  };
  const eur = Math.round(Number(/€1 = £([\d.]+)/.exec(prompt)?.[1] ?? 0) * 100);
  const rekeyed = /order (NB-\d+) was keyed as Web by mistake/.exec(prompt)?.[1];
  const twin = new Map([...(/same customer, so each pair[^:]*: ([^\n]+)\./.exec(prompt)?.[1] ?? '').matchAll(/(\w+) = (\w+)/g)].map((m) => [m[2]!, m[1]!]));
  const orders = new Map<string, Record<string, string>>();
  for (const o of table('1')) if (!orders.has(o.order_id!)) orders.set(o.order_id!, o);
  const exVat = (o: Record<string, string>, amount: string) => {
    const x = pence(amount);
    if (o.currency === 'EUR') return halfUp(x * eur, 100);
    return o.channel === 'Web' && o.order_id !== rekeyed ? halfUp(x * 5, 6) : x;
  };
  const real = [...orders.values()].filter((o) => o.customer !== 'TEST-QA' && o.channel !== 'Internal');
  const cancelled = (o: Record<string, string>) => /^(cancell?ed|void)$/i.test(o.status!);
  const valid = real.filter((o) => inQ(day(o.order_date!)) && !cancelled(o));
  const refunds = table('2').filter((r) => r.status === 'Processed' && real.some((o) => o.order_id === r.order_id));
  const sum = <T,>(xs: T[], f: (x: T) => number) => xs.reduce((s, x) => s + f(x), 0);
  const gross = sum(valid, (o) => exVat(o, o.amount!));
  const back = sum(refunds.filter((r) => inQ(day(r.refund_date!))), (r) => exVat(orders.get(r.order_id!)!, r.amount!));
  const net = gross - back;
  const cost = sum(valid, (o) => pence(o.cost_of_goods_ex_vat!));
  const kept = valid.filter((o) => sum(refunds.filter((r) => r.order_id === o.order_id && day(r.refund_date!) <= out), (r) => exVat(o, r.amount!)) < exVat(o, o.amount!));
  const q2 = pence(/restated after the June credit note, is £([\d,.]+\d)/.exec(prompt)![1]!);
  const staff = table('3a').filter((x) => x.type === 'Employee');
  let fteDays = 0; // hours × days
  for (const s of staff) {
    const a = Math.max(from, day(s.start_date!));
    const b = Math.min(to, s.leaving_date ? day(s.leaving_date) : to);
    let days = Math.max(0, (b - a) / DAY + 1);
    const leave = / to /.test(s.unpaid_leave ?? '') ? s.unpaid_leave!.split(' to ').map(day) : null;
    if (leave) days -= Math.max(0, (Math.min(b, leave[1]!) - Math.max(a, leave[0]!)) / DAY + 1);
    fteDays += Number(s.contracted_hours_per_week) * days;
  }
  const fte = fteDays / 37.5 / 92;
  const isStaff = (n: string) => staff.some((s) => s.name === n);
  const payroll = sum(table('3b').filter((p) => isStaff(p.name!) && !/RERUN/.test(p.note ?? '') && /^(Jul|Aug|Sep) 2026/.test(p.month!)), (p) => pence(p.payroll_cost!))
    + (prompt.includes('EXPORT 3c') ? sum(table('3c').filter((p) => isStaff(p.name!)), (p) => pence(p.employer_ni_and_pension!)) : 0);
  const cash = sum(real.filter((o) => !cancelled(o) && inQ(day(o.payment_date ?? ''))), (o) => exVat(o, o.amount!)) - back;
  const round = (x: number, dp: number) => (Math.sign(x) * Math.round((Math.abs(x) + 1e-12) * 10 ** dp)) / 10 ** dp;
  return {
    net_revenue: net / 100, gross_sales: gross / 100, refund_rate_pct: round((back / gross) * 100, 1), gross_margin_pct: round(((net - cost) / net) * 100, 1),
    orders: valid.length, average_order_value: round(gross / valid.length / 100, 2), active_customers: new Set(kept.map((o) => twin.get(o.customer!) ?? o.customer!)).size,
    net_revenue_growth_pct: round(((net - q2) / q2) * 100, 1), average_fte: round(fte, 2), revenue_per_fte: round(net / 100 / fte, 0), payroll_cost: payroll / 100,
    cash_conversion_pct: round((cash / net) * 100, 1),
  };
}

// ───────────── Find a Slot ─────────────

const ZONES: Record<string, string> = { London: 'Europe/London', Lisbon: 'Europe/Lisbon', Warsaw: 'Europe/Warsaw', 'New York': 'America/New_York', Toronto: 'America/Toronto', Johannesburg: 'Africa/Johannesburg', Dubai: 'Asia/Dubai', Mumbai: 'Asia/Kolkata', Singapore: 'Asia/Singapore', Sydney: 'Australia/Sydney' };
const formatters = new Map<string, Intl.DateTimeFormat>();
/** Local wall-clock time in a city, written as if it were UTC milliseconds. */
function local(t: number, city: string): number {
  const tz = ZONES[city]!;
  if (!formatters.has(tz)) formatters.set(tz, new Intl.DateTimeFormat('en-GB', { timeZone: tz, hourCycle: 'h23', year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric' }));
  const p = Object.fromEntries(formatters.get(tz)!.formatToParts(t).map((x) => [x.type, Number(x.value)]));
  return Date.UTC(p.year!, p.month! - 1, p.day!, p.hour!, p.minute!);
}

export function findSlots(prompt: string): Record<string, string> {
  const MIN = 60000;
  const win = /booking window is \w+ (\d+ \w+ \d{4}) to \w+ (\d+ \w+) (\d{4})/.exec(prompt)!;
  const year = Number(win[3]);
  const day = (s: string) => {
    const m = /(\d+) (\w{3})/.exec(s)!;
    return Date.UTC(year, monthNo(m[2]!), Number(m[1]));
  };
  const clock = (s: string) => (Number(s.slice(0, 2)) * 60 + Number(s.slice(3, 5))) * MIN;
  interface Person { name: string; city: string; work: [number, number]; days: string[]; off: number[]; busy: Array<{ title: string; a: number; b: number; pad: number }>; weekly: Array<{ days: string[]; a: number; b: number; not: number }>; gap: boolean }
  const D = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  const weekdays = (s: string) => (/every weekday/i.test(s) ? D.slice(1, 6) : D.filter((d) => s.includes(d)));
  const people: Person[] = [];
  const cal = between(prompt, 'local date):\n', '\nFleet Room (London');
  for (const line of cal.split('\n')) {
    const h = /^(\S.*?) — (.+?)(?: — .*)?\. Works (\d\d:\d\d)–(\d\d:\d\d) (.*?), local time/.exec(line);
    if (h) {
      const wd = /Mon–Fri/.test(h[5]!) ? D.slice(1, 6) : /Sun–Thu/.test(h[5]!) ? D.slice(0, 5) : /Mon–Thu/.test(h[5]!) ? D.slice(1, 5) : /Tue–Sat/.test(h[5]!) ? D.slice(2, 7) : (() => { throw new Error(h[5]); })();
      people.push({ name: h[1]!, city: h[2]!.replace(/ —.*/, ''), work: [clock(h[3]!), clock(h[4]!)], days: wd, off: [], busy: [], weekly: [], gap: false });
      continue;
    }
    const p = people[people.length - 1];
    if (!p || !line.trim()) continue;
    let m: RegExpExecArray | null;
    if ((m = /- \w+ (\d+ \w+): .*(?:not working|day off|leave)/.exec(line))) p.off.push(day(m[1]!));
    else if ((m = /Focus time \(no meetings\): (\d\d:\d\d)–(\d\d:\d\d) (.*)/.exec(line))) p.weekly.push({ days: weekdays(m[3]!), a: clock(m[1]!), b: clock(m[2]!), not: NaN });
    else if ((m = /- (Every .+?) (\d\d:\d\d)–(\d\d:\d\d) (.+)/.exec(line))) p.weekly.push({ days: weekdays(m[1]!), a: clock(m[2]!), b: clock(m[3]!), not: /not on \w+ (\d+ \w+)/.test(m[4]!) ? day(/not on \w+ (\d+ \w+)/.exec(m[4]!)![1]!) : NaN });
    else if ((m = /- \w+ (\d+ \w+) (\d\d:\d\d)–(\d\d:\d\d) (.+)/.exec(line))) p.busy.push({ title: m[4]!, a: day(m[1]!) + clock(m[2]!), b: day(m[1]!) + clock(m[3]!), pad: Number(/needs (\d+) min travel/.exec(m[4]!)?.[1] ?? 0) * MIN });
    else if (/Needs at least 15 minutes between/.test(line)) p.gap = true;
    else throw new Error(`unread calendar line: ${line}`);
  }
  const room = [...between(prompt, 'bookings, London time:\n', '\nRules:').matchAll(/- \w+ (\d+ \w+) (\d\d:\d\d)–(\d\d:\d\d)/g)].map((m) => [day(m[1]!) + clock(m[2]!), day(m[1]!) + clock(m[3]!)] as [number, number]);
  // Late messages.
  for (const m of prompt.matchAll(/(?:Message|Update)[^\n]*? from (.+?),[^\n]*?: "(.+?)"/g)) {
    const p = people.find((x) => x.name === m[1])!;
    const s = m[2]!;
    const gone = /my (.+?) on \w+ (\d+ \w+) \((\d\d:\d\d)–(\d\d:\d\d)\) has (been cancelled|moved to \w+ (\d+ \w+) (\d\d:\d\d)–(\d\d:\d\d))/.exec(s);
    const added = /add an? (.+?) on \w+ (\d+ \w+) (\d\d:\d\d)–(\d\d:\d\d)/.exec(s);
    if (gone) {
      const i = p.busy.findIndex((b) => b.title.startsWith(gone[1]!) && b.a === day(gone[2]!) + clock(gone[3]!));
      if (i < 0) throw new Error(`nothing to change: ${s}`);
      p.busy.splice(i, 1);
      if (gone[6]) p.busy.push({ title: gone[1]!, a: day(gone[6]) + clock(gone[7]!), b: day(gone[6]) + clock(gone[8]!), pad: 0 });
    } else if (added) p.busy.push({ title: added[1]!, a: day(added[2]!) + clock(added[3]!), b: day(added[2]!) + clock(added[4]!), pad: 0 });
    else throw new Error(`unread message: ${s}`);
  }
  const booked: Array<{ who: string[]; room: boolean; a: number; b: number }> = [];
  const inOrder = /Book the meetings in order/.test(prompt);
  const answer: Record<string, string> = {};
  for (const m of prompt.matchAll(/^ {2}\((\w)\) (\d+) minutes with (.+?)(?: in the Fleet Room \(.*?\)| \(video call\))(?:, not starting before \w+ (\d+ \w+) (\d\d:\d\d) London time)?\.$/gm)) {
    const who = m[3]!.split(', ').map((n) => people.find((p) => p.name === n)!);
    const needsRoom = /in the Fleet Room/.test(m[0]);
    const len = Number(m[2]) * MIN;
    const earliest = m[4] ? day(m[4]) + clock(m[5]!) : 0;
    const end = day(win[2]!) + DAY;
    search: for (let u = day(win[1]!) - 2 * 60 * MIN; u < end; u += 15 * MIN) {
      const lon = local(u, 'London');
      if (lon < day(win[1]!) || lon >= end || lon < earliest) continue;
      if (needsRoom && room.some(([a, b]) => lon < b && lon + len > a)) continue;
      if (inOrder && booked.some((x) => ((needsRoom && x.room) || false) && u < x.b && u + len > x.a)) continue;
      for (const p of who) {
        const s = local(u, p.city);
        const e = s + len;
        const d0 = Math.floor(s / DAY) * DAY;
        const wd = D[new Date(s).getUTCDay()]!;
        if (!p.days.includes(wd) || p.off.includes(d0) || s < d0 + p.work[0] || e > d0 + p.work[1]) continue search;
        if (wd === 'Friday' && e > d0 + 12 * 60 * MIN) continue search;
        if (p.busy.some((x) => s < x.b + x.pad && e > x.a - x.pad)) continue search;
        if (p.weekly.some((x) => x.days.includes(wd) && x.not !== d0 && s < d0 + x.b && e > d0 + x.a)) continue search;
        if (inOrder && booked.some((x) => x.who.includes(p.name) && u < x.b + (p.gap ? 15 * MIN : 0) && u + len > x.a - (p.gap ? 15 * MIN : 0))) continue search;
      }
      booked.push({ who: who.map((p) => p.name), room: needsRoom, a: u, b: u + len });
      answer[m[1]!] = new Date(lon).toISOString().slice(0, 16).replace('T', ' ');
      break;
    }
  }
  return answer;
}

// ───────────── Clean the Customer List ─────────────

export function mergeCustomers(prompt: string): { clusters: string[][]; golden: Record<string, { email: string | null; phone: string | null }> } {
  const clean = (s: string) => s.toLowerCase().replace(/[^\p{L}\d]/gu, '');
  const nick = new Map<string, number>();
  between(prompt, 'Nickname table: ', '.\n').split('; ').forEach((g, i) => g.split(' = ').forEach((n) => nick.set(clean(n), i)));
  const shared = new Set(/before the @ is one of (.+?) is a shared/.exec(prompt)![1]!.split(', '));
  const csv = prompt.slice(prompt.indexOf('EXPORT (CSV')).split('\n').slice(1).filter((l) => /^[MB]-\d+,/.test(l));
  const rec = csv.map((l) => {
    const c = l.split(',');
    const digits = c[5]!.replace(/\D/g, '').replace(/^44/, '0');
    return { id: c[0]!, first: clean(c[1]!), last: clean(c[2]!), dob: c[3]!, email: c[4]!.toLowerCase(), phone: digits, post: clean(c[6]!), addr: clean(c[7]!), seen: c[9]!, gone: c[10] === 'gone away', notes: c.slice(11).join(',') };
  });
  const sameFirst = (a: string, b: string) => !!a && !!b && (a === b || (nick.has(a) && nick.get(a) === nick.get(b)));
  const mac = (s: string) => s.replace(/^mac/, 'mc');
  const oneOff = (a: string, b: string): boolean => {
    if (Math.abs(a.length - b.length) > 1) return false;
    if (a.length > b.length) return oneOff(b, a);
    let i = 0;
    while (i < a.length && a[i] === b[i]) i++;
    return a.length === b.length ? a.slice(i + 1) === b.slice(i + 1) : a.slice(i) === b.slice(i + 1);
  };
  const sameLast = (a: string, b: string) => !!a && !!b && (mac(a) === mac(b) || (a.length >= 5 && b.length >= 5 && oneOff(a, b)) || (mac(a).length >= 5 && mac(b).length >= 5 && oneOff(mac(a), mac(b))));
  type R = (typeof rec)[number];
  // A record may have its two name fields swapped: try it both ways round.
  const ways = (r: R) => [[r.first, r.last], [r.last, r.first]] as const;
  const names = (a: R, b: R, needLast: boolean) => ways(a).some(([f1, l1], i) => ways(b).some(([f2, l2], j) => !(i && j) && sameFirst(f1, f2) && (!needLast || sameLast(l1, l2))));
  const match = (a: R, b: R) => {
    if (a.dob && b.dob && a.dob !== b.dob) return false;
    if (a.notes.includes(b.id) || b.notes.includes(a.id)) if (/not the same person/i.test(a.notes + b.notes)) return false;
    const first = names(a, b, false);
    const both = names(a, b, true);
    const phone = !!a.phone && a.phone === b.phone;
    const dob = !!a.dob && a.dob === b.dob;
    if (a.email && a.email === b.email && !shared.has(a.email.split('@')[0]!) && first) return true;
    return (phone && both) || (dob && both) || (phone && dob && first) || (both && !!a.post && a.post === b.post && !!a.addr && a.addr === b.addr);
  };
  const root = rec.map((_, i) => i);
  const top = (i: number): number => (root[i] === i ? i : (root[i] = top(root[i]!)));
  for (let i = 0; i < rec.length; i++) for (let j = i + 1; j < rec.length; j++) if (match(rec[i]!, rec[j]!)) root[top(i)] = top(j);
  const groups = new Map<number, R[]>();
  rec.forEach((r, i) => groups.set(top(i), [...(groups.get(top(i)) ?? []), r]));
  const order = (a: R, b: R) => (a.seen !== b.seen ? (a.seen < b.seen ? 1 : -1) : a.id[0] !== b.id[0] ? (a.id[0] === 'M' ? -1 : 1) : a.id < b.id ? -1 : 1);
  const clusters: string[][] = [];
  const golden: Record<string, { email: string | null; phone: string | null }> = {};
  for (const g of groups.values()) {
    if (g.length < 2) continue;
    const s = [...g].sort(order);
    const master = (s.some((r) => !r.gone) ? s.filter((r) => !r.gone) : s)[0]!;
    clusters.push(g.map((r) => r.id));
    golden[master.id] = { email: s.find((r) => r.email && !shared.has(r.email.split('@')[0]!))?.email ?? null, phone: s.find((r) => r.phone)?.phone ?? null };
  }
  return { clusters, golden };
}

// ───────────── Check the Payslips ─────────────

/** Every correct payslip, worked out from the records, the changes and the late items (never from the bureau's drafts). */
export function runPayroll(prompt: string): { wrong_payslips: string[]; corrected: Record<string, Record<string, number>>; employer_ni_total: number } {
  const payDay = /pay day (\d+) (\w+) (\d{4})/.exec(prompt)!;
  const year = Number(payDay[3]);
  const month = monthNo(payDay[2]!);
  const pd = Date.UTC(year, month, Number(payDay[1]));
  const taxMonth = Number(/tax month (\d+)/.exec(prompt)![1]);
  const num = (s: string | undefined) => (s ? pence(s) : 0);
  const recs = between(prompt, 'EMPLOYEE RECORDS\n', '\nCHANGES THIS MONTH');
  const changes = between(prompt, 'CHANGES THIS MONTH', '\nDRAFT PAYSLIPS').split('\n');
  const drafts = between(prompt, 'DRAFT PAYSLIPS', '\nLATE ITEMS');
  const late = between(prompt, 'LATE ITEMS', '\nYOUR ANSWER');
  const wrong: string[] = [];
  const corrected: Record<string, Record<string, number>> = {};
  let employer = 0;
  // Exact fractions as [numerator, denominator] in BigInt keep every "not rounded" step honest.
  const up = (n: bigint, d: bigint) => (2n * n + d) / (2n * d);
  const niRound = (n: bigint, d: bigint) => (n <= 0n ? 0n : (2n * n + d - 1n) / (2n * d)); // half a penny rounds down
  for (const m of recs.matchAll(/^ {2}(E\d+) (.+?) \((.+?)\), NI number.*?: (.+)$/gm)) {
    const id = m[1]!;
    const r = m[4]!;
    const mine = changes.filter((l) => l.startsWith(`  ${id}:`)).map((l) => l.slice(7));
    const text = mine.join('\n');
    const salary = num(/salary £([\d,.]+) a year/.exec(r)?.[1]);
    const weekly = Number(/, ([\d.]+) hrs\/week/.exec(r)?.[1] ?? 0);
    const rate = num(/hourly £([\d.]+)/.exec(r)?.[1]);
    let gross = 0n;
    if (rate) gross = up(BigInt(Math.round(Number(/([\d.]+) hours worked/.exec(text)![1]) * 100)) * BigInt(rate), 100n);
    else {
      const start = /(?:first day \w+ |new starter from )(\d+) (\w+) (\d{4})/.exec(text);
      const monthly = up(BigInt(salary), 12n);
      if (start) {
        const wd = (a: number, b: number) => { let n = 0; for (let t = a; t <= b; t += DAY) if (new Date(t).getUTCDay() % 6) n++; return n; };
        const last = Date.UTC(year, month + 1, 0);
        const s = Date.UTC(Number(start[3]), monthNo(start[2]!), Number(start[1]));
        gross = up(monthly * BigInt(wd(s, last)), BigInt(wd(Date.UTC(year, month, 1), last)));
      } else gross = monthly;
      const ot = (hours: string | undefined, times2: bigint) => (hours ? up(BigInt(Math.round(Number(hours) * 100)) * BigInt(salary) * 100n * times2, 100n * 52n * BigInt(Math.round(weekly * 100)) * 2n) : 0n);
      let plain = /(?:^|\n)([\d.]+) hours overtime/.exec(text)?.[1];
      const resign = new RegExp(`${id}'s timesheet was wrong, it should be ([\\d.]+) hours overtime`).exec(late);
      if (resign) plain = resign[1];
      gross += ot(plain, 3n);
      gross += ot(/([\d.]+) hours on Sunday/.exec(text)?.[1], 4n);
      for (const b of text.matchAll(/([\d.]+) hours (?:worked )?on (?:the )?bank holiday/g)) gross += ot(b[1], 4n);
      const bonus = /(?:bonus|commission)[^£]*£([\d,.]+\d)/.exec(text);
      if (bonus) gross += BigInt(num(bonus[1]));
      const unpaid = /(\d+(?:\.5)?) (?:day'?s?|days) (?:of )?unpaid/.exec(text) ?? /unpaid (?:leave|absence)[^\d]*(\d+)/.exec(text);
      const sick = /off sick for (\d+) consecutive working days/.exec(text);
      if (unpaid) gross -= up(BigInt(salary) * BigInt(Number(unpaid[1]) * 2), 520n);
      if (sick) {
        const n = Number(sick[1]);
        gross -= up(BigInt(salary) * BigInt(n), 260n);
        if (num(/average weekly earnings £([\d.,]+\d)/.exec(text)![1]) >= 12500) gross += BigInt(Math.max(0, n - 3) * 2375);
      }
    }
    gross -= BigInt(num(/Cycle to Work salary sacrifice £([\d.]+)/.exec(r)?.[1]));
    const qe = (g: bigint) => { const x = (g < 418900n ? g : 418900n) - 52000n; return x > 0n ? x : 0n; };
    let pension = 0n;
    if (/pension by salary sacrifice/.test(r)) gross -= up(qe(gross) * 5n, 100n);
    else if (/pension: enrolled/.test(r)) pension = up(qe(gross) * 5n, 100n);
    // Tax.
    let code = /tax code on file ([A-Z0-9]+)\b/.exec(r)?.[1] ?? 'from the P45';
    let m1 = /week 1\/month 1 basis/.test(r);
    let prevPay = BigInt(num(/previous taxable pay this tax year £([\d,.]+\d)/.exec(r)?.[1]));
    let prevTax = BigInt(num(/tax paid £([\d,.]+\d)$/.exec(r)?.[1]));
    const p45 = /P45 from the previous employer: leaving date .*?, tax code (\w+), total pay to date £([\d,.]+\d), total tax to date £([\d,.]+\d)/.exec(text);
    if (p45) [code, prevPay, prevTax] = [p45[1]!, BigInt(num(p45[2])), BigInt(num(p45[3]))];
    const st = /starter checklist statement (\w)/.exec(text)?.[1];
    if (st) [code, m1] = st === 'C' ? ['BR', false] : ['1257L', st === 'B'];
    const notice = new RegExp(`${id} [^:]*, new tax code (\\w+), cumulative`).exec(prompt.slice(prompt.indexOf('CHANGES THIS MONTH')));
    if (notice) [code, m1] = [notice[1]!, false];
    const taxable = gross - pension;
    let tax: bigint;
    if (code === 'BR') tax = (taxable * 20n) / 100n;
    else if (code === 'D0') tax = (taxable * 40n) / 100n;
    else {
      const t = BigInt(m1 ? 1 : taxMonth);
      const annual = BigInt(Number(/\d+/.exec(code)![0]) * 1000);
      const free = up(annual * t, 12n) * (code[0] === 'K' ? -1n : 1n);
      let toDate = (m1 ? 0n : prevPay) + taxable - free;
      toDate = toDate > 0n ? toDate / 100n : 0n; // whole pounds, rounded down
      const lim = (a: bigint) => (a * t + 11n) / 12n;
      const a = lim(37700n);
      const b = lim(125140n);
      const min = (x: bigint, y: bigint) => (x < y ? x : y);
      const pos = (x: bigint) => (x > 0n ? x : 0n);
      tax = min(toDate, a) * 20n + pos(min(toDate, b) - a) * 40n + pos(toDate - b) * 45n; // pounds × percent = pence
      tax -= m1 ? 0n : prevTax;
      if (code[0] === 'K') tax = min(tax, taxable / 2n);
    }
    // National Insurance.
    const dob = /DOB (\d+)\/(\d+)\/(\d{4})/.exec(r)!;
    const age = year - Number(dob[3]) - (Date.UTC(year, Number(dob[2]) - 1, Number(dob[1])) > pd ? 1 : 0);
    const over = (x: bigint, lo: bigint, hi?: bigint) => { const v = (hi !== undefined && x > hi ? hi : x) - lo; return v > 0n ? v : 0n; };
    const dir = /NIable pay to date before this month £([\d,.]+\d), employee NI paid £([\d,.]+\d), employer NI paid £([\d,.]+\d)/.exec(r);
    let ni: bigint;
    let er: bigint;
    if (dir) {
      const y = BigInt(num(dir[1])) + gross;
      ni = niRound(over(y, 1257000n, 5027000n) * 8n + over(y, 5027000n) * 2n, 100n) - BigInt(num(dir[2]));
      er = niRound(over(y, 500000n) * 15n, 100n) - BigInt(num(dir[3]));
    } else {
      const old = age >= 66;
      ni = old ? 0n : niRound(over(gross, 104800n, 418900n) * 8n + over(gross, 418900n) * 2n, 100n);
      er = niRound(over(gross, /apprentice \(on an/.test(r) && age < 25 ? 418900n : 41700n) * 15n, 100n);
    }
    employer += Number(er);
    const plan = /student loan: ([^;]+)/.exec(r)![1]!;
    const over9 = { 'Plan 1': 217200n, 'Plan 2': 237200n, 'Plan 4': 272800n } as Record<string, bigint>;
    let loan = 0n;
    for (const [k, v] of Object.entries(over9)) if (plan.includes(k)) loan += ((over(gross, v) * 9n) / 10000n) * 100n;
    if (/Postgraduate/.test(plan)) loan += ((over(gross, 175000n) * 6n) / 10000n) * 100n;
    const net = gross - tax - ni - pension - loan;
    const right = { gross, tax, ni, pension, student_loan: loan, net };
    const slip = drafts.slice(drafts.indexOf(`| ${id} `)).split('\n\n')[0]!;
    const shown = (label: string) => BigInt(num(new RegExp(`${label}\\s+(-?[\\d,.]+)`).exec(slip)?.[1]));
    const draft = { gross: shown('GROSS PAY'), tax: shown('PAYE tax'), ni: shown('Employee NI'), pension: shown('Pension \\(employee\\)'), student_loan: shown('Student loan'), net: shown('NET PAY') };
    if ((Object.keys(right) as Array<keyof typeof right>).some((k) => right[k] !== draft[k])) {
      wrong.push(id);
      corrected[id] = Object.fromEntries(Object.entries(right).map(([k, v]) => [k, Number(v) / 100]));
    }
  }
  return { wrong_payslips: wrong, corrected, employer_ni_total: employer / 100 };
}

// ───────────── Reconcile the Account: does the stored answer tie out? ─────────────

/** Problems with a stored reconciliation, using only the two printed tables (empty = it ties out to the penny). */
export function bankProblems(prompt: string, key: { bank: Record<string, string | string[]>; ledger: Record<string, string | string[]>; differences: Record<string, { amount: number }>; adjusted_balance: number }): string[] {
  const out: string[] = [];
  const amount = new Map<string, number>();
  for (const m of prompt.matchAll(/^(B\d+) \w+ \d+ \w+ \| .+? \| ([\d,.]*) \| ([\d,.]*) \| [\d,.-]+$/gm)) amount.set(m[1]!, m[2] ? -pence(m[2]) : pence(m[3]!));
  for (const m of prompt.matchAll(/^(L\d+) \w+ \d+ \w+ \| .+? \| .+? \| ([\d,.]*) \| ([\d,.]*)$/gm)) amount.set(m[1]!, m[2] ? -pence(m[2]) : pence(m[3]!));
  const list = (v: string | string[]) => (Array.isArray(v) ? v : [v]);
  const isId = (v: string) => /^[BLP]\d+$/.test(v);
  const prior = new Map([...prompt.matchAll(/^ {2}(P\d+) .+ \| (payment|receipt) ([\d,.]+)$/gm)].map((m) => [m[1]!, m[2] === 'payment' ? -pence(m[3]!) : pence(m[3]!)]));
  const ids = [...amount.keys()];
  if (ids.filter((x) => x[0] === 'B').sort().join() !== Object.keys(key.bank).sort().join()) out.push('bank lines');
  if (ids.filter((x) => x[0] === 'L').sort().join() !== Object.keys(key.ledger).sort().join()) out.push('cash-book lines');
  for (const [side, other] of [[key.bank, key.ledger], [key.ledger, key.bank]] as const) {
    for (const [id, v] of Object.entries(side)) for (const x of list(v)) if (isId(x) && x[0] !== 'P' && !list(other[x]!).includes(id)) out.push(`${id} → ${x} is one-way`);
  }
  let adjusted = pence(/Cash-book closing balance (-?£[\d,.]+\d)/.exec(prompt)![1]!);
  for (const [b, v] of Object.entries(key.bank)) {
    if (!isId(list(v)[0]!)) adjusted += amount.get(b)!;
    else if (list(v)[0]![0] === 'P') {
      if (prior.get(list(v)[0]!) !== amount.get(b)) out.push(`${b} is not last month's item`);
    } else {
      const partners = new Set(list(v).flatMap((l) => list(key.ledger[l]!)));
      const gap = [...partners].reduce((s, x) => s + amount.get(x)!, 0) - list(v).reduce((s, x) => s + amount.get(x)!, 0);
      if (gap !== Math.round((key.differences[b]?.amount ?? 0) * 100)) out.push(`${b} differs by ${gap}`);
    }
  }
  for (const d of Object.values(key.differences)) adjusted += Math.round(d.amount * 100);
  for (const [l, v] of Object.entries(key.ledger)) if (v === 'duplicate_entry') adjusted -= amount.get(l)!;
  if (adjusted !== Math.round(key.adjusted_balance * 100)) out.push(`adjusted balance ${adjusted / 100}`);
  return out;
}

// ───────────── What Changed in the Contract?: only the listed clauses really differ ─────────────

const WORDS: Record<string, number> = {};
('one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen').split(' ').forEach((w, i) => (WORDS[w] = i + 1));

/** The clauses of version 2 whose number (or money, or wording) matches nothing in version 1, and the clauses of version 1 that vanished. */
export function contractDifferences(prompt: string): { changed: string[]; gone: string[] } {
  const clauses = (v: 1 | 2) => {
    const s = between(prompt, `<<< VERSION ${v}`, '\n>>>');
    return new Map([...s.matchAll(/^(S?\d+\.\d+)\s+(.+)$/gm)].map((m) => [m[1]!, m[2]!]));
  };
  const a = clauses(1);
  const b = clauses(2);
  /** Formatting removed; cross-references replaced by the text of the clause they point at. */
  const plain = (t: string, all: Map<string, string>, deep = true): string => t
    .replace(/\b(?:[a-z]+[ -])*?\w+ \((\d+)\) (?=\w)/gi, (m, n: string) => (/^[a-z -]+\(/i.test(m) && m.toLowerCase().split(/[ -]/).some((w) => WORDS[w] || /ty$|hundred/.test(w)) ? m.replace(/(?:(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|\w+teen|\w+ty|hundred|and)[ -])+\(\d+\)/i, n) : m))
    .replace(/clauses? (S?\d+\.\d+)/g, (_m, id: string) => (deep ? `clause «${plain(all.get(id) ?? '?', all, false).replace(/[\d,.]+/g, '#').slice(0, 60)}»` : 'clause'))
    .replace(/£([\d,]+)\.00\b/g, '£$1').replace(/ per cent/g, '%').replace(/organis/g, 'organiz').toLowerCase().replace(/[“”"’']/g, '').replace(/\s+/g, ' ').trim();
  const before = new Set([...a.values()].map((t) => plain(t, a)));
  const after = new Set([...b.values()].map((t) => plain(t, b)));
  return { changed: [...b].filter(([, t]) => !before.has(plain(t, b))).map(([k]) => k), gone: [...a].filter(([, t]) => !after.has(plain(t, a))).map(([k]) => k) };
}
