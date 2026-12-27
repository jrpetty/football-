// HUNGER: the watcher (src/ui/hungerWatch.ts) with a stand-in session: hands-free raids, what is shown and said
// when live help is on, and nothing shown or said while it is held.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import type { Expedition } from '../src/core/hunger/expeditionBook.ts'
import { addToHaul, EMPTY_STASH, markActive, type StashBook } from '../src/core/hunger/quests.ts'
import type { RaidClock } from '../src/core/hunger/raid.ts'
import { HungerWatch, hudRows, WATCH_START, type WatchState } from '../src/ui/hungerWatch.ts'
import { FOREST } from './hungerAtlas.ts'

function rig(t: { mock: { timers: { enable(o: object): void; tick(ms: number): void } } }, opts: { live?: boolean; settings?: Record<string, string>; raids?: Expedition[] } = {}) {
  t.mock.timers.enable({ apis: ['Date'], now: 1_790_000_000_000 })
  const s = { watch: WATCH_START as WatchState, live: opts.live ?? true, settings: opts.settings ?? {}, clock: null as RaidClock | null, book: EMPTY_STASH as StashBook, me: null as { x: number; y: number; at: number } | null, said: [] as string[], starts: [] as number[], ends: [] as string[] }
  const w = new HungerWatch({
    get: () => s.watch,
    set: (p) => (s.watch = { ...s.watch, ...p }),
    setting: (k) => s.settings[k],
    live: () => s.live,
    say: (text) => s.said.push(text),
    clock: () => s.clock,
    book: () => s.book,
    raids: () => opts.raids ?? [],
    atlas: () => FOREST,
    me: () => s.me,
    balloons: () => [],
    raidStarted: (at) => s.starts.push(at),
    raidEnded: (o) => (s.ends.push(o), void w.close(o)),
  })
  const look = (v: Record<string, string | number | boolean>, mapOpen = false) => {
    w.look(Object.fromEntries(Object.entries(v).map(([k, value]) => [k, { value, observedAt: Date.now() }])), mapOpen)
    t.mock.timers.tick(4000)
  }
  return { s, w, look, tick: (ms: number) => t.mock.timers.tick(ms) }
}
const PLAY = { phase: 'round', health: 'ok', bleeding: 'none', armour: 'full' }

test('hands-free: the raid is started and logged from the screen, once each', (t) => {
  const { s, look, tick } = rig(t as never)
  look(PLAY)
  assert.deepEqual(s.starts, [])
  look(PLAY)
  assert.equal(s.starts.length, 1)
  look(PLAY)
  tick(60_000)
  look({ phase: 'match_end', visibleOutcome: 'failure' })
  look({ phase: 'match_end', visibleOutcome: 'failure' })
  assert.deepEqual(s.ends, ['died'])
  assert.equal(s.starts.length, 1)
})

test('hands-free off: nothing is started or logged, and it asks how the raid ended', (t) => {
  const { s, look, tick } = rig(t as never, { settings: { handsFree: 'Off' } })
  look(PLAY)
  look(PLAY)
  tick(60_000)
  look({ phase: 'match_end', visibleOutcome: 'success' })
  assert.deepEqual([s.starts, s.ends], [[], []])
  assert.ok(s.watch.overAt)
})

test('held: nothing is shown or said in the raid, and the note on it is there at the end', (t) => {
  const { s, w, look } = rig(t as never, { live: false })
  look(PLAY)
  for (let i = 0; i < 8; i++) look({ ...PLAY, bleeding: 'mid', health: 'critical' })
  assert.deepEqual([s.said, s.watch.notices, s.watch.hud], [[], [], []])
  s.me = { x: 0.32, y: 0.66, at: Date.now() }
  s.clock = { setAt: Date.now(), endsAt: Date.now() + 60_000 }
  w.placed()
  w.leaving()
  w.gained()
  assert.deepEqual([s.said, s.watch.notices], [[], []])
  const c = w.close('died')!
  assert.match(c.text, /^When you died you were bleeding/)
  assert.ok(c.report.bled >= 24)
})

test('live: said, listed newest first, and the talk level is kept to', (t) => {
  const { s, look } = rig(t as never)
  look(PLAY)
  look({ ...PLAY, bleeding: 'mid' })
  look({ ...PLAY, bleeding: 'mid' })
  look(PLAY)
  look(PLAY)
  assert.equal(s.said.length, 2)
  assert.equal(s.watch.notices[0].text, 'Bleeding stopped.')
  assert.deepEqual(s.watch.hud.map((r) => r.key), ['health', 'armour'])
  s.settings.watchTalk = 'Urgent only'
  look({ ...PLAY, energy: 'empty' })
  assert.equal(s.said.length, 2)
  s.settings.watchTalk = 'Nothing'
  look({ ...PLAY, health: 'critical' })
  assert.equal(s.said.length, 2)
  assert.ok(s.watch.notices.length >= 3)
})

test('places are said once a raid, and time to leave only with a fresh spot', (t) => {
  const { s, w, tick } = rig(t as never)
  s.book = markActive(EMPTY_STASH, 'along-the-watchtowers')
  s.clock = { setAt: Date.now(), endsAt: Date.now() + 25 * 60_000 }
  w.told()
  s.me = { x: 0.5, y: 0.2, at: Date.now() }
  w.placed()
  w.placed()
  assert.deepEqual(s.said.length, 1)
  assert.match(s.said[0], /^Galerius Tower\. Along The Watchtowers/)
  tick(23 * 60_000)
  w.leaving()
  assert.equal(s.said.length, 1, 'the spot is 23 minutes old')
  s.me = { ...s.me, at: Date.now() }
  w.leaving()
  w.leaving()
  assert.equal(s.said.length, 2)
  assert.match(s.said[1], /^(Time to head out|Leave now)\./)
})

test('the haul: a quest that now has all it needs is said once', (t) => {
  const { s, w } = rig(t as never)
  s.book = markActive(EMPTY_STASH, 'making-dough')
  w.told()
  s.clock = { setAt: Date.now(), endsAt: Date.now() + 25 * 60_000 }
  w.gained()
  assert.deepEqual(s.said, [])
  s.book = addToHaul(s.book, 'Flour', 10)
  w.gained()
  w.gained()
  assert.deepEqual(s.said, ['That is everything for Making Dough. Get out with it.'])
})

test('a raid hardly watched says nothing about itself; readings make plain rows', (t) => {
  const { w, look } = rig(t as never)
  look(PLAY)
  look(PLAY)
  assert.equal(w.close('died'), null)
  const at = 1
  assert.deepEqual(hudRows({ health: { value: 'very_low', at }, bleeding: { value: 'none', at }, ammoLoaded: { value: 0, at }, ammoSpare: { value: 4, at }, extractCountdown: { value: 12, at } }).map((r) => `${r.label} ${r.value}`), ['Health very low', 'Shots 0 loaded, 4 spare', 'Balloon 12 s'])
})
