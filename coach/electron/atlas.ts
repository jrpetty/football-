// HUNGER place positions and map pictures from hungermap.wiki, a fan atlas built from the game's data and
// map art. The app has them built in (electron/hungerMaps.ts); this fetches a newer copy. Only the three
// fixed map files, and the map tiles of those maps and the levels under them, can be fetched, only when
// the player asks, and the result is kept on this PC (the player's data folder; deleting it is one click).

import { readdir, readFile } from 'node:fs/promises'
import { join } from 'node:path'
import { atlasFrom, atlasUrl, isAtlasBook, isAtlasMap, isPictureMap, MAP_TILE_GRID, mapTileUrl, tileRows, type Atlas } from '../src/core/hunger/atlas.ts'
import { fileTag, plainTag, type MapTagStore } from './mapTags.ts'
import { readCapped } from './overhead.ts'
import type { Storage } from './storage.ts'

const MAX_BYTES = 6_000_000
const AGENT = 'SightlineCoach/1 (personal map helper)'
/** One tile is about 20 KB; anything near this is not a map tile. */
const MAX_TILE_BYTES = 1_000_000
/** Tiles fetched at once: light on the site. */
const AT_ONCE = 4

export async function fetchAtlas(storage: Storage, mapId: unknown, fetchImpl: typeof fetch = fetch, tags?: MapTagStore): Promise<{ ok: true; atlas: Atlas } | { ok: false; error: string }> {
  if (!isAtlasMap(mapId)) return { ok: false, error: 'Unknown map.' }
  let raw: unknown
  // The site's tag for this version of the file, to ask later whether it changed.
  let tag: string | null = null
  try {
    // Tests read the same file from a folder instead of the site.
    const dir = process.env.SIGHTLINE_ATLAS_DIR
    if (dir) {
      const bytes = new Uint8Array(await readFile(join(dir, `${mapId}.json`)))
      raw = JSON.parse(new TextDecoder().decode(bytes))
      tag = fileTag(bytes)
    } else {
      const url = atlasUrl(mapId)
      const res = await fetchImpl(url, { redirect: 'follow', signal: AbortSignal.timeout(25_000), headers: { accept: 'application/json', 'user-agent': AGENT } })
      if (new URL(res.url || url).hostname !== 'hungermap.wiki') return { ok: false, error: 'The atlas moved to another site; not followed.' }
      if (!res.ok) return { ok: false, error: `hungermap.wiki answered ${res.status}.` }
      const text = await res.text()
      if (text.length > MAX_BYTES) return { ok: false, error: 'The atlas file was larger than expected; not used.' }
      raw = JSON.parse(text)
      tag = plainTag(res.headers.get('etag'))
    }
  } catch {
    return { ok: false, error: 'Could not reach hungermap.wiki (offline, or the site is down).' }
  }
  const atlas = atlasFrom(raw, mapId)
  if (!atlas) return { ok: false, error: 'The atlas data was not in the shape the app knows (the site may have changed).' }
  const book = await storage.loadDoc('atlas', 'hunger')
  await storage.saveDoc('atlas', 'hunger', { version: 1, maps: { ...(isAtlasBook(book) ? book.maps : {}), [mapId]: atlas } })
  await tags?.atlasFetched(mapId, tag)
  return { ok: true, atlas }
}

/** A map picture's tiles, row by row and left to right: `cols` across and `rows` down, with the site's tag for each when it sent them all. */
export type MapTiles = { ok: true; cols: number; rows: number; tiles: Uint8Array[]; tags?: string[] } | { ok: false; error: string }

const isWebp = (b: Uint8Array) => b.byteLength > 12 && b[0] === 0x52 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x46 && b[8] === 0x57 && b[9] === 0x45 && b[10] === 0x42 && b[11] === 0x50
const isPng = (b: Uint8Array) => b.byteLength > 8 && b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47

/**
 * A map's picture as the site's tiles (row by row, left to right), on the player's click: 64 small images
 * for one of the three maps, 32 for a level under one, a few at a time, each from the same site and
 * checked to be an image. The window puts them together and keeps the picture on this PC; nothing is kept
 * here. All of them or none: a picture with holes would mislead.
 */
export async function fetchMapTiles(mapId: unknown, fetchImpl: typeof fetch = fetch): Promise<MapTiles> {
  if (!isPictureMap(mapId)) return { ok: false, error: 'Unknown map.' }
  // Tests read tiles from a folder instead of the site.
  const dir = process.env.SIGHTLINE_ATLAS_DIR
  if (dir) return localTiles(join(dir, `${mapId}-tiles`))
  const n = MAP_TILE_GRID
  const [top, bottom] = tileRows(mapId)
  const rows = bottom - top
  const tiles: (Uint8Array | null)[] = Array.from({ length: n * rows }, () => null)
  const tags: (string | null)[] = Array.from({ length: n * rows }, () => null)
  // Why it stopped early: one tile that cannot be had spoils the picture, so the rest are not asked for.
  let stop = null as 'moved' | 'missing' | 'lost' | null
  const drop = (res: Response) => res.body?.cancel().catch(() => undefined)
  const one = async (i: number): Promise<void> => {
    const url = mapTileUrl(mapId, i % n, top + Math.floor(i / n))
    // Twice at most: a dropped connection gets a second go.
    for (let go = 0; go < 2 && !stop; go++) {
      try {
        const res = await fetchImpl(url, { redirect: 'follow', signal: AbortSignal.timeout(20_000), headers: { accept: 'image/webp,image/*', 'user-agent': AGENT } })
        if (new URL(res.url || url).hostname !== 'hungermap.wiki') {
          stop = 'moved'
          await drop(res)
          return
        }
        if (res.status >= 400 && res.status < 500) {
          // Not there: asking again will not help.
          stop ??= 'missing'
          await drop(res)
          return
        }
        if (!res.ok || !(res.headers.get('content-type') ?? '').startsWith('image/')) {
          await drop(res)
          continue
        }
        const bytes = await readCapped(res, MAX_TILE_BYTES)
        if (bytes && (isWebp(bytes) || isPng(bytes))) {
          tiles[i] = bytes
          tags[i] = plainTag(res.headers.get('etag'))
          return
        }
      } catch {
        // Once more.
      }
    }
    stop ??= 'lost'
  }
  let next = 0
  await Promise.all(
    Array.from({ length: AT_ONCE }, async () => {
      while (next < tiles.length && !stop) await one(next++)
    }),
  )
  if (!stop && tiles.every((t) => t)) return { ok: true, cols: n, rows, tiles: tiles as Uint8Array[], ...(tags.every((t) => t) ? { tags: tags as string[] } : {}) }
  if (stop === 'moved') return { ok: false, error: 'The map picture moved to another site; not followed.' }
  if (stop === 'missing') return { ok: false, error: 'The map picture is not where the app expects it on hungermap.wiki (the site may have changed). Import a screenshot of the in-game map instead.' }
  if (!tiles.some((t) => t)) return { ok: false, error: 'Could not reach hungermap.wiki (offline, or the site is down).' }
  return { ok: false, error: 'Part of the map picture did not load; try again in a minute.' }
}

/** Tests: tiles named `<x>_<y>.png` or `.webp` in a folder, a full grid of them (columns across, rows down). */
async function localTiles(dir: string): Promise<MapTiles> {
  const shape = { ok: false as const, error: 'The map picture was not in the shape the app knows.' }
  try {
    const names = (await readdir(dir)).filter((f) => /^\d+_\d+\.(png|webp)$/.test(f))
    const at = names.map((f) => f.split(/[_.]/).map(Number))
    const cols = Math.max(0, ...at.map((p) => p[0] + 1))
    const rows = Math.max(0, ...at.map((p) => p[1] + 1))
    if (!cols || !rows || cols * rows !== names.length || cols > 32 || rows > 32) return shape
    const tiles: Uint8Array[] = []
    for (let y = 0; y < rows; y++)
      for (let x = 0; x < cols; x++) {
        const f = names.find((s) => s.startsWith(`${x}_${y}.`))
        if (!f) return shape
        const bytes = new Uint8Array(await readFile(join(dir, f)))
        if (!isWebp(bytes) && !isPng(bytes)) return shape
        tiles.push(bytes)
      }
    return { ok: true, cols, rows, tiles, tags: tiles.map(fileTag) }
  } catch {
    return { ok: false, error: 'Could not reach hungermap.wiki (offline, or the site is down).' }
  }
}

/** Tests: the tags of a map's tiles in the test folder, in the order they are fetched (null when there are none). */
export async function localTileTags(mapId: string): Promise<string[] | null> {
  const dir = process.env.SIGHTLINE_ATLAS_DIR
  if (!dir || !isPictureMap(mapId)) return null
  const r = await localTiles(join(dir, `${mapId}-tiles`))
  return r.ok ? (r.tags ?? null) : null
}
