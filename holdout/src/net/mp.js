// Multiplayer. One browser hosts the camp: it runs the simulation, keeps the
// save and is the final word on every change. Friends join with the camp's
// code. Each guest gets the whole camp once, then a compact diff a few times
// a second. Whatever a guest does in the interface changes their copy at
// once; a diff of their copy against what the host last said goes to the
// host, which checks it (whose survivors, enough resources?), applies it and
// says so in its next diff. A guest's own runs play out on their machine and
// what they bring home arrives the same way.
import { rivalSend } from '../game/rivals.js'
import { S, setState, NET, getS, day, makeSurvivor, nightPace } from '../game/state.js'
import { RES, GAME_MIN_PER_SEC, BELTS, STATIONS, OCCUPATIONS } from '../game/data.js'
import { beltSpeed, stackOf } from '../game/belts.js'
import { bus, uid } from '../core/util.js'
import { diff, applyFields, clone } from './delta.js'
import { openCarrier, newId } from './transport.js'
import { campKey } from './key.js'
import { view } from '../render/view.js'
import { applyLockerOp, tidyLockers } from './lockers.js'

// bumped whenever two builds could misread each other's diffs
export const PROTO = 4
export const COLORS = ['#e8b54a', '#5fb2ea', '#e3685b', '#7bc66a', '#c58be6', '#ec9347', '#4fd3c1', '#ea70aa']

const ADD = { add: true }
const set = (...k) => new Set(k)
// What the host shares. Belt items and history travel on their own.
// `netHost` is the host's own notes on who is who (keys, what it has
// confirmed): saved with the camp, never sent to anyone.
const HOST_POL = { skip: set('settings', 'saved', 'hist', 'netHost'), kids: { res: { all: { within: 0.4 } }, links: { each: { skip: set('items', 'moved') } } } }
// Keys only the host's simulation changes.
const HOST_ONLY = set('settings', 'saved', 'hist', 'netHost', 'time', 'weather', 'raid', 'nextRaid', 'speed', 'mp', 'over', 'seed', 'version', 'created', 'cityLocs', 'mode', 'site', 'rivals', 'bossNext', 'lastBoss', 'trophies')
const GUEST_POL = { skip: HOST_ONLY, kids: { res: { all: ADD }, stats: { all: ADD }, signal: { kids: { paid: { all: ADD } } }, links: { each: { skip: set('items', 'moved', 'flow', 'jam') } } } }
// Bringing a guest's copy in line with the host's (exact, no sums).
const FIX_POL = { skip: set('settings', 'saved', 'hist', 'netHost', 'time'), kids: { links: { each: { skip: set('items') } } } }
const LOCAL = set('settings', 'time')
// A guest fighting a horde for the camp (the raid captain) owns the raid.
const CAPT_SKIP = new Set([...HOST_ONLY].filter((k) => k !== 'raid'))
const GUEST_POL_CAPT = { ...GUEST_POL, skip: CAPT_SKIP }
const FIX_POL_CAPT = { ...FIX_POL, skip: set('settings', 'saved', 'hist', 'netHost', 'time', 'raid') }
const LOCAL_CAPT = set('settings', 'time', 'raid')

// Host events that guests hear too (their listeners only draw and toast).
const FORWARD = set('goal', 'levelup', 'perkReady', 'infected', 'turned', 'season', 'crafted', 'broken', 'event', 'weather', 'newDay', 'recruit', 'raidWarn', 'raidResolved', 'victory', 'gameover', 'death', 'built', 'produced', 'expanded', 'recruitJoined', 'recruitGone', 'log', 'signalPhase', 'raidStart', 'medal', 'stride', 'dayMade', 'mended', 'lineDone', 'bossSeen', 'bossGone', 'bossDown', 'evStart', 'evHit', 'evPick', 'evEnd', 'evBack')
const GUEST_EV = set('goal', 'levelup', 'perkReady', 'infected', 'turned', 'season', 'crafted', 'broken', 'event', 'weather', 'newDay', 'recruit', 'raidWarn', 'victory', 'gameover', 'death', 'built', 'produced', 'expanded', 'recruitJoined', 'recruitGone', 'log', 'medal', 'stride', 'dayMade', 'mended', 'lineDone', 'bossSeen', 'bossGone', 'bossDown', 'evStart', 'evHit', 'evPick', 'evEnd', 'evBack')

const DELTA_EVERY = 0.25
// A line that drops is given this long to come back before anyone notices.
export const GRACE = 45
// How many people newcomers may bring along to one camp, all told.
const BRING_MAX = 4
const now = () => performance.now() / 1000

// ---------------------------------------------------------------- identity
const ID_KEY = 'holdout.player'
export function me() {
  let p = null
  try {
    p = JSON.parse(localStorage.getItem(ID_KEY) || 'null')
  } catch {}
  if (!p?.pid) p = { pid: 'p' + newId(10), name: '' }
  // ?as=Name plays as someone else in this browser (several tabs, testing)
  const as = new URLSearchParams(location.search).get('as')
  if (as) p = { pid: 'p-' + as.toLowerCase().replace(/[^a-z0-9]/g, ''), name: as }
  return p
}
// The secret half of who you are: it never leaves for other players. The
// server and a camp's host use it to know you from someone who only read
// your player id off the list.
const KEY_KEY = 'holdout.key'
let keyNow = null
export function myKey() {
  const as = new URLSearchParams(location.search).get('as')
  if (as) return 'as-player-' + as.toLowerCase().padEnd(12, '-')
  try {
    keyNow ??= localStorage.getItem(KEY_KEY)
    if (!keyNow) localStorage.setItem(KEY_KEY, (keyNow = newId(32)))
  } catch {}
  return (keyNow ??= newId(32))
}
export function saveMe(p) {
  try {
    localStorage.setItem(ID_KEY, JSON.stringify(p))
  } catch {}
}
// What the title screen asked for, kept across reloads of this tab.
const INTENT_KEY = 'holdout.mpintent'
export function readIntent() {
  try {
    return JSON.parse(sessionStorage.getItem(INTENT_KEY) || 'null')
  } catch {
    return null
  }
}
export function writeIntent(i) {
  try {
    if (i) sessionStorage.setItem(INTENT_KEY, JSON.stringify(i))
    else sessionStorage.removeItem(INTENT_KEY)
  } catch {}
}

// Camps this browser played in lately, newest first (the title screen).
const RECENT = 'holdout.camps'
export function recentCamps() {
  try {
    return (JSON.parse(localStorage.getItem(RECENT) || '[]') || []).filter((c) => /^[A-Z0-9]{5}$/.test(c?.code))
  } catch {
    return []
  }
}
export function noteCamp(c) {
  try {
    localStorage.setItem(RECENT, JSON.stringify([{ ...c, at: Date.now() }, ...recentCamps().filter((x) => x.code !== c.code)].slice(0, 6)))
  } catch {}
}
export function forgetCamp(code) {
  try {
    localStorage.setItem(RECENT, JSON.stringify(recentCamps().filter((x) => x.code !== code)))
  } catch {}
}

// A fresh camp's multiplayer record.
export function initMp(code, p) {
  S.mp = { code, host: p.pid, players: { [p.pid]: { name: p.name || 'Host', color: COLORS[0], since: day() } }, owner: {} }
}

// Survivors and stations travel by id; everything else as plain data.
function packArgs(args) {
  return args.map((a) => {
    if (!a || typeof a !== 'object') return a
    if (a.skills && a.id) return { $s: a.id, first: a.first, name: a.name }
    if (a.type && a.id && 'x' in a && 'z' in a) return { $st: a.id }
    if (a.uid) return { $it: a.uid, type: a.type, q: a.q }
    try {
      const j = JSON.stringify(a)
      return j.length < 1500 ? JSON.parse(j) : null
    } catch {
      return null
    }
  })
}
function unpackArgs(args) {
  return args.map((a) => {
    if (!a || typeof a !== 'object') return a
    if (a.$s) return getS(a.$s) || { id: a.$s, first: a.first, name: a.name, skills: {}, equip: {} }
    if (a.$st) return S.stations.find((x) => x.id === a.$st) || null
    if (a.$it) return S.items.find((x) => x.uid === a.$it) || a
    return a
  })
}

// Bus events a diff should raise, so scenes and panels catch up.
function raiseFor(node, quiet) {
  if (!node || node[0] !== 2) return
  const f = node[1]
  const ev = new Set()
  const st = f.stations
  if (st) {
    if (st[0] !== 3 || st[2].a || st[2].d) ev.add('stations')
    else for (const n of Object.values(st[2].m || {})) if (n[0] !== 2 || ['level', 'building', 'rot', 'x', 'z', 'type'].some((k) => k in n[1])) ev.add('stations')
  }
  const ln = f.links
  if (ln && (ln[0] !== 3 || ln[2].a || ln[2].d || Object.values(ln[2].m || {}).some((n) => n[0] !== 2 || 'tier' in n[1] || 'res' in n[1]))) ev.add('links')
  if (f.survivors || f.items) ev.add('change')
  if (f.fence && (f.fence[0] !== 2 || Object.keys(f.fence[1]).some((k) => k !== 'hp') || !quiet)) ev.add('fence')
  if (f.expansions || f.expanding) ev.add('expansions')
  if (f.vehicles) ev.add('vehicles')
  if (f.outposts) ev.add('outposts')
  if (f.story) ev.add('story')
  for (const e of ev) bus.emit(e)
}

// ================================================================ session
export class Session {
  constructor(game, role, code, who) {
    this.game = game
    this.role = role
    this.code = code
    this.pid = who.pid
    this.name = who.name
    this.c = null
    this.chat = []
    this.cams = {}
    // an always-on camp's host is the server itself, not a player
    this.server = !!who.server
    this.online = new Set(this.server ? [] : [who.pid])
    this.status = 'connecting'
    this.t = { delta: 0, belts: 0, hist: 0, cam: 0, flush: 0, beat: 0, owners: 0, cur: 0 }
    this.lastHist = ''
    NET.role = role
    NET.pid = who.pid
    // host
    this.peers = new Map() // peer -> {pid, seen}
    this.acks = {}
    this.limbo = new Map() // pid -> when their dropped line stops being held
    this.coopRuns = {} // run leader -> survivors they answer for while out
    this.built = new Map() // pid -> what they put down in the last few seconds
    this.theirs = new Set() // stations guests put down
    this.curs = {} // pid -> {x, z, k, r, at}: where friends are pointing
    this.sid = newId(8) // this page: a reload is a new one, a dropped line is not
    this.n = 0
    this.shadow = null
    this.outEv = []
    // guest
    this.H = null
    this.seq = 0
    this.pending = []
    this.hostPeer = null
    this.lastN = 0
    this.heard = now()
  }

  // ---------------------------------------------------------------- start
  async host(carrier = null) {
    this.notes()
    this.shadow = clone(this.view())
    this.hookBus()
    this.c = carrier
    // after a reload the broker can hold the old connection's name for a few
    // seconds: try again before giving up
    for (let tries = 0; !this.c; tries++) {
      try {
        this.c = await openCarrier(this.code, true)
      } catch (e) {
        if (e.message === 'code-taken' && tries < 5) {
          await new Promise((r) => setTimeout(r, 3000))
          continue
        }
        this.status = 'offline'
        this.error = e.message
        throw e
      }
    }
    this.status = 'live'
    this.c.on('msg', (m, from) => this.onHost(m, from))
    this.c.on('left', (peer) => this.loseLine(peer))
    this.c.on('status', (ok, code) => {
      if (code === 'not_permitted' && this.status !== 'offline') {
        this.status = 'offline'
        return this.game.ui?.netProblem('not_permitted')
      }
      if (this.status !== 'offline') this.status = ok ? 'live' : 'reconnecting'
    })
    this.advertise()
    return this
  }
  // Join: resolves with the camp once the host has sent it.
  async join() {
    this.c = await openCarrier(this.code, false)
    this.c.on('msg', (m, from) => this.onGuest(m, from))
    this.c.on('status', (ok, code) => {
      if (this.status === 'gone') return
      if (code === 'no-camp') {
        this.status = 'gone'
        return this.game.netGone?.('The host has not come back.')
      }
      if (!ok) return (this.status = 'reconnecting')
      this.heard = now()
      if (!this.H) return (this.status = 'live')
      // back on a new line: say who we are and pick up where we left off
      if (this.c.hostId) this.hostPeer = this.c.hostId
      this.hello()
    })
    this.c.on('left', (peer) => peer === this.hostPeer && this.hostLost())
    this.c.on('host', (id) => {
      // the host's browser came back on a new line: same camp, new address
      this.hostPeer = id
      this.heard = now()
      this.hello()
    })
    if (typeof window !== 'undefined') window.addEventListener?.('online', (this.onOnline = () => this.status !== 'gone' && this.c.redial?.()))
    return new Promise((resolve, reject) => {
      this.joined = resolve
      const hello = () => this.hello()
      hello()
      const iv = setInterval(() => (this.H ? clearInterval(iv) : hello()), 4000)
      setTimeout(() => {
        if (this.H) return
        clearInterval(iv)
        reject(new Error(this.refused || 'no-camp'))
      }, 16000)
      this.refuse = (why) => {
        clearInterval(iv)
        reject(new Error(why))
      }
    })
  }
  // Who is calling: `sid` tells a dropped line from a fresh start, `key` a
  // player from someone who only read their id (net/key.js).
  hello() {
    this.wantSnap = now()
    // a host that reloaded has a new address: with no line of our own to dial
    // again (a shared room), call out to everyone and it answers
    const to = this.status === 'live' || this.c.redial ? this.hostPeer : null
    this.c.send({ t: 'hello', pid: this.pid, key: (this.key ??= campKey(myKey(), this.code)), sid: this.sid, name: this.name, v: PROTO }, to)
  }
  // The host's notes: who holds which key, the last change confirmed to each
  // page, who is out with whom. They are saved in the same breath as the
  // camp, so after a restart nothing a guest sent is lost or done twice.
  notes() {
    const n = (S.netHost ||= {})
    n.keys ||= {}
    n.sess ||= {}
    n.out ||= {}
    return n
  }
  // The camp as shared: no settings, no save stamp.
  view() {
    const o = {}
    for (const k in S) if (!HOST_POL.skip.has(k)) o[k] = S[k]
    return o
  }
  close() {
    this.status = 'gone'
    try {
      if (this.role === 'host') this.c?.send({ t: 'bye' })
      else this.c?.send({ t: 'bye' }, this.hostPeer)
    } catch {}
    setTimeout(() => this.c?.close(), 150)
    this.unhook?.()
    if (this.onOnline) window.removeEventListener('online', this.onOnline)
  }

  // The page is closing: a last word straight onto the wire.
  leaving() {
    if (this.role === 'client' && this.hostPeer && this.status !== 'gone') {
      try {
        this.c.raw({ to: this.hostPeer, j: '{"t":"bye"}' })
      } catch {}
    }
  }

  // ---------------------------------------------------------------- host
  hookBus() {
    const orig = bus.emit
    const self = this
    bus.emit = function (ev, ...args) {
      orig.call(this, ev, ...args)
      if (FORWARD.has(ev) && self.peers.size) self.outEv.push([ev, packArgs(args)])
    }
    this.unhook = () => (bus.emit = orig)
  }
  advertise() {
    if (!this.c?.advertise) return
    const players = Object.keys(S.mp.players).length
    this.c.advertise({ code: this.code, name: S.mp.name || (S.mp.players[this.pid]?.name || 'A') + "'s camp", day: day(), pop: S.survivors.length, on: this.online.size, players, v: PROTO, kind: this.server ? 'server' : 'hosted', public: S.mp.public === true })
  }
  onHost(m, from) {
    if (!m || typeof m !== 'object') return
    const P = this.peers.get(from)
    if (P) P.seen = now()
    if (m.t === 'hello') return this.welcome(m, from)
    if (!P) return m.t !== 'bye' && this.c.send({ t: 'who' }, from)
    const pid = P.pid
    switch (m.t) {
      case 'patch':
        return this.takePatch(pid, from, m)
      case 'cam':
        this.cams[pid] = { x: +m.x || 0, z: +m.z || 0, w: String(m.w || '').slice(0, 60) }
        this.camsDirty = true
        return
      case 'cur':
        return this.takeCursor(pid, m.c)
      case 'name':
        return this.nameIs(pid, m.name)
      case 'chat':
        return this.say(pid, String(m.text || '').slice(0, 240))
      case 'resync':
        return this.sendSnap(from, pid)
      case 'rcmd': {
        // a horde fought by a captain: their game carries the order out
        const cap = S.raid?.captain
        if (cap && cap !== this.pid) return cap !== pid && this.c.send({ ...m, pid }, this.peerOf(cap))
        return this.game.base?.raidCommand?.(pid, m)
      }
      case 'rz':
        if (S.raid?.captain === pid) this.c.send(m)
        return
      case 'raidDone':
        if (S.raid?.captain !== pid && this.lastCaptain !== pid) return
        this.lastCaptain = null
        S.raid = null
        return this.game.raidOver?.(m.report || {}, !!m.finale)
      case 'captainNo':
        if (S.raid?.captain === pid) this.captainLost()
        return
      case 'admin':
        return this.adminOp(pid, m)
      case 'locker': {
        const why = applyLockerOp(pid, m)
        if (why) this.c.send({ t: 'rej', why }, from)
        this.t.delta = 0
        return
      }
      case 'rival': {
        // a rival camp: our game on the server checks it and sends it on
        const r = rivalSend(pid, m)
        if (r.err) this.c.send({ t: 'rej', why: r.err }, from)
        else this.game.c2c?.(r.c2c)
        this.t.delta = 0
        return
      }
      case 'relay':
        return this.routeRelay(pid, m.to, m.d)
      case 'bye':
        this.peers.delete(from)
        return this.dropPlayer(pid, 'bye')
    }
  }
  // ---- messages between players (co-op runs), always through the host,
  // which also notes who answers for which survivors while a run is out
  relay(to, d) {
    if (this.role === 'host') return this.routeRelay(this.pid, to, d)
    this.c?.send({ t: 'relay', to, d }, this.hostPeer)
  }
  routeRelay(from, to, d) {
    if (!d || typeof d !== 'object') return
    if (d.k === 'runGo') this.coopRuns[from] = new Set(Object.values(d.roster || {}).flat().map(String))
    else if (d.k === 'runClose') delete this.coopRuns[from]
    // the leader's last word on everyone's survivors may still be on its way
    else if (d.k === 'runEnd') {
      const set = this.coopRuns[from]
      setTimeout(() => this.coopRuns[from] === set && delete this.coopRuns[from], 15000)
    }
    // a run's frames are worth dropping when the line backs up: the next one
    // says it all again
    if (d.k === 'rf' && this.c?.backlog > 8) return
    const targets = to === '*' ? [...this.online] : [].concat(to)
    for (const p of targets) {
      if (p === from) continue
      if (p === this.pid) {
        if (!this.server) this.game.coop?.onRelay(from, d)
        continue
      }
      const peer = this.peerOf(p)
      if (peer) this.c.send({ t: 'relayed', from, d }, peer)
    }
  }
  peerOf(pid) {
    for (const [peer, P] of this.peers) if (P.pid === pid) return peer
    return null
  }
  // ---- the camp's admin: the host, or the player who made a server camp
  isAdmin(pid = this.pid) {
    return (this.role === 'host' && pid === this.pid) || (!!S.mp?.admin && S.mp.admin === pid)
  }
  // The admin sets the pace; with no admin in camp, anyone may.
  canPace(pid = this.pid) {
    return this.isAdmin(pid) || (!!S.mp?.server && !this.online.has(S.mp.admin))
  }
  adminOp(pid, m) {
    if (m.op === 'speed' ? !this.canPace(pid) : !this.isAdmin(pid)) return
    if (m.op === 'list') {
      S.mp.public = !!m.v
      this.t.delta = 0
      return this.advertise()
    }
    if (m.op === 'title') {
      const v = String(m.v || '').trim().slice(0, 40)
      if (v) S.mp.name = v
      this.t.delta = 0
      return this.advertise()
    }
    if (m.op === 'assign') return this.assign(String(m.sid), m.pid ? String(m.pid) : null)
    if (m.op === 'kick') return this.kick(String(m.pid))
    if (m.op === 'forget') return this.forget(String(m.pid))
    if (m.op === 'speed' && [0, 1, 2, 4].includes(m.v)) {
      S.speed = m.v
      this.t.delta = 0
    }
  }
  // ---- raid captains: with nobody's browser running the camp, a horde is
  // handed to a player who is in camp to fight live for everyone
  raidTo(R) {
    const inCamp = [...this.online].filter((p) => p !== this.pid && this.peerOf(p) && /^In camp/.test(this.cams[p]?.w || ''))
    const pick = inCamp.find((p) => p === S.mp.admin) || inCamp[0]
    if (!pick) return false
    S.raid = { count: R.count, killed: 0, spawned: 0, t: 0, acc: 0, captain: pick, lvl: R.lvl, mob: R.mob || 1, blood: !!R.blood, finale: !!R.finale, size: R.size, side: 's' }
    this.raidR = R
    this.lastCaptain = pick
    this.c.send({ t: 'captain', R }, this.peerOf(pick))
    this.say(null, `The horde is at the wall. ${S.mp.players[pick]?.name || 'Someone'} has the defence.`)
    this.t.delta = 0
    return true
  }
  captainLost() {
    const R = S.raid
    if (!R) return
    const left = { ...(this.raidR || {}), count: Math.max(1, R.count - (R.killed || 0)), lvl: R.lvl, blood: R.blood, finale: R.finale }
    S.raid = null
    this.lastCaptain = null
    this.game.raidAuto?.(left)
  }
  welcome(m, from) {
    if (m.v !== PROTO) return this.c.send({ t: 'full', why: 'version' }, from)
    const pid = String(m.pid || '').slice(0, 24)
    if (!pid || pid === this.pid) return this.c.send({ t: 'full', why: 'self' }, from)
    if ((this.kicked?.[pid] || 0) > now()) return this.c.send({ t: 'full', why: 'refused' }, from)
    // the first key a player shows is theirs from then on
    const N = this.notes()
    const key = String(m.key || '').slice(0, 64)
    if (N.keys[pid] ? N.keys[pid] !== key : !key) return this.c.send({ t: 'full', why: 'notyou' }, from)
    const sid = String(m.sid || '').slice(0, 16)
    if (this.moved?.has(sid)) return this.c.send({ t: 'moved' }, from)
    N.keys[pid] = key
    // a second tab takes over from the first; a dropped line just resumes
    for (const [peer, P] of this.peers) {
      if (P.pid !== pid || peer === from) continue
      this.peers.delete(peer)
      if (P.sid === sid) continue
      ;(this.moved ||= new Set()).add(P.sid)
      this.c.send({ t: 'moved' }, peer)
    }
    // a hello repeated while the camp is still on its way gets no second copy
    const old = this.peers.get(from)
    if (old && now() - (old.snapAt || 0) < 3) return
    this.peers.set(from, { pid, sid, seen: now() })
    const players = S.mp.players
    const first = !players[pid]
    const used = new Set(Object.values(players).map((p) => p.color))
    if (first) players[pid] = { name: '', color: COLORS.find((c) => !used.has(c)) || COLORS[Object.keys(players).length % COLORS.length], since: day() }
    players[pid].name = String(m.name || 'Survivor').slice(0, 20)
    if (N.sess[pid]?.sid !== sid) N.sess[pid] = { sid, ack: 0, met: N.sess[pid]?.met }
    this.acks[pid] = N.sess[pid].ack
    const here = this.online.has(pid) || (!first && !N.sess[pid].met && pid === S.mp.admin)
    N.sess[pid].met = true
    this.limbo.delete(pid)
    if (this.cams[pid]) this.cams[pid].w = 'In camp'
    this.camsDirty = true
    this.online.add(pid)
    const came = first ? this.bringSomeone(pid) : null
    this.sendSnap(from, pid)
    if (!here) {
      this.say(null, came ? `${players[pid].name} joined the camp and brought ${came.name}, ${OCCUPATIONS[came.occ].name.toLowerCase()}.` : first ? `${players[pid].name} joined the camp.` : `${players[pid].name} is back.`)
      this.game.ui?.toast(`${players[pid].name} joined`, 'good')
    }
    this.advertise()
  }
  // Nobody arrives empty-handed: a new player's first survivor walks in with
  // them, so they have someone of their own to lead from the first minute.
  bringSomeone(pid) {
    const n = S.mp.brought || 0
    if (n >= BRING_MAX || S.over) return null
    S.mp.brought = n + 1
    const s = makeSurvivor()
    s.joined = day()
    S.survivors.push(s)
    S.mp.owner[s.id] = pid
    bus.emit('change')
    bus.emit('recruitJoined', s)
    return s
  }
  nameIs(pid, name) {
    name = String(name || '').trim().slice(0, 20)
    if (!name || !S.mp.players[pid]) return
    S.mp.players[pid].name = name
    this.t.delta = 0
  }
  sendSnap(peer, pid) {
    const P = this.peers.get(peer)
    if (P) {
      if (now() - (P.snapAt || 0) < 2) return
      P.snapAt = now()
    }
    this.tickDelta(true)
    this.c.send({ t: 'snap', n: this.n, s: this.shadow, hist: S.hist || null, belts: this.beltFrame(), you: pid, chat: this.chat.slice(-20), ack: this.acks[pid] || 0, on: [...this.online], cams: this.cams }, peer)
  }
  // A line dropped or went silent. Most come back within seconds, so the
  // player keeps their place (and their squad keeps running) for a while.
  loseLine(peer) {
    const P = this.peers.get(peer)
    if (!P) return
    this.peers.delete(peer)
    if ([...this.peers.values()].some((x) => x.pid === P.pid)) return
    this.limbo.set(P.pid, now() + GRACE)
    this.cams[P.pid] = { ...(this.cams[P.pid] || { x: 56, z: 56 }), w: 'Reconnecting…' }
    this.t.delta = 0
    delete this.curs[P.pid]
    this.camsDirty = true
  }
  // Gone for good (they left, or the wait ran out).
  dropPlayer(pid, why) {
    const P = { pid }
    this.limbo.delete(pid)
    if (!this.online.delete(pid)) return
    delete this.cams[pid]
    delete this.curs[pid]
    this.camsDirty = true
    // when they come back they hear what happened since
    if (S.mp.players[P.pid]) S.mp.players[P.pid].left = Math.round(S.time)
    const name = S.mp.players[P.pid]?.name || 'Someone'
    if (S.raid?.captain === P.pid) this.captainLost()
    // whoever was out on a run with them comes home with nothing
    const run = this.coopRuns[P.pid]
    delete this.coopRuns[P.pid]
    // (unless a friend still out leads the run they are on)
    const away = new Set()
    for (const [p, set] of Object.entries(this.coopRuns)) if (this.online.has(p)) for (const id of set) away.add(id)
    const out = this.notes().out
    const back = S.survivors.filter((s) => s.status === 'mission' && !away.has(s.id) && (out[s.id] ? out[s.id] === P.pid : S.mp.owner[s.id] === P.pid || run?.has(s.id)))
    for (const s of back) s.status = 'ok'
    for (const v of S.vehicles || []) if (v.out === P.pid) v.out = false
    if (back.length) bus.emit('change')
    this.say(null, `${name} ${why === 'bye' ? 'left' : 'lost connection'}.${back.length ? ` Their squad made it back to camp.` : ''}`)
    this.game.ui?.toast(`${name} left`, '')
    this.advertise()
  }
  // A guest's change: check it, apply it, acknowledge it.
  takePatch(pid, peer, m) {
    const seq = +m.seq || 0
    const ack = this.acks[pid] || 0
    if (seq <= ack) return
    // `b` is the oldest change they still wait on: one in between went missing
    if (seq > Math.max(ack + 1, +m.b || 0)) return this.c.send({ t: 'again', ack }, peer)
    const node = m.d
    let why = null
    try {
      why = node?.[0] === 2 ? this.admit(pid, node) : 'bad patch'
      if (!why) {
        applyFields(S, node[1], { keepOrder: true })
        this.afterPatch(pid, node)
        raiseFor(node)
        bus.emit('netPatch', pid, node)
      }
    } catch (e) {
      console.warn('holdout net: patch failed', e)
      why = 'error'
    }
    this.acks[pid] = seq
    this.notes().sess[pid] = { sid: this.peers.get(peer)?.sid || '', ack: seq, met: true }
    if (why) this.c.send({ t: 'rej', seq, why }, peer)
    this.t.delta = Math.min(this.t.delta, 0.05)
  }
  admit(pid, node) {
    const f = node[1]
    const captain = !!S.raid && S.raid.captain === pid
    for (const k of Object.keys(f)) if (HOST_ONLY.has(k) && !(captain && k === 'raid')) delete f[k]
    // a fight may hurt the great one; a friend may answer whoever is at the
    // gate: nothing else about either
    for (const [k, may] of [['boss', ['hp', 'down', 'by']], ['ev', ['cur']]]) {
      if (!f[k]) continue
      if (f[k][0] !== 2 || !S[k]) delete f[k]
      else for (const q of Object.keys(f[k][1])) if (!may.includes(q)) delete f[k][1][q]
    }
    if (f.boss?.[1]?.by?.[1]) f.boss[1].by[1] = String(f.boss[1].by[1]).slice(0, 24)
    const cur = f.ev?.[1]?.cur
    if (cur) {
      if (cur[0] !== 2) delete f.ev
      else for (const q of Object.keys(cur[1])) if (q !== 'pick') delete cur[1][q]
    }
    if (f.res) {
      if (f.res[0] !== 2) delete f.res
      else
        for (const [k, n] of Object.entries(f.res[1])) {
          if (n[0] !== 4 || !(k in RES)) {
            delete f.res[1][k]
            continue
          }
          if (n[1] < 0 && (S.res[k] || 0) + n[1] < -0.5) return `not enough ${RES[k].name.toLowerCase()}`
        }
    }
    // what is in someone's locker only moves through locker ops
    const its = f.items
    if (its) {
      if (its[0] !== 3) return 'bad patch'
      const P = its[2]
      const theirs = (u) => {
        const it = S.items.find((x) => x.uid === u)
        return it?.locker && it.locker !== pid
      }
      if (P.d) P.d = P.d.filter((u) => !theirs(u))
      if (P.m)
        for (const [u, n] of Object.entries(P.m)) {
          if (theirs(u)) delete P.m[u]
          else if (n?.[0] === 2 && n[1]) delete n[1].locker
        }
      for (const [, it] of P.a || []) if (it) delete it.locker
    }
    const sv = f.survivors
    if (sv) {
      if (sv[0] !== 3) return 'bad patch'
      const P = sv[2]
      // the captain of a horde fight answers for every defender
      const run = this.coopRuns[pid]
      const mine = (id) => {
        const o = S.mp.owner[id]
        return captain || run?.has(id) || !o || o === pid || !S.mp.players[o]
      }
      if (P.m) for (const id of Object.keys(P.m)) if (!mine(id)) delete P.m[id]
      if (P.d) P.d = P.d.filter(mine)
      delete P.o
    }
    return null
  }
  afterPatch(pid, node) {
    const P = node[1].survivors?.[2]
    for (const [, s] of P?.a || []) if (s?.id && !S.mp.owner[s.id]) S.mp.owner[s.id] = pid
    // who took whom out on a run: whoever drops out sends exactly those home
    const out = this.notes().out
    for (const [id, n] of Object.entries(P?.m || {})) {
      const st = n[0] === 2 && n[1].status
      if (!st) continue
      if (getS(id)?.status === 'mission') out[id] = pid
      else delete out[id]
    }
    for (const [, st] of node[1].stations?.[2]?.a || []) {
      if (!st?.id) continue
      this.theirs.add(st.id)
      this.noteBuild(pid, st.type)
    }
  }
  // "Ben is building a Forge and 3 Conveyors": one line for a few seconds' work.
  noteBuild(pid, type) {
    if (!STATIONS[type] || !S.mp.players[pid]) return
    const B = this.built.get(pid) || { n: {}, at: 0 }
    B.n[type] = (B.n[type] || 0) + 1
    B.at = now() + 4
    this.built.set(pid, B)
  }
  sayBuilt() {
    for (const [pid, B] of this.built) {
      if (now() < B.at) continue
      this.built.delete(pid)
      const l = Object.entries(B.n).map(([t, n]) => (n > 1 ? `${n} × ${STATIONS[t].name}` : /^[aeiou]/i.test(STATIONS[t].name) ? `an ${STATIONS[t].name}` : `a ${STATIONS[t].name}`))
      const many = l.length > 3 ? `${Object.values(B.n).reduce((a, b) => a + b, 0)} stations` : l.length > 1 ? `${l.slice(0, -1).join(', ')} and ${l[l.length - 1]}` : l[0]
      this.say(null, `${S.mp.players[pid]?.name || 'Someone'} is building ${many}.`)
    }
  }
  // Where a player is pointing, and what they are about to put down there.
  takeCursor(pid, c) {
    this.curs[pid] = Array.isArray(c) && Number.isFinite(+c[0]) && Number.isFinite(+c[1]) ? { x: +c[0], z: +c[1], k: STATIONS[c[2]] ? c[2] : null, r: +c[3] & 3, at: now() } : null
    this.cursDirty = true
  }
  // The diff since the last one went out, to everyone.
  tickDelta(force = false, beat = false) {
    if (!this.peers.size && !force) return
    const node = diff(this.shadow, this.view(), HOST_POL)
    const ev = this.outEv
    const on = [...this.online].sort().join()
    if (!node && !ev.length && !this.camsDirty && on === this.lastOn && !this.acksDirty() && !beat) return
    if (node) applyFields(this.shadow, node[1])
    if (node && !this.server) for (const [, st] of node[1].stations?.[2]?.a || []) if (st?.id && !this.theirs.has(st.id)) this.noteBuild(this.pid, st.type)
    this.n++
    this.outEv = []
    const msg = { t: 'd', n: this.n, ack: { ...this.acks } }
    if (node) msg.d = node
    if (ev.length) msg.ev = ev
    if (this.camsDirty || on !== this.lastOn) {
      msg.cams = this.cams
      msg.on = [...this.online]
      this.camsDirty = false
      this.lastOn = on
    }
    this.sentAcks = JSON.stringify(this.acks)
    this.c?.send(msg)
    this.t.beat = 0
  }
  acksDirty() {
    return JSON.stringify(this.acks) !== this.sentAcks
  }
  // Items on belts: positions only, a few times a minute is plenty.
  beltFrame() {
    const out = {}
    for (const l of S.links || []) if (l.items?.length) out[l.id] = l.items.map((x) => Math.round(x * 20) / 20)
    return out
  }
  say(pid, text) {
    if (!text) return
    const msg = { t: 'chat', id: uid('c'), pid, text, at: Date.now() }
    // a guest's own line comes back from the host with everyone else's
    if (this.role === 'host') {
      this.addChat(msg)
      this.c?.send(msg)
    } else if (pid) this.c?.send({ t: 'chat', text }, this.hostPeer)
    else this.addChat(msg)
  }
  addChat(msg) {
    this.chat.push(msg)
    if (this.chat.length > 60) this.chat.shift()
    this.game.ui?.netChat?.(msg)
  }

  // ---------------------------------------------------------------- guest
  onGuest(m, from) {
    if (!m || typeof m !== 'object') return
    if (m.t === 'snap') {
      if (m.you !== this.pid) return
      this.hostPeer = from
      return this.takeSnap(m)
    }
    if (m.t === 'full') {
      if (!this.H) return this.refuse?.(['version', 'self', 'notyou'].includes(m.why) ? m.why : 'refused')
      this.status = 'gone'
      this.c.close()
      return this.game.netGone?.(m.why === 'version' ? 'version' : 'The host did not let you back in.')
    }
    if (from !== this.hostPeer || this.status === 'gone') return
    this.heard = now()
    if (this.status === 'lost') this.status = 'live'
    switch (m.t) {
      case 'd':
        return this.takeDelta(m)
      case 'again':
        if (!this.wantSnap && now() - (this.againAt || 0) > 0.2) {
          this.againAt = now()
          this.resend(m.ack)
        }
        return
      case 'curs':
        for (const [p, c] of Object.entries(m.c || {})) this.curs[p] = c ? { ...c, at: now() } : null
        return
      case 'moved':
        this.status = 'gone'
        this.c.close()
        return this.game.netGone?.('moved')
      case 'b':
        return this.takeBelts(m.l)
      case 'h':
        S.hist = m.h
        return
      case 'chat':
        return this.addChat(m)
      case 'rej':
        this.forceFull = true
        return this.game.ui?.toast(`The host turned that down: ${m.why}`, 'bad')
      case 'rz':
        return this.captain ? null : this.game.base?.raidMirror?.(m)
      case 'relayed':
        return this.game.coop?.onRelay(m.from, m.d)
      case 'captain':
        return this.game.captainRaid?.(m.R) ? (this.captain = true) : this.c.send({ t: 'captainNo' }, this.hostPeer)
      case 'rcmd':
        return this.captain && this.game.base?.raidCommand?.(m.pid, m)
      case 'who':
        return this.hello()
      case 'bye':
        return this.hostLost(true)
      case 'kick':
        this.status = 'gone'
        this.c.close()
        return this.game.netGone?.('The host took you out of the camp.')
    }
  }
  takeSnap(m) {
    this.H = m.s
    this.lastN = m.n
    this.heard = now()
    this.wantSnap = 0
    this.status = 'live'
    if (m.on) this.online = new Set(m.on)
    if (m.cams) this.cams = m.cams
    this.hostTime = m.s.time
    this.hostAt = now()
    if (this.joined && this.adopt) {
      // our own camp, now on the server: it stays where it is on screen and
      // only takes on what changed on the way
      this.adopt = false
      for (const c of m.chat || []) this.chat.push(c)
      this.reconcile(null)
      raiseFor([2, { survivors: [0] }])
      const r = this.joined
      this.joined = null
      return r(S)
    }
    if (this.joined) {
      // first contact: this is the camp
      const st = clone(m.s)
      st.settings = this.localSettings()
      st.hist = m.hist || { res: {} }
      setState(st)
      this.shadow = clone(m.s)
      this.takeBelts(m.belts)
      for (const c of m.chat || []) this.chat.push(c)
      this.status = 'live'
      const r = this.joined
      this.joined = null
      return r(st)
    }
    if (m.hist) S.hist = m.hist
    // what the host already has is settled; the rest goes out again, once
    this.pending = this.pending.filter((p) => p.seq > (m.ack || 0))
    this.resend()
    this.reconcile(null)
    if (Math.abs(S.time - m.s.time) > 5) S.time = m.s.time
    raiseFor([2, { stations: [0], links: [0], survivors: [0], fence: [0], expansions: [0], vehicles: [0] }])
  }
  // A guest's own settings: from their last multiplayer game, or from their
  // single-player camp.
  localSettings() {
    const def = { sound: true, quality: 'high', tilt: true, edgePan: true }
    try {
      const mp = JSON.parse(localStorage.getItem('holdout.mpsettings') || 'null')
      if (mp) return { ...def, ...mp }
      const solo = JSON.parse(localStorage.getItem('holdout.save.v2') || 'null')?.settings
      return { ...def, ...(solo || {}) }
    } catch {
      return def
    }
  }
  takeDelta(m) {
    if (!this.H || m.n <= this.lastN) return
    if (m.n !== this.lastN + 1) return this.askResync()
    this.lastN = m.n
    if (m.d) applyFields(this.H, m.d[1])
    const acked = m.ack?.[this.pid] || 0
    const before = this.pending.length
    this.pending = this.pending.filter((p) => p.seq > acked)
    // anything just confirmed (or turned down) means a full look: the host's
    // word replaces ours
    if (m.d || this.pending.length !== before) this.reconcile(m.d, this.pending.length !== before || this.forceFull)
    this.forceFull = false
    if (m.cams) this.cams = m.cams
    if (m.on) this.online = new Set(m.on)
    if (m.d?.[1].time) {
      this.hostTime = this.H.time
      this.hostAt = now()
    }
    if (m.d) raiseFor(m.d, true)
    for (const [ev, args] of m.ev || []) this.hostEvent(ev, args)
  }
  askResync() {
    if (now() - (this.resyncAt || 0) < 3) return
    this.resyncAt = now()
    this.c.send({ t: 'resync' }, this.hostPeer)
  }
  // Bring this copy up to the host's, keeping changes still on their way.
  reconcile(node, full = false) {
    this.flush()
    const local = this.captain ? LOCAL_CAPT : LOCAL
    if (node && !full && !this.pending.length) {
      applyFields(S, node[1], { skip: local })
      applyFields(this.shadow, node[1])
      return
    }
    const target = clone(this.H)
    for (const p of this.pending) applyFields(target, p.d[1], { keepOrder: true })
    const fix = diff(S, target, this.captain ? FIX_POL_CAPT : FIX_POL, '', true)
    if (fix) applyFields(S, fix[1], { skip: local })
    this.shadow = target
  }
  // Anything this player changed since the last look goes to the host.
  flush() {
    if (!this.shadow || !this.hostPeer) return
    const node = diff(this.shadow, S, this.captain ? GUEST_POL_CAPT : GUEST_POL)
    if (!node) return
    applyFields(this.shadow, node[1])
    const seq = ++this.seq
    if (!this.pending.length) this.sentAt = now()
    this.pending.push({ seq, d: node })
    // while the line is coming back changes wait their turn: the host's
    // answer to our hello sends them off, oldest first
    if (!this.wantSnap && this.status === 'live') this.c.send({ t: 'patch', seq, b: this.pending[0].seq, d: node }, this.hostPeer)
  }
  resend(ack = 0) {
    this.pending = this.pending.filter((p) => p.seq > ack)
    this.sentAt = now()
    for (const p of this.pending) this.c.send({ t: 'patch', seq: p.seq, b: this.pending[0].seq, d: p.d }, this.hostPeer)
  }
  takeBelts(l) {
    if (!l) return
    for (const ln of S.links || []) ln.items = l[ln.id] ? l[ln.id].slice() : []
  }
  hostEvent(ev, args) {
    const a = unpackArgs(args || [])
    if (ev === 'raidStart') return this.game.base?.mirrorRaid?.(true, a[0])
    if (ev === 'raidResolved') {
      if (this.captainReported) return (this.captainReported = false)
      return bus.emit('raidResolved', a[0])
    }
    if (ev === 'signalPhase') return this.game.ui?.toast(a[0] >= 5 ? 'The Signal reaches the coast. Hold one more night.' : `The Signal: phase ${a[0]} complete`, a[0] >= 5 ? 'bad' : 'good')
    if (!GUEST_EV.has(ev) || a.some((x) => x === null && ev !== 'log')) return
    bus.emit(ev, ...a)
  }
  hostLost(bye = false) {
    if (this.status === 'gone') return
    this.status = bye ? 'gone' : 'reconnecting'
    if (bye) this.game.netGone?.('The host closed the camp.')
  }
  // Guests run a light clock between diffs; belts glide along on their own.
  guestTick(simDt) {
    // follow the host's clock: never more than a few seconds ahead of the
    // last time it spoke, and catch up quickly when far behind
    const rate = GAME_MIN_PER_SEC * nightPace()
    if (this.hostTime == null) S.time += simDt * rate
    else {
      const want = this.hostTime + Math.min(now() - this.hostAt, 3) * (S.raid ? 1 : S.speed ?? 1) * rate
      S.time = Math.min(S.time + simDt * rate, want + 1)
      if (want - S.time > 90) S.time = want
      else if (want > S.time) S.time += (want - S.time) * Math.min(1, simDt * 1.5)
    }
    // belts between the host's snapshots: goods ride on, go in at the far
    // end, and keep coming on at the rate the host last saw
    for (const l of S.links || []) {
      if (!BELTS[l.tier] || l.off) continue
      const it = (l.items ||= [])
      const gap = BELTS[l.tier].gap
      let lim = l.len
      for (let i = 0; i < it.length; i++) {
        it[i] = Math.min(it[i] + beltSpeed(l.tier) * simDt, lim)
        lim = it[i] - gap
      }
      if (it.length && it[0] >= l.len - 1e-3 && (l.jam || 0) < 1) it.shift()
      l._spawn = Math.min(2, (l._spawn || 0) + (simDt * (l.flow || 0)) / stackOf(l.res))
      if (l._spawn >= 1 && (!it.length || it[it.length - 1] >= gap)) {
        it.push(0)
        l._spawn -= 1
      }
    }
  }

  // ---------------------------------------------------------------- every frame
  update(dt) {
    if (!this.c) return
    const t = this.t
    for (const k in t) t[k] -= dt
    // a page that was frozen (a slow load, a long hitch) heard nothing in the
    // meantime: that silence is not the other side's, so it does not count
    const at = now()
    const frozen = this.lastTick ? at - this.lastTick : 0
    this.lastTick = at
    if (frozen > 3) {
      if (this.heard) this.heard += frozen
      for (const P of this.peers.values()) P.seen += frozen
    }
    if (t.cur <= 0) {
      t.cur = this.c.kind === 'room' ? 1 : 0.15
      this.shareCursor()
    }
    if (this.role === 'host') {
      for (const [pid, until] of this.limbo) if (at > until) this.dropPlayer(pid, 'timeout')
      if (this.built.size) this.sayBuilt()
      if (t.delta <= 0) {
        t.delta = DELTA_EVERY
        this.tickDelta()
      }
      // a diff now and then even when nothing moved: guests know we're here
      if (t.beat <= -2.5 && this.peers.size) this.tickDelta(false, true)
      if (t.belts <= 0 && this.peers.size) {
        t.belts = 1.2
        this.c.send({ t: 'b', l: this.beltFrame() })
      }
      if (t.hist <= 0 && this.peers.size) {
        t.hist = 30
        const j = JSON.stringify(S.hist || null)
        if (j !== this.lastHist) {
          this.lastHist = j
          this.c.send({ t: 'h', h: S.hist })
        }
      }
      if (t.owners <= 0) {
        t.owners = 20
        this.tidyOwners()
        tidyLockers()
        // a silent line is dropped; through the server a closed socket says
        // so itself, so only a long silence counts there
        const quiet = this.c?.kind === 'ws' || this.c?.kind === 'server' ? 90 : 40
        for (const [peer, P] of this.peers) if (now() - P.seen > quiet) this.loseLine(peer)
        this.advertise()
      }
      if (t.cam <= 0 && !this.server) {
        t.cam = 1
        const c = this.myCam()
        if (JSON.stringify(c) !== JSON.stringify(this.cams[this.pid])) {
          this.cams[this.pid] = c
          this.camsDirty = true
        }
      }
      return
    }
    // guest
    if (!this.hostPeer || this.status === 'gone') return
    if (t.flush <= 0) {
      t.flush = 0.25
      this.flush()
    }
    if (t.cam <= 0) {
      t.cam = 1
      const c = this.myCam()
      const j = JSON.stringify(c)
      if (j !== this.lastCam || t.beat <= -4) {
        this.lastCam = j
        t.beat = 0
        this.c.send({ t: 'cam', ...c }, this.hostPeer)
      }
    }
    // a change nobody has confirmed for a while goes out again
    if (this.pending.length && this.status === 'live' && !this.wantSnap && at - (this.sentAt || 0) > 3) this.resend()
    const quiet = now() - this.heard
    // the host speaks at least every three seconds
    if (quiet > 9 && this.status === 'live') this.status = 'lost'
    if (quiet > 9 && this.c.up !== false && at - (this.dialAt || 0) > 12) {
      this.dialAt = at
      if (this.c.redial) this.c.redial()
      else this.hello()
    }
    if (this.wantSnap && this.c.up !== false && at - this.wantSnap > 4) this.hello()
    if (quiet > 900) {
      this.status = 'gone'
      this.c.close()
      this.game.netGone?.('The connection has been down for a quarter of an hour.')
    }
  }
  // Every few hundred milliseconds, and only when it moved: where this
  // player points, and (from the host) where everyone else does.
  shareCursor() {
    const g = this.game
    const alone = this.role === 'host' ? !this.peers.size : this.online.size < (this.server ? 1 : 2)
    if (!this.server && !alone && this.hostOk()) {
      const c = g.base?.pointer?.() || null
      const j = JSON.stringify(c)
      if (j !== this.lastCur) {
        this.lastCur = j
        if (this.role === 'host') this.takeCursor(this.pid, c)
        else this.c.send({ t: 'cur', c }, this.hostPeer)
      }
    }
    if (this.role === 'host' && this.cursDirty) {
      this.cursDirty = false
      if (this.peers.size < (this.server ? 2 : 1)) return
      const out = {}
      for (const [p, c] of Object.entries(this.curs)) if (this.curSent?.[p] !== c) out[p] = c && { x: c.x, z: c.z, k: c.k, r: c.r }
      this.curSent = { ...this.curs }
      this.c.send({ t: 'curs', c: out })
    }
  }
  hostOk() {
    return this.role === 'host' || (this.hostPeer && this.status === 'live')
  }
  // Where this player is looking, and what they are doing.
  myCam() {
    const g = this.game
    const at = g.scene === g.base ? view.rig.target : g.baseCam || { x: 56, z: 56 }
    const w = g.mission ? `On a run: ${g.mission.loc?.name || 'the city'}` : g.scene === g.map ? 'Looking at the map' : 'In camp'
    return { x: Math.round(at.x * 10) / 10, z: Math.round(at.z * 10) / 10, w }
  }
  tidyOwners() {
    const ids = new Set(S.survivors.map((s) => s.id))
    for (const id of Object.keys(S.mp.owner)) if (!ids.has(id)) delete S.mp.owner[id]
  }
  // ---------------------------------------------------------------- shared actions
  // the captain's fight is over: what happened goes to the host
  captainDone(report, finale) {
    if (!this.captain) return
    this.flush()
    this.captain = false
    this.captainReported = true
    this.c.send({ t: 'raidDone', report: { count: report.count, killed: report.killed, injured: report.injured, dead: report.dead, lost: report.lost, won: report.won, boss: report.boss }, finale }, this.hostPeer)
  }
  // A locker op: the host carries it out, for itself or for a guest.
  // rival camps (game/rivals.js): only an always-on camp's game sends them
  rival(m) {
    if (this.role === 'host') {
      const r = rivalSend(this.pid, m)
      if (!r.err) this.game.c2c?.(r.c2c)
      this.t.delta = 0
      return r.err || null
    }
    this.c.send({ t: 'rival', ...m }, this.hostPeer)
    return null
  }
  locker(m) {
    if (this.role === 'host') {
      const why = applyLockerOp(this.pid, m)
      this.t.delta = 0
      return why
    }
    this.c.send({ t: 'locker', ...m }, this.hostPeer)
    return null
  }
  assign(sid, pid) {
    if (this.role !== 'host') return this.isAdmin() && this.c.send({ t: 'admin', op: 'assign', sid, pid }, this.hostPeer)
    if (pid) S.mp.owner[sid] = pid
    else delete S.mp.owner[sid]
    this.t.delta = 0
  }
  kick(pid) {
    if (this.role !== 'host') return this.isAdmin() && this.c.send({ t: 'admin', op: 'kick', pid }, this.hostPeer)
    // kept out for a minute, so a reconnecting tab does not slip straight back
    ;(this.kicked ||= {})[pid] = now() + 60
    for (const [peer, P] of this.peers) if (P.pid === pid) {
      this.c.send({ t: 'kick' }, peer)
      this.peers.delete(peer)
    }
    this.dropPlayer(pid, 'bye')
  }
  forget(pid) {
    if (this.role !== 'host') return this.isAdmin() && this.c.send({ t: 'admin', op: 'forget', pid }, this.hostPeer)
    if (pid === this.pid || this.online.has(pid)) return
    for (const [sid, o] of Object.entries(S.mp.owner)) if (o === pid) delete S.mp.owner[sid]
    delete S.mp.players[pid]
    this.t.delta = 0
  }
  rename(name) {
    this.name = name
    if (this.role === 'host') this.nameIs(this.pid, name)
    else this.c?.send({ t: 'name', name }, this.hostPeer)
  }
  setSpeed(v) {
    if (this.role === 'host') S.speed = v
    else if (this.canPace()) this.c.send({ t: 'admin', op: 'speed', v }, this.hostPeer)
  }
  // the camp's name, and whether strangers can see it in the list
  admin(op, v) {
    if (this.role === 'host') this.adminOp(this.pid, { op, v })
    else this.c.send({ t: 'admin', op, v }, this.hostPeer)
  }
  raidOrder(sid, x, z) {
    this.c?.send({ t: 'rcmd', sid, x, z }, this.hostPeer)
  }
  stats() {
    return { sent: this.c?.sent || 0, recv: this.c?.recv || 0, backlog: this.c?.backlog || 0, pending: this.pending.length, n: this.role === 'host' ? this.n : this.lastN }
  }
}
