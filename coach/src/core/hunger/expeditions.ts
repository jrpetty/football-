// HUNGER expedition review: from the player's log (expeditionBook.ts), how often they get out on each
// map, what they bring out and lose, how long raids last, the run of the latest results, and the places
// their raids end near most ("you die most near Basin Bridge Redoubt"). Answers in plain words for the
// Companion, from the player's own records on this computer.

import { MAPS } from './data.ts'
import { levelOf, locationNamed, nearestLocation, type Atlas } from './atlas.ts'
import { questById } from './quests.ts'
import { MAX_EXPEDITIONS, MAX_NOTE, type Expedition, type Outcome } from './expeditionBook.ts'

export { EMPTY_EXPEDITIONS, isExpedition, isExpeditionBook, MAX_EXPEDITIONS, MAX_GUNS, MAX_KILLERS, MAX_NOTE, MAX_PATH, type Expedition, type ExpeditionBook, type ExpeditionSpot, type Outcome } from './expeditionBook.ts'

export const mapName = (id: string): string => MAPS.find((m) => m.id === id)?.name ?? levelOf(id)?.name ?? id
/** "Sombre Forest", or "The Pit II (under Sombre Forest)". */
export const whereName = (e: Pick<Expedition, 'map' | 'level'>): string => (e.level ? `${levelOf(e.level)?.name ?? e.level} (under ${mapName(e.map)})` : mapName(e.map))
export const itemCount = (e: Pick<Expedition, 'haul'>): number => Object.values(e.haul).reduce((s, n) => s + n, 0)
export const questNames = (e: Pick<Expedition, 'quests'>): string[] => (e.quests ?? []).map((id) => questById(id)?.name ?? id)
/** Minutes from start to end, when the raid timer gave a start. */
export const raidMinutes = (e: Pick<Expedition, 'startedAt' | 'endedAt'>): number | null => (e.startedAt ? Math.max(0, (e.endedAt - e.startedAt) / 60_000) : null)

export function expeditionId(now: number, rand: () => number = Math.random): string {
  return `ex-${now.toString(36)}${Math.floor(rand() * 36 ** 4)
    .toString(36)
    .padStart(4, '0')}`
}

/** The log with one more, oldest first, at most MAX_EXPEDITIONS (the oldest go). */
export function addExpedition(list: readonly Expedition[], e: Expedition): Expedition[] {
  return [...list.filter((x) => x.id !== e.id), e].sort((a, b) => a.endedAt - b.endedAt).slice(-MAX_EXPEDITIONS)
}

/** A tidy note in the player's words, or undefined. */
export function cleanNote(s: string | null | undefined): string | undefined {
  const t = (s ?? '')
    .replace(/[\u0000-\u001f<>]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, MAX_NOTE)
    .trim()
  return t ? t : undefined
}

// --- Numbers -------------------------------------------------------------------------------------

export interface ExpeditionStats {
  readonly raids: number
  readonly out: number
  readonly died: number
  /** Share got out of (0 to 1), null with none logged. */
  readonly outRate: number | null
  /** Items brought out per raid got out of, and lost per death (null with none of that kind). */
  readonly itemsOut: number | null
  readonly itemsLost: number | null
  /** Average minutes, from the raids a timer was running for (null with none), and how many those are. */
  readonly minutes: number | null
  readonly timed: number
  readonly quests: number
  /** The run of one result at the end of the log (the latest raids). */
  readonly streak: { readonly outcome: Outcome; readonly n: number } | null
}

const mean = (xs: readonly number[]) => (xs.length ? xs.reduce((s, x) => s + x, 0) / xs.length : null)

export function expeditionStats(list: readonly Expedition[]): ExpeditionStats {
  const out = list.filter((e) => e.outcome === 'extracted')
  const died = list.filter((e) => e.outcome === 'died')
  const mins = list.map(raidMinutes).filter((m): m is number => m !== null)
  const sorted = [...list].sort((a, b) => a.endedAt - b.endedAt)
  const last = sorted.at(-1)
  let n = 0
  for (let i = sorted.length - 1; i >= 0 && last && sorted[i].outcome === last.outcome; i--) n++
  return {
    raids: list.length,
    out: out.length,
    died: died.length,
    outRate: list.length ? out.length / list.length : null,
    itemsOut: mean(out.map(itemCount)),
    itemsLost: mean(died.map(itemCount)),
    minutes: mean(mins),
    timed: mins.length,
    quests: list.reduce((s, e) => s + (e.quests?.length ?? 0), 0),
    streak: last ? { outcome: last.outcome, n } : null,
  }
}

export interface MapRow {
  readonly map: string
  readonly name: string
  readonly stats: ExpeditionStats
}

/** The numbers for each map raided, the most raided first (levels count under their map). */
export function byMap(list: readonly Expedition[]): MapRow[] {
  const maps = [...new Set(list.map((e) => e.map))]
  return maps
    .map((map) => ({ map, name: mapName(map), stats: expeditionStats(list.filter((e) => e.map === map)) }))
    .sort((a, b) => b.stats.raids - a.stats.raids || a.name.localeCompare(b.name))
}

export interface OutTrend {
  readonly last: { readonly out: number; readonly of: number }
  readonly before: { readonly out: number; readonly of: number } | null
}

/** Got out of the latest n raids, and of the n before them (null before there are 4 raids). */
export function outTrend(list: readonly Expedition[], n = 10): OutTrend | null {
  if (list.length < 4) return null
  const sorted = [...list].sort((a, b) => a.endedAt - b.endedAt)
  const last = sorted.slice(-n)
  const before = sorted.slice(-2 * n, -n)
  const count = (xs: readonly Expedition[]) => ({ out: xs.filter((e) => e.outcome === 'extracted').length, of: xs.length })
  return { last: count(last), before: before.length >= 3 ? count(before) : null }
}

// --- Where raids end -----------------------------------------------------------------------------

/** The named place a raid ended at or near: the place said, the nearest named place to where it ended, or the level. */
export function placeOf(e: Expedition, atlas: Atlas | null): string | null {
  if (e.place) return e.place
  if (e.level) return levelOf(e.level)?.name ?? null
  if (e.at?.space === 'atlas' && atlas) return nearestLocation(atlas, e.at)?.n ?? null
  return null
}

export interface Hotspot {
  readonly label: string
  readonly map: string
  /** Raids with this result that ended here, of those with this result on the map. */
  readonly n: number
  readonly of: number
}

/** The places raids with one result end near, most first, per map. */
export function hotspots(list: readonly Expedition[], outcome: Outcome, atlasFor: (map: string) => Atlas | null): Hotspot[] {
  const rows: Hotspot[] = []
  for (const map of new Set(list.map((e) => e.map))) {
    const these = list.filter((e) => e.map === map && e.outcome === outcome)
    const counts = new Map<string, number>()
    for (const e of these) {
      const p = placeOf(e, atlasFor(map))
      if (p) counts.set(p, (counts.get(p) ?? 0) + 1)
    }
    for (const [label, n] of counts) rows.push({ label, map, n, of: these.length })
  }
  return rows.sort((a, b) => b.n - a.n || b.n / b.of - a.n / a.of || a.label.localeCompare(b.label))
}

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`
const ends = (n: number, outcome: Outcome) => plural(n, outcome === 'died' ? 'death' : 'extraction')

/** "You die most near Basin Bridge Redoubt: 3 of your 5 deaths on Sombre Forest." Null with no place twice. */
export function hotspotLine(list: readonly Expedition[], outcome: Outcome, atlasFor: (map: string) => Atlas | null, map?: string): string | null {
  const top = hotspots(map ? list.filter((e) => e.map === map) : list, outcome, atlasFor)[0]
  if (!top || top.n < 2) return null
  return `You ${outcome === 'died' ? 'die' : 'get out'} most near ${top.label}: ${top.n} of your ${ends(top.of, outcome)} on ${mapName(top.map)}.`
}

// --- In words ------------------------------------------------------------------------------------

const pct = (x: number) => `${Math.round(x * 100)}%`
const num = (x: number) => (x >= 10 || Number.isInteger(x) ? String(Math.round(x)) : x.toFixed(1))

/** "just now", "12 min ago", "3 h ago", "yesterday", "4 days ago", or the date. */
export function agoText(ms: number, now: number): string {
  const m = Math.max(0, (now - ms) / 60_000)
  if (m < 2) return 'just now'
  if (m < 60) return `${Math.round(m)} min ago`
  if (m < 24 * 60) return `${Math.round(m / 60)} h ago`
  const d = Math.floor(m / (24 * 60))
  if (d < 2) return 'yesterday'
  if (d < 14) return `${d} days ago`
  return new Date(ms).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })
}

/** "Died on Sombre Forest near Basin Bridge Redoubt, 2 h ago: 7 items lost; 21 min." */
export function expeditionLine(e: Expedition, atlas: Atlas | null, now: number): string {
  const place = placeOf(e, atlas)
  const near = place && !(e.level && place === levelOf(e.level)?.name) ? ` near ${place}` : ''
  const n = itemCount(e)
  const what = e.outcome === 'extracted' ? (n ? `${plural(n, 'item')} brought out` : 'nothing noted in the haul') : n ? `${plural(n, 'item')} lost` : 'nothing noted in the haul'
  const quests = e.quests?.length ? `; ticked ${questNames(e).join(', ')}` : ''
  const mins = raidMinutes(e)
  return `${e.outcome === 'extracted' ? 'Got out' : 'Died'} on ${whereName(e)}${near}, ${agoText(e.endedAt, now)}: ${what}${quests}${mins !== null ? `; ${Math.round(mins)} min` : ''}.`
}

/** The log in a few sentences: raids, got out of, items, the trend and the run. */
export function statsLine(list: readonly Expedition[]): string {
  if (!list.length) return 'No expeditions logged yet. Say "I extracted" or "I died" when a raid ends (or press Got out or Died on the Map tab) and each one goes in your log.'
  const s = expeditionStats(list)
  const parts = [`${plural(s.raids, 'expedition')} logged: out alive from ${s.out} (${pct(s.outRate ?? 0)}).`]
  const items: string[] = []
  if (s.itemsOut !== null) items.push(`${num(s.itemsOut)} items brought out per raid you got out of`)
  if (s.itemsLost !== null) items.push(`${num(s.itemsLost)} lost per death`)
  if (items.length) parts.push(`${items.join('; ')}.`)
  if (s.minutes !== null && s.minutes >= 1) parts.push(`Raids with the timer on last ${Math.round(s.minutes)} min on average.`)
  const t = outTrend(list)
  if (t) parts.push(`Out of ${t.last.out} of your last ${t.last.of}${t.before ? `; ${t.before.out} of the ${t.before.of} before` : ''}.`)
  if (s.streak && s.streak.n >= 3) parts.push(s.streak.outcome === 'extracted' ? `${s.streak.n} out alive in a row.` : `${s.streak.n} deaths in a row: a slower, quieter raid can break that.`)
  return parts.join(' ')
}

/** The map rows in a sentence: "Sombre Forest: out of 4 of 6 (67%). Sarlat Farm: out of 1 of 3 (33%)." */
export function mapsLine(list: readonly Expedition[]): string {
  return byMap(list)
    .map((r) => `${r.name}: out of ${r.stats.out} of ${r.stats.raids} (${pct(r.stats.outRate ?? 0)})`)
    .join('. ')
}

// --- Asked out loud ------------------------------------------------------------------------------

const STATS_Q =
  /\b(?:how (?:am i|are we) doing|my (?:stats|record|expeditions?|raid (?:log|history|stats|record))|(?:expedition|raid) (?:log|history|stats|record)|extract(?:ion)? rate|survival rate|how (?:often|many times) (?:do|did|have) (?:i|we) (?:get|got|gotten|made it|make it) out|how (?:often|many times) (?:do|did|have) (?:i|we) (?:die|died|extract|extracted|survive|survived))\b/
const WHERE_DIE_Q = /\bwhere (?:do|have) (?:i|we) (?:usually |mostly |keep |most often )?(?:die|died|get killed|been killed|dying)\b|\b(?:die|died|deaths?|dying) (?:the )?most\b/
const LAST_DEATH_Q = /^where did (?:i|we) (?:die|get killed)(?: last(?: time)?| in (?:my|the) last (?:raid|expedition))?$/
const WHERE_OUT_Q = /\bwhere (?:do|did|have) (?:i|we) (?:usually |mostly |most often )?(?:extract|extracted|get out|got out)\b/
const LAST_Q = /^(?:how (?:did|was) )?(?:my |the )?(?:last|previous) (?:raid|expedition)(?: go)?$|\bhow (?:did|was) (?:my|the) (?:last|previous) (?:raid|expedition)\b/

/** "How am I doing?", "where do I die most?", "how did my last raid go?": the answer from the log, or null for anything else. */
export function expeditionReply(question: string, list: readonly Expedition[], atlasFor: (map: string) => Atlas | null, now: number, map?: string): { text: string } | null {
  const q = question
    .trim()
    .toLowerCase()
    .replace(/^(?:coach|hey coach|ok coach)[,\s]+/, '')
    .replace(/[’]/g, "'")
    .replace(/[.!?]+$/, '')
  if (LAST_Q.test(q)) {
    const last = [...list].sort((a, b) => a.endedAt - b.endedAt).at(-1)
    return { text: last ? expeditionLine(last, atlasFor(last.map), now) : statsLine(list) }
  }
  if (LAST_DEATH_Q.test(q)) {
    const last = [...list].filter((e) => e.outcome === 'died').sort((a, b) => a.endedAt - b.endedAt).at(-1)
    if (!last) return { text: 'No deaths in your log yet.' }
    const line = expeditionLine(last, atlasFor(last.map), now)
    return { text: placeOf(last, atlasFor(last.map)) ? line : `${line} Where is not in the log: mark it on the Map tab.` }
  }
  if (WHERE_DIE_Q.test(q) || WHERE_OUT_Q.test(q)) {
    const outcome: Outcome = WHERE_DIE_Q.test(q) ? 'died' : 'extracted'
    const these = list.filter((e) => e.outcome === outcome)
    if (!these.length) return { text: outcome === 'died' ? 'No deaths in your log yet.' : 'No extractions in your log yet.' }
    const line = hotspotLine(list, outcome, atlasFor, map && list.some((e) => e.map === map && e.outcome === outcome) ? map : undefined) ?? hotspotLine(list, outcome, atlasFor)
    if (line) return { text: line }
    const placed = these.filter((e) => placeOf(e, atlasFor(e.map))).length
    return {
      text: placed
        ? `No place comes up twice yet in your ${ends(these.length, outcome)}: they are spread out.`
        : `Your log has ${ends(these.length, outcome)} but not where. Say "I died at the mill", or mark the spot on the Map tab after a raid.`,
    }
  }
  if (STATS_Q.test(q)) {
    const rows = byMap(list)
    return { text: rows.length > 1 ? `${statsLine(list)} ${mapsLine(list)}.` : statsLine(list) }
  }
  return null
}

// --- Said when a raid ends -----------------------------------------------------------------------

/** The named place in what was said ("at basin bridge redoubt", "by the mill"), on the map's atlas. */
export function placeSaid(words: string, atlas: Atlas | null): { readonly place: string; readonly x: number; readonly y: number } | null {
  if (!atlas || !words.trim()) return null
  const s = locationNamed(atlas, ` ${words.toLowerCase()} `)
  return s ? { place: s.n, x: s.x, y: s.y } : null
}

/** What was said after "I died" worth keeping as a note: not when it only names the place. */
export function noteFromWords(words: string, place: string | null): string | undefined {
  let rest = ` ${words.toLowerCase()} `
  if (place) for (const w of place.toLowerCase().split(/\s+/)) rest = rest.replace(new RegExp(`\\b${w.replace(/[^a-z0-9']/g, '')}\\b`, 'g'), ' ')
  rest = rest.replace(/\b(?:at|near|by|in|inside|outside|on|behind|under|the|of|s)\b/g, ' ').replace(/[^a-z0-9]+/g, ' ').trim()
  return rest.length >= 3 ? cleanNote(words) : undefined
}
