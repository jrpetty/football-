// The great one's health across the top of the screen: its name, a bar that
// drains and then catches up, a gold bar while it is open, and one short
// line about what it is about to do. Fed by the body itself (world/boss.js),
// so it is the same in the camp, on a run and on a friend's screen.
import { h, clamp } from '../core/util.js'
import { icon } from './icons.js'

let el = null
let who = null
let ghost = 1
let shown = 1
let critT = 0
let goneT = 0
let idleT = null
const P = {}

function build(z) {
  el?.remove()
  const B = z.boss
  P.hp = h('i.bb-hp')
  P.gh = h('i.bb-gh')
  P.call = h('span.bb-call')
  P.pct = h('em')
  P.bar = h('div.bb-bar', P.gh, P.hp, h('i.bb-mark'))
  el = h('div.bossbar', { role: 'status', 'aria-label': `${B.name} health` }, h('div.bb-top', h('span.bb-ic', { html: icon(B.icon) || '' }), h('b', B.name), z.rank > 1 ? h('span.bb-rank', { title: 'It comes back stronger' }, 'Rank ' + z.rank) : null, P.pct), P.bar, P.call)
  el.style.setProperty('--c', B.color)
  document.body.append(el)
  document.body.classList.add('bossup')
  ghost = shown = clamp(z.hp / z.maxHp, 0, 1)
  who = z
  goneT = 0
}
const text = (n, s) => n.textContent !== s && (n.textContent = s)

export const bossBar = {
  get for() {
    return who
  },
  show(z, dt) {
    if (z.def && !z.met && !z.puppet) return
    if (who !== z || !el?.isConnected) build(z)
    const f = clamp(z.hp / z.maxHp, 0, 1)
    shown = f
    ghost = f > ghost ? f : ghost - Math.max(0, ghost - f) * Math.min(1, dt * 2.2)
    P.hp.style.transform = `scaleX(${f})`
    P.gh.style.transform = `scaleX(${ghost})`
    text(P.pct, `${Math.max(1, Math.ceil(f * 100))}%`)
    critT -= dt
    const a = z.act
    const open = z.open
    const cl = el.classList
    cl.toggle('open', open)
    cl.toggle('crit', critT > 0)
    cl.toggle('rage', z.rage)
    cl.toggle('warn', a?.ph === 'tell' && !open)
    const say = a?.ph === 'weak' ? 'Open: hits do double' : a?.ph === 'tell' ? (open ? `${a.m.name}: open, hits do double` : `${a.m.name}: ${a.m.call.toLowerCase()}`) : a?.ph === 'roar' ? z.boss.line : z.wet ? 'The rain is hurting it' : ''
    text(P.call, say)
    // nothing heard from it for a while (a floor away, a paused run): tidy up
    clearTimeout(idleT)
    idleT = setTimeout(() => this.hide(z), 6000)
  },
  crit() {
    critT = 0.12
  },
  fell(z) {
    if (who !== z || !el) return
    P.hp.style.transform = 'scaleX(0)'
    P.gh.style.transform = 'scaleX(0)'
    text(P.pct, '')
    text(P.call, `${z.boss.name} is dead`)
    el.className = 'bossbar down'
    const e = el
    who = null
    el = null
    clearTimeout(idleT)
    setTimeout(() => e.classList.add('out'), 2600)
    setTimeout(() => {
      e.remove()
      if (!el) document.body.classList.remove('bossup')
    }, 3300)
  },
  hide(z) {
    if (z && who !== z) return
    clearTimeout(idleT)
    el?.remove()
    el = null
    who = null
    document.body.classList.remove('bossup')
  },
}
