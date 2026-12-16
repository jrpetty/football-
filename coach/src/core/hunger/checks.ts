// HUNGER: what is worth checking around a spot on the map, with key spawns first.
//
// The fan atlas says which loose-loot spots roll from a keys table. Those are the must-checks: the dungeon
// keys open the vaults with the best loot in the game. After them: the vaults themselves, locked doors (and
// whether you hold the key), containers that hold what your quests are short of, and the best containers
// close by. Each has a distance and a compass direction from the spot asked about.
//
// All of it is what CAN be there, from the game's loot tables: never what is there now, and nothing about
// where other players are. The spot asked about is the player's own (one they gave, or one that may be
// shown) or a place they named.

import { atlasMetres, bearing, keyPct as pct, keysNote, keyTier, nearestLocation, roundM, type Atlas, type AtlasSpot, type HSpot } from './atlas.ts'
import { catalogueItem, containerInfo, moneyText } from './catalogue.ts'
import { have, type StashBook } from './quests.ts'
import { stillShort } from './raidFlow.ts'
import { containerWeight, plural, weaponSpawn, type Pt } from './routes.ts'

export type CheckKind = 'key' | 'vault' | 'door' | 'quest' | 'loot'

export interface Check {
  /** The same for the same spot every raid ("k:0.8250,0.7791"). */
  readonly id: string
  readonly kind: CheckKind
  /** A key spawn that can hold a dungeon key: check it every raid. */
  readonly must: boolean
  /** "Key spawn", "Bronze Key door", "3 bullion boxes". */
  readonly label: string
  /** "Silver Key 28%, Gold Key 10%" · "you carry 1" · "can hold Flour (48%)". */
  readonly note: string
  readonly x: number
  readonly y: number
  /** Below ground (a dungeon level). */
  readonly u?: 1
  /** Metres from the spot asked about, and the compass direction from it. */
  readonly m: number
  readonly dir: string
  /** How many spots the line stands for (containers of one kind are one line). */
  readonly count: number
  /** Ticked this raid. */
  readonly done: boolean
}

export interface CheckOpts {
  readonly book: StashBook
  /** Ids ticked this raid. */
  readonly checked: readonly string[]
  /** How far to look for doors and containers, and for key spawns (they are worth a longer walk). */
  readonly radiusM?: number
  readonly keyRadiusM?: number
}

export const CHECK_RADIUS_M = 100
export const KEY_RADIUS_M = 200

const COMMON_KEY = /^(Bronze|Silver|Gold) Key$/
const idOf = (kind: string, s: Pt) => `${kind}:${s.x.toFixed(4)},${s.y.toFixed(4)}`
const cap = (s: string) => s.replace(/^./, (c) => c.toUpperCase())

/** What a key is for, as the catalogue words it ("unlocks the bishop's crypt in the undercroft"), or null. */
export function keyUse(name: string): string | null {
  const use = catalogueItem(name)?.uses.find((u) => /^effect:/i.test(u))
  return use ? use.replace(/^effect:\s*/i, '').replace(/[.\s]+$/, '') : null
}

/** A vault a named key opens (the container named like the key), with its average worth, or null. */
export function vaultOf(key: string): { readonly name: string; readonly worth: string } | null {
  if (COMMON_KEY.test(key)) return null
  const name = key.replace(/\s+Key$/i, '')
  const info = containerInfo(name)
  return info && info.ev >= 5000 ? { name, worth: moneyText(Math.round(info.ev / 100) * 100) } : null
}

const isVault = (s: AtlasSpot) => s.c === 'container' && !!catalogueItem(`${s.n} Key`) && (containerInfo(s.n)?.ev ?? 0) >= 5000
const holding = (book: StashBook, item: string) => ({ carry: book.haul[item] ?? 0, stash: have(book, item) })
const holdWords = (book: StashBook, key: string) => {
  const h = holding(book, key)
  return h.carry > 0 ? `you carry ${h.carry}` : h.stash > 0 ? `${h.stash} in your stash, none on you` : `no ${key} that I know of`
}
const keyOfDoor = (s: AtlasSpot) => s.n.match(/\(([^)]+)\)/)?.[1]?.trim() ?? null
const JUNK = /pile of dirt|corpse|kindling|pile of ash|latrine|slop bin/i
/** Worth opening on its own: a strongbox and up (see containerWeight). */
const GOOD_WEIGHT = 5.5

/** Every spot on the map that can hold a key, the must-checks first, each measured from `from` (the map's middle when null). */
export function keySpots(atlas: Atlas, from: Pt | null, checked: readonly string[] = []): Check[] {
  const c = from ?? { x: 0.5, y: 0.5 }
  return atlas.spots
    .filter((s) => s.k)
    .map((s): Check => {
      const must = keyTier(s) === 'must'
      const id = idOf('k', s)
      return { id, kind: 'key', must, label: must ? 'Key spawn' : 'May hold a key', note: `${keysNote(s)}${s.u ? '; below ground' : ''}`, x: s.x, y: s.y, ...(s.u ? { u: 1 as const } : {}), m: atlasMetres(atlas, c, s), dir: bearing(c, s), count: 1, done: checked.includes(id) }
    })
    .sort((a, b) => Number(b.must) - Number(a.must) || a.m - b.m)
}

export interface CheckSet {
  readonly checks: readonly Check[]
  /** Must-check key spawns in reach that are not ticked. */
  readonly keysLeft: number
  /** The nearest must-check key spawn anywhere on the map that is not ticked (when none is in reach). */
  readonly nextKey: Check | null
  /** A miniboss can spawn within reach of the spot. */
  readonly boss: string | null
}

/** What is worth checking around a spot, in the order to do it. */
export function checksNear(atlas: Atlas, from: Pt, opts: CheckOpts): CheckSet {
  const radius = opts.radiusM ?? CHECK_RADIUS_M
  const keyRadius = opts.keyRadiusM ?? KEY_RADIUS_M
  const dist = (s: Pt) => atlasMetres(atlas, from, s)
  const make = (kind: CheckKind, s: AtlasSpot, label: string, note: string, extra: Partial<Check> & { readonly rank?: number } = {}): Check & { readonly rank: number } => {
    const id = idOf(kind[0], s)
    return { id, kind, must: false, label, note, x: s.x, y: s.y, ...(s.u ? { u: 1 as const } : {}), m: dist(s), dir: bearing(from, s), count: 1, done: opts.checked.includes(id), rank: 0, ...extra }
  }
  const out: (Check & { readonly rank: number })[] = []

  // Key spawns: the must-checks within the longer reach, the others within the short one.
  const keys = keySpots(atlas, from, opts.checked)
  for (const k of keys) if (k.m <= (k.must ? keyRadius : radius)) out.push({ ...k, rank: k.must ? 1000 - k.m / 10 : 450 - k.m / 10 })

  const near = atlas.spots.filter((s) => (s.c === 'container' || s.c === 'door') && dist(s) <= radius)

  // Vaults a named key opens, and locked doors.
  for (const s of near) {
    if (s.c === 'door') {
      const key = keyOfDoor(s)
      if (!key) continue
      const h = holding(opts.book, key)
      const way = /^(Undercroft|Jacques Folly|The Pit) Key$/.test(key) ? ' (the way into the dungeon)' : ''
      out.push(make('door', s, `${key} door${way}`, holdWords(opts.book, key), { rank: (h.carry > 0 ? 800 : h.stash > 0 ? 260 : 200) - dist(s) / 10 }))
    } else if (isVault(s)) {
      const key = `${s.n} Key`
      const h = holding(opts.book, key)
      const worth = vaultOf(key)?.worth
      const mine = h.carry > 0 ? 'you carry it' : h.stash > 0 ? 'yours is in the stash, not on you' : 'you have none that I know of'
      out.push(make('vault', s, s.n, `needs the ${key} (${mine})${worth ? `; about ${worth} of loot on average` : ''}`, { rank: (h.carry > 0 ? 900 : 300) - dist(s) / 10 }))
    }
  }

  // Containers by kind: the ones that hold what your quests are short of, then the best of the rest.
  const short = new Map(stillShort(opts.book).map((n) => [n.item, n]))
  const groups = new Map<string, AtlasSpot[]>()
  for (const s of near) if (s.c === 'container' && !s.k && !isVault(s) && !JUNK.test(s.n)) groups.set(s.n, [...(groups.get(s.n) ?? []), s])
  for (const [name, spots] of groups) {
    const nearest = spots.reduce((a, b) => (dist(b) < dist(a) ? b : a))
    const info = containerInfo(name)
    const gives = (info?.items ?? []).filter(([it, p]) => short.has(it) && p >= 5).sort((a, b) => b[1] - a[1])
    const label = cap(plural(spots.length, name.replace(/^Loose loot:\s*/i, 'loose ').replace(/^(.*)\s+(Medium|Small|Large)$/i, '$2 $1')))
    if (gives.length) {
      const [it, p] = gives[0]
      const n = short.get(it)!
      out.push(make('quest', nearest, label, `can hold ${it} (${pct(p)}): ${n.quests[0] ?? 'your quest'} needs ${n.short} more`, { count: spots.length, rank: 700 - dist(nearest) / 10 }))
      continue
    }
    const open = weaponSpawn(name) || /\bRecipe - /.test(name)
    const w = containerWeight(name, null)
    if (!open && w < GOOD_WEIGHT) continue
    const worth = info && info.ev >= 100 ? `about ${moneyText(Math.round(info.ev / 100) * 100)} each on average` : open ? 'lying in the open' : 'valuables'
    out.push(make('loot', nearest, open ? name : label, worth, { count: spots.length, rank: (open ? 520 : 500 + Math.min(40, w * 2)) - dist(nearest) / 10 }))
  }

  // Not ticked first, in rank order; at most six that are not must-check key spawns (those all stay).
  const ordered = out.sort((a, b) => Number(a.done) - Number(b.done) || b.rank - a.rank)
  const checks: Check[] = []
  let others = 0
  let loot = 0
  for (const { rank: _rank, ...c } of ordered) {
    if (c.kind !== 'key' || !c.must) {
      // Plain loot takes four lines at most, so a door or a vault close by still gets one.
      if (others >= 6 || (c.kind === 'loot' && loot >= 4)) continue
      others++
      if (c.kind === 'loot') loot++
    }
    checks.push(c)
  }
  const boss = atlas.spots.find((s) => s.c === 'boss' && dist(s) <= radius)
  return {
    checks,
    keysLeft: checks.filter((c) => c.must && !c.done).length,
    nextKey: keys.find((k) => k.must && !k.done && k.m > keyRadius) ?? null,
    boss: boss ? boss.n : null,
  }
}

const whereOf = (c: Check) => `${roundM(c.m)} m ${c.dir}${c.u ? ', below ground' : ''}`
/** The caution that goes with any key spot: general, and never about where anyone is. */
export const KEY_CAUTION = 'Other players go for the key spots too, so go in ready.'

/** The list in a sentence or two, for the Companion and the voice. */
export function checkLine(set: CheckSet, where: string, atlas: Atlas): string {
  const todo = set.checks.filter((c) => !c.done)
  const keys = todo.filter((c) => c.must)
  const rest = todo.filter((c) => !c.must).slice(0, 4)
  const ticked = set.checks.filter((c) => c.must && c.done).length
  if (!todo.length) {
    const next = set.nextKey
    return `Nothing that stands out within ${CHECK_RADIUS_M} m of ${where}${ticked ? ` (${ticked} key ${ticked === 1 ? 'spawn' : 'spawns'} here ticked)` : ''}.${next ? ` The nearest key spawn not checked is ${roundM(next.m)} m ${next.dir}${nearName(atlas, next)}.` : ''}`
  }
  const lead = keys.length ? `${keys.length === 1 ? 'a key spawn to check' : `${keys.length} key spawns to check, the nearest`} ${whereOf(keys[0])} (${keys[0].note.replace(/; below ground$/, '')})` : ''
  const also = rest.map((c) => `${c.label.replace(/^An? /, (m) => m.toLowerCase())} ${whereOf(c)} (${c.note})`).join('; ')
  return `Around ${where}: ${lead}${lead && also ? '. Also: ' : ''}${also}.${set.boss ? ` A miniboss can spawn here (${set.boss}).` : ''}${keys.length ? ` ${KEY_CAUTION} Say "checked the key spot" as you clear each one.` : ''}`
}

const nearName = (atlas: Atlas, p: Pt) => {
  const n = nearestLocation(atlas, p)
  return n ? `, by ${n.n}` : ''
}

export interface KeyRound {
  /** The must-check key spawns on the map. */
  readonly spots: readonly Check[]
  readonly done: number
  /** Where they are: the nearest named place, how many, how many left. */
  readonly places: readonly { readonly name: string; readonly n: number; readonly left: number; readonly under: boolean }[]
  /** The keys they can hold, with the best share anywhere on the map. */
  readonly keys: readonly (readonly [string, number])[]
  /** Spots where a key is a small part of the loot. */
  readonly maybe: number
}

/** This map's key round: every must-check key spawn, by place, and what they can hold. */
export function keyRound(atlas: Atlas, from: Pt | null, checked: readonly string[] = []): KeyRound {
  const all = keySpots(atlas, from, checked)
  const spots = all.filter((c) => c.must)
  const places = new Map<string, { n: number; left: number; under: boolean }>()
  const best = new Map<string, number>()
  for (const c of spots) {
    const name = nearestLocation(atlas, c)?.n ?? 'the map'
    const p = places.get(name) ?? { n: 0, left: 0, under: true }
    places.set(name, { n: p.n + 1, left: p.left + (c.done ? 0 : 1), under: p.under && !!c.u })
  }
  for (const s of atlas.spots) if (s.k && keyTier(s) === 'must') for (const [n, p] of s.k) best.set(n, Math.max(best.get(n) ?? 0, p))
  return {
    spots,
    done: spots.filter((c) => c.done).length,
    places: [...places].map(([name, p]) => ({ name, ...p })).sort((a, b) => b.n - a.n),
    keys: [...best].sort((a, b) => b[1] - a[1]),
    maybe: all.length - spots.length,
  }
}

/** The key round in words: where the spawns are, what they can hold and what those keys open. */
export function keyRoundLine(atlas: Atlas, round: KeyRound, me: Pt | null, short = false): string {
  if (!round.spots.length) return `The map data shows no key spawns on ${atlas.name}.`
  const where = round.places.map((p) => `${p.n} by ${p.name}${p.under ? ' (below ground)' : ''}`).join(', ')
  const holds = round.keys.slice(0, 6).map(([n, p]) => `${n} (up to ${pct(p)})`).join(', ')
  const named = round.keys.map(([n]) => n).filter((n) => !COMMON_KEY.test(n))
  const uses = named
    .map((n) => {
      const v = vaultOf(n)
      const use = keyUse(n)
      return use ? `the ${n.replace(/^The /, '')} ${use}${v ? ` (about ${v.worth} of loot on average)` : ''}` : null
    })
    .filter((x): x is string => !!x)
    .slice(0, 3)
  if (short) return `${round.spots.length} key ${round.spots.length === 1 ? 'spawn' : 'spawns'} on ${atlas.name}: ${where}. They can hold: ${holds}. ${KEY_CAUTION}`
  const left = round.spots.filter((c) => !c.done)
  const nearest = me && left.length ? left.reduce((a, b) => (b.m < a.m ? b : a)) : null
  return `${round.spots.length} key ${round.spots.length === 1 ? 'spawn' : 'spawns'} on ${atlas.name}: ${where}. They can hold: ${holds}.${uses.length ? ` ${cap(uses.join('; '))}.` : ''}${round.done ? ` Checked this raid: ${round.done} of ${round.spots.length}.` : ''}${nearest ? ` Nearest not checked: ${whereOf(nearest)}.` : ''}${round.maybe ? ` ${round.maybe} more ${round.maybe === 1 ? 'spot' : 'spots'} can hold a key as a small part of the loot.` : ''} ${KEY_CAUTION} This is where keys can turn up, from the game's loot tables: not what is there now.`
}

/** The checks as spots for the map: key spawns numbered in the order to do them. */
export function checkSpots(checks: readonly Check[]): HSpot[] {
  let step = 0
  return checks
    .filter((c) => !c.done)
    .map((c) => ({ label: c.label, x: c.x, y: c.y, cat: c.kind === 'key' ? ('key' as const) : c.kind === 'door' ? ('door' as const) : ('container' as const), note: c.note, ...(c.u ? { u: 1 as const } : {}), ...(c.must ? { step: ++step } : {}) }))
}

/** The key spawn a "checked it" is about: the nearest one not ticked within reach of the spot. */
export function keyToTick(atlas: Atlas, from: Pt, checked: readonly string[], reachM = KEY_RADIUS_M): Check | null {
  return keySpots(atlas, from, checked).find((c) => c.must && !c.done && c.m <= reachM) ?? null
}
