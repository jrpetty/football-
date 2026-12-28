// The great infected and the events of a camp, in windows: who it is and how
// it fights, what is on the posts by the gate, and what the camp has been
// asked to decide.
import { S, gameDur, canAfford } from '../game/state.js'
import { BOSSES, BOSS_KINDS, trophyText } from '../game/bossdata.js'
import { bossIntel } from '../game/bosses.js'
import { EVENTS, eventNow, evHours, choose, activeFx, fxText } from '../game/worldevents.js'
import { ITEMS } from '../game/data.js'
import { bus, h } from '../core/util.js'
import { sfx } from '../core/audio.js'
import { icon } from './icons.js'
import { costList, bar } from './common.js'
import { bossPicture, trophyPicture } from './portrait.js'
import { eventArt } from './evart.js'
import { banner } from './medal.js'

const pic = (ui, k) => bossPicture(k, ui.pipe.renderer)
const inDays = (m) => (m <= 0 ? 'tonight' : m < 1440 ? `in ${gameDur(m)}` : `in ${Math.round(m / 1440)} night${Math.round(m / 1440) === 1 ? '' : 's'}`)
const SHAPE = { circle: 'a ring', lane: 'a lane', cone: 'a fan' }

// ---------------------------------------------------------------- who is out there
// The short card (horde panel, map list): its face, where it is, what is left.
export function bossCard(ui, { onclick = () => ui.openBoss(), map = false } = {}) {
  const b = bossIntel()
  if (!b) return null
  return h(
    'button.card.bosscard',
    { onclick, style: { '--c': b.def.color } },
    h('img', { src: pic(ui, b.kind), alt: '' }),
    h('div', h('small', b.rank > 1 ? `Great infected · rank ${b.rank}` : 'Great infected'), h('b', b.def.name), h('span', `${map ? 'Gone to ground in' : 'In'} ${b.loc?.name || 'the city'} · at the wall ${inDays(b.in)}`), b.frac < 0.995 ? bar(b.frac, 'boss', `${Math.ceil(b.frac * 100)}% left`) : null),
  )
}
export function bossModal(ui) {
  const b = bossIntel()
  const B = b?.def
  if (!b) return h('div', h('h2', 'Quiet'), h('p', 'Nothing big has been seen lately. It never lasts.'), trophyShelf(ui), h('div.mactions', h('button.btn.go', { onclick: () => ui.closeModal() }, 'Close')))
  return h(
    'div.bossm',
    { style: { '--c': B.color } },
    h('div.bm-pic', h('img', { src: pic(ui, b.kind), alt: B.name })),
    h(
      'div.bm-t',
      h('small.bm-over', b.rank > 1 ? `Great infected · rank ${b.rank}` : 'Great infected'),
      h('h2', B.name),
      h('p.bm-line', B.line),
      h('p', B.desc),
      bar(b.frac, 'boss', b.frac < 0.995 ? `${Math.ceil(b.frac * 100)}% left · mends a little each dawn` : 'Unhurt'),
      h('div.kv', h('span', 'Gone to ground in'), h('b', b.loc?.name || 'the city')),
      h('div.kv', h('span', 'Comes for the wall'), h('b', inDays(b.in))),
      h('h4', 'How it fights'),
      h('div.bm-moves', B.moves.map((m) => h('div', h('b', m.name), h('span', `${m.call}. ${m.dmg ? `Marks ${SHAPE[m.shape]} on the ground first` : 'Stops where it stands'}, ${m.tell.toFixed(1)} s of warning.`)))),
      h('p.note.bm-tip', h('b', 'When to hit it: '), B.tip),
      h('h4', 'If it falls'),
      h('div.bm-tro', h('img', { src: trophyPicture(b.kind, ui.pipe.renderer), alt: '' }), h('div', h('b', B.trophy.name), h('span', `Goes up by the gate. ${trophyText(b.kind, (S.trophies?.[b.kind] || 0) + 1)}`), h('small', 'And cash, parts, electronics, specimens, schematics and often a good weapon.'))),
      h('p.note', 'What you do to it stays done. Send a squad to its lair before it comes, or meet it at the wall. If it is not finished there it goes off to mend and comes back.'),
      h('div.mactions', h('button.btn.ghost', { onclick: () => ui.closeModal() }, 'Close'), ui.game.mission ? null : h('button.btn.go', { onclick: () => (ui.closeModal(), ui.game.openMap?.(), setTimeout(() => ui.game.map?.locs?.get(b.locId) && ui.game.map.select(ui.game.map.locs.get(b.locId).loc), 400)) }, 'Show on the map')),
    ),
  )
}
export function trophyShelf(ui) {
  const T = S.trophies || {}
  return h(
    'section.card.shelf',
    h('h3', 'By the gate', h('small', `${BOSS_KINDS.filter((k) => T[k]).length} of ${BOSS_KINDS.length}`)),
    h('div.sh-row', BOSS_KINDS.map((k) => h('div.sh' + (T[k] ? '' : '.none'), { style: { '--c': BOSSES[k].color }, 'data-tip': T[k] ? `<b>${BOSSES[k].trophy.name}</b>${trophyText(k, T[k])}<br><em>${BOSSES[k].name}, killed ${T[k]}×. The second and third add more.</em>` : '<b>Not met yet</b>Something else is out there.' }, T[k] ? h('img', { src: trophyPicture(k, ui.pipe.renderer), alt: BOSSES[k].trophy.name }) : h('i', '?'), T[k] > 1 ? h('em', `×${T[k]}`) : null))),
  )
}
export function bossReport(ui, r) {
  if (!r) return null
  const B = BOSSES[r.kind]
  if (!B) return null
  return h('section.card.bossrep' + (r.dead ? '.dead' : ''), { style: { '--c': B.color } }, h('img', { src: r.dead ? trophyPicture(r.kind, ui.pipe.renderer) : pic(ui, r.kind), alt: '' }), h('div', h('b', r.dead ? `${B.name} is dead` : `${B.name} got away`), h('span', r.dead ? `${r.by ? `${r.by} finished it. ` : ''}${B.trophy.name} goes up by the gate: ${trophyText(r.kind, Math.max(1, S.trophies?.[r.kind] || 1)).toLowerCase()}` : `${Math.max(1, Math.ceil((r.hp ?? 1) * 100))}% left in it. It has gone off to mend, and it will be back.`)))
}
export function bossBanner(ui, d) {
  const B = BOSSES[d.kind]
  banner(ui, { big: true, over: d.by ? `${d.by} finished it` : 'It is over', title: `${B.name} is dead`, text: `${B.trophy.name}: ${trophyText(d.kind, d.n)}${d.item && ITEMS[d.item] ? ` It was carrying a ${ITEMS[d.item].name.toLowerCase()}.` : ''}`, color: B.color, icon: icon(B.icon), sound: 'bossTrophy' })
}

// ---------------------------------------------------------------- what is happening
// The event window: a picture, the news, and the choices with their price.
// It redraws itself as things move (a deal struck, a friend deciding first,
// the time running out) and shows what came of the choice.
export function eventModal(ui, e, close) {
  const D = EVENTS[e.kind]
  const box = h('div.evm')
  let outcome = null
  let err = null
  const draw = () => {
    if (!box.isConnected && box.dataset.on) return stop()
    const c = eventNow()
    const live = c && c.id === e.id ? c : null
    const list = live && (live.offers || !live.chose) ? D.choices(live) : []
    const wait = live?.pick
    const left = live ? gameDur(evHours(live) * 60) : ''
    const fx = activeFx()
    box.replaceChildren(
      h('div.ev-art', { html: eventArt(e.kind) }, h('div.ev-cap', h('small', live ? (live.stage === 'warn' ? `Here in ${left}` : live.chose ? `${left} more` : D.urgent ? `${left} to decide` : `Here for ${left}`) : 'Over'), h('h2', live?.stage === 'on' && D.on ? D.on : D.name))),
      h(
        'div.ev-body',
        outcome && !live?.offers ? h('p.ev-out', outcome) : h('p', live?.stage === 'on' && D.onText ? D.onText(live) : live ? D.text(live) : 'It is over.'),
        outcome && live?.offers ? h('p.ev-out', outcome) : null,
        err ? h('p.bad', err) : null,
        list.length
          ? h(
              'div.ev-ch' + (live.offers ? '.deals' : ''),
              list.map((x) => {
                const poor = x.cost && !canAfford(x.cost)
                const off = !!(x.off || x.done || poor || wait)
                return h('button.evc' + (x.done ? '.done' : '') + (poor ? '.poor' : ''), { disabled: off, onclick: () => go(x) }, h('span.evc-t', h('b', x.name), h('small', x.off || x.note)), x.done ? h('em', { html: icon('check') }) : x.cost ? costList(x.cost) : h('span.cost.free', 'Free'))
              }),
            )
          : null,
        wait ? h('p.note', 'Passing the word on…') : null,
        fx.length ? h('div.ev-fx', h('small', 'Over the camp now'), fx.map((f) => h('span', { title: f.name }, `${fxText(f)} · ${gameDur(f.until - S.time)}`))) : null,
        h('div.mactions', h('button.btn' + (list.length ? '.ghost' : '.go'), { onclick: () => close() }, list.length ? (live.offers ? 'Back to camp' : 'Decide later') : 'Back to camp')),
      ),
    )
    box.dataset.on = '1'
  }
  const go = (x) => {
    err = choose(x.id)
    sfx(err ? 'error' : 'click')
    // the camp's own clock answers at once; a friend's camp, in a moment
    draw()
  }
  const offs = [
    bus.on('evPick', (d) => d.kind === e.kind && ((outcome = d.line), draw())),
    bus.on('evEnd', (d) => d.kind === e.kind && ((outcome = d.line || outcome), draw())),
    bus.on('evHit', () => draw()),
  ]
  const t = setInterval(draw, 2500)
  const stop = () => (clearInterval(t), offs.forEach((f) => f()))
  box._stop = stop
  draw()
  return box
}
// The row in the brief.
export function eventRow(ui) {
  const e = eventNow()
  if (!e) return null
  const D = EVENTS[e.kind]
  const left = gameDur(evHours(e) * 60)
  if (e.chose && !e.offers) return e.stage === 'warn' || EVENTS[e.kind].hrs < 30 ? { sev: 'info', key: 'wev' + e.id, text: D.on && e.stage === 'on' ? D.on : D.name, sub: e.stage === 'warn' ? `Here in ${left}` : `${left} more`, act: 'See', fn: () => ui.openEvent() } : null
  return { sev: D.urgent ? 'bad' : 'warn', key: 'wev' + e.id, ev: e, text: D.name, sub: e.offers ? `At the gate for ${left}` : e.stage === 'warn' ? `Here in ${left}` : `${left} to decide`, act: e.offers ? 'Trade' : 'Decide', fn: () => ui.openEvent() }
}
export function bossRow(ui) {
  const b = bossIntel()
  if (!b || S.raid) return null
  // the horde's own line says it once it is close
  if (b.in < 240) return null
  return { sev: b.in < 1440 ? 'warn' : 'info', key: 'boss' + b.kind, text: `${b.def.name} is in the city`, sub: `${b.loc?.name || 'Somewhere'} · at the wall ${inDays(b.in)}${b.frac < 0.97 ? ` · ${Math.ceil(b.frac * 100)}% left` : ''}`, act: 'Look', fn: () => ui.openBoss() }
}
const TONE = { good: 'good', bad: 'bad' }
// What the interface says as it happens.
export function bindBossUi(ui, on) {
  const home = () => ui.game.scene === ui.game.base
  on('bossSeen', ({ kind }) => {
    sfx('radio')
    if (home()) ui.toast(`Radio: ${BOSSES[kind].name} is in the city.`, 'bad', { label: 'Who?', fn: () => ui.openBoss() })
  })
  on('bossDown', (d) => {
    if (home()) bossBanner(ui, d)
    else ui.bossLater = d
  })
  on('evStart', ({ kind }) => {
    const D = EVENTS[kind]
    sfx(D.urgent ? 'alarm' : kind === 'caravan' ? 'evHorn' : kind === 'gang' ? 'alarm' : 'radio')
    if (home()) ui.toast(D.name, D.urgent || kind === 'gang' ? 'bad' : 'story', { label: kind === 'caravan' ? 'Trade' : 'See', fn: () => ui.openEvent() })
  })
  on('evHit', () => home() && ui.toast(EVENTS[eventNow()?.kind]?.on || 'It is here', 'bad', { label: 'See', fn: () => ui.openEvent() }))
  on('evEnd', ({ line, tone }) => {
    if (line && home() && !document.querySelector('.evm')) ui.toast(line, TONE[tone] || 'story')
  })
  on('evBack', () => (sfx('coin'), home() && ui.toast('There is a crate by the gate, and a drawing.', 'good')))
}
