import assert from 'node:assert/strict'
import { test } from 'node:test'
import { LEVEL_MARKS, levelAskIn, levelAskLine, levelMarksOf, levelPins, levelSummary, withLevelMark } from '../src/core/hunger/levelMarks.ts'
import { levelOf } from '../src/core/hunger/atlas.ts'
import { isMarkerStyle, makePin, MAX_MARKER_STYLES, pinCode, readPinCodeFull, type MarkerStyle } from '../src/core/pins.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'

const pit2 = levelOf('the-pit-ii')!
const at = 1_765_000_000_000
const mark = (map: string, style: string, label: string, x = 0.4, y = 0.5) => makePin('hunger', map, x, y, 'note', label, at, { style })

test('the level set: valid marker types with fixed ids, added one at a time, a changed one kept', () => {
  for (const t of LEVEL_MARKS) assert.ok(isMarkerStyle({ id: t.id, name: t.name, glyph: t.glyph, colour: t.colour }), t.id)
  const mine: MarkerStyle[] = [{ id: 'mk-lvldown', name: 'Down the hole', glyph: '⇩', colour: '#000000' }]
  assert.equal(withLevelMark(mine, 'mk-lvldown'), mine, 'one they changed stays as it is')
  const added = withLevelMark(mine, 'mk-lvlkey')!
  assert.deepEqual(added.map((s) => s.id), ['mk-lvldown', 'mk-lvlkey'])
  assert.equal(withLevelMark(mine, 'mk-nope'), null)
  const full = Array.from({ length: MAX_MARKER_STYLES }, (_, i) => ({ id: `mk-x${i}`, name: `X${i}`, glyph: '★', colour: '#ffffff' }))
  assert.equal(withLevelMark(full, 'mk-lvlup'), null, 'a full list takes no more')
})

test('what a question on a level asks: a mark to place, marks to show, or nothing', () => {
  assert.deepEqual(levelAskIn('where is the way down')?.types.map((t) => t.id), ['mk-lvldown'])
  assert.equal(levelAskIn('where is the way down')?.act, 'show')
  assert.deepEqual(levelAskIn("where's the exit")?.types.map((t) => t.id), ['mk-lvlup'])
  assert.deepEqual(levelAskIn('where are the stairs')?.types.map((t) => t.id), ['mk-lvlup', 'mk-lvldown'])
  assert.deepEqual(levelAskIn('key room?')?.types.map((t) => t.id), ['mk-lvlkey'])
  assert.equal(levelAskIn('mark the boss room')?.act, 'place')
  assert.deepEqual(levelAskIn('mark the boss room')?.types.map((t) => t.id), ['mk-lvlboss'])
  assert.equal(levelAskIn('how much health does the boss have'), null, 'a knowledge question about a boss is not about the map')
  assert.equal(levelAskIn('where can I find flour'), null)
})

test('the answer from your own marks, and what is marked on a level', () => {
  const pins = [mark('the-pit-ii', 'mk-lvldown', 'Way down'), mark('the-pit-ii', 'mk-lvldown', 'Hole by the altar', 0.7), mark('the-pit-ii', 'mk-lvlkey', 'Key room'), mark('the-pit-i', 'mk-lvldown', 'Way down'), makePin('hunger', 'the-pit-ii', 0.2, 0.2, 'chest', 'Chest', at)]
  const down = LEVEL_MARKS.filter((t) => t.id === 'mk-lvldown')
  const found = levelMarksOf(pins, 'the-pit-ii', down)
  assert.equal(found.length, 2, 'only this level')
  assert.equal(levelAskLine(pit2, down, found), 'On The Pit II: 2 ways down marked (Hole by the altar). Shown on the map.')
  const boss = LEVEL_MARKS.filter((t) => t.id === 'mk-lvlboss')
  assert.match(levelAskLine(pit2, boss, levelMarksOf(pins, 'the-pit-ii', boss)), /^No boss room marked on The Pit II yet\./)
  // A boss pinned as the built-in kind counts as a boss room.
  const old = [makePin('hunger', 'the-pit-ii', 0.5, 0.5, 'boss', 'Pitchskin', at)]
  assert.equal(levelMarksOf(old, 'the-pit-ii', boss).length, 1)
  assert.equal(levelSummary(pins, 'the-pit-ii'), '2 ways down, 1 key room and 1 other mark')
  assert.equal(levelSummary(pins, 'the-pit-iv'), '')
  for (const line of [levelAskLine(pit2, down, found), levelAskLine(pit2, boss, []), levelAskLine(pit2, LEVEL_MARKS.slice(0, 2), [])]) {
    assert.ok(!BANNED_CLAIMS.test(line), line)
  }
})

test('every level under a map in one squad code, with the level types, landing on the right levels', () => {
  const styles = LEVEL_MARKS.map(({ id, name, glyph, colour }) => ({ id, name, glyph, colour }))
  const pins = [mark('the-pit-ii', 'mk-lvldown', 'Way down'), mark('first-cave-location', 'mk-lvlup', 'Way up'), mark('undercroft-i', 'mk-lvlkey', 'Key room'), makePin('hunger', 'sombre-forest', 0.5, 0.5, 'chest', 'Chest', at)]
  const under = levelPins(pins, 'sombre-forest')
  assert.equal(under.pins.length, 2, 'the Pit and the cave, not Undercroft or the surface')
  assert.equal(under.levels, 2)
  const got = readPinCodeFull(pinCode(under.pins, styles), at + 1000)
  assert.ok(got)
  assert.deepEqual(got.pins.map((p) => p.map).sort(), ['first-cave-location', 'the-pit-ii'])
  assert.deepEqual(got.styles.map((s) => s.id).sort(), ['mk-lvldown', 'mk-lvlup'])
})
