// HUNGER Quests tab: grouping by giver, filters, search, the summary and item search for the stash editor.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { EMPTY_STASH, GIVERS, QUEST_LIST, addToHaul, markActive, markDone, questById, questItems, setCount } from '../src/core/hunger/quests.ts'
import { filterCounts, itemFacts, itemNeeds, itemSearch, missingRequires, questGroups, questMatches, questSummary, typeWords } from '../src/core/hunger/questView.ts'

test('quests are grouped by giver in the givers order, every quest once', () => {
  const groups = questGroups(EMPTY_STASH, 'all')
  assert.deepEqual(groups.map((g) => g.giver.name), GIVERS.map((g) => g.name))
  const ids = groups.flatMap((g) => g.rows.map((r) => r.quest.id))
  assert.equal(ids.length, QUEST_LIST.length)
  assert.equal(new Set(ids).size, QUEST_LIST.length)
})

test('filters: a quest you are on comes first under its giver and shows under On it; done ones under Done', () => {
  const first = QUEST_LIST.find((q) => q.id === 'a-warm-welcome')!
  const on = markActive(EMPTY_STASH, first.id)
  const g = questGroups(on, 'all').find((x) => x.giver.name === first.giver)!
  assert.equal(g.rows[0].quest.id, first.id)
  assert.equal(g.rows[0].state, 'active')
  assert.deepEqual(questGroups(on, 'active').flatMap((x) => x.rows.map((r) => r.quest.id)), [first.id])
  const done = markDone(on, first.id)
  assert.deepEqual(questGroups(done, 'done').flatMap((x) => x.rows.map((r) => r.quest.id)), [first.id])
  assert.equal(questGroups(done, 'active').length, 0)
  const c = filterCounts(done)
  assert.equal(c.done, 1)
  assert.equal(c.all, QUEST_LIST.length)
  assert.ok(c.open > 0, 'finishing the first quest opens others')
})

test('one giver at a time, and search over names, givers, items and places', () => {
  const louis = questGroups(EMPTY_STASH, 'all', '', 'Louis')
  assert.deepEqual(louis.map((g) => g.giver.name), ['Louis'])
  const watch = questGroups(EMPTY_STASH, 'all', 'watchtowers').flatMap((g) => g.rows.map((r) => r.quest.name))
  assert.ok(watch.includes('Along The Watchtowers'), watch.join(', '))
  const flour = QUEST_LIST.filter((q) => questMatches(q, 'flour'))
  assert.ok(flour.length && flour.every((q) => questItems(q).some(([i]) => /flour/i.test(i)) || /flour/i.test(q.steps.map((s) => s.text).join(' '))))
  assert.ok(QUEST_LIST.some((q) => questMatches(q, 'sombre forest')), 'a map name finds quests on it')
  assert.ok(questMatches(QUEST_LIST[0], ''), 'no search shows everything')
  assert.equal(questGroups(EMPTY_STASH, 'all', 'zzqx nothing').length, 0)
})

test('the summary counts quests on, items short and the haul', () => {
  const dough = QUEST_LIST.find((q) => questItems(q).some(([i]) => i === 'Flour'))!
  let b = markActive(EMPTY_STASH, dough.id)
  const need = questItems(dough).find(([i]) => i === 'Flour')![1]
  let s = questSummary(b)
  assert.equal(s.active, 1)
  assert.ok(s.forActive)
  assert.ok(s.shortTop.some((t) => t.endsWith('Flour')))
  b = setCount(b, 'Flour', need)
  s = questSummary(b)
  assert.ok(!s.shortTop.some((t) => t.endsWith('Flour')), 'enough flour in the stash')
  b = addToHaul(b, 'Rye', 4)
  assert.equal(questSummary(b).haul, 4)
  assert.equal(questSummary(EMPTY_STASH).forActive, false)
})

test('a quest’s items count the stash and the haul; locked quests name what they wait for', () => {
  const dough = QUEST_LIST.find((q) => questItems(q).some(([i]) => i === 'Flour'))!
  const need = questItems(dough).find(([i]) => i === 'Flour')![1]
  const b = addToHaul(setCount(EMPTY_STASH, 'Flour', need - 1), 'Flour', 1)
  const row = itemNeeds(dough, b).find((n) => n.item === 'Flour')!
  assert.deepEqual([row.stash, row.haul, row.enough], [need - 1, 1, true])
  const locked = QUEST_LIST.find((q) => q.requires.length && questById(q.requires[0]))!
  assert.deepEqual(missingRequires(locked, EMPTY_STASH).map((q) => q.id), locked.requires.filter((r) => questById(r)))
  assert.deepEqual(missingRequires(locked, markDone(EMPTY_STASH, locked.requires[0])).length, locked.requires.length - 1)
  assert.match(typeWords(QUEST_LIST.find((q) => q.type === 'daily')!), /^Daily \(repeatable\)$/)
  assert.match(typeWords(QUEST_LIST.find((q) => q.type === 'story' && q.order)!), /^Story \d+$/)
})

test('item search for the stash editor: start-of-name matches first, every word present', () => {
  const hits = itemSearch('bronze key')
  assert.equal(hits[0], 'Bronze Key')
  assert.ok(itemSearch('flo').includes('Flour'))
  assert.ok(itemSearch('flo').indexOf('Flour') <= 2)
  assert.deepEqual(itemSearch(''), [])
  assert.ok(itemSearch('key', 5).length <= 5)
  assert.deepEqual(itemSearch('ab', 8, ['Abc Def', 'Xab', 'Def Abz']), ['Abc Def', 'Def Abz'])
  const facts = itemFacts('Bronze Key')
  assert.ok(facts.look === null || facts.look.length > 3)
  assert.deepEqual(itemFacts('Not An Item At All'), { look: null, worth: null })
})
