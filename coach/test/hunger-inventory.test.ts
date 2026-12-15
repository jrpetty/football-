// HUNGER: items read off the player's own screen (stash, bag, picked-up notice) and what to do with each one.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { builtInProfile } from '../src/profiles/index.ts'
import { EMPTY_STASH, type StashBook } from '../src/core/hunger/quests.ts'
import { parseItemList, stashFromSeen, verdictLine, verdicts } from '../src/core/hunger/inventory.ts'

const book = (over: Partial<StashBook>): StashBook => ({ ...EMPTY_STASH, ...over })

test('an item list from the screen: counts in every form, stacks added up, unknown names kept apart', () => {
  const r = parseItemList('Flour x4; Flour ×2\nGrey Ham (3), 2x Bezoar, 5 Crude Ampoule; Mystery Blob; Brown Betty')
  const got = Object.fromEntries(r.items.map((i) => [i.item, i.count]))
  assert.equal(got['Flour'], 6)
  assert.equal(got['Grey Ham'], 3)
  assert.equal(got['Bezoar'], 2)
  assert.equal(got['Crude Ampoule'], 5)
  assert.equal(got['Brown Betty'], 1)
  assert.deepEqual(r.unknown, ['Mystery Blob'])
  assert.deepEqual(parseItemList('  ;  ;'), { items: [], unknown: [] })
})

test('the stash as read sets the counts seen and leaves other items as they were', () => {
  const b = stashFromSeen(book({ stash: { Bezoar: 2 } }), parseItemList('Flour x4').items)
  assert.equal(b.stash['Flour'], 4)
  assert.equal(b.stash['Bezoar'], 2)
  const again = stashFromSeen(b, parseItemList('Flour x1').items)
  assert.equal(again.stash['Flour'], 1, 'a fresh read replaces the count rather than adding to it')
})

test('every item gets a verdict: need next, save or you don\'t need, sorted in that order', () => {
  const b = stashFromSeen(EMPTY_STASH, parseItemList('Flour x4; Bezoar x2; Brown Betty x1; Grey Ham x2; Crude Ampoule x3').items)
  const v = verdicts(b)
  assert.ok(v.length >= 4)
  const order = v.map((x) => ({ next: 0, save: 1, spare: 2 })[x.verdict])
  assert.deepEqual(order, [...order].sort((a, c) => a - c))
  for (const x of v) {
    assert.ok(x.keep + x.spare <= x.have || x.verdict !== 'spare', x.item)
    assert.ok(x.why.length > 0, x.item)
    assert.ok(!BANNED_CLAIMS.test(x.why), x.why)
  }
  const ampoule = v.find((x) => x.item === 'Crude Ampoule')
  assert.equal(ampoule?.verdict, 'spare')
  assert.equal(ampoule?.spare, 3)
  const line = verdictLine(b)
  assert.match(line, /You don't need: .*Crude Ampoule/)
  assert.ok(!BANNED_CLAIMS.test(line), line)
  assert.match(verdictLine(EMPTY_STASH), /Nothing in your stash yet/)
  assert.equal(verdictLine(b, ['Crude Ampoule']).includes('Flour'), false, 'only the items asked about')
})

test('the HUNGER pack reads the item screens and the picked-up notice, sent on for an exact reading', () => {
  const p = builtInProfile('hunger')
  assert.ok(p)
  const field = (k: string) => ((p.vision?.state ?? []) as readonly { key: string; type: string; options?: readonly string[] }[]).find((f) => f.key === k)
  assert.deepEqual(field('inventoryView')?.options, ['stash', 'backpack', 'trader', 'none'])
  for (const k of ['inventoryItems', 'inventoryItems2', 'pickedUp']) {
    assert.equal(field(k)?.type, 'string', k)
    assert.ok(p.vision?.detail?.keys?.includes(k), k)
  }
})
