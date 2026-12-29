// The four weapons there is only one of, and what each of them does:
//   Daybreak   a burning beam through everything in line
//   Last Call  a blast of sound: thrown back, and down on the floor
//   Third Eye  every shot shows the dead nearby; whoever it hits is marked
//   Old Flame  two barrels of fire
// One function fires them for whoever holds one, by orders (world/agents.js)
// or by hand (world/fpcombat.js). What it looks like comes from render/fx.js,
// so a run's other players see it the way they see any other shot; puppets
// that only know somebody fired use namedLook.
import * as THREE from 'three'
import { gainXP } from '../game/state.js'
import { clamp, rand } from '../core/util.js'

const _p = new THREE.Vector3()
const _q = new THREE.Vector3()
export const isNamed = (id) => id === 'daybreak' || id === 'lastcall' || id === 'thirdeye' || id === 'oldflame'
// how hard each kicks in first person
export const NAMED_KICK = { daybreak: 0.7, lastcall: 2, thirdeye: 1.2, oldflame: 1.9 }
// how wide the two that spread are: the cosine of half their angle
const WIDE = { lastcall: Math.cos(0.62), oldflame: Math.cos(0.36) }
const MARK = 7
const SEE = { r: 16, sec: 7 }

const big = (z) => z.def?.boss || z.type === 'brute'
const chestY = (z) => (z.def?.crawl ? 0.3 : 1.15)
const sees = (a, W, z) => !W.grid?.los || W.grid.los(a.pos.x, a.pos.z, z.pos.x, z.pos.z)
const target = (z) => !z.dead && !z.gone && !z.takenDown

// Everyone in front, in a widening cone: nearest first, with how far each is
// and how near the middle.
function inCone(a, W, from, dir, R, cosHalf) {
  const fl = Math.hypot(dir.x, dir.z) || 1
  const out = []
  for (const z of W.zombies) {
    if (!target(z)) continue
    const dx = z.rpos.x - a.rpos.x
    const dz = z.rpos.z - a.rpos.z
    const d = Math.hypot(dx, dz)
    if (d > R + (z.radius || 0.3)) continue
    // not the floor above, or below
    if (W.mode === 'mission' && Math.abs(z.rpos.y - a.rpos.y) > 1.8) continue
    const cos = d < 0.4 ? 1 : (dx * dir.x + dz * dir.z) / (d * fl)
    // the near edge of a big one counts
    if (Math.acos(clamp(cos, -1, 1)) - Math.atan2(z.radius || 0.3, Math.max(0.5, d)) > Math.acos(cosHalf)) continue
    if (d > 0.8 && !sees(a, W, z)) continue
    out.push({ z, d, cos })
  }
  return out.sort((p, q) => p.d - q.d)
}
// Everyone along a line, and how far the line runs before a wall.
function alongLine(a, W, from, dir, R, hand) {
  const out = []
  let end = R
  if (hand) {
    for (let t = 0.12; t < R; t += 0.1) {
      _p.copy(from).addScaledVector(dir, t)
      if (W.fpSolid?.(_p.x, _p.y, _p.z)) {
        end = t
        break
      }
    }
  } else {
    const fl = Math.hypot(dir.x, dir.z) || 1
    for (let t = 0.8; t < R; t += 0.4) {
      if (from.y + dir.y * t < 0.05 || (W.grid?.los && !W.grid.los(a.pos.x, a.pos.z, a.pos.x + (dir.x / fl) * t, a.pos.z + (dir.z / fl) * t))) {
        end = t
        break
      }
    }
  }
  for (const z of W.zombies) {
    if (!target(z)) continue
    // its middle against the line: a beam is a hand's breadth wide
    _q.copy(z.rpos)
    _q.y += chestY(z)
    const t = _p.copy(_q).sub(from).dot(dir)
    if (t < 0.1 || t > end + 0.6) continue
    _p.copy(from).addScaledVector(dir, t).sub(_q)
    if (Math.hypot(_p.x, _p.z) < (z.radius || 0.3) + 0.24 && Math.abs(_p.y) < (z.def?.crawl ? 0.5 : 0.95 * (z.def?.scale || 1))) out.push({ z, d: t, head: !z.def?.crawl && _p.y > 0.4 })
  }
  return { list: out.sort((p, q) => p.d - q.d), end }
}

// Fire it. o: { from (the muzzle, or the eye), muzzle, dir, z and hit (who it
// was aimed at, and whether the aim was good), hand (by hand, not by
// orders), trace (what a single shot met), dmgMul }.
// Returns { any, kill, head } for whoever marks the hits.
export function namedFire(a, W, o) {
  const st = a.st
  const id = st.weaponId
  const { from, dir } = o
  const muzzle = o.muzzle || from
  const mul = (W.dmgBonus?.(a) ?? 1) * (o.dmgMul ?? 1)
  const R = st.range * (o.hand ? 1.5 : 1.1)
  const got = { any: false, kill: false, head: false }
  const strike = (z, dmg, how, head = false) => {
    z.hurt(dmg * rand(0.9, 1.1) * mul, a, how)
    got.any = true
    if (z.dead) got.kill = true
    if (head) got.head = true
  }
  const alight = (z, sec) => {
    z.burnBy = a
    z.ignite(sec)
  }
  if (id === 'daybreak') {
    const { list, end } = alongLine(a, W, from, dir, R + 4, o.hand)
    namedLook(id, W, muzzle, dir, end, from.clone().addScaledVector(dir, end))
    for (const { z, head } of list) {
      strike(z, st.dmg * (head && o.hand ? 1.6 : 1), undefined, head)
      if (!z.dead) alight(z, 2.2)
    }
  } else if (id === 'lastcall') {
    namedLook(id, W, muzzle, dir, R)
    const fl = Math.hypot(dir.x, dir.z) || 1
    for (const { z, d } of inCone(a, W, from, dir, R, WIDE.lastcall)) {
      const near = clamp(1.15 - (d / R) * 0.7, 0.45, 1.1)
      strike(z, st.dmg * near, { knock: 1 })
      if (z.dead || z.def?.boss) continue
      if (!z.def?.crawl) z.stun = Math.max(z.stun, big(z) ? 0.7 : 1.2 + near)
      const p = (big(z) ? 2.4 : 7.5) * near
      const dx = z.rpos.x - a.rpos.x
      const dz = z.rpos.z - a.rpos.z
      const l = Math.hypot(dx, dz) || 1
      z.shove?.(((dx / l) * 0.6 + (dir.x / fl) * 0.4) * p, ((dz / l) * 0.6 + (dir.z / fl) * 0.4) * p)
    }
  } else if (id === 'thirdeye') {
    const hit = o.hand ? o.trace : o.hit ? { z: o.z, point: o.end } : { point: o.end }
    const at = hit?.point || from.clone().addScaledVector(dir, 60)
    namedLook(id, W, muzzle, dir, 0, at)
    if (hit?.z) {
      strike(hit.z, st.dmg * (hit.head ? 2 : 1), undefined, !!hit.head)
      if (!hit.z.dead) hit.z.setMark?.(MARK)
    } else if (hit?.wall) W.fx.sparks(hit.point, 5, '#a8e8ff')
    // what it looks at, everyone sees
    const sx = hit?.z ? hit.z.pos : null
    const fl = Math.hypot(dir.x, dir.z) || 1
    const far = Math.min(R, from.distanceTo(at))
    const c = sx || { x: a.pos.x + (dir.x / fl) * far, z: a.pos.z + (dir.z / fl) * far }
    W.reveal?.(c.x, c.z, SEE.r, SEE.sec)
  } else if (id === 'oldflame') {
    namedLook(id, W, muzzle, dir, R)
    for (const { z, d, cos } of inCone(a, W, from, dir, R, WIDE.oldflame)) {
      const mid = clamp((cos - WIDE.oldflame) / (1 - WIDE.oldflame), 0, 1)
      strike(z, st.dmg * (0.4 + 0.6 * mid) * clamp(1.3 - d / (R * 1.1), 0.35, 1.1), { knock: d < 2.6 ? 0.6 : 0 })
      if (!z.dead) alight(z, 6)
    }
  }
  a.play(id, 30)
  gainXP(a.data, 'ranged', 0.8)
  return got
}
// What a shot looks like, for one that was fired here and for a puppet whose
// shot was fired on someone else's machine.
export function namedLook(id, W, from, dir, len, end = null) {
  const fx = W.fx
  if (id === 'daybreak') {
    fx.beam(from, end || from.clone().addScaledVector(dir, len || 12))
  } else if (id === 'lastcall') fx.wave(from, dir, len || 8)
  else if (id === 'thirdeye') {
    const to = end || from.clone().addScaledVector(dir, 16)
    fx.tracer(from, to, '#8fe6ff')
    fx.eye(to)
    fx.flash(from, '#8fe6ff', 9, 0.08, 7)
  } else if (id === 'oldflame') fx.dragon(from, dir, len || 7)
}
