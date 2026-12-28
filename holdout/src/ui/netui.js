// The multiplayer interface: who leads which survivor, the Players panel
// (code, who is here, what they are doing, handing survivors out), chat in
// the feed, the connection chip and rings where friends are looking.
import * as THREE from 'three'
import { S, NET, playerOf, canControl, survivorStats } from '../game/state.js'
import { OCCUPATIONS, STATIONS } from '../game/data.js'
import { view } from '../render/view.js'
import { sfx } from '../core/audio.js'
import { h } from '../core/util.js'
import { icon } from './icons.js'
import { plural } from './common.js'
import { tradeModal } from './lockerui.js'
import { inviteLink } from '../net/transport.js'
import { me, saveMe } from '../net/mp.js'
import { joinError } from './lobby.js'

const esc = (t) => String(t).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c])
const nameOf = (pid) => playerOf(pid)?.name || 'Someone'
const colorOf = (pid) => playerOf(pid)?.color || '#aaa894'

// ---------------------------------------------------------------- leaders
export function leaderChip(s, dot = false) {
  if (NET.role === 'solo' || !s) return null
  const pid = S.mp?.owner?.[s.id]
  const P = pid && playerOf(pid)
  if (!P) return dot ? h('i.lead-dot.free', { 'data-tip': 'Takes orders from anyone' }) : h('span.lead-chip.free', { 'data-tip': 'Nobody leads them: anyone can give them orders.' }, 'Anyone')
  const you = pid === NET.pid
  if (dot) return h('i.lead-dot', { style: { background: P.color }, 'data-tip': you ? 'Yours' : `Led by ${esc(P.name)}` })
  return h('span.lead-chip', { style: { '--c': P.color } }, you ? 'Yours' : P.name)
}
export function leaderBanner(s) {
  if (canControl(s)) return null
  const pid = S.mp.owner[s.id]
  return h('div.lead-banner', { style: { '--c': colorOf(pid) } }, h('i', { html: icon('lock') }), h('span', h('b', nameOf(pid)), ` leads ${s.first}. Only they can change ${s.female ? 'her' : 'his'} job and gear or take ${s.female ? 'her' : 'him'} on runs.${NET.role === 'host' ? ' You can hand survivors around in the Players panel.' : ''}`))
}

// ---------------------------------------------------------------- players panel
export function renderPlayers(ui) {
  const net = ui.game.net
  const mp = S.mp
  if (!mp || !net) return ui.frame('Players', '', [h('p.note', 'Not in a multiplayer camp.')], { icon: 'people' })
  const host = net.isAdmin()
  const online = net.online || new Set()
  const cams = net.cams || {}
  const players = Object.entries(mp.players).sort((a, b) => (b[0] === mp.host) - (a[0] === mp.host) || online.has(b[0]) - online.has(a[0]))
  const out = []
  out.push(
    h(
      'section.card.mp-code',
      h('div.mpc-main', h('div', h('small', 'Camp code'), h('b.code', mp.code)), h('button.btn.go', { onclick: () => ui.openInvite() }, h('i', { html: icon('plus') }), 'Invite friends')),
      h('div.mpc-side', h('span.netdot.' + LINE(net)[1]), h('span', LINE(net)[0]), h('small.dim', net.c?.kind === 'room' ? 'via Claude' : net.c?.kind === 'peer' ? 'browser to browser' : net.c?.kind === 'tabs' ? 'between tabs' : ''), mp.server ? h('button.btn.small', { onclick: () => ui.openRivals() }, h('i', { html: icon('people') }), 'Rival camps') : null),
      mp.server && host
        ? h(
            'div.mpc-set',
            h('label.lb-check', h('input', { type: 'checkbox', checked: !!mp.public, onchange: (e) => (net.admin('list', e.target.checked), sfx('click')) }), h('span', 'Anyone can find it in the camp list')),
            h('button.mini', { onclick: () => askText(ui, 'Name the camp', mp.name, 40, (t) => net.admin('title', t)) }, 'Rename'),
          )
        : null,
      mp.server ? h('p.note', 'This camp lives on the server: nobody has to host it. While everyone is away the crew keeps working at a slow pace and the clock waits. When a horde comes, a player in camp fights it live for all of you.') : null,
    ),
  )
  // who is here
  out.push(
    h(
      'section.card',
      h('h3', 'Players', h('small', `${online.size} here · ${players.length} in this camp`)),
      players.map(([pid, P]) => {
        const here = online.has(pid)
        const mine = S.survivors.filter((s) => mp.owner[s.id] === pid)
        const doing = here ? cams[pid]?.w || (pid === NET.pid ? 'In camp' : 'Here') : `Away · joined day ${P.since || 1}`
        return h(
          'div.mp-player' + (here ? '' : '.away'),
          h('i.swatch', { style: { background: P.color } }),
          h('div.mpp-main', h('b', P.name, pid === mp.host ? h('em.tag', 'host') : pid === mp.admin ? h('em.tag', 'admin') : null, pid === NET.pid ? h('em.tag.you', 'you') : null), h('small', doing)),
          h('span.mpp-crew', plural(mine.length, 'survivor')),
          pid === NET.pid ? h('button.mini', { onclick: () => askText(ui, 'What should they call you?', P.name, 20, (t) => (saveMe({ ...me(), name: t }), net.rename(t))) }, 'Rename') : null,
          here && pid !== NET.pid && where(net, pid) ? h('button.mini', { 'data-tip': 'Look at what they are doing', onclick: () => goTo(ui, pid) }, 'Go to') : null,
          pid !== NET.pid ? h('button.mini', { 'data-tip': 'Offer a trade from your locker', onclick: () => tradeModal(ui, pid) }, 'Trade') : null,
          host && pid !== NET.pid
            ? here
              ? h('button.mini', { onclick: () => ui.confirm(`Send ${P.name} away?`, 'They are disconnected. Their survivors stay in camp and they can join again.', 'Disconnect', () => (net.kick(pid), ui.refreshPanel())) }, 'Kick')
              : h('button.mini', { onclick: () => ui.confirm(`Forget ${P.name}?`, 'Their survivors take orders from anyone again.', 'Forget', () => (net.forget(pid), ui.refreshPanel())) }, 'Forget')
            : null,
        )
      }),
    ),
  )
  // who leads whom
  const rows = S.survivors.map((s) => {
    const pid = mp.owner[s.id] || ''
    const where = s.status === 'mission' ? 'On a run' : s.status === 'scout' ? 'Scouting' : s.status === 'outpost' ? 'Outpost' : s.status === 'injured' ? 'Injured' : s.job ? STATIONS[S.stations.find((x) => x.id === s.job)?.type]?.name || 'Job' : 'No job'
    const pick = host
      ? h(
          'select.mp-sel',
          { style: { '--c': pid ? colorOf(pid) : 'transparent' }, onchange: (e) => (net.assign(s.id, e.target.value || null), sfx('click'), ui.refreshPanel()) },
          h('option', { value: '', selected: !pid }, 'Anyone'),
          players.map(([p, P]) => h('option', { value: p, selected: p === pid }, P.name)),
        )
      : leaderChip(s)
    return h('div.mp-surv', h('img.por.sm', { src: ui.game.portrait(s), onclick: () => ui.openSurvivor(s.id) }), h('div.mps-main', h('b', s.name), h('small', `${OCCUPATIONS[s.occ].name} · ${where} · ${Math.round(survivorStats(s).maxHp)} hp`)), pick)
  })
  const free = S.survivors.filter((s) => !mp.owner[s.id])
  const share = () => {
    const ps = players.filter(([p]) => online.has(p)).map(([p]) => p)
    if (!ps.length) return
    // hand out the unled ones, evening out the counts
    const count = (p) => S.survivors.filter((s) => mp.owner[s.id] === p).length
    for (const s of free) {
      const p = ps.slice().sort((a, b) => count(a) - count(b))[0]
      net.assign(s.id, p)
    }
    sfx('click')
    ui.refreshPanel()
  }
  out.push(
    h(
      'section.card',
      h('h3', 'Who leads whom', h('small', `${free.length} take orders from anyone`)),
      h('p.note', host ? 'Each player gives orders to the survivors they lead: jobs, gear and runs. Survivors set to Anyone take orders from everyone. Whoever rescues or recruits someone leads them.' : 'The host hands survivors out. You lead the ones marked Yours, and anyone can direct the ones marked Anyone.'),
      host && free.length ? h('div.kv', h('span', 'Hand out the unled survivors evenly'), h('button.btn.small', { onclick: share }, 'Share out')) : null,
      h('div.mp-list', rows),
    ),
  )
  // chat history
  const input = h('input.inp.mp-chatin', { placeholder: 'Say something to the camp…', maxLength: 240 })
  const send = () => {
    const t = input.value.trim()
    if (!t) return
    net.say(NET.pid, t)
    input.value = ''
    ui.refreshPanel(true)
  }
  input.addEventListener('keydown', (e) => {
    e.stopPropagation()
    if (e.key === 'Enter') send()
  })
  out.push(h('section.card', h('h3', 'Chat', h('small', 'Enter to talk from anywhere in camp')), h('div.mp-chat', net.chat.slice(-30).map(chatLine)), h('div.lb-row', input, h('button.btn.small', { onclick: send }, 'Send'))))
  const closes = NET.role === 'host'
  out.push(h('div.pactions', h('button.btn.small.ghost.danger', { onclick: () => ui.confirm(closes ? 'Close the camp?' : 'Leave the camp?', closes ? 'Everyone is disconnected. The camp is saved and you can host it again from the title screen.' : mp.server ? 'You go back to the title screen. The camp carries on; come back any time with the code.' : 'You go back to the title screen. You can join again with the code.', closes ? 'Close camp' : 'Leave', () => ui.game.leaveNet(), { danger: true }) }, closes ? 'Close the camp' : 'Leave the camp')))
  return ui.frame('Players', `${mp.name || mp.code} · ${online.size} here`, out, { icon: 'people' })
}
const LINE = (net) => ({ live: ['Connected', 'good'], connecting: ['Connecting…', ''], reconnecting: ['Reconnecting…', 'bad'], lost: ['Reconnecting…', 'bad'], offline: ['Not reachable', 'bad'], gone: ['Closed', 'bad'] })[net.status] || [net.status, '']
function askText(ui, title, value, max, fn) {
  let close
  const inp = h('input.inp', { value: value || '', maxLength: max, spellcheck: false, 'aria-label': title })
  const ok = () => {
    const t = inp.value.trim()
    if (!t) return sfx('error')
    fn(t)
    close()
    setTimeout(() => ui.refreshPanel(), 400)
  }
  inp.addEventListener('keydown', (e) => (e.stopPropagation(), e.key === 'Enter' && ok()))
  close = ui.modal(h('div', h('h2', title), inp), { small: true, actions: [h('button.btn.ghost', { onclick: () => close() }, 'Cancel'), h('button.btn.go', { onclick: ok }, 'Save')] })
  setTimeout(() => inp.select(), 50)
}
// Where a friend is in camp: their pointer when it moved lately, or the spot
// they are looking at. Null when they are out on a run or reconnecting.
function where(net, pid) {
  const c = net.cams?.[pid]
  if (!c || !/^In camp/.test(c.w || 'In camp')) return null
  const p = net.curs?.[pid]
  return p && performance.now() / 1000 - p.at < 12 ? { x: p.x, z: p.z, k: p.k, r: p.r, live: true } : { x: c.x, z: c.z }
}
export function goTo(ui, pid) {
  const at = where(ui.game.net, pid)
  if (!at) return ui.toast(`${nameOf(pid)} is not in camp right now.`)
  if (ui.game.scene !== ui.game.base) return
  view.rig.focus(at.x, at.z, Math.min(view.rig.distGoal ?? 40, 42))
  sfx('click')
}

// ---------------------------------------------------------------- inviting
// The link (or the code, where links can't carry one), ready to send.
export function inviteModal(ui) {
  const code = S.mp?.code
  const link = inviteLink(code)
  const text = link || code
  const box = h('input.inp.inv-link' + (link ? '' : '.code'), { value: text, readOnly: true, 'aria-label': link ? 'Invite link' : 'Camp code', onclick: (e) => e.target.select() })
  const said = h('span.inv-ok')
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(text)
      said.textContent = 'Copied. Paste it to a friend.'
      sfx('complete')
    } catch {
      box.select()
      said.textContent = 'Press Ctrl+C to copy it.'
    }
  }
  const kind = ui.game.net?.c?.kind
  return h(
    'div.invite',
    h('h2', 'Invite friends'),
    h('p', link ? 'Send this link. Whoever opens it walks straight into the camp; nothing to install, no account.' : kind === 'room' ? 'Friends open this same artifact (invite them from its share menu), press Play with friends, and pick your camp or type the code.' : 'Friends open the same game file, press Play with friends and type this code.'),
    h('div.inv-row', box, h('button.btn.go', { onclick: copy }, h('i', { html: icon('copy') }), link ? 'Copy link' : 'Copy code'), link && navigator.share ? h('button.btn', { onclick: () => navigator.share({ title: 'Holdout', text: `Join my camp in Holdout: ${S.mp.name || code}`, url: link }).catch(() => {}) }, 'Share') : null),
    said,
    h('ul.inv-notes', h('li', 'Everyone builds, crafts and scavenges for the same camp, at the same time.'), h('li', 'The first few newcomers each bring a survivor of their own to lead.'), S.mp?.server ? h('li', 'The camp stays open when you leave. Come back any time from the title screen.') : h('li', 'The camp runs in this browser: keep it open while friends play.')),
  )
}
// In a solo camp: open the gates to friends, right here.
export function shareModal(ui) {
  const g = ui.game
  const p = me()
  const name = h('input.inp', { value: p.name || '', maxLength: 20, placeholder: 'Your name', spellcheck: false, 'aria-label': 'Your name' })
  const camp = h('input.inp', { value: '', maxLength: 40, placeholder: p.name ? `${p.name}'s camp` : 'Name the camp (optional)', spellcheck: false, 'aria-label': 'Camp name' })
  const err = h('p.lb-err', { hidden: true })
  for (const i of [name, camp]) i.addEventListener('keydown', (e) => (e.stopPropagation(), e.key === 'Enter' && go()))
  const go = async () => {
    const n = name.value.trim()
    if (!n) {
      name.classList.add('bad')
      name.focus()
      return sfx('error')
    }
    saveMe({ ...me(), name: n })
    btn.disabled = true
    btn.textContent = 'Opening the gates…'
    const why = await g.shareCamp({ name: camp.value.trim() || undefined })
    // on success the invite takes this window's place
    if (!why) return
    btn.disabled = false
    btn.textContent = 'Open the gates'
    err.textContent = / /.test(why) ? why : joinError(why)
    err.hidden = false
    sfx('error')
  }
  const btn = h('button.btn.go.big', { onclick: go }, 'Open the gates')
  return h('div.invite', h('h2', 'Play this camp with friends'), h('p', 'Your camp opens to friends as it stands, and you keep playing without a break. You get a link to send. Your solo save stays as it is now, as a copy.'), h('div.inv-fields', h('label.lb-field', h('span', 'Your name'), name), h('label.lb-field', h('span', 'Camp name'), camp)), err, h('div.mactions', h('button.btn.ghost', { onclick: () => ui.closeModal() }, 'Not now'), btn))
}

// ---------------------------------------------------------------- the line
// Shown while the connection is down. Work goes on: what is done meanwhile
// is sent when it is back.
export function netBanner(ui) {
  const net = ui.game.net
  const bad = NET.role === 'client' && ui.game.running && ['reconnecting', 'lost'].includes(net?.status)
  if (!bad) {
    ui.downAt = 0
    if (ui.netBan) {
      ui.netBan.remove()
      ui.netBan = null
      ui.toast('Back in camp. Nothing was lost.', 'good')
    }
    return
  }
  ui.downAt ||= performance.now()
  const s = (performance.now() - ui.downAt) / 1000
  // most drops are over before anyone needs telling
  if (s < 2.5) return
  if (!ui.netBan) {
    ui.netBan = h('div.netban', { role: 'status' }, h('i.spin'), h('div', h('b', 'Reconnecting'), h('small')), h('button.btn.small', { onclick: () => (sfx('click'), ui.game.net?.c.redial?.()) }, 'Try now'))
    document.getElementById('hud').append(ui.netBan)
  }
  ui.netBan.querySelector('small').textContent = s < 20 ? 'Keep playing: your changes are sent when the line is back.' : S.mp?.server ? `Still trying, ${Math.round(s)} s. Your place in camp is kept.` : `Still trying, ${Math.round(s)} s. The host may have closed their browser.`
}
export function chatLine(m) {
  if (!m.pid) return h('div.chl.sys', m.text)
  return h('div.chl', h('b', { style: { color: colorOf(m.pid) } }, nameOf(m.pid)), h('span', m.text))
}
// A chat line in the feed.
export function feedChat(feed, m) {
  const el = h('div.fe.chat' + (m.pid ? '' : '.sys'), { style: { '--c': m.pid ? colorOf(m.pid) : 'var(--info)' } }, m.pid ? h('b.who', nameOf(m.pid)) : h('i.sysi', { html: icon('people') }), h('span', m.text))
  feed.prepend(el)
  while (feed.children.length > 7) feed.lastChild.remove()
  setTimeout(() => el.classList.add('old'), 14000)
  setTimeout(() => el.remove(), 30000)
}
// The chip in the top bar: who is here and how the line is.
export function netChip(ui) {
  const el = h('button.rchip.netchip', { onclick: () => ui.openPlayers() }, h('span.netdot'), h('b'), h('small'))
  return el
}
export function updateNetChip(el, net) {
  if (!el || !net) return
  const ok = net.status === 'live'
  el.querySelector('.netdot').className = 'netdot ' + (ok ? 'good' : net.status === 'connecting' ? '' : 'bad')
  el.querySelector('b').textContent = `${net.online.size}`
  el.querySelector('small').textContent = ok ? S.mp?.code || '' : 'reconnecting'
  const who = [...net.online].map((p) => `<span style="color:${esc(colorOf(p))}">●</span> ${esc(nameOf(p))}${p === NET.pid ? ' (you)' : ''}: ${esc(net.cams[p]?.w || 'In camp')}`).join('<br>')
  el.setAttribute('data-tip', `<b>${NET.role === 'host' ? 'Hosting' : 'Playing in'} camp ${esc(S.mp?.code || '')}</b>${who}<br><em>Players panel <kbd>O</kbd> · chat <kbd>Enter</kbd></em>`)
}

// ---------------------------------------------------------------- markers
// Friends in camp: a pointer in their colour that follows their mouse, with
// the outline of what they are about to build. When they sit still it settles
// into a soft ring where they are looking.
const ringGeo = new THREE.RingGeometry(0.85, 1.1, 40).rotateX(-Math.PI / 2)
const tipGeo = new THREE.ConeGeometry(0.34, 0.95, 5).rotateX(Math.PI).translate(0, 0.62, 0)
const plotGeo = new THREE.BoxGeometry(1, 1, 1).translate(0, 0.5, 0)
const plotEdge = new THREE.EdgesGeometry(plotGeo)
function friendMark(base, pid, at) {
  const color = colorOf(pid)
  const g = new THREE.Group()
  const ring = new THREE.Mesh(ringGeo, new THREE.MeshBasicMaterial({ color, transparent: true, opacity: 0.75, depthWrite: false }))
  ring.renderOrder = 3
  ring.position.y = 0.06
  const tip = new THREE.Mesh(tipGeo, new THREE.MeshBasicMaterial({ color }))
  const plot = new THREE.Group()
  plot.add(new THREE.Mesh(plotGeo, new THREE.MeshBasicMaterial({ color, transparent: true, opacity: 0.16, depthWrite: false })), new THREE.LineSegments(plotEdge, new THREE.LineBasicMaterial({ color })))
  plot.visible = false
  g.add(ring, tip, plot)
  g.position.set(at.x, 0, at.z)
  base.scene.add(g)
  const text = h('div.netmark', { style: { '--c': color } }, h('b', nameOf(pid)), h('span'))
  const pos = new THREE.Vector3(at.x, 0, at.z)
  return { g, ring, tip, plot, text, pos, label: view.labels.add(text, () => pos, { offsetY: 1.5, scene: base.scene }), t: Math.random() * 6, live: 0 }
}
export function netMarkers(base, dt) {
  const net = base.game.net
  const M = (base.netMarks ??= new Map())
  const want = new Set()
  if (net && base.active) {
    for (const pid of net.online) {
      if (pid === NET.pid) continue
      const at = where(net, pid)
      if (!at) continue
      want.add(pid)
      let m = M.get(pid)
      if (!m) M.set(pid, (m = friendMark(base, pid, at)))
      // building: snap to the plot; otherwise glide after the mouse
      const k = 1 - Math.exp(-dt * (at.live ? 14 : 4))
      m.pos.x += (at.x - m.pos.x) * k
      m.pos.z += (at.z - m.pos.z) * k
      m.t += dt
      m.live += ((at.live ? 1 : 0) - m.live) * (1 - Math.exp(-dt * 6))
      m.g.position.set(m.pos.x, 0, m.pos.z)
      m.ring.scale.setScalar((1 - m.live * 0.6) * (1 + Math.sin(m.t * 2.4) * 0.06))
      m.tip.visible = m.live > 0.05 && !at.k
      m.tip.scale.setScalar(m.live)
      m.tip.position.y = 0.12 + Math.sin(m.t * 3) * 0.05
      m.tip.rotation.y += dt * 0.9
      const kind = at.k && STATIONS[at.k] ? at.k : null
      m.plot.visible = !!kind
      if (kind) {
        const [w, d] = STATIONS[kind].size
        m.plot.scale.set(at.r & 1 ? d : w, 1.1, at.r & 1 ? w : d)
      }
      if (m.kind !== kind) {
        m.kind = kind
        m.text.lastChild.textContent = kind ? STATIONS[kind].name : ''
      }
    }
  }
  for (const [pid, m] of M) {
    if (want.has(pid)) continue
    base.scene.remove(m.g)
    m.g.traverse((o) => o.material?.dispose())
    m.label.remove()
    M.delete(pid)
  }
}
