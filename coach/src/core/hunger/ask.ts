// HUNGER: answers for anything else in the game. Damage at a range and shots to kill (from the researched
// weapon figures and fan HP figures), enemy health, any item in the catalogue (its look, worth, where it is
// found, what it is for), what a container holds, and a last look through every name the app knows.
// Fan figures from the first weeks of Early Access: answers say "about" and name the source kind.

import type { Card } from '../dayz/companion.ts'
import { damageAt, damageRings, reachLine, type WeaponRange } from '../range.ts'
import { catalogueLine, catalogueNamed, containerIndex, containerInfo, moneyText, realLook, usesOf, whereParts, type CatalogueItem } from './catalogue.ts'
import { ENEMIES, MAPS, WEAPONS, WEAPON_RANGES, findNamed, norm, type Enemy, type Weapon } from './data.ts'
import { QUEST_LIST, questLine, type StashBook } from './quests.ts'

export interface AskAnswer {
  readonly text: string
  readonly card: Card | null
}

const clean = (q: string) =>
  q
    .toLowerCase()
    .replace(/[’]/g, "'")
    .replace(/^(?:coach|hey coach|ok coach)[,\s]+/, '')
    .replace(/[?!.]+$/, '')
    .trim()

// --- Enemies' health --------------------------------------------------------------------------------

/** An enemy's health from the fan figures in its notes ("about 900 HP"; "about double the health" of the one it is an elite of). */
export function enemyHp(e: Enemy): number | null {
  const m = e.behaviour.match(/about ([\d,]+)\s*HP/i)
  if (m) return Number(m[1].replace(/,/g, ''))
  if (/double the health/i.test(e.behaviour)) {
    const base = e.behaviour.match(/\belite (\w+)/i)?.[1] ?? e.name.replace(/^(iron|elite)\s+/i, '')
    const b = ENEMIES.find((x) => x !== e && x.name.toLowerCase() === base.toLowerCase())
    const hp = b ? enemyHp(b) : null
    return hp ? hp * 2 : null
  }
  return null
}

const foeIn = (q: string) => findNamed(q, ENEMIES, (e) => e.name.replace(/\s*\(.*\)/, ''), 4) ?? (/\bzombies?\b/.test(q) ? (ENEMIES.find((e) => e.name === 'Dreg') ?? null) : null)

/** "How much health does a Brute have?", "zombie health", "what has the most HP?" */
export function healthAnswer(question: string): AskAnswer | null {
  const q = clean(question)
  if (!/\b(health|hp|hit ?points|how tough|tankiest|toughest|how many hits can)\b/.test(q)) return null
  if (/\b(my|player'?s?|our|i have)\b/.test(q) && !foeIn(q)) return null
  const foe = /\b(zombies?|infected|enemies|monsters|creatures|all)\b/.test(q) ? null : foeIn(q)
  if (foe) {
    const hp = enemyHp(foe)
    return { text: hp ? `${foe.name}: about ${hp.toLocaleString('en-GB')} HP (fan data).${foe.weakness ? ` Weak to: ${foe.weakness.charAt(0).toLowerCase()}${foe.weakness.slice(1)}` : ''}` : `${foe.name}: no health figure published yet. ${foe.behaviour}`, card: null }
  }
  const rows = ENEMIES.map((e) => [e, enemyHp(e)] as const).filter(([, hp]) => hp !== null)
  if (!rows.length) return null
  return {
    text: `Health (fan data, Early Access): ${rows.map(([e, hp]) => `${e.name} about ${hp!.toLocaleString('en-GB')}`).join(', ')}. Headshots do about double on most guns.`,
    card: { type: 'list', title: 'Enemy health (fan data)', rows: rows.map(([e, hp]) => [e.name, `about ${hp!.toLocaleString('en-GB')} HP`]) },
  }
}

// --- Damage and shots to kill ---------------------------------------------------------------------

const metresIn = (q: string) => {
  const m = q.match(/\b(\d{1,4})\s*(?:m|metres?|meters?|yards?)\b/)
  return m ? Number(m[1]) : null
}

const gunIn = (q: string, held: string | null): { w: Weapon; r: WeaponRange | null } | null => {
  const named = findNamed(q, WEAPONS, (w) => w.name, 3)
  const w = named ?? (held ? (WEAPONS.find((x) => x.name.toLowerCase() === held.toLowerCase()) ?? null) : null)
  if (!w) return null
  return { w, r: WEAPON_RANGES.find((x) => x.name === w.name) ?? null }
}

/** Melee damage ("24 light / 30 heavy"). */
const meleeOf = (w: Weapon) => {
  const m = (w.damage ?? '').match(/(\d+)\s*light\s*\/\s*(\d+)\s*heavy/i)
  return m ? { light: Number(m[1]), heavy: Number(m[2]) } : null
}

/** "How much damage does the Brown Betty do at 100 m?", "damage at 150 m" (the gun in hand). */
export function damageAnswer(question: string, held: string | null): AskAnswer | null {
  const q = clean(question)
  if (!/\b(damage|dmg|hits? for|does .+ do|falloff|drop ?off)\b/.test(q) || /\b(kill|shots? to|hits? to|how many (?:shots|hits))\b/.test(q)) return null
  const g = gunIn(q, held)
  if (!g) return null
  const m = metresIn(q)
  const melee = meleeOf(g.w)
  if (melee) return { text: `${g.w.name}: ${melee.light} on a light attack, ${melee.heavy} on a heavy one (fan data).${g.w.range ? ` Reach: ${g.w.range.toLowerCase()}.` : ''}`, card: null }
  if (!g.r) return { text: `${g.w.name}: ${g.w.damage ?? 'no damage figure published'}.`, card: null }
  if (m !== null) return { text: reachLine(g.r, m), card: null }
  const rings = damageRings(g.r)
  return {
    text: rings.length ? `${g.w.name}: ${rings.map((r) => r.label).join('; ')}.${g.r.damage ? '' : ` ${g.w.damage ?? ''}`}` : `${g.w.name}: ${g.w.damage ?? 'no damage figure'}; ${g.w.range ?? 'no range published'}.`,
    card: rings.length ? { type: 'list', title: `${g.w.name}: damage by range`, rows: rings.map((r) => [`${r.m} m`, r.label]) } : null,
  }
}

/** "How many shots to kill a Brute with the Louisville?", "headshots for a Shambler at 100 m" (the gun in hand). */
export function shotsAnswer(question: string, held: string | null): AskAnswer | null {
  const q = clean(question)
  if (!/\b(kill|down|drop)\b/.test(q) && !/\bhow many (?:shots|hits|headshots|body ?shots)\b/.test(q)) return null
  const foe = foeIn(q)
  if (!foe) {
    // An enemy the list does not have ("a ghoul"): shots for each one it does have, with the gun named or in hand.
    const g = gunIn(q, held)
    const asked = q.match(/\b(?:kill|down|drop)\s+(?:a |an |the |one )?([a-z][a-z' -]{2,30}?)(?:\s+(?:with|at|using|from)\b.*)?$/)?.[1]
    if (!g || !asked || /\b(players?|people|someone|him|her|them|it)\b/.test(asked)) return null
    const rows = shotsTable(g, metresIn(q) ?? 0)
    if (!rows.length) return null
    return {
      text: `I don't have "${asked}" in the enemy list (fan names). With the ${g.w.name}${metresIn(q) ? ` at ${metresIn(q)} m` : ''}: ${rows.slice(0, 6).map(([n, v]) => `${n} ${v}`).join('; ')}.`,
      card: { type: 'list', title: `${g.w.name}: shots to kill (fan figures)`, rows },
    }
  }
  const hp = enemyHp(foe)
  const g = gunIn(q, held)
  if (!hp) return { text: `${foe.name}: no health figure published yet, so I cannot count shots. ${foe.weakness ? `Weak to: ${foe.weakness}` : ''}`.trim(), card: null }
  if (!g) return { text: `${foe.name} has about ${hp} HP (fan data). Name a weapon ("with the Brown Betty"), or hold one while capturing.`, card: null }
  const melee = meleeOf(g.w)
  if (melee) return { text: `${foe.name} (about ${hp} HP) with the ${g.w.name}: about ${Math.ceil(hp / melee.light)} light hits or ${Math.ceil(hp / melee.heavy)} heavy ones (body; fan figures).${foe.weakness ? ` Weak to: ${foe.weakness.charAt(0).toLowerCase()}${foe.weakness.slice(1)}` : ''}`, card: null }
  const m = metresIn(q) ?? 0
  const d = g.r ? damageAt(g.r, m) : null
  // Past the full-damage range with no published falloff: the count at full damage is the least it takes.
  const full = !d && g.r?.damage && g.r.fullM && m > g.r.fullM ? damageAt(g.r, g.r.fullM) : null
  if (full) return { text: `${foe.name} (about ${hp} HP) with the ${g.w.name} at ${m} m: at least ${Math.ceil(hp / full.body)} body shots${full.head ? ` or ${Math.ceil(hp / full.head)} headshots` : ''} (${full.body} a shot${full.head ? `, ${full.head} on the head` : ''} up to ${g.r!.fullM} m; less past that, by how much is not published).`, card: null }
  if (!d) return { text: `${foe.name} has about ${hp} HP; the ${g.w.name}'s damage${m ? ` at ${m} m` : ''} is not published, so I cannot count shots.`, card: null }
  const body = Math.ceil(hp / d.body)
  const head = d.head ? Math.ceil(hp / d.head) : null
  const pellet = g.r?.perPellet ? ' pellets that hit' : ' body shots'
  return {
    text: `${foe.name} (about ${hp} HP) with the ${g.w.name}${m ? ` at ${m} m` : ''}: about ${body}${pellet}${head ? ` or ${head} headshots` : ''} (${d.estimated ? 'about ' : ''}${d.body} a ${g.r?.perPellet ? 'pellet' : 'shot'}${d.head ? `, ${d.head} on the head` : ''}; fan figures, so treat it as a guide).${foe.weakness ? ` Weak to: ${foe.weakness.charAt(0).toLowerCase()}${foe.weakness.slice(1)}` : ''}`,
    card: null,
  }
}

/** Shots to kill each enemy with a known health figure ("2 body / 1 head"), with one gun at a range. */
function shotsTable(g: { w: Weapon; r: WeaponRange | null }, m: number): [string, string][] {
  const melee = meleeOf(g.w)
  const d = !melee && g.r ? (damageAt(g.r, m) ?? (g.r.fullM && m > g.r.fullM ? damageAt(g.r, g.r.fullM) : null)) : null
  const rows: [string, string][] = []
  for (const e of ENEMIES) {
    const hp = enemyHp(e)
    if (!hp) continue
    if (melee) rows.push([e.name, `${Math.ceil(hp / melee.light)} light or ${Math.ceil(hp / melee.heavy)} heavy hits`])
    else if (d) rows.push([e.name, `${Math.ceil(hp / d.body)} body${d.head ? ` / ${Math.ceil(hp / d.head)} head` : ''}`])
  }
  return rows
}

// --- Items and containers -------------------------------------------------------------------------

function itemCard(i: CatalogueItem): Card {
  const rows: [string, string][] = []
  if (realLook(i)) rows.push(['Looks like', realLook(i)!])
  if (i.valueText) rows.push(['Worth', i.valueText])
  if (i.rarity) rows.push(['Rarity', i.rarity])
  if (i.stack) rows.push(['Stack', String(i.stack)])
  for (const [k, v] of whereParts(i).slice(0, 4)) rows.push([k, v])
  for (const u of i.uses.slice(0, 4)) rows.push(['Use', u])
  return { type: 'list', title: i.name, rows }
}

/** Anything about an item: "what does a Bloodstone look like", "how much is Ebony worth", "what is Lard for". */
export function itemAsk(question: string): AskAnswer | null {
  const q = clean(question)
  const i = catalogueNamed(q)
  if (!i || norm(i.name).trim().length < 4) return null
  // Weapons and enemies have their own answers. An enemy with the item's name (Pitchskin is a boss and a
  // lore note) answers everything but the item's worth and use, which an enemy does not have.
  if (findNamed(q, WEAPONS, (w) => w.name, 3)?.name === i.name) return null
  const foe = foeIn(q)
  const foeToo = !!foe && norm(foe.name.replace(/\s*\(.*\)/, '')) === norm(i.name)
  const look = realLook(i)
  if (!foeToo && /\b(look(?:s)? like|recogni[sz]e|what colou?r|picture|icon|spot it)\b/.test(q)) return { text: look ? `${i.name} looks like: ${look.replace(/\.$/, '')}.` : `${i.name}: the catalogue has no description of its look.`, card: itemCard(i) }
  if (/\b(worth|value|sell(?:s)? for|price|how much (?:is|are|does|do)|cost)\b/.test(q)) return { text: i.valueText ? `${i.name} is worth about ${i.valueText}${i.stack && i.stack > 1 ? ` each (stacks to ${i.stack})` : ''}.` : `${i.name}: no value listed.`, card: itemCard(i) }
  if (/\b(used? for|what (?:is|are) .+ for|what can i (?:make|craft|do)|craft|recipe|good for)\b/.test(q)) {
    const uses = [...usesOf(i, 'recipe').map((u) => `makes ${u}`), ...usesOf(i, 'quest').map((u) => `quest: ${u}`), ...usesOf(i, 'effect')]
    return { text: uses.length ? `${i.name}: ${uses.slice(0, 5).join('; ')}.` : `${i.name}: no use listed beyond selling${i.valueText ? ` (${i.valueText})` : ''}.`, card: itemCard(i) }
  }
  if (foeToo) return null
  return { text: catalogueLine(i), card: itemCard(i) }
}

/** "What's in a Munitions Crate?", "what do bullion boxes drop?" */
export function containerAsk(question: string): AskAnswer | null {
  const q = clean(question)
  const m = q.match(/\bwhat(?:'s| is| do| does| can)? (?:in|inside|you get from|drops? from|comes? (?:out )?of)\s+(?:a |an |the )?(.+)$/) ?? q.match(/\bwhat (?:do|does|can) (?:a |an |the )?(.+?) (?:drop|hold|contain|give)s?\b/)
  if (!m) return null
  const name = m[1].replace(/(?:es|s)$/, '').trim()
  const info = containerInfo(name) ?? containerInfo(`${name}s`) ?? containerInfo(m[1])
  if (!info) return null
  const title = m[1].replace(/\b\w/g, (c) => c.toUpperCase())
  return {
    text: `${title}: worth about ${moneyText(info.ev)} on average. Best chances: ${info.items.slice(0, 6).map(([it, p]) => `${it} ${p}%`).join(', ')}.`,
    card: { type: 'list', title, rows: info.items.slice(0, 14).map(([it, p]) => [it, `${p}%`]) },
  }
}

// --- The last look ----------------------------------------------------------------------------------

/** Every name the app knows, scored against the question; the best one's line, when it fits well. */
export function searchAll(question: string, book: StashBook): AskAnswer | null {
  const q = norm(clean(question))
  const words = q.trim().split(' ').filter((w) => w.length > 2)
  if (!words.length) return null
  const fit = (name: string) => {
    const n = norm(name).trim().split(' ').filter((w) => w.length > 2)
    if (!n.length) return 0
    const hit = n.filter((w) => q.includes(` ${w} `) || q.includes(` ${w.replace(/s$/, '')} `)).length
    return hit / n.length + (q.includes(norm(name)) ? 1 : 0)
  }
  type Hit = { score: number; answer: () => AskAnswer }
  const hits: Hit[] = []
  for (const qu of QUEST_LIST) hits.push({ score: fit(qu.name), answer: () => ({ text: questLine(qu, book), card: null }) })
  for (const e of ENEMIES) hits.push({ score: fit(e.name.replace(/\s*\(.*\)/, '')), answer: () => ({ text: `${e.name}: ${e.behaviour}${e.weakness ? ` Weak to: ${e.weakness}` : ''}`, card: null }) })
  for (const m of MAPS) for (const p of m.pois) hits.push({ score: fit(p.name) * 0.95, answer: () => ({ text: `${p.name} (${m.name}, ${p.kind}): ${p.notes}`, card: null }) })
  for (const [key, info] of containerIndex()) hits.push({ score: fit(key) * 0.9, answer: () => ({ text: `${key.trim().replace(/\b\w/g, (c) => c.toUpperCase())} (a container): worth about ${moneyText(info.ev)} on average; ${info.items.slice(0, 5).map(([it, p]) => `${it} ${p}%`).join(', ')}.`, card: null }) })
  const best = hits.sort((a, b) => b.score - a.score)[0]
  return best && best.score >= 0.99 ? best.answer() : null
}

/** The asks in order: shots to kill, damage, health, containers, items. */
export function askAnything(question: string, held: string | null): AskAnswer | null {
  return shotsAnswer(question, held) ?? damageAnswer(question, held) ?? healthAnswer(question) ?? containerAsk(question) ?? itemAsk(question)
}
