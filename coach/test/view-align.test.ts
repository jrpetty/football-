// Finding a view of a map (the in-game map on screen, zoomed and panned) on a
// saved picture of the same map.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { fitView, onSaved, usableFit, type Gray } from '../src/core/map/viewAlign.ts'

/** A made-up map: smooth blobs and lines, like painted terrain. */
function terrain(w: number, h: number, seed = 7): Gray {
  let s = seed
  const rnd = () => ((s = (s * 16807) % 2147483647) / 2147483647)
  const blobs = Array.from({ length: 40 }, () => ({ x: rnd() * w, y: rnd() * h, r: 8 + rnd() * 40, a: rnd() - 0.5 }))
  const v = new Float32Array(w * h)
  for (let y = 0; y < h; y++)
    for (let x = 0; x < w; x++) {
      let t = 0.5
      for (const b of blobs) t += b.a * Math.exp(-((x - b.x) ** 2 + (y - b.y) ** 2) / (2 * b.r * b.r))
      if ((x + 2 * y) % 97 < 2) t += 0.25
      v[y * w + x] = Math.max(0, Math.min(1, t))
    }
  return { w, h, v }
}

/** Part of a picture, scaled: what the in-game map shows when zoomed in. */
function view(g: Gray, x0: number, y0: number, cw: number, ch: number, outW: number): Gray {
  const k = outW / cw
  const W = outW
  const H = Math.round(ch * k)
  const v = new Float32Array(W * H)
  for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) v[y * W + x] = g.v[Math.round(y0 + y / k) * g.w + Math.round(x0 + x / k)]
  return { w: W, h: H, v }
}

test('a zoomed-in view is found at the right place and scale', async () => {
  const saved = terrain(320, 240)
  const v = view(saved, 100, 60, 120, 90, 300)
  const f = await fitView(v, saved)
  assert.ok(usableFit(f), JSON.stringify(f))
  // The view's centre lands on the right spot of the saved picture.
  const c = onSaved(f!, v.w / 2, v.h / 2)
  assert.ok(Math.abs(c.x - 160) < 6 && Math.abs(c.y - 105) < 6, JSON.stringify(c))
  assert.ok(Math.abs(f!.s - 120 / 300) < 0.04)
})

test('the whole map as the view fits at about scale 1', async () => {
  const saved = terrain(320, 240, 11)
  const v = view(saved, 0, 0, 320, 240, 320)
  const f = await fitView(v, saved)
  assert.ok(usableFit(f), JSON.stringify(f))
  assert.ok(Math.abs(f!.s - 1) < 0.06)
})

test('a picture of something else is refused', async () => {
  const saved = terrain(320, 240, 3)
  const other = view(terrain(320, 240, 99), 50, 50, 150, 110, 300)
  const f = await fitView(other, saved)
  assert.ok(!usableFit(f), JSON.stringify(f))
})
