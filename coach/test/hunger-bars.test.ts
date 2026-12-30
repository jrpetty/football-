// HUNGER: your health and armour read off the bars on this PC (src/core/hunger/hudBars.ts), on a HUD drawn in code.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import type { Frame, Observation } from '../src/core/types.ts'
import { BarReader, findBar, healthOf } from '../src/core/hunger/hudBars.ts'
import { VisionSampler } from '../src/core/vision/sampler.ts'
import { barFrame, type BarScene } from './hungerBar.ts'

test('the bar is found wherever it is, at several picture sizes, with its length and armour', () => {
  for (const h of [720, 900, 1080])
    for (const x of [758, 798]) {
      const b = findBar(barFrame({ h, x, plates: 2 }))!
      assert.ok(b, `found at ${h}`)
      const k = 1080 / h
      assert.ok(Math.abs(b.x * k - x) <= 3 && Math.abs(b.len * k - 402) <= 5, `${h} ${x}: ${b.x * k} ${b.len * k}`)
      assert.ok(b.tick && Math.abs(b.tick * k - 40) <= 1.2, `ticks ${b.tick}`)
      assert.ok(Math.abs(b.armour * k - 160) <= 6, `armour ${b.armour * k}`)
    }
})

test('no bar, no reading: an empty scene, a red cloth, a plain red strip', () => {
  assert.equal(findBar(barFrame({ pct: null })), null)
  const paint = (f: Frame, y0: number, y1: number, c: number[]): Frame => {
    for (let y = y0; y < y1; y++) for (let x = 500; x < 780; x++) f.data.set(c, (y * f.width + x) * 4)
    return f
  }
  assert.equal(findBar(paint(barFrame({ pct: null }), 610, 690, [180, 20, 40])), null)
  assert.equal(findBar(paint(barFrame({ pct: null }), 658, 666, [180, 20, 40])), null)
})

function run(scenes: readonly BarScene[]) {
  const r = new BarReader()
  const looks: boolean[] = []
  const obs: Observation[] = []
  scenes.forEach((s, i) => {
    obs.push(...r.read(barFrame({ seed: i + 1, ...s, t: i * 500 }), 'hunger'))
    looks.push(r.takeLook())
  })
  return { r, looks, obs, last: (k: string) => obs.filter((o) => o.eventType === k).at(-1)?.value }
}

test('health in percent as it falls, within two frames; the width of the full bar comes from its ticks', () => {
  for (const pct of [82, 55, 34, 20, 8]) {
    const { r, last } = run([{}, {}, { pct }, { pct }, { pct }])
    const got = r.status().pct!
    assert.ok(Math.abs(got - pct) <= 2, `${pct}: ${got}`)
    assert.equal(last('health'), healthOf(got))
  }
  // Sharing starts with little health left: the usual width is used.
  assert.ok(Math.abs(run([{ pct: 30 }, { pct: 30 }, { pct: 30 }]).r.status().pct! - 30) <= 2)
})

test('one odd frame changes nothing; a hit, and the bar going, ask for an AI look once', () => {
  const odd = run([{}, {}, { pct: 40 }, {}, {}])
  assert.equal(odd.r.status().pct, 100)
  const { looks, r } = run([{}, {}, {}, { pct: 60 }, { pct: 60 }, { pct: 60 }, { pct: null }, { pct: null }, { pct: null }])
  assert.deepEqual(looks, [true, false, false, false, true, false, false, true, false])
  assert.equal(r.status().showing, false)
  assert.equal(r.status().pct, null)
})

test('armour: full, damaged and broken against the most you have had; no word on it when none was seen', () => {
  const full = { plates: 2 }
  assert.equal(run([full, full, full]).last('armour'), 'full')
  assert.equal(run([full, full, { plates: 1 }, { plates: 1 }]).last('armour'), 'damaged')
  assert.equal(run([full, full, ...Array.from({ length: 6 }, () => ({}))]).last('armour'), 'broken')
  assert.equal(run([{}, {}, {}]).last('armour'), undefined)
})

test('checked against the AI: near a step counts as the same, and too many differences stop it', () => {
  const { r } = run([{ pct: 54 }, { pct: 54 }, { pct: 54 }])
  const ai = (value: string): Observation[] => [{ id: 'a', timestampMs: 1000, gameProfileId: 'hunger', sourceRegion: 'full-frame', kind: 'state', eventType: 'health', value, confidence: 0.8, freshnessMs: 0, evidence: [], source: 'vision-model' }]
  r.check(1000, ai('low'))
  r.check(1000, ai('ok'))
  assert.deepEqual([r.status().checks, r.status().agreed], [2, 2])
  for (let i = 0; i < 5; i++) r.check(1000, ai('critical'))
  assert.equal(r.status().stopped, true)
  assert.equal(r.status().pct, null)
  assert.deepEqual(r.read(barFrame({ pct: 54, t: 1500 }), 'hunger'), [])
})

test('a hurried look skips the wait once, never the limits', () => {
  const s = new VisionSampler({ intervalMs: 4000, minChange: 1.5, maxSkipMs: 16_000 })
  const g = new Float32Array(4)
  assert.ok(s.shouldSample(0, g))
  s.sending(0, g)
  s.hurry()
  assert.equal(s.shouldSample(2000, g), false, 'one request at a time')
  s.done(2100, true)
  assert.equal(s.shouldSample(1000, g), false, 'not at once after the last')
  assert.ok(s.shouldSample(2200, g))
  s.sending(2200, g)
  s.done(2300, true)
  assert.equal(s.shouldSample(4500, g), false, 'only once')
})
