// The map as it showed in the window, saved as a picture to share: the capture of the map box (the app's own
// window, never the game's screen) with a strip under it naming the map, the day and whose map art it is.

/** The capture with its strip; the strip's writing is sized for the capture's pixels (a 150% display gives 1.5×). */
export async function mapImageWithFooter(png: Uint8Array, cssWidth: number, left: string, right: string): Promise<Uint8Array> {
  const bmp = await createImageBitmap(new Blob([new Uint8Array(png)], { type: 'image/png' }))
  const { width: w, height: h } = bmp
  const k = cssWidth > 0 ? w / cssWidth : 1
  const foot = Math.round(30 * k)
  const c = document.createElement('canvas')
  c.width = w
  c.height = h + foot
  const g = c.getContext('2d')
  if (!g) throw new Error('No canvas.')
  g.fillStyle = '#0b0d10'
  g.fillRect(0, 0, c.width, c.height)
  g.drawImage(bmp, 0, 0)
  bmp.close()
  g.font = `${Math.round(12 * k)}px system-ui, "Segoe UI", sans-serif`
  g.textBaseline = 'middle'
  g.fillStyle = '#e6e8eb'
  g.textAlign = 'left'
  g.fillText(left, 10 * k, h + foot / 2, w * (right ? 0.5 : 0.95))
  if (right) {
    g.fillStyle = '#9aa3ad'
    g.textAlign = 'right'
    g.fillText(right, w - 10 * k, h + foot / 2, w * 0.46)
  }
  const blob = await new Promise<Blob | null>((done) => c.toBlob(done, 'image/png'))
  if (!blob) throw new Error('No picture.')
  return new Uint8Array(await blob.arrayBuffer())
}

/** A file name from a map's name and the day: "sombre-forest-2026-12-10". */
export function mapImageName(mapName: string, day: Date): string {
  return `${mapName.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'map'}-${day.toISOString().slice(0, 10)}`
}
