// The five great infected. Each is a real body from the same builder as
// everyone else (human.js, dress.js), grown together with what killed it:
// a slab, a truck's front, a ward full of tubes, two other singers, a fire.
// Every one has a weak spot that burns gold when it is open, parts that move
// on their own, and poses of its own for each thing it does.
import * as THREE from 'three'
import { mergeVertices } from 'three/addons/utils/BufferGeometryUtils.js'
import { Builder, seeded } from './kit.js'
import { Character, OUTFITS, ANIMS, pose } from './character.js'
import { onSurf, sp } from './dress.js'
import { BONE } from './body.js'
import { mat } from '../render/materials.js'
import { makeFlame, dropFlame } from '../render/fx.js'
import { clamp } from '../core/util.js'

const { set, gait, smoothstep } = pose
const PI = Math.PI
const TAU = PI * 2

// ---------------------------------------------------------------- materials of their own
const own = {}
function glow(key, color, emissive, ei, o = {}) {
  if (!own[key]) {
    own[key] = new THREE.MeshStandardMaterial({ color, emissive, emissiveIntensity: ei, roughness: o.rough ?? 0.6, metalness: 0, vertexColors: !!o.vc, transparent: !!o.alpha, opacity: o.alpha || 1, side: o.side || THREE.FrontSide })
    own[key].userData.ei = ei
  }
  return own[key]
}
const GOLD = new THREE.Color('#ffb428')

let _pds = null
const paintDS = () => {
  if (!_pds) (_pds = mat('carPaint').clone()).side = THREE.DoubleSide
  return _pds
}

// ---------------------------------------------------------------- shapes
// Broken concrete: a box cut by a few planes, its faces roughened.
function chunkGeo(w, h, d, seed = 1, cuts = 7, rough = 0.02) {
  const r = seeded(seed * 97 + 5)
  let g = new THREE.BoxGeometry(w, h, d, 7, 9, 6)
  g.deleteAttribute('uv')
  g.deleteAttribute('normal')
  g = mergeVertices(g, 1e-4)
  const p = g.attributes.position
  const planes = []
  for (let i = 0; i < cuts; i++) {
    const n = new THREE.Vector3((r() - 0.5) * 2, (r() - 0.5) * 2, (r() - 0.5) * 2)
    if (Math.abs(n.x) + Math.abs(n.y) + Math.abs(n.z) < 0.6) n.x += 0.8
    n.normalize()
    const reach = (Math.abs(n.x) * w + Math.abs(n.y) * h + Math.abs(n.z) * d) / 2
    planes.push([n, reach * (0.6 + r() * 0.24)])
  }
  const v = new THREE.Vector3()
  for (let i = 0; i < p.count; i++) {
    v.fromBufferAttribute(p, i)
    for (const [n, k] of planes) {
      const q = v.dot(n) - k
      if (q > 0) v.addScaledVector(n, -q)
    }
    v.x += (r() - 0.5) * rough
    v.y += (r() - 0.5) * rough
    v.z += (r() - 0.5) * rough
    p.setXYZ(i, v.x, v.y, v.z)
  }
  g = g.toNonIndexed()
  g.computeVertexNormals()
  const n = g.attributes.normal
  const q = g.attributes.position
  const uv = new Float32Array(q.count * 2)
  for (let i = 0; i < q.count; i++) {
    const ax = Math.abs(n.getX(i)), ay = Math.abs(n.getY(i)), az = Math.abs(n.getZ(i))
    const [a, b] = ax > ay && ax > az ? [q.getZ(i), q.getY(i)] : ay > az ? [q.getX(i), q.getZ(i)] : [q.getX(i), q.getY(i)]
    uv[i * 2] = a / 0.9
    uv[i * 2 + 1] = b / 0.9
  }
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
  return g
}
const chunk = (b, w, h, d, o = {}) => b.add(chunkGeo(w, h, d, o.seed, o.cuts, o.rough), { mat: 'concrete', color: '#b8b2a4', ...o })
const rebar = (b, pts, o = {}) => b.tube(pts, o.r || 0.011, { mat: 'metal', color: '#6e4c3a', seg: 6, tseg: 10, ...o })
function torn(w, h, seed, d = 0.012) {
  // a panel of bodywork ripped along its edges
  const r = seeded(seed)
  const pts = []
  const n = 9
  for (let i = 0; i <= n; i++) pts.push([-w / 2 + (w * i) / n, -h / 2 + r() * h * 0.16])
  for (let i = 1; i < 5; i++) pts.push([w / 2 - r() * w * 0.07, -h / 2 + (h * i) / 5])
  for (let i = n; i >= 0; i--) pts.push([-w / 2 + (w * i) / n, h / 2 - r() * h * 0.12])
  for (let i = 4; i > 0; i--) pts.push([-w / 2 + r() * w * 0.07, -h / 2 + (h * i) / 5])
  return [pts, d]
}
// A blank plaster face, singing.
function mask(b, o = {}) {
  const g = new THREE.SphereGeometry(0.108, 72, 52, 0, PI, 0, PI)
  const p = g.attributes.position
  const n = p.count
  const col = new Float32Array(n * 3)
  const keep = []
  const seed = o.seed || 1
  for (let i = 0; i < n; i++) {
    let x = p.getX(i), y = p.getY(i), z = p.getZ(i)
    const ny = y / 0.108
    x *= 0.84 - 0.16 * smoothstep(0.1, -1, ny)
    y *= 1.24
    // brow, sockets, cheeks and a nose, pressed into the plaster
    const sx = Math.abs(x)
    // the eyes slope down at the outside; the mouth is a long O
    const ey = y - 0.022 + (sx - 0.036) * 0.45
    const eye = Math.exp(-(((sx - 0.037) / 0.023) ** 2) - ((ey / 0.014) ** 2))
    const mouth = Math.exp(-((x / 0.024) ** 2) - (((y + 0.066) / 0.033) ** 2))
    const nose = Math.exp(-((x / 0.012) ** 2) - (((y + 0.008) / 0.03) ** 2))
    if (z > 0) z = z * 0.95 + 0.018 * nose - 0.014 * eye - 0.006 * mouth
    p.setXYZ(i, x, y, z + 0.02)
    // one long crack from the crown, and the streaks under the eyes
    const cx = (seed - 2) * 0.022 + 0.01 * Math.sin(y * 70 + seed) + 0.006 * Math.sin(y * 190)
    const crack = Math.abs(x - cx) < 0.0022 && y > -0.035 ? 0.3 : 1
    const dark = Math.max(smoothstep(0.36, 0.5, eye), smoothstep(0.36, 0.5, mouth))
    const tear = Math.abs(sx - 0.037 - 0.004 * Math.sin(y * 60)) < 0.0055 && y < 0.02 && y > -0.03 - 0.03 * ((seed * (x > 0 ? 2 : 3)) % 2) ? 0.35 : 1
    const k = (1 - dark * 0.985) * crack
    col[i * 3] = 0.6 * k * (tear < 1 ? 0.5 : 1)
    col[i * 3 + 1] = 0.565 * k * tear
    col[i * 3 + 2] = 0.49 * k * tear
    keep.push(z > -0.012)
  }
  g.setAttribute('color', new THREE.BufferAttribute(col, 3))
  const ix = g.index.array
  const out = []
  for (let t = 0; t < ix.length; t += 3) if (keep[ix[t]] && keep[ix[t + 1]] && keep[ix[t + 2]]) out.push(ix[t], ix[t + 1], ix[t + 2])
  g.setIndex(out)
  g.computeVertexNormals()
  b.add(g, { mat: 'gloss', keepColor: true, ...o })
}
function helmet(b, burnt = 1) {
  // a leather-front fire helmet, slumped by the heat
  const c = burnt ? '#2a201a' : '#8a2a1e'
  b.lathe([[0.122, 0], [0.116, 0.035], [0.092, 0.08], [0.05, 0.108], [0.001, 0.115]], { mat: 'leather', color: c, seg: 24 })
  b.add(new THREE.RingGeometry(0.112, 0.178, 28, 2).rotateX(-PI / 2), { mat: 'clothDS', color: burnt ? '#1c1511' : c, y: 0.004, z: -0.018, sz: 1.2, rx: 0.12 })
  for (let i = 0; i < 6; i++) b.tube([[0, 0.12, 0], [Math.cos((i / 6) * TAU) * 0.075, 0.098, Math.sin((i / 6) * TAU) * 0.075], [Math.cos((i / 6) * TAU) * 0.119, 0.02, Math.sin((i / 6) * TAU) * 0.119]], 0.006, { mat: 'leather', color: '#1c1512', seg: 5 })
  b.at({ y: 0.075, z: 0.106, rx: -0.28 }, () => {
    b.extrude([[-0.036, -0.05], [0.036, -0.05], [0.045, 0.02], [0.02, 0.06], [0, 0.07], [-0.02, 0.06], [-0.045, 0.02]], 0.01, { mat: 'metal', color: burnt ? '#7a5a2a' : '#c89a3a', bevel: 0.003 })
    b.box(0.03, 0.03, 0.006, { mat: 'metal', color: '#3a2c18', z: 0.008 })
  })
}

// ---------------------------------------------------------------- the bodies
const bone = (ch, n) => ch.bones[BONE[n]]
function part(ch, name, o, fn) {
  const b = new Builder()
  fn(b)
  const g = b.build()
  g.position.set(o.x || 0, o.y || 0, o.z || 0)
  g.rotation.set(o.rx || 0, o.ry || 0, o.rz || 0)
  if (o.s) g.scale.setScalar(o.s)
  bone(ch, name).add(g)
  return g
}
const lump = (r, seed, k = 0.12) => {
  const g = new THREE.SphereGeometry(r, 26, 20)
  const p = g.attributes.position
  for (let i = 0; i < p.count; i++) {
    const x = p.getX(i) / r, y = p.getY(i) / r, z = p.getZ(i) / r
    const q = 1 + k * (Math.sin(x * 3 + seed) * Math.cos(y * 4 + seed * 2) + 0.5 * Math.sin(z * 7 + seed * 3 + x * 5))
    p.setXYZ(i, p.getX(i) * q, p.getY(i) * q * 1.08, p.getZ(i) * q)
  }
  g.computeVertexNormals()
  return g
}

const MADE = {
  // ---------------- a builder and the floor he died under
  foreman: {
    wide: 1.16,
    spec: { skin: '#a8a294', hair: { style: 'bald', color: '#4a4036' }, build: 1.5, kind: 'brute', outfit: { top: { kind: 'tee', color: '#7a6c54', sleeves: 'short' }, legs: { kind: 'jeans', color: '#39424e' }, shoes: { kind: 'boots', color: '#6a4e2e' }, hat: { kind: 'hardhat', color: '#e8b020' }, extras: ['hivis', 'toolbelt'] } },
    bones: { shoulderR: 1.18, foreArmR: 1.22, handL: 1.25, head: 0.9 },
    finish(c) {
      const { b, A } = c
      // the slab, from the elbow down: a piece of floor with its steel
      b.bone('foreArmR')
      b.at({ x: -0.02, y: -0.3, z: 0.02, rz: 0.06, rx: 0.08 }, () => {
        chunk(b, 0.44, 0.62, 0.36, { seed: 3, cuts: 8 })
        chunk(b, 0.3, 0.26, 0.32, { seed: 8, y: 0.3, x: 0.02, color: '#a49e90' })
        chunk(b, 0.24, 0.3, 0.2, { seed: 14, y: -0.24, x: -0.18, z: 0.08, rz: 0.5, color: '#c4beb0' })
        chunk(b, 0.2, 0.2, 0.2, { seed: 15, y: -0.3, x: 0.16, z: -0.06, rz: -0.4 })
        // a strip of the tile that was on it, still bright
        b.box(0.03, 0.4, 0.27, { mat: 'tiles', color: '#7a9a98', x: -0.218, y: 0.02, rz: 0.03 })
        for (const [x, z, k] of [[-0.12, 0.1, 0.22], [0.02, 0.12, 0.3], [0.13, 0.02, 0.2], [-0.04, -0.1, 0.27], [0.1, -0.12, 0.16]]) rebar(b, [[x, -0.2, z], [x * 1.05, -0.36, z], [x * 1.2 + 0.03, -0.33 - k, z * 1.3 + 0.02], [x * 1.3 + 0.08, -0.36 - k * 1.15, z * 1.2 + 0.07]])
        rebar(b, [[0.2, 0.12, 0.06], [0.3, 0.16, 0.08], [0.36, 0.26, 0.12]])
        rebar(b, [[-0.2, 0.2, -0.05], [-0.31, 0.22, -0.07], [-0.37, 0.14, -0.1]])
      })
      // it has crept up the arm and over the shoulder
      b.rigid('upperArmR')
      for (let i = 0; i < 9; i++) onSurf(b, A.armR, 1.2 + i * 0.026, (((i * 7) % 5) - 2) * 0.016, i % 2 ? 1 : -1, 0.012, () => chunk(b, 0.1, 0.09, 0.06, { seed: 20 + i, cuts: 5, rz: i, color: i % 3 ? '#a8a294' : '#c0baac' }))
      b.bone('shoulderR')
      b.at({ x: -0.1, y: 0.07, z: -0.01, rz: 0.35 }, () => {
        chunk(b, 0.28, 0.17, 0.28, { seed: 31 })
        rebar(b, [[-0.05, 0.05, 0], [-0.08, 0.2, -0.02], [-0.03, 0.31, -0.08]])
        rebar(b, [[0.05, 0.05, -0.06], [0.06, 0.16, -0.1], [0.02, 0.24, -0.18]])
      })
      // plates of it across the back, split round the core
      b.rigid('chest')
      for (const [x, y, w, h, sd, rz] of [[0.13, 1.4, 0.18, 0.2, 40, 0.2], [-0.14, 1.38, 0.2, 0.22, 41, -0.15], [0.13, 1.2, 0.17, 0.18, 42, -0.2], [-0.13, 1.19, 0.17, 0.17, 43, 0.25], [0, 1.09, 0.16, 0.12, 44, 0]]) onSurf(b, A.torso, y, x, -1, 0.02, () => chunk(b, w, h, 0.1, { seed: sd, cuts: 6, rz }))
      rebar(b, [[0.1, 1.2, -0.12], [0.13, 1.23, -0.3], [0.17, 1.35, -0.42]], { r: 0.013 })
      // one bar right through him
      rebar(b, [[0.1, 1.16, 0.1], [0.12, 1.14, 0.24], [0.12, 1.1, 0.36]], { r: 0.013 })
      b.rigid('hips')
      onSurf(b, A.torso, 0.98, 0.1, -1, 0.01, () => chunk(b, 0.14, 0.12, 0.08, { seed: 50, cuts: 5 }))
    },
    make(ch) {
      const M = glow('fcore', '#3a2008', '#ff8a20', 0.7)
      const core = new THREE.Group()
      core.add(new THREE.Mesh(lump(0.085, 3, 0.2), M))
      for (let i = 0; i < 7; i++) {
        const a = (i / 7) * TAU + 0.3
        const m = new THREE.Mesh(new THREE.CapsuleGeometry(0.011, 0.13, 3, 6), M)
        m.position.set(Math.cos(a) * 0.1, Math.sin(a) * 0.1, 0.012)
        m.rotation.z = a - PI / 2 + (i % 2 ? 0.4 : -0.4)
        core.add(m)
      }
      core.position.set(0, 0.03, -0.215)
      bone(ch, 'chest').add(core)
      return { weak: [M], core, coreH: 1.32 }
    },
  },

  // ---------------- a front end with legs
  bullbar: {
    wide: 1.16,
    spec: { skin: '#8a8478', hair: { style: 'bald', color: '#3a3028' }, build: 1.38, kind: 'brute', outfit: { top: { kind: 'tank', color: '#4a4640', sleeves: 'none' }, legs: { kind: 'cargo', color: '#3a382e' }, shoes: { kind: 'boots', color: '#201c18' }, extras: ['gloves'] } },
    bones: { handL: 1.2, handR: 1.2, head: 0.84, shoulderL: 1.12, shoulderR: 1.12 },
    finish(c) {
      const { b, A } = c
      const RED = '#a03a28'
      b.rigid('chest')
      // the grille across his ribs
      b.at({ y: 1.27, z: 0.225 }, () => {
        b.box(0.5, 0.25, 0.05, { mat: 'metal', color: '#191816', r: 0.012 })
        for (let i = 0; i < 7; i++) b.box(0.46, 0.013, 0.03, { mat: 'steel', color: '#8a8984', y: -0.095 + i * 0.032, z: 0.022, rz: i === 4 ? 0.05 : 0 })
        for (const s of [-1, 1]) b.box(0.022, 0.26, 0.062, { mat: 'steel', color: '#96958f', x: s * 0.25, z: 0.006 })
        b.box(0.52, 0.022, 0.062, { mat: 'steel', color: '#96958f', y: 0.125, z: 0.006 })
        b.box(0.17, 0.06, 0.012, { mat: 'paint', color: '#d8cfa8', y: -0.15, z: 0.05, rz: -0.08 })
        for (let i = 0; i < 5; i++) b.box(0.016, 0.034, 0.004, { mat: 'paint', color: '#2a3a5a', x: -0.052 + i * 0.026, y: -0.15 + (i - 2) * -0.002, z: 0.058, rz: -0.08 })
      })
      // the bull bar itself, bent on the left where it met something
      const bar = { mat: 'steel', color: '#8e8c86', seg: 10, tseg: 26 }
      b.tube([[-0.5, 1.2, 0.18], [-0.44, 1.22, 0.36], [-0.2, 1.22, 0.43], [0.16, 1.22, 0.43], [0.4, 1.2, 0.35], [0.47, 1.14, 0.18]], 0.03, bar)
      b.tube([[-0.4, 1.0, 0.24], [-0.32, 1.02, 0.39], [0, 1.02, 0.43], [0.3, 1.01, 0.38], [0.36, 0.98, 0.25]], 0.028, bar)
      b.tube([[-0.29, 1.03, 0.41], [-0.3, 1.24, 0.43], [-0.26, 1.42, 0.41], [-0.1, 1.47, 0.4], [0.12, 1.46, 0.4], [0.27, 1.4, 0.4], [0.29, 1.22, 0.42], [0.27, 1.02, 0.4]], 0.024, bar)
      for (const x of [-0.1, 0.1]) b.tube([[x, 1.02, 0.43], [x, 1.24, 0.435], [x, 1.46, 0.4]], 0.018, bar)
      // a scrap of what it met
      b.at({ x: 0.13, y: 1.13, z: 0.46, rz: 0.4 }, () => b.extrude(...torn(0.2, 0.09, 5, 0.006), { mat: 'cloth', color: '#7a2418' }))
      // bonnet down the back like a shell
      for (const [x, y, z, w, h, s, ry, rx, rz] of [[0.23, 1.3, -0.17, 0.26, 0.42, 3, -0.55, 0, 0.1], [-0.23, 1.28, -0.17, 0.26, 0.44, 4, 0.55, 0, -0.12], [0.02, 1.5, -0.15, 0.56, 0.26, 6, 0, -0.75, 0.06]]) b.at({ x, y, z, ry: PI + ry, rx, order: 'YXZ' }, () => {
        b.extrude(...torn(w, h, s, 0.014), { mat: 'carPaint', color: RED, bevel: 0.004, rz })
        b.box(0.018, h * 0.8, 0.02, { mat: 'carPaint', color: '#7a2a1e', z: 0.012, rz, x: w * 0.2 })
        b.box(0.018, h * 0.8, 0.02, { mat: 'carPaint', color: '#7a2a1e', z: 0.012, rz, x: -w * 0.2 })
        b.extrude(...torn(w * 0.6, h * 0.34, s + 9, 0.018), { mat: 'rust', color: '#c08a68', y: -h * 0.26, z: 0.002, rz })
      })
      // stacks over the shoulders
      for (const s of [-1, 1]) {
        b.tube([[s * 0.13, 1.18, -0.2], [s * 0.19, 1.34, -0.27], [s * 0.21, 1.6, -0.26], [s * 0.23, 1.86 - (s > 0 ? 0.12 : 0), -0.3]], 0.033, { mat: 'steel', color: '#7e7a72', seg: 12, tseg: 14 })
        b.cyl(0.036, 0.036, 0.05, { mat: 'rust', color: '#4a3020', x: s * 0.23, y: 1.87 - (s > 0 ? 0.12 : 0), z: -0.302, rx: -0.12 })
      }
      // a wing on each shoulder, and a tyre jammed on the right arm
      for (const s of [1, -1]) {
        b.bone(s > 0 ? 'shoulderL' : 'shoulderR')
        b.at({ x: s * 0.15, y: -0.06, z: 0, rz: -s * 0.42, s: 0.9 }, () => {
          const a0 = PI * (s > 0 ? 0.42 : 0.62)
          b.cyl(0.215, 0.2, 0.26, { color: RED, open: true, ts: a0, tl: PI * 0.96, seg: 20, rx: PI / 2, material: paintDS() })
          for (const [z, r] of [[-0.13, 0.215], [0.13, 0.2]]) b.torus(r, 0.013, { mat: 'carPaint', color: '#7a2a1e', arc: PI * 0.96, rz: a0 - PI / 2, z, ts2: 22 })
          b.box(0.05, 0.03, 0.03, { mat: 'glass', color: '#e08030', x: s * 0.1, y: 0.19, z: 0.12 })
        })
      }
      b.bone('upperArmR')
      b.at({ y: -0.13, rz: 0.1 }, () => {
        b.torus(0.142, 0.062, { mat: 'rubber', color: '#1c1b1a', rx: PI / 2, ts2: 28, rs: 12 })
        for (let i = 0; i < 18; i++) b.box(0.03, 0.09, 0.018, { mat: 'rubber', color: '#141413', x: Math.cos((i / 18) * TAU) * 0.2, z: Math.sin((i / 18) * TAU) * 0.2, ry: -(i / 18) * TAU + PI / 2, rz: 0.3 })
      })
      b.bone('foreArmL')
      b.tube([[0, -0.02, 0.05], [0.05, -0.1, 0.03], [0.02, -0.18, -0.05], [-0.05, -0.23, 0]], 0.012, { mat: 'rubber', color: '#2a2826' })
      // seat belt round the neck, and glass still in the brow
      b.rigid('head')
      for (let i = 0; i < 7; i++) onSurf(b, A.head, A.head.Y(1.745 + (i % 3) * 0.014), (i - 3) * 0.017, 1, 0.004, () => b.cone(0.008, 0.05, { mat: 'glass', color: '#a8c8c0', rx: 0.9, rz: (i - 3) * 0.25, seg: 4 }))
    },
    make(ch) {
      const L = glow('blamp', '#fff2d0', '#ffe2a0', 5)
      const W = glow('brad', '#2a1408', '#ff7018', 0.6)
      const lamps = []
      for (const s of [1, -1]) {
        const g = part(ch, 'chest', { x: s * 0.33, y: -0.0, z: 0.27, ry: s * 0.18 }, (b) => {
          b.cyl(0.085, 0.07, 0.08, { mat: 'chrome', color: '#a8a8a4', rx: PI / 2, seg: 20 })
          b.torus(0.084, 0.012, { mat: 'chrome', color: '#c8c8c4', z: 0.04, ts2: 24 })
        })
        const m = new THREE.Mesh(new THREE.SphereGeometry(0.074, 18, 10, 0, TAU, 0, PI / 2), s > 0 ? L : L.clone())
        m.rotation.x = PI / 2
        m.position.z = 0.036
        m.scale.y = 0.45
        g.add(m)
        lamps.push(m)
      }
      // the radiator between his shoulder blades: cooks when he has run
      const rad = new THREE.Mesh(new THREE.BoxGeometry(0.24, 0.24, 0.05), W)
      rad.position.set(0, -0.03, -0.235)
      bone(ch, 'chest').add(rad)
      part(ch, 'chest', { x: 0, y: -0.03, z: -0.262 }, (b) => {
        for (let i = 0; i < 9; i++) b.box(0.008, 0.24, 0.014, { mat: 'metal', color: '#2e2c28', x: -0.104 + i * 0.026 })
        for (const y of [-0.125, 0.125]) b.box(0.28, 0.03, 0.05, { mat: 'metal', color: '#4a463e', y, z: 0.01 })
      })
      return { weak: [W], lamps, core: rad, coreH: 1.25 }
    },
  },

  // ---------------- a ward sister, and what she nursed
  matron: {
    wide: 1.22,
    spec: { skin: '#b4ac8c', hair: { style: 'long', color: '#3a3428' }, build: 1.6, female: true, kind: 'bloater', outfit: { top: { kind: 'gown', color: '#9ab4b8', sleeves: 'short' }, legs: { kind: 'bare' }, shoes: { kind: 'bare' }, extras: [] } },
    bones: { head: 0.86, upperArmL: 1.08, upperArmR: 1.08 },
    finish(c) {
      const { b, A } = c
      // an apron that was white once
      b.rigid('chest')
      for (const s of [-1, 1]) for (let i = 0; i < 5; i++) onSurf(b, A.torso, 1.27 + i * 0.038, s * (0.062 + i * 0.004), 1, 0.004, () => b.box(0.034, 0.046, 0.006, { mat: 'cloth', color: '#b8b09c' }))
      onSurf(b, A.torso, 1.4, 0.1, 1, 0.02, () => {
        b.box(0.05, 0.034, 0.008, { mat: 'metal', color: '#c8c4b8' })
        b.box(0.03, 0.01, 0.01, { mat: 'paint', color: '#a02a20' })
        b.box(0.01, 0.03, 0.01, { mat: 'paint', color: '#a02a20' })
      })
      // hospital bands
      for (const s of ['L', 'R']) {
        b.bone('foreArm' + s)
        b.torus(0.035, 0.0075, { mat: 'plastic', color: '#d8d8cc', rx: PI / 2, y: -0.212, ts2: 18 })
      }
      // drip stand through her shoulder
      b.rigid('chest')
      b.tube([[-0.17, 1.1, -0.16], [-0.18, 1.5, -0.18], [-0.19, 1.98, -0.16]], 0.013, { mat: 'chrome', color: '#b8b8b4' })
      b.tube([[-0.32, 1.99, -0.15], [-0.27, 2.03, -0.16], [-0.19, 2.0, -0.16], [-0.1, 2.04, -0.16], [-0.04, 1.99, -0.15]], 0.01, { mat: 'chrome', color: '#b8b8b4' })
      for (const [x, col] of [[-0.31, '#7a1c14'], [-0.05, '#a8b060']]) {
        b.at({ x, y: 1.89, z: -0.15 }, () => {
          b.box(0.09, 0.14, 0.036, { mat: 'gloss', color: col, r: 0.015 })
          b.box(0.092, 0.03, 0.02, { mat: 'plastic', color: '#c8c8bc', y: 0.075 })
        })
      }
      b.tube([[-0.31, 1.82, -0.15], [-0.3, 1.66, -0.1], [-0.2, 1.56, 0.02], [-0.09, 1.5, 0.06]], 0.007, { mat: 'gloss', color: '#8a241a' })
      b.tube([[-0.05, 1.82, -0.15], [0.02, 1.7, -0.2], [0.1, 1.55, -0.18], [0.12, 1.42, -0.2]], 0.007, { mat: 'gloss', color: '#a8a868' })
    },
    make(ch) {
      const M = glow('sac', '#ffffff', '#5a6a10', 0.16, { rough: 0.3, vc: true })
      const MID = new THREE.Color('#94604a')
      const TIP = new THREE.Color('#c0b070')
      const sacs = []
      const sac = (bn, x, y, z, r, i) => {
        const g = new THREE.Group()
        const geo = lump(r, i, 0.1)
        const p = geo.attributes.position
        const col = new Float32Array(p.count * 3)
        // darker and redder at the root, thin-skinned where it bulges
        const out = new THREE.Vector3(x, 0, z).normalize()
        const c = new THREE.Color()
        for (let k = 0; k < p.count; k++) {
          const d = (p.getX(k) * out.x + p.getZ(k) * out.z) / r
          const w = Math.sin(p.getX(k) * 34 + i * 3 + Math.sin(p.getY(k) * 30 + i) * 2.4) * Math.sin(p.getZ(k) * 28 + p.getY(k) * 22)
          const v = Math.abs(w) < 0.14 ? 0.6 : 1
          // flesh at the root, stretched thin over something pale at the tip
          c.set('#6a3428').lerp(MID, smoothstep(-0.6, 0.45, d)).lerp(TIP, smoothstep(0.35, 0.95, d))
          col[k * 3] = c.r * v
          col[k * 3 + 1] = c.g * v
          col[k * 3 + 2] = c.b * v
        }
        geo.setAttribute('color', new THREE.BufferAttribute(col, 3))
        const m = new THREE.Mesh(geo, M)
        m.castShadow = true
        g.add(m)
        g.position.set(x, y, z)
        g.userData.r = i
        bone(ch, bn).add(g)
        sacs.push(g)
      }
      // chest bone sits at y 1.28, hips at 0.98
      sac('chest', 0.02, 0.06, -0.3, 0.2, 1)
      sac('chest', 0.24, 0.12, -0.2, 0.135, 2)
      sac('chest', -0.2, -0.04, -0.29, 0.13, 3)
      sac('chest', 0.16, 0.26, -0.13, 0.1, 4)
      sac('spine', -0.28, 0.0, -0.08, 0.115, 5)
      sac('spine', 0.1, 0.0, -0.3, 0.12, 6)
      sac('hips', 0.27, 0.02, 0.05, 0.12, 7)
      sac('hips', -0.12, 0.0, -0.27, 0.13, 8)
      sac('neck', -0.11, 0.0, -0.04, 0.07, 9)
      sac('upperArmL', 0.075, -0.1, 0.01, 0.07, 10)
      sac('thighR', -0.1, -0.16, 0.04, 0.085, 11)
      sac('chest', -0.24, 0.16, -0.13, 0.085, 12)
      sac('chest', 0.1, -0.12, -0.33, 0.075, 13)
      sac('chest', -0.05, 0.22, -0.25, 0.09, 14)
      sac('spine', -0.13, -0.04, -0.31, 0.08, 15)
      sac('hips', 0.13, -0.06, -0.26, 0.085, 16)
      sac('spine', 0.24, -0.02, -0.14, 0.08, 17)
      return { weak: [M], sacs, core: sacs[0], coreH: 1.32 }
    },
  },

  // ---------------- three voices in one robe
  choir: {
    spec: { skin: '#a8a49a', hair: { style: 'long', color: '#d0ccc0' }, build: 0.92, kind: 'walker', outfit: { top: { kind: 'gown', color: '#5a2230', sleeves: 'long' }, legs: { kind: 'bare' }, shoes: { kind: 'bare' }, extras: [] } },
    bones: { neck: 1.12, handL: 1.3, handR: 1.3 },
    finish: (c) => robeTop(c, 1),
    make(ch) {
      const M = glow('hymn', '#2a1830', '#c8a0ff', 0.4)
      // the other two, back to back with the first and leaning out
      const subs = []
      for (const [i, s] of [[1, 1], [2, -1]]) {
        const sub = new Character({ skin: '#a09c94', hair: { style: i === 1 ? 'bald' : 'long', color: '#8a8478' }, build: 0.9, female: i === 2, outfit: MADE.choir.spec.outfit, seed: 40 + i, level: 0, res: 0.85, zombie: { kind: 'walker', boss: true }, finish: (c) => robeTop(c, i + 1), cacheKey: `boss|choir|${i}` })
        const g = new THREE.Group()
        g.add(sub.root)
        // they part at the hips, inside the robe
        g.position.set(s * 0.13, 0.02, -0.09)
        g.rotation.set(0, s * 0.8, -s * 0.34)
        sub.root.position.y = -0.98 * 0.94
        sub.root.scale.setScalar(0.94)
        bone(ch, 'hips').add(g)
        subs.push(sub)
      }
      // one robe over all of them
      const robe = robeSkirt()
      bone(ch, 'hips').add(robe)
      const throats = []
      for (const c of [ch, ...subs]) {
        const m = new THREE.Mesh(new THREE.SphereGeometry(0.022, 10, 8), M)
        m.position.set(0, c.B0 ?? -0.052, 0.137)
        m.scale.set(0.8, 1.15, 0.25)
        c.bones[BONE.head].add(m)
        const heart = new THREE.Mesh(lump(0.045, 5, 0.2), M)
        heart.position.set(0, 0.14, 0.115)
        c.bones[BONE.chest].add(heart)
        throats.push(m, heart)
      }
      return { weak: [M], subs, robe, throats, core: throats[1], coreH: 1.45 }
    },
  },

  // ---------------- still on duty
  cinder: {
    wide: 1.12,
    spec: { skin: '#241c18', hair: { style: 'bald', color: '#1a1614' }, build: 1.28, kind: 'brute', outfit: { ...OUTFITS.firefighter, top: { ...(OUTFITS.firefighter?.top || {}), kind: 'turnout', color: '#3a3026', sleeves: 'long' }, legs: { kind: 'cargo', color: '#2a241e' }, shoes: { kind: 'boots', color: '#141210' }, hat: null, extras: [] } },
    bones: { head: 0.92, handL: 1.15, handR: 1.15 },
    finish(c) {
      const { b, A } = c
      const E = glow('ember', '#1a0802', '#ff5a10', 3)
      // where the heat shows through: cracks wandering over him
      const r = seeded(77)
      const crack = (bn, P, y0, y1, lx, side, n = 6) => {
        b.rigid(bn)
        const pts = []
        let x = lx
        for (let i = 0; i <= n; i++) {
          x += (r() - 0.5) * 0.045
          pts.push([...sp(P, y0 + ((y1 - y0) * i) / n, x, side, 0.002)])
        }
        b.tube(pts, 0.0065, { material: E, seg: 4, tseg: n * 3 })
        const k = 2 + Math.floor(r() * (n - 3))
        const yk = y0 + ((y1 - y0) * k) / n
        b.tube([[...sp(P, yk, x * 0.9, side, 0.002)], [...sp(P, yk + 0.03, x * 0.9 + 0.03, side, 0.002)], [...sp(P, yk + 0.075, x * 0.9 + 0.045, side, 0.002)]], 0.005, { material: E, seg: 4 })
      }
      for (const [y0, y1, x, s] of [[1.12, 1.42, 0.05, 1], [1.1, 1.38, -0.09, 1], [1.2, 1.45, 0.13, 1], [1.12, 1.4, 0.11, -1], [1.12, 1.42, -0.12, -1]]) crack('chest', A.torso, y0, y1, x, s)
      for (const [y0, y1, x, s] of [[0.86, 1.08, 0.08, 1], [0.88, 1.05, -0.07, 1]]) crack('hips', A.torso, y0, y1, x, s, 5)
      for (const [P, s] of [[A.armL, 'L'], [A.armR, 'R']]) {
        crack('upperArm' + s, P, 1.2, 1.4, 0.012, 1)
        crack('foreArm' + s, P, 0.93, 1.13, 0.008, 1)
        crack('foreArm' + s, P, 0.95, 1.12, 0.004, -1)
      }
      for (const [P, s] of [[A.legL, 'L'], [A.legR, 'R']]) {
        crack('thigh' + s, P, 0.58, 0.84, 0.02, 1)
        crack('shin' + s, P, 0.18, 0.44, 0.012, 1)
      }
      const HY = A.head.Y
      crack('head', A.head, HY(1.58), HY(1.72), 0.045, 1)
      crack('head', A.head, HY(1.6), HY(1.7), -0.05, 1)
      // reflective tape, scorched to brown in places
      b.rigid('head')
      b.at({ y: HY(1.735), z: 0.0, rx: -0.12, s: 1.02 }, () => helmet(b, 1))
      // the hose hangs from a shoulder, still coupled
      b.rigid('chest')
      b.tube([[0.2, 1.42, -0.1], [0.24, 1.47, 0.02], [0.2, 1.36, 0.17], [0.12, 1.12, 0.21], [-0.06, 0.98, 0.2], [-0.2, 1.06, 0.1], [-0.22, 1.2, -0.08], [-0.1, 1.34, -0.2]], 0.026, { mat: 'canvas', color: '#5a4a34', seg: 9, tseg: 40 })
      b.cyl(0.034, 0.034, 0.05, { mat: 'metal', color: '#8a6a34', x: 0.12, y: 1.13, z: 0.21, rx: 0.4, seg: 12 })
    },
    make(ch) {
      const M = glow('cvent', '#2a0c02', '#ff6a18', 1.2)
      // the tank on his back: split down one side
      const tank = part(ch, 'chest', { x: 0, y: -0.02, z: -0.27 }, (b) => {
        b.lathe([[0.001, -0.26], [0.07, -0.25], [0.105, -0.21], [0.108, 0.16], [0.09, 0.21], [0.04, 0.235], [0.034, 0.27]], { mat: 'paint', color: '#7a5a1e', seg: 22 })
        for (const y of [-0.14, 0.1]) b.torus(0.112, 0.012, { mat: 'metal', color: '#2a2622', rx: PI / 2, y, ts2: 24 })
        b.cyl(0.03, 0.03, 0.07, { mat: 'metal', color: '#6a6256', y: 0.3 })
        b.torus(0.036, 0.009, { mat: 'metal', color: '#8a2018', y: 0.33, rx: PI / 2, ts2: 14 })
        for (const s of [-1, 1]) b.box(0.04, 0.5, 0.03, { mat: 'leather', color: '#1c1814', x: s * 0.1, z: 0.09 })
      })
      const split = new THREE.Group()
      for (let i = 0; i < 5; i++) {
        const m = new THREE.Mesh(new THREE.CapsuleGeometry(0.022 - Math.abs(i - 2) * 0.004, 0.06, 3, 7), M)
        m.position.set(Math.sin(i * 2.1) * 0.018, -0.13 + i * 0.065, -0.1)
        m.rotation.z = Math.sin(i * 1.7) * 0.5
        split.add(m)
      }
      tank.add(split)
      // and he is still alight: shoulders, back, crown and one arm
      const flames = []
      for (const [bn, x, y, z, w, hh] of [['chest', 0.19, 0.17, -0.03, 0.24, 0.42], ['chest', -0.2, 0.16, -0.05, 0.28, 0.5], ['chest', 0.03, 0.12, -0.2, 0.36, 0.62], ['head', 0.02, 0.13, -0.03, 0.2, 0.34], ['foreArmL', 0, -0.06, 0, 0.17, 0.28], ['handR', 0, 0.02, 0, 0.17, 0.26]]) {
        const f = makeFlame(w, hh, 2, true)
        f.position.set(x, y, z)
        f.userData.s = [w, hh, flames.length * 1.7]
        bone(ch, bn).add(f)
        flames.push(f)
      }
      return { weak: [M], ember: glow('ember'), tank, core: split, coreH: 1.28, flames }
    },
  },
}
// The upper half of a robe: a pale stole, a high collar and the mask.
function robeTop(c, i) {
  const { b, A } = c
  b.rigid('chest')
  for (const s of [-1, 1]) for (let k = 0; k < 6; k++) onSurf(b, A.torso, 1.45 - k * 0.058, s * (0.052 - k * 0.003), 1, 0.012, () => {
    b.box(0.05, 0.064, 0.007, { mat: 'cloth', color: '#a89c80' })
    if (k === 3) {
      b.box(0.008, 0.05, 0.009, { mat: 'metal', color: '#8a6a2a' })
      b.box(0.03, 0.008, 0.009, { mat: 'metal', color: '#8a6a2a', y: 0.008 })
    }
  })
  b.rigid('head')
  const Y = A.head.Y
  b.at({ y: Y(1.655), z: 0.03, rx: i === 2 ? 0.05 : -0.03, rz: [0, 0.03, -0.1, 0.08][i] }, () => mask(b, { seed: i }))
  // wide sleeves
  for (const s of ['L', 'R']) {
    b.bone('foreArm' + s)
    b.lathe([[0.125, -0.26], [0.118, -0.245], [0.07, -0.06], [0.055, 0.02]], { mat: 'clothDS', color: '#5a2230', seg: 16 })
  }
}
function robeSkirt() {
  const nu = 72
  const nv = 16
  const pos = new Float32Array((nu + 1) * (nv + 1) * 3)
  const uv = new Float32Array((nu + 1) * (nv + 1) * 2)
  const col = new Float32Array((nu + 1) * (nv + 1) * 3)
  const ix = []
  const c = new THREE.Color()
  const base = new THREE.Color('#5a2230')
  const dirt = new THREE.Color('#2a2018')
  for (let j = 0; j <= nv; j++) for (let i = 0; i <= nu; i++) {
    const k = j * (nu + 1) + i
    const v = j / nv
    uv[k * 2] = (i / nu) * 9
    uv[k * 2 + 1] = v * 3.4
    const pl = Math.sin((i / nu) * TAU * 14)
    c.copy(base).multiplyScalar(0.78 + 0.26 * pl)
    if (v > 0.72) c.lerp(dirt, smoothstep(0.72, 1, v) * (0.75 + 0.25 * Math.sin(i * 1.3)))
    col.set([c.r, c.g, c.b], k * 3)
    if (i < nu && j < nv) ix.push(k, k + nu + 1, k + 1, k + 1, k + nu + 1, k + nu + 2)
  }
  const g = new THREE.BufferGeometry()
  g.setAttribute('position', new THREE.BufferAttribute(pos, 3))
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2))
  g.setAttribute('color', new THREE.BufferAttribute(col, 3))
  g.setIndex(ix)
  const m = new THREE.Mesh(g, mat('clothDS'))
  m.castShadow = m.receiveShadow = true
  m.frustumCulled = false
  // hangs in pleats, drags behind and ripples as they move
  m.userData.sway = (t, sp, turn) => {
    for (let j = 0; j <= nv; j++) {
      const v = j / nv
      for (let i = 0; i <= nu; i++) {
        const a = (i / nu) * TAU
        const k = (j * (nu + 1) + i) * 3
        const pl = 1 + (0.02 + 0.07 * v) * Math.sin(a * 14) + 0.03 * v * Math.sin(a * 5 + 1.3)
        const rag = j === nv ? 0.05 * Math.sin(i * 2.7) * Math.sin(i * 0.9) : 0
        const wave = v * v * (0.015 + sp * 0.045) * Math.sin(t * (2 + sp * 3) - v * 4 + a * 3)
        // drawn in round the ribs, over three pairs of hips, then falling
        const top = smoothstep(0, 0.2, v)
        const rx = (0.21 + 0.16 * top + 0.23 * v * v) * pl + wave
        const rz = (0.165 + 0.13 * top + 0.27 * v * v) * pl + wave
        pos[k] = Math.cos(a) * rx + turn * v * v * 0.1
        pos[k + 1] = 0.24 - v * 1.19 + rag
        pos[k + 2] = Math.sin(a) * rz - 0.035 - 0.03 * top - v * v * sp * 0.2
      }
    }
    g.attributes.position.needsUpdate = true
    g.computeVertexNormals()
  }
  // tied with a rope
  const b = new Builder()
  b.torus(0.31, 0.018, { mat: 'canvas', color: '#b09a68', rx: PI / 2, sy: 0.8, y: 0.075, z: -0.055, ts2: 36 })
  b.torus(0.313, 0.016, { mat: 'canvas', color: '#9a8456', rx: PI / 2 + 0.03, sy: 0.8, y: 0.045, z: -0.055, ts2: 36 })
  for (const x of [-0.02, 0.03]) b.tube([[x, 0.06, 0.2], [x * 1.6, -0.1, 0.25], [x * 2, -0.34 - x, 0.3]], 0.014, { mat: 'canvas', color: '#a89060' })
  m.add(b.build())
  m.userData.sway(0, 0, 0)
  return m
}

// ---------------------------------------------------------------- poses
// o.k runs 0..1 through whichever stage it is in.
const wide = (k = 0.18, bend = 0) => {
  set('thighL', -bend, 0, k)
  set('thighR', -bend, 0, -k)
  set('shinL', bend * 1.8 + 0.05)
  set('shinR', bend * 1.8 + 0.05)
  set('footL', -bend * 0.85, 0, -k * 0.8)
  set('footR', -bend * 0.85, 0, k * 0.8)
}
const shake = (t, f = 31) => Math.sin(t * f) * 0.5 + Math.sin(t * f * 1.7 + 1) * 0.5
const breathe = (t, f = 1.3) => Math.sin(t * f)

Object.assign(ANIMS, {
  // every one of them has a way to say it is here
  bossroar(ch, t, o) {
    const k = o.k ?? 1
    const up = smoothstep(0, 0.35, k) * (1 - smoothstep(0.86, 1, k))
    const s = shake(t, 24) * up
    wide(0.2, 0.12)
    set('hips', -0.08 * up)
    set('spine', 0.35 - up * 0.65)
    set('chest', 0.2 - up * 0.4 + s * 0.03, s * 0.04, 0)
    set('neck', -0.1 - up * 0.25)
    set('head', -0.1 - up * 0.4 + s * 0.05, s * 0.06, 0)
    set('upperArmL', -0.3 - up * 0.5, 0, 0.3 + up * 0.85)
    set('upperArmR', -0.1 - up * 0.3, 0, -0.3 - up * 0.65)
    set('foreArmL', -0.5 - up * 0.4)
    set('foreArmR', -0.3 - up * 0.3)
    ch.jaw = 0.1 + up * 0.75
    ch.hipsY = -0.05
  },
  // ---------------- the Foreman
  foreman_idle(ch, t) {
    const b = breathe(t)
    wide(0.14, 0.1)
    set('hips', 0, 0.06, -0.05)
    set('spine', 0.36 + b * 0.025, 0, -0.08)
    set('chest', 0.2 + b * 0.03, -0.05, -0.08)
    set('neck', -0.15)
    set('head', -0.2 + b * 0.02, Math.sin(t * 0.7) * 0.25, 0.12)
    set('upperArmR', -0.18, 0, -0.2)
    set('foreArmR', -0.12)
    set('upperArmL', -0.25 + b * 0.04, 0, 0.32)
    set('foreArmL', -0.7)
    ch.hipsY = -0.05
  },
  foreman_walk(ch) {
    const { s, c } = gait(ch.phase, 0, true, 0.25)
    const land = Math.abs(c)
    set('hips', 0, s * 0.12, s * 0.08 - 0.05)
    set('spine', 0.42 + land * 0.05, 0, -s * 0.06 - 0.08)
    set('chest', 0.2, -s * 0.16, -0.06)
    set('neck', -0.2)
    set('head', -0.2, s * 0.1, 0.1)
    // the slab swings late, like the weight it is
    set('upperArmR', -0.25 + Math.sin(ch.phase - 0.8) * 0.22, 0, -0.24)
    set('foreArmR', -0.18 + Math.sin(ch.phase - 1.3) * 0.12)
    set('upperArmL', -0.3 - s * 0.45, 0, 0.3)
    set('foreArmL', -0.75 - Math.max(0, -s) * 0.3)
    ch.hipsY = -0.08 + land * 0.04
  },
  foreman_attack(ch, t, o) {
    const s = o.swing ?? 0
    const h = smoothstep(0, 0.45, s) * (1 - smoothstep(0.55, 1, s))
    wide(0.16, 0.14)
    set('spine', 0.35 + h * 0.2, h * 0.3 - 0.35, 0)
    set('chest', 0.2, h * 0.7 - 0.4, 0)
    set('head', -0.2, 0.2 - h * 0.4, 0)
    set('upperArmR', 0.2 - h * 1.5, 0, -0.45)
    set('foreArmR', -0.3)
    set('upperArmL', -0.4, 0, 0.5)
    set('foreArmL', -0.9)
    ch.hipsY = -0.08
  },
  foreman_slam_tell(ch, t, o) {
    const k = smoothstep(0, 0.75, o.k)
    const s = shake(t) * 0.03 * smoothstep(0.7, 1, o.k)
    wide(0.2 + k * 0.05, 0.1 + k * 0.05)
    set('hips', -0.1 * k, -0.2 * k, 0)
    set('spine', 0.35 - 0.6 * k + s, -0.15 * k, 0.12 * k)
    set('chest', 0.2 - 0.45 * k, -0.25 * k, 0.1 * k)
    set('neck', -0.1)
    set('head', -0.1 - 0.1 * k, 0.25 * k, 0)
    set('upperArmR', -0.2 - 2.75 * k + s, 0, -0.2 + 0.1 * k)
    set('foreArmR', -0.15 - 0.45 * k)
    set('upperArmL', -0.3 - 1.3 * k, 0, 0.35 + 0.35 * k)
    set('foreArmL', -0.7 + 0.2 * k)
    ch.jaw = 0.2 + k * 0.4
    ch.hipsY = -0.05 - 0.03 * k
  },
  foreman_slam(ch, t, o) {
    wide(0.26, 0.42)
    set('hips', 0.2, 0.1, 0)
    set('spine', 0.75)
    set('chest', 0.4, 0.15, -0.1)
    set('neck', -0.45)
    set('head', -0.35)
    set('upperArmR', -0.95, 0, -0.05)
    set('foreArmR', -0.05)
    set('upperArmL', 0.5, 0, 0.8)
    set('foreArmL', -0.5)
    ch.jaw = 0.6
    ch.hipsY = -0.26
  },
  // the slab is in the ground: heaving at it
  foreman_weak(ch, t) {
    const h = Math.max(0, Math.sin(t * 5.2)) ** 2
    wide(0.28, 0.45 - h * 0.12)
    set('hips', 0.2)
    set('spine', 0.8 - h * 0.18, 0, h * 0.05)
    set('chest', 0.42 - h * 0.1, 0.12, -0.08)
    set('neck', -0.3)
    set('head', -0.2 + h * 0.3, Math.sin(t * 5) * 0.12, 0)
    set('upperArmR', -0.98 + h * 0.1, 0, -0.05)
    set('foreArmR', -0.05)
    set('upperArmL', -1.0, 0, -0.1)
    set('foreArmL', -0.5 - h * 0.15)
    ch.jaw = 0.25 + h * 0.4
    ch.hipsY = -0.27 + h * 0.05
  },
  foreman_hurl_tell(ch, t, o) {
    const k = smoothstep(0, 0.8, o.k)
    wide(0.22, 0.2)
    set('hips', 0, -0.35 * k, 0)
    set('spine', 0.4, -0.35 * k, 0)
    set('chest', 0.25, -0.6 * k, 0)
    set('head', -0.25, 0.9 * k, 0)
    set('upperArmR', -0.2 + 1.05 * k, 0, -0.4)
    set('foreArmR', -0.2)
    set('upperArmL', -0.4 - 0.9 * k, 0, 0.2)
    set('foreArmL', -0.4)
    ch.hipsY = -0.12
  },
  foreman_hurl(ch) {
    wide(0.24, 0.2)
    set('hips', 0, 0.3, 0)
    set('spine', 0.3, 0.3, 0)
    set('chest', 0.1, 0.55, 0)
    set('head', -0.2, -0.6, 0)
    set('upperArmR', -2.0, 0, -0.1)
    set('foreArmR', -0.1)
    set('upperArmL', 0.4, 0, 0.5)
    set('foreArmL', -0.6)
    ch.jaw = 0.5
    ch.hipsY = -0.08
  },
  // ---------------- Bullbar
  bullbar_idle(ch, t) {
    const b = breathe(t, 2.2)
    wide(0.16, 0.22)
    set('spine', 0.45 + b * 0.04)
    set('chest', 0.12 + b * 0.03)
    set('neck', -0.25)
    set('head', -0.25 + b * 0.03, Math.sin(t * 1.1) * 0.2, 0)
    set('upperArmL', -0.15 + b * 0.05, 0, 0.42)
    set('upperArmR', -0.15 + b * 0.05, 0, -0.42)
    set('foreArmL', -0.55)
    set('foreArmR', -0.55)
    ch.jaw = 0.15 + Math.max(0, b) * 0.15
    ch.hipsY = -0.12
  },
  bullbar_walk(ch) {
    const { s, c } = gait(ch.phase, 0.15, true)
    set('hips', 0, s * 0.14, s * 0.05)
    set('spine', 0.5, 0, -s * 0.05)
    set('chest', 0.12, -s * 0.24, s * 0.05)
    set('neck', -0.3)
    set('head', -0.25, s * 0.12, 0)
    set('upperArmL', -0.2 + s * 0.5, 0, 0.38)
    set('upperArmR', -0.2 - s * 0.5, 0, -0.38)
    set('foreArmL', -0.6)
    set('foreArmR', -0.6)
    ch.hipsY = -0.14 + Math.abs(c) * 0.04
  },
  bullbar_attack(ch, t, o) {
    const s = o.swing ?? 0
    const h = smoothstep(0, 0.4, s) * (1 - smoothstep(0.6, 1, s))
    wide(0.2, 0.25)
    set('spine', 0.55 - h * 0.35)
    set('chest', 0.25 - h * 0.35)
    set('neck', -0.2)
    set('head', -0.2)
    set('upperArmL', -0.4 - h * 0.5, 0, 0.5)
    set('upperArmR', -0.4 - h * 0.5, 0, -0.5)
    set('foreArmL', -0.9)
    set('foreArmR', -0.9)
    ch.hipsY = -0.14
  },
  // pawing the ground
  bullbar_charge_tell(ch, t, o) {
    const k = smoothstep(0, 0.4, o.k)
    const p = Math.max(0, Math.sin(o.k * PI * 6 - 0.6))
    wide(0.14, 0.34)
    set('thighR', -0.1 + 0.55 * (1 - p) * k, 0, -0.1)
    set('shinR', 0.5 + p * 0.9 * k)
    set('footR', 0.2)
    set('hips', 0.18 * k)
    set('spine', 0.45 + 0.42 * k)
    set('chest', 0.12 + 0.12 * k, 0, shake(t) * 0.03 * k)
    set('neck', -0.45 * k)
    set('head', -0.3 * k)
    set('upperArmL', -0.15 + 0.95 * k, 0, 0.4)
    set('upperArmR', -0.15 + 0.95 * k, 0, -0.4)
    set('foreArmL', -0.7)
    set('foreArmR', -0.7)
    ch.jaw = 0.4 * k
    ch.hipsY = -0.16 - 0.08 * k
  },
  bullbar_charge(ch) {
    const { s, c } = gait(ch.phase, 1, false)
    set('hips', 0.15, s * 0.12, 0)
    set('spine', 0.82)
    set('chest', 0.18, -s * 0.1, 0)
    set('neck', -0.5)
    set('head', -0.35)
    set('upperArmL', 0.75 + s * 0.25, 0, 0.4)
    set('upperArmR', 0.75 - s * 0.25, 0, -0.4)
    set('foreArmL', -0.8)
    set('foreArmR', -0.8)
    ch.jaw = 0.55
    ch.hipsY = -0.16 + Math.abs(c) * 0.08
  },
  bullbar_weak(ch, t) {
    const w = Math.sin(t * 3)
    set('thighL', -1.35, 0, 0.2)
    set('shinL', 1.5)
    set('footL', -0.15)
    set('thighR', 0.1, 0, -0.18)
    set('shinR', 1.55)
    set('footR', 0.6)
    set('hips', 0.05, w * 0.05, w * 0.06)
    set('spine', 0.62 + w * 0.04, 0, w * 0.08)
    set('chest', 0.3, w * 0.1, 0)
    set('neck', 0.15)
    set('head', 0.2, Math.sin(t * 9) * 0.3, w * 0.2)
    set('upperArmL', -0.95, 0, 0.12)
    set('foreArmL', -0.2)
    set('upperArmR', -0.5, 0, -0.25)
    set('foreArmR', -0.5)
    ch.jaw = 0.3
    ch.hipsY = -0.4
  },
  bullbar_horn_tell(ch, t, o) {
    const k = smoothstep(0, 0.8, o.k)
    wide(0.2, 0.3 + 0.15 * k)
    set('spine', 0.5 + 0.35 * k)
    set('chest', 0.15 + 0.15 * k)
    set('neck', -0.1)
    set('head', 0.05)
    set('upperArmL', 0.3 * k, 0, 0.5)
    set('upperArmR', 0.3 * k, 0, -0.5)
    set('foreArmL', -0.8)
    set('foreArmR', -0.8)
    ch.hipsY = -0.16 - 0.14 * k
  },
  bullbar_horn(ch) {
    wide(0.24, 0.05)
    set('spine', -0.2)
    set('chest', -0.25)
    set('neck', -0.1)
    set('head', -0.3)
    set('upperArmL', -1.2, 0, 0.75)
    set('upperArmR', -1.2, 0, -0.75)
    set('foreArmL', -0.5)
    set('foreArmR', -0.5)
    ch.jaw = 0.7
  },
  // ---------------- the Matron
  matron_idle(ch, t) {
    const b = breathe(t, 1.1)
    wide(0.16, 0.08)
    set('hips', 0, 0, Math.sin(t * 0.6) * 0.05)
    set('spine', 0.12 + b * 0.02, 0, -Math.sin(t * 0.6) * 0.05)
    set('chest', 0.18 + b * 0.02)
    set('neck', 0.05)
    set('head', 0.12, Math.sin(t * 0.5) * 0.35, 0.18)
    // arms round what she carries
    set('upperArmL', -0.55, 0.2, 0.25)
    set('upperArmR', -0.55, -0.2, -0.25)
    set('foreArmL', -1.15 + b * 0.05, 0, -0.45)
    set('foreArmR', -1.15 - b * 0.05, 0, 0.45)
    ch.hipsY = -0.03
  },
  matron_walk(ch) {
    const { s, c } = gait(ch.phase, 0, true, 0.1)
    set('hips', 0, s * 0.1, s * 0.13)
    set('spine', 0.14, 0, -s * 0.14)
    set('chest', 0.16, -s * 0.08, -s * 0.05)
    set('head', 0.05, 0, 0.15 + s * 0.12)
    set('upperArmL', -0.55, 0.2, 0.28 + s * 0.05)
    set('upperArmR', -0.55, -0.2, -0.28 + s * 0.05)
    set('foreArmL', -1.1, 0, -0.45)
    set('foreArmR', -1.1, 0, 0.45)
    ch.hipsY = -0.04 + Math.abs(c) * 0.03
  },
  matron_attack(ch, t, o) {
    const s = o.swing ?? 0
    const h = smoothstep(0, 0.4, s) * (1 - smoothstep(0.6, 1, s))
    wide(0.16, 0.1)
    set('spine', 0.2 + h * 0.3)
    set('chest', 0.2, 0.3 - h * 0.6, 0)
    set('head', 0, 0, 0.1)
    set('upperArmL', -0.8 - h * 0.7, 0, 0.7 - h * 0.7)
    set('upperArmR', -0.8 - h * 0.7, 0, -0.7 + h * 0.7)
    set('foreArmL', -0.6)
    set('foreArmR', -0.6)
    ch.jaw = 0.4
  },
  matron_litter_tell(ch, t, o) {
    const k = smoothstep(0, 0.3, o.k)
    const s = shake(t, 20) * (0.02 + 0.05 * o.k)
    wide(0.24, 0.32 * k)
    set('hips', 0.1 * k)
    set('spine', 0.12 + 0.35 * k + s)
    set('chest', 0.18 + 0.3 * k, 0, s)
    set('neck', -0.3 * k)
    set('head', -0.5 * k + s, 0, 0.1)
    set('upperArmL', -0.75, 0, 0.35)
    set('upperArmR', -0.75, 0, -0.35)
    set('foreArmL', -0.4)
    set('foreArmR', -0.4)
    ch.jaw = 0.25 + 0.6 * o.k
    ch.hipsY = -0.18 * k
  },
  matron_litter: (ch, t, o) => ANIMS.matron_litter_tell(ch, t, { k: 1 }),
  matron_weak(ch, t) {
    const b = breathe(t, 4)
    wide(0.24, 0.36)
    set('spine', 0.5 + b * 0.05)
    set('chest', 0.4 + b * 0.05)
    set('neck', 0.2)
    set('head', 0.3, 0, 0.2)
    set('upperArmL', -0.7, 0, 0.1)
    set('upperArmR', -0.7, 0, -0.1)
    set('foreArmL', -0.3)
    set('foreArmR', -0.3)
    ch.jaw = 0.4
    ch.hipsY = -0.2
  },
  matron_spew_tell(ch, t, o) {
    const k = smoothstep(0, 0.7, o.k)
    const s = shake(t, 26) * 0.04 * k
    wide(0.2, 0.12)
    set('spine', 0.12 - 0.5 * k)
    set('chest', 0.18 - 0.4 * k + s)
    set('neck', -0.35 * k)
    set('head', -0.55 * k + s)
    set('upperArmL', -0.4 + 0.5 * k, 0, 0.6 * k + 0.2)
    set('upperArmR', -0.4 + 0.5 * k, 0, -0.6 * k - 0.2)
    set('foreArmL', -0.8)
    set('foreArmR', -0.8)
    ch.jaw = 0.1 + 0.4 * k
  },
  matron_spew(ch, t) {
    const s = shake(t, 34) * 0.05
    wide(0.22, 0.22)
    set('spine', 0.55 + s)
    set('chest', 0.35)
    set('neck', -0.4)
    set('head', -0.35 + s, Math.sin(t * 8) * 0.3, 0)
    set('upperArmL', 0.55, 0, 0.6)
    set('upperArmR', 0.55, 0, -0.6)
    set('foreArmL', -0.4)
    set('foreArmR', -0.4)
    ch.jaw = 1
    ch.hipsY = -0.12
  },
  // ---------------- the Choir (each of the three plays these, a beat apart)
  choir_idle(ch, t) {
    const q = t * 0.9 + (ch.voiceAt || 0)
    legsUnder(ch, t)
    set('spine', 0.06 + Math.sin(q) * 0.04, 0, Math.sin(q * 0.7) * 0.06)
    set('chest', 0.05)
    set('neck', 0.05, 0, Math.sin(q * 0.8) * 0.12)
    set('head', 0.12 + Math.sin(q * 1.1) * 0.06, Math.sin(q * 0.6) * 0.25, Math.sin(q * 0.8) * 0.15)
    // hands together
    set('upperArmL', -0.75, 0.15, -0.1)
    set('upperArmR', -0.75, -0.15, 0.1)
    set('foreArmL', -1.25, 0, -0.55)
    set('foreArmR', -1.25, 0, 0.55)
    ch.jaw = 0.12 + Math.max(0, Math.sin(q * 2)) * 0.1
  },
  choir_walk(ch, t) {
    ANIMS.choir_idle(ch, t)
    legsUnder(ch, t, 1)
    const q = Math.sin(t * 2.4 + (ch.voiceAt || 0))
    set('spine', 0.16, 0, q * 0.05)
    set('head', 0.05, q * 0.12, q * 0.12)
  },
  choir_attack(ch, t, o) {
    const s = o.swing ?? 0
    const h = smoothstep(0, 0.4, s) * (1 - smoothstep(0.6, 1, s))
    legsUnder(ch, t)
    set('spine', 0.1 + h * 0.4)
    set('chest', 0.1, 0.4 - h * 0.9, 0)
    set('upperArmL', -1.4, 0, 0.8 - h * 1.2)
    set('upperArmR', -1.4, 0, -0.8 + h * 1.2)
    set('foreArmL', -0.3)
    set('foreArmR', -0.3)
    ch.jaw = 0.5
  },
  choir_hymn_tell(ch, t, o) {
    const k = smoothstep(0, 0.85, o.k)
    legsUnder(ch, t)
    set('hips', -0.04 * k)
    set('spine', 0.06 - 0.28 * k)
    set('chest', 0.05 - 0.3 * k + shake(t, 28) * 0.015 * k)
    set('neck', -0.25 * k)
    set('head', 0.1 - 0.45 * k, 0, 0)
    set('upperArmL', -0.75 - 0.6 * k, 0, -0.1 + 1.5 * k)
    set('upperArmR', -0.75 - 0.6 * k, 0, 0.1 - 1.5 * k)
    set('foreArmL', -1.25 + 1.0 * k, 0, -0.5 + 0.5 * k)
    set('foreArmR', -1.25 + 1.0 * k, 0, 0.5 - 0.5 * k)
    ch.jaw = 0.1 + 0.5 * k
  },
  choir_hymn(ch, t) {
    const s = shake(t + (ch.voiceAt || 0), 22)
    legsUnder(ch, t)
    set('spine', -0.1 + s * 0.02)
    set('chest', -0.12 + s * 0.02)
    set('neck', -0.2)
    set('head', -0.35 + s * 0.05, s * 0.05, s * 0.04)
    set('upperArmL', -1.0, 0, 1.75 + s * 0.05)
    set('upperArmR', -1.0, 0, -1.75 - s * 0.05)
    set('foreArmL', -0.3)
    set('foreArmR', -0.3)
    ch.jaw = 0.95
  },
  choir_weak(ch, t) {
    const q = Math.max(0, Math.sin(t * 6 + (ch.voiceAt || 0)))
    legsUnder(ch, t)
    set('spine', 0.55 + q * 0.12)
    set('chest', 0.4 + q * 0.12)
    set('neck', 0.2)
    set('head', 0.3 + q * 0.15, 0, 0)
    // hands at the throat
    set('upperArmL', -0.7, 0.2, -0.05)
    set('upperArmR', -0.7, -0.2, 0.05)
    set('foreArmL', -2.1, 0, -0.35)
    set('foreArmR', -2.1, 0, 0.35)
    ch.jaw = 0.3 + q * 0.4
  },
  choir_lash_tell(ch, t, o) {
    const k = smoothstep(0, 0.8, o.k)
    legsUnder(ch, t)
    set('spine', 0.05, -0.4 * k, 0)
    set('chest', 0.05, -0.5 * k, 0)
    set('head', 0, 0.6 * k, 0)
    set('upperArmL', -1.5 * k, 0, 0.3)
    set('upperArmR', -1.2 * k, 0, -1.3 * k)
    set('foreArmL', -0.6)
    set('foreArmR', -0.3)
    ch.jaw = 0.3
  },
  choir_lash(ch, t) {
    legsUnder(ch, t)
    set('spine', 0.35, 0.4, 0)
    set('chest', 0.2, 0.6, 0)
    set('head', -0.2, -0.5, 0)
    set('upperArmL', -1.3, 0, 1.2)
    set('upperArmR', -1.6, 0, 0.4)
    set('foreArmL', -0.1)
    set('foreArmR', -0.1)
    ch.jaw = 0.7
  },
  // ---------------- the Cinder
  cinder_idle(ch, t) {
    const b = breathe(t, 1.8)
    wide(0.14, 0.06)
    set('spine', 0.2 + b * 0.03)
    set('chest', 0.14 + b * 0.05)
    set('head', -0.05, Math.sin(t * 0.8) * 0.3, 0)
    set('upperArmL', -0.1 + b * 0.05, 0, 0.35)
    set('upperArmR', -0.1 + b * 0.05, 0, -0.35)
    set('foreArmL', -0.45)
    set('foreArmR', -0.45)
    ch.jaw = 0.1 + Math.max(0, -b) * 0.2
    ch.hipsY = -0.03
  },
  cinder_walk(ch) {
    const { s, c } = gait(ch.phase, 0.05, true)
    set('hips', 0, s * 0.1, s * 0.04)
    set('spine', 0.28)
    set('chest', 0.12, -s * 0.16, 0)
    set('head', -0.15, s * 0.08, 0)
    set('upperArmL', -0.15 + s * 0.35, 0, 0.32)
    set('upperArmR', -0.15 - s * 0.35, 0, -0.32)
    set('foreArmL', -0.5)
    set('foreArmR', -0.5)
    ch.hipsY = -0.06 + Math.abs(c) * 0.04
  },
  cinder_attack(ch, t, o) {
    const s = o.swing ?? 0
    const h = smoothstep(0, 0.4, s) * (1 - smoothstep(0.6, 1, s))
    wide(0.16, 0.12)
    set('spine', 0.2 + h * 0.35)
    set('chest', 0.15, -0.5 + h * 1.0, 0)
    set('head', -0.1)
    set('upperArmR', -2.4 + h * 1.4, 0, -0.3)
    set('foreArmR', -0.8 + h * 0.5)
    set('upperArmL', -0.4, 0, 0.5)
    set('foreArmL', -0.9)
    ch.jaw = 0.4
  },
  cinder_pitch_tell(ch, t, o) {
    const k = smoothstep(0, 0.75, o.k)
    wide(0.2, 0.12)
    set('hips', 0, -0.25 * k, 0)
    set('spine', 0.15 - 0.2 * k, -0.25 * k, 0)
    set('chest', 0.1 - 0.15 * k, -0.45 * k, 0)
    set('head', -0.05, 0.6 * k, 0)
    set('upperArmR', -0.1 - 2.6 * k, 0, -0.55 * k - 0.2)
    set('foreArmR', -0.45 - 1.0 * k)
    set('upperArmL', -0.1 - 1.3 * k, 0, 0.3)
    set('foreArmL', -0.3)
    ch.jaw = 0.3
  },
  cinder_pitch(ch) {
    wide(0.22, 0.18)
    set('hips', 0, 0.25, 0)
    set('spine', 0.45, 0.25, 0)
    set('chest', 0.2, 0.45, 0)
    set('head', -0.3, -0.5, 0)
    set('upperArmR', -0.9, 0, 0.1)
    set('foreArmR', -0.15)
    set('upperArmL', 0.4, 0, 0.45)
    set('foreArmL', -0.7)
    ch.jaw = 0.5
    ch.hipsY = -0.08
  },
  // curls up round it, shaking
  cinder_flare_tell(ch, t, o) {
    const k = smoothstep(0, 0.5, o.k)
    const s = shake(t, 38) * 0.05 * o.k
    wide(0.2, 0.5 * k)
    set('spine', 0.2 + 0.5 * k + s)
    set('chest', 0.14 + 0.35 * k + s)
    set('neck', 0.2 * k)
    set('head', 0.3 * k)
    set('upperArmL', -0.9 * k, 0.4 * k, 0.2)
    set('upperArmR', -0.9 * k, -0.4 * k, -0.2)
    set('foreArmL', -0.45 - 1.2 * k, 0, -0.6 * k)
    set('foreArmR', -0.45 - 1.2 * k, 0, 0.6 * k)
    ch.hipsY = -0.3 * k
  },
  cinder_flare(ch, t) {
    const s = shake(t, 30) * 0.04
    wide(0.26, 0.06)
    set('spine', -0.25 + s)
    set('chest', -0.3 + s)
    set('neck', -0.2)
    set('head', -0.4)
    set('upperArmL', -0.4, 0, 1.45)
    set('upperArmR', -0.4, 0, -1.45)
    set('foreArmL', -0.2)
    set('foreArmR', -0.2)
    ch.jaw = 0.95
  },
  cinder_weak(ch, t) {
    const b = Math.sin(t * 4.5)
    wide(0.2, 0.4)
    set('spine', 0.7 + b * 0.06)
    set('chest', 0.35 + b * 0.1)
    set('neck', -0.05)
    set('head', 0.15 - b * 0.1)
    // hands on his knees
    set('upperArmL', -0.95, 0, 0.12)
    set('upperArmR', -0.95, 0, -0.12)
    set('foreArmL', -0.12)
    set('foreArmR', -0.12)
    ch.jaw = 0.35 + b * 0.25
    ch.hipsY = -0.22
  },
  // the Matron's litter, still finding its feet
  brood(ch, t) {
    ANIMS.zcrawl(ch, t)
  },
})
function legsUnder(ch, t, go = 0) {
  const s = go ? Math.sin(ch.phase) * 0.22 : 0
  set('thighL', -s, 0, 0.02)
  set('thighR', s, 0, -0.02)
  set('shinL', 0.1 + Math.max(0, s) * 0.6)
  set('shinR', 0.1 + Math.max(0, -s) * 0.6)
  ch.hipsY = go ? Math.sin(t * 2.4) * 0.012 : Math.sin(t * 0.9) * 0.008
}

// ---------------------------------------------------------------- made whole
export function bossCharacter(kind) {
  const D = MADE[kind]
  const ch = new Character({ ...D.spec, face: {}, seed: { foreman: 21, bullbar: 34, matron: 55, choir: 41, cinder: 63 }[kind], level: 0, res: 1, zombie: { kind: D.spec.kind, boss: true }, finish: D.finish, cacheKey: 'boss|' + kind })
  for (const [n, k] of Object.entries(D.bones || {})) bone(ch, n).scale.setScalar(k)
  // broader than they are tall
  ch.mesh.scale.set(D.wide || 1, 1, D.wide || 1)
  ch.mesh.boundingSphere = new THREE.Sphere(new THREE.Vector3(0, 0.95, 0), 2.4)
  ch.zt = { armL: 0, armR: 0, tilt: 0, drag: 0, hunch: 0.5, droop: 0 }
  const B = D.make(ch)
  B.kind = kind
  B.glow = 0
  B.t = Math.random() * 9
  for (const m of B.weak) m.userData.base ??= m.emissive.clone()
  ch.B = B
  return ch
}
// Everything on it that moves by itself. st: { anim, k, open (0..1), speed,
// turn, rage }
// Crouched, kneeling or bent double, the lowest foot still stands on the
// ground: the poses only say how the legs fold. `lift` keeps a running
// stride's moment in the air.
const FEET = [['footL', 0, -0.075, 0.13], ['footR', 0, -0.075, 0.13], ['footL', 0, -0.075, -0.05], ['footR', 0, -0.075, -0.05], ['shinL', 0, 0, 0.06], ['shinR', 0, 0, 0.06]]
const _f = new THREE.Vector3()
function plant(ch, dt, st) {
  ch.mesh.updateMatrixWorld(true)
  let low = 9
  for (const [n, x, y, z] of FEET) low = Math.min(low, bone(ch, n).localToWorld(_f.set(x, y, z)).y)
  const s = ch.root.scale.y || 1
  _f.setFromMatrixPosition(ch.root.matrixWorld)
  let off = (low - _f.y) / s
  if (st.dead) off = Math.min(0, off) * 0
  else if (off > 0 && st.speed > 2.5) off = 0
  const want = ch.mesh.position.y - off
  ch.mesh.position.y += (clamp(want, -0.7, 0.7) - ch.mesh.position.y) * (st.snap ? 1 : 1 - Math.exp(-dt * 22))
}
export function tickBoss(ch, dt, st) {
  const B = ch.B
  if (B.kind !== 'choir') plant(ch, dt, st)
  B.t += dt
  const t = B.t
  // the weak spot: a dull glow at rest, a gold beat when it is open
  B.glow += ((st.open || 0) - B.glow) * (1 - Math.exp(-dt * 10))
  const beat = 0.75 + 0.25 * Math.sin(t * 13)
  for (const m of B.weak) {
    m.emissive.copy(m.userData.base).lerp(GOLD, Math.min(1, B.glow * 1.4))
    m.emissiveIntensity = m.userData.ei * (0.8 + 0.2 * Math.sin(t * 2.3)) * (1 + (st.rage ? 0.9 : 0)) + B.glow * beat * 5.5
  }
  if (B.kind === 'foreman' || B.kind === 'bullbar') B.core?.scale.setScalar(1 + B.glow * (0.16 + 0.1 * Math.sin(t * 13)))
  if (B.lamps) {
    const charge = st.anim?.startsWith('bullbar_charge') ? 2.2 : 1
    B.lamps[0].material.emissiveIntensity = (st.dead ? 0.1 : 5) * charge
    // the other has a bad wire
    const bad = Math.sin(t * 31) * Math.sin(t * 7.3) > 0.35 ? 0.15 : 1
    B.lamps[1].material.emissiveIntensity = (st.dead ? 0 : 4) * bad * charge
  }
  if (B.sacs) {
    const swell = st.anim === 'matron_litter_tell' ? st.k : st.anim === 'matron_weak' || st.anim === 'matron_litter' ? 0.5 : 0
    B.sacs.forEach((g, i) => {
      const beat = Math.sin(t * (2.1 + (i % 4) * 0.35) + i * 1.9)
      const s = (1 + beat * 0.05 + swell * (0.16 + 0.1 * Math.sin(t * 17 + i))) * (st.dead ? 0.72 : 1)
      g.scale.set(s, s * (1 - beat * 0.03), s)
    })
  }
  if (B.subs) {
    B.subs.forEach((c, i) => {
      c.voiceAt = 2.1 * (i + 1)
      c.zt = ch.zt
      c.update(dt, st.dead ? 'choir_weak' : st.anim, { k: clamp((st.k ?? 1) - 0.06 * (i + 1), 0, 1), speed: st.speed || 0, swing: st.swing })
    })
    B.robe.userData.sway(t, Math.min(1.2, st.speed || 0), clamp(st.turn || 0, -1, 1))
    const sing = st.anim === 'choir_hymn' ? 1 : st.anim === 'choir_hymn_tell' ? st.k * 0.7 : 0
    if (sing) for (const m of B.weak) m.emissiveIntensity += sing * 5
    B.throats.forEach((m) => {
      m.userData.s ||= m.scale.clone()
      // nothing to see in their mouths until they draw breath
      const lit = Math.max(sing, B.glow, st.anim === 'choir_hymn_tell' ? 0.4 : 0)
      m.visible = lit > 0.03
      m.scale.copy(m.userData.s).multiplyScalar(0.55 + lit * 1.1)
    })
  }
  if (B.flames) {
    // low when he is wet or spent, tall when he is about to go up
    const want = st.dead ? 0 : st.wet ? 0.3 : (st.rage ? 1.35 : 1) * (1 - B.glow * 0.6) * (st.anim === 'cinder_flare_tell' ? 1 + st.k * 1.5 : 1)
    B.fire = (B.fire ?? 1) + (want - (B.fire ?? 1)) * Math.min(1, dt * (st.dead ? 1.2 : 6))
    for (const f of B.flames) {
      const [w, hh, o] = f.userData.s
      f.visible = B.fire > 0.04
      f.scale.set(w * Math.max(0.01, Math.sqrt(B.fire)), hh * Math.max(0.01, B.fire * (1 + 0.14 * Math.sin(t * 5 + o))), 1)
    }
  }
  if (B.ember) B.ember.emissiveIntensity = st.dead ? Math.max(0.15, B.ember.emissiveIntensity - dt * 0.8) : (st.wet ? 1.1 : 2.6) + 1.1 * Math.sin(t * 3.1) * Math.sin(t * 1.3) + (st.anim === 'cinder_flare_tell' ? st.k * 7 : 0) + (st.rage ? 1.6 : 0) - B.glow * 1.6
}
export function disposeBoss(ch) {
  for (const c of ch.B?.subs || []) c.dispose()
  for (const f of ch.B?.flames || []) dropFlame(f)
}

// What it throws: a lump of the site, or of its own burning.
let ROCK = null
export function makeRubble(kind) {
  const g = new THREE.Group()
  const fire = kind === 'cinder'
  if (!fire) {
    ROCK ??= chunkGeo(0.62, 0.5, 0.55, 9, 8)
    const m = new THREE.Mesh(ROCK.clone(), mat('concrete'))
    m.castShadow = true
    g.add(m)
  } else {
    const m = new THREE.Mesh(new THREE.IcosahedronGeometry(0.24, 1), glow('pitch', '#2a1208', '#ff6a18', 5))
    g.add(m)
  }
  return g
}

// ---------------------------------------------------------------- what is left of them
// A post by the gate with a piece of it, one mark cut for every time.
export function trophyModel(kind, n = 1) {
  const b = new Builder()
  const WOOD = '#8a6a48'
  // stones packed round the foot, and the post
  const r = seeded(kind.length * 31 + 7)
  for (let i = 0; i < 9; i++) b.at({ x: Math.cos((i / 9) * TAU) * (0.24 + r() * 0.05), z: Math.sin((i / 9) * TAU) * (0.24 + r() * 0.05), y: 0.05, ry: i }, () => chunk(b, 0.2, 0.15, 0.17, { seed: i + 3, cuts: 6, color: i % 2 ? '#8e8a80' : '#a29c8e' }))
  const post = (h, x = 0, z = 0, w = 0.13) => {
    b.box(w, h, w, { mat: 'wood', color: WOOD, x, y: h / 2, z })
    b.torus(w * 0.72, 0.014, { mat: 'canvas', color: '#a89468', rx: PI / 2, x, y: h * 0.78, z, ts2: 14 })
    b.torus(w * 0.72, 0.014, { mat: 'canvas', color: '#9a865a', rx: PI / 2, x, y: h * 0.78 - 0.026, z, ts2: 14 })
  }
  const tally = (z, y) => {
    for (let i = 0; i < Math.min(5, n); i++) b.box(i === 4 ? 0.1 : 0.009, i === 4 ? 0.009 : 0.055, 0.006, { mat: 'plain', color: '#e8dcc0', x: i === 4 ? 0 : -0.036 + i * 0.024, y, z, rz: i === 4 ? 0.5 : 0 })
  }
  const lights = []
  if (kind === 'foreman') {
    post(1.05, 0, 0, 0.17)
    tally(0.089, 0.6)
    b.at({ y: 1.34, rz: 0.1, rx: PI }, () => {
      chunk(b, 0.44, 0.58, 0.36, { seed: 3, cuts: 8 })
      chunk(b, 0.24, 0.28, 0.2, { seed: 14, y: -0.26, x: -0.17, z: 0.06, rz: 0.5, color: '#c4beb0' })
      chunk(b, 0.2, 0.2, 0.2, { seed: 15, y: -0.3, x: 0.16, z: -0.05, rz: -0.4 })
      b.box(0.03, 0.38, 0.27, { mat: 'tiles', color: '#7a9a98', x: -0.216, y: 0.02 })
      for (const [x, z, k] of [[-0.12, 0.08, 0.2], [0.02, 0.1, 0.28], [0.13, 0, 0.18], [-0.03, -0.1, 0.24]]) rebar(b, [[x, -0.2, z], [x * 1.05, -0.34, z], [x * 1.2 + 0.03, -0.32 - k, z * 1.3 + 0.02], [x * 1.3 + 0.08, -0.35 - k * 1.15, z * 1.2 + 0.06]])
    })
    b.at({ x: 0.17, y: 1.04, z: 0.12, rz: -0.35, rx: 0.2 }, () => {
      b.lathe([[0.112, 0], [0.105, 0.035], [0.07, 0.078], [0.001, 0.09]], { mat: 'gloss', color: '#e8b020', seg: 20 })
      b.add(new THREE.RingGeometry(0.1, 0.145, 22).rotateX(-PI / 2), { mat: 'clothDS', color: '#d8a018', z: 0.015 })
    })
  } else if (kind === 'bullbar') {
    post(1.45, -0.32)
    post(1.45, 0.32)
    tally(0.05, 0.3)
    b.at({ y: 1.12, z: 0.1 }, () => {
      b.box(0.72, 0.32, 0.05, { mat: 'metal', color: '#22211f', r: 0.012 })
      for (let i = 0; i < 8; i++) b.box(0.66, 0.015, 0.03, { mat: 'chrome', color: '#b8b8b4', y: -0.12 + i * 0.035, z: 0.022, rz: i === 5 ? 0.04 : 0 })
      for (const s of [-1, 1]) {
        b.cyl(0.095, 0.08, 0.09, { mat: 'chrome', color: '#a8a8a4', rx: PI / 2, x: s * 0.47, seg: 20 })
        b.sphere(0.084, { mat: 'nightGlow', color: '#fff0d0', x: s * 0.47, z: 0.045, sz: 0.4 })
        lights.push([s * 0.47, 1.12, 0.16])
      }
      b.box(0.19, 0.07, 0.012, { mat: 'paint', color: '#d8cfa8', y: -0.21, z: 0.03, rz: -0.06 })
      const bar = { mat: 'steel', color: '#8e8c86', seg: 10, tseg: 24 }
      b.tube([[-0.62, 0.02, 0.02], [-0.5, 0.03, 0.17], [0, 0.03, 0.2], [0.5, 0.0, 0.16], [0.6, -0.05, 0.02]], 0.03, bar)
      b.tube([[-0.36, -0.2, 0.15], [-0.36, 0.05, 0.19], [-0.3, 0.27, 0.16], [0, 0.3, 0.15], [0.32, 0.24, 0.15], [0.34, 0, 0.19], [0.33, -0.2, 0.15]], 0.024, bar)
    })
  } else if (kind === 'matron') {
    b.box(0.5, 0.62, 0.5, { mat: 'planks', color: '#8a7a62', y: 0.35 })
    b.box(0.56, 0.05, 0.56, { mat: 'wood', color: WOOD, y: 0.68 })
    tally(0.262, 0.42)
    b.lathe([[0.001, 0], [0.19, 0.005], [0.2, 0.03], [0.2, 0.44], [0.16, 0.5], [0.15, 0.54]], { mat: 'glass', color: '#c8e0c8', y: 0.71, seg: 26 })
    b.cyl(0.16, 0.16, 0.05, { mat: 'metal', color: '#8a8478', y: 1.27, seg: 24 })
    b.torus(0.17, 0.008, { mat: 'steel', color: '#a8a8a0', y: 1.23, rx: PI / 2 })
    b.add(lump(0.12, 3, 0.16), { material: glow('jar', '#a8a060', '#8ab020', 1.1), y: 0.95 })
    b.add(lump(0.065, 7, 0.2), { material: glow('jar'), y: 1.1, x: 0.05 })
    b.lathe([[0.19, 0.03], [0.19, 0.4]], { material: glow('brine', '#5a7a30', '#4a6a10', 0.35, { alpha: 0.32 }), y: 0.71, seg: 22 })
    lights.push([0, 1, 0.1])
  } else if (kind === 'choir') {
    for (const [i, x, z, h] of [[1, 0, 0.05, 1.62], [2, 0.3, -0.05, 1.36], [3, -0.29, -0.04, 1.42]]) {
      post(h, x, z, 0.09)
      b.at({ x, y: h + 0.02, z: z + 0.04, rx: -0.08, rz: [0, 0, -0.12, 0.1][i], s: 1.35 }, () => mask(b, { seed: i }))
      // a strip of the robe under each
      b.extrude(...torn(0.16, 0.4, i * 5, 0.01), { mat: 'clothDS', color: '#5a2230', x, y: h - 0.32, z: z + 0.055 })
    }
    tally(0.1, 0.5)
    b.cyl(0.028, 0.03, 0.1, { mat: 'plastic', color: '#e0d8c0', y: 0.17, z: 0.26, x: 0.1 })
    b.cyl(0.024, 0.026, 0.06, { mat: 'plastic', color: '#e0d8c0', y: 0.15, z: 0.28, x: -0.06 })
    for (const [x, y, z] of [[0.1, 0.24, 0.26], [-0.06, 0.2, 0.28]]) b.sphere(0.013, { mat: 'glowAmber', color: '#ffd080', x, y, z, sy: 1.8 })
    lights.push([0, 0.35, 0.3])
  } else {
    post(1.4, 0, 0, 0.13)
    b.box(0.6, 0.09, 0.09, { mat: 'wood', color: WOOD, y: 1.12, z: 0.02 })
    tally(0.07, 0.6)
    // the coat hung on the crosspiece, the helmet over it
    b.extrude([[-0.31, 0.16], [0.31, 0.16], [0.34, -0.1], [0.27, -0.14], [0.24, 0.02], [0.23, -0.52], [0.1, -0.48], [0, -0.56], [-0.12, -0.5], [-0.24, -0.54], [-0.24, 0.02], [-0.28, -0.12], [-0.34, -0.09]], 0.12, { mat: 'cloth', color: '#3a3026', y: 1.03, z: 0.05, bevel: 0.03 })
    for (const y of [0.98, 0.62]) b.box(0.5, 0.045, 0.19, { mat: 'paint', color: '#a8a048', y, z: 0.05 })
    b.at({ y: 1.46, z: 0.03, rx: 0.1, s: 1.25 }, () => helmet(b, 1))
    for (let i = 0; i < 6; i++) b.sphere(0.014, { mat: 'embers', color: '#ff8040', x: Math.cos(i * 1.4) * 0.12, y: 1.47 + (i % 3) * 0.03, z: 0.03 + Math.sin(i * 1.4) * 0.12 })
    lights.push([0, 1.5, 0.1])
  }
  const g = b.build()
  g.userData.lights = lights
  return g
}
