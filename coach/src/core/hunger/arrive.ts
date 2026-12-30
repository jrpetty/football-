// HUNGER: what is worth knowing as you come to a place, and when it is time to leave. From your own spot, the quests
// you are on, your own raid records and the map's fixed data: where a boss can be, never what is there now, and
// nothing about where other players are.

import { atlasMetres, bearing, nearestLocation, roundM, type Atlas, type AtlasSpot } from './atlas.ts'
import { moneyText } from './catalogue.ts'
import { ENEMIES } from './data.ts'
import type { Expedition } from './expeditionBook.ts'
import { myQuests, questSpotsFor, type StashBook } from './quests.ts'
import { extractPlan, minText, type Danger, type Pt } from './routes.ts'

/** Round a place: its quest spots, bosses and your deaths count as "here" within this. */
export const ARRIVE_M = 110
/** You are at a named place when it is this near. */
export const AT_PLACE_M = 70

const list = (xs: readonly string[]) => (xs.length <= 1 ? (xs[0] ?? '') : `${xs.slice(0, -1).join(', ')} and ${xs.at(-1)}`)

/** The named place you are at, or null out in the open. */
export function placeAt(atlas: Atlas, p: Pt): AtlasSpot | null {
  const near = nearestLocation(atlas, p)
  return near && atlasMetres(atlas, near, p) <= AT_PLACE_M ? near : null
}

export interface PlaceNote {
  readonly place: string
  readonly text: string
  /** Quests of yours with a spot here. */
  readonly quests: readonly string[]
  readonly deaths: number
  readonly bosses: readonly string[]
}

/** "Pale Quarry. Bait the Bloat is here. Pitchskin can be here: weak to fire. You died near here twice." Null with nothing to say. */
export function placeNote(atlas: Atlas, at: AtlasSpot, book: StashBook, raids: readonly Expedition[]): PlaceNote | null {
  const near = (p: Pt) => atlasMetres(atlas, at, p) <= ARRIVE_M
  const quests = [...new Set(questSpotsFor(atlas, book, myQuests(book)).filter((s) => near(s.spot)).map((s) => s.quest))]
  const bosses = [...new Set(atlas.spots.filter((s) => s.c === 'boss' && !s.u && near(s)).map((s) => s.n.replace(/\s*\(.*\)$/, '').trim()))]
  const deaths = raids.filter((e) => e.outcome === 'died' && e.map === atlas.map && !e.level && (e.place === at.n || (e.at?.space === 'atlas' && near(e.at)))).length
  const parts: string[] = []
  if (quests.length) parts.push(`${list(quests.slice(0, 2))}${quests.length > 2 ? ` and ${quests.length - 2} more` : ''}: your quest${quests.length === 1 ? ' is' : 's are'} here.`)
  if (bosses.length) {
    const tip = ENEMIES.find((x) => x.name.toLowerCase() === bosses[0].toLowerCase())?.weakness
    parts.push(`${list(bosses.slice(0, 2))} can be here${tip && bosses.length === 1 ? `: ${tip.replace(/\.$/, '').slice(0, 90)}` : ''}.`)
  }
  if (deaths >= 2) parts.push(`You have died near here ${deaths === 2 ? 'twice' : `${deaths} times`}.`)
  return parts.length ? { place: at.n, text: `${at.n}. ${parts.join(' ')}`, quests, deaths, bosses } : null
}

export interface LeaveNote {
  readonly level: 'soon' | 'now'
  readonly text: string
  readonly minutes: number
}

/** The countdown in the zone and a little for the unexpected, on top of the run (minutes). */
const AT_BALLOON_MIN = 0.6
const SPARE_MIN = 3

/** Whether it is time to leave: the run to a balloon from where you are against the raid time left. Null while there is plenty. */
export function leaveNote(atlas: Atlas, me: Pt, left: number, active: readonly string[], dangers: readonly Danger[] = []): LeaveNote | null {
  if (left <= 0 || left > 40) return null
  const p = extractPlan(atlas, me, dangers, 'fastest', active).pick
  if (!p) return null
  const need = p.path.minutes + AT_BALLOON_MIN
  const level = left - need < 1 ? 'now' : left - need < SPARE_MIN ? 'soon' : null
  if (!level) return null
  const where = `${p.label}, ${roundM(p.path.metres)} metres ${bearing(me, p.spot)}`
  const run = minText(p.path.minutes)
  return {
    level,
    minutes: p.path.minutes,
    text: level === 'now' ? `Leave now. ${where}: ${run} of running, and about ${Math.max(1, Math.floor(left))} min left.` : `Time to head out. ${where}: ${run} of running, and about ${Math.floor(left)} min left.${active.length ? '' : ' Check on your map that it is up.'}`,
  }
}

/** Once this raid's haul is worth clearly more than you usually bring out: say so. Null with too few raids to compare. */
export function haulNote(copper: number, raids: readonly Expedition[]): string | null {
  const out = raids.filter((e) => e.outcome === 'extracted' && (e.worth ?? 0) > 0).slice(-15).map((e) => e.worth!)
  if (out.length < 3 || copper <= 0) return null
  const usual = out.reduce((s, x) => s + x, 0) / out.length
  if (copper < usual * 1.5) return null
  return `You are carrying about ${moneyText(Math.round(copper))}. You usually bring out about ${moneyText(Math.round(usual))}, so getting out with this is a good raid.`
}
