/**
 * Second opinions on two planning tests (tests/work/stock-reorder.json, delivery-routes.json): the plan is
 * worked out again from the PROMPT TEXT with code that shares nothing with ../realworld-ops/.
 */
const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const DAY = 86400000;
const pence = (s: string) => Math.round(Number(s.replace(/[£,]/g, '')) * 100);
/** Bank holidays (England and Wales) that fall in the weeks these cases cover. */
const BANK_HOLIDAYS = ['2026-05-04', '2026-05-25', '2026-08-31', '2026-12-25', '2026-12-28', '2027-01-01'].map((d) => Date.parse(d));

export function solveReorder(prompt: string): number {
  const t = /Today is Mon (\d+) (\w+) (\d{4})/.exec(prompt)!;
  const year = Number(t[3]);
  const today = Date.UTC(year, MON.indexOf(t[2]!), Number(t[1]));
  const date = (s: string) => {
    const m = /(\d+) (\w{3})/.exec(s)!;
    const d = Date.UTC(year, MON.indexOf(m[2]!), Number(m[1]));
    return d < today - 200 * DAY ? Date.UTC(year + 1, MON.indexOf(m[2]!), Number(m[1])) : d;
  };
  const week = (d: number) => Math.round((d - today) / DAY / 7) + 1;
  const suppliers = [...prompt.matchAll(/^- (\w\w) .+?: lead time.*?arrives Mon ([^,]+), week \d\); (.*)(?:\n  .* from Mon (\d+ \w+) to Sun (\d+ \w+))?/gm)].map((m) => {
    const arrive = week(date(m[2]!));
    const s = m[3]!;
    const stated = /their next delivery after that is Mon (\d+ \w+)/.exec(s);
    let next = stated ? week(date(stated[1]!)) : arrive + (/two Mondays after/.test(s) ? 2 : 1);
    if (m[4]) while (next >= week(date(m[4])) && next < week(date(m[5]!) + DAY)) next++;
    return { id: m[1]!, arrive, until: next - 1, charge: pence(/delivery charge (£[\d.,]+\d)/.exec(s)![1]!), free: pence(/less than (£[\d.,]+\d)/.exec(s)![1]!), min: pence(/minimum order (£[\d.,]+\d)/.exec(s)?.[1] ?? '0') };
  });
  const cap = pence(/must not cost more than (£[\d,.]+\d)/.exec(prompt)![1]!);
  const heads = /^SKU \| (\d.*)$/m.exec(prompt)![1]!.split(' | ');
  const history = new Map([...prompt.matchAll(/^([CH]\d\d) \| ([\d*]+(?: \| [\d*]+)+)$/gm)].map((m) => [m[1]!, m[2]!.split(' | ')]));
  const promo = /promotion in week (\d+) \([^)]*\) on ([^:]+): those/.exec(prompt);
  const closed = /closed on bank holidays/.test(prompt);
  const recount = /count sheet was wrong for (\w+) .*: we actually have (\d+)/.exec(prompt);
  interface Item { supplier: string; options: number[] }
  const items: Item[] = [];
  for (const m of prompt.matchAll(/^([CH]\d\d) \| .+? \| (\w\w) \| (\d+) \| £([\d.]+)(?: \(£([\d.]+) per case for (\d+)\+ cases\))? \| (\d+) \| (\d+) \| ([^|]+) \| (.+)$/gm)) {
    const [, sku, sup, size, price, bulk, bulkAt, moq, max, stockText, open] = m as unknown as string[];
    const caseSize = Number(size);
    const s = suppliers.find((x) => x.id === sup)!;
    const st = /^(?:(\d+) cases \+ )?(\d+)$/.exec(stockText!)!;
    let stock = Number(st[1] ?? 0) * caseSize + Number(st[2]);
    if (recount && recount[1] === sku) stock = Number(recount[2]);
    const arrivals = [...open!.matchAll(/(\d+) arriving Mon (\d+ \w+)/g)].map((a) => ({ week: week(date(a[2]!)), qty: Number(a[1]) }));
    const normal = history.get(sku!)!.filter((v, i) => !v.includes('*') && !/BH|CLOSED/.test(heads[i]!)).slice(-4).map(Number);
    const F = Math.ceil(normal.reduce((a, b) => a + b, 0) / normal.length);
    const demand = (w: number) => {
      const start = today + (w - 1) * 7 * DAY;
      const n = BANK_HOLIDAYS.filter((h) => h >= start && h < start + 7 * DAY).length;
      let f = n === 0 ? F : closed ? Math.ceil((F * (7 - n)) / 7) : Math.ceil(1.5 * F);
      if (promo && Number(promo[1]) === w && promo[2]!.split(/, | and /).includes(sku!)) f *= 2;
      return f;
    };
    const safety = Math.ceil(F / 2);
    const options: number[] = [];
    for (let n = 0; n <= 60; n++) {
      const q = n * caseSize;
      if (n > 0 && q < Number(moq)) continue;
      let level = stock;
      let ok = true;
      for (let w = 1; w <= s.until; w++) {
        level += arrivals.filter((a) => a.week === w).reduce((x, a) => x + a.qty, 0) + (w === s.arrive ? q : 0);
        if (w === s.arrive && n > 0 && level > Number(max)) ok = false;
        level -= demand(w);
        if (w >= s.arrive && level < safety) ok = false;
      }
      if (ok) options.push(n * (bulk && n >= Number(bulkAt) ? pence(bulk) : pence(price!)));
    }
    items.push({ supplier: sup!, options });
  }
  let total = 0;
  for (const s of suppliers) {
    // Every reachable goods total for this supplier, then the cheapest once its delivery terms are applied.
    let sums = new Set([0]);
    for (const it of items.filter((x) => x.supplier === s.id)) {
      const next = new Set<number>();
      for (const a of sums) for (const b of it.options) if (a + b <= cap) next.add(a + b);
      sums = next;
    }
    let best = Infinity;
    for (const g of sums) if (g === 0 || g >= s.min) best = Math.min(best, g + (g > 0 && g < s.free ? s.charge : 0));
    total += best;
  }
  return total <= cap ? total : NaN;
}

/** Least total van minutes: for every set of drops the quickest single-van run, then the best way to share the drops out. */
export function solveRoutes(prompt: string): number {
  const clock = (s: string) => Number(s.slice(0, 2)) * 60 + Number(s.slice(3, 5));
  const open = clock(/Opens (\d\d:\d\d)/.exec(prompt)![1]!);
  const close = clock(/must be back by (\d\d:\d\d)/.exec(prompt)![1]!);
  const vans = [...prompt.matchAll(/carries up to ([\d,]+) kg/g)].map((m) => Number(m[1]!.replace(',', '')));
  let drops = [...prompt.matchAll(/^(D\d\d) \| .+? \| (\d+) kg \| (\d+) min \| (.+)$/gm)].map((m) => {
    const w = m[4]!;
    const a = /from (\d\d:\d\d)/.exec(w) ?? /^(\d\d:\d\d)–/.exec(w);
    const b = /by (\d\d:\d\d)/.exec(w) ?? /–(\d\d:\d\d)/.exec(w);
    return { id: m[1]!, kg: Number(m[2]), unload: Number(m[3]), from: a ? clock(a[1]!) : 0, by: b ? clock(b[1]!) : Infinity };
  });
  const rows = new Map([...prompt.matchAll(/^(Depot|D\d\d) \| ([\d-]+(?: \| [\d-]+)+)$/gm)].map((m) => [m[1]!, m[2]!.split(' | ').map((x) => (x === '-' ? 0 : Number(x)))]));
  const cols = ['Depot', ...drops.map((d) => d.id)];
  const extra = Number(/takes (\d+) minutes longer/.exec(prompt)?.[1] ?? 0);
  const slow = new Set<string>();
  const news = /road is closed.*?longer/.exec(prompt)?.[0] ?? '';
  for (const m of news.matchAll(/between (the depot|D\d\d)(?: \([^)]*\))? and (D\d\d)/g)) {
    const a = m[1] === 'the depot' ? 'Depot' : m[1]!;
    slow.add(`${a}|${m[2]}`).add(`${m[2]}|${a}`);
  }
  const time = (a: string, b: string) => rows.get(a)![cols.indexOf(b)]! + (slow.has(`${a}|${b}`) ? extra : 0);
  const gone = /(D\d\d) \([^)]*\) has just cancelled/.exec(prompt)?.[1];
  drops = drops.filter((d) => d.id !== gone);
  const n = drops.length;
  // state per (set, last drop): the undominated (minutes so far, driving since the last break) pairs
  const states: Array<Array<Array<[number, number]>>> = Array.from({ length: 1 << n }, () => Array.from({ length: n }, () => []));
  const put = (set: number, i: number, t: number, d: number) => {
    const list = states[set]![i]!;
    if (list.some(([a, b]) => a <= t && b <= d)) return;
    states[set]![i] = [...list.filter(([a, b]) => !(t <= a && d <= b)), [t, d]];
  };
  const visit = (set: number, i: number, at: number, driven: number, leg: number) => {
    const drop = drops[i]!;
    if (driven + leg > 270 || at + leg > drop.by) return;
    const done = Math.max(at + leg, drop.from) + drop.unload;
    put(set, i, done, driven + leg);
    put(set, i, done + 45, 0);
  };
  const D = drops.map((a) => drops.map((b) => time(a.id, b.id)));
  const H = drops.map((a) => time('Depot', a.id));
  for (let i = 0; i < n; i++) visit(1 << i, i, open, 0, H[i]!);
  const run = new Float64Array(1 << n).fill(Infinity);
  const load = new Float64Array(1 << n);
  for (let set = 1; set < 1 << n; set++) {
    const low = Math.log2(set & -set);
    load[set] = load[set & (set - 1)]! + drops[low]!.kg;
    for (let i = 0; i < n; i++) {
      for (const [t, d] of states[set]![i]!) {
        if (d + H[i]! <= 270 && t + H[i]! <= close) run[set] = Math.min(run[set]!, t + H[i]! - open);
        for (let j = 0; j < n; j++) if (!(set & (1 << j))) visit(set | (1 << j), j, t, d, D[i]![j]!);
      }
      states[set]![i] = [];
    }
  }
  run[0] = 0;
  let best = new Float64Array(1 << n).fill(Infinity);
  best[0] = 0;
  for (const van of vans) {
    const next = best.slice();
    for (let set = 1; set < 1 << n; set++) for (let sub = set; sub; sub = (sub - 1) & set) if (load[sub]! <= van && best[set ^ sub]! + run[sub]! < next[set]!) next[set] = best[set ^ sub]! + run[sub]!;
    best = next;
  }
  return best[(1 << n) - 1]!;
}
