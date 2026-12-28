// The weekly leaderboard, from the player's side. It lives on the game
// server; without one (the single file, the artifact) scores stay in this
// browser and everything else about the challenge is the same.
import { onServer } from './transport.js'
import { me, saveMe, myKey } from './mp.js'
import { weeklyBook, noteWeekly } from '../game/weeklyrun.js'

const PENDING = 'holdout.weekly.pending'
async function call(msg) {
  if (!(await onServer())) return { err: 'none' }
  const stop = new AbortController()
  const t = setTimeout(() => stop.abort(), 9000)
  try {
    const r = await fetch('/api/weekly', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ ...msg, key: myKey() }), cache: 'no-store', signal: stop.signal })
    return await r.json()
  } catch {
    return { err: 'offline' }
  } finally {
    clearTimeout(t)
  }
}
export const board = (week) => call({ op: 'board', week })
// A ticket for a run that starts now; null means it can't be ranked.
export const ticketFor = async (week) => (await call({ op: 'start', week })).ticket || null

const readPending = () => {
  try {
    return JSON.parse(localStorage.getItem(PENDING) || '[]') || []
  } catch {
    return []
  }
}
const keepPending = (l) => {
  try {
    localStorage.setItem(PENDING, JSON.stringify(l.slice(-5)))
  } catch {}
}
// Hand in a finished run. If the line is down it is kept and sent later.
export async function handIn(run) {
  if (!run.ticket) return { err: (await onServer()) ? 'noticket' : 'none' }
  const r = await call({ op: 'score', ...run, name: me().name })
  if (r.err === 'offline' || r.err === 'slow-down') keepPending([...readPending().filter((p) => p.ticket !== run.ticket), run])
  else if (r.you) noteWeekly(r.week, { rank: r.you.rank, of: r.count })
  return r
}
export async function sendPending() {
  const l = readPending()
  if (!l.length || !(await onServer())) return
  keepPending([])
  for (const run of l) await handIn(run)
}
export function setName(name) {
  name = String(name || '').trim().slice(0, 20)
  if (name) saveMe({ ...me(), name })
  return name
}
export const myBest = (week) => weeklyBook()[week]?.best || 0
