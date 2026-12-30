// HUNGER: what comes next around a raid, for the Main screen's "Next up". Before a raid: which map has the quests
// you are on, what to take in (items a quest has you leave on the map), what is still to find. During one: how the
// time stands, what to look out for, what you carry and about what it is worth. After one: what it brought out or
// lost, quests that now have what they need, what is spare. From the player's own records and the researched quest
// list and catalogue (fan figures, so values are "about"); nothing is read from the game.

import { catalogueItem, moneyText } from './catalogue.ts'
import { MAPS } from './data.ts'
import { have, myQuests, needsOf, questPlaces, stashPlan, type Need, type Quest, type StashBook } from './quests.ts'
import { minutesLeft, RAID_WARN_AT, type RaidClock } from './raid.ts'

export type RaidPhase = 'before' | 'during' | 'after'

/** For this long after a raid is logged, the Main screen talks about that raid. */
export const AFTER_MINUTES = 30

/** During: a raid clock is set (until it is cleared after time is up). After: a raid logged a little while ago. */
export function raidPhase(clock: RaidClock | null, lastEnded: number | null, now: number): RaidPhase {
  if (clock) return 'during'
  if (lastEnded !== null && now >= lastEnded && now - lastEnded < AFTER_MINUTES * 60_000) return 'after'
  return 'before'
}

// --- Where your quests are ------------------------------------------------------------------------------------

export interface MapQuests {
  readonly map: string
  readonly name: string
  readonly quests: readonly string[]
}

/**
 * The quests you are on, by map (in the maps' order), the map with the most of them (null with none on a map), and
 * the ones you can do on any map (no place given: collect anywhere, or done in the Chateau).
 */
export function questsByMap(quests: readonly Quest[]): { maps: MapQuests[]; best: string | null; anywhere: string[] } {
  const maps = MAPS.map((m) => ({ map: m.id, name: m.name, quests: quests.filter((q) => questPlaces(q).some((p) => p.map === m.id)).map((q) => q.name) }))
  const top = Math.max(0, ...maps.map((m) => m.quests.length))
  return { maps, best: top ? (maps.find((m) => m.quests.length === top)?.map ?? null) : null, anywhere: quests.filter((q) => !questPlaces(q).length).map((q) => q.name) }
}

// --- What to take in, what to find -----------------------------------------------------------------------------

export interface Carry {
  readonly item: string
  readonly need: number
  /** In the stash and this raid's haul. */
  readonly have: number
  readonly quests: readonly string[]
}

/** Items a quest has you leave on a map ("leave Grey Ham in the hollow stump"): take them in. One map, or every map. */
export function takeIn(quests: readonly Quest[], book: StashBook, map: string | null = null): Carry[] {
  const m = new Map<string, { need: number; quests: Set<string> }>()
  for (const q of quests)
    for (const s of q.steps) {
      if (s.kind !== 'deliver' || !s.map || (map && s.map !== map)) continue
      for (const [item, n] of s.items) {
        const e = m.get(item) ?? { need: 0, quests: new Set<string>() }
        e.need += n
        e.quests.add(q.name)
        m.set(item, e)
      }
    }
  return [...m].map(([item, e]) => ({ item, need: e.need, have: have(book, item) + (book.haul[item] ?? 0), quests: [...e.quests] }))
}

/** What the quests you are on are still short of, against the stash and this raid's haul (most short first). */
export function stillShort(book: StashBook): Need[] {
  return needsOf(myQuests(book), book).filter((n) => n.short > 0)
}

/** Quests you are on that need items and now have all of them (in the stash or this raid's haul). */
export function questsReady(book: StashBook): Quest[] {
  return myQuests(book).filter((q) => {
    const needs = needsOf([q], book)
    return needs.length > 0 && needs.every((n) => n.short === 0)
  })
}

// --- What things are worth --------------------------------------------------------------------------------------

export interface Worth {
  /** Total in copper, of the items with a catalogue value. */
  readonly copper: number
  /** How many items (counting each one) had a value, and how many did not. */
  readonly priced: number
  readonly unpriced: number
}

export function worthOf(items: Readonly<Record<string, number>>): Worth {
  let copper = 0
  let priced = 0
  let unpriced = 0
  for (const [item, n] of Object.entries(items)) {
    if (n <= 0) continue
    const v = catalogueItem(item)?.value
    if (typeof v === 'number' && v > 0) {
      copper += v * n
      priced += n
    } else unpriced += n
  }
  return { copper, priced, unpriced }
}

/** "about 1 gold 20 silver" (with "and 2 items with no value listed"); '' when nothing has a value. */
export function worthText(w: Worth): string {
  if (!w.priced) return ''
  return `about ${moneyText(w.copper)}${w.unpriced ? ` (and ${w.unpriced} item${w.unpriced === 1 ? '' : 's'} with no value listed)` : ''}`
}

export const countOf = (items: Readonly<Record<string, number>>) => Object.values(items).reduce((s, n) => s + Math.max(0, n), 0)

/** What the stash has spare (no quest still to do needs it, not kit or crafting): how many, and about what it is worth. */
export function spare(book: StashBook): { items: number; worth: Worth } {
  const list = stashPlan(book).spare
  return { items: list.reduce((s, x) => s + x.spare, 0), worth: worthOf(Object.fromEntries(list.map((x) => [x.item, x.spare]))) }
}

// --- The time ----------------------------------------------------------------------------------------------------

export type TimeLevel = 'ok' | 'head' | 'go' | 'up'

/** How the raid time stands, from the player's own raid timer: plenty, start heading out, go now, or up. */
export function timeAdvice(clock: RaidClock, now: number): { level: TimeLevel; text: string } {
  const left = minutesLeft(clock, now)
  const m = Math.ceil(left)
  const head = RAID_WARN_AT[0] ?? 10
  if (left <= 0) return { level: 'up', text: 'Time is up. Press Got out or Died when you know.' }
  if (left <= 5) return { level: 'go', text: `${m} min left: stop looting and go to a balloon now.` }
  if (left <= head) return { level: 'head', text: `${m} min left: start heading for a balloon.` }
  return { level: 'ok', text: `${m} min left: time for your quests.` }
}

// --- Picking things up -------------------------------------------------------------------------------------------

/** After counting one in or out: how many you have, and what your quests still want of it. */
export function countLine(item: string, book: StashBook, inRaid: boolean): string {
  const stash = have(book, item)
  const haul = book.haul[item] ?? 0
  const holding = inRaid ? `${haul} on you${stash ? `, ${stash} in your stash` : ''}` : `${stash} in your stash${haul ? `, ${haul} on you` : ''}`
  const need = needsOf(myQuests(book), book).find((n) => n.item === item)
  if (!need) return `${item}: ${holding}.`
  return `${item}: ${holding}. ${need.short ? `${need.short} more for ${need.quests.join(', ')}.` : `Enough for ${need.quests.join(', ')}.`}`
}
