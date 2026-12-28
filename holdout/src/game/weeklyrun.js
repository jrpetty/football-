// A run at the weekly challenge (rules in weekly.js): the starting camp, the
// score while it goes on, and the end of it. The camp has a save of its own;
// your own camp is not touched. Kept off the clock: closing the game stops a
// run where it is.
import { S, newGame, setSite, makeSurvivor, addItem, newStation, rebuildFence, bounds, stationSize, log, hasSave, WEEKLY_KEY, day } from './state.js'
import { DAY_MIN, MILESTONES } from './data.js'
import { initSchedules } from './economy.js'
import { worth } from './output.js'
import { weekly, scoreOf, weekNo, RUN_DAYS, tierOf } from './weekly.js'
import { bus, mulberry32 } from '../core/util.js'

// The same dice for everyone while the camp is laid out.
function seeded(seed, fn) {
  const was = Math.random
  Math.random = mulberry32(seed)
  try {
    return fn()
  } finally {
    Math.random = was
  }
}
export function startWeekly(n = weekNo(), ticket = null) {
  const W = weekly(n)
  // the first roll in which nobody shares a first name: the same for everyone
  for (let k = 0; k < 40; k++) {
    seeded(W.seed + k * 7919, () => layOut(W, n, ticket))
    if (new Set(S.survivors.map((s) => s.first)).size === S.survivors.length) break
  }
  // people who come for the challenge know the game
  S.guideOff = true
  log(`The weekly challenge: ${W.name}. Seven days. Make them count.`, 'story')
  return S
}
function layOut(W, n, ticket) {
  newGame()
  S.seed = W.seed
  S.mode = W.bane.mode || 'restock'
  S.weekly = { week: n, end: S.time + RUN_DAYS * DAY_MIN, night: 0, ticket, startedAt: Date.now() }
  setSite(W.site)
  const B = W.boon
  if (B.stores) for (const k of Object.keys(S.res)) S.res[k] = Math.round(S.res[k] * B.stores)
  for (const [k, v] of Object.entries(B.start || {})) S.res[k] = (S.res[k] || 0) + v
  for (const id of B.milestones || []) if (MILESTONES[id]) S.milestones[id] = 1
  for (const id of B.items || []) addItem(id, { cond: 85 })
  if (B.fence) {
    S.fence.level = B.fence
    rebuildFence()
  }
  if (B.people) {
    for (let i = 0; i < B.people; i++) S.survivors.push(makeSurvivor({ age: 24 + i * 7 }))
    roomFor('bunkhouse')
  }
  if (B.van) Object.assign(S.vehicles[0], { cond: 80, broken: false })
  initSchedules()
}
// A free spot for a station that comes with the week.
export function roomFor(type) {
  const b = bounds()
  const [w, d] = stationSize({ type, rot: 0 })
  let best = null
  for (let z = b.z0 + 2; z + d < b.z1 - 5; z++)
    for (let x = b.x0 + 2; x + w < b.x1 - 1; x++) {
      if (S.stations.some((s) => ((e) => x < s.x + e[0] + 2 && s.x < x + w + 2 && z < s.z + e[1] + 2 && s.z < z + d + 2)(stationSize(s)))) continue
      const q = Math.hypot(x - 48, z - 46)
      if (!best || q < best.q) best = { x, z, q }
    }
  if (best) newStation(type, best.x, best.z, 0, 1)
}

// What the run has to show so far.
export function weeklyCount() {
  const w = S.weekly
  const from = w.end - RUN_DAYS * DAY_MIN
  return {
    days: Math.max(0, Math.min(RUN_DAYS, Math.floor((S.time - from + 0.5) / DAY_MIN))),
    hordes: Math.max(0, (S.stats.raids || 0) - (S.stats.raidsLost || 0)),
    kills: S.stats.kills || 0,
    people: S.survivors.length,
    goods: Math.round(worth(S.output?.made)),
    places: (S.stats.places || []).length,
    lost: S.stats.deaths || 0,
  }
}
export function weeklyScore() {
  const w = S?.weekly
  if (!w) return null
  const n = w.final || weeklyCount()
  return { ...scoreOf(w.week, n), n }
}
export const weeklyLeft = () => Math.max(0, S.weekly.end - S.time)
// Every tick: is the week up? The count is taken there and then, even if a
// squad is still out in the city.
export function tickWeekly() {
  const w = S.weekly
  if (!w || w.final || S.time < w.end) return
  w.final = weeklyCount()
  w.held = true
  log('Seven days. You held.', 'story')
  bus.emit('weeklyDone')
}
// The camp fell before the week was out.
export function weeklyFell() {
  const w = S.weekly
  if (!w || w.final) return
  w.final = weeklyCount()
  w.held = false
}
// The next of the week's hordes.
export function weeklyRaid() {
  const w = S.weekly
  const W = weekly(w.week)
  const H = W.hordes[w.night]
  if (!H) return { at: w.end + 9e5, size: 0, count: 6, warned: false, blood: false, lvl: 1 }
  w.night++
  const at = Math.max((H.day - 1) * DAY_MIN + H.hour * 60, S.time + 90)
  return { at, H }
}

// ---------------------------------------------------------------- bests, kept in this browser
const KEY = 'holdout.weekly'
export function weeklyBook() {
  try {
    return JSON.parse(localStorage.getItem(KEY) || '{}') || {}
  } catch {
    return {}
  }
}
function keep(b) {
  try {
    localStorage.setItem(KEY, JSON.stringify(b))
  } catch {}
}
export function noteWeekly(week, patch) {
  const b = weeklyBook()
  b[week] = { ...(b[week] || {}), ...patch }
  keep(b)
  return b[week]
}
// A finished run goes in the book. Returns what changed.
export function bookRun() {
  const w = S.weekly
  const sc = weeklyScore()
  const was = weeklyBook()[w.week] || {}
  const better = sc.total > (was.best || 0)
  noteWeekly(w.week, { tries: (was.tries || 0) + 1, ...(better ? { best: sc.total, n: sc.n, medal: tierOf(sc.total)?.id || null, day: day() } : {}) })
  return { score: sc.total, better, was: was.best || 0, tries: (was.tries || 0) + 1 }
}
// The run waiting to be picked up again, if its week is still open.
export function weeklySave() {
  const d = hasSave(WEEKLY_KEY)
  return d?.weekly && !d.weekly.final ? d : null
}
