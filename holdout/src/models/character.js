// Procedural people and zombies. Each character is ONE skinned mesh: a
// continuous lofted body (see body.js) dressed in lofted clothes, hair and
// rigid kit (see dress.js), so detail costs no extra draw calls. Outfits
// follow the survivor's pre-outbreak job.
import * as THREE from 'three'
import { mergeGeometries, mergeVertices } from 'three/addons/utils/BufferGeometryUtils.js'
import { Builder } from './kit.js'
import { lerp, clamp } from '../core/util.js'
import { BONES, BONE, NB, BIND, bodyAttr } from './body.js'
import { bodyMat } from '../render/bodymats.js'
import { dress } from './dress.js'
import { POSES } from './viewmodel.js'

export { BONE }

// Builder that records which bone each rigid part belongs to.
class SkinBuilder extends Builder {
  constructor() {
    super()
    this.boneIdx = 0
    this.keepIndex = true
    this.bodyUv = true
  }
  // parts in the bone's local frame
  bone(name) {
    this.boneIdx = BONE[name]
    this.stack = [BIND[this.boneIdx].clone()]
    return this
  }
  // parts placed in model (bind) space, skinned to a bone
  rigid(name) {
    this.boneIdx = BONE[name]
    this.stack = [new THREE.Matrix4()]
    return this
  }
  add(geo, o = {}) {
    return super.add(geo, { ao: 0, ...o })
  }
  afterAdd(g) {
    const n = g.attributes.position.count
    const si = new Uint16Array(n * 4)
    const sw = new Float32Array(n * 4)
    for (let i = 0; i < n; i++) {
      si[i * 4] = this.boneIdx
      sw[i * 4] = 1
    }
    g.setAttribute('skinIndex', new THREE.Uint16BufferAttribute(si, 4))
    g.setAttribute('skinWeight', new THREE.Float32BufferAttribute(sw, 4))
    g.setAttribute('bodyUv', bodyAttr(null, n))
  }
  // Merge everything into one geometry with one group per material.
  buildSkinned() {
    const perMat = []
    const mats = []
    for (const { material, geos } of this.batches.values()) {
      // every part is indexed: lofts arrive that way and rigid parts keep theirs
      const merged = geos.length === 1 ? geos[0] : mergeGeometries(geos, false)
      if (geos.length > 1) for (const g of geos) g.dispose()
      if (!merged) continue
      perMat.push(merged)
      mats.push(bodyMat(material))
    }
    const geometry = mergeGeometries(perMat, true)
    for (const g of perMat) g.dispose()
    geometry.computeBoundingSphere()
    this.batches.clear()
    return { geometry, mats }
  }
}
// A fresh skeleton bound to (possibly shared) character geometry.
function skinnedMesh(geometry, mats) {
  const bones = BONES.map(([name, , off]) => {
    const b = new THREE.Bone()
    b.name = name
    b.position.set(...off)
    return b
  })
  BONES.forEach(([, p], i) => p >= 0 && bones[p].add(bones[i]))
  const eye = geometry.userData.eyes
  if (eye) bones[BONE.lids].position.set(0, eye[1] - 1.64, eye[2] - 0.005)
  const mesh = new THREE.SkinnedMesh(geometry, mats)
  mesh.add(bones[0])
  mesh.bind(new THREE.Skeleton(bones))
  mesh.castShadow = true
  mesh.receiveShadow = true
  // the bind-pose bounds don't follow the animation, so cull on a sphere
  // roomy enough for any pose (arms out, lying down, a rifle raised): people
  // out of view (or out of the sun's shadow box) cost nothing
  mesh.boundingSphere = new THREE.Sphere(new THREE.Vector3(0, 0.9, 0), 1.7)
  return { mesh, bones }
}

// ---------------------------------------------------------------- palettes
export const SKIN_TONES = ['#e8c3a2', '#dcae8b', '#d39d76', '#b47b55', '#8c5a3a', '#663f28', '#4e2f1e']
export const HAIR_COLORS = ['#1b1612', '#2e221a', '#4a3424', '#6b4a2b', '#9b7444', '#c8a26a', '#8a8a86', '#c9c6c0', '#9a3a26']
// Fair hair on dark skin reads as a mistake: those come out dark, each in
// their own shade. Grey stays grey.
const DARK_HAIR = ['#1b1612', '#241a14', '#2e221a', '#37271c']
export function hairFor(skin, color, seed = 0) {
  const t = SKIN_TONES.indexOf(skin)
  const h = HAIR_COLORS.indexOf(color)
  if (t < 3 || h < 3 || h === 6 || h === 7 || (t === 3 && h < 5)) return color
  return DARK_HAIR[(seed + h) % DARK_HAIR.length]
}
const ZSKIN = ['#8f9a80', '#7d8a74', '#9a9e8a', '#76826e', '#a0a08e', '#8a9488']
const pickR = (r, a) => a[Math.floor(r() * a.length)]

// ---------------------------------------------------------------- outfits
// Each occupation maps to a base outfit; zombies get civilian or themed ones.
// top: { kind: tee|shirt|polo|jacket|coat|hoodie|tank|scrubs|uniform|coveralls|chef|cardigan|turnout|track|flannel|gown, color, sleeves: short|long|none, open, collar }
// legs: { kind: jeans|cargo|slacks|scrubs|overalls|coveralls|track|shorts|bare, color }
export const OUTFITS = {
  doctor: { top: { kind: 'coat', color: '#dcdedb', inner: '#7aa3c8', sleeves: 'long', collar: true }, legs: { kind: 'slacks', color: '#3a3f48' }, shoes: { kind: 'shoes', color: '#2a2420' }, extras: ['stethoscope', 'badge'] },
  nurse: { top: { kind: 'scrubs', color: '#4f9a9a', sleeves: 'short', vneck: true }, legs: { kind: 'scrubs', color: '#4f9a9a' }, shoes: { kind: 'sneakers', color: '#e8e8e4' }, extras: ['nametag'] },
  paramedic: { top: { kind: 'uniform', color: '#2f4a3a', sleeves: 'long', collar: true }, legs: { kind: 'cargo', color: '#26302a' }, shoes: { kind: 'boots', color: '#1e1c1a' }, extras: ['stripesArms', 'stripesLegs', 'radio'] },
  police: { top: { kind: 'uniform', color: '#2c3a56', sleeves: 'short', collar: true }, legs: { kind: 'slacks', color: '#222a3c' }, shoes: { kind: 'boots', color: '#141414' }, hat: { kind: 'policecap', color: '#1f2a42' }, extras: ['dutybelt', 'badge', 'radio'] },
  soldier: { top: { kind: 'uniform', color: '#5a6040', sleeves: 'long', collar: true, camo: true }, legs: { kind: 'cargo', color: '#565c3e', camo: true }, shoes: { kind: 'boots', color: '#3a3024' }, hat: { kind: 'patrolcap', color: '#5a6040' }, extras: ['belt', 'pouches'] },
  firefighter: { top: { kind: 'turnout', color: '#a8875a', sleeves: 'long' }, legs: { kind: 'cargo', color: '#9a7c52' }, shoes: { kind: 'boots', color: '#181614' }, extras: ['stripesArms', 'stripesLegs', 'stripesChest'] },
  farmer: { top: { kind: 'flannel', color: '#a83a2c', check: '#4a1a14', sleeves: 'long', rolled: true }, legs: { kind: 'overalls', color: '#3e5a7a' }, shoes: { kind: 'boots', color: '#5a4030' }, hat: { kind: 'straw', color: '#d4b878' } },
  chef: { top: { kind: 'chef', color: '#dddad2', sleeves: 'long', rolled: true }, legs: { kind: 'slacks', color: '#3a3a3a', check: true }, shoes: { kind: 'shoes', color: '#202020' }, hat: { kind: 'toque', color: '#e0ddd5' }, extras: ['apron', 'neckerchief'] },
  carpenter: { top: { kind: 'flannel', color: '#6a7a4a', check: '#2a3020', sleeves: 'long', rolled: true }, legs: { kind: 'jeans', color: '#3d5270' }, shoes: { kind: 'boots', color: '#7a5a3a' }, extras: ['toolbelt', 'pencil'] },
  mechanic: { top: { kind: 'coveralls', color: '#4a5a6a', sleeves: 'long', rolled: true }, legs: { kind: 'coveralls', color: '#4a5a6a' }, shoes: { kind: 'boots', color: '#2a2420' }, hat: { kind: 'cap', color: '#a83a2c' }, extras: ['rag', 'grease', 'nametag'] },
  electrician: { top: { kind: 'shirt', color: '#4a5a7a', sleeves: 'long', collar: true }, legs: { kind: 'jeans', color: '#30425a' }, shoes: { kind: 'boots', color: '#3a2a20' }, hat: { kind: 'hardhat', color: '#d6d2ca' }, extras: ['hivis', 'toolbelt'] },
  engineer: { top: { kind: 'shirt', color: '#9ab8d8', sleeves: 'long', collar: true, rolled: true }, legs: { kind: 'slacks', color: '#8a7a5a' }, shoes: { kind: 'shoes', color: '#4a3020' }, hat: { kind: 'hardhat', color: '#dcdcd4' }, extras: ['glasses', 'pens'] },
  tailor: { top: { kind: 'shirt', color: '#e8e2d4', sleeves: 'long', collar: true, rolled: true }, legs: { kind: 'slacks', color: '#4a4038' }, shoes: { kind: 'shoes', color: '#2a1e18' }, extras: ['waistcoat', 'tape', 'glasses'] },
  gunsmith: { top: { kind: 'tee', color: '#5a5048', sleeves: 'short' }, legs: { kind: 'cargo', color: '#3a3a30' }, shoes: { kind: 'boots', color: '#3a2a1e' }, extras: ['leatherApron', 'goggles', 'gloves'] },
  hunter: { top: { kind: 'flannel', color: '#5a4a32', check: '#2a2016', sleeves: 'long' }, legs: { kind: 'cargo', color: '#5a5a3a', camo: true }, shoes: { kind: 'boots', color: '#4a3a28' }, hat: { kind: 'cap', color: '#e06a1a' }, extras: ['huntvest'] },
  athlete: { top: { kind: 'track', color: '#2a4a8a', stripe: '#f0f0f0', sleeves: 'long', zip: true }, legs: { kind: 'track', color: '#2a4a8a', stripe: '#f0f0f0' }, shoes: { kind: 'sneakers', color: '#e84a3a' }, extras: ['headband'] },
  student: { top: { kind: 'hoodie', color: '#7a3a5a', sleeves: 'long' }, legs: { kind: 'jeans', color: '#4a6080' }, shoes: { kind: 'sneakers', color: '#f0f0f0' }, extras: ['backpackSmall'] },
  teacher: { top: { kind: 'cardigan', color: '#8a6a4a', inner: '#e8e0d0', sleeves: 'long', open: true }, legs: { kind: 'slacks', color: '#4a4a52' }, shoes: { kind: 'shoes', color: '#3a2a20' }, extras: ['glasses', 'tie'] },
  plumber: { top: { kind: 'tee', color: '#8a8a88', sleeves: 'short' }, legs: { kind: 'overalls', color: '#2a4a8a' }, shoes: { kind: 'boots', color: '#2a2420' }, hat: { kind: 'cap', color: '#2a4a8a' }, extras: ['wrench'] },
  builder: { top: { kind: 'tee', color: '#c8b89a', sleeves: 'short' }, legs: { kind: 'jeans', color: '#3d5270' }, shoes: { kind: 'boots', color: '#8a6a3a' }, hat: { kind: 'hardhat', color: '#f0c020' }, extras: ['hivis', 'toolbelt'] },
  clerk: { top: { kind: 'polo', color: '#2a7a4a', sleeves: 'short', collar: true }, legs: { kind: 'slacks', color: '#a8956a' }, shoes: { kind: 'sneakers', color: '#3a3a3a' }, extras: ['nametag'] },
  excon: { top: { kind: 'tank', color: '#d6d2ca', sleeves: 'none' }, legs: { kind: 'jeans', color: '#2a3448' }, shoes: { kind: 'boots', color: '#1a1a1a' }, extras: ['tattoos', 'bandana'] },
  drifter: { top: { kind: 'coat', color: '#5a4a3a', inner: '#7a6a5a', sleeves: 'long', open: true, collar: true }, legs: { kind: 'jeans', color: '#3a3a3a' }, shoes: { kind: 'boots', color: '#3a2a1e' }, hat: { kind: 'beanie', color: '#5a3a2a' }, extras: ['scarf'] },
  guard: { top: { kind: 'uniform', color: '#2a2a2e', sleeves: 'long', collar: true }, legs: { kind: 'slacks', color: '#1e1e22' }, shoes: { kind: 'boots', color: '#111' }, hat: { kind: 'cap', color: '#1e1e22' }, extras: ['dutybelt', 'securityvest'] },
  scout: { top: { kind: 'jacket', color: '#4a5236', sleeves: 'long', collar: true, open: true, inner: '#3a3a32' }, legs: { kind: 'cargo', color: '#4a4a36', camo: true }, shoes: { kind: 'boots', color: '#3a2e22' }, hat: { kind: 'beanie', color: '#3a4030' }, extras: ['scarf', 'pouches'] },
}
const CIVILIAN_TOPS = [
  { kind: 'tee', sleeves: 'short' },
  { kind: 'shirt', sleeves: 'long', collar: true },
  { kind: 'hoodie', sleeves: 'long' },
  { kind: 'polo', sleeves: 'short', collar: true },
  { kind: 'flannel', sleeves: 'long', check: '#2a2020' },
  { kind: 'jacket', sleeves: 'long', open: true, collar: true },
  { kind: 'tank', sleeves: 'none' },
]
const CIV_COLORS = ['#7a3b33', '#3f5566', '#5a6b4a', '#8a7a5a', '#4a4f57', '#6b6f3a', '#34464a', '#8c5a2e', '#57466b', '#a89a7a', '#2e3a4a', '#9a4a3a']
const PANTS_COLORS = ['#2f3640', '#3d3a33', '#4a4234', '#2b3a33', '#3d5270', '#1f2a36', '#5a5040', '#2a3448']

export function zombieOutfit(theme, r) {
  if (theme === 'hospital') return r() < 0.5 ? { top: { kind: 'gown', color: '#a8c0c8', sleeves: 'short' }, legs: { kind: 'bare' }, shoes: { kind: 'bare' } } : { ...OUTFITS.nurse, extras: [] }
  if (theme === 'police') return { ...OUTFITS.police, extras: ['dutybelt'] }
  if (theme === 'riot') return { ...OUTFITS.police, hat: null, extras: ['dutybelt'], armor: 'riot' }
  if (theme === 'military') return { ...OUTFITS.soldier, hat: { kind: 'helmet', color: '#4a5038' }, armor: r() < 0.5 ? 'military' : null }
  if (theme === 'worker') return { top: { kind: 'tee', color: pickR(r, CIV_COLORS), sleeves: 'short' }, legs: { kind: 'jeans', color: pickR(r, PANTS_COLORS) }, shoes: { kind: 'boots', color: '#5a4030' }, hat: r() < 0.6 ? { kind: 'hardhat', color: '#f0c020' } : null, extras: ['hivis'] }
  if (theme === 'chef') return OUTFITS.chef
  // special infected: each one reads at a glance
  if (theme === 'screamer') return { top: { kind: 'gown', color: '#d8d4c4', sleeves: 'none' }, legs: { kind: 'bare' }, shoes: { kind: 'bare' }, extras: [] }
  if (theme === 'stalker') return { top: { kind: 'hoodie', color: '#1e2220', sleeves: 'long' }, legs: { kind: 'jeans', color: '#1a1e22' }, shoes: { kind: 'boots', color: '#141414' }, extras: [] }
  if (theme === 'bloater') return { top: { kind: 'tank', color: '#8a8a6a', sleeves: 'none' }, legs: { kind: 'slacks', color: '#4a4436' }, shoes: { kind: 'bare' }, extras: [] }
  const top = { ...pickR(r, CIVILIAN_TOPS), color: pickR(r, CIV_COLORS) }
  if (top.open) top.inner = pickR(r, CIV_COLORS)
  return {
    top,
    legs: { kind: r() < 0.15 ? 'shorts' : r() < 0.6 ? 'jeans' : 'slacks', color: pickR(r, PANTS_COLORS) },
    shoes: { kind: pickR(r, ['sneakers', 'shoes', 'boots']), color: pickR(r, ['#2a2420', '#e8e8e4', '#4a3a2a', '#1a1a1a']) },
    hat: r() < 0.15 ? { kind: pickR(r, ['cap', 'beanie']), color: pickR(r, CIV_COLORS) } : null,
    extras: r() < 0.2 ? ['backpackSmall'] : [],
  }
}

// ---------------------------------------------------------------- body
// spec: { skin, hair:{style,color}, face:{beard}, build (0.85..1.35), height,
// female, outfit, armor, pack, zombie:{kind}, seed, res (mesh detail) }
export function buildCharacterGeometry(spec) {
  const b = new SkinBuilder()
  const r = rngFrom(spec.seed || 1)
  const info = dress(b, { ...spec, outfit: spec.outfit || OUTFITS.drifter }, r)
  const out = b.buildSkinned()
  // the lids turn about the line through this face's eyes
  out.geometry.userData.eyes = info.eyes[0]
  return out
}
export function buildCharacterMesh(spec) {
  const { geometry, mats } = buildCharacterGeometry(spec)
  return skinnedMesh(geometry, mats)
}
// Characters that share a cacheKey (zombie variants) share one geometry, each
// with its own skeleton. Unused entries are kept for reuse, oldest disposed
// once there are too many.
const SHARED = new Map()
const SHARED_IDLE_MAX = 40
function acquireShared(spec) {
  let e = SHARED.get(spec.cacheKey)
  if (!e) {
    e = { ...buildCharacterGeometry(spec), refs: 0, last: 0 }
    SHARED.set(spec.cacheKey, e)
  }
  e.refs++
  return skinnedMesh(e.geometry, e.mats)
}
function releaseShared(key) {
  const e = SHARED.get(key)
  if (!e) return
  e.refs = Math.max(0, e.refs - 1)
  e.last = performance.now()
  const idle = [...SHARED.entries()].filter(([, v]) => v.refs === 0)
  if (idle.length <= SHARED_IDLE_MAX) return
  idle.sort((a, b) => a[1].last - b[1].last)
  for (const [k, v] of idle.slice(0, idle.length - SHARED_IDLE_MAX)) {
    v.geometry.dispose()
    SHARED.delete(k)
  }
}


// ---------------------------------------------------------------- helpers
function shade(hex, amt) {
  const c = new THREE.Color(hex)
  c.offsetHSL(0, 0, amt)
  return '#' + c.getHexString()
}
function rngFrom(seed) {
  let s = (Math.abs(seed) * 2654435761) >>> 0 || 1
  return () => {
    s = (s + 0x6d2b79f5) | 0
    let t = Math.imul(s ^ (s >>> 15), 1 | s)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}
export function hashStr(s) {
  let h = 2166136261
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i)
    h = Math.imul(h, 16777619)
  }
  return h >>> 0
}
export { shade, rngFrom }

// ---------------------------------------------------------------- animation
// A pose is a set of target rotations per bone plus a hip height offset.
// Animations write targets; the character eases towards them.
const P = new Float32Array(NB * 3)
const ZERO = new Float32Array(NB * 3)
const set = (bone, x = 0, y = 0, z = 0) => {
  const i = BONE[bone] * 3
  P[i] = x
  P[i + 1] = y
  P[i + 2] = z
}
const add = (bone, x = 0, y = 0, z = 0) => {
  const i = BONE[bone] * 3
  P[i] += x
  P[i + 1] += y
  P[i + 2] += z
}
const get = (bone, k) => P[BONE[bone] * 3 + k]

function armsDown(spread = 0.07) {
  set('upperArmL', 0, 0, spread)
  set('upperArmR', 0, 0, -spread)
  set('foreArmL', -0.12, 0, 0)
  set('foreArmR', -0.12, 0, 0)
}
function legsStraight() {
  for (const s of ['L', 'R']) {
    set('thigh' + s)
    set('shin' + s, 0.03)
    set('foot' + s)
  }
}
const smoothstep = (a, b, x) => {
  const t = clamp((x - a) / (b - a), 0, 1)
  return t * t * (3 - 2 * t)
}
// a repeatable random number in 0..1 for slot n of a character
const hash1 = (n, seed) => {
  const x = Math.sin(n * 127.1 + seed * 311.7) * 43758.5453
  return x - Math.floor(x)
}
// Walking gait driven by phase; amp 0..1 (1 = run). The knee gives a
// little as the heel lands, folds to clear the ground in the swing, and the
// foot rolls heel to toe: toes up at the strike, pushing off behind.
// drag: how much one leg (the right) is dragged, for the dead.
function gait(ph, amp, Z, drag = 0) {
  const s = Math.sin(ph)
  const c = Math.cos(ph)
  const th = lerp(0.46, 0.88, amp)
  const kn = lerp(0.85, 1.45, amp)
  const thL = Z ? th * 0.75 : th
  const thR = Z ? th * lerp(0.75, 0.4, drag) : th
  set('thighL', -s * thL - amp * 0.08, 0, 0.012)
  set('thighR', s * thR - amp * 0.08, 0, -0.012)
  // swing-phase fold, and a give on landing (just after the leg is forward)
  const landL = Math.exp(-(((ph % TAU) - 1.75) ** 2) * 3) * 0.18
  const landR = Math.exp(-((((ph + Math.PI) % TAU) - 1.75) ** 2) * 3) * 0.18
  const kL = 0.06 + Math.pow(Math.max(0, c), 1.5) * kn + landL * (1 - amp * 0.5)
  const kR = 0.06 + Math.pow(Math.max(0, -c), 1.5) * kn * (Z ? lerp(1, 0.35, drag) : 1) + landR * (1 - amp * 0.5)
  set('shinL', kL)
  set('shinR', kR)
  // heel to toe: flat under the body, toes up ahead, pointed as it lifts off
  const rollL = -Math.max(0, -get('thighL', 0)) * 0.35 + Math.max(0, s) * Math.max(0, -c) * 0.55
  const rollR = -Math.max(0, -get('thighR', 0)) * 0.35 + Math.max(0, -s) * Math.max(0, c) * 0.55 * (1 - drag * 0.6)
  set('footL', -(get('thighL', 0) + kL) * 0.72 + rollL)
  set('footR', -(get('thighR', 0) + kR) * 0.72 + rollR)
  return { s, c }
}
const TAU = Math.PI * 2
// Locomotion for the living: walk and run are one gait blended by speed, so
// speeding up never pops. ch.gaitAmp eases towards the speed's amplitude.
function locomote(ch, t, o = {}, minAmp) {
  const v = o.speed ?? 0
  const want = Math.max(minAmp, clamp((v - 1.7) / 2.2, 0, 1))
  ch.gaitAmp += (want - ch.gaitAmp) * Math.min(1, (o.dt || 0.016) * 4)
  const a = ch.gaitAmp
  const { s, c } = gait(ch.phase, a, false)
  const lag = Math.sin(ch.phase - 0.55)
  // pelvis: turns with the legs, dips towards the swing leg, bobs twice a stride
  set('hips', 0, s * lerp(0.07, 0.13, a), c * lerp(0.035, 0.05, a))
  set('spine', lerp(0.05, 0.24, a), 0, -c * 0.02)
  set('chest', lerp(0.02, 0.08, a), -s * lerp(0.1, 0.2, a), 0)
  // shoulders roll with the arms
  set('shoulderL', 0, s * 0.06, 0)
  set('shoulderR', 0, s * 0.06, 0)
  // arms swing against the legs, forearms trailing a little behind
  const sw = lerp(0.42, 0.9, a)
  set('upperArmL', s * sw, 0, lerp(0.08, 0.14, a))
  set('upperArmR', -s * sw, 0, -lerp(0.08, 0.14, a))
  set('foreArmL', lerp(-0.22, -1.35, a) - Math.max(0, -lag) * lerp(0.35, 0.25, a))
  set('foreArmR', lerp(-0.22, -1.35, a) - Math.max(0, lag) * lerp(0.35, 0.25, a))
  set('handL', 0.1, 0, 0)
  set('handR', 0.1, 0, 0)
  // the head stays level: it counters the lean and the shoulders' turn
  set('neck', -lerp(0.02, 0.12, a), s * 0.04, 0)
  set('head', -lerp(0.02, 0.1, a) + Math.abs(c) * 0.02, s * 0.05, 0)
  ch.hipsY = -0.015 - a * 0.03 + Math.abs(c) * lerp(0.03, 0.075, a)
}

// ---- hands that go to places. A pose may name, for either hand, a point in
// the body's space for the middle of the palm, the way the closed fist's hole
// runs (thumb side), the way the fingers point, and how far they curl. The
// arms are then solved to reach (Character.reach).
const IK = { L: { on: false, p: [0, 0, 0], a: [0, 0, 0], d: [0, 0, 0], curl: 1 }, R: { on: false, p: [0, 0, 0], a: [0, 0, 0], d: [0, 0, 0], curl: 1 } }
function hand(side, p, a, d, curl = 1) {
  const h = IK[side]
  h.on = true
  h.p = p
  h.a = a
  h.d = d
  h.curl = curl
}
const mix3 = (a, b, k) => [a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k]
const along3 = (p, d, k) => [p[0] + d[0] * k, p[1] + d[1] * k, p[2] + d[2] * k]
const neg = (d) => [-d[0], -d[1], -d[2]]
const nrm = (d) => {
  const l = Math.hypot(d[0], d[1], d[2]) || 1
  return [d[0] / l, d[1] / l, d[2] / l]
}
const READY = [[-0.17, 1.13, 0.3], nrm([0.12, 0.9, 0.3])]
// feet planted: the left forward by l, the right back by r, knees soft
function stance(l, r) {
  legsStraight()
  set('thighL', -l, 0, 0.05)
  set('shinL', l * 0.7 + 0.04)
  set('footL', l * 0.3 - 0.04)
  set('thighR', r * 0.8, 0, -0.06)
  set('shinR', r * 0.35 + 0.04)
  set('footR', -r * 1.1 - 0.04)
}
// two hands over a keyboard or small work, the fingers busy
function keysAt(ch, t, y, z) {
  const q = Math.floor(t * 1.7 + ch.seed)
  const mv = (hash1(q, ch.seed) - 0.5) * 0.05
  hand('R', [-0.1 + mv, y + Math.sin(t * 13) * 0.005, z], [1, 0.1, 0], [0.12, -0.2, 1], 0.35 + Math.max(0, Math.sin(t * 13)) * 0.25)
  hand('L', [0.1 + mv * 0.6, y + Math.sin(t * 11 + 1) * 0.005, z], [-1, 0.1, 0], [-0.12, -0.2, 1], 0.35 + Math.max(0, Math.sin(t * 11 + 1)) * 0.25)
}

export const ANIMS = {
  // Sitting for a portrait: the body a little aside, the eyes on the camera.
  portrait(ch, t) {
    ANIMS.idle(ch, t)
    set('neck', 0.01, 0.2, 0)
    set('head', 0.02, 0.3, -0.035)
  },
  // Standing: breathing, the weight on one leg then the other every few
  // seconds, and the head glancing about in looks that hold, not a sway.
  idle(ch, t) {
    const br = Math.sin(t * 1.55 + ch.seed)
    armsDown(0.075 + br * 0.008)
    legsStraight()
    // weight shift: which leg carries it, changed every 4-8 s
    const slot = Math.floor((t + ch.seed * 3) / (4 + (ch.seed % 1) * 4))
    const side = hash1(slot, ch.seed) < 0.5 ? 1 : -1
    ch.idleW += (side - ch.idleW) * 0.02
    const w = ch.idleW
    set('hips', 0, w * 0.04, w * 0.045)
    set('thighL', -0.02 - Math.max(0, -w) * 0.06, 0, 0.02 + w * 0.02)
    set('thighR', -0.02 - Math.max(0, w) * 0.06, 0, -0.02 + w * 0.02)
    set('shinL', 0.03 + Math.max(0, -w) * 0.16)
    set('shinR', 0.03 + Math.max(0, w) * 0.16)
    set('footL', -Math.max(0, -w) * 0.08)
    set('footR', -Math.max(0, w) * 0.08)
    set('spine', 0.02, 0, -w * 0.03)
    set('chest', br * 0.022, 0, -w * 0.02)
    set('shoulderL', 0, 0, br * 0.012)
    set('shoulderR', 0, 0, -br * 0.012)
    // glances: a new look every 2-5 s, held
    const gs = Math.floor((t + ch.seed * 7) / (2 + hash1(Math.floor((t + ch.seed * 7) / 9), ch.seed) * 3))
    const gy = (hash1(gs, ch.seed + 1) - 0.5) * 1.0
    const gx = (hash1(gs, ch.seed + 2) - 0.5) * 0.22
    set('neck', gx * 0.4, gy * 0.35, 0)
    set('head', gx * 0.6 + br * 0.01, gy * 0.65, w * 0.03)
    ch.hipsY = -Math.abs(w) * 0.012
  },
  walk(ch, t, o) {
    locomote(ch, t, o, 0)
  },
  run(ch, t, o) {
    locomote(ch, t, o, 0.65)
  },
  // holding a long gun in the low ready
  rifleReady(ch) {
    set('chest', get('chest', 0), get('chest', 1) * 0.3 - 0.16, 0)
    ch.follow()
    const b = Math.sin(ch.phase * 2) * 0.012 * Math.min(1, ch.moving)
    const r = ch.anim === 'run' ? 1 : 0
    hand('R', [-0.17 + r * 0.02, 1.13 + b + r * 0.06, 0.2], nrm([0.12 + r * 0.3, 0.85, 0.45]), nrm([0.42 + r * 0.3, -0.5 + r * 0.55, 0.8]))
    ch.offHand = 1
  },
  pistolReady(ch) {
    if (ch.anim === 'run') return
    ch.follow()
    const b = Math.sin(ch.phase * 2) * 0.01 * Math.min(1, ch.moving)
    hand('R', [-0.06, 1.13 + b, 0.33], [0, 0.75, 0.65], [0.08, -0.65, 0.75])
    ch.offHand = 1
  },
  meleeReady(ch) {
    ch.follow()
    const b = Math.sin(ch.phase * 2) * 0.014 * Math.min(1, ch.moving)
    hand('R', [READY[0][0], READY[0][1] + b, READY[0][2]], READY[1], [0.2, -0.3, 1])
    if (ch.grip?.two) ch.offHand = 1
  },
  // crouched (k: 0..1): knees bent deep, hips dropped, back rounded over
  // them, head up to see; the gait still swings the legs beneath
  crouchOver(ch, k) {
    add('thighL', -0.95 * k)
    add('thighR', -0.95 * k)
    add('shinL', 1.5 * k)
    add('shinR', 1.5 * k)
    add('footL', -0.55 * k)
    add('footR', -0.55 * k)
    add('spine', 0.32 * k)
    add('chest', 0.08 * k)
    add('neck', -0.18 * k)
    add('head', -0.14 * k)
    ch.hipsY -= 0.34 * k
  },
  // swapping a magazine or thumbing in shells: weapon tipped in towards the
  // chest, off hand working at the receiver
  reloadOver(ch, t) {
    const long = ch.hold === 'rifle'
    ch.follow()
    const k = (t * 1.25) % 1
    // down to the belt for a round, up to the breech, home
    const get1 = smoothstep(0, 0.3, k) * (1 - smoothstep(0.42, 0.72, k))
    const p = long ? [-0.14, 1.2, 0.22] : [-0.08, 1.22, 0.32]
    const up = nrm([0.45, 0.85, 0.1])
    const d = nrm([0.35, 0.25, 0.85])
    hand('R', p, up, d)
    const breech = along3(p, d, long ? 0.12 : 0.02)
    hand('L', mix3([breech[0], breech[1] - 0.07, breech[2]], [0.17, 1.0, 0.13], get1), [-0.5, 0.2, 0.8], [-0.7, 0.5 - get1, 0.4], 0.75)
    ch.offHand = 0
    set('chest', get('chest', 0) + 0.06, get('chest', 1) * 0.5, 0)
    set('neck', 0.15)
    set('head', 0.28, 0.05, 0)
  },
  aim(ch, t, o) {
    stance(0.14, 0.12)
    const br = Math.sin(t * 1.4 + ch.seed) * 0.004
    ch.follow()
    const rc = ch.recoil
    if (ch.hold === 'rifle') {
      set('spine', 0.06)
      set('chest', 0.04, -0.42, 0)
      set('neck', 0.06, 0.2, -0.1)
      set('head', 0.06, 0.2, -0.12)
      hand('R', [-0.115, 1.375 + br + rc * 0.012, 0.27 - rc * 0.05], [0, 1, 0.02], [0, 0.02 + rc * 0.09, 1])
      ch.offHand = 1
    } else {
      set('spine', 0.05)
      set('chest', 0.03, -0.08, 0)
      set('head', 0.03, 0.06, 0)
      hand('R', [-0.035, 1.43 + br + rc * 0.03, 0.52 - rc * 0.05], [0, 1, 0.02 + rc * 0.2], [0, 0.02 + rc * 0.25, 1])
      ch.offHand = 1
    }
    ch.hipsY = -0.02
  },
  // A two-handed blow (one-handed for a short weapon): wound up over the
  // shoulder, through the target, and on past it, hips and shoulders leading.
  swing(ch, t, o) {
    const s = o.swing ?? 0
    const wind = s < 0.36 ? smoothstep(0, 0.34, s) : 1 - smoothstep(0.36, 0.5, s)
    const thru = smoothstep(0.38, 0.6, s) * (1 - smoothstep(0.74, 1, s))
    stance(0.32 + thru * 0.2, 0.26)
    set('hips', 0, -wind * 0.25 + thru * 0.3, 0)
    set('spine', 0.08 + thru * 0.2 - wind * 0.06, -wind * 0.3 + thru * 0.25, 0)
    set('chest', 0.05 + thru * 0.16 - wind * 0.1, -wind * 0.42 + thru * 0.4, 0)
    set('neck', 0, wind * 0.3 - thru * 0.25, 0)
    set('head', 0.05, wind * 0.4 - thru * 0.3, 0)
    const pk = [[0, READY], [0.34, [[-0.27, 1.56, 0.0], [0.05, 0.55, -0.8]]], [0.42, [[-0.24, 1.55, 0.3], [0.05, 0.85, 0.35]]], [0.5, [[-0.06, 1.28, 0.55], [0.12, 0.05, 1]]], [0.62, [[0.16, 0.98, 0.42], [0.55, -0.6, 0.55]]], [0.76, [[0.14, 0.98, 0.38], [0.5, -0.35, 0.7]]], [1, READY]]
    let i = 1
    while (i < pk.length - 1 && pk[i][0] < s) i++
    const k = smoothstep(pk[i - 1][0], pk[i][0], s)
    const p = mix3(pk[i - 1][1][0], pk[i][1][0], k)
    const d = nrm(mix3(pk[i - 1][1][1], pk[i][1][1], k))
    ch.follow()
    hand('R', p, d, [0.2, -0.2, 1])
    if (ch.grip?.two) ch.offHand = 1
    ch.hipsY = -0.05 - thru * 0.06
  },
  throw(ch, t, o) {
    const s = o.swing ?? 0
    legsStraight()
    set('thighL', -0.35)
    set('thighR', 0.3)
    const k = s < 0.5 ? s / 0.5 : 1 - (s - 0.5) / 0.5
    set('upperArmR', lerp(-0.3, -2.9, k), 0, -0.25)
    set('foreArmR', lerp(-0.3, -1.4, k))
    set('upperArmL', -1.1, 0, 0.2)
    set('chest', lerp(0.2, -0.15, k), lerp(-0.4, 0.5, k), 0)
  },
  search(ch, t) {
    set('thighL', -1.3, 0, 0.12)
    set('thighR', -1.1, 0, -0.12)
    set('shinL', 2.0)
    set('shinR', 1.8)
    set('footL', -0.7)
    set('footR', -0.7)
    set('spine', 0.35)
    set('chest', 0.15)
    const a = Math.sin(t * 7.5)
    set('upperArmL', -1.1 + a * 0.25, 0, 0.1)
    set('upperArmR', -1.0 - a * 0.25, 0, -0.1)
    set('foreArmL', -0.7 - Math.max(0, a) * 0.3)
    set('foreArmR', -0.7 - Math.max(0, -a) * 0.3)
    set('head', 0.35, Math.sin(t * 1.3) * 0.2, 0)
    ch.hipsY = -0.36
  },
  // A real blow: a slow lift, a hang at the top, a fast fall, a bounce. The
  // other hand holds the work steady.
  hammer(ch, t) {
    const k = (t * 1.15 + ch.seed) % 1
    const up = k < 0.55 ? smoothstep(0, 0.5, k) : k < 0.68 ? 1 - ((k - 0.55) / 0.13) ** 2 : 0.16 * Math.sin(((k - 0.68) / 0.16) * Math.PI) * (k < 0.84 ? 1 : 0)
    ch.beat(k, 0.68)
    stance(0.12, 0.1)
    set('spine', 0.2 - up * 0.08, -up * 0.12)
    set('chest', 0.12 - up * 0.06, -up * 0.14)
    set('neck', 0.12)
    set('head', 0.3 + up * 0.05, up * 0.15)
    hand('R', mix3([-0.05, 1.03, 0.42], [-0.24, 1.36, 0.2], up), mix3([0.1, -0.12, 1], [0.05, 0.95, 0.25], up), [0.1, -0.4, 0.7])
    hand('L', [0.15, 1.0, 0.4], [-1, 0, 0.25], [-0.35, -0.15, 1], 0.35)
    ch.hipsY = -0.03 - (1 - up) * 0.015
  },
  // shoulder to a wardrobe: legs braced, arms out, heaving in time
  push(ch, t) {
    const a = Math.sin(t * 3.2)
    set('thighL', -0.55 - a * 0.08)
    set('shinL', 0.45)
    set('thighR', 0.35 + a * 0.08)
    set('shinR', 0.15)
    set('footL', 0.1)
    set('spine', 0.45 + a * 0.05)
    set('chest', 0.12)
    set('head', -0.15)
    hand('R', [-0.2, 1.2, 0.58 + a * 0.02], [1, 0, 0], [0, 1, 0.25], 0)
    hand('L', [0.2, 1.2, 0.58 + a * 0.02], [-1, 0, 0], [0, 1, 0.25], 0)
    ch.hipsY = -0.08
  },
  // The whole arm and shoulder drive the saw: a long pull, a longer push.
  saw(ch, t) {
    const a = Math.sin(t * 5.4 + Math.sin(t * 5.4) * 0.35)
    ch.beat((t * 5.4) / TAU % 1, 0.25)
    stance(0.2, 0.05)
    set('spine', 0.3 + a * 0.05, -0.1 - a * 0.05)
    set('chest', 0.14, -0.12 + a * 0.12)
    set('neck', 0.1)
    set('head', 0.32, 0.12)
    hand('R', [-0.12, 1.06 - a * 0.03, 0.24 + a * 0.13], [0.04, -0.24, 1], [0.1, -0.9, 0.5])
    hand('L', [0.14, 1.0, 0.42], [-1, 0, 0.2], [-0.3, -0.2, 1], 0.3)
    ch.hipsY = -0.05
  },
  // Reach out, bite, drag back.
  hoe(ch, t) {
    const k = (t * 0.55 + ch.seed) % 1
    const out = smoothstep(0, 0.35, k) * (1 - smoothstep(0.5, 0.95, k))
    const lift = Math.sin(Math.min(1, k / 0.42) * Math.PI) * (k < 0.42 ? 1 : 0)
    ch.beat(k, 0.44)
    stance(0.32, 0.18)
    set('spine', 0.32 + out * 0.16)
    set('chest', 0.14 + out * 0.06, -0.08)
    set('neck', 0.05)
    set('head', 0.25)
    const p = [-0.12, 1.12 + lift * 0.1, 0.12 + out * 0.2]
    const d = nrm([0.12, -0.78 + lift * 0.42, 0.62 + out * 0.2])
    hand('R', p, neg(d), [0.3, -0.5, 0.8])
    hand('L', along3(p, d, 0.42), neg(d), [-0.7, -0.4, 0.6])
    ch.hipsY = -0.06 - out * 0.03
  },
  // Leaning on the pump's bar and hauling it back up.
  pump(ch, t) {
    const a = Math.sin(t * 4)
    ch.beat((t * 4) / TAU % 1, 0.25)
    stance(0.2, 0.12)
    set('spine', 0.24 + a * 0.1)
    set('chest', 0.12 + a * 0.05)
    set('head', 0.15)
    const y = 1.06 - a * 0.13
    hand('R', [-0.13, y, 0.42], [1, 0, 0], [0.1, -0.35, 1])
    hand('L', [0.13, y, 0.42], [-1, 0, 0], [-0.1, -0.35, 1])
    ch.hipsY = -0.05 - Math.max(0, a) * 0.04
  },
  stir(ch, t) {
    const a = t * 3.6 + ch.seed
    stance(0.08, 0.05)
    set('spine', 0.14, 0, Math.sin(a) * 0.02)
    set('chest', 0.1, Math.cos(a) * 0.05)
    set('neck', 0.1)
    set('head', 0.3, Math.sin(t * 0.4) * 0.12)
    hand('R', [-0.08 + Math.cos(a) * 0.075, 1.27, 0.38 + Math.sin(a) * 0.065], nrm([-Math.cos(a) * 0.22, 1, -0.12 - Math.sin(a) * 0.2]), [0.35, -0.25, 0.9])
    hand('L', [0.21, 1.02, 0.3], [-1, 0, 0.3], [-0.2, -0.3, 1], 0.3)
  },
  type(ch, t) {
    stance(0.04, 0.04)
    set('spine', 0.12)
    set('chest', 0.08)
    set('head', 0.24 + Math.sin(t * 0.5) * 0.06, Math.sin(t * 0.3) * 0.2, 0)
    keysAt(ch, t, 1.05, 0.4)
  },
  // Dig (a foot's worth of weight), lever, lift, throw to the side.
  shovel(ch, t) {
    const k = (t * 0.42 + ch.seed) % 1
    const dig = smoothstep(0, 0.2, k) * (1 - smoothstep(0.32, 0.45, k))
    const lift = smoothstep(0.36, 0.56, k) * (1 - smoothstep(0.74, 0.95, k))
    const toss = smoothstep(0.54, 0.68, k) * (1 - smoothstep(0.76, 0.96, k))
    ch.beat(k, 0.17)
    stance(0.38 + dig * 0.12, 0.2)
    set('hips', 0, toss * 0.3)
    set('spine', 0.42 + dig * 0.18 - lift * 0.2, toss * 0.3)
    set('chest', 0.14, toss * 0.35)
    set('head', 0.2, toss * 0.1)
    const p = [-0.14 + toss * 0.1, 1.08 - dig * 0.13 + lift * 0.02, 0.14 + dig * 0.05]
    const d = nrm([0.14 + toss * 0.7, -0.86 + lift * 0.72, 0.52 + lift * 0.35 - toss * 0.2])
    hand('R', p, neg(d), [0.3, -0.7, 0.6])
    hand('L', along3(p, d, 0.46), neg(d), [-0.6, -0.5, 0.6])
    ch.hipsY = -0.07 - dig * 0.06
  },
  lookout(ch, t) {
    legsStraight()
    set('upperArmR', -1.55, 0.6, -0.1)
    set('upperArmL', -1.55, -0.6, 0.1)
    set('foreArmR', -2.0)
    set('foreArmL', -2.0)
    set('head', 0.05, Math.sin(t * 0.25) * 0.7, 0)
    set('chest', 0, Math.sin(t * 0.25) * 0.3, 0)
  },
  carry(ch, t, o) {
    ANIMS.walk(ch, t, o)
    set('chest', -0.04, get('chest', 1) * 0.3)
    set('spine', -0.04)
    const y = 1.0 + ch.hipsY
    hand('R', [-0.19, y, 0.32], [0.25, 0, 1], [0.35, -0.7, 0.35], 0.35)
    hand('L', [0.19, y, 0.32], [-0.25, 0, 1], [-0.35, -0.7, 0.35], 0.35)
  },
  sit(ch, t) {
    set('thighL', -1.5, 0, 0.12)
    set('thighR', -1.5, 0, -0.12)
    set('shinL', 1.55)
    set('shinR', 1.55)
    set('footL', -0.1)
    set('footR', -0.1)
    set('spine', 0.2)
    set('chest', 0.08)
    set('upperArmL', -0.75, 0, 0.12)
    set('upperArmR', -0.75, 0, -0.12)
    set('foreArmL', -0.75 + Math.sin(t * 0.7) * 0.05)
    set('foreArmR', -0.75)
    set('head', 0.15 + Math.sin(t * 0.3 + ch.seed) * 0.1, Math.sin(t * 0.21 + ch.seed) * 0.4, 0)
    ch.hipsY = -0.52
  },
  // on a bike saddle, leaning on the bars, legs going round
  pedal(ch, t) {
    const a = t * 5.2
    set('thighL', -1.05 + Math.sin(a) * 0.32, 0, 0.06)
    set('thighR', -1.05 - Math.sin(a) * 0.32, 0, -0.06)
    set('shinL', 1.15 - Math.cos(a) * 0.38)
    set('shinR', 1.15 + Math.cos(a) * 0.38)
    set('footL', -0.15 + Math.sin(a) * 0.15)
    set('footR', -0.15 - Math.sin(a) * 0.15)
    set('spine', 0.55 + Math.sin(a * 2) * 0.02)
    set('chest', 0.18, Math.sin(a) * 0.06, 0)
    set('upperArmL', -1.15, 0, 0.18)
    set('upperArmR', -1.15, 0, -0.18)
    set('foreArmL', -0.45)
    set('foreArmR', -0.45)
    set('head', -0.2 + Math.sin(a * 2) * 0.03, 0, 0)
    ch.hipsY = -0.3 + Math.abs(Math.sin(a)) * 0.015
  },
  // seated at a bench: sewing, soldering, operating a radio
  sitwork(ch, t) {
    ANIMS.sit(ch, t)
    set('spine', 0.28)
    set('chest', 0.12)
    keysAt(ch, t, 0.8, 0.44)
    set('head', 0.34 + Math.sin(t * 0.6) * 0.04, Math.sin(t * 0.4) * 0.12, 0)
  },
  // The axe goes up over the shoulder, hangs, and comes down with the back.
  chop(ch, t) {
    const k = (t * 0.72 + ch.seed) % 1
    const up = k < 0.6 ? smoothstep(0.05, 0.52, k) : Math.max(0, 1 - ((k - 0.6) / 0.12) ** 2)
    ch.beat(k, 0.72)
    stance(0.3 - up * 0.08, 0.2)
    set('spine', 0.4 - up * 0.42, -up * 0.12)
    set('chest', 0.2 - up * 0.3, -up * 0.16)
    set('head', 0.14 + up * 0.12, up * 0.15)
    const p = mix3([-0.03, 1.0, 0.44], [-0.16, 1.62, 0.12], up)
    const d = nrm(mix3([0.03, -0.22, 1], [0.05, 0.55, -0.75], up))
    hand('R', p, d, [0.1, 0.2 - (1 - up) * 0.4, 1])
    hand('L', along3(p, d, -0.17), d, [-0.2, 0.2 - (1 - up) * 0.4, 1])
    ch.hipsY = -0.04 - (1 - up) * 0.06
  },
  chat(ch, t) {
    ANIMS.idle(ch, t)
    const g = Math.sin(t * 2.3 + ch.seed)
    set('upperArmR', -0.35 + Math.max(0, g) * 0.5, 0, -0.15)
    set('foreArmR', -0.6 - Math.max(0, g) * 0.6)
    set('head', 0.05, Math.sin(t * 0.7 + ch.seed) * 0.25, Math.sin(t * 1.3) * 0.05)
  },
  lie(ch, t) {
    armsDown(0.2)
    legsStraight()
    set('chest', Math.sin(t * 1.2) * 0.03)
    set('head', -0.1, 0.4, 0)
    ch.hipsY = 0
  },
  // Down and bleeding: sat on the ground propped on one hand, the other
  // reaching out weakly for help, breathing hard, the head heavy.
  downed(ch, t) {
    const br = Math.sin(t * 2.7)
    set('thighL', -1.42, 0, 0.14)
    set('thighR', -1.25, 0, -0.1)
    set('shinL', 0.18)
    set('shinR', 0.75)
    set('footL', -0.1)
    set('footR', -0.25)
    set('spine', -0.32 + br * 0.03)
    set('chest', -0.06 + br * 0.04)
    set('upperArmL', 0.75, 0, 0.32)
    set('foreArmL', -0.12)
    set('handL', -0.5)
    set('upperArmR', -0.3 + Math.sin(t * 1.3 + ch.seed) * 0.08, 0, 0.32)
    set('foreArmR', -1.3 + Math.sin(t * 1.3 + ch.seed) * 0.18)
    set('handR', 0.3)
    set('neck', 0.25)
    set('head', 0.3 + Math.sin(t * 0.6) * 0.08, Math.sin(t * 0.45 + ch.seed) * 0.35, 0.1)
    ch.hipsY = -0.8
  },
  // Dying: the knees go, then the body (see Character.fall) tips over and
  // lands limp, arms thrown out, head rolled to one side.
  dead(ch, t) {
    const k = clamp(ch.animT / 0.35, 0, 1)
    const lay = smoothstep(0.25, 0.9, ch.animT)
    const d = ch.fallDir
    set('thighL', lerp(-0.45, -0.25, lay), 0, 0.1)
    set('thighR', lerp(-0.2, 0.05, lay), 0, -0.12)
    set('shinL', lerp(0.9 * k, 0.45, lay))
    set('shinR', lerp(0.6 * k, 0.1, lay))
    set('spine', lerp(0.3 * k, d > 0 ? 0.08 : -0.1, lay))
    set('chest', lerp(0.15 * k, 0, lay))
    const fling = lerp(0.3, d > 0 ? 1.2 : 0.95, lay)
    set('upperArmL', d > 0 ? -0.6 * lay : 0.2 * lay, 0, fling)
    set('upperArmR', d > 0 ? -0.6 * lay : 0.2 * lay, 0, -fling * 0.8)
    set('foreArmL', -0.35)
    set('foreArmR', -0.6)
    set('neck', 0.2 * k)
    set('head', lerp(0.3 * k, 0.1, lay), lay * (ch.seed % 2 < 1 ? 0.7 : -0.7), 0)
    ch.hipsY = -0.25 * k * (1 - lay)
  },
  wave(ch, t) {
    ANIMS.idle(ch, t)
    set('upperArmR', -2.7, 0, -0.35)
    set('foreArmR', -0.5 + Math.sin(t * 8) * 0.45)
  },
  punch(ch, t) {
    legsStraight()
    set('thighL', -0.3)
    set('thighR', 0.2)
    const a = Math.max(0, Math.sin(t * 7))
    const b2 = Math.max(0, Math.sin(t * 7 + Math.PI))
    set('upperArmR', -1.3 - a * 0.25, 0.3, -0.2)
    set('foreArmR', -1.6 + a * 1.4)
    set('upperArmL', -1.3 - b2 * 0.25, -0.3, 0.2)
    set('foreArmL', -1.6 + b2 * 1.4)
    set('chest', 0.12, (a - b2) * 0.3, 0)
    set('spine', 0.1)
  },
  // ---------------- zombies
  // The dead each move their own way (ch.zt: arm heights, the head's lean,
  // how badly a leg drags), sway on their feet and twitch.
  zidle(ch, t) {
    const Z = ch.zt
    legsStraight()
    const sw = Math.sin(t * 0.9 + ch.seed)
    const tw = Math.pow(Math.max(0, Math.sin(t * 3.1 + ch.seed * 5)), 24)
    set('thighR', 0.05, 0, -0.04)
    set('shinR', 0.12 * Z.drag)
    set('hips', 0, sw * 0.06, sw * 0.06)
    set('spine', 0.25 + Z.hunch * 0.15)
    set('chest', 0.18, sw * 0.05, -sw * 0.06)
    set('shoulderL', 0, 0, Z.droop * 0.1)
    set('neck', -0.12, 0, Z.tilt * 0.35)
    set('head', -0.2 + Math.sin(t * 2.7 + ch.seed) * 0.05 + tw * 0.25, Math.sin(t * 0.6) * 0.3, Z.tilt * 0.6 + Math.sin(t * 1.3) * 0.08)
    set('upperArmL', -0.7 + Z.armL * 0.5 + Math.sin(t * 1.2) * 0.1, 0, 0.2)
    set('upperArmR', -0.4 + Z.armR * 0.5 + Math.sin(t * 1.0 + 1) * 0.1 - tw * 0.3, 0, -0.15)
    set('foreArmL', -0.3)
    set('foreArmR', -0.5 + tw * 0.4)
    set('handL', 0.3, 0, 0)
    set('handR', 0.25, 0, 0)
    ch.hipsY = -0.03
  },
  // The shamble: a dragged leg, the body lurching over the good one, arms
  // reaching and bobbing with each step, the head lolling.
  zwalk(ch, t) {
    const Z = ch.zt
    const { s, c } = gait(ch.phase, 0, true, Z.drag)
    const lurch = Math.sin(ch.phase) * (0.06 + Z.drag * 0.05)
    set('hips', 0, s * 0.09, lurch)
    set('spine', 0.3 + Z.hunch * 0.15, 0, -lurch * 0.8)
    set('chest', 0.18, -s * 0.08, -lurch * 0.6)
    set('shoulderL', 0, 0, Z.droop * 0.1 + Math.abs(c) * 0.04)
    set('shoulderR', 0, 0, -Math.abs(c) * 0.04)
    set('neck', -0.15, 0, Z.tilt * 0.3)
    set('head', -0.2 + Math.abs(s) * 0.08, s * 0.15, Z.tilt * 0.5 + lurch * 1.5)
    const bob = Math.abs(c) * 0.12
    set('upperArmL', -1.25 + Z.armL * 0.45 + s * 0.15 + bob, 0, 0.12)
    set('upperArmR', -1.15 + Z.armR * 0.45 - s * 0.15 + bob, 0, -0.12)
    set('foreArmL', -0.2 - bob * 0.5)
    set('foreArmR', -0.35 - bob * 0.5)
    set('handL', 0.35, 0, 0)
    set('handR', 0.3, 0, 0)
    ch.hipsY = -0.04 + Math.abs(c) * 0.03
  },
  // Running dead: head down, arms thrown about out of time with the legs.
  zrun(ch, t) {
    const Z = ch.zt
    const { s, c } = gait(ch.phase, 1, false)
    const fl = Math.sin(ch.phase * 1.3 + ch.seed)
    set('hips', 0, s * 0.15, s * 0.06)
    set('spine', 0.45 + Z.hunch * 0.1)
    set('chest', 0.25, -s * 0.22, fl * 0.06)
    set('neck', -0.2)
    set('head', -0.3 + Math.abs(c) * 0.08, fl * 0.1, Z.tilt * 0.3)
    set('upperArmL', -0.9 + s * 0.9 + fl * 0.3, 0, 0.3 + Math.max(0, fl) * 0.3)
    set('upperArmR', -0.9 - s * 0.9 - fl * 0.25, 0, -0.3 - Math.max(0, -fl) * 0.3)
    set('foreArmL', -0.3 - Math.max(0, fl) * 0.4)
    set('foreArmR', -0.3 - Math.max(0, -fl) * 0.4)
    ch.hipsY = -0.08 + Math.abs(c) * 0.07
  },
  // The lunge: both arms snatch forward and close, the head darts in to bite.
  zattack(ch, t, o) {
    const s = o.swing ?? 0
    const reach = smoothstep(0, 0.4, s) * (1 - smoothstep(0.75, 1, s))
    const bite = Math.exp(-(((s - 0.55) / 0.12) ** 2))
    legsStraight()
    set('thighL', -0.4 - reach * 0.25)
    set('shinL', 0.15 + reach * 0.2)
    set('thighR', 0.3 + reach * 0.1)
    set('spine', 0.3 + reach * 0.3)
    set('chest', 0.15 + reach * 0.2, Math.sin(s * 6) * 0.08, 0)
    set('neck', -0.2 + bite * 0.35)
    set('head', -0.15 - reach * 0.25 + bite * 0.3, 0, 0.1)
    ch.jaw = 0.15 + reach * 0.5 - bite * 0.55
    set('upperArmL', -1.5 - reach * 0.6, 0, 0.35 - reach * 0.35)
    set('upperArmR', -1.5 - reach * 0.6, 0, -0.35 + reach * 0.35)
    set('foreArmL', -0.5 + reach * 0.35 - bite * 0.4)
    set('foreArmR', -0.5 + reach * 0.35 - bite * 0.4)
    set('handL', 0.5 * bite, 0, 0)
    set('handR', 0.5 * bite, 0, 0)
    ch.hipsY = -0.06 - reach * 0.05
  },
  // Up and over a wall, hand over hand. o.k: 0 at the foot, 1 on the far side
  // (the dead and the living do it alike, the dead with less grace)
  climb(ch, t, o) {
    const k = o.k ?? 0
    const s = Math.sin(t * 9 + ch.seed)
    // up the near side, belly over the top, down feet first
    const up = 1 - smoothstep(0.42, 0.6, k)
    const top = Math.exp(-(((k - 0.52) / 0.13) ** 2))
    set('spine', 0.15 + top * 0.7)
    set('chest', 0.1 + top * 0.4, s * 0.12 * up, 0)
    set('neck', -0.3)
    set('head', -0.45 * up - top * 0.2, s * 0.1, 0)
    set('upperArmL', -2.7 * up - 1.1 * (1 - up) + s * 0.45 * up, 0, 0.18)
    set('upperArmR', -2.7 * up - 1.1 * (1 - up) - s * 0.45 * up, 0, -0.18)
    set('foreArmL', -0.35 - Math.max(0, s) * 0.8 * up)
    set('foreArmR', -0.35 - Math.max(0, -s) * 0.8 * up)
    set('thighL', -0.5 - Math.max(0, -s) * 0.9 * up - top * 0.5)
    set('thighR', -0.5 - Math.max(0, s) * 0.9 * up + top * 0.4)
    set('shinL', 0.9 + Math.max(0, -s) * 0.5)
    set('shinR', 0.9 + Math.max(0, s) * 0.5 - top * 0.6)
    ch.hipsY = 0
  },
  zcrawl(ch, t) {
    const s = Math.sin(ch.phase)
    set('spine', 0.1)
    set('chest', 0.1)
    set('neck', -0.6)
    set('head', -0.5)
    set('upperArmL', -2.6 + s * 0.6, 0, 0.3)
    set('upperArmR', -2.6 - s * 0.6, 0, -0.3)
    set('foreArmL', -0.6 - Math.max(0, s) * 0.8)
    set('foreArmR', -0.6 - Math.max(0, -s) * 0.8)
    set('thighL', 0.1)
    set('thighR', 0.1)
    ch.hipsY = 0
  },
}

// for poses kept elsewhere (models/boss.js)
export const pose = { set, add, get, gait, smoothstep }

// ---------------------------------------------------------------- Character
// Each bone eases to its target as a damped spring: the legs stiff (feet
// must not slide), the trunk firm, arms and head softer, so a turn carries
// through the body and a kick (a shot, a hit) rings out and settles.
const STIFF = new Float32Array(NB)
const DAMP = new Float32Array(NB)
for (const [name, k, z] of [
  ['hips', 260, 1], ['spine', 200, 1], ['chest', 170, 0.9], ['neck', 130, 0.85], ['head', 110, 0.8],
  ['shoulderL', 150, 0.9], ['shoulderR', 150, 0.9], ['upperArmL', 120, 0.78], ['upperArmR', 120, 0.78],
  ['foreArmL', 105, 0.75], ['foreArmR', 105, 0.75], ['handL', 120, 0.8], ['handR', 120, 0.8],
  ['fingersL', 260, 0.9], ['fingersR', 260, 0.9], ['tipsL', 260, 0.9], ['tipsR', 260, 0.9], ['thumbL', 260, 0.9], ['thumbR', 260, 0.9], ['jaw', 240, 0.8], ['lids', 2600, 1],
  ['thighL', 420, 1], ['thighR', 420, 1], ['shinL', 420, 1], ['shinR', 420, 1], ['footL', 380, 1], ['footR', 380, 1],
]) {
  STIFF[BONE[name]] = k
  DAMP[BONE[name]] = 2 * z * Math.sqrt(k)
}
const BI = (n) => BONE[n] * 3
// The middle of a closed fist in the hand's space.
const PALM = { R: new THREE.Vector3(0.03, -0.088, 0.002), L: new THREE.Vector3(-0.03, -0.088, 0.002) }
// How a weapon or tool is held: the point in the right fist, where the left
// goes (two), and whether it hangs from the fist (flip) or stands up from it.
// Edges face -z on the model, so blades are turned to lead the swing.
const TOOLS = { hammer: { p: [0, 0, 0] }, saw: { p: [0, 0, 0] }, hoe: { p: [0, 0, 0], flip: true }, shovel: { p: [0, 0, 0], flip: true }, axe: { p: [0, 0.1, 0] }, ladle: { p: [0, 0, 0], flip: true }, wrench: { p: [0, 0, 0] } }
const TURN = { axe: Math.PI, machete: Math.PI, katana: Math.PI }
function gripOf(obj) {
  const { id, tool } = obj.userData || {}
  if (tool) return TOOLS[tool] || TOOLS.hammer
  const P = POSES[id]
  if (!P?.grip) return { p: [0, 0, 0] }
  const S = P.support
  if (P.kind === 'gun') return { p: P.grip.p, two: S && { p: S.p, kind: S.fore ? 'fore' : S.cup ? 'cup' : 'under' } }
  // clubs swung with the left hand under the right
  const up = S ? Math.max(P.grip.p[1], S.p[1] + 0.1) : P.grip.p[1]
  return { p: [0, up, 0], two: S && { p: id === 'spear' ? S.p : [0, up - 0.1, 0], kind: 'club' }, turn: TURN[id] || 0 }
}
// scratch for the arm solver
const V3 = () => new THREE.Vector3()
const M4 = () => new THREE.Matrix4()
const Tm = { chest: M4(), sh: M4(), a: M4(), b: M4(), hr: M4() }
const Tv = { S: V3(), T: V3(), W: V3(), E: V3(), a: V3(), d: V3(), x: V3(), y: V3(), z: V3(), u: V3(), f: V3(), n: V3(), k: V3() }
const Tq = { p: new THREE.Quaternion(), u: new THREE.Quaternion(), f: new THREE.Quaternion(), h: new THREE.Quaternion(), l: new THREE.Quaternion() }
const LID = 0.62
const LA = 0.28
const LB = 0.255
const wrapA = (a) => Math.atan2(Math.sin(a), Math.cos(a))

export class Character {
  constructor(spec) {
    this.spec = spec
    const { mesh, bones } = spec.cacheKey ? acquireShared(spec) : buildCharacterMesh(spec)
    this.mesh = mesh
    this.bones = bones
    this.root = new THREE.Group()
    this.root.add(mesh)
    const h = spec.height || 1
    this.mesh.scale.setScalar(h)
    // a child's head is big for the body; the old stoop a little
    if (spec.age != null && spec.age < 16) this.bones[BONE.head].scale.setScalar(1.12 + (16 - spec.age) * 0.012)
    this.stoop = spec.age >= 65 ? 1 : 0
    this.anim = spec.zombie ? 'zidle' : 'idle'
    this.t = Math.random() * 100
    this.phase = 0
    this.seed = Math.random() * 10
    this.hipsY = 0
    this.curHipsY = 0
    this.hold = 'none'
    this.weapon = null
    this.recoil = 0
    this.flinchT = 0
    this.cur = new Float32Array(NB * 3)
    this.vel = new Float32Array(NB * 3)
    this.root.userData.character = this
    this.zombie = !!spec.zombie
    this.gaitAmp = 0
    this.idleW = 0
    this.animT = 0
    this.lastYaw = null
    this.yawRate = 0
    this.fall = null
    this.fallDir = 1
    this.primed = false
    this.grip = null
    this.ikW = { L: 0, R: 0 }
    this.lastIK = { L: null, R: null }
    this.chestOff = new THREE.Vector3()
    this.blinkT = Math.random() * 4
    this.moving = 0
    // the dead's own way of moving
    const r = rngFrom(Math.floor(this.seed * 1000) + 7)
    this.zt = { armL: r() - 0.5, armR: r() - 0.5, tilt: r() - 0.5, drag: r() < 0.55 ? 0.3 + r() * 0.7 : 0, hunch: r(), droop: r() - 0.3 }
  }
  setWeapon(obj, hold) {
    if (this.weapon) this.bones[BONE.handR].remove(this.weapon)
    this.weapon = obj || null
    this.hold = obj ? hold : 'none'
    if (obj) {
      // the grip goes to the middle of the palm, the handle through the fist
      const g = gripOf(obj)
      this.grip = g
      const q = new THREE.Quaternion().setFromEuler(new THREE.Euler(g.flip ? -Math.PI / 2 : Math.PI / 2, 0, 0))
      if (g.turn) q.multiply(new THREE.Quaternion().setFromAxisAngle(new THREE.Vector3(0, 1, 0), g.turn))
      if (g.lean) q.multiply(new THREE.Quaternion().setFromAxisAngle(new THREE.Vector3(1, 0, 0), g.lean))
      obj.quaternion.copy(q)
      obj.position.set(...g.p).applyQuaternion(q).multiplyScalar(-1).add(PALM.R)
      this.bones[BONE.handR].add(obj)
    } else this.grip = null
  }
  // Pose helpers. follow: hand targets given for a standing chest move with
  // the real one. beat: counts a job's strokes, so the scene can answer each
  // with a sound and a puff exactly when the tool lands.
  follow() {
    this.followW = true
  }
  beat(k, at) {
    const past = k >= at
    if (past && this.beatOn === false) this.beats = (this.beats || 0) + 1
    this.beatOn = past
  }
  // Solve one arm (two bones and a hand) to a target; w blends from the pose.
  reach(side, h, w) {
    const B = this.bones
    const s = side === 'L' ? 1 : -1
    const sh = B[BONE['shoulder' + side]]
    const up = B[BONE['upperArm' + side]]
    const lo = B[BONE['foreArm' + side]]
    const hd = B[BONE['hand' + side]]
    sh.updateMatrix()
    Tm.sh.multiplyMatrices(Tm.chest, sh.matrix)
    Tv.S.copy(up.position).applyMatrix4(Tm.sh)
    Tv.T.fromArray(h.p)
    if (this.followW) Tv.T.add(this.chestOff)
    // the hand's axes: z through the fist, -y along the fingers
    Tv.z.fromArray(h.a).normalize()
    Tv.y.fromArray(h.d).addScaledVector(Tv.z, -Tv.z.dot(Tv.y.fromArray(h.d))).normalize().negate()
    Tv.x.crossVectors(Tv.y, Tv.z)
    Tm.hr.makeBasis(Tv.x, Tv.y, Tv.z)
    Tq.h.setFromRotationMatrix(Tm.hr)
    Tv.W.copy(PALM[side]).applyQuaternion(Tq.h).negate().add(Tv.T)
    // the elbow: down, out and back from the line of the arm
    Tv.n.subVectors(Tv.W, Tv.S)
    let D = Tv.n.length()
    const max = LA + LB - 0.006
    if (D > max) {
      Tv.W.copy(Tv.S).addScaledVector(Tv.n, max / D)
      D = max
    }
    D = Math.max(D, 0.09)
    Tv.n.normalize()
    const ca = clamp((LA * LA + D * D - LB * LB) / (2 * LA * D), -1, 1)
    Tv.k.set(s * 0.55, -1, -0.35)
    Tv.k.addScaledVector(Tv.n, -Tv.k.dot(Tv.n)).normalize()
    Tv.E.copy(Tv.S).addScaledVector(Tv.n, LA * ca).addScaledVector(Tv.k, LA * Math.sqrt(1 - ca * ca))
    // the elbow's hinge is each arm bone's x
    Tv.u.subVectors(Tv.E, Tv.S).normalize()
    Tv.f.subVectors(Tv.W, Tv.E).normalize()
    Tv.a.crossVectors(Tv.f, Tv.u)
    if (Tv.a.lengthSq() < 1e-6) Tv.a.set(1, 0, 0)
    Tv.a.normalize()
    const basis = (q, dir, hinge) => {
      Tv.y.copy(dir).negate()
      Tv.x.copy(hinge).addScaledVector(Tv.y, -hinge.dot(Tv.y)).normalize()
      Tv.d.crossVectors(Tv.x, Tv.y)
      q.setFromRotationMatrix(Tm.hr.makeBasis(Tv.x, Tv.y, Tv.d))
    }
    basis(Tq.u, Tv.u, Tv.a)
    // the forearm takes part of the wrist's twist
    Tv.k.set(1, 0, 0).applyQuaternion(Tq.h)
    Tv.k.addScaledVector(Tv.f, -Tv.k.dot(Tv.f)).normalize()
    Tv.k.lerp(Tv.a, Tv.k.dot(Tv.a) > -0.2 ? 0.5 : 0.75).normalize()
    basis(Tq.f, Tv.f, Tv.k)
    // into each bone's own frame, blended from the pose
    Tq.p.setFromRotationMatrix(Tm.sh)
    up.quaternion.slerp(Tq.l.copy(Tq.p).invert().multiply(Tq.u), w)
    lo.quaternion.slerp(Tq.l.copy(Tq.u).invert().multiply(Tq.f), w)
    hd.quaternion.slerp(Tq.l.copy(Tq.f).invert().multiply(Tq.h), w)
    if (side === 'R') {
      // where the hand really ended up, for the other one to find the handle
      up.updateMatrix()
      lo.updateMatrix()
      hd.updateMatrix()
      Tm.a.multiplyMatrices(Tm.sh, up.matrix).multiply(lo.matrix).multiply(hd.matrix)
    }
  }
  // Both arms to their targets; the left finds the weapon's second grip.
  solveArms(dt) {
    const k = 1 - Math.exp(-dt * 14)
    const W = this.ikW
    W.R += ((IK.R.on ? 1 : 0) - W.R) * k
    const offOn = this.offHand && this.grip?.two && this.weapon?.visible !== false
    W.L += ((IK.L.on || offOn ? 1 : 0) - W.L) * k
    if (this.snapped) {
      W.R = IK.R.on ? 1 : 0
      W.L = IK.L.on || offOn ? 1 : 0
    }
    if (W.R < 0.01 && W.L < 0.01) return
    const B = this.bones
    Tm.chest.identity()
    for (const n of ['hips', 'spine', 'chest']) {
      const b = B[BONE[n]]
      b.updateMatrix()
      Tm.chest.multiply(b.matrix)
    }
    this.chestOff.setFromMatrixPosition(Tm.chest)
    this.chestOff.y -= 1.28
    if (IK.R.on) this.lastIK.R = { ...IK.R }
    if (IK.L.on) this.lastIK.L = { ...IK.L }
    const R = this.lastIK.R
    if (W.R > 0.01 && R) this.reach('R', R, W.R)
    if (W.L < 0.01) return
    if (offOn && !IK.L.on) {
      if (!(W.R > 0.01 && R)) return
      // the second grip in the body's space
      const w = this.weapon
      const g = this.grip.two
      w.updateMatrix()
      Tm.b.multiplyMatrices(Tm.a, w.matrix)
      const p = V3().fromArray(g.p).applyMatrix4(Tm.b)
      const fwd = V3().set(0, 0, 1).transformDirection(Tm.b)
      const upw = V3().set(0, 1, 0).transformDirection(Tm.b)
      const L = { curl: 1 }
      if (g.kind === 'fore') {
        L.a = fwd.toArray()
        L.d = V3().set(-1, 0, 0).transformDirection(Tm.b).multiplyScalar(0.9).addScaledVector(upw, 0.45).toArray()
        L.curl = 0.72
        p.addScaledVector(upw, -0.012)
      } else if (g.kind === 'club') {
        L.a = upw.toArray()
        L.d = [-0.3, -0.1, 1]
      } else {
        L.a = upw.toArray()
        L.d = fwd.clone().multiplyScalar(0.9).add(V3().set(-0.55, 0, 0).transformDirection(Tm.b)).toArray()
        L.curl = 0.85
        if (g.kind === 'cup') p.add(V3().set(0.016, -0.004, 0.012).transformDirection(Tm.b).multiplyScalar(0.02))
      }
      L.p = p.sub(this.followW ? this.chestOff : Tv.k.set(0, 0, 0)).toArray()
      this.lastIK.L = L
    }
    const L = this.lastIK.L
    if (L) this.reach('L', L, W.L)
  }
  // Faces and fingers: blinks, a jaw that works, hands that close.
  details(dt, o) {
    // a blink every few seconds, sometimes two together
    this.blinkT -= dt
    if (this.blinkT < -0.14) this.blinkT = hash1(Math.floor(this.t * 10), this.seed) < 0.18 ? 0.12 : 1.6 + hash1(Math.floor(this.t * 10), this.seed + 2) * 4
    const shut = this.anim === 'dead' ? (this.zombie ? 0 : 0.8) : this.anim === 'lie' ? 1 : this.blinkT < 0 ? 1 : 0
    set('lids', shut * LID)
    let jaw = this.jaw
    if (jaw == null) jaw = this.zombie ? 0.16 + Math.max(0, Math.sin(this.t * 2.1 + this.seed)) ** 3 * 0.22 : this.anim === 'chat' ? Math.max(0, Math.sin(this.t * 9 + Math.sin(this.t * 3.1) * 2)) * 0.1 : 0
    set('jaw', jaw)
    // fingers: a loose hang, a fist round a handle, the claws of the dead
    for (const s of ['L', 'R']) {
      const m = s === 'L' ? -1 : 1
      const held = s === 'R' && this.weapon && this.weapon.visible !== false && this.hold !== 'none'
      let c = held ? 1 : IK[s].on ? IK[s].curl : s === 'L' && this.offHand && this.grip?.two ? (this.grip.two.kind === 'fore' ? 0.72 : 1) : this.anim === 'run' ? 0.75 : this.anim === 'punch' ? 1.15 : 0.24
      if (this.zombie) c = 0.32 + 0.12 * Math.sin(this.t * 1.7 + this.seed + (s === 'L' ? 2 : 0))
      set('fingers' + s, 0, 0, m * c * (this.zombie ? 0.5 : 1.28))
      set('tips' + s, 0, 0, m * c * (this.zombie ? 2.6 : 1.55))
      set('thumb' + s, c * 0.25, 0, m * c * 0.75)
    }
  }
  showWeapon(v) {
    if (this.weapon) this.weapon.visible = v
  }
  fire() {
    this.recoil = 1
    // a kick through the arms and shoulders that the springs ring out
    const v = this.vel
    const big = this.hold === 'rifle' ? 1.3 : 1
    v[BI('upperArmR')] += 5 * big
    v[BI('upperArmL')] += 4 * big
    v[BI('chest')] -= 1.6 * big
    v[BI('head')] -= 1.2 * big
  }
  // hit: thrown back (or to one side) and recovering
  flinch(side = 0) {
    this.flinchT = 1
    const v = this.vel
    v[BI('chest')] -= 7
    v[BI('spine')] -= 4
    v[BI('head')] -= 9
    v[BI('chest') + 2] += side * 6
    v[BI('upperArmL') + 2] += 4
    v[BI('upperArmR') + 2] -= 4
  }
  // speed in m/s drives the gait phase so feet don't slide
  update(dt, anim, o = {}) {
    if (!(dt >= 0)) dt = 0
    if (dt > 0.25) dt = 0.25
    this.t += dt
    if (anim && anim !== this.anim) {
      this.anim = anim
      this.animT = 0
    }
    this.animT += dt
    o.dt = dt
    const speed = o.speed ?? 0
    const L = this.anim === 'walk' || this.anim === 'run' || this.anim === 'carry'
    const stride = L ? lerp(1.45, 2.45, this.gaitAmp) : this.anim === 'run' || this.anim === 'zrun' ? 2.4 : this.anim === 'zcrawl' ? 0.9 : this.anim === 'zwalk' ? 1.25 : 1.45
    if (speed > 0.05) this.phase += (speed * dt * Math.PI * 2) / stride
    // how fast the body is turning (the root's heading, set by the owner)
    const yaw = this.root.rotation.y
    if (this.lastYaw != null && dt > 0) this.yawRate += (wrapA(yaw - this.lastYaw) / dt - this.yawRate) * Math.min(1, dt * 10)
    this.lastYaw = yaw
    P.set(ZERO)
    this.hipsY = 0
    this.moving = speed
    IK.L.on = IK.R.on = false
    this.offHand = 0
    this.followW = false
    this.jaw = null
    const fn = ANIMS[this.anim] || ANIMS.idle
    fn(this, this.t, o)
    // weapon-holding overlays on locomotion; aiming on the move keeps the
    // upper body on target over walking legs
    if (!this.zombie && this.weapon?.visible !== false && ['idle', 'walk', 'run'].includes(this.anim)) {
      if (o.aim && this.hold !== 'melee' && this.anim !== 'run') this.aimOver()
      else if (this.hold === 'rifle') ANIMS.rifleReady(this)
      else if (this.hold === 'pistol') ANIMS.pistolReady(this)
      else if (this.hold === 'melee' && this.anim !== 'run') ANIMS.meleeReady(this)
    }
    if (o.reload && !this.zombie && this.weapon?.visible !== false && this.hold !== 'melee' && this.hold !== 'none') ANIMS.reloadOver(this, this.t)
    if (this.stoop && !['dead', 'downed', 'lie', 'sit', 'sitwork', 'pedal'].includes(this.anim)) {
      add('spine', 0.16)
      add('chest', 0.06)
      add('neck', 0.1)
      add('head', -0.12)
    }
    this.crouchW = (this.crouchW || 0) + ((o.crouch ? 1 : 0) - (this.crouchW || 0)) * Math.min(1, dt * 9)
    if (this.crouchW > 0.01 && ['idle', 'walk', 'run', 'aim', 'aimIdle', 'punch', 'swing'].includes(this.anim)) ANIMS.crouchOver(this, this.crouchW)
    // turning on the spot: the feet step round instead of sliding
    const yr = clamp(this.yawRate, -6, 6)
    if (speed < 0.1 && Math.abs(yr) > 0.5 && (this.anim === 'idle' || this.anim === 'zidle' || this.anim === 'aim')) {
      const k = clamp((Math.abs(yr) - 0.5) / 2, 0, 0.6)
      this.phase += Math.abs(yr) * dt * 2.2
      const legs = ['thighL', 'thighR', 'shinL', 'shinR', 'footL', 'footR']
      const keep = legs.map((b) => [get(b, 0), get(b, 1), get(b, 2)])
      gait(this.phase, 0, this.zombie)
      legs.forEach((b, n) => set(b, lerp(keep[n][0], get(b, 0) * 0.55, k), keep[n][1], keep[n][2]))
    }
    // leaning into a turn, the head leading it
    if (!this.fall && Math.abs(yr) > 0.05) {
      const mv = clamp(speed / 3, 0.25, 1)
      add('spine', 0, 0, -yr * 0.035 * mv)
      add('hips', 0, 0, yr * 0.015 * mv)
      add('head', 0, clamp(yr * 0.09, -0.45, 0.45), 0)
      add('neck', 0, clamp(yr * 0.04, -0.2, 0.2), 0)
    }
    // recoil and flinch: held offsets on top of the springs' kick
    if (this.recoil > 0) {
      add('upperArmR', this.recoil * 0.12)
      add('upperArmL', this.recoil * 0.1)
      this.recoil = Math.max(0, this.recoil - dt * 9)
    }
    if (this.flinchT > 0) {
      add('chest', -this.flinchT * 0.15)
      add('head', -this.flinchT * 0.2)
      this.flinchT = Math.max(0, this.flinchT - dt * 4)
    }
    this.details(dt, o)
    this.snapped = o.snap || !this.primed
    // the springs (sub-stepped so a long frame stays stable)
    const cur = this.cur
    const vel = this.vel
    if (o.snap || !this.primed) {
      cur.set(P)
      vel.fill(0)
      this.curHipsY = this.hipsY
      this.primed = true
    } else {
      const n = Math.max(1, Math.ceil(dt / 0.012))
      const h = dt / n
      for (let q = 0; q < n; q++) {
        for (let i = 1; i < NB; i++) {
          const K = STIFF[i] || 150
          const D = DAMP[i] || 24
          for (let a = 0; a < 3; a++) {
            const j = i * 3 + a
            vel[j] += (K * (P[j] - cur[j]) - D * vel[j]) * h
            cur[j] += vel[j] * h
          }
        }
      }
      this.curHipsY += (this.hipsY - this.curHipsY) * (1 - Math.exp(-dt * 12))
    }
    for (let i = 1; i < NB; i++) {
      const j = i * 3
      this.bones[i].rotation.set(cur[j], cur[j + 1], cur[j + 2])
    }
    this.bones[BONE.hips].position.y = 0.98 + this.curHipsY
    this.solveArms(dt)
    this.updateFall(dt)
  }
  // The upper body of the aim pose over whatever the legs are doing.
  aimOver() {
    const keep = {}
    for (const b of ['hips', 'thighL', 'thighR', 'shinL', 'shinR', 'footL', 'footR']) keep[b] = [get(b, 0), get(b, 1), get(b, 2)]
    const hy = this.hipsY
    ANIMS.aim(this, this.t, {})
    for (const b in keep) set(b, ...keep[b])
    this.hipsY = hy
  }
  // Death throws the body down: it tips from the feet once the knees have
  // gone, lands with a small bounce and lies; a body that gets up (revived)
  // is raised again. Crawlers are already down.
  updateFall(dt) {
    const down = this.anim === 'dead'
    const m = this.mesh
    if (down && !this.fall) {
      if (Math.abs(m.rotation.x) > 0.3) return
      this.fall = { t: 0, rx: m.rotation.x, py: m.position.y, pz: m.position.z, up: false }
      this.fallDir = hash1(Math.floor(this.seed * 97), 3.3) < 0.5 ? 1 : -1
    }
    const F = this.fall
    if (!F) return
    if (down) F.t += dt
    else {
      F.up = true
      F.t = Math.min(F.t, 1.2) - dt * 1.5
    }
    // after the knees go (0.2 s): an accelerating topple, landing at 0.75 s,
    // a rebound that dies away
    const u = clamp((F.t - 0.2) / 0.55, 0, 1)
    let f = u * u
    if (F.t > 0.75 && !F.up) f = 1 - Math.abs(Math.sin((F.t - 0.75) * 9)) * Math.exp(-(F.t - 0.75) * 7) * 0.06
    const d = this.fallDir
    m.rotation.x = F.rx + d * f * Math.PI * 0.5
    m.position.y = F.py + f * 0.11
    m.position.z = F.pz - d * f * 0.55
    if (F.up && F.t <= 0) {
      m.rotation.x = F.rx
      m.position.y = F.py
      m.position.z = F.pz
      this.fall = null
    }
  }
  dispose() {
    if (this.spec.cacheKey) releaseShared(this.spec.cacheKey)
    else this.mesh.geometry.dispose()
  }
}
