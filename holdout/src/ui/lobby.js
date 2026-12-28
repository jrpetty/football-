// Playing with friends, from the title screen: come back to a camp, open one
// (the camp you already have, or a new one), or join by code or from the
// list. On the Holdout website camps live on the server, so nobody has to
// host; the artifact and the single file run them in a player's browser.
import { SITES } from '../game/data.js'
import { S, hasSave, MP_SAVE_KEY, MODES } from '../game/state.js'
import { me, saveMe, PROTO, recentCamps, forgetCamp } from '../net/mp.js'
import { roomLobby, carrierKind, LOBBY_KEY } from '../net/transport.js'
import { sfx } from '../core/audio.js'
import { h } from '../core/util.js'
import { icon } from './icons.js'
import { plural } from './common.js'

const WHY = {
  'no-camp': 'No camp answered with that code. Check it, and that the host is still in their camp.',
  version: 'That camp runs a different version of Holdout. Reload the page to get the newest one.',
  refused: 'The host turned the connection down.',
  notyou: 'That camp knows this player from another browser. Join from there, or clear this site’s data to join as someone new.',
  offline: 'Could not reach the connection service. Check your internet connection.',
  timeout: 'The connection timed out. Try again in a moment.',
  self: 'That is your own camp. Open it with Host instead.',
  busy: 'The server is busy right now. Try again in a minute.',
  'slow-down': 'You have started a lot of camps in the last hour. Try again later.',
  full: 'The server holds as many camps as it can. Join one instead.',
  'code-taken': 'That code is already in use.',
  'too-big': 'This camp is too big to move to the server.',
  bad: 'The server could not read this camp.',
}
export const joinError = (code) => WHY[code] || `Could not join (${code}).`

const ago = (t) => {
  const m = (Date.now() - t) / 60e3
  return m < 2 ? 'just now' : m < 60 ? `${Math.round(m)} min ago` : m < 1440 ? `${Math.round(m / 60)} h ago` : plural(Math.round(m / 1440), 'day') + ' ago'
}
// Remember what they are called; false (and a nudge) when they gave no name.
function keepName(input, err) {
  const n = input.value.trim().slice(0, 20)
  if (n) {
    saveMe({ ...me(), name: n })
    return n
  }
  input.focus()
  input.classList.add('bad')
  err('Pick a name first: it is what your friends see.')
  sfx('error')
  return null
}

// An invite link was opened by someone we have no name for yet.
export function inviteCard(game, code, back) {
  const name = h('input.inp', { value: me().name || '', maxLength: 20, placeholder: 'Your name', spellcheck: false, 'aria-label': 'Your name' })
  const err = h('p.lb-err', { hidden: true })
  const say = (t) => ((err.textContent = t), (err.hidden = false))
  const title = h('h2', 'You’re invited')
  const what = h('p.tag', `A friend asked you to join camp ${code}.`)
  const go = async () => {
    if (!keepName(name, say)) return
    btn.disabled = true
    const why = await game.joinCamp(code)
    btn.disabled = false
    if (why) say(joinError(why))
  }
  const btn = h('button.btn.go.big', { onclick: go }, 'Join the camp')
  name.addEventListener('keydown', (e) => e.key === 'Enter' && go())
  fetch(`/api/camp?code=${code}`, { cache: 'no-store' })
    .then((r) => r.json())
    .then((c) => {
      if (c.err || c.over) return say(c.over ? 'This camp has fallen. Ask your friend for a new link.' : joinError('no-camp'))
      title.textContent = c.name
      what.textContent = `Day ${c.day} · ${plural(c.pop, 'survivor')}${c.on ? ` · ${c.on} playing now` : ''}. Build, scavenge and hold the wall together.`
    })
    .catch(() => {})
  setTimeout(() => name.focus(), 50)
  return h('div.tcard.lobby.invited', h('div.logo.big', 'HOLDOUT'), title, what, h('label.lb-field', h('span', 'What should they call you?'), name), err, h('div.tbtns', btn, h('button.btn.big.ghost', { onclick: () => (sfx('click'), back()) }, 'Not now')))
}

export function lobbyCard(game, { error, code = '', back, saved = null }) {
  const p = me()
  const name = h('input.inp', { value: p.name || '', maxLength: 20, placeholder: 'Your name', spellcheck: false, 'aria-label': 'Your name' })
  const codeIn = h('input.inp.code', { value: code, maxLength: 5, placeholder: 'CODE', spellcheck: false, 'aria-label': 'Camp code' })
  const err = h('p.lb-err', error || '')
  err.hidden = !error
  const say = (t) => ((err.textContent = t), (err.hidden = false), card.scrollTo?.({ top: 0, behavior: 'smooth' }), sfx('error'))
  // every way in: one at a time, and what went wrong is said on the card
  let busy = false
  const run = async (fn) => {
    if (busy) return
    const n = keepName(name, say)
    if (!n) return
    busy = true
    sfx('click')
    const why = await fn(n)
    busy = false
    if (why) say(joinError(why))
    return why
  }
  const join = (c, gone) => {
    c = (c || codeIn.value).trim().toUpperCase()
    if (!/^[A-Z0-9]{5}$/.test(c)) {
      codeIn.focus()
      codeIn.classList.add('bad')
      return say('A camp code is five letters and numbers.')
    }
    run(() => game.joinCamp(c)).then((why) => why === 'no-camp' && gone?.())
  }
  codeIn.addEventListener('input', () => {
    // a whole invite link pasted in works too
    const m = codeIn.value.match(/(?:#join|\/j\/)([A-Za-z0-9]{5})/)
    codeIn.value = (m ? m[1] : codeIn.value).toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 5)
  })
  codeIn.removeAttribute('maxlength')
  codeIn.addEventListener('keydown', (e) => e.key === 'Enter' && join())

  const modeSel = h('select.mini-sel.lb-mode', { 'data-tip': Object.values(MODES).map((m) => `<b>${m.name}</b>${m.desc}`).join('<br><br>') }, Object.entries(MODES).map(([k, m]) => h('option', { value: k }, `${m.name}: ${m.short.toLowerCase()}`)))
  const siteSel = h('select.mini-sel.lb-mode', { 'data-tip': Object.values(SITES).map((x) => `<b>${x.name}</b>${x.desc}<br>+ ${x.pros.join('<br>+ ')}<br>− ${x.cons.join('<br>− ')}`).join('<br><br>') }, Object.entries(SITES).map(([k, x]) => h('option', { value: k }, `${x.name}: ${x.short.toLowerCase()}`)))
  const campName = h('input.inp', { maxLength: 40, placeholder: 'Name it (optional)', spellcheck: false, 'aria-label': 'Camp name' })
  const row = (ic, title, sub, ...btns) => h('div.lb-camp.small', h('i.lb-ic', { html: icon(ic) }), h('div', h('b', title), h('small', sub)), h('div.lb-row', btns))

  // ---- camps you know
  const recent = h('section.lb-sec', { hidden: true })
  const drawRecent = () => {
    const l = recentCamps()
    recent.hidden = !l.length
    recent.replaceChildren(
      h('h3', 'Your camps'),
      ...l.map((c, i) =>
        row('people', c.name || `Camp ${c.code}`, `Day ${c.day || 1} · ${c.code} · ${ago(c.at)}`,
          h('button.btn' + (i ? '' : '.go'), { onclick: () => join(c.code, () => (c.kind === 'server' && forgetCamp(c.code), drawRecent())) }, 'Rejoin'),
          h('button.mini', { 'data-tip': 'Take it off this list. The camp itself stays.', 'aria-label': 'Take off the list', onclick: () => (forgetCamp(c.code), drawRecent()) }, h('i', { html: icon('close') })),
        ),
      ),
    )
  }
  drawRecent()

  // ---- open one: on the server, or in this browser
  const openSec = h('section.lb-sec')
  const mine = hasSave(MP_SAVE_KEY)
  const hosted = () => (mine ? `Day ${Math.floor(mine.time / 1440) + 1} · ${plural(mine.survivors.length, 'survivor')} · ${plural(Object.keys(mine.mp?.players || {}).length, 'player')} · code ${mine.mp?.code || '?'}` : '')
  const newRow = (go) => h('div.lb-new', row('plus', 'A new camp', 'Start from day one together.', h('button.btn', { onclick: go }, 'Start')), h('div.lb-row', campName, siteSel, modeSel))
  const sure = (btn, text, fn) => {
    if (btn.dataset.sure) return fn()
    btn.dataset.sure = '1'
    btn.classList.add('danger')
    btn.textContent = text
    sfx('select')
  }
  const drawOpen = (kind) => {
    if (kind === 'ws')
      openSec.replaceChildren(
        ...[
          h('h3', 'Open a camp to friends'),
          saved ? row('build', 'The camp you’re playing', `Day ${Math.floor(S.time / 1440) + 1} · ${plural(S.survivors.length, 'survivor')}. It moves in as it is; your solo save stays here as a copy.`, h('button.btn.go', { onclick: () => run((n) => game.shareCamp({ name: `${n}'s camp` })) }, 'Invite friends')) : null,
          mine ? row('build', 'Your hosted camp', hosted() + '. On the server nobody has to host it.', h('button.btn', { onclick: () => run((n) => game.openShared({ state: mine, code: mine.mp?.code, name: mine.mp?.name || `${n}'s camp` })) }, 'Move it over'), h('button.btn.ghost', { 'data-tip': 'Run it in this browser, as before', onclick: () => run(() => game.hostCamp({ fresh: false })) }, 'Host here')) : null,
          newRow(() => run((n) => game.openShared({ name: campName.value.trim() || `${n}'s camp`, mode: modeSel.value, site: siteSel.value }))),
          h('p.fine', 'Camps live on the server: friends come and go as they like, and only people with the link can find yours.'),
        ].filter(Boolean),
      )
    else
      openSec.replaceChildren(
        ...[
          h('h3', 'Host a camp in this browser'),
          mine ? row('build', 'Your hosted camp', hosted(), h('button.btn.go', { onclick: () => run(() => game.hostCamp({ fresh: false })) }, 'Host it')) : null,
          saved ? row('build', 'The camp you’re playing', `Day ${Math.floor(S.time / 1440) + 1} · ${plural(S.survivors.length, 'survivor')}. Your solo save stays as a copy.`, h('button.btn' + (mine ? '' : '.go'), { onclick: (e) => (mine ? sure(e.currentTarget, 'Replace the hosted camp?', () => run(() => game.shareCamp({}))) : run(() => game.shareCamp({}))) }, 'Invite friends')) : null,
          newRow((e) => (mine ? sure(e.currentTarget, 'Replace the hosted camp?', () => run(() => game.hostCamp({ fresh: true, mode: modeSel.value, site: siteSel.value, name: campName.value.trim() }))) : run(() => game.hostCamp({ fresh: true, mode: modeSel.value, site: siteSel.value, name: campName.value.trim() })))),
        ].filter(Boolean),
      )
  }

  // ---- join one
  const open = h('div.lb-open')
  const campRow = (c) => {
    const always = c.kind === 'server'
    const ok = always || c.v === PROTO
    return row('people', String(c.name || 'A camp').slice(0, 40), `Day ${+c.day || 1} · ${plural(+c.pop || 0, 'survivor')} · ${+c.on || 0} playing now${ok ? '' : ' · different version'}`, h('button.btn', { disabled: !ok, onclick: () => join(String(c.code)) }, 'Join'))
  }
  const how = h('p.fine')
  const card = h(
    'div.tcard.lobby',
    h('div.lb-top', h('div', h('div.logo.big', 'HOLDOUT'), h('h2', 'Play with friends')), h('label.lb-field', h('span', 'Your name'), name)),
    err,
    recent,
    openSec,
    h('section.lb-sec', h('h3', 'Join a friend'), h('div.lb-row', codeIn, h('button.btn.go', { onclick: () => join() }, 'Join'), h('small.dim', 'Type the code or paste the invite link.')), open),
    how,
    h('div.tbtns', h('button.btn.ghost', { onclick: () => (sfx('click'), stop?.(), back()) }, 'Back')),
  )
  let stop = null
  carrierKind().then(async (kind) => {
    drawOpen(kind)
    if (kind === 'room') {
      how.textContent = 'Inside Claude, everyone with this artifact open can see the camps being hosted here. Invite friends to the artifact from its share menu; they need Contributor access or above for the smoothest connection.'
      const lobby = await roomLobby()
      const draw = () => {
        const camps = lobby.peers().filter((x) => !x.sameTab && x.presence?.[LOBBY_KEY]?.code)
        open.replaceChildren(...(camps.length ? camps.map((x) => campRow({ ...x.presence[LOBBY_KEY], kind: 'hosted', on: +x.presence[LOBBY_KEY].on || 1 })) : [h('small.dim', 'No camps open here right now.')]))
      }
      draw()
      stop = lobby.onPeers(draw, () => open.replaceChildren(h('small.dim', 'The camp list is not available here. Join with a code.')))
    } else if (kind === 'ws') {
      const draw = async () => {
        try {
          const camps = (await (await fetch('/api/camps', { cache: 'no-store' })).json()).camps || []
          open.replaceChildren(...(camps.length ? [h('small.dim', 'Open to everyone:'), ...camps.map(campRow)] : []))
        } catch {
          open.replaceChildren(h('small.dim', 'Could not reach the server.'))
        }
      }
      draw()
      const iv = setInterval(() => (card.isConnected ? draw() : clearInterval(iv)), 5000)
      stop = () => clearInterval(iv)
    } else
      how.textContent = kind === 'tabs' ? 'Test mode: camps connect between tabs of this browser.' : 'Players connect browser to browser (WebRTC, through the free PeerJS service), so you all need an internet connection and this same game file. The host shares the five-letter code.'
  })
  setTimeout(() => (name.value ? null : name.focus()), 50)
  return card
}
