// Marks of the player's own on the dungeon and cave levels. The fan atlas has a picture of each level but
// no place positions or scale, so the ways up and down, the key rooms, locked doors, bosses and traps are
// the player's to mark. A ready-made set of marker types (theirs to change like any other), the marks a
// question asks for, what is marked on a level, and the pins on every level under a map for one squad code.

import { MAX_MARKER_STYLES, type MarkerStyle, type Pin } from '../pins.ts'
import { MAP_LEVELS, type MapLevel } from './atlas.ts'

export interface LevelMarkType extends MarkerStyle {
  /** What it is called in a sentence: one and more than one. */
  readonly one: string
  readonly many: string
  /** A built-in pin kind that means the same (a boss pinned before the set existed). */
  readonly kind: Pin['kind'] | null
}

/** The set, with fixed ids so that a squad's marks of the same type meet on every PC. */
export const LEVEL_MARKS: readonly LevelMarkType[] = [
  { id: 'mk-lvlup', name: 'Way up', glyph: '⇧', colour: '#5ee08a', one: 'way up', many: 'ways up', kind: 'extract' },
  { id: 'mk-lvldown', name: 'Way down', glyph: '⇩', colour: '#8ab4ff', one: 'way down', many: 'ways down', kind: null },
  { id: 'mk-lvlkey', name: 'Key room', glyph: '⚿', colour: '#f5e04f', one: 'key room', many: 'key rooms', kind: 'key' },
  { id: 'mk-lvldoor', name: 'Locked door', glyph: '■', colour: '#ffb02e', one: 'locked door', many: 'locked doors', kind: null },
  { id: 'mk-lvlboss', name: 'Boss room', glyph: '☠', colour: '#ff5d5d', one: 'boss room', many: 'boss rooms', kind: 'boss' },
  { id: 'mk-lvltrap', name: 'Trap', glyph: '✖', colour: '#ff7ac6', one: 'trap', many: 'traps', kind: 'danger' },
]
const TYPE = new Map(LEVEL_MARKS.map((t) => [t.id, t]))
export const levelMarkType = (id: string | undefined): LevelMarkType | null => (id ? (TYPE.get(id) ?? null) : null)

/** The player's marker types with one of the set added when missing (null when the list is full). One they changed keeps their look. */
export function withLevelMark(styles: readonly MarkerStyle[], id: string): readonly MarkerStyle[] | null {
  const t = TYPE.get(id)
  if (!t) return null
  if (styles.some((s) => s.id === id)) return styles
  return styles.length < MAX_MARKER_STYLES ? [...styles, { id: t.id, name: t.name, glyph: t.glyph, colour: t.colour }] : null
}

const WORDS: readonly (readonly [RegExp, readonly string[]])[] = [
  [/\bkey ?rooms?\b/, ['mk-lvlkey']],
  [/\bboss(?:es)?\b/, ['mk-lvlboss']],
  [/\btraps?\b/, ['mk-lvltrap']],
  [/\b(?:locked )?doors?\b/, ['mk-lvldoor']],
  [/\b(?:way (?:up|out)|exits?|ladders?|stairs? up|upstairs|up the stairs|surface|get out|out of here)\b/, ['mk-lvlup']],
  [/\b(?:way down|stairs? down|downstairs|down the stairs|deeper|next level|lower level|go down)\b/, ['mk-lvldown']],
  [/\bstair(?:s|case|way)?\b/, ['mk-lvlup', 'mk-lvldown']],
]

export interface LevelAsk {
  /** A mark to place ("mark the way down") or marks to show ("where is the way down"). */
  readonly act: 'place' | 'show'
  readonly types: readonly LevelMarkType[]
}

/** What a question on a level is about: the level marks it names (null when it names none). */
export function levelAskIn(question: string): LevelAsk | null {
  const q = question.toLowerCase().replace(/[’']/g, "'").trim()
  for (const [re, ids] of WORDS) {
    if (!re.test(q)) continue
    const types = ids.map((id) => TYPE.get(id)).filter((t): t is LevelMarkType => !!t)
    if (/^(?:mark|pin|add|note|put|save)\b/.test(q)) return { act: 'place', types }
    // Shown when asked where (or said as just the mark, "way down?"): "how much health has the boss" is not about the map.
    if (/\b(?:where|show|find|which way|get to|go to|way to|take me|lead me|marked)\b/.test(q) || q.split(/\s+/).length <= 3) return { act: 'show', types }
    return null
  }
  return null
}

/** The pins of those types on a level: marked with the set, or pinned as the built-in kind that means the same. */
export function levelMarksOf(pins: readonly Pin[], level: string, types: readonly LevelMarkType[]): readonly Pin[] {
  return pins.filter((p) => p.map === level && types.some((t) => p.style === t.id || (!p.style && t.kind !== null && p.kind === t.kind)))
}

const count = (n: number, t: LevelMarkType) => `${n} ${n === 1 ? t.one : t.many}`
const list = (xs: readonly string[]) => (xs.length < 2 ? (xs[0] ?? '') : `${xs.slice(0, -1).join(', ')} and ${xs[xs.length - 1]}`)

/** The answer to "where is the way down" on a level, from the player's own marks. */
export function levelAskLine(level: MapLevel, types: readonly LevelMarkType[], found: readonly Pin[]): string {
  if (!found.length) {
    const what = types.length > 1 ? 'stairs' : types[0]?.one ?? 'mark'
    return `No ${what} marked on ${level.name} yet. The atlas has no place positions on the levels: mark ${types.length > 1 ? 'them' : 'it'} on the Pins tab (Level marks) when you find ${types.length > 1 ? 'them' : 'it'}, or paste your squad's code.`
  }
  const parts = types.map((t) => ({ t, n: found.filter((p) => p.style === t.id || (!p.style && p.kind === t.kind)).length })).filter((x) => x.n)
  const named = found.map((p) => p.label).filter((l) => !LEVEL_MARKS.some((t) => t.name === l))
  return `On ${level.name}: ${list(parts.map((x) => count(x.n, x.t)))} marked${named.length ? ` (${named.slice(0, 4).join(', ')})` : ''}. Shown on the map.`
}

/** What is marked on a level, for its Pins tab: "2 ways up, 1 key room and 3 other marks". */
export function levelSummary(pins: readonly Pin[], level: string): string {
  const here = pins.filter((p) => p.map === level)
  if (!here.length) return ''
  const parts = LEVEL_MARKS.map((t) => ({ t, n: here.filter((p) => p.style === t.id).length })).filter((x) => x.n).map((x) => count(x.n, x.t))
  const other = here.filter((p) => !levelMarkType(p.style)).length
  return list([...parts, ...(other ? [`${other} other ${other === 1 ? 'mark' : 'marks'}`] : [])])
}

/** The levels under a map. */
export const levelsUnder = (map: string): readonly MapLevel[] => MAP_LEVELS.filter((l) => l.parent === map)

/** The pins on every level under a map (for one squad code), and on how many levels they are. */
export function levelPins(pins: readonly Pin[], map: string): { readonly pins: readonly Pin[]; readonly levels: number } {
  const ids = new Set(levelsUnder(map).map((l) => l.id))
  const on = pins.filter((p) => ids.has(p.map))
  return { pins: on, levels: new Set(on.map((p) => p.map)).size }
}
