// HUNGER quests and the player's stash: what each quest needs and where to go, what you have, what to
// collect next raid, what to keep and what you can sell. All from the researched quest list (sources in
// quests.json) and what the player tells the coach; nothing is read from the game.

import questsData from '../../profiles/hunger/quests.json' with { type: 'json' }
import { ARMOUR, AMMO, ITEMS, MAPS, RECIPES, WEAPONS, findNamed, norm } from './data.ts'
import { CATALOGUE, catalogueItem, usesOf } from './catalogue.ts'
import { questSpots, type Atlas, type AtlasSpot } from './atlas.ts'

export interface QuestStep {
  readonly text: string
  readonly kind: 'collect' | 'talk' | 'deliver' | 'visit' | 'other' | 'kill' | 'extract' | string
  readonly items: readonly (readonly [string, number])[]
  readonly map: string | null
  readonly place: string | null
  readonly extractNeeded: boolean | null
}

export interface Quest {
  readonly id: string
  readonly name: string
  readonly giver: string
  readonly line: string
  readonly order: number | null
  readonly type: 'story' | 'daily' | 'weekly' | 'monthly' | string
  readonly difficulty: string | null
  readonly requires: readonly string[]
  readonly level: number | null
  readonly steps: readonly QuestStep[]
  readonly rewards: readonly string[]
  readonly tips: readonly string[]
  readonly confidence: string
  readonly notes: string | null
  readonly ref: string | null
  /** The game's own id ("Quest.Reynauld.Q01"), which the place atlas tags objectives with. */
  readonly gameId?: string | null
}

export interface Giver {
  readonly name: string
  readonly where: string
  readonly notes: string
}

const d = questsData as unknown as { givers: Giver[]; quests: Quest[]; unknown: string[]; sources: { title: string; url: string }[] }

export const QUEST_LIST: readonly Quest[] = d.quests
export const GIVERS: readonly Giver[] = d.givers
export const QUEST_UNKNOWN: readonly string[] = d.unknown
export const QUEST_SOURCES = d.sources
const byId = new Map(QUEST_LIST.map((q) => [q.id, q]))
export const questById = (id: string) => byId.get(id) ?? null

// --- Names -------------------------------------------------------------------------------------------

/** Every thing a player can have: items, quest items, weapons, armour, ammo and what recipes make. */
export const ALL_ITEM_NAMES: readonly string[] = [
  ...new Set([
    ...ITEMS.map((i) => i.name),
    ...QUEST_LIST.flatMap((q) => q.steps.flatMap((s) => s.items.map((i) => i[0]))),
    ...WEAPONS.map((w) => w.name),
    ...ARMOUR.map((a) => a.name),
    ...AMMO.map((a) => a.name),
    ...RECIPES.map((r) => r.output),
    ...CATALOGUE.filter((i) => i.category !== 'cosmetic').map((i) => i.name),
  ]),
].filter((n) => n && n.length >= 3)

/** The item named in the text ("flour", "30 dreg heads", "a bronze key"), as the game writes it. */
export function itemNamed(text: string): string | null {
  const q = norm(text)
  // Heads, feet, hands: the game writes "Dreg Head"; players say "dreg heads".
  const singular = q.replace(/ (\w+?)(?:es|s) /g, (m, w: string) => (['glass', 'grass', 'moss', 'press', 'bezoar'].some((x) => w.startsWith(x)) ? m : ` ${w} `))
  return findNamed(q, ALL_ITEM_NAMES, (n) => n, 3) ?? findNamed(singular, ALL_ITEM_NAMES, (n) => n, 3) ?? (q.includes(' feet ') ? findNamed(q.replace(' feet ', ' foot '), ALL_ITEM_NAMES, (n) => n) : null)
}

/** The quest named in the text (whole name, or its distinctive words). */
export function questNamed(text: string): Quest | null {
  const hit = findNamed(text, QUEST_LIST, (x) => x.name, 5)
  if (hit) return hit
  // "the dough quest", "making dough": every word of the name over three letters.
  const q = norm(text)
  const words = (n: string) => norm(n).trim().split(' ').filter((w) => w.length > 3 && !['quest', 'with', 'from', 'that', 'this', 'your', 'their'].includes(w))
  const scored = QUEST_LIST.map((x) => ({ x, w: words(x.name) })).filter((s) => s.w.length && s.w.every((w) => q.includes(` ${w} `)))
  scored.sort((a, b) => b.w.length - a.w.length)
  if (scored[0]) return scored[0].x
  // "the watchtowers quest", "the bloat": every word said is in the name of one quest only (one of them a long word).
  const said = q.trim().split(' ').filter((w) => w && !SAID_STOP.has(w) && !/^\d+$/.test(w)).map(stem)
  if (!said.length || said.length > 4 || !said.some((w) => w.length >= 5)) return null
  const hits = QUEST_LIST.filter((x) => {
    const name = new Set(norm(x.name).trim().split(' ').map(stem))
    return said.every((w) => name.has(w))
  })
  return hits.length === 1 ? hits[0] : null
}
const SAID_STOP = new Set(['the', 'a', 'an', 'of', 'in', 'on', 'my', 'our', 'to', 'for', 'and', 'at', 'it', 'this', 'that', 'quest', 'quests', 'with', 'from', 'your'])
const stem = (w: string) => (w.length > 3 ? w.replace(/s$/, '') : w)

export const giverNamed = (text: string): Giver | null => findNamed(text, GIVERS, (g) => g.name, 4)

const mapName = (id: string | null) => (id ? (MAPS.find((m) => m.id === id)?.name ?? id) : null)

// --- Progress and the stash --------------------------------------------------------------------------

export { EMPTY_STASH, isStashBook, type StashBook } from './stashBook.ts'
import { EMPTY_STASH, type StashBook } from './stashBook.ts'

const add = (rec: Readonly<Record<string, number>>, item: string, n: number): Record<string, number> => {
  const out = { ...rec }
  const v = Math.max(0, Math.min(1_000_000, Math.round((out[item] ?? 0) + n)))
  if (v) out[item] = v
  else delete out[item]
  return out
}

export const setCount = (b: StashBook, item: string, n: number): StashBook => ({ ...b, stash: add({ ...b.stash, [item]: 0 }, item, n) })
export const addToStash = (b: StashBook, item: string, n: number): StashBook => ({ ...b, stash: add(b.stash, item, n) })
export const addToHaul = (b: StashBook, item: string, n: number): StashBook => ({ ...b, haul: add(b.haul, item, n) })
/** Out alive: what you carried goes into the stash. */
export const extractHaul = (b: StashBook): StashBook => ({ ...b, stash: Object.entries(b.haul).reduce((s, [k, n]) => add(s, k, n), b.stash), haul: {} })
/** Died: what you carried this raid is gone. */
export const loseHaul = (b: StashBook): StashBook => ({ ...b, haul: {} })
export const have = (b: StashBook, item: string) => b.stash[item] ?? 0

export function markDone(b: StashBook, id: string, isDone = true): StashBook {
  const done = new Set(b.done)
  if (isDone) done.add(id)
  else done.delete(id)
  return { ...b, done: [...done], active: b.active.filter((x) => !(isDone && x === id)) }
}

export function markActive(b: StashBook, id: string, on = true): StashBook {
  const active = new Set(b.active)
  if (on) active.add(id)
  else active.delete(id)
  return { ...b, active: [...active] }
}

/** Items a finished quest took: how many came off the stash, how many off this raid's haul. */
export interface Used {
  readonly item: string
  readonly stash: number
  readonly haul: number
}

/**
 * A quest finished: ticked done, and the items it needs (handed in, or left where it said) come off the stash
 * first, then this raid's haul, as far as you have them. Returns what was taken, so Undo can put it back. A quest
 * already done takes nothing.
 */
export function completeQuest(b: StashBook, id: string): { book: StashBook; used: Used[] } {
  const q = questById(id)
  if (!q) return { book: b, used: [] }
  let book = markDone(b, id)
  if (b.done.includes(id)) return { book, used: [] }
  const used: Used[] = []
  for (const [item, n] of questItems(q)) {
    const stash = Math.min(n, book.stash[item] ?? 0)
    const haul = Math.min(n - stash, book.haul[item] ?? 0)
    if (!stash && !haul) continue
    book = { ...book, stash: add(book.stash, item, -stash), haul: add(book.haul, item, -haul) }
    used.push({ item, stash, haul })
  }
  return { book, used }
}

/** What ticking a quest done took, from the book before and after: the drop in each of its items, stash and haul. */
export function usedBetween(id: string, before: StashBook, after: StashBook): Used[] {
  const q = questById(id)
  if (!q) return []
  return questItems(q).flatMap(([item]) => {
    const stash = Math.max(0, (before.stash[item] ?? 0) - (after.stash[item] ?? 0))
    const haul = Math.max(0, (before.haul[item] ?? 0) - (after.haul[item] ?? 0))
    return stash || haul ? [{ item, stash, haul }] : []
  })
}

/** Undo a quest just finished: not done again, on it again if it was, and what it took put back where it came from. */
export function undoComplete(b: StashBook, id: string, used: readonly Used[], wasActive: boolean): StashBook {
  let book = markDone(b, id, false)
  if (wasActive) book = markActive(book, id)
  for (const u of used) book = { ...book, stash: add(book.stash, u.item, u.stash), haul: add(book.haul, u.item, u.haul) }
  return book
}

/** "3 Grey Ham taken out of your stash." for what a finished quest took ('' when nothing). */
export function usedLine(used: readonly Used[]): string {
  if (!used.length) return ''
  const fromStash = used.some((u) => u.stash > 0)
  const fromHaul = used.some((u) => u.haul > 0)
  const where = fromStash && fromHaul ? 'your stash and this raid’s haul' : fromHaul ? 'this raid’s haul' : 'your stash'
  return `${used.map((u) => `${u.stash + u.haul} ${u.item}`).join(', ')} taken out of ${where}.`
}

// --- What is open, what is next ---------------------------------------------------------------------

export type QuestState = 'done' | 'active' | 'open' | 'soon' | 'locked'

/** Open: everything it needs is done. Soon: one quest away. Active: the player said they are on it. */
export function questState(q: Quest, b: StashBook): QuestState {
  const done = new Set(b.done)
  if (done.has(q.id)) return 'done'
  if (b.active.includes(q.id)) return 'active'
  if (q.requires.every((r) => done.has(r))) return 'open'
  if (q.requires.every((r) => done.has(r) || (questById(r)?.requires ?? []).every((rr) => done.has(rr)))) return 'soon'
  return 'locked'
}

/** The quests the player is on and has not finished, in quest order. */
export const myQuests = (b: StashBook): Quest[] => QUEST_LIST.filter((q) => b.active.includes(q.id) && !b.done.includes(q.id))

/** The quests to work on now: the ones the player is on, else every open story quest. */
export function currentQuests(b: StashBook): Quest[] {
  const active = myQuests(b)
  if (active.length) return active
  return QUEST_LIST.filter((q) => q.type === 'story' && questState(q, b) === 'open')
}

/** Quests that open after one more: story quests one step away, and open repeatables. */
export const upcomingQuests = (b: StashBook): Quest[] => QUEST_LIST.filter((q) => q.type === 'story' && questState(q, b) === 'soon')

export const questItems = (q: Quest): [string, number][] => {
  const m = new Map<string, number>()
  for (const s of q.steps) for (const [item, n] of s.items) m.set(item, (m.get(item) ?? 0) + n)
  return [...m]
}

export interface Need {
  readonly item: string
  readonly need: number
  readonly have: number
  readonly short: number
  readonly quests: readonly string[]
}

/** What a set of quests needs, against the stash (and this raid's haul). */
export function needsOf(quests: readonly Quest[], b: StashBook): Need[] {
  const m = new Map<string, { need: number; quests: string[] }>()
  for (const q of quests)
    for (const [item, n] of questItems(q)) {
      const e = m.get(item) ?? { need: 0, quests: [] }
      e.need += n
      e.quests.push(q.name)
      m.set(item, e)
    }
  return [...m]
    .map(([item, e]) => {
      const got = have(b, item) + (b.haul[item] ?? 0)
      return { item, need: e.need, have: got, short: Math.max(0, e.need - got), quests: e.quests }
    })
    .sort((x, y) => y.short - x.short || x.item.localeCompare(y.item))
}

/** Quests not yet done that need an item, with how many. */
export function questsNeeding(item: string, b: StashBook = EMPTY_STASH): { quest: Quest; count: number; state: QuestState }[] {
  return QUEST_LIST.flatMap((q) => {
    const n = questItems(q).find(([i]) => i === item)?.[1]
    if (!n || b.done.includes(q.id)) return []
    return [{ quest: q, count: n, state: questState(q, b) }]
  }).sort((x, y) => rank(x.state) - rank(y.state))
}
const rank = (s: QuestState) => ['active', 'open', 'soon', 'locked', 'done'].indexOf(s)

const KIT = new Set([...WEAPONS.map((w) => w.name), ...ARMOUR.map((a) => a.name), ...AMMO.map((a) => a.name)])
/** What an item is made into (the catalogue's recipes, else the researched ones). */
const RECIPE_INPUT = (item: string): string[] => {
  const cat = catalogueItem(item)
  const fromCat = cat ? usesOf(cat, 'recipe').map((r) => r.replace(/\s*\(.*$/, '')) : []
  return fromCat.length ? fromCat : RECIPES.filter((r) => norm(r.inputs.map((x) => x[0]).join(' ')).includes(norm(item))).map((r) => r.output)
}
const valueOf = (item: string) => catalogueItem(item)?.valueText ?? ITEMS.find((i) => i.name === item)?.value ?? null

export interface StashPlan {
  /** Short for the quests you are on (or the open ones). */
  readonly now: Need[]
  /** Short for the quests that open next. */
  readonly soon: Need[]
  /** Keep: how many of each, and why. */
  readonly keep: { item: string; have: number; keep: number; why: string }[]
  /** Spare: not needed by any quest still to do. */
  readonly spare: { item: string; have: number; spare: number; why: string; value: string | null }[]
}

export function stashPlan(b: StashBook): StashPlan {
  const current = currentQuests(b)
  const next = upcomingQuests(b)
  const now = needsOf(current, b)
  const soon = needsOf(next, { ...b, stash: Object.fromEntries(Object.entries(b.stash).map(([k, n]) => [k, Math.max(0, n - (now.find((x) => x.item === k)?.need ?? 0))])) })
  const keep: StashPlan['keep'] = []
  const spare: StashPlan['spare'] = []
  for (const [item, n] of Object.entries(b.stash).sort((x, y) => x[0].localeCompare(y[0]))) {
    const later = QUEST_LIST.filter((q) => !b.done.includes(q.id) && questItems(q).some(([i]) => i === item))
    const needNow = now.find((x) => x.item === item)?.need ?? 0
    const needSoon = soon.find((x) => x.item === item)?.need ?? 0
    const laterCount = later.reduce((s, q) => s + (questItems(q).find(([i]) => i === item)?.[1] ?? 0), 0)
    const recipes = RECIPE_INPUT(item)
    if (needNow || needSoon) {
      const k = Math.min(n, needNow + needSoon)
      keep.push({ item, have: n, keep: k, why: `for ${[...new Set([...(now.find((x) => x.item === item)?.quests ?? []), ...(soon.find((x) => x.item === item)?.quests ?? [])])].join(', ')}` })
      if (n > k && !laterCount && !KIT.has(item) && !recipes.length) spare.push({ item, have: n, spare: n - k, why: 'more than your quests need', value: valueOf(item) })
    } else if (laterCount) keep.push({ item, have: n, keep: Math.min(n, laterCount), why: `later quests need ${laterCount} (${later.slice(0, 2).map((q) => q.name).join(', ')}${later.length > 2 ? '…' : ''})` })
    else if (KIT.has(item)) keep.push({ item, have: n, keep: n, why: 'your kit' })
    else if (recipes.length) keep.push({ item, have: n, keep: n, why: `crafting (${recipes.slice(0, 2).join(', ')})` })
    else spare.push({ item, have: n, spare: n, why: 'no quest still to do needs it', value: valueOf(item) })
  }
  return { now, soon, keep, spare }
}

/** Picking something up: do you need it? Counts the stash and this raid's haul against quests still to do. */
export function pickupAdvice(item: string, b: StashBook): string {
  const got = have(b, item)
  const carrying = b.haul[item] ?? 0
  const needs = questsNeeding(item, b).filter((x) => x.state !== 'locked')
  const total = needs.reduce((s, x) => s + x.count, 0)
  const holding = `You have ${got} ${item} in your stash${carrying ? ` and ${carrying} on you` : ''}`
  if (!needs.length) {
    const later = questsNeeding(item, b)
    const recipes = RECIPE_INPUT(item)
    if (later.length) return `${holding}. Only a locked quest needs it (${later[0].quest.name}, ${later[0].count}); worth it if you have room.`
    if (recipes.length) return `${holding}. No quest needs it; it goes into ${recipes.slice(0, 2).join(' and ')}.`
    return `${holding}. No quest still to do needs it; take it only to sell${valueOf(item) ? ` (${valueOf(item)})` : ''} or if you have room.`
  }
  const short = total - got - carrying
  const list = needs.slice(0, 3).map((x) => `${x.quest.name} ${x.count}`).join(', ')
  if (short <= 0) return `${holding}: enough for your quests (${list}). Do you need more? Leave it if your bag is full.`
  return `${holding}; your quests need ${total} (${list}), so ${short} more. Take it.`
}

// --- Lines and cards ---------------------------------------------------------------------------------

export function stepLine(s: QuestStep): string {
  const where = s.place ? ` at ${s.place}${s.map ? ` (${mapName(s.map)})` : ''}` : s.map ? ` on ${mapName(s.map)}` : ''
  return `${s.text.replace(/\s*\(.*?\)\s*$/, '')}${where && !s.text.includes(s.place ?? '\u0000') ? where : ''}`
}

/** Where to go for a quest: the maps and places its steps name. */
export function questPlaces(q: Quest): { map: string; place: string | null }[] {
  const seen = new Set<string>()
  return q.steps.flatMap((s) => {
    if (!s.map) return []
    const key = `${s.map}|${s.place}`
    if (seen.has(key)) return []
    seen.add(key)
    return [{ map: s.map, place: s.place }]
  })
}

export function questLine(q: Quest, b: StashBook = EMPTY_STASH): string {
  const items = questItems(q)
  const places = questPlaces(q)
  const state = questState(q, b)
  const req = q.requires.map((r) => questById(r)?.name).filter(Boolean)
  return [
    `${q.name} (${q.giver}, ${q.type === 'story' ? q.line : `${q.type} repeatable`}).`,
    state === 'locked' || state === 'soon' ? `Opens after ${req.join(' and ')}.` : state === 'done' ? 'You have done it.' : null,
    `Steps: ${q.steps.map(stepLine).join('; ')}.`,
    items.length ? `Needs ${items.map(([i, n]) => `${n} ${i}${b.stash[i] !== undefined || state !== 'locked' ? ` (you have ${have(b, i)})` : ''}`).join(', ')}.` : null,
    places.length ? `Go to ${places.map((p) => (p.place ? `${p.place} on ${mapName(p.map)}` : mapName(p.map))).join('; ')}.` : null,
    q.notes ? `Note: ${q.notes}` : null,
  ]
    .filter(Boolean)
    .join(' ')
}

/** A short line for speaking: what to do and what it needs, no notes. */
export function questBrief(q: Quest, b: StashBook = EMPTY_STASH): string {
  const items = questItems(q)
  const places = questPlaces(q)
  return [
    `Steps: ${q.steps.map(stepLine).slice(0, 4).join('; ')}${q.steps.length > 4 ? '…' : ''}.`,
    items.length ? `Needs ${items.map(([i, n]) => `${n} ${i} (you have ${have(b, i)})`).join(', ')}.` : null,
    places.length ? `Ask "where is ${q.name}" to see it on your map.` : null,
  ]
    .filter(Boolean)
    .join(' ')
}

export const giverQuests = (g: Giver) => QUEST_LIST.filter((q) => q.giver === g.name)

/** A quest's spots on this map: its objectives (by the game's quest id or title) and the places its steps name here. */
export function spotsOfQuest(atlas: Atlas, q: Quest): AtlasSpot[] {
  const places = questPlaces(q)
    .filter((p) => p.map === atlas.map && p.place)
    .map((p) => p.place!)
  return questSpots(atlas, { gameId: q.gameId ?? null, name: q.name, places })
}

/** Objectives on this map for the quests you are on (else the open story quests). */
export function questSpotsFor(atlas: Atlas, b: StashBook, quests: readonly Quest[] = currentQuests(b)): { spot: AtlasSpot; quest: string; id: string }[] {
  return quests.flatMap((q) => spotsOfQuest(atlas, q).map((spot) => ({ spot, quest: q.name, id: q.id })))
}

const OBJECTIVE_STOP = new Set(['the', 'and', 'for', 'with', 'all', 'your', 'you', 'from', 'into', 'find', 'collect', 'bring', 'visit', 'talk', 'return', 'kill', 'get', 'take', 'deliver', 'obtain', 'locate', 'inspect', 'search', 'four', 'three', 'two', 'five', 'six', 'ten', 'some', 'any', 'this', 'that', 'them', 'their', 'there', 'near', 'inside', 'out', 'back'])
const objectiveWords = (s: string) => new Set(norm(s).trim().split(' ').filter((w) => w.length > 2 && !/^\d+$/.test(w) && !OBJECTIVE_STOP.has(w)).map((w) => w.replace(/(?<=..)s$/, '')))

/** The quest a tracker line belongs to ("Visit all 4 watchtowers", "Locate the Galerius Watchtower"), preferring the ones you are on. */
export function questFromObjective(text: string, b: StashBook): Quest | null {
  const t = objectiveWords(text)
  if (!t.size) return null
  const n = norm(text)
  let best: { q: Quest; score: number } | null = null
  for (const q of QUEST_LIST) {
    if (b.done.includes(q.id)) continue
    const qw = objectiveWords([q.name, ...q.steps.map((s) => `${s.text} ${s.place ?? ''}`)].join(' '))
    let hit = 0
    for (const w of t) if (qw.has(w)) hit++
    let score = hit / t.size
    if (n.includes(norm(q.name))) score += 1
    const st = questState(q, b)
    score *= st === 'active' ? 1.35 : st === 'open' ? 1.1 : st === 'locked' ? 0.8 : 1
    if (!best || score > best.score) best = { q, score }
  }
  return best && best.score >= 0.5 ? best.q : null
}
