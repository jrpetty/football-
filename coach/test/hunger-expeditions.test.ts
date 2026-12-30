// HUNGER expedition log: the book's checks, the numbers, where raids end, the answers out loud, and what
// "I died at ..." hands the session.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import type { Atlas } from '../src/core/hunger/atlas.ts'
import {
  addExpedition,
  byMap,
  expeditionId,
  expeditionLine,
  expeditionReply,
  expeditionStats,
  hotspotLine,
  hotspots,
  isExpedition,
  isExpeditionBook,
  MAX_EXPEDITIONS,
  noteFromWords,
  outTrend,
  placeOf,
  placeSaid,
  statsLine,
  type Expedition,
} from '../src/core/hunger/expeditions.ts'
import { stashSaid } from '../src/core/hunger/stashSaid.ts'
import { EMPTY_STASH } from '../src/core/hunger/quests.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'

const NOW = Date.parse('2026-12-10T18:00:00Z')
const MIN = 60_000

// A small atlas: three named places and a balloon.
const ATLAS: Atlas = {
  version: 1,
  map: 'sombre-forest',
  name: 'Sombre Forest',
  widthM: 2000,
  spots: [
    { n: 'Basin Bridge Redoubt', x: 0.3, y: 0.3, c: 'location' },
    { n: "Garnier's Mill", x: 0.7, y: 0.4, c: 'location' },
    { n: 'Gunline Fort', x: 0.5, y: 0.8, c: 'location' },
    { n: 'Balloon', x: 0.72, y: 0.42, c: 'extract' },
  ],
  quests: {},
  fetchedAt: '2026-12-01T00:00:00Z',
} as unknown as Atlas
const atlasFor = (m: string) => (m === 'sombre-forest' ? ATLAS : null)

let n = 0
function ex(p: Partial<Expedition> & Pick<Expedition, 'outcome'>): Expedition {
  n++
  return { id: `ex-test${String(n).padStart(4, '0')}`, map: 'sombre-forest', endedAt: NOW - (100 - n) * 30 * MIN, haul: {}, ...p }
}

test('the book: real expeditions pass, anything odd is refused', () => {
  const good = ex({ outcome: 'died', haul: { Flour: 3 }, startedAt: NOW - 200 * 30 * MIN, at: { x: 0.3, y: 0.3, space: 'atlas' }, place: 'Basin Bridge Redoubt', party: 2, note: 'to a trio', quests: ['making-dough'] })
  assert.equal(isExpedition({ ...good, startedAt: good.endedAt - 20 * MIN }), true)
  assert.equal(isExpeditionBook({ version: 1, expeditions: [{ ...good, startedAt: good.endedAt - 20 * MIN }] }), true)
  const bad: unknown[] = [
    { ...good, id: 'nope' },
    { ...good, outcome: 'won' },
    { ...good, haul: { Flour: -1 } },
    { ...good, haul: { Flour: 1.5 } },
    { ...good, startedAt: good.endedAt + MIN },
    { ...good, startedAt: good.endedAt - 7 * 3600_000 },
    { ...good, note: 'a\u0007b' },
    { ...good, place: '<img>' },
    { ...good, at: { x: 1.2, y: 0.5 } },
    { ...good, at: { x: 0.2, y: 0.5, space: 'atlas', extra: 1 } },
    { ...good, party: 4 },
    { ...good, endedAt: 12 },
    { ...good, map: 'Sombre Forest' },
  ]
  for (const b of bad) assert.equal(isExpedition(b), false, JSON.stringify(b))
  assert.equal(isExpeditionBook({ version: 1, expeditions: [good, good] }), false, 'the same id twice')
  assert.equal(isExpeditionBook({ version: 2, expeditions: [] }), false)
  assert.match(expeditionId(NOW, () => 0.5), /^ex-[a-z0-9]{4,24}$/)
})

test('the log keeps the newest, oldest first', () => {
  const a = ex({ outcome: 'died', endedAt: NOW - 2 * MIN })
  const b = ex({ outcome: 'extracted', endedAt: NOW - 5 * MIN })
  const list = addExpedition(addExpedition([], a), b)
  assert.deepEqual(
    list.map((e) => e.id),
    [b.id, a.id],
  )
  let many: Expedition[] = []
  for (let i = 0; i < MAX_EXPEDITIONS + 5; i++) many = addExpedition(many, { ...a, id: `ex-many${String(i).padStart(5, '0')}`, endedAt: NOW - (MAX_EXPEDITIONS + 5 - i) * MIN })
  assert.equal(many.length, MAX_EXPEDITIONS)
  assert.equal(many[0].id, 'ex-many00005')
})

test('the numbers: got out of, items, minutes, the run and each map', () => {
  const list = [
    ex({ outcome: 'extracted', haul: { Flour: 4, Rye: 2 }, startedAt: NOW - 100 * 30 * MIN }),
    ex({ outcome: 'died', haul: { Flour: 3 } }),
    ex({ outcome: 'extracted', haul: { Flour: 10 }, map: 'sarlat-farm' }),
    ex({ outcome: 'extracted', haul: {} }),
    ex({ outcome: 'extracted', haul: { Bandage: 2 } }),
  ]
  // The first had a timer: 20 minutes.
  list[0] = { ...list[0], startedAt: list[0].endedAt - 20 * MIN }
  const s = expeditionStats(list)
  assert.equal(s.raids, 5)
  assert.equal(s.out, 4)
  assert.equal(s.died, 1)
  assert.equal(s.outRate, 0.8)
  assert.equal(s.itemsOut, (6 + 10 + 0 + 2) / 4)
  assert.equal(s.itemsLost, 3)
  assert.equal(s.minutes, 20)
  assert.equal(s.timed, 1)
  assert.deepEqual(s.streak, { outcome: 'extracted', n: 3 })
  const rows = byMap(list)
  assert.deepEqual(
    rows.map((r) => [r.name, r.stats.raids, r.stats.out]),
    [
      ['Sombre Forest', 4, 3],
      ['Sarlat Farm', 1, 1],
    ],
  )
  const t = outTrend(list, 2)
  assert.deepEqual(t, { last: { out: 2, of: 2 }, before: null })
  assert.equal(expeditionStats([]).outRate, null)
  assert.equal(outTrend(list.slice(0, 3)), null)
})

test('where raids end: the place said, else the nearest named place, and the line about it', () => {
  const list = [
    ex({ outcome: 'died', place: 'Basin Bridge Redoubt' }),
    ex({ outcome: 'died', at: { x: 0.31, y: 0.29, space: 'atlas' } }),
    ex({ outcome: 'died', at: { x: 0.52, y: 0.79, space: 'atlas' } }),
    ex({ outcome: 'extracted', at: { x: 0.71, y: 0.41, space: 'atlas' } }),
    ex({ outcome: 'died', level: 'the-pit-ii' }),
  ]
  assert.equal(placeOf(list[1], ATLAS), 'Basin Bridge Redoubt')
  assert.equal(placeOf(list[4], ATLAS), 'The Pit II')
  const h = hotspots(list, 'died', atlasFor)
  assert.deepEqual(h[0], { label: 'Basin Bridge Redoubt', map: 'sombre-forest', n: 2, of: 4 })
  assert.equal(hotspotLine(list, 'died', atlasFor), 'You die most near Basin Bridge Redoubt: 2 of your 4 deaths on Sombre Forest.')
  // One extraction is not a pattern.
  assert.equal(hotspotLine(list, 'extracted', atlasFor), null)
})

test('asked out loud: how am I doing, where do I die most, where did I die, the last raid', () => {
  const list = [
    ex({ outcome: 'died', place: 'Basin Bridge Redoubt', haul: { Flour: 2 } }),
    ex({ outcome: 'extracted', haul: { Flour: 5 } }),
    ex({ outcome: 'died', at: { x: 0.3, y: 0.31, space: 'atlas' } }),
    ex({ outcome: 'extracted', haul: { Rye: 1 }, map: 'sarlat-farm', endedAt: NOW - 3 * 3600_000 }),
  ]
  const ask = (q: string) => expeditionReply(q, list, atlasFor, NOW, 'sombre-forest')?.text ?? null
  assert.match(ask('How am I doing?') ?? '', /^4 expeditions logged: out alive from 2 \(50%\)\./)
  assert.match(ask('coach, what is my extract rate') ?? '', /Sombre Forest: out of 1 of 3 \(33%\)\. Sarlat Farm: out of 1 of 1 \(100%\)/)
  assert.equal(ask('where do I die most'), 'You die most near Basin Bridge Redoubt: 2 of your 2 deaths on Sombre Forest.')
  assert.match(ask('Where did I die?') ?? '', /^Died on Sombre Forest near Basin Bridge Redoubt, .*: nothing noted in the haul\.$/)
  assert.match(ask('how did my last raid go') ?? '', /^Got out on Sarlat Farm, 3 h ago: 1 item brought out\.$/)
  assert.equal(ask('where is the mill'), null)
  assert.equal(ask('take me to the nearest balloon'), null)
  assert.match(expeditionReply('how am i doing', [], atlasFor, NOW)?.text ?? '', /^No expeditions logged yet\./)
  // Nothing said by the coach carries a claim it cannot back.
  for (const q of ['how am i doing', 'where do i die most', 'where did i die', 'my last raid', 'where do i usually extract']) {
    const t = ask(q)
    if (t) assert.doesNotMatch(t, BANNED_CLAIMS, t)
  }
  const streak = Array.from({ length: 4 }, () => ex({ outcome: 'died' }))
  assert.match(statsLine(streak), /4 deaths in a row/)
  assert.doesNotMatch(statsLine(streak), BANNED_CLAIMS)
  assert.match(expeditionLine({ ...list[0], quests: ['nope-quest'], startedAt: list[0].endedAt - 18 * MIN }, ATLAS, NOW), /; ticked nope-quest; 18 min\.$/)
})

test('"I died at Basin Bridge Redoubt": the raid ended, and the words after it for the place and the note', () => {
  const book = { ...EMPTY_STASH, haul: { Flour: 3 } }
  const died = stashSaid('I died at Basin Bridge Redoubt', book)
  assert.equal(died?.ended, 'died')
  assert.equal(died?.said, 'at Basin Bridge Redoubt')
  assert.deepEqual(died?.book.haul, {})
  const out = stashSaid('We extracted', book)
  assert.equal(out?.ended, 'extracted')
  assert.equal(out?.said, undefined)
  assert.equal(stashSaid('picked up 3 flour', book)?.ended, undefined)
  assert.deepEqual(placeSaid('at basin bridge redoubt', ATLAS), { place: 'Basin Bridge Redoubt', x: 0.3, y: 0.3 })
  assert.equal(placeSaid('to a bear', ATLAS), null)
  assert.equal(noteFromWords('at Basin Bridge Redoubt', 'Basin Bridge Redoubt'), undefined)
  assert.equal(noteFromWords('to a trio near the mill', null), 'to a trio near the mill')
  assert.equal(noteFromWords('to a trio by Gunline Fort', 'Gunline Fort'), 'to a trio by Gunline Fort')
})
