// HUNGER place atlas: where every named place, quest objective, balloon, boss, locked door, gatherable
// and container is on each map. The positions come from hungermap.wiki, a fan atlas built from the
// game's data. The three maps' data files are built into the app (electron/hungerMaps.ts); the player
// can fetch a newer copy, kept on this computer.
//
// Positions are fractions (0 to 1) of the atlas's square map. A player's own map picture is lined up
// with the atlas by a scale and a shift (maps are north-up). That fit comes from places the player
// pinned, or two clicks. Without a picture, the app draws a plain map of the atlas's places.
//
// Kept free of the reference data so the main process can import it.

export const ATLAS_MAPS = ['sarlat-farm', 'jacques-bridge', 'sombre-forest'] as const
export type AtlasMapId = (typeof ATLAS_MAPS)[number]
export const isAtlasMap = (v: unknown): v is AtlasMapId => typeof v === 'string' && (ATLAS_MAPS as readonly string[]).includes(v)
export const atlasUrl = (map: AtlasMapId) => `https://hungermap.wiki/maps/data/${map}.json`
export const ATLAS_SITE = 'https://hungermap.wiki/'

/**
 * The levels under the three maps (the dungeons, and the caves under Sombre Forest), as the fan atlas
 * shows them: a picture each, from the game's own map art. The atlas publishes no place positions and no
 * scale for them, so distances there need the scale set by hand.
 */
export interface MapLevel {
  readonly id: string
  /** As the atlas names it ("Undercroft II"). */
  readonly name: string
  /** The map it is under. */
  readonly parent: AtlasMapId
  /** The dungeon or cave it belongs to ("Undercroft"), and its short name in that group ("II"). */
  readonly group: string
  readonly short: string
}
const ROMAN = ['I', 'II', 'III', 'IV'] as const
const dungeon = (slug: string, group: string, parent: AtlasMapId): MapLevel[] => ROMAN.map((r) => ({ id: `${slug}-${r.toLowerCase()}`, name: `${group} ${r}`, parent, group, short: r }))
export const MAP_LEVELS: readonly MapLevel[] = [
  ...dungeon('undercroft', 'Undercroft', 'sarlat-farm'),
  ...dungeon('jacques-folly', 'Jacques Folly', 'jacques-bridge'),
  ...dungeon('the-pit', 'The Pit', 'sombre-forest'),
  ...(['First', 'Second', 'Third'] as const).map((w, i) => ({ id: `${w.toLowerCase()}-cave-location`, name: `${w} Cave Location`, parent: 'sombre-forest' as const, group: 'Cave locations', short: String(i + 1) })),
]
export const levelOf = (id: unknown): MapLevel | null => MAP_LEVELS.find((l) => l.id === id) ?? null
export const isMapLevel = (v: unknown): v is string => levelOf(v) !== null
/** A map the atlas has a picture of: one of the three maps or a level under one. */
export const isPictureMap = (v: unknown): v is string => isAtlasMap(v) || isMapLevel(v)
/** Every map with a picture: the three maps, then the levels. */
export const PICTURE_MAPS: readonly string[] = [...ATLAS_MAPS, ...MAP_LEVELS.map((l) => l.id)]

/**
 * The site's map picture (built from the game's own map art) comes in square tiles. Zoom 3 of its
 * 4096-pixel maps is an 8 × 8 grid of 256-pixel WebP tiles, 2048 pixels across: sharp enough to zoom
 * into, light enough to keep. On the three maps the tiles cover the same square as the place positions;
 * a level's picture is half as tall as it is wide, in the middle four rows (the rest is dark border).
 */
export const MAP_TILE_ZOOM = 3
export const MAP_TILE_GRID = 8
export const mapTileUrl = (map: string, x: number, y: number) => `https://hungermap.wiki/media/maps/${map}/${MAP_TILE_ZOOM}/${x}/${y}.webp`
/** The rows of tiles that hold a map's picture: [first, last + 1). */
export const tileRows = (map: string): readonly [number, number] => (isMapLevel(map) ? [2, 6] : [0, MAP_TILE_GRID])

export type AtlasCat = 'location' | 'quest' | 'extract' | 'boss' | 'door' | 'dungeon' | 'spawn' | 'trap' | 'resource' | 'container'
export const ATLAS_CATS: readonly AtlasCat[] = ['location', 'quest', 'extract', 'boss', 'door', 'dungeon', 'spawn', 'trap', 'resource', 'container']

export interface AtlasSpot {
  /** The name as the atlas gives it ("Maximian Tower", "Flour Sack", "Locked door (Bronze Key)"). */
  readonly n: string
  readonly c: AtlasCat
  /** Fractions of the atlas's square map, x east, y south. */
  readonly x: number
  readonly y: number
  /** The game's quest ids this spot is for ("Quest.Reynauld.Q01"). */
  readonly q?: readonly string[]
  /** Below ground (a dungeon level). */
  readonly u?: 1
  /**
   * Keys this spot can hold, from its loot table: the key's name and its share of that table in percent
   * (["Silver Key", 27.5]). What can turn up there, not what is there now.
   */
  readonly k?: readonly (readonly [string, number])[]
}

/** A place to show on the player's map, in atlas fractions ('you' is the player; 'pin' one of their pins). */
export interface HSpot {
  readonly label: string
  readonly x: number
  readonly y: number
  /** 'key' is a spot that can hold a key. */
  readonly cat: AtlasCat | 'pin' | 'you' | 'key'
  readonly note?: string
  /** Below ground (a dungeon level). */
  readonly u?: 1
  /** Its number on a route (1, 2, 3 …). */
  readonly step?: number
}

/** A line to draw on the map (a route leg), in atlas fractions. */
export interface HPath {
  readonly pts: readonly { readonly x: number; readonly y: number }[]
  readonly label?: string
  /** 'run': a loot-run leg; 'extract': the way to a balloon; 'alt': another way worth knowing. */
  readonly kind: 'run' | 'extract' | 'alt'
}

export interface Atlas {
  readonly version: 1
  readonly map: AtlasMapId
  readonly name: string
  /** The atlas square's width in metres (the game's units read as centimetres, as in Unreal Engine). */
  readonly widthM: number
  readonly spots: readonly AtlasSpot[]
  /** Quest ids to their titles, as the atlas names them. */
  readonly quests: Readonly<Record<string, string>>
  readonly fetchedAt: string
}

export interface AtlasBook {
  readonly version: 1
  readonly maps: Readonly<Partial<Record<AtlasMapId, Atlas>>>
}

const CAT_FROM: Record<string, AtlasCat> = {
  location: 'location',
  quest: 'quest',
  extraction: 'extract',
  boss: 'boss',
  door_locked: 'door',
  dungeon_entrance: 'dungeon',
  player_spawn: 'spawn',
  trap: 'trap',
  resource: 'resource',
  container: 'container',
}

/** Entity escapes in names ("Child&#39;s Play"), curly apostrophes made straight. */
const tidy = (s: string) =>
  s
    .replace(/&#39;|&apos;/g, "'")
    .replace(/&amp;/g, '&')
    .replace(/&quot;/g, '"')
    .replace(/[’‘]/g, "'")
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 80)

/**
 * The atlas from the site's map data (`{ name, image_size, transform, kinds, markers, refs }`), or null when
 * it is not that shape. Spawners other than bosses, and duplicates on the same spot, are left out.
 */
export function atlasFrom(raw: unknown, map: AtlasMapId, now: Date = new Date()): Atlas | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  const size = Array.isArray(r.image_size) ? (r.image_size as unknown[]).map(Number) : []
  const kinds = Array.isArray(r.kinds) ? (r.kinds as { cat?: unknown; sub?: unknown; name?: unknown; ref?: unknown }[]) : null
  const markers = Array.isArray(r.markers) ? (r.markers as unknown[]) : null
  const tf = r.transform as { x_px?: unknown } | undefined
  const xp = Array.isArray(tf?.x_px) ? (tf!.x_px as unknown[]).map(Number) : []
  if (size.length < 2 || !(size[0] > 0) || !(size[1] > 0) || !kinds || !markers || xp.length < 2) return null
  // Pixels per game unit, from the world-to-picture transform; the game's units are centimetres.
  const pxPerUnit = Math.hypot(xp[0], xp[1])
  const widthM = pxPerUnit > 0 ? size[0] / pxPerUnit / 100 : NaN
  if (!Number.isFinite(widthM) || widthM < 100 || widthM > 20_000) return null
  const keysOf = keyReader(r.refs)
  const keyed = new Map<number, AtlasSpot['k'] | null>()
  const spots: AtlasSpot[] = []
  const seen = new Set<string>()
  for (const m of markers) {
    if (!Array.isArray(m) || m.length < 4) continue
    const k = kinds[Number(m[1])]
    const cat = k && typeof k.cat === 'string' ? CAT_FROM[k.cat] : undefined
    if (!cat) continue
    const px = Number(m[2])
    const py = Number(m[3])
    if (!Number.isFinite(px) || !Number.isFinite(py)) continue
    const x = Math.round((px / size[0]) * 1e5) / 1e5
    const y = Math.round((py / size[1]) * 1e5) / 1e5
    if (x < 0 || x > 1 || y < 0 || y > 1) continue
    const n = tidy(String(k.name ?? k.sub ?? cat))
    const key = `${cat}|${n}|${Math.round(x * 400)}|${Math.round(y * 400)}`
    if (seen.has(key)) continue
    seen.add(key)
    const q = m.flatMap((v: unknown) => (Array.isArray(v) ? v.filter((s): s is string => typeof s === 'string' && /^Quest\.[A-Za-z]+\.[A-Z]+\d+$/.test(s)) : []))
    const ki = Number(m[1])
    if (cat === 'container' && !keyed.has(ki)) keyed.set(ki, keysOf(k.ref))
    const keys = cat === 'container' ? keyed.get(ki) : null
    spots.push({ n, c: cat, x, y, ...(q.length ? { q } : {}), ...(m[4] === 1 ? { u: 1 as const } : {}), ...(keys ? { k: keys } : {}) })
  }
  if (!spots.some((s) => s.c === 'location')) return null
  const refs = (r.refs as { quests?: Record<string, { title?: unknown; name?: unknown }> } | undefined)?.quests ?? {}
  const quests: Record<string, string> = {}
  for (const [id, v] of Object.entries(refs)) if (/^Quest\.[A-Za-z]+\.[A-Z]+\d+$/.test(id) && v && typeof (v.title ?? v.name) === 'string') quests[id] = tidy(String(v.title ?? v.name))
  return { version: 1, map, name: tidy(String(r.name ?? map)), widthM: Math.round(widthM), spots, quests, fetchedAt: now.toISOString() }
}

/**
 * Reads which keys a kind of spot can hold, from the site's reference tables: the spot's loot table (or its
 * loot source's table), the entries that are keys, and each one's share of the table.
 */
function keyReader(refs: unknown): (ref: unknown) => AtlasSpot['k'] | null {
  const obj = (v: unknown): Record<string, unknown> => (v && typeof v === 'object' ? (v as Record<string, unknown>) : {})
  const all = obj(refs)
  const items = obj(all.items)
  const tables = obj(all.loot_tables)
  const sources = obj(all.loot_sources)
  return (ref) => {
    const r = obj(ref)
    const id = typeof r.id === 'string' ? r.id : null
    if (!id) return null
    const tableId = r.kind === 'loot_table' ? id : r.kind === 'loot_source' ? obj(sources[id]).table : null
    const entries = typeof tableId === 'string' ? obj(tables[tableId]).entries : null
    if (!Array.isArray(entries)) return null
    const out: [string, number][] = []
    for (const e of entries) {
      const item = typeof obj(e).item === 'string' ? (obj(e).item as string) : ''
      const share = Number(obj(e).share)
      const name = typeof obj(items[item]).name === 'string' ? tidy(obj(items[item]).name as string) : ''
      if (!name || !(share > 0) || share > 1 || !(/^ID_Key_/.test(item) || /\bkey$/i.test(name))) continue
      out.push([name.slice(0, 60), Math.round(share * 1000) / 10])
    }
    return out.length ? out.sort((a, b) => b[1] - a[1]).slice(0, MAX_KEYS) : null
  }
}
const MAX_KEYS = 6
const isKeys = (v: unknown) => v === undefined || (Array.isArray(v) && v.length > 0 && v.length <= MAX_KEYS && v.every((e) => Array.isArray(e) && e.length === 2 && typeof e[0] === 'string' && e[0].length <= 60 && typeof e[1] === 'number' && e[1] > 0 && e[1] <= 100))

/**
 * A copy of the place positions fetched by an older version of the app has no keys on its spots. They are
 * taken from the copy built into the app: onto the same spot when it is still there (within about 15 m),
 * else the built-in spot is added.
 */
export function withKeySpots(atlas: Atlas, from: Atlas | null | undefined): Atlas {
  if (!from || from.map !== atlas.map || atlas.spots.some((s) => s.k)) return atlas
  const src = from.spots.filter((s) => s.k)
  if (!src.length) return atlas
  const reach = 15 / atlas.widthM
  const left = new Set(src)
  const spots = atlas.spots.map((s) => {
    if (s.c !== 'container') return s
    let hit: AtlasSpot | null = null
    for (const o of left) if (o.n === s.n && !o.u === !s.u && Math.hypot(o.x - s.x, o.y - s.y) <= reach && (!hit || Math.hypot(o.x - s.x, o.y - s.y) < Math.hypot(hit.x - s.x, hit.y - s.y))) hit = o
    if (!hit) return s
    left.delete(hit)
    return { ...s, k: hit.k }
  })
  return { ...atlas, spots: [...spots, ...left] }
}

export const keyPct = (p: number) => `${p >= 10 ? Math.round(p) : Math.round(p * 10) / 10}%`

/**
 * How much a key spot matters. 'must': it can hold a silver, gold or named key at 5% or more, or keys are half
 * or more of what turns up there. 'maybe': a key is a small part of its loot.
 */
export function keyTier(s: AtlasSpot): 'must' | 'maybe' | null {
  if (!s.k?.length) return null
  const total = s.k.reduce((a, [, p]) => a + p, 0)
  return total >= 50 || s.k.some(([n, p]) => n !== 'Bronze Key' && p >= 5) ? 'must' : 'maybe'
}

/** "Silver Key 28%, Gold Key 10%, Abbott Room Key 8%". */
export const keysNote = (s: AtlasSpot, n = 4) => (s.k ?? []).slice(0, n).map(([name, p]) => `${name} ${keyPct(p)}`).join(', ')

export function isAtlas(v: unknown): v is Atlas {
  if (!v || typeof v !== 'object') return false
  const a = v as Record<string, unknown>
  return (
    a.version === 1 &&
    isAtlasMap(a.map) &&
    typeof a.name === 'string' &&
    typeof a.widthM === 'number' &&
    a.widthM > 0 &&
    typeof a.fetchedAt === 'string' &&
    !!a.quests &&
    typeof a.quests === 'object' &&
    Array.isArray(a.spots) &&
    a.spots.length <= 20_000 &&
    a.spots.every((s: unknown) => {
      const p = s as Record<string, unknown>
      return !!p && typeof p.n === 'string' && (ATLAS_CATS as readonly unknown[]).includes(p.c) && typeof p.x === 'number' && typeof p.y === 'number' && p.x >= 0 && p.x <= 1 && p.y >= 0 && p.y <= 1 && isKeys(p.k)
    })
  )
}

export function isAtlasBook(v: unknown): v is AtlasBook {
  if (!v || typeof v !== 'object') return false
  const b = v as Record<string, unknown>
  return b.version === 1 && !!b.maps && typeof b.maps === 'object' && Object.entries(b.maps as object).every(([k, a]) => isAtlasMap(k) && isAtlas(a) && a.map === k)
}

// --- Names ---------------------------------------------------------------------------------------

const norm = (s: string) => ` ${s.toLowerCase().replace(/[’']/g, '').replace(/\(.*?\)/g, ' ').replace(/[^a-z0-9]+/g, ' ').trim()} `

/** Our reference's names where the atlas spells a place another way. */
export const PLACE_ALIASES: Readonly<Record<string, string>> = {
  'star fort': 'Fusiliers Garrison',
  'sarlat': 'Sarlat Village',
  'mr sweets woodland retreat': "Mr Sweet's Woodland Residence",
  'mr sweets retreat': "Mr Sweet's Woodland Residence",
  'bellefontaine': 'Bellefontaine Village',
  'the gentle hand inn': 'The Gentle Hand',
  'gentle hand inn': 'The Gentle Hand',
  'varion quarry': 'Vairon Quarry',
  'well of stars': 'Well of Stars',
  'the well of stars': 'Well of Stars',
  'chapel of weeping virgins': 'Chapel Of Weeping Virgins',
  'dupont farrier farriers crossing': "Farrier's Crossing",
  'jacques bridge the bridge': 'Jacques Bridge',
  'the bridge': 'Jacques Bridge',
  'jacques bridge tower': 'Southern Bluff Watchtower',
  'piros convoy': "Piro's Convoy",
  'the pit': 'The Pit',
  'pit': 'The Pit',
}

/** Kinds of spot a word asks for ("towers", "balloons", "bosses", "locked doors"). */
export const CAT_WORDS: readonly (readonly [RegExp, AtlasCat, string?])[] = [
  [/\b(balloons?|extracts?|extractions?|exfils?|dirigibles?|ways? out)\b/, 'extract'],
  [/\b(bosses|boss|mini ?bosses?|elites?)\b/, 'boss'],
  [/\b(locked doors?|doors?|bronze doors?|silver doors?|gold doors?|key doors?)\b/, 'door'],
  [/\b(dungeons?|lifts?|underground|cellars?|entrances?)\b/, 'dungeon'],
  [/\b(spawns?|spawn points?|where (?:do )?(?:we|i|players?) spawn)\b/, 'spawn'],
  [/\b(traps?|mines?|explosives?)\b/, 'trap'],
]

/** A spot's name in plain words: balloons are "Balloon", doors say their key. */
export function spotLabel(s: AtlasSpot): string {
  if (s.c === 'extract') return 'Balloon'
  if (s.c === 'quest') return s.n.replace(/\s*\(quest objective\)\s*$/i, '')
  return s.n
}

/** The location named in the text: the atlas's name, a word-for-word match, or one of our aliases. */
export function locationNamed(atlas: Atlas, text: string): AtlasSpot | null {
  const q = norm(text)
  const locs = atlas.spots.filter((s) => s.c === 'location')
  let best: { s: AtlasSpot; len: number } | null = null
  for (const s of locs) {
    const n = norm(s.n)
    if (n.trim().length >= 3 && q.includes(n) && (!best || n.length > best.len)) best = { s, len: n.length }
  }
  if (best) return best.s
  for (const [alias, name] of Object.entries(PLACE_ALIASES)) {
    if (q.includes(` ${alias} `)) {
      const hit = locs.find((s) => norm(s.n) === norm(name))
      if (hit) return hit
    }
  }
  // Every word of a place's name, in any order ("the farm of garnier" is a stretch; "garniers windmill" is not).
  const scored = locs
    .map((s) => ({ s, w: norm(s.n).trim().split(' ').filter((w) => w.length > 3 && !['camp', 'tower', 'watchtower', 'village', 'house', 'farm', 'mill', 'bridge', 'barrel', 'cart'].includes(w)) }))
    .filter((x) => x.w.length && x.w.every((w) => q.includes(` ${w} `)))
    .sort((a, b) => b.w.length - a.w.length)
  return scored[0]?.s ?? null
}

/** Places of one kind whose names contain a word ("towers" → every "... Tower" and "... Watchtower"). */
export function locationsLike(atlas: Atlas, word: string): AtlasSpot[] {
  const w = word.toLowerCase().replace(/s$/, '')
  if (w.length < 4) return []
  return atlas.spots.filter((s) => s.c === 'location' && norm(s.n).includes(w))
}

// --- Where, in words -----------------------------------------------------------------------------

const COMPASS = ['north', 'north-east', 'east', 'south-east', 'south', 'south-west', 'west', 'north-west'] as const

/** Which part of the map: "the north-west", "the centre", "the south edge". */
export function regionWords(x: number, y: number): string {
  const ns = y < 0.36 ? 'north' : y > 0.64 ? 'south' : ''
  const ew = x < 0.36 ? 'west' : x > 0.64 ? 'east' : ''
  if (!ns && !ew) return 'the centre'
  return `the ${ns && ew ? `${ns}-${ew}` : ns || ew}`
}

/** Compass direction from a to b on a north-up map. */
export function bearing(a: { x: number; y: number }, b: { x: number; y: number }): string {
  const deg = (Math.atan2(b.x - a.x, -(b.y - a.y)) * 180) / Math.PI
  return COMPASS[Math.round(((deg + 360) % 360) / 45) % 8]
}

export const atlasMetres = (atlas: Atlas, a: { x: number; y: number }, b: { x: number; y: number }) => Math.hypot(b.x - a.x, b.y - a.y) * atlas.widthM

/** The nearest named place to a point (not the place itself). */
export function nearestLocation(atlas: Atlas, p: { x: number; y: number }, not?: AtlasSpot): AtlasSpot | null {
  let best: { s: AtlasSpot; d: number } | null = null
  for (const s of atlas.spots) {
    if (s.c !== 'location' || s === not || (not && s.n === not.n && s.x === not.x)) continue
    const d = Math.hypot(s.x - p.x, s.y - p.y)
    if (!best || d < best.d) best = { s, d }
  }
  return best?.s ?? null
}

/** The part of the atlas square the map's places cover (the rest is border), padded a little. */
export function playArea(atlas: Atlas): { x0: number; y0: number; x1: number; y1: number } {
  const pts = atlas.spots.filter((s) => s.c === 'location' || s.c === 'extract')
  if (!pts.length) return { x0: 0, y0: 0, x1: 1, y1: 1 }
  const xs = pts.map((p) => p.x)
  const ys = pts.map((p) => p.y)
  const [x0, x1, y0, y1] = [Math.min(...xs), Math.max(...xs), Math.min(...ys), Math.max(...ys)]
  const pad = Math.max(x1 - x0, y1 - y0) * 0.06
  return { x0: Math.max(0, x0 - pad), y0: Math.max(0, y0 - pad), x1: Math.min(1, x1 + pad), y1: Math.min(1, y1 + pad) }
}

/** Which part of the playable map a point is in. */
export function regionIn(atlas: Atlas, p: { x: number; y: number }): string {
  const a = playArea(atlas)
  return regionWords((p.x - a.x0) / Math.max(1e-6, a.x1 - a.x0), (p.y - a.y0) / Math.max(1e-6, a.y1 - a.y0))
}

/** "in the north-west, 120 m south of Pale Quarry" (or "at Pale Quarry" when it is that close). */
export function whereLine(atlas: Atlas, s: { x: number; y: number }, not?: AtlasSpot): string {
  const near = nearWords(atlas, s, not)
  const region = `in ${regionIn(atlas, s)}`
  return near ? `${region}, ${near}` : region
}

/** "at Pale Quarry", or "about 120 m south of Pale Quarry": the nearest named place (null when there is none). */
export function nearWords(atlas: Atlas, s: { x: number; y: number }, not?: AtlasSpot): string | null {
  const near = nearestLocation(atlas, s, not)
  if (!near) return null
  const m = atlasMetres(atlas, near, s)
  return m < 40 ? `at ${near.n}` : `about ${roundM(m)} m ${bearing(near, s)} of ${near.n}`
}

export const roundM = (m: number) => (m < 100 ? Math.round(m / 5) * 5 : Math.round(m / 10) * 10)

// --- Quests and items on the map ----------------------------------------------------------------

export interface QuestRef {
  readonly gameId?: string | null
  readonly name: string
  /** Places its steps name (our names), on this map. */
  readonly places: readonly string[]
}

/** Spots for a quest on this map: its objectives (by the game's quest id or title) and the places its steps name. */
export function questSpots(atlas: Atlas, quest: QuestRef): AtlasSpot[] {
  const ids = new Set<string>()
  if (quest.gameId) ids.add(quest.gameId)
  const title = norm(quest.name)
  for (const [id, t] of Object.entries(atlas.quests)) if (norm(t) === title) ids.add(id)
  const out: AtlasSpot[] = []
  // Once each: the same spot twice, or a named place right where an objective marker already is (about 15 m).
  const near = (a: AtlasSpot, b: AtlasSpot, d: number) => Math.abs(a.x - b.x) < d && Math.abs(a.y - b.y) < d
  const add = (s: AtlasSpot) => {
    if (!out.some((o) => (o.n === s.n && near(o, s, 0.004)) || (o.c !== s.c && near(o, s, 0.012)))) out.push(s)
  }
  for (const s of atlas.spots) if (s.q?.some((id) => ids.has(id)) && (s.c === 'quest' || s.c === 'location')) add(s)
  // Objectives the atlas names after the quest without an id ("Mushroom Hunting (quest objective)").
  for (const s of atlas.spots) if (s.c === 'quest' && norm(spotLabel(s)) === title) add(s)
  for (const p of quest.places) {
    const loc = locationNamed(atlas, p)
    if (loc) add(loc)
  }
  return out
}

/**
 * Spots for an item: gathering nodes named like it, and containers the catalogue says it comes from
 * ("Containers: Flour Sack 48%, Rotten Stump 41%").
 */
export function itemSpots(atlas: Atlas, item: string, where: string | null): { spots: AtlasSpot[]; from: string[] } {
  const want = norm(item)
  const nodes = atlas.spots.filter((s) => s.c === 'resource' && (norm(s.n) === want || norm(s.n).includes(want) || want.includes(norm(s.n))))
  const boxes = (where?.match(/containers?:\s*([^;]+)/i)?.[1] ?? '')
    .split(',')
    .map((x) => x.replace(/\s*[\d.]+%.*$/, '').trim())
    .filter(Boolean)
    .slice(0, 3)
  const cont = atlas.spots.filter((s) => s.c === 'container' && boxes.some((b) => norm(b) === norm(s.n)))
  return { spots: [...nodes, ...cont], from: [...(nodes.length ? [nodes[0].n] : []), ...boxes.filter((b) => cont.some((s) => norm(s.n) === norm(b)))] }
}

/** Named places with the most containers within reach (a rough loot score). */
export function lootiestPlaces(atlas: Atlas, n = 6): { spot: AtlasSpot; containers: number }[] {
  const boxes = atlas.spots.filter((s) => s.c === 'container' && !/pile of dirt|corpse|kindling/i.test(s.n))
  const r = 70 / atlas.widthM
  return atlas.spots
    .filter((s) => s.c === 'location')
    .map((spot) => ({ spot, containers: boxes.filter((b) => Math.hypot(b.x - spot.x, b.y - spot.y) < r).length }))
    .sort((a, b) => b.containers - a.containers)
    .slice(0, n)
}

// --- Lining a picture up with the atlas ----------------------------------------------------------

/** Picture = atlas × s + (tx, ty), in units of the picture's width (so y runs to the picture's height / width). */
export interface Align {
  readonly s: number
  readonly tx: number
  readonly ty: number
  /** How many places it was fitted from (0: assumed to be the whole map). */
  readonly n: number
  /** The fit's error in metres (null with fewer than three places). */
  readonly errM: number | null
  /** The site's own map picture: the same square as the place positions, so nothing needs lining up. */
  readonly exact?: true
}

/** How the site's own map picture sits on the atlas: exactly on it. */
export const EXACT_ALIGN: Align = { s: 1, tx: 0, ty: 0, n: 0, errM: 0, exact: true }

/** Whether places land where they belong on the picture (its own map picture, or two or more places lined up). */
export const linedUp = (al: Align | null | undefined): boolean => !!al && (al.exact === true || al.n >= 2)

/** Before any places line it up: the map square fitted in the middle of the picture. */
export function defaultAlign(aspect: number): Align {
  const r = aspect > 0 ? aspect : 1
  return r >= 1 ? { s: 1, tx: 0, ty: (r - 1) / 2, n: 0, errM: null } : { s: r, tx: (1 - r) / 2, ty: 0, n: 0, errM: null }
}

export interface Anchor {
  /** On the atlas (fractions of its square). */
  readonly a: { readonly x: number; readonly y: number }
  /** On the picture (fractions of its width and height). */
  readonly p: { readonly x: number; readonly y: number }
  readonly label?: string
}

/** The best scale and shift from places known on both (a far-off one is dropped when there are four or more). */
export function fitAlign(anchors: readonly Anchor[], aspect: number, widthM: number): Align {
  const r = aspect > 0 ? aspect : 1
  const pts = anchors.map((k) => ({ ax: k.a.x, ay: k.a.y, u: k.p.x, v: k.p.y * r }))
  if (!pts.length) return defaultAlign(r)
  const solve = (ps: typeof pts): Align => {
    const n = ps.length
    const mx = ps.reduce((s, p) => s + p.ax, 0) / n
    const my = ps.reduce((s, p) => s + p.ay, 0) / n
    const mu = ps.reduce((s, p) => s + p.u, 0) / n
    const mv = ps.reduce((s, p) => s + p.v, 0) / n
    let num = 0
    let den = 0
    for (const p of ps) {
      num += (p.ax - mx) * (p.u - mu) + (p.ay - my) * (p.v - mv)
      den += (p.ax - mx) ** 2 + (p.ay - my) ** 2
    }
    // One place (or places on top of each other): keep the picture's default scale, shift only.
    const s = n >= 2 && den > 1e-6 && num > 0 ? num / den : defaultAlign(r).s
    const tx = mu - s * mx
    const ty = mv - s * my
    const err = n >= 3 ? Math.sqrt(ps.reduce((e, p) => e + (s * p.ax + tx - p.u) ** 2 + (s * p.ay + ty - p.v) ** 2, 0) / n) / s : null
    return { s, tx, ty, n, errM: err === null ? null : Math.round(err * widthM) }
  }
  let fit = solve(pts)
  if (pts.length >= 4) {
    const res = pts.map((p) => Math.hypot(fit.s * p.ax + fit.tx - p.u, fit.s * p.ay + fit.ty - p.v))
    const worst = res.indexOf(Math.max(...res))
    const sorted = [...res].sort((a, b) => a - b)
    const median = sorted[Math.floor(sorted.length / 2)]
    if (res[worst] > Math.max(3 * median, 0.02)) fit = solve(pts.filter((_, i) => i !== worst))
  }
  return fit
}

/** An atlas point on the picture (fractions of the picture), and back. */
export const toPicture = (al: Align, aspect: number, p: { x: number; y: number }) => ({ x: al.s * p.x + al.tx, y: (al.s * p.y + al.ty) / (aspect > 0 ? aspect : 1) })
export const fromPicture = (al: Align, aspect: number, p: { x: number; y: number }) => ({ x: (p.x - al.tx) / al.s, y: (p.y * (aspect > 0 ? aspect : 1) - al.ty) / al.s })

/** The picture's width in metres, once lined up. */
export const pictureWidthM = (al: Align, atlas: Atlas) => Math.round(atlas.widthM / al.s)

/** Pins whose names are atlas places: each one ties the picture to the atlas. */
export function anchorsFrom(pins: readonly { label: string; x: number; y: number }[], atlas: Atlas): Anchor[] {
  const out: Anchor[] = []
  for (const p of pins) {
    const loc = locationNamed(atlas, p.label)
    // Only a pin named for the place, not one that merely mentions it ("2 players at the fort").
    if (loc && norm(p.label).length <= norm(loc.n).length + 8) out.push({ a: { x: loc.x, y: loc.y }, p: { x: p.x, y: p.y }, label: loc.n })
  }
  return out
}

/** Two far-apart named places, for lining a picture up with two clicks. */
export function linePair(atlas: Atlas): [AtlasSpot, AtlasSpot] | null {
  const locs = atlas.spots.filter((s) => s.c === 'location' && !s.u)
  let best: [AtlasSpot, AtlasSpot] | null = null
  let far = 0
  for (const a of locs)
    for (const b of locs) {
      const d = Math.hypot(a.x - b.x, a.y - b.y)
      if (d > far) {
        far = d
        best = [a, b]
      }
    }
  return best
}

/** The square of the atlas the plain map shows: the playable area, squared up. */
export function schematicFrame(atlas: Atlas): { x0: number; y0: number; side: number } {
  const a = playArea(atlas)
  const side = Math.min(1, Math.max(a.x1 - a.x0, a.y1 - a.y0) * 1.04)
  const cx = (a.x0 + a.x1) / 2
  const cy = (a.y0 + a.y1) / 2
  return { x0: Math.min(1 - side, Math.max(0, cx - side / 2)), y0: Math.min(1 - side, Math.max(0, cy - side / 2)), side }
}

/** The plain map's line-up with the atlas (it is drawn from the atlas, so it is exact). */
export function schematicAlign(atlas: Atlas): Align {
  const f = schematicFrame(atlas)
  return { s: 1 / f.side, tx: -f.x0 / f.side, ty: -f.y0 / f.side, n: 99, errM: 0 }
}

/** A plain map of the atlas for when the player has no picture: a dark square with a grid (places are drawn over it). */
export function schematicSvg(atlas: Atlas): string {
  const S = 1024
  const lines: string[] = []
  for (let i = 1; i < 8; i++) {
    const v = (S / 8) * i
    lines.push(`<line x1="${v}" y1="0" x2="${v}" y2="${S}"/><line x1="0" y1="${v}" x2="${S}" y2="${v}"/>`)
  }
  const letters = 'ABCDEFGH'
    .split('')
    .map((c, i) => `<text x="${(S / 8) * i + 6}" y="18">${c}</text><text x="6" y="${(S / 8) * i + 34}">${i + 1}</text>`)
    .join('')
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${S}" height="${S}" viewBox="0 0 ${S} ${S}"><rect width="${S}" height="${S}" fill="#1d2420"/><g stroke="#2f3a33" stroke-width="1">${lines.join('')}</g><g fill="#56665b" font-family="sans-serif" font-size="13">${letters}</g><text x="${S - 12}" y="${S - 14}" text-anchor="end" fill="#56665b" font-family="sans-serif" font-size="14">${atlas.name.replace(/[<&>]/g, '')} · plain map from the atlas's places</text></svg>`
}
