// Pins a player puts on a game map they supplied (a screenshot of the in-game
// map): loot spots, chests, keys, bosses, extracts, traders, danger, players
// seen, notes. Positions are fractions of the map picture (0–1), so they fit
// any picture of the same map framed the same way. Kept apart from the rest of
// the pin code so the main process can check files without loading anything.

export const PIN_KIND_IDS = ['loot', 'chest', 'key', 'boss', 'enemy', 'extract', 'spawn', 'trader', 'quest', 'resource', 'danger', 'player', 'shots', 'note'] as const
export type PinKind = (typeof PIN_KIND_IDS)[number]

export interface Pin {
  readonly id: string
  /** The pack (game) and the map's id in it. */
  readonly game: string
  readonly map: string
  /** Fractions of the picture's width and height, from the top left. */
  readonly x: number
  readonly y: number
  readonly kind: PinKind
  readonly label: string
  readonly note?: string
  /** What was found there (item names), for "where did I find …". */
  readonly loot?: readonly string[]
  /** When it was placed (ms). */
  readonly at: number
  /** Times the player said it paid off ("good loot here again"). */
  readonly hits?: number
}

export interface PinBook {
  readonly version: 1
  readonly pins: readonly Pin[]
}

export function isPin(v: unknown): v is Pin {
  if (!v || typeof v !== 'object') return false
  const p = v as Record<string, unknown>
  return (
    typeof p.id === 'string' &&
    p.id.length <= 64 &&
    typeof p.game === 'string' &&
    /^[a-z0-9][a-z0-9_-]{0,63}$/.test(p.game) &&
    typeof p.map === 'string' &&
    /^[a-z0-9][a-z0-9_-]{0,63}$/.test(p.map) &&
    typeof p.x === 'number' &&
    typeof p.y === 'number' &&
    p.x >= 0 &&
    p.x <= 1 &&
    p.y >= 0 &&
    p.y <= 1 &&
    (PIN_KIND_IDS as readonly string[]).includes(p.kind as string) &&
    typeof p.label === 'string' &&
    p.label.length <= 120 &&
    (p.note === undefined || (typeof p.note === 'string' && p.note.length <= 300)) &&
    (p.loot === undefined || (Array.isArray(p.loot) && p.loot.length <= 30 && p.loot.every((x) => typeof x === 'string' && x.length <= 80))) &&
    Number.isFinite(p.at) &&
    (p.hits === undefined || (Number.isInteger(p.hits) && (p.hits as number) >= 0))
  )
}

export function isPinBook(v: unknown): v is PinBook {
  if (!v || typeof v !== 'object') return false
  const b = v as { version?: unknown; pins?: unknown }
  return b.version === 1 && Array.isArray(b.pins) && b.pins.length <= 5000 && b.pins.every(isPin)
}
