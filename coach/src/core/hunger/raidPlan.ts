// HUNGER raid planner, for between raids: tick quests on a map and get one route through their objectives
// that fits the raid time, from a spawn (or where you are) to a balloon, plus a packing list: the keys and
// quest items to bring, what to find on the way and what to leave in the stash. Worked out from the place
// atlas and the researched quest list; nothing is read from the game. When the quests do not all fit, the
// ones that cost the most time are left out (and named). Lines are a plan to follow with your eyes open:
// the app does not know cliffs, rivers or walls.

import { atlasMetres, bearing, nearestLocation, regionIn, roundM, spotLabel, type Atlas, type AtlasMapId, type AtlasSpot, type HPath, type HSpot } from './atlas.ts'
import { have, QUEST_LIST, questById, questState, spotsOfQuest, stashPlan, type Quest, type QuestState, type StashBook } from './quests.ts'
import { balloons, costGrid, extractPlan, gridPath, minText, minutesFor, nameByPlace, pathOut, type Balloon, type Danger, type ExtractPick, type PathOut, type Pt } from './routes.ts'

/** Minutes at each stop (the objective, a door, a look about); kept spare at the end; the balloon's countdown. */
export const STOP_MIN = 1
export const SPARE_MIN = 2
export const COUNTDOWN_MIN = 0.5
/** Objectives this close share a stop; locked doors this close are named at it. */
const MERGE_M = 40
const DOOR_M = 35
/** The way round is longer than a straight line (for choosing the order; the drawn legs go round danger). */
const DETOUR = 1.2
/** Spawns tried for "the best spawn": the ones nearest the stops. */
const SPAWNS_TRIED = 5

const isKey = (item: string) => /\bkey\b/i.test(item)
const doorKey = (s: AtlasSpot) => /\(([^)]*\bkey\b[^)]*)\)/i.exec(s.n)?.[1] ?? null

// --- What can be planned --------------------------------------------------------------------------

/** The map's player spawns, each named by the place nearest to it ("Spawn near Pale Quarry"). */
export const spawnPoints = (atlas: Atlas): Balloon[] => nameByPlace(atlas, atlas.spots.filter((s) => s.c === 'spawn' && !s.u), 'Spawn')

export interface PlanQuest {
  readonly quest: Quest
  readonly spots: readonly AtlasSpot[]
  readonly state: QuestState
}

const TYPE_RANK: Readonly<Record<string, number>> = { story: 0, daily: 1, weekly: 2, monthly: 3 }

/** Quests to plan on this map: the ones you are on and the open ones, with objectives on it (yours first, then story, daily, weekly, monthly). */
export function plannableQuests(atlas: Atlas, book: StashBook): PlanQuest[] {
  return QUEST_LIST.flatMap((quest) => {
    const state = questState(quest, book)
    if (state !== 'active' && state !== 'open') return []
    const spots = spotsOfQuest(atlas, quest)
    return spots.length ? [{ quest, spots, state }] : []
  }).sort((a, b) => Number(b.state === 'active') - Number(a.state === 'active') || (TYPE_RANK[a.quest.type] ?? 4) - (TYPE_RANK[b.quest.type] ?? 4) || (a.quest.order ?? 999) - (b.quest.order ?? 999))
}

// --- Stops ------------------------------------------------------------------------------------------

export interface PlanStop {
  readonly x: number
  readonly y: number
  /** "Fusiliers Garrison", or "120 m south of Pale Quarry". */
  readonly place: string
  /** The quests with an objective here, and what it is when the atlas names it ("Signal horn"). */
  readonly quests: readonly { readonly id: string; readonly name: string; readonly what: string | null }[]
  /** The keys of locked doors here ("Bronze Key"). */
  readonly doors: readonly string[]
  /** Below ground (in a dungeon under this spot). */
  readonly u?: 1
}

/** One stop for objectives within about 40 m of each other. */
export function stopsFor(atlas: Atlas, picks: readonly PlanQuest[]): PlanStop[] {
  const near = (a: Pt, b: Pt) => atlasMetres(atlas, a, b) <= MERGE_M
  const groups: { at: AtlasSpot; spots: AtlasSpot[]; quests: { id: string; name: string; what: string | null }[] }[] = []
  for (const p of picks)
    for (const s of p.spots) {
      const what = s.c === 'quest' && spotLabel(s) !== p.quest.name ? spotLabel(s) : null
      const g = groups.find((x) => near(x.at, s))
      if (!g) groups.push({ at: s, spots: [s], quests: [{ id: p.quest.id, name: p.quest.name, what }] })
      else {
        g.spots.push(s)
        if (!g.quests.some((q) => q.id === p.quest.id)) g.quests.push({ id: p.quest.id, name: p.quest.name, what })
      }
    }
  const doors = atlas.spots.filter((s) => s.c === 'door' && doorKey(s))
  return groups.map((g) => {
    const loc = g.spots.find((s) => s.c === 'location') ?? nearestLocation(atlas, g.at)
    const m = loc ? atlasMetres(atlas, loc, g.at) : Infinity
    const place = !loc ? `In ${regionIn(atlas, g.at)}` : m <= MERGE_M ? loc.n : `${roundM(m)} m ${bearing(loc, g.at)} of ${loc.n}`
    const keys = [...new Set(doors.filter((d) => atlasMetres(atlas, d, g.at) <= DOOR_M).map((d) => doorKey(d)!))]
    return { x: g.at.x, y: g.at.y, place, quests: g.quests, doors: keys, ...(g.spots.every((s) => s.u) ? { u: 1 as const } : {}) }
  })
}

// --- The order -------------------------------------------------------------------------------------

/**
 * The quickest order through n stops from a start, ending at the nearest balloon: every order for up to seven
 * stops, else nearest-next improved by 2-opt. `s` start→stop, `m` stop→stop (n × n), `o` stop→out, in minutes.
 */
export function orderStops(n: number, s: ArrayLike<number>, m: ArrayLike<number>, o: ArrayLike<number>): { order: number[]; t: number } {
  if (!n) return { order: [], t: 0 }
  if (n <= 7) {
    let best = Infinity
    let order: number[] = []
    const acc: number[] = []
    const walk = (at: number, used: number, t: number) => {
      if (t >= best) return
      if (acc.length === n) {
        if (t + o[at] < best) {
          best = t + o[at]
          order = [...acc]
        }
        return
      }
      for (let i = 0; i < n; i++) {
        if (used & (1 << i)) continue
        acc.push(i)
        walk(i, used | (1 << i), t + (at < 0 ? s[i] : m[at * n + i]))
        acc.pop()
      }
    }
    walk(-1, 0, 0)
    return { order, t: best }
  }
  const left = new Set(Array.from({ length: n }, (_, i) => i))
  const ord: number[] = []
  let at = -1
  while (left.size) {
    let pick = -1
    let d = Infinity
    for (const i of left) {
      const di = at < 0 ? s[i] : m[at * n + i]
      if (di < d) [pick, d] = [i, di]
    }
    ord.push(pick)
    left.delete(pick)
    at = pick
  }
  // 2-opt: turn a stretch round when that is shorter (the legs inside it are the same either way).
  const into = (k: number) => (k === 0 ? s[ord[0]] : m[ord[k - 1] * n + ord[k]])
  for (let pass = 0, better = true; better && pass < 60; pass++) {
    better = false
    for (let i = 0; i < n - 1; i++)
      for (let j = i + 1; j < n; j++) {
        const before = into(i) + (j === n - 1 ? o[ord[j]] : m[ord[j] * n + ord[j + 1]])
        const after = (i === 0 ? s[ord[j]] : m[ord[i - 1] * n + ord[j]]) + (j === n - 1 ? o[ord[i]] : m[ord[i] * n + ord[j + 1]])
        if (after < before - 1e-9) {
          ord.splice(i, j - i + 1, ...ord.slice(i, j + 1).reverse())
          better = true
        }
      }
  }
  let t = o[ord[n - 1]]
  for (let k = 0; k < n; k++) t += into(k)
  return { order: ord, t }
}

// --- The plan --------------------------------------------------------------------------------------

/** Where the raid starts: the spawn that suits the plan best, a spawn you name (its key), or where you are. */
export type PlanStart = { readonly kind: 'best' } | { readonly kind: 'spawn'; readonly key: string } | { readonly kind: 'here'; readonly at: Pt }

export interface RaidPlanInput {
  /** The quests ticked. */
  readonly ids: readonly string[]
  readonly book: StashBook
  /** The raid's length (or the minutes left), in minutes. */
  readonly raidMin: number
  readonly start: PlanStart
  readonly dangers: readonly Danger[]
  /** Balloons the player said are up (balloonKey). */
  readonly active?: readonly string[]
}

export interface PackItem {
  readonly item: string
  readonly need: number
  readonly have: number
  /** The quests it is for. */
  readonly for: readonly string[]
}

export interface Packing {
  /** Keys the quests on the route need: bring them. */
  readonly keys: readonly PackItem[]
  /** Quest items to leave somewhere on this map: bring them. */
  readonly bring: readonly PackItem[]
  /** Things a quest gives you to take there (a letter, a trinket): the step, word for word. */
  readonly carry: readonly { readonly quest: string; readonly text: string }[]
  /** Short for these quests, and for the quests you are on that collect things on any map: pick them up on the way. */
  readonly find: readonly PackItem[]
  /** In your stash for quests (handed in at the Chateau, or later): keep them out of the raid. */
  readonly leave: readonly { readonly item: string; readonly have: number; readonly why: string }[]
}

export interface RaidPlan {
  readonly map: AtlasMapId
  readonly mapName: string
  readonly start: Pt
  readonly startKind: PlanStart['kind']
  /** "the spawn near Pale Quarry", "where you are". */
  readonly startLabel: string
  readonly stops: readonly (PlanStop & { readonly path: PathOut })[]
  readonly extract: ExtractPick | null
  readonly totalMin: number
  readonly raidMin: number
  readonly budgetMin: number
  readonly fits: boolean
  /** Quests left out to fit, in the order they were left out, with about how much longer each would take. */
  readonly left: readonly { readonly id: string; readonly name: string; readonly moreMin: number }[]
  /** The quests on the route. */
  readonly ids: readonly string[]
  readonly pack: Packing
  /** Balloons the player said are up were used. */
  readonly balloonsKnown: boolean
}

interface Start {
  readonly at: Pt | null
  readonly label: string
}

function startsFor(atlas: Atlas, start: PlanStart): Start[] {
  if (start.kind === 'here') return [{ at: start.at, label: 'where you are' }]
  const all = spawnPoints(atlas)
  const named = start.kind === 'spawn' ? all.find((s) => s.key === start.key) : undefined
  if (named) return [{ at: named.spot, label: `the ${named.label.charAt(0).toLowerCase()}${named.label.slice(1)}` }]
  return all.length ? all.map((s) => ({ at: s.spot, label: `the ${s.label.charAt(0).toLowerCase()}${s.label.slice(1)}` })) : [{ at: null, label: 'the first stop' }]
}

type Route = ReturnType<typeof bestRoute>

/** The route for a set of quests: the stops, the best start of those given, the order, its rough time. */
function bestRoute(atlas: Atlas, picks: readonly PlanQuest[], starts: readonly Start[], out: (p: Pt) => number) {
  const stops = stopsFor(atlas, picks)
  const n = stops.length
  const leg = (a: Pt, b: Pt) => minutesFor(atlasMetres(atlas, a, b) * DETOUR)
  const m = new Float64Array(n * n)
  for (let i = 0; i < n; i++) for (let j = 0; j < n; j++) m[i * n + j] = leg(stops[i], stops[j])
  const o = Float64Array.from(stops, (p) => out(p))
  // With many spawns, try the few nearest the stops.
  const nearest = (st: Start) => (st.at ? Math.min(...stops.map((p) => leg(st.at!, p))) : 0)
  const tried = starts.length > SPAWNS_TRIED ? [...starts].sort((a, b) => nearest(a) - nearest(b)).slice(0, SPAWNS_TRIED) : starts
  let best: { start: Start; order: PlanStop[]; t: number } | null = null
  for (const st of tried) {
    // No spawn on the map: start at the stop that makes the rest quickest.
    const sv = st.at ? Float64Array.from(stops, (p) => leg(st.at!, p)) : new Float64Array(n)
    const r = orderStops(n, sv, m, o)
    const t = r.t + n * STOP_MIN + COUNTDOWN_MIN
    if (!best || t < best.t) best = { start: st, order: r.order.map((i) => stops[i]), t }
  }
  return best!
}

/** One route through the quests ticked that fits the raid time (leaving out the quests that cost the most until it does), and what to pack. */
export function planRaid(atlas: Atlas, input: RaidPlanInput): RaidPlan | null {
  let picks = plannableQuests(atlas, input.book).filter((p) => input.ids.includes(p.quest.id))
  if (!picks.length) return null
  const all = balloons(atlas)
  const pool = input.active?.length ? all.filter((b) => input.active!.includes(b.key)) : all
  const out = (p: Pt) => (pool.length ? Math.min(...pool.map((b) => minutesFor(atlasMetres(atlas, p, b.spot) * DETOUR))) : 0)
  const budget = Math.max(1, input.raidMin - SPARE_MIN)
  const starts = startsFor(atlas, input.start)
  const grid = costGrid(atlas, input.dangers, 'best')
  const realise = (r: Route) => {
    const from = r.start.at ?? r.order[0]
    let at: Pt = from
    const stops = r.order.map((s) => {
      const path = pathOut(atlas, gridPath(grid, at, s), input.dangers)
      at = s
      return { ...s, path }
    })
    const extract = stops.length ? extractPlan(atlas, at, input.dangers, 'best', input.active ?? []).pick : null
    const totalMin = stops.reduce((t, s) => t + s.path.minutes + STOP_MIN, 0) + (extract ? extract.path.minutes + COUNTDOWN_MIN : 0)
    return { from, stops, extract, totalMin }
  }
  // The ways round danger are worked out only once the rough time fits (they take the longest).
  let route = bestRoute(atlas, picks, starts, out)
  let real = route.t <= budget ? realise(route) : null
  const left: { p: PlanQuest; moreMin: number }[] = []
  while (picks.length > 1 && (!real || real.totalMin > budget)) {
    let drop: { p: PlanQuest; r: Route } | null = null
    for (const p of picks) {
      const r = bestRoute(atlas, picks.filter((x) => x !== p), starts, out)
      if (!drop || r.t < drop.r.t) drop = { p, r }
    }
    left.push({ p: drop!.p, moreMin: Math.max(0, route.t - drop!.r.t) })
    picks = picks.filter((x) => x !== drop!.p)
    route = drop!.r
    real = route.t <= budget ? realise(route) : null
  }
  real ??= realise(route)
  // Leaving one out can make room for one left out before it: put back what still fits (the last left out first).
  if (real.totalMin <= budget)
    for (const l of [...left].reverse()) {
      const r = bestRoute(atlas, [...picks, l.p], starts, out)
      if (r.t > budget) continue
      const tried = realise(r)
      if (tried.totalMin > budget) continue
      picks = [...picks, l.p]
      route = r
      real = tried
      left.splice(left.indexOf(l), 1)
    }
  const quests = picks.map((p) => p.quest)
  return {
    map: atlas.map,
    mapName: atlas.name,
    start: real.from,
    startKind: input.start.kind,
    startLabel: route.start.label,
    stops: real.stops,
    extract: real.extract,
    totalMin: real.totalMin,
    raidMin: input.raidMin,
    budgetMin: budget,
    fits: real.totalMin <= budget,
    left: left.map((l) => ({ id: l.p.quest.id, name: l.p.quest.name, moreMin: l.moreMin })),
    ids: quests.map((q) => q.id),
    pack: packingFor(atlas, quests, input.book),
    balloonsKnown: !!input.active?.length && pool.length > 0,
  }
}

// --- Packing ---------------------------------------------------------------------------------------

/** What to bring for these quests on this map, what to find on the way (for them and the quests you are on) and what to leave in the stash. */
export function packingFor(atlas: Atlas, quests: readonly Quest[], book: StashBook): Packing {
  const got = (item: string) => have(book, item) + (book.haul[item] ?? 0)
  const lists = { keys: new Map<string, { need: number; for: Set<string> }>(), bring: new Map<string, { need: number; for: Set<string> }>(), find: new Map<string, { need: number; for: Set<string> }>() }
  const add = (list: keyof typeof lists, item: string, n: number, quest: string) => {
    const e = lists[list].get(item) ?? { need: 0, for: new Set<string>() }
    e.need += n
    e.for.add(quest)
    lists[list].set(item, e)
  }
  const carry: { quest: string; text: string }[] = []
  for (const q of quests)
    for (const s of q.steps) {
      // Steps on this map, and steps on no map in particular (collect anywhere); not the ones on other maps.
      const here = s.map === atlas.map
      if (!here && s.map !== null) continue
      const items = s.items.filter(([i]) => !isKey(i))
      for (const [item, n] of s.items) if (isKey(item)) add('keys', item, n, q.name)
      if (s.kind === 'deliver') {
        if (!here) continue
        if (items.length) for (const [item, n] of items) add('bring', item, n, q.name)
        else carry.push({ quest: q.name, text: s.text })
      } else for (const [item, n] of items) add('find', item, n, q.name)
    }
  // The quests you are on that are not on the route: what they collect here or anywhere can be picked up too.
  const onRoute = new Set(quests.map((q) => q.id))
  for (const id of book.active) {
    const q = questById(id)
    if (!q || onRoute.has(id) || book.done.includes(id)) continue
    for (const s of q.steps) if (s.kind !== 'deliver' && (s.map === atlas.map || s.map === null)) for (const [item, n] of s.items) if (!isKey(item)) add('find', item, n, q.name)
  }
  const rows = (list: keyof typeof lists): PackItem[] => [...lists[list]].map(([item, e]) => ({ item, need: e.need, have: got(item), for: [...e.for] })).sort((a, b) => a.item.localeCompare(b.item))
  const keys = rows('keys')
  const bring = rows('bring')
  const taken = new Set([...keys, ...bring].map((r) => r.item))
  const leave = stashPlan(book)
    .keep.filter((k) => !taken.has(k.item) && (k.why.startsWith('for ') || k.why.startsWith('later quests')))
    .map((k) => ({ item: k.item, have: k.keep, why: k.why }))
  return { keys, bring, carry, find: rows('find').filter((r) => r.have < r.need), leave }
}

// --- In words and on the map ------------------------------------------------------------------------

const count = (n: number, item: string) => (n === 1 ? item : `${n} ${item}`)
const haveWords = (r: PackItem) => (r.have >= r.need ? '' : r.have ? ` (you have ${r.have})` : ' (you have none)')

/** A stop in words: the place, its quests and what each is, a locked door there. */
export function stopWords(s: PlanStop): string {
  const qs = s.quests.map((q) => (q.what ? `${q.name}: ${q.what}` : q.name)).join('; ')
  return `${s.place}${s.u ? ' (below ground)' : ''} (${qs}${s.doors.length ? `; locked door: ${s.doors.join(', ')}` : ''})`
}

/** The packing list in one line. */
export function packLine(p: Packing): string {
  const bring = [...p.keys, ...p.bring].map((r) => `${count(r.need, r.item)}${haveWords(r)}`)
  const parts = [
    bring.length ? `Bring: ${bring.join(', ')}.` : '',
    p.carry.length ? `Take what the quest gives you: ${p.carry.map((c) => `${c.text.replace(/[.\s]+$/, '')} (${c.quest})`).join('; ')}.` : '',
    p.find.length ? `Find on the way: ${p.find.map((r) => count(r.need - r.have, r.item)).join(', ')}.` : '',
    p.leave.length ? `Leave in the stash: ${p.leave.map((l) => count(l.have, l.item)).join(', ')}.` : '',
  ].filter(Boolean)
  return parts.length ? parts.join(' ') : 'Nothing to bring for these quests.'
}

/** The plan in words (what the coach says, and the summary on the Map tab). */
export function raidPlanLine(plan: RaidPlan): string {
  if (!plan.stops.length) return 'Nothing to plan: none of these quests has an objective on this map.'
  const legs = plan.stops.map((s, i) => `${i + 1}. ${stopWords(s)}`).join('; ')
  const out = plan.extract ? ` Then out: ${plan.extract.label}, ${roundM(plan.extract.path.metres)} m.` : ''
  const time = plan.fits ? `about ${Math.round(plan.totalMin)} min of your ${Math.round(plan.raidMin)}` : `about ${Math.round(plan.totalMin)} min, more than your ${Math.round(plan.raidMin)}-minute raid`
  const left = plan.left.length ? ` Left out to fit: ${plan.left.map((l) => `${l.name} (about ${Math.max(1, Math.round(l.moreMin))} min more)`).join(', ')}.` : ''
  return `Raid plan on ${plan.mapName}, from ${plan.startLabel}: ${time}. ${legs}.${out}${left} ${packLine(plan.pack)} It is on your map.`
}

/** The plan's spots and lines for the map: the start, the numbered stops and the balloon. */
export function raidPlanDrawing(plan: RaidPlan): { spots: HSpot[]; paths: HPath[] } {
  const start: HSpot = plan.startKind === 'here' ? { label: 'You', x: plan.start.x, y: plan.start.y, cat: 'you' } : { label: `Start: ${plan.startLabel.replace(/^the /, '')}`, x: plan.start.x, y: plan.start.y, cat: 'spawn' }
  return {
    spots: [
      start,
      ...plan.stops.map((s, i) => ({ label: s.place, x: s.x, y: s.y, cat: 'quest' as const, note: s.quests.map((q) => (q.what ? `${q.name}: ${q.what}` : q.name)).join(' · '), step: i + 1, ...(s.u ? { u: 1 as const } : {}) })),
      ...(plan.extract ? [{ label: plan.extract.label, x: plan.extract.spot.x, y: plan.extract.spot.y, cat: 'extract' as const, note: 'the way out' }] : []),
    ],
    paths: [
      ...plan.stops.map((s, i) => ({ pts: s.path.pts, label: `${i + 1} · ${roundM(s.path.metres)} m · ${minText(s.path.minutes)}`, kind: 'run' as const })),
      ...(plan.extract ? [{ pts: plan.extract.path.pts, label: `out · ${roundM(plan.extract.path.metres)} m`, kind: 'extract' as const }] : []),
    ],
  }
}

// --- Quests over several raids ------------------------------------------------------------------------

export interface QuestRaid {
  readonly map: AtlasMapId
  readonly mapName: string
  readonly ids: readonly string[]
  readonly names: readonly string[]
  readonly totalMin: number
}

/**
 * The quests you are on, split into raids: the map with the most of them first, as many as fit one raid there
 * (the planner leaves out the costliest), the rest in the next raid on that map; then the next map. Quests a map
 * cannot route (no objective on any map you have) are named in `elsewhere`.
 */
export function questRaids(atlases: readonly Atlas[], book: StashBook, raidMin: number, maxRaids = 6): { raids: QuestRaid[]; elsewhere: string[] } {
  const mine = new Set(book.active)
  const per = atlases
    .map((a) => ({ atlas: a, ids: plannableQuests(a, book).filter((p) => mine.has(p.quest.id)).map((p) => p.quest.id) }))
    .filter((x) => x.ids.length)
  const placed = new Set<string>()
  const raids: QuestRaid[] = []
  while (raids.length < maxRaids) {
    const left = per.map((x) => ({ ...x, ids: x.ids.filter((id) => !placed.has(id)) })).filter((x) => x.ids.length)
    if (!left.length) break
    left.sort((a, b) => b.ids.length - a.ids.length || a.atlas.name.localeCompare(b.atlas.name))
    const { atlas, ids } = left[0]
    const plan = planRaid(atlas, { ids, book, raidMin, start: { kind: 'best' }, dangers: [] })
    // A quest that does not fit even alone still gets a raid of its own.
    const take = plan?.ids.length ? plan.ids : ids.slice(0, 1)
    for (const id of take) placed.add(id)
    raids.push({ map: atlas.map, mapName: atlas.name, ids: take, names: take.map((id) => questById(id)?.name ?? id), totalMin: plan?.ids.length ? plan.totalMin : 0 })
  }
  const elsewhere = [...mine].filter((id) => !placed.has(id)).map((id) => questById(id)?.name ?? id)
  return { raids, elsewhere }
}

export function questRaidsLine(r: { raids: readonly QuestRaid[]; elsewhere: readonly string[] }): string {
  if (!r.raids.length) return r.elsewhere.length ? `None of your quests have a spot on a map yet: ${r.elsewhere.join(', ')}.` : 'Press “I’m on it” on some quests first.'
  const lines = r.raids.map((x, i) => `Raid ${i + 1}, ${x.mapName}: ${x.names.join(', ')}${x.totalMin ? ` (about ${Math.round(x.totalMin)} min)` : ''}`)
  return `${lines.join('. ')}.${r.elsewhere.length ? ` Not planned yet (no spot on a map, or more raids needed): ${r.elsewhere.join(', ')}.` : ''}`
}
