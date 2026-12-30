// HUNGER: what the Quests tab shows. Quests grouped by giver and filtered by where the player is with
// them, a search over names, givers, items and places, the summary at the top, and item search for the
// stash editor. Pure functions over the quest list and the player's stash book.

import { MAPS, norm } from './data.ts'
import { catalogueItem, moneyText, realLook } from './catalogue.ts'
import { ALL_ITEM_NAMES, GIVERS, QUEST_LIST, currentQuests, have, needsOf, questById, questItems, questPlaces, questState, type Giver, type Quest, type QuestState, type StashBook } from './quests.ts'

export type QuestFilter = 'all' | 'active' | 'open' | 'soon' | 'done'

/** The state as the tab says it. */
export const STATE_WORDS: Readonly<Record<QuestState, string>> = { done: 'Done', active: 'On it', open: 'Open', soon: 'Opens next', locked: 'Locked' }

export const FILTER_WORDS: Readonly<Record<QuestFilter, string>> = { all: 'All', active: 'On it', open: 'Open', soon: 'Next up', done: 'Done' }

const STATE_RANK: Readonly<Record<QuestState, number>> = { active: 0, open: 1, soon: 2, locked: 3, done: 4 }
const TYPE_RANK = (t: string) => ['story', 'daily', 'weekly', 'monthly'].indexOf(t) + 1 || 9

export const mapName = (id: string | null) => (id ? (MAPS.find((m) => m.id === id)?.name ?? id) : null)

/** "Story 3", "Daily (repeatable)". */
export function typeWords(q: Quest): string {
  if (q.type === 'story') return q.order ? `Story ${q.order}` : 'Story'
  return `${q.type.charAt(0).toUpperCase()}${q.type.slice(1)} (repeatable)`
}

/** Everything a search can hit for one quest: name, giver, line, step text, places and maps, items. */
function questText(q: Quest): string {
  return norm(
    [
      q.name,
      q.giver,
      q.line,
      ...q.steps.map((s) => s.text),
      ...questPlaces(q).flatMap((p) => [p.place ?? '', mapName(p.map) ?? '']),
      ...questItems(q).map(([i]) => i),
    ].join(' '),
  )
}
const TEXT = new Map<string, string>()
const textOf = (q: Quest) => {
  let t = TEXT.get(q.id)
  if (t === undefined) {
    t = questText(q)
    TEXT.set(q.id, t)
  }
  return t
}

/** Every word searched for appears (a word may be the start of a longer one: "watch" finds "watchtowers"). */
export function questMatches(q: Quest, search: string): boolean {
  const words = norm(search).trim().split(' ').filter(Boolean)
  if (!words.length) return true
  const t = textOf(q)
  return words.every((w) => t.includes(` ${w}`))
}

const inFilter = (s: QuestState, f: QuestFilter) => f === 'all' || s === f

export interface QuestRow {
  readonly quest: Quest
  readonly state: QuestState
}

export interface QuestGroup {
  readonly giver: Giver
  readonly rows: readonly QuestRow[]
}

/** The quests to show, by giver (in the givers' order); within one: on it, open, next, locked, done; story before repeatables. */
export function questGroups(book: StashBook, filter: QuestFilter, search = '', giver: string | null = null): QuestGroup[] {
  const out: QuestGroup[] = []
  for (const g of GIVERS) {
    if (giver && g.name !== giver) continue
    const rows = QUEST_LIST.filter((q) => q.giver === g.name)
      .map((quest) => ({ quest, state: questState(quest, book) }))
      .filter((r) => inFilter(r.state, filter) && questMatches(r.quest, search))
      .sort((a, b) => STATE_RANK[a.state] - STATE_RANK[b.state] || TYPE_RANK(a.quest.type) - TYPE_RANK(b.quest.type) || (a.quest.order ?? 99) - (b.quest.order ?? 99) || a.quest.name.localeCompare(b.quest.name))
    if (rows.length) out.push({ giver: g, rows })
  }
  return out
}

/** How many quests each filter would show (for the filter's labels). */
export function filterCounts(book: StashBook): Record<QuestFilter, number> {
  const c: Record<QuestFilter, number> = { all: QUEST_LIST.length, active: 0, open: 0, soon: 0, done: 0 }
  for (const q of QUEST_LIST) {
    const s = questState(q, book)
    if (s !== 'locked') c[s]++
  }
  return c
}

/** The quests a quest needs that are not done yet. */
export function missingRequires(q: Quest, book: StashBook): Quest[] {
  return q.requires.filter((r) => !book.done.includes(r)).map((r) => questById(r)).filter((x): x is Quest => !!x)
}

export interface QuestSummary {
  /** Quests the player is on. */
  readonly active: number
  /** Whether the short items are for those (else for the open story quests). */
  readonly forActive: boolean
  /** Items still short, how many in all, and the first few ("7 Flour"). */
  readonly shortItems: number
  readonly shortCount: number
  readonly shortTop: readonly string[]
  /** Items in this raid's haul. */
  readonly haul: number
  readonly done: number
  readonly total: number
}

export function questSummary(book: StashBook): QuestSummary {
  const active = QUEST_LIST.filter((q) => book.active.includes(q.id) && !book.done.includes(q.id)).length
  const short = needsOf(currentQuests(book), book).filter((n) => n.short > 0)
  return {
    active,
    forActive: active > 0,
    shortItems: short.length,
    shortCount: short.reduce((s, n) => s + n.short, 0),
    shortTop: short.slice(0, 3).map((n) => `${n.short} ${n.item}`),
    haul: Object.values(book.haul).reduce((s, n) => s + n, 0),
    done: QUEST_LIST.filter((q) => book.done.includes(q.id)).length,
    total: QUEST_LIST.length,
  }
}

/** One item a quest needs: how many, how many you have (stash and haul), and whether that is enough. */
export interface ItemNeed {
  readonly item: string
  readonly need: number
  readonly stash: number
  readonly haul: number
  readonly enough: boolean
}

export function itemNeeds(q: Quest, book: StashBook): ItemNeed[] {
  return questItems(q).map(([item, need]) => {
    const stash = have(book, item)
    const haul = book.haul[item] ?? 0
    return { item, need, stash, haul, enough: stash + haul >= need }
  })
}

/** What an item looks like and is worth (catalogue), for telling items apart by sight. */
export function itemFacts(item: string): { look: string | null; worth: string | null } {
  const c = catalogueItem(item)
  if (!c) return { look: null, worth: null }
  return { look: realLook(c), worth: c.value !== null && c.value > 0 ? moneyText(c.value) : c.valueText }
}

/** Item names for the stash editor's search: every word present, whole-name and start-of-name matches first. */
export function itemSearch(text: string, limit = 8, names: readonly string[] = ALL_ITEM_NAMES): string[] {
  const q = norm(text).trim()
  if (!q) return []
  const words = q.split(' ')
  const scored: { name: string; score: number }[] = []
  for (const name of names) {
    const n = norm(name)
    if (!words.every((w) => n.includes(` ${w}`))) continue
    const bare = n.trim()
    const score = bare === q ? 0 : bare.startsWith(q) ? 1 : n.includes(` ${q}`) ? 2 : 3
    scored.push({ name, score })
  }
  return scored
    .sort((a, b) => a.score - b.score || a.name.length - b.name.length || a.name.localeCompare(b.name))
    .slice(0, limit)
    .map((s) => s.name)
}
