// End-to-end checks on the real app (Electron), run in CI on Linux (under
// xvfb) and on Windows. They drive the built app with Playwright, with an
// empty data folder of their own, and check what a player would see:
//
//   1. the app starts and the Coach screen shows;
//   2. the talk key: held down (with the key repeats a real keyboard sends)
//      it starts once and stops once; tapped twice it starts, then stops;
//   3. the Age of Empires IV demo against the AI with commentary on: lines
//      appear in "Coach said";
//   4. the same demo set to ranked: commentary waits for the end of the match,
//      and "Why didn't it say that?" lists the lines held back with the reason;
//   5. Progress, the build trainer, and the Counter-Strike 2 demo review.
//
// No microphone or speech recognition is needed: the key test checks the key
// events reaching the app (the fake microphone Chromium provides is used).
//
//   npm run build && node e2e/app.e2e.mjs [output folder]
// Linux needs xdotool and an X display (xvfb-run -a node e2e/app.e2e.mjs).

import zlib from 'node:zlib'
import { createServer, request } from 'node:http'
import { createRequire } from 'node:module'
import { execFileSync } from 'node:child_process'
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, utimesSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { _electron, chromium } from 'playwright-core'
import { barFrame } from '../test/hungerBar.ts'
import { PICTURES, stashFrame } from '../test/hungerStash.ts'
import { holdKey, tapKey } from './keys.mjs'

const require = createRequire(import.meta.url)
const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const out = process.argv[2] ?? join(root, 'e2e-output')
mkdirSync(out, { recursive: true })
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const HOME = 'text=Your coach, watching the game with you'
const results = []
let failed = 0

async function check(name, fn) {
  // E2E_ONLY=<words> runs only the checks whose name contains them (for working on one).
  if (process.env.E2E_ONLY && !name.includes(process.env.E2E_ONLY)) return
  const t0 = Date.now()
  try {
    const detail = await fn()
    results.push({ name, ok: true, sec: (Date.now() - t0) / 1000, detail })
    console.log(`ok - ${name}`)
  } catch (err) {
    failed++
    results.push({ name, ok: false, sec: (Date.now() - t0) / 1000, error: String(err?.stack ?? err) })
    console.log(`not ok - ${name}\n  ${String(err?.message ?? err).split('\n').join('\n  ')}`)
  }
}

/** HUNGER: the quick questions pop up when a raid is logged; close them (checks that are not about them). */
async function skipAsk() {
  const shown = await win.waitForSelector('.rq', { timeout: 3_000 }).then(
    () => true,
    () => false,
  )
  if (shown) await win.click('.rq button[aria-label="Close"]')
  await win.waitForFunction(() => !document.querySelector('.rq'), null, { timeout: 3_000 })
}

function assert(cond, message) {
  if (!cond) throw new Error(message)
}

const userData = mkdtempSync(join(tmpdir(), 'sightline-e2e-'))
/** The HUNGER map picture's test tiles: column, row, colour. */
const TILE_COLOURS = [
  [0, 0, [200, 40, 40]],
  [1, 0, [40, 200, 40]],
  [0, 1, [40, 40, 200]],
  [1, 1, [200, 200, 40]],
]
/** A level's test tiles (its picture is twice as wide as tall): column, colour. */
const LEVEL_COLOURS = [
  [0, [180, 170, 150]],
  [1, [70, 90, 120]],
]
// HUNGER place positions: a made-up atlas (test/hungerAtlas.ts) in the site's file shape, read from a folder,
// for each of the three maps; their pictures and the 15 levels' pictures as one-colour tiles.
const atlasDir = join(userData, 'atlas-fixture')
// Item pictures for the scan check: made-up patterned pictures under real item names (no game art in the repo).
const itemsDir = mkdtempSync(join(tmpdir(), 'sightline-e2e-items-'))
// A stand-in for OpenAI on this computer (the app accepts no other address in its place): what was asked, with
// which key, is kept to check.
const openaiSeen = []
const openaiFake = createServer((req, res) => {
  let body = ''
  req.on('data', (c) => (body += c))
  req.on('end', () => {
    openaiSeen.push({ url: req.url, auth: req.headers.authorization ?? null, body: body ? JSON.parse(body) : null })
    res.setHeader('content-type', 'application/json')
    if (req.headers.authorization !== 'Bearer sk-test-e2e-0123456789abcdefghij') {
      res.statusCode = 401
      return res.end('{}')
    }
    if (req.url === '/v1/models') return res.end(JSON.stringify({ data: [{ id: 'gpt-fake' }, { id: 'whisper-1' }, { id: 'gpt-fake-mini' }] }))
    if (req.url === '/v1/chat/completions') return res.end(JSON.stringify({ choices: [{ message: { content: 'ChatGPT here: rye bread keeps longest.' }, finish_reason: 'stop' }] }))
    res.statusCode = 404
    res.end('{}')
  })
})
await new Promise((r) => openaiFake.listen(0, '127.0.0.1', r))
// A stand-in for Claude Code's settings folder: the tests must never touch a real one.
const claudeHome = mkdtempSync(join(tmpdir(), 'sightline-e2e-claude-'))
const OPENAI_BASE = `http://127.0.0.1:${openaiFake.address().port}/v1`
mkdirSync(atlasDir, { recursive: true })
{
  const { FOREST } = await import('../test/hungerAtlas.ts')
  const { MAP_LEVELS } = await import('../src/core/hunger/atlas.ts')
  const CAT = { location: 'location', quest: 'quest', extract: 'extraction', boss: 'boss', door: 'door_locked', container: 'container', spawn: 'player_spawn', trap: 'trap', resource: 'resource', dungeon: 'dungeon_entrance' }
  const per = 4096 / (FOREST.widthM * 100)
  for (const [slug, name] of [
    ['sombre-forest', FOREST.name],
    ['sarlat-farm', 'Sarlat Farm'],
    ['jacques-bridge', 'Jacques Bridge'],
  ]) {
    writeFileSync(
      join(atlasDir, `${slug}.json`),
      JSON.stringify({
        slug,
        name,
        image_size: [4096, 4096],
        transform: { x_px: [per, 0, 0], y_px: [0, per, 0] },
        counts: {},
        // Two key spawns below ground, as the site lists them: a loose-loot kind whose loot table holds keys.
        // About 135 m from Deadcliff Camp and 150 m from Black Wood Mill (in reach of the check list, out of a place's own loot).
        kinds: [...FOREST.spots.map((p) => ({ cat: CAT[p.c], sub: p.n, name: p.n, ref: null })), { cat: 'container', sub: 'loot_node', name: 'Loose loot: Keys Map 03 Dungeon', ref: { kind: 'loot_table', id: 'LIT_Keys_M03_Dungeon' } }],
        markers: [
          ...FOREST.spots.map((p, i) => [`m${i}`, i, p.x * 4096, p.y * 4096, 0, [0, 0, 0], ...(p.q ? [p.q] : [])]),
          ['k0', FOREST.spots.length, 0.62 * 4096, 0.62 * 4096, 1],
          ['k1', FOREST.spots.length, 0.63 * 4096, 0.615 * 4096, 1],
        ],
        refs: {
          quests: Object.fromEntries(Object.entries(FOREST.quests).map(([id, title]) => [id, { title }])),
          items: { ID_Key_Silver: { name: 'Silver Key' }, ID_Key_Gold: { name: 'Gold Key' }, ID_Money_Copper: { name: 'Copper Coin' } },
          loot_tables: { LIT_Keys_M03_Dungeon: { name: 'Keys Map 03 Dungeon', entries: [{ item: 'ID_Key_Silver', share: 0.5 }, { item: 'ID_Money_Copper', share: 0.4 }, { item: 'ID_Key_Gold', share: 0.1 }] } },
        },
      }),
    )
    // Its map picture: a 2 × 2 grid of one-colour tiles (the order shows in the colours).
    mkdirSync(join(atlasDir, `${slug}-tiles`))
    for (const [x, y, rgb] of TILE_COLOURS) writeFileSync(join(atlasDir, `${slug}-tiles`, `${x}_${y}.png`), solidPng(64, 64, rgb))
  }
  for (const l of MAP_LEVELS) {
    mkdirSync(join(atlasDir, `${l.id}-tiles`))
    for (const [x, rgb] of LEVEL_COLOURS) writeFileSync(join(atlasDir, `${l.id}-tiles`, `${x}_0.png`), solidPng(64, 64, rgb))
  }
}
// Linux: global keys through X11 (xdotool), not a desktop portal over D-Bus that a test runner may have.
const ARGS = ['.', '--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream', ...(process.platform === 'linux' ? ['--no-sandbox', '--ozone-platform=x11', '--disable-features=GlobalShortcutsPortal'] : [])]
const LINUX_ENV = process.platform === 'linux' ? { DBUS_SESSION_BUS_ADDRESS: 'disabled:' } : {}
// The maps built into the app are off here (the downloads are tested); a second launch at the end tests them.
const app = await _electron.launch({
  executablePath: require('electron'),
  args: ARGS,
  cwd: root,
  env: { ...process.env, SIGHTLINE_USER_DATA: userData, SIGHTLINE_ATLAS_DIR: atlasDir, SIGHTLINE_ITEMS_DIR: itemsDir, SIGHTLINE_OPENAI_BASE: OPENAI_BASE, SIGHTLINE_HUNGER_MAPS: 'off', CLAUDE_CONFIG_DIR: claudeHome, ...LINUX_ENV },
})
const mainLog = []
app.process().stdout?.on('data', (d) => mainLog.push(String(d).trim()))
app.process().stderr?.on('data', (d) => mainLog.push(String(d).trim()))
const win = await app.firstWindow()
const logs = []
win.on('console', (m) => logs.push(`${m.type()}: ${m.text()}`))
win.on('pageerror', (e) => logs.push(`pageerror: ${e.message}`))

/** Saves settings over the current ones and reloads the window (HUNGER opens on its Main screen, the rest on Coach). */
async function settings(patch) {
  const cur = await win.evaluate(() => window.sightline.loadSettings())
  await win.evaluate((s) => window.sightline.saveSettings(s), { ...cur, onboarded: true, ...patch })
  await win.reload()
  await win.locator(HOME).or(win.locator('.hunger-main')).first().waitFor({ timeout: 30_000 })
}

async function startDemo() {
  await win.click('text=Age of Empires IV replay')
  await win.waitForSelector('button.stop', { timeout: 30_000 })
}

async function stopDemo() {
  await win.click('button.stop')
  await win.waitForSelector(HOME, { timeout: 30_000 })
}

await check('the app starts and shows the Coach screen', async () => {
  await win.waitForSelector('body', { timeout: 30_000 })
  // A first start shows the welcome steps; the tests skip them.
  await win.waitForFunction(() => !!window.sightline, null, { timeout: 30_000 })
  await settings({ profileId: 'aoe4', profileModeId: 'skirmish-vs-ai', muted: true })
  const info = await win.evaluate(() => window.sightline.info())
  return { platform: info.platform ?? process.platform, version: info.version ?? null }
})

await check('talk key: held with key repeats, it starts once and stops once; tapped twice, it starts then stops', async () => {
  await settings({ voiceInput: true, listen: 'key', hotkeys: { talk: 'F7', mark: 'F6', stop: 'CommandOrControl+Shift+F12' } })
  const info = await win.evaluate(() => window.sightline.info())
  assert(!info.shortcutErrors?.length, `shortcut problems: ${JSON.stringify(info.shortcutErrors)}`)
  await win.evaluate(() => {
    window.__ptt = []
    window.sightline.onPushToTalk((a) => window.__ptt.push(a))
  })
  await win.bringToFront()
  await sleep(1000)
  holdKey('F7', 3000)
  await sleep(2500)
  const held = await win.evaluate(() => window.__ptt.splice(0))
  const env = process.platform === 'linux' ? ` (DISPLAY=${process.env.DISPLAY}, WAYLAND_DISPLAY=${process.env.WAYLAND_DISPLAY ?? ''}, XDG_SESSION_TYPE=${process.env.XDG_SESSION_TYPE ?? ''}, shortcut ${info.talkShortcut})` : ''
  assert(JSON.stringify(held) === JSON.stringify(['start', 'stop']), `held: expected start, stop; got ${JSON.stringify(held)}${env}`)
  await sleep(1000)
  tapKey('F7')
  await sleep(2500)
  tapKey('F7')
  await sleep(2500)
  const tapped = await win.evaluate(() => window.__ptt.splice(0))
  assert(JSON.stringify(tapped) === JSON.stringify(['start', 'stop']), `tapped: expected start, stop; got ${JSON.stringify(tapped)}`)
  return { held, tapped }
})

await check('commentary against the AI: lines appear in "Coach said"', async () => {
  await settings({ voiceInput: false, commentary: true, mode: 'competitive-safe', profileId: 'aoe4', profileModeId: 'skirmish-vs-ai' })
  const chip = (await win.textContent('.btn.toggle.commentary')).trim()
  assert(!/after the match/.test(chip), `commentary chip says "${chip}"`)
  await startDemo()
  // A fight, an age-up or a villager checkpoint called out, beyond the scouting lines at the start.
  await win.waitForFunction(() => [...document.querySelectorAll('.captions:not(.not-said) li, .caption-hero')].some((el) => /Fight|villagers|Age at/.test(el.textContent ?? '')), null, { timeout: 150_000 })
  const said = await win.evaluate(() => [...document.querySelectorAll('.captions:not(.not-said) li')].map((li) => li.textContent))
  assert(new Set(said).size === said.length, `a line was shown twice: ${said.join(' | ')}`)
  await win.screenshot({ path: join(out, 'commentary-vs-ai.png') })
  await stopDemo()
  return { chip, said: said.slice(0, 6) }
})

await check('ranked: commentary waits for the end of the match, and "Why didn\'t it say that?" gives the reason', async () => {
  await settings({ commentary: true, profileId: 'aoe4', profileModeId: 'ranked-1v1' })
  const chip = (await win.textContent('.btn.toggle.commentary')).trim()
  assert(/after the match/.test(chip), `commentary chip says "${chip}"`)
  await startDemo()
  await win.click('#notsaid-h + button')
  await win.waitForFunction(() => document.querySelectorAll('.not-said li').length >= 1, null, { timeout: 150_000 })
  const rows = await win.evaluate(() => [...document.querySelectorAll('.not-said li')].map((li) => li.textContent))
  assert(rows.some((r) => /not allowed|held until the match ends|post-match/i.test(r)), `no policy reason in: ${rows.join(' | ')}`)
  const spoken = await win.evaluate(() => [...document.querySelectorAll('.captions:not(.not-said) li')].map((li) => li.textContent))
  assert(spoken.length === 0, `shown during ranked play: ${spoken.join(' | ')}`)
  await win.screenshot({ path: join(out, 'ranked-not-said.png') })
  await stopDemo()
  return { chip, rows: rows.slice(0, 4), captions: spoken }
})

/** A small AoE4World history (as the app keeps it) and a build for the English, written straight to the data folder. */
function seedDocs() {
  const now = Math.floor(Date.now() / 1000)
  const games = []
  const facts = {}
  for (let i = 0; i < 8; i++) {
    const id = 7000 + i
    games.push({ gameId: id, startedAt: now - (i < 3 ? i + 1 : 8 + i * 3) * 86400, durationSec: 1300, map: 'Dry Arabia', kind: 'rm_1v1', civ: 'english', opponents: ['french'], result: i % 3 ? 'win' : 'loss', rating: 1100 })
    facts[id] = { gameId: id, villagers: { 600: i < 3 ? 34 : 30 }, ages: { feudal: i < 3 ? 270 : 320 }, build: [], opponentArmy: [] }
  }
  const history = { schema: 1, profileId: 4242, syncedAt: new Date().toISOString(), games, facts, noSummary: [] }
  const step = (atSec, kind, key, name, count = 1) => ({ atSec, kind, key, name, count })
  const build = {
    schema: 1,
    id: 'b-test',
    name: 'Test English opening',
    civ: 'english',
    source: 'custom',
    createdAt: new Date().toISOString(),
    steps: [step(30, 'building', 'mill', 'Mill'), step(95, 'building', 'mining_camp', 'Mining Camp'), step(180, 'villagers', 'villagers', 'Villagers', 14), step(270, 'age', 'feudal', 'Feudal Age (Council Hall)'), step(300, 'villagers', 'villagers', 'Villagers', 21)],
    // The split it wants at 4:00; the demo has 8 on food, 5 on wood and 3 on gold then.
    splits: [{ atSec: 240, food: 8, wood: 8, gold: 2, stone: 0 }],
  }
  return { history, builds: { schema: 1, builds: [build], active: { english: 'b-test' } } }
}

await check('Progress: the week from AoE4World, trends and win rates; the practice panel; build orders', async () => {
  // The history is saved before the profile is linked, and it is fresh, so nothing is asked of AoE4World.
  await settings({ saveTendencies: true, profileId: 'aoe4', profileModeId: 'skirmish-vs-ai', mode: 'training', commentary: false, muted: true, context: { aoe4: { civ: 'English' } } })
  const { history, builds } = seedDocs()
  const saved = await win.evaluate(([h, b]) => Promise.all([window.sightline.saveDoc('aoe4world', 'aoe4', h), window.sightline.saveDoc('builds', 'aoe4', b)]), [history, builds])
  assert(saved.every(Boolean), `documents not saved: ${JSON.stringify(saved)}`)
  await settings({ aoe4world: { profileId: 4242, name: 'Tester', auto: true } })
  await win.click('nav >> text=Progress')
  await win.waitForSelector('#week-h', { timeout: 10_000 })
  const week = await win.evaluate(() => [...document.querySelectorAll('.week-lines li')].map((l) => l.textContent))
  assert(week.some((l) => /^3 games this week/.test(l)), `week: ${week.join(' | ')}`)
  assert(week.some((l) => /^Feudal Age 50 s faster than the 4 weeks before/.test(l)), `week: ${week.join(' | ')}`)
  const charts = await win.locator('.trend-chart svg').count()
  assert(charts >= 2, `trend charts: ${charts}`)
  const rates = await win.textContent('section:has(#wr-h)')
  assert(/French/.test(rates ?? ''), 'win rates by opponent')
  const training = await win.textContent('section:has(#builds-h)')
  assert(/Training with: Test English opening/.test(training ?? ''), 'the saved build is the one in use')
  await win.screenshot({ path: join(out, 'progress.png'), fullPage: true })
  return { week }
})

await check('build trainer: the next steps are called during the AoE IV demo against the AI', async () => {
  await win.click('nav >> text=Coach')
  await win.waitForSelector(HOME, { timeout: 10_000 })
  const card = await win.locator('#opp-h').count()
  assert(card === 1, 'the opponent card is on the Coach screen')
  await startDemo()
  await win.waitForFunction(() => [...document.querySelectorAll('.captions:not(.not-said) li, .caption-hero')].some((el) => /Build: /.test(el.textContent ?? '')), null, { timeout: 60_000 })
  const said = await win.evaluate(() => [...document.querySelectorAll('.captions:not(.not-said) li, .caption-hero')].map((el) => el.textContent).filter((t) => /Build: /.test(t ?? '')))
  const panel = await win.textContent('section:has(#training-h)')
  assert(/Test English opening/.test(panel ?? ''), 'the Training panel names the build')
  await win.screenshot({ path: join(out, 'build-trainer.png') })
  // The split at 4:00 (the villagers on each resource beside the stockpiles), then the Town Center idle line
  // (the demo stops making villagers from 4:00 to 6:30).
  const caption = (re) => win.waitForFunction((src) => [...document.querySelectorAll('.captions:not(.not-said) li, .caption-hero')].some((el) => new RegExp(src).test(el.textContent ?? '')), re.source, { timeout: 150_000 })
  await caption(/Build wants 8 on wood by 4:00, you have 5\./)
  await caption(/No new villager for \d+ seconds\./)
  await win.click('nav >> text=Insights')
  await win.waitForSelector('#tc-h', { timeout: 10_000 })
  const tc = await win.textContent('section:has(#tc-h)')
  assert(/Town Center idle \d+:\d\d in total, the longest/.test(tc ?? ''), `Town Center panel: ${tc}`)
  await win.screenshot({ path: join(out, 'town-center.png'), fullPage: true })
  await win.click('nav >> text=Coach')
  await stopDemo()
  return { said: said.slice(0, 3), townCenter: tc?.slice(0, 200) }
})

await check('CS2 demo review: a demo picked in the file dialog is read in the main process and reviewed on the Progress screen', async () => {
  // The file dialog is answered from here. With SIGHTLINE_E2E_DEMO set to a real .dem the whole review is
  // checked; without one (CI keeps no demo), a file that is not a demo must be refused with a message.
  const demo = process.env.SIGHTLINE_E2E_DEMO ?? join(userData, 'not-a-demo.txt')
  if (!process.env.SIGHTLINE_E2E_DEMO) writeFileSync(demo, 'hello')
  await app.evaluate(({ dialog }, file) => {
    dialog.showOpenDialog = async () => ({ canceled: false, filePaths: [file] })
  }, demo)
  await settings({ profileId: 'cs2', profileModeId: null, steamId: null })
  await win.click('nav >> text=Progress')
  await win.waitForSelector('#demo-h', { timeout: 10_000 })
  await win.click('section:has(#demo-h) >> text=Open a demo')
  if (!process.env.SIGHTLINE_E2E_DEMO) {
    await win.waitForSelector('section:has(#demo-h) >> text=That is not a demo file', { timeout: 10_000 })
    return { refused: true }
  }
  await win.waitForSelector('.demo-who select', { timeout: 60_000 })
  const who = await win.evaluate(() => [...document.querySelectorAll('.demo-who option')].map((o) => o.value).filter(Boolean)[0])
  await win.selectOption('.demo-who select', who)
  await win.waitForSelector('.demo-stats', { timeout: 10_000 })
  const stats = await win.evaluate(() => [...document.querySelectorAll('.demo-stats .stat')].map((s) => s.textContent))
  const rows = await win.locator('.demo-rounds tbody tr').count()
  assert(rows >= 10, `round rows: ${rows}`)
  const marks = await win.locator('.demo-mark').count()
  await win.screenshot({ path: join(out, 'demo-review.png'), fullPage: true })
  const saved = await win.evaluate(() => window.sightline.loadSettings().then((s) => s.steamId))
  assert(saved === who, 'the player picked is remembered')
  return { stats, rows, marks }
})

await check('DayZ map: Bohemia\'s map image, a town found by its sign, your spot, zoom to it, and Show on map from Ask', async () => {
  await settings({ profileId: 'dayz', profileModeId: 'official', context: { dayz: { map: 'Chernarus' } } })
  await win.click('nav >> text=Map')
  await win.waitForFunction(() => {
    const i = document.querySelector('.dz-map svg image')
    return !!i && i.getBBox().width > 0
  }, null, { timeout: 10_000 })
  await win.fill('input[aria-label="Find a town, grid or route"]', 'Typobo')
  await win.press('input[aria-label="Find a town, grid or route"]', 'Enter')
  await win.waitForSelector('.dz-result >> text=Turovo', { timeout: 5_000 })
  await win.fill('input[aria-label="Set where you are"]', '135 012')
  await win.press('input[aria-label="Set where you are"]', 'Enter')
  await win.click('text=Zoom to me')
  await win.waitForSelector('.dz-here', { timeout: 5_000 })
  const scale = await win.textContent('.dz-scale')
  assert(/^1\.6 km/.test(scale), `zoomed to the spot: ${scale}`)
  await win.click('nav >> text=Ask the coach')
  await win.fill('input[aria-label="Ask the coach"]', 'where is berezino')
  await win.press('input[aria-label="Ask the coach"]', 'Enter')
  await win.click('text=Show on map', { timeout: 10_000 })
  await win.waitForSelector('.dz-result >> text=Berezino', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'dayz-map.png') })
  // A loot run drawn through numbered stops.
  await win.fill('input[aria-label="Find a town, grid or route"]', 'Plan a route from Berezino hitting a hospital, a police station and military')
  await win.press('input[aria-label="Find a town, grid or route"]', 'Enter')
  await win.waitForSelector('.dz-result >> text=Loot run from Berezino', { timeout: 5_000 })
  const stops = await win.locator('.dz-route .dz-stop').count()
  assert(stops === 4, `start and three stops drawn: ${stops}`)
  // Drawn over the ground (roads and fields), not as straight lines.
  await win.waitForSelector('.dz-route polyline.ground', { timeout: 10_000 })
  await win.waitForSelector('.dz-result >> text=On foot over the ground', { timeout: 5_000 })
  await win.locator('.dz-map').scrollIntoViewIfNeeded()
  await win.waitForTimeout(400)
  await win.screenshot({ path: join(out, 'dayz-loot-run.png') })
  // Your own route: click points on the map.
  await win.click('text=Draw a route')
  const box = await win.locator('.dz-map').boundingBox()
  for (const [fx, fy] of [[0.3, 0.3], [0.5, 0.6], [0.7, 0.4]]) await win.mouse.click(box.x + box.width * fx, box.y + box.height * fy)
  await win.waitForSelector('.dz-info >> text=Your route: 3 points', { timeout: 5_000 })
  // The assistant: say where you are in Ask, then "What now?" on the map draws the plan from there.
  await win.click('nav >> text=Ask the coach')
  await win.fill('input[aria-label="Ask the coach"]', "I'm at Turovo")
  await win.press('input[aria-label="Ask the coach"]', 'Enter')
  await win.waitForSelector("text=Got it: you're at Turovo", { timeout: 5_000 })
  await win.fill('input[aria-label="Ask the coach"]', 'where do I find a canteen')
  await win.press('input[aria-label="Ask the coach"]', 'Enter')
  await win.waitForSelector('text=Nearest from Turovo', { timeout: 5_000 })
  await win.click('nav >> text=Map')
  await win.click('#dz-asst-h >> xpath=../.. >> text=What now?')
  await win.waitForSelector('.dz-result >> text=From Turovo: 1. Drink at the water pump', { timeout: 5_000 })
  const planStops = await win.locator('.dz-route .dz-stop').count()
  assert(planStops >= 4, `the plan drawn from your spot: ${planStops}`)
  await win.check('.dz-kit label:has-text("Knife") input')
  await win.locator('.dz-map').scrollIntoViewIfNeeded()
  await win.waitForTimeout(400)
  await win.screenshot({ path: join(out, 'dayz-assistant.png') })
  return { scale, stops, planStops }
})

await check('DayZ companion: chat on one side, its screen on the other: your spot on a map, an item, a plan, a gun', async () => {
  await settings({ profileId: 'dayz', profileModeId: 'offline', context: { dayz: { map: 'Chernarus' } } })
  await win.click('nav >> text=Companion')
  await win.waitForSelector('.comp-welcome', { timeout: 5_000 })
  const say = async (q) => {
    await win.fill('.comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.comp-chat input[aria-label="Ask the coach"]', 'Enter')
  }
  await say("I'm at Turovo")
  await win.waitForSelector('.comp-screen .comp-kicker >> text=Map', { timeout: 5_000 })
  await say('where do I find a canteen')
  await win.waitForSelector('.comp-screen h2 >> text=Canteen', { timeout: 5_000 })
  assert((await win.locator('.comp-screen .dz-pin').count()) > 0, 'pins where it spawns')
  await say('mosin range')
  await win.waitForSelector('.comp-screen h2 >> text=Mosin 91/30', { timeout: 5_000 })
  assert((await win.locator('.comp-screen caption >> text=Where to aim').count()) === 1, 'the drop table')
  await say('what now?')
  await win.waitForSelector('.comp-screen .comp-kicker >> text=Your next steps', { timeout: 5_000 })
  const steps = await win.locator('.comp-steps li').count()
  assert(steps >= 4, `steps: ${steps}`)
  await win.waitForSelector('.comp-screen .dz-route polyline.ground', { timeout: 10_000 })
  // How long it takes: over the ground, on foot.
  const time = await win.locator('.comp-screen .comp-time b').textContent({ timeout: 5_000 })
  assert(/^On foot: [\d.]+ km over the ground, about \d+ (min|h)/.test(time ?? ''), `time: ${time}`)
  assert((await win.locator('.comp-steps li', { hasText: 'on foot)' }).count()) >= 3, 'each step says how long')
  await say('how long does it take to get to Berezino')
  await win.waitForSelector('.comp-msg:has(.comp-you:text-is("how long does it take to get to Berezino")) .comp-bot >> text=/min jogging/', { timeout: 5_000 })
  // Crafting, base building, beginners.
  await say('how do I make a splint')
  await win.waitForSelector('.comp-screen .comp-kicker >> text=Crafting', { timeout: 5_000 })
  await say('what do I need to build a fence')
  await win.waitForSelector('.comp-screen .comp-kicker >> text=Base building', { timeout: 5_000 })
  assert((await win.locator('.comp-screen .comp-table tbody tr').count()) >= 4, 'fence stages')
  await say("I'm new, where do I start?")
  await win.waitForSelector('.comp-screen h2 >> text=Your first hour in DayZ', { timeout: 5_000 })
  // Marks: a sighting where it was said; one with no place is clicked on the map; then the Marks panel.
  await say('I saw two players heading north near Gorka')
  await win.waitForSelector('.comp-msg:has(.comp-you:text-is("I saw two players heading north near Gorka")) .comp-bot >> text=/^Marked: 2 players heading north, Gorka/', { timeout: 5_000 })
  await win.waitForSelector('.comp-screen .dz-mark-player', { timeout: 5_000 })
  await say('I saw a fresh spawn')
  await win.waitForSelector('.comp-screen .comp-kicker >> text=Mark it on the map', { timeout: 5_000 })
  await win.waitForSelector('.comp-screen .dz-placing', { timeout: 5_000 })
  const box = await win.locator('.comp-screen .dz-map').boundingBox()
  await win.mouse.click(box.x + box.width / 2, box.y + box.height / 2)
  await win.waitForFunction(() => document.querySelectorAll('.comp-screen .dz-mark-player').length >= 2, null, { timeout: 5_000 })
  await say('my base is 1 km north-west of Gorka')
  await win.waitForSelector('.comp-screen .dz-mark-base', { timeout: 5_000 })
  await say('take me to my base')
  await win.waitForSelector('.comp-msg:has(.comp-you:text-is("take me to my base")) .comp-bot >> text=/^Base: 1.0 km north-west of Gorka, .* min jogging/', { timeout: 5_000 })
  const marks = await win.locator('.comp-screen .dz-mark').count()
  // An older answer back on the screen.
  await win.click('.comp-msg:has(.comp-you:text-is("where do I find a canteen")) >> text=Show on screen')
  await win.waitForSelector('.comp-screen h2 >> text=Canteen', { timeout: 5_000 })
  await win.click('.comp-msg:has(.comp-you:text-is("what now?")) >> text=Show on screen')
  await win.waitForTimeout(500)
  await win.screenshot({ path: join(out, 'dayz-companion.png') })
  await win.click('nav >> text=Map')
  await win.waitForSelector('#dz-marks-h', { timeout: 5_000 })
  const listed = await win.locator('.dz-mark-list li').count()
  assert(listed >= 3, `marks listed: ${listed}`)
  await win.click('.dz-mark-list li:has-text("Base") >> text=Way there')
  await win.waitForSelector('.dz-result >> text=/^Base: .* min jogging/', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'dayz-marks.png') })
  return { steps, time, marks, listed }
})

await check('HUNGER companion: answers with cards, a raid timer, your own map picture with pins, a sighting landing on a pinned place', async () => {
  await settings({ profileId: 'hunger', profileModeId: 'expedition', context: { hunger: { map: 'Sarlat Farm', raidMinutes: 25 } } })
  await win.click('nav >> text=Companion')
  await win.waitForSelector('.comp-welcome >> text=Ask me anything about HUNGER', { timeout: 5_000 })
  const say = async (q) => {
    await win.fill('.comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.comp-chat input[aria-label="Ask the coach"]', 'Enter')
  }
  await say('Brown Betty vs Jager')
  await win.waitForSelector('.comp-screen .comp-kicker >> text=Side by side', { timeout: 5_000 })
  await say('how do I beat Pitchskin')
  await win.waitForSelector('.comp-screen h2 >> text=Pitchskin', { timeout: 5_000 })
  await say('raid started')
  await win.waitForSelector('.comp-chips >> text=/Raid: 2[45] min left/', { timeout: 5_000 })
  // A map picture of your own (a made-up screenshot here), cropped, then a named place pinned.
  await win.click('nav >> text=Map')
  await win.waitForSelector('text=Import a screenshot', { timeout: 5_000 })
  const shot = join(out, 'hunger-map-test.png')
  writeFileSync(shot, solidPng(640, 480))
  await win.setInputFiles('.hunger-map input[type=file]', shot)
  await win.waitForSelector('.crop-area img', { timeout: 5_000 })
  await win.click('button:has-text("Use the whole picture")')
  try {
    await win.waitForSelector('.pin-map img', { timeout: 8_000 })
  } catch (e) {
    await win.screenshot({ path: join(out, 'hunger-map-fail.png') })
    const probe = await win.evaluate(async () => {
      const img = document.querySelector('.crop-area img')
      if (!img) return 'no crop image'
      const out = { src: img.src.slice(0, 30), complete: img.complete, w: img.naturalWidth, h: img.naturalHeight }
      try {
        await img.decode()
        out.decoded = true
      } catch (err) {
        out.decodeError = String(err)
      }
      const c = document.createElement('canvas')
      c.width = 10
      c.height = 10
      try {
        c.getContext('2d').drawImage(img, 0, 0, 10, 10)
        out.blob = await new Promise((r) => c.toBlob((b) => r(b ? b.size : null), 'image/png'))
      } catch (err) {
        out.drawError = String(err)
      }
      return JSON.stringify(out)
    })
    throw new Error(`${e.message}\nProbe: ${probe}\nLogs: ${logs.slice(-5).join(' | ')}`)
  }
  await win.click('.hm-side-tabs button:has-text("Pins")')
  await win.click('.hm-places button:text-is("Gunline Fort")')
  await win.waitForSelector('.pin-map.placing', { timeout: 5_000 })
  await win.locator('.pin-map').click()
  await win.waitForSelector('.pin-map .pin-loot', { timeout: 5_000 })
  await win.click('nav >> text=Companion')
  await say('two players at Gunline Fort')
  await win.waitForSelector('.comp-msg:has(.comp-you:text-is("two players at Gunline Fort")) .comp-bot >> text=/On your map too/', { timeout: 5_000 })
  await win.click('nav >> text=Map')
  await win.waitForSelector('.pin-map .pin-player', { timeout: 5_000 })
  const pins = await win.locator('.pin-map .pin').count()
  // Range finder: set the scale (a width), put yourself down, click a target: metres and the gun's reach.
  await win.click('.hm-side-tabs button:has-text("Setup")')
  await win.click('button:has-text("Set scale by hand")')
  await win.fill('input[aria-label="Metres"]', '800')
  await win.click('button:has-text("Set width")')
  await win.click('.hm-toolbar button:has-text("Range finder")')
  await win.waitForSelector('.hm-toolbar button[aria-pressed="true"]:has-text("Range finder")', { timeout: 5_000 })
  const mapBox = await win.locator('.pin-map').boundingBox()
  await win.locator('.pin-map').click({ position: { x: mapBox.width * 0.3, y: mapBox.height * 0.5 } })
  await win.locator('.pin-map').click({ position: { x: mapBox.width * 0.4, y: mapBox.height * 0.5 } })
  const readout = await win.locator('.range-readout .big').textContent({ timeout: 5_000 })
  assert(/^about \d+ m (east|north-east|south-east)$/.test(readout ?? ''), `readout: ${readout}`)
  await win.waitForSelector('.range-readout >> text=/Brown Betty (at \\d+ m|full-damage range)/', { timeout: 5_000 })
  await win.waitForSelector('.range-overlay .range-ring', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-map.png') })
  return { pins, readout }
})

await check('HUNGER map: place positions, the watchtowers drawn, where you are, the safest way out, a loot run, the map picture, the Companion map card', async () => {
  await settings({ profileId: 'hunger', profileModeId: 'expedition', context: { hunger: { map: 'Sarlat Farm', raidMinutes: 25 } } })
  await win.click('nav >> text=Map')
  // Another map: its buttons set the map being played too.
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.click('button:has-text("Place positions only (plain map)")')
  await win.waitForSelector('.pin-map .hz-overlay', { timeout: 8_000 })
  await win.waitForSelector('.pin-map img[src^="data:"]', { timeout: 5_000 })
  await win.waitForSelector('.hm-plain button:has-text("Get the map picture")', { timeout: 5_000 })
  const ask = async (q) => {
    await win.fill('.hm-ask input[aria-label="Ask the map"]', q)
    await win.press('.hm-ask input[aria-label="Ask the map"]', 'Enter')
  }
  await ask('where are the watchtowers')
  await win.waitForSelector('.hm-answer.answered >> text=/^4 watchtowers on Sombre Forest/', { timeout: 5_000 })
  const towers = await win.locator('.pin-map .hz-answer').count()
  assert(towers >= 4, `watchtowers drawn: ${towers}`)
  await win.waitForSelector('.hm-showing >> text=/4 on the map/', { timeout: 5_000 })
  await ask("I'm at Black Wood Mill")
  await win.waitForSelector(".hm-answer.answered >> text=/you're at Black Wood Mill/", { timeout: 5_000 })
  await win.waitForSelector('.pin-map .hz-you', { timeout: 5_000 })
  await win.click('.hm-quick button:has-text("Safest way out")')
  await win.waitForSelector('.hm-answer.answered >> text=/^Safest way out: /', { timeout: 5_000 })
  await win.waitForSelector('.pin-map .hz-path', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-way-out.png') })
  await ask('plan a loot run for money')
  await win.waitForSelector('.hm-answer.answered >> text=/Loot run for valuables/', { timeout: 5_000 })
  await win.waitForSelector('.pin-map .hz-step', { timeout: 5_000 })
  await win.click('.hm-side-tabs button:has-text("Raid")')
  await win.waitForSelector('.hm-stops li', { timeout: 5_000 })
  const stops = await win.locator('.hm-stops li').count()
  await win.screenshot({ path: join(out, 'hunger-loot-run.png') })
  // The map picture: the atlas's tiles put together in the window, kept, and every drawing stays on it.
  const steps = await win.locator('.pin-map .hz-step').count()
  await win.click('.hm-plain button:has-text("Get the map picture")')
  await win.waitForSelector('.pin-map img[src^="blob:"]', { timeout: 10_000 })
  await win.waitForSelector('.hm-credit >> text=/Good Fun Corporation/', { timeout: 5_000 })
  const pic = await win.evaluate(async () => {
    const img = document.querySelector('.pin-map img')
    await img.decode().catch(() => undefined)
    const c = document.createElement('canvas')
    c.width = img.naturalWidth
    c.height = img.naturalHeight
    const g = c.getContext('2d')
    g.drawImage(img, 0, 0)
    const at = (fx, fy) => Array.from(g.getImageData(Math.floor(c.width * fx), Math.floor(c.height * fy), 1, 1).data.slice(0, 3))
    return { w: c.width, h: c.height, quarters: [at(0.25, 0.25), at(0.75, 0.25), at(0.25, 0.75), at(0.75, 0.75)] }
  })
  assert(pic.w === 128 && pic.h === 128, `stitched to ${pic.w} × ${pic.h}`)
  const near = (a, b) => a.every((v, i) => Math.abs(v - b[i]) < 12)
  assert(
    pic.quarters.every((q, i) => near(q, TILE_COLOURS[i][2])),
    `tiles in order: ${JSON.stringify(pic.quarters)}`,
  )
  assert((await win.locator('.pin-map .hz-step').count()) === steps, 'the loot run stays drawn on the picture')
  await win.waitForSelector('.pin-map .hz-you', { timeout: 5_000 })
  await win.click('.hm-side-tabs button:has-text("Setup")')
  await win.waitForSelector('.hm-panel >> text=/Places line up on it exactly/', { timeout: 5_000 })
  assert(!(await win.locator('.hm-panel button:text-is("Line up")').count()), 'nothing to line up on the map picture')
  await win.screenshot({ path: join(out, 'hunger-map-picture.png') })
  // To scale: a scale bar from the place positions. Point anywhere for what is near; click for what is
  // there and the way to it.
  const bar = await win.locator('.pin-map-scale').textContent({ timeout: 5_000 })
  assert(/^\d+ (m|km)$/.test(bar ?? ''), `scale bar: ${bar}`)
  await win.click('.hm-quick button:has-text("Clear drawing")')
  await win.click('.pin-map-tools button:has-text("Whole map")')
  const mb = await win.locator('.pin-map').boundingBox()
  const img = await win.locator('.pin-layer img').boundingBox()
  const at = { x: img.x - mb.x + img.width * 0.4, y: img.y - mb.y + img.height * 0.4 }
  await win.mouse.move(mb.x + at.x, mb.y + at.y)
  await win.waitForSelector('.pin-map-readout:not(:empty)', { timeout: 5_000 })
  const pointed = await win.locator('.pin-map-readout').textContent()
  assert(/of Deadcliff Camp · about \d+ m from you$/.test(pointed ?? ''), `readout: ${pointed}`)
  await win.locator('.pin-map').click({ position: at })
  await win.waitForSelector('.hm-here b >> text=/^In the west, about \\d+ m north-west of Deadcliff Camp$/', { timeout: 5_000 })
  await win.waitForSelector('.hm-here >> text=/about \\d+ m north-west of you/', { timeout: 5_000 })
  await win.waitForSelector('.pin-map .pin-mark', { timeout: 5_000 })
  await win.click('.hm-here button:has-text("Take me there")')
  await win.waitForSelector('.pin-map .hz-path', { timeout: 5_000 })
  await win.waitForSelector('text=/^The way to the marked spot: \\d+ m north-west/', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-map-click.png') })
  // A place found by name: selected, and the map goes to it.
  await win.fill('input[aria-label="Find a place"]', 'pale quarry')
  await win.press('input[aria-label="Find a place"]', 'Enter')
  await win.waitForSelector('.hm-selected b:text-is("Pale Quarry")', { timeout: 5_000 })
  // Keys zoom once the map has focus.
  const w0 = (await win.locator('.pin-layer').boundingBox()).width
  await win.focus('.pin-map')
  await win.keyboard.press('=')
  await win.waitForFunction((w) => document.querySelector('.pin-layer').getBoundingClientRect().width > w * 1.2, w0, { timeout: 5_000 })
  // The levels under the map: The Pit II's own picture, twice as wide as tall, credited; no place positions.
  await win.click('[aria-label="Levels of Sombre Forest"] button[aria-label="The Pit II"]')
  await win.waitForSelector('.hm-empty h3:text-is("Put The Pit II on screen")', { timeout: 5_000 })
  await win.click('.hm-empty button:has-text("Get the map for The Pit II")')
  await win.waitForSelector('.pin-map img[src^="blob:"]', { timeout: 10_000 })
  await win.waitForSelector('.hm-credit >> text=/Good Fun Corporation/', { timeout: 5_000 })
  const lvl = await win.evaluate(async () => {
    const img = document.querySelector('.pin-map img')
    await img.decode().catch(() => undefined)
    return { w: img.naturalWidth, h: img.naturalHeight }
  })
  assert(lvl.w === 128 && lvl.h === 64, `The Pit II stitched to ${lvl.w} × ${lvl.h}`)
  assert(!(await win.locator('.pin-map-scale').count()), 'no scale bar before a scale is set on a level')
  await win.click('.hm-side-tabs button:has-text("Layers")')
  await win.waitForSelector('.hm-panel >> text=/no place positions for The Pit II/', { timeout: 5_000 })
  await win.click('.hm-side-tabs button:has-text("Setup")')
  await win.click('button:has-text("Set scale by hand")')
  await win.fill('input[aria-label="Metres"]', '300')
  await win.click('button:has-text("Set width")')
  await win.waitForSelector('.pin-map-scale', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-map-level.png') })
  await win.click('[aria-label="Levels of Sombre Forest"] button:text-is("Surface")')
  await win.waitForSelector('.pin-map .hz-you', { timeout: 5_000 })
  // Kept on this PC: still there, still exact, after a restart of the window (which opens on the Main screen).
  await win.reload()
  await win.waitForSelector('.hunger-main', { timeout: 30_000 })
  await win.click('nav >> text=Map')
  await win.waitForSelector('.pin-map img[src^="blob:"]', { timeout: 8_000 })
  await win.waitForSelector('.hm-credit', { timeout: 5_000 })
  // The Companion: the same question gets a small map card that opens the Map tab.
  await win.click('nav >> text=Companion')
  await win.fill('.comp-chat input[aria-label="Ask the coach"]', 'where is pale quarry')
  await win.press('.comp-chat input[aria-label="Ask the coach"]', 'Enter')
  await win.waitForSelector('.comp-screen .comp-kicker:text-is("Map")', { timeout: 5_000 })
  await win.waitForSelector('.comp-screen .hz-mini img[src^="blob:"]', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-companion-map.png') })
  // Removing the picture: back to the plain map, and where you are stays put.
  await win.click('nav >> text=Map')
  await win.click('.hm-side-tabs button:has-text("Setup")')
  await win.click('.hm-panel button:has-text("Remove picture")')
  await win.waitForSelector('.pin-map img[src^="data:"]', { timeout: 5_000 })
  await win.waitForSelector('.pin-map .hz-you', { timeout: 5_000 })
  // Every map at once: the rest of the 18, one after another. A screenshot of your own (Sarlat Farm's, from
  // the Companion check) stays.
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sarlat Farm")')
  await win.waitForSelector('.hm-panel h3:text-is("Map picture")', { timeout: 5_000 })
  const ownShot = (await win.locator('.hm-panel >> text=/Your screenshot, saved on this PC/').count()) > 0
  await win.click('.hm-panel button:has-text("Get every map")')
  await win.waitForSelector('text=/^Done: all 18 maps are on this PC/', { timeout: 30_000 })
  await win.waitForSelector(`.hm-panel >> text=/${ownShot ? 'Your screenshot, saved on this PC' : 'Places line up on it exactly'}/`, { timeout: 5_000 })
  await win.click('[aria-label="Levels of Sarlat Farm"] button[aria-label="Undercroft IV"]')
  await win.waitForSelector('.pin-map img[src^="blob:"]', { timeout: 5_000 })
  assert(!(await win.locator('.hm-levels .hm-level-empty').count()), 'every level has its picture')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map img[src^="blob:"]', { timeout: 5_000 })
  assert(!(await win.locator('.hm-levels .hm-level-empty').count()), 'every level has its picture')
  await win.screenshot({ path: join(out, 'hunger-map-every.png') })
  return { towers, stops, picture: `${pic.w} × ${pic.h}`, level: `${lvl.w} × ${lvl.h}`, bar }
})

await check('HUNGER markers: a marker type of your own made, placed, edited, moved, hidden, changed, shared by squad code and kept after a restart', async () => {
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map img', { timeout: 5_000 })
  await win.click('.pin-map-tools button:has-text("Whole map")')
  await win.click('.hm-side-tabs button:has-text("Pins")')
  // A marker type of your own: a name, a symbol and a colour.
  await win.click('.hm-panel button:has-text("New marker type")')
  await win.fill('input[aria-label="Marker type name"]', 'Sniper nest')
  await win.click('.hm-glyphs button[aria-label="Symbol ☠"]')
  await win.click('.hm-colours button[aria-label="Colour #c76bff"]')
  await win.click('.hm-type-form button:has-text("Add the marker type")')
  await win.waitForSelector('.hm-marker-types li >> text=Sniper nest', { timeout: 5_000 })
  // Placed on the map: its symbol, in its colour.
  await win.click('.dz-mark-kinds button:has-text("Sniper nest")')
  const mb = await win.locator('.pin-map').boundingBox()
  const img = await win.locator('.pin-layer img').boundingBox()
  const at = (fx, fy) => ({ x: img.x - mb.x + img.width * fx, y: img.y - mb.y + img.height * fy })
  await win.locator('.pin-map').click({ position: at(0.3, 0.3) })
  const marker = win.locator('.pin-map .pin.pin-own')
  await marker.waitFor({ timeout: 5_000 })
  assert((await marker.locator('.pin-glyph').textContent()) === '☠', 'its symbol')
  const bg = await marker.locator('.pin-glyph').evaluate((e) => getComputedStyle(e).backgroundColor)
  assert(bg === 'rgb(199, 107, 255)', `its colour: ${bg}`)
  // Edited: its name and a note.
  await marker.click()
  await win.click('.hm-selected button:has-text("Edit")')
  await win.fill('input[aria-label="Marker name"]', 'Mill roof')
  await win.fill('input[aria-label="Marker note"]', 'two of them last raid')
  await win.click('.hm-pin-edit button:has-text("Save")')
  await win.waitForSelector('.hm-selected b:text-is("Mill roof")', { timeout: 5_000 })
  // Moved: the next click is its new spot.
  const before = await marker.boundingBox()
  await win.click('.hm-selected button:has-text("Move")')
  await win.waitForSelector('text=/Click the map where Mill roof goes/', { timeout: 5_000 })
  await win.locator('.pin-map').click({ position: at(0.6, 0.6) })
  await win.waitForSelector('text=/^Moved: Mill roof\\./', { timeout: 5_000 })
  const after = await marker.boundingBox()
  assert(after.x - before.x > img.width * 0.2 && after.y - before.y > img.height * 0.2, `moved: ${JSON.stringify([before, after])}`)
  // Hidden and shown again by its type.
  const show = win.locator('.hm-panel label:has-text("Sniper nest") input[type="checkbox"]')
  await show.uncheck()
  assert((await win.locator('.pin-map .pin.pin-own').count()) === 0, 'hidden')
  await show.check()
  await marker.waitFor({ timeout: 5_000 })
  // The type changed: its markers follow.
  await win.click('.hm-marker-types button[aria-label="Edit the marker type Sniper nest"]')
  await win.click('.hm-glyphs button[aria-label="Symbol ⚑"]')
  await win.click('.hm-type-form button:has-text("Save")')
  await win.waitForFunction(() => document.querySelector('.pin-map .pin.pin-own .pin-glyph')?.textContent === '⚑', null, { timeout: 5_000 })
  // A squad code carries the type: with the type and the marker gone, pasting the code brings both back.
  await win.click('.hm-panel button:has-text("Share with squad")')
  await win.waitForTimeout(300)
  let code = await app.evaluate(({ clipboard }) => clipboard.readText())
  if (!code.startsWith('SLPINS1:')) code = await win.inputValue('input[aria-label="Paste a pins code"]')
  assert(code.startsWith('SLPINS1:'), `a squad code: ${code.slice(0, 20)}`)
  await win.click('.hm-marker-types button[aria-label="Delete the marker type Sniper nest"]')
  await win.waitForSelector('text=/its markers stay, as notes/', { timeout: 5_000 })
  assert((await win.locator('.pin-map .pin.pin-own').count()) === 0, 'the marker is a note now')
  await win.click('.dz-mark-list button[aria-label="Remove Mill roof"]')
  await win.fill('input[aria-label="Paste a pins code"]', code)
  await win.click('.hm-panel button:has-text("Add pins")')
  await win.waitForSelector('text=/^Added \\d+ pins?\\./', { timeout: 5_000 })
  await win.waitForSelector('.hm-marker-types li >> text=Sniper nest', { timeout: 5_000 })
  await win.waitForFunction(() => document.querySelector('.pin-map .pin.pin-own .pin-glyph')?.textContent === '⚑', null, { timeout: 5_000 })
  // Kept: after a restart of the window the type and the marker are there.
  await win.reload()
  await win.waitForSelector('nav >> text=Map', { timeout: 30_000 })
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.click('.hm-side-tabs button:has-text("Pins")')
  await win.waitForSelector('.hm-marker-types li >> text=Sniper nest', { timeout: 10_000 })
  await win.waitForFunction(() => document.querySelector('.pin-map .pin.pin-own .pin-glyph')?.textContent === '⚑', null, { timeout: 10_000 })
  await win.waitForSelector('.dz-mark-list >> text=Mill roof', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-markers.png') })
})

await check('HUNGER map image: Save image writes the map as it shows, your marker in it, with the strip under it, where the save dialog says', async () => {
  const file = join(userData, 'saved-map.png')
  await app.evaluate(({ dialog }, f) => {
    dialog.showSaveDialog = async () => ({ canceled: false, filePath: f })
  }, file)
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map .pin.pin-own', { timeout: 5_000 })
  await win.click('.pin-map-tools button:has-text("Whole map")')
  await win.click('.hm-toolbar button:has-text("Save image")')
  await win.waitForSelector('text=/^Saved saved-map\\.png\\./', { timeout: 10_000 })
  const box = await win.locator('.pin-map').boundingBox()
  const pin = await win.locator('.pin-map .pin.pin-own .pin-glyph').boundingBox()
  const size = await app.evaluate(({ nativeImage }, f) => nativeImage.createFromPath(f).getSize(), file)
  const k = size.width / box.width
  assert(k >= 0.99 && Math.abs(size.height - Math.round(box.height * k) - Math.round(30 * k)) <= 3, `picture ${size.width}×${size.height} for a box of ${box.width}×${box.height}`)
  // Your marker is in the picture, in its purple, where it sits on the map.
  const area = { f: file, x0: Math.round((pin.x - box.x) * k), y0: Math.round((pin.y - box.y) * k), x1: Math.round((pin.x - box.x + pin.width) * k), y1: Math.round((pin.y - box.y + pin.height) * k) }
  const purple = await app.evaluate(({ nativeImage }, a) => {
    const img = nativeImage.createFromPath(a.f)
    const { width } = img.getSize()
    const b = img.toBitmap()
    let n = 0
    for (let y = a.y0; y < a.y1; y++)
      for (let x = a.x0; x < a.x1; x++) {
        const i = (y * width + x) * 4
        const near = (r, g, bl) => Math.abs(r - 199) < 40 && Math.abs(g - 107) < 40 && Math.abs(bl - 255) < 40
        if (near(b[i + 2], b[i + 1], b[i]) || near(b[i], b[i + 1], b[i + 2])) n++
      }
    return n
  }, area)
  copyFileSync(file, join(out, 'hunger-map-saved.png'))
  await win.screenshot({ path: join(out, 'hunger-map-saving.png') })
  assert(purple > 20, `the marker's purple in the picture: ${purple} pixels`)
  return { picture: `${size.width} × ${size.height}`, purple }
})

await check('HUNGER expedition log: died at a named place by voice, got out by the button, where it ended marked on the map, the numbers on Progress, kept after a restart, and not kept with "Remember my games" off', async () => {
  await settings({ saveTendencies: true, context: { hunger: { map: 'Sombre Forest', raidMinutes: 25 } } })
  await win.click('nav >> text=Companion')
  const say = async (q, reply) => {
    await win.fill('.comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector(`.comp-msg:has(.comp-you:text-is("${q}")) .comp-bot >> text=${reply}`, { timeout: 5_000 })
  }
  await say('raid started', '/left in the raid/')
  await say('picked up 3 flour', '/Picked up: 3/')
  // Said out loud: the haul is lost, the raid is logged where it ended.
  await say('I died at Pale Quarry', '/Logged: died near Pale Quarry\./')
  // The quick questions pop up at once, one at a time, each with Skip: kills, then what killed you (the place was said).
  await win.waitForSelector('.rq .eyebrow >> text=/^Quick questions · 1 of \\d+$/', { timeout: 5_000 })
  await win.waitForSelector('.rq h2 >> text=Died · Sombre Forest', { timeout: 5_000 })
  await win.click('.rq [aria-label="Your kills"] button:text-is("2")')
  await win.waitForSelector('.rq h3 >> text=What killed you?', { timeout: 5_000 })
  await win.click('.rq [aria-label="What killed you?"] button:text-is("Players")')
  while (await win.locator('.rq').count()) await win.click('.rq .rq-foot button:has-text("Skip"), .rq .rq-foot button:has-text("Finish")')
  // The Map tab: its mark, a cross, where Pale Quarry is.
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map img', { timeout: 5_000 })
  await win.click('.pin-map-tools button:has-text("Whole map")')
  await win.waitForSelector('.re-mark[data-end="died"]', { timeout: 5_000 })
  // The button: got out, then where it ended marked with a click.
  await win.click('.hm-side-tabs button:has-text("Raid")')
  await win.click('.hm-raid-end button:has-text("Got out")')
  await skipAsk()
  await win.waitForSelector('.hm-last-end >> text=/^Logged: Got out on Sombre Forest, just now/', { timeout: 5_000 })
  await win.click('.hm-last-end button:has-text("Mark where it ended")')
  await win.waitForSelector('text=/Click the map where the raid ended/', { timeout: 5_000 })
  const mb = await win.locator('.pin-map').boundingBox()
  const img = await win.locator('.pin-layer img').boundingBox()
  await win.locator('.pin-map').click({ position: { x: img.x - mb.x + img.width * 0.69, y: img.y - mb.y + img.height * 0.69 } })
  await win.waitForSelector('text=/^Marked where the raid ended, near Black Wood Mill\./', { timeout: 5_000 })
  await win.waitForSelector('.re-mark[data-end="extracted"]', { timeout: 5_000 })
  // Its mark sits where it was clicked on the picture, and a click on it tells that raid. Measured against the
  // picture as it is now: the prompt above the map goes once the mark is placed, and the map moves up with it.
  const mark = await win.locator('.re-mark[data-end="extracted"] circle').boundingBox()
  const pic = await win.locator('.pin-layer img').boundingBox()
  const want = { x: pic.x + pic.width * 0.69, y: pic.y + pic.height * 0.69 }
  assert(Math.abs(mark.x + mark.width / 2 - want.x) < 4 && Math.abs(mark.y + mark.height / 2 - want.y) < 4, `the mark where it was clicked: ${JSON.stringify([mark, want])}`)
  await win.click('.hm-side-tabs button:has-text("Layers")')
  await win.waitForSelector('.hm-ends >> text=/2 on Sombre Forest/', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-raid-ends.png') })
  // Asked: the numbers from the log.
  await win.click('nav >> text=Companion')
  await say('how am I doing', '/^2 expeditions logged: out alive from 1 \\(50%\\)\\./')
  // Progress: the tiles, the map's row, the latest two, a note added.
  await win.click('nav >> text=Progress')
  await win.waitForSelector('.hx .hx-stat >> text=expeditions logged', { timeout: 5_000 })
  const tiles = await win.locator('.hx .hx-stat-value').allTextContents()
  assert(tiles[0] === '2' && tiles[1] === '50%' && tiles[3] === '3', `the tiles: ${tiles.join(' | ')}`)
  await win.waitForSelector('.hx-table th[scope="row"]:text-is("Sombre Forest")', { timeout: 5_000 })
  const rows = win.locator('.hx-list .hx-row')
  assert((await rows.count()) === 2, `two in the log: ${await rows.count()}`)
  assert(/^Got out on Sombre Forest near Black Wood Mill/.test(await rows.nth(0).locator('.hx-title').textContent()), 'the latest first')
  assert(/^Died on Sombre Forest near Pale Quarry/.test(await rows.nth(1).locator('.hx-title').textContent()), 'the death second')
  assert(/3 items lost: Flour ×3/.test(await rows.nth(1).locator('.hx-what').textContent()), 'the haul lost')
  await rows.nth(1).locator('button:has-text("Note")').click()
  await win.fill('input[aria-label="Expedition note"]', 'to a trio on the ridge')
  await win.click('.hx-note-form button:has-text("Save")')
  await win.waitForSelector('.hx-note >> text=to a trio on the ridge', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-expeditions.png'), fullPage: true })
  // Kept: after a restart of the window the log is there, the note too.
  await win.reload()
  await win.waitForSelector('nav >> text=Progress', { timeout: 30_000 })
  await win.click('nav >> text=Progress')
  await win.waitForSelector('.hx-note >> text=to a trio on the ridge', { timeout: 10_000 })
  assert((await win.locator('.hx-list .hx-row').count()) === 2, 'both kept')
  // "Remember my games" off: the log shows what was kept, says it is not saved, and a new raid lasts only until the app closes.
  await settings({ saveTendencies: false })
  await win.click('nav >> text=Progress')
  await win.waitForSelector('.hx >> text=/"Remember my games" is off/', { timeout: 10_000 })
  await win.click('nav >> text=Map')
  await win.click('.hm-side-tabs button:has-text("Raid")')
  await win.click('.hm-raid-end button:has-text("Died")')
  await skipAsk()
  await win.click('nav >> text=Progress')
  await win.waitForFunction(() => document.querySelectorAll('.hx-list .hx-row').length === 3, null, { timeout: 5_000 })
  await win.reload()
  await win.waitForSelector('nav >> text=Progress', { timeout: 30_000 })
  await win.click('nav >> text=Progress')
  await win.waitForSelector('.hx-list .hx-row', { timeout: 10_000 })
  assert((await win.locator('.hx-list .hx-row').count()) === 2, 'the raid logged with it off is not kept')
  return { tiles: tiles.join(' | ') }
})

await check('HUNGER map quiz: Find it scores a click in metres and shows the place, Name it marks a spot to name, names and pins hidden during a round, what you know kept', async () => {
  const { FOREST } = await import('../test/hungerAtlas.ts')
  const places = FOREST.spots.filter((s) => s.c === 'location' && !s.u)
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map img', { timeout: 5_000 })
  await win.click('.hm-side-tabs button:has-text("Quiz")')
  await win.locator('.mq-kinds label:has-text("Balloons") input').uncheck()
  await win.click('.mq button:has-text("Start a round")')
  await win.waitForSelector('.mq-ask >> text=/Click where/', { timeout: 5_000 })
  // During a round the map gives nothing away: no pins, no names drawn, no hover line.
  assert((await win.locator('.pin-map .pin').count()) === 0, 'pins hidden')
  assert((await win.locator('.pin-map .hz-label').count()) === 0, 'names hidden')
  const mb = await win.locator('.pin-map').boundingBox()
  const img = await win.locator('.pin-layer img').boundingBox()
  const at = (fx, fy) => ({ x: img.x - mb.x + img.width * fx, y: img.y - mb.y + img.height * fy })
  // Find it: a click on the place itself is spot on, and the place is shown.
  const name = await win.locator('.mq-ask b').textContent()
  const spot = places.find((p) => p.n === name)
  assert(spot, `a place on the map: ${name}`)
  await win.locator('.pin-map').click({ position: at(spot.x, spot.y) })
  await win.waitForSelector(`.mq-said.ok >> text=/Spot on: \\d+ m from ${name}\\./`, { timeout: 5_000 })
  await win.waitForSelector('.mq-answer.ok', { timeout: 5_000 })
  await win.click('.mq button:has-text("Next")')
  // A click far from the next one is a miss, with the way to it.
  const name2 = await win.locator('.mq-ask b').textContent()
  const spot2 = places.find((p) => p.n === name2)
  await win.locator('.pin-map').click({ position: at(spot2.x > 0.5 ? 0.02 : 0.98, spot2.y > 0.5 ? 0.02 : 0.98) })
  await win.waitForSelector(`.mq-said.miss >> text=/Not this time: ${name2} is/`, { timeout: 5_000 })
  await win.waitForSelector('.mq-line.miss', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-quiz-find.png') })
  await win.click('.mq button:has-text("Stop the round")')
  // Name it: the marked spot's name picked from four.
  await win.click('.mq [role="radio"]:has-text("Name it")')
  await win.click('.mq button:has-text("Start a round")')
  await win.waitForSelector('.mq-target', { timeout: 5_000 })
  // Measured against the picture as it is now (the map can have moved since the Find it round).
  const t = await win.locator('.mq-target .mq-target-dot').boundingBox()
  const pic = await win.locator('.pin-layer img').boundingBox()
  const fx = (t.x + t.width / 2 - pic.x) / pic.width
  const fy = (t.y + t.height / 2 - pic.y) / pic.height
  const right = places.reduce((a, b) => (Math.hypot(b.x - fx, b.y - fy) < Math.hypot(a.x - fx, a.y - fy) ? b : a))
  const choices = await win.locator('.mq-choice').allTextContents()
  assert(choices.length === 4 && choices.includes(right.n), `four names with ${right.n}: ${choices.join(' | ')}`)
  await win.click(`.mq-choice:text-is("${right.n}")`)
  await win.waitForSelector(`.mq-said.ok >> text=Right: ${right.n}.`, { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-quiz-name.png') })
  await win.click('.mq button:has-text("Stop the round")')
  // Off the quiz the map is as it was: pins back.
  await win.waitForSelector('.pin-map .pin', { timeout: 5_000 })
  const known = await win.locator('.mq >> text=/You know \\d+ of the \\d+/').textContent()
  const n = Number(known.match(/You know (\d+)/)[1])
  // Right last time: the first Find it and the Name it (the miss in between is not known, unless Name it asked it again).
  const want = new Set([name, right.n]).size
  assert(n === want, `${want} known: ${known}`)
  // Kept after a restart of the window.
  await win.reload()
  await win.waitForSelector('nav >> text=Map', { timeout: 30_000 })
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.click('.hm-side-tabs button:has-text("Quiz")')
  await win.locator('.mq-kinds label:has-text("Balloons") input').uncheck()
  await win.waitForSelector(`.mq >> text=/You know ${n} of the/`, { timeout: 10_000 })
  return { known }
})

await check('HUNGER raid planner: the quests you are on ticked, one route that fits the raid time from the spawn to a balloon, drawn, the packing list, a shorter raid leaves a quest out, "plan my raid" said', async () => {
  const say = async (q, reply) => {
    await win.fill('.comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector(`.comp-msg:has(.comp-you:text-is("${q}")) .comp-bot >> text=${reply}`, { timeout: 5_000 })
  }
  await win.click('nav >> text=Companion')
  // The Quests tab's own example, then one more, and the ham one of them needs.
  await say("I'm on the watchtowers quest", '/^On it: Along The Watchtowers\\./')
  await say("I'm on the bait the bloat quest", '/^On it: Bait the Bloat\\./')
  await say('I have 1 grey ham in my stash', '/^Noted: 1 Grey Ham in your stash\\./')
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map img', { timeout: 5_000 })
  await win.click('.hm-side-tabs button:has-text("Plan")')
  // The quests you are on come ticked.
  for (const name of ['Along The Watchtowers', 'Bait the Bloat']) assert(await win.locator(`.rp-quest:has-text("${name}") input`).isChecked(), `${name} ticked`)
  await win.fill('.rp input[aria-label="Raid length in minutes"]', '30')
  await win.click('.rp button:has-text("Plan the raid")')
  await win.waitForSelector('.rp-fit >> text=/^About \\d+ min of your 30 \\(\\d+ min to spare\\)\\./', { timeout: 10_000 })
  await win.waitForSelector('.rp-start >> text=From the spawn near Black Wood Mill:', { timeout: 5_000 })
  assert((await win.locator('.rp-stops li').count()) === 5, 'five stops: four watchtowers and the camp')
  await win.waitForSelector('.rp-stops li:has-text("Galerius Tower") >> text=locked door: Gold Key', { timeout: 5_000 })
  await win.waitForSelector('.rp-out >> text=/^Then out: Balloon /', { timeout: 5_000 })
  // On the map: the stops numbered, a leg to each, the way out.
  await win.waitForFunction(() => document.querySelectorAll('.pin-map .hz-step').length === 5, null, { timeout: 5_000 })
  assert((await win.locator('.pin-map .hz-path-run').count()) === 5, 'a leg to each stop')
  await win.waitForSelector('.pin-map .hz-path-extract', { timeout: 5_000 })
  // The packing list: the ham to bring, with what you have.
  await win.waitForSelector('.rp-pack li.rp-short:has-text("3 × Grey Ham") >> text=you have 1', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-raid-plan.png') })
  await win.locator('.rp-pack').scrollIntoViewIfNeeded()
  await win.locator('.rp').screenshot({ path: join(out, 'hunger-raid-plan-panel.png') })
  // A shorter raid: the quest that costs the most is left out, and said.
  await win.fill('.rp input[aria-label="Raid length in minutes"]', '8')
  await win.click('.rp button:has-text("Plan the raid")')
  await win.waitForSelector('.rp-left >> text=/Along The Watchtowers \\(about \\d+ min more\\)/', { timeout: 10_000 })
  assert((await win.locator('.rp-stops li').count()) === 1, 'one stop left')
  await win.waitForFunction(() => document.querySelectorAll('.pin-map .hz-step').length === 1, null, { timeout: 5_000 })
  // Said out loud: the same planner through the quests you are on; the Plan tab shows it.
  await win.click('nav >> text=Companion')
  await say('plan my raid on sombre forest', '/^Raid plan on Sombre Forest, from /')
  await win.click('nav >> text=Map')
  await win.click('.hm-side-tabs button:has-text("Plan")')
  await win.waitForSelector('.rp-fit >> text=/^About \\d+ min of your \\d+/', { timeout: 5_000 })
  // Cleared: the route is off the tab and the map.
  await win.click('.rp button:has-text("Clear the plan")')
  await win.waitForFunction(() => !document.querySelector('.rp-route') && !document.querySelector('.pin-map .hz-step'), null, { timeout: 5_000 })
  return { stops: 5 }
})

await check('HUNGER main screen: opens first with the map, the Companion and your quests together, quests plotted, one ticked done comes off the map, the raid timer and the end of the raid along the top', async () => {
  // A fresh start with HUNGER chosen opens on the Main screen.
  await settings({})
  await win.waitForSelector('nav button[aria-current="page"]:has-text("Main screen")', { timeout: 5_000 })
  for (const part of ['.pin-map', '.comp-chat input[aria-label="Ask the coach"]', '.qn']) {
    await win.waitForSelector(`.hunger-main ${part}`, { timeout: 10_000 })
    assert((await win.locator(`.hunger-main ${part}`).count()) === 1, `one ${part} on the Main screen`)
  }
  await win.click('.hunger-main .hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.hunger-main .pin-map img', { timeout: 5_000 })
  // The quests you are on (from the raid planner check), each with where to go and what it is short of.
  const list = '.qn-list[aria-label="Quests you are on"]'
  await win.waitForSelector(`${list} .qn-q:has-text("Along The Watchtowers") >> text=/Where.*Sombre Forest/`, { timeout: 5_000 })
  await win.waitForSelector(`${list} .qn-q:has-text("Bait the Bloat") .qn-short >> text=2 Grey Ham`, { timeout: 5_000 })
  // Next up, before the raid: where your quests are (the map being played pressed), what to take in (Bait the Bloat
  // leaves Grey Ham in the forest), and +1 counts one into the stash; the quick questions are for between raids.
  const nu = '.hunger-main .nu'
  await win.waitForSelector(`${nu} .nu-phase >> text=Before the raid`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-line >> text=2 of your quests are on Sombre Forest.`, { timeout: 5_000 })
  const pressed = (await win.locator(`${nu} .nu-map[aria-pressed="true"]`).textContent()).trim()
  assert(/^Sombre Forest\s*2$/.test(pressed), `the map being played is pressed with its 2 quests, not "${pressed}"`)
  await win.waitForSelector(`${nu} ul[aria-label="Take in"] li:has-text("Grey Ham") .nu-count >> text=1/3`, { timeout: 5_000 })
  await win.click(`${nu} button[aria-label="Add one Grey Ham"]`)
  await win.waitForSelector(`${nu} .nu-said >> text=Grey Ham: 2 in your stash. 1 more for Bait the Bloat.`, { timeout: 5_000 })
  await win.waitForSelector(`${list} .qn-q:has-text("Bait the Bloat") .qn-short >> text=1 Grey Ham`, { timeout: 5_000 })
  const chip = (q) => `.hunger-main .askbox .suggestions .chip:text-is("${q}")`
  assert((await win.locator(chip('Plan my raid')).count()) === 1, 'the between-raids quick questions')
  // Plot on map: every quest you are on, drawn.
  await win.click('.qn button:has-text("Plot on map")')
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Your quests · 5 on the map/', { timeout: 5_000 })
  assert((await win.locator('.qn button[aria-pressed="true"]:has-text("Plot on map")').count()) === 1, 'Plot on map shows it is on')
  assert((await win.locator(`${list} .qn-q.on-map`).count()) === 2, 'both quests marked as on the map')
  const watchtowersDrawn = () => win.evaluate(() => [...document.querySelectorAll('.pin-map .hz-answer title')].filter((t) => t.textContent.includes('Along The Watchtowers')).length)
  assert((await watchtowersDrawn()) === 4, `four watchtowers drawn, not ${await watchtowersDrawn()}`)
  await win.screenshot({ path: join(out, 'hunger-main.png') })
  // Done hands in what the quest needs: its Grey Ham comes out of the stash. Undo puts it all back, map included.
  await win.click(`${list} .qn-q:has-text("Bait the Bloat") button:has-text("Done")`)
  await win.waitForSelector('.qn-said >> text=Bait the Bloat: done. It is off the map. 2 Grey Ham taken out of your stash.', { timeout: 5_000 })
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Along The Watchtowers · 4 on the map/', { timeout: 5_000 })
  await win.click('.qn .qn-said-row button:has-text("Undo")')
  await win.waitForSelector('.qn-said >> text=Bait the Bloat: not done after all. Its items are back.', { timeout: 5_000 })
  await win.waitForSelector(`${list} .qn-q:has-text("Bait the Bloat") .qn-short >> text=1 Grey Ham`, { timeout: 5_000 })
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Your quests · 5 on the map/', { timeout: 5_000 })
  assert((await win.locator('.qn .qn-said-row button:has-text("Undo")').count()) === 0, 'Undo goes once used')
  // Ticked done: off the list and off the map, the other quest still drawn.
  await win.click(`${list} .qn-q:has-text("Along The Watchtowers") button:has-text("Done")`)
  await win.waitForSelector('.qn-said >> text=Along The Watchtowers: done. It is off the map.', { timeout: 5_000 })
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Bait the Bloat · 1 on the map/', { timeout: 5_000 })
  assert((await watchtowersDrawn()) === 0, 'the done quest is off the map')
  assert((await win.locator(`${list} .qn-q`).count()) === 1, 'one quest left on the list')
  // A quest you start, said to the Companion beside the map, goes on the drawing too.
  const say = async (q, reply) => {
    await win.fill('.hunger-main .comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector(`.hunger-main .comp-msg:has(.comp-you:text-is("${q}")) .comp-bot >> text=${reply}`, { timeout: 5_000 })
  }
  await say("I'm on the sweet sylvette quest", '/^On it: Sweet Sylvette\\./')
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Your quests · 2 on the map/', { timeout: 5_000 })
  assert((await win.locator(`${list} .qn-q`).count()) === 2, 'two quests on the list')
  // Said done, then said not done: its Grey Ham goes and comes back, and you are on it again.
  await say('finished bait the bloat', '/^Ticked off: Bait the Bloat\\. 2 Grey Ham taken out of your stash\\./')
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Sweet Sylvette · 1 on the map/', { timeout: 5_000 })
  await say('not done bait the bloat', '/^Unticked: Bait the Bloat\\. Its items are back\\./')
  await win.waitForSelector(`${list} .qn-q:has-text("Bait the Bloat") .qn-short >> text=1 Grey Ham`, { timeout: 5_000 })
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Your quests · 2 on the map/', { timeout: 5_000 })
  // The Companion's card beside the map, its answer not repeated over the map.
  // The boss, not the lore note of the same name.
  await say('how do I beat Pitchskin', '/^Pitchskin: Elite Brute/')
  await win.waitForSelector('.hunger-main .comp-screen h2 >> text=Pitchskin', { timeout: 5_000 })
  assert((await win.locator('.hunger-main .hm-answer').count()) === 0, 'no second copy of the answer over the map')
  // The raid along the top: the timer, then the end of the raid. Starting it draws your quests by itself.
  await win.click('.qn button:has-text("Plot on map")')
  await win.waitForSelector('.qn-said >> text=Your quests are off the map.', { timeout: 5_000 })
  await win.waitForFunction(() => !document.querySelector('.hunger-main .hm-showing'), null, { timeout: 5_000 })
  await win.click('.hmain-bar button:has-text("Start raid")')
  await win.waitForSelector('.hmain-time >> text=/^\\d+:\\d\\d left$/', { timeout: 5_000 })
  await win.waitForSelector('nav button:has-text("Main screen") .count >> text=◷', { timeout: 5_000 })
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Your quests · 2 on the map/', { timeout: 5_000 })
  // Next up in the raid: the time, what to look out for, +1 into this raid's haul with about what it is worth.
  await win.waitForSelector(`${nu} .nu-phase >> text=In the raid`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-time >> text=/^\\d+ min left: time for your quests\\.$/`, { timeout: 5_000 })
  assert((await win.locator(chip('How long left?')).count()) === 1, 'the in-raid quick questions')
  await win.click(`${nu} button[aria-label="Picked up one Grey Ham"]`)
  await win.waitForSelector(`${nu} .nu-said >> text=Grey Ham: 1 on you, 2 in your stash. Enough for Bait the Bloat.`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} ul[aria-label="Carrying"] li >> text=1 Grey Ham`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-worth >> text=1 item, about 26 copper.`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} >> text=Your quests have every item they need.`, { timeout: 5_000 })
  await win.click('.hmain-bar button:has-text("Stop")')
  await win.waitForSelector('.hmain-bar button:has-text("Start raid")', { timeout: 5_000 })
  await win.click('.hmain-bar button:has-text("Got out")')
  await skipAsk()
  await win.waitForSelector('.hmain-note >> text=/^Added 1 item from this raid to your stash, about 26 copper\\. Logged in your expeditions/', { timeout: 5_000 })
  await win.waitForSelector('.hmain-glance >> text=/\\d+ raids? logged: \\d+ got out/', { timeout: 5_000 })
  // Next up after the raid: what it brought out, the quest that now has what it needs, and where to go next.
  await win.waitForSelector(`${nu} .nu-phase >> text=After the raid`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .recap h3 >> text=Got out · Sombre Forest`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .recap ul[aria-label="Brought out"] li >> text=1 Grey Ham`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .recap >> text=1 item, about 26 copper.`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-line >> text=/Ready Bait the Bloat: you have what it needs\\./`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-line >> text=/Next raid Sombre Forest has 2 of your quests \\(the map you have picked\\)\\./`, { timeout: 5_000 })
  // Your stash, item by item: the Grey Ham a quest you are on needs is under Need next.
  await win.waitForSelector(`${nu} .nu-stash summary >> text=/\\d+ needed next · \\d+ to save · \\d+ you don’t need/`, { timeout: 5_000 })
  await win.click(`${nu} .nu-stash summary`)
  await win.waitForSelector(`${nu} .nu-stash ul[aria-label="Need next"] li:has-text("Grey Ham")`, { timeout: 5_000 })
  // The end of the raid clears the drawing; Plot on map draws the quests you are on again, the done one left out.
  await win.waitForFunction(() => !document.querySelector('.hunger-main .hm-showing'), null, { timeout: 5_000 })
  await win.click('.qn button:has-text("Plot on map")')
  await win.waitForSelector('.hunger-main .hm-showing >> text=/^Your quests · 2 on the map/', { timeout: 5_000 })
  assert((await watchtowersDrawn()) === 0, 'the done quest is left out')
  return { plotted: 5, afterDone: 1, afterStart: 2, carried: 1 }
})

await check('HUNGER level marks: a way down and a key room marked on The Pit II from the level set, counted on its level button, asked for, a type restyled, every level shared in one code and pasted back', async () => {
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  const levelBtn = (name) => `[aria-label="Levels of Sombre Forest"] button[aria-label="${name}"]`
  await win.click(levelBtn('The Pit II'))
  await win.waitForSelector('.pin-map img', { timeout: 5_000 })
  await win.click('.hm-side-tabs button:has-text("Pins")')
  await win.waitForSelector('.hm-level-marks >> text=/Nothing marked on The Pit II yet\./', { timeout: 5_000 })
  const place = async (type, fx, fy) => {
    await win.click(`.hm-level-marks button:has-text("${type}")`)
    const mb = await win.locator('.pin-map').boundingBox()
    const img = await win.locator('.pin-layer img').boundingBox()
    await win.locator('.pin-map').click({ position: { x: img.x - mb.x + img.width * fx, y: img.y - mb.y + img.height * fy } })
  }
  // Marked from the level set: each becomes a marker type of yours, and the level's button counts them.
  await place('Way down', 0.3, 0.5)
  await win.waitForSelector('.hm-level-marks >> text=/Marked on The Pit II: 1 way down\./', { timeout: 5_000 })
  await place('Key room', 0.6, 0.45)
  await win.waitForSelector('.hm-level-marks >> text=/Marked on The Pit II: 1 way down and 1 key room\./', { timeout: 5_000 })
  await win.waitForSelector('.hm-marker-types li >> text=Way down', { timeout: 5_000 })
  await win.waitForSelector('.hm-marker-types li >> text=Key room', { timeout: 5_000 })
  assert((await win.locator(`${levelBtn('The Pit II')} .hm-level-n`).textContent()) === '2', 'two marks on its button')
  // Asked on the level: answered from your own marks.
  const askMap = async (q) => {
    await win.fill('input[aria-label="Ask the map"]', q)
    await win.press('input[aria-label="Ask the map"]', 'Enter')
  }
  await askMap('where is the way down')
  await win.waitForSelector('text=/^On The Pit II: 1 way down marked\. Shown on the map\./', { timeout: 5_000 })
  await askMap('where is the boss')
  await win.waitForSelector('text=/^No boss room marked on The Pit II yet\./', { timeout: 5_000 })
  // A type of the set restyled like any of yours: its marks follow.
  await win.click('.hm-marker-types button[aria-label="Edit the marker type Way down"]')
  await win.click('.hm-glyphs button[aria-label="Symbol ⚑"]')
  await win.click('.hm-type-form button:has-text("Save")')
  await win.waitForFunction(() => [...document.querySelectorAll('.hm-level-marks button')].some((b) => b.textContent?.includes('⚑') && b.textContent.includes('Way down')), null, { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-level-marks.png') })
  // A second level, then every level under the map in one code.
  await win.click(levelBtn('First Cave Location'))
  await win.waitForSelector('.hm-level-marks >> text=/Nothing marked on First Cave Location yet\./', { timeout: 5_000 })
  await place('Way up', 0.5, 0.5)
  await win.waitForSelector('.hm-level-marks >> text=/Marked on First Cave Location: 1 way up\./', { timeout: 5_000 })
  await win.waitForSelector('.hm-panel >> text=/2 levels under Sombre Forest, in one code/', { timeout: 5_000 })
  await win.click('.hm-panel button:has-text("Share every level\'s marks (3)")')
  await win.waitForTimeout(300)
  let code = await app.evaluate(({ clipboard }) => clipboard.readText())
  if (!code.startsWith('SLPINS1:')) code = await win.inputValue('input[aria-label="Paste a pins code"]')
  assert(code.startsWith('SLPINS1:'), `a squad code: ${code.slice(0, 20)}`)
  // Gone from both levels, then pasted back: each lands on its own level.
  await win.click('.dz-mark-list button[aria-label="Remove Way up"]')
  await win.click(levelBtn('The Pit II'))
  await win.click('.dz-mark-list button[aria-label="Remove Way down"]')
  await win.click('.dz-mark-list button[aria-label="Remove Key room"]')
  await win.waitForSelector('.hm-level-marks >> text=/Nothing marked on The Pit II yet\./', { timeout: 5_000 })
  assert(!(await win.locator('.hm-levels .hm-level-n').count()), 'no counts with the marks gone')
  await win.fill('input[aria-label="Paste a pins code"]', code)
  await win.click('.hm-panel button:has-text("Add pins")')
  await win.waitForSelector('text=/^Added 3 pins\./', { timeout: 5_000 })
  await win.waitForSelector('.hm-level-marks >> text=/Marked on The Pit II: 1 way down and 1 key room\./', { timeout: 5_000 })
  assert((await win.locator(`${levelBtn('First Cave Location')} .hm-level-n`).textContent()) === '1', 'the cave has its mark back')
  return { marks: 3, levels: 2 }
})

await check('HUNGER map updates: one click asks the site about every map, fetches only the one that changed, and says so', async () => {
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.click('.hm-side-tabs button:has-text("Setup")')
  const askSite = async (want) => {
    await win.click('.hm-panel button:has-text("Check for map updates")')
    await win.waitForSelector(`text=${want}`, { timeout: 30_000 })
    await win.waitForSelector('.hm-panel button:has-text("Check for map updates"):not([disabled])', { timeout: 5_000 })
  }
  // Every map here came from the site in the checks before: nothing has changed there.
  await askSite('/^All \\d+ maps are the same as on hungermap\\.wiki\\./')
  // The site changes one level's picture: only that map is fetched again.
  writeFileSync(join(atlasDir, 'the-pit-ii-tiles', '0_0.png'), solidPng(64, 64, [200, 40, 160]))
  await askSite('/^Checked \\d+ maps with hungermap\\.wiki: \\d+ the same; 1 had changed on the site\\. Updated: The Pit II \\(picture\\)\\./')
  // Asked again: the new copy is the one the site serves.
  await askSite('/^All \\d+ maps are the same as on hungermap\\.wiki\\./')
  return { changed: 'The Pit II' }
})

await check('HUNGER phone or tablet: off until turned on, paired with the code shown, the map the Map tab shows with its pins, read only, refused under another name, gone when stopped', async () => {
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.click('[aria-label="Levels of Sombre Forest"] button[aria-label="The Pit II"]')
  await win.click('.hm-side-tabs button:has-text("Setup")')
  await win.click('.ss button:has-text("Show the map on a phone or tablet")')
  await win.waitForSelector('.ss .ss-code', { timeout: 5_000 })
  const code = (await win.locator('.ss .ss-code').textContent()).replace(/\s/g, '')
  assert(/^\d{6}$/.test(code), `a six-digit code: ${code}`)
  // The address to open is this PC's on its home network (none on a machine without one); the port is the same.
  const port = Number(await win.locator('.ss').getAttribute('data-port'))
  assert(port > 0, `the port: ${port}`)
  const urls = await win.locator('.ss .ss-url').allTextContents()
  assert(urls.every((u) => new RegExp(`^http://(10|172|192)\\.[\\d.]+:${port}$`).test(u)), `home network addresses: ${urls.join(' ')}`)
  const local = `http://127.0.0.1:${port}`
  // Nothing without pairing; a phone-sized browser pairs with the code and shows The Pit II with its marks.
  assert((await fetch(`${local}/api/view`)).status === 401, 'nothing without pairing')
  let shot = null
  // A phone-sized browser (E2E_CHROMIUM names one when Playwright's own is not installed); without one, the pairing is asked directly.
  const browser = await chromium.launch({ executablePath: process.env.E2E_CHROMIUM || (existsSync('/opt/pw-browsers/chromium') ? '/opt/pw-browsers/chromium' : undefined) }).catch(() => null)
  if (!browser) {
    const r = await fetch(`${local}/pair`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ code }) })
    const token = (await r.json()).token
    const view = await (await fetch(`${local}/api/view`, { headers: { authorization: `Bearer ${token}` } })).json()
    assert(view?.name === 'The Pit II', `the map on show: ${view?.name}`)
  }
  if (browser) {
    try {
      const phone = await browser.newPage({ viewport: { width: 390, height: 780 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true })
      await phone.goto(local)
      await phone.fill('#code', '000 000' === code ? '111111' : '000000')
      await phone.click('#pair-form button')
      await phone.waitForSelector('#err >> text=That is not the code on the PC.', { timeout: 5_000 })
      await phone.fill('#code', `${code.slice(0, 3)} ${code.slice(3)}`)
      await phone.click('#pair-form button')
      await phone.waitForSelector('#name >> text=The Pit II', { timeout: 5_000 })
      await phone.waitForFunction(() => document.querySelectorAll('#over circle').length >= 2 && document.getElementById('pic').naturalWidth > 0, null, { timeout: 5_000 })
      shot = join(out, 'hunger-phone.png')
      await phone.screenshot({ path: shot })
    } finally {
      await browser.close()
    }
  }
  // The app counts the device and shows a new code for the next one.
  await win.waitForSelector('.ss >> text=/^1 device paired\./', { timeout: 5_000 })
  assert((await win.locator('.ss .ss-code').textContent()).replace(/\s/g, '') !== code, 'a code pairs one device')
  // Under a name that points here from elsewhere: refused.
  const refused = await new Promise((resolve) => {
    const r = request({ host: '127.0.0.1', port, path: '/', headers: { host: `evil.example:${port}` } }, (res) => resolve(res.statusCode))
    r.on('error', () => resolve('closed'))
    r.end()
  })
  assert(refused === 403 || refused === 'closed', `another name refused: ${refused}`)
  // Stopped: nothing answers.
  await win.click('.ss button:has-text("Stop sharing")')
  await win.waitForSelector('.ss button:has-text("Show the map on a phone or tablet")', { timeout: 5_000 })
  assert(await fetch(`${local}/`).then(() => false, () => true), 'nothing answers once stopped')
  return { paired: browser ? 'phone browser' : 'no browser here', shot: !!shot }
})

/** A plain PNG (for the map-picture tests): w × h, in one colour when given, else a soft green gradient. */
function solidPng(w, h, rgb) {
  const row = Buffer.alloc(1 + w * 3)
  for (let x = 0; x < w; x++) row.set(rgb ?? [40, 60 + (x % 80), 30], 1 + x * 3)
  const raw = Buffer.concat(Array.from({ length: h }, () => row))
  const chunk = (type, data) => {
    const len = Buffer.alloc(4)
    len.writeUInt32BE(data.length)
    const td = Buffer.concat([Buffer.from(type), data])
    const crc = Buffer.alloc(4)
    crc.writeUInt32BE(zlib.crc32(td) >>> 0)
    return Buffer.concat([len, td, crc])
  }
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(w, 0)
  ihdr.writeUInt32BE(h, 4)
  ihdr.set([8, 2, 0, 0, 0], 8)
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))])
}


/** An RGBA PNG drawn by a function of (x, y) → [r, g, b, a]. */
function rgbaPng(w, h, px) {
  const raw = Buffer.alloc(h * (1 + w * 4))
  for (let y = 0; y < h; y++) {
    raw[y * (1 + w * 4)] = 0
    for (let x = 0; x < w; x++) raw.set(px(x, y), y * (1 + w * 4) + 1 + x * 4)
  }
  const chunk = (type, data) => {
    const len = Buffer.alloc(4)
    len.writeUInt32BE(data.length)
    const td = Buffer.concat([Buffer.from(type), data])
    const crc = Buffer.alloc(4)
    crc.writeUInt32BE(zlib.crc32(td) >>> 0)
    return Buffer.concat([len, td, crc])
  }
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(w, 0)
  ihdr.writeUInt32BE(h, 4)
  ihdr.set([8, 6, 0, 0, 0], 8)
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))])
}

/** Six made-up item pictures, each a different shape in two colours on a clear background, 64 px. */
const FAKE_ITEMS = [
  ['Flour', 'Food/T_UI_Item_Flour.png', (u, v) => (Math.hypot(u, v) < 0.8 ? (v < 0 ? [230, 220, 190] : [150, 120, 80]) : null)],
  ['Grey Ham', 'Food/T_UI_Item_GreyHam.png', (u, v) => (Math.abs(u) < 0.8 && Math.abs(v) < 0.5 ? (u < 0 ? [170, 60, 60] : [220, 170, 160]) : null)],
  ['Bezoar', 'Valuables/T_UI_Item_Bezoar.png', (u, v) => (Math.abs(u) + Math.abs(v) < 0.85 ? (u * v > 0 ? [60, 150, 70] : [20, 60, 30]) : null)],
  ['Brown Betty', 'Weapons/T_UI_Item_BrownBetty.png', (u, v) => (Math.abs(u + v) < 0.25 && Math.abs(u - v) < 1.6 ? (u > 0 ? [120, 80, 40] : [70, 70, 80]) : null)],
  ['Crude Ampoule', 'Ampoules/T_UI_Item_Crude.png', (u, v) => (Math.abs(u) < 0.3 && Math.abs(v) < 0.85 ? (v > 0.3 ? [200, 40, 50] : [200, 210, 230]) : null)],
  ['Ambrosia', 'Ampoules/T_UI_Item_Ambrosia.png', (u, v) => { const r = Math.hypot(u, v); return r < 0.85 && r > 0.45 ? (u > 0 ? [240, 200, 60] : [140, 90, 20]) : null }],
]
const fakePixel = (shape, size, x, y) => {
  const c = shape((x / size) * 2 - 1, (y / size) * 2 - 1)
  return c ? [...c, 255] : [0, 0, 0, 0]
}

/** A made-up stash in the game's layout, and what it adds up to. */
const STASH_SLOTS = [['Flour', 20], ['Grey Ham', 6], ['Bezoar', 1], ['Flour', 13], ['Crude Ampoule', 30], ['Brown Betty', 1], ['Ambrosia', 4], null, ['Bezoar', 7], ['Flour', 15], ['Grey Ham', 5]].map((s) => s && { shape: PICTURES[s[0]], count: s[1] })
const STASH_TOTALS = { Flour: 48, 'Grey Ham': 11, Bezoar: 8, 'Crude Ampoule': 30, 'Brown Betty': 1, Ambrosia: 4 }

/** The site's item list and pictures, as a folder (the shape hunger-codex.com serves). */
function writeItemPictures() {
  const rows = FAKE_ITEMS.map(([name, path], i) => `<a class="row" href="/items/fake-${i}/"><img class="thumb" src="/img/Items/${path}" alt="" width="128" height="128"><span class="t"><span class="n">${name}</span></span></a>`)
  // The list page needs at least 20 items to be taken: the rest share one picture of their own.
  for (let i = 0; i < 20; i++) rows.push(`<a href="/items/extra-${i}/"><img class="thumb" src="/img/Items/Lore/T_UI_Extra.png"><span class="n">Extra ${i}</span></a>`)
  writeFileSync(join(itemsDir, 'items.html'), `<html><body>${rows.join('\n')}</body></html>`)
  writeFileSync(join(itemsDir, 'Lore_T_UI_Extra.png'), rgbaPng(64, 64, (x, y) => ((x >> 3) + (y >> 3)) % 2 ? [90, 40, 140, 255] : [30, 90, 100, 255]))
  for (const [, path, shape] of FAKE_ITEMS) writeFileSync(join(itemsDir, path.replace(/\//g, '_')), rgbaPng(64, 64, (x, y) => fakePixel(shape, 64, x, y)))
}

await check('HUNGER item pictures and Scan my stash: the pictures downloaded on a click, shown in the lists, a stash screenshot read slot by slot on this PC and saved', async () => {
  writeItemPictures()
  // A screenshot of the stash: 4 × 2 slots of 80 px at (400, 200) on a 1280 × 720 screen; two slots empty.
  const layout = ['Flour', 'Flour', 'Grey Ham', 'Bezoar', 'Brown Betty', null, 'Crude Ampoule', null]
  const shot = join(out, 'hunger-stash-shot.png')
  writeFileSync(
    shot,
    rgbaPng(1280, 720, (x, y) => {
      const cx = Math.floor((x - 400) / 80)
      const cy = Math.floor((y - 200) / 80)
      if (x < 400 || y < 200 || cx > 3 || cy > 1) return [18, 15, 13, 255]
      const lx = (x - 400) % 80
      const ly = (y - 200) % 80
      if (lx < 2 || ly < 2) return [70, 60, 48, 255]
      const name = layout[cy * 4 + cx]
      const item = name && FAKE_ITEMS.find((f) => f[0] === name)
      if (item && lx >= 4 && lx < 76 && ly >= 4 && ly < 76) {
        const p = fakePixel(item[2], 72, lx - 4, ly - 4)
        if (p[3]) return [p[0], p[1], p[2], 255]
      }
      return [38, 33, 27, 255]
    }),
  )
  await settings({ profileId: 'hunger', profileModeId: 'expedition' })
  await win.click('nav >> text=Quests & stash')
  await win.click('.hq-stash button:has-text("Download item pictures")')
  await win.waitForSelector('.hq-stash .item-pics >> text=/\\d+ item pictures/', { timeout: 15_000 })
  await win.waitForSelector('.hq-stash .item-pics-strip .item-icon img', { timeout: 5_000 })
  // Scan: the screenshot picked, the grid drawn over its slots, read on this PC.
  await win.click('button:has-text("Scan my stash from the screen")')
  await win.waitForSelector('.scan', { timeout: 5_000 })
  await win.setInputFiles('.scan input[type=file]', shot)
  await win.waitForSelector('.scan-shot canvas', { state: 'visible', timeout: 5_000 })
  // Not the game's own layout: it says so, and the box is drawn by hand.
  await win.waitForSelector('.scan-grid-note >> text=No stash grid found', { timeout: 10_000 })
  await win.fill('.scan input[aria-label="Columns"]', '4')
  await win.fill('.scan input[aria-label="Rows"]', '2')
  const box = await win.locator('.scan-shot').boundingBox()
  await win.mouse.move(box.x + (box.width * 400) / 1280, box.y + (box.height * 200) / 720)
  await win.mouse.down()
  await win.mouse.move(box.x + (box.width * 600) / 1280, box.y + (box.height * 300) / 720, { steps: 4 })
  await win.mouse.move(box.x + (box.width * 720) / 1280, box.y + (box.height * 360) / 720, { steps: 4 })
  await win.mouse.up()
  await win.click('.scan button:has-text("Read the slots")')
  await win.waitForSelector('.scan-found h3 >> text=/^Found 5 items/', { timeout: 20_000 })
  await win.screenshot({ path: join(out, 'hunger-stash-scan.png') })
  const flour = (await win.locator('.scan-items li:has-text("Flour")').textContent()).replace(/\s+/g, ' ')
  assert((await win.inputValue('.scan input[aria-label="How many Flour"]')) === '2', `two slots of Flour: "${flour}"`)
  assert((await win.locator('.scan-cell.empty').count()) === 2, 'the two empty slots seen as empty')
  await win.click('.scan button:has-text("Save to my stash")')
  await win.waitForSelector('.scan-saved >> text=Saved 5 items to your stash.', { timeout: 5_000 })
  // The game's own layout: the grid found, the items and their stack counts read, nothing drawn or pressed.
  const auto = join(out, 'hunger-stash-auto.png')
  const f = stashFrame({ h: 1080, slots: STASH_SLOTS })
  writeFileSync(auto, rgbaPng(f.width, f.height, (x, y) => f.data.subarray((y * f.width + x) * 4, (y * f.width + x) * 4 + 4)))
  await win.setInputFiles('.scan input[type=file]', auto)
  await win.waitForSelector('.scan-grid-note >> text=Found your stash: 10 columns, 5 rows.', { timeout: 10_000 })
  await win.waitForSelector('.scan-found h3 >> text=/^Found 6 items/', { timeout: 20_000 })
  for (const [item, n] of Object.entries(STASH_TOTALS)) assert((await win.inputValue(`.scan input[aria-label="How many ${item}"]`)) === String(n), `${n} ${item}`)
  await win.locator('.scan').screenshot({ path: join(out, 'hunger-stash-scan-auto.png') })
  await win.click('.scan button[aria-label="Close"]')
  await win.waitForSelector('.hq-stash .hq-row:has-text("Bezoar") .item-icon img', { timeout: 5_000 })
  return { unsure: await win.locator('.scan-cell.unsure').count() }
})

await check('HUNGER map wheel: scrolling over the map zooms it in and out and never scrolls the page', async () => {
  await settings({ profileId: 'hunger', profileModeId: 'expedition' })
  await win.click('nav >> text=Main screen')
  await win.waitForSelector('.hunger-main .pin-map img', { timeout: 10_000 })
  const scroller = 'main'
  // Start here sits above the map: bring the map into view, then the page must not move.
  await win.locator('.hunger-main .pin-map').scrollIntoViewIfNeeded()
  const top0 = await win.evaluate((sel) => document.querySelector(sel).scrollTop, scroller)
  const width = () => win.evaluate(() => document.querySelector('.hunger-main .pin-layer').getBoundingClientRect().width)
  const before = await width()
  const m = await win.locator('.hunger-main .pin-map').boundingBox()
  await win.mouse.move(m.x + m.width / 2, m.y + Math.min(m.height / 2, 200))
  await win.mouse.wheel(0, -400)
  await win.waitForFunction((w) => document.querySelector('.hunger-main .pin-layer').getBoundingClientRect().width > w * 1.2, before, { timeout: 5_000 })
  const top = await win.evaluate((sel) => document.querySelector(sel).scrollTop, scroller)
  assert(top === top0, `the page did not scroll (scrolled ${top - top0} px)`)
  await win.mouse.wheel(0, 400)
  await win.waitForFunction((w) => document.querySelector('.hunger-main .pin-layer').getBoundingClientRect().width < w * 1.1, before, { timeout: 5_000 })
  assert((await win.evaluate((sel) => document.querySelector(sel).scrollTop, scroller)) === top0, 'still no page scroll zooming out')
  // Zooming out stops at the whole map (never a speck in the window), and a drag cannot pull it out of view.
  for (let i = 0; i < 6; i++) await win.mouse.wheel(0, 600)
  await win.waitForTimeout(200)
  const out = await width()
  assert(Math.abs(out - before) <= before * 0.02, `the whole map is as far out as it goes (${Math.round(out)} px, whole ${Math.round(before)} px)`)
  await win.mouse.down()
  await win.mouse.move(m.x + m.width / 2 + 400, m.y + 50, { steps: 5 })
  await win.mouse.up()
  const inView = await win.evaluate(() => {
    const box = document.querySelector('.hunger-main .pin-map')?.getBoundingClientRect()
    const pic = document.querySelector('.hunger-main .pin-layer').getBoundingClientRect()
    return box ? { l: pic.left - box.left, r: box.right - pic.right, t: pic.top - box.top, b: box.bottom - pic.bottom } : null
  })
  assert(inView && inView.l >= -1 && inView.r >= -1 && inView.t >= -1 && inView.b >= -1, `the whole map stays in the window after a drag: ${JSON.stringify(inView)}`)
  return { zoomed: true, whole: Math.round(before) }
})

await check('HUNGER find me: your marker is taught once on a picture of the open in-game map, then found on this PC in a screenshot and you are placed there', async () => {
  await settings({ profileId: 'hunger', profileModeId: 'expedition' })
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map img', { timeout: 5_000 })
  // A "screenshot" of the open in-game map: the map's picture with the player's arrow drawn on it.
  const shotWith = (at) =>
    win.evaluate(async (a) => {
      const img = document.querySelector('.pin-map img')
      await img.decode()
      const c = document.createElement('canvas')
      // About the size the in-game map fills on a screen.
      c.width = 1000
      c.height = Math.round((1000 * img.naturalHeight) / img.naturalWidth)
      const g = c.getContext('2d')
      g.drawImage(img, 0, 0, c.width, c.height)
      const x = a.x * c.width
      const y = a.y * c.height
      const tri = (k) => {
        g.beginPath()
        for (const t of [0, 2.5, -2.5]) g.lineTo(x + Math.cos(a.angle + t) * 13 * k, y + Math.sin(a.angle + t) * 13 * k)
        g.closePath()
        g.fill()
      }
      g.fillStyle = '#fafafa'
      tri(1)
      g.fillStyle = '#28c8eb'
      tri(0.68)
      const url = c.toDataURL('image/png')
      return url.slice(url.indexOf(',') + 1)
    }, at)
  const teachPng = Buffer.from(await shotWith({ x: 0.62, y: 0.35, angle: 0.4 }), 'base64')
  const findPng = Buffer.from(await shotWith({ x: 0.3, y: 0.7, angle: 2.2 }), 'base64')

  await win.click('.hm-side-tabs button:has-text("Setup")')
  await win.click('button:has-text("Teach my marker")')
  await win.setInputFiles('.teach input[type=file]', { name: 'map-open.png', mimeType: 'image/png', buffer: teachPng })
  const shot = win.locator('.teach-shot img')
  await shot.waitFor({ timeout: 5_000 })
  const b = await shot.boundingBox()
  await win.mouse.click(b.x + b.width * 0.62, b.y + b.height * 0.35)
  await win.waitForSelector('.teach .teach-ok', { timeout: 5_000 })
  const said = await win.textContent('.teach [role=status]')
  assert(/Learnt your marker\. Next time/.test(said), `taught: ${said}`)
  await win.waitForSelector('.teach-ring.sure', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-teach-marker.png') })
  await win.click('.teach [aria-label="Close"]')
  await win.waitForSelector('text=Your marker is learnt.', { timeout: 5_000 })

  await win.click('.hm-side-tabs button:has-text("Raid")')
  await win.setInputFiles('.hm-panel[aria-label="Raid"] input[type=file]', { name: 'later.png', mimeType: 'image/png', buffer: findPng })
  await win.waitForSelector('text=Found you on your map.', { timeout: 10_000 })
  await win.click('.pin-map-tools button:has-text("Whole map")')
  const layer = await win.locator('.pin-map .pin-layer').boundingBox()
  const you = await win.locator('.pin-map .hz-you-dot').boundingBox()
  const fx = (you.x + you.width / 2 - layer.x) / layer.width
  const fy = (you.y + you.height / 2 - layer.y) / layer.height
  assert(Math.abs(fx - 0.3) < 0.04 && Math.abs(fy - 0.7) < 0.04, `placed at ${fx.toFixed(3)}, ${fy.toFixed(3)} (the arrow is at 0.3, 0.7)`)
  await win.screenshot({ path: join(out, 'hunger-found-me.png') })
  return { placed: `${fx.toFixed(3)}, ${fy.toFixed(3)}` }
})

await check('HUNGER check my reading, raid records and craft & trade: a screenshot checked and judged, Start here, the guns taken in, a death placed by a tap with what killed you, the recap and its records, the craft planner and its answer', async () => {
  // Check my map reading (Map tab, Setup): a screenshot with the map open, the map area set the first time, a verdict.
  await win.click('nav >> text=Map')
  await win.click('.hm-head [aria-label="Map"] button:has-text("Sombre Forest")')
  await win.waitForSelector('.pin-map img', { timeout: 5_000 })
  const png = Buffer.from(
    await win.evaluate(async () => {
      const img = document.querySelector('.pin-map img')
      await img.decode()
      const c = document.createElement('canvas')
      c.width = 1000
      c.height = Math.round((1000 * img.naturalHeight) / img.naturalWidth)
      const g = c.getContext('2d')
      g.drawImage(img, 0, 0, c.width, c.height)
      const x = 0.45 * c.width
      const y = 0.4 * c.height
      const tri = (k) => {
        g.beginPath()
        for (const t of [0, 2.5, -2.5]) g.lineTo(x + Math.cos(1.1 + t) * 13 * k, y + Math.sin(1.1 + t) * 13 * k)
        g.closePath()
        g.fill()
      }
      g.fillStyle = '#fafafa'
      tri(1)
      g.fillStyle = '#28c8eb'
      tri(0.68)
      const url = c.toDataURL('image/png')
      return url.slice(url.indexOf(',') + 1)
    }),
    'base64',
  )
  await win.click('.hm-side-tabs button:has-text("Setup")')
  await win.click('button:has-text("Check my map reading")')
  await win.setInputFiles('.rc input[type=file]', { name: 'map-open.png', mimeType: 'image/png', buffer: png })
  await win.click('.rc button:has-text("Use the whole picture")', { timeout: 5_000 }).catch(() => undefined)
  await win.waitForSelector('.rc .rc-verdict', { timeout: 10_000 })
  const verdict = await win.textContent('.rc .rc-verdict')
  assert(/^Reads well\./.test(verdict), `verdict: ${verdict}`)
  await win.waitForSelector('.rc .teach-ring.sure', { timeout: 5_000 })
  // The ring is drawn on the marker (the arrow is at 0.45, 0.4 of the picture).
  const pic = await win.locator('.rc .teach-shot img').boundingBox()
  const ring = await win.locator('.rc .teach-ring').boundingBox()
  const rx = (ring.x + ring.width / 2 - pic.x) / pic.width
  const ry = (ring.y + ring.height / 2 - pic.y) / pic.height
  assert(Math.abs(rx - 0.45) < 0.03 && Math.abs(ry - 0.4) < 0.03, `ring at ${rx.toFixed(3)}, ${ry.toFixed(3)}`)
  await win.screenshot({ path: join(out, 'hunger-reading-check.png') })
  await win.click('.rc [aria-label="Close"]')

  // Start here on the Main screen: the guns you take in, picked in one place.
  await win.click('nav >> text=Main screen')
  await win.waitForSelector('.start h2 >> text=Start here', { timeout: 5_000 })
  await win.waitForSelector('.start li.done:has-text("Check my map reading")', { timeout: 5_000 })
  await win.click('.start button[aria-label="Pick the guns you take in"]')
  await win.fill('.start .gun-add input', 'brown bet')
  await win.click('.start .gun-add button:has-text("Add")')
  await win.waitForSelector('.start .gun-pick li.chip >> text=Brown Betty', { timeout: 5_000 })
  await win.waitForSelector('.start li.done:has-text("Pick the guns you take in")', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-start-here.png') })

  // A raid, then a death: the recap asks where (a tap on its map) and what killed you (a tap).
  const nu = '.hunger-main .nu'
  await win.click('.hmain-bar [aria-label="Party size"] button:has-text("Duo")').catch(() => win.click('.hmain-bar button:text-is("Duo")'))
  await win.click('.hmain-bar button:has-text("Start raid")')
  await win.waitForSelector(`${nu} .nu-phase >> text=In the raid`, { timeout: 5_000 })
  await win.click('.hmain-bar button:has-text("Died")')
  await skipAsk()
  await win.waitForSelector(`${nu} .recap h3 >> text=Died · Sombre Forest`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .recap-ask >> text=Where did you die?`, { timeout: 5_000 })
  // Quick questions: player kills for you and your squadmate (named once, kept for next time).
  await win.waitForSelector(`${nu} .recap-qq >> text=/Quick questions · 0 of 3/`, { timeout: 5_000 })
  await win.fill(`${nu} .recap-qq input[aria-label="Squadmate’s name"]`, 'Jon')
  await win.click(`${nu} .recap-qq button:has-text("Add")`)
  await win.waitForSelector(`${nu} .recap-kills .recap-who:text-is("Jon")`, { timeout: 5_000 })
  await win.click(`${nu} button[aria-label="You: one more kill"]`)
  await win.click(`${nu} button[aria-label="You: one more kill"]`)
  await win.waitForSelector(`${nu} [aria-label="You kills"]:text-is("2")`, { timeout: 5_000 })
  await win.click(`${nu} .recap-kills li:has(.recap-who:text-is("Jon")) button:has-text("None")`)
  await win.waitForSelector(`${nu} [aria-label="Jon kills"]:text-is("0")`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .recap .gun-pick li.chip >> text=Brown Betty`, { timeout: 5_000 })
  await win.locator(`${nu} .recap-tap`).scrollIntoViewIfNeeded()
  const tap = await win.locator(`${nu} .recap-tap`).boundingBox()
  await win.mouse.click(tap.x + tap.width * 0.5, tap.y + tap.height * 0.5)
  await win.waitForSelector(`${nu} .nu-said >> text=/^Saved where you died/`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .recap-end-died`, { state: 'attached', timeout: 5_000 })
  await win.click(`${nu} .recap button.chip:text-is("Players")`)
  await win.waitForSelector(`${nu} .recap button.chip[aria-pressed="true"]:text-is("Players")`, { timeout: 5_000 })
  const keep = win.locator(`${nu} .recap-keep button`)
  if (await keep.count()) {
    await keep.click()
    await win.waitForFunction(() => !document.querySelector('.hunger-main .nu .recap-keep'), null, { timeout: 5_000 })
  }
  await win.screenshot({ path: join(out, 'hunger-raid-recap.png') })

  // The records on Progress: the gun and what killed you; the Companion answers from them.
  await win.click('nav >> text=Progress')
  await win.waitForSelector('.hx table:has(caption:text("Each gun you took in")) th:text-is("Brown Betty")', { timeout: 5_000 })
  await win.waitForSelector('.hx-killers >> text=/What kills you.*Players \\d/', { timeout: 5_000 })
  await win.waitForSelector('.hx table:has(caption:text("Player kills by who got them")) tr:has(th:text-is("You")) td >> text=2', { timeout: 5_000 })
  assert((await win.locator('.hx button:has-text("Save as a spreadsheet")').count()) === 1, 'the spreadsheet button')
  // Saved on this PC (written a moment after the taps).
  let last = null
  for (let i = 0; i < 20 && !last; i++) {
    const saved = await win.evaluate(() => window.sightline.loadDoc('expeditions', 'hunger'))
    last = (saved?.expeditions ?? []).find((e) => e.killedBy === 'Players' && e.kit?.includes('Brown Betty') && e.at) ?? null
    if (!last) await win.waitForTimeout(250)
  }
  assert(last, 'the death with its gun, place and cause is kept on this PC')

  // Craft & trade on the Quests tab, and asked for.
  await win.click('nav >> text=Quests')
  await win.waitForSelector('.craft h2 >> text=Craft & trade', { timeout: 5_000 })
  await win.click('nav >> text=Main screen')
  await win.fill('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'what can I craft?')
  await win.press('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Enter')
  await win.waitForSelector('.hunger-main .comp-msg:has(.comp-you:text-is("what can I craft?")) .comp-bot >> text=/You can make|Nothing can be made|stash is empty/', { timeout: 5_000 })
  // Kills said out loud go on the raid that just ended.
  await win.fill('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Jon got 3 kills')
  await win.press('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Enter')
  await win.waitForSelector('.hunger-main .comp-msg:has(.comp-you:text-is("Jon got 3 kills")) .comp-bot >> text=Noted: Jon 3 kills on that raid.', { timeout: 5_000 })
  await win.waitForSelector(`${nu} [aria-label="Jon kills"]:text-is("3")`, { timeout: 5_000 })
  await win.click('.hmain-bar button:text-is("Solo")')
  return { verdict: verdict.slice(0, 40), killedBy: last.killedBy, kit: last.kit, kills: last.kills }
})

await check('HUNGER challenge mode: off until turned on, a hard roll then a re-roll, rolled by voice, taken on, its rules and kills in the raid, asked after it; a game mode counted and scored; the briefing, the week and money', async () => {
  const nu = '.hunger-main .nu'
  const ask = async (q, reply) => {
    await win.fill('.hunger-main .comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector(`.hunger-main .comp-msg:has(.comp-you:text-is("${q}")) .comp-bot >> text=${reply}`, { timeout: 5_000 })
  }
  await win.click('nav >> text=Main screen')
  // Off by default: rolling by voice says how to turn it on.
  await ask('roll a challenge', '/Challenge mode is off/')
  await win.click(`${nu} .ch-off button:has-text("Challenge mode")`)
  await win.waitForSelector(`${nu} .ch >> text=/Roll for a random kit/`, { timeout: 5_000 })
  await win.click(`${nu} .ch [aria-label="Kind of challenge"] button:text-is("Hard")`)
  await win.click(`${nu} .ch button:text-is("Roll")`)
  await win.waitForSelector(`${nu} .ch-card .ch-tag.ch-hard`, { timeout: 5_000 })
  const first = await win.textContent(`${nu} .ch-card .ch-title b`)
  await win.click(`${nu} .ch button:text-is("Re-roll")`)
  await win.waitForFunction((t) => document.querySelector('.hunger-main .nu .ch-card .ch-title b')?.textContent !== t, first, { timeout: 5_000 })
  // Gun only: one gun each and no blades; then an infected hunt asked for by voice.
  await win.click(`${nu} .ch [aria-label="Kind of challenge"] button:text-is("Gun only")`)
  await win.click(`${nu} .ch button:text-is("Re-roll")`)
  await win.waitForSelector(`${nu} .ch-card .ch-title b >> text=/^(One gun|Pistols only|Long guns only|Budget gun)$/`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .ch-rules li`).allTextContents()).some((r) => /no melee weapon/i.test(r)), 'a gun-only rule')
  assert((await win.locator(`${nu} .ch-kit li`).count()) >= 1, 'a gun for each of you')
  await win.click(`${nu} .ch [aria-label="Gun-only challenges"] button:has-text("Budget gun")`)
  await win.waitForSelector(`${nu} .ch-card .ch-title b >> text=/^Budget gun$/`, { timeout: 5_000 })
  await ask('pistol only challenge', '/^(Fun|Hard) challenge, (Pistols only|One gun|Budget gun)\\./')
  await ask('zombie challenge', '/^Game mode, Exterminator\\. Kill as many infected as you can/')
  await ask('kill every zombie in sight', '/^Game mode, Every zombie in sight \\(hard\\)/')
  await win.click(`${nu} .ch [aria-label="Kind of challenge"] button:text-is("Fun")`)
  await ask('roll me a fun challenge', '/^Fun challenge, /')
  await win.waitForSelector(`${nu} .ch-card .ch-tag.ch-fun`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .ch-rules li`).count()) >= 1, 'house rules')
  const title = (await win.textContent(`${nu} .ch-card .ch-title b`)).trim()
  await win.screenshot({ path: join(out, 'hunger-challenge.png') })
  await win.click(`${nu} .ch button:has-text("Take it on")`)
  await win.waitForSelector(`${nu} .ch-tag.ch-on`, { timeout: 5_000 })
  // In the raid: the rules taken on, and kills counted with +1 or said out loud.
  await win.click('.hmain-bar button:has-text("Start raid")')
  await win.waitForSelector(`${nu} .ch-during >> text=${title}`, { timeout: 5_000 })
  await win.click(`${nu} .nu-kills button[aria-label="You: one more kill"]`)
  await ask('got a kill', 'Kill noted (2 this raid).')
  await win.waitForSelector(`${nu} .nu-kill:has-text("You") b:text-is("2")`, { timeout: 5_000 })
  // Got out: the pop-up has the kills already, and asks about the challenge last.
  await win.click('.hmain-bar button:has-text("Got out")')
  await win.waitForSelector('.rq h2 >> text=Got out · Sombre Forest', { timeout: 5_000 })
  await win.waitForSelector('.rq [aria-label="Your kills"] button.primary:text-is("2")', { timeout: 5_000 })
  for (let i = 0; i < 6 && !(await win.locator('.rq h3:has-text("Did you beat the challenge")').count()); i++) await win.click('.rq .rq-foot button:has-text("Skip")')
  await win.click('.rq button:has-text("Yes, beat it")')
  await win.waitForFunction(() => !document.querySelector('.rq'), null, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .ch >> text=Beaten 1 of 1 challenges.`, { timeout: 5_000 })
  let last = null
  for (let i = 0; i < 20 && !last; i++) {
    const saved = await win.evaluate(() => window.sightline.loadDoc('expeditions', 'hunger'))
    last = (saved?.expeditions ?? []).find((e) => e.challenge?.title === title && e.challenge.done === true) ?? null
    if (!last) await win.waitForTimeout(250)
  }
  assert(last, 'the challenge beaten is kept with the raid')
  assert(last.kills?.You === 2, `kills on the raid: ${JSON.stringify(last.kills)}`)
  // A game mode: Shot chaser, picked from the list; "chased" said and +1 pressed count; scored by itself after.
  await win.click(`${nu} .ch [aria-label="Kind of challenge"] button:text-is("Game modes")`)
  await win.click(`${nu} .ch-modes button:has-text("Shot chaser")`)
  await win.waitForSelector(`${nu} .ch-card .ch-tag.ch-game`, { timeout: 5_000 })
  await win.click(`${nu} .ch button:has-text("Take it on")`)
  await win.click('.hmain-bar button:has-text("Start raid")')
  await ask('chased', 'Shots chased: 1 of 3.')
  await win.click(`${nu} .ch-goal button[aria-label="One more: shots chased"]`)
  await win.click(`${nu} .ch-goal button[aria-label="One more: shots chased"]`)
  await win.waitForSelector(`${nu} .ch-goal b >> text=Shots chased: 3 of 3.`, { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-game-mode.png') })
  await win.click('.hmain-bar button:has-text("Died")')
  for (let i = 0; i < 6 && !(await win.locator('.rq h3:has-text("Shot chaser")').count()); i++) await win.click('.rq .rq-foot button:has-text("Skip")')
  await win.waitForSelector('.rq h3 >> text=/^Shot chaser: beaten, by your count \\(3\\)\\. Right\\?$/', { timeout: 5_000 })
  await win.click('.rq button:has-text("Yes, beat it")')
  await win.waitForFunction(() => !document.querySelector('.rq'), null, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .ch >> text=Beaten 2 of 2 challenges.`, { timeout: 5_000 })
  // The briefing, by voice; the week and money on Progress.
  await ask('brief me', '/^Sombre Forest: you got out of \\d+ of \\d+ raids? here\\./')
  await win.click('nav >> text=Progress')
  await win.waitForSelector('.ri-week h3 >> text=Your week', { timeout: 10_000 })
  await win.waitForSelector('.ri-week tr:has(th:text-is("Raids")) td', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-week-money.png'), fullPage: true })
  // Turned off, it goes back to one small button.
  await win.click('nav >> text=Main screen')
  await win.click(`${nu} .ch button:has-text("Turn off")`)
  await win.waitForSelector(`${nu} .ch-off`, { timeout: 5_000 })
  return { title, challenge: last?.challenge ?? null, kills: last?.kills ?? null, money: await win.locator('.ri-money').count() }
})

await check('HUNGER codes, share card and Train it: a challenge code shared and read back, the weekly challenge, a squad result table; the session as a picture; a view taught from a screenshot and found again, map notes counted and briefed, a notes code, and game sound off by default and refused off Windows', async () => {
  const nu = '.hunger-main .nu'
  const ask = async (q, reply) => {
    await win.fill('.hunger-main .comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector(`.hunger-main .comp-msg:has(.comp-you:text-is("${q}")) .comp-bot >> text=${reply}`, { timeout: 5_000 })
  }
  await win.click('nav >> text=Main screen')
  await win.click(`${nu} .ch-off button:has-text("Challenge mode")`)
  // A game mode has a code; the code typed back in (any case) gives the same mode.
  await win.click(`${nu} .ch [aria-label="Kind of challenge"] button:text-is("Game modes")`)
  await win.click(`${nu} .ch-modes button:has-text("Speedrun")`)
  await win.waitForSelector(`${nu} .ch-code code`, { timeout: 5_000 })
  const code = (await win.textContent(`${nu} .ch-code code`)).trim()
  assert(/^HG-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]$/.test(code), `a code: ${code}`)
  await win.click(`${nu} .ch-modes button:has-text("Ghost")`)
  await win.fill(`${nu} .ch-codein input`, 'HG-AAAA-AAAA-AAAA-A')
  await win.click(`${nu} .ch-codein button:has-text("Use code")`)
  await win.waitForSelector(`${nu} .ch >> text=That is not a challenge code.`, { timeout: 5_000 })
  await win.fill(`${nu} .ch-codein input`, code.toLowerCase())
  await win.click(`${nu} .ch-codein button:has-text("Use code")`)
  await win.waitForSelector(`${nu} .ch >> text=Code read: Speedrun.`, { timeout: 5_000 })
  assert((await win.textContent(`${nu} .ch-code code`)).trim() === code, 'the same code back')
  // The weekly challenge, by its button and by voice; then the code again, said to the coach.
  await win.click(`${nu} .ch-codes button:has-text("This week:")`)
  await win.waitForSelector(`${nu} .ch-code .ch-tag:text-is("This week")`, { timeout: 5_000 })
  await ask('weekly challenge', "/^This week's: Game mode, /")
  await ask(`use code ${code}`, '/^Game mode, Speedrun/')
  // Played with the code: the result line, and a squadmate's line pasted in makes a table.
  await win.click(`${nu} .ch button:has-text("Take it on")`)
  await win.click('.hmain-bar button:has-text("Start raid")')
  await win.click('.hmain-bar button:has-text("Got out")')
  await win.waitForSelector('.rq', { timeout: 5_000 })
  for (let i = 0; i < 8 && (await win.locator('.rq').count()) && !(await win.locator('.rq button:has-text("Yes, beat it")').count()); i++) await win.click('.rq .rq-foot button:has-text("Skip")')
  if (await win.locator('.rq button:has-text("Yes, beat it")').count()) await win.click('.rq button:has-text("Yes, beat it")')
  await win.waitForFunction(() => !document.querySelector('.rq'), null, { timeout: 5_000 })
  await win.click(`${nu} .ch-results button:has-text("Compare with your squad")`)
  await win.fill(`${nu} .ch-results input[aria-label="Your name on results"]`, 'Tester')
  await win.locator(`${nu} .ch-results input[aria-label="Your name on results"]`).blur()
  await win.waitForSelector(`${nu} .ch-results code >> text=/^${code} · Tester: Speedrun, /`, { timeout: 5_000 })
  const mine = (await win.textContent(`${nu} .ch-results code`)).trim()
  await win.fill(`${nu} .ch-results textarea`, `gg\n${code} · Jon: Speedrun, beaten, score 9, got out, 3 kills, 2 silver\nHG-ZZZZ-ZZZZ-ZZZZ-Z · Sam: Ghost, beaten, got out, 0 kills, nothing`)
  await win.waitForSelector(`${nu} .ch-table tbody tr:nth-child(2)`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .ch-table tbody tr`).count()) === 2, 'two rows for this code')
  await win.waitForSelector(`${nu} .ch-results >> text=1 pasted line is for a different code, left out.`, { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-codes.png') })
  let coded = null
  for (let i = 0; i < 20 && !coded; i++) {
    const saved = await win.evaluate(() => window.sightline.loadDoc('expeditions', 'hunger'))
    coded = (saved?.expeditions ?? []).find((e) => e.challenge?.code === code) ?? null
    if (!coded) await win.waitForTimeout(250)
  }
  assert(coded?.challenge.code === code && coded.challenge.game === true, 'the code is kept with the raid')
  await win.click(`${nu} .ch button:has-text("Turn off")`)

  // The share card: the session drawn on this PC.
  await ask('share card', '/^HUNGER session, Tester: .*\\d+ raids?, out of \\d+\\./')
  await win.click('nav >> text=Progress')
  await win.click('.share button:has-text("session:")')
  await win.waitForSelector('.share canvas.share-canvas', { timeout: 5_000 })
  const drawn = await win.evaluate(() => {
    const c = document.querySelector('.share canvas')
    const d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data
    const seen = new Set()
    for (let i = 0; i < d.length; i += 4 * 997) seen.add(`${d[i]},${d[i + 1]},${d[i + 2]}`)
    return { w: c.width, h: c.height, colours: seen.size, label: c.getAttribute('aria-label') }
  })
  assert(drawn.w === 1200 && drawn.h === 675 && drawn.colours > 8, `the card is drawn: ${JSON.stringify(drawn)}`)
  assert(/^HUNGER session, Tester: /.test(drawn.label), 'the card says the same in words')
  await win.locator('.share').scrollIntoViewIfNeeded()
  await win.locator('.share').screenshot({ path: join(out, 'hunger-share-card.png') })

  // Train it. Places: nothing learnt, learning off; a screenshot taught at a click, known again, and found.
  await win.click('nav >> text=Train it')
  await win.waitForSelector('.train h2 >> text=Train it', { timeout: 5_000 })
  await win.click('.train [aria-label="Map"] button:text-is("Sarlat Farm")')
  assert(!(await win.isChecked('.train .tr-switch:has-text("Learn places while I play") input')), 'learning places is off until turned on')
  await win.waitForSelector('.train .tr-stats >> text=/^0 views$/', { timeout: 5_000 })
  const scene = (seed) => rgbaPng(640, 360, (x, y) => {
    const h = 150 + Math.round(30 * Math.sin((x + seed * 37) / 40))
    if (y < h) return [120, 150, 190 - Math.round(y / 4), 255]
    const house = (Math.floor((x + seed * 53) / 90) % 3 === 0 && y < h + 70) || (x + seed * 11) % 61 < 6
    return house ? [150, 120 + (seed * 20) % 60, 90, 255] : [60, 90 + ((x * 7 + y * 13) % 9) * 3, 40, 255]
  })
  // A click on the training map at a fraction of it. The map can be below the fold on a small screen (the Windows
  // build machine's is 1024x768), so the click goes through the element, which scrolls it into view first.
  const tapAt = async (fx, fy) => {
    const tap = win.locator('.train .tr-tap')
    const b = await tap.boundingBox()
    await tap.click({ position: { x: b.width * fx, y: b.height * fy } })
  }
  const teachAt = async (seed, fx, fy, reply) => {
    await win.setInputFiles('.train input[type=file]', { name: `view-${seed}.png`, mimeType: 'image/png', buffer: scene(seed) })
    await win.waitForSelector('.train >> text=Using a screenshot', { timeout: 5_000 })
    if ((await win.getAttribute('.train button:has-text("Teach: I am here")', 'aria-pressed')) !== 'true') await win.click('.train button:has-text("Teach: I am here")')
    await tapAt(fx, fy)
    await win.waitForSelector(`.train .tr-said >> text=${reply}`, { timeout: 5_000 })
  }
  await teachAt(1, 0.3, 0.4, 'Learnt this view here.')
  await teachAt(1, 0.3, 0.4, 'It already knows this view from here.')
  await teachAt(2, 0.7, 0.6, 'Learnt this view here.')
  await win.waitForSelector('.train .tr-stats >> text=/^2 views$/', { timeout: 5_000 })
  assert((await win.locator('.train .tr-map circle.tr-dot.tr-taught').count()) === 2, 'two dots on the map')
  await win.click('.train button:has-text("Teach: I am here")')
  await win.setInputFiles('.train input[type=file]', { name: 'view-1.png', mimeType: 'image/png', buffer: scene(1) })
  await win.click('.train button:has-text("Where is this?")')
  await win.waitForSelector('.train .tr-said >> text=/Best likeness (9\\d|100)%/', { timeout: 5_000 })
  await win.waitForSelector('.train .tr-map circle.tr-ring', { timeout: 5_000 })
  const ring = await win.evaluate(() => {
    const c = document.querySelector('.train .tr-map circle.tr-ring')
    const vb = c.ownerSVGElement.viewBox.baseVal
    return { x: c.cx.baseVal.value / vb.width, y: c.cy.baseVal.value / vb.height }
  })
  assert(Math.abs(ring.x - 0.3) < 0.03 && Math.abs(ring.y - 0.4) < 0.03, `the ring is where it was taught: ${JSON.stringify(ring)}`)
  await win.locator('.train').screenshot({ path: join(out, 'hunger-train-places.png') })
  let scenes = null
  for (let i = 0; i < 20 && (scenes?.scenes?.length ?? 0) < 2; i++) {
    scenes = await win.evaluate(() => window.sightline.loadDoc('scenes', 'hunger'))
    if ((scenes?.scenes?.length ?? 0) < 2) await win.waitForTimeout(250)
  }
  assert(scenes.scenes.length === 2 && scenes.scenes.every((s) => s.src === 'taught' && s.map === 'sarlat-farm' && s.p.length === 360 && !('jpeg' in s) && !('png' in s)), 'two prints kept as numbers, no picture')
  // A blank picture is refused; forgetting near a click removes one.
  await win.setInputFiles('.train input[type=file]', { name: 'black.png', mimeType: 'image/png', buffer: solidPng(320, 180, [8, 8, 8]) })
  await win.click('.train button:has-text("Where is this?")')
  await win.waitForSelector('.train .tr-said >> text=That view is too dark or flat', { timeout: 5_000 })
  await win.click('.train button:has-text("Forget near a click")')
  await tapAt(0.7, 0.6)
  await win.waitForSelector('.train .tr-said >> text=Forgot 1 view within 60 m of there.', { timeout: 5_000 })
  await win.click('.train button:has-text("Forget near a click")')

  // Map notes: a trap clicked twice counts up; in the briefing; a code carries them.
  await win.click('.train [role=tablist] button:has-text("Map notes")')
  await win.click('.train [aria-label="Kind of note"] button:has-text("Trap")')
  await win.fill('.train input[aria-label="Words for the note"]', 'bear trap by the gate')
  await tapAt(0.5, 0.5)
  await win.waitForSelector('.train .tr-said >> text=Trap: Noted.', { timeout: 5_000 })
  await tapAt(0.5, 0.5)
  await win.waitForSelector('.train .tr-said >> text=Trap: Noted again: 2 times there now.', { timeout: 5_000 })
  await win.click('.train [aria-label="Kind of note"] button:has-text("Good loot")')
  await tapAt(0.2, 0.3)
  await win.waitForSelector('.train .tr-notes li >> text=/Trap ×2/', { timeout: 5_000 })
  await win.waitForSelector('.train .tr-card >> text=/From your squad.s notes\\. Good loot: .*Trap: .*\\(2 times\\): bear trap by the gate\\./', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'hunger-train-notes.png') })
  let train = null
  for (let i = 0; i < 20 && (train?.notes?.length ?? 0) < 2; i++) {
    train = await win.evaluate(() => window.sightline.loadDoc('train', 'hunger'))
    if ((train?.notes?.length ?? 0) < 2) await win.waitForTimeout(250)
  }
  assert(train.notes.length === 2 && train.notes.find((n) => n.kind === 'trap').n === 2, 'notes kept, counted')
  await win.fill('.train input[aria-label="Squad notes code"]', 'not a code')
  await win.click('.train button:has-text("Add their notes")')
  await win.waitForSelector('.train .tr-said >> text=That is not a notes code.', { timeout: 5_000 })

  // Sound: off until turned on; on this computer (not Windows) Listen is refused in words, and nothing is heard.
  await win.click('.train [role=tablist] button:has-text("Sound")')
  assert(!(await win.isChecked('.train .tr-switch:has-text("Game sound") input')), 'game sound is off until turned on')
  assert(await win.isDisabled('.train button:has-text("Listen")'), 'Listen waits for the switch')
  const armedOff = await win.evaluate(() => window.sightline.armGameSound())
  assert(armedOff.ok === false, 'the main process refuses game sound while it is switched off (or off Windows)')
  await win.check('.train .tr-switch:has-text("Game sound") input')
  await win.click('.train button:has-text("Listen")')
  await win.waitForSelector(process.platform === 'win32' ? '.train .tr-said' : '.train .tr-said >> text=Game sound works on Windows only for now.', { timeout: 10_000 })
  if (process.platform !== 'win32') assert((await win.locator('.train button:has-text("Stop listening")').count()) === 0, 'not listening')
  // Reference shots and the distance quiz are there, empty until shots are given a distance.
  await win.waitForSelector('.train .tr-card:has(h3:text-is("Reference shots")) >> text=/^None yet\\./', { timeout: 5_000 })
  assert(await win.isDisabled('.train button:has-text("Distance quiz")'), 'the distance quiz waits for two clips with a distance')
  await win.locator('.train .tr-card:has(h3:text-is("Reference shots"))').scrollIntoViewIfNeeded()
  await win.locator('.train').screenshot({ path: join(out, 'hunger-train-sound.png') })
  await win.uncheck('.train .tr-switch:has-text("Game sound") input')

  // By voice: what it has learnt, the notes in the briefing, a note where you are.
  await win.click('nav >> text=Main screen')
  await ask('what have you learnt', '/^On this map: 1 learnt view \\(1 taught by you/')
  await ask('brief me', '/From your squad.s notes\\./')
  await ask('start learning places', '/^Learning places while you play/')
  await ask('stop learning places', '/^Stopped learning places\\./')
  await ask('listen to the game', '/^Game sound is off\\./')
  return { code, mine, card: drawn, scenes: scenes.scenes.length, notes: train.notes.length }
})

await check('HUNGER challenge board, spawn and measuring: the board on its own menu item, a square loaded, marked beaten and taken back, the rank, the board by voice; the spawn picked at raid start; a reference distance measured on the map', async () => {
  const nu = '.hunger-main .nu'
  const ask = async (q, reply) => {
    await win.fill('.hunger-main .comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector(`.hunger-main .comp-msg:has(.comp-you:text-is("${q}")) .comp-bot >> text=${reply}`, { timeout: 5_000 })
  }
  await win.click('nav >> text=Challenges')
  await win.waitForSelector('.challenges .board h2 >> text=Challenge board', { timeout: 10_000 })
  assert((await win.locator('.board .board-sq').count()) === 24, 'eight squares on each of three maps')
  assert((await win.locator('.board .board-map').count()) === 3, 'three maps')
  await win.waitForSelector('.board .board-score[aria-label="0 of 24 beaten. Rank: Fresh off the balloon"]', { timeout: 5_000 })
  // A challenge taken on earlier is dropped first; then the next square loads into the card below.
  if (await win.locator('.challenges .ch button:has-text("Drop it")').count()) await win.click('.challenges .ch button:has-text("Drop it")')
  await win.click('.board button:has-text("Play the next one")')
  await win.waitForSelector('.board [role=status] >> text=/^Loaded: /', { timeout: 5_000 })
  await win.waitForSelector('.board .board-sq.now', { timeout: 5_000 })
  const title = (await win.textContent('.board .board-sq.now .board-t')).trim()
  await win.waitForSelector(`.challenges .ch >> text=${title}`, { timeout: 5_000 })
  await win.click('.board button:has-text("Mark this one beaten")')
  await win.waitForSelector('.board .board-score[aria-label="1 of 24 beaten. Rank: Recruit"]', { timeout: 5_000 })
  await win.waitForSelector('.board .board-sq.now.beaten', { timeout: 5_000 })
  await win.locator('.challenges .board').screenshot({ path: join(out, 'hunger-challenge-board.png') })
  // Kept as one number with the other HUNGER settings.
  const kept = await win.evaluate(async () => (await window.sightline.loadSettings()).context?.hunger?.board)
  assert(Number.isInteger(kept) && kept > 0, 'the board is kept')
  await win.click('nav >> text=Main screen')
  await ask('challenge board', '/Challenge board 1 of 24 \\(.*\\)\\. Rank: Recruit\\. Next: /')
  await win.click('nav >> text=Challenges')
  await win.click('.board button:has-text("Mark this one not beaten")')
  await win.waitForSelector('.board .board-score[aria-label="0 of 24 beaten. Rank: Fresh off the balloon"]', { timeout: 5_000 })
  assert(await win.isDisabled('.board button:has-text("Reset board")'), 'nothing to reset')

  // The spawn: asked at the start of a raid, picked from the map's spawn points; you are put there.
  await win.click('nav >> text=Main screen')
  await win.click('.hmain-bar button:has-text("Start raid")')
  await win.waitForSelector(`${nu} .nu-spawn >> text=Where did you spawn?`, { timeout: 5_000 })
  const spawn = (await win.textContent(`${nu} .nu-spawn .chip >> nth=0`)).trim()
  await win.click(`${nu} .nu-spawn .chip >> nth=0`)
  await win.waitForSelector(`${nu} .nu-spawn-set >> text=/^Started /`, { timeout: 5_000 })
  // The opener: straight away, the nearest key spawns from that spawn, each with how far and which way.
  await win.waitForSelector(`${nu} .nu-opener >> text=From your spawn`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .nu-opener ol li`).count()) === 1, 'the two key spawns side by side are one stop')
  const opener = (await win.textContent(`${nu} .nu-opener ol li >> nth=0`)).replace(/\s+/g, ' ').trim()
  assert(/^2 key spawns \d+ m [a-z-]+, below ground ?, side by side( · by .+?)? ?Silver Key 50%, Gold Key 10%/.test(opener), `the opener line: ${opener}`)
  await win.locator(nu).screenshot({ path: join(out, 'hunger-spawn.png') })
  await win.click(`${nu} .nu-opener button:has-text("Show on map")`)
  await win.waitForSelector(`${nu} .nu-opener [role=status] >> text=On your map: the nearest key spawns from your spawn.`, { timeout: 5_000 })
  await win.click(`${nu} .nu-opener button:has-text("Close")`)
  await win.waitForFunction(() => !document.querySelector('.hunger-main .nu .nu-opener'), null, { timeout: 5_000 })
  await ask('do players spawn near the mill', '/./')
  await win.waitForSelector(`${nu} .nu-spawn-set >> text=/^Started /`, { timeout: 5_000 })
  await win.click('.hmain-bar button:has-text("Died")')
  await skipAsk()

  // A reference distance measured on the map: you are on it already (your own pick), one click for the shooter.
  await win.click('nav >> text=Train it')
  await win.click('.train [role=tablist] button:has-text("Sound")')
  await win.click('.train button:has-text("Measure it on the map")')
  await win.waitForSelector('.train .tr-measure', { timeout: 5_000 })
  const tap = win.locator('.train .tr-measure .tr-tap')
  const box = await tap.boundingBox()
  const first = (await win.textContent('.train .tr-measure p >> nth=0')).trim()
  if (/^Click where you were standing/.test(first)) await tap.click({ position: { x: box.width * 0.3, y: box.height * 0.3 } })
  await win.waitForSelector('.train .tr-measure p >> text=/now click where the shot was fired from\\.$/', { timeout: 5_000 })
  await tap.click({ position: { x: box.width * 0.7, y: box.height * 0.6 } })
  await win.waitForSelector('.train .tr-measure p >> text=/^\\d+ m between the two\\.$/', { timeout: 5_000 })
  await win.locator('.train .tr-measure').screenshot({ path: join(out, 'hunger-measure.png') })
  await win.click('.train .tr-measure button:has-text("for the latest shot")')
  await win.waitForSelector('.train .tr-said >> text=It has not heard a shot in the last five minutes.', { timeout: 5_000 })
  assert((await win.locator('.train .tr-measure').count()) === 0, 'the measure closes')
  return { title, spawn, kept }
})

await check('HUNGER what to check near you: key spawns from the map data are the must-checks in Next up, with distance and direction from where you said you are; ticked by click and by voice; toggles for each kind, the reach and keeping them on the map, by click and by voice; asked in the Companion; the Key spawns layer', async () => {
  const nu = '.hunger-main .nu'
  const ask = async (q, reply) => {
    await win.fill('.hunger-main .comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.hunger-main .comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector(`.hunger-main .comp-msg:has(.comp-you:text-is("${q}")) .comp-bot >> text=${reply}`, { timeout: 5_000 })
  }
  await win.click('nav >> text=Main screen')
  await win.click('.hmain-bar button:has-text("Start raid")')
  await win.waitForSelector(`${nu} .nu-phase >> text=In the raid`, { timeout: 5_000 })
  // You say where you are: the list is measured from there, the key spawns first.
  await ask("I'm at Deadcliff Camp", '/^Got it: you\'re at Deadcliff Camp/')
  await win.waitForSelector(`${nu} .nu-checks[aria-label="Worth checking near you"]`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-checks-head >> text=Key spawns: 0 of 2 checked`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .nu-check.must`).count()) === 2, 'both key spawns are must-checks')
  const first = (await win.textContent(`${nu} .nu-check.must >> nth=0`)).replace(/\s+/g, ' ').trim()
  assert(/^Must check ?Key spawn ?1[23]\d m south-east ?Below ground · ?Silver Key 50%, Gold Key 10% ?Found a key$/.test(first), `the key spawn line: ${first}`)
  await win.locator(`${nu} .nu-checks`).screenshot({ path: join(out, 'hunger-checks.png') })
  // The toggles. Kept on the map: the key spawns are drawn as keys, numbered, and the map says so.
  const chip = (name) => `${nu} .ck-chip:has-text("${name}")`
  assert((await win.locator(`${nu} .ck-chip`).count()) === 6, 'a toggle per kind')
  assert((await win.locator(`${nu} .ck-chip[aria-pressed="true"]`).count()) === 6, 'everything is on to start with')
  assert((await win.textContent(chip('Key spawns'))).replace(/\s+/g, '') === 'Keyspawns2', 'the key spawn toggle counts them')
  assert((await win.locator('.hunger-main svg .hz-check').count()) === 0, 'nothing on the map until it is switched on')
  await win.check(`${nu} .ck-switch:has-text("On the map") input`)
  await win.waitForSelector(`${nu} .nu-checks-said >> text=/^On your map: \\d+ marks?, following you\\.$/`, { timeout: 5_000 })
  await win.waitForSelector('.hunger-main .hm-checks-on >> text=Check list on the map', { timeout: 5_000 })
  assert((await win.locator('.hunger-main svg .hz-check .hz-keyspot').count()) === 2, 'key spawns drawn as keys')
  assert((await win.locator('.hunger-main svg .hz-check .hz-check-step').count()) === 2, 'and numbered')
  // The whole map: more lines and more marks; keys only: just the two; everything again.
  await win.click(`${nu} .ck-toggles [role=radio]:has-text("Whole map")`)
  await win.waitForSelector(`${nu} .nu-checks-head >> text=/^Check on /`, { timeout: 5_000 })
  await win.waitForFunction(() => document.querySelectorAll('.hunger-main svg .hz-check').length > 2, null, { timeout: 5_000 })
  const wholeMap = await win.locator('.hunger-main svg .hz-check').count()
  assert((await win.locator(`${nu} .ck-chip:has-text("Locked doors") .ck-n`).textContent()) === '2', 'both doors on the map are counted')
  await win.click(`${nu} .ck-quick button:has-text("Keys only")`)
  await win.waitForFunction(() => document.querySelectorAll('.hunger-main svg .hz-check').length === 2, null, { timeout: 5_000 })
  assert((await win.locator(`${nu} .nu-check`).count()) === 2, 'the list is the two key spawns')
  assert((await win.locator(`${nu} .ck-chip[aria-pressed="true"]`).count()) === 1, 'one toggle on')
  await win.waitForSelector(`${nu} .nu-checks-hidden >> text=/more lines? (is|are) switched off above/`, { timeout: 5_000 })
  await win.click(chip('Locked doors'))
  await win.waitForFunction(() => document.querySelectorAll('.hunger-main svg .hz-check').length === 4, null, { timeout: 5_000 })
  assert((await win.locator('.hunger-main svg .hz-check.hz-check-k-door').count()) === 2, 'the doors join the keys on the map')
  await win.locator('.hunger-main').screenshot({ path: join(out, 'hunger-check-view.png') })
  // By voice too: hidden and brought back.
  await ask('hide doors', '/^Hidden from the check list: locked doors\\.$/')
  await win.waitForSelector(`${chip('Locked doors')}[aria-pressed="false"]`, { timeout: 5_000 })
  await ask('show everything to check', '/^The check list shows everything again\\.$/')
  await win.waitForFunction((n) => document.querySelectorAll('.hunger-main svg .hz-check').length === n, wholeMap, { timeout: 5_000 })
  await ask('near me only', '/^The check list is back to near you/')
  await win.waitForSelector(`${nu} .nu-checks-head >> text=Check near you`, { timeout: 5_000 })
  await win.waitForFunction(() => document.querySelectorAll('.hunger-main svg .hz-check').length === 2, null, { timeout: 5_000 })
  // Ticked by a click, then by voice; the count follows and the ticked one drops to the end.
  // A click, not check(): the ticked line moves to the end, and check() would go on to tick the one that takes its place.
  await win.click(`${nu} .nu-check.must >> nth=0 >> input[type=checkbox]`)
  await win.waitForSelector(`${nu} .nu-checks-head >> text=Key spawns: 1 of 2 checked`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-check.done`, { timeout: 5_000 })
  // The ticked one is ticked on the map; hidden from the list and the map on request.
  await win.waitForFunction(() => document.querySelectorAll('.hunger-main svg .hz-check.done').length === 1, null, { timeout: 5_000 })
  await win.check(`${nu} .ck-switch:has-text("Hide ticked") input`)
  await win.waitForFunction(() => document.querySelectorAll('.hunger-main .nu .nu-check').length === 1 && document.querySelectorAll('.hunger-main svg .hz-check').length === 1, null, { timeout: 5_000 })
  await win.uncheck(`${nu} .ck-switch:has-text("Hide ticked") input`)
  await win.waitForSelector(`${nu} .nu-check.done`, { timeout: 5_000 })
  await ask('What should I check here?', '/^Around you: a key spawn to check 1[234]\\d m south-east, below ground \\(Silver Key 50%, Gold Key 10%\\)/')
  await ask('checked the key spot', '/^Ticked: the key spawn .* \\(2 of 2 on .*\\)\\. That is every key spawn on this map\\.$/')
  await win.waitForSelector(`${nu} .nu-checks-head >> text=Key spawns: 2 of 2 checked`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .nu-check.done`).count()) === 2, 'both ticked')
  // Unticked again by a click.
  await win.click(`${nu} .nu-check.done >> nth=0 >> input[type=checkbox]`)
  await win.waitForSelector(`${nu} .nu-checks-head >> text=Key spawns: 1 of 2 checked`, { timeout: 5_000 })
  // Found a key: the spot not ticked yet gave a Gold Key. It is ticked, the key is on its line, and your own count starts.
  await win.waitForSelector(`${nu} .nu-keylog-hint`, { state: 'detached', timeout: 5_000 })
  await win.click(`${nu} .nu-check-key:not(.done) .nu-check-found button:has-text("Found a key")`)
  assert((await win.locator(`${nu} .nu-found-pick .chip`).count()) === 3, 'the two keys it can hold, or another key')
  await win.click(`${nu} .nu-found-pick .chip:has-text("Gold Key")`)
  await win.waitForSelector(`${nu} .nu-checks-head >> text=Key spawns: 2 of 2 checked`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-check .nu-found-on >> text=Found this raid: Gold Key`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} .nu-check:has(.nu-found-on) .nu-check-mine >> text=Yours: 1 key in 1 check`, { timeout: 5_000 })
  await win.waitForSelector(`${nu} details.nu-keylog summary >> text=/^Your key log: 1 key in 2 checks$/`, { timeout: 5_000 })
  await win.click(`${nu} details.nu-keylog summary`)
  await win.locator(`${nu} .nu-checks`).screenshot({ path: join(out, 'hunger-key-log.png') })
  // Taken back: the tick stays, the find goes.
  await win.click(`${nu} .nu-check:has(.nu-found-on) button:has-text("Undo")`)
  await win.waitForSelector(`${nu} details.nu-keylog summary >> text=/^Your key log: no key in 2 checks$/`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .nu-check.done`).count()) === 2, 'both still ticked')
  // By voice: logged against the nearest key spot, and your log read back.
  await ask('found a gold key', '/^Logged: Gold Key from the key spot .*\\. Yours there: 1 key in 1 check\\./')
  await win.waitForSelector(`${nu} .nu-check .nu-found-on >> text=Found this raid: Gold Key`, { timeout: 5_000 })
  await ask('my key log', '/^Your key log on .*: 1 key in 2 checks over 2 spots\\. Found: Gold Key 1\\.$/')
  // Where keys spawn on the map, and one kind of key.
  await ask('Where do keys spawn?', '/^2 key spawns on .*: 2 by Deadcliff Camp \\(below ground\\)\\. They can hold: Silver Key \\(up to 50%\\), Gold Key \\(up to 10%\\)\\./')
  await ask('where can I find a gold key', '/^Gold Key on .*: 2 spots can hold it/')
  // The choice is kept: off the map again by voice, and the marks go.
  await ask('take the checks off the map', '/^The check list is off your map\\.$/')
  await win.waitForFunction(() => document.querySelectorAll('.hunger-main svg .hz-check').length === 0, null, { timeout: 5_000 })
  assert(!(await win.isChecked(`${nu} .ck-switch:has-text("On the map") input`)), 'the switch follows')
  // A new raid starts with nothing ticked.
  await win.click('.hmain-bar button:has-text("Died")')
  await skipAsk()
  await win.click('.hmain-bar button:has-text("Start raid")')
  await win.waitForSelector(`${nu} .nu-checks-head >> text=Key spawns: 0 of 2 checked`, { timeout: 5_000 })
  // Your key log carries over to the next raid: each spot shows your own rate. Cleared on request.
  assert((await win.locator(`${nu} .nu-found-on`).count()) === 0, 'no find in the new raid')
  await win.waitForSelector(`${nu} .nu-check .nu-check-mine >> text=Yours: 1 key in 1 check`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .nu-check .nu-check-mine`).count()) === 2, 'your rate on both spots')
  await win.click(`${nu} details.nu-keylog summary`)
  await win.click(`${nu} details.nu-keylog button:has-text("Clear my key log")`)
  await win.waitForSelector(`${nu} .nu-keylog-hint`, { timeout: 5_000 })
  assert((await win.locator(`${nu} .nu-check .nu-check-mine`).count()) === 0, 'the log is empty again')
  await win.click('.hmain-bar button:has-text("Died")')
  await skipAsk()
  // The Map tab: its own layer, drawn as keys.
  await win.click('nav >> text=/^Map$/')
  await win.click('.hm-side-tabs button:has-text("Layers")')
  await win.waitForSelector('.hm-layers label:has-text("Key spawns") >> text=(2)', { timeout: 10_000 })
  assert((await win.locator('.hm-checkview .ck-chip').count()) === 6, 'the same toggles on the Map tab')
  await win.check('.hm-layers label:has-text("Key spawns") input')
  await win.waitForFunction(() => document.querySelectorAll('.hm-main svg .hz-layer .hz-keyspot').length === 2, null, { timeout: 5_000 })
  await win.locator('.hm-main').screenshot({ path: join(out, 'hunger-key-layer.png') })
  await win.uncheck('.hm-layers label:has-text("Key spawns") input')
  await win.waitForFunction(() => document.querySelectorAll('.hm-main svg .hz-layer .hz-keyspot').length === 0, null, { timeout: 5_000 })
  return { first }
})

await check('HUNGER your own AI and ChatGPT: a local AI at a home address is tested, its models listed, picked, and the Companion answers through it with the app\'s tools; an internet address is refused; then ChatGPT answers with its own key while your own AI reads the screen', async () => {
  // A stand-in for Ollama / LM Studio on this computer: the OpenAI-style /v1 address.
  const seen = []
  const server = createServer((req, res) => {
    let body = ''
    req.on('data', (c) => (body += c))
    req.on('end', () => {
      seen.push({ url: req.url, body: body ? JSON.parse(body) : null })
      res.setHeader('content-type', 'application/json')
      if (req.url === '/v1/models') return res.end(JSON.stringify({ data: [{ id: 'fake-vision' }, { id: 'fake-chat' }] }))
      if (req.url === '/v1/chat/completions') return res.end(JSON.stringify({ choices: [{ message: { content: 'Bread is warm, the forest is cold: bake it before the raid.' }, finish_reason: 'stop' }] }))
      res.statusCode = 404
      res.end('{}')
    })
  })
  await new Promise((r) => server.listen(0, '127.0.0.1', r))
  const url = `http://127.0.0.1:${server.address().port}/v1`
  try {
    await settings({ profileId: 'hunger', profileModeId: 'expedition' })
    await win.click('nav >> text=/^Settings$/')
    await win.click('[role="radiogroup"][aria-label="Reads the screen"] [role="radio"]:has-text("Your own AI")')
    await win.click('[role="radiogroup"][aria-label="Answers & the Companion"] [role="radio"]:has-text("Your own AI")')
    await win.fill('#local-url', 'https://api.example.com/v1')
    await win.click('button:has-text("Save & test")')
    await win.waitForSelector('.notice.error >> text=/must be http:\\/\\/ or https:\\/\\/ on this computer or your home network/', { timeout: 5_000 })
    await win.fill('#local-url', url)
    await win.click('button:has-text("Save & test")')
    await win.waitForSelector('text=Connected: 2 models found.', { timeout: 5_000 })
    await win.fill('#local-model', 'fake-chat')
    await win.press('#local-model', 'Enter')
    await win.waitForFunction(() => window.sightline.cloudStatus().then((c) => c.settings.localModel === 'fake-chat'), null, { timeout: 5_000 })
    await win.click('label.switch:has-text("Use AI for screen reading and answers") input')
    await win.waitForFunction(() => window.sightline.cloudStatus().then((c) => c.settings.enabled), null, { timeout: 5_000 })
    await win.waitForSelector('#cloud ~ .badge >> text=On · your own AI', { timeout: 5_000 })
    await win.click('nav >> text=Companion')
    const q = 'write me a short poem about bread'
    await win.fill('.comp-chat input[aria-label="Ask the coach"]', q)
    await win.press('.comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector('.comp-bot >> text=Bread is warm, the forest is cold', { timeout: 15_000 })
    const chat = seen.find((r) => r.url === '/v1/chat/completions')
    assert(chat, 'the question went to the local AI')
    assert(chat.body.model === 'fake-chat', `asked fake-chat, not ${chat.body.model}`)
    assert(Array.isArray(chat.body.tools) && chat.body.tools.some((t) => t.function?.name === 'find_on_map'), 'the HUNGER tools were offered')
    assert(!seen.some((r) => r.auth), 'no key went to your own AI')

    // ChatGPT answers while your own AI keeps reading the screen.
    await win.click('nav >> text=/^Settings$/')
    await win.click('[role="radiogroup"][aria-label="Answers & the Companion"] [role="radio"]:has-text("ChatGPT")')
    await win.fill('#openai-key', 'sk-ant-not-an-openai-key-0123456789')
    await win.click('.ai-card:has(h3:has-text("ChatGPT")) button:has-text("Save key")')
    await win.waitForSelector('.notice.error >> text=That does not look like an OpenAI API key', { timeout: 5_000 })
    await win.fill('#openai-key', 'sk-test-e2e-0123456789abcdefghij')
    await win.click('.ai-card:has(h3:has-text("ChatGPT")) button:has-text("Save key")')
    await win.waitForSelector('text=Connected: 2 chat models on your account.', { timeout: 5_000 })
    await win.fill('#openai-model', 'gpt-fake')
    await win.press('#openai-model', 'Enter')
    await win.waitForFunction(() => window.sightline.cloudStatus().then((c) => c.settings.openaiModel === 'gpt-fake' && c.openaiKey.set && c.settings.visionProvider === 'local'), null, { timeout: 5_000 })
    await win.waitForSelector('#cloud ~ .badge >> text=On · reads: Your own AI · answers: ChatGPT', { timeout: 5_000 })
    const keyShown = await win.evaluate(() => window.sightline.cloudStatus().then((c) => JSON.stringify(c)))
    assert(!keyShown.includes('0123456789abcdefghij'), 'the page never sees the OpenAI key')
    await win.screenshot({ path: join(out, 'ai-per-job.png') })
    await win.click('nav >> text=Companion')
    await win.fill('.comp-chat input[aria-label="Ask the coach"]', 'which bread keeps longest, in a poem')
    await win.press('.comp-chat input[aria-label="Ask the coach"]', 'Enter')
    await win.waitForSelector('.comp-bot >> text=ChatGPT here: rye bread keeps longest.', { timeout: 15_000 })
    const gpt = openaiSeen.find((r) => r.url === '/v1/chat/completions')
    assert(gpt && gpt.body.model === 'gpt-fake' && gpt.auth === 'Bearer sk-test-e2e-0123456789abcdefghij', 'ChatGPT asked with the key and model')
    assert(gpt.body.temperature === undefined, 'no temperature for ChatGPT')

    // Find AIs on this PC: a local AI answering at LM Studio's usual address is found, listed with its models,
    // and one click connects it (answers and screen reading, picked by name). Skipped when that port is taken.
    const lm = createServer((req, res) => {
      res.setHeader('content-type', 'application/json')
      res.end(req.url === '/v1/models' ? JSON.stringify({ object: 'list', data: [{ id: 'qwen2.5-7b-instruct' }, { id: 'gemma-3-12b-it' }, { id: 'text-embedding-nomic-embed-text-v1.5' }] }) : '{}')
    })
    const lmUp = await new Promise((r) => (lm.once('error', () => r(false)), lm.listen(1234, '127.0.0.1', () => r(true))))
    let found = null
    try {
      await win.click('nav >> text=/^Settings$/')
      await win.click('.ai-find button:has-text("Find AIs on this PC")')
      await win.waitForSelector('.ai-find .ai-fit >> text=What fits this PC', { timeout: 15_000 })
      assert((await win.locator('.ai-find .ai-ideas li').count()) >= 8, 'models that could be run at home are listed')
      found = await win.evaluate(() => window.sightline.scanLocalAis())
      assert(found.pc.ramGb > 0 && Array.isArray(found.installed), 'the PC is described')
      if (lmUp) {
        await win.waitForSelector('.ai-find .ai-found li:has-text("LM Studio") >> text=3 models. Answers: qwen2.5-7b-instruct. Screen reading: gemma-3-12b-it.', { timeout: 5_000 })
        await win.click('.ai-find button[aria-label="Use LM Studio"]')
        await win.waitForSelector('.ai-find [role=status] >> text=/^Connected to LM Studio\\. Answers and the Companion: qwen2\\.5-7b-instruct\\. Screen reading: gemma-3-12b-it\\./', { timeout: 5_000 })
        const now = await win.evaluate(() => window.sightline.cloudStatus().then((c) => c.settings))
        assert(now.enabled && now.provider === 'local' && now.visionProvider === 'local' && now.localUrl === 'http://127.0.0.1:1234/v1', 'connected in one click')
        assert(now.localModel === 'qwen2.5-7b-instruct' && now.localVisionModel === 'gemma-3-12b-it', 'its models picked')
        await win.waitForFunction(() => document.querySelector('#local-url')?.value === 'http://127.0.0.1:1234/v1', null, { timeout: 5_000 })
        await win.waitForSelector('#cloud ~ .badge >> text=On · your own AI', { timeout: 5_000 })
      }
      await win.locator('.ai-find').screenshot({ path: join(out, 'local-ais-found.png') })
    } finally {
      lm.close()
    }
    return { ownAi: seen.length, chatgpt: openaiSeen.length, lmStudioPortFree: lmUp, pc: found?.pc ?? null }
  } finally {
    await win.evaluate(() => window.sightline.setCloudSettings({ enabled: false, provider: 'claude', visionProvider: 'claude' }))
    await win.evaluate(() => window.sightline.setOpenAiKey(null))
    server.close()
  }
})

/** One message to the app's link for the Claude app, as Claude Code sends it. */
async function claudeRpc(method, params) {
  const k = JSON.parse(readFileSync(join(userData, 'claude', 'link.json'), 'utf8'))
  const res = await fetch(`http://127.0.0.1:${k.port}/mcp`, { method: 'POST', headers: { 'content-type': 'application/json', authorization: `Bearer ${k.token}` }, body: JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }) })
  return (await res.json()).result
}
const claudeAsk = async (name, args = {}) => (await claudeRpc('tools/call', { name, arguments: args })).content.at(-1).text

await check('HUNGER your Claude plan: the link is off until turned on, then a Claude app on this computer can look things up and note what you say; plan usage connects to Claude Code and shows both limits', async () => {
  await settings({ profileId: 'hunger', profileModeId: 'expedition' })
  await win.click('nav >> text=/^Settings$/')
  assert(!existsSync(join(userData, 'claude', 'link.json')), 'nothing is open before it is turned on')
  await win.locator('.cp').first().scrollIntoViewIfNeeded()
  await win.click('.cp label.switch:has-text("Let my Claude app use Sightline") input')
  await win.waitForSelector('.cp button:has-text("Copy the command")', { timeout: 5_000 })
  const hi = await claudeRpc('initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 'claude-code', version: '1' } })
  assert(hi.serverInfo.name === 'sightline', 'it says what it is')
  const tools = (await claudeRpc('tools/list')).tools.map((t) => t.name)
  assert(tools.includes('find_on_map') && tools.includes('raid_log') && !tools.includes('screen_picture'), `tools: ${tools.join(', ')}`)
  const before = await win.evaluate(() => window.sightline.loadDoc('stash', 'hunger').then((b) => b?.stash?.Flour ?? 0))
  const noted = await claudeAsk('update_stash', { item: 'flour', count: 3, change: 'add', where: 'stash' })
  await win.waitForFunction((n) => window.sightline.loadDoc('stash', 'hunger').then((b) => (b?.stash?.Flour ?? 0) === n + 3), before, { timeout: 10_000 })
  const quest = await claudeAsk('quest_info', { quest: 'Making Dough' })
  assert(/Flour/.test(quest), `the quest is looked up: ${quest}`)
  const log = await claudeAsk('raid_log', { latest: 3 })
  assert(/raids? logged/i.test(log), `the raid log: ${log.slice(0, 80)}`)
  await win.waitForSelector('.cp >> text=/^claude-code last asked just now · 3 questions/', { timeout: 8_000 })

  // Plan usage: one line in Claude Code's settings, then what its status line would hand over.
  writeFileSync(join(claudeHome, 'settings.json'), JSON.stringify({ model: 'opus' }))
  await win.click('.cp button:has-text("Connect plan usage")')
  await win.waitForSelector('.cp >> text=/^Connected\\. Use Claude Code once/', { timeout: 5_000 })
  const kept = JSON.parse(readFileSync(join(claudeHome, 'settings.json'), 'utf8'))
  assert(kept.model === 'opus' && /claude-plan-usage/.test(kept.statusLine?.command ?? ''), 'its own line, the rest as it was')
  const now = Math.floor(Date.now() / 1000)
  writeFileSync(join(userData, 'claude', 'plan-usage.json'), JSON.stringify({ at: now, five_hour: { used_percentage: 34, resets_at: now + 7200 }, seven_day: { used_percentage: 82, resets_at: now + 200_000 } }))
  if (!(await win.locator('nav >> text=Usage & cost').isVisible())) await win.click('.nav-more')
  await win.click('nav >> text=Usage & cost')
  await win.waitForSelector('.cp-limit:has-text("5-hour limit") >> text=34% used', { timeout: 5_000 })
  await win.waitForSelector('.cp-limit:has-text("Weekly limit") >> text=82% used', { timeout: 5_000 })
  await win.screenshot({ path: join(out, 'claude-plan-usage.png') })
  await win.click('nav >> text=/^Settings$/')
  await win.waitForSelector('.cp-limits', { timeout: 5_000 })
  await win.locator('.cp').first().screenshot({ path: join(out, 'claude-plan.png') })
  await win.click('.cp button:has-text("Disconnect")')
  await win.waitForSelector('.cp button:has-text("Connect plan usage")', { timeout: 5_000 })
  assert(!JSON.parse(readFileSync(join(claudeHome, 'settings.json'), 'utf8')).statusLine, 'taken out again')
  await win.click('.cp label.switch:has-text("Let my Claude app use Sightline") input')
  await win.waitForFunction(() => window.sightline.claudeLinkStatus().then((s) => !s.on), null, { timeout: 5_000 })
  await claudeRpc('ping').then(() => assert(false, 'still answering after it was turned off'), () => undefined)
  return { tools: tools.length, noted }
})

await check('HUNGER watching: the coach sees a raid start, does not call out what you can see yourself, sees you die, logs it with what it saw, and lets you put it right; with live help off it keeps quiet and holds Claude too', async () => {
  // A stand-in for an AI on this computer that reads the screen: it answers with the HUD set here.
  let hud = { phase: 'menu', outcome: null, state: {} }
  let looks = 0
  const server = createServer((req, res) => {
    req.resume()
    req.on('end', () => {
      res.setHeader('content-type', 'application/json')
      if (req.url === '/v1/models') return res.end(JSON.stringify({ data: [{ id: 'fake-vision' }] }))
      looks++
      const answer = { phase: hud.phase, phaseConfidence: 0.95, visibleOutcome: hud.outcome, visibleHealth: null, state: Object.entries(hud.state).map(([key, value]) => ({ key, value: String(value), confidence: 0.95 })), events: [], unreadable: '', screen: null }
      res.end(JSON.stringify({ choices: [{ message: { content: JSON.stringify(answer) }, finish_reason: 'stop' }] }))
    })
  })
  await new Promise((r) => server.listen(0, '127.0.0.1', r))
  const FINE = { health: 'ok', bleeding: 'none', poisoned: 'none', maimed: 'false', armour: 'full', mapOpen: 'closed' }
  try {
    // Something on the screen that changes, so there is always a new picture to read.
    await app.evaluate(({ BrowserWindow }) => {
      const w = new BrowserWindow({ width: 420, height: 320, x: 0, y: 0, alwaysOnTop: true, focusable: false, title: 'Stand-in game' })
      let n = 0
      globalThis.__standIn = { w, t: setInterval(() => !w.isDestroyed() && w.setBackgroundColor(['#803020', '#205080', '#208040'][n++ % 3]), 500) }
    })
    await settings({ profileId: 'hunger', profileModeId: 'expedition', muted: true, saveTendencies: true, vision: { hunger: { onDemand: false, intervalMs: 1000 } }, context: { hunger: { map: 'Sombre Forest', raidMinutes: 25, livePosition: 'Live (my decision)', askAfter: 0 } } })
    await win.evaluate((u) => window.sightline.setCloudSettings({ enabled: true, provider: 'local', visionProvider: 'local', localUrl: u, localModel: 'fake-vision', localVisionModel: 'fake-vision' }), `http://127.0.0.1:${server.address().port}/v1`)
    await win.evaluate(() => window.sightline.claudeLinkSet({ on: true }))
    await win.reload()
    await win.waitForSelector('.hunger-main .no', { timeout: 30_000 })
    const raids = () => win.evaluate(() => window.sightline.loadDoc('expeditions', 'hunger').then((d) => d?.expeditions ?? []))
    const had = (await raids()).length
    await win.click('.no button:has-text("Start watching")')
    await win.click('button.btn.primary.lg')
    await win.click('.modal [role="radio"]:has-text("Screens")')
    await win.locator('.modal .sources .source').first().click({ timeout: 15_000 })
    await win.locator('.modal .btn.primary').click()
    await win.waitForSelector('button.stop', { timeout: 30_000 })
    await win.click('nav >> text=/^Main/')
    await win.waitForSelector('.no .badge >> text=Watching', { timeout: 10_000 })

    hud = { phase: 'round', outcome: null, state: FINE }
    await win.waitForSelector('.hmain-time', { timeout: 25_000 })
    const started = Date.now()
    hud = { phase: 'round', outcome: null, state: { ...FINE, bleeding: 'mid', health: 'very_low' } }
    let seen = ''
    for (let i = 0; i < 40 && !/bleeding mid/.test(seen); i++) (await sleep(500), (seen = await claudeAsk('seen_now')))
    assert(/bleeding mid/.test(seen), `Claude is told what the coach sees: ${seen}`)
    assert(!/bleed|health/i.test((await win.locator('.no-list').allTextContents()).join(' ')), 'your own health and bleeding are not called out')
    await win.locator('.no').screenshot({ path: join(out, 'hunger-noticing.png') })
    await sleep(Math.max(0, 47_000 - (Date.now() - started)))
    hud = { phase: 'match_end', outcome: 'failure', state: {} }
    await win.waitForSelector('.no-ask >> text=Logged for you: died', { timeout: 25_000 })
    await win.waitForSelector('.recap-seen >> text=/When you died you were bleeding/', { timeout: 5_000 })
    assert((await win.locator('.hmain-time').count()) === 0, 'the raid timer stopped')
    await win.waitForFunction((n) => window.sightline.loadDoc('expeditions', 'hunger').then((d) => d?.expeditions?.length === n + 1), had, { timeout: 10_000 })
    await win.screenshot({ path: join(out, 'hunger-watched-raid.png') })
    const newest = async () => (await raids()).sort((a, b) => b.endedAt - a.endedAt)[0]
    const died = await newest()
    assert(died.outcome === 'died' && died.watch?.end.includes('bleeding') && died.startedAt, `logged with what was seen: ${JSON.stringify(died)}`)
    await win.click('.no-ask button:has-text("I got out")')
    await win.waitForFunction((id) => window.sightline.loadDoc('expeditions', 'hunger').then((d) => d.expeditions.find((e) => e.id === id)?.outcome === 'extracted'), died.id, { timeout: 10_000 })
    assert((await raids()).length === had + 1, 'put right, not logged twice')

    // Live help off: the next raid shows and says nothing while it is on, and Claude's questions wait too.
    await win.click('.no-more summary')
    await win.click('.no-more label:has-text("Live help during raids") input')
    hud = { phase: 'menu', outcome: null, state: {} }
    await sleep(4000)
    hud = { phase: 'round', outcome: null, state: { ...FINE, bleeding: 'heavy' } }
    const from = looks
    for (let i = 0; i < 60 && looks < from + 8; i++) await sleep(500)
    assert(looks >= from + 8, `the screen is still read (${looks - from})`)
    assert((await win.locator('.hmain-time, .no-list li').count()) === 0, 'nothing shown during the raid')
    assert(/^Held:/.test(await claudeAsk('find_on_map', { what: 'balloon' })), 'Claude’s look-ups wait')
    assert(/^Held:/.test(await claudeAsk('seen_now')), 'and what the coach sees')
    return { looks }
  } finally {
    await win.locator('button.stop').first().click({ timeout: 3_000 }).catch(() => undefined)
    await app.evaluate(() => (clearInterval(globalThis.__standIn?.t), globalThis.__standIn?.w.destroy()))
    await win.evaluate(() => window.sightline.setCloudSettings({ enabled: false, provider: 'claude', visionProvider: 'claude' }))
    await win.evaluate(() => window.sightline.claudeLinkSet({ on: false }))
    await settings({ vision: {}, context: { hunger: { map: 'Sombre Forest', raidMinutes: 25 } } })
    server.close()
  }
})

await check('HUNGER with no AI at all: the open stash counts itself, and the health bar read off the screen makes a replay of the raid', async () => {
  // The shared screen is a picture of ours: Chromium's stand-in for one is a plain test card. Full: 100%; hurt: 35%.
  const png = (f, name) => {
    const p = join(out, name)
    writeFileSync(p, rgbaPng(f.width, f.height, (x, y) => f.data.subarray((y * f.width + x) * 4, (y * f.width + x) * 4 + 4)))
    return readFileSync(p).toString('base64')
  }
  const pics = {
    stash: png(stashFrame({ h: 1080, slots: STASH_SLOTS }), 'stand-in-stash.png'),
    full: png(barFrame({ h: 1080, pct: 100, plates: 2 }), 'stand-in-full.png'),
    hurt: png(barFrame({ h: 1080, pct: 35, plates: 1 }), 'stand-in-hurt.png'),
  }
  const show = (which) =>
    win.evaluate(async (b64) => {
      const img = await createImageBitmap(new Blob([Uint8Array.from(atob(b64), (c) => c.charCodeAt(0))], { type: 'image/png' }))
      globalThis.__screen.getContext('2d').drawImage(img, 0, 0)
    }, pics[which])
  try {
    writeItemPictures()
    await settings({ profileId: 'hunger', profileModeId: 'expedition', muted: true, saveTendencies: true, context: { hunger: { map: 'Sombre Forest', raidMinutes: 25, askAfter: 0 } } })
    await win.evaluate(() => window.sightline.fetchItemPictures())
    await win.reload()
    await win.waitForSelector('.hunger-main .no', { timeout: 30_000 })
    await win.evaluate(() => {
      const c = document.createElement('canvas')
      c.width = 1920
      c.height = 1080
      const g = c.getContext('2d')
      g.fillRect(0, 0, 1920, 1080)
      globalThis.__screen = c
      // A canvas nobody draws on sends no pictures: touch one pixel, as a game redraws.
      setInterval(() => g.fillRect(0, 0, 1, 1), 200)
      navigator.mediaDevices.getDisplayMedia = async () => c.captureStream(5)
    })
    await win.click('.no button:has-text("Start watching")')
    await win.click('button.btn.primary.lg')
    // HUNGER is offered the screen first (sharing its window has frozen it).
    await win.waitForSelector('.modal [role="radio"][aria-checked="true"]:has-text("Screens")', { timeout: 10_000 })
    await win.locator('.modal .sources .source').first().click({ timeout: 15_000 })
    await win.locator('.modal .btn.primary').click()
    await win.waitForSelector('button.stop', { timeout: 30_000 })
    await win.click('nav >> text=/^Main/')

    await show('stash')
    await win.waitForSelector('.nu-seen >> text=/Read 10 slots on this PC\\./', { timeout: 40_000 }).catch(() => undefined)
    let counted = {}
    for (let i = 0; i < 20; i++) {
      counted = await win.evaluate(() => window.sightline.loadDoc('stash', 'hunger').then((d) => d?.stash ?? {}))
      if (Object.entries(STASH_TOTALS).every(([k, n]) => counted[k] === n)) break
      await sleep(500)
    }
    for (const [k, n] of Object.entries(STASH_TOTALS)) assert(counted[k] === n, `${n} ${k} counted: ${JSON.stringify(counted)}`)
    await win.locator('.nu').screenshot({ path: join(out, 'hunger-stash-by-itself.png') })

    await show('full')
    await win.click('.hmain-bar button:has-text("Start raid")')
    await sleep(15_000)
    await show('hurt')
    await sleep(20_000)
    assert(!/bleed|health/i.test((await win.locator('.no-list').allTextContents()).join(' ')), 'your own health is not called out')
    await win.click('.hmain-bar button:has-text("Died")')
    await win.waitForSelector('.replay .replay-line', { timeout: 10_000 })
    const label = await win.locator('.replay-chart').getAttribute('aria-label')
    await win.locator('.replay').scrollIntoViewIfNeeded()
    await win.screenshot({ path: join(out, 'hunger-replay.png') })
    return { label }
  } finally {
    await win.locator('button.stop').first().click({ timeout: 3_000 }).catch(() => undefined)
    await win.reload()
  }
})

await app.close()

// The maps built into the app, in a test folder of the shape scripts/build-hunger-maps.py writes: every map is
// there at once, nothing to download (the site is out of reach for this launch).
const BUILT_IN = 'HUNGER built-in maps: every map picture and the place positions are there with nothing to download'
if (!process.env.E2E_ONLY || BUILT_IN.includes(process.env.E2E_ONLY)) {
  const bundleDir = join(userData, 'hunger-maps-fixture')
  mkdirSync(bundleDir, { recursive: true })
  const { PICTURE_MAPS, MAP_LEVELS } = await import('../src/core/hunger/atlas.ts')
  const pictures = {}
  for (const id of PICTURE_MAPS) {
    const level = MAP_LEVELS.some((l) => l.id === id)
    pictures[id] = level ? [128, 64] : [96, 96]
    writeFileSync(join(bundleDir, `${id}.png`), solidPng(pictures[id][0], pictures[id][1], level ? [150, 120, 90] : [90, 140, 90]))
  }
  const surface = ['sombre-forest', 'sarlat-farm', 'jacques-bridge']
  for (const slug of surface) copyFileSync(join(atlasDir, `${slug}.json`), join(bundleDir, `${slug}.json`))
  writeFileSync(join(bundleDir, 'manifest.json'), JSON.stringify({ version: 1, madeAt: '2026-12-10T12:00:00Z', source: 'https://hungermap.wiki/', zoom: 3, pictures, atlases: surface }))
  const userData2 = mkdtempSync(join(tmpdir(), 'sightline-e2e-maps-'))
  // What an earlier version left on the PC: Jacques Bridge's picture downloaded before this build (the built-in
  // one takes its place), Sarlat Farm's after it (an update, kept), and a screenshot of your own for Undercroft I.
  const official = join(userData2, 'knowledge', 'hunger.official')
  mkdirSync(official, { recursive: true })
  const seed = (id, wide, high, rgb, when) => {
    const f = join(official, `${id}.png`)
    writeFileSync(f, solidPng(wide, high, rgb))
    utimesSync(f, when, when)
    return f
  }
  const oldDownload = seed('jacques-bridge', 64, 64, [200, 60, 60], new Date('2026-12-01T00:00:00Z'))
  seed('sarlat-farm', 80, 80, [60, 60, 200], new Date('2026-12-11T00:00:00Z'))
  const ownShot = seed('undercroft-i', 100, 50, [220, 220, 40], new Date('2026-12-01T00:00:00Z'))
  mkdirSync(join(userData2, 'pins'), { recursive: true })
  writeFileSync(join(userData2, 'pins', 'hunger.json'), JSON.stringify({ version: 1, pins: [], exact: { 'jacques-bridge': true, 'sarlat-farm': true } }))
  const app2 = await _electron.launch({ executablePath: require('electron'), args: ARGS, cwd: root, env: { ...process.env, SIGHTLINE_USER_DATA: userData2, SIGHTLINE_ATLAS_DIR: join(userData2, 'no-site'), SIGHTLINE_HUNGER_MAPS: bundleDir, ...LINUX_ENV } })
  const w = await app2.firstWindow()
  w.on('pageerror', (e) => logs.push(`pageerror (built-in maps): ${e.message}`))
  await check(BUILT_IN, async () => {
    await w.waitForFunction(() => !!window.sightline, null, { timeout: 30_000 })
    const cur = await w.evaluate(() => window.sightline.loadSettings())
    await w.evaluate((s) => window.sightline.saveSettings(s), { ...cur, onboarded: true, muted: true, profileId: 'hunger', profileModeId: 'expedition', context: { hunger: { map: 'Sombre Forest', raidMinutes: 25 } } })
    await w.reload()
    await w.waitForSelector('nav >> text=Map', { timeout: 30_000 })
    await w.click('nav >> text=Map')
    // The picture straight away: no empty state, no plain map, no button pressed.
    await w.waitForSelector('.pin-map img[src^="blob:"]', { timeout: 10_000 })
    assert((await w.locator('.hm-empty, .hm-plain').count()) === 0, 'no empty state or plain map')
    const size = () => w.evaluate(() => { const i = document.querySelector('.pin-map img'); return `${i.naturalWidth}x${i.naturalHeight}` })
    assert((await size()) === '96x96', `surface picture ${await size()}`)
    await w.waitForSelector('.hm-credit >> text=/Built into the app\./', { timeout: 5_000 })
    await w.waitForSelector('.pin-map-scale', { timeout: 5_000 })
    // The place positions are built in too: a question is answered and drawn with no download.
    await w.fill('.hm-ask input[aria-label="Ask the map"]', 'where are the watchtowers')
    await w.press('.hm-ask input[aria-label="Ask the map"]', 'Enter')
    await w.waitForSelector('.hm-answer.answered >> text=/^4 watchtowers on Sombre Forest/', { timeout: 5_000 })
    assert((await w.locator('.pin-map .hz-answer').count()) >= 4, 'watchtowers drawn on the built-in picture')
    // Every level too.
    assert((await w.locator('.hm-level-empty').count()) === 0, 'no level without a picture')
    await w.click('[aria-label="Levels of Sombre Forest"] button[aria-label="The Pit II"]')
    await w.waitForFunction(() => document.querySelector('.pin-map img')?.naturalWidth === 128, null, { timeout: 5_000 })
    assert((await size()) === '128x64', `level picture ${await size()}`)
    await w.click('.hm-side button:has-text("Setup")')
    await w.waitForSelector('.hm-panel >> text=/built into the app\. The atlas has no place positions/', { timeout: 5_000 })
    assert((await w.locator('.hm-panel button:has-text("Remove picture")').count()) === 0, 'a built-in picture has no Remove')
    await w.waitForSelector('.hm-panel button:has-text("Update from hungermap.wiki")', { timeout: 5_000 })
    await w.waitForSelector('.hm-panel >> text=/All 18 maps are here, built into the app/', { timeout: 5_000 })
    await w.click('.hm-levels button:has-text("Surface")')
    await w.waitForSelector('.hm-panel >> text=/Built into the app from hungermap\.wiki/', { timeout: 5_000 })
    assert((await w.locator('.hm-panel button:has-text("Delete place positions")').count()) === 0, 'built-in place positions have no Delete')
    // Still there after a restart of the window.
    await w.reload()
    await w.waitForSelector('nav >> text=Map', { timeout: 30_000 })
    await w.click('nav >> text=Map')
    await w.waitForSelector('.pin-map img[src^="blob:"]', { timeout: 10_000 })
    await w.screenshot({ path: join(out, 'hunger-map-built-in.png') })
    // The picture downloaded before this build gave way to the built-in one and is gone from the PC.
    const width = (n) => w.waitForFunction((x) => document.querySelector('.pin-map img')?.naturalWidth === x, n, { timeout: 5_000 })
    await w.click('.hm-head [aria-label="Map"] button:has-text("Jacques Bridge")')
    await width(96)
    assert(!existsSync(oldDownload), 'the older download is deleted')
    // One downloaded after it (an update) is kept, with the way back.
    await w.click('.hm-head [aria-label="Map"] button:has-text("Sarlat Farm")')
    await width(80)
    await w.waitForSelector('.hm-credit >> text=/in place of the built-in picture/', { timeout: 5_000 })
    // A screenshot of your own stays until you go back to the built-in map.
    await w.click('[aria-label="Levels of Sarlat Farm"] button[aria-label="Undercroft I"]')
    await width(100)
    await w.click('.hm-side button:has-text("Setup")')
    await w.waitForSelector('.hm-panel >> text=/Your screenshot, saved on this PC/', { timeout: 5_000 })
    await w.click('.hm-panel button:has-text("Back to the built-in map")')
    await width(128)
    assert(!existsSync(ownShot), 'your screenshot is removed from the PC')
    await w.waitForSelector('.hm-panel >> text=/built into the app\. The atlas has no place positions/', { timeout: 5_000 })
  })
  await app2.close()
  rmSync(userData2, { recursive: true, force: true })
}
openaiFake.close()
rmSync(userData, { recursive: true, force: true })
writeFileSync(join(out, 'results.json'), JSON.stringify({ results, logs: logs.slice(-80), main: mainLog.slice(-80) }, null, 1))
console.log(`\n${results.length - failed} of ${results.length} passed`)
if (failed) {
  console.log('Last app console lines:\n' + logs.slice(-20).join('\n'))
  console.log('Last main-process lines:\n' + mainLog.slice(-20).join('\n'))
  process.exitCode = 1
}
