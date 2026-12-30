// HUNGER raid records (guns, what killed you, path, worth), the recap tip, the CSV, and the craft & trade plan.
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { isExpedition, type Expedition } from '../src/core/hunger/expeditions.ts'
import { deathsToFill, gunNames, gunStats, killerChoices, killerStats, killsSaid, killStats, raidTip, recordsCsv, recordsReply } from '../src/core/hunger/raidStats.ts'
import { craftAnswer, craftPlan, recipeFor, recipes, sellToCover } from '../src/core/hunger/crafting.ts'
import { EMPTY_STASH } from '../src/core/hunger/quests.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'

let n = 0
const ex = (o: Partial<Expedition>): Expedition => ({ id: `ex-test${(n++).toString(36).padStart(4, '0')}`, map: 'sombre-forest', endedAt: 1_700_000_000_000 + n * 3_600_000, outcome: 'died', haul: {}, ...o })

test('the new record fields are checked when loaded', () => {
  assert.ok(isExpedition(ex({ kit: ['Musket'], gunsUsed: ['Musket'], killedBy: 'Players', path: [{ x: 0.1, y: 0.2 }, { x: 0.3, y: 0.4 }], worth: 120 })))
  assert.ok(!isExpedition(ex({ worth: 1.5 })))
  assert.ok(!isExpedition(ex({ kit: Array.from({ length: 9 }, (_, i) => `Gun ${i}`) })))
  assert.ok(!isExpedition(ex({ killedBy: 'x'.repeat(61) })))
  assert.ok(!isExpedition(ex({ path: [{ x: 2, y: 0 }] as never })))
})

test('gun and killer choices exist, players first and a way to say not known', () => {
  assert.ok(gunNames().length >= 5)
  const k = killerChoices()
  assert.equal(k[0], 'Players')
  assert.ok(k.includes("Don't know"))
})

test('guns, killers and deaths to fill in, from the records', () => {
  const list = [
    ex({ outcome: 'extracted', kit: ['Musket'], haul: { Flour: 2 } }),
    ex({ outcome: 'extracted', kit: ['Musket'], gunsUsed: ['Musket'], haul: { Flour: 4 } }),
    ex({ outcome: 'died', kit: ['Pistol'], killedBy: 'Players', at: { x: 0.5, y: 0.5 } }),
    ex({ outcome: 'died', kit: ['Musket'] }),
  ]
  const g = gunStats(list)
  assert.equal(g[0].gun, 'Musket')
  assert.equal(g[0].raids, 3)
  assert.equal(g[0].out, 2)
  assert.equal(g[0].itemsOut, 3)
  assert.equal(g[0].used, 1)
  assert.deepEqual(killerStats(list), [{ killer: 'Players', n: 1 }])
  assert.deepEqual(deathsToFill(list).map((e) => e.id), [list[3].id])
  assert.match(recordsReply('what kills me most?', list) ?? '', /^What has killed you: Players 1/)
  assert.match(recordsReply('which gun do I do best with', list) ?? '', /^Musket: out 67% of 3/)
  assert.equal(recordsReply('where is the mill', list), null)
})

test('a tip after a raid: the place you keep dying, said plainly', () => {
  const list = [ex({ place: 'Pale Quarry' }), ex({ place: 'Pale Quarry' })]
  const tip = raidTip(list, list[1])
  assert.match(tip ?? '', /^That is 2 deaths near Pale Quarry\./)
  assert.doesNotMatch(tip ?? '', BANNED_CLAIMS)
  assert.equal(raidTip([ex({ outcome: 'extracted' })], ex({ outcome: 'extracted' })), null)
})

test('every tip keeps to plain words', () => {
  const list = [
    ...Array.from({ length: 3 }, () => ex({ killedBy: 'Players' })),
    ...Array.from({ length: 4 }, () => ex({ outcome: 'extracted', kit: ['Musket'] })),
    ...Array.from({ length: 4 }, () => ex({ kit: ['Pistol'], worth: 10 })),
    ex({ worth: 500, startedAt: 1, endedAt: 2 * 60_000 }),
  ]
  for (const e of list) {
    const t = raidTip(list, e)
    if (t) assert.doesNotMatch(t, BANNED_CLAIMS, t)
  }
})

test('the CSV: a header, a row a raid, and a leading = kept as text', () => {
  const csv = recordsCsv([ex({ note: '=SUM(A1)', kit: ['Musket', 'Pistol'], haul: { 'Grey Ham': 2 }, worth: 52 })])
  const [head, row] = csv.split('\r\n')
  assert.match(head, /^ended,map,result,/)
  assert.match(row, /,'=SUM\(A1\)$/)
  assert.match(row, /,Musket; Pistol,/)
  assert.match(row, /,2 Grey Ham,/)
})

test('craft & trade: what you can make, one short, and spare to sell', () => {
  assert.ok(recipes().length >= 100)
  const pie = recipeFor('apple pie')
  assert.ok(pie)
  const have = Object.fromEntries(pie!.inputs.map((i) => [i.item, i.n]))
  const plan = craftPlan({ ...EMPTY_STASH, stash: have })
  assert.ok(plan.now.some((c) => c.recipe.output === pie!.output))
  // Take one of an ingredient away: one short.
  const first = pie!.inputs[0]
  const shortBook = { ...EMPTY_STASH, stash: { ...have, [first.item]: first.n - 1 } }
  const p2 = craftPlan(shortBook, { limit: 500 })
  if (pie!.inputs.length > 1 || first.n > 1) assert.ok(p2.short.some((s) => s.recipe.output === pie!.output && s.missing.item === first.item))
  // Spare never includes what a recipe in the plan uses.
  const used = new Set([...p2.now, ...p2.short].flatMap((x) => x.recipe.inputs.map((i) => i.item)))
  assert.ok(p2.sell.every((s) => !used.has(s.item)))
  assert.deepEqual(sellToCover(p2, 0), [])
  assert.match(craftAnswer(EMPTY_STASH), /stash is empty/)
  assert.doesNotMatch(craftAnswer({ ...EMPTY_STASH, stash: have }), BANNED_CLAIMS)
})

test('kills by who got them: kept, counted, said and answered', () => {
  assert.ok(isExpedition(ex({ kills: { You: 2, Jon: 3 } })))
  assert.ok(!isExpedition(ex({ kills: { You: 1.5 } })))
  assert.ok(!isExpedition(ex({ kills: { You: 100 } })))
  assert.ok(!isExpedition(ex({ kills: { a: 1, b: 1, c: 1, d: 1, e: 1 } })))
  const list = [ex({ kills: { You: 2, Jon: 3 } }), ex({ kills: { You: 0, Jon: 1, Jimmy: 4 } })]
  assert.deepEqual(killStats(list).map((k) => [k.who, k.kills, k.raids, k.best]), [['Jimmy', 4, 1, 4], ['Jon', 4, 2, 3], ['You', 2, 2, 2]])
  const squad = ['Jon', 'Jimmy']
  assert.deepEqual(killsSaid('Jon got 3 kills', squad), { who: 'Jon', n: 3 })
  assert.deepEqual(killsSaid('jimmy had two kills', squad), { who: 'Jimmy', n: 2 })
  assert.deepEqual(killsSaid('I got 1 kill', squad), { who: 'You', n: 1 })
  assert.deepEqual(killsSaid('I had no kills', squad), { who: 'You', n: 0 })
  assert.equal(killsSaid('Bob got 3 kills', squad), null)
  assert.equal(killsSaid('how many kills does Jon have', squad), null)
  assert.match(recordsReply('how many kills has Jon got', list) ?? '', /^Player kills: Jon 4 in 2 raids \(best 3\)/)
  assert.match(recordsCsv(list).split('\r\n')[1], /,You 2; Jon 3,/)
})
