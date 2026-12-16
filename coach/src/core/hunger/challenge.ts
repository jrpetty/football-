// HUNGER challenge mode (off unless the player turns it on): a random kit and a few house rules for the next raid,
// drawn from what the player owns (their stash and the guns they take in), so a roll is a kit they can take.
// Mostly fun ones (Roulette, Duellist, Knife party, Tour guide), some hard ones (No shooting, Pricker only, Dry feet).
// The rules are the player's own to keep: nothing here watches the game.

import { WEAPONS } from './data.ts'
import { CATALOGUE } from './catalogue.ts'
import { type Atlas, nearestLocation } from './atlas.ts'
import { balloons } from './routes.ts'
import { spawnPoints } from './raidPlan.ts'
import { mapBriefing } from './raidReview.ts'

export type Gear = 'rifle' | 'pistol' | 'gun' | 'melee' | 'thrown'

export interface Arm {
  readonly name: string
  readonly kind: Gear
  /** One- or two-handed (melee), when known. */
  readonly hands: 1 | 2 | null
  /** 0 Common … 5 Artifact. */
  readonly tier: number
  /** Trader value in copper, when known. */
  readonly value: number | null
}

const TIERS = ['common', 'uncommon', 'rare', 'epic', 'legendary', 'artifact']
const tierOf = (r: string | null | undefined) => {
  const i = TIERS.indexOf((r ?? '').trim().split(/[\s(;,]/)[0]!.toLowerCase())
  return i < 0 ? 1 : i
}
const handsOf = (t: string) => (/two-handed/i.test(t) ? 2 : /one-handed/i.test(t) ? 1 : null)
const MELEE_CLASSES = new Set(['sabre', 'axe', 'polearm', 'blunt', 'dagger'])

let cache: { all: Arm[]; sure: Arm[] } | null = null
/** Every weapon you can get in HUNGER (those the data says may not be obtainable yet are left out, unless you own one). */
export function arsenal(): Arm[] {
  return arms().sure
}
function arms(): { all: Arm[]; sure: Arm[] } {
  if (cache) return cache
  const out = new Map<string, Arm>()
  const maybe = new Set<string>()
  for (const c of CATALOGUE) {
    if (c.category !== 'weapon') continue
    if (/may not be obtainable/i.test(c.where ?? '')) maybe.add(c.name)
    const uses = c.uses.join(' ')
    const w = WEAPONS.find((x) => x.name.toLowerCase() === c.name.toLowerCase())
    const kind: Gear | null = w
      ? w.class === 'rifle'
        ? 'rifle'
        : w.class === 'pistol'
          ? 'pistol'
          : w.class === 'thrown'
            ? 'thrown'
            : MELEE_CLASSES.has(w.class) || !w.ammo
              ? 'melee'
              : 'gun'
      : /firearm/i.test(uses)
        ? /revolver|pistol/i.test(c.look ?? '')
          ? 'pistol'
          : 'gun'
        : /grenade/i.test(uses)
          ? 'thrown'
          : /melee/i.test(uses)
            ? 'melee'
            : null
    if (!kind) continue
    out.set(c.name, { name: c.name, kind, hands: handsOf(`${uses} ${w?.damage ?? ''}`), tier: tierOf(c.rarity ?? w?.rarity), value: c.value !== null && c.value >= 0 ? c.value : null })
  }
  const all = [...out.values()].sort((a, b) => a.name.localeCompare(b.name))
  cache = { all, sure: all.filter((a) => !maybe.has(a.name)) }
  return cache
}

/** What you own, out of the arsenal (stash counts and the guns you take in, by name). */
export function yourArms(have: readonly string[]): Arm[] {
  const names = new Set(have.map((h) => h.trim().toLowerCase()))
  return arms().all.filter((a) => names.has(a.name.toLowerCase()))
}

const isGun = (a: Arm) => a.kind === 'rifle' || a.kind === 'pistol' || a.kind === 'gun'
/** Cheapest first (value, then rarity). */
const cheap = (a: Arm, b: Arm) => (a.value ?? 1e9) - (b.value ?? 1e9) || a.tier - b.tier || a.name.localeCompare(b.name)

/** A small seeded random (mulberry32), so a roll can be shown again from its seed. */
export function rng(seed: number): () => number {
  let s = seed >>> 0
  return () => {
    s = (s + 0x6d2b79f5) >>> 0
    let t = s
    t = Math.imul(t ^ (t >>> 15), t | 1)
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61)
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

export interface Stop {
  readonly label: string
  readonly x: number
  readonly y: number
}

export interface Challenge {
  readonly id: string
  readonly title: string
  readonly hard: boolean
  /** One line on what it is. */
  readonly blurb: string
  /** Who takes what (You first, then squadmates). An empty list means "anything you like". */
  readonly kit: readonly { readonly who: string; readonly take: readonly string[] }[]
  readonly rules: readonly string[]
  /** Go here, then there, in order (on the map you picked). */
  readonly stops: readonly Stop[]
  /** The balloon to leave by, when the challenge says. */
  readonly out: Stop | null
  /** False when you own too few weapons and the roll used every weapon in the game. */
  readonly fromStash: boolean
  readonly seed: number
}

export type ChallengeMode = 'fun' | 'hard' | 'any'

export interface ChallengeInput {
  /** Item names you own (stash) plus the guns you take in. */
  readonly have: readonly string[]
  /** 'You', then squadmates by name. */
  readonly people: readonly string[]
  readonly map: string
  readonly atlas: Atlas | null
  readonly seed: number
  readonly mode: ChallengeMode
  /** Leave this one out (a re-roll gives something new). */
  readonly not?: string
}

interface Ctx {
  readonly r: () => number
  readonly pool: readonly Arm[]
  readonly people: readonly string[]
  readonly atlas: Atlas | null
  readonly map: string
  pick<T>(list: readonly T[]): T
}
interface Template {
  readonly id: string
  readonly title: string
  readonly hard: boolean
  readonly fits: (c: Ctx) => boolean
  readonly make: (c: Ctx) => { blurb: string; kit: Challenge['kit']; rules: string[]; stops?: Stop[]; out?: Stop | null }
}

const guns = (c: Ctx) => c.pool.filter(isGun)
const melee = (c: Ctx) => c.pool.filter((a) => a.kind === 'melee')
const thrown = (c: Ctx) => c.pool.filter((a) => a.kind === 'thrown')
const pistols = (c: Ctx) => c.pool.filter((a) => a.kind === 'pistol')
const twoHanded = (c: Ctx) => melee(c).filter((a) => a.hands === 2)
const each = (c: Ctx, take: () => string[]) => c.people.map((who) => ({ who, take: take() }))
const places = (a: Atlas | null) => (a ? a.spots.filter((s) => s.c === 'location' && !s.u) : [])
/** The shortest blade you own (the Pricker, the Dagger…): melee, one-handed or unknown, cheapest. */
const worstBlade = (c: Ctx) => [...melee(c)].filter((a) => a.hands !== 2).sort(cheap)[0] ?? null

/** n distinct places, in an order that walks well (nearest next, from the first). */
function tour(c: Ctx, n: number): Stop[] {
  const left = [...places(c.atlas)]
  const out: Stop[] = []
  if (!left.length) return out
  let at = left.splice(Math.floor(c.r() * left.length), 1)[0]!
  out.push({ label: at.n, x: at.x, y: at.y })
  // Keep the walk sensible: the next stop is one of the three nearest, picked at random.
  while (out.length < n && left.length) {
    const near = [...left].sort((a, b) => Math.hypot(a.x - at.x, a.y - at.y) - Math.hypot(b.x - at.x, b.y - at.y)).slice(0, 3)
    at = c.pick(near)
    left.splice(left.indexOf(at), 1)
    out.push({ label: at.n, x: at.x, y: at.y })
  }
  return out
}
/** A balloon to leave by: the one furthest from the last stop (or from a random spawn). */
function farBalloon(c: Ctx, from: Stop | null): Stop | null {
  if (!c.atlas) return null
  const all = balloons(c.atlas)
  const start = from ?? (() => {
    const sp = spawnPoints(c.atlas!)
    return sp.length ? c.pick(sp).spot : null
  })()
  if (!all.length) return null
  const b = start ? [...all].sort((a, z) => Math.hypot(z.spot.x - start.x, z.spot.y - start.y) - Math.hypot(a.spot.x - start.x, a.spot.y - start.y))[0]! : c.pick(all)
  return { label: b.label, x: b.spot.x, y: b.spot.y }
}

const TEMPLATES: readonly Template[] = [
  {
    id: 'roulette',
    title: 'Roulette',
    hard: false,
    fits: (c) => guns(c).length > 0 && melee(c).length > 0,
    make: (c) => ({
      blurb: 'One gun and one melee weapon each, picked at random from what you own.',
      kit: each(c, () => [c.pick(guns(c)).name, c.pick(melee(c)).name]),
      rules: ['Only what you rolled. Guns you find go in the bag, not in your hands.'],
    }),
  },
  {
    id: 'duellist',
    title: 'Duellist',
    hard: false,
    fits: (c) => pistols(c).length > 0 && melee(c).some((a) => a.hands !== 2),
    make: (c) => ({
      blurb: 'A pistol and a one-handed blade. No rifles.',
      kit: each(c, () => [c.pick(pistols(c)).name, c.pick(melee(c).filter((a) => a.hands !== 2)).name]),
      rules: ['No rifles, even ones you find.', 'Pistol to open a fight, blade to finish it.'],
    }),
  },
  {
    id: 'knife-party',
    title: 'Knife party',
    hard: false,
    fits: (c) => !!worstBlade(c),
    make: (c) => {
      const b = worstBlade(c)!
      const g = thrown(c)
      return {
        blurb: `Everyone takes the ${b.name}${g.length ? ' and one grenade' : ''}. Nothing else to fight with.`,
        kit: each(c, () => [b.name, ...(g.length ? [c.pick(g).name] : [])]),
        rules: ['Blades only. Grenades only if you rolled one.', 'Sneak up: hits from behind count double for bragging.'],
      }
    },
  },
  {
    id: 'grenadier',
    title: 'Grenadier',
    hard: false,
    fits: (c) => thrown(c).length > 0 && melee(c).length > 0,
    make: (c) => ({
      blurb: 'Grenades and a melee weapon. No guns.',
      kit: each(c, () => [...new Set([c.pick(thrown(c)).name, c.pick(thrown(c)).name])].concat(c.pick(melee(c)).name)),
      rules: ['No guns.', 'Throw first, ask later. Pick up every grenade you see.'],
    }),
  },
  {
    id: 'tour',
    title: 'Tour guide',
    hard: false,
    fits: (c) => places(c.atlas).length >= 4,
    make: (c) => {
      const stops = tour(c, 3)
      const out = farBalloon(c, stops[stops.length - 1] ?? null)
      return {
        blurb: `Go to ${stops.map((s) => s.label).join(', then ')}, in that order, then out${out ? ` at ${out.label}` : ''}.`,
        kit: [],
        rules: ['Visit each place in order before you leave.', 'Fight only when someone is in the way.', ...(out ? [`Leave at ${out.label}, no other balloon.`] : [])],
        stops,
        out,
      }
    },
  },
  {
    id: 'big-swing',
    title: 'Big swing',
    hard: false,
    fits: (c) => twoHanded(c).length > 0,
    make: (c) => ({
      blurb: 'A two-handed melee weapon each. No guns.',
      kit: each(c, () => [c.pick(twoHanded(c)).name]),
      rules: ['No guns.', 'Heavy attacks only on the first swing of a fight.'],
    }),
  },
  {
    id: 'bargain',
    title: 'Bargain bin',
    hard: false,
    fits: (c) => guns(c).length > 0 && melee(c).length > 0,
    make: (c) => {
      const g = [...guns(c)].sort(cheap)[0]!
      const m = [...melee(c)].sort(cheap)[0]!
      return {
        blurb: `The cheapest gun and melee weapon you own: the ${g.name} and the ${m.name}.`,
        kit: each(c, () => [g.name, m.name]),
        rules: ['Keep your good kit in the stash.', 'Come out with more than you went in with.'],
      }
    },
  },
  {
    id: 'five-rounds',
    title: 'Five rounds',
    hard: false,
    fits: (c) => guns(c).length > 0 && melee(c).length > 0,
    make: (c) => ({
      blurb: 'One gun with five rounds, and a melee weapon.',
      kit: each(c, () => [c.pick(guns(c)).name, c.pick(melee(c)).name]),
      rules: ['Take in five rounds. Ammo you find counts.', 'Make each shot count; melee for the rest.'],
    }),
  },
  {
    id: 'swap-meet',
    title: 'Swap meet',
    hard: false,
    fits: (c) => !!worstBlade(c),
    make: (c) => {
      const b = worstBlade(c)!
      return {
        blurb: `Go in with only the ${b.name}. Fight with whatever you find.`,
        kit: each(c, () => [b.name]),
        rules: ['Use only weapons you find in this raid (and the one you came with).', 'Swap up whenever you can.'],
      }
    },
  },
  {
    id: 'treasure',
    title: 'Treasure run',
    hard: false,
    fits: () => true,
    make: (c) => {
      const n = 6 + Math.floor(c.r() * 5)
      return {
        blurb: `Open ${n} containers, then get out. Any kit.`,
        kit: [],
        rules: [`Open ${n} containers before you head for a balloon.`, 'Walk away from fights you can walk away from.'],
      }
    },
  },
  {
    id: 'matching',
    title: 'Matching outfits',
    hard: false,
    fits: (c) => c.people.length > 1 && guns(c).length > 0 && melee(c).length > 0,
    make: (c) => {
      const g = c.pick(guns(c)).name
      const m = c.pick(melee(c)).name
      return {
        blurb: `The whole squad takes the ${g} and the ${m}.`,
        kit: each(c, () => [g, m]),
        rules: ['Same kit for everyone. Stick together.'],
      }
    },
  },
  // The hard ones.
  {
    id: 'no-shooting',
    title: 'No shooting',
    hard: true,
    fits: (c) => melee(c).length > 0,
    make: (c) => ({
      blurb: 'One melee weapon each. No guns, no grenades.',
      kit: each(c, () => [c.pick(melee(c)).name]),
      rules: ['No firearms and no grenades, even ones you find.', 'Get out with at least one thing worth selling.'],
    }),
  },
  {
    id: 'worst-blade',
    title: 'Worst blade only',
    hard: true,
    fits: (c) => !!worstBlade(c),
    make: (c) => {
      const b = worstBlade(c)!
      return {
        blurb: `The ${b.name} and nothing else. Light armour only.`,
        kit: each(c, () => [b.name]),
        rules: [`Only the ${b.name}.`, 'Leather armour at most.'],
      }
    },
  },
  {
    id: 'dry-feet',
    title: 'Dry feet',
    hard: true,
    fits: () => true,
    make: () => ({
      blurb: 'You cannot touch water. Any kit.',
      kit: [],
      rules: ['No swimming and no wading: bridges and dry ground only.', 'Touch water and the run is lost (finish it anyway).'],
    }),
  },
  {
    id: 'bare-bones',
    title: 'Bare bones',
    hard: true,
    fits: (c) => melee(c).length > 0,
    make: (c) => {
      const p = pistols(c)
      return {
        blurb: `No armour. One melee weapon${p.length ? ' and one pistol' : ''}.`,
        kit: each(c, () => [c.pick(melee(c)).name, ...(p.length ? [c.pick(p).name] : [])]),
        rules: ['No armour, not even what you find.'],
      }
    },
  },
  {
    id: 'no-heal',
    title: 'Iron stomach',
    hard: true,
    fits: (c) => guns(c).length > 0 || melee(c).length > 0,
    make: (c) => ({
      blurb: 'No healing items. Any one weapon you own, picked at random.',
      kit: each(c, () => [c.pick(c.pool.filter((a) => a.kind !== 'thrown')).name]),
      rules: ['Bandages and medicine stay in the stash. Food you find is fine.'],
    }),
  },
  {
    id: 'long-way',
    title: 'Long way home',
    hard: true,
    fits: (c) => !!c.atlas && balloons(c.atlas).length > 1,
    make: (c) => {
      const out = farBalloon(c, null)
      return {
        blurb: `Leave at ${out?.label ?? 'the balloon furthest from where you start'}, and only there.`,
        kit: [],
        rules: [`Only ${out?.label ?? 'the furthest balloon'}. If it is down, wait or die trying.`],
        out,
      }
    },
  },
  {
    id: 'boss',
    title: 'Boss hunt',
    hard: true,
    fits: (c) => !!c.atlas && mapBriefing(c.map, c.atlas, []).bosses.length > 0 && melee(c).length > 0,
    make: (c) => {
      const b = c.pick(mapBriefing(c.map, c.atlas, []).bosses)
      const spot = c.atlas!.spots.find((s) => s.c === 'boss' && !s.u && s.n.toLowerCase().includes(b.name.toLowerCase()))
      return {
        blurb: `Kill ${b.name}${b.near ? ` near ${b.near}` : ''} with melee only.`,
        kit: each(c, () => [c.pick(melee(c)).name]),
        rules: [`${b.name} goes down before you leave.`, 'Melee only on the boss.', ...(b.tip ? [`Tip: ${b.tip}`] : [])],
        stops: spot ? [{ label: b.name, x: spot.x, y: spot.y }] : [],
      }
    },
  },
]

/** A twist on top, for some of the fun ones. */
const TWISTS = [
  'Crouch-walk through every town.',
  'Loot every container you pass, however small.',
  'Only loot chests, not bodies.',
  'Eat only what you find in the raid.',
  'Leave by the balloon furthest from where you came in.',
  'You cannot touch water.',
  'Bring out one thing that is no use to anyone, as a trophy.',
]

export const CHALLENGE_IDS = TEMPLATES.map((t) => t.id)

/** Roll a challenge for the next raid. */
export function rollChallenge(inp: ChallengeInput): Challenge {
  const r = rng(inp.seed)
  const own = yourArms(inp.have)
  // Too little to roll from (no gun and no melee weapon): roll from every weapon in the game, and say so.
  const fromStash = own.some(isGun) || own.some((a) => a.kind === 'melee')
  const pool = fromStash ? own : arsenal()
  const ctx: Ctx = { r, pool, people: inp.people.length ? inp.people : ['You'], atlas: inp.atlas, map: inp.map, pick: <T,>(l: readonly T[]) => l[Math.floor(r() * l.length)]! }
  const hard = inp.mode === 'hard' ? true : inp.mode === 'fun' ? false : r() < 0.3
  const can = TEMPLATES.filter((t) => t.hard === hard && t.id !== inp.not && t.fits(ctx))
  const list = can.length ? can : TEMPLATES.filter((t) => t.id !== inp.not && t.fits(ctx))
  const t = ctx.pick(list.length ? list : TEMPLATES.filter((x) => x.id === 'treasure'))
  const m = t.make(ctx)
  const rules = [...m.rules]
  // Some fun ones get a twist (not one that repeats a rule already there).
  if (!t.hard && r() < 0.5) {
    const twist = ctx.pick(TWISTS.filter((x) => !(m.out && /balloon/.test(x))))
    if (!rules.includes(twist)) rules.push(`Twist: ${twist}`)
  }
  const stops = (m.stops ?? []).map((s) => ({ ...s, label: s.label || (inp.atlas ? (nearestLocation(inp.atlas, s)?.n ?? 'Here') : 'Here') }))
  return { id: t.id, title: t.title, hard: t.hard, blurb: m.blurb, kit: m.kit, rules, stops, out: m.out ?? null, fromStash, seed: inp.seed >>> 0 }
}

/** The challenge in a few sentences (for the Companion). */
export function challengeText(c: Challenge): string {
  const kit = c.kit.length ? ` ${c.kit.map((k) => `${k.who}: ${k.take.join(' and ')}`).join('. ')}.` : ''
  return `${c.hard ? 'Hard' : 'Fun'} challenge, ${c.title}. ${c.blurb}${kit} Rules: ${c.rules.join(' ')}${c.fromStash ? '' : ' (Rolled from every weapon in the game: tell me what is in your stash to roll from yours.)'}`
}

/** How your challenges went: tried, beaten, and by name. */
export function challengeStats(list: readonly { readonly challenge?: { readonly title: string; readonly done?: boolean } }[]) {
  const tried = list.filter((e) => e.challenge)
  const beaten = tried.filter((e) => e.challenge!.done === true)
  const by = new Map<string, { tried: number; beaten: number }>()
  for (const e of tried) {
    const b = by.get(e.challenge!.title) ?? { tried: 0, beaten: 0 }
    b.tried++
    if (e.challenge!.done) b.beaten++
    by.set(e.challenge!.title, b)
  }
  return { tried: tried.length, beaten: beaten.length, byTitle: [...by].map(([title, v]) => ({ title, ...v })).sort((a, b) => b.tried - a.tried) }
}
