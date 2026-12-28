// Car bodies as real surfaces: a lower body lofted from nose to tail (rounded
// in plan and section, creased along the flank, cut round the wheels), a
// glasshouse that leans in, painted pillars and roof laid on it, and lamps,
// grille, bumpers and shut lines set into the shape. Wrecks buckle and rust
// in the surface itself.
import * as THREE from 'three'
import { fbm3 } from './body.js'

const smooth = (a, b, x) => {
  const t = Math.max(0, Math.min(1, (x - a) / (b - a)))
  return t * t * (3 - 2 * t)
}
const lerp = (a, b, t) => a + (b - a) * t
const PI = Math.PI

// a grid of points as smooth geometry; col(p) tints it
function sheet(b, rows, o, flip = false) {
  const R = rows.length
  const C = rows[0].length
  const pos = new Float32Array(R * C * 3)
  const col = new Float32Array(R * C * 3)
  const uv = new Float32Array(R * C * 2)
  const c = new THREE.Color()
  const base = new THREE.Color(o.color || '#ffffff')
  for (let r = 0; r < R; r++) for (let k = 0; k < C; k++) {
    const p = rows[r][k]
    const i = r * C + k
    pos.set(p, i * 3)
    c.copy(base)
    o.tint?.(c, p)
    col.set([c.r, c.g, c.b], i * 3)
    uv.set([p[2] / 1.6, (p[1] + p[0] * 0.5) / 1.6], i * 2)
  }
  const idx = []
  for (let r = 0; r < R - 1; r++) for (let k = 0; k < C - 1; k++) {
    const a = r * C + k, d = a + C
    if (flip) idx.push(a, d, a + 1, a + 1, d, d + 1)
    else idx.push(a, a + 1, d, a + 1, d + 1, d)
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.BufferAttribute(pos, 3))
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
  g.setAttribute('color', new THREE.BufferAttribute(col, 3))
  g.setIndex(idx)
  g.computeVertexNormals()
  b.add(g, { mat: o.mat, keepColor: true })
}
// a bar of rounded section swept along a path on the ground plane
function bar(b, path, y, hw, hh, o) {
  const sec = []
  for (let i = 0; i <= 12; i++) {
    const a = (i / 12) * PI * 2
    const c = Math.cos(a), s = Math.sin(a)
    sec.push([Math.sign(c) * Math.abs(c) ** 0.55 * hw, Math.sign(s) * Math.abs(s) ** 0.55 * hh])
  }
  const rows = path.map((p, i) => {
    const q = path[Math.min(path.length - 1, i + 1)], w = path[Math.max(0, i - 1)]
    let tx = q[0] - w[0], tz = q[1] - w[1]
    const l = Math.hypot(tx, tz) || 1
    tx /= l
    tz /= l
    const e = i === 0 || i === path.length - 1 ? 0.35 : 1
    return sec.map(([u, v]) => [p[0] - tz * u * e, y + v * (0.5 + e / 2), p[1] + tx * u * e])
  })
  sheet(b, rows, o, true)
}

export function carBody(b, S, kind, paintCol, o) {
  const { rnd, wreck } = o
  const W2 = S.W / 2
  const zf = S.front, zb = S.back
  const sill = Math.min(...S.lower.map((p) => p[1]))
  const Ra = S.r + 0.065
  const ay = S.r + 0.01
  const sd = rnd() * 40
  // the top line: bonnet, belt and boot
  const tops = S.lower.filter((p) => p[1] > 0.6).sort((a, q) => a[0] - q[0])
  const topY = (z) => {
    let i = 1
    while (i < tops.length - 1 && tops[i][0] < z) i++
    const [z0, y0] = tops[i - 1], [z1, y1] = tops[i]
    return lerp(y0, y1, Math.max(0, Math.min(1, (z - z0) / (z1 - z0 || 1))))
  }
  const topS = (z) => (S.bed && z < 0 ? topY(z) : (topY(z - 0.12) + topY(z) * 2 + topY(z + 0.12)) / 4)
  // half width in plan: a gentle barrel, rounded corners at both ends
  const plan = (z) => {
    const t = (z - (zf + zb) / 2) / ((zf - zb) / 2)
    let w = W2 * (1 - 0.055 * t ** 4)
    for (const [end, r] of [[zf, 0.34], [zb, S.bed ? 0.08 : 0.26]]) {
      const d = Math.abs(end - z)
      if (d < r) w -= r * 0.55 * (1 - Math.sqrt(Math.max(0, 1 - (1 - d / r) ** 2)))
    }
    return w
  }
  // a wreck is pushed in at one corner and dented along the sides
  const hit = wreck > 0.35 ? { x: rnd() < 0.5 ? -1 : 1, k: wreck * (0.5 + rnd() * 0.6) } : null
  const dent = (p) => {
    if (!wreck) return p
    const n = fbm3(p[0] * 2.2 + sd, p[1] * 2.6, p[2] * 1.7)
    const d = smooth(0.52, 0.75, n) * 0.07 * wreck
    p[0] -= Math.sign(p[0]) * d * smooth(0.3, 0.6, Math.abs(p[0]))
    p[1] -= d * 0.5 * smooth(0.7, 0.9, p[1])
    if (hit) {
      const k = smooth(zf - 1.0, zf, p[2]) * smooth(-0.9, 0.8, p[0] * hit.x) * hit.k
      p[2] -= k * 0.34
      p[1] += Math.sin(p[2] * 13 + p[0] * 4) * 0.045 * k * smooth(0.6, 0.85, p[1])
    }
    return p
  }
  // dust low down, rust along the sills and arches, sun-bleach on top
  const rustC = new THREE.Color('#5e3a26')
  const dustC = new THREE.Color('#8a7a64')
  const primer = new THREE.Color('#7e6656')
  const tint = (c, p) => {
    const n = fbm3(p[0] * 5 + sd, p[1] * 6, p[2] * 5)
    const low = smooth(0.62, 0.32, p[1])
    let arch = 0
    for (const az of S.ax) arch = Math.max(arch, smooth(Ra + 0.1, Ra, Math.hypot(p[2] - az, p[1] - ay)))
    c.lerp(dustC, (0.2 + wreck * 0.15) * low + 0.08 * n)
    c.lerp(primer, smooth(0.62, 0.7, n) * wreck * 0.7)
    c.lerp(rustC, smooth(0.5 - wreck * 0.22, 0.72, n * 0.75 + Math.max(low * 0.4, arch * 0.45)) * (0.15 + wreck))
    if (p[1] > 0.84) c.multiplyScalar(1 + 0.1 * wreck * (n - 0.4))
  }
  const skin = { mat: 'carPaint', color: paintCol, tint }
  // the flank at a height between the sill and the shoulder
  const flank = (z, y) => {
    const t = topS(z)
    const h = Math.max(0, Math.min(1, (y - sill) / (t - sill)))
    const w = plan(z)
    const crease = 0.012 * smooth(0.7, 0.75, h) - 0.028 * smooth(0.75, 1, h)
    return w * (0.945 + 0.055 * Math.sin(Math.min(1, h * 1.35) * PI * 0.5)) + crease
  }
  const bottom = (z) => {
    let y = sill + 0.1 * smooth(zf - 0.45, zf, z) + 0.12 * smooth(zb + 0.4, zb, z)
    for (const az of S.ax) {
      const d = Math.abs(z - az)
      if (d < Ra) y = Math.max(y, ay + Math.sqrt(Ra * Ra - d * d))
    }
    return y
  }
  // stations: close together at the wheels, the ends and a truck's bulkhead
  const zs = new Set([zb, zf])
  for (let i = 1; i < 30; i++) zs.add(lerp(zb, zf, i / 30))
  for (const az of S.ax) for (let i = -8; i <= 8; i++) zs.add(az + Math.sin((i / 8) * PI * 0.5) * Ra * 0.9999)
  for (const e of [0.03, 0.08, 0.16, 0.26]) zs.add(zf - e).add(zb + e)
  if (S.bed) zs.add(-0.355).add(-0.365)
  const Z = [...zs].sort((a, q) => a - q).filter((z, i, A) => !i || z - A[i - 1] > 0.004)
  const RS = 7
  const section = (z, s) => {
    const t = topS(z)
    const y0 = bottom(z)
    const yS = t - 0.055
    const out = []
    for (let i = 0; i <= RS; i++) {
      const y = lerp(y0, Math.max(yS, y0 + 0.01), i / RS)
      out.push(dent([s * flank(z, y), y, z]))
    }
    // over the shoulder and across to the middle, slightly crowned
    const w = flank(z, yS)
    for (let i = 1; i <= 3; i++) {
      const a = (i / 3) * PI * 0.5
      out.push(dent([s * (w - 0.07 * (1 - Math.cos(a))), yS + 0.055 * Math.sin(a), z]))
    }
    const wi = w - 0.07
    const hood = smooth(1.0, 1.5, z)
    for (const f of [0.78, 0.52, 0.48, 0.22, 0]) out.push(dent([s * wi * f, t + 0.022 * (1 - f * f) + (f < 0.5 ? 0.012 * hood : 0), z]))
    return out
  }
  for (const s of [1, -1]) sheet(b, Z.map((z) => section(z, s)), skin, s < 0)
  // nose and tail: closed across, bowed a little
  const endZ = (z, x) => z + Math.sign(z) * 0.05 * (1 - (x / W2) ** 2)
  for (const z of [zf, zb]) {
    const L = section(z, 1), n = L.length
    const rows = []
    for (let r = 0; r < n; r++) {
      const row = []
      for (let k = 0; k <= 8; k++) {
        const x = L[r][0] * (1 - k / 4)
        row.push(dent([x, L[r][1], endZ(z, x)]))
      }
      rows.push(row)
    }
    sheet(b, rows, skin, z > 0)
  }
  // wheel arches: a rolled lip and a dark liner
  for (const s of [1, -1]) for (const az of S.ax) {
    const lip = []
    const liner = [[], []]
    for (let i = 0; i <= 14; i++) {
      const a = (i / 14) * PI
      const z = az + Math.cos(a) * Ra, y = ay + Math.sin(a) * Ra
      if (y < sill) continue
      const x = flank(z, y)
      lip.push([s * (x + 0.004), y, z])
      liner[0].push([s * (x - 0.012), y, z])
      liner[1].push([s * (x - 0.42), y, z])
    }
    b.tube(lip, 0.014, { mat: 'carPaint', color: paintCol, tseg: 20, seg: 6, ao: 0 })
    sheet(b, liner, { mat: 'plain', color: '#0c0c0d' }, s > 0)
    b.cyl(Ra, Ra, 0.02, { mat: 'plain', color: '#0c0c0d', x: s * (W2 - 0.43), y: ay, z: az, rz: PI / 2, seg: 20 })
  }

  // ---- the glasshouse
  const G = S.glass
  const yB = G[0][1] - 0.035
  const yR = S.roof[2] - 0.03
  const lineZ = (pts, y) => {
    for (let i = 1; i < pts.length; i++) {
      const [z0, y0] = pts[i - 1], [z1, y1] = pts[i]
      if ((y - y0) * (y - y1) <= 0) return lerp(z0, z1, (y - y0) / (y1 - y0 || 1))
    }
    return y < pts[0][1] ? pts[0][0] : pts[pts.length - 1][0]
  }
  const frontPts = [G[0], G[1]]
  const rearPts = G.slice(2).reverse()
  const gh = (t, a, out = 0) => {
    const y = lerp(yB, yR, t)
    const z1 = lineZ(frontPts, y) + (t < 0.1 ? 0.02 : 0), z0 = lineZ(rearPts, y)
    const hw = lerp(W2 - 0.075, W2 - 0.225, t ** 1.25) + out
    const hz = (z1 - z0) / 2 + out
    const c = Math.cos(a), s = Math.sin(a)
    const e = 0.24
    const x = Math.sign(c) * Math.abs(c) ** e * hw
    // glass bows out in plan, front and back
    const bow = 0.07 * (1 - (x / hw) ** 2) * Math.sign(s) * smooth(0.6, 1, Math.abs(s))
    return dent([x, y, (z0 + z1) / 2 + Math.sign(s) * Math.abs(s) ** e * hz + bow])
  }
  const ringA = []
  for (let i = 0; i <= 48; i++) {
    // more points at the corners
    const u = (i / 48) * PI * 2
    ringA.push(u - Math.sin(u * 4) * 0.12)
  }
  const T = [0, 0.18, 0.4, 0.62, 0.82, 0.95, 1.0]
  const broken = wreck > 0.3 && rnd() < 0.6
  sheet(b, T.map((t) => ringA.map((a) => gh(t, a))), { mat: broken ? 'plain' : 'carGlass', color: broken ? '#14120f' : '#10161a' }, true)
  // roof: a rail round the top of the glass, then a crowned skin
  const roof = [[0.9, 0.006], [0.95, 0.012], [1.0, 0.008]].map(([t, w]) => ringA.map((a) => gh(t, a, w)))
  const midZ = (S.roof[0] + S.roof[1]) / 2
  for (const [f, y] of [[0.965, 0.022], [0.9, 0.036], [0.72, 0.05], [0.45, 0.06], [0.2, 0.064], [0.001, 0.065]]) roof.push(ringA.map((a) => {
    const p = gh(1, a, 0.008)
    return dent([p[0] * f, yR + y, midZ + (p[2] - midZ) * f])
  }))
  sheet(b, roof, skin, true)
  // pillars: strips of the same surface, between two sweeps of angle
  const strip = (a0, a1, w, st, t0 = 0) => sheet(b, [0, 0.2, 0.4, 0.6, 0.8, 0.94].map((u) => {
    const t = lerp(t0, 0.94, u / 0.94)
    const row = []
    for (let i = 0; i <= 6; i++) row.push(gh(t, lerp(a0(t), a1(t), i / 6), w))
    return row
  }), st, true)
  // the angle on the flank where the glass reaches z
  const angAt = (z) => (t) => {
    let lo = -PI / 2 + 0.01, hi = PI / 2 - 0.01
    for (let i = 0; i < 22; i++) {
      const m = (lo + hi) / 2
      if (gh(t, m)[2] < z) lo = m
      else hi = m
    }
    return (lo + hi) / 2
  }
  const mir = (f) => (t) => PI - f(t)
  const k = (v) => () => v
  const side = (a0, a1, w, st) => {
    strip(a0, a1, w, st)
    strip(mir(a1), mir(a0), w, st)
  }
  const black = { mat: 'plastic', color: '#17181a' }
  side(k(0.62), k(0.98), 0.007, skin) // windscreen pillars
  const [rz0, rz1] = S.roof
  const mz = (rz0 + rz1) / 2 - 0.05
  if (!S.bed) side(angAt(mz - 0.045), angAt(mz + 0.045), 0.006, black)
  if (kind === 'wagon' || kind === 'suv') side(angAt(rz0 + 0.5), angAt(rz0 + 0.62), 0.007, skin)
  side(k(kind === 'sedan' ? -1.0 : -0.95), k(kind === 'sedan' ? -0.5 : -0.62), 0.007, skin)
  // rubber along the foot of the glass
  b.tube(ringA.filter((_, i) => i % 2 === 0).map((a) => gh(0.045, a, 0.004)), 0.011, { ...black, tseg: 72, seg: 5, ao: 0 })

  // ---- shut lines, handles, mirrors, trim
  const seamCol = { mat: 'plain', color: '#0d0d0e', ao: 0, seg: 4 }
  const onSide = (s, z, y, e = 0) => dent([s * (flank(z, y) + e), y, z])
  const doors = S.seams ? [S.seams] : [[mz + 0.02, G[0][0] - 0.04], ...(kind === 'hatch' ? [] : [[Math.max(S.ax[0] + Ra * 0.82, mz - 1.02), mz - 0.02]])]
  for (const s of [1, -1]) {
    for (const [z0, z1] of doors) {
      const a = Math.min(z0, z1), q = Math.max(z0, z1)
      const yt = topS((a + q) / 2) - 0.05
      const yb = sill + 0.075
      const P = []
      for (const [z, y] of [[a + 0.02, yt], [a, yt - 0.15], [a, (yt + yb) / 2], [a + 0.01, yb + 0.06], [a + 0.05, yb], [(a + q) / 2, yb], [q - 0.05, yb], [q, yb + 0.06], [q, (yt + yb) / 2], [q, yt - 0.1], [q - 0.03, yt]]) {
        // keep clear of the arch
        let zz = z
        for (const az of S.ax) if (Math.hypot(z - az, y - ay) < Ra + 0.05) zz = az + Math.sign(z - az || 1) * Math.sqrt(Math.max(0, (Ra + 0.05) ** 2 - (y - ay) ** 2))
        P.push(onSide(s, zz, y, 0.0005))
      }
      b.tube(P, 0.0045, { ...seamCol, tseg: 40 })
      const hz = a + 0.17, hy = yt - 0.09
      const hx = flank(hz, hy)
      b.box(0.012, 0.045, 0.15, { mat: 'plain', color: '#101012', x: s * (hx - 0.002), y: hy, z: hz, r: 0.005 })
      b.box(0.016, 0.022, 0.15, { mat: 'chrome', color: '#b4b8bc', x: s * (hx + 0.014), y: hy + 0.004, z: hz, r: 0.006 })
    }
    // a rubbing strip along the doors
    const L = []
    for (let i = 0; i <= 12; i++) L.push(onSide(s, lerp(S.ax[0] + Ra + 0.06, S.ax[1] - Ra - 0.06, i / 12), sill + 0.2, 0.004))
    b.tube(L, 0.013, { ...black, tseg: 16, seg: 6, ao: 0 })
    if (!(wreck > 0.4 && rnd() < 0.5)) {
      const mzz = G[0][0] - 0.2
      b.box(0.07, 0.03, 0.05, { ...black, x: s * (W2 - 0.03), y: G[0][1] + 0.05, z: mzz })
      b.box(0.17, 0.115, 0.09, { mat: 'carPaint', color: paintCol, x: s * (W2 + 0.075), y: G[0][1] + 0.1, z: mzz, ry: s * 0.12, r: 0.035, ao: 0 })
      b.box(0.14, 0.085, 0.006, { mat: 'chrome', color: '#c8d0d6', x: s * (W2 + 0.07), y: G[0][1] + 0.1, z: mzz - 0.046, ry: s * 0.12, r: 0.002, ao: 0 })
    }
  }
  // bonnet and boot shut lines
  const across = (z, w, r = 0.0045) => {
    const P = []
    for (let i = 0; i <= 10; i++) {
      const x = lerp(-w, w, i / 10)
      P.push(dent([x, topS(z) + 0.022 * (1 - (x / w) ** 2) + (Math.abs(x / w) < 0.45 ? 0.011 * smooth(1.0, 1.5, z) : 0) + 0.002, z]))
    }
    b.tube(P, r, { ...seamCol, tseg: 20 })
  }
  across(G[0][0] + 0.09, W2 - 0.16)
  for (const s of [1, -1]) {
    const P = []
    for (let i = 0; i <= 8; i++) {
      const z = lerp(G[0][0] + 0.09, zf - 0.1, i / 8)
      const w = flank(z, topS(z) - 0.055) - 0.07
      P.push(dent([s * w, topS(z) + 0.003, z]))
    }
    b.tube(P, 0.0045, { ...seamCol, tseg: 16 })
  }
  if (kind === 'sedan') across(rearPts[0][0] - 0.06, W2 - 0.16)
  // wipers
  for (const x of [-0.42, 0.18]) b.beam([x, G[0][1] + 0.03, G[0][0] + 0.03], [x + 0.46, G[0][1] + 0.1, G[0][0] - 0.03], 0.012, 0.012, black)

  // ---- the face
  const noseY = topS(zf - 0.02)
  const ly = noseY - 0.13
  const F = (x) => endZ(zf, x)
  const push = hit ? hit.k : 0
  const shift = (x) => -0.34 * push * smooth(-0.9, 0.8, x * (hit?.x || 1))
  for (const s of [1, -1]) {
    const lx = s * (plan(zf) - 0.19)
    const z = F(lx) + shift(lx)
    const dead = wreck > 0.3 && rnd() < 0.6
    b.box(0.33, 0.17, 0.05, { mat: 'plain', color: '#0e0f10', x: lx, y: ly, z: z - 0.004, r: 0.02 })
    b.torus(0.068, 0.009, { mat: 'chrome', color: '#c0c4c8', x: lx + s * 0.075, y: ly, z: z + 0.025, rs: 6, ts2: 22 })
    b.torus(0.052, 0.007, { mat: 'chrome', color: '#c0c4c8', x: lx - s * 0.075, y: ly, z: z + 0.025, rs: 6, ts2: 20 })
    for (const [dx, r] of [[0.075, 0.066], [-0.075, 0.05]]) {
      b.lathe([[0.001, 0], [r * 0.45, 0.006], [r * 0.85, 0.03], [r, 0.05]], { mat: 'chrome', color: dead ? '#5a5a58' : '#e6eaee', x: lx + s * dx, y: ly, z: z - 0.026, rx: PI / 2, seg: 18 })
      if (!dead) b.sphere(r, { mat: 'headLens', color: '#f2f4f0', x: lx + s * dx, y: ly, z: z + 0.018, sz: 0.28, ws: 16, hs: 10, ao: 0 })
    }
    // indicator wrapped round the corner
    b.box(0.1, 0.055, 0.12, { mat: 'glowAmber', color: '#9a6a1c', x: s * (plan(zf - 0.1) - 0.035), y: ly - 0.13, z: zf - 0.1 + shift(lx), ry: s * 0.75, r: 0.014 })
    // tail lamps: red over amber over white in a dark bezel
    if (!S.bed) {
      const tx = s * (plan(zb) - 0.13), tz = endZ(zb, tx)
      const ty = topS(zb + 0.03) - 0.17
      b.box(0.27, 0.19, 0.05, { mat: 'plain', color: '#101112', x: tx, y: ty, z: tz + 0.004, ry: s * 0.1, r: 0.016 })
      b.box(0.24, 0.085, 0.03, { mat: 'glowRed', color: '#6a1610', x: tx, y: ty + 0.04, z: tz - 0.02, ry: s * 0.1, r: 0.012 })
      b.box(0.115, 0.06, 0.03, { mat: 'glowAmber', color: '#8a5a14', x: tx + s * 0.062, y: ty - 0.045, z: tz - 0.018, ry: s * 0.1, r: 0.01 })
      b.box(0.115, 0.06, 0.03, { mat: 'glass', color: '#e4e2da', x: tx - s * 0.062, y: ty - 0.045, z: tz - 0.024, ry: s * 0.1, r: 0.01 })
    }
  }
  const gw = (plan(zf) - 0.38) * 2
  const gz = F(0) + shift(0)
  b.box(gw, 0.16, 0.05, { mat: 'plain', color: '#0b0c0d', y: ly, z: gz - 0.012, r: 0.02 })
  for (let i = 0; i < 5; i++) b.box(gw - 0.04, 0.009, 0.022, { mat: 'chrome', color: '#a4a8ac', y: ly - 0.058 + i * 0.029, z: gz + 0.016 })
  for (const x of [-1, 0, 1]) b.box(0.01, 0.14, 0.02, { mat: 'chrome', color: '#a4a8ac', x: x * gw * 0.3, y: ly, z: gz + 0.012 })
  b.cyl(0.036, 0.036, 0.012, { mat: 'chrome', color: '#d4d8dc', y: ly, z: gz + 0.032, rx: PI / 2, seg: 18 })
  // bumpers following the plan
  const bump = rnd() < 0.5 ? { mat: 'chrome', color: '#b0b4b8' } : { mat: 'plastic', color: '#1d1e20' }
  for (const end of [zf, zb]) {
    const sg = Math.sign(end)
    const path = []
    for (const d of [0.5, 0.36, 0.24, 0.13, 0.05]) path.push([plan(end - sg * d) + 0.02, end - sg * (d - 0.05)])
    for (const f of [0.8, 0.5, 0.2, 0]) path.push([plan(end) * f, endZ(end, plan(end) * f) + sg * 0.06])
    const full = [...path, ...path.slice(0, -1).reverse().map(([x, z]) => [-x, z])]
    if (sg < 0) full.reverse()
    const y = sill + 0.13
    bar(b, full.map(([x, z]) => [x, z + (sg > 0 ? shift(x) : 0)]), y, 0.05, 0.082, { ...bump, tint: (c, p) => c.lerp(dustC, 0.15 + 0.2 * fbm3(p[0] * 5, p[1] * 5, p[2] * 5)) })
    b.box(0.46, 0.115, 0.012, { mat: 'plastic', color: '#141414', y: sg > 0 ? y + 0.005 : S.bed ? y + 0.01 : topS(zb + 0.03) - 0.2, z: endZ(end, 0) + sg * (sg > 0 || S.bed ? 0.115 : 0.012) + (sg > 0 ? shift(0) : 0) })
    b.box(0.43, 0.095, 0.012, { mat: 'paint', color: '#ddd9c6', y: sg > 0 ? y + 0.005 : S.bed ? y + 0.01 : topS(zb + 0.03) - 0.2, z: endZ(end, 0) + sg * (sg > 0 || S.bed ? 0.119 : 0.016) + (sg > 0 ? shift(0) : 0) })
  }
  return { flank, topS, plan, sill, Ra, ay }
}
