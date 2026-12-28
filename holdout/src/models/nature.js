// Trees, bushes, rocks, flowers and ground clutter. Each builder returns a
// Group made by the modeling kit; the terrain instances them in bulk.
import * as THREE from 'three'
import { Builder, seeded } from './kit.js'
import { fbm3 } from './body.js'
import { mergeVertices } from 'three/addons/utils/BufferGeometryUtils.js'

const TAU = Math.PI * 2
const smoothS = (a, b, x) => {
  const t = Math.max(0, Math.min(1, (x - a) / (b - a)))
  return t * t * (3 - 2 * t)
}
const nrm3 = (v) => {
  const l = Math.hypot(...v) || 1
  return v.map((x) => x / l)
}
const pick = (r, a) => a[Math.floor(r() * a.length)]
// A generator of its own for one part, seeded from the model's: the part may
// draw as many numbers as it likes (fewer in a far-off copy) without moving
// what the rest of the model draws, so near and far copies match in shape.
const branch = (rnd) => seeded(Math.floor(rnd() * 4294967296))

// Far-off trees are built again with a fraction of the geometry: flat cards,
// fewer of them, coarser trunks and cones. The camp draws these past a
// distance (see Scatter in terrain.js), where the difference is a few pixels.
let LOW = false
export function lowDetail(fn) {
  LOW = true
  try {
    return fn()
  } finally {
    LOW = false
  }
}

// Smooth lumpy sphere: weld the icosphere first so displacement can't crack it.
export function smoothBlob(r, detail, noise, squash, rnd) {
  let g = new THREE.IcosahedronGeometry(r, detail)
  g.deleteAttribute('normal')
  g.deleteAttribute('uv')
  g = mergeVertices(g, 1e-4)
  const p = g.attributes.position
  for (let i = 0; i < p.count; i++) {
    const k = 1 + (rnd() - 0.5) * noise
    p.setXYZ(i, p.getX(i) * k, p.getY(i) * k * squash, p.getZ(i) * k)
  }
  g.computeVertexNormals()
  // spherical UVs so the leaf texture wraps the blob
  const uv = new Float32Array(p.count * 2)
  for (let i = 0; i < p.count; i++) {
    const x = p.getX(i)
    const y = p.getY(i)
    const z = p.getZ(i)
    uv[i * 2] = (Math.atan2(z, x) / (Math.PI * 2) + 0.5) * r * 6
    uv[i * 2 + 1] = (y / r) * r * 2
  }
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
  return g
}
function blob(b, r, o, rnd) {
  b.add(smoothBlob(r, o.detail ?? 2, o.noise ?? 0.3, o.squash ?? 0.85, rnd), o)
}
// ---------------------------------------------------------------- tree parts
// A tapered limb along a smooth curve through pts, radius r0 -> r1.
export function limb(b, pts, r0, r1, o = {}) {
  const curve = new THREE.CatmullRomCurve3(pts.map((p) => new THREE.Vector3(...p)), false, 'catmullrom', 0.4)
  const segs = LOW ? Math.max(2, Math.ceil((o.segs ?? Math.max(3, pts.length * 3)) / 2)) : o.segs ?? Math.max(3, pts.length * 3)
  const rad = LOW ? Math.min(o.radial ?? 7, 5) : o.radial ?? 7
  const frames = curve.computeFrenetFrames(segs, false)
  const pos = []
  const nrm = []
  const uv = []
  const P = new THREE.Vector3()
  for (let i = 0; i <= segs; i++) {
    const t = i / segs
    curve.getPointAt(t, P)
    const r = r0 + (r1 - r0) * Math.pow(t, 0.85)
    const N = frames.normals[i]
    const B = frames.binormals[i]
    for (let j = 0; j <= rad; j++) {
      const a = (j / rad) * TAU
      const cx = Math.cos(a)
      const cy = Math.sin(a)
      const nx = cx * N.x + cy * B.x
      const ny = cx * N.y + cy * B.y
      const nz = cx * N.z + cy * B.z
      pos.push(P.x + nx * r, P.y + ny * r, P.z + nz * r)
      nrm.push(nx, ny, nz)
      uv.push((j / rad) * Math.max(0.3, r * 6), t * curve.getLength() * 0.7)
    }
  }
  const idx = []
  for (let i = 0; i < segs; i++) for (let j = 0; j < rad; j++) {
    const a = i * (rad + 1) + j
    const c = a + rad + 1
    idx.push(a, c, a + 1, c, c + 1, a + 1)
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nrm, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
  g.setIndex(idx)
  b.add(g, { mat: o.mat ?? 'bark', color: o.color ?? '#ffffff', ao: o.ao ?? 0.25 })
  return curve
}
// A foliage card: a quad with 0..1 UVs, centred at the origin, facing +z,
// bent slightly so it doesn't read as a flat sheet.
export function card(b, w, h, o) {
  const g = new THREE.PlaneGeometry(w, h, LOW ? 1 : 2, LOW ? 1 : 2)
  const p = g.attributes.position
  for (let i = 0; i < p.count; i++) {
    const x = p.getX(i) / (w / 2)
    const y = p.getY(i) / (h / 2)
    p.setZ(i, -(x * x + y * y) * (o.bend ?? 0.12) * Math.min(w, h))
  }
  g.computeVertexNormals()
  b.add(g, { ao: 0, ...o })
}
// Leaf cards gathered into one geometry, lit as the crown they belong to:
// every card takes the crown's outward normal, so light rolls round the whole
// mass instead of flickering card by card.
class Leaves {
  constructor() {
    this.p = []
    this.n = []
    this.uv = []
    this.c = []
    this.i = []
  }
  // centre, the way it faces, its roll, its size, colour, and the light normal
  add(x, y, z, f, roll, w, h, col, nx, ny, nz, bend = 0.12) {
    const F = f
    const l = Math.hypot(F[0], F[1], F[2]) || 1
    const fx = F[0] / l, fy = F[1] / l, fz = F[2] / l
    let rx = fz, rz = -fx
    const rl = Math.hypot(rx, rz)
    if (rl < 1e-3) (rx = 1), (rz = 0)
    else (rx /= rl), (rz /= rl)
    const ux = fy * rz, uy = fz * rx - fx * rz, uz = -fy * rx
    const c = Math.cos(roll), s = Math.sin(roll)
    const X = [rx * c + ux * s, uy * s, rz * c + uz * s]
    const Y = [ux * c - rx * s, uy * c, uz * c - rz * s]
    const seg = LOW ? 1 : 2
    const b0 = this.p.length / 3
    for (let j = 0; j <= seg; j++) for (let i = 0; i <= seg; i++) {
      const u = (i / seg) * 2 - 1, v = (j / seg) * 2 - 1
      const d = -(u * u + v * v) * bend * Math.min(w, h)
      const a = (u * w) / 2, e = (v * h) / 2
      this.p.push(x + X[0] * a + Y[0] * e + fx * d, y + X[1] * a + Y[1] * e + fy * d, z + X[2] * a + Y[2] * e + fz * d)
      this.n.push(nx, ny, nz)
      this.uv.push((u + 1) / 2, (v + 1) / 2)
      this.c.push(col.r, col.g, col.b)
    }
    const k = seg + 1
    for (let j = 0; j < seg; j++) for (let i = 0; i < seg; i++) {
      const a = b0 + j * k + i
      this.i.push(a, a + 1, a + k + 1, a, a + k + 1, a + k)
    }
  }
  // a bough running outward from the trunk along (dx, dz): middle at r, y;
  // slope is its fall, roll its turn about its own length
  along(dx, dz, r, y, len, w, slope, roll, col, n) {
    const l = Math.hypot(1, slope)
    const X = [dx / l, slope / l, dz / l]
    const S = [-dz, 0, dx]
    const U = [-(slope / l) * dx, 1 / l, -(slope / l) * dz]
    const c = Math.cos(roll), s = Math.sin(roll)
    const Y = [S[0] * c + U[0] * s, U[1] * s, S[2] * c + U[2] * s]
    const seg = LOW ? 1 : 3
    const b0 = this.p.length / 3
    for (let i = 0; i <= seg; i++) for (let j = 0; j <= 1; j++) {
      const u = (i / seg) * 2 - 1, v = j * 2 - 1
      // the tip bends down
      const d = -(Math.max(0, u) ** 2) * len * 0.07
      const a = (u * len) / 2, e = (v * w) / 2
      this.p.push(dx * r + X[0] * a + Y[0] * e, y + X[1] * a + Y[1] * e + d, dz * r + X[2] * a + Y[2] * e)
      this.n.push(n[0], n[1], n[2])
      this.uv.push((u + 1) / 2, j)
      const k = 0.55 + 0.45 * ((u + 1) / 2)
      this.c.push(col.r * k, col.g * k, col.b * k)
    }
    for (let i = 0; i < seg; i++) {
      const a = b0 + i * 2
      this.i.push(a, a + 2, a + 3, a, a + 3, a + 1)
    }
  }
  build(b, mat) {
    if (!this.i.length) return
    const g = new THREE.BufferGeometry()
    g.setAttribute('position', new THREE.Float32BufferAttribute(this.p, 3))
    g.setAttribute('normal', new THREE.Float32BufferAttribute(this.n, 3))
    g.setAttribute('uv', new THREE.Float32BufferAttribute(this.uv, 2))
    g.setAttribute('color', new THREE.Float32BufferAttribute(this.c, 3))
    g.setIndex(this.i)
    b.add(g, { mat, keepColor: true, ao: 0 })
  }
}
// A clump of leaves round a point: dim leaves inside, bright ones over them.
// o.crown: the middle of the whole crown, for the light.
export function leafClump(b, x, y, z, r, outer, o = {}) {
  const rnd = branch(outer)
  const L = o.into ?? new Leaves()
  const n = LOW ? Math.ceil((o.n ?? 9) * 0.6) : o.n ?? 9
  const greens = (o.colors ?? ['#ffffff', '#eef4e4', '#dde8cc', '#f8fff0']).map((c) => new THREE.Color(c))
  const C = o.crown ?? [x, y - r * 0.5, z]
  const inner = LOW ? 2 : 4
  for (let i = 0; i < n + inner; i++) {
    const deep = i < inner
    // spread evenly over the ball, a little more on top
    const u = 1 - ((i + 0.5) / (n + inner)) * 1.75
    const a = i * 2.39996 + rnd() * 0.9
    const q = Math.sqrt(Math.max(0, 1 - u * u))
    const sx = q * Math.cos(a), sy = u, sz = q * Math.sin(a)
    const d = deep ? r * 0.12 : r * (0.42 + rnd() * 0.33)
    const size = r * (deep ? 1.5 : 1.15 + rnd() * 0.45) * (LOW ? 1.3 : 1)
    const px = x + sx * d, py = y + sy * d * 0.85, pz = z + sz * d
    let nx = px - C[0], ny = (py - C[1]) * 1.1 + r * 0.35, nz = pz - C[2]
    const l = Math.hypot(nx, ny, nz) || 1
    nx /= l
    ny /= l
    nz /= l
    // darker inside and underneath, lighter at the crown's rim
    const k = deep ? 0.42 : 0.72 + 0.3 * Math.max(0, ny) + rnd() * 0.12
    const col = pick(rnd, greens).clone().multiplyScalar(k)
    const f = deep ? [rnd() - 0.5, rnd() * 0.6 + 0.1, rnd() - 0.5] : [sx + (rnd() - 0.5) * 0.7, sy * 0.7 + 0.25 + (rnd() - 0.5) * 0.5, sz + (rnd() - 0.5) * 0.7]
    L.add(px, py, pz, f, rnd() * TAU, size, size, col, nx, ny, nz)
  }
  if (!o.into) L.build(b, o.mat ?? 'leafCard')
}

// ---------------------------------------------------------------- trees
// Conifer: a tapered trunk with whorls of drooping boughs, dim twigs filling
// the middle.
export function pineModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const h = o.h ?? 7 + rnd() * 3
  const tr = 0.17 + rnd() * 0.06
  limb(b, [[0, -0.1, 0], [0, h * 0.4, 0], [(rnd() - 0.5) * 0.15, h * 0.98, (rnd() - 0.5) * 0.15]], tr, 0.03, { color: '#d8ccc0', radial: 8 })
  for (let i = 0; i < 4; i++) {
    const a = (i / 4) * TAU + rnd()
    // too small to see from afar
    if (!LOW) limb(b, [[0, 0.35, 0], [Math.cos(a) * 0.3, 0.06, Math.sin(a) * 0.3], [Math.cos(a) * 0.55, -0.05, Math.sin(a) * 0.55]], tr * 0.55, 0.04, { color: '#c8bcb0', radial: 5 })
  }
  const dead = !!o.dead
  const tints = (dead ? ['#a88a58', '#b8986a'] : ['#ffffff', '#e4eedc', '#eef6e6', '#d4e4cc', '#f8fff0']).map((c) => new THREE.Color(c))
  const L = new Leaves()
  const cl = Math.cos, sl = Math.sin
  const whorls = LOW ? 10 : 15
  const low = 0.16 + rnd() * 0.06
  for (let i = 0; i < whorls; i++) {
    const t = i / (whorls - 1)
    const y = h * (low + t * (0.985 - low))
    // full skirts below, a slim leader above
    const reach = Math.pow(1 - t, 0.85) * h * 0.29 + 0.16
    const n = Math.max(LOW ? 3 : 4, Math.round((LOW ? 5 : 8) - t * 4))
    const a0 = i * 1.1 + rnd() * 0.5
    const droop = 0.42 - t * 0.75
    for (let k = 0; k < n; k++) {
      const a = a0 + (k / n) * TAU + (rnd() - 0.5) * 0.35
      const len = reach * (0.82 + rnd() * 0.34)
      const dx = cl(a), dz = sl(a)
      const cy = y - (len * droop) / 2
      const lit = 0.62 + 0.38 * t + rnd() * 0.12
      const c = pick(rnd, tints)
      // the bough seen from above, the same bough hanging, and dim twigs by the trunk
      const nn = nrm3([dx * 0.8, 0.75, dz * 0.8])
      const W = len * (LOW ? 0.95 : 0.8)
      L.along(dx, dz, len * 0.54, cy, len * 1.12, W, -droop, 0.25, c.clone().multiplyScalar(lit), nn)
      L.along(dx, dz, len * 0.5, cy - 0.1, len * 0.98, W * 0.75, -droop - 0.12, 1.15, c.clone().multiplyScalar(lit * 0.72), nn)
      if (!LOW && k % 2 === 0) L.along(dx, dz, len * 0.26, y - 0.12, len * 0.62, W * 0.9, -0.2, -0.9, c.clone().multiplyScalar(0.34), nn)
    }
  }
  for (let k = 0; k < 3; k++) L.add(0, h * 1.0, 0, [cl((k / 3) * Math.PI), 0, sl((k / 3) * Math.PI)], Math.PI / 2, 0.9, 0.42, tints[0], 0, 1, 0, 0.02)
  L.build(b, 'needleCard')
  return b.build()
}
// Broadleaf: a flared trunk that forks into curving limbs; each limb ends in
// clumps of leaf cards around a dark core.
export function broadleafModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const h = o.h ?? 5.5 + rnd() * 2.5
  const autumn = !!o.autumn
  const key = autumn ? 'leafCardAutumn' : 'leafCard'
  const lean = [(rnd() - 0.5) * 0.4, (rnd() - 0.5) * 0.4]
  const fork = [lean[0], h * 0.45, lean[1]]
  const trunkR = 0.2 + rnd() * 0.06
  limb(b, [[0, -0.15, 0], [lean[0] * 0.3, h * 0.2, lean[1] * 0.3], fork], trunkR, trunkR * 0.7, { color: '#b8a898', radial: 9 })
  // root flare
  for (let i = 0; i < 5; i++) {
    const a = (i / 5) * TAU + rnd() * 0.4
    limb(b, [[0, 0.5, 0], [Math.cos(a) * 0.25, 0.12, Math.sin(a) * 0.25], [Math.cos(a) * 0.6, -0.05, Math.sin(a) * 0.6]], trunkR * 0.6, 0.04, { color: '#a89888', radial: 6 })
  }
  const limbs = 3 + Math.floor(rnd() * 3)
  const ends = []
  for (let i = 0; i < limbs; i++) {
    const a = (i / limbs) * TAU + rnd() * 0.8
    const out = 1.2 + rnd() * 1.1
    const up = h * (0.32 + rnd() * 0.2)
    const mid = [fork[0] + Math.cos(a) * out * 0.45, fork[1] + up * 0.55, fork[2] + Math.sin(a) * out * 0.45]
    const end = [fork[0] + Math.cos(a) * out, fork[1] + up, fork[2] + Math.sin(a) * out]
    limb(b, [fork, mid, end], trunkR * 0.62, 0.05, { color: '#b8a898', radial: 7 })
    ends.push(end)
    // a side branch from the middle of each limb
    const a2 = a + (rnd() < 0.5 ? -1 : 1) * (0.7 + rnd() * 0.5)
    const end2 = [mid[0] + Math.cos(a2) * 0.9, mid[1] + 0.5 + rnd() * 0.6, mid[2] + Math.sin(a2) * 0.9]
    limb(b, [mid, [(mid[0] + end2[0]) / 2, (mid[1] + end2[1]) / 2 + 0.1, (mid[2] + end2[2]) / 2], end2], 0.07, 0.03, { color: '#b8a898', radial: 5 })
    ends.push(end2)
  }
  ends.push([fork[0], fork[1] + h * 0.55, fork[2]])
  // one crown: clumps at the limb ends and round the middle, lit together
  const crown = [fork[0], fork[1] + h * 0.2, fork[2]]
  const L = new Leaves()
  const clump = (x, y, z, r, n) => leafClump(b, x, y, z, r, rnd, { into: L, crown, n })
  for (const e of ends) clump(e[0], e[1] + 0.2, e[2], 1.0 + rnd() * 0.45, 12)
  for (let i = 0; i < 6; i++) {
    const a = (i / 6) * TAU + rnd() * 0.5
    const d = 0.75 + rnd() * 0.55
    clump(fork[0] + Math.cos(a) * d, fork[1] + h * (0.2 + rnd() * 0.3), fork[2] + Math.sin(a) * d, 1.05 + rnd() * 0.35, 10)
  }
  L.build(b, key)
  return b.build()
}
export function deadTreeModel(seed = 1) {
  const rnd = seeded(seed)
  const b = new Builder()
  const h = 4.5 + rnd() * 2.5
  const top = [(rnd() - 0.5) * 0.5, h, (rnd() - 0.5) * 0.5]
  limb(b, [[0, -0.1, 0], [0.05, h * 0.5, -0.05], top], 0.22, 0.04, { color: '#b8aca0', radial: 8 })
  for (let i = 0; i < 5; i++) {
    const a = rnd() * TAU
    const y0 = h * (0.35 + rnd() * 0.45)
    const len = 0.9 + rnd() * 1.3
    const mid = [Math.cos(a) * len * 0.5, y0 + 0.35, Math.sin(a) * len * 0.5]
    const end = [Math.cos(a) * len, y0 + 0.5 + rnd() * 1.1, Math.sin(a) * len]
    limb(b, [[0, y0, 0], mid, end], 0.08, 0.015, { color: '#b8aca0', radial: 5 })
    const a2 = a + (rnd() - 0.5) * 1.5
    limb(b, [mid, [mid[0] + Math.cos(a2) * 0.6, mid[1] + 0.5 + rnd() * 0.4, mid[2] + Math.sin(a2) * 0.6]], 0.04, 0.01, { color: '#b8aca0', radial: 4 })
  }
  for (let i = 0; i < 4; i++) {
    const a = (i / 4) * TAU + rnd()
    limb(b, [[0, 0.45, 0], [Math.cos(a) * 0.3, 0.1, Math.sin(a) * 0.3], [Math.cos(a) * 0.65, -0.05, Math.sin(a) * 0.65]], 0.12, 0.03, { color: '#a89c90', radial: 5 })
  }
  return b.build()
}
export function bushModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const s = o.s ?? 1
  const tints = o.colors ? o.colors.map((c) => c) : ['#ffffff', '#e8f0d8', '#d8e4c8', '#f0f8e0']
  const n = 3 + Math.floor(rnd() * 2)
  for (let i = 0; i < n; i++) {
    const a = rnd() * TAU
    const d = rnd() * 0.4 * s
    leafClump(b, Math.cos(a) * d, (0.4 + rnd() * 0.2) * s, Math.sin(a) * d, (0.45 + rnd() * 0.25) * s, rnd, { colors: tints, n: 9 })
  }
  if (o.berries) for (let i = 0; i < 14; i++) b.sphere(0.035, { mat: 'gloss', color: o.berries, x: (rnd() - 0.5) * 0.9 * s, y: (0.35 + rnd() * 0.45) * s, z: (rnd() - 0.5) * 0.9 * s, ws: 6, hs: 4 })
  return b.build()
}
export function boulderModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const s = o.s ?? 1
  const tone = pick(rnd, ['#9a948a', '#8a8478', '#a39c90', '#7e786e'])
  const M = new THREE.Color(tone)
  const moss = new THREE.Color('#5a6e34')
  const dark = M.clone().multiplyScalar(0.62)
  const stone = (r, x, y, z, sq) => {
    let g = new THREE.IcosahedronGeometry(1, LOW ? 2 : r > s * 0.6 ? 6 : 4)
    g.deleteAttribute('normal')
    g.deleteAttribute('uv')
    g = mergeVertices(g, 1e-4)
    const p = g.attributes.position
    const sd = rnd() * 50
    // a few flat faces split off by frost, then weather over the lot
    const cuts = []
    for (let i = 0; i < 9; i++) {
      const u = rnd() * 1.7 - 0.7, a = rnd() * TAU, q = Math.sqrt(Math.max(0, 1 - u * u))
      cuts.push([q * Math.cos(a), u, q * Math.sin(a), 0.66 + rnd() * 0.24])
    }
    const col = new Float32Array(p.count * 3)
    const rough = new Float32Array(p.count)
    for (let i = 0; i < p.count; i++) {
      let px = p.getX(i), py = p.getY(i), pz = p.getZ(i)
      let k = 1
      for (const c of cuts) {
        const d = px * c[0] + py * c[1] + pz * c[2]
        if (d > c[3]) k = Math.min(k, c[3] / d)
      }
      const n1 = fbm3(px * 1.7 + sd, py * 1.7, pz * 1.7) - 0.5
      const n2 = fbm3(px * 5 + sd, py * 6.5, pz * 5) - 0.5
      rough[i] = n2
      k *= 1 + n1 * 0.34 + n2 * 0.13
      px *= k * r
      py = Math.max(-0.3 * r, py * k * r * sq)
      pz *= k * r * (0.86 + 0.2 * Math.sin(sd))
      p.setXYZ(i, px, py, pz)
    }
    g.computeVertexNormals()
    const N = g.attributes.normal
    const uv = new Float32Array(p.count * 2)
    for (let i = 0; i < p.count; i++) {
      const up = N.getY(i)
      const w = o.moss === false ? 0 : smoothS(0.55, 0.9, up + rough[i] * 0.9) * 0.8
      const c = M.clone().lerp(dark, smoothS(0.05, -0.2, rough[i]) * 0.8 + smoothS(0.1 * r, -0.25 * r, p.getY(i)) * 0.4).lerp(moss, w)
      col.set([c.r, c.g, c.b], i * 3)
      uv[i * 2] = (p.getX(i) + p.getY(i) * 0.4) * 0.7
      uv[i * 2 + 1] = (p.getZ(i) + p.getY(i) * 0.7) * 0.7
    }
    g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
    g.setAttribute('color', new THREE.BufferAttribute(col, 3))
    b.add(g, { mat: 'concrete', keepColor: true, ao: 0, x, y, z, ry: rnd() * TAU })
  }
  stone(s, 0, s * 0.2, 0, 0.66)
  if (rnd() < 0.7) stone(s * 0.42, s * 0.95, s * 0.1, s * 0.3, 0.7)
  if (rnd() < 0.5) stone(s * 0.24, s * 0.5, s * 0.05, s * 0.95, 0.75)
  return b.build()
}
export function stumpModel(seed = 1) {
  const rnd = seeded(seed)
  const b = new Builder()
  const r = 0.22 + rnd() * 0.12
  const h = 0.25 + rnd() * 0.3
  b.cyl(r, r * 1.2, h, { mat: 'bark', color: '#ffffff', y: h / 2, seg: 10 })
  b.cyl(r * 0.92, r * 0.92, 0.015, { mat: 'wood', color: '#e8d0a0', y: h + 0.003, seg: 10 })
  for (let i = 0; i < 4; i++) {
    const a = (i / 4) * TAU + rnd()
    b.box(0.09, 0.1, r * 1.1, { mat: 'bark', color: '#ffffff', x: Math.cos(a) * r, y: 0.04, z: Math.sin(a) * r, ry: -a + Math.PI / 2, rx: 0.4 })
  }
  return b.build()
}
export function fallenLogModel(seed = 1) {
  const rnd = seeded(seed)
  const b = new Builder()
  const len = 3 + rnd() * 2.5
  const r = 0.18 + rnd() * 0.1
  b.cyl(r * 0.9, r, len, { mat: 'bark', color: '#e8e0d8', y: r * 0.9, rz: Math.PI / 2, seg: 10 })
  b.cyl(r * 0.85, r * 0.85, 0.015, { mat: 'wood', color: '#c8a878', x: len / 2 + 0.005, y: r * 0.9, rz: Math.PI / 2, seg: 10 })
  for (let i = 0; i < 3; i++) blob(b, 0.18, { mat: 'leaf', color: '#5a6a30', x: (rnd() - 0.5) * len, y: r * 1.7, z: (rnd() - 0.5) * 0.2, squash: 0.4 }, rnd)
  return b.build()
}
export function flowersModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const cols = o.colors ?? ['#e8d040', '#f0f0e8', '#c84a8a', '#8a6ad8', '#e87a3a']
  const col = pick(rnd, cols)
  for (let i = 0; i < 7; i++) {
    const x = (rnd() - 0.5) * 0.5
    const z = (rnd() - 0.5) * 0.5
    const h = 0.25 + rnd() * 0.25
    b.cyl(0.006, 0.006, h, { mat: 'leaf', color: '#4a7a30', x, y: h / 2, z, seg: 3, shadow: false })
    b.sphere(0.035, { mat: 'leaf', color: col, x, y: h, z, sy: 0.5, ws: 6, hs: 3, shadow: false })
  }
  return b.build()
}
export function reedsModel(seed = 1) {
  const rnd = seeded(seed)
  const b = new Builder()
  for (let i = 0; i < 12; i++) {
    const a = rnd() * TAU
    const d = rnd() * 0.4
    const h = 0.7 + rnd() * 0.7
    b.beam([Math.cos(a) * d, 0, Math.sin(a) * d], [Math.cos(a) * (d + 0.15), h, Math.sin(a) * (d + 0.15)], 0.02, 0.02, { mat: 'leaf', color: pick(rnd, ['#6a7a3a', '#8a8a4a', '#5a6a30']), shadow: false })
    if (rnd() < 0.4) b.capsule(0.025, 0.12, { mat: 'leaf', color: '#5a3a22', x: Math.cos(a) * (d + 0.15), y: h, z: Math.sin(a) * (d + 0.15), seg: 5, shadow: false })
  }
  return b.build()
}

// A grass tuft: a cluster of curved, tapered blades with upward normals.
export function grassTuftGeometry(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const pos = []
  const col = []
  const n = o.blades ?? 9
  const H = o.h ?? 0.5
  for (let i = 0; i < n; i++) {
    const a = rnd() * TAU
    const d = rnd() * 0.12
    const bx = Math.cos(a) * d
    const bz = Math.sin(a) * d
    const h = H * (0.55 + rnd() * 0.6)
    const w = 0.035 + rnd() * 0.025
    const lean = 0.15 + rnd() * 0.35
    const dirA = a + (rnd() - 0.5) * 1.2
    const dx = Math.cos(dirA)
    const dz = Math.sin(dirA)
    const px = -dz
    const pz = dx
    const segs = 3
    let prev = null
    for (let s = 0; s <= segs; s++) {
      const t = s / segs
      const y = h * t
      const off = lean * h * t * t
      const cx = bx + dx * off
      const cz = bz + dz * off
      const ww = w * (1 - t * 0.92)
      const L = [cx - px * ww, y, cz - pz * ww]
      const R = [cx + px * ww, y, cz + pz * ww]
      const shade = 0.42 + t * 0.62
      if (prev) {
        pos.push(...prev.L, ...prev.R, ...R, ...prev.L, ...R, ...L)
        const pc = prev.c
        col.push(pc, pc, pc, pc, pc, pc, shade, shade, shade, pc, pc, pc, shade, shade, shade, shade, shade, shade)
      }
      prev = { L, R, c: shade }
    }
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
  const nrm = new Float32Array(pos.length)
  for (let i = 0; i < nrm.length; i += 3) nrm[i + 1] = 1
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nrm, 3))
  g.computeBoundingSphere()
  return g
}
