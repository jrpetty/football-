// Anonymous play counts, so whoever runs the game can see where players
// stop. What is sent: the name of a step reached ("day2", "belt"), once per
// browser, and the text of a script error. No id, no name, nothing about the
// camp. Only on the Holdout website, never when the browser asks not to be
// tracked, and Settings turns it off. The server's side is server/pulse.mjs.
import { S, day, NET } from '../game/state.js'
import { onServer } from './transport.js'

const KEY = 'holdout.pulse'
let mem = null
const book = () => {
  if (mem) return mem
  try {
    mem = JSON.parse(localStorage.getItem(KEY) || '{}') || {}
  } catch {
    mem = {}
  }
  return mem
}
const keep = () => {
  try {
    localStorage.setItem(KEY, JSON.stringify(mem))
  } catch {}
}
export const asksNot = () => navigator.globalPrivacyControl === true || navigator.doNotTrack === '1'
export const pulseOn = () => !book().off && !asksNot()
export function setPulse(on) {
  book().off = !on
  if (!on) out = { n: [], e: [] }
  keep()
}

let live = false // on the website, and not a test driver
let out = { n: [], e: [] }
let errors = 0
function flush(last = false) {
  if (!live || !pulseOn() || !(out.n.length || out.e.length)) return
  const body = JSON.stringify(out)
  out = { n: [], e: [] }
  if (last && navigator.sendBeacon?.('/api/pulse', body)) return
  fetch('/api/pulse', { method: 'POST', body, keepalive: true }).catch(() => {})
}
// A step reached: counted the first time in this browser.
export function reached(name) {
  const b = book()
  if (!pulseOn() || b[name]) return
  b[name] = 1
  keep()
  out.n.push(name)
}
const each = (name) => pulseOn() && out.n.push(name)
function oops(msg, at) {
  if (!msg || errors >= 5 || !pulseOn()) return
  errors++
  // the text and the spot in the script, without any address
  out.e.push(`${msg} ${at || ''}`.replace(/\b(?:https?|blob|file):\S*?(?=:\d+:\d+|[\s)]|$)/g, 'game').slice(0, 240))
}

// How far a new player's own camp has come. Someone who played before this
// was counted has no "start", so they are left out rather than half counted.
function look() {
  if (!S || S.weekly || !book().start) return
  if (NET.role === 'client' && S.mp?.admin !== NET.pid) return
  const st = S.stats || {}
  if (st.built > 0) reached('built')
  if (st.runs > 0) reached('run')
  if (S.links?.length) reached('belt')
  if (st.raids > 0) reached('horde')
  if (st.raids > (st.raidsLost || 0)) reached('held')
  for (const d of [2, 3, 5, 7, 14, 30]) if (day() >= d) reached('day' + d)
}
// A camp opens on screen.
export function campOpened() {
  if (S && !S.weekly && NET.role !== 'client' && day() === 1 && Date.now() - (S.created || 0) < 15 * 60e3) reached('start')
}

// The title (or the camp) is up: how long that took.
export function booted() {
  const s = performance.now() / 1000
  each(s < 5 ? 'b0' : s < 15 ? 'b5' : s < 30 ? 'b15' : 'b30')
}

export function initPulse(fps) {
  window.addEventListener('error', (e) => oops(e.message, e.filename ? `${e.lineno}:${e.colno}` : ''))
  window.addEventListener('unhandledrejection', (e) => oops('Unhandled: ' + (e.reason?.message || e.reason), String(e.reason?.stack || '').split('\n')[1]?.trim()))
  onServer().then((yes) => {
    if (!yes || (navigator.webdriver && !window.__pulseTest)) return
    live = true
    const today = new Date().toISOString().slice(0, 10)
    if (pulseOn() && book().seen !== today) {
      book().seen = today
      keep()
      out.n.push('visit')
    }
    flush()
  })
  const from = performance.now()
  let closed = false
  setInterval(() => {
    look()
    flush()
  }, 10e3)
  window.addEventListener('pagehide', () => {
    look()
    if (!closed) {
      closed = true
      const m = (performance.now() - from) / 60e3
      each(m < 2 ? 'm0' : m < 10 ? 'm2' : m < 30 ? 'm10' : m < 60 ? 'm30' : m < 120 ? 'm60' : 'm120')
      const f = fps()
      if (f) each(f < 25 ? 'f0' : f < 45 ? 'f25' : 'f45')
    }
    flush(true)
  })
}

// A note to whoever runs the game.
export async function sendNote(m) {
  try {
    const r = await fetch('/api/feedback', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(m) })
    return await r.json()
  } catch {
    return { err: 'offline' }
  }
}
