// Pins on a player's own map picture: what each kind means, how long
// sightings last, what the player said ("chest in the barn", "two players at
// the church"), finding pins by place or by what was found there, and share
// codes for a squad. Only what the player said or clicked.

export { glyphOk, isMarkerStyle, isPin, isPinBook, MARKER_ID, MAX_MARKER_STYLES, PIN_KIND_IDS, type LineupPoint, type MarkerStyle, type Pin, type PinBook, type PinKind } from './pinBook.ts'
import { isMarkerStyle, isPin, PIN_KIND_IDS, type MarkerStyle, type Pin, type PinKind } from './pinBook.ts'

export interface PinInfo {
  readonly label: string
  readonly glyph: string
  /** Sightings age out; places stay. */
  readonly sighting: boolean
}

export const PIN_INFO: Readonly<Record<PinKind, PinInfo>> = {
  loot: { label: 'Good loot', glyph: 'L', sighting: false },
  chest: { label: 'Chest', glyph: 'C', sighting: false },
  key: { label: 'Key spawn', glyph: 'K', sighting: false },
  boss: { label: 'Boss', glyph: 'B', sighting: false },
  enemy: { label: 'Enemies', glyph: 'E', sighting: false },
  extract: { label: 'Extract', glyph: 'X', sighting: false },
  spawn: { label: 'Spawn', glyph: 'S', sighting: false },
  trader: { label: 'Trader', glyph: 'T', sighting: false },
  quest: { label: 'Quest', glyph: 'Q', sighting: false },
  resource: { label: 'Resource', glyph: 'R', sighting: false },
  danger: { label: 'Danger', glyph: '⚠', sighting: true },
  player: { label: 'Players seen', glyph: 'P', sighting: true },
  shots: { label: 'Shots heard', glyph: '!', sighting: true },
  note: { label: 'Note', glyph: 'N', sighting: false },
}

export const PIN_KINDS = PIN_KIND_IDS as readonly PinKind[]

const MIN = 60_000
export const PIN_FADE_MS = 15 * MIN
/** Sightings are for one raid or so; places stay. */
export function pinKeepMs(kind: PinKind): number {
  return PIN_INFO[kind].sighting ? 90 * MIN : Number.POSITIVE_INFINITY
}

export const livePins = (pins: readonly Pin[], now: number) => pins.filter((p) => now - p.at < pinKeepMs(p.kind))
export const pinFaded = (p: Pin, now: number) => PIN_INFO[p.kind].sighting && now - p.at > PIN_FADE_MS

export function pinAgo(at: number, now: number): string {
  const m = Math.round((now - at) / MIN)
  if (m < 1) return 'just now'
  if (m < 60) return `${m} min ago`
  const h = Math.round(m / 60)
  return h < 48 ? `${h} h ago` : `${Math.round(h / 24)} days ago`
}

export function makePin(game: string, map: string, x: number, y: number, kind: PinKind, label: string, now: number, extra: { note?: string; loot?: readonly string[]; space?: 'atlas'; style?: string } = {}): Pin {
  return {
    id: `pin-${now.toString(36)}-${Math.floor(Math.random() * 1e6).toString(36)}`,
    game,
    map,
    x: Math.min(1, Math.max(0, x)),
    y: Math.min(1, Math.max(0, y)),
    kind,
    label: label.trim().slice(0, 120) || PIN_INFO[kind].label,
    at: now,
    ...(extra.note ? { note: extra.note.slice(0, 300) } : {}),
    ...(extra.loot?.length ? { loot: extra.loot.slice(0, 30).map((s) => s.slice(0, 80)) } : {}),
    ...(extra.space === 'atlas' ? { space: 'atlas' as const } : {}),
    ...(extra.style ? { style: extra.style } : {}),
  }
}

// --- Marker types of the player's own ----------------------------------------------------------------

/** Symbols to pick from (any letter, sign or emoji can be typed). */
export const MARKER_GLYPHS = ['★', '◆', '●', '▲', '■', '✚', '☠', '⚑', '⌂', '$', '?', '!', '⇩', '⇧', '⚿', '✖'] as const
/** Colours to pick from (any colour can be chosen). */
export const MARKER_COLOURS = ['#ff5d5d', '#ffb02e', '#f5e04f', '#5ee08a', '#4fd1e0', '#8ab4ff', '#c76bff', '#ff7ac6', '#d0d4da', '#8b5a2b'] as const

/** A new marker type (null when the name, symbol or colour will not do). */
export function makeMarkerStyle(name: string, glyph: string, colour: string, now: number): MarkerStyle | null {
  const s = { id: `mk-${now.toString(36)}${Math.floor(Math.random() * 36 ** 4).toString(36)}`, name: name.trim().slice(0, 40), glyph: glyph.trim(), colour: colour.toLowerCase() }
  return isMarkerStyle(s) ? s : null
}

/** Dark or light writing, whichever reads on that colour. */
export function inkOn(colour: string): string {
  const n = Number.parseInt(colour.replace('#', ''), 16)
  const [r, g, b] = [(n >> 16) & 255, (n >> 8) & 255, n & 255].map((c) => {
    const s = c / 255
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.18 ? '#0b0d10' : '#ffffff'
}

/** How a pin is drawn and named: its own marker type when it has one, else its kind. */
export function pinLook(p: Pin, styles: readonly MarkerStyle[] = []): { readonly glyph: string; readonly name: string; readonly colour: string | null; readonly sighting: boolean } {
  const s = p.style ? styles.find((x) => x.id === p.style) : undefined
  return s ? { glyph: s.glyph, name: s.name, colour: s.colour, sighting: false } : { glyph: PIN_INFO[p.kind].glyph, name: PIN_INFO[p.kind].label, colour: null, sighting: PIN_INFO[p.kind].sighting }
}

// --- What the player says ------------------------------------------------------------------------

const KIND_WORDS: readonly (readonly [RegExp, PinKind])[] = [
  [/\b(heard|hear)\b.*\b(shots?|shooting|gunfire|fight|musket)\b/, 'shots'],
  [/\b(saw|seen|spotted|there'?s|there (?:is|are)|ran into)\b.*\b(players?|guys?|people|someone|squad|team|duo|group|rats?)\b|^(?:a|one|two|three|four|\d+|a couple of|a group of|a squad of)\s+(?:players?|guys?|people|squad|team|duo|group|rats?)\b/, 'player'],
  [/\b(boss|pale lady|pitchskin|mini ?boss|elite)\b/, 'boss'],
  [/\b(camper|ambush|trap|sniper|got shot)\b/, 'danger'],
  [/\b(key|keys) (?:spawn|spot|is|was|here)\b|\bfound (?:a |the )?key\b/, 'key'],
  [/\b(chest|strongbox|safe|locked box|coffer)\b/, 'chest'],
  [/\b(extract|extraction|exit|way out)\b/, 'extract'],
  [/\b(trader|vendor|merchant|shop)\b/, 'trader'],
  [/\b(herbs?|ore|wood|resource|gather(?:ing)?|plants?|mushrooms?)\b/, 'resource'],
  [/\b(quest|objective|task)\b/, 'quest'],
  [/\b(good|great|lots of|high[- ]tier|best)\s+loot\b|\bloot (?:spot|room)\b|\bfound\b/, 'loot'],
]

export interface PinDraft {
  readonly kind: PinKind
  readonly label: string
  /** The place named ("the church", "north mill"), to find a pin or a named place there. */
  readonly where: string | null
  readonly loot: readonly string[]
}

/** "Chest in the barn", "found a gold ring in the manor", "two players at the church", "mark the extract by the bridge". */
export function pinDraftIn(question: string): PinDraft | null {
  const q = question.trim().replace(/^coach[,\s]+/i, '')
  const l = q.toLowerCase()
  if (/^(where|what|any|how|is|are|did|do|does|can|should|take|show|list|clear|remove|delete)\b/.test(l) || /\?\s*$/.test(l)) return null
  // A question or a request for a route said as a statement ("I have the X quest, where is it", "fastest route to the extract").
  if (/\b(where (?:is|are|was|were|can|do|should|would)|where's|how (?:do|can|far|many|much|long)|what(?:'s| is| are)|which|show me|take me|lead me|guide me|route|path|way out|fastest|safest|quickest|nearest|closest|recommend)\b/.test(l)) return null
  const kind = KIND_WORDS.find(([re]) => re.test(l))?.[1]
  if (!kind) return null
  // "I have the X quest", "I'm on a quest": the quest itself, not a spot to pin (unless said with a place, or as an order to pin).
  if (kind === 'quest' && !/\b(?:at|in|by|near|inside|behind|under|next to|outside)\s+\w/.test(l) && !/^(mark|pin|note|save|add)\b/.test(l)) return null
  // A pin starts like an order or a report ("mark…", "found…", "chest in…", "Pitchskin in…"), not a question.
  const reportish = /^(mark|pin|note|save|add|i |we |there|found|saw|heard|got|good|great|lots|loot|a |an |one |two |three |four |\d)/.test(l) || ['boss', 'chest', 'key', 'extract', 'trader', 'resource', 'enemy'].includes(kind)
  if (!reportish) return null
  const where = q.match(/\b(?:at|in|by|near|inside|behind|under|on top of|next to|outside)\s+(?:the\s+)?([A-Za-z][\w' -]{1,40}?)[.!]*$/i)?.[1]?.trim() ?? null
  const found = l.match(/\bfound\s+(?:a |an |some |the )?(.+?)(?:\s+(?:at|in|by|near|inside|behind|under|on|next to|outside)\b.*)?$/)?.[1]
  const loot = kind === 'loot' && found && !/^(loot|good loot|a key|the key)$/.test(found) ? [found.replace(/^(a|an|some|the)\s+/, '').trim()] : []
  const n = l.match(/\b(two|three|four|\d+|a couple of|a group of|a squad of)\b/)?.[1]
  const label =
    kind === 'player'
      ? `${n ? ({ two: '2', three: '3', four: '4', 'a couple of': '2', 'a group of': 'A group of', 'a squad of': 'A squad of' } as Record<string, string>)[n] ?? n : 'A'} player${n ? 's' : ''}`.replace(/^A group of players?$/, 'A group of players')
      : kind === 'loot' && loot.length
        ? `Found ${loot[0]}`
        : kind === 'boss'
          ? (l.match(/\b(pale lady|pitchskin)\b/)?.[1]?.replace(/\b\w/g, (c) => c.toUpperCase()) ?? 'Boss')
          : PIN_INFO[kind].label
  return { kind, label, where, loot }
}

/** A pin of the player's at a place they named ("the church"), best match first. */
export function pinNamed(where: string, pins: readonly Pin[]): Pin | null {
  const want = norm(where).split(' ').filter((w) => w.length > 2 && !['the', 'and', 'near'].includes(w))
  if (!want.length) return null
  let best: { p: Pin; n: number } | null = null
  for (const p of pins) {
    const words = ` ${norm(`${p.label} ${p.note ?? ''}`)} `
    const n = want.filter((w) => words.includes(` ${w} `) || words.includes(` ${w}s `)).length
    if (n && (!best || n > best.n)) best = { p, n }
  }
  return best?.p ?? null
}

/** Pins where something was found ("where did I find gold rings"), by the words of the item. */
export function pinsWithLoot(item: string, pins: readonly Pin[]): Pin[] {
  const want = norm(item).split(' ').filter((w) => w.length > 2)
  if (!want.length) return []
  return pins.filter((p) => (p.loot ?? []).some((l) => want.every((w) => ` ${norm(l)} `.includes(` ${w} `) || ` ${norm(l)} `.includes(` ${w.replace(/s$/, '')} `))))
}

/** "Your pins on Sarlat Farm: 3 chests, 2 extracts, …". */
export function pinsLine(pins: readonly Pin[], mapName: string, now: number, styles: readonly MarkerStyle[] = []): string {
  if (!pins.length) return `No pins on ${mapName} yet. Say "chest in the barn" or "extract by the bridge" while the map picture is set, or click Pin on the map.`
  const counts = new Map<string, number>()
  for (const p of pins) if (!pinLook(p, styles).sighting) counts.set(pinLook(p, styles).name, (counts.get(pinLook(p, styles).name) ?? 0) + 1)
  const seen = pins.filter((p) => pinLook(p, styles).sighting).sort((a, b) => b.at - a.at)
  const parts = [...counts].map(([name, n]) => `${n} ${name.toLowerCase()}${n > 1 && !/s$/.test(name) ? 's' : ''}`)
  return `Your pins on ${mapName}: ${parts.join(', ') || 'no places yet'}.${seen.length ? ` Latest sighting: ${seen[0].label} at ${seen[0].note ?? 'the pin'}, ${pinAgo(seen[0].at, now)}.` : ''}`
}

const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9 ]+/g, ' ').replace(/\s+/g, ' ').trim()

// --- Share codes -----------------------------------------------------------------------------------

/** A code a squad mate pastes: the pins, with the marker types of the player's own that they use. */
export function pinCode(pins: readonly Pin[], styles: readonly MarkerStyle[] = []): string {
  const rows = pins.map((p) => {
    const s = p.style ? styles.find((x) => x.id === p.style) : undefined
    return [p.game, p.map, Math.round(p.x * 10000), Math.round(p.y * 10000), p.kind, p.label, p.at, p.note ?? '', p.loot ?? [], p.space === 'atlas' ? 1 : 0, s ? [s.id, s.name, s.glyph, s.colour] : 0]
  })
  return `SLPINS1:${b64(JSON.stringify(rows))}`
}

export function readPinCode(code: string, now: number): Pin[] | null {
  return readPinCodeFull(code, now)?.pins ?? null
}

/** The pins in a squad code, and the marker types they use (a code from an older version has none). */
export function readPinCodeFull(code: string, now: number): { pins: Pin[]; styles: MarkerStyle[] } | null {
  const m = code.trim().match(/^SLPINS1:([A-Za-z0-9+/=]+)$/)
  if (!m) return null
  try {
    const rows = JSON.parse(unb64(m[1])) as unknown
    if (!Array.isArray(rows) || rows.length > 2000) return null
    const out: Pin[] = []
    const styles = new Map<string, MarkerStyle>()
    rows.forEach((r, i) => {
      if (!Array.isArray(r)) return
      const [game, map, x, y, kind, label, at, note, loot, space, look] = r as unknown[]
      const s = Array.isArray(look) ? { id: look[0], name: look[1], glyph: look[2], colour: look[3] } : null
      const style = s && isMarkerStyle(s) ? s : null
      if (style && !styles.has(style.id) && styles.size < 60) styles.set(style.id, style)
      const pin = { id: `shared-${now.toString(36)}-${i}`, game, map, x: Number(x) / 10000, y: Number(y) / 10000, kind, label: String(label ?? '').slice(0, 120), at: Number(at), ...(note ? { note: String(note).slice(0, 300) } : {}), ...(Array.isArray(loot) && loot.length ? { loot: loot.map(String).slice(0, 30) } : {}), ...(space === 1 ? { space: 'atlas' as const } : {}), ...(style && styles.has(style.id) ? { style: style.id } : {}) }
      if (isPin(pin)) out.push(pin)
    })
    return { pins: out, styles: [...styles.values()] }
  } catch {
    return null
  }
}

function b64(s: string): string {
  let bin = ''
  new TextEncoder().encode(s).forEach((b) => (bin += String.fromCharCode(b)))
  return btoa(bin)
}
function unb64(s: string): string {
  return new TextDecoder().decode(Uint8Array.from(atob(s), (c) => c.charCodeAt(0)))
}
