// The live map: when the in-game map is open, the frame is cropped to where
// the map is on the player's screen (a box they set once), giving the game's
// own map as it is now, and its luminance for finding it on a saved picture.
// Frames stay in memory: nothing here is written to disk.

import { grayOf, type Gray } from '../core/map/viewAlign.ts'

export interface Box {
  readonly x: number
  readonly y: number
  readonly w: number
  readonly h: number
}

export const WHOLE: Box = { x: 0, y: 0, w: 1, h: 1 }

/** "0.2,0.05,0.6,0.9" → a box of fractions of the frame (or null). */
export function parseBox(s: unknown): Box | null {
  const n = String(s ?? '')
    .split(/[ ,]+/)
    .map(Number)
  if (n.length !== 4 || n.some((v) => !Number.isFinite(v))) return null
  const [x, y, w, h] = n
  if (x < 0 || y < 0 || w < 0.05 || h < 0.05 || x + w > 1.001 || y + h > 1.001) return null
  return { x, y, w, h }
}

export const boxText = (b: Box) => [b.x, b.y, b.w, b.h].map((v) => v.toFixed(4)).join(',')

function canvas(w: number, h: number): { ctx: CanvasRenderingContext2D | OffscreenCanvasRenderingContext2D; toPng: () => Promise<Blob> } | null {
  if (typeof OffscreenCanvas === 'function') {
    const c = new OffscreenCanvas(w, h)
    const ctx = c.getContext('2d')
    return ctx ? { ctx, toPng: () => c.convertToBlob({ type: 'image/png' }) } : null
  }
  if (typeof document === 'undefined') return null
  const c = document.createElement('canvas')
  c.width = w
  c.height = h
  const ctx = c.getContext('2d')
  return ctx ? { ctx, toPng: () => new Promise((res, rej) => c.toBlob((b) => (b ? res(b) : rej(new Error('no png'))), 'image/png')) } : null
}

/** A frame (JPEG) cropped to the map's box: the picture, its size and its luminance. */
export async function cropFrame(jpeg: ArrayBuffer | Blob, box: Box): Promise<{ png: Blob; gray: Gray; w: number; h: number; rgba: { width: number; height: number; data: Uint8ClampedArray } } | null> {
  if (typeof createImageBitmap !== 'function') return null
  const bmp = await createImageBitmap(jpeg instanceof Blob ? jpeg : new Blob([jpeg], { type: 'image/jpeg' })).catch(() => null)
  if (!bmp) return null
  const sx = Math.round(box.x * bmp.width)
  const sy = Math.round(box.y * bmp.height)
  const w = Math.max(8, Math.round(box.w * bmp.width))
  const h = Math.max(8, Math.round(box.h * bmp.height))
  const c = canvas(w, h)
  if (!c) return null
  c.ctx.drawImage(bmp, sx, sy, w, h, 0, 0, w, h)
  bmp.close()
  const data = c.ctx.getImageData(0, 0, w, h).data
  return { png: await c.toPng(), gray: grayOf(data, w, h), w, h, rgba: { width: w, height: h, data } }
}

/** The luminance of a saved picture, for matching views onto it. */
export async function grayOfBlob(blob: Blob): Promise<Gray | null> {
  if (typeof createImageBitmap !== 'function') return null
  const bmp = await createImageBitmap(blob).catch(() => null)
  if (!bmp) return null
  const k = Math.min(1, 768 / Math.max(bmp.width, bmp.height))
  const w = Math.max(1, Math.round(bmp.width * k))
  const h = Math.max(1, Math.round(bmp.height * k))
  const c = canvas(w, h)
  if (!c) return null
  c.ctx.drawImage(bmp, 0, 0, w, h)
  bmp.close()
  return grayOf(c.ctx.getImageData(0, 0, w, h).data, w, h)
}

/** A frame or screenshot scaled down to at most `maxW` wide, as pixels (in memory only): for the scene print. */
export async function smallRgba(picture: ArrayBuffer | Blob, maxW = 480): Promise<{ width: number; height: number; data: Uint8ClampedArray } | null> {
  if (typeof createImageBitmap !== 'function') return null
  const bmp = await createImageBitmap(picture instanceof Blob ? picture : new Blob([picture], { type: 'image/jpeg' })).catch(() => null)
  if (!bmp) return null
  const k = Math.min(1, maxW / bmp.width)
  const w = Math.max(8, Math.round(bmp.width * k))
  const h = Math.max(8, Math.round(bmp.height * k))
  const c = canvas(w, h)
  if (!c) return null
  c.ctx.drawImage(bmp, 0, 0, w, h)
  bmp.close()
  return { width: w, height: h, data: c.ctx.getImageData(0, 0, w, h).data }
}
