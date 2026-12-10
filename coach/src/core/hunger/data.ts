// HUNGER's built-in reference: maps and their places and extracts, the
// Chateau and its traders, enemies, weapons, armour, items, recipes, rules,
// tips and words players use. Researched from the Steam page, the studio's
// Missives, fan guides and wikis (src/profiles/hunger/*.json, each fact with
// its sources); names and numbers can change as Early Access updates land.

import worldData from '../../profiles/hunger/world.json' with { type: 'json' }
import arsenalData from '../../profiles/hunger/arsenal.json' with { type: 'json' }
import itemsData from '../../profiles/hunger/items.json' with { type: 'json' }
import rulesData from '../../profiles/hunger/rules.json' with { type: 'json' }
import { rangeOf, type WeaponRange } from '../range.ts'

export interface Source {
  readonly title: string
  readonly url: string
  readonly kind: string
  readonly date: string | null
  readonly confidence: string
}

export interface Poi {
  readonly name: string
  readonly kind: string
  readonly notes: string
}

export interface Extract {
  readonly name: string
  readonly how: string
  readonly conditions: string | null
}

export interface HungerMap {
  readonly id: string
  readonly name: string
  readonly summary: string
  readonly unlock: string | null
  readonly raidMinutes: number | null
  readonly players: string | null
  readonly modes: readonly string[]
  readonly pois: readonly Poi[]
  readonly extracts: readonly Extract[]
  readonly notes: string
}

export interface Trader {
  readonly name: string
  readonly role: string
  readonly sells: readonly string[]
  readonly notes: string
}

export interface Enemy {
  readonly name: string
  readonly kind: string
  readonly behaviour: string
  readonly weakness: string | null
  readonly where: string | null
}

export interface Weapon {
  readonly id: string
  readonly name: string
  readonly class: string
  readonly ammo: string | null
  readonly reload: string | null
  readonly range: string | null
  readonly damage: string | null
  readonly strengths: readonly string[]
  readonly weaknesses: readonly string[]
  readonly where: string | null
  readonly rarity: string | null
  readonly sources: readonly number[]
}

export interface Armour {
  readonly name: string
  readonly slot: string
  readonly protection: string | null
  readonly notes: string
}

export interface Item {
  readonly id: string
  readonly name: string
  readonly kind: string
  readonly use: string
  readonly where: string | null
  readonly value: string | null
}

export interface Recipe {
  readonly output: string
  readonly inputs: readonly (readonly [string, number | null])[]
  readonly station: string | null
  readonly notes: string | null
}

export interface Mechanic {
  readonly topic: string
  readonly text: string
}

export interface Term {
  readonly term: string
  readonly meaning: string
}

const w = worldData as unknown as {
  version: string
  maps: HungerMap[]
  extraction: string[]
  hub: { name: string; services: string[]; notes: string } | null
  traders: Trader[]
  quests: string[]
  enemies: Enemy[]
  events: string[]
  mapImages: string
  unknown: string[]
  sources: Source[]
}
const a = arsenalData as unknown as { version: string; weapons: Weapon[]; ammo: { name: string; for: string[]; notes: string }[]; armour: Armour[]; combat: string[]; sources: Source[] }
const i = itemsData as unknown as {
  items: Item[]
  inventory: string[]
  crafting: { stations: { name: string; notes: string }[]; recipes: Recipe[] }
  economy: string[]
  progression: string[]
  rarity: string[]
  unknown: string[]
  sources: Source[]
}
const r = rulesData as unknown as {
  version: string
  policy: { antiCheat: string | null; summary: string; modes: string[] }
  mechanics: Mechanic[]
  controls: string[]
  tips: { text: string }[]
  glossary: Term[]
  roadmap: string[]
  unknown: string[]
  sources: Source[]
}

/** Inline source marks from the research ("[src: 3, 18]", "[0, 40]") are for the files, not for answers. */
export const clean = (s: string) =>
  s
    .replace(/\s*\[(?:src:\s*)?\d+(?:\s*,\s*\d+)*\]/g, '')
    .replace(/\s+([.,;])/g, '$1')
    .trim()

export const VERSION = w.version
export const MAPS: readonly HungerMap[] = w.maps
export const EXTRACTION: readonly string[] = w.extraction.map(clean)
export const HUB = w.hub
export const TRADERS: readonly Trader[] = w.traders
export const QUESTS: readonly string[] = w.quests.map(clean)
export const ENEMIES: readonly Enemy[] = w.enemies
export const EVENTS: readonly string[] = w.events.map(clean)
export const WEAPONS: readonly Weapon[] = a.weapons
export const AMMO = a.ammo
export const ARMOUR: readonly Armour[] = a.armour
export const COMBAT: readonly string[] = a.combat.map(clean)
export const ITEMS: readonly Item[] = i.items
export const INVENTORY: readonly string[] = i.inventory.map(clean)
export const STATIONS = i.crafting.stations
export const RECIPES: readonly Recipe[] = i.crafting.recipes
export const ECONOMY: readonly string[] = i.economy.map(clean)
export const PROGRESSION: readonly string[] = i.progression.map(clean)
export const RARITY: readonly string[] = i.rarity.map(clean)
export const MECHANICS: readonly Mechanic[] = r.mechanics.map((m) => ({ ...m, text: clean(m.text) }))
export const CONTROLS: readonly string[] = r.controls.map(clean)
export const TIPS: readonly string[] = r.tips.map((t) => clean(t.text))
export const GLOSSARY: readonly Term[] = r.glossary.map((g) => ({ ...g, meaning: clean(g.meaning) }))
export const ROADMAP: readonly string[] = r.roadmap.map(clean)
export const POLICY = r.policy
export const UNKNOWN: readonly string[] = [...w.unknown, ...i.unknown, ...r.unknown].map(clean)
export const SOURCES = { world: w.sources, arsenal: a.sources, items: i.sources, rules: r.sources }

/** Every source title and link, for the card footers and the docs. */
export function allSources(): Source[] {
  const seen = new Set<string>()
  return [...w.sources, ...a.sources, ...i.sources, ...r.sources].filter((s) => (seen.has(s.url) ? false : (seen.add(s.url), true)))
}

// --- Finding things by name ------------------------------------------------------------------------

export const norm = (s: string) => ` ${s.toLowerCase().replace(/[’']/g, '').replace(/[^a-z0-9]+/g, ' ').trim()} `

/** The named thing in the text: the longest name (or its words, all present) that appears. */
export function findNamed<T>(text: string, list: readonly T[], name: (t: T) => string, minLen = 3): T | null {
  const q = norm(text)
  let best: { t: T; len: number } | null = null
  for (const t of list) {
    const n = norm(name(t).replace(/\(.*?\)/g, ''))
    const bare = n.trim()
    if (bare.length < minLen) continue
    const hit = q.includes(n) || q.includes(` ${bare}s `)
    if (hit && (!best || bare.length > best.len)) best = { t, len: bare.length }
  }
  return best?.t ?? null
}

/** All named things in the text, in the order they appear. */
export function findAllNamed<T>(text: string, list: readonly T[], name: (t: T) => string): T[] {
  const q = norm(text)
  return list
    .map((t) => ({ t, at: q.indexOf(norm(name(t).replace(/\(.*?\)/g, ''))) }))
    .filter((x) => x.at >= 0 && norm(name(x.t)).trim().length >= 3)
    .sort((x, y) => x.at - y.at)
    .map((x) => x.t)
}

export const mapNamed = (text: string) => findNamed(text, MAPS, (m) => m.name)

/** A place on a map named in the text, with its map. */
export function poiNamed(text: string): { map: HungerMap; poi: Poi } | null {
  const all = MAPS.flatMap((map) => map.pois.map((poi) => ({ map, poi })))
  return findNamed(text, all, (x) => x.poi.name, 4)
}

export function extractNamed(text: string): { map: HungerMap; extract: Extract } | null {
  const all = MAPS.flatMap((map) => map.extracts.map((extract) => ({ map, extract })))
  return findNamed(text, all, (x) => x.extract.name, 5)
}

/** Guns with their full-damage range (community measurements), for the range finder. */
export const WEAPON_RANGES: readonly WeaponRange[] = WEAPONS.filter((w) => ['rifle', 'pistol', 'blunderbuss'].includes(w.class) || /belier/i.test(w.name)).map((w) => rangeOf(w.name, w.class, w.range, w.damage))
