// The player's HUNGER stash book: counts they told the coach, this raid's haul, quests done and on.
// Kept apart from the quest data so the main process can check it without loading the reference.

/** What the player keeps: counts in the stash, what is on them this raid, quests done and quests on. */
export interface StashBook {
  readonly version: 1
  readonly stash: Readonly<Record<string, number>>
  readonly haul: Readonly<Record<string, number>>
  readonly done: readonly string[]
  readonly active: readonly string[]
}

export const EMPTY_STASH: StashBook = { version: 1, stash: {}, haul: {}, done: [], active: [] }

export function isStashBook(v: unknown): v is StashBook {
  if (!v || typeof v !== 'object') return false
  const b = v as Record<string, unknown>
  const counts = (x: unknown) => !!x && typeof x === 'object' && !Array.isArray(x) && Object.values(x).every((n) => typeof n === 'number' && Number.isFinite(n) && n >= 0 && n <= 1_000_000) && Object.keys(x).length <= 2000
  const ids = (x: unknown) => Array.isArray(x) && x.length <= 500 && x.every((s) => typeof s === 'string' && s.length <= 80)
  return b.version === 1 && counts(b.stash) && counts(b.haul) && ids(b.done) && ids(b.active)
}

