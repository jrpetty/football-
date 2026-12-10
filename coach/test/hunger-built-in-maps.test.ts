// HUNGER maps built into the app (scripts/build-hunger-maps.py writes build-assets/hunger-maps, packed into
// the app): what the main process reads from that folder, and what it will not.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { bundledPicture, hungerBundle, hungerMapsDir } from '../electron/hungerMaps.ts'
import { MAP_LEVELS, PICTURE_MAPS } from '../src/core/hunger/atlas.ts'
import { FOREST } from './hungerAtlas.ts'

const WEBP = (n: number) => {
  const b = new Uint8Array(n)
  b.set([0x52, 0x49, 0x46, 0x46], 0)
  b.set([0x57, 0x45, 0x42, 0x50], 8)
  return b
}

/** The fan atlas's data file for a map, in the site's shape (as the e2e fixtures build it). */
function siteFile(slug: string, name: string): string {
  const CAT: Record<string, string> = { location: 'location', quest: 'quest', extract: 'extraction', boss: 'boss', door: 'door_locked', container: 'container', spawn: 'player_spawn', trap: 'trap', resource: 'resource', dungeon: 'dungeon_entrance' }
  const per = 4096 / (FOREST.widthM * 100)
  return JSON.stringify({
    slug,
    name,
    image_size: [4096, 4096],
    transform: { x_px: [per, 0, 0], y_px: [0, per, 0] },
    counts: {},
    kinds: FOREST.spots.map((p) => ({ cat: CAT[p.c], sub: p.n, name: p.n, ref: null })),
    markers: FOREST.spots.map((p, i) => [`m${i}`, i, p.x * 4096, p.y * 4096, 0, [0, 0, 0], ...(p.q ? [p.q] : [])]),
    refs: { quests: Object.fromEntries(Object.entries(FOREST.quests).map(([id, title]) => [id, { title }])) },
  })
}

test('the folder: inside the app, or as the tests set it, or none', () => {
  assert.equal(hungerMapsDir('/app', {}), join('/app', 'build-assets', 'hunger-maps'))
  assert.equal(hungerMapsDir('/app', { SIGHTLINE_HUNGER_MAPS: '/elsewhere' }), '/elsewhere')
  assert.equal(hungerMapsDir('/app', { SIGHTLINE_HUNGER_MAPS: 'off' }), null)
})

test('what is built in: the pictures listed, in the app order, and the place positions dated when the folder was made', async () => {
  const dir = await mkdtemp(join(tmpdir(), 'hunger-maps-'))
  try {
    assert.equal(await hungerBundle(dir), null, 'no manifest: nothing')
    assert.equal(await hungerBundle(null), null)
    await writeFile(join(dir, 'manifest.json'), '{"version": 2}')
    assert.equal(await hungerBundle(dir), null, 'a manifest of another shape: nothing')
    const pictures = { 'the-pit-ii': [2048, 1024], 'sombre-forest': [2048, 2048], 'jacques-folly-i': [2048, 1024], '../secrets': [1, 1], 'not-a-map': [1, 1] }
    await writeFile(join(dir, 'manifest.json'), JSON.stringify({ version: 1, madeAt: '2026-12-10T15:43:47Z', pictures, atlases: ['sombre-forest', 'jacques-bridge'] }))
    await writeFile(join(dir, 'sombre-forest.webp'), WEBP(100))
    await writeFile(join(dir, 'the-pit-ii.webp'), WEBP(100))
    await writeFile(join(dir, 'sombre-forest.json'), siteFile('sombre-forest', FOREST.name))
    await writeFile(join(dir, 'jacques-bridge.json'), '{ not json')
    const b = await hungerBundle(dir)
    assert.ok(b)
    assert.deepEqual(b.pictures, ['sombre-forest', 'the-pit-ii'], 'only real map ids whose picture is there, in the app order')
    assert.deepEqual(Object.keys(b.atlases), ['sombre-forest'], 'a broken data file is left out; the rest still load')
    const forest = b.atlases['sombre-forest']
    assert.equal(forest.map, 'sombre-forest')
    assert.equal(Date.parse(forest.fetchedAt), Date.parse('2026-12-10T15:43:47Z'), 'dated when the folder was made')
    assert.ok(forest.spots.some((s) => s.n === 'Black Wood Mill'))
  } finally {
    await rm(dir, { recursive: true, force: true })
  }
})

test('one built-in picture: a map id only, an image only, from that folder only', async () => {
  const dir = await mkdtemp(join(tmpdir(), 'hunger-maps-'))
  try {
    await writeFile(join(dir, 'sombre-forest.webp'), WEBP(200))
    await writeFile(join(dir, 'the-pit-ii.webp'), new TextEncoder().encode('<html>not a picture</html>'.padEnd(200, ' ')))
    const png = new Uint8Array(200)
    png.set([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])
    await writeFile(join(dir, 'undercroft-i.png'), png)
    assert.equal((await bundledPicture(dir, 'sombre-forest'))?.byteLength, 200)
    assert.equal((await bundledPicture(dir, 'undercroft-i'))?.byteLength, 200, 'a PNG will do')
    assert.equal(await bundledPicture(dir, 'the-pit-ii'), null, 'not an image')
    assert.equal(await bundledPicture(dir, 'jacques-bridge'), null, 'not there')
    assert.equal(await bundledPicture(dir, '../sombre-forest'), null, 'not a map id')
    assert.equal(await bundledPicture(dir, 7), null)
    assert.equal(await bundledPicture(null, 'sombre-forest'), null)
  } finally {
    await rm(dir, { recursive: true, force: true })
  }
})

test('the build script makes every map the app knows', async () => {
  const script = await readFile(new URL('../scripts/build-hunger-maps.py', import.meta.url), 'utf8')
  const dungeons = /for d in \(([^)]*)\)/.exec(script)?.[1] ?? ''
  const numerals = /for n in \(([^)]*)\)/.exec(script)?.[1] ?? ''
  for (const id of PICTURE_MAPS) {
    const level = MAP_LEVELS.find((l) => l.id === id)
    const m = /^(.*)-(i|ii|iii|iv)$/.exec(id)
    if (level && m) assert.ok(dungeons.includes(`'${m[1]}'`) && numerals.includes(`'${m[2]}'`), `${id} in the script's levels`)
    else assert.ok(script.includes(`'${id}'`), `${id} in the script`)
  }
})
