// Deer: a doe, and a stag with antlers. The legs swing from the hip and fold
// at the knee, the neck comes down to graze, the ears and tail flick.
import * as THREE from 'three'
import { Builder } from './kit.js'
import { shadeHex } from './parts.js'

const PI = Math.PI
const cache = new Map()
export function deerModel(color = '#8a6440', stag = false) {
  const key = color + stag
  if (cache.has(key)) return dress(cache.get(key).clone())
  const b = new Builder()
  const C = (o = {}) => ({ mat: 'cloth', color, ws: 16, hs: 12, ...o })
  const pale = '#d8c8a8'
  const dark = shadeHex(color, -0.35)
  // a deep chest, a tucked belly, round quarters; one curve over the back
  b.sphere(0.2, C({ y: 0.98, z: 0.28, sx: 0.84, sy: 1.12, sz: 1.2 }))
  b.sphere(0.185, C({ y: 0.98, z: 0.02, sx: 0.88, sy: 0.98, sz: 1.5 }))
  b.sphere(0.2, C({ y: 1.01, z: -0.32, sx: 0.88, sy: 1.08, sz: 1.12 }))
  b.sphere(0.16, C({ y: 0.88, z: 0.02, sx: 0.78, sy: 0.72, sz: 1.9, color: pale }))
  b.sphere(0.115, C({ y: 1.0, z: -0.47, sx: 0.95, sy: 1.1, sz: 0.55, color: '#e8dcc0' }))
  b.sphere(0.12, C({ y: 1.13, z: 0.36, sx: 0.8, sy: 1, sz: 1 }))
  b.pivot('tail', { y: 1.1, z: -0.5 }, (p) => {
    p.sphere(0.05, { mat: 'cloth', color: dark, y: -0.06, z: -0.02, sx: 0.6, sy: 1.7, sz: 0.5, ws: 8, hs: 8 })
    p.sphere(0.045, { mat: 'cloth', color: '#f0e8d4', y: -0.07, z: 0.0, sx: 0.55, sy: 1.6, sz: 0.4, ws: 8, hs: 8 })
  })
  // legs: a pivot at the hip and one at the knee
  for (const [n, x, z, back] of [['fl', 0.1, 0.32, 0], ['fr', -0.1, 0.32, 0], ['bl', 0.11, -0.34, 1], ['br', -0.11, -0.34, 1]]) {
    b.pivot('leg_' + n, { x, y: 0.88, z }, (p) => {
      if (back) p.sphere(0.115, C({ y: -0.04, sx: 0.62, sy: 1.6, sz: 1.1, ws: 12 }))
      p.tube(back ? [[0, 0, 0], [0, -0.2, 0.05], [0, -0.42, -0.07]] : [[0, 0.04, 0], [0, -0.2, 0.01], [0, -0.42, 0]], back ? 0.045 : 0.042, { mat: 'cloth', color, seg: 10, tseg: 10 })
    })
    b.pivot('shin_' + n, { x, y: 0.46, z: z + (back ? -0.07 : 0) }, (p) => {
      p.sphere(0.036, { mat: 'cloth', color, ws: 10, hs: 8 })
      p.tube([[0, 0, 0], [0, -0.2, back ? 0.02 : 0], [0, -0.4, back ? 0.035 : 0.01]], 0.021, { mat: 'cloth', color: dark, seg: 8, tseg: 8 })
      p.cone(0.034, 0.075, { mat: 'plain', color: '#1c1612', y: -0.425, z: back ? 0.045 : 0.02, seg: 8 })
    })
  }
  b.pivot('neck', { y: 1.13, z: 0.42 }, (p) => {
    p.tube([[0, -0.06, -0.05], [0, 0.14, 0.05], [0, 0.34, 0.15], [0, 0.44, 0.19]], 0.082, { mat: 'cloth', color, seg: 14, tseg: 12 })
    p.tube([[0, -0.08, 0.02], [0, 0.12, 0.11], [0, 0.32, 0.2]], 0.052, { mat: 'cloth', color: pale, seg: 10, tseg: 10 })
    p.sphere(0.088, C({ y: 0.47, z: 0.21, sx: 0.8, sy: 0.95, sz: 1.12 }))
    p.tube([[0, 0.47, 0.24], [0, 0.43, 0.34], [0, 0.39, 0.43]], 0.047, { mat: 'cloth', color, seg: 12, tseg: 8 })
    p.sphere(0.041, { mat: 'cloth', color: pale, y: 0.377, z: 0.425, ws: 10, hs: 8 })
    p.sphere(0.026, { mat: 'gloss', color: '#16110e', y: 0.4, z: 0.462, sx: 1.1, sy: 0.8, ws: 10, hs: 8 })
    for (const s of [-1, 1]) {
      p.sphere(0.017, { mat: 'gloss', color: '#0c0a08', x: s * 0.064, y: 0.49, z: 0.26, ws: 10, hs: 8 })
      p.at({ x: s * 0.07, y: 0.545, z: 0.17, rz: -s * 1.0, rx: -0.2 }, () => {
        p.sphere(0.05, { mat: 'cloth', color, y: 0.07, sx: 0.62, sy: 1.9, sz: 0.28, ws: 10, hs: 8 })
        p.sphere(0.036, { mat: 'cloth', color: '#d8b8a0', y: 0.07, z: 0.008, sx: 0.55, sy: 1.8, sz: 0.24, ws: 8, hs: 6 })
      })
      if (!stag) continue
      const A = { mat: 'wood', color: '#c8b490', seg: 8 }
      p.tube([[s * 0.035, 0.54, 0.19], [s * 0.1, 0.7, 0.1], [s * 0.21, 0.86, 0.08], [s * 0.25, 1.02, 0.17]], 0.016, { ...A, tseg: 14 })
      p.tube([[s * 0.06, 0.61, 0.15], [s * 0.09, 0.67, 0.26], [s * 0.1, 0.75, 0.3]], 0.011, { ...A, tseg: 8 })
      p.tube([[s * 0.16, 0.79, 0.085], [s * 0.19, 0.89, 0.19], [s * 0.18, 0.97, 0.22]], 0.011, { ...A, tseg: 8 })
      p.tube([[s * 0.22, 0.9, 0.095], [s * 0.32, 0.98, 0.04], [s * 0.34, 1.06, 0.05]], 0.01, { ...A, tseg: 8 })
    }
  })
  const g = b.build()
  g.traverse((o) => o.isMesh && ((o.castShadow = true), (o.receiveShadow = true)))
  cache.set(key, g)
  return dress(g.clone())
}
const _hip = new THREE.Vector3()
function dress(g) {
  const L = {}
  for (const n of ['fl', 'fr', 'bl', 'br']) L[n] = [g.getObjectByName('leg_' + n), g.getObjectByName('shin_' + n)]
  g.userData.p = { L, neck: g.getObjectByName('neck'), tail: g.getObjectByName('tail') }
  // where each knee hangs from its hip
  for (const n in L) L[n][1].userData.off = L[n][1].position.clone().sub(L[n][0].position)
  return g
}
// ph: where it is in its stride; go: 0 standing to 1 walking to 2 bounding;
// graze: 0 head up to 1 down in the grass.
export function poseDeer(g, t, ph, go, graze) {
  const { L, neck, tail } = g.userData.p
  const amp = 0.42 * Math.min(1, go) + 0.35 * Math.max(0, go - 1)
  const run = Math.max(0, go - 1)
  for (const [n, p0] of [['fl', 0], ['br', 0.25], ['fr', 0.5], ['bl', 0.75]]) {
    // walking is four beats; bounding brings the pairs together
    const off = run ? (n[0] === 'f' ? 0 : 0.45) * run + p0 * (1 - run) : p0
    const a = (ph + off) * PI * 2
    const [hip, shin] = L[n]
    const sw = Math.sin(a) * amp
    const fold = Math.max(0, Math.cos(a)) * (0.75 * Math.min(1, go) + 0.6 * run)
    hip.rotation.x = -sw
    _hip.copy(shin.userData.off).applyAxisAngle(X, -sw)
    shin.position.copy(hip.position).add(_hip)
    shin.rotation.x = -sw + fold
  }
  neck.rotation.x = graze * 1.75 + (1 - graze) * (Math.sin(t * 0.9) * 0.04 + Math.sin(ph * PI * 4) * 0.05 * Math.min(1, go) + run * 0.25) + graze * Math.sin(t * 5.5) * 0.035
  neck.rotation.y = (1 - graze) * Math.sin(t * 0.37) * 0.35 * (1 - Math.min(1, go))
  tail.rotation.x = Math.max(0, Math.sin(t * 2.3) - 0.7) * 3 - run * 1.3
  g.position.y = run ? Math.abs(Math.sin(ph * PI * 2)) * 0.22 * run : 0
}
const X = new THREE.Vector3(1, 0, 0)
