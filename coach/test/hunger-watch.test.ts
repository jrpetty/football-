// HUNGER: what the coach notices on your own HUD (raid start and end, treatment lines, the balloon timer, what was
// going on when you died) and what it says as you reach a place or run out of time. Made-up readings and map.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { haulNote, leaveNote, placeAt, placeNote } from '../src/core/hunger/arrive.ts'
import { isExpedition, type Expedition } from '../src/core/hunger/expeditionBook.ts'
import { EMPTY_STASH, markActive } from '../src/core/hunger/quests.ts'
import { isWatchReport, MENU_OVER_MS, MIN_RAID_MS, RaidSense, RaidWatch, spanWords, watchLine, watchPattern, type Notice, type Readings, type WatchReport } from '../src/core/hunger/watch.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { FOREST } from './hungerAtlas.ts'

const clean = (text: string) => assert.equal(BANNED_CLAIMS.test(text), false, text)
const read = (at: number, v: Record<string, string | number | boolean>): Readings => Object.fromEntries(Object.entries(v).map(([k, value]) => [k, { value, at }]))
/** Looks at your HUD, one every `step` ms: every line said, with when. */
function play(looks: readonly (Record<string, string | number | boolean> | null)[], step = 4000, watch = new RaidWatch()): { watch: RaidWatch; said: (Notice & { t: number })[] } {
  const said: (Notice & { t: number })[] = []
  looks.forEach((v, i) => {
    const n = watch.feed(v ? read(i * step, v) : {}, i * step)
    if (n) (clean(n.text), said.push({ ...n, t: i * step }))
  })
  return { watch, said }
}
const FINE = { health: 'ok', bleeding: 'none', poisoned: 'none', maimed: false, armour: 'full' }

test('a raid starts on two looks at play and ends on its end screen; a held-over or early one does not count', () => {
  const s = new RaidSense()
  const look = (phase: string | null, at: number, more: { outcome?: string; mapOpen?: boolean; hub?: boolean } = {}) => s.feed({ phase: phase ? { value: phase, at } : null, outcome: more.outcome ?? null, mapOpen: more.mapOpen ?? false, hub: more.hub ?? false }, at)
  assert.equal(look('match_end', 0, { outcome: 'failure' }), null, 'an end screen with no raid before it')
  assert.equal(look('round', 1000), null)
  assert.equal(s.feed({ phase: { value: 'round', at: 1000 }, outcome: null, mapOpen: false, hub: false }, 3000), null, 'the same look again')
  assert.deepEqual(look('round', 5000), { type: 'start', at: 1000 })
  assert.equal(look('match_end', 20_000, { outcome: 'failure' }), null, 'too soon to be this raid')
  assert.equal(look('menu', 60_000, { mapOpen: true }), null)
  assert.equal(look('match_end', 90_000, {}), null, 'an end screen that does not say how')
  assert.deepEqual(look('match_end', 95_000, { outcome: 'success' }), { type: 'end', outcome: 'extracted' })
  assert.equal(look('match_end', 99_000, { outcome: 'success' }), null, 'once')
  assert.equal(s.running, false)
  // Watching a squadmate after you died is not a new raid; one starts once the menus were seen.
  assert.equal(look('round', 103_000), null)
  assert.equal(look('round', 107_000), null)
  look('menu', 120_000)
  assert.equal(look('round', 130_000), null)
  assert.equal(look('round', 134_000)?.type, 'start')
})

test('one stray look at play is not a raid; back in the Chateau without an end screen asks how it went', () => {
  const s = new RaidSense()
  const f = (phase: string, at: number, hub = false, mapOpen = false) => s.feed({ phase: { value: phase, at }, outcome: null, mapOpen, hub }, at)
  f('round', 0)
  f('menu', 4000)
  assert.equal(f('round', 8000), null)
  assert.equal(f('round', 12_000)?.type, 'start')
  assert.equal(f('menu', 30_000, true), null, 'the stash seconds after the start is not believed')
  assert.deepEqual(f('menu', 8000 + MIN_RAID_MS + 1000, true), { type: 'over' })
  // No stash seen: a long spell in the menus.
  f('round', 200_000)
  f('round', 204_000)
  assert.equal(f('menu', 300_000), null)
  assert.equal(f('menu', 300_000 + 20_000, false, true), null, 'the map open is not the menus')
  assert.deepEqual(f('menu', 300_000 + MENU_OVER_MS), { type: 'over' })
  f('menu', 499_000)
  // Said by the player: the end screen that follows is not a second end.
  f('round', 500_000)
  f('round', 504_000)
  s.told(false, 600_000)
  assert.equal(s.feed({ phase: { value: 'match_end', at: 601_000 }, outcome: 'failure', mapOpen: false, hub: false }, 601_000), null)
})

test('bleeding is said on the second look, once, then again while it lasts, and when it stops', () => {
  const { said, watch } = play([FINE, { ...FINE, bleeding: 'light' }, ...Array(11).fill({ ...FINE, bleeding: 'light' }), FINE, FINE])
  assert.deepEqual(said.map((n) => n.id), ['treat-bleeding', 'bleeding-again', 'bleed-over'])
  assert.equal(said[0].t, 8000)
  assert.match(said[1].text, /^Still bleeding, \d+ seconds now\./)
  assert.equal(watch.report().bled, 48)
  assert.deepEqual(watch.report().end, [])
})

test('one odd reading says nothing; a heavy bleed or critical health is said at once', () => {
  assert.deepEqual(play([FINE, { ...FINE, bleeding: 'light' }, FINE, { ...FINE, maimed: true }, FINE]).said, [])
  assert.equal(play([FINE, { ...FINE, bleeding: 'heavy' }]).said[0].text.startsWith('Bleeding heavily. Stop and get behind cover.'), true)
  assert.equal(play([{ ...FINE, health: 'low' }, { ...FINE, health: 'critical' }]).said.length, 1)
})

test('several things wrong are one line, in the order to treat them', () => {
  const bad = { ...FINE, bleeding: 'mid', health: 'very_low', poisoned: 'light' }
  const { said } = play([{ ...FINE, health: 'low' }, bad, bad])
  assert.equal(said.length, 1)
  assert.equal(said[0].text, 'Bleeding, health very low and poisoned. Behind cover: dress the bleed, then take an antidote, then heal.')
  assert.equal(said[0].urgency, 'urgent')
})

test('health falling two steps in a few looks is said first; the same drop is not said twice', () => {
  const { said, watch } = play([FINE, { ...FINE, health: 'very_low' }, { ...FINE, health: 'very_low' }, { ...FINE, health: 'very_low' }])
  assert.equal(said[0].text, 'Health dropping fast. Break off and get behind cover.')
  assert.equal(said.length, 1)
  assert.equal(watch.report().drops, 1)
  assert.deepEqual(play([FINE, { ...FINE, health: 'low' }, { ...FINE, health: 'low' }, { ...FINE, health: 'low' }, { ...FINE, health: 'low' }, { ...FINE, health: 'very_low' }]).said, [], 'a slow fall is not a fast drop')
})

test('what is in your quick slots is named; nothing that fits there sends you to your bag', () => {
  const bleed = { ...FINE, bleeding: 'mid' }
  assert.match(play([{ ...bleed, supplies: 'Weak Antidote x1; Sterile Dressing x2' }, bleed]).said[0].text, /Use your Sterile Dressing\.$/)
  assert.match(play([{ ...bleed, supplies: 'Sterile Dressing x0; Ampoule x1' }, bleed]).said[0].text, /none showing in your quick slots, so check your bag\.$/)
  assert.match(play([bleed, bleed]).said[0].text, /Dress it now\.$/)
  const sick = { ...FINE, poisoned: 'light', supplies: 'Robust Antidote x1' }
  assert.equal(play([sick, sick]).said[0].text, 'Poisoned. Use your Robust Antidote.')
})

test('the balloon timer: when it starts, near the end, and when it goes before it ran down', () => {
  const run = play([FINE, { ...FINE, extractCountdown: 28 }, { ...FINE, extractCountdown: 24 }, { ...FINE, extractCountdown: 20 }, { ...FINE, extractCountdown: 5 }, { ...FINE, extractCountdown: 1 }])
  assert.deepEqual(run.said.map((n) => n.id), ['balloon', 'balloon-near'])
  const left = play([{ ...FINE, extractCountdown: 28 }, FINE, FINE, FINE, FINE, FINE])
  assert.deepEqual(left.said.map((n) => n.id), ['balloon', 'balloon-lost'])
})

test('ammunition and energy: an empty gun after a moment, the last shots once, nothing when they are not on screen', () => {
  const dry = { ...FINE, ammoLoaded: 0, ammoSpare: 6 }
  assert.deepEqual(play([dry, dry, dry, dry]).said.map((n) => n.text), ['Your gun is empty. Reload out of sight.'])
  assert.deepEqual(play([{ ...FINE, ammoLoaded: 1, ammoSpare: 0 }, { ...FINE, ammoLoaded: 1, ammoSpare: 0 }, { ...FINE, ammoLoaded: 1, ammoSpare: 0 }]).said.map((n) => n.text), ['Last shot loaded, none spare.'])
  assert.equal(play([{ ...FINE, energy: 'empty' }]).said[0].id, 'winded')
  assert.deepEqual(play([{}, {}, null, {}]).said, [])
})

test('a state lost from the screen is unknown, not over, and is not counted over a gap', () => {
  const bleed = { ...FINE, bleeding: 'mid' }
  const w = play([bleed, bleed, ...Array(8).fill(null)])
  assert.deepEqual(w.said.map((n) => n.id), ['treat-bleeding'], 'no "stopped" for a bleed it lost sight of')
  assert.equal(w.watch.report().bled, 4)
  assert.equal(w.watch.pressing(60_000), false)
})

const report = (end: WatchReport['end'], more: Partial<WatchReport> = {}): WatchReport => ({ bled: 0, poisoned: 0, low: 0, broken: 0, drops: 0, end, ...more })
const raid = (i: number, outcome: Expedition['outcome'], more: Partial<Expedition> = {}): Expedition => ({ id: `ex-test${i}000`, map: 'sombre-forest', endedAt: 1_790_000_000_000 + i * 3_600_000, outcome, haul: {}, ...more })

test('after the raid: what was going on at the end, and over the raid', () => {
  const dying = { ...FINE, bleeding: 'mid', armour: 'broken', health: 'critical' }
  const { watch } = play([{ ...FINE, health: 'low' }, ...Array(12).fill(dying)])
  const r = watch.report()
  assert.deepEqual(r.end, ['bleeding', 'no-armour'])
  const line = watchLine(r, 'died', watch.lasting())
  assert.equal(line, 'When you died you were bleeding (44 seconds) and without working armour (44 seconds). Over the raid you were bleeding for 44 seconds, on very low health for 44 seconds and without working armour for 44 seconds.')
  clean(line)
  assert.equal(watchLine(report([]), 'extracted'), '')
  assert.equal(spanWords(1), '1 second')
  assert.equal(spanWords(140), '2 min 20 s')
  assert.equal(spanWords(119), '2 minutes')
})

test('a pattern needs three watched deaths and shows up in two of every five', () => {
  const deaths = [raid(1, 'died', { watch: report(['bleeding']) }), raid(2, 'died', { watch: report(['bleeding', 'no-armour']) })]
  assert.equal(watchPattern(deaths), null)
  const p = watchPattern([...deaths, raid(3, 'died', { watch: report([]) }), raid(4, 'extracted', { watch: report(['poisoned']) }), raid(5, 'died')])!
  assert.equal(p.code, 'bleeding')
  assert.equal(p.text, 'In 2 of your last 3 deaths the coach watched, you were bleeding at the end.')
  clean(p.text)
  clean(p.fix)
  assert.equal(watchPattern([1, 2, 3, 4, 5, 6].map((i) => raid(i, 'died', { watch: report(i <= 2 ? ['maimed'] : []) }))), null)
})

test('a raid record keeps the report, and a bad one is refused', () => {
  assert.equal(isExpedition(raid(1, 'died', { watch: report(['bleeding'], { bled: 40 }) })), true)
  for (const bad of [{ ...report([]), bled: -1 }, { ...report([]), end: ['bleeding', 'bleeding'] }, { ...report([]), end: ['sad'] }, { ...report([]), note: 'x' }, { ...report([]), low: 1.5 }, null, []]) {
    assert.equal(isWatchReport(bad), false)
    assert.equal(isExpedition({ ...raid(1, 'died'), watch: bad }), false)
  }
})

test('reaching a place: your quest, the boss that can be there and your deaths near it; nothing to say is nothing said', () => {
  const quarry = FOREST.spots.find((s) => s.n === 'Pale Quarry')!
  const tower = FOREST.spots.find((s) => s.n === 'Galerius Tower')!
  assert.equal(placeAt(FOREST, { x: 0.302, y: 0.652 })?.n, 'Pale Quarry')
  assert.equal(placeAt(FOREST, { x: 0.4, y: 0.4 }), null)
  const book = markActive(EMPTY_STASH, 'along-the-watchtowers')
  assert.match(placeNote(FOREST, tower, book, [])!.text, /^Galerius Tower\. Along The Watchtowers: your quest is here\.$/)
  const deaths = [raid(1, 'died', { place: 'Pale Quarry' }), raid(2, 'died', { at: { x: 0.31, y: 0.66, space: 'atlas' } }), raid(3, 'extracted', { place: 'Pale Quarry' })]
  const q = placeNote(FOREST, quarry, book, deaths)!
  assert.match(q.text, /^Pale Quarry\. Pitchskin can be here.*You have died near here twice\.$/)
  clean(q.text)
  assert.equal(placeNote(FOREST, FOREST.spots.find((s) => s.n === 'Deadcliff Camp')!, EMPTY_STASH, []), null)
})

test('time to leave is the run to a balloon against the time left', () => {
  const me = { x: 0.7, y: 0.7 }
  assert.equal(leaveNote(FOREST, me, 20, []), null)
  const soon = leaveNote(FOREST, me, 3.5, [])!
  assert.equal(soon.level, 'soon')
  assert.match(soon.text, /^Time to head out\. .*Check on your map that it is up\.$/)
  const now = leaveNote(FOREST, me, 1.2, [])!
  assert.equal(now.level, 'now')
  assert.match(now.text, /^Leave now\./)
  for (const n of [soon, now]) clean(n.text)
  assert.equal(leaveNote(FOREST, me, 0, []), null)
})

test('a good haul is judged against your own raids', () => {
  const raids = [1, 2, 3].map((i) => raid(i, 'extracted', { worth: 1000 }))
  assert.equal(haulNote(1400, raids), null)
  assert.equal(haulNote(5000, raids.slice(1)), null)
  clean(haulNote(1500, raids)!)
})
