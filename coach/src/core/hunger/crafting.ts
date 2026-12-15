// HUNGER: crafting and trading from your stash. The recipes come from the item catalogue (each ingredient lists
// what it goes into: "recipe: Apple Pie (Cook 150, x4)"), with the researched recipe list for any the catalogue
// does not have. From your stash: what you can make now (and how many), what you are one ingredient short of, where
// that ingredient comes from (a trader who sells it, or where it is found), and which spare items to sell to cover
// it. Quests first: a recipe whose result a quest still needs comes before the rest. Values are the catalogue's
// (fan figures from the game data), so money is "about"; traders' buying prices are not listed.

import { CATALOGUE, catalogueItem, moneyText } from './catalogue.ts'
import { RECIPES } from './data.ts'
import { stashPlan, type StashBook } from './quests.ts'

export interface Recipe {
  readonly output: string
  /** The profession and the level it needs ("Cook", 150); null when the source does not say. */
  readonly profession: string | null
  readonly level: number | null
  readonly inputs: readonly { readonly item: string; readonly n: number }[]
}

const RECIPE_USE = /^recipe: (.+) \(([A-Za-z]+) (\d+), x(\d+)\)$/

let built: Recipe[] | null = null

/** Every recipe known: from the catalogue's ingredient lists, then the researched list for outputs not covered. */
export function recipes(): readonly Recipe[] {
  if (built) return built
  const byOut = new Map<string, { profession: string | null; level: number | null; inputs: Map<string, number> }>()
  for (const item of CATALOGUE) {
    for (const u of item.uses) {
      const m = RECIPE_USE.exec(u)
      if (!m) continue
      const [, output, profession, level, n] = m
      const r = byOut.get(output) ?? { profession, level: Number(level), inputs: new Map<string, number>() }
      r.inputs.set(item.name, Number(n))
      byOut.set(output, r)
    }
  }
  for (const r of RECIPES) {
    if (byOut.has(r.output) || !r.inputs.length || r.inputs.some(([, n]) => !n)) continue
    const st = /^([A-Za-z]+),?\s*level\s*(\d+)/i.exec(r.station ?? '')
    byOut.set(r.output, { profession: st?.[1] ?? null, level: st ? Number(st[2]) : null, inputs: new Map(r.inputs.map(([i, n]) => [i, n ?? 1])) })
  }
  built = [...byOut].map(([output, r]) => ({ output, profession: r.profession, level: r.level, inputs: [...r.inputs].map(([item, n]) => ({ item, n })).sort((a, b) => a.item.localeCompare(b.item)) }))
  built.sort((a, b) => a.output.localeCompare(b.output))
  return built
}

export const recipeFor = (output: string): Recipe | null => recipes().find((r) => r.output.toLowerCase() === output.trim().toLowerCase()) ?? null

/** Where an item comes from, short: who sells it, else where it is found. */
export function whereFrom(item: string): { sold: readonly string[]; found: string | null } {
  const w = catalogueItem(item)?.where ?? ''
  const part = (label: string) => w.split(';').map((s) => s.trim()).find((s) => s.startsWith(`${label}:`))?.slice(label.length + 1).trim() ?? null
  const sold = (part('Sold by') ?? '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)
  const containers = part('Containers')
  const dropped = part('Dropped by')
  const found = containers ? `in ${containers.split(',').slice(0, 2).map((s) => s.trim()).join(', ')}` : dropped ? `dropped by ${dropped.split(',').slice(0, 2).map((s) => s.trim()).join(', ')}` : null
  return { sold, found }
}

const value = (item: string): number => catalogueItem(item)?.value ?? 0

export interface CanMake {
  readonly recipe: Recipe
  /** How many times you can make it from what you have. */
  readonly times: number
  /** Quests that still need what it makes. */
  readonly forQuests: readonly string[]
  readonly worth: number
}

export interface Short {
  readonly recipe: Recipe
  /** The one ingredient you lack, how many more, and where it comes from. */
  readonly missing: { readonly item: string; readonly need: number; readonly have: number; readonly sold: readonly string[]; readonly found: string | null; readonly cost: number }
  readonly forQuests: readonly string[]
  readonly worth: number
}

export interface SellPick {
  readonly item: string
  readonly n: number
  readonly worth: number
}

export interface CraftPlan {
  readonly now: readonly CanMake[]
  readonly short: readonly Short[]
  /** Spare items worth the most (no quest, kit or recipe needs them), to sell. */
  readonly sell: readonly SellPick[]
  readonly sellWorth: number
}

/** What quests still need, item by item (for putting their recipes first). */
function questWants(b: StashBook): Map<string, string[]> {
  const p = stashPlan(b)
  const out = new Map<string, string[]>()
  for (const n of [...p.now, ...p.soon]) out.set(n.item, [...new Set([...(out.get(n.item) ?? []), ...n.quests])])
  return out
}

/** From the stash: what you can make, what you are one ingredient short of, and the spare to sell. */
export function craftPlan(b: StashBook, opts: { readonly limit?: number } = {}): CraftPlan {
  const limit = opts.limit ?? 12
  const have = (item: string) => b.stash[item] ?? 0
  const wants = questWants(b)
  const now: CanMake[] = []
  const short: Short[] = []
  for (const r of recipes()) {
    const counts = r.inputs.map((i) => ({ ...i, have: have(i.item) }))
    const times = Math.min(...counts.map((c) => Math.floor(c.have / c.n)))
    const forQuests = wants.get(r.output) ?? []
    const worth = value(r.output)
    if (times >= 1) {
      now.push({ recipe: r, times, forQuests, worth })
      continue
    }
    const missing = counts.filter((c) => c.have < c.n)
    // One ingredient short with all the others in hand (a one-ingredient recipe: only when you have some of it).
    if (missing.length !== 1) continue
    const m = missing[0]
    if (r.inputs.length === 1 && m.have === 0) continue
    const from = whereFrom(m.item)
    short.push({ recipe: r, missing: { item: m.item, need: m.n, have: m.have, sold: from.sold, found: from.found, cost: value(m.item) * (m.n - m.have) }, forQuests, worth })
  }
  const rank = (x: { forQuests: readonly string[]; worth: number; recipe: Recipe }) => (x.forQuests.length ? 1e9 : 0) + x.worth
  now.sort((a, b) => rank(b) - rank(a) || a.recipe.output.localeCompare(b.recipe.output))
  short.sort((a, b) => rank(b) - rank(a) || a.missing.cost - b.missing.cost)
  // Spare only when no recipe you can make (or are one short of) uses it.
  const used = new Set([...now, ...short].flatMap((x) => x.recipe.inputs.map((i) => i.item)))
  const sell = stashPlan(b)
    .spare.filter((s) => !used.has(s.item))
    .map((s) => ({ item: s.item, n: s.spare, worth: value(s.item) * s.spare }))
    .filter((s) => s.worth > 0)
    .sort((a, b) => b.worth - a.worth)
  return { now: now.slice(0, limit), short: short.slice(0, limit), sell: sell.slice(0, limit), sellWorth: sell.reduce((t, s) => t + s.worth, 0) }
}

/** The spare to sell to cover a cost: the fewest, most valuable first. Null when the spare does not cover it. */
export function sellToCover(plan: CraftPlan, cost: number): SellPick[] | null {
  if (cost <= 0) return []
  const out: SellPick[] = []
  let got = 0
  for (const s of plan.sell) {
    if (got >= cost) break
    const each = s.worth / s.n
    const n = Math.min(s.n, Math.ceil((cost - got) / each))
    out.push({ item: s.item, n, worth: each * n })
    got += each * n
  }
  return got >= cost ? out : null
}

/** "Apple Pie: 4 Apple, 1 Flour (Cook 150)". */
export const recipeLine = (r: Recipe): string => `${r.output}: ${r.inputs.map((i) => `${i.n} ${i.item}`).join(', ')}${r.profession ? ` (${r.profession}${r.level ? ` ${r.level}` : ''})` : ''}`

/** A short answer for the Companion: what you can make now and the closest you are to more. */
export function craftAnswer(b: StashBook): string {
  const p = craftPlan(b, { limit: 5 })
  if (!Object.keys(b.stash).length) return 'Your stash is empty here: count it first (Quests & stash, or Scan my stash), then I can say what you can make.'
  const now = p.now.length
    ? `You can make ${p.now.map((c) => `${c.recipe.output}${c.times > 1 ? ` (×${c.times})` : ''}${c.forQuests.length ? ` for ${c.forQuests[0]}` : ''}`).join(', ')}.`
    : 'Nothing can be made from your stash as counted.'
  const s = p.short[0]
  const next = s
    ? ` Closest to more: ${s.recipe.output}, short of ${s.missing.need - s.missing.have} ${s.missing.item}${s.missing.sold.length ? ` (sold by ${s.missing.sold.slice(0, 2).join(', ')})` : s.missing.found ? ` (found ${s.missing.found})` : ''}.`
    : ''
  const sell = p.sell.length ? ` Spare to sell: ${p.sell.slice(0, 3).map((x) => `${x.n} ${x.item}`).join(', ')}, about ${moneyText(p.sellWorth)} in all.` : ''
  return `${now}${next}${sell} Levels are what each recipe needs; values are about.`
}
