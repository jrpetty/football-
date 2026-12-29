// Finding one of the four weapons there is only one of (data.js: named;
// world/named.js for what they do), mixed into Mission. It takes staying
// till the street is all but lost: overrun, now and then; no way out, more
// often than not, and surer every time it wasn't there. Opened, it comes up
// out of the crate into its own light, and whoever found it can use it on
// the spot to get everyone home.
import * as THREE from 'three'
import { view } from '../render/view.js'
import { screenIs, buzz } from '../core/touch.js'
import { ITEMS, NAMED, RARITY } from '../game/data.js'
import { S, addItem, removeItem, itemOf } from '../game/state.js'
import { bringNamed } from '../game/named.js'
import { sfx } from '../core/audio.js'
import { h, chance, clamp, pick } from '../core/util.js'
import { hideBody } from './missionfp.js'
import { weaponModel } from '../models/weapons.js'

const GOLD = RARITY.legendary.color
const SHOW = 5.2 // how long it hangs in the light, in seconds
const CARD = 13
const LOAD = 4
const ease = (t) => t * t * (3 - 2 * t)
const back = (t) => 1 + 2.2 * (t - 1) ** 3 + 1.2 * (t - 1) ** 2
const _v = new THREE.Vector3()

export const LegendMixin = {
  // Is this stage's find one of the four? (null, or which)
  namedPrize(k, last) {
    if (k < last - 1) return null
    const left = NAMED.filter((id) => !S.items.some((i) => i.id === id) && !this.prizes.some((p) => p.id === id))
    if (!left.length) return null
    const miss = S.namedMiss || 0
    const p = k >= last ? 0.22 + this.level * 0.05 + miss * 0.1 : 0.05 + this.level * 0.015 + miss * 0.03
    // each one already home puts the next further off
    if (chance(p / (1 + (NAMED.length - left.length) * 0.6))) return pick(left)
    if (k >= last) S.namedMiss = miss + 1
    return null
  },

  // Somebody opened it.
  legendFind(c, id, a) {
    S.namedMiss = 0
    this.legendShow(c, id, a?.data.first || 'Somebody', a)
    if (this.coop) this.coopEv?.push(['find', c.id, id, a?.data.first || ''])
  },
  // What everyone sees: a = who holds it, when it is one of ours to use.
  legendShow(c, id, who, a = null) {
    this.legendDone()
    const root = this.levelRoot[this.levelOf(c.x)] || this.scene
    const y = this.floorY(c.x, c.z)
    const g = new THREE.Group()
    const m = weaponModel(id)
    // lit from within a little: it is the one thing to look at, day or night
    const own = []
    m.traverse((o) => {
      if (!o.isMesh || !o.material?.emissive || o.material.emissiveIntensity > 1.2) return
      o.material = o.material.clone()
      own.push(o.material)
      o.material.emissive.set('#ffc870').multiplyScalar(0.16)
      o.material.emissiveIntensity = 1
      o.castShadow = false
    })
    // hung by its middle, so it turns about itself
    const box = new THREE.Box3().setFromObject(m)
    m.position.sub(box.getCenter(new THREE.Vector3()))
    const spin = new THREE.Group()
    spin.add(m)
    spin.scale.setScalar(0.01)
    g.add(spin)
    const beam = new THREE.Mesh(new THREE.CylinderGeometry(0.75, 1.15, 11, 28, 1, true), this.prizeBeam(GOLD))
    beam.position.y = 5.5
    // (only its far side: what hangs in it stays clear)
    beam.material.side = THREE.BackSide
    beam.renderOrder = 4
    g.add(beam)
    g.position.set(c.x, y, c.z)
    root.add(g)
    // clear of the walls from above; at eye level when you are standing there
    const hy = this.fpOn ? Math.max(1.5, (c.box ? c.box.max.y - y : 1) + 0.55) : 2.75
    const big = this.fpOn ? 1.15 : 2.7
    // side on to whoever is looking, once it is up
    const at = this.mapXZ(c.x, c.z)
    const yaw = Math.atan2(view.camera.position.x - at.x, view.camera.position.z - at.z) + Math.PI / 2
    this.legend = { g, spin, beam, id, c, a, y, own, hy, big, yaw, fp: !!this.fpOn, t: 0, mote: 0 }
    document.body.classList.add('finding')
    sfx('legend')
    buzz([40, 60, 40, 60, 120])
    this.fx.ring(_v.set(c.x, y, c.z).clone(), GOLD, 5)
    // alone, the world holds its breath; with friends it can't
    if (!this.coop) {
      this.game.slowmo = Math.max(this.game.slowmo || 0, 2.2)
      if (!this.fpOn) {
        const p = this.mapXZ(c.x, c.z)
        const R = view.rig
        this.legend.cam = { dist: R.distGoal, near: Math.min(R.distGoal, innerWidth < innerHeight ? 15 : 11) }
        if (this.F) this.setView(this.levelOf(c.x))
        // (looking a little past it, so it hangs clear above the card)
        const cx = view.camera.position.x - p.x
        const cz = view.camera.position.z - p.z
        const l = Math.hypot(cx, cz) || 1
        R.focus(p.x - (cx / l) * 1.5, p.z - (cz / l) * 1.5)
        R.distGoal = this.legend.cam.near
      }
    }
    this.legendCard(id, who, a)
  },
  legendCard(id, who, a) {
    this.legendEl?.remove()
    const I = ITEMS[id]
    const key = screenIs.touch ? null : h('kbd', 'U')
    const mine = a && !this.coop
    const el = h(
      'div.findcard',
      { style: { '--c': GOLD } },
      h('small', `${who ? `${who} found` : 'Found'} · one of a kind`),
      h('b', I.name),
      h('p', I.power),
      h('i', I.lore),
      h('div.fc-btns', mine ? h('button.btn.go.small', { onclick: () => this.legendTake() }, 'Use it now ', key) : null, h('button.btn.small.ghost', { onclick: () => this.legendFold() }, mine ? 'Keep it safe' : 'Good')),
    )
    this.root.append(el)
    this.legendEl = el
    this.legendT = CARD
  },
  legendFold() {
    const el = this.legendEl
    this.legendEl = null
    if (!el) return
    el.classList.add('out')
    setTimeout(() => el.remove(), 350)
  },
  // Whoever found it swaps to it there and then.
  legendTake() {
    const L = this.legend || this.legendWas
    const a = L?.a
    if (!a || this.coop || this.over || a.dead) return
    this.legendFold()
    if (a.downed) return this.toast(`${a.data.first} is down.`, 'bad')
    // out of the pack, or off the pile that didn't fit in it
    const k = a.pack.items.indexOf(L.id)
    if (k >= 0) {
      a.pack.items.splice(k, 1)
      a.pack.load -= LOAD
    } else {
      const st = this.containers.find((c) => c.stash?.some((f) => f.item === L.id))
      if (!st) return
      st.stash = st.stash.filter((f) => f.item !== L.id)
      if (!st.stash.length) {
        st.stash = null
        st.label?.el.classList.remove('stash')
      }
    }
    const it = addItem(L.id, { q: 1, cond: 100 })
    ;(this.taken ||= []).push(it.uid)
    a.data.equip.weapon = it.uid
    a.refreshStats()
    // (through their eyes it is the view model that holds it)
    if (this.fpOn && a === this.fpA) hideBody(a.ch, !this.fpBodyOn)
    a.reloadT = 0
    this.legendWas = null
    this.legendDone()
    sfx('crankUp')
    this.toast(`${a.data.first} has ${ITEMS[L.id].name}. ${ITEMS[L.id].power.split('. ')[0].replace(/\.$/, '')}.`, 'good')
    this.updateHaul()
  },
  legendDone() {
    const L = this.legend
    if (!L) return
    this.legend = null
    this.legendWas = L
    document.body.classList.remove('finding')
    L.g.parent?.remove(L.g)
    L.beam.geometry.dispose()
    L.beam.material.dispose()
    for (const m of L.own) m.dispose()
    if (L.cam && !this.fpOn && Math.abs(view.rig.distGoal - L.cam.near) < 0.5) view.rig.distGoal = L.cam.dist
  },
  // dt: real seconds, whatever the world is doing
  legendTick(dt) {
    if (this.legendEl && (this.legendT -= dt) <= 0) this.legendFold()
    const L = this.legend
    if (!L) return
    L.t += dt
    const t = L.t
    const up = back(clamp((t - 0.35) / 1.1, 0, 1))
    const out = ease(clamp((t - SHOW + 0.7) / 0.7, 0, 1))
    L.spin.scale.setScalar(Math.max(0.01, L.big * clamp((t - 0.3) / 0.7, 0, 1) * (1 - out)))
    L.spin.position.y = 0.7 + up * (L.hy - 0.7) + Math.sin(t * 1.9) * 0.05
    L.spin.rotation.set(L.fp ? 0.12 : 0.28, L.yaw + (t - 1.9) * 0.85 - (1 - up) * 5, 0, 'YXZ')
    // (thinner close to the eye, so in first person it is not a wall of gold)
    L.beam.material.opacity = 0.95 * ease(clamp(t / 0.5, 0, 1)) * (1 - out)
    L.beam.scale.set(1 + Math.sin(t * 3) * 0.03, 1, 1 + Math.sin(t * 3) * 0.03)
    // gold dust going up in it, and a burst as it stops rising
    L.mote += dt * 26 * (1 - out)
    while (L.mote > 1) {
      L.mote--
      const a = Math.random() * 6.3
      const r = 0.2 + Math.random() * 0.8
      this.legendMote(L, Math.cos(a) * r, 0.2 + Math.random() * 0.6, Math.sin(a) * r, 0, 1.2 + Math.random() * 1.3, 0, 1.6)
    }
    if (!L.lit && t > 0.8) {
      L.lit = true
      for (let i = 0; i < 42; i++) {
        const a = Math.random() * 6.3
        const u = Math.random() * 1.6 - 0.5
        const s = 2.4 + Math.random() * 2.2
        this.legendMote(L, 0, L.hy, 0, Math.cos(a) * s, u * s, Math.sin(a) * s, 0.8, 1.6)
      }
      this.fx.flash(_v.set(L.c.x + 0.6, L.y + L.hy + (L.fp ? 0.2 : 1), L.c.z + 0.6).clone(), '#ffce70', L.fp ? 9 : 46, 4.2, 14)
      this.fx.ring(_v.set(L.c.x, L.y, L.c.z).clone(), GOLD, 8)
      view.rig.shake = Math.max(view.rig.shake || 0, 0.18)
    }
    if (t >= SHOW) this.legendDone()
  },
  legendMote(L, x, y, z, vx, vy, vz, life, drag = 0.2) {
    const p = this.rmap(_v.set(L.c.x + x, L.y + y, L.c.z + z))
    this.fx.glow.spawn({ x: p.x, y: p.y, z: p.z, vx, vy, vz, drag, g: -0.2, life: life * (0.7 + Math.random() * 0.6), age: 0, s0: 0.085, s1: 0.02, a: 1, c0: _gold, c1: _amber, fadeIn: 0.05 })
  },

  // Home, with everything that was carried or in hand. Returns what to show
  // in the report besides the packs.
  legendHome(alive) {
    const out = []
    for (const u of this.taken || []) {
      const it = itemOf(u)
      if (!it) continue
      if (!alive && !this.squad.some((a) => a.data.equip.weapon === u)) {
        removeItem(u)
        continue
      }
      out.push(it)
    }
    this.taken = null
    return out
  },
  legendBrought(items) {
    for (const it of items) if (ITEMS[it.id].named) bringNamed(it, this.loc.name)
  },
  legendDispose() {
    this.legendEl?.remove()
    this.legendEl = null
    this.legendDone()
  },
}
const _gold = new THREE.Color('#ffd880').multiplyScalar(3)
const _amber = new THREE.Color('#ff9420').multiplyScalar(1.4)
