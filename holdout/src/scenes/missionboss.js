// Going after a great one where it has gone to ground: a run to its lair
// (game/bosses.js) has it waiting in the biggest room there, or in the yard
// if nothing inside is big enough. What the squad does to it stays done.
import { bossAt } from '../game/bosses.js'
import { makeInfected } from '../world/boss.js'
import { view } from '../render/view.js'
import { eventFx } from '../game/state.js'

export const MissionBossMixin = {
  spawnBoss() {
    const b = bossAt(this.loc.id)
    if (!b || this.remote) return null
    const lv = this.lv
    const g = lv.grid
    const E = lv.evac
    const good = (i, j) => g.open(i, j) && (!lv.reach || lv.reach[g.i(i, j)]) && (this.levelOf?.(i + lv.x0 + 0.5) || 0) === 0
    let best = null
    let bs = 0
    for (const r of lv.rooms) {
      if (r.corridor) continue
      const w = r.i1 - r.i0 + 1
      const d = r.j1 - r.j0 + 1
      if (Math.min(w, d) < 4) continue
      const ci = Math.round((r.i0 + r.i1) / 2)
      const cj = Math.round((r.j0 + r.j1) / 2)
      // the open tile nearest the middle
      let at = null
      let ad = 9
      for (let i = r.i0; i <= r.i1; i++)
        for (let j = r.j0; j <= r.j1; j++) {
          const q = Math.hypot(i - ci, j - cj)
          if (q < ad && good(i, j)) (ad = q), (at = [i, j])
        }
      if (!at) continue
      const c = this.center(...at)
      const far = Math.hypot(c.x - E.x, c.z - E.z)
      const s = w * d * (far > 12 ? 1 : 0.2)
      if (s > bs) (bs = s), (best = at)
    }
    if (!best || bs < 30) {
      const out = lv.spawns.outside.filter(([i, j]) => good(i, j) && Math.hypot(this.center(i, j).x - E.x, this.center(i, j).z - E.z) > 14)
      best = out[Math.floor(Math.random() * out.length)] || best
    }
    if (!best) return null
    const c = this.center(...best)
    const z = makeInfected(this, b.kind, c.x, c.z)
    z.nid = this.znid = (this.znid || 0) + 1
    this.zombies.push(z)
    this.bossZ = z
    setTimeout(() => !this.over && this.toast(`${z.boss.name} is somewhere in here. ${z.boss.tip}`, 'bad'), 2600)
    return z
  },
  // for the report: how it went with the one that lives there
  bossLine() {
    const z = this.bossZ
    if (!z || !(z.dead || z.met)) return ''
    if (z.dead) return ` ${z.boss.name} is dead.`
    const left = Math.max(1, Math.round((z.hp / z.maxHp) * 100))
    return left < 97 ? ` ${z.boss.name} is still in there, with ${left}% left in it.` : ` ${z.boss.name} is still in there.`
  },
  indoors(x, z) {
    const lv = this.lv
    const i = Math.floor(x - lv.x0)
    const j = Math.floor(z - lv.z0)
    return i >= 0 && j >= 0 && i < lv.W && j < lv.H && lv.roomAt[j * lv.W + i] >= 0
  },
  aimK() {
    return eventFx('aim')
  },
  onBossMet(b) {
    this.game.ui?.banner?.(b.boss.name, b.boss.line, 'bad')
    view.rig.shake = 0.6
    // the street hears it too
    this.noise(b.pos.x, b.pos.z, 24, b)
  },
  bossHush(b) {
    for (const z of this.zombies) if (!z.dead && !z.def.boss && z.dist(b) < 16) z.lunge = 3
  },
  bossBrood(b, n) {
    const lv = this.lv
    for (let k = 0; k < n; k++) {
      const a = b.heading + Math.PI + (k - (n - 1) / 2) * 0.9
      const p = lv.grid.nearestOpen(b.pos.x + Math.sin(a) * 1.3, b.pos.z + Math.cos(a) * 1.3, 3)
      if (!p) continue
      const z = makeInfected(this, 'brood', p.x + 0.5, p.z + 0.5, b.rank)
      z.nid = this.znid = (this.znid || 0) + 1
      z.state = 'chase'
      z.target = b.target
      this.zombies.push(z)
    }
  },
  bossGas(x, z, r, life) {
    this.clouds = this.clouds || []
    this.clouds.push({ x, z, r, t: life })
  },
  bossFire(x, z, r, life) {
    this.addFire(x, this.floorY(x, z), z, r, life)
  },
}
