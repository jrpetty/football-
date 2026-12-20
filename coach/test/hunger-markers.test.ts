// HUNGER map markers of the player's own: marker types (name, symbol, colour) kept in the pins file, pins that
// use them, and squad codes that carry them (older codes still read).

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { glyphOk, inkOn, isMarkerStyle, isPin, isPinBook, makeMarkerStyle, makePin, pinCode, pinLook, pinsLine, readPinCode, readPinCodeFull, type MarkerStyle } from '../src/core/pins.ts'

const NOW = Date.parse('2026-12-10T18:00:00Z')

test('a marker type needs a name, a symbol of one or two characters and a colour', () => {
  const s = makeMarkerStyle('  Sniper spot  ', '★', '#FF5D5D', NOW)
  assert.ok(s)
  assert.match(s.id, /^mk-[a-z0-9]+$/)
  assert.equal(s.name, 'Sniper spot')
  assert.equal(s.colour, '#ff5d5d', 'kept in lower case')
  assert.equal(makeMarkerStyle('', '★', '#ff5d5d', NOW), null, 'no name')
  assert.equal(makeMarkerStyle('Stash', '', '#ff5d5d', NOW), null, 'no symbol')
  assert.equal(makeMarkerStyle('Stash', 'ABCDE', '#ff5d5d', NOW), null, 'a word is not a symbol')
  assert.equal(makeMarkerStyle('Stash', '★', 'red', NOW), null, 'a colour is #rrggbb')
  assert.equal(makeMarkerStyle('x'.repeat(41), '★', '#ff5d5d', NOW)?.name.length, 40, 'a long name is cut to 40')
  for (const ok of ['★', 'K', '$', '🏹', '⚔️', 'AB']) assert.ok(glyphOk(ok), ok)
  for (const bad of ['', ' ', '<', 'a&', '\u0007', 'ABCDE']) assert.ok(!glyphOk(bad), JSON.stringify(bad))
  assert.ok(!isMarkerStyle({ id: '../x', name: 'a', glyph: 'a', colour: '#000000' }), 'ids are checked')
})

test('the pins file keeps marker types and the pins that use them; a bad one is refused', () => {
  const s = makeMarkerStyle('Hidden stash', '⌂', '#5ee08a', NOW)!
  const pin = makePin('hunger', 'sombre-forest', 0.4, 0.5, 'note', 'Under the bridge', NOW, { style: s.id, space: 'atlas' })
  assert.equal(pin.style, s.id)
  assert.ok(isPin(pin))
  assert.ok(isPinBook({ version: 1, pins: [pin], styles: [s] }))
  assert.ok(isPinBook({ version: 1, pins: [] }), 'a file from before marker types still reads')
  assert.ok(!isPinBook({ version: 1, pins: [], styles: [{ ...s, colour: 'green' }] }))
  assert.ok(!isPinBook({ version: 1, pins: [], styles: Array.from({ length: 61 }, (_, i) => ({ ...s, id: `mk-${i}` })) }), 'at most 60 types')
  assert.ok(!isPin({ ...pin, style: 'not an id' }))
})

test('a pin shows its marker type, or its kind when the type is gone', () => {
  const s = makeMarkerStyle('Sniper spot', '★', '#ff5d5d', NOW)!
  const pin = makePin('hunger', 'sarlat-farm', 0.2, 0.3, 'note', 'Roof of the mill', NOW, { style: s.id })
  assert.deepEqual(pinLook(pin, [s]), { glyph: '★', name: 'Sniper spot', colour: '#ff5d5d', sighting: false })
  assert.deepEqual(pinLook(pin, []), { glyph: 'N', name: 'Note', colour: null, sighting: false })
  const shots = makePin('hunger', 'sarlat-farm', 0.2, 0.3, 'shots', 'Shots heard', NOW)
  assert.equal(pinLook(shots, [s]).sighting, true)
  assert.equal(inkOn('#f5e04f'), '#0b0d10', 'dark writing on yellow')
  assert.equal(inkOn('#1b2a6b'), '#ffffff', 'light writing on navy')
  const line = pinsLine([pin, makePin('hunger', 'sarlat-farm', 0.5, 0.5, 'note', 'Chimney', NOW, { style: s.id }), makePin('hunger', 'sarlat-farm', 0.1, 0.1, 'chest', 'Chest', NOW)], 'Sarlat Farm', NOW, [s])
  assert.match(line, /2 sniper spots/)
  assert.match(line, /1 chest/)
})

test('a squad code carries the marker types its pins use; an older code still reads', () => {
  const sniper = makeMarkerStyle('Sniper spot', '★', '#ff5d5d', NOW)!
  const unused: MarkerStyle = { ...makeMarkerStyle('Unused', '?', '#d0d4da', NOW + 1)!, id: 'mk-unused' }
  const pins = [makePin('hunger', 'sarlat-farm', 0.25, 0.75, 'note', 'Roof of the mill', NOW, { style: sniper.id, space: 'atlas' }), makePin('hunger', 'the-pit-ii', 0.5, 0.5, 'chest', 'Chest room', NOW)]
  const code = pinCode(pins, [sniper, unused])
  const got = readPinCodeFull(code, NOW)
  assert.ok(got)
  assert.equal(got.pins.length, 2)
  assert.equal(got.pins[0].style, sniper.id)
  assert.equal(got.pins[0].space, 'atlas')
  assert.deepEqual(got.styles, [sniper], 'only the types the pins use')
  assert.equal(got.pins[1].style, undefined)
  assert.equal(readPinCode(code, NOW)?.length, 2)
  // A code from before marker types: ten fields a row.
  const old = `SLPINS1:${Buffer.from(JSON.stringify([['hunger', 'sarlat-farm', 2500, 7500, 'loot', 'Good loot', NOW, '', [], 0]])).toString('base64')}`
  const read = readPinCodeFull(old, NOW)
  assert.equal(read?.pins.length, 1)
  assert.deepEqual(read?.styles, [])
  // A broken type in a code: the pin still comes, without it.
  const bad = `SLPINS1:${Buffer.from(JSON.stringify([['hunger', 'sarlat-farm', 2500, 7500, 'note', 'X', NOW, '', [], 0, ['mk-x', 'X', '<script>', '#ff0000']]])).toString('base64')}`
  const b = readPinCodeFull(bad, NOW)
  assert.equal(b?.pins.length, 1)
  assert.equal(b?.pins[0].style, undefined)
  assert.deepEqual(b?.styles, [])
})
