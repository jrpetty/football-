// A great infected in the flesh. It walks and bites like any other (all of
// that is ZombieAgent), and every few seconds it does one of its own things:
// the ground shows where, it winds up, it lands, and sometimes it is left
// open. Hitting it while the gold shows does double.
//
// On a friend's screen the same body is a puppet: the host says what it is
// doing (netBoss) and tickPuppet plays it.
import * as THREE from 'three'
import { ZombieAgent } from './agents.js'
import { BOSSES, bossHp, bossDmg } from '../game/bossdata.js'
import { bossNow, setBossHp } from '../game/bosses.js'
import { S } from '../game/state.js'
import { ZOMBIES } from '../game/data.js'
import { bossCharacter, tickBoss, disposeBoss, makeRubble } from '../models/boss.js'
import { Telegraph, inShape, wayOut } from '../render/telegraph.js'
import { view } from '../render/view.js'
import { clamp, rand, chance, angleLerp } from '../core/util.js'
import { bossBar } from '../ui/bossbar.js'

export function makeInfected(world, type, x, z, level = 1, theme = null) {
  return ZOMBIES[type]?.boss ? new BossAgent(world, type, x, z) : new ZombieAgent(world, type, x, z, level, theme)
}

const PH = { tell: 1, go: 2, weak: 3, roar: 4 }
const PHN = [null, 'tell', 'go', 'weak', 'roar']
const FLY = 0.55 // seconds a thrown thing is in the air
const LAND = 0.13 // seconds into a swing that it connects
const ROAR = 2.2
const RAGE = 0.35
const throwsIt = (m) => m.at === 'target' && m.shape === 'circle'
const r2 = (v) => Math.round(v * 100) / 100

export class BossAgent extends ZombieAgent {
  constructor(world, kind, x, z) {
    super(world, kind, x, z, 1, null, bossCharacter(kind))
    const b = bossNow()
    const own = b?.kind === kind ? b : null
    this.kind = kind
    this.boss = BOSSES[kind]
    this.rank = own?.rank || 1
    this.maxHp = own?.max || bossHp(kind, this.rank)
    this.hp = own ? own.hp : this.maxHp
    this.said = this.hp
    this.ours = !!own
    this.dmg = this.def.dmg * bossDmg(this.rank)
    this.speed = this.def.speed
    this.voice = 0.62
    this.reach = 1.5
    this.act = null
    this.gap = 1.2
    this.cd = {}
    this.boss.moves.forEach((m, i) => (this.cd[m.id] = rand(0.5, 2) + i * 2.5))
    this.rage = false
    this.met = false
    this.seenT = 0
    this.tgs = []
    this.flying = []
    this.label.hidden = true
    // every way it is told to move goes through its own set of movements
    const ch = this.ch
    const up = ch.update.bind(ch)
    const own2 = { zidle: '_idle', zwalk: '_walk', zrun: '_walk', zattack: '_attack', downed: '_weak' }
    ch.update = (dt, anim, o = {}) => {
      const a = own2[anim] ? kind + own2[anim] : anim
      const sp = (o.speed || 0) / this.def.scale
      up(dt, a, { ...o, speed: sp })
      tickBoss(ch, dt, { anim: a, k: o.k ?? 1, open: this.dead ? 0 : this.openK(), speed: o.speed || 0, turn: ch.yawRate || 0, rage: this.rage, dead: this.dead, wet: this.wet, swing: o.swing })
    }
  }
  // how open it is, 0..1
  openK() {
    const a = this.act
    if (!a) return 0
    if (a.ph === 'weak') return 1
    return a.ph === 'tell' && a.m.open ? 1 : 0
  }
  get open() {
    return this.openK() > 0
  }
  chestPos(y = 1.3) {
    return super.chestPos(y * this.def.scale * 0.92)
  }
  groundY(x, z) {
    return this.world.mode === 'mission' ? this.world.floorY?.(x, z) || 0 : 0
  }
  at3(x, z, y = 0) {
    const W = this.world
    if (W.mapXZ) {
      const p = W.mapXZ(x, z)
      return new THREE.Vector3(p.x, p.y + this.groundY(x, z) + y, p.z)
    }
    return new THREE.Vector3(x, this.groundY(x, z) + y, z)
  }

  // ---------------------------------------------------------------- being hurt
  hurt(dmg, from, o = {}) {
    // it may have left while the swing was in the air
    if (this.dead || this.gone) return
    const open = this.open
    const was = this.hp
    if (from?.data?.first) this.by = from.data.first
    super.hurt(open ? dmg * 2 : dmg, from, { ...o, knock: 0 })
    this.label.hidden = true
    const did = was - this.hp
    this.hitT = 0.12
    if (open && !this.dead) {
      this.fx3('sparks', this.weakPos(), Math.min(9, 3 + did / 14), '#ffc24a')
      this.play('bossCrit', 90)
      bossBar.crit()
    }
    // the breath can be knocked out of them
    const a = this.act
    if (a?.ph === 'tell' && a.m.breakAt) {
      a.took = (a.took || 0) + did
      if (a.took >= this.maxHp * a.m.breakAt) this.choke()
    }
  }
  // where the gold shows
  weakPos() {
    const back = this.kind === 'choir' || this.kind === 'matron' ? 0.5 : -0.5
    const p = this.chestPos(1.3)
    p.x += Math.sin(this.heading) * back
    p.z += Math.cos(this.heading) * back
    return p
  }
  ignite(sec) {
    if (this.boss.fireproof) return
    super.ignite(Math.min(3, sec))
  }
  choke() {
    const m = this.act.m
    this.dropTells()
    this.act = { ph: 'weak', m, t: 0, dur: m.choke }
    this.cd[m.id] = m.every
    this.play('bossChoke', 100)
    this.float('Choked', 'dmg big')
    view.rig.shake = Math.max(view.rig.shake || 0, 0.4)
  }
  float(text, cls) {
    if (this.world.scene) view.labels.float(this.world.scene, this.chestPos(2), text, cls)
  }
  die(from) {
    if (this.dead) return
    if (from?.data?.first) this.by = from.data.first
    this.hp = 0
    this.act = null
    super.die(from)
    this.fell()
    if (this.ours) setBossHp(0, this.by || null)
  }
  // it goes down (seen on every screen)
  fell() {
    this.dropTells()
    this.act = null
    const g = this.world.game
    if (g) g.slowmo = Math.max(g.slowmo || 0, 2)
    this.play('bossDie', 200)
    view.rig.shake = Math.max(view.rig.shake || 0, 0.9)
    const p = this.chestPos(1.1)
    this.fx3('burst', p, this.kind === 'cinder' ? '#ff8a30' : this.kind === 'matron' ? '#a8b050' : '#8a2a20', 44, 5, 1.6, 4)
    this.world.fx.dust(this.at3(this.pos.x, this.pos.z, 0.3), 20)
    this.world.fx.ring(this.at3(this.pos.x, this.pos.z), '#ffd070', 6)
    bossBar.fell(this)
  }
  // bursts reach a run's other players by themselves: a puppet there leaves
  // them out
  fx3(k, ...a) {
    if (this.puppet && this.world.mode === 'mission') return
    this.world.fx[k](...a)
  }

  // ---------------------------------------------------------------- each frame
  update(dt) {
    this.stun = 0
    this.snared = 0
    this.tickBits(dt)
    if (this.dead) return super.update(dt)
    this.gap -= dt
    for (const k in this.cd) this.cd[k] -= dt
    this.weather(dt)
    if (this.dead) return false
    this.report(dt)
    bossBar.show(this, dt)
    if (this.act) {
      this.burnTick(dt)
      if (this.dead) return false
      this.tickAct(dt)
      this.sync()
      return false
    }
    if (!this.met) this.meet(dt)
    else if (!this.rage && this.hp < this.maxHp * RAGE) this.roar(true)
    else if (this.gap <= 0) this.choose()
    if (this.act) {
      this.tickAct(0)
      this.sync()
      return false
    }
    const r = super.update(dt)
    this.label.hidden = true
    return r
  }
  burnTick(dt) {
    if (!(this.burn > 0)) return
    this.burn -= dt
    this.hp -= dt * 14
    if (Math.random() < dt * 12) this.world.fx.ember(this.chestPos(rand(0.4, 1.6)), 0.5)
    if (this.hp <= 0) this.die(this.burnBy?.data && !this.burnBy.dead ? this.burnBy : null)
  }
  // rain and the Cinder do not get on
  weather(dt) {
    if (!this.boss.fireproof) return
    const W = this.world
    this.wet = S.weather?.type === 'rain' && !(W.mode === 'mission' && W.indoors?.(this.pos.x, this.pos.z))
    if (Math.random() < dt * (this.wet ? 9 : 5)) {
      const p = this.chestPos(rand(0.6, 1.7))
      if (this.wet) W.fx.smoke(p, { size: 0.9, life: 1.8, color: '#d8dcdc', a: 0.35, vy: 1.5 })
      else W.fx.ember(p, 0.5)
    }
    if (this.wet && !this.puppet) {
      this.hp -= this.maxHp * 0.0035 * dt
      if (this.hp <= 0) this.die(null)
    }
  }
  report(dt) {
    this.sayT = (this.sayT ?? 1) - dt
    if (!this.ours || this.sayT > 0 || Math.abs(this.said - this.hp) < 1) return
    this.sayT = 1
    this.said = Math.round(this.hp)
    setBossHp(Math.max(1, this.said))
  }
  // the first time it has somebody in front of it
  meet(dt) {
    const W = this.world
    const on = W.mode === 'mission' ? this.state === 'chase' || this.state === 'bash' : (this.seenT += dt) > 1.6
    if (!on) return
    this.met = true
    this.roar(false)
    W.onBossMet?.(this)
  }
  roar(rage) {
    this.rage = rage
    this.path = null
    this.act = { ph: 'roar', m: this.boss.moves[0], t: 0, dur: rage ? 1.6 : ROAR }
    if (rage) this.speed = this.def.speed * 1.22
    this.roarFx(rage)
  }
  roarFx(rage) {
    this.play('bossRoar_' + this.kind, 300)
    view.rig.shake = Math.max(view.rig.shake || 0, rage ? 0.7 : 0.45)
    this.world.fx.ring(this.at3(this.pos.x, this.pos.z), rage ? '#ff5a30' : '#e8c070', 5)
    if (rage) this.float('Enraged', 'bad')
  }

  // ---------------------------------------------------------------- choosing
  foes() {
    return this.world.squad.filter((a) => !a.downed && !a.dead)
  }
  choose() {
    const W = this.world
    if (!['chase', 'fence', 'bash'].includes(this.state)) return
    const camp = W.mode !== 'mission'
    const foes = this.foes()
      .map((a) => ({ a, d: this.dist(a) }))
      .filter((f) => f.d < 20 && Math.abs(f.a.pos.y - this.pos.y) < (camp ? 9 : 1.2) && (camp || W.grid.los(this.pos.x, this.pos.z, f.a.pos.x, f.a.pos.z)))
      .sort((p, q) => p.d - q.d)
    const wall = this.state === 'fence' ? W.wallAhead?.(this) : null
    const can = []
    for (const m of this.boss.moves) {
      if (this.cd[m.id] > 0) continue
      const min = m.min || 0
      let at = null
      if (m.at === 'self') {
        if (m.brood && W.zombies.filter((z) => !z.dead && z.type === 'brood').length > 5) continue
        const reach = m.brood ? m.reach : m.r - 0.4
        if (foes.some((f) => f.d < reach) || (m.wall && wall && wall.d < m.r * 0.7)) at = { x: this.pos.x, z: this.pos.z }
      } else {
        const ok = foes.filter((f) => f.d >= min && f.d <= m.reach && !(m.shape !== 'circle' && f.a.tower))
        if (ok.length) at = ok[m.at === 'target' ? Math.floor(Math.random() * Math.min(3, ok.length)) : 0].a
        else if (m.wall && wall && wall.d >= min && wall.d <= m.reach) at = { pos: wall }
      }
      if (at) can.push({ m, at })
    }
    if (!can.length) return
    // the one it has waited longest for
    can.sort((p, q) => this.cd[p.m.id] - this.cd[q.m.id])
    this.begin(can[0].m, can[0].at)
  }
  begin(m, who) {
    this.path = null
    const tell = m.tell * (this.rage ? 0.86 : 1)
    this.act = { ph: 'tell', m, t: 0, dur: tell, who, x: this.pos.x, z: this.pos.z, yaw: this.heading }
    this.cd[m.id] = m.every * (this.rage ? 0.74 : 1) * rand(0.9, 1.15)
    this.aim(1)
    this.tellFx()
    this.scatter()
  }
  // the ground sign and the breath before it, on every screen
  tellFx() {
    const a = this.act
    const m = a.m
    const wait = throwsIt(m) ? FLY : m.run ? 0 : LAND
    a.total = a.dur + wait
    a.tg = new Telegraph(this.world.scene, { shape: m.shape, r: m.r, len: m.len, arc: m.arc, dur: a.total, color: m.brood ? '#b8d040' : m.hush ? '#a888ff' : m.burn ? '#ff7a1e' : '#ff4a1e' })
    this.tgs.push(a.tg)
    this.placeTell()
    this.play('bossTell_' + m.id, 120)
  }
  placeTell() {
    const a = this.act
    const p = this.at3(a.x, a.z)
    a.tg?.place(p.x, p.y, p.z, a.yaw)
  }
  // Follow whoever it is after while there is still time to step aside.
  aim(dt) {
    const a = this.act
    const m = a.m
    const p = a.who?.pos || a.who
    const first = dt >= 1
    if (m.at === 'self') return void ((a.x = this.pos.x), (a.z = this.pos.z))
    const held = a.t > a.dur * (throwsIt(m) ? 0.3 : 0.45)
    if (p && !held) {
      const want = Math.atan2(p.x - this.pos.x, p.z - this.pos.z)
      this.heading = first && this.dist({ pos: p }) < 0.01 ? this.heading : angleLerp(this.heading, want, first ? 0.5 : 1 - Math.exp(-dt * 9))
    }
    if (throwsIt(m)) {
      if (p && !held) {
        a.x += (p.x - a.x) * (first ? 1 : 1 - Math.exp(-dt * 8))
        a.z += (p.z - a.z) * (first ? 1 : 1 - Math.exp(-dt * 8))
      }
      return
    }
    a.yaw = this.heading
    const out = m.shape === 'circle' ? Math.min(m.reach - 1, 2.3) : 0
    a.x = this.pos.x + Math.sin(a.yaw) * out
    a.z = this.pos.z + Math.cos(a.yaw) * out
  }
  // People see it coming too: whoever has nothing better to do steps out.
  scatter() {
    const a = this.act
    if (!a.m.dmg || a.m.hush) return
    a.warned = false
  }
  warn() {
    const a = this.act
    if (a.warned !== false || a.t < a.dur * 0.3) return
    a.warned = true
    const grid = this.world.grid
    for (const s of this.foes()) {
      if (s.tower || s.fp || s.climb || s.dodge || (s.order && s.order.type !== 'attack' && s.order.type !== 'search') || !chance(0.88)) continue
      if (!inShape(a.m, a.x, a.z, a.yaw, s.pos.x, s.pos.z, 0.45)) continue
      const w = wayOut(a.m, a.x, a.z, a.yaw, s.pos.x, s.pos.z)
      const n = grid.nearestOpen(w.x, w.z, 2)
      if (n) s.dodge = { x: n.x + 0.5, z: n.z + 0.5, wait: rand(0.05, 0.4), t: 2.2 }
    }
  }

  // ---------------------------------------------------------------- doing it
  tickAct(dt) {
    const a = this.act
    a.t += dt
    if (a.ph === 'tell') {
      this.aim(dt)
      this.placeTell()
      this.warn()
      this.tellBits(dt)
      if (a.t >= a.dur) this.go()
    } else if (a.ph === 'go') {
      if (a.m.run) this.charge(dt)
      else if (!a.hit && a.t >= (throwsIt(a.m) ? FLY : LAND)) {
        a.hit = true
        this.land()
      }
      if (this.act === a && a.t >= a.dur) this.after()
    } else if (a.t >= a.dur) this.rest()
    this.playAct(dt)
  }
  playAct(dt) {
    const a = this.act
    if (!a) return this.ch.update(dt, 'zidle', {})
    const k = clamp(a.t / a.dur, 0, 1)
    if (a.ph === 'roar') this.ch.update(dt, 'bossroar', { k })
    else if (a.ph === 'weak') this.ch.update(dt, this.kind + '_weak', { k })
    else this.ch.update(dt, `${this.kind}_${a.m.id}${a.ph === 'tell' ? '_tell' : ''}`, { k, speed: a.ph === 'go' && a.m.run ? a.m.run : 0 })
  }
  goDur(m) {
    return m.run ? m.len / m.run + 0.05 : throwsIt(m) ? FLY + 0.25 : m.hush ? 1.5 : m.brood ? 0.9 : m.burn ? 0.9 : 0.6
  }
  go() {
    const a = this.act
    a.ph = 'go'
    a.t = 0
    a.dur = this.goDur(a.m)
    a.done = new Set()
    this.goFx()
  }
  goFx() {
    const a = this.act
    const m = a.m
    this.play('bossGo_' + m.id, 120)
    if (throwsIt(m)) this.throwIt(a)
    if (m.run) {
      a.tg?.land()
      a.tg = null
    }
  }
  after() {
    const a = this.act
    const m = a.m
    const weak = m.run ? (a.hard ? m.weak : 1.1) : m.weak
    if (weak) {
      this.act = { ph: 'weak', m, t: 0, dur: weak * (this.rage ? 0.85 : 1) }
      this.play('bossOpen', 200)
    } else this.rest()
  }
  rest() {
    this.act = null
    this.gap = this.rage ? 0.7 : 1.3
    this.repath = 0
    // it may have been thrown off its line: find the wall afresh
    if (this.state === 'fence') this.fenceIdx = null
  }

  // It lands.
  land() {
    const a = this.act
    const m = a.m
    const W = this.world
    for (const s of this.foes()) {
      if (!inShape(m, a.x, a.z, a.yaw, s.pos.x, s.pos.z, s.radius * 0.6) || Math.abs(s.pos.y - this.pos.y) > 1.6) continue
      this.strike(s, m)
    }
    if (m.wall) W.bossWall?.((x, z) => inShape(m, a.x, a.z, a.yaw, x, z, 0.35), m.wall)
    if (m.hush) W.bossHush?.(this, m.r)
    if (m.brood) W.bossBrood?.(this, m.brood)
    if (m.gas) W.bossGas?.(a.x + Math.sin(a.yaw) * m.r * 0.6, a.z + Math.cos(a.yaw) * m.r * 0.6, 2.2, 5)
    if (m.burn) W.bossFire?.(a.x, a.z, m.r * 0.8, m.burn)
    W.noise?.(this.pos.x, this.pos.z, 16)
    this.landFx()
  }
  strike(s, m) {
    s.hurt(m.dmg * bossDmg(this.rank) * (this.rage ? 1.12 : 1) * rand(0.9, 1.1), this)
    if (m.hush) {
      s.cool = Math.max(s.cool, m.hush)
      s.hushT = m.hush
      if (this.world.scene) view.labels.float(this.world.scene, s.chestPos(2), 'Can’t hear', 'bad')
    }
    // thrown back, if there is somewhere to land
    if (m.dmg > 20 && !s.tower && !s.climb) {
      const dx = s.pos.x - this.pos.x
      const dz = s.pos.z - this.pos.z
      const d = Math.hypot(dx, dz) || 1
      for (const f of [1.5, 0.9, 0.5]) {
        const nx = s.pos.x + (dx / d) * f
        const nz = s.pos.z + (dz / d) * f
        if (!this.world.grid.open(Math.floor(nx), Math.floor(nz)) || !this.world.grid.walkLine(s.pos.x, s.pos.z, nx, nz)) continue
        s.shove = { x: (dx / d) * f, z: (dz / d) * f, t: 0.22 }
        break
      }
    }
    if (s.fp) view.rig.shake = Math.max(view.rig.shake || 0, 1)
  }
  // What the landing looks and sounds like, on every screen.
  landFx() {
    const a = this.act
    const m = a.m
    const W = this.world
    a.tg?.land()
    a.tg = null
    const p = this.at3(a.x, a.z, 0.2)
    this.play('bossHit_' + m.id, 100)
    const near = W.nearCamera?.(p) ?? true
    if (near) view.rig.shake = Math.max(view.rig.shake || 0, m.dmg > 35 ? 0.9 : 0.45)
    if (m.id === 'slam' || m.id === 'hurl') {
      W.fx.ring(p, '#d8c8a0', m.r * 1.5)
      W.fx.dust(p, 18, '#a8a090')
      this.fx3('burst', p, '#a8a294', 34, 5, 1.1, 4, 1.8)
    } else if (m.id === 'flare') {
      W.fx.ring(p, '#ff9a40', m.r * 1.5)
      this.fx3('explosion', p.clone().setY(p.y + 1), m.r * 0.8)
    } else if (m.id === 'pitch') {
      W.fx.ring(p, '#ff9a40', m.r * 1.5)
      this.fx3('burst', p, '#ffa040', 26, 4, 0.9, 3)
    } else if (m.id === 'hymn') {
      for (let i = 0; i < 4; i++) setTimeout(() => !this.gone && W.fx.ring(p, '#c0a8ff', m.r * (0.9 + i * 0.35)), i * 150)
    } else if (m.id === 'spew') {
      for (let i = 0; i < 26; i++) {
        const an = a.yaw + rand(-m.arc / 2, m.arc / 2)
        const d = rand(0.8, m.r)
        W.fx.smoke(this.at3(a.x + Math.sin(an) * d, a.z + Math.cos(an) * d, 0.4), { size: 0.9, life: 1.1, color: '#8a9a38', a: 0.5, vy: 0.5 })
      }
      this.fx3('burst', this.at3(a.x + Math.sin(a.yaw) * 2, a.z + Math.cos(a.yaw) * 2, 0.7), '#9aaa3a', 30, 5, 0.9, 2)
    } else if (m.id === 'litter') this.fx3('burst', this.chestPos(0.9), '#b0a850', 30, 4, 1.1, 3)
    else W.fx.dust(this.at3(a.x + Math.sin(a.yaw) * 1.8, a.z + Math.cos(a.yaw) * 1.8, 0.4), 10)
  }
  // Head down, straight on, until something stops it.
  charge(dt) {
    const a = this.act
    const m = a.m
    const W = this.world
    let left = m.run * dt
    if (Math.random() < dt * 40) W.fx.dust(this.at3(this.pos.x, this.pos.z, 0.2), 2)
    while (left > 0 && !a.stopped) {
      const st = Math.min(0.25, left)
      left -= st
      const nx = this.pos.x + Math.sin(a.yaw) * st
      const nz = this.pos.z + Math.cos(a.yaw) * st
      const fx = nx + Math.sin(a.yaw) * 0.55
      const fz = nz + Math.cos(a.yaw) * 0.55
      if (!W.grid.open(Math.floor(fx), Math.floor(fz))) {
        a.stopped = a.hard = true
        W.bossWall?.((x, z) => Math.hypot(x - fx, z - fz) < 1.35, m.wall)
        this.crashFx(fx, fz)
        break
      }
      this.pos.x = nx
      this.pos.z = nz
      for (const s of this.foes()) {
        if (a.done.has(s) || s.tower || Math.hypot(s.pos.x - nx, s.pos.z - nz) > m.r + s.radius) continue
        a.done.add(s)
        this.strike(s, m)
        this.play('bossHit_horn', 60)
      }
    }
    if (a.stopped) a.t = a.dur
  }
  crashFx(x, z) {
    const p = this.at3(x, z, 0.9)
    this.play('bossCrash', 100)
    view.rig.shake = Math.max(view.rig.shake || 0, 1)
    this.fx3('burst', p, '#a89a80', 36, 6, 1, 4, 1.4)
    this.fx3('sparks', p, 14)
    this.world.fx.dust(p, 14)
  }
  // the air before it: dust shaken loose, embers drawn in, a hum
  tellBits(dt) {
    const a = this.act
    const m = a.m
    const W = this.world
    const k = a.t / a.dur
    if (m.id === 'charge' && Math.random() < dt * 24) W.fx.smoke(this.chestPos(1.9), { size: 0.5, life: 0.9, color: '#38342e', a: 0.5, vy: 1.8 })
    else if (m.id === 'flare' && Math.random() < dt * (20 + k * 60)) {
      const an = rand(0, 6.28)
      W.fx.ember(this.at3(this.pos.x + Math.cos(an) * m.r * (1 - k), this.pos.z + Math.sin(an) * m.r * (1 - k), 0.5), 0.3)
    } else if (m.id === 'hymn') {
      a.ringT = (a.ringT || 0) - dt
      if (a.ringT <= 0) {
        a.ringT = 0.5 - k * 0.3
        W.fx.ring(this.at3(this.pos.x, this.pos.z), '#a890f0', 2.2 + k * 2)
      }
    }
  }
  // a lump of the site, or of whatever is burning, through the air
  throwIt(a) {
    const from = this.chestPos(1.75)
    const to = this.at3(a.x, a.z, 0.2)
    const g = makeRubble(this.kind)
    g.position.copy(from)
    this.world.scene.add(g)
    this.flying.push({ g, from, to, t: 0, spin: rand(4, 8) })
  }
  tickBits(dt) {
    for (const t of this.tgs) t.update(dt, this.act?.tg === t && this.act.total ? (this.act.ph === 'go' ? this.act.t0 + this.act.t : this.act.t) / this.act.total : null)
    if (this.act?.ph === 'tell') this.act.t0 = this.act.dur
    this.tgs = this.tgs.filter((t) => !t.done)
    for (const f of this.flying) {
      f.t += dt
      const k = Math.min(1, f.t / FLY)
      f.g.position.lerpVectors(f.from, f.to, k)
      f.g.position.y += Math.sin(k * Math.PI) * Math.max(1.4, f.from.distanceTo(f.to) * 0.22)
      f.g.rotation.x += dt * f.spin
      f.g.rotation.z += dt * f.spin * 0.6
      if (this.kind === 'cinder' && Math.random() < dt * 60) this.world.fx.ember(f.g.position, 0.25)
      else if (Math.random() < dt * 30) this.world.fx.dust(f.g.position, 1)
      if (k >= 1) this.dropFlying(f)
    }
    this.flying = this.flying.filter((f) => !f.off)
  }
  dropFlying(f) {
    f.off = true
    this.world.scene.remove(f.g)
    f.g.traverse((o) => o.isMesh && o.geometry.dispose())
  }
  dropTells() {
    for (const t of this.tgs) t.cancel()
    if (this.act) this.act.tg = null
  }
  remove() {
    this.gone = true
    // what was done to it stays done
    if (this.ours && !this.dead && !this.puppet) setBossHp(Math.max(1, Math.round(this.hp)))
    for (const t of this.tgs) t.dispose()
    for (const f of this.flying) this.dropFlying(f)
    this.tgs = []
    this.flying = []
    bossBar.hide(this)
    super.remove()
    disposeBoss(this.ch)
  }

  // ---------------------------------------------------------------- on other screens
  netBoss() {
    const a = this.act
    return [a ? PH[a.ph] : 0, a ? this.boss.moves.indexOf(a.m) : 0, a ? r2(a.t) : 0, a ? r2(a.dur) : 0, a ? r2(a.x ?? this.pos.x) : 0, a ? r2(a.z ?? this.pos.z) : 0, a ? r2(a.yaw ?? this.heading) : 0, (this.rage ? 1 : 0) + (a?.hard ? 2 : 0) + (this.met ? 4 : 0)]
  }
  // t: { hp, mv, atk, b } as the last frame said
  tickPuppet(dt, t) {
    this.puppet = true
    this.hp = t.hp * this.maxHp
    this.tickBits(dt)
    this.weather(dt)
    if (t.b?.[7] & 4 || !t.b) bossBar.show(this, dt)
    const [ph, mi, at, dur, x, z, yaw, fl] = t.b || [0, 0, 0, 0, 0, 0, 0, 0]
    const name = PHN[ph]
    const m = this.boss.moves[mi] || this.boss.moves[0]
    let a = this.act
    if (t.b !== this.lastB) {
      // a fresh frame
      this.lastB = t.b
      const rage = !!(fl & 1)
      if (name && (!a || a.ph !== name || a.m !== m)) {
        const was = a
        // it moved on: what it was doing has landed
        if (was?.ph === 'tell' && !(name === 'go' && was.m === m)) this.dropTells()
        if (was?.ph === 'go' && !was.hit && !was.m.run) this.landFx()
        if (was?.ph === 'go' && fl & 2 && !was.crashed) this.crashFx(this.pos.x + Math.sin(was.yaw) * 0.6, this.pos.z + Math.cos(was.yaw) * 0.6)
        a = this.act = { ph: name, m, t: at, dur, x, z, yaw, tg: name === 'go' ? was?.tg : null, total: was?.total, t0: was?.dur }
        if (name === 'tell') this.tellFx()
        else if (name === 'go') this.goFx()
        else if (name === 'roar') this.roarFx(rage && !this.rage)
        else if (name === 'weak') this.play('bossOpen', 200)
      } else if (name && a) Object.assign(a, { t: Math.max(a.t, at), dur, x, z, yaw })
      else if (!name && a) {
        if (a.ph === 'go' && !a.hit && !a.m.run) this.landFx()
        this.dropTells()
        a = this.act = null
      }
      this.rage = rage
    }
    if (!a) {
      this.swing = t.atk ? (this.swing + dt / this.def.rate) % 1 : 0
      this.ch.update(dt, t.atk ? 'zattack' : t.mv ? 'zwalk' : 'zidle', { speed: t.mv ? this.speed : 0, swing: this.swing })
    } else {
      a.t += dt
      if (a.ph === 'tell') {
        this.placeTell()
        this.tellBits(dt)
      } else if (a.ph === 'go' && !a.hit && !a.m.run && a.t >= (throwsIt(a.m) ? FLY : LAND)) {
        a.hit = true
        this.landFx()
      }
      this.playAct(dt)
    }
    this.label.hidden = true
    this.sync()
  }
}
