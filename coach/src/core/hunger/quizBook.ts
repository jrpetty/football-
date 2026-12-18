// What the HUNGER map quiz remembers: for each map, each place asked about, how often the player got it
// right and wrong, and whether the last answer was right. Kept apart from the quiz itself so the main
// process can check it without loading anything else.

export interface QuizScore {
  /** Right and wrong so far. */
  readonly r: number
  readonly w: number
  /** The last answer: 1 right, 0 wrong. */
  readonly last: 0 | 1
  /** When it was last asked (ms since 1970). */
  readonly at: number
}

export interface QuizBook {
  readonly version: 1
  /** By map id, then by item key ("location:Pale Quarry"). */
  readonly maps: Readonly<Record<string, Readonly<Record<string, QuizScore>>>>
}

export const EMPTY_QUIZ: QuizBook = { version: 1, maps: {} }
export const MAX_QUIZ_MAPS = 30
export const MAX_QUIZ_ITEMS = 600

const MAP_ID = /^[a-z0-9][a-z0-9-]{0,47}$/
const count = (v: unknown) => typeof v === 'number' && Number.isInteger(v) && v >= 0 && v <= 100_000

function isScore(v: unknown): v is QuizScore {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const s = v as Record<string, unknown>
  return count(s.r) && count(s.w) && (s.last === 0 || s.last === 1) && typeof s.at === 'number' && Number.isFinite(s.at) && s.at >= 0 && Object.keys(s).length === 4
}

export function isQuizBook(v: unknown): v is QuizBook {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const b = v as Record<string, unknown>
  if (b.version !== 1 || !b.maps || typeof b.maps !== 'object' || Array.isArray(b.maps)) return false
  const maps = Object.entries(b.maps as Record<string, unknown>)
  if (maps.length > MAX_QUIZ_MAPS) return false
  for (const [map, items] of maps) {
    if (!MAP_ID.test(map) || !items || typeof items !== 'object' || Array.isArray(items)) return false
    const list = Object.entries(items as Record<string, unknown>)
    if (list.length > MAX_QUIZ_ITEMS) return false
    for (const [key, score] of list) if (key.length < 3 || key.length > 120 || /[\u0000-\u001f<>]/.test(key) || !isScore(score)) return false
  }
  return true
}
