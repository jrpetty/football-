// HUNGER routes on the atlas: the way to a balloon (fastest, safest or a balance), and a loot run from
// where you are that ends at a balloon in time. Routes bend round what the player reported (players
// seen, shots heard, danger), bosses and traps (from the atlas), and, for the safest way, round the
// busiest loot spots where players tend to meet. The app does not know cliffs, rivers or walls: lines
// are a plan to follow with your eyes open, not a path finder.

import { atlasMetres, bearing, lootiestPlaces, nearestLocation, regionIn, roundM, spotLabel, whereLine, type Atlas, type AtlasSpot, type HPath, type HSpot } from './atlas.ts'
import { CATALOGUE, containerInfo } from './catalogue.ts'
import { norm } from './data.ts'
import { have, stashPlan, questSpotsFor, type StashBook } from './quests.ts'

export interface Pt {
  readonly x: number
  readonly y: number
}

/** A steady run with stops to look about: about 4 m/s. Sprinting is quicker for as long as stamina lasts. */
export const PACE_MPS = 4
export const minutesFor = (m: number) => m / PACE_MPS / 60
export const minText = (min: number) => (min < 1 ? 'under a minute' : `about ${Math.round(min)} min`)

// --- Danger ----------------------------------------------------------------------------------------

export type DangerKind = 'players' | 'shots' | 'danger' | 'boss' | 'trap' | 'hotspot' | 'spawn'

export interface Danger {
  readonly x: number
  readonly y: number
  /** How much to avoid it, and how far it reaches (metres). */
  readonly w: number
  readonly rM: number
  readonly kind: DangerKind
  readonly why: string
}

export interface Sighting {
  readonly x: number
  readonly y: number
  readonly kind: 'player' | 'shots' | 'danger'
  readonly label: string
  readonly ageMin: number
}

/** What to keep away from: the player's own reports (fading over 20 minutes), bosses, traps, busy loot spots, spawns early on. */
export function dangersFrom(atlas: Atlas, sightings: readonly Sighting[], minutesIn: number | null = null): Danger[] {
  const out: Danger[] = []
  for (const s of sightings) {
    const fade = Math.max(0.25, 1 - s.ageMin / 20)
    if (s.kind === 'player') out.push({ x: s.x, y: s.y, w: 7 * fade, rM: 90, kind: 'players', why: `${s.label} (${Math.round(s.ageMin)} min ago)` })
    else if (s.kind === 'shots') out.push({ x: s.x, y: s.y, w: 4 * fade, rM: 120, kind: 'shots', why: `${s.label} (${Math.round(s.ageMin)} min ago)` })
    else out.push({ x: s.x, y: s.y, w: 6 * fade, rM: 70, kind: 'danger', why: `${s.label} (${Math.round(s.ageMin)} min ago)` })
  }
  for (const b of atlas.spots) {
    if (b.c === 'boss' && !b.u) out.push({ x: b.x, y: b.y, w: 3, rM: 45, kind: 'boss', why: `a boss near ${nearestLocation(atlas, b)?.n ?? 'here'}` })
    else if (b.c === 'trap' && !b.u) out.push({ x: b.x, y: b.y, w: 6, rM: 10, kind: 'trap', why: 'a trap' })
    else if (b.c === 'spawn' && minutesIn !== null && minutesIn < 4) out.push({ x: b.x, y: b.y, w: 1.5, rM: 60, kind: 'spawn', why: 'a spawn point (players arrive here at the start)' })
  }
  for (const h of lootiestPlaces(atlas, 5)) out.push({ x: h.spot.x, y: h.spot.y, w: 1.2, rM: 60, kind: 'hotspot', why: `${h.spot.n}, a busy loot spot` })
  return out
}

/** The danger at a point (0 = none). */
export function dangerAt(atlas: Atlas, dangers: readonly Danger[], p: Pt, only?: (d: Danger) => boolean): number {
  let f = 0
  for (const d of dangers) {
    if (only && !only(d)) continue
    const m = Math.hypot(d.x - p.x, d.y - p.y) * atlas.widthM
    if (m > d.rM * 3) continue
    f += d.w * Math.exp(-((m / d.rM) ** 2))
  }
  return f
}

// --- Paths on a grid -------------------------------------------------------------------------------

export type RouteMode = 'fastest' | 'safest' | 'best'
const MODE_WEIGHT: Record<RouteMode, number> = { fastest: 0, best: 1.5, safest: 5 }
/** The busy-loot-spot and spawn dangers matter for the safest way only. */
const COUNTS: Record<RouteMode, (d: Danger) => boolean> = { fastest: () => false, best: (d) => d.kind !== 'hotspot' && d.kind !== 'spawn', safest: () => true }

export interface CostGrid {
  readonly x0: number
  readonly y0: number
  readonly cell: number
  readonly nx: number
  readonly ny: number
  readonly cost: Float32Array
}

/** Cells over the playable area; each costs 1 plus the danger there (weighted by the mode). */
export function costGrid(atlas: Atlas, dangers: readonly Danger[], mode: RouteMode, cells = 72): CostGrid {
  const pts = atlas.spots.filter((s) => s.c === 'location' || s.c === 'extract' || s.c === 'container')
  const xs = pts.map((p) => p.x)
  const ys = pts.map((p) => p.y)
  const pad = 0.03
  const x0 = Math.max(0, Math.min(...xs) - pad)
  const y0 = Math.max(0, Math.min(...ys) - pad)
  const x1 = Math.min(1, Math.max(...xs) + pad)
  const y1 = Math.min(1, Math.max(...ys) + pad)
  const cell = Math.max(x1 - x0, y1 - y0) / cells
  const nx = Math.max(2, Math.ceil((x1 - x0) / cell))
  const ny = Math.max(2, Math.ceil((y1 - y0) / cell))
  const cost = new Float32Array(nx * ny)
  const k = MODE_WEIGHT[mode]
  const counted = dangers.filter(COUNTS[mode])
  for (let j = 0; j < ny; j++)
    for (let i = 0; i < nx; i++) cost[j * nx + i] = 1 + (k ? k * dangerAt(atlas, counted, { x: x0 + (i + 0.5) * cell, y: y0 + (j + 0.5) * cell }) : 0)
  return { x0, y0, cell, nx, ny, cost }
}

/** The cheapest way across the grid (A*, eight directions), as atlas points from `from` to `to`, simplified. */
export function gridPath(g: CostGrid, from: Pt, to: Pt): Pt[] {
  const idx = (p: Pt) => {
    const i = Math.min(g.nx - 1, Math.max(0, Math.floor((p.x - g.x0) / g.cell)))
    const j = Math.min(g.ny - 1, Math.max(0, Math.floor((p.y - g.y0) / g.cell)))
    return j * g.nx + i
  }
  const s = idx(from)
  const t = idx(to)
  if (s === t) return [from, to]
  const n = g.nx * g.ny
  const gs = new Float64Array(n).fill(Infinity)
  const parent = new Int32Array(n).fill(-1)
  const closed = new Uint8Array(n)
  const tx = t % g.nx
  const ty = Math.floor(t / g.nx)
  const h = (c: number) => Math.hypot((c % g.nx) - tx, Math.floor(c / g.nx) - ty)
  // A small binary heap of [f, cell].
  const heap: [number, number][] = []
  const push = (f: number, c: number) => {
    heap.push([f, c])
    let i = heap.length - 1
    while (i > 0) {
      const p = (i - 1) >> 1
      if (heap[p][0] <= heap[i][0]) break
      ;[heap[p], heap[i]] = [heap[i], heap[p]]
      i = p
    }
  }
  const pop = (): [number, number] => {
    const top = heap[0]
    const last = heap.pop()!
    if (heap.length) {
      heap[0] = last
      let i = 0
      for (;;) {
        const l = 2 * i + 1
        const r = l + 1
        let m = i
        if (l < heap.length && heap[l][0] < heap[m][0]) m = l
        if (r < heap.length && heap[r][0] < heap[m][0]) m = r
        if (m === i) break
        ;[heap[m], heap[i]] = [heap[i], heap[m]]
        i = m
      }
    }
    return top
  }
  gs[s] = 0
  push(h(s), s)
  const D = [
    [1, 0, 1],
    [-1, 0, 1],
    [0, 1, 1],
    [0, -1, 1],
    [1, 1, Math.SQRT2],
    [1, -1, Math.SQRT2],
    [-1, 1, Math.SQRT2],
    [-1, -1, Math.SQRT2],
  ] as const
  while (heap.length) {
    const [, c] = pop()
    if (closed[c]) continue
    if (c === t) break
    closed[c] = 1
    const ci = c % g.nx
    const cj = Math.floor(c / g.nx)
    for (const [di, dj, len] of D) {
      const ni = ci + di
      const nj = cj + dj
      if (ni < 0 || nj < 0 || ni >= g.nx || nj >= g.ny) continue
      const nc = nj * g.nx + ni
      if (closed[nc]) continue
      const ng = gs[c] + len * (g.cost[c] + g.cost[nc]) * 0.5
      if (ng < gs[nc]) {
        gs[nc] = ng
        parent[nc] = c
        push(ng + h(nc), nc)
      }
    }
  }
  if (parent[t] === -1) return [from, to]
  const cells: Pt[] = []
  for (let c = parent[t]; c !== -1 && c !== s; c = parent[c]) cells.push({ x: g.x0 + ((c % g.nx) + 0.5) * g.cell, y: g.y0 + (Math.floor(c / g.nx) + 0.5) * g.cell })
  return simplify([from, ...cells.reverse(), to], g.cell * 0.9)
}

/** Douglas–Peucker: drop points within `tol` of the line through their neighbours. */
export function simplify(pts: readonly Pt[], tol: number): Pt[] {
  if (pts.length <= 2) return [...pts]
  const a = pts[0]
  const b = pts[pts.length - 1]
  let worst = -1
  let far = 0
  for (let i = 1; i < pts.length - 1; i++) {
    const d = segDist(pts[i], a, b)
    if (d > far) {
      far = d
      worst = i
    }
  }
  if (far <= tol) return [a, b]
  return [...simplify(pts.slice(0, worst + 1), tol).slice(0, -1), ...simplify(pts.slice(worst), tol)]
}

function segDist(p: Pt, a: Pt, b: Pt): number {
  const dx = b.x - a.x
  const dy = b.y - a.y
  const l2 = dx * dx + dy * dy
  const t = l2 ? Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / l2)) : 0
  return Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

export const pathMetres = (atlas: Atlas, pts: readonly Pt[]) => pts.slice(1).reduce((s, p, i) => s + atlasMetres(atlas, pts[i], p), 0)

export interface PathOut {
  readonly pts: readonly Pt[]
  readonly metres: number
  readonly minutes: number
  /** Average danger along it (players, shots and danger you reported, bosses, traps). */
  readonly risk: number
  /** The closest it comes to each serious danger within 250 m. */
  readonly near: readonly { readonly why: string; readonly m: number; readonly kind: DangerKind }[]
}

export function pathOut(atlas: Atlas, pts: readonly Pt[], dangers: readonly Danger[]): PathOut {
  const metres = pathMetres(atlas, pts)
  const samples: Pt[] = []
  for (let i = 1; i < pts.length; i++) {
    const segM = atlasMetres(atlas, pts[i - 1], pts[i])
    const n = Math.max(1, Math.ceil(segM / 10))
    for (let k = 0; k <= n; k++) samples.push({ x: pts[i - 1].x + ((pts[i].x - pts[i - 1].x) * k) / n, y: pts[i - 1].y + ((pts[i].y - pts[i - 1].y) * k) / n })
  }
  const serious = (d: Danger) => d.kind === 'players' || d.kind === 'shots' || d.kind === 'danger' || d.kind === 'boss'
  const risk = samples.length ? samples.reduce((s, p) => s + dangerAt(atlas, dangers, p, serious), 0) / samples.length : 0
  const closest = new Map<string, { why: string; kind: DangerKind; m: number }>()
  for (const d of dangers.filter(serious)) {
    const m = Math.min(...samples.map((p) => atlasMetres(atlas, p, d)))
    const had = closest.get(d.why)
    if (m < 250 && (!had || m < had.m)) closest.set(d.why, { why: d.why, kind: d.kind, m })
  }
  const near = [...closest.values()].sort((a, b) => a.m - b.m).slice(0, 3)
  return { pts, metres, minutes: minutesFor(metres), risk, near }
}

// --- Balloons --------------------------------------------------------------------------------------

/** A balloon's lasting name for this map (it survives a fresh copy of the atlas). */
export const balloonKey = (p: Pt) => `${p.x.toFixed(3)},${p.y.toFixed(3)}`

export interface Balloon {
  readonly spot: AtlasSpot
  readonly label: string
  readonly key: string
  /** The place it is named after. */
  readonly near: AtlasSpot | null
}

/** The map's balloons (above ground), each named by the place nearest to it ("Balloon north of Deadcliff Camp" when two share a place). */
export function balloons(atlas: Atlas): Balloon[] {
  return nameByPlace(atlas, atlas.spots.filter((s) => s.c === 'extract' && !s.u), 'Balloon')
}

/** Spots named by the place nearest each ("Spawn near Pale Quarry"; "Spawn north of Pale Quarry" when two share a place), with a lasting key. */
export function nameByPlace(atlas: Atlas, spots: readonly AtlasSpot[], noun: string): Balloon[] {
  const list = spots.map((spot) => ({ spot, near: nearestLocation(atlas, spot) }))
  const count = new Map<string, number>()
  for (const b of list) count.set(b.near?.n ?? '', (count.get(b.near?.n ?? '') ?? 0) + 1)
  const used = new Map<string, number>()
  return list.map((b) => {
    let label = !b.near ? `${noun} in ${regionIn(atlas, b.spot)}` : (count.get(b.near.n) ?? 0) > 1 ? `${noun} ${bearing(b.near, b.spot)} of ${b.near.n}` : `${noun} near ${b.near.n}`
    const n = (used.get(label) ?? 0) + 1
    used.set(label, n)
    if (n > 1) label = `${label} (${n})`
    return { spot: b.spot, near: b.near, label, key: balloonKey(b.spot) }
  })
}

export interface ExtractPick {
  readonly label: string
  readonly spot: AtlasSpot
  readonly path: PathOut
}

export interface ExtractPlan {
  readonly mode: RouteMode
  readonly pick: ExtractPick | null
  /** The other choice worth knowing (the fastest when the safest was asked, and so on). */
  readonly alt: ExtractPick | null
  readonly known: boolean
}

/**
 * The way to a balloon: the fastest (shortest), the safest (least danger on the way) or the best (a balance).
 * Only some balloons are up each expedition; `active` limits the choice to those the player said are up.
 */
export function extractPlan(atlas: Atlas, from: Pt, dangers: readonly Danger[], mode: RouteMode, active: readonly string[] = []): ExtractPlan {
  const all = balloons(atlas)
  const pool = active.length ? all.filter((b) => active.includes(b.key)) : all
  if (!pool.length) return { mode, pick: null, alt: null, known: active.length > 0 }
  const near = [...pool].sort((a, b) => atlasMetres(atlas, from, a.spot) - atlasMetres(atlas, from, b.spot)).slice(0, 6)
  const grids = { fastest: costGrid(atlas, dangers, 'fastest'), safest: costGrid(atlas, dangers, 'safest'), best: costGrid(atlas, dangers, 'best') }
  const opts = near.map((b) => ({
    b,
    fast: pathOut(atlas, gridPath(grids.fastest, from, b.spot), dangers),
    safe: pathOut(atlas, gridPath(grids.safest, from, b.spot), dangers),
    best: pathOut(atlas, gridPath(grids.best, from, b.spot), dangers),
  }))
  const score = {
    fastest: (o: (typeof opts)[number]) => o.fast.metres,
    safest: (o: (typeof opts)[number]) => o.safe.risk * 400 + o.safe.metres * 0.15,
    best: (o: (typeof opts)[number]) => o.best.metres + o.best.risk * 150,
  }
  const pathOf = (o: (typeof opts)[number], m: RouteMode) => (m === 'fastest' ? o.fast : m === 'safest' ? o.safe : o.best)
  const sorted = (m: RouteMode) => [...opts].sort((a, b) => score[m](a) - score[m](b))
  const first = sorted(mode)[0]
  const otherMode: RouteMode = mode === 'fastest' ? 'safest' : 'fastest'
  const other = sorted(otherMode)[0]
  const pick = { label: first.b.label, spot: first.b.spot, path: pathOf(first, mode) }
  const alt = other && (other.b.key !== first.b.key || Math.abs(pathOf(other, otherMode).metres - pick.path.metres) > 60) ? { label: other.b.label, spot: other.b.spot, path: pathOf(other, otherMode) } : null
  return { mode, pick, alt, known: active.length > 0 }
}

const nearLine = (p: PathOut) => (p.near.length ? ` Closest to danger: ${p.near.map((n) => `${roundM(n.m)} m from ${n.why}`).join('; ')}.` : ' Nothing you reported is on the way.')

export function extractLine(plan: ExtractPlan, from: Pt, minutesLeft: number | null): string {
  if (!plan.pick) return plan.known ? 'None of the balloons you marked as up is on this map.' : 'No balloons are known on this map.'
  const p = plan.pick
  const word = plan.mode === 'fastest' ? 'Fastest' : plan.mode === 'safest' ? 'Safest' : 'Best'
  const time = minutesLeft !== null ? (p.path.minutes + 0.6 > minutesLeft ? ` That is tight: ${Math.max(0, Math.floor(minutesLeft))} min left.` : '') : ''
  const alt = plan.alt ? ` ${plan.mode === 'fastest' ? 'Safest' : 'Fastest'}: ${plan.alt.label}, ${roundM(plan.alt.path.metres)} m (${minText(plan.alt.path.minutes)}).` : ''
  return `${word} way out: ${p.label}, ${roundM(p.path.metres)} m ${bearing(from, p.spot)} (${minText(p.path.minutes)} at a steady run, then the 30-second countdown in the zone).${nearLine(p.path)}${time}${alt}${plan.known ? '' : ' Only some balloons are up each expedition: check the in-game map and tell me which ("the balloon near Sarlat Village is up").'}`
}

// --- Loot runs -------------------------------------------------------------------------------------

export type FocusKind = 'money' | 'weapons' | 'armour' | 'medical' | 'ammo' | 'keys' | 'food' | 'materials' | 'quest'

const FOCUS_WORDS: readonly (readonly [RegExp, FocusKind])[] = [
  [/\b(quests?|what i need|my needs|quest items?)\b/, 'quest'],
  [/\b(money|valuables?|gold|silver|cash|coins?|jewell?ery|rich|profit|sell|expensive)\b/, 'money'],
  [/\b(weapons?|guns?|rifles?|pistols?|muskets?|swords?|melee)\b/, 'weapons'],
  [/\b(armou?r|helmets?|cuirass(?:es)?|plates?)\b/, 'armour'],
  [/\b(medical|meds?|medicine|healing|heals?|ampoules?|bloodbags?|bandages?)\b/, 'medical'],
  [/\b(ammo|ammunition|powder|gunpowder|bullets?)\b/, 'ammo'],
  [/\b(keys?)\b/, 'keys'],
  [/\b(food|cooking|eat)\b/, 'food'],
  [/\b(materials?|crafting|mats|resources)\b/, 'materials'],
]

export const focusFrom = (text: string): FocusKind | null => FOCUS_WORDS.find(([re]) => re.test(text.toLowerCase()))?.[1] ?? null

const CATEGORY: Record<Exclude<FocusKind, 'quest'>, string> = { money: 'valuable', weapons: 'weapon', armour: 'armour', medical: 'medicine', ammo: 'ammo', keys: 'key', food: 'food', materials: 'material' }
/** For containers the catalogue does not list: a guess from the name. */
const NAME_HINT: Record<Exclude<FocusKind, 'quest'>, RegExp> = {
  money: /bullion|jewel|strongbox|ledger|coffer|valuables|money|currency/i,
  weapons: /weapon|armoury|arsenal|jager|louiseville|sindle/i,
  armour: /armou?r/i,
  medical: /medic|physician|doctor|apothecar|ampoules/i,
  ammo: /munition|ammo|powder|cartridge/i,
  keys: /\bkeys?\b/i,
  food: /food|pantry|larder|basket|sack|barrel|tavern/i,
  materials: /crate|tool|smith|lumber|timber|quarry|wood/i,
}
const catOf = new Map(CATALOGUE.map((i) => [i.name, i.category]))
const JUNK = /pile of dirt|corpse|kindling|pile of ash|latrine|slop bin/i

/** A weapon lying in the open ("Auster", "Basilisk - Rapier"): the atlas lists them with the containers. */
const weaponSpawn = (name: string) => catOf.get(name) === 'weapon' || catOf.get(name.split(' - ').pop()!.trim()) === 'weapon'

function focusShare(name: string, focus: Exclude<FocusKind, 'quest'>): number {
  if (focus === 'weapons' && weaponSpawn(name)) return 1
  const info = containerInfo(name)
  if (!info || !info.items.length) return NAME_HINT[focus].test(name) ? 0.5 : 0.05
  const total = info.items.reduce((s, x) => s + x[1], 0) || 1
  return info.items.reduce((s, [it, pct]) => s + (catOf.get(it) === CATEGORY[focus] ? pct : 0), 0) / total
}

/** A container's worth for a run: what it holds, gently scaled (so one jackpot does not swamp a busy place), more when it holds what you are after. For money, its worth in coin. */
export function containerWeight(name: string, focus: FocusKind | null): number {
  if (JUNK.test(name)) return focus && focus !== 'quest' ? 0 : 0.6
  const info = containerInfo(name)
  const ev = info?.ev ?? (/valuables|money|currency/i.test(name) ? 300 : /large chest|ledger|medical/i.test(name) ? 250 : /chest|cabinet|drawers?|loose loot/i.test(name) ? 80 : 40)
  if (focus === 'money') return Math.min(ev, 6000) / 30
  const w = Math.sqrt(Math.min(ev, 4000)) / 3
  return focus && focus !== 'quest' ? w * (0.12 + 4 * focusShare(name, focus)) : w
}

/** A container's name in a sentence ("medium medical chest"). */
const boxWords = (n: string) => n.replace(/^(.*)\s+(Medium|Small|Large)$/i, '$2 $1')

export interface PlaceScore {
  readonly spot: AtlasSpot
  readonly value: number
  /** Containers worth opening there. */
  readonly containers: number
  /** The best of them, in words ("6 bullion boxes, a jewellery box"). */
  readonly best: string | null
  /** Items your quests need that are there (the scarcer ones). */
  readonly questItems: readonly string[]
  /** Your quests with an objective there. */
  readonly objectives: readonly string[]
  readonly doors: string | null
  readonly careful: string | null
  readonly boss: string | null
}

export interface RunCtx {
  readonly me: Pt
  readonly minutesLeft: number | null
  readonly party: 1 | 2 | 3
  readonly book: StashBook
  readonly focus: FocusKind | null
  readonly dangers: readonly Danger[]
  /** Places already looted this raid (their names). */
  readonly visited: readonly string[]
  /** Balloons the player said are up (balloonKey). */
  readonly active?: readonly string[]
}

const RADIUS_M = 60
const article = (w: string) => (/^[aeiou]/i.test(w) ? 'an' : 'a')
export function plural(n: number, name: string): string {
  const w = name.toLowerCase()
  if (n === 1) return `${article(w)} ${w}`
  const p = /(x|ch|sh|s)$/.test(w) ? `${w}es` : /[^aeiou]y$/.test(w) ? `${w.slice(0, -1)}ies` : `${w}s`
  return `${n} ${p}`
}

/** Each place's worth for this run: what its containers hold, the player's quest needs and objectives, doors their keys open, danger. */
export function scorePlaces(atlas: Atlas, ctx: RunCtx): PlaceScore[] {
  const r = RADIUS_M / atlas.widthM
  const plan = stashPlan(ctx.book)
  const short = new Map<string, number>()
  for (const n of plan.now) if (n.short > 0) short.set(n.item, n.short)
  for (const n of plan.soon) if (n.short > 0 && !short.has(n.item)) short.set(n.item, n.short * 0.5)
  // How many spots on this map give each item you are short of: scarce ones count for more.
  const gives = new Map<string, Set<string>>()
  const givesOf = (box: string) => {
    let g = gives.get(box)
    if (!g) {
      g = new Set((containerInfo(box)?.items ?? []).filter(([it, pct]) => short.has(it) && pct >= 5).map(([it]) => it))
      gives.set(box, g)
    }
    return g
  }
  const isNode = (s: AtlasSpot, it: string) => s.c === 'resource' && (norm(s.n).includes(norm(it)) || norm(it).includes(norm(s.n)))
  const avail = new Map<string, number>()
  if (short.size)
    for (const s of atlas.spots) {
      if (s.c === 'container') for (const it of givesOf(s.n)) avail.set(it, (avail.get(it) ?? 0) + 1)
      else if (s.c === 'resource') for (const it of short.keys()) if (isNode(s, it)) avail.set(it, (avail.get(it) ?? 0) + 1)
    }
  const scarcity = (it: string) => Math.min(3, Math.max(0.3, 30 / Math.max(1, avail.get(it) ?? 1)))
  const keys = (['Bronze', 'Silver', 'Gold'] as const).filter((k) => have(ctx.book, `${k} Key`) + (ctx.book.haul[`${k} Key`] ?? 0) > 0)
  const questMult = ctx.focus === 'quest' ? 3 : 1

  // Places: the named locations, and quest objectives that are not at one.
  const objectives = questSpotsFor(atlas, ctx.book)
  const locs = atlas.spots.filter((s) => s.c === 'location' && !s.u)
  const extra: AtlasSpot[] = []
  const objAt = new Map<AtlasSpot, Set<string>>()
  for (const o of objectives) {
    const at = locs.find((l) => atlasMetres(atlas, l, o.spot) < 40) ?? extra.find((l) => atlasMetres(atlas, l, o.spot) < 40)
    const place = at ?? { n: spotLabel(o.spot) === o.quest ? `${o.quest} objective` : `${spotLabel(o.spot)} (${o.quest})`, c: 'quest' as const, x: o.spot.x, y: o.spot.y }
    if (!at) extra.push(place)
    const set = objAt.get(place) ?? new Set<string>()
    set.add(o.quest)
    objAt.set(place, set)
  }

  const out: (Omit<PlaceScore, 'value'> & { value: number; obj: number })[] = []
  for (const spot of [...locs, ...extra]) {
    if (ctx.visited.includes(spot.n)) continue
    const around = atlas.spots.filter((s) => Math.abs(s.x - spot.x) < r && Math.abs(s.y - spot.y) < r && Math.hypot(s.x - spot.x, s.y - spot.y) < r && !s.u)
    const boxes = around.filter((s) => s.c === 'container')
    let value = 0
    const counts = new Map<string, number>()
    const questWhy = new Set<string>()
    for (const b of boxes) {
      const w = containerWeight(b.n, ctx.focus)
      value += w
      const onTopic = !ctx.focus || ctx.focus === 'quest' || ctx.focus === 'money' || focusShare(b.n, ctx.focus) >= 0.25
      if (w >= 2.5 && onTopic && !/^loose loot/i.test(b.n)) counts.set(b.n, (counts.get(b.n) ?? 0) + 1)
      for (const it of givesOf(b.n)) {
        const pct = containerInfo(b.n)!.items.find((x) => x[0] === it)![1]
        value += (pct / 100) * 6 * Math.min(3, short.get(it)!) * scarcity(it) * questMult
        if (scarcity(it) >= 1 || ctx.focus === 'quest') questWhy.add(it)
      }
    }
    for (const n of around.filter((s) => s.c === 'resource'))
      for (const it of short.keys())
        if (isNode(n, it)) {
          value += 4 * scarcity(it) * questMult
          if (scarcity(it) >= 1 || ctx.focus === 'quest') questWhy.add(it)
        }
    const top = [...counts].sort((a, b) => containerWeight(b[0], ctx.focus) * b[1] - containerWeight(a[0], ctx.focus) * a[1]).slice(0, 2)
    const doors = around.filter((s) => s.c === 'door' && keys.some((k) => s.n.includes(k)))
    if (doors.length) value += 12 * doors.length
    // Danger: what you reported, and bosses (fine for a trio, risky alone).
    const near = ctx.dangers.filter((d) => d.kind === 'players' || d.kind === 'shots' || d.kind === 'danger')
    const reported = dangerAt(atlas, near, spot)
    let careful: string | null = null
    if (reported > 0.8) {
      value *= Math.max(0.1, 1 - reported / 5)
      careful = [...near].sort((a, b) => Math.hypot(a.x - spot.x, a.y - spot.y) - Math.hypot(b.x - spot.x, b.y - spot.y))[0]?.why ?? null
    }
    const hasBoss = around.some((s) => s.c === 'boss')
    if (hasBoss) value *= ctx.party === 1 ? 0.65 : ctx.party === 3 ? 1.1 : 0.9
    out.push({
      spot,
      value,
      obj: objAt.get(spot)?.size ?? 0,
      containers: boxes.filter((b) => containerWeight(b.n, null) >= 1).length,
      best: top.length ? top.map(([n, c]) => plural(c, boxWords(n))).join(', ') : null,
      questItems: [...questWhy].slice(0, 3),
      objectives: [...(objAt.get(spot) ?? [])],
      doors: doors.length ? `${doors.length > 1 ? `${doors.length} doors` : 'a door'} your ${keys.filter((k) => doors.some((d) => d.n.includes(k))).join('/').toLowerCase()} key opens` : null,
      careful,
      boss: hasBoss ? (ctx.party === 1 ? 'a boss nearby (risky alone)' : 'a boss nearby') : null,
    })
  }
  // A quest objective counts like a good place (more when you said you are on the quest).
  const tops = out.map((p) => p.value).sort((a, b) => b - a)
  const good = Math.max(60, tops[Math.min(4, tops.length - 1)] ?? 60)
  return out
    .map(({ obj, ...p }) => ({ ...p, value: p.value + obj * good * (ctx.book.active.length ? 1 : 0.4) * (ctx.focus === 'quest' ? 2 : 1) }))
    .filter((p) => p.value > 0)
    .sort((a, b) => b.value - a.value)
}

/** Why a place is on the run, in words. Quest items already mentioned at an earlier stop are left out. */
export function whyOf(p: PlaceScore, said: Set<string> = new Set()): string {
  const items = p.questItems.filter((i) => !said.has(i))
  for (const i of items) said.add(i)
  return [p.objectives.length ? `quest: ${p.objectives.join(', ')}` : null, p.best, items.length ? `${items.join(', ')} for your quests` : null, p.doors, p.boss, p.careful ? `careful: ${p.careful}` : null].filter(Boolean).join('; ')
}

export interface RunStop {
  readonly place: PlaceScore
  readonly path: PathOut
  readonly lootMin: number
}

export interface RunPlan {
  readonly stops: readonly RunStop[]
  readonly extract: ExtractPick | null
  readonly totalMin: number
  readonly budgetMin: number
  readonly start: Pt
  readonly focus: FocusKind | null
  readonly timed: boolean
}

const lootMinutes = (p: PlaceScore) => (p.spot.c === 'quest' ? 1 : Math.min(5, Math.max(1, 0.8 + p.containers * 0.07)))

/** A loot run from where you are: the best places that fit the time left, in a sensible order, ending at a balloon. */
export function planRun(atlas: Atlas, ctx: RunCtx, defaultRaidMin = 25): RunPlan {
  const timed = ctx.minutesLeft !== null
  const budget = Math.max(3, (ctx.minutesLeft ?? defaultRaidMin) - 2)
  const places = scorePlaces(atlas, ctx).slice(0, 16)
  const all = balloons(atlas)
  const pool = ctx.active?.length ? all.filter((b) => ctx.active!.includes(b.key)) : all
  const outMin = (p: Pt) => (pool.length ? Math.min(...pool.map((b) => minutesFor(atlasMetres(atlas, p, b.spot) * 1.2))) : 0)
  const legMin = (a: Pt, b: Pt) => minutesFor(atlasMetres(atlas, a, b) * 1.2)
  const chosen: PlaceScore[] = []
  let cur: Pt = ctx.me
  let t = 0
  for (let k = 0; k < 5; k++) {
    let best: { p: PlaceScore; ratio: number; dt: number } | null = null
    for (const p of places) {
      if (chosen.includes(p)) continue
      const dt = legMin(cur, p.spot) + lootMinutes(p)
      if (t + dt + outMin(p.spot) > budget) continue
      const ratio = p.value / (dt + 0.7)
      if (!best || ratio > best.ratio) best = { p, ratio, dt }
    }
    if (!best) break
    chosen.push(best.p)
    t += best.dt
    cur = best.p.spot
  }
  // A better order for the same places (they are few): try every order, keep the quickest to a balloon.
  const order = bestOrder(chosen, ctx.me, legMin, outMin)
  const grid = costGrid(atlas, ctx.dangers, 'best')
  const stops: RunStop[] = []
  let at: Pt = ctx.me
  for (const p of order) {
    stops.push({ place: p, path: pathOut(atlas, gridPath(grid, at, p.spot), ctx.dangers), lootMin: lootMinutes(p) })
    at = p.spot
  }
  const ex = extractPlan(atlas, at, ctx.dangers, 'best', ctx.active ?? [])
  const totalMin = stops.reduce((s, x) => s + x.path.minutes + x.lootMin, 0) + (ex.pick?.path.minutes ?? 0)
  return { stops, extract: ex.pick, totalMin, budgetMin: budget, start: ctx.me, focus: ctx.focus, timed }
}

function bestOrder(ps: readonly PlaceScore[], start: Pt, leg: (a: Pt, b: Pt) => number, out: (p: Pt) => number): PlaceScore[] {
  if (ps.length <= 1) return [...ps]
  let best: { order: PlaceScore[]; t: number } | null = null
  const perm = (rest: PlaceScore[], acc: PlaceScore[]) => {
    if (!rest.length) {
      let t = 0
      let at = start
      for (const p of acc) {
        t += leg(at, p.spot)
        at = p.spot
      }
      t += out(at)
      if (!best || t < best.t) best = { order: [...acc], t }
      return
    }
    for (let i = 0; i < rest.length; i++) perm([...rest.slice(0, i), ...rest.slice(i + 1)], [...acc, rest[i]])
  }
  perm([...ps], [])
  return best!.order
}

const FOCUS_NAME: Record<FocusKind, string> = { money: 'valuables', weapons: 'weapons', armour: 'armour', medical: 'medical supplies', ammo: 'ammunition', keys: 'keys', food: 'food', materials: 'materials', quest: 'your quests' }

/** "from Pale Quarry", or "from 120 m south of Pale Quarry". */
export function fromWords(atlas: Atlas, me: Pt): string {
  const near = nearestLocation(atlas, me)
  if (!near) return `from ${regionIn(atlas, me)}`
  const m = atlasMetres(atlas, near, me)
  return m < 50 ? `from ${near.n}` : `from ${roundM(m)} m ${bearing(near, me)} of ${near.n}`
}

export function runLine(plan: RunPlan, from: string): string {
  if (!plan.stops.length) return plan.extract ? `No loot stop fits the time left. Head out: ${plan.extract.label}, ${roundM(plan.extract.path.metres)} m (${minText(plan.extract.path.minutes)}).` : 'Nothing worth a stop was found near you.'
  const said = new Set<string>()
  const legs = plan.stops.map((s, i) => {
    const why = whyOf(s.place, said)
    const leg = s.path.metres < 20 ? (i ? 'next door' : 'where you are') : `${roundM(s.path.metres)} m ${bearing(i ? plan.stops[i - 1].place.spot : plan.start, s.place.spot)}`
    return `${i + 1}. ${s.place.spot.n}, ${leg}${why ? ` (${why})` : ''}`
  })
  const out = plan.extract ? ` Then out: ${plan.extract.label}, ${roundM(plan.extract.path.metres)} m.` : ''
  const time = plan.timed ? `about ${Math.round(plan.totalMin)} min of your ${Math.round(plan.budgetMin + 2)} left` : `about ${Math.round(plan.totalMin)} min (start the raid timer and I will fit it to the time left)`
  return `Loot run${plan.focus ? ` for ${FOCUS_NAME[plan.focus]}` : ''} ${from}, ${time}: ${legs.join('; ')}.${out} It is on your map.`
}

/** A route's spots for the map: you, the numbered stops and the balloon. */
export function routeSpots(plan: RunPlan): HSpot[] {
  return [
    { label: 'You', x: plan.start.x, y: plan.start.y, cat: 'you' },
    ...plan.stops.map((s, i) => ({ label: s.place.spot.n, x: s.place.spot.x, y: s.place.spot.y, cat: s.place.spot.c === 'quest' ? ('quest' as const) : ('location' as const), note: whyOf(s.place), step: i + 1 })),
    ...(plan.extract ? [{ label: plan.extract.label, x: plan.extract.spot.x, y: plan.extract.spot.y, cat: 'extract' as const, note: 'the way out' }] : []),
  ]
}

export function runPaths(plan: RunPlan): HPath[] {
  return [
    ...plan.stops.map((s, i) => ({ pts: s.path.pts, label: `${i + 1} · ${roundM(s.path.metres)} m · ${minText(s.path.minutes)}`, kind: 'run' as const })),
    ...(plan.extract ? [{ pts: plan.extract.path.pts, label: `out · ${roundM(plan.extract.path.metres)} m`, kind: 'extract' as const }] : []),
  ]
}

/** "Where next?" on a run: the first stop not yet reached. */
export function nextStop(atlas: Atlas, plan: { stops: readonly { label: string; x: number; y: number }[] }, me: Pt | null, visited: readonly string[]): string | null {
  const left = plan.stops.filter((s) => !visited.includes(s.label))
  if (!left.length) return null
  const n = left[0]
  const d = me ? ` ${roundM(atlasMetres(atlas, me, n))} m ${bearing(me, n)} (${minText(minutesFor(atlasMetres(atlas, me, n)))})` : ''
  return `Next: ${n.label}${d}.${left[1] ? ` Then ${left[1].label}.` : ''}`
}

/** "where am I", in words, from an atlas point. */
export const hereLine = (atlas: Atlas, me: Pt) => whereLine(atlas, me)

/** The way out as spots and lines for the map. */
export function extractDrawing(plan: ExtractPlan, from: Pt): { spots: HSpot[]; paths: HPath[] } {
  const spots: HSpot[] = [{ label: 'You', x: from.x, y: from.y, cat: 'you' }]
  const paths: HPath[] = []
  if (plan.pick) {
    spots.push({ label: plan.pick.label, x: plan.pick.spot.x, y: plan.pick.spot.y, cat: 'extract', note: `${roundM(plan.pick.path.metres)} m, ${minText(plan.pick.path.minutes)}` })
    paths.push({ pts: plan.pick.path.pts, label: `${plan.mode} · ${roundM(plan.pick.path.metres)} m · ${minText(plan.pick.path.minutes)}`, kind: 'extract' })
  }
  if (plan.alt) {
    if (!plan.pick || plan.alt.spot !== plan.pick.spot) spots.push({ label: plan.alt.label, x: plan.alt.spot.x, y: plan.alt.spot.y, cat: 'extract', note: `${roundM(plan.alt.path.metres)} m` })
    paths.push({ pts: plan.alt.path.pts, label: `${plan.mode === 'fastest' ? 'safest' : 'fastest'} · ${roundM(plan.alt.path.metres)} m`, kind: 'alt' })
  }
  return { spots, paths }
}
