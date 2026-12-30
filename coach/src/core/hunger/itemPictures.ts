// HUNGER item pictures: the icon of every item, from Hunger Codex's item list (a fan wiki whose robots.txt allows
// its item pages). Fetched only when the player asks, kept on their PC, never shipped with the app. This file
// reads the list page (pure, for tests); electron/itemPictures.ts fetches it and the pictures.

export const CODEX_ORIGIN = 'https://hunger-codex.com'
export const CODEX_ITEMS_URL = `${CODEX_ORIGIN}/items/`

export interface PictureEntry {
  /** The item's name as the site gives it. */
  readonly name: string
  /** The site's page for it (/items/<slug>/). */
  readonly slug: string
  /** The picture's file on this PC (from its path on the site, one flat name). */
  readonly file: string
  /** The picture's path on the site. */
  readonly path: string
}

export interface PictureIndex {
  readonly version: 1
  readonly madeAt: string
  readonly source: string
  readonly items: readonly PictureEntry[]
}

/** Only item pictures under /img/Items/, as PNG, plain names. */
export const PICTURE_PATH = /^\/img\/Items\/[A-Za-z0-9_/-]{1,160}\.png$/

/** "/img/Items/Ammo/T_UI_Item_Ammo_Refined.png" → "Ammo_T_UI_Item_Ammo_Refined.png". */
export function pictureFile(path: string): string {
  return path.replace(/^\/img\/Items\//, '').replace(/\//g, '_')
}

const ENTITIES: Record<string, string> = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ' }

export function decodeEntities(s: string): string {
  return s
    .replace(/&#(\d+);/g, (_, n: string) => String.fromCodePoint(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, n: string) => String.fromCodePoint(parseInt(n, 16)))
    .replace(/&([a-z]+);/gi, (m, n: string) => ENTITIES[n.toLowerCase()] ?? m)
}

/** Every item on the list page with its picture: a link to /items/<slug>/ holding the thumb and the name. */
export function picturesFromList(html: string): PictureEntry[] {
  const out: PictureEntry[] = []
  const seen = new Set<string>()
  const row = /<a[^>]*href="\/items\/([a-z0-9-]{1,120})\/"[^>]*>([\s\S]{0,1200}?)<\/a>/g
  for (let m = row.exec(html); m; m = row.exec(html)) {
    const [, slug, inner] = m
    const src = inner.match(/<img[^>]*src="([^"]+)"/)?.[1]
    const rawName = inner.match(/<span class="n">([\s\S]*?)<\/span>/)?.[1]
    if (!src || !rawName || !PICTURE_PATH.test(src) || seen.has(slug)) continue
    const name = decodeEntities(rawName.replace(/<[^>]*>/g, '')).replace(/\s+/g, ' ').trim()
    if (!name || name.length > 120) continue
    seen.add(slug)
    out.push({ name, slug, path: src, file: pictureFile(src) })
  }
  return out
}

export function isPictureIndex(v: unknown): v is PictureIndex {
  if (!v || typeof v !== 'object') return false
  const o = v as Record<string, unknown>
  return (
    o.version === 1 &&
    typeof o.madeAt === 'string' &&
    Array.isArray(o.items) &&
    o.items.every((e) => {
      const x = e as Record<string, unknown>
      return !!x && typeof x.name === 'string' && typeof x.slug === 'string' && typeof x.file === 'string' && typeof x.path === 'string' && PICTURE_PATH.test(x.path) && x.file === pictureFile(x.path)
    })
  )
}
