// HUNGER: map briefing, death review, money, the week, quests over raids, kills said out loud, and challenge mode.
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { isExpedition, type Expedition } from '../src/core/hunger/expeditions.ts'
import { briefingText, deathReview, mapBriefing, moneyLine, moneyStats, weekSummary } from '../src/core/hunger/raidReview.ts'
import { killsSaid } from '../src/core/hunger/raidStats.ts'
import { arsenal, challengeStats, challengeText, CHALLENGE_IDS, rollChallenge, yourArms } from '../src/core/hunger/challenge.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { FOREST } from './hungerAtlas.ts'

let n = 0
const T0 = 1_700_000_000_000
const ex = (o: Partial<Expedition>): Expedition => ({ id: `ex-rv${(n++).toString(36).padStart(4, '0')}`, map: 'sombre-forest', endedAt: T0 + n * 3_600_000, outcome: 'died', haul: {}, ...o })
const asIs = (_e: Expedition, p: NonNullable<Expedition['at']>) => ({ x: p.x, y: p.y })

test('the briefing names the bosses with a tip and where you die and get out', () => {
  const list = [
    ex({ outcome: 'died', at: { x: 0.3, y: 0.65, space: 'atlas' }, place: 'Pale Quarry', killedBy: 'Players' }),
    ex({ outcome: 'died', at: { x: 0.31, y: 0.66, space: 'atlas' }, place: 'Pale Quarry', killedBy: 'Players' }),
    ex({ outcome: 'extracted', at: { x: 0.72, y: 0.62, space: 'atlas' }, place: 'Black Wood Mill' }),
  ]
  const b = mapBriefing('sombre-forest', FOREST, list)
  assert.ok(b.bosses.length >= 1)
  assert.equal(b.raids, 3)
  assert.equal(b.out, 1)
  assert.equal(b.killers[0]?.killer, 'Players')
  const t = briefingText(b)
  assert.ok(t.length > 10)
  assert.ok(!BANNED_CLAIMS.test(t), t)
})

test('the death review finds deaths bunched near one place, all to players', () => {
  const list = [0, 1, 2].map((i) => ex({ outcome: 'died', at: { x: 0.3 + i * 0.005, y: 0.65, space: 'atlas' }, killedBy: 'Players' }))
  list.push(ex({ outcome: 'died', at: { x: 0.8, y: 0.2, space: 'atlas' }, killedBy: 'Dreg' }))
  const r = deathReview('sombre-forest', FOREST, list, asIs)
  assert.ok(r)
  assert.equal(r!.bunched, 3)
  assert.equal(r!.place, 'Pale Quarry')
  assert.match(r!.text, /3 of your last 4 deaths/)
  assert.match(r!.text, /all to players/i)
  assert.ok(!BANNED_CLAIMS.test(r!.text))
  // One death is not a pattern.
  assert.equal(deathReview('sombre-forest', FOREST, [list[0]!], asIs), null)
})

test('money: brought out, lost, per hour and the stash over time', () => {
  const list = [
    ex({ outcome: 'extracted', worth: 600, startedAt: T0, endedAt: T0 + 30 * 60_000, stashWorth: 1000 }),
    ex({ outcome: 'died', worth: 200, stashWorth: 900 }),
    ex({ outcome: 'extracted', worth: 300, stashWorth: 1300 }),
  ]
  const m = moneyStats(list)
  assert.equal(m.earned, 900)
  assert.equal(m.lost, 200)
  assert.equal(m.stash.length, 3)
  assert.ok(m.perHour !== null && m.perHour > 0)
  assert.ok(!BANNED_CLAIMS.test(moneyLine(m)))
})

test('the week against the week before', () => {
  const now = T0 + 30 * 24 * 3600_000
  const day = 24 * 3600_000
  const list = [
    ex({ endedAt: now - 1 * day, outcome: 'extracted', worth: 500, kills: { You: 2, Jon: 1 }, kit: ['Brown Betty'] }),
    ex({ endedAt: now - 2 * day, outcome: 'extracted', worth: 100, kills: { You: 0 } }),
    ex({ endedAt: now - 9 * day, outcome: 'died' }),
    ex({ endedAt: now - 10 * day, outcome: 'died' }),
  ]
  const w = weekSummary(list, now)
  assert.equal(w.week.raids, 2)
  assert.equal(w.before.raids, 2)
  assert.equal(w.week.out, 2)
  assert.ok(w.week.kills.find((k) => k.who === 'You'))
  assert.ok(!BANNED_CLAIMS.test(w.text), w.text)
})

test('kills said out loud: you, a squadmate, a number; pickups are not kills', () => {
  assert.deepEqual(killsSaid('got a kill', ['Jon']), { who: 'You', n: 1 })
  assert.equal(killsSaid('Jon got a kill', ['Jon'])?.who, 'Jon')
  assert.equal(killsSaid('got 2 kills', [])?.n, 2)
  assert.equal(killsSaid('got 2 flour', []), null)
})

test('the arsenal knows guns, melee and grenades; the Pricker is the cheapest blade', () => {
  const a = arsenal()
  for (const k of ['rifle', 'pistol', 'melee'] as const) assert.ok(a.some((x) => x.kind === k), k)
  // Grenades are listed as maybe not obtainable yet: left out of a roll from nothing, but yours when you have one.
  assert.equal(yourArms(['Ceramic Grenade'])[0]?.kind, 'thrown')
  assert.ok(a.find((x) => x.name === 'Pricker')?.kind === 'melee')
  assert.deepEqual(
    yourArms(['pricker', 'Flour', 'Snub']).map((x) => x.name),
    ['Pricker', 'Snub'],
  )
})

test('a challenge uses only what you own, gives each of you a kit, and is the same for the same seed', () => {
  const have = ['Pricker', 'Dagger', 'Brown Betty', 'Snub', 'Club', 'Ceramic Grenade']
  const own = new Set(have)
  for (let seed = 1; seed < 200; seed++) {
    for (const mode of ['fun', 'hard', 'any'] as const) {
      const c = rollChallenge({ have, people: ['You', 'Jon'], map: 'sombre-forest', atlas: FOREST, seed, mode })
      assert.ok(CHALLENGE_IDS.includes(c.id))
      if (mode === 'fun') assert.equal(c.hard, false)
      if (mode === 'hard') assert.equal(c.hard, true)
      assert.ok(c.fromStash)
      for (const k of c.kit) for (const t of k.take) assert.ok(own.has(t), `${c.id}: ${t} is not owned`)
      assert.ok(c.kit.length === 0 || c.kit.length === 2)
      const text = challengeText(c)
      assert.ok(!BANNED_CLAIMS.test(text), text)
      for (const s of c.stops) assert.ok(s.x >= 0 && s.x <= 1 && s.y >= 0 && s.y <= 1)
    }
  }
  const a = rollChallenge({ have, people: ['You'], map: 'sombre-forest', atlas: FOREST, seed: 42, mode: 'any' })
  const b = rollChallenge({ have, people: ['You'], map: 'sombre-forest', atlas: FOREST, seed: 42, mode: 'any' })
  assert.deepEqual(a, b)
  // A re-roll leaves out the last one.
  for (let seed = 1; seed < 50; seed++) assert.notEqual(rollChallenge({ have, people: ['You'], map: 'x', atlas: null, seed, mode: 'fun', not: 'roulette' }).id, 'roulette')
})

test('a challenge rolls something of each kind across many seeds, including go-here-go-there on a map', () => {
  const have = ['Pricker', 'Dagger', 'Brown Betty', 'Snub', 'Club', 'Ceramic Grenade', 'War Axe']
  const seen = new Set<string>()
  for (let seed = 1; seed < 600; seed++) seen.add(rollChallenge({ have, people: ['You'], map: 'sombre-forest', atlas: FOREST, seed, mode: 'any' }).id)
  for (const id of ['roulette', 'knife-party', 'tour', 'no-shooting', 'worst-blade', 'dry-feet']) assert.ok(seen.has(id), id)
  const tour = Array.from({ length: 400 }, (_, s) => rollChallenge({ have, people: ['You'], map: 'sombre-forest', atlas: FOREST, seed: s, mode: 'fun' })).find((c) => c.id === 'tour')!
  assert.equal(tour.stops.length, 3)
  assert.equal(new Set(tour.stops.map((s) => s.label)).size, 3)
  assert.ok(tour.out)
})

test('with nothing owned, a challenge rolls from every weapon and says so', () => {
  const c = rollChallenge({ have: [], people: ['You'], map: 'x', atlas: null, seed: 7, mode: 'fun' })
  assert.equal(c.fromStash, false)
  assert.match(challengeText(c), /every weapon in the game/)
})

test('challenges on the record: checked when loaded, and counted', () => {
  assert.ok(isExpedition(ex({ challenge: { title: 'Knife party', done: true } })))
  assert.ok(isExpedition(ex({ challenge: { title: 'Knife party' } })))
  assert.ok(!isExpedition(ex({ challenge: { title: '', done: true } })))
  assert.ok(!isExpedition(ex({ challenge: { title: 'x', done: 'yes' } as never })))
  const s = challengeStats([ex({ challenge: { title: 'Knife party', done: true } }), ex({ challenge: { title: 'Knife party', done: false } }), ex({})])
  assert.equal(s.tried, 2)
  assert.equal(s.beaten, 1)
  assert.equal(s.byTitle[0]?.title, 'Knife party')
})
