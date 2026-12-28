// What the camp makes, counted. Every batch a station finishes is tallied by
// day and for good. Three things come of it:
//   mastery  make enough of one good and the camp gets better at making it:
//            five medals each, every one worth a little speed for good
//   records  the best day for each good and for the camp as a whole
//   stride   a station that runs without a stop for half a day hits its
//            stride and works faster until something holds it up
import { S, day, log } from './state.js'
import { RES, STATIONS, SEC_PER_DAY } from './data.js'
import { bus } from '../core/util.js'
import { beltBonus } from './belts.js'

export const MEDALS = [
  { name: 'Learned', at: 1, cash: 30 },
  { name: 'Practised', at: 5, cash: 90 },
  { name: 'Skilled', at: 20, cash: 250 },
  { name: 'Expert', at: 80, cash: 700 },
  { name: 'Legendary', at: 300, cash: 2000 },
]
export const MASTERY_STEP = 0.02 // speed per medal
export const STRIDE_BONUS = 0.1
const STRIDE_DAYS = 0.5

const O = () => (S.output ??= { made: {}, today: {}, last: {}, best: {}, medal: {}, days: [] })
// two significant figures, so the goals read as round numbers
const round2 = (x) => {
  const p = 10 ** Math.max(0, Math.floor(Math.log10(x)) - 1)
  return Math.round(x / p) * p
}
// How many of a good its nth medal takes. Goods the camp stores a lot of
// (ammo, bolts) take more; rare ones (motors, amplifiers) far fewer.
export const medalAt = (k, n) => Math.max(5, round2(100 * (RES[k].capMul ?? 1) * MEDALS[n].at))
export const medalsOf = (k) => S.output?.medal?.[k] || 0
export const madeOf = (k) => S.output?.made?.[k] || 0
export const medalCount = () => Object.values(S?.output?.medal || {}).reduce((a, b) => a + b, 0)

// A station made something.
export function tally(st, out) {
  const o = O()
  for (const [k, v] of Object.entries(out)) {
    if (!RES[k] || !(v > 0)) continue
    o.made[k] = (o.made[k] || 0) + v
    o.today[k] = (o.today[k] || 0) + v
    let n = o.medal[k] || 0
    while (n < MEDALS.length && o.made[k] >= medalAt(k, n)) {
      const M = MEDALS[n]
      o.medal[k] = ++n
      S.res.cash = (S.res.cash || 0) + M.cash
      log(`${RES[k].name}: ${M.name.toLowerCase()}. The camp has made ${medalAt(k, n - 1).toLocaleString('en')} and works ${Math.round(n * MASTERY_STEP * 100)}% faster at it.`, 'good')
      bus.emit('medal', { k, n, cash: M.cash, id: st?.id })
    }
  }
}

// ---- stride
export const inStride = (st) => !!st.strideOn
const STEP = 0.02
const part = new WeakMap()
// Kept in steps, so a camp shared with friends isn't sending every station
// again several times a second. dt in seconds of camp time. Called once a tick, after the station worked.
export function tickStride(st, dt) {
  // resting because there is enough of everything is not a hold-up
  if (!st.active && st.stalled && /^(At target|Everything at target|Stopped|Paused)/.test(st.stalled)) return
  const ok = st.active
  const s = st.stride || 0
  // a stop costs three times what the same minutes of work earn, so waiting
  // a moment for a belt is forgiven and a real hold-up is not
  if ((ok && s >= 1) || (!ok && s <= 0)) return void part.delete(st)
  const p = (part.get(st) || 0) + ((ok ? 1 : -3) * dt) / (SEC_PER_DAY * STRIDE_DAYS)
  const n = Math.trunc(p / STEP + (p < 0 ? -1e-9 : 1e-9))
  part.set(st, p - n * STEP)
  if (!n) return
  st.stride = Math.max(0, Math.min(1, Math.round((s + n * STEP) * 1000) / 1000))
  if (!st.strideOn && st.stride >= 1) {
    st.strideOn = true
    bus.emit('stride', st)
  } else if (st.strideOn && st.stride < 0.4) st.strideOn = false
}

// Everything that speeds a station's recipe up beyond its crew.
export function lineBonus(st, R) {
  let best = 0
  for (const k of Object.keys(R?.out || {})) best = Math.max(best, medalsOf(k))
  return beltBonus(st, R) * (1 + best * MASTERY_STEP + (st.strideOn ? STRIDE_BONUS : 0))
}

// ---- the day's count, as the day turns
export const worth = (m) => Object.entries(m || {}).reduce((a, [k, v]) => a + v * (RES[k]?.sell || 1), 0)
export function closeDay() {
  const o = O()
  const total = worth(o.today)
  const best = []
  for (const [k, v] of Object.entries(o.today)) {
    const was = o.best[k]?.n || 0
    if (v > was) {
      if (was > 0) best.push(k)
      o.best[k] = { n: v, day: day() - 1 }
    }
  }
  const was = o.bestDay?.v || 0
  const rec = total > was
  if (rec) o.bestDay = { v: total, day: day() - 1 }
  o.last = o.today
  o.today = {}
  o.days.push(Math.round(total))
  if (o.days.length > 30) o.days.shift()
  if (total >= 1) bus.emit('dayMade', { made: o.last, total, record: rec && was > 0, was, best })
}

// How many production stations are working, and how many are in stride.
export function strideCount() {
  let all = 0
  let on = 0
  for (const st of S.stations) {
    const D = STATIONS[st.type]
    if (st.level < 1 || st.building || !(D.recipe || D.recipes)) continue
    if (!st.active && !st.strideOn) continue
    all++
    if (st.strideOn) on++
  }
  return { all, on }
}
