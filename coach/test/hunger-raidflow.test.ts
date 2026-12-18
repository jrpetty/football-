// HUNGER: the Main screen's "Next up" logic around a raid (which map has your quests, what to take in, what is
// still short, the time, what a haul is about worth), finishing a quest (its items come off the stash, with Undo),
// the stash answers it leans on, and the one-click questions before and during a raid.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { builtInProfile } from '../src/profiles/index.ts'
import { completeQuest, EMPTY_STASH, markDone, questById, undoComplete, usedBetween, usedLine, type StashBook } from '../src/core/hunger/quests.ts'
import { AFTER_MINUTES, countLine, questsByMap, questsReady, raidPhase, spare, stillShort, takeIn, timeAdvice, worthOf, worthText } from '../src/core/hunger/raidFlow.ts'
import { stashReply, stashSaid } from '../src/core/hunger/stashSaid.ts'
import { suggestedQuestions } from '../src/ui/suggested.ts'

const book = (over: Partial<StashBook>): StashBook => ({ ...EMPTY_STASH, ...over })
const quests = (...ids: string[]) =>
  ids.map((id) => {
    const q = questById(id)
    assert.ok(q, id)
    return q
  })
const MIN = 60_000

test('the raid phase: during with a raid timer, after for a while once a raid is logged, else before', () => {
  const now = 1_000_000_000
  const clock = { endsAt: now + 20 * MIN, setAt: now - 5 * MIN }
  assert.equal(raidPhase(clock, null, now), 'during')
  assert.equal(raidPhase(clock, now - MIN, now), 'during')
  assert.equal(raidPhase(null, null, now), 'before')
  assert.equal(raidPhase(null, now - 5 * MIN, now), 'after')
  assert.equal(raidPhase(null, now - AFTER_MINUTES * MIN, now), 'before')
  // A clock set wrong (a raid logged "in the future") is not taken as just ended.
  assert.equal(raidPhase(null, now + MIN, now), 'before')
})

test('your quests by map: the map with the most, and the ones with no place on any map', () => {
  const r = questsByMap(quests('bait-the-bloat', 'along-the-watchtowers', 'mapping-the-front', 'making-dough'))
  // In the maps' own order; each map's quests in the order you took them on.
  assert.deepEqual(
    r.maps.map((m) => [m.map, m.quests]),
    [
      ['sarlat-farm', ['Mapping The Front']],
      ['jacques-bridge', []],
      ['sombre-forest', ['Bait the Bloat', 'Along The Watchtowers']],
    ],
  )
  assert.equal(r.best, 'sombre-forest')
  assert.deepEqual(r.anywhere, ['Making Dough'])
  assert.deepEqual(questsByMap([]).best, null)
  assert.deepEqual(questsByMap(quests('making-dough')).best, null)
})

test('take in: items a quest has you leave on a map, counted from the stash and this raid’s haul', () => {
  const b = book({ stash: { 'Grey Ham': 1 }, haul: { 'Grey Ham': 1 }, active: ['bait-the-bloat', 'the-extractors-cache', 'making-dough'] })
  const qs = quests('bait-the-bloat', 'the-extractors-cache', 'making-dough')
  // Bait the Bloat leaves 3 Grey Ham in the forest; Making Dough's flour is brought back, not taken in.
  assert.deepEqual(takeIn(qs, b, 'sombre-forest').find((c) => c.item === 'Grey Ham'), { item: 'Grey Ham', need: 3, have: 2, quests: ['Bait the Bloat'] })
  assert.equal(takeIn(qs, b, 'sombre-forest').some((c) => c.item === 'Flour'), false)
  // The Extractor's Cache: one of each on every map, so three over all of them and one for a single map.
  assert.equal(takeIn(qs, b).find((c) => c.item === 'Robust Ampoule')?.need, 3)
  assert.equal(takeIn(qs, b, 'sarlat-farm').find((c) => c.item === 'Robust Ampoule')?.need, 1)
  assert.equal(takeIn(qs, b, 'sarlat-farm').some((c) => c.item === 'Grey Ham'), false)
})

test('still short and ready: against the stash and this raid’s haul together', () => {
  const short = book({ stash: { Flour: 4 }, active: ['making-dough'] })
  assert.deepEqual(
    stillShort(short).map((n) => [n.item, n.short]),
    [['Flour', 6]],
  )
  assert.deepEqual(questsReady(short), [])
  const ready = book({ stash: { Flour: 6 }, haul: { Flour: 4 }, active: ['making-dough'] })
  assert.deepEqual(stillShort(ready), [])
  assert.deepEqual(
    questsReady(ready).map((q) => q.id),
    ['making-dough'],
  )
  // A quest you are not on is not counted; one with no items is never "ready".
  assert.deepEqual(stillShort(book({ stash: { Flour: 4 } })), [])
  assert.deepEqual(questsReady(book({ active: ['along-the-watchtowers'] })), [])
})

test('what things are about worth: catalogue values, with items that have none counted apart', () => {
  // Flour 3 copper, Grey Ham 26 copper (fan figures).
  assert.deepEqual(worthOf({ Flour: 2, 'Grey Ham': 1 }), { copper: 32, priced: 3, unpriced: 0 })
  assert.equal(worthText(worthOf({ Flour: 2, 'Grey Ham': 1 })), 'about 32 copper')
  assert.equal(worthText(worthOf({ 'Silver Key': 10 })), 'about 1 gold 26 silver')
  assert.equal(worthText(worthOf({ 'Grey Ham': 1, 'Not An Item Anywhere': 2 })), 'about 26 copper (and 2 items with no value listed)')
  assert.equal(worthText(worthOf({ 'Not An Item Anywhere': 2 })), '')
  assert.equal(worthText(worthOf({ Flour: 0, 'Grey Ham': -1 })), '')
  assert.deepEqual(worthOf({}), { copper: 0, priced: 0, unpriced: 0 })
})

test('spare: what no quest still to do needs, with about what it is worth', () => {
  // Crude Ampoule (32 copper each) is in no quest; Flour is kept for Making Dough.
  const s = spare(book({ stash: { 'Crude Ampoule': 2, Flour: 4 } }))
  assert.equal(s.items, 2)
  assert.equal(worthText(s.worth), 'about 64 copper')
  assert.deepEqual(spare(book({ stash: { Flour: 4 } })), { items: 0, worth: { copper: 0, priced: 0, unpriced: 0 } })
})

test('the time: plenty, start heading out at 10 minutes, go at 5, and up', () => {
  const now = 2_000_000_000
  const at = (left: number) => timeAdvice({ endsAt: now + left * MIN, setAt: now - MIN }, now)
  assert.deepEqual(at(25), { level: 'ok', text: '25 min left: time for your quests.' })
  assert.deepEqual(at(10), { level: 'head', text: '10 min left: start heading for a balloon.' })
  assert.deepEqual(at(9.5), { level: 'head', text: '10 min left: start heading for a balloon.' })
  assert.deepEqual(at(5), { level: 'go', text: '5 min left: stop looting and go to a balloon now.' })
  assert.deepEqual(at(0.2), { level: 'go', text: '1 min left: stop looting and go to a balloon now.' })
  assert.equal(at(0).level, 'up')
  assert.equal(at(-1).level, 'up')
  for (const left of [25, 10, 5, 0]) assert.equal(BANNED_CLAIMS.test(at(left).text), false, at(left).text)
})

test('counting one in: how many you have, and what your quests still want of it', () => {
  const b = book({ stash: { Flour: 5 }, active: ['making-dough'] })
  assert.equal(countLine('Flour', b, false), 'Flour: 5 in your stash. 5 more for Making Dough.')
  assert.equal(countLine('Flour', { ...b, haul: { Flour: 2 } }, true), 'Flour: 2 on you, 5 in your stash. 3 more for Making Dough.')
  assert.equal(countLine('Flour', { ...b, stash: { Flour: 10 } }, false), 'Flour: 10 in your stash. Enough for Making Dough.')
  assert.equal(countLine('Rye', { ...b, haul: { Rye: 3 } }, true), 'Rye: 3 on you.')
})

test('finishing a quest takes its items (stash first, then this raid’s haul); Undo puts everything back', () => {
  const before = book({ stash: { Flour: 7, Rye: 2 }, haul: { Flour: 5 }, active: ['making-dough'] })
  const { book: after, used } = completeQuest(before, 'making-dough')
  assert.deepEqual(used, [{ item: 'Flour', stash: 7, haul: 3 }])
  assert.deepEqual(after.stash, { Rye: 2 })
  assert.deepEqual(after.haul, { Flour: 2 })
  assert.deepEqual(after.done, ['making-dough'])
  assert.deepEqual(after.active, [])
  assert.equal(usedLine(used), '10 Flour taken out of your stash and this raid’s haul.')
  assert.deepEqual(undoComplete(after, 'making-dough', used, true), before)

  // Short of what it needs: it takes what there is (the rest was handed in from elsewhere).
  const short = completeQuest(book({ stash: { Flour: 4 } }), 'making-dough')
  assert.deepEqual(short.used, [{ item: 'Flour', stash: 4, haul: 0 }])
  assert.equal(usedLine(short.used), '4 Flour taken out of your stash.')
  assert.equal(usedLine([{ item: 'Grey Ham', stash: 0, haul: 3 }]), '3 Grey Ham taken out of this raid’s haul.')

  // Already done, no items, or not a quest: nothing is taken.
  const done = book({ stash: { Flour: 10 }, done: ['making-dough'] })
  assert.deepEqual(completeQuest(done, 'making-dough'), { book: done, used: [] })
  assert.deepEqual(completeQuest(book({}), 'along-the-watchtowers').used, [])
  assert.deepEqual(completeQuest(before, 'no-such-quest'), { book: before, used: [] })
  assert.equal(usedLine([]), '')
})

test('what a tick took, from the book before and after: only the quest’s own items, stash and haul apart', () => {
  const before = book({ stash: { Flour: 7, Rye: 2 }, haul: { Flour: 5 }, active: ['making-dough'] })
  const { book: after, used } = completeQuest(before, 'making-dough')
  assert.deepEqual(usedBetween('making-dough', before, after), used)
  // Ticked with nothing taken (or other items changed at the same time): nothing is put down to the quest.
  assert.deepEqual(usedBetween('making-dough', before, markDone(before, 'making-dough')), [])
  assert.deepEqual(usedBetween('making-dough', before, { ...markDone(before, 'making-dough'), stash: { Flour: 7 } }), [])
  assert.deepEqual(usedBetween('no-such-quest', before, after), [])
})

test('said: "finished making dough" takes its flour too; "what do my quests need" lists yours before the next ones', () => {
  const b = book({ stash: { Flour: 10 }, active: ['making-dough'] })
  const r = stashSaid('finished making dough', b)
  assert.ok(r)
  assert.match(r.text, /^Ticked off: Making Dough\. 10 Flour taken out of your stash\./)
  assert.deepEqual(r.book.stash, {})

  const short = book({ stash: { Flour: 4 }, active: ['making-dough'] })
  for (const q of ['What do my quests need?', 'what do the quests need', 'what do I need for my quests']) {
    const a = stashReply(q, short)
    assert.ok(a, q)
    assert.match(a.text, /^For your quests: 6 Flour\./, q)
  }
  const a = stashReply('What do my quests need?', short)
  // The next quests' items come once, after yours, never repeated in the first list.
  assert.equal((a?.text.match(/6 Flour/g) ?? []).length, 1)

  // The quest list: "Your quests" when you are on them, "Open now" when you have picked none.
  assert.match(stashReply('what are my quests', short)?.text ?? '', /^Your quest: Making Dough \(/)
  assert.match(stashReply('what are my quests', book({}))?.text ?? '', /^Open now: /)
})

test('one-click questions: HUNGER’s change once a raid timer is set; other games keep theirs', () => {
  const hunger = builtInProfile('hunger')
  const before = suggestedQuestions(hunger)
  const during = suggestedQuestions(hunger, true)
  assert.deepEqual(before, ['What do my quests need?', 'Plan my raid', 'Where do keys spawn?', 'What should I take?', 'What can I sell?'])
  assert.deepEqual(during, ['How long left?', 'What should I check here?', 'Where next?', 'Safest way out', 'What do my quests need?'])
  for (const q of [...before, ...during]) assert.equal(BANNED_CLAIMS.test(q), false, q)
  const dayz = builtInProfile('dayz')
  assert.deepEqual(suggestedQuestions(dayz, true), suggestedQuestions(dayz))
  assert.ok(suggestedQuestions(dayz).length <= 5)
})
