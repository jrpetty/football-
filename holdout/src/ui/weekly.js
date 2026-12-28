// The weekly challenge on screen: the card on the title screen, the live
// score in the top bar with its panel, and the results at the end.
import { S, clockStr } from '../game/state.js'
import { SITES, DAY_MIN } from '../game/data.js'
import { weekly, weekNo, tierOf, TIERS, RUN_DAYS, FOCUS_TEXT, SCORES } from '../game/weekly.js'
import { weeklyScore, weeklyLeft, weeklyBook, weeklySave } from '../game/weeklyrun.js'
import { board, setName, ticketFor } from '../net/board.js'
import { me } from '../net/mp.js'
import { sfx } from '../core/audio.js'
import { h } from '../core/util.js'
import { icon } from './icons.js'
import { bar, plural } from './common.js'
import { weekShare } from './share.js'

// scores are worth reading to the last digit
const fmt = (n) => Math.floor(n).toLocaleString('en')
const medalEl = (id, cls = '') => {
  const t = TIERS.find((x) => x.id === id)
  return t ? h('i.wmedal' + cls, { html: icon('star'), style: { '--c': t.color }, 'data-tip': `${t.name}: ${fmt(t.at)} points` }) : h('i.wmedal.none' + cls)
}
function leftText(ms) {
  const m = Math.max(0, Math.floor(ms / 60e3))
  const d = Math.floor(m / 1440)
  const hr = Math.floor((m % 1440) / 60)
  return d ? `${plural(d, 'day')} ${hr} h` : hr ? `${hr} h ${m % 60} min` : `${m} min`
}
// The week's four cards: where, what's hard, what helps, what counts double.
function twists(W) {
  const card = (cls, ic, kind, name, desc) => h('div.wtwist.' + cls, h('i', { html: icon(ic) }), h('div', h('small', kind), h('b', name), h('p', desc)))
  const X = SITES[W.site]
  return h(
    'div.wtwists',
    card('bad', W.bane.icon, 'Against you', W.bane.name, W.bane.desc),
    card('good', W.boon.icon, 'On your side', W.boon.name, W.boon.desc),
    card('x2', 'star', 'Counts double', SCORES.find((s) => s.id === W.focus).name, FOCUS_TEXT[W.focus]),
    card('site', X.icon, 'Where', X.name, X.pros[0] + '.'),
  )
}
const row = (r) => h('div.wrow' + (r.you ? '.you' : ''), h('span.wr', `${r.rank}`), medalEl(r.medal), h('b', r.name), h('small', `day ${Math.min(RUN_DAYS, r.days)}/${RUN_DAYS}`), h('span.ws', fmt(r.score)))

// The leaderboard, filled in when the server answers.
export function boardEl(week, { rows = 25 } = {}) {
  const el = h('div.wboard', h('p.note', 'Fetching the leaderboard…'))
  const draw = (r) => {
    if (!r || r.err) {
      const mine = weeklyBook()[week]
      return el.replaceChildren(
        ...[
          mine?.best ? h('div.wrow.you', h('span.wr', '–'), medalEl(mine.medal), h('b', me().name || 'You'), h('small', 'your best'), h('span.ws', fmt(mine.best))) : null,
          h('p.note', r?.err === 'none' || !r ? 'The shared leaderboard is on the Holdout website. Here your best scores are kept in this browser.' : r.err === 'slow-down' ? 'Too many looks at the board. Give it a minute.' : 'The leaderboard can’t be reached right now. Your best score is kept here and sent when it can be.'),
        ].filter(Boolean),
      )
    }
    const out = []
    if (!r.count) out.push(h('p.note', 'Nobody has finished a run yet this week. The top spot is open.'))
    out.push(...r.top.slice(0, rows).map(row))
    if (r.you && !r.top.slice(0, rows).some((x) => x.you)) out.push(h('div.wgap', '···'), ...(r.near.length ? r.near : [r.you]).map(row))
    if (r.count) out.push(h('p.wcount', `${plural(r.count, 'player')} this week`))
    if (r.last?.length) out.push(h('div.wlast', h('small', 'Last week'), r.last.map((x) => h('span', `${x.rank}. ${x.name} `, h('b', fmt(x.score))))))
    el.replaceChildren(...out)
  }
  el.draw = draw
  return el
}

// ---------------------------------------------------------------- title screen
export function weeklyCard(game, { back }) {
  const n = weekNo()
  const W = weekly(n)
  const book = weeklyBook()[n] || {}
  const save = weeklySave()
  const open = save && save.weekly.week === n
  const old = save && !open
  const left = h('b')
  const tick = () => (left.textContent = leftText(W.to - Date.now()))
  tick()
  const iv = setInterval(() => (left.isConnected ? tick() : clearInterval(iv)), 20000)
  const B = boardEl(n, { rows: 12 })
  board(n).then(B.draw)
  const name = h('input.inp', { value: me().name || '', maxLength: 20, placeholder: 'Name for the board', spellcheck: false, 'aria-label': 'Name for the board' })
  let busy = false
  const go = async (fresh) => {
    if (busy) return
    if (!setName(name.value)) {
      name.classList.add('bad')
      name.focus()
      return sfx('error')
    }
    busy = true
    sfx('click')
    if (!fresh) return game.playWeekly({ resume: save })
    const ticket = await ticketFor(n)
    game.playWeekly({ week: n, ticket })
  }
  const start = h('button.btn.go.big', { onclick: () => go(!save) }, save ? `Continue · Day ${Math.floor(save.time / DAY_MIN) + 1}` : book.tries ? 'Try again' : 'Start the week')
  const again = save
    ? h('button.btn.big.ghost', {
        onclick: (e) => {
          const b = e.currentTarget
          if (b.dataset.sure) return go(true)
          b.dataset.sure = '1'
          b.classList.add('danger')
          b.textContent = 'Drop this run and start over?'
          sfx('select')
        },
      }, 'Start over')
    : null
  return h(
    'div.tcard.modecard.weekcard',
    h(
      'div.mc-body',
      h('div.whead', h('div', h('small', 'Weekly challenge'), h('h2', W.name)), h('div.wleft', h('small', 'Ends in'), left)),
      h(
        'div.wcols',
        h(
          'div.wmain',
          h('p.wrule', 'Seven days in the same camp as everyone else: same city, same people, same hordes. Play it as often as you like; your best run counts.'),
          twists(W),
          h('div.wmedals', TIERS.map((t) => h('div.wtier' + ((book.best || 0) >= t.at ? '.got' : ''), medalEl(t.id), h('b', t.name), h('small', fmt(t.at))))),
          h('div.wbest', h('span', book.tries ? `Your best of ${plural(book.tries, 'run')}` : 'You have not finished a run yet'), book.best ? h('b', fmt(book.best)) : null),
          old ? h('p.note', `You still have a run from an earlier week (${weekly(save.weekly.week).name}). You can finish it, but its board may have closed.`) : null,
        ),
        h('section.wside', h('h3', 'Leaderboard'), B),
      ),
    ),
    h('div.tbtns.mc-foot', name, start, again, h('button.btn.big.ghost', { onclick: () => (clearInterval(iv), sfx('click'), back()) }, 'Back')),
  )
}

// ---------------------------------------------------------------- while you play
export function weekChip(ui) {
  return h('button.rchip.weekchip', { onclick: () => ui.openWeekly() }, h('i.ic', { html: icon('star') }), h('b'), h('small'))
}
export function updateWeekChip(el) {
  if (!el || !S.weekly) return
  const sc = weeklyScore()
  const t = tierOf(sc.total)
  const next = TIERS.find((x) => sc.total < x.at)
  el.querySelector('b').textContent = fmt(sc.total)
  const left = weeklyLeft()
  const d = Math.floor(left / DAY_MIN)
  el.querySelector('small').textContent = d >= 1 ? `${d}d ${Math.floor((left % DAY_MIN) / 60)}h` : `${Math.floor(left / 60)}h ${Math.floor(left % 60)}m`
  el.style.setProperty('--c', t?.color || 'var(--muted)')
  el.classList.toggle('late', left < DAY_MIN / 2)
  el.setAttribute('data-tip', `<b>Weekly challenge: ${weekly(S.weekly.week).name}</b>${fmt(sc.total)} points${next ? `, ${fmt(next.at - sc.total)} to ${next.name.toLowerCase()}` : ''}. The week ends on day ${RUN_DAYS + 1} at ${clockStr(S.weekly.end)}.`)
}
const scoreRows = (sc) => sc.rows.map((r) => h('div.wline' + (r.x2 ? '.x2' : '') + (r.pts < 0 ? '.minus' : ''), h('span', r.name, r.x2 ? h('em', '×2') : null), h('small', r.id === 'goods' ? `$${fmt(r.n)}` : fmt(r.n)), h('b', fmt(r.pts))))
export function renderWeekly(ui) {
  const w = S.weekly
  if (!w) return ui.frame('Weekly challenge', '', [h('p.note', 'No challenge is running.')], { icon: 'star' })
  const W = weekly(w.week)
  const sc = weeklyScore()
  const next = TIERS.find((x) => sc.total < x.at)
  // the board is asked for once each time the panel opens
  if (!ui.weekBoard || !ui.weekBoard.isConnected || ui.weekBoard.week !== w.week) {
    ui.weekBoard = boardEl(w.week, { rows: 10 })
    ui.weekBoard.week = w.week
    if (performance.now() - (ui.weekAsked || -1e9) > 30e3) {
      ui.weekAsked = performance.now()
      ui.weekAnswer = board(w.week)
    }
    ui.weekAnswer?.then(ui.weekBoard.draw)
  }
  return ui.frame(
    'Weekly challenge',
    `${W.name} · ${fmt(sc.total)} points`,
    [
      h('section.card.wlive', h('div.wtotal', medalEl(tierOf(sc.total)?.id, '.big'), h('b', fmt(sc.total)), h('small', next ? `${fmt(next.at - sc.total)} to ${next.name.toLowerCase()}` : 'Gold, and still counting')), next ? bar(sc.total / next.at, 'good') : null, scoreRows(sc)),
      h('p.note', 'People alive count at the end, so keep them safe. If the camp falls, what you did so far still scores.'),
      twists(W),
      h('section.card', h('h3', 'Leaderboard'), ui.weekBoard),
    ],
    { icon: 'star' },
  )
}

// ---------------------------------------------------------------- the results
const wait = (ms) => new Promise((r) => setTimeout(r, ms))
// `got` is what the run did to your bests, `sent` the server's answer.
export function weeklyEnd(ui, got, sent) {
  const w = S.weekly
  const W = weekly(w.week)
  const sc = weeklyScore()
  const t = tierOf(sc.total)
  const total = h('b.wbig', '0')
  const medal = h('div.wstamp')
  const lines = scoreRows(sc)
  for (const l of lines) l.classList.add('off')
  const note = h('p.wnote')
  let board = null // the server's answer, for the card
  const B = boardEl(w.week, { rows: 8 })
  const g = ui.game
  ui.closePanel()
  ui.closeModal()
  ui.modal(
    h(
      'div.weekend' + (w.held ? '.held' : '.fell'),
      h('div.whead', h('div', h('small', `Weekly challenge · ${W.name}`), h('h2', w.held ? 'Seven days. You held.' : `The camp fell on day ${Math.floor(S.time / DAY_MIN) + 1}`)), medal),
      h('div.wcols', h('div.wmain', h('div.wlines', lines), h('div.wsum', h('span', 'Score'), total), note), h('section.wside', h('h3', 'Leaderboard'), B)),
    ),
    {
      locked: true,
      actions: [h('button.btn.big.ghost', { onclick: () => g.leaveWeekly() }, 'Title screen'), h('button.btn.big', { onclick: () => weekShare(ui, { week: w.week, score: sc.total, rows: sc.rows, held: w.held, you: board?.you, count: board?.count }) }, 'Share score'), h('button.btn.go.big', { onclick: () => g.leaveWeekly(true) }, 'Try again')],
    },
  )
  // the place on the board waits until the count is done
  let counted
  const done = new Promise((r) => (counted = r))
  sent.then(async (r) => {
    await done
    board = r
    B.draw(r.err && r.err !== 'none' ? { err: r.err === 'offline' ? 'offline' : 'x' } : r)
    const why = { ticket: 'The server did not recognise this run, so it is not on the board.', noticket: 'This run began without a connection, so it can’t go on the shared board. Your best is kept here.', closed: 'That week’s board has closed.', fast: 'The server says this run finished faster than the clock allows.', offline: 'No connection: the score is kept and sent the next time you open the game.' }[r.err]
    if (why) note.append(h('span', why))
    else if (r.you) note.append(h('span', r.you.score > sc.total ? `Your best run still stands at place ${r.you.rank} of ${r.count}.` : `Place ${r.you.rank} of ${r.count} this week.`))
  })
  // the lines land one after another and the total climbs with them
  ;(async () => {
    let sum = 0
    setTimeout(counted, 6000)
    await wait(500)
    for (let i = 0; i < lines.length; i++) {
      if (!lines[i].isConnected) return
      lines[i].classList.remove('off')
      const from = sum
      sum = Math.max(0, sum + sc.rows[i].pts)
      if (sc.rows[i].pts) sfx('select')
      for (let k = 1; k <= 8; k++) {
        total.textContent = fmt(Math.round(from + ((sum - from) * k) / 8))
        await wait(28)
      }
      await wait(110)
    }
    total.textContent = fmt(sc.total)
    total.classList.add('done')
    if (t) {
      medal.append(medalEl(t.id, '.huge'), h('span', t.name))
      medal.classList.add('in')
      sfx('complete')
    }
    if (got.better) note.prepend(h('b.good', got.was ? `A new best, ${fmt(got.score - got.was)} up. ` : 'Your first score this week. '))
    else note.prepend(h('span', `Your best is ${fmt(got.was)}. `))
    if (got.embers) note.append(h('span', ` ${got.embers} embers for your legacy.`))
    counted()
  })()
}
