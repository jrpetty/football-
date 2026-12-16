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
import { findsOf, rateWords, spotLog, type KeyLog } from './keyLog.ts'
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
  /** Every spot of a line that stands for several (for the map), nearest first. */
  readonly spots?: readonly { readonly x: number; readonly y: number; readonly u?: 1 }[]
  /** Ticked this raid. */
  readonly done: boolean
  /** A key spot: the keys it can hold, best share first. */
  readonly keys?: readonly string[]
  /** A key spot the player has checked before: their own checks and finds there. */
  readonly mine?: { readonly checks: number; readonly finds: number }
}

export interface CheckOpts {
  readonly book: StashBook
  /** Ids ticked this raid. */
  readonly checked: readonly string[]
  /** How far to look for doors and containers, and for key spawns (they are worth a longer walk). */
  readonly radiusM?: number
  readonly keyRadiusM?: number
  /** The player's own key log, for "yours: 3 keys in 12 checks" on key spots. */
  readonly log?: KeyLog | null
  /** Only these kinds (all of them when left out). */
  readonly show?: readonly CheckFilter[]
  /** Every line in reach: no cap on how many lines of loot, doors and the rest. */
  readonly full?: boolean
}

/** The kinds the list can show or hide. A key spot is 'key' when it is a must-check, else 'maybe'. */
export type CheckFilter = 'key' | 'maybe' | 'vault' | 'door' | 'quest' | 'loot'
export const CHECK_FILTERS: readonly { readonly id: CheckFilter; readonly label: string; readonly hint: string }[] = [
  { id: 'key', label: 'Key spawns', hint: 'Spots that can hold a dungeon key: the must-checks' },
  { id: 'maybe', label: 'Small-chance keys', hint: 'Containers where a key is a small part of the loot' },
  { id: 'vault', label: 'Vaults', hint: 'Vaults that a named key opens' },
  { id: 'door', label: 'Locked doors', hint: 'Locked doors, and whether you hold the key' },
  { id: 'quest', label: 'Quest items', hint: 'Containers that can hold what your quests are short of' },
  { id: 'loot', label: 'Loot', hint: 'The best containers, and guns lying in the open' },
]
/** How far the list looks: near you, wider, or the whole map. Key spawns get a longer reach. */
export type CheckReach = 'near' | 'wide' | 'map'
export const CHECK_REACH: readonly { readonly id: CheckReach; readonly label: string; readonly m: number; readonly keyM: number }[] = [
  { id: 'near', label: 'Near me', m: 100, keyM: 200 },
  { id: 'wide', label: 'Wider', m: 250, keyM: 400 },
  { id: 'map', label: 'Whole map', m: Infinity, keyM: Infinity },
]

/** What the player chose to see: which kinds, how far, kept on the map or not, ticked ones or not. */
export interface CheckView {
  readonly show: readonly CheckFilter[]
  readonly reach: CheckReach
  /** Kept drawn on the map, following the player. */
  readonly onMap: boolean
  /** Ticked lines stay in the list (at the end). */
  readonly ticked: boolean
}
export const DEFAULT_CHECK_VIEW: CheckView = { show: CHECK_FILTERS.map((f) => f.id), reach: 'near', onMap: false, ticked: true }

/** A saved view read back: anything that is not one comes back as the default. */
export function readCheckView(v: unknown): CheckView {
  if (!v || typeof v !== 'object') return DEFAULT_CHECK_VIEW
  const r = v as Record<string, unknown>
  const show = Array.isArray(r.show) ? CHECK_FILTERS.map((f) => f.id).filter((id) => (r.show as unknown[]).includes(id)) : DEFAULT_CHECK_VIEW.show
  const reach = CHECK_REACH.find((x) => x.id === r.reach)?.id ?? 'near'
  return { show, reach, onMap: r.onMap === true, ticked: r.ticked !== false }
}

/** Which toggle a line belongs to. */
export const filterOf = (c: Pick<Check, 'kind' | 'must'>): CheckFilter => (c.kind === 'key' ? (c.must ? 'key' : 'maybe') : c.kind)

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
export function keySpots(atlas: Atlas, from: Pt | null, checked: readonly string[] = [], log: KeyLog | null = null): Check[] {
  const c = from ?? { x: 0.5, y: 0.5 }
  return atlas.spots
    .filter((s) => s.k)
    .map((s): Check => {
      const must = keyTier(s) === 'must'
      const id = idOf('k', s)
      const mine = spotLog(log, atlas.map, id)
      return { id, kind: 'key', must, label: must ? 'Key spawn' : 'May hold a key', note: `${keysNote(s)}${s.u ? '; below ground' : ''}`, x: s.x, y: s.y, ...(s.u ? { u: 1 as const } : {}), m: atlasMetres(atlas, c, s), dir: bearing(c, s), count: 1, keys: s.k!.map(([n]) => n), ...(mine ? { mine: { checks: mine.checks, finds: findsOf(mine) } } : {}), done: checked.includes(id) }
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

type Ranked = Check & { readonly rank: number }

/** Every line in reach of a spot, ranked, before any toggle or cap. */
function gather(atlas: Atlas, from: Pt, opts: CheckOpts): { readonly out: Ranked[]; readonly keys: Check[]; readonly radius: number; readonly keyRadius: number } {
  const radius = opts.radiusM ?? CHECK_RADIUS_M
  const keyRadius = opts.keyRadiusM ?? KEY_RADIUS_M
  const dist = (s: Pt) => atlasMetres(atlas, from, s)
  const make = (kind: CheckKind, s: AtlasSpot, label: string, note: string, extra: Partial<Check> & { readonly rank?: number } = {}): Ranked => {
    const id = idOf(kind[0], s)
    return { id, kind, must: false, label, note, x: s.x, y: s.y, ...(s.u ? { u: 1 as const } : {}), m: dist(s), dir: bearing(from, s), count: 1, done: opts.checked.includes(id), rank: 0, ...extra }
  }
  const out: Ranked[] = []
  const group = (spots: readonly AtlasSpot[]) => (spots.length > 1 ? { spots: [...spots].sort((x, y) => dist(x) - dist(y)).slice(0, 40).map((x) => ({ x: x.x, y: x.y, ...(x.u ? { u: 1 as const } : {}) })) } : {})

  // Key spawns: the must-checks within the longer reach, the others within the short one.
  const keys = keySpots(atlas, from, opts.checked, opts.log ?? null)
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
      out.push(make('quest', nearest, label, `can hold ${it} (${pct(p)}): ${n.quests[0] ?? 'your quest'} needs ${n.short} more`, { count: spots.length, ...group(spots), rank: 700 - dist(nearest) / 10 }))
      continue
    }
    const open = weaponSpawn(name) || /\bRecipe - /.test(name)
    const w = containerWeight(name, null)
    if (!open && w < GOOD_WEIGHT) continue
    const worth = info && info.ev >= 100 ? `about ${moneyText(Math.round(info.ev / 100) * 100)} each on average` : open ? 'lying in the open' : 'valuables'
    out.push(make('loot', nearest, open ? name : label, worth, { count: spots.length, ...group(spots), rank: (open ? 520 : 500 + Math.min(40, w * 2)) - dist(nearest) / 10 }))
  }

  return { out, keys, radius, keyRadius }
}

/** What is worth checking around a spot, in the order to do it. */
export function checksNear(atlas: Atlas, from: Pt, opts: CheckOpts): CheckSet {
  const { out, keys, radius, keyRadius } = gather(atlas, from, opts)
  const shown = opts.show ? out.filter((c) => opts.show!.includes(filterOf(c))) : out
  // Not ticked first, in rank order; at most six that are not must-check key spawns (those all stay).
  const ordered = shown.sort((a, b) => Number(a.done) - Number(b.done) || b.rank - a.rank)
  const checks: Check[] = []
  let others = 0
  let loot = 0
  for (const { rank: _rank, ...c } of ordered) {
    if (!opts.full && (c.kind !== 'key' || !c.must)) {
      // Plain loot takes four lines at most, so a door or a vault close by still gets one.
      if (others >= 6 || (c.kind === 'loot' && loot >= 4)) continue
      others++
      if (c.kind === 'loot') loot++
    }
    checks.push(c)
  }
  const boss = Number.isFinite(radius) ? atlas.spots.find((s) => s.c === 'boss' && atlasMetres(atlas, from, s) <= radius) : undefined
  return {
    checks,
    keysLeft: checks.filter((c) => c.must && !c.done).length,
    nextKey: keys.find((k) => k.must && !k.done && k.m > keyRadius) ?? null,
    boss: boss ? boss.n : null,
  }
}

/** The list as the player chose to see it, with how many lines each toggle holds in reach. */
export interface ViewSet extends CheckSet {
  /** Lines in reach per toggle, whether shown or not. */
  readonly counts: Readonly<Record<CheckFilter, number>>
  /** Lines in reach that the toggles hide. */
  readonly hidden: number
  /** Measured from the player (false: no spot known, so the whole map from its middle and no distances). */
  readonly located: boolean
  readonly reach: CheckReach
}

/**
 * The checks for a view: the kinds switched on, as far as the reach goes. With the default view near the
 * player the list is the short one (checksNear); any other choice lists every line of the kinds asked for.
 * With no spot known the whole map is listed, measured from its middle.
 */
export function viewChecks(atlas: Atlas, from: Pt | null, opts: Pick<CheckOpts, 'book' | 'checked' | 'log'>, view: CheckView): ViewSet {
  const reach = from ? view.reach : 'map'
  const r = CHECK_REACH.find((x) => x.id === reach)!
  const at = from ?? { x: 0.5, y: 0.5 }
  const base = { ...opts, radiusM: r.m, keyRadiusM: r.keyM }
  const all = gather(atlas, at, base).out
  const counts = Object.fromEntries(CHECK_FILTERS.map((f) => [f.id, 0])) as Record<CheckFilter, number>
  for (const c of all) counts[filterOf(c)]++
  const plain = reach === 'near' && view.show.length === CHECK_FILTERS.length
  const set = checksNear(atlas, at, { ...base, show: view.show, full: !plain })
  const checks = view.ticked ? set.checks : set.checks.filter((c) => !c.done)
  return { ...set, checks, counts, hidden: all.filter((c) => !view.show.includes(filterOf(c))).length, located: !!from, reach }
}

/** A check as a mark on the map: its toggle, ticked or not, and its number when it is a must-check still to do. */
export interface CheckMark {
  readonly id: string
  readonly label: string
  readonly note: string
  readonly x: number
  readonly y: number
  readonly u?: 1
  readonly kind: CheckFilter
  readonly done: boolean
  readonly step?: number
  /** One of several spots of the same line: drawn, but only the nearest carries the name. */
  readonly quiet?: true
}

/** The view's checks as marks for the map: every spot of a line that stands for several, at most `max` in all. */
export function checkMarks(checks: readonly Check[], max = 120): CheckMark[] {
  let step = 0
  const out: CheckMark[] = []
  for (const c of checks) {
    const kind = filterOf(c)
    const pts = c.spots ?? [{ x: c.x, y: c.y, ...(c.u ? { u: 1 as const } : {}) }]
    const n = c.must && !c.done ? ++step : 0
    pts.forEach((p, i) => out.push({ id: `${c.id}${i ? `#${i}` : ''}`, label: c.label, note: `${c.note.replace(/; below ground$/, '')}${c.mine ? ` · yours: ${rateWords(c.mine.checks, c.mine.finds)}` : ''}`, x: p.x, y: p.y, ...(p.u ? { u: 1 as const } : {}), kind, done: c.done, ...(n && !i ? { step: n } : {}), ...(i ? { quiet: true as const } : {}) }))
  }
  return out.slice(0, max)
}

const KIND_WORDS: readonly (readonly [CheckFilter, RegExp])[] = [
  ['maybe', /^(?:small[- ]chance|maybe|possible|other) keys?(?: spots?)?$/],
  ['key', /^(?:the )?(?:dungeon )?keys?(?: spawns?| spots?)?$/],
  ['vault', /^(?:the )?vaults?$/],
  ['door', /^(?:the )?(?:locked )?doors?$/],
  ['quest', /^(?:the |my )?quest (?:items?|containers?|loot|stuff|things)$/],
  ['loot', /^(?:the )?(?:loot|containers?|chests?|boxes)$/],
]
const kindsSaid = (words: string): CheckFilter[] | null => {
  const out: CheckFilter[] = []
  for (const part of words.split(/\s*(?:,|\band\b|&)\s*/).filter(Boolean)) {
    const hit = KIND_WORDS.find(([, re]) => re.test(part.trim()))
    if (!hit) return null
    if (!out.includes(hit[0])) out.push(hit[0])
  }
  return out.length ? out : null
}
const names = (ids: readonly CheckFilter[]) => {
  const l = ids.map((id) => CHECK_FILTERS.find((f) => f.id === id)!.label.toLowerCase())
  return l.length > 1 ? `${l.slice(0, -1).join(', ')} and ${l[l.length - 1]}` : (l[0] ?? 'nothing')
}
/** The view in a sentence: "The check list shows key spawns and vaults, near you (100 m; key spawns 200 m), kept on your map." */
export function viewLine(view: CheckView): string {
  const r = CHECK_REACH.find((x) => x.id === view.reach)!
  const all = view.show.length === CHECK_FILTERS.length
  const what = !view.show.length ? 'nothing (every kind is switched off)' : all ? 'everything' : names(view.show)
  const far = r.id === 'map' ? 'across the whole map' : `${r.id === 'near' ? 'near you' : 'wider'} (${r.m} m; key spawns ${r.keyM} m)`
  return `The check list shows ${what}, ${far}${view.onMap ? ', kept on your map' : ''}${view.ticked ? '' : ', without the ticked lines'}.`
}
const inOrder = (ids: readonly CheckFilter[]) => CHECK_FILTERS.map((f) => f.id).filter((id) => ids.includes(id))

/**
 * A spoken or typed change to the check view: "only show keys", "hide loot", "show doors too",
 * "show everything to check", "checks on the map", "checks off the map", "check the whole map",
 * "check wider", "near me only", "hide ticked". Null when the words are about something else.
 */
export function viewSaid(q: string, view: CheckView): { readonly view: CheckView; readonly text: string } | null {
  const said = q.toLowerCase().replace(/[.!?]+$/, '').replace(/\s+/g, ' ').trim()
  const tail = '(?: (?:in|on|from|to) (?:the |my )?(?:check ?list|checks|list))?'
  const only = said.match(new RegExp(`^(?:(?:only|just) (?:show |list |check )?(?:me )?|(?:show|list|check) (?:me )?(?:only|just) )(.+?)${tail}$`))
  if (only) {
    const k = kindsSaid(only[1])
    if (k) return { view: { ...view, show: inOrder(k) }, text: `The check list now shows only ${names(inOrder(k))}.` }
  }
  const hide = said.match(new RegExp(`^(?:hide|drop|remove|leave out) (.+?)${tail}$`))
  if (hide) {
    const k = kindsSaid(hide[1])
    if (k) {
      const show = view.show.filter((id) => !k.includes(id))
      return { view: { ...view, show }, text: `Hidden from the check list: ${names(k)}.${show.length ? '' : ' Nothing is left switched on.'}` }
    }
  }
  const add = said.match(/^(?:show|list|add|bring back) (?:me )?(.+?) (?:too|as well|again|back|(?:in|on|to) (?:the |my )?(?:check ?list|checks|list))$/)
  if (add) {
    const k = kindsSaid(add[1])
    if (k) return { view: { ...view, show: inOrder([...view.show, ...k]) }, text: `Back in the check list: ${names(k)}.` }
  }
  if (/^(?:show|list) (?:me )?(?:everything|all(?: of it| checks| the checks)?)(?: to check| (?:in|on) (?:the |my )?(?:check ?list|list))?$|^reset (?:the |my )?(?:check ?list|checks)$/.test(said)) return { view: { ...view, show: DEFAULT_CHECK_VIEW.show, ticked: true }, text: 'The check list shows everything again.' }
  if (/^(?:(?:keep|put|draw|show|pin) (?:the |my )?(?:checks?|check ?list|things to check) on (?:the |my )?map|checks? on (?:the |my )?map)$/.test(said)) return { view: { ...view, onMap: true }, text: 'The check list stays on your map and follows you.' }
  if (/^(?:(?:take|get|clear|hide|remove) (?:the |my )?(?:checks?|check ?list|things to check) (?:off|from) (?:the |my )?map|checks? off (?:the |my )?map|hide (?:the |my )?(?:checks|check ?list))$/.test(said)) return { view: { ...view, onMap: false }, text: 'The check list is off your map.' }
  if (/^(?:check|checks? (?:for|across|on)|list|look (?:at|across)) (?:the )?(?:whole|entire|full) map$|^whole map (?:checks?|check ?list)$/.test(said)) return { view: { ...view, reach: 'map' }, text: 'The check list covers the whole map.' }
  if (/^(?:check|look|checks?) (?:a bit |a little )?(?:wider|further|farther)(?: out)?$|^wider (?:checks?|check ?list)$/.test(said)) return { view: { ...view, reach: 'wide' }, text: 'The check list looks wider: 250 m, and 400 m for key spawns.' }
  if (/^(?:(?:only |just )?(?:check|checks?) near me only|(?:back to |only |just )near me|near me only|(?:check|checks?) close(?: by)? only)$/.test(said)) return { view: { ...view, reach: 'near' }, text: 'The check list is back to near you: 100 m, and 200 m for key spawns.' }
  const tick = said.match(/^(hide|show) (?:the )?(?:ticked|checked|done)(?: ones| checks| lines)?$/)
  if (tick) return { view: { ...view, ticked: tick[1] === 'show' }, text: tick[1] === 'show' ? 'Ticked lines stay in the check list.' : 'Ticked lines are hidden from the check list.' }
  return null
}

const whereOf = (c: Check) => `${roundM(c.m)} m ${c.dir}${c.u ? ', below ground' : ''}`
/** The caution that goes with any key spot: general, and never about where anyone is. */
export const KEY_CAUTION = 'Other players go for the key spots too, so go in ready.'

/** The list in a sentence or two, for the Companion and the voice. */
export function checkLine(set: CheckSet, where: string, atlas: Atlas, reachM: number | null = CHECK_RADIUS_M): string {
  const todo = set.checks.filter((c) => !c.done)
  const keys = todo.filter((c) => c.must)
  const rest = todo.filter((c) => !c.must).slice(0, 4)
  const ticked = set.checks.filter((c) => c.must && c.done).length
  if (!todo.length) {
    const next = set.nextKey
    return `Nothing that stands out ${reachM === null ? `on the map from ${where}` : `within ${reachM} m of ${where}`}${ticked ? ` (${ticked} key ${ticked === 1 ? 'spawn' : 'spawns'} here ticked)` : ''}.${next ? ` The nearest key spawn not checked is ${roundM(next.m)} m ${next.dir}${nearName(atlas, next)}.` : ''}`
  }
  const lead = keys.length ? `${keys.length === 1 ? 'a key spawn to check' : `${keys.length} key spawns to check, the nearest`} ${whereOf(keys[0])} (${keys[0].note.replace(/; below ground$/, '')}${keys[0].mine ? `; yours: ${rateWords(keys[0].mine.checks, keys[0].mine.finds)}` : ''})` : ''
  const also = rest.map((c) => `${c.label.replace(/^An? /, (m) => m.toLowerCase())} ${whereOf(c)} (${c.note})`).join('; ')
  return `${reachM === null ? `Across the map from ${where}` : `Around ${where}`}: ${lead}${lead && also ? '. Also: ' : ''}${also}.${set.boss ? ` A miniboss can spawn here (${set.boss}).` : ''}${keys.length ? ` ${KEY_CAUTION} Say "checked the key spot" as you clear each one.` : ''}`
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
  /** The player's own checks and finds over these spots (null: none logged). */
  readonly mine: { readonly checks: number; readonly finds: number } | null
}

/** This map's key round: every must-check key spawn, by place, and what they can hold. */
export function keyRound(atlas: Atlas, from: Pt | null, checked: readonly string[] = [], log: KeyLog | null = null): KeyRound {
  const all = keySpots(atlas, from, checked, log)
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
    mine: all.some((c) => c.mine) ? { checks: all.reduce((n, c) => n + (c.mine?.checks ?? 0), 0), finds: all.reduce((n, c) => n + (c.mine?.finds ?? 0), 0) } : null,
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
  return `${round.spots.length} key ${round.spots.length === 1 ? 'spawn' : 'spawns'} on ${atlas.name}: ${where}. They can hold: ${holds}.${uses.length ? ` ${cap(uses.join('; '))}.` : ''}${round.done ? ` Checked this raid: ${round.done} of ${round.spots.length}.` : ''}${nearest ? ` Nearest not checked: ${whereOf(nearest)}.` : ''}${round.maybe ? ` ${round.maybe} more ${round.maybe === 1 ? 'spot' : 'spots'} can hold a key as a small part of the loot.` : ''} ${KEY_CAUTION} This is where keys can turn up, from the game's loot tables: not what is there now.${round.mine ? ` Your own log here: ${rateWords(round.mine.checks, round.mine.finds)}.` : ''}`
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

/**
 * The spot a "found a key" is about: within reach of the player, one that can hold that key when it was
 * named, one with no find this raid before one with, the nearest first. Null: none in reach.
 */
export function keySpotFor(atlas: Atlas, from: Pt, key: string | null, found: readonly { readonly id: string }[] = [], reachM = KEY_RADIUS_M): Check | null {
  const near = keySpots(atlas, from).filter((c) => c.m <= reachM)
  const holds = key ? near.filter((c) => c.keys?.includes(key)) : []
  const pool = holds.length ? holds : near
  const had = (c: Check) => Number(found.some((f) => f.id === c.id))
  return [...pool].sort((a, b) => had(a) - had(b) || a.m - b.m)[0] ?? null
}
