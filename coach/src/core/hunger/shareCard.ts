// The share card: tonight's session in numbers, to post to the squad. Built only from the player's own expedition
// log (what they told the coach and what they brought out). No positions, no names of other players beyond the
// squadmates the player typed in themselves.

import { moneyText } from './catalogue.ts'
import type { Expedition } from './expeditionBook.ts'

const HOUR = 3_600_000
/** A session: raids with no gap over this between them, the latest of which ended within the last day. */
const GAP = 3 * HOUR
const RECENT = 24 * HOUR

export interface SessionCard {
  readonly raids: number
  readonly out: number
  readonly died: number
  /** Kills by who, most first ("You" first on a tie). */
  readonly kills: readonly { readonly who: string; readonly n: number }[]
  readonly totalKills: number
  /** Value brought out, in copper, and the same as text. */
  readonly worth: number
  readonly worthText: string
  /** The best single haul brought out. */
  readonly best: { readonly worth: number; readonly text: string; readonly map: string } | null
  readonly maps: readonly { readonly map: string; readonly n: number; readonly out: number }[]
  readonly challenges: readonly { readonly title: string; readonly done: boolean | null; readonly score: number | null; readonly game: boolean }[]
  readonly quests: number
  /** Raid by raid, oldest first: true when out alive. */
  readonly run: readonly boolean[]
  readonly from: number
  readonly to: number
  /** Minutes in raids, where a raid clock was running. */
  readonly minutes: number
  /** The longest run of raids in a row that you got out of. */
  readonly streak: number
  /** Challenges beaten, of those scored. */
  readonly beaten: number
  readonly headline: string
}

/** The raids of the latest session (newest raid within a day of now; no gap over three hours). Oldest first. */
export function sessionRaids(list: readonly Expedition[], now: number): Expedition[] {
  const sorted = [...list].filter((e) => e.endedAt <= now).sort((a, b) => b.endedAt - a.endedAt)
  if (!sorted.length || now - sorted[0]!.endedAt > RECENT) return []
  const out = [sorted[0]!]
  for (const e of sorted.slice(1)) {
    if (out[out.length - 1]!.endedAt - e.endedAt > GAP) break
    out.push(e)
  }
  return out.reverse()
}

function mapTitle(id: string): string {
  return id.replace(/-/g, ' ').replace(/\b\w/g, (c) => c.toUpperCase())
}

function headline(c: { raids: number; out: number; totalKills: number; worth: number; beaten: number }): string {
  if (!c.raids) return 'No raids yet'
  if (c.out === c.raids && c.raids >= 3) return 'Clean sweep'
  if (c.out === 0 && c.raids >= 3) return 'Rough night'
  if (c.beaten >= 2) return 'Challenge night'
  if (c.totalKills >= c.raids * 2 && c.totalKills >= 4) return 'Hunting party'
  if (c.worth >= 50_000) return 'Payday'
  if (c.out * 2 >= c.raids) return 'Good session'
  return 'Hard-earned'
}

export function sessionCard(list: readonly Expedition[], now: number): SessionCard | null {
  const raids = sessionRaids(list, now)
  if (!raids.length) return null
  const kills = new Map<string, number>()
  let worth = 0
  let best: SessionCard['best'] = null
  let quests = 0
  let minutes = 0
  const maps = new Map<string, { n: number; out: number }>()
  const challenges: SessionCard['challenges'][number][] = []
  for (const e of raids) {
    const out = e.outcome === 'extracted'
    for (const [who, n] of Object.entries(e.kills ?? {})) kills.set(who, (kills.get(who) ?? 0) + n)
    if (out && e.worth) {
      worth += e.worth
      if (!best || e.worth > best.worth) best = { worth: e.worth, text: moneyText(e.worth), map: mapTitle(e.map) }
    }
    quests += e.quests?.length ?? 0
    if (e.startedAt && e.endedAt > e.startedAt) minutes += Math.min(90, Math.round((e.endedAt - e.startedAt) / 60_000))
    const m = maps.get(e.map) ?? { n: 0, out: 0 }
    maps.set(e.map, { n: m.n + 1, out: m.out + (out ? 1 : 0) })
    if (e.challenge) challenges.push({ title: e.challenge.title, done: e.challenge.done ?? null, score: e.challenge.score ?? null, game: e.challenge.game === true })
  }
  const killRows = [...kills].map(([who, n]) => ({ who, n })).filter((k) => k.n > 0).sort((a, b) => b.n - a.n || (a.who === 'You' ? -1 : b.who === 'You' ? 1 : a.who.localeCompare(b.who)))
  const totalKills = killRows.reduce((a, k) => a + k.n, 0)
  const out = raids.filter((e) => e.outcome === 'extracted').length
  let streak = 0
  let run = 0
  for (const e of raids) {
    run = e.outcome === 'extracted' ? run + 1 : 0
    streak = Math.max(streak, run)
  }
  return {
    raids: raids.length,
    out,
    died: raids.length - out,
    kills: killRows,
    totalKills,
    worth,
    worthText: worth ? moneyText(worth) : 'nothing',
    best,
    maps: [...maps].map(([map, r]) => ({ map: mapTitle(map), ...r })).sort((a, b) => b.n - a.n),
    challenges,
    quests,
    run: raids.map((e) => e.outcome === 'extracted'),
    from: raids[0]!.startedAt ?? raids[0]!.endedAt,
    to: raids[raids.length - 1]!.endedAt,
    minutes,
    streak,
    beaten: challenges.filter((c) => c.done).length,
    headline: headline({ raids: raids.length, out, totalKills, worth, beaten: challenges.filter((c) => c.done).length }),
  }
}

/** The card as a few lines of text (for a chat that takes no pictures, and for the voice). */
export function sessionCardText(c: SessionCard, who = ''): string {
  return [
    `HUNGER session${who ? `, ${who}` : ''}: ${c.headline}.`,
    `${c.raids} raid${c.raids === 1 ? '' : 's'}, out of ${c.out}${c.streak >= 3 ? ` (${c.streak} in a row)` : ''}.`,
    c.totalKills ? `Kills: ${c.kills.map((k) => `${k.who} ${k.n}`).join(', ')}.` : '',
    c.worth ? `Brought out ${c.worthText}.` : '',
    c.quests ? `${c.quests} quest${c.quests === 1 ? '' : 's'} ticked.` : '',
    c.challenges.length ? `Challenges: ${c.challenges.map((x) => `${x.title} (${x.done === null ? 'not scored' : x.done ? 'beaten' : 'not beaten'}${x.score !== null ? `, ${x.score}` : ''})`).join(', ')}.` : '',
  ]
    .filter(Boolean)
    .join(' ')
}
