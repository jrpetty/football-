// HUNGER: the stash read by itself on this PC: the grid found, stack counts read, only what is certain taken, and
// nothing lowered while something covers a slot. Then the same through the worker, with no AI connected.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { iconPrint, itemIn, type CellRead } from '../src/core/hunger/iconMatch.ts'
import { readCount } from '../src/core/hunger/stackCount.ts'
import { StashEye, takeFrom } from '../src/core/hunger/stashEye.ts'
import { findGrid } from '../src/core/hunger/stashGrid.ts'
import { PipelineHost } from '../src/worker/host.ts'
import type { FromWorker } from '../src/worker/protocol.ts'
import { barFrame } from './hungerBar.ts'
import { GRID, PICTURES, pictureOf, stashFrame, type StashSlot } from './hungerStash.ts'
import { builtInProfile } from '../src/profiles/index.ts'
import { policyFor, settings } from './helpers.ts'

const hunger = builtInProfile('hunger')
const prints = Object.entries(PICTURES).map(([name, s]) => iconPrint(pictureOf(s), [name]))
const s = (name: string, count = 1): StashSlot => ({ shape: PICTURES[name]!, count })
const SLOTS = [s('Flour', 20), s('Grey Ham', 6), s('Bezoar'), s('Flour', 13), s('Crude Ampoule', 30), s('Brown Betty'), s('Ambrosia', 4), null, s('Bezoar', 7), s('Grey Ham', 5), s('Brown Betty'), s('Ambrosia', 28), s('Crude Ampoule', 9), s('Flour', 15)]
const TOTALS = { Ambrosia: 32, Bezoar: 8, 'Brown Betty': 2, 'Crude Ampoule': 39, Flour: 48, 'Grey Ham': 11 }
const asRecord = (xs: readonly { item: string; count: number }[]) => Object.fromEntries(xs.map((x) => [x.item, x.count]))

test('the grid is found where it is, at different screen sizes, and not on play or an empty screen', () => {
  for (const h of [1080, 900, 768]) {
    const g = findGrid(stashFrame({ h, slots: SLOTS }))
    assert.ok(g, `found at ${h} lines`)
    assert.deepEqual([g.cols, g.rows], [10, 5])
    const u = h / 1080
    assert.ok(Math.abs(g.x - GRID.x * u) < 2.5 && Math.abs(g.y - GRID.y * u) < 2.5 && Math.abs(g.w - 840 * u) < 5, `placed: ${JSON.stringify(g)}`)
  }
  assert.equal(findGrid(barFrame({ h: 720 })), null)
  assert.equal(findGrid(stashFrame({ h: 720, slots: [], cols: 0, rows: 0 })), null)
  assert.equal(findGrid({ width: 640, height: 360, data: new Uint8ClampedArray(640 * 360 * 4) }), null, 'too small to read')
})

test('stack counts: every digit, one to three of them, and no number is one', () => {
  const counts = [2, 3, 4, 5, 6, 7, 8, 9, 10, 17, 26, 38, 45, 69, 90, 100, 127, 1]
  const f = stashFrame({ h: 1080, slots: counts.map((n) => ({ shape: PICTURES['Grey Ham']!, count: n })) })
  const g = findGrid(f)!
  assert.deepEqual(
    counts.map((_, i) => readCount(f, g, Math.floor(i / 10), i % 10)),
    counts.map((count) => ({ count, sure: true })),
  )
})

test('a picture several items share is not named; nor is an unsure slot', () => {
  const cell = (items: string[], a: number, b: number): CellRead => ({ row: 0, col: 0, empty: false, best: [{ items, score: a }, { items: ['Other'], score: b }] })
  assert.equal(itemIn(cell(['Flour'], 0.95, 0.5)), 'Flour')
  assert.equal(itemIn(cell(['Bloodrooms Key', 'The Pit Key'], 0.95, 0.5)), null)
  assert.equal(itemIn(cell(['Flour'], 0.95, 0.93)), null)
})

test('the open stash read by itself: once it stands still, then only what changes; a tooltip lowers nothing; closed again', () => {
  const eye = new StashEye()
  eye.configure(true, prints)
  let t = 0
  const show = (scene: Parameters<typeof stashFrame>[0], secs = 6) => {
    const f = stashFrame({ h: 900, ...scene })
    let news = 0
    for (let i = 0; i < secs * 2; i++) if (eye.read({ ...f, timestamp: (t += 500) })) news++
    return news
  }
  assert.equal(show({ slots: SLOTS }), 1, 'read once, not over and over')
  const seen = eye.status()!
  assert.deepEqual(asRecord(seen.items), TOTALS)
  assert.deepEqual([seen.filled, seen.unsure, seen.covered], [13, 0, 0])
  // A stack sold: lower, and taken.
  const sold = SLOTS.map((x, i) => (i === 0 ? null : x))
  show({ slots: sold })
  assert.equal(asRecord(takeFrom(eye.status()!, TOTALS)).Flour, 28)
  // A dark box over a Flour stack: it may look like an empty slot, but nothing goes down.
  show({ slots: SLOTS })
  show({ slots: SLOTS, tip: [3.05, 0.05, 0.9, 0.9] })
  const covered = eye.status()
  if (covered) assert.ok(takeFrom(covered, TOTALS).every((i) => i.count > TOTALS[i.item as keyof typeof TOTALS]), JSON.stringify(covered))
  // Closed.
  for (let i = 0; i < 8; i++) eye.read(barFrame({ h: 720, t: (t += 500) }))
  assert.equal(eye.status(), null)
  // Off: not even looked for.
  eye.configure(false)
  show({ slots: SLOTS })
  assert.equal(eye.status(), null)
})

test('through the worker with no AI: the health bar gives health, the stash gives its items', () => {
  const posted: FromWorker[] = []
  const host = new PipelineHost({ post: (m) => posted.push(m), schedule: (fn) => fn(), now: () => 0, encodeJpeg: async () => new ArrayBuffer(8), decode: () => assert.fail('no bitmaps here') })
  const st = settings({ profileId: 'hunger', profileModeId: 'expedition' })
  host.handle({ type: 'start', profile: hunger, settings: st, policy: policyFor(hunger, 'expedition'), history: null, matchHistory: [], context: {}, vision: { enabled: false, intervalMs: 4000 }, screens: null, bars: true, now: 0 })
  const last = () => [...posted].reverse().find((m) => m.type === 'output' && m.status !== null) as Extract<FromWorker, { type: 'output' }>
  let t = 0
  for (let i = 0; i < 6; i++) host.handle({ type: 'pixels', frame: barFrame({ h: 720, pct: 40, plates: 1, t: (t += 500) }) })
  assert.ok(Math.abs((last().status!.vision.bars?.pct ?? 0) - 40) <= 1)
  assert.equal(last().status!.visible.values.health?.value, 'low')
  assert.equal(last().status!.vision.stash, null)
  const f = stashFrame({ h: 900, slots: SLOTS })
  for (let i = 0; i < 6; i++) host.handle({ type: 'pixels', frame: { ...f, timestamp: (t += 500) } })
  assert.equal(last().status!.vision.stash, null, 'off until asked for')
  host.handle({ type: 'stash-eye', on: true, prints })
  for (let i = 0; i < 16; i++) host.handle({ type: 'pixels', frame: { ...f, timestamp: (t += 500) } })
  assert.deepEqual(asRecord(last().status!.vision.stash!.items), TOTALS)
  host.handle({ type: 'stash-eye', on: false, prints: null })
  host.handle({ type: 'pixels', frame: { ...f, timestamp: (t += 500) } })
  assert.equal(last().status!.vision.stash, null, 'gone once an expedition starts')
})
