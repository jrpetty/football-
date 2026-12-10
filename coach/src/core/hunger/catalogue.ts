// HUNGER item catalogue: every item the fan wikis list (898, from the game's data per Hunger Codex),
// with what it looks like (in our own words, where the description says), its value, where it comes
// from and what it is for. Sources and their terms are in catalogue.json and the pack README.

import catalogueData from '../../profiles/hunger/catalogue.json' with { type: 'json' }
import { findNamed, norm } from './data.ts'

export interface CatalogueItem {
  readonly id: string
  readonly name: string
  readonly category: string
  readonly rarity: string | null
  /** Value in copper, and as the game writes it ("1 silver 51 copper"). */
  readonly value: number | null
  readonly valueText: string | null
  readonly stack: number | null
  readonly look: string | null
  /** "Crafted: Gunsmith 50; Containers: Ranged Weapon Chest 30%, …; Dropped by: Dreg 7.7%; Sold by: Piro". */
  readonly where: string | null
  /** "quest: Making Dough (Eloise, Story, x10)", "recipe: Apple Pie (Cook 150, x4)", "effect: restores 100 health". */
  readonly uses: readonly string[]
}

const c = catalogueData as unknown as { items: CatalogueItem[]; unknown: string[]; sources: { title: string; url: string }[] }

export const CATALOGUE: readonly CatalogueItem[] = c.items
export const CATALOGUE_UNKNOWN: readonly string[] = c.unknown
export const CATALOGUE_SOURCES = c.sources
const byName = new Map(CATALOGUE.map((i) => [norm(i.name), i]))

/** Our reference's names where the game data spells an item another way. */
const ALIASES: Readonly<Record<string, string>> = { 'the scarlet return': 'Scarlet Return' }

export function catalogueItem(name: string): CatalogueItem | null {
  const n = norm(name)
  return byName.get(n) ?? (ALIASES[n.trim()] ? (byName.get(norm(ALIASES[n.trim()])) ?? null) : null)
}

/** The item named in the text (the longest name that appears). */
export const catalogueNamed = (text: string): CatalogueItem | null => findNamed(text, CATALOGUE, (i) => i.name, 3)

/** Not worn icons or shared generic art: a look that describes the object. */
export const realLook = (i: CatalogueItem): string | null => (i.look && !/^(same|generic)\b/i.test(i.look) ? i.look : null)

const PART = /^(Crafted|Containers?|Dropped by|Sold by|Quest reward|Gathered|Loose|Found)\s*:\s*/i

/** The catalogue's "where" split into labelled parts. */
export function whereParts(i: CatalogueItem): [string, string][] {
  return (i.where ?? '')
    .split(/;\s*/)
    .map((p) => p.trim())
    .filter(Boolean)
    .map((p) => {
      const m = p.match(PART)
      return m ? ([m[1].replace(/s$/, ''), p.slice(m[0].length)] as [string, string]) : (['Found', p] as [string, string])
    })
}

export const usesOf = (i: CatalogueItem, kind: 'quest' | 'recipe' | 'effect') => i.uses.filter((u) => u.toLowerCase().startsWith(`${kind}:`)).map((u) => u.slice(kind.length + 1).trim())

/** One spoken line: what it is, what it looks like, where from, worth. */
export function catalogueLine(i: CatalogueItem): string {
  const look = realLook(i)
  const where = whereParts(i)
    .slice(0, 2)
    .map(([k, v]) => `${k.toLowerCase()} ${v.split(',').slice(0, 2).join(',')}`)
    .join('; ')
  const quests = usesOf(i, 'quest')
  const effect = usesOf(i, 'effect')[0]
  return [
    `${i.name}${i.rarity ? ` (${i.rarity.toLowerCase()} ${i.category})` : ` (${i.category})`}.`,
    effect ? `${effect.charAt(0).toUpperCase()}${effect.slice(1)}.` : null,
    look ? `Looks like: ${look.replace(/\.$/, '')}.` : null,
    where ? `From: ${where}.` : null,
    quests.length ? `Quests: ${quests.slice(0, 2).join('; ')}.` : null,
    i.valueText ? `Worth ${i.valueText}.` : null,
  ]
    .filter(Boolean)
    .join(' ')
}

/** Copper as the game writes money ("1 gold 2 silver 5 copper"); 100 copper to a silver, 100 silver to a gold. */
export function moneyText(copper: number): string {
  const g = Math.floor(copper / 10_000)
  const s = Math.floor((copper % 10_000) / 100)
  const cu = copper % 100
  return [g ? `${g} gold` : '', s ? `${s} silver` : '', cu || (!g && !s) ? `${cu} copper` : ''].filter(Boolean).join(' ')
}

// --- What containers hold ---------------------------------------------------------------------------

export interface ContainerInfo {
  /** Rough worth of one container in copper: each item's chance there times its value (each item lists its top containers only). */
  readonly ev: number
  /** Items it gives, best chance first. */
  readonly items: readonly (readonly [string, number])[]
}

let containers: Map<string, ContainerInfo> | null = null

/** Containers by name (normalised), from the catalogue's "Containers: Flour Sack 48%, …" lists. */
export function containerIndex(): ReadonlyMap<string, ContainerInfo> {
  if (containers) return containers
  const acc = new Map<string, { ev: number; items: [string, number][] }>()
  for (const it of CATALOGUE) {
    const list = it.where?.match(/containers?:\s*([^;]+)/i)?.[1]
    if (!list) continue
    for (const part of list.split(',')) {
      const m = part.trim().match(/^(.+?)\s+([\d.]+)%/)
      if (!m) continue
      const key = norm(m[1])
      const pct = Number(m[2])
      const e = acc.get(key) ?? { ev: 0, items: [] }
      e.ev += (pct / 100) * (it.value ?? 0)
      e.items.push([it.name, pct])
      acc.set(key, e)
    }
  }
  containers = new Map([...acc].map(([k, v]) => [k, { ev: Math.round(v.ev), items: v.items.sort((a, b) => b[1] - a[1]) }]))
  return containers
}

/** What a container holds (null when the catalogue does not list it). */
/** What a container holds; the atlas's sized names ("Medical Chest Medium") fall back to the plain one. */
export const containerInfo = (name: string): ContainerInfo | null => containerIndex().get(norm(name)) ?? containerIndex().get(norm(name.replace(/\s+(medium|small|large)$/i, ''))) ?? null
