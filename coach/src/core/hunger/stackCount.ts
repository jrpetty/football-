// HUNGER: the stack count in a stash slot's bottom-right corner, read on this PC. The game writes it in small white
// old-style italics that always sit on the same line and end at the same place in the slot, so each digit is looked
// for there, from the right. The shapes below are brightness numbers (0..9) measured at a slot size of 84 pixels.
// Pure; no number seen means one of the item.

import type { Grid, Rgba } from './iconMatch.ts'

/** Digits 0 to 9: rows of brightness, with a dark column on each side. Row 3 is the top of a small digit. */
export const SHAPES: readonly (readonly string[])[] = [
  ['000000000', '000000000', '000002000', '000378730', '004898980', '007960793', '049800694', '079500793', '289303980', '398207940', '079669700', '059997200', '004650000', '000000000', '000000000', '000000000', '000000000'],
  ['000000', '000000', '000020', '025784', '048995', '005982', '006970', '008950', '049820', '069600', '089620', '399860', '056420', '000000', '000000', '000000', '000000'],
  ['00000000', '00000000', '00003000', '00379830', '00688970', '00203992', '00005970', '00049830', '00488400', '04750330', '07846960', '38999930', '04566300', '00000000', '00000000', '00000000', '00000000'],
  ['000000000', '000000000', '000002000', '000489730', '000688970', '000004992', '000005970', '000058830', '004797000', '006998400', '000379800', '000008930', '000008800', '020059500', '387796000', '279860000', '002200000'],
  ['000000000000', '000000000000', '000000000000', '000000026300', '000000079400', '000000698200', '000005997000', '000058897000', '000585485000', '003750683000', '028755897620', '069999999960', '046655886630', '000002970000', '000004970000', '000006960000', '000006940000'],
  ['0000000000', '0000000000', '0000000000', '0000266300', '3002899974', '3006977982', '0028800330', '0038950000', '0005982000', '0000894000', '0000794000', '0000894000', '0004970000', '0007840000', '0488500000', '0685000000', '0200000000'],
  ['20000002685', '00200058974', '22232797300', '22238950000', '20079863000', '00696388000', '03970079300', '06940079300', '28920089000', '39700396000', '28700793000', '07946940000', '00566300000', '00000000000', '00000000000', '00000000000', '00000000000'],
  ['2000000000', '0000000000', '2222000000', '2236656764', '2059999995', '0068777982', '0033007930', '0000069600', '0000498000', '0004894000', '0028950000', '0079700000', '0398300000', '0695000000', '0220000000', '0000000000', '0000000000'],
  ['000588740', '003866870', '006820680', '006722770', '006867850', '005997400', '006996200', '066477200', '394058300', '593058400', '495366230', '068882050', '005630030', '000000000', '000000000', '000000000', '000000000'],
  ['0000000000', '0000000000', '0000002000', '0000489730', '0003886770', '0007842580', '0048600580', '0068402670', '0069304860', '0059547840', '0026899600', '0000797200', '0004983000', '0379830040', '2896200020', '0430000000', '0000000000'],
]
const TOP_ROW = 3
const ROWS = 17
/** The slot size the shapes are for. */
const CELL = 84
/** The part of the slot looked at, in those units: from here to the slot's right and bottom edge. */
const X0 = 34
const Y0 = 54

interface Shape {
  readonly w: number
  readonly v: Float32Array
}
const DIGITS: readonly Shape[] = SHAPES.map((rows) => {
  const w = rows[0].length
  const v = new Float32Array(w * ROWS)
  rows.forEach((r, y) => [...r].forEach((c, x) => (v[y * w + x] = Number(c))))
  return norm(v, w)
})

/** Mean 0, length 1. */
function norm(v: Float32Array, w: number): Shape {
  let m = 0
  for (const x of v) m += x / v.length
  let s = 0
  for (const x of v) s += (x - m) ** 2
  const d = Math.sqrt(s) || 1
  return { w, v: v.map((x) => (x - m) / d) }
}

export interface CountRead {
  readonly count: number
  /** Every digit was clear (or there was plainly no number). */
  readonly sure: boolean
}

/** How white each point of the corner is, at the shapes' size, moved by a part of a pixel. */
function corner(img: Rgba, x: number, y: number, k: number, fx: number, fy: number): { w: number; h: number; v: Float32Array } {
  const w = CELL - X0
  const h = CELL - Y0
  const v = new Float32Array(w * h)
  const at = (px: number, py: number) => {
    const i = (Math.min(img.height - 1, Math.max(0, py)) * img.width + Math.min(img.width - 1, Math.max(0, px))) * 4
    return Math.min(img.data[i], img.data[i + 1], img.data[i + 2])
  }
  for (let r = 0; r < h; r++)
    for (let c = 0; c < w; c++) {
      const sx = x + (X0 + c + 0.5 + fx) * k - 0.5
      const sy = y + (Y0 + r + 0.5 + fy) * k - 0.5
      const i = Math.floor(sx)
      const j = Math.floor(sy)
      const [tx, ty] = [sx - i, sy - j]
      v[r * w + c] = at(i, j) * (1 - tx) * (1 - ty) + at(i + 1, j) * tx * (1 - ty) + at(i, j + 1) * (1 - tx) * ty + at(i + 1, j + 1) * tx * ty
    }
  return { w, h, v }
}

/** How alike a shape is to the corner with its right edge and top there: -1..1. Too dark to be a white digit: 0. */
function like(s: Shape, c: ReturnType<typeof corner>, right: number, top: number): number {
  const left = right + 2 - s.w
  if (left < 0) return 0
  let n = 0
  let m = 0
  let hi = 0
  for (let y = 0; y < ROWS; y++) {
    const r = top - TOP_ROW + y
    if (r < 0 || r >= c.h) continue
    for (let x = 0; x < s.w; x++) {
      if (left + x >= c.w) continue
      const v = c.v[r * c.w + left + x]
      n++
      m += v
      if (v > hi) hi = v
    }
  }
  if (!n || hi < 105) return 0
  m /= n
  let ab = 0
  let bb = 0
  let sm = 0
  let ss = 0
  for (let y = 0; y < ROWS; y++) {
    const r = top - TOP_ROW + y
    if (r < 0 || r >= c.h) continue
    for (let x = 0; x < s.w; x++) {
      if (left + x >= c.w) continue
      const q = c.v[r * c.w + left + x] - m
      const p = s.v[y * s.w + x]
      ab += p * q
      bb += q * q
      sm += p
      ss += p * p
    }
  }
  const pp = ss - (sm * sm) / n
  return bb > 0 && pp > 0 ? ab / Math.sqrt(bb * pp) : 0
}

const GOOD = 0.8
const LEAST = 0.68
const AHEAD = 0.06

/** The count in one slot of the grid. */
export function readCount(img: Rgba, grid: Grid, row: number, col: number): CountRead {
  const cw = grid.w / grid.cols
  const x = grid.x + col * cw
  const y = grid.y + (row * grid.h) / grid.rows
  const k = cw / CELL
  const views = [-0.25, 0.25].flatMap((fx) => [-0.25, 0.25].map((fy) => corner(img, x, y, k, fx, fy)))
  const search = (rights: readonly number[], tops: readonly number[]) => {
    let best = { d: -1, s: 0, right: 0, top: 0 }
    const per = new Float32Array(10)
    for (const v of views)
      for (const right of rights)
        for (const top of tops)
          DIGITS.forEach((s, d) => {
            const l = like(s, v, right, top)
            if (l > per[d]) per[d] = l
            if (l > best.s) best = { d, s: l, right, top }
          })
    const next = Math.max(...per.filter((_, d) => d !== best.d))
    return { ...best, clear: best.s >= GOOD && best.s - next >= AHEAD }
  }
  const range = (a: number, b: number) => Array.from({ length: b - a + 1 }, (_, i) => a + i)
  let g = search(range(71 - X0, 78 - X0), range(60 - Y0, 69 - Y0))
  if (g.s < LEAST) return { count: 1, sure: g.s < 0.55 }
  let text = ''
  let clear = true
  while (g.s >= (text ? GOOD - 0.06 : LEAST) && text.length < 3) {
    text = `${g.d}${text}`
    clear &&= g.clear
    const left = g.right + 3 - DIGITS[g.d].w
    g = search(range(left - 4, left + 0), [g.top - 1, g.top, g.top + 1])
  }
  const count = Number(text)
  return count > 0 && text[0] !== '0' ? { count, sure: clear } : { count: 1, sure: false }
}
