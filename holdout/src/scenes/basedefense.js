// The machines on the wall: turrets, scrap throwers, flame jets and menders.
// What they fire comes out of their magazines (game/defense.js), so a horde
// is fought with whatever the belts brought in.
import * as THREE from 'three'
import { STATIONS } from '../game/data.js'
import { S, stationSize, fenceTiles } from '../game/state.js'
import { power } from '../game/economy.js'
import { defOf, isDefense, working, canLoad, spend, ROUNDS, BELT_FED } from '../game/defense.js'
import { Builder, seeded } from '../models/kit.js'
import { view } from '../render/view.js'
import { rand, chance, angleLerp } from '../core/util.js'

const _v = new THREE.Vector3()
const _d = new THREE.Vector3()
// the arm of a scrap thrower: cocked back, and let go
const COCKED = -0.12
const FLUNG = 2.15

let shots = null
// What flies: a bucket of scrap, a board, a bar or a plate.
function shotModels() {
  if (shots) return shots
  const make = (fn) => {
    const b = new Builder()
    fn(b)
    return b.build({ receive: false })
  }
  const r = seeded(9)
  shots = {
    scrap: make((b) => {
      for (let i = 0; i < 9; i++) b.box(0.12 + r() * 0.3, 0.05 + r() * 0.1, 0.1 + r() * 0.22, { mat: 'rust', color: ['#9a7a62', '#7a7f84', '#a8623a'][i % 3], x: (r() - 0.5) * 0.5, y: (r() - 0.5) * 0.4, z: (r() - 0.5) * 0.5, rx: r() * 3, ry: r() * 3 })
      b.cyl(0.13, 0.13, 0.08, { mat: 'metal', color: '#6a6f74', rx: 0.8, seg: 10 })
    }),
    wood: make((b) => b.box(0.24, 0.05, 1.5, { mat: 'wood', color: '#c09a68' })),
    metal: make((b) => b.box(0.12, 0.1, 0.9, { mat: 'metal', color: '#a4acb4' })),
    plates: make((b) => b.box(0.8, 0.04, 0.9, { mat: 'metal', color: '#9aa6ae' })),
    mortar: make((b) => {
      b.cyl(0.11, 0.08, 0.5, { mat: 'metal', color: '#5a6048', seg: 10 })
      b.cyl(0.02, 0.11, 0.18, { mat: 'metal', color: '#8a3a2a', y: 0.34, seg: 10 })
      for (let i = 0; i < 4; i++) b.box(0.2, 0.14, 0.02, { mat: 'metal', color: '#4a4e40', y: -0.3, ry: (i * Math.PI) / 4 })
    }),
  }
  return shots
}

export const DefenseMixin = {
  defViews() {
    this.defState ??= new Map()
    const out = []
    for (const st of S.stations) {
      if (!isDefense(st) || st.level < 1 || st.building) continue
      const v = this.stationViews.get(st.id)
      if (!v?.pivots?.head) continue
      let t = this.defState.get(st.id)
      if (!t) this.defState.set(st.id, (t = { cool: rand(0, 1), aim: v.pivots.head.rotation.y, arm: 1, hiss: 0 }))
      t.st = st
      t.view = v
      out.push(t)
    }
    return out
  },
  // Every frame in the camp, horde or not: turn, reload, let fly.
  updateDefenses(dt, targets) {
    const pinfo = power()
    // overcharged: twice the pace, and nothing out of the magazines
    this.charged = !!S.raid && this.powerOn('overcharge')
    if (this.charged) dt *= 2
    for (const t of this.defViews()) {
      const kind = defOf(t.st).kind
      if (kind === 'mend') continue
      if (!working(t.st, pinfo)) continue
      t.cool -= dt
      if (kind === 'gun') this.gunTick(t, dt, targets)
      else if (kind === 'throw') this.throwTick(t, dt, targets)
      else if (kind === 'flame') this.flameTick(t, dt, targets)
    }
    // the burned drop later: they count for the jet that lit them
    for (const z of targets) if (z.dead && z.litBy && !z.defCounted) this.defKill(z.litBy, z)
  },
  // Turning heads and swinging arms go on after the last of them is down.
  tickDefenseViews(dt) {
    for (const t of this.defViews()) {
      const P = t.view.pivots
      P.head.rotation.y = angleLerp(P.head.rotation.y, t.aim, 1 - Math.exp(-dt * (t.st.type === 'turret' ? 10 : 5)))
      if (P.arm) {
        P.arm.rotation.order = 'YXZ'
        P.arm.rotation.y = P.head.rotation.y
        if (t.st.type === 'scrapper') {
          // a crack of the arm, then slowly wound back down
          t.arm = Math.min(1, t.arm + dt / (t.arm < 0.09 ? 1.3 : 2.4))
          const k = t.arm < 0.09 ? t.arm / 0.09 : 1 - (t.arm - 0.09) / 0.91
          P.arm.rotation.x = -(COCKED + (FLUNG - COCKED) * (t.arm < 0.09 ? k * k : k * k * (3 - 2 * k)))
        } else {
          t.arm = Math.min(1, t.arm + dt * 3)
          P.arm.position.y = (t.armY ??= P.arm.position.y) - Math.sin(t.arm * Math.PI) * 0.12
        }
      }
    }
    this.updateShots(dt)
  },
  nearest(t, targets, range, min = 0) {
    let best = null
    let bd = range
    for (const z of targets) {
      if (z.dead) continue
      const d = Math.hypot(z.pos.x - t.view.cx, z.pos.z - t.view.cz)
      if (d < bd && d >= min) {
        bd = d
        best = z
      }
    }
    return best && { z: best, d: bd }
  },
  aimAt(t, x, z) {
    t.aim = Math.atan2(x - t.view.cx, z - t.view.cz) - t.view.rotY
    const off = Math.abs(Math.atan2(Math.sin(t.aim - t.view.pivots.head.rotation.y), Math.cos(t.aim - t.view.pivots.head.rotation.y)))
    return off < 0.18
  },
  muzzleAt(t) {
    const m = t.view.info.muzzle || { z: 0.8, y: 0.12 }
    const head = t.view.pivots.head
    head.updateWorldMatrix(true, false)
    return head.localToWorld(_v.set(0, m.y, m.z)).clone()
  },
  spent(t, k, n) {
    const e = this.defEntry(t.st)
    if (e) e.used[k] = (e.used[k] || 0) + n
  },

  gunTick(t, dt, targets) {
    const { st } = t
    const D = STATIONS.turret
    const L = st.level - 1
    const near = this.nearest(t, targets, D.range[L] + 3)
    if (!near) return void (t.aim += dt * 0.6)
    // the best round that reaches
    const k = defOf(st).feeds.find((x) => canLoad(st, x) && near.d <= D.range[L] + ROUNDS[x].range)
    if (!this.aimAt(t, near.z.pos.x, near.z.pos.z) || !k || t.cool > 0) return
    const R = ROUNDS[k]
    const how = this.charged ? 'belt' : spend(st, k)
    if (!this.charged) this.spent(t, k, 1)
    t.cool = (D.rate[L] * R.every) / (how === 'belt' ? BELT_FED : 1)
    const from = this.muzzleAt(t)
    this.gunFx(t, k)
    const dmg = D.dmg[L] * R.dmg
    if (!R.hits) {
      this.fx.tracer(from, near.z.chestPos(1.1), R.color)
      this.defSend(t, k, near.z.pos)
      if (chance(0.78)) this.defHit(t, near.z, dmg * rand(0.85, 1.15))
      return
    }
    // shot spreads over whoever stands in front
    let left = R.hits
    for (const z of targets) {
      if (z.dead || !left) continue
      const dx = z.pos.x - t.view.cx
      const dz = z.pos.z - t.view.cz
      if (Math.hypot(dx, dz) > D.range[L] + R.range || Math.abs(Math.atan2(Math.sin(Math.atan2(dx, dz) - t.view.rotY - t.aim), Math.cos(Math.atan2(dx, dz) - t.view.rotY - t.aim))) > 0.3) continue
      left--
      this.fx.tracer(from, z.chestPos(1.1), R.color)
      this.defSend(t, k, z.pos)
      this.defHit(t, z, dmg * rand(0.7, 1.2), { knock: 0.15 })
    }
  },

  throwTick(t, dt, targets) {
    const { st } = t
    const D = STATIONS.scrapper
    const L = st.level - 1
    if (t.cool > 0.4) return
    // where they stand thickest
    let best = null
    let score = 0
    for (const z of targets) {
      if (z.dead) continue
      const d = Math.hypot(z.pos.x - t.view.cx, z.pos.z - t.view.cz)
      if (d > D.range[L] || d < D.near) continue
      let n = 1 + (z.path ? 0 : 0.6)
      for (const o of targets) if (o !== z && !o.dead && Math.hypot(o.pos.x - z.pos.x, o.pos.z - z.pos.z) < D.blast[L]) n++
      if (n > score) {
        score = n
        best = z
      }
    }
    if (!best) return
    if (!this.aimAt(t, best.pos.x, best.pos.z) || t.cool > 0 || t.arm < 0.98) return
    const how = this.charged ? 'belt' : spend(st, 'scrap', defOf(st).use)
    if (!how) return
    if (!this.charged) this.spent(t, 'scrap', defOf(st).use)
    t.cool = D.rate[L] / (how === 'belt' ? BELT_FED : 1)
    t.arm = 0
    const from = new THREE.Vector3(t.view.cx, 2.7, t.view.cz)
    const T = 0.9 + Math.hypot(best.pos.x - from.x, best.pos.z - from.z) * 0.035
    // lead whoever is still walking
    const lead = best.path ? best.speed * T * 0.7 : 0
    const to = new THREE.Vector3(best.pos.x + Math.sin(best.heading || 0) * lead + rand(-0.35, 0.35), 0.15, best.pos.z + Math.cos(best.heading || 0) * lead + rand(-0.35, 0.35))
    this.defSend(t, 'scrap', to)
    this.flingScrap(t, to, T, () => {
      for (const z of S.raid ? this.zombies : this.wanderers || []) {
        const d = Math.hypot(z.pos.x - to.x, z.pos.z - to.z)
        if (!z.dead && d < D.blast[L] + 0.3) this.defHit(t, z, D.dmg[L] * (1 - (0.45 * d) / D.blast[L]) * rand(0.9, 1.1), { knock: 0.5 })
      }
    })
  },

  flameTick(t, dt, targets) {
    const { st } = t
    const D = STATIONS.flamer
    const L = st.level - 1
    const near = this.nearest(t, targets, D.range[L])
    t.on = false
    if (!near) return
    if (!this.aimAt(t, near.z.pos.x, near.z.pos.z)) return
    // fuel goes a sip at a time
    if ((t.lit = (t.lit || 0) - dt) <= 0) {
      const how = this.charged ? 'belt' : spend(st, 'fuel', defOf(st).use)
      if (!how) return
      if (!this.charged) this.spent(t, 'fuel', defOf(st).use)
      t.fed = how === 'belt' ? BELT_FED : 1
      t.lit += defOf(st).use / defOf(st).burn
    }
    t.on = true
    if ((t.told = (t.told || 0) - dt) <= 0) {
      t.told = 0.2
      this.defSend(t, 'fuel', near.z.pos)
    }
    const from = this.muzzleAt(t)
    const a = t.view.pivots.head.rotation.y + t.view.rotY
    _d.set(Math.sin(a), 0.02, Math.cos(a))
    this.jetFx(t, from, D.range[L], dt)
    if ((t.bite = (t.bite || 0) - dt) > 0) return
    t.bite = 0.25
    for (const z of targets) {
      if (z.dead) continue
      const dx = z.pos.x - t.view.cx
      const dz = z.pos.z - t.view.cz
      const off = Math.atan2(dx, dz) - a
      if (Math.hypot(dx, dz) > D.range[L] + 0.4 || Math.abs(Math.atan2(Math.sin(off), Math.cos(off))) > D.cone) continue
      z.litBy = t
      z.ignite(2.5)
      this.defHit(t, z, D.dmg[L] * 0.25 * t.fed)
    }
  },

  // ---- how each one looks, here and in a friend's game
  gunFx(t, k) {
    const from = this.muzzleAt(t)
    this.fx.muzzle(from)
    if (this.nearCamera(from)) this.sound(ROUNDS[k].sound, from, { throttle: 70, loud: 0.7 })
    return from
  },
  flingScrap(t, to, T, land) {
    const from = new THREE.Vector3(t.view.cx, 2.7, t.view.cz)
    this.sound('slam', from, { throttle: 60, loud: 0.8, pitch: 1.2 })
    this.sound('swing', from, { throttle: 60 })
    this.throwShot('scrap', from, to, T, 5.5, () => {
      this.fx.burst(to, '#8a6a4e', 14, 4.5, 1.1, 3.6, 1.1)
      this.fx.dust(to, 7)
      this.fx.sparks(new THREE.Vector3(to.x, 0.4, to.z), 9)
      this.sound('slam', to, { throttle: 40, loud: 1.2, pitch: 0.75 })
      this.sound('clank', to, { throttle: 40, pitch: 0.8 })
      if (this.nearCamera(to)) view.rig.shake = Math.max(view.rig.shake || 0, 0.16)
      land?.()
    })
  },
  jetFx(t, from, range, dt) {
    const a = t.view.pivots.head.rotation.y + t.view.rotY
    _d.set(Math.sin(a), 0.02, Math.cos(a))
    this.fx.flameJet(from, _d, range, dt)
    if ((t.hiss -= dt) <= 0) {
      t.hiss = 0.22
      this.sound('flame', from, { throttle: 80, pitch: rand(0.92, 1.08) })
      this.fx.flash(from.clone().addScaledVector(_d, 2.4), '#ff8a30', 12, 0.24, 11)
    }
  },
  // Noted for the next frame that goes to the friends watching (raidnet.js).
  defSend(t, k, at) {
    const net = this.game.net
    if (!S.raid || !net || (!net.captain && !net.peers?.size)) return
    ;(this.defOut ??= []).push([t.st.id, k, Math.round(at.x * 10) / 10, Math.round(at.z * 10) / 10])
  },
  mirrorDefenses(list) {
    if (!Array.isArray(list) || !list.length) return
    const views = new Map(this.defViews().map((t) => [t.st.id, t]))
    for (const [id, k, x, z] of list) {
      const t = views.get(id)
      if (!t || !Number.isFinite(x) || !Number.isFinite(z)) continue
      this.aimAt(t, x, z)
      if (k === 'fuel') t.jet = 0.45
      else if (k === 'scrap') {
        t.arm = 0
        this.flingScrap(t, new THREE.Vector3(x, 0.15, z), 0.9 + Math.hypot(x - t.view.cx, z - t.view.cz) * 0.035)
      } else if (ROUNDS[k]) this.fx.tracer(this.gunFx(t, k), _v.set(x, 1.1, z).clone(), ROUNDS[k].color)
    }
  },
  mirrorFlames(dt) {
    for (const t of this.defViews()) {
      if (!(t.jet > 0)) continue
      t.jet -= dt
      this.jetFx(t, this.muzzleAt(t), STATIONS.flamer.range[t.st.level - 1], dt)
    }
  },

  defHit(t, z, dmg, o) {
    z.hurt(dmg, null, o)
    if (z.dead) this.defKill(t, z)
  },
  defKill(t, z) {
    if (z.defCounted) return
    z.defCounted = true
    t.st.kills = (t.st.kills || 0) + 1
    const e = this.defEntry(t.st)
    if (e) e.kills++
  },
  defEntry(st) {
    if (!S.raid || !this.defLog) return null
    let e = this.defLog.get(st.type)
    if (!e) this.defLog.set(st.type, (e = { type: st.type, kills: 0, used: {}, mended: 0, ids: new Set() }))
    e.ids.add(st.id)
    return e
  },
  defReport() {
    return [...(this.defLog?.values() || [])].map((e) => ({ type: e.type, n: e.ids.size, kills: e.kills, mended: Math.round(e.mended), used: Object.fromEntries(Object.entries(e.used).map(([k, v]) => [k, Math.max(1, Math.round(v))])) }))
  },

  // A board, bar or plate goes over to the weak spot and is hammered home.
  onMended(st, i, k) {
    const e = this.defEntry(st)
    if (e) {
      e.used[k] = (e.used[k] || 0) + 1
      e.mended += { wood: 14, metal: 18, plates: 30 }[k] || 0
    }
    const v = this.stationViews.get(st.id)
    const tile = fenceTiles()[i]
    if (!v || !tile || !this.active) return
    const t = this.defViews().find((x) => x.st === st)
    const to = new THREE.Vector3(tile[0] + 0.5, 1.1, tile[1] + 0.5)
    if (t) {
      this.aimAt(t, to.x, to.z)
      t.arm = 0
    }
    if (!this.nearCamera(to) && !this.nearCamera(v.group.position)) return
    const from = new THREE.Vector3(v.cx, 2, v.cz)
    this.sound('clack', from, { throttle: 60 })
    this.throwShot(k, from, to, 0.7 + from.distanceTo(to) * 0.03, 2.4, () => {
      this.fx.burst(to, k === 'wood' ? '#a8845a' : '#9aa4ac', 5, 1.6, 0.6, 1.6, 0.7)
      if (k !== 'wood') this.fx.sparks(to, 6)
      this.sound(k === 'wood' ? 'knock' : 'clank', to, { throttle: 50 })
    })
  },

  // ---------------------------------------------------------------- things in the air
  throwShot(kind, from, to, T, lift, land) {
    this.shotList ??= []
    this.shotPool ??= {}
    const m = this.shotPool[kind]?.pop() || shotModels()[kind].clone()
    m.position.copy(from)
    this.scene.add(m)
    this.shotList.push({ kind, m, from: from.clone(), to: to.clone(), T, t: 0, lift, land, spin: rand(4, 9) })
  },
  updateShots(dt) {
    if (!this.shotList?.length) return
    this.shotList = this.shotList.filter((s) => {
      s.t += dt / s.T
      if (s.t >= 1) {
        this.scene.remove(s.m)
        ;(this.shotPool[s.kind] ??= []).push(s.m)
        s.land()
        return false
      }
      s.m.position.lerpVectors(s.from, s.to, s.t)
      s.m.position.y += Math.sin(s.t * Math.PI) * s.lift
      s.m.rotation.x += dt * s.spin
      s.m.rotation.z += dt * s.spin * 0.6
      return true
    })
  },

  // ---------------------------------------------------------------- reach, drawn on the ground
  // Shown while a defence is placed or selected.
  showReach(type, level, x, z) {
    const D = STATIONS[type]
    const r = D?.def ? (D.range || D.def.range)?.[Math.max(0, level - 1)] : 0
    if (!r) return this.hideReach()
    if (!this.reach) {
      this.reach = new THREE.Mesh(new THREE.RingGeometry(0.985, 1, 96), new THREE.MeshBasicMaterial({ color: '#ffc860', transparent: true, opacity: 0.75, depthWrite: false, side: THREE.DoubleSide }))
      const fill = new THREE.Mesh(new THREE.CircleGeometry(0.985, 96), new THREE.MeshBasicMaterial({ color: '#ffb040', transparent: true, opacity: 0.07, depthWrite: false }))
      this.reach.add(fill)
      this.reach.rotation.x = -Math.PI / 2
      this.reach.renderOrder = 3
      this.scene.add(this.reach)
    }
    this.reach.visible = true
    this.reach.position.set(x, 0.07, z)
    this.reach.scale.setScalar(r)
  },
  hideReach() {
    if (this.reach) this.reach.visible = false
  },
  reachOf(st) {
    const [w, d] = stationSize(st)
    this.showReach(st.type, st.level, st.x + w / 2, st.z + d / 2)
  },
}
