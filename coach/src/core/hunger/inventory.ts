// HUNGER: items read off the player's own screen (the Chateau stash, the backpack, a picked-up notice) and what
// to do with each one you own: need it next (a quest you are on or one open now), save it (a quest that opens
// soon or later, crafting, your kit), or you don't need it (no quest still to do wants it: sell or drop it).
// From the researched quest list and the catalogue; counts are the player's own records.

import { catalogueItem, moneyText } from './catalogue.ts'
import { itemNamed, setCount, stashPlan, type StashBook } from './quests.ts'

export interface SeenItem {
  readonly item: string
  readonly count: number
}

/** "Flour x4; Grey Ham x2" (also ×4, 4x, (4), x 4): items the game names, stacks of one item added up. */
export function parseItemList(text: string): { items: SeenItem[]; unknown: string[] } {
  const totals = new Map<string, number>()
  const unknown: string[] = []
  for (const raw of text.split(/[;\n]|,(?!\d)/)) {
    const part = raw.trim()
    if (!part) continue
    // "Flour x4", "Flour ×4", "Flour (4)"; or "4x Flour", "4 Flour"; else one.
    const after = part.match(/^(.*?)\s*(?:[x×]\s*(\d{1,5})|\((\d{1,5})\))$/i)
    const before = after ? null : part.match(/^(\d{1,5})\s*[x×]?\s+(.+)$/i)
    const name = after ? after[1] : before ? before[2] : part
    const n = after ? Number(after[2] ?? after[3]) : before ? Number(before[1]) : 1
    const item = name.trim() ? itemNamed(name.trim()) : null
    if (!item) {
      if (name.trim()) unknown.push(name.trim().slice(0, 40))
      continue
    }
    totals.set(item, (totals.get(item) ?? 0) + Math.max(1, Math.min(100_000, n)))
  }
  return { items: [...totals].map(([item, count]) => ({ item, count })), unknown: [...new Set(unknown)].slice(0, 20) }
}

/** The stash as read: each item seen gets the count seen (items not on screen are left as they were). */
export function stashFromSeen(b: StashBook, items: readonly SeenItem[]): StashBook {
  return items.reduce((book, s) => setCount(book, s.item, s.count), b)
}

export type Verdict = 'next' | 'save' | 'spare'

export interface ItemVerdict {
  readonly item: string
  readonly have: number
  readonly verdict: Verdict
  /** How many to keep (the rest are spare). */
  readonly keep: number
  readonly spare: number
  readonly why: string
  /** About what the spare ones are worth, in copper (0 when no value is listed). */
  readonly spareCopper: number
}

/** What to do with every item in the stash: need next, save for later, or don't need (with how many spare). */
export function verdicts(b: StashBook): ItemVerdict[] {
  const plan = stashPlan(b)
  const nowItems = new Set(plan.now.map((n) => n.item))
  const out: ItemVerdict[] = []
  const priceOf = (item: string) => {
    const v = catalogueItem(item)?.value
    return typeof v === 'number' && v > 0 ? v : 0
  }
  for (const k of plan.keep) {
    const sp = plan.spare.find((s) => s.item === k.item)?.spare ?? 0
    out.push({ item: k.item, have: k.have, verdict: nowItems.has(k.item) ? 'next' : 'save', keep: k.keep, spare: sp, why: k.why, spareCopper: sp * priceOf(k.item) })
  }
  for (const s of plan.spare) {
    if (out.some((o) => o.item === s.item)) continue
    out.push({ item: s.item, have: s.have, verdict: 'spare', keep: 0, spare: s.spare, why: s.why, spareCopper: s.spare * priceOf(s.item) })
  }
  const order: Record<Verdict, number> = { next: 0, save: 1, spare: 2 }
  return out.sort((x, y) => order[x.verdict] - order[y.verdict] || y.spareCopper - x.spareCopper || x.item.localeCompare(y.item))
}

const list = (xs: readonly ItemVerdict[], f: (v: ItemVerdict) => string, max = 6) => `${xs.slice(0, max).map(f).join(', ')}${xs.length > max ? ` and ${xs.length - max} more` : ''}`

/**
 * One line for the items given (all of the stash when none): what you need next, what to save, what you don't need
 * and about what it would sell for.
 */
export function verdictLine(b: StashBook, only: readonly string[] | null = null): string {
  const all = verdicts(b).filter((v) => !only || only.includes(v.item))
  if (!all.length) return 'Nothing in your stash yet: open your stash in the Chateau while Sightline watches, or tell me what you have.'
  const next = all.filter((v) => v.verdict === 'next')
  const save = all.filter((v) => v.verdict === 'save')
  const spare = all.filter((v) => v.spare > 0)
  const copper = spare.reduce((s, v) => s + v.spareCopper, 0)
  const parts: string[] = []
  if (next.length) parts.push(`Need next: ${list(next, (v) => `${v.keep} ${v.item} (${v.why.replace(/^for /, '')})`, 4)}.`)
  if (save.length) parts.push(`Save: ${list(save, (v) => `${v.keep} ${v.item}`)}.`)
  if (spare.length) parts.push(`You don't need: ${list(spare, (v) => `${v.spare} ${v.item}`)}${copper ? ` (about ${moneyText(copper)} to sell)` : ''}.`)
  return parts.join(' ')
}
