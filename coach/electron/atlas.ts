// HUNGER place positions from hungermap.wiki, a fan atlas built from the game's data. Only the three
// fixed map files can be fetched, only when the player asks, and the result is kept on this PC (the
// player's data folder; "Forget" deletes it). Nothing from the atlas ships with the app.

import { readFile } from 'node:fs/promises'
import { join } from 'node:path'
import { atlasFrom, atlasUrl, isAtlasBook, isAtlasMap, type Atlas } from '../src/core/hunger/atlas.ts'
import type { Storage } from './storage.ts'

const MAX_BYTES = 6_000_000

export async function fetchAtlas(storage: Storage, mapId: unknown, fetchImpl: typeof fetch = fetch): Promise<{ ok: true; atlas: Atlas } | { ok: false; error: string }> {
  if (!isAtlasMap(mapId)) return { ok: false, error: 'Unknown map.' }
  let raw: unknown
  try {
    // Tests read the same file from a folder instead of the site.
    const dir = process.env.SIGHTLINE_ATLAS_DIR
    if (dir) raw = JSON.parse(await readFile(join(dir, `${mapId}.json`), 'utf8'))
    else {
      const url = atlasUrl(mapId)
      const res = await fetchImpl(url, { redirect: 'follow', signal: AbortSignal.timeout(25_000), headers: { accept: 'application/json', 'user-agent': 'SightlineCoach/1 (personal map helper)' } })
      if (new URL(res.url || url).hostname !== 'hungermap.wiki') return { ok: false, error: 'The atlas moved to another site; not followed.' }
      if (!res.ok) return { ok: false, error: `hungermap.wiki answered ${res.status}.` }
      const text = await res.text()
      if (text.length > MAX_BYTES) return { ok: false, error: 'The atlas file was larger than expected; not used.' }
      raw = JSON.parse(text)
    }
  } catch {
    return { ok: false, error: 'Could not reach hungermap.wiki (offline, or the site is down).' }
  }
  const atlas = atlasFrom(raw, mapId)
  if (!atlas) return { ok: false, error: 'The atlas data was not in the shape the app knows (the site may have changed).' }
  const book = await storage.loadDoc('atlas', 'hunger')
  await storage.saveDoc('atlas', 'hunger', { version: 1, maps: { ...(isAtlasBook(book) ? book.maps : {}), [mapId]: atlas } })
  return { ok: true, atlas }
}
