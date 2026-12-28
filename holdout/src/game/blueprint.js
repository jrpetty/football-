// Copying whole production lines. A blueprint is a group of stations with
// their levels and settings, the belts between them (with the exact route
// each one runs) and the belts that joined them to storage. It can be turned
// a quarter at a time and put down anywhere there is room, and kept by name
// (S.plans, shared with friends in a shared camp).
//
// A pasted line does not have to be paid for at once. Every station goes
// down as a drawing that owes its cost (`building.owed`); each starts as soon
// as the store can pay for it. Its belts wait in S.beltPlans until both ends
// are under way, then are laid one by one the same way.
import { STATIONS } from './data.js'
import { S, stationSize, newStation, costTo, timeTo, linkCost, canAfford, pay, isUnlocked, beltTierMax, log } from './state.js'
import { isDepot, planLink, planCopy, layLink, portAt, portsOf, freePods, setFirst } from './belts.js'
import { bus, uid } from '../core/util.js'

export const PLAN_MAX = 24 // blueprints a camp can keep
export const COPY_MAX = 40 // stations in one copy
const byId = (id) => S.stations.find((s) => s.id === id)
const clone = (v) => JSON.parse(JSON.stringify(v))
// The fire, and anything a camp has only one of, can't be copied.
export const copyable = (st) => !!st && !STATIONS[st.type].fixed && !STATIONS[st.type].unique
const builtLevel = (st) => Math.max(1, st.level || st.building?.to || 1)

// The whole line a station belongs to: everything belts reach from it, in
// both directions, stopping at storage (which every line shares).
export function lineOf(st) {
  if (!copyable(st)) return []
  const seen = new Set([st.id])
  if (isDepot(st)) return [st]
  const todo = [st.id]
  while (todo.length && seen.size < COPY_MAX) {
    const id = todo.pop()
    for (const l of S.links || []) {
      const o = l.from === id ? l.to : l.to === id ? l.from : null
      if (!o || seen.has(o) || seen.size >= COPY_MAX) continue
      const x = byId(o)
      if (!copyable(x) || isDepot(x)) continue
      seen.add(o)
      todo.push(o)
    }
  }
  return S.stations.filter((x) => seen.has(x.id))
}

// What a station is set to do, as far as a copy of it should do the same.
// (Its people, module, stock and one-off orders stay with the original.)
function settingsOf(st) {
  const o = {}
  if (st.limit != null) o.limit = st.limit
  if (st.mode) o.mode = st.mode
  if (st.targets) o.targets = clone(st.targets)
  if (st.alts && Object.keys(st.alts).length) o.alts = clone(st.alts)
  if (st.autoOn === false) o.autoOn = false
  if (st.maintain != null) o.maintain = !!st.maintain
  if (st.trainSkill && st.trainSkill !== 'auto') o.trainSkill = st.trainSkill
  const keep = (st.orders || []).filter((q) => q.kind === 'recipe' && q.keep != null).map((q) => ({ recipe: q.recipe, keep: q.keep }))
  if (keep.length) o.keep = keep
  return o
}
// Copy a group of stations. Returns a blueprint, or null if none can be copied.
export function capture(list) {
  const src = list.filter(copyable).slice(0, COPY_MAX)
  if (!src.length) return null
  const x0 = Math.min(...src.map((s) => s.x))
  const z0 = Math.min(...src.map((s) => s.z))
  const at = new Map(src.map((s, i) => [s.id, i]))
  const st = src.map((s) => ({ type: s.type, x: s.x - x0, z: s.z - z0, rot: s.rot || 0, level: builtLevel(s), set: settingsOf(s) }))
  const w = Math.max(...src.map((s) => s.x + stationSize(s)[0])) - x0
  const d = Math.max(...src.map((s) => s.z + stationSize(s)[1])) - z0
  const ln = []
  const ext = []
  for (const l of S.links || []) {
    const a = at.get(l.from)
    const b = at.get(l.to)
    if (a != null && b != null) {
      const o = { a, b, res: l.res, tier: l.tier, layer: l.layer || 0, len: l.len, pts: l.pts.map(([x, z]) => [x - x0, z - z0]), tiles: l.tiles.map((v, i) => v - (i % 2 ? z0 : x0)) }
      if (l.via?.length) o.via = l.via.map(([x, z]) => [x - x0, z - z0])
      if (src[a].prio != null && src[a].prio === l.fromPort) o.first = true
      ln.push(o)
    } else if (a != null || b != null) {
      // a belt to or from storage: the copy finds the nearest depot
      const mine = byId(a != null ? l.from : l.to)
      if (!isDepot(byId(a != null ? l.to : l.from)) || isDepot(mine)) continue
      const p = portAt(mine, a != null ? l.fromPort : l.toPort)
      ext.push({ i: a ?? b, dir: a != null ? 'out' : 'in', res: l.res, tier: l.tier, ...(p ? { px: p.x - x0, pz: p.z - z0 } : {}), ...(a != null && mine.prio != null && mine.prio === l.fromPort ? { first: true } : {}) })
    }
  }
  return { v: 1, w, d, st, ln, ext }
}
// The same blueprint turned a quarter (the way R turns one station).
function quarter(bp) {
  const W = bp.w
  const tile = ([x, z]) => [z, W - 1 - x]
  const st = bp.st.map((s) => {
    const [w] = stationSize(s)
    return { ...s, x: s.z, z: W - s.x - w, rot: ((s.rot || 0) + 1) & 3 }
  })
  const ln = bp.ln.map((l) => {
    const tiles = []
    for (let i = 0; i < l.tiles.length; i += 2) tiles.push(...tile([l.tiles[i], l.tiles[i + 1]]))
    return { ...l, tiles, pts: l.pts.map(([x, z]) => [z, W - x]), ...(l.via ? { via: l.via.map(tile) } : {}) }
  })
  const ext = bp.ext.map((e) => (e.px == null ? e : { ...e, px: e.pz, pz: W - 1 - e.px }))
  return { ...bp, w: bp.d, d: bp.w, st, ln, ext }
}
export function turned(bp, r) {
  let out = bp
  for (let i = 0; i < (r & 3); i++) out = quarter(out)
  return out
}

// ---------------------------------------------------------------- what it costs
export const levelIn = (s, same = true) => (same ? Math.min(s.level, STATIONS[s.type].levels) : 1)
const tierIn = (l) => Math.max(1, Math.min(l.tier, beltTierMax()))
export function planCost(bp, same = true) {
  const out = {}
  const add = (c) => {
    for (const [k, v] of Object.entries(c)) out[k] = (out[k] || 0) + v
  }
  for (const s of bp.st) add(costTo(s.type, levelIn(s, same)))
  for (const l of bp.ln) add(linkCost(tierIn(l), l.len))
  return out
}
// A station in it that this camp can't build yet, or null.
export const planLocked = (bp) => bp.st.find((s) => !STATIONS[s.type] || !isUnlocked('station', s.type))?.type || null
// What it is called until someone names it: its main machines.
export function planName(bp) {
  const n = new Map()
  for (const s of bp.st) if (!STATIONS[s.type].node) n.set(s.type, (n.get(s.type) || 0) + 1)
  const top = [...n].sort((a, b) => b[1] - a[1]).slice(0, 2)
  if (!top.length) return STATIONS[bp.st[0].type].name
  return top.map(([t, c]) => (c > 1 ? `${c} × ${STATIONS[t].name}` : STATIONS[t].name)).join(' + ') + (n.size > 2 ? ` + ${n.size - 2} more` : '')
}
export function savePlan(bp, name) {
  S.plans ||= []
  if (S.plans.length >= PLAN_MAX) return null
  const p = { ...clone(bp), id: uid('bp'), name: String(name || planName(bp)).slice(0, 40) }
  S.plans.push(p)
  bus.emit('change')
  return p
}
export function dropPlan(id) {
  S.plans = (S.plans || []).filter((p) => p.id !== id)
  bus.emit('change')
}

// ---------------------------------------------------------------- putting it down
// Put a (turned) blueprint's corner on tile (tx, tz). The caller has checked
// that every footprint is clear. Returns the new stations.
export function putDown(bp, tx, tz, same = true) {
  const lot = uid('lot')
  const made = bp.st.map((s) => {
    const to = levelIn(s, same)
    const st = newStation(s.type, tx + s.x, tz + s.z, s.rot, 0, true)
    const t = timeTo(s.type, to)
    st.building = { to, left: t, total: t, owed: costTo(s.type, to), lot }
    const { keep, ...set } = s.set || {}
    Object.assign(st, clone(set))
    for (const q of keep || []) st.orders.push({ id: uid('o'), left: null, total: null, paid: null, kind: 'recipe', recipe: q.recipe, repeat: 1, keep: q.keep })
    return st
  })
  S.beltPlans ||= []
  for (const l of bp.ln)
    S.beltPlans.push({
      id: uid('lp'), lot, from: made[l.a].id, to: made[l.b].id, res: l.res, tier: tierIn(l), len: l.len,
      pts: l.pts.map(([x, z]) => [x + tx, z + tz]),
      tiles: l.tiles.map((v, i) => v + (i % 2 ? tz : tx)),
      ...(l.via ? { via: l.via.map(([x, z]) => [x + tx, z + tz]) } : {}),
      ...(l.first ? { first: true } : {}),
    })
  for (const e of bp.ext) S.beltPlans.push({ id: uid('lp'), lot, st: made[e.i].id, dir: e.dir, res: e.res, tier: tierIn(e), ...(e.px == null ? {} : { px: e.px + tx, pz: e.pz + tz }), ...(e.first ? { first: true } : {}) })
  bus.emit('stations')
  return made
}

// Start whatever the store can pay for now, then lay the belts whose ends
// are both under way. Returns { began, laid, lost, full }
// (full: belts to storage with no hatch free).
export function settlePlans() {
  let began = 0
  let laid = 0
  let lost = 0
  let full = 0
  for (const st of S.stations) {
    const b = st.building
    if (!b?.owed || !pay(b.owed)) continue
    delete b.owed
    began++
  }
  if (began) bus.emit('stations')
  if (S.beltPlans?.length) {
    const left = []
    const lots = new Set()
    for (const p of S.beltPlans) {
      const r = layPlanned(p)
      if (r === 'wait') left.push(p)
      else {
        if (r) lots.add(p.lot) // (one that lost its station finishes nothing)
        if (r === 'laid') laid++
        else if (r === 'full') full++
        else if (r) lost++
      }
    }
    if (left.length !== S.beltPlans.length) S.beltPlans = left
    if (lost) log(`${lost} copied belt${lost > 1 ? 's' : ''} found no way to run and ${lost > 1 ? 'were' : 'was'} left out.`, 'bad')
    if (full) log(`${full} copied belt${full > 1 ? 's' : ''} to storage found no free hatch and ${full > 1 ? 'were' : 'was'} left out. Another Storage Depot has six.`, 'bad')
    if (laid) bus.emit('links')
    for (const lot of lots) lotDone(lot)
  }
  return { began, laid, lost, full }
}
// 'laid', 'wait', 'lost', 'full' (no storage hatch free) or '' (an end is
// gone: nothing to say).
function layPlanned(p) {
  const ready = (st) => !st.building?.owed
  let plan = null
  let a = null
  let b = null
  if (p.st) {
    const st = byId(p.st)
    if (!st) return ''
    if (!ready(st) || (p.cost && !canAfford(p.cost))) return 'wait'
    // the nearest storage with a free hatch it can get to
    const deps = S.stations.filter((x) => isDepot(x) && x.id !== st.id && freePods(x, p.dir === 'out' ? 'in' : 'out').length)
    const near = (x) => Math.hypot(x.x - st.x, x.z - st.z)
    deps.sort((x, y) => near(x) - near(y))
    const pod = p.px == null ? null : portsOf(st).find((q) => q.x === p.px && q.z === p.pz)
    for (const dep of deps) {
      if (!ready(dep)) continue
      ;[a, b] = p.dir === 'out' ? [st, dep] : [dep, st]
      const pin = pod ? (p.dir === 'out' ? { fromPort: pod.i } : { toPort: pod.i }) : {}
      plan = planLink(a, b, p.res, p.tier, pin)
      if (plan.why && pod) plan = planLink(a, b, p.res, p.tier)
      if (!plan.why) break
    }
    if (!plan && deps.some((x) => !ready(x))) return 'wait'
    if (!deps.length) return 'full'
  } else {
    a = byId(p.from)
    b = byId(p.to)
    if (!a || !b) return ''
    if (!ready(a) || !ready(b) || (p.cost && !canAfford(p.cost))) return 'wait'
    plan = planCopy(a, b, p.res, p.tier, p)
  }
  if (!plan || plan.why) return 'lost'
  if (!canAfford(plan.cost)) {
    p.cost = plan.cost
    return 'wait'
  }
  const l = layLink(a, b, p.res, plan)
  if (!l) return 'wait'
  if (p.first) setFirst(a, l)
  return 'laid'
}
// The last piece of a pasted line is in place.
export function lotDone(lot) {
  if (!lot || S.stations.some((s) => s.building?.lot === lot) || S.beltPlans?.some((p) => p.lot === lot)) return
  log('The copied line is finished.', 'good')
  bus.emit('lineDone')
}
// Free storage hatches in camp, for the belts a copy would run to storage.
export const freeHatches = () => S.stations.reduce((n, st) => n + (isDepot(st) ? freePods(st, 'in').length : 0), 0)
// Hatches the storage inside a blueprint would have over for belts from outside.
export function spareHatches(bp) {
  let n = 0
  bp.st.forEach((s, i) => {
    if (STATIONS[s.type].depot) n += portsOf({ ...s, id: `bp${i}`, alts: {} }).length - bp.ln.filter((l) => l.a === i || l.b === i).length
  })
  return n
}
// About what the belts to storage will cost from here: they run to the
// nearest depot, a little longer than straight there.
export function storageCost(bp, tx, tz) {
  const out = {}
  const deps = S.stations.filter((x) => isDepot(x) && freePods(x, 'in').length)
  if (!deps.length) return out
  for (const e of bp.ext) {
    const x = tx + (e.px ?? bp.st[e.i].x)
    const z = tz + (e.pz ?? bp.st[e.i].z)
    const len = Math.min(...deps.map((d) => { const [w, h] = stationSize(d); return Math.max(d.x - x, 0, x - d.x - w) + Math.max(d.z - z, 0, z - d.z - h) })) + 4
    for (const [k, v] of Object.entries(linkCost(tierIn(e), len))) out[k] = (out[k] || 0) + v
  }
  return out
}
// What the drawings still waiting owe between them, or null.
export function owedNow() {
  let n = 0
  const cost = {}
  for (const st of S.stations) {
    if (!st.building?.owed) continue
    n++
    for (const [k, v] of Object.entries(st.building.owed)) cost[k] = (cost[k] || 0) + v
  }
  for (const p of S.beltPlans || []) if (p.cost) for (const [k, v] of Object.entries(p.cost)) cost[k] = (cost[k] || 0) + v
  return Object.keys(cost).length ? { n, cost, belts: (S.beltPlans || []).filter((p) => p.cost).length } : null
}
let acc = 0
export function tickPlans(dt) {
  if ((acc += dt) < 0.5) return
  acc = 0
  if (S.beltPlans?.length || S.stations.some((s) => s.building?.owed)) settlePlans()
}
