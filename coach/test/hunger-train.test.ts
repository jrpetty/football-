import assert from 'node:assert/strict'
import { test } from 'node:test'
import { arsenal, challengeCode, CHALLENGE_IDS, goalCheck, readChallengeCode, readResults, rankResults, resultLine, rollChallenge, tallySaid, weeklyChallenge, GAME_MODE_LIST } from '../src/core/hunger/challenge.ts'
import { isExpeditionBook, type Expedition } from '../src/core/hunger/expeditionBook.ts'
import { addScenes, EMPTY_SCENES, isSceneBook, matchScene, sceneCoverage, sceneIndex, SceneLearner, sceneLike, scenePrintOf, SceneTracker, printOf, printText, PRINT_LEN, type SceneBook } from '../src/core/hunger/scenePrint.ts'
import { sessionCard, sessionCardText, sessionRaids } from '../src/core/hunger/shareCard.ts'
import { addNote, EMPTY_TRAIN, isTrainBook, mergeNotes, noteRisk, notesCode, notesSummary, notesText, readNotesCode } from '../src/core/hunger/trainBook.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { BAND_WORDS, bandOfMetres, refsNote, countSound, DEFAULT_TUNING, dropRef, framesText, isTemplate, isTuning, MAX_REFS, metresSaid, myShot, NO_SOUNDS, notAShot, shotWas, SoundEngine, soundLine, soundSaid, trimSteps, wasNear, type SoundEvent } from '../src/core/sound/detector.ts'
import { TRAIN_START, TrainHub, type TrainState } from '../src/ui/train.ts'
import { addClip, clipQuestion, clipSamples, clipText, distanceQuestion, EMPTY_SOUNDS, isSoundBook, MAX_CLIPS, removeClip } from '../src/core/sound/soundBook.ts'

function rng(seed: number) {
  let a = seed >>> 0
  return () => {
    a = (a + 0x6d2b79f5) | 0
    let t = Math.imul(a ^ (a >>> 15), 1 | a)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

// --- Challenge codes ---------------------------------------------------------------------------

test('challenge codes: the same code gives the same challenge on the same map; a mangled code is refused', () => {
  const c = rollChallenge({ have: [], people: ['You', 'Jon'], map: 'sombre-forest', atlas: null, seed: 4242, mode: 'game', pick: 'shot-chaser' })
  const code = challengeCode(c, 'sombre-forest')
  assert.match(code, /^HG-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]$/)
  const back = readChallengeCode(` ${code.toLowerCase()} `)
  assert.deepEqual(back && { id: back.id, seed: back.seed, map: back.map, game: back.game }, { id: 'shot-chaser', seed: 4242, map: 'sombre-forest', game: true })
  const again = rollChallenge({ have: [], people: ['You'], map: back!.map!, atlas: null, seed: back!.seed, mode: 'game', pick: back!.id })
  assert.equal(again.title, c.title)
  assert.deepEqual(again.rules, c.rules)
  const bad = code.slice(0, -1) + (code.endsWith('A') ? 'B' : 'A')
  assert.equal(readChallengeCode(bad), null)
  assert.equal(readChallengeCode('hello there'), null)
  // In a sentence, as said to the coach.
  assert.equal(readChallengeCode(`use code ${code} please`)?.id, 'shot-chaser')
})

test('challenge codes stay the same when challenges are added: the first codes still read as they did, new ones go at the end', () => {
  // Codes made before the gun-only kits and infected hunts were added (seed 777, Sarlat Farm).
  const old: Record<string, string> = { roulette: 'HG-AEAA-CAAA-ANES-6', treasure: 'HG-AEES-CAAA-ANEV-4', 'shot-chaser': 'HG-AEKA-CAAA-ANE7-S' }
  for (const [id, code] of Object.entries(old)) {
    assert.deepEqual(readChallengeCode(code), { id, game: id === 'shot-chaser', seed: 777, map: 'sarlat-farm' })
    const c = rollChallenge({ have: [], people: ['You'], map: 'sarlat-farm', atlas: null, seed: 777, mode: id === 'shot-chaser' ? 'game' : 'any', pick: id })
    assert.equal(challengeCode(c, 'sarlat-farm'), code)
  }
  for (const id of ['one-gun', 'pistols-only', 'long-guns', 'budget-gun', 'exterminator', 'no-survivors']) {
    assert.ok(CHALLENGE_IDS.includes(id), id)
    const game = GAME_MODE_LIST.some((g) => g.id === id)
    const c = rollChallenge({ have: [], people: ['You'], map: 'sarlat-farm', atlas: null, seed: 5, mode: game ? 'game' : 'any', pick: id })
    assert.equal(c.id, id)
    assert.equal(readChallengeCode(challengeCode(c, null))?.id, id)
  }
})

test('gun-only challenges: only guns you own, one each, no melee or grenades; with no gun owned they roll from every gun and say so', () => {
  const have = ['Pricker', 'Dagger', 'Brown Betty', 'Snub', 'Club', 'Ceramic Grenade']
  const kinds = new Map(arsenal().map((a) => [a.name, a.kind]))
  const ids = new Set<string>()
  for (let seed = 1; seed < 120; seed++) {
    const c = rollChallenge({ have, people: ['You', 'Jon'], map: 'x', atlas: null, seed, mode: 'guns' })
    ids.add(c.id)
    assert.ok(c.fromStash)
    assert.equal(c.kit.length, 2)
    for (const k of c.kit) {
      assert.equal(k.take.length, 1)
      assert.ok(have.includes(k.take[0]!), k.take[0])
      assert.ok(['rifle', 'pistol', 'gun'].includes(kinds.get(k.take[0]!)!), k.take[0])
    }
    assert.ok(c.rules.some((r) => /no melee|no blades|only/i.test(r)))
    if (c.id === 'pistols-only') for (const k of c.kit) assert.equal(kinds.get(k.take[0]!), 'pistol')
    if (c.id === 'long-guns') for (const k of c.kit) assert.equal(kinds.get(k.take[0]!), 'rifle')
    if (c.id === 'budget-gun') assert.equal(c.kit[0]!.take[0], c.kit[1]!.take[0])
  }
  assert.deepEqual([...ids].sort(), ['budget-gun', 'long-guns', 'one-gun', 'pistols-only'])
  // One picked by name ("pistols only") is that one; one that cannot be rolled (no rifle owned) gives another gun-only kit.
  assert.equal(rollChallenge({ have, people: ['You'], map: 'x', atlas: null, seed: 8, mode: 'guns', pick: 'pistols-only' }).id, 'pistols-only')
  const noRifle = rollChallenge({ have: ['Snub', 'Pricker'], people: ['You'], map: 'x', atlas: null, seed: 8, mode: 'guns', pick: 'long-guns' })
  assert.equal(noRifle.id, 'long-guns')
  assert.equal(noRifle.fromStash, false)
  assert.equal(kinds.get(noRifle.kit[0]!.take[0]!), 'rifle')
  // A re-roll gives a different one.
  for (let seed = 1; seed < 40; seed++) assert.notEqual(rollChallenge({ have, people: ['You'], map: 'x', atlas: null, seed, mode: 'guns', not: 'one-gun' }).id, 'one-gun')
  // Blades only in the stash: rolled from every gun in the game, and marked as not from the stash.
  const none = rollChallenge({ have: ['Pricker', 'Club'], people: ['You'], map: 'x', atlas: null, seed: 3, mode: 'guns' })
  assert.equal(none.fromStash, false)
  assert.ok(['rifle', 'pistol', 'gun'].includes(kinds.get(none.kit[0]!.take[0]!)!))
})

test('infected hunts: a tally by voice with numbers, questions left alone, beaten at the target and scored past it', () => {
  const ex = rollChallenge({ have: [], people: ['You'], map: 'x', atlas: null, seed: 11, mode: 'game', pick: 'exterminator' })
  assert.equal(ex.id, 'exterminator')
  const g = ex.goal!
  assert.ok(g.kind === 'count' && [10, 15, 20].includes(g.n))
  assert.equal(tallySaid('zombie', g), 1)
  assert.equal(tallySaid('Three zombies!', g), 3)
  assert.equal(tallySaid('killed 12 infected', g), 12)
  assert.equal(tallySaid('seven zombies down', g), 7)
  // Sentences that only mention them are not tallies, and a number elsewhere in the sentence is not the count.
  for (const q of ["killed one zombie at 12 o'clock", 'there are three zombies by the church', 'I think I am infected', 'no zombies here', 'avoid the zombies', 'a zombie and two players', 'mark infected here', 'there are 12 infected at the mill']) assert.equal(tallySaid(q, g), null, q)
  assert.equal(tallySaid('another one', g), 1)
  assert.equal(tallySaid('got two more zombies', g), 2)
  assert.equal(tallySaid('we just killed 4 zombies', g), 4)
  const chase = rollChallenge({ have: [], people: ['You'], map: 'x', atlas: null, seed: 2, mode: 'game', pick: 'shot-chaser' }).goal
  assert.equal(tallySaid('got there in 5 minutes', chase), null)
  assert.equal(tallySaid('got there', chase), 1)
  assert.equal(tallySaid('chased two', chase), 2)
  assert.equal(tallySaid('how many zombies are at the mill?', g), null)
  assert.equal(tallySaid('where are the infected', g), null)
  assert.equal(tallySaid('nice weather', g), null)
  const n = g.kind === 'count' ? g.n : 0
  const at = (count: number, out: boolean | null) => ({ count, out, kills: 0, haul: {}, worth: 0, quests: 0, minIn: 20, minLeft: 5 })
  assert.equal(goalCheck(g, at(n - 1, true)).done, false)
  assert.equal(goalCheck(g, at(3, null)).line, `Infected killed: 3 of ${n}.`)
  // Dying does not undo the kills.
  assert.equal(goalCheck(g, at(n + 4, false)).done, true)
  // Every zombie in sight: the count only stands if you get out.
  const all = rollChallenge({ have: [], people: ['You'], map: 'x', atlas: null, seed: 11, mode: 'game', pick: 'no-survivors' })
  assert.equal(all.title, 'Every zombie in sight')
  assert.equal(all.hard, true)
  assert.equal(goalCheck(all.goal!, at(30, false)).done, false)
  assert.equal(goalCheck(all.goal!, at(12, true)).done, true)
})

test('a code gives the challenge its sender saw: same rules, numbers, stops and goal, whatever each of you owns or how many you are', () => {
  const rich = ['Pricker', 'Dagger', 'Brown Betty', 'Snub', 'Club', 'Ceramic Grenade']
  const poor = ['Club']
  let checked = 0
  for (let seed = 1; seed <= 300; seed++) {
    for (const mode of ['fun', 'hard', 'any', 'game', 'guns'] as const) {
      const sent = rollChallenge({ have: rich, people: ['You'], map: 'sarlat-farm', atlas: null, seed, mode })
      const code = readChallengeCode(challengeCode(sent, 'sarlat-farm'))!
      // The receiver: another stash, a bigger party, and only the code.
      const got = rollChallenge({ have: poor, people: ['You', 'Jon', 'Sam'], map: code.map!, atlas: null, seed: code.seed, mode: code.game ? 'game' : 'any', pick: code.id })
      assert.equal(got.id, sent.id, `${mode} ${seed}`)
      assert.deepEqual(got.goal, sent.goal, `${mode} ${seed} goal`)
      assert.deepEqual(got.stops, sent.stops)
      assert.equal(challengeCode(got, code.map), challengeCode(sent, 'sarlat-farm'))
      // Rules that do not name a weapon or a person are word for word the same (the kit is each player's own).
      const plain = (c: typeof sent) => c.rules.filter((r) => /^Twist: /.test(r) || c.game)
      assert.deepEqual(plain(got), plain(sent), `${mode} ${seed} rules`)
      if (sent.game) assert.equal(got.blurb, sent.blurb)
      checked++
    }
  }
  assert.equal(checked, 1500)
  // Squad modes name the same person on each PC when you have typed each other's names.
  for (let seed = 1; seed <= 40; seed++) {
    const a = rollChallenge({ have: [], people: ['You', 'Bob'], me: 'Alice', map: 'x', atlas: null, seed, mode: 'game', pick: 'vip' })
    const b = rollChallenge({ have: [], people: ['You', 'Alice'], me: 'Bob', map: 'x', atlas: null, seed, mode: 'game', pick: 'vip' })
    const who = (blurb: string, self: string) => (/^You are/.test(blurb) ? self : blurb.split(' ')[0])
    assert.equal(who(a.blurb, 'Alice'), who(b.blurb, 'Bob'), `seed ${seed}`)
  }
})

test('weekly challenge: the same all week, a solo game mode on a real map, and it changes over the weeks', () => {
  const mon = Date.UTC(2026, 11, 14, 9)
  const a = weeklyChallenge(mon)
  const b = weeklyChallenge(mon + 5 * 86_400_000)
  assert.deepEqual(a, b)
  const mode = GAME_MODE_LIST.find((g) => g.id === a.id)
  assert.ok(mode && !mode.squad)
  assert.ok(a.map)
  const ids = new Set(Array.from({ length: 12 }, (_, i) => weeklyChallenge(mon + i * 7 * 86_400_000).id))
  assert.ok(ids.size >= 4)
})

test('result lines: written, read back and ranked; other text is left out', () => {
  const l1 = resultLine('HG-AAAA-BBBB-CCCC-D', 'Shot chaser', { done: true, score: 4, out: true, kills: 2, worth: 550 }, 'Jon')
  const l2 = resultLine('HG-AAAA-BBBB-CCCC-D', 'Shot chaser', { done: false, score: 1, out: false, kills: 0, worth: 0 }, 'Me')
  const l3 = resultLine('HG-AAAA-BBBB-CCCC-D', 'Shot chaser', { done: true, score: 6, out: true, kills: 1, worth: 100 }, 'Sam')
  const rows = readResults(`gg lads\n${l2}\n${l1}\nlol\n${l3}`)
  assert.equal(rows.length, 3)
  assert.deepEqual(rankResults(rows).map((r) => r.who), ['Sam', 'Jon', 'Me'])
  for (const l of [l1, l2, l3]) assert.ok(!BANNED_CLAIMS.test(l))
})

// --- Share card --------------------------------------------------------------------------------

const raid = (id: string, endedAt: number, outcome: 'extracted' | 'died', extra: Partial<Expedition> = {}): Expedition => ({ id, map: 'sarlat-farm', endedAt, outcome, haul: {}, ...extra })

test('share card: the latest run of raids, counted', () => {
  const now = Date.UTC(2026, 11, 16, 23)
  const H = 3_600_000
  const list = [
    raid('ex-aaa1', now - 30 * H, 'extracted', { worth: 9999 }),
    raid('ex-aaa2', now - 3 * H, 'died', { kills: { You: 1 }, startedAt: now - 3 * H - 20 * 60_000 }),
    raid('ex-aaa3', now - 2 * H, 'extracted', { worth: 1200, kills: { You: 2, Jon: 3 }, challenge: { title: 'Shot chaser', done: true, score: 4, game: true }, quests: ['q1'] }),
    raid('ex-aaa4', now - 1 * H, 'extracted', { worth: 300, map: 'sombre-forest' }),
  ]
  assert.deepEqual(sessionRaids(list, now).map((e) => e.id), ['ex-aaa2', 'ex-aaa3', 'ex-aaa4'])
  const c = sessionCard(list, now)!
  assert.equal(c.raids, 3)
  assert.equal(c.out, 2)
  assert.equal(c.totalKills, 6)
  assert.deepEqual(c.kills, [{ who: 'You', n: 3 }, { who: 'Jon', n: 3 }])
  assert.equal(c.worth, 1500)
  assert.equal(c.best?.worth, 1200)
  assert.deepEqual(c.run, [false, true, true])
  assert.equal(c.challenges[0]?.title, 'Shot chaser')
  assert.equal(c.quests, 1)
  assert.equal(c.minutes, 20)
  assert.equal(c.streak, 2)
  assert.equal(c.beaten, 1)
  const five = sessionCard([1, 2, 3, 4, 5].map((i) => raid(`ex-bbb${i}`, now - (6 - i) * 20 * 60_000, i === 2 ? 'died' : 'extracted')), now)!
  assert.equal(five.streak, 3)
  assert.match(sessionCardText(five), /5 raids, out of 4 \(3 in a row\)/)
  const text = sessionCardText(c, 'Jon')
  assert.match(text, /3 raids, out of 2/)
  assert.ok(!BANNED_CLAIMS.test(text))
  assert.equal(sessionCard(list, now + 40 * H), null)
  assert.equal(sessionCard([], now), null)
})

// --- Places: scene prints ----------------------------------------------------------------------

/** A made-up place: a wide strip of sky, ground, trunks and buildings. A view is a window onto it. */
function pano(seed: number) {
  const r = rng(seed)
  const PW = 1600
  const PH = 270
  const d = new Uint8ClampedArray(PW * PH * 4)
  const sky = [120 + r() * 60, 140 + r() * 60, 170 + r() * 60]
  const hz: number[] = []
  let h = 110 + r() * 30
  for (let x = 0; x < PW; x++) {
    h = Math.max(70, Math.min(170, h + (r() - 0.5) * 3))
    hz.push(h)
  }
  const g = [60 + r() * 50, 80 + r() * 50, 40 + r() * 30]
  for (let y = 0; y < PH; y++)
    for (let x = 0; x < PW; x++) {
      const i = (y * PW + x) * 4
      const c = y < hz[x]! ? sky.map((v) => v - y * 0.2) : g.map((v) => v + ((x * 7 + y * 13) % 9) * 2)
      d[i] = c[0]!
      d[i + 1] = c[1]!
      d[i + 2] = c[2]!
      d[i + 3] = 255
    }
  for (let k = 0; k < 14; k++) {
    const tree = r() < 0.5
    const x0 = Math.floor(r() * PW)
    const w = tree ? 6 + r() * 14 : 40 + r() * 120
    const top = tree ? 20 + r() * 60 : 70 + r() * 60
    const bot = 150 + r() * 80
    const c = tree ? [50, 40, 30] : [90 + r() * 90, 80 + r() * 80, 70 + r() * 70]
    for (let y = Math.floor(top); y < bot; y++)
      for (let x = x0; x < x0 + w; x++) {
        const i = (y * PW + (Math.floor(x) % PW)) * 4
        d[i] = c[0]!
        d[i + 1] = c[1]!
        d[i + 2] = c[2]!
      }
  }
  return { PW, PH, d }
}

function view(p: ReturnType<typeof pano>, yaw: number, gain = 1, noise = 0, seed = 1) {
  const r = rng(seed)
  const VW = 480
  const VH = 270
  const out = new Uint8ClampedArray(VW * VH * 4)
  for (let y = 0; y < VH; y++)
    for (let x = 0; x < VW; x++) {
      const i = (y * VW + x) * 4
      const j = (y * p.PW + ((x + yaw + p.PW * 4) % p.PW)) * 4
      for (let k = 0; k < 3; k++) out[i + k] = p.d[j + k]! * gain + (r() - 0.5) * noise
      out[i + 3] = 255
    }
  return { width: VW, height: VH, data: out }
}

const PLACES = Array.from({ length: 12 }, (_, i) => pano(500 + i))
const print = (place: number, yaw: number, seed = 1, gain = 1) => scenePrintOf(view(PLACES[place]!, yaw, gain, 10, seed))!.v
const spot = (i: number) => ({ x: 0.1 + (i % 4) * 0.25, y: 0.15 + Math.floor(i / 4) * 0.3 })

test('scene print: a view is like itself, a slight turn and a darker hour, and unlike other places; a blank screen is no print', () => {
  const a = print(0, 300)
  assert.equal(a.length, PRINT_LEN)
  assert.ok(sceneLike(a, print(0, 300, 2)) > 0.93)
  assert.ok(sceneLike(a, print(0, 340, 3)) > 0.82, 'turned a little')
  assert.ok(sceneLike(a, print(0, 305, 4, 0.75)) > 0.85, 'darker')
  const others = PLACES.slice(1).map((_, i) => sceneLike(a, print(i + 1, 300, 5)))
  assert.ok(Math.max(...others) < sceneLike(a, print(0, 300, 2)))
  assert.ok(others.filter((s) => s > 0.86).length <= 1)
  assert.equal(scenePrintOf({ width: 480, height: 270, data: new Uint8ClampedArray(480 * 270 * 4).fill(10) }), null)
  assert.deepEqual(printOf(printText(a)), a)
})

function library(): SceneBook {
  let book = EMPTY_SCENES
  for (let i = 0; i < PLACES.length; i++)
    for (const yaw of [300, 330, 700]) book = addScenes(book, [{ v: print(i, yaw, 9), fix: { map: 'sarlat-farm', ...spot(i), s: 'a', at: 1000 + i }, r: 12, src: 'taught' }], 1500).book
  return book
}

test('places: a learnt view is found again at its spot; an unknown place is not placed; the book passes its check', () => {
  const book = library()
  assert.ok(isSceneBook(book))
  assert.ok(book.scenes.length >= 30 && book.scenes.length <= 36)
  const idx = sceneIndex(book, 'sarlat-farm', 'a', 1500)
  let right = 0
  for (let i = 0; i < PLACES.length; i++) {
    const m = matchScene(print(i, 312, 20 + i), idx)
    if (m?.sure && Math.hypot(m.x - spot(i).x, m.y - spot(i).y) * 1500 < 40) right++
    else assert.ok(!m?.sure || Math.hypot(m.x - spot(i).x, m.y - spot(i).y) * 1500 < 40, `place ${i} put somewhere else`)
  }
  assert.ok(right >= 8, `${right} of 12 placed`)
  const strange = matchScene(scenePrintOf(view(pano(9001), 200, 1, 10, 3))!.v, idx)
  assert.ok(!strange?.sure)
  assert.equal(matchScene(print(0, 300), sceneIndex(book, 'sombre-forest', 'a', 1500)), null)
  const cov = sceneCoverage(book, 'sarlat-farm')
  assert.equal(cov.views, book.scenes.length)
  assert.equal(cov.taught, book.scenes.length)
  assert.ok(cov.percent > 0)
})

test('places: a view seen at two far-apart spots is marked common and never places you; a twin nearby is not kept twice', () => {
  let book = EMPTY_SCENES
  const menu = print(3, 100, 1)
  book = addScenes(book, [{ v: menu, fix: { map: 'sarlat-farm', x: 0.1, y: 0.1, s: 'a', at: 1 }, r: 15, src: 'fix' }], 1500).book
  const twin = addScenes(book, [{ v: print(3, 100, 2), fix: { map: 'sarlat-farm', x: 0.105, y: 0.1, s: 'a', at: 2 }, r: 15, src: 'fix' }], 1500)
  assert.equal(twin.added, 0)
  const far = addScenes(book, [{ v: print(3, 100, 3), fix: { map: 'sarlat-farm', x: 0.8, y: 0.8, s: 'a', at: 3 }, r: 15, src: 'fix' }], 1500)
  assert.equal(far.added, 1)
  assert.ok(far.book.scenes.every((s) => s.common))
  const m = matchScene(print(3, 100, 4), sceneIndex(far.book, 'sarlat-farm', 'a', 1500))
  assert.ok(m && !m.sure)
  assert.match(m!.why, /all over the map/)
})

test('learning from watching: views around a marker reading are learnt there, and views between two readings along the line', () => {
  const L = new SceneLearner()
  const f = (x: number, at: number) => ({ map: 'sarlat-farm', x, y: 0.5, s: 'a' as const, at })
  assert.equal(L.view(print(0, 300), 1000).length, 0)
  const first = L.fix(f(0.2, 3000), 1500)
  assert.equal(first.length, 1)
  assert.equal(first[0]!.src, 'fix')
  const after = L.view(print(0, 320), 5000)
  assert.equal(after.length, 1)
  assert.equal(after[0]!.fix.x, 0.2)
  // Running for 40 s, then the map again 150 m on.
  for (let t = 12_000; t <= 40_000; t += 4000) assert.equal(L.view(print(1 + (t % 5), 300, t), t).length, 0)
  const second = L.fix(f(0.3, 45_000), 1500)
  const path = second.filter((s) => s.src === 'path')
  assert.ok(path.length >= 6)
  for (const p of path) assert.ok(p.fix.x > 0.2 && p.fix.x < 0.3 && p.r > 15 && p.r <= 90)
  assert.ok(path[0]!.fix.x < path.at(-1)!.fix.x)
  // A jump no one could run is not a path.
  for (let t = 50_000; t <= 60_000; t += 4000) L.view(print(2, 300, t), t)
  assert.equal(L.fix(f(0.9, 62_000), 1500).filter((s) => s.src === 'path').length, 0)
})

test('steadying: one look is not enough; two that agree place you; a jump across the map needs three', () => {
  const idx = sceneIndex(library(), 'sarlat-farm', 'a', 1500)
  // Two places it is sure of, far apart.
  const sure = PLACES.map((_, i) => i).filter((i) => [312, 316, 320].every((yaw, k) => matchScene(print(i, yaw, 31 + k), idx)?.sure))
  const near = sure[0]!
  const far = sure.find((i) => Math.hypot(spot(i).x - spot(near).x, spot(i).y - spot(near).y) * 1500 > 500)!
  assert.ok(near !== undefined && far !== undefined, `sure of ${sure.length} places`)
  const T = new SceneTracker()
  assert.equal(T.push(matchScene(print(near, 312, 31), idx), 1000, 1500), null)
  const placed = T.push(matchScene(print(near, 316, 32), idx), 3500, 1500)
  assert.ok(placed && Math.hypot(placed.x - spot(near).x, placed.y - spot(near).y) * 1500 < 40)
  // Ten seconds later, a view from far away: not reachable, so it takes three looks.
  assert.equal(T.push(matchScene(print(far, 312, 31), idx), 13_000, 1500), null)
  assert.equal(T.push(matchScene(print(far, 316, 32), idx), 15_500, 1500), null)
  assert.ok(T.push(matchScene(print(far, 320, 33), idx), 18_000, 1500))
  assert.equal(T.push(null, 19_000, 1500), null)
})

// --- Map notes ---------------------------------------------------------------------------------

test('map notes: clicks on the same spot count up, a code carries them to a squadmate, and the briefing names the busiest', () => {
  let b = EMPTY_TRAIN
  b = addNote(b, { map: 'sarlat-farm', x: 0.5, y: 0.5, s: 'a', kind: 'players' }, 1500, 1).book
  const again = addNote(b, { map: 'sarlat-farm', x: 0.505, y: 0.5, s: 'a', kind: 'players', text: 'trio at the <b>mill</b>' }, 1500, 2)
  assert.ok(again.merged)
  assert.equal(again.note.n, 2)
  assert.equal(again.note.text, 'trio at the b mill /b')
  b = addNote(again.book, { map: 'sarlat-farm', x: 0.2, y: 0.2, s: 'a', kind: 'loot' }, 1500, 3).book
  b = addNote(b, { map: 'sarlat-farm', x: 0.5, y: 0.5, s: 'a', kind: 'loot' }, 1500, 4).book
  assert.equal(b.notes.length, 3)
  assert.ok(isTrainBook(b))
  const code = notesCode(b, 'sarlat-farm')!
  assert.match(code, /^HN1\./)
  assert.equal(readNotesCode(code)?.notes.length, 3)
  assert.equal(readNotesCode('HN1.notacode'), null)
  const mine = addNote(EMPTY_TRAIN, { map: 'sarlat-farm', x: 0.5, y: 0.5, s: 'a', kind: 'players' }, 1500, 9).book
  const got = mergeNotes(mine, `here you go ${code}`, () => 1500, 10)!
  assert.equal(got.added, 2)
  assert.equal(got.merged, 1)
  // Their count of 2 beats my 1; pasting the same code again changes nothing; words after the code are fine.
  assert.equal(got.book.notes.find((n) => n.kind === 'players')!.n, 2)
  const twice = mergeNotes(got.book, code, () => 1500, 11)!
  assert.deepEqual(twice.book.notes.map((n) => n.n), got.book.notes.map((n) => n.n))
  assert.equal(twice.added, 0)
  assert.equal(readNotesCode(`${code} have fun`)?.notes.length, 3)
  assert.equal(readNotesCode(`${code}\nBob, today 21:14`)?.notes.length, 3)
  assert.equal(readNotesCode(`${code.slice(0, 30)}\n${code.slice(30)}`)?.notes.length, 3)
  const sum = notesSummary(b, 'sarlat-farm')
  assert.equal(sum.find((s) => s.kind === 'players')!.total, 2)
  const text = notesText(b, 'sarlat-farm', (n) => (n.x === 0.2 ? 'near the Mill' : null))
  assert.match(text, /Players seen: a spot you marked \(2 times\)/)
  assert.match(text, /near the Mill/)
  assert.ok(!BANNED_CLAIMS.test(text))
  assert.ok(noteRisk(b, 'sarlat-farm', { x: 0.5, y: 0.5 }, 'a', 1500) > noteRisk(b, 'sarlat-farm', { x: 0.2, y: 0.2 }, 'a', 1500))
  assert.equal(notesCode(b, 'sombre-forest'), null)
})

// --- Sound -------------------------------------------------------------------------------------

const R = 48000
function audio(sec: number, add: (b: Float32Array, r: () => number) => void, noise = 0.001, seed = 3) {
  const r0 = rng(seed)
  const r = () => r0() * 2 - 1
  const b = new Float32Array(Math.round(sec * R))
  for (let i = 0; i < b.length; i++) b[i] = r() * noise
  add(b, r)
  return b
}
function shot(b: Float32Array, r: () => number, t: number, amp: number, decayMs = 90, lp = 0) {
  const s = Math.round(t * R)
  let y = 0
  for (let i = 0; i < R * 0.8 && s + i < b.length; i++) {
    const x = r() * amp * Math.exp(-i / (((decayMs / 1000) * R) / 2.3))
    y = lp ? y + (x - y) * lp : x
    b[s + i] += lp ? y * 3 : x
  }
}
function boom(b: Float32Array, r: () => number, t: number, amp: number) {
  const s = Math.round(t * R)
  for (let i = 0; i < R * 1.2 && s + i < b.length; i++) b[s + i] += amp * Math.exp(-i / (0.35 * R)) * (Math.sin((2 * Math.PI * 55 * i) / R) + 0.5 * Math.sin((2 * Math.PI * 90 * i) / R) + r() * 0.08)
}
function horn(b: Float32Array, t: number, amp: number) {
  const s = Math.round(t * R)
  for (let i = 0; i < R * 1.6 && s + i < b.length; i++) {
    const f = 300 + 200 * Math.floor(i / (R * 0.4))
    b[s + i] += amp * Math.min(1, i / 2000) * Math.sin((2 * Math.PI * f * i) / R) * (1 + 0.3 * Math.sin((2 * Math.PI * 6 * i) / R))
  }
}
function run(e: SoundEngine, b: Float32Array, t0 = 0): SoundEvent[] {
  const out: SoundEvent[] = []
  for (let i = 0; i < b.length; i += 4096) out.push(...e.push(b.subarray(i, Math.min(b.length, i + 4096)), t0 + (Math.min(b.length, i + 4096) / R) * 1000))
  return out
}

test('sound: shots by how near, an explosion, and footsteps, a tone and silence left alone; no event carries a direction', () => {
  const b = audio(14, (b, r) => {
    shot(b, r, 2, 0.8)
    shot(b, r, 4, 0.08, 120, 0.25)
    shot(b, r, 6, 0.012, 150, 0.06)
    boom(b, r, 8, 0.7)
    for (let i = 0; i < 40; i++) {
      const s = Math.round((10 + i * 0.05) * R)
      for (let k = 0; k < 300; k++) b[s + k] += 0.02 * Math.sin((2 * Math.PI * 900 * k) / R) * Math.exp(-k / 80)
    }
    for (let i = 0; i < R * 1.5; i++) b[Math.round(12 * R) + i] += 0.2 * Math.sin((2 * Math.PI * 440 * i) / R)
  })
  const ev = run(new SoundEngine(R), b)
  assert.deepEqual(ev.map((e) => `${e.kind}@${Math.round(e.at / 1000)}:${e.near}`), ['shot@2:near', 'shot@4:mid', 'shot@6:far', 'explosion@8:near'])
  for (const e of ev) {
    assert.deepEqual(Object.keys(e).filter((k) => /dir|bearing|angle|pan|left|right|where|pos/i.test(k)), [])
    const said = soundSaid(e)!
    assert.ok(!/\b(north|south|east|west|left|right|behind|ahead|metres?|meters?)\b/i.test(said))
    assert.ok(!BANNED_CLAIMS.test(said))
  }
  assert.equal(run(new SoundEngine(44100), audio(5, () => undefined)).length, 0)
})

test('sound: shots close together are each counted, a louder one after a quieter one too; a broken sample does not stop it hearing', () => {
  for (const [gap, tail] of [[0.3, 120], [0.2, 80], [0.5, 150]] as const) {
    const ev = run(new SoundEngine(R), audio(8, (b, r) => { for (let i = 0; i < 6; i++) shot(b, r, 2 + i * gap, 0.3, tail) }))
    assert.equal(ev.filter((e) => e.kind === 'shot').length, 6, `gap ${gap}`)
    assert.equal(ev.filter((e) => e.kind === 'fight').length, 1, `gap ${gap}`)
  }
  const rising = run(new SoundEngine(R), audio(6, (b, r) => { shot(b, r, 2, 0.1, 100); shot(b, r, 2.25, 0.4, 100) }))
  assert.equal(rising.filter((e) => e.kind === 'shot').length, 2)
  const broken = audio(6, (b, r) => { shot(b, r, 1, 0.3); shot(b, r, 4, 0.3) })
  broken[R * 2] = Number.NaN
  broken[R * 3] = Number.POSITIVE_INFINITY
  assert.equal(run(new SoundEngine(R), broken).filter((e) => e.kind === 'shot').length, 2)
})

test('sound: a burst of shots is a fight; counts add up for the raid summary', () => {
  const ev = run(new SoundEngine(R), audio(12, (b, r) => { for (let i = 0; i < 7; i++) shot(b, r, 2 + i * 1.1, 0.3) }))
  assert.equal(ev.filter((e) => e.kind === 'shot').length, 7)
  assert.equal(ev.filter((e) => e.kind === 'fight').length, 1)
  const c = ev.reduce(countSound, NO_SOUNDS)
  assert.equal(c.shots, 7)
  assert.equal(c.fights, 1)
  assert.equal(c.near + c.mid + c.far, 7)
  assert.match(soundLine(c), /^7 shots from others heard \(.*\), 1 busy fight\.$/)
  assert.equal(soundLine(NO_SOUNDS), 'No shots heard.')
})

test('sound: a taught sound is heard again in the noise, once; "not a shot", "my gun" and "that was far" change what it says', () => {
  const teach = new SoundEngine(R)
  run(teach, audio(4, (b) => horn(b, 1.5, 0.3)))
  const steps = trimSteps(teach.recent(4000))
  assert.ok(steps.length >= 20 && steps.length <= 45)
  const t = { id: 'balloon', name: 'Last balloon', does: 'balloon' as const, frames: framesText(steps), steps: steps.length }
  assert.ok(isTemplate(t))
  const e = new SoundEngine(R, DEFAULT_TUNING, [t])
  const ev = run(e, audio(20, (b, r) => { shot(b, r, 3, 0.5); horn(b, 9, 0.1); shot(b, r, 15, 0.3) }, 0.01))
  assert.deepEqual(ev.map((x) => x.kind), ['shot', 'heard', 'shot'])
  assert.equal(ev[1]!.name, 'Last balloon')
  assert.equal(run(new SoundEngine(R, DEFAULT_TUNING, [t]), audio(20, (b, r) => { shot(b, r, 3, 0.5); boom(b, r, 9, 0.5) }, 0.01)).filter((x) => x.kind === 'heard').length, 0)

  const two = (tuning = DEFAULT_TUNING) => run(new SoundEngine(R, tuning), audio(8, (b, r) => { shot(b, r, 2, 0.5); shot(b, r, 5, 0.05, 120, 0.25) }))
  const [a, far] = two()
  assert.ok(a && far && far.near === 'mid')
  const mine = myShot(DEFAULT_TUNING, a)
  assert.ok(isTuning(mine))
  const withMine = two(mine)
  assert.equal(withMine[0]!.yours, true)
  assert.equal(soundSaid(withMine[0]!), null)
  assert.ok(!withMine[1]!.yours)
  const nudged = wasNear(DEFAULT_TUNING, far, 'far')
  assert.equal(two(nudged)[1]!.near, 'far')
  const rejected = notAShot(DEFAULT_TUNING, a)
  assert.equal(two(rejected).filter((x) => Math.round(x.at / 1000) === 2).length, 0)
})

test('reference shots: distances you give set where near, mid and far begin; only the band comes out; bad ones are refused', () => {
  const b = audio(12, (b, r) => {
    shot(b, r, 2, 0.5)
    shot(b, r, 4, 0.12, 110, 0.4)
    shot(b, r, 6, 0.03, 130, 0.15)
    shot(b, r, 8, 0.07, 120, 0.3)
  })
  const plain = run(new SoundEngine(R), b)
  assert.equal(plain.length, 4)
  // You say how far the first three were: 40 m, 180 m and 450 m.
  let t = DEFAULT_TUNING
  t = shotWas(t, plain[0]!, 40)!
  t = shotWas(t, plain[1]!, 180)!
  t = shotWas(t, plain[2]!, 450)!
  assert.ok(isTuning(t))
  assert.equal(t.refs!.length, 3)
  const tuned = run(new SoundEngine(R, t), b)
  assert.deepEqual(tuned.map((e) => e.near), ['near', 'mid', 'far', 'mid'])
  // Say instead that they were all far off: the same sounds now count as further.
  let u = shotWas(DEFAULT_TUNING, plain[0]!, 250)!
  u = shotWas(u, plain[1]!, 900)!
  assert.deepEqual(run(new SoundEngine(R, u), b).map((e) => e.near), ['mid', 'far', 'far', 'far'])
  // One reference alone works too (the usual fall-off with distance from there).
  const one = shotWas(DEFAULT_TUNING, plain[1]!, 150)!
  assert.deepEqual(run(new SoundEngine(R, one), b).map((e) => e.near).slice(0, 3), ['near', 'mid', 'far'])
  // What comes out is still a band and nothing else: no metres, no direction.
  for (const e of tuned) {
    assert.deepEqual(Object.keys(e).filter((k) => /dir|bearing|angle|pan|left|right|where|pos|metres|^m$|dist/i.test(k)), [])
    assert.ok(!/\b(north|south|east|west|left|right|behind|ahead|metres?|meters?|\d+ ?m)\b/i.test(soundSaid(e)!))
  }
  assert.equal(shotWas(t, plain[0]!, 2), null)
  assert.equal(shotWas(t, plain[0]!, 9000), null)
  assert.equal(shotWas(t, plain[0]!, Number.NaN), null)
  assert.equal(dropRef(t, 0).refs!.length, 2)
  let many = DEFAULT_TUNING
  for (let i = 0; i < MAX_REFS + 5; i++) many = shotWas(many, plain[0]!, 50 + i)!
  assert.equal(many.refs!.length, MAX_REFS)
  assert.ok(isTuning(many))
  assert.ok(!isTuning({ ...t, refs: [{ m: 100, level: -20, dull: 0, x: 0.4, y: 0.2 }] }))
  assert.ok(!isTuning({ ...t, refs: [{ m: 100.5, level: -20, dull: 0 }] }))
  assert.ok(isTuning(DEFAULT_TUNING))
  // The line under the list: one reference, references that agree, and a pair that cannot both be right.
  assert.equal(refsNote(DEFAULT_TUNING).text, '')
  assert.match(refsNote(one).text, /^One reference/)
  assert.deepEqual(refsNote(t), { odd: null, text: '3 references that agree, from 40 m to 450 m.' })
  const clash = shotWas(t, plain[2]!, 30)!
  assert.equal(refsNote(clash).odd, 3)
  assert.match(refsNote(clash).text, /^Two of these disagree: the 30 m one was quieter/)
  assert.ok(!BANNED_CLAIMS.test(refsNote(clash).text))
  assert.match(refsNote(shotWas(shotWas(DEFAULT_TUNING, plain[0]!, 200)!, plain[0]!, 210)!).text, /about the same distance/)
  assert.equal(metresSaid('that shot was about 300 metres'), 300)
  assert.equal(metresSaid('120'), 120)
  assert.equal(metresSaid('far away'), null)
  assert.equal(metresSaid('4 m'), null)
  assert.deepEqual([bandOfMetres(60), bandOfMetres(100), bandOfMetres(300), bandOfMetres(301)], ['near', 'mid', 'mid', 'far'])
})

test('distance quiz: clips saved with a distance are asked by band; fewer than two is no quiz', () => {
  const tone = new Float32Array(R * 5)
  for (let i = 0; i < tone.length; i++) tone[i] = 0.3 * Math.sin((2 * Math.PI * 440 * i) / R)
  let book = addClip(EMPTY_SOUNDS, tone, R, 'Rifle shot', 1, 60)!
  book = addClip(book, tone, R, 'Pistol shot', 2)!
  assert.equal(book.clips[0]!.m, 60)
  assert.equal(book.clips[1]!.m, undefined)
  assert.equal(distanceQuestion(book, rng(1)), null)
  book = addClip(book, tone, R, 'Rifle shot', 3, 420)!
  assert.ok(isSoundBook(book))
  for (let i = 0; i < 20; i++) {
    const q = distanceQuestion(book, rng(i))!
    assert.ok(q.clip.m !== undefined)
    assert.deepEqual(q.choices, [BAND_WORDS.near, BAND_WORDS.mid, BAND_WORDS.far])
    assert.equal(q.answer, q.clip.m === 60 ? BAND_WORDS.near : BAND_WORDS.far)
  }
  assert.equal(distanceQuestion(book, rng(1), book.clips[0]!.id)!.clip.m, 420)
  assert.ok(!isSoundBook({ ...book, clips: [{ ...book.clips[0]!, m: 1 }] }))
  assert.equal(addClip(EMPTY_SOUNDS, tone, R, 'x', 1, 99999)!.clips[0]!.m, undefined)
})

test('sound clips: saved small, played back close to what went in, capped, and the quiz offers the right label', () => {
  const tone = new Float32Array(R * 5)
  for (let i = 0; i < tone.length; i++) tone[i] = 0.3 * Math.sin((2 * Math.PI * 440 * i) / R)
  let book = addClip(EMPTY_SOUNDS, tone, R, 'Rifle <shot>', 1)!
  assert.ok(isSoundBook(book))
  assert.equal(book.clips[0]!.label, 'Rifle  shot')
  const back = clipSamples(book.clips[0]!.u)!
  assert.equal(back.length, 32000)
  assert.ok(book.clips[0]!.u.length < 45_000)
  const small = new Float32Array([0, 0.5, -0.5, 1, -1, 0.01])
  const rt = clipSamples(clipText(small))!
  for (let i = 0; i < small.length; i++) assert.ok(Math.abs(rt[i]! - small[i]!) < 0.03)
  assert.equal(clipQuestion(book, Math.random), null)
  book = addClip(book, tone, R, 'Explosion', 2)!
  const q = clipQuestion(book, rng(5))!
  assert.ok(q.choices.includes(q.clip.label))
  for (let i = 0; book.clips.length < MAX_CLIPS; i++) book = addClip(book, tone, R, `L${i}`, 10 + i)!
  assert.equal(addClip(book, tone, R, 'More', 99), null)
  assert.equal(removeClip(book, book.clips[0]!.id).clips.length, MAX_CLIPS - 1)
  assert.equal(addClip(EMPTY_SOUNDS, new Float32Array(100), R, 'x', 1), null)
})

test('expedition records keep a challenge code and sound counts, and refuse bad ones', () => {
  const ok = { version: 1, expeditions: [raid('ex-aaa1', 1_797_000_000_000, 'extracted', { challenge: { title: 'Shot chaser', code: 'HG-ABCD-EFGH-JKLM-N' }, sounds: { shots: 3, near: 1, mid: 1, far: 1, explosions: 0, fights: 0 } })] }
  assert.ok(isExpeditionBook(ok))
  assert.ok(!isExpeditionBook({ version: 1, expeditions: [raid('ex-aaa1', 1_797_000_000_000, 'died', { challenge: { title: 'x', code: 'nope' } })] }))
  assert.ok(!isExpeditionBook({ version: 1, expeditions: [raid('ex-aaa1', 1_797_000_000_000, 'died', { sounds: { shots: 3, near: 1, mid: 1, far: 1, explosions: 0, fights: 0, east: 2 } as never })] }))
})

// --- The hub: what is held in an expedition, and what the rows do --------------------------------

function hub(o: { held?: boolean; inRaid?: boolean } = {}) {
  let state: TrainState = { ...TRAIN_START }
  const said: string[] = []
  const flags = { held: !!o.held, inRaid: !!o.inRaid }
  const h = new TrainHub({
    get: () => state,
    set: (p) => (state = { ...state, ...p }),
    loadDoc: async () => null,
    saveDoc: async () => true,
    ctx: () => 1,
    setCtx: () => undefined,
    map: () => 'sarlat-farm',
    space: () => ({ s: 'a', widthM: 1500 }),
    keep: (_m, p) => ({ ...p, s: 'a' }),
    show: (_m, p) => ({ x: p.x, y: p.y }),
    frame: async () => null,
    capturing: () => false,
    held: () => flags.held,
    inRaid: () => flags.inRaid,
    place: () => true,
    say: (t) => void said.push(t),
    lastBalloon: () => undefined,
    armSound: async () => ({ ok: false }),
  })
  const play = (b: Float32Array, t0: number) => {
    for (let i = 0; i < b.length; i += 4096) h.feed(b.subarray(i, Math.min(b.length, i + 4096)), R, t0 + (Math.min(b.length, i + 4096) / R) * 1000)
  }
  return { h, said, flags, play, state: () => state }
}

test('the hub: in an expedition with live help off, sounds are counted but not shown or said until it ends', async () => {
  const x = hub({ held: true, inRaid: true })
  x.play(audio(8, (b, r) => { shot(b, r, 2, 0.5); shot(b, r, 5, 0.5) }), 1_000_000)
  assert.equal(x.state().raidSounds.shots, 2)
  assert.deepEqual(x.state().heard, [])
  assert.deepEqual(x.said, [])
  // "Where is this?" waits too.
  assert.match((await x.h.whereIs('sarlat-farm')).text, /when the expedition ends/)
  // Still held: the timer changes nothing.
  x.h.sync()
  assert.deepEqual(x.state().heard, [])
  x.flags.held = false
  x.h.sync()
  assert.equal(x.state().heard.length, 2)
  assert.deepEqual(x.said, [])
})

test('the hub: rows keep their numbers, and this raid\'s count follows what you tell it', () => {
  const x = hub({ inRaid: true })
  x.play(audio(11, (b, r) => { shot(b, r, 2, 0.5); shot(b, r, 5, 0.5); shot(b, r, 8, 0.5) }), 1_000_000)
  const rows = x.state().heard
  assert.deepEqual(rows.map((h) => h.n), [3, 2, 1])
  assert.equal(x.state().raidSounds.shots, 3)
  // "Not a shot" on the middle one: it goes, the others keep their numbers, and the count drops.
  x.h.tell(2, 'not')
  assert.deepEqual(x.state().heard.map((h) => h.n), [3, 1])
  assert.equal(x.state().raidSounds.shots, 2)
  // "Was far" on a row: the row says far, and the bands follow.
  const was = x.state().heard.find((h) => h.n === 3)!.near
  x.h.tell(3, was === 'far' ? 'near' : 'far')
  const now = x.state().heard.find((h) => h.n === 3)!.near
  assert.notEqual(now, was)
  assert.equal(x.state().raidSounds[now], was === now ? 2 : 1)
  assert.equal(x.state().raidSounds.near + x.state().raidSounds.mid + x.state().raidSounds.far, 2)
  // "My gun": not one of the others' shots any more.
  x.h.tell(1, 'mine')
  assert.equal(x.state().raidSounds.shots, 1)
  assert.equal(x.state().raidSounds.yours, 1)
  assert.equal(x.state().heard.find((h) => h.n === 1)!.yours, true)
  // The latest shot by number, only while it is fresh.
  assert.equal(x.h.latestShot(1_000_000 + 9_000), 3)
  assert.equal(x.h.latestShot(1_000_000 + 60_000), null)
})
