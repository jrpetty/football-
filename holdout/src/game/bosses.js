// The great infected, as the camp knows them. One is about at a time: first
// a sighting on the radio and a place on the map where it has gone to
// ground, then, a few nights later, its own horde at the wall. A squad can
// go and find it first, and what they do to it stays done.
//
// S.boss: { kind, rank, max, hp, locId, at, since, tries, down }
// Only `hp`, `down` and `by` are ever changed by a fight (anybody's: a
// friend's run, a captain's horde). Everything that follows from a death is
// settled here, by whoever runs the camp's clock.
import { S, NET, day, log, gain, addItem, addMoraleEvent, placeOf, isLooted } from './state.js'
import { DAY_MIN, ITEMS } from './data.js'
import { BOSSES, BOSS_KINDS, BOSS_RULES as R, bossHp, trophyText } from './bossdata.js'
import { bus, pick, rint, chance, clamp } from '../core/util.js'

export const bossNow = () => (S?.boss && !S.boss.down ? S.boss : null)
export const bossDef = (b = S?.boss) => (b ? BOSSES[b.kind] : null)
export const bossAt = (locId) => {
  const b = bossNow()
  return b && b.locId === locId ? b : null
}
export const bossPlace = () => (S?.boss ? S.cityLocs?.find((l) => l.id === S.boss.locId) || null : null)
const heads = () => Object.values(S.trophies || {}).reduce((a, b) => a + b, 0)
export const rankNow = () => Math.min(R.maxRank, 1 + Math.floor(heads() / 2))
const night = (d) => (d - 1) * DAY_MIN + 22 * 60

// ---------------------------------------------------------------- who and where
function nextKind() {
  const T = S.trophies || {}
  // each of the five once before any comes round again; never the same twice
  const low = Math.min(...BOSS_KINDS.map((k) => T[k] || 0))
  const pool = BOSS_KINDS.filter((k) => (T[k] || 0) === low && k !== S.lastBoss)
  // the first is always one that teaches the lesson plainly
  if (!heads()) return pick(['foreman', 'bullbar'])
  return pick(pool.length ? pool : BOSS_KINDS.filter((k) => k !== S.lastBoss))
}
function lairFor(kind, not = null) {
  const B = BOSSES[kind]
  const top = Math.min(5, 2 + Math.floor(day() / 8))
  const ok = (S.cityLocs || []).filter((l) => !l.minor && l.id !== not && !placeOf(l.id).cleared && !(S.events || []).some((e) => e.locId === l.id))
  const fresh = ok.filter((l) => !isLooted(l.id))
  const by = (list, f) => list.filter(f)
  return pick([by(fresh, (l) => B.lairs.includes(l.type) && l.level <= top), by(fresh, (l) => B.lairs.includes(l.type)), by(fresh, (l) => l.level <= top), fresh, ok].find((l) => l.length) || []) || null
}
// The night it comes: not on a Blood Moon, which has a horde of its own.
let bloodMoon = () => false
export const setBloodMoon = (fn) => (bloodMoon = fn)
function nightFrom(d) {
  while (bloodMoon(d)) d++
  return night(d)
}

export function sightBoss(kind = nextKind()) {
  const loc = lairFor(kind)
  if (!loc) return null
  const rank = rankNow()
  const max = bossHp(kind, rank)
  S.boss = { kind, rank, max, hp: max, locId: loc.id, at: nightFrom(day() + R.scout), since: S.time, tries: 0 }
  S.lastBoss = kind
  S.bossNext = null
  const B = BOSSES[kind]
  log(`Radio: something big is in ${loc.name}. People are calling it ${B.name}. ${B.line}`, 'story')
  bus.emit('bossSeen', { kind, locId: loc.id })
  return S.boss
}

// ---------------------------------------------------------------- the clock
// Called each tick by the economy, with the camp's threat.
export function tickBoss(threat, newDay) {
  if (!S || S.weekly || S.over) return
  const b = S.boss
  if (b?.down) return settleBoss()
  if (b) {
    if (newDay && !S.raid && b.hp < b.max) b.hp = Math.min(b.max, b.hp + b.max * R.mend)
    return
  }
  if (S.won || S.finale) return
  if (S.bossNext == null) S.bossNext = Math.max(S.time, (R.firstDay - 1) * DAY_MIN + 9 * 60)
  if (S.time < S.bossNext) return
  if (threat < R.threat && day() < R.latest) return void (S.bossNext = S.time + DAY_MIN / 2)
  if (sightBoss()) bus.emit('bossPlanned')
  else S.bossNext = S.time + DAY_MIN / 2
}

// ---------------------------------------------------------------- a fight's outcome
// Hurt it (any fight, anywhere). What is left is what the next fight meets.
export function setBossHp(hp, by = null) {
  const b = bossNow()
  if (!b) return
  b.hp = clamp(hp, 0, b.max)
  if (b.hp > 0) return
  b.hp = 0
  b.down = S.time || 1
  b.by = by
  if (NET.role !== 'client') settleBoss()
}
// The wall held without finishing it, or fell: it goes off to lick its
// wounds somewhere else and comes back.
export function bossWithdraws() {
  const b = bossNow()
  if (!b) return
  b.tries = (b.tries || 0) + 1
  b.at = nightFrom(day() + R.again)
  const loc = lairFor(b.kind, b.locId)
  if (loc) b.locId = loc.id
  log(`${BOSSES[b.kind].name} went off into the dark${b.hp < b.max * 0.97 ? `, hurt (${Math.max(1, Math.round((b.hp / b.max) * 100))}% left in it)` : ''}. It was last seen near ${loc?.name || 'the city'}. It will be back.`, 'bad')
  bus.emit('bossGone', { kind: b.kind, locId: b.locId })
  bus.emit('bossPlanned')
}

// The horde it led is over: what the fight (whoever ran it) did to it.
export function bossRaidEnd(report) {
  const r = report?.boss
  const b = bossNow()
  if (!r || !b || b.kind !== r.kind) return
  if (r.dead) return setBossHp(0, r.by || null)
  if (Number.isFinite(r.hp)) b.hp = clamp(Math.min(b.hp, r.hp * b.max), 1, b.max)
  bossWithdraws()
}

const RELIC = { foreman: ['sledge', 'axe'], bullbar: ['shotgun', 'machete'], matron: ['crossbow', 'machete'], choir: ['katana', 'crossbow'], cinder: ['axe', 'shotgun'] }
export function bossLoot(b) {
  const r = b.rank
  const res = { cash: 250 + 150 * r, parts: 8 + 4 * r, electronics: 4 + 2 * r, meds: 4 + 2 * r, specimen: 2 + r, schematic: 1 + Math.floor(r / 2) }
  if (r >= 2) res.module = 1
  if (r >= 3) res.core = 1
  return res
}
function settleBoss() {
  const b = S.boss
  if (!b?.down) return
  S.boss = null
  const B = BOSSES[b.kind]
  S.trophies ||= {}
  const n = (S.trophies[b.kind] = (S.trophies[b.kind] || 0) + 1)
  S.stats.bosses = (S.stats.bosses || 0) + 1
  S.bossNext = S.time + rint(R.gap[0], R.gap[1]) * DAY_MIN
  const loot = bossLoot(b)
  gain(loot)
  const pool = (RELIC[b.kind] || []).filter((id) => ITEMS[id])
  let item = null
  if (pool.length && (n === 1 || chance(0.5))) item = addItem(pick(pool), { q: b.rank >= 3 ? 3 : 2, cond: 100 })
  addMoraleEvent(`${B.name} is dead`, 12, 3)
  log(`${B.name} is dead${b.by ? `. ${b.by} finished it` : ''}. ${B.trophy.name} goes up by the gate: ${lower(trophyText(b.kind, n))}`, 'good')
  bus.emit('bossDown', { kind: b.kind, rank: b.rank, n, by: b.by || null, loot, item: item?.id || null })
  bus.emit('bossPlanned')
}
const lower = (s) => s.charAt(0).toLowerCase() + s.slice(1)

// ---------------------------------------------------------------- hordes it leads
// Does the next horde have it at the head? (economy.js scheduleRaid)
export function bossNight(at) {
  const b = bossNow()
  if (!b || S.weekly) return null
  return b.at <= at + 20 * 60 ? Math.max(b.at, S.time + 60) : null
}
// How much it weighs in a horde that plays out unseen.
export const bossWeight = (b = bossNow()) => (b ? b.hp / 5 : 0)
// An unseen fight: it falls to a strong camp, and is hurt by any other.
export function bossUnseen(ratio) {
  const b = bossNow()
  if (!b) return null
  const kind = b.kind
  const left = b.hp - b.max * clamp((ratio - 0.3) * 0.75, 0.04, 1)
  setBossHp(left, null)
  const dead = left <= 0
  if (!dead) bossWithdraws()
  return { kind, dead, hp: Math.max(0, left / b.max) }
}

// What the brief, the map and the warning say.
export function bossIntel() {
  const b = bossNow()
  if (!b) return null
  return { ...b, def: BOSSES[b.kind], loc: bossPlace(), in: b.at - S.time, frac: b.hp / b.max }
}
