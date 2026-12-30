// Detailed weapon models. Guns point along +Z with the grip at the origin;
// melee weapons extend along +Y from the hand. Mods show on the model.
import * as THREE from 'three'
import { Builder } from './kit.js'
import { loft, blade } from './loft.js'
import { wornMat } from '../render/gunmats.js'

const cache = new Map()
export function weaponModel(id, mods = []) {
  const key = id + ':' + mods.join(',')
  if (cache.has(key)) return cache.get(key).clone()
  const b = small(new Builder())
  const fn = W[id] || W.none
  fn(b, mods)
  if (MELEE_AT[id]) meleeMods(b, mods, id, MELEE_AT[id])
  const g = b.build({ receive: false })
  g.traverse((o) => {
    if (!o.isMesh) return
    o.castShadow = true
    o.material = Array.isArray(o.material) ? o.material.map(wornMat) : wornMat(o.material)
  })
  g.userData.id = id
  cache.set(key, g)
  return g.clone()
}
export const holdStyle = (id, kind) => (kind === 'gun' ? (['pistol', 'revolver'].includes(id) ? 'pistol' : 'rifle') : id === 'fists' ? 'none' : 'melee')

// parts of a weapon are millimetres across: thin ones need no bevel, and
// rounded ones only a single step
function small(b) {
  const box = b.box.bind(b)
  b.box = (w, h, d, o = {}) => box(w, h, d, Math.min(w, h, d) < 0.0036 ? { ...o, r: 0, sharp: true } : o.r ? { seg: 1, ...o } : o)
  return b
}
const STEEL = { mat: 'steel', color: '#8e9296' }
const BRIGHT = { mat: 'steel', color: '#b4b8ba' }
const BLACK = { mat: 'gunmetal', color: '#26272a' } // blued or phosphated steel
const GUNMETAL = { mat: 'gunmetal', color: '#4a4c4f' }
const POLY = { mat: 'polymer', color: '#232325' }
const DARK = { mat: 'plain', color: '#0b0b0c', ao: 0 }
const WOOD = { mat: 'stockwood', color: '#8a5a34' }
const DWOOD = { mat: 'stockwood', color: '#5e3a22' }
const GRIP = { mat: 'polymer', color: '#1c1c1e' }
const TAPE = { mat: 'cloth', color: '#2a2a2a' }
const PIv = Math.PI
const Z = { rx: PIv / 2 } // a cylinder lying along the barrel

// a screw or pin head on both flanks
const pin = (b, x, y, z, r = 0.003, c = STEEL) => {
  b.cyl(r, r, x * 2, { ...c, y, z, rz: PIv / 2, seg: 10 })
  b.box(x * 2 + 0.0004, r * 0.3, r * 1.5, { ...DARK, y, z, rx: 0.6 })
}
// a bent-strip trigger guard and the trigger inside it
const guard = (b, pts, o, w = 0.0055) => {
  for (const x of [-w, 0, w]) b.tube(pts.map(([z, y]) => [x, y, z]), 0.0026, { ...o, seg: 5, tseg: 16 })
}
const trigger = (b, y, z, o = STEEL) => {
  for (const x of [-0.0025, 0, 0.0025]) b.tube([[x, y + 0.012, z - 0.004], [x, y + 0.002, z + 0.001], [x, y - 0.006, z], [x, y - 0.012, z + 0.005]], 0.0024, { ...o, seg: 6, tseg: 10 })
}
// a barrel: bored, crowned, seen into from the front
const barrel = (b, r0, r1, z0, z1, y, bore, o = BLACK) => {
  b.lathe([[r0, 0], [r1, z1 - z0 - 0.002], [r1 - 0.0015, z1 - z0], [bore, z1 - z0], [bore, z1 - z0 - 0.03], [0.0005, z1 - z0 - 0.03]], { ...o, y, z: z0, rx: PIv / 2, seg: 20 })
}
// a slotted rail along the top
const rail = (b, y, z0, z1, o = BLACK) => {
  b.box(0.016, 0.005, z1 - z0, { ...o, y: y - 0.0035, z: (z0 + z1) / 2 })
  for (let z = z0 + 0.004; z < z1 - 0.002; z += 0.01) b.box(0.0212, 0.0052, 0.0052, { ...o, y: y + 0.001, z })
}

function gunMods(b, mods, { barrelZ, barrelY = 0.06, railY = 0.1, railZ = 0.15, butt = null, top = 0.03 }) {
  // a longer barrel with a muzzle brake and its own front post
  if (mods.includes('longBarrel')) {
    b.cyl(0.012, 0.012, 0.15, { ...GUNMETAL, z: barrelZ + 0.075, y: barrelY, rx: Math.PI / 2, seg: 10 })
    b.cyl(0.017, 0.017, 0.035, { ...BLACK, z: barrelZ + 0.16, y: barrelY, rx: Math.PI / 2, seg: 10 })
    for (const dz of [0.15, 0.17]) b.box(0.036, 0.004, 0.006, { ...GUNMETAL, z: barrelZ + dz, y: barrelY })
    b.box(0.004, 0.014, 0.006, { ...BLACK, z: barrelZ + 0.13, y: barrelY + 0.018 })
  }
  // a red dot: a squat housing on a low mount, red glass at the front
  if (mods.includes('redDot') && !mods.includes('scope')) {
    b.box(0.022, 0.008, 0.05, { ...BLACK, y: railY + 0.004, z: railZ })
    b.box(0.03, 0.03, 0.04, { ...BLACK, y: railY + 0.025, z: railZ, r: 0.005 })
    b.box(0.022, 0.02, 0.002, { mat: 'glass', color: '#c84a3a', y: railY + 0.027, z: railZ + 0.021 })
    b.box(0.022, 0.02, 0.002, { mat: 'glass', color: '#5a6a78', y: railY + 0.027, z: railZ - 0.021 })
  }
  // a stock: a wire one clipped behind a short gun's grip; on a long gun a
  // cheek riser and a thick recoil pad
  if (mods.includes('stock')) {
    if (butt == null) {
      for (const y of [0.0, -0.065]) b.cyl(0.0055, 0.0055, 0.25, { ...STEEL, y, z: -0.15, rx: Math.PI / 2, seg: 6 })
      b.box(0.03, 0.1, 0.014, { ...GRIP, y: -0.032, z: -0.28 })
      b.box(0.01, 0.07, 0.01, { ...STEEL, y: -0.032, z: -0.03 })
    } else {
      b.box(0.03, 0.022, 0.15, { ...BLACK, y: top + 0.012, z: butt + 0.13, r: 0.004 })
      b.box(0.05, 0.15, 0.03, { ...GRIP, y: top - 0.06, z: butt - 0.01, r: 0.006 })
    }
  }
  // a flared magwell: quicker to find in a hurry
  if (mods.includes('magwell')) b.box(0.05, 0.022, 0.07, { ...GUNMETAL, y: -0.07, z: 0.08, rx: 0.15, r: 0.004 })
  if (mods.includes('suppressor')) {
    b.cyl(0.024, 0.024, 0.2, { ...BLACK, z: barrelZ + 0.1, y: barrelY, rx: Math.PI / 2, seg: 14 })
    for (let i = 0; i < 4; i++) b.cyl(0.025, 0.025, 0.006, { ...GUNMETAL, z: barrelZ + 0.03 + i * 0.045, y: barrelY, rx: Math.PI / 2, seg: 14 })
  }
  if (mods.includes('scope')) {
    const y = railY + 0.045
    b.lathe([[0.0165, 0], [0.0185, 0.002], [0.0185, 0.05], [0.0125, 0.075], [0.0125, 0.185], [0.0215, 0.225], [0.0225, 0.272], [0.021, 0.274], [0.0195, 0.268], [0.0005, 0.262]], { ...BLACK, y, z: railZ - 0.13, rx: Math.PI / 2, seg: 24 })
    b.cyl(0.0195, 0.0195, 0.001, { mat: 'gloss', color: '#28405a', y, z: railZ + 0.139, rx: Math.PI / 2, seg: 24 })
    b.cyl(0.0155, 0.0155, 0.001, { mat: 'gloss', color: '#141c24', y, z: railZ - 0.1305, rx: Math.PI / 2, seg: 24 })
    for (let i = 0; i < 20; i++) b.box(0.0016, 0.002, 0.012, { ...BLACK, x: Math.cos(i * 0.314) * 0.0186, y: y + Math.sin(i * 0.314) * 0.0186, z: railZ - 0.1, rz: i * 0.314 })
    for (const dz of [-0.035, 0.04]) {
      b.torus(0.0145, 0.004, { ...BLACK, y, z: railZ + dz, rs: 8, ts2: 22, sz: 1.6 })
      b.box(0.02, 0.028, 0.013, { ...BLACK, y: railY + 0.017, z: railZ + dz })
      for (const x of [-0.013, 0.013]) b.cyl(0.0022, 0.0022, 0.006, { ...STEEL, x, y, z: railZ + dz, seg: 8 })
    }
    b.lathe([[0.0125, 0], [0.0125, 0.004], [0.0105, 0.005], [0.0105, 0.014], [0.0095, 0.016], [0.0005, 0.016]], { ...BLACK, y: y + 0.011, z: railZ, seg: 20 })
    b.lathe([[0.0125, 0], [0.0125, 0.004], [0.0105, 0.005], [0.0105, 0.014], [0.0095, 0.016], [0.0005, 0.016]], { ...BLACK, x: -0.011, y, z: railZ, rz: Math.PI / 2, seg: 20 })
  }
  if (mods.includes('extmag')) b.box(0.028, 0.16, 0.05, { ...BLACK, y: -0.14, z: 0.1, rx: 0.15, r: 0.006 })
  if (mods.includes('reinforcedGun')) for (const dz of [0.05, 0.18]) b.box(0.05, 0.016, 0.02, { ...STEEL, y: barrelY - 0.02, z: dz })
}

// Where on a club or blade its mods go: the striking end (y), its
// radius, and the handle's top.
const MELEE_AT = {
  bat: { y: 0.6, r: 0.033, grip: 0.1 },
  nailbat: { y: 0.6, r: 0.033, grip: 0.1 },
  pipe: { y: 0.52, r: 0.019, grip: 0.09 },
  crowbar: { y: 0.36, r: 0.012, grip: 0.08 },
  pan: { y: 0.31, r: 0.12, grip: 0.08, flat: true },
  sledge: { y: 0.6, r: 0.02, grip: 0.12 },
  machete: { y: 0.3, r: 0.02, grip: 0.06, blade: true },
  axe: { y: 0.5, r: 0.017, grip: 0.08 },
  katana: { y: 0.4, r: 0.012, grip: 0.1, blade: true },
  spear: { y: 1.0, r: 0.014, grip: 0.12 },
}
function meleeMods(b, mods, id, A) {
  // spikes, unless the model drew its own
  if (mods.includes('spiked') && !['bat', 'nailbat', 'pan'].includes(id) && !A.blade)
    for (let i = 0; i < 8; i++) {
      const a = i * 2.3
      b.cyl(0.0025, 0.0025, 0.06, { ...STEEL, x: Math.cos(a) * A.r, y: A.y - 0.1 + (i % 4) * 0.045, z: Math.sin(a) * A.r, rz: Math.cos(a) * Math.PI / 2, rx: Math.sin(a) * Math.PI / 2 })
    }
  // barbed wire wound round the business end
  if (mods.includes('barbed')) {
    if (A.flat) for (let i = 0; i < 3; i++) b.torus(0.105 - i * 0.03, 0.0025, { ...STEEL, color: '#8a8a84', y: A.y, z: 0.012, rs: 4, ts2: 22 })
    else
      for (let i = 0; i < 7; i++) {
        b.torus(A.r + 0.006, 0.0022, { ...STEEL, color: '#8a8a84', y: A.y - 0.15 + i * 0.03, rx: Math.PI / 2 + (i % 2 ? 0.25 : -0.25), rs: 4, ts2: 12 })
        b.cyl(0.0018, 0.0018, 0.022, { ...STEEL, color: '#8a8a84', x: A.r + 0.008, y: A.y - 0.15 + i * 0.03, rz: Math.PI / 2 })
      }
  }
  // a steel collar weighting the head (a pan gets a riveted plate)
  if (mods.includes('heavyHead')) {
    if (A.flat) b.cyl(0.08, 0.08, 0.016, { ...GUNMETAL, color: '#4a4c50', y: A.y, z: -0.01, rx: Math.PI / 2, seg: 18 })
    else {
      b.cyl(A.r + 0.012, A.r + 0.012, 0.12, { ...GUNMETAL, color: '#4a4c50', y: A.y, seg: 12 })
      for (const dy of [-0.05, 0.05]) b.torus(A.r + 0.013, 0.004, { ...STEEL, y: A.y + dy, rx: Math.PI / 2, rs: 4, ts2: 14 })
    }
  }
  // a balanced grip: fresh tape, a lanyard loop at the end
  if (mods.includes('balanced')) {
    b.cyl(0.021, 0.021, A.grip, { mat: 'cloth', color: '#7a2a24', y: A.grip / 2 - 0.02, seg: 10 })
    b.torus(0.022, 0.003, { mat: 'cloth', color: '#2a2a2a', y: -0.06, rs: 4, ts2: 10 })
  }
  // reinforced: steel bands along the shaft
  if (mods.includes('reinforcedMelee') && !A.blade && !A.flat) for (const f of [0.35, 0.6]) b.cyl(A.r * 0.7 + 0.01, A.r * 0.7 + 0.01, 0.025, { ...STEEL, y: A.y * f, seg: 10 })
}

const W = {
  none() {},
  fists() {},
  bat(b, mods) {
b.push({ y: -0.1, rx: -PIv / 2 })
    const R = [[0.0005, 0.012], [0.003, 0.021], [0.008, 0.0245], [0.014, 0.0228], [0.024, 0.0165], [0.04, 0.0148], [0.16, 0.0146], [0.27, 0.0155], [0.4, 0.0195], [0.52, 0.026], [0.62, 0.0318], [0.7, 0.0335], [0.78, 0.033], [0.815, 0.0305], [0.829, 0.024], [0.832, 0.013], [0.8325, 0.002]]
    loft(b, R.map(([z, r]) => [z, 0, r, r, 2]), { mat: 'stockwood', color: mods.includes('spiked') ? '#a87c50' : '#c29058', seg: 26, k: 3 })
    b.pop()
    // grip tape wound in a spiral, a burnt-in maker's band
    for (let i = 0; i < 13; i++) b.lathe([[0.0152, 0], [0.0166, 0.0015], [0.0166, 0.0155], [0.0156, 0.017]], { ...TAPE, color: i % 3 ? '#2c2a2a' : '#343131', y: -0.074 + i * 0.0148, rz: 0.05, seg: 14 })
    b.torus(0.0158, 0.0022, { ...TAPE, color: '#8a2a22', y: 0.121, rx: PIv / 2, rs: 6, ts2: 20 })
    for (const y of [0.42, 0.5]) b.lathe([[0.0262 + (y - 0.42) * 0.062, 0], [0.0268 + (y - 0.42) * 0.062, 0.006]], { mat: 'plain', color: '#4a2c18', y, seg: 26 })
    if (mods.includes('spiked')) for (let i = 0; i < 8; i++) nail(b, i * 2.3, 0.5 + (i % 4) * 0.055, 0.03)
  },
  // a cast-iron skillet: the pan's face square on
  pan(b, mods) {
    const IRON = { mat: 'castiron', color: '#2e2d2e' }
    // one casting: a ribbed handle with a hanging eye, flaring into the pan
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.066, 0, 0.012, 0.004, 3], [-0.055, 0, 0.0155, 0.0055, 3], [-0.03, 0, 0.0135, 0.0065, 3], [0.05, 0, 0.0115, 0.006, 3], [0.12, 0.001, 0.013, 0.006, 3], [0.16, 0.003, 0.02, 0.006, 3], [0.18, 0.004, 0.034, 0.006, 3]], { ...IRON, seg: 16 })
    b.pop()
    b.cyl(0.0052, 0.0052, 0.0125, { ...DARK, y: -0.052, rx: PIv / 2, seg: 12 })
    b.lathe([[0.001, 0], [0.094, 0], [0.1, 0.003], [0.119, 0.038], [0.121, 0.043], [0.1195, 0.045], [0.1165, 0.043], [0.097, 0.008], [0.092, 0.0055], [0.001, 0.0055]], { ...IRON, y: 0.285, z: -0.012, rx: PIv / 2, seg: 40 })
    // seasoned black in the middle, a pouring lip each side
    b.cyl(0.09, 0.09, 0.0008, { mat: 'gloss', color: '#161515', y: 0.285, z: -0.006, rx: PIv / 2, seg: 34 })
    for (const s of [-1, 1]) b.sphere(0.014, { ...IRON, x: s * 0.117, y: 0.285, z: 0.028, sx: 0.5, sz: 0.6 })
    if (mods.includes('spiked')) for (let i = 0; i < 6; i++) b.cone(0.004, 0.04, { ...STEEL, x: Math.cos(i * 1.05) * 0.09, y: 0.285 + Math.sin(i * 1.05) * 0.09, z: -0.03, rx: -PIv / 2, seg: 8 })
  },
  nailbat(b, mods) {
    W.bat(b, mods)
    for (let i = 0; i < 15; i++) nail(b, i * 2.4, 0.42 + (i % 8) * 0.036, 0.024 + (i % 8) * 0.0012)
    // split and bound with wire where it cracked
    for (let i = 0; i < 6; i++) b.torus(0.0245 + i * 0.0004, 0.0013, { ...STEEL, color: '#6e6a62', y: 0.375 + i * 0.0042, rx: PIv / 2 + (i % 2 ? 0.05 : -0.05), rs: 5, ts2: 20 })
  },
  pipe(b, mods) {
    const P = { mat: 'gunmetal', color: '#7a7a76' }
    b.lathe([[0.0125, 0], [0.0165, 0], [0.0165, 0.66], [0.0125, 0.66]], { ...P, y: -0.1, seg: 20 })
    // threads at the foot, an elbow and a coupling at the head
    for (let i = 0; i < 6; i++) b.torus(0.0165, 0.0009, { ...BRIGHT, y: -0.097 + i * 0.0034, rx: PIv / 2, rs: 4, ts2: 18 })
    b.lathe([[0.0165, 0], [0.0235, 0.001], [0.0245, 0.005], [0.0225, 0.009], [0.0225, 0.043], [0.0245, 0.047], [0.0235, 0.052], [0.0165, 0.053]], { ...P, color: '#66655f', y: 0.4, seg: 20 })
    b.lathe([[0.0165, 0], [0.024, 0.001], [0.0255, 0.004], [0.0255, 0.012], [0.0225, 0.015]], { ...P, color: '#66655f', y: 0.53, seg: 20 })
    b.tube([[0, 0.535, 0], [0, 0.565, 0], [0, 0.588, -0.008], [0, 0.598, -0.03], [0, 0.6, -0.05]], 0.0215, { ...P, color: '#66655f', seg: 18, tseg: 16 })
    b.lathe([[0.012, 0.0], [0.024, 0], [0.0255, 0.004], [0.0255, 0.012], [0.0225, 0.015]], { ...P, color: '#66655f', y: 0.6, z: -0.058, rx: PIv / 2, seg: 20 })
    b.cyl(0.0165, 0.0165, 0.002, { ...DARK, y: 0.6, z: -0.0565, rx: PIv / 2, seg: 18 })
    for (let i = 0; i < 10; i++) b.lathe([[0.017, 0], [0.0184, 0.0015], [0.0184, 0.0155], [0.0174, 0.017]], { ...TAPE, color: i % 3 ? '#3a3226' : '#443a2c', y: -0.06 + i * 0.0148, rz: 0.05, seg: 18 })
  },
  crowbar(b) {
    const P = { mat: 'paint', color: '#9a2c22' }
    // hexagonal bar, swan neck, and a claw split in two
    b.tube([[0, -0.1, 0], [0, 0.1, 0], [0, 0.36, 0], [0, 0.42, 0.003], [0, 0.462, 0.02], [0, 0.476, 0.05], [0, 0.462, 0.08]], 0.0112, { ...P, seg: 6, tseg: 44 })
    for (const s of [-1, 1]) loft(b, [[0, 0, 0.0062, 0.0105, 3], [0.02, -0.007, 0.0072, 0.008, 3], [0.042, -0.018, 0.0068, 0.0042, 3], [0.058, -0.03, 0.0048, 0.0012, 3]], { ...(s ? BRIGHT : P), color: '#8f8a86', x: s * 0.0072, y: 0.466, z: 0.074, rx: 0.5, ry: s * 0.09, seg: 12 })
    b.push({ y: -0.1, rx: PIv / 2 })
    loft(b, [[-0.004, 0, 0.011, 0.0105, 3], [0.02, 0.001, 0.0135, 0.0075, 3], [0.045, 0.004, 0.0165, 0.0018, 3]], { ...BRIGHT, color: '#8f8a86', seg: 14 })
    b.pop()
  },
  machete(b, mods) {
    // riveted scales either side of the tang, shaped to the fingers
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.066, 0.004, 0.0105, 0.012, 3], [-0.058, 0.004, 0.0135, 0.018, 3], [-0.045, 0.001, 0.0135, 0.0165, 3], [-0.02, 0, 0.0125, 0.0145, 3], [0.01, 0, 0.0135, 0.0165, 3], [0.045, 0, 0.0125, 0.0155, 3], [0.062, 0.001, 0.011, 0.0165, 3]], { ...DWOOD, color: '#4e3420', seg: 18 })
    b.pop()
    b.box(0.0035, 0.13, 0.031, { ...BRIGHT, y: 0.0, z: -0.001 })
    for (const y of [-0.04, 0.0, 0.04]) b.cyl(0.0036, 0.0036, 0.0285, { mat: 'steel', color: '#b08a4a', y, rz: PIv / 2, seg: 12 })
    blade(b, [[0.06, 0.015, -0.015, 0.0018], [0.09, 0.015, -0.017, 0.0018], [0.2, 0.0155, -0.023, 0.0017], [0.32, 0.016, -0.031, 0.0016], [0.42, 0.014, -0.036, 0.0015], [0.47, 0.008, -0.034, 0.0014], [0.5, -0.004, -0.028, 0.0012], [0.518, -0.018, -0.02, 0.0006]], { color: '#c2c6c8', grind: 0.7, flat: { mat: 'gunmetal', color: '#54524e' } })
  },
  axe(b, mods) {
    // a hickory haft: oval, swelling at the foot, curving to the head
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.13, 0.012, 0.0135, 0.022, 2.4], [-0.115, 0.009, 0.0145, 0.0235, 2.4], [-0.07, 0.002, 0.013, 0.0175, 2.4], [0.0, 0, 0.0125, 0.0165, 2.4], [0.2, 0.003, 0.0125, 0.0165, 2.4], [0.45, 0.001, 0.0115, 0.0175, 2.4], [0.62, 0, 0.0105, 0.021, 2.6], [0.675, 0, 0.0098, 0.0205, 2.6]], { mat: 'stockwood', color: '#c08a4e', seg: 20, tint: (c, z) => z > 0.4 && c.multiplyScalar(1 - Math.min(1, (z - 0.4) / 0.25) * 0.25) })
    b.pop()
    // the head, forged: poll, eye, a cheek drawn down to a curved bit
    const y = 0.635
    const H = { mat: 'gunmetal', color: '#3a3533', seg: 24, k: 5 }
    b.push({ y, ry: PIv })
    loft(b, [[-0.05, 0, 0.0145, 0.026, 6], [-0.046, 0, 0.0158, 0.0275, 6], [-0.03, 0, 0.0165, 0.028, 6], [-0.018, 0, 0.0185, 0.029, 5], [0.012, 0, 0.019, 0.0295, 5], [0.032, -0.001, 0.0145, 0.032, 5], [0.06, -0.004, 0.0098, 0.042, 5], [0.088, -0.009, 0.0062, 0.0575, 5]], { ...H, tint: (c, z) => c.lerp(new THREE.Color('#8e2a20'), z < 0.075 && z > -0.044 ? 0.75 : 0) })
    loft(b, [[0.0875, -0.009, 0.0062, 0.0573, 5], [0.106, -0.012, 0.0038, 0.066, 5], [0.121, -0.014, 0.0004, 0.07, 4]], { ...BRIGHT, color: '#c4c8ca', seg: 24, k: 3 })
    b.pop()
    // the wedge driven into the eye
    b.box(0.0025, 0.004, 0.034, { ...DWOOD, y: 0.677 })
    b.box(0.0165, 0.003, 0.003, { ...STEEL, y: 0.677 })
  },
  sledge(b, mods) {
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.12, 0, 0.0165, 0.02, 2.4], [-0.1, 0, 0.0175, 0.0215, 2.4], [-0.04, 0, 0.0155, 0.018, 2.4], [0.3, 0, 0.015, 0.018, 2.4], [0.7, 0, 0.0155, 0.0195, 2.4], [0.83, 0, 0.014, 0.018, 2.4]], { mat: 'stockwood', color: '#b8854c', seg: 20 })
    b.pop()
    // eight-sided head with mushroomed, polished faces
    const I = { mat: 'gunmetal', color: '#403f40' }
    b.lathe([[0.001, 0], [0.032, 0], [0.036, 0.004], [0.036, 0.018], [0.033, 0.03], [0.041, 0.045], [0.0425, 0.06], [0.0425, 0.13], [0.041, 0.145], [0.033, 0.16], [0.036, 0.172], [0.036, 0.186], [0.032, 0.19], [0.001, 0.19]], { ...I, y: 0.78, z: -0.095, rx: PIv / 2, seg: 8, ry: 0 })
    for (const z of [-0.0955, 0.0955]) b.cyl(0.031, 0.031, 0.001, { ...BRIGHT, color: '#9a9c9c', y: 0.78, z, rx: PIv / 2, seg: 24 })
    b.box(0.022, 0.003, 0.004, { ...STEEL, y: 0.831 })
    for (let i = 0; i < 9; i++) b.lathe([[0.0172, 0], [0.0194, 0.0015], [0.0194, 0.0105], [0.0174, 0.012]], { ...TAPE, y: 0.63 + i * 0.0104, rz: 0.04, seg: 18, sz: 1.12 })
  },
  katana(b, mods) {
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.095, 0, 0.0115, 0.0165, 2.6], [-0.05, 0, 0.0118, 0.0158, 2.6], [0.03, 0, 0.0112, 0.0148, 2.6], [0.112, 0, 0.0122, 0.0162, 2.6]], { mat: 'cloth', color: '#d6cdb4', seg: 18 })
    // the cord wrap crossing over the pale ray skin
    b.pop()
    for (let i = 0; i < 12; i++) for (const s of [-1, 1]) {
      const y = -0.082 + i * 0.0165
      b.beam([s * 0.0122, y, -0.0125], [s * 0.0122, y + 0.0165, 0.0125], 0.003, 0.0068, { mat: 'cloth', color: '#1e2230' })
      b.beam([s * 0.013, y + 0.0165, -0.0125], [s * 0.013, y, 0.0125], 0.003, 0.0068, { mat: 'cloth', color: '#262b3c' })
    }
    for (const z of [-0.0145, 0.0145]) b.box(0.021, 0.2, 0.006, { mat: 'cloth', color: '#1e2230', y: 0.01, z, r: 0.002 })
    b.lathe([[0.001, 0], [0.012, 0.001], [0.014, 0.006], [0.0135, 0.014]], { mat: 'gunmetal', color: '#6a5a34', y: -0.108, sz: 1.3, seg: 20 })
    b.lathe([[0.001, 0], [0.034, 0], [0.037, 0.0015], [0.037, 0.0045], [0.034, 0.006], [0.001, 0.006]], { mat: 'gunmetal', color: '#4a4236', y: 0.114, sz: 1.08, seg: 32 })
    b.box(0.009, 0.026, 0.03, { mat: 'steel', color: '#c09a4e', y: 0.132, z: 0.0, r: 0.003 })
    const R = []
    for (let i = 0; i <= 18; i++) {
      const t = i / 18
      const c = 0.034 * t * t
      R.push([0.122 + t * 0.6, 0.0125 - t * 0.0035 + c, -0.0145 + t * 0.003 + c, 0.0034 - t * 0.0009])
    }
    R.push([0.738, 0.043, 0.027, 0.0018], [0.752, 0.0455, 0.0445, 0.0004])
    blade(b, R, { color: '#e2e6e8', grind: 0.55, flat: { mat: 'steel', color: '#aab0b4' } })
  },
  spear(b) {
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.3, 0, 0.0135, 0.0135, 2], [-0.1, 0.001, 0.0145, 0.014, 2.1], [0.3, -0.002, 0.014, 0.0145, 2], [0.7, 0.002, 0.0145, 0.014, 2.1], [1.2, 0, 0.0125, 0.0125, 2]], { mat: 'stockwood', color: '#9c7044', seg: 16, tint: (c, z, y, x) => c.multiplyScalar(0.92 + 0.12 * Math.sin(z * 31 + x * 200)) })
    b.pop()
    for (const y of [0.24, 0.56]) for (let i = 0; i < 8; i++) b.lathe([[0.0148, 0], [0.0164, 0.0015], [0.0164, 0.0115], [0.015, 0.013]], { ...TAPE, color: '#4a3826', y: y + i * 0.0125, rz: 0.05, seg: 16 })
    // a leaf-spring blade bound on with cord
    for (let i = 0; i < 14; i++) b.torus(0.0145, 0.0021, { mat: 'cloth', color: i % 4 ? '#a08a5e' : '#8a744a', y: 1.115 + i * 0.0041, rx: PIv / 2 + (i % 2 ? 0.05 : -0.05), rs: 6, ts2: 18 })
    const M = [[1.15, 0.0, 0.009], [1.2, 0.0, 0.012], [1.215, 0.0, 0.026], [1.25, 0.0, 0.03], [1.32, 0.0, 0.022], [1.4, 0.0, 0.009], [1.43, 0.0, 0.0008]]
    blade(b, M.map(([y, , w]) => [y, 0, -w, 0.0032]), { color: '#c0c4c6', grind: 0.45, flat: { mat: 'gunmetal', color: '#5c5a56' } })
    b.push({ ry: PIv })
    blade(b, M.map(([y, , w]) => [y, 0, -w, 0.0032]), { color: '#c0c4c6', grind: 0.45, flat: { mat: 'gunmetal', color: '#5c5a56' } })
    b.pop()
  },
  // Guns. The barrel points along +z, the right-hand side is -x.
  pistol(b, mods) {
    // the frame: a raked grip with a swell for the palm, and a dust cover
    b.push({ z: -0.014, y: 0.004, rx: PIv / 2 + 0.13 })
    loft(b, [[-0.004, 0, 0.0135, 0.0235, 4], [0.02, 0.001, 0.0142, 0.0228, 3.6], [0.05, 0.0005, 0.0152, 0.0238, 3.4], [0.08, 0, 0.0148, 0.0245, 3.4], [0.098, 0, 0.0142, 0.0255, 3.8]], { ...POLY, seg: 24 })
    // stippled panels and finger grooves
    for (const s of [-1, 1]) for (let i = 0; i < 9; i++) for (let j = 0; j < 4; j++) b.box(0.0012, 0.0044, 0.0044, { ...GRIP, x: s * 0.0151, y: -0.011 + j * 0.0068, z: 0.024 + i * 0.0068, rx: 0.78 })
    loft(b, [[0.098, 0, 0.0152, 0.0275, 5], [0.108, -0.001, 0.0156, 0.0285, 5], [0.111, -0.001, 0.014, 0.027, 5]], { ...GRIP, color: '#151516', seg: 20, k: 2 })
    b.pop()
    b.profile([[-0.036, 0.0], [0.02, -0.004], [0.066, -0.002], [0.142, 0.002], [0.142, 0.017], [-0.04, 0.017]], 0.0262, { ...POLY, bevel: 0.003, bevelSeg: 2 })
    for (let i = 0; i < 3; i++) b.box(0.0272, 0.0035, 0.004, { ...DARK, y: 0.0035, z: 0.1 + i * 0.012 })
    guard(b, [[0.006, -0.024], [0.02, -0.029], [0.046, -0.029], [0.057, -0.021], [0.06, -0.004]], POLY)
    trigger(b, -0.012, 0.03, POLY)
    // the slide: chamfered top, cut serrations, the barrel's hood in its port
    b.profile([[-0.036, 0.0165], [0.153, 0.0165], [0.158, 0.021], [0.158, 0.043], [0.15, 0.0515], [-0.03, 0.0515], [-0.036, 0.046]], 0.0268, { ...BLACK, color: '#303134', bevel: 0.0038, bevelSeg: 3 })
    for (const z0 of [-0.031, 0.118]) for (let i = 0; i < (z0 < 0 ? 7 : 5); i++) b.box(0.0276, 0.021, 0.0016, { ...DARK, y: 0.0335, z: z0 + i * 0.0042, rx: -0.16 })
    b.box(0.0178, 0.0125, 0.03, { ...BRIGHT, color: '#8f9294', x: -0.0052, y: 0.0453, z: 0.052, r: 0.002 })
    b.box(0.0014, 0.002, 0.03, { ...DARK, x: -0.0133, y: 0.0388, z: 0.052 })
    b.box(0.003, 0.004, 0.013, { ...STEEL, x: -0.0132, y: 0.041, z: 0.0275 })
    b.box(0.004, 0.0045, 0.026, { ...BLACK, x: 0.0142, y: 0.0135, z: 0.024, r: 0.0015 })
    pin(b, 0.0138, 0.004, 0.042, 0.002)
    pin(b, 0.0138, 0.004, 0.012, 0.002)
    b.lathe([[0.0046, 0], [0.0078, 0], [0.0078, 0.004], [0.0046, 0.004]], { ...STEEL, y: 0.034, z: 0.1575, rx: PIv / 2, seg: 18 })
    b.cyl(0.0046, 0.0046, 0.001, { ...DARK, y: 0.034, z: 0.1595, rx: PIv / 2, seg: 14 })
    b.cyl(0.0034, 0.0034, 0.002, { ...STEEL, y: 0.0225, z: 0.1585, rx: PIv / 2, seg: 10 })
    sights(b, 0.052, -0.024, 0.147)
    gunMods(b, mods, { barrelZ: 0.16, barrelY: 0.034, railY: 0.052, railZ: 0.06 })
  },
  revolver(b, mods) {
    const S = { mat: 'steel', color: '#84878a' }
    const S2 = { mat: 'gunmetal', color: '#74767a' }
    // walnut scales on a steel frame, flaring at the butt
    b.push({ z: -0.02, y: 0.012, rx: PIv / 2 + 0.3 })
    loft(b, [[0.004, 0.002, 0.011, 0.0145, 3], [0.022, 0.002, 0.0145, 0.0175, 2.8], [0.05, 0.0, 0.0165, 0.0205, 2.7], [0.08, -0.003, 0.016, 0.0235, 2.7], [0.105, -0.006, 0.0165, 0.0275, 3], [0.113, -0.007, 0.0135, 0.0245, 3]], { ...WOOD, color: '#7a4526', seg: 24 })
    b.pop()
    b.cyl(0.0042, 0.0042, 0.0335, { mat: 'steel', color: '#b89a5a', y: -0.042, z: -0.037, rz: PIv / 2, seg: 14 })
    b.profile([[-0.034, 0.014], [-0.022, 0.0], [0.006, -0.004], [0.066, 0.0], [0.07, 0.006], [0.07, 0.0585], [0.062, 0.062], [0.004, 0.062], [-0.012, 0.054], [-0.03, 0.036]], 0.0215, { ...S, bevel: 0.003, bevelSeg: 2, holes: [[[0.0095, 0.006], [0.0605, 0.006], [0.0605, 0.0545], [0.0095, 0.0545]]] })
    b.cyl(0.0022, 0.0022, 0.054, { ...DARK, y: 0.0305, z: 0.035, ...Z })
    // the cylinder, fluted, with its chambers and brass showing
    b.push({ y: 0.0305, z: 0.035 })
    b.lathe([[0.001, -0.0235], [0.0215, -0.0235], [0.0228, -0.0222], [0.0228, 0.0222], [0.0205, 0.0245], [0.001, 0.0245]], { ...S2, rx: PIv / 2, seg: 36 })
    for (let i = 0; i < 6; i++) {
      const a = (i / 6) * PIv * 2 + 0.26
      b.capsule(0.0048, 0.024, { ...DARK, color: '#2a2b2d', x: Math.cos(a) * 0.0248, y: Math.sin(a) * 0.0248, z: 0.012, rx: PIv / 2, seg: 10 })
      const c = a + PIv / 6
      b.cyl(0.0052, 0.0052, 0.0008, { ...DARK, x: Math.cos(c) * 0.0148, y: Math.sin(c) * 0.0148, z: 0.0246, ...Z, seg: 14 })
      b.cyl(0.0064, 0.0064, 0.0012, { mat: 'steel', color: '#c09a4a', x: Math.cos(c) * 0.0148, y: Math.sin(c) * 0.0148, z: -0.0241, ...Z, seg: 14 })
    }
    b.pop()
    guard(b, [[-0.002, -0.004], [0.004, -0.024], [0.018, -0.034], [0.036, -0.033], [0.05, -0.02], [0.053, -0.002]], S)
    trigger(b, -0.012, 0.028, S)
    // the hammer, spurred for the thumb
    b.profile([[-0.03, 0.03], [-0.016, 0.028], [-0.012, 0.05], [-0.018, 0.064], [-0.034, 0.07], [-0.043, 0.066], [-0.031, 0.059], [-0.027, 0.046]], 0.0085, { ...S2, bevel: 0.0012 })
    // full underlug and ventilated rib
    barrel(b, 0.0112, 0.0108, 0.068, 0.23, 0.0445, 0.0055, S)
    b.box(0.0125, 0.016, 0.105, { ...S, y: 0.031, z: 0.121, r: 0.005 })
    b.cyl(0.0032, 0.0032, 0.11, { ...S2, y: 0.03, z: 0.124, ...Z, seg: 10 })
    b.box(0.0085, 0.0055, 0.158, { ...S, y: 0.0578, z: 0.147, r: 0.001 })
    for (let i = 0; i < 4; i++) b.box(0.0092, 0.0032, 0.016, { ...DARK, y: 0.0555, z: 0.094 + i * 0.031 })
    b.profile([[0.196, 0.06], [0.226, 0.06], [0.224, 0.0725], [0.216, 0.0725]], 0.0036, { ...S2 })
    b.box(0.0038, 0.007, 0.0015, { mat: 'plain', color: '#d0482a', y: 0.0685, z: 0.2115, rx: 0.35 })
    for (const s of [-1, 1]) b.box(0.0048, 0.0085, 0.006, { ...S2, x: s * 0.0046, y: 0.066, z: -0.002 })
    for (const [y, z] of [[0.008, 0.0], [0.034, -0.014], [0.008, 0.064]]) pin(b, 0.0112, y, z, 0.0026)
    gunMods(b, mods, { barrelZ: 0.23, barrelY: 0.044, railY: 0.064, railZ: 0.09 })
  },
  smg(b, mods) {
    // a pressed-steel receiver: rounded shell, ribs, cocking tube above
    loft(b, [[-0.05, 0.036, 0.0165, 0.024, 3.4], [-0.046, 0.036, 0.019, 0.0265, 3.4], [0.18, 0.036, 0.019, 0.0265, 3.4], [0.2, 0.037, 0.0165, 0.024, 3]], { ...BLACK, seg: 28, k: 2 })
    for (const s of [-1, 1]) for (const y of [0.026, 0.046]) b.capsule(0.0022, 0.1, { ...BLACK, x: s * 0.0188, y, z: 0.03, ...Z, seg: 8 })
    b.cyl(0.0105, 0.0105, 0.15, { ...BLACK, y: 0.066, z: 0.2, ...Z, seg: 18 })
    b.sphere(0.0105, { ...BLACK, y: 0.066, z: 0.275 })
    b.tube([[0.008, 0.069, 0.245], [0.022, 0.072, 0.247], [0.032, 0.072, 0.252]], 0.0042, { ...GUNMETAL, seg: 8 })
    b.box(0.0012, 0.017, 0.048, { ...DARK, x: -0.0188, y: 0.042, z: 0.105 })
    b.box(0.0015, 0.013, 0.042, { ...BRIGHT, color: '#85888a', x: -0.0186, y: 0.042, z: 0.103 })
    b.profile([[-0.044, 0.014], [0.146, 0.014], [0.146, -0.006], [0.09, -0.01], [0.0, -0.008], [-0.04, -0.002]], 0.0285, { ...POLY, bevel: 0.004, bevelSeg: 2 })
    b.push({ z: -0.012, y: 0.0, rx: PIv / 2 + 0.24 })
    loft(b, [[-0.004, 0.0, 0.0135, 0.021, 3.4], [0.03, 0.0005, 0.0145, 0.0205, 3], [0.07, 0, 0.0152, 0.0215, 3], [0.1, -0.001, 0.0148, 0.024, 3.4], [0.104, -0.001, 0.013, 0.022, 3.4]], { ...GRIP, seg: 22 })
    b.pop()
    guard(b, [[0.004, -0.024], [0.018, -0.034], [0.05, -0.034], [0.066, -0.024], [0.074, -0.008]], POLY)
    trigger(b, -0.01, 0.034, STEEL)
    b.cyl(0.0046, 0.0046, 0.031, { ...GUNMETAL, y: 0.004, z: -0.008, rz: PIv / 2, seg: 12 })
    for (const [i, c] of ['#d8d4c8', '#c83a2a', '#c83a2a'].entries()) b.box(0.0292, 0.0022, 0.0022, { mat: 'plain', color: c, y: 0.0075 - i * 0.005, z: 0.004 })
    // the curved magazine, ribbed
    b.push({ y: -0.004, z: 0.118, rx: PIv / 2 })
    loft(b, [[0, 0, 0.0118, 0.0185, 6], [0.03, 0, 0.0115, 0.0175, 6], [0.08, 0.004, 0.0115, 0.0175, 6], [0.13, 0.014, 0.0115, 0.0175, 6], [0.158, 0.022, 0.0115, 0.0175, 6], [0.164, 0.024, 0.0135, 0.0195, 6], [0.17, 0.026, 0.0135, 0.0195, 6]], { ...BLACK, color: '#2c2d30', seg: 24 })
    b.pop()
    for (const s of [-1, 1]) b.tube([[s * 0.0116, -0.03, 0.118], [s * 0.0116, -0.08, 0.122], [s * 0.0116, -0.13, 0.132], [s * 0.0116, -0.155, 0.138]], 0.0018, { ...BLACK, seg: 6 })
    b.box(0.031, 0.024, 0.046, { ...POLY, y: -0.004, z: 0.118, r: 0.004 })
    // a slim handguard with grooves, then the barrel
    loft(b, [[0.196, 0.03, 0.019, 0.0265, 3], [0.206, 0.029, 0.0215, 0.028, 3], [0.29, 0.03, 0.021, 0.026, 3], [0.304, 0.033, 0.0175, 0.021, 3]], { ...POLY, seg: 26 })
    for (let i = 0; i < 6; i++) for (const s of [-1, 1]) b.box(0.0016, 0.026, 0.004, { ...DARK, x: s * 0.0213, y: 0.026, z: 0.216 + i * 0.0135 })
    barrel(b, 0.0085, 0.008, 0.29, 0.332, 0.04, 0.0046)
    for (let i = 0; i < 3; i++) b.box(0.0186, 0.0022, 0.005, { ...BLACK, y: 0.04, z: 0.318, rz: (i * PIv) / 3 })
    // hooded front post, drum rear sight
    b.torus(0.0125, 0.0022, { ...BLACK, y: 0.0835, z: 0.272, rs: 8, ts2: 26 })
    b.box(0.0024, 0.016, 0.003, { ...BLACK, y: 0.0775, z: 0.272 })
    b.box(0.012, 0.016, 0.012, { ...BLACK, y: 0.071, z: 0.272, r: 0.002 })
    b.box(0.018, 0.009, 0.026, { ...BLACK, y: 0.065, z: -0.022, r: 0.002 })
    for (const s of [-1, 1]) b.box(0.0045, 0.013, 0.008, { ...BLACK, x: s * 0.0055, y: 0.0775, z: -0.024, r: 0.001 })
    // the sliding stock
    for (const s of [-1, 1]) b.beam([s * 0.0175, 0.032, 0.04], [s * 0.0175, 0.032, -0.235], 0.0035, 0.012, { ...GUNMETAL })
    b.push({ y: 0.036, z: -0.052 })
    b.box(0.034, 0.05, 0.01, { ...POLY, r: 0.004 })
    b.pop()
    b.push({ y: 0.044, z: -0.242, rx: PIv / 2 })
    loft(b, [[-0.024, 0, 0.0165, 0.008, 3], [0, 0, 0.0185, 0.0105, 3.4], [0.07, 0.003, 0.0165, 0.0105, 3.4], [0.098, 0.006, 0.0125, 0.008, 3]], { ...GRIP, seg: 20 })
    b.pop()
    gunMods(b, mods, { barrelZ: 0.33, barrelY: 0.04, railY: 0.07, railZ: 0.1 })
  },
  shotgun(b, mods) {
    // walnut: a slim wrist swelling to the comb and butt
    loft(b, [[0.012, 0.018, 0.017, 0.028, 3.4], [-0.012, 0.012, 0.0185, 0.0255, 2.8], [-0.04, -0.002, 0.0175, 0.0225, 2.4], [-0.075, -0.014, 0.0178, 0.0235, 2.4], [-0.12, -0.018, 0.02, 0.031, 2.5], [-0.2, -0.026, 0.0215, 0.043, 2.6], [-0.32, -0.038, 0.0215, 0.055, 2.8], [-0.432, -0.048, 0.021, 0.063, 3]], { ...WOOD, seg: 26, k: 5, tint: (c, z, y, x) => c.multiplyScalar(0.9 + 0.12 * Math.sin(y * 260 + z * 22 + Math.sin(z * 14) * 2)) })
    loft(b, [[-0.432, -0.048, 0.021, 0.063, 3], [-0.436, -0.0485, 0.0205, 0.0625, 3]], { mat: 'plain', color: '#e0d8c4', seg: 26, k: 1 })
    loft(b, [[-0.436, -0.0485, 0.0208, 0.063, 3], [-0.452, -0.05, 0.0205, 0.0625, 3], [-0.458, -0.051, 0.0175, 0.059, 3]], { mat: 'rubber', color: '#1b1a1a', seg: 26, k: 2 })
    // chequering on the wrist
    for (const s of [-1, 1]) for (let i = 0; i < 8; i++) for (const r of [0.6, -0.6]) b.box(0.0008, 0.03, 0.0009, { ...DWOOD, color: '#3e2414', x: s * 0.0182, y: -0.0085 - i * 0.0014, z: -0.034 - i * 0.0062, rx: r })
    // the receiver, round-topped, engraved line, port on the right
    b.profile([[-0.012, -0.012], [0.166, -0.012], [0.172, -0.004], [0.172, 0.058], [0.16, 0.0645], [0.03, 0.0645], [0.0, 0.056], [-0.014, 0.04]], 0.0385, { ...BLACK, color: '#313235', bevel: 0.0055, bevelSeg: 4 })
    b.box(0.0014, 0.0215, 0.068, { ...DARK, x: -0.0191, y: 0.039, z: 0.098, r: 0.0005 })
    b.box(0.002, 0.0165, 0.062, { ...BRIGHT, color: '#8b8d8f', x: -0.0186, y: 0.0375, z: 0.095 })
    b.box(0.022, 0.0012, 0.075, { ...DARK, y: -0.0122, z: 0.108 })
    b.box(0.018, 0.002, 0.07, { ...STEEL, y: -0.0122, z: 0.106 })
    for (const s of [-1, 1]) for (const y of [0.0, 0.052]) b.box(0.0005, 0.0009, 0.14, { mat: 'steel', color: '#6a6d70', x: s * 0.0193, y, z: 0.08 })
    pin(b, 0.0196, 0.004, 0.03, 0.0032)
    pin(b, 0.0196, 0.004, 0.076, 0.0032)
    guard(b, [[0.012, -0.013], [0.02, -0.036], [0.036, -0.046], [0.06, -0.044], [0.078, -0.03], [0.086, -0.012]], BLACK)
    trigger(b, -0.024, 0.05, STEEL)
    b.cyl(0.0036, 0.0036, 0.022, { ...STEEL, y: -0.018, z: 0.0885, rz: PIv / 2, seg: 10 })
    // the shell carrier's spares on the left flank
    b.box(0.008, 0.022, 0.082, { ...POLY, x: 0.0225, y: 0.028, z: 0.082, r: 0.002 })
    for (let i = 0; i < 4; i++) {
      b.cyl(0.0095, 0.0095, 0.05, { mat: 'plastic', color: '#a32a20', x: 0.031, y: 0.035, z: 0.052 + i * 0.0205, seg: 16 })
      b.cyl(0.0098, 0.0098, 0.014, { mat: 'steel', color: '#c49c4c', x: 0.031, y: 0.004, z: 0.052 + i * 0.0205, seg: 16 })
    }
    barrel(b, 0.0142, 0.0118, 0.168, 0.712, 0.046, 0.0092)
    b.lathe([[0.0125, 0], [0.0125, 0.4], [0.0145, 0.402], [0.0145, 0.42], [0.011, 0.427], [0.001, 0.428]], { ...BLACK, y: 0.0135, z: 0.17, rx: PIv / 2, seg: 20 })
    b.box(0.0115, 0.028, 0.012, { ...BLACK, y: 0.031, z: 0.574, r: 0.003 })
    b.box(0.007, 0.0032, 0.53, { ...BLACK, y: 0.0612, z: 0.44 })
    for (let i = 0; i < 26; i++) b.box(0.0045, 0.0045, 0.006, { ...BLACK, y: 0.0585, z: 0.185 + i * 0.02 })
    b.sphere(0.0032, { mat: 'steel', color: '#d8b868', y: 0.0655, z: 0.7 })
    // the pump: a ribbed walnut sleeve
    const P = [[0, 0.0135, 0.018, 0.018, 2.2]]
    for (let i = 0; i <= 26; i++) {
      const t = i / 26
      const r = 0.0205 + 0.0045 * Math.sin(t * PIv) ** 0.4 + (i % 2 && i > 3 && i < 23 ? -0.0014 : 0.0008)
      P.push([0.001 + t * 0.158, 0.0135, r, r, 2.2])
    }
    P.push([0.16, 0.0135, 0.018, 0.018, 2.2])
    loft(b, P, { ...DWOOD, color: '#74482a', z: 0.25, seg: 22, k: 1 })
    for (const s of [-1, 1]) b.box(0.003, 0.006, 0.1, { ...STEEL, x: s * 0.0145, y: 0.015, z: 0.205 })
    gunMods(b, mods, { barrelZ: 0.71, barrelY: 0.046, railY: 0.066, railZ: 0.1, butt: -0.45, top: 0.02 })
  },
  crossbow(b, mods) {
    const CB = { mat: 'polymer', color: '#2c2f28' }
    // a skeleton stock, pistol grip, and a flight rail
    loft(b, [[-0.235, -0.03, 0.0165, 0.056, 4], [-0.228, -0.03, 0.0175, 0.057, 4], [-0.2, -0.026, 0.016, 0.05, 3.4], [-0.15, -0.01, 0.0145, 0.028, 3], [-0.08, 0.001, 0.0155, 0.02, 3], [-0.02, 0.0, 0.0185, 0.023, 3.6], [0.1, 0.0, 0.0195, 0.022, 4], [0.24, 0.001, 0.02, 0.019, 3.4], [0.34, 0.004, 0.0185, 0.015, 3.4], [0.45, 0.007, 0.0165, 0.011, 4]], { ...CB, seg: 26 })
    loft(b, [[-0.234, -0.03, 0.0172, 0.0575, 4], [-0.248, -0.031, 0.0168, 0.0565, 4]], { mat: 'rubber', color: '#161616', seg: 24, k: 2 })
    b.push({ z: -0.018, y: -0.012, rx: PIv / 2 + 0.42 })
    loft(b, [[-0.004, 0, 0.0145, 0.021, 3.2], [0.03, 0, 0.0158, 0.021, 2.8], [0.07, 0, 0.0162, 0.0225, 2.8], [0.092, -0.001, 0.0155, 0.0245, 3], [0.097, -0.001, 0.013, 0.021, 3]], { ...GRIP, seg: 22 })
    b.pop()
    guard(b, [[0.0, -0.022], [0.014, -0.044], [0.036, -0.05], [0.058, -0.042], [0.068, -0.02]], CB)
    trigger(b, -0.03, 0.03, STEEL)
    for (const s of [-1, 1]) b.box(0.005, 0.0075, 0.42, { ...BLACK, x: s * 0.0062, y: 0.0215, z: 0.25, r: 0.001 })
    b.box(0.03, 0.018, 0.07, { ...BLACK, y: 0.026, z: 0.115, r: 0.004 })
    for (const s of [-1, 1]) {
      // laminated recurve limbs in a riser, cams at the tips
      b.push({ x: s * 0.02, y: 0.006, z: 0.425 })
      const L = [[0, 0], [0.07, 0.006], [0.15, -0.004], [0.21, -0.032], [0.245, -0.04], [0.27, -0.026]]
      for (const [dy, c] of [[-0.0085, '#26282a'], [0.0085, '#26282a']]) for (let i = 0; i < L.length - 1; i++) b.beam([s * L[i][0], dy, L[i][1]], [s * L[i + 1][0], dy, L[i + 1][1]], 0.0062 - i * 0.0006, 0.012, { mat: 'gunmetal', color: c, extend: 0.002 })
      b.box(0.034, 0.034, 0.03, { ...BLACK, x: s * 0.005, z: 0.0, r: 0.005 })
      b.cyl(0.0032, 0.0032, 0.037, { ...STEEL, x: s * 0.012, seg: 10 })
      b.lathe([[0.001, 0], [0.019, 0], [0.02, 0.002], [0.0165, 0.004], [0.02, 0.006], [0.019, 0.008], [0.001, 0.008]], { ...GUNMETAL, x: s * 0.268, y: -0.004, z: -0.026, seg: 22 })
      b.pop()
    }
    const str = { mat: 'cloth', color: '#d8cfae', seg: 6 }
    b.tube([[-0.288, 0.012, 0.382], [-0.012, 0.0285, 0.148], [0, 0.029, 0.146], [0.012, 0.0285, 0.148], [0.288, 0.012, 0.382]], 0.0019, { ...str, tension: 0, tseg: 60 })
    b.tube([[-0.05, 0.0263, 0.181], [-0.012, 0.0285, 0.149], [0, 0.029, 0.146], [0.012, 0.0285, 0.149], [0.05, 0.0263, 0.181]], 0.003, { ...str, color: '#a8322a', tension: 0, tseg: 24 })
    b.tube([[-0.288, 0.004, 0.41], [0.288, 0.004, 0.41]], 0.0012, { mat: 'plain', color: '#2a2a28', seg: 5, tseg: 4 })
    // the bolt: carbon shaft, three vanes, a broadhead
    b.cyl(0.0036, 0.0036, 0.38, { mat: 'gloss', color: '#1c1d1f', y: 0.03, z: 0.345, ...Z, seg: 12 })
    for (let i = 0; i < 3; i++) {
      b.push({ y: 0.03, rz: (i * PIv * 2) / 3 })
      b.profile([[0.165, 0.0035], [0.21, 0.0035], [0.178, 0.0135], [0.168, 0.0135]], 0.0008, { mat: 'plastic', color: i ? '#d8d4c4' : '#c8402a' })
      b.pop()
    }
    for (let i = 0; i < 3; i++) {
      b.push({ y: 0.03, rz: (i * PIv * 2) / 3 })
      b.profile([[0.53, 0.002], [0.575, 0.001], [0.536, 0.0115]], 0.0009, { ...BRIGHT })
      b.pop()
    }
    b.cone(0.0045, 0.05, { ...STEEL, y: 0.03, z: 0.555, ...Z, seg: 12 })
    b.tube([[-0.016, 0, 0.45], [-0.044, -0.002, 0.468], [-0.046, -0.004, 0.52], [0, -0.005, 0.545], [0.046, -0.004, 0.52], [0.044, -0.002, 0.468], [0.016, 0, 0.45]], 0.0048, { ...BLACK, seg: 10, tseg: 40 })
    if (!mods.includes('scope') && !mods.includes('redDot')) sights(b, 0.036, 0.09, 0.13)
    gunMods(b, mods, { barrelZ: 0.45, barrelY: 0.03, railY: 0.03, railZ: 0.1 })
  },
  rifle(b, mods) {
    // one piece of walnut from butt to fore-end tip
    loft(b, [[0.392, 0.0145, 0.0125, 0.0125, 2.6], [0.38, 0.0135, 0.0165, 0.0165, 2.6], [0.355, 0.0125, 0.0185, 0.0195, 2.6], [0.24, 0.01, 0.0195, 0.0225, 2.8], [0.1, 0.006, 0.0205, 0.0275, 3], [0.02, 0.006, 0.021, 0.0285, 3], [-0.02, 0.003, 0.0195, 0.027, 2.6], [-0.055, -0.009, 0.0175, 0.0225, 2.4], [-0.09, -0.015, 0.0182, 0.0245, 2.4], [-0.14, -0.012, 0.0205, 0.0355, 2.6], [-0.25, -0.02, 0.0215, 0.0465, 2.7], [-0.408, -0.032, 0.021, 0.0595, 3]], { ...WOOD, color: '#7e4e2c', seg: 28, k: 5, tint: (c, z, y, x) => c.multiplyScalar(z > 0.352 ? 0.36 : 0.9 + 0.13 * Math.sin(y * 230 + z * 19 + Math.sin(z * 17) * 2.2)) })
    loft(b, [[-0.408, -0.032, 0.021, 0.0595, 3], [-0.412, -0.0325, 0.0205, 0.059, 3]], { mat: 'plain', color: '#e0d8c4', seg: 26, k: 1 })
    loft(b, [[-0.412, -0.0325, 0.0208, 0.0595, 3], [-0.43, -0.034, 0.0202, 0.0585, 3], [-0.436, -0.035, 0.017, 0.055, 3]], { mat: 'rubber', color: '#2a1c18', seg: 26, k: 2 })
    // a raised cheekpiece, the grip's swell and cap, chequering
    b.sphere(0.05, { ...WOOD, color: '#7e4e2c', x: 0.0125, y: 0.004, z: -0.25, sx: 0.24, sy: 0.55, sz: 1.5, ws: 24, hs: 16 })
    b.push({ z: -0.056, y: -0.012, rx: PIv / 2 + 0.52 })
    loft(b, [[-0.01, 0, 0.0165, 0.024, 2.6], [0.03, 0, 0.0172, 0.0205, 2.5], [0.058, 0, 0.0175, 0.0215, 2.6]], { ...WOOD, color: '#7e4e2c', seg: 24 })
    loft(b, [[0.058, 0, 0.0178, 0.0218, 2.6], [0.063, 0, 0.0165, 0.02, 2.6]], { mat: 'gloss', color: '#141212', seg: 24, k: 2 })
    b.pop()
    for (const s of [-1, 1]) for (let i = 0; i < 9; i++) for (const r of [0.7, -0.7]) b.box(0.0008, 0.022, 0.0009, { ...DWOOD, color: '#3a2212', x: s * 0.0197, y: -0.003, z: 0.18 + i * 0.012, rx: r })
    // the action
    b.lathe([[0.001, 0], [0.013, 0], [0.0155, 0.003], [0.0155, 0.235], [0.0135, 0.245]], { ...BLACK, color: '#2f3033', y: 0.0405, z: -0.075, rx: PIv / 2, seg: 24 })
    b.box(0.013, 0.013, 0.062, { ...DARK, x: -0.0085, y: 0.0475, z: 0.05 })
    b.cyl(0.0105, 0.0105, 0.075, { ...BRIGHT, color: '#a4a8aa', y: 0.0405, z: 0.045, ...Z, seg: 20 })
    b.lathe([[0.001, 0], [0.009, 0.001], [0.0125, 0.008], [0.0125, 0.026]], { ...BLACK, y: 0.0405, z: -0.1, rx: PIv / 2, seg: 20 })
    // bolt handle swept back and down
    b.tube([[-0.012, 0.0405, -0.045], [-0.028, 0.036, -0.047], [-0.044, 0.018, -0.055], [-0.05, 0.006, -0.06]], 0.0046, { ...BRIGHT, color: '#a4a8aa', seg: 10, tseg: 16 })
    b.sphere(0.0092, { ...BRIGHT, color: '#a4a8aa', x: -0.0515, y: 0.0, z: -0.0625, ws: 18, hs: 14 })
    barrel(b, 0.0135, 0.0088, 0.165, 0.68, 0.042, 0.0045)
    b.box(0.014, 0.005, 0.075, { ...BLACK, y: -0.0265, z: 0.07, r: 0.001 })
    guard(b, [[0.002, -0.022], [0.01, -0.042], [0.028, -0.05], [0.05, -0.046], [0.064, -0.026]], BLACK)
    trigger(b, -0.026, 0.032, STEEL)
    b.box(0.003, 0.005, 0.014, { ...STEEL, x: -0.0185, y: 0.0335, z: -0.082, r: 0.001 })
    if (!mods.includes('scope')) gunMods(b, ['scope'], { barrelZ: 0.68, barrelY: 0.042, railY: 0.051, railZ: 0.06 })
    gunMods(b, mods.filter((m) => m !== 'scope' && m !== 'redDot'), { barrelZ: 0.68, barrelY: 0.042, railY: 0.051, railZ: 0.06, butt: -0.43, top: 0.03 })
    // a leather sling hanging between its swivels
    for (const [z, y] of [[-0.33, -0.092], [0.31, -0.026]]) b.torus(0.0085, 0.0018, { ...STEEL, y, z, ry: PIv / 2, rs: 6, ts2: 16 })
    const sl = []
    for (let i = 0; i <= 14; i++) {
      const t = i / 14
      sl.push([0, -0.099 + 0.066 * t - Math.sin(t * PIv) * 0.075, -0.33 + 0.64 * t])
    }
    for (let i = 0; i < 14; i++) b.beam(sl[i], sl[i + 1], 0.021, 0.0026, { mat: 'leather', color: '#5a3820', extend: 0.002 })
  },
  ar(b, mods) {
    const AL = { mat: 'gunmetal', color: '#2b2c2e' } // anodised aluminium
    // the lower: magwell flared at its mouth, fence, pins, selector
    b.profile([[-0.048, 0.0], [-0.046, -0.012], [-0.03, -0.024], [0.054, -0.027], [0.058, -0.054], [0.062, -0.058], [0.118, -0.058], [0.121, -0.05], [0.124, -0.006], [0.13, 0.0]], 0.0268, { ...AL, bevel: 0.0026, bevelSeg: 2 })
    b.profile([[0.057, -0.05], [0.12, -0.05], [0.122, -0.0605], [0.058, -0.0605]], 0.031, { ...AL, bevel: 0.003, bevelSeg: 2 })
    pin(b, 0.0143, -0.007, 0.122, 0.0036, GUNMETAL)
    pin(b, 0.0143, -0.007, -0.038, 0.0036, GUNMETAL)
    pin(b, 0.0141, -0.014, 0.026, 0.0022, GUNMETAL)
    pin(b, 0.0141, -0.014, 0.006, 0.0022, GUNMETAL)
    b.cyl(0.0048, 0.0048, 0.031, { ...GUNMETAL, y: -0.012, z: -0.016, rz: PIv / 2, seg: 14 })
    b.box(0.005, 0.005, 0.017, { ...GUNMETAL, x: 0.0165, y: -0.011, z: -0.009, r: 0.0015 })
    b.box(0.004, 0.009, 0.012, { ...GUNMETAL, x: -0.0145, y: -0.022, z: 0.052, r: 0.002 })
    b.box(0.004, 0.02, 0.0085, { ...GUNMETAL, x: 0.0155, y: -0.012, z: 0.052, r: 0.002 })
    b.push({ z: -0.012, y: -0.018, rx: PIv / 2 + 0.36 })
    loft(b, [[-0.004, 0, 0.0128, 0.021, 3.4], [0.02, 0.0005, 0.0148, 0.0195, 3], [0.045, 0, 0.0155, 0.021, 2.8], [0.08, -0.001, 0.0158, 0.0228, 2.9], [0.102, -0.002, 0.0152, 0.0245, 3.2], [0.106, -0.002, 0.013, 0.022, 3.2]], { ...GRIP, seg: 24 })
    for (const s of [-1, 1]) for (let i = 0; i < 8; i++) b.box(0.0012, 0.026, 0.0026, { ...GRIP, color: '#121213', x: s * 0.0155, y: 0, z: 0.034 + i * 0.0072 })
    b.pop()
    guard(b, [[0.0, -0.026], [0.008, -0.05], [0.022, -0.056], [0.046, -0.055], [0.058, -0.052]], AL)
    trigger(b, -0.036, 0.028, STEEL)
    // the magazine: curved, waffled, a round showing at the lips
    b.push({ y: -0.056, z: 0.09, rx: PIv / 2 })
    loft(b, [[0, 0, 0.0112, 0.0268, 7], [0.04, 0.001, 0.0112, 0.0268, 7], [0.09, 0.007, 0.0112, 0.0268, 7], [0.14, 0.018, 0.0112, 0.0268, 7], [0.144, 0.0195, 0.0128, 0.0285, 7], [0.154, 0.022, 0.0128, 0.0285, 7]], { ...POLY, color: '#2b2a28', seg: 28 })
    b.pop()
    for (const s of [-1, 1]) for (let j = 0; j < 3; j++) b.tube([0, 0.33, 0.66, 1].map((t) => [s * 0.0112, -0.066 - t * 0.112, 0.074 + j * 0.016 + (t * t) * 0.0135]), 0.0017, { ...POLY, color: '#2b2a28', seg: 6 })
    // the upper: port, dust cover, brass deflector, forward assist
    b.profile([[-0.052, 0.0], [0.146, 0.0], [0.146, 0.042], [0.14, 0.0465], [-0.046, 0.0465], [-0.052, 0.04]], 0.0272, { ...AL, bevel: 0.0036, bevelSeg: 3 })
    b.box(0.0014, 0.0165, 0.056, { ...DARK, x: -0.0137, y: 0.022, z: 0.062 })
    b.box(0.0018, 0.012, 0.05, { ...BRIGHT, color: '#96999b', x: -0.0133, y: 0.022, z: 0.06 })
    b.box(0.0018, 0.015, 0.056, { ...AL, x: -0.0165, y: 0.0065, z: 0.062, rz: -0.35 })
    b.box(0.008, 0.017, 0.012, { ...AL, x: -0.0155, y: 0.025, z: 0.024, ry: 0.5, r: 0.002 })
    b.push({ x: -0.0165, y: 0.0265, z: -0.012, ry: 0.35 })
    b.cyl(0.0062, 0.0062, 0.03, { ...AL, ...Z, seg: 16 })
    b.cyl(0.0068, 0.0068, 0.006, { ...GUNMETAL, z: -0.018, ...Z, seg: 16 })
    b.pop()
    rail(b, 0.0525, -0.05, 0.148, AL)
    b.box(0.034, 0.0065, 0.013, { ...AL, y: 0.0425, z: -0.0585, r: 0.002 })
    b.box(0.013, 0.006, 0.02, { ...AL, y: 0.0425, z: -0.052 })
    // a slotted free-floating handguard on eight flats
    b.lathe([[0.0155, 0], [0.0225, 0], [0.0235, 0.002], [0.0235, 0.272], [0.0225, 0.274], [0.0155, 0.274]], { ...AL, y: 0.022, z: 0.146, rx: PIv / 2, seg: 8 })
    for (let k = 0; k < 8; k++) {
      const r = 0.0235 * Math.cos(PIv / 8) - 0.0001
      const aa = (k / 8) * PIv * 2 + PIv / 8
      for (let i = 0; i < 6; i++) {
        b.push({ y: 0.022, z: 0.18 + i * 0.041, rz: aa })
        b.box(0.0012, 0.0062, 0.029, { ...DARK, x: r, r: 0.0005 })
        b.pop()
      }
    }
    rail(b, 0.0525, 0.15, 0.418, AL)
    b.box(0.013, 0.008, 0.268, { ...AL, y: 0.0455, z: 0.284 })
    barrel(b, 0.0095, 0.0085, 0.4, 0.6, 0.022, 0.0036)
    b.lathe([[0.0092, 0], [0.0108, 0.002], [0.0108, 0.04], [0.0095, 0.043], [0.005, 0.043]], { ...GUNMETAL, y: 0.022, z: 0.572, rx: PIv / 2, seg: 20 })
    for (let i = 0; i < 5; i++) b.box(0.0025, 0.0222, 0.024, { ...DARK, y: 0.022, z: 0.595, rz: (i * PIv) / 5 })
    b.cyl(0.0042, 0.0042, 0.001, { ...DARK, y: 0.022, z: 0.6153, ...Z, seg: 12 })
    // flip-up sights
    b.box(0.018, 0.0085, 0.024, { ...AL, y: 0.0585, z: 0.4, r: 0.0015 })
    for (const s of [-1, 1]) b.tube([[s * 0.0065, 0.062, 0.4], [s * 0.0085, 0.076, 0.4], [s * 0.006, 0.089, 0.4]], 0.0019, { ...AL, seg: 8 })
    b.cyl(0.0012, 0.0016, 0.018, { ...AL, y: 0.0735, z: 0.4, seg: 8 })
    b.box(0.0215, 0.0085, 0.026, { ...AL, y: 0.0585, z: -0.03, r: 0.0015 })
    if (!mods.includes('scope') && !mods.includes('redDot')) {
      b.torus(0.0072, 0.0021, { ...AL, y: 0.083, z: -0.034, rs: 8, ts2: 22 })
      for (const s of [-1, 1]) b.box(0.0032, 0.019, 0.006, { ...AL, x: s * 0.0078, y: 0.07, z: -0.034 })
    }
    // buffer tube and a stock that slides on it
    b.cyl(0.0145, 0.0145, 0.21, { ...AL, y: 0.024, z: -0.155, ...Z, seg: 22 })
    b.lathe([[0.0145, 0], [0.0185, 0.001], [0.0185, 0.007], [0.0145, 0.008]], { ...AL, y: 0.024, z: -0.064, rx: PIv / 2, seg: 14 })
    b.profile([[-0.292, -0.072], [-0.278, -0.076], [-0.262, -0.07], [-0.2, -0.012], [-0.146, 0.004], [-0.142, 0.042], [-0.29, 0.046]], 0.033, { ...POLY, bevel: 0.006, bevelSeg: 3, holes: [[[-0.27, -0.05], [-0.262, -0.052], [-0.216, -0.012], [-0.222, -0.004], [-0.27, -0.004]]] })
    b.push({ z: -0.297, y: -0.014, rx: PIv / 2 })
    loft(b, [[-0.066, 0, 0.0165, 0.0065, 3], [-0.06, 0, 0.0195, 0.0085, 3.4], [0.056, 0, 0.0195, 0.0085, 3.4], [0.064, 0, 0.016, 0.006, 3]], { mat: 'rubber', color: '#161617', seg: 20 })
    b.pop()
    for (let i = 0; i < 9; i++) b.box(0.037, 0.0022, 0.003, { ...DARK, y: -0.066 + i * 0.012, z: -0.3055 })
    gunMods(b, mods, { barrelZ: 0.615, barrelY: 0.022, railY: 0.056, railZ: 0.06, butt: -0.31, top: 0.05 })
  },

  // ---- one of a kind (world/named.js)
  // Daybreak: a theatre lamp on a rifle's bones. Brass housing, a mirror
  // dish, copper round the throat, a hand crank and somebody's walnut stock.
  daybreak(b) {
    const BRASS = { mat: 'steel', color: '#c2934a' }
    const COPPER = { mat: 'steel', color: '#b8693c' }
    const ENAMEL = { mat: 'paint', color: '#1d2b33' }
    // the stock: worn walnut with a brass butt plate
    loft(b, [[0.02, 0.012, 0.0185, 0.03, 3], [-0.02, 0.006, 0.0185, 0.027, 2.6], [-0.055, -0.008, 0.0175, 0.0225, 2.4], [-0.09, -0.015, 0.0182, 0.0245, 2.4], [-0.15, -0.014, 0.0205, 0.0365, 2.6], [-0.26, -0.022, 0.0218, 0.0485, 2.7], [-0.4, -0.034, 0.0212, 0.06, 3]], { ...WOOD, color: '#7a4526', seg: 28, k: 5, tint: (c, z, y) => c.multiplyScalar(0.88 + 0.14 * Math.sin(y * 240 + z * 21 + Math.sin(z * 15) * 2)) })
    loft(b, [[-0.4, -0.034, 0.0216, 0.0605, 3], [-0.407, -0.035, 0.0216, 0.0605, 3], [-0.411, -0.036, 0.019, 0.057, 3]], { ...BRASS, seg: 26, k: 2 })
    for (const y of [-0.075, 0.005]) b.cyl(0.0035, 0.0035, 0.003, { ...DARK, y, z: -0.411, ...Z, seg: 10 })
    // a leather cuff laced round the comb
    loft(b, [[-0.2, -0.0175, 0.0235, 0.0455, 2.7], [-0.29, -0.0255, 0.0238, 0.0535, 2.8]], { mat: 'leather', color: '#4a2c1a', seg: 26, k: 3 })
    for (let i = 0; i < 6; i++) b.beam([0.0242, -0.036 + i * 0.012, -0.236], [0.0242, -0.03 + i * 0.012, -0.254], 0.0022, 0.0022, { mat: 'leather', color: '#c8a878' })
    // the action box: enamelled steel, a voltmeter let into its left side
    b.profile([[-0.03, -0.014], [0.2, -0.014], [0.214, -0.002], [0.214, 0.058], [0.196, 0.07], [0.01, 0.07], [-0.03, 0.05]], 0.047, { ...ENAMEL, bevel: 0.0055, bevelSeg: 3 })
    for (const z of [0.0, 0.19]) for (const y of [0.0, 0.054]) pin(b, 0.0242, y, z, 0.0034, BRASS)
    b.push({ x: 0.0236, y: 0.032, z: 0.062, rz: -PIv / 2 })
    b.lathe([[0.001, 0], [0.0205, 0], [0.0215, 0.003], [0.0205, 0.0062], [0.0176, 0.0064], [0.0174, 0.0042], [0.001, 0.0042]], { ...BRASS, seg: 28 })
    b.cyl(0.0172, 0.0172, 0.0006, { mat: 'glowWarm', color: '#fff0c8', y: 0.0045, seg: 26 })
    b.box(0.001, 0.0008, 0.0135, { mat: 'plain', color: '#7a1a10', y: 0.0054, x: 0.004, z: 0.004, ry: 0.7 })
    for (let i = 0; i < 7; i++) b.box(0.0007, 0.0006, 0.003, { mat: 'plain', color: '#1a1410', y: 0.0052, x: Math.sin(-1.1 + i * 0.366) * 0.0142, z: Math.cos(-1.1 + i * 0.366) * 0.0142, ry: -1.1 + i * 0.366 })
    b.pop()
    // the crank on the right: a wheel, an arm and a turned knob
    b.push({ x: -0.0235, y: 0.028, z: 0.1, rz: PIv / 2 })
    b.lathe([[0.001, 0], [0.026, 0], [0.028, 0.002], [0.028, 0.0065], [0.024, 0.0085], [0.009, 0.0085], [0.008, 0.017], [0.001, 0.018]], { ...BRASS, seg: 28 })
    for (let i = 0; i < 26; i++) b.box(0.0032, 0.0052, 0.0026, { ...BRASS, color: '#8a6630', x: Math.cos(i * 0.2417) * 0.0286, z: Math.sin(i * 0.2417) * 0.0286, y: 0.0038, ry: -i * 0.2417 })
    b.beam([0, 0.0145, 0], [0.012, 0.0165, -0.046], 0.009, 0.0045, { ...BRIGHT })
    b.lathe([[0.0035, 0], [0.0042, 0.005], [0.0085, 0.009], [0.0098, 0.02], [0.0085, 0.032], [0.001, 0.035]], { ...DWOOD, color: '#3a1f12', x: 0.012, y: 0.018, z: -0.046, seg: 18 })
    b.pop()
    guard(b, [[0.004, -0.015], [0.012, -0.038], [0.03, -0.047], [0.053, -0.043], [0.068, -0.027], [0.074, -0.014]], BRASS)
    trigger(b, -0.024, 0.038, BRIGHT)
    // two old batteries strapped under the throat, their caps lit
    for (const s of [-1, 1]) {
      b.cyl(0.0165, 0.0165, 0.115, { mat: 'paint', color: '#6a2a1a', x: s * 0.0175, y: -0.022, z: 0.17, ...Z, seg: 20 })
      b.cyl(0.0168, 0.0168, 0.012, { ...BRASS, x: s * 0.0175, y: -0.022, z: 0.222, ...Z, seg: 20 })
      b.sphere(0.0048, { mat: 'glowAmber', color: '#ffc060', x: s * 0.0175, y: -0.022, z: 0.2305, ws: 12, hs: 8 })
    }
    for (const z of [0.135, 0.19]) b.box(0.075, 0.006, 0.013, { ...STEEL, y: -0.0395, z, r: 0.002 })
    // the throat: a steel tube wound in copper
    b.cyl(0.0165, 0.0165, 0.24, { ...BLACK, y: 0.032, z: 0.33, ...Z, seg: 22 })
    for (let i = 0; i < 24; i++) b.torus(0.0195, 0.0036, { ...COPPER, color: i % 5 ? '#b8693c' : '#8a4a28', y: 0.032, z: 0.224 + i * 0.0068, rs: 7, ts2: 22 })
    b.tube([[0.018, 0.045, 0.21], [0.034, 0.06, 0.26], [0.034, 0.058, 0.35], [0.022, 0.05, 0.41]], 0.0036, { mat: 'rubber', color: '#1a1a1a', seg: 8, tseg: 22 })
    b.tube([[-0.018, 0.045, 0.21], [-0.032, 0.056, 0.27], [-0.032, 0.055, 0.35], [-0.022, 0.048, 0.41]], 0.0036, { mat: 'rubber', color: '#5a1612', seg: 8, tseg: 22 })
    // a wooden fore grip to hold it by
    loft(b, [[0.236, 0.006, 0.013, 0.013, 2.6], [0.246, 0.003, 0.0205, 0.0185, 2.6], [0.32, 0.0015, 0.0225, 0.0205, 2.6], [0.38, 0.003, 0.0205, 0.0185, 2.6], [0.392, 0.006, 0.012, 0.012, 2.6]], { ...DWOOD, color: '#5a341e', seg: 22 })
    // the lamp: a brass bell with cooling fins, its mirror, and the light
    b.lathe([[0.017, 0], [0.026, 0.006], [0.03, 0.022], [0.038, 0.036], [0.056, 0.054], [0.066, 0.078], [0.069, 0.112], [0.0735, 0.114], [0.0745, 0.119], [0.0735, 0.128], [0.0675, 0.129], [0.0655, 0.118], [0.057, 0.088], [0.03, 0.06], [0.001, 0.052]], { ...BRASS, y: 0.032, z: 0.415, rx: PIv / 2, seg: 40 })
    for (let i = 0; i < 6; i++) b.torus(0.0305 + i * 0.0052 + (i > 3 ? 0.004 : 0), 0.0024, { ...BLACK, y: 0.032, z: 0.434 + i * 0.0068, rs: 6, ts2: 34 })
    b.lathe([[0.001, 0], [0.028, 0.006], [0.055, 0.03], [0.0645, 0.058]], { mat: 'chrome', color: '#f0e2c0', y: 0.032, z: 0.474, rx: PIv / 2, seg: 36 })
    b.sphere(0.0165, { mat: 'glowWarm', color: '#fff2cc', y: 0.032, z: 0.495, ws: 20, hs: 14 })
    b.torus(0.0265, 0.0032, { mat: 'glowAmber', color: '#ffb850', y: 0.032, z: 0.499, rs: 8, ts2: 30 })
    // a wire cage and a shutter lever
    for (let i = 0; i < 3; i++) b.beam([Math.cos(i * PIv / 3) * 0.069, 0.032 + Math.sin(i * PIv / 3) * 0.069, 0.545], [-Math.cos(i * PIv / 3) * 0.069, 0.032 - Math.sin(i * PIv / 3) * 0.069, 0.545], 0.0026, 0.0026, { ...BLACK, round: true })
    b.torus(0.036, 0.0015, { ...BLACK, y: 0.032, z: 0.5455, rs: 6, ts2: 30 })
    b.tube([[0.066, 0.06, 0.5], [0.084, 0.074, 0.5], [0.09, 0.09, 0.496]], 0.0026, { ...BRASS, seg: 8 })
    b.sphere(0.006, { ...DWOOD, color: '#2a1610', x: 0.0905, y: 0.093, z: 0.495, ws: 12, hs: 10 })
    // sights: a ring at the back, a post on the lamp's rim
    b.box(0.007, 0.03, 0.007, { ...BRASS, y: 0.083, z: 0.02, r: 0.001 })
    b.torus(0.0095, 0.0018, { ...BRASS, y: 0.112, z: 0.02, rs: 8, ts2: 24 })
    b.box(0.0028, 0.013, 0.004, { ...BRASS, y: 0.1105, z: 0.535 })
    b.sphere(0.0026, { mat: 'glowAmber', color: '#ffc060', y: 0.1175, z: 0.535, ws: 10, hs: 8 })
  },
  // Last Call: a platform loudspeaker with a stock on it and two amplifiers
  // where the magazine ought to be.
  lastcall(b) {
    const CREAM = { mat: 'paint', color: '#c9bfa2' }
    const RED = { mat: 'paint', color: '#a22c1e' }
    const CHROME = { mat: 'chrome', color: '#b8bcc0' }
    // a tube stock with a rubber pad, wrapped where the cheek goes
    for (const [y0, y1] of [[0.036, 0.018], [-0.006, -0.066]]) b.tube([[0, y0, -0.02], [0, y0 - 0.002, -0.12], [0, (y0 + y1) / 2, -0.24], [0, y1, -0.335]], 0.0085, { ...STEEL, color: '#6a6e72', seg: 12, tseg: 24 })
    b.box(0.032, 0.125, 0.022, { mat: 'rubber', color: '#1a1a1b', y: -0.022, z: -0.343, r: 0.008, seg: 2 })
    for (let i = 0; i < 13; i++) b.torus(0.0108, 0.0033, { ...TAPE, color: i % 4 ? '#7a2018' : '#8e2a20', y: 0.0325 - i * 0.0006, z: -0.09 - i * 0.0088, rs: 6, ts2: 16 })
    // the grip: moulded rubber round a steel tang
    b.push({ y: -0.012, z: -0.006, rx: PIv / 2 + 0.24 })
    loft(b, [[0, 0, 0.0145, 0.022, 3], [0.03, 0.001, 0.0152, 0.021, 2.8], [0.075, 0.003, 0.0155, 0.0225, 2.8], [0.1, 0.004, 0.015, 0.0235, 3]], { ...GRIP, seg: 22 })
    b.pop()
    for (let i = 0; i < 7; i++) b.box(0.0318, 0.0024, 0.03, { ...DARK, y: -0.028 - i * 0.0105, z: -0.012 - i * 0.0026, rx: 0.24, r: 0.001 })
    guard(b, [[0.014, -0.014], [0.022, -0.038], [0.04, -0.046], [0.062, -0.042], [0.076, -0.016]], STEEL)
    trigger(b, -0.022, 0.044, RED)
    // the amplifier: cream enamel, chipped, with a cloth grille and valves
    b.box(0.066, 0.086, 0.2, { ...CREAM, y: 0.034, z: 0.08, r: 0.007, seg: 2 })
    b.box(0.067, 0.012, 0.201, { ...RED, y: 0.0605, z: 0.08, r: 0.001 })
    for (const s of [-1, 1]) {
      b.box(0.002, 0.034, 0.088, { mat: 'cloth', color: '#4a3a26', x: s * 0.0333, y: 0.024, z: 0.112 })
      for (let i = 0; i < 8; i++) b.box(0.0026, 0.036, 0.0024, { ...CHROME, x: s * 0.0342, y: 0.024, z: 0.074 + i * 0.0108 })
      for (const [y, z] of [[0.0, -0.01], [0.07, -0.01], [0.0, 0.17], [0.07, 0.17]]) pin(b, 0.0338, y, z, 0.0032, CHROME)
    }
    // three knobs and a needle in the red, on the side you see
    for (let i = 0; i < 3; i++) {
      b.push({ x: 0.033, y: 0.026, z: 0.002 + i * 0.022, rz: -PIv / 2 })
      b.lathe([[0.001, 0], [0.0092, 0], [0.0092, 0.003], [0.0074, 0.004], [0.0068, 0.012], [0.001, 0.013]], { mat: 'gloss', color: '#18140f', seg: 20 })
      b.box(0.0014, 0.0006, 0.006, { mat: 'plain', color: '#e8dcc0', y: 0.0132, z: 0.0028, ry: i })
      b.pop()
    }
    b.box(0.002, 0.012, 0.05, { mat: 'glowRed', color: '#ff5a30', x: 0.0333, y: 0.0605, z: 0.115 })
    for (let i = 0; i < 9; i++) b.box(0.0026, i % 4 ? 0.005 : 0.008, 0.0012, { ...DARK, x: 0.0336, y: 0.0605, z: 0.095 + i * 0.005 })
    // the valves glow in a cage on top
    for (let i = 0; i < 3; i++) {
      const z = 0.022 + i * 0.036
      b.cyl(0.0098, 0.0112, 0.007, { ...DARK, mat: 'gloss', color: '#1a1512', y: 0.0805, z, seg: 18 })
      b.lathe([[0.0085, 0], [0.0095, 0.006], [0.0095, 0.024], [0.0055, 0.033], [0.001, 0.036]], { mat: 'glass', color: '#d8c8a8', y: 0.083, z, seg: 18 })
      b.cyl(0.0034, 0.0034, 0.019, { mat: 'glowAmber', color: '#ffa848', y: 0.096, z, seg: 10 })
    }
    for (const x of [-0.021, 0.021]) b.tube([[x, 0.074, -0.004], [x, 0.118, 0.004], [x, 0.126, 0.03], [x, 0.126, 0.09], [x, 0.118, 0.115], [x, 0.074, 0.124]], 0.0026, { ...CHROME, seg: 8, tseg: 30 })
    for (const z of [0.022, 0.058, 0.094]) b.beam([-0.021, 0.126, z], [0.021, 0.126, z], 0.0036, 0.0036, { ...CHROME, round: true })
    // the driver, a chrome collar, and the horn
    b.lathe([[0.001, 0], [0.034, 0], [0.041, 0.006], [0.043, 0.02], [0.043, 0.056], [0.037, 0.07], [0.028, 0.076], [0.024, 0.09]], { ...BLACK, color: '#2c2f33', y: 0.034, z: 0.17, rx: PIv / 2, seg: 34 })
    for (let i = 0; i < 16; i++) b.box(0.0036, 0.007, 0.042, { ...BLACK, color: '#1e2124', x: Math.cos(i * PIv / 8) * 0.0435, y: 0.034 + Math.sin(i * PIv / 8) * 0.0435, z: 0.208, rz: i * PIv / 8 - PIv / 2 })
    b.lathe([[0.024, 0], [0.03, 0.002], [0.03, 0.013], [0.024, 0.016]], { ...CHROME, y: 0.034, z: 0.254, rx: PIv / 2, seg: 30 })
    const horn = []
    for (let i = 0; i <= 18; i++) {
      const t = i / 18
      horn.push([0.022 + 0.112 * t ** 2.35, t * 0.27])
    }
    const inner = horn.slice().reverse().map(([r, z]) => [Math.max(0.001, r - 0.0035), z + 0.001])
    b.lathe([...horn, [0.1385, 0.272], [0.1395, 0.277], [0.1365, 0.281]], { ...CREAM, y: 0.034, z: 0.268, rx: PIv / 2, seg: 48 })
    b.lathe([[0.1365, 0.281], ...inner], { mat: 'paint', color: '#7a2418', y: 0.034, z: 0.268, rx: PIv / 2, seg: 48 })
    b.torus(0.1385, 0.0042, { ...CHROME, y: 0.034, z: 0.546, rs: 8, ts2: 48 })
    // the plug down its throat, lit from behind
    b.lathe([[0.001, 0.06], [0.006, 0.055], [0.016, 0.03], [0.02, 0], [0.001, 0]], { ...CHROME, y: 0.034, z: 0.36, rx: PIv / 2, seg: 24 })
    b.torus(0.0275, 0.0028, { mat: 'glowRed', color: '#ff6a38', y: 0.034, z: 0.385, rs: 8, ts2: 28 })
    // two struts and a strap handle to hold it up by
    for (const s of [-1, 1]) b.tube([[s * 0.028, -0.006, 0.17], [s * 0.05, -0.022, 0.3], [s * 0.078, -0.036, 0.46]], 0.0042, { ...STEEL, seg: 8, tseg: 18 })
    b.push({ y: -0.034, z: 0.235, rx: PIv / 2 })
    loft(b, [[-0.02, 0, 0.0135, 0.016, 2.6], [0.0, 0, 0.0165, 0.019, 2.6], [0.055, 0.002, 0.0155, 0.018, 2.6], [0.075, 0.003, 0.0165, 0.0195, 2.6], [0.081, 0.003, 0.013, 0.016, 2.6]], { ...DWOOD, color: '#4a2a18', seg: 20 })
    b.pop()
    // coiled flex from the amplifier to the driver
    const flex = []
    for (let i = 0; i <= 60; i++) flex.push([-0.044 + Math.cos(i * 0.9) * 0.0055, 0.045 + Math.sin(i * 0.9) * 0.0055, 0.09 + i * 0.0021])
    b.tube(flex, 0.0019, { mat: 'rubber', color: '#17161a', seg: 6, tseg: 200 })
    // the front sight: a paint-dipped bolt on the rim
    b.cyl(0.0028, 0.0028, 0.018, { ...CHROME, y: 0.181, z: 0.54, seg: 10 })
    b.sphere(0.0042, { mat: 'glowRed', color: '#ff6a38', y: 0.191, z: 0.54, ws: 12, hs: 8 })
  },
  // Third Eye: a slim bolt gun bound in linen, bone-white stock with an eye
  // painted on the cheek, and three lenses where a scope would be.
  thirdeye(b) {
    const BONE = { mat: 'paint', color: '#cfc6b2' }
    const INDIGO = { mat: 'paint', color: '#1c2a4a' }
    const LINEN = { mat: 'cloth', color: '#b8a888' }
    const grain = (c, z, y) => c.multiplyScalar(0.9 + 0.1 * Math.sin(y * 210 + z * 24))
    loft(b, [[0.46, 0.015, 0.0115, 0.0115, 2.6], [0.44, 0.0135, 0.0155, 0.0165, 2.6], [0.3, 0.0105, 0.0175, 0.02, 2.8], [0.12, 0.007, 0.0195, 0.0265, 3], [0.02, 0.006, 0.0202, 0.028, 3], [-0.02, 0.003, 0.019, 0.0265, 2.6], [-0.055, -0.01, 0.0172, 0.022, 2.4], [-0.09, -0.015, 0.018, 0.024, 2.4]], { ...BONE, seg: 28, k: 5, tint: grain })
    // a thumbhole butt, cut away under the comb
    b.profile([[-0.085, -0.038], [-0.075, 0.0], [-0.1, 0.012], [-0.2, 0.026], [-0.4, 0.03], [-0.412, 0.024], [-0.408, -0.098], [-0.39, -0.104], [-0.3, -0.07], [-0.2, -0.052], [-0.13, -0.05]], 0.038, { ...BONE, bevel: 0.009, bevelSeg: 4, holes: [[[-0.115, -0.034], [-0.15, -0.036], [-0.215, -0.032], [-0.235, -0.012], [-0.215, 0.002], [-0.13, -0.006], [-0.108, -0.016]]] })
    b.box(0.036, 0.13, 0.016, { mat: 'rubber', color: '#16161a', y: -0.037, z: -0.418, r: 0.006, seg: 2 })
    // the painted eye, both cheeks: indigo almond, white, a blue iris that glows
    for (const s of [-1, 1]) {
      b.push({ x: s * 0.0192, y: 0.0035, z: -0.31, ry: s * PIv / 2 })
      const lid = (rx, ry) => Array.from({ length: 24 }, (_, i) => {
        const t = (i / 24) * PIv * 2
        return [Math.cos(t) * rx, Math.sign(Math.sin(t)) * Math.abs(Math.sin(t)) ** 1.6 * ry]
      })
      b.extrude(lid(0.041, 0.019), 0.0014, { ...INDIGO })
      b.extrude(lid(0.034, 0.0135), 0.0018, { mat: 'paint', color: '#f0ead8' })
      b.cyl(0.0112, 0.0112, 0.0024, { mat: 'glowBlue', color: '#58b8ff', ...Z, seg: 28 })
      b.cyl(0.0052, 0.0052, 0.003, { mat: 'gloss', color: '#0a0c14', ...Z, seg: 20 })
      for (let i = 0; i < 5; i++) b.box(0.0018, 0.012 + (i === 2 ? 0.004 : 0), 0.0012, { ...INDIGO, x: (i - 2) * 0.0135, y: 0.0255 - Math.abs(i - 2) * 0.0035, rz: -(i - 2) * 0.28 })
      b.pop()
    }
    // the action, the bolt, the magazine
    b.lathe([[0.001, 0], [0.013, 0], [0.0155, 0.003], [0.0155, 0.245], [0.0135, 0.255]], { ...BLACK, color: '#2a2d33', y: 0.0405, z: -0.075, rx: PIv / 2, seg: 24 })
    b.box(0.013, 0.013, 0.07, { ...DARK, x: -0.0085, y: 0.0475, z: 0.05 })
    b.cyl(0.0105, 0.0105, 0.08, { ...BRIGHT, y: 0.0405, z: 0.045, ...Z, seg: 20 })
    b.tube([[-0.012, 0.0405, -0.045], [-0.028, 0.036, -0.047], [-0.044, 0.018, -0.055], [-0.05, 0.006, -0.06]], 0.0044, { ...BRIGHT, seg: 10, tseg: 16 })
    b.sphere(0.0105, { mat: 'glowBlue', color: '#6cc4ff', x: -0.0515, y: 0.0, z: -0.0625, ws: 18, hs: 14 })
    b.profile([[0.052, -0.075], [0.122, -0.066], [0.118, 0.0], [0.048, 0.0]], 0.023, { ...BLACK, bevel: 0.003, bevelSeg: 2 })
    for (let i = 0; i < 4; i++) b.box(0.0245, 0.0018, 0.05, { ...DARK, y: -0.018 - i * 0.012, z: 0.086, rx: -0.12 })
    guard(b, [[-0.012, -0.021], [-0.005, -0.042], [0.012, -0.05], [0.034, -0.046], [0.048, -0.026]], BLACK)
    trigger(b, -0.026, 0.018, BRIGHT)
    // a long barrel, linen round it, and a fat quiet muzzle
    barrel(b, 0.0128, 0.0092, 0.17, 0.62, 0.042, 0.0045)
    for (let i = 0; i < 30; i++) b.lathe([[0.0098, 0], [0.0128, 0.0012], [0.0128, 0.0062], [0.0098, 0.0078]], { ...LINEN, color: ['#b8a888', '#aa9a7a', '#c4b594'][i % 3], y: 0.042, z: 0.47 + i * 0.0048, rx: PIv / 2 + (i % 2 ? 0.07 : -0.05), seg: 16 })
    b.tube([[0.008, 0.034, 0.56], [0.016, 0.02, 0.558], [0.019, -0.004, 0.548], [0.016, -0.026, 0.552]], 0.0024, { ...LINEN, seg: 6 })
    b.lathe([[0.009, 0], [0.0195, 0.003], [0.0205, 0.008], [0.0205, 0.142], [0.0185, 0.15], [0.0062, 0.15], [0.0062, 0.12]], { ...BLACK, color: '#22252b', y: 0.042, z: 0.612, rx: PIv / 2, seg: 28 })
    for (const z of [0.632, 0.742]) b.torus(0.0206, 0.0016, { ...INDIGO, mat: 'steel', color: '#8aa0c8', y: 0.042, z, rs: 6, ts2: 28 })
    // the three eyes, on a turned cradle: two low, one high
    const glass = (x, y, r, z0, z1) => {
      b.lathe([[0.001, 0], [r * 0.82, 0], [r * 0.95, 0.004], [r * 0.95, 0.03], [r * 0.7, 0.045], [r * 0.7, z1 - z0 - 0.07], [r * 1.12, z1 - z0 - 0.035], [r * 1.16, z1 - z0], [r * 1.04, z1 - z0 + 0.001], [r * 1.0, z1 - z0 - 0.008], [0.001, z1 - z0 - 0.01]], { ...BLACK, color: '#282b32', x, y, z: z0, rx: PIv / 2, seg: 26 })
      b.sphere(r, { mat: 'glowBlue', color: '#5cbcff', x, y, z: z1 - 0.011, sz: 0.3, ws: 22, hs: 12 })
      b.torus(r * 1.1, 0.0018, { mat: 'steel', color: '#a8b4c8', x, y, z: z1, rs: 6, ts2: 26 })
      b.cyl(r * 0.78, r * 0.78, 0.001, { mat: 'gloss', color: '#1a2c44', x, y, z: z0 - 0.0008, ...Z, seg: 22 })
    }
    glass(0, 0.105, 0.0195, -0.055, 0.165)
    glass(-0.021, 0.0745, 0.0125, 0.0, 0.18)
    glass(0.021, 0.0745, 0.0125, 0.0, 0.18)
    for (const z of [0.045, 0.098]) {
      b.profile([[-0.007, 0.05], [0.007, 0.05], [0.006, 0.098], [-0.006, 0.098]], 0.013, { ...BLACK, z, bevel: 0.0015, bevelSeg: 2 })
      b.torus(0.0165, 0.0032, { ...BLACK, y: 0.105, z, rs: 7, ts2: 24, sz: 1.8 })
      b.beam([-0.026, 0.0745, z], [0.026, 0.0745, z], 0.01, 0.009, { ...BLACK })
    }
    b.lathe([[0.0125, 0], [0.0125, 0.006], [0.0095, 0.012], [0.001, 0.013]], { ...BLACK, y: 0.117, z: 0.072, seg: 20 })
    // charms on a cord: three brothers, three beads
    b.tube([[-0.018, 0.01, 0.26], [-0.024, -0.02, 0.262], [-0.022, -0.05, 0.258]], 0.0012, { mat: 'leather', color: '#3a2416', seg: 6 })
    for (const [i, c] of ['#b8402a', '#e0b040', '#3a78b8'].entries()) b.sphere(0.0055, { mat: 'gloss', color: c, x: -0.0225, y: -0.03 - i * 0.0105, z: 0.2595, ws: 12, hs: 10 })
  },
  // Old Flame: a coach gun with a copper flask under it and pilot lights
  // that never go out. The barrels have gone the colours steel goes.
  oldflame(b) {
    const COPPER = { mat: 'steel', color: '#b5623a' }
    const BRASS = { mat: 'steel', color: '#c0913f' }
    const CHERRY = { mat: 'stockwood', color: '#6a2418' }
    loft(b, [[0.03, 0.016, 0.0195, 0.0275, 3.2], [-0.005, 0.01, 0.0195, 0.0265, 2.8], [-0.04, -0.003, 0.0178, 0.0225, 2.4], [-0.075, -0.015, 0.018, 0.0235, 2.4], [-0.12, -0.02, 0.0202, 0.0315, 2.5], [-0.2, -0.029, 0.0218, 0.044, 2.6], [-0.3, -0.041, 0.0218, 0.055, 2.8], [-0.385, -0.051, 0.0212, 0.0625, 3]], { ...CHERRY, seg: 28, k: 5, tint: (c, z, y) => c.multiplyScalar((0.9 + 0.12 * Math.sin(y * 250 + z * 20 + Math.sin(z * 14) * 2)) * (z < -0.3 ? 1 - Math.min(0.55, (-0.3 - z) * 6) : 1)) })
    loft(b, [[-0.385, -0.051, 0.0216, 0.063, 3], [-0.392, -0.052, 0.0216, 0.063, 3], [-0.396, -0.0525, 0.019, 0.06, 3]], { ...BRASS, seg: 26, k: 2 })
    // a brass heart let into the stock, cracked down the middle
    for (const s of [-1, 1]) {
      b.push({ x: s * 0.0214, y: -0.03, z: -0.24, ry: s * PIv / 2 })
      const heart = Array.from({ length: 30 }, (_, i) => {
        const t = (i / 30) * PIv * 2
        return [16 * Math.sin(t) ** 3 * 0.00115, (13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)) * 0.00115]
      })
      b.extrude(heart, 0.0022, { ...BRASS, color: '#d8a850' })
      for (const [x, y, r] of [[0.0005, 0.006, 0.5], [-0.0008, 0.0, -0.55], [0.0008, -0.0065, 0.5], [0, -0.0125, -0.4]]) b.box(0.0012, 0.0075, 0.0026, { ...DARK, x, y, rz: r })
      b.pop()
    }
    // the action: engraved, case-hardened, two hammers back
    b.profile([[-0.018, -0.012], [0.082, -0.016], [0.098, 0.0], [0.098, 0.05], [0.03, 0.06], [-0.012, 0.05], [-0.03, 0.03]], 0.05, { mat: 'steel', color: '#6e6a72', bevel: 0.006, bevelSeg: 4 })
    for (const s of [-1, 1]) {
      b.push({ x: s * 0.0262, y: 0.02, z: 0.03, ry: s * PIv / 2 })
      for (let i = 0; i < 4; i++) b.torus(0.007 + i * 0.0032, 0.0006, { mat: 'steel', color: '#c8b48a', x: (i % 2 ? 1 : -1) * 0.006, rs: 5, ts2: 22, arc: 4.4 })
      b.pop()
      b.tube([[s * 0.0165, 0.046, -0.012], [s * 0.0175, 0.066, -0.02], [s * 0.0175, 0.078, -0.036], [s * 0.0175, 0.076, -0.05]], 0.0042, { mat: 'steel', color: '#9a948c', seg: 10, tseg: 16 })
      b.box(0.01, 0.004, 0.011, { ...BRASS, x: s * 0.0175, y: 0.0775, z: -0.049, rx: 0.4, r: 0.001 })
    }
    b.tube([[0, 0.058, -0.004], [0.006, 0.064, 0.012], [0.01, 0.0645, 0.03]], 0.004, { ...BRASS, seg: 8 })
    guard(b, [[-0.004, -0.013], [0.004, -0.038], [0.022, -0.048], [0.05, -0.046], [0.07, -0.032], [0.078, -0.015]], BRASS)
    for (const z of [0.026, 0.046]) trigger(b, -0.024, z, BRIGHT)
    // two barrels, heat-coloured to the end: straw, purple, blue, soot
    const heat = ['#54565a', '#5a5654', '#7a6238', '#8a5a34', '#6a3a4a', '#3e3a6a', '#2c4468', '#1c1c20']
    for (const s of [-1, 1]) {
      for (let i = 0; i < 8; i++) b.lathe([[0.0162 - i * 0.0002, 0], [0.016 - i * 0.0002, 0.0555]], { mat: 'gunmetal', color: heat[i], x: s * 0.0162, y: 0.04, z: 0.098 + i * 0.0552, rx: PIv / 2, seg: 22 })
      b.lathe([[0.0146, 0], [0.0172, 0.001], [0.0178, 0.01], [0.0164, 0.016], [0.0108, 0.016], [0.0108, -0.05], [0.001, -0.05]], { ...BLACK, color: '#1a1818', x: s * 0.0162, y: 0.04, z: 0.532, rx: PIv / 2, seg: 24 })
    }
    b.box(0.0075, 0.0045, 0.42, { ...BLACK, y: 0.0535, z: 0.31 })
    b.sphere(0.0036, { ...BRASS, y: 0.0585, z: 0.53, ws: 12, hs: 10 })
    // straps: hammered copper, riveted
    for (const z of [0.17, 0.37, 0.49]) {
      b.torus(0.0215, 0.0032, { ...COPPER, y: 0.04, z, sx: 1.62, rs: 6, ts2: 34, sz: 2.6 })
      b.sphere(0.0034, { ...BRASS, y: 0.0625, z, ws: 10, hs: 8 })
    }
    // the fore-end, charred where it has been too close
    loft(b, [[0.1, 0.016, 0.0235, 0.018, 3], [0.13, 0.014, 0.0275, 0.0205, 2.8], [0.22, 0.012, 0.03, 0.0225, 2.8], [0.32, 0.015, 0.0275, 0.0195, 2.6], [0.352, 0.022, 0.0185, 0.012, 2.6]], { ...CHERRY, color: '#5a2016', seg: 24, tint: (c, z) => z > 0.27 && c.multiplyScalar(Math.max(0.22, 1 - (z - 0.27) * 11)) })
    // the flask: spun copper with a gauge, and brass pipes to the muzzles
    b.lathe([[0.001, 0], [0.013, 0.001], [0.0195, 0.008], [0.0215, 0.02], [0.0215, 0.086], [0.0195, 0.098], [0.011, 0.107], [0.0078, 0.112], [0.0078, 0.12]], { ...COPPER, y: 0.0015, z: 0.372, rx: PIv / 2, seg: 30 })
    for (const z of [0.394, 0.456]) b.torus(0.0216, 0.0016, { ...BRASS, y: 0.0015, z, rs: 6, ts2: 30 })
    b.push({ x: 0.0205, y: 0.0015, z: 0.425, rz: -PIv / 2 })
    b.lathe([[0.001, 0], [0.0095, 0], [0.0102, 0.004], [0.0088, 0.0062], [0.001, 0.0056]], { ...BRASS, seg: 22 })
    b.cyl(0.0082, 0.0082, 0.0006, { mat: 'glowAmber', color: '#ffb858', y: 0.0062, seg: 20 })
    b.box(0.001, 0.0006, 0.0072, { mat: 'plain', color: '#2a0a06', y: 0.0068, z: 0.002, ry: 0.6 })
    b.pop()
    for (const s of [-1, 1]) {
      b.tube([[s * 0.002, 0.0015, 0.488], [s * 0.012, -0.004, 0.502], [s * 0.026, 0.004, 0.514], [s * 0.031, 0.014, 0.532], [s * 0.028, 0.016, 0.552]], 0.0031, { ...BRASS, seg: 9, tseg: 26 })
      // the pilot lights
      b.lathe([[0.0022, 0], [0.0048, 0.002], [0.0052, 0.01], [0.0036, 0.013]], { ...BRASS, x: s * 0.028, y: 0.016, z: 0.55, rx: PIv / 2, seg: 14 })
      b.lathe([[0.0024, 0], [0.0046, 0.006], [0.0036, 0.016], [0.0014, 0.026], [0.0002, 0.032]], { mat: 'glowAmber', color: '#ffa030', x: s * 0.028, y: 0.0165, z: 0.562, rx: PIv / 2 - 0.55, seg: 12 })
      b.lathe([[0.0012, 0], [0.0024, 0.004], [0.0018, 0.01], [0.0002, 0.015]], { mat: 'glowBlue', color: '#7ac8ff', x: s * 0.028, y: 0.0165, z: 0.5605, rx: PIv / 2 - 0.55, seg: 10 })
    }
    // a length of burnt ribbon round the wrist of the stock
    for (let i = 0; i < 5; i++) b.torus(0.0232, 0.0026, { mat: 'cloth', color: i % 2 ? '#7a1a22' : '#8e2430', y: -0.0085 - i * 0.0014, z: -0.045 - i * 0.0062, sx: 0.84, rx: 0.12, rs: 6, ts2: 24, sz: 1.5 })
    b.tube([[-0.0185, -0.018, -0.052], [-0.028, -0.04, -0.058], [-0.026, -0.07, -0.05], [-0.032, -0.092, -0.058]], 0.0032, { mat: 'cloth', color: '#7a1a22', seg: 5, tseg: 16 })
  },
}
// a nail driven through a club, at angle a and height y
function nail(b, a, y, r) {
  b.push({ y, ry: a, rz: 0.12 * Math.sin(a * 5) })
  b.cyl(0.002, 0.002, 0.05, { ...STEEL, color: '#7c7670', x: r + 0.012, rz: PIv / 2, seg: 6 })
  b.cone(0.002, 0.009, { ...STEEL, color: '#8c8680', x: r + 0.0415, rz: -PIv / 2, seg: 6 })
  b.cyl(0.0042, 0.0042, 0.0014, { ...STEEL, color: '#7c7670', x: -r - 0.0008, rz: PIv / 2, seg: 10 })
  b.pop()
}
// notch and post, dotted white
function sights(b, y, zr, zf) {
  b.box(0.0036, 0.0085, 0.008, { ...BLACK, y: y + 0.004, z: zf, r: 0.0008 })
  b.cyl(0.0012, 0.0012, 0.0004, { mat: 'plain', color: '#f0ece0', y: y + 0.0058, z: zf - 0.0042, ...Z, seg: 10 })
  b.box(0.019, 0.0042, 0.009, { ...BLACK, y: y + 0.0015, z: zr })
  for (const s of [-1, 1]) {
    b.box(0.0068, 0.0052, 0.009, { ...BLACK, x: s * 0.0061, y: y + 0.0056, z: zr })
    b.cyl(0.0012, 0.0012, 0.0004, { mat: 'plain', color: '#f0ece0', x: s * 0.0061, y: y + 0.0058, z: zr - 0.0047, ...Z, seg: 10 })
  }
}

// Throwables shown in the hand during a throw.
export function throwableModel(id) {
  const b = new Builder()
  if (id === 'molotov') {
    b.lathe([[0.03, 0], [0.034, 0.02], [0.034, 0.12], [0.014, 0.16], [0.012, 0.2]], { mat: 'glass', color: '#6a8a5a' })
    b.cyl(0.013, 0.01, 0.06, { mat: 'cloth', color: '#d8c8a0', y: 0.22 })
  } else if (id === 'pipebomb') {
    b.cyl(0.025, 0.025, 0.16, { mat: 'metal', color: '#8a8e90', y: 0.08 })
    for (const y of [0, 0.16]) b.cyl(0.03, 0.03, 0.025, { mat: 'metal', color: '#6a6e70', y })
    b.tube([[0, 0.17, 0], [0.02, 0.22, 0.01], [0.04, 0.24, 0]], 0.003, { mat: 'plain', color: '#c8a030' })
  } else {
    b.box(0.06, 0.04, 0.09, { mat: 'plastic', color: '#3a3a3a', y: 0.02, r: 0.01 })
    b.sphere(0.008, { mat: 'glowRed', color: '#fff', y: 0.045, z: 0.03 })
  }
  return b.build()
}

// Work tools held during camp jobs. Same convention as melee weapons (+Y from the grip).
const toolCache = new Map()
export function toolModel(kind) {
  if (toolCache.has(kind)) return toolCache.get(kind).clone()
  const b = small(new Builder())
  const haft = (len, o = {}) => {
    const w = o.w ?? 0.0125
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.09, 0, w * 0.95, w * 1.2, 2.4], [-0.08, 0, w * 1.1, w * 1.4, 2.4], [-0.04, 0, w, w * 1.18, 2.4], [0.05, 0, w * 1.05, w * 1.25, 2.4], [len * 0.6, 0, w * 0.86, w, 2.3], [len - 0.09, 0, w * 0.8, w * 1.05, 2.4]], { mat: 'stockwood', color: o.color || '#b8854c', seg: 18 })
    b.pop()
  }
  const FORGED = { mat: 'gunmetal', color: '#46474a' }
  const poll = [[0.001, 0], [0.0118, 0], [0.0132, 0.0018], [0.0132, 0.009], [0.0102, 0.013], [0.0098, 0.022]]
  if (kind === 'hammer') {
    haft(0.35)
    b.push({ y: 0.245 })
    // the face is forward (-z), the claw behind
    b.lathe(poll, { ...BRIGHT, color: '#a2a5a7', z: -0.052, rx: PIv / 2, seg: 22 })
    loft(b, [[-0.032, 0, 0.0098, 0.0098, 2.4], [-0.018, 0, 0.0108, 0.0125, 4], [-0.012, 0, 0.0125, 0.0155, 5], [0.013, 0, 0.0125, 0.0155, 5], [0.02, 0.001, 0.0115, 0.0115, 4]], { ...FORGED, seg: 22 })
    for (const s of [-1, 1]) loft(b, [[0.018, 0.001, 0.0056, 0.0112, 3], [0.036, 0.001, 0.006, 0.0082, 3], [0.056, -0.006, 0.0062, 0.0052, 3], [0.074, -0.021, 0.0042, 0.0012, 3]], { ...FORGED, x: s * 0.0064, ry: s * 0.06, seg: 14 })
    b.box(0.016, 0.003, 0.003, { ...STEEL, y: 0.0165 })
    b.pop()
  } else if (kind === 'saw') {
    // a panel saw: closed beech handle bolted to a tapering toothed blade
    b.profile([[-0.03, -0.075], [0.03, -0.072], [0.045, -0.03], [0.042, 0.05], [0.03, 0.085], [-0.03, 0.08], [-0.04, 0.05], [-0.042, -0.03]], 0.021, { mat: 'stockwood', color: '#b0713c', bevel: 0.006, bevelSeg: 3, holes: [[[0.004, -0.044], [0.022, -0.04], [0.026, 0.02], [0.018, 0.046], [0.004, 0.04]]] })
    for (const [y, z] of [[0.066, -0.012], [0.066, 0.014], [0.05, -0.022]]) b.cyl(0.0052, 0.0052, 0.0235, { mat: 'steel', color: '#c09a52', y, z, rz: PIv / 2, seg: 14 })
    const pts = [[0.052, 0.072]]
    pts.push([0.018, 0.56], [-0.03, 0.56])
    const n = 60
    for (let i = 0; i <= n; i++) {
      const y = 0.56 - (i / n) * 0.5
      pts.push([-0.03 - (i / n) * 0.024, y], [-0.0255 - (i / n) * 0.024, y - 0.0052])
    }
    b.profile(pts, 0.0013, { ...BRIGHT, color: '#b6babc' })
  } else if (kind === 'hoe') {
    haft(1.32, { w: 0.0135 })
    b.tube([[0, 1.16, 0], [0, 1.215, 0], [0, 1.24, -0.012], [0, 1.24, -0.034]], 0.0078, { ...FORGED, seg: 12, tseg: 16 })
    b.lathe([[0.0125, 0], [0.0155, 0.002], [0.0145, 0.05], [0.0085, 0.062]], { ...FORGED, y: 1.13, seg: 18 })
    b.push({ y: 1.24, z: -0.038, rx: -0.35 })
    loft(b, [[0, 0, 0.012, 0.004, 4], [0.012, 0, 0.046, 0.0028, 5], [0.03, 0, 0.074, 0.002, 6], [0.1, 0, 0.083, 0.0012, 6], [0.118, 0, 0.083, 0.0004, 6]].map(([z, y, w, h, e]) => [z, y, w, h, e]), { ...FORGED, color: '#5e5a56', rx: PIv / 2, seg: 24, tint: (c, z) => z > 0.1 && c.lerp(new THREE.Color('#c8ccce'), 0.7) })
    b.pop()
  } else if (kind === 'axe') {
    b.push({ y: 0.02 })
    W.axe(b, [])
    b.pop()
  } else if (kind === 'shovel') {
    haft(0.98, { w: 0.0145 })
    // a D-grip at the top end would hide in the hand: the socket and blade
    b.lathe([[0.0125, 0], [0.0165, 0.002], [0.0175, 0.07], [0.0205, 0.12], [0.015, 0.14]], { ...FORGED, y: 0.79, seg: 18 })
    b.push({ y: 0.9, rx: -PIv / 2 })
    // the blade: dished, shouldered for a boot, worn bright at its point
    const pos = []
    const R = 16, K = 14
    const g = new THREE.BufferGeometry()
    const col = [], idx = []
    const c = new THREE.Color()
    for (const [sd, off] of [[1, 0.0011], [-1, -0.0011]]) for (let i = 0; i <= R; i++) for (let k = 0; k <= K; k++) {
      const t = i / R, u = (k / K) * 2 - 1
      const w = 0.098 * (t < 0.62 ? 1 : Math.sqrt(Math.max(0, 1 - ((t - 0.62) / 0.38) ** 2)) * 0.96 + 0.04)
      const x = u * w
      const dish = 0.022 * (1 - u * u) * (1 - t * 0.7) - 0.018 * t * t
      pos.push(x, -dish + off, t * 0.29)
      c.set('#5a5550').lerp(new THREE.Color('#b4b6b6'), Math.max(0, (t - 0.45) / 0.55) * 0.75)
      col.push(c.r, c.g, c.b)
      if (i < R && k < K) {
        const a = (sd > 0 ? 0 : (R + 1) * (K + 1)) + i * (K + 1) + k, d = a + K + 1
        if (sd > 0) idx.push(a, d, a + 1, a + 1, d, d + 1)
        else idx.push(a, a + 1, d, a + 1, d + 1, d)
      }
    }
    g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
    g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
    g.setAttribute('uv', new THREE.Float32BufferAttribute(pos.filter((_, i) => i % 3 !== 1).map((v) => v * 3), 2))
    g.setIndex(idx)
    g.computeVertexNormals()
    b.add(g, { mat: 'gunmetal', keepColor: true })
    for (const s of [-1, 1]) b.box(0.07, 0.004, 0.016, { ...FORGED, x: s * 0.062, y: -0.004, z: 0.001, r: 0.001 })
    b.pop()
  } else if (kind === 'wrench') {
    // a combination spanner: ring at the foot, open jaw at the head
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.07, 0, 0.0035, 0.0085, 5], [-0.04, 0, 0.0036, 0.0078, 5], [0.16, 0, 0.0036, 0.0085, 5], [0.185, 0, 0.0042, 0.013, 5]], { mat: 'chrome', color: '#b8bcc0', seg: 18 })
    b.pop()
    b.torus(0.0125, 0.0045, { mat: 'chrome', color: '#b8bcc0', y: -0.08, ry: PIv / 2, rs: 10, ts2: 24 })
    b.profile([[-0.012, 0.17], [0.012, 0.17], [0.024, 0.188], [0.026, 0.215], [0.016, 0.228], [0.008, 0.222], [0.0085, 0.2], [0, 0.192], [-0.0085, 0.2], [-0.008, 0.222], [-0.016, 0.228], [-0.026, 0.215], [-0.024, 0.188]], 0.0095, { mat: 'chrome', color: '#b8bcc0', bevel: 0.0016, bevelSeg: 2 })
  } else if (kind === 'ladle') {
    b.push({ rx: -PIv / 2 })
    loft(b, [[-0.09, 0, 0.0085, 0.0045, 2.4], [-0.07, 0, 0.0115, 0.0065, 2.4], [0.0, 0, 0.0095, 0.006, 2.4], [0.08, 0, 0.0065, 0.0045, 2.4]], { ...DWOOD, seg: 16 })
    loft(b, [[0.078, 0, 0.0058, 0.0032, 3], [0.3, 0, 0.0045, 0.0018, 3], [0.4, 0.004, 0.0058, 0.0014, 3]], { ...BRIGHT, seg: 14 })
    b.pop()
    b.tube([[0, 0.39, -0.003], [0, 0.425, -0.006], [0, 0.442, -0.012], [0, 0.44, -0.024]], 0.0028, { ...BRIGHT, seg: 8 })
    b.lathe([[0.001, 0], [0.024, 0.003], [0.041, 0.016], [0.047, 0.036], [0.0485, 0.037], [0.0455, 0.036], [0.0395, 0.018], [0.023, 0.0055], [0.001, 0.0025]], { ...BRIGHT, y: 0.42, z: -0.045, rx: -0.5, seg: 26 })
  } else if (kind === 'rifle') {
    // a training rifle stand-in
    return weaponModel('rifle')
  }
  const g = b.build({ receive: false })
  g.traverse((o) => o.isMesh && (o.castShadow = true))
  g.userData.tool = kind
  toolCache.set(kind, g)
  return g.clone()
}
