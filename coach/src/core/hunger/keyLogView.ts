// HUNGER: the player's key log, summed up and spoken: the totals for a map, the best spots, the sentence
// for the Companion, and the words that log a find ("found a gold key"). The log itself is keyLog.ts.

import { nearestLocation, nearWords, regionIn, type Atlas } from './atlas.ts'
import { catalogueItem } from './catalogue.ts'
import { findsOf, rateWords, type KeyLog } from './keyLog.ts'

export interface KeyStats {
  readonly checks: number
  readonly finds: number
  /** Keys found, most first. */
  readonly byKey: readonly (readonly [string, number])[]
  /** Spots with at least one check: the best hit rate first (three checks or more before a rate counts). */
  readonly spots: readonly { readonly id: string; readonly x: number; readonly y: number; readonly checks: number; readonly finds: number; readonly place: string | null; /** "About 130 m south-east of Deadcliff Camp": tells neighbouring spots apart. */ readonly where: string }[]
}

const capital = (t: string) => t.charAt(0).toUpperCase() + t.slice(1)
const at = (id: string) => {
  const [x, y] = id.slice(2).split(',').map(Number)
  return { x, y }
}

/** The log for one map, summed up. */
export function keyStats(log: KeyLog | null | undefined, atlas: Atlas): KeyStats {
  const spots = Object.entries(log?.maps[atlas.map] ?? {}).map(([id, s]) => {
    const p = at(id)
    return { id, ...p, checks: s.checks, finds: findsOf(s), place: nearestLocation(atlas, p)?.n ?? null, where: capital(nearWords(atlas, p) ?? `in ${regionIn(atlas, p)}`), by: s.finds }
  })
  const byKey = new Map<string, number>()
  for (const s of spots) for (const [k, n] of Object.entries(s.by)) byKey.set(k, (byKey.get(k) ?? 0) + n)
  const rate = (s: { checks: number; finds: number }) => (s.checks >= 3 ? s.finds / s.checks : -1)
  return {
    checks: spots.reduce((a, s) => a + s.checks, 0),
    finds: spots.reduce((a, s) => a + s.finds, 0),
    byKey: [...byKey].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0])),
    spots: spots.map(({ by: _by, ...s }) => s).sort((a, b) => rate(b) - rate(a) || b.finds - a.finds || b.checks - a.checks),
  }
}

/** The map's log in a sentence or two; null with nothing logged. */
export function keyLogLine(atlas: Atlas, stats: KeyStats): string | null {
  if (!stats.checks) return null
  const best = stats.spots.find((s) => s.checks >= 3 && s.finds > 0)
  const keys = stats.byKey.slice(0, 4).map(([k, n]) => `${k} ${n}`).join(', ')
  return `Your key log on ${atlas.name}: ${rateWords(stats.checks, stats.finds)} over ${stats.spots.length} ${stats.spots.length === 1 ? 'spot' : 'spots'}.${best ? ` Your best spot${best.place ? ` is by ${best.place}` : ''}: ${rateWords(best.checks, best.finds)}.` : ''}${keys ? ` Found: ${keys}.` : ''}`
}

/**
 * "Found a gold key", "got the bishop's crypt key here", "picked up a key at the undercroft": a key the player
 * says a spot gave them. The key's name as the catalogue has it (null: not named), and a place when one was said.
 * Questions ("where can I find a gold key") and other finds ("found some flour") are not this.
 */
export function keyFoundSaid(question: string): { readonly key: string | null; readonly where: string | null } | null {
  const q = question.toLowerCase().replace(/[.!?]+$/, '').replace(/\s+/g, ' ').trim()
  const m = q.match(/^(?:i |we )?(?:'ve |have )?(?:just )?(?:found|got|picked up|looted|grabbed|took) (?:a |an |the |another |one )?(.*?\bkey)(?: (?:here|there|(?:at|in|by|near|from|inside|under) (?:the )?(.+)))?$/)
  if (!m) return null
  const said = m[1].trim()
  const where = m[2]?.trim() || null
  if (said === 'key') return { key: null, where }
  const item = catalogueItem(said)
  return item && /key$/i.test(item.name) ? { key: item.name, where } : null
}
