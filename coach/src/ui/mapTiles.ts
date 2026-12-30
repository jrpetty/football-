// HUNGER: a map picture put together from the fan atlas's tiles (row by row, left to right), as one
// image for the Map tab to keep on this PC. Done here, in the window, where images can be decoded.

/** The image type of PNG or WebP bytes (WebP when it is not a PNG). */
export const imageType = (b: Uint8Array) => (b[0] === 0x89 && b[1] === 0x50 ? 'image/png' : 'image/webp')

/**
 * The tiles as one picture (`cols` across, `rows` down), or null when they are not a full grid of
 * same-sized square images. Kept as WebP (about 1.6 MB for one of the three maps, 0.7 MB for a level,
 * against about 9 MB and 4.5 MB as PNG); a window that cannot write WebP gives a PNG instead.
 */
export async function stitchTiles(tiles: readonly Uint8Array[], cols: number, rows: number): Promise<Blob | null> {
  const ok = (n: number) => Number.isInteger(n) && n >= 1 && n <= 32
  if (!ok(cols) || !ok(rows) || tiles.length !== cols * rows) return null
  if (typeof createImageBitmap !== 'function' || typeof OffscreenCanvas !== 'function') return null
  const settled = await Promise.allSettled(tiles.map((t) => createImageBitmap(new Blob([new Uint8Array(t)], { type: imageType(t) }))))
  const bitmaps = settled.flatMap((r) => (r.status === 'fulfilled' ? [r.value] : []))
  try {
    if (bitmaps.length !== tiles.length) return null
    const size = bitmaps[0].width
    if (!size || size > 1024 || bitmaps.some((b) => b.width !== size || b.height !== size)) return null
    const canvas = new OffscreenCanvas(size * cols, size * rows)
    const g = canvas.getContext('2d')
    if (!g) return null
    bitmaps.forEach((b, i) => g.drawImage(b, (i % cols) * size, Math.floor(i / cols) * size))
    return await canvas.convertToBlob({ type: 'image/webp', quality: 0.9 })
  } finally {
    for (const b of bitmaps) b.close()
  }
}
