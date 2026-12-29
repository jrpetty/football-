// A made-up stash screen drawn in code for the tests: slots of 84 px at 1080p with a dark gap and a lighter frame,
// simple shapes for items, corner marks on empty slots, and stack counts at the bottom right. No game picture.

import { SHAPES } from '../src/core/hunger/stackCount.ts'
import type { Frame } from '../src/core/types.ts'

export type Rgb = readonly [number, number, number]
/** A picture over a square from -1 to 1 both ways; null is see-through. */
export type Shape = (u: number, v: number) => Rgb | null
export interface StashSlot {
  readonly shape: Shape
  readonly count?: number
}
export interface StashScene {
  readonly h?: number
  readonly w?: number
  readonly cols?: number
  readonly rows?: number
  readonly slots: readonly (StashSlot | null)[]
  /** A dark box over part of the screen, in slots: left, top, width, height. */
  readonly tip?: readonly [number, number, number, number]
  readonly t?: number
}

export const GRID = { x: 57, y: 257, pitch: 84 }

/** The brightness (0..1) of a count at a point of its slot. */
function digit(count: number, X: number, Y: number): number {
  let right = 74
  for (const c of [...String(count)].reverse()) {
    const rows = SHAPES[Number(c)]
    const left = right + 2 - rows[0].length
    const v = Number(rows[Math.floor(Y) - 63]?.[Math.floor(X) - left] ?? 0)
    if (v) return v / 9
    right = left - 2
  }
  return 0
}

function slotAt(s: StashSlot | null, X: number, Y: number): Rgb {
  const edge = Math.min(X, Y, 84 - X, 84 - Y)
  if (edge < 3) return [15, 14, 14]
  if (edge < 5) return [46, 44, 42]
  if (!s) {
    const [cx, cy] = [Math.min(X, 84 - X) - 9, Math.min(Y, 84 - Y) - 9]
    return cx >= 0 && cy >= 0 && cx + cy < 7 ? [105, 104, 100] : [20, 19, 19]
  }
  const c = s.shape((X - 42) / 38, (Y - 42) / 38) ?? [22, 21, 20]
  const d = s.count && s.count > 1 ? digit(s.count, X, Y) : 0
  return [c[0] + (232 - c[0]) * d, c[1] + (232 - c[1]) * d, c[2] + (228 - c[2]) * d]
}

export function stashFrame({ h = 1080, w = Math.round((h * 16) / 9), cols = 10, rows = 5, slots, tip, t = 0 }: StashScene): Frame {
  const u = h / 1080
  const data = new Uint8ClampedArray(w * h * 4)
  let n = 7919
  const rnd = () => ((n = (n * 1103515245 + 12345) & 0x7fffffff) >> 8) % 7
  const at = (X: number, Y: number): Rgb | null => {
    const [gx, gy] = [(X - GRID.x) / GRID.pitch, (Y - GRID.y) / GRID.pitch]
    if (tip && gx >= tip[0] && gy >= tip[1] && gx < tip[0] + tip[2] && gy < tip[1] + tip[3]) return [16, 15, 15]
    const [c, r] = [Math.floor(gx), Math.floor(gy)]
    if (c < 0 || r < 0 || c >= cols || r >= rows) return null
    return slotAt(slots[r * cols + c] ?? null, (gx - c) * GRID.pitch, (gy - r) * GRID.pitch)
  }
  // Smaller screens are averaged from finer points, as a game's own scaling does.
  const fine = u === 1 ? 1 : 3
  for (let y = 0; y < h; y++)
    for (let x = 0; x < w; x++) {
      let [r, g, b, k] = [0, 0, 0, 0]
      for (let j = 0; j < fine; j++)
        for (let i = 0; i < fine; i++) {
          const c = at((x + (i + 0.5) / fine) / u, (y + (j + 0.5) / fine) / u)
          if (!c) continue
          r += c[0]
          g += c[1]
          b += c[2]
          k++
        }
      const p = (y * w + x) * 4
      const bg = 14 + rnd()
      const rest = fine * fine - k
      data[p] = (r + bg * rest) / (fine * fine)
      data[p + 1] = (g + bg * rest) / (fine * fine)
      data[p + 2] = (b + bg * rest) / (fine * fine)
      data[p + 3] = 255
    }
  return { width: w, height: h, data, timestamp: t }
}

/** Six simple pictures, each unlike the others. */
export const PICTURES: Readonly<Record<string, Shape>> = {
  Flour: (u, v) => (Math.hypot(u, v) < 0.8 ? (v < 0 ? [230, 220, 190] : [150, 120, 80]) : null),
  'Grey Ham': (u, v) => (Math.abs(u) < 0.8 && Math.abs(v) < 0.5 ? (u < 0 ? [170, 60, 60] : [220, 170, 160]) : null),
  Bezoar: (u, v) => (Math.abs(u) + Math.abs(v) < 0.85 ? (u * v > 0 ? [60, 150, 70] : [20, 60, 30]) : null),
  'Brown Betty': (u, v) => (Math.abs(u + v) < 0.25 && Math.abs(u - v) < 1.6 ? (u > 0 ? [120, 80, 40] : [70, 70, 80]) : null),
  'Crude Ampoule': (u, v) => (Math.abs(u) < 0.3 && Math.abs(v) < 0.85 ? (v > 0.3 ? [200, 40, 50] : [200, 210, 230]) : null),
  Ambrosia: (u, v) => {
    const r = Math.hypot(u, v)
    return r < 0.85 && r > 0.45 ? (u > 0 ? [240, 200, 60] : [140, 90, 20]) : null
  },
}

/** A picture as its file would be: 64 px, clear where there is nothing. */
export function pictureOf(shape: Shape, size = 64): { width: number; height: number; data: Uint8ClampedArray } {
  const data = new Uint8ClampedArray(size * size * 4)
  for (let y = 0; y < size; y++)
    for (let x = 0; x < size; x++) {
      const c = shape(((x + 0.5) / size) * 2 - 1, ((y + 0.5) / size) * 2 - 1)
      if (c) data.set([...c, 255], (y * size + x) * 4)
    }
  return { width: size, height: size, data }
}
