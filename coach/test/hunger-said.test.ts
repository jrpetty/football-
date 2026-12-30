// HUNGER: what the player says about the stash and quests, starting with the examples the Quests tab gives
// ("I found 3 flour", "I have 12 rye in my stash", "I'm on the watchtowers quest", "done the watchtowers quest"),
// and quests named by a word of their name when only one quest has it.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { EMPTY_STASH, questNamed, type StashBook } from '../src/core/hunger/quests.ts'
import { stashSaid } from '../src/core/hunger/stashSaid.ts'

test("the Quests tab's own examples do what it says", () => {
  let b: StashBook = EMPTY_STASH
  const say = (q: string) => {
    const r = stashSaid(q, b)
    assert.ok(r, q)
    b = r.book
    return r.text
  }
  assert.match(say('I found 3 flour'), /^Picked up: 3 Flour/)
  assert.match(say('I have 12 rye in my stash'), /^Noted: 12 Rye in your stash\./)
  assert.match(say("I'm on the watchtowers quest"), /^On it: Along The Watchtowers\./)
  assert.deepEqual(b.active, ['along-the-watchtowers'])
  assert.match(say('done the watchtowers quest'), /^Ticked off: Along The Watchtowers\./)
  assert.deepEqual(b, { version: 1, stash: { Rye: 12 }, haul: { Flour: 3 }, done: ['along-the-watchtowers'], active: [] })
})

test('a quest named by a word of its name: only when one quest has every word said, and not for items', () => {
  assert.equal(questNamed('the watchtowers')?.id, 'along-the-watchtowers')
  assert.equal(questNamed('watchtower')?.id, 'along-the-watchtowers')
  assert.equal(questNamed('the bloat')?.id, 'bait-the-bloat')
  assert.equal(questNamed('dough')?.id, 'making-dough')
  // Two quests have a cache: neither is guessed.
  assert.equal(questNamed('the cache'), null)
  assert.equal(questNamed('12 rye in my stash'), null)
  assert.equal(questNamed('a bronze key'), null)
  assert.equal(questNamed('something random'), null)
})
