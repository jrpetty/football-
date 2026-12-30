// Continuous skinned bodies. Torso, limbs, neck and head are lofted surfaces:
// stacks of rounded cross-sections, smoothly interpolated, whose skin weights
// blend across the joints. Clothes are more lofts laid over the same profile
// with a thickness, hems, folds and woven-in patterns, so a character reads
// as one figure instead of a jointed mannequin.
import * as THREE from 'three'
import { mat, texScale } from '../render/materials.js'
import { human, sections } from './human.js'

const TAU = Math.PI * 2

// ---------------------------------------------------------------- skeleton
// name, parent, offset (bind pose: standing, arms hanging, facing +Z)
export const BONES = [
  ['root', -1, [0, 0, 0]],
  ['hips', 0, [0, 0.98, 0]],
  ['spine', 1, [0, 0.1, 0]],
  ['chest', 2, [0, 0.2, 0]],
  ['neck', 3, [0, 0.25, -0.025]],
  ['head', 4, [0, 0.11, 0.03]],
  ['shoulderL', 3, [0.07, 0.15, 0]],
  ['upperArmL', 6, [0.12, 0, 0]],
  ['foreArmL', 7, [0, -0.28, 0]],
  ['handL', 8, [0, -0.255, 0]],
  ['shoulderR', 3, [-0.07, 0.15, 0]],
  ['upperArmR', 10, [-0.12, 0, 0]],
  ['foreArmR', 11, [0, -0.28, 0]],
  ['handR', 12, [0, -0.255, 0]],
  ['thighL', 1, [0.095, -0.05, 0]],
  ['shinL', 14, [0, -0.44, 0]],
  ['footL', 15, [0, -0.43, 0]],
  ['thighR', 1, [-0.095, -0.05, 0]],
  ['shinR', 17, [0, -0.44, 0]],
  ['footR', 18, [0, -0.43, 0]],
  // the face and the fingers: a jaw that opens, lids that blink, hands that
  // close round what they hold (curl is a turn about z)
  ['jaw', 5, [0, 0.01, 0.015]],
  ['fingersL', 9, [0.003, -0.11, -0.005]],
  ['tipsL', 21, [-0.011, -0.033, 0]],
  ['thumbL', 9, [0, -0.042, 0.026]],
  ['fingersR', 13, [-0.003, -0.11, -0.005]],
  ['tipsR', 24, [0.011, -0.033, 0]],
  ['thumbR', 13, [0, -0.042, 0.026]],
  ['lids', 5, [0, 0.0525, 0.09]],
]
export const BONE = Object.fromEntries(BONES.map((b, i) => [b[0], i]))
export const NB = BONES.length
function bindMatrices() {
  const objs = BONES.map(([, , off]) => {
    const o = new THREE.Object3D()
    o.position.set(...off)
    return o
  })
  BONES.forEach(([, p], i) => p >= 0 && objs[p].add(objs[i]))
  objs[0].updateMatrixWorld(true)
  return objs.map((o) => o.matrixWorld.clone())
}
export const BIND = bindMatrices()

// ---------------------------------------------------------------- small maths
export const smooth = (a, b, x) => {
  const t = Math.min(1, Math.max(0, (x - a) / (b - a)))
  return t * t * (3 - 2 * t)
}
const clamp01 = (x) => (x < 0 ? 0 : x > 1 ? 1 : x)
function h3(x, y, z) {
  let h = (x * 374761393 + y * 668265263 + z * 1274126177) | 0
  h = Math.imul(h ^ (h >>> 13), 1274126177)
  return ((h ^ (h >>> 16)) >>> 0) / 4294967296
}
// smooth 3D value noise in 0..1
export function vn3(x, y, z) {
  const xi = Math.floor(x)
  const yi = Math.floor(y)
  const zi = Math.floor(z)
  const xf = x - xi
  const yf = y - yi
  const zf = z - zi
  const u = xf * xf * (3 - 2 * xf)
  const v = yf * yf * (3 - 2 * yf)
  const w = zf * zf * (3 - 2 * zf)
  const l = (a, b, t) => a + (b - a) * t
  const c00 = l(h3(xi, yi, zi), h3(xi + 1, yi, zi), u)
  const c10 = l(h3(xi, yi + 1, zi), h3(xi + 1, yi + 1, zi), u)
  const c01 = l(h3(xi, yi, zi + 1), h3(xi + 1, yi, zi + 1), u)
  const c11 = l(h3(xi, yi + 1, zi + 1), h3(xi + 1, yi + 1, zi + 1), u)
  return l(l(c00, c10, v), l(c01, c11, v), w)
}
export const fbm3 = (x, y, z) => vn3(x, y, z) * 0.6 + vn3(x * 2.13 + 7.1, y * 2.13, z * 2.13) * 0.28 + vn3(x * 4.7, y * 4.7 + 3.3, z * 4.7) * 0.12

// ---------------------------------------------------------------- parts
const FIELDS = ['x', 'z', 'w', 'f', 'k', 'n', 'nb']
function tangents(xs, v) {
  const n = xs.length
  const d = []
  for (let i = 0; i < n - 1; i++) d.push((v[i + 1] - v[i]) / Math.max(1e-6, xs[i + 1] - xs[i]))
  const m = new Array(n)
  m[0] = d[0]
  m[n - 1] = d[n - 2]
  for (let i = 1; i < n - 1; i++) m[i] = d[i - 1] * d[i] <= 0 ? 0 : (d[i - 1] + d[i]) / 2
  // Fritsch–Carlson: keep the interpolation monotone so profiles never ripple
  for (let i = 0; i < n - 1; i++) {
    if (d[i] === 0) {
      m[i] = 0
      m[i + 1] = 0
      continue
    }
    const a = m[i] / d[i]
    const b = m[i + 1] / d[i]
    const s = a * a + b * b
    if (s > 9) {
      const t = 3 / Math.sqrt(s)
      m[i] = t * a * d[i]
      m[i + 1] = t * b * d[i]
    }
  }
  return { v, m }
}

// A Part is a stack of key cross-sections along an axis (y by default; z for
// feet). Key: { y (position along the axis), x, z (centre; for a z-axis part
// z is the height), w (half width), f / k (front / back half depth — top /
// bottom on a z part), n / nb (superellipse power front / back), wt: {bone: w} }.
// Right-side limbs are built from left-side keys with mir = -1.
export class Part {
  constructor(keys, o = {}) {
    const mir = o.mir || 1
    keys = keys.map((k) => ({ x: 0, z: 0, n: 2, ...k, nb: k.nb ?? k.n ?? 2 })).map((k) => ({ ...k, x: k.x * mir, wt: mirWt(k.wt, mir) }))
    keys.sort((a, b) => a.y - b.y)
    this.keys = keys
    this.axis = o.axis || 'y'
    this.mir = mir
    this.bumps = o.bumps || []
    this.ys = keys.map((k) => k.y)
    this.T = {}
    for (const f of FIELDS) this.T[f] = tangents(this.ys, keys.map((k) => k[f]))
    this.W = keys.map((k) => Object.entries(k.wt || { root: 1 }).map(([b, w]) => [BONE[b], w]))
    this.y0 = this.ys[0]
    this.y1 = this.ys[this.ys.length - 1]
    this.shells = []
  }
  at(y, R = {}) {
    const ys = this.ys
    let i
    let t
    if (y <= ys[0]) {
      i = 0
      t = 0
    } else if (y >= ys[ys.length - 1]) {
      i = ys.length - 2
      t = 1
    } else {
      let lo = 0
      let hi = ys.length - 1
      while (hi - lo > 1) {
        const mid = (lo + hi) >> 1
        if (ys[mid] <= y) lo = mid
        else hi = mid
      }
      i = lo
      t = (y - ys[lo]) / (ys[lo + 1] - ys[lo])
    }
    const h = ys[i + 1] - ys[i]
    const t2 = t * t
    const t3 = t2 * t
    const a = 2 * t3 - 3 * t2 + 1
    const b = t3 - 2 * t2 + t
    const c = -2 * t3 + 3 * t2
    const d = t3 - t2
    for (const f of FIELDS) {
      const F = this.T[f]
      R[f] = a * F.v[i] + b * h * F.m[i] + c * F.v[i + 1] + d * h * F.m[i + 1]
    }
    R.w = Math.max(1e-4, R.w)
    R.f = Math.max(1e-4, R.f)
    R.k = Math.max(1e-4, R.k)
    R.i = i
    R.t = t
    return R
  }
  // anatomical bumps (muscle, bust, brow...) as a radial offset
  bumpAt(y, lx, lz) {
    let d = 0
    for (const b of this.bumps) {
      const dy = (y - b.y) / b.sy
      if (dy > 3 || dy < -3) continue
      const dx = ((b.sym ? Math.abs(lx) : lx) - b.x) / b.sx
      if (dx > 3 || dx < -3) continue
      const sf = b.s ? smooth(-0.15, 0.55, b.s * lz) : 1
      d += b.a * Math.exp(-(dy * dy + dx * dx)) * sf
    }
    return d
  }
  // outermost clothing offset recorded at y (for placing accessories)
  // A layer may measure what is under it with shellAt; while its own offset
  // is being worked out it is skipped, so it never counts itself (a vest
  // recorded over a shirt recursed forever on some bodies).
  shellAt(y, lz = 1) {
    let o = 0
    for (const s of this.shells) {
      if (s.busy || !(y >= s.y0 - 1e-3 && y <= s.y1 + 1e-3 && (s.side == null || s.side * lz > 0))) continue
      s.busy = true
      try {
        o = Math.max(o, s.off(y))
      } finally {
        s.busy = false
      }
    }
    return o
  }
  // A point on the outer surface at height y, lateral offset lx (mirrored
  // for right limbs) on the front (side 1) or back (-1). Returns position and
  // outward normal in bind space.
  surf(y, lx = 0, side = 1, extra = 0) {
    const p = this._pt(y, lx, side)
    const e = 0.004
    const py = this._pt(y + e, lx, side)
    const px = this._pt(y, lx + e * this.mir * (side > 0 ? 1 : 1), side)
    const ty = [py[0] - p[0], py[1] - p[1], py[2] - p[2]]
    const tx = [px[0] - p[0], px[1] - p[1], px[2] - p[2]]
    let n = [ty[1] * tx[2] - ty[2] * tx[1], ty[2] * tx[0] - ty[0] * tx[2], ty[0] * tx[1] - ty[1] * tx[0]]
    const l = Math.hypot(n[0], n[1], n[2]) || 1
    n = n.map((v) => v / l)
    if (n[2] * side < 0) n = n.map((v) => -v)
    const R = this.at(y, {})
    const lz = side
    const d = this.bumpAt(y, lx, lz) + this.shellAt(y, side) + extra
    return { p: [p[0] + n[0] * d, p[1] + n[1] * d, p[2] + n[2] * d], n, R }
  }
  _pt(y, lx, side) {
    const R = this.at(y, {})
    const ux = Math.min(1, Math.abs(lx) / R.w)
    const n = side > 0 ? R.n : R.nb
    const c = Math.pow(ux, n / 2)
    const s = Math.sqrt(Math.max(0, 1 - c * c))
    const az = Math.pow(s, 2 / n)
    const x = R.x + Math.sign(lx) * this.mir * ux * R.w
    const z = R.z + side * (side > 0 ? R.f : R.k) * az
    return this.axis === 'z' ? [x, z, y] : [x, y, z]
  }
}
// Limb keys name bones without a side ('foreArm'); resolve them for this side.
function mirWt(wt, mir) {
  if (!wt) return wt
  const o = {}
  for (const [k, v] of Object.entries(wt)) {
    let n = k
    if (BONE[k] === undefined) n = k + (mir > 0 ? 'L' : 'R')
    else if (mir < 0 && k.endsWith('L')) n = k.slice(0, -1) + 'R'
    o[n] = (o[n] || 0) + v
  }
  return o
}

// ---------------------------------------------------------------- loft sink
// Growable typed array.
class GA {
  constructor(T, n = 4096) {
    this.T = T
    this.a = new T(n)
    this.length = 0
  }
  grow(k) {
    if (this.length + k <= this.a.length) return
    const b = new this.T(Math.max(this.a.length * 2, this.length + k))
    b.set(this.a)
    this.a = b
  }
  push(...v) {
    this.grow(v.length)
    for (let i = 0; i < v.length; i++) this.a[this.length++] = v[i]
  }
  push3(x, y, z) {
    this.grow(3)
    const a = this.a
    const i = this.length
    a[i] = x
    a[i + 1] = y
    a[i + 2] = z
    this.length = i + 3
  }
  out() {
    return this.a.slice(0, this.length)
  }
}
// Collects indexed surfaces per material; flushSink turns them into geometry.
export class Sink {
  constructor() {
    this.m = new Map()
  }
  get(key) {
    let s = this.m.get(key)
    if (!s) this.m.set(key, (s = { p: new GA(Float32Array), n: new GA(Float32Array), uv: new GA(Float32Array), c: new GA(Float32Array), si: new GA(Uint16Array), sw: new GA(Float32Array), idx: new GA(Uint32Array) }))
    return s
  }
}

const _R = {}
const _acc = new Float32Array(NB)
const _c = new THREE.Color()
function top4(acc, outI, outW, o) {
  // pick the four strongest bones and normalise
  let tot = 0
  for (let k = 0; k < 4; k++) {
    let bi = 0
    let bw = -1
    for (let b = 0; b < NB; b++) if (acc[b] > bw) (bw = acc[b]), (bi = b)
    outI[o + k] = bi
    outW[o + k] = Math.max(0, bw)
    tot += Math.max(0, bw)
    acc[bi] = -1
  }
  for (let k = 0; k < 4; k++) outW[o + k] /= tot || 1
}

// Lay one surface over a part.
// L: { mat, col: hex | fn(ctx) setting ctx.c, y0 / y1: number | fn(theta),
//      th0 / th1 (open sheet; full ring when omitted), cols, dy,
//      off: number | fn(y, th, lx, lz), bump: part-bump scale (1),
//      hemLo / hemHi: { t, h } rolled hem, capLo / capHi, wfn(y, lx, lz, acc) custom weights,
//      under: inner radius of hem returns, side: record shell for front(1)/back(-1) only }
export function lay(sink, part, L, res = 1) {
  const closed = L.th0 == null
  const th0 = closed ? -Math.PI / 2 : L.th0
  const th1 = closed ? th0 + TAU : L.th1
  const cols = Math.max(5, Math.round((L.cols || 24) * res))
  const nc = closed ? cols : cols + 1
  const fy0 = typeof L.y0 === 'function' ? L.y0 : () => L.y0
  const fy1 = typeof L.y1 === 'function' ? L.y1 : () => L.y1
  const offF = typeof L.off === 'function' ? L.off : (() => { const o = L.off || 0; return () => o })()
  const TH = new Float32Array(nc)
  const Y0 = new Float32Array(nc)
  const Y1 = new Float32Array(nc)
  let span = 0
  for (let c = 0; c < nc; c++) {
    const th = th0 + ((th1 - th0) * c) / cols
    TH[c] = th
    Y0[c] = Math.max(part.y0, fy0(th))
    Y1[c] = Math.min(part.y1, fy1(th))
    if (Y1[c] < Y0[c]) Y1[c] = Y0[c]
    span = Math.max(span, Y1[c] - Y0[c])
  }
  const dy = (L.dy || 0.016) / Math.max(0.35, res)
  const nr = Math.max(2, Math.ceil(span / dy) + 1)
  const N = nr * nc
  const B0 = new Float32Array(N * 3)
  const NB0 = new Float32Array(N * 3)
  const P = new Float32Array(N * 3)
  const NR = new Float32Array(N * 3)
  const CT = new Float32Array(N * 3) // ring centres (for orienting normals)
  const YY = new Float32Array(N)
  const LX = new Float32Array(N)
  const LZ = new Float32Array(N)
  const RI = new Int16Array(N)
  const RT = new Float32Array(N)
  const zax = part.axis === 'z'
  // ---- base surface
  for (let r = 0; r < nr; r++) {
    let t = r / (nr - 1)
    if (L.ease) t = Math.sin((t * Math.PI) / 2) * L.ease + t * (1 - L.ease)
    for (let c = 0; c < nc; c++) {
      const i = r * nc + c
      const y = Y0[c] + (Y1[c] - Y0[c]) * t
      const R = part.at(y, _R)
      const th = TH[c]
      const cs = Math.cos(th)
      const sn = Math.sin(th)
      const fr = sn >= 0
      const e = 2 / (fr ? R.n : R.nb)
      let ax = Math.sign(cs) * Math.pow(Math.abs(cs), e)
      let az = Math.sign(sn) * Math.pow(Math.abs(sn), e)
      let a = R.x + R.w * ax
      let b = R.z + (fr ? R.f : R.k) * az
      if (part.tab) {
        const rd = part.radius(y, th)
        a = R.x + rd * cs
        b = R.z + rd * sn
        ax = (rd * cs) / R.w
        az = sn
      }
      if (zax) {
        B0[i * 3] = a
        B0[i * 3 + 1] = b
        B0[i * 3 + 2] = y
        CT[i * 3] = R.x
        CT[i * 3 + 1] = R.z
        CT[i * 3 + 2] = y
      } else {
        B0[i * 3] = a
        B0[i * 3 + 1] = y
        B0[i * 3 + 2] = b
        CT[i * 3] = R.x
        CT[i * 3 + 1] = y
        CT[i * 3 + 2] = R.z
      }
      YY[i] = y
      LX[i] = ax * R.w * part.mir
      LZ[i] = az
      RI[i] = R.i
      RT[i] = R.t
    }
  }
  gridNormals(B0, NB0, CT, nr, nc, closed, zax)
  // ---- displace: thickness, anatomy, folds, hems
  const bs = L.bump ?? 1
  for (let r = 0; r < nr; r++) {
    for (let c = 0; c < nc; c++) {
      const i = r * nc + c
      const y = YY[i]
      let d = offF(y, TH[c], LX[i], LZ[i]) + (bs ? part.bumpAt(y, LX[i], LZ[i]) * bs : 0)
      if (L.hemLo) d += L.hemLo.t * (1 - smooth(0, L.hemLo.h, y - Y0[c]))
      if (L.hemHi) d += L.hemHi.t * (1 - smooth(0, L.hemHi.h, Y1[c] - y))
      for (let k = 0; k < 3; k++) P[i * 3 + k] = B0[i * 3 + k] + NB0[i * 3 + k] * d
    }
  }
  gridNormals(P, NR, CT, nr, nc, closed, zax)
  // ---- per-vertex attributes
  const ts = texScale(L.mat || 'plain')
  const Rm = part.at((part.y0 + part.y1) / 2, {})
  const circ = Math.PI * (Rm.w + (Rm.f + Rm.k) / 2)
  const U = closed ? Math.max(1, Math.round(circ / ts)) : (circ * (th1 - th0)) / TAU / ts
  const UV = new Float32Array(N * 2)
  const COL = new Float32Array(N * 3)
  const SI = new Uint16Array(N * 4)
  const SW = new Float32Array(N * 4)
  const ctx = { y: 0, th: 0, lx: 0, lz: 0, x: 0, z: 0, c: new THREE.Color(), part }
  const fixed = typeof L.col === 'function' ? null : new THREE.Color(L.col || '#ffffff')
  for (let i = 0; i < N; i++) {
    const c = i % nc
    UV[i * 2] = ((TH[c] - th0) / (th1 - th0)) * U
    UV[i * 2 + 1] = YY[i] / ts
    if (fixed) ctx.c.copy(fixed)
    else {
      ctx.y = YY[i]
      ctx.th = TH[c]
      ctx.lx = LX[i]
      ctx.lz = LZ[i]
      ctx.x = P[i * 3]
      ctx.yy = P[i * 3 + 1]
      ctx.z = P[i * 3 + 2]
      ctx.edge = Math.min(YY[i] - Y0[c], Y1[c] - YY[i])
      L.col(ctx)
    }
    COL[i * 3] = ctx.c.r
    COL[i * 3 + 1] = ctx.c.g
    COL[i * 3 + 2] = ctx.c.b
    _acc.fill(0)
    if (L.wfn) L.wfn(YY[i], LX[i], LZ[i], _acc, P[i * 3], P[i * 3 + 1], P[i * 3 + 2])
    else if (part.tab) part.weigh(YY[i], TH[c], _acc)
    else {
      const ri = RI[i]
      const rt = RT[i]
      for (const [b, w] of part.W[ri]) _acc[b] += w * (1 - rt)
      for (const [b, w] of part.W[ri + 1]) _acc[b] += w * rt
    }
    top4(_acc, SI, SW, i * 4)
  }
  // ---- vertices (grid, plus a seam column so UVs wrap cleanly) and triangles
  const S = sink.get(L.mat || 'plain')
  const base = S.p.length / 3
  const pushV = (x, y, z, nx, ny, nz, i, du) => {
    S.p.push3(x, y, z)
    S.n.push3(nx, ny, nz)
    S.uv.push(UV[i * 2] + du, UV[i * 2 + 1])
    S.c.push3(COL[i * 3], COL[i * 3 + 1], COL[i * 3 + 2])
    S.si.push(SI[i * 4], SI[i * 4 + 1], SI[i * 4 + 2], SI[i * 4 + 3])
    S.sw.push(SW[i * 4], SW[i * 4 + 1], SW[i * 4 + 2], SW[i * 4 + 3])
    return S.p.length / 3 - 1
  }
  for (let i = 0; i < N; i++) pushV(P[i * 3], P[i * 3 + 1], P[i * 3 + 2], NR[i * 3], NR[i * 3 + 1], NR[i * 3 + 2], i, 0)
  const seam = closed ? S.p.length / 3 : -1
  if (closed) for (let r = 0; r < nr; r++) {
    const i = r * nc
    pushV(P[i * 3], P[i * 3 + 1], P[i * 3 + 2], NR[i * 3], NR[i * 3 + 1], NR[i * 3 + 2], i, U)
  }
  const vid = (r, c) => (closed && c === nc ? seam + r : base + r * nc + c)
  const tri = (a, b, c) => {
    // wind so each face agrees with its vertex normals
    const SP = S.p.a
    const SN = S.n.a
    const ax = SP[a * 3], ay = SP[a * 3 + 1], az = SP[a * 3 + 2]
    const ux = SP[b * 3] - ax, uy = SP[b * 3 + 1] - ay, uz = SP[b * 3 + 2] - az
    const vx = SP[c * 3] - ax, vy = SP[c * 3 + 1] - ay, vz = SP[c * 3 + 2] - az
    const fx = uy * vz - uz * vy
    const fy = uz * vx - ux * vz
    const fz = ux * vy - uy * vx
    if (fx * fx + fy * fy + fz * fz < 1e-16) return
    const sn = fx * (SN[a * 3] + SN[b * 3] + SN[c * 3]) + fy * (SN[a * 3 + 1] + SN[b * 3 + 1] + SN[c * 3 + 1]) + fz * (SN[a * 3 + 2] + SN[b * 3 + 2] + SN[c * 3 + 2])
    if (sn >= 0) S.idx.push3(a, b, c)
    else S.idx.push3(a, c, b)
  }
  const ncq = closed ? nc : nc - 1
  for (let r = 0; r < nr - 1; r++) {
    for (let c = 0; c < ncq; c++) {
      const a = vid(r, c)
      const b = vid(r, c + 1)
      const cc = vid(r + 1, c + 1)
      const d = vid(r + 1, c)
      tri(a, b, cc)
      tri(a, cc, d)
    }
  }
  // ---- hem returns: the cut edge of the cloth turning back to the body
  const ring = (r, dir) => {
    const under = L.under ?? 0.0015
    const outer = []
    const inner = []
    for (let c = 0; c <= ncq; c++) {
      const cw = closed ? c % nc : c
      const i = r * nc + cw
      const du = closed && c === nc ? U : 0
      let nx = (zax ? 0 : 0) * 0.85 + NR[i * 3] * 0.3
      let ny = (zax ? 0 : dir) * 0.85 + NR[i * 3 + 1] * 0.3
      let nz = (zax ? dir : 0) * 0.85 + NR[i * 3 + 2] * 0.3
      const l = Math.hypot(nx, ny, nz) || 1
      nx /= l
      ny /= l
      nz /= l
      const a = pushV(P[i * 3], P[i * 3 + 1], P[i * 3 + 2], nx, ny, nz, i, du)
      const b = pushV(B0[i * 3] + NB0[i * 3] * under, B0[i * 3 + 1] + NB0[i * 3 + 1] * under, B0[i * 3 + 2] + NB0[i * 3 + 2] * under, nx, ny, nz, i, du)
      // the inside of a hem is in shadow
      for (const v of [a, b]) for (let k = 0; k < 3; k++) S.c.a[v * 3 + k] *= 0.8
      outer.push(a)
      inner.push(b)
    }
    for (let c = 0; c < ncq; c++) {
      tri(outer[c], outer[c + 1], inner[c + 1])
      tri(outer[c], inner[c + 1], inner[c])
    }
  }
  if (L.hemLo) ring(0, -1)
  if (L.hemHi) ring(nr - 1, 1)
  // ---- caps
  const cap = (r, dir) => {
    let cx = 0
    let cy = 0
    let cz = 0
    for (let c = 0; c < nc; c++) {
      const i = r * nc + c
      cx += P[i * 3]
      cy += P[i * 3 + 1]
      cz += P[i * 3 + 2]
    }
    cx /= nc
    cy /= nc
    cz /= nc
    const n = zax ? [0, 0, dir] : [0, dir, 0]
    const i0 = r * nc
    if (L.dome) cy = L.dome
    const ctr = pushV(cx, cy, cz, n[0], n[1], n[2], i0, 0)
    const rim = []
    for (let c = 0; c < nc; c++) rim.push(L.dome ? vid(r, c) : pushV(P[(i0 + c) * 3], P[(i0 + c) * 3 + 1], P[(i0 + c) * 3 + 2], n[0], n[1], n[2], i0 + c, 0))
    for (let c = 0; c < nc; c++) tri(rim[c], rim[(c + 1) % nc], ctr)
  }
  if (closed && L.capLo) cap(0, -1)
  if (closed && L.capHi) cap(nr - 1, 1)
  // remember this layer as a shell so accessories can sit on top of it
  if (L.shell !== false) {
    let ymin = Infinity
    let ymax = -Infinity
    for (let c = 0; c < nc; c++) {
      ymin = Math.min(ymin, Y0[c])
      ymax = Math.max(ymax, Y1[c])
    }
    const th = TH[Math.floor(nc / 2)]
    part.shells.push({ y0: ymin, y1: ymax, side: L.side ?? null, off: (y) => offF(y, th, 0, 1) + (L.hemLo ? L.hemLo.t * (1 - smooth(0, L.hemLo.h, y - ymin)) : 0) })
  }
  return { nr, nc }
}

// Smooth normals from the grid by central differences, oriented outwards.
function gridNormals(P, N, CT, nr, nc, closed, zax) {
  for (let r = 0; r < nr; r++) {
    const rd = Math.max(0, r - 1)
    const ru = Math.min(nr - 1, r + 1)
    for (let c = 0; c < nc; c++) {
      const cl = closed ? (c - 1 + nc) % nc : Math.max(0, c - 1)
      const cr = closed ? (c + 1) % nc : Math.min(nc - 1, c + 1)
      const i = r * nc + c
      const a = r * nc + cr
      const b = r * nc + cl
      const u = ru * nc + c
      const d = rd * nc + c
      const tcx = P[a * 3] - P[b * 3]
      const tcy = P[a * 3 + 1] - P[b * 3 + 1]
      const tcz = P[a * 3 + 2] - P[b * 3 + 2]
      const trx = P[u * 3] - P[d * 3]
      const try_ = P[u * 3 + 1] - P[d * 3 + 1]
      const trz = P[u * 3 + 2] - P[d * 3 + 2]
      let nx = try_ * tcz - trz * tcy
      let ny = trz * tcx - trx * tcz
      let nz = trx * tcy - try_ * tcx
      const ox = P[i * 3] - CT[i * 3]
      const oy = P[i * 3 + 1] - CT[i * 3 + 1]
      const oz = P[i * 3 + 2] - CT[i * 3 + 2]
      let l = Math.hypot(nx, ny, nz)
      if (l < 1e-12) {
        // degenerate (pole of a dome): point along the axis
        const s = r === nr - 1 ? 1 : r === 0 ? -1 : 0
        nx = zax ? ox : ox
        ny = zax ? oy : s
        nz = zax ? s : oz
        l = Math.hypot(nx, ny, nz) || 1
      }
      nx /= l
      ny /= l
      nz /= l
      if (nx * ox + ny * oy + nz * oz < 0) {
        nx = -nx
        ny = -ny
        nz = -nz
      }
      N[i * 3] = nx
      N[i * 3 + 1] = ny
      N[i * 3 + 2] = nz
    }
  }
}

// Turn sink contents into BufferGeometries on a SkinBuilder's batches.
// The body's own texture coordinates and two packed numbers (see
// render/bodymats.js); zero on parts not cut from the body.
export function bodyAttr(list, n) {
  const a = new Uint16Array(n * 4)
  if (list) a.set(list.out())
  return new THREE.BufferAttribute(a, 4, true)
}
export function flushSink(sink, builder) {
  for (const [key, s] of sink.m) {
    if (!s.p.length) continue
    const g = new THREE.BufferGeometry()
    g.setAttribute('position', new THREE.BufferAttribute(s.p.out(), 3))
    g.setAttribute('normal', new THREE.BufferAttribute(s.n.out(), 3))
    g.setAttribute('uv', new THREE.BufferAttribute(s.uv.out(), 2))
    g.setAttribute('color', new THREE.BufferAttribute(s.c.out(), 3))
    g.setAttribute('skinIndex', new THREE.BufferAttribute(s.si.out(), 4))
    g.setAttribute('skinWeight', new THREE.BufferAttribute(s.sw.out(), 4))
    if (builder.bodyUv) g.setAttribute('bodyUv', bodyAttr(s.b, s.p.length / 3))
    g.setIndex(new THREE.BufferAttribute(s.idx.out(), 1))
    const material = mat(key)
    const shadow = !material.userData.noShadow
    const k = material.uuid + (shadow ? 's' : 'n')
    if (!builder.batches.has(k)) builder.batches.set(k, { material, geos: [], shadow })
    builder.batches.get(k).geos.push(g)
  }
  sink.m.clear()
}

// ---------------------------------------------------------------- colour helpers
export const col = (hex) => new THREE.Color(hex)
export function shadeC(c, k) {
  return c.clone().multiplyScalar(k)
}
export function lerpC(out, a, b, t) {
  out.r = a.r + (b.r - a.r) * t
  out.g = a.g + (b.g - a.g) * t
  out.b = a.b + (b.b - a.b) * t
  return out
}

// ---------------------------------------------------------------- measured parts
// A Part whose cross-sections are measured from the real figure (radius by
// height and angle), with the same at / surf / shells interface.
export class TabPart extends Part {
  constructor(H, tab, o = {}) {
    super([{ y: tab.lo, w: 1, f: 1, k: 1 }, { y: tab.hi, w: 1, f: 1, k: 1 }], {})
    this.mir = o.mir || 1
    this.H = H
    this.set(tab)
  }
  set(tab) {
    this.tab = tab
    this.y0 = tab.lo
    this.y1 = tab.hi
    const { ny, nt, R } = tab
    const w = (this.sw = new Float32Array(ny))
    const f = (this.sf = new Float32Array(ny))
    const k = (this.sk = new Float32Array(ny))
    for (let r = 0; r < ny; r++) for (let j = 0; j < nt; j++) {
      const a = (j / nt) * TAU
      const x = Math.abs(Math.cos(a) * R[r * nt + j]), z = Math.sin(a) * R[r * nt + j]
      if (x > w[r]) w[r] = x
      if (z > f[r]) f[r] = z
      if (-z > k[r]) k[r] = -z
    }
    this.keys = [{ x: tab.cx[Math.round((tab.lo - tab.y0) / tab.dy)] }]
    return this
  }
  row(y) {
    const T = this.tab
    const u = Math.min(T.ny - 1.001, Math.max(0, (Math.min(T.hi, Math.max(T.lo, y)) - T.y0) / T.dy))
    return u
  }
  at(y, R = {}) {
    const T = this.tab
    const u = this.row(y)
    const i = Math.floor(u)
    const t = u - i
    const l = (a) => a[i] + (a[i + 1] - a[i]) * t
    R.x = l(T.cx)
    R.z = l(T.cz)
    R.w = Math.max(1e-4, l(this.sw))
    R.f = Math.max(1e-4, l(this.sf))
    R.k = Math.max(1e-4, l(this.sk))
    R.n = 2.3
    R.nb = 2.4
    R.i = i
    R.t = t
    return R
  }
  radius(y, th) {
    const { nt, R } = this.tab
    const u = this.row(y)
    const i = Math.floor(u)
    const t = u - i
    let v = (th / TAU) * nt
    v = ((v % nt) + nt) % nt
    const j = Math.floor(v) % nt
    const s = v - Math.floor(v)
    const k = (j + 1) % nt
    const a = i * nt
    const b = a + nt
    return (R[a + j] * (1 - s) + R[a + k] * s) * (1 - t) + (R[b + j] * (1 - s) + R[b + k] * s) * t
  }
  weigh(y, th, acc) {
    const { nt, V } = this.tab
    const D = this.H.D
    const n = D.nv + D.nt
    const u = this.row(y)
    const i = Math.floor(u)
    const t = u - i
    let v = (th / TAU) * nt
    v = ((v % nt) + nt) % nt
    const j = Math.floor(v) % nt
    const s = v - Math.floor(v)
    const k = (j + 1) % nt
    for (const [q, w] of [[i * nt + j, (1 - s) * (1 - t)], [i * nt + k, s * (1 - t)], [(i + 1) * nt + j, (1 - s) * t], [(i + 1) * nt + k, s * t]]) {
      const p = V[q]
      for (let e = 0; e < 4; e++) acc[D.get.wi[e * n + p]] += D.W[p * 4 + e] * w
    }
    // kit never hangs off a jaw or an eyelid
    acc[BONE.head] += acc[BONE.lids]
    acc[BONE.lids] = 0
  }
  _pt(y, lx, side) {
    const R = this.at(y, {})
    const want = Math.max(-R.w, Math.min(R.w, lx * this.mir))
    let a = 0
    let b = Math.PI
    for (let k = 0; k < 18; k++) {
      const m = (a + b) / 2
      const th = side > 0 ? m : -m
      if (this.radius(y, th) * Math.cos(th) > want) a = m
      else b = m
    }
    const th = ((a + b) / 2) * (side > 0 ? 1 : -1)
    const r = this.radius(y, th)
    return [R.x + r * Math.cos(th), y, R.z + r * Math.sin(th)]
  }
}

// ---------------------------------------------------------------- anatomy
// The figure for a spec, measured into parts (metres, for the mesh before
// it is scaled by height).
const region = (H) => {
  const r = H.D.reg
  const all = (t, k) => (a, b, c) => t[a] + t[b] + t[c] > k * 3
  const ear = H.D.get.ear
  return {
    torso: (a, b, c) => !(r.arm[a] + r.arm[b] + r.arm[c] > 1.5) && !(r.leg[a] + r.leg[b] + r.leg[c] > 1.5) && !(r.head[a] + r.head[b] + r.head[c] > 1.8),
    hip: (a, b, c) => !(r.arm[a] + r.arm[b] + r.arm[c] > 0.6),
    arm: (s) => (a, b, c) => all(r.arm, 0.5)(a, b, c) && r.hand[a] + r.hand[b] + r.hand[c] < 2 && H.P[a * 3] * s > 0,
    leg: (s) => (a, b, c) => all(r.leg, 0.5)(a, b, c) && r.foot[a] + r.foot[b] + r.foot[c] < 1.5 && H.P[a * 3] * s > 0,
    head: (a, b, c) => r.head[a] + r.neck[a] + r.head[b] + r.neck[b] + r.head[c] + r.neck[c] > 2.4 && ear[a] + ear[b] + ear[c] < 90,
  }
}
export function anatomy(spec, level) {
  const H = human(spec, level)
  const reg = region(H)
  const P = H.P
  const torso = new TabPart(H, sections(H, P, { y0: 0.8, y1: 1.6, dy: 0.0125, pick: reg.torso, mid: true }))
  const armL = new TabPart(H, sections(H, P, { y0: 0.87, y1: 1.47, dy: 0.0125, pick: reg.arm(1) }))
  const armR = new TabPart(H, sections(H, P, { y0: 0.87, y1: 1.47, dy: 0.0125, pick: reg.arm(-1) }), { mir: -1 })
  const legL = new TabPart(H, sections(H, P, { y0: 0.05, y1: 0.99, dy: 0.0156, pick: reg.leg(1) }))
  const legR = new TabPart(H, sections(H, P, { y0: 0.05, y1: 0.99, dy: 0.0156, pick: reg.leg(-1) }), { mir: -1 })
  const [ex, ey, ez] = H.eyes[0]
  const head = new TabPart(H, sections(H, P, { y0: 1.55, y1: 1.86, dy: 0.006, pick: reg.head, mid: true, cz: ez - 0.082 }))
  // heights named on the old drawing of the head, moved to this face
  let crown = head.y1
  for (let i = 0; i < H.nv; i++) if (P[i * 3 + 1] > crown) crown = P[i * 3 + 1]
  head.crown = crown
  const lm = H.lm.map((p) => p[1])
  const map = [[1.5, 1.5], [1.553, lm[5]], [1.566, lm[4]], [1.6062, lm[3]], [1.6112, lm[2]], [1.6165, lm[1]], [1.6225, lm[0] - 0.009], [1.635, lm[0]], [1.671, ey], [1.6955, lm[6] + 0.0005], [1.776, crown], [1.876, crown + 0.1]]
  head.Y = (y) => {
    for (let i = 1; i < map.length; i++) if (y <= map[i][0] || i === map.length - 1) {
      const [a, A] = map[i - 1]
      const [b, B] = map[i]
      return A + ((y - a) / (b - a)) * (B - A)
    }
    return y
  }
  head.hs = Math.abs(ex) / 0.0335
  head.lm = H.lm
  head.eyes = H.eyes
  const A = { H, torso, armL, armR, legL, legR, head, B: spec.build || 1, fem: !!spec.female }
  H.A = A
  return A
}
// Measure again over the clothes, so kit sits on the cloth.
export function remeasure(A) {
  const { H } = A
  const reg = region(H)
  const O = H.O
  A.torso.set(sections(H, O, { y0: 0.8, y1: 1.6, dy: 0.0125, pick: reg.torso, mid: true, blur: 2 }))
  A.armL.set(sections(H, O, { y0: 0.87, y1: 1.47, dy: 0.0125, pick: reg.arm(1), blur: 1 }))
  A.armR.set(sections(H, O, { y0: 0.87, y1: 1.47, dy: 0.0125, pick: reg.arm(-1), blur: 1 }))
  A.legL.set(sections(H, O, { y0: 0.05, y1: 0.99, dy: 0.0156, pick: reg.leg(1), blur: 1 }))
  A.legR.set(sections(H, O, { y0: 0.05, y1: 0.99, dy: 0.0156, pick: reg.leg(-1), blur: 1 }))
  A.hip = new TabPart(H, sections(H, O, { y0: 0.7, y1: 1.24, dy: 0.0125, pick: reg.hip, mid: true, cz: -0.015, blur: 1 }))
}

// Hairline height around the head for a hair style (theta: 0 = left side,
// pi/2 = face, -pi/2 = back of the head).
export function hairline(style, fem, head) {
  const Y = head.Y
  return (th) => {
    // angle away from the face, 0 (front) .. pi (back)
    const a = Math.abs(Math.atan2(Math.cos(th), Math.sin(th)))
    const pts = style === 'long' || style === 'ponytail' || style === 'bun'
      ? [[0, 1.73], [0.55, 1.727], [0.95, 1.71], [1.25, 1.668], [1.6, 1.655], [2.1, 1.625], [Math.PI, 1.6]]
      : style === 'buzz' || style === 'mohawk'
        ? [[0, 1.734], [0.5, 1.73], [0.95, 1.712], [1.2, 1.682], [1.35, 1.655], [1.52, 1.672], [1.75, 1.665], [2.0, 1.63], [Math.PI, 1.602]]
        : [[0, fem ? 1.73 : 1.734], [0.5, 1.73], [0.95, 1.71], [1.2, 1.68], [1.35, 1.65], [1.52, 1.668], [1.75, 1.66], [2.0, 1.625], [2.4, 1.605], [Math.PI, 1.6]]
    for (let i = 1; i < pts.length; i++) {
      if (a <= pts[i][0]) {
        const t = smooth(0, 1, (a - pts[i - 1][0]) / (pts[i][0] - pts[i - 1][0]))
        return Y(pts[i - 1][1] + (pts[i][1] - pts[i - 1][1]) * t)
      }
    }
    return Y(pts[pts.length - 1][1])
  }
}

// ---------------------------------------------------------------- feet
// Shoe / foot shapes as z-axis lofts. tops: [[z, top, halfWidth], ...]
export function footPart(tops, o = {}) {
  const bot = o.bot ?? 0.016
  const x = o.x ?? 0.095
  const wt = o.wt || { foot: 1 }
  const keys = tops.map(([z, top, w, xo = 0]) => ({ y: z, x: x + xo, z: (top + bot) / 2, f: (top - bot) / 2, k: (top - bot) / 2, w, n: o.n ?? 2.3, nb: o.nb ?? 5, wt }))
  return new Part(keys, { axis: 'z', mir: o.mir || 1 })
}
