// HUNGER: a map picture put together from the fan atlas's tiles (row by row, left to right), as one
// PNG for the Map tab to keep on this PC. Done here, in the window, where images can be decoded.

const typeOf = (b: Uint8Array) => (b[0] === 0x89 && b[1] === 0x50 ? 'image/png' : 'image/webp')

/** The tiles as one square PNG, or null when they are not a square grid of same-sized square images. */
export async function stitchTiles(tiles: readonly Uint8Array[], grid: number): Promise<Blob | null> {
  if (!Number.isInteger(grid) || grid < 1 || grid > 32 || tiles.length !== grid * grid) return null
  if (typeof createImageBitmap !== 'function' || typeof OffscreenCanvas !== 'function') return null
  const settled = await Promise.allSettled(tiles.map((t) => createImageBitmap(new Blob([new Uint8Array(t)], { type: typeOf(t) }))))
  const bitmaps = settled.flatMap((r) => (r.status === 'fulfilled' ? [r.value] : []))
  try {
    if (bitmaps.length !== tiles.length) return null
    const size = bitmaps[0].width
    if (!size || size > 1024 || bitmaps.some((b) => b.width !== size || b.height !== size)) return null
    const canvas = new OffscreenCanvas(size * grid, size * grid)
    const g = canvas.getContext('2d')
    if (!g) return null
    bitmaps.forEach((b, i) => g.drawImage(b, (i % grid) * size, Math.floor(i / grid) * size))
    return await canvas.convertToBlob({ type: 'image/png' })
  } finally {
    for (const b of bitmaps) b.close()
  }
}
