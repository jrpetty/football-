// The link for the player's own Claude app (electron/claudeLink.ts): who it answers, what it offers, and the add-on
// file for the Claude app. Real requests to the real server on this computer, with stand-in answers.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { request } from 'node:http'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { crc32 } from 'node:zlib'
import { addOn, ClaudeLink, mcpTools, writeAddOn, type LinkAnswer } from '../electron/claudeLink.ts'
import { raidLogText, seenText } from '../src/core/hunger/linkAnswers.ts'
import { LINK_WRITES, linkTools } from '../src/core/hunger/linkTools.ts'
import type { Expedition } from '../src/core/hunger/expeditionBook.ts'

type Sent = { status: number; body: any }
function send(port: number, opts: { method?: string; path?: string; headers?: Record<string, string>; body?: unknown }): Promise<Sent> {
  return new Promise((resolve, reject) => {
    const body = opts.body === undefined ? '' : typeof opts.body === 'string' ? opts.body : JSON.stringify(opts.body)
    const req = request({ host: '127.0.0.1', port, path: opts.path ?? '/mcp', method: opts.method ?? 'POST', headers: { 'content-type': 'application/json', ...opts.headers } }, (res) => {
      let t = ''
      res.on('data', (c) => (t += c))
      res.on('end', () => resolve({ status: res.statusCode!, body: t ? JSON.parse(t) : null }))
    })
    req.on('error', reject)
    req.end(body)
  })
}

async function rig(run: (tool: string, args: Record<string, unknown>) => Promise<LinkAnswer> = async (tool, args) => ({ text: `${tool} ${JSON.stringify(args)}` })) {
  const dir = mkdtempSync(join(tmpdir(), 'sightline-link-'))
  // A free port, so the tests do not meet a real copy of the app.
  writeFileSync(join(dir, 'link.json'), '{"nonsense":1}')
  const link = new ClaudeLink(join(dir, 'link.json'), '1.2.3', run)
  await link.load()
  const s = await link.set({ on: true })
  const port = Number(new URL(s.url!).port)
  const token = JSON.parse(readFileSync(join(dir, 'link.json'), 'utf8')).token as string
  const auth = { authorization: `Bearer ${token}` }
  const rpc = async (method: string, params?: unknown) => (await send(port, { headers: auth, body: { jsonrpc: '2.0', id: 1, method, params } })).body
  return { dir, link, port, token, auth, rpc, done: () => (link.stop(), rmSync(dir, { recursive: true, force: true })) }
}

test('off until turned on; on, it answers only with its key, under its own address, and never a web page', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'sightline-link-'))
  const off = new ClaudeLink(join(dir, 'link.json'), '1', async () => ({ text: '' }))
  await off.load()
  assert.deepEqual([off.status().on, off.status().url, off.status().command], [false, null, null])
  rmSync(dir, { recursive: true, force: true })

  const r = await rig()
  const ping = { jsonrpc: '2.0', id: 1, method: 'ping' }
  assert.equal((await send(r.port, { body: ping })).status, 401)
  assert.equal((await send(r.port, { body: ping, headers: { authorization: `Bearer ${'x'.repeat(43)}` } })).status, 401)
  assert.equal((await send(r.port, { body: ping, headers: { ...r.auth, host: `evil.example:${r.port}` } })).status, 403)
  assert.equal((await send(r.port, { body: ping, headers: { ...r.auth, origin: 'http://localhost:3000' } })).status, 403)
  assert.equal((await send(r.port, { body: ping, headers: { ...r.auth, 'content-type': 'text/plain' } })).status, 415)
  assert.equal((await send(r.port, { body: 'x'.repeat(70_000), headers: r.auth })).status, 413)
  assert.equal((await send(r.port, { body: '{', headers: r.auth })).status, 400)
  assert.equal((await send(r.port, { body: [ping], headers: r.auth })).status, 400)
  assert.equal((await send(r.port, { method: 'GET', headers: r.auth })).status, 405)
  assert.equal((await send(r.port, { path: '/', headers: r.auth, body: ping })).status, 404)
  assert.deepEqual((await send(r.port, { headers: r.auth, body: ping })).body, { jsonrpc: '2.0', id: 1, result: {} })
  assert.equal((await send(r.port, { headers: r.auth, body: { jsonrpc: '2.0', method: 'notifications/initialized' } })).status, 202)
  if (process.platform !== 'win32') assert.equal(statSync(join(r.dir, 'link.json')).mode & 0o077, 0, 'the key is the player’s to read only')
  // A new key: the old one stops working at once.
  await r.link.newKey()
  assert.equal((await send(r.port, { headers: r.auth, body: ping })).status, 401)
  await r.link.set({ on: false })
  await assert.rejects(send(r.port, { headers: r.auth, body: ping }))
  r.done()
})

test('it says what it is, lists the HUNGER tools, runs one, and the picture only with its switch on', async () => {
  const asked: string[] = []
  const r = await rig(async (tool, args) => {
    asked.push(tool)
    if (tool === 'screen_picture') return { text: 'now', jpeg: new Uint8Array([0xff, 0xd8, 1]) }
    if (tool === 'stash') throw new Error('no')
    return { text: `${tool} ${JSON.stringify(args)}` }
  })
  const hi = await r.rpc('initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 'claude-ai <b>', version: '1' } })
  assert.equal(hi.result.protocolVersion, '2025-06-18')
  assert.equal(hi.result.serverInfo.name, 'sightline')
  assert.match(hi.result.instructions, /never claim to know where other players are/)
  assert.equal(r.link.status().client, 'claude-ai b')
  assert.equal((await r.rpc('initialize', { protocolVersion: '1999-01-01' })).result.protocolVersion, '2025-06-18')
  const tools = (await r.rpc('tools/list')).result.tools
  assert.deepEqual(tools.map((t: { name: string }) => t.name), linkTools(false).map((t) => t.name))
  assert.equal(tools.find((t: { name: string }) => t.name === 'update_stash').annotations.readOnlyHint, false)
  assert.equal(tools.find((t: { name: string }) => t.name === 'raid_log').annotations.readOnlyHint, true)
  assert.deepEqual((await r.rpc('tools/call', { name: 'find_on_map', arguments: { what: 'mill' } })).result, { content: [{ type: 'text', text: 'find_on_map {"what":"mill"}' }] })
  assert.equal((await r.rpc('tools/call', { name: 'stash', arguments: {} })).result.isError, true)
  assert.equal((await r.rpc('tools/call', { name: 'screen_picture' })).error.code, -32602)
  assert.equal((await r.rpc('tools/call', { name: 'rm -rf' })).error.code, -32602)
  assert.equal((await r.rpc('resources/list')).error.code, -32601)
  await r.link.set({ picture: true })
  const pic = (await r.rpc('tools/call', { name: 'screen_picture' })).result.content
  assert.deepEqual([pic[0].type, pic[0].mimeType, pic[1].text], ['image', 'image/jpeg', 'now'])
  assert.deepEqual(asked, ['find_on_map', 'stash', 'screen_picture'])
  // Left on: on again at the next start, with the same key and port.
  r.link.stop()
  const again = new ClaudeLink(join(r.dir, 'link.json'), '1.2.3', async () => ({ text: '' }))
  await again.load()
  assert.equal(again.status().url, `http://127.0.0.1:${r.port}/mcp`)
  assert.match(again.status().command!, new RegExp(`^claude mcp add --scope user --transport http sightline http://127\\.0\\.0\\.1:${r.port}/mcp --header "Authorization: Bearer ${r.token}"$`))
  again.stop()
  r.done()
})

/** The files in a stored zip, its sums checked. */
function unzip(b: Buffer): Record<string, string> {
  const out: Record<string, string> = {}
  const end = b.length - 22
  assert.equal(b.readUInt32LE(end), 0x06054b50)
  let at = b.readUInt32LE(end + 16)
  for (let i = 0; i < b.readUInt16LE(end + 10); i++) {
    assert.equal(b.readUInt32LE(at), 0x02014b50)
    const n = b.readUInt16LE(at + 28)
    const name = b.toString('utf8', at + 46, at + 46 + n)
    const head = b.readUInt32LE(at + 42)
    const from = head + 30 + b.readUInt16LE(head + 26)
    const data = b.subarray(from, from + b.readUInt32LE(at + 24))
    assert.equal(crc32(data), b.readUInt32LE(at + 16))
    out[name] = data.toString('utf8')
    at += 46 + n
  }
  return out
}

test('the add-on for the Claude app: a proper file, no key in it, and its script passes messages on', async () => {
  const r = await rig()
  const files = unzip(readFileSync(await writeAddOn(r.dir, r.link.keyFile, '1.2.3')))
  const m = JSON.parse(files['manifest.json'])
  assert.deepEqual([m.manifest_version, m.version, m.server.type, m.server.mcp_config.env.SIGHTLINE_LINK], ['0.3', '1.2.3', 'node', r.link.keyFile])
  assert.equal(JSON.stringify(files).includes(r.token), false)
  assert.deepEqual(addOn('x', '1'), addOn('x', '1'))

  writeFileSync(join(r.dir, 'index.js'), files['server/index.js'])
  const child = spawn(process.execPath, [join(r.dir, 'index.js')], { env: { ...process.env, SIGHTLINE_LINK: r.link.keyFile }, stdio: ['pipe', 'pipe', 'inherit'] })
  let text = ''
  child.stdout.on('data', (d) => (text += d))
  const ask = async (id: number, method: string, params?: unknown) => {
    child.stdin.write(`${JSON.stringify({ jsonrpc: '2.0', id, method, params })}\n`)
    for (let i = 0; i < 200; i++) {
      const hit = text.split('\n').filter(Boolean).map((l) => JSON.parse(l)).find((x) => x.id === id)
      if (hit) return hit
      await new Promise((ok) => setTimeout(ok, 25))
    }
    throw new Error(`no answer to ${method}`)
  }
  assert.equal((await ask(1, 'initialize', { protocolVersion: '2025-06-18' })).result.serverInfo.version, '1.2.3')
  child.stdin.write('{"jsonrpc":"2.0","method":"notifications/initialized"}\nnot json\n')
  assert.equal((await ask(2, 'tools/call', { name: 'way_out', arguments: { mode: 'safest' } })).result.content[0].text, 'way_out {"mode":"safest"}')
  // Sightline closed or its link off: the tools are still listed, and a call says to open the app.
  await r.link.set({ on: false })
  assert.equal((await ask(3, 'tools/list')).result.tools.length, mcpTools(false).length)
  assert.match((await ask(4, 'tools/call', { name: 'way_out', arguments: {} })).result.content[0].text, /^Sightline Coach is not open/)
  assert.equal(text.split('\n').filter(Boolean).length, 4, 'nothing is said to a notification')
  child.kill()
  r.done()
})

test('what the raid log and the HUD say for Claude', () => {
  const e = (i: number, more: Partial<Expedition>): Expedition => ({ id: `ex-a${i}`, map: 'sombre-forest', endedAt: Date.UTC(2026, 11, i, 20), outcome: 'died', haul: {}, ...more })
  assert.match(raidLogText([], 8, true), /^No raids logged/)
  const raids = [e(1, { place: 'Pale Quarry', killedBy: 'Players', watch: { bled: 40, poisoned: 0, low: 0, broken: 0, drops: 1, end: ['bleeding'] } }), e(2, { place: 'Pale Quarry', killedBy: 'Players' }), e(3, { outcome: 'extracted', worth: 500 })]
  const t = raidLogText(raids, 2, false)
  assert.match(t, /^3 raids logged: 1 got out, 2 died\. Got out by map: Sombre Forest 1 of 3\./)
  assert.match(t, /What killed them: Players 2\./)
  assert.match(t, /Where they die most: Pale Quarry \(Sombre Forest\) 2 times\./)
  assert.equal(t.split('\n- ').length - 1, 2)
  const s = seenText({ watching: true, hud: [{ label: 'Health', value: 'low' }], hudAt: 1000, notices: [{ text: 'Bleeding.', at: 0 }], last: raids[0], debrief: null }, 5000)
  assert.match(s, /^On their HUD \(4 s ago\): health low\.\nNoticed this raid: Bleeding\. \(5 s ago\)\nLast raid: .*seen on their HUD: When you died you were bleeding\./)
  for (const w of LINK_WRITES) assert.ok(linkTools(false).some((x) => x.name === w), w)
})
