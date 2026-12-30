// A made-up HUD drawn in code for the tests: the health bar's make-up (bright line, dark red middle, bright line,
// nine ticks) and the steel armour bars above it, over a noisy brown scene. No game picture is used.

import type { Frame } from '../src/core/types.ts'

export interface BarScene {
  /** Width in pixels (16:9 when left out). */
  readonly w?: number
  readonly h?: number
  readonly pct?: number | null
  /** Armour bars filled (each 80 px at 1080p). */
  readonly plates?: number
  /** Left edge at 1080p. */
  readonly x?: number
  readonly t?: number
  readonly seed?: number
}

export function barFrame({ h = 720, pct = 100, plates = 0, x = 758, t = 0, seed = 1, w = Math.round((h * 16) / 9) }: BarScene = {}): Frame {
  const u = h / 1080
  const data = new Uint8ClampedArray(w * h * 4)
  let n = seed * 7919
  const rnd = () => ((n = (n * 1103515245 + 12345) & 0x7fffffff) >> 8) % 30
  // The colour at a point of the 1080p screen.
  const at = (X: number, Y: number): [number, number, number] | null => {
    if (pct !== null && Y >= 988 && Y < 1000 && X >= x && X < x + 402 * (pct / 100)) {
      const k = Y - 988
      const tick = (X - x) % 40 < 2 && X > x + 4
      if (k < 3) return [225, 50, 92]
      if (k >= 9) return [228, 108, 138]
      return tick ? [195, 22, 60] : [150, 2, 22]
    }
    if (plates > 0 && Y >= 968 && Y < 976 && X >= x && X < x + 80 * plates && Math.round(X - x) % 80 !== 0) return [130, 146, 150]
    if (((Y >= 986 && Y < 1002) || (Y >= 966 && Y < 978)) && X >= x - 2 && X < x + 404) return [14, 8, 8]
    return null
  }
  for (let y = 0; y < h; y++)
    for (let px = 0; px < w; px++) {
      const c = at((px + 0.5) / u, (y + 0.5) / u) ?? [70 + rnd(), 55 + rnd(), 42 + rnd()]
      const i = (y * w + px) * 4
      data[i] = c[0]
      data[i + 1] = c[1]
      data[i + 2] = c[2]
      data[i + 3] = 255
    }
  return { width: w, height: h, data, timestamp: t }
}
