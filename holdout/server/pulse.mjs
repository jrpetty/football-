// How the game is doing, for whoever runs it: anonymous counts of how far
// players get, script errors, and the notes they send in.
//
// A count is a name and a number per day, nothing else: no player, no
// address, no id is stored with it. Each step is sent once per browser (the
// browser remembers what it already sent), so the numbers are players.
//
// Everything is kept under DATA_DIR/pulse and shown at /stats to whoever has
// the password in STATS_KEY. Without that setting the page stays shut.
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'

// the way in, in order
export const STEPS = [
  ['start', 'Started a camp'],
  ['built', 'Built something'],
  ['run', 'Came back from a run'],
  ['belt', 'Laid a belt'],
  ['horde', 'Faced a horde'],
  ['held', 'Held off a horde'],
  ['day2', 'Reached day 2'],
  ['day3', 'Reached day 3'],
  ['day5', 'Reached day 5'],
  ['day7', 'Reached day 7'],
  ['day14', 'Reached day 14'],
  ['day30', 'Reached day 30'],
]
const OTHER = [
  ['invite', 'Opened a camp to friends'],
  ['join', "Joined a friend's camp"],
  ['weekly', 'Started a weekly challenge'],
  ['weekend', 'Finished a weekly challenge'],
  ['camp2', 'Started another camp with a legacy'],
  ['photo', 'Made a picture to share'],
  ['fell', 'Lost a camp'],
  ['victory', 'Reached an ending'],
]
const MINUTES = [['m0', 'Under 2 min'], ['m2', '2–10 min'], ['m10', '10–30 min'], ['m30', '30–60 min'], ['m60', '1–2 hours'], ['m120', 'Over 2 hours']]
const FPS = [['f0', 'Under 25'], ['f25', '25–45'], ['f45', '45 and up']]
const BOOT = [['b0', 'Under 5 s'], ['b5', '5–15 s'], ['b15', '15–30 s'], ['b30', 'Over 30 s']]
const NAMES = new Set(['visit', ...[STEPS, OTHER, MINUTES, FPS, BOOT].flat().map((x) => x[0])])
const KEEP_DAYS = 400
const MAX_NOTES = 500
const MAX_ERRORS = 100

const today = () => new Date().toISOString().slice(0, 10)
const tidy = (t, n) => String(t ?? '').replace(/[\u0000-\u0009\u000b-\u001f]/g, ' ').trim().slice(0, n)

export class Pulse {
  constructor(dir, log = () => {}) {
    this.dir = dir
    this.log = log
    this.key = process.env.STATS_KEY || ''
    if (this.key && this.key.length < 8) {
      log('STATS_KEY is shorter than 8 characters: /stats stays shut')
      this.key = ''
    }
    fs.mkdirSync(dir, { recursive: true })
    this.d = this.read('counts.json', { days: {}, errors: {} })
    this.notes = this.read('notes.json', [])
    this.dirty = new Set()
    this.timer = setInterval(() => this.save(), 15e3)
    this.timer.unref()
  }
  read(name, or) {
    try {
      return JSON.parse(fs.readFileSync(path.join(this.dir, name), 'utf8')) || or
    } catch {
      return or
    }
  }
  save() {
    for (const name of this.dirty) {
      try {
        const f = path.join(this.dir, name)
        fs.writeFileSync(f + '.tmp', JSON.stringify(name === 'notes.json' ? this.notes : this.d))
        fs.renameSync(f + '.tmp', f)
        this.dirty.delete(name)
      } catch (e) {
        this.log('pulse not saved', e.message)
      }
    }
  }
  // { n: ['visit', 'day2'], e: ['message'] }
  count(m) {
    const day = today()
    const list = Array.isArray(m?.n) ? [...new Set(m.n)].filter((x) => NAMES.has(x)).slice(0, 30) : []
    if (list.length) {
      const D = (this.d.days[day] ||= {})
      for (const k of list) D[k] = (D[k] || 0) + 1
      const all = Object.keys(this.d.days).sort()
      for (const k of all.slice(0, Math.max(0, all.length - KEEP_DAYS))) delete this.d.days[k]
    }
    const errs = Array.isArray(m?.e) ? m.e.slice(0, 5) : []
    for (const t of errs) {
      const k = tidy(t, 240)
      if (!k) continue
      const E = this.d.errors
      if (!Object.hasOwn(E, k) && Object.keys(E).length >= MAX_ERRORS) {
        const old = Object.entries(E).sort((a, b) => a[1].last.localeCompare(b[1].last))[0][0]
        delete E[old]
      }
      const x = Object.hasOwn(E, k) ? E[k] : (E[k] = { n: 0, first: day })
      x.n++
      x.last = day
    }
    if (list.length || errs.length) this.dirty.add('counts.json')
    return { ok: true }
  }
  note(m) {
    const text = tidy(m?.text, 1500)
    const mood = [1, 2, 3].includes(m?.mood) ? m.mood : 0
    if (!text && !mood) return { err: 'empty' }
    this.notes.push({ at: Date.now(), mood, text, day: Math.max(0, Math.min(9999, Math.round(+m.day) || 0)), about: tidy(m.about, 120) })
    if (this.notes.length > MAX_NOTES) this.notes = this.notes.slice(-MAX_NOTES)
    this.dirty.add('notes.json')
    return { ok: true }
  }
  opens(key) {
    if (!this.key) return false
    const h = (t) => crypto.createHash('sha256').update(String(t ?? '')).digest()
    return crypto.timingSafeEqual(h(key), h(this.key))
  }
  // Everything /stats draws, for the last `span` days (0: all).
  report(span = 30) {
    const days = Object.keys(this.d.days).sort()
    const from = span ? new Date(Date.now() - (span - 1) * 864e5).toISOString().slice(0, 10) : days[0] || today()
    const sum = {}
    for (const d of days) if (d >= from) for (const [k, n] of Object.entries(this.d.days[d])) sum[k] = (sum[k] || 0) + n
    const table = (l) => l.map(([k, name]) => [name, sum[k] || 0])
    const daily = []
    for (let t = Date.now() - ((span || 30) - 1) * 864e5; t < Date.now() + 1000; t += 864e5) {
      const d = new Date(t).toISOString().slice(0, 10)
      daily.push([d, this.d.days[d]?.visit || 0, this.d.days[d]?.start || 0])
    }
    return {
      span,
      visits: sum.visit || 0,
      steps: table(STEPS),
      other: table(OTHER),
      minutes: table(MINUTES),
      fps: table(FPS),
      boot: table(BOOT),
      daily,
      notes: this.notes.slice(-100).reverse(),
      errors: Object.entries(this.d.errors).map(([t, x]) => ({ t, ...x })).sort((a, b) => b.last.localeCompare(a.last) || b.n - a.n).slice(0, 40),
    }
  }
}

export const statsPage = (open) => `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>Holdout stats</title>
<style>
:root { color-scheme: dark; --bg: #121411; --card: #1b1e19; --line: #31352c; --fg: #ece6d8; --dim: #a39d8e; --amber: #eaa53c; }
* { box-sizing: border-box; }
body { margin: 0; background: var(--bg); color: var(--fg); font: 15px/1.5 system-ui, sans-serif; }
main { max-width: 1040px; margin: 0 auto; padding: 32px 20px 64px; display: grid; gap: 28px; }
header { display: flex; flex-wrap: wrap; gap: 12px 24px; align-items: end; justify-content: space-between; }
h1 { font-size: 26px; margin: 0; } h2 { font-size: 16px; margin: 0 0 10px; } h2 + p { margin: -4px 0 12px !important; } p { margin: 0; color: var(--dim); max-width: 62ch; }
.two { display: grid; grid-template-columns: repeat(auto-fit, minmax(300px, 1fr)); gap: 28px; }
.row { display: grid; grid-template-columns: minmax(130px, 190px) 1fr 92px; gap: 12px; align-items: center; padding: 3px 0; }
.row b { text-align: right; font-variant-numeric: tabular-nums; font-weight: 600; } .row small { color: var(--dim); font-weight: 400; }
.track { height: 14px; background: #23271f; border-radius: 3px; overflow: hidden; } .track i { display: block; height: 100%; background: var(--amber); border-radius: 3px; }
.days { display: flex; align-items: end; gap: 3px; height: 110px; border-bottom: 1px solid var(--line); } .days div { flex: 1; min-width: 2px; background: #55604a; border-radius: 2px 2px 0 0; position: relative; } .days i { position: absolute; inset: auto 0 0; background: var(--amber); border-radius: 2px 2px 0 0; }
.ends { display: flex; justify-content: space-between; color: var(--dim); font-size: 13px; padding-top: 4px; }
.note { border-top: 1px solid var(--line); padding: 10px 0; white-space: pre-wrap; overflow-wrap: anywhere; } .note small { display: block; color: var(--dim); }
code { font: 13px/1.5 ui-monospace, Menlo, Consolas, monospace; overflow-wrap: anywhere; }
form { display: flex; gap: 8px; flex-wrap: wrap; } input, button { font: inherit; color: inherit; background: var(--card); border: 1px solid var(--line); border-radius: 7px; padding: 9px 12px; }
button { cursor: pointer; } button.on, form button { background: var(--amber); border-color: var(--amber); color: #1c1408; font-weight: 600; }
:focus-visible { outline: 2px solid var(--amber); outline-offset: 2px; } .err { color: #ee8c74; } [hidden] { display: none !important; }
</style>
</head>
<body>
<main id="in">
<h1>Holdout stats</h1>
${
  open
    ? '<form><input type="password" name="key" aria-label="Password" placeholder="Password" autocomplete="current-password" required><button>Open</button></form><p class="err" role="alert"></p>'
    : '<p>This page is shut until it has a password. In the GitHub repository, open Settings, Secrets and variables, Actions, and add a secret named STATS_KEY with a password of your own (8 characters or more). Then run the deploy again. Counts and feedback are being kept in the meantime.</p>'
}
</main>
<main id="out" hidden></main>
<script>
const el = (tag, cls, ...kids) => { const e = document.createElement(tag); if (cls) e.className = cls; e.append(...kids.filter((k) => k != null)); return e }
const nf = (n) => n.toLocaleString('en')
const plural = (n, w) => nf(n) + ' ' + w + (n === 1 ? '' : 's')
const bars = (rows, base) => { const top = base || Math.max(1, ...rows.map((r) => r[1])); return rows.map(([name, n]) => { const i = el('i'); i.style.width = Math.min(100, (n / top) * 100) + '%'; const b = el('b', '', nf(n)); if (base) b.append(el('small', '', '  ' + Math.round((n / base) * 100) + '%')); return el('div', 'row', el('span', '', name), el('div', 'track', i), b) }) }
const sect = (title, about, ...kids) => el('section', '', el('h2', '', title), about ? el('p', '', about) : null, ...kids)
let key = ''
async function load(span) {
  const r = await fetch('/api/stats', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ key, span }) }).then((x) => x.json()).catch(() => ({ err: 'offline' }))
  if (r.err) return r.err
  draw(r)
}
function draw(R) {
  const out = document.getElementById('out')
  const pick = el('div', 'pick'); pick.style.cssText = 'display:flex;gap:6px'
  for (const [n, t] of [[7, '7 days'], [30, '30 days'], [0, 'All']]) { const b = el('button', n === R.span ? 'on' : '', t); b.onclick = () => load(n); pick.append(b) }
  const start = R.steps[0][1]
  const max = Math.max(1, ...R.daily.map((d) => d[1]), ...R.daily.map((d) => d[2]))
  const days = el('div', 'days', ...R.daily.map(([d, v, s]) => { const x = el('div'); x.style.height = (v / max) * 100 + '%'; x.title = d + ': ' + plural(v, 'visitor') + ', ' + s + ' new'; const i = el('i'); i.style.height = v ? Math.min(100, (s / v) * 100) + '%' : 0; x.append(i); return x }))
  const moods = ['', 'Not for me', 'It is all right', 'Love it']
  out.replaceChildren(
    el('header', '', el('div', '', el('h1', '', 'Holdout stats'), el('p', '', plural(R.visits, 'visit') + ' (one per browser per day), ' + plural(start, 'new player'))), pick),
    sect('How far new players get', start ? 'Each bar is the share of new players who got that far. The biggest drop is where to look.' : 'Nobody new has started a camp in this time.', ...bars(R.steps, start || 1).slice(0, start ? 99 : 0)),
    sect('Visitors by day', 'Amber is the part who started their first camp.', days, el('div', 'ends', el('span', '', R.daily[0][0]), el('span', '', 'busiest day: ' + max), el('span', '', R.daily.at(-1)[0]))),
    el('div', 'two', sect('How long they play', '', ...bars(R.minutes)), sect('What else they do', '', ...bars(R.other))),
    el('div', 'two', sect('Frames a second', '', ...bars(R.fps)), sect('Loading time', '', ...bars(R.boot))),
    sect('Feedback', R.notes.length ? '' : 'Nothing yet.', ...R.notes.map((n) => el('div', 'note', el('small', '', [new Date(n.at).toLocaleString(), moods[n.mood], n.day ? 'day ' + n.day : '', n.about].filter(Boolean).join(' · ')), n.text))),
    sect('Errors', R.errors.length ? '' : 'None reported.', ...R.errors.map((e) => el('div', 'note', el('small', '', plural(e.n, 'time') + ', last ' + e.last), el('code', '', e.t)))),
  )
  document.getElementById('in').hidden = true
  out.hidden = false
}
const form = document.querySelector('form')
if (form) form.onsubmit = async (e) => {
  e.preventDefault()
  key = form.key.value
  const err = await load(30)
  document.querySelector('.err').textContent = err ? { wrong: 'That is not the password.', 'slow-down': 'Too many tries. Wait a minute.' }[err] || 'The server did not answer. Try again.' : ''
}
</script>
</body>
</html>
`
