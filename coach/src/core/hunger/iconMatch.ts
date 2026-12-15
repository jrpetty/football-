// HUNGER: which item is in each cell of a stash grid on the player's screen, by comparing the cell with every
// item picture on this PC. Pure (RGBA arrays in, names out); no network, nothing kept. The pictures have a
// transparent background, so only the item's own pixels are compared, and brightness and contrast are evened out
// first (the game's lighting, the cell's tint, the player's screen). Each cell is tried at a few sizes and
// small shifts, as the item does not fill the whole cell and the grid drawn by the player is not exact.

/** Samples across (and down) one picture. */
export const N = 14

export interface Rgba {
  readonly width: number
  readonly height: number
  readonly data: Uint8ClampedArray | Uint8Array
}

export interface IconPrint {
  /** Normalised colour per sample (3 per sample), and how much of each sample is the item (0..1). */
  readonly colour: Float32Array
  readonly weight: Float32Array
  readonly items: readonly string[]
}

export interface CellRead {
  readonly row: number
  readonly col: number
  /** Nothing in the cell (an even, empty background). */
  readonly empty: boolean
  /** Best matches, most likely first: the item names a picture shows, and a score 0..1. */
  readonly best: readonly { readonly items: readonly string[]; readonly score: number }[]
}

export interface Grid {
  /** In the picture's pixels. */
  readonly x: number
  readonly y: number
  readonly w: number
  readonly h: number
  readonly cols: number
  readonly rows: number
}

/** Area-averaged N×N samples of a part of a picture: colour and alpha. */
function samples(img: Rgba, x0: number, y0: number, w: number, h: number): { rgb: Float32Array; a: Float32Array } {
  const rgb = new Float32Array(N * N * 3)
  const a = new Float32Array(N * N)
  for (let sy = 0; sy < N; sy++) {
    for (let sx = 0; sx < N; sx++) {
      const ax = Math.max(0, Math.floor(x0 + (sx * w) / N))
      const bx = Math.min(img.width, Math.max(ax + 1, Math.floor(x0 + ((sx + 1) * w) / N)))
      const ay = Math.max(0, Math.floor(y0 + (sy * h) / N))
      const by = Math.min(img.height, Math.max(ay + 1, Math.floor(y0 + ((sy + 1) * h) / N)))
      let r = 0
      let g = 0
      let b = 0
      let al = 0
      let n = 0
      for (let y = ay; y < by; y++) {
        for (let x = ax; x < bx; x++) {
          const i = (y * img.width + x) * 4
          const alpha = img.data[i + 3] / 255
          r += img.data[i] * alpha
          g += img.data[i + 1] * alpha
          b += img.data[i + 2] * alpha
          al += alpha
          n++
        }
      }
      const k = sy * N + sx
      a[k] = n ? al / n : 0
      const d = al || 1
      rgb[k * 3] = r / d
      rgb[k * 3 + 1] = g / d
      rgb[k * 3 + 2] = b / d
    }
  }
  return { rgb, a }
}

/** Colour with its mean taken away and its spread made one, over the weighted samples (per channel). */
function normalise(rgb: Float32Array, w: Float32Array): Float32Array {
  const out = new Float32Array(rgb.length)
  let tw = 0
  for (let k = 0; k < w.length; k++) tw += w[k]
  if (tw <= 0) return out
  for (let c = 0; c < 3; c++) {
    let m = 0
    for (let k = 0; k < w.length; k++) m += rgb[k * 3 + c] * w[k]
    m /= tw
    let v = 0
    for (let k = 0; k < w.length; k++) v += (rgb[k * 3 + c] - m) ** 2 * w[k]
    const sd = Math.sqrt(v / tw) || 1
    // A flat channel keeps a little of its level, so a grey item is not like any other grey item.
    const s = Math.max(sd, 12)
    for (let k = 0; k < w.length; k++) out[k * 3 + c] = (rgb[k * 3 + c] - m) / s
  }
  return out
}

/** An item picture's print (its own pixels only), for the items it shows. */
export function iconPrint(img: Rgba, items: readonly string[]): IconPrint {
  // Crop to the item's own pixels, so a small item in a big transparent picture still fills the samples.
  let x0 = img.width
  let y0 = img.height
  let x1 = -1
  let y1 = -1
  for (let y = 0; y < img.height; y++)
    for (let x = 0; x < img.width; x++)
      if (img.data[(y * img.width + x) * 4 + 3] > 24) {
        if (x < x0) x0 = x
        if (y < y0) y0 = y
        if (x > x1) x1 = x
        if (y > y1) y1 = y
      }
  if (x1 < 0) return { colour: new Float32Array(N * N * 3), weight: new Float32Array(N * N), items }
  // Square, centred on the item, as cells are square.
  const side = Math.max(x1 - x0 + 1, y1 - y0 + 1)
  const cx = (x0 + x1 + 1) / 2
  const cy = (y0 + y1 + 1) / 2
  const s = samples(img, cx - side / 2, cy - side / 2, side, side)
  const weight = s.a.map((v) => (v > 0.35 ? v : 0))
  return { colour: normalise(s.rgb, weight), weight, items }
}

/** How alike a print is to a part of the screen: 0..1 (1 the same). */
function likeness(print: IconPrint, screen: Float32Array): number {
  // The screen part is normalised over the item's own samples, as its background is not the item.
  let tw = 0
  let d = 0
  const m = [0, 0, 0]
  for (let k = 0; k < print.weight.length; k++) {
    const w = print.weight[k]
    if (!w) continue
    tw += w
    for (let c = 0; c < 3; c++) m[c] += screen[k * 3 + c] * w
  }
  if (tw < 4) return 0
  for (let c = 0; c < 3; c++) m[c] /= tw
  const sd = [0, 0, 0]
  for (let k = 0; k < print.weight.length; k++) {
    const w = print.weight[k]
    if (!w) continue
    for (let c = 0; c < 3; c++) sd[c] += (screen[k * 3 + c] - m[c]) ** 2 * w
  }
  const s = sd.map((v) => Math.max(Math.sqrt(v / tw), 12))
  for (let k = 0; k < print.weight.length; k++) {
    const w = print.weight[k]
    if (!w) continue
    for (let c = 0; c < 3; c++) {
      const diff = (screen[k * 3 + c] - m[c]) / s[c] - print.colour[k * 3 + c]
      d += diff * diff * w
    }
  }
  // Mean squared difference of unit-spread values: 0 the same, about 2 unrelated, more for opposite.
  return Math.max(0, 1 - d / tw / 3 / 2)
}

/** The cell's own colour: the average of a thin ring just inside its edge. */
function cellBackground(img: Rgba, x: number, y: number, w: number, h: number): [number, number, number] {
  const s = samples(img, x + w * 0.04, y + h * 0.04, w * 0.92, h * 0.92)
  const acc = [0, 0, 0]
  let n = 0
  for (let k = 0; k < N * N; k++) {
    const sx = k % N
    const sy = Math.floor(k / N)
    if (sx !== 0 && sy !== 0 && sx !== N - 1 && sy !== N - 1) continue
    for (let c = 0; c < 3; c++) acc[c] += s.rgb[k * 3 + c]
    n++
  }
  return [acc[0] / n, acc[1] / n, acc[2] / n]
}

/** How much each sample stands out from the cell's colour (0..1). */
function standsOut(rgb: Float32Array, bg: readonly number[]): Float32Array {
  const out = new Float32Array(N * N)
  for (let k = 0; k < out.length; k++) {
    const d = Math.abs(rgb[k * 3] - bg[0]) + Math.abs(rgb[k * 3 + 1] - bg[1]) + Math.abs(rgb[k * 3 + 2] - bg[2])
    out[k] = Math.min(1, d / 60)
  }
  return out
}

/** How alike the item's outline is to what stands out on the screen: 0..1. */
function shapeLike(print: IconPrint, fg: Float32Array): number {
  let inter = 0
  let union = 0
  for (let k = 0; k < fg.length; k++) {
    const w = print.weight[k] > 0 ? 1 : 0
    inter += Math.min(w, fg[k])
    union += Math.max(w, fg[k])
  }
  return union ? inter / union : 0
}

/** Ways to look inside a cell: the item fills 60–90 % of it, a little off centre at most. */
const TRIES: readonly { readonly s: number; readonly dx: number; readonly dy: number }[] = [0.62, 0.72, 0.82, 0.92].flatMap((s) =>
  [
    [0, 0],
    [-0.04, 0],
    [0.04, 0],
    [0, -0.04],
    [0, 0.04],
  ].map(([dx, dy]) => ({ s, dx, dy })),
)

/** Whether a cell holds nothing: its middle is one even colour. */
function looksEmpty(img: Rgba, x: number, y: number, w: number, h: number): boolean {
  const s = samples(img, x + w * 0.2, y + h * 0.2, w * 0.6, h * 0.6)
  let lo = 255
  let hi = 0
  let mean = 0
  const n = N * N
  const lum = new Float32Array(n)
  for (let k = 0; k < n; k++) {
    lum[k] = 0.299 * s.rgb[k * 3] + 0.587 * s.rgb[k * 3 + 1] + 0.114 * s.rgb[k * 3 + 2]
    mean += lum[k] / n
  }
  let v = 0
  for (let k = 0; k < n; k++) {
    v += (lum[k] - mean) ** 2 / n
    lo = Math.min(lo, lum[k])
    hi = Math.max(hi, lum[k])
  }
  return Math.sqrt(v) < 7 && hi - lo < 40
}

/** One cell of the grid: empty, or the closest item pictures. */
export function readCell(img: Rgba, grid: Grid, row: number, col: number, prints: readonly IconPrint[], top = 3): CellRead {
  const cw = grid.w / grid.cols
  const ch = grid.h / grid.rows
  const x = grid.x + col * cw
  const y = grid.y + row * ch
  if (looksEmpty(img, x, y, cw, ch)) return { row, col, empty: true, best: [] }
  const bg = cellBackground(img, x, y, cw, ch)
  const views = TRIES.map((t) => {
    const side = Math.min(cw, ch) * t.s
    const sx = x + cw / 2 - side / 2 + t.dx * cw
    const sy = y + ch / 2 - side / 2 + t.dy * ch
    const rgb = samples(img, sx, sy, side, side).rgb
    return { rgb, fg: standsOut(rgb, bg) }
  })
  const scored = prints.map((p) => ({ items: p.items, score: Math.max(...views.map((v) => 0.65 * likeness(p, v.rgb) + 0.35 * shapeLike(p, v.fg))) }))
  scored.sort((a, b) => b.score - a.score)
  return { row, col, empty: false, best: scored.slice(0, top) }
}

/** Every cell of the grid, row by row. */
export function readGrid(img: Rgba, grid: Grid, prints: readonly IconPrint[], top = 3): CellRead[] {
  const out: CellRead[] = []
  for (let row = 0; row < grid.rows; row++) for (let col = 0; col < grid.cols; col++) out.push(readCell(img, grid, row, col, prints, top))
  return out
}

/** Sure enough to take without asking: a good score, clearly ahead of the next picture. */
export function sure(cell: CellRead): boolean {
  const [a, b] = cell.best
  return !!a && a.score >= 0.6 && (!b || a.score - b.score >= 0.04)
}

/** The cells' items added up: each non-empty cell is one stack of its best item (with its count when read). */
export function stacksOf(cells: readonly { readonly item: string | null; readonly count: number }[]): { item: string; count: number }[] {
  const totals = new Map<string, number>()
  for (const c of cells) if (c.item) totals.set(c.item, (totals.get(c.item) ?? 0) + Math.max(1, c.count))
  return [...totals].map(([item, count]) => ({ item, count })).sort((a, b) => a.item.localeCompare(b.item))
}
