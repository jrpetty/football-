// Pushing your luck on a supply run, mixed into Mission. A street gets worse
// by stages, a little faster when the squad is loud: quiet, stirring, hunted,
// overrun, no way out. Each stage makes everything found better, and from the
// second on somebody spots one thing worth staying for, deeper in. The
// question comes up each time: one more room? Leave late and the van does not
// just start: the squad holds the green circle while the engine turns over,
// then drives out through whatever is in the road.
import * as THREE from 'three'
import { view } from '../render/view.js'
import { screenIs, buzz } from '../core/touch.js'
import { ITEMS, RARITY, RES, CONTAINERS } from '../game/data.js'
import { S, vehicleOf, placeOf, playerOf } from '../game/state.js'
import { sfx, setAmbience } from '../core/audio.js'
import { setIntensity } from '../core/music.js'
import { h, rand, rint, pick, chance, clamp, fmtTime } from '../core/util.js'
import { icon } from '../ui/icons.js'
import { ROOM_NAMES } from './missionvision.js'

// find: what searching turns up, against a quiet street. heat: loudness of the music.
export const STAGES = [
  { id: 'quiet', name: 'Quiet', find: 1, heat: 0.3 },
  { id: 'stirring', name: 'Stirring', find: 1.2, heat: 0.45, say: 'The street has noticed you.' },
  { id: 'hunted', name: 'Hunted', find: 1.5, heat: 0.65, say: 'The horde has found you.' },
  { id: 'overrun', name: 'Overrun', find: 2, heat: 0.85, say: 'They are coming from both ends of the street.' },
  { id: 'doomed', name: 'No way out', find: 2.6, heat: 1, say: 'Nobody has ever stayed this long.' },
]
export const HUNTED = 2
const LAST = STAGES.length - 1
// seconds between the horde arriving and each stage after it
const LATER = [55, 115]
// how long the engine takes, by stage
const CRANK = [0, 0, 4, 6, 8]
const PRIZE_RANK = [0, 1, 1.4, 2, 3]
const SLOT = { weapon: ['weapon', 'crew'], armor: ['armour', 'wall'], gear: ['gear', 'box'] }
const pct = (k) => `+${Math.round((k - 1) * 100)}%`
const _v = new THREE.Vector3()

export const RiskMixin = {
  riskInit() {
    this.heat = 0
    this.loud = 0
    this.stage = 0
    this.homing = false
    this.depart = null
    this.drive = null
    this.strayT = 14
    this.prizes = []
    this.riskLog = { stage: 0, extra: 0, prizes: [] }
    setIntensity(STAGES[0].heat)
  },
  // when each stage begins, in seconds of heat
  stageAt(k) {
    return k <= 0 ? 0 : k === 1 ? this.hordeIn * 0.5 : k === HUNTED ? this.hordeIn : this.hordeIn + LATER[k - HUNTED - 1]
  },
  findK() {
    return STAGES[this.stage || 0].find
  },
  // Loud work brings the next stage closer: at worst time runs double.
  addLoud(r, src) {
    if (src?.faction === 'zombie' || r < 9) return
    this.loud = Math.min(12, this.loud + (r - 7) * 0.055)
  },
  riskTick(dt) {
    if (this.drive) return this.driveTick(dt)
    const l = Math.min(this.loud, dt)
    this.loud -= l
    this.heat += dt + l
    if (this.stage < LAST && this.heat >= this.stageAt(this.stage + 1)) this.setStage(this.stage + 1)
    this.riskSpawn(dt)
    // running for it: fear lends a hand
    const rush = this.hordeOn ? 1.12 : 1
    for (const a of this.squad) a.speed = a.st.speed * rush
    this.fallTick(dt)
    if (this.depart) this.departTick(dt)
    for (const p of this.prizes) if (!p.done && (p.c.searched || p.c.gone)) this.closePrize(p)
  },
  setStage(k) {
    this.stage = k
    this.riskLog.stage = k
    if (k >= HUNTED && !this.hordeOn) {
      this.hordeOn = true
      this.spawnT = 0
      setAmbience(0.07)
    }
    const p = this.homing || this.depart ? null : this.showPrize(k)
    this.stageCue(k)
    this.askMore(k, p)
  },
  // what everyone on the run sees and hears when it gets worse
  stageCue(k) {
    const Z = STAGES[k]
    setIntensity(Z.heat)
    sfx(k === 1 ? 'spot' : 'alarm')
    if (k > HUNTED) sfx('scream')
    if (k >= HUNTED) {
      buzz(60)
      view.rig.shake = Math.max(view.rig.shake || 0, 0.35)
      // (a phone's card says it already)
      if (!screenIs.phone || this.homing || this.depart) this.game.ui.banner(Z.name, Z.say, 'bad', true)
    }
  },

  // ---------------------------------------------------------------- the dead
  // How many can be on their feet at once before no more are let in.
  liveMax() {
    return screenIs.phone || this.game.pipe.quality === 'low' ? 18 : 30
  },
  riskSpawn(dt) {
    const k = this.stage
    if (!k) return
    if (this.zombies.filter((z) => !z.dead).length >= this.liveMax()) return
    if (k === 1) {
      // one or two at a time, following their ears
      this.strayT -= dt
      if (this.strayT > 0) return
      this.strayT = Math.max(9, 21 - this.level * 1.6) * rand(0.8, 1.2)
      const z = this.spawnHorde()
      const a = z && pick(this.squad.filter((x) => !x.downed))
      if (!a) return
      z.target = null
      z.state = 'idle'
      z.alertTo(a.pos.x + rand(-5, 5), a.pos.z + rand(-5, 5))
      return
    }
    this.spawnT -= dt
    if (this.spawnT > 0) return
    const more = k - HUNTED
    // (a small house gets worse more gently than a hospital does)
    const up = 1 + Math.floor(more * (this.level > 2 ? 1 : 0.5))
    this.spawnT = Math.max(2.2, 8.5 - this.level) * (1 - more * (0.15 + this.level * 0.02)) * rand(0.8, 1.2)
    this.spawnHorde(up)
    if (chance(0.3 + this.level * 0.08 + more * 0.08)) this.spawnHorde(up)
    // at the end they come in packs
    if (more === 2 && chance(0.2)) for (let i = 0; i < 3; i++) this.spawnHorde(2)
  },
  // The ones who hear you run: a pack from the end of the street the van is
  // not pointing at, close enough to be a race.
  chasePack() {
    if (this.chased || !this.hordeOn) return
    this.chased = true
    const E = this.lv.evac
    const ends = [...this.lv.streetEnds].sort((a, b) => Math.hypot(this.center(...b).x - E.x, 0) - Math.hypot(this.center(...a).x - E.x, 0))
    const n = Math.min(2 + this.stage + Math.floor(this.level / 2), this.liveMax() + 4 - this.zombies.filter((z) => !z.dead).length)
    for (let i = 0; i < n; i++) this.spawnHorde(1, ends[0], i % 2 ? 'runner' : null)
    this.toast('They heard you run.', 'bad')
    sfx('scream')
  },

  // ---------------------------------------------------------------- worth staying for
  showPrize(k) {
    if (this.emptyRun) return null
    const place = this.once ? placeOf(this.loc.id) : null
    if (place && (place.pz || 0) >= LAST) return null
    const team = this.squad.filter((a) => !a.downed && !a.npc)
    if (!team.length) return null
    const E = this.lv.evac
    const e = this.mapXZ(E.x, E.z)
    const spots = []
    for (const c of this.containers) {
      if (c.searched || c.gone || c.stash || c.storyItem || c.needsKey || c.drive || c.carKeys || c.prize || c.barricade || c.def?.power || c.def?.isTrap) continue
      if (c.kind === 'trash' || c.kind === 'pump') continue
      // (no higher up than there is time to climb)
      if (this.levelOf(c.x) > k || !this.accessTile(c)) continue
      const p = this.mapXZ(c.x, c.z)
      const far = Math.hypot(p.x - e.x, p.z - e.z) + this.levelOf(c.x) * 7
      // somewhere new, further in each time, but not the far side of the world
      const s = Math.min(far, 14 + k * 7) + (this.vision?.exploredAt(c.x, c.z) ? 0 : 9) + (c.room ? 5 : 0) - (c.locked ? 3 : 0) + rand(0, 7)
      spots.push([s, c])
    }
    spots.sort((a, b) => b[0] - a[0])
    // a street picked clean still has its hiding places
    const c = !spots.length || chance(0.35) ? this.hiddenStash(k) || spots[0]?.[1] : spots[0][1]
    if (!c) return null
    // what it is: a rank for the stage, now and then one better
    // (or, this late, one of the four there is only one of: missionlegend.js)
    const named = this.namedPrize(k, LAST)
    let rank = named ? RARITY.legendary.rank : Math.floor(PRIZE_RANK[k] + (chance(PRIZE_RANK[k] % 1) ? 1 : 0))
    if (rank < 3 && chance(0.04 + this.level * 0.03)) rank++
    const pool = Object.keys(ITEMS).filter((id) => ITEMS[id].value > 0 && !ITEMS[id].named && RARITY[ITEMS[id].rarity].rank === rank && !this.prizes.some((p) => p.id === id))
    const id = named || pick(pool)
    if (!id) return null
    const p = { c, id, rank, slot: ITEMS[id].slot, k }
    this.prizes.push(p)
    if (place) place.pz = (place.pz || 0) + 1
    this.markPrize(c, rank, p.slot)
    if (this.coop) this.coopEv?.push(['prize', c.id, rank, p.slot])
    const who = pick(team)
    p.where = this.whereIs(c)
    if (named) this.toast(`${who.data.first}: “${pick(['Do you see that light', 'That is not a lamp. Look', 'I have only heard stories. Look'])}, ${p.where}.”`, 'good')
    else if (c.def.name === 'Hidden stash') this.toast(`${who.data.first}: “${pick(['Look at this. Somebody hid a crate', 'Wait. There is a stash', 'Hold on. Something is tucked away'])} ${p.where}.”`, 'good')
    else this.toast(`${who.data.first}: “${pick(['Hold on. There is something in the', 'I can see something good in the', 'Wait. Somebody left something in the', 'You want to see what is in the'])} ${c.def.name.toLowerCase()}, ${p.where}.”`, 'good')
    return p
  },
  // Somebody hid this and never came back for it: a crate nobody had noticed,
  // in a room deep inside, clear of the ways through.
  hiddenStash(k) {
    const lv = this.lv
    const g = lv.grid
    const E = lv.evac
    let best = null
    let bs = -1
    const pool = lv.spawns.inside.length ? lv.spawns.inside : lv.spawns.outside
    for (let t = 0; t < 60; t++) {
      const [i, j] = pick(pool)
      let ok = true
      for (let di = -1; di <= 1 && ok; di++) for (let dj = -1; dj <= 1 && ok; dj++) ok = g.open(i + di, j + dj) && !g.owner[g.i(i + di, j + dj)] && (!lv.reach || !!lv.reach[g.i(i + di, j + dj)])
      if (!ok) continue
      const p = this.center(i, j)
      if (this.levelOf(p.x) > k) continue
      if (this.squad.concat(this.zombies).some((a) => Math.hypot(a.pos.x - p.x, a.pos.z - p.z) < 1.3)) continue
      const m = this.mapXZ(p.x, p.z)
      const far = Math.hypot(m.x - E.x, m.z - E.z) + this.levelOf(p.x) * 7
      const s = Math.min(far, 14 + k * 7) + rand(0, 6)
      if (s > bs) (bs = s), (best = { i, j, ...p })
    }
    if (!best) return null
    const { i, j, x, z } = best
    const rm = lv.roomAt[j * lv.W + i]
    const c = { id: this.containers.length, kind: 'milcrate', def: { ...CONTAINERS.milcrate, name: 'Hidden stash' }, room: rm >= 0 ? this.containers.find((o) => o.room && lv.roomAt[o.tiles[0][1] * lv.W + o.tiles[0][0]] === rm)?.room || 'back room' : null, tiles: [[i, j]], x, z, rot: rand(0, Math.PI * 2), locked: false, searched: false, gone: false, open: 0, openGoal: 0, seed: 60 + k, bucket: 'hid' + this.levelOf(x) }
    c.box = this.pickBox(x - 0.5, z - 0.5, x + 0.5, z + 0.5, 1.1)
    c.label = view.labels.add(h('div.lootmark'), new THREE.Vector3(x, 1.5, z), { scene: this.scene, maxDist: 40 })
    g.set(i, j, 255, 0, c)
    this.containers.push(c)
    if (!this.buckets.has(c.bucket)) this.buckets.set(c.bucket, { list: [], group: null })
    this.buckets.get(c.bucket).list.push(c)
    this.buildBucket(c.bucket)
    return c
  },
  whereIs(c) {
    const r = c.room ? (ROOM_NAMES[c.room] || String(c.room).replace(/([A-Z])/g, ' $1')).toLowerCase() : 'outside'
    const k = this.levelOf(c.x)
    if (/^roof/.test(r)) return 'on the roof'
    return `${!c.room ? '' : /landing|stair|floor/.test(r) ? 'on the ' : 'in the '}${r}${k ? `, ${this.floorName(k).toLowerCase()}` : ''}`
  },
  // Its mark: a tag that shows through the dark, and a shaft of light on it.
  markPrize(c, rank, slot) {
    const R = Object.values(RARITY).find((r) => r.rank === rank) || RARITY.uncommon
    c.prize = { rank, slot }
    const el = c.label?.el
    if (el) {
      el.classList.add('prize')
      el.style.setProperty('--c', R.color)
      el.innerHTML = `<i>${icon(SLOT[slot]?.[1] || 'box')}</i><b>${R.name} ${SLOT[slot]?.[0] || 'find'}</b>`
      c.label.maxDist = 0
      c.label.anyFloor = true
    }
    // (the four stand under a taller one)
    const top = rank >= 4
    const g = top ? new THREE.CylinderGeometry(0.6, 0.95, 12, 26, 1, true) : new THREE.CylinderGeometry(0.42, 0.62, 5.4, 20, 1, true)
    const m = new THREE.Mesh(g, beamMat(R.color))
    m.position.set(c.x, (top ? 6 : 2.7) + this.floorY(c.x, c.z), c.z)
    m.renderOrder = 4
    ;(this.levelRoot[this.levelOf(c.x)] || this.scene).add(m)
    c.beam = m
    sfx(top ? 'legendNear' : 'rare')
  },
  clearPrize(c) {
    if (!c.prize) return
    c.prize = null
    if (c.beam) {
      c.beam.parent?.remove(c.beam)
      c.beam.geometry.dispose()
      c.beam.material.dispose()
      c.beam = null
    }
    const el = c.label?.el
    if (!el) return
    el.classList.remove('prize')
    el.innerHTML = ''
    c.label.maxDist = 40
    c.label.anyFloor = false
  },
  closePrize(p) {
    p.done = true
    this.clearPrize(p.c)
    if (this.riskCard?.prize === p.c) this.foldCard()
  },
  // Somebody opened it: what was in there, ahead of the usual finds.
  prizeIn(c, a) {
    const p = this.prizes?.find((x) => x.c === c && !x.done)
    if (!p) return []
    this.riskLog.prizes.push(ITEMS[p.id].name)
    ;(this.prizeIds ||= []).push(p.id)
    if (ITEMS[p.id].named) this.legendFind(c, p.id, a)
    else this.toast(`${ITEMS[p.id].name}! That was worth staying for.`, 'good')
    this.fx.burst(_v.set(c.x, 1.3 + this.floorY(c.x, c.z), c.z).clone(), RARITY[ITEMS[p.id].rarity].color, 26, 3.4, 0.7, 2, 1.2)
    const kinds = ['meds', 'electronics', 'parts', 'pammo', 'canned', 'fuel', 'metal'].filter((r) => RES[r])
    const out = [{ item: p.id }]
    for (let i = 0; i < 1 + Math.ceil(p.k / 2); i++) {
      const r = kinds.splice(Math.floor(Math.random() * kinds.length), 1)[0]
      out.push({ r, n: rint(3, 6) + this.level * 2 + p.k * 3 })
    }
    return out
  },
  // What a stage's better finds came to, for the way home.
  countExtra(found) {
    const k = this.findK()
    if (k <= 1) return
    for (const f of found) if (f.r) this.riskLog.extra += f.n * (1 - 1 / k)
  },

  // ---------------------------------------------------------------- one more room?
  packsWorth() {
    let n = 0
    for (const a of this.squad) {
      for (const v of Object.values(a.pack?.res || {})) n += v
      n += a.pack?.items.length || 0
    }
    return Math.round(n)
  },
  askMore(k, prize = null) {
    if (!this.root || this.over) return
    this.foldCard()
    // nobody of yours left to send
    if (!this.squad.some((a) => !a.npc && this.canOrder(a))) return
    const Z = STAGES[k]
    const c = prize?.c || null
    const R = c && Object.values(RARITY).find((r) => r.rank === c.prize?.rank)
    const left = this.containers.filter((x) => !x.searched && !x.gone && !x.def?.isTrap && !x.def?.power).length
    const risk = this.packsWorth()
    const stay = c ? h('span', h('b', { style: { color: R.color } }, `${R.name} ${SLOT[c.prize.slot][0]}`), ` ${prize.where || this.whereIs(c)}`) : h('span', left ? `${left} places still to search` : 'Nothing left to search')
    const key = (x) => (screenIs.touch ? null : h('kbd', x))
    const el = h(
      'div.riskcard' + (k >= HUNTED ? '.hot' : ''),
      h('div.rc-head', h('b', 'One more room?'), h('small', Z.name)),
      h('div.rc-row.up', h('i', { html: icon('box') }), h('div', stay, h('small', `Everything you find: ${pct(Z.find)}`))),
      h('div.rc-row.down', h('i', { html: icon('horde') }), h('div', h('span', k === 1 ? 'The dead are drifting in' : k === 2 ? 'The horde is in the street' : 'More of them, faster'), h('small', risk ? `${risk} things in your packs, lost if you fall` : 'Nothing in your packs to lose yet'))),
      h('div.rc-btns', h('button.btn.small', { onclick: () => this.oneMore(c) }, 'One more room ', key('N')), h('button.btn.go.small', { onclick: () => this.fallBack() }, 'Get out ', key('B'))),
      h('i.rc-time'),
    )
    this.root.append(el)
    this.riskCard = { el, prize: c, until: performance.now() + 15000 }
  },
  foldCard() {
    this.riskCard?.el.remove()
    this.riskCard = null
  },
  // Off to the thing worth staying for: the closest free pair of hands opens
  // it, the rest go along.
  oneMore(c = null) {
    if (this.over || this.drive) return
    c = c?.prize ? c : this.containers.find((x) => x.prize && !x.searched && !x.gone)
    this.foldCard()
    this.homing = false
    if (this.depart) this.stopDepart()
    const team = this.squad.filter((a) => !a.npc && !a.downed && this.canOrder(a) && a !== this.fpA)
    if (!c) return this.toast('Nothing marked. Pick a room.')
    sfx('move')
    if (!this.fpOn) {
      if (this.F) this.setView(this.levelOf(c.x))
      const p = this.mapXZ(c.x, c.z)
      view.rig.focus(p.x, p.z)
    }
    if (!team.length) return
    team.sort((a, b) => this.fdist(a, { pos: c }) - this.fdist(b, { pos: c }))
    const opener = (c.locked && team.find((a) => a.st.picklock)) || team[0]
    c.smash = !!c.locked && !opener.st.picklock
    opener.command({ type: 'search', c })
    const at = this.accessTile(c, opener)
    team
      .filter((a) => a !== opener)
      .forEach((a, i) => {
        const n = at && this.grid.nearestOpen(at.x + (i % 2 ? 1 : -1) * (1 + (i >> 1)), at.z + 1, 3)
        const q = n ? { x: n.x + 0.5, z: n.z + 0.5 } : at
        if (q) a.command({ type: 'move', x: q.x, z: q.z })
      })
    this.toast(`${opener.data.first} goes for the ${c.def.name.toLowerCase()}.`)
  },
  // Everyone back to the van; it leaves by itself once they are all in.
  fallBack() {
    if (this.over || this.drive) return
    this.foldCard()
    const team = this.squad.filter((a) => !a.npc && !a.downed && this.canOrder(a))
    this.homing = true
    this.fallT = 0
    this.sendBack(team)
    sfx('horn')
    if (!this.remote) this.chasePack()
    if (!this.remote && !this.hordeOn) this.toast('Everyone back to the van.')
  },
  sendBack(team) {
    const E = this.lv.evac
    team.forEach((a, i) => {
      if (a === this.fpA) return
      const t = (i / Math.max(1, team.length)) * Math.PI * 2
      const r = team.length > 1 ? 1.4 : 0
      a.command({ type: 'move', x: E.x + Math.cos(t) * r, z: E.z + Math.sin(t) * r })
    })
  },
  inCircle(a, m = 0.3) {
    const E = this.lv.evac
    return Math.hypot(a.pos.x - E.x, a.pos.z - E.z) <= E.r + m
  },
  fallTick(dt) {
    if (!this.homing || this.depart) return
    this.fallT -= dt
    const up = this.squad.filter((a) => !a.downed)
    const down = this.squad.filter((a) => a.downed && !a.npc && !this.inCircle(a, 0.9))
    // somebody was knocked off the path home: send them on again
    if (this.fallT <= 0) {
      this.fallT = 1.2
      const lost = up.filter((a) => !a.npc && this.canOrder(a) && !this.inCircle(a) && (!a.order || (a.order.type === 'move' && !a.path)) && !a.work)
      if (lost.length) this.sendBack(lost)
    }
    if (!up.length || !up.every((a) => this.inCircle(a))) return
    if (down.length) {
      if (!this.downTold) this.toast(`${down.map((a) => a.data.first).join(' and ')} ${down.length > 1 ? 'are' : 'is'} still out there. Go back for them, or press Leave.`, 'bad')
      this.downTold = true
      return
    }
    this.leaveNow()
  },

  // ---------------------------------------------------------------- getting away
  // Out while it is quiet: they just go. Later the engine takes its time.
  leaveNow() {
    if (this.over || this.depart || this.drive) return
    this.foldCard()
    if (this.stage < HUNTED) return this.end('extracted')
    const wheels = !!this.vanGroup
    const v = vehicleOf(this.loadout.vehId)
    // one that is looked after starts sooner
    const worn = v ? clamp((70 - v.cond) / 70, 0, 1) * 2.5 : 0
    this.depart = { t: 0, dur: wheels ? CRANK[this.stage] + worn : CRANK[this.stage] * 0.55, wheels, crank: 0 }
    this.homing = false
    this.toast(wheels ? 'The engine is turning over. Hold the circle!' : 'Everyone together, then run for it!', 'bad')
  },
  stopDepart() {
    this.depart = null
  },
  departTick(dt) {
    const D = this.depart
    const up = this.squad.filter((a) => !a.downed)
    if (!up.length) return
    const out = up.filter((a) => !this.inCircle(a, 0.8))
    const down = this.squad.filter((a) => a.downed && !a.npc && !this.inCircle(a, 0.9))
    D.held = out.length ? 'out' : down.length ? 'down' : null
    if (!D.held) D.t += dt
    D.crank -= dt
    if (D.crank <= 0 && D.wheels) {
      D.crank = 1.25
      this.sound('truck', this.lv.van, { pitch: 0.75 + (D.t / D.dur) * 0.5, loud: 1.2 })
      this.noise(this.lv.van.x, this.lv.van.z, 24)
      this.fx.smoke(new THREE.Vector3(this.lv.van.x - 2.7, 0.5, this.lv.van.z), { size: 0.7, life: 1.6, color: '#4a4644', a: 0.5, vy: 0.6 })
      if (this.vanGroup) this.vanGroup.userData.kick = 1
    }
    if (this.vanGroup) {
      const u = this.vanGroup.userData
      u.kick = Math.max(0, (u.kick || 0) - dt * 2.4)
      this.vanGroup.position.y = Math.abs(Math.sin(this.time * 38)) * 0.03 * u.kick
      this.vanGroup.rotation.z = Math.sin(this.time * 31) * 0.012 * u.kick
    }
    if (D.t >= D.dur) this.startDrive()
  },
  // Clear lanes ahead of the van: a line down the road that steers round what
  // is parked in it.
  drivePath() {
    const lv = this.lv
    const from = Math.floor(lv.van.x + 3)
    const to = lv.x0 + lv.W0 - 2
    const lanes = []
    for (let z = lv.zRoad0 + 1.4; z <= lv.zRoad1 - 1.4; z += 0.5) lanes.push(z)
    const blocked = (x, z) => {
      for (const dz of [-0.9, 0, 0.9]) {
        const [i, j] = this.tile(x, z + dz)
        const own = lv.grid.owner[lv.grid.i(i, j)]
        if (own && own !== 'van') return true
      }
      return false
    }
    let cost = lanes.map((z) => Math.abs(z - lv.van.z) * 0.6)
    const back = []
    for (let x = from; x <= to; x++) {
      const next = []
      const b = []
      lanes.forEach((z, q) => {
        let best = 1e9
        let at = q
        for (let w = Math.max(0, q - 1); w <= Math.min(lanes.length - 1, q + 1); w++) {
          const c = cost[w] + Math.abs(w - q) * 0.4
          if (c < best) (best = c), (at = w)
        }
        next.push(best + (blocked(x, z) ? 40 : 0) + Math.abs(z - (lv.zRoad0 + lv.roadW / 2)) * 0.03)
        b.push(at)
      })
      cost = next
      back.push(b)
    }
    let q = cost.indexOf(Math.min(...cost))
    const pts = []
    for (let n = back.length - 1; n >= 0; n--) {
      pts.unshift(new THREE.Vector3(from + n, 0, lanes[q]))
      q = back[n][q]
    }
    const last = pts[pts.length - 1] || new THREE.Vector3(to, 0, lv.van.z)
    const path = [new THREE.Vector3(lv.van.x, 0, lv.van.z), ...pts.filter((_, n) => n % 3 === 1), new THREE.Vector3(last.x + 16, 0, last.z)]
    return new THREE.CatmullRomCurve3(path, false, 'centripetal')
  },
  startDrive() {
    const wheels = this.depart?.wheels
    this.depart = null
    if (this.fpOn) this.game.toggleFirstPerson?.(false)
    // anyone down inside the circle is dragged along
    for (const a of this.squad) {
      a.aboard = true
      a.work = null
      a.order = null
      a.path = null
      a.showProg?.(null)
      a.select(false)
    }
    this.selected.clear()
    document.body.classList.add('driving')
    this.closeMenu()
    this.setView?.(0)
    this.drive = { t: 0, s: 0, v: 0, wheels, hit: 0 }
    if (wheels) {
      const D = this.drive
      D.path = this.drivePath()
      D.len = D.path.getLength()
      for (const a of this.squad) this.hideAboard(a)
      sfx('truck')
      sfx('horn2')
      view.rig.follow = () => this.vanGroup.position
      view.rig.distGoal = view.rig.fitDist(24)
      this.toast('Go, go, go!', 'good')
    } else {
      const e = this.center(...[...this.lv.streetEnds].sort((a, b) => this.crowdAt(a) - this.crowdAt(b))[0])
      for (const a of this.squad) if (!a.downed) (a.command({ type: 'move', x: e.x + rand(-1, 1), z: e.z + rand(-1.5, 1.5) }), (a.speed = a.st.speed * 1.35))
      view.rig.follow = () => this.squad.find((a) => !a.downed)?.pos
      this.toast('Run!', 'good')
    }
  },
  crowdAt(end) {
    const p = this.center(...end)
    return this.zombies.reduce((n, z) => n + (!z.dead && Math.hypot(z.pos.x - p.x, z.pos.z - p.z) < 14 ? 1 : 0), 0)
  },
  hideAboard(a) {
    a.root.visible = false
    if (a.label) a.label.hidden = true
  },
  driveTick(dt) {
    const D = this.drive
    D.t += dt
    if (!D.wheels) {
      if (D.t > 2.6) this.end('extracted')
      return
    }
    D.v = Math.min(13, D.v + dt * 5.5)
    D.s += D.v * dt
    const u = clamp(D.s / D.len, 0, 1)
    const p = D.path.getPointAt(u)
    const t = D.path.getTangentAt(u)
    this.placeVan(p.x, p.z, Math.atan2(t.x, t.z), D)
    for (const a of this.squad) {
      a.pos.x = p.x
      a.pos.z = p.z
      this.hideAboard(a)
    }
    // whoever stands in the road
    for (const z of this.zombies) {
      if (z.dead || z.climb || this.levelOf(z.pos.x)) continue
      const dx = z.pos.x - p.x
      const dz = z.pos.z - p.z
      const f = dx * t.x + dz * t.z
      const s = dx * t.z - dz * t.x
      if (f < -1.2 || f > 3.1 || Math.abs(s) > 1.35) continue
      const big = z.def.boss ? 0.12 : z.def.scale > 1.05 ? 0.7 : 1
      z.hurt(D.v * 24 * big, null)
      D.v *= z.def.scale > 1.05 ? 0.72 : 0.94
      view.rig.shake = Math.max(view.rig.shake || 0, 0.5)
      buzz(25)
      if (z.dead) {
        D.hit++
        z.throwBody(t.x * D.v * 0.75 + rand(-1, 1), rand(2.4, 4.4), t.z * D.v * 0.75 + Math.sign(s || 1) * rand(1, 3))
        this.sound('hit', z.pos, { loud: 1.3 })
      } else z.stun = 1
    }
    if (u >= 0.999) this.end('extracted')
  },
  placeVan(x, z, ry, D = this.drive) {
    const g = this.vanGroup
    if (!g) return
    const turn = ry - (D?.ry ?? ry)
    if (D) D.ry = ry
    g.position.set(x, Math.abs(Math.sin(performance.now() / 45)) * 0.02, z)
    g.rotation.y = ry
    g.rotation.z = clamp(-turn * 1.4, -0.06, 0.06)
    if (Math.random() < 0.5) this.fx.dust(new THREE.Vector3(x - Math.sin(ry) * 2.4, 0.1, z - Math.cos(ry) * 2.4), 1)
    for (const l of this.vanLights || []) {
      l.position.set(x + Math.sin(ry) * 2.6, 1, z + Math.cos(ry) * 2.6)
      l.target.position.set(x + Math.sin(ry) * 14, 0, z + Math.cos(ry) * 14)
    }
    this.evacRing.visible = this.evacFill.visible = false
  },

  // ---------------------------------------------------------------- the meter
  updateRisk() {
    const D = this.depart
    const k = this.stage
    const Z = STAGES[k]
    const left = k < LAST ? this.stageAt(k + 1) - this.heat : 0
    const near = this.nearest()
    let cls = 'htimer risk s' + k
    let small
    let big
    let foot
    if (this.drive) {
      small = 'Getting away'
      big = 'Go'
      foot = ''
    } else if (D) {
      cls += ' on'
      small = D.held === 'out' ? 'Everyone in the circle' : D.held === 'down' ? 'Somebody is down' : D.wheels ? 'Starting the engine' : 'Getting ready to run'
      big = D.held ? 'Hold' : Math.max(0, D.dur - D.t).toFixed(1)
      foot = 'Hold the circle'
    } else {
      if (k >= HUNTED) cls += ' on'
      else if (left < 20) cls += ' warn'
      small = Z.name
      big = k < LAST ? fmtTime(Math.max(0, left)) : 'Get out'
      foot = k < LAST ? `until ${STAGES[k + 1].name.toLowerCase()}` : 'it will not get better'
    }
    if (this.loud > 0.4 && !D && !this.drive) cls += ' loud'
    const sig = [cls, small, big, foot].join('|')
    if (sig !== this.riskSig) {
      this.riskSig = sig
      this.timerEl.className = cls
      this.timerEl.innerHTML = `<small>${small}</small><b>${big}</b><span class="rk-foot">${foot}</span><span class="rk-pips${D ? ' prog' : ''}">${D ? '<i></i>' : STAGES.map((_, i) => `<i class="${i <= k ? 'on' : ''}"></i>`).join('')}</span>${Z.find > 1 ? `<span class="rk-find">Finds ${pct(Z.find)}</span>` : ''}`
      this.timerEl.dataset.tip = '<b>Danger</b>The longer you stay, the better everything you find and the more of them come. Noise speeds it up.'
    }
    if (D) this.timerEl.style.setProperty('--k', String(clamp(D.t / D.dur, 0, 1)))
    // breath on the neck
    this.root.classList.toggle('chased', this.hordeOn && near < 5.5 && !this.drive)
    const C = this.riskCard
    if (C) {
      const q = (C.until - performance.now()) / 15000
      if (this.paused) C.until += 150
      if (q <= 0 || this.depart || this.drive) this.foldCard()
      else C.el.style.setProperty('--k', String(q))
    }
    for (const c of this.containers) if (c.beam) c.beam.material.opacity = (c.prize?.rank >= 4 ? 0.62 : 0.34) + Math.sin(performance.now() / 420) * 0.1
  },
  prizeBeam: (color) => beamMat(color),
  nearest() {
    let d = 99
    for (const z of this.zombies) if (!z.dead && (z.state === 'chase' || this.remote)) for (const a of this.squad) if (!a.downed) d = Math.min(d, this.fdist(a, z))
    return d
  },
  // The one button: bring everybody back, then go.
  leaveButton() {
    const b = this.extractBtn
    const standing = this.squad.filter((a) => !a.downed)
    const n = standing.filter((a) => this.inCircle(a)).length
    const ready = standing.length > 0 && n === standing.length
    let txt
    if (this.drive || this.depart) txt = 'Leaving…'
    else if (ready) txt = this.remote ? `Waiting for ${playerOf(this.coop.run.leader)?.name || 'the leader'}` : 'Leave'
    else if (screenIs.phone) txt = this.homing ? `Back ${n}/${standing.length}` : 'Get out'
    else txt = this.homing ? `Coming back · ${n}/${standing.length}` : `Get out · ${n}/${standing.length} at van`
    const off = !!(this.drive || this.depart) || (ready && !!this.remote)
    if (b.disabled !== off) b.disabled = off
    if (b.textContent !== txt) b.textContent = txt
  },
  // Every place's own record holds how many it has given up (loot-once).
  riskReport(result) {
    const L = this.riskLog
    if (!L) return null
    if (result === 'extracted' && L.stage >= 3) S.stats.lateRuns = (S.stats.lateRuns || 0) + 1
    if (result === 'extracted' && L.stage >= LAST) S.stats.lastRuns = (S.stats.lastRuns || 0) + 1
    return { stage: L.stage, name: STAGES[L.stage].name, extra: Math.round(L.extra), prizes: L.prizes, hit: this.drive?.hit || 0 }
  },

  // ---------------------------------------------------------------- with friends
  riskFrame() {
    const D = this.depart
    const V = this.drive
    const f = [Math.round(this.heat * 10) / 10, this.stage, Math.round(this.loud * 10) / 10, D ? [Math.round(D.t * 10) / 10, Math.round(D.dur * 10) / 10, D.wheels ? 1 : 0, D.held || 0] : 0]
    if (V) {
      const g = this.vanGroup
      f.push(V.wheels && g ? [Math.round(g.position.x * 100) / 100, Math.round(g.position.z * 100) / 100, Math.round(g.rotation.y * 100) / 100] : 1)
    }
    return f
  },
  riskFrameIn(f) {
    if (!f) return
    const [heat, stage, loud, dep, drv] = f
    this.heat = heat
    this.loud = loud
    if (stage > this.stage) {
      this.stage = stage
      this.stageCue(stage)
      // the prize comes in the same breath: ask once it is marked
      setTimeout(() => {
        const c = this.containers.find((x) => x.prize && !x.searched && !x.gone)
        if (!this.homing) this.askMore(stage, c ? { c } : null)
      }, 250)
    }
    this.depart = dep ? { t: dep[0], dur: dep[1], wheels: !!dep[2], held: dep[3] || null } : null
    if (drv && !this.drive) {
      if (this.fpOn) this.game.toggleFirstPerson?.(false)
      document.body.classList.add('driving')
      this.foldCard()
      this.drive = { wheels: drv !== 1, hit: 0 }
      if (drv !== 1) {
        view.rig.follow = () => this.vanGroup?.position
        sfx('truck')
      }
    }
    if (drv && drv !== 1) this.drive.to = drv
  },
  riskJoinerTick(dt) {
    const D = this.drive
    if (!D?.to || !this.vanGroup) return
    const g = this.vanGroup.position
    const k = 1 - Math.exp(-dt * 12)
    this.placeVan(g.x + (D.to[0] - g.x) * k, g.z + (D.to[1] - g.z) * k, D.to[2])
    for (const a of this.squad) this.hideAboard(a)
  },
  riskDispose() {
    document.body.classList.remove('driving')
    this.foldCard()
    this.legendDispose()
    if (view.rig.follow && this.drive) view.rig.follow = null
    setIntensity(0.6)
    for (const c of this.containers) if (c.beam) c.beam.material.dispose()
  },
}

// A shaft of light, strongest at the foot.
function beamMat(color) {
  const c = new THREE.Color(color)
  const m = new THREE.MeshBasicMaterial({ color: c.multiplyScalar(1.5), transparent: true, opacity: 0.95, depthWrite: false, side: THREE.DoubleSide, blending: THREE.AdditiveBlending, alphaMap: beamTex(), fog: false })
  // soft at its edges, and gone as you walk up to it
  m.onBeforeCompile = (s) => {
    s.vertexShader = s.vertexShader.replace('void main() {', 'varying vec3 vBeamN;\nvarying vec3 vBeamV;\nvoid main() {').replace('#include <project_vertex>', '#include <project_vertex>\n  vBeamN = normalMatrix * normal;\n  vBeamV = mvPosition.xyz;')
    s.fragmentShader = s.fragmentShader
      .replace('void main() {', 'varying vec3 vBeamN;\nvarying vec3 vBeamV;\nvoid main() {')
      .replace('#include <alphamap_fragment>', '#include <alphamap_fragment>\n  diffuseColor.a *= pow(abs(dot(normalize(vBeamN), normalize(vBeamV))), 1.2) * smoothstep(1.2, 9.0, length(vBeamV));')
  }
  m.customProgramCacheKey = () => 'prizebeam'
  return m
}
let BEAM = null
function beamTex() {
  if (BEAM) return BEAM
  const cv = document.createElement('canvas')
  cv.width = 4
  cv.height = 128
  const x = cv.getContext('2d')
  const g = x.createLinearGradient(0, 0, 0, 128)
  g.addColorStop(0, '#000')
  g.addColorStop(0.55, '#3a3a3a')
  g.addColorStop(1, '#fff')
  x.fillStyle = g
  x.fillRect(0, 0, 4, 128)
  return (BEAM = new THREE.CanvasTexture(cv))
}
