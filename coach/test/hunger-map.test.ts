// HUNGER: map questions and what the player says about the raid (on a made-up atlas), routes and loot runs, quests
// from the tracker text, damage and shots, pin drafts that are questions, and the tools Claude may call (their
// results, the conversation loop, and the main-process call with its fixed tools).

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { CloudService, type CloudClient } from '../electron/cloud/service.ts'
import { DEFAULT_CLOUD } from '../shared/cloud.ts'
import { builtInProfile } from '../src/profiles/index.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { isAtlas } from '../src/core/hunger/atlas.ts'
import { mapAsk, mapSaid, objectiveAnswer, QUESTS_DRAWN, questMapAnswer, routeToPoint, type MapCtx } from '../src/core/hunger/mapAsk.ts'
import { EMPTY_STASH, markActive, markDone, myQuests, QUEST_LIST, questById, questFromObjective, setCount } from '../src/core/hunger/quests.ts'
import { shotsAnswer } from '../src/core/hunger/ask.ts'
import { pinDraftIn } from '../src/core/pins.ts'
import { HUNGER_SYSTEM, HUNGER_TOOLS } from '../src/core/hunger/toolDefs.ts'
import { hungerFacts, hungerTurn, runHungerTool, type HungerToolEnv } from '../src/core/hunger/tools.ts'
import type { ChatBlock, ChatMessage } from '../src/core/dayz/companion.ts'
import { FOREST } from './hungerAtlas.ts'

const hunger = builtInProfile('hunger')
const book = setCount(markActive(EMPTY_STASH, 'along-the-watchtowers'), 'Flour', 30)
const near = { x: 0.65, y: 0.72 } // a little west of Black Wood Mill
const CTX: MapCtx = { map: 'sombre-forest', atlases: { 'sombre-forest': FOREST }, me: near, book, sightings: [], minutesIn: 8, minutesLeft: 17, party: 2, active: [], visited: [], route: null, objective: null }
const NO_ATLAS: MapCtx = { ...CTX, atlases: {} }

test('the made-up atlas is a valid atlas', () => {
  assert.ok(isAtlas(FOREST))
})

test('where things are: a kind of place in a short order from you, one place by name, a quest; without the atlas, how to get it', () => {
  const towers = mapAsk('where are the watchtowers', CTX)!
  assert.match(towers.text, /^4 watchtowers on Sombre Forest/)
  assert.equal(towers.show!.spots.filter((s) => s.cat !== 'you').length, 4)
  assert.equal(towers.show!.paths?.length, 1, 'a short order to visit them')
  const mill = mapAsk('where is black wood mill', CTX)!
  assert.match(mill.text, /Black Wood Mill/)
  const quest = questMapAnswer([questById('along-the-watchtowers')!], CTX)
  assert.match(quest.text, /Along The Watchtowers/)
  assert.equal(quest.show!.spots.filter((s) => s.cat !== 'you').length, 4)
  const none = mapAsk('safest way out', NO_ATLAS)!
  assert.equal(none.show, null)
  assert.equal(none.needsAtlas, 'sombre-forest')
  assert.match(none.text, /Get place positions/)
})

test('quests on the map: the drawing names its quests, at most a few; drawn on the map asked for; "show my quests" follows the ones you are on, never a done one', () => {
  const towers = questById('along-the-watchtowers')!
  const one = questMapAnswer([towers], CTX)
  assert.deepEqual(one.show!.quests, ['along-the-watchtowers'])
  assert.equal(one.show!.mine, undefined, 'one quest shown is not "your quests"')
  // More quests than are drawn: the drawing names only the ones drawn.
  const many = questMapAnswer(QUEST_LIST.slice(0, QUESTS_DRAWN + 3), CTX)
  assert.ok(!many.show || many.show.quests!.length <= QUESTS_DRAWN)
  // On a map asked for: the quest's spots are on Sombre Forest only, so another map draws nothing.
  assert.equal(questMapAnswer([towers], CTX, 'sombre-forest').show!.map, 'sombre-forest')
  assert.equal(questMapAnswer([towers], { ...CTX, atlases: { ...CTX.atlases, 'sarlat-farm': { ...FOREST, map: 'sarlat-farm', name: 'Sarlat Farm', spots: [] } } }, 'sarlat-farm').show, null)
  // Said: the quests you are on, marked as yours so the drawing keeps up.
  const said = mapAsk('show my quests on the map', CTX)!
  assert.deepEqual(said.show!.quests, ['along-the-watchtowers'])
  assert.equal(said.show!.mine, true)
  // On none: the open ones are shown, but not as yours.
  const open = mapAsk('show my quests on the map', { ...CTX, book: EMPTY_STASH })
  assert.notEqual(open?.show?.mine, true)
  // A quest spot is labelled with its quest; one named after the quest itself is not named twice.
  assert.ok(one.show!.spots.some((s) => s.label === 'Along The Watchtowers: Galerius Watchtower'), one.show!.spots.map((s) => s.label).join(' | '))
  const named = { ...FOREST, spots: [...FOREST.spots, { n: 'Along The Watchtowers (quest objective)', c: 'quest' as const, x: 0.6, y: 0.4, q: ['Quest.Reynauld.Q01'] }] }
  const labels = questMapAnswer([towers], { ...CTX, atlases: { 'sombre-forest': named } }).show!.spots.map((s) => s.label)
  assert.ok(labels.includes('Along The Watchtowers'), labels.join(' | '))
  assert.ok(!labels.some((l) => /^(.+): \1$/.test(l)), labels.join(' | '))
  // Done quests are not yours any more, even if still marked as on.
  const done = markActive(markDone(book, 'along-the-watchtowers'), 'along-the-watchtowers')
  assert.deepEqual(myQuests(done), [])
  assert.deepEqual(myQuests(book).map((q) => q.id), ['along-the-watchtowers'])
})

test('the way out: safest, fastest; a route to a place; a place not on the map names places near you', () => {
  const safe = mapAsk("what's the safest way out", CTX)!
  assert.match(safe.text, /^Safest way out: /)
  assert.ok(safe.show!.paths!.length >= 1)
  const fast = mapAsk('fastest way out', CTX)!
  assert.match(fast.text, /^Fastest way out: /)
  const to = mapAsk('safest route to pale quarry', CTX)!
  assert.match(to.text, /^Pale Quarry: \d+ m (west|south-west|north-west)/)
  assert.equal(to.show!.paths!.length, 1)
  const church = mapAsk('take me to the church', CTX)!
  assert.match(church.text, /I don't know a place called "church" on Sombre Forest\. Places near you: /)
  const noMe = mapAsk('safest way out', { ...CTX, me: null })!
  assert.match(noMe.text, /Where are you on Sombre Forest\?/)
})

test('the way to any point clicked on the map: from you, round reported danger; without you, where you are is asked', () => {
  const goal = { x: 0.3, y: 0.3 }
  const r = routeToPoint(CTX, goal, 'the marked spot')!
  assert.match(r.text, /^The way to the marked spot: \d+ m (north-west|north|west), /)
  const pts = r.show!.paths![0].pts
  assert.deepEqual(r.show!.spots.map((s) => s.cat), ['you', 'pin'])
  assert.ok(Math.hypot(pts[0].x - near.x, pts[0].y - near.y) < 0.03, 'starts where you are')
  assert.ok(Math.hypot(pts.at(-1)!.x - goal.x, pts.at(-1)!.y - goal.y) < 0.03, 'ends at the point')
  // Safest goes round players reported between you and the point; it is no shorter than the plain way.
  const seen = { ...CTX, sightings: [{ x: 0.48, y: 0.5, kind: 'player' as const, label: 'two players', ageMin: 2 }] }
  const plain = routeToPoint(seen, goal, 'the marked spot')!
  const safe = routeToPoint(seen, goal, 'the marked spot', 'safest')!
  assert.match(safe.text, /^Safest way to the marked spot: /)
  const len = (a: typeof r) => a.show!.paths![0].pts.reduce((m, p, i, all) => (i ? m + Math.hypot(p.x - all[i - 1].x, p.y - all[i - 1].y) : 0), 0)
  assert.ok(len(safe) >= len(plain) - 1e-9)
  const noMe = routeToPoint({ ...CTX, me: null }, goal, 'the marked spot')!
  assert.match(noMe.text, /Where are you on Sombre Forest\?/)
  assert.equal(noMe.show!.spots.length, 1)
  assert.equal(routeToPoint(NO_ATLAS, goal, 'the marked spot'), null)
  assert.ok(!BANNED_CLAIMS.test(`${r.text} ${safe.text} ${noMe.text}`))
})

test('a loot run, where next, looted: the next stop follows the run', () => {
  const run = mapAsk('loot run for money', CTX)!
  assert.ok(run.route && run.route.stops.length >= 2, 'a run with stops')
  assert.ok(run.show!.spots.some((s) => s.step === 1))
  const ctx = { ...CTX, route: run.route! }
  const first = run.route!.stops[0].label
  const next = mapAsk('where next', ctx)!
  assert.match(next.text, new RegExp(`^Next: ${first}`))
  const looted = mapSaid(`looted ${first}`, ctx)!
  assert.ok(looted.visited!.includes(first))
  assert.match(looted.text, new RegExp(`^Got it: ${first} looted\\. Next: ${run.route!.stops[1].label}`))
})

test('what the player says about the raid: where they are, balloons up, clear the map', () => {
  const at = mapSaid("I'm at Pale Quarry", CTX)!
  assert.deepEqual(at.me, { x: 0.3, y: 0.65 })
  const up = mapSaid('the balloon near black wood mill is up', CTX)!
  assert.equal(up.active!.length, 1)
  const down = mapSaid('the balloon near black wood mill is down', { ...CTX, active: up.active! })!
  assert.equal(down.active!.length, 0)
  assert.equal(mapSaid('clear the map', CTX)!.clear, true)
  assert.equal(mapSaid('where are the watchtowers', CTX), null, 'questions are not statements')
})

test('the quest tracker text finds its quest and shows its spots', () => {
  assert.equal(questFromObjective('Locate the Galerius Watchtower', book)?.id, 'along-the-watchtowers')
  const a = objectiveAnswer('Locate the Galerius Watchtower', CTX)!
  assert.equal(a.quest, 'along-the-watchtowers')
  assert.ok(a.show!.spots.length >= 1)
})

test('shots to kill: a gun against an enemy the app does not know gives a table across the enemies it does', () => {
  const known = shotsAnswer('how many shots to kill a shambler with the brown betty', null)!
  assert.match(known.text, /^Shambler \(about \d+ HP\) with the Brown Betty: about \d+ body shots/)
  const table = shotsAnswer('how many shots to kill a ghoul with the brown betty', null)!
  assert.equal(table.card?.type, 'list')
})

test('questions and route words are not pins', () => {
  for (const q of ['where is the chest?', 'I have the along the watchtowers quest where is it', 'fastest route to the extraction zone', 'show me the balloons', 'how far is the mill', 'what do you recommend'])
    assert.equal(pinDraftIn(q), null, q)
  assert.equal(pinDraftIn('chest in the barn')?.kind, 'chest')
})

// --- The tools Claude may call -----------------------------------------------------------------------

function envOf(ctx: MapCtx = CTX) {
  const saved: unknown[] = []
  const recorded: unknown[] = []
  const env: HungerToolEnv = {
    ctx,
    held: 'Brown Betty',
    local: (q) => {
      const m = mapAsk(q, ctx)
      return m ? { text: m.text, card: null, map: m } : /keys/.test(q) ? { text: 'Keys: Louis.', card: null, map: null } : null
    },
    setStash: (b) => saved.push(b),
    record: (a) => recorded.push(a),
  }
  return { env, saved, recorded }
}

test('the tools: fixed names, each with a description and an object schema', () => {
  const names = HUNGER_TOOLS.map((t) => t.name)
  assert.equal(new Set(names).size, names.length)
  for (const t of HUNGER_TOOLS) {
    assert.ok(t.description.length > 20 && t.description.length < 600, t.name)
    assert.equal(t.input_schema.type, 'object')
    for (const r of t.input_schema.required ?? []) assert.ok(r in t.input_schema.properties, `${t.name}.${r}`)
  }
  for (const n of ['player_state', 'find_on_map', 'way_out', 'route_to', 'loot_run', 'where_next', 'quest_info', 'item_info', 'enemy_info', 'damage', 'stash', 'update_stash', 'quest_progress', 'raid_update', 'lookup']) assert.ok(names.includes(n), n)
})

test('the tools answer from the app: the map with drawings, quests, items, damage, the stash', () => {
  const { env } = envOf()
  const state = JSON.parse(runHungerTool('player_state', {}, env).text)
  assert.equal(state.map, 'Sombre Forest')
  assert.equal(state.party, 'duo')
  assert.deepEqual(state.stash, ['30 Flour'])
  assert.deepEqual(state.activeQuests, ['Along The Watchtowers'])
  const found = runHungerTool('find_on_map', { what: 'watchtowers' }, env)
  assert.match(found.text, /^4 watchtowers/)
  assert.equal(found.card?.type, 'hmap')
  assert.ok(found.map?.show)
  assert.match(runHungerTool('way_out', { mode: 'safest' }, env).text, /^Safest way out/)
  assert.match(runHungerTool('route_to', { to: 'Pale Quarry', mode: 'fastest' }, env).text, /^Pale Quarry: /)
  assert.match(runHungerTool('route_to', { to: 'the church' }, env).text, /don't know a place called "church"/)
  const quest = runHungerTool('quest_info', { quest: 'along the watchtowers' }, env)
  assert.match(quest.text, /^Along The Watchtowers \(Reynauld/)
  assert.equal(quest.card?.type, 'hmap')
  assert.match(runHungerTool('quest_info', { quest: 'no such quest at all' }, env).text, /^No quest called/)
  assert.match(runHungerTool('item_info', { item: 'flour' }, env).text, /You have 30 Flour in your stash/)
  assert.match(runHungerTool('damage', { enemy: 'shambler' }, env).text, /with the Brown Betty/)
  assert.match(runHungerTool('stash', { ask: 'count', item: 'flour' }, env).text, /^30 Flour in your stash/)
  assert.equal(runHungerTool('lookup', { question: 'who sells keys' }, env).text, 'Keys: Louis.')
  assert.equal(runHungerTool('nonsense', {}, env).text, 'Unknown tool nonsense.')
  // Without the map's place positions: how to get them.
  assert.match(runHungerTool('way_out', { mode: 'best' }, envOf(NO_ATLAS).env).text, /Get place positions/)
})

test('the tools save what the player says, and the next tool in the turn sees it', () => {
  const { env, saved, recorded } = envOf()
  const add = runHungerTool('update_stash', { item: 'flour', count: 5, change: 'add' }, env)
  assert.match(add.text, /^Stash: 35 Flour\./)
  assert.equal(add.ctx!.book.stash.Flour, 35)
  const off = runHungerTool('update_stash', { item: 'flour', count: 50, change: 'remove' }, { ...env, ctx: add.ctx! })
  assert.equal(off.ctx!.book.stash.Flour, undefined, 'no fewer than none')
  const haul = runHungerTool('update_stash', { item: 'rye', count: 3, change: 'set', where: 'haul' }, env)
  assert.equal(haul.ctx!.book.haul.Rye, 3)
  assert.match(runHungerTool('update_stash', { item: 'unobtainium', count: 1, change: 'add' }, env).text, /not in the app's item list/)
  const done = runHungerTool('quest_progress', { quest: 'along the watchtowers', status: 'done' }, env)
  assert.ok(done.ctx!.book.done.includes('along-the-watchtowers') && !done.ctx!.book.active.includes('along-the-watchtowers'))
  assert.equal(saved.length, 4)
  // Done takes the quest's items; unticked, the app may put them back, and the turn goes on with the book as saved.
  const dough = { ...env, ctx: { ...env.ctx, book: { ...env.ctx.book, stash: { Flour: 10 }, active: ['making-dough'] } } }
  const baked = runHungerTool('quest_progress', { quest: 'making dough', status: 'done' }, dough)
  assert.match(baked.text, /^Making Dough: done\. 10 Flour taken out of your stash\.$/)
  assert.equal(baked.ctx!.book.stash.Flour, undefined)
  const restored = { ...baked.ctx!.book, done: [], stash: { Flour: 10 } }
  const unticked = runHungerTool('quest_progress', { quest: 'making dough', status: 'active' }, { ...dough, ctx: baked.ctx!, saved: () => restored })
  assert.match(unticked.text, /^Tracking Making Dough\. Its items are back\. /)
  assert.equal(unticked.ctx!.book, restored)
  const at = runHungerTool('raid_update', { kind: 'i_am_at', where: 'Pale Quarry' }, env)
  assert.deepEqual(at.ctx!.me, { x: 0.3, y: 0.65 })
  assert.equal(recorded.length, 1)
  // A loot run planned in the turn: where_next follows it.
  const run = runHungerTool('loot_run', { focus: 'money' }, env)
  assert.ok(run.ctx?.route)
  assert.match(runHungerTool('where_next', {}, { ...env, ctx: run.ctx! }).text, /^Next: /)
})

test('the tool texts and the instructions keep to the coaching words', () => {
  const { env } = envOf()
  for (const [n, input] of [
    ['find_on_map', { what: 'locked doors' }],
    ['way_out', { mode: 'fastest' }],
    ['loot_run', {}],
    ['quest_info', {}],
    ['item_info', { item: 'rye' }],
    ['enemy_info', { enemy: 'brute' }],
  ] as const)
    assert.doesNotMatch(runHungerTool(n, input, env).text, BANNED_CLAIMS, n)
  assert.match(HUNGER_SYSTEM, /British spelling/)
  assert.match(HUNGER_SYSTEM, /do not claim to know where other players/i)
})

test('the conversation: the question goes with what the app knows; tool results go back; drawings go to the screen', async () => {
  const seen: ChatMessage[][] = []
  const shown: string[] = []
  const { env } = envOf()
  const r = await hungerTurn({
    question: 'how do I get out safely?',
    history: [{ question: 'where are the watchtowers', answer: '4 watchtowers.' }],
    env,
    onShow: (o) => shown.push(o.card?.type ?? 'none'),
    chat: async (messages) => {
      seen.push([...messages])
      return seen.length === 1
        ? { ok: true, costUsd: 0.002, stop: 'tool_use', content: [{ type: 'tool_use', id: 't1', name: 'way_out', input: { mode: 'safest' } }] }
        : { ok: true, costUsd: 0.001, stop: 'end_turn', content: [{ type: 'text', text: '**Head** north-east to the balloon by the mill.' }] }
    },
  })
  assert.ok(r.ok)
  assert.equal(r.ok && r.text, 'Head north-east to the balloon by the mill.')
  assert.equal(r.ok && r.costUsd, 0.003)
  assert.deepEqual(r.ok && r.tools, ['way_out'])
  assert.deepEqual(shown, ['hmap'])
  assert.equal(seen[0][0].content, 'where are the watchtowers')
  assert.equal(String(seen[0][2].content), `how do I get out safely?\n\n(App: ${hungerFacts(CTX, 'Brown Betty')})`)
  assert.match(hungerFacts(CTX, 'Brown Betty'), /^Map: Sombre Forest\. The player is .+ Raid clock: about 17 min left\. Party: duo\. Gun in hand: Brown Betty\.$/)
  const result = (seen[1].at(-1)!.content as ChatBlock[])[0]
  assert.ok(result.type === 'tool_result' && result.tool_use_id === 't1' && /^Safest way out/.test(result.content))
  const failed = await hungerTurn({ question: 'hi', history: [], env, onShow: () => undefined, chat: async () => ({ ok: false, error: 'Rate limited by the API.' }) })
  assert.deepEqual(failed, { ok: false, error: 'Rate limited by the API.' })
  const looping = await hungerTurn({ question: 'hi', history: [], env, rounds: 3, onShow: () => undefined, chat: async () => ({ ok: true, content: [{ type: 'tool_use', id: 'x', name: 'player_state', input: {} }], stop: 'tool_use', costUsd: 0 }) })
  assert.ok(!looping.ok && /too many steps/.test(looping.error))
})

test('the main-process call for HUNGER: its own tools and instructions, cached, at low effort', async () => {
  const calls: Record<string, unknown>[] = []
  const usage = { input_tokens: 1000, output_tokens: 100, cache_read_input_tokens: 0, cache_creation_input_tokens: 0 }
  const client = {
    beta: {
      messages: {
        create: async (p: Record<string, unknown>) => {
          calls.push(p)
          return { usage, stop_reason: 'tool_use', content: [{ type: 'tool_use', id: 'a', name: 'way_out', input: { mode: 'safest' } }] }
        },
      },
    },
    models: {},
  } as unknown as CloudClient
  const svc = new CloudService(() => 'sk-ant-test-0000000000000000000000', () => ({ ...DEFAULT_CLOUD, enabled: true }), () => client)
  const r = await svc.companionChat(hunger, [{ role: 'user', content: 'safest way out?' }], 'reference text')
  assert.ok(r.ok)
  assert.deepEqual(r.ok && r.content, [{ type: 'tool_use', id: 'a', name: 'way_out', input: { mode: 'safest' } }])
  const req = calls[0] as { tools: { name: string; cache_control?: unknown }[]; system: { text: string; cache_control?: unknown }[]; output_config: { effort: string } }
  assert.deepEqual(req.tools.map((t) => t.name), HUNGER_TOOLS.map((t) => t.name))
  assert.ok(req.tools.at(-1)!.cache_control && req.system[0].cache_control)
  assert.ok(req.system[0].text.startsWith(HUNGER_SYSTEM.slice(0, 60)))
  assert.match(req.system[0].text, /reference text/)
  assert.equal(req.output_config.effort, 'low')
})
