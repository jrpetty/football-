// The challenge board: a fixed set of challenges on each of the three maps, the same for everyone, to beat one by
// one. Each square is a challenge code (a challenge, its map and its numbers), so a squad racing the board plays the
// same thing. What is kept is one number: which squares are beaten.

import { ATLAS_MAPS, type AtlasMapId } from './atlas.ts'
import { challengeCode, CHALLENGE_LIST } from './challenge.ts'

export interface BoardSquare {
  /** Its place on the board, 0 to 23. */
  readonly n: number
  readonly map: AtlasMapId
  readonly id: string
  readonly title: string
  readonly hard: boolean
  /** A game mode (with a goal the app can check) rather than a kit challenge. */
  readonly game: boolean
  readonly seed: number
  readonly code: string
}

// Eight a map, easier first. Only challenges anyone can play alone or in a squad, whatever they own (a kit the
// stash cannot fill is rolled from every weapon in the game). The order is fixed: a square's number is what is kept.
const ROWS: Readonly<Record<AtlasMapId, readonly string[]>> = {
  'sarlat-farm': ['one-gun', 'treasure', 'exterminator', 'shot-chaser', 'speedrun', 'no-shooting', 'bounty', 'no-survivors'],
  'jacques-bridge': ['pistols-only', 'bloat-bowling', 'ghost', 'puppet-master', 'dry-feet', 'smoke-diver', 'bare-bones', 'last-balloon'],
  'sombre-forest': ['long-guns', 'scavenger', 'parry-king', 'hoarder', 'diplomat', 'worst-blade', 'trap-dodger', 'budget-gun'],
}

export const SQUARES_A_MAP = 8

export const BOARD: readonly BoardSquare[] = ATLAS_MAPS.flatMap((map, m) =>
  ROWS[map].map((id, i) => {
    const n = m * SQUARES_A_MAP + i
    const t = CHALLENGE_LIST.find((c) => c.id === id)
    if (!t) throw new Error(`board: no challenge "${id}"`)
    // The numbers each square rolls with: fixed, and different for each square.
    const seed = (0x5eed0000 + n * 7919) >>> 0
    return { n, map, id, title: t.title, hard: t.hard, game: t.game, seed, code: challengeCode({ id, seed }, map) }
  }),
)

export const BOARD_SIZE = BOARD.length

/** The square a challenge code belongs to, or null. */
export function boardSquare(code: string): BoardSquare | null {
  return BOARD.find((s) => s.code === code) ?? null
}

/** Which squares are beaten, as kept (one bit a square). Anything else reads as none. */
export function readBoard(v: unknown): number {
  return typeof v === 'number' && Number.isInteger(v) && v >= 0 && v < 2 ** BOARD_SIZE ? v : 0
}

export const isBeaten = (mask: number, n: number): boolean => n >= 0 && n < BOARD_SIZE && Math.floor(mask / 2 ** n) % 2 === 1

export function setBeaten(mask: number, n: number, beaten: boolean): number {
  if (n < 0 || n >= BOARD_SIZE || isBeaten(mask, n) === beaten) return mask
  return beaten ? mask + 2 ** n : mask - 2 ** n
}

const RANKS: readonly [number, string][] = [
  [24, 'Master of the three maps'],
  [18, 'Warden'],
  [12, 'Veteran'],
  [6, 'Forager'],
  [1, 'Recruit'],
  [0, 'Fresh off the balloon'],
]

export interface BoardProgress {
  readonly done: number
  readonly total: number
  readonly rank: string
  /** How many more for the next rank; 0 at the top. */
  readonly toNext: number
  readonly nextRank: string | null
  readonly maps: readonly { readonly map: AtlasMapId; readonly done: number; readonly total: number; readonly cleared: boolean }[]
  /** The first square not beaten yet (on `prefer` first, when given), or null with the board done. */
  readonly next: BoardSquare | null
}

export function boardProgress(mask: number, prefer?: string): BoardProgress {
  const maps = ATLAS_MAPS.map((map) => {
    const mine = BOARD.filter((s) => s.map === map)
    const done = mine.filter((s) => isBeaten(mask, s.n)).length
    return { map, done, total: mine.length, cleared: done === mine.length }
  })
  const done = maps.reduce((a, m) => a + m.done, 0)
  const at = RANKS.findIndex(([need]) => done >= need)
  const above = at > 0 ? RANKS[at - 1]! : null
  const open = BOARD.filter((s) => !isBeaten(mask, s.n))
  return { done, total: BOARD_SIZE, rank: RANKS[at]![1], toNext: above ? above[0] - done : 0, nextRank: above ? above[1] : null, maps, next: open.find((s) => s.map === prefer) ?? open[0] ?? null }
}

/** The board in a line, to say or to paste to the squad. */
export function boardLine(mask: number, names: (map: AtlasMapId) => string, who = ''): string {
  const p = boardProgress(mask)
  const maps = p.maps.map((m) => `${names(m.map)} ${m.done}/${m.total}`).join(', ')
  return `${who ? `${who}: ` : ''}Challenge board ${p.done} of ${p.total} (${maps}). Rank: ${p.rank}.`
}
