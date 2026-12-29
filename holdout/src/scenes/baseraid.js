// Horde attacks played out live in the camp, and the stragglers that wander
// up to the wall at night. Mixed into BaseScene.
import * as THREE from 'three'
import { SurvivorAgent, ZombieAgent } from '../world/agents.js'
import { makeInfected } from '../world/boss.js'
import { Hazards } from '../world/hazards.js'
import { bossNow, bossRaidEnd } from '../game/bosses.js'
import { BOSSES } from '../game/bossdata.js'
import { view, pickAt, groundAt } from '../render/view.js'
import { isNight } from '../render/sky.js'
import { STATIONS, zombieMix, POWERS } from '../game/data.js'
import { NET, S, day, bounds, workersOf, survivorStats, fenceMax, completeGoal, log, killSurvivor, getS, gateTiles, addMoraleEvent, canFight, siteFx, eventFx } from '../game/state.js'
import { scheduleRaid, power, finishGame } from '../game/economy.js'
import { sfx, setAmbience } from '../core/audio.js'
import { deed } from '../game/deeds.js'
import { rand, pick, chance, weighted, clamp, angleLerp } from '../core/util.js'
import { soundAt } from '../world/sound.js'
import { HordeMixin } from './hordenight.js'

// Chevrons on the ground outside the wall where the dead are coming in.
let ARROW_TEX = null
function arrowTex() {
  if (ARROW_TEX) return ARROW_TEX
  const c = document.createElement('canvas')
  c.width = c.height = 256
  const g = c.getContext('2d')
  g.strokeStyle = '#fff'
  g.lineWidth = 26
  g.lineJoin = 'round'
  g.lineCap = 'round'
  for (const [y, a] of [[70, 1], [140, 0.7], [210, 0.4]]) {
    g.globalAlpha = a
    g.beginPath()
    g.moveTo(52, y + 46)
    g.lineTo(128, y - 18)
    g.lineTo(204, y + 46)
    g.stroke()
  }
  ARROW_TEX = new THREE.CanvasTexture(c)
  return ARROW_TEX
}
const SIDE_YAW = { n: Math.PI, s: 0, w: -Math.PI / 2, e: Math.PI / 2 }

const _v = new THREE.Vector3()

export const RaidMixin = {
  ...HordeMixin,
  // ---------------------------------------------------------------- world interface for agents
  ammoLeft(type) {
    return S.res[type] || 0
  },
  useAmmo(type, n) {
    S.res[type] = Math.max(0, (S.res[type] || 0) - n)
  },
  isNight() {
    return isNight(((S.time % 1440) / 60))
  },
  nightAcc(a) {
    // by the light of a flare anyone can shoot
    if (a.st?.nightSight >= 1 || S.raid?.lit?.length) return 1
    const pinfo = power()
    const lit = S.stations.some((st) => (st.type === 'floodlight' && pinfo.powered.has(st.id) && Math.hypot(st.x + 0.5 - a.pos.x, st.z + 0.5 - a.pos.z) < 14) || (st.lit && STATIONS[st.type].lamp && Math.hypot(st.x + 0.5 - a.pos.x, st.z + 0.5 - a.pos.z) < STATIONS[st.type].lamp.reach))
    return lit ? 1 : 0.72 + (a.st?.nightSight || 0) * 0.28
  },
  // fog comes between a gun and what it is pointed at
  aimK() {
    return eventFx('aim')
  },
  dmgBonus(a) {
    const k = this.rallied ? 1.35 : 1
    if (!a.tower) return k
    return k * (1 + STATIONS.watchtower.towerDmg[a.tower.level - 1] + (a.data.occ === 'guard' ? 0.3 : 0))
  },
  // a horde fight is heard from where the camera looks, left or right
  sound(id, pos, opts = {}) {
    soundAt(this, id, pos, opts)
  },
  listener() {
    return view.rig.target
  },
  hearingK() {
    return Math.max(1, (view.rig?.dist || 24) / 24)
  },
  nearCamera(p) {
    return Math.hypot(p.x - view.rig.target.x, p.z - view.rig.target.z) < view.rig.dist * 0.8 + 6
  },
  noise() {},
  toast(msg, kind) {
    this.game.ui?.toast(msg, kind)
  },
  fenceBetween(a, z) {
    return z.state === 'fence' && !z.path
  },
  onKill(z, from, o) {
    S.stats.kills++
    this.nightKill(z, from, o)
    if (S.raid && !z.extra) {
      if (!z.def.boss) S.raid.killed++
      // the last of them falls in slow motion
      if (S.raid.spawned >= S.raid.count && (!S.raid.boss || S.raid.bossIn) && !this.zombies.some((x) => !x.dead && x !== z)) this.game.slowmo = Math.max(this.game.slowmo || 0, 1.4)
    }
  },
  onDowned(a) {
    this.game.ui?.toast(`${a.data.first} is down!`, 'bad')
  },
  onLabelClick(a) {
    if (S.raid) this.selectDefender(a)
  },

  // ---------------------------------------------------------------- start
  startRaid(R) {
    S.raid = { count: R.count, killed: 0, spawned: 0, t: 0, acc: 0, blood: !!R.blood, lvl: R.lvl, finale: !!R.finale }
    // one of the great ones at the head of it (game/bosses.js)
    // (unless a squad has it cornered in the city as we speak)
    const B = R.boss && bossNow()?.kind === R.boss && !(this.game.mission && this.game.mission.loc?.id === bossNow().locId) ? BOSSES[R.boss] : null
    if (B) S.raid.boss = R.boss
    this.startNight(R)
    this.bossZ = null
    this.hazards?.clear()
    this.hazards = new Hazards(this)
    this.mode = 'raid'
    this.cancelPlacing()
    this.cancelLinking()
    this.selectedDef = null
    this.removeWanderers()
    this.squad = []
    this.people.setVisible(false)
    for (const w of this.people.workers) {
      const s = w.s
      // the children and the old shelter in the bunks while the others hold the wall
      if (s.status !== 'ok' || !canFight(s)) continue
      const a = new SurvivorAgent(this, s, w.pos.x, w.pos.z)
      a.leash = 2.4
      a.root.traverse((o) => o.isMesh && (o.userData.pick = { type: 'defender', a }))
      this.squad.push(a)
      const job = S.stations.find((x) => x.id === s.job)
      if (job?.type === 'watchtower' && job.level > 0) {
        const v = this.stationViews.get(job.id)
        const sp = v.spotWorld(workersOf(job).indexOf(s))
        a.tower = job
        a.pos.set(sp.x, sp.y, sp.z)
        a.anchor = { x: sp.x, z: sp.z }
        a.leash = 0
      } else {
        const spot = this.defendSpot(S.raid.side, this.squad.length - 1)
        a.post = spot
        a.command({ type: 'move', x: spot.x, z: spot.z })
      }
    }
    this.zombies = []
    this.defLog = new Map()
    this.quietT = 0
    this.quietSig = ''
    this.rallyT = 0
    const b = bounds()
    const f = this.sideCenter(S.raid.side, 4)
    view.rig.follow = null
    view.rig.focus(f.x, f.z, Math.min(view.rig.distGoal, 34))
    sfx('alarm')
    setAmbience(0.06)
    this.game.ui?.raidHud(true)
    // where they are coming from: chevrons on the ground, and the news
    this.showSides()
    this.mortarSpot()
    const where = this.sidesText()
    const waves = `${S.raid.plan.length} waves`
    this.game.ui?.banner?.(R.blood ? 'Blood Moon' : R.finale ? 'The last night' : B ? B.name : 'The horde', `${B ? `leads ${R.count} infected` : `${R.count} infected`}, in ${waves}. The first is at the ${where} wall`, 'bad')
    log(B ? `${B.name} is at the fence with ${R.count} behind it!` : `A horde of ${R.count} is at the fence!`, 'bad')
  },
  showSides(sides = S.raid.sides) {
    this.clearRaidArrows()
    for (const side of sides) {
      const c = this.sideCenter(side, -3.5)
      // drawn over the clutter outside the wall (parked cars cut it to pieces)
      const m = new THREE.Mesh(new THREE.PlaneGeometry(6, 6), new THREE.MeshBasicMaterial({ map: arrowTex(), color: new THREE.Color('#ff3a2a').multiplyScalar(2.2), transparent: true, opacity: 0.9, depthWrite: false, depthTest: false }))
      m.rotation.x = -Math.PI / 2
      m.renderOrder = 6
      const grp = new THREE.Group()
      grp.position.set(c.x, 0.08, c.z)
      grp.rotation.y = SIDE_YAW[side]
      grp.add(m)
      this.scene.add(grp)
      this.raidArrows.push(grp)
    }
  },
  clearRaidArrows() {
    for (const g of this.raidArrows || []) {
      this.scene.remove(g)
      g.traverse((o) => o.isMesh && (o.geometry.dispose(), o.material.dispose()))
    }
    this.raidArrows = []
  },
  sideCenter(side, inset = 0) {
    const b = bounds()
    const cx = (b.x0 + b.x1 + 1) / 2
    const cz = (b.z0 + b.z1 + 1) / 2
    if (side === 'n') return { x: cx, z: b.z0 + inset }
    if (side === 's') return { x: cx, z: b.z1 + 1 - inset }
    if (side === 'w') return { x: b.x0 + inset, z: cz }
    return { x: b.x1 + 1 - inset, z: cz }
  },
  defendSpot(side, i) {
    // eight to a row, a second row behind the first
    const c = this.sideCenter(side, 3 + Math.floor((i % 24) / 8) * 1.7)
    const off = ((i % 8) - 3.5) * 2.4
    let p = side === 'n' || side === 's' ? { x: c.x + off, z: c.z } : { x: c.x, z: c.z + off }
    const n = this.grid.nearestOpen(p.x, p.z, 5)
    return n ? { x: n.x + 0.5, z: n.z + 0.5 } : p
  },
  spawnRaidZombie(kind = null) {
    const R = S.raid
    const side = kind || R.sides.length < 2 || chance(0.55) ? R.side : pick(R.sides.slice(1))
    const b = bounds()
    // they come on together, as a crowd: the more, the wider and the deeper
    const n0 = R.plan[R.wave].n / R.sides.length
    const out = kind ? rand(9, 12) : rand(9, 11 + Math.min(5, n0 * 0.1))
    let x
    let z
    // the great one comes up the middle
    const mid = kind ? 0.36 : clamp(0.5 - (4 + n0 * 0.2) / (b.x1 - b.x0), 0, 0.36)
    if (side === 'n' || side === 's') {
      x = rand(b.x0 + 2 + (b.x1 - b.x0) * mid, b.x1 - 2 - (b.x1 - b.x0) * mid)
      z = side === 'n' ? b.z0 - out : b.z1 + out
    } else {
      z = rand(b.z0 + 2 + (b.z1 - b.z0) * mid, b.z1 - 2 - (b.z1 - b.z0) * mid)
      x = side === 'w' ? b.x0 - out : b.x1 + out
    }
    const n = this.grid.nearestOpen(x, z, 5)
    if (n) {
      x = n.x + 0.5
      z = n.z + 0.5
    }
    const lvl = R.lvl || clamp(1 + Math.floor(day() / 4), 1, 5)
    const zz = makeInfected(this, kind || weighted(this.hordeMix(lvl)).t, x, z, lvl)
    zz.state = 'fence'
    zz.root.traverse((o) => o.isMesh && (o.userData.pick = { type: 'zombie', z: zz }))
    this.zombies.push(zz)
    if (kind) this.bossZ = zz
    else R.spawned++
    return zz
  },
  // A bigger horde is more of the ordinary dead, not more of the terrible ones.
  hordeMix(lvl) {
    const mob = S.raid.mob || 1
    return zombieMix(lvl).map((m) => (['walker', 'runner', 'crawler'].includes(m.t) ? { t: m.t, w: m.w * mob } : m))
  },
  // ---------------------------------------------------------------- what a great one asks of the camp
  // the stretch of wall it is walking to
  wallAhead(z) {
    const t = this.fence.tiles?.[z.fenceIdx]
    if (!t || (S.fence.hp[z.fenceIdx] ?? 0) <= 0) return null
    const x = t[0] + 0.5
    const zz = t[1] + 0.5
    return { x, y: 0, z: zz, d: Math.hypot(x - z.pos.x, zz - z.pos.z) }
  },
  bossWall(test, frac) {
    const hit = frac * fenceMax()
    ;(this.fence.tiles || []).forEach(([x, z], i) => (S.fence.hp[i] ?? 0) > 0 && test(x + 0.5, z + 0.5) && this.hitWall(i, hit * siteFx('wall'), true))
  },
  // guns go quiet: hands over ears, and the turrets lose their minds
  bossHush(b, r) {
    for (const t of this.defViews()) {
      if (Math.hypot(t.view.cx - b.pos.x, t.view.cz - b.pos.z) > r + 3) continue
      t.cool = Math.max(t.cool, 5)
      this.fx.sparks(new THREE.Vector3(t.view.cx, 1.4, t.view.cz), 10)
    }
    for (const z of this.zombies) if (!z.dead && !z.def.boss) z.lunge = 3
  },
  bossBrood(b, n) {
    for (let i = 0; i < n; i++) {
      const a = b.heading + Math.PI + (i - (n - 1) / 2) * 0.9
      const p = this.grid.nearestOpen(b.pos.x + Math.sin(a) * 1.3, b.pos.z + Math.cos(a) * 1.3, 3)
      if (!p) continue
      const zz = makeInfected(this, 'brood', p.x + 0.5, p.z + 0.5, b.rank)
      zz.extra = true
      zz.state = b.state === 'fence' ? 'fence' : 'chase'
      zz.target = b.target
      zz.root.traverse((o) => o.isMesh && (o.userData.pick = { type: 'zombie', z: zz }))
      this.zombies.push(zz)
    }
  },
  bossGas(x, z, r, life) {
    this.hazards?.add('gas', x, z, r, life)
  },
  bossFire(x, z, r, life) {
    this.hazards?.add('fire', x, z, r, life)
  },
  // it roars: look, for a moment (unless your hands are full)
  onBossMet(b) {
    const B = b.boss
    this.game.ui?.banner?.(B.name, B.line, 'bad')
    if (this.fp || this.selectedDef) return
    const back = { x: view.rig.goal.x, z: view.rig.goal.z, d: view.rig.distGoal }
    const mid = this.sideCenter(S.raid.side, 1)
    view.rig.focus((b.pos.x * 2 + mid.x) / 3, (b.pos.z * 2 + mid.z) / 3, Math.min(back.d, 19))
    const at = { x: view.rig.goal.x, z: view.rig.goal.z }
    setTimeout(() => {
      // unless they have moved it since
      if (S.raid && Math.hypot(view.rig.goal.x - at.x, view.rig.goal.z - at.z) < 0.5) view.rig.focus(back.x, back.z, back.d)
    }, 2900)
  },
  // Outside the wall: walk up to it and batter it down.
  fenceTick(z, dt) {
    const tiles = this.fence.tiles || []
    // someone on this side of the wall is a better thought than the wall
    if (!z.wanderer && !z.def.boss && (z.look = (z.look ?? rand(0, 0.5)) - dt) <= 0) {
      z.look = 0.5
      const out = this.squad.find((a) => !a.downed && !a.tower && !a.over && !this.inYard(a.pos) && z.dist(a) < 6.5)
      if (out) {
        z.state = 'chase'
        z.target = out
        z.fenceIdx = null
        return 'walk'
      }
    }
    if (z.fenceIdx == null) {
      let best = -1
      let bd = 1e9
      tiles.forEach(([fx, fz], i) => {
        const d = Math.hypot(fx + 0.5 - z.pos.x, fz + 0.5 - z.pos.z) + rand(0, 3)
        if (d < bd) {
          bd = d
          best = i
        }
      })
      if (best < 0) {
        z.state = 'chase'
        return 'walk'
      }
      z.fenceIdx = best
      const [fx, fz] = tiles[best]
      const b = bounds()
      const ox = fx === b.x0 ? -1 : fx === b.x1 ? 1 : 0
      const oz = fz === b.z0 ? -1 : fz === b.z1 ? 1 : 0
      z.fenceSpot = { x: fx + 0.5 + ox * 0.95, z: fz + 0.5 + oz * 0.95 }
      z.moveTo(z.fenceSpot.x, z.fenceSpot.z)
    }
    const i = z.fenceIdx
    if ((S.fence.hp[i] ?? 0) <= 0) {
      if (z.wanderer) {
        z.fenceIdx = null
        return 'walk'
      }
      // breach: go for the defenders
      this.sentIn(z)
      return 'walk'
    }
    if (z.path) {
      z.step(dt)
      return 'walk'
    }
    const [fx, fz] = tiles[i]
    z.face(fx + 0.5, fz + 0.5, dt)
    // crowded back out of arm's reach: it pushes in again
    if (!z.wanderer && !z.def.boss && Math.hypot(fx + 0.5 - z.pos.x, fz + 0.5 - z.pos.z) > 1.75) {
      if (z.cool <= 0) {
        z.cool = rand(0.8, 1.6)
        if (this.canClimb(z)) this.startOver(z, i)
        else z.moveTo(z.fenceSpot.x, z.fenceSpot.z)
      }
      return 'walk'
    }
    if (z.cool <= 0) {
      z.cool = z.def.rate
      if (this.canClimb(z)) return this.startOver(z, i), 'walk'
      z.swing = 1
      // a river at the camp's back takes some of the weight off the wall
      this.hitWall(i, z.dmg * (z.boss?.wall || 1) * siteFx('wall'), chance(0.35), z.wanderer ? fenceMax() * 0.25 : 0)
      this.sound('hit', z.pos, { throttle: 120 })
    }
    return 'attack'
  },
  hitWall(i, hit, chips, floor = 0) {
    const [fx, fz] = this.fence.tiles[i]
    const mx = fenceMax()
    const was = S.fence.hp[i] ?? mx
    S.fence.hp[i] = Math.max(floor, was - hit)
    if (chips) this.fx.burst(new THREE.Vector3(fx + 0.5, 1, fz + 0.5), S.fence.level >= 2 ? '#8a8e92' : '#8a6a48', 3, 1.5, 0.5, 2)
    if (S.fence.hp[i] <= 0) {
      this.fence.refresh()
      sfx('dismantle')
      this.fx.burst(new THREE.Vector3(fx + 0.5, 1, fz + 0.5), '#8a6a48', 22, 3, 1, 3)
      this.fx.dust(new THREE.Vector3(fx + 0.5, 0.3, fz + 0.5), 8)
      view.rig.shake = Math.max(view.rig.shake || 0, 0.6)
      if (this.t - (this.breachT ?? -99) > 12) this.game.ui?.toast('The wall is breached!', 'bad')
      this.breachT = this.t
    } else if (S.fence.hp[i] < mx * 0.5 && was >= mx * 0.5) this.fence.refresh()
  },

  // ---------------------------------------------------------------- input during a raid
  selectDefender(a) {
    for (const s of this.squad) s.select(false)
    this.selectedDef = a && !a.downed ? a : null
    if (this.selectedDef) this.selectedDef.select(true)
    this.game.ui?.raidHud(true)
  },
  onRaidTap(x, y, e) {
    if (this.aiming) return this.aimTap(x, y, e)
    const hit = pickAt(x, y, [...this.squad.map((a) => a.root), ...this.zombies.filter((z) => !z.dead).map((z) => z.root)])
    const pk = hit?.pick
    const command = e.button === 2 || !!this.selectedDef
    if (pk?.type === 'defender' && e.button !== 2) {
      const a = pk.a
      if (a.downed && this.selectedDef && this.selectedDef !== a) this.selectedDef.command({ type: 'revive', a })
      else this.selectDefender(a)
      sfx('select')
      return
    }
    const p = groundAt(x, y)
    if (pk?.type !== 'zombie' && p && this.nightTap(p)) return
    if (!this.selectedDef) return
    if (pk?.type === 'zombie' && command) {
      this.selectedDef.command({ type: 'attack', z: pk.z })
      sfx('move')
      return
    }
    if (p && !this.selectedDef.tower && !this.selectedDef.over && (e.button === 2 || e.button === 0)) {
      const a = this.selectedDef
      // placed by hand: this one stays there whatever side they come from
      a.held = true
      a.post = { x: p.x, z: p.z }
      a.command({ type: this.inYard(a.pos) ? 'move' : 'go', x: p.x, z: p.z })
      this.fx.ring(p)
      sfx('move')
    }
  },
  onRaidHover(x, y) {
    if (this.aiming) {
      const p = groundAt(x, y)
      if (p) this.moveAim(p.x, p.z)
      document.body.style.cursor = 'crosshair'
      return
    }
    const hit = pickAt(x, y, [...this.squad.map((a) => a.root), ...this.zombies.filter((z) => !z.dead).map((z) => z.root)])
    document.body.style.cursor = hit?.pick?.type === 'zombie' && this.selectedDef ? 'crosshair' : hit ? 'pointer' : ''
  },
  onRaidKey(e) {
    const n = parseInt(e.key, 10)
    if (n >= 1 && n <= this.squad.length) this.selectDefender(this.squad[n - 1])
    const k = e.key.toLowerCase()
    const pw = !e.ctrlKey && !e.metaKey && Object.keys(POWERS).find((q) => POWERS[q].key === k)
    if (pw && !e.repeat) return this.pressPower(pw)
    if (e.key === 'Enter' && this.hordeState()?.p === 'rest') return this.callWave()
    if (e.key === 'Escape') {
      if (this.aiming) return this.cancelPower()
      this.selectDefender(null)
    }
  },

  // ---------------------------------------------------------------- tick
  updateRaid(dt) {
    const R = S.raid
    R.t += dt
    // the chevrons pulse while the dead are still coming, then fade
    for (const g of this.raidArrows || []) {
      const m = g.children[0].material
      m.opacity = R.phase === 'rest' || R.wt < 5 ? 0.55 + 0.4 * Math.sin(R.t * 4) : Math.max(0, m.opacity - dt * 0.6)
    }
    this.tickNight(dt)
    // the great one comes with the last wave
    if (R.boss && !R.bossIn && R.phase === 'wave' && R.wave === R.plan.length - 1 && R.wt > 4) {
      R.bossIn = R.t
      this.spawnRaidZombie(R.boss)
    }
    this.hazards?.update(dt)
    for (const a of this.squad) {
      if (a.tower && !a.downed && !a.over) {
        const v = this.stationViews.get(a.tower.id)
        a.pos.y = v?.info.platformY || 3
      }
      if (a.fp) a.fpUpdate(dt)
      else a.update(dt)
    }
    for (const z of this.zombies) z.update(dt)
    const ground = [...this.squad.filter((a) => !a.tower), ...this.zombies.filter((z) => !z.dead)].filter((a) => !a.over)
    for (const a of ground) a.separate(dt, ground)
    this.updateDefenses(dt, this.zombies)
    this.zombies = this.zombies.filter((z) => {
      if (z.dead && z.deadT > 7 && !z.keep) {
        this.dropZombie(z)
        return false
      }
      return true
    })
    this.tickStragglers(dt)
    const bz = this.bossZ
    // daylight, near enough: it goes home. Its horde goes first or, if it
    // has been soaking up all the fire, along with it
    if (bz && !bz.dead && !this.bossLeft && R.spawned >= R.count && (R.t - R.bossIn > 330 || (R.t - R.bossIn > 260 && this.zombies.every((z) => z.dead || z === bz || z.extra)))) {
      this.bossLeft = true
      this.game.ui?.toast(`${bz.boss.name} has had enough for one night.`, 'warn')
      for (const z of this.zombies) if (!z.dead) this.dropZombie(z)
      this.zombies = this.zombies.filter((z) => z.dead)
    }
    const done = R.spawned >= R.count && (!R.boss || R.bossIn) && this.zombies.every((z) => z.dead && !(z.def.boss && z.deadT < 3.4))
    const lost = this.squad.length === 0 || this.squad.every((a) => a.downed)
    if (done || (lost && R.spawned >= R.count && R.t > 20) || (lost && R.phase !== 'rest' && (this.lostT = (this.lostT || 0) + dt) > 12)) this.endRaid(!lost)
  },
  // The horde never forgets why it came: one that has lost its prey is set on
  // the nearest defender again. And if nothing at all happens for a long
  // while (nobody falls, nothing breaks), whoever is left wanders off.
  tickStragglers(dt) {
    const R = S.raid
    if ((this.rallyT -= dt) <= 0) {
      this.rallyT = 2
      const up = this.squad.filter((a) => !a.downed && !a.tower)
      for (const z of this.zombies) {
        if (z.dead || !['idle', 'wander', 'investigate'].includes(z.state)) continue
        const b = bounds()
        const inside = z.pos.x > b.x0 && z.pos.x < b.x1 + 1 && z.pos.z > b.z0 && z.pos.z < b.z1 + 1
        if (!inside) {
          z.state = 'fence'
          z.fenceIdx = null
        } else if (up.length) {
          z.target = up.reduce((a, c) => (z.dist(a) < z.dist(c) ? a : c))
          z.state = 'chase'
        }
      }
    }
    // a quiet stretch with some still out there: whoever is free goes along
    // the wall to where they are
    if (this.quietT > 12 && this.rallyT === 2) {
      const left = this.zombies.filter((z) => !z.dead)
      const free = this.squad.filter((a) => !a.downed && !a.tower && !a.order && !a.path && a !== this.selectedDef)
      const b = bounds()
      const range = (a) => (a.st?.range || 1)
      for (const z of left.slice(0, 3)) {
        const x = clamp(z.pos.x, b.x0 + 1.6, b.x1 - 0.6)
        const zz = clamp(z.pos.z, b.z0 + 1.6, b.z1 - 0.6)
        free.sort((p, q) => (range(q) > 3) - (range(p) > 3) || p.dist(z) - q.dist(z))
        for (const a of free.splice(0, 3)) if (Math.hypot(a.pos.x - x, a.pos.z - zz) > 3) a.command({ type: 'move', x: x + rand(-1, 1), z: zz + rand(-1, 1) })
      }
    }
    if (R.spawned < R.count) return
    const sig = `${Math.round((this.bossZ?.hp || 0) / 20)}|${R.killed}|${this.zombies.filter((z) => z.dead).length}|${this.squad.filter((a) => a.downed).length}|${S.fence.hp.filter((h) => h <= 0).length}`
    if (sig !== this.quietSig) {
      this.quietSig = sig
      this.quietT = 0
    } else if ((this.quietT += dt) > 75) {
      this.quietT = 0
      const left = this.zombies.filter((z) => !z.dead)
      if (!left.length) return
      for (const z of left) this.dropZombie(z)
      this.zombies = this.zombies.filter((z) => z.dead)
      log(left.length > 1 ? `The last ${left.length} of the horde lost the scent and wandered off.` : 'The last of the horde lost the scent and wandered off.')
    }
  },
  endRaid(won) {
    const R = S.raid
    const report = { count: R.count, waves: R.plan.length, wave: Math.min(R.plan.length, R.wave + 1), streak: R.best || 0, boom: R.boom || 0, got: R.got || null, patched: Math.round(R.mended || 0), killed: R.killed, injured: [], dead: [], lost: {}, won, guns: this.defReport() }
    for (const a of this.squad) {
      const s = a.data
      deed(s, 'raids')
      if (a.downed) {
        s.status = 'injured'
        s.hp = Math.max(1, a.maxHp * 0.1)
        report.injured.push(s.first)
      } else {
        s.hp = Math.max(1, a.hp)
        if (a.hp < a.maxHp * 0.3) {
          s.status = 'injured'
          report.injured.push(s.first)
        }
      }
      const w = this.people.list.get(s.id)
      if (w) {
        w.pos.set(a.pos.x, 0, a.pos.z)
        w.y = 0
        w.goal = null
        w.think = 0
      }
      a.remove()
    }
    if (!won) {
      S.lastBreach = S.time
      for (const k of ['food', 'water', 'meds', 'fuel']) {
        const l = Math.floor(S.res[k] * rand(0.15, 0.35))
        S.res[k] -= l
        report.lost[k] = l
      }
      const victims = this.squad.filter((a) => a.downed)
      if (victims.length && victims.length === this.squad.length) {
        // overrun: nobody was left standing, and the horde was in among them
        const dead = victims.filter(() => chance(0.45))
        if (!dead.length) dead.push(pick(victims))
        for (const v of dead) {
          killSurvivor(v.data, 'Killed when the horde overran the camp')
          report.dead.push(v.data.first)
        }
      } else if (victims.length && chance(0.6)) {
        const v = pick(victims)
        killSurvivor(v.data, 'Killed when the horde overran the camp')
        report.dead.push(v.data.first)
      }
      addMoraleEvent('The horde broke through', -18, 2)
      S.stats.raidsLost = (S.stats.raidsLost || 0) + 1
    } else {
      addMoraleEvent('Held the wall', 8, 1)
      if (R.blood) S.stats.bloodMoons = (S.stats.bloodMoons || 0) + 1
    }
    // how it went for the one at the head of them
    if (R.boss) {
      const z = this.bossZ
      const b = bossNow()
      const hp = z ? Math.max(0, z.hp) : b?.hp ?? 0
      report.boss = { kind: R.boss, dead: !!z?.dead, hp: hp / (z?.maxHp || b?.max || 1), by: z?.by || null }
    }
    this.lostT = 0
    // the dead lie where they fell a little longer, then sink away
    this.zombies.forEach((z, i) => {
      if (!z.dead || z.def.boss) return void this.dropZombie(z)
      this.sinkBody(z)
      z.keep = false
      z.still = false
      z.deadT = 3.9 - (i % 40) * 0.05
    })
    this.fallen = this.zombies.filter((z) => z.dead && !z.def.boss)
    this.endNight()
    this.zombies = []
    this.squad = []
    this.selectedDef = null
    this.bossZ = null
    this.bossLeft = false
    this.hazards?.clear()
    S.raid = null
    this.mode = 'base'
    S.stats.raids++
    completeGoal('surviveHorde')
    if (R.finale && NET.role !== 'client') S.finale = null
    // a guest who fought for the camp reports back; the host plans the next one
    const net = this.game.net
    if (NET.role !== 'client') {
      bossRaidEnd(report)
      scheduleRaid()
    }
    setAmbience(0.035)
    this.clearRaidArrows()
    this.people.setVisible(true)
    this.people.sync()
    this.fence.refresh()
    this.game.ui?.raidHud(false)
    if (won) {
      this.game.ui?.hordeHeld?.(report)
      this.celebrate(5)
    } else this.game.ui?.banner?.('They broke through', 'The camp was ransacked', 'bad')
    log(won ? `The horde is dead. ${report.killed} zombies put down.` : 'The horde broke through and ransacked the camp.', won ? 'good' : 'bad')
    if (net?.captain) net.captainDone(report, R.finale)
    if (R.finale && NET.role !== 'client') return finishGame(won)
    // the camp fell with them: the ending has the floor
    if (S.over) return
    // the report once the banner has had its moment
    setTimeout(() => this.game.ui?.raidReport(report), won ? 5600 : 3300)
  },

  // ---------------------------------------------------------------- night wanderers
  removeWanderers() {
    for (const z of this.wanderers || []) z.remove()
    this.wanderers = []
  },
  // What is left of a horde once it is over.
  tickFallen(dt) {
    if (!this.fallen?.length) return
    this.fallen = this.fallen.filter((z) => {
      z.update(dt)
      if (z.deadT <= 7) return true
      this.dropZombie(z)
      return false
    })
  },
  updateWanderers(dt, night) {
    this.wanderers ||= []
    this.squad = []
    this.wanderT = (this.wanderT ?? rand(20, 50)) - dt
    // hens and goats make noise: more of the dead come sniffing round
    const pens = S.stations.filter((st) => STATIONS[st.type].livestock && st.level > 0 && (st.flock ?? 1) > 0)
    if (night > 0.6 && this.wanderT <= 0 && this.wanderers.length < 4 + pens.length) {
      this.wanderT = rand(40, 90) / (1 + 0.5 * pens.length)
      const n = chance(0.3) ? 2 : 1
      for (let i = 0; i < n; i++) this.spawnWanderer(pens.length && chance(0.6) ? pick(pens) : null)
    }
    if (!this.wanderers.length) return
    for (const z of this.wanderers) {
      z.wanderLife = (z.wanderLife ?? 0) + dt
      if (z.wanderLife > 70 && !z.dead && z.state === 'fence') {
        // give up and drift away into the dark
        z.state = 'idle'
        z.fenceIdx = null
        const b = bounds()
        z.moveTo(z.pos.x + (z.pos.x < (b.x0 + b.x1) / 2 ? -12 : 12), z.pos.z + (z.pos.z < (b.z0 + b.z1) / 2 ? -12 : 12))
      }
      z.update(dt)
    }
    this.towerGuards(dt)
    this.updateDefenses(dt, this.wanderers)
    this.wanderers = this.wanderers.filter((z) => {
      if ((z.dead && z.deadT > 7) || (z.wanderLife > 95 && !z.dead)) {
        z.remove()
        return false
      }
      return true
    })
  },
  spawnWanderer(near = null) {
    const b = bounds()
    // drawn by animals: come in on the side nearest them
    let side = pick(['n', 'e', 'w', 's'])
    if (near) {
      const d = { w: near.x - b.x0, e: b.x1 - near.x, n: near.z - b.z0, s: b.z1 - near.z }
      side = Object.keys(d).sort((p, q) => d[p] - d[q])[0]
    }
    const out = rand(10, 16)
    let x = side === 'w' ? b.x0 - out : side === 'e' ? b.x1 + out : rand(b.x0, b.x1)
    let z = side === 'n' ? b.z0 - out : side === 's' ? b.z1 + out : rand(b.z0, b.z1)
    const n = this.grid.nearestOpen(x, z, 6)
    if (!n) return
    const zz = new ZombieAgent(this, chance(0.8) ? 'walker' : 'crawler', n.x + 0.5, n.z + 0.5, clamp(1 + Math.floor(day() / 5), 1, 4))
    zz.state = 'fence'
    zz.wanderer = true
    this.wanderers.push(zz)
  },
  // Watchtower guards pick off wanderers with their own weapons.
  towerGuards(dt) {
    for (const st of S.stations) {
      if (st.type !== 'watchtower' || st.level < 1 || st.building) continue
      const v = this.stationViews.get(st.id)
      if (!v) continue
      for (const s of workersOf(st)) {
        if (s.status !== 'ok') continue
        const w = this.people.list.get(s.id)
        if (!w || w.path || w.manual) continue
        w.guardCool = (w.guardCool ?? rand(0.5, 1.5)) - dt
        const stt = survivorStats(s)
        const range = stt.gun ? Math.max(14, stt.range * 1.5) : 9
        let best = null
        let bd = range
        for (const z of this.wanderers) {
          if (z.dead) continue
          const d = Math.hypot(z.pos.x - w.pos.x, z.pos.z - w.pos.z)
          if (d < bd) {
            bd = d
            best = z
          }
        }
        if (!best || w.guardCool > 0) continue
        w.guardCool = stt.gun ? Math.max(0.8, stt.rate * 1.6) : 2.2
        w.shootT = 0.7
        w.heading = Math.atan2(best.pos.x - w.pos.x, best.pos.z - w.pos.z)
        const from = new THREE.Vector3(w.pos.x, w.pos.y + 1.4, w.pos.z)
        if (stt.gun && stt.ammoType && S.res[stt.ammoType] <= 0) continue
        if (stt.gun) {
          if (stt.ammoType) S.res[stt.ammoType] -= 1
          this.fx.muzzle(from)
          this.fx.tracer(from, best.chestPos(1.1))
          if (this.nearCamera(from)) sfx(stt.weaponId === 'rifle' ? 'rifle' : 'pistol', 80)
        } else {
          // no gun: throw stones from the tower
          this.fx.tracer(from, best.chestPos(1.1), '#a89a80')
        }
        const dmg = (stt.gun ? stt.dmg : 10) * (1 + STATIONS.watchtower.towerDmg[st.level - 1])
        if (chance(stt.gun ? 0.7 : 0.5)) best.hurt(dmg, null)
      }
    }
  },
}
