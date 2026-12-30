// Where a view of a map (the in-game map as it is on screen now, at whatever
// zoom and pan) sits on a saved picture of the same map. Both are the game's
// own map art, so the match is the same picture at a different scale and
// position: normalised cross-correlation over a grid of points, every
// plausible scale on small copies first, the best candidates refined on
// larger ones. A match is used only when it is clearly better than the best
// placement anywhere else.

export interface Gray {
  readonly w: number
  readonly h: number
  /** Luminance 0..1, row by row. */
  readonly v: Float32Array
}

/** A view on a saved picture: saved = s · view + (tx, ty), in each one's pixels. */
export interface ViewFit {
  readonly s: number
  readonly tx: number
  readonly ty: number
  readonly ncc: number
  /** How much better than the best placement elsewhere. */
  readonly margin: number
}

/** Good enough to use. */
export const FIT_MIN = 0.8
export const FIT_MARGIN = 0.06

/** Luminance of RGBA pixels, scaled so the longer side is at most `maxSide`. */
export function grayOf(rgba: Uint8ClampedArray | Uint8Array, w: number, h: number, maxSide = 384): Gray {
  const k = Math.min(1, maxSide / Math.max(w, h))
  const W = Math.max(1, Math.round(w * k))
  const H = Math.max(1, Math.round(h * k))
  const v = new Float32Array(W * H)
  for (let y = 0; y < H; y++)
    for (let x = 0; x < W; x++) {
      // Box average over the source pixels this one covers.
      const x0 = Math.floor(x / k)
      const y0 = Math.floor(y / k)
      const x1 = Math.min(w, Math.max(x0 + 1, Math.floor((x + 1) / k)))
      const y1 = Math.min(h, Math.max(y0 + 1, Math.floor((y + 1) / k)))
      let s = 0
      let n = 0
      for (let yy = y0; yy < y1; yy += 1 + ((y1 - y0) >> 2))
        for (let xx = x0; xx < x1; xx += 1 + ((x1 - x0) >> 2)) {
          const i = (yy * w + xx) * 4
          s += (0.299 * rgba[i] + 0.587 * rgba[i + 1] + 0.114 * rgba[i + 2]) / 255
          n++
        }
      v[y * W + x] = n ? s / n : 0
    }
  return { w: W, h: H, v }
}

function half(g: Gray): Gray {
  const W = Math.max(1, g.w >> 1)
  const H = Math.max(1, g.h >> 1)
  const v = new Float32Array(W * H)
  for (let y = 0; y < H; y++)
    for (let x = 0; x < W; x++) {
      const a = (2 * y * g.w + 2 * x) | 0
      const b = Math.min(a + 1, g.v.length - 1)
      const c = Math.min(a + g.w, g.v.length - 1)
      const d = Math.min(c + 1, g.v.length - 1)
      v[y * W + x] = (g.v[a] + g.v[b] + g.v[c] + g.v[d]) / 4
    }
  return { w: W, h: H, v }
}

function sample(g: Gray, x: number, y: number): number {
  const fx = Math.min(g.w - 1.001, Math.max(0, x))
  const fy = Math.min(g.h - 1.001, Math.max(0, y))
  const x0 = Math.floor(fx)
  const y0 = Math.floor(fy)
  const tx = fx - x0
  const ty = fy - y0
  const i = y0 * g.w + x0
  return g.v[i] * (1 - tx) * (1 - ty) + g.v[i + 1] * tx * (1 - ty) + g.v[i + g.w] * (1 - tx) * ty + g.v[i + g.w + 1] * tx * ty
}

interface Template {
  readonly w: number
  readonly h: number
  readonly px: Int32Array
  readonly py: Int32Array
  /** Centred values and their norm. */
  readonly val: Float32Array
  readonly norm: number
}

/** The view resampled to a scale (level pixels per view pixel), as up to `max` grid points. */
function template(view: Gray, scale: number, max: number): Template | null {
  const W = Math.round(view.w * scale)
  const H = Math.round(view.h * scale)
  if (W < 6 || H < 6) return null
  const step = Math.max(1, Math.round(Math.sqrt((W * H) / max)))
  const xs: number[] = []
  const ys: number[] = []
  const vs: number[] = []
  for (let y = 0; y < H; y += step)
    for (let x = 0; x < W; x += step) {
      xs.push(x)
      ys.push(y)
      vs.push(sample(view, x / scale, y / scale))
    }
  const mean = vs.reduce((a, b) => a + b, 0) / vs.length
  let norm = 0
  const val = new Float32Array(vs.length)
  vs.forEach((v, i) => {
    val[i] = v - mean
    norm += val[i] * val[i]
  })
  if (norm < 1e-6) return null
  return { w: W, h: H, px: Int32Array.from(xs), py: Int32Array.from(ys), val, norm: Math.sqrt(norm) }
}

function ncc(t: Template, g: Gray, ox: number, oy: number): number {
  let sum = 0
  let sum2 = 0
  let dot = 0
  const n = t.val.length
  for (let i = 0; i < n; i++) {
    const x = ox + t.px[i]
    const y = oy + t.py[i]
    const v = x >= 0 && y >= 0 && x < g.w && y < g.h ? g.v[y * g.w + x] : 0
    sum += v
    sum2 += v * v
    dot += v * t.val[i]
  }
  const varG = sum2 - (sum * sum) / n
  return varG > 1e-9 ? dot / (Math.sqrt(varG) * t.norm) : -1
}

/**
 * Finds the view on the saved picture. `onStep` lets a caller keep a page responsive (await it).
 * Null when nothing matches well enough or the best match is not clearly the only one.
 */
export async function fitView(view: Gray, saved: Gray, onStep: () => Promise<void> | void = () => undefined): Promise<ViewFit | null> {
  const levels = [saved]
  while (Math.max(levels.at(-1)!.w, levels.at(-1)!.h) > 100) levels.push(half(levels.at(-1)!))
  const L = levels.length - 1
  const coarse = levels[L]
  const f = 2 ** L
  // Saved pixels per view pixel: from the view showing about the whole map to a seventh of it
  // (smaller views have too few points to tell places apart).
  const fitAll = Math.min(saved.w / view.w, saved.h / view.h)
  const sMin = fitAll * 0.15
  const sMax = fitAll * 1.15
  type Cand = { s: number; ox: number; oy: number; ncc: number }
  const all: Cand[] = []
  for (let s = sMin; s <= sMax; s *= 1.07) {
    const t = template(view, s / f, 260)
    if (!t) continue
    const mx = Math.round(t.w * 0.1)
    const my = Math.round(t.h * 0.1)
    let best: Cand | null = null
    for (let oy = -my; oy <= coarse.h - t.h + my; oy++)
      for (let ox = -mx; ox <= coarse.w - t.w + mx; ox++) {
        const v = ncc(t, coarse, ox, oy)
        if (!best || v > best.ncc) best = { s, ox, oy, ncc: v }
      }
    if (best) all.push(best)
    await onStep()
  }
  if (!all.length) return null
  all.sort((a, b) => b.ncc - a.ncc)
  // Refine the best few, level by level.
  let cands = all.slice(0, 4).map((c) => ({ ...c }))
  for (let l = L - 1; l >= 0; l--) {
    const g = levels[l]
    const fl = 2 ** l
    cands = cands.map((c) => {
      let best = { s: c.s, ox: c.ox * 2, oy: c.oy * 2, ncc: -2 }
      for (const ds of [0.97, 1, 1.03]) {
        const s = c.s * ds
        const t = template(view, s / fl, 1500)
        if (!t) continue
        for (let dy = -3; dy <= 3; dy++)
          for (let dx = -3; dx <= 3; dx++) {
            const v = ncc(t, g, c.ox * 2 + dx, c.oy * 2 + dy)
            if (v > best.ncc) best = { s, ox: c.ox * 2 + dx, oy: c.oy * 2 + dy, ncc: v }
          }
      }
      return best
    })
    cands.sort((a, b) => b.ncc - a.ncc)
    await onStep()
  }
  const b = cands[0]
  if (!b) return null
  // The margin on the coarse level: the winner against the best clearly different placement.
  // A rival is a placement somewhere else (the same spot at a neighbouring scale is the same answer).
  const centre = (c: { s: number; ox: number; oy: number }, k: number) => ({ x: c.ox / k + (view.w * c.s) / f / 2, y: c.oy / k + (view.h * c.s) / f / 2 })
  const bc = centre(b, f)
  const reach = Math.max(4, 0.3 * Math.min((view.w * b.s) / f, (view.h * b.s) / f))
  const near = (c: Cand) => {
    const cc = centre(c, 1)
    return Math.hypot(cc.x - bc.x, cc.y - bc.y) < reach
  }
  const own = all.filter(near).reduce((m, c) => Math.max(m, c.ncc), -1)
  const rival = all.filter((c) => !near(c)).reduce((m, c) => Math.max(m, c.ncc), -1)
  return { s: b.s, tx: b.ox, ty: b.oy, ncc: b.ncc, margin: own > -1 ? own - rival : 0 }
}

export const usableFit = (f: ViewFit | null): f is ViewFit => !!f && f.ncc >= FIT_MIN && f.margin >= FIT_MARGIN

/** A point of the view (view pixels) on the saved picture (saved pixels). */
export const onSaved = (f: ViewFit, x: number, y: number) => ({ x: f.s * x + f.tx, y: f.s * y + f.ty })
