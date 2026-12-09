// Answers about HUNGER from the built-in reference, each with a card for the
// Companion's screen: weapons (and two side by side), armour, items, who sells
// what, recipes, enemies and bosses with how to fight them, maps with their
// places and balloon extracts, the Chateau, quests, rules (health, bleeding,
// stamina, death, the Lockbox), progression, rarity, money, what to bring to a
// map, a first-expedition guide, tips, and the words players use.

import type { Card } from '../dayz/companion.ts'
import type { LookupKind } from '../policy/registry.ts'
import {
  AMMO,
  ARMOUR,
  COMBAT,
  CONTROLS,
  ECONOMY,
  ENEMIES,
  EVENTS,
  EXTRACTION,
  extractNamed,
  findAllNamed,
  findNamed,
  GLOSSARY,
  HUB,
  INVENTORY,
  ITEMS,
  MAPS,
  mapNamed,
  MECHANICS,
  norm,
  poiNamed,
  PROGRESSION,
  QUESTS,
  RARITY,
  RECIPES,
  ROADMAP,
  STATIONS,
  TIPS,
  TRADERS,
  WEAPONS,
  type Enemy,
  type HungerMap,
  type Weapon,
} from './data.ts'
import { PARTY_NAMES, partyAdvice, type Party } from './raid.ts'

export interface HungerAnswer {
  readonly text: string
  readonly card: Card | null
  /** What kind of look-up it is (for the play policy), from the built-in data only. */
  readonly lookup: LookupKind
}

const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)
const said = (lines: readonly string[], n = 4) => lines.slice(0, n).join(' ')
const guide = (title: string, lines: readonly string[]): Card => ({ type: 'guide', title, steps: lines.map((line) => ({ title: '', line })) })

// --- Weapons and armour -----------------------------------------------------------------------------

const CLASS_WORDS: readonly (readonly [RegExp, string])[] = [
  [/\bmuskets?\b|\brifles?\b|\blong ?guns?\b/, 'rifle'],
  [/\bpistols?\b|\bhandguns?\b/, 'pistol'],
  [/\bblunderbuss(?:es)?\b|\bshotguns?\b/, 'blunderbuss'],
  [/\bgrenades?\b|\bbombs?\b|\bthrowables?\b/, 'thrown'],
  [/\bswords?\b|\bsabres?\b|\brapiers?\b|\blongswords?\b/, 'sabre'],
  [/\baxes?\b/, 'axe'],
  [/\bspears?\b|\bhalberds?\b|\bpolearms?\b/, 'polearm'],
  [/\bmaces?\b|\bclubs?\b|\bblunt\b/, 'blunt'],
  [/\bdaggers?\b|\bknives\b|\bknife\b/, 'dagger'],
  [/\bmelee\b/, 'melee'],
]
const MELEE = new Set(['sabre', 'axe', 'polearm', 'blunt', 'dagger', 'other'])

export function weaponCard(wp: Weapon): Card {
  const stats: [string, string][] = [
    ['Class', cap(wp.class)],
    ...(wp.rarity ? [['Rarity', wp.rarity] as [string, string]] : []),
    ...(wp.damage ? [['Damage', wp.damage] as [string, string]] : []),
    ...(wp.range ? [['Range', wp.range] as [string, string]] : []),
    ...(wp.ammo ? [['Ammunition', wp.ammo] as [string, string]] : []),
    ...(wp.reload ? [['Reload', wp.reload] as [string, string]] : []),
  ]
  return {
    type: 'gun',
    title: wp.name,
    subtitle: `${cap(wp.class)}${wp.rarity ? ` · ${wp.rarity}` : ''}`,
    look: '',
    stats,
    range: [],
    where: wp.where ? [['How to get it', wp.where]] : [],
    tips: [...wp.strengths.map((s) => `+ ${s}`), ...wp.weaknesses.map((s) => `− ${s}`)].slice(0, 8),
  }
}

export function weaponLine(wp: Weapon): string {
  const bits = [wp.damage ? `damage ${wp.damage}` : null, wp.range ? `range ${wp.range.charAt(0).toLowerCase()}${wp.range.slice(1)}` : null, wp.ammo ? `uses ${wp.ammo}` : null].filter(Boolean)
  return `${wp.name}: ${wp.class}${wp.rarity ? `, ${wp.rarity.toLowerCase()}` : ''}${bits.length ? `; ${bits.join('; ')}` : ''}.${wp.strengths[0] ? ` Good: ${wp.strengths.slice(0, 2).join('; ').toLowerCase()}.` : ''}${wp.weaknesses[0] ? ` Watch out: ${wp.weaknesses.slice(0, 2).join('; ').toLowerCase()}.` : ''}${wp.where ? ` Getting one: ${wp.where.charAt(0).toLowerCase()}${wp.where.slice(1)}${/[.!]$/.test(wp.where) ? '' : '.'}` : ''}`
}

function compareWeapons(x: Weapon, y: Weapon): HungerAnswer {
  const row = (label: string, f: (w: Weapon) => string | null): [string, string, string] => [label, f(x) ?? '—', f(y) ?? '—']
  return {
    text: `${x.name} or ${y.name}: ${x.name} ${x.damage ? `does ${x.damage}` : `is a ${x.class}`}${x.range ? ` out to ${x.range.replace(/^full damage to /i, '')}` : ''}; ${y.name} ${y.damage ? `does ${y.damage}` : `is a ${y.class}`}${y.range ? ` out to ${y.range.replace(/^full damage to /i, '')}` : ''}. ${x.strengths[0] ? `${x.name}: ${x.strengths[0].toLowerCase()}. ` : ''}${y.strengths[0] ? `${y.name}: ${y.strengths[0].toLowerCase()}.` : ''}`.trim(),
    card: { type: 'compare', title: `${x.name} vs ${y.name}`, columns: [x.name, y.name], rows: [row('Class', (w) => w.class), row('Rarity', (w) => w.rarity), row('Damage', (w) => w.damage), row('Range', (w) => w.range), row('Ammo', (w) => w.ammo), row('Reload', (w) => w.reload), row('Getting one', (w) => w.where)] },
    lookup: 'guns',
  }
}

function weaponsOfClass(q: string): HungerAnswer | null {
  const cls = CLASS_WORDS.find(([re]) => re.test(q))?.[1]
  if (!cls || !/\b(best|good|which|what|list|all|strongest|starter|cheap|budget)\b/.test(q)) return null
  const list = WEAPONS.filter((wp) => (cls === 'melee' ? MELEE.has(wp.class) : wp.class === cls || (cls === 'sabre' && ['sabre'].includes(wp.class))))
  if (!list.length) return null
  const cheap = /\b(cheap|budget|starter|first|early)\b/.test(q)
  const ranked = [...list].sort((a, b) => rarityRank(cheap ? a.rarity : b.rarity) - rarityRank(cheap ? b.rarity : a.rarity))
  return {
    text: `${cap(cls === 'melee' ? 'melee weapons' : `${cls}s`)} in HUNGER${cheap ? ', cheapest first' : ', rarest first'}: ${ranked
      .slice(0, 6)
      .map((wp) => `${wp.name}${wp.rarity ? ` (${shortRarity(wp.rarity)})` : ''}`)
      .join(', ')}. Ask about any of them, or "X vs Y" to compare. Community numbers; the in-game stats have the final word.`,
    card: { type: 'list', title: `${cap(cls === 'melee' ? 'Melee weapons' : `${cls}s`)}`, rows: ranked.slice(0, 12).map((wp) => [wp.name, [wp.rarity ? shortRarity(wp.rarity) : null, wp.damage, wp.range].filter(Boolean).join(' · ') || wp.class]) },
    lookup: 'guns',
  }
}

/** "legendary (some lists …)" → "legendary". */
const shortRarity = (r: string) => r.toLowerCase().split(/\s*[(;,]/)[0].trim()

const RARITY_ORDER = ['common', 'uncommon', 'rare', 'epic', 'legendary', 'artifact']
const rarityRank = (r: string | null) => {
  const i = RARITY_ORDER.findIndex((x) => (r ?? '').toLowerCase().includes(x))
  return i < 0 ? 0 : i
}

// --- Enemies ---------------------------------------------------------------------------------------

export function enemyLine(e: Enemy): string {
  return `${e.name}: ${e.behaviour}${e.weakness ? ` Weak to: ${e.weakness.charAt(0).toLowerCase()}${e.weakness.slice(1)}` : ''}${e.where ? ` Found: ${e.where.charAt(0).toLowerCase()}${e.where.slice(1)}` : ''}`.replace(/([^.])$/, '$1.')
}

function enemyCard(e: Enemy): Card {
  return { type: 'advice', title: e.name, text: e.behaviour, ...(e.weakness ? { fix: `Weak to: ${e.weakness}` } : {}), ...(e.where ? { why: `Where: ${e.where}` } : {}) }
}

// --- Maps --------------------------------------------------------------------------------------------

function mapCard(m: HungerMap): Card {
  return {
    type: 'guide',
    title: m.name,
    steps: [
      { title: 'About', line: m.summary },
      ...m.pois.filter((p) => !/other named/i.test(p.name)).map((p) => ({ title: `${p.name} (${p.kind})`, line: p.notes })),
      { title: 'Balloon extracts', line: `${m.extracts.map((x) => x.name.replace(/ Dirigible$/, '')).join(', ')}. ${m.extracts[0]?.conditions ?? ''}`.trim() },
    ],
  }
}

function mapLine(m: HungerMap): string {
  const best = m.pois.filter((p) => /loot|container|chest|key/i.test(p.notes) && !/other named/i.test(p.name)).slice(0, 3)
  return `${m.name}: ${m.summary}${best.length ? ` For loot: ${best.map((p) => `${p.name} (${p.notes.split(/[.;]/)[0].toLowerCase()})`).join('; ')}.` : ''} ${m.extracts.length} balloon points (${m.extracts
    .slice(0, 5)
    .map((x) => x.name.replace(/ Dirigible$/, ''))
    .join(', ')}${m.extracts.length > 5 ? '…' : ''}); ${m.extracts[0]?.conditions ? m.extracts[0].conditions.charAt(0).toLowerCase() + m.extracts[0].conditions.slice(1) : 'only some are active each expedition'}`.replace(/([^.])$/, '$1.')
}

// --- Items, traders, recipes -------------------------------------------------------------------------

function itemAnswer(q: string): HungerAnswer | null {
  const it = findNamed(q, ITEMS, (x) => x.name, 4)
  if (!it) return null
  const sellers = TRADERS.filter((t) => t.sells.some((s) => norm(s).includes(norm(it.name).trim().split(' ').at(-1)!)))
  const recipe = RECIPES.find((rc) => norm(rc.output) === norm(it.name))
  const text = `${it.name} (${it.kind}): ${it.use}${it.where ? ` Getting it: ${it.where.charAt(0).toLowerCase()}${it.where.slice(1)}` : ''}${it.value ? ` Value: ${it.value}.` : ''}${sellers.length ? ` Sold by ${sellers.map((s) => s.name).join(', ')}.` : ''}`.replace(/\.\./g, '.')
  return {
    text,
    card: { type: 'list', title: it.name, rows: [['Kind', it.kind], ['Use', it.use], ...(it.where ? [['Getting it', it.where] as [string, string]] : []), ...(it.value ? [['Value', it.value] as [string, string]] : []), ...(recipe ? [['Recipe', `${recipe.inputs.map(([n, k]) => `${k ?? ''}${k ? '× ' : ''}${n}`).join(' + ')}${recipe.station ? ` (${recipe.station})` : ''}`] as [string, string]] : []), ...(sellers.length ? [['Sold by', sellers.map((s) => s.name).join(', ')] as [string, string]] : [])] },
    lookup: 'items',
  }
}

function recipeAnswer(q: string): HungerAnswer | null {
  if (!/\b(craft|make|recipe|build|forge|brew|cook)\b/.test(q)) return null
  const rc = findNamed(q, RECIPES, (x) => x.output, 4)
  if (!rc) {
    if (/\bcraft(?:ing)?\b/.test(q) && /\b(how|work|where)\b/.test(q)) return { text: `Crafting: ${STATIONS.map((s) => `${s.name}: ${s.notes}`).join(' ')}`.slice(0, 700), card: guide('Crafting', STATIONS.map((s) => `${s.name}: ${s.notes}`)), lookup: 'items' }
    return null
  }
  const inputs = rc.inputs.map(([n, k]) => `${k ?? 'some'} ${n}`).join(' + ')
  return {
    text: `${rc.output}: ${inputs}${rc.station ? `, at the ${rc.station.charAt(0).toLowerCase()}${rc.station.slice(1)}` : ''}.${rc.notes ? ` ${rc.notes}` : ''}`,
    card: { type: 'recipe', title: rc.output, recipes: [{ name: rc.output, ingredients: rc.inputs.map(([n, k]) => `${k ? `${k}× ` : ''}${n}`), result: rc.output, conditions: rc.station, notes: rc.notes }] },
    lookup: 'items',
  }
}

function traderAnswer(q: string): HungerAnswer | null {
  const t = findNamed(q, TRADERS, (x) => x.name.replace(/\s*\(.*\)/, ''), 3)
  if (t) return { text: `${t.name}: ${t.role}.${t.sells.length ? ` Sells ${t.sells.slice(0, 6).join(', ')}.` : ''}${t.notes ? ` ${t.notes}` : ''}`, card: { type: 'list', title: t.name, rows: [['Role', t.role], ...(t.sells.length ? [['Sells', t.sells.join(', ')] as [string, string]] : []), ...(t.notes ? [['Notes', t.notes] as [string, string]] : [])] }, lookup: 'items' }
  const want = q.match(/\b(?:who sells|where (?:do|can) i buy|buy|vendor for|trader for)\s+(?:a |an |some |the )?(.+?)[?.!]*$/)?.[1]
  if (!want) return null
  const words = norm(want).trim().split(' ').filter((x) => x.length > 2)
  const sellers = TRADERS.filter((tr) => tr.sells.some((s) => words.some((x) => norm(s).includes(` ${x}`))))
  if (!sellers.length) return { text: `No trader is known to sell "${want}" in the reference yet; check the vendors in the Chateau, stock rotates with reputation.`, card: null, lookup: 'items' }
  return { text: `${cap(want)}: ${sellers.map((s) => `${s.name} (${s.role.split(',')[0]})`).join(', ')}.`, card: { type: 'list', title: `Who sells ${want}`, rows: sellers.map((s) => [s.name, s.sells.join(', ')]) }, lookup: 'items' }
}

// --- Rules and mechanics -------------------------------------------------------------------------------

const TOPICS: readonly (readonly [RegExp, (m: { topic: string; text: string }) => boolean, string])[] = [
  [/\b(bleed(?:ing)?|tourniquet|dressing)\b/, (m) => m.topic === 'bleeding' || /bleed/i.test(m.text), 'Bleeding'],
  [/\b(poison(?:ed)?|antidote|noxious|plague|infect(?:ed|ion)?)\b/, (m) => m.topic === 'plague' || /poison|antidote|infect/i.test(m.text), 'Poison and infection'],
  [/\b(maim(?:ed)?|broken leg|brace|fracture)\b/, (m) => /maim|brace|fractur/i.test(m.text), 'Maim'],
  [/\b(stamina|energy|block(?:ing)?|parry|feint|dodge)\b/, (m) => m.topic === 'stamina' || /stamina|energy|block|feint|dodge|parry/i.test(m.text), 'Stamina and energy'],
  [/\b(heal(?:ing|th)?|ampoule|blood ?bag|medicine)\b/, (m) => m.topic === 'health', 'Health and healing'],
  [/\b(hunger|food|eat(?:ing)?|drink|buffs?)\b/, (m) => m.topic === 'hunger' || /food|buff/i.test(m.text), 'Food'],
  [/\b(noise|sound|loud|quiet|stealth|crouch)\b/, (m) => m.topic === 'noise', 'Noise'],
  [/\b(die|died|death|lose|lost|lockbox|keep)\b/, (m) => m.topic === 'death' || /lockbox|death|lose/i.test(m.text), 'Death and what you keep'],
  [/\b(squad|party|duo|trio|solo|matchmak\w*|friendly fire|voice|proximity)\b/, (m) => m.topic === 'squad', 'Squads and matchmaking'],
  [/\b(raid|expedition|timer|how long|countdown|time limit|deadsmoke)\b/, (m) => m.topic === 'raid', 'Expeditions'],
]

function mechanicsAnswer(q: string, party: Party): HungerAnswer | null {
  if (/\b(extract|extraction|balloon|dirigible|exfil|get out|leave the (?:map|raid))\b/.test(q)) {
    const m = mapNamed(q)
    const lines = [...EXTRACTION, ...(m ? [`${m.name} balloon points: ${m.extracts.map((x) => x.name.replace(/ Dirigible$/, '')).join(', ')}.`] : []), ...(party > 1 ? [partyAdvice(party)[1]] : [])]
    return { text: `Extracting: ${said(EXTRACTION, 4)}${m ? ` On ${m.name}: ${m.extracts.length} balloon points, only some active each run.` : ''}`, card: guide(m ? `Extracting on ${m.name}` : 'How extraction works', lines), lookup: 'survival' }
  }
  const t = TOPICS.find(([re]) => re.test(q))
  if (!t) return null
  const lines = [...(t[2] === 'Squads and matchmaking' ? partyAdvice(party) : []), ...MECHANICS.filter(t[1]).map((m) => m.text), ...(t[2] === 'Death and what you keep' ? INVENTORY : []), ...(t[2] === 'Stamina and energy' ? COMBAT.filter((c) => /stamina|energy|block|feint|dodge|parry/i.test(c)) : [])]
  if (!lines.length) return null
  const uniq = [...new Set(lines)]
  return { text: `${t[2]}: ${said(uniq, 3)}`, card: guide(t[2], uniq), lookup: 'survival' }
}

// --- Words, beginners, tips, loadouts --------------------------------------------------------------------

export function glossaryAnswer(q: string): HungerAnswer | null {
  if (!/\b(what does|what do|what's|what is|what are|whats|define|meaning of|mean\b|stand for)\b/.test(q)) return null
  const g = findNamed(q, GLOSSARY, (x) => x.term.split(/\s*\/\s*|\s*\(/)[0], 3)
  return g ? { text: `${g.term}: ${g.meaning}`, card: null, lookup: 'survival' } : null
}

export function isNewPlayer(q: string): boolean {
  return /\b(i'?m new|new (?:player|to (?:hunger|the game|this))|how do i (?:start|begin|play)|beginner(?:'?s)? guide|getting started|first (?:expedition|raid|run)|never played|teach me|basics)\b/.test(q)
}

/** The first expedition, step by step, from the reference. */
export function firstRunSteps(party: Party = 1): { title: string; line: string }[] {
  const pick = (re: RegExp) => TIPS.find((t) => re.test(t))
  return [
    { title: 'The loop', line: 'Pick an expedition at the balloon in the Chateau, loot, survive the Hunger and other players, and leave by balloon before time runs out. Gear you carry is lost if you die; your Stash and levels stay.' },
    { title: 'Start small', line: pick(/sarlat/i) ?? 'Start on Sarlat Farm until you extract reliably.' },
    { title: 'Take healing', line: 'Carry medicine in the medicine slot (ampoules heal fast, blood bags slowly), a dressing or tourniquet for bleeding, and an antidote if poison is around.' },
    { title: 'Melee', line: COMBAT.find((c) => /energy/i.test(c)) ?? 'Melee and blocking spend Energy; do not hold block for ever.' },
    { title: 'Guns', line: 'Black-powder guns hit hard but reload slowly: fire from cover, then back off to reload.' },
    { title: 'Extract', line: EXTRACTION[1] ?? 'Step into an active extraction zone, wait out the timer, then use the balloon.' },
    { title: 'Do not overstay', line: pick(/overstay|extract with/i) ?? 'Leave with what you have rather than chase full value.' },
    { title: 'Protect the best thing', line: INVENTORY.find((l) => /lockbox/i.test(l)) ?? 'Keep your most valuable small item in the Lockbox.' },
    { title: party === 1 ? 'Playing solo' : `Playing as a ${PARTY_NAMES[party].toLowerCase()}`, line: partyAdvice(party)[0] },
    { title: 'Let me help', line: 'Say "raid started" for a timer that warns before the end; tell me what you see ("two players at the mill") or find ("chest in the barn") and I note or pin it.' },
  ]
}

/** "What should I bring to Sombre Forest?": healing for what hurts there, a weapon for what lives there, and the extracts. */
function loadoutAnswer(q: string, party: Party): HungerAnswer | null {
  if (!/\b(bring|take|pack|loadout|kit|prepare|ready for|gear for)\b/.test(q)) return null
  const m = mapNamed(q)
  const foes = ENEMIES.filter((e) => e.where && (m ? norm(e.where).includes(norm(m.name).trim()) : false))
  const lines = [
    'Medicine in the medicine slot (ampoules for bursts, a blood bag for slow healing between fights).',
    'A dressing or tourniquet for bleeding; a brace for Maim; an antidote where Bloats or poison grenades are about.',
    'One gun you can reload well and a melee weapon you block with comfortably; spare ammunition and powder.',
    'Armour you can repair (tongs or plates) and a valuable in the Lockbox.',
    ...(foes.length ? [`On ${m!.name}: ${foes.map((e) => `${e.name}${e.weakness ? ` (weak to ${e.weakness.toLowerCase()})` : ''}`).join('; ')}.`] : []),
    ...(m ? [`Extracts on ${m.name}: ${m.extracts.length} balloon points, only some active: check the map at the start.`] : []),
    ...partyAdvice(party).slice(party === 1 ? 1 : 2),
  ]
  return { text: `For ${m ? m.name : 'an expedition'} (${PARTY_NAMES[party].toLowerCase()}): ${lines.slice(0, 3).join(' ')}`, card: guide(m ? `What to bring: ${m.name} (${PARTY_NAMES[party]})` : `What to bring (${PARTY_NAMES[party]})`, lines), lookup: 'survival' }
}

// --- The router ---------------------------------------------------------------------------------------------

/** An answer from the reference, or null when the question is not one it knows. */
export function hungerAnswer(question: string, party: Party = 1): HungerAnswer | null {
  const q = question.toLowerCase().replace(/^coach[,\s]+/, '').trim()
  const word = glossaryAnswer(q)
  if (word) return word
  if (isNewPlayer(q)) return { text: `Your first expedition: ${firstRunSteps(party).map((s, n) => `${n + 1}. ${s.title}`).join('; ')}. The steps are on the screen.`, card: { type: 'guide', title: 'Your first expedition', steps: firstRunSteps(party) }, lookup: 'survival' }
  if (/\b(solo|duo|trio|party|squad|team ?mates?|partner)\b/.test(q) && /\b(tips?|advice|how|what|different|play|playing|should)\b/.test(q) && !/\b(extract|balloon)\b/.test(q)) {
    const p: Party = /\btrio\b/.test(q) ? 3 : /\bduo\b/.test(q) ? 2 : /\bsolo\b/.test(q) ? 1 : party
    return { text: partyAdvice(p).join(' '), card: guide(`Playing ${PARTY_NAMES[p].toLowerCase()}`, partyAdvice(p)), lookup: 'survival' }
  }
  const loadout = loadoutAnswer(q, party)
  if (loadout) return loadout
  const rc = recipeAnswer(q)
  if (rc) return rc
  // Two weapons side by side.
  const named = findAllNamed(q, WEAPONS, (wp) => wp.name)
  if (named.length >= 2 && /\b(vs|versus|or|compare|better|than)\b/.test(q)) return compareWeapons(named[0], named[1])
  const cls = weaponsOfClass(q)
  if (cls && !named.length) return cls
  if (named[0]) return { text: weaponLine(named[0]), card: weaponCard(named[0]), lookup: 'guns' }
  const ar = findNamed(q, ARMOUR, (x) => x.name, 4)
  if (ar) return { text: `${ar.name} (${ar.slot}): ${ar.protection ?? 'protection not published'}. ${ar.notes}`, card: { type: 'list', title: ar.name, rows: [['Slot', ar.slot], ['Protection', ar.protection ?? '—'], ['Notes', ar.notes]] }, lookup: 'items' }
  const ammo = /\b(ammo|ammunition|powder|rounds?|bullets?)\b/.test(q) ? findNamed(q, AMMO, (x) => x.name, 4) : null
  if (ammo) return { text: `${ammo.name}: for ${ammo.for.join(', ')}. ${ammo.notes}`, card: null, lookup: 'items' }
  const foe = findNamed(q, ENEMIES, (e) => e.name.replace(/\s*\(.*\)/, ''), 4)
  if (foe) return { text: enemyLine(foe), card: enemyCard(foe), lookup: 'survival' }
  if (/\b(bosses|boss)\b/.test(q)) {
    const bosses = ENEMIES.filter((e) => e.kind === 'boss' || /pale lady|pitchskin/i.test(e.name))
    return { text: `Bosses: ${bosses.map(enemyLine).join(' ')}`, card: { type: 'list', title: 'Bosses', rows: bosses.map((e) => [e.name, `${e.behaviour}${e.weakness ? ` Weak to: ${e.weakness}` : ''}`]) }, lookup: 'survival' }
  }
  if (/\b(enemies|the hunger|infected|monsters|zombies|creatures)\b/.test(q) && /\b(what|which|types?|kinds?|list|all)\b/.test(q)) {
    return { text: `The Hunger and other dangers: ${ENEMIES.slice(0, 8).map((e) => e.name).join(', ')}. Ask about any for how to fight it.`, card: { type: 'list', title: 'Enemies', rows: ENEMIES.map((e) => [e.name, `${e.behaviour}${e.weakness ? ` Weak to: ${e.weakness}` : ''}`]) }, lookup: 'survival' }
  }
  // A named item or trader before the general rules ("what is a Crude Ampoule" is about the item).
  if (findNamed(q, ITEMS, (x) => x.name, 4)) {
    const it = itemAnswer(q)
    if (it) return it
  }
  const mech = mechanicsAnswer(q, party)
  if (mech) return mech
  const m = mapNamed(q)
  const ex = extractNamed(q)
  if (ex) return { text: `${ex.extract.name} (${ex.map.name}): ${ex.extract.how}.${ex.extract.conditions ? ` ${ex.extract.conditions}` : ''}`, card: mapCard(ex.map), lookup: 'places' }
  const poi = poiNamed(q)
  // "Sarlat Farm" is the map, not the village Sarlat inside it.
  if (poi && !(m && norm(m.name).includes(norm(poi.poi.name)))) return { text: `${poi.poi.name} (${poi.map.name}, ${poi.poi.kind}): ${poi.poi.notes}`, card: mapCard(poi.map), lookup: 'places' }
  if (m) return { text: mapLine(m), card: mapCard(m), lookup: 'places' }
  if (/\b(maps?|regions?|zones?)\b/.test(q) && /\b(what|which|list|all|how many)\b/.test(q)) return { text: `Maps at launch: ${MAPS.map((x) => x.name).join(', ')}. Ask about any for its places and extracts.`, card: { type: 'list', title: 'Maps', rows: MAPS.map((x) => [x.name, x.summary]) }, lookup: 'places' }
  const tr = traderAnswer(q)
  if (tr) return tr
  const it = itemAnswer(q)
  if (it) return it
  if (/\b(chateau|hub|stash|base|home)\b/.test(q) && HUB) return { text: `${HUB.name}: ${HUB.services.slice(0, 4).join('; ')}.`, card: guide(HUB.name, [...HUB.services, HUB.notes].filter(Boolean)), lookup: 'places' }
  if (/\b(quests?|missions?|contracts?|tasks?)\b/.test(q)) return { text: `Quests: ${said(QUESTS, 3)}`, card: guide('Quests', QUESTS), lookup: 'items' }
  if (/\b(level|levels|levelling|progress\w*|skills?|perks?|mastery|professions?|characters?|wipes?)\b/.test(q)) return { text: `Progression: ${said(PROGRESSION, 3)}`, card: guide('Progression', PROGRESSION), lookup: 'survival' }
  if (/\b(rarity|rarities|tiers?|colou?rs?)\b/.test(q)) return { text: `Rarity: ${RARITY.join(' ')}`, card: guide('Rarity', RARITY), lookup: 'items' }
  if (/\b(money|copper|silver|gold coins?|currency|sell(?:ing)?|prices?|reputation)\b/.test(q)) return { text: `Money: ${said(ECONOMY, 3)}`, card: guide('Money and trading', ECONOMY), lookup: 'items' }
  if (/\b(weather|night|fog|day|rotation|events?)\b/.test(q)) return { text: `Conditions: ${said(EVENTS, 3)}`, card: guide('Weather, time and rotation', EVENTS), lookup: 'places' }
  if (/\b(controls?|keys?|keybinds?|bindings?)\b/.test(q) && /\b(game|default|hunger|what)\b/.test(q)) return { text: `Controls: ${said(CONTROLS, 4)}`, card: guide('Controls', CONTROLS), lookup: 'survival' }
  if (/\b(roadmap|update|coming|next patch|future)\b/.test(q)) return { text: `Roadmap: ${said(ROADMAP, 3)}`, card: guide('Roadmap', ROADMAP), lookup: 'survival' }
  if (/\b(tips?|advice|get better|improve|mistakes?)\b/.test(q)) return { text: `Tips: ${said(TIPS, 4)}`, card: guide('Tips', TIPS), lookup: 'survival' }
  return null
}

export { firstRunSteps as FIRST_RUN }
