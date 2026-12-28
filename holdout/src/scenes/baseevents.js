// What an event looks like in the camp: the Long Haulers' lorry on the
// track, a family at the gate, the toll men's cars, a station on fire, fires
// along the wall in the fog, deer going by, lightning, falling stars. And
// what is left of the great infected, on posts either side of the gate.
import * as THREE from 'three'
import { S, bounds, makeSurvivor, hour, stationSize } from '../game/state.js'
import { eventNow, EVENTS, activeFx } from '../game/worldevents.js'
import { BOSS_KINDS, BOSSES } from '../game/bossdata.js'
import { makeSurvivorCharacter } from '../world/agents.js'
import { weaponModel, holdStyle } from '../models/weapons.js'
import { ITEMS } from '../game/data.js'
import { trophyModel } from '../models/boss.js'
import { deerModel, poseDeer } from '../models/wildlife.js'
import { vanModel, carModel } from '../models/vehicles.js'
import { Builder } from '../models/kit.js'
import { barrel, crate, tireStack } from '../models/parts.js'
import { makeFlame, dropFlame } from '../render/fx.js'
import { nightFactor } from '../render/sky.js'
import { view } from '../render/view.js'
import { soundAt } from '../world/sound.js'
import { sfx } from '../core/audio.js'
import { bus, h, rand, clamp } from '../core/util.js'

const _p = new THREE.Vector3()
const shadow = (g) => (g.traverse((o) => o.isMesh && ((o.castShadow = true), (o.receiveShadow = true))), g)
// Everything the Long Haulers own, on the roof of what they drive.
function haulerLoad() {
  const b = new Builder()
  const roof = 2.42
  // roof rack and what is roped to it
  for (const x of [-0.88, 0.88]) b.box(0.05, 0.05, 3.3, { mat: 'steel', color: '#5a5650', x, y: roof, z: -0.75 })
  for (let i = 0; i < 5; i++) b.box(1.8, 0.04, 0.05, { mat: 'steel', color: '#5a5650', y: roof, z: -2.3 + i * 0.78 })
  const lump = (x, y, z, w, hh, d, color, ry = 0) => b.box(w, hh, d, { mat: 'canvas', color, x, y: roof + y + hh / 2, z, ry, r: Math.min(w, hh, d) * 0.32, seg: 4 })
  lump(-0.35, 0.02, -1.9, 0.95, 0.5, 1.0, '#8a4a38', 0.1)
  lump(0.45, 0.02, -1.75, 0.7, 0.62, 1.2, '#5a6a4a', -0.08)
  lump(-0.3, 0.02, -0.7, 1.05, 0.44, 1.2, '#b89a5c', 0.05)
  lump(0.5, 0.02, -0.45, 0.62, 0.36, 0.9, '#46586a', 0.2)
  lump(0.05, 0.5, -1.4, 1.0, 0.36, 1.3, '#a06a4a', 0.3)
  // a mattress rolled up, a tin bath, a chair with its legs in the air
  b.cyl(0.26, 0.26, 1.7, { mat: 'cloth', color: '#d8ccb0', x: 0, y: roof + 0.62, z: -0.35, rz: Math.PI / 2, seg: 18 })
  for (const x of [-0.5, 0.5]) b.torus(0.265, 0.014, { mat: 'canvas', color: '#6a5a3a', x, y: roof + 0.62, z: -0.35, ry: Math.PI / 2, ts2: 18 })
  b.at({ x: 0.1, y: roof + 1.06, z: -1.6, rx: Math.PI, ry: 0.5 }, () => {
    b.box(0.42, 0.04, 0.42, { mat: 'wood', color: '#a87a4a' })
    for (const x of [-0.18, 0.18]) for (const z of [-0.18, 0.18]) b.cyl(0.018, 0.014, 0.44, { mat: 'wood', color: '#8a6238', x, y: -0.22, z, seg: 8 })
    for (const x of [-0.18, 0.18]) b.cyl(0.018, 0.018, 0.5, { mat: 'wood', color: '#8a6238', x, y: 0.26, z: -0.2, seg: 8 })
    for (const y of [0.24, 0.42]) b.box(0.4, 0.06, 0.02, { mat: 'wood', color: '#a87a4a', y, z: -0.2 })
  })
  b.lathe([[0.001, 0], [0.22, 0.01], [0.34, 0.2], [0.36, 0.21]], { mat: 'galv', color: '#b0b4b4', x: 0.6, y: roof + 0.68, z: -1.75, rx: 2.7, seg: 24 })
  for (const [z, s] of [[-2.1, 0.05], [-1.45, -0.05], [-0.75, 0.04], [-0.15, 0]]) b.rope([[-0.95, roof - 0.1, z], [-0.55, roof + 0.62, z + s], [0.05, roof + 0.94, z], [0.6, roof + 0.66, z - s], [0.95, roof - 0.1, z]], 0.012, { mat: 'canvas', color: '#d8c890', sag: 0, steps: 20 })
  // pots and a lantern down the side
  for (const [z, r, c] of [[-1.9, 0.12, '#3a3632'], [-1.55, 0.09, '#a85a34'], [-1.25, 0.1, '#6a6e70']]) b.at({ x: 1.06, y: 1.72, z, rz: Math.PI / 2 }, () => b.lathe([[0.001, 0], [r, 0.005], [r * 1.05, 0.09]], { mat: 'metal', color: c, seg: 18 }))
  // the awning on two poles, with the shop under it
  b.cloth(2.5, 2.9, { mat: 'canvas', color: '#a84a34', x: -2.2, y: 0, z: -0.9, corners: [1.85, 2.3, 1.85, 2.3], sag: 0.16, seed: 4 })
  for (const z of [-2.3, 0.5]) b.cyl(0.03, 0.035, 2.0, { mat: 'wood', color: '#8a6a48', x: -3.4, y: 1.0, z, seg: 8 })
  b.box(0.8, 0.05, 2.3, { mat: 'planks', color: '#a88860', x: -2.5, y: 0.8, z: -0.9 })
  for (const z of [-1.9, 0.1]) for (const x of [-2.8, -2.2]) b.box(0.05, 0.8, 0.05, { mat: 'wood', color: '#7a5c3c', x, y: 0.4, z })
  const goods = [['#c8a040', 0.13], ['#4a7a8a', 0.1], ['#a84a3a', 0.12], ['#6a8a4a', 0.09], ['#d8d0b8', 0.11], ['#5a4a6a', 0.1], ['#b87a3a', 0.12]]
  goods.forEach(([c, s], i) => (i % 2 ? b.cyl(s * 0.8, s * 0.8, s * 2.1, { mat: 'paint', color: c, x: -2.65 + (i % 3) * 0.14, y: 0.83 + s, z: -1.85 + i * 0.31, seg: 14 }) : b.box(s * 2, s * 1.6, s * 1.7, { mat: 'planks', color: c, x: -2.6 + (i % 3) * 0.12, y: 0.83 + s * 0.8, z: -1.85 + i * 0.31, ry: i * 0.7 })))
  crate(b, { x: -1.5, z: -2.3, w: 0.6, h: 0.5, d: 0.6, ry: 0.2 })
  crate(b, { x: -1.55, y: 0.5, z: -2.25, w: 0.5, h: 0.42, d: 0.5, ry: -0.2 })
  barrel(b, { x: -3.0, z: -2.7, color: '#3a5878', seed: 5 })
  tireStack(b, { x: 1.7, z: -1.6, n: 3 })
  return b.build()
}
// A camp fire's worth of flame in a drum.
function fireDrum() {
  const b = new Builder()
  b.lathe([[0.001, 0.02], [0.27, 0.02], [0.28, 0.05], [0.28, 0.82], [0.29, 0.84], [0.26, 0.84], [0.25, 0.6], [0.001, 0.58]], { mat: 'rust', color: '#8a5a40', seg: 22 })
  for (const y of [0.3, 0.56]) b.torus(0.282, 0.013, { mat: 'rust', color: '#7a4e38', y, rx: Math.PI / 2, ts2: 24 })
  for (let i = 0; i < 6; i++) b.box(0.05, 0.02, 0.09, { mat: 'glowAmber', color: '#ff9a40', x: Math.cos(i * 1.05) * 0.277, z: Math.sin(i * 1.05) * 0.277, y: 0.18, ry: -i * 1.05 + Math.PI / 2 })
  for (let i = 0; i < 4; i++) b.cyl(0.03, 0.035, 0.6, { mat: 'wood', color: '#4a3424', x: Math.cos(i * 1.7) * 0.1, z: Math.sin(i * 1.7) * 0.1, y: 0.78, rz: 0.35 * Math.cos(i * 1.7), rx: 0.35 * Math.sin(i * 1.7), seg: 7 })
  return b.build()
}
let streakGeo = null
let streakMat = null

export class CampEvents {
  constructor(base) {
    this.B = base
    this.group = null
    this.id = null
    this.t = 0
    this.bolt = 0
    this.boltT = 3
    this.flash = 0
    this.stars = []
    this.anchors = []
    this.offs = [
      bus.on('bossDown', () => this.trophies()),
      bus.on('evPick', (d) => this.picked(d)),
      bus.on('evEnd', (d) => d.kind === 'herd' && this.scatter()),
    ]
    this.trophies()
  }
  dispose() {
    for (const o of this.offs) o()
    this.clear()
  }
  gate() {
    const b = bounds()
    return { x: this.B.world.gateX(), z: b.z1, b }
  }

  // ---------------------------------------------------------------- posts by the gate
  trophies() {
    const G = this.gate()
    const T = S.trophies || {}
    const key = `${G.x}|${G.z}|${BOSS_KINDS.map((k) => T[k] || 0).join()}`
    if (key === this.troKey) return
    const fresh = this.troKey !== undefined && this.troT === T
    this.troKey = key
    this.troT = T
    if (this.tro) {
      this.B.scene.remove(this.tro)
      this.tro.traverse((o) => o.isMesh && o.geometry.dispose())
    }
    this.troLights = []
    const have = BOSS_KINDS.filter((k) => T[k])
    if (!have.length) return void (this.tro = null)
    const g = (this.tro = new THREE.Group())
    const at = [[-2.75, 2.3], [2.75, 2.1], [-2.95, 4.7], [-4.8, 2.2], [4.8, 1.9]]
    have.forEach((k, i) => {
      const m = shadow(trophyModel(k, T[k]))
      m.position.set(G.x + at[i][0], 0, G.z + at[i][1])
      m.rotation.y = at[i][0] < 0 ? 0.35 : -0.35
      m.scale.setScalar(1.3)
      m.userData.pick = { type: 'trophy', kind: k }
      m.traverse((o) => o.isMesh && (o.userData.pick = m.userData.pick))
      g.add(m)
      const L = m.userData.lights?.[0]
      if (L) this.troLights.push({ x: m.position.x + L[0], y: L[1] * 1.3 + 0.2, z: m.position.z + L[2] + 0.4, color: { matron: '#b8e060', choir: '#ffc080', cinder: '#ff7a30', bullbar: '#fff0d0' }[k] || '#ffc080', intensity: 1.1, dist: 5, flicker: k === 'choir' || k === 'cinder' })
      if (fresh) this.B.fx?.dust(_p.set(m.position.x, 0.4, m.position.z), 10)
    })
    this.B.scene.add(g)
  }

  // ---------------------------------------------------------------- what is on
  clear() {
    if (this.group) this.B.scene.remove(this.group)
    for (const c of this.people || []) c.ch.dispose()
    for (const f of this.flames || []) dropFlame(f)
    this.label?.remove()
    for (const s of this.stars) this.B.scene.remove(s.m)
    this.group?.traverse((o) => o.isMesh && !o.userData.shared && !this.herd && o.geometry.dispose())
    Object.assign(this, { group: null, id: null, people: [], flames: [], label: null, herd: null, anchors: [], stars: [], burning: null })
  }
  person(opts, x, z, ry, anim = 'idle', arm = null) {
    const s = makeSurvivor(opts)
    const ch = makeSurvivorCharacter(s)
    if (arm) ch.setWeapon(weaponModel(arm, []), holdStyle(arm, ITEMS[arm].kind))
    ch.root.position.set(x, 0, z)
    ch.root.rotation.y = ry
    ch.root.traverse((o) => o.isMesh && ((o.castShadow = true), (o.userData.pick = { type: 'event' })))
    this.group.add(ch.root)
    const P = { ch, anim, t: Math.random() * 9 }
    this.people.push(P)
    return P
  }
  tag(text, x, y, z) {
    const el = h('div.alabel.visitor', { onclick: () => this.B.game.ui?.openEvent() }, h('span.nm', text))
    this.label = view.labels.add(el, () => _p.set(x, 0, z), { offsetY: y, scene: this.B.scene })
  }
  flame(x, y, z, w, hh, i = 3, solid = false) {
    const f = makeFlame(w, hh, i, solid)
    f.position.set(x, y, z)
    this.group.add(f)
    this.flames.push(f)
    return f
  }
  start(e) {
    this.clear()
    this.id = e.id
    this.kind = e.kind
    this.look = this.lookKey(e)
    const g = (this.group = new THREE.Group())
    this.B.scene.add(g)
    const G = this.gate()
    this['on_' + e.kind]?.(e, G, g)
    // it can be clicked wherever it stands
    g.traverse((o) => o.isMesh && (o.userData.pick ||= { type: 'event' }))
  }
  lookKey(e) {
    return `${e.id}|${e.chose || ''}|${e.stage}`
  }
  on_caravan(e, G, g) {
    const lorry = new THREE.Group()
    lorry.add(shadow(vanModel({ color: '#4a7472', low: '#a88a50', seed: 23 })), shadow(haulerLoad()))
    lorry.position.set(G.x + 0.9, 0, G.z + 9.5)
    lorry.rotation.y = 0.06
    g.add(lorry)
    this.person({ age: 48, first: 'Hank' }, G.x - 0.4, G.z + 8.4, -0.4, 'idle')
    this.person({ age: 44, first: 'Rosa' }, G.x - 2.9, G.z + 8.1, 1.3, 'chat')
    this.person({ age: 11 }, G.x - 1.5, G.z + 6.3, Math.PI, 'wave')
    this.anchors = [{ x: G.x - 2.6, y: 1.45, z: G.z + 7.2, color: '#ffc070', intensity: 4, dist: 8, flicker: true, night: true }]
    this.tag('The Long Haulers', G.x, 3.7, G.z + 8.5)
  }
  on_family(e, G) {
    const x = G.x + 0.4
    this.person({ age: 41, first: 'Paul' }, x + 0.75, G.z + 5.7, Math.PI + 0.15)
    this.person({ age: 72, first: 'Edith' }, x - 0.1, G.z + 5.1, Math.PI, 'chat')
    this.person({ age: 12, first: 'Sofia' }, x - 0.85, G.z + 5.6, Math.PI - 0.2)
    this.person({ age: 8, first: 'Lucy' }, x + 0.35, G.z + 6.3, Math.PI, 'wave')
    this.tag('A family at the gate', x, 2.4, G.z + 5.7)
  }
  on_gang(e, G, g) {
    const c1 = shadow(carModel({ seed: 12, wreck: 0.35, kind: 'suv', color: '#2e3238' }))
    c1.position.set(G.x - 2.5, 0, G.z + 12.4)
    c1.rotation.y = Math.PI - 0.5
    const c2 = shadow(carModel({ seed: 31, wreck: 0.4, kind: 'pickup', color: '#6a2e26' }))
    c2.position.set(G.x + 2.6, 0, G.z + 12.8)
    c2.rotation.y = Math.PI + 0.42
    g.add(c1, c2)
    const arms = ['shotgun', 'pistol', 'bat', 'rifle', 'machete', 'revolver']
    ;[[-0.2, 7.9, 0], [-1.7, 8.9, 0.15], [1.5, 8.7, -0.1], [-3.2, 9.9, 0.2], [3.1, 10.2, -0.25], [0.7, 10.3, 0]].forEach(([dx, dz, r], i) => this.person({ age: 26 + i * 5 }, G.x + dx, G.z + dz, Math.PI + r, i === 0 ? 'chat' : i === 3 ? 'lookout' : 'idle', arms[i]))
    this.anchors = [{ x: G.x - 1.6, y: 0.9, z: G.z + 9.4, color: '#ffeccc', intensity: 6, dist: 11, night: true }, { x: G.x + 1.7, y: 0.9, z: G.z + 9.6, color: '#ffeccc', intensity: 6, dist: 11, night: true }]
    this.tag('The toll men', G.x, 3, G.z + 9)
  }
  on_fire(e, G) {
    const st = S.stations.find((s) => s.id === e.st)
    if (!st) return
    const [w, d] = stationSize(st)
    const cx = st.x + w / 2
    const cz = st.z + d / 2
    this.burning = { x: cx, z: cz, w, d }
    // a few big fires with small ones licking round them, not a neat ring
    const n = Math.round(4 + w * d * 0.55)
    for (let i = 0; i < n; i++) {
      const x = cx + rand(-0.42, 0.42) * w
      const z = cz + rand(-0.42, 0.42) * d
      const big = i % 3 === 0
      const y = big ? rand(0, 0.5) : rand(0, 1.5)
      this.flame(x, y, z, big ? rand(1.7, 2.3) : rand(0.7, 1.2), big ? rand(2.4, 3.3) : rand(0.9, 1.6), 1.55, i % 4 !== 1)
      if (big) for (const s of [-1, 1]) this.flame(x + s * rand(0.35, 0.7), y, z + rand(-0.4, 0.4), rand(0.8, 1.2), rand(1.1, 1.8), 1.55, true)
    }
    this.anchors = [{ x: cx, y: 2.4, z: cz, color: '#ff7a2c', intensity: 16, dist: 15, flicker: true }]
    this.tag('Fire!', cx, 4.2, cz)
  }
  on_fog(e, G, g) {
    if (e.chose !== 'fires') return
    const { b } = G
    const pts = [[G.x - 3.4, b.z1 - 1.8], [G.x + 3.4, b.z1 - 1.8]]
    for (const k of [0.12, 0.88]) pts.push([b.x0 + (b.x1 - b.x0) * k, b.z1 - 2.6], [b.x0 + (b.x1 - b.x0) * k, b.z0 + 2.8])
    pts.push([b.x0 + 2.8, (b.z0 + b.z1) / 2], [b.x1 - 2.8, (b.z0 + b.z1) / 2])
    for (const [x, z] of pts) {
      if (S.stations.some((s) => { const [w, d] = stationSize(s); return x > s.x - 0.3 && x < s.x + w + 0.3 && z > s.z - 0.3 && z < s.z + d + 0.3 })) continue
      const m = shadow(fireDrum())
      m.position.set(x, 0, z)
      g.add(m)
      this.flame(x, 0.72, z, 0.6, 1.15, 2.8)
      this.flame(x + 0.08, 0.7, z + 0.05, 0.42, 0.85, 2.8)
      this.anchors.push({ x, y: 1.5, z, color: '#ff9040', intensity: 6, dist: 9, flicker: true })
    }
  }
  on_herd(e, G, g) {
    this.herd = []
    const cols = ['#8a6440', '#7a5636', '#96704a']
    for (let i = 0; i < 13; i++) {
      const stag = i % 5 === 1
      const m = deerModel(cols[i % 3], stag)
      const s = i % 6 === 4 ? 0.62 : stag ? 1.12 : 0.92 + (i % 3) * 0.05
      m.scale.setScalar(s)
      g.add(m)
      this.herd.push({ m, s, x: G.x - 17 + (i % 7) * 3.1 + rand(-0.6, 0.6), z: G.z + 11.6 + (i % 4) * 1.7 + rand(-0.5, 0.5), ph: Math.random(), go: 0, gr: Math.random() > 0.5 ? 1 : 0, act: Math.random() > 0.5 ? 'graze' : 'walk', at: rand(1, 6), t: Math.random() * 20, yaw: Math.PI / 2, v: 0 })
    }
    this.tag('Deer on the road', G.x, 3, G.z + 13)
  }
  // Startled: a shot, or time to go.
  scatter() {
    if (!this.herd) return
    for (const d of this.herd) {
      d.act = 'run'
      d.at = 99
      d.go2 = Math.random() * 0.4
    }
    this.leaving = 7
  }
  picked({ kind, pick }) {
    if (kind === 'fire' && this.burning) {
      const F = this.burning
      if (pick !== 'burn') {
        for (let i = 0; i < 26; i++) this.B.fx.smoke(_p.set(F.x + rand(-0.5, 0.5) * F.w, 0.4 + Math.random() * 2, F.z + rand(-0.5, 0.5) * F.d), { size: 1.5, life: 3.4, color: '#e4e8e8', a: 0.85, vy: 1.7, spread: 0.6 })
        this.B.fx.burst(_p.set(F.x, 1.4, F.z), '#a8d0e8', 40, 4, 0.9, 3)
        soundAt(this.B, 'splash', _p.set(F.x, 1, F.z), { range: 90 })
      }
    }
    if (kind === 'herd' && pick === 'hunt') {
      const G = this.gate()
      ;[0, 0.35, 0.8].forEach((d) => setTimeout(() => soundAt(this.B, 'rifle', _p.set(G.x, 1.4, G.z), { range: 120 }), d * 1000))
    }
  }

  // ---------------------------------------------------------------- the loop
  update(dt, simDt, night) {
    this.t += dt
    this.trophies()
    const e = eventNow()
    const show = e && !S.raid
    if (!show) {
      if (this.group && !(this.leaving > 0)) this.clear()
    } else if (this.id !== e.id || this.look !== this.lookKey(e)) {
      if (this.id === e.id && !['fog'].includes(e.kind)) this.look = this.lookKey(e)
      else this.start(e)
    }
    if (this.leaving > 0) {
      this.leaving -= simDt
      if (this.leaving <= 0) this.clear()
    }
    for (const P of this.people || []) {
      P.t += dt
      const a = P.anim === 'wave' ? (Math.sin(P.t * 0.5) > 0.2 ? 'wave' : 'idle') : P.anim === 'chat' ? (Math.sin(P.t * 0.33) > -0.4 ? 'chat' : 'idle') : P.anim
      P.ch.update(dt, a, {})
    }
    if (this.burning && simDt > 0) this.burn(dt)
    if (this.herd) this.walkHerd(simDt)
    this.weather(dt, simDt, e, night)
    // a station gutted by a fire smokes until it is mended
    if (simDt > 0 && Math.random() < dt * 2) for (const st of S.stations) if (st.scorch > S.time) {
      const [w, d] = stationSize(st)
      this.B.fx.smoke(_p.set(st.x + Math.random() * w, 1.2, st.z + Math.random() * d), { size: 0.9, life: 3.2, color: '#1c1a18', a: 0.7, vy: 0.9 })
    }
  }
  burn(dt) {
    const F = this.burning
    const at = (y) => _p.set(F.x + rand(-0.5, 0.5) * F.w, y, F.z + rand(-0.5, 0.5) * F.d)
    if (Math.random() < dt * 20) this.B.fx.smoke(at(2.2), { size: 1.7, life: 4.2, color: '#0c0a0a', a: 0.95, vy: 2.3, spread: 0.5 })
    if (Math.random() < dt * 16) this.B.fx.ember(at(1.6), 0.7)
    this.crackle = (this.crackle || 0) - dt
    if (this.crackle <= 0) {
      this.crackle = rand(0.25, 0.7)
      soundAt(this.B, 'fire', at(1), { range: 40, throttle: 90, loud: 0.8, pitch: rand(0.85, 1.15) })
    }
  }
  walkHerd(dt) {
    const G = this.gate()
    for (const d of this.herd) {
      d.t += dt
      d.at -= dt
      if (d.act !== 'run' && d.at <= 0) {
        d.act = d.act === 'graze' ? 'walk' : Math.random() < 0.6 ? 'graze' : 'look'
        d.at = d.act === 'walk' ? rand(4, 9) : rand(3, 7)
      }
      if (d.go2 > 0) d.go2 -= dt
      const run = d.act === 'run' && !(d.go2 > 0)
      const goal = run ? 6.4 : d.act === 'walk' ? 0.85 : 0
      d.v += (goal - d.v) * Math.min(1, dt * (run ? 3 : 1.8))
      const want = run ? 1.25 : Math.PI / 2 + Math.sin(d.t * 0.11 + d.s * 9) * 0.3
      d.yaw += (want - d.yaw) * Math.min(1, dt * 1.5)
      d.x += Math.sin(d.yaw) * d.v * dt
      d.z = clamp(d.z + Math.cos(d.yaw) * d.v * dt, G.z + 10.6, G.z + 18)
      // round again: from the trees on one side to the trees on the other
      if (!run && d.x > G.x + 24) d.x = G.x - 24
      d.go = run ? 1 + clamp((d.v - 1.2) / 4, 0, 1) : clamp(d.v / 0.85, 0, 1)
      d.ph += (dt * d.v) / (run ? 2.6 : 1.05) / d.s
      d.gr += ((d.act === 'graze' && d.v < 0.3 ? 1 : 0) - d.gr) * Math.min(1, dt * 2.2)
      d.m.position.set(d.x, 0, d.z)
      d.m.rotation.y = d.yaw
      poseDeer(d.m, d.t, d.ph, d.go, d.gr)
      // they thin out into the trees at either end
      const edge = clamp((25 - Math.abs(d.x - G.x)) / 2.5, 0, 1)
      d.m.visible = edge > 0.02 || run
    }
  }
  weather(dt, simDt, e, night) {
    // lightning: two or three quick flashes, then the sound of it
    this.flash = Math.max(0, this.flash - dt * 5)
    if (e?.kind === 'storm' && e.stage === 'on' && simDt > 0) {
      this.boltT -= dt
      if (this.boltT <= 0) {
        this.boltT = this.bolt > 0 ? rand(0.07, 0.16) : rand(5, 13)
        if (this.bolt <= 0) {
          this.bolt = 1 + Math.floor(Math.random() * 3)
          const far = rand(0.15, 1.6)
          setTimeout(() => sfx('thunder', 900), far * 1000)
          this.near = 1 - far / 2.2
        }
        this.bolt--
        if (this.bolt > 0) this.boltT = rand(0.07, 0.16)
        this.flash = 0.5 + 0.5 * this.near
      }
      if (Math.random() < dt * 7) {
        const f = view.rig.target
        this.B.fx.debris && this.B.fx.burst(_p.set(f.x + rand(-16, 16), rand(1, 4), f.z + rand(-14, 14)), Math.random() < 0.5 ? '#6a7a3a' : '#8a6a3a', 2, 4, 1.4, 1)
      }
    }
    this.B.atmo.flash = this.flash
    // flares over the camp: the toll men want company
    if (simDt > 0 && night > 0.3 && activeFx().some((f) => f.name === 'Flares over the camp')) {
      this.flareT = (this.flareT ?? 2) - dt
      if (this.flareT <= 0 && !this.flare) {
        const G = this.gate()
        this.flare = { x: G.x + rand(-9, 9), y: 5, z: G.z + rand(-4, 12), vy: 13, t: 0 }
        soundAt(this.B, 'swing', _p.set(this.flare.x, 5, this.flare.z), { range: 120, pitch: 0.6 })
      }
    }
    const F = this.flare
    if (F) {
      F.t += dt
      F.vy = F.vy > 0 ? F.vy - 9 * dt : Math.max(-0.75, F.vy - 2 * dt)
      F.y += F.vy * dt
      this.B.fx.sparks(_p.set(F.x, F.y, F.z), 1, '#ff5a40')
      if (Math.random() < dt * 12) this.B.fx.smoke(_p.set(F.x, F.y + 0.2, F.z), { size: 0.7, life: 2.4, color: '#b86a60', a: 0.3, vy: 0.4 })
      if (F.t > 15 || F.y < 1) {
        this.flare = null
        this.flareT = rand(6, 16)
      }
    }
    // the night the stars fell
    if (e?.kind === 'stars' && night > 0.2) {
      this.starT = (this.starT ?? 0) - dt
      if (this.starT <= 0) {
        this.starT = Math.random() < 0.25 ? 0.12 : rand(0.35, 1.5)
        this.shoot()
      }
    }
    if (this.stars.length) {
      this.stars = this.stars.filter((s) => {
        s.t += dt
        const k = s.t / s.life
        if (k >= 1) return this.B.scene.remove(s.m), s.m.material.dispose(), false
        s.m.position.addScaledVector(s.v, dt)
        s.m.material.opacity = Math.sin(Math.min(1, k * 1.15) * Math.PI) * s.a
        return true
      })
    }
  }
  shoot() {
    if (!streakGeo) {
      // a tapered streak, bright at the head
      const n = 26
      const pos = []
      const col = []
      for (let i = 0; i < n; i++) {
        const a = i / n
        const b = (i + 1) / n
        const w = (k) => 0.055 * Math.pow(1 - k, 0.8)
        const c = (k) => Math.pow(1 - k, 2.2)
        for (const [k, s] of [[a, -1], [a, 1], [b, 1], [a, -1], [b, 1], [b, -1]]) {
          pos.push(s * w(k), 0, -k * 9)
          col.push(c(k), c(k), c(k))
        }
      }
      streakGeo = new THREE.BufferGeometry()
      streakGeo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
      streakGeo.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
      streakMat = new THREE.MeshBasicMaterial({ vertexColors: true, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide, fog: false })
    }
    const m = new THREE.Mesh(streakGeo, streakMat.clone())
    const fp = this.B.fpOn
    m.material.color.set(['#cfe4ff', '#ffffff', '#a8ffcc', '#ffe6b0'][Math.floor(Math.random() * 4)]).multiplyScalar(5)
    m.frustumCulled = false
    m.renderOrder = 6
    const yaw = 0.9 + rand(-0.25, 0.25)
    if (fp) {
      // seen from the ground: far off and high up
      const c = view.camera.position
      const a = Math.random() * Math.PI * 2
      m.position.set(c.x + Math.cos(a) * 110, rand(45, 95), c.z + Math.sin(a) * 110)
      m.scale.set(9, 9, 5)
      m.rotation.set(0.35, yaw, 0, 'YXZ')
    } else {
      // seen from above: streaking between you and the roofs
      const f = view.rig.target
      const D = view.rig.dist
      m.position.set(f.x + rand(-0.7, 0.5) * D, rand(0.16, 0.34) * D, f.z + rand(-0.8, 0.4) * D)
      m.scale.setScalar(D / 38)
      m.rotation.set(0.12, yaw, 0, 'YXZ')
    }
    const v = new THREE.Vector3(0, 0, fp ? 120 : 26 + Math.random() * 16).applyEuler(m.rotation)
    this.B.scene.add(m)
    this.stars.push({ m, v, t: 0, life: rand(0.55, 1.1), a: rand(0.5, 1) })
  }
  // Light for the pool the camp's lamps share.
  lights(night, out) {
    if (S.raid && !this.flare) return
    for (const a of this.anchors) if (!a.night || night > 0.2) out.push({ ...a, intensity: a.intensity * (a.night ? night : 0.45 + night * 0.55) })
    if (night > 0.25) for (const a of this.troLights || []) out.push({ ...a, intensity: a.intensity * night })
    if (this.flare) out.push({ x: this.flare.x, y: this.flare.y, z: this.flare.z, color: '#ff3a24', intensity: 26, dist: 34, flicker: true })
  }
  picks() {
    const out = []
    if (this.group && !S.raid) out.push(this.group)
    if (this.tro) out.push(this.tro)
    return out
  }
  tip(pk) {
    if (pk.type === 'trophy') return `<b>${BOSSES[pk.kind].trophy.name}</b><span>${BOSSES[pk.kind].name}, killed ${S.trophies?.[pk.kind] || 1}×</span>`
    const e = eventNow()
    return e ? `<b>${EVENTS[e.kind].name}</b><span>${e.chose && !e.offers ? 'Click to see' : 'Click to decide'}</span>` : null
  }
}
