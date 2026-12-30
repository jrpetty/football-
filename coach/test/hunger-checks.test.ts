// HUNGER: what is worth checking near you. Key spawns come from the map data's loot tables (the three built-in
// maps are read here as the app reads them); the list around a spot, the map's key round, the words for them, the
// questions and statements that reach them, and the AI's tool.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { atlasFrom, isAtlas, keysNote, keyTier, locationNamed, withKeySpots, type Atlas, type AtlasMapId, type AtlasSpot } from '../src/core/hunger/atlas.ts'
import { CHECK_FILTERS, CHECK_RADIUS_M, DEFAULT_CHECK_VIEW, KEY_RADIUS_M, checkLine, checkMarks, checkSpots, checksNear, filterOf, keyRound, keyRoundLine, keySpots, keyToTick, keyUse, readCheckView, vaultOf, viewChecks, viewLine, viewSaid, type CheckView } from '../src/core/hunger/checks.ts'
import { mapAsk, mapSaid, type MapCtx } from '../src/core/hunger/mapAsk.ts'
import { EMPTY_STASH, addToHaul, markActive, setCount } from '../src/core/hunger/quests.ts'
import { HUNGER_SYSTEM, HUNGER_TOOLS } from '../src/core/hunger/toolDefs.ts'
import { runHungerTool, type HungerToolEnv } from '../src/core/hunger/tools.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { FOREST as MADE_UP } from './hungerAtlas.ts'

// The built-in maps are made by `npm run maps` and are not in the repository: where they have not been built
// (a fresh checkout), the tests on the real maps are skipped and the made-up map below still runs.
const DIR = join(import.meta.dirname, '..', 'build-assets', 'hunger-maps')
const BUILT = (['sarlat-farm', 'jacques-bridge', 'sombre-forest'] as const).every((m) => existsSync(join(DIR, `${m}.json`)))
const real = BUILT ? test : test.skip
const raw = (map: AtlasMapId) => JSON.parse(readFileSync(join(DIR, `${map}.json`), 'utf8'))
const load = (map: AtlasMapId): Atlas => (BUILT ? atlasFrom(raw(map), map, new Date('2026-01-01T00:00:00Z'))! : (null as unknown as Atlas))
const FARM = load('sarlat-farm')
const BRIDGE = load('jacques-bridge')
const FOREST = load('sombre-forest')
const ALL = { 'sarlat-farm': FARM, 'jacques-bridge': BRIDGE, 'sombre-forest': FOREST }
const at = (atlas: Atlas, place: string) => {
  const s = locationNamed(atlas, place)!
  return { x: s.x, y: s.y }
}
const ctx = (map: AtlasMapId, place: string | null, more: Partial<MapCtx> = {}): MapCtx => ({ map, atlases: ALL, me: place ? at(ALL[map], place) : null, book: EMPTY_STASH, sightings: [], minutesIn: 4, minutesLeft: 21, party: 1, active: [], visited: [], checked: [], route: null, objective: null, ...more })
const clean = (text: string) => assert.equal(BANNED_CLAIMS.test(text), false, text)

real('the map data keeps which keys a spot can hold, with each key\'s share; a file without loot tables still reads', () => {
  for (const a of Object.values(ALL)) {
    assert.ok(isAtlas(a), a.map)
    const keyed = a.spots.filter((s) => s.k)
    assert.ok(keyed.length >= 5, `${a.map}: ${keyed.length}`)
    for (const s of keyed) {
      assert.equal(s.c, 'container')
      assert.ok(s.k!.length >= 1 && s.k!.length <= 6)
      for (const [name, pct] of s.k!) assert.ok(/key/i.test(name) && pct > 0 && pct <= 100, `${name} ${pct}`)
      for (let i = 1; i < s.k!.length; i++) assert.ok(s.k![i - 1][1] >= s.k![i][1], 'best share first')
    }
  }
  const dungeon = FARM.spots.find((s) => s.n === 'Loose loot: Keys Map 01 Dungeon')!
  assert.deepEqual(dungeon.k, [['Silver Key', 27.5], ['Gold Key', 10], ['Abbott Room Key', 7.5], ["Bishop's Crypt Key", 5]])
  assert.equal(dungeon.u, 1, 'the dungeon key spawns are below ground')
  assert.equal(keysNote(dungeon), "Silver Key 28%, Gold Key 10%, Abbott Room Key 7.5%, Bishop's Crypt Key 5%")
  // The same file without its reference tables: the places are there, no spot claims a key.
  const { refs: _refs, ...bare } = raw('sarlat-farm')
  const plain = atlasFrom(bare, 'sarlat-farm')!
  assert.equal(plain.spots.length, FARM.spots.length)
  assert.equal(plain.spots.some((s) => s.k), false)
  // A spot with a made-up key list is not an atlas.
  assert.equal(isAtlas({ ...FARM, spots: [{ ...dungeon, k: [['Gold Key', 250]] }, ...FARM.spots.filter((s) => s.c === 'location')] }), false)
  assert.equal(isAtlas({ ...FARM, spots: [{ ...dungeon, k: 'gold' }, ...FARM.spots.filter((s) => s.c === 'location')] }), false)
})

real('which key spots are must-checks: a silver, gold or named key at 5% or more, or keys as half the loot', () => {
  const spot = (k: AtlasSpot['k']): AtlasSpot => ({ n: 'Loose loot: X', c: 'container', x: 0.5, y: 0.5, ...(k ? { k } : {}) })
  assert.equal(keyTier(spot(undefined)), null)
  assert.equal(keyTier(spot([['Bronze Key', 11.1]])), 'maybe')
  assert.equal(keyTier(spot([['Bronze Key', 28.1]])), 'maybe')
  assert.equal(keyTier(spot([['Bronze Key', 9.5], ['Silver Key', 1.9]])), 'maybe')
  assert.equal(keyTier(spot([['Undercroft Key', 1]])), 'maybe')
  assert.equal(keyTier(spot([['Undercroft Key', 30]])), 'must')
  assert.equal(keyTier(spot([['Silver Key', 27.5], ['Gold Key', 10]])), 'must')
  assert.equal(keyTier(spot([['Bronze Key', 75], ['Silver Key', 4]])), 'must')
  // On the real maps: the dungeon key spawns, and the one Undercroft Key spot above ground.
  assert.equal(keySpots(FARM, null).filter((c) => c.must).length, 7)
  assert.equal(keySpots(BRIDGE, null).filter((c) => c.must).length, 8)
  assert.equal(keySpots(FOREST, null).filter((c) => c.must).length, 5)
  assert.ok(keySpots(FARM, null).some((c) => c.must && !c.u && /Undercroft Key 30%/.test(c.note)))
})

real('a copy of the positions fetched by an older version gets its key spots from the built-in copy, once', () => {
  const old: Atlas = { ...FARM, fetchedAt: '2026-06-01T00:00:00.000Z', spots: FARM.spots.map(({ k: _k, ...s }) => s) }
  assert.equal(old.spots.some((s) => s.k), false)
  const fixed = withKeySpots(old, FARM)
  assert.equal(fixed.spots.length, old.spots.length, 'onto the same spots, none added')
  assert.equal(fixed.spots.filter((s) => s.k).length, FARM.spots.filter((s) => s.k).length)
  assert.equal(fixed.fetchedAt, old.fetchedAt)
  assert.ok(isAtlas(fixed))
  // One that already says: left alone. Another map's copy: not used.
  assert.equal(withKeySpots(FARM, FOREST), FARM)
  assert.equal(withKeySpots(old, FOREST), old)
  assert.equal(withKeySpots(fixed, FARM), fixed)
  // A key spot the newer copy no longer has is still listed (the built-in spot is added).
  const moved: Atlas = { ...old, spots: old.spots.filter((s) => s.n !== 'Loose loot: Veenstras Swine') }
  assert.equal(withKeySpots(moved, FARM).spots.length, moved.spots.length + 1)
})

real('around a spot: key spawns first, then doors with the key you hold, quest containers, the best containers; ticks move to the end', () => {
  const me = at(FARM, 'The Undercroft')
  const set = checksNear(FARM, me, { book: EMPTY_STASH, checked: [] })
  const musts = set.checks.filter((c) => c.must)
  assert.equal(musts.length, 6, 'every dungeon key spawn in reach')
  assert.deepEqual(set.checks.slice(0, 6).map((c) => c.kind), Array(6).fill('key'))
  for (let i = 1; i < musts.length; i++) assert.ok(musts[i - 1].m <= musts[i].m, 'nearest first')
  for (const c of musts) assert.ok(c.m <= KEY_RADIUS_M && c.u === 1 && /^k:\d\.\d{4},\d\.\d{4}$/.test(c.id))
  assert.equal(set.keysLeft, 6)
  assert.ok(set.checks.filter((c) => !c.must).length <= 6)
  for (const c of set.checks.filter((c) => c.kind !== 'key')) assert.ok(c.m <= CHECK_RADIUS_M, `${c.label} ${c.m}`)
  assert.ok(set.boss, 'a miniboss can spawn in the Undercroft')
  // Ticking one: it goes to the end, the count drops, the id is the same next time.
  const ticked = checksNear(FARM, me, { book: EMPTY_STASH, checked: [musts[0].id] })
  assert.equal(ticked.keysLeft, 5)
  assert.equal(ticked.checks.at(-1)!.id, musts[0].id)
  assert.equal(ticked.checks.at(-1)!.done, true)
  assert.equal(checkSpots(ticked.checks).some((s) => s.x === musts[0].x && s.y === musts[0].y && s.cat === 'key'), false, 'ticked spots are not drawn')
  assert.deepEqual(checkSpots(set.checks).flatMap((s) => (s.step ? [s.step] : [])), [1, 2, 3, 4, 5, 6])

  // In the village: doors say whether you hold the key, and one you carry the key for comes before plain loot.
  const village = at(FARM, 'Sarlat Village')
  const none = checksNear(FARM, village, { book: EMPTY_STASH, checked: [] })
  const door = none.checks.find((c) => c.kind === 'door')!
  assert.match(door.label, /^Bronze Key door/)
  assert.equal(door.note, 'no Bronze Key that I know of')
  const stash = checksNear(FARM, village, { book: setCount(EMPTY_STASH, 'Bronze Key', 2), checked: [] })
  assert.equal(stash.checks.find((c) => c.kind === 'door')!.note, '2 in your stash, none on you')
  const carry = checksNear(FARM, village, { book: addToHaul(EMPTY_STASH, 'Bronze Key', 1), checked: [] })
  const first = carry.checks.filter((c) => !c.must)[0]
  assert.equal(first.kind, 'door')
  assert.equal(first.note, 'you carry 1')
  // The key spawn above ground is within the longer reach from the village.
  assert.ok(none.checks.some((c) => c.must && !c.u && /Undercroft Key/.test(c.note)))

  // Short of flour for a quest: the flour sacks near you are a line, with why.
  const dough = checksNear(FARM, village, { book: markActive(EMPTY_STASH, 'making-dough'), checked: [] })
  const quest = dough.checks.find((c) => c.kind === 'quest')
  assert.ok(quest, 'a quest line')
  assert.match(quest!.note, /^can hold Flour \(48%\): Making Dough needs 10 more$/)
  assert.ok(quest!.count >= 1)
  assert.equal(none.checks.some((c) => c.kind === 'quest'), false)

  // Far from everything: nothing near, and the nearest key spawn is named.
  const corner = { x: 0.02, y: 0.02 }
  const far = checksNear(FARM, corner, { book: EMPTY_STASH, checked: [] })
  assert.equal(far.checks.length, 0)
  assert.ok(far.nextKey && far.nextKey.m > KEY_RADIUS_M)
  assert.match(checkLine(far, 'you', FARM), /^Nothing that stands out within 100 m of you\. The nearest key spawn not checked is \d+ m [a-z-]+, by /)
})

real('the words: what to check, the key round and what the keys open; no banned claims on any map', () => {
  const set = checksNear(FARM, at(FARM, 'The Undercroft'), { book: EMPTY_STASH, checked: [] })
  const line = checkLine(set, 'you', FARM)
  assert.match(line, /^Around you: 6 key spawns to check, the nearest \d+ m [a-z-]+, below ground \(Silver Key 28%, Gold Key 10%, Abbott Room Key 7\.5%, Bishop's Crypt Key 5%\)\. Also: /)
  assert.match(line, /Other players go for the key spots too, so go in ready\. Say "checked the key spot" as you clear each one\.$/)
  const round = keyRound(FARM, null)
  assert.equal(round.spots.length, 7)
  assert.equal(round.done, 0)
  assert.deepEqual(round.places.map((p) => [p.name, p.n, p.under]), [['The Undercroft', 4, true], ['Chapel of the Buried Virgins', 2, true], ["Garnier's Farm", 1, false]])
  assert.deepEqual(round.keys[0], ['Undercroft Key', 30])
  const words = keyRoundLine(FARM, round, null)
  assert.match(words, /^7 key spawns on Sarlat Farm: 4 by The Undercroft \(below ground\), 2 by Chapel of the Buried Virgins \(below ground\), 1 by Garnier's Farm\./)
  assert.match(words, /the Bishop's Crypt Key unlocks the bishop's crypt in the undercroft \(about 1 gold 79 silver of loot on average\)/)
  assert.match(words, /not what is there now\.$/)
  assert.match(keyRoundLine(FARM, round, null, true), /so go in ready\.$/)
  assert.equal(keyUse('Bloodbox Key'), 'unlocks the bloodbox in jacques folly')
  assert.equal(keyUse('Not A Key'), null)
  assert.equal(vaultOf('Gold Key'), null)
  assert.equal(vaultOf('Bloodbox Key')?.name, 'Bloodbox')
  for (const a of Object.values(ALL)) {
    clean(keyRoundLine(a, keyRound(a, null), null))
    for (const loc of a.spots.filter((s) => s.c === 'location')) {
      const s = checksNear(a, loc, { book: EMPTY_STASH, checked: [] })
      clean(checkLine(s, loc.n, a))
      for (const c of s.checks) clean(`${c.label} ${c.note}`)
    }
  }
})

real('asked: what to check here or at a place, where keys spawn, one key; doors, traders and loot runs keep their answers', () => {
  const here = mapAsk('what should I check here', ctx('sarlat-farm', 'The Undercroft'))!
  assert.match(here.text, /^Around you: 6 key spawns to check/)
  assert.equal(here.show!.title, 'Worth checking near you')
  assert.equal(here.show!.spots[0].cat, 'you')
  assert.equal(here.show!.spots.filter((s) => s.cat === 'key' && s.step).length, 6)
  for (const q of ['anything worth looting near me', "what's near me", 'what is good around here', 'check here', 'what to check']) assert.match(mapAsk(q, ctx('sarlat-farm', 'The Undercroft'))?.text ?? '', /^Around you: /, q)
  // A place named: measured from it, and you are not drawn there.
  const place = mapAsk('what should I check at the undercroft', ctx('sarlat-farm', 'Sarlat Village'))!
  assert.match(place.text, /^Around The Undercroft: 6 key spawns to check/)
  assert.equal(place.show!.spots.some((s) => s.cat === 'you'), false)
  // No spot for you: how to give one, and the map's key spawns in short.
  const lost = mapAsk('what should I check here', ctx('sarlat-farm', null))!
  assert.match(lost.text, /^Where are you on Sarlat Farm\?.* On this map: 7 key spawns on Sarlat Farm: /)
  assert.equal(lost.show!.spots.length, 7)

  const keys = mapAsk('where do keys spawn', ctx('jacques-bridge', null))!
  assert.match(keys.text, /^8 key spawns on Jacques Bridge: /)
  assert.match(keys.text, /Bloodbox Key unlocks the bloodbox in jacques folly/)
  assert.equal(keys.show!.spots.length, 8)
  for (const q of ['key spots', 'where are the key spawns', 'dungeon keys', 'where can I find keys']) assert.match(mapAsk(q, ctx('jacques-bridge', null))?.text ?? '', /^8 key spawns on Jacques Bridge/, q)
  const gold = mapAsk('where can I find a gold key', ctx('sombre-forest', 'The Pit'))!
  assert.match(gold.text, /^Gold Key on Sombre Forest: 5 spots can hold it, the nearest \d+ m [a-z-]+, below ground: Silver Key 50%/)
  assert.equal(gold.show!.title, 'Gold Key: where it can spawn')
  const tithe = mapAsk("where is the ambrose's tithe key", ctx('sombre-forest', null))!
  assert.match(tithe.text, /^Ambrose's Tithe Key on Sombre Forest: 5 spots can hold it/)
  for (const a of [here, place, lost, keys, gold, tithe]) clean(a.text)

  // One key: the containers it also comes from are drawn with its spawns.
  const bronze = mapAsk('where can I find a bronze key', ctx('sarlat-farm', 'Sarlat Village'))!
  assert.match(bronze.text, /^Bronze Key on Sarlat Farm: \d+ spots can hold it.* Also: Containers: .* of those containers are on the map too\)\./)
  assert.ok(bronze.show!.spots.filter((s) => s.cat === 'container').length > 0)
  // A copy of the map with no key data: the older answers still serve (no "key spawns" line is made up).
  const bare: Atlas = { ...FARM, spots: FARM.spots.map(({ k: _k, ...s }) => s) }
  for (const q of ['where do keys spawn', 'where can I find a gold key']) assert.doesNotMatch(mapAsk(q, { ...ctx('sarlat-farm', null), atlases: { 'sarlat-farm': bare } })?.text ?? '', /key spawns? on|spots? can hold it/, q)
  assert.match(mapAsk('what should I check here', { ...ctx('sarlat-farm', 'Sarlat Village'), atlases: { 'sarlat-farm': bare } })!.text, /^Around you: (?!.*key spawn)/)

  // Not taken over: doors, what a key is for, who sells them, a loot run.
  assert.match(mapAsk('where is the bronze key door', ctx('sarlat-farm', null))!.text, /^12 bronze key doors on Sarlat Farm/)
  assert.equal(mapAsk('who sells keys', ctx('sarlat-farm', null)), null)
  assert.doesNotMatch(mapAsk('what does the gold key open', ctx('sarlat-farm', null))?.text ?? '', /key spawns? on/)
  assert.match(mapAsk('where should I loot', ctx('sarlat-farm', 'Sarlat Village'))!.text, /^Loot run from /)
})

real('said: "checked the key spot" ticks the nearest one not ticked; a place can be named; "looted the mill" is still a place', () => {
  const c0 = ctx('sarlat-farm', 'The Undercroft')
  const first = mapSaid('checked the key spot', c0)!
  assert.match(first.text, /^Ticked: the key spawn .* \(1 of 7 on Sarlat Farm\)\. Next key spawn: \d+ m [a-z-]+, below ground\.$/)
  assert.equal(first.checked!.length, 1)
  assert.equal(first.checked![0], keyToTick(FARM, c0.me!, [])!.id)
  const second = mapSaid('key spot checked', { ...c0, checked: first.checked })!
  assert.equal(second.checked!.length, 2)
  assert.notEqual(second.checked![1], first.checked![0])
  for (const q of ['no key here', "i've checked the key spawn", 'cleared the key room', 'checked the keys']) assert.equal(mapSaid(q, c0)?.checked?.length, 1, q)
  // By place, with no spot for you.
  assert.match(mapSaid('checked the key spot at the undercroft', ctx('sarlat-farm', null))!.text, /^Ticked: the key spawn/)
  assert.match(mapSaid('checked the key spot', ctx('sarlat-farm', null))!.text, /^Which key spot\?/)
  // Every one in reach ticked: says so, changes nothing.
  const all = keySpots(FARM, c0.me, []).filter((c) => c.must).map((c) => c.id)
  const done = mapSaid('checked the key spot', { ...c0, checked: all })!
  assert.match(done.text, /^No key spawn left to tick/)
  assert.equal(done.checked, undefined)
  // The last one: the round is complete.
  assert.match(mapSaid('checked the key spot', { ...c0, checked: all.slice(1) })!.text, /That is every key spawn on this map\.$/)
  // A place is still a place.
  const mill = mapSaid('looted the mill', c0)!
  assert.ok(mill.visited?.length === 1 && mill.checked === undefined)
  // Ticks show in the answers.
  assert.match(mapAsk('where do keys spawn', { ...c0, checked: first.checked })!.text, /Checked this raid: 1 of 7\./)
  assert.match(mapAsk('what should I check here', { ...c0, checked: first.checked })!.text, /^Around you: 5 key spawns to check/)
})

real('the AI\'s tool: check_here around the player, at a place, the key spawns, one key; a key spawn ticked through raid_update', () => {
  const recorded: string[][] = []
  const env = (c: MapCtx): HungerToolEnv => ({ ctx: c, held: null, local: () => null, setStash: () => {}, record: (a) => void (a.checked && recorded.push([...a.checked])) })
  const c0 = ctx('sarlat-farm', 'The Undercroft')
  const tool = HUNGER_TOOLS.find((t) => t.name === 'check_here')!
  assert.ok(tool && tool.description.length < 600)
  assert.match(HUNGER_SYSTEM, /check_here \{\}/)
  assert.match(HUNGER_SYSTEM, /"kind":"key_checked"/)
  const here = runHungerTool('check_here', {}, env(c0))
  assert.match(here.text, /^Around you: 6 key spawns to check/)
  assert.equal(here.card?.type, 'hmap')
  assert.match(runHungerTool('check_here', { where: 'Sarlat Village' }, env(c0)).text, /^Around Sarlat Village: /)
  assert.match(runHungerTool('check_here', { keys_only: true }, env(c0)).text, /^7 key spawns on Sarlat Farm/)
  assert.match(runHungerTool('check_here', { key: 'Gold Key' }, env(c0)).text, /^Gold Key on Sarlat Farm: 6 spots can hold it/)
  assert.match(runHungerTool('check_here', { key: 'gold' }, env(c0)).text, /^Gold Key on Sarlat Farm/)
  assert.equal(runHungerTool('check_here', { key: 'Bloodbox Key' }, env(c0)).text, 'The map data shows no spot for the Bloodbox Key on Sarlat Farm. It can spawn on Jacques Bridge (4 spots).')
  assert.match(runHungerTool('check_here', {}, env({ ...c0, atlases: {} })).text, /place positions .* not on this PC/)
  const tick = runHungerTool('raid_update', { kind: 'key_checked', where: 'here' }, env(c0))
  assert.match(tick.text, /^Ticked: the key spawn/)
  assert.equal(recorded.length, 1)
  assert.equal(tick.ctx!.checked!.length, 1)
  assert.match(runHungerTool('raid_update', { kind: 'key_checked', where: 'the undercroft' }, env({ ...c0, me: null })).text, /^Ticked: /)
  assert.equal(JSON.parse(runHungerTool('player_state', {}, env({ ...c0, checked: tick.ctx!.checked })).text).keySpawnsChecked, '1 of 7')
})

// A made-up map (not the fan atlas's data), so this runs on any checkout: two key spawns below ground about
// 135 m and 140 m south-east of Deadcliff Camp, and a chest where a bronze key is a small part of the loot.
const KEYS: AtlasSpot['k'] = [['Silver Key', 50], ['Gold Key', 10]]
const MADE: Atlas = {
  ...MADE_UP,
  spots: [
    ...MADE_UP.spots,
    { n: 'Loose loot: Keys Dungeon', c: 'container', x: 0.62, y: 0.62, u: 1, k: KEYS },
    { n: 'Loose loot: Keys Dungeon', c: 'container', x: 0.63, y: 0.615, u: 1, k: KEYS },
    { n: 'Small Chest', c: 'container', x: 0.3, y: 0.3, k: [['Bronze Key', 11]] },
    { n: 'Reinforced Ranged Weapon Chest', c: 'container', x: 0.712, y: 0.702 },
  ],
}

test('on a made-up map: keys read from loot tables, must-checks first, ticked by voice, asked and answered', () => {
  // Which spots are must-checks.
  const spot = (k: AtlasSpot['k']): AtlasSpot => ({ n: 'Loose loot: X', c: 'container', x: 0.5, y: 0.5, ...(k ? { k } : {}) })
  assert.equal(keyTier(spot(undefined)), null)
  assert.equal(keyTier(spot([['Bronze Key', 28.1]])), 'maybe')
  assert.equal(keyTier(spot([['Undercroft Key', 30]])), 'must')
  assert.equal(keyTier(spot([['Bronze Key', 75], ['Silver Key', 4]])), 'must')
  assert.ok(isAtlas(MADE))
  assert.equal(keySpots(MADE, null).filter((c) => c.must).length, 2)
  assert.equal(keySpots(MADE, null).filter((c) => !c.must).length, 1)

  // The site's file form: a kind whose loot table holds keys gives its markers the keys, best share first.
  const per = 4096 / (1350 * 100)
  const file = {
    slug: 'sombre-forest',
    name: 'Sombre Forest',
    image_size: [4096, 4096],
    transform: { x_px: [per, 0, 0], y_px: [0, per, 0] },
    kinds: [
      { cat: 'location', sub: 'Deadcliff Camp', name: 'Deadcliff Camp', ref: null },
      { cat: 'container', sub: 'loot_node', name: 'Loose loot: Keys Dungeon', ref: { kind: 'loot_table', id: 'T1' } },
      { cat: 'container', sub: 'loot_node', name: 'Loose loot: Coins', ref: { kind: 'loot_table', id: 'T2' } },
    ],
    markers: [
      ['m0', 0, 0.55 * 4096, 0.55 * 4096, 0],
      ['k0', 1, 0.62 * 4096, 0.62 * 4096, 1],
      ['c0', 2, 0.5 * 4096, 0.5 * 4096, 0],
    ],
    refs: {
      items: { ID_Key_Silver: { name: 'Silver Key' }, ID_Key_Gold: { name: 'Gold Key' }, ID_Money_Copper: { name: 'Copper' } },
      loot_tables: {
        T1: { name: 'Keys', entries: [{ item: 'ID_Key_Gold', share: 0.1 }, { item: 'ID_Money_Copper', share: 0.4 }, { item: 'ID_Key_Silver', share: 0.5 }] },
        T2: { name: 'Coins', entries: [{ item: 'ID_Money_Copper', share: 1 }] },
      },
    },
  }
  const read = atlasFrom(file, 'sombre-forest', new Date('2026-01-01T00:00:00Z'))!
  const keyed = read.spots.filter((s) => s.k)
  assert.equal(keyed.length, 1)
  assert.deepEqual(keyed[0].k, KEYS)
  assert.equal(keyed[0].u, 1)
  assert.equal(keysNote(keyed[0]), 'Silver Key 50%, Gold Key 10%')

  // Around Deadcliff Camp: the two key spawns lead the list, nearest first, each with distance and direction.
  const me = at(MADE, 'Deadcliff Camp')
  const set = checksNear(MADE, me, { book: EMPTY_STASH, checked: [] })
  assert.deepEqual(set.checks.slice(0, 2).map((c) => [c.kind, c.must, c.dir, c.u]), [['key', true, 'south-east', 1], ['key', true, 'south-east', 1]])
  assert.ok(set.checks[0].m > 125 && set.checks[0].m < set.checks[1].m && set.checks[1].m < 145)
  assert.equal(set.keysLeft, 2)
  const line = checkLine(set, 'you', MADE)
  assert.match(line, /^Around you: 2 key spawns to check, the nearest 13\d m south-east, below ground \(Silver Key 50%, Gold Key 10%\)/)
  assert.ok(line.includes('Other players go for the key spots too, so go in ready.'))
  clean(line)
  assert.equal(checkSpots(set.checks).filter((s) => s.cat === 'key' && s.step).length, 2)

  // Said and asked.
  const c0: MapCtx = { map: 'sombre-forest', atlases: { 'sombre-forest': MADE }, me, book: EMPTY_STASH, sightings: [], minutesIn: 4, minutesLeft: 21, party: 1, active: [], visited: [], checked: [], route: null, objective: null }
  const first = mapSaid('checked the key spot', c0)!
  assert.match(first.text, /^Ticked: the key spawn .* \(1 of 2 on Sombre Forest\)\. Next key spawn: 15 m north-east, below ground\.$/, 'measured from the spot just checked')
  assert.deepEqual(first.checked, [set.checks[0].id])
  const second = mapSaid('no key here', { ...c0, checked: first.checked })!
  assert.match(second.text, /\(2 of 2 on Sombre Forest\)\. That is every key spawn on this map\.$/)
  assert.equal(second.checked!.length, 2)
  const after = checksNear(MADE, me, { book: EMPTY_STASH, checked: second.checked! })
  assert.equal(after.keysLeft, 0)
  assert.equal(after.checks.filter((c) => c.kind === 'key').every((c) => c.done), true)
  const here = mapAsk('what should I check here', { ...c0, checked: first.checked })!
  assert.match(here.text, /^Around you: a key spawn to check 1[34]\d m south-east, below ground/)
  const where = mapAsk('where do keys spawn', c0)!
  assert.match(where.text, /^2 key spawns on Sombre Forest: 2 by Deadcliff Camp \(below ground\)\. They can hold: Silver Key \(up to 50%\), Gold Key \(up to 10%\)\./)
  clean(where.text)
  const round = keyRound(MADE, me, first.checked)
  assert.deepEqual([round.spots.length, round.done, round.maybe], [2, 1, 1])
  clean(keyRoundLine(MADE, round, me))
})

test('the view: kinds switched on or off, how far it looks, ticked lines, and the marks for the map', () => {
  // A saved view read back: junk is the default, a part is filled in, unknown kinds are dropped.
  assert.deepEqual(readCheckView(null), DEFAULT_CHECK_VIEW)
  assert.deepEqual(readCheckView('keys'), DEFAULT_CHECK_VIEW)
  assert.deepEqual(readCheckView({ show: ['loot', 'key', 'gold'], reach: 'far', onMap: true }), { show: ['key', 'loot'], reach: 'near', onMap: true, ticked: true })
  assert.deepEqual(readCheckView({ show: [], reach: 'map', ticked: false }), { show: [], reach: 'map', onMap: false, ticked: false })
  assert.deepEqual(DEFAULT_CHECK_VIEW.show, CHECK_FILTERS.map((f) => f.id))

  const me = at(MADE, 'Deadcliff Camp')
  const opts = { book: EMPTY_STASH, checked: [] as string[] }
  // The default view near you is the short list.
  const plain = viewChecks(MADE, me, opts, DEFAULT_CHECK_VIEW)
  assert.deepEqual(plain.checks.map((c) => c.id), checksNear(MADE, me, opts).checks.map((c) => c.id))
  assert.equal(plain.located, true)
  assert.equal(plain.reach, 'near')
  assert.equal(plain.counts.key, 2)
  assert.equal(plain.hidden, 0)

  // Only key spawns: the two must-checks, and the count of what the toggles hide.
  const keys = viewChecks(MADE, me, opts, { ...DEFAULT_CHECK_VIEW, show: ['key'] })
  assert.deepEqual(keys.checks.map((c) => filterOf(c)), ['key', 'key'])
  assert.deepEqual(keys.counts, plain.counts, 'the counts are of what is in reach, shown or not')
  assert.equal(keys.hidden, Object.values(plain.counts).reduce((a, b) => a + b, 0) - 2)
  assert.equal(viewChecks(MADE, me, opts, { ...DEFAULT_CHECK_VIEW, show: [] }).checks.length, 0)

  // Further out: the whole map has the doors, the small-chance key and every good container, with no cap.
  const map = viewChecks(MADE, me, opts, { ...DEFAULT_CHECK_VIEW, reach: 'map' })
  assert.equal(map.counts.door, 2)
  assert.equal(map.counts.maybe, 1)
  assert.equal(plain.counts.door, 0, 'no door within 100 m of the camp')
  assert.ok(map.checks.length > plain.checks.length)
  assert.equal(map.boss, null, 'a miniboss somewhere on the map is not "here"')
  const wide = viewChecks(MADE, me, opts, { ...DEFAULT_CHECK_VIEW, reach: 'wide' })
  assert.ok(wide.checks.length >= plain.checks.length && wide.checks.length <= map.checks.length)
  for (const c of wide.checks) assert.ok(c.m <= (c.must ? 400 : 250), `${c.label} ${c.m}`)

  // No spot known: the whole map, measured from its middle, and said so.
  const blind = viewChecks(MADE, null, opts, { ...DEFAULT_CHECK_VIEW, show: ['key', 'door'] })
  assert.equal(blind.located, false)
  assert.equal(blind.reach, 'map')
  assert.deepEqual(blind.checks.map((c) => c.kind).sort(), ['door', 'door', 'key', 'key'])

  // Ticked lines: last in the list, or out of it.
  const one = [plain.checks[0].id]
  const kept = viewChecks(MADE, me, { ...opts, checked: one }, { ...DEFAULT_CHECK_VIEW, show: ['key'] })
  assert.deepEqual(kept.checks.map((c) => c.done), [false, true])
  const gone = viewChecks(MADE, me, { ...opts, checked: one }, { ...DEFAULT_CHECK_VIEW, show: ['key'], ticked: false })
  assert.deepEqual(gone.checks.map((c) => c.done), [false])

  // On the map: a mark per spot (two chests are two marks), must-checks still to do are numbered, ticked ones flagged.
  const mill = viewChecks(MADE, at(MADE, 'Black Wood Mill'), { ...opts, checked: one }, { ...DEFAULT_CHECK_VIEW, reach: 'wide' })
  const marks = checkMarks(mill.checks)
  const crates = mill.checks.find((c) => /weapon chests/i.test(c.label))
  assert.ok(crates && crates.count === 2 && crates.spots?.length === 2, 'two chests, one line')
  assert.equal(marks.filter((m) => /weapon chests/i.test(m.label)).length, 2)
  assert.deepEqual(marks.filter((m) => m.kind === 'key').map((m) => [m.done, m.step ?? 0]).sort(), [[false, 1], [true, 0]])
  assert.deepEqual(marks.filter((m) => /weapon chests/i.test(m.label)).map((m) => !!m.quiet), [false, true], 'the nearest of a line carries its name')
  assert.equal(new Set(marks.map((m) => m.id)).size, marks.length, 'every mark has its own id')
  assert.equal(checkMarks(mill.checks, 3).length, 3)
})

test('the view by voice and through the AI: only, hide, show again, the map, the reach; other words are left alone', () => {
  const v0 = DEFAULT_CHECK_VIEW
  const say = (q: string, v: CheckView = v0) => viewSaid(q, v)
  assert.deepEqual(say('only show keys')!.view.show, ['key'])
  assert.deepEqual(say('Just show me key spawns and vaults.')!.view.show, ['key', 'vault'])
  assert.deepEqual(say('show only locked doors')!.view.show, ['door'])
  assert.deepEqual(say('hide loot')!.view.show, ['key', 'maybe', 'vault', 'door', 'quest'])
  assert.deepEqual(say('hide the doors and loot from the check list')!.view.show, ['key', 'maybe', 'vault', 'quest'])
  assert.deepEqual(say('hide small-chance keys')!.view.show, ['key', 'vault', 'door', 'quest', 'loot'])
  assert.deepEqual(say('show doors too', { ...v0, show: ['key'] })!.view.show, ['key', 'door'])
  assert.deepEqual(say('show quest items again', { ...v0, show: ['key'] })!.view.show, ['key', 'quest'])
  assert.deepEqual(say('show everything to check', { ...v0, show: ['key'], ticked: false })!.view, v0)
  assert.equal(say('checks on the map')!.view.onMap, true)
  assert.equal(say('keep the check list on my map')!.view.onMap, true)
  assert.equal(say('take the checks off the map', { ...v0, onMap: true })!.view.onMap, false)
  assert.equal(say('check the whole map')!.view.reach, 'map')
  assert.equal(say('check wider')!.view.reach, 'wide')
  assert.equal(say('near me only', { ...v0, reach: 'map' })!.view.reach, 'near')
  assert.equal(say('hide ticked')!.view.ticked, false)
  assert.equal(say('show ticked', { ...v0, ticked: false })!.view.ticked, true)
  for (const r of [say('only show keys')!, say('hide loot')!, say('checks on the map')!, say('check the whole map')!]) clean(r.text)
  // Words for other things keep their own answers.
  for (const q of ['checked the key spot', 'no key here', 'where do keys spawn', 'show me the doors', 'where are the locked doors', 'hide map', 'clear the map', 'looted the mill', 'what should I check here', 'check near me', 'show bosses', 'only show keys on the moon']) assert.equal(say(q), null, q)

  assert.equal(viewLine(v0), 'The check list shows everything, near you (100 m; key spawns 200 m).')
  assert.equal(viewLine({ show: ['key', 'vault'], reach: 'map', onMap: true, ticked: false }), 'The check list shows key spawns and vaults, across the whole map, kept on your map, without the ticked lines.')
  clean(viewLine({ ...v0, show: [] }))

  // Said in the Companion: the view comes back for the app to keep, and the list's answer follows it.
  const me = at(MADE, 'Deadcliff Camp')
  const c0: MapCtx = { map: 'sombre-forest', atlases: { 'sombre-forest': MADE }, me, book: EMPTY_STASH, sightings: [], minutesIn: 4, minutesLeft: 21, party: 1, active: [], visited: [], checked: [], route: null, objective: null }
  const only = mapSaid('only show keys', c0)!
  assert.deepEqual(only.view!.show, ['key'])
  assert.equal(only.show, null)
  const mill = { ...c0, me: at(MADE, 'Black Wood Mill') }
  const all = mapAsk('what should I check here', mill)!
  const keysOnly = mapAsk('what should I check here', { ...mill, view: only.view })!
  assert.match(all.text, /Also: /)
  assert.doesNotMatch(keysOnly.text, /Also: /)
  assert.match(keysOnly.text, /^Around you: 2 key spawns to check.* more lines? (?:is|are) hidden by your toggles/)
  assert.match(mapAsk('what should I check here', { ...c0, view: { ...v0, reach: 'map' } })!.text, /^Across the map from you: 2 key spawns to check/)
  // A place named is listed in full, whatever the toggles say.
  assert.match(mapAsk('what should I check at Black Wood Mill', { ...c0, view: only.view })!.text, /^Around Black Wood Mill: .*Also: /)

  // The AI's tool.
  const tool = HUNGER_TOOLS.find((t) => t.name === 'check_view')!
  assert.ok(tool && tool.description.length < 600)
  assert.match(HUNGER_SYSTEM, /check_view \{"only":\["key"\]\}/)
  const views: CheckView[] = []
  const env = (c: MapCtx): HungerToolEnv => ({ ctx: c, held: null, local: () => null, setStash: () => {}, record: (a) => void (a.view && views.push(a.view)) })
  const t1 = runHungerTool('check_view', { only: ['key', 'vault'], on_map: true }, env(c0))
  assert.equal(t1.text, 'The check list shows key spawns and vaults, near you (100 m; key spawns 200 m), kept on your map.')
  assert.deepEqual(views[0], { show: ['key', 'vault'], reach: 'near', onMap: true, ticked: true })
  const t2 = runHungerTool('check_view', { hide: ['vault'], show: ['door'], reach: 'map', nonsense: 1, only: 'keys' }, env(t1.ctx!))
  assert.deepEqual(views[1], { show: ['key', 'door'], reach: 'map', onMap: true, ticked: true })
  assert.equal(JSON.parse(runHungerTool('player_state', {}, env(t2.ctx!)).text).checkList, 'The check list shows key spawns and locked doors, across the whole map, kept on your map.')
})
