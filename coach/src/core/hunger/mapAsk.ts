// HUNGER questions about the map, answered from the place atlas: where a place, quest, item or kind of spot
// is; where you are and how far things are; a loot run from where you are; the way out (fastest, safest or
// a balance); the way to a place. Each answer says what to draw on the Map tab and the Companion's screen.
// Statements change this raid's map state: "the balloon near Sarlat Village is up", "looted the mill",
// "clear the map".

import { CAT_WORDS, atlasMetres, bearing, itemSpots, locationNamed, locationsLike, nearWords, regionIn, roundM, spotLabel, whereLine, type Atlas, type AtlasCat, type AtlasMapId, type AtlasSpot, type HPath, type HSpot } from './atlas.ts'
import { catalogueItem, catalogueNamed, realLook, whereParts } from './catalogue.ts'
import { CHECK_REACH, DEFAULT_CHECK_VIEW, checkLine, checkSpots, keyRound, keyRoundLine, keySpotFor, keySpots, keyToTick, KEY_CAUTION, viewChecks, viewSaid, type CheckView } from './checks.ts'
import { UNNAMED_KEY, findsOf, rateWords, spotLog, type KeyLog } from './keyLog.ts'
import { keyFoundSaid, keyLogLine, keyStats } from './keyLogView.ts'
import { MAPS, norm, poiNamed } from './data.ts'
import { currentQuests, giverNamed, have, itemNamed, questFromObjective, questItems, questNamed, questPlaces, questState, spotsOfQuest, type Quest, type StashBook } from './quests.ts'
import type { Party } from './raid.ts'
import { planRaid, plannableQuests, raidPlanDrawing, raidPlanLine, type RaidPlan } from './raidPlan.ts'
import {
  balloons,
  costGrid,
  dangersFrom,
  extractDrawing,
  extractLine,
  extractPlan,
  focusFrom,
  fromWords,
  gridPath,
  minText,
  minutesFor,
  pathOut,
  planRun,
  routeSpots,
  runLine,
  runPaths,
  scorePlaces,
  whyOf,
  type Balloon,
  type Pt,
  type RouteMode,
  type Sighting,
} from './routes.ts'

/** The loot run the player is on: its stops and the balloon at the end (atlas fractions). */
export interface RouteMemo {
  readonly map: AtlasMapId
  readonly stops: readonly { readonly label: string; readonly x: number; readonly y: number }[]
  readonly extract: { readonly label: string; readonly x: number; readonly y: number } | null
}

export interface MapCtx {
  /** The map being raided (its id). */
  readonly map: string
  readonly atlases: Readonly<Partial<Record<AtlasMapId, Atlas>>>
  /** Where the player is on that map, in atlas fractions. */
  readonly me: Pt | null
  readonly book: StashBook
  /** Players, shots and danger reported this raid, in atlas fractions. */
  readonly sightings: readonly Sighting[]
  readonly minutesIn: number | null
  readonly minutesLeft: number | null
  readonly party: Party
  /** Balloons the player said are up this raid (balloonKey). */
  readonly active: readonly string[]
  /** Places looted this raid. */
  readonly visited: readonly string[]
  /** Key spawns and other checks ticked this raid (their ids). */
  readonly checked?: readonly string[]
  /** What the player chose to see in the check list (kinds, reach, on the map). */
  readonly view?: CheckView
  /** The player's own key log (checks and finds per key spot). */
  readonly keyLog?: KeyLog | null
  /** Keys the player said a spot gave them this raid. */
  readonly found?: readonly KeyFind[]
  readonly route: RouteMemo | null
  /** The quest objective read off the screen (the tracker in the corner), when there is one. */
  readonly objective?: string | null
  /** How long a raid lasts (Coach settings), for a raid plan made before the raid timer runs. */
  readonly raidLength?: number
}

/** A key a spot gave the player this raid: the spot's check id and the key's name. */
export interface KeyFind {
  readonly id: string
  readonly key: string
}

/** What to draw: spots and lines in atlas fractions on one map. */
export interface MapShow {
  readonly map: AtlasMapId
  readonly title: string
  readonly caption?: string
  readonly spots: readonly HSpot[]
  readonly paths?: readonly HPath[]
  /** The quests drawn (ids): one ticked done comes off the map. */
  readonly quests?: readonly string[]
  /** The quests you are on: the drawing follows that list as you start and finish quests. */
  readonly mine?: boolean
}

/** At most this many quests are drawn at once (more would bury the map). */
export const QUESTS_DRAWN = 6

export interface MapAnswer {
  readonly text: string
  readonly show: MapShow | null
  /** A loot run to remember for "where next" (null forgets it). */
  readonly route?: RouteMemo | null
  /** Balloons up this raid (the whole list). */
  readonly active?: readonly string[]
  /** Places looted this raid (the whole list). */
  readonly visited?: readonly string[]
  /** Checks ticked this raid (the whole list). */
  readonly checked?: readonly string[]
  /** The check view after a spoken change ("only show keys", "checks on the map"). */
  readonly view?: CheckView
  /** Keys found at key spots this raid (the whole list), after "found a gold key". */
  readonly found?: readonly KeyFind[]
  /** Take the drawing off the map. */
  readonly clear?: boolean
  /** The answer needs this map's place positions, which are not on this computer yet. */
  readonly needsAtlas?: AtlasMapId
  /** The quest an on-screen objective belongs to. */
  readonly quest?: string
  /** Where the player said they are (atlas fractions on the map being raided). */
  readonly me?: Pt
  /** A raid plan through the player's quests (the Map tab's Plan tab shows it with the packing list). */
  readonly raidPlan?: RaidPlan
}

const MAP_IDS = MAPS.map((m) => m.id)
const mapName = (id: string) => MAPS.find((m) => m.id === id)?.name ?? id
const isMapId = (id: string): id is AtlasMapId => (MAP_IDS as readonly string[]).includes(id)

const clean = (q: string) =>
  q
    .toLowerCase()
    .replace(/[’]/g, "'")
    .replace(/^(?:coach|hey coach|ok coach)[,\s]+/, '')
    .replace(/[?!.]+$/, '')
    .replace(/\s+/g, ' ')
    .trim()

/** A map the question names ("on Sombre Forest", "in the forest"). */
function mapIn(q: string): AtlasMapId | null {
  const n = norm(q)
  const hit = MAPS.find((m) => n.includes(norm(m.name)))
  if (hit && isMapId(hit.id)) return hit.id
  if (/\b(the )?forest\b/.test(q) && !/\bforest (?:camp|massacre)\b/.test(q)) return 'sombre-forest'
  if (/\bthe farm map\b|\bfarm map\b/.test(q)) return 'sarlat-farm'
  if (/\bbridge map\b/.test(q)) return 'jacques-bridge'
  return null
}

/** Without the map's place positions: say how to get them. */
export const needAtlasLine = (map: string) => `To see it on the map, press "Get place positions" on the Map tab (one download of ${mapName(map)} from hungermap.wiki, a fan atlas built from the game's data; kept on this PC).`

const noMe = (map: string) => `Where are you on ${mapName(map)}? Open the in-game map and press Locate me, say "I'm at" a place, or click your spot on the Map tab.`

// --- Drawing --------------------------------------------------------------------------------------

const you = (me: Pt | null): HSpot[] => (me ? [{ label: 'You', x: me.x, y: me.y, cat: 'you' }] : [])

function hspot(atlas: Atlas, s: AtlasSpot, label = spotLabel(s), extra: Partial<HSpot> = {}): HSpot {
  return { label, x: s.x, y: s.y, cat: s.c, note: whereLine(atlas, s, s.c === 'location' ? s : undefined), ...(s.u ? { u: 1 as const } : {}), ...extra }
}

/** Nearest first (to you, when known), at most `n`. */
function nearestFirst<T extends Pt>(spots: readonly T[], me: Pt | null, n = 150): T[] {
  return me ? [...spots].sort((a, b) => Math.hypot(a.x - me.x, a.y - me.y) - Math.hypot(b.x - me.x, b.y - me.y)).slice(0, n) : spots.slice(0, n)
}

/** A short visiting order for a few spots (every order for up to seven; nearest-next for more). */
export function tourOrder<T extends Pt>(spots: readonly T[], from: Pt | null): T[] {
  if (spots.length <= 1) return [...spots]
  const d = (a: Pt, b: Pt) => Math.hypot(a.x - b.x, a.y - b.y)
  if (spots.length > 7 || !from) {
    const left = [...spots]
    const out: T[] = []
    let at: Pt = from ?? left[0]
    while (left.length) {
      left.sort((a, b) => d(at, a) - d(at, b))
      at = left.shift()!
      out.push(at as T)
    }
    return out
  }
  let best: { order: T[]; len: number } | null = null
  const perm = (rest: T[], acc: T[], len: number, at: Pt) => {
    if (best && len >= best.len) return
    if (!rest.length) {
      best = { order: acc, len }
      return
    }
    for (let i = 0; i < rest.length; i++) perm([...rest.slice(0, i), ...rest.slice(i + 1)], [...acc, rest[i]], len + d(at, rest[i]), rest[i])
  }
  perm([...spots], [], 0, from)
  return best!.order
}

const distLine = (atlas: Atlas, me: Pt | null, s: Pt) => (me ? `${roundM(atlasMetres(atlas, me, s))} m ${bearing(me, s)} of you (${minText(minutesFor(atlasMetres(atlas, me, s)))})` : null)

// --- Statements: balloons up, looted places, clear ------------------------------------------------

/** The balloons a phrase names: by their label ("north of Deadcliff Camp") or the place they are near. */
export function balloonsNamed(atlas: Atlas, text: string): Balloon[] {
  const all = balloons(atlas)
  const t = norm(text)
  const byLabel = all.filter((b) => t.includes(norm(b.label.replace(/^Balloon /, ''))))
  if (byLabel.length) return byLabel
  const out: Balloon[] = []
  for (const part of text.split(/\s*(?:,|\band\b|&|\bplus\b)\s*/)) {
    const loc = locationNamed(atlas, part)
    if (!loc) continue
    const near = all.filter((b) => b.near && b.near.n === loc.n)
    const pick = near.length ? near : [...all].sort((a, b) => atlasMetres(atlas, a.spot, loc) - atlasMetres(atlas, b.spot, loc)).filter((b) => atlasMetres(atlas, b.spot, loc) < 300).slice(0, 1)
    for (const b of pick) if (!out.includes(b)) out.push(b)
  }
  return out
}

/** "the balloon near Sarlat Village is up", "looted the mill", "clear the map". Null for anything else. */
export function mapSaid(question: string, ctx: MapCtx): MapAnswer | null {
  const q = clean(question)
  if (/^(?:clear|hide|reset|remove) (?:the |my )?(?:map|highlights?|route|run|marks|markers|drawing)$/.test(q)) return { text: 'Map cleared.', show: null, clear: true, route: null }
  const atlas = isMapId(ctx.map) ? (ctx.atlases[ctx.map] ?? null) : null
  // "Only show keys", "hide loot", "checks on the map", "check the whole map": the check view.
  const viewed = viewSaid(q, ctx.view ?? DEFAULT_CHECK_VIEW)
  if (viewed) return { text: viewed.text, show: null, view: viewed.view }
  // "I'm at Black Wood Mill", "we're by the Pale Quarry balloon".
  const at = q.match(/^(?:i'?m|i am|im|we'?re|we are|were)\s+(?:at|in|by|near|on|inside|next to|outside)\s+(?:the\s+)?(.+)$/)?.[1]
  if (at && atlas && !/\b(solo|duo|trio|stash|base|chateau|raid|expedition|map)\b/.test(at)) {
    const loc = locationNamed(atlas, at)
    const b = !loc && /\bballoon\b/.test(at) ? balloonsNamed(atlas, at.replace(/\bballoon\b/, ''))[0] : null
    const spot = loc ?? b?.spot ?? null
    if (spot) {
      const label = loc ? loc.n : b!.label
      return { text: `Got it: you're at ${label} on ${atlas.name}. Ask "loot run", "safest way out" or "how far is …".`, show: { map: atlas.map, title: 'You', spots: [{ label: 'You', x: spot.x, y: spot.y, cat: 'you' }] }, me: { x: spot.x, y: spot.y } }
    }
  }
  // Balloons up (or down) this raid.
  const up = q.match(/^(?:the )?(?:balloons? (?:up|active|live) (?:is|are|:)|active balloons? (?:is|are)|balloons? (?:that are |which are )?up (?:is|are)?)\s*(.+)$/) ?? null
  const one = q.match(/^(?:the )?(.+?)\s+balloons?\s+(?:is|are|'s)\s+(up|active|live|open|here|down|gone|not up|closed|off)$/) ?? q.match(/^(?:the )?balloons?\s+(?:near|at|by|in|on|next to|close to)?\s*(.+?)\s+(?:is|are|'s)\s+(up|active|live|open|here|down|gone|not up|closed|off)$/)
  if (up || one) {
    if (!atlas) return { text: `Noted. ${needAtlasLine(ctx.map)}`, show: null, needsAtlas: isMapId(ctx.map) ? ctx.map : undefined }
    const named = balloonsNamed(atlas, (up ? up[1] : one![1]).replace(/^(?:near|at|by|the)\s+/, ''))
    if (!named.length) return { text: `Which balloon? Name the place it is near, like "the balloon near ${balloons(atlas)[0]?.near?.n ?? 'Sarlat Village'} is up".`, show: null }
    const off = !!one && /down|gone|not up|closed|off/.test(one[2])
    const keys = named.map((b) => b.key)
    const active = up ? keys : off ? ctx.active.filter((k) => !keys.includes(k)) : [...new Set([...ctx.active, ...keys])]
    const listed = balloons(atlas).filter((b) => active.includes(b.key))
    const words = named.map((b) => b.label).join(' and ')
    return {
      text: off ? `Got it: ${words} ${named.length > 1 ? 'are' : 'is'} not up.` : `Got it: ${words} ${named.length > 1 ? 'are' : 'is'} up this raid.${ctx.me ? ' Ask "safest way out" for the route.' : ''}`,
      active,
      show: listed.length ? { map: atlas.map, title: 'Balloons up this raid', spots: [...you(ctx.me), ...listed.map((b) => hspot(atlas, b.spot, b.label))] } : null,
    }
  }
  // "Found a gold key", "got the crypt key at the undercroft": logged against the key spot it came from, and the spot ticked.
  const kf = keyFoundSaid(q)
  if (kf && atlas) {
    const place = kf.where ? locationNamed(atlas, kf.where) : null
    const from = place ?? ctx.me
    if (!from) return { text: `Which spot gave it? ${noMe(atlas.map)} Or say "found a key at" a place, or press Found a key on its line.`, show: null }
    const spot = keySpotFor(atlas, from, kf.key, ctx.found ?? [])
    if (!spot) return { text: `The map data has no key spot within reach of ${place ? place.n : 'you'}, so where it came from is not logged.`, show: null }
    const key = kf.key ?? (spot.keys?.length === 1 ? spot.keys[0] : UNNAMED_KEY)
    const was = spotLog(ctx.keyLog, atlas.map, spot.id)
    const ticked = (ctx.checked ?? []).includes(spot.id)
    const by = nearWords(atlas, spot) ?? `in ${regionIn(atlas, spot)}`
    // One find per check: a second key from the same spot in the same raid is not counted twice.
    if (ticked && (ctx.found ?? []).some((f) => f.id === spot.id)) return { text: `The key spot ${by} already has a key logged this raid.`, show: null }
    const checks = (was?.checks ?? 0) + (ticked ? 0 : 1)
    return {
      text: `Logged: ${key} from the key spot ${by}. Yours there: ${rateWords(Math.max(checks, findsOf(was) + 1), findsOf(was) + 1)}.`,
      checked: [...new Set([...(ctx.checked ?? []), spot.id])],
      found: [...(ctx.found ?? []), { id: spot.id, key }],
      show: null,
    }
  }
  // "Checked the key spot", "key spawn empty", "no key here": tick the nearest key spawn not ticked yet.
  const keyDone =
    q.match(/^(?:i |we |i've |we've |just )?(?:checked|cleared|looted|done|did|hit|searched)\s+(?:the |that |this |a |another )?(?:key (?:spawn|spot|room|place|location)s?|keys?)(?:\s+(?:at|in|by|near|around)\s+(?:the\s+)?(.+))?$/) ??
    q.match(/^(?:the |that |this )?key (?:spawn|spot|room|place)s? (?:is |was |are )?(?:checked|done|clear|cleared|empty|looted)(?:\s+(?:at|in|by|near|around)\s+(?:the\s+)?(.+))?$/) ??
    q.match(/^(?:no keys?|nothing|empty) (?:here|there|at the key (?:spawn|spot))$/)
  if (keyDone && atlas) {
    const place = keyDone[1] ? locationNamed(atlas, keyDone[1]) : null
    const from = place ?? ctx.me
    if (!from) return { text: `Which key spot? ${noMe(atlas.map)} Or say "checked the key spot at" a place.`, show: null }
    const hit = keyToTick(atlas, from, ctx.checked ?? [])
    if (!hit) return { text: `No key spawn left to tick within reach of ${place ? place.n : 'you'}.`, show: null }
    const checked = [...new Set([...(ctx.checked ?? []), hit.id])]
    const round = keyRound(atlas, { x: hit.x, y: hit.y }, checked, ctx.keyLog ?? null)
    const next = round.spots.filter((c) => !c.done).sort((x, y) => x.m - y.m)[0]
    return {
      text: `Ticked: the key spawn ${nearWords(atlas, hit) ?? `in ${regionIn(atlas, hit)}`} (${round.done} of ${round.spots.length} on ${atlas.name}).${next ? ` Next key spawn: ${roundM(next.m)} m ${next.dir}${next.u ? ', below ground' : ''}.` : ' That is every key spawn on this map.'}`,
      checked,
      show: null,
    }
  }
  // "Looted the mill", "done with Black Wood Mill", "cleared the garrison".
  const looted = q.match(/^(?:i |we |i've |we've |just )?(?:looted|cleared|emptied|done with|finished (?:looting )?|checked|been to|visited)\s+(?:the\s+)?(.+)$/)
  if (looted && atlas) {
    const route = ctx.route && ctx.route.map === atlas.map ? ctx.route : null
    const onRoute = route?.stops.find((s) => norm(looted[1]).includes(norm(s.label)) || norm(s.label).includes(norm(looted[1])))
    // "Looted the watchtower": of the places that fit, the next on the run, else the nearest to you.
    const loose = (): AtlasSpot | null => {
      const t = findTarget(atlas, looted[1], ctx)
      if (!t || !(t.kind === 'place' || t.kind === 'places')) return null
      const fresh = t.spots.filter((s) => !ctx.visited.includes(s.n))
      const pool = fresh.length ? fresh : t.spots
      const onRun = route?.stops.find((r) => !ctx.visited.includes(r.label) && pool.some((s) => s.n === r.label))
      return (onRun ? pool.find((s) => s.n === onRun.label) : undefined) ?? (ctx.me ? nearestFirst(pool, ctx.me, 1)[0] : pool[0]) ?? null
    }
    const loc = onRoute ? null : (locationNamed(atlas, looted[1]) ?? loose())
    const name = onRoute?.label ?? loc?.n
    if (!name) return null
    const visited = [...new Set([...ctx.visited, name])]
    // The next stop after the one looted (the run's order), else one skipped earlier.
    const at = route ? route.stops.findIndex((s) => s.label === name) : -1
    const next = route ? (route.stops.slice(at + 1).find((s) => !visited.includes(s.label)) ?? route.stops.find((s) => !visited.includes(s.label))) : null
    const me = onRoute ? { x: onRoute.x, y: onRoute.y } : loc ? { x: loc.x, y: loc.y } : ctx.me
    return {
      text: `Got it: ${name} looted.${next ? ` Next: ${next.label}, ${roundM(atlasMetres(atlas, me!, next))} m ${bearing(me!, next)}.` : route ? ` Run done: head out${route.extract ? ` to ${route.extract.label}` : ''}.` : ''}`,
      visited,
      show: null,
    }
  }
  return null
}

// --- Questions ------------------------------------------------------------------------------------

const ROUTE_WORDS = /\b(fastest|quickest|safest|safe|safely|best|route|path|nearest|closest|shortest|take me|lead me|guide me|how (?:do|can|should) (?:i|we) (?:get|extract|leave|reach)|head(?:ing)? (?:out|to|for)|go (?:out|to|for)|way out|get out)\b/
const EXTRACT_WORDS = /\b(extract(?:ion)?s?|exfil\w*|balloons?|dirigibles?|way out|get out|leave|escape|evac\w*)\b/
const RUN_WORDS =
  /\b(loot(?:ing)? (?:run|route|path|plan|trip)|where (?:should|do|can|could|would) (?:i|we) (?:go|loot|head|run|farm)|what do you recommend|you recommend|recommend(?:ed)? (?:a |the )?(?:run|route|loot)|best (?:loot|place|spot|area|route|run|places)|plan (?:a |my |our |the )?(?:run|route|raid|loot)|where to loot|good loot|where (?:is|are) (?:the )?(?:best|good) loot|what should (?:i|we) loot|(?:money|weapons?|meds?|medical|ammo|armou?r|quest|food|materials?) run)\b/
/** "plan my raid", "raid plan", "plan a route through my quests": one route through the quests you are on. */
const RAID_PLAN_WORDS = /\b(plan (?:a |my |our |the |this |the next |my next )?(?:raid|expedition)|raid plan|plan (?:a |the )?route (?:through|for) (?:my|our|the) quests)\b/
const NEXT_WORDS = /\b(where next|what next|next stop|where now|where to next|go next|next place|where should (?:i|we) go next|where do (?:i|we) go next)\b/

/** "what should I check here", "anything worth looting near me", "what's around the mill": the checks around a spot. */
const CHECK_WORDS =
  /\b(?:what (?:should|do|can|shall|could) (?:i|we) (?:check|search|open)|what to check|check ?list|must[- ]checks?|(?:what|anything|something)\b.*\b(?:worth|good|check|loot|search|open)\w*\b.*\b(?:here|near(?:by)?|around|close|this (?:area|place|spot))|what(?:'s| is| are)? (?:near|around|close to) (?:me|us|here)|(?:loot|checks?|things to check|spots?) (?:near|around|close to) (?:me|us|here)|^(?:check|loot|search) (?:here|near me|nearby|around here|this area|around me)$)\b/
/** "where do keys spawn", "key spots", "where can I find a gold key": the key spawns on the map (not the doors). */
const KEY_WORDS = /\bkey (?:spawns?|spots?|locations?|places?|round|run|rooms?)\b|\bwhere\b.*\bkeys?\b|\b(?:find|get|farm|need) (?:a |an |the |some |more )?(?:[a-z']+ ){0,3}keys?\b|\bkeys? (?:spawn|drop|come from)\b|\bdungeon keys?\b/

/** Which way out the question wants. */
export function routeMode(q: string): RouteMode {
  if (/\b(safe|safest|safely|quiet|avoid|without (?:fighting|players)|stealth)\b/.test(q)) return 'safest'
  if (/\b(fast|fastest|quick|quickest|nearest|closest|shortest|asap|hurry|now)\b/.test(q)) return 'fastest'
  return 'best'
}

/** Questions about the map: null when the question is not one. */
/**
 * The way from where you are to a point on the map (somewhere clicked on the Map tab), round the danger
 * reported this raid, in the mode asked. `ctx.map` is the map the point is on. Null without that map's
 * place positions.
 */
export function routeToPoint(ctx: MapCtx, goal: Pt, label: string, mode: RouteMode = 'best'): MapAnswer | null {
  const atlas = isMapId(ctx.map) ? (ctx.atlases[ctx.map] ?? null) : null
  if (!atlas) return null
  const spot: HSpot = { label, x: goal.x, y: goal.y, cat: 'pin' }
  const me = ctx.me
  if (!me) return { text: noMe(atlas.map), show: { map: atlas.map, title: label, spots: [spot] } }
  const dangers = dangersFrom(atlas, ctx.sightings, ctx.minutesIn)
  const path = pathOut(atlas, gridPath(costGrid(atlas, dangers, mode), me, goal), dangers)
  const near = path.near.length ? ` Closest to danger: ${path.near.map((n) => `${roundM(n.m)} m from ${n.why}`).join('; ')}.` : ''
  const how = mode === 'safest' ? 'Safest way' : mode === 'fastest' ? 'Fastest way' : 'The way'
  return {
    text: `${how} to ${label}: ${roundM(path.metres)} m ${bearing(me, goal)}, ${minText(path.minutes)} at a steady run.${near} The route is on your map.`,
    show: { map: atlas.map, title: `To ${label}`, spots: [...you(me), spot], paths: [{ pts: path.pts, label: `${roundM(path.metres)} m · ${minText(path.minutes)}`, kind: 'run' }] },
  }
}

export function mapAsk(question: string, ctx: MapCtx): MapAnswer | null {
  const q = clean(question)
  const named = mapIn(q)
  const mapId = named ?? (isMapId(ctx.map) ? ctx.map : null)
  const atlas = mapId ? (ctx.atlases[mapId] ?? null) : null
  const here = !named || named === ctx.map
  const me = here ? ctx.me : null
  const dangers = atlas ? dangersFrom(atlas, here ? ctx.sightings : [], here ? ctx.minutesIn : null) : []

  // Where am I?
  if (/\bwhere am i\b|\bwhere are we\b/.test(q)) {
    if (!atlas) return null
    if (!me) return { text: noMe(atlas.map), show: null }
    return { text: `You are ${whereLine(atlas, me)} on ${atlas.name}.`, show: { map: atlas.map, title: 'You', spots: you(me) } }
  }

  // The way out.
  if (EXTRACT_WORDS.test(q) && ROUTE_WORDS.test(q) && !/\bhow (?:do|does) (?:extract\w*|balloons?) work\b|\bwhat (?:is|are) (?:a |the )?balloons?\b/.test(q)) {
    if (!mapId) return null
    if (!atlas) return { text: `The balloons on ${mapName(mapId)}: ${MAPS.find((m) => m.id === mapId)?.extracts.map((x) => x.name.replace(/ Dirigible$/, '')).join(', ') ?? 'not known'}. ${needAtlasLine(mapId)}`, show: null, needsAtlas: mapId }
    if (!me) return { text: noMe(atlas.map), show: { map: atlas.map, title: `Balloons on ${atlas.name}`, spots: balloons(atlas).map((b) => hspot(atlas, b.spot, b.label)) } }
    const mode = routeMode(q)
    const plan = extractPlan(atlas, me, dangers, mode, here ? ctx.active : [])
    const draw = extractDrawing(plan, me)
    return { text: extractLine(plan, me, here ? ctx.minutesLeft : null), show: { map: atlas.map, title: `${mode === 'fastest' ? 'Fastest' : mode === 'safest' ? 'Safest' : 'Best'} way out`, caption: plan.pick ? `${plan.pick.label}: ${roundM(plan.pick.path.metres)} m, ${minText(plan.pick.path.minutes)}` : undefined, ...draw } }
  }

  // Where next, on the run you are on.
  if (NEXT_WORDS.test(q) && atlas && ctx.route && ctx.route.map === atlas.map) {
    const left = ctx.route.stops.filter((s) => !ctx.visited.includes(s.label))
    if (left.length) {
      const n = left[0]
      const path = me ? pathOut(atlas, gridPath(costGrid(atlas, dangers, 'best'), me, n), dangers) : null
      return {
        text: `Next: ${n.label}${me ? `, ${roundM(path!.metres)} m ${bearing(me, n)} (${minText(path!.minutes)})` : ''}.${left[1] ? ` Then ${left[1].label}.` : ctx.route.extract ? ` Then out: ${ctx.route.extract.label}.` : ''} Say "looted ${n.label}" when you are done there.`,
        show: { map: atlas.map, title: `Next: ${n.label}`, spots: [...you(me), { label: n.label, x: n.x, y: n.y, cat: 'location', step: ctx.route.stops.indexOf(n) + 1 }], paths: path ? [{ pts: path.pts, label: `${roundM(path.metres)} m`, kind: 'run' }] : [] },
      }
    }
    if (me && atlas) {
      const plan = extractPlan(atlas, me, dangers, 'best', here ? ctx.active : [])
      return { text: `Your run is done. ${extractLine(plan, me, here ? ctx.minutesLeft : null)}`, show: { map: atlas.map, title: 'Way out', ...extractDrawing(plan, me) } }
    }
  }

  // The player's own key log: "my key log", "key hit rate", "how many keys have I found", "my best key spot".
  if (/\bkey (?:log|stats?|hit ?rate|record|luck|finds?)\b|\bhow many keys (?:have (?:i|we)|did (?:i|we))\b|\bmy best key (?:spot|spawn)s?\b/.test(q) && atlas) {
    const stats = keyStats(ctx.keyLog, atlas)
    const line = keyLogLine(atlas, stats)
    if (!line) return { text: `No key checks logged on ${atlas.name} yet. Tick key spawns as you check them, and say "found a gold key" (or press Found a key) when one gives you a key: your own hit rate builds up from there.`, show: null }
    const best = stats.spots.filter((x) => x.finds > 0).slice(0, 8)
    return { text: line, show: best.length ? { map: atlas.map, title: 'Your key finds', caption: 'your own log', spots: [...you(me), ...best.map((x, i) => ({ label: rateWords(x.checks, x.finds), x: x.x, y: x.y, cat: 'key' as const, step: i + 1 }))] } : null }
  }

  // Where keys can spawn (the must-checks), or one kind of key.
  if (KEY_WORDS.test(q) && !/\bdoors?\b|\b(?:sell|sells|buy|cost|worth|price|opens?|unlock\w*|used?)\b|\bfor$/.test(q) && atlas) {
    const all = keySpots(atlas, me, here ? (ctx.checked ?? []) : [], ctx.keyLog ?? null)
    const round = keyRound(atlas, me, here ? (ctx.checked ?? []) : [], ctx.keyLog ?? null)
    // One key named ("gold key", "bishop's crypt key"): the spots that can hold it. Not on this map: the item's own answer below.
    const holds = (a: Atlas, key: string) => a.spots.filter((s) => s.k?.some(([n]) => n === key))
    const known = Object.values(ctx.atlases).flatMap((a) => (a ? a.spots.flatMap((s) => (s.k ?? []).map(([n]) => n)) : []))
    const asked = [...new Set(known)].sort((x, y) => y.length - x.length).find((n) => norm(q).includes(norm(n))) ?? null
    const pool = asked ? all.filter((c) => holds(atlas, asked).some((s) => s.x === c.x && s.y === c.y)) : all.filter((c) => c.must)
    // A key that spawns on another map: say which.
    if (asked && !pool.length) {
      const elsewhere = Object.values(ctx.atlases).flatMap((a) => (a && a.map !== atlas.map && holds(a, asked).length ? [`${a.name} (${holds(a, asked).length} ${holds(a, asked).length === 1 ? 'spot' : 'spots'})`] : []))
      if (elsewhere.length) return { text: `The map data shows no spot for the ${asked.replace(/^The /, '')} on ${atlas.name}. It can spawn on ${elsewhere.join(' and ')}.`, show: null }
    }
    if (pool.length) {
      const order = [...pool].sort((x, y) => Number(x.done) - Number(y.done) || x.m - y.m)
      const info = asked ? catalogueItem(asked) : null
      // One key: the containers the catalogue says it comes from are drawn too (the nearest of them).
      const boxes = asked && info ? nearestFirst(itemSpots(atlas, asked, info.where ?? null).spots, me, 40) : []
      const spots: HSpot[] = [...you(me), ...checkSpots(order.map((c) => ({ ...c, must: true }))), ...boxes.map((s) => hspot(atlas, s))]
      const text = asked
        ? `${asked} on ${atlas.name}: ${pool.length} ${pool.length === 1 ? 'spot' : 'spots'} can hold it${me ? `, the nearest ${roundM(order[0].m)} m ${order[0].dir}${order[0].u ? ', below ground' : ''}` : ''}: ${order[0].note.replace(/; below ground$/, '')}.${info?.where && /container|dropped|sold/i.test(info.where) ? ` Also: ${info.where}${boxes.length ? ` (${boxes.length} of those containers are on the map too)` : ''}.` : ''} ${KEY_CAUTION} This is where it can turn up, not what is there now. Shown on your map.`
        : `${keyRoundLine(atlas, round, me)} Shown on your map.`
      return { text, show: { map: atlas.map, title: asked ? `${asked}: where it can spawn` : `Key spawns on ${atlas.name}`, caption: `${pool.length} ${pool.length === 1 ? 'spot' : 'spots'}${round.done && !asked ? ` · ${round.done} checked` : ''}`, spots } }
    }
    // A map copy with no key data at all: the older answers below (containers, the reference) still serve.
  }

  // What to check around you, or around a place you name.
  if (CHECK_WORDS.test(q) && atlas) {
    const place = locationNamed(atlas, q)
    const from = place ?? me
    if (!from) {
      const round = keyRound(atlas, null, here ? (ctx.checked ?? []) : [], ctx.keyLog ?? null)
      return { text: `${noMe(atlas.map)} Then I can list what is worth checking around you.${round.spots.length ? ` On this map: ${keyRoundLine(atlas, round, null, true)}` : ''}`, show: round.spots.length ? { map: atlas.map, title: `Key spawns on ${atlas.name}`, spots: checkSpots(round.spots) } : null }
    }
    // Around you: the kinds and reach you chose for the list. Around a place you name: the short list there.
    const view = !place && ctx.view ? ctx.view : DEFAULT_CHECK_VIEW
    const set = viewChecks(atlas, from, { book: ctx.book, checked: here ? (ctx.checked ?? []) : [], log: ctx.keyLog ?? null }, { ...view, ticked: true })
    const where = place ? place.n : 'you'
    const drawn = checkSpots(set.checks)
    const reach = CHECK_REACH.find((r) => r.id === set.reach)!
    const off = set.hidden ? ` ${set.hidden} more ${set.hidden === 1 ? 'line is' : 'lines are'} hidden by your toggles (say "show everything to check").` : ''
    return {
      text: `${checkLine(set, where, atlas, Number.isFinite(reach.m) ? reach.m : null)}${off}`,
      show: drawn.length || set.nextKey ? { map: atlas.map, title: `Worth checking ${place ? `at ${place.n}` : 'near you'}`, caption: Number.isFinite(reach.m) ? `within ${reach.m} m; key spawns further` : 'the whole map', spots: [...(place ? [] : you(me)), ...(drawn.length ? drawn : checkSpots([set.nextKey!]))] } : null,
    }
  }

  // A raid plan through the quests you are on (with none on this map, a loot run below).
  if (RAID_PLAN_WORDS.test(q) && atlas) {
    const mine = plannableQuests(atlas, ctx.book).filter((p) => p.state === 'active')
    const raidMin = here && ctx.minutesLeft !== null ? ctx.minutesLeft : (ctx.raidLength ?? 25)
    const plan = mine.length ? planRaid(atlas, { ids: mine.map((p) => p.quest.id), book: ctx.book, raidMin, start: me ? { kind: 'here', at: me } : { kind: 'best' }, dangers, active: here ? ctx.active : [] }) : null
    if (plan) return { text: raidPlanLine(plan), show: { map: atlas.map, title: 'Raid plan', caption: `${plan.stops.length} stop${plan.stops.length === 1 ? '' : 's'}, about ${Math.round(plan.totalMin)} min`, ...raidPlanDrawing(plan) }, raidPlan: plan }
  }

  // A loot run.
  if (RUN_WORDS.test(q) || NEXT_WORDS.test(q)) {
    if (!mapId) return null
    if (!atlas) {
      const m = MAPS.find((x) => x.id === mapId)
      const best = m?.pois.filter((p) => /loot|chest|key|valuable/i.test(p.notes)).slice(0, 4) ?? []
      return { text: `${best.length ? `For loot on ${mapName(mapId)}: ${best.map((p) => p.name).join(', ')}. ` : ''}${needAtlasLine(mapId)} Then I can plan a run from where you are.`, show: null, needsAtlas: mapId }
    }
    const focus = focusFrom(q)
    if (!me) {
      const top = scorePlaces(atlas, { me: { x: 0.5, y: 0.5 }, minutesLeft: null, party: ctx.party, book: ctx.book, focus, dangers, visited: here ? ctx.visited : [] }).slice(0, 5)
      return {
        text: `Best places on ${atlas.name}${focus ? ` for ${focus}` : ''}: ${top.map((p) => `${p.spot.n} (${whyOf(p) || regionIn(atlas, p.spot)})`).join('; ')}. ${noMe(atlas.map)} Then I can fit a run to your time.`,
        show: { map: atlas.map, title: `Best places on ${atlas.name}`, spots: top.map((p, i) => hspot(atlas, p.spot, p.spot.n, { note: whyOf(p), step: i + 1 })) },
      }
    }
    const plan = planRun(atlas, { me, minutesLeft: here ? ctx.minutesLeft : null, party: ctx.party, book: ctx.book, focus, dangers, visited: here ? ctx.visited : [], active: here ? ctx.active : [] })
    const route: RouteMemo = { map: atlas.map, stops: plan.stops.map((s) => ({ label: s.place.spot.n, x: s.place.spot.x, y: s.place.spot.y })), extract: plan.extract ? { label: plan.extract.label, x: plan.extract.spot.x, y: plan.extract.spot.y } : null }
    return {
      text: runLine(plan, fromWords(atlas, me)),
      show: { map: atlas.map, title: `Loot run${focus ? `: ${focus}` : ''}`, caption: `${plan.stops.length} stops, about ${Math.round(plan.totalMin)} min`, spots: routeSpots(plan), paths: runPaths(plan) },
      route,
    }
  }

  // The way to a place.
  const to = q.match(/\b(?:take me to|route to|how (?:do|can) (?:i|we) get to|way to|path to|directions to|get me to|lead me to|guide me to|go to|head to)\s+(?:the\s+)?(.+)$/)
  if (to && atlas) {
    const target = findTarget(atlas, to[1], ctx)
    if (target && target.spots.length) {
      if (!me) return { text: `${target.title}: ${whereLine(atlas, target.spots[0])}. ${noMe(atlas.map)}`, show: { map: atlas.map, title: target.title, spots: target.spots.map((s) => hspot(atlas, s)) } }
      const goal = nearestFirst(target.spots, me, 1)[0]
      const mode = routeMode(q)
      const path = pathOut(atlas, gridPath(costGrid(atlas, dangers, mode), me, goal), dangers)
      const near = path.near.length ? ` Closest to danger: ${path.near.map((n) => `${roundM(n.m)} m from ${n.why}`).join('; ')}.` : ''
      return {
        text: `${spotLabel(goal) === target.title ? target.title : `${target.title} (${spotLabel(goal)})`}: ${roundM(path.metres)} m ${bearing(me, goal)}, ${minText(path.minutes)} at a steady run.${near} The route is on your map.`,
        show: { map: atlas.map, title: `To ${target.title}`, spots: [...you(me), hspot(atlas, goal)], paths: [{ pts: path.pts, label: `${roundM(path.metres)} m · ${minText(path.minutes)}`, kind: 'run' }] },
      }
    }
    return notFound(atlas, to[1], ctx, !!named)
  }

  // How far is it?
  const far = q.match(/\b(?:how far (?:is|are|to|away is)|distance (?:to|from me to))\s+(?:the\s+)?(.+?)(?:\s+(?:from (?:me|here)|away))?$/)
  if (far && atlas) {
    const target = findTarget(atlas, far[1], ctx)
    if (target && target.spots.length) {
      if (!me) return { text: noMe(atlas.map), show: { map: atlas.map, title: target.title, spots: target.spots.map((s) => hspot(atlas, s)) } }
      const goal = nearestFirst(target.spots, me, 1)[0]
      return { text: `${target.title}: ${distLine(atlas, me, goal)}.`, show: { map: atlas.map, title: target.title, spots: [...you(me), hspot(atlas, goal)], paths: [{ pts: [me, goal], label: `${roundM(atlasMetres(atlas, me, goal))} m`, kind: 'alt' }] } }
    }
    // Not a place on the map (perhaps one of your pins): leave it to the next answer.
  }

  // The quest on screen, or the quests you are on.
  if (/\b(my (?:quests?|objectives?|missions?)|(?:this|current|the) (?:quest|objective)|quest (?:objectives?|markers?)|objectives?)\b/.test(q) && /\b(where|show|mark|highlight|find|map|go)\b/.test(q)) {
    const fromScreen = ctx.objective ? questFromObjective(ctx.objective, ctx.book) : null
    const quests = fromScreen ? [fromScreen] : currentQuests(ctx.book)
    const a = questsAnswer(quests, ctx, mapId, fromScreen ? `From your screen ("${ctx.objective}"): ` : ctx.book.active.length ? '' : 'You have not told me which quests you are on, so these are the open ones. ', !!fromScreen)
    // The quests you are on: the drawing keeps up as you start and finish them.
    const mine = !fromScreen && ctx.book.active.some((id) => !ctx.book.done.includes(id))
    return mine && a.show ? { ...a, show: { ...a.show, mine } } : a
  }

  // Where is …? Show me …
  const want =
    q.match(/^(?:where (?:is|are|'s|was|were|can (?:i|we) find|do (?:i|we) find|would (?:i|we) find|to find|could (?:i|we) find|do (?:i|we) get|can (?:i|we) get|do (?:i|we) go for)|show(?: me)?(?: where)?|find(?: me)?|mark|highlight|locate|point out|where's|wheres)\s+(?:is |are )?(?:the |a |an |some |all (?:of )?(?:the )?|my |every )?(.+?)(?:\s+(?:is|are))?(?:\s+(?:on|in) (?:the |my )?(?:map|sarlat farm|jacques bridge|sombre forest|forest))?$/) ??
    q.match(/^i (?:have|got|'ve got|am on|'m on) (?:the |a )?(.+?) quest\b/)
  if (!want) return null
  let what = want[1].replace(/\b(on the map|on my map|please)\b/g, '').trim()
  if (!what || what.length < 3) return null
  // "I have X quest, where is it" → the quest.
  const questWanted = /\bquest\b/.test(q) || /\bobjective\b/.test(what)
  what = what.replace(/\s*\b(quest|objectives?)\b\s*/g, ' ').trim()
  const quest = questNamed(what)
  if (quest && (questWanted || norm(what).trim() === norm(quest.name).trim())) return questsAnswer([quest], ctx, named)
  const giver = giverNamed(what)
  if (giver && norm(what).trim() === norm(giver.name).trim()) return { text: `${giver.name}: ${giver.where.replace(/[.\s]+$/, '')}. Quest givers are in the Chateau, not out on an expedition.`, show: null }
  if (!mapId) return null
  if (!atlas) {
    const poi = poiNamed(what)
    if (poi) return { text: `${poi.poi.name} (${poi.map.name}): ${poi.poi.notes} ${needAtlasLine(poi.map.id)}`, show: null, needsAtlas: isMapId(poi.map.id) ? poi.map.id : undefined }
    if (quest) return { text: `${quest.name}: ${questPlaces(quest).map((p) => (p.place ? `${p.place} (${mapName(p.map)})` : mapName(p.map))).join('; ') || 'no place given'}. ${needAtlasLine(mapId)}`, show: null, needsAtlas: mapId }
    return null
  }
  const target = findTarget(atlas, what, ctx)
  if (target) return targetAnswer(atlas, target, me, ctx)
  // Not on this map: try the others the player has.
  if (!named)
    for (const other of Object.values(ctx.atlases)) {
      if (!other || other.map === atlas.map) continue
      const t = findTarget(other, what, ctx)
      if (t && t.kind === 'place') return targetAnswer(other, t, null, ctx, ` (not ${atlas.name})`)
    }
  if (quest) return questsAnswer([quest], ctx, named)
  return null
}

/** Asked to go somewhere this map does not have: say so, name it on another map if it is there, and offer places that are. */
function notFound(atlas: Atlas, text: string, ctx: MapCtx, named: boolean): MapAnswer {
  if (!named)
    for (const other of Object.values(ctx.atlases)) {
      if (!other || other.map === atlas.map) continue
      const t = findTarget(other, text, ctx)
      if (t && t.kind === 'place') return { text: `${t.title} is on ${other.name}, not ${atlas.name}: ${whereLine(other, t.spots[0])}.`, show: { map: other.map, title: t.title, spots: t.spots.map((s) => hspot(other, s)) } }
    }
  const places = atlas.spots.filter((s) => s.c === 'location' && !s.u)
  const some = (ctx.me ? nearestFirst(places, ctx.me, 5) : places.slice(0, 5)).map((s) => s.n)
  return { text: `I don't know a place called "${text.replace(/[.!?]+$/, '')}" on ${atlas.name}.${some.length ? ` Places ${ctx.me ? 'near you' : 'there'}: ${some.join(', ')}.` : ''} Say "take me to" one of them, or "where are the balloons".`, show: null }
}

// --- Finding what was asked for --------------------------------------------------------------------

interface Target {
  readonly title: string
  readonly kind: 'place' | 'places' | 'cat' | 'item' | 'container' | 'quest'
  readonly spots: readonly AtlasSpot[]
  readonly cat?: AtlasCat
  readonly item?: string
  readonly from?: readonly string[]
}

const PLURAL_PLACES = /\b(watchtowers?|towers?|camps?|mills?|windmills?|farms?|bridges?|quarr(?:y|ies)|forts?|villages?|chapels?|churches?|barns?|houses?|cabins?|stables?|massacres?|crypts?|tombs?|wells?|inns?|hamlets?|redoubts?|garrisons?|billets?|outposts?|ruins?)\b/

/** The thing a phrase names on this map: a place, a kind of spot, an item, a container, or several places. */
function findTarget(atlas: Atlas, text: string, ctx: MapCtx): Target | null {
  const t = text.trim()
  const loc = locationNamed(atlas, t)
  // A named place, unless the phrase asks for many ("the towers").
  if (loc && !(PLURAL_PLACES.test(t) && /s\b/.test(t.match(PLURAL_PLACES)![0]) && norm(t).trim().split(' ').length <= 2)) return { title: loc.n, kind: 'place', spots: [loc] }
  for (const [re, cat] of CAT_WORDS) {
    if (!re.test(t)) continue
    let spots = atlas.spots.filter((s) => s.c === cat)
    if (cat === 'door') {
      const metal = t.match(/\b(bronze|silver|gold|pit)\b/)?.[1]
      if (metal) spots = spots.filter((s) => s.n.toLowerCase().includes(metal))
    }
    if (cat === 'extract') spots = spots.filter((s) => !s.u)
    if (spots.length) return { title: catTitle(cat, t), kind: 'cat', spots, cat }
  }
  // Several places of a kind: "the watchtowers", "the camps".
  const plural = t.match(PLURAL_PLACES)?.[0]
  if (plural) {
    const word = plural.replace(/ies$/, 'y').replace(/s$/, '')
    let spots = locationsLike(atlas, word)
    if (!spots.length && word === 'watchtower') spots = locationsLike(atlas, 'tower')
    if (spots.length) return { title: `${spots.length} ${plural.endsWith('s') ? plural : `${plural}s`}`.replace(/^1 (.+?)s$/, '1 $1'), kind: 'places', spots }
  }
  // An item: gathering spots and the containers it comes from.
  const cat = catalogueNamed(t)
  const item = cat?.name ?? itemNamed(t)
  if (item) {
    const info = catalogueItem(item)
    const found = itemSpots(atlas, item, info?.where ?? null)
    if (found.spots.length) return { title: item, kind: 'item', spots: found.spots, item, from: found.from }
  }
  // A kind of container ("bullion boxes", "physician bags").
  const want = norm(t.replace(/(?:es|s)$/, '')).trim()
  if (want.length >= 4) {
    const boxes = atlas.spots.filter((s) => (s.c === 'container' || s.c === 'resource') && norm(s.n).includes(` ${want}`))
    if (boxes.length) return { title: boxes[0].n, kind: 'container', spots: boxes }
  }
  // A place named loosely ("the pit", "the fort"): the nearest that fits.
  const like = t.length >= 4 ? locationsLike(atlas, norm(t).trim().split(' ').pop()!) : []
  if (like.length) return { title: like.length === 1 ? like[0].n : `${like.length} places called “${t}”`, kind: like.length === 1 ? 'place' : 'places', spots: like }
  void ctx
  return null
}

function catTitle(cat: AtlasCat, t: string): string {
  if (cat === 'extract') return 'Balloons'
  if (cat === 'boss') return 'Miniboss spawns'
  if (cat === 'door') return /\b(bronze|silver|gold)\b/.test(t) ? `${t.match(/\b(bronze|silver|gold)\b/)![1].replace(/^./, (c) => c.toUpperCase())} key doors` : 'Locked doors'
  if (cat === 'dungeon') return 'Dungeon entrances'
  if (cat === 'spawn') return 'Player spawns'
  if (cat === 'trap') return 'Traps'
  return cat
}

function targetAnswer(atlas: Atlas, target: Target, me: Pt | null, ctx: MapCtx, aside = ''): MapAnswer {
  const spots = nearestFirst(target.spots, me, target.kind === 'item' || target.kind === 'container' ? 80 : 150)
  const show: MapShow = { map: atlas.map, title: `${target.title}${aside}`, spots: [...you(me), ...spots.map((s) => hspot(atlas, s, target.kind === 'cat' && target.cat === 'extract' ? (balloons(atlas).find((b) => b.spot === s)?.label ?? 'Balloon') : spotLabel(s)))] }
  const nearest = spots[0]
  const label = (s: AtlasSpot) => (s.c === 'extract' ? (balloons(atlas).find((b) => b.spot === s)?.label ?? 'Balloon') : s.c === 'boss' ? `${s.n} spawn` : spotLabel(s))
  const nearLine = me && nearest ? ` Nearest: ${target.kind === 'place' ? '' : `${label(nearest)}, `}${distLine(atlas, me, nearest)}.` : ''
  if (target.kind === 'place') {
    const loc = target.spots[0]
    const poi = poiNamed(loc.n)
    return { text: `${aside ? `${loc.n} is on ${atlas.name}${aside}` : `${loc.n} (${atlas.name})`}: ${whereLine(atlas, loc, loc)}.${me ? ` ${distLine(atlas, me, loc)}.` : ''}${poi ? ` ${poi.poi.notes}` : ''} Shown on your map.`, show }
  }
  if (target.kind === 'places') {
    const order = tourOrder(target.spots, me)
    const len = order.reduce((s, p, i) => s + atlasMetres(atlas, i ? order[i - 1] : (me ?? p), p), 0)
    const paths: HPath[] = order.length >= 2 && order.length <= 8 ? [{ pts: [...(me ? [me] : []), ...order], label: `${order.length} stops · about ${roundM(len)} m`, kind: 'alt' }] : []
    return {
      text: `${target.title} on ${atlas.name}: ${order.map((s) => `${s.n} (${regionIn(atlas, s)})`).join(', ')}.${order.length >= 2 && order.length <= 8 ? ` A short order${me ? ' from you' : ''}: about ${roundM(len)} m in all.` : ''} Shown on your map.`,
      show: { ...show, spots: [...you(me), ...order.map((s, i) => hspot(atlas, s, s.n, { step: order.length <= 8 ? i + 1 : undefined }))], paths },
    }
  }
  if (target.kind === 'cat') {
    const n = target.spots.length
    if (target.cat === 'extract') {
      const up = balloons(atlas).filter((b) => ctx.active.includes(b.key))
      return { text: `${n} balloon spots on ${atlas.name}; only some are up each expedition (check the in-game map and tell me which).${up.length ? ` Up this raid: ${up.map((b) => b.label).join(', ')}.` : ''}${nearLine} Shown on your map.`, show }
    }
    if (target.cat === 'door') {
      const by = (m: string) => target.spots.filter((s) => s.n.toLowerCase().includes(m)).length
      const keys = ['Bronze', 'Silver', 'Gold'].filter((k) => have(ctx.book, `${k} Key`) > 0)
      const metal = target.title.match(/^(Bronze|Silver|Gold) key doors$/)?.[1]
      if (metal) return { text: `${n} ${metal.toLowerCase()} key door${n === 1 ? '' : 's'} on ${atlas.name}.${have(ctx.book, `${metal} Key`) > 0 ? ` Your stash has ${have(ctx.book, `${metal} Key`)} ${metal} Key.` : ` You have no ${metal} Key in your stash (that I know of).`}${nearLine} Shown on your map.`, show }
      return { text: `${n} locked doors on ${atlas.name}: ${['bronze', 'silver', 'gold'].map((m) => `${by(m)} ${m}`).join(', ')}${by('pit') ? `, ${by('pit')} for The Pit key` : ''}.${keys.length ? ` Your stash has: ${keys.join(', ')} key.` : ''}${nearLine} Shown on your map.`, show }
    }
    if (target.cat === 'trap') {
      const kinds = [...new Set(target.spots.map((s) => s.n.replace(/^Ground /, '').toLowerCase()))]
      return { text: `${n} traps on ${atlas.name} (${kinds.join(', ')}).${nearLine} Watch your step there. Shown on your map.`, show }
    }
    return { text: `${n} ${target.title.toLowerCase()} on ${atlas.name}.${nearLine} Shown on your map.`, show }
  }
  if (target.kind === 'item') {
    const info = catalogueItem(target.item!)
    const look = info ? realLook(info) : null
    const where = info ? whereParts(info).slice(0, 2).map(([k, v]) => `${k}: ${v}`).join('; ') : null
    return { text: `${target.item} on ${atlas.name}: ${target.spots.length} spots (${(target.from ?? []).join(', ') || 'gathering spots'}).${nearLine}${where ? ` ${where}.` : ''}${look ? ` It looks like: ${look}.` : ''} Shown on your map.`, show }
  }
  return { text: `${target.spots.length} × ${target.title} on ${atlas.name}.${nearLine} Shown on your map.`, show }
}

/** Quests on the map: each one's objectives and places, on the map the player is on when it has them. */
function questsAnswer(quests: readonly Quest[], ctx: MapCtx, named: AtlasMapId | null, lead = '', fromScreen = false): MapAnswer {
  if (!quests.length) return { text: `${lead}No quests to show. Say "I'm on" a quest (or tick it on the Quests tab).`, show: null }
  // The map to draw: the one asked about, else the one you are on if any quest is there, else the quest's first map.
  const onMap = (q: Quest, m: AtlasMapId) => {
    const a = ctx.atlases[m]
    return a ? spotsOfQuest(a, q) : []
  }
  const maps = MAP_IDS.filter(isMapId)
  const pickMap = named ?? (isMapId(ctx.map) && quests.some((q) => onMap(q, ctx.map as AtlasMapId).length) ? (ctx.map as AtlasMapId) : (maps.find((m) => quests.some((q) => onMap(q, m).length)) ?? null))
  const lines: string[] = []
  const spots: HSpot[] = []
  // The quests with a spot in this drawing (a quest done anywhere, or on another map, is not "on the map").
  const drawnIds: string[] = []
  for (const q of quests.slice(0, QUESTS_DRAWN)) {
    const st = questState(q, ctx.book)
    const places = questPlaces(q)
    const here = pickMap ? onMap(q, pickMap) : []
    const elsewhere = [...new Set(places.filter((p) => p.map !== pickMap).map((p) => mapName(p.map)))]
    const atlas = pickMap ? ctx.atlases[pickMap]! : null
    const ordered = atlas ? tourOrder(here, pickMap === ctx.map ? ctx.me : null) : here
    // A quest spot is labelled with its quest; one already named after the quest is not named twice.
    const label = (s: AtlasSpot) => (norm(spotLabel(s)) === norm(q.name) ? q.name : s.c === 'quest' ? `${q.name}: ${spotLabel(s)}` : spotLabel(s))
    for (const s of ordered) spots.push({ ...hspot(atlas!, s, label(s)), cat: 'quest', note: `${q.name}${whereLine(atlas!, s) ? ` · ${whereLine(atlas!, s)}` : ''}` })
    if (ordered.length) drawnIds.push(q.id)
    const items = questItems(q).map(([i, n]) => `${n} ${i} (you have ${have(ctx.book, i) + (ctx.book.haul[i] ?? 0)})`)
    const notOpen = !fromScreen && (st === 'locked' || st === 'soon') ? ' (not open yet)' : ''
    const steps = q.steps.filter((s) => s.kind !== 'talk').slice(0, 3).map((s) => s.text.replace(/\s*\(.*?\)/g, '').trim())
    const what = ordered.length ? `${ordered.length} spot${ordered.length === 1 ? '' : 's'} on ${atlas!.name}: ${ordered.map((s) => `${spotLabel(s)} (${regionIn(atlas!, s)})`).join(', ')}` : steps.join('; ') || q.steps.map((s) => s.text).slice(0, 2).join('; ')
    const missing = !ordered.length && places.length ? ` Go to ${places.map((p) => (p.place ? `${p.place} (${mapName(p.map)})` : mapName(p.map))).join('; ')}.` : ''
    const back = q.steps.at(-1)?.kind === 'talk' ? ` Then ${q.steps.at(-1)!.text.charAt(0).toLowerCase()}${q.steps.at(-1)!.text.slice(1)}.` : ''
    lines.push(`${q.name}${notOpen}: ${what}.${items.length ? ` Needs ${items.join(', ')}.` : ''}${missing}${elsewhere.length && ordered.length ? ` Also on ${elsewhere.join(', ')}.` : ''}${back}`)
  }
  // The map whose place positions the answer needs: the one picked, else the first the quests go to that is not on this PC.
  const wanted = pickMap ? (ctx.atlases[pickMap] ? null : pickMap) : (quests.flatMap((q) => questPlaces(q).map((p) => p.map)).find((m): m is AtlasMapId => isMapId(m) && !ctx.atlases[m]) ?? null)
  const needs = wanted ? ` ${needAtlasLine(wanted)}` : ''
  const atlas = pickMap ? ctx.atlases[pickMap] : null
  const me = pickMap === ctx.map ? ctx.me : null
  const questSpots = spots.filter((s) => s.cat === 'quest')
  const paths: HPath[] = atlas && questSpots.length >= 2 && questSpots.length <= 8 && quests.length === 1 ? [{ pts: [...(me ? [me] : []), ...questSpots.map((s) => ({ x: s.x, y: s.y }))], label: 'a short order', kind: 'alt' }] : []
  return {
    text: `${lead}${lines.join(' ')}${spots.length ? ' Shown on your map.' : ''}${needs}`,
    show: atlas && spots.length ? { map: atlas.map, title: quests.length === 1 ? quests[0].name : 'Your quests', spots: [...you(me), ...spots.map((s, i) => (quests.length === 1 && questSpots.length <= 8 ? { ...s, step: i + 1 } : s))], paths, quests: drawnIds } : null,
    needsAtlas: wanted ?? undefined,
  }
}

/**
 * One quest (or several) on the map: its spots in a short order, what it needs and what you have (the Quests tab's
 * "Show on map"). Drawn on the map given, else the one you are on when a quest is there, else the first with a spot.
 */
export function questMapAnswer(quests: readonly Quest[], ctx: MapCtx, map: AtlasMapId | null = null): MapAnswer {
  return questsAnswer(quests, ctx, map)
}

/** The quest whose objective the tracker shows, and its spots, for highlighting when the tracker text changes. */
export function objectiveAnswer(objective: string, ctx: MapCtx): MapAnswer | null {
  const q = questFromObjective(objective, ctx.book)
  if (!q) return null
  return { ...questsAnswer([q], ctx, null, `On screen: "${objective}". `, true), quest: q.id }
}

