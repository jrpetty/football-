// HUNGER: finds the stash's item grid on the player's screen, so no box has to be drawn. The slots are square, all
// the same size, and between two of them there is a thin dark gap with a lighter frame on each side. Looking for
// gaps at one even spacing, across and down, gives the grid's place, its columns and its rows. Pure; nothing kept.
// Fail closed: no regular run of gaps, no grid.

import type { Grid, Rgba } from './iconMatch.ts'

/** One slot's pitch at 1080p, as measured on the stash screen, and how far a different size may be from it. */
const PITCH = 84 / 1080
const SPREAD = 0.14

const lumOf = (img: Rgba): Float32Array => {
  const out = new Float32Array(img.width * img.height)
  for (let i = 0, p = 0; i < out.length; i++, p += 4) out[i] = 0.299 * img.data[p] + 0.587 * img.data[p + 1] + 0.114 * img.data[p + 2]
  return out
}

/** How much a line of pixels is a gap: darker than what is a few pixels to both sides (0 when not). */
const dip = (l: Float32Array, i: number, a: number, b: number): number => Math.max(-8, Math.min(22, Math.min(Math.max(l[i - a], l[i - b]), Math.max(l[i + a], l[i + b])) - l[i]))

interface Lattice {
  readonly p: number
  readonly at: number
  readonly score: number
}

/** How well an even spacing and start catch the gaps. Between two pixels, both count by how near they are. */
function catches(profiles: readonly Float32Array[], p: number, at: number, len: number): number {
  let s = 0
  for (const f of profiles)
    for (let x = at; x < len - 1; x += p) {
      const i = Math.floor(x)
      const t = x - i
      s += Math.max(0, Math.min(12, f[i] * (1 - t) + f[i + 1] * t - 2.5))
    }
  return s
}

/** The even spacing and start that catches the most gap in a set of profiles, to a fraction of a pixel. */
function lattice(profiles: readonly Float32Array[], pitches: readonly number[]): Lattice | null {
  const len = profiles[0]?.length ?? 0
  if (!len) return null
  let best: Lattice = { p: 0, at: 0, score: -1 }
  const consider = (p: number, at: number) => {
    if (at < 0) return
    const score = catches(profiles, p, at, len)
    if (score > best.score) best = { p, at, score }
  }
  for (const p of pitches) for (let at = 0; at < p; at++) consider(p, at)
  const near = best
  for (let dp = -0.24; dp <= 0.24; dp += 0.04) for (let da = -3; da <= 3; da += 0.25) consider(near.p + dp, near.at + da)
  return best.score > 0 ? best : null
}

/** The largest item grid on the picture (at least `minCols` × `minRows` slots), or null. */
export function findGrid(img: Rgba, { minCols = 6, minRows = 3 }: { minCols?: number; minRows?: number } = {}): Grid | null {
  const { width: w, height: h } = img
  if (h < 500) return null
  const l = lumOf(img)
  const u = h / 1080
  const a = Math.max(2, Math.round(4 * u))
  const b = Math.max(a + 1, Math.round(6 * u))
  const step = Math.max(1, Math.round(2 * u))
  // Bands half a slot high: in each, how much every column is a gap.
  const band = Math.round((PITCH * h) / 2)
  const cols: Float32Array[] = []
  for (let y = Math.round(h * 0.08); y + band < h * 0.97; y += band) {
    const f = new Float32Array(w)
    let n = 0
    for (let yy = y; yy < y + band; yy += step) {
      n++
      for (let x = b; x < w - b; x++) f[x] += dip(l, yy * w + x, a, b)
    }
    for (let x = 0; x < w; x++) f[x] /= n
    cols.push(f)
  }
  const pitches: number[] = []
  for (let p = PITCH * h * (1 - SPREAD); p <= PITCH * h * (1 + SPREAD); p += 0.25) pitches.push(p)
  const lx = lattice(cols, pitches)
  if (!lx) return null
  const nx = Math.floor((w - lx.at) / lx.p)
  // For every row of pixels and every column of the grid: how much it is a gap across that slot.
  const rows: Float32Array[] = []
  for (let i = 0; i < nx; i++) {
    const x0 = Math.round(lx.at + i * lx.p + lx.p * 0.15)
    const x1 = Math.round(lx.at + i * lx.p + lx.p * 0.85)
    const f = new Float32Array(h)
    for (let y = b; y < h - b; y++) {
      let s = 0
      let n = 0
      for (let x = x0; x < Math.min(w, x1); x += step) {
        n++
        s += dip(l, y * w + x, a * w, b * w)
      }
      f[y] = n ? s / n : 0
    }
    rows.push(f)
  }
  const ly = lattice(rows, [-0.5, -0.25, 0, 0.25, 0.5].map((d) => lx.p + d))
  if (!ly) return null
  const ny = Math.floor((h - ly.at) / ly.p)
  // A slot is there when a gap runs along at least one of its sides both ways.
  const gapX = (i: number, j: number) => {
    const x = lx.at + i * lx.p
    const y0 = Math.round(ly.at + j * ly.p + ly.p * 0.12)
    const y1 = Math.round(ly.at + j * ly.p + ly.p * 0.88)
    let best = 0
    for (const dx of [-1, 0, 1]) {
      const c = Math.round(x) + dx
      if (c < b || c >= w - b) continue
      let s = 0
      let n = 0
      for (let y = y0; y < Math.min(h, y1); y += step) {
        n++
        s += dip(l, y * w + c, a, b)
      }
      best = Math.max(best, n ? s / n : 0)
    }
    return best >= 3.2
  }
  const gapY = (i: number, j: number) => {
    const y = Math.round(ly.at + j * ly.p)
    const f = rows[i]
    return !!f && Math.max(f[y - 1] ?? 0, f[y] ?? 0, f[y + 1] ?? 0) >= 3.2
  }
  const has: boolean[][] = []
  for (let j = 0; j < ny; j++) has.push(Array.from({ length: nx }, (_, i) => (gapX(i, j) || gapX(i + 1, j)) && (gapY(i, j) || gapY(i, j + 1))))
  // The biggest full block of slots. Empty slots come last in the game and are drawn faintly: a few may be missed there.
  let best: { i: number; j: number; c: number; r: number } | null = null
  for (let j = 0; j < ny; j++)
    for (let i = 0; i < nx; i++)
      for (let r = minRows; j + r <= ny; r++)
        for (let c = minCols; i + c <= nx; c++) {
          if (best && c * r <= best.c * best.r) continue
          let on = 0
          for (let q = j; q < j + r; q++) for (let k = i; k < i + c; k++) if (has[q][k]) on++
          const edge = (cells: [number, number][], share: number) => cells.filter(([k, q]) => has[q][k]).length >= cells.length * share
          const col = (k: number) => Array.from({ length: r }, (_, q) => [k, j + q] as [number, number])
          const row = (q: number) => Array.from({ length: c }, (_, k) => [i + k, q] as [number, number])
          if (on >= c * r * 0.88 && edge(col(i), 0.75) && edge(col(i + c - 1), 0.5) && edge(row(j), 0.75) && edge(row(j + r - 1), 0.5)) best = { i, j, c, r }
        }
  if (!best) return null
  return { x: lx.at + best.i * lx.p, y: ly.at + best.j * ly.p, w: best.c * lx.p, h: best.r * ly.p, cols: best.c, rows: best.r }
}
