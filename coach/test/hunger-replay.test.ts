// HUNGER: the raid replay (src/core/hunger/replay.ts): what is noted, that it stays small, and what it says.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { isExpedition, type Expedition } from '../src/core/hunger/expeditionBook.ts'
import { deathHabit, healthAt, isReplay, MAX_HEALTH, momentText, RaidTrace, replayNotes, spotAt, type Replay } from '../src/core/hunger/replay.ts'

const S = 1000
function trace(feed: (t: RaidTrace) => void) {
  const t = new RaidTrace(0)
  feed(t)
  return t
}
/** Health held at `v` twice a second from a to b (seconds). */
const hold = (t: RaidTrace, v: number, a: number, b: number) => {
  for (let s = a; s <= b; s += 0.5) t.pct(v, s * S)
}

test('a raid: one hit however many frames it takes, the heal after it, and names with their times', () => {
  const r = trace((t) => {
    hold(t, 100, 0, 60)
    t.pct(80, 60.5 * S)
    t.pct(62, 61 * S)
    t.pct(52, 61.5 * S)
    hold(t, 52, 62, 100)
    hold(t, 90, 101, 200)
    t.mark('place', 70 * S, 'Basin Bridge')
    t.mark('place', 170 * S, 'Basin Bridge')
    t.mark('item', 150 * S, '3 Flour')
    t.mark('kill', 160 * S)
    t.mark('kill', 165 * S)
  }).close(300 * S, [10 * S, 70 * S])!
  assert.ok(isReplay(r))
  assert.deepEqual(r.moments.map((m) => [m.t, momentText(m)]), [[61, 'Hit for 48%'], [70, 'At Basin Bridge'], [101, 'Healed 38%'], [150, 'Picked up 3 Flour'], [160, 'Kill'], [165, 'Kill']])
  assert.equal(healthAt(r, 30), 100)
  assert.equal(healthAt(r, 80), 52)
  assert.equal(healthAt(r, 59), 100, 'level up to the hit, not sloping down to it')
  assert.deepEqual([spotAt(r, 5), spotAt(r, 12), spotAt(r, 299)], [null, 0, 1])
  assert.deepEqual(replayNotes(r, 'extracted'), ['Biggest hit: 48% of your health, 1:01 in.'])
})

test('it stays small in a long busy raid, and keeps the falls', () => {
  const r = trace((t) => {
    for (let s = 0; s < 1500; s += 0.5) t.pct(s >= 700 && s < 720 ? 9 : 60 + Math.round(30 * Math.sin(s / 7)), s * S)
  }).close(1500 * S)!
  assert.ok(r.health.length <= MAX_HEALTH)
  assert.ok(isReplay(r))
  assert.ok(healthAt(r, 710)! <= 12)
  assert.ok(JSON.stringify(r).length < 12_000)
})

test('when only the AI read it: rough steps, and no exact claims', () => {
  const r = trace((t) => {
    for (let s = 0; s < 120; s += 4) t.step(s < 60 ? 'ok' : 'very_low', s * S)
  }).close(130 * S)!
  assert.equal(r.rough, true)
  assert.equal(healthAt(r, 30), 75)
  assert.equal(healthAt(r, 100), 18)
  assert.deepEqual(replayNotes(r, 'died'), [])
  // The bar read after all: its numbers take over.
  const mixed = trace((t) => (t.step('low', 0), hold(t, 100, 1, 60))).close(61 * S)!
  assert.equal(mixed.rough, undefined)
  assert.equal(mixed.health[0][1], 100)
})

test('health that stays level is drawn to the last look at it, and no further', () => {
  const r = new RaidTrace(0)
  for (let s = 0; s <= 50; s++) r.pct(s < 40 ? 100 : 36, s * 1000)
  assert.deepEqual(r.close(60_000)!.health.at(-1), [50, 36])
})

test('nothing worth showing gives no replay', () => {
  assert.equal(trace((t) => hold(t, 100, 0, 5)).close(6 * S), null)
  assert.equal(trace(() => {}).close(600 * S), null)
})

const died = (i: number, health: [number, number][], secs = 600): { outcome: string; endedAt: number; replay: Replay } => ({ outcome: 'died', endedAt: i, replay: { secs, health, moments: [] } })
test('how deaths go, over several raids', () => {
  const hurt = (i: number) => died(i, [[0, 100], [500, 45], [600, 5]])
  const sudden = (i: number) => died(i, [[0, 100], [590, 100], [600, 5]])
  assert.equal(deathHabit([1, 2, 3].map(hurt)), null, 'too few')
  assert.match(deathHabit([1, 2, 3, 4].map(hurt))!.text, /^In 4 of your last 4 deaths you were already hurt/)
  assert.match(deathHabit([sudden(1), sudden(2), sudden(3), hurt(4)])!.text, /^In 3 of your last 4 deaths you were near full health/)
  assert.deepEqual(replayNotes(hurt(1).replay, 'died').at(0)?.startsWith('You had been at half health or less for'), true)
  assert.match(replayNotes(sudden(1).replay, 'died')[0], /^You went from over half health to dead in about \d+ seconds?/)
})

test('a record is checked before it is kept: odd values, too much, or a path that does not match are refused', () => {
  const ok: Replay = { secs: 100, health: [[0, 100], [50, 40]], moments: [{ t: 50, k: 'hit', n: 60 }], path: [1, 60] }
  assert.ok(isReplay(ok))
  for (const bad of [{ ...ok, secs: -1 }, { ...ok, health: [[50, 1], [0, 2]] }, { ...ok, health: [[0, 101]] }, { ...ok, moments: [{ t: 1, k: 'enemy' }] }, { ...ok, moments: [{ t: 1, k: 'item', what: '<b>' }] }, { ...ok, extra: 1 }, { ...ok, path: [5, 1] }, { ...ok, rough: false }]) assert.ok(!isReplay(bad), JSON.stringify(bad))
  const e = { id: 'ex-abcd1', map: 'sombre-forest', endedAt: 1_790_000_000_000, outcome: 'died', haul: {}, path: [{ x: 0.1, y: 0.1 }, { x: 0.2, y: 0.2 }], replay: ok } as unknown as Expedition
  assert.ok(isExpedition(e))
  assert.ok(!isExpedition({ ...e, path: undefined }))
})
