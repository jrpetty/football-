// HUNGER item pictures: the site's list read into names and picture files, and a stash grid read on this PC by
// comparing each slot with the pictures (made-up pictures here; no game art in the repo).

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { decodeEntities, isPictureIndex, pictureFile, picturesFromList } from '../src/core/hunger/itemPictures.ts'
import { iconPrint, readGrid, stacksOf, sure, type Rgba } from '../src/core/hunger/iconMatch.ts'

test('the item list page: each item with its picture; odd paths, repeats and other links left out', () => {
  const html = [
    '<a class="row" href="/items/flour/"><img class="thumb" src="/img/Items/Food/T_UI_Item_Flour.png" width="128"><span class="t"><span class="n">Flour</span><span class="m">Common</span></span></a>',
    '<a href="/items/a-soldier-s-goodbye/"><img src="/img/Items/Lore/T_UI_Lore_Epic.png"><span class="n">A Soldier&#39;s Goodbye</span></a>',
    '<a href="/items/flour/"><img src="/img/Items/Food/T_UI_Item_Flour.png"><span class="n">Flour again</span></a>',
    '<a href="/items/bad/"><img src="https://evil.example/x.png"><span class="n">Bad</span></a>',
    '<a href="/items/traversal/"><img src="/img/Items/../../secret.png"><span class="n">Traversal</span></a>',
    '<a href="/quests/x/"><img src="/img/Items/Food/T.png"><span class="n">Not an item</span></a>',
  ].join('\n')
  const got = picturesFromList(html)
  assert.deepEqual(
    got.map((g) => [g.name, g.file]),
    [
      ['Flour', 'Food_T_UI_Item_Flour.png'],
      ["A Soldier's Goodbye", 'Lore_T_UI_Lore_Epic.png'],
    ],
  )
  assert.equal(decodeEntities('Tom &amp; Jerry&#x27;s'), "Tom & Jerry's")
  assert.equal(pictureFile('/img/Items/Ammo/T_UI_Item_Ammo_Refined.png'), 'Ammo_T_UI_Item_Ammo_Refined.png')
  assert.ok(isPictureIndex({ version: 1, madeAt: 'x', source: 's', items: got }))
  assert.ok(!isPictureIndex({ version: 1, madeAt: 'x', source: 's', items: [{ ...got[0], file: '../x.png' }] }))
})

type Shape = (u: number, v: number) => [number, number, number] | null
const SHAPES: Record<string, Shape> = {
  disc: (u, v) => (Math.hypot(u, v) < 0.8 ? (v < 0 ? [230, 220, 190] : [150, 120, 80]) : null),
  bar: (u, v) => (Math.abs(u) < 0.8 && Math.abs(v) < 0.5 ? (u < 0 ? [170, 60, 60] : [220, 170, 160]) : null),
  diamond: (u, v) => (Math.abs(u) + Math.abs(v) < 0.85 ? (u * v > 0 ? [60, 150, 70] : [20, 60, 30]) : null),
  stick: (u, v) => (Math.abs(u + v) < 0.25 && Math.abs(u - v) < 1.6 ? (u > 0 ? [120, 80, 40] : [70, 70, 80]) : null),
  vial: (u, v) => (Math.abs(u) < 0.3 && Math.abs(v) < 0.85 ? (v > 0.3 ? [200, 40, 50] : [200, 210, 230]) : null),
  ring: (u, v) => {
    const r = Math.hypot(u, v)
    return r < 0.85 && r > 0.45 ? (u > 0 ? [240, 200, 60] : [140, 90, 20]) : null
  },
}

function picture(w: number, h: number, px: (x: number, y: number) => readonly number[]): Rgba {
  const data = new Uint8ClampedArray(w * h * 4)
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) data.set(px(x, y), (y * w + x) * 4)
  return { width: w, height: h, data }
}
const icon = (shape: Shape, size: number) =>
  picture(size, size, (x, y) => {
    const c = shape((x / size) * 2 - 1, (y / size) * 2 - 1)
    return c ? [...c, 255] : [0, 0, 0, 0]
  })

test('a stash grid read slot by slot: each item found, empty slots seen as empty, stacks added up', () => {
  const prints = Object.entries(SHAPES).map(([name, s]) => iconPrint(icon(s, 64), [name]))
  const layout = ['disc', 'disc', 'bar', 'diamond', 'stick', null, 'vial', 'ring', null, 'bar']
  const cols = 5
  const cell = 60
  // A dim, slightly blurred game screen: the pictures drawn smaller than the slot, a little off centre.
  const screen = picture(cols * cell + 40, 2 * cell + 40, (x, y) => {
    const cx = Math.floor((x - 20) / cell)
    const cy = Math.floor((y - 20) / cell)
    if (x < 20 || y < 20 || cx >= cols || cy >= 2) return [16, 14, 12, 255]
    const lx = (x - 20) % cell
    const ly = (y - 20) % cell
    if (lx < 2 || ly < 2) return [70, 60, 48, 255]
    const name = layout[cy * cols + cx]
    const size = 46
    const ox = 8 + (cx % 2)
    const oy = 6
    if (name && lx >= ox && lx < ox + size && ly >= oy && ly < oy + size) {
      const c = SHAPES[name]!(((lx - ox) / size) * 2 - 1, ((ly - oy) / size) * 2 - 1)
      if (c) return [c[0] * 0.85, c[1] * 0.85, c[2] * 0.85, 255]
    }
    return [38, 33, 27, 255]
  })
  const cells = readGrid(screen, { x: 20, y: 20, w: cols * cell, h: 2 * cell, cols, rows: 2 }, prints)
  const names = cells.map((c) => (c.empty ? null : c.best[0]!.items[0]))
  assert.deepEqual(names, layout)
  assert.ok(cells.filter((c) => !c.empty).every(sure), 'sure of every slot')
  assert.deepEqual(stacksOf(cells.map((c) => ({ item: c.empty ? null : c.best[0]!.items[0]!, count: 1 }))).find((s) => s.item === 'disc'), { item: 'disc', count: 2 })
})
