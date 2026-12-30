// Trees, bushes, rocks, flowers and ground clutter. Each builder returns a
// Group made by the modeling kit; the terrain instances them in bulk.
import * as THREE from 'three'
import { Builder, seeded } from './kit.js'
import { artBlob } from '../render/art.js'
import { mergeVertices } from 'three/addons/utils/BufferGeometryUtils.js'

const TAU = Math.PI * 2
const smoothS = (a, b, x) => {
  const t = Math.max(0, Math.min(1, (x - a) / (b - a)))
  return t * t * (3 - 2 * t)
}
const pick = (r, a) => a[Math.floor(r() * a.length)]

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
// ---------------------------------------------------------------- grown trees
// Trees and rocks come from Blender (tools/blender/land/trees.py): limbs as
// curves with radii, and where each leafy spray hangs. Near and far copies
// are skinned from the same data.
function openBlob(name) {
  const b = artBlob(name)
  const n = new DataView(b.buffer, b.byteOffset).getUint32(0, true)
  const at = JSON.parse(new TextDecoder().decode(b.subarray(4, 4 + n)))
  // a copy: the bytes in the page may sit at an odd address
  return { at, d: new Int16Array(b.slice(4 + n).buffer) }
}
let treeBlob = null
let rockBlob = null
const grown = new Map()
function grownTree(name) {
  if (grown.has(name)) return grown.get(name)
  treeBlob ??= openBlob('landTrees')
  const { at, d } = treeBlob
  const T = at[name]
  let o = T.o
  const curves = (ns) => ns.map((n) => {
    const c = []
    for (let i = 0; i < n; i++, o += 4) c.push([d[o] / 2000, d[o + 1] / 2000, d[o + 2] / 2000, d[o + 3] / 20000])
    return c
  })
  const t = { limbs: curves(T.limbs), roots: curves(T.roots), cards: d.subarray(o, o + T.cards * 17), n: T.cards }
  grown.set(name, t)
  return t
}
// A limb through points with their own radii. The bark's grain runs along it.
function skin(b, pts, o = {}) {
  const V = (p) => new THREE.Vector3(p[0], p[1], p[2])
  const n = pts.length
  const r0 = pts[0][3]
  const rad = LOW ? (r0 > 0.09 ? 5 : 3) : r0 > 0.12 ? 9 : r0 > 0.05 ? 6 : 4
  const wrap = Math.max(1, Math.round(r0 * 4.5)) * (r0 < 0.05 ? 0.35 : 1)
  const pos = []
  const nrm = []
  const uv = []
  const col = []
  const c0 = new THREE.Color(o.color ?? '#ffffff')
  const D = new THREE.Vector3()
  let A = null
  let len = 0
  for (let i = 0; i < n; i++) {
    const P = V(pts[i])
    D.copy(V(pts[Math.min(n - 1, i + 1)])).sub(V(pts[Math.max(0, i - 1)])).normalize()
    if (!A) A = new THREE.Vector3(Math.abs(D.x) < 0.8 ? 1 : 0, 0, Math.abs(D.x) < 0.8 ? 0 : 1)
    A.addScaledVector(D, -A.dot(D)).normalize()
    const B = new THREE.Vector3().crossVectors(D, A)
    if (i) len += P.distanceTo(V(pts[i - 1]))
    // dark at the foot, and up in the crown's shade
    const k = o.shade ? o.shade(P) : 1
    for (let j = 0; j <= rad; j++) {
      const a = (j / rad) * TAU
      const x = Math.cos(a), y = Math.sin(a)
      const nx = x * A.x + y * B.x, ny = x * A.y + y * B.y, nz = x * A.z + y * B.z
      const r = pts[i][3] * (o.flute && !LOW ? 1 + o.flute(P.y) * Math.cos(a * 5 + 1) : 1)
      pos.push(P.x + nx * r, P.y + ny * r, P.z + nz * r)
      nrm.push(nx, ny, nz)
      uv.push((j / rad) * wrap, len / 1.4)
      col.push(c0.r * k, c0.g * k, c0.b * k)
    }
  }
  const idx = []
  for (let i = 0; i < n - 1; i++) for (let j = 0; j < rad; j++) {
    const a = i * (rad + 1) + j
    const c = a + rad + 1
    idx.push(a, a + 1, c, c, a + 1, c + 1)
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nrm, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
  g.setIndex(idx)
  b.add(g, { mat: 'bark', keepColor: true })
}
// Lay the sprays. o: far (share of cards kept far off), grow (their size
// then), s (scale), tints, mat, cells: how the picture is cut up [cols, rows].
function sprays(b, T, o) {
  const [nx, ny] = o.cells
  const keep = Math.round(T.n * (LOW ? o.far ?? 0.5 : o.keep ?? 1))
  const big = LOW ? o.grow ?? 1.32 : 1
  const segs = LOW ? 1 : o.segs ?? 2
  const s = o.s ?? 1
  const rnd = seeded(o.seed ?? 5)
  const tints = (o.tints ?? ['#ffffff', '#f2f6ea', '#f8f4e2', '#eaf2e0']).map((c) => new THREE.Color(c))
  const nv = T.n && keep * (segs + 1) * 2
  const pos = new Float32Array(nv * 3)
  const nrm = new Float32Array(nv * 3)
  const uv = new Float32Array(nv * 2)
  const col = new Float32Array(nv * 3)
  const idx = []
  let v = 0
  const C = T.cards
  for (let i = 0; i < keep; i++) {
    const q = i * 17
    const l = (C[q + 12] / 8000) * big * s
    const w = (C[q + 13] / 8000) * big * s
    const bend = C[q + 14] / 8000
    const tile = C[q + 15]
    const shade = C[q + 16] / 8000
    const dx = C[q + 3] / 32000, dy = C[q + 4] / 32000, dz = C[q + 5] / 32000
    let ux = C[q + 6] / 32000, uy = C[q + 7] / 32000, uz = C[q + 8] / 32000
    let sx = dy * uz - dz * uy, sy = dz * ux - dx * uz, sz = dx * uy - dy * ux
    const sl = Math.hypot(sx, sy, sz) || 1
    sx /= sl
    sy /= sl
    sz /= sl
    ux = sy * dz - sz * dy
    uy = sz * dx - sx * dz
    uz = sx * dy - sy * dx
    const bx = (C[q] / 2000) * s, by = (C[q + 1] / 2000) * s, bz = (C[q + 2] / 2000) * s
    const c = tints[Math.floor(rnd() * tints.length)]
    const k = shade * (0.94 + rnd() * 0.12)
    const u0 = (tile % nx) / nx, v0 = Math.floor(tile / nx) / ny
    const b0 = v
    for (let j = 0; j <= segs; j++) {
      const t = j / segs
      const d = -bend * l * t * t
      // inside the crown it is darker than out at the tip
      const kk = k * (o.root ? o.root + (1 - o.root) * t : 1)
      for (let e = 0; e <= 1; e++, v++) {
        const a = (e - 0.5) * w
        pos[v * 3] = bx + dx * l * t + sx * a + ux * d
        pos[v * 3 + 1] = by + dy * l * t + sy * a + uy * d
        pos[v * 3 + 2] = bz + dz * l * t + sz * a + uz * d
        nrm[v * 3] = C[q + 9] / 32000
        nrm[v * 3 + 1] = C[q + 10] / 32000
        nrm[v * 3 + 2] = C[q + 11] / 32000
        uv[v * 2] = u0 + (0.006 + e * 0.988) / nx
        uv[v * 2 + 1] = v0 + (0.004 + t * 0.992) / ny
        col[v * 3] = c.r * kk
        col[v * 3 + 1] = c.g * kk
        col[v * 3 + 2] = c.b * kk
      }
      if (j) {
        const a = b0 + (j - 1) * 2
        idx.push(a, a + 1, a + 2, a + 2, a + 1, a + 3)
      }
    }
  }
  if (!nv) return
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.BufferAttribute(nrm, 3))
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
  g.setAttribute('color', new THREE.BufferAttribute(col, 3))
  g.setIndex(idx)
  b.add(g, { mat: o.mat, keepColor: true })
}
function wood(b, T, o = {}) {
  const s = o.s ?? 1
  const sc = (c) => (s === 1 ? c : c.map((p) => p.map((v) => v * s)))
  const color = o.color ?? '#ffffff'
  const top = o.top ?? 99
  const shade = (P) => (0.62 + 0.38 * smoothS(0, 0.55, P.y)) * (1 - 0.42 * smoothS(top * 0.35, top * 0.75, P.y))
  T.limbs.forEach((c, i) => {
    // twigs a few centimetres thick cannot be told apart far off
    if (LOW && i && c[0][3] < 0.05) return
    skin(b, sc(c), { color, shade, flute: i ? null : (y) => 0.1 * smoothS(1.1, 0, y) })
  })
  if (!LOW) for (const c of T.roots) skin(b, sc(c), { color, shade })
}

// ---------------------------------------------------------------- trees
const FIRS = ['fir0', 'fir1', 'fir2']
const BROAD = ['oak', 'ash', 'maple']
const HEIGHT = { fir0: 8.8, fir1: 10.2, fir2: 6.9, oak: 7.9, ash: 9.1, maple: 7.1 }
export function pineModel(seed = 1, o = {}) {
  const b = new Builder()
  const h = o.h ?? 7 + seeded(seed)() * 3
  // the grown fir nearest the height asked for
  const k = FIRS.reduce((a, c) => (Math.abs(HEIGHT[c] - h) < Math.abs(HEIGHT[a] - h) ? c : a))
  const T = grownTree(k)
  const s = h / HEIGHT[k]
  wood(b, T, { s, color: '#d6c8b8', top: h })
  sprays(b, T, { s, seed, mat: 'needleCard', cells: [2, 1], segs: 3, far: 0.58, grow: 1.3, root: 0.45, tints: o.dead ? ['#c89a62', '#b8884e'] : ['#ffffff', '#e2f0dc', '#f2f4dc', '#d2e6d2'] })
  return b.build()
}
export function broadleafModel(seed = 1, o = {}) {
  const b = new Builder()
  const k = o.kind ?? (o.autumn ? 'maple' : BROAD[seed % 2 ? (seed >> 1) % 2 ? 1 : 0 : 2])
  const T = grownTree(k)
  const s = o.h ? o.h / HEIGHT[k] : 1
  wood(b, T, { s, color: k === 'ash' ? '#e6e0d6' : '#e2d2c0', top: HEIGHT[k] * s })
  sprays(b, T, { s, seed, mat: o.autumn ? 'leafCardAutumn' : 'leafCard', cells: [2, 2], keep: o.keep, far: 0.55, grow: 1.3, root: 0.62 })
  return b.build()
}
// An orchard tree: a low, round crown with the fruit hanging in its skirt.
export function fruitTreeModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const T = grownTree('maple')
  const s = (o.h ?? 3.2) / HEIGHT.maple
  wood(b, T, { s, color: '#dccfc0', top: 3.2 })
  sprays(b, T, { s, seed, mat: 'leafCard', cells: [2, 2], keep: 0.55, far: 0.3, grow: 1.5, segs: 1, root: 0.6, tints: ['#ffffff', '#eaf4dc', '#f4f4d8'] })
  if (!LOW) for (let i = 0; i < 16; i++) {
    const q = Math.floor(rnd() * T.n * 0.55) * 17
    const l = (T.cards[q + 12] / 8000) * s * 0.6
    const at = (k) => (T.cards[q + k] / 2000) * s + (T.cards[q + 3 + k] / 32000) * l
    b.sphere(0.045, { mat: 'gloss', color: o.fruitColor ?? ['#c83a2a', '#d8602a', '#b8c040'][Math.floor(rnd() * 3)], x: at(0), y: at(1) - 0.05, z: at(2), ws: 7, hs: 5 })
  }
  return b.build()
}
export function deadTreeModel(seed = 1) {
  const b = new Builder()
  const T = grownTree('snag')
  wood(b, T, { color: seed % 2 ? '#f0ece4' : '#dcd4c8' })
  return b.build()
}
export function bushModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const k = o.berries ? 'bush1' : (o.s ?? 1) < 0.9 ? 'bush2' : 'bush0'
  const T = grownTree(k)
  if (!LOW) for (const c of T.limbs) skin(b, c, { color: '#c8b8a4' })
  sprays(b, T, { seed, mat: 'leafCard', cells: [2, 2], far: 0.6, root: 0.55, tints: o.colors ? ['#f4ecc4', '#e8e4b0', '#fff8d8'] : undefined })
  if (o.berries) for (let i = 0; i < 14; i++) {
    const a = rnd() * TAU, u = rnd() * 0.8 + 0.1, q = Math.sqrt(1 - u * u) * 0.72
    b.sphere(0.028, { mat: 'gloss', color: o.berries, x: Math.cos(a) * q, y: 0.3 + u * 0.62, z: Math.sin(a) * q, ws: 6, hs: 4 })
  }
  return b.build()
}

// ---------------------------------------------------------------- rocks
// A sculpted stone, its hollows and moss in the vertex colours. The picture
// is laid on from whichever side each triangle faces.
export function stoneGeometry(name, scale, tone = '#ffffff', moss = 1) {
  rockBlob ??= openBlob('landRocks')
  const { at, d } = rockBlob
  const R = at[name]
  const n = R.t * 3
  const pos = new Float32Array(n * 3)
  const nrm = new Float32Array(n * 3)
  const uv = new Float32Array(n * 2)
  const col = new Float32Array(n * 3)
  const M = new THREE.Color(tone)
  const G = new THREE.Color('#6f8038')
  const c = new THREE.Color()
  const to = R.o + R.v * 9
  for (let t = 0; t < R.t; t++) {
    const I = [d[to + t * 3], d[to + t * 3 + 1], d[to + t * 3 + 2]]
    let fx = 0, fy = 0, fz = 0
    for (const i of I) {
      fx += d[R.o + i * 9 + 3]
      fy += d[R.o + i * 9 + 4]
      fz += d[R.o + i * 9 + 5]
    }
    const ax = Math.abs(fx), ay = Math.abs(fy), az = Math.abs(fz)
    I.forEach((i, e) => {
      const q = R.o + i * 9
      const w = t * 3 + e
      const x = (d[q] / 16000) * scale, y = (d[q + 1] / 16000) * scale, z = (d[q + 2] / 16000) * scale
      pos.set([x, y, z], w * 3)
      nrm.set([d[q + 3] / 32000, d[q + 4] / 32000, d[q + 5] / 32000], w * 3)
      uv.set(ay >= ax && ay >= az ? [x * 0.6, z * 0.6] : ax >= az ? [z * 0.6, y * 0.6] : [x * 0.6, y * 0.6], w * 2)
      c.copy(M).multiplyScalar(d[q + 8] / 16000).lerp(G, (d[q + 7] / 32000) * 0.75 * moss).multiplyScalar(0.25 + 0.75 * (d[q + 6] / 32000))
      col.set([c.r, c.g, c.b], w * 3)
    })
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.BufferAttribute(nrm, 3))
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
  g.setAttribute('color', new THREE.BufferAttribute(col, 3))
  return g
}
export function boulderModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const s = o.s ?? 1
  const tone = pick(rnd, ['#ffffff', '#efe6d8', '#e2e0dc', '#f6eee0'])
  const put = (name, k, x, z, y = 0) => b.add(stoneGeometry(name, k, tone, o.moss === false ? 0 : 1), { mat: 'rock', keepColor: true, x, y, z, ry: rnd() * TAU })
  if (s > 0.75) {
    put(seed % 3 ? 'big' : 'split', s / 0.95, 0, 0)
    put('mid', s * 0.85, s * 1.0, s * 0.35, -0.03)
    put('small', s * 1.15, s * 0.55, s * 1.05, -0.02)
  } else {
    put(seed % 3 ? 'mid' : 'slab', s / 0.58, 0, 0)
    put('small', s * 1.35, s * 0.95, s * 0.4, -0.02)
    put('small', s * 0.9, -s * 0.6, s * 0.95, -0.02)
  }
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
// Crossed cards cut from the grass sheet (cell: 0-3 grasses, 4 dock,
// 5 nettles, 6 clover with dandelions).
function sheetCards(b, cell, w, h, n, o = {}) {
  const pos = [], nrm = [], uv = [], col = []
  const c = new THREE.Color(o.color ?? '#ffffff')
  const u0 = (cell % 4) / 4, v0 = cell < 4 ? 0.5 : 0
  for (let k = 0; k < n; k++) {
    const a = (k / n) * Math.PI + (o.turn ?? 0)
    const x = Math.cos(a) * w * 0.5, z = Math.sin(a) * w * 0.5
    const P = [[-x, 0, -z], [x, 0, z], [x, h, z], [-x, 0, -z], [x, h, z], [-x, h, -z]]
    const U = [[0, 0], [1, 0], [1, 1], [0, 0], [1, 1], [0, 1]]
    P.forEach((p, i) => {
      pos.push(p[0] + (o.x ?? 0), p[1], p[2] + (o.z ?? 0))
      nrm.push(0, 1, 0)
      uv.push(u0 + (0.01 + U[i][0] * 0.98) / 4, v0 + (0.004 + U[i][1] * 0.99) / 2)
      const s = 0.62 + 0.38 * U[i][1]
      col.push(c.r * s, c.g * s, c.b * s)
    })
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nrm, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
  b.add(g, { mat: 'weedCard', keepColor: true, shadow: false })
}
export function flowersModel(seed = 1, o = {}) {
  const rnd = seeded(seed)
  const b = new Builder()
  const cols = o.colors ?? ['#e8d040', '#f0f0e8', '#c84a8a', '#8a6ad8', '#e87a3a']
  const col = pick(rnd, cols)
  sheetCards(b, 6, 0.62, 0.62, 3, { turn: rnd() * 3 })
  for (let i = 0; i < 8; i++) {
    const x = (rnd() - 0.5) * 0.5
    const z = (rnd() - 0.5) * 0.5
    const h = 0.2 + rnd() * 0.22
    b.cyl(0.004, 0.005, h, { mat: 'leaf', color: '#4a7a30', x, y: h / 2, z, seg: 3, shadow: false })
    // petals: a shallow cup, and the eye
    b.cone(0.034, 0.018, { mat: 'leaf', color: col, x, y: h, z, rx: Math.PI + (rnd() - 0.5) * 0.7, rz: (rnd() - 0.5) * 0.7, seg: 6, shadow: false })
    b.sphere(0.011, { mat: 'leaf', color: '#e0b030', x, y: h + 0.008, z, ws: 4, hs: 3, shadow: false })
  }
  return b.build()
}
export function reedsModel(seed = 1) {
  const rnd = seeded(seed)
  const b = new Builder()
  sheetCards(b, 2, 0.95, 1.35, 3, { turn: rnd() * 3, color: '#f0f0d0' })
  sheetCards(b, 3, 0.8, 1.15, 2, { turn: rnd() * 3, x: 0.2, z: 0.1 })
  for (let i = 0; i < 5; i++) {
    const a = rnd() * TAU
    const d = rnd() * 0.3
    const h = 0.9 + rnd() * 0.5
    b.beam([Math.cos(a) * d, 0, Math.sin(a) * d], [Math.cos(a) * (d + 0.12), h, Math.sin(a) * (d + 0.12)], 0.012, 0.012, { mat: 'leaf', color: '#8a8a4a', shadow: false })
    b.capsule(0.02, 0.13, { mat: 'leaf', color: '#5a3a22', x: Math.cos(a) * (d + 0.12), y: h, z: Math.sin(a) * (d + 0.12), seg: 5, shadow: false })
  }
  return b.build()
}

// A tuft of the grass field: three cards through one another, 1 m wide and
// 1 m high; which plant it shows is chosen per tuft (see GrassField). aCard:
// which card, and the way it faces.
export function grassTuftGeometry() {
  const pos = []
  const uv = []
  const aux = []
  const idx = []
  for (let k = 0; k < 3; k++) {
    const a = (k / 3) * Math.PI + 0.3
    const cx = Math.cos(a), sx = Math.sin(a)
    const off = (k - 1) * 0.13
    const b0 = pos.length / 3
    for (let j = 0; j <= 2; j++) for (let e = 0; e <= 1; e++) {
      const t = j / 2
      const w = (e - 0.5) * (0.92 + 0.1 * t)
      // the cards lean a little apart, so from above they are not a star of lines
      const lean = Math.pow(t, 1.4) * (k === 1 ? -0.42 : 0.42)
      pos.push(cx * w - sx * (off + lean), t * (1 - 0.1 * t), sx * w + cx * (off + lean))
      uv.push(e, t)
      aux.push(k)
      if (j && e) idx.push(b0 + j * 2 - 2, b0 + j * 2 - 1, b0 + j * 2, b0 + j * 2, b0 + j * 2 - 1, b0 + j * 2 + 1)
    }
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
  g.setAttribute('aCard', new THREE.Float32BufferAttribute(aux, 1))
  const nrm = new Float32Array(pos.length)
  for (let i = 0; i < nrm.length; i += 3) nrm[i + 1] = 1
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nrm, 3))
  g.setIndex(idx)
  g.computeBoundingSphere()
  return g
}
