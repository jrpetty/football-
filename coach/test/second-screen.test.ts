import assert from 'node:assert/strict'
import { request } from 'node:http'
import { test } from 'node:test'
import { isLocalAddress, SecondScreen, type ScreenView } from '../electron/secondScreen.ts'
import { SCREEN_CSS, SCREEN_HTML, SCREEN_JS } from '../electron/screenPage.ts'

const PNG = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0, 0x49, 0x48, 0x44, 0x52])
const VIEW: ScreenView = { map: 'the-pit-ii', name: 'The Pit II', picture: 'kept', aspect: 0.5, title: 'Raid plan', caption: '3 stops', raidEndsAt: Date.now() + 600_000, pins: [{ x: 0.3, y: 0.5, glyph: '⇩', colour: '#8ab4ff', label: 'Way down' }], spots: [], paths: [], me: { x: 0.5, y: 0.5 } }

function call(port: number, path: string, opts: { method?: string; host?: string; token?: string; body?: string; type?: string } = {}): Promise<{ status: number; headers: Record<string, string | string[] | undefined>; body: string }> {
  return new Promise((resolve, reject) => {
    const req = request({ host: '127.0.0.1', port, path, method: opts.method ?? 'GET', headers: { host: opts.host ?? `127.0.0.1:${port}`, ...(opts.token ? { authorization: `Bearer ${opts.token}` } : {}), ...(opts.body !== undefined ? { 'content-type': opts.type ?? 'application/json', 'content-length': Buffer.byteLength(opts.body) } : {}) } }, (res) => {
      let body = ''
      res.setEncoding('latin1')
      res.on('data', (c) => (body += c))
      res.on('end', () => resolve({ status: res.statusCode ?? 0, headers: res.headers, body }))
    })
    req.on('error', reject)
    if (opts.body !== undefined) req.write(opts.body)
    req.end()
  })
}

async function started() {
  const asked: string[] = []
  const s = new SecondScreen({ html: SCREEN_HTML, js: SCREEN_JS, css: SCREEN_CSS }, async (map, source) => (asked.push(`${map}:${source}`), PNG), () => ['192.168.1.50'])
  const st = await s.start(0)
  assert.ok(st.on, 'on')
  const port = Number(new URL(st.urls[0]).port)
  return { s, port, asked }
}

test('only this computer and its local network', () => {
  for (const a of ['192.168.1.5', '10.0.0.1', '172.20.1.1', '127.0.0.1', '::1', '::ffff:192.168.1.5', 'fe80::1', 'fd12:3456::1', '169.254.3.4']) assert.ok(isLocalAddress(a), a)
  for (const a of ['8.8.8.8', '172.32.0.1', '192.169.0.1', '::ffff:8.8.8.8', '2001:db8::1', '', undefined]) assert.ok(!isLocalAddress(a), String(a))
})

test('the page: answered under this PC\'s own address only, with strict rules; nothing else', async () => {
  const { s, port } = await started()
  try {
    const page = await call(port, '/')
    assert.equal(page.status, 200)
    assert.match(String(page.headers['content-security-policy']), /default-src 'none'; script-src 'self'/)
    assert.equal(page.headers['x-content-type-options'], 'nosniff')
    assert.equal(page.headers['cache-control'], 'no-store')
    assert.match(page.body, /<script src="\/screen.js"><\/script>/)
    assert.equal((await call(port, '/', { host: `192.168.1.50:${port}` })).status, 200, 'its LAN address')
    // A name that points here from elsewhere (DNS rebinding) is refused, and so is another port.
    await assert.rejects(call(port, '/', { host: `evil.example:${port}` }).then((r) => (r.status === 403 ? Promise.reject(new Error('refused')) : r)))
    await assert.rejects(call(port, '/', { host: '127.0.0.1:1' }).then((r) => (r.status === 403 ? Promise.reject(new Error('refused')) : r)))
    assert.equal((await call(port, '/', { method: 'PUT' })).status, 405)
    assert.equal((await call(port, '/settings.json')).status, 404)
    assert.equal((await call(port, '/api/view')).status, 401, 'nothing without pairing')
    assert.equal((await call(port, '/api/picture?map=the-pit-ii')).status, 401)
  } finally {
    s.stop()
  }
})

test('pairing: the code on the PC gives a token once; wrong codes change it after five; a token sees the map', async () => {
  const { s, port, asked } = await started()
  try {
    const first = s.status().code!
    assert.match(first, /^\d{6}$/)
    const wrong = first === '000000' ? '111111' : '000000'
    assert.equal((await call(port, '/pair', { method: 'POST', body: JSON.stringify({ code: wrong }) })).status, 403)
    assert.equal(s.status().wrong, 1)
    assert.equal(s.status().code, first, 'one wrong try keeps the code')
    for (let i = 0; i < 4; i++) await call(port, '/pair', { method: 'POST', body: JSON.stringify({ code: wrong }) })
    const second = s.status().code!
    assert.notEqual(second, first, 'five wrong tries and the code changes')
    assert.equal((await call(port, '/pair', { method: 'POST', body: JSON.stringify({ code: first }) })).status, 403, 'the old code is gone')
    assert.equal(s.status().code, second, 'the new code has its own five tries')
    assert.equal(s.status().wrong, 6, 'every wrong try counted for the app')
    const ok = await call(port, '/pair', { method: 'POST', body: JSON.stringify({ code: `${second.slice(0, 3)} ${second.slice(3)}` }) })
    assert.equal(ok.status, 200)
    const token = (JSON.parse(ok.body) as { token: string }).token
    assert.match(token, /^[A-Za-z0-9_-]{22}$/)
    assert.equal(s.status().devices, 1)
    assert.notEqual(s.status().code, second, 'a code pairs one device')
    assert.equal((await call(port, '/api/view', { token })).body, 'null', 'nothing to show yet')
    s.setView(VIEW)
    const v = JSON.parse((await call(port, '/api/view', { token })).body) as ScreenView & { raidLeftMs: number }
    assert.equal(v.name, 'The Pit II')
    assert.equal(v.pins[0].label, 'Way down')
    assert.ok(v.raidLeftMs > 590_000 && v.raidLeftMs <= 600_000)
    const pic = await call(port, '/api/picture?map=the-pit-ii', { token })
    assert.equal(pic.status, 200)
    assert.equal(pic.headers['content-type'], 'image/png')
    assert.deepEqual(asked, ['the-pit-ii:kept'])
    assert.equal((await call(port, '/api/picture?map=sombre-forest', { token })).status, 404, 'only the map on show')
    assert.equal((await call(port, '/api/view', { token: 'A'.repeat(22) })).status, 401, 'a made-up token')
  } finally {
    s.stop()
  }
})

test('limits: a body too big, not JSON, too many tries from one address; stop forgets every device', async () => {
  const { s, port } = await started()
  try {
    assert.equal((await call(port, '/pair', { method: 'POST', body: 'x'.repeat(500) })).status, 413)
    assert.equal((await call(port, '/pair', { method: 'POST', body: 'code=1', type: 'application/x-www-form-urlencoded' })).status, 415)
    let last = 0
    for (let i = 0; i < 10; i++) last = (await call(port, '/pair', { method: 'POST', body: '{"code":"12"}' })).status
    assert.equal(last, 429, 'too many tries in a minute')
  } finally {
    s.stop()
  }
  const again = await started()
  const code = again.s.status().code!
  const token = (JSON.parse((await call(again.port, '/pair', { method: 'POST', body: JSON.stringify({ code }) })).body) as { token: string }).token
  assert.equal((await call(again.port, '/api/view', { token })).status, 200)
  const st = again.s.stop()
  assert.deepEqual(st, { on: false, urls: [], port: null, code: null, devices: 0, wrong: 0, error: null })
  await assert.rejects(call(again.port, '/api/view', { token }), 'nothing answers once stopped')
})

test('the page builds what it shows with DOM methods only', () => {
  assert.ok(!/innerHTML|outerHTML|insertAdjacentHTML|document\.write|eval\(|new Function/.test(SCREEN_JS))
  assert.ok(!/<script>/.test(SCREEN_HTML) && !/ on[a-z]+=/.test(SCREEN_HTML), 'no inline script or handlers')
})
