// The game on a phone: the tab bar's More sheet, sheets that follow a finger,
// holding for what a mouse learns by hovering, and keeping the screen awake.
// How it is laid out is in phone.css; what the screen is, in core/touch.js.
import { S, NET, isUnlocked } from '../game/state.js'
import { h } from '../core/util.js'
import { screenIs, buzz } from '../core/touch.js'
import { sfx } from '../core/audio.js'
import { view } from '../render/view.js'
import { icon } from './icons.js'
import { volumeControl } from './volume.js'
import { canFullscreen, isFullscreen, toggleFullscreen } from './fullscreen.js'

// the four that keep a tab of their own; the rest live under More
export const TABS = ['build', 'crew', 'map', 'camp']

// ---------------------------------------------------------------- More
let install = null // Android's offer to put the game on the home screen
export function moreButton(ui) {
  return h('button.navbtn.navmore', { 'data-more': '1', onclick: () => (sfx('click'), ui.panelKey === 'more' ? ui.closePanel() : ui.openPanel('more', () => renderMore(ui))) }, h('i', { html: icon('menu') }), h('span', 'More'))
}
function renderMore(ui) {
  const g = ui.game
  const tile = (ic, label, fn, cls = '') => h('button.mtile' + cls, { onclick: () => (sfx('click'), fn()) }, h('i', { html: icon(ic) }), h('span', label))
  // whatever the first days have revealed so far, in the bar's own order
  const pages = [...ui.nav.querySelectorAll('[data-nav]')]
    .filter((b) => !b.hidden && !TABS.includes(b.dataset.nav) && b.dataset.nav !== 'walk')
    .map((b) => {
      const el = tile('menu', b.querySelector('span')?.textContent || b.dataset.nav, () => ui.navClick(b.dataset.nav), (b.classList.contains('badge') ? '.badge' : '') + (b.classList.contains('coach') || b.classList.contains('fresh') ? '.coach' : ''))
      el.firstChild.innerHTML = b.querySelector('i')?.innerHTML || ''
      return el
    })
  const walk = ui.nav.querySelector('[data-nav=walk]')
  const work = [
    walk && !walk.hidden ? tile('eye', 'Walk the camp', () => (ui.closePanel(), g.toggleFirstPerson())) : null,
    S.stations.length > 5 ? tile('select', 'Select several', () => g.base.startSelectTool()) : null,
    isUnlocked('belt', 1) ? tile('copy', 'Copy a line', () => (ui.closePanel(), g.base.startCopyTool())) : null,
    tile('search', 'Find', () => ui.openPalette()),
    tile('bell', 'Alerts', () => ui.openAlerts()),
    NET.role === 'solo' && !S.weekly ? tile('people', 'Play with friends', () => ui.openInvite()) : null,
  ].filter(Boolean)
  const app = [
    tile('gear', 'Settings', () => (ui.closePanel(), ui.openSettings())),
    tile('book', 'Manual', () => (ui.closePanel(), ui.openManual())),
    canFullscreen() && !screenIs.app ? tile(isFullscreen() ? 'unfullscreen' : 'fullscreen', isFullscreen() ? 'Leave full screen' : 'Full screen', () => toggleFullscreen(ui).then(() => ui.panelKey === 'more' && ui.refreshPanel(true))) : null,
    install ? tile('gate', 'Install', () => install?.prompt?.().finally?.(() => (install = null))) : null,
    tile('menu', 'Menu', () => (ui.closePanel(), ui.openMenu())),
  ].filter(Boolean)
  const grid = (list) => h('div.mtiles', list)
  return ui.frame(
    'More',
    '',
    [
      pages.length ? grid(pages) : null,
      h('h4', 'Tools'),
      grid(work),
      h('h4', 'Game'),
      grid(app),
      h('div.mvol', volumeControl(g, { wide: true })),
      screenIs.ios && !screenIs.app && /^https?:/.test(location.protocol) && window.top === window ? h('p.note', 'To play without the browser bars: Share, then Add to Home Screen.') : null,
    ],
    { icon: 'menu' },
  )
}

// ---------------------------------------------------------------- room for the sheet
// With a sheet over part of the screen, the middle of the view moves to the
// middle of what can still be seen.
export function shiftView(ui) {
  const R = view.rig
  if (!R) return
  let x = 0
  let y = 0
  if (screenIs.phone && !view.fp?.active) {
    const W = window.innerWidth
    const H = window.innerHeight
    const placing = !ui.placebar.hidden
    for (const el of [ui.panel, ui.dock, ui.root.querySelector('.mplan')]) {
      if (!el || el.hidden || (el === ui.dock && placing)) continue
      if (screenIs.side) {
        if (el === ui.dock) y = Math.max(y, el.offsetHeight / H / 2)
        else if (!el.classList.contains('low')) x = Math.max(x, Math.min(0.3, el.offsetWidth / W / 2))
      } else y = Math.max(y, Math.min(0.32, el.offsetHeight / H / 2))
    }
  }
  R.shiftX = x
  R.shiftY = y
}

// ---------------------------------------------------------------- fingers on the interface
let fingers = 0
let lastFinger = -1e9
// Redrawing a panel under a finger would stop its scroll dead.
export const handsOn = () => screenIs.touch && (fingers > 0 || performance.now() - lastFinger < 1200)

export function initPhone(game) {
  const hud = document.getElementById('hud')
  const getUi = () => game.ui
  let hold = null
  let quiet = 0 // no click follows a hold
  const drop = () => {
    clearTimeout(hold?.t)
    hold = null
  }
  hud.addEventListener('scroll', () => (lastFinger = performance.now()), { capture: true, passive: true })
  document.addEventListener(
    'pointerdown',
    (e) => {
      if (e.pointerType !== 'touch') return
      fingers++
      lastFinger = performance.now()
      getUi()?.dropTip?.()
      drop()
      quiet = 0 // a new touch is a new intention, however soon it comes
      if (!hud.contains(e.target)) return
      const el = e.target.closest?.('[data-tip], .scard')
      if (!el || e.target.closest('input, select')) return
      const { clientX: x, clientY: y } = e
      hold = {
        x,
        y,
        t: setTimeout(() => {
          hold = null
          if (!el.isConnected) return
          const ev = new CustomEvent('hold', { bubbles: true, cancelable: true })
          const free = el.dispatchEvent(ev)
          const tip = el.getAttribute('data-tip')
          if (free && !tip) return
          quiet = performance.now()
          buzz(12)
          if (free) getUi()?.touchTip?.(tip, el.getBoundingClientRect())
        }, 430),
      }
    },
    { capture: true, passive: true },
  )
  document.addEventListener('pointermove', (e) => hold && Math.hypot(e.clientX - hold.x, e.clientY - hold.y) > 9 && drop(), { capture: true, passive: true })
  const up = (e) => {
    if (e.pointerType !== 'touch') return
    fingers = Math.max(0, fingers - 1)
    lastFinger = performance.now()
    drop()
    if (quiet) quiet = performance.now()
    getUi()?.fadeTip?.()
  }
  document.addEventListener('pointerup', up, { capture: true, passive: true })
  document.addEventListener('pointercancel', up, { capture: true, passive: true })
  document.addEventListener(
    'click',
    (e) => {
      if (!quiet) return
      const held = performance.now() - quiet < 350
      quiet = 0
      if (!held) return
      e.preventDefault()
      e.stopPropagation()
    },
    true,
  )
  dragSheets(game, hud)
  // iOS zooms the page on a double tap or a pinch over the interface
  document.addEventListener('gesturestart', (e) => e.preventDefault())
  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault()
    install = e
  })
  window.addEventListener('appinstalled', () => (install = null))
  keepAwake(game)
}

// A sheet's header is its handle: pull it down to put it away, up for the
// whole screen.
function dragSheets(game, hud) {
  let d = null
  hud.addEventListener('pointerdown', (e) => {
    if (!screenIs.phone || screenIs.side || e.target.closest('button, input, select')) return
    const head = e.target.closest('.phead, .dgrip')
    const el = head?.closest('.panel, .dock')
    if (!el) return
    d = { el, id: e.pointerId, y: e.clientY, dy: 0, h: el.offsetHeight, t: performance.now() }
    try {
      head.setPointerCapture(e.pointerId)
    } catch {}
  })
  hud.addEventListener('pointermove', (e) => {
    if (d?.id !== e.pointerId) return
    d.dy = e.clientY - d.y
    d.el.style.transition = 'none'
    d.el.style.animation = 'none'
    d.el.style.transform = `translateY(${d.dy > 0 ? d.dy : d.dy * 0.25}px)`
  })
  const done = (e) => {
    if (d?.id !== e.pointerId) return
    const { el, dy, h: hh, t } = d
    d = null
    el.style.transition = 'transform 0.18s ease-out'
    el.style.transform = ''
    setTimeout(() => (el.style.transition = ''), 200)
    if (e.type === 'pointercancel') return
    const quick = Math.abs(dy) / Math.max(1, performance.now() - t) > 0.5
    const map = el.classList.contains('mplan')
    const tap = Math.abs(dy) < 8
    if (tap && !map) return
    if (tap ? el.classList.contains('low') : dy < (quick ? -20 : -50)) {
      if (el.classList.contains('low')) el.classList.remove('low')
      else el.classList.add('tall')
    } else if (tap || dy > (quick ? 24 : Math.min(120, hh * 0.3))) {
      if (el.classList.contains('tall')) el.classList.remove('tall')
      else if (map) el.classList.add('low')
      else if (el === game.ui?.dock) game.ui.toggleBuild(false)
      else game.ui?.closePanel()
      sfx('click')
    }
    game.ui?.coverLabels()
  }
  hud.addEventListener('pointerup', done)
  hud.addEventListener('pointercancel', done)
}

// ---------------------------------------------------------------- the screen stays on
// Watching a camp work means minutes without a touch.
function keepAwake(game) {
  let lock = null
  const want = async () => {
    if (!screenIs.touch || lock || document.hidden || !game.running) return
    try {
      lock = await navigator.wakeLock?.request('screen')
      lock?.addEventListener('release', () => (lock = null))
    } catch {
      lock = null
    }
  }
  document.addEventListener('visibilitychange', want)
  document.addEventListener('pointerup', want, { passive: true })
}
