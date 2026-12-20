// Which version of each HUNGER map picture and place-position file the app has, as hungermap.wiki tags them
// (the ETag the site sends with every map tile and file), so that "Check for map updates" can ask the site
// whether a map changed without fetching it again: an unchanged tile answers 304, with nothing in it. The
// maps built into the app carry their tags in the bundle's manifest; a map fetched later keeps its own in
// the data folder. Only hungermap.wiki is asked, only when the player presses the button.

import { createHash } from 'node:crypto'
import { readFile, rename, writeFile } from 'node:fs/promises'
import { join } from 'node:path'
import { atlasUrl, isAtlasMap, isPictureMap, MAP_TILE_GRID, mapTileUrl, tileRows } from '../src/core/hunger/atlas.ts'

export interface MapTags {
  /** One per tile, row by row and left to right, as fetched. */
  readonly tiles?: readonly string[]
  readonly atlas?: string
}
export type TagBook = Readonly<Record<string, MapTags>>

const AGENT = 'SightlineCoach/1 (personal map helper)'
const AT_ONCE = 4

/** A tag as the site sends it, the same with or without compression (`W/"…"` and `"…"` name one version). */
export const plainTag = (t: string | null | undefined): string | null => {
  const s = (t ?? '').trim().replace(/^W\//, '')
  return /^"[\x21\x23-\x7e]{1,200}"$/.test(s) ? s : null
}
/** Tests: a file's tag is a hash of what is in it. */
export const fileTag = (b: Uint8Array): string => `"${createHash('sha1').update(b).digest('hex')}"`

const tileCount = (map: string) => {
  const [top, bottom] = tileRows(map)
  return (bottom - top) * MAP_TILE_GRID
}

/** Tags read from anywhere (the manifest, the saved file): only well-formed ones, for maps the app knows. */
export function readTagBook(raw: unknown): Record<string, MapTags> {
  const out: Record<string, MapTags> = {}
  if (!raw || typeof raw !== 'object') return out
  for (const [id, v] of Object.entries(raw as Record<string, unknown>)) {
    if (!isPictureMap(id) || !v || typeof v !== 'object') continue
    const t = v as { tiles?: unknown; atlas?: unknown }
    const tiles = Array.isArray(t.tiles) && t.tiles.length >= 1 && t.tiles.length <= 1024 && t.tiles.every((x) => typeof x === 'string' && plainTag(x) === x) ? (t.tiles as string[]) : undefined
    const atlas = isAtlasMap(id) && typeof t.atlas === 'string' && plainTag(t.atlas) === t.atlas ? t.atlas : undefined
    if (tiles || atlas) out[id] = { ...(tiles ? { tiles } : {}), ...(atlas ? { atlas } : {}) }
  }
  return out
}

/**
 * The tags of the maps fetched on this PC. A fetched picture's tile tags wait until the window has saved
 * that picture (a picture that could not be saved is not the version the tags name).
 */
export class MapTagStore {
  private book: Record<string, MapTags> | null = null
  private readonly held = new Map<string, { tiles: readonly string[]; at: number }>()
  private readonly file: string
  constructor(file: string) {
    this.file = file
  }

  async all(): Promise<TagBook> {
    if (!this.book) {
      try {
        const raw = JSON.parse(await readFile(this.file, 'utf8')) as { version?: unknown; maps?: unknown }
        this.book = raw?.version === 1 ? readTagBook(raw.maps) : {}
      } catch {
        this.book = {}
      }
    }
    return this.book
  }

  private async put(map: string, patch: MapTags): Promise<void> {
    const book = { ...(await this.all()) }
    book[map] = { ...book[map], ...patch }
    this.book = book
    const tmp = `${this.file}.${process.pid}.tmp`
    await writeFile(tmp, JSON.stringify({ version: 1, maps: book }))
    await rename(tmp, this.file)
  }

  /** A picture's tiles were fetched: their tags, held until it is saved. */
  holdTiles(map: string, tiles: readonly string[] | undefined): void {
    if (tiles?.length && tiles.every((t) => plainTag(t) === t)) this.held.set(map, { tiles, at: Date.now() })
    else this.held.delete(map)
  }

  /** The window saved a map's picture: the tags held for it (fetched in the last ten minutes) are its tags now. */
  async pictureSaved(map: string): Promise<void> {
    const h = this.held.get(map)
    this.held.delete(map)
    if (h && Date.now() - h.at < 10 * 60_000) await this.put(map, { tiles: h.tiles }).catch(() => undefined)
  }

  async atlasFetched(map: string, tag: string | null): Promise<void> {
    if (tag) await this.put(map, { atlas: tag }).catch(() => undefined)
  }
}

/** Where a map's picture and place positions came from, as the window knows: built in, fetched on this PC, or something else (the player's own screenshot, or none). */
export interface MapSource {
  readonly id: string
  readonly picture: 'built-in' | 'fetched' | 'other'
  readonly atlas: 'built-in' | 'fetched' | 'other'
}
/** Same as on the site, changed there, not known (no tags to ask with), not asked (not from the site), or not answered. */
export type Verdict = 'same' | 'changed' | 'unknown' | 'skipped' | 'failed'
export interface MapVerdict {
  readonly id: string
  readonly picture: Verdict
  readonly atlas: Verdict
}
export type CheckResult = { ok: true; maps: MapVerdict[] } | { ok: false; error: string }

/** Has this file changed on the site? 304 is no; 200 is yes; anything else is not answered. */
type Ask = (url: string, tag: string) => Promise<'same' | 'changed' | 'failed' | 'moved'>

function siteAsk(fetchImpl: typeof fetch): Ask {
  return async (url, tag) => {
    try {
      const res = await fetchImpl(url, { redirect: 'follow', signal: AbortSignal.timeout(20_000), headers: { 'if-none-match': tag, 'user-agent': AGENT } })
      await res.body?.cancel().catch(() => undefined)
      if (new URL(res.url || url).hostname !== 'hungermap.wiki') return 'moved'
      if (res.status === 304) return 'same'
      if (res.status === 200) return plainTag(res.headers.get('etag')) === tag ? 'same' : 'changed'
      // Gone from where it was: the site has changed its maps.
      if (res.status === 404 || res.status === 410) return 'changed'
      return 'failed'
    } catch {
      return 'failed'
    }
  }
}

/** Tests: the files in a folder stand in for the site; a file's tag is a hash of it. */
function localAsk(dir: string): Ask {
  return async (url, tag) => {
    const atlas = new URL(url).pathname.match(/^\/maps\/data\/([a-z-]+)\.json$/)
    if (!atlas) return 'failed'
    try {
      return fileTag(new Uint8Array(await readFile(join(dir, `${atlas[1]}.json`)))) === tag ? 'same' : 'changed'
    } catch {
      return 'changed'
    }
  }
}

/**
 * Ask the site, map by map, whether each picture and place-position file the app has is still the one it
 * serves. A picture is asked tile by tile (a few at a time) and stops at the first that changed.
 */
export async function checkMaps(
  sources: readonly MapSource[],
  tagsOf: (s: MapSource) => { picture?: MapTags; atlas?: MapTags },
  fetchImpl: typeof fetch = fetch,
  onMap?: (done: number, total: number) => void,
  /** Tests: the tags of the tiles in a folder, in the order they are fetched. */
  localTiles?: (map: string) => Promise<readonly string[] | null>,
): Promise<CheckResult> {
  const dir = process.env.SIGHTLINE_ATLAS_DIR
  const ask = dir ? localAsk(dir) : siteAsk(fetchImpl)
  const maps: MapVerdict[] = []
  let answered = 0
  let moved = false
  const list = sources.filter((s) => isPictureMap(s.id))
  for (const [n, s] of list.entries()) {
    const tags = tagsOf(s)
    let picture: Verdict = 'skipped'
    if (s.picture !== 'other') {
      const tiles = tags.picture?.tiles
      if (dir && localTiles && tiles) {
        const now = await localTiles(s.id)
        picture = now && now.length === tiles.length && now.every((t, i) => t === tiles[i]) ? 'same' : 'changed'
        answered++
      } else if (!tiles || tiles.length !== tileCount(s.id)) picture = 'unknown'
      else {
        const [top] = tileRows(s.id)
        let next = 0
        let found = 'same' as Verdict
        await Promise.all(
          Array.from({ length: AT_ONCE }, async () => {
            while (next < tiles.length && found === 'same') {
              const i = next++
              const a = await ask(mapTileUrl(s.id, i % MAP_TILE_GRID, top + Math.floor(i / MAP_TILE_GRID)), tiles[i])
              if (a === 'moved') moved = true
              if (a === 'changed') found = 'changed'
              else if (a !== 'same') found = 'failed'
              else answered++
            }
          }),
        )
        if (found !== 'failed') answered++
        picture = found
      }
    }
    let atlas: Verdict = 'skipped'
    if (isAtlasMap(s.id) && s.atlas !== 'other') {
      const tag = tags.atlas?.atlas
      if (!tag) atlas = 'unknown'
      else {
        const a = await ask(atlasUrl(s.id), tag)
        if (a === 'moved') moved = true
        atlas = a === 'same' || a === 'changed' ? a : 'failed'
        if (atlas !== 'failed') answered++
      }
    }
    maps.push({ id: s.id, picture, atlas })
    onMap?.(n + 1, list.length)
    if (moved) return { ok: false, error: 'The map files moved to another site; not followed.' }
    // Nothing answers at all: offline, or the site is down; the rest would go the same way.
    if (!answered && maps.some((m) => m.picture === 'failed' || m.atlas === 'failed')) return { ok: false, error: 'Could not reach hungermap.wiki (offline, or the site is down).' }
  }
  return { ok: true, maps }
}
