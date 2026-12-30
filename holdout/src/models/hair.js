// Hair: cards of rendered strands, combed over the base head in Blender
// (tools/blender/people/groom.py). Every point knows its nearest corner of
// the body mesh and moves with it, so a style fits whatever skull it is on.
import { artBlob } from '../render/art.js'
import CARDS from '../art/people/hair.json'

let view = null
const nrm = (x, y, z) => {
  const l = Math.hypot(x, y, z) || 1
  return [x / l, y / l, z / l]
}
const smooth = (a, b, x) => {
  const t = Math.max(0, Math.min(1, (x - a) / (b - a)))
  return t * t * (3 - 2 * t)
}
// Where hair grows, on the base head: height by the angle from straight ahead.
const AT = [0, 0.35, 0.6, 0.85, 1.1, 1.35, 1.52, 1.7, 1.9, 2.2, 2.7, 3.15]
const EDGE = {
  m: [1.745, 1.747, 1.743, 1.727, 1.706, 1.684, 1.66, 1.688, 1.672, 1.64, 1.61, 1.603],
  f: [1.744, 1.743, 1.738, 1.722, 1.702, 1.683, 1.666, 1.685, 1.664, 1.632, 1.605, 1.598],
}
// (heights on the base head: chin 1.562, eyes 1.684, brow 1.706, crown 1.797)
export const scalpLine = (female, head) => {
  const L = EDGE[female ? 'f' : 'm']
  const M = [[1.5621, head.lm[5][1]], [1.6839, head.eyes[0][1]], [1.7064, head.lm[6][1]], [1.7973, head.crown]]
  const Y = (y) => {
    const i = y < 1.6839 ? 1 : y < 1.7064 ? 2 : 3
    const [a, A] = M[i - 1], [b, B] = M[i]
    return A + ((y - a) / (b - a)) * (B - A)
  }
  return (th) => {
    const a = Math.abs(Math.atan2(Math.cos(th), Math.sin(th)))
    let i = 1
    while (i < AT.length - 1 && a > AT[i]) i++
    return Y(L[i - 1] + (L[i] - L[i - 1]) * Math.max(0, Math.min(1, (a - AT[i - 1]) / (AT[i] - AT[i - 1]))))
  }
}
// sink key 'strand'; o: { col, weights(p), keep(root, k) -> bool, squash(p) -> metres to pull in, dim }
export function layHair(sink, H, style, o) {
  const [first, cards] = CARDS[style]
  if (!view) {
    const b = artBlob('hair')
    view = new DataView(b.buffer, b.byteOffset, b.length)
  }
  const G = H.D.get
  const { pos } = G
  const n = pos.length / 3
  const q = H.D.q
  const P = H.P
  const K = sink.get('strand')
  let at = first
  for (let c = 0; c < cards.length; c++) {
    const [m, column, shade, layer] = cards[c]
    const from = at
    at += m
    const pts = []
    for (let k = 0; k < m; k++) {
      const e = (from + k) * 12
      const v = view.getUint16(e + 8, true)
      const p = [0, 1, 2].map((a) => view.getInt16(e + a * 2, true) / 16000 + P[v * 3 + a] - pos[a * n + v] / q)
      let ox = view.getInt8(e + 6) / 127, oy = view.getInt8(e + 7) / 127
      const oz = 1 - Math.abs(ox) - Math.abs(oy)
      if (oz < 0) [ox, oy] = [(1 - Math.abs(oy)) * (ox < 0 ? -1 : 1), (1 - Math.abs(ox)) * (oy < 0 ? -1 : 1)]
      p.n = nrm(ox, oy, oz)
      p.w = view.getUint8(e + 10) / 1e4
      p.v = v
      pts.push(p)
    }
    // wisps along a pulled-back hairline read as scratches on the forehead
    if (column === 4 && layer === 2 && (style === 'ponytail' || style === 'bun')) continue
    if (o.keep && !o.keep(pts[0], c, layer)) continue
    if (o.squash) for (const p of pts) {
      const s = o.squash(p)
      if (s < 1) for (let a = 0; a < 3; a++) p[a] = P[p.v * 3 + a] + (p[a] - P[p.v * 3 + a]) * s
    }
    const base = K.p.length / 3
    // as much of the lock as keeps its strands' proportions, tip end first
    let long = 0
    for (let k = 1; k < m; k++) long += Math.hypot(pts[k][0] - pts[k - 1][0], pts[k][1] - pts[k - 1][1], pts[k][2] - pts[k - 1][2])
    const span = Math.min(0.99, Math.max(0.3, long / (pts[1].w * 16) * 1.25))
    const B = (K.b ||= new K.si.constructor(Uint16Array))
    const tone = shade * (o.dim || 1)
    for (let k = 0; k < m; k++) {
      const p = pts[k]
      const a = pts[Math.max(0, k - 1)], b = pts[Math.min(m - 1, k + 1)]
      const d = nrm(b[0] - a[0], b[1] - a[1], b[2] - a[2])
      const s = nrm(d[1] * p.n[2] - d[2] * p.n[1], d[2] * p.n[0] - d[0] * p.n[2], d[0] * p.n[1] - d[1] * p.n[0])
      const w = o.weights(p)
      const t = k / (m - 1)
      const dark = tone * (0.7 + 0.3 * smooth(0, 0.4, t))
      for (const e of [-1, 1]) {
        // the card bows round the head
        K.p.push3(p[0] + s[0] * p.w * e - p.n[0] * p.w * 0.12, p[1] + s[1] * p.w * e - p.n[1] * p.w * 0.12, p[2] + s[2] * p.w * e - p.n[2] * p.w * 0.12)
        const nn = nrm(p.n[0] + s[0] * e * 0.35, p.n[1] + s[1] * e * 0.35, p.n[2] + s[2] * e * 0.35)
        K.n.push3(nn[0], nn[1], nn[2])
        K.uv.push((column + 0.5 + e * 0.47) / 8, 0.012 + (1 - t) * span)
        B.push(1 + Math.round(t * 65000), 0, 0, 0)
        K.c.push3(o.col.r * dark, o.col.g * dark, o.col.b * dark)
        K.si.push(w[0], w[1], w[2], 0)
        K.sw.push(w[3], w[4], w[5], 0)
      }
      if (k) {
        const i = base + k * 2
        K.idx.push3(i - 2, i - 1, i + 1)
        K.idx.push3(i - 2, i + 1, i)
      }
    }
  }
}
