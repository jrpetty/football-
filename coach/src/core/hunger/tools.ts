// HUNGER: the tools Claude may call (toolDefs.ts), run here on the app's own data, and the conversation loop.
// Each tool returns text for Claude and, where it shows something, a card or a map drawing for the app; the
// caller decides when those are shown (live help rules) and saves what the player told the app.
import type { Card, ChatBlock, ChatCall, ChatMessage } from '../dayz/companion.ts'
import { askAnything, damageAnswer, healthAnswer, itemAsk, shotsAnswer } from './ask.ts'
import { isAtlasMap, whereLine } from './atlas.ts'
import { catalogueLine, catalogueNamed } from './catalogue.ts'
import { MAPS } from './data.ts'
import { mapAsk, mapSaid, needAtlasLine, questMapAnswer, type MapAnswer, type MapCtx, type MapShow } from './mapAsk.ts'
import { addToHaul, addToStash, completeQuest, currentQuests, have, itemNamed, markActive, markDone, pickupAdvice, questLine, questNamed, questsNeeding, setCount, usedLine, type StashBook } from './quests.ts'
import { CHECK_FILTERS, CHECK_REACH, DEFAULT_CHECK_VIEW, keyRound, viewLine, type CheckFilter, type CheckView } from './checks.ts'
import { keyLogLine, keyStats } from './keyLogView.ts'
import { balloons } from './routes.ts'
import { stashReply } from './stashSaid.ts'

/** A map answer as a Companion card (a small map, opening the Map tab). */
export const hmapCard = (show: MapShow): Card => ({ type: 'hmap', map: show.map, title: show.title, ...(show.caption ? { caption: show.caption } : {}), spots: show.spots, ...(show.paths ? { paths: show.paths } : {}) })

export interface HungerToolEnv {
  /** The raid: the map, the player's spot, the stash book, sightings, balloons up, the run (the objective only when live help allows it). */
  readonly ctx: MapCtx
  /** The gun in hand, or null. */
  readonly held: string | null
  /** The whole local chain for words: the stash, the map, damage and health, items, the reference. */
  readonly local: (q: string) => { text: string; card: Card | null; map: MapAnswer | null } | null
  /** Save a changed stash book. */
  readonly setStash: (b: StashBook) => void
  /** The stash book as saved (unticking a quest can put back what ticking it took); without it, the book given. */
  readonly saved?: () => StashBook
  /** Record what the player said (where they are, looted, balloons); the drawing is the caller's call. */
  readonly record: (a: MapAnswer) => void
}

export interface HungerToolOut {
  readonly text: string
  readonly card: Card | null
  /** A map answer to draw (questions). */
  readonly map: MapAnswer | null
  /** The raid after the tool (a changed stash, spot or notes), for the next tool in the same turn. */
  readonly ctx?: MapCtx
}

const PARTY = ['solo', 'duo', 'trio'] as const
const mapName = (id: string) => MAPS.find((m) => m.id === id)?.name ?? id

/** A map answer as a tool's result; a loot run it plans (or forgets) carries to the next tool in the same turn. */
const mapOut = (a: MapAnswer | null, ctx: MapCtx): HungerToolOut | null =>
  a ? { text: a.text, card: a.show ? hmapCard(a.show) : null, map: a, ...(a.route !== undefined ? { ctx: { ...ctx, route: a.route } } : {}) } : null

/** Run one tool. Unknown tools and bad input come back as text for Claude, never as an error. */
export function runHungerTool(name: string, input: Record<string, unknown>, env: HungerToolEnv): HungerToolOut {
  const str = (k: string) => (typeof input[k] === 'string' ? (input[k] as string).replace(/\s+/g, ' ').trim().slice(0, 160) : '')
  const ctx = env.ctx
  const atlas = isAtlasMap(ctx.map) ? (ctx.atlases[ctx.map] ?? null) : null
  const needAtlas = (map: string = ctx.map): HungerToolOut => ({ text: `The place positions for ${mapName(map)} are not on this PC yet. ${needAtlasLine(map)}`, card: null, map: null })
  const none = (text: string): HungerToolOut => ({ text, card: null, map: null })
  switch (name) {
    case 'player_state': {
      const book = ctx.book
      const top = (rec: Readonly<Record<string, number>>) =>
        Object.entries(rec)
          .filter(([, n]) => n > 0)
          .sort((a, b) => b[1] - a[1])
          .slice(0, 40)
          .map(([k, n]) => `${n} ${k}`)
      const state = {
        map: mapName(ctx.map),
        placePositions: atlas ? 'on this PC' : 'not fetched yet (Map tab: Get place positions)',
        where: ctx.me && atlas ? whereLine(atlas, ctx.me) : 'not known: ask the player, or they can open the in-game map and press Locate me',
        party: PARTY[Math.max(0, Math.min(2, ctx.party - 1))],
        raid: ctx.minutesLeft !== null ? { minutesIn: ctx.minutesIn === null ? null : Math.round(ctx.minutesIn), minutesLeft: Math.round(ctx.minutesLeft) } : 'no raid clock running',
        gunInHand: env.held,
        questTracker: ctx.objective ?? null,
        activeQuests: currentQuests(book).slice(0, 12).map((q) => q.name),
        questsDone: book.done.length,
        balloonsUp: atlas ? balloons(atlas).filter((b) => ctx.active.includes(b.key)).map((b) => b.label) : [],
        looted: ctx.visited,
        checkList: viewLine(ctx.view ?? DEFAULT_CHECK_VIEW),
        keyLog: atlas ? keyLogLine(atlas, keyStats(ctx.keyLog, atlas)) : null,
        keySpawnsChecked: atlas ? `${keyRound(atlas, null, ctx.checked ?? []).done} of ${keyRound(atlas, null, ctx.checked ?? []).spots.length}` : null,
        lootRun: ctx.route ? { stops: ctx.route.stops.map((s) => `${s.label}${ctx.visited.includes(s.label) ? ' (looted)' : ''}`), out: ctx.route.extract?.label ?? null } : null,
        stash: top(book.stash),
        haul: top(book.haul),
      }
      return none(JSON.stringify(state))
    }
    case 'find_on_map': {
      const what = str('what')
      if (!what) return none('Say what to find.')
      const on = isAtlasMap(input.map) && input.map !== ctx.map ? ` on ${mapName(input.map)}` : ''
      const a = mapAsk(`where is ${what}${on}`, ctx) ?? mapAsk(`where are ${what}${on}`, ctx) ?? mapAsk(`where can i find ${what}${on}`, ctx)
      if (a) return mapOut(a, ctx)!
      if (!atlas && !on) return needAtlas()
      const ref = env.local(`where is ${what}`)
      return ref ? { text: ref.text, card: ref.card, map: ref.map } : none(`Nothing called "${what}" on ${on ? on.slice(4) : mapName(ctx.map)}.`)
    }
    case 'way_out': {
      const mode = ['safest', 'fastest', 'best'].includes(str('mode')) ? str('mode') : 'best'
      return mapOut(mapAsk(`${mode} way out`, ctx), ctx) ?? needAtlas()
    }
    case 'route_to': {
      const to = str('to')
      if (!to) return none('Say where to.')
      const mode = ['safest', 'fastest'].includes(str('mode')) ? `${str('mode')} ` : ''
      return mapOut(mapAsk(`${mode}route to ${to}`, ctx), ctx) ?? (atlas ? none(`No place called "${to}" on ${mapName(ctx.map)}.`) : needAtlas())
    }
    case 'loot_run': {
      const focus = str('focus')
      return mapOut(mapAsk(focus && focus !== 'any' ? `loot run for ${focus}` : 'loot run', ctx), ctx) ?? needAtlas()
    }
    case 'check_here': {
      if (!atlas) return needAtlas()
      const key = str('key')
      const where = str('where')
      const q = key ? `where can i find ${/\bkey\b/i.test(key) ? key : `${key} key`}` : input.keys_only === true ? 'where do keys spawn' : where ? `what should i check at ${where}` : 'what should i check here'
      return mapOut(mapAsk(q, ctx), ctx) ?? none(key ? `The map data shows no spot for "${key}" on ${mapName(ctx.map)}.` : 'Nothing to list.')
    }
    case 'check_view': {
      const kinds = (k: string): CheckFilter[] => (Array.isArray(input[k]) ? CHECK_FILTERS.map((f) => f.id).filter((id) => (input[k] as unknown[]).includes(id)) : [])
      const was = ctx.view ?? DEFAULT_CHECK_VIEW
      const only = kinds('only')
      const base = only.length ? only : was.show
      const hide = kinds('hide')
      const show = CHECK_FILTERS.map((f) => f.id).filter((id) => (base.includes(id) || kinds('show').includes(id)) && !hide.includes(id))
      const reach = CHECK_REACH.find((r) => r.id === input.reach)?.id ?? was.reach
      const view: CheckView = { show, reach, onMap: typeof input.on_map === 'boolean' ? input.on_map : was.onMap, ticked: typeof input.ticked === 'boolean' ? input.ticked : was.ticked }
      const a: MapAnswer = { text: viewLine(view), show: null, view }
      env.record(a)
      return { text: a.text, card: null, map: a, ctx: { ...ctx, view } }
    }
    case 'where_next':
      return mapOut(mapAsk('where next', ctx), ctx) ?? mapOut(mapAsk('loot run', ctx), ctx) ?? needAtlas()
    case 'quest_info': {
      const said = str('quest')
      if (!said) {
        const quests = currentQuests(ctx.book)
        return mapOut(questMapAnswer(quests.slice(0, 6), ctx), ctx)!
      }
      const q = questNamed(said)
      if (!q) {
        const a = mapAsk(`where is the ${said} quest`, ctx)
        return a ? mapOut(a, ctx)! : none(`No quest called "${said}" in the app's list (it holds the quests the community has written up).`)
      }
      const drawn = questMapAnswer([q], ctx)
      const full = `${questLine(q, ctx.book)}${q.rewards.length ? ` Rewards: ${q.rewards.slice(0, 6).join(', ')}.` : ''}${q.tips.length ? ` Tips: ${q.tips.slice(0, 3).join(' ')}` : ''}`
      return { text: `${full}${drawn.show ? ' Its spots are on the map.' : drawn.needsAtlas ? ` ${needAtlasLine(drawn.needsAtlas)}` : ''}`, card: drawn.show ? hmapCard(drawn.show) : null, map: drawn }
    }
    case 'item_info': {
      const said = str('item')
      if (!said) return none('Say which item.')
      const name = itemNamed(said)
      const cat = catalogueNamed(said)
      const look = itemAsk(`what does ${said} look like`) ?? askAnything(`what is ${said}`, env.held)
      const parts = [cat ? catalogueLine(cat) : (look?.text ?? null)]
      if (name) {
        // pickupAdvice says how many are in the stash and what the quests need; the catalogue line names the quests.
        const uses = cat ? [] : questsNeeding(name, ctx.book).filter((u) => u.state !== 'done')
        const carried = ctx.book.haul[name] ?? 0
        parts.push(`${pickupAdvice(name, ctx.book)}${carried ? ` ${carried} on them this raid.` : ''}${uses.length ? ` Quests: ${uses.slice(0, 5).map((u) => `${u.quest.name} (${u.count})`).join(', ')}.` : ''}`)
      }
      const text = parts.filter(Boolean).join(' ')
      return text ? { text, card: look?.card ?? null, map: null } : none(`"${said}" is not in the app's item list.`)
    }
    case 'enemy_info': {
      const said = str('enemy')
      if (!said) return none('Say which enemy.')
      const hp = healthAnswer(`how much health does ${said} have`)
      const more = env.local(`how do I beat ${said}`)
      // The reference line names the health too when it has it; else the health line and the reference together.
      const text = more && /\bHP\b/.test(more.text) ? more.text : [hp?.text, more?.text].filter(Boolean).join(' ')
      return text ? { text, card: hp?.card ?? more?.card ?? null, map: null } : none(`"${said}" is not in the app's enemy list.`)
    }
    case 'damage': {
      const gun = str('weapon')
      const enemy = str('enemy')
      const range = typeof input.range_m === 'number' && Number.isFinite(input.range_m) ? Math.max(0, Math.min(1000, Math.round(input.range_m))) : null
      const at = range !== null ? ` at ${range} m` : ''
      const a = enemy ? shotsAnswer(`how many shots to kill a ${enemy}${gun ? ` with the ${gun}` : ''}${at}`, env.held) : damageAnswer(`how much damage does ${gun || 'my gun'} do${at}`, env.held)
      return a ? { text: a.text, card: a.card, map: null } : none(gun || env.held ? 'No damage figures for that.' : 'Which gun? None is in hand that the app knows of.')
    }
    case 'stash': {
      const ask = str('ask')
      const item = str('item')
      const q = ask === 'count' && item ? `how many ${item} do i have` : ask === 'keep' ? 'what should i keep' : ask === 'sell' ? 'what can i sell' : ask === 'collect' ? 'what do i need for my quests' : 'what is in my stash'
      const r = stashReply(q, ctx.book)
      return r ? { text: r.text, card: r.rows ? { type: 'list', title: r.title ?? 'Your stash', rows: r.rows } : null, map: null } : none('Nothing noted in the stash yet.')
    }
    case 'update_stash': {
      const name = itemNamed(str('item'))
      if (!name) return none(`"${str('item')}" is not in the app's item list: ask the player the item's name as the game shows it.`)
      const n = typeof input.count === 'number' && Number.isFinite(input.count) ? Math.max(0, Math.min(100_000, Math.round(input.count))) : null
      if (n === null) return none('Say how many.')
      const where = str('where') === 'haul' ? 'haul' : 'stash'
      const change = str('change')
      const b = ctx.book
      const now = where === 'haul' ? (b.haul[name] ?? 0) : have(b, name)
      const book =
        change === 'set'
          ? where === 'haul'
            ? addToHaul(b, name, n - now)
            : setCount(b, name, n)
          : (where === 'haul' ? addToHaul : addToStash)(b, name, change === 'remove' ? -Math.min(n, now) : n)
      env.setStash(book)
      const kept = env.saved?.() ?? book
      const after = where === 'haul' ? (kept.haul[name] ?? 0) : have(kept, name)
      return { text: `${where === 'haul' ? 'On you this raid' : 'Stash'}: ${after} ${name}. ${pickupAdvice(name, kept)}`, card: null, map: null, ctx: { ...ctx, book: kept } }
    }
    case 'quest_progress': {
      const q = questNamed(str('quest'))
      if (!q) return none(`No quest called "${str('quest')}" in the app's list.`)
      const status = str('status')
      // Done: its items are handed in (or were left where it said), so they come off the stash.
      const finished = status === 'done' ? completeQuest(ctx.book, q.id) : null
      const book = finished ? finished.book : markActive(markDone(ctx.book, q.id, false), q.id, status === 'active')
      env.setStash(book)
      // Unticked: what ticking it took may be back in the stash (the app keeps that while it is open).
      const kept = env.saved?.() ?? book
      const back = !finished && kept !== book ? ' Its items are back.' : ''
      return { text: finished ? `${q.name}: done.${finished.used.length ? ` ${usedLine(finished.used)}` : ''}` : status === 'active' ? `Tracking ${q.name}.${back} ${questLine(q, kept)}` : `${q.name}: not tracked.${back}`, card: null, map: null, ctx: { ...ctx, book: kept } }
    }
    case 'raid_update': {
      const where = str('where')
      if (!where) return none('Say where.')
      const kind = str('kind')
      const here = /^(?:here|me|us|this (?:one|spot|place)|where (?:i am|we are))$/i.test(where)
      const said =
        kind === 'key_found'
          ? `found a ${/\bkey$/i.test(str('key') ?? '') ? str('key') : str('key') ? `${str('key')} key` : 'key'}${here ? '' : ` at ${where}`}`
          : kind === 'key_checked'
          ? `checked the key spot${here ? '' : ` at ${where}`}`
          : kind === 'i_am_at'
            ? `i'm at ${where}`
            : kind === 'looted'
              ? `looted ${where}`
              : kind === 'balloon_down'
                ? `the balloon near ${where} is down`
                : `the balloon near ${where} is up`
      const a = mapSaid(said, ctx)
      if (!a) return atlas ? none(`No place "${where}" on ${mapName(ctx.map)}.`) : needAtlas()
      env.record(a)
      return { text: a.text, card: null, map: null, ctx: { ...ctx, ...(a.me ? { me: a.me } : {}), ...(a.active ? { active: a.active } : {}), ...(a.visited ? { visited: a.visited } : {}), ...(a.checked ? { checked: a.checked } : {}), ...(a.found ? { found: a.found } : {}) } }
    }
    case 'lookup': {
      const q = str('question')
      if (!q) return none('Ask in words.')
      const r = env.local(q)
      return r ? { text: r.text, card: r.card, map: r.map } : none(`Nothing in the app's reference for "${q}".`)
    }
    default:
      return none(`Unknown tool ${name}.`)
  }
}

/** The facts that go with the question: the map, where the player is, the raid clock, the party, the gun. */
export function hungerFacts(ctx: MapCtx, held: string | null): string {
  const atlas = isAtlasMap(ctx.map) ? (ctx.atlases[ctx.map] ?? null) : null
  return [
    `Map: ${mapName(ctx.map)}${atlas ? '' : ' (place positions not fetched)'}.`,
    ctx.me && atlas ? `The player is ${whereLine(atlas, ctx.me)}.` : 'Where the player is: not known.',
    ctx.minutesLeft !== null ? `Raid clock: about ${Math.round(ctx.minutesLeft)} min left.` : null,
    `Party: ${PARTY[Math.max(0, Math.min(2, ctx.party - 1))]}.`,
    held ? `Gun in hand: ${held}.` : null,
    ctx.route ? `On a loot run (${ctx.route.stops.filter((s) => !ctx.visited.includes(s.label)).length} stops left).` : null,
  ]
    .filter(Boolean)
    .join(' ')
}

/**
 * One open HUNGER question: Claude answers, or asks for tools; the tools run here on the app's data (their cards and
 * drawings go to `onShow`), and their results go back, until Claude answers. At most `rounds` calls.
 */
export async function hungerTurn(opts: {
  readonly question: string
  readonly history: readonly { readonly question: string; readonly answer: string }[]
  readonly env: HungerToolEnv
  readonly chat: ChatCall
  readonly onShow: (out: HungerToolOut) => void
  readonly rounds?: number
}): Promise<{ ok: true; text: string; costUsd: number; tools: string[] } | { ok: false; error: string }> {
  let env = opts.env
  const messages: ChatMessage[] = opts.history.slice(-6).flatMap((e) => [
    { role: 'user' as const, content: e.question.slice(0, 1000) },
    { role: 'assistant' as const, content: e.answer.slice(0, 2000) },
  ])
  messages.push({ role: 'user', content: `${opts.question.slice(0, 1000)}\n\n(App: ${hungerFacts(env.ctx, env.held)})` })
  let costUsd = 0
  const tools: string[] = []
  for (let round = 0; round < (opts.rounds ?? 6); round++) {
    const r = await opts.chat(messages)
    if (!r.ok) return r
    costUsd += r.costUsd
    messages.push({ role: 'assistant', content: r.content })
    const calls = r.content.filter((b): b is Extract<ChatBlock, { type: 'tool_use' }> => b.type === 'tool_use')
    if (!calls.length || r.stop !== 'tool_use') {
      const text = r.content.flatMap((b) => (b.type === 'text' ? [b.text] : [])).join(' ').replace(/\*\*|__|^#+\s*/gm, '').replace(/\s+/g, ' ').trim()
      return text ? { ok: true, text, costUsd, tools } : { ok: false, error: 'Empty answer.' }
    }
    const results: ChatBlock[] = calls.map((c) => {
      tools.push(c.name)
      const out = runHungerTool(c.name, c.input, env)
      if (out.card || out.map) opts.onShow(out)
      if (out.ctx) env = { ...env, ctx: out.ctx }
      return { type: 'tool_result', tool_use_id: c.id, content: out.text.slice(0, 7000) }
    })
    messages.push({ role: 'user', content: results })
  }
  return { ok: false, error: 'The conversation took too many steps.' }
}
