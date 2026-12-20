// HUNGER: the player's own key log (checks and finds per key spot) and the spawn opener. On a made-up map
// (not the fan atlas's data), so it runs on any checkout.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { locationNamed, type Atlas, type AtlasSpot } from '../src/core/hunger/atlas.ts'
import { checkLine, checkMarks, checksNear, keyRound, keyRoundLine, keySpotFor, keySpots } from '../src/core/hunger/checks.ts'
import { isExpeditionBook } from '../src/core/hunger/expeditionBook.ts'
import { EMPTY_KEY_LOG, UNNAMED_KEY, findsOf, isKeyLog, noteCheck, noteFind, rateWords, spotLog, type KeyLog } from '../src/core/hunger/keyLog.ts'
import { keyFoundSaid, keyLogLine, keyStats } from '../src/core/hunger/keyLogView.ts'
import { mapAsk, mapSaid, type MapCtx } from '../src/core/hunger/mapAsk.ts'
import { spawnOpener } from '../src/core/hunger/opener.ts'
import { EMPTY_STASH, markActive } from '../src/core/hunger/quests.ts'
import { HUNGER_SYSTEM, HUNGER_TOOLS } from '../src/core/hunger/toolDefs.ts'
import { runHungerTool, type HungerToolEnv } from '../src/core/hunger/tools.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { FOREST } from './hungerAtlas.ts'

const KEYS: AtlasSpot['k'] = [['Silver Key', 50], ['Gold Key', 10]]
const MADE: Atlas = {
  ...FOREST,
  spots: [
    ...FOREST.spots,
    { n: 'Loose loot: Keys Dungeon', c: 'container', x: 0.62, y: 0.62, u: 1, k: KEYS },
    { n: 'Loose loot: Keys Dungeon', c: 'container', x: 0.63, y: 0.615, u: 1, k: KEYS },
    { n: 'Loose loot: Swine', c: 'container', x: 0.3, y: 0.3, k: [['Undercroft Key', 30]] },
  ],
}
const A = 'k:0.6200,0.6200'
const B = 'k:0.6300,0.6150'
const at = (place: string) => {
  const s = locationNamed(MADE, place)!
  return { x: s.x, y: s.y }
}
const ctx = (place: string | null, more: Partial<MapCtx> = {}): MapCtx => ({ map: 'sombre-forest', atlases: { 'sombre-forest': MADE }, me: place ? at(place) : null, book: EMPTY_STASH, sightings: [], minutesIn: 4, minutesLeft: 21, party: 1, active: [], visited: [], checked: [], route: null, objective: null, ...more })
const clean = (text: string) => assert.equal(BANNED_CLAIMS.test(text), false, text)

test('the key log: a tick is a check, a find needs its check, both can be taken back; a saved log is checked', () => {
  let log: KeyLog = EMPTY_KEY_LOG
  log = noteCheck(log, 'sombre-forest', A, 1)
  log = noteCheck(log, 'sombre-forest', A, 1)
  log = noteFind(log, 'sombre-forest', A, 'Gold Key', 1, '2026-12-16')
  assert.deepEqual(spotLog(log, 'sombre-forest', A), { checks: 2, finds: { 'Gold Key': 1 }, last: '2026-12-16' })
  assert.ok(isKeyLog(log))
  // Never more finds than checks; a find with no check is not counted.
  log = noteFind(log, 'sombre-forest', A, 'Silver Key', 1)
  assert.equal(findsOf(spotLog(log, 'sombre-forest', A)), 2)
  assert.equal(noteFind(log, 'sombre-forest', A, 'Silver Key', 1), log)
  assert.equal(noteFind(log, 'sombre-forest', B, 'Gold Key', 1), log)
  // A tick taken back never drops below the finds; a find taken back, then the tick.
  assert.equal(spotLog(noteCheck(log, 'sombre-forest', A, -1), 'sombre-forest', A)!.checks, 2)
  log = noteFind(log, 'sombre-forest', A, 'Silver Key', -1)
  assert.deepEqual(spotLog(log, 'sombre-forest', A)!.finds, { 'Gold Key': 1 })
  log = noteCheck(log, 'sombre-forest', A, -1)
  assert.equal(spotLog(log, 'sombre-forest', A)!.checks, 1)
  // The last check gone: the spot leaves the log, and the map with it.
  const gone = noteCheck(noteFind(log, 'sombre-forest', A, 'Gold Key', -1), 'sombre-forest', A, -1)
  assert.deepEqual(gone, EMPTY_KEY_LOG)
  // Only key spots count; a bad id or map changes nothing.
  assert.equal(noteCheck(log, 'sombre-forest', 'l:0.6200,0.6200', 1), log)
  assert.equal(noteCheck(log, 'Sombre Forest!', A, 1), log)
  assert.equal(noteCheck(EMPTY_KEY_LOG, 'sombre-forest', A, -1), EMPTY_KEY_LOG)

  assert.equal(rateWords(12, 3), '3 keys in 12 checks (25%)')
  assert.equal(rateWords(2, 1), '1 key in 2 checks')
  assert.equal(rateWords(4, 0), 'no key in 4 checks')
  assert.equal(rateWords(1, 0), 'no key in 1 check')

  // A saved log: shape, bounds, and never more finds than checks.
  for (const bad of [null, [], { version: 2, maps: {} }, { version: 1, maps: [] }, { version: 1, maps: { 'sombre-forest': { 'x:1': { checks: 1, finds: {} } } } }, { version: 1, maps: { 'sombre-forest': { [A]: { checks: 1, finds: { 'Gold Key': 2 } } } } }, { version: 1, maps: { 'sombre-forest': { [A]: { checks: -1, finds: {} } } } }, { version: 1, maps: { 'sombre-forest': { [A]: { checks: 1, finds: { 'Gold Key': 0 } } } } }, { version: 1, maps: { 'sombre-forest': { [A]: { checks: 1, finds: {}, last: 'today' } } } }])
    assert.equal(isKeyLog(bad), false, JSON.stringify(bad))
  // It rides with the raid records, and a bad one fails the whole file.
  assert.ok(isExpeditionBook({ version: 1, expeditions: [] }))
  assert.ok(isExpeditionBook({ version: 1, expeditions: [], keyLog: log }))
  assert.equal(isExpeditionBook({ version: 1, expeditions: [], keyLog: { version: 1, maps: { 'sombre-forest': { [A]: { checks: 1, finds: { 'Gold Key': 5 } } } } } }), false)
})

test('your own rate on the key spots: on the list, in the words, on the map, and summed up for the map', () => {
  let log: KeyLog = EMPTY_KEY_LOG
  for (let i = 0; i < 8; i++) log = noteCheck(log, 'sombre-forest', A, 1)
  for (let i = 0; i < 3; i++) log = noteFind(log, 'sombre-forest', A, i ? 'Silver Key' : 'Gold Key', 1, '2026-12-10')
  for (let i = 0; i < 4; i++) log = noteCheck(log, 'sombre-forest', B, 1)
  const me = at('Deadcliff Camp')
  const spots = keySpots(MADE, me, [], log)
  assert.deepEqual(spots.find((c) => c.id === A)!.mine, { checks: 8, finds: 3 })
  assert.deepEqual(spots.find((c) => c.id === B)!.mine, { checks: 4, finds: 0 })
  assert.equal(spots.find((c) => c.label === 'Key spawn' && c.id !== A && c.id !== B)!.mine, undefined)
  assert.deepEqual(spots.find((c) => c.id === A)!.keys, ['Silver Key', 'Gold Key'])
  const set = checksNear(MADE, me, { book: EMPTY_STASH, checked: [], log })
  const line = checkLine(set, 'you', MADE)
  assert.match(line, /\(Silver Key 50%, Gold Key 10%; yours: 3 keys in 8 checks \(38%\)\)/)
  clean(line)
  assert.match(checkMarks(set.checks).find((m) => m.id === A)!.note, /· yours: 3 keys in 8 checks \(38%\)$/)
  const round = keyRound(MADE, me, [], log)
  assert.deepEqual(round.mine, { checks: 12, finds: 3 })
  assert.match(keyRoundLine(MADE, round, me), /Your own log here: 3 keys in 12 checks \(25%\)\./)
  assert.equal(keyRound(MADE, me, []).mine, null)

  const stats = keyStats(log, MADE)
  assert.deepEqual([stats.checks, stats.finds], [12, 3])
  assert.deepEqual(stats.byKey, [['Silver Key', 2], ['Gold Key', 1]])
  assert.deepEqual(stats.spots.map((s) => [s.id, s.checks, s.finds, s.place]), [[A, 8, 3, 'Deadcliff Camp'], [B, 4, 0, 'Deadcliff Camp']])
  const said = keyLogLine(MADE, stats)!
  assert.equal(said, 'Your key log on Sombre Forest: 3 keys in 12 checks (25%) over 2 spots. Your best spot is by Deadcliff Camp: 3 keys in 8 checks (38%). Found: Silver Key 2, Gold Key 1.')
  clean(said)
  assert.equal(keyLogLine(MADE, keyStats(EMPTY_KEY_LOG, MADE)), null)

  // Asked in the Companion.
  const asked = mapAsk('my key log', ctx('Deadcliff Camp', { keyLog: log }))!
  assert.equal(asked.text, said)
  assert.equal(asked.show!.title, 'Your key finds')
  assert.equal(asked.show!.spots.filter((s) => s.cat === 'key').length, 1)
  for (const q of ['what is my key hit rate', 'how many keys have I found', 'my best key spot']) assert.equal(mapAsk(q, ctx('Deadcliff Camp', { keyLog: log }))!.text, said, q)
  assert.match(mapAsk('my key log', ctx('Deadcliff Camp'))!.text, /^No key checks logged on Sombre Forest yet\./)
  assert.match(mapAsk('where do keys spawn', ctx('Deadcliff Camp', { keyLog: log }))!.text, /Your own log here: 3 keys in 12 checks/)
})

test('"found a gold key": the words, the spot it is logged against, one find per check, and the AI\'s tool', () => {
  assert.deepEqual(keyFoundSaid('Found a gold key!'), { key: 'Gold Key', where: null })
  assert.deepEqual(keyFoundSaid('i just got the silver key here'), { key: 'Silver Key', where: null })
  assert.deepEqual(keyFoundSaid('picked up a gold key at deadcliff camp'), { key: 'Gold Key', where: 'deadcliff camp' })
  assert.deepEqual(keyFoundSaid('we found a key'), { key: null, where: null })
  for (const q of ['where can I find a gold key', 'found some flour', 'found a gold key door', 'no key here', 'checked the key spot', 'found a monkey', 'do I need a gold key', 'found a gold'])
    assert.equal(keyFoundSaid(q), null, q)

  // The nearest spot that can hold that key, one with no find this raid first.
  const me = at('Deadcliff Camp')
  assert.equal(keySpotFor(MADE, me, 'Gold Key')!.id, A)
  assert.equal(keySpotFor(MADE, me, 'Gold Key', [{ id: A }])!.id, B)
  assert.equal(keySpotFor(MADE, me, null)!.id, A)
  assert.equal(keySpotFor(MADE, at('Maximian Tower'), 'Gold Key'), null, 'none within reach')

  const first = mapSaid('found a gold key', ctx('Deadcliff Camp'))!
  assert.deepEqual(first.checked, [A])
  assert.deepEqual(first.found, [{ id: A, key: 'Gold Key' }])
  assert.match(first.text, /^Logged: Gold Key from the key spot .*Deadcliff Camp\. Yours there: 1 key in 1 check\.$/)
  clean(first.text)
  // With a log behind it, and the spot already ticked this raid: the check is not counted twice.
  let log: KeyLog = EMPTY_KEY_LOG
  for (let i = 0; i < 5; i++) log = noteCheck(log, 'sombre-forest', A, 1)
  assert.match(mapSaid('found a gold key', ctx('Deadcliff Camp', { keyLog: log, checked: [A] }))!.text, /Yours there: 1 key in 5 checks \(20%\)\.$/)
  assert.match(mapSaid('found a gold key', ctx('Deadcliff Camp', { keyLog: log }))!.text, /Yours there: 1 key in 6 checks \(17%\)\.$/)
  // A second key the same raid goes to the next spot; with both used, it says so.
  const second = mapSaid('found a silver key', ctx('Deadcliff Camp', { checked: first.checked, found: first.found }))!
  assert.deepEqual(second.found!.map((f) => f.id), [A, B])
  assert.match(mapSaid('found a silver key', ctx('Deadcliff Camp', { checked: second.checked, found: second.found }))!.text, /already has a key logged this raid\.$/)
  // A key not named: the only key the spot can hold, or "not named".
  assert.equal(mapSaid('found a key', ctx('Deadcliff Camp'))!.found![0].key, UNNAMED_KEY)
  assert.equal(mapSaid('found a key at Diocletian Tower', ctx(null))!.found![0].key, 'Undercroft Key')
  // No spot known and no place said: asked for; nothing in reach: said so.
  assert.match(mapSaid('found a gold key', ctx(null))!.text, /^Which spot gave it\?/)
  assert.equal(mapSaid('found a gold key', ctx(null))!.found, undefined)
  assert.match(mapSaid('found a gold key', ctx('Maximian Tower'))!.text, /^The map data has no key spot within reach of you/)
  // "No key here" is still a tick with no find.
  assert.equal(mapSaid('no key here', ctx('Deadcliff Camp'))!.found, undefined)

  // The AI's tool.
  const tool = HUNGER_TOOLS.find((t) => t.name === 'raid_update')!
  assert.ok(tool.description.length < 600)
  assert.match(HUNGER_SYSTEM, /"kind":"key_found"/)
  const got: MapCtx[] = []
  const env = (c: MapCtx): HungerToolEnv => ({ ctx: c, held: null, local: () => null, setStash: () => {}, record: () => void got.push(c) })
  const t = runHungerTool('raid_update', { kind: 'key_found', where: 'here', key: 'gold' }, env(ctx('Deadcliff Camp')))
  assert.match(t.text, /^Logged: Gold Key from the key spot/)
  assert.deepEqual(t.ctx!.found, [{ id: A, key: 'Gold Key' }])
  assert.match(runHungerTool('raid_update', { kind: 'key_found', where: 'Deadcliff Camp', key: 'Silver Key' }, env(ctx(null))).text, /^Logged: Silver Key/)
  assert.equal(JSON.parse(runHungerTool('player_state', {}, env(ctx('Deadcliff Camp'))).text).keyLog, null)
  assert.match(JSON.parse(runHungerTool('player_state', {}, env(ctx('Deadcliff Camp', { keyLog: log }))).text).keyLog, /^Your key log on Sombre Forest: no key in 5 checks/)
})

test('the spawn opener: the nearest key spawns from the spawn, and the one on the way to a quest you are on', () => {
  const spawn = at('Deadcliff Camp')
  const plain = spawnOpener(MADE, spawn, { book: EMPTY_STASH })!
  // The two side by side are one stop, named once.
  assert.deepEqual(plain.keys.map((k) => k.ids), [[A, B], ['k:0.3000,0.3000']])
  assert.deepEqual(plain.keys.map((k) => k.n), [2, 1])
  assert.equal(plain.more, 0)
  assert.deepEqual(plain.onWay, [])
  assert.match(plain.text, /^From your spawn: the nearest key spawn is 130 m south-east, below ground, by Deadcliff Camp \(2 spots side by side; Silver Key 50%, Gold Key 10%\)\. Then: \d+ m north-west\. Other players go for the key spots too, so go in ready\.$/)
  assert.equal(plain.short, 'Nearest key spawn: 130 metres south-east, below ground.')
  clean(plain.text)
  clean(plain.short)
  assert.equal(plain.show.spots[0].cat, 'you')
  assert.deepEqual(plain.show.spots.filter((s) => s.cat === 'key').map((s) => s.step), [1, 1, 2])

  // On a quest with a spot east of the camp: the key spawn that adds least to the walk there.
  const book = markActive(EMPTY_STASH, 'along-the-watchtowers')
  const quest = spawnOpener(MADE, spawn, { book })!
  assert.equal(quest.onWay.length, 1)
  const w = quest.onWay[0]
  assert.equal(w.quest, 'Along The Watchtowers')
  assert.ok(w.key.ids.includes(B))
  assert.ok(w.extraM > 60 && w.extraM < 90, String(w.extraM))
  assert.ok(Math.abs(w.questM - 345) < 15, String(w.questM))
  assert.match(quest.text, /On the way to Along The Watchtowers \(Constantius Tower, \d+ m east\): the key spawn 130 m south-east, below ground adds about \d+ m\./)
  assert.equal(quest.short, 'Nearest key spawn: 130 metres south-east, below ground. One is on the way to Along The Watchtowers.')
  assert.ok(quest.show.spots.some((s) => s.cat === 'quest' && s.label === 'Along The Watchtowers'))
  clean(quest.text)

  // Ticked ones are left out; your own rate rides along; nothing left: no opener.
  let log: KeyLog = EMPTY_KEY_LOG
  for (let i = 0; i < 6; i++) log = noteCheck(log, 'sombre-forest', B, 1)
  log = noteFind(log, 'sombre-forest', B, 'Gold Key', 1)
  const later = spawnOpener(MADE, spawn, { book: EMPTY_STASH, checked: [A], log })!
  assert.equal(later.keys[0].id, B)
  assert.match(later.text, /\(Silver Key 50%, Gold Key 10%; yours: 1 key in 6 checks \(17%\)\)/)
  assert.equal(spawnOpener(MADE, spawn, { book: EMPTY_STASH, checked: [A, B, 'k:0.3000,0.3000'] }), null)
  assert.equal(spawnOpener(FOREST, spawn, { book: EMPTY_STASH }), null, 'a map with no key data')
})
