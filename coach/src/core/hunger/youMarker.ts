// HUNGER: finding your own marker on the in-game map, on this PC (no screen reading service, nothing sent).
//
// The player shows the app their marker once: on a picture of the open in-game map they click it. The app
// keeps a small print of it: its one or two colours, how far a pixel may stray from them, its size (as a
// share of the map area's width) and how much of each ring around its middle is in those colours. The rings
// make the print the same whichever way the marker points, so a marker that turns with you is still found.
// Finding it: every pixel close to the marker's colours is marked, the busiest spots of the right size are
// tried, and the one whose rings look most like the print wins. A spot is "sure" only when it looks right and
// no other spot comes close. Pictures are read in memory only: the print is a few numbers, never a picture.

export interface Rgba {
  readonly width: number
  readonly height: number
  readonly data: Uint8ClampedArray | Uint8Array
}

export interface MarkerPrint {
  /** One or two colours, [r, g, b]. */
  readonly colours: readonly (readonly [number, number, number])[]
  /** How far (in RGB distance) a pixel may be from a colour and still count. */
  readonly tol: number
  /** The marker's radius as a share of the picture's width. */
  readonly r: number
  /** The share of each of RINGS rings (middle outwards, to 1.25 × the radius) in the marker's colours. */
  readonly profile: readonly number[]
}

export interface MarkerFind {
  /** Where the marker's middle is, as shares of the picture's width and height. */
  readonly x: number
  readonly y: number
  /** 0 to 1: how much it looks like the print. */
  readonly score: number
  readonly sure: boolean
}

const RINGS = 8
const OUTER = 1.25
const SURE_SCORE = 0.78
const SURE_GAP = 0.08

const hex2 = (n: number) => Math.max(0, Math.min(255, Math.round(n))).toString(16).padStart(2, '0')

/** "ff40a0.ffffff/40/0.0123/9f8a704010203040": short enough to keep with the settings. */
export function printText(p: MarkerPrint): string {
  const cols = p.colours.map((c) => c.map(hex2).join('')).join('.')
  const prof = p.profile.map((v) => hex2(v * 255)).join('')
  return `${cols}/${Math.round(p.tol)}/${p.r.toFixed(4)}/${prof}`
}

export function parsePrint(s: unknown): MarkerPrint | null {
  const m = /^((?:[0-9a-f]{6})(?:\.[0-9a-f]{6})?)\/(\d{1,3})\/(0\.\d{1,6})\/([0-9a-f]{16})$/.exec(String(s ?? ''))
  if (!m) return null
  const colours = m[1].split('.').map((h) => [0, 2, 4].map((i) => parseInt(h.slice(i, i + 2), 16)) as [number, number, number])
  const tol = Number(m[2])
  const r = Number(m[3])
  const profile = Array.from({ length: RINGS }, (_, i) => parseInt(m[4].slice(i * 2, i * 2 + 2), 16) / 255)
  if (tol < 8 || tol > 160 || r <= 0 || r > 0.2) return null
  return { colours, tol, r, profile }
}

const dist = (d: Rgba['data'], i: number, c: readonly number[]) => Math.hypot(d[i] - c[0], d[i + 1] - c[1], d[i + 2] - c[2])

function median(v: number[]): number {
  const s = [...v].sort((a, b) => a - b)
  return s[Math.floor(s.length / 2)] ?? 0
}

/** Two colour groups (k-means, a few rounds) over the marker's pixels. */
function twoColours(px: (readonly [number, number, number])[]): { colours: [number, number, number][]; tol: number } {
  const lum = (c: readonly number[]) => c[0] * 0.3 + c[1] * 0.59 + c[2] * 0.11
  const sorted = [...px].sort((a, b) => lum(a) - lum(b))
  let cs: [number, number, number][] = [[...sorted[Math.floor(sorted.length * 0.2)]] as [number, number, number], [...sorted[Math.floor(sorted.length * 0.8)]] as [number, number, number]]
  let groups: number[] = []
  for (let round = 0; round < 6; round++) {
    groups = px.map((p) => (Math.hypot(p[0] - cs[0][0], p[1] - cs[0][1], p[2] - cs[0][2]) <= Math.hypot(p[0] - cs[1][0], p[1] - cs[1][1], p[2] - cs[1][2]) ? 0 : 1))
    cs = cs.map((c, k) => {
      const mine = px.filter((_, i) => groups[i] === k)
      if (!mine.length) return c
      return [0, 1, 2].map((j) => mine.reduce((s, p) => s + p[j], 0) / mine.length) as [number, number, number]
    })
  }
  const share = [0, 1].map((k) => groups.filter((g) => g === k).length / px.length)
  const apart = Math.hypot(cs[0][0] - cs[1][0], cs[0][1] - cs[1][1], cs[0][2] - cs[1][2])
  const colours = apart < 40 || Math.min(...share) < 0.2 ? [cs[share[0] >= share[1] ? 0 : 1]] : cs
  const ds = px.map((p) => Math.min(...colours.map((c) => Math.hypot(p[0] - c[0], p[1] - c[1], p[2] - c[2]))))
  const sortedD = ds.sort((a, b) => a - b)
  const tol = Math.max(28, Math.min(90, (sortedD[Math.floor(sortedD.length * 0.9)] ?? 0) + 12))
  return { colours: colours.map((c) => c.map(Math.round) as [number, number, number]), tol }
}

/** Ring shares around (cx, cy) of pixels in the colours, out to OUTER × r. */
function ringsAt(img: Rgba, match: Uint8Array, cx: number, cy: number, r: number): number[] {
  const out = new Array<number>(RINGS).fill(0)
  const all = new Array<number>(RINGS).fill(0)
  const R = r * OUTER
  const x0 = Math.max(0, Math.floor(cx - R))
  const x1 = Math.min(img.width - 1, Math.ceil(cx + R))
  const y0 = Math.max(0, Math.floor(cy - R))
  const y1 = Math.min(img.height - 1, Math.ceil(cy + R))
  for (let y = y0; y <= y1; y++)
    for (let x = x0; x <= x1; x++) {
      const d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy)
      if (d >= R) continue
      const k = Math.min(RINGS - 1, Math.floor((d / R) * RINGS))
      all[k]++
      if (match[y * img.width + x]) out[k]++
    }
  return out.map((n, k) => (all[k] ? n / all[k] : 0))
}

function matchMask(img: Rgba, p: Pick<MarkerPrint, 'colours' | 'tol'>): Uint8Array {
  const n = img.width * img.height
  const m = new Uint8Array(n)
  const d = img.data
  const tol2 = p.tol * p.tol
  for (let i = 0; i < n; i++) {
    const o = i * 4
    for (const c of p.colours) {
      const a = d[o] - c[0]
      const b = d[o + 1] - c[1]
      const e = d[o + 2] - c[2]
      if (a * a + b * b + e * e <= tol2) {
        m[i] = 1
        break
      }
    }
  }
  return m
}

/**
 * Learn the marker the player clicked at (x, y) in pixels. The marker is the patch of colour that stands out
 * from the map around the click. Null when nothing there stands out (they clicked plain map).
 */
export function learnMarker(img: Rgba, x: number, y: number): MarkerPrint | null {
  // The marker's size is not known: a small search area first, larger ones when the marker fills it.
  const base = Math.max(10, Math.round(Math.min(img.width, img.height) * 0.03))
  const most = Math.max(base, Math.round(Math.min(img.width, img.height) * 0.3))
  for (const R of [1, 1.7, 2.8, 4.5, 7].map((k) => Math.min(most, Math.round(base * k))).filter((r, i, all) => all.indexOf(r) === i)) {
    const got = learnWithin(img, x, y, R)
    if (got === 'too big') continue
    return got
  }
  return null
}

function learnWithin(img: Rgba, x: number, y: number, R: number): MarkerPrint | null | 'too big' {
  const { width: w, height: h, data: d } = img
  const cx = Math.round(x)
  const cy = Math.round(y)
  if (cx < 0 || cy < 0 || cx >= w || cy >= h) return null
  // The map around it: the middle colour of a ring well outside the marker.
  const ring: number[][] = [[], [], []]
  for (let a = 0; a < 96; a++) {
    const px = Math.round(cx + Math.cos((a / 96) * Math.PI * 2) * R)
    const py = Math.round(cy + Math.sin((a / 96) * Math.PI * 2) * R)
    if (px < 0 || py < 0 || px >= w || py >= h) continue
    const o = (py * w + px) * 4
    for (let j = 0; j < 3; j++) ring[j].push(d[o + j])
  }
  if (ring[0].length < 24) return null
  const bg = ring.map(median)
  // Pixels that stand out from the map, joined to the one nearest the click.
  const stands = (px: number, py: number) => dist(d, (py * w + px) * 4, bg) > 60
  let seed: [number, number] | null = null
  for (let r = 0; r <= Math.round(R / 2) && !seed; r++)
    for (let dy = -r; dy <= r && !seed; dy++)
      for (let dx = -r; dx <= r && !seed; dx++) {
        const px = cx + dx
        const py = cy + dy
        if (px >= 0 && py >= 0 && px < w && py < h && stands(px, py)) seed = [px, py]
      }
  if (!seed) return null
  const seen = new Uint8Array(w * h)
  const pts: [number, number][] = []
  const stack = [seed]
  seen[seed[1] * w + seed[0]] = 1
  while (stack.length && pts.length < 4000) {
    const [px, py] = stack.pop()!
    pts.push([px, py])
    for (let dy = -1; dy <= 1; dy++)
      for (let dx = -1; dx <= 1; dx++) {
        const nx = px + dx
        const ny = py + dy
        if (nx < 0 || ny < 0 || nx >= w || ny >= h || Math.hypot(nx - cx, ny - cy) > R * 0.9) continue
        const i = ny * w + nx
        if (seen[i] || !stands(nx, ny)) continue
        seen[i] = 1
        stack.push([nx, ny])
      }
  }
  if (pts.length < 6) return null
  // Reaching the edge of the search area: the marker (or what was clicked) is bigger than it.
  if (pts.some(([px, py]) => Math.hypot(px - cx, py - cy) > R * 0.8)) return 'too big'
  const mx = pts.reduce((s, p) => s + p[0], 0) / pts.length + 0.5
  const my = pts.reduce((s, p) => s + p[1], 0) / pts.length + 0.5
  const r = Math.max(3, Math.max(...pts.map((p) => Math.hypot(p[0] + 0.5 - mx, p[1] + 0.5 - my))))
  const { colours, tol } = twoColours(pts.map(([px, py]) => {
    const o = (py * w + px) * 4
    return [d[o], d[o + 1], d[o + 2]] as const
  }))
  // A colour too close to the map around it would light up the whole map.
  if (colours.every((c) => Math.hypot(c[0] - bg[0], c[1] - bg[1], c[2] - bg[2]) < tol + 10)) return null
  const mask = matchMask(img, { colours, tol })
  const profile = ringsAt(img, mask, mx, my, r)
  return { colours, tol, r: r / w, profile }
}

/** Find the marker on a picture of the open in-game map (the same area it was learnt on). Null: not found. */
export function findMarker(img: Rgba, p: MarkerPrint): MarkerFind | null {
  const { width: w, height: h } = img
  const r = p.r * w
  if (r < 2 || w < 16 || h < 16) return null
  const mask = matchMask(img, p)
  // Sums over boxes the marker's size, from a table of running totals.
  const W = w + 1
  const sum = new Uint32Array(W * (h + 1))
  for (let y = 0; y < h; y++) {
    let row = 0
    for (let x = 0; x < w; x++) {
      row += mask[y * w + x]
      sum[(y + 1) * W + x + 1] = sum[y * W + x + 1] + row
    }
  }
  const half = Math.max(2, Math.round(r))
  const boxSum = (x: number, y: number) => {
    const x0 = Math.max(0, x - half)
    const y0 = Math.max(0, y - half)
    const x1 = Math.min(w, x + half + 1)
    const y1 = Math.min(h, y + half + 1)
    return sum[y1 * W + x1] - sum[y0 * W + x1] - sum[y1 * W + x0] + sum[y0 * W + x0]
  }
  // What the marker fills of its own box, from the print.
  let expected = 0
  for (let k = 0; k < RINGS; k++) {
    const a0 = ((k / RINGS) * r * OUTER) ** 2
    const a1 = (Math.min(r, ((k + 1) / RINGS) * r * OUTER) ** 2)
    if (a1 > a0) expected += p.profile[k] * Math.PI * (a1 - a0)
  }
  expected = Math.max(4, expected)
  const step = Math.max(1, Math.floor(half / 2))
  const spots: { x: number; y: number; n: number }[] = []
  for (let y = half; y < h - half; y += step)
    for (let x = half; x < w - half; x += step) {
      const n = boxSum(x, y)
      if (n >= expected * 0.45) spots.push({ x, y, n })
    }
  spots.sort((a, b) => b.n - a.n)
  const tried: { x: number; y: number; score: number }[] = []
  for (const s of spots) {
    if (tried.length >= 40) break
    if (tried.some((t) => Math.hypot(t.x - s.x, t.y - s.y) < r)) continue
    // The middle of the coloured pixels near the spot.
    let sx = 0
    let sy = 0
    let n = 0
    for (let y = Math.max(0, s.y - half); y < Math.min(h, s.y + half + 1); y++)
      for (let x = Math.max(0, s.x - half); x < Math.min(w, s.x + half + 1); x++)
        if (mask[y * w + x]) {
          sx += x + 0.5
          sy += y + 0.5
          n++
        }
    if (!n) continue
    const cx = sx / n
    const cy = sy / n
    const q = ringsAt(img, mask, cx, cy, r)
    const diff = q.reduce((t, v, k) => t + Math.abs(v - p.profile[k]), 0) / RINGS
    const fill = n / expected
    const sizeOk = fill < 0.5 || fill > 2.2 ? 0.6 : 1
    tried.push({ x: cx, y: cy, score: Math.max(0, 1 - diff * 2) * sizeOk })
  }
  if (!tried.length) return null
  tried.sort((a, b) => b.score - a.score)
  const best = tried[0]
  const next = tried.find((t) => Math.hypot(t.x - best.x, t.y - best.y) > r * 2)
  const sure = best.score >= SURE_SCORE && (!next || best.score - next.score >= SURE_GAP)
  return { x: best.x / w, y: best.y / h, score: Math.round(best.score * 1000) / 1000, sure }
}
