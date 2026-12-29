// The moments worth stopping for: a medal for making enough of something, a
// camp tier reached, a horde beaten. A banner sweeps in, holds, and goes by
// itself; several wait their turn.
import { RES, TIERS } from '../game/data.js'
import { S } from '../game/state.js'
import { MEDALS, MASTERY_STEP, medalAt } from '../game/output.js'
import { sfx } from '../core/audio.js'
import { h, fmt } from '../core/util.js'
import { icon } from './icons.js'
import { resIcon } from './common.js'

let queue = []
let up = null
export function banner(ui, o) {
  queue.push({ ui, ...o })
  if (queue.length > 4) queue.splice(1, queue.length - 4)
  if (!up) next()
}
function next() {
  const o = queue.shift()
  if (!o || !o.ui.root.isConnected) return (up = null)
  const pips = o.pips ? h('div.md-pips', Array.from({ length: o.pips[1] }, (_, i) => h('i' + (i < o.pips[0] ? '.on' : '') + (i === o.pips[0] - 1 ? '.new' : '')))) : null
  const rays = o.big ? h('div.md-rays') : null
  const el = h('div.medalb' + (o.big ? '.big' : ''), { style: { '--c': o.color || '#f0b64a' }, onclick: () => close() }, rays, h('div.md-disc', h('i', { html: o.icon })), h('div.md-t', h('small', o.over), h('b', o.title), h('span', o.text)), pips)
  up = el
  o.ui.root.append(el)
  sfx(o.sound || 'medal')
  let done = false
  const close = () => {
    if (done) return
    done = true
    el.classList.add('out')
    setTimeout(() => {
      el.remove()
      next()
    }, 380)
  }
  setTimeout(close, o.big ? 5200 : 3800)
}
export function medalBanner(ui, { k, n, cash }) {
  if (!RES[k]) return
  banner(ui, { over: `${fmt(medalAt(k, n - 1))} made`, title: `${RES[k].name}: ${MEDALS[n - 1].name}`, text: `Made ${Math.round(n * MASTERY_STEP * 100)}% faster for good · $${cash}`, color: RES[k].color, icon: resIcon(k), pips: [n, MEDALS.length] })
}
// A step of the first day done, and what comes next.
export function stepBanner(ui, n, of, title, nextUp) {
  banner(ui, { over: `Step ${n} of ${of} done`, title, text: nextUp ? `Next: ${nextUp}` : 'The camp is yours now. Good luck.', color: '#8fd06a', icon: icon('check'), pips: [n, of], sound: 'levelup' })
}
export function hordeBanner(ui, r) {
  const guns = (r.guns || []).reduce((a, g) => a + g.kills, 0)
  const text = [`${r.killed} of the dead put down${r.waves ? ` in ${r.waves} waves` : ''}`, guns ? `${guns} by the machines` : null, r.dead.length ? `${r.dead.length} lost` : r.injured.length ? `${r.injured.length} hurt` : 'nobody hurt'].filter(Boolean).join(' · ')
  banner(ui, { big: true, over: `Horde ${S.stats.raids} beaten`, title: 'The wall held', text, color: '#8fd06a', icon: icon('shield') })
}
export function tierBanner(ui, t) {
  if (TIERS[t]) banner(ui, { big: true, over: `Camp tier ${t}`, title: TIERS[t].name, text: TIERS[t].blurb || '', icon: icon('star'), pips: [t, TIERS.length - 1] })
}
