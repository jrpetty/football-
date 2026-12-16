import assert from 'node:assert/strict'
import { test } from 'node:test'
import { challengeCode, readChallengeCode, readResults, rankResults, resultLine, rollChallenge, weeklyChallenge, GAME_MODE_LIST } from '../src/core/hunger/challenge.ts'
import { isExpeditionBook, type Expedition } from '../src/core/hunger/expeditionBook.ts'
import { addScenes, EMPTY_SCENES, isSceneBook, matchScene, sceneCoverage, sceneIndex, SceneLearner, sceneLike, scenePrintOf, SceneTracker, printOf, printText, PRINT_LEN, type SceneBook } from '../src/core/hunger/scenePrint.ts'
import { sessionCard, sessionCardText, sessionRaids } from '../src/core/hunger/shareCard.ts'
import { addNote, EMPTY_TRAIN, isTrainBook, mergeNotes, noteRisk, notesCode, notesSummary, notesText, readNotesCode } from '../src/core/hunger/trainBook.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { countSound, DEFAULT_TUNING, framesText, isTemplate, isTuning, myShot, NO_SOUNDS, notAShot, SoundEngine, soundLine, soundSaid, trimSteps, wasNear, type SoundEvent } from '../src/core/sound/detector.ts'
import { addClip, clipQuestion, clipSamples, clipText, EMPTY_SOUNDS, isSoundBook, MAX_CLIPS, removeClip } from '../src/core/sound/soundBook.ts'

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
  assert.equal(got.book.notes.find((n) => n.kind === 'players')!.n, 3)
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
