// The figure under the clothes: a real human mesh (male and female, thin to
// heavy, young to old, with dozens of face shapes) mixed per person, already
// posed onto the game's skeleton. Garments are cut from the same mesh: a
// scalar field says where the cloth is, the surface is clipped along the
// field's zero line, lifted off the skin, pulled taut and hemmed, so a shirt
// runs unbroken from the hem over the shoulder to the cuff.
// Shapes: MakeHuman base mesh (CC0), baked by tools/human.
import * as THREE from 'three'
import { inflateSync } from 'three/addons/libs/fflate.module.js'
import { texScale } from '../render/materials.js'
import { HEAD, DATA } from './humandata.js'

const PI = Math.PI
const TAU = PI * 2
const NBONES = 28
const TYPES = { '<i2': Int16Array, '<u2': Uint16Array, '|u1': Uint8Array }
let S = null
function load() {
  if (S) return S
  const bin = atob(DATA)
  const z = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) z[i] = bin.charCodeAt(i)
  const raw = inflateSync(z)
  const get = {}
  for (const p of HEAD.parts) {
    const T = TYPES[p.t]
    get[p.n] = new T(raw.buffer.slice(raw.byteOffset + p.o, raw.byteOffset + p.o + p.l * T.BYTES_PER_ELEMENT))
  }
  S = { ...HEAD, get, N: HEAD.nv + HEAD.nt + 2 + 8, lv: [] }
  // the ear mask as packed runs on over the temple and jaw: keep the ear
  {
    const { pos, ear } = get
    for (let i = 0; i < ear.length; i++) {
      const y = pos[S.N + i] / S.q, z = pos[S.N * 2 + i] / S.q
      if (z < -0.0145 || z > 0.0187 || y < 1.6325 || y > 1.6995) ear[i] = 0
    }
  }
  // neighbours of every welded vertex, per detail level, for relaxing cloth
  for (const key of ['L0', 'L1']) {
    const t = get[key]
    const rep = get.rep
    const nb = new Map()
    const link = (a, b) => {
      let s = nb.get(a)
      if (!s) nb.set(a, (s = new Set()))
      s.add(b)
    }
    let nv = 0
    for (let i = 0; i < t.length; i += 3) {
      const a = rep[t[i]], b = rep[t[i + 1]], c = rep[t[i + 2]]
      link(a, b); link(b, a); link(b, c); link(c, b); link(a, c); link(c, a)
      nv = Math.max(nv, t[i] + 1, t[i + 1] + 1, t[i + 2] + 1)
    }
    const ids = Uint16Array.from(nb.keys())
    const off = new Uint32Array(ids.length + 1)
    const lst = []
    ids.forEach((v, i) => {
      lst.push(...nb.get(v))
      off[i + 1] = lst.length
    })
    S.lv.push({ tri: t, nv, ids, off, lst: Uint16Array.from(lst) })
  }
  // region weights per vertex
  const n = S.nv + S.nt
  const reg = (S.reg = { arm: new Float32Array(n), leg: new Float32Array(n), head: new Float32Array(n), hand: new Float32Array(n), foot: new Float32Array(n), neck: new Float32Array(n), side: new Int8Array(n), sh: new Float32Array(n) })
  const wi = get.wi, ww = get.ww
  S.W = new Float32Array(n * 4)
  for (let v = 0; v < n; v++) for (let k = 0; k < 4; k++) {
    const b = wi[k * n + v]
    const w = ww[k * n + v] / 255
    S.W[v * 4 + k] = w
    if ((b >= 7 && b <= 9) || (b >= 11 && b <= 13) || (b >= 21 && b <= 26)) reg.arm[v] += w
    if (b === 9 || b === 13 || (b >= 21 && b <= 26)) reg.hand[v] += w
    if (b >= 14 && b <= 19) reg.leg[v] += w
    if (b === 16 || b === 19) reg.foot[v] += w
    if (b === 5 || b === 20 || b === 27) reg.head[v] += w
    if (b === 4) reg.neck[v] += w
    if (b === 6 || b === 10) reg.sh[v] += w
  }
  return S
}
const clamp = (x, a, b) => (x < a ? a : x > b ? b : x)
const smooth = (a, b, x) => {
  const t = clamp((x - a) / (b - a), 0, 1)
  return t * t * (3 - 2 * t)
}
function mulberry(s) {
  s = (Math.abs(s) * 2654435761) >>> 0 || 7
  return () => {
    s = (s + 0x6d2b79f5) | 0
    let t = Math.imul(s ^ (s >>> 15), 1 | s)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

// ---------------------------------------------------------------- mixing
// Which shapes make this person, from their spec and a seed.
export function mixFor(spec) {
  const r = mulberry((spec.seed || 1) * 7 + 3)
  const B = spec.build || 1
  const Z = spec.zombie
  const kind = Z?.kind
  const body = {}
  const share = r()
  if (B > 1) {
    const k = (B - 1) / 0.15
    body.fat = k * (kind === 'brute' ? 0.12 : 0.25 + share * 0.45)
    body.mus = Math.min(1.5, k * (kind === 'brute' ? 0.6 : 0.85 - share * 0.5))
  } else {
    body.thin = Math.min(0.9, ((1 - B) / 0.15) * 0.6)
    body.mus = 0.1 + share * 0.35
  }
  if (Z && !['brute', 'bloater'].includes(kind)) body.thin = Math.min(1, (body.thin || 0) + 0.45)
  if (kind === 'bloater') Object.assign(body, { fat: 1.7, thin: 0, mus: 0 })
  body.old = clamp(((spec.age || 32) - 42) / 32, 0, 1)
  const face = {}
  const c = new THREE.Color(spec.skin || '#d39d76')
  const lum = c.r * 0.3 + c.g * 0.59 + c.b * 0.11
  const dark = smooth(0.3, 0.1, lum)
  const mid = r()
  face.af = dark * (0.6 + r() * 0.4)
  face.as = (1 - dark) * smooth(0.6, 0.8, mid) * 0.8
  face.ca = (1 - dark) * smooth(0.7, 0.45, mid) * 0.8
  face[['square', 'round', 'oval', 'tri', 'inv'][Math.floor(r() * 5)]] = 0.25 + r() * 0.4
  const vary = { noseW: 0.45, noseL: 0.4, noseD: 0.45, hump: 0.5, tip: 0.4, lips: 0.5, mouthW: 0.35, eyeS: 0.3, browD: 0.45, browF: 0.35, cheekB: 0.45, chin: 0.45, chinW: 0.4, fatF: 0.3 }
  for (const [k, a] of Object.entries(vary)) face[k] = (r() * 2 - 1) * a
  face.bag = body.old * 0.6 + r() * 0.15
  face.fatF += (body.fat || 0) * 0.4 - (body.thin || 0) * 0.15
  if (spec.female) {
    face.eyeS += 0.15
    face.browF -= 0.3
    face.lips += 0.2
  } else face.browF += 0.15
  if (Z) {
    Object.assign(face, { gaunt: kind === 'bloater' ? 0 : 0.75 + r() * 0.4, frown: 0.5 + r() * 0.6, snarl: 0.3 + r() * 0.6, bag: 0.9 })
    face.lips -= 0.3
  } else {
    face.smile = 0.05 + r() * 0.2
    if (r() < 0.25) face.worry = 0.4
    face.gaunt = Math.max(0, (body.thin || 0) * 0.35)
  }
  return { body, face }
}

// ---------------------------------------------------------------- the figure
export function human(spec, level = 0) {
  const D = load()
  const G = D.get
  const { N, nv, nt } = D
  const L = D.lv[level]
  const { body, face } = mixFor(spec)
  const fem = spec.female ? 1 : 0
  const M = new Float32Array(N * 3)
  const add = (d, k) => {
    if (!k || !d) return
    k /= D.q
    for (let i = 0; i < N; i++) {
      M[i * 3] += d[i] * k
      M[i * 3 + 1] += d[N + i] * k
      M[i * 3 + 2] += d[2 * N + i] * k
    }
  }
  add(G.pos, 1)
  add(G['d:F'], fem)
  for (const [k, w] of Object.entries(body)) add(G['d:' + (fem ? 'F' : 'M') + k], w)
  for (const [k, w] of Object.entries(face)) {
    const ix = G['i:' + k]
    if (!ix || !w) continue
    const d = G['f:' + k]
    const n = ix.length
    for (let j = 0; j < n; j++) {
      const i = ix[j]
      M[i * 3] += (d[j] * w) / D.q
      M[i * 3 + 1] += (d[n + j] * w) / D.q
      M[i * 3 + 2] += (d[2 * n + j] * w) / D.q
    }
  }
  if (spec.zombie?.kind === 'brute') {
    // hunched and huge across the back
    for (let i = 0; i < nv; i++) {
      const y = M[i * 3 + 1], z = M[i * 3 + 2]
      const k = Math.exp(-(((y - 1.4) / 0.1) ** 2)) * smooth(0.02, -0.08, z) * (1 - D.reg.arm[i])
      M[i * 3 + 2] -= k * 0.07
      M[i * 3 + 1] += k * 0.02
    }
  }
  // heads a touch larger than life: faces have to read from the camera
  for (let i = 0; i < N; i++) {
    const w = i < nv + nt ? D.reg.head[i] + D.reg.neck[i] * smooth(1.52, 1.62, M[i * 3 + 1]) * 0.8 : 1
    if (!w) continue
    const k = 1 + 0.065 * Math.min(1, w)
    M[i * 3] *= k
    M[i * 3 + 1] = 1.6 + (M[i * 3 + 1] - 1.6) * k
    M[i * 3 + 2] = 0.01 + (M[i * 3 + 2] - 0.01) * k
  }
  const E = nv + nt
  const pt = (i) => [M[i * 3], M[i * 3 + 1], M[i * 3 + 2]]
  const H = { D, level, L, P: M, N: normals(M, L.tri, G.rep, nv), nv, spec, fem, body, face, eyes: [pt(E), pt(E + 1)], lm: [...Array(8).keys()].map((i) => pt(E + 2 + i)) }
  H.O = M.slice(0, nv * 3) // the outermost surface so far
  H.floor = new Float32Array(nv)
  H.cov = new Float32Array(nv).fill(-1)
  return H
}
// smooth normals, shared across texture seams
export function normals(P, tri, rep, nv) {
  const n = new Float32Array(nv * 3)
  for (let t = 0; t < tri.length; t += 3) {
    const a = tri[t], b = tri[t + 1], c = tri[t + 2]
    const ax = P[a * 3], ay = P[a * 3 + 1], az = P[a * 3 + 2]
    const ux = P[b * 3] - ax, uy = P[b * 3 + 1] - ay, uz = P[b * 3 + 2] - az
    const vx = P[c * 3] - ax, vy = P[c * 3 + 1] - ay, vz = P[c * 3 + 2] - az
    const x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx
    for (const q of [rep[a], rep[b], rep[c]]) {
      n[q * 3] += x
      n[q * 3 + 1] += y
      n[q * 3 + 2] += z
    }
  }
  for (let i = 0; i < nv; i++) if (rep[i] === i) {
    const l = Math.hypot(n[i * 3], n[i * 3 + 1], n[i * 3 + 2])
    if (l < 1e-14) n[i * 3 + 2] = 1
    else {
      n[i * 3] /= l
      n[i * 3 + 1] /= l
      n[i * 3 + 2] /= l
    }
  }
  for (let i = 0; i < nv; i++) {
    const r = rep[i]
    if (r !== i) for (let k = 0; k < 3; k++) n[i * 3 + k] = n[r * 3 + k]
  }
  return n
}

// ---------------------------------------------------------------- section tables
// A body part measured as radius by height and angle round a centre line, so
// kit, straps, hats and hair can be laid on it (see lay and surf in body.js).
const NT = 48
export function sections(H, pos, o) {
  const { y0, y1, dy, pick } = o
  const { D, L } = H
  const ny = Math.ceil((y1 - y0) / dy) + 1
  const R = new Float32Array(ny * NT)
  const V = new Uint16Array(ny * NT)
  const cx = new Float32Array(ny)
  const cz = new Float32Array(ny)
  const lo = new Float32Array(ny * 4)
  for (let i = 0; i < ny; i++) lo.set([9, -9, 9, -9], i * 4)
  const tri = L.tri
  const segs = []
  for (let t = 0; t < tri.length; t += 3) {
    const a = tri[t], b = tri[t + 1], c = tri[t + 2]
    if (!pick(a, b, c)) continue
    const ya = pos[a * 3 + 1], yb = pos[b * 3 + 1], yc = pos[c * 3 + 1]
    const r0 = Math.max(0, Math.ceil((Math.min(ya, yb, yc) - y0) / dy))
    const r1 = Math.min(ny - 1, Math.floor((Math.max(ya, yb, yc) - y0) / dy))
    for (let r = r0; r <= r1; r++) {
      const y = y0 + r * dy
      const p = []
      for (const [i, j, yi, yj] of [[a, b, ya, yb], [b, c, yb, yc], [c, a, yc, ya]]) {
        if ((yi <= y) === (yj <= y)) continue
        const k = (y - yi) / (yj - yi)
        p.push(pos[i * 3] + (pos[j * 3] - pos[i * 3]) * k, pos[i * 3 + 2] + (pos[j * 3 + 2] - pos[i * 3 + 2]) * k, k < 0.5 ? i : j)
      }
      if (p.length < 6) continue
      segs.push(r, ...p)
      const q = r * 4
      lo[q] = Math.min(lo[q], p[0], p[3])
      lo[q + 1] = Math.max(lo[q + 1], p[0], p[3])
      lo[q + 2] = Math.min(lo[q + 2], p[1], p[4])
      lo[q + 3] = Math.max(lo[q + 3], p[1], p[4])
    }
  }
  let first = -1, last = -1
  for (let r = 0; r < ny; r++) if (lo[r * 4 + 1] > -9) {
    if (first < 0) first = r
    last = r
  }
  for (let r = 0; r < ny; r++) {
    const q = clamp(r, first, last) * 4
    cx[r] = o.mid ? 0 : (lo[q] + lo[q + 1]) / 2
    cz[r] = o.cz ?? (lo[q + 2] + lo[q + 3]) / 2
  }
  // calm the centre line
  for (const a of [cx, cz]) for (let k = 0; k < 3; k++) for (let r = 1; r < ny - 1; r++) a[r] = (a[r - 1] + a[r] * 2 + a[r + 1]) / 4
  const step = TAU / NT
  for (let s = 0; s < segs.length; s += 7) {
    const r = segs[s]
    const ax = segs[s + 1] - cx[r], az = segs[s + 2] - cz[r], bx = segs[s + 4] - cx[r], bz = segs[s + 5] - cz[r]
    let t0 = Math.atan2(az, ax), t1 = Math.atan2(bz, bx)
    if (t1 - t0 > Math.PI) t1 -= TAU
    if (t0 - t1 > Math.PI) t0 -= TAU
    let va = segs[s + 3], vb = segs[s + 6], X0 = ax, Z0 = az, X1 = bx, Z1 = bz
    if (t0 > t1) {
      ;[t0, t1] = [t1, t0]
      ;[X0, X1] = [X1, X0]
      ;[Z0, Z1] = [Z1, Z0]
      ;[va, vb] = [vb, va]
    }
    const det = X0 * Z1 - X1 * Z0
    for (let k = Math.ceil(t0 / step - 1e-6); k * step <= t1 + 1e-6; k++) {
      const th = k * step
      const c = Math.cos(th), sn = Math.sin(th)
      const den = c * (Z1 - Z0) - sn * (X1 - X0)
      if (Math.abs(den) < 1e-9) continue
      const rad = det / den
      const i = r * NT + ((k % NT) + NT) % NT
      if (rad > R[i] && rad < 0.6) {
        R[i] = rad
        V[i] = th - t0 < t1 - th ? va : vb
      }
    }
  }
  // fill the gaps round each ring, then rows nothing crossed
  for (let r = first; r <= last; r++) {
    const row = r * NT
    let any = false
    for (let k = 0; k < NT; k++) any = any || R[row + k] > 0
    if (!any) continue
    const src = R.slice(row, row + NT)
    const sv = V.slice(row, row + NT)
    for (let k = 0; k < NT; k++) if (!src[k]) {
      let a = 1
      while (!src[(k - a + NT * 2) % NT]) a++
      let b = 1
      while (!src[(k + b) % NT]) b++
      const ra = src[(k - a + NT * 2) % NT], rb = src[(k + b) % NT]
      // a straight bridge across the gap, the way cloth would span it
      const ang = (a + b) * step
      const w = b / (a + b)
      R[row + k] = ang < 2.6 ? (ra * rb * Math.sin(ang)) / (ra * Math.sin(a * step) + rb * Math.sin(b * step)) : ra * w + rb * (1 - w)
      V[row + k] = a < b ? sv[(k - a + NT * 2) % NT] : sv[(k + b) % NT]
    }
  }
  for (let r = 0; r < ny; r++) if (r < first || r > last || !R[r * NT]) {
    const q = r < first ? first : r > last ? last : r - 1
    R.copyWithin(r * NT, q * NT, q * NT + NT)
    V.copyWithin(r * NT, q * NT, q * NT + NT)
  }
  if (o.blur) for (let k = 0; k < o.blur; k++) {
    const s = R.slice()
    for (let r = 0; r < ny; r++) for (let j = 0; j < NT; j++) {
      const a = s[r * NT + ((j + 1) % NT)], b = s[r * NT + ((j + NT - 1) % NT)]
      const u = s[Math.min(ny - 1, r + 1) * NT + j], d = s[Math.max(0, r - 1) * NT + j]
      R[r * NT + j] = Math.max(s[r * NT + j] * 0.4 + (a + b + u + d) * 0.15, s[r * NT + j] - 0.002)
    }
  }
  return { ny, nt: NT, y0, dy, y1: y0 + (ny - 1) * dy, lo: y0 + first * dy, hi: y0 + last * dy, R, V, cx, cz }
}

// ---------------------------------------------------------------- cloth
const reuse = { c: new THREE.Color() }
// Lay one garment (or the bare skin) cut from the figure.
// o: { mat, col: hex | fn(ctx), f: Float32Array per vertex (inside > 0),
//      off: fn(i) lift in metres, relax: passes of tightening, hem: {t, h},
//      under: how far the hem turns in, skin: true for the body itself,
//      cap: drop what a later garment hides (H.cov) }
// A cut runs corner to corner through the mesh and comes out ragged: slide
// its points along the cloth until the edge runs true, as if hemmed.
function evenEdge(pos, hem, wr, n, src, N) {
  const nb = new Map()
  const link = (a, b) => {
    const l = nb.get(a)
    if (!l) nb.set(a, [b])
    else if (!l.includes(b)) l.push(b)
  }
  for (let e = 0; e < hem.length; e += 2) {
    const a = wr[hem[e]], b = wr[hem[e + 1]]
    if (a === b) continue
    link(a, b)
    link(b, a)
  }
  const at = new Map()
  for (const a of nb.keys()) at.set(a, [pos[a * 3], pos[a * 3 + 1], pos[a * 3 + 2]])
  for (let it = 0; it < 14; it++) {
    // out and in by turns, so a neckline does not shrink
    const k = it % 2 ? -0.36 : 0.55
    const next = new Map()
    for (const [a, l] of nb) {
      if (l.length !== 2) continue
      const p = at.get(a), u = at.get(l[0]), w = at.get(l[1])
      next.set(a, p.map((v, q) => v + ((u[q] + w[q]) / 2 - v) * k))
    }
    for (const [a, p] of next) at.set(a, p)
  }
  for (const [a, p] of at) {
    const i = src[a * 3] * 3, j = src[a * 3 + 1] * 3, t = src[a * 3 + 2]
    const m = [0, 1, 2].map((q) => N[i + q] + (N[j + q] - N[i + q]) * t)
    const d = [0, 1, 2].map((q) => p[q] - pos[a * 3 + q])
    const s = d[0] * m[0] + d[1] * m[1] + d[2] * m[2]
    for (let q = 0; q < 3; q++) d[q] -= m[q] * s
    const g = Math.min(1, 0.011 / (Math.hypot(...d) || 1))
    for (let q = 0; q < 3; q++) p[q] = pos[a * 3 + q] + d[q] * g
  }
  for (let i = 0; i < n; i++) {
    const p = at.get(wr[i])
    if (p) pos.set(p, i * 3)
  }
}
export function cut(sink, H, o) {
  const { D, L, P, N, nv } = H
  const G = D.get
  const rep = G.rep
  const f = o.f
  const Q = new Float32Array(nv * 3)
  if (o.skin) Q.set(P.subarray(0, nv * 3))
  else {
    const O = H.O
    const d = new Float32Array(nv)
    const on = new Uint8Array(nv)
    for (let i = 0; i < nv; i++) {
      if (rep[i] !== i) continue
      on[i] = f[i] > -0.07 ? 1 : 0
      let u = o.off(i)
      if (o.hem) u += o.hem.t * (1 - smooth(0, o.hem.h, f[i]))
      const fl = H.floor[i]
      d[i] = fl > 0 ? Math.max(u, fl + (o.gap ?? 0.004)) : u
      for (let k = 0; k < 3; k++) Q[i * 3 + k] = O[i * 3 + k] + N[i * 3 + k] * (d[i] - fl)
    }
    const { ids, off, lst } = L
    const relax = o.relax ?? 6
    for (let it = 0; it < relax; it++) {
      for (let j = 0; j < ids.length; j++) {
        const i = ids[j]
        if (!on[i]) continue
        let x = 0, y = 0, z = 0, n = 0
        for (let e = off[j]; e < off[j + 1]; e++) {
          const q = lst[e]
          if (!on[q]) continue
          x += Q[q * 3]
          y += Q[q * 3 + 1]
          z += Q[q * 3 + 2]
          n++
        }
        if (!n) continue
        const q = i * 3
        let qx = Q[q] * 0.45 + (x / n) * 0.55, qy = Q[q + 1] * 0.6 + (y / n) * 0.4, qz = Q[q + 2] * 0.45 + (z / n) * 0.55
        const h = (qx - P[q]) * N[q] + (qy - P[q + 1]) * N[q + 1] + (qz - P[q + 2]) * N[q + 2]
        if (h < d[i]) {
          const k = d[i] - h
          qx += N[q] * k
          qy += N[q + 1] * k
          qz += N[q + 2] * k
        }
        Q[q] = qx
        Q[q + 1] = qy
        Q[q + 2] = qz
      }
    }
    for (let i = 0; i < nv; i++) if (on[i]) {
      const k = 1 - smooth(0.015, 0.06, f[i])
      if (k <= 0) continue
      const q = i * 3
      const h = Math.min(d[i] + 0.012, (Q[q] - P[q]) * N[q] + (Q[q + 1] - P[q + 1]) * N[q + 1] + (Q[q + 2] - P[q + 2]) * N[q + 2])
      // sideways only: a hem stays at its height
      for (let e = 0; e < 3; e++) Q[q + e] += (P[q + e] + N[q + e] * h * (e === 1 ? 0.35 : 1) - Q[q + e]) * k
    }
    if (o.fold) for (let i = 0; i < nv; i++) if (on[i]) {
      const k = Math.max(-0.004, o.fold(i)) * (0.35 + 0.65 * smooth(0, 0.05, f[i]))
      for (let e = 0; e < 3; e++) Q[i * 3 + e] += N[i * 3 + e] * k
    }
    for (let i = 0; i < nv; i++) {
      const r = rep[i]
      if (r !== i) {
        for (let k = 0; k < 3; k++) Q[i * 3 + k] = Q[r * 3 + k]
        on[i] = on[r]
      }
      if (f[i] > -0.004 && on[i] && !o.loose) {
        for (let k = 0; k < 3; k++) H.O[i * 3 + k] = Q[i * 3 + k]
        H.floor[i] = Math.max(H.floor[i], (Q[i * 3] - P[i * 3]) * N[i * 3] + (Q[i * 3 + 1] - P[i * 3 + 1]) * N[i * 3 + 1] + (Q[i * 3 + 2] - P[i * 3 + 2]) * N[i * 3 + 2])
      }
    }
  }
  // ---- clip along f = 0
  const cov = o.cov
  const out = { p: [], src: [] } // src: [a, b, t] per output vertex
  const map = new Int32Array(nv).fill(-1)
  const cuts = new Map()
  const idx = []
  const hem = []
  const tri = L.tri
  const vert = (i) => {
    if (map[i] < 0) {
      map[i] = out.src.length / 3
      out.src.push(i, i, 0)
    }
    return map[i]
  }
  const cutV = (a, b) => {
    const k = a < b ? a * 65536 + b : b * 65536 + a
    let v = cuts.get(k)
    if (v === undefined) {
      v = out.src.length / 3
      out.src.push(a, b, f[a] / (f[a] - f[b]))
      cuts.set(k, v)
    }
    return v
  }
  const reg = o.reg
  for (let t = 0; t < tri.length; t += 3) {
    const a = tri[t], b = tri[t + 1], c = tri[t + 2]
    if (reg && !(reg(a) && reg(b) && reg(c))) continue
    const ia = f[a] > 0, ib = f[b] > 0, ic = f[c] > 0
    const n = ia + ib + ic
    if (!n) continue
    if (cov && cov[a] > 0.016 && cov[b] > 0.016 && cov[c] > 0.016) continue
    if (n === 3) {
      idx.push(vert(a), vert(b), vert(c))
      continue
    }
    // rotate so x is the odd one out
    const [x, y, z] = n === 1 ? (ia ? [a, b, c] : ib ? [b, c, a] : [c, a, b]) : !ia ? [a, b, c] : !ib ? [b, c, a] : [c, a, b]
    const u = cutV(x, y)
    const w = cutV(x, z)
    if (n === 1) {
      idx.push(vert(x), u, w)
      hem.push(u, w)
    } else {
      idx.push(u, vert(y), vert(z), u, vert(z), w)
      hem.push(w, u)
    }
  }
  if (!idx.length) return
  // ---- attributes
  const nout = out.src.length / 3
  const src = out.src
  const pos = new Float32Array(nout * 3)
  for (let i = 0; i < nout; i++) {
    const a = src[i * 3], b = src[i * 3 + 1], t = src[i * 3 + 2]
    for (let k = 0; k < 3; k++) pos[i * 3 + k] = Q[a * 3 + k] + (Q[b * 3 + k] - Q[a * 3 + k]) * t
  }
  // weld across texture seams for the normals
  const wk = new Map()
  const wr = new Uint32Array(nout)
  for (let i = 0; i < nout; i++) {
    const a = rep[src[i * 3]], b = rep[src[i * 3 + 1]]
    const k = a < b ? a * 65536 + b : b * 65536 + a
    let v = wk.get(k)
    if (v === undefined) wk.set(k, (v = i))
    wr[i] = v
  }
  if (!o.skin && !o.ragged) evenEdge(pos, hem, wr, nout, src, N)
  const nor = o.skin ? null : normals(pos, idx, wr, nout)
  const matKey = o.mat || 'cloth'
  const ts = texScale(matKey)
  const us = D.uvm / ts / 65535
  const W = new Float32Array(NBONES)
  const n4 = nv + D.nt
  const wi = G.wi
  const SK = sink.get(matKey)
  let base = SK.p.length / 3
  const fixed = typeof o.col === 'function' ? null : new THREE.Color(o.col || '#ffffff')
  const ctx = reuse
  const si = [0, 0, 0, 0], sw = [0, 0, 0, 0]
  const bz = o.body ? o.body[0] : 0
  const bw = o.body ? o.body[1] || 0 : 0
  const SB = (SK.b ||= new SK.si.constructor(Uint16Array))
  ctx.cut = true
  const emit = (i, x, y, z, nx, ny, nz, dark) => {
    const a = src[i * 3], b = src[i * 3 + 1], t = src[i * 3 + 2]
    SK.p.push3(x, y, z)
    SK.n.push3(nx, ny, nz)
    // parts laid down since the last cut have no place on the body
    while (SB.length < SK.p.length / 3 * 4 - 4) SB.push(0, 0, 0, 0)
    SB.push(G.uv[a] + (G.uv[b] - G.uv[a]) * t, G.uv[nv + a] + (G.uv[nv + b] - G.uv[nv + a]) * t, bz, bw)
    const bAt = SB.length - 2
    ctx.hairy = false
    SK.uv.push((G.uv[a] + (G.uv[b] - G.uv[a]) * t) * us, (G.uv[nv + a] + (G.uv[nv + b] - G.uv[nv + a]) * t) * us)
    if (fixed) ctx.c.copy(fixed)
    else {
      ctx.i = t < 0.5 ? a : b
      ctx.x = x
      ctx.y = ctx.yy = y
      ctx.z = z
      ctx.nx = nx
      ctx.ny = ny
      ctx.nz = nz
      ctx.edge = f[a] + (f[b] - f[a]) * t
      where(H, ctx)
      o.col(ctx)
      if (ctx.hairy) SB.a[bAt] = bz + 8192
    }
    const ao = (G.ao[a] + (G.ao[b] - G.ao[a]) * t) / 255
    const sh = (o.skin ? 0.35 + 0.65 * ao : 0.75 + 0.25 * ao) * dark
    SK.c.push3(ctx.c.r * sh, ctx.c.g * sh, ctx.c.b * sh)
    if (t === 0) for (let k = 0; k < 4; k++) {
      si[k] = wi[k * n4 + a]
      sw[k] = D.W[a * 4 + k]
    } else {
      W.fill(0)
      for (let k = 0; k < 4; k++) {
        W[wi[k * n4 + a]] += D.W[a * 4 + k] * (1 - t)
        W[wi[k * n4 + b]] += D.W[b * 4 + k] * t
      }
      let tot = 0
      for (let k = 0; k < 4; k++) {
        let m = 0
        for (let q = 1; q < NBONES; q++) if (W[q] > W[m]) m = q
        si[k] = m
        sw[k] = Math.max(0, W[m])
        tot += sw[k]
        W[m] = -1
      }
      for (let k = 0; k < 4; k++) sw[k] /= tot
    }
    SK.si.push(si[0], si[1], si[2], si[3])
    SK.sw.push(sw[0], sw[1], sw[2], sw[3])
    return SK.p.length / 3 - 1
  }
  const nAt = (i) => {
    if (nor) return [nor[i * 3], nor[i * 3 + 1], nor[i * 3 + 2]]
    const a = src[i * 3], b = src[i * 3 + 1], t = src[i * 3 + 2]
    return [0, 1, 2].map((k) => N[a * 3 + k] + (N[b * 3 + k] - N[a * 3 + k]) * t)
  }
  if (o.skin) {
    for (let i = 0; i < nout; i++) emit(i, pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2], ...nAt(i), 1)
    for (let i = 0; i < idx.length; i += 3) SK.idx.push3(base + idx[i], base + idx[i + 1], base + idx[i + 2])
  } else {
    // the weave runs round and along each part, with seams where a tailor
    // would put them: at the armholes, inside the legs and under the arms
    const parts = [H.A.torso, H.A.armL, H.A.armR, H.A.legL, H.A.legR]
    const turn = [0, PI, 0, PI, 0] // where the seam runs, as an angle
    const rr = [0.14, 0.05, 0.05, 0.075, 0.075]
    const r = D.reg
    const seen = new Map()
    for (let i = 0; i < idx.length; i += 3) {
      const tv = [idx[i], idx[i + 1], idx[i + 2]]
      let arm = 0, leg = 0, sx = 0
      for (const v of tv) {
        const q = src[v * 3]
        arm += r.arm[q]
        leg += r.leg[q]
        sx += pos[v * 3]
      }
      const pi = arm > 1.5 ? (sx > 0 ? 1 : 2) : leg > 1.5 ? (sx > 0 ? 3 : 4) : 0
      const T = parts[pi].tab
      const th = tv.map((v) => {
        const k = clamp(Math.round((pos[v * 3 + 1] - T.y0) / T.dy), 0, T.ny - 1)
        const a = Math.atan2(pos[v * 3 + 2] - T.cz[k], pos[v * 3] - T.cx[k]) - turn[pi]
        return pi ? ((a % TAU) + TAU) % TAU : (((a + PI / 2) % TAU) + TAU) % TAU
      })
      const hi = Math.max(...th)
      const out3 = tv.map((v, j) => {
        const wrap = hi - th[j] > PI ? 1 : 0
        const key = v * 16 + pi * 2 + wrap
        let q = seen.get(key)
        if (q === undefined) {
          const n = nAt(v)
          q = emit(v, pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2], ...n, 1)
          // over the shoulder the cloth's length runs front to back
          const up = pi ? 0 : Math.max(0, n[1]) * smooth(1.3, 1.42, pos[v * 3 + 1])
          SK.uv.a[q * 2] = ((th[j] + wrap * TAU) * rr[pi]) / ts
          SK.uv.a[q * 2 + 1] = (pos[v * 3 + 1] - up * pos[v * 3 + 2]) / ts
          seen.set(key, q)
        }
        return q
      })
      SK.idx.push3(...out3)
    }
  }
  base = -1
  if (o.neck) {
    // the neckline as a ring of points by angle, for the collar
    const ring = new Array(72).fill(null)
    const cy = -0.022
    for (let e = 0; e < hem.length; e += 2) {
      const [u, w] = [hem[e] * 3, hem[e + 1] * 3]
      const A = [pos[u], pos[u + 1], pos[u + 2]], B = [pos[w], pos[w + 1], pos[w + 2]]
      if (Math.min(A[1], B[1]) < o.neck.min || Math.max(Math.abs(A[0]), Math.abs(B[0])) > 0.135) continue
      for (let k = 0; k <= 4; k++) {
        const t = k / 4
        const p = [0, 1, 2].map((q) => A[q] + (B[q] - A[q]) * t)
        const j = (((Math.round((Math.atan2(p[2] - cy, p[0]) / TAU) * 72) % 72) + 72) % 72)
        if (!ring[j] || p[1] > ring[j][1]) ring[j] = p
      }
    }
    H.neck = ring
  }
  // ---- the cut edge of the cloth turning back to the body
  if (o.hem) {
    // on torn, bloody clothes the edge is dark and frayed, not a clean fold
    const rim = (bz >> 1) & 15 ? 0.3 : 1
    const under = o.under ?? 0.001
    const inner = (i) => {
      const a = src[i * 3], b = src[i * 3 + 1], t = src[i * 3 + 2]
      return [0, 1, 2].map((k) => {
        const pa = P[a * 3 + k] + N[a * 3 + k] * under, pb = P[b * 3 + k] + N[b * 3 + k] * under
        return pa + (pb - pa) * t
      })
    }
    for (let e = 0; e < hem.length; e += 2) {
      const u = hem[e], w = hem[e + 1]
      const A = inner(u), B = inner(w)
      const ux = pos[w * 3] - pos[u * 3], uy = pos[w * 3 + 1] - pos[u * 3 + 1], uz = pos[w * 3 + 2] - pos[u * 3 + 2]
      const vx = A[0] - pos[u * 3], vy = A[1] - pos[u * 3 + 1], vz = A[2] - pos[u * 3 + 2]
      let nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx
      const l = Math.hypot(nx, ny, nz)
      if (l < 1e-10) continue
      nx /= l
      ny /= l
      nz /= l
      const q = [emit(u, pos[u * 3], pos[u * 3 + 1], pos[u * 3 + 2], nx, ny, nz, 0.8 * rim), emit(w, pos[w * 3], pos[w * 3 + 1], pos[w * 3 + 2], nx, ny, nz, 0.8 * rim), emit(w, B[0], B[1], B[2], nx, ny, nz, 0.5 * rim), emit(u, A[0], A[1], A[2], nx, ny, nz, 0.5 * rim)]
      SK.idx.push3(q[0], q[1], q[2])
      SK.idx.push3(q[0], q[2], q[3])
    }
  }
}
// Where on the body a point is: part, angle round it, sideways and front-back
// position, for the colour functions.
function where(H, x) {
  const r = H.D.reg
  const i = x.i
  const A = H.A
  const s = x.x >= 0 ? 'L' : 'R'
  x.part = r.arm[i] > 0.5 ? A['arm' + s] : r.leg[i] > 0.5 ? A['leg' + s] : r.head[i] > 0.5 ? A.head : A.torso
  const T = x.part.tab
  const k = clamp(Math.round((x.y - T.y0) / T.dy), 0, T.ny - 1)
  const dx = x.x - T.cx[k], dz = x.z - T.cz[k]
  x.th = Math.atan2(dz, dx)
  x.lx = dx * x.part.mir
  x.lz = Math.sin(x.th)
  return x
}
// How far inside a skin-tone patch and so on: the mesh's own masks.
export const maskOf = (H, name, i) => H.D.get[name][i] / 255
// The teeth and gums, hung from the head and the jaw.
export function teeth(sink, H, o) {
  const { D, P, nv } = H
  const G = D.get
  const T = G.T
  const n4 = nv + D.nt
  const n = new Float32Array(D.nt * 3)
  const sub = (i, k) => P[(nv + i) * 3 + k]
  for (let t = 0; t < T.length; t += 3) {
    const [a, b, c] = [T[t], T[t + 1], T[t + 2]]
    const u = [0, 1, 2].map((k) => sub(b, k) - sub(a, k)), v = [0, 1, 2].map((k) => sub(c, k) - sub(a, k))
    const q = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
    for (const i of [a, b, c]) for (let k = 0; k < 3; k++) n[i * 3 + k] += q[k]
  }
  const K = sink.get('plastic')
  const base = K.p.length / 3
  const c = new THREE.Color(o.color)
  for (let i = 0; i < D.nt; i++) {
    const l = Math.hypot(n[i * 3], n[i * 3 + 1], n[i * 3 + 2]) || 1
    K.p.push3(sub(i, 0), sub(i, 1), sub(i, 2) - (o.back ?? 0.001))
    K.n.push3(n[i * 3] / l, n[i * 3 + 1] / l, n[i * 3 + 2] / l)
    K.uv.push(0, 0)
    // gaps between them, brown toward the gums
    const lx = sub(i, 0), ly = sub(i, 1)
    const mid = o.mid ?? 1.606
    const k = (0.42 + 0.58 * Math.max(0, 1 - Math.abs(ly - mid) / 0.009)) * (0.7 + 0.3 * Math.abs(Math.cos((lx * PI) / 0.0075)))
    K.c.push3(c.r * k, c.g * k * (0.55 + 0.45 * k), c.b * k * (0.35 + 0.65 * k))
    K.si.push(...[0, 1, 2, 3].map((k) => G.wi[k * n4 + nv + i]))
    K.sw.push(...[0, 1, 2, 3].map((k) => D.W[(nv + i) * 4 + k]))
  }
  for (let i = 0; i < T.length; i += 3) K.idx.push3(base + T[i], base + T[i + 1], base + T[i + 2])
}
