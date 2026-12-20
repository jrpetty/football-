// Recognising where you are from the game view. A "scene print" is a few hundred numbers describing what the
// screen looks like (the directions of edges across a grid, and coarse colour): never a picture, and it cannot
// be turned back into one. Prints are learnt with a position (from your own marker on the in-game map, from a
// spot you click, or between two marker readings), and a new view is placed by finding the prints it looks most
// like and checking they agree on where that is. It only ever places YOU: nothing here looks for other players.

export interface Rgba {
  readonly width: number
  readonly height: number
  readonly data: Uint8ClampedArray | Uint8Array
}

/** The part of the screen used (fractions): the middle band, without the HUD strips and the weapon in your hands. */
export const SCENE_CROP = { x0: 0.04, x1: 0.96, y0: 0.1, y1: 0.72 } as const
const W = 160
const H = 64
const CELL = 16
export const COLS = W / CELL // 10
export const ROWS = H / CELL // 4
export const BINS = 6
export const G_LEN = COLS * ROWS * BINS // 240
const CCOLS = 5
const CROWS = 2
export const C_LEN = CCOLS * CROWS * 3 // 30
export const PRINT_LEN = G_LEN + C_LEN
/** How far (in grid columns) a view may be turned left or right and still be compared. */
const MAX_SHIFT = 3

export interface ScenePrint {
  /** Edge directions per cell (each cell scaled to length 255), then coarse colour. */
  readonly v: Uint8Array
  /** How much detail the view has (0 flat .. 1 busy): flat or black screens are not prints. */
  readonly detail: number
}

/** The print of a frame (any size, RGBA). Null when the view is too flat or dark to describe (loading, black). */
export function scenePrintOf(img: Rgba): ScenePrint | null {
  const { width: iw, height: ih, data } = img
  if (iw < 64 || ih < 48 || data.length < iw * ih * 4) return null
  const sx0 = SCENE_CROP.x0 * iw
  const sy0 = SCENE_CROP.y0 * ih
  const sw = (SCENE_CROP.x1 - SCENE_CROP.x0) * iw
  const sh = (SCENE_CROP.y1 - SCENE_CROP.y0) * ih
  // Box-average down to W×H: luminance and colour.
  const lum = new Float32Array(W * H)
  const col = new Float32Array(W * H * 3)
  for (let y = 0; y < H; y++) {
    const ya = Math.floor(sy0 + (y / H) * sh)
    const yb = Math.max(ya + 1, Math.floor(sy0 + ((y + 1) / H) * sh))
    for (let x = 0; x < W; x++) {
      const xa = Math.floor(sx0 + (x / W) * sw)
      const xb = Math.max(xa + 1, Math.floor(sx0 + ((x + 1) / W) * sw))
      const stepY = Math.max(1, Math.floor((yb - ya) / 3))
      const stepX = Math.max(1, Math.floor((xb - xa) / 3))
      let r = 0
      let g = 0
      let b = 0
      let n = 0
      for (let yy = ya; yy < yb && yy < ih; yy += stepY)
        for (let xx = xa; xx < xb && xx < iw; xx += stepX) {
          const i = (yy * iw + xx) * 4
          r += data[i]!
          g += data[i + 1]!
          b += data[i + 2]!
          n++
        }
      if (!n) continue
      const o = y * W + x
      col[o * 3] = r / n
      col[o * 3 + 1] = g / n
      col[o * 3 + 2] = b / n
      lum[o] = (0.299 * r + 0.587 * g + 0.114 * b) / n
    }
  }
  // Edge directions per cell (direction without sign, shared between the two nearest bins).
  const hist = new Float32Array(G_LEN)
  let energy = 0
  for (let y = 1; y < H - 1; y++)
    for (let x = 1; x < W - 1; x++) {
      const gx = lum[y * W + x + 1]! - lum[y * W + x - 1]!
      const gy = lum[(y + 1) * W + x]! - lum[(y - 1) * W + x]!
      const mag = Math.hypot(gx, gy)
      if (mag < 2) continue
      energy += mag
      let a = Math.atan2(gy, gx)
      if (a < 0) a += Math.PI
      const f = (a / Math.PI) * BINS
      const b0 = Math.floor(f) % BINS
      const b1 = (b0 + 1) % BINS
      const t = f - Math.floor(f)
      // Shared between the four nearest cells, so a small turn of the head moves the numbers a little, not a lot.
      const fx = x / CELL - 0.5
      const fy = y / CELL - 0.5
      const cx = Math.floor(fx)
      const cy = Math.floor(fy)
      const wx = fx - cx
      const wy = fy - cy
      for (let dy = 0; dy <= 1; dy++)
        for (let dx = 0; dx <= 1; dx++) {
          const c = cx + dx
          const r = cy + dy
          if (c < 0 || c >= COLS || r < 0 || r >= ROWS) continue
          const w = mag * (dx ? wx : 1 - wx) * (dy ? wy : 1 - wy)
          const cell = (r * COLS + c) * BINS
          hist[cell + b0] += w * (1 - t)
          hist[cell + b1] += w * t
        }
    }
  const detail = Math.min(1, energy / (W * H * 12))
  if (detail < 0.03) return null
  const v = new Uint8Array(PRINT_LEN)
  for (let c = 0; c < COLS * ROWS; c++) {
    let n = 0
    for (let b = 0; b < BINS; b++) n += hist[c * BINS + b]! ** 2
    n = Math.sqrt(n)
    // A cell with next to no edges (sky, fog) stays empty: that emptiness is part of the print.
    if (n < CELL * CELL * 0.6) continue
    for (let b = 0; b < BINS; b++) v[c * BINS + b] = Math.round(Math.min(1, hist[c * BINS + b]! / n) * 255)
  }
  // Coarse colour: each block's share of red, green and blue, so brightness (time of day) matters less.
  const bw = W / CCOLS
  const bh = H / CROWS
  for (let cy = 0; cy < CROWS; cy++)
    for (let cx = 0; cx < CCOLS; cx++) {
      let r = 0
      let g = 0
      let b = 0
      for (let y = cy * bh; y < (cy + 1) * bh; y++)
        for (let x = cx * bw; x < (cx + 1) * bw; x++) {
          const o = (y * W + x) * 3
          r += col[o]!
          g += col[o + 1]!
          b += col[o + 2]!
        }
      const s = r + g + b || 1
      const o = G_LEN + (cy * CCOLS + cx) * 3
      v[o] = Math.round((r / s) * 255)
      v[o + 1] = Math.round((g / s) * 255)
      v[o + 2] = Math.round((b / s) * 255)
    }
  return { v, detail }
}

/** How alike two prints are (0..1), letting one be turned a little left or right of the other. */
export function sceneLike(a: Uint8Array, b: Uint8Array): number {
  let best = 0
  for (let s = -MAX_SHIFT; s <= MAX_SHIFT; s++) {
    let dot = 0
    let na = 0
    let nb = 0
    for (let r = 0; r < ROWS; r++)
      for (let c = Math.max(0, s); c < Math.min(COLS, COLS + s); c++) {
        const oa = (r * COLS + c) * BINS
        const ob = (r * COLS + c - s) * BINS
        for (let k = 0; k < BINS; k++) {
          const x = a[oa + k]!
          const y = b[ob + k]!
          dot += x * y
          na += x * x
          nb += y * y
        }
      }
    if (!na || !nb) continue
    const overlap = (COLS - Math.abs(s)) / COLS
    const sim = (dot / Math.sqrt(na * nb)) * (0.9 + 0.1 * overlap)
    if (sim > best) best = sim
  }
  let cd = 0
  for (let i = G_LEN; i < PRINT_LEN; i++) cd += Math.abs(a[i]! - b[i]!)
  const colour = Math.max(0, 1 - cd / (C_LEN * 40))
  return best * 0.85 + colour * 0.15
}

// --- The library ---------------------------------------------------------------------------------

export type SceneSource = 'fix' | 'path' | 'taught'

export interface Scene {
  readonly id: string
  readonly map: string
  /** Where it was seen: atlas fractions (space 'a') or fractions of your own map picture ('p'). */
  readonly x: number
  readonly y: number
  readonly s: 'a' | 'p'
  /** The print, base64. */
  readonly p: string
  readonly at: number
  /** How it was learnt: at a marker reading, between two readings, or taught by you. */
  readonly src: SceneSource
  /** How sure the position is, in metres. */
  readonly r: number
  /** Looks like views from far apart (a menu, the inventory, fog): never used to place you. */
  readonly common?: true
}

export interface SceneBook {
  readonly version: 1
  readonly scenes: readonly Scene[]
}

export const EMPTY_SCENES: SceneBook = { version: 1, scenes: [] }
export const MAX_SCENES_PER_MAP = 1500
export const MAX_SCENES = 4500
const B64 = /^[A-Za-z0-9+/]+=*$/
const B64_LEN = Math.ceil(PRINT_LEN / 3) * 4

export function isSceneBook(v: unknown): v is SceneBook {
  if (!v || typeof v !== 'object') return false
  const b = v as { version?: unknown; scenes?: unknown }
  if (b.version !== 1 || !Array.isArray(b.scenes) || b.scenes.length > MAX_SCENES) return false
  return b.scenes.every((s: unknown) => {
    if (!s || typeof s !== 'object') return false
    const e = s as Record<string, unknown>
    return (
      typeof e.id === 'string' && /^[a-z0-9-]{4,40}$/.test(e.id) &&
      typeof e.map === 'string' && /^[a-z0-9-]{1,40}$/.test(e.map) &&
      typeof e.x === 'number' && e.x >= 0 && e.x <= 1 && typeof e.y === 'number' && e.y >= 0 && e.y <= 1 &&
      (e.s === 'a' || e.s === 'p') &&
      typeof e.p === 'string' && e.p.length === B64_LEN && B64.test(e.p) &&
      typeof e.at === 'number' && Number.isFinite(e.at) &&
      (e.src === 'fix' || e.src === 'path' || e.src === 'taught') &&
      typeof e.r === 'number' && e.r >= 1 && e.r <= 500 &&
      (e.common === undefined || e.common === true) &&
      Object.keys(e).every((k) => ['id', 'map', 'x', 'y', 's', 'p', 'at', 'src', 'r', 'common'].includes(k))
    )
  })
}

export function printText(v: Uint8Array): string {
  let s = ''
  for (let i = 0; i < v.length; i++) s += String.fromCharCode(v[i]!)
  return btoa(s)
}

export function printOf(text: string): Uint8Array | null {
  try {
    const s = atob(text)
    if (s.length !== PRINT_LEN) return null
    const v = new Uint8Array(PRINT_LEN)
    for (let i = 0; i < PRINT_LEN; i++) v[i] = s.charCodeAt(i)
    return v
  } catch {
    return null
  }
}

/** A map's prints ready to compare (decoded once). */
export interface SceneIndex {
  readonly map: string
  readonly space: 'a' | 'p'
  /** The map's width in metres in that space (for distances). */
  readonly widthM: number
  readonly rows: readonly { readonly scene: Scene; readonly v: Uint8Array }[]
}

export function sceneIndex(book: SceneBook, map: string, space: 'a' | 'p', widthM: number): SceneIndex {
  const rows: { scene: Scene; v: Uint8Array }[] = []
  for (const scene of book.scenes) {
    if (scene.map !== map || scene.s !== space) continue
    const v = printOf(scene.p)
    if (v) rows.push({ scene, v })
  }
  return { map, space, widthM: widthM > 0 ? widthM : 1000, rows }
}

export interface SceneMatch {
  readonly x: number
  readonly y: number
  /** About how far off it may be, in metres. */
  readonly r: number
  /** How alike the best print was (0..1), and how many prints nearby agreed. */
  readonly score: number
  readonly agree: number
  /** Sure enough to place you; otherwise it is only a guess to show in the trainer. */
  readonly sure: boolean
  readonly why: string
  /** The best few candidates, for the trainer ("Where is this?"). */
  readonly top: readonly { readonly x: number; readonly y: number; readonly score: number; readonly src: SceneSource }[]
}

/** The floor for "looks alike", for a strong match on its own, and how far apart agreeing prints may be (metres). */
export const LIKE = 0.86
const STRONG = 0.95
const NEAR_M = 70
const FAR_M = 160
const TOP = 10

/** Where a view was seen before, if it was. Null when nothing in the library looks like it. */
export function matchScene(q: Uint8Array, idx: SceneIndex): SceneMatch | null {
  if (!idx.rows.length) return null
  const sims = idx.rows.map((row) => ({ row, sim: sceneLike(q, row.v) }))
  sims.sort((a, b) => b.sim - a.sim)
  const top = sims.slice(0, TOP)
  const best = top[0]!
  if (best.sim < LIKE - 0.08) return null
  const m = (a: { x: number; y: number }, b: { x: number; y: number }) => Math.hypot(a.x - b.x, a.y - b.y) * idx.widthM
  const list = top.filter((t) => t.sim >= LIKE - 0.08).map((t) => ({ x: t.row.scene.x, y: t.row.scene.y, score: t.sim, src: t.row.scene.src }))
  const near = top.filter((t) => t.sim >= Math.max(LIKE, best.sim - 0.05) && !t.row.scene.common && m(t.row.scene, best.row.scene) <= NEAR_M)
  const rival = top.find((t) => m(t.row.scene, best.row.scene) > FAR_M)
  let wsum = 0
  let x = 0
  let y = 0
  let rr = 0
  for (const t of near) {
    const w = (t.sim - (LIKE - 0.1)) * (t.row.scene.src === 'path' ? 0.6 : 1)
    wsum += w
    x += t.row.scene.x * w
    y += t.row.scene.y * w
    rr += t.row.scene.r * w
  }
  const at = wsum ? { x: x / wsum, y: y / wsum } : { x: best.row.scene.x, y: best.row.scene.y }
  const spread = near.length ? Math.max(...near.map((t) => m(t.row.scene, at))) : 0
  const r = Math.round(Math.max(15, (wsum ? rr / wsum : best.row.scene.r) + spread))
  let why = ''
  if (best.row.scene.common) why = 'This looks like a view seen all over the map (a menu, or nothing but trees).'
  else if (best.sim < LIKE) why = 'Nothing learnt looks enough like this yet.'
  else if (rival && rival.sim > best.sim - 0.035) why = 'It looks like two places far apart, so it is not placed.'
  else if (near.length < 2 && best.sim < STRONG) why = 'Only one learnt view looks like this: one more from here would make it sure.'
  const sure = !why
  return { ...at, r, score: best.sim, agree: near.length, sure, why: sure ? `Looks like ${near.length} learnt view${near.length === 1 ? '' : 's'} from here.` : why, top: list.slice(0, 5) }
}

// --- Learning from watching ----------------------------------------------------------------------

export interface Fix {
  readonly map: string
  readonly x: number
  readonly y: number
  readonly s: 'a' | 'p'
  readonly at: number
}

/** A top running speed (m/s), for "could you have got there in that time". */
const RUN = 7.5
const VIEW_KEEP_MS = 150_000
const FIX_WINDOW_MS = 5_000
/** The first view after the map closes may come a little later (the look before it was still the map). */
const AFTER_MS = 8_000
/** An easy pace (m/s): how far you have probably gone a few seconds after closing the map. */
const WALK = 4
const PATH_MAX_MS = 120_000
const PATH_MAX_M = 450

/**
 * Remembers the last couple of minutes of game views (prints only, in memory) and, each time your marker is read
 * off the in-game map, gives back the views to learn: those within a few seconds of the reading (at that spot),
 * and those between this reading and the one before (spread along the straight line between them, less sure).
 */
export class SceneLearner {
  private views: { v: Uint8Array; at: number }[] = []
  private last: Fix | null = null
  private pending: Fix | null = null

  /** A game view (not the map screen), now. */
  view(v: Uint8Array, at: number): { readonly v: Uint8Array; readonly fix: Fix; readonly r: number; readonly src: SceneSource }[] {
    this.views.push({ v, at })
    while (this.views.length && at - this.views[0]!.at > VIEW_KEEP_MS) this.views.shift()
    // The first view after a reading (the map just closed): you are still about there.
    const p = this.pending
    if (p && at > p.at && at - p.at <= AFTER_MS) {
      this.pending = null
      return [{ v, fix: p, r: 15 + WALK * ((at - p.at) / 1000), src: 'fix' }]
    }
    if (p && at - p.at > AFTER_MS) this.pending = null
    return []
  }

  /** Your marker was read off the map: where, when, and how wide the map is in metres. */
  fix(f: Fix, widthM: number): { readonly v: Uint8Array; readonly fix: Fix; readonly r: number; readonly src: SceneSource }[] {
    const out: { v: Uint8Array; fix: Fix; r: number; src: SceneSource }[] = []
    const prev = this.last
    const before = [...this.views].reverse().find((w) => w.at < f.at && f.at - w.at <= FIX_WINDOW_MS)
    if (before) out.push({ v: before.v, fix: f, r: 15 + WALK * ((f.at - before.at) / 1000), src: 'fix' })
    if (prev && prev.map === f.map && prev.s === f.s && f.at > prev.at) {
      const dt = f.at - prev.at
      const dist = Math.hypot(f.x - prev.x, f.y - prev.y) * widthM
      if (dt <= PATH_MAX_MS && dist <= PATH_MAX_M && dist <= RUN * (dt / 1000) + 20 && dist >= 5) {
        for (const w of this.views) {
          if (w === before || w.at <= prev.at + FIX_WINDOW_MS || w.at >= f.at - FIX_WINDOW_MS) continue
          const t = (w.at - prev.at) / dt
          // Least sure in the middle, and the longer the stretch the less sure.
          const r = Math.min(90, 20 + dist * 0.35 * (4 * t * (1 - t)) + dist * 0.05)
          out.push({ v: w.v, fix: { map: f.map, s: f.s, x: prev.x + (f.x - prev.x) * t, y: prev.y + (f.y - prev.y) * t, at: w.at }, r, src: 'path' })
        }
      }
    }
    // Views up to this reading are used; what comes next starts again from here. While the map stays open the
    // readings keep coming: the "after" view is the first one once they stop.
    this.views = []
    this.last = f
    this.pending = f
    return out
  }

  reset(): void {
    this.views = []
    this.last = null
    this.pending = null
  }
}

let seq = 0
const sceneId = (at: number) => `s${at.toString(36)}-${(seq++ % 1296).toString(36)}${Math.floor(Math.random() * 1296).toString(36)}`

/**
 * Add learnt views to the book. A view that already has a twin nearby is left out (nothing new); one whose twin
 * is far away marks both as common (it does not tell places apart). Oldest between-readings views go first when full.
 */
export function addScenes(book: SceneBook, add: readonly { readonly v: Uint8Array; readonly fix: Fix; readonly r: number; readonly src: SceneSource }[], widthM: number): { book: SceneBook; added: number; common: number; updated: number } {
  if (!add.length) return { book, added: 0, common: 0, updated: 0 }
  let scenes = [...book.scenes]
  let added = 0
  let common = 0
  let updated = 0
  for (const a of add) {
    const same = scenes.map((sc, i) => ({ sc, i })).filter((e) => e.sc.map === a.fix.map && e.sc.s === a.fix.s)
    let skip = false
    let isCommon = false
    for (const e of same) {
      const v = printOf(e.sc.p)
      if (!v) continue
      const sim = sceneLike(a.v, v)
      if (sim < 0.95) continue
      const d = Math.hypot(e.sc.x - a.fix.x, e.sc.y - a.fix.y) * widthM
      if (d <= 40) {
        // A twin from the same spot (a view that looks the same everywhere included): keep the surer of the two.
        if (a.r < e.sc.r - 5) {
          scenes[e.i] = { ...e.sc, x: clamp01(a.fix.x), y: clamp01(a.fix.y), r: Math.round(Math.min(500, Math.max(1, a.r))), src: a.src, at: a.fix.at }
          updated++
        }
        skip = true
        break
      }
      if (d > FAR_M && sim >= 0.965) {
        isCommon = true
        if (!e.sc.common) {
          scenes[e.i] = { ...e.sc, common: true }
          common++
        }
      }
    }
    if (skip) continue
    scenes.push({ id: sceneId(a.fix.at), map: a.fix.map, x: clamp01(a.fix.x), y: clamp01(a.fix.y), s: a.fix.s, p: printText(a.v), at: a.fix.at, src: a.src, r: Math.round(Math.min(500, Math.max(1, a.r))), ...(isCommon ? { common: true as const } : {}) })
    added++
    if (isCommon) common++
  }
  // Keep within the caps: drop the oldest between-readings views first, then the oldest readings; taught ones last.
  const rank = (s: Scene) => (s.src === 'path' ? 0 : s.src === 'fix' ? 1 : 2)
  const trim = (keep: (s: Scene) => boolean, max: number) => {
    const n = scenes.filter(keep).length
    if (n <= max) return
    const drop = new Set(scenes.filter(keep).sort((a, b) => rank(a) - rank(b) || a.at - b.at).slice(0, n - max).map((s) => s.id))
    scenes = scenes.filter((s) => !drop.has(s.id))
  }
  for (const map of new Set(scenes.map((s) => s.map))) trim((s) => s.map === map, MAX_SCENES_PER_MAP)
  trim(() => true, MAX_SCENES)
  return { book: { version: 1, scenes }, added, common, updated }
}

const clamp01 = (n: number) => Math.min(1, Math.max(0, n))

/** How much has been learnt on a map: views, how many you taught, and how much of the map they cover. */
export function sceneCoverage(book: SceneBook, map: string): { readonly views: number; readonly taught: number; readonly fixes: number; readonly paths: number; readonly common: number; readonly cells: number; readonly percent: number } {
  const list = book.scenes.filter((s) => s.map === map)
  const cells = new Set(list.filter((s) => !s.common).map((s) => `${Math.floor(s.x * 16)}:${Math.floor(s.y * 16)}`))
  return { views: list.length, taught: list.filter((s) => s.src === 'taught').length, fixes: list.filter((s) => s.src === 'fix').length, paths: list.filter((s) => s.src === 'path').length, common: list.filter((s) => s.common).length, cells: cells.size, percent: Math.round((cells.size / 256) * 100) }
}

// --- Steadying: place only when a few looks in a row agree ---------------------------------------

/** Holds the last few matches; says "place" only when they agree and the move from the last place is one you could make. */
export class SceneTracker {
  private seen: { x: number; y: number; r: number; at: number; score: number }[] = []
  private placed: { x: number; y: number; at: number } | null = null

  /** A place known another way (your marker on the map): the tracker starts from there. */
  known(x: number, y: number, at: number): void {
    this.placed = { x, y, at }
    this.seen = []
  }

  push(m: SceneMatch | null, at: number, widthM: number): { readonly x: number; readonly y: number; readonly r: number; readonly agree: number } | null {
    this.seen = this.seen.filter((s) => at - s.at <= 15_000)
    if (!m?.sure) return null
    this.seen.push({ x: m.x, y: m.y, r: m.r, at, score: m.score })
    const d = (a: { x: number; y: number }, b: { x: number; y: number }) => Math.hypot(a.x - b.x, a.y - b.y) * widthM
    const agree = this.seen.filter((s) => d(s, m) <= 90)
    const p = this.placed
    const reachable = !p || at - p.at > 180_000 || d(p, m) <= RUN * ((at - p.at) / 1000) + 120
    // One very sure look is enough when it fits where you just were; else two looks; three for a jump.
    const need = !reachable ? 3 : p && at - p.at < 60_000 && m.score >= STRONG ? 1 : 2
    if (agree.length < need) return null
    const x = agree.reduce((a, s) => a + s.x, 0) / agree.length
    const y = agree.reduce((a, s) => a + s.y, 0) / agree.length
    this.placed = { x, y, at }
    return { x, y, r: Math.round(Math.max(...agree.map((s) => s.r))), agree: agree.length }
  }

  reset(): void {
    this.seen = []
    this.placed = null
  }
}
