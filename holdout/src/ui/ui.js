// The interface: top bar (time, horde timer, resources, power, morale, crew,
// speed), the left nav, a right-hand detail drawer, the bottom build dock,
// toasts, tooltips, modals, the raid HUD and reports.
import { revealNav } from './firstday.js'
import { RES, TOP_BAR, STATIONS, STATION_CATS, AMMO_KEYS, FENCE, EXPANSIONS, HORDES, OCCUPATIONS, SEC_PER_HOUR, GAME_MIN_PER_SEC, MILESTONES, SEASON_DAYS, BELTS } from '../game/data.js'
import { campTier, NET, S, day, hour, clockStr, gameDur, capOf, bedCount, buildCost, reqMet, canAfford, countType, maxLevelOf, expansionAvailable, expansionCost, fenceUpgradeCost, getS, survivorStats, unlockedBy, msDone, isUnlocked, season, seasonDay, year } from '../game/state.js'
import { raidIntel, campFlow, power, moraleFactors } from '../game/economy.js'
import { bossModal, eventModal, bindBossUi } from './bossui.js'
import { eventNow } from '../game/worldevents.js'
import { WEATHER } from '../render/sky.js'
import { sfx } from '../core/audio.js'
import { bus, h, fmt, fmtTime, clamp } from '../core/util.js'
import { screenIs, byHand, words, buzz } from '../core/touch.js'
import { icon } from './icons.js'
import { costList, resIcon, bar, plural, esc } from './common.js'
import { planCost, planLocked, planName, savePlan, dropPlan, PLAN_MAX } from '../game/blueprint.js'
import { view } from '../render/view.js'

const resChipSigned = (k, v) => h('span.ci', { style: { '--c': RES[k].color } }, h('i.ic', { html: resIcon(k) }), `${v > 0 ? '+' : '−'}${fmt(Math.abs(v))}`)
import { renderStation, renderBelt } from './stationpanel.js'
import { renderSurvivor, renderCrew, renderItems, setItemFilter } from './crewpanel.js'
import { renderFlow } from './flowchart.js'
import { renderWatch } from './watch.js'
import { openPalette } from './palette.js'
import { renderAlerts, tickAlerts } from './alerts.js'
import { renderMulti } from './multipanel.js'
import { cycleProblem } from './brief.js'
import { renderProgress } from './progresspanel.js'
import { manualModal } from './manual.js'
import { motorPool } from './motorpool.js'
import { renderJournal, setJournalTab, journalTab } from './journal.js'
import { storyBadge } from '../game/story.js'
import { renderBrief } from './brief.js'
import { renderPlayers, feedChat, netChip, updateNetChip, inviteModal, shareModal, netBanner } from './netui.js'
import { volumeControl } from './volume.js'
import { callName, fullName } from '../game/deeds.js'
import { fullscreenButton } from './fullscreen.js'
import { playEnding } from './ending.js'
import { renderRecords } from './records.js'
import { medalBanner, tierBanner, hordeBanner } from './medal.js'
import { renderRivals } from './rivalpanel.js'
import { photoModal } from './share.js'
import { feedbackModal } from './feedback.js'
import { legacyView, legacyTab, campPage, moveOnCard, whyStay } from './legacy.js'
import { MIN_DAYS } from '../game/legacyrules.js'
import { moreButton, shiftView, handsOn, TABS } from './phone.js'
import { cityVictoryModal, victoryModal, renderMarket, renderFence, renderExpansion, renderProduction, renderPower, renderMorale, renderSettings, recruitModal, happeningModal, raidReportModal, missionReportModal, gameOverModal, menuModal, hordeInfo } from './camppanels.js'
import { hordeRow, hordeHead, updateHorde, streakPop } from './hordeui.js'
import { watchTrades } from './lockerui.js'
import { weekChip, updateWeekChip, renderWeekly } from './weekly.js'

const NAV = [
  { id: 'build', label: 'Build', key: 'B', icon: 'build', primary: true },
  { id: 'crew', label: 'Crew', key: 'C', icon: 'people' },
  { id: 'items', label: 'Items', key: 'I', icon: 'items' },
  { id: 'trade', label: 'Trade', key: 'T', icon: 'market' },
  { id: 'camp', label: 'Camp', key: 'P', icon: 'production' },
  { id: 'map', label: 'Map', key: 'M', icon: 'map' },
  { id: 'progress', label: 'Progress', key: 'G', icon: 'goals' },
  { id: 'journal', label: 'Journal', key: 'J', icon: 'book' },
]

// A top-bar number that rolls to its new value, the chip flashing green for
// a gain and red for a loss, so a haul landing or a meal eaten is felt.
function tickCounter(el, v) {
  const b = el.querySelector('b')
  const prev = el._v
  el._v = v
  if (prev == null || Math.abs(v - prev) < 1) {
    if (!el._rolling) b.textContent = fmt(v)
    return
  }
  if (Math.abs(v - prev) >= 2) {
    el.classList.remove('gain', 'loss')
    void el.offsetWidth
    el.classList.add(v > prev ? 'gain' : 'loss')
    clearTimeout(el._flashT)
    el._flashT = setTimeout(() => el.classList.remove('gain', 'loss'), 800)
  }
  const from = el._rolling ? el._shown ?? prev : prev
  const t0 = performance.now()
  el._rolling = true
  const step = () => {
    const k = Math.min(1, (performance.now() - t0) / 450)
    const e = 1 - (1 - k) * (1 - k)
    el._shown = from + (el._v - from) * e
    b.textContent = fmt(el._shown)
    if (k < 1) requestAnimationFrame(step)
    else {
      el._rolling = false
      b.textContent = fmt(el._v)
    }
  }
  requestAnimationFrame(step)
}

// always on the top bar; the rest appear when they start to matter
const CORE_RES = new Set(['food', 'water', 'meds', 'wood', 'scrap', 'ammo'])

// a button that wants pointing out, but sits under More on a phone
const MORE_LIT = TABS.reduce((q, t) => q + `:not([data-nav=${t}])`, '[data-nav]:not([hidden])') + ':is(.coach, .fresh)'

export class UI {
  constructor(game) {
    this.game = game
    this.root = document.getElementById('hud')
    this.panelKey = null
    this.panelFn = null
    this.panelT = 0
    this.topT = 0
    this.feedItems = []
    this.buildCat = 'living'
    this.build()
    this.offs = []
    const on = (ev, fn) => this.offs.push(bus.on(ev, fn))
    on('log', (e) => this.feedPush(e))
    on('goal', (g) => this.toast(`Goal complete: ${g.text}`, 'good'))
    on('levelup', (s, sk) => S.raid || this.toast(`${s.first} reached level ${s.skills[sk]}`, 'good'))
    on('perkReady', (s) => this.toast(`${s.first} can choose a perk`, 'good'))
    on('infected', (s) => this.toast(`${s.first} is infected`, 'bad'))
    on('turned', (s) => this.toast(`${s.first} turned. The others had to put them down.`, 'bad'))
    on('season', (Z) => this.toast(`${Z.name} has come`, 'story'))
    on('crafted', (st, r, it) => {
      if (it && it.q >= 2) sfx('rare')
    })
    on('broken', (it) => this.toast('An item broke from wear. Repair it at a bench.', 'bad'))
    on('event', (ev) => this.toast(ev.kind === 'distress' ? 'Radio: a distress call. Check the map.' : 'A supply drop came down. Check the map.', 'story'))
    on('weather', () => (this.topT = 0))
    on('newDay', (d) => this.toast(`Day ${d}`, 'story'))
    bindBossUi(this, on)
    on('medal', (m) => medalBanner(this, m))
    on('dayMade', (d) => {
      if (d.record) this.toast(`Best day yet: the camp made $${fmt(d.total)} of goods (was $${fmt(d.was)})`, 'good', { label: 'Records', fn: () => this.openRecords() })
    })
    this.tierSeen = campTier()
    on('milestone', () => {
      const t = campTier()
      if (t > this.tierSeen) {
        tierBanner(this, t)
        // out of the way: the camp is celebrating
        setTimeout(() => this.closePanel(), 60)
      }
      this.tierSeen = t
    })
  }
  dispose() {
    for (const off of this.offs) off()
    this.root.innerHTML = ''
  }
  get pipe() {
    return this.game.pipe
  }

  // ---------------------------------------------------------------- shell
  build() {
    const R = this.root
    R.innerHTML = ''
    this.top = h('div.topbar')
    this.nav = h(
      'div.nav',
      NAV.map((n) => h('button.navbtn' + (n.primary ? '.primary' : ''), { 'data-nav': n.id, 'data-tip': `${n.label} <kbd>${n.key}</kbd>`, onclick: () => this.navClick(n.id) }, h('i', { html: icon(n.icon) }), h('span', n.label))),
      moreButton(this),
      h('div.navsep'),
      h('button.navbtn.small.fpnav', { 'data-nav': 'walk', 'data-tip': 'Walk the camp as one of your people, in first or third person <kbd>`</kbd> or <kbd>F5</kbd>; <kbd>T</kbd> swaps the camera', onclick: () => this.game.toggleFirstPerson() }, h('i', { html: icon('eye') })),
      h('button.navbtn.small', { 'data-tip': 'Field manual <kbd>F1</kbd>', onclick: () => this.openManual() }, h('span.qm', '?')),
      fullscreenButton(this),
      h('button.navbtn.small', { 'data-tip': 'Menu <kbd>Esc</kbd>', onclick: () => this.openMenu() }, h('i', { html: icon('menu') })),
    )
    this.panel = h('aside.panel', { hidden: true })
    this.dock = h('div.dock', { hidden: true })
    this.feed = h('div.feed')
    this.toasts = h('div.toasts')
    this.tip = h('div.tip', { hidden: true })
    this.placebar = h('div.placebar', { hidden: true })
    this.raidbar = h('div.raidbar', { hidden: true })
    this.modalRoot = h('div.modals')
    this.briefEl = h('div.brief')
    this.briefSig = null
    this.watchEl = h('div.watch', { hidden: true })
    R.append(this.top, this.nav, this.panel, this.briefEl, this.watchEl, this.dock, this.feed, this.toasts, this.placebar, this.raidbar, this.tip, this.modalRoot)
    // delegated tooltips for anything with data-tip
    R.addEventListener('mouseover', (e) => {
      // a finger holds for these instead (phone.js)
      if (screenIs.touch) return
      const t = e.target.closest?.('[data-tip]')
      if (t) {
        this.elTip = t
        this.showTip(t.getAttribute('data-tip'), e.clientX, e.clientY)
      }
    })
    R.addEventListener('mousemove', (e) => {
      if (this.elTip) this.placeTip(e.clientX, e.clientY)
    })
    R.addEventListener('mouseout', (e) => {
      if (this.elTip && !this.elTip.contains(e.relatedTarget)) {
        this.elTip = null
        this.tip.hidden = true
      }
    })
    this.renderTop()
    this.navSeen = null
    revealNav(this)
  }
  showCamp(v) {
    this.top.hidden = !v
    this.nav.hidden = !v
    this.feed.hidden = !v
    this.briefEl.hidden = !v
    this.watchEl.classList.toggle('away', !v)
    if (this.coopEl) this.coopEl.hidden = !v || !this.coopEl.children.length
    if (!v) {
      this.closePanel()
      this.dock.hidden = true
    }
    this.coverLabels()
  }
  navClick(id) {
    sfx('click')
    if (id === 'build') return this.toggleBuild()
    if (id === 'map') return this.game.openMap()
    const fns = { players: () => this.openPlayers(), crew: () => this.openCrew(), items: () => this.openItems(), trade: () => this.openMarket(), camp: () => this.openProduction(), progress: () => this.openProgress(), journal: () => this.openJournal() }
    if (this.panelKey === id) return this.closePanel()
    fns[id]?.()
  }
  onKey(e) {
    if (e.target instanceof HTMLInputElement) return false
    const k = e.key.toLowerCase()
    // the command palette, from the camp or the map
    if ((k === 'k' && (e.ctrlKey || e.metaKey)) || (k === '/' && !this.modalRoot.children.length)) {
      if (this.game.scene === this.game.base || this.game.scene === this.game.map) {
        e.preventDefault?.()
        openPalette(this)
        return true
      }
    }
    if (k === 'f1') {
      e.preventDefault?.()
      this.openManual()
      return true
    }
    if (this.modalRoot.children.length) {
      if (k === 'escape') this.closeModal()
      return true
    }
    if (NET.role !== 'solo' && k === 'enter' && (this.game.scene === this.game.base || this.game.scene === this.game.map)) {
      this.openChat()
      return true
    }
    // camp hotkeys belong to the camp: runs and the city map have their own
    if (S.raid || this.game.scene !== this.game.base) return false
    if (k === 'o' && NET.role !== 'solo') {
      this.navClick('players')
      return true
    }
    const map = { b: 'build', c: 'crew', i: 'items', t: 'trade', p: 'camp', m: 'map', g: 'progress', j: 'journal' }
    if (map[k] && !e.ctrlKey && !e.metaKey && !this.game.base?.placing) {
      this.navClick(map[k])
      return true
    }
    // the camp log lives in the journal
    if (k === 'l' && !e.ctrlKey && !e.metaKey && !this.game.base?.placing) {
      sfx('click')
      if (this.panelKey === 'journal' && journalTab() === 'log') this.closePanel()
      else this.openLog()
      return true
    }
    if (k === 'f' && !this.game.base?.placing) {
      this.openFence()
      return true
    }
    if (k === 'h') {
      this.openHorde()
      return true
    }
    // step the camera through every problem in the brief
    if (k === 'n' && !e.ctrlKey && !e.metaKey && !this.game.base?.placing) {
      cycleProblem(this, e.shiftKey ? -1 : 1)
      return true
    }
    if (k === 'escape') {
      if (this.game.base?.placing || this.game.base?.copyTool) return false
      if (!this.dock.hidden) {
        this.dock.hidden = true
        return true
      }
      if (this.panelKey) {
        this.closePanel()
        return true
      }
      this.openMenu()
      return true
    }
    return false
  }

  // ---------------------------------------------------------------- top bar
  renderTop() {
    const T = this.top
    T.innerHTML = ''
    const w = S.weather?.type || 'clear'
    const night = hour() >= 20.5 || hour() < 5.5
    this.clockEl = h('b')
    this.dayEl = h('span')
    this.seasonEl = h('span.season')
    const wIcon = w === 'rain' ? 'rain' : w === 'snow' ? 'snow' : w === 'fog' ? 'fog' : w === 'overcast' || w === 'hazy' ? 'cloud' : night ? 'moon' : 'sun'
    this.hordeBtn = h('button.horde', { onclick: () => this.openHorde(), 'data-tip': 'Horde intel <kbd>H</kbd>' }, h('i.ic', { html: icon('horde') }), h('div', h('small'), h('b')))
    this.resEls = {}
    const chips = h(
      'div.res',
      [...TOP_BAR.filter((k) => k !== 'cash'), 'ammo', 'cash'].map((k) => {
        const el = h('button.rchip', { onclick: () => this.openFlow(k === 'ammo' ? 'pammo' : k), 'data-tip': `${k === 'ammo' ? 'Ammunition' : RES[k].name}: click for where it comes from and goes`, style: { '--c': k === 'ammo' ? RES.pammo.color : RES[k].color } }, h('i.ic', { html: k === 'ammo' ? icon('ammo') : resIcon(k) }), h('b'), h('i.fill'), h('em.rate'))
        el.addEventListener('mouseenter', () => (this.hoverRes = k))
        el.addEventListener('mouseleave', () => (this.hoverRes = null))
        this.resEls[k] = el
        return el
      }),
    )
    this.pwEl = h('button.rchip.pw', { onclick: () => this.openPower() }, h('i.ic', { html: icon('bolt') }), h('b'))
    this.morEl = h('button.rchip.mor', { onclick: () => this.openMorale() }, h('i.ic', { html: icon('morale') }), h('b'))
    this.popEl = h('button.rchip.pop', { onclick: () => this.openCrew() }, h('i.ic', { html: icon('people') }), h('b'))
    const speeds = [
      [0, icon('pause'), 'Pause <kbd>Space</kbd>'],
      [1, '1×', 'Normal speed <kbd>1</kbd>'],
      [2, '2×', 'Fast <kbd>2</kbd>'],
      [4, '4×', 'Fastest <kbd>3</kbd>'],
    ]
    this.speedEl = h(
      'div.speed' + (NET.role === 'client' && !this.game.net?.canPace() ? '.locked' : ''),
      speeds.map(([v, label, tip]) => h('button', { 'data-v': v, 'data-tip': tip, html: label, onclick: () => this.game.setSpeed(v) })),
      NET.role !== 'client' ? h('button.skip', { 'data-v': 'skip', 'data-tip': '<b>Skip ahead</b> <kbd>4</kbd>Runs the camp fast until the build is done, or to dawn (or dusk). Stops early for anything that needs you.', html: icon('speed') + icon('speed'), onclick: () => this.game.skipAhead() }) : null,
    )
    T.append(
      h('div.brand', h('div.logo', 'HOLDOUT'), h('div.clock', h('i.ic', { html: icon(wIcon), 'data-tip': WEATHER[w]?.name || w }), this.dayEl, this.seasonEl, this.clockEl)),
      this.hordeBtn,
      chips,
      h('div.meters', this.pwEl, this.morEl, this.popEl, NET.role !== 'solo' ? (this.netEl ??= netChip(this)) : null, S.weekly ? (this.weekEl ??= weekChip(this)) : null),
      volumeControl(this.game),
      this.speedEl,
    )
    this.weatherShown = w
    this.updateTop()
  }
  updateTop() {
    if (!S) return
    if ((S.weather?.type || 'clear') !== this.weatherShown) return this.renderTop()
    this.dayEl.textContent = `Day ${day()}`
    if (S.weekly) updateWeekChip(this.weekEl)
    const Z = season()
    if (this.seasonEl.textContent !== Z.name) {
      this.seasonEl.textContent = Z.name
      this.seasonEl.style.setProperty('--c', Z.color)
    }
    this.seasonEl.setAttribute('data-tip', `<b>${Z.name}, year ${year()}</b>Day ${seasonDay()} of ${SEASON_DAYS}. ${Z.desc}${S.cold ? '<br><span class="bad">Out of wood and fuel: the camp is freezing.</span>' : ''}`)
    this.seasonEl.classList.toggle('cold', !!S.cold)
    this.clockEl.textContent = clockStr()
    const flow = this.flowCache || {}
    // day one shows what day one is about; metal, parts, fuel and cash join
    // the bar once they matter (a run brings them home, a station uses them,
    // or the camp is a few days old), and stay
    S.reveal ??= {}
    const later = day() >= 3 || (S.stats?.runs || 0) > 0
    for (const [k, el] of Object.entries(this.resEls)) {
      if (!CORE_RES.has(k) && !S.reveal[k] && (later || flow[k])) S.reveal[k] = true
      el.hidden = !CORE_RES.has(k) && !S.reveal[k]
      if (el.hidden) continue
      let v
      let cap
      let rate
      if (k === 'ammo') {
        v = AMMO_KEYS.reduce((a, x) => a + S.res[x], 0)
        cap = AMMO_KEYS.reduce((a, x) => a + capOf(x), 0)
        rate = AMMO_KEYS.reduce((a, x) => a + (flow[x] || 0), 0)
      } else {
        v = S.res[k]
        cap = capOf(k)
        rate = flow[k] || 0
      }
      tickCounter(el, v)
      const f = el.querySelector('.fill')
      if (cap !== Infinity) f.style.width = `${clamp(v / cap, 0, 1) * 100}%`
      else f.style.width = '0'
      el.classList.toggle('full', cap !== Infinity && v >= cap - 0.5)
      el.classList.toggle('empty', (k === 'food' || k === 'water') && v < 1)
      el.classList.toggle('low', (k === 'food' || k === 'water') && v >= 1 && rate < 0 && v / -rate < 1)
      const re = el.querySelector('.rate')
      const r = Math.round(rate)
      re.textContent = r ? (r > 0 ? '+' : '') + r : ''
      re.className = 'rate' + (r > 0 ? ' up' : r < 0 ? ' down' : '')
      el.setAttribute('data-tip', this.resTip(k, v, cap, rate))
    }
    const p = power()
    if (!S.reveal.power && (p.supply > 0 || p.demand > 0)) S.reveal.power = true
    this.pwEl.hidden = !S.reveal.power
    this.pwEl.querySelector('b').textContent = `${fmt(p.used)}/${fmt(p.supply)}`
    this.pwEl.classList.toggle('short', p.demand > p.supply + 0.01)
    this.pwEl.setAttribute('data-tip', `<b>Power</b>${p.supply ? `${p.supply} available, ${p.demand} wanted.` : 'No power. Build a Generator or Solar Array.'}`)
    const m = Math.round(S.morale)
    this.morEl.querySelector('b').textContent = m
    this.morEl.className = 'rchip mor' + (m < 25 ? ' bad' : m >= 65 ? ' good' : '')
    this.morEl.setAttribute('data-tip', `<b>Morale ${m}</b>${m < 25 ? 'Dangerously low: people work slower and may leave.' : m >= 65 ? 'High spirits: everyone works faster.' : 'Steady.'}`)
    const beds = bedCount()
    this.popEl.querySelector('b').textContent = `${S.survivors.length}/${beds}`
    this.popEl.setAttribute('data-tip', `<b>${plural(S.survivors.length, 'survivor')}</b>${beds} beds. Build or upgrade Bunkhouses to take in more.`)
    for (const b of this.speedEl.children) b.classList.toggle('on', b.dataset.v === 'skip' ? !!this.game.skip : !this.game.skip && +b.dataset.v === (S.speed ?? 1))
    this.updateHorde()
  }
  resTip(k, v, cap, rate) {
    if (k === 'ammo') return `<b>Ammunition</b>${AMMO_KEYS.map((a) => `${RES[a].name}: ${fmt(S.res[a])}`).join('<br>')}<br><em>${rate >= 0 ? '+' : ''}${Math.round(rate)} a day</em>`
    const R = RES[k]
    const days = rate < 0 && v > 0 ? ` · lasts ${(v / -rate).toFixed(1)} days` : ''
    return `<b>${R.name}</b>${fmt(v)}${cap !== Infinity ? ` / ${fmt(cap)}` : ''}<br><em>${rate >= 0 ? '+' : ''}${Math.round(rate)} a day${days}</em><br><small>${R.desc}</small>`
  }
  updateHorde() {
    const I = raidIntel()
    const el = this.hordeBtn
    if (S.raid) {
      el.className = 'horde now' + (S.raid.blood ? ' blood' : '')
      el.querySelector('small').textContent = S.raid.blood ? 'Blood Moon' : 'Under attack'
      el.querySelector('b').textContent = `${S.raid.count - S.raid.killed} left`
      return
    }
    if (!I) return
    const mins = I.in
    el.className = 'horde' + (mins < 60 ? ' urgent imminent' : mins < 180 ? ' urgent' : '') + (I.blood ? ' blood' : '')
    el.querySelector('small').textContent = I.known ? `${I.name} · ${I.count}` : I.blood ? 'Blood Moon rising' : 'Horde incoming'
    el.querySelector('b').textContent = gameDur(mins)
  }
  openBoss() {
    const close = this.modal(bossModal(this), {})
    return close
  }
  openEvent() {
    const e = eventNow()
    if (!e || document.querySelector('.evm')) return
    let box = null
    let close = null
    box = eventModal(this, e, () => close?.())
    close = this.modal(box, { onClose: () => box._stop() })
  }
  openHorde() {
    this.openPanel('horde', () => hordeInfo(this), { live: true })
  }

  // ---------------------------------------------------------------- tooltips
  showTip(html, x, y) {
    if (!html) {
      this.tip.hidden = true
      return
    }
    this.tip.innerHTML = words(html)
    this.tip.hidden = false
    clearTimeout(this.tipT)
    this.placeTip(x, y)
  }
  placeTip(x, y) {
    const t = this.tip
    const w = t.offsetWidth
    const hh = t.offsetHeight
    let tx = x + 16
    let ty = y + 18
    if (tx + w > window.innerWidth - 8) tx = x - w - 12
    if (ty + hh > window.innerHeight - 8) ty = y - hh - 12
    t.style.transform = `translate(${Math.max(6, tx)}px, ${Math.max(6, ty)}px)`
  }
  // Held under a finger: the tip goes above it, where the hand is not.
  touchTip(html, r) {
    this.showTip(html, 0, 0)
    const t = this.tip
    const w = t.offsetWidth
    const hh = t.offsetHeight
    const x = clamp(r.left + r.width / 2 - w / 2, 8, Math.max(8, window.innerWidth - w - 8))
    const y = r.top - hh - 12 > 8 ? r.top - hh - 12 : Math.min(window.innerHeight - hh - 8, r.bottom + 12)
    t.style.transform = `translate(${x}px, ${y}px)`
  }
  // It stays long enough to read once the finger has gone.
  fadeTip() {
    if (this.tip.hidden) return
    clearTimeout(this.tipT)
    this.tipT = setTimeout(() => (this.tip.hidden = true), 1200 + Math.min(4000, this.tip.textContent.length * 28))
  }
  dropTip() {
    clearTimeout(this.tipT)
    this.tip.hidden = true
  }
  hoverTip(html, x, y) {
    if (this.elTip) return
    this.showTip(html, x, y)
  }

  // ---------------------------------------------------------------- feed & toasts
  feedPush(e) {
    if (!e.text) return
    const el = h('div.fe.' + (e.kind || 'plain'), h('span.t', clockStr()), h('span', e.text))
    this.feed.prepend(el)
    while (this.feed.children.length > 6) this.feed.lastChild.remove()
    setTimeout(() => el.classList.add('old'), 9000)
    setTimeout(() => el.remove(), 20000)
  }
  toast(msg, kind = '', act = null) {
    const el = h('div.toast' + (kind ? '.' + kind : ''), msg, act ? h('button.tact', { onclick: () => (el.remove(), act.fn()) }, act.label) : null)
    this.toasts.append(el)
    while (this.toasts.children.length > 4) this.toasts.firstChild.remove()
    const life = act ? 8000 : 3200
    setTimeout(() => el.classList.add('out'), life)
    setTimeout(() => el.remove(), life + 500)
  }

  // ---------------------------------------------------------------- drawer panel
  openPanel(key, fn, { live = false, wide = false, xwide = false } = {}) {
    this.panelKey = key
    this.panelFn = fn
    this.panelLive = live
    this.panel.hidden = false
    this.panel.classList.toggle('wide', !!wide)
    this.panel.classList.toggle('xwide', !!xwide)
    this.panel.classList.remove('tall')
    if (screenIs.phone && !this.dock.hidden) this.toggleBuild(false)
    for (const b of this.nav.querySelectorAll('[data-nav]')) b.classList.toggle('on', b.dataset.nav === key)
    this.nav.querySelector('.navmore').classList.toggle('on', !TABS.includes(key) && (key === 'more' || !!this.nav.querySelector(`[data-nav="${key}"]`)))
    this.refreshPanel(true)
    this.coverLabels()
  }
  refreshPanel(force = false) {
    if (!this.panelFn) return
    const scroll = this.panel.querySelector('.pbody')?.scrollTop || 0
    const content = this.panelFn()
    if (!content) return this.closePanel()
    // a live panel that would look the same keeps its DOM: no relayout, and
    // hover and focus stay where they were
    const html = content.outerHTML
    if (!force && html === this.panelHTML) return
    this.panelHTML = html
    this.panel.innerHTML = ''
    this.panel.append(content)
    const body = this.panel.querySelector('.pbody')
    if (body && !force) body.scrollTop = scroll
  }
  closePanel() {
    this.panelKey = null
    this.panelFn = null
    this.panel.hidden = true
    this.panel.innerHTML = ''
    for (const b of this.nav.querySelectorAll('[data-nav], .navmore')) b.classList.remove('on')
    this.coverLabels()
    if (this.game.base) {
      this.game.base.select(null)
      this.game.base.selectedPerson = null
    }
  }
  // Standard drawer layout: header (title, subtitle, close) + scrolling body.
  frame(title, sub, body, { icon: ic = null, extra = null, tabs = null } = {}) {
    return h(
      'div.pframe',
      h('header.phead', ic ? h('i.pic', { html: icon(ic) }) : null, h('div.ptitle', h('h2', title), sub ? h('div.psub', sub) : null), extra, h('button.x', { onclick: () => this.closePanel(), 'data-tip': 'Close <kbd>Esc</kbd>', html: icon('close') })),
      tabs,
      h('div.pbody', body),
    )
  }

  // ---------------------------------------------------------------- routing
  openStation(id) {
    const st = S.stations.find((s) => s.id === id)
    if (!st) return
    this.game.base?.select(id)
    this.openPanel('station:' + id, () => renderStation(this, id), { live: true })
  }
  // A belt's own panel: what it carries, how fast, what holds it back.
  openBelt(l, tile = null) {
    if (!l) return
    this.game.base?.select(null)
    this.beltSel = { id: l.id, tile }
    this.openPanel('belt', () => renderBelt(this, this.beltSel), { live: true })
  }
  openSurvivor(id) {
    if (this.game.base) this.game.base.selectedPerson = id
    this.openPanel('survivor:' + id, () => renderSurvivor(this, id), { live: true })
  }
  openCrew() {
    this.openPanel('crew', () => renderCrew(this), { live: true, wide: true })
  }
  openItems(filter = null) {
    if (filter) setItemFilter(filter)
    this.openPanel('items', () => renderItems(this), { wide: true })
  }
  openMarket() {
    this.openPanel('trade', () => renderMarket(this), { wide: true })
  }
  openProgress() {
    this.openPanel('progress', () => renderProgress(this), { wide: true, live: true })
  }
  openLog() {
    setJournalTab('log')
    this.openPanel('journal', () => renderJournal(this), { live: true, wide: true })
  }
  openFence() {
    this.openPanel('fence', () => renderFence(this), { live: true })
  }
  openExpansion(id) {
    this.openPanel('exp:' + id, () => renderExpansion(this, id), { live: true })
  }
  // One resource: where it is made and where it goes, as a diagram.
  openFlow(k) {
    this.openPanel('flow:' + k, () => renderFlow(this, k), { live: true, wide: true })
  }
  openPalette() {
    if (this.game.scene === this.game.base || this.game.scene === this.game.map) openPalette(this)
  }
  openAlerts() {
    this.openPanel('alerts', () => renderAlerts(this), { live: true })
  }
  openMulti() {
    this.openPanel('multi', () => renderMulti(this), { live: true })
  }
  updateWatch() {
    renderWatch(this, this.watchEl)
  }
  openProduction() {
    this.openPanel('camp', () => renderProduction(this), { live: true, wide: true, xwide: true })
  }
  openPower() {
    this.openPanel('power', () => renderPower(this), { live: true })
  }
  openMorale() {
    this.openPanel('morale', () => renderMorale(this), { live: true })
  }
  // this camp's numbers, every camp's bests, achievements (ui/records.js)
  openRecords() {
    this.openPanel('records', () => renderRecords(this), { live: true })
  }
  openWeekly() {
    this.openPanel('weekly', () => renderWeekly(this), { live: true })
  }
  openSettings() {
    this.modal(renderSettings(this), { small: true })
  }
  // ---------------------------------------------------------------- multiplayer
  // a picture of the camp to show people (ui/share.js)
  openPhoto({ line, keep = false } = {}) {
    if (!keep) this.closeModal()
    return photoModal(this, { line })
  }
  // what this camp is worth, and what the ones before it taught
  openLegacy() {
    this.closeModal()
    legacyTab('camp')
    this.modal(legacyView({ camp: () => campPage(this) }), {})
  }
  openMoveOn() {
    const no = whyStay(this.game)
    if (no) return this.toast(no, 'bad')
    this.closeModal()
    let close
    const v = moveOnCard(this.game, { back: () => close() })
    close = this.modal(h('div.lgmodal', v.head, v.body), { small: day() < MIN_DAYS, actions: v.foot })
  }
  openFeedback() {
    this.closeModal()
    this.modal(feedbackModal(this), { small: true })
  }
  // solo: open the gates; with friends: the link to send
  openInvite() {
    this.closeModal()
    if (NET.role !== 'solo') return this.modal(inviteModal(this), { small: true })
    const no = this.game.shareWhyNot()
    if (no) return this.toast(no, 'bad')
    this.modal(shareModal(this), { small: true })
  }
  netReady() {
    this.renderTop()
    if (this.nav.querySelector('[data-nav=players]')) return
    const b = h('button.navbtn', { 'data-nav': 'players', 'data-tip': 'Players <kbd>O</kbd>', onclick: () => this.navClick('players') }, h('i', { html: icon('people') }), h('span', 'Players'))
    this.nav.querySelector('.navsep').before(b)
    this.chatIn = h('input.inp', { placeholder: 'Say something… (Enter to send, Esc to close)', maxLength: 240 })
    this.chatbar = h('div.chatbar', { hidden: true }, this.chatIn)
    this.chatIn.addEventListener('keydown', (e) => {
      e.stopPropagation()
      if (e.key === 'Enter') {
        const t = this.chatIn.value.trim()
        if (t) this.game.net?.say(NET.pid, t)
        this.closeChat()
      } else if (e.key === 'Escape') this.closeChat()
    })
    this.chatIn.addEventListener('blur', () => setTimeout(() => this.closeChat(), 100))
    this.root.append(this.chatbar)
    this.renderTop()
    for (const m of (this.game.net?.chat || []).slice(-4)) feedChat(this.feed, m)
    this.coopChanged()
  }
  // Invitations to friends' runs, and the run you joined, at the bottom right.
  coopChanged() {
    const coop = this.game.coop
    if (!coop) return
    if (!this.coopEl) {
      this.coopEl = h('div.coopcards')
      this.root.append(this.coopEl)
    }
    const cards = []
    for (const run of coop.runs.values()) {
      if (run.leader === NET.pid) continue
      const P = S.mp.players[run.leader]
      const joined = coop.joined === run.id
      const going = Object.entries(run.roster)
        .map(([pid, ids]) => `${pid === NET.pid ? 'you' : S.mp.players[pid]?.name || '?'}: ${ids.map((id) => S.survivors.find((x) => x.id === id)?.first).filter(Boolean).join(', ')}`)
        .join(' · ')
      cards.push(
        h(
          'div.coopinv' + (joined ? '.joined' : ''),
          { style: { '--c': P?.color || '#888' } },
          h('div.ci-head', h('i', { html: icon('people') }), h('b', `${P?.name || 'Someone'} → ${run.locName}`), h('small', `L${run.level}`), h('button.x', { onclick: () => coop.dismiss(run.id), html: icon('close'), 'data-tip': 'Not this time' })),
          h('small.ci-going', going),
          joined
            ? h('div.ci-row', h('span.good', 'You are going. Waiting for them to set out.'), h('button.btn.small.ghost', { onclick: () => coop.leave(run.id) }, 'Leave'))
            : h('div.ci-row', h('span.dim', 'Bring survivors you lead.'), h('button.btn.small.go', { onclick: () => this.coopPick(run) }, 'Join')),
        ),
      )
    }
    this.coopEl.replaceChildren(...cards)
    this.coopEl.hidden = !cards.length || this.top.hidden
  }
  coopPick(run) {
    const coop = this.game.coop
    const av = coop.available()
    const room = Math.min(4, 6 - coop.total(run))
    const pick = new Set()
    let close
    const body = h('div.picklist')
    const draw = () => {
      body.replaceChildren(
        ...av.map((s) =>
          h(
            'button.pickrow' + (pick.has(s.id) ? '.on' : ''),
            { onclick: () => (pick.has(s.id) ? pick.delete(s.id) : pick.size < room && pick.add(s.id), sfx('click'), draw()) },
            h('img.por', { src: this.game.portrait(s) }),
            h('div.pr-main', h('b', s.name), h('span', `${OCCUPATIONS[s.occ].name} · ${survivorStats(s).weapon.name}`)),
            h('div.pr-job', pick.has(s.id) ? 'Going' : ''),
          ),
        ),
      )
    }
    draw()
    close = this.modal(
      h('div', h('h2', `Join the run to ${run.locName}`), h('p.note', av.length ? `Pick up to ${room} of the survivors you lead.` : 'You have nobody free to send: injured, sick and busy survivors stay home.'), body),
      {
        actions: [
          h('button.btn.ghost', { onclick: () => close() }, 'Cancel'),
          h('button.btn.go', { onclick: () => (pick.size ? (coop.join(run.id, [...pick]), close()) : sfx('error')) }, 'Join the run'),
        ],
      },
    )
  }
  openChat() {
    if (!this.chatbar) return
    this.chatbar.hidden = false
    this.feed.classList.add('chatting')
    this.chatIn.value = ''
    setTimeout(() => this.chatIn.focus(), 0)
  }
  closeChat() {
    if (!this.chatbar || this.chatbar.hidden) return
    this.chatbar.hidden = true
    this.feed.classList.remove('chatting')
    this.chatIn.blur()
  }
  netChat(m) {
    feedChat(this.feed, m)
    if (m.pid && m.pid !== NET.pid) sfx('click')
    if (this.panelKey === 'players') this.refreshPanel(true)
  }
  openPlayers() {
    this.openPanel('players', () => renderPlayers(this), { live: true, wide: true })
  }
  // the other listed camps on the server (ui/rivalpanel.js)
  openRivals() {
    this.openPanel('rivals', () => renderRivals(this), { live: true, wide: true })
  }
  netProblem(code) {
    const why = { not_permitted: 'Hosting here needs permission to send to the artifact’s live room: edit access, or contributor access if the owner opened it up. You can still join a friend’s camp, or host from the standalone file.', 'code-taken': 'Another camp is already using this code (or the last session has not timed out yet).', offline: 'The connection service could not be reached. Check your internet connection.', timeout: 'The connection service did not answer in time.' }[code] || `Something went wrong (${code}).`
    let close
    close = this.modal(h('div', h('h2', 'Friends can’t reach your camp yet'), h('p', why), h('p.note', 'You can keep playing: the camp runs and saves as normal.')), {
      small: true,
      actions: [h('button.btn.ghost', { onclick: () => close() }, 'Play on'), h('button.btn.go', { onclick: () => location.reload() }, 'Try again')],
    })
  }
  netGone(why) {
    this.closePanel()
    this.closeModal()
    this.netBan?.remove()
    this.netBan = null
    const moved = why === 'moved'
    if (why === 'version') why = 'The camp runs a newer version of Holdout than this page.'
    this.modal(h('div', h('h2', moved ? 'Playing in another tab' : 'Disconnected'), h('p', moved ? 'You opened this camp somewhere else, and it carries on there.' : why), moved ? null : h('p.note', S.mp?.server ? 'Nothing is lost: the camp is safe on the server.' : 'Nothing is lost: the host keeps the camp. Join again when they are back.')), {
      small: true,
      locked: true,
      actions: [h('button.btn.ghost', { onclick: () => this.game.leaveNet() }, 'Title screen'), h('button.btn.go', { onclick: () => location.reload() }, moved ? 'Play here instead' : 'Rejoin')],
    })
  }
  openJournal() {
    if (journalTab() === 'log') setJournalTab('story')
    this.openPanel('journal', () => renderJournal(this), { live: true, wide: true })
  }
  openMotorPool() {
    const wrap = h('div.motorpool')
    const draw = () => {
      wrap.replaceChildren(...motorPool(this, draw))
    }
    draw()
    this.modal(wrap, {})
  }
  openManual(page) {
    if (this.modalRoot.querySelector('.manual')) return this.closeModal()
    const M = this.game.mission
    if (M && this.game.scene === M && !M.paused && !M.coop) ((M.paused = true), M.renderPause?.())
    this.modal(manualModal(this, page), { xl: true })
  }
  openMenu() {
    this.modal(menuModal(this), { small: true })
  }
  showRecruit() {
    if (!S.recruit.pending) return
    this.modal(recruitModal(this), { small: false })
  }
  // a feast or a funeral waiting on a word (game/events.js)
  showHappening(e) {
    this.modal(happeningModal(this, e), { small: true })
  }
  hordeHeld(r) {
    hordeBanner(this, r)
  }
  raidReport(r) {
    this.modal(raidReportModal(this, r), { small: true })
  }
  // What the crew got done while the game was closed.
  awayModal(r) {
    const hrs = r.away / 3600
    const gains = r.diff.filter(([, v]) => v > 0).slice(0, 10)
    const used = r.diff.filter(([, v]) => v < 0).slice(0, 6)
    let close
    close = this.modal(
      h(
        'div.away',
        h('h2', 'While you were away'),
        h('p.note', `${hrs >= 1 ? `${hrs.toFixed(1)} hours` : `${Math.round(r.away / 60)} minutes`} away: the crew kept working for about ${r.days >= 1 ? `${r.days.toFixed(1)} days` : `${Math.round(r.days * 24)} hours`} of camp time. The clock waited for you, so no horde came.`),
        gains.length ? h('div.aw-row', h('small', 'Made'), h('div', gains.map(([k, v]) => resChipSigned(k, v)))) : null,
        used.length ? h('div.aw-row', h('small', 'Used'), h('div', used.map(([k, v]) => resChipSigned(k, v)))) : null,
        !gains.length && !used.length ? h('p', 'Not much changed.') : null,
      ),
      { small: true, actions: [h('button.btn.go', { onclick: () => close() }, 'Back to it')] },
    )
  }
  // A player back in a shared camp: what happened while they were gone.
  sinceModal(from) {
    const mins = S.time - from
    const lines = S.log.filter((e) => e.t > from && e.kind).slice(0, 12)
    const mine = S.survivors.filter((s) => S.mp?.owner?.[s.id] === NET.pid)
    const hurt = mine.filter((s) => s.status === 'injured' || s.infection > 0)
    let close
    close = this.modal(
      h(
        'div.away',
        h('h2', 'Since you were last here'),
        h('p.note', `${mins >= 1440 ? `${(mins / 1440).toFixed(1)} days` : `${Math.round(mins / 60)} hours`} of camp time went by. It is day ${day()} now${mine.length ? `, and you lead ${plural(mine.length, 'survivor')}` : ''}.${hurt.length ? ` ${hurt.map((s) => s.first).join(', ')} ${hurt.length === 1 ? 'needs' : 'need'} looking after.` : ''}`),
        lines.length ? h('div.log.since', lines.map((e) => h('div.le.' + e.kind, h('span.t', `D${Math.floor(e.t / 1440) + 1} ${clockStr(e.t)}`), h('span', e.text)))) : h('p', 'A quiet stretch: nothing worth telling.'),
      ),
      { small: true, actions: [h('button.btn.go', { onclick: () => close() }, 'Back to it')] },
    )
  }
  missionReport(r) {
    this.modal(missionReportModal(this, r))
  }
  victory(held) {
    let close
    close = this.modal(victoryModal(this, held, () => close()), { locked: true })
  }
  cityVictory() {
    let close
    close = this.modal(cityVictoryModal(this, () => close()), { locked: true })
  }
  gameOver() {
    // the closing sequence; the plain card if anything goes wrong with it
    this.closeModal()
    playEnding(this).catch(() => this.modal(gameOverModal(this), { small: true, locked: true }))
  }

  // ---------------------------------------------------------------- build dock
  toggleBuild(force) {
    const show = force ?? this.dock.hidden
    if (show && screenIs.phone && this.panelKey) this.closePanel()
    this.dock.hidden = !show
    for (const b of this.nav.querySelectorAll('[data-nav="build"]')) b.classList.toggle('on', show)
    if (show) this.renderBuild()
    this.coverLabels()
  }
  renderBuild() {
    const D = this.dock
    D.innerHTML = ''
    // plans come with the first belts
    const plans = isUnlocked('belt', 1) || S.plans?.length
    if (this.buildCat === 'plans' && !plans) this.buildCat = STATION_CATS[0].id
    const cats = [...STATION_CATS, ...(plans ? [{ id: 'plans', name: 'Plans' }] : []), { id: 'walls', name: 'Walls & Land' }]
    const tabs = h(
      'div.dtabs',
      cats.map((c) => h('button' + (c.id === this.buildCat ? '.on' : ''), { onclick: () => ((this.buildCat = c.id), this.renderBuild()) }, c.name)),
      screenIs.phone ? null : h('span.dhint', 'Pick a card, then click the ground'),
      h('button.x', { onclick: () => this.toggleBuild(false), html: icon('close') }),
    )
    let cards
    if (this.buildCat === 'walls') cards = this.landCards()
    else if (this.buildCat === 'plans') cards = this.planCards()
    else
      cards = (this.buildCat === 'logistics' ? [this.beltCard()] : []).concat(Object.entries(STATIONS)
        .filter(([, d]) => d.cat === this.buildCat && !d.fixed)
        .map(([type, d]) => {
          const cost = buildCost(type)
          const ok = canAfford(cost)
          const req = reqMet(type)
          const have = countType(type, 0)
          const msId = unlockedBy('station', type)
          const reqTxt = msId && !msDone(msId)
            ? `Milestone: ${MILESTONES[msId].name} (tier ${MILESTONES[msId].tier})`
            : d.unique && have
              ? 'Only one per camp'
              : d.req ? Object.entries(d.req).map(([t, l]) => `${STATIONS[t].name} L${l}`).join(', ') : ''
          return h(
            'button.bcard' + (!req ? '.locked' : !ok ? '.poor' : '') + (this.coachType === type ? '.coach' : ''),
            {
              onclick: () => {
                if (!req) return this.toast(reqTxt.startsWith('Milestone') || reqTxt.startsWith('Only') ? reqTxt : `Needs ${reqTxt}`, 'bad'), sfx('error')
                this.game.base.startPlacing(type)
                sfx('click')
              },
              'data-tip': `<b>${d.name}</b>${d.desc}${d.workers[0] ? `<br><em>${d.workers[0]} worker${d.workers[0] > 1 ? 's' : ''} at level 1</em>` : ''}${reqTxt && !req ? `<br><span class="bad">${reqTxt.startsWith('Milestone') || reqTxt.startsWith('Only') ? reqTxt : `Requires ${reqTxt}`}</span>` : ''}`,
            },
            h('div.bc-name', d.name, have ? h('span.have', `×${have}`) : null),
            // there is no hovering to find out what it does
            screenIs.touch ? h('p.bc-desc', d.desc) : null,
            h('div.bc-size', type === 'mast' ? `${d.size[0]}×${d.size[1]} · 5 phases` : `${d.size[0]}×${d.size[1]} · ${d.levels} level${d.levels > 1 ? 's' : ''}`),
            req ? costList(cost, { small: true }) : h('div.bc-lock', h('i', { html: icon('lock') }), reqTxt),
          )
        }))
    // what can be built now, then a taste of what comes next; the rest stays
    // out of the way until it is near
    if (this.buildCat !== 'walls' && this.buildCat !== 'plans') {
      const open = cards.filter((c) => !c.classList.contains('locked'))
      const shut = cards.filter((c) => c.classList.contains('locked'))
      cards = open.concat(shut.slice(0, 2))
      if (shut.length > 2) cards.push(h('div.bc-more', `${shut.length - 2} more unlock as the camp grows`))
    }
    const at = D.dataset.cat === this.buildCat ? D.scrolled : 0
    const list = h('div.dcards', { onscroll: () => (D.scrolled = list.scrollTop) }, cards)
    D.append(screenIs.phone ? h('div.dgrip', h('i')) : '', tabs, list)
    D.dataset.cat = this.buildCat
    list.scrollTop = at || 0
    if (screenIs.phone) tabs.querySelector('.on')?.scrollIntoView({ inline: 'center', block: 'nearest' })
  }
  // The belt tool: pick any free pod to start a belt from.
  beltCard() {
    const ms = unlockedBy('belt', 1)
    const open = !ms || msDone(ms)
    return h(
      'button.bcard.beltcard' + (open ? '' : '.locked'),
      {
        onclick: () => {
          if (!open) return this.toast(`Milestone: ${MILESTONES[ms].name}`, 'bad'), sfx('error')
          this.toggleBuild(false)
          this.game.base.startBeltTool()
        },
        'data-tip': '<b>Conveyor belt</b>Click an orange outtake pod to send goods, or a teal intake to bring them in, then click where it goes. Click the ground on the way to pin bends.',
      },
      h('div.bc-name', 'Conveyor belt'),
      h('div.bc-size', 'pod to pod · 1 m a tile'),
      open ? costList(BELTS[1].cost, { small: true }) : h('div.bc-lock', h('i', { html: icon('lock') }), `Milestone: ${MILESTONES[ms].name}`),
    )
  }
  // The copy tool, the last thing copied and every plan the camp has kept.
  planCards() {
    const base = this.game.base
    const card = (bp, name, sub, saved) => {
      const cost = planCost(bp)
      const no = planLocked(bp)
      return h(
        'div.bcard.plancard' + (saved ? '' : '.last') + (no ? '.locked' : !canAfford(cost) ? '.poor' : ''),
        {
          role: 'button',
          onclick: () => (this.toggleBuild(false), base.startPasting(bp)),
          'data-tip': `<b>${esc(name)}</b>${bp.st.map((s) => `${STATIONS[s.type].name}${s.level > 1 ? ` L${s.level}` : ''}`).join(', ')}<br><em>${bp.w} × ${bp.d} m</em>`,
        },
        h('div.bc-name', name),
        h('div.bc-size', sub),
        costList(cost, { small: true }),
        saved
          ? h('button.mini.pl-x', { 'data-tip': 'Delete this plan', onclick: (e) => (e.stopPropagation(), this.confirm(`Delete the plan "${name}"?`, 'What was built from it stays.', 'Delete', () => (dropPlan(bp.id), this.renderBuild()), { danger: true })), html: icon('close') })
          : h('button.mini.pl-x.keep', { 'data-tip': 'Save it as a plan', onclick: (e) => (e.stopPropagation(), this.namePlan(bp)) }, 'Save'),
      )
    }
    const kept = S.plans || []
    return [
      h(
        'button.bcard.beltcard',
        { onclick: () => (this.toggleBuild(false), base.startCopyTool()), 'data-tip': '<b>Copy a line</b>Click a station to take its whole line, belts and all, or drag a box round the ones you want. Then put the copy down.' },
        h('div.bc-name', 'Copy a line'),
        h('div.bc-size', 'stations, belts and settings'),
        screenIs.touch ? null : h('div.bc-size', 'Or Ctrl+C, then Ctrl+V'),
      ),
      base.clip && !base.clip.id ? card(base.clip, planName(base.clip), 'Copied last', false) : null,
      ...kept.map((p) => card(p, p.name, base.sayPlan(p), true)),
      kept.length ? null : h('div.bc-more', 'Save a line you like and it stays here, ready to place'),
    ].filter(Boolean)
  }
  landCards() {
    const out = []
    const next = FENCE[S.fence.level + 1]
    if (next) {
      const cost = fenceUpgradeCost()
      const fm = unlockedBy('fence', S.fence.level + 1)
      const flock = fm && !msDone(fm)
      out.push(
        h(
          'button.bcard.wide' + (flock ? '.locked' : !canAfford(cost) ? '.poor' : ''),
          { onclick: () => this.openFence(), 'data-tip': `<b>${next.name}</b>${next.hp} strength per section (now ${FENCE[S.fence.level].hp}).${flock ? `<br><span class="bad">Milestone: ${MILESTONES[fm].name} (tier ${MILESTONES[fm].tier})</span>` : ''}` },
          h('div.bc-name', `Upgrade wall: ${next.name}`),
          h('div.bc-size', S.fence.building ? 'Under construction' : `${FENCE[S.fence.level].name} → ${next.name}`),
          flock ? h('div.bc-lock', h('i', { html: icon('lock') }), `Milestone: ${MILESTONES[fm].name}`) : costList(cost, { small: true }),
        ),
      )
    }
    for (const X of EXPANSIONS) {
      const avail = expansionAvailable(X.id)
      const status = S.expansions[X.id]
      if (status === 'done') continue
      const cost = expansionCost(X.id)
      const xm = unlockedBy('exp', X.id)
      const xlock = xm && !msDone(xm) ? `Milestone: ${MILESTONES[xm].name}` : null
      out.push(
        h(
          'button.bcard.wide' + (!avail ? '.locked' : !canAfford(cost) ? '.poor' : ''),
          { onclick: () => this.openExpansion(X.id), 'data-tip': `<b>${X.name}</b>${X.desc}${xlock ? `<br><span class="bad">${xlock} (tier ${MILESTONES[xm].tier})</span>` : ''}` },
          h('div.bc-name', X.name, h('span.have', X.side.toUpperCase() + X.ring)),
          h('div.bc-size', status === 'building' ? 'Clearing now' : avail ? 'Expand the camp' : xlock ? 'Not yet surveyed' : X.ring === 2 ? 'Expand this side once first' : 'Unavailable'),
          avail ? costList(cost, { small: true }) : h('div.bc-lock', h('i', { html: icon('lock') }), xlock || 'Locked'),
        ),
      )
    }
    return out
  }

  // ---------------------------------------------------------------- placement bar
  showPlaceBar(name, move) {
    const P = this.placebar
    P.hidden = false
    P.innerHTML = ''
    this.dock.classList.add('placing')
    this.busy(true)
    if (screenIs.touch)
      return P.append(
        h('div.pb-txt', h('b', move ? `Moving ${name}` : name), h('span.pb-ok')),
        h('div.pb-acts', h('button.btn.ghost', { onclick: () => this.game.base.cancelPlacing() }, 'Cancel'), this.severalButton(move), h('button.btn', { onclick: () => this.game.base.rotatePlacing(), 'aria-label': 'Rotate' }, h('i', { html: icon('rotate') }), 'Turn'), this.placeButton()),
      )
    P.append(
      h('b', move ? `Moving ${name}` : `Placing ${name}`),
      h('span.pb-ok'),
      h('button.btn.small', { onclick: () => this.game.base.rotatePlacing() }, h('i', { html: icon('rotate') }), 'Rotate', h('kbd', 'R')),
      move ? '' : h('span.pb-hint', h('kbd', 'Shift'), ' places several'),
      h('button.btn.small.ghost', { onclick: () => this.game.base.cancelPlacing() }, 'Cancel', h('kbd', 'Esc')),
    )
  }
  // The phone was turned, or the window grew out of (or into) the phone layout.
  relayout() {
    this.renderTop()
    this.briefSig = null
    this.dock.style.transform = this.panel.style.transform = ''
    this.panel.classList.remove('tall')
    if (!this.dock.hidden) this.renderBuild()
    const P = this.game.base?.placing
    if (P?.paste) this.showPasteBar(P)
    else if (P) this.showPlaceBar(STATIONS[P.type].name, P.move), this.placeOk(P.ok)
    if (this.panelFn) this.refreshPanel(true)
    this.coverLabels()
  }
  // On a phone the place, link and paste bars take the tab bar's room.
  busy(on) {
    document.body.classList.toggle('busybar', !!on)
    if (screenIs.phone) this.coverLabels()
  }
  placeButton() {
    return h('button.btn.go.pb-go', { onclick: () => this.game.base.confirmPlacing(!!this.several && !this.game.base.placing?.move) && buzz(18) }, h('i', { html: icon('check') }), 'Place')
  }
  // keep going after each one, as holding Shift does
  severalButton(move) {
    if (move) return ''
    const b = h('button.btn.ghost.pb-more' + (this.several ? '.on' : ''), { onclick: () => ((this.several = !this.several), b.classList.toggle('on', this.several), sfx('click')), 'data-tip': 'Keep placing more of these' }, 'Several')
    return b
  }
  placeOk(ok) {
    this.placebar.querySelector('.pb-go')?.classList.toggle('no', !ok)
    const el = this.placebar.querySelector('.pb-ok')
    if (el) {
      el.textContent = ok ? byHand('Click to place', 'Drag it where you want it') : 'Blocked here'
      el.className = 'pb-ok ' + (ok ? 'good' : 'bad')
    }
  }
  // Putting a copied line down: what it costs (and what is short), its
  // levels, and keeping it as a plan.
  showPasteBar(P) {
    const B = this.placebar
    const base = this.game.base
    const up = P.paste.st.some((s) => s.level > 1)
    B.hidden = false
    B.innerHTML = ''
    B.classList.add('pastebar')
    this.dock.classList.add('placing')
    B.append(
      h('i.pb-ic', { html: icon('copy') }),
      h('div.pb-txt', h('b', P.name), h('span.pb-ok')),
      h('div.pb-cost'),
      up ? h('div.pb-chips', h('button.lchip' + (P.same ? '.on' : ''), { onclick: () => base.pasteLevels(true), 'data-tip': 'Every station at the level the original has' }, 'Same levels'), h('button.lchip' + (P.same ? '' : '.on'), { onclick: () => base.pasteLevels(false), 'data-tip': 'Every station at level 1: cheaper and quicker' }, 'Level 1')) : '',
      screenIs.touch ? '' : h('button.btn.small', { onclick: () => base.rotatePlacing() }, h('i', { html: icon('rotate') }), 'Turn', h('kbd', 'R')),
      P.paste.id ? '' : h('button.btn.small', { onclick: () => this.namePlan(P.paste), 'data-tip': 'Keep it under Build → Plans' }, 'Save'),
      ...(screenIs.touch
        ? [h('div.pb-acts', h('button.btn.ghost', { onclick: () => base.cancelPlacing() }, 'Cancel'), this.severalButton(false), h('button.btn', { onclick: () => base.rotatePlacing() }, h('i', { html: icon('rotate') }), 'Turn'), this.placeButton())]
        : [h('span.pb-hint', h('kbd', 'Shift'), ' places several'), h('button.btn.small.ghost', { onclick: () => base.cancelPlacing() }, 'Cancel', h('kbd', 'Esc'))]),
    )
    this.busy(true)
    if (P.tx != null) this.pasteOk(P)
  }
  pasteOk(P) {
    const el = this.placebar.querySelector('.pb-ok')
    if (!el) return
    this.placebar.querySelector('.pb-go')?.classList.toggle('no', !!P.bad)
    this.placebar.querySelector('.pb-cost').replaceChildren(costList(P.cost, { small: true }), canAfford(P.cost) ? h('small', this.game.base.sayPlan(P.paste)) : h('small.short', 'The rest starts as it comes in'))
    el.textContent = P.bad ? `${P.bad === P.parts.length ? 'It doesn\'t' : `${P.bad} of ${P.parts.length} stations don\'t`} fit here` : P.cut ? `${plural(P.cut, 'belt')} can\'t connect here: no room by the pod` : P.full ? `No free storage hatch for ${plural(P.full, 'belt')}` : `Click to place${P.moves ? ` · ${plural(P.moves, 'belt')} will find another way` : ''}`
    el.className = 'pb-ok ' + (P.bad || P.cut || P.full ? 'bad' : 'good')
  }
  // Keep a copied line under Build → Plans.
  namePlan(bp) {
    if ((S.plans || []).length >= PLAN_MAX) return this.toast(`The camp keeps ${PLAN_MAX} plans: delete one first`, 'bad')
    let close
    const input = h('input.nameplan', { value: planName(bp).slice(0, 40), maxlength: 40, spellcheck: false })
    const ok = () => {
      const p = savePlan(bp, input.value.trim())
      close()
      if (!p) return
      sfx('select')
      this.toast(`Saved: ${p.name}. Find it under Build → Plans.`, 'good')
      if (this.game.base.placing?.paste === bp) {
        Object.assign(this.game.base.placing, { paste: p, name: p.name })
        this.showPasteBar(this.game.base.placing)
      }
    }
    input.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') ok()
      if (e.key === 'Escape') close()
      e.stopPropagation()
    })
    close = this.modal(h('div', h('h2', 'Save this plan'), h('p.note', this.game.base.sayPlan(bp) + ', with their levels, recipes and targets.'), input), { small: true, actions: [h('button.btn.ghost', { onclick: () => close() }, 'Cancel'), h('button.btn.go', { onclick: ok }, 'Save')] })
    input.focus()
    input.select()
  }
  hidePlaceBar() {
    this.placebar.hidden = true
    this.placebar.classList.remove('pastebar')
    this.busy(false)
    this.dock.classList.remove('placing')
    if (!this.dock.hidden) this.renderBuild()
  }
  // Laying a belt: what is being connected and how to finish.
  // The bar while laying a belt: what it is, how to finish, and (when the
  // building deals in several goods) chips to choose what the belt carries.
  showLinkBar(title, hint, onCancel = () => this.game.base.cancelLinking(true), chips = null, onChip = null, ic = 'belt') {
    const P = this.placebar
    this.closePanel()
    P.hidden = false
    P.innerHTML = ''
    P.classList.add('linkbar')
    this.busy(true)
    if (screenIs.phone && !this.dock.hidden) this.toggleBuild(false)
    P.append(
      h('i.pb-ic', { html: icon(ic) }),
      h('div.pb-txt', h('b', title), h('span.pb-ok.good', hint)),
      chips ? h('div.pb-chips', h('small', 'Carry'), chips.map((c) => h('button.lchip' + (c.on ? '.on' : ''), { style: { '--c': c.color }, onclick: () => (sfx('click'), onChip(c.k)) }, h('i.ic', { html: resIcon(c.k) }), c.name)), h('button.lchip' + (chips.some((c) => c.on) ? '' : '.on'), { onclick: () => (sfx('click'), onChip(null)), 'data-tip': 'Whatever the far end needs' }, 'Auto')) : '',
      h('div.pb-acts', h('button.btn.small.ghost', { onclick: onCancel }, 'Cancel', h('kbd', 'Esc'))),
    )
  }
  // With fingers: the belt as it would be, and the button that builds it.
  linkOffer(tip, fn) {
    const P = this.placebar
    if (!P.classList.contains('linkbar')) return
    const say = P.querySelector('.pb-ok')
    if (tip) say.innerHTML = tip
    P.querySelector('.pb-go')?.remove()
    if (fn) P.querySelector('.pb-acts').append(h('button.btn.go.pb-go', { onclick: fn }, h('i', { html: icon('check') }), 'Build belt'))
  }
  linkUndo(fn) {
    const A = this.placebar.querySelector('.pb-acts')
    if (A && screenIs.touch && !A.querySelector('.pb-undo')) A.append(h('button.btn.ghost.pb-undo', { onclick: () => (sfx('click'), fn()) }, 'Undo bend'))
  }
  // how many the select tool holds, and the way on
  selectCount(n) {
    const P = this.placebar
    if (!P.classList.contains('linkbar')) return
    P.querySelector('.pb-ok').textContent = n ? `${n} selected` : 'Tap each one, or drag a box round them'
    P.querySelector('.pb-go')?.remove()
    if (n) P.querySelector('.pb-acts').append(h('button.btn.go.pb-go', { onclick: () => this.game.base.endSelectTool(true) }, 'Done'))
  }
  hideLinkBar() {
    this.busy(false)
    this.placebar.hidden = true
    this.placebar.classList.remove('linkbar')
  }

  // ---------------------------------------------------------------- raid HUD
  // A big line across the middle of the screen for the moments that matter:
  // the horde arriving, the wall holding or falling.
  // slim: a line at the top, clear of the fight
  banner(title, sub = '', kind = '', slim = false) {
    this.bannerEl?.remove()
    const el = h('div.bigbanner' + (kind ? '.' + kind : '') + (slim ? '.slim' : ''), h('b', title), sub ? h('span', sub) : null)
    this.root.append(el)
    this.bannerEl = el
    setTimeout(() => el.classList.add('out'), 2600)
    setTimeout(() => el.remove(), 3300)
  }
  streak(n) {
    streakPop(this, n)
  }
  raidHud(on) {
    this.raidbar.hidden = !on
    this.nav.classList.toggle('dim', on)
    if (on) {
      this.closePanel()
      this.dock.hidden = true
      this.updateRaidBar(true)
    }
  }
  updateRaidBar(rebuild = false) {
    const base = this.game.base
    if (!S.raid || !base) return
    const R = this.raidbar
    if (rebuild || !R.querySelector('.rb-squad') || R.querySelector('.rb-squad').children.length !== base.squad.length) {
      R.innerHTML = ''
      // a big crew gets small cards in one row, so the fight stays in view
      R.classList.toggle('tight', base.squad.length > 6)
      R.append(
        h('div.rb-top', h('div.rb-head', h('i', { html: icon('horde') }), h('b.rb-left'), h('span.rb-ammo')), hordeHead()),
        hordeRow(base),
        h(
          'div.rb-squad',
          base.squad.map((a, i) =>
            h('button.rb-def', { onclick: () => base.selectDefender(a), 'data-tip': `${fullName(a.data)}<br><em>${a.st.weapon.name}</em>` }, h('img', { src: this.game.portrait(a.data) }), h('span', h('kbd', i + 1), callName(a.data)), h('div.bar.hp', h('i'))),
          ),
        ),
        (this.raidHints = (this.raidHints || 0) + (rebuild ? 1 : 0)) > 3 ? null : h('div.rb-hint', byHand('Select a defender, then right-click to move or attack. Between waves everyone patches the wall by themselves; click a bag outside to send someone for it.', 'Tap a defender, then where to stand or who to shoot. Between waves, tap a bag outside to send someone for it.')),
      )
    }
    updateHorde(this, base, R)
    R.querySelector('.rb-left').textContent = `${Math.max(0, S.raid.count - S.raid.killed)} left`
    R.querySelector('.rb-ammo').innerHTML = AMMO_KEYS.map((k) => `<span style="--c:${RES[k].color}">${RES[k].short} ${fmt(S.res[k])}</span>`).join('')
    base.squad.forEach((a, i) => {
      const el = R.querySelector('.rb-squad').children[i]
      if (!el) return
      el.classList.toggle('sel', base.selectedDef === a)
      el.classList.toggle('down', a.downed)
      el.querySelector('.bar i').style.width = `${clamp(a.hp / a.maxHp, 0, 1) * 100}%`
    })
  }

  // ---------------------------------------------------------------- modals
  modal(content, { small = false, xl = false, actions = null, onClose = null, locked = false } = {}) {
    const close = () => {
      wrap.remove()
      onClose?.()
    }
    const card = h('div.modal' + (small ? '.small' : '') + (xl ? '.xl' : ''), content, actions ? h('div.mactions', actions) : null)
    const wrap = h('div.mwrap', { onclick: (e) => !locked && e.target === wrap && close() }, card)
    wrap._close = close
    this.modalRoot.append(wrap)
    return close
  }
  closeModal() {
    const last = this.modalRoot.lastChild
    last?._close?.()
  }
  confirm(title, text, yes, fn, { danger = false } = {}) {
    let close
    close = this.modal(h('div', h('h2', title), h('p', text)), {
      small: true,
      actions: [h('button.btn.ghost', { onclick: () => close() }, 'Cancel'), h('button.btn' + (danger ? '.danger' : '.go'), { onclick: () => (close(), fn()) }, yes)],
    })
  }

  // ---------------------------------------------------------------- loop
  // World labels hide under the interface instead of showing through it.
  coverLabels() {
    const out = []
    const add = (el) => {
      if (!el || el.hidden || !el.isConnected) return
      const r = el.getBoundingClientRect()
      if (r.width && r.height) out.push(r)
    }
    for (const el of this.top.children) add(el)
    add(this.nav)
    add(this.panel)
    add(this.dock)
    add(this.briefEl)
    add(this.watchEl)
    add(this.placebar)
    add(this.raidbar)
    add(this.coopEl)
    // the city map's own bar and side panel
    for (const el of this.root.querySelectorAll('.maptop, .mplan')) add(el)
    view.labels.blockers = out
    shiftView(this)
  }
  update(dt) {
    this.topT -= dt
    if (this.topT <= 0) {
      this.topT = 0.25
      this.flowT = (this.flowT ?? 0) - 0.25
      if (this.flowT <= 0) {
        this.flowT = 1
        this.flowCache = campFlow()
        this.nav.querySelector('[data-nav=journal]')?.classList.toggle('badge', storyBadge() > 0)
        revealNav(this)
        // measuring the interface forces a layout: once a second is plenty
        // (opening and closing panels measure straight away)
        this.coverLabels()
      }
      this.updateTop()
      if (!this.briefEl.hidden && !S.raid) renderBrief(this)
      renderWatch(this, this.watchEl)
      this.alertT = (this.alertT ?? 0) - 0.25
      if (this.alertT <= 0) {
        this.alertT = 1
        tickAlerts(this)
      }
      if (screenIs.phone) this.nav.querySelector('.navmore').classList.toggle('coach', !!this.nav.querySelector(MORE_LIT))
      this.briefEl.classList.toggle('off', !!S.raid)
      if (this.netEl) updateNetChip(this.netEl, this.game.net)
      netBanner(this)
      watchTrades(this)
    }
    if (this.panelLive && this.panelFn) {
      this.panelT -= dt
      if (this.panelT <= 0 && !handsOn() && !this.panel.matches(':hover:active') && !this.panel.querySelector('input:focus, select:focus')) {
        this.panelT = 1
        this.refreshPanel()
      }
    }
    if (S.raid) {
      this.rbT = (this.rbT ?? 0) - dt
      if (this.rbT <= 0) {
        this.rbT = 0.2
        this.updateRaidBar()
      }
    }
  }
}
