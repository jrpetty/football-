// Everything around the camp: the painted terrain, grass, the themed land of
// each expansion (woods, wrecks, meadow, yard, orchard, freight yard, roadside),
// the wilderness beyond, the road with its power lines, and ruins on the horizon.
// Features inside the fence disappear as the camp grows.
import * as THREE from 'three'
import { Splat, Terrain, GrassField, Scatter } from '../render/terrain.js'
import { CullView } from '../render/instcull.js'
import { pineModel, broadleafModel, deadTreeModel, bushModel, boulderModel, stumpModel, fallenLogModel, flowersModel, reedsModel, lowDetail } from '../models/nature.js'
import { carModel, busModel, containerModel, forkliftModel, pickupModel, vanModel, CAR_COLORS } from '../models/vehicles.js'
import { Builder, seeded } from '../models/kit.js'
import { fruitTree, pallet, crate, tireStack, scrapPile, hayBale, barrel, logPile, cableReel, sign, shadeHex, cinderBlocks, plankStack, sack, lampPost, sandbags, tarp, jerrycan, firewood, wheelbarrow, gableRoof, cropRow } from '../models/parts.js'
import { windowPane } from '../models/stationkit.js'
import { S, BASE, bounds, stationSize, gateTiles, campTier } from '../game/state.js'
import { EXPANSIONS, STATIONS, RES } from '../game/data.js'
import { BLOCK } from '../core/grid.js'
import { wind } from '../render/terrain.js'
import { rock } from '../models/parts.js'
import { flagOf } from '../game/legacyrules.js'

// what the camp flies at each tier
const FLAGS = ['#8a5a3a', '#a8433a', '#3f6fa8', '#4a7a44', '#c08a2a', '#6a4a8a', '#b8542a', '#2a2a30']
let pennantM = null
function pennantMat() {
  if (pennantM) return pennantM
  pennantM = waving(new THREE.MeshStandardMaterial({ vertexColors: true, side: THREE.DoubleSide, roughness: 0.9 }))
  return pennantM
}
// A flag earned by the camps before this one, painted from the same shapes
// the menus show (game/legacyrules.js).
const flagM = new Map()
function flagMat(id) {
  if (flagM.has(id)) return flagM.get(id)
  const f = flagOf(id)
  const c = document.createElement('canvas')
  c.width = 384
  c.height = 240
  const g = c.getContext('2d')
  g.fillStyle = f.base
  g.fillRect(0, 0, 384, 240)
  g.fillStyle = g.strokeStyle = f.mark
  for (const t of f.emblem) {
    g.beginPath()
    for (const [x, y] of t) g.lineTo(192 + x * 88, 120 + y * 88)
    g.closePath()
    g.fill()
    g.stroke()
  }
  if (f.hole) {
    g.fillStyle = f.base
    g.beginPath()
    g.arc(192, 120, f.hole * 88, 0, 7)
    g.fill()
  }
  // a hem down the pole side and a weave, so it reads as cloth
  g.fillStyle = 'rgba(255, 245, 220, 0.5)'
  g.fillRect(0, 0, 12, 240)
  g.fillStyle = 'rgba(0, 0, 0, 0.05)'
  for (let y = 0; y < 240; y += 4) g.fillRect(0, y, 384, 1.5)
  const map = new THREE.CanvasTexture(c)
  map.colorSpace = THREE.SRGBColorSpace
  map.anisotropy = 4
  const m = waving(new THREE.MeshStandardMaterial({ map, side: THREE.DoubleSide, roughness: 0.9 }))
  flagM.set(id, m)
  return m
}
function waving(m) {
  m.onBeforeCompile = (sh) => {
    sh.uniforms.uWT = wind.time
    sh.uniforms.uWS = wind.strength
    sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nattribute float aSwing;\nuniform float uWT;\nuniform float uWS;').replace(
      '#include <begin_vertex>',
      `#include <begin_vertex>
      float pw = uWT * 3.1 - aSwing * 3.4 + position.x * 0.9 + position.z * 1.3;
      transformed.z += sin(pw) * 0.075 * aSwing * uWS;
      transformed.x += cos(pw * 0.8) * 0.045 * aSwing * uWS;
      transformed.y += sin(pw * 1.3) * 0.02 * aSwing * uWS;`,
    )
  }
  return m
}
const pick = (r, a) => a[Math.floor(r() * a.length)]
export const MAXB = { x0: 20, z0: 20, x1: 92, z1: 92 }
export const ROAD_Z = 104
const GATE_X = 56.5

function zoneAt(x, z) {
  const inMax = x >= MAXB.x0 && x <= MAXB.x1 && z >= MAXB.z0 && z <= MAXB.z1
  if (!inMax) {
    if (z < MAXB.z0) return 'forest'
    if (z > MAXB.z1) return 'south'
    if (x < MAXB.x0) return 'fields'
    return 'scrub'
  }
  if (z < 40) return z < 30 ? 'ridge' : 'woods'
  if (z > 72) return z > 82 ? 'lot' : 'yard'
  if (x > 72) return x > 82 ? 'containers' : 'wrecks'
  if (x < 40) return x < 30 ? 'orchard' : 'meadow'
  return 'camp'
}

// Feature kinds: model factory, instance budget, footprint radius (tiles blocked), wind.
const KINDS = {
  pine0: { make: () => pineModel(11), lod: () => lowDetail(() => pineModel(11)), max: 700, block: 0.6, wind: true },
  pine1: { make: () => pineModel(23, { h: 9.5 }), lod: () => lowDetail(() => pineModel(23, { h: 9.5 })), max: 700, block: 0.6, wind: true },
  pine2: { make: () => pineModel(37, { h: 6.5 }), lod: () => lowDetail(() => pineModel(37, { h: 6.5 })), max: 700, block: 0.6, wind: true },
  broad0: { make: () => broadleafModel(5), lod: () => lowDetail(() => broadleafModel(5)), max: 260, block: 0.6, wind: true },
  broad1: { make: () => broadleafModel(17), lod: () => lowDetail(() => broadleafModel(17)), max: 260, block: 0.6, wind: true },
  broad2: { make: () => broadleafModel(29, { autumn: true }), lod: () => lowDetail(() => broadleafModel(29, { autumn: true })), max: 120, block: 0.6, wind: true },
  dead: { make: () => deadTreeModel(3), max: 120, block: 0.5 },
  bush0: { make: () => bushModel(3), max: 500, wind: true },
  bush1: { make: () => bushModel(9, { berries: '#a82a3a' }), max: 300, wind: true },
  bush2: { make: () => bushModel(15, { colors: ['#6a7a3a', '#7a8a44', '#5a6a32'], s: 0.8 }), max: 400, wind: true },
  boulder0: { make: () => boulderModel(4, { s: 0.9 }), max: 200, block: 0.9 },
  boulder1: { make: () => boulderModel(8, { s: 0.55 }), max: 300, block: 0.5 },
  stump: { make: () => stumpModel(2), max: 200 },
  log: { make: () => fallenLogModel(6), max: 120, block: 0.5 },
  flowers0: { make: () => flowersModel(1), max: 600, shadow: false },
  flowers1: { make: () => flowersModel(4, { colors: ['#f0f0e8', '#e8d040'] }), max: 600, shadow: false },
  reeds: { make: () => reedsModel(2), max: 200, shadow: false, wind: true },
  fruit0: { make: () => modelOf((b) => fruitTree(b, { seed: 3 })), max: 80, block: 0.5, wind: true },
  fruit1: { make: () => modelOf((b) => fruitTree(b, { seed: 8, fruitColor: '#e8a020' })), max: 80, block: 0.5, wind: true },
  car0: { make: () => carModel({ color: CAR_COLORS[0], wreck: 0.8, seed: 1 }), max: 60, block: 1.4 },
  car1: { make: () => carModel({ color: CAR_COLORS[1], wreck: 0.6, seed: 2, kind: 'wagon' }), max: 60, block: 1.4 },
  car2: { make: () => carModel({ color: CAR_COLORS[2], wreck: 0.9, seed: 3, kind: 'hatch' }), max: 60, block: 1.4 },
  car3: { make: () => carModel({ color: CAR_COLORS[5], wreck: 0.7, seed: 4 }), max: 60, block: 1.4 },
  car4: { make: () => carModel({ color: CAR_COLORS[6], wreck: 0.5, seed: 5 }), max: 60, block: 1.4 },
  pickup: { make: () => pickupModel({ seed: 7, wreck: 0.6 }), max: 30, block: 1.5 },
  bus: { make: () => busModel({ seed: 2 }), max: 6, block: 2.4 },
  cont0: { make: () => containerModel({ seed: 1, color: '#4a6a7e' }), max: 40, block: 2.2 },
  cont1: { make: () => containerModel({ seed: 2, color: '#7a4436' }), max: 40, block: 2.2 },
  cont2: { make: () => containerModel({ seed: 3, color: '#4e6a48' }), max: 40, block: 2.2 },
  cont3: { make: () => containerModel({ seed: 4, color: '#a8823e', open: true }), max: 40, block: 2.2 },
  forklift: { make: () => forkliftModel(), max: 8, block: 1 },
  pallets: { make: () => modelOf((b) => { for (let i = 0; i < 5; i++) pallet(b, { y: i * 0.13, ry: (i % 2) * 0.06 }) }), max: 80, block: 0.6 },
  crates: { make: () => modelOf((b) => { pallet(b, {}); for (let i = 0; i < 4; i++) crate(b, { x: -0.3 + (i % 2) * 0.6, y: 0.13 + Math.floor(i / 2) * 0.5, z: 0, w: 0.56, h: 0.48, d: 0.56 }) }), max: 80, block: 0.7 },
  tires: { make: () => modelOf((b) => { tireStack(b, { n: 4 }); tireStack(b, { x: 0.7, n: 2 }); tireStack(b, { x: 0.3, z: 0.65, n: 3 }) }), max: 60, block: 0.6 },
  scrap: { make: () => modelOf((b) => scrapPile(b, { r: 1.4, seed: 4, n: 18 })), max: 50, block: 1.0 },
  hay: { make: () => modelOf((b) => { hayBale(b, {}); hayBale(b, { x: 1.0, ry: 0.1 }); hayBale(b, { x: 0.5, y: 0.45, ry: -0.1 }) }), max: 60, block: 0.7 },
  barrels: { make: () => modelOf((b) => { barrel(b, { color: '#3a5878', seed: 1 }); barrel(b, { x: 0.62, color: '#7a3a2a', seed: 2 }); barrel(b, { x: 0.3, z: 0.55, color: '#4a5a3a', seed: 3, rz: 1.5, y: 0.29 }) }), max: 60, block: 0.6 },
  logs: { make: () => modelOf((b) => logPile(b, { len: 3.2, rows: 3 })), max: 40, block: 1.0 },
  reel: { make: () => modelOf((b) => cableReel(b, {})), max: 30, block: 0.5 },
  planks: { make: () => modelOf((b) => plankStack(b, { len: 2.6, w: 1.0, layers: 4 })), max: 30, block: 0.7 },
}
function modelOf(fn) {
  const b = new Builder()
  fn(b)
  return b.build()
}

// ---------------------------------------------------------------- feature generation
function generate(seed) {
  const rnd = seeded(seed)
  const F = []
  const add = (kind, x, z, o = {}) => F.push({ kind, x, z, ry: o.ry ?? rnd() * Math.PI * 2, s: o.s ?? 1, sy: o.sy ?? 1, y: o.y ?? 0, h: rnd(), zone: zoneAt(x, z), salvage: o.salvage })
  const gateLane = (x, z) => Math.abs(x - GATE_X) < 4.5 && z > 70
  const roadBand = (z) => Math.abs(z - ROAD_Z) < 6.5
  // Poisson-ish fill: jittered grid with a per-zone density
  const fill = (x0, z0, x1, z1, step, fn) => {
    for (let z = z0; z < z1; z += step) {
      for (let x = x0; x < x1; x += step) {
        const px = x + rnd() * step
        const pz = z + rnd() * step
        if (gateLane(px, pz) || roadBand(pz)) continue
        fn(px, pz)
      }
    }
  }
  const pine = (x, z, s = 1) => add(['pine0', 'pine1', 'pine2'][Math.floor(rnd() * 3)], x, z, { s: s * (0.8 + rnd() * 0.45) })
  const broad = (x, z) => add(rnd() < 0.15 ? 'broad2' : rnd() < 0.5 ? 'broad0' : 'broad1', x, z, { s: 0.85 + rnd() * 0.35 })
  const bush = (x, z) => add(['bush0', 'bush1', 'bush2'][Math.floor(rnd() * 3)], x, z, { s: 0.7 + rnd() * 0.6 })
  const camp0 = { x0: BASE.START[0] - 1.5, z0: BASE.START[0] - 1.5, x1: BASE.START[1] + 1.5, z1: BASE.START[1] + 1.5 }
  const inStart = (x, z) => x > camp0.x0 && x < camp0.x1 && z > camp0.z0 && z < camp0.z1
  // north: woods, ridge and forest
  fill(-40, -40, 150, 40, 2.6, (x, z) => {
    if (inStart(x, z)) return
    const zn = zoneAt(x, z)
    if (zn !== 'woods' && zn !== 'ridge' && zn !== 'forest') return
    const k = rnd()
    const dens = zn === 'forest' ? 0.78 : zn === 'ridge' ? 0.7 : 0.55
    if (k < dens) pine(x, z, zn === 'ridge' ? 1.05 : 1)
    else if (k < dens + 0.08) broad(x, z)
    else if (k < dens + 0.16) bush(x, z)
    else if (k < dens + 0.19) add(rnd() < 0.5 ? 'boulder0' : 'boulder1', x, z, { s: 0.8 + rnd() * 0.5 })
    else if (k < dens + 0.22) add('log', x, z)
    else if (k < dens + 0.25) add('stump', x, z)
  })
  // west: meadow, orchard, fields
  fill(-40, 40, 40, 100, 3.2, (x, z) => {
    if (inStart(x, z)) return
    const zn = zoneAt(x, z)
    const k = rnd()
    if (zn === 'meadow') {
      if (k < 0.18) add(rnd() < 0.5 ? 'flowers0' : 'flowers1', x, z)
      else if (k < 0.26) bush(x, z)
      else if (k < 0.29) broad(x, z)
      else if (k < 0.31) add('boulder1', x, z)
    } else if (zn === 'fields') {
      if (k < 0.1) add('hay', x, z)
      else if (k < 0.2) add(rnd() < 0.5 ? 'flowers0' : 'flowers1', x, z)
      else if (k < 0.24) broad(x, z)
    }
  })
  // orchard rows
  for (let z = 43; z < 70; z += 4.2) for (let x = 22; x < 29; x += 4) add(rnd() < 0.5 ? 'fruit0' : 'fruit1', x + rnd() * 0.6, z + rnd() * 0.6, { s: 0.9 + rnd() * 0.3, salvage: true })
  // hedgerows along the west fields
  for (let z = -30; z < 100; z += 1.6) {
    if (rnd() < 0.85) bush(4 + rnd(), z)
    if (rnd() < 0.7) bush(-14 + rnd(), z)
  }
  for (let x = -40; x < 18; x += 1.7) if (rnd() < 0.8) bush(x, 58 + rnd())
  // east: wrecks and containers
  for (let z = 42; z < 70; z += 5.5) {
    for (let x = 74; x < 81; x += 3.5) {
      const k = rnd()
      if (k < 0.62) add(`car${Math.floor(rnd() * 5)}`, x + rnd(), z + rnd(), { ry: (rnd() < 0.5 ? 0 : Math.PI) + (rnd() - 0.5) * 0.5 })
      else if (k < 0.75) add('tires', x, z)
      else if (k < 0.88) add('scrap', x, z)
      else add('pickup', x, z, { ry: rnd() * 6 })
    }
  }
  for (let z = 42; z < 70; z += 7) {
    for (const x of [84.5, 89]) {
      const kind = `cont${Math.floor(rnd() * 4)}`
      add(kind, x, z + 2.8, { ry: (rnd() < 0.5 ? 0 : Math.PI) + (rnd() - 0.5) * 0.08 })
      if (rnd() < 0.45) add(`cont${Math.floor(rnd() * 3)}`, x + (rnd() - 0.5) * 0.3, z + 2.8, { y: 2.6, ry: (rnd() - 0.5) * 0.1 })
    }
  }
  add('forklift', 86.8, 70, { ry: 0.5 })
  // east scrub beyond
  fill(92, 20, 150, 100, 3.4, (x, z) => {
    const k = rnd()
    if (k < 0.1) add('dead', x, z, { s: 0.8 + rnd() * 0.4 })
    else if (k < 0.3) add('bush2', x, z, { s: 0.6 + rnd() * 0.6 })
    else if (k < 0.36) add('boulder1', x, z)
    else if (k < 0.42) broad(x, z)
    else if (k < 0.45) add(`car${Math.floor(rnd() * 5)}`, x, z)
  })
  // south: loading yard, roadside lot, then the road and beyond
  for (let z = 74; z < 81; z += 3) {
    for (let x = 22; x < 91; x += 3.4) {
      if (gateLane(x, z)) continue
      const k = rnd()
      if (k < 0.18) add('pallets', x, z)
      else if (k < 0.33) add('crates', x, z)
      else if (k < 0.42) add('barrels', x, z)
      else if (k < 0.48) add('reel', x, z)
      else if (k < 0.55) add('planks', x, z)
    }
  }
  add('forklift', 34, 77, { ry: 1.2 })
  for (let z = 84; z < 91; z += 3.5) {
    for (let x = 22; x < 91; x += 4) {
      if (gateLane(x, z)) continue
      const k = rnd()
      if (k < 0.25) add(`car${Math.floor(rnd() * 5)}`, x, z, { ry: Math.PI / 2 + (rnd() - 0.5) * 0.6 })
      else if (k < 0.33) add('tires', x, z)
      else if (k < 0.4) add('barrels', x, z)
      else if (k < 0.5) bush(x, z)
    }
  }
  // the main road: abandoned traffic
  for (let x = -40; x < 150; x += 7 + rnd() * 9) {
    const lane = rnd() < 0.5 ? -1.8 : 1.8
    if (rnd() < 0.55) add(rnd() < 0.08 ? 'bus' : rnd() < 0.2 ? 'pickup' : `car${Math.floor(rnd() * 5)}`, x, ROAD_Z + lane, { ry: (lane < 0 ? Math.PI / 2 : -Math.PI / 2) + (rnd() - 0.5) * 0.7 })
  }
  fill(-40, 110, 150, 150, 3.5, (x, z) => {
    const k = rnd()
    if (k < 0.12) broad(x, z)
    else if (k < 0.3) add('bush2', x, z, { s: 0.6 + rnd() * 0.6 })
    else if (k < 0.34) add('dead', x, z)
  })
  // a few trees and bushes scattered on the edges of every zone
  fill(-40, 40, 150, 100, 6, (x, z) => {
    const zn = zoneAt(x, z)
    if (zn === 'camp' || inStart(x, z)) return
    if (zn === 'meadow' || zn === 'fields' || zn === 'scrub') if (rnd() < 0.08) broad(x, z)
  })
  return F
}

// ---------------------------------------------------------------- static scenery
function roadModel() {
  const b = new Builder()
  const len = 260
  const cx = 56
  b.box(len, 0.06, 7.4, { mat: 'asphalt', color: '#ffffff', x: cx, y: 0.0, z: ROAD_Z, ao: 0 })
  for (const sz of [-1, 1]) b.box(len, 0.07, 0.15, { mat: 'paint', color: '#d8d4c4', x: cx, y: 0.005, z: ROAD_Z + sz * 3.4, ao: 0 })
  for (let x = cx - len / 2; x < cx + len / 2; x += 6) b.box(3, 0.07, 0.14, { mat: 'paint', color: '#d8b040', x: x + 1.5, y: 0.006, z: ROAD_Z, ao: 0 })
  // power poles along the north verge with sagging lines
  const poles = []
  for (let x = cx - len / 2 + 6; x < cx + len / 2; x += 28) {
    const z = ROAD_Z - 5.2
    b.cyl(0.14, 0.18, 9, { mat: 'wood', color: '#9a8a74', x, y: 4.5, z, seg: 8 })
    b.box(2.2, 0.14, 0.14, { mat: 'wood', color: '#8a7a64', x, y: 8.4, z })
    for (const dx of [-0.9, -0.3, 0.9]) b.cyl(0.04, 0.05, 0.18, { mat: 'glass', color: '#6a8a6a', x: x + dx, y: 8.56, z })
    poles.push([x, z])
  }
  for (let i = 0; i < poles.length - 1; i++) {
    for (const dx of [-0.9, -0.3, 0.9]) b.rope([[poles[i][0] + dx, 8.62, poles[i][1]], [poles[i + 1][0] + dx, 8.62, poles[i + 1][1]]], 0.015, { mat: 'rubber', color: '#1a1a1a', sag: 0.35, steps: 12 })
  }
  // a faded billboard
  b.at({ x: 18, z: ROAD_Z + 8, ry: Math.PI }, () => {
    for (const sx of [-1, 1]) b.box(0.25, 5, 0.25, { mat: 'wood', color: '#8a7a64', x: sx * 2.6, y: 2.5 })
    b.box(6.4, 2.8, 0.15, { mat: 'wood', color: '#c8c0b0', y: 4.6 })
    sign(b, 'SUNNYVALE  ·  A GREAT PLACE TO LIVE', { y: 4.6, z: 0.08, w: 6, h: 2.4, bg: '#7a9ab0', fg: '#f8f4e8', font: '700 64px "Saira Condensed", sans-serif' })
  })
  return b.build()
}
function ruinsModel(seed) {
  const rnd = seeded(seed)
  const b = new Builder()
  const house = (x, z, ry, w, d, hh, broken) => {
    b.at({ x, z, ry }, () => {
      const col = ['#c8b8a0', '#a8b0b0', '#c8a888', '#b0a890', '#d0c8b0'][Math.floor(rnd() * 5)]
      const mat = rnd() < 0.5 ? 'siding' : 'brick'
      b.box(w, 0.4, d, { mat: 'concrete', color: '#b8b4ac', y: 0.2 })
      for (const sz of [-1, 1]) b.box(w, hh, 0.2, { mat, color: col, y: 0.4 + hh / 2 - (broken && sz > 0 ? hh * 0.3 : 0), z: (sz * (d - 0.2)) / 2, sy: broken && sz > 0 ? 0.4 : 1 })
      for (const sx of [-1, 1]) b.box(0.2, hh, d, { mat, color: col, x: (sx * (w - 0.2)) / 2, y: 0.4 + hh / 2 })
      for (let i = 0; i < Math.floor(w / 2.4); i++) windowPane(b, { x: -w / 2 + 1.4 + i * 2.4, y: 0.4 + hh * 0.55, z: -d / 2 - 0.02, w: 0.9, h: 0.9, ry: Math.PI, boards: rnd() < 0.5 })
      if (!broken) {
        const slope = 0.5
        const rl = d / 2 / Math.cos(slope) + 0.4
        for (const s of [-1, 1]) b.box(w + 0.6, 0.12, rl, { mat: 'shingles', color: '#ffffff', y: 0.4 + hh + Math.tan(slope) * d / 4, z: (s * d) / 4, rx: s * slope })
      } else {
        b.box(w * 0.6, 0.12, d * 0.5, { mat: 'shingles', color: '#ffffff', y: 0.4 + hh * 0.6, z: -d / 4, rx: -0.5, x: -w * 0.15 })
        for (let i = 0; i < 6; i++) b.box(0.3 + rnd(), 0.15, 0.2, { mat: 'wood', color: '#6a5a48', x: (rnd() - 0.5) * w, y: 0.5, z: (rnd() - 0.5) * d, ry: rnd() * 3, rz: (rnd() - 0.5) * 0.5 })
        for (let i = 0; i < 4; i++) b.box(0.4, 0.06, 2 + rnd() * 2, { mat: 'wood', color: '#5a4a3a', x: (rnd() - 0.5) * w * 0.8, y: 0.4 + hh * 0.5 + rnd(), z: (rnd() - 0.5) * d * 0.6, rx: rnd() - 0.5, rz: rnd() - 0.5, ry: rnd() * 3 })
      }
    })
  }
  for (let i = 0; i < 9; i++) house(-20 + i * 18 + rnd() * 6, ROAD_Z + 18 + rnd() * 6, Math.PI + (rnd() - 0.5) * 0.2, 9 + rnd() * 4, 7 + rnd() * 2, 3.2 + rnd() * 1.6, rnd() < 0.45)
  for (let i = 0; i < 4; i++) house(118 + rnd() * 10, 20 + i * 22, Math.PI / 2 + (rnd() - 0.5) * 0.3, 9, 7, 3.5, rnd() < 0.5)
  // water tower on the hill to the east
  b.at({ x: 130, z: -10 }, () => {
    for (let i = 0; i < 4; i++) {
      const a = (i / 4) * Math.PI * 2 + Math.PI / 4
      b.beam([Math.cos(a) * 3, 0, Math.sin(a) * 3], [Math.cos(a) * 2.2, 14, Math.sin(a) * 2.2], 0.25, 0.25, { mat: 'paint', color: '#8a8e92' })
    }
    b.cyl(3.2, 3.2, 4, { mat: 'paint', color: '#c8ccd0', y: 16, seg: 20 })
    b.cone(3.4, 1.6, { mat: 'paint', color: '#a8acb0', y: 18.8, seg: 20 })
    b.cyl(3.21, 3.21, 1.2, { mat: 'paint', color: '#7a9ab0', y: 16.5, seg: 20, ts: 0.2, tl: 2, open: true })
  })
  return b.build()
}

// ---------------------------------------------------------------- world
// Four bicycles in a rack, for the motor pool by the gate.
function bikeRack() {
  const b = new Builder()
  b.box(2.6, 0.06, 0.08, { mat: 'steel', color: '#8a8e92', y: 0.45 })
  for (const x of [-1.25, 1.25]) b.box(0.06, 0.45, 0.06, { mat: 'steel', color: '#8a8e92', x, y: 0.22 })
  for (let i = 0; i < 4; i++) {
    b.at({ x: -0.95 + i * 0.63, ry: Math.PI / 2, rz: 0.05 * (i - 1.5) }, () => {
      const col = ['#c8302a', '#2a5a9a', '#3a7a4a', '#d8a020'][i]
      for (const s of [-0.5, 0.5]) b.torus(0.33, 0.025, { mat: 'rubber', color: '#1a1a1a', y: 0.35, z: s, ry: Math.PI / 2, rs: 6, ts2: 18 })
      b.beam([0, 0.35, -0.5], [0, 0.75, 0.05], 0.04, 0.04, { mat: 'paint', color: col })
      b.beam([0, 0.35, 0.5], [0, 0.75, 0.05], 0.04, 0.04, { mat: 'paint', color: col })
      b.beam([0, 0.75, 0.05], [0, 0.85, 0.45], 0.03, 0.03, { mat: 'steel', color: '#8a8e92' })
      b.box(0.5, 0.025, 0.025, { mat: 'steel', color: '#8a8e92', y: 0.88, z: 0.45 })
      b.box(0.12, 0.05, 0.22, { mat: 'leather', color: '#1a1a1a', y: 0.82, z: -0.12 })
    })
  }
  return b.build()
}

// The land round the camp, by its site (game/data.js SITES): a farmstead's
// barn, silo and fields; a depot's rails, containers and a boxcar; a
// marina's river, jetty and boats. The lumber yard is the land as it was.
const SITE_LAND = {
  farm: { lush: '#dcefb0', dry: '#f0dca0', clear: (f) => f.x < 12 && f.z > 34 && f.z < 80 },
  depot: { lush: '#cfccb4', dry: '#ddd0b2', clear: (f) => (f.z > 4 && f.z < 19) || (f.x > 96 && f.z > 30 && f.z < 80) },
  marina: { lush: '#d6ecc4', dry: '#e8dcb0', clear: (f) => f.z < 17, flat: { x0: -190, z0: -120, x1: 300, z1: 112 } },
}
function siteModel(site) {
  const b = new Builder()
  const rnd = seeded(907)
  if (site === 'farm') {
    // the barn and its silo out west, the fields beside them
    b.at({ x: 2, z: 50, ry: Math.PI / 2 }, () => {
      b.box(14, 6, 10, { mat: 'planks', color: '#8a2e22', y: 3 })
      gableRoof(b, { w: 14.6, d: 10.6, y: 6, rise: 3.4, mat: 'roofmetal', color: '#5e605c' })
      b.box(4.2, 4.6, 0.2, { mat: 'planks', color: '#6a2018', y: 2.3, z: 5.08 })
      for (const sx of [-2.1, 0, 2.1]) b.box(0.16, 4.7, 0.26, { mat: 'paint', color: '#ece4d4', x: sx, y: 2.35, z: 5.14 })
      b.box(4.2, 0.16, 0.26, { mat: 'paint', color: '#ece4d4', y: 4.66, z: 5.14 })
      b.box(1.6, 1.4, 0.2, { mat: 'planks', color: '#6a2018', y: 7.4, z: 5.05 })
    })
    b.cyl(2.3, 2.3, 11, { mat: 'metal', color: '#b0b4b0', x: 3, y: 5.5, z: 63, seg: 22 })
    b.sphere(2.3, { mat: 'metal', color: '#8e928e', x: 3, y: 11, z: 63, tl: Math.PI / 2, ws: 22, hs: 8 })
    for (let r = 0; r < 12; r++) cropRow(b, { x: -14, z: 22 + r * 1.5, len: 22, kind: r % 4 === 3 ? 'cabbage' : 'corn', seed: 40 + r })
    for (let i = 0; i < 9; i++) hayBale(b, { x: -2 + rnd() * 10, z: 70 + rnd() * 8, ry: rnd() * 3 })
    // a fence round the fields
    for (let z = 20; z <= 40; z += 2.5) b.box(0.12, 1.1, 0.12, { mat: 'wood', color: '#7a6248', x: -26, y: 0.55, z })
    b.box(0.06, 0.08, 20, { mat: 'wood', color: '#8a7058', x: -26, y: 0.9, z: 30 })
  } else if (site === 'depot') {
    // a rail spur along the north, a boxcar left on it
    for (const z of [10.6, 12.1]) b.box(400, 0.16, 0.12, { mat: 'steel', color: '#6a625a', y: 0.2, z })
    for (let x = -140; x < 260; x += 0.9) b.box(0.24, 0.12, 2.6, { mat: 'wood', color: '#4a3e34', x, y: 0.08, z: 11.35, shadow: false })
    b.box(400, 0.06, 4.2, { mat: 'gravel', color: '#8a8478', y: 0.03, z: 11.35, shadow: false })
    b.at({ x: 30, z: 11.35 }, () => {
      b.box(14, 3.4, 3, { mat: 'paint', color: '#7a3a2a', y: 2.5 })
      b.box(3, 2.8, 0.1, { mat: 'paint', color: '#6a3022', y: 2.3, z: 1.55 })
      for (const x of [-5, 5]) for (const z of [-0.7, 0.7]) b.cyl(0.42, 0.42, 0.2, { mat: 'steel', color: '#2a2826', x, y: 0.5, z, rx: Math.PI / 2 })
    })
    // a gantry crane over the container stacks
    for (const x of [100, 118]) for (const z of [34, 70]) b.box(0.6, 12, 0.6, { mat: 'paint', color: '#c89a2a', x, y: 6, z })
    for (const z of [34, 70]) b.box(19, 0.8, 0.8, { mat: 'paint', color: '#c89a2a', x: 109, y: 12, z })
    b.box(1, 0.8, 37, { mat: 'paint', color: '#c89a2a', x: 109, y: 12.4, z: 52 })
  } else if (site === 'marina') {
    // the river: the far bank, the water, a jetty and boats
    b.box(520, 0.04, 140, { mat: 'water', color: '#3e5a62', y: 0.1, x: 56, z: -55, shadow: false })
    b.box(520, 0.3, 4, { mat: 'dirt', color: '#6a5a48', y: 0.05, x: 56, z: 15.4, shadow: false })
    for (let i = 0; i < 40; i++) b.box(0.8 + rnd(), 0.5, 0.7, { mat: 'concrete', color: shadeHex('#8a8680', -rnd() * 0.2), x: -60 + i * 6 + rnd() * 3, y: 0.15, z: 14.2 + rnd(), ry: rnd() * 3 })
    b.at({ x: 56, z: 8 }, () => {
      b.box(2.4, 0.18, 16, { mat: 'planks', color: '#8a7458', y: 0.55 })
      for (let z = -7.5; z <= 7.5; z += 2.5) for (const x of [-1.1, 1.1]) b.cyl(0.12, 0.12, 1.6, { mat: 'wood', color: '#5a4a38', x, y: 0, z })
    })
    const boat = (x, z, ry, len, col, ashore) =>
      b.at({ x, z, ry, y: ashore ? 0.7 : 0.1 }, () => {
        // the hull side-on, its bottom sweeping up to the bow, as wide as a boat
        b.extrude([[-len / 2, 0.15], [len / 2 - 1.3, 0], [len / 2, 0.95], [-len / 2, 0.95]], 1.8, { mat: 'paint', color: col, z: -0.9 })
        b.box(len, 0.08, 1.9, { mat: 'paint', color: '#e8e4dc', y: 0.97 })
        b.box(len * 0.3, 0.8, 1.3, { mat: 'paint', color: '#e8e4dc', x: -len * 0.1, y: 1.4 })
        b.box(len * 0.3 + 0.1, 0.06, 1.4, { mat: 'paint', color: '#3a3a3a', x: -len * 0.1, y: 1.82 })
        if (ashore) for (const sx of [-len / 3, len / 3]) b.box(0.4, 0.7, 1.6, { mat: 'wood', color: '#5a4a38', x: sx, y: -0.35 })
      })
    boat(52.5, 4, 0.05, 6, '#2a4a6a', false)
    boat(60, 1, -0.1, 5, '#e8e4dc', false)
    boat(34, 18.4, 0.3, 7, '#8a2e22', true)
    boat(80, 18.6, -0.2, 6, '#2e5a48', true)
  }
  const g = b.build()
  g.traverse((o) => {
    if (o.isMesh) {
      o.castShadow = true
      o.receiveShadow = true
    }
  })
  return g
}

export class BaseWorld {
  constructor(base, opts = {}) {
    this.base = base
    const scene = base.scene
    this.scene = scene
    this.splat = new Splat(-44, -44, 200, 0.5)
    const land = SITE_LAND[S?.site] || null
    this.terrain = new Terrain(scene, { cx: 56, cz: 56, size: 470, segs: 235, flat: land?.flat || { x0: 4, z0: 4, x1: 108, z1: 112 }, splat: this.splat })
    if (land) {
      const tu = this.terrain.material.userData.uniforms
      tu.uLush.value.set(land.lush)
      tu.uDry.value.set(land.dry)
    }
    this.features = generate(opts.seed ?? 1234).filter((f) => !land?.clear(f))
    this.scatters = {}
    for (const [k, K] of Object.entries(KINDS)) {
      if (!this.features.some((f) => f.kind === k)) continue
      this.scatters[k] = new Scatter(scene, K.make(), K.max, { wind: K.wind, shadow: K.shadow !== false, lod: K.lod ? K.lod() : null })
    }
    this.statics = new THREE.Group()
    this.statics.add(roadModel(), ruinsModel(77))
    if (land) this.statics.add(siteModel(S.site))
    // the depot's containers, stacked under the crane
    if (S?.site === 'depot')
      for (let i = 0; i < 12; i++) {
        const c = containerModel({ seed: 300 + i })
        c.position.set(103 + (i % 3) * 3.1 - 0.5, (Math.floor(i / 6) % 2) * 2.6, 40 + (Math.floor(i / 3) % 2) * 7 + (i >= 6 ? 14 : 0))
        c.rotation.y = Math.PI / 2
        this.statics.add(c)
      }
    this.statics.traverse((o) => {
      if (o.isMesh) {
        o.castShadow = true
        o.receiveShadow = true
      }
    })
    for (const o of this.statics.children) o.traverse((m) => m.isMesh && (m.position.y += 0))
    scene.add(this.statics)
    this.grassCount = opts.grass ?? 40000
    this.grass = null
    this.lastKey = ''
    // only what the camera (and the sun's shadow box) can reach is drawn
    this.cullView = new CullView()
    this.culled = false
  }
  // Pack the scenery in view into the instance buffers (a few times a
  // second at most: when the camera or sun has moved enough, or the scenery
  // itself changed).
  cull(camera, sun, focus) {
    const V = this.cullView
    if (this.culled && !V.moved(camera, sun, focus)) return
    this.culled = true
    V.capture(camera, sun, focus)
    for (const sc of Object.values(this.scatters)) sc.cull(V, focus)
    this.grass?.cull(V, focus)
    if (this.nearOn) this.nearGrass.cull(V, focus)
  }
  // Which features are visible: outside the fence, and not yet cleared by an expansion in progress.
  visibleFeatures() {
    const b = bounds()
    const ex = S.expanding ? EXPANSIONS.find((e) => e.id === S.expanding.id) : null
    const exRect = ex ? this.expansionLand(ex.id) : null
    const prog = S.expanding ? 1 - S.expanding.left / S.expanding.total : 0
    return this.features.filter((f) => {
      if (f.x > b.x0 - 1.6 && f.x < b.x1 + 2.6 && f.z > b.z0 - 1.6 && f.z < b.z1 + 2.6) return false
      if (exRect && f.x > exRect.x0 - 1 && f.x < exRect.x1 + 1 && f.z > exRect.z0 - 1 && f.z < exRect.z1 + 1 && f.h < prog) return false
      if (Math.abs(f.x - this.gateX()) < 4 && f.z > b.z1 && f.z < ROAD_Z - 4) return false
      return true
    })
  }
  gateX() {
    const g = gateTiles()
    return g[1] + 0.5
  }
  expansionLand(id) {
    const X = EXPANSIONS.find((e) => e.id === id)
    const b = bounds()
    const d = 10
    if (X.side === 'n') return { x0: b.x0, x1: b.x1, z0: b.z0 - d, z1: b.z0 }
    if (X.side === 's') return { x0: b.x0, x1: b.x1, z0: b.z1, z1: b.z1 + d }
    if (X.side === 'w') return { x0: b.x0 - d, x1: b.x0, z0: b.z0, z1: b.z1 }
    return { x0: b.x1, x1: b.x1 + d, z0: b.z0, z1: b.z1 }
  }
  // Rebuild instance lists and grid blocking (call when the camp's shape changes).
  refresh(force = false) {
    const prog = S.expanding ? Math.floor((1 - S.expanding.left / S.expanding.total) * 20) : -1
    const b = bounds()
    const key = `${b.x0},${b.x1},${b.z0},${b.z1}|${S.expanding?.id || ''}|${prog}`
    if (!force && key === this.lastKey) return false
    this.lastKey = key
    this.culled = false
    const vis = this.visibleFeatures()
    const by = {}
    for (const f of vis) (by[f.kind] ||= []).push(f)
    for (const [k, sc] of Object.entries(this.scatters)) sc.set((by[k] || []).map((f) => ({ x: f.x, y: f.y + this.terrain.heightAt(f.x, f.z), z: f.z, ry: f.ry, s: f.s, sy: f.sy })))
    // grid: block tiles under trunks, cars, containers
    const g = this.base.grid
    for (const t of this.blocked || []) if (g.owner[g.i(t[0], t[1])] === 'world') g.set(t[0], t[1], 0, 0, null)
    this.blocked = []
    for (const f of vis) {
      const r = KINDS[f.kind]?.block
      if (!r) continue
      const tx = Math.floor(f.x)
      const tz = Math.floor(f.z)
      const rr = Math.ceil(r - 0.5)
      for (let dx = -rr; dx <= rr; dx++) {
        for (let dz = -rr; dz <= rr; dz++) {
          const x = tx + dx
          const z = tz + dz
          if (!g.inb(x, z) || g.owner[g.i(x, z)]) continue
          if (Math.hypot(dx, dz) > r + 0.3) continue
          g.set(x, z, BLOCK, 1, 'world')
          this.blocked.push([x, z])
        }
      }
    }
    return true
  }
  // Paint the ground from the camp's current state.
  repaint() {
    const sp = this.splat
    sp.clear()
    const b = bounds()
    // forest floor under the woods
    sp.rect(-50, -50, 160, 37, 3, 0.85, 4, 2)
    sp.rect(-50, -50, 160, 22, 3, 1, 3, 2)
    // field soil to the far west, scrub to the east
    sp.rect(-50, 62, 2, 100, 0, 0.35, 3, 2)
    sp.rect(94, 20, 160, 100, 0, 0.3, 4, 2)
    // loading yard and roadside gravel
    sp.rect(20, 73, 92, 82, 1, 0.55, 1.5, 1)
    sp.rect(20, 83, 92, 92, 0, 0.45, 1.5, 1)
    // freight yard gravel, wrecking lot dirt
    sp.rect(82, 40, 93, 72, 1, 0.7, 1.5, 1)
    sp.rect(72, 40, 82, 72, 0, 0.6, 1.5, 1)
    // the camp
    sp.rect(b.x0, b.z0, b.x1 + 1, b.z1 + 1, 0, 1, 1.4, 0.8)
    // a muddy strip along the inside of the fence
    sp.paint(b.x0, b.z0, b.x1 + 1, b.z1 + 1, (x, z) => {
      const inside = Math.min(x - b.x0, b.x1 + 1 - x, z - b.z0, b.z1 + 1 - z)
      return inside < 0 ? 1 - inside : Math.abs(inside - 1.0) - 0.9
    }, 2, 0.35, 0.8, 0.5)
    // clearing in progress
    if (S.expanding) {
      const r = this.expansionLand(S.expanding.id)
      const prog = 1 - S.expanding.left / S.expanding.total
      sp.rect(r.x0, r.z0, r.x1, r.z1, 0, 0.35 + prog * 0.5, 2, 1.2)
    }
    // paths: gate → fire → every station
    const gx = this.gateX()
    const fire = S.stations.find((s) => s.type === 'campfire')
    const fc = fire ? [fire.x + 2, fire.z + 2] : [56, 56]
    sp.line([[gx, b.z1 + 12], [gx, b.z1 - 2], fc], 2.4, 2, 0.55, 1, 0.5)
    for (const st of S.stations) {
      if (st.type === 'campfire') continue
      const [w, d] = stationSize(st)
      const front = [[st.x + w / 2, st.z + d + 0.6], [st.x + w + 0.6, st.z + d / 2], [st.x + w / 2, st.z - 0.6], [st.x - 0.6, st.z + d / 2]][(st.rot || 0) & 3]
      sp.line([fc, front], 1.3, 2, 0.4, 0.8, 0.4)
      if (st.level >= 2) sp.rect(st.x - 0.3, st.z - 0.3, st.x + w + 0.3, st.z + d + 0.3, 1, st.level >= 3 ? 0.85 : 0.6, 0.8, 0.4)
      if (st.type === 'collector' || st.type === 'filter') sp.circle(st.x + w / 2, st.z + d / 2, Math.max(w, d) * 0.6, 2, 0.6, 1.5)
      if (st.type === 'farm') sp.rect(st.x, st.z, st.x + w, st.z + d, 2, 0.5, 0.8, 0.3)
    }
    // the dirt track to the road, with ruts
    sp.line([[gx, b.z1 + 1], [gx, ROAD_Z - 3.7]], 3.6, 0, 0.9, 1.2, 0.5)
    for (const dx of [-0.85, 0.85]) sp.line([[gx + dx, b.z1 + 1], [gx + dx, ROAD_Z - 3.7]], 0.5, 2, 0.6, 0.4, 0.15)
    sp.rect(-80, ROAD_Z - 5.5, 200, ROAD_Z + 5.5, 1, 0.75, 1.5, 1)
    // orchard and meadow tree bases
    for (const f of this.features) if (f.kind.startsWith('fruit')) sp.circle(f.x, f.z, 1.1, 0, 0.45, 0.8)
    sp.upload()
  }
  // Clutter in the strip just inside the wall, where nothing can be built:
  // what's left of the lumber yard, plus the camp's supply van by the gate.
  // The camp wears what it has done: a pennant over the fire circle for every
  // production medal, in the colour of the goods, and a flag that climbs its
  // pole and changes colour with each camp tier.
  buildPennants() {
    const fire = S.stations.find((s) => s.type === 'campfire')
    const tier = campTier()
    const list = []
    for (const [k, n] of Object.entries(S.output?.medal || {})) if (RES[k]) for (let i = 1; i <= n; i++) list.push([k, i])
    const own = S.legacy && !flagOf(S.legacy.flag).band ? S.legacy.flag : null
    const past = Math.min(24, S.legacy?.camps || 0)
    const key = fire ? `${fire.x},${fire.z}|${tier}|${list.join(';')}|${own}|${past}` : ''
    if (key === this.pennantKey) return
    this.pennantKey = key
    if (this.pennants) {
      this.scene.remove(this.pennants)
      this.pennants.traverse((o) => o.isMesh && o.geometry.dispose())
      this.pennants = null
    }
    if (!fire || (!list.length && !tier && !own && !past)) return
    const g = new THREE.Group()
    const B = new Builder()
    const R = 1.85
    const P = [[-R, -R], [R, -R], [R, R], [-R, R]]
    const top = 3.35
    if (list.length) for (const [x, z] of P) B.cyl(0.032, 0.038, 0.8, { mat: 'wood', color: '#a88a62', x, y: 2.98, z, seg: 8 })
    const cloth = pennantMat()
    const pos = []
    const nor = []
    const col = []
    const swing = []
    const c = new THREE.Color()
    const tri = (a, b2, d, n, cc, w) => {
      for (const [i, v] of [a, b2, d].entries()) {
        pos.push(...v)
        nor.push(...n)
        col.push(cc.r, cc.g, cc.b)
        swing.push(w[i])
      }
    }
    // 11 to a side; a second row hangs under the first once it is full
    const per = 11
    for (let i = 0; i < list.length; i++) {
      const [k, lv] = list[i]
      const side = Math.floor(i / per) % 4
      const row = Math.floor(i / (per * 4))
      const [ax, az] = P[side]
      const [bx, bz] = P[(side + 1) % 4]
      const t = ((i % per) + 0.7) / (per + 0.4)
      const x = ax + (bx - ax) * t
      const z = az + (bz - az) * t
      const y = top - row * 0.42 - Math.sin(t * Math.PI) * 0.16
      const L = 3.7
      const ux = (bx - ax) / L
      const uz = (bz - az) / L
      const n = [-uz, 0.1, ux]
      const w = 0.12
      const h = 0.26 + lv * 0.025
      c.set(RES[k].color)
      const l = [x - ux * w, y, z - uz * w]
      const r = [x + ux * w, y, z + uz * w]
      tri(l, r, [x, y - h, z], n, c, [0, 0, 1])
      // from the third medal up, a gold band; the fifth is half gold
      if (lv >= 3) {
        const f = lv >= 5 ? 0.55 : lv === 4 ? 0.36 : 0.22
        const o = [n[0] * 0.006, 0, n[2] * 0.006]
        const p = (q, e) => [q[0] + (x - q[0]) * e + o[0], y - h * e, q[2] + (z - q[2]) * e + o[2]]
        c.set('#f0c048')
        for (const s of [1, -1]) {
          o[0] = n[0] * 0.006 * s
          o[2] = n[2] * 0.006 * s
          tri(p(l, 1 - f), p(r, 1 - f), [x + o[0], y - h, z + o[2]], n, c, [1 - f, 1 - f, 1])
        }
      }
    }
    if (list.length) for (let i = 0; i < 4; i++) B.rope([[P[i][0], top, P[i][1]], [P[(i + 1) % 4][0], top, P[(i + 1) % 4][1]]], 0.006, { mat: 'rubber', color: '#3a342c', sag: 0.16, steps: 10 })
    // the camp flag, higher with every tier
    let flown = null
    if (tier || own) {
      const H = 4.2 + tier * 0.28
      const [x, z] = [-R - 0.16, -R - 0.16]
      B.cyl(0.03, 0.05, H, { mat: 'wood', color: '#c8b088', x, y: H / 2, z, seg: 10 })
      B.sphere(0.06, { mat: 'metal', color: '#e8c060', x, y: H + 0.04, z, ws: 10, hs: 8 })
      const W = 1.25
      const HH = 0.78
      const nx = 12
      const at = (u, v) => [x + 0.04 + u * W, H - 0.06 - v * HH, z]
      if (own) {
        const q = { p: [], n: [], uv: [], s: [], i: [] }
        for (let j = 0; j <= 4; j++)
          for (let i = 0; i <= nx; i++) {
            q.p.push(...at(i / nx, j / 4))
            q.n.push(0, 0, 1)
            q.uv.push(i / nx, 1 - j / 4)
            q.s.push((i / nx) * 2)
            const a = j * (nx + 1) + i
            if (i < nx && j < 4) q.i.push(a, a + nx + 1, a + 1, a + 1, a + nx + 1, a + nx + 2)
          }
        const fg = new THREE.BufferGeometry()
        fg.setAttribute('position', new THREE.Float32BufferAttribute(q.p, 3))
        fg.setAttribute('normal', new THREE.Float32BufferAttribute(q.n, 3))
        fg.setAttribute('uv', new THREE.Float32BufferAttribute(q.uv, 2))
        fg.setAttribute('aSwing', new THREE.Float32BufferAttribute(q.s, 1))
        fg.setIndex(q.i)
        flown = new THREE.Mesh(fg, flagMat(own))
      }
      const base = new THREE.Color(FLAGS[Math.max(0, Math.min(FLAGS.length, tier) - 1)])
      const band = new THREE.Color('#efe6d0')
      if (!own) for (let i = 0; i < nx; i++)
        for (const [v0, v1, cc] of [[0, 0.38, base], [0.38, 0.62, band], [0.62, 1, base]]) {
          const u0 = i / nx
          const u1 = (i + 1) / nx
          tri(at(u0, v0), at(u0, v1), at(u1, v0), [0, 0, 1], cc, [u0 * 2, u0 * 2, u1 * 2])
          tri(at(u1, v0), at(u0, v1), at(u1, v1), [0, 0, 1], cc, [u1 * 2, u0 * 2, u1 * 2])
        }
    }
    if (past) this.cairn(B, R + 0.05, R + 0.05, past)
    g.add(B.build())
    if (flown) g.add(flown)
    const geo = new THREE.BufferGeometry()
    geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
    geo.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3))
    geo.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
    geo.setAttribute('aSwing', new THREE.Float32BufferAttribute(swing, 1))
    g.add(new THREE.Mesh(geo, cloth))
    g.position.set(fire.x + 2, 0, fire.z + 2)
    g.traverse((o) => {
      if (o.isMesh) {
        o.castShadow = true
        o.receiveShadow = true
      }
    })
    this.pennants = g
    this.scene.add(g)
  }
  // A cairn by the fire: a stone for every camp that came before this one.
  cairn(B, x, z, n) {
    const rnd = seeded(77)
    let k = 0
    let y = 0
    for (let ring = 0; k < n; ring++) {
      const room = [7, 6, 5, 3, 2, 1][Math.min(5, ring)]
      const r = [0.34, 0.27, 0.19, 0.11, 0.06, 0][Math.min(5, ring)]
      const s = 0.15 - ring * 0.012
      for (let i = 0; i < room && k < n; i++, k++) {
        const a = (i / room) * Math.PI * 2 + ring * 0.5
        rock(B, { x: x + Math.cos(a) * r, y: y + s * 0.5, z: z + Math.sin(a) * r, s: s * (0.9 + rnd() * 0.25), seed: 300 + k, color: ['#9a948a', '#87837b', '#a69c8c', '#7c7a75'][k % 4] })
      }
      y += s * 1.05
    }
  }
  buildDecor() {
    this.buildPennants()
    if (this.decor) {
      this.scene.remove(this.decor)
      this.decor.traverse((o) => o.isMesh && o.geometry.dispose())
    }
    const b = bounds()
    const rnd = seeded(4242 + b.x0 * 3 + b.z1 * 7)
    const B = new Builder()
    this.decorLights = []
    const gx = this.gateX()
    const pts = []
    const step = 4.2
    const inset = 0.95
    for (let x = b.x0 + 3; x < b.x1 - 2; x += step) {
      pts.push({ x: x + rnd() * 1.5, z: b.z0 + 1 + inset, ry: 0 })
      if (Math.abs(x - gx) > 6.5) pts.push({ x: x + rnd() * 1.5, z: b.z1 - inset + 0.1, ry: Math.PI })
    }
    for (let z = b.z0 + 3; z < b.z1 - 2; z += step) {
      pts.push({ x: b.x0 + 1 + inset, z: z + rnd() * 1.5, ry: Math.PI / 2 })
      pts.push({ x: b.x1 - inset + 0.1, z: z + rnd() * 1.5, ry: -Math.PI / 2 })
    }
    let lamp = 0
    for (const p of pts) {
      const k = rnd()
      B.at({ x: p.x, z: p.z, ry: p.ry + (rnd() - 0.5) * 0.3 }, () => {
        if (k < 0.16) plankStack(B, { len: 2.2, w: 0.7, layers: 3 + Math.floor(rnd() * 3), seed: Math.floor(rnd() * 99), ry: Math.PI / 2 })
        else if (k < 0.27) logPile(B, { len: 2.4, rows: 2, seed: Math.floor(rnd() * 99), ry: Math.PI / 2 })
        else if (k < 0.37) {
          pallet(B, {})
          for (let i = 0; i < 2 + Math.floor(rnd() * 3); i++) crate(B, { x: -0.3 + (i % 2) * 0.6, y: 0.13 + Math.floor(i / 2) * 0.5, w: 0.55, h: 0.46, d: 0.55, ry: rnd() * 0.2 })
        } else if (k < 0.46) {
          barrel(B, { x: -0.35, color: pick(rnd, ['#3a5878', '#7a3a2a', '#4a5a3a', '#5a5a5a']), seed: Math.floor(rnd() * 99) })
          barrel(B, { x: 0.3, z: 0.1, color: pick(rnd, ['#3a5878', '#7a3a2a', '#4a5a3a']), seed: Math.floor(rnd() * 99) })
          if (rnd() < 0.5) jerrycan(B, { x: 0.75, ry: 0.4 })
        } else if (k < 0.53) tireStack(B, { n: 2 + Math.floor(rnd() * 3) })
        else if (k < 0.6) {
          firewood(B, { len: 1.6, h: 0.9, roof: true, seed: Math.floor(rnd() * 99) })
        } else if (k < 0.67) {
          for (let i = 0; i < 4; i++) pallet(B, { y: i * 0.13, ry: (rnd() - 0.5) * 0.15 })
        } else if (k < 0.72) {
          sandbags(B, { len: 2.0, rows: 2, seed: Math.floor(rnd() * 99) })
        } else if (k < 0.78 && lamp < 14) {
          lamp++
          lampPost(B, { h: 2.4, ry: 0 })
          this.decorLights.push({ x: p.x, z: p.z })
        } else if (k < 0.84) {
          B.cloth(2.0, 1.4, { mat: 'canvas', color: pick(rnd, ['#56646e', '#4f6e4a', '#8a7a5a']), corners: [0.7, 0.75, 0.55, 0.6], sag: -0.25, seed: Math.floor(rnd() * 99) })
        } else if (k < 0.88) wheelbarrow(B, { ry: rnd() * 3 })
        else if (k < 0.93) cinderBlocks(B, { n: 3 + Math.floor(rnd() * 4), seed: Math.floor(rnd() * 99) })
      })
    }
    const g = new THREE.Group()
    g.add(B.build())
    g.traverse((o) => {
      if (o.isMesh) {
        o.castShadow = true
        o.receiveShadow = true
      }
    })
    this.decor = g
    this.scene.add(g)
    // the van blocks its tiles
    const grid = this.base.grid
    for (let dx = -1; dx <= 1; dx++) for (let dz = -3; dz <= 2; dz++) {
      const x = Math.floor(gx - 5.2) + dx
      const z = Math.floor(b.z1 - 3.2) + dz
      if (grid.inb(x, z) && !grid.owner[grid.i(x, z)]) grid.set(x, z, BLOCK, 1, 'decor')
    }
    this.vanPos = { x: gx - 5.2, z: b.z1 - 3.2 }
    this.buildVehicles()
  }
  // The motor pool: the van just inside the gate (on blocks until it is
  // repaired), anything else parked outside by the road. Vehicles out on a
  // run are missing.
  buildVehicles() {
    if (this.vehGroup) {
      this.scene.remove(this.vehGroup)
      this.vehGroup.traverse((o) => o.isMesh && o.geometry.dispose())
    }
    const g = new THREE.Group()
    const b = bounds()
    const gx = this.gateX()
    let slot = 0
    for (const v of S.vehicles || []) {
      if (v.out) continue
      let m = null
      if (v.kind === 'van') {
        m = vanModel({ color: '#cfc8b4', broken: !!v.broken })
        m.position.set(gx - 5.2, 0, b.z1 - 3.2)
        m.rotation.y = Math.PI * 0.92
      } else {
        const x = gx + 5 + slot * 3.4
        const z = b.z1 + 4.2
        slot++
        if (v.kind === 'car') m = carModel({ seed: v.look || 3, wreck: 0, kind: 'sedan' })
        else if (v.kind === 'truck') m = vanModel({ color: '#5a6248', low: '#3a3e30' })
        else m = bikeRack()
        m.position.set(x, 0, z)
        m.rotation.y = Math.PI / 2 + 0.08 * (slot % 2 ? 1 : -1)
      }
      m.traverse((o) => {
        if (o.isMesh) {
          o.castShadow = true
          o.receiveShadow = true
        }
      })
      m.userData.pick = { type: 'vehicle', id: v.id }
      g.add(m)
    }
    this.vehGroup = g
    this.scene.add(g)
  }
  // First person: a denser patch of grass round the player's feet (the
  // field is sized for a camera forty metres up, and reads as bare at eye
  // level). It is laid again when they have walked a dozen metres on.
  setNearGrass(on, x = 0, z = 0) {
    if (!on || !this.grassCount) {
      if (this.nearGrass && this.nearOn) this.nearGrass.setVisible(false)
      this.nearOn = false
      return
    }
    const R = 26
    if (!this.nearGrass) {
      const b = bounds()
      this.nearGrass = new GrassField(this.scene, this.splat, {
        count: 0,
        seed: 91,
        heightFn: (gx, gz) => this.terrain.heightAt(gx, gz),
        avoid: (gx, gz) => (gx > b.x0 - 0.5 && gx < b.x1 + 1.5 && gz > b.z0 - 0.5 && gz < b.z1 + 1.5) || Math.abs(gz - ROAD_Z) < 3.9,
        cap: 16000,
      })
      this.nearAt = null
    }
    const N = this.nearGrass
    if (!this.nearAt || Math.hypot(x - this.nearAt.x, z - this.nearAt.z) > 11) {
      this.nearAt = { x, z }
      const b = bounds()
      N.avoid = (gx, gz) => (gx > b.x0 - 0.5 && gx < b.x1 + 1.5 && gz > b.z0 - 0.5 && gz < b.z1 + 1.5) || Math.abs(gz - ROAD_Z) < 3.9
      N.area = { x0: x - R, z0: z - R, x1: x + R, z1: z + R }
      N.seed = 91 + Math.floor(x) * 7 + Math.floor(z) * 13
      N.rebuild()
      this.culled = false
    }
    if (!this.nearOn) {
      N.setVisible(true)
      this.nearOn = true
      this.culled = false
    }
  }
  rebuildGrass(count = this.grassCount) {
    if (this.grass) this.grass.dispose()
    this.grass = null
    this.culled = false
    if (count <= 0) return
    const b = bounds()
    this.grass = new GrassField(this.scene, this.splat, {
      count,
      area: { x0: -20, z0: -10, x1: 135, z1: 130 },
      heightFn: (x, z) => this.terrain.heightAt(x, z),
      avoid: (x, z) => (x > b.x0 - 0.5 && x < b.x1 + 1.5 && z > b.z0 - 0.5 && z < b.z1 + 1.5) || Math.abs(z - ROAD_Z) < 3.9,
    })
  }
}
