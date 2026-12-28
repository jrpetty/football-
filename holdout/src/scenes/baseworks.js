// The camp at work, seen and heard: every stroke of a tool lands with a knock
// and a puff, presses slam, finished goods jump out of the machine and settle
// on the ground beside it, belts hand things over with a thump, and machines
// hum louder the more of them run. A station in its stride rings a note as
// it finishes each batch, so a camp running well plays itself a tune.
import * as THREE from 'three'
import { S } from '../game/state.js'
import { STATIONS } from '../game/data.js'
import { isNode, stackOf } from '../game/belts.js'
import { inStride } from '../game/output.js'
import { view } from '../render/view.js'
import { soundAt } from '../world/sound.js'
import { machineMix } from '../core/audio.js'

const _v = new THREE.Vector3()
const _w = new THREE.Vector3()
const TAU = Math.PI * 2

// What kind of noise each station makes while it runs.
const HUM = {
  generator: 'engine', boiler: 'engine', still: 'boil', digester: 'boil', chemlab: 'boil', kitchen: 'boil', forge: 'furnace', kiln: 'furnace',
  lumber: 'saw', scrapyard: 'grind', recycler: 'grind', fabricator: 'mill', assembler: 'mill', ammo: 'mill', tailor: 'mill', electronics: 'hum', research: 'hum', filter: 'water', collector: null, wind: 'wind',
}
// What a tool strikes at each station: the sound it makes and what flies off.
const STUFF = {
  forge: 'metal', weapons: 'metal', fabricator: 'metal', assembler: 'metal', ammo: 'metal', scrapyard: 'metal', recycler: 'metal',
  lumber: 'wood', kiln: 'wood', workbench: 'wood', farm: 'soil', coop: 'soil', goatpen: 'soil', kitchen: 'pot', still: 'pot', chemlab: 'pot',
}
// Soft goods land with a flump, hard ones with a clank, wood with a knock.
const LAND = { food: 'flump', cloth: 'flump', wool: 'flump', water: 'drumLand', fuel: 'drumLand', chemicals: 'drumLand', wood: 'knock', coal: 'knock', rubber: 'flump', eggs: 'knock', milk: 'drumLand' }
const landSound = (k) => LAND[k] || 'clank'
// A five-note scale, so notes that fall together always agree.
const SCALE = [1, 1.125, 1.25, 1.5, 1.6875, 2, 2.25, 2.5]

const _p = new THREE.Vector3()

export const WorksMixin = {
  // Flares go up from round the fire and burst over the camp.
  celebrate(n = 4) {
    const f = S.stations.find((x) => x.type === 'campfire')
    const x = f ? f.x + 1.5 : 56
    const z = f ? f.z + 1.5 : 54
    this.flares ??= []
    for (let i = 0; i < n; i++) {
      const a = (i / n) * Math.PI * 2
      this.flares.push({ t: -0.5 - i * 0.42, x: x + Math.cos(a) * 4, z: z + Math.sin(a) * 4, y: 0.5, vx: Math.cos(a) * 1.4, vz: Math.sin(a) * 1.4, vy: 15 + Math.random() * 3, c: ['#ffd070', '#ff8a50', '#9be06a', '#7fd0ff'][i % 4] })
    }
  },
  updateFlares(dt) {
    if (!this.flares?.length) return
    this.flares = this.flares.filter((q) => {
      const was = q.t
      q.t += dt
      if (q.t < 0) return true
      const p = _p.set(q.x, q.y, q.z)
      if (was < 0) soundAt(this, 'swing', p, { throttle: 60, range: 90, pitch: 1.6 })
      q.vy -= 9.8 * dt
      q.x += q.vx * dt
      q.y += q.vy * dt
      q.z += q.vz * dt
      for (let i = 0; i < 2; i++) this.fx.ember(p, 0.12)
      if (q.vy > 1) return true
      this.fx.starburst(p, q.c)
      soundAt(this, 'slam', p, { throttle: 60, range: 90, loud: 0.5, pitch: 1.5 })
      return false
    })
  },
  initWorks() {
    this.flyers = []
    this.mixT = 0
    this.noteI = 0
  },
  // Quieter from high up, silent when the camp isn't on screen.
  workSound(id, pos, loud = 1, pitch = 1, throttle = 45) {
    if (!this.active || S.raid) return
    const k = this.fpOn ? 1 : Math.max(0.12, Math.min(1, 1.35 - view.rig.dist / 46))
    soundAt(this, id, pos, { loud: loud * k, pitch, throttle, range: this.fpOn ? 24 : 16 + view.rig.dist * 0.8 })
  },
  workSeen(x, z) {
    return this.active && (this.fpOn || view.rig.dist < 50) && Math.hypot(x - view.rig.target.x, z - view.rig.target.z) < view.rig.dist * 0.9 + 8
  },

  // ---- a worker's stroke lands
  workBeat(w) {
    const G = w.goal
    if (!this.workSeen(w.pos.x, w.pos.z)) return
    const anim = w.anim
    const stuff = anim === 'chop' || anim === 'saw' ? 'wood' : anim === 'hoe' || anim === 'shovel' ? 'soil' : anim === 'stir' ? 'pot' : G?.st ? STUFF[G.st.type] || 'wood' : 'wood'
    const at = _v.set(w.pos.x + Math.sin(w.heading) * 0.62, w.y + (stuff === 'soil' ? 0.06 : 0.98), w.pos.z + Math.cos(w.heading) * 0.62)
    // no two strokes sound quite the same
    const p = 0.92 + Math.random() * 0.16
    if (anim === 'saw') {
      this.workSound('rasp', at, 0.5, p, 110)
      this.fx.dust(at, 1, '#e0c088')
    } else if (stuff === 'wood') {
      this.workSound(anim === 'chop' ? 'chop' : 'knock', at, 0.7, p)
      if (anim === 'chop') this.fx.burst(at, '#d0a468', 5, 2, 0.6, 1)
    } else if (stuff === 'metal') {
      this.workSound('clank', at, 0.6, p * 1.05)
      this.fx.sparks(at, 4, '#ffc860')
    } else if (stuff === 'soil') {
      this.workSound('dig', at, 0.6, p)
      this.fx.dust(at, 1, '#8a745a')
    } else this.workSound('scrape', at, 0.3, p, 220)
  },
  // ---- a machine's ram lands
  workStrike(v, name) {
    if (!this.workSeen(v.cx, v.cz)) return
    const p = v.pivots[name]
    if (!p) return
    p.getWorldPosition(_w)
    const at = _w.setY(Math.max(0.7, _w.y - 0.35))
    const hot = v.st.type === 'forge'
    this.workSound('slam', at, hot ? 0.95 : 0.7, (hot ? 0.86 : 1.05) * (0.97 + Math.random() * 0.06), 60)
    if (STUFF[v.st.type] === 'metal') this.fx.sparks(at, hot ? 9 : 4, hot ? '#ffb040' : '#ffe0a0')
    if (hot) this.fx.dust(at, 1, '#7a6a5a')
  },

  // ---- a batch is finished
  workMade(st, v, out) {
    if (!this.workSeen(v.cx, v.cz)) return
    const [k, n] = Object.entries(out)[0]
    if (k === 'cash') return
    const belted = (S.links || []).some((l) => l.from === st.id && l.res === k)
    const f = v.frontWorld()
    const top = 1.15
    const good = inStride(st)
    // what comes out is thrown clear and lands by the door; a belted good
    // drops straight into its outtake
    let to = null
    if (belted) {
      const l = S.links.find((x) => x.from === st.id && x.res === k)
      const q = this.beltViews?.get(l.id)?.path?.Q
      if (q) to = { x: q[0][0], y: q[0][1] + 0.1, z: q[0][2] }
    }
    const count = Math.min(4, Math.max(1, Math.round(n / stackOf(k))))
    for (let i = 0; i < count && this.flyers.length < 70; i++) {
      const spread = (i - (count - 1) / 2) * 0.5
      const side = f.face + Math.PI / 2
      const b = to || { x: f.x + Math.sin(side) * (spread + (Math.random() - 0.5) * 0.3) - Math.sin(f.face) * 0.35, y: 0.02, z: f.z + Math.cos(side) * (spread + (Math.random() - 0.5) * 0.3) - Math.cos(f.face) * 0.35 }
      this.flyers.push({ k, t: -i * 0.09, a: { x: v.cx + (Math.random() - 0.5) * 0.4, y: top, z: v.cz + (Math.random() - 0.5) * 0.4 }, b, up: to ? 1.0 : 1.5 + Math.random() * 0.4, T: to ? 0.55 : 0.72, spin: (Math.random() - 0.5) * 9, yaw: Math.random() * TAU, in: !!to, landed: 0, good })
    }
    this.workSound('pop', _v.set(v.cx, 1.2, v.cz), 0.55, 0.9 + Math.random() * 0.2, 70)
    if (good) {
      this.workSound('note', _v.set(v.cx, 1.2, v.cz), 0.5, SCALE[this.noteI++ % SCALE.length], 90)
      this.fx.sparks(_v.set(v.cx, 1.7, v.cz), 5, '#ffe08a')
    }
  },
  // Move the goods in the air and hand each to `put(res, pos, yaw, tilt, sx, sy)`.
  updateFlyers(dt, put) {
    const L = this.flyers
    for (let i = L.length - 1; i >= 0; i--) {
      const f = L[i]
      f.t += dt
      if (f.t < 0) continue
      const u = f.t / f.T
      if (u < 1) {
        const x = f.a.x + (f.b.x - f.a.x) * u
        const z = f.a.z + (f.b.z - f.a.z) * u
        const y = f.a.y + (f.b.y - f.a.y) * u + 4 * f.up * u * (1 - u)
        const grow = Math.min(1, 0.35 + u * 2.4)
        put(f.k, x, y, z, f.yaw + f.spin * f.t, f.spin * 0.05 * Math.sin(u * Math.PI), grow, grow * (1 + 0.12 * Math.sin(u * Math.PI)))
        continue
      }
      if (!f.landed) {
        f.landed = 1
        _v.set(f.b.x, f.b.y, f.b.z)
        this.workSound(landSound(f.k), _v, 0.5, 0.92 + Math.random() * 0.16, 60)
        if (!f.in) this.fx.dust(_v, 2, '#a8977c')
      }
      const s = f.t - f.T
      if (f.in || s > 1.6) {
        // into the hatch, or gathered up
        const k = 1 - (f.in ? s / 0.16 : (s - 1.6) / 0.28)
        if (k <= 0) L.splice(i, 1)
        else put(f.k, f.b.x, f.b.y, f.b.z, f.yaw + f.spin * f.T, 0, k, k)
        continue
      }
      // it lands heavily: squashed flat, a small hop, still
      const q = Math.exp(-s * 9)
      const hop = Math.max(0, Math.sin(Math.min(1, s / 0.22) * Math.PI)) * 0.1
      put(f.k, f.b.x, f.b.y + hop, f.b.z, f.yaw + f.spin * f.T, 0, 1 + 0.28 * q * Math.cos(s * 32), 1 - 0.34 * q * Math.cos(s * 32))
    }
  },

  // ---- belts hand goods over
  beltTook(v) {
    // loaded at the near end
    const q = v.path.Q[0]
    if (!this.workSeen(q[0], q[2])) return
    this.workSound('clack', _v.set(q[0], q[1], q[2]), 0.28, 0.95 + Math.random() * 0.1, 80)
  },
  beltGave(v) {
    const Q = v.path.Q
    const q = Q[Q.length - 1]
    v.flash = 1
    if (!this.workSeen(q[0], q[2])) return
    _v.set(q[0], q[1], q[2])
    this.workSound(landSound(v.link.res), _v, 0.42, 0.9 + Math.random() * 0.2, 60)
    const dst = S.stations.find((s) => s.id === v.link.to)
    if (dst && !isNode(dst)) this.fx.dust(_v, 1, '#a8977c')
    if (dst && inStride(dst)) this.workSound('note', _v, 0.22, SCALE[this.noteI++ % SCALE.length] * 0.5, 120)
  },

  // ---- the hum of the whole camp, a few times a second
  updateWorks(dt, simDt) {
    this.mixT -= dt
    if (this.mixT > 0) return
    this.mixT = 0.15
    const mix = {}
    if (this.active && !S.raid && simDt > 0) {
      const T = view.rig.target
      const reach = this.fpOn ? 22 : 12 + view.rig.dist * 0.7
      const high = this.fpOn ? 1 : Math.max(0.1, Math.min(1, 1.3 - view.rig.dist / 48))
      const m = view.camera.matrixWorld.elements
      const rl = Math.hypot(m[0], m[2]) || 1
      const add = (kind, x, z, g) => {
        const d = Math.hypot(x - T.x, z - T.z)
        if (d > reach) return
        const k = g * high * Math.pow(1 - d / reach, 1.4)
        const M = (mix[kind] ??= { gain: 0, pan: 0 })
        M.gain += k
        M.pan += k * Math.max(-0.8, Math.min(0.8, ((x - T.x) * m[0] + (z - T.z) * m[2]) / rl / Math.max(8, view.rig.dist * 0.5)))
      }
      for (const v of this.stationViews.values()) {
        const kind = HUM[v.st.type]
        if (kind && v.runK > 0.05) add(kind, v.cx, v.cz, v.runK)
      }
      for (const v of this.beltViews.values()) {
        if (v.state !== 'moving') continue
        const q = v.path.Q[v.path.Q.length >> 1]
        add('belt', q[0], q[2], 0.5)
      }
    }
    machineMix(mix)
  },
  // A station found its stride, or a medal was won: say so in the camp.
  strideFx(st) {
    const v = this.stationViews.get(st.id)
    if (!v || !this.workSeen(v.cx, v.cz)) return
    for (let i = 0; i < 3; i++) this.fx.sparks(_v.set(v.cx + (Math.random() - 0.5) * 1.5, 1.9, v.cz + (Math.random() - 0.5) * 1.5), 9, '#ffe08a')
    for (let i = 0; i < 4; i++) setTimeout(() => this.workSound('note', _w.set(v.cx, 1.5, v.cz), 0.8, SCALE[i * 2 - (i > 2 ? 1 : 0)], 0), i * 95)
    view.labels.float(this.scene, new THREE.Vector3(v.cx, 3, v.cz), `<b>${STATIONS[st.type].name}: in its stride</b>`, 'res')
  },
}
