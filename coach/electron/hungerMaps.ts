// HUNGER maps built into the app: every map picture (the three maps and the fifteen levels under them) and
// the three maps' place positions, from hungermap.wiki, packed into the app by scripts/build-hunger-maps.py
// (build-assets/hunger-maps). Read only; nothing is fetched. The player's own picture, or a newer copy
// fetched from the site, is kept in their data folder and wins over these.

import { readFile, stat } from 'node:fs/promises'
import { join } from 'node:path'
import { ATLAS_MAPS, atlasFrom, isPictureMap, PICTURE_MAPS, type Atlas } from '../src/core/hunger/atlas.ts'
import { readTagBook, type TagBook } from './mapTags.ts'

/** What is built in: when it was made, which map pictures, and the place positions of the three maps. */
export interface HungerBundle {
  readonly madeAt: string
  readonly pictures: readonly string[]
  readonly atlases: Readonly<Record<string, Atlas>>
}

const MAX_PICTURE_BYTES = 30 * 1024 * 1024
const MAX_ATLAS_BYTES = 6_000_000
const isWebp = (b: Uint8Array) => b.byteLength > 64 && b[0] === 0x52 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x46 && b[8] === 0x57 && b[9] === 0x45 && b[10] === 0x42 && b[11] === 0x50
const isPng = (b: Uint8Array) => b.byteLength > 64 && b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47

/** The folder: SIGHTLINE_HUNGER_MAPS when set (tests; "off" for none), else inside the app. */
export function hungerMapsDir(appPath: string, env: NodeJS.ProcessEnv = process.env): string | null {
  const set = env.SIGHTLINE_HUNGER_MAPS
  if (set === 'off') return null
  return set || join(appPath, 'build-assets', 'hunger-maps')
}

/** What the folder holds (nothing when it is missing or not in the shape the script writes). */
export async function hungerBundle(dir: string | null): Promise<HungerBundle | null> {
  if (!dir) return null
  let manifest: unknown
  try {
    manifest = JSON.parse(await readFile(join(dir, 'manifest.json'), 'utf8'))
  } catch {
    return null
  }
  const m = manifest as { version?: unknown; madeAt?: unknown; pictures?: unknown; atlases?: unknown }
  if (!m || m.version !== 1 || typeof m.madeAt !== 'string' || Number.isNaN(Date.parse(m.madeAt))) return null
  const listed = m.pictures && typeof m.pictures === 'object' ? Object.keys(m.pictures) : []
  // Only the pictures that are there: one listed but missing would leave its map with none.
  const pictures: string[] = []
  for (const id of PICTURE_MAPS) if (listed.includes(id) && (await hasPicture(dir, id))) pictures.push(id)
  const atlases: Record<string, Atlas> = {}
  const wanted = Array.isArray(m.atlases) ? m.atlases : []
  for (const id of ATLAS_MAPS) {
    if (!wanted.includes(id)) continue
    try {
      const text = await readFile(join(dir, `${id}.json`), 'utf8')
      if (text.length > MAX_ATLAS_BYTES) continue
      const atlas = atlasFrom(JSON.parse(text), id, new Date(m.madeAt))
      if (atlas) atlases[id] = atlas
    } catch {
      // That map's positions are not built in: it still has its picture.
    }
  }
  return { madeAt: m.madeAt, pictures, atlases }
}

const hasPicture = async (dir: string, id: string): Promise<boolean> => {
  for (const ext of ['webp', 'png']) if ((await stat(join(dir, `${id}.${ext}`)).catch(() => null))?.isFile()) return true
  return false
}

/** One built-in map picture (WebP as the script writes it, or PNG), or null. */
export async function bundledPicture(dir: string | null, mapId: unknown): Promise<Uint8Array | null> {
  if (!dir || !isPictureMap(mapId)) return null
  for (const [ext, ok] of [['webp', isWebp], ['png', isPng]] as const) {
    const bytes = await readFile(join(dir, `${mapId}.${ext}`)).then((b) => new Uint8Array(b), () => null)
    if (bytes && bytes.byteLength <= MAX_PICTURE_BYTES && ok(bytes)) return bytes
  }
  return null
}

/** The site's tags for the tiles and files the bundle was built from (none when it was built without them). */
export async function bundleTags(dir: string | null): Promise<TagBook> {
  if (!dir) return {}
  try {
    const m = JSON.parse(await readFile(join(dir, 'manifest.json'), 'utf8')) as { version?: unknown; tags?: unknown }
    return m?.version === 1 ? readTagBook(m.tags) : {}
  } catch {
    return {}
  }
}
