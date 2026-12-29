// The horde bar at the bottom of the screen: how many are left and in which
// wave, the four powers with what each costs, and the button that calls the
// next wave early. (Who is on the wall comes below it, in ui.js.)
import { S } from '../game/state.js'
import { POWERS, RES } from '../game/data.js'
import { h, clamp } from '../core/util.js'
import { byHand } from '../core/touch.js'
import { icon } from './icons.js'

const costOf = (P) => Object.entries(P.cost)[0]

// Built once per horde, then only what changes is written.
export function hordeRow(base) {
  const btn = (k) => {
    const P = POWERS[k]
    const c = costOf(P)
    const el = h(
      'button.pw.pw-' + k,
      {
        onclick: (e) => {
          e.currentTarget.blur()
          base.pressPower(k)
        },
        'data-tip': `<b>${P.name}</b> <kbd>${P.key.toUpperCase()}</kbd><br>${P.desc}<br><em>${c ? `Uses ${c[1]} ${(RES[c[0]].short || RES[c[0]].name).toLowerCase()}. ` : 'Free. '}Ready again after ${P.cd} seconds.</em>`,
      },
      h('i.sweep'),
      h('i.gl', { html: icon(k) }),
      h('b', P.name),
      c ? h('span.have') : null,
      h('span.cd'),
      byHand(h('kbd', P.key.toUpperCase()), null),
    )
    return el
  }
  return h('div.rb-powers', Object.keys(POWERS).map(btn))
}
export function hordeHead() {
  return h('div.rb-wave', h('div.pips'), h('b.ph'), h('span.streak', { hidden: true }), h('button.btn.go.callw', { hidden: true }, 'Bring them on'))
}
export function updateHorde(ui, base, R) {
  const H = base.hordeState()
  const row = R.querySelector('.rb-powers')
  const head = R.querySelector('.rb-wave')
  if (!H || !row || !head) return
  Object.keys(POWERS).forEach((k, i) => {
    const P = POWERS[k]
    const el = row.children[i]
    const left = base.powerLeft(k)
    const on = base.powerOn(k)
    const c = costOf(P)
    const poor = c && (S.res[c[0]] || 0) < c[1]
    const ready = left <= 0
    if (ready && el.classList.contains('wait')) {
      el.classList.add('ding')
      setTimeout(() => el.classList.remove('ding'), 700)
    }
    el.classList.toggle('wait', !ready)
    el.classList.toggle('poor', !!poor)
    el.classList.toggle('on', on)
    el.classList.toggle('aim', base.aiming === k)
    el.style.setProperty('--p', clamp(left / P.cd, 0, 1).toFixed(3))
    el.querySelector('.cd').textContent = on ? Math.ceil(H.pt[k] - H.t) : ready ? '' : Math.ceil(left)
    if (c) el.querySelector('.have').textContent = Math.floor((S.res[c[0]] || 0) / c[1])
  })
  const pips = head.querySelector('.pips')
  if (pips.children.length !== H.n) pips.replaceChildren(...Array.from({ length: H.n }, () => h('i')))
  ;[...pips.children].forEach((el, i) => {
    el.className = i < H.w - 1 ? 'done' : i === H.w - 1 ? (H.p === 'rest' ? 'next' : 'now') : ''
  })
  const rest = H.p === 'rest'
  head.classList.toggle('rest', rest)
  head.querySelector('.ph').textContent = base.aiming
    ? byHand('Click where it should land', 'Tap where it should land')
    : rest
      ? `Next wave in ${Math.ceil(H.r)} · from the ${base.sidesText(H.sides)}`
      : H.in
        ? `${H.in} inside the wall!`
        : H.w === H.n
          ? 'The last wave'
          : `Wave ${H.w} of ${H.n}`
  head.classList.toggle('alarm', !rest && !base.aiming && H.in > 0)
  const next = head.querySelector('.callw')
  next.hidden = !rest
  next.onclick ??= () => (next.blur(), base.callWave())
  const st = head.querySelector('.streak')
  st.hidden = H.s < 5
  st.textContent = `${H.s} in a row`
}
// "30 in a row": the number big, off to one side of the fight.
const WORDS = { 15: 'On a roll', 30: 'Unstoppable', 60: 'A slaughter', 100: 'They will sing of this', 150: 'Nothing gets past you' }
export function streakPop(ui, n) {
  ui.streakEl?.remove()
  const el = (ui.streakEl = h('div.streakpop', h('b', String(n)), h('span', WORDS[n] || 'in a row'), h('small', 'Powers 5 seconds sooner')))
  ui.root.append(el)
  setTimeout(() => el.classList.add('out'), 1500)
  setTimeout(() => el.remove(), 2100)
}
