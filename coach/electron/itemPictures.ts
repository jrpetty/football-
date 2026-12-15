// HUNGER item pictures from Hunger Codex, on the player's click: the item list page, then each distinct picture
// (about 460, a few at a time), each checked to be a small PNG from the same site. Kept in the player's data
// folder (knowledge/hunger.items); deleting them is one click. Nothing about the player is in the requests.

import { mkdir, readdir, readFile, rename, rm, writeFile } from 'node:fs/promises'
import { join } from 'node:path'
import { CODEX_ITEMS_URL, CODEX_ORIGIN, isPictureIndex, picturesFromList, type PictureIndex } from '../src/core/hunger/itemPictures.ts'
import { readCapped } from './overhead.ts'

const AGENT = 'SightlineCoach/1 (personal item helper)'
const MAX_PAGE = 4_000_000
const MAX_PICTURE = 400_000
const AT_ONCE = 4
const HOST = new URL(CODEX_ORIGIN).hostname

const isPng = (b: Uint8Array) => b.byteLength > 8 && b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47

export type PictureFetch = { ok: true; items: number; pictures: number; failed: number } | { ok: false; error: string }

export interface ItemPictures {
  readonly index: PictureIndex
  readonly files: Record<string, Uint8Array>
}

export async function fetchItemPictures(dir: string, fetchImpl: typeof fetch = fetch, onProgress?: (done: number, total: number) => void): Promise<PictureFetch> {
  // Tests read the list page and the pictures from a folder instead of the site.
  const fixture = process.env.SIGHTLINE_ITEMS_DIR
  let html: string
  try {
    if (fixture) html = await readFile(join(fixture, 'items.html'), 'utf8')
    else {
      const res = await fetchImpl(CODEX_ITEMS_URL, { redirect: 'follow', signal: AbortSignal.timeout(30_000), headers: { accept: 'text/html', 'user-agent': AGENT } })
      if (new URL(res.url || CODEX_ITEMS_URL).hostname !== HOST) return { ok: false, error: 'The item list moved to another site; not followed.' }
      if (!res.ok) return { ok: false, error: `hunger-codex.com answered ${res.status}.` }
      const bytes = await readCapped(res, MAX_PAGE)
      if (!bytes) return { ok: false, error: 'The item list was larger than expected; not used.' }
      html = new TextDecoder().decode(bytes)
    }
  } catch {
    return { ok: false, error: 'Could not reach hunger-codex.com (offline, or the site is down).' }
  }
  const items = picturesFromList(html)
  if (items.length < 20) return { ok: false, error: 'The item list was not in the shape the app knows (the site may have changed).' }
  const paths = [...new Map(items.map((i) => [i.file, i.path])).entries()]
  const tmp = `${dir}.part`
  await rm(tmp, { recursive: true, force: true })
  await mkdir(tmp, { recursive: true })
  let next = 0
  let done = 0
  const got = new Set<string>()
  const one = async (file: string, path: string): Promise<void> => {
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        let bytes: Uint8Array | null
        if (fixture) bytes = new Uint8Array(await readFile(join(fixture, file)))
        else {
          const url = `${CODEX_ORIGIN}${path}`
          const res = await fetchImpl(url, { redirect: 'follow', signal: AbortSignal.timeout(20_000), headers: { accept: 'image/png', 'user-agent': AGENT } })
          if (new URL(res.url || url).hostname !== HOST || !res.ok) {
            await res.body?.cancel().catch(() => undefined)
            return
          }
          bytes = await readCapped(res, MAX_PICTURE)
        }
        if (bytes && isPng(bytes)) {
          await writeFile(join(tmp, file), bytes)
          got.add(file)
        }
        return
      } catch {
        /* a second go */
      }
    }
  }
  await Promise.all(
    Array.from({ length: AT_ONCE }, async () => {
      while (next < paths.length) {
        const [file, path] = paths[next++]
        await one(file, path)
        onProgress?.(++done, paths.length)
      }
    }),
  )
  if (got.size < paths.length * 0.5) {
    await rm(tmp, { recursive: true, force: true })
    return { ok: false, error: `Only ${got.size} of ${paths.length} pictures came; nothing was kept. Try again later.` }
  }
  const index: PictureIndex = { version: 1, madeAt: new Date().toISOString(), source: CODEX_ITEMS_URL, items: items.filter((i) => got.has(i.file)) }
  await writeFile(join(tmp, 'index.json'), JSON.stringify(index))
  await rm(dir, { recursive: true, force: true })
  await mkdir(join(dir, '..'), { recursive: true })
  await rename(tmp, dir)
  return { ok: true, items: index.items.length, pictures: got.size, failed: paths.length - got.size }
}

/** The pictures kept on this PC, or null when there are none. */
export async function loadItemPictures(dir: string): Promise<ItemPictures | null> {
  try {
    const index: unknown = JSON.parse(await readFile(join(dir, 'index.json'), 'utf8'))
    if (!isPictureIndex(index)) return null
    const names = new Set(await readdir(dir))
    const files: Record<string, Uint8Array> = {}
    for (const file of new Set(index.items.map((i) => i.file))) {
      if (!names.has(file)) continue
      const b = new Uint8Array(await readFile(join(dir, file)))
      if (isPng(b) && b.byteLength <= MAX_PICTURE) files[file] = b
    }
    return { index, files }
  } catch {
    return null
  }
}

export async function deleteItemPictures(dir: string): Promise<void> {
  await rm(dir, { recursive: true, force: true })
}
