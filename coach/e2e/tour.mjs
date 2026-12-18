// A look at every screen: launches the built app with HUNGER picked and saves a picture of each section.
//   npm run build && xvfb-run -a -s "-screen 0 1600x1000x24" node e2e/tour.mjs <folder> [game id]
import { createRequire } from 'node:module'
import { mkdirSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { _electron } from 'playwright-core'

const require = createRequire(import.meta.url)
const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const out = process.argv[2] ?? join(root, 'e2e-output', 'tour')
const game = process.argv[3] ?? 'hunger'
mkdirSync(out, { recursive: true })
const userData = mkdtempSync(join(tmpdir(), 'sightline-tour-'))
const app = await _electron.launch({
  executablePath: require('electron'),
  args: ['.', ...(process.platform === 'linux' ? ['--no-sandbox', '--ozone-platform=x11', '--disable-features=GlobalShortcutsPortal'] : [])],
  cwd: root,
  env: { ...process.env, SIGHTLINE_USER_DATA: userData, ...(process.platform === 'linux' ? { DBUS_SESSION_BUS_ADDRESS: 'disabled:' } : {}) },
})
try {
  const win = await app.firstWindow()
  await win.waitForFunction(() => !!window.sightline, null, { timeout: 30_000 })
  const cur = await win.evaluate(() => window.sightline.loadSettings())
  await win.evaluate((s) => window.sightline.saveSettings(s), { ...cur, onboarded: true, profileId: game, ...(game === 'hunger' ? { profileModeId: 'expedition', context: { hunger: { map: 'Sarlat Farm', challenges: 1 } } } : {}) })
  await win.reload()
  await win.waitForSelector('nav.nav button', { timeout: 30_000 })
  await new Promise((r) => setTimeout(r, 2500))
  // The folded part of the menu is opened so that its screens are in the tour too.
  const more = win.locator('nav.nav .nav-more')
  if ((await more.count()) && (await more.getAttribute('aria-expanded')) !== 'true') await more.click()
  const n = await win.locator('nav.nav button:not(.nav-more)').count()
  for (let i = 0; i < n; i++) {
    const b = win.locator('nav.nav button:not(.nav-more)').nth(i)
    const label = (await b.innerText()).split('\n')[0].trim()
    if (!(await b.isVisible())) continue
    await b.click()
    await new Promise((r) => setTimeout(r, 1200))
    const name = `${String(i + 1).padStart(2, '0')}-${label.toLowerCase().replace(/[^a-z0-9]+/g, '-')}`
    await win.screenshot({ path: join(out, `${name}.png`) })
    console.log(name)
  }
} finally {
  await app.close()
  rmSync(userData, { recursive: true, force: true })
}
