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
  /** 'atlas': x and y are fractions of the place atlas's square (placed on the plain map), not of a picture. */
  readonly space?: 'atlas'
}

/** A place known on both the player's picture and the place atlas, for lining the two up. */
export interface LineupPoint {
  readonly a: { readonly x: number; readonly y: number }
  readonly p: { readonly x: number; readonly y: number }
  readonly label?: string
}

export interface PinBook {
  readonly version: 1
  readonly pins: readonly Pin[]
  /** Each map picture's full width in metres (set by the player), by map id. */
  readonly scales?: Readonly<Record<string, number>>
  /** Where the player last put themselves on each map (fractions of the picture, or of the atlas with space 'atlas'). */
  readonly me?: Readonly<Record<string, { readonly x: number; readonly y: number; readonly space?: 'atlas' }>>
  /** Places clicked on both the picture and the atlas, by map id. */
  readonly lineup?: Readonly<Record<string, readonly LineupPoint[]>>
  /** HUNGER: maps whose kept picture is the fan atlas's own map picture (it lines up exactly), by map id. */
  readonly exact?: Readonly<Record<string, true>>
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
    (p.hits === undefined || (Number.isInteger(p.hits) && (p.hits as number) >= 0)) &&
    (p.space === undefined || p.space === 'atlas')
  )
}

export function isPinBook(v: unknown): v is PinBook {
  if (!v || typeof v !== 'object') return false
  const b = v as { version?: unknown; pins?: unknown; scales?: unknown; me?: unknown; lineup?: unknown; exact?: unknown }
  if (b.version !== 1 || !Array.isArray(b.pins) || b.pins.length > 5000 || !b.pins.every(isPin)) return false
  const okMap = (o: unknown, f: (x: unknown) => boolean) => o === undefined || (typeof o === 'object' && o !== null && !Array.isArray(o) && Object.keys(o).length <= 50 && Object.entries(o).every(([k, x]) => /^[a-z0-9][a-z0-9_-]{0,63}$/.test(k) && f(x)))
  const okPoint = (x: unknown) => typeof x === 'object' && x !== null && typeof (x as { x?: unknown }).x === 'number' && typeof (x as { y?: unknown }).y === 'number' && (x as { x: number }).x >= 0 && (x as { x: number }).x <= 1 && (x as { y: number }).y >= 0 && (x as { y: number }).y <= 1
  const okMe = (x: unknown) => okPoint(x) && ((x as { space?: unknown }).space === undefined || (x as { space?: unknown }).space === 'atlas')
  const okLine = (x: unknown) => {
    const k = x as { a?: unknown; p?: unknown; label?: unknown }
    return typeof x === 'object' && x !== null && okPoint(k.a) && okPoint(k.p) && (k.label === undefined || (typeof k.label === 'string' && k.label.length <= 80))
  }
  return okMap(b.scales, (x) => typeof x === 'number' && x > 1 && x < 100_000) && okMap(b.me, okMe) && okMap(b.lineup, (x) => Array.isArray(x) && x.length <= 12 && x.every(okLine)) && okMap(b.exact, (x) => x === true)
}
