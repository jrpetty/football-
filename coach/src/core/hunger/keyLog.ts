// HUNGER: the player's own key log. Each time they tick a key spot it counts as a check; each time they say
// (or tap) that it gave a key it counts as a find. Over raids that is their own hit rate per spot ("3 keys in
// 12 checks"), next to the loot table's share. It is their own record of their own raids: nothing is read
// from the game, and it says nothing about other players. Kept with the raid records (Remember my games).
// No imports, so the main process can check a saved log without loading the reference data.


export interface KeySpotLog {
  /** Raids in which this spot was ticked. */
  readonly checks: number
  /** Keys it gave, by name. */
  readonly finds: Readonly<Record<string, number>>
  /** The day of the last find (YYYY-MM-DD). */
  readonly last?: string
}

/** By map id, then by the spot's check id ("k:0.8306,0.8203"). */
export interface KeyLog {
  readonly version: 1
  readonly maps: Readonly<Record<string, Readonly<Record<string, KeySpotLog>>>>
}

export const EMPTY_KEY_LOG: KeyLog = { version: 1, maps: {} }
/** A key found without its name being said. */
export const UNNAMED_KEY = 'Key (not named)'

const MAP_ID = /^[a-z0-9-]{1,40}$/
const SPOT_ID = /^k:\d\.\d{4},\d\.\d{4}$/
const MAX_SPOTS = 400
const MAX_COUNT = 100_000
const count = (v: unknown): v is number => typeof v === 'number' && Number.isInteger(v) && v >= 0 && v <= MAX_COUNT

export const findsOf = (s: KeySpotLog | null | undefined): number => (s ? Object.values(s.finds).reduce((a, b) => a + b, 0) : 0)

export function isKeyLog(v: unknown): v is KeyLog {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const l = v as Record<string, unknown>
  if (l.version !== 1 || !l.maps || typeof l.maps !== 'object' || Array.isArray(l.maps)) return false
  const maps = Object.entries(l.maps as Record<string, unknown>)
  if (maps.length > 12) return false
  for (const [map, spots] of maps) {
    if (!MAP_ID.test(map) || !spots || typeof spots !== 'object' || Array.isArray(spots)) return false
    const list = Object.entries(spots as Record<string, unknown>)
    if (list.length > MAX_SPOTS) return false
    for (const [id, s] of list) {
      if (!SPOT_ID.test(id) || !s || typeof s !== 'object' || Array.isArray(s)) return false
      const r = s as Record<string, unknown>
      if (!count(r.checks) || !r.finds || typeof r.finds !== 'object' || Array.isArray(r.finds)) return false
      const finds = Object.entries(r.finds as Record<string, unknown>)
      if (finds.length > 12 || !finds.every(([name, n]) => name.length > 0 && name.length <= 60 && count(n) && n > 0)) return false
      // A find ticks the spot, so there are never more finds than checks.
      if (finds.reduce((a, [, n]) => a + (n as number), 0) > r.checks) return false
      if (r.last !== undefined && !(typeof r.last === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(r.last))) return false
    }
  }
  return true
}

const put = (log: KeyLog, map: string, id: string, s: KeySpotLog | null): KeyLog => {
  const { [id]: _old, ...rest } = log.maps[map] ?? {}
  const spots = s ? { ...rest, [id]: s } : rest
  const { [map]: _m, ...others } = log.maps
  return { version: 1, maps: Object.keys(spots).length ? { ...others, [map]: spots } : others }
}

/** A spot ticked (+1) or the tick taken back (-1). Only key spots count, and a map holds at most 400 of them. */
export function noteCheck(log: KeyLog, map: string, id: string, delta: 1 | -1): KeyLog {
  if (!MAP_ID.test(map) || !SPOT_ID.test(id)) return log
  const was = log.maps[map]?.[id]
  if (!was && (delta < 0 || Object.keys(log.maps[map] ?? {}).length >= MAX_SPOTS)) return log
  const checks = Math.min(MAX_COUNT, Math.max(findsOf(was), (was?.checks ?? 0) + delta))
  return put(log, map, id, checks > 0 ? { ...(was ?? { finds: {} }), checks } : null)
}

/** A key found at a spot (+1) or taken back (-1). A find needs a check: tick the spot first (noteCheck). */
export function noteFind(log: KeyLog, map: string, id: string, key: string, delta: 1 | -1, day?: string): KeyLog {
  const was = log.maps[map]?.[id]
  const name = key.trim().slice(0, 60)
  if (!was || !name) return log
  const n = (was.finds[name] ?? 0) + delta
  if (delta > 0 && (findsOf(was) >= was.checks || (was.finds[name] === undefined && Object.keys(was.finds).length >= 12))) return log
  const { [name]: _n, ...rest } = was.finds
  const finds = n > 0 ? { ...rest, [name]: n } : rest
  return put(log, map, id, { checks: was.checks, finds, ...(delta > 0 && day && /^\d{4}-\d{2}-\d{2}$/.test(day) ? { last: day } : was.last ? { last: was.last } : {}) })
}

export const spotLog = (log: KeyLog | null | undefined, map: string, id: string): KeySpotLog | null => log?.maps[map]?.[id] ?? null

/** "3 keys in 12 checks (25%)", "1 key in 2 checks", "no key in 4 checks". The share is left out until there are five checks. */
export function rateWords(checks: number, finds: number): string {
  const c = `${checks} ${checks === 1 ? 'check' : 'checks'}`
  if (!finds) return `no key in ${c}`
  return `${finds} ${finds === 1 ? 'key' : 'keys'} in ${c}${checks >= 5 ? ` (${Math.round((finds / checks) * 100)}%)` : ''}`
}
