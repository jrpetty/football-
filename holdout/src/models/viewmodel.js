// First-person arms and weapons: the survivor's own forearms (their skin,
// their sleeves) holding the weapon they carry, built in view space (the
// camera at the origin looking down -z). The weapon is the same detailed
// model the characters hold; the hands are modelled closed round its grip,
// the support hand on the fore-end, pump or second grip. Everything sits in
// one group, `rig`, which the first-person controller sways, bobs, kicks and
// swings; its materials are clean copies, since the world's weathering is
// laid in world space and would crawl over a gun that moves with the camera.
import * as THREE from 'three'
import { Builder } from './kit.js'
import { weaponModel } from './weapons.js'
import { arm } from './fphands.js'
import { closeUp } from '../render/gunmats.js'

const V = (x, y, z) => new THREE.Vector3(x, y, z)

// How each weapon sits. pos/rot place the weapon model in view space (guns
// point along their own +z, so ry = PI turns them to face -z). grip: where
// the main hand closes (weapon space) and the handle's axis; support: the
// other hand. sight: the height of the sights over the barrel line, for
// aiming down them. muzzle: the barrel's end (weapon space).
const GUN = (o) => ({ kind: 'gun', rot: [0.02, Math.PI, 0], ...o })
export const POSES = {
  pistol: GUN({ pos: [0.15, -0.135, -0.56], rot: [0.03, Math.PI - 0.1, -0.07], grip: { p: [0, -0.046, -0.02], axis: [0, 1, 0.12], r: 0.017, oval: [0.016, 0.026], trigger: [-0.007, -0.016, 0.03] }, support: { p: [0.004, -0.06, -0.016], axis: [0, 1, 0.12], r: 0.03, cup: true }, sight: 0.061, muzzle: [0, 0.034, 0.16], ads: [0, -0.061, -0.3] }),
  revolver: GUN({ pos: [0.15, -0.137, -0.58], rot: [0.03, Math.PI - 0.1, -0.07], grip: { p: [0, -0.05, -0.024], axis: [0, 1, 0.3], r: 0.017, oval: [0.017, 0.024], trigger: [-0.007, -0.018, 0.028] }, support: { p: [0.004, -0.064, -0.02], axis: [0, 1, 0.3], r: 0.03, cup: true }, sight: 0.072, muzzle: [0, 0.044, 0.23], ads: [0, -0.072, -0.32] }),
  smg: GUN({ pos: [0.095, -0.1, -0.34], grip: { p: [-0.0, -0.045, -0.006], axis: [0, 1, 0.22], r: 0.017, oval: [0.016, 0.023], trigger: [-0.007, -0.016, 0.034] }, support: { p: [0, -0.07, 0.118], axis: [0, 1, -0.1], r: 0.016, under: true }, sight: 0.084, muzzle: [0, 0.04, 0.33], ads: [0, -0.084, -0.2] }),
  ar: GUN({ pos: [0.088, -0.105, -0.3], grip: { p: [0, -0.06, -0.018], axis: [0, 1, 0.3], r: 0.017, oval: [0.017, 0.024], trigger: [-0.007, -0.04, 0.027] }, support: { p: [0, 0.022, 0.33], axis: [0, 0, 1], r: 0.027, fore: true }, sight: 0.083, muzzle: [0, 0.022, 0.61], ads: [0, -0.083, -0.15] }),
  shotgun: GUN({ pos: [0.09, -0.11, -0.28], grip: { p: [0, -0.03, -0.04], axis: [0, 1, 0.55], r: 0.02, oval: [0.022, 0.026], trigger: [-0.007, -0.029, 0.05] }, support: { p: [0, 0.016, 0.34], axis: [0, 0, 1], r: 0.027, fore: true, pump: true }, sight: 0.072, muzzle: [0, 0.046, 0.71], ads: [0, -0.07, -0.16] }),
  rifle: GUN({ pos: [0.1, -0.13, -0.3], grip: { p: [0, -0.036, -0.04], axis: [0, 1, 0.55], r: 0.019, oval: [0.022, 0.026], trigger: [-0.007, -0.032, 0.032] }, support: { p: [0, -0.002, 0.28], axis: [0, 0, 1], r: 0.024, fore: true }, sight: 0.096, muzzle: [0, 0.042, 0.68], ads: [0, -0.096, -0.12], scope: true }),
  crossbow: GUN({ pos: [0.09, -0.105, -0.3], grip: { p: [0, -0.04, -0.035], axis: [0, 1, 0.45], r: 0.019, oval: [0.021, 0.026], trigger: [-0.007, -0.034, 0.03] }, support: { p: [0, -0.0, 0.24], axis: [0, 0, 1], r: 0.022, fore: true }, sight: 0.05, muzzle: [0, 0.03, 0.56], ads: [0, -0.05, -0.16] }),
  // the four with names (weapons.js, world/named.js)
  daybreak: GUN({ pos: [0.11, -0.15, -0.3], grip: { p: [0, -0.036, -0.04], axis: [0, 1, 0.55], r: 0.019, oval: [0.022, 0.026], trigger: [-0.007, -0.03, 0.038] }, support: { p: [0, 0.002, 0.315], axis: [0, 0, 1], r: 0.024, fore: true }, sight: 0.112, muzzle: [0, 0.032, 0.56], ads: [0, -0.112, -0.14], noShell: true }),
  lastcall: GUN({ pos: [0.15, -0.19, -0.3], grip: { p: [0, -0.06, -0.018], axis: [0, 1, 0.24], r: 0.017, oval: [0.018, 0.024], trigger: [-0.007, -0.03, 0.044] }, support: { p: [0, -0.072, 0.236], axis: [0, 1, 0], r: 0.019, under: true }, sight: 0.2, muzzle: [0, 0.034, 0.56], ads: [0, -0.2, -0.2], noShell: true }),
  thirdeye: GUN({ pos: [0.1, -0.13, -0.3], grip: { p: [0, -0.036, -0.04], axis: [0, 1, 0.55], r: 0.019, oval: [0.021, 0.025], trigger: [-0.007, -0.032, 0.018] }, support: { p: [0, -0.001, 0.3], axis: [0, 0, 1], r: 0.022, fore: true }, sight: 0.105, muzzle: [0, 0.042, 0.77], ads: [0, -0.105, -0.12], scope: true }),
  oldflame: GUN({ pos: [0.1, -0.12, -0.28], grip: { p: [0, -0.032, -0.05], axis: [0, 1, 0.55], r: 0.02, oval: [0.022, 0.025], trigger: [-0.007, -0.029, 0.046] }, support: { p: [0, 0.012, 0.23], axis: [0, 0, 1], r: 0.031, fore: true }, sight: 0.066, muzzle: [0, 0.04, 0.56], ads: [0, -0.066, -0.16], noShell: true }),
}
// Melee weapons extend along +y from the hand. Two-handed ones carry the
// support hand lower on the handle.
const MELEE = (o) => ({ kind: 'melee', pos: [0.24, -0.19, -0.48], rot: [-0.38, 0.25, 0.28], grip: { p: [0, 0.02, 0], axis: [0, 1, 0], r: 0.018 }, ...o })
Object.assign(POSES, {
  bat: MELEE({ support: { p: [0, -0.07, 0], axis: [0, 1, 0], r: 0.017 } }),
  nailbat: MELEE({ support: { p: [0, -0.07, 0], axis: [0, 1, 0], r: 0.017 } }),
  pipe: MELEE({ support: { p: [0, -0.06, 0], axis: [0, 1, 0], r: 0.018 } }),
  pan: MELEE({ rot: [-0.55, 0.3, 0.3], grip: { p: [0, 0.02, 0], axis: [0, 1, 0], r: 0.016 } }),
  crowbar: MELEE({ pos: [0.24, -0.17, -0.46], rot: [-0.75, 0.25, 0.28], grip: { p: [0, -0.03, 0], axis: [0, 1, 0], r: 0.013 } }),
  machete: MELEE({ rot: [-0.7, 0.35, 0.28], grip: { p: [0, 0.0, 0], axis: [0, 1, 0], r: 0.014 } }),
  // the handle rises right of the crosshair, the head in view near the top
  axe: MELEE({ pos: [0.22, -0.24, -0.46], rot: [-0.36, 1.2, -0.64], support: { p: [0, -0.06, 0], axis: [0, 1, 0], r: 0.016 } }),
  sledge: MELEE({ pos: [0.22, -0.27, -0.46], rot: [-0.21, 1.4, -0.7], grip: { p: [0, 0.06, 0], axis: [0, 1, 0], r: 0.019 }, support: { p: [0, -0.04, 0], axis: [0, 1, 0], r: 0.018 } }),
  katana: MELEE({ rot: [-0.66, 0.3, 0.3], grip: { p: [0, 0.07, 0], axis: [0, 1, 0], r: 0.015 }, support: { p: [0, -0.04, 0], axis: [0, 1, 0], r: 0.015 } }),
  spear: MELEE({ pos: [0.16, -0.24, -0.3], rot: [-1.38, 0.06, 0.05], grip: { p: [0, 0.3, 0], axis: [0, 1, 0], r: 0.016 }, support: { p: [0, 0.62, 0], axis: [0, 1, 0], r: 0.016, under: true } }),
  fists: { kind: 'fists', pos: [0, 0, 0], rot: [0, 0, 0] },
})
export const poseOf = (id) => POSES[id] || POSES.fists

// What a survivor's arms look like: skin, the outfit's sleeves, and work
// gloves (everyone out here wears them; the colour is theirs).
const GLOVES = ['#3a2e24', '#2a2826', '#5a4630', '#6a5638', '#33352e', '#4a3226', '#7a6a50']
export function fpLook(s, outfit) {
  const L = s.look || {}
  return { skin: L.skin || '#d39d76', top: outfit?.top || {}, gloves: GLOVES[(L.seed || 1) % GLOVES.length], female: !!L.female }
}

// ---------------------------------------------------------------- materials
// Clean copies of the shared materials: same textures and finish, no
// world-space weathering.
const cleanCache = new Map()
function cleanMat(m) {
  let c = cleanCache.get(m)
  if (!c) {
    c = m.clone()
    c.userData = { key: m.userData.key, vm: true }
    if (m.userData.key === 'skin') c.color.setScalar(0.86)
    closeUp(c, m)
    cleanCache.set(m, c)
  }
  return c
}
function cleanUp(group) {
  group.traverse((o) => {
    if (!o.isMesh) return
    o.material = Array.isArray(o.material) ? o.material.map(cleanMat) : cleanMat(o.material)
    o.castShadow = false
    o.receiveShadow = false
    o.frustumCulled = false
  })
  return group
}

// The view model for a survivor's look and weapon. look: { skin, top
// (the outfit's top: color, sleeves, rolled, camo), gloves, female }.
// Returns { rig, weapon, pose, muzzle (rig space), sightLine }.
export function viewModel(id, mods, look) {
  const pose = poseOf(id)
  const rig = new THREE.Group()
  rig.name = 'viewmodel'
  // each arm its own piece, so one hand can leave the weapon to reload
  const bR = new Builder()
  const bL = new Builder()
  const W = new THREE.Matrix4().compose(V(...pose.pos), new THREE.Quaternion().setFromEuler(new THREE.Euler(...pose.rot, 'YXZ')), V(1, 1, 1))
  const toRig = (p) => V(...p).applyMatrix4(W)
  const dirRig = (a) => V(...a).transformDirection(W)
  let weapon = null
  let muzzle = null
  if (pose.kind === 'fists') {
    // a raised guard, both fists
    for (const side of [1, -1]) arm(side > 0 ? bR : bL, side, { at: V(side * 0.13, -0.1, -0.4), axis: V(-side * 0.55, 1, 0.25), f: V(-side * 0.3, 0.42, -1), r: [0.008, 0.008], fist: true, elbow: V(side * 0.3, -0.5, -0.12) }, look)
  } else {
    weapon = cleanUp(weaponModel(id, mods || []))
    W.decompose(weapon.position, weapon.quaternion, weapon.scale)
    rig.add(weapon)
    // main hand: on the grip, the arm from behind and to the right
    const G = pose.grip
    const melee = pose.kind === 'melee'
    const gun = pose.kind === 'gun'
    const cup = !!pose.support?.cup
    arm(bR, 1, {
      at: toRig(G.p),
      axis: dirRig(G.axis),
      f: melee ? V(-0.4, 0.3, -1) : dirRig([0, 0.05, 1]),
      r: G.oval || [G.r, G.r],
      c: gun ? -0.07 : -0.08,
      trigger: G.trigger ? toRig(G.trigger) : null,
      thumb: gun ? 'fwd' : 'wrap',
      elbow: melee ? V(0.36, -0.5, -0.12) : cup ? V(0.2, -0.42, -0.16) : V(0.27, -0.38, 0.02),
    }, look)
    // support hand
    const Sp = pose.support
    if (Sp) {
      const under = Sp.fore
      arm(bL, -1, {
        at: toRig(Sp.p),
        axis: dirRig(Sp.axis),
        f: under ? V(0.72, 0.28, -0.62) : Sp.cup ? V(0.42, 0.02, -1) : Sp.under ? V(0.5, 0.35, -0.8) : melee ? V(0.62, 0.2, -1) : V(0.3, 0.1, -1),
        r: Sp.oval || [Sp.r, Sp.r],
        c: Sp.cup ? -0.086 : -0.08,
        thumb: under || Sp.cup ? 'fwd' : 'wrap',
        elbow: under ? V(-0.2, -0.46, -0.06) : melee ? V(-0.02, -0.56, -0.1) : V(-0.14, -0.44, -0.12),
      }, look)
    }
    // where the spent case leaves the gun: the port over the grip, right side
    if (pose.kind === 'gun') pose.eject = toRig([-0.02, pose.sight * 0.62, pose.support?.cup ? 0.03 : 0.08])
    if (pose.muzzle) {
      let mz = pose.muzzle[2]
      if (mods?.includes('suppressor')) mz += 0.2
      muzzle = toRig([pose.muzzle[0], pose.muzzle[1], mz])
    }
  }
  const arms = new THREE.Group()
  arms.name = 'arms'
  const armR = cleanUp(bR.build({ shadow: false, receive: false }))
  const armL = cleanUp(bL.build({ shadow: false, receive: false }))
  arms.add(armR, armL)
  rig.add(arms)
  return { rig, weapon, pose, muzzle, weaponId: id, armR, armL }
}
