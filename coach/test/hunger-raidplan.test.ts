// HUNGER raid planner (on a made-up atlas): the quests that can be planned, stops shared by nearby objectives,
// the quickest order, a route that fits the raid time (and what was left out to fit), the packing list, the
// plan in words and on the map, and "plan my raid" asked out loud.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { FOREST } from './hungerAtlas.ts'
import { mapAsk, type MapCtx } from '../src/core/hunger/mapAsk.ts'
import { EMPTY_STASH, markActive, questById, setCount, type Quest, type StashBook } from '../src/core/hunger/quests.ts'
import { dangersFrom } from '../src/core/hunger/routes.ts'
import { orderStops, packingFor, packLine, planRaid, plannableQuests, raidPlanDrawing, raidPlanLine, SPARE_MIN, spawnPoints, stopsFor } from '../src/core/hunger/raidPlan.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'

const on = (...ids: string[]): StashBook => ids.reduce((b, id) => markActive(b, id), EMPTY_STASH)
const quests = (...ids: string[]): Quest[] => ids.map((id) => questById(id)!)
const DANGERS = dangersFrom(FOREST, [], null)

test('what can be planned: the quests you are on and the open ones with objectives on the map, yours first; spawns named by the nearest place', () => {
  const book = on('bait-the-bloat', 'along-the-watchtowers')
  const list = plannableQuests(FOREST, book)
  assert.deepEqual(
    list.map((p) => p.quest.id),
    ['along-the-watchtowers', 'bait-the-bloat'],
  )
  assert.equal(list[0].spots.length, 4)
  assert.ok(list.every((p) => p.state === 'active'))
  // Done quests are not offered.
  assert.ok(!plannableQuests(FOREST, { ...book, done: ['along-the-watchtowers'] }).some((p) => p.quest.id === 'along-the-watchtowers'))
  assert.deepEqual(
    spawnPoints(FOREST).map((s) => s.label),
    ['Spawn near Black Wood Mill'],
  )
})

test('stops: objectives about 40 m apart share one, named by the place, with the locked doors there', () => {
  const picks = plannableQuests(FOREST, on('along-the-watchtowers', 'bait-the-bloat'))
  const stops = stopsFor(FOREST, picks)
  assert.equal(stops.length, 5)
  const galerius = stops.find((s) => s.place === 'Galerius Tower')!
  assert.deepEqual(galerius.quests, [{ id: 'along-the-watchtowers', name: 'Along The Watchtowers', what: 'Galerius Watchtower' }])
  assert.deepEqual(galerius.doors, ['Gold Key'])
  assert.ok(stops.some((s) => s.place === 'Deadcliff Camp' && s.quests[0].name === 'Bait the Bloat' && s.quests[0].what === null))
  // The same quest twice at one spot is one stop with the quest once.
  const twice = stopsFor(FOREST, [picks[0], picks[0]])
  assert.equal(twice.length, 4)
  assert.ok(twice.every((s) => s.quests.length === 1))
})

test('the order: the quickest through every stop to the way out, for a few stops by trying every order and for many by improving a first guess', () => {
  // Points on a line: from 0, the quickest is 1, 2, 3 then out at 4.
  const xs = [3, 1, 2]
  const n = xs.length
  const m = xs.flatMap((a) => xs.map((b) => Math.abs(a - b)))
  const r = orderStops(n, xs, m, xs.map((x) => 4 - x))
  assert.deepEqual(
    r.order.map((i) => xs[i]),
    [1, 2, 3],
  )
  assert.equal(r.t, 4)
  // Twelve points round a circle, way out next to the start: once round, not criss-crossing.
  const pts = Array.from({ length: 12 }, (_, i) => ({ x: Math.cos((i * 7 * Math.PI) / 6), y: Math.sin((i * 7 * Math.PI) / 6) }))
  const d = (a: { x: number; y: number }, b: { x: number; y: number }) => Math.hypot(a.x - b.x, a.y - b.y)
  const start = { x: 1.2, y: -0.05 }
  const big = orderStops(
    12,
    pts.map((p) => d(start, p)),
    pts.flatMap((a) => pts.map((b) => d(a, b))),
    pts.map((p) => d(p, { x: 1.2, y: 0.05 })),
  )
  assert.deepEqual([...big.order].sort((a, b) => a - b), Array.from({ length: 12 }, (_, i) => i), 'every stop once')
  const round = 12 * 2 * Math.sin(Math.PI / 12)
  assert.ok(big.t < round + 0.6, `about once round the circle: ${big.t.toFixed(2)}`)
  assert.deepEqual(orderStops(0, [], [], []), { order: [], t: 0 })
})

test('a plan that fits: every stop once from the spawn to a balloon, the time with a stop at each, two minutes spare', () => {
  const book = on('along-the-watchtowers', 'bait-the-bloat')
  const plan = planRaid(FOREST, { ids: ['along-the-watchtowers', 'bait-the-bloat'], book, raidMin: 30, start: { kind: 'best' }, dangers: DANGERS })!
  assert.ok(plan.fits)
  assert.equal(plan.stops.length, 5)
  assert.deepEqual(plan.left, [])
  assert.equal(plan.startLabel, 'the spawn near Black Wood Mill')
  assert.deepEqual(plan.start, { n: 'Player spawn', c: 'spawn', x: 0.9, y: 0.9 })
  assert.ok(plan.extract, 'a balloon at the end')
  const legs = plan.stops.reduce((t, s) => t + s.path.minutes + 1, 0)
  assert.ok(Math.abs(plan.totalMin - (legs + plan.extract!.path.minutes + 0.5)) < 1e-9)
  assert.ok(plan.totalMin <= 30 - SPARE_MIN)
  assert.equal(plan.budgetMin, 28)
  // Where you are, as the start.
  const here = planRaid(FOREST, { ids: ['bait-the-bloat'], book, raidMin: 30, start: { kind: 'here', at: { x: 0.54, y: 0.56 } }, dangers: DANGERS })!
  assert.equal(here.startLabel, 'where you are')
  assert.ok(here.stops[0].path.metres < 40)
  // Quests not ticked, or not on this map, give no plan.
  assert.equal(planRaid(FOREST, { ids: ['making-dough'], book, raidMin: 30, start: { kind: 'best' }, dangers: DANGERS }), null)
})

test('a plan that does not fit: the quest that costs the most is left out and named, and what still fits is kept', () => {
  const book = on('along-the-watchtowers', 'bait-the-bloat')
  const plan = planRaid(FOREST, { ids: ['along-the-watchtowers', 'bait-the-bloat'], book, raidMin: 8, start: { kind: 'best' }, dangers: DANGERS })!
  assert.ok(plan.fits)
  assert.deepEqual(plan.ids, ['bait-the-bloat'])
  assert.equal(plan.left.length, 1)
  assert.equal(plan.left[0].name, 'Along The Watchtowers')
  assert.ok(plan.left[0].moreMin > 5)
  assert.match(raidPlanLine(plan), /Left out to fit: Along The Watchtowers \(about \d+ min more\)\./)
  // Too short even for one: said plainly.
  const tight = planRaid(FOREST, { ids: ['bait-the-bloat'], book, raidMin: 3, start: { kind: 'best' }, dangers: DANGERS })!
  assert.ok(!tight.fits)
  assert.match(raidPlanLine(tight), /more than your 3-minute raid/)
})

test('the packing list: keys and quest items to bring (with what you have), what a quest gives you to take, what to find, what to leave in the stash', () => {
  const book = setCount(setCount(on('making-dough'), 'Grey Ham', 1), 'Flour', 4)
  const forest = packingFor(FOREST, quests('the-garrison', 'bait-the-bloat', 'the-extractors-cache'), book)
  assert.deepEqual(forest.keys, [{ item: 'Bronze Key', need: 1, have: 0, for: ['The Garrison'] }])
  assert.deepEqual(
    forest.bring.map((r) => `${r.need} ${r.item} (${r.have})`),
    ['1 Boiled Water (0)', '1 Fresh Baguette (0)', '3 Grey Ham (1)', '1 Robust Ampoule (0)'],
  )
  // Quests you are on that collect anywhere: found on the way; what you have of it stays in the stash.
  assert.deepEqual(forest.find, [{ item: 'Flour', need: 10, have: 4, for: ['Making Dough'] }])
  assert.deepEqual(forest.leave, [{ item: 'Flour', have: 4, why: 'for Making Dough' }])
  // On another map: only that map's steps; a letter to deliver is said word for word; the ham stays home.
  const farm = packingFor({ ...FOREST, map: 'sarlat-farm' }, quests('sweet-nothings', 'a-gift-for-the-giver', 'bait-the-bloat'), book)
  assert.deepEqual(farm.keys, [{ item: 'Bronze Key', need: 1, have: 0, for: ['A Gift For The Giver'] }])
  assert.deepEqual(farm.bring, [])
  assert.match(farm.carry[0].text, /^Deliver Mr Sweet's letter/)
  const line = packLine(forest)
  assert.match(line, /^Bring: Bronze Key \(you have none\), Boiled Water \(you have none\), Fresh Baguette \(you have none\), 3 Grey Ham \(you have 1\), Robust Ampoule \(you have none\)\./)
  assert.match(line, /Find on the way: 6 Flour\./)
  assert.match(line, /Leave in the stash: 4 Flour\./)
  assert.equal(packLine({ keys: [], bring: [], carry: [], find: [], leave: [] }), 'Nothing to bring for these quests.')
})

test('the plan in words and on the map; "plan my raid" plans through the quests you are on, else it is a loot run', () => {
  const book = on('along-the-watchtowers')
  const plan = planRaid(FOREST, { ids: ['along-the-watchtowers'], book, raidMin: 25, start: { kind: 'best' }, dangers: DANGERS })!
  const line = raidPlanLine(plan)
  assert.match(line, /^Raid plan on Sombre Forest, from the spawn near Black Wood Mill: about \d+ min of your 25\. 1\. /)
  assert.match(line, /Then out: Balloon near [A-Z][a-z]+/)
  assert.doesNotMatch(line, BANNED_CLAIMS)
  const draw = raidPlanDrawing(plan)
  assert.equal(draw.spots[0].cat, 'spawn')
  assert.deepEqual(
    draw.spots.filter((s) => s.step).map((s) => s.step),
    [1, 2, 3, 4],
  )
  assert.equal(draw.spots.at(-1)!.cat, 'extract')
  assert.deepEqual(
    draw.paths.map((p) => p.kind),
    ['run', 'run', 'run', 'run', 'extract'],
  )

  const ctx: MapCtx = { map: 'sombre-forest', atlases: { 'sombre-forest': FOREST }, me: { x: 0.65, y: 0.72 }, book, sightings: [], minutesIn: null, minutesLeft: null, party: 1, active: [], visited: [], route: null, raidLength: 30 }
  const said = mapAsk('plan my raid', ctx)!
  assert.ok(said.raidPlan, 'a raid plan')
  assert.equal(said.raidPlan!.startLabel, 'where you are')
  assert.equal(said.raidPlan!.raidMin, 30)
  assert.match(said.text, /^Raid plan on Sombre Forest, from where you are/)
  assert.equal(said.show!.title, 'Raid plan')
  // The raid timer running: fitted to the time left.
  assert.equal(mapAsk('plan my raid', { ...ctx, minutesLeft: 12 })!.raidPlan!.raidMin, 12)
  // On no quest: a loot run, as before.
  const run = mapAsk('plan my raid', { ...ctx, book: EMPTY_STASH })!
  assert.equal(run.raidPlan, undefined)
  assert.match(run.text, /^Loot run/)
})
