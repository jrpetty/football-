// Pictures to show people: the camp as it stands with its name and numbers,
// and the score card at the end of a weekly run. Drawn on a canvas here in
// the browser; nothing leaves it unless the player sends it somewhere.
import { S, day, hour } from '../game/state.js'
import { view } from '../render/view.js'
import { weekly, tierOf, RUN_DAYS } from '../game/weekly.js'
import { sfx } from '../core/audio.js'
import { h } from '../core/util.js'
import { byHand } from '../core/touch.js'
import { icon } from './icons.js'
import { plural } from './common.js'
import { reached } from '../net/pulse.js'
import { onServer } from '../net/transport.js'
import { savesHost } from './files.js'

const AMBER = '#eaa53c'
const PAPER = '#f1ebdd'
const num = (n) => Math.floor(n || 0).toLocaleString('en')
const COND = "'Saira Condensed', 'Arial Narrow', sans-serif"
const STENCIL = "'Saira Stencil One', 'Saira Condensed', 'Arial Narrow', sans-serif"

// What is on screen right now, drawn fresh and cut to w by h.
export function snap(game, w, hh) {
  const sc = game.scene
  if (sc.render) sc.render(0)
  else game.pipe.render(sc.scene, view.camera, 0)
  // read in the same breath: the browser clears the drawing after the frame
  const src = document.getElementById('c')
  const c = h('canvas', { width: w, height: hh })
  const k = Math.max(w / src.width, hh / src.height)
  const g = c.getContext('2d')
  g.imageSmoothingQuality = 'high'
  // a night that looks right full screen is too dark in a small picture
  if ('filter' in g && (hour() >= 19.5 || hour() < 5.5)) g.filter = 'brightness(1.3) contrast(1.04)'
  g.drawImage(src, (w - src.width * k) / 2, (hh - src.height * k) / 2, src.width * k, src.height * k)
  return c
}
const fonts = () => Promise.race([Promise.all([`700 40px ${COND}`, `600 40px ${COND}`, `400 40px ${STENCIL}`].map((f) => document.fonts?.load(f).catch(() => 0))), new Promise((r) => setTimeout(r, 1500))])
// Text that shrinks until it fits its width.
function text(g, t, x, y, { size, max = Infinity, weight = 700, face = COND, color = PAPER, align = 'left', gap = 0 }) {
  g.textAlign = align
  g.textBaseline = 'alphabetic'
  let s = size
  do {
    g.font = `${weight} ${s}px ${face}`
    if ('letterSpacing' in g) g.letterSpacing = `${(gap * s).toFixed(2)}px`
    if (g.measureText(t).width <= max) break
    s -= 2
  } while (s > 12)
  g.fillStyle = color
  g.fillText(t, x, y)
  return g.measureText(t).width
}
function shade(g, x0, y0, x1, y1, stops, w, hh) {
  const l = g.createLinearGradient(x0, y0, x1, y1)
  for (const [at, a] of stops) l.addColorStop(at, `rgba(12, 14, 11, ${a})`)
  g.fillStyle = l
  g.fillRect(0, 0, w, hh)
}
// Where to play, for the corner of a card; nothing where there is no address.
const address = () => (/^https:$/.test(location.protocol) && !window.claude?.use ? location.host : '')

// ---------------------------------------------------------------- the camp
export const campTitle = () => S.mp?.name || S.campName || 'Our camp'
function campNumbers() {
  const st = S.stats || {}
  const held = Math.max(0, (st.raids || 0) - (st.raidsLost || 0))
  return [
    st.kills ? [num(st.kills), 'infected put down'] : null,
    held ? [num(held), held === 1 ? 'horde held off' : 'hordes held off'] : null,
    S.stations.length ? [num(S.stations.length), 'stations'] : null,
    S.links?.length > 1 ? [num(S.links.length), 'belts'] : null,
  ].filter(Boolean).slice(0, 4)
}
export function campCard(shot, { title, line, numbers }) {
  const w = shot.width
  const hh = shot.height
  const c = h('canvas', { width: w, height: hh })
  const g = c.getContext('2d')
  g.drawImage(shot, 0, 0)
  const pad = 56
  shade(g, 0, 0, 0, 170, [[0, 0.55], [1, 0]], w, hh)
  text(g, 'HOLDOUT', pad, 88, { size: 50, weight: 400, face: STENCIL, color: AMBER })
  const at = address()
  if (at) text(g, at, w - pad, 82, { size: 28, weight: 600, align: 'right', color: 'rgba(241, 235, 221, 0.85)' })
  if (!numbers) return c
  shade(g, 0, hh - 380, 0, hh, [[0, 0], [0.55, 0.62], [1, 0.9]], w, hh)
  // the numbers from the right edge in, then the name in what is left
  let x = w - pad
  for (const [n, what] of campNumbers().reverse()) {
    g.font = `600 26px ${COND}`
    const lw = g.measureText(what).width
    g.font = `700 64px ${COND}`
    const cw = Math.max(lw, g.measureText(n).width)
    text(g, n, x - cw, hh - 92, { size: 64 })
    text(g, what, x - cw, hh - 56, { size: 26, weight: 600, color: 'rgba(241, 235, 221, 0.75)' })
    x -= cw + 44
  }
  text(g, title, pad, hh - 100, { size: 92, max: x - pad - 10 })
  text(g, line, pad, hh - 56, { size: 34, weight: 600, max: x - pad - 10, color: AMBER })
  return c
}

// ---------------------------------------------------------------- the week
export function weekCard(shot, { week, score, rows, place, held }) {
  const w = 1200
  const hh = 630
  const W = weekly(week)
  const t = tierOf(score)
  const c = h('canvas', { width: w, height: hh })
  const g = c.getContext('2d')
  if (shot) g.drawImage(shot, 0, 0, w, hh)
  g.fillStyle = `rgba(14, 16, 13, ${shot ? 0.62 : 1})`
  g.fillRect(0, 0, w, hh)
  shade(g, 0, 0, w, 0, [[0, 0.72], [1, 0.35]], w, hh)
  const pad = 60
  text(g, 'HOLDOUT', pad, 88, { size: 42, weight: 400, face: STENCIL, color: AMBER })
  const at = address()
  if (at) text(g, at, w - pad, 84, { size: 26, weight: 600, align: 'right', color: 'rgba(241, 235, 221, 0.85)' })
  text(g, `Weekly challenge: ${W.name}`, pad, 190, { size: 40, weight: 600, max: 620 })
  text(g, num(score), pad - 4, 356, { size: 184, color: t?.color || PAPER, max: 640 })
  text(g, [t ? `${t.name} medal` : null, place].filter(Boolean).join(' · ') || 'points', pad, 436, { size: 40, weight: 700, max: 620 })
  text(g, held ? `Held all ${RUN_DAYS} days` : `Fell on day ${Math.min(RUN_DAYS, day())}`, pad, 484, { size: 32, weight: 600, color: 'rgba(241, 235, 221, 0.75)' })
  text(g, 'Same camp, same week, for everyone. Beat it?', pad, hh - 56, { size: 32, weight: 600, color: AMBER, max: 640 })
  const x0 = 760
  let y = 196
  for (const r of rows) {
    text(g, r.name + (r.x2 ? ' ×2' : ''), x0, y, { size: 30, weight: 600, max: 230, color: 'rgba(241, 235, 221, 0.8)' })
    text(g, num(r.pts).replace('-', '−'), w - pad, y, { size: 32, align: 'right', color: r.pts < 0 ? '#ee8c74' : PAPER })
    y += 48
  }
  return c
}

// ---------------------------------------------------------------- sending it
const toFile = (c, name) => new Promise((r) => c.toBlob((b) => r(new File([b], name, { type: 'image/jpeg' })), 'image/jpeg', 0.9))
async function saveFile(ui, file) {
  const dl = await savesHost()
  if (dl) {
    try {
      await dl.save({ filename: file.name, data: file })
      return 'Saved.'
    } catch (e) {
      return e?.code === 'declined' ? '' : 'This view cannot save files. ' + byHand('Right-click', 'Hold') + ' the picture to copy it.'
    }
  }
  const a = h('a', { href: URL.createObjectURL(file), download: file.name })
  document.body.append(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(a.href), 5000)
  return 'Saved to your downloads.'
}
// The window a picture is sent from. `draw` makes the canvas; `text` and
// `link` go with it.
function pictureModal(ui, { title, name, draw, text: words, link, controls = null }) {
  const img = h('img.sh-pic', { alt: title })
  const said = h('span.inv-ok', { role: 'status' })
  let canvas
  let url
  const redraw = () => {
    canvas = draw()
    canvas.toBlob((b) => {
      if (url) URL.revokeObjectURL(url)
      img.src = url = URL.createObjectURL(b)
    }, 'image/jpeg', 0.9)
  }
  const say = (t, good = true) => {
    said.textContent = t
    if (t) sfx(good ? 'complete' : 'error')
  }
  const copy = async () => {
    try {
      // the promise goes in unresolved: Safari wants the call inside the click
      await navigator.clipboard.write([new ClipboardItem({ 'image/png': new Promise((r) => canvas.toBlob(r, 'image/png')) })])
      say('Picture copied. Paste it anywhere.')
      reached('photo')
    } catch {
      say('This browser won’t copy pictures. Save it, or ' + byHand('right-click', 'hold') + ' it.', false)
    }
  }
  const copyText = async () => {
    try {
      await navigator.clipboard.writeText([words(), link].filter(Boolean).join(' '))
      say(link ? 'Message and link copied.' : 'Message copied.')
    } catch {
      say('This browser won’t copy text here.', false)
    }
  }
  const save = async () => {
    say(await saveFile(ui, await toFile(canvas, name)))
    reached('photo')
  }
  const send = async () => {
    try {
      const files = [await toFile(canvas, name)]
      await navigator.share({ files, text: words(), ...(link ? { url: link } : {}) })
      reached('photo')
    } catch {}
  }
  let phone = false
  try {
    phone = !!navigator.canShare?.({ files: [new File([''], 'a.jpg', { type: 'image/jpeg' })] })
  } catch {}
  redraw()
  const body = h(
    'div.sharepic',
    h('h2', title),
    img,
    controls?.(redraw),
    h('div.sh-acts', phone ? h('button.btn.go', { onclick: send }, 'Share…') : null, h('button.btn' + (phone ? '' : '.go'), { onclick: copy }, h('i', { html: icon('copy') }), 'Copy picture'), h('button.btn', { onclick: save }, 'Save picture'), h('button.btn', { onclick: copyText }, link ? 'Copy message and link' : 'Copy message'), h('button.btn.ghost', { onclick: () => close() }, 'Close')),
    said,
  )
  const close = ui.modal(body, { onClose: () => url && URL.revokeObjectURL(url) })
  return close
}

// The camp, from wherever the camera stands.
export async function photoModal(ui, { line } = {}) {
  await fonts()
  const shot = snap(ui.game, 1600, 900)
  const opt = { numbers: true }
  await onServer()
  const nameIn = h('input.inp', { value: campTitle(), maxLength: 28, spellcheck: false, 'aria-label': 'Name on the picture' })
  let title = campTitle()
  const sub = () => line || `Day ${day()} · ${plural(S.survivors.length, 'survivor')}`
  const link = /^https:$/.test(location.protocol) && !window.claude?.use ? location.origin : null
  return pictureModal(ui, {
    title: 'A picture of your camp',
    name: `holdout-day-${day()}.jpg`,
    draw: () => campCard(shot, { title: title || 'Our camp', line: sub(), numbers: opt.numbers }),
    text: () => `${title || 'Our camp'}, day ${day()} in Holdout: ${plural(S.survivors.length, 'survivor')}, ${S.stats.kills ? `${num(S.stats.kills)} infected put down` : 'the wall is up'}.`,
    link,
    controls: (redraw) => {
      nameIn.addEventListener('keydown', (e) => e.stopPropagation())
      nameIn.addEventListener('input', () => {
        title = nameIn.value.trim()
        if (!S.mp && title) S.campName = title
        redraw()
      })
      return h('div.sh-opts', h('label.lb-field', h('span', 'Name on the picture'), nameIn), h('label.lb-check', h('input', { type: 'checkbox', checked: true, onchange: (e) => ((opt.numbers = e.target.checked), redraw()) }), h('span', 'Name and numbers')))
    },
  })
}
export async function weekShare(ui, { week, score, rows, held, you, count }) {
  await fonts()
  const served = await onServer()
  const shot = snap(ui.game, 1200, 630)
  const place = you ? `place ${you.rank} of ${count}` : null
  return pictureModal(ui, {
    title: 'Your score card',
    name: `holdout-week-${week}.jpg`,
    draw: () => weekCard(shot, { week, score, rows, held, place: you && you.score === score ? place : null }),
    text: () => `I scored ${num(score)} in this week’s Holdout challenge, ${weekly(week).name}. Can you beat it?`,
    link: served ? `${location.origin}/w/${week}` : null,
  })
}
