// Legacy: what a camp leaves for the next one. Every camp earns embers from
// its fire for what it did; they buy lessons that last, and the camps after
// it start with them.
//
// The rules only. A camp carries its own copy of the lessons it started with
// (S.legacy), so a camp shared with friends plays the same for everybody and
// on the server. The player's book, kept in the browser, is legacy.js.

// ---------------------------------------------------------------- lessons
// cost[i] buys rank i+1. fx: multiplies with the site's numbers, so much per
// rank ('*' = every station or good). add: goes on everybody's own numbers,
// or on the camp's (morale, build, recruit). start: for each rank, once.
export const BRANCHES = [
  { id: 'shop', name: 'Workshop', icon: 'build' },
  { id: 'hearth', name: 'Hearth', icon: 'people' },
  { id: 'wall', name: 'Wall', icon: 'shield' },
  { id: 'road', name: 'Road', icon: 'truck' },
  { id: 'fire', name: 'Memory', icon: 'book' },
]
const pct = (v) => `${Math.round(v * 100)}%`
export const LESSONS = [
  { id: 'hands', branch: 'shop', icon: 'speed', name: 'Practised Hands', cost: [15, 30, 50, 80, 120], fx: { station: { '*': 1.03 } }, text: (n) => `Every station works ${pct(0.03 * n)} faster.` },
  { id: 'smelter', branch: 'shop', icon: 'coal', name: 'First Furnace', cost: [20], milestones: ['smelter'], text: () => 'Start with Smelting worked out.' },
  { id: 'rollers', branch: 'shop', icon: 'belt', name: 'Rollers in the Van', cost: [35], req: 'smelter', milestones: ['conveyors'], start: { bolts: 40, parts: 6, scrap: 30 }, text: () => 'Start with Conveyors worked out, and parts for the first belts.' },
  { id: 'steam', branch: 'shop', icon: 'power', name: 'Boiler Plans', cost: [45], req: 'rollers', milestones: ['steam'], text: () => 'Start with Steam Power worked out.' },
  { id: 'crates', branch: 'shop', icon: 'box', name: 'Packed Crates', cost: [20, 40, 70], start: { metal: 35, plates: 6, bolts: 25, parts: 4 }, text: (n) => `Start with ${35 * n} more metal, ${6 * n} plates, ${25 * n} bolts and ${4 * n} parts.` },
  { id: 'quick', branch: 'shop', icon: 'hammer', name: 'Raise It Fast', cost: [25, 50, 90], add: { build: 0.1 }, text: (n) => `Everything is built ${pct(0.1 * n)} faster.` },

  { id: 'cellar', branch: 'hearth', icon: 'food', name: 'Full Cellar', cost: [10, 25, 45], start: { food: 25, water: 25, wood: 30, cloth: 15, meds: 2 }, text: (n) => `Start with ${25 * n} more food and water, ${30 * n} wood, ${15 * n} cloth and ${2 * n} meds.` },
  { id: 'thrift', branch: 'hearth', icon: 'recycle', name: 'Nothing Wasted', cost: [20, 35, 60, 90], fx: { eat: 0.96 }, text: (n) => `Everyone eats and drinks ${pct(0.04 * n)} less.` },
  { id: 'company', branch: 'hearth', icon: 'people', name: 'A Fuller Van', cost: [30, 70, 130], people: 1, text: (n) => `${n === 1 ? 'One more person starts' : `${n} more people start`} with you, and a bed each.` },
  { id: 'songs', branch: 'hearth', icon: 'morale', name: 'Songs by the Fire', cost: [20, 40, 70], add: { morale: 3 }, text: (n) => `Morale settles ${3 * n} points higher.` },
  { id: 'gossip', branch: 'hearth', icon: 'radio', name: 'Word Gets Around', cost: [25, 45, 75], add: { recruit: 0.1 }, text: (n) => `Newcomers find the camp ${pct(0.1 * n)} sooner.` },

  { id: 'posts', branch: 'wall', icon: 'barricade', name: 'Deep Posts', cost: [20, 35, 60, 90], fx: { wall: 0.95 }, text: (n) => `The wall takes ${pct(0.05 * n)} less damage.` },
  { id: 'stockade', branch: 'wall', icon: 'shield', name: 'The Old Stockade', cost: [50], req: 'posts', milestones: ['palisade'], fence: 1, text: () => 'Start behind a finished log palisade.' },
  { id: 'locker', branch: 'wall', icon: 'armory', name: 'Gun Locker', cost: [25, 50, 90], items: ['shotgun', 'rifle', 'vest'], ammo: [{ shells: 24 }, { rammo: 30 }, { pammo: 60 }], text: (n) => `Start with a ${['pump shotgun', 'pump shotgun and a hunting rifle', 'pump shotgun, a hunting rifle and a Kevlar vest'][n - 1]}, and ammo.` },
  { id: 'aim', branch: 'wall', icon: 'crosshair', name: 'Steady Hands', cost: [20, 35, 60, 90], add: { gunDmg: 0.04 }, text: (n) => `Firearms do ${pct(0.04 * n)} more damage.` },
  { id: 'tough', branch: 'wall', icon: 'heart', name: 'Hard to Kill', cost: [25, 45, 75], add: { hp: 5 }, text: (n) => `Everyone has ${5 * n} more health.` },

  { id: 'engine', branch: 'road', icon: 'truck', name: 'Kept Her Running', cost: [40], van: true, start: { fuel: 30 }, text: () => 'The van runs from the first day, with fuel in it.' },
  { id: 'cuts', branch: 'road', icon: 'map', name: 'Shortcuts', cost: [15, 30, 50, 80], fx: { travel: 0.95 }, text: (n) => `Trips to the city are ${pct(0.05 * n)} shorter.` },
  { id: 'eyes', branch: 'road', icon: 'search', name: 'Where to Look', cost: [15, 30, 50, 80], add: { search: 0.05 }, text: (n) => `Everyone searches ${pct(0.05 * n)} faster on runs.` },
  { id: 'straps', branch: 'road', icon: 'items', name: 'Better Straps', cost: [20, 40, 70], add: { carry: 3 }, text: (n) => `Everyone carries ${3 * n} more on runs.` },
  { id: 'yard', branch: 'road', icon: 'scrap', name: 'Good Pickings', cost: [20, 35, 60], fx: { forage: { '*': 1.1 } }, text: (n) => `The yard forages ${pct(0.1 * n)} more.` },

  { id: 'taught', branch: 'fire', icon: 'schematic', name: 'Taught Well', cost: [20, 40, 65, 100], add: { xp: 0.06 }, text: (n) => `Everyone learns ${pct(0.06 * n)} faster.` },
  { id: 'veteran', branch: 'fire', icon: 'star', name: 'The One Who Remembers', cost: [25, 50, 90], text: (n) => `Whoever comes along from the last camp keeps ${pct(0.5 + 0.1 * n)} of what they learned instead of half.` },
  { id: 'keepsakes', branch: 'fire', icon: 'heart', name: 'Room for Keepsakes', cost: [40, 90], text: (n) => `Carry ${n + 1} keepsakes to the next camp instead of one.` },
  { id: 'tales', branch: 'fire', icon: 'diary', name: 'Tales Worth Telling', cost: [40, 80, 140], text: (n) => `Camps leave ${pct(0.06 * n)} more embers.` },
  { id: 'long', branch: 'fire', icon: 'repeat', name: 'The Long Memory', max: 50, rank: 4, costOf: (n) => 100 + 25 * n, fx: { station: { '*': 1.01 }, forage: { '*': 1.01 } }, add: { xp: 0.01 }, text: (n) => `Stations, foraging and learning are ${pct(0.01 * n)} better. It never runs out.` },
]
const BY_ID = Object.fromEntries(LESSONS.map((p) => [p.id, p]))
export const lesson = (id) => BY_ID[id]
export const maxRank = (p) => p.max || p.cost.length
export const costAt = (p, have) => (have >= maxRank(p) ? null : p.costOf ? p.costOf(have) : p.cost[have])
export const spentOn = (p, have) => Array.from({ length: have }, (_, i) => costAt(p, i)).reduce((a, b) => a + b, 0)

// ---------------------------------------------------------------- hardships
// Taken on by choice when a camp starts; each adds to the embers it leaves.
export const HARDSHIPS = [
  { id: 'nights', icon: 'horde', name: 'Long Nights', bonus: 0.2, desc: 'Every horde is a third bigger.', fx: { horde: 1.35 } },
  { id: 'winter', icon: 'snow', name: 'Endless Winter', bonus: 0.3, desc: 'It is always winter: poor harvests, and fires to feed.', season: 3 },
  { id: 'walls', icon: 'barricade', name: 'Rotten Timbers', bonus: 0.15, desc: 'The wall takes 40% more damage.', fx: { wall: 1.4 } },
  { id: 'hungry', icon: 'food', name: 'Hungry Mouths', bonus: 0.15, desc: 'Everyone eats and drinks a third more.', fx: { eat: 1.35 } },
  { id: 'tired', icon: 'morale', name: 'Worn Thin', bonus: 0.2, desc: 'Every station works 15% slower.', fx: { station: { '*': 0.85 } } },
  { id: 'pair', icon: 'people', name: 'Just the Two of You', bonus: 0.2, desc: 'Two of the four who usually start are not here.' },
  { id: 'bare', icon: 'box', name: 'Empty Hands', bonus: 0.15, desc: 'No stores to start with but a day of food and water.' },
]
export const hardship = (id) => HARDSHIPS.find((x) => x.id === id)
export const hardBonus = (ids = []) => ids.reduce((a, id) => a + (hardship(id)?.bonus || 0), 0)

// ---------------------------------------------------------------- what they do
const cache = new WeakMap()
// Everything a camp's lessons and hardships add up to, worked out once.
function sums(L) {
  let c = cache.get(L)
  if (c) return c
  c = { fx: {}, add: {}, season: null }
  const mul = (group, k, v) => (c.fx[`${group || ''}/${k}`] = (c.fx[`${group || ''}/${k}`] ?? 1) * v)
  const each = (fx, n) => {
    for (const [k, v] of Object.entries(fx || {}))
      if (typeof v === 'number') mul(null, k, 1 + (v - 1) * n)
      else for (const [k2, v2] of Object.entries(v)) mul(k, k2, 1 + (v2 - 1) * n)
  }
  for (const [id, n] of Object.entries(L.perks || {})) {
    const p = BY_ID[id]
    if (!p || !n) continue
    each(p.fx, n)
    for (const [k, v] of Object.entries(p.add || {})) c.add[k] = (c.add[k] || 0) + v * n
  }
  for (const id of L.hard || []) {
    const x = hardship(id)
    if (!x) continue
    each(x.fx, 1)
    c.season = x.season ?? c.season
  }
  cache.set(L, c)
  return c
}
export function legacyFx(L, group, key) {
  if (!L) return 1
  const f = sums(L).fx
  return (f[`${group || ''}/${key}`] ?? 1) * (group ? (f[`${group}/*`] ?? 1) : 1)
}
export const legacySum = (L, key) => (L ? sums(L).add[key] || 0 : 0)
export const legacySeason = (L) => (L ? sums(L).season : null)

// ---------------------------------------------------------------- embers
// What a camp leaves, line by line. Slow to pile up from the numbers that
// grow by themselves, quicker for the things a camp has to go and do.
export const EMBERS = [
  { id: 'days', name: 'Days held', pts: (n) => 2 * Math.min(30, n) + Math.max(0, n - 30) },
  { id: 'hordes', name: 'Hordes held', pts: (n) => 3 * Math.min(40, n) + Math.max(0, n - 40) },
  { id: 'bosses', name: 'Great infected brought down', pts: (n) => 12 * Math.min(10, n) + 6 * Math.max(0, n - 10) },
  { id: 'kills', name: 'Infected put down', pts: (n) => 1.5 * Math.sqrt(n) },
  { id: 'goods', name: 'Goods made', pts: (n) => Math.sqrt(n) / 4, cash: true },
  { id: 'milestones', name: 'Milestones reached', pts: (n) => 4 * n },
  { id: 'signal', name: 'Signal phases', pts: (n) => 10 * n },
  { id: 'cleared', name: 'Places cleared', pts: (n) => 4 * n },
  { id: 'places', name: 'Places searched', pts: (n) => n },
  { id: 'people', name: 'People alive', pts: (n) => 2 * Math.min(60, n) },
]
export const MIN_DAYS = 3
export const ENDINGS = {
  fell: { name: 'The camp fell', bonus: 0 },
  moved: { name: 'Everyone moved on', bonus: 0.25 },
  won: { name: 'Saw it through', bonus: 0.5 },
}
export function embersOf(n, { how = 'fell', hard = [], tales = 0 } = {}) {
  const rows = EMBERS.map((E) => {
    const v = Math.max(0, Math.floor(+n[E.id] || 0))
    return { id: E.id, name: E.name, n: v, cash: !!E.cash, pts: Math.floor(E.pts(v)) }
  }).filter((r) => r.n)
  const base = rows.reduce((a, r) => a + r.pts, 0)
  const extra = [
    ENDINGS[how].bonus ? { name: ENDINGS[how].name, k: ENDINGS[how].bonus } : null,
    hard.length ? { name: hard.length === 1 ? hardship(hard[0])?.name || 'Hardship' : `${hard.length} hardships`, k: hardBonus(hard) } : null,
    tales ? { name: 'Tales Worth Telling', k: 0.06 * tales } : null,
  ].filter(Boolean)
  const early = (n.days || 0) < MIN_DAYS
  return { rows, base, extra, early, total: early ? 0 : Math.round(base * (1 + extra.reduce((a, x) => a + x.k, 0))) }
}
export const FEAT_EMBERS = 5 // the first time you ever earn an achievement
export const WEEKLY_EMBERS = { bronze: 10, silver: 20, gold: 35 }

// ---------------------------------------------------------------- ranks and flags
// From every ember ever earned; spending them takes nothing away.
export const RANKS = [
  { at: 0, name: 'Newcomer' },
  { at: 40, name: 'Fire Tender' },
  { at: 120, name: 'Camp Founder' },
  { at: 280, name: 'Trail Reader' },
  { at: 550, name: 'Gate Warden' },
  { at: 950, name: 'Rebuilder' },
  { at: 1500, name: 'Night Watch' },
  { at: 2300, name: 'Keeper of the Fire' },
  { at: 3500, name: 'Old Legend' },
  { at: 5000, name: 'The Last Light' },
]
export const rankOf = (earned) => RANKS.findLastIndex((r) => earned >= r.at)
// The flag over the camp. The first one changes colour with the camp's tier.
// emblem: triangles on a square, x and y from -1 to 1, y down.
const ring = (n, r0, r1, off = 0) =>
  Array.from({ length: n }, (_, i) => {
    const a = ((i + off) / n) * Math.PI * 2 - Math.PI / 2
    const b = Math.PI / n
    return [[Math.cos(a) * r1, Math.sin(a) * r1], [Math.cos(a - b) * r0, Math.sin(a - b) * r0], [Math.cos(a + b) * r0, Math.sin(a + b) * r0]]
  })
const disc = (n, r) => Array.from({ length: n }, (_, i) => [[0, 0], ...[i, i + 1].map((k) => [Math.cos((k / n) * Math.PI * 2) * r, Math.sin((k / n) * Math.PI * 2) * r])])
const box = (x0, y0, x1, y1) => [[[x0, y0], [x0, y1], [x1, y0]], [[x1, y0], [x0, y1], [x1, y1]]]
export const FLAGS = [
  { id: 'tier', rank: 0, name: 'Camp colours', base: '#a8433a', mark: '#efe6d0', band: true },
  { id: 'fire', rank: 1, name: 'Campfire', base: '#33261f', mark: '#f0983a', emblem: [[[0, -1], [-0.62, 0.35], [0.62, 0.35]], [[-0.62, 0.35], [0, 0.95], [0.62, 0.35]], [[-0.75, -0.35], [-0.62, 0.35], [-0.1, 0.1]], [[0.7, -0.5], [0.62, 0.35], [0.05, 0.1]]] },
  { id: 'pines', rank: 2, name: 'Pine wood', base: '#e6dcc0', mark: '#2f5a3a', emblem: [[[0, -1], [-0.5, -0.1], [0.5, -0.1]], [[0, -0.5], [-0.68, 0.5], [0.68, 0.5]], ...box(-0.12, 0.5, 0.12, 0.95)] },
  { id: 'gear', rank: 3, name: 'Machine shop', base: '#2f4a63', mark: '#e2b04a', emblem: [...disc(16, 0.58), ...ring(8, 0.62, 1)], hole: 0.26 },
  { id: 'gate', rank: 4, name: 'The gate', base: '#6a2f28', mark: '#e9dcc0', emblem: [-0.72, -0.24, 0.24, 0.72].flatMap((x) => [...box(x - 0.17, -0.5, x + 0.17, 0.9), [[x, -0.95], [x - 0.17, -0.5], [x + 0.17, -0.5]]]) },
  { id: 'star', rank: 5, name: 'North star', base: '#1f2c44', mark: '#f2ead2', emblem: [...ring(4, 0.3, 1), ...ring(4, 0.26, 0.55, 0.5), ...disc(8, 0.3)] },
  { id: 'moon', rank: 6, name: 'Night watch', base: '#3a2b4e', mark: '#e8ddb8', emblem: Array.from({ length: 14 }, (_, i) => i).flatMap((i) => {
    // a crescent: strips between two arcs
    const at = (k) => { const a = 0.9 + (k / 14) * (Math.PI * 2 - 1.8); const q = Math.sin((k / 14) * Math.PI); return [[Math.cos(a) * 0.95, Math.sin(a) * 0.95], [Math.cos(a) * (0.95 - q * 0.62), Math.sin(a) * (0.95 - q * 0.62)]] }
    const [a0, b0] = at(i)
    const [a1, b1] = at(i + 1)
    return [[a0, b0, a1], [a1, b0, b1]]
  }) },
  { id: 'sun', rank: 7, name: 'Dawn', base: '#c9652c', mark: '#fbe6b0', emblem: [...disc(16, 0.5), ...ring(12, 0.6, 1)] },
  { id: 'tower', rank: 8, name: 'The mast', base: '#22302a', mark: '#d8e0c8', emblem: [[[0, -0.6], [-0.5, 0.95], [-0.3, 0.95]], [[0, -0.6], [0.5, 0.95], [0.3, 0.95]], ...box(-0.3, 0.25, 0.3, 0.38), ...disc(8, 0.16).map((t) => t.map(([x, y]) => [x, y - 0.72])), [[-0.35, -0.72], [-0.75, -1], [-0.75, -0.44]], [[0.35, -0.72], [0.75, -1], [0.75, -0.44]]] },
  { id: 'crown', rank: 9, name: 'The last light', base: '#141414', mark: '#f5c451', emblem: [...ring(8, 0.42, 1), ...ring(8, 0.36, 0.7, 0.5), ...disc(16, 0.42)] },
]
export const flagOf = (id) => FLAGS.find((f) => f.id === id) || FLAGS[0]

// A copy that is safe to play with, whatever came in.
export function cleanPerks(raw) {
  const out = {}
  for (const p of LESSONS) {
    const n = Math.min(maxRank(p), Math.max(0, Math.floor(+raw?.[p.id] || 0)))
    if (n) out[p.id] = n
  }
  return out
}
