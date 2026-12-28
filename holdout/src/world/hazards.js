// Fire and gas left lying about the camp by a fight at the wall. (Runs have
// their own: scenes/mission.js and missiontraps.js.) `harm` is off for a
// friend who only watches.
import * as THREE from 'three'
import { makeFlame, dropFlame } from '../render/fx.js'

const _p = new THREE.Vector3()
export class Hazards {
  constructor(world) {
    this.W = world
    this.list = []
  }
  add(kind, x, z, r, life, harm = true) {
    const it = { kind, x, z, r, life, t: 0, tick: 0.3, harm, grp: null, light: null }
    if (kind === 'fire') {
      const g = (it.grp = new THREE.Group())
      g.position.set(x, 0.02, z)
      const n = Math.max(3, Math.round(r * 3))
      for (let i = 0; i < n; i++) {
        const fl = makeFlame(0.7 + Math.random() * 0.5, 0.9 + Math.random() * 0.9, 2.3, i % 3 !== 0)
        const a = Math.random() * 6.28
        const d = Math.sqrt(Math.random()) * r * 0.85
        fl.position.set(Math.cos(a) * d, 0, Math.sin(a) * d)
        g.add(fl)
      }
      this.W.scene.add(g)
    }
    this.list.push(it)
    return it
  }
  update(dt) {
    if (!this.list.length) return
    const W = this.W
    for (const h of this.list) {
      h.t += dt
      if (h.kind === 'fire') {
        const fade = Math.min(1, h.t / 0.15) * Math.max(0, Math.min(1, (h.life - h.t) / 1.2))
        h.grp.scale.setScalar(Math.max(0.01, fade))
        if (Math.random() < dt * 5) W.fx.smoke(_p.set(h.x + (Math.random() - 0.5) * h.r, 1.1, h.z + (Math.random() - 0.5) * h.r), { size: 0.9, life: 2.2, color: '#14100e', a: 0.7, vy: 1.4 })
        if (Math.random() < dt * 8) W.fx.ember(_p.set(h.x + (Math.random() - 0.5) * h.r, 0.4, h.z + (Math.random() - 0.5) * h.r), 0.5)
      } else if (Math.random() < dt * 13) {
        const a = Math.random() * 6.28
        const d = Math.sqrt(Math.random()) * h.r
        W.fx.smoke(_p.set(h.x + Math.cos(a) * d, 0.3 + Math.random() * 0.7, h.z + Math.sin(a) * d), { size: 1.4, life: 2.2, color: '#7a8a3a', a: 0.3, vy: 0.25, spread: 0.3 })
      }
      if (h.harm && (h.tick -= dt) <= 0) {
        h.tick = 0.5
        for (const a of W.squad || []) {
          if (a.downed || a.dead || a.tower || Math.hypot(a.pos.x - h.x, a.pos.z - h.z) > h.r) continue
          if (h.kind === 'fire') !a.st.fireproof && a.hurt(6.5, null)
          else a.hurt(4, null, { gas: true })
        }
        // fire does not care whose side anyone is on
        if (h.kind === 'fire') for (const z of W.zombies || []) if (!z.dead && !z.def.boss && Math.hypot(z.pos.x - h.x, z.pos.z - h.z) < h.r) z.ignite(3)
      }
    }
    this.list = this.list.filter((h) => h.t < h.life || (this.drop(h), false))
  }
  drop(h) {
    if (!h.grp) return
    this.W.scene.remove(h.grp)
    for (const f of h.grp.children) dropFlame(f)
  }
  clear() {
    for (const h of this.list) this.drop(h)
    this.list = []
  }
}
