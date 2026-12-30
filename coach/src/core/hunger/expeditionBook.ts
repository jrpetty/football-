// The player's HUNGER expedition log: each raid's map, when it ended, how (out alive or dead), what was in
// the haul, the quests ticked and where it ended. Nothing here is read from the game: the player says
// "I extracted" or "I died" (or presses a button) and the coach notes what it already knew.
// Kept apart from the reference data so the main process can check it without loading the reference.

// (keyLog.ts, replay.ts and watch.ts have no imports of their own either.)
import { isKeyLog, type KeyLog } from './keyLog.ts'
import { isReplay, type Replay } from './replay.ts'
import { isWatchReport, type WatchReport } from './watch.ts'

export type Outcome = 'extracted' | 'died'

/** A point as pins keep it: atlas fractions (space 'atlas') on the three maps, picture fractions on a level. */
export interface ExpeditionSpot {
  readonly x: number
  readonly y: number
  readonly space?: 'atlas'
}

export interface Expedition {
  readonly id: string
  /** The map ("sombre-forest"), and the level under it when it ended there ("the-pit-ii"). */
  readonly map: string
  readonly level?: string
  /** When it ended (ms since 1970), and when it started when a raid timer was running. */
  readonly endedAt: number
  readonly startedAt?: number
  readonly outcome: Outcome
  /** What was in the haul: brought out (extracted) or lost (died). */
  readonly haul: Readonly<Record<string, number>>
  /** Quests ticked during it, and straight after it (handed in at the Chateau). */
  readonly quests?: readonly string[]
  /** Where it ended, on the map (or the level) it ended on. */
  readonly at?: ExpeditionSpot
  /** The named place it ended at or near ("Basin Bridge Redoubt"). */
  readonly place?: string
  readonly party?: 1 | 2 | 3
  /** The player's own words ("to a trio at the mill"). */
  readonly note?: string
  /** The guns taken in (picked before the raid, kept from one raid to the next). */
  readonly kit?: readonly string[]
  /** The guns seen in your hands during it (from screen reading, when it was on). */
  readonly gunsUsed?: readonly string[]
  /** What killed you, in a word or two ("Players", "Dreg", "Bleeding", "Don't know"). */
  readonly killedBy?: string
  /** Player kills in the raid, by who got them ("You", or a squadmate's name), as told after it. */
  readonly kills?: Readonly<Record<string, number>>
  /** Where you were during it, in order (each time you were placed on the map), on the map it ended on. */
  readonly path?: readonly ExpeditionSpot[]
  /** The haul's value then, in copper (catalogue values change between patches). */
  readonly worth?: number
  /** Your stash's value just after the raid, in copper (for the money tracker). */
  readonly stashWorth?: number
  /** The challenge taken on (challenge mode), and whether you beat it (unset until told). */
  readonly challenge?: { readonly title: string; readonly done?: boolean; readonly game?: true; readonly score?: number; readonly code?: string }
  /** What the sound engine counted in the raid (when it was listening): others' shots by how near, explosions, busy fights. */
  readonly sounds?: { readonly shots: number; readonly near: number; readonly mid: number; readonly far: number; readonly explosions: number; readonly fights: number }
  /** What the coach saw on your own HUD: seconds bleeding, on very low health and so on, and what was still going on at the end. */
  readonly watch?: WatchReport
  /** Your health over the raid and what happened when (numbers and names, never pictures). */
  readonly replay?: Replay
}

export interface ExpeditionBook {
  readonly version: 1
  readonly expeditions: readonly Expedition[]
  /** The player's own key log (checks and finds per key spot), kept with the raid records. */
  readonly keyLog?: KeyLog
}

export const MAX_EXPEDITIONS = 1000
export const MAX_NOTE = 160
export const MAX_PATH = 80
export const MAX_GUNS = 8
/** You and up to three squadmates by name. */
export const MAX_KILLERS = 4
export const EMPTY_EXPEDITIONS: ExpeditionBook = { version: 1, expeditions: [] }

const ID = /^ex-[a-z0-9]{4,24}$/
const MAP_ID = /^[a-z0-9][a-z0-9-]{0,47}$/
// From 2020 to 2100: anything else is not a real time.
const TIME_MIN = 1_577_836_800_000
const TIME_MAX = 4_102_444_800_000

const isTime = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v) && v >= TIME_MIN && v <= TIME_MAX
const isFraction = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v) && v >= 0 && v <= 1
const isText = (v: unknown, max: number) => typeof v === 'string' && v.trim().length > 0 && v.length <= max && !/[\u0000-\u001f<>]/.test(v)

function isSpot(v: unknown): v is ExpeditionSpot {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const s = v as Record<string, unknown>
  return isFraction(s.x) && isFraction(s.y) && (s.space === undefined || s.space === 'atlas') && Object.keys(s).every((k) => k === 'x' || k === 'y' || k === 'space')
}

function isCounts(v: unknown): v is Record<string, number> {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const e = Object.entries(v)
  return e.length <= 400 && e.every(([k, n]) => k.length > 0 && k.length <= 80 && typeof n === 'number' && Number.isInteger(n) && n > 0 && n <= 1_000_000)
}

export function isExpedition(v: unknown): v is Expedition {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const e = v as Record<string, unknown>
  if (typeof e.id !== 'string' || !ID.test(e.id)) return false
  if (typeof e.map !== 'string' || !MAP_ID.test(e.map)) return false
  if (e.level !== undefined && (typeof e.level !== 'string' || !MAP_ID.test(e.level))) return false
  if (!isTime(e.endedAt)) return false
  if (e.startedAt !== undefined && (!isTime(e.startedAt) || e.startedAt > e.endedAt || e.endedAt - e.startedAt > 6 * 3600_000)) return false
  if (e.outcome !== 'extracted' && e.outcome !== 'died') return false
  if (!isCounts(e.haul)) return false
  if (e.quests !== undefined && !(Array.isArray(e.quests) && e.quests.length <= 100 && e.quests.every((q) => typeof q === 'string' && q.length > 0 && q.length <= 80))) return false
  if (e.at !== undefined && !isSpot(e.at)) return false
  if (e.place !== undefined && !isText(e.place, 80)) return false
  if (e.party !== undefined && e.party !== 1 && e.party !== 2 && e.party !== 3) return false
  if (e.note !== undefined && !isText(e.note, MAX_NOTE)) return false
  const names = (v: unknown) => Array.isArray(v) && v.length <= MAX_GUNS && v.every((x) => isText(x, 60))
  if (e.kit !== undefined && !names(e.kit)) return false
  if (e.gunsUsed !== undefined && !names(e.gunsUsed)) return false
  if (e.killedBy !== undefined && !isText(e.killedBy, 60)) return false
  if (e.kills !== undefined) {
    if (!e.kills || typeof e.kills !== 'object' || Array.isArray(e.kills)) return false
    const k = Object.entries(e.kills as Record<string, unknown>)
    if (k.length > MAX_KILLERS || !k.every(([name, n]) => isText(name, 30) && typeof n === 'number' && Number.isInteger(n) && n >= 0 && n <= 99)) return false
  }
  if (e.path !== undefined && !(Array.isArray(e.path) && e.path.length <= MAX_PATH && e.path.every(isSpot))) return false
  if (e.worth !== undefined && !(typeof e.worth === 'number' && Number.isInteger(e.worth) && e.worth >= 0 && e.worth <= 1e10)) return false
  if (e.stashWorth !== undefined && !(typeof e.stashWorth === 'number' && Number.isInteger(e.stashWorth) && e.stashWorth >= 0 && e.stashWorth <= 1e12)) return false
  if (e.challenge !== undefined) {
    const c = e.challenge as Record<string, unknown> | null
    if (!c || typeof c !== 'object' || Array.isArray(c) || !isText(c.title, 60) || (c.done !== undefined && typeof c.done !== 'boolean') || (c.game !== undefined && c.game !== true) || (c.score !== undefined && !(typeof c.score === 'number' && Number.isInteger(c.score) && c.score >= 0 && c.score <= 999)) || (c.code !== undefined && !(typeof c.code === 'string' && /^HG-[A-Z2-9-]{8,24}$/.test(c.code))) || Object.keys(c).some((k) => !['title', 'done', 'game', 'score', 'code'].includes(k))) return false
  }
  if (e.sounds !== undefined) {
    const c = e.sounds as Record<string, unknown> | null
    const keys = ['shots', 'near', 'mid', 'far', 'explosions', 'fights']
    if (!c || typeof c !== 'object' || Array.isArray(c) || Object.keys(c).length !== keys.length || !keys.every((k) => typeof c[k] === 'number' && Number.isInteger(c[k]) && (c[k] as number) >= 0 && (c[k] as number) <= 9999)) return false
  }
  if (e.watch !== undefined && !isWatchReport(e.watch)) return false
  if (e.replay !== undefined && !(isReplay(e.replay) && (e.replay.path === undefined || (Array.isArray(e.path) && e.path.length === e.replay.path.length)))) return false
  return true
}

export function isExpeditionBook(v: unknown): v is ExpeditionBook {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const b = v as Record<string, unknown>
  if (b.version !== 1 || !Array.isArray(b.expeditions) || b.expeditions.length > MAX_EXPEDITIONS) return false
  const ids = new Set<string>()
  for (const e of b.expeditions) {
    if (!isExpedition(e) || ids.has(e.id)) return false
    ids.add(e.id)
  }
  if (b.keyLog !== undefined && !isKeyLog(b.keyLog)) return false
  return true
}
