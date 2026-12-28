// Shaped solids for handles, stocks, blades and tool heads: rounded sections
// carried along a line in the y-z plane (x is always side to side).
import * as THREE from 'three'
import { texScale, texGrain } from '../render/materials.js'

const cr = (a, b, c, d, t) => {
  // Catmull-Rom, held inside its two ends so nothing bulges past a station
  const v = 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
  const lo = Math.min(b, c), hi = Math.max(b, c), s = (hi - lo) * 0.25
  return Math.max(lo - s, Math.min(hi + s, v))
}
function mesh(b, pos, uv, idx, o, col) {
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
  if (col) g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
  g.setIndex(idx)
  g.computeVertexNormals()
  b.add(g, { ao: 0, ...o, ...(col ? { keepColor: true } : {}) })
}
// st: [[z, y, halfWidth, halfHeight, squareness = 2.4], ...]
// o.k: steps between stations; o.seg: points round; o.x, y, z, rx...: place
// o.tint(c, z, y, x): colour per point
export function loft(b, st, o = {}) {
  const k = o.k ?? 4, N = o.seg ?? 20
  const rows = []
  for (let i = 0; i < st.length - 1; i++) {
    const [p, q, r, s] = [st[Math.max(0, i - 1)], st[i], st[i + 1], st[Math.min(st.length - 1, i + 2)]]
    for (let j = 0; j < k; j++) rows.push([0, 1, 2, 3, 4].map((e) => cr(p[e] ?? 2.4, q[e] ?? 2.4, r[e] ?? 2.4, s[e] ?? 2.4, j / k)))
  }
  const l = st[st.length - 1]
  rows.push([l[0], l[1], l[2], l[3], l[4] ?? 2.4])
  const pos = [], uv = [], idx = [], col = o.tint ? [] : null
  const c = new THREE.Color(), base = new THREE.Color(o.color || '#ffffff')
  const ts = 1 / (o.uv ?? texScale(o.mat || 'plain'))
  const grain = texGrain(o.mat || 'plain')
  let run = 0
  rows.forEach((r, i) => {
    const a = rows[Math.max(0, i - 1)], d = rows[Math.min(rows.length - 1, i + 1)]
    let tz = d[0] - a[0], ty = d[1] - a[1]
    const L = Math.hypot(tz, ty) || 1
    tz /= L
    ty /= L
    if (i) run += Math.hypot(r[0] - rows[i - 1][0], r[1] - rows[i - 1][1])
    const e = 2 / r[4]
    const per = 2 * Math.PI * Math.sqrt((r[2] ** 2 + r[3] ** 2) / 2)
    for (let j = 0; j <= N; j++) {
      const t = (j / N) * Math.PI * 2
      const C = Math.cos(t), S = Math.sin(t)
      const u = Math.sign(C) * Math.abs(C) ** e * r[2]
      const v = Math.sign(S) * Math.abs(S) ** e * r[3]
      const p = [u, r[1] + v * tz, r[0] - v * ty]
      pos.push(...p)
      grain ? uv.push(run * ts, (j / N) * per * ts) : uv.push((j / N) * per * ts, run * ts)
      if (col) {
        c.copy(base)
        o.tint(c, p[2], p[1], p[0])
        col.push(c.r, c.g, c.b)
      }
    }
  })
  const M = N + 1
  for (let i = 0; i < rows.length - 1; i++) for (let j = 0; j < N; j++) {
    const a = i * M + j, d = a + M
    idx.push(a, a + 1, d, a + 1, d + 1, d)
  }
  // flat ends, with their own edge
  for (const [i, dir] of [[0, -1], [rows.length - 1, 1]]) {
    const n0 = pos.length / 3
    for (let j = 0; j <= N; j++) {
      const q = (i * M + j) * 3
      pos.push(pos[q], pos[q + 1], pos[q + 2])
      uv.push(pos[q] * ts, pos[q + 1] * ts)
      if (col) col.push(col[q], col[q + 1], col[q + 2])
    }
    pos.push(0, rows[i][1], rows[i][0])
    uv.push(0, rows[i][1] * ts)
    if (col) col.push(col[i * M * 3], col[i * M * 3 + 1], col[i * M * 3 + 2])
    for (let j = 0; j < N; j++) dir > 0 ? idx.push(n0 + j, n0 + j + 1, n0 + N + 1) : idx.push(n0 + j + 1, n0 + j, n0 + N + 1)
  }
  mesh(b, pos, uv, idx, o, col)
  return b
}
// A blade up the y axis, its edge towards -z: rows of
// [y, z of the spine, z of the edge, half thickness at the spine]; the grind
// starts `o.grind` of the way from spine to edge.
export function blade(b, rows, o = {}) {
  const gr = o.grind ?? 0.62
  const steel = { mat: 'steel', color: '#a9aeb2', ...o }
  const flat = { ...steel, ...(o.flat || {}) }
  const face = (A, B, q) => {
    const pos = [], uv = [], idx = []
    rows.forEach((r) => {
      pos.push(...A(r), ...B(r))
      uv.push(0, r[0] * 3, 0.2, r[0] * 3)
    })
    for (let i = 0; i < rows.length - 1; i++) {
      const a = i * 2
      idx.push(a, a + 2, a + 1, a + 1, a + 2, a + 3)
    }
    // both windings are tried so the outside always faces out
    const [p0, p1, p2] = [0, 2, 1].map((i) => new THREE.Vector3(...pos.slice(i * 3, i * 3 + 3)))
    const n = p1.clone().sub(p0).cross(p2.clone().sub(p0))
    const want = q.w
    if (n.dot(new THREE.Vector3(...want)) < 0) for (let i = 0; i < idx.length; i += 3) [idx[i + 1], idx[i + 2]] = [idx[i + 2], idx[i + 1]]
    mesh(b, pos, uv, idx, q.m)
  }
  for (const s of [1, -1]) {
    const mid = (r) => [s * r[3] * 0.92, r[0], r[1] + (r[2] - r[1]) * gr]
    face((r) => [s * r[3], r[0], r[1]], mid, { m: flat, w: [s, 0, 0] })
    face(mid, (r) => [0, r[0], r[2]], { m: steel, w: [s, 0, 0] })
  }
  face((r) => [r[3], r[0], r[1]], (r) => [-r[3], r[0], r[1]], { m: flat, w: [0, 0, 1] })
  return b
}
