// The Holdout server: serves the game, relays multiplayer frames between
// browsers over WebSockets, and keeps always-on camps.
//
//   node server/build.mjs      build the page and the camp worker
//   node server/server.mjs     run (PORT, DATA_DIR from the environment)
//
// A camp is a room with a code. Its host is either a player's browser (a
// hosted camp: the server only relays) or a worker thread running the camp
// with the game's own code (an always-on camp, saved under DATA_DIR and
// loaded whenever someone joins).
import http from 'node:http'
import zlib from 'node:zlib'
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import { fileURLToPath } from 'node:url'
import { Worker } from 'node:worker_threads'
import { WebSocketServer } from 'ws'
import { Weekly, weekly as weekOf } from './dist/weekly.mjs'
import { MANIFEST, appTags, tags, landing, siteOf, isPreview } from './share.mjs'
import { Pulse, statsPage } from './pulse.mjs'

const here = path.dirname(fileURLToPath(import.meta.url))
const PORT = +(process.env.PORT || 8080)
const DATA = path.resolve(process.env.DATA_DIR || path.join(here, 'data'))
const CAMPS = path.join(DATA, 'camps')
const PUBLIC = path.join(here, 'public')
const OG = path.join(PUBLIC, 'og.jpg')
const WORKER = path.join(here, 'dist', 'camp.mjs')
const PROTO = 2
const UNLOAD_AFTER = +(process.env.UNLOAD_AFTER_MS || 120e3) // an empty always-on camp goes back to disk
const DEBUG = !!process.env.HOLDOUT_DEBUG
const HOST_GRACE = 90e3 // a hosted camp waits this long for its host to return
const MAX_CAMPS = +(process.env.MAX_CAMPS || 1000)
const MAX_LOADED = +(process.env.MAX_LOADED || 10) // about 27 MB each: ten fit a 512 MB machine
fs.mkdirSync(CAMPS, { recursive: true })

const rid = (n = 8) => Array.from(crypto.randomBytes(n), (b) => 'abcdefghijkmnpqrstuvwxyz23456789'[b % 32]).join('')
const newCode = () => rid(5).toUpperCase()
const validCode = (c) => typeof c === 'string' && /^[A-Z0-9]{5}$/.test(c)
const log = (...a) => console.log(new Date().toISOString().slice(0, 19), ...a)
const clean = (t, n) => String(t ?? '').replace(/[\u0000-\u001f<>]/g, '').trim().slice(0, n)

// ---------------------------------------------------------------- the page
let page = null
function loadPage() {
  const file = path.join(PUBLIC, 'index.html')
  if (!fs.existsSync(file)) return (page = null)
  // what the link looks like in a chat goes in the head
  const raw = Buffer.from(fs.readFileSync(file, 'utf8').replace('<title>', () => tags(siteOf()) + '\n' + appTags() + '\n<title>'))
  page = {
    raw,
    gz: zlib.gzipSync(raw, { level: 9 }),
    br: zlib.brotliCompressSync(raw, { params: { [zlib.constants.BROTLI_PARAM_QUALITY]: 10 } }),
    etag: '"' + crypto.createHash('sha1').update(raw).digest('hex').slice(0, 20) + '"',
  }
  log(`page ${(raw.length / 1024).toFixed(0)} KB, gzip ${(page.gz.length / 1024).toFixed(0)} KB, brotli ${(page.br.length / 1024).toFixed(0)} KB`)
}
loadPage()

// ---------------------------------------------------------------- camps on disk
const INDEX = path.join(CAMPS, 'index.json')
let index = {}
try {
  index = JSON.parse(fs.readFileSync(INDEX, 'utf8'))
} catch {}
function writeIndex() {
  const tmp = INDEX + '.tmp'
  fs.writeFileSync(tmp, JSON.stringify(index))
  fs.renameSync(tmp, INDEX)
}
const plain = (code) => path.join(CAMPS, code + '.json') // camps from before saves were packed
const packed = (code) => plain(code) + '.gz'
const onDisk = (code) => fs.existsSync(packed(code)) || fs.existsSync(plain(code))
function readCamp(code) {
  if (fs.existsSync(packed(code))) return zlib.gunzipSync(fs.readFileSync(packed(code))).toString('utf8')
  return fs.readFileSync(plain(code), 'utf8')
}
function saveCamp(code, json, meta) {
  const file = packed(code)
  const tmp = file + '.tmp'
  fs.writeFileSync(tmp, zlib.gzipSync(json, { level: 6 }))
  fs.renameSync(tmp, file)
  fs.rmSync(plain(code), { force: true })
  index[code] = { ...(index[code] || {}), ...meta, updated: Date.now() }
  writeIndex()
}

// ---------------------------------------------------------------- the weekly challenge
const weekly = new Weekly(path.join(DATA, 'weekly'), log)
const pulse = new Pulse(path.join(DATA, 'pulse'), log)
// A small JSON body, or null.
function readBody(req, max = 4096) {
  return new Promise((resolve) => {
    let s = ''
    req.on('data', (d) => {
      s += d
      if (s.length > max) (resolve(null), req.destroy())
    })
    req.on('end', () => {
      try {
        resolve(JSON.parse(s))
      } catch {
        resolve(null)
      }
    })
    req.on('error', () => resolve(null))
  })
}
// So many calls a minute from one address, no more.
const calls = new Map()
function tooMany(ip, per = 60) {
  const t = Date.now()
  const c = calls.get(ip)
  if (!c || t - c.t > 60e3) return calls.set(ip, { t, n: 1 }), false
  return ++c.n > per
}
setInterval(() => {
  for (const [ip, c] of calls) if (Date.now() - c.t > 60e3) calls.delete(ip)
}, 60e3).unref()

// ---------------------------------------------------------------- rooms
const rooms = new Map() // code -> room
const clients = new Map() // id -> client
function send(c, m) {
  if (c?.ws.readyState === 1) c.ws.send(JSON.stringify(m))
}

// An always-on camp in its worker. A camp on its way to disk is waited for:
// loading the save before it is written would bring back an older camp.
const leaving = new Map() // code -> resolves when its last save is on disk
async function startCamp(code, opt = {}) {
  await leaving.get(code)
  return rooms.get(code) || openCamp(code, opt)
}
function openCamp(code, { create = null } = {}) {
  const loaded = [...rooms.values()].filter((r) => r.kind === 'server')
  if (loaded.length >= MAX_LOADED) {
    // make room: a camp with nobody in it can wait on disk
    const idle = loaded.find((r) => !r.guests.size && r.up)
    if (!idle) return null
    stopCamp(idle)
  }
  if (!create && !onDisk(code)) return null
  const state = create ? null : readCamp(code)
  const room = { code, kind: 'server', host: null, guests: new Map(), info: index[code] || null, ready: null, unload: null }
  const worker = new Worker(WORKER, { workerData: { code, create, state }, resourceLimits: { maxOldGenerationSizeMb: 128 } })
  room.worker = worker
  room.ready = new Promise((resolve, reject) => {
    room.readyOk = resolve
    worker.once('error', reject)
  })
  worker.on('message', (m) => {
    if (m.f) {
      const to = m.f.to
      if (to) send(room.guests.get(to), { op: 'f', from: 'server', f: m.f })
      else for (const g of room.guests.values()) send(g, { op: 'f', from: 'server', f: m.f })
    } else if (m.save) saveCamp(code, m.save, m.meta)
    else if (m.c2c) routeC2C(code, m.c2c)
    else if (m.info) {
      room.info = { ...m.info, kind: 'server' }
      if (index[code]) Object.assign(index[code], m.info)
    }
    else if (m.debugReply != null) send(clients.get(room.debugWho), { op: 'debug', id: m.debugReply, result: m.result, error: m.error })
    else if (m.ready) {
      room.info = m.meta
      room.up = true
      room.readyOk()
    } else if (m.log) log(m.log)
  })
  worker.on('error', (e) => {
    log(`camp ${code} crashed:`, e)
    // cut their lines: each dials again and the camp loads from its last save
    for (const g of room.guests.values()) g.ws.close(1012, 'restart')
    if (rooms.get(code) === room) rooms.delete(code)
  })
  worker.on('exit', () => rooms.get(code) === room && rooms.delete(code))
  rooms.set(code, room)
  log(`camp ${code} ${create ? 'created' : 'loaded'}`)
  return room
}
// A message from one always-on camp to another (game/rivals.js): into the
// target's worker, loading it from disk if it is put away. One that can't
// be delivered goes back to its sender, which returns what it held.
async function routeC2C(fromCode, m) {
  const to = String(m?.to || '')
  let room = rooms.get(to)
  if (!room || room.kind !== 'server') room = index[to] && !index[to].over ? await startCamp(to) : null
  if (!room) return bounce(fromCode, m)
  try {
    await room.ready
    room.worker.postMessage({ c2c: { from: { code: fromCode, name: String(m.from?.name || fromCode).slice(0, 40) }, msg: m.msg } })
    emptyCheck(room)
  } catch {
    bounce(fromCode, m)
  }
}
function bounce(code, m) {
  const r = rooms.get(code)
  if (r?.kind === 'server') r.worker.postMessage({ c2cBounce: m.msg })
}
function stopCamp(room) {
  if (room.stopping) return
  room.stopping = true
  clearTimeout(room.unload)
  room.worker.postMessage({ cmd: 'stop' })
  const t = setTimeout(() => room.worker.terminate(), 5000)
  leaving.set(
    room.code,
    new Promise((done) =>
      room.worker.once('exit', () => {
        clearTimeout(t)
        leaving.delete(room.code)
        done()
      }),
    ),
  )
  rooms.delete(room.code)
  log(`camp ${room.code} saved and put away`)
}
function emptyCheck(room) {
  clearTimeout(room.unload)
  if (room.kind === 'server' && !room.guests.size) room.unload = setTimeout(() => !room.guests.size && stopCamp(room), UNLOAD_AFTER)
}

// What the lobby lists: hosted camps that advertise, and always-on camps.
function campList() {
  const out = []
  for (const r of rooms.values()) {
    if (r.kind === 'hosted' && r.host && r.info?.public) out.push({ ...r.info, code: r.code, kind: 'hosted', on: r.guests.size + 1 })
  }
  for (const [code, m] of Object.entries(index)) {
    if (!m.public || m.over) continue
    const live = rooms.get(code)
    out.push({ ...m, code, kind: 'server', on: live ? live.guests.size : 0, live: !!live })
  }
  return out.sort((a, b) => b.on - a.on || (b.updated || 0) - (a.updated || 0)).slice(0, 60)
}

// ---------------------------------------------------------------- http
const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x')
  const json = (code, obj) => {
    res.writeHead(code, { 'content-type': 'application/json', 'cache-control': 'no-store' })
    res.end(JSON.stringify(obj))
  }
  if (url.pathname === '/healthz') return res.writeHead(200, { 'content-type': 'text/plain' }), res.end('ok')
  const ip = req.headers['fly-client-ip'] || req.socket.remoteAddress
  const html = (body) => {
    res.writeHead(200, { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-cache' })
    res.end(body)
  }
  // an invite, and a week's board: what a chat shows, and the way on
  const inv = /^\/j\/([A-Za-z0-9]{5})\/?$/.exec(url.pathname)
  if (inv) {
    const code = inv[1].toUpperCase()
    const m = tooMany('c' + ip) ? null : rooms.get(code)?.info || index[code]
    const people = m ? `Day ${+m.day || 1}, ${+m.pop || 0} survivor${m.pop === 1 ? '' : 's'}.` : ''
    return html(landing(siteOf(req), { title: m ? `Join ${clean(m.name, 40)} in Holdout` : 'Join my camp in Holdout', desc: `${people} Build, scavenge and hold the wall together. Runs in your browser, nothing to install.`.trim(), path: `/j/${code}`, to: `/#join${code}`, button: 'Join the camp' }))
  }
  const wk = /^\/w\/(\d{1,6})\/?$/.exec(url.pathname)
  if (wk) {
    const n = +wk[1]
    let W = null
    let top = null
    try {
      const b = weekly.board(null, n, Date.now())
      if (!b.err) (W = weekOf(n)), (top = b.top?.[0])
    } catch {}
    return html(landing(siteOf(req), { title: W ? `Holdout weekly challenge: ${W.name}` : 'The Holdout weekly challenge', desc: `Seven days in the same camp as everyone else.${top ? ` The score to beat is ${top.score.toLocaleString('en')}.` : ''} Runs in your browser, nothing to install.`, path: `/w/${n}`, to: '/#weekly', button: 'Play the week' }))
  }
  if (url.pathname === '/og.jpg' && fs.existsSync(OG)) {
    res.writeHead(200, { 'content-type': 'image/jpeg', 'cache-control': 'public, max-age=86400' })
    return fs.createReadStream(OG).pipe(res)
  }
  if (url.pathname === '/manifest.webmanifest') {
    res.writeHead(200, { 'content-type': 'application/manifest+json', 'cache-control': 'public, max-age=3600' })
    return res.end(MANIFEST)
  }
  const pic = /^\/icons\/([a-z0-9-]+\.png)$/.exec(url.pathname) || (/^\/apple-touch-icon(-precomposed)?\.png$/.test(url.pathname) ? [0, 'apple-touch-icon.png'] : null)
  if (pic) {
    const file = path.join(PUBLIC, 'icons', pic[1])
    if (!fs.existsSync(file)) return res.writeHead(404), res.end()
    res.writeHead(200, { 'content-type': 'image/png', 'cache-control': 'public, max-age=86400' })
    return fs.createReadStream(file).pipe(res)
  }
  if (url.pathname === '/stats') return html(statsPage(!!pulse.key))
  if (req.method === 'POST' && ['/api/pulse', '/api/feedback', '/api/stats'].includes(url.pathname)) {
    const what = url.pathname.slice(5)
    if (tooMany(what + ip, { pulse: 30, feedback: 5, stats: 10 }[what])) return json(429, { err: 'slow-down' })
    return void readBody(req, 8192).then((m) => {
      if (!m || typeof m !== 'object') return json(400, { err: 'bad' })
      if (what === 'pulse') return json(200, pulse.count(m))
      if (what === 'feedback') return json(200, pulse.note(m))
      if (!pulse.opens(m.key)) return json(200, { err: 'wrong' })
      json(200, pulse.report([7, 30, 0].includes(m.span) ? m.span : 30))
    })
  }
  if (url.pathname === '/api/hello') return json(200, { holdout: true, v: PROTO })
  if (url.pathname === '/api/camps') return json(200, { camps: campList() })
  if (url.pathname === '/api/camp') {
    // what an invite link leads to: only for someone who has the code
    if (tooMany('c' + (req.headers['fly-client-ip'] || req.socket.remoteAddress))) return json(429, { err: 'slow-down' })
    const code = String(url.searchParams.get('code') || '').toUpperCase()
    const r = rooms.get(code)
    const m = r?.info || index[code]
    if (!validCode(code) || !m || (r?.kind === 'hosted' && !r.host)) return json(200, { err: 'no-camp' })
    return json(200, { code, name: m.name, day: m.day, pop: m.pop, players: m.players, on: r ? r.guests.size + (r.kind === 'hosted' ? 1 : 0) : 0, over: !!m.over, kind: r?.kind || 'server' })
  }
  if (url.pathname === '/api/weekly' && req.method === 'POST') {
    const ip = req.headers['fly-client-ip'] || req.socket.remoteAddress
    if (tooMany(ip)) return json(429, { err: 'slow-down' })
    return void readBody(req).then((m) => {
      if (!m || typeof m !== 'object') return json(400, { err: 'bad' })
      try {
        json(200, weekly.call(m))
      } catch (e) {
        log('weekly error', e)
        json(500, { err: 'error' })
      }
    })
  }
  if (url.pathname === '/' || url.pathname === '/index.html') {
    if (isPreview(req)) return html(landing(siteOf(req)))
    if (!page) return res.writeHead(503), res.end('The game has not been built yet: run node server/build.mjs')
    if (req.headers['if-none-match'] === page.etag) return res.writeHead(304, { etag: page.etag }), res.end()
    const ae = String(req.headers['accept-encoding'] || '')
    const enc = /\bbr\b/.test(ae) ? 'br' : /\bgzip\b/.test(ae) ? 'gzip' : null
    res.writeHead(200, {
      'content-type': 'text/html; charset=utf-8',
      'cache-control': 'no-cache',
      etag: page.etag,
      vary: 'accept-encoding',
      ...(enc ? { 'content-encoding': enc } : {}),
    })
    return res.end(enc === 'br' ? page.br : enc === 'gzip' ? page.gz : page.raw)
  }
  res.writeHead(404, { 'content-type': 'text/plain' })
  res.end('Not found')
})

// ---------------------------------------------------------------- websockets
const wss = new WebSocketServer({ server, path: '/ws', maxPayload: 8 * 1024 * 1024 })
const creations = new Map() // ip -> [times]
wss.on('connection', (ws, req) => {
  const c = { id: rid(), ws, room: null, role: null, alive: true, ip: req.headers['fly-client-ip'] || req.socket.remoteAddress, budget: 400, budgetAt: Date.now() }
  clients.set(c.id, c)
  send(c, { op: 'id', id: c.id })
  ws.on('pong', () => (c.alive = true))
  ws.on('message', (data) => {
    // a generous rate limit: a frame flood gets the line cut
    const now = Date.now()
    c.budget = Math.min(400, c.budget + ((now - c.budgetAt) / 1000) * 120)
    c.budgetAt = now
    if (--c.budget < 0) return ws.close(1008, 'too fast')
    let m
    try {
      m = JSON.parse(data)
    } catch {
      return
    }
    handle(c, m).catch((e) => log('handler error', e))
  })
  ws.on('close', () => leave(c))
})
// drop lines that stopped answering
setInterval(() => {
  for (const c of clients.values()) {
    if (!c.alive) {
      c.ws.terminate()
      continue
    }
    c.alive = false
    c.ws.ping()
  }
}, 25000)

// A camp someone sends in: is it one of ours, and of a sane size? (It runs in
// a worker of its own, so the worst a broken one can do is fail to start.)
function checkState(json) {
  if (typeof json !== 'string' || json.length > 5e6) return 'too-big'
  let s
  try {
    s = JSON.parse(json)
  } catch {
    return 'bad'
  }
  const list = (k, max) => Array.isArray(s[k]) && s[k].length <= max && s[k].every((x) => x && typeof x === 'object')
  if (s?.version !== 2 || s.over || s.weekly || typeof s.time !== 'number' || !Number.isFinite(s.time)) return 'bad'
  if (!list('survivors', 200) || !s.survivors.length || !list('stations', 4000) || !list('items', 8000) || (s.links && !list('links', 6000))) return 'bad'
  if (!s.res || Object.values(s.res).some((v) => typeof v !== 'number' || !(Math.abs(v) < 1e8))) return 'bad'
  return null
}

async function handle(c, m) {
  switch (m.op) {
    case 'host': {
      const code = String(m.code || '')
      if (!validCode(code) || c.room) return send(c, { op: 'err', why: 'bad-code' })
      let room = rooms.get(code)
      if (room && (room.kind === 'server' || (room.host && room.token !== m.token))) return send(c, { op: 'err', why: 'code-taken' })
      if (!room) {
        if (index[code]) return send(c, { op: 'err', why: 'code-taken' })
        room = { code, kind: 'hosted', host: null, guests: new Map(), info: null, token: rid(16) }
        rooms.set(code, room)
      }
      clearTimeout(room.gone)
      room.host = c
      c.room = code
      c.role = 'host'
      send(c, { op: 'ok', token: room.token, host: c.id })
      for (const g of room.guests.values()) send(g, { op: 'host', id: c.id })
      return
    }
    case 'join': {
      const code = String(m.code || '').toUpperCase()
      if (!validCode(code) || c.room) return send(c, { op: 'err', why: 'no-camp' })
      let room = rooms.get(code)
      if (!room && index[code]) room = await startCamp(code)
      if (c.ws.readyState !== 1) return room?.kind === 'server' && emptyCheck(room)
      if (!room) return send(c, { op: 'err', why: index[code] ? 'busy' : 'no-camp' })
      if (room.kind === 'hosted' && !room.host) return send(c, { op: 'err', why: 'no-camp' })
      if (room.kind === 'server') {
        try {
          await room.ready
        } catch {
          return send(c, { op: 'err', why: 'no-camp' })
        }
        clearTimeout(room.unload)
      }
      room.guests.set(c.id, c)
      c.room = code
      c.role = 'guest'
      return send(c, { op: 'ok', host: room.kind === 'server' ? 'server' : room.host.id })
    }
    case 'f': {
      const room = rooms.get(c.room)
      if (!room || !m.f) return
      if (c.role === 'host') {
        const out = { op: 'f', from: c.id, f: m.f }
        if (m.to) send(room.guests.get(m.to), out)
        else for (const g of room.guests.values()) send(g, out)
      } else if (room.kind === 'server') room.worker.postMessage({ from: c.id, f: m.f })
      else send(room.host, { op: 'f', from: c.id, f: m.f })
      return
    }
    case 'adv': {
      const room = rooms.get(c.room)
      if (room && c.role === 'host' && m.info && typeof m.info === 'object')
        room.info = { name: clean(m.info.name, 40), day: +m.info.day || 1, pop: +m.info.pop || 0, players: +m.info.players || 1, v: +m.info.v || 0, public: m.info.public === true }
      return
    }
    case 'lobby':
      return send(c, { op: 'lobby', camps: campList() })
    case 'create': {
      // an always-on camp, made by this player, who becomes its admin
      const now = Date.now()
      const times = (creations.get(c.ip) || []).filter((t) => now - t < 3600e3)
      if (times.length >= 12) return send(c, { op: 'err', why: 'slow-down' })
      if (Object.keys(index).length >= MAX_CAMPS) return send(c, { op: 'err', why: 'full' })
      const pid = clean(m.pid, 24)
      if (!pid) return send(c, { op: 'err', why: 'bad' })
      let state = null
      if (m.state != null) {
        const why = checkState(m.state)
        if (why) return send(c, { op: 'err', why })
        state = m.state
      }
      // a camp that already has a code keeps it when nobody else uses it
      const want = String(m.code || '').toUpperCase()
      let code = state && validCode(want) && !rooms.has(want) && !index[want] ? want : null
      while (!code || rooms.has(code) || index[code]) code = newCode()
      const create = {
        state, pid, pname: clean(m.pname, 20) || 'Survivor', name: clean(m.name, 40) || 'The Holdout', public: m.public === true, mode: m.mode === 'once' ? 'once' : 'restock', site: ['lumber', 'farm', 'depot', 'marina'].includes(m.site) ? m.site : 'lumber' }
      const room = openCamp(code, { create })
      if (!room) return send(c, { op: 'err', why: 'busy' })
      try {
        await room.ready
      } catch {
        return send(c, { op: 'err', why: 'busy' })
      }
      times.push(now)
      creations.set(c.ip, times)
      index[code] = { ...room.info, created: now }
      writeIndex()
      emptyCheck(room)
      return send(c, { op: 'created', code })
    }
    case 'ping':
      return send(c, { op: 'pong', t: m.t })
    case 'debug': {
      if (!DEBUG) return
      const room = rooms.get(String(m.code || '').toUpperCase())
      if (!room?.worker) return send(c, { op: 'debug', id: m.id, error: 'not loaded' })
      room.debugWho = c.id
      return room.worker.postMessage({ debug: String(m.js), id: m.id })
    }
  }
}

function leave(c) {
  clients.delete(c.id)
  const room = rooms.get(c.room)
  if (!room) return
  if (c.role === 'guest') {
    room.guests.delete(c.id)
    if (room.kind === 'server') {
      room.worker.postMessage({ left: c.id })
      emptyCheck(room)
    } else send(room.host, { op: 'left', id: c.id })
  } else if (c.role === 'host' && room.host === c) {
    // the host's browser went away: guests wait a little for it to come back
    room.host = null
    for (const g of room.guests.values()) send(g, { op: 'left', id: c.id })
    room.gone = setTimeout(() => {
      if (room.host) return
      rooms.delete(room.code)
      for (const g of room.guests.values()) g.ws.close(1000, 'host gone')
    }, HOST_GRACE)
  }
}

// ---------------------------------------------------------------- lifecycle
server.listen(PORT, () => log(`Holdout server on :${PORT}, data in ${DATA}`))
let stopping = false
function shutdown() {
  if (stopping) return
  stopping = true
  log('shutting down: saving camps')
  pulse.save()
  const live = [...rooms.values()].filter((r) => r.kind === 'server')
  server.close()
  for (const r of live) {
    r.worker.on('message', (m) => m.save && saveCamp(r.code, m.save, m.meta))
    r.worker.postMessage({ cmd: 'stop' })
  }
  // out as soon as the last camp is written
  const gone = Promise.all([...live.map((r) => new Promise((ok) => r.worker.once('exit', ok))), ...leaving.values()])
  gone.then(() => process.exit(0))
  setTimeout(() => process.exit(0), 4500)
}
process.on('SIGTERM', shutdown)
process.on('SIGINT', shutdown)
