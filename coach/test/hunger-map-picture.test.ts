// HUNGER map pictures: the fan atlas's tiles, fetched on the player's click (all of them or none, from the
// one site, checked to be images, a few at a time), for the three maps and the 15 levels under them; how
// that picture sits on the place positions; how it is kept; the scale bar.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, mkdir, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fetchMapTiles } from '../electron/atlas.ts'
import { Storage } from '../electron/storage.ts'
import { ATLAS_MAPS, EXACT_ALIGN, fromPicture, isAtlasMap, isMapLevel, isPictureMap, levelOf, linedUp, MAP_LEVELS, MAP_TILE_GRID, MAP_TILE_ZOOM, mapTileUrl, nearWords, PICTURE_MAPS, tileRows, toPicture } from '../src/core/hunger/atlas.ts'
import { isPinBook } from '../src/core/pinBook.ts'
import { scaleBarM, scaleBarText } from '../src/core/range.ts'
import { FOREST } from './hungerAtlas.ts'

/** A stand-in WebP tile: the RIFF/WEBP header, then which tile it is. */
function webp(i: number): Uint8Array<ArrayBuffer> {
  const b = new Uint8Array(40)
  b.set([0x52, 0x49, 0x46, 0x46], 0)
  b.set([0x57, 0x45, 0x42, 0x50], 8)
  b[20] = i
  return b
}

const PNG_SIG = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]
function png(i: number): Uint8Array<ArrayBuffer> {
  const b = new Uint8Array(24)
  b.set(PNG_SIG, 0)
  b[20] = i
  return b
}

const TILE = /^https:\/\/hungermap\.wiki\/media\/maps\/([a-z-]+)\/3\/(\d+)\/(\d+)\.webp$/

/** The site, standing in: answers each tile with that tile (or what `answer` says), counting what is asked. */
function site(answer?: (x: number, y: number, go: number) => Response | Error | null) {
  const asked: string[] = []
  const agents = new Set<string>()
  const gos = new Map<string, number>()
  let open = 0
  let most = 0
  const impl = (async (url: string | URL | Request, init?: RequestInit) => {
    const u = String(url)
    asked.push(u)
    agents.add(String(new Headers(init?.headers).get('user-agent')))
    const go = gos.get(u) ?? 0
    gos.set(u, go + 1)
    open++
    most = Math.max(most, open)
    try {
      await new Promise((r) => setTimeout(r, 1))
      const m = TILE.exec(u)
      if (!m) return new Response('no', { status: 404, headers: { 'content-type': 'text/html' } })
      const x = Number(m[2])
      const y = Number(m[3])
      const custom = answer?.(x, y, go)
      if (custom instanceof Error) throw custom
      if (custom) return custom
      return new Response(webp(y * MAP_TILE_GRID + x), { status: 200, headers: { 'content-type': 'image/webp' } })
    } finally {
      open--
    }
  }) as typeof fetch
  return { impl, asked, agents, most: () => most }
}

test('map tiles: the 64 tiles of zoom 3, row by row, from hungermap.wiki only, four at a time', async () => {
  assert.equal(MAP_TILE_ZOOM, 3)
  assert.equal(MAP_TILE_GRID, 8)
  assert.equal(mapTileUrl('sombre-forest', 2, 5), 'https://hungermap.wiki/media/maps/sombre-forest/3/2/5.webp')
  const s = site()
  const r = await fetchMapTiles('sombre-forest', s.impl)
  assert.ok(r.ok, r.ok ? '' : r.error)
  assert.equal(r.cols, 8)
  assert.equal(r.rows, 8)
  assert.equal(r.tiles.length, 64)
  // Row by row: tile i is column i % 8 of row i / 8.
  r.tiles.forEach((t, i) => assert.equal(t[20], i))
  assert.equal(s.asked.length, 64)
  assert.equal(new Set(s.asked).size, 64)
  assert.ok(s.asked.every((u) => TILE.exec(u)?.[1] === 'sombre-forest'))
  assert.deepEqual([...s.agents], ['SightlineCoach/1 (personal map helper)'])
  assert.ok(s.most() <= 4, `at most four at once (was ${s.most()})`)
})

test('map tiles: a level under a map is the four middle rows of the grid, 32 tiles', async () => {
  assert.deepEqual(tileRows('the-pit-ii'), [2, 6])
  assert.deepEqual(tileRows('sarlat-farm'), [0, 8])
  const s = site()
  const r = await fetchMapTiles('the-pit-ii', s.impl)
  assert.ok(r.ok, r.ok ? '' : r.error)
  assert.equal(r.cols, 8)
  assert.equal(r.rows, 4)
  assert.equal(s.asked.length, 32)
  const rows = new Set(s.asked.map((u) => Number(TILE.exec(u)?.[3])))
  assert.deepEqual([...rows].sort(), [2, 3, 4, 5])
  assert.ok(s.asked.every((u) => TILE.exec(u)?.[1] === 'the-pit-ii'))
  // Row by row from the picture's top row (row 2 of the site's grid).
  r.tiles.forEach((t, i) => assert.equal(t[20], (2 + Math.floor(i / 8)) * 8 + (i % 8)))
})

test('map tiles: only the maps and levels the atlas has pictures of', async () => {
  const s = site()
  for (const bad of ['nowhere', '../../etc', 'the-pit-v', 'undercroft', 42, null]) {
    const r = await fetchMapTiles(bad, s.impl)
    assert.equal(r.ok, false)
  }
  assert.equal(s.asked.length, 0)
})

test('the levels: four under each map, and the three cave locations under Sombre Forest, named as the atlas names them', () => {
  assert.equal(MAP_LEVELS.length, 15)
  assert.equal(new Set(MAP_LEVELS.map((l) => l.id)).size, 15)
  assert.deepEqual(PICTURE_MAPS.slice(0, 3), [...ATLAS_MAPS])
  assert.equal(PICTURE_MAPS.length, 18)
  for (const l of MAP_LEVELS) {
    // Kept on disk under the id (the same rule as other kept pictures), under a map with place positions.
    assert.match(l.id, /^[a-z0-9][a-z0-9-]{0,47}$/)
    assert.ok(isAtlasMap(l.parent), l.id)
    assert.ok(isMapLevel(l.id) && isPictureMap(l.id) && !isAtlasMap(l.id), l.id)
  }
  const under = (m: string) => MAP_LEVELS.filter((l) => l.parent === m).map((l) => l.name)
  assert.deepEqual(under('sarlat-farm'), ['Undercroft I', 'Undercroft II', 'Undercroft III', 'Undercroft IV'])
  assert.deepEqual(under('jacques-bridge'), ['Jacques Folly I', 'Jacques Folly II', 'Jacques Folly III', 'Jacques Folly IV'])
  assert.deepEqual(under('sombre-forest'), ['The Pit I', 'The Pit II', 'The Pit III', 'The Pit IV', 'First Cave Location', 'Second Cave Location', 'Third Cave Location'])
  assert.equal(levelOf('jacques-folly-iii')?.short, 'III')
  assert.equal(levelOf('second-cave-location')?.short, '2')
  assert.equal(levelOf('sombre-forest'), null)
  assert.equal(mapTileUrl('first-cave-location', 4, 2), 'https://hungermap.wiki/media/maps/first-cave-location/3/4/2.webp')
})

test('map tiles: a tile the site does not have stops the rest (all or none)', async () => {
  const s = site((x, y) => (x === 0 && y === 0 ? new Response('missing', { status: 404, headers: { 'content-type': 'text/html' } }) : null))
  const r = await fetchMapTiles('sombre-forest', s.impl)
  assert.equal(r.ok, false)
  assert.match(r.ok ? '' : r.error, /not where the app expects it on hungermap\.wiki.*Import a screenshot/)
  assert.ok(s.asked.length < 16, `stopped early (asked ${s.asked.length})`)
})

test('map tiles: sent somewhere else is not followed', async () => {
  const s = site((x) => {
    if (x !== 1) return null
    const res = new Response(webp(0), { status: 200, headers: { 'content-type': 'image/webp' } })
    Object.defineProperty(res, 'url', { value: 'https://elsewhere.example/tile.webp' })
    return res
  })
  const r = await fetchMapTiles('sombre-forest', s.impl)
  assert.equal(r.ok, false)
  assert.match(r.ok ? '' : r.error, /moved to another site; not followed/)
})

test('map tiles: offline says so; a dropped connection gets a second go', async () => {
  const off = site(() => new Error('getaddrinfo ENOTFOUND hungermap.wiki'))
  const r = await fetchMapTiles('sombre-forest', off.impl)
  assert.equal(r.ok, false)
  assert.match(r.ok ? '' : r.error, /Could not reach hungermap\.wiki/)
  assert.ok(off.asked.length <= 8, `no hammering when offline (asked ${off.asked.length})`)

  const flaky = site((x, y, go) => (x === 3 && y === 4 && go === 0 ? new Error('socket hang up') : null))
  const ok = await fetchMapTiles('sombre-forest', flaky.impl)
  assert.ok(ok.ok, ok.ok ? '' : ok.error)
  assert.equal(flaky.asked.length, 65)
})

test('map tiles: what is not an image, or far too big, is not used', async () => {
  const page = site((x, y) => (x === 2 && y === 2 ? new Response('<html>', { status: 200, headers: { 'content-type': 'text/html' } }) : null))
  const r1 = await fetchMapTiles('sombre-forest', page.impl)
  assert.equal(r1.ok, false)
  assert.match(r1.ok ? '' : r1.error, /Part of the map picture did not load/)

  const fake = site((x, y) => (x === 5 && y === 1 ? new Response(new Uint8Array(64), { status: 200, headers: { 'content-type': 'image/webp' } }) : null))
  const r2 = await fetchMapTiles('sombre-forest', fake.impl)
  assert.equal(r2.ok, false)

  const huge = site((x, y) => (x === 7 && y === 7 ? new Response(webp(1), { status: 200, headers: { 'content-type': 'image/webp', 'content-length': String(5_000_000) } }) : null))
  const r3 = await fetchMapTiles('sombre-forest', huge.impl)
  assert.equal(r3.ok, false)

  const busy = site((x, y, go) => (x === 6 && y === 0 && go === 0 ? new Response('busy', { status: 503, headers: { 'content-type': 'text/plain' } }) : null))
  const r4 = await fetchMapTiles('sombre-forest', busy.impl)
  assert.ok(r4.ok, 'a server hiccup gets a second go')
})

test('map tiles: tests read a folder of tiles instead of the site', async () => {
  const dir = await mkdtemp(join(tmpdir(), 'hm-tiles-'))
  const before = process.env.SIGHTLINE_ATLAS_DIR
  try {
    process.env.SIGHTLINE_ATLAS_DIR = dir
    const tiles = join(dir, 'sombre-forest-tiles')
    await mkdir(tiles)
    for (const [x, y] of [
      [0, 0],
      [1, 0],
      [0, 1],
      [1, 1],
    ])
      await writeFile(join(tiles, `${x}_${y}.png`), png(y * 2 + x))
    const s = site()
    const r = await fetchMapTiles('sombre-forest', s.impl)
    assert.ok(r.ok, r.ok ? '' : r.error)
    assert.equal(r.cols, 2)
    assert.equal(r.rows, 2)
    assert.deepEqual(
      r.tiles.map((t) => t[20]),
      [0, 1, 2, 3],
    )
    assert.equal(s.asked.length, 0, 'the site is not asked')
    await writeFile(join(tiles, '2_0.png'), png(9))
    const odd = await fetchMapTiles('sombre-forest', s.impl)
    assert.equal(odd.ok, false, 'five tiles are not a full grid')
    const none = await fetchMapTiles('jacques-bridge', s.impl)
    assert.equal(none.ok, false)
    // A level's picture is twice as wide as it is tall.
    const level = join(dir, 'undercroft-ii-tiles')
    await mkdir(level)
    await writeFile(join(level, '0_0.png'), png(0))
    await writeFile(join(level, '1_0.webp'), webp(1))
    const wide = await fetchMapTiles('undercroft-ii', s.impl)
    assert.ok(wide.ok, wide.ok ? '' : wide.error)
    assert.deepEqual([wide.cols, wide.rows], [2, 1])
  } finally {
    if (before === undefined) delete process.env.SIGHTLINE_ATLAS_DIR
    else process.env.SIGHTLINE_ATLAS_DIR = before
    await rm(dir, { recursive: true, force: true })
  }
})

test('map picture: the atlas picture sits exactly on the place positions; the pin book remembers which maps', () => {
  for (const p of [
    { x: 0, y: 0 },
    { x: 0.7, y: 0.7 },
    { x: 0.3, y: 0.65 },
    { x: 1, y: 1 },
  ]) {
    assert.deepEqual(toPicture(EXACT_ALIGN, 1, p), p)
    assert.deepEqual(fromPicture(EXACT_ALIGN, 1, p), p)
  }
  assert.equal(linedUp(EXACT_ALIGN), true)
  assert.equal(linedUp({ s: 1, tx: 0, ty: 0, n: 1, errM: null }), false)
  assert.equal(linedUp({ s: 0.9, tx: 0.05, ty: 0.1, n: 2, errM: null }), true)
  assert.equal(linedUp(null), false)
  assert.equal(isPinBook({ version: 1, pins: [], exact: { 'sombre-forest': true } }), true)
  assert.equal(isPinBook({ version: 1, pins: [], exact: { 'sombre-forest': 1 } }), false)
  assert.equal(isPinBook({ version: 1, pins: [], exact: ['sombre-forest'] }), false)
})

test('kept on this PC: a map picture as WebP (smaller) or PNG, one file per map, the other removed', async () => {
  const dir = await mkdtemp(join(tmpdir(), 'hm-keep-'))
  try {
    const st = new Storage(dir)
    const big = (head: Uint8Array) => {
      const b = new Uint8Array(300)
      b.set(head)
      return b
    }
    const asPng = big(png(1))
    const asWebp = big(webp(2))
    assert.equal(await st.saveOverhead('hunger', 'the-pit-ii', asPng), true)
    assert.equal(await st.saveOverhead('hunger', 'the-pit-ii', asWebp), true)
    assert.deepEqual([...(await st.loadOverhead('hunger', 'the-pit-ii'))!], [...asWebp])
    const list = await st.listOverheads('hunger')
    assert.deepEqual(
      list.map((o) => [o.mapId, o.bytes]),
      [['the-pit-ii', 300]],
    )
    // Back to a PNG (a screenshot): the WebP goes.
    assert.equal(await st.saveOverhead('hunger', 'the-pit-ii', asPng), true)
    assert.deepEqual([...(await st.loadOverhead('hunger', 'the-pit-ii'))!], [...asPng])
    assert.equal((await st.listOverheads('hunger')).length, 1)
    // Neither a PNG nor a WebP: refused.
    assert.equal(await st.saveOverhead('hunger', 'the-pit-ii', new Uint8Array(300).fill(9)), false)
    await st.deleteOverhead('hunger', 'the-pit-ii')
    assert.equal(await st.loadOverhead('hunger', 'the-pit-ii'), null)
    assert.deepEqual(await st.listOverheads('hunger'), [])
  } finally {
    await rm(dir, { recursive: true, force: true })
  }
})

test('the scale bar: a round length (1, 2 or 5 of a power of ten) that fits', () => {
  assert.equal(scaleBarM(140), 100)
  assert.equal(scaleBarM(480), 200)
  assert.equal(scaleBarM(999), 500)
  assert.equal(scaleBarM(1000), 1000)
  assert.equal(scaleBarM(37), 20)
  assert.equal(scaleBarM(5.5), 5)
  assert.equal(scaleBarM(0.4), null)
  assert.equal(scaleBarM(Number.NaN), null)
  assert.equal(scaleBarText(200), '200 m')
  assert.equal(scaleBarText(2000), '2 km')
})

test('what is near a point: the nearest named place, by name when close, else how far and which way', () => {
  const mill = FOREST.spots.find((s) => s.c === 'location' && s.n === 'Black Wood Mill')!
  assert.equal(nearWords(FOREST, { x: mill.x, y: mill.y }), 'at Black Wood Mill')
  const south = nearWords(FOREST, { x: mill.x, y: mill.y + 0.05 })
  assert.match(south ?? '', /^about \d+ m (south|south-east|south-west) of /)
  assert.equal(nearWords({ ...FOREST, spots: [] }, { x: 0.5, y: 0.5 }), null)
})
