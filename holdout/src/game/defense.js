// Defences that eat what the factory makes: auto-turrets (any calibre), scrap
// throwers (scrap), flame jets (fuel) and wall menders (wood, bars, plates).
// Each has a magazine per feed, filled by belts through its intake pods. A
// belt-fed machine works half as fast again. With an empty magazine somebody
// loads it from storage by hand, at the plain rate.
import { STATIONS } from './data.js'
import { S, fenceMax, fenceTiles, stationSize } from './state.js'
import { bus } from '../core/util.js'

export const BELT_FED = 1.5
// What each calibre does in an auto-turret.
export const ROUNDS = {
  rammo: { dmg: 1.9, range: 3, every: 1.25, color: '#fff0c0', sound: 'rifle' },
  shells: { dmg: 1.1, range: -3, every: 1.9, hits: 4, color: '#ffb060', sound: 'shotgun' },
  pammo: { dmg: 1, range: 0, every: 1, color: '#ffd080', sound: 'smg' },
}
// Wall strength mended by one unit.
export const MEND = { wood: 14, metal: 18, plates: 30 }

export const defOf = (st) => (st && STATIONS[st.type]?.def) || null
export const isDefense = (st) => !!defOf(st)
export const magCap = (st, k) => {
  const d = defOf(st)
  return d?.feeds.includes(k) ? d.mag[Math.max(0, st.level - 1)] : 0
}
export const magOf = (st, k) => st.buf?.in?.[k] || 0
export const magFill = (st) => Math.max(0, ...(defOf(st)?.feeds || []).map((k) => magOf(st, k) / Math.max(1, magCap(st, k))))
// How much of k storage can spare a machine loaded by hand.
const spare = (st, k) => {
  const d = defOf(st)
  return d.hand.includes(k) ? Math.max(0, (S.res[k] || 0) - (d.keep || 0)) : 0
}
export const canLoad = (st, k, n = 1) => magOf(st, k) >= n || spare(st, k) >= n
export const armed = (st) => defOf(st).feeds.some((k) => canLoad(st, k, defOf(st).use || 1))
export const working = (st, pinfo) => st.level > 0 && !st.building && st.autoOn !== false && st.powerOn !== false && (!STATIONS[st.type].power || pinfo.powered.has(st.id))
// Take n of k: from the magazine if it holds enough, else by hand. Returns
// 'belt', 'hand' or null.
export function spend(st, k, n = 1) {
  if (magOf(st, k) >= n) {
    st.buf.in[k] -= n
    return 'belt'
  }
  if (spare(st, k) < n) return null
  S.res[k] -= n
  return 'hand'
}
const centre = (st) => {
  const [w, d] = stationSize(st)
  return [st.x + w / 2, st.z + d / 2]
}

// ---------------------------------------------------------------- the wall mender
// The weakest section in reach, in need of work. During a horde a section
// already torn down stays down: nobody can hang a panel on a gap full of dead.
export function mendTarget(st) {
  const d = defOf(st)
  const tiles = fenceTiles()
  const mx = fenceMax()
  const [cx, cz] = centre(st)
  const reach = d.range[st.level - 1]
  let best = -1
  let low = mx - 0.5
  for (let i = 0; i < tiles.length; i++) {
    const hp = S.fence.hp[i] ?? mx
    if (hp >= low || (S.raid && hp <= 0)) continue
    if (Math.hypot(tiles[i][0] + 0.5 - cx, tiles[i][1] + 0.5 - cz) > reach) continue
    low = hp
    best = i
  }
  return best
}
// their timers stay out of the save (and off the wire)
const menders = new WeakMap()
export function tickMender(st, dt, pinfo) {
  st.active = false
  if (!working(st, pinfo)) return
  const d = defOf(st)
  let m = menders.get(st)
  if (!m) menders.set(st, (m = { t: 0, at: -1, owed: 0 }))
  if ((m.t -= dt) <= 0) {
    m.t = 1
    m.at = mendTarget(st)
  }
  const i = m.at
  if (i < 0) return
  const k = ['plates', 'metal', 'wood'].find((x) => canLoad(st, x))
  if (!k) return void (st.stalled = 'Nothing to mend with')
  const mx = fenceMax()
  const was = S.fence.hp[i] ?? mx
  if (S.raid && was <= 0) return void (m.t = 0)
  st.active = true
  m.owed = m.owed - dt * d.rate[st.level - 1] * (magOf(st, k) >= 1 ? BELT_FED : 1)
  // a unit is hung each time the last one is used up
  if (m.owed > 0) return
  if (!spend(st, k)) return
  m.owed += MEND[k]
  const now = (S.fence.hp[i] = Math.min(mx, was + MEND[k]))
  st.mended = (st.mended || 0) + (now - was)
  bus.emit('mended', st, i, k)
  if ((was <= 0) !== (now <= 0) || was < mx * 0.5 !== now < mx * 0.5) bus.emit('fence')
  if (now >= mx - 0.5) m.t = 0
}

// ---------------------------------------------------------------- a horde settled on paper
// What the machines add when nobody watches the fight: { def, wall }.
export function defenseValue(pinfo) {
  let def = 0
  let wall = 0
  for (const st of S.stations) {
    const d = defOf(st)
    if (!d || !working(st, pinfo) || !armed(st)) continue
    const L = st.level - 1
    const D = STATIONS[st.type]
    const fed = magFill(st) > 0.05 ? BELT_FED : 1
    if (d.kind === 'gun') {
      const k = d.feeds.find((x) => canLoad(st, x, 5))
      if (k) def += ((D.dmg[L] * ROUNDS[k].dmg) / (D.rate[L] * ROUNDS[k].every)) * fed
    } else if (d.kind === 'throw') def += (D.dmg[L] / D.rate[L]) * 2.2 * fed
    else if (d.kind === 'flame') def += D.dmg[L] * 1.6 * fed
    else if (d.kind === 'mend') wall += d.rate[L] * 6 * fed
  }
  return { def, wall }
}
export function drainDefenses(count, pinfo) {
  for (const st of S.stations) {
    const d = defOf(st)
    if (!d || d.kind === 'mend' || !working(st, pinfo)) continue
    let left = d.kind === 'gun' ? count * 2 : d.kind === 'throw' ? count : count * 0.4
    for (const k of d.feeds) {
      const m = Math.min(left, magOf(st, k))
      if (m > 0) {
        st.buf.in[k] -= m
        left -= m
      }
    }
    for (const k of d.hand) {
      const m = Math.min(left, spare(st, k))
      if (m > 0) {
        S.res[k] -= m
        left -= m
      }
    }
  }
}
// Machines that would stand idle if the horde came now.
export const unarmed = () => S.stations.filter((st) => isDefense(st) && defOf(st).kind !== 'mend' && st.level > 0 && !st.building && !armed(st))
