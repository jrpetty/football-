// What makes a horde a night to remember. It comes in waves, each from a side
// of its own, with a breather between them to patch the wall, pick up what
// the dead were carrying and get the fallen back on their feet. Bodies pile
// up against the wall and the rest climb over them. And whoever plays has four
// things to do about it from above: a flare, the mortar, overcharged
// machines and the horn. Mixed into BaseScene (with RaidMixin, which runs the
// fight itself). `S.raid` holds the state; a friend who only watches gets it
// with every frame (raidnet.js).
import * as THREE from 'three'
import { S, NET, bounds, fenceMax, gain, canAfford, pay, canControl } from '../game/state.js'
import { POWERS, RES, zombieMix } from '../game/data.js'
import { MEND, defOf, isDefense, working } from '../game/defense.js'
import { power } from '../game/economy.js'
import { Crowd } from '../render/crowd.js'
import { THIN } from '../render/materials.js'
import { Character } from '../models/character.js'
import { zombieSpec, ZOMBIE_LOOKS } from '../world/agents.js'
import { view, groundAt } from '../render/view.js'
import { screenIs } from '../core/touch.js'
import { sfx } from '../core/audio.js'
import { setIntensity } from '../core/music.js'
import { Builder } from '../models/kit.js'
import { resIcon } from '../ui/common.js'
import { rand, pick, chance, clamp, weighted, h } from '../core/util.js'
import { callName } from '../game/deeds.js'

const SIDES = ['n', 'e', 's', 'w']
const SIDE_NAME = { n: 'north', s: 'south', e: 'east', w: 'west' }
const OVER_T = 1.5 // seconds to get over the wall
const _v = new THREE.Vector3()
const _c = new THREE.Color()
// How many of the dead can be on their feet at once: what this machine can
// draw and steer. The rest wait among the trees for room.
export const LIVE = { low: 60, medium: 90, high: 120, ultra: 150 }
export const LIVE_PHONE = { low: 40, medium: 55, high: 70, ultra: 85 }
const BODIES = { low: 24, medium: 40, high: 60, ultra: 80 }

// What a wave's dead leave behind: [goods, how many, how often]
const DROPS = [
  [{ pammo: [14, 30] }, 4],
  [{ shells: [6, 14] }, 2],
  [{ rammo: [8, 18] }, 2],
  [{ parts: [2, 5] }, 3],
  [{ scrap: [12, 26] }, 2],
  [{ meds: [1, 3] }, 2],
  [{ electronics: [1, 3] }, 1.5],
  [{ flare: [1, 2] }, 1.5],
  [{ mortar: [1, 1] }, 1],
  [{ cash: [25, 70] }, 1.5],
  [{ schematic: [1, 1] }, 0.25],
]

// How a horde of this many comes on: so many waves, each bigger than the one
// before, and where from.
export function planWaves(count, { size = 0, blood = false, finale = false } = {}) {
  let n = count < 10 ? 2 : count < 36 ? 3 : count < 90 ? 4 : 5
  if (blood) n++
  if (finale) n = 7
  const w = Array.from({ length: n }, (_, i) => 1 + (i / Math.max(1, n - 1)) * 1.4)
  const sum = w.reduce((a, b) => a + b, 0)
  const out = w.map((x) => Math.max(1, Math.floor((x / sum) * count)))
  // the odd ones out come with the last
  out[n - 1] += count - out.reduce((a, b) => a + b, 0)
  let side = pick(SIDES)
  return out.map((c, i) => {
    if (i && chance(0.55)) side = pick(SIDES.filter((s) => s !== side))
    const two = i && (size >= 2 || blood) && (i === n - 1 || chance(0.4))
    const sides = [side]
    if (two) sides.push(pick(SIDES.filter((s) => s !== side)))
    if (finale && i >= n - 2) sides.push(...SIDES.filter((s) => !sides.includes(s)).slice(0, i === n - 1 ? 2 : 1))
    return { n: Math.max(0, c), sides }
  })
}

let bagModel = null
let tubeModel = null
function models() {
  if (bagModel) return
  const g = new Builder()
  g.box(0.72, 0.34, 0.4, { mat: 'cloth', color: '#5c6a44', y: 0.19 })
  g.box(0.74, 0.06, 0.12, { mat: 'cloth', color: '#3a4430', y: 0.36 })
  for (const x of [-0.2, 0.2]) g.box(0.05, 0.36, 0.42, { mat: 'leather', color: '#2e2a22', x, y: 0.19 })
  g.box(0.3, 0.2, 0.24, { mat: 'metal', color: '#7a6a3a', x: 0.5, y: 0.1, z: 0.12, ry: 0.4 })
  bagModel = g.build({})
  const t = new Builder()
  t.box(0.8, 0.07, 0.8, { mat: 'metal', color: '#4a4e44', y: 0.05 })
  t.cyl(0.11, 0.12, 1.15, { mat: 'metal', color: '#5a6052', y: 0.62, rx: 0.32, z: 0.16, seg: 14 })
  for (const x of [-0.24, 0.24]) t.cyl(0.025, 0.025, 0.95, { mat: 'metal', color: '#3a3e36', x, y: 0.44, z: 0.42, rx: -0.34, rz: x > 0 ? 0.2 : -0.2, seg: 8 })
  for (let i = 0; i < 3; i++) t.cyl(0.08, 0.08, 0.4, { mat: 'metal', color: '#6a7050', x: -0.62 + i * 0.02, y: 0.09 + (i === 2 ? 0.15 : 0), z: -0.12 + (i % 2) * 0.18, rx: Math.PI / 2, seg: 10 })
  tubeModel = t.build({})
}

export const HordeMixin = {
  // ---------------------------------------------------------------- setting up
  liveCap() {
    const q = this.game.pipe.quality
    return (screenIs.phone ? LIVE_PHONE : LIVE)[q] ?? 90
  },
  bodyCap() {
    return Math.round((BODIES[this.game.pipe.quality] ?? 40) * (screenIs.phone ? 0.7 : 1))
  },
  crowdOf() {
    if (!this.crowd) {
      const phone = screenIs.phone
      const low = this.game.pipe.quality === 'low'
      this.crowd = new Crowd(this.scene, { max: 240, cell: phone || low ? 0.06 : 0.042, near: phone ? 8 : 12, full: phone ? 5 : low ? 6 : 12 })
    }
    return this.crowd
  },
  drawCrowd(list) {
    if (!list?.length) return void this.crowd?.rest()
    this.crowdOf().update(list, view.camera)
  },
  // How many looks each kind has in a horde: fewer where memory is short.
  looks(type) {
    return S.raid ? this.looksIn(type) : ZOMBIE_LOOKS
  },
  looksIn(type) {
    const plain = type === 'walker' || type === 'runner' || type === 'crawler'
    return screenIs.phone || this.game.pipe.quality === 'low' ? (plain ? 4 : 2) : plain ? (type === 'walker' ? 10 : 6) : 3
  },
  // In the last hour before a horde its faces are made, one every few frames,
  // so nothing stutters when they all come at once. They are kept until it
  // is over.
  warmHorde(dt) {
    const R = S.nextRaid
    const soon = S.raid || (R && R.at - S.time < 75 && R.at > S.time)
    if (!soon) {
      if (this.warm && !this.fallen?.length) {
        for (const c of this.warm.made) c.dispose()
        this.warm = null
      }
      return
    }
    if (!this.warm) {
      const todo = []
      for (const m of zombieMix(S.raid?.lvl || R.lvl || 1)) if (m.w > 0) for (let i = 0; i < Math.min(ZOMBIE_LOOKS, this.looksIn(m.t)); i++) todo.push([m.t, i])
      this.warm = { todo, made: [], t: 0 }
    }
    const W = this.warm
    if (!W.todo.length || (W.t -= dt) > 0) return
    W.t = S.raid ? 0.05 : 0.2
    const [type, i] = W.todo.shift()
    const c = new Character(zombieSpec(type, null, i))
    W.made.push(c)
    this.crowdOf().kind(c)
  },
  // A zombie leaves the scene for good.
  dropZombie(z) {
    this.crowd?.drop(z)
    z.remove()
  },
  startNight(R) {
    const r = S.raid
    r.mob = R.mob || 1
    r.plan = planWaves(R.count, { size: R.size, blood: R.blood, finale: R.finale })
    r.wave = 0
    r.phase = 'wave'
    r.due = r.plan[0].n
    r.wt = 0
    r.rest = 0
    r.sides = r.plan[0].sides
    r.side = r.sides[0]
    r.cd = {}
    r.pt = {} // powers still at work: when they end
    r.lit = []
    r.drops = []
    r.streak = 0
    r.best = 0
    r.in = 0
    this.mob = r.mob
    this.piles = []
    this.heat = 0.3
    this.streakT = 0
  },
  endNight() {
    this.cancelPower()
    for (const d of [...(this.dropViews?.values() || [])]) this.removeDrop(d)
    this.dropViews?.clear()
    this.skyFlares = []
    this.mob = 1
    if (this.tube) this.tube.visible = false
    setIntensity(0.6)
  },
  // The state of the night, for the bar at the bottom: from the fight itself,
  // or as a friend's game last told it.
  hordeState() {
    if (!S.raid) return null
    if (this.mode !== 'raid') return this.hz || null
    const r = S.raid
    if (!r.plan) return null
    return { w: r.wave + 1, n: r.plan.length, p: r.phase, r: r.rest, t: r.t, k: r.killed, cd: r.cd, pt: r.pt, lit: r.lit, drops: r.drops, s: r.streak, sides: r.sides, in: r.in }
  },
  inYard(p) {
    const b = bounds()
    return p.x > b.x0 + 1 && p.x < b.x1 && p.z > b.z0 + 1 && p.z < b.z1
  },

  // ---------------------------------------------------------------- waves
  tickNight(dt) {
    const R = S.raid
    let alive = this.zombies.reduce((n, z) => n + (!z.dead && !z.def.boss ? 1 : 0), 0)
    if (R.phase === 'wave') {
      R.wt += dt
      if (R.spawned >= R.count) R.due = 0
      const W = R.plan[R.wave]
      // they come on faster than they can be counted, as long as there is room
      const rate = W.n / clamp(3 + W.n * 0.08, 4, 14)
      R.acc += dt * rate
      const cap = this.liveCap()
      let n = 0
      while (R.acc >= 1 && R.due > 0 && alive + n < cap && n < 3) {
        R.acc -= 1
        R.due--
        n++
        this.spawnRaidZombie()
      }
      alive += n
      if (R.acc > 6) R.acc = 6
      if (R.due <= 0) {
        const last = R.wave >= R.plan.length - 1
        R.done = (R.done || 0) + dt
        // the wave has broken; or the next one has lost patience
        if (!last && (alive <= Math.max(1, Math.floor(W.n * 0.14)) || (R.done > 45 && alive <= W.n * 0.4))) this.startRest()
        else if (!last && R.done > 75) this.nextWave(true)
      }
    } else {
      R.rest -= dt
      if (R.rest <= 0) this.nextWave()
    }
    this.tickPowers(dt)
    this.tickYard(dt)
    this.tickPiles(dt)
    this.tickInside()
    if (R.streak && (this.streakT -= dt) <= 0) R.streak = 0
    this.tickHeat(dt, alive)
  },
  startRest() {
    const R = S.raid
    R.phase = 'rest'
    R.done = 0
    R.wave++
    R.sides = R.plan[R.wave].sides
    R.side = R.sides[0]
    R.rest = R.finale ? 16 : R.blood ? 17 : 20
    this.showSides()
    this.scatterDrops()
    sfx('complete')
    const where = this.sidesText()
    this.game.ui?.banner?.(`Wave ${R.wave} of ${R.plan.length} broken`, `${Math.round(R.rest)} seconds. ${R.wave === R.plan.length - 1 ? 'The last and biggest comes' : 'The next comes'} from the ${where}.`, 'good', true)
    // whoever is free runs to the side it is coming from
    this.toPosts()
  },
  sidesText(sides = S.raid?.sides || this.hz?.sides || []) {
    const n = sides.map((s) => SIDE_NAME[s])
    return n.length > 1 ? `${n.slice(0, -1).join(', ')} and ${n.at(-1)}` : n[0] || ''
  },
  nextWave(rushed = false) {
    const R = S.raid
    if (R.phase === 'wave') {
      R.wave++
      R.sides = R.plan[R.wave].sides
      R.side = R.sides[0]
      this.showSides()
      this.toPosts()
    }
    R.phase = 'wave'
    R.wt = 0
    R.done = 0
    R.acc = 0
    R.due = R.plan[R.wave].n
    this.trample()
    const last = R.wave === R.plan.length - 1
    sfx('horn2')
    this.game.ui?.banner?.(last ? 'The last wave' : `Wave ${R.wave + 1} of ${R.plan.length}`, rushed ? `They won't wait. ${R.due} more from the ${this.sidesText()}.` : `${R.due} from the ${this.sidesText()}`, 'bad', true)
    if (this.mode === 'raid' && !this.fp && !this.selectedDef && !this.aiming) {
      const f = this.sideCenter(R.side, 4)
      view.rig.focus(f.x, f.z, Math.min(view.rig.distGoal, 34))
    }
  },
  // Not waiting for them: the next wave now, and everything recharges faster.
  callWave() {
    const R = S.raid
    if (this.mode !== 'raid') return this.sendNight({ go: 1 })
    if (R?.phase !== 'rest') return
    for (const k in R.cd) R.cd[k] -= 15
    this.game.ui?.toast('Bring them on. Everything is ready 15 seconds sooner.', 'warn')
    this.nextWave()
  },
  toPosts() {
    const R = S.raid
    let i = 0
    for (const a of this.squad) {
      if (a.downed || a.tower || a.fp || a.held || a === this.selectedDef) continue
      if (a.order && a.order.type !== 'move' && a.order.type !== 'mend') continue
      const p = this.defendSpot(R.sides[i % R.sides.length], Math.floor(i / R.sides.length))
      i++
      a.post = p
      a.command({ type: this.inYard(a.pos) ? 'move' : 'go', x: p.x, z: p.z })
    }
  },

  // ---------------------------------------------------------------- the pile at the wall, and over it
  // Bodies against a section make a ramp. High enough, and they come over.
  tickPiles(dt) {
    if ((this.pileT = (this.pileT ?? 0) - dt) > 0) return
    this.pileT = 0.5
    const tiles = this.fence.tiles || []
    const n = (this.piles = new Array(tiles.length).fill(0))
    for (const z of this.zombies) if (z.dead && z.keep && z.pileAt != null) n[z.pileAt]++
    // too many bodies for this machine: the oldest sink away
    const lying = this.zombies.filter((z) => z.dead && z.keep)
    const cap = this.bodyCap()
    for (let i = 0; i < lying.length - cap; i++) this.sinkBody(lying[i])
  },
  sinkBody(z) {
    if (!z.keep) return
    z.keep = false
    z.still = false
    z.deadT = 4
  },
  // Where a body comes to rest, and what it adds to.
  layBody(z) {
    z.keep = true
    let best = -1
    let bd = 2.3
    ;(this.fence.tiles || []).forEach(([x, zz], i) => {
      const d = Math.hypot(x + 0.5 - z.pos.x, zz + 0.5 - z.pos.z)
      if (d < bd) {
        bd = d
        best = i
      }
    })
    if (best < 0 || this.inYard(z.pos)) return
    z.pileAt = best
    const n = this.piles[best] || 0
    this.piles[best] = n + 1
    z.lieY = Math.min(1.15, n * 0.13) * clamp(1.25 - bd / 2.6, 0.25, 1)
  },
  canClimb(z) {
    if (z.def.crawl || z.def.boss || z.def.scale > 1.05 || z.def.armor || z.wanderer || z.fenceIdx == null) return false
    // a taller wall takes a higher pile
    const need = 1.5 + S.fence.level * 0.8
    const press = this.zombies.filter((o) => !o.dead && !o.over && o.fenceIdx === z.fenceIdx).length
    const up = (this.piles[z.fenceIdx] || 0) + press * 0.5
    if (up < need) return false
    if (this.zombies.filter((o) => o.over && !o.dead).length >= Math.max(3, this.liveCap() * 0.1)) return false
    return chance(0.18 + Math.min(0.4, (up - need) * 0.08))
  },
  // k: 0 at the foot outside, 1 on the ground inside. The same way for the
  // dead and for whoever climbs out after what they left.
  startOver(a, i, inwards = true) {
    const t = (this.fence.tiles || [])[i]
    if (!t) return false
    const b = bounds()
    let ox = t[0] === b.x0 ? -1 : t[0] === b.x1 ? 1 : 0
    let oz = t[1] === b.z0 ? -1 : t[1] === b.z1 ? 1 : 0
    if (ox && oz) oz = 0
    const cx = t[0] + 0.5
    const cz = t[1] + 0.5
    const out = { x: cx + ox * 0.95, z: cz + oz * 0.95 }
    const inn = { x: cx - ox * 1.05, z: cz - oz * 1.05 }
    a.path = null
    a.over = { k: 0, i, from: inwards ? out : inn, to: inwards ? inn : out, y0: a.pos.y || 0, T: OVER_T * (a.faction === 'survivor' ? 0.62 : rand(0.85, 1.25)) }
    return true
  },
  poseOver(a) {
    const o = a.over
    const top = 1.1 + S.fence.level * 0.28
    // hold at the near side while climbing, over the top, drop
    const s = clamp((o.k - 0.38) / 0.36, 0, 1)
    a.pos.x = o.from.x + (o.to.x - o.from.x) * s * s * (3 - 2 * s)
    a.pos.z = o.from.z + (o.to.z - o.from.z) * s * s * (3 - 2 * s)
    a.pos.y = o.k < 0.45 ? o.y0 + (top - o.y0) * Math.sin((o.k / 0.45) * Math.PI * 0.5) : top * (1 - Math.pow(clamp((o.k - 0.62) / 0.38, 0, 1), 2))
    a.heading = Math.atan2(o.to.x - o.from.x, o.to.z - o.from.z)
  },
  overWall(a, dt) {
    const o = a.over
    o.k += dt / o.T
    if (o.k < 1) return this.poseOver(a)
    a.over = null
    a.pos.set(o.to.x, 0, o.to.z)
    this.fx.dust(a.pos, 3)
    if (a.faction === 'survivor') return
    a.fenceIdx = null
    a.climbed = true
    this.sentIn(a)
  },
  // Inside: for the nearest of us.
  sentIn(z) {
    z.state = 'chase'
    z.target = null
    z.perceive()
    if (!z.target) {
      const alive = this.squad.filter((a) => !a.downed && !a.tower)
      if (alive.length) z.target = alive.reduce((a, b) => (z.dist(a) < z.dist(b) ? a : b))
    }
    if (!z.target) z.state = 'idle'
  },
  // Knocked off the top: back where it came from.
  offWall(z) {
    const o = z.over
    z.over = null
    z.pos.set(o.from.x, 0, o.from.z)
    z.stun = 1.1
    this.fx.dust(z.pos, 3)
    this.sound('flump', z.pos, { throttle: 80 })
  },
  // How many are in among us, and the moment the last of them is not.
  tickInside() {
    const R = S.raid
    let n = 0
    for (const z of this.zombies) if (!z.dead && !z.over && this.inYard(z.pos)) n++
    if (n > (R.inMax || 0)) R.inMax = n
    if (n && !R.in) R.inMax = n
    if (!n && R.in && R.inMax >= 3) {
      this.game.ui?.toast('Pushed back! The yard is clear.', 'good')
      sfx('medal')
      for (const k in R.cd) R.cd[k] -= 8
      this.tell('back', 0, 0)
    }
    R.in = n
  },

  // ---------------------------------------------------------------- kills
  hitK(z) {
    return this.litAt(z.pos) ? 1.3 : 1
  },
  litAt(p) {
    const L = S.raid?.lit
    return !!L?.length && L.some((l) => Math.hypot(l.x - p.x, l.z - p.z) < POWERS.flare.r)
  },
  nightKill(z, from, o) {
    const R = S.raid
    if (!R?.plan) return
    // what one thin body can't hold goes on into the next
    const more = -z.hp * 0.8
    if (z.many && more > 3 && !o?.blast && !(o?.carry > 1)) {
      let next = null
      let nd = 1.7
      for (const q of this.zombies) {
        if (q.dead || !q.many) continue
        const d = z.dist(q)
        if (d < nd) {
          nd = d
          next = q
        }
      }
      next?.hurt(more, from, { ...(o || {}), carry: (o?.carry || 0) + 1 })
    }
    if (!z.def.boss) this.layBody(z)
    R.streak++
    this.streakT = 2.6
    if (R.streak > (R.best || 0)) R.best = R.streak
    if ([15, 30, 60, 100, 150].includes(R.streak)) {
      // on a roll: everything comes round sooner
      for (const k in R.cd) R.cd[k] -= 5
      sfx('levelup')
      this.game.ui?.streak?.(R.streak)
    }
  },

  // ---------------------------------------------------------------- the four powers
  powerLeft(k) {
    const H = this.hordeState()
    return H ? Math.max(0, (H.cd?.[k] || 0) - H.t) : 0
  },
  powerOn(k) {
    const H = this.hordeState()
    return !!H && (H.pt?.[k] || 0) > H.t
  },
  // why it cannot be used now, or ''
  powerWhy(k) {
    const P = POWERS[k]
    if (this.powerLeft(k) > 0) return `Ready in ${Math.ceil(this.powerLeft(k))} s`
    for (const [r, n] of Object.entries(P.cost)) if ((S.res[r] || 0) < n) return `Needs ${n} ${(RES[r].short || RES[r].name).toLowerCase()}`
    if (k === 'overcharge' && !this.machines().length) return 'Needs a turret or another machine on the wall'
    return ''
  },
  machines() {
    const p = power()
    return S.stations.filter((st) => isDefense(st) && defOf(st).kind !== 'mend' && working(st, p))
  },
  // The button or the key: straight away, or first a spot to point it at.
  pressPower(k) {
    if (!S.raid || !POWERS[k]) return
    if (this.aiming === k) return this.cancelPower()
    const why = this.powerWhy(k)
    if (why) {
      sfx('error')
      return this.game.ui?.toast(`${POWERS[k].name}: ${why.charAt(0).toLowerCase() + why.slice(1)}.`, 'bad')
    }
    if (!POWERS[k].aim) return this.usePower(k)
    // through someone's eyes: where they are looking
    if (this.fpOn) {
      const p = this.lookSpot()
      return p ? this.usePower(k, p.x, p.z) : null
    }
    this.aiming = k
    sfx('select')
    this.aimRing(k)
    const c = this.sideCenter(this.hordeState()?.sides?.[0] || 's', -2)
    this.moveAim(c.x, c.z)
    this.game.ui?.updateRaidBar?.()
  },
  lookSpot() {
    const cam = view.camera
    const d = cam.getWorldDirection(new THREE.Vector3())
    const o = cam.getWorldPosition(new THREE.Vector3())
    const flat = Math.hypot(d.x, d.z) || 1
    const far = d.y < -0.02 ? Math.min(30, (o.y / -d.y) * flat) : 30
    return { x: o.x + (d.x / flat) * Math.max(4, far), z: o.z + (d.z / flat) * Math.max(4, far) }
  },
  aimRing(k) {
    if (!this.aimMesh) {
      const g = (this.aimMesh = new THREE.Group())
      const ring = new THREE.Mesh(new THREE.RingGeometry(0.955, 1, 64), new THREE.MeshBasicMaterial({ transparent: true, opacity: 0.95, depthWrite: false, depthTest: false }))
      const fill = new THREE.Mesh(new THREE.CircleGeometry(0.955, 64), new THREE.MeshBasicMaterial({ transparent: true, opacity: 0.16, depthWrite: false, depthTest: false }))
      const dot = new THREE.Mesh(new THREE.CircleGeometry(0.06, 24), ring.material)
      g.add(ring, fill, dot)
      g.rotation.x = -Math.PI / 2
      g.renderOrder = 7
      g.traverse((o) => (o.renderOrder = 7))
      this.scene.add(g)
    }
    const c = k === 'mortar' ? '#ff5a30' : '#ffc890'
    for (const m of this.aimMesh.children) m.material.color.set(c).multiplyScalar(k === 'mortar' ? 1.8 : 1.1)
    this.aimMesh.scale.setScalar(POWERS[k].r + (k === 'mortar' ? 0.8 : 0))
    this.aimMesh.visible = true
  },
  moveAim(x, z) {
    this.aimMesh?.position.set(x, 0.1, z)
  },
  cancelPower() {
    this.aiming = null
    if (this.aimMesh) this.aimMesh.visible = false
    this.game.ui?.updateRaidBar?.()
  },
  aimTap(x, y, e) {
    if (e.button === 2) return this.cancelPower()
    const p = groundAt(x, y)
    if (!p) return
    const k = this.aiming
    this.cancelPower()
    this.usePower(k, p.x, p.z)
  },
  sendNight(m) {
    const net = this.game.net
    net?.c.send({ t: 'rcmd', ...m }, net.hostPeer)
  },
  usePower(k, x = 0, z = 0) {
    if (this.mode !== 'raid') return this.sendNight({ pw: k, x: Math.round(x * 10) / 10, z: Math.round(z * 10) / 10 })
    this.firePower(k, x, z)
  },
  // Here is where it happens (the game that runs the fight).
  firePower(k, x, z, who = null) {
    const P = POWERS[k]
    const R = S.raid
    if (!P || !R?.plan || this.mode !== 'raid' || this.powerWhy(k)) return false
    if (P.aim) {
      if (!Number.isFinite(x) || !Number.isFinite(z)) return false
      const b = bounds()
      x = clamp(x, b.x0 - 24, b.x1 + 25)
      z = clamp(z, b.z0 - 24, b.z1 + 25)
    }
    if (!canAfford(P.cost)) return false
    pay(P.cost)
    R.cd[k] = R.t + P.cd
    if (P.dur) R.pt[k] = R.t + P.dur
    R.used = (R.used || 0) + 1
    if (k === 'flare') {
      R.lit.push({ x: Math.round(x * 10) / 10, z: Math.round(z * 10) / 10, end: R.t + P.dur })
      this.flareFx(x, z)
    } else if (k === 'mortar') this.mortar(x, z, true)
    else if (k === 'overcharge') this.overFx()
    else if (k === 'rally') this.rally()
    this.tell(k, x, z)
    if (who) this.game.ui?.toast(`${S.mp?.players?.[who]?.name || 'A friend'}: ${P.name.toLowerCase()}!`, 'story')
    this.game.ui?.updateRaidBar?.()
    return true
  },
  tickPowers(dt) {
    const R = S.raid
    if (R.lit.length) R.lit = R.lit.filter((l) => l.end > R.t)
    if (R.lit.length) for (const z of this.zombies) if (!z.dead && !z.def.boss && this.litAt(z.pos)) z.slow = 0.4
    const on = this.powerOn('rally')
    if (on) for (const a of this.squad) if (!a.downed) a.cool -= dt * 0.5
    if (on !== this.rallied) {
      this.rallied = on
      for (const a of this.squad) a.speed = a.st.speed * (on ? 1.4 : 1)
    }
  },
  rally() {
    const R = S.raid
    for (const a of this.squad) {
      if (a.downed) {
        a.revive(0.4)
        view.labels.float(this.scene, a.chestPos(2), 'Back on their feet', 'good')
      } else a.hp = Math.min(a.maxHp, a.hp + a.maxHp * 0.2)
      if (!a.tower && !a.fp) a.held = false
      if (!a.tower && !a.fp && a.order?.type !== 'attack') a.order = null
    }
    this.toPosts()
    // and out with whoever got in
    for (const z of this.zombies) {
      if (z.dead || z.def.boss) continue
      if (z.over) this.offWall(z)
      else if (this.inYard(z.pos)) {
        z.stun = Math.max(z.stun, 2)
        const near = this.squad.filter((a) => !a.downed).sort((a, b) => z.dist(a) - z.dist(b))[0]
        if (!near) continue
        const d = z.dist(near) || 1
        const nx = z.pos.x + ((z.pos.x - near.pos.x) / d) * 1.6
        const nz = z.pos.z + ((z.pos.z - near.pos.z) / d) * 1.6
        if (this.grid.open(Math.floor(nx), Math.floor(nz))) z.pos.set(nx, 0, nz)
      }
    }
    this.rallyFx()
    R.pt.rally = R.t + POWERS.rally.dur
  },
  rallyFx() {
    sfx('horn')
    const b = bounds()
    const c = { x: (b.x0 + b.x1 + 1) / 2, z: (b.z0 + b.z1 + 1) / 2 }
    for (let i = 0; i < 3; i++) setTimeout(() => S.raid && this.fx.ring(c, '#ffd070', 14 + i * 10), i * 160)
    for (const a of this.squad) this.fx.ring(a.pos, '#ffd070', 2.2)
  },
  overFx() {
    sfx('rack')
    sfx('unlock')
    for (const t of this.defViews()) {
      _v.set(t.view.cx, 1.6, t.view.cz)
      this.fx.sparks(_v, 18, '#7ad0ff')
      this.fx.ring(_v, '#7ad0ff', 3)
    }
  },

  // ---- the mortar
  // It stands in the middle of the yard on horde nights.
  mortarSpot() {
    if (!this.tubeAt || this.tubeAt.key !== S.fence.hp.length) {
      const b = bounds()
      const n = this.grid.nearestOpen((b.x0 + b.x1) / 2, (b.z0 + b.z1) / 2, 14)
      this.tubeAt = { key: S.fence.hp.length, x: (n?.x ?? b.x0 + 4) + 0.5, z: (n?.z ?? b.z0 + 4) + 0.5 }
    }
    models()
    if (!this.tube) {
      this.tube = tubeModel.clone()
      this.scene.add(this.tube)
    }
    this.tube.visible = true
    this.tube.position.set(this.tubeAt.x, 0, this.tubeAt.z)
    return this.tubeAt
  },
  mortar(x, z, real) {
    const from = this.mortarSpot()
    this.tube.rotation.y = Math.atan2(x - from.x, z - from.z)
    for (let i = 0; i < 3; i++) {
      const a = Math.random() * 6.28
      const d = i ? rand(0.7, 1.8) : 0
      const to = new THREE.Vector3(x + Math.cos(a) * d, 0.1, z + Math.sin(a) * d)
      setTimeout(() => {
        if (!S.raid) return
        const at = new THREE.Vector3(from.x, 1.1, from.z)
        this.fx.muzzle(at)
        this.fx.smoke(at, { size: 1.4, life: 1.6, color: '#b8b2a4', a: 0.5 })
        this.sound('thump', at, { throttle: 0, range: 90 })
        const T = 1.25 + Math.hypot(to.x - at.x, to.z - at.z) * 0.012
        this.throwShot('mortar', at, to, T, 15, () => this.mortarHit(to, real))
      }, i * 260)
    }
  },
  mortarHit(to, real) {
    const r = POWERS.mortar.r
    this.fx.explosion(to, 3.2)
    this.sound('boom', to, { throttle: 60, range: 90, loud: 1.2 })
    if (this.nearCamera(to)) view.rig.shake = Math.max(view.rig.shake || 0, 0.8)
    this.blast = { x: to.x, z: to.z, r, p: 7, at: performance.now() }
    if (!real) return
    let n = 0
    for (const z of this.zombies) {
      const d = Math.hypot(z.pos.x - to.x, z.pos.z - to.z)
      if (d > r + 0.4) continue
      if (z.dead) {
        // the ones already down go up again, and that is the end of the pile
        if (z.def.boss || !z.keep || z.fly) continue
        z.still = false
        z.lieY = 0
        z.pileAt = null
        const p = 5 * (1.2 - d / (r * 1.3))
        z.throwBody(((z.pos.x - to.x) / (d || 1)) * p, p, ((z.pos.z - to.z) / (d || 1)) * p)
        z.deadT = 0.8
        setTimeout(() => z.dead && this.sinkBody(z), 1500)
        continue
      }
      z.hurt((z.def.boss ? 70 : 130) * (1 - (0.55 * d) / r), null, { blast: this.blast, knock: 1 })
      if (z.dead) n++
    }
    for (const a of this.squad) {
      if (a.downed || a.tower || a.fp) continue
      const d = Math.hypot(a.pos.x - to.x, a.pos.z - to.z)
      if (d < r * 0.7) a.hurt(14, null)
    }
    S.raid.boom = (S.raid.boom || 0) + n
    // a good one is worth seeing properly
    const now = performance.now()
    if (n >= 6 && now - (this.slowAt || 0) > 15000) {
      this.slowAt = now
      this.game.slowmo = Math.max(this.game.slowmo || 0, 0.55)
    }
    if (n >= 4) view.labels.float(this.scene, new THREE.Vector3(to.x, 2.4, to.z), `${n} at once`, 'dmg big')
  },

  // ---- the flare
  flareFx(x, z) {
    const from = this.mortarSpot()
    this.sound('thump', new THREE.Vector3(from.x, 1, from.z), { throttle: 0, pitch: 1.5, range: 70 })
    ;(this.skyFlares ??= []).push({ x, z, t: 0, from: { x: from.x, z: from.z } })
  },
  tickSkyFlares(dt) {
    if (!this.skyFlares?.length) return
    this.skyFlares = this.skyFlares.filter((f) => {
      f.t += dt
      const life = POWERS.flare.dur
      if (f.t < 0.8) {
        const k = f.t / 0.8
        _v.set(f.from.x + (f.x - f.from.x) * k, 1 + 13 * Math.sin(k * Math.PI * 0.5), f.from.z + (f.z - f.from.z) * k)
        this.fx.ember(_v, 0.1)
        this.fx.smoke(_v, { size: 0.3, life: 1.4, a: 0.3 })
        return true
      }
      if (!f.lit) {
        f.lit = true
        this.fx.starburst(_v.set(f.x, 14, f.z), '#ffb48a')
        this.sound('pop', _v, { throttle: 0, range: 90 })
      }
      // down on its parachute, spitting
      f.y = 14 - (f.t / life) * 8
      f.px = f.x + Math.sin(f.t * 0.6) * 0.9
      this.fx.glow.spawn({ x: f.px, y: f.y, z: f.z, vx: 0, vy: 0, vz: 0, life: 0.12, age: 0, s0: 2.2, s1: 1.6, a: 0.9, c0: _c.set('#ffb890').multiplyScalar(4).clone(), fadeIn: 0.01 })
      if (Math.random() < dt * 22) this.fx.ember(_v.set(f.px, f.y, f.z), 0.2)
      if (Math.random() < dt * 9) this.fx.smoke(_v.set(f.px, f.y + 0.4, f.z), { size: 0.7, life: 3, color: '#c8b8b0', a: 0.28 })
      if (f.t > life) return false
      return true
    })
  },
  nightLights(anchors) {
    for (const f of this.skyFlares || []) {
      if (!f.lit) continue
      const k = clamp((POWERS.flare.dur - f.t) / 2, 0, 1)
      anchors.push({ x: f.px, y: Math.max(5, f.y * 0.62), z: f.z, color: '#ffa078', intensity: 46 * k, dist: 26, flicker: true })
    }
  },

  // ---------------------------------------------------------------- work at the wall
  // Between the waves everyone without an order patches the wall nearest to
  // them, and the fallen are helped up.
  tickYard(dt) {
    const R = S.raid
    if ((this.yardT = (this.yardT ?? 0) - dt) > 0) return
    this.yardT = 0.6
    const resting = R.phase === 'rest'
    const free = this.squad.filter((a) => !a.downed && !a.tower && !a.fp && !a.over && !a.order && a !== this.selectedDef)
    // the dead are out of reach of whoever stands idle: closer, then
    if (!resting)
      for (const a of free) {
        if (a.target || a.held || !this.inYard(a.pos) || (a.idleT = (a.idleT || 0) + 0.6) < 2) continue
        a.idleT = 0
        let z = null
        let zd = 1e9
        for (const q of this.zombies) {
          if (q.dead || q.over || (q.path && !this.inYard(q.pos))) continue
          // not everyone after the same one
          const d = a.dist(q) + this.squad.reduce((n, f) => n + (f !== a && f.order?.type === 'move' && f.order.near === q ? 5 : 0), 0)
          if (d < zd) {
            zd = d
            z = q
          }
        }
        if (!z) continue
        const b = bounds()
        // a bat has to be right at the planks, a gun a step back from them
        const k = a.hasAmmo() && a.st.range > 3 ? 3 : 1.5
        const n = this.grid.nearestOpen(clamp(z.pos.x + rand(-0.8, 0.8), b.x0 + k, b.x1 + 1 - k), clamp(z.pos.z + rand(-0.8, 0.8), b.z0 + k, b.z1 + 1 - k), 5)
        if (n) a.command({ type: 'move', x: n.x + 0.5, z: n.z + 0.5, near: z })
      }
    // nobody stays outside without a reason
    for (const a of this.squad) if (!a.downed && !a.tower && !a.fp && !a.over && !a.order && !this.inYard(a.pos)) this.comeIn(a)
    if (!resting || R.rest < 3) return
    for (const d of this.squad) {
      if (!d.downed || this.squad.some((a) => a.order?.type === 'revive' && a.order.a === d)) continue
      free.sort((a, b) => a.dist(d) - b.dist(d))
      free.shift()?.command({ type: 'revive', a: d })
    }
    const mx = fenceMax()
    const taken = new Set(this.squad.map((a) => (a.order?.type === 'mend' ? a.order.i : -1)))
    const sore = (this.fence.tiles || []).map((t, i) => ({ t, i, hp: S.fence.hp[i] ?? mx })).filter((q) => q.hp < mx * 0.95 && !taken.has(q.i))
    for (const a of free) {
      let best = null
      let bs = 1e9
      for (const q of sore) {
        // holes first, then whatever is close
        const s = Math.hypot(q.t[0] + 0.5 - a.pos.x, q.t[1] + 0.5 - a.pos.z) + (q.hp <= 0 ? -10 : (q.hp / mx) * 8)
        if (s < bs && !q.gone) {
          bs = s
          best = q
        }
      }
      if (!best) break
      best.gone = true
      a.post ??= { x: a.anchor.x, z: a.anchor.z }
      a.command({ type: 'mend', i: best.i, auto: true })
    }
  },
  comeIn(a) {
    const p = a.post || this.defendSpot(S.raid.side, 0)
    a.command({ type: 'go', x: p.x, z: p.z })
  },
  // Which side of the wall a section's inner face is.
  innerSpot(i, out = false) {
    const t = (this.fence.tiles || [])[i]
    if (!t) return null
    const b = bounds()
    const ox = t[0] === b.x0 ? -1 : t[0] === b.x1 ? 1 : 0
    const oz = t[1] === b.z0 ? -1 : t[1] === b.z1 ? 1 : 0
    const k = out ? 0.95 : -1.05
    return { x: t[0] + 0.5 + ox * k, z: t[1] + 0.5 + (ox ? 0 : oz) * k }
  },
  nearTile(p) {
    let best = -1
    let bd = 1e9
    const b = bounds()
    ;(this.fence.tiles || []).forEach(([x, z], i) => {
      const corner = (x === b.x0 || x === b.x1) && (z === b.z0 || z === b.z1)
      const d = Math.hypot(x + 0.5 - p.x, z + 0.5 - p.z)
      if (!corner && d < bd) {
        bd = d
        best = i
      }
    })
    return best
  },
  // Walk to p, over the wall if it is in between. True once there.
  crossTo(a, o, p, dt) {
    const inA = this.inYard(a.pos)
    if (inA !== this.inYard(p)) {
      if (o.via == null) {
        // the section nearest to where it is needed
        o.via = this.nearTile(inA ? p : a.pos)
        o.walk = null
      }
      const s = this.innerSpot(o.via, !inA)
      if (Math.hypot(s.x - a.pos.x, s.z - a.pos.z) < 0.45) {
        this.startOver(a, o.via, !inA)
        this.sound('climb', a.pos, { throttle: 100 })
        o.via = null
        return false
      }
      this.walkTo(a, o, s, dt)
      return false
    }
    o.via = null
    if (Math.hypot(p.x - a.pos.x, p.z - a.pos.z) < 0.6) return true
    return this.walkTo(a, o, p, dt)
  },
  walkTo(a, o, p, dt) {
    if (!o.walk || o.walk.x !== p.x || o.walk.z !== p.z || !a.path) {
      if ((o.tries = (o.tries || 0) + 1) > 12) {
        a.order = null
        return false
      }
      o.walk = { x: p.x, z: p.z }
      if (!a.moveTo(p.x, p.z)) return Math.hypot(p.x - a.pos.x, p.z - a.pos.z) < 1.4
    }
    a.step(dt, 1.15)
    return Math.hypot(p.x - a.pos.x, p.z - a.pos.z) < 0.6
  },
  // One frame of an order at the wall. Returns how the body moves.
  yardWork(a, o, dt) {
    const wasOver = !!a.over
    if (a.over) this.overWall(a, dt)
    if (a.over || wasOver) {
      a.path = null
      return 'climb'
    }
    a.speed = a.st.speed * (this.rallied ? 1.4 : 1)
    if (o.type === 'go') {
      if (this.crossTo(a, o, o, dt)) {
        a.order = null
        a.path = null
        a.anchor = { x: o.x, z: o.z }
      }
      return 'run'
    }
    if (o.type === 'grab') {
      const d = S.raid.drops.find((q) => q.id === o.id)
      if (!d) {
        this.comeIn(a)
        return 'run'
      }
      if (!this.crossTo(a, o, d, dt)) return a.over ? 'climb' : 'run'
      a.path = null
      a.face(d.x, d.z, dt)
      o.t = (o.t || 0) + dt
      a.showProg(o.t / 0.7)
      if (o.t >= 0.7) {
        a.showProg(null)
        this.takeDrop(d)
        this.comeIn(a)
      }
      return 'search'
    }
    // mending
    const mx = fenceMax()
    const hp = S.fence.hp[o.i] ?? mx
    const spot = this.innerSpot(o.i)
    if (!spot || hp >= mx - 0.5 || (o.auto && S.raid.phase !== 'rest')) return this.mended(a)
    if (!this.crossTo(a, o, spot, dt)) return 'run'
    a.path = null
    const t = this.fence.tiles[o.i]
    a.face(t[0] + 0.5, t[1] + 0.5, dt)
    o.t = (o.t || 0) + dt * (a.st.build || 1)
    a.showProg(hp / mx)
    if (o.t >= 0.55) {
      o.t -= 0.55
      const k = ['wood', 'metal', 'plates'].find((r) => (S.res[r] || 0) >= 1)
      // with nothing in the stores, what lies about has to do
      const add = (k ? MEND[k] : 5) * (1 + (a.data.skills?.build || 1) * 0.08)
      if (k) S.res[k] -= k === 'wood' ? 1 : 0.6
      S.fence.hp[o.i] = Math.min(mx, hp + add)
      S.raid.mended = (S.raid.mended || 0) + add
      _v.set(t[0] + 0.5, 1, t[1] + 0.5)
      this.fx.burst(_v, '#a8845a', 3, 1.4, 0.5, 1.6, 0.6)
      this.sound(k === 'metal' || k === 'plates' ? 'clank' : 'knock', a.pos, { throttle: 70 })
      if ((hp <= 0) !== (S.fence.hp[o.i] <= 0) || hp < mx * 0.5 !== S.fence.hp[o.i] < mx * 0.5) this.fence.refresh()
    }
    return 'hammer'
  },
  mended(a) {
    a.showProg(null)
    a.order = null
    const p = a.post
    if (p && Math.hypot(p.x - a.pos.x, p.z - a.pos.z) > 1) a.command({ type: 'move', x: p.x, z: p.z })
    return 'idle'
  },

  // ---------------------------------------------------------------- what they drop
  scatterDrops() {
    const R = S.raid
    const was = R.plan[R.wave - 1]
    const lvl = R.lvl || 1
    const n = clamp(1 + Math.floor(was.n / 14) + (chance(0.4) ? 1 : 0), 1, 4)
    const bodies = this.zombies.filter((z) => z.dead && !this.inYard(z.pos))
    for (let i = 0; i < n; i++) {
      const body = bodies.length ? pick(bodies) : null
      const c = this.sideCenter(pick(was.sides), -rand(2, 5))
      const p = this.grid.nearestOpen((body?.pos.x ?? c.x) + rand(-1.5, 1.5), (body?.pos.z ?? c.z) + rand(-1.5, 1.5), 5)
      if (!p || this.inYard({ x: p.x + 0.5, z: p.z + 0.5 })) continue
      const [table] = weighted(DROPS.map((d) => ({ d, w: d[1] }))).d
      const [res, [lo, hi]] = Object.entries(table)[0]
      const k = hi > 3 ? 1 + lvl * 0.25 : 1
      R.drops.push({ id: (this.dropId = (this.dropId || 0) + 1), x: p.x + 0.5, z: p.z + 0.5, res, n: Math.round(rand(lo, hi) * k) })
    }
  },
  // The next wave walks over whatever was left.
  trample() {
    const R = S.raid
    if (!R.drops.length) return
    // not what someone is already bending down for
    R.drops = R.drops.filter((d) => this.squad.some((a) => a.order?.type === 'grab' && a.order.id === d.id && a.dist({ pos: d }) < 4))
  },
  takeDrop(d) {
    const R = S.raid
    R.drops = R.drops.filter((q) => q !== d)
    const over = gain({ [d.res]: d.n })
    const got = Math.floor(d.n - (over[d.res] || 0))
    if (got) (R.got ??= {})[d.res] = (R.got[d.res] || 0) + got
    sfx('loot')
    view.labels.float(this.scene, new THREE.Vector3(d.x, 1.4, d.z), `<i class="ri" style="--c:${RES[d.res].color}">${resIcon(d.res)}</i>${got ? `+${got}` : 'Stores are full'}`, got ? 'good' : 'warn')
    this.tell('took', d.x, d.z)
  },
  // Send someone for it: whoever is chosen, or the nearest with free hands.
  sendFor(id) {
    const d = (this.hordeState()?.drops || []).find((q) => q.id === id)
    if (!d) return
    const able = (a) => a && !a.downed && !a.tower && !a.fp && !a.over && (NET.role === 'solo' || !S.mp || canControl(a.data))
    const a = able(this.selectedDef) ? this.selectedDef : this.squad.filter((x) => able(x) && x.order?.type !== 'grab').sort((p, q) => p.dist({ pos: d }) - q.dist({ pos: d }))[0]
    if (!a) return this.game.ui?.toast('Nobody has their hands free.', 'bad')
    sfx('move')
    if (this.mode !== 'raid') return this.sendNight({ sid: a.data.id, grab: id })
    this.goFor(a, id)
  },
  goFor(a, id) {
    a.post ??= { x: a.anchor.x, z: a.anchor.z }
    a.command({ type: 'grab', id })
    this.game.ui?.toast(`${callName(a.data)} goes over the wall for it.`)
  },
  sendMend(i) {
    const able = (a) => a && !a.downed && !a.tower && !a.fp && !a.over && (NET.role === 'solo' || !S.mp || canControl(a.data))
    const t = this.fence.tiles?.[i]
    if (!t) return
    const p = { pos: { x: t[0] + 0.5, z: t[1] + 0.5 } }
    const a = able(this.selectedDef) ? this.selectedDef : this.squad.filter((x) => able(x) && !x.order).sort((q, r) => q.dist(p) - r.dist(p))[0]
    if (!a) return false
    sfx('move')
    if (this.mode !== 'raid') this.sendNight({ sid: a.data.id, mend: i })
    else this.mendAt(a, i)
    return true
  },
  mendAt(a, i) {
    a.post ??= { x: a.anchor.x, z: a.anchor.z }
    a.command({ type: 'mend', i })
  },
  // A tap on the ground that means something of its own. True if it did.
  nightTap(p) {
    const H = this.hordeState()
    const d = (H?.drops || []).find((q) => Math.hypot(q.x - p.x, q.z - p.z) < 1.1)
    if (d) return this.sendFor(d.id), true
    const i = this.nearTile(p)
    const t = this.fence.tiles?.[i]
    if (t && Math.hypot(t[0] + 0.5 - p.x, t[1] + 0.5 - p.z) < 0.75 && (S.fence.hp[i] ?? 1e9) < fenceMax() * 0.95) return this.sendMend(i)
    return false
  },
  // Bags on the ground, with what is in them over their heads.
  tickDrops(dt, list) {
    const V = (this.dropViews ??= new Map())
    const want = new Set(list.map((d) => d.id))
    for (const [id, v] of V) {
      if (want.has(id)) continue
      v.gone = (v.gone || 0) + dt * 3
      v.m.scale.setScalar(Math.max(0.01, 1 - v.gone))
      if (v.gone >= 1) {
        this.removeDrop(v)
        V.delete(id)
      } else if (v.label) {
        v.label.remove()
        v.label = null
      }
    }
    for (const d of list) {
      let v = V.get(d.id)
      if (!v) {
        models()
        const m = bagModel.clone()
        m.position.set(d.x, 0, d.z)
        m.rotation.y = (d.id * 2.4) % 6.28
        this.scene.add(m)
        const el = h('button.alabel.drop', { 'data-tip': `Send someone over the wall for it before the next wave`, onclick: () => this.sendFor(d.id), style: { '--c': RES[d.res].color } }, h('i.ic', { html: resIcon(d.res) }), `${d.n}`)
        v = { m, t: 0, label: view.labels.add(el, () => new THREE.Vector3(d.x, 0.9, d.z), { offsetY: 0.4, scene: this.scene }) }
        V.set(d.id, v)
      }
      v.t += dt
      v.m.position.y = Math.max(0, 1 - v.t * 3) * 0.8
      if (Math.random() < dt * 5) this.fx.glow.spawn({ x: d.x + rand(-0.3, 0.3), y: 0.4, z: d.z + rand(-0.3, 0.3), vx: 0, vy: 0.9, vz: 0, life: 1.1, age: 0, s0: 0.09, s1: 0.02, a: 1, c0: new THREE.Color(RES[d.res].color).multiplyScalar(3), fadeIn: 0.1 })
    }
  },
  removeDrop(v) {
    this.scene.remove(v.m)
    v.label?.remove()
  },

  // ---------------------------------------------------------------- telling friends, and the feel of it
  // Things that happen once, for the next frame to whoever watches.
  tell(k, x, z) {
    const net = this.game.net
    if (!net || (!net.captain && !net.peers?.size)) return
    ;(this.nightOut ??= []).push([k, Math.round(x * 10) / 10, Math.round(z * 10) / 10])
  },
  nightFrame() {
    const H = this.hordeState()
    if (!H) return null
    const r1 = (v) => Math.round(v * 10) / 10
    const e = this.nightOut?.splice(0) || []
    return { ...H, r: r1(H.r), t: r1(H.t), cd: Object.fromEntries(Object.entries(H.cd).map(([k, v]) => [k, r1(v)])), pt: Object.fromEntries(Object.entries(H.pt).map(([k, v]) => [k, r1(v)])), e }
  },
  mirrorNight(m) {
    if (!m || typeof m !== 'object') return
    const was = this.hz
    this.hz = m
    for (const [k, x, z] of Array.isArray(m.e) ? m.e.slice(0, 20) : []) {
      if (k === 'flare') this.flareFx(x, z)
      else if (k === 'mortar') this.mortar(x, z, false)
      else if (k === 'overcharge') this.overFx()
      else if (k === 'rally') this.rallyFx()
      else if (k === 'took') sfx('loot')
      else if (k === 'back') {
        this.game.ui?.toast('Pushed back! The yard is clear.', 'good')
        sfx('medal')
      }
    }
    if (was && m.p !== was.p) {
      if (m.p === 'rest') {
        sfx('complete')
        this.game.ui?.banner?.(`Wave ${m.w - 1} of ${m.n} broken`, `The next comes from the ${this.sidesText(m.sides)}.`, 'good', true)
      } else {
        sfx('horn2')
        this.game.ui?.banner?.(m.w === m.n ? 'The last wave' : `Wave ${m.w} of ${m.n}`, `From the ${this.sidesText(m.sides)}`, 'bad', true)
      }
    }
    if (was && m.s > was.s) for (const n of [15, 30, 60, 100, 150]) if (was.s < n && m.s >= n) this.game.ui?.streak?.(n)
  },
  // Every frame of a horde, on whichever screen: lights, bags and the music.
  tickNightViews(dt) {
    this.thinTrees(dt)
    this.tickSkyFlares(dt)
    const H = this.hordeState()
    if (H) this.tickDrops(dt, H.drops || [])
    if (this.aiming && this.aimMesh) this.aimMesh.children[1].material.opacity = 0.09 + Math.sin(this.t * 6) * 0.035
    if (H && (H.pt?.overcharge || 0) > H.t && Math.random() < dt * 9) {
      const v = pick(this.defViews())
      if (v) this.fx.sparks(_v.set(v.view.cx + rand(-0.5, 0.5), rand(0.8, 1.8), v.view.cz + rand(-0.5, 0.5)), 4, '#7ad0ff')
    }
  },
  thinTrees(dt) {
    const want = S.raid && !this.fpOn ? 1 : 0
    const v = THIN.uThin.value
    if (v === want) return
    const b = bounds()
    THIN.uThinBox.value.set(b.x0 - 20, b.z0 - 20, b.x1 + 21, b.z1 + 21)
    THIN.uThin.value = want > v ? Math.min(1, v + dt * 0.8) : Math.max(0, v - dt * 0.8)
  },
  // How bad it is, 0 to 1: the music follows it.
  tickHeat(dt, alive) {
    const R = this.hordeState()
    if (!R) return
    let w = 0.08
    if (R.p === 'wave') {
      const near = (this.mirror ? [...this.mirror.z.values()] : this.zombies).reduce((n, z) => n + (!z.dead && !z.path ? 1 : 0), 0)
      const down = this.squad.length ? this.squad.filter((a) => a.downed).length / this.squad.length : 0
      w = 0.3 + 0.25 * Math.min(1, alive / 45) + 0.15 * Math.min(1, near / 20) + (R.in ? 0.14 + Math.min(0.14, R.in * 0.02) : 0) + (R.w === R.n ? 0.12 : 0) + down * 0.3
      if (this.bossZ && !this.bossZ.dead) w += 0.2
    }
    this.heat = (this.heat ?? 0.3) + (clamp(w, 0, 1) - (this.heat ?? 0.3)) * Math.min(1, dt * 0.8)
    setIntensity(this.heat)
  },
}
