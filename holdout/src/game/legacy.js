// The player's legacy: embers, lessons learned, past camps, and what comes
// along to the next one. Kept in this browser. The rules are in
// legacyrules.js; what a running camp started with is in S.legacy.
import {
  S, newGame, setSite, makeSurvivor, addItem, rebuildFence, log, day, liberation, NET, addMoraleEvent, itemValue, survivorLevel, survivorStats,
} from './state.js'
import { ITEMS, MILESTONES, MODS, OCCUPATIONS, SITES, SKILL_KEYS, SKILL_MAX, PERK_LEVELS, PERKS, TRAITS, RES } from './data.js'
import { initSchedules } from './economy.js'
import { worth } from './output.js'
import { roomFor } from './weeklyrun.js'
import { records } from './achievements.js'
import { write } from './diary.js'
import {
  LESSONS, lesson, costAt, maxRank, spentOn, embersOf, cleanPerks, hardship, rankOf, flagOf, MIN_DAYS, FEAT_EMBERS, WEEKLY_EMBERS,
} from './legacyrules.js'

const KEY = 'holdout.legacy'
const MAX_CAMPS = 40
const num = (v) => (Number.isFinite(+v) && +v > 0 ? Math.floor(+v) : 0)
let mem = null
// A book from storage or from a file, with anything odd left out.
function tidy(b) {
  b = b && typeof b === 'object' ? b : {}
  const o = {
    embers: num(b.embers),
    earned: num(b.earned),
    perks: cleanPerks(b.perks),
    feats: b.feats && typeof b.feats === 'object' ? b.feats : {},
    ledger: b.ledger && typeof b.ledger === 'object' ? b.ledger : {},
    weekly: b.weekly && typeof b.weekly === 'object' ? b.weekly : {},
    camps: Array.isArray(b.camps) ? b.camps.filter((c) => c && typeof c === 'object' && c.name).slice(0, MAX_CAMPS) : [],
    count: num(b.count),
    next: b.next && typeof b.next === 'object' ? b.next : null,
    flag: flagOf(b.flag).id,
    welcomed: !!b.welcomed,
    gift: num(b.gift),
  }
  o.earned = Math.max(o.earned, o.embers)
  o.count = Math.max(o.count, o.camps.length)
  return o
}
export function book() {
  if (mem) return mem
  try {
    mem = tidy(JSON.parse(localStorage.getItem(KEY) || '{}'))
  } catch {
    mem = tidy({})
  }
  // achievements from before there was a legacy count too, once
  if (!mem.welcomed) {
    mem.welcomed = true
    let n = 0
    for (const id of Object.keys(records().ach || {})) if (!mem.feats[id]) (mem.feats[id] = 1), n++
    if (n) earn((mem.gift = n * FEAT_EMBERS))
    keep()
  }
  return mem
}
function keep() {
  try {
    localStorage.setItem(KEY, JSON.stringify(mem))
  } catch {}
}
// another tab of the game spent or earned some: read it again
if (typeof window !== 'undefined') window.addEventListener?.('storage', (e) => e.key === KEY && (mem = null))
function earn(n) {
  mem.embers += n
  mem.earned += n
}
// Is there anything to show yet? A first-time player sees none of it.
export const hasLegacy = () => book().earned > 0 || !!book().next || book().camps.length > 0
export const myRank = () => rankOf(book().earned)

// ---------------------------------------------------------------- spending
export const have = (id) => book().perks[id] || 0
export function whyNot(id) {
  const p = lesson(id)
  const n = have(id)
  if (n >= maxRank(p)) return 'max'
  if (p.req && !have(p.req)) return `Needs ${lesson(p.req).name}`
  if (p.rank && myRank() < p.rank) return 'rank'
  if (book().embers < costAt(p, n)) return 'embers'
  return null
}
export function learn(id) {
  if (whyNot(id)) return false
  const b = book()
  b.embers -= costAt(lesson(id), have(id))
  b.perks[id] = have(id) + 1
  keep()
  return true
}
// All of it back, to spend differently: nothing here is a mistake for good.
export function unlearnAll() {
  const b = book()
  const n = Object.entries(b.perks).reduce((a, [id, r]) => a + spentOn(lesson(id), r), 0)
  b.embers += n
  b.perks = {}
  keep()
  return n
}
export const spent = () => Object.entries(book().perks).reduce((a, [id, r]) => a + spentOn(lesson(id), r), 0)
export function setFlag(id) {
  if (flagOf(id).rank > myRank()) return
  book().flag = flagOf(id).id
  keep()
}

// ---------------------------------------------------------------- what a camp is worth
export const campId = () => `${S.seed}.${S.created}`
export function campCount() {
  const st = S.stats || {}
  const given = S.legacy?.given || []
  return {
    days: day(),
    hordes: Math.max(0, (st.raids || 0) - (st.raidsLost || 0)),
    bosses: st.bosses || 0,
    kills: st.kills || 0,
    goods: Math.round(worth(S.output?.made)),
    milestones: Object.keys(S.milestones || {}).filter((k) => S.milestones[k] && !given.includes(k)).length,
    signal: S.signal?.phase || 0,
    cleared: liberation().cleared,
    places: (st.places || []).length,
    people: S.survivors.length,
  }
}
export const sawThrough = () => !!S.won || !!S.libDone?.includes(1)
export const embersFor = (how = 'moved') => embersOf(campCount(), { how: sawThrough() ? 'won' : how, hard: S.legacy?.hard || [], tales: have('tales') })
export const paidFor = () => num(book().ledger[campId()])
// A camp pays only what it has not paid before, so loading an old save or
// going back to a shared camp never pays twice.
function settle(total) {
  const b = book()
  const id = campId()
  const n = Math.max(0, Math.floor(total) - num(b.ledger[id]))
  if (n) {
    delete b.ledger[id]
    b.ledger[id] = num(total)
    const ids = Object.keys(b.ledger)
    for (const k of ids.slice(0, Math.max(0, ids.length - 300))) delete b.ledger[k]
    earn(n)
  }
  return n
}

// The end of a camp of your own: its embers, a page in the book, and what
// comes along. `who` is the survivor who comes with you.
export function bank(how) {
  const b = book()
  const was = { earned: b.earned, rank: myRank() }
  const e = embersFor(how)
  const got = settle(e.total)
  const end = sawThrough() ? 'won' : how
  if (!e.early) {
    const best = [...(S.stats.memorial || []), ...S.survivors].sort((x, y) => (y.kills || 0) - (x.kills || 0))[0]
    const page = {
      id: campId(), name: S.campName || S.mp?.name || SITES[S.site || 'lumber'].name, site: S.site || 'lumber', day: day(), how: end,
      kills: S.stats.kills || 0, people: how === 'fell' ? 0 : S.survivors.length, lost: S.stats.deaths || 0, embers: e.total, hard: S.legacy?.hard || [], flag: S.legacy?.flag || 'tier',
      best: best?.kills ? { name: best.name, kills: best.kills } : null, at: Date.now(),
    }
    const seen = b.camps.findIndex((c) => c.id === page.id)
    if (seen >= 0) b.camps.splice(seen, 1)
    else b.count++
    b.camps.unshift(page)
    b.camps.length = Math.min(b.camps.length, MAX_CAMPS)
    b.next = { from: page.name, day: page.day, how: end, got, fresh: true, vet: null, items: [] }
    const L = leaders()
    if (how !== 'fell' && L.length) b.next.vet = packPerson(L[0])
    b.next.items = keepables().slice(0, 1 + have('keepsakes')).map(packItem)
  }
  keep()
  return { ...e, got, was, rank: myRank(), end }
}
// Who could come along: grown, best first.
export const leaders = () => S.survivors.filter((s) => s.age >= 16).sort((a, b) => survivorLevel(b) - survivorLevel(a) || (b.kills || 0) - (a.kills || 0))
export const keepables = () => [...S.items].filter((i) => ITEMS[i.id]).sort((a, b) => itemValue(b) - itemValue(a))
export function choose({ vet, items }) {
  const n = book().next
  if (!n) return
  if (vet) n.vet = packPerson(vet)
  if (items) n.items = items.slice(0, 1 + have('keepsakes')).map(packItem)
  keep()
}
const packPerson = (s) => ({ id: s.id, first: s.first, name: s.name, occ: s.occ, age: s.age, traits: [...s.traits], look: s.look, skills: { ...s.skills }, kills: s.kills || 0, nick: s.nick || null, runs: s.runs || 0, vet: s.vet ? s.vet.n + 1 : 1 })
const packItem = (i) => ({ uid: i.uid, id: i.id, q: i.q, cond: Math.max(50, Math.round(i.cond ?? 100)), mods: i.mods || [], heir: i.heir || null })

// ---------------------------------------------------------------- shared camps, feats, weekly runs
// A camp with friends may never end, so its embers come in as it goes: at
// dawn, and when it falls or sees it through. Someone who joined late gets
// the part they were there for.
export function payShare() {
  if (NET.role === 'solo' || S.weekly || !S.mp) return 0
  const since = Math.min(day(), S.mp.players?.[NET.pid]?.since || day())
  const n = settle((embersFor('fell').total * (day() - since + 1)) / day())
  if (n) keep()
  return n
}
export function payFeat(id) {
  const b = book()
  if (b.feats[id]) return 0
  b.feats[id] = 1
  earn(FEAT_EMBERS)
  keep()
  return FEAT_EMBERS
}
export function payWeekly(week, medal) {
  const b = book()
  const n = (WEEKLY_EMBERS[medal] || 0) - num(b.weekly[week])
  if (n <= 0) return 0
  b.weekly[week] = WEEKLY_EMBERS[medal]
  earn(n)
  keep()
  return n
}

// ---------------------------------------------------------------- a new camp
const PLACE = { lumber: 'the old lumber yard', farm: 'Hollis Farm', depot: 'the rail depot', marina: 'the marina on the river' }
const COUNT = ['Nobody', 'One', 'Two', 'Three', 'Four', 'Five', 'Six', 'Seven', 'Eight', 'Nine', 'Ten']
// Lay out a new camp in S with everything the book gives it. What came along
// from the last camp is used up by it (`used` once it really starts).
export function startCamp({ mode = 'restock', site = 'lumber', hard = [], flag = book().flag, name = '' } = {}) {
  const b = book()
  const perks = { ...b.perks }
  const next = b.next
  newGame()
  S.mode = mode === 'once' ? 'once' : 'restock'
  if (name.trim()) S.campName = name.trim().slice(0, 28)
  hard = hard.filter((id) => hardship(id))
  const L = (S.legacy = { perks, hard, flag: flagOf(flag).id, camps: b.count, given: [] })
  // hardships first, so what was learned still counts for something
  if (hard.includes('bare')) for (const k of Object.keys(S.res)) S.res[k] = k === 'food' || k === 'water' ? 12 : 0
  if (hard.includes('pair')) {
    const stay = S.survivors.slice(0, 2)
    for (const s of S.survivors.slice(2)) for (const k of Object.keys(s.equip)) s.equip[k] = null
    S.survivors = stay
  }
  setSite(site)
  if (hard.includes('bare')) for (const k of Object.keys(S.res)) S.res[k] = Math.min(S.res[k], 12)
  for (const [id, n] of Object.entries(perks)) {
    const p = lesson(id)
    for (const [k, v] of Object.entries(p.start || {})) if (RES[k]) S.res[k] = (S.res[k] || 0) + v * n
    for (const m of p.milestones || []) if (MILESTONES[m]) (S.milestones[m] = 1), L.given.push(m)
    for (let i = 0; i < Math.min(n, p.items?.length || 0); i++) {
      addItem(p.items[i], { cond: 85 })
      for (const [k, v] of Object.entries(p.ammo[i])) S.res[k] = (S.res[k] || 0) + v
    }
    if (p.fence) {
      S.fence.level = Math.max(S.fence.level, p.fence)
      rebuildFence()
    }
    if (p.people) for (let i = 0; i < p.people * n; i++) S.survivors.push(makeSurvivor({ age: 21 + ((i * 11 + S.seed) % 30) }))
    if (p.van) Object.assign(S.vehicles[0], { cond: 80, broken: false })
  }
  const vet = next?.vet && unpackPerson(next.vet)
  if (vet) {
    S.survivors.unshift(vet)
    L.vet = vet.id
  }
  for (const i of next?.items || []) {
    if (!ITEMS[i?.id]) continue
    const it = addItem(i.id, { q: Math.min(3, num(i.q)), cond: Math.min(100, num(i.cond) || 50), mods: (Array.isArray(i.mods) ? i.mods : []).filter((m) => MODS[m]) })
    it.heir = i.heir || { camp: String(next.from).slice(0, 28), day: num(next.day) }
    // the one who carried it here keeps it
    const slot = ITEMS[i.id].slot
    if (vet && slot in vet.equip && !vet.equip[slot]) vet.equip[slot] = it.uid
  }
  // beds and a first meal for everyone beyond the usual four
  const more = S.survivors.length - 4
  if (more > 0) {
    if (!hard.includes('bare')) (S.res.food += 8 * more), (S.res.water += 8 * more)
    for (let i = 0; i < more; i += 4) roomFor('bunkhouse')
  }
  initSchedules()
  // the first line of the journal, in the camp's own words
  const n = S.survivors.length
  const first = S.log.find((l) => l.text.startsWith('Day 1.'))
  if (first) first.text = `Day 1. ${COUNT[n] || n} of you made it to ${PLACE[S.site] || PLACE.lumber}. It will have to do.`
  if (next?.from) log(vet ? `${vet.first} lit the first fire with embers carried from ${next.from}. ${next.day} days there. Now here.` : `The first fire was lit with embers dug out of ${next.from}.`, 'story')
  if (vet) {
    write(vet, `I carried the fire all the way from ${next.from}. The others look at me as if I know what to do. I know what not to do. That is a start.`, 'story')
    addMoraleEvent(`${vet.first} has done this before`, 6, 3)
  }
  return S
}
function unpackPerson(v) {
  if (!OCCUPATIONS[v.occ] || !v.look?.hair) return null
  const s = makeSurvivor({ occ: v.occ, first: String(v.first).slice(0, 20), age: Math.max(16, num(v.age) || 30) })
  s.name = String(v.name).slice(0, 40)
  s.look = v.look
  const traits = (v.traits || []).filter((t) => TRAITS[t])
  if (traits.length) s.traits = traits
  const share = 0.5 + 0.1 * have('veteran')
  s.perkChoices = []
  for (const k of SKILL_KEYS) {
    const base = 1 + (OCCUPATIONS[v.occ].skills[k] || 0)
    s.skills[k] = Math.min(SKILL_MAX, Math.max(base, 1 + Math.round(((num(v.skills?.[k]) || 1) - 1) * share)))
    PERK_LEVELS.forEach((lv, tier) => s.skills[k] >= lv && PERKS[k]?.[tier] && s.perkChoices.push({ skill: k, tier }))
  }
  s.kills = num(v.kills)
  s.runs = num(v.runs)
  if (v.nick) s.nick = v.nick
  s.vet = { n: num(v.vet) || 1, from: String(book().next?.from || '').slice(0, 28) }
  s.hp = survivorStats(s).maxHp
  return s
}
// The first look at the title screen after a camp: where the embers came
// from, once. Read from the book, not from a note left at the last moment:
// a busy browser can drop what was stored right before a reload.
export function arrival() {
  const n = book().next
  if (!n?.fresh) return null
  n.fresh = false
  keep()
  return { got: num(n.got), from: String(n.from).slice(0, 28) }
}
// Is the camp in S one that was left a moment ago? (A backup loaded on
// purpose, later, is not.)
export const justLeft = () => {
  const c = book().camps[0]
  return !!c && c.id === campId() && c.how !== 'fell' && !!book().next && Math.abs(Date.now() - c.at) < 120e3
}
// The new camp is under way: what came along has arrived.
export function used() {
  const b = book()
  if (!b.next) return
  b.next = null
  keep()
}

// ---------------------------------------------------------------- with a save file
export const exportBook = () => book()
// From a save file: the book that has seen more wins, the other is dropped.
export function adoptBook(raw) {
  if (!raw || typeof raw !== 'object') return false
  const o = tidy({ ...raw, welcomed: true })
  if (o.earned <= book().earned) return false
  mem = o
  keep()
  return true
}
export { MIN_DAYS, LESSONS }
