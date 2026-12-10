// HUNGER map quiz, to learn a map between raids. Two ways: "Find it" names a place and the player clicks
// where it is on the map (scored by how far off, in metres), and "Name it" marks a spot and the player
// picks its name from four. Places come from the map's place positions (the fan atlas). Places missed
// before come up more often, and what the player knows is kept per map (quizBook.ts).

import { atlasMetres, bearing, type Atlas } from './atlas.ts'
import { balloons } from './routes.ts'
import { MAX_QUIZ_ITEMS, MAX_QUIZ_MAPS, type QuizBook } from './quizBook.ts'

export { EMPTY_QUIZ, isQuizBook, type QuizBook, type QuizScore } from './quizBook.ts'

export type QuizKind = 'location' | 'extract' | 'boss' | 'dungeon'
export type QuizMode = 'find' | 'name'

export const QUIZ_KINDS: readonly { readonly id: QuizKind; readonly label: string }[] = [
  { id: 'location', label: 'Places' },
  { id: 'extract', label: 'Balloons' },
  { id: 'boss', label: 'Bosses' },
  { id: 'dungeon', label: 'Ways into the dungeons' },
]

export interface QuizItem {
  /** "location:Pale Quarry". */
  readonly key: string
  readonly kind: QuizKind
  /** As asked: "Pale Quarry", "the balloon near Black Wood Mill". */
  readonly name: string
  /** Where it is, in atlas fractions (a name on the map more than once: any of them counts). */
  readonly spots: readonly { readonly x: number; readonly y: number }[]
}

/** The places of the kinds chosen, on the surface (not below ground), each name once. */
export function quizPool(atlas: Atlas, kinds: ReadonlySet<QuizKind>): QuizItem[] {
  const items = new Map<string, { kind: QuizKind; name: string; spots: { x: number; y: number }[] }>()
  const add = (kind: QuizKind, name: string, x: number, y: number) => {
    const key = `${kind}:${name}`.slice(0, 120)
    const it = items.get(key) ?? { kind, name, spots: [] }
    it.spots.push({ x, y })
    items.set(key, it)
  }
  for (const s of atlas.spots) {
    if (s.u) continue
    if (s.c === 'location' && kinds.has('location')) add('location', s.n, s.x, s.y)
    else if (s.c === 'boss' && kinds.has('boss')) add('boss', s.n, s.x, s.y)
    else if (s.c === 'dungeon' && kinds.has('dungeon')) add('dungeon', s.n, s.x, s.y)
  }
  // Balloons all have one name: each is asked by the place it is near.
  if (kinds.has('extract')) for (const b of balloons(atlas)) add('extract', b.label.replace(/^Balloon/, 'the balloon'), b.spot.x, b.spot.y)
  return [...items].map(([key, it]) => ({ key, ...it }))
}

/**
 * A round: up to n places, those missed before (and those not asked yet) first, the ones known well
 * least. Random within that, so rounds differ.
 */
export function pickQuestions(pool: readonly QuizItem[], book: QuizBook, map: string, n: number, rand: () => number = Math.random): QuizItem[] {
  const seen = book.maps[map] ?? {}
  const weight = (it: QuizItem) => {
    const s = seen[it.key]
    if (!s) return 2
    return Math.max(0.25, 1 + 2.5 * s.w - 0.8 * s.r + (s.last === 0 ? 2 : 0))
  }
  const left = pool.map((it) => ({ it, w: weight(it) }))
  const out: QuizItem[] = []
  while (out.length < n && left.length) {
    const total = left.reduce((s, x) => s + x.w, 0)
    let r = rand() * total
    let i = 0
    for (; i < left.length - 1; i++) {
      r -= left[i].w
      if (r <= 0) break
    }
    out.push(left[i].it)
    left.splice(i, 1)
  }
  return out
}

export type FindGrade = 'spot-on' | 'close' | 'miss'

export interface FindResult {
  readonly grade: FindGrade
  /** Metres from the click to the nearest of its spots. */
  readonly metres: number
  /** That spot, in atlas fractions. */
  readonly at: { readonly x: number; readonly y: number }
  readonly ok: boolean
}

/** Within 75 m is spot on, within 200 m close (both count as right); further is a miss. */
export function scoreFind(item: QuizItem, guess: { x: number; y: number }, atlas: Atlas): FindResult {
  let best = { d: Infinity, at: item.spots[0] }
  for (const s of item.spots) {
    const d = atlasMetres(atlas, guess, s)
    if (d < best.d) best = { d, at: s }
  }
  const grade: FindGrade = best.d <= 75 ? 'spot-on' : best.d <= 200 ? 'close' : 'miss'
  return { grade, metres: Math.round(best.d), at: best.at, ok: grade !== 'miss' }
}

/** What to say after a click: "Spot on: 40 m from Pale Quarry.", or which way it was. */
export function findLine(item: QuizItem, r: FindResult, guess: { x: number; y: number }): string {
  const name = item.name.charAt(0).toUpperCase() + item.name.slice(1)
  if (r.grade === 'spot-on') return `Spot on: ${r.metres} m from ${item.name}.`
  if (r.grade === 'close') return `Close: ${r.metres} m off. ${name} is a little ${bearing(guess, r.at)} of your click.`
  return `Not this time: ${name} is ${r.metres >= 1000 ? `${(r.metres / 1000).toFixed(1)} km` : `${r.metres} m`} ${bearing(guess, r.at)} of your click.`
}

/** Four names to choose from, the right one among them, others of the same kind first. */
export function nameChoices(item: QuizItem, pool: readonly QuizItem[], rand: () => number = Math.random, n = 4): string[] {
  const shuffle = <T>(xs: T[]) => {
    for (let i = xs.length - 1; i > 0; i--) {
      const j = Math.floor(rand() * (i + 1))
      ;[xs[i], xs[j]] = [xs[j], xs[i]]
    }
    return xs
  }
  const same = shuffle(pool.filter((p) => p.kind === item.kind && p.name !== item.name).map((p) => p.name))
  const other = shuffle(pool.filter((p) => p.kind !== item.kind && p.name !== item.name).map((p) => p.name))
  const names = [...new Set([...same, ...other])].slice(0, n - 1)
  return shuffle([item.name, ...names])
}

/** The book with one more answer. */
export function recordAnswer(book: QuizBook, map: string, key: string, ok: boolean, now: number): QuizBook {
  const items = { ...(book.maps[map] ?? {}) }
  const s = items[key] ?? { r: 0, w: 0, last: 0 as const, at: 0 }
  items[key] = { r: s.r + (ok ? 1 : 0), w: s.w + (ok ? 0 : 1), last: ok ? 1 : 0, at: now }
  // The oldest go first when a map holds too many.
  const kept = Object.entries(items)
    .sort((a, b) => b[1].at - a[1].at)
    .slice(0, MAX_QUIZ_ITEMS)
  const maps = { ...book.maps, [map]: Object.fromEntries(kept) }
  const mapIds = Object.keys(maps)
  if (mapIds.length > MAX_QUIZ_MAPS) {
    const newest = (id: string) => Math.max(0, ...Object.values(maps[id] ?? {}).map((x) => x.at))
    for (const id of mapIds.sort((a, b) => newest(a) - newest(b)).slice(0, mapIds.length - MAX_QUIZ_MAPS)) delete maps[id]
  }
  return { version: 1, maps }
}

/** How many of the places the player's last answer was right for. */
export function knownCount(book: QuizBook, map: string, pool: readonly QuizItem[]): number {
  const seen = book.maps[map] ?? {}
  return pool.filter((it) => seen[it.key]?.last === 1).length
}

/** "7 of 10", with a word for it. */
export function roundLine(right: number, of: number): string {
  if (!of) return 'No questions answered.'
  const share = right / of
  const word = share === 1 ? 'Every one.' : share >= 0.8 ? 'You know this map well.' : share >= 0.5 ? 'Getting there.' : 'Worth another round: the ones missed come up more.'
  return `${right} of ${of}. ${word}`
}
