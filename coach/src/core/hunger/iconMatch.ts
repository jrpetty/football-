// HUNGER: which item is in each slot of a stash grid on the player's screen, by comparing the slot with every item
// picture on this PC. Pure (RGBA arrays in, names out); no network, nothing kept.
//
// The game draws each picture over the whole slot: most are square paintings, the rest are cut-outs on the slot's own
// dark tint. So a slot is compared whole, with cut-outs laid over the slot's tint first. The corner with the rarity
// dots and the one with the stack count are left out. The dots are not used to narrow it down: item rarities have
// changed between versions of the game. (Checked against the stash screen in HUNGER's gameplay trailer: 36 of 36
// items right, 35 of them sure.)

/** Samples across (and down) one slot. */
export const N = 24
/** For the first, quick look at every picture. */
const Q = 8

export interface Rgba {
  readonly width: number
  readonly height: number
  readonly data: Uint8ClampedArray | Uint8Array
}

export interface IconPrint {
  /** Colour per sample (3 each), and how much of each sample is the picture (0..1). */
  readonly colour: Float32Array
  readonly alpha: Float32Array
  readonly small: { readonly colour: Float32Array; readonly alpha: Float32Array }
  readonly items: readonly string[]
}

export interface CellRead {
  readonly row: number
  readonly col: number
  /** Nothing in the slot (an even, empty background). */
  readonly empty: boolean
  /** Nothing told apart, and it is not drawn as an empty slot: something may be over it (a tooltip, the cursor). */
  readonly covered?: boolean
  /** Best matches, most likely first: the item names a picture shows, and a score 0..1. */
  readonly best: readonly { readonly items: readonly string[]; readonly score: number }[]
}

export interface Grid {
  /** In the picture's pixels: from the middle of the gap before the first slot to the middle of the one after the last. */
  readonly x: number
  readonly y: number
  readonly w: number
  readonly h: number
  readonly cols: number
  readonly rows: number
}

/** Area-averaged n×n samples of a part of a picture: colour and alpha. */
function samples(img: Rgba, x0: number, y0: number, w: number, h: number, n: number): { rgb: Float32Array; a: Float32Array } {
  const rgb = new Float32Array(n * n * 3)
  const a = new Float32Array(n * n)
  for (let sy = 0; sy < n; sy++) {
    const ay = Math.max(0, Math.round(y0 + (sy * h) / n))
    const by = Math.min(img.height, Math.max(ay + 1, Math.round(y0 + ((sy + 1) * h) / n)))
    for (let sx = 0; sx < n; sx++) {
      const ax = Math.max(0, Math.round(x0 + (sx * w) / n))
      const bx = Math.min(img.width, Math.max(ax + 1, Math.round(x0 + ((sx + 1) * w) / n)))
      let r = 0
      let g = 0
      let b = 0
      let al = 0
      let c = 0
      for (let y = ay; y < by; y++) {
        for (let x = ax; x < bx; x++) {
          const i = (y * img.width + x) * 4
          const alpha = img.data[i + 3] / 255
          r += img.data[i] * alpha
          g += img.data[i + 1] * alpha
          b += img.data[i + 2] * alpha
          al += alpha
          c++
        }
      }
      const k = sy * n + sx
      a[k] = c ? al / c : 0
      const d = al || 1
      rgb[k * 3] = r / d
      rgb[k * 3 + 1] = g / d
      rgb[k * 3 + 2] = b / d
    }
  }
  return { rgb, a }
}

/** An item picture's print, for the items it shows. */
export function iconPrint(img: Rgba, items: readonly string[]): IconPrint {
  const s = samples(img, 0, 0, img.width, img.height, N)
  const q = samples(img, 0, 0, img.width, img.height, Q)
  return { colour: s.rgb, alpha: s.a, small: { colour: q.rgb, alpha: q.a }, items }
}

/** The samples compared: not the dots' corner (top left) nor the count's (bottom right). */
function maskOf(n: number): Uint8Array {
  const m = new Uint8Array(n * n)
  for (let y = 0; y < n; y++)
    for (let x = 0; x < n; x++) {
      const u = (x + 0.5) / n
      const v = (y + 0.5) / n
      m[y * n + x] = (u < 0.3 && v < 0.27) || (u > 0.42 && v > 0.74) ? 0 : 1
    }
  return m
}
const MASK = maskOf(N)
const MASK_Q = maskOf(Q)

/** How alike a slot and a picture laid over the slot's tint are: 1 the same, 0 unrelated or worse. */
function likeness(screen: Float32Array, colour: Float32Array, alpha: Float32Array, bg: readonly number[], mask: Uint8Array): number {
  let n = 0
  const ma = [0, 0, 0]
  const mb = [0, 0, 0]
  for (let k = 0; k < mask.length; k++) {
    if (!mask[k]) continue
    n++
    for (let c = 0; c < 3; c++) {
      ma[c] += screen[k * 3 + c]
      mb[c] += colour[k * 3 + c] * alpha[k] + bg[c] * (1 - alpha[k])
    }
  }
  let ab = 0
  let aa = 0
  let bb = 0
  for (let c = 0; c < 3; c++) {
    ma[c] /= n
    mb[c] /= n
  }
  for (let k = 0; k < mask.length; k++) {
    if (!mask[k]) continue
    for (let c = 0; c < 3; c++) {
      const p = screen[k * 3 + c] - ma[c]
      const q = colour[k * 3 + c] * alpha[k] + bg[c] * (1 - alpha[k]) - mb[c]
      ab += p * q
      aa += p * p
      bb += q * q
    }
  }
  if (aa < 1 || bb < 1) return 0
  // The same shapes and colours, less how far apart they are in contrast and in level (white salt is not grey ash).
  const contrast = Math.abs(Math.log(aa / bb)) / 2
  const level = (Math.abs(ma[0] - mb[0]) + Math.abs(ma[1] - mb[1]) + Math.abs(ma[2] - mb[2])) / 3
  return Math.max(0, Math.min(1, ab / Math.sqrt(aa * bb) - Math.max(0, contrast - 0.12) * 0.16 - Math.max(0, level - 8) * 0.003))
}

/** The slot's own tint: the median of a thin ring just inside its frame. */
function tint(rgb: Float32Array, n: number): [number, number, number] {
  const ring: number[] = []
  for (let k = 0; k < n * n; k++) {
    const x = k % n
    const y = Math.floor(k / n)
    if (x === 1 || y === 1 || x === n - 2 || y === n - 2) ring.push(k)
  }
  const mid = (c: number) => {
    const v = ring.map((k) => rgb[k * 3 + c]).sort((a, b) => a - b)
    return v[v.length >> 1]
  }
  return [mid(0), mid(1), mid(2)]
}

/** The share of a slot's pitch its picture covers (the rest is the frame and the gap). */
const INNER = 0.905
/** Small differences in size and place: the grid is a few pixels off at most. */
const TRIES: readonly { readonly s: number; readonly dx: number; readonly dy: number }[] = [1, 0.965, 1.035].flatMap((s) =>
  [
    [0, 0],
    [-0.018, 0],
    [0.018, 0],
    [0, -0.018],
    [0, 0.018],
  ].map(([dx, dy]) => ({ s: s * INNER, dx, dy })),
)

const WIDE: typeof TRIES = [-0.045, 0, 0.045].flatMap((dx) => [-0.045, 0, 0.045].map((dy) => ({ s: INNER, dx, dy })))

/** Whether a slot holds nothing: its middle is one even colour. */
function looksEmpty(img: Rgba, x: number, y: number, w: number, h: number): boolean {
  const n = 14
  const s = samples(img, x + w * 0.2, y + h * 0.2, w * 0.6, h * 0.6, n)
  let lo = 255
  let hi = 0
  let mean = 0
  const lum = new Float32Array(n * n)
  for (let k = 0; k < lum.length; k++) {
    lum[k] = 0.299 * s.rgb[k * 3] + 0.587 * s.rgb[k * 3 + 1] + 0.114 * s.rgb[k * 3 + 2]
    mean += lum[k] / lum.length
  }
  let v = 0
  for (let k = 0; k < lum.length; k++) {
    v += (lum[k] - mean) ** 2 / lum.length
    lo = Math.min(lo, lum[k])
    hi = Math.max(hi, lum[k])
  }
  return Math.sqrt(v) < 5 && hi - lo < 26
}

/** The game's empty slot has a small light mark in each corner; a dark tooltip over a slot does not. */
function hasCorners(img: Rgba, x: number, y: number, w: number, h: number): boolean {
  let on = 0
  for (const [u, v] of [
    [0.09, 0.09],
    [0.77, 0.09],
    [0.09, 0.77],
    [0.77, 0.77],
  ]) {
    let hi = 0
    for (let py = Math.round(y + h * v); py < y + h * (v + 0.14); py++)
      for (let px = Math.round(x + w * u); px < x + w * (u + 0.14); px++) {
        const i = (Math.min(img.height - 1, py) * img.width + Math.min(img.width - 1, px)) * 4
        hi = Math.max(hi, (img.data[i] + img.data[i + 1] + img.data[i + 2]) / 3)
      }
    if (hi >= 38) on++
  }
  return on >= 3
}

/** A slot's look in a few numbers, to tell whether it changed since the last look. */
export function cellMark(img: Rgba, grid: Grid, row: number, col: number): Float32Array {
  const cw = grid.w / grid.cols
  const ch = grid.h / grid.rows
  return samples(img, grid.x + (col + 0.1) * cw, grid.y + (row + 0.1) * ch, cw * 0.8, ch * 0.8, 5).rgb
}

/** One slot of the grid: empty, or the closest item pictures. */
export function readCell(img: Rgba, grid: Grid, row: number, col: number, prints: readonly IconPrint[], top = 3): CellRead {
  const cw = grid.w / grid.cols
  const ch = grid.h / grid.rows
  const x = grid.x + col * cw
  const y = grid.y + row * ch
  if (looksEmpty(img, x, y, cw, ch)) return { row, col, empty: true, best: [], ...(hasCorners(img, x, y, cw, ch) ? {} : { covered: true }) }
  const view = (t: (typeof TRIES)[number], n: number) => {
    const side = Math.min(cw, ch) * t.s
    const rgb = samples(img, x + cw / 2 - side / 2 + t.dx * cw, y + ch / 2 - side / 2 + t.dy * ch, side, side, n).rgb
    return { rgb, bg: tint(rgb, n) }
  }
  const quick = view(TRIES[0], Q)
  const first = prints.map((p) => ({ p, s: likeness(quick.rgb, p.small.colour, p.small.alpha, quick.bg, MASK_Q) })).sort((a, b) => b.s - a.s)
  const score = (tries: typeof TRIES, among: readonly IconPrint[]) => {
    const views = tries.map((t) => view(t, N))
    return among.map((p) => ({ p, items: p.items, score: Math.max(...views.map((v) => likeness(v.rgb, p.colour, p.alpha, v.bg, MASK))) })).sort((a, b) => b.score - a.score)
  }
  let scored = score(TRIES, first.slice(0, 48).map((f) => f.p))
  // Nothing close: the grid may be a few pixels further off than that.
  if ((scored[0]?.score ?? 0) < 0.8) {
    const wide = score(WIDE, scored.slice(0, 16).map((x) => x.p))
    if ((wide[0]?.score ?? 0) > (scored[0]?.score ?? 0)) scored = wide
  }
  return { row, col, empty: false, best: scored.slice(0, top).map(({ items, score }) => ({ items, score })) }
}

/** Every slot of the grid, row by row. */
export function readGrid(img: Rgba, grid: Grid, prints: readonly IconPrint[], top = 3): CellRead[] {
  const out: CellRead[] = []
  for (let row = 0; row < grid.rows; row++) for (let col = 0; col < grid.cols; col++) out.push(readCell(img, grid, row, col, prints, top))
  return out
}

/** Sure enough to take without asking: a good score, clearly ahead of the next picture. */
export function sure(cell: CellRead): boolean {
  const [a, b] = cell.best
  return !!a && a.score >= 0.72 && (!b || a.score - b.score >= 0.05)
}

/** The one item a slot plainly holds, or null: not sure of the picture, or several items share it (keys, recipes). */
export function itemIn(cell: CellRead): string | null {
  if (cell.empty || !sure(cell)) return null
  const names = new Set(cell.best[0].items)
  return names.size === 1 ? cell.best[0].items[0] : null
}

/** The slots' items added up: each filled slot is one stack of its best item (with its count when read). */
export function stacksOf(cells: readonly { readonly item: string | null; readonly count: number }[]): { item: string; count: number }[] {
  const totals = new Map<string, number>()
  for (const c of cells) if (c.item) totals.set(c.item, (totals.get(c.item) ?? 0) + Math.max(1, c.count))
  return [...totals].map(([item, count]) => ({ item, count })).sort((a, b) => a.item.localeCompare(b.item))
}
