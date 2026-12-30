// The cast of the title picture, posed in the game's own studio and written
// out for Blender: node export.cjs OUTDIR   (needs playwright)
const { chromium } = require(process.env.PLAYWRIGHT || 'playwright')
const fs = require('fs'), path = require('path')
const { execSync } = require('child_process')
const OUT = path.resolve(process.argv[2]), GAME = process.env.GAME || path.resolve(__dirname, '../../..')
fs.mkdirSync(OUT, { recursive: true })
execSync(`node dev-build.mjs src/dev/studio.js ${OUT}/studio.html`, { cwd: GAME, stdio: 'inherit' })
const one = (name, s) => ({ t: 'char', name, ...s })
const CAST = [
  one('leader', { occ: 'drifter', seed: 9, hair: 'short', w: 'rifle', anim: 'rifleReady', pre: 'rifleReady' }),
  one('scout', { occ: 'scout', seed: 21, female: true, hair: 'ponytail', w: 'crossbow', anim: 'aim', pre: 'rifleReady', aim: true }),
  one('hand', { occ: 'carpenter', seed: 5, hair: 'curly', w: 'axe', anim: 'meleeReady', pre: 'meleeReady' }),
  ...Array.from({ length: 14 }, (_, i) => one('dead' + i, { zombie: ['walker', 'walker', 'runner', 'walker', 'brute'][i % 5], seed: 3 + i * 7, anim: i % 3 ? 'zwalk' : 'zrun', time: 0.3 + i * 0.37, speed: i % 3 ? 0.9 : 2.4 })),
]
const THINGS = [
  { t: 'van', name: 'van' }, { t: 'car', name: 'wreck0', a: 'sedan', b: 3, wreck: true }, { t: 'car', name: 'wreck1', a: 'suv', b: 8, wreck: true }, { t: 'bus', name: 'bus' },
  { t: 'tree', name: 'dead0t', a: 'dead', b: 1 }, { t: 'tree', name: 'dead1t', a: 'dead', b: 2 }, { t: 'tree', name: 'pine0', a: 'pine', b: 1 }, { t: 'tree', name: 'pine1', a: 'pine', b: 3 },
]
;(async () => {
  const b = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] })
  const p = await b.newPage()
  p.on('pageerror', (e) => console.log('PAGEERROR', e.message))
  await p.goto('file://' + OUT + '/studio.html?q=low')
  await p.waitForFunction(() => window.__ready, null, { timeout: 120000 })
  for (const s of [...CAST, ...THINGS]) {
    const r = JSON.parse(await p.evaluate((x) => window.__export([x]), s))
    for (const m of Object.values(r.mats)) { m.map = null; m.normal = null }
    fs.writeFileSync(`${OUT}/${s.name}.json`, JSON.stringify(r))
    console.log(s.name, r.things[0].meshes.flatMap((m) => m.parts.map((q) => q.mat)).join(' ').slice(0, 120))
  }
  const T = JSON.parse(await p.evaluate(() => window.__export([], ['cloth', 'denim', 'plaid', 'leather', 'knit', 'planks', 'wood', 'corrugated', 'rust', 'canvas', 'metal', 'gunmetal', 'stockwood', 'bark', 'needleCard', 'leafCard', 'carPaint', 'camo', 'concrete', 'dirt', 'brick'])))
  const mats = {}
  for (const [k, m] of Object.entries(T.mats)) {
    for (const w of ['map', 'normal']) if (m[w]) { fs.writeFileSync(`${OUT}/${k}_${w}.png`, Buffer.from(m[w].url.split(',')[1], 'base64')); m[w] = { up: m[w].up } }
    mats[k] = m
  }
  fs.writeFileSync(OUT + '/mats.json', JSON.stringify(mats))
  await b.close()
})()
