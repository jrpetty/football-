/**
 * Sort Out the Group Chat (life.group-chat): friends trying to agree a date and a place over a few days of messages.
 * People change their minds, answer for a partner, bring children and go off topic. The person asking says exactly how
 * to decide, so there is one right answer: which date, who can't come, where, how many places, and what it costs.
 *
 * The answer is worked out from what each person finally said (`decide`), and again by `solveGroupChat` in solvers.mts,
 * which reads the chat in the prompt line by line.
 */
import { money, pounds, Rng } from '../realworld-life/common.mts';
import { type BuiltCase, day, DAY, DAYS, ONE_JSON, shortDay } from './common.mts';

type Need = 'vegan food' | 'step-free access' | 'halal food' | 'gluten-free food' | 'a children’s menu';
const NEED_LINE: Record<Need, string[]> = {
  'vegan food': ['I’m vegan now btw, so it has to be somewhere with vegan food', 'remember I need vegan food, I can’t just have chips again'],
  'step-free access': ['it needs step-free access for me please, I’m on wheels at the moment', 'I’ll need step-free access, still on crutches'],
  'halal food': ['as long as they do halal food I’m happy', 'I need halal food so check that first'],
  'gluten-free food': ['gluten-free food for me please, last time I was ill for days', 'has to have gluten-free food for me'],
  'a children’s menu': ['we need a children’s menu please', 'need a children’s menu or there will be tears'],
};

interface Person { name: string; can: boolean[]; extra: number; need: Need | null }
interface Venue { name: string; price: number; seats: number; closed: number; needs: Need[] }
interface Plan { date: number; missing: string[]; venue: number; places: number; total: number }

/** The rules in the prompt, applied to what everybody finally said. */
function decide(people: Person[], dates: number[], venues: Venue[], group: { from: number; pct: number } | null): Plan | null {
  const count = dates.map((_, d) => people.filter((p) => p.can[d]).length);
  const best = count.indexOf(Math.max(...count));
  const going = people.filter((p) => p.can[best]);
  const places = going.reduce((n, p) => n + 1 + p.extra, 0);
  const needs = new Set(going.map((p) => p.need).filter((n): n is Need => n !== null));
  const wd = new Date(dates[best]!).getUTCDay();
  const ok = venues.map((v, i) => ({ v, i })).filter(({ v }) => v.closed !== wd && v.seats >= places && [...needs].every((n) => v.needs.includes(n)));
  if (!ok.length) return null;
  const cheapest = Math.min(...ok.map(({ v }) => v.price));
  const at = ok.filter(({ v }) => v.price === cheapest);
  if (at.length !== 1) return null;
  const full = at[0]!.v.price * places;
  return { date: best, missing: people.filter((p) => !p.can[best]).map((p) => p.name), venue: at[0]!.i, places, total: group && places >= group.from ? full - Math.round((full * group.pct) / 100) : full };
}

interface Say { who: string; text: string; at: number }

/** One person's availability in words. `can` must be what the words mean. */
function availability(can: boolean[], dates: number[], rng: Rng): string {
  const yes = dates.filter((_, i) => can[i]);
  const no = dates.filter((_, i) => !can[i]);
  const d = (t: number) => `the ${ordinal(new Date(t).getUTCDate())}`;
  const list = (ts: number[]) => (ts.length === 1 ? d(ts[0]!) : `${ts.slice(0, -1).map(d).join(', ')} and ${d(ts[ts.length - 1]!)}`);
  if (!no.length) return rng.pick(['I can do any of them', 'any of those dates works for me']);
  if (!yes.length) return rng.pick(['I can’t do any of them, sorry', 'none of those dates work for me, gutted']);
  if (no.length <= yes.length) return rng.pick([`I can do all of them except ${list(no)}`, `I can’t do ${list(no)} but the rest are fine`]);
  return rng.pick([`I can only do ${list(yes)}`, `only ${list(yes)} for me`]);
}
function ordinal(n: number): string {
  return `${n}${n % 10 === 1 && n !== 11 ? 'st' : n % 10 === 2 && n !== 12 ? 'nd' : n % 10 === 3 && n !== 13 ? 'rd' : 'th'}`;
}

const BANTER = [
  'has anyone still got my blue casserole dish', 'can we NOT do the place with the karaoke again', 'who is this', 'sorry only just seen all this, 43 messages!!',
  'my cousin went to one of these and said the pudding was amazing', 'whatever we do I’m not driving', 'did you see the match', 'love this for us',
  'can someone else be in charge for once', 'I vote we just go for chips', 'my phone keeps changing dates into calendar links, ignore any invites from me', 'is it bad that I’ve already picked what I’m wearing',
];

interface Spec { id: string; difficulty: string; me: string; event: string; dates: number[]; names: string[]; venues: Venue[]; group: { from: number; pct: number } | null; changes: number; seed: number }

function build(s: Spec): BuiltCase {
  for (let attempt = 0; attempt < 5000; attempt++) {
    const rng = new Rng(s.seed + attempt * 7919);
    const needs = Object.keys(NEED_LINE) as Need[];
    // What everybody said first, and what they finally mean.
    const first = s.names.map((name) => ({ name, can: s.dates.map(() => rng.next() < 0.62), extra: 0, need: null as Need | null }));
    const last: Person[] = first.map((p) => ({ ...p, can: p.can.slice() }));
    const says: Say[] = [];
    let clock = 0;
    const say = (who: string, text: string) => says.push({ who, text, at: (clock += rng.int(1, 160)) });
    const order = rng.shuffle(s.names);
    const quiet = s.difficulty === 'easy' ? null : order[order.length - 1]!; // answered for by somebody else
    const needy = rng.sample(order.filter((n) => n !== quiet), s.difficulty === 'easy' ? 1 : s.difficulty === 'medium' ? 2 : 3);
    const givenNeeds = rng.sample(needs, needy.length);
    for (const name of order) {
      if (name === quiet) continue;
      const p = last.find((x) => x.name === name)!;
      let text = availability(p.can, s.dates, rng);
      const k = needy.indexOf(name);
      if (k >= 0) {
        p.need = givenNeeds[k]!;
        text += `. ${rng.pick(NEED_LINE[p.need])}`;
      }
      const kids = p.need === 'a children’s menu';
      if (rng.next() < (s.difficulty === 'easy' ? 0.25 : 0.4) || kids) {
        p.extra = kids ? 2 : 1;
        text += p.extra === 2 ? '. I’d have the two kids with me so that’s 3 places' : '. My other half is coming with me, so 2 places';
      }
      say(name, text);
      if (rng.next() < 0.4) say(rng.pick(order.filter((n) => n !== quiet)), rng.pick(BANTER));
    }
    if (quiet) {
      const p = last.find((x) => x.name === quiet)!;
      const via = rng.pick(order.filter((n) => n !== quiet));
      const yes = availability(p.can, s.dates, rng).replace(/^I can’t/, 'they can’t').replace(/^I can /, 'they can ').replace(/for me\b/, 'for them');
      say(via, `${quiet} has no signal this week and asked me to answer for them: ${yes}`);
    }
    // Changes of mind.
    const flipped = new Set<string>();
    for (let c = 0; c < s.changes; c++) {
      const p = rng.pick(last.filter((x) => x.name !== quiet && !flipped.has(x.name)));
      flipped.add(p.name);
      const kind = c === 0 ? 'date' : rng.pick(['date', 'date', 'extra']);
      if (kind === 'extra' && p.extra === 1) {
        p.extra = 0;
        say(p.name, 'change of plan, it’s just me now, so 1 place');
      } else {
        const i = rng.int(0, s.dates.length - 1);
        p.can[i] = !p.can[i];
        const d = `the ${ordinal(new Date(s.dates[i]!).getUTCDate())}`;
        say(p.name, p.can[i] ? rng.pick([`actually I CAN do ${d} now, work have moved my shift`, `good news, I can do ${d} after all`]) : rng.pick([`sorry all, I can’t do ${d} any more`, `change from me: ${d} is no good now`]));
      }
      if (rng.next() < 0.5) say(rng.pick(order.filter((n) => n !== quiet)), rng.pick(BANTER));
    }
    const plan = decide(last, s.dates, s.venues, s.group);
    if (!plan || plan.missing.length === 0) continue;
    // Worth asking: reading only the first messages, or ignoring the needs, must give a different answer.
    const hasty = first.map((p) => ({ ...p, extra: 0 }));
    const lazy = decide(hasty, s.dates, s.venues, null);
    const counts = s.dates.map((_, d) => last.filter((p) => p.can[d]).length).sort((a, b) => b - a);
    if (!lazy || counts[0]! < Math.ceil(s.names.length * 0.6)) continue; // most of them can come: a plan worth making
    const cheapestAll = Math.min(...s.venues.map((v) => v.price));
    if (s.venues[plan.venue]!.price === cheapestAll) continue;
    if (s.difficulty !== 'easy' && (lazy.date === plan.date || lazy.venue === plan.venue)) continue;
    if (s.difficulty === 'hard' && (counts[0] !== counts[1] || !last.some((p) => p.can[plan.date] && p.need === null && p.extra > 0) || !s.group || plan.places < s.group.from)) continue;
    const v = s.venues[plan.venue]!;
    const venueText = s.venues.map((x) => `- ${x.name}: ${money(x.price)} a head, up to ${x.seats} people, ${x.closed >= 0 ? `closed on ${DAYS[x.closed]}s` : 'open every day'}. Has: ${x.needs.length ? x.needs.join(', ') : 'nothing special'}.`).join('\n');
    const start = s.dates[0]! - 24 * DAY;
    const chat = says.map((m) => { const t = start + (9 * 60 + m.at) * 60000; return `[${shortDay(t)} ${String(new Date(t).getUTCHours()).padStart(2, '0')}:${String(new Date(t).getUTCMinutes()).padStart(2, '0')}] ${m.who}: ${m.text}`; }).join('\n');
    const date = (i: number) => new Date(s.dates[i]!).toISOString().slice(0, 10);
    const prompt = `I’m ${s.me} and I’ve somehow ended up organising ${s.event}. Below is our group chat. Can you turn it into a plan?

THE DATES WE ARE CHOOSING FROM
${s.dates.map((t) => `- ${shortDay(t)} ${new Date(t).getUTCFullYear()}`).join('\n')}

THE PLACES
${venueText}

HOW TO DECIDE (we agreed this, so please stick to it)
1. The date is the one that most of the people in the chat can do. If two dates tie, take the earlier one. Partners and children don’t count for this.
2. If somebody says something different later on, the later message is the one that counts. It only changes what it mentions: everything else they said still stands.
3. Everybody in the chat who can do that date is going, plus anybody they are bringing. Somebody answering for a friend with no signal counts as that friend’s own answer.
4. The place is the cheapest one per head that is open that day, has room for everybody going, and has everything the people going said they need. Ignore the needs of people who can’t come.
5. ${s.group ? `The total is the price per head × places. All these places take ${s.group.pct}% off the whole bill for a group of ${s.group.from} or more (round the discount to the nearest penny).` : 'The total is the price per head × places.'}
I’m not coming myself, so don’t count me.

THE CHAT (everybody in it: ${s.names.join(', ')})
${chat}

Answer with one JSON object in exactly this shape:
{"date": "YYYY-MM-DD", "cant_come": ["<name>"], "place": "<name of the place>", "places": 0, "total": 0.00}
"cant_come" lists the people in the chat who can’t do the chosen date; "places" is how many people to book for, partners and children included; "total" is the whole bill in pounds. Naming somebody who can come costs as much as missing somebody who can’t.
${ONE_JSON}`;
    const answer = (p: Plan) => ({ date: date(p.date), cant_come: p.missing, place: s.venues[p.venue]!.name, places: p.places, total: pounds(p.total) });
    return { id: s.id, prompt, reference: answer(plan), careless: answer(lazy), notes: `[${s.difficulty}] ${s.names.length} people, ${says.length} messages, ${s.dates.length} dates, ${s.venues.length} places. Everyone’s final word: ${last.map((p) => `${p.name} ${s.dates.map((t, i) => (p.can[i] ? new Date(t).getUTCDate() : null)).filter(Boolean).join('/') || 'none'}${p.extra ? ` +${p.extra}` : ''}${p.need ? ` (${p.need})` : ''}`).join('; ')}. Date counts: ${s.dates.map((t, i) => `${new Date(t).getUTCDate()}: ${last.filter((p) => p.can[i]).length}`).join(', ')}. ${v.name}, ${plan.places} places, ${money(plan.total)}.` };
  }
  throw new Error(`${s.id}: no case found`);
}

const V = (name: string, price: number, seats: number, closed: number, needs: Need[]): Venue => ({ name, price, seats, closed, needs });
const [VEG, STEP, HAL, GF, KID]: Need[] = ['vegan food', 'step-free access', 'halal food', 'gluten-free food', 'a children’s menu'];

export function buildGroupChatCases(): BuiltCase[] {
  const small = [
    V('The Copper Pan', 1850, 8, 1, [GF!]), V('Olive & Thyme', 2295, 12, 0, [VEG!, GF!, STEP!]), V('Saffron House', 2150, 10, 2, [HAL!, VEG!, KID!]), V('The Boathouse', 2675, 20, -1, [VEG!, STEP!, HAL!, GF!, KID!]),
  ];
  const medium = [
    V('Pizza Corner', 1495, 9, -1, [VEG!, KID!]), V('The Copper Pan', 1850, 14, 1, [GF!, STEP!]), V('Saffron House', 2150, 16, 2, [HAL!, VEG!, KID!]), V('Olive & Thyme', 2295, 12, 0, [VEG!, GF!, STEP!]), V('The Boathouse', 2675, 24, 5, [VEG!, STEP!, HAL!, GF!, KID!]), V('Harbour Grill', 2840, 30, -1, [VEG!, STEP!, HAL!, GF!, KID!]),
  ];
  const large = [
    V('Pizza Corner', 1495, 11, -1, [VEG!, KID!, GF!]), V('Nani’s Kitchen', 1720, 18, 0, [HAL!, VEG!, GF!]), V('The Copper Pan', 1850, 15, 1, [GF!, STEP!, KID!]), V('Saffron House', 2150, 20, 2, [HAL!, VEG!, KID!, STEP!]), V('Olive & Thyme', 2295, 16, 0, [VEG!, GF!, STEP!, KID!]), V('The Boathouse', 2675, 24, 5, [VEG!, STEP!, HAL!, GF!, KID!]), V('Harbour Grill', 2840, 30, -1, [VEG!, STEP!, HAL!, GF!, KID!]),
  ];
  const g = { from: 10, pct: 10 };
  return [
    build({ id: 'c01', difficulty: 'easy', me: 'Sal', event: 'a birthday meal for my flatmate', dates: [day(2026, 5, 14), day(2026, 5, 16), day(2026, 5, 19)], names: ['Anya', 'Ben', 'Chidi', 'Dee', 'Emre'], venues: small, group: null, changes: 0, seed: 501 }),
    build({ id: 'c02', difficulty: 'easy', me: 'Joy', event: 'the five-a-side team’s end of season meal', dates: [day(2026, 6, 4), day(2026, 6, 7), day(2026, 6, 12)], names: ['Finn', 'Gita', 'Hugo', 'Iman', 'Jess'], venues: small, group: null, changes: 1, seed: 502 }),
    build({ id: 'c03', difficulty: 'easy', me: 'Theo', event: 'a leaving do for somebody at work', dates: [day(2026, 9, 10), day(2026, 9, 12), day(2026, 9, 15)], names: ['Kit', 'Leo', 'Mina', 'Nadia', 'Otis'], venues: small, group: null, changes: 1, seed: 503 }),
    build({ id: 'c04', difficulty: 'medium', me: 'Rukhsana', event: 'a get-together for our old school friends', dates: [day(2026, 7, 17), day(2026, 7, 18), day(2026, 7, 21), day(2026, 7, 26)], names: ['Aled', 'Bea', 'Curtis', 'Divya', 'Ellie', 'Farouk', 'Greta'], venues: medium, group: null, changes: 2, seed: 504 }),
    build({ id: 'c05', difficulty: 'medium', me: 'Colm', event: 'my mum’s 60th, and it’s a surprise so nobody tell her', dates: [day(2026, 8, 7), day(2026, 8, 9), day(2026, 8, 11), day(2026, 8, 15)], names: ['Hana', 'Ivor', 'Jaz', 'Kemi', 'Lloyd', 'Maeve', 'Nils'], venues: medium, group: null, changes: 2, seed: 505 }),
    build({ id: 'c06', difficulty: 'medium', me: 'Precious', event: 'the choir’s summer dinner', dates: [day(2026, 6, 19), day(2026, 6, 21), day(2026, 6, 23), day(2026, 6, 27)], names: ['Oona', 'Pavel', 'Rita', 'Sefa', 'Tom', 'Uma', 'Vic'], venues: medium, group: null, changes: 3, seed: 506 }),
    build({ id: 'c07', difficulty: 'hard', me: 'Dafydd', event: 'a reunion for the whole street', dates: [day(2026, 10, 2), day(2026, 10, 4), day(2026, 10, 6), day(2026, 10, 10), day(2026, 10, 12)], names: ['Abi', 'Bruno', 'Cerys', 'Dov', 'Esme', 'Fola', 'Gus', 'Hattie', 'Idris', 'June'], venues: large, group: g, changes: 5, seed: 507 }),
    build({ id: 'c08', difficulty: 'hard', me: 'Marta', event: 'the running club’s Christmas dinner', dates: [day(2026, 12, 4), day(2026, 12, 6), day(2026, 12, 8), day(2026, 12, 12), day(2026, 12, 14)], names: ['Karl', 'Lena', 'Mo', 'Nesta', 'Omar', 'Pip', 'Quinn', 'Roza', 'Sid', 'Tessa'], venues: large, group: g, changes: 5, seed: 508 }),
    build({ id: 'c09', difficulty: 'hard', me: 'Wendeline', event: 'a big family dinner for when my sister is over from Canada', dates: [day(2026, 11, 13), day(2026, 11, 15), day(2026, 11, 17), day(2026, 11, 21), day(2026, 11, 23), day(2026, 11, 27)], names: ['Alma', 'Bram', 'Cleo', 'Dan', 'Efa', 'Flo', 'Gabe', 'Hope', 'Ishaan', 'Jude', 'Kaya'], venues: large, group: g, changes: 6, seed: 509 }),
  ];
}
