// Dressing a figure: skin, clothes, face, hair, hats, footwear and kit, all
// laid over the lofted body from body.js so every piece fits the same shape.
// Clothes are lofts with thickness, hems, folds and woven-in patterns; small
// hardware (buttons, buckles, pouches, badges) is rigid and sits on the
// outermost cloth surface, oriented to it.
import * as THREE from 'three'
import { artBlob } from '../render/art.js'
import { layHair, scalpLine } from './hair.js'
import { Part, TabPart, Sink, lay, flushSink, anatomy, remeasure, footPart, smooth, vn3, fbm3 } from './body.js'
import { cut, teeth } from './human.js'

const TAU = Math.PI * 2
const PI = Math.PI
// angle away from the front of a part: 0 at the front centre, pi at the back
const af = (th) => Math.abs(Math.atan2(Math.cos(th), Math.sin(th)))
const C = (h) => new THREE.Color(h)
const lerpC = (o, a, b, t) => {
  o.r = a.r + (b.r - a.r) * t
  o.g = a.g + (b.g - a.g) * t
  o.b = a.b + (b.b - a.b) * t
  return o
}
const BLOOD = C('#3a0906')
const BLOOD2 = C('#5c140d')
const DIRT = C('#4a3e30')
const BRUISE = C('#4a3a48')
const hex = (c) => '#' + c.getHexString()
const tint = (h, k) => hex(C(h).multiplyScalar(k))
const mixHex = (a, b2, t) => hex(C(a).lerp(C(b2), t))

// ---------------------------------------------------------------- colours
// Cloth: base tone with mottling plus optional plaid, camo, denim wash, side
// stripes, grime creeping up from the ground and (on the dead) blood.
const clamp01 = (v) => Math.max(0, Math.min(1, v))
// Blender art on the body: wound places (centre, radii) and the big folds.
const WOUNDS = [0, 0, 0, [0.185, 1.36, 0.02, 0.055, 0.06, 0.06], [-0.085, 1.245, 0.1, 0.075, 0.075, 0.09], [0.045, 1.06, 0.11, 0.075, 0.062, 0.09], [-0.205, 1.03, 0.02, 0.05, 0.085, 0.045], [0.1, 0.62, 0.05, 0.062, 0.1, 0.07]]
let FOLDS = null
const folds = (i, heavy) => {
  if (!FOLDS) {
    const b = artBlob('folds')
    FOLDS = new Int8Array(b.buffer, b.byteOffset, b.length)
  }
  return FOLDS[i + (heavy ? FOLDS.length / 2 : 0)] * 0.00015
}
function fabric(h, o = {}) {
  const base = C(h)
  const stripe = o.stripe ? C(o.stripe) : null
  const sd = o.seed || 0
  const blood = o.blood || 0
  const dirt = o.dirt ?? 0.25
  const grease = o.grease ? C('#22201c') : null
  return (x) => {
    const c = x.c.copy(base)
    if (o.denim) {
      // fading where denim wears: thigh fronts, knees and the seat
      const front = smooth(0.15, 0.95, x.lz)
      const wear = Math.min(1, Math.exp(-(((x.y - 0.7) / 0.12) ** 2)) * 0.9 + Math.exp(-(((x.y - 0.5) / 0.04) ** 2)) * 0.8)
      const seat = x.part.limb ? 0 : smooth(-0.3, -0.8, x.lz) * Math.exp(-(((x.yy - 0.9) / 0.05) ** 2))
      c.multiplyScalar(1 + 0.34 * front * wear + 0.22 * seat)
      if (x.part.limb && x.lx > 0 && Math.abs(x.lz) < 0.07) c.multiplyScalar(0.8)
    }
    if (stripe && x.part.limb && x.lx > 0 && Math.abs(x.lz) < 0.2) lerpC(c, c, stripe, smooth(0.2, 0.12, Math.abs(x.lz)))
    const n = vn3(x.x * 11 + sd, x.yy * 11, x.z * 11)
    c.multiplyScalar(0.93 + n * 0.12)
    if (dirt) {
      const g = fbm3(x.x * 6 + sd * 3, x.yy * 6, x.z * 6)
      const k = (1 - smooth(0.04, 0.32, x.yy)) * 0.55 + smooth(0.56, 0.8, g) * 0.35
      lerpC(c, c, DIRT, Math.min(1, k * dirt))
    }
    if (grease) {
      const g = fbm3(x.x * 9 + 5, x.yy * 9 + 1, x.z * 9)
      lerpC(c, c, grease, smooth(0.62, 0.7, g) * 0.7)
    }
    if (blood && !x.cut) {
      const g = fbm3(x.x * 5.5 + sd * 7, x.yy * 5.5 + 3, x.z * 5.5)
      lerpC(c, c, g > 0.7 ? BLOOD : BLOOD2, smooth(0.55, 0.65, g) * blood)
    }
    // white cloth in hard sun blooms; keep albedo below that
    const lum = c.r * 0.3 + c.g * 0.59 + c.b * 0.11
    if (lum > 0.5) c.multiplyScalar(0.5 / lum)
  }
}
// Skin with pores-scale mottling; on the dead, bruising, veins and gore.
// dead skin: sallow and grey, the green only a hint
function deadTone(c) {
  lerpC(c, c, C('#7d6f58'), 0.42)
  c.multiplyScalar(0.62)
}
function skinFn(h, Z, sd, o = {}) {
  const base = C(h)
  if (Z) deadTone(base)
  const tat = o.tattoo ? C('#2a3a46') : null
  return (x) => {
    const c = x.c.copy(base)
    c.multiplyScalar(0.95 + vn3(x.x * 26 + sd, x.yy * 26, x.z * 26) * 0.09)
    if (tat && x.part.limb && x.yy > 0.98 && x.yy < 1.38) {
      const t = fbm3(x.x * 30 + 3, x.yy * 30, x.z * 30)
      const band = Math.abs(Math.sin(x.yy * 60 + x.th * 2)) < 0.25 ? 1 : 0
      lerpC(c, c, tat, Math.max(smooth(0.6, 0.64, t), band * smooth(0.4, 0.5, t)) * 0.85)
    }
    if (Z) {
      const m = fbm3(x.x * 8 + sd, x.yy * 8, x.z * 8)
      lerpC(c, c, BRUISE, smooth(0.5, 0.7, m) * 0.6)
      const v = vn3(x.x * 70 + sd, x.yy * 70, x.z * 70)
      if (Math.abs(v - 0.5) < 0.035) c.multiplyScalar(0.78)
      const g = fbm3(x.x * 5 + sd * 3, x.yy * 5, x.z * 5)
      lerpC(c, c, BRUISE, smooth(0.6, 0.75, g) * 0.5)
    }
  }
}
// ---------------------------------------------------------------- garments
// hem: bottom of the torso garment; neck: neckline style; off: thickness;
// open: half-angle of an open front; skirt: continues below the waist.
const TOPS = {
  tee: { hem: 0.952, neck: 'crew', off: 0.008, loose: 0.005 },
  polo: { hem: 0.958, neck: 'polo', off: 0.008, loose: 0.004, placket: 2 },
  shirt: { hem: 0.995, neck: 'collar', off: 0.006, tuck: true, placket: 6 },
  uniform: { hem: 0.995, neck: 'collar', off: 0.007, tuck: true, placket: 6, pockets: 2, epaulettes: true },
  flannel: { hem: 0.948, neck: 'collar', off: 0.01, loose: 0.005, placket: 6, pockets: 2 },
  hoodie: { hem: 0.915, neck: 'hood', off: 0.016, loose: 0.008, band: 0.032, cuffs: true },
  jacket: { hem: 0.94, neck: 'lapel', off: 0.022, open: 0.2, band: 0.026, inner: true, cuffs: true },
  coat: { hem: 0.6, neck: 'lapel', off: 0.02, open: 0.15, skirt: true, inner: true, buttons: true },
  cardigan: { hem: 0.925, neck: 'v', v: 0.13, off: 0.016, open: 0.1, inner: true, buttons: true, band: 0.022, cuffs: true },
  scrubs: { hem: 0.94, neck: 'v', off: 0.012, loose: 0.007, pockets: 1 },
  coveralls: { hem: 0.995, neck: 'collar', off: 0.012, zip: true },
  chef: { hem: 0.84, neck: 'mandarin', off: 0.014, skirt: true, double: true },
  turnout: { hem: 0.79, neck: 'stand', off: 0.03, skirt: true, closures: true, cuffs: true },
  track: { hem: 0.94, neck: 'stand', off: 0.012, zip: true, band: 0.026, cuffs: true },
  tank: { hem: 0.955, neck: 'tank', off: 0.005 },
  gown: { hem: 0.56, neck: 'crew', off: 0.012, skirt: true, backOpen: 0.22 },
}
// Height of the neckline by angle round the neck, on the real slope from the
// nape down to the pit of the throat.
const neckBase = (a) => 1.512 - 0.018 * smooth(PI, PI / 2, a) - 0.036 * smooth(PI / 2, 0.1, a)
function neckline(S) {
  switch (S.neck) {
    case 'v':
      return (th) => neckBase(af(th)) + 0.002 - (S.v ?? 0.085) * Math.max(0, 1 - af(th) / 0.62)
    case 'lapel':
      return (th) => neckBase(af(th)) + 0.008 - (S.v ?? 0.15) * Math.max(0, 1 - af(th) / 0.7)
    case 'crew':
      return (th) => neckBase(af(th)) - 0.004
    default:
      return (th) => neckBase(af(th)) + 0.006
  }
}
// A skirt hanging from the waist, clear of the seat and both legs: coats,
// gowns, aprons. Cloth hangs: it never tucks back in below the hips.
function skirtPart(A, flare = 1) {
  const src = A.hip.tab
  const { nt } = src
  const dy = 0.02
  const y0 = 0.28
  const ny = Math.round((1.2 - y0) / dy) + 1
  const R = new Float32Array(ny * nt)
  const V = new Uint16Array(ny * nt)
  const cx = new Float32Array(ny)
  const cz = new Float32Array(ny)
  const c0 = A.hip.tab.cz[0]
  for (let r = ny - 1; r >= 0; r--) {
    const y = y0 + r * dy
    cz[r] = c0
    const l = A.legL.at(Math.max(0.1, y), {})
    for (let j = 0; j < nt; j++) {
      const th = (j / nt) * TAU
      const cs = Math.cos(th)
      const sn = Math.sin(th)
      let rad = 0
      if (y > 0.86) rad = A.hip.radius(y, th)
      else {
        // far side of a circle round each leg, seen from the middle
        const cc = Math.abs(l.x)
        const rr = Math.max(l.w, l.f, l.k) + 0.012
        const u = cc * Math.abs(cs)
        const disc = rr * rr - cc * cc + u * u
        if (disc > 0) rad = u + Math.sqrt(disc)
      }
      if (r < ny - 1) rad = Math.max(rad, R[(r + 1) * nt + j] + (y < 1.0 ? dy * 0.075 * flare : -dy))
      R[r * nt + j] = rad
    }
  }
  for (let k = 0; k < 4; k++) {
    const s = R.slice()
    for (let r = 0; r < ny; r++) for (let j = 0; j < nt; j++) R[r * nt + j] = s[r * nt + j] * 0.5 + (s[r * nt + ((j + 1) % nt)] + s[r * nt + ((j + nt - 1) % nt)]) * 0.25
  }
  const p = new TabPart(A.H, { ny, nt, y0, dy, y1: 1.2, lo: y0, hi: 1.2, R, V, cx, cz })
  p.rad = 0.17
  return p
}
// skirts follow the hips at the waist and partly each thigh lower down
function skirtW(y, lx, lz, acc, x) {
  const H = 1
  const SP = 2
  const TL = 14
  const TR = 17
  if (y > 1.0) {
    const s = smooth(1.0, 1.12, y)
    acc[SP] = s
    acc[H] = 1 - s
    return
  }
  const d = Math.min(1, Math.max(0, (0.96 - y) / 0.42)) * 0.72
  const sl = smooth(-0.07, 0.07, x)
  acc[H] = 1 - d
  acc[TL] = d * sl
  acc[TR] = d * (1 - sl)
}

// ---------------------------------------------------------------- main
export function dress(b, spec, rnd) {
  const sink = new Sink()
  const Z = spec.zombie
  const A = anatomy(spec, spec.level ?? (Z ? 1 : 0))
  const { torso, armL, armR, legL, legR, head, H } = A
  torso.rad = 0.14
  armL.rad = armR.rad = 0.045
  legL.rad = legR.rad = 0.065
  armL.limb = armR.limb = legL.limb = legR.limb = true
  head.rad = 0.09
  const res = spec.res ?? (Z ? 0.72 : 1)
  const O = spec.outfit
  const sd = (spec.seed || 1) % 997
  const top = O.top || { kind: 'tee', color: '#777777', sleeves: 'short' }
  const legs = O.legs || { kind: 'jeans', color: '#334455' }
  const shoes = O.shoes || { kind: 'boots', color: '#2a2420' }
  const extras = O.extras || []
  const has = (e) => extras.includes(e)
  const crawler = Z?.kind === 'crawler'
  const skinHex = spec.skin || '#d39d76'
  const rg = H.D.reg
  const P = H.P
  const nv = H.nv
  const rag = (amp, f = 3, o = 0) => (Z ? (th) => Math.abs((vn3(Math.cos(th) * f + o + sd, Math.sin(th) * f, sd * 0.37) - 0.35) * amp) : () => 0)

  // every vertex: which part it is on and the angle round it
  const TH = new Float32Array(nv)
  const LX = new Float32Array(nv)
  const LZ = new Float32Array(nv)
  const cN = { x: 0, z: -0.022 }
  const tq = {}
  for (let i = 0; i < nv; i++) {
    const x = P[i * 3], y = P[i * 3 + 1], z = P[i * 3 + 2]
    const part = rg.arm[i] > 0.5 ? (x > 0 ? armL : armR) : rg.leg[i] > 0.5 ? (x > 0 ? legL : legR) : torso
    const q = part === torso && y > 1.4 ? cN : part.at(y, tq)
    TH[i] = Math.atan2(z - q.z, x - q.x)
    LX[i] = (x - q.x) * part.mir
    LZ[i] = Math.sin(TH[i])
  }
  const field = (fn) => {
    const f = new Float32Array(nv)
    for (let i = 0; i < nv; i++) f[i] = fn(i, P[i * 3], P[i * 3 + 1], P[i * 3 + 2], TH[i])
    return f
  }
  // Garments from the skin outwards.
  const GA = []
  // Where this body is torn open (tools/blender/people/gore.py), and the
  // clothes over it with it. Two numbers per part for the body's materials.
  const hash = (k) => (Math.imul(sd * 2654435761 + k * 40503, 1597334677) >>> 8) % 1000 / 1000
  let wounds = 0
  if (Z) for (let k = 0; k < 8; k++) if (hash(k + 1) < [0.34, 0.24, 0.32, 0.26, 0.24, 0.24, 0.34, 0.24][k]) wounds |= 1 << k
  if (Z && !(wounds & 7)) wounds |= 1 << (sd % 3)
  const torso_ = ['coat', 'gown', 'turnout'].includes(top.kind)
  const tear = (x, y, z) => {
    let f = 1
    for (let k = 3; k < 8; k++) if (wounds & (1 << k) && !(torso_ && k < 6)) {
      const w = WOUNDS[k]
      const d = Math.hypot((x - w[0]) / w[3], (y - w[1]) / w[4], (z - w[2]) / w[5]) - 0.92 + (vn3(x * 40 + sd, y * 40, z * 40) - 0.5) * 0.9
      f = Math.min(f, d * w[3])
    }
    return f
  }
  const clothBits = (heavy, blood, mud, k) => [(heavy ? 1 : 0) + 2 * Math.round(clamp01(blood) * 15) + 32 * Math.round(clamp01(mud) * 15) + 512 * (Math.floor(hash(k) * 3) % 3), 0]
  const bloody = Z ? 0.28 + hash(20) * 0.5 : 0
  const muddy = Z ? 0.45 + hash(21) * 0.35 : 0.12 + hash(21) * 0.22

  // ---- legwear
  const lk = legs.kind
  const tucked = shoes.kind === 'boots' && ['cargo', 'coveralls'].includes(lk)
  const POFF = { jeans: 0.006, cargo: 0.009, slacks: 0.006, scrubs: 0.01, overalls: 0.009, coveralls: 0.01, track: 0.009, shorts: 0.009, bare: 0.002 }[lk] ?? 0.007
  const pMat = lk === 'jeans' ? 'denim' : legs.camo ? 'camo' : 'cloth'
  const pCol = fabric(legs.color || '#334455', { denim: lk === 'jeans', stripe: legs.stripe, blood: Z ? 0.55 : 0, dirt: Z ? 0.6 : 0.28, grease: has('grease'), seed: sd + 1 })
  const waistTop = lk === 'overalls' || lk === 'coveralls' ? 1.06 : 1.04
  const legStop = crawler ? 0.66 : -1
  let legwear = null
  if (lk === 'bare') {
    const bc = fabric('#d6d0c2', { dirt: 0.6, blood: Z ? 0.4 : 0, seed: sd })
    legwear = { mat: 'cloth', body: clothBits(0, bloody * 0.7, muddy, 22), col: bc, f: field((i, x, y) => (rg.arm[i] > 0.3 ? -1 : Math.min(0.985 - y, y - 0.87 + Math.abs(x) * 0.35))), off: () => 0.0025, hem: { t: 0.002, h: 0.012 }, relax: 4 }
  } else {
    const overBoots = shoes.kind === 'boots' && !tucked
    const hemY = lk === 'shorts' ? 0.56 : tucked ? 0.16 : overBoots ? 0.085 : 0.05
    const r1 = rag(0.14)
    const bag = { cargo: 0.007, scrubs: 0.012, track: 0.005, coveralls: 0.006, overalls: 0.005, jeans: 0.002 }[lk] ?? 0.002
    const brk = lk === 'shorts' || tucked ? 0 : overBoots ? 0.022 : 0.015
    const holes = Z && rnd() < 0.5
    legwear = {
      mat: pMat,
      body: clothBits(lk === 'jeans' || lk === 'cargo' || lk === 'overalls' || lk === 'coveralls', bloody * 0.8, muddy + 0.08, 22),
      col: pCol,
      f: field((i, x, y, z, th) => {
        if (rg.arm[i] > 0.3) return -1
        let f = Math.min(waistTop - y, y - Math.max(legStop, hemY + (rg.leg[i] > 0.5 ? r1(th) + (lk === 'shorts' || tucked ? 0 : 0.014 * Math.max(0, LZ[i])) : 0)))
        if (holes && y < 0.75) f = Math.min(f, 0.05 - 0.4 * smooth(0.62, 0.74, vn3(x * 16 + sd, y * 14, z * 16)))
        return wounds ? Math.min(f, tear(x, y, z)) : f
      }),
      off: (i) => {
        const y = P[i * 3 + 1]
        let o = POFF + bag * smooth(0.95, 0.65, y) * smooth(0.18, 0.42, y)
        // the leg hangs straight from the knee instead of hugging the calf
        if (rg.leg[i] > 0.4 && lk !== 'shorts') {
          const part = P[i * 3] > 0 ? legL : legR
          const q = part.at(y, tq)
          const r = Math.hypot(P[i * 3] - q.x, P[i * 3 + 2] - q.z)
          const [ra, rk] = { jeans: [0.066, 0.071], slacks: [0.066, 0.071], cargo: [0.07, 0.079], scrubs: [0.082, 0.085], overalls: [0.071, 0.078], coveralls: [0.071, 0.078], track: [0.06, 0.074] }[lk] || [0.066, 0.071]
          const want = (rk + (ra - rk) * smooth(0.55, 0.1, y)) * (0.8 + 0.2 * A.B) * (1 - smooth(0.56, 0.8, y) * 0.35)
          o = Math.max(o, want - r)
        }
        if (lk === 'shorts' && rg.leg[i] > 0.4) o += 0.014 * (1 - smooth(hemY, hemY + 0.25, y))
        o += brk * (0.5 + 0.6 * smooth(0, 0.7, LZ[i])) * (1 - smooth(hemY + 0.02, hemY + 0.14, y))
        if (tucked) o += 0.009 * (1 - smooth(hemY, hemY + 0.07, y))
        return o
      },
      fold: (i) => {
        // the big folds of simulated trousers (the small ones are in the material)
        let o = folds(i, legwear.body[0] & 1) * (0.35 + 0.65 * smooth(1.0, 0.9, P[i * 3 + 1])) * (lk === 'shorts' ? 0.6 : lk === 'jeans' ? 0.85 : 1)
        if (lk === 'slacks') o += 0.002 * Math.exp(-((LX[i] / 0.008) ** 2)) * smooth(0.3, 0.9, Math.abs(LZ[i])) * rg.leg[i] // pressed crease
        return o
      },
      hem: { t: 0.0028, h: 0.016 },
      relax: 9,
    }
  }

  // ---- top
  const tk = top.kind
  const S = { ...(TOPS[tk] || TOPS.tee) }
  if (lk === 'overalls' && ['tee', 'flannel', 'polo'].includes(tk)) Object.assign(S, { tuck: true, hem: 0.995, loose: 0.002 })
  if (tk === 'coat' && !top.open) S.open = 0
  const torn = Z && rnd() < 0.35 && !['coat', 'gown', 'chef', 'turnout'].includes(tk)
  let sleeves = top.sleeves || 'short'
  if (Z && sleeves === 'long' && rnd() < 0.4) sleeves = 'torn'
  if (tk === 'gown') sleeves = 'cap'
  if (tk === 'tank') sleeves = 'none'
  const tCol = fabric(top.color || '#777777', { blood: Z ? 0.65 : 0, dirt: Z ? 0.5 : 0.12, grease: has('grease'), seed: sd + 2 })
  const tMat = top.check ? 'plaid' : top.camo ? 'camo' : 'cloth'
  const neckY = neckline(S)
  const openA = S.open || 0
  const hemRag = rag(0.12, 4, 1)
  const rolled = top.rolled && sleeves === 'long' && !Z
  const sy0 = sleeves === 'none' ? 9 : sleeves === 'short' ? 1.29 : sleeves === 'cap' ? 1.36 : sleeves === 'torn' ? 1.12 : rolled ? 1.1 : 0.915
  const sleeveRag = rag(0.14, 3, 4)
  const topField = (hem, slv, nk, extra) => field((i, x, y, z, th) => {
    const wa = rg.arm[i]
    if (rg.head[i] > 0.5) return -1
    let f = wa > 0.9 ? 1 : Math.min(y - hem - (rg.leg[i] > 0.5 ? 0 : hemRag(th)), Math.max((nk(th) - y) * 0.85, (Math.abs(x) - 0.079) * 0.8))
    if (y < 1.36) f = wa > 0.9 ? 1 : Math.min(f, y - hem)
    const fa = y - slv - (Z ? sleeveRag(th) : 0)
    f = f * (1 - smooth(0.35, 0.65, wa)) + fa * smooth(0.35, 0.65, wa)
    return extra ? Math.min(f, extra(i, x, y, z)) : f
  })
  // openings a tailor would draw: round the shoulder, and round the neck
  const armhole = (x, y, rx, ry) => (Math.hypot((Math.abs(x) - 0.182) / rx, (y - 1.375) / ry) - 1) * rx
  const scoop = (x, y, rx, ry) => (y > 1.47 ? Math.abs(x) - rx : (Math.hypot(x / rx, (y - 1.47) / ry) - 1) * rx)
  const frontGap = (half) => (i, x, y, z) => (z > -0.02 && rg.arm[i] < 0.5 ? Math.abs(x) - half(y) : 1)
  // inner shirt shows inside open jackets, coats and cardigans
  if (S.inner) {
    const ic = fabric(top.inner || '#d8d4ca', { blood: Z ? 0.5 : 0, dirt: 0.1, seed: sd + 5 })
    const nk = (th) => neckBase(af(th)) - (top.collar ? -0.004 : 0.006)
    GA.push({ mat: 'cloth', body: clothBits(0, bloody, muddy * 0.5, 23), col: ic, f: topField(0.985, 1.3, nk), off: () => 0.004, hem: { t: 0.002, h: 0.012 }, relax: 8, inner: true })
    S.innerCol = ic
  }
  const rTop = (th) => torso.radius(1.29, th)
  const rBot = (th) => torso.radius(0.96, th)
  const topG = tk === 'bare' ? null : {
    mat: openA ? (tMat === 'cloth' ? 'clothDS' : tMat) : tMat,
    body: clothBits(S.off > 0.011 || tk === 'coat', bloody, muddy, 24),
    col: rolled
      ? (x) => {
        tCol(x)
        if (x.part.limb && x.y < sy0 + 0.045) x.c.multiplyScalar(0.86)
      }
      : tCol,
    off: (i) => {
      const y = P[i * 3 + 1]
      const wa = rg.arm[i]
      let o = S.off * (1 - wa * 0.15) + (S.loose || 0.002) * (1 - smooth(S.hem, S.hem + 0.16, y)) * (1 - wa)
      if (wa < 0.6 && y < 1.32) {
        // hangs from the chest to the hips rather than following the waist
        const th = TH[i]
        const q = torso.at(y, tq)
        const r = Math.hypot(P[i * 3] - q.x, P[i * 3 + 2] - q.z)
        const k = smooth(1.3, 1.0, y)
        const drop = (rTop(th) * (1 - k) + rBot(th) * k) * (S.tuck ? 0.965 - 0.05 * smooth(1.2, 1.06, y) : 0.985)
        o = Math.max(o, Math.min(0.05, drop - r) * (1 - smooth(1.27, 1.32, y)) * (1 - smooth(0.3, 0.6, wa)))
      } else if (wa > 0.6 && y < 1.36) {
        const part = P[i * 3] > 0 ? armL : armR
        const q = part.at(y, tq)
        const r = Math.hypot(P[i * 3] - q.x, P[i * 3 + 2] - q.z)
        const want = (sleeves === 'long' && !rolled ? 0.052 - 0.01 * smooth(1.15, 0.95, y) : 0.055) * (0.75 + 0.25 * A.B)
        o = Math.max(o, want + S.off * 0.4 - r)
      }
      if (S.band) o += 0.003 * (1 - smooth(S.hem + S.band - 0.004, S.hem + S.band + 0.004, y)) * (1 - wa)
      if (wa > 0.5) {
        if (sleeves === 'short' || sleeves === 'cap') o += 0.006 * (1 - smooth(sy0, sy0 + 0.09, y))
        if (rolled) o += 0.007 * (1 - smooth(sy0 + 0.035, sy0 + 0.05, y))
        if (sleeves === 'long' && !rolled) o += 0.004 * Math.exp(-(((y - 0.985) / 0.035) ** 2)) - (S.cuffs ? 0.003 * (1 - smooth(0.93, 0.965, y)) : 0)
      }
      if (S.tuck && y < 1.09) o = Math.min(o, 0.004 + (y - 1.03) * 0.15)
      return Math.max(0.0025, o)
    },
    fold: (i) => {
      const y = P[i * 3 + 1]
      const wa = rg.arm[i]
      let o = folds(i, topG.body[0] & 1) * (S.tuck ? 0.55 + 0.45 * wa : 1)
      // a sleeve's head lies on the shoulder
      o = Math.min(o, 0.012 - 0.0125 * smooth(1.3, 1.4, y))
      if (S.tuck) o += 0.0035 * (1 - wa) * Math.sin(y * 60 + vn3(P[i * 3] * 7 + sd, y * 4, P[i * 3 + 2] * 7) * 12) * Math.exp(-(((y - 1.075) / 0.035) ** 2))
      return o
    },
    hem: { t: S.band ? 0.0015 : 0.0022, h: 0.014 },
    relax: 8,
    neck: { min: S.neck === 'lapel' || S.neck === 'v' ? 1.3 : 1.42 },
  }
  if (topG) {
    const holes = Z && rnd() < 0.45
    const holeF = (x, y, z) => 0.05 - 0.4 * smooth(0.62, 0.74, vn3(x * 14 + sd * 1.7, y * 12, z * 14))
    if (tk === 'tank') {
      topG.f = field((i, x, y, z) => {
        const f = Math.min(y - S.hem - hemRag(TH[i]), armhole(x, y, 0.074, 0.104), scoop(x, y, 0.066, z > -0.025 ? 0.115 : 0.07))
        return rg.head[i] > 0.4 ? -1 : f - smooth(0.4, 0.8, rg.arm[i]) * 0.3
      })
    } else {
      const open = openA ? frontGap((y) => Math.tan(openA) * 0.118 + (S.skirt ? 0 : 0.012 + 0.03 * smooth(1.2, 1.0, y))) : S.backOpen ? (i, x, y, z) => (z < 0 && rg.arm[i] < 0.5 && y < 1.44 ? Math.abs(x) - 0.004 - (1.44 - y) * 0.12 : 1) : null
      topG.f = topField(torn ? 1.15 : S.skirt ? 1.0 : S.hem, sy0, neckY, (i, x, y, z) => Math.min(open ? open(i, x, y, z) : 1, holes ? holeF(x, y, z) : 1, wounds ? tear(x, y, z) : 1))
    }
  }
  // tucked shirts go under the waistband, the rest hang over it
  if (S.tuck && topG) GA.push(topG, legwear)
  else {
    GA.push(legwear)
    if (topG) GA.push(topG)
  }
  if (lk === 'overalls' && !Z) {
    GA.push({
      mat: 'cloth',
      col: fabric(c.legs?.color || O.legs?.color || '#3e5a7a', { seed: sd + 9, dirt: 0.2 }),
      body: clothBits(0, 0, muddy, 30),
      f: field((i, x, y, z) => {
        const a = Math.abs(x)
        const front = z > -0.025
        const bib = Math.min((front ? 1.345 : 1.2) - y, 0.128 - 0.04 * smooth(1.02, 1.3, y) - a)
        const at = front ? 0.078 + 0.012 * smooth(1.32, 1.42, y) : 0.058 + 0.032 * smooth(1.2, 1.42, y)
        return rg.head[i] > 0.4 || rg.arm[i] > 0.6 ? -1 : Math.min(y - 0.985, Math.max(bib, (front ? 0.023 : 0.028) - Math.abs(a - at)))
      }),
      off: () => 0.009,
      gap: 0.004,
      hem: { t: 0.0025, h: 0.01 },
      relax: 10,
    })
  }
  // ---- vests and waistcoats, over the shirt
  const vk = (O.extras || []).find((e) => VESTS[e])
  if (vk) {
    const v = VESTS[vk]
    GA.push({
      mat: 'cloth',
      col: fabric(v.col, { dirt: v.dirt, seed: sd + 11 }),
      body: clothBits(0, bloody * 0.6, muddy * 0.6, 29),
      f: field((i, x, y, z) => {
        if (rg.head[i] > 0.4) return -1
        const open = z > 0 ? Math.abs(x) - v.gap * (y > v.v ? 1 + (y - v.v) * v.flare : 1) : 1
        return Math.min(y - 0.975, armhole(x, y, 0.066, 0.115), scoop(x, y, 0.072, z > -0.025 ? 0.075 : 0.045), open) - smooth(0.4, 0.8, rg.arm[i]) * 0.3
      }),
      off: () => v.off,
      gap: 0.005,
      hem: { t: 0.003, h: 0.012 },
      relax: 12,
    })
  }
  // ---- worn armour that is really a coat
  const ak = spec.armor || O.armor
  if (ak === 'jacket' || ak === 'padded') {
    const quiltC = fabric('#3e4a5a', { dirt: 0.12, seed: sd + 23 })
    const pad = ak === 'padded'
    GA.push({
      mat: pad ? 'cloth' : 'leather',
      col: pad
        ? (x) => {
          quiltC(x)
          const q = (((x.y - 0.9) / 0.055) % 1 + 1) % 1
          x.c.multiplyScalar(q > 0.82 ? 0.7 : 0.94 + 0.1 * Math.sin(q * Math.PI))
        }
        : fabric('#3a2a1e', { dirt: 0.15 }),
      body: clothBits(1, bloody * 0.8, muddy, 25),
      f: topField(0.94, 0.925, (th) => neckBase(af(th)) + 0.01 - 0.05 * Math.max(0, 1 - af(th) / 0.45)),
      off: () => (pad ? 0.03 : 0.016),
      gap: pad ? 0.014 : 0.006,
      fold: pad ? (i) => 0.006 * Math.sin((((P[i * 3 + 1] - 0.9) / 0.055) % 1) * Math.PI) - 0.002 : (i) => 0.003 * Math.sin(P[i * 3 + 1] * 100 + vn3(P[i * 3] * 8, P[i * 3 + 1] * 4, P[i * 3 + 2] * 8) * 9) * rg.arm[i] * Math.exp(-(((P[i * 3 + 1] - 1.15) / 0.07) ** 2)),
      hem: { t: 0.004, h: 0.03 },
      relax: 8,
    })
  }
  // ---- gloves
  if (has('gloves')) GA.push({ mat: 'leather', col: '#3a2e24', f: field((i, x, y) => (rg.arm[i] > 0.5 ? 0.925 - y : -1)), off: () => 0.0022, hem: { t: 0.003, h: 0.02 }, relax: 1 })

  // ---- the body itself, then each layer outwards, leaving out what the
  // layers above it hide
  const cover = (from) => {
    const c = new Float32Array(nv).fill(-1)
    for (let k = from; k < GA.length; k++) for (let i = 0; i < nv; i++) if (GA[k].f[i] > c[i]) c[i] = GA[k].f[i]
    return c
  }
  const skCol = skinFn(skinHex, Z, sd, { tattoo: has('tattoos') })
  const fcCol = faceFn(skinHex, spec, A, sd)
  const shoeTop = shoes.kind === 'bare' ? -1 : shoes.kind === 'boots' ? 0.15 : 0.06
  const hid = field((i, x, y) => (crawler && rg.leg[i] > 0.3 ? y - 0.62 : rg.leg[i] > 0.5 ? y - shoeTop : 1))
  const stubble = !spec.female && !crawler ? { beard: 13, goatee: 8, mustache: 6, stubble: 9 }[spec.face?.beard] ?? (spec.face?.beard ? 13 : (spec.seed || 0) % 3 === 0 ? 5 : 1.5) : 0
  const hc = C(spec.hair?.color || '#2a2018')
  const q5 = (v, n) => Math.min(n, Math.round(Math.sqrt(v * 0.62) * n))
  // Torn cloth hangs off the body, so a hole shows more of the skin than lies
  // right under it: keep a few corners' more all round.
  const under = cover(0)
  if (Z) for (let it = 0; it < 4; it++) {
    const { ids, off, lst } = H.L, was = under.slice()
    for (let j = 0; j < ids.length; j++) for (let e = off[j]; e < off[j + 1]; e++) if (was[lst[e]] < under[ids[j]]) under[ids[j]] = was[lst[e]]
    for (let i = 0; i < nv; i++) under[i] = under[H.D.get.rep[i]]
  }
  cut(sink, H, { skin: true, mat: 'skin', body: [wounds + (Z ? 256 : 0) + 512 * Math.round(stubble), q5(hc.r, 31) * 2048 + q5(hc.g, 63) * 32 + q5(hc.b, 31)], col: (x) => (rg.head[x.i] + rg.neck[x.i] > 0.5 ? fcCol(x) : skCol(x)), f: hid, cov: under })
  GA.forEach((g, k) => cut(sink, H, { ...g, ragged: Z, cov: cover(k + 1) }))
  teeth(sink, H, { color: Z ? '#94814f' : '#cfc8b8', back: Z ? 0.004 : 0.0015 })
  remeasure(A)
  if (crawler) {
    for (const p of [legL, legR]) lay(sink, p, { mat: 'gloss', col: '#4a0e0a', y0: 0.615, y1: 0.66, off: -0.001, capLo: true, cols: 14, dy: 0.01, shell: false }, res)
  }
  const skirt = S.skirt ? skirtPart(A, tk === 'gown' ? 0.6 : 1) : null
  if (skirt) {
    const sheet = openA ? { th0: PI / 2 + openA, th1: PI / 2 - openA + TAU } : S.backOpen ? { th0: -PI / 2 + S.backOpen, th1: -PI / 2 - S.backOpen + TAU } : {}
    lay(sink, skirt, {
      mat: openA || S.backOpen ? 'clothDS' : tMat,
      col: tCol,
      y0: (th) => S.hem + hemRag(th) + (tk === 'coat' ? 0.01 * Math.sin(th * 3) : 0),
      y1: 1.19,
      ...sheet,
      // gathers opening out towards the hem
      off: (y, th) => 0.004 + (0.004 + 0.016 * smooth(1.05, 0.6, y)) * smooth(1.13, 1.0, y) * (0.5 + 0.5 * Math.sin(th * 7 + 1 + Math.sin(th * 3))) - 0.0035 * smooth(1.13, 1.19, y),
      hemLo: { t: 0.003, h: 0.014 },
      wfn: skirtW,
      cols: 44,
      dy: 0.022,
    }, res)
  }

  // ---- details on the clothes
  const ctx = { b, sink, A, spec, rnd, res, Z, sd, has, top, legs, S, tCol, pCol, POFF, waistTop, skirt, neckY, sleeves, torn, tMat, pMat }
  collars(ctx)
  closures(ctx)
  pantsDetail(ctx)

  // ---- head and face
  face(ctx)
  hairDo(ctx)
  beardDo(ctx)
  if (O.hat) hat(ctx, O.hat)
  if (!crawler) for (const side of ['L', 'R']) footwear(ctx, side)

  // ---- kit
  for (const e of extras) extra(ctx, e)
  if (ak) armor(ctx, ak)
  if (spec.armorMods?.length) armorMods(ctx, spec.armorMods)
  if (spec.gear) gearLook(ctx, spec.gear)
  if (spec.pack) backpack(ctx, spec.pack === 'large')
  // what grew on it (models/boss.js)
  spec.finish?.(ctx)
  flushSink(sink, b)
  return { eyes: H.eyes }
}

// sample a colour function at the front of a part (for trims and patches)
function colAt(fn, part, y, lz = 1) {
  const q = { c: new THREE.Color(), x: 0, yy: y, z: 0.1 * lz, th: PI / 2, lx: 0.02, lz, y, part, edge: 1 }
  fn(q)
  return q.c
}
// Place a rigid piece on a part's outer surface with local +z along the
// surface normal (local x across, local y up the surface).
export function onSurf(b, part, y, lx, side, extra, fn) {
  const s = part.surf(y, lx, side, extra)
  const [nx, ny, nz] = s.n
  b.at({ x: s.p[0], y: s.p[1], z: s.p[2], rx: -Math.asin(Math.max(-1, Math.min(1, ny))), ry: Math.atan2(nx, nz), order: 'YXZ' }, fn)
  return s
}
// a surface point (array) carrying its outward normal as .n
export const sp = (part, y, lx, side, extra = 0) => {
  const s = part.surf(y, lx, side, extra)
  const p = s.p
  p.n = s.n
  return p
}
// a point on top of the shoulder line, between the front and back surfaces
function topPt(part, y, lx, lift = 0) {
  // walk up at this distance from the middle until the shoulder ends
  let hi = 1.53
  const q = {}
  while (hi > 1.3 && part.at(hi, q).w < Math.abs(lx) + 0.004) hi -= 0.004
  const f = sp(part, hi, lx, 1)
  const k = sp(part, hi, lx, -1)
  const p = [lx, hi + 0.004 + lift, (f[2] + k[2]) / 2]
  p.n = nrm3([Math.sign(lx) * 0.35, 1, 0])
  return p
}
const sub3 = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]]
const crs3 = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
const nrm3 = (a) => {
  const l = Math.hypot(a[0], a[1], a[2])
  if (l < 1e-9) return [0, 0, 1]
  return [a[0] / l, a[1] / l, a[2] / l]
}
// Points along the body between [y, sideways, side] stops, or [lx] for the
// top of the shoulder, so straps lie on the cloth all the way.
function along(T, stops, extra = 0.003) {
  const out = []
  stops.forEach((q, i) => {
    if (q.length === 1) return out.push(topPt(T, 1.47, q[0], extra))
    const p = stops[i - 1]
    if (p && p.length === 3 && p[2] === q[2]) {
      const n = Math.max(1, Math.round(Math.hypot(q[0] - p[0], q[1] - p[1]) / 0.035))
      for (let k = 1; k < n; k++) out.push(sp(T, p[0] + ((q[0] - p[0]) * k) / n, p[1] + ((q[1] - p[1]) * k) / n, q[2], extra))
    }
    out.push(sp(T, q[0], q[1], q[2], extra))
  })
  return out
}
// A flat strap lying on the body through surface points: its width runs
// across the surface, its thickness along the surface normal.
function strap(b, pts, w, t, o) {
  const N = pts.length
  if (N < 2) return
  const fr = pts.map((p, i) => {
    const d = nrm3(sub3(pts[Math.min(N - 1, i + 1)], pts[Math.max(0, i - 1)]))
    const n0 = p.n || nrm3([p[0], 0, p[2]])
    const sd = nrm3(crs3(d, n0))
    const n = nrm3(crs3(sd, d))
    return { p, sd, n }
  })
  const pos = []
  const nor = []
  const uv = []
  const idx = []
  // four faces: top, bottom and the two edges
  const faces = [[1, 1, 0], [-1, -1, 0], [1, 0, 1], [-1, 0, -1]]
  let len = 0
  for (const [k, cn, cs] of faces) {
    const base = pos.length / 3
    len = 0
    for (let i = 0; i < N; i++) {
      const { p, sd, n } = fr[i]
      if (i) len += Math.hypot(...sub3(p, fr[i - 1].p))
      const fn = cn ? n.map((v) => v * cn) : sd.map((v) => v * cs)
      for (const e of [-1, 1]) {
        // corners: across (e) and through (k) the strap
        const ax = cn ? e : k
        const tz = cn ? k : e
        pos.push(p[0] + sd[0] * ax * w * 0.5 + n[0] * tz * t * 0.5, p[1] + sd[1] * ax * w * 0.5 + n[1] * tz * t * 0.5, p[2] + sd[2] * ax * w * 0.5 + n[2] * tz * t * 0.5)
        nor.push(fn[0], fn[1], fn[2])
        uv.push(e * w, len)
      }
      if (i) {
        const a = base + (i - 1) * 2
        const q = [a, a + 1, a + 3, a, a + 3, a + 2]
        // face winding along the facing normal
        const A = pos.slice(q[0] * 3, q[0] * 3 + 3)
        const B = pos.slice(q[1] * 3, q[1] * 3 + 3)
        const Cc = pos.slice(q[2] * 3, q[2] * 3 + 3)
        const f = crs3(sub3(B, A), sub3(Cc, A))
        if (f[0] * fn[0] + f[1] * fn[1] + f[2] * fn[2] < 0) idx.push(q[0], q[2], q[1], q[3], q[5], q[4])
        else idx.push(...q)
      }
    }
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
  g.setIndex(idx)
  b.add(g, o)
}

// ---------------------------------------------------------------- collars
// A strip of cloth grown from the garment's own neck edge. prof(a) gives, for
// an angle a from the front, rows of [out from the neck, up].
function collarStrip(c, gap, prof, o = {}) {
  const { A, sink } = c
  const ring = A.H.neck
  if (!ring) return
  const n = 72
  // fill and calm the ring
  const R = []
  for (let j = 0; j < n; j++) {
    if (ring[j]) { R.push(ring[j].slice()); continue }
    let a = 1, d = 1
    while (a < n && !ring[(j - a + n) % n]) a++
    while (d < n && !ring[(j + d) % n]) d++
    if (a >= n) return
    const p = ring[(j - a + n) % n], q = ring[(j + d) % n]
    R.push([0, 1, 2].map((k) => (p[k] * d + q[k] * a) / (a + d)))
  }
  for (let it = 0; it < 3; it++) {
    const s = R.map((p) => p.slice())
    for (let j = 0; j < n; j++) for (let k = 0; k < 3; k++) R[j][k] = s[j][k] * 0.5 + (s[(j + 1) % n][k] + s[(j + n - 1) % n][k]) * 0.25
  }
  const cols = []
  const step = c.Z ? 2 : 1
  const front = n / 4
  for (let i = 0; i <= n; i += step) {
    const j = (front + i) % n
    const a = Math.min(i, n - i) * (TAU / n)
    if (a < gap - 1e-6) continue
    const p = R[j]
    const dx = p[0], dz = p[2] + 0.022
    const l = Math.hypot(dx, dz) || 1
    cols.push(prof(a, i <= n / 2 ? 1 : -1).map(([out, up]) => [p[0] + (dx / l) * out, p[1] + up, p[2] + (dz / l) * out, j]))
  }
  const rows = cols[0].length
  const K = sink.get(o.mat || 'clothDS')
  const base = K.p.length / 3
  const ts = 0.32
  const at = (i, r) => cols[Math.max(0, Math.min(cols.length - 1, i))][Math.max(0, Math.min(rows - 1, r))]
  const q = { c: new THREE.Color(), part: A.torso, edge: 1, i: 0 }
  for (let i = 0; i < cols.length; i++) for (let r = 0; r < rows; r++) {
    const p = at(i, r)
    let nn = nrm3(crs3(sub3(at(i + 1, r), at(i - 1, r)), sub3(at(i, r + 1), at(i, r - 1))))
    if (o.flip) nn = nn.map((v) => -v)
    K.p.push3(p[0], p[1], p[2])
    K.n.push3(nn[0], nn[1], nn[2])
    K.uv.push((i * step * 0.0085) / ts, (r * 0.014) / ts)
    q.x = p[0]
    q.y = q.yy = p[1]
    q.z = p[2]
    q.th = Math.atan2(p[2], p[0])
    q.lx = p[0]
    q.lz = Math.sin(q.th)
    c.tCol(q)
    const k = (o.shade || 1) * (r === 0 ? 0.75 : 1)
    K.c.push3(q.c.r * k, q.c.g * k, q.c.b * k)
    const w = smooth(1.5, 1.545, p[1]) * 0.7
    K.si.push(3, 4, 0, 0)
    K.sw.push(1 - w, w, 0, 0)
    if (i && r) {
      const v = base + i * rows + r
      const [a0, a1, b0, b1] = [v - rows - 1, v - rows, v - 1, v]
      if (o.flip) (K.idx.push3(a0, b1, b0), K.idx.push3(a0, a1, b1))
      else (K.idx.push3(a0, b0, b1), K.idx.push3(a0, b1, a1))
    }
  }
}
// A sheet of cloth from a grid of points (rows of [x, y, z]), lit on both
// sides; shut joins the last column to the first.
const chestW = (p) => {
  const w = smooth(1.49, 1.55, p[1]) * 0.75
  return p[1] < 1.2 ? [2, 3, 0, 1 - smooth(1.02, 1.2, p[1]), smooth(1.02, 1.2, p[1]), 0] : [3, 4, 0, 1 - w, w, 0]
}
function sheet(sink, g, o) {
  const K = sink.get(o.mat || 'clothDS')
  const base = K.p.length / 3
  const M = g.length, N = g[0].length
  const ts = o.ts || 0.32
  const at = (i, j) => g[Math.max(0, Math.min(M - 1, i))][o.shut ? (j + N) % N : Math.max(0, Math.min(N - 1, j))]
  const col = o.col
  const len = new Float32Array(N)
  for (let i = 0; i < M; i++) {
    let across = 0
    for (let j = 0; j <= (o.shut ? N : N - 1); j++) {
      const p = at(i, j)
      const n = nrm3(crs3(sub3(at(i + 1, j), at(i - 1, j)), sub3(at(i, j + 1), at(i, j - 1))))
      if (j) across += Math.hypot(...sub3(p, at(i, j - 1)))
      if (i) len[j % N] += Math.hypot(...sub3(p, at(i - 1, j))) / (j === N ? 1e9 : 1)
      const k = (o.shade ? o.shade(i / (M - 1), j / N, n) : 1)
      const w = (o.weights || chestW)(p)
      K.p.push3(p[0], p[1], p[2])
      K.n.push3(n[0], n[1], n[2])
      K.uv.push(across / ts, len[j % N] / ts)
      K.c.push3(col.r * k, col.g * k, col.b * k)
      K.si.push(w[0], w[1], w[2], 0)
      K.sw.push(w[3], w[4], w[5], 0)
      const W = o.shut ? N + 1 : N
      if (i && j) {
        const v = base + i * W + j
        K.idx.push3(v - W - 1, v, v - W)
        K.idx.push3(v - W - 1, v - 1, v)
      }
    }
  }
}
// The front edge of an open coat folded back on itself: narrow at the
// button, widest at the notch below the collar.
function lapels(c, openA, skirt) {
  const { A, sink, tCol, sd } = c
  const T = A.torso
  const col = colAt(tCol, T, 1.3).clone().multiplyScalar(0.94)
  const half = (y) => Math.tan(openA) * 0.118 + (skirt ? 0 : 0.012 + 0.03 * smooth(1.2, 1.0, y))
  const y1 = 1.462, y0 = skirt ? 1.2 : 1.17
  // the coat's own surface: the outermost cloth near a place on the chest
  const { O, P, nv, D } = A.H
  const near = []
  for (let i = 0; i < nv; i++) if (D.reg.arm[i] < 0.4 && P[i * 3 + 2] > 0 && P[i * 3 + 1] > 1.08 && P[i * 3 + 1] < 1.5 && Math.abs(P[i * 3]) < 0.17) near.push([O[i * 3], O[i * 3 + 1], O[i * 3 + 2]])
  const front = (x, y, up) => {
    let zs = 0, ws = 0, top = -1
    for (const q of near) {
      const d = (q[0] - x) ** 2 + (q[1] - y) ** 2
      if (d > 0.0025) continue
      const w = 1 / (d + 6e-5) ** 1.5
      zs += w * q[2]
      ws += w
      if (d < 0.0006) top = Math.max(top, q[2])
    }
    const z = ws ? zs / ws : 0.1
    return [x, y, Math.max(z, top - 0.003) + up]
  }
  for (const sx of [1, -1]) {
    const g = []
    for (let i = 0; i <= 14; i++) {
      const t = i / 14
      const y = y1 + (y0 - y1) * t
      // the notch: the collar's leaf above, the lapel's point below
      const w = t < 0.2 ? 0.042 - 0.05 * t : t < 0.27 ? 0.026 + (t - 0.2) * 0.45 : 0.0585 * Math.pow(1 - (t - 0.27) / 0.73, 0.72)
      const row = []
      for (let j = 0; j <= 5; j++) {
        const u = j / 5
        const lx = sx * (half(y) - 0.002 + w * u)
        // rolls off the edge, lies flat, lifts a little at the tip
        const up = 0.0035 + 0.006 * Math.sin(Math.min(1, u * 1.6) * PI) * (1 - t * 0.4) + 0.003 * u * (1 - t) + 0.0015 * Math.sin(y * 60 + sd + u * 3)
        const p = front(lx, y + 0.016 * u * (t < 0.2 ? -0.4 : 1 - t), up + 0.002)
        row.push(p)
      }
      if (sx < 0) row.reverse()
      g.push(row)
    }
    sheet(sink, g, { col, shade: (t, u) => 0.92 + 0.12 * Math.abs(t - 0.24 < 0 ? 0 : 1) - (Math.abs(t - 0.235) < 0.04 ? 0.25 : 0) })
  }
}
// A long scarf: two soft loops round the neck and an end hanging down.
function scarf(c, color) {
  const { A, sink, sd } = c
  const T = A.torso
  const col = C(color)
  const mk = (y, thick, r0, tilt, ph, seed) => {
    const g = []
    const N = c.Z ? 28 : 44, M = c.Z ? 9 : 14
    // the neck's own size at this height, all the way round
    const { P, nv, D } = A.H
    const near = new Float32Array(N).fill(0.05)
    for (let i = 0; i < nv; i++) {
      const vy = P[i * 3 + 1]
      if (Math.abs(vy - y) > thick || D.reg.arm[i] > 0.3) continue
      const dx = P[i * 3], dz = P[i * 3 + 2] + 0.014
      const r = Math.min(0.1, Math.hypot(dx, dz)), j = Math.round((Math.atan2(dz, dx) / TAU) * N + N)
      for (let e = -1; e <= 1; e++) near[(j + e) % N] = Math.max(near[(j + e) % N], r)
    }
    for (let it = 0; it < 4; it++) {
      const s = near.slice()
      for (let j = 0; j < N; j++) near[j] = Math.max(s[j], (s[(j + 1) % N] + s[(j + N - 1) % N] + s[j]) / 3)
    }
    for (let i = 0; i <= N; i++) {
      const a = (i / N) * TAU
      const row = []
      const cy = y + tilt * Math.sin(a) + 0.006 * Math.sin(a * 2 + ph)
      const n0 = near[i % N] + r0
      for (let j = 0; j < M; j++) {
        const b = (j / M) * TAU
        // folds run round the loop, wandering
        const f = 1 + 0.2 * Math.sin(b * 4 + Math.sin(a * 2 + ph) * 1.6 + seed) + 0.1 * Math.sin(b * 7 - a * 3 + seed * 2)
        const o = Math.cos(b) * thick * 0.62 * f, u = Math.sin(b) * thick * f
        row.push([Math.cos(a) * (n0 + o), cy + u, -0.014 + Math.sin(a) * (n0 + o)])
      }
      g.push(row)
    }
    sheet(sink, g, { mat: 'knit', ts: 0.09, col, shut: true, shade: (t, u, n) => 0.72 + 0.28 * smooth(-0.6, 0.5, n[1]) + 0.08 * Math.sin(u * TAU * 4 + seed) })
  }
  mk(1.487, 0.03, 0.02, -0.016, sd, 1)
  mk(1.526, 0.026, 0.013, -0.012, sd + 2, 4)
  const g = []
  for (let i = 0; i <= 14; i++) {
    const t = i / 14
    const y = 1.475 - t * 0.29
    const row = []
    for (let j = 0; j <= 8; j++) {
      const u = j / 8 - 0.5
      const w = 0.062 + 0.026 * t
      const fold = 0.0075 * Math.cos(u * 15 + Math.sin(t * 3 + sd) * 0.8) * (1 - t * 0.45)
      row.push(sp(T, y - (t === 1 ? 0.004 * ((j % 2) * 2 - 1) : 0), 0.045 + 0.02 * t + u * w, 1, 0.016 + 0.012 * (1 - t) + fold))
    }
    g.push(row)
  }
  sheet(sink, g, { mat: 'knit', ts: 0.09, col, shade: (t, u) => 0.8 + 0.18 * Math.cos((u - 0.5) * 15) + (Math.abs(t - 0.9) < 0.03 ? -0.35 : 0) })
}
function collars(c) {
  const { b, A, S, top, torn } = c
  const T = A.torso
  const tk = top.kind
  if (tk === 'bare' || tk === 'tank') return
  void torn
  if (S.neck === 'collar' || S.neck === 'polo') {
    // a stand round the neck, folded over and down to two points
    const h = S.neck === 'polo' ? 0.024 : 0.03
    collarStrip(c, 0.13, (a) => {
      const pt = smooth(0.75, 0.13, a)
      const lift = h * (0.55 + 0.45 * smooth(0.1, 1.4, a))
      return [[-0.001, -0.004], [-0.003, lift * 0.6], [-0.001, lift], [0.005, lift * 0.92], [0.012 + pt * 0.006, lift * 0.3], [0.018 + pt * 0.016, -0.012 - pt * 0.03]]
    }, { shade: 1.02, flip: true })
  } else if (S.neck === 'mandarin' || S.neck === 'stand') {
    const h = S.neck === 'stand' ? 0.044 : 0.03
    collarStrip(c, 0.08, (a) => {
      const k = h * (0.8 + 0.2 * smooth(0.2, 1.2, a))
      const t = S.neck === 'stand' ? 0.007 : 0.003
      return [[0.002, -0.006], [t, k * 0.35], [t, k * 0.8], [t * 0.4, k], [-0.003, k * 0.9], [-0.004, k * 0.2]]
    }, { shade: 0.98, flip: true })
  } else if (S.neck === 'lapel') {
    // collar behind the neck running into lapels folded back down the front
    collarStrip(c, 0.62, (a) => {
      const f = smooth(1.5, 0.62, a)
      const lift = 0.026 * (1 - f * 0.75)
      return [[-0.001, -0.004], [0, lift * 0.7], [0.003, lift + 0.002], [0.009, lift * 0.85 + 0.001], [0.022, lift * 0.25 - 0.002], [0.036, -0.014 - (1 - f) * 0.008]]
    }, { shade: 0.95, flip: true })
    if (S.open) lapels(c, S.open, S.skirt)
  } else if (S.neck === 'hood') {
    // the hood lying in a roll behind the neck
    collarStrip(c, 0.1, (a) => {
      const k = smooth(0.4, 2.7, a)
      return [[0, -0.006], [0.002, 0.012 + k * 0.03], [0.014 + k * 0.008, 0.02 + k * 0.042], [0.03 + k * 0.03, 0.012 + k * 0.034], [0.036 + k * 0.056, -0.006 + k * 0.004], [0.032 + k * 0.05, -0.022 - k * 0.04], [0.014 + k * 0.03, -0.026 - k * 0.055]]
    }, { shade: 0.95, flip: true })
    b.rigid('chest')
    for (const sx of [1, -1]) {
      const p0 = sp(T, 1.425, sx * 0.036, 1, 0.012)
      const p1 = sp(T, 1.33, sx * 0.034, 1, 0.003)
      b.tube([p0, [(p0[0] + p1[0]) / 2, (p0[1] + p1[1]) / 2, (p0[2] + p1[2]) / 2 + 0.003], p1], 0.0026, { mat: 'plain', color: '#cfcac0', seg: 5 })
      b.cyl(0.004, 0.004, 0.012, { mat: 'plain', color: '#a8a49c', x: p1[0], y: p1[1] - 0.004, z: p1[2] })
    }
  } else {
    // a ribbed band (crew and V necks)
    const v = S.neck === 'v'
    collarStrip(c, v && S.open ? 0.36 : 0, () => [[0.0035, -0.013], [0.0042, -0.006], [0.0032, 0.002], [0.0005, 0.0045], [-0.0025, 0.002], [-0.003, -0.006]], { shade: v ? 0.85 : 0.88, flip: true })
  }
  if (tk === 'gown') {
    // ties at the back of the neck
    b.rigid('chest')
    const p = sp(T, 1.47, 0, -1, 0.004)
    b.box(0.03, 0.012, 0.006, { mat: 'cloth', color: '#a8c0c8', x: p[0], y: p[1], z: p[2] })
    b.box(0.006, 0.05, 0.004, { mat: 'cloth', color: '#a8c0c8', x: p[0] + 0.006, y: p[1] - 0.028, z: p[2] - 0.002, rz: 0.2 })
  }
}

// ---------------------------------------------------------------- closures
function closures(c) {
  const { b, A, S, top, torn, tCol } = c
  const T = A.torso
  if (top.kind === 'bare') return
  const yTop = c.neckY(PI / 2) - 0.012
  // a bib covers the shirt's pockets and all but its top buttons
  const bib = c.legs?.kind === 'overalls'
  const yBot = bib ? 1.35 : (S.skirt ? Math.max(S.hem + 0.06, 0.62) : S.hem + 0.03) + (torn ? 0.2 : 0)
  b.rigid('chest')
  const btn = top.kind === 'coat' || top.kind === 'cardigan' ? { r: 0.0062, c: '#2a2420' } : { r: 0.0042, c: '#bdb6aa' }
  const col = (y) => colAt(tCol, T, y)
  const onFront = (y, lx, fn) => {
    const part = y < 1.12 && c.skirt ? c.skirt : T
    b.rigid(y > 1.25 ? 'chest' : y > 1.02 ? 'spine' : 'hips')
    return onSurf(b, part, y, lx, 1, 0.0015, fn)
  }
  if (S.placket && !S.open) {
    // a placket strip with buttons down the front
    const pts = []
    for (let y = yBot; y <= yTop + 1e-4; y += (yTop - yBot) / 8) pts.push(sp(y < 1.12 && c.skirt ? c.skirt : T, y, 0, 1, 0.0012))
    b.rigid('spine')
    strap(b, pts, 0.026, 0.002, { mat: 'cloth', color: hex(col(1.3).multiplyScalar(0.96)) })
    const n = S.placket
    for (let i = 0; i < n; i++) {
      const y = yTop - 0.012 - i * (S.placket > 3 ? 0.07 : 0.035)
      if (y < yBot) break
      onFront(y, 0, () => b.sphere(btn.r, { mat: 'plastic', color: btn.c, sz: 0.45, ws: 8, hs: 6 }))
    }
  }
  if (S.zip) {
    const pts = []
    for (let y = yBot; y <= yTop + 1e-4; y += (yTop - yBot) / 10) pts.push(sp(T, y, 0, 1, 0.002))
    b.rigid('spine')
    strap(b, pts, 0.007, 0.002, { mat: 'steel', color: '#9a9a96' })
    onFront(yTop - 0.03, 0.006, () => b.box(0.008, 0.022, 0.004, { mat: 'steel', color: '#c8c8c4' }))
  }
  if (S.buttons && !S.open) {
    for (let i = 0; i < 4; i++) {
      const y = c.neckY(PI / 2) - 0.02 - i * 0.085
      if (y < yBot) break
      onFront(y, 0.012, () => b.sphere(btn.r, { mat: 'plastic', color: btn.c, sz: 0.45, ws: 8, hs: 6 }))
    }
  }
  if (S.buttons && S.open) {
    for (let i = 0; i < 4; i++) onFront(1.38 - i * 0.085, -(S.open > 0.12 ? 0.055 : 0.035), () => b.sphere(btn.r, { mat: 'plastic', color: btn.c, sz: 0.45, ws: 8, hs: 6 }))
  }
  if (S.double) {
    // double-breasted chef's jacket
    for (let i = 0; i < 4; i++) for (const sx of [1, -1]) onFront(1.4 - i * 0.075, sx * 0.05, () => b.sphere(0.0055, { mat: 'gloss', color: '#e8e4dc', sz: 0.5, ws: 8, hs: 6 }))
    b.rigid('chest')
    const pts = [1.46, 1.38, 1.3, 1.22, 1.14].map((y) => sp(T, y, 0.03, 1, 0.0015))
    strap(b, pts, 0.004, 0.002, { mat: 'cloth', color: hex(col(1.3).multiplyScalar(0.85)) })
  }
  if (S.closures) {
    // turnout coat: hook-and-dee closures and reflective trim
    for (let i = 0; i < 5; i++) onFront(1.42 - i * 0.12, 0.01, () => b.box(0.03, 0.01, 0.006, { mat: 'steel', color: '#2a2a2a' }))
  }
  if (S.pockets && !bib && !(c.spec.outfit?.extras || []).some((e) => VESTS[e])) {
    for (const sx of S.pockets === 2 ? [1, -1] : [1]) {
      onFront(1.33, sx * 0.072, () => {
        const pc = hex(col(1.33).multiplyScalar(0.94))
        b.box(0.068, 0.075, 0.003, { mat: 'cloth', color: pc, y: -0.008 })
        b.box(0.072, 0.024, 0.005, { mat: 'cloth', color: pc, y: 0.03, z: 0.002 })
        if (top.kind === 'uniform' || top.kind === 'flannel') b.sphere(0.0035, { mat: 'gloss', color: '#d8d0c0', y: 0.026, z: 0.005, sz: 0.5, ws: 6, hs: 5 })
      })
    }
  }
  if (S.epaulettes) {
    b.rigid('chest')
    for (const sx of [1, -1]) {
      const a = topPt(T, 1.484, sx * 0.07, 0.006)
      const e = topPt(T, 1.448, sx * 0.165, 0.008)
      b.beam(a, e, 0.04, 0.005, { mat: 'cloth', color: hex(col(1.3).multiplyScalar(0.9)) })
      b.sphere(0.004, { mat: 'gloss', color: '#d8c890', x: a[0] + (e[0] - a[0]) * 0.2, y: a[1] + 0.003, z: a[2] })
    }
  }
  if (top.kind === 'hoodie') {
    // kangaroo pocket
    onFront(1.09, 0, () => {
      b.box(0.17, 0.085, 0.006, { mat: 'cloth', color: hex(col(1.1).multiplyScalar(0.9)), r: 0.002 })
      for (const sx of [1, -1]) b.box(0.006, 0.08, 0.007, { mat: 'cloth', color: hex(col(1.1).multiplyScalar(0.8)), x: sx * 0.082, rz: sx * 0.35 })
    })
  }
  if (top.kind === 'track' && top.stripe) {
    // stripes down the jacket's shoulders
    b.rigid('chest')
    for (const sx of [1, -1]) {
      const a = topPt(T, 1.47, sx * 0.1, 0.004)
      const e = topPt(T, 1.44, sx * 0.17, 0.004)
      b.beam(a, e, 0.012, 0.004, { mat: 'cloth', color: top.stripe })
    }
  }
}

// ---------------------------------------------------------------- legwear details
function pantsDetail(c) {
  const { b, sink, A, legs, has, top, S, res, POFF, waistTop, pCol } = c
  const T = A.torso
  const lk = legs.kind
  if (lk === 'bare') return
  const pc = (y, lz = 1) => colAt(pCol, T, y, lz)
  const covered = S.hem < 0.99 && !S.tuck
  // belt
  const beltC = lk === 'slacks' || top.kind === 'uniform' ? '#151312' : lk === 'jeans' || lk === 'cargo' ? '#3a2618' : null
  if (beltC && !covered && !has('dutybelt') && !has('belt') && !has('toolbelt')) {
    lay(sink, T, { mat: 'leather', col: beltC, y0: waistTop - 0.042, y1: waistTop - 0.006, off: 0.0035, hemLo: { t: 0.001, h: 0.004 }, hemHi: { t: 0.001, h: 0.004 }, cols: 36, dy: 0.008, shell: false }, res)
    b.rigid('hips')
    onSurf(b, T, waistTop - 0.024, 0, 1, 0.0055, () => {
      b.box(0.042, 0.032, 0.005, { mat: 'steel', color: lk === 'slacks' ? '#c8c4b8' : '#a89a70' })
      b.box(0.03, 0.02, 0.006, { mat: 'leather', color: beltC })
    })
  }
  b.rigid('hips')
  if ((lk === 'jeans' || lk === 'cargo') && !covered) {
    // belt loops
    for (const a of [0.45, 0.9, 1.35]) for (const sx of [1, -1]) {
      const lx = sx * T.at(waistTop - 0.02, {}).w * Math.cos(a) * 0.98
      onSurf(b, T, waistTop - 0.02, lx, 1, 0.0045, () => b.box(0.009, 0.036, 0.004, { mat: lk === 'jeans' ? 'denim' : 'cloth', color: hex(pc(1, 1).multiplyScalar(0.92)) }))
    }
  }
  // back pockets, unless the top hangs over them (they would poke through)
  if ((lk === 'jeans' || lk === 'slacks' || lk === 'cargo') && !(covered && S.hem < 0.93)) {
    for (const sx of [1, -1]) {
      onSurf(b, T, 0.935, sx * 0.068, -1, 0.0008, () => {
        b.box(0.07, 0.075, 0.003, { mat: lk === 'jeans' ? 'denim' : 'cloth', color: hex(pc(0.93, -1).multiplyScalar(0.9)), r: 0.001 })
        if (lk === 'jeans') b.box(0.05, 0.003, 0.004, { mat: 'plain', color: '#b08840', y: 0.01 })
      })
    }
  }
  if (lk === 'cargo') {
    // thigh cargo pockets with flaps
    for (const side of ['L', 'R']) {
      const p = side === 'L' ? A.legL : A.legR
      b.rigid('thigh' + side)
      onSurf(b, p, 0.68, 0.055, 1, 0.003, () => {
        const pc2 = hex(pc(0.7).multiplyScalar(0.92))
        b.box(0.075, 0.1, 0.014, { mat: 'cloth', color: pc2, r: 0.004 })
        b.box(0.08, 0.03, 0.016, { mat: 'cloth', color: hex(pc(0.7).multiplyScalar(0.84)), y: 0.048, z: 0.002, r: 0.003 })
      })
    }
  }
  if (lk === 'overalls') overalls(c)
  if (lk === 'jeans') {
    // coin pocket rivets
    b.rigid('hips')
    for (const sx of [1, -1]) onSurf(b, T, 0.995, sx * 0.1, 1, 0.001, () => b.sphere(0.003, { mat: 'steel', color: '#c0a060', sz: 0.4, ws: 6, hs: 5 }))
  }
  if (legs.check) {
    // chef's check trousers: a pale band at the waist
    lay(sink, T, { mat: 'cloth', col: '#d8d8d0', y0: waistTop - 0.03, y1: waistTop - 0.002, off: 0.002, cols: 36, dy: 0.01, shell: false }, res)
  }
}
// The bib and straps are cut with the clothes; here are their buckles.
function overalls(c) {
  const { b, A, legs } = c
  const T = A.torso
  const lc = legs.color
  T.shells.push({ y0: 0.98, y1: 1.47, side: null, off: () => 0.012 })
  b.rigid('chest')
  for (const sx of [1, -1]) {
    const q = sp(T, 1.335, sx * 0.075, 1, 0.006)
    b.box(0.03, 0.022, 0.006, { mat: 'steel', color: '#c8b888', x: q[0], y: q[1], z: q[2] })
  }
  // bib pocket
  b.rigid('chest')
  onSurf(b, T, 1.25, 0, 1, 0.008, () => b.box(0.09, 0.07, 0.004, { mat: 'cloth', color: tint(lc, 0.9) }))
}

// ---------------------------------------------------------------- face
// One eyeball: sclera, a dark limbal ring, a streaked iris and the pupil as
// rings on a sphere that bulges at the cornea.
function eyeball(b, at, r, iris, Z) {
  const D = PI / 180
  const w = Z ? '#a8a07c' : '#b9b1a6'
  const rings = Z
    ? [[0, '#2a0806'], [7, '#2a0806'], [9, '#c8b070'], [20, '#9a9060'], [24, w], [45, '#b0966a'], [70, '#8a4a38'], [110, '#5a2a20']]
    : [[0, '#050505'], [10, '#050505'], [11.5, tint(iris, 0.45)], [17, tint(iris, 0.85)], [22.5, tint(iris, 0.5)], [25.5, tint(iris, 0.16)], [28.5, w], [48, '#ada298'], [66, '#a08274'], [110, '#a07468']]
  const seg = 16
  const pos = []
  const nor = []
  const col = []
  const idx = []
  rings.forEach(([deg, h], k) => {
    const c = C(h)
    const a = deg * D
    const bul = deg < 26 ? 1 + 0.055 * (1 - (deg / 26) ** 2) : 1
    for (let j = 0; j <= seg; j++) {
      const t = (j / seg) * TAU
      const n = [Math.sin(a) * Math.cos(t), Math.sin(a) * Math.sin(t), Math.cos(a)]
      pos.push(n[0] * r * bul, n[1] * r * bul, n[2] * r * bul)
      nor.push(...n)
      const s = k > 1 && k < 5 && !Z ? 0.86 + 0.28 * ((j * 7) % 5) / 4 : 1
      col.push(c.r * s, c.g * s, c.b * s)
      if (k && j < seg) {
        const q = k * (seg + 1) + j
        idx.push(q - seg - 1, q, q + 1, q - seg - 1, q + 1, q - seg)
      }
    }
  })
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(new Float32Array((pos.length / 3) * 2), 2))
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
  g.setIndex(idx)
  b.add(g, { mat: 'gloss', keepColor: true, x: at[0], y: at[1], z: at[2] })
}
function face(c) {
  // what is behind the teeth
  {
    const m = c.A.head.lm
    c.b.rigid('head')
    c.b.sphere(0.026, { mat: 'plain', color: '#160404', x: 0, y: m[2][1] - 0.006, z: m[2][2] - 0.043, sy: 0.85, ws: 10, hs: 8 })
  }
  const { b, A, spec, Z, sd } = c
  const H = A.head
  const Y = H.Y
  b.rigid('head')
  const iris = ['#4e3220', '#34546e', '#43593a', '#6a4a2e', '#33221a', '#4a6468'][sd % 6]
  const re = 0.0162
  const [ex, ey, ez] = H.eyes[0]
  for (const [i, sx] of [[0, 1], [1, -1]]) {
    const E = H.eyes[i]
    eyeball(b, [E[0], E[1], E[2] - 0.0004], re, iris, Z)
    if (Z) b.sphere(0.0031, { mat: 'glowRed', color: '#ffffff', x: E[0], y: E[1], z: E[2] + re + 0.0002, sz: 0.3, ws: 8, hs: 6 })
    else b.sphere(0.0013, { mat: 'plain', color: '#ffffff', x: E[0] + 0.003, y: E[1] + 0.0035, z: E[2] + re + 0.0001, sz: 0.4, ws: 6, hs: 4 })
  }
}
const faceFn = (h, spec, A, sd) => {
  const base = C(h)
  if (spec.zombie) deadTone(base)
  const lum = base.r * 0.3 + base.g * 0.59 + base.b * 0.11
  const Z = spec.zombie
  const H = A.H
  const G = H.D.get
  const [lE, rE] = H.eyes
  const lm = H.lm
  const Y = A.head.Y
  const lipC = base.clone().lerp(C(spec.female ? '#a03a40' : '#7e3a36'), (spec.female ? 0.6 : 0.42) * (lum > 0.15 ? 1 : 0.7))
  if (Z) lipC.lerp(C('#3a2a2c'), 0.6)
  const shadowC = base.clone().multiplyScalar(0.55).lerp(C('#4a2a30'), 0.25)
  const lash = C(Z ? '#2a1414' : '#120c0a')
  const hairC = C(spec.hair?.color || '#2a2018')
  const st = spec.hair?.style
  const hl = scalpLine(spec.female, A.head)
  // roots are darker than the lengths
  const rootC = hairC.clone().multiplyScalar(st === 'buzz' ? 0.8 : 0.5)
  const scalp = st === 'bald' ? 0 : st === 'mohawk' ? 0.3 : st === 'buzz' ? 0.72 : 0.9
  const bk = spec.face?.beard
  const R = 0.0172
  return (x) => {
    const c = x.c.copy(base)
    const i = x.i
    c.multiplyScalar(0.95 + vn3(x.x * 40 + sd, x.y * 40, x.z * 40) * 0.09)
    const front = smooth(0.02, 0.08, x.z)
    const ax = Math.abs(x.x)
    const E = x.x > 0 ? lE : rE
    const dx = x.x - E[0], dy = x.y - E[1], dz = x.z - E[2]
    // sockets
    const so = Math.exp(-((dx / 0.025) ** 2) - (((dy + 0.003) / 0.016) ** 2)) * front
    lerpC(c, c, shadowC, so * (Z ? 0.7 : 0.08 + (A.H.body.old || 0) * 0.2))
    // the lash line, darker along the upper lid
    const d = Math.hypot(dx, dy, dz)
    if (d < R * 1.35 && dz > 0) lerpC(c, c, lash, smooth(R * 1.12, R * 1.0, d) * (dy > -0.004 ? 0.95 : 0.4))
    const lip = G.lip[i] / 255
    if (lip > 0.02) lerpC(c, c, lipC, smooth(0.12, 0.5, lip) * (spec.female ? 0.5 : 0.25))
    // the mouth's lining
    if (ax < 0.03 && x.z < lm[1][2] - 0.011 && x.z > 0.03 && x.y < lm[1][1] + 0.012 && x.y > lm[3][1] - 0.02 && x.nz < 0.55) lerpC(c, c, BLOOD2, 0.85)
    if (scalp && !(G.ear[i] > 60)) {
      const e = x.y - hl(Math.atan2(x.z + 0.012, x.x))
      const hr = smooth(-0.002, 0.012, e + (vn3(x.x * 90, x.y * 60, x.z * 90) - 0.5) * 0.01)
      lerpC(c, c, rootC, hr * scalp)
      if (hr > 0.5 && scalp > 0.5) x.hairy = true
    }
    if (Z) {
      const m = fbm3(x.x * 10 + sd, x.y * 10, x.z * 10)
      lerpC(c, c, BRUISE, smooth(0.48, 0.7, m) * 0.6)
      const v = vn3(x.x * 60 + sd, x.y * 60, x.z * 60)
      if (Math.abs(v - 0.5) < 0.04) c.multiplyScalar(0.75)
      const mouth = Math.exp(-(((x.y - (lm[4][1] + 0.022)) / 0.034) ** 2) - ((ax / 0.034) ** 2)) * front
      lerpC(c, c, BLOOD, Math.min(1, mouth * 1.4) * (0.35 + vn3(x.x * 45, x.y * 30, 3) * 0.65))
    }
  }
}

// ---------------------------------------------------------------- hair
const HEADW = [5, 4, 3, 1, 0, 0]
const JAWW = [20, 5, 4, 0.6, 0.4, 0]
// hair below the jaw follows the neck, then the shoulders
const hangW = (p) => {
  const n = smooth(1.66, 1.56, p[1])
  const c = smooth(1.54, 1.44, p[1])
  return [5, 4, 3, 1 - n, n * (1 - c), n * c]
}
// the cuts there are, by what the person asks for; volume is what a hat or
// a headband has to go over
const CUTS = {
  short: { m: ['short', 'short2', 'short'], f: ['shortf', 'bob'], vol: 0.008 },
  side: { m: ['side'], f: ['shortf'], vol: 0.011 },
  curly: { m: ['curly', 'curly', 'afro'], f: ['afro', 'curly'], vol: 0.018 },
  long: { m: ['longm'], f: ['long', 'long2', 'bob'], vol: 0.01 },
  ponytail: { m: ['ponytail'], f: ['ponytail'], vol: 0.005 },
  bun: { m: ['bun'], f: ['bun'], vol: 0.005 },
  mohawk: { m: ['mohawk'], f: ['mohawk'], vol: 0.002 },
}
function hairDo(c) {
  const { sink, A, spec, Z, sd } = c
  const Hs = spec.hair
  const H = A.head
  const Y = H.Y
  const bald = !Hs || Hs.style === 'bald'
  const hk = c.spec.outfit?.hat?.kind
  const xs = c.spec.outfit?.extras || []
  const wrap = hk === 'bandana' || xs.includes('bandana')
  const hatOn = wrap || (!!hk && hk !== 'headband')
  H.hairTop = 0.002
  if ((bald && !(Z && Hs?.color)) || Hs?.style === 'buzz') return
  const cut = CUTS[bald ? 'short' : Hs.style] || CUTS.short
  const list = cut[spec.female ? 'f' : 'm']
  H.hairTop = hatOn ? 0.0035 : cut.vol
  // a knotted bandana sits low at the back and lies close to the skull
  const hatY = Y(wrap ? 1.688 : 1.7)
  const band = hk === 'headband' || xs.includes('headband')
  layHair(sink, A.H, list[sd % list.length], {
    col: C(Hs.color),
    dim: Z ? 0.72 : 1,
    weights: hangW,
    // the dead keep patches; a hat hides what is under it
    keep: (p, k) => {
      if (hatOn && (p[1] > hatY || p[2] > 0.045)) return false
      if (!Z) return true
      if (bald) return k % 9 === sd % 9
      return vn3(p[0] * 24 + sd, p[1] * 24, p[2] * 24) > 0.42 && k % 5 !== 0
    },
    squash: hatOn
      ? (p) => 0.22 + 0.78 * smooth(hatY + 0.004, hatY - 0.03, p[1])
      : band ? (p) => 1 - 0.75 * smooth(0.022, 0.01, Math.abs(p[1] - Y(1.717))) : null,
  })
}
function beardDo(c) {
  const { sink, A, spec, sd } = c
  const kind = spec.face?.beard
  if (!kind || kind === 'stubble' || spec.female) return
  const st = kind === 'mustache' || kind === 'goatee' ? kind : sd % 3 === 0 ? 'beard2' : 'beard'
  layHair(sink, A.H, st, { col: C(spec.hair?.color || '#2a2018'), dim: c.Z ? 0.7 : 1, weights: () => JAWW, keep: c.Z ? (p) => vn3(p[0] * 40 + sd, p[1] * 40, p[2] * 40) > 0.4 : null })
}

// ---------------------------------------------------------------- hats
function hat(c, Hs) {
  // rigid hats are drawn for one head: size them to this one
  const T = c.A.head
  const q = T.at(T.Y(1.715), {})
  const add = c.b.add
  const kx = (q.w + (T.hairTop || 0) * 0.6 + 0.007) / 0.104
  const kz = ((q.f + q.k) / 2 + (T.hairTop || 0) * 0.6 + 0.007) / 0.11
  const zc = q.z + (q.f - q.k) / 2
  const rigid = !['cap', 'patrolcap', 'beanie', 'bandana', 'headband', 'helmet'].includes(Hs.kind)
  if (rigid) c.fit = { x: 0, y: 0, z: zc, sx: kx, sz: kz }
  drawHat(c, Hs)
  c.fit = null
}
function drawHat(c, Hs) {
  const { b, sink, A, res } = c
  const H = A.head
  const Y = H.Y
  const col = Hs.color
  const ht = (H.hairTop || 0) * 0.6
  const shell = (o) => lay(sink, H, { cols: 36, dy: 0.007, ease: 0.8, capHi: true, dome: H.crown + (typeof o.off === 'function' ? o.off(H.y1, 0) : o.off), shell: false, ...o }, res)
  const crownLine = (front, side, back) => (th) => {
    const a = af(th)
    return a < PI / 2 ? Y(front + (side - front) * smooth(0, PI / 2, a)) : Y(side + (back - side) * smooth(PI / 2, PI, a))
  }
  const brim = (len, wid, y, tilt, m = 'cloth', cc = col) => {
    b.rigid('head')
    const zf = H.surf(Y(y), 0, 1, ht + 0.004).p[2]
    const pts = []
    for (let i = 0; i <= 12; i++) {
      const a = (i / 12) * PI
      pts.push([Math.cos(a) * wid, Math.sin(a) * len])
    }
    b.at({ x: 0, y: Y(y), z: zf - 0.03, rx: PI / 2 + tilt }, () => b.extrude(pts.map(([x, z]) => [x, z]), 0.006, { mat: m, color: cc, bevel: 0.002, bevelSeg: 1, curve: 4 }))
  }
  switch (Hs.kind) {
    case 'cap': {
      shell({ mat: 'cloth', col: (x) => { x.c.set(col); if (Math.abs(Math.sin(x.th * 3)) < 0.05) x.c.multiplyScalar(0.8) }, y0: crownLine(1.708, 1.686, 1.676), y1: H.y1, off: ht + 0.007, hemLo: { t: 0.002, h: 0.008 } })
      brim(0.085, 0.082, 1.708, 0.16)
      b.sphere(0.0075, { mat: 'cloth', color: col, x: 0, y: Y(1.776) + ht + 0.008, z: -0.01, sy: 0.6 })
      break
    }
    case 'patrolcap': {
      shell({ mat: 'camo', col: fabric(col, { dirt: 0.1 }), y0: crownLine(1.706, 1.684, 1.676), y1: H.y1, off: (y) => ht + 0.008 + 0.012 * smooth(Y(1.73), Y(1.77), y), hemLo: { t: 0.002, h: 0.008 } })
      brim(0.07, 0.078, 1.706, 0.1)
      break
    }
    case 'policecap': {
      b.rigid('head')
      const yb = Y(1.71)
      const zc = 0
      brim(0.07, 0.074, 1.708, 0.42, 'gloss', '#101010')
      b.rigid('head')
      b.at(c.fit, () => {
      b.lathe([[0.104, 0], [0.106, 0.02], [0.112, 0.045], [0.128, 0.064], [0.13, 0.07], [0.12, 0.076], [0.001, 0.078]], { mat: 'cloth', color: col, y: yb + ht, z: zc, seg: 24, sz: 1.08 })
      b.cyl(0.107, 0.105, 0.022, { mat: 'gloss', color: '#141414', y: yb + ht + 0.012, z: zc, sz: 1.08, seg: 24 })
      b.box(0.024, 0.028, 0.004, { mat: 'steel', color: '#d8b84a', x: 0, y: yb + ht + 0.035, z: zc + 0.122 })
      })
      break
    }
    case 'hardhat': {
      shell({ mat: 'gloss', col, y0: crownLine(1.712, 1.69, 1.68), y1: H.y1, off: (y) => ht + 0.02 + 0.006 * smooth(Y(1.72), Y(1.77), y), hemLo: { t: 0.003, h: 0.006 }, bump: 0 })
      b.rigid('head')
      b.at(c.fit, () => b.cyl(0.126, 0.128, 0.008, { mat: 'gloss', color: col, x: 0, y: Y(1.708) + ht, z: 0.006, sz: 1.12, seg: 28 }))
      b.box(0.02, 0.022, 0.15, { mat: 'gloss', color: tint(col, 0.92), x: 0, y: Y(1.776) + ht + 0.022, z: -0.004, r: 0.008 })
      break
    }
    case 'helmet': {
      shell({ mat: 'camo', col: fabric(col, { dirt: 0.2 }), y0: crownLine(1.7, 1.664, 1.648), y1: H.y1, off: ht + 0.024, hemLo: { t: 0.004, h: 0.01 }, bump: 0.3 })
      b.rigid('head')
      for (const sx of [1, -1]) {
        const R = H.at(Y(1.62), {})
        b.box(0.008, 0.06, 0.004, { mat: 'cloth', color: '#2a2a22', x: sx * (R.w + 0.004), y: Y(1.635), z: R.z + 0.02, rz: sx * 0.1 })
      }
      break
    }
    case 'beanie': {
      shell({ mat: 'knit', col: (x) => { x.c.set(col); if (x.y < Y(1.71)) x.c.multiplyScalar(0.9) }, y0: crownLine(1.698, 1.67, 1.655), y1: H.y1, off: (y, th) => ht + 0.008 + 0.005 * (1 - smooth(Y(1.7), Y(1.71), y)) + 0.012 * smooth(Y(1.74), Y(1.776), y), hemLo: { t: 0.003, h: 0.008 } })
      break
    }
    case 'straw': {
      b.rigid('head')
      const yb = Y(1.722) + ht
      b.at(c.fit, () => {
      b.lathe([[0.002, 0.098], [0.05, 0.097], [0.085, 0.088], [0.1, 0.068], [0.106, 0.03], [0.11, 0.006], [0.15, 0.002], [0.195, 0.012], [0.21, 0.026], [0.214, 0.016], [0.196, 0.001], [0.15, -0.006], [0.112, -0.004], [0.104, 0.0]].reverse(), { mat: 'cloth', color: col, y: yb, seg: 28, sz: 1.06 })
      b.cyl(0.108, 0.108, 0.02, { mat: 'cloth', color: '#5a3a24', y: yb + 0.016, seg: 24, sz: 1.06 })
      })
      break
    }
    case 'toque': {
      b.rigid('head')
      const yb = Y(1.71) + ht
      const g = new THREE.LatheGeometry([[0.108, 0], [0.11, 0.05], [0.13, 0.085], [0.14, 0.12], [0.128, 0.148], [0.07, 0.162], [0.001, 0.164]].map(([r, y]) => new THREE.Vector2(r, y)), 32)
      const p = g.attributes.position
      for (let i = 0; i < p.count; i++) {
        const y = p.getY(i)
        const a = Math.atan2(p.getZ(i), p.getX(i))
        const k = 1 + 0.045 * Math.cos(a * 14) * smooth(0.04, 0.09, y) * (1 - smooth(0.13, 0.16, y))
        p.setX(i, p.getX(i) * k)
        p.setZ(i, p.getZ(i) * k)
      }
      g.computeVertexNormals()
      b.at(c.fit, () => b.add(g, { mat: 'cloth', color: col, y: yb }))
      break
    }
    case 'headband': {
      shell({ mat: 'knit', col, y0: Y(1.704), y1: Y(1.728), off: ht + 0.004, capHi: false, hemLo: { t: 0.001, h: 0.004 }, hemHi: { t: 0.001, h: 0.004 } })
      break
    }
    case 'bandana': {
      shell({ mat: 'cloth', col: fabric(col, { dirt: 0.1 }), y0: crownLine(1.712, 1.69, 1.672), y1: H.y1, off: ht + 0.005, hemLo: { t: 0.002, h: 0.006 } })
      b.rigid('head')
      const p = H.surf(Y(1.69), 0, -1, ht + 0.008).p
      b.ico(0.014, { mat: 'cloth', color: col, x: p[0], y: p[1], z: p[2], detail: 1, noise: 0.2 })
      for (const sx of [1, -1]) b.box(0.016, 0.06, 0.004, { mat: 'cloth', color: col, x: p[0] + sx * 0.012, y: p[1] - 0.032, z: p[2] - 0.004, rz: sx * 0.3, rx: -0.2 })
      break
    }
  }
}

// ---------------------------------------------------------------- footwear
const SHOE = {
  sneakers: [[-0.084, 0.05, 0.018], [-0.077, 0.084, 0.033], [-0.062, 0.1, 0.041], [-0.036, 0.106, 0.044], [-0.006, 0.099, 0.045], [0.03, 0.085, 0.047], [0.07, 0.069, 0.049], [0.11, 0.057, 0.047], [0.14, 0.049, 0.042], [0.16, 0.042, 0.033], [0.173, 0.033, 0.018]],
  shoes: [[-0.08, 0.05, 0.017], [-0.073, 0.078, 0.031], [-0.058, 0.09, 0.038], [-0.034, 0.096, 0.041], [-0.006, 0.09, 0.042], [0.03, 0.077, 0.044], [0.07, 0.062, 0.045], [0.11, 0.051, 0.043], [0.142, 0.043, 0.037], [0.165, 0.036, 0.026], [0.178, 0.028, 0.012]],
  boots: [[-0.086, 0.06, 0.02], [-0.079, 0.1, 0.036], [-0.064, 0.13, 0.044], [-0.038, 0.14, 0.047], [-0.006, 0.13, 0.048], [0.03, 0.098, 0.05], [0.07, 0.076, 0.052], [0.11, 0.064, 0.05], [0.14, 0.058, 0.046], [0.16, 0.052, 0.038], [0.175, 0.042, 0.022]],
}
function footwear(c, side) {
  const { b, sink, A, spec, res, Z, legs } = c
  const sh = c.spec.outfit?.shoes || { kind: 'boots', color: '#2a2420' }
  const mir = side === 'L' ? 1 : -1
  const leg = side === 'L' ? A.legL : A.legR
  const x = Math.abs(leg.keys[0].x)
  const wt = { foot: 1 }
  if (sh.kind === 'bare') return
  const kind = SHOE[sh.kind] ? sh.kind : 'shoes'
  const tops = SHOE[kind]
  const upMat = kind === 'sneakers' ? 'cloth' : 'leather'
  const uc = fabric(sh.color, { dirt: Z ? 0.7 : 0.35, blood: Z ? 0.4 : 0, seed: c.sd + 7 })
  const upper = footPart(tops, { x, mir, bot: kind === 'boots' ? 0.026 : 0.018, wt })
  upper.rad = 0.05
  lay(sink, upper, { mat: upMat, col: uc, y0: upper.y0, y1: upper.y1, cols: 18, dy: 0.012, capLo: true, capHi: true, shell: false }, res)
  // sole: sneakers get a thick pale midsole, boots a lugged heel
  const soleH = kind === 'boots' ? 0.03 : kind === 'sneakers' ? 0.024 : 0.016
  const sole = footPart(tops.map(([z, , w]) => [z + (z > 0 ? 0.004 : -0.004), soleH, w + 0.005]), { x, mir, bot: 0, n: 4, nb: 6, wt })
  lay(sink, sole, { mat: 'rubber', col: kind === 'sneakers' ? '#ece8e0' : '#1c1a18', y0: sole.y0, y1: sole.y1, cols: 16, dy: 0.012, capLo: true, capHi: true, shell: false }, res)
  b.rigid('foot' + side)
  const topAt = (z) => {
    for (let i = 1; i < tops.length; i++) if (z <= tops[i][0]) return tops[i - 1][1] + ((tops[i][1] - tops[i - 1][1]) * (z - tops[i - 1][0])) / (tops[i][0] - tops[i - 1][0])
    return tops[tops.length - 1][1]
  }
  if (kind !== 'shoes') {
    // laces across the instep
    const n = kind === 'boots' ? 4 : 4
    for (let i = 0; i < n; i++) {
      const z = 0.0 + i * 0.018
      const y = topAt(z)
      const slope = Math.atan2(topAt(z + 0.01) - topAt(z - 0.01), 0.02)
      b.box(0.034, 0.003, 0.006, { mat: 'plain', color: kind === 'sneakers' ? '#f2f0ea' : '#3a3026', x: mir * x, y: y + 0.0035, z, rx: -slope })
    }
    if (kind === 'sneakers') {
      b.box(0.003, 0.016, 0.07, { mat: 'plain', color: sh.color === '#f0f0f0' || sh.color === '#e8e8e4' ? '#3a5a9a' : '#f0f0ea', x: mir * (x + 0.047), y: 0.046, z: 0.035, rx: 0.15 })
    }
  } else {
    // dress shoe: a heel block and a toe seam
    b.box(0.07, 0.014, 0.05, { mat: 'rubber', color: '#141210', x: mir * x, y: 0.008, z: -0.055 })
  }
  if (kind === 'boots') {
    // shaft around the ankle with a padded collar; laces up the front
    const shaft = new Part([
      { y: 0.05, x, z: 0.004, w: 0.045, f: 0.048, k: 0.05, wt: { foot: 1 } },
      { y: 0.12, x, z: 0.002, w: 0.044, f: 0.046, k: 0.049, wt: { foot: 0.8, shin: 0.2 } },
      { y: 0.2, x, z: 0.0, w: 0.046, f: 0.047, k: 0.049, wt: { foot: 0.4, shin: 0.6 } },
    ], { mir })
    shaft.rad = 0.05
    lay(sink, shaft, { mat: 'leather', col: uc, y0: 0.05, y1: 0.2, off: 0.002, hemHi: { t: 0.004, h: 0.014 }, cols: 18, dy: 0.012, shell: false }, res)
    for (let i = 0; i < 4; i++) {
      const y = 0.095 + i * 0.026
      b.box(0.03, 0.003, 0.005, { mat: 'plain', color: '#3a3026', x: mir * x, y, z: 0.052 })
    }
  }
}

// ---------------------------------------------------------------- kit
function band(c, part, y0, y1, off, colr, mat = 'cloth', o = {}) {
  lay(c.sink, part, { mat, col: colr, y0, y1, off: (y) => part.shellAt((y0 + y1) / 2) + off, hemLo: { t: 0.001, h: 0.004 }, hemHi: { t: 0.001, h: 0.004 }, cols: part === c.A.torso ? 36 : 16, dy: 0.008, shell: false, ...o }, c.res)
}
const VESTS = {
  hivis: { col: '#c8dc28', dirt: 0.2, gap: 0.015, v: 1.24, flare: 26, off: 0.016 },
  securityvest: { col: '#1a1a1a', dirt: 0.2, gap: 0.015, v: 1.3, flare: 20, off: 0.018 },
  huntvest: { col: '#e8661a', dirt: 0.2, gap: 0.016, v: 1.26, flare: 24, off: 0.016 },
  waistcoat: { col: '#4a3a4a', dirt: 0.05, gap: 0.014, v: 1.2, flare: 42, off: 0.009 },
}
// The vest itself is cut with the clothes; what is pinned on lies over it.
function overVest(c, off) {
  const T = c.A.torso
  const base = T.shellAt(1.2)
  T.shells.push({ y0: 0.97, y1: 1.47, side: null, off: () => base + off })
}
function extra(c, e) {
  const { b, A, sink, res } = c
  const T = A.torso
  switch (e) {
    case 'stethoscope': {
      b.rigid('chest')
      const pts = [sp(T, 1.33, 0.05, 1, 0.006), sp(T, 1.42, 0.07, 1, 0.006), topPt(T, 1.474, 0.068, 0.008), sp(T, 1.47, 0.02, -1, 0.008), sp(T, 1.47, -0.03, -1, 0.008), topPt(T, 1.474, -0.068, 0.008), sp(T, 1.41, -0.075, 1, 0.006), sp(T, 1.35, -0.06, 1, 0.006)]
      b.tube(pts, 0.0042, { mat: 'rubber', color: '#1a1a1a', seg: 6, tseg: 30 })
      const p = sp(T, 1.31, 0.048, 1, 0.008)
      b.cyl(0.015, 0.015, 0.008, { mat: 'chrome', color: '#d0d0d0', x: p[0], y: p[1], z: p[2], rx: PI / 2 })
      break
    }
    case 'badge':
      b.rigid('chest')
      onSurf(b, T, 1.36, 0.085, 1, 0.002, () => b.extrude([[0, 0.02], [0.016, 0.012], [0.014, -0.01], [0, -0.02], [-0.014, -0.01], [-0.016, 0.012]], 0.003, { mat: 'steel', color: '#d8b84a' }))
      break
    case 'nametag':
      b.rigid('chest')
      onSurf(b, T, 1.35, -0.078, 1, 0.002, () => {
        b.box(0.062, 0.018, 0.003, { mat: 'plain', color: '#cfcfc8' })
        b.box(0.04, 0.004, 0.004, { mat: 'plain', color: '#3a3a3a' })
      })
      break
    case 'radio':
      b.rigid('chest')
      onSurf(b, T, 1.4, -0.105, 1, 0.012, () => {
        b.box(0.036, 0.062, 0.022, { mat: 'plastic', color: '#1a1a1a', r: 0.004 })
        b.cyl(0.003, 0.003, 0.05, { mat: 'plastic', color: '#1a1a1a', x: 0.01, y: 0.05 })
      })
      break
    case 'dutybelt':
    case 'belt': {
      const y = c.waistTop - 0.03
      band(c, T, y - 0.022, y + 0.022, 0.006, '#141414', 'leather')
      b.rigid('hips')
      onSurf(b, T, y, 0, 1, 0.008, () => b.box(0.04, 0.032, 0.006, { mat: 'steel', color: '#b8b8b0' }))
      if (e === 'dutybelt') {
        // holster, cuffs, magazine pouch
        onSurf(b, T, y - 0.04, -0.15, 1, 0.022, () => b.box(0.05, 0.12, 0.045, { mat: 'leather', color: '#141414', r: 0.008, rz: 0.1 }))
        onSurf(b, T, y, 0.12, 1, 0.02, () => b.box(0.045, 0.045, 0.03, { mat: 'leather', color: '#141414', r: 0.006 }))
        onSurf(b, T, y, 0.06, 1, 0.014, () => b.box(0.03, 0.05, 0.022, { mat: 'leather', color: '#141414', r: 0.004 }))
        onSurf(b, T, y, -0.07, -1, 0.012, () => b.torus(0.018, 0.004, { mat: 'steel', color: '#c0c0c0' }))
      }
      break
    }
    case 'pouches':
      b.rigid('hips')
      for (const x of [-0.12, -0.05, 0.05, 0.12]) onSurf(b, T, c.waistTop - 0.03, x, 1, 0.022, () => b.box(0.048, 0.06, 0.036, { mat: 'cloth', color: '#4a5038', r: 0.006 }))
      break
    case 'stripesArms':
      for (const [p, bn] of [[A.armL, 'L'], [A.armR, 'R']]) {
        band(c, p, 1.0, 1.024, 0.003, '#c8c8a0', 'glowWhite')
        band(c, p, 1.22, 1.244, 0.003, '#c8c8a0', 'glowWhite')
      }
      break
    case 'stripesLegs':
      for (const p of [A.legL, A.legR]) {
        band(c, p, 0.2, 0.226, 0.003, '#c8c8a0', 'glowWhite')
        band(c, p, 0.3, 0.326, 0.003, '#c8c8a0', 'glowWhite')
      }
      break
    case 'stripesChest':
      band(c, T, 1.172, 1.198, 0.004, '#c8c8a0', 'glowWhite')
      band(c, T, 1.3, 1.326, 0.003, '#c8c8a0', 'glowWhite', { th0: PI / 2 + 0.06, th1: PI / 2 - 0.06 + TAU })
      if (c.skirt) band(c, c.skirt, 0.84, 0.866, 0.012, '#c8c8a0', 'glowWhite', { th0: PI / 2 + 0.06, th1: PI / 2 - 0.06 + TAU, wfn: skirtW })
      break
    case 'suspenders':
      b.rigid('chest')
      for (const sx of [1, -1]) strap(b, along(T, [[1.0, sx * 0.07, 1], [1.42, sx * 0.088, 1], [sx * 0.1], [1.42, sx * 0.08, -1], [1.2, 0, -1], [1.0, -sx * 0.06, -1]], 0.005), 0.032, 0.003, { mat: 'cloth', color: '#a82a2a' })
      break
    case 'apron':
    case 'leatherApron': {
      const lth = e === 'leatherApron'
      const ac = lth ? '#6a4228' : '#f2f0ea'
      const m = lth ? 'leather' : 'cloth'
      const sk = c.skirt || skirtPart(A)
      lay(sink, T, { mat: m, col: fabric(ac, { dirt: lth ? 0.3 : 0.2, seed: c.sd + 3 }), y0: 1.0, y1: (th) => 1.355 - 0.004 * Math.abs(Math.cos(th)), th0: PI / 2 - 0.62, th1: PI / 2 + 0.62, off: (y) => T.shellAt(y) + 0.006, hemHi: { t: 0.002, h: 0.008 }, cols: 18, dy: 0.014, shell: false }, res)
      lay(sink, sk, { mat: m, col: fabric(ac, { dirt: lth ? 0.3 : 0.25, seed: c.sd + 4 }), y0: lth ? 0.58 : 0.62, y1: 1.06, th0: PI / 2 - 0.95, th1: PI / 2 + 0.95, off: 0.012 + 0, hemLo: { t: 0.002, h: 0.008 }, wfn: skirtW, cols: 20, dy: 0.02, shell: false }, res)
      b.rigid('chest')
      for (const sx of [1, -1]) strap(b, [sp(T, 1.35, sx * 0.07, 1, 0.009), topPt(T, 1.48, sx * 0.05, 0.006), sp(T, 1.47, 0, -1, 0.006)], 0.016, 0.003, { mat: m, color: ac })
      band(c, T, 1.02, 1.04, 0.009, ac, m)
      if (lth) {
        b.rigid('hips')
        onSurf(b, sk, 0.86, 0.06, 1, 0.016, () => b.box(0.08, 0.06, 0.006, { mat: 'leather', color: '#4a2a18' }))
      }
      break
    }
    case 'neckerchief':
      band(c, T, 1.468, 1.5, 0.01, '#c83a2a', 'cloth', { th0: PI / 2 + 0.25, th1: PI / 2 - 0.25 + TAU })
      b.rigid('chest')
      onSurf(b, T, 1.452, 0, 1, 0.012, () => b.extrude([[-0.03, 0.01], [0.03, 0.01], [0, -0.045]], 0.008, { mat: 'cloth', color: '#c83a2a', bevel: 0.003 }))
      break
    case 'toolbelt': {
      const y = c.waistTop - 0.03
      band(c, T, y - 0.024, y + 0.024, 0.006, '#7a5a38', 'leather')
      b.rigid('hips')
      for (const sx of [1, -1]) {
        onSurf(b, T, y - 0.06, sx * 0.13, 1, 0.03, () => {
          b.box(0.075, 0.1, 0.05, { mat: 'leather', color: '#8a6a44', r: 0.008 })
          b.box(0.012, 0.08, 0.012, { mat: 'steel', color: '#9a9a9a', x: 0.018, y: 0.06 })
          b.cyl(0.006, 0.006, 0.07, { mat: 'wood', color: '#a07a50', x: -0.02, y: 0.06 })
        })
      }
      onSurf(b, T, y - 0.08, 0.17, 1, 0.012, () => b.box(0.02, 0.14, 0.02, { mat: 'wood', color: '#a07a50', ry: 0.4 }))
      break
    }
    case 'hivis':
    case 'securityvest':
    case 'huntvest': {
      overVest(c, 0.009)
      if (e === 'hivis') {
        band(c, T, 1.05, 1.075, 0.002, '#b0b0a0', 'glowWhite', { th0: PI / 2 + 0.07, th1: PI / 2 - 0.07 + TAU })
        b.rigid('chest')
        for (const sx of [1, -1]) strap(b, along(T, [[1.08, sx * 0.08, 1], [1.42, sx * 0.088, 1], [sx * 0.1], [1.42, sx * 0.09, -1], [1.08, sx * 0.08, -1]]), 0.024, 0.003, { mat: 'glowWhite', color: '#b0b0a0' })
      }
      if (e === 'securityvest') {
        b.rigid('chest')
        onSurf(b, T, 1.33, 0, -1, 0.004, () => b.box(0.16, 0.034, 0.003, { mat: 'plain', color: '#e8e8e0' }))
      }
      break
    }
    case 'waistcoat': {
      overVest(c, 0.008)
      b.rigid('spine')
      for (let i = 0; i < 4; i++) onSurf(b, T, 1.08 + i * 0.065, 0.01, 1, 0.002, () => b.sphere(0.0045, { mat: 'gloss', color: '#2a2020', sz: 0.5, ws: 6, hs: 5 }))
      break
    }
    case 'tape':
      b.rigid('chest')
      for (const sx of [1, -1]) strap(b, [topPt(T, 1.48, sx * 0.06, 0.004), sp(T, 1.42, sx * 0.07, 1, 0.003), sp(T, 1.3, sx * 0.07, 1, 0.003), sp(T, 1.18, sx * 0.068, 1, 0.003)], 0.013, 0.0015, { mat: 'plain', color: '#e8c830' })
      break
    case 'glasses': {
      const H = A.head
      const Y = H.Y
      b.rigid('head')
      for (const sx of [1, -1]) {
        const s = H.surf(Y(1.671), sx * 0.036, 1)
        s.p = [sx * Math.abs(H.eyes[0][0]) * 1.03, H.eyes[0][1] - 0.001, H.eyes[0][2] + 0.0245]
        b.torus(0.0205, 0.0017, { mat: 'plain', color: '#1a1a1a', x: s.p[0], y: s.p[1], z: s.p[2], sy: 0.86, rs: 5, ts2: 18 })
        const R = H.at(Y(1.672), {})
        // the arm runs out past the temple, then back to the ear
        const E = [sx * (R.w + 0.009), s.p[1] + 0.005, s.p[2] - 0.03]
        b.beam([sx * (Math.abs(s.p[0]) + 0.02), s.p[1] + 0.004, s.p[2]], E, 0.003, 0.003, { mat: 'plain', color: '#1a1a1a' })
        b.beam(E, [sx * (R.w + 0.007), s.p[1] + 0.006, R.z - 0.005], 0.003, 0.003, { mat: 'plain', color: '#1a1a1a' })
      }
      b.box(0.026, 0.003, 0.003, { mat: 'plain', color: '#1a1a1a', x: 0, y: H.eyes[0][1] + 0.004, z: H.eyes[0][2] + 0.0265 })
      break
    }
    case 'goggles': {
      const H = A.head
      const Y = H.Y
      lay(sink, H, { mat: 'rubber', col: '#2a2a2a', y0: Y(1.73), y1: Y(1.75), off: (H.hairTop || 0) * 0.7 + 0.004, cols: 34, dy: 0.006, shell: false }, res)
      b.rigid('head')
      for (const sx of [1, -1]) {
        const p = H.surf(Y(1.742), sx * 0.034, 1, (H.hairTop || 0) * 0.5 + 0.008).p
        b.cyl(0.021, 0.023, 0.018, { mat: 'rubber', color: '#2a2a2a', x: p[0], y: p[1], z: p[2], rx: PI / 2 - 0.3 })
        b.cyl(0.018, 0.018, 0.004, { mat: 'glass', color: '#8aa8b8', x: p[0], y: p[1] + 0.003, z: p[2] + 0.009, rx: PI / 2 - 0.3 })
      }
      break
    }
    case 'tie':
      b.rigid('chest')
      onSurf(b, T, 1.462, 0, 1, 0.006, () => b.box(0.018, 0.016, 0.01, { mat: 'cloth', color: '#7a2a2a', r: 0.003 }))
      strap(b, [sp(T, 1.455, 0, 1, 0.005), sp(T, 1.36, 0, 1, 0.005), sp(T, 1.24, 0, 1, 0.005), sp(T, 1.12, 0, 1, 0.005)], 0.032, 0.003, { mat: 'cloth', color: '#7a2a2a' })
      onSurf(b, T, 1.11, 0, 1, 0.005, () => b.extrude([[-0.02, 0.01], [0.02, 0.01], [0, -0.016]], 0.003, { mat: 'cloth', color: '#7a2a2a' }))
      break
    case 'scarf': {
      scarf(c, '#7a3a2a')
      break
    }
    case 'headband': {
      const H = A.head
      const Y = H.Y
      lay(sink, H, { mat: 'knit', col: '#e8e8e8', y0: Y(1.706), y1: Y(1.73), off: (H.hairTop || 0) * 0.6 + 0.004, hemLo: { t: 0.001, h: 0.004 }, hemHi: { t: 0.001, h: 0.004 }, cols: 34, dy: 0.006, shell: false }, res)
      break
    }
    case 'bandana':
      hat(c, { kind: 'bandana', color: '#a82a2a' })
      break
    case 'rag':
      b.rigid('hips')
      onSurf(b, T, 0.93, -0.07, -1, 0.004, () => b.box(0.05, 0.16, 0.004, { mat: 'cloth', color: '#a82a2a', y: -0.06, rz: 0.15 }))
      break
    case 'pens':
      b.rigid('chest')
      for (let i = 0; i < 3; i++) onSurf(b, T, 1.355, 0.06 + i * 0.012, 1, 0.006, () => b.cyl(0.0035, 0.0035, 0.06, { mat: 'plastic', color: ['#1a3a8a', '#1a1a1a', '#a82a2a'][i] }))
      break
    case 'pencil': {
      const H = A.head
      const R = H.at(H.Y(1.665), {})
      b.rigid('head')
      b.cyl(0.0035, 0.0035, 0.08, { mat: 'plain', color: '#e8b830', x: R.w + 0.012, y: H.Y(1.672), z: R.z + 0.005, rx: PI / 2, rz: 0.2 })
      break
    }
    case 'wrench':
      b.rigid('thighR')
      onSurf(b, A.legR, 0.7, 0.07, 1, 0.014, () => b.box(0.014, 0.2, 0.008, { mat: 'steel', color: '#a8a8a8', y: -0.03 }))
      break
    case 'backpackSmall':
      backpack(c, false)
      break
  }
}
function backpack(c, large) {
  const { b, A } = c
  const T = A.torso
  const h = large ? 0.46 : 0.33
  const col = large ? '#4a5038' : '#3a4a6a'
  const yc = large ? 1.2 : 1.27
  const back = T.surf(yc, 0, -1, 0)
  const d = large ? 0.16 : 0.12
  b.rigid('chest')
  const z = back.p[2] - d / 2 + 0.004
  b.box(0.28, h, d, { mat: 'cloth', color: col, x: 0, y: yc, z, r: 0.045 })
  b.box(0.27, 0.07, d + 0.012, { mat: 'cloth', color: tint(col, 0.9), x: 0, y: yc + h / 2 - 0.03, z: z + 0.002, r: 0.03 })
  b.box(0.2, h * 0.4, 0.05, { mat: 'cloth', color: tint(col, 0.88), x: 0, y: yc - h * 0.18, z: z - d / 2 - 0.018, r: 0.018 })
  for (const sx of [1, -1]) b.box(0.05, h * 0.5, 0.06, { mat: 'cloth', color: tint(col, 0.92), x: sx * 0.15, y: yc - 0.04, z, r: 0.015 })
  b.box(0.04, 0.012, 0.012, { mat: 'steel', color: '#9a9a9a', x: 0, y: yc + h / 2 - 0.06, z: z + d / 2 + 0.004 })
  if (large) {
    b.cyl(0.055, 0.055, 0.32, { mat: 'cloth', color: '#6a5a3a', x: 0, y: yc + h / 2 + 0.04, z, rz: PI / 2, seg: 14 })
    for (const sx of [1, -1]) b.cyl(0.058, 0.058, 0.012, { mat: 'leather', color: '#2a2018', x: sx * 0.1, y: yc + h / 2 + 0.04, z, rz: PI / 2, seg: 14 })
  }
  for (const sx of [1, -1]) strap(b, along(T, [[yc + h / 2 - 0.08, sx * 0.08, -1], [1.44, sx * 0.09, -1], [sx * 0.1], [1.43, sx * 0.09, 1], [1.3, sx * 0.1, 1], [1.16, sx * 0.13, 1]], 0.005), 0.04, 0.006, { mat: 'cloth', color: tint(col, 0.75) })
}
function armor(c, kind) {
  const { b, A, sink, res } = c
  const T = A.torso
  if (kind === 'padded') {
    // a zip up the front and a collar turned up
    b.rigid('spine')
    strap(b, [0.98, 1.08, 1.18, 1.28, 1.38, 1.45].map((y) => sp(T, y, 0, 1, 0.002)), 0.008, 0.003, { mat: 'steel', color: '#9a9a96' })
    return
  }
  if (kind === 'jacket') {
    b.rigid('spine')
    const pts = [1.0, 1.1, 1.2, 1.3, 1.42].map((y) => sp(T, y, 0.02, 1, 0.002))
    strap(b, pts, 0.006, 0.003, { mat: 'steel', color: '#8a8a86' })
    b.rigid('chest')
    for (const sx of [1, -1]) strap(b, [topPt(T, 1.482, sx * 0.065, 0.004), sp(T, 1.42, sx * 0.07, 1, 0.004), sp(T, 1.36, sx * 0.04, 1, 0.004)], 0.05, 0.005, { mat: 'leather', color: '#2e2016' })
    return
  }
  if (kind === 'vest' || kind === 'military') {
    const vc = kind === 'vest' ? '#2a3028' : '#4e5438'
    const base = (y) => T.shellAt(y)
    for (const side of [1, -1]) {
      lay(sink, T, { mat: kind === 'military' ? 'camo' : 'cloth', col: fabric(vc, { dirt: 0.25, seed: c.sd + 17 }), y0: 1.06, y1: side > 0 ? 1.41 : 1.44, th0: side > 0 ? PI / 2 - 1.18 : -PI / 2 - 1.18, th1: side > 0 ? PI / 2 + 1.18 : -PI / 2 + 1.18, off: (y) => base(y) + 0.026, hemLo: { t: 0.004, h: 0.012 }, hemHi: { t: 0.004, h: 0.012 }, cols: 22, dy: 0.016, shell: false }, res)
    }
    T.shells.push({ y0: 1.06, y1: 1.44, side: null, off: (y) => base(y) + 0.03 })
    b.rigid('chest')
    for (const sx of [1, -1]) strap(b, [sp(T, 1.4, sx * 0.08, 1, 0.002), topPt(T, 1.47, sx * 0.11, 0.012), sp(T, 1.42, sx * 0.08, -1, 0.002)], 0.05, 0.012, { mat: 'cloth', color: tint(vc, 0.9) })
    b.rigid('spine')
    for (const x of [-0.1, 0, 0.1]) onSurf(b, T, 1.14, x, 1, 0.016, () => {
      b.box(0.064, 0.085, 0.034, { mat: 'cloth', color: tint(vc, 0.86), r: 0.006 })
      b.box(0.066, 0.026, 0.038, { mat: 'cloth', color: tint(vc, 0.78), y: 0.036, r: 0.005 })
    })
    if (kind === 'military') {
      b.rigid('chest')
      onSurf(b, T, 1.33, 0.09, 1, 0.014, () => b.box(0.06, 0.08, 0.03, { mat: 'cloth', color: tint(vc, 0.8), r: 0.006 }))
      if (!c.spec.outfit?.hat) hat(c, { kind: 'helmet', color: '#4e5438' })
      for (const side of ['L', 'R']) {
        const p = side === 'L' ? A.legL : A.legR
        lay(sink, p, { mat: 'paint', col: '#3a3e2a', y0: 0.455, y1: 0.555, th0: PI / 2 - 1.0, th1: PI / 2 + 1.0, off: (y) => p.shellAt(y) + 0.012, hemLo: { t: 0.003, h: 0.008 }, hemHi: { t: 0.003, h: 0.008 }, cols: 12, dy: 0.012, shell: false }, res)
      }
    } else {
      b.rigid('chest')
      onSurf(b, T, 1.34, 0, 1, 0.028, () => b.box(0.13, 0.032, 0.003, { mat: 'plain', color: '#e8e8e0' }))
    }
    return
  }
  if (kind === 'riot') {
    const rc = '#1c2026'
    lay(sink, T, { mat: 'paint', col: fabric(rc, { dirt: 0.2, seed: c.sd + 19 }), y0: 1.05, y1: (th) => 1.44 + 0.02 * smooth(1.2, 2.2, af(th)), off: (y) => T.shellAt(y) + 0.03, hemLo: { t: 0.004, h: 0.012 }, hemHi: { t: 0.004, h: 0.012 }, cols: 36, dy: 0.016, shell: false }, res)
    for (const side of ['L', 'R']) {
      const a = side === 'L' ? A.armL : A.armR
      const l = side === 'L' ? A.legL : A.legR
      lay(sink, a, { mat: 'paint', col: rc, y0: 1.34, y1: a.y1, off: (y) => a.shellAt(y) + 0.02, hemLo: { t: 0.004, h: 0.01 }, capHi: true, cols: 16, dy: 0.012, shell: false }, res)
      lay(sink, a, { mat: 'paint', col: rc, y0: 0.96, y1: 1.12, th0: PI / 2 - 1.4, th1: PI / 2 + 1.4, off: (y) => a.shellAt(y) + 0.012, hemLo: { t: 0.003, h: 0.008 }, hemHi: { t: 0.003, h: 0.008 }, cols: 12, dy: 0.012, shell: false }, res)
      lay(sink, l, { mat: 'paint', col: rc, y0: 0.15, y1: 0.54, th0: PI / 2 - 1.1, th1: PI / 2 + 1.1, off: (y) => l.shellAt(y) + 0.016, hemLo: { t: 0.003, h: 0.008 }, hemHi: { t: 0.003, h: 0.008 }, cols: 12, dy: 0.016, shell: false }, res)
      lay(sink, l, { mat: 'paint', col: rc, y0: 0.6, y1: 0.82, th0: PI / 2 - 1.0, th1: PI / 2 + 1.0, off: (y) => l.shellAt(y) + 0.012, hemLo: { t: 0.003, h: 0.008 }, hemHi: { t: 0.003, h: 0.008 }, cols: 12, dy: 0.016, shell: false }, res)
    }
    const H = A.head
    lay(sink, H, { mat: 'paint', col: rc, y0: (th) => H.Y(1.64 + 0.05 * smooth(1.1, 0.5, af(th))), y1: H.y1, off: (H.hairTop || 0) * 0.6 + 0.026, hemLo: { t: 0.004, h: 0.008 }, capHi: true, cols: 36, dy: 0.008, shell: false }, res)
    b.rigid('head')
    b.sphere(0.13, { mat: 'glass', color: '#9ab0c0', x: 0, y: H.Y(1.655), z: 0.012, ts: PI * 0.36, tl: PI * 0.34, ps: PI * 0.12, pl: PI * 0.76, sx: 0.98, sz: 1.04 })
    return
  }
  if (kind === 'ghillie') {
    const cols = ['#4a5a30', '#5a5a38', '#3e4a28', '#6a6440']
    const rr = c.rnd
    for (const [p, bn, y0, y1] of [[T, 'chest', 1.1, 1.46], [T, 'spine', 0.95, 1.2], [A.armL, 'upperArmL', 1.2, 1.45], [A.armR, 'upperArmR', 1.2, 1.45], [A.legL, 'thighL', 0.55, 0.9], [A.legR, 'thighR', 0.55, 0.9]]) {
      b.rigid(bn)
      for (let i = 0; i < 16; i++) {
        const y = y0 + rr() * (y1 - y0)
        const q = p.at(y, {})
        onSurf(b, p, y, (rr() - 0.5) * q.w * 1.6, rr() < 0.5 ? 1 : -1, 0.01, () => b.box(0.02, 0.13, 0.008, { mat: 'cloth', color: cols[i % 4], y: -0.04, rz: (rr() - 0.5) * 0.8, rx: (rr() - 0.5) * 0.5 }))
      }
    }
  }
}
// What's been fitted to the armour: steel plates on the chest and back,
// quilted padding at the shoulders, scraps of camouflage.
function armorMods(c, mods) {
  const { b, A, rnd } = c
  const T = A.torso
  if (mods.includes('plates')) {
    b.rigid('chest')
    for (const side of [1, -1]) onSurf(b, T, 1.3, 0, side, 0.05, () => {
      b.box(0.2, 0.16, 0.012, { mat: 'steel', color: '#6e7276', r: 0.012 })
      for (const sx of [-0.085, 0.085]) for (const sy of [-0.065, 0.065]) b.cyl(0.006, 0.006, 0.006, { mat: 'steel', color: '#9a9ea2', x: sx, y: sy, z: 0.007, rx: Math.PI / 2 })
    })
    b.rigid('spine')
    onSurf(b, T, 1.1, 0, 1, 0.045, () => b.box(0.18, 0.1, 0.01, { mat: 'steel', color: '#62666a', r: 0.01 }))
  }
  if (mods.includes('padding')) {
    for (const [p, bn] of [[A.armL, 'upperArmL'], [A.armR, 'upperArmR']]) {
      b.rigid(bn)
      onSurf(b, p, 1.38, 0, 1, 0.022, () => {
        b.box(0.075, 0.09, 0.026, { mat: 'cloth', color: '#5a5a48', r: 0.012 })
        for (const y of [-0.02, 0.02]) b.box(0.078, 0.004, 0.028, { mat: 'cloth', color: '#3e3e30', y })
      })
    }
  }
  if (mods.includes('camo')) {
    const cols = ['#4a5a30', '#5a5a38', '#3e4a28', '#6a6440']
    for (const [p, bn, y0, y1] of [[T, 'chest', 1.3, 1.46], [A.armL, 'upperArmL', 1.3, 1.45], [A.armR, 'upperArmR', 1.3, 1.45]]) {
      b.rigid(bn)
      for (let i = 0; i < 6; i++) {
        const y = y0 + rnd() * (y1 - y0)
        const q = p.at(y, {})
        onSurf(b, p, y, (rnd() - 0.5) * q.w * 1.5, rnd() < 0.5 ? 1 : -1, 0.03, () => b.box(0.018, 0.1, 0.006, { mat: 'cloth', color: cols[i % 4], y: -0.03, rz: (rnd() - 0.5) * 0.8 }))
      }
    }
  }
}
// Gear worn where it shows: a gas mask, a helmet, goggles pushed up, field
// glasses on the chest, a torch and a radio clipped to the straps.
function gearLook(c, kind) {
  const { b, A, sink, res } = c
  const H = A.head
  const T = A.torso
  const Y = H.Y
  const ht = (H.hairTop || 0) * 0.6
  if (kind === 'gasmask') {
    lay(sink, H, { mat: 'rubber', col: '#26282a', y0: Y(1.588), y1: Y(1.702), th0: Math.PI / 2 - 1.3, th1: Math.PI / 2 + 1.3, off: 0.011, hemLo: { t: 0.004, h: 0.008 }, hemHi: { t: 0.004, h: 0.008 }, cols: 22, dy: 0.008, shell: false }, res)
    lay(sink, H, { mat: 'rubber', col: '#1c1d1e', y0: Y(1.684), y1: Y(1.702), off: ht + 0.007, cols: 30, dy: 0.008, shell: false }, res)
    b.rigid('head')
    for (const sx of [1, -1]) onSurf(b, H, Y(1.668), sx * 0.034, 1, 0.016, () => {
      b.cyl(0.021, 0.021, 0.012, { mat: 'glass', color: '#5a7080', rx: Math.PI / 2, seg: 14 })
      b.torus(0.021, 0.004, { mat: 'rubber', color: '#141516', rs: 5, ts2: 16 })
    })
    onSurf(b, H, Y(1.604), 0, 1, 0.018, () => {
      b.cyl(0.026, 0.029, 0.05, { mat: 'metal', color: '#4a4e44', rx: Math.PI / 2, z: 0.026, seg: 14 })
      b.cyl(0.03, 0.03, 0.008, { mat: 'metal', color: '#3a3e36', rx: Math.PI / 2, z: 0.052, seg: 14 })
    })
    return
  }
  if (kind === 'helmet') {
    if (!c.spec.outfit?.hat) hat(c, { kind: 'helmet', color: '#2e3236' })
    return
  }
  if (kind === 'nvg') {
    b.rigid('head')
    onSurf(b, H, Y(1.735), 0, 1, ht + 0.02, () => {
      b.box(0.05, 0.026, 0.03, { mat: 'paint', color: '#1e2220', r: 0.006 })
      for (const sx of [-0.022, 0.022]) b.cyl(0.013, 0.015, 0.05, { mat: 'paint', color: '#262a28', x: sx, y: 0.012, z: 0.03, rx: Math.PI / 2 - 0.6, seg: 10 })
    })
    lay(sink, H, { mat: 'cloth', col: '#1e2220', y0: Y(1.715), y1: Y(1.73), off: ht + 0.008, cols: 30, dy: 0.008, shell: false }, res)
    return
  }
  b.rigid('chest')
  if (kind === 'binoculars') {
    onSurf(b, T, 1.28, 0, 1, 0.045, () => {
      for (const sx of [-0.03, 0.03]) b.cyl(0.022, 0.024, 0.1, { mat: 'rubber', color: '#1e1f20', x: sx, seg: 12 })
      b.box(0.04, 0.03, 0.02, { mat: 'paint', color: '#2a2b2c', y: 0.03 })
    })
    for (const sx of [1, -1]) strap(b, [sp(T, 1.32, sx * 0.05, 1, 0.03), topPt(T, 1.47, sx * 0.05, 0.01), sp(T, 1.42, sx * 0.05, -1, 0.004)], 0.008, 0.002, { mat: 'cloth', color: '#1a1a1a' })
  } else if (kind === 'torch') {
    onSurf(b, T, 1.37, -0.09, 1, 0.022, () => {
      b.cyl(0.013, 0.017, 0.11, { mat: 'metal', color: '#2a2a2c', rx: -0.3, seg: 10 })
      b.cyl(0.018, 0.018, 0.006, { mat: 'glass', color: '#f0ead0', y: 0.056, z: -0.017, rx: -0.3 })
    })
  } else if (kind === 'walkie') {
    onSurf(b, T, 1.36, 0.09, 1, 0.02, () => {
      b.box(0.045, 0.085, 0.026, { mat: 'paint', color: '#1e2022', r: 0.006 })
      b.cyl(0.004, 0.004, 0.08, { mat: 'rubber', color: '#141414', x: 0.013, y: 0.08 })
      b.box(0.03, 0.02, 0.004, { mat: 'glass', color: '#6a8a6a', y: 0.018, z: 0.014 })
    })
  }
}
