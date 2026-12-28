// The wall machines: scrap thrower, flame jet and wall mender. Each has a
// 'head' that turns and an 'arm' on the same axis, both moved by
// scenes/basedefense.js, and a 'fill' that follows the magazine.
import { seeded } from './kit.js'
import { shadeHex, scrapPile, sandbags, valveWheel, gauge, plankStack, jerrycan } from './parts.js'
import { drum } from './detail.js'

const TAU = Math.PI * 2
const IRON = { mat: 'metal', color: '#4a5056' }
const DARK = { mat: 'metal', color: '#2e3236' }
const YELLOW = { mat: 'paint', color: '#c8952c' }

// A toothed turntable the head stands on.
function turntable(b, r, y, c = '#3c4248') {
  b.cyl(r, r * 1.06, 0.12, { mat: 'metal', color: c, y, seg: 28 })
  for (let i = 0; i < 24; i++) b.box(0.05, 0.07, 0.07, { mat: 'metal', color: shadeHex(c, 0.12), x: Math.cos((i / 24) * TAU) * r * 1.05, z: Math.sin((i / 24) * TAU) * r * 1.05, y, ry: -(i / 24) * TAU })
}
function bolts(b, r, y, n = 8) {
  for (let i = 0; i < n; i++) b.cyl(0.025, 0.025, 0.03, { mat: 'chrome', color: '#9aa0a6', x: Math.cos((i / n) * TAU) * r, z: Math.sin((i / n) * TAU) * r, y, seg: 6 })
}
// A loose heap that rises and sinks with the magazine.
function heap(p, r, seed, mat, colors, n = 22) {
  const rnd = seeded(seed)
  for (let i = 0; i < n; i++) {
    const a = rnd() * TAU
    const d = Math.sqrt(rnd()) * r
    p.box(0.08 + rnd() * 0.2, 0.03 + rnd() * 0.07, 0.07 + rnd() * 0.16, { mat, color: colors[i % colors.length], x: Math.cos(a) * d, y: (1 - d / r) * 0.12 + rnd() * 0.05, z: Math.sin(a) * d, rx: (rnd() - 0.5) * 1.4, ry: rnd() * 3, rz: (rnd() - 0.5) * 1.2 })
  }
}

function scrapper(b, L, I) {
  // the bed
  if (L === 1) {
    for (const s of [-1, 1]) {
      b.box(0.16, 0.16, 1.8, { mat: 'wood', color: '#9a7a54', x: s * 0.62, y: 0.08 })
      b.box(1.5, 0.14, 0.16, { mat: 'wood', color: '#8a6c4a', y: 0.2, z: s * 0.62 })
    }
  } else {
    b.box(1.75, 0.14, 1.75, { mat: 'concrete', color: '#a8a49c', y: 0.07 })
    if (L === 3) for (const s of [-1, 1]) b.box(1.78, 0.05, 0.1, { mat: 'paint', color: '#d0a030', y: 0.15, z: s * 0.82 })
  }
  turntable(b, 0.52, 0.33)
  bolts(b, 0.4, 0.4)
  // the bin it is loaded from, the heap inside sinking as it throws
  b.at({ x: -0.72, z: -0.62 }, () => {
    const c = L === 1 ? '#7a5a40' : '#5a6650'
    for (const s of [-1, 1]) {
      b.box(0.04, 0.62, 0.56, { mat: L === 1 ? 'rust' : 'paint', color: c, x: s * 0.27, y: 0.36 })
      b.box(0.56, 0.62, 0.04, { mat: L === 1 ? 'rust' : 'paint', color: c, z: s * 0.27, y: 0.36 })
    }
    b.box(0.56, 0.04, 0.56, { ...DARK, y: 0.07 })
  })
  b.pivot('fill', { x: -0.72, y: 0.12, z: -0.62 }, (p) => {
    heap(p, 0.24, 31, 'rust', ['#a07860', '#7e858b', '#b0663c'])
    p.box(0.48, 0.05, 0.48, { mat: 'rust', color: '#6a5444', y: -0.01 })
  })
  I.anims.push({ name: 'fill', kind: 'fillY', amp: 0.48, when: 'always' })
  scrapPile(b, { x: 0.72, z: -0.7, r: 0.34, seed: 4, n: 7 })
  b.pivot('head', { y: 0.4 }, (p) => {
    const wood = L === 1
    const m = wood ? { mat: 'wood', color: '#a4835a' } : { mat: 'paint', color: L === 2 ? '#56624c' : '#48545c' }
    for (const s of [-1, 1]) {
      p.beam([s * 0.34, 0, 0.42], [s * 0.3, 0.86, 0], 0.11, 0.09, m)
      p.beam([s * 0.34, 0, -0.42], [s * 0.3, 0.86, 0], 0.11, 0.09, m)
      p.box(0.09, 0.09, 1.0, { ...m, x: s * 0.34, y: 0.04 })
      p.cyl(0.09, 0.09, 0.07, { ...DARK, x: s * 0.32, y: 0.86, rz: Math.PI / 2, seg: 14 })
      // coil springs that throw the arm
      for (let i = 0; i < 9; i++) p.torus(0.075, 0.014, { mat: 'metal', color: '#b0482c', x: s * 0.2, y: 0.18 + i * 0.055, z: 0.22, rx: Math.PI / 2 })
      p.cyl(0.02, 0.02, 0.55, { mat: 'chrome', color: '#a8aeb4', x: s * 0.2, y: 0.42, z: 0.22, seg: 8 })
    }
    p.cyl(0.05, 0.05, 0.7, { mat: 'chrome', color: '#8a9096', y: 0.86, rz: Math.PI / 2, seg: 12 })
    // the stop the arm slams into
    p.box(0.7, 0.1, 0.1, { ...m, y: 1.32, z: 0.34 })
    for (const s of [-1, 1]) p.beam([s * 0.32, 0.86, 0], [s * 0.32, 1.32, 0.34], 0.07, 0.07, m)
    p.box(0.5, 0.08, 0.05, { mat: 'rubber', color: '#1c1c1c', y: 1.33, z: 0.27 })
    // the winch that cocks it
    p.cyl(0.1, 0.1, 0.42, { mat: 'cloth', color: '#a89468', y: 0.18, z: -0.42, rz: Math.PI / 2, seg: 14 })
    if (L > 1) p.box(0.24, 0.22, 0.26, { ...YELLOW, x: 0.42, y: 0.18, z: -0.42, r: 0.02 })
    else {
      p.cyl(0.018, 0.018, 0.3, { ...DARK, x: 0.36, y: 0.28, z: -0.42, seg: 6 })
      p.cyl(0.03, 0.03, 0.16, { mat: 'wood', color: '#7a5c3c', x: 0.42, y: 0.42, z: -0.42, rz: Math.PI / 2, seg: 8 })
    }
  })
  b.pivot('arm', { y: 1.26 }, (p) => {
    const m = L === 1 ? { mat: 'wood', color: '#8a6844' } : { mat: 'paint', color: '#c08a28' }
    const len = 1.15 + L * 0.08
    p.box(0.13, 0.13, len, { ...m, z: -len / 2 + 0.1 })
    for (let i = 0; i < 4; i++) p.box(0.16, 0.16, 0.05, { ...DARK, z: -0.12 - (i * (len - 0.4)) / 3 })
    p.box(0.22, 0.2, 0.24, { ...IRON, z: 0.12 })
    // the bucket: half a drum, loaded
    p.at({ z: -len + 0.02, y: 0.08 }, () => {
      p.cyl(0.27, 0.2, 0.24, { mat: L === 1 ? 'rust' : 'paint', color: L === 1 ? '#a87850' : '#3a4248', y: 0.06, seg: 16 })
      const r = seeded(6)
      for (let i = 0; i < 12; i++) p.box(0.08 + r() * 0.16, 0.06, 0.07 + r() * 0.12, { mat: 'rust', color: ['#9a7a62', '#7a7f84', '#a8623a'][i % 3], x: (r() - 0.5) * 0.32, y: 0.2 + r() * 0.06, z: (r() - 0.5) * 0.32, rx: r(), ry: r() * 3 })
    })
  })
  I.anims.push({ name: 'head', kind: 'turret', when: 'always' }, { name: 'arm', kind: 'turret', when: 'always' })
}

function flamer(b, L, I) {
  b.box(1.75, 0.12, 1.75, { mat: 'concrete', color: '#9c968c', y: 0.06 })
  sandbags(b, { x: 0, z: 0.78, len: 1.6, rows: L > 1 ? 3 : 2, seed: 3 })
  // the tanks behind
  const red = '#a8382a'
  if (L === 1) {
    drum(b, { x: -0.52, y: 0.12, z: -0.5, color: red })
    jerrycan(b, { x: 0.66, y: 0.12, z: -0.62, ry: 0.4 })
  } else {
    b.at({ x: -0.05, y: 0.12, z: -0.56 }, () => {
      for (const s of [-1, 1]) b.box(0.1, 0.22, 0.4, { ...DARK, x: s * 0.45, y: 0.11 })
      b.cyl(0.28, 0.28, 1.3, { mat: 'paint', color: red, y: 0.46, rz: Math.PI / 2, seg: 24 })
      for (const s of [-1, 1]) b.sphere(0.28, { mat: 'paint', color: red, x: s * 0.65, y: 0.46, sx: 0.4 })
      for (const x of [-0.4, 0.4]) b.cyl(0.285, 0.285, 0.05, { mat: 'paint', color: '#e0d8c8', x, y: 0.46, rz: Math.PI / 2, seg: 24 })
    })
  }
  valveWheel(b, { x: 0.32, y: 0.62, z: -0.2, r: 0.11 })
  gauge(b, { x: 0.5, y: 0.86, z: -0.24 })
  // the feed pipe up into the column
  for (const [p, q] of [[[-0.3, 0.55, -0.4], [0, 0.55, -0.4]], [[0, 0.55, -0.4], [0, 0.55, 0]], [[0.32, 0.5, -0.24], [0.02, 0.5, -0.24]]]) b.beam(p, q, 0.05, 0.05, { mat: 'metal', color: '#b07a48', round: true })
  b.cyl(0.2, 0.26, 0.75, { ...IRON, y: 0.5, seg: 18 })
  turntable(b, 0.27, 0.88)
  // a sight tube: the fuel left in the magazine
  b.box(0.12, 0.62, 0.06, { ...DARK, x: 0.78, y: 0.46, z: -0.2 })
  b.pivot('fill', { x: 0.78, y: 0.2, z: -0.16 }, (p) => p.box(0.055, 0.52, 0.03, { mat: 'glowAmber', color: '#ffb040', y: 0.26 }))
  I.anims.push({ name: 'fill', kind: 'fill', axis: 'y', when: 'always' })
  b.pivot('head', { y: 0.95 }, (p) => {
    const c = L === 3 ? '#48545c' : '#5a5046'
    p.box(0.34, 0.3, 0.46, { mat: 'paint', color: c, y: 0.18, r: 0.03 })
    for (let i = 0; i < 4; i++) p.box(0.36, 0.02, 0.05, { ...DARK, y: 0.3, z: -0.14 + i * 0.08 })
    const n = L === 3 ? [-0.1, 0.1] : [0]
    for (const x of n) {
      p.cyl(0.05, 0.06, 0.7, { mat: 'metal', color: '#6a5c50', x, y: 0.2, z: 0.52, rx: Math.PI / 2, seg: 14 })
      // a slotted shroud, burnt blue and brown at the end
      p.cyl(0.1, 0.075, 0.24, { mat: 'metal', color: '#4a3c38', x, y: 0.2, z: 0.88, rx: Math.PI / 2, seg: 16 })
      for (let i = 0; i < 3; i++) p.torus(0.085, 0.012, { ...DARK, x, y: 0.2, z: 0.42 + i * 0.11 })
      p.box(0.03, 0.03, 0.2, { mat: 'chrome', color: '#c8a060', x: x + 0.09, y: 0.3, z: 0.86 })
      p.sphere(0.035, { mat: 'glowAmber', color: '#ff9a40', x: x + 0.09, y: 0.31, z: 0.99 })
    }
    if (L > 1) p.box(0.62, 0.5, 0.04, { mat: 'paint', color: '#5a6650', y: 0.22, z: 0.3 })
    if (L === 3) p.box(0.12, 0.1, 0.16, { mat: 'paint', color: '#1c1f22', y: 0.42, z: 0.05 })
  })
  I.anims.push({ name: 'head', kind: 'turret', when: 'always' })
  I.muzzle = { name: 'head', y: 0.2, z: 1.02 }
}

function mender(b, L, I) {
  b.box(1.75, 0.12, 1.75, { mat: L === 1 ? 'wood' : 'concrete', color: L === 1 ? '#8a6c4a' : '#a8a49c', y: 0.06 })
  // the racks of stock
  plankStack(b, { x: -0.66, y: 0.12, z: 0, len: 1.4, w: 0.34, layers: 2 + L, ry: Math.PI / 2 })
  b.at({ x: 0.66, y: 0.12 }, () => {
    for (const s of [-1, 1]) for (const t of [-1, 1]) b.box(0.04, 0.6, 0.04, { ...DARK, x: s * 0.17, y: 0.3, z: t * 0.62 })
    b.box(0.38, 0.03, 1.28, { ...IRON, y: 0.05 })
  })
  b.pivot('fill', { x: 0.66, y: 0.2, z: 0 }, (p) => {
    for (let i = 0; i < 9; i++) p.box(0.3, 0.05, 1.12 - (i % 3) * 0.05, { mat: 'metal', color: ['#9aa6ae', '#8a949c', '#a8b0b6'][i % 3], y: 0.03 + i * 0.056 })
  })
  I.anims.push({ name: 'fill', kind: 'fill', axis: 'y', when: 'always' })
  turntable(b, 0.4, 0.2)
  b.cyl(0.2, 0.28, 0.7, { ...IRON, y: 0.55, seg: 16 })
  b.pivot('head', { y: 0.9 }, (p) => {
    // a cradle with a launching rail, tipped up at the wall
    const c = L === 3 ? '#c8952c' : L === 2 ? '#b08430' : '#6a7078'
    p.box(0.46, 0.18, 0.5, { mat: 'paint', color: c, y: 0.09, r: 0.02 })
    p.at({ y: 0.28, rx: -0.42 }, () => {
      for (const s of [-1, 1]) {
        p.box(0.05, 0.1, 1.5, { mat: 'paint', color: c, x: s * 0.2, z: 0.22 })
        for (let i = 0; i < 5; i++) p.cyl(0.028, 0.028, 0.04, { mat: 'rubber', color: '#1c1c1c', x: s * 0.2, y: 0.07, z: -0.36 + i * 0.29, rz: Math.PI / 2, seg: 10 })
      }
      for (let i = 0; i < 4; i++) p.box(0.4, 0.03, 0.05, { ...DARK, y: -0.03, z: -0.36 + i * 0.38 })
      if (L > 1) p.cyl(0.06, 0.06, 0.8, { mat: 'chrome', color: '#b0b6bc', y: -0.09, z: 0.1, rx: Math.PI / 2, seg: 14 })
    })
    p.box(0.16, 0.2, 0.12, { mat: 'paint', color: '#1f2326', x: 0.3, y: 0.24, z: -0.12 })
    p.sphere(0.035, { mat: 'glowGreen', color: '#60ff90', x: 0.3, y: 0.37, z: -0.12 })
  })
  // the next piece waiting on the rail
  b.pivot('arm', { y: 1.3 }, (p) => p.box(0.3, 0.045, 0.9, { mat: L === 1 ? 'wood' : 'metal', color: L === 1 ? '#c09a68' : '#a4aeb6', z: 0.12, rx: -0.42 }))
  I.anims.push({ name: 'head', kind: 'turret', when: 'always' }, { name: 'arm', kind: 'turret', when: 'always' })
}

export const DEFENCES = { scrapper, flamer, mender }
