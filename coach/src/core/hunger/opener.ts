// HUNGER: the spawn opener. The moment the player says where they spawned, the app says which key spawns
// are closest to that spot and which of them are on the way to a quest they are on, so the first minute of
// the raid has a plan. It is the same map data as the check list (where a key CAN be, from the game's loot
// tables) measured from the player's own stated spawn: nothing about what is there now or where anyone is.

import { atlasMetres, bearing, nearestLocation, roundM, type Atlas, type HSpot } from './atlas.ts'
import { KEY_CAUTION, keySpots, type Check } from './checks.ts'
import { rateWords, type KeyLog } from './keyLog.ts'
import type { MapShow } from './mapAsk.ts'
import type { StashBook } from './quests.ts'
import { plannableQuests } from './raidPlan.ts'
import type { Pt } from './routes.ts'

export interface OpenerKey {
  readonly id: string
  /** Key spawns side by side (the same keys, within 40 m) are one stop: how many, and each one's id. */
  readonly n: number
  readonly ids: readonly string[]
  readonly m: number
  readonly dir: string
  readonly u?: 1
  /** "Silver Key 28%, Gold Key 10%". */
  readonly note: string
  /** The named place it is by. */
  readonly place: string | null
  readonly mine?: { readonly checks: number; readonly finds: number }
}

export interface OpenerWay {
  /** The quest, the place its nearest spot is by, and how far that is from the spawn. */
  readonly quest: string
  readonly place: string | null
  readonly questM: number
  readonly questDir: string
  /** Which of `keys` (its place in the list, from 0) is on the way, or a further one by its distance. */
  readonly key: OpenerKey
  /** Metres the stop adds to the walk. */
  readonly extraM: number
  /** The quest's spot (atlas fractions). */
  readonly at: Pt
}

export interface Opener {
  /** The nearest key spawns not ticked, nearest first (at most three stops; spawns side by side are one stop). */
  readonly keys: readonly OpenerKey[]
  /** Key spawns on the map beyond those. */
  readonly more: number
  readonly onWay: readonly OpenerWay[]
  /** For the Companion and the panel. */
  readonly text: string
  /** For the voice: one or two short sentences. */
  readonly short: string
  readonly show: MapShow
}

const whereOf = (k: { m: number; dir: string; u?: 1 }) => `${roundM(k.m)} m ${k.dir}${k.u ? ', below ground' : ''}`
/** "adds about 50 m", or "is right on the way" when the stop costs next to nothing. */
export const wayWords = (extraM: number): string => (extraM < 10 ? 'is right on the way' : `adds about ${roundM(extraM)} m`)
const said = (k: { m: number; dir: string; u?: 1 }) => `${roundM(k.m)} metres ${k.dir}${k.u ? ', below ground' : ''}`

/**
 * What to open the raid with from a spawn: the nearest key spawns, and the ones that are on the way to a
 * quest the player is on (a stop that adds little to the walk: 60 m, or three tenths of the way there).
 * Null when the map data has no key spawn left to check.
 */
export function spawnOpener(atlas: Atlas, from: Pt, opts: { readonly book: StashBook; readonly checked?: readonly string[]; readonly log?: KeyLog | null }): Opener | null {
  const all = keySpots(atlas, from, opts.checked ?? [], opts.log ?? null).filter((c) => c.must && !c.done)
  if (!all.length) return null
  // Key spawns side by side with the same keys are one stop, named once.
  const stops: Check[][] = []
  for (const c of all) {
    const g = stops.find((s) => s[0].note === c.note && !!s[0].u === !!c.u && atlasMetres(atlas, s[0], c) <= 40)
    if (g) g.push(c)
    else stops.push([c])
  }
  const asKey = (g: readonly Check[]): OpenerKey => {
    const c = g[0]
    const logged = g.filter((x) => x.mine)
    const mine = logged.length ? { checks: logged.reduce((a, x) => a + x.mine!.checks, 0), finds: logged.reduce((a, x) => a + x.mine!.finds, 0) } : null
    return { id: c.id, n: g.length, ids: g.map((x) => x.id), m: c.m, dir: c.dir, ...(c.u ? { u: 1 as const } : {}), note: c.note.replace(/; below ground$/, ''), place: nearestLocation(atlas, c)?.n ?? null, ...(mine ? { mine } : {}) }
  }
  const stopOf = (c: Check) => stops.find((g) => g.includes(c))!
  const keys = stops.slice(0, 3).map(asKey)

  // On the way to a quest: the key spawn that adds least to the walk to the quest's nearest spot.
  // The two quests whose stop costs least come first.
  const ways: OpenerWay[] = []
  for (const p of plannableQuests(atlas, opts.book).filter((q) => q.state === 'active')) {
    const spot = p.spots.reduce((a, b) => (atlasMetres(atlas, from, b) < atlasMetres(atlas, from, a) ? b : a))
    const direct = atlasMetres(atlas, from, spot)
    const best = all
      .map((c) => ({ c, extra: c.m + atlasMetres(atlas, c, spot) - direct }))
      .filter((x) => x.extra <= Math.max(60, direct * 0.3))
      .sort((a, b) => a.extra - b.extra)[0]
    if (!best || ways.some((w) => w.quest === p.quest.name)) continue
    ways.push({ quest: p.quest.name, place: nearestLocation(atlas, spot)?.n ?? null, questM: direct, questDir: bearing(from, spot), key: asKey(stopOf(best.c)), extraM: Math.max(0, best.extra), at: { x: spot.x, y: spot.y } })
  }
  const onWay = ways.sort((a, b) => a.extraM - b.extraM).slice(0, 2)

  const first = keys[0]
  const mine = first.mine ? `; yours: ${rateWords(first.mine.checks, first.mine.finds)}` : ''
  const then = keys.slice(1).map((k) => `${whereOf(k)}${k.n > 1 ? ` (${k.n} spots)` : ''}`)
  const more = stops.slice(3).reduce((a, g) => a + g.length, 0)
  const way = onWay.map((w) => `On the way to ${w.quest}${w.place ? ` (${w.place}, ${roundM(w.questM)} m ${w.questDir})` : ''}: the key spawn ${whereOf(w.key)} ${wayWords(w.extraM)}.`)
  const text = `From your spawn: the nearest key spawn is ${whereOf(first)}${first.place ? `, by ${first.place}` : ''} (${first.n > 1 ? `${first.n} spots side by side; ` : ''}${first.note}${mine}).${then.length ? ` Then: ${then.join('; ')}.` : ''}${more ? ` ${more} more on the map.` : ''}${way.length ? ` ${way.join(' ')}` : ''} ${KEY_CAUTION}`
  const short = `Nearest key spawn: ${said(first)}.${onWay.length ? ` One is on the way to ${onWay[0].quest}.` : ''}`

  const spots: HSpot[] = [{ label: 'You', x: from.x, y: from.y, cat: 'you' }]
  stops.slice(0, 3).forEach((g, i) => g.forEach((c) => spots.push({ label: 'Key spawn', x: c.x, y: c.y, cat: 'key', note: c.note, ...(c.u ? { u: 1 as const } : {}), step: i + 1 })))
  for (const w of onWay) {
    if (!keys.some((k) => k.id === w.key.id)) for (const c of all.filter((x) => w.key.ids.includes(x.id))) spots.push({ label: 'Key spawn (on your way)', x: c.x, y: c.y, cat: 'key', note: c.note, ...(c.u ? { u: 1 as const } : {}) })
    spots.push({ label: w.quest, x: w.at.x, y: w.at.y, cat: 'quest' })
  }
  return { keys, more, onWay, text, short, show: { map: atlas.map, title: 'From your spawn', caption: 'the nearest key spawns', spots } }
}
