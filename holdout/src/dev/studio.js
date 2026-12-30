// Dev harness: a photo studio. One boot, any number of shots: the driver
// calls __stage(specs, camera) for each picture.
//   spec: { t: 'char', x, z, ry, zombie, theme, occ, anim, time, speed, ... }
//         { t: 'van' | 'car' | 'station' | 'furn' | 'decor' | 'tree' | 'weapon' | ..., a, b }
//   cam:  { pos, look, fov, hour, ground, fp }
import * as THREE from 'three'
import { Pipeline } from '../render/pipeline.js'
import { Atmosphere, nightFactor } from '../render/sky.js'
import { initView, view } from '../render/view.js'
import { Builder } from '../models/kit.js'
import { pregenerate } from '../render/texgen.js'
import { setNightGlow, mat as gameMat } from '../render/materials.js'
import { stationModel } from '../models/stations.js'
import { vanModel, carModel, pickupModel, busModel, containerModel, forkliftModel } from '../models/vehicles.js'
import { containerModel as furnModel, decorModel, openPivots } from '../models/furniture.js'
import { pineModel, broadleafModel, deadTreeModel, bushModel, boulderModel } from '../models/nature.js'
import { weaponModel, holdStyle, toolModel } from '../models/weapons.js'
import { Character, hairFor, OUTFITS, SKIN_TONES, HAIR_COLORS, zombieOutfit, rngFrom } from '../models/character.js'

const canvas = document.getElementById('c')
const q = new URLSearchParams(location.search)
const pipe = new Pipeline(canvas)
initView(canvas)
pipe.setQuality(q.get('q') || 'high')
pipe.resize(window.innerWidth, window.innerHeight)
await pregenerate()
const GUNS = ['pistol', 'rifle', 'ar', 'shotgun', 'smg', 'revolver', 'crossbow', 'daybreak', 'lastcall', 'thirdeye', 'oldflame']
const TREES = { pine: pineModel, broad: broadleafModel, dead: deadTreeModel, bush: bushModel, rock: boulderModel }
function charOf(s) {
  const i = s.seed ?? 4
  const kind = s.zombie === true ? 'walker' : s.zombie
  const spec = kind
    ? { skin: ['#8f9a80', '#7d8a74', '#9a9e8a', '#76826e'][i % 4], hair: { style: s.hair || ['short', 'long', 'bald', 'buzz'][i % 4], color: '#3a3028' }, build: kind === 'brute' ? 1.35 : kind === 'runner' ? 0.88 : 1, female: !!s.female, outfit: zombieOutfit(s.theme || null, rngFrom(i + 11)), seed: i + 20, zombie: { kind } }
    : { skin: SKIN_TONES[(s.tone ?? i) % 7], hair: { style: s.hair || 'short', color: hairFor(SKIN_TONES[(s.tone ?? i) % 7], HAIR_COLORS[(s.hc ?? i) % 9], i) }, face: { beard: s.beard || null }, build: s.build || 1, height: s.height || 1, female: !!s.female, outfit: OUTFITS[s.occ || 'drifter'], seed: i, age: s.age || 30, armor: s.armor || null, gear: s.gear || null }
  const ch = new Character(spec)
  ch.seed = 3.3
  if (s.zt) ch.zt = s.zt
  if (kind === 'brute') ch.root.scale.setScalar(1.25)
  if (s.w) ch.setWeapon(weaponModel(s.w, s.mods || []), holdStyle(s.w, GUNS.includes(s.w) ? 'gun' : 'melee'))
  if (s.tool) ch.setWeapon(toolModel(s.tool), 'melee')
  const pre = s.pre || (kind ? 'zidle' : 'idle')
  for (let k = 0; k < 40; k++) ch.update(1 / 40, pre, { speed: 0, snap: k === 0 })
  const time = s.time ?? 0.5
  const dur = s.dur || 0.6
  const n = Math.round(time * 60)
  for (let k = 0; k <= n; k++) ch.update(1 / 60, s.anim || pre, { speed: s.speed || 0, swing: Math.min(1, k / 60 / dur), aim: !!s.aim, crouch: !!s.crouch })
  return ch.root
}
import { bossCharacter, tickBoss, trophyModel } from '../models/boss.js'
const MAKE = {
  trophy: (s) => trophyModel(s.a, s.b || 1),
  boss: (s) => {
    const ch = bossCharacter(s.a)
    const an = s.anim || s.a + '_idle'
    for (let i = 0; i < 90; i++) {
      ch.update(1 / 60, an, { k: s.k ?? 1, speed: s.speed || 0, swing: s.swing ?? 0.5, snap: i === 0 })
      tickBoss(ch, 1 / 60, { anim: an, k: s.k ?? 1, open: s.open || 0, speed: s.speed || 0 })
    }
    ch.root.scale.setScalar(s.scale || 1.5)
    return ch.root
  },
  char: charOf,
  van: () => vanModel({}),
  car: (s) => carModel({ kind: s.a, seed: s.b || 3, wreck: s.wreck }),
  pickup: () => pickupModel({}),
  bus: () => busModel({}),
  container: () => containerModel({}),
  forklift: () => forkliftModel(),
  station: (s) => stationModel(s.a, s.b || 1),
  furn: (s) => furnModel(s.a, s.b || 1),
  decor: (s) => decorModel(s.a, s.b || 1),
  tree: (s) => TREES[s.a](s.b || 1),
  weapon: (s) => {
    const g = new THREE.Group()
    const w = weaponModel(s.a, s.mods || [])
    w.rotation.y = Math.PI / 2
    g.add(w)
    return g
  },
  tool: (s) => {
    const g = new THREE.Group()
    g.add(toolModel(s.a))
    return g
  },
}
let scene = null
let atmo = null
const cam = view.camera
window.__stage = (specs, C) => {
  if (scene) {
    pipe.forget?.(scene)
    atmo.dispose?.()
  }
  scene = new THREE.Scene()
  atmo = new Atmosphere(scene, pipe.renderer)
  const g = new Builder()
  g.box(60, 0.1, 60, { mat: C.ground || 'concrete', color: C.gcolor || '#a8a49c', y: -0.05, ao: 0 })
  scene.add(g.build())
  const stats = []
  for (const s of specs) {
    const o = MAKE[s.t](s)
    o.position.set(s.x || 0, s.y || 0, s.z || 0)
    if (s.ry != null) o.rotation.y = s.ry
    if (s.open) openPivots(o, 1)
    scene.add(o)
    let tris = 0
    o.traverse((m) => m.isMesh && (tris += (m.geometry.index ? m.geometry.index.count : m.geometry.attributes.position.count) / 3))
    stats.push(Math.round(tris))
  }
  cam.fov = C.fov || 40
  cam.near = 0.03
  cam.position.set(...C.pos)
  cam.lookAt(...C.look)
  cam.aspect = window.innerWidth / window.innerHeight
  cam.updateProjectionMatrix()
  cam.updateMatrixWorld()
  pipe.firstPerson = true
  const hour = C.hour ?? 10
  setNightGlow(nightFactor(hour))
  const look = new THREE.Vector3(...C.look)
  for (let k = 0; k < 2; k++) {
    const a = atmo.update(hour, look, Math.max(4, cam.position.distanceTo(look)), 0.016)
    pipe.exposure = a.exposure
    pipe.render(scene, cam, 0.016)
  }
  return stats
}
window.__ready = true
// The game's own models, posed and dressed, for Blender (tools/blender/title):
// every mesh of every spec in the world's space, and the textures they use.
const b64 = (a) => {
  const u = new Uint8Array(a.buffer, a.byteOffset, a.byteLength)
  let s = ''
  for (let i = 0; i < u.length; i += 32768) s += String.fromCharCode(...u.subarray(i, i + 32768))
  return btoa(s)
}
const picture = (t, solid) => {
  if (!t?.image) return null
  const { width: w, height: h, data } = t.image
  const c = document.createElement('canvas')
  c.width = w
  c.height = h
  const g = c.getContext('2d')
  if (data) {
    const im = new ImageData(new Uint8ClampedArray(data.buffer.slice(data.byteOffset, data.byteOffset + w * h * 4)), w, h)
    // (roughness and shading packed in with a normal map would be lost to alpha)
    if (solid) for (let i = 3; i < im.data.length; i += 4) im.data[i] = 255
    g.putImageData(im, 0, 0)
  }
  else g.drawImage(t.image, 0, 0)
  // rows as Blender wants them: v = 0 at the bottom
  return { url: c.toDataURL('image/png'), up: !!t.flipY }
}
window.__export = (specs, keys = []) => {
  const mats = {}
  const note = (m) => {
    const k = m.userData.key || m.uuid
    mats[k] ||= { color: m.color?.toArray(), rough: m.roughness ?? 0.8, metal: m.metalness ?? 0, opacity: m.transparent ? m.opacity : 1, alpha: m.alphaTest || 0, emissive: m.emissive?.toArray(), ei: m.emissiveIntensity, map: picture(m.map), normal: picture(m.normalMap, true), packed: !!m.userData.packed }
    return k
  }
  for (const k of keys) note(gameMat(k))
  const v = new THREE.Vector3()
  const n = new THREE.Vector3()
  const N3 = new THREE.Matrix3()
  const things = specs.map((s) => {
    const o = MAKE[s.t](s)
    o.position.set(s.x || 0, s.y || 0, s.z || 0)
    if (s.ry != null) o.rotation.y = s.ry
    o.updateMatrixWorld(true)
    const meshes = []
    o.traverse((m) => {
      if (!m.isMesh || !m.visible || m.isInstancedMesh) return
      const G = m.geometry, A = G.attributes, c = A.position.count
      if (!c) return
      const list = Array.isArray(m.material) ? m.material : [m.material]
      m.skeleton?.update()
      const P = new Float32Array(c * 3), Nn = new Float32Array(c * 3)
      N3.getNormalMatrix(m.matrixWorld)
      for (let i = 0; i < c; i++) {
        v.fromBufferAttribute(A.position, i)
        if (m.isSkinnedMesh) m.applyBoneTransform(i, v)
        v.applyMatrix4(m.matrixWorld).toArray(P, i * 3)
        if (A.normal) {
          n.fromBufferAttribute(A.normal, i)
          if (m.isSkinnedMesh) {
            // a step along the normal, posed, less the point itself
            const q = new THREE.Vector3().fromBufferAttribute(A.position, i).addScaledVector(n, 0.001)
            m.applyBoneTransform(i, q)
            n.copy(q.applyMatrix4(m.matrixWorld)).sub(v).normalize()
          } else n.applyMatrix3(N3).normalize()
          n.toArray(Nn, i * 3)
        }
      }
      const get = (a, k) => {
        if (!a) return null
        const out = new Float32Array(c * k)
        for (let i = 0; i < c; i++) for (let j = 0; j < k; j++) out[i * k + j] = a.getComponent(i, j)
        return b64(out)
      }
      const idx = G.index ? Uint32Array.from(G.index.array) : Uint32Array.from({ length: c }, (_, i) => i)
      const groups = Array.isArray(m.material) ? G.groups : [{ start: 0, count: idx.length, materialIndex: 0 }]
      const parts = groups.filter((g) => !list[g.materialIndex].isShaderMaterial).map((g) => ({ mat: note(list[g.materialIndex]), i: b64(idx.slice(g.start, g.start + g.count)) }))
      if (parts.length) meshes.push({ parts, p: b64(P), n: b64(Nn), uv: get(A.uv, 2), c: get(A.color, 3), b: get(A.bodyUv, 4) })
    })
    return { name: s.name || s.t, meshes }
  })
  return JSON.stringify({ mats, things })
}
