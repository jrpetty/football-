// The weekly challenge: one camp, the same for everybody, new every Monday
// (UTC). The week's number decides everything: where the camp stands, one
// thing that makes it harder, one that helps, what counts double, the city,
// the people you start with and the seven hordes. You have seven camp days;
// what you did with them is your score.
//
// This file is the rules only and touches no game state, so the server can
// bundle it and work every score out for itself (server/weekly.mjs). Starting
// and ending a run is in weeklyrun.js.
import { SITES } from './data.js'
import { mulberry32 } from '../core/util.js'

export const WEEK_MS = 7 * 864e5
const EPOCH = Date.UTC(1970, 0, 5) // a Monday
export const RUN_DAYS = 7
export const weekNo = (t = Date.now()) => Math.floor((t - EPOCH) / WEEK_MS)
export const weekStart = (n) => EPOCH + n * WEEK_MS
export const weekEnd = (n) => weekStart(n + 1)
// a run begun on Sunday night can still be handed in for this long
export const GRACE_MS = 12 * 3600e3

// ---------------------------------------------------------------- twists
// fx multiplies with the site's own (state.js siteFx, siteStation,
// siteForage); '*' means every station or every good.
export const BANES = [
  { id: 'nights', icon: 'horde', name: 'The Long Nights', desc: 'Every horde is a third bigger.', fx: { horde: 1.35 } },
  { id: 'winter', icon: 'snow', name: 'Hard Winter', desc: 'It is winter all week: poor harvests, and the fires need feeding.', season: 3 },
  { id: 'walls', icon: 'barricade', name: 'Rotten Timbers', desc: 'The wall takes 40% more damage.', fx: { wall: 1.4 } },
  { id: 'hungry', icon: 'food', name: 'Hungry Mouths', desc: 'Everyone eats and drinks a third more.', fx: { eat: 1.35 } },
  { id: 'pickings', icon: 'scrap', name: 'Slim Pickings', desc: 'Places never restock, and the yard forages 40% less.', mode: 'once', fx: { forage: { '*': 0.6 } } },
  { id: 'drought', icon: 'sun', name: 'The Dry Week', desc: 'High summer and no rain: everyone is thirsty and collectors give half.', season: 1, fx: { station: { collector: 0.5 } } },
  { id: 'tired', icon: 'morale', name: 'Worn Thin', desc: 'Every station works 15% slower.', fx: { station: { '*': 0.85 } } },
]
export const BOONS = [
  { id: 'rails', icon: 'speed', name: 'Factory Floor', desc: 'Smelting and conveyors are already worked out, with materials to use them.', milestones: ['smelter', 'conveyors'], start: { metal: 90, wood: 80, scrap: 80, parts: 12, bolts: 40 } },
  { id: 'armory', icon: 'ammo', name: 'Gun Locker', desc: 'You start with a hunting rifle, a shotgun and plenty to feed them.', items: ['rifle', 'shotgun'], start: { rammo: 90, shells: 40, pammo: 60, molotov: 3 } },
  { id: 'green', icon: 'food', name: 'Green Thumbs', desc: 'Farms, pens and collectors give half as much again.', fx: { station: { farm: 1.5, coop: 1.5, goatpen: 1.5, collector: 1.5, filter: 1.5 } } },
  { id: 'hands', icon: 'people', name: 'Extra Hands', desc: 'Four more people, and a roof for them.', people: 4, start: { food: 60, water: 60 } },
  { id: 'shift', icon: 'power', name: 'Night Shift', desc: 'Every station works 25% faster.', fx: { station: { '*': 1.25 } } },
  { id: 'roads', icon: 'map', name: 'Open Roads', desc: 'The van runs, and every trip takes 40% less time.', van: true, fx: { travel: 0.6 }, start: { fuel: 40 } },
  { id: 'stocked', icon: 'box', name: 'Full Cellar', desc: 'Twice the starting stores.', stores: 2 },
  { id: 'palisade', icon: 'barricade', name: 'Log Wall', desc: 'The camp starts behind a finished palisade.', milestones: ['palisade'], fence: 1, start: { wood: 100 } },
]
// a hardship and the help that would cancel it never share a week
const CLASH = { walls: ['palisade'], tired: ['shift'], drought: ['green'], hungry: ['green'] }

// ---------------------------------------------------------------- score
// What each thing is worth. `n` is what the run counted (see weeklyrun.js).
export const SCORES = [
  { id: 'days', name: 'Days held', pts: 300, max: RUN_DAYS },
  { id: 'hordes', name: 'Hordes held', pts: 400, max: RUN_DAYS },
  { id: 'kills', name: 'Infected put down', pts: 10, max: 4000 },
  { id: 'people', name: 'People alive', pts: 200, max: 80 },
  { id: 'goods', name: 'Goods made', pts: 1, max: 200000 },
  { id: 'places', name: 'Places searched', pts: 100, max: 80 },
  { id: 'lost', name: 'People lost', pts: -150, max: 200 },
]
export const FOCUS = ['kills', 'goods', 'people', 'places']
export const FOCUS_TEXT = {
  kills: 'Every infected you put down counts double.',
  goods: 'Everything your stations make counts double.',
  people: 'Everyone alive at the end counts double.',
  places: 'Every place you search counts double.',
}
export const TIERS = [
  { id: 'bronze', name: 'Bronze', at: 8000, color: '#c98a5a' },
  { id: 'silver', name: 'Silver', at: 12000, color: '#c3ccd4' },
  { id: 'gold', name: 'Gold', at: 17000, color: '#f0c050' },
]
export const tierOf = (score) => TIERS.filter((t) => score >= t.at).pop() || null
// Points line by line, and the total. `n` = {days, hordes, …}.
export function scoreOf(week, n) {
  const W = weekly(week)
  const rows = SCORES.map((L) => {
    const v = Math.max(0, Math.min(L.max, Math.floor(+n?.[L.id] || 0)))
    const x2 = L.id === W.focus
    return { id: L.id, name: L.name, n: v, x2, pts: v ? v * L.pts * (x2 ? 2 : 1) : 0 }
  })
  return { rows, total: Math.max(0, rows.reduce((a, r) => a + r.pts, 0)) }
}

// ---------------------------------------------------------------- the week
const HORDE_N = [6, 8, 10, 13, 16, 20, 28]
const HORDE_LV = [1, 1, 1, 2, 2, 2, 3]
const cache = new Map()
export function weekly(n = weekNo()) {
  if (cache.has(n)) return cache.get(n)
  const seed = (Math.imul(n ^ 0x5f3759df, 2654435761) >>> 0) || 1
  const r = mulberry32(seed)
  for (let i = 0; i < 5; i++) r()
  const bane = BANES[n % BANES.length]
  // the help steps through its list in threes, one further when it clashes,
  // so it is never the same two weeks running
  let b = (n * 3) % BOONS.length
  if (CLASH[bane.id]?.includes(BOONS[b].id)) b = (b + 1) % BOONS.length
  const boon = BOONS[b]
  const sites = Object.keys(SITES)
  const W = {
    n,
    seed: Math.floor(r() * 1e9),
    site: sites[(n + Math.floor(n / 4)) % sites.length],
    focus: FOCUS[(n * 3 + Math.floor(n / 5)) % FOCUS.length],
    bane,
    boon,
    name: bane.name,
    // the same seven nights for everyone: when, how many, how tough
    hordes: HORDE_N.map((c, i) => ({ day: i + 1, hour: 21 + Math.floor(r() * 3), count: Math.round(c * (0.92 + r() * 0.2)), lvl: HORDE_LV[i], blood: i === RUN_DAYS - 1 })),
    from: weekStart(n),
    to: weekEnd(n),
  }
  cache.set(n, W)
  return W
}
export const twistsOf = (n) => {
  const W = weekly(n)
  return [W.bane, W.boon]
}
// The week's effect on one of the site's numbers.
export function twistFx(n, group, key) {
  let v = 1
  for (const t of twistsOf(n)) {
    const f = group ? t.fx?.[group] : t.fx
    if (!f) continue
    if (typeof f[key] === 'number') v *= f[key]
    if (group && typeof f['*'] === 'number') v *= f['*']
  }
  return v
}
export const twistSeason = (n) => weekly(n).bane.season ?? null

// Could a run of this length have been played in this much real time? The
// clock runs at most twelve times as fast as normal (skipping ahead), and a
// trip to the city passes in a blink.
export const minSeconds = (days) => (Math.min(RUN_DAYS, days) * 480) / 20
