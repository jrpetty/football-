// HUNGER challenge mode (off unless the player turns it on): a random kit and a few house rules for the next raid,
// drawn from what the player owns (their stash and the guns they take in), so a roll is a kit they can take.
// Mostly fun ones (Roulette, Duellist, Knife party, Tour guide), some hard ones (No shooting, Pricker only, Dry feet).
// The rules are the player's own to keep: nothing here watches the game.

import { WEAPONS } from './data.ts'
import { CATALOGUE } from './catalogue.ts'
import { ATLAS_MAPS, type Atlas, nearestLocation } from './atlas.ts'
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
  /** A game mode (a way to play the raid, with a goal) rather than a kit challenge. */
  readonly game: boolean
  /** What counts as beating it; the app checks it from what you count and say, where it can. */
  readonly goal: Goal | null
}

/**
 * What beating a game mode takes. The app knows some of it from what you tell it: kills said or counted, the haul
 * you count, quests ticked, the raid timer, got out or died. 'count' is a tally you keep ("chased", or +1);
 * 'ask' is asked after the raid.
 */
export type Goal =
  | { readonly kind: 'count'; readonly n: number; readonly what: string; readonly words: readonly string[]; readonly out: boolean }
  | { readonly kind: 'kills'; readonly n: number; readonly out: boolean }
  | { readonly kind: 'nokills' }
  | { readonly kind: 'worth'; readonly copper: number }
  | { readonly kind: 'items'; readonly items: readonly { readonly item: string; readonly n: number }[] }
  | { readonly kind: 'quests'; readonly n: number }
  | { readonly kind: 'fast'; readonly min: number }
  | { readonly kind: 'late'; readonly min: number }
  | { readonly kind: 'ask' }

/** 'guns' rolls only the gun-only kits. */
export type ChallengeMode = 'fun' | 'hard' | 'any' | 'game' | 'guns'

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
  /** A game mode picked by name (mode 'game'). */
  readonly pick?: string
  /** How many quests you are on (Quest sprint needs two). */
  readonly quests?: number
  /** Your own name, as your squad types it: so "who is the VIP" comes out the same on each of your PCs. */
  readonly me?: string
}

interface Ctx {
  /** The shared draws: numbers, places, who. The same for everyone with the same seed, whatever they own. */
  readonly r: () => number
  readonly pool: readonly Arm[]
  readonly people: readonly string[]
  readonly atlas: Atlas | null
  readonly map: string
  readonly quests: number
  /** One of a list by the shared draws (places, numbers). */
  pick<T>(list: readonly T[]): T
  /** One of a list from your own stash: its own draws, so what you own never changes the rules or the numbers. */
  kit<T>(list: readonly T[]): T
  /** One of the squad, the same one on each of your PCs when you have typed each other's names. */
  who(): string
}
interface Template {
  readonly id: string
  readonly title: string
  readonly hard: boolean
  readonly game?: true
  readonly fits: (c: Ctx) => boolean
  readonly make: (c: Ctx) => { blurb: string; kit: Challenge['kit']; rules: string[]; stops?: Stop[]; out?: Stop | null; goal?: Goal }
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

const FIRST_KITS: readonly Template[] = [
  {
    id: 'roulette',
    title: 'Roulette',
    hard: false,
    fits: (c) => guns(c).length > 0 && melee(c).length > 0,
    make: (c) => ({
      blurb: 'One gun and one melee weapon each, picked at random from what you own.',
      kit: each(c, () => [c.kit(guns(c)).name, c.kit(melee(c)).name]),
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
      kit: each(c, () => [c.kit(pistols(c)).name, c.kit(melee(c).filter((a) => a.hands !== 2)).name]),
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
        kit: each(c, () => [b.name, ...(g.length ? [c.kit(g).name] : [])]),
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
      kit: each(c, () => [...new Set([c.kit(thrown(c)).name, c.kit(thrown(c)).name])].concat(c.kit(melee(c)).name)),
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
      kit: each(c, () => [c.kit(twoHanded(c)).name]),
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
      kit: each(c, () => [c.kit(guns(c)).name, c.kit(melee(c)).name]),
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
      const g = c.kit(guns(c)).name
      const m = c.kit(melee(c)).name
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
      kit: each(c, () => [c.kit(melee(c)).name]),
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
        kit: each(c, () => [c.kit(melee(c)).name, ...(p.length ? [c.kit(p).name] : [])]),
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
      kit: each(c, () => [c.kit(c.pool.filter((a) => a.kind !== 'thrown')).name]),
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
        kit: each(c, () => [c.kit(melee(c)).name]),
        rules: [`${b.name} goes down before you leave.`, 'Melee only on the boss.', ...(b.tip ? [`Tip: ${b.tip}`] : [])],
        stops: spot ? [{ label: b.name, x: spot.x, y: spot.y }] : [],
      }
    },
  },
]

/** Gun-only kits. Added after the first challenge codes, so they sit at the end of the code order (LATER). */
const LATER_KITS: readonly Template[] = [
  {
    id: 'one-gun',
    title: 'One gun',
    hard: false,
    fits: (c) => guns(c).length > 0,
    make: (c) => ({
      blurb: 'One gun each, picked at random from what you own. Nothing else to fight with.',
      kit: each(c, () => [c.kit(guns(c)).name]),
      rules: ['Gun only: no melee weapon, no grenades.', 'Out of ammo means running, not swinging.', 'Guns you find go in the bag, not in your hands.'],
    }),
  },
  {
    id: 'pistols-only',
    title: 'Pistols only',
    hard: false,
    fits: (c) => pistols(c).length > 0,
    make: (c) => ({
      blurb: 'A pistol each from what you own. No long guns, no blades.',
      kit: each(c, () => [c.kit(pistols(c)).name]),
      rules: ['Pistols only, even for infected.', 'No melee weapon, no grenades.', 'A pistol you find may replace yours; a rifle may not.'],
    }),
  },
  {
    id: 'long-guns',
    title: 'Long guns only',
    hard: false,
    fits: (c) => c.pool.some((a) => a.kind === 'rifle'),
    make: (c) => ({
      blurb: 'A rifle each from what you own, and nothing for close work.',
      kit: each(c, () => [c.kit(c.pool.filter((a) => a.kind === 'rifle')).name]),
      rules: ['Rifle only: no pistol, no melee weapon, no grenades.', 'Keep your distance: every fight is a long one.'],
    }),
  },
  {
    id: 'budget-gun',
    title: 'Budget gun',
    hard: true,
    fits: (c) => guns(c).length > 0,
    make: (c) => {
      const g = [...guns(c)].sort(cheap)[0]!
      return {
        blurb: `Everyone takes the ${g.name}: the cheapest gun you own. Gun only.`,
        kit: each(c, () => [g.name]),
        rules: ['Only that gun, all raid. No melee weapon, no grenades.', 'A better gun you find goes in the bag until you are out.'],
      }
    },
  },
]

const TEMPLATES: readonly Template[] = [...FIRST_KITS, ...LATER_KITS]
const GUN_ONLY: readonly string[] = LATER_KITS.map((t) => t.id)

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


/** Things to bring out for a scavenger hunt: common finds from containers (food, materials, medicine, valuables). */
let huntPool: string[] | null = null
function scavengeable(): string[] {
  huntPool ??= CATALOGUE.filter((c) => ['food', 'material', 'medicine', 'valuable'].includes(c.category) && /Containers:/.test(c.where ?? '') && !/may not be obtainable/i.test(c.where ?? '') && tierOf(c.rarity) <= 1).map((c) => c.name)
  return huntPool
}

/**
 * Game modes: ways to play a raid, built on how HUNGER works. Gunfire alerts the whole map; red smoke (Deadsmoke)
 * marks a rival party at a balloon; the last balloon starts a 10-minute countdown; noise draws the infected; Bloats
 * burst; a well-timed block parries and stuns; voice is proximity chat; the first balloon lands some minutes in.
 */
const GAME_MODES: readonly Template[] = [
  {
    id: 'shot-chaser',
    title: 'Shot chaser',
    hard: false,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Gunfire alerts the whole map. Go to every shot you hear.',
      kit: [],
      rules: ['Hear a shot, head for it, however far. No ignoring one.', 'Say "chased" when you get there (or press +1).', 'Chase three, then get out if you can.'],
      goal: { kind: 'count', n: 3, what: 'shots chased', words: ['chased', 'got there', 'at the shots', 'found the shooter'], out: false },
    }),
  },
  {
    id: 'smoke-diver',
    title: 'Deadsmoke diver',
    hard: true,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Red smoke at a balloon means another party is in the zone. Go in, not away.',
      kit: [],
      rules: ['See red smoke: go to that balloon.', 'Say "dived" when you are in the zone with them.', 'Get out by a smoking balloon.'],
      goal: { kind: 'count', n: 1, what: 'smoke dives', words: ['dived', 'in the smoke', 'at the smoke'], out: true },
    }),
  },
  {
    id: 'last-balloon',
    title: 'Last balloon',
    hard: true,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Stay until the final countdown. Leave with under three minutes on the clock.',
      kit: [],
      rules: ['Start the raid timer (say "30 minutes left" or press Start raid).', 'Ignore the early balloons.', 'Get out with three minutes or less left.'],
      goal: { kind: 'late', min: 3 },
    }),
  },
  {
    id: 'speedrun',
    title: 'Speedrun',
    hard: false,
    game: true,
    fits: () => true,
    make: (c) => {
      const min = c.pick([10, 12, 15])
      return {
        blurb: `Out on an early balloon: within ${min} minutes of the start.`,
        kit: [],
        rules: ['Press Start raid as you land.', 'Loot on the way, never off it.', `Out within ${min} minutes.`],
        goal: { kind: 'fast', min },
      }
    },
  },
  {
    id: 'ghost',
    title: 'Ghost',
    hard: false,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Nobody knows you were there. No player kills, no gunfire, out with loot.',
      kit: [],
      rules: ['No gun fired: a shot tells the whole map.', 'Walk, do not sprint, near anyone.', 'No player kills. Get out.'],
      goal: { kind: 'nokills' },
    }),
  },
  {
    id: 'hoarder',
    title: 'Hoarder',
    hard: false,
    game: true,
    fits: () => true,
    make: (c) => {
      const copper = c.pick([300, 500, 800])
      return {
        blurb: `Bring out about ${copper >= 100 ? `${copper / 100} silver` : `${copper} copper`} of loot.`,
        kit: [],
        rules: ['Count what you pick up (+1 in Next up, or say "picked up 2 flour").', 'Fill the bag, then go.'],
        goal: { kind: 'worth', copper },
      }
    },
  },
  {
    id: 'scavenger',
    title: 'Scavenger hunt',
    hard: false,
    game: true,
    fits: () => scavengeable().length >= 3,
    make: (c) => {
      const pool = [...scavengeable()]
      const items: { item: string; n: number }[] = []
      while (items.length < 3 && pool.length) items.push({ item: pool.splice(Math.floor(c.r() * pool.length), 1)[0]!, n: 1 })
      return {
        blurb: `Bring out ${items.map((x) => x.item).join(', ')}.`,
        kit: [],
        rules: ['Find each one and count it (+1, or say "picked up a …").', 'All three out alive.'],
        goal: { kind: 'items', items },
      }
    },
  },
  {
    id: 'quest-sprint',
    title: 'Quest sprint',
    hard: false,
    game: true,
    fits: (c) => c.quests >= 2,
    make: () => ({
      blurb: 'Two of your quests in one raid, then out.',
      kit: [],
      rules: ['Plan my raid first.', 'Tick each quest as you finish it.', 'Quest progress counts only if you get out.'],
      goal: { kind: 'quests', n: 2 },
    }),
  },
  {
    id: 'bounty',
    title: 'Bounty hunter',
    hard: true,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Take down a player, then get out alive.',
      kit: [],
      rules: ['Hunt a party: follow the shots.', 'Say "got a kill" when you do.', 'Then get out.'],
      goal: { kind: 'kills', n: 1, out: true },
    }),
  },
  {
    id: 'puppet-master',
    title: 'Puppet master',
    hard: false,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Noise draws the infected. Lead a crowd of them onto another party.',
      kit: [],
      rules: ['Make noise near a group of infected, then run them at a rival party.', 'Say "lured" when it works.'],
      goal: { kind: 'count', n: 1, what: 'lures', words: ['lured', 'lured them'], out: false },
    }),
  },
  {
    id: 'parry-king',
    title: 'Parry king',
    hard: false,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'A well-timed block parries and stuns. Open every melee fight with one.',
      kit: [],
      rules: ['Each infected you kill starts with a parry.', 'Never block on an empty melee bar.', 'Say "parried" for each parry kill.'],
      goal: { kind: 'count', n: 3, what: 'parry kills', words: ['parried', 'parry kill'], out: false },
    }),
  },
  {
    id: 'bloat-bowling',
    title: 'Bloat bowling',
    hard: false,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Bloats burst. Pop them in the middle of a crowd.',
      kit: [],
      rules: ['Shoot or strike Bloats only when other infected are next to them.', 'Keep your distance: the burst poisons. Take an antidote.', 'Say "popped" for each one.'],
      goal: { kind: 'count', n: 2, what: 'Bloats popped', words: ['popped', 'bowled'], out: false },
    }),
  },
  {
    id: 'diplomat',
    title: 'Diplomat',
    hard: false,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Voice is proximity chat. Talk to every party you meet before anything else.',
      kit: [],
      rules: ['Hello first, every time.', 'Shoot only if they shoot first.', 'Say "talked" for each party you talked to.'],
      goal: { kind: 'count', n: 1, what: 'parties talked to', words: ['talked', 'said hi', 'made friends'], out: false },
    }),
  },
  {
    id: 'trap-dodger',
    title: 'Trap dodger',
    hard: true,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'Traps sit at fixed spots (Sombre Forest has the most). Set none off.',
      kit: [],
      rules: ['Set off a trap and the run is lost.', 'Mark each trap you spot on the map.', 'Get out.'],
      goal: { kind: 'ask' },
    }),
  },
  {
    id: 'vip',
    title: 'VIP escort',
    hard: false,
    game: true,
    fits: (c) => c.people.length > 1,
    make: (c) => {
      const vip = c.who()
      const blade = worstBlade(c)
      return {
        blurb: `${vip === 'You' ? 'You are' : `${vip} is`} the VIP: carries the loot, barely armed. Everyone else keeps them alive.`,
        kit: blade ? [{ who: vip, take: [blade.name] }] : [],
        rules: [`${vip} carries all the loot and fights with nothing better${blade ? ` than the ${blade.name}` : ''}.`, `${vip} must get out. If ${vip === 'You' ? 'you die' : `${vip} dies`}, the run is lost.`],
        goal: { kind: 'ask' },
      }
    },
  },
  {
    id: 'lone-wolves',
    title: 'Lone wolves',
    hard: true,
    game: true,
    fits: (c) => c.people.length > 1 && !!c.atlas && balloons(c.atlas).length > 0,
    make: (c) => {
      const b = c.pick(balloons(c.atlas!))
      return {
        blurb: `Split up at the start, no talking, meet at ${b.label}.`,
        kit: [],
        rules: ['Go separate ways from the spawn.', 'No voice until you meet again.', `Everyone out at ${b.label}.`],
        out: { label: b.label, x: b.spot.x, y: b.spot.y },
        goal: { kind: 'ask' },
      }
    },
  },
  {
    id: 'hide-seek',
    title: 'Hide and seek',
    hard: false,
    game: true,
    fits: (c) => c.people.length > 1 && places(c.atlas).length > 0,
    make: (c) => {
      const p = c.pick(places(c.atlas))
      const hider = c.who()
      return {
        blurb: `${hider === 'You' ? 'You hide' : `${hider} hides`} within 100 m of ${p.n}; the rest have five minutes to find ${hider === 'You' ? 'you' : 'them'}.`,
        kit: [],
        rules: [`${hider === 'You' ? 'You go' : `${hider} goes`} to ${p.n} first and ${hider === 'You' ? 'hide' : 'hides'}.`, 'Seekers count to sixty, then search. Five minutes.', 'Say "found" when found.'],
        stops: [{ label: p.n, x: p.x, y: p.y }],
        goal: { kind: 'count', n: 1, what: 'found', words: ['found', 'found them', 'found you'], out: false },
      }
    },
  },
  {
    id: 'exterminator',
    title: 'Exterminator',
    hard: false,
    game: true,
    fits: () => true,
    make: (c) => {
      const n = 10 + 5 * Math.floor(c.r() * 3)
      return {
        blurb: `Kill as many infected as you can. ${n} beats it; every one after that is score.`,
        kit: [],
        rules: ['Every infected counts, whatever you kill it with.', 'Gunfire brings more of them, and players: that is the game.', 'Say "zombie" for each kill ("three zombies" for three), or press +1.'],
        goal: { kind: 'count', n, what: 'infected killed', words: ['zombie', 'zombies', 'infected', 'zombie down', 'another one'], out: false },
      }
    },
  },
  {
    id: 'no-survivors',
    title: 'Every zombie in sight',
    hard: true,
    game: true,
    fits: () => true,
    make: () => ({
      blurb: 'If you can see an infected, it dies before you move on. No sneaking past, no leaving one behind.',
      kit: [],
      rules: ['Every infected you see must die before you loot, heal or leave.', 'Running from one you have seen ends the challenge.', 'Say "zombie" for each kill; get out to keep the score.'],
      goal: { kind: 'count', n: 12, what: 'infected cleared', words: ['zombie', 'zombies', 'infected', 'cleared', 'another one'], out: true },
    }),
  },
]

export const GAME_MODE_LIST: readonly { readonly id: string; readonly title: string; readonly hard: boolean; readonly squad: boolean }[] = GAME_MODES.map((t) => ({ id: t.id, title: t.title, hard: t.hard, squad: ['vip', 'lone-wolves', 'hide-seek'].includes(t.id) }))

/** The gun-only kits, to pick one by name. */
export const GUN_ONLY_LIST: readonly { readonly id: string; readonly title: string; readonly hard: boolean }[] = LATER_KITS.map((t) => ({ id: t.id, title: t.title, hard: t.hard }))

export const CHALLENGE_IDS = [...TEMPLATES, ...GAME_MODES].map((t) => t.id)

/** Every challenge and game mode by name (the board, and messages about a code). */
export const CHALLENGE_LIST: readonly { readonly id: string; readonly title: string; readonly hard: boolean; readonly game: boolean }[] = [...TEMPLATES, ...GAME_MODES].map((t) => ({ id: t.id, title: t.title, hard: t.hard, game: !!t.game }))

/** Roll a challenge for the next raid. */
export function rollChallenge(inp: ChallengeInput): Challenge {
  // Three sets of draws from one seed, so a challenge read back from its code is the one its sender saw:
  // which challenge (not needed when it is named), its numbers and places, and the kit from your own stash.
  const seed = inp.seed >>> 0
  const sel = rng((seed ^ 0x9e3779b9) >>> 0)
  const r = rng(seed)
  const kitR = rng((seed ^ 0x85ebca6b) >>> 0)
  const tw = rng((seed ^ 0xc2b2ae35) >>> 0)
  const own = yourArms(inp.have)
  const people = inp.people.length ? inp.people : ['You']
  // The squad by name, in a fixed order: "You" stands for your own name when you have given it.
  const me = (inp.me ?? '').trim()
  const roster = me ? [me, ...people.slice(1)].sort((a, z) => a.toLowerCase().localeCompare(z.toLowerCase())) : people
  const at = <T,>(draw: () => number, l: readonly T[]) => l[Math.floor(draw() * l.length)]!
  const ctxFor = (pool: readonly Arm[]): Ctx => ({
    r,
    pool,
    people,
    atlas: inp.atlas,
    map: inp.map,
    quests: inp.quests ?? 0,
    pick: (l) => at(r, l),
    kit: (l) => at(kitR, l),
    who: () => {
      const name = at(r, roster)
      return me && name === me ? 'You' : name
    },
  })
  // Too little to roll from (no gun and no melee weapon): roll from every weapon in the game, and say so.
  // A gun-only kit with no gun in the stash is rolled from every gun in the game instead.
  const gunOnly = inp.mode === 'guns' || GUN_ONLY.includes(inp.pick ?? '')
  let fromStash = gunOnly ? own.some(isGun) : own.some(isGun) || own.some((a) => a.kind === 'melee')
  let ctx = ctxFor(fromStash ? own : arsenal())
  const named = inp.pick ? (inp.mode === 'game' ? GAME_MODES : TEMPLATES).find((x) => x.id === inp.pick) : undefined
  let t: Template | undefined
  if (named?.fits(ctx)) t = named
  else if (named && !named.game && fromStash) {
    // A kit named by a code or a button that your stash cannot make (no pistol for Pistols only): the same
    // challenge, rolled from every weapon in the game, and marked as such.
    // (Then from the weapons the data is unsure can be had yet, such as grenades: a code still means the same thing.)
    for (const pool of [arsenal(), arms().all]) {
      const wide = ctxFor(pool)
      if (!named.fits(wide)) continue
      t = named
      ctx = wide
      fromStash = false
      break
    }
  }
  if (!t) {
    if (inp.mode === 'game') {
      const can = GAME_MODES.filter((g) => g.id !== inp.not && g.fits(ctx))
      t = at(sel, can.length ? can : GAME_MODES.filter((g) => g.id === 'shot-chaser'))
    } else if (inp.mode === 'guns') {
      const can = LATER_KITS.filter((x) => x.id !== inp.not && x.fits(ctx))
      t = at(sel, can.length ? can : LATER_KITS.filter((x) => x.id === 'one-gun'))
    } else {
      const hard = inp.mode === 'hard' ? true : inp.mode === 'fun' ? false : sel() < 0.3
      const can = TEMPLATES.filter((x) => x.hard === hard && x.id !== inp.not && x.fits(ctx))
      const list = can.length ? can : TEMPLATES.filter((x) => x.id !== inp.not && x.fits(ctx))
      t = at(sel, list.length ? list : TEMPLATES.filter((x) => x.id === 'treasure'))
    }
  }
  const m = t.make(ctx)
  const rules = [...m.rules]
  // Some fun kit challenges get a twist (drawn apart from the kit, so the squad gets the same one; left off when
  // it would clash with the way out).
  if (!t.game && !t.hard && tw() < 0.5) {
    const twist = at(tw, TWISTS)
    if (!(m.out && /balloon/.test(twist)) && !rules.includes(twist)) rules.push(`Twist: ${twist}`)
  }
  const stops = (m.stops ?? []).map((s) => ({ ...s, label: s.label || (inp.atlas ? (nearestLocation(inp.atlas, s)?.n ?? 'Here') : 'Here') }))
  return { id: t.id, title: t.title, hard: t.hard, blurb: m.blurb, kit: m.kit, rules, stops, out: m.out ?? null, fromStash, seed, game: !!t.game, goal: m.goal ?? null }
}

/** Where a goal stands: what you have told the app so far, and the raid's end (out is null until it ends). */
export interface GoalState {
  readonly count: number
  /** Player kills by all of you. */
  readonly kills: number
  /** The haul (counted) and its worth in copper. */
  readonly haul: Readonly<Record<string, number>>
  readonly worth: number
  readonly quests: number
  /** Minutes since the raid timer started, and left on it (null without it). */
  readonly minIn: number | null
  readonly minLeft: number | null
  readonly out: boolean | null
}

const money = (c: number) => (c >= 100 ? `${Math.floor(c / 100)} silver${c % 100 ? ` ${c % 100} copper` : ''}` : `${c} copper`)

/** How a goal stands now ("Shots chased: 2 of 3"), and, once the raid is over, whether it was met (null: ask). */
export function goalCheck(g: Goal, s: GoalState): { readonly done: boolean | null; readonly line: string } {
  const ended = s.out !== null
  const alive = s.out === true
  switch (g.kind) {
    case 'count': {
      const met = s.count >= g.n
      return { done: ended ? met && (!g.out || alive) : null, line: `${g.what.charAt(0).toUpperCase()}${g.what.slice(1)}: ${s.count} of ${g.n}${g.out ? ', then out' : ''}.` }
    }
    case 'kills':
      return { done: ended ? s.kills >= g.n && (!g.out || alive) : null, line: `Player kills: ${s.kills} of ${g.n}${g.out ? ', then out' : ''}.` }
    case 'nokills':
      return { done: ended ? s.kills === 0 && alive : null, line: s.kills ? `${s.kills} player ${s.kills === 1 ? 'kill' : 'kills'}: not a ghost any more.` : 'No player kills so far.' }
    case 'worth':
      return { done: ended ? alive && s.worth >= g.copper : null, line: `Carrying about ${money(Math.round(s.worth))} of ${money(g.copper)}.` }
    case 'items': {
      const got = g.items.filter((x) => (s.haul[x.item] ?? 0) >= x.n)
      return { done: ended ? alive && got.length === g.items.length : null, line: `Found ${got.length} of ${g.items.length}${got.length < g.items.length ? `: still ${g.items.filter((x) => !got.includes(x)).map((x) => x.item).join(', ')}` : ''}.` }
    }
    case 'quests':
      return { done: ended ? alive && s.quests >= g.n : null, line: `Quests ticked: ${s.quests} of ${g.n}.` }
    case 'fast':
      if (s.minIn === null) return { done: null, line: `Out within ${g.min} minutes (start the raid timer to time it).` }
      return { done: ended ? alive && s.minIn <= g.min : null, line: `${Math.floor(s.minIn)} of ${g.min} minutes gone.` }
    case 'late':
      if (s.minLeft === null) return { done: null, line: `Out with ${g.min} minutes or less left (start the raid timer).` }
      return { done: ended ? alive && s.minLeft <= g.min : null, line: s.minLeft > g.min ? `${Math.ceil(s.minLeft)} minutes left: wait for the last ${g.min}.` : 'In the last minutes: go now.' }
    default:
      return { done: null, line: '' }
  }
}

/** Words said in the raid that add one to a 'count' goal ("chased", "parried"), or null. */
export function tallySaid(q: string, g: Goal | null): number | null {
  if (!g || g.kind !== 'count') return null
  const t = q.toLowerCase().replace(/[.!?,]+/g, ' ').replace(/\s+/g, ' ').trim()
  if (/^(tally|plus one|\+1|one more)$/.test(t)) return 1
  // Only a short call-out counts, with the word at its heart: "zombie", "three zombies", "killed 12 infected",
  // "seven zombies down", "chased two". A sentence that merely mentions the word ("no zombies here", "there are
  // three zombies by the church") is left for the coach to answer.
  if (t.split(' ').length > 6) return null
  const NUM = '(\\d{1,2}|a|an|one|another|two|three|four|five|six|seven|eight|nine|ten)'
  const LEAD = "(?:(?:i|we) )?(?:(?:just|have|'ve) )?(?:(?:killed|got|dropped|shot|cleared|popped|downed|did|made|that's|thats) )?"
  const TAIL = '(?: (?:down|dead|killed|cleared|gone|done|more|again))?'
  const value = (w: string | undefined): number => {
    if (!w || w === 'a' || w === 'an' || w === 'one' || w === 'another') return 1
    if (/^\d+$/.test(w)) return Math.min(20, Math.max(1, Number(w)))
    return ['two', 'three', 'four', 'five', 'six', 'seven', 'eight', 'nine', 'ten'].indexOf(w) + 2
  }
  for (const w of g.words) {
    const word = w.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
    const m = new RegExp(`^${LEAD}(?:${NUM} )?(?:more )?${word}(?: ${NUM})?${TAIL}$`).exec(t)
    if (m) return value(m[1] ?? m[2])
  }
  return null
}

/** The challenge in a few sentences (for the Companion). */
export function challengeText(c: Challenge): string {
  const kit = c.kit.length ? ` ${c.kit.map((k) => `${k.who}: ${k.take.join(' and ')}`).join('. ')}.` : ''
  if (c.game) return `Game mode, ${c.title}${c.hard ? ' (hard)' : ''}. ${c.blurb}${kit} Rules: ${c.rules.join(' ')}`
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

// --- Challenge codes -----------------------------------------------------------------------------------
// A short code carries one challenge or game mode (which one, its seed and the map), so a squad, or anyone,
// gets the same one: the same rules, stops, goal and numbers. Kits still come from each person's own stash.

/** The order behind challenge codes. It must never change: new challenges go at the end (LATER), wherever they sit in the lists. */
const LATER = ['one-gun', 'pistols-only', 'long-guns', 'budget-gun', 'exterminator', 'no-survivors']
const ALL = () => {
  const all = [...TEMPLATES, ...GAME_MODES]
  return [...all.filter((t) => !LATER.includes(t.id)), ...LATER.map((id) => all.find((t) => t.id === id)!)]
}
const B32 = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'

export interface ChallengeCode {
  readonly id: string
  readonly game: boolean
  readonly seed: number
  /** The map it was rolled for (stops and balloons are on it), or null. */
  readonly map: string | null
}

function check(bytes: readonly number[]): number {
  let c = 0x5a
  for (const b of bytes) c = ((c * 31) ^ b) & 0xff
  return c
}

/** "HG-ABCD-EFGH-JKLM-NP": version, which one, map, seed and a check. */
export function challengeCode(c: { readonly id: string; readonly seed: number }, map: string | null): string {
  const i = ALL().findIndex((t) => t.id === c.id)
  if (i < 0) throw new Error('unknown challenge')
  const m = map ? (ATLAS_MAPS as readonly string[]).indexOf(map) : -1
  const seed = c.seed >>> 0
  const bytes = [1, i, m + 1, (seed >>> 24) & 0xff, (seed >>> 16) & 0xff, (seed >>> 8) & 0xff, seed & 0xff]
  bytes.push(check(bytes))
  let bits = 0
  let acc = 0
  let out = ''
  for (const b of bytes) {
    acc = (acc << 8) | b
    bits += 8
    while (bits >= 5) {
      out += B32[(acc >>> (bits - 5)) & 31]
      bits -= 5
    }
  }
  if (bits) out += B32[(acc << (5 - bits)) & 31]
  return `HG-${out.match(/.{1,4}/g)!.join('-')}`
}

/** A code pasted or said back to what it carries, or null when it is not a challenge code (or mistyped). */
export function readChallengeCode(text: string): ChallengeCode | null {
  const m = /\bHG[-\s]*((?:[A-Z2-9][-\s]*){13})/i.exec(text)
  if (!m) return null
  const chars = m[1]!.replace(/[-\s]/g, '').toUpperCase().replace(/O/g, '0').replace(/[I1]/g, 'J')
  let acc = 0
  let bits = 0
  const bytes: number[] = []
  for (const ch of chars) {
    const v = B32.indexOf(ch)
    if (v < 0) return null
    acc = ((acc << 5) | v) & 0xffff
    bits += 5
    if (bits >= 8) {
      bytes.push((acc >>> (bits - 8)) & 0xff)
      bits -= 8
    }
  }
  if (bytes.length < 8 || bytes[0] !== 1 || check(bytes.slice(0, 7)) !== bytes[7]) return null
  const t = ALL()[bytes[1]!]
  if (!t) return null
  const mapI = bytes[2]! - 1
  const seed = ((bytes[3]! << 24) | (bytes[4]! << 16) | (bytes[5]! << 8) | bytes[6]!) >>> 0
  return { id: t.id, game: !!t.game, seed, map: mapI >= 0 ? (ATLAS_MAPS[mapI] ?? null) : null }
}

/** The week's challenge: the same game mode, seed and map for everyone in the same week (Monday to Sunday, UTC). */
/** The game modes the weekly challenge draws from (solo ones), in a fixed order. Changing this list changes which
 *  mode a week gets, so people on an older version would see a different one: add to it only with a new version. */
const WEEKLY: readonly string[] = ['shot-chaser', 'smoke-diver', 'last-balloon', 'speedrun', 'ghost', 'hoarder', 'scavenger', 'bounty', 'puppet-master', 'parry-king', 'bloat-bowling', 'diplomat', 'trap-dodger', 'exterminator', 'no-survivors']

export function weeklyChallenge(now: number): ChallengeCode & { readonly week: number } {
  const day = Math.floor(now / 86_400_000)
  const week = Math.floor((day + 3) / 7) // weeks start on Monday (1 Jan 1970 was a Thursday)
  const r = rng(week * 2654435761)
  const t = { id: WEEKLY[Math.floor(r() * WEEKLY.length)]! }
  const map = ATLAS_MAPS[Math.floor(r() * ATLAS_MAPS.length)]!
  return { id: t.id, game: true, seed: Math.floor(r() * 0xffffffff) >>> 0, map, week }
}

/** One line to paste to your squad after the raid: the code, the result and the numbers. */
export function resultLine(code: string, title: string, r: { readonly done?: boolean; readonly score?: number; readonly out: boolean; readonly kills: number; readonly worth: number }, who: string): string {
  return `${code} · ${who}: ${title}, ${r.done === true ? 'beaten' : r.done === false ? 'not beaten' : 'not scored'}${r.score !== undefined ? `, score ${r.score}` : ''}, ${r.out ? 'got out' : 'died'}, ${r.kills} ${r.kills === 1 ? 'kill' : 'kills'}, ${money(Math.round(r.worth))}`
}

export interface SquadResult {
  readonly code: string
  readonly who: string
  readonly title: string
  readonly done: boolean | null
  readonly score: number | null
  readonly out: boolean
  readonly kills: number
}

/** Result lines pasted from the squad back to rows (one per line; lines that are not results are left out). */
export function readResults(text: string): SquadResult[] {
  const out: SquadResult[] = []
  for (const line of text.split(/\r?\n/)) {
    const m = /(HG-[A-Z0-9-]+)\s*·\s*([^:]{1,30}):\s*([^,]{1,40}),\s*(beaten|not beaten|not scored)(?:,\s*score (\d{1,3}))?,\s*(got out|died),\s*(\d{1,2}) kills?/i.exec(line)
    if (!m) continue
    out.push({ code: m[1]!.toUpperCase(), who: m[2]!.trim(), title: m[3]!.trim(), done: /^beaten$/i.test(m[4]!) ? true : /^not beaten$/i.test(m[4]!) ? false : null, score: m[5] ? Number(m[5]) : null, out: /got out/i.test(m[6]!), kills: Number(m[7]) })
  }
  return out
}

/** Best first: beaten, then score, then got out, then kills. */
export function rankResults(rows: readonly SquadResult[]): SquadResult[] {
  const v = (r: SquadResult) => (r.done ? 1e6 : 0) + (r.score ?? 0) * 1e3 + (r.out ? 100 : 0) + r.kills
  return [...rows].sort((a, b) => v(b) - v(a) || a.who.localeCompare(b.who))
}
