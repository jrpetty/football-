// First-person hands and forearms, cut from the same human figure as the
// people in camp. The hand is refined to double detail, its fingers are told
// apart, and each one closes joint by joint until it meets what it holds, so
// the same hand fits a bat, a pistol grip or a rifle's fore-end. Work gloves
// (cut off at the fingers) and the outfit's own sleeve go on top.
//
// Hand space (a right hand): origin at the wrist, fingers along -y, palm to
// +x, thumb side +z. A left hand is the same one mirrored in x.
import * as THREE from 'three'
import { human } from './human.js'
import { BIND, fbm3, vn3 } from './body.js'
import { texScale } from '../render/materials.js'

const V = (x, y, z) => new THREE.Vector3(x, y, z)
const smooth = (a, b, x) => {
  const t = Math.max(0, Math.min(1, (x - a) / (b - a)))
  return t * t * (3 - 2 * t)
}
const lerp = (a, b, t) => a + (b - a) * t

// ---------------------------------------------------------------- the mesh
// One pass of Loop subdivision; A holds `w` numbers per vertex.
function refine(A, w, tri) {
  const n = A.length / w
  const edge = new Map()
  const nb = Array.from({ length: n }, () => new Set())
  const key = (a, b) => (a < b ? a * n + b : b * n + a)
  const put = (a, b, c) => {
    const k = key(a, b)
    const e = edge.get(k)
    if (e) e.o.push(c)
    else edge.set(k, { a, b, o: [c], i: 0 })
    nb[a].add(b)
    nb[b].add(a)
  }
  for (let t = 0; t < tri.length; t += 3) {
    put(tri[t], tri[t + 1], tri[t + 2])
    put(tri[t + 1], tri[t + 2], tri[t])
    put(tri[t + 2], tri[t], tri[t + 1])
  }
  const rim = new Set()
  for (const e of edge.values()) if (e.o.length < 2) rim.add(e.a).add(e.b)
  const out = new Array((n + edge.size) * w)
  for (let v = 0; v < n; v++) {
    const N = nb[v].size
    const B = rim.has(v) || !N ? 0 : N === 3 ? 3 / 16 : 3 / (8 * N)
    for (let k = 0; k < w; k++) {
      let s = 0
      if (B) for (const q of nb[v]) s += A[q * w + k]
      out[v * w + k] = A[v * w + k] * (1 - N * B) + s * B
    }
  }
  let i = n
  for (const e of edge.values()) {
    e.i = i
    const two = e.o.length === 2
    for (let k = 0; k < w; k++) out[i * w + k] = two ? (A[e.a * w + k] + A[e.b * w + k]) * 0.375 + (A[e.o[0] * w + k] + A[e.o[1] * w + k]) * 0.125 : (A[e.a * w + k] + A[e.b * w + k]) / 2
    i++
  }
  const T = []
  for (let t = 0; t < tri.length; t += 3) {
    const [a, b, c] = [tri[t], tri[t + 1], tri[t + 2]]
    const x = edge.get(key(a, b)).i, y = edge.get(key(b, c)).i, z = edge.get(key(c, a)).i
    T.push(a, x, z, x, b, y, z, y, c, x, y, z)
  }
  return [out, T]
}

const bases = {}
// The hand and arm of a man or a woman: vertices, triangles, and which
// finger each vertex belongs to and how far along it.
function base(fem) {
  if (bases[fem]) return bases[fem]
  const H = human({ seed: 11, female: !!fem, skin: '#d39d76' }, 0)
  const D = H.D, G = D.get, n = D.nv + D.nt
  const O = new THREE.Vector3().setFromMatrixPosition(BIND[13])
  const wOf = (v, ...bs) => {
    let s = 0
    for (let k = 0; k < 4; k++) if (bs.includes(G.wi[k * n + v])) s += G.ww[k * n + v] / 255
    return s
  }
  // welded vertices of the right arm: x y z, thumb weight, light
  const W = 5
  let A = []
  let T = []
  const map = new Map()
  const at = (i) => {
    const r = G.rep[i]
    let v = map.get(r)
    if (v === undefined) {
      map.set(r, (v = map.size))
      A.push(H.P[r * 3] - O.x, H.P[r * 3 + 1] - O.y, H.P[r * 3 + 2] - O.z, wOf(r, 26), G.ao[r] / 255)
    }
    return v
  }
  const inArm = (i) => wOf(G.rep[i], 12, 13, 24, 25, 26) > 0.02 || (wOf(G.rep[i], 11) > 0.6 && H.P[G.rep[i] * 3 + 1] < O.y + 0.36)
  const tri = H.L.tri
  for (let t = 0; t < tri.length; t += 3) if (inArm(tri[t]) && inArm(tri[t + 1]) && inArm(tri[t + 2])) T.push(at(tri[t]), at(tri[t + 1]), at(tri[t + 2]))
  // only the hand needs the finer mesh, but one mesh keeps it watertight
  ;[A, T] = refine(A, W, T)
  const nv = A.length / W
  const P = new Float32Array(nv * 3)
  const th = new Float32Array(nv)
  const ao = new Float32Array(nv)
  for (let i = 0; i < nv; i++) {
    P.set([A[i * W], A[i * W + 1], A[i * W + 2]], i * 3)
    th[i] = A[i * W + 3]
    ao[i] = A[i * W + 4]
  }
  // ---- the four fingers: loose pieces once the hand is cut below the webs
  const nb = Array.from({ length: nv }, () => [])
  for (let t = 0; t < T.length; t += 3) for (const [a, b] of [[0, 1], [1, 2], [2, 0]]) {
    nb[T[t + a]].push(T[t + b])
    nb[T[t + b]].push(T[t + a])
  }
  const pieces = (y0) => {
    const id = new Int8Array(nv).fill(-1)
    const out = []
    for (let s = 0; s < nv; s++) {
      if (id[s] >= 0 || th[s] > 0.3 || P[s * 3 + 1] > y0) continue
      const L = [s]
      id[s] = 1
      for (let q = 0; q < L.length; q++) for (const u of nb[L[q]]) if (id[u] < 0 && th[u] <= 0.3 && P[u * 3 + 1] <= y0) {
        id[u] = 1
        L.push(u)
      }
      if (L.length > 24) out.push(L)
    }
    return out
  }
  let cutY = -0.104
  let F = pieces(cutY)
  while (F.length !== 4 && cutY > -0.15) F = pieces((cutY -= 0.002))
  const mid = (L) => L.reduce((s, v) => s + P[v * 3 + 2], 0) / L.length
  F.sort((a, b) => mid(b) - mid(a)) // index first
  const fingers = F.map((L) => {
    // the axis: from the middle of the top slice to the tip
    const ys = L.map((v) => P[v * 3 + 1])
    const lo = Math.min(...ys)
    const c = (y, h) => {
      const s = V(0, 0, 0)
      let k = 0
      for (const v of L) if (Math.abs(P[v * 3 + 1] - y) < h) {
        s.add(V(P[v * 3], P[v * 3 + 1], P[v * 3 + 2]))
        k++
      }
      return s.multiplyScalar(1 / Math.max(1, k))
    }
    const top = c(cutY - 0.006, 0.006)
    const tip = c(lo, 0.006)
    const midp = c((cutY + lo) / 2, 0.006)
    // the knuckle sits well above the web
    const up = top.clone().sub(midp).normalize()
    const k0 = top.clone().addScaledVector(up, 0.026)
    const len = k0.distanceTo(top) + top.distanceTo(midp) + midp.distanceTo(tip)
    const p1 = top.clone().lerp(midp, 0.35)
    const p2 = midp.clone().lerp(tip, 0.42)
    // thickness half way
    let r = 0, m = 0
    for (const v of L) if (Math.abs(P[v * 3 + 1] - midp.y) < 0.008) {
      r += Math.hypot(P[v * 3] - midp.x, P[v * 3 + 2] - midp.z)
      m++
    }
    return { J: [k0, p1, p2, tip], len, r: r / Math.max(1, m) }
  })
  const fw = new Float32Array(nv * 4) // weight to each finger
  for (let i = 0; i < nv; i++) {
    const y = P[i * 3 + 1], z = P[i * 3 + 2]
    if (y > -0.05 || th[i] > 0.5) continue
    let s = 0
    for (let f = 0; f < 4; f++) {
      const J = fingers[f].J
      const t = Math.max(0, Math.min(1, (y - J[0].y) / (J[3].y - J[0].y)))
      const d = Math.abs(z - lerp(J[0].z, J[3].z, t))
      fw[i * 4 + f] = 1 / (d + 0.0015) ** 5
      s += fw[i * 4 + f]
    }
    for (let f = 0; f < 4; f++) fw[i * 4 + f] /= s
  }
  F.forEach((L, f) => {
    for (const v of L) for (let k = 0; k < 4; k++) fw[v * 4 + k] = k === f ? 1 : 0
  })
  // ---- the thumb
  let tip = 0
  const cmc = V(0.006, -0.026, 0.026)
  let best = 0
  for (let i = 0; i < nv; i++) if (th[i] > 0.7) {
    const d = V(P[i * 3], P[i * 3 + 1], P[i * 3 + 2]).distanceTo(cmc)
    if (d > best) {
      best = d
      tip = i
    }
  }
  const tp = V(P[tip * 3], P[tip * 3 + 1], P[tip * 3 + 2])
  const slice = (t) => {
    const s = V(0, 0, 0)
    let k = 0
    const d = tp.clone().sub(cmc)
    const L = d.length()
    d.normalize()
    for (let i = 0; i < nv; i++) if (th[i] > 0.5) {
      const p = V(P[i * 3], P[i * 3 + 1], P[i * 3 + 2])
      if (Math.abs(p.clone().sub(cmc).dot(d) - t * L) < 0.007) {
        s.add(p)
        k++
      }
    }
    return k ? s.multiplyScalar(1 / k) : cmc.clone().lerp(tp, t)
  }
  const thumb = { J: [cmc, slice(0.5), slice(0.76), slice(0.97)], r: 0.0098 }
  // ---- the palm's surface under the fingers' roots
  let palm = 0
  for (let i = 0; i < nv; i++) {
    const [x, y, z] = [P[i * 3], P[i * 3 + 1], P[i * 3 + 2]]
    if (th[i] < 0.2 && Math.abs(y + 0.074) < 0.014 && Math.abs(z) < 0.03) palm = Math.max(palm, x)
  }
  return (bases[fem] = { P, T, nv, th, ao, fw, fingers, thumb, palm, cutY })
}

// ---------------------------------------------------------------- closing
const Z = V(0, 0, 1)
// what is held, in hand space: a bar along A through C, oval in section
// (ax towards the palm, ay along the fingers)
function bar(C, A, ax, ay) {
  const u = V(1, 0, 0).addScaledVector(A, -A.x).normalize()
  const v = V().crossVectors(A, u)
  const d = V()
  return (p) => {
    d.copy(p).sub(C)
    const x = d.dot(u), y = d.dot(v)
    const k = Math.hypot(x / ax, y / ay)
    const l = Math.hypot(x, y)
    return k < 1e-5 ? -ax : l - l / k
  }
}
const seg = (a, b, f, k = 6) => {
  let m = 9
  for (let i = 1; i <= k; i++) m = Math.min(m, f(a.clone().lerp(b, i / k)))
  return m
}
const rotAt = (c, q) => new THREE.Matrix4().makeTranslation(c.x, c.y, c.z).multiply(new THREE.Matrix4().makeRotationFromQuaternion(q)).multiply(new THREE.Matrix4().makeTranslation(-c.x, -c.y, -c.z))
const Q = (ax, a) => new THREE.Quaternion().setFromAxisAngle(ax, a)

// matrices of a finger's three joints for its three bends (and a sideways lean)
function chain(J, b, lean = 0, axis = Z) {
  const M1 = rotAt(J[0], Q(axis, b[0]).multiply(Q(V(1, 0, 0), lean)))
  const M2 = M1.clone().multiply(rotAt(J[1], Q(axis, b[1])))
  const M3 = M2.clone().multiply(rotAt(J[2], Q(axis, b[2])))
  return [M1, M2, M3]
}
// fingers that spread at rest come together as they close
const gather = (F) => Math.atan2(F.J[3].z - F.J[0].z, F.J[0].y - F.J[3].y) * 0.85
function closeFinger(F, dist, max = [1.6, 1.8, 1.15]) {
  const b = [-0.06, 0.12, 0.08]
  const st = 0.035
  for (let k = 0; k < 3; k++) while (b[k] < max[k]) {
    b[k] += st
    const M = chain(F.J, b, gather(F))
    const a = F.J[k].clone().applyMatrix4(M[k])
    const c = F.J[k + 1].clone().applyMatrix4(M[k])
    const r = F.r * [1, 0.94, 0.86][k]
    // the joint beyond bends over it: leave room there
    if (seg(a, c, dist) < r) {
      b[k] -= st
      break
    }
  }
  return b
}
// the trigger finger, straight along the frame then crooked on to the trigger
function pointFinger(F, to, dist) {
  let best = null, bc = 9
  for (let a = -0.1; a < 1.3; a += 0.06) for (let c = 0.05; c < 1.7; c += 0.07) for (const l of [-0.3, -0.2, -0.1, 0, 0.1]) {
    const b = [a, c, c * 0.55]
    const M = chain(F.J, b, l)
    const t = F.J[3].clone().applyMatrix4(M[2])
    const k = t.distanceTo(to) + Math.max(0, F.r * 0.8 - seg(F.J[1].clone().applyMatrix4(M[1]), F.J[2].clone().applyMatrix4(M[1]), dist)) * 0.6 + Math.abs(l) * 0.006
    if (k < bc) {
      bc = k
      best = { b, l }
    }
  }
  return best
}
function thumbChain(T, a) {
  const dir = T.J[3].clone().sub(T.J[1]).normalize()
  const pad = V(0.62, 0, -0.78)
  pad.addScaledVector(dir, -pad.dot(dir)).normalize()
  const ax = V().crossVectors(dir, pad).normalize()
  const M1 = rotAt(T.J[0], Q(V(0, 1, 0), a[0]).multiply(Q(Z, a[1])).multiply(Q(V(1, 0, 0), a[2])))
  const M2 = M1.clone().multiply(rotAt(T.J[1], Q(ax, a[3])))
  const M3 = M2.clone().multiply(rotAt(T.J[2], Q(ax, a[4])))
  return [M1, M2, M3]
}
function closeThumb(T, to, dist, fingers) {
  const lim = [[-0.5, 1.5], [-0.7, 0.9], [-0.7, 0.6], [-0.1, 0.9], [-0.15, 1.1]]
  const pts = (a) => {
    const M = thumbChain(T, a)
    return [T.J[1].clone().applyMatrix4(M[0]), T.J[2].clone().applyMatrix4(M[1]), T.J[3].clone().applyMatrix4(M[2])]
  }
  const cost = (a) => {
    const p = pts(a)
    let c = p[2].distanceTo(to) * 1.0
    const inBar = (x, y, r) => Math.max(0, r - seg(x, y, dist, 4))
    c += inBar(p[0], p[1], T.r) * 4 + inBar(p[1], p[2], T.r * 0.9) * 4
    // not through the fingers either
    for (const f of fingers) for (let i = 0; i < f.length - 1; i++) for (let k = 0; k <= 3; k++) {
      const q = f[i].clone().lerp(f[i + 1], k / 3)
      for (let j = 0; j <= 4; j++) c += Math.max(0, 0.0165 - q.distanceTo(p[1].clone().lerp(p[2], j / 4))) * 0.7
    }
    for (let i = 0; i < 5; i++) c += a[i] * a[i] * 0.0015
    return c
  }
  let a = [0.5, 0, 0, 0.25, 0.25]
  let c = cost(a)
  for (let st = 0.32; st > 0.02; st *= 0.6) for (let it = 0; it < 5; it++) {
    let moved = false
    for (let i = 0; i < 5; i++) for (const s of [st, -st]) {
      const t = a.slice()
      t[i] = Math.max(lim[i][0], Math.min(lim[i][1], t[i] + s))
      const k = cost(t)
      if (k < c) {
        c = k
        a = t
        moved = true
      }
    }
    if (!moved) break
  }
  return a
}

// ---------------------------------------------------------------- the arm
// Build one arm into `b` (rig space). side: 1 right, -1 left.
// o: { at: point on the handle's middle, axis: along the handle, f: which way
//      the fingers point, elbow, r: [rx, ry] half sizes, c: where along the
//      palm the handle lies, trigger: point (rig space), thumb: 'wrap'|'fwd' }
export function arm(b, side, o, look) {
  const B = base(look.female ? 1 : 0)
  const grow = look.female ? 0.95 : 1.02
  // hand space (mirrored for a left hand) to rig space
  const fdir = o.f.clone().normalize()
  const t = o.axis.clone().normalize()
  t.addScaledVector(fdir, -t.dot(fdir)).normalize()
  const hy = fdir.clone().negate()
  const hx = V().crossVectors(hy, t)
  const R = new THREE.Matrix4().makeBasis(hx.clone().multiplyScalar(side), hy, t)
  const Ri = R.clone().transpose()
  const [rx, ry] = o.r
  const C = V(B.palm + rx / grow - 0.002, o.c ?? -0.078, o.cz ?? 0)
  const A = o.axis.clone().normalize().transformDirection(Ri)
  const dist = bar(C, A, rx / grow, ry / grow)
  const toHand = (p) => p.clone().sub(o.at).applyMatrix4(Ri).multiplyScalar(1 / grow).add(C)
  const M = new THREE.Matrix4().makeTranslation(o.at.x, o.at.y, o.at.z).multiply(R).multiply(new THREE.Matrix4().makeScale(grow, grow, grow)).multiply(new THREE.Matrix4().makeTranslation(-C.x, -C.y, -C.z))

  // ---- close the hand
  const bends = B.fingers.map((F, i) => {
    if (i === 0 && o.trigger) return pointFinger(F, toHand(o.trigger), dist)
    if (o.fist) return { b: [1.35, 1.72, 0.95], l: gather(F) }
    return { b: closeFinger(F, dist), l: gather(F) }
  })
  const FM = B.fingers.map((F, i) => chain(F.J, bends[i].b, bends[i].l))
  const lines = B.fingers.map((F, i) => [F.J[1].clone().applyMatrix4(FM[i][0]), F.J[2].clone().applyMatrix4(FM[i][1]), F.J[3].clone().applyMatrix4(FM[i][2])])
  const far = rx / grow + 0.011
  const to = o.thumbTo
    ? toHand(o.thumbTo)
    : o.fist
      ? lines[1][0].clone().add(V(0.012, -0.006, 0.002))
      : o.thumb === 'fwd'
        ? C.clone().add(V(far, -0.034, 0)).addScaledVector(A, 0.03)
        : C.clone().add(V(far * 0.9, -ry / grow - 0.006, 0)).addScaledVector(A, 0.034)
  const TM = thumbChain(B.thumb, closeThumb(B.thumb, to, dist, lines))

  // ---- the wrist turns between the hand and the arm behind it
  const wrist = V(0, 0, 0).applyMatrix4(M)
  const back = o.elbow.clone().sub(wrist).normalize().transformDirection(Ri)
  const qA = new THREE.Quaternion().setFromUnitVectors(V(0, 1, 0), back)
  const qI = new THREE.Quaternion()

  // ---- pose every vertex
  const { P, nv } = B
  const X = new Float32Array(nv * 3)
  const p = V(), q = V(), acc = V(), qq = new THREE.Quaternion()
  // how far along its chain a vertex is, as weights of the three joints
  const joint = (J, p, w) => {
    const d1 = J[1].clone().sub(J[0]).normalize(), d2 = J[2].clone().sub(J[1]).normalize()
    const bi = d1.clone().add(d2).normalize(), bj = d2.clone().add(J[3].clone().sub(J[2]).normalize()).normalize()
    const a = p.clone().sub(J[0]).dot(d1), c = p.clone().sub(J[1]).dot(bi), e = p.clone().sub(J[2]).dot(bj)
    w[0] = smooth(-0.013, 0.011, a)
    w[1] = smooth(-0.007, 0.007, c)
    w[2] = smooth(-0.006, 0.006, e)
  }
  const w3 = [0, 0, 0]
  const blend = (Ms, w, src, out) => {
    // still, then each joint in turn
    const k = [1 - w[0], w[0] * (1 - w[1]), w[0] * w[1] * (1 - w[2]), w[0] * w[1] * w[2]]
    out.set(0, 0, 0).addScaledVector(src, k[0])
    for (let i = 0; i < 3; i++) if (k[i + 1] > 1e-4) out.addScaledVector(q.copy(src).applyMatrix4(Ms[i]), k[i + 1])
    return out
  }
  const tmp = V()
  for (let i = 0; i < nv; i++) {
    p.set(P[i * 3], P[i * 3 + 1], P[i * 3 + 2])
    acc.copy(p)
    if (B.th[i] > 0.01) {
      const J = B.thumb.J
      joint(J, p, w3)
      w3[0] = B.th[i]
      blend(TM, w3, p, acc)
    } else if (p.y < -0.05) {
      acc.set(0, 0, 0)
      for (let f = 0; f < 4; f++) {
        const k = B.fw[i * 4 + f]
        if (k < 1e-3) continue
        joint(B.fingers[f].J, p, w3)
        acc.addScaledVector(blend(FM[f], w3, p, tmp), k)
      }
    }
    const aw = smooth(-0.026, 0.03, p.y)
    if (aw > 0) {
      // the arm: bent at the wrist, a little fuller than the hand's wrist
      qq.copy(qI).slerp(qA, aw)
      acc.applyQuaternion(qq)
    }
    X.set([acc.x, acc.y, acc.z], i * 3)
  }
  const N = norms(X, B.T, nv)

  // ---- skin, glove and sleeve
  const flip = side < 0
  const skinHex = new THREE.Color(look.skin)
  const c = new THREE.Color()
  const red = new THREE.Color('#b0543e'), pale = new THREE.Color('#f2c4a4')
  const glove = look.gloves ? new THREE.Color(look.gloves) : null
  const top = look.top || {}
  const long = top.sleeves === 'long'
  const sleeveY = long ? (top.rolled ? 0.13 : 0.036) : 0.9
  // how far inside the glove a vertex is (0 at its edges)
  const gf = new Float32Array(nv)
  const along = (J, p) => {
    const d = J[1].clone().sub(J[0])
    return p.clone().sub(J[0]).dot(d) / d.lengthSq()
  }
  for (let i = 0; i < nv; i++) {
    p.set(P[i * 3], P[i * 3 + 1], P[i * 3 + 2])
    let g = 0.03 - p.y
    if (B.th[i] > 0.4) g = Math.min(g, (0.95 - along(B.thumb.J, p)) * 0.045)
    else if (p.y < B.cutY - 0.002) {
      let f = 0
      for (let k = 1; k < 4; k++) if (B.fw[i * 4 + k] > B.fw[i * 4 + f]) f = k
      g = Math.min(g, (0.96 - along(B.fingers[f].J, p)) * 0.045)
    }
    gf[i] = glove ? g : -1
  }
  const uvS = 1 / texScale('skin')
  const skinCol = (i, x, y, z) => {
    c.copy(skinHex)
    c.multiplyScalar(0.96 + vn3(x * 60, y * 60, z * 60) * 0.08)
    // knuckles, finger ends and the palm run redder; the palm paler
    let kn = 0
    if (y < -0.05) for (const F of B.fingers) for (let k = 0; k < 4; k++) kn = Math.max(kn, 1 - Math.hypot(x - F.J[k].x, y - F.J[k].y, z - F.J[k].z) / 0.013)
    for (let k = 1; k < 4; k++) kn = Math.max(kn, 1 - B.thumb.J[k].distanceTo(q.set(x, y, z)) / 0.014)
    c.lerp(red, Math.max(0, kn) * 0.16)
    if (y < 0) c.lerp(pale, smooth(0.006, 0.02, x) * 0.16)
    // the fine creases of the joints and dirt worked into them
    const d = fbm3(x * 45 + 3, y * 45, z * 45)
    c.multiplyScalar(1 - smooth(0.55, 0.75, d) * 0.12 - Math.max(0, kn) * 0.05)
  }
  const emit = (mat, idx, src, pos, nor, col, us, planar) => {
    const n = src.length / 3
    const g = new THREE.BufferGeometry()
    const uv = new Float32Array(n * 2)
    const cc = new Float32Array(n * 3)
    for (let i = 0; i < n; i++) {
      const a = src[i * 3], e = src[i * 3 + 1], t = src[i * 3 + 2]
      const x = lerp(P[a * 3], P[e * 3], t), y = lerp(P[a * 3 + 1], P[e * 3 + 1], t), z = lerp(P[a * 3 + 2], P[e * 3 + 2], t)
      uv[i * 2] = (planar ? z + x * 0.7 : z + x * 0.7) * us
      uv[i * 2 + 1] = y * us
      col(t < 0.5 ? a : e, x, y, z, i)
      const s = 0.55 + 0.45 * lerp(B.ao[a], B.ao[e], t)
      cc.set([c.r * s, c.g * s, c.b * s], i * 3)
    }
    g.setAttribute('position', new THREE.BufferAttribute(pos, 3))
    g.setAttribute('normal', new THREE.BufferAttribute(nor, 3))
    g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
    g.setAttribute('color', new THREE.BufferAttribute(cc, 3))
    g.setIndex(flip ? idx.map((_, i) => idx[i % 3 === 0 ? i : i % 3 === 1 ? i + 1 : i - 1]) : idx)
    b.stack.push(b.top.clone().multiply(M))
    b.add(g, { mat, keepColor: true, shadow: false })
    b.pop()
  }
  const at3 = (src, i, F, lift) => {
    const a = src[i * 3], e = src[i * 3 + 1], t = src[i * 3 + 2]
    const o3 = [0, 0, 0]
    for (let k = 0; k < 3; k++) o3[k] = lerp(F[a * 3 + k], F[e * 3 + k], t) + (lift ? lerp(N[a * 3 + k], N[e * 3 + k], t) * lift : 0)
    return o3
  }
  const lay = (mat, f, lift, col, us) => {
    const S = clip(B.T, f)
    if (!S.idx.length) return S
    const n = S.src.length / 3
    const pos = new Float32Array(n * 3), nor = new Float32Array(n * 3)
    for (let i = 0; i < n; i++) {
      const ff = lerp(f[S.src[i * 3]], f[S.src[i * 3 + 1]], S.src[i * 3 + 2])
      pos.set(at3(S.src, i, X, lift ? lift(ff) : 0), i * 3)
      nor.set(at3(S.src, i, N, 0), i * 3)
    }
    emit(mat, S.idx, S.src, pos, nor, col, us)
    return S
  }
  // bare skin wherever the glove and sleeve leave it showing
  const bare = new Float32Array(nv)
  for (let i = 0; i < nv; i++) bare[i] = Math.min(glove ? 0.004 - gf[i] : 1, sleeveY + 0.03 - P[i * 3 + 1])
  lay('skin', bare, null, skinCol, uvS)
  if (glove) {
    const lift = (f) => 0.0013 + 0.0011 * (1 - smooth(0.0015, 0.005, f))
    const dark = glove.clone().multiplyScalar(0.62)
    const S = lay('leather', gf, lift, (i, x, y, z) => {
      c.copy(glove)
      // worn pale over the knuckles and the palm, stitched at the edges
      let kn = 0
      for (const F of B.fingers) kn = Math.max(kn, 1 - Math.hypot(x - F.J[0].x + 0.012, y - F.J[0].y, z - F.J[0].z) / 0.02)
      const w = fbm3(x * 50, y * 50, z * 50 + 5)
      c.lerp(pale, Math.max(0, kn) * 0.16 + smooth(0.55, 0.75, w) * 0.08)
      c.multiplyScalar(0.86 + w * 0.3)
      const e = gf[i]
      if (e < 0.005 && e > 0.0022) c.lerp(dark, 0.7)
    }, 3.2 / texScale('leather'))
    // the leather's cut edge turned down to the skin
    const src = [], pos = [], nor = [], idx = []
    for (let h = 0; h < S.hem.length; h += 2) {
      const base0 = src.length / 3
      for (const v of [S.hem[h], S.hem[h + 1]]) {
        const n0 = at3(S.src, v, N, 0)
        for (const l of [0.0024, -0.0004]) {
          src.push(S.src[v * 3], S.src[v * 3 + 1], S.src[v * 3 + 2])
          pos.push(...at3(S.src, v, X, l))
          nor.push(...n0)
        }
      }
      idx.push(base0, base0 + 2, base0 + 1, base0 + 1, base0 + 2, base0 + 3)
      idx.push(base0, base0 + 1, base0 + 2, base0 + 1, base0 + 3, base0 + 2)
    }
    if (idx.length) emit('leather', idx, src, new Float32Array(pos), new Float32Array(nor), () => c.copy(dark), 3.2 / texScale('leather'))
  }
  nails(b, B, M, FM, TM, look, flip, emitNail)
  if (long) sleeve(b, B, M, qA, sleeveY, top, side)
}

function norms(X, T, nv) {
  const N = new Float32Array(nv * 3)
  for (let t = 0; t < T.length; t += 3) {
    const a = T[t] * 3, b = T[t + 1] * 3, c = T[t + 2] * 3
    const ux = X[b] - X[a], uy = X[b + 1] - X[a + 1], uz = X[b + 2] - X[a + 2]
    const vx = X[c] - X[a], vy = X[c + 1] - X[a + 1], vz = X[c + 2] - X[a + 2]
    const x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx
    for (const q of [a, b, c]) {
      N[q] += x
      N[q + 1] += y
      N[q + 2] += z
    }
  }
  for (let i = 0; i < nv; i++) {
    const l = Math.hypot(N[i * 3], N[i * 3 + 1], N[i * 3 + 2])
    if (l < 1e-14) N[i * 3 + 1] = 1
    else for (let k = 0; k < 3; k++) N[i * 3 + k] /= l
  }
  return N
}
// Triangles where f > 0, cut cleanly along f = 0. src: [a, b, t] per vertex.
function clip(T, f) {
  const src = [], idx = [], hem = []
  const map = new Map(), cuts = new Map()
  const vert = (i) => {
    let v = map.get(i)
    if (v === undefined) {
      map.set(i, (v = src.length / 3))
      src.push(i, i, 0)
    }
    return v
  }
  const cut = (a, b) => {
    const k = a < b ? a * 1e6 + b : b * 1e6 + a
    let v = cuts.get(k)
    if (v === undefined) {
      cuts.set(k, (v = src.length / 3))
      src.push(a, b, f[a] / (f[a] - f[b]))
    }
    return v
  }
  for (let t = 0; t < T.length; t += 3) {
    const a = T[t], b = T[t + 1], c = T[t + 2]
    const ia = f[a] > 0, ib = f[b] > 0, ic = f[c] > 0
    const n = ia + ib + ic
    if (!n) continue
    if (n === 3) {
      idx.push(vert(a), vert(b), vert(c))
      continue
    }
    const [x, y, z] = n === 1 ? (ia ? [a, b, c] : ib ? [b, c, a] : [c, a, b]) : !ia ? [a, b, c] : !ib ? [b, c, a] : [c, a, b]
    const u = cut(x, y), w = cut(x, z)
    if (n === 1) {
      idx.push(vert(x), u, w)
      hem.push(u, w)
    } else {
      idx.push(u, vert(y), vert(z), u, vert(z), w)
      hem.push(w, u)
    }
  }
  return { src, idx, hem }
}

// Fingernails: small domed plates on the backs of the finger ends.
function emitNail(b, M, pts, C, flip, color) {
  const R = pts.length, K = pts[0].length
  const pos = [], idx = []
  for (const r of pts) for (const p of r) pos.push(p.x, p.y, p.z)
  for (let i = 0; i < R - 1; i++) for (let j = 0; j < K - 1; j++) {
    const a = i * K + j, d = a + K
    if (flip) idx.push(a, d, a + 1, a + 1, d, d + 1)
    else idx.push(a, a + 1, d, a + 1, d + 1, d)
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setIndex(idx)
  g.computeVertexNormals()
  b.stack.push(b.top.clone().multiply(M))
  b.add(g, { mat: 'plastic', color, ao: 0, shadow: false })
  b.pop()
}
function nails(b, B, M, FM, TM, look, flip, put) {
  const col = '#' + new THREE.Color(look.skin).lerp(new THREE.Color('#e8b8a4'), 0.45).getHexString()
  const one = (J, Mx, back, r) => {
    const d = J[3].clone().sub(J[2]).normalize()
    const n = back.clone().addScaledVector(d, -back.dot(d)).normalize()
    const s = V().crossVectors(d, n)
    const rows = []
    for (let i = 0; i <= 4; i++) {
      const u = i / 4
      const row = []
      const hw = 0.0052 * (i === 0 ? 0.86 : i === 4 ? 0.8 : 1) * (r / 0.0085)
      for (let k = -3; k <= 3; k++) {
        const a = k / 3
        const drop = 1 - Math.sqrt(1 - (a * 0.62) ** 2)
        row.push(J[3].clone().addScaledVector(d, lerp(-0.0105, 0.0002, u) - (i === 4 ? a * a * 0.0016 : 0)).addScaledVector(s, a * hw).addScaledVector(n, r * (0.94 - 0.16 * u * u) - drop * r * 0.9).applyMatrix4(Mx))
      }
      rows.push(row)
    }
    put(b, M, rows, null, flip, col)
  }
  B.fingers.forEach((F, i) => one(F.J, FM[i][2], V(-1, 0, 0), F.r * 0.9))
  one(B.thumb.J, TM[2], V(-0.62, 0, 0.78), 0.0095)
}

// The sleeve: a tube round the forearm, gathered in soft folds, with a cuff
// (or the thick roll of a rolled one).
function sleeve(b, B, M, qA, y0, top, side) {
  const { P, nv } = B
  // the arm's own section by height
  const sec = (y) => {
    let x = 0, z = 0, n = 0, r = 0
    for (let i = 0; i < nv; i++) if (Math.abs(P[i * 3 + 1] - y) < 0.016) {
      x += P[i * 3]
      z += P[i * 3 + 2]
      n++
    }
    if (n < 4) return null
    x /= n
    z /= n
    for (let i = 0; i < nv; i++) if (Math.abs(P[i * 3 + 1] - y) < 0.016) r = Math.max(r, Math.hypot(P[i * 3] - x, P[i * 3 + 2] - z))
    return [x, z, r]
  }
  const S = []
  let last = [0, 0, 0.03]
  for (let y = 0; y < 0.42; y += 0.03) S.push((last = sec(y) || last))
  const at = (y) => {
    const u = Math.max(0, Math.min(S.length - 1.001, y / 0.03))
    const i = Math.floor(u)
    return [0, 1, 2].map((k) => lerp(S[i][k], S[i + 1][k], u - i))
  }
  const mat = top.check ? 'plaid' : top.camo ? 'camo' : top.kind === 'track' ? 'nylon' : 'cloth'
  const thick = { turnout: 0.012, coat: 0.01, jacket: 0.01, hoodie: 0.009 }[top.kind] || 0.006
  const base0 = new THREE.Color(top.color || '#5a4a3a')
  const c = new THREE.Color()
  const rows = []
  const NA = 40
  // the cuff first: inside, over its edge, along it, then the sleeve proper
  const prof = top.rolled
    ? [[0.02, -0.002], [0.004, 0.0], [-0.002, 0.004], [-0.001, 0.009], [0.006, 0.013], [0.02, 0.0145], [0.033, 0.013], [0.037, 0.008], [0.039, 0.0045]]
    : [[0.02, -0.003], [0.002, 0.001], [0, 0.003], [0.003, 0.0055], [0.02, 0.006], [0.036, 0.006], [0.04, 0.0045], [0.043, 0.0065]]
  for (const [dy, dr] of prof) rows.push([y0 + dy, thick * 0.5 + dr, 0])
  for (let y = y0 + 0.052; y < 0.4; y += 0.0125) rows.push([y, thick + 0.004 + 0.004 * smooth(0, 0.1, y - y0 - 0.05), 1])
  const pos = [], uv = [], col = [], idx = []
  const ts = 1 / texScale(mat)
  const v = V()
  for (const [y, off, fold] of rows) {
    const [cx, cz, r] = at(y)
    for (let k = 0; k <= NA; k++) {
      const a = (k / NA) * Math.PI * 2
      const ca = Math.cos(a), sa = Math.sin(a)
      const n = fbm3(ca * 1.3 + 4 * side, y * 26 + sa * 1.1, sa * 1.3 + 2)
      const w = fold ? (Math.abs(n - 0.5) * -0.05 + 0.007) * smooth(0, 0.03, y - y0 - 0.045) : 0
      const R = r * 0.98 + off + w
      v.set(cx + ca * R, y, cz + sa * R).applyQuaternion(qA)
      pos.push(v.x, v.y, v.z)
      uv.push(a * 0.05 * ts, y * ts)
      c.copy(base0)
      const d = fbm3(ca * 2 + 9, y * 12, sa * 2)
      c.multiplyScalar(0.84 + d * 0.3 + w * 14)
      if (!fold && !top.rolled) c.multiplyScalar(0.92)
      if (top.stripes && y > y0 + 0.1 && y < y0 + 0.135) c.set('#cfd0b4')
      col.push(c.r, c.g, c.b)
    }
  }
  const C1 = NA + 1
  for (let r = 0; r < rows.length - 1; r++) for (let k = 0; k < NA; k++) {
    const a = r * C1 + k, d = a + C1
    if (side > 0) idx.push(a, d, a + 1, a + 1, d, d + 1)
    else idx.push(a, a + 1, d, a + 1, d + 1, d)
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
  g.setIndex(idx)
  g.computeVertexNormals()
  // close the seam's normals
  const N = g.attributes.normal
  for (let r = 0; r < rows.length; r++) {
    const a = r * C1, d = a + NA
    const x = N.getX(a) + N.getX(d), y = N.getY(a) + N.getY(d), z = N.getZ(a) + N.getZ(d)
    const l = Math.hypot(x, y, z) || 1
    N.setXYZ(a, x / l, y / l, z / l)
    N.setXYZ(d, x / l, y / l, z / l)
  }
  b.stack.push(b.top.clone().multiply(M))
  b.add(g, { mat, keepColor: true, shadow: false })
  b.pop()
}
