// HUNGER, from your own raid records: a briefing for the map you picked (its bosses and how to beat them, where you
// die most there, the places you get out from most), a review of where your deaths bunch up (and what killed you
// there), the money side (what you bring out, lose, and earn per hour, by map and way out), and the week in
// numbers against the week before. Every number is from the raids logged on this computer.

import { nearestLocation, type Atlas } from './atlas.ts'
import { moneyText } from './catalogue.ts'
import { ENEMIES } from './data.ts'
import { hotspots, mapName, raidMinutes, type Expedition } from './expeditions.ts'
import { gunStats, killStats } from './raidStats.ts'
import type { Pt } from './routes.ts'

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`
const pct = (a: number, b: number) => (b ? Math.round((a / b) * 100) : 0)

// --- Map briefing ------------------------------------------------------------------------------------

export interface BossBrief {
  readonly name: string
  readonly near: string | null
  /** How to beat it, from the researched bestiary (null when not known). */
  readonly tip: string | null
}

export interface MapBriefing {
  readonly map: string
  readonly name: string
  readonly bosses: readonly BossBrief[]
  /** Where you die most on this map ("Pale Quarry", 3 of 5 deaths). */
  readonly dieNear: readonly { readonly place: string; readonly n: number; readonly of: number }[]
  /** Where your raids that got out ended most (the way out you use). */
  readonly outNear: readonly { readonly place: string; readonly n: number; readonly of: number }[]
  readonly raids: number
  readonly out: number
  /** What killed you on this map, most first. */
  readonly killers: readonly { readonly killer: string; readonly n: number }[]
}

const bossName = (n: string) => n.replace(/\s*\(.*\)$/, '').trim()

/** One card for the map you picked. */
export function mapBriefing(map: string, atlas: Atlas | null, list: readonly Expedition[]): MapBriefing {
  const here = list.filter((e) => e.map === map)
  const seen = new Map<string, BossBrief>()
  for (const s of atlas?.spots ?? []) {
    if (s.c !== 'boss' || s.u) continue
    const name = bossName(s.n)
    if (seen.has(name)) continue
    const known = ENEMIES.find((x) => x.name.toLowerCase() === name.toLowerCase())
    seen.set(name, { name, near: atlas ? (nearestLocation(atlas, s)?.n ?? null) : null, tip: known?.weakness ?? null })
  }
  const atlasFor = (m: string) => (m === map ? atlas : null)
  const at = (o: 'died' | 'extracted') =>
    hotspots(here, o, atlasFor)
      .slice(0, 3)
      .map((h) => ({ place: h.label, n: h.n, of: h.of }))
  const k = new Map<string, number>()
  for (const e of here) if (e.outcome === 'died' && e.killedBy) k.set(e.killedBy, (k.get(e.killedBy) ?? 0) + 1)
  return {
    map,
    name: mapName(map),
    bosses: [...seen.values()].slice(0, 6),
    dieNear: at('died'),
    outNear: at('extracted'),
    raids: here.length,
    out: here.filter((e) => e.outcome === 'extracted').length,
    killers: [...k].map(([killer, n]) => ({ killer, n })).sort((a, b) => b.n - a.n),
  }
}

/** The briefing in a few sentences (for the Companion). */
export function briefingText(b: MapBriefing): string {
  const parts = [`${b.name}: ${b.raids ? `you got out of ${b.out} of ${plural(b.raids, 'raid')} here.` : 'no raids logged here yet.'}`]
  if (b.bosses.length) parts.push(`Bosses: ${b.bosses.map((x) => `${x.name}${x.near ? ` (near ${x.near})` : ''}${x.tip ? `, ${x.tip.replace(/\.$/, '')}` : ''}`).join('; ')}.`)
  if (b.dieNear[0] && b.dieNear[0].n >= 2) parts.push(`You die most near ${b.dieNear[0].place} (${b.dieNear[0].n} of ${b.dieNear[0].of}).`)
  if (b.killers[0]) parts.push(`Most deaths here: ${b.killers[0].killer} (${b.killers[0].n}).`)
  if (b.outNear[0]) parts.push(`You get out most near ${b.outNear[0].place}.`)
  return parts.join(' ')
}

// --- Death review --------------------------------------------------------------------------------

export interface DeathReview {
  readonly map: string
  /** The deaths looked at (the latest on this map with a place), and how many of them bunch up. */
  readonly looked: number
  readonly bunched: number
  readonly within: number
  /** The middle of the bunch (atlas fractions), and the named place nearest it. */
  readonly at: Pt
  readonly place: string | null
  /** What killed you in the bunch, most first. */
  readonly killers: readonly { readonly killer: string; readonly n: number }[]
  /** Where those raids were before the death (from the places you were put on the map), for a way round. */
  readonly from: Pt | null
  readonly text: string
}

/**
 * Where your latest deaths on a map bunch up: of the last `last` with a place, the most within `within` metres of
 * one another. Null with fewer than 2 in one place.
 */
export function deathReview(map: string, atlas: Atlas, list: readonly Expedition[], toAtlas: (e: Expedition, p: NonNullable<Expedition['at']>) => Pt | null, opts: { last?: number; within?: number } = {}): DeathReview | null {
  const last = opts.last ?? 5
  const within = opts.within ?? 100
  const deaths = list
    .filter((e) => e.map === map && e.outcome === 'died' && e.at && !e.level)
    .sort((a, b) => b.endedAt - a.endedAt)
    .slice(0, last)
    .map((e) => ({ e, p: toAtlas(e, e.at!) }))
    .filter((d): d is { e: Expedition; p: Pt } => !!d.p)
  if (deaths.length < 2) return null
  const m = (a: Pt, b: Pt) => Math.hypot(a.x - b.x, a.y - b.y) * atlas.widthM
  let best: typeof deaths = []
  for (const d of deaths) {
    const near = deaths.filter((o) => m(o.p, d.p) <= within)
    if (near.length > best.length) best = near
  }
  if (best.length < 2) return null
  const at = { x: best.reduce((s, d) => s + d.p.x, 0) / best.length, y: best.reduce((s, d) => s + d.p.y, 0) / best.length }
  const place = nearestLocation(atlas, at)?.n ?? null
  const k = new Map<string, number>()
  for (const d of best) if (d.e.killedBy) k.set(d.e.killedBy, (k.get(d.e.killedBy) ?? 0) + 1)
  const killers = [...k].map(([killer, n]) => ({ killer, n })).sort((a, b) => b.n - a.n)
  // Where those raids came from: the first place you were put on the map in them (when it is not the death itself).
  const starts = best
    .map((d) => (d.e.path?.[0] ? toAtlas(d.e, d.e.path[0]) : null))
    .filter((p): p is Pt => !!p && m(p, at) > within)
  const from = starts.length ? { x: starts.reduce((s, p) => s + p.x, 0) / starts.length, y: starts.reduce((s, p) => s + p.y, 0) / starts.length } : null
  const why = killers.length ? (killers[0].n === best.length ? `, all to ${killers[0].killer.toLowerCase() === 'players' ? 'players' : killers[0].killer}` : `, ${killers.map((x) => `${x.n} to ${x.killer.toLowerCase() === 'players' ? 'players' : x.killer}`).join(', ')}`) : ''
  const text = `${best.length} of your last ${deaths.length} deaths on ${mapName(map)} were within ${within} m of ${place ?? 'one spot'}${why}.`
  return { map, looked: deaths.length, bunched: best.length, within, at, place, killers, from, text }
}

// --- Money ---------------------------------------------------------------------------------------

export interface MoneyRow {
  readonly key: string
  readonly raids: number
  /** Copper brought out (raids got out of) and lost (deaths). */
  readonly earned: number
  readonly lost: number
  /** Brought out per raid, and per hour of timed raids (null without a timer). */
  readonly perRaid: number
  readonly perHour: number | null
}

export interface Money {
  readonly earned: number
  readonly lost: number
  readonly perHour: number | null
  readonly byMap: readonly MoneyRow[]
  /** Raids got out of, by where they ended (the way out you took), best per raid first. */
  readonly byWayOut: readonly (MoneyRow & { readonly map: string })[]
  /** Your stash's worth after each raid, oldest first (raids logged with it). */
  readonly stash: readonly { readonly at: number; readonly worth: number }[]
  readonly priced: number
}

function moneyRows(list: readonly Expedition[], keyOf: (e: Expedition) => string | null): MoneyRow[] {
  const rows = new Map<string, { raids: number; earned: number; lost: number; min: number; timedEarned: number }>()
  for (const e of list) {
    const key = keyOf(e)
    if (!key) continue
    const r = rows.get(key) ?? { raids: 0, earned: 0, lost: 0, min: 0, timedEarned: 0 }
    const w = e.worth ?? 0
    const mins = raidMinutes(e)
    r.raids++
    if (e.outcome === 'extracted') r.earned += w
    else r.lost += w
    if (mins !== null && mins > 0) {
      r.min += mins
      if (e.outcome === 'extracted') r.timedEarned += w
    }
    rows.set(key, r)
  }
  return [...rows].map(([key, r]) => ({ key, raids: r.raids, earned: r.earned, lost: r.lost, perRaid: r.raids ? r.earned / r.raids : 0, perHour: r.min >= 1 ? (r.timedEarned / r.min) * 60 : null }))
}

/** What your raids bring in: in all, per hour, by map and by way out, and your stash's worth over time. */
export function moneyStats(list: readonly Expedition[]): Money {
  const priced = list.filter((e) => e.worth !== undefined || e.stashWorth !== undefined).length
  const all = moneyRows(list, () => 'all')[0]
  return {
    earned: all?.earned ?? 0,
    lost: all?.lost ?? 0,
    perHour: all?.perHour ?? null,
    byMap: moneyRows(list, (e) => e.map).sort((a, b) => b.perRaid - a.perRaid),
    byWayOut: moneyRows(
      list.filter((e) => e.outcome === 'extracted'),
      (e) => (e.place ? `${e.map}|${e.place}` : null),
    )
      .map((r) => ({ ...r, map: r.key.split('|')[0], key: r.key.split('|')[1] }))
      .filter((r) => r.raids >= 2)
      .sort((a, b) => b.perRaid - a.perRaid),
    stash: list
      .filter((e) => typeof e.stashWorth === 'number')
      .sort((a, b) => a.endedAt - b.endedAt)
      .map((e) => ({ at: e.endedAt, worth: e.stashWorth! })),
    priced,
  }
}

export function moneyLine(m: Money): string {
  if (!m.priced) return 'No raid values logged yet: they are kept from your next raid on.'
  const best = m.byMap.find((r) => r.raids >= 2)
  return [
    `Brought out about ${moneyText_(m.earned)}, lost about ${moneyText_(m.lost)}.`,
    m.perHour !== null ? `About ${moneyText_(m.perHour)} an hour of raiding.` : '',
    best ? `Best map: ${mapName(best.key)}, about ${moneyText_(best.perRaid)} a raid.` : '',
    m.byWayOut[0] ? `Best way out: near ${m.byWayOut[0].key} on ${mapName(m.byWayOut[0].map)}.` : '',
    'Values are rough catalogue guides.',
  ]
    .filter(Boolean)
    .join(' ')
}
const moneyText_ = (c: number) => moneyText(Math.round(c))

// --- The week ------------------------------------------------------------------------------------

export interface WeekNumbers {
  readonly raids: number
  readonly out: number
  readonly earned: number
  /** Player kills per raid, for each of you (raids with kills told). */
  readonly kills: readonly { readonly who: string; readonly perRaid: number; readonly kills: number }[]
}

export interface WeekSummary {
  readonly week: WeekNumbers
  readonly before: WeekNumbers
  readonly bestGun: string | null
  readonly bestMap: string | null
  /** Better, worse or about the same as the week before (got-out rate, then money); null with too few raids. */
  readonly trend: 'better' | 'worse' | 'same' | null
  readonly text: string
}

const WEEK = 7 * 24 * 3600_000

function numbers(list: readonly Expedition[]): WeekNumbers {
  return {
    raids: list.length,
    out: list.filter((e) => e.outcome === 'extracted').length,
    earned: list.reduce((s, e) => s + (e.outcome === 'extracted' ? (e.worth ?? 0) : 0), 0),
    kills: killStats(list).map((k) => ({ who: k.who, perRaid: k.perRaid, kills: k.kills })),
  }
}

/** The last 7 days against the 7 before: raids, got-out rate, kills per raid, best gun and map, money. */
export function weekSummary(list: readonly Expedition[], now: number): WeekSummary {
  const week = list.filter((e) => e.endedAt > now - WEEK && e.endedAt <= now)
  const before = list.filter((e) => e.endedAt > now - 2 * WEEK && e.endedAt <= now - WEEK)
  const w = numbers(week)
  const b = numbers(before)
  const guns = gunStats(week).filter((g) => g.raids >= 2)
  const bestGun = guns.length ? [...guns].sort((x, y) => y.outRate - x.outRate || y.raids - x.raids)[0].gun : null
  const maps = new Map<string, { n: number; out: number }>()
  for (const e of week) {
    const r = maps.get(e.map) ?? { n: 0, out: 0 }
    maps.set(e.map, { n: r.n + 1, out: r.out + (e.outcome === 'extracted' ? 1 : 0) })
  }
  const bestMapRow = [...maps].filter(([, r]) => r.n >= 2).sort((x, y) => y[1].out / y[1].n - x[1].out / x[1].n || y[1].n - x[1].n)[0]
  const bestMap = bestMapRow ? bestMapRow[0] : null
  let trend: WeekSummary['trend'] = null
  if (w.raids >= 3 && b.raids >= 3) {
    const d = w.out / w.raids - b.out / b.raids
    trend = d >= 0.1 ? 'better' : d <= -0.1 ? 'worse' : w.earned > b.earned * 1.2 ? 'better' : w.earned < b.earned * 0.8 ? 'worse' : 'same'
  }
  const text = !w.raids
    ? 'No raids logged in the last 7 days.'
    : [
        `This week: ${plural(w.raids, 'raid')}, out of ${w.out} (${pct(w.out, w.raids)}%)${b.raids ? `; the week before, ${b.out} of ${b.raids} (${pct(b.out, b.raids)}%)` : ''}.`,
        w.kills.length ? `Kills per raid: ${w.kills.map((k) => `${k.who === 'You' ? 'you' : k.who} ${k.perRaid.toFixed(1)}`).join(', ')}.` : '',
        bestGun ? `Best gun: ${bestGun}.` : '',
        bestMap ? `Best map: ${mapName(bestMap)}.` : '',
        w.earned ? `Brought out about ${moneyText(Math.round(w.earned))}.` : '',
        trend === 'better' ? 'Better than the week before.' : trend === 'worse' ? 'A harder week than the one before.' : trend === 'same' ? 'About the same as the week before.' : '',
      ]
        .filter(Boolean)
        .join(' ')
  return { week: w, before: b, bestGun, bestMap, trend, text }
}
