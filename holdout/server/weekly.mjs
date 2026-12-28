// The weekly challenge's leaderboard. One file a week under DATA_DIR/weekly.
// A player is known by the hash of a secret kept in their browser: the board
// shows names and scores, never anything that could be used to post as them.
//
// The game runs in the player's browser, so a score can't be proven. What the
// server does check: the points are worked out here from the counts, a count
// can't pass its limit, the run needs a ticket the server signed when it
// began, enough real time has gone by since then, and a ticket counts once.
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import { weekNo, weekEnd, scoreOf, tierOf, minSeconds, GRACE_MS, SCORES } from '../src/game/weekly.js'

export { weekly } from '../src/game/weekly.js'
const MAX = 20000 // players a week
const clean = (t, n) => String(t ?? '').replace(/[\u0000-\u001f\u007f\u200b-\u200f\u202a-\u202e\u2060-\u206f\ufeff<>]/g, '').trim().slice(0, n)

export class Weekly {
  constructor(dir, log = () => {}) {
    this.dir = dir
    this.log = log
    this.weeks = new Map()
    fs.mkdirSync(dir, { recursive: true })
    const f = path.join(dir, 'secret')
    if (!fs.existsSync(f)) fs.writeFileSync(f, crypto.randomBytes(32).toString('hex'), { mode: 0o600 })
    this.secret = fs.readFileSync(f, 'utf8')
  }
  file(week) {
    return path.join(this.dir, `week-${week}.json`)
  }
  // {id: {name, score, n, at, tries, run}}, and the order they stand in
  load(week) {
    let W = this.weeks.get(week)
    if (W) return W
    let players = {}
    try {
      players = JSON.parse(fs.readFileSync(this.file(week), 'utf8'))
    } catch {}
    W = { players, order: null }
    this.weeks.set(week, W)
    // the last few weeks are all anyone asks for
    if (this.weeks.size > 4) this.weeks.delete([...this.weeks.keys()].sort((a, b) => a - b)[0])
    return W
  }
  save(week) {
    const f = this.file(week)
    fs.writeFileSync(f + '.tmp', JSON.stringify(this.load(week).players))
    fs.renameSync(f + '.tmp', f)
  }
  order(week) {
    const W = this.load(week)
    // the same score: whoever got there first
    return (W.order ??= Object.entries(W.players).sort((a, b) => b[1].score - a[1].score || a[1].at - b[1].at).map(([id]) => id))
  }
  idOf(key) {
    return typeof key === 'string' && key.length >= 16 && key.length <= 80 ? crypto.createHash('sha256').update('holdout:' + key).digest('hex').slice(0, 16) : null
  }
  sign(text) {
    return crypto.createHmac('sha256', this.secret).update(text).digest('hex').slice(0, 32)
  }
  call(m, now = Date.now()) {
    const id = this.idOf(m.key)
    if (!id) return { err: 'bad' }
    if (m.op === 'start') return this.start(id, m, now)
    if (m.op === 'score') return this.score(id, m, now)
    if (m.op === 'board') return this.board(id, Math.floor(+m.week) || weekNo(now), now)
    return { err: 'bad' }
  }
  // A run begins: a signed note of who, which week and when.
  start(id, m, now) {
    const week = weekNo(now)
    if (+m.week !== week) return { err: 'week', week }
    const text = `${week}.${Math.floor(now / 1000)}.${crypto.randomBytes(5).toString('hex')}`
    return { ticket: `${text}.${this.sign(id + text)}`, week }
  }
  score(id, m, now) {
    const [w, at, nonce, sig, ...more] = String(m.ticket || '').split('.')
    const text = `${w}.${at}.${nonce}`
    const want = this.sign(id + text)
    if (more.length || !sig || sig.length !== want.length || !crypto.timingSafeEqual(Buffer.from(sig), Buffer.from(want))) return { err: 'ticket' }
    const week = +w
    if (now > weekEnd(week) + GRACE_MS) return { err: 'closed' }
    const n = {}
    for (const L of SCORES) n[L.id] = Math.max(0, Math.min(L.max, Math.floor(+m.n?.[L.id] || 0)))
    if (now / 1000 - +at < minSeconds(n.days)) return { err: 'fast' }
    const name = clean(m.name, 20) || 'Survivor'
    const { total } = scoreOf(week, n)
    const W = this.load(week)
    const was = W.players[id]
    if (was?.runs?.includes(nonce)) return { ...this.board(id, week, now), again: true }
    if (!was && Object.keys(W.players).length >= MAX) return { err: 'full' }
    const runs = [...(was?.runs || []), nonce].slice(-40)
    const best = !was || total > was.score
    W.players[id] = best ? { name, score: total, n, at: now, tries: (was?.tries || 0) + 1, runs } : { ...was, name, tries: was.tries + 1, runs }
    W.order = null
    this.save(week)
    return { ...this.board(id, week, now), score: total, best }
  }
  // The top of the board, the player's own place and who is around them, and
  // who won the week before.
  board(id, week, now) {
    const row = (pid, i, w = week) => {
      const p = this.load(w).players[pid]
      return { rank: i + 1, name: p.name, score: p.score, medal: tierOf(p.score)?.id || null, days: p.n.days, tries: p.tries, ...(pid === id ? { you: true } : {}) }
    }
    if (week > weekNo(now) || week < weekNo(now) - 60) return { err: 'week' }
    const o = this.order(week)
    const me = o.indexOf(id)
    const last = this.order(week - 1)
    return {
      week,
      now,
      count: o.length,
      top: o.slice(0, 25).map((p, i) => row(p, i)),
      you: me >= 0 ? row(id, me) : null,
      near: me >= 25 ? o.slice(me - 2, me + 3).map((p, i) => row(p, me - 2 + i)) : [],
      last: last.slice(0, 3).map((p, i) => row(p, i, week - 1)),
    }
  }
}
