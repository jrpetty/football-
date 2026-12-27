// The plan's usage from Claude Code's status line (electron/claudeUsage.ts): what is put in its settings and taken
// out again, what is left alone, and the script itself run with what Claude Code hands it.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { ClaudeUsage, readPlanUsage } from '../electron/claudeUsage.ts'

const rig = (platform: NodeJS.Platform = process.platform) => {
  const root = mkdtempSync(join(tmpdir(), 'sightline-usage-'))
  const [dir, home] = [join(root, 'app data', 'claude'), join(root, '.claude')]
  mkdirSync(home)
  const settings = join(home, 'settings.json')
  return { root, dir, home, settings, u: new ClaudeUsage(dir, process.execPath, home, platform), read: () => JSON.parse(readFileSync(settings, 'utf8')), done: () => rmSync(root, { recursive: true, force: true }) }
}

test('connect adds one line to the settings and keeps the rest; disconnect takes it out', async () => {
  const r = rig()
  writeFileSync(r.settings, JSON.stringify({ model: 'opus', permissions: { allow: ['Read'] } }))
  assert.equal((await r.u.status()).connected, false)
  const s = await r.u.connect()
  assert.deepEqual([s.connected, s.error, s.usage], [true, null, null])
  assert.deepEqual([r.read().model, r.read().permissions, r.read().statusLine.type], ['opus', { allow: ['Read'] }, 'command'])
  assert.deepEqual(JSON.parse(readFileSync(`${r.settings}.before-sightline`, 'utf8')), { model: 'opus', permissions: { allow: ['Read'] } })
  assert.equal((await r.u.connect()).connected, true, 'again is harmless')
  assert.equal((await r.u.disconnect()).connected, false)
  assert.deepEqual(r.read(), { model: 'opus', permissions: { allow: ['Read'] } })
  r.done()
})

test('left alone: a status line of the player’s, settings that cannot be read, and no Claude Code at all', async () => {
  const r = rig()
  const mine = { statusLine: { type: 'command', command: 'mine.sh' } }
  writeFileSync(r.settings, JSON.stringify(mine))
  const s = await r.u.connect()
  assert.match(s.error!, /already has a status line/)
  assert.match(s.byHand!, /^"statusLine": \{"type":"command"/)
  await r.u.disconnect()
  assert.deepEqual(r.read(), mine)
  writeFileSync(r.settings, '{ // notes\n}')
  assert.match((await r.u.connect()).error!, /could not be read/)
  assert.equal(readFileSync(r.settings, 'utf8'), '{ // notes\n}')
  rmSync(r.home, { recursive: true })
  const none = await r.u.connect()
  assert.deepEqual([none.installed, none.connected, existsSync(r.home)], [false, false, false])
  r.done()
})

test('the command: forward slashes on Windows, and no path that a shell could read as more than a path', () => {
  const win = new ClaudeUsage('C:\\Users\\a b\\AppData\\Roaming\\Sightline Coach\\claude', 'x.exe', 'h', 'win32').command()!
  assert.match(win, /^powershell -NoProfile -ExecutionPolicy RemoteSigned -File "C:/)
  assert.equal(win.includes('\\') && process.platform === 'win32', false)
  for (const bad of ['/home/$(id)/x', '/home/`id`/x', '/home/"x/y']) assert.equal(new ClaudeUsage(bad, '/usr/bin/node', 'h', 'linux').command(), null)
})

test('the script keeps the two percentages and nothing else', async () => {
  const r = rig()
  await r.u.connect()
  const now = Math.floor(Date.now() / 1000)
  const run = (input: string) => {
    // As Claude Code runs it: its command, through a shell.
    const command = r.u.command()!
    return process.platform === 'win32' ? spawnSync('powershell', ['-NoProfile', '-ExecutionPolicy', 'RemoteSigned', '-File', join(r.dir, 'claude-plan-usage.ps1')], { input, encoding: 'utf8' }) : spawnSync('sh', ['-c', command], { input, encoding: 'utf8' })
  }
  const before = run(JSON.stringify({ session_id: 'x', cwd: '/secret', model: { display_name: 'Opus' } }))
  assert.equal(before.stdout.trim(), '')
  assert.equal(run('not json').status, 0)
  const file = join(r.dir, 'plan-usage.json')
  assert.equal(existsSync(file), false)
  const out = run(JSON.stringify({ session_id: 'x', cwd: '/secret', transcript_path: '/secret/t', rate_limits: { five_hour: { used_percentage: 23.5, resets_at: now + 3600 }, seven_day: { used_percentage: 41, resets_at: now + 86_400 } } }))
  assert.match(out.stdout, /^5 h 2[34]% .* week 41%/)
  const kept = JSON.parse(readFileSync(file, 'utf8'))
  assert.deepEqual(Object.keys(kept).sort(), ['at', 'five_hour', 'seven_day'])
  assert.equal(JSON.stringify(kept).includes('secret'), false)
  const s = await r.u.status()
  assert.deepEqual([s.usage!.fiveHour, s.usage!.week], [{ used: 23.5, resetsAt: (now + 3600) * 1000 }, { used: 41, resetsAt: (now + 86_400) * 1000 }])
  // One window only (Claude Code leaves out the ones it does not have).
  run(JSON.stringify({ rate_limits: { seven_day: { used_percentage: 42, resets_at: now + 86_400 } } }))
  assert.deepEqual([(await r.u.status()).usage!.fiveHour, (await r.u.status()).usage!.week!.used], [null, 42])
  r.done()
})

test('kept numbers: a limit that has started again, or nonsense, is not shown', () => {
  const now = 1_800_000_000_000
  const at = now / 1000 - 60
  assert.deepEqual(readPlanUsage({ at, five_hour: { used_percentage: 90, resets_at: at }, seven_day: { used_percentage: 10, resets_at: at + 1e5 } }, now), { fiveHour: null, week: { used: 10, resetsAt: (at + 1e5) * 1000 }, at: at * 1000 })
  for (const bad of [null, {}, { at: 'x' }, { at, five_hour: { used_percentage: -1 } }, { at, five_hour: { used_percentage: '9' } }]) assert.equal(readPlanUsage(bad, now), null)
})
