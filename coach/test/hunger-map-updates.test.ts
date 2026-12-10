import assert from 'node:assert/strict'
import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { checkMaps, MapTagStore, plainTag, readTagBook, type MapSource } from '../electron/mapTags.ts'

delete process.env.SIGHTLINE_ATLAS_DIR
const tiles = (n: number, p = 't') => Array.from({ length: n }, (_, i) => `"${p}${i}"`)
const pit: MapSource = { id: 'the-pit-ii', picture: 'built-in', atlas: 'other' }
const forest: MapSource = { id: 'sombre-forest', picture: 'fetched', atlas: 'fetched' }

/** The site: 304 for a tag it still serves, 200 with a new tag for a file that changed. */
function site(changed: readonly string[] = [], opts: { down?: boolean; elsewhere?: boolean } = {}) {
  const asked: string[] = []
  const impl = (async (url: string, init?: RequestInit) => {
    asked.push(url)
    if (opts.down) throw new TypeError('fetch failed')
    assert.ok(((init?.headers ?? {}) as Record<string, string>)['if-none-match'], 'asked with the tag')
    const hit = changed.some((c) => url.endsWith(c))
    const res = new Response(hit ? 'new' : null, { status: hit ? 200 : 304, headers: hit ? { etag: 'W/"new"' } : {} })
    if (opts.elsewhere) Object.defineProperty(res, 'url', { value: 'https://elsewhere.example/x' })
    return res
  }) as typeof fetch
  return { impl, asked }
}

test('tags: the same with or without compression, junk refused, only for maps the app knows', () => {
  assert.equal(plainTag('W/"abc"'), '"abc"')
  assert.equal(plainTag('"abc"'), '"abc"')
  assert.equal(plainTag('abc'), null)
  assert.equal(plainTag(null), null)
  const book = readTagBook({ 'the-pit-ii': { tiles: tiles(32), atlas: '"x"' }, 'sombre-forest': { tiles: tiles(64), atlas: '"a"' }, nowhere: { tiles: tiles(4) }, 'sarlat-farm': { tiles: ['bad'] } })
  assert.deepEqual(Object.keys(book).sort(), ['sombre-forest', 'the-pit-ii'])
  assert.equal(book['the-pit-ii'].atlas, undefined, 'a level has no place-position file')
})

test('nothing changed: every tile and file answers 304, nothing is fetched', async () => {
  const s = site()
  const r = await checkMaps([pit, forest], (m) => (m.id === 'the-pit-ii' ? { picture: { tiles: tiles(32) } } : { picture: { tiles: tiles(64) }, atlas: { atlas: '"a"' } }), s.impl)
  assert.ok(r.ok)
  assert.deepEqual(r.maps, [
    { id: 'the-pit-ii', picture: 'same', atlas: 'skipped' },
    { id: 'sombre-forest', picture: 'same', atlas: 'same' },
  ])
  assert.equal(s.asked.length, 32 + 64 + 1)
  assert.ok(s.asked.every((u) => u.startsWith('https://hungermap.wiki/')))
})

test('one tile changed: that map is changed and the rest of its tiles are not asked; the place positions on their own', async () => {
  const s = site(['/media/maps/the-pit-ii/3/0/2.webp', '/maps/data/sombre-forest.json'])
  const r = await checkMaps([pit, forest], (m) => (m.id === 'the-pit-ii' ? { picture: { tiles: tiles(32) } } : { picture: { tiles: tiles(64) }, atlas: { atlas: '"a"' } }), s.impl)
  assert.ok(r.ok)
  assert.deepEqual(r.maps[0], { id: 'the-pit-ii', picture: 'changed', atlas: 'skipped' })
  assert.deepEqual(r.maps[1], { id: 'sombre-forest', picture: 'same', atlas: 'changed' })
  assert.ok(s.asked.filter((u) => u.includes('/the-pit-ii/')).length < 8, 'stops at the first change (a few in flight)')
})

test('no tags to ask with: unknown; not from the site: not asked', async () => {
  const s = site()
  const r = await checkMaps([pit, { id: 'sarlat-farm', picture: 'other', atlas: 'built-in' }], () => ({}), s.impl)
  assert.ok(r.ok)
  assert.deepEqual(r.maps, [
    { id: 'the-pit-ii', picture: 'unknown', atlas: 'skipped' },
    { id: 'sarlat-farm', picture: 'skipped', atlas: 'unknown' },
  ])
  assert.equal(s.asked.length, 0)
})

test('offline, or the site moved: said once, the rest not asked', async () => {
  const down = site([], { down: true })
  const r = await checkMaps([pit, forest], () => ({ picture: { tiles: tiles(32) } }), down.impl)
  assert.deepEqual(r, { ok: false, error: 'Could not reach hungermap.wiki (offline, or the site is down).' })
  assert.ok(down.asked.length <= 8, 'gave up after the first map')
  const moved = await checkMaps([pit], () => ({ picture: { tiles: tiles(32) } }), site([], { elsewhere: true }).impl)
  assert.deepEqual(moved, { ok: false, error: 'The map files moved to another site; not followed.' })
})

test('a fetched picture keeps its tile tags only once it is saved; kept across a restart', async () => {
  const file = join(mkdtempSync(join(tmpdir(), 'tags-')), 'hunger-map-tags.json')
  const a = new MapTagStore(file)
  a.holdTiles('the-pit-ii', tiles(32, 'n'))
  assert.deepEqual(await a.all(), {}, 'held, not kept, until the picture is saved')
  await a.pictureSaved('the-pit-ii')
  await a.atlasFetched('sombre-forest', '"a2"')
  await a.pictureSaved('sombre-forest')
  const b = new MapTagStore(file)
  const book = await b.all()
  assert.deepEqual(book['the-pit-ii'].tiles, tiles(32, 'n'))
  assert.equal(book['sombre-forest'].atlas, '"a2"')
  assert.equal(book['sombre-forest'].tiles, undefined, 'a save with nothing held changes nothing')
})
