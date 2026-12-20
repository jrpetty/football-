import { test } from 'node:test'
import assert from 'node:assert/strict'
import { findMarker, learnMarker, parsePrint, printText, type Rgba } from '../src/core/hunger/youMarker.ts'

/** A made-up map: patchy greens and browns, roads, a few white place dots and other coloured icons. */
function fakeMap(w: number, h: number, seed: number): Uint8ClampedArray {
  const d = new Uint8ClampedArray(w * h * 4)
  let s = seed
  const rnd = () => ((s = (s * 1103515245 + 12345) & 0x7fffffff) / 0x7fffffff)
  for (let y = 0; y < h; y++)
    for (let x = 0; x < w; x++) {
      const o = (y * w + x) * 4
      const v = Math.sin(x / 37 + seed) * Math.cos(y / 29) * 30
      d[o] = 70 + v + rnd() * 18
      d[o + 1] = 95 + v * 0.6 + rnd() * 18
      d[o + 2] = 55 + rnd() * 14
      d[o + 3] = 255
      if (Math.abs(y - h * 0.4 - Math.sin(x / 60) * 30) < 3) (d[o] = 150), (d[o + 1] = 135), (d[o + 2] = 105)
    }
  const dot = (cx: number, cy: number, r: number, c: number[]) => {
    for (let y = Math.floor(cy - r); y <= cy + r; y++)
      for (let x = Math.floor(cx - r); x <= cx + r; x++)
        if (x >= 0 && y >= 0 && x < w && y < h && Math.hypot(x - cx, y - cy) <= r) {
          const o = (y * w + x) * 4
          ;[d[o], d[o + 1], d[o + 2]] = c
        }
  }
  for (let i = 0; i < 25; i++) dot(rnd() * w, rnd() * h, 4, [240, 240, 235])
  for (let i = 0; i < 6; i++) dot(rnd() * w, rnd() * h, 6, [200, 60, 50])
  return d
}

/** The player's marker: a cyan arrow with a white rim, pointing at `angle`. */
function arrow(d: Uint8ClampedArray, w: number, cx: number, cy: number, angle: number, size: number): void {
  const tip = [Math.cos(angle) * size, Math.sin(angle) * size]
  const l = [Math.cos(angle + 2.5) * size, Math.sin(angle + 2.5) * size]
  const rr = [Math.cos(angle - 2.5) * size, Math.sin(angle - 2.5) * size]
  const inTri = (px: number, py: number, a: number[], b: number[], c: number[]) => {
    const s = (p1: number[], p2: number[], p3: number[]) => (p1[0] - p3[0]) * (p2[1] - p3[1]) - (p2[0] - p3[0]) * (p1[1] - p3[1])
    const p = [px, py]
    const d1 = s(p, a, b)
    const d2 = s(p, b, c)
    const d3 = s(p, c, a)
    return !((d1 < 0 || d2 < 0 || d3 < 0) && (d1 > 0 || d2 > 0 || d3 > 0))
  }
  const shrink = (p: number[], k: number) => [p[0] * k, p[1] * k]
  for (let y = Math.floor(cy - size - 2); y <= cy + size + 2; y++)
    for (let x = Math.floor(cx - size - 2); x <= cx + size + 2; x++) {
      const px = x + 0.5 - cx
      const py = y + 0.5 - cy
      const o = (y * w + x) * 4
      if (inTri(px, py, shrink(tip, 0.7), shrink(l, 0.7), shrink(rr, 0.7))) [d[o], d[o + 1], d[o + 2]] = [40, 200, 235]
      else if (inTri(px, py, tip, l, rr)) [d[o], d[o + 1], d[o + 2]] = [250, 250, 250]
    }
}

test('your marker: learnt once, found again wherever it is and whichever way it points', () => {
  const w = 700
  const h = 600
  const teach = fakeMap(w, h, 1)
  arrow(teach, w, 300, 250, 0.3, 11)
  const print = learnMarker({ width: w, height: h, data: teach }, 302, 251)
  assert.ok(print, 'learnt')
  assert.deepEqual(parsePrint(printText(print!))?.colours, print!.colours)
  assert.ok(printText(print!).length <= 80)
  const kept = parsePrint(printText(print!))!

  let right = 0
  let sureRight = 0
  let sureWrong = 0
  for (let t = 0; t < 12; t++) {
    const d = fakeMap(w, h, 10 + t)
    const x = 40 + ((t * 97) % (w - 80))
    const y = 40 + ((t * 61) % (h - 80))
    arrow(d, w, x, y, t * 0.55, 11)
    const f = findMarker({ width: w, height: h, data: d }, kept)
    const ok = !!f && Math.hypot(f.x * w - x, f.y * h - y) < 6
    if (ok) right++
    if (f?.sure && ok) sureRight++
    if (f?.sure && !ok) sureWrong++
  }
  console.log(`found ${right}/12, sure-right ${sureRight}, sure-wrong ${sureWrong}`)
  assert.ok(right >= 11, `found ${right} of 12`)
  assert.ok(sureRight >= 10, `sure and right ${sureRight} of 12`)
  assert.equal(sureWrong, 0)
})

test('your marker: plain map is not learnt, and a map without the marker is not sure', () => {
  const w = 500
  const h = 400
  const d = fakeMap(w, h, 3)
  const img: Rgba = { width: w, height: h, data: d }
  assert.equal(learnMarker(img, 250, 300), null)
  const withIt = fakeMap(w, h, 4)
  arrow(withIt, w, 200, 200, 1, 10)
  const print = learnMarker({ width: w, height: h, data: withIt }, 200, 200)!
  const f = findMarker(img, print)
  assert.ok(!f || !f.sure, 'not sure on a map without the marker')
  assert.equal(parsePrint('nonsense'), null)
})

test('your marker: a big marker on a small picture is learnt and found too', () => {
  const w = 300
  const h = 260
  const teach = fakeMap(w, h, 7)
  arrow(teach, w, 120, 100, 0.2, 26)
  const print = learnMarker({ width: w, height: h, data: teach }, 121, 101)
  assert.ok(print, 'learnt')
  const d = fakeMap(w, h, 8)
  arrow(d, w, 210, 180, 2.4, 26)
  const f = findMarker({ width: w, height: h, data: d }, print!)
  // The middle of the marker's colour, within a third of its size of the arrow's pivot.
  assert.ok(f && f.sure && Math.hypot(f.x * w - 210, f.y * h - 180) < 26 / 3, `found ${JSON.stringify(f)}`)
})
