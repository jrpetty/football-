// Boot, loading screen, title, scene switching (camp, city map, supply runs),
// the simulation loop, hotkeys, settings and saving.
import './core/threefix.js'
import { Pipeline, QUALITY as GFXQ } from './render/pipeline.js'
import { initView, view, groundAt } from './render/view.js'
import { pregenerate } from './render/texgen.js'
import { initAudio, sfx, setSound, setVolume } from './core/audio.js'
import { initMusic, setMood, setMusicVolume } from './core/music.js'
import { S, newGame, hasSave, load, save, day, hour, log, gain, workersOf, removeLink, wipeSave, buildCost, costTo, newStation, pay, canAfford, completeGoal, backupSave, vehicleOf, wearVehicle, NET, MP_SAVE_KEY, playerOf, DISTRICTS, killSurvivor, getS, setSite, setState } from './game/state.js'
import { sightBoss, bossNow } from './game/bosses.js'
import { startEvent, choose, eventNow, EVENTS } from './game/worldevents.js'
import { bossBanner } from './ui/bossui.js'
import { Session, readIntent, writeIntent, me, initMp, noteCamp, recentCamps } from './net/mp.js'
import { Coop } from './net/coop.js'
import { newCode, onServer, carrierKind, serverCall } from './net/transport.js'
import { lobbyCard, joinError, inviteCard } from './ui/lobby.js'
import { Pings } from './ui/pings.js'
import { toggleFullscreen } from './ui/fullscreen.js'
import { warmUp, compileFor, preRender } from './render/warmup.js'
import { soundLog } from './world/sound.js'
import { econTick, initSchedules, autoResolveRaid, scheduleRaid, raidIntel } from './game/economy.js'
import { alerts } from './ui/brief.js'
import { wireDiaries, runStart } from './game/diary.js'
import { wireCampEvents } from './game/events.js'
import { checkAchievements } from './game/achievements.js'
import { setCity } from './game/recon.js'
import { notify } from './ui/notify.js'
import * as belts from './game/belts.js'
import * as stateMod from './game/state.js'
import * as econMod from './game/economy.js'
import * as storyMod from './game/story.js'
import * as reconMod from './game/recon.js'
import { WEATHER as WX } from './render/materials.js'
import { STATIONS, GAME_MIN_PER_SEC, SEC_PER_DAY, RES, DAY_MIN } from './game/data.js'
import { icon } from './ui/icons.js'
import { weeklyCard, weeklyEnd } from './ui/weekly.js'
import { startCamp, bank, used, hasLegacy, payShare, payFeat, payWeekly, arrival, justLeft } from './game/legacy.js'
import { MIN_DAYS } from './game/legacyrules.js'
import { legacyCard, legacyButton, legacyTab, moveOnTitle, newCampCard } from './ui/legacy.js'
import { showArt, dropArt, artOn } from './ui/keyart.js'
import { initPulse, booted, campOpened, reached } from './net/pulse.js'
import { startWeekly, weeklyFell, weeklyBook, weeklySave, bookRun, weeklyScore } from './game/weeklyrun.js'
import { weekly, weekNo, tierOf } from './game/weekly.js'
import { sendPending, ticketFor, handIn } from './net/board.js'

const SKIP_SPEED = 12
const UNDO_MS = 10000

const OFFLINE_DIV = 15 // real seconds away per second of camp work
const OFFLINE_MAX_DAYS = 3
import { BaseScene } from './scenes/base.js'
import { CityMap } from './scenes/citymap.js'
import { Mission } from './scenes/mission.js'
import { UI } from './ui/ui.js'
import { genCity } from './world/city.js'
import { portrait } from './ui/portrait.js'
import { initFps, fpsFrame, fpsNow } from './ui/fps.js'
import { paceFrame } from './render/pacer.js'
import { FirstPerson } from './render/firstperson.js'
import { bus, h, leaveNote, takeNote } from './core/util.js'
import { screenIs, readScreen, sawFinger } from './core/touch.js'
import { initPhone } from './ui/phone.js'

const GRASS = { low: 0, medium: 18000, high: 40000, ultra: 75000 }

class Game {
  constructor() {
    this.pipe = null
    this.pings = new Pings()
    // first person: walking in one survivor's boots (see render/firstperson.js)
    this.fp = new FirstPerson(this)
    this.scene = null
    this.base = null
    this.map = null
    this.mission = null
    this.ui = null
    this.running = false
    this.saveT = 20
    this.last = performance.now()
    initPulse(fpsNow)
  }
  grassCount() {
    return GRASS[S?.settings?.quality || 'high'] ?? 40000
  }
  portrait(s) {
    return portrait(s, this.pipe.renderer)
  }
  // ---------------------------------------------------------------- boot
  async boot() {
    wireDiaries()
    wireCampEvents()
    const canvas = document.getElementById('c')
    readScreen()
    initPhone(this)
    this.pipe = new Pipeline(canvas)
    initView(canvas)
    this.resize()
    window.addEventListener('resize', () => this.resize())
    // phones report the old size for a moment after a turn
    window.addEventListener('orientationchange', () => [120, 400, 900].forEach((ms) => setTimeout(() => this.resize(), ms)))
    window.addEventListener('pointerdown', (e) => e.pointerType === 'touch' && sawFinger() && this.resize(), { capture: true })
    // a phone short of memory takes the graphics back: keep the camp, start over
    canvas.addEventListener('webglcontextlost', (e) => {
      e.preventDefault()
      if (this.leaving) return
      if (this.running) save()
      this.leaving = true
      if (document.hidden) return document.addEventListener('visibilitychange', () => location.reload(), { once: true })
      hud.append(h('div.lostgfx', h('div.modal.small', h('h2', 'The picture went away'), h('p', 'The device needed its graphics memory for something else. Your camp is saved.'), h('div.mactions', h('button.btn.go', { onclick: () => location.reload() }, 'Carry on')))))
    })
    // still slow at the lowest resolution: fewer effects
    this.pipe.onSlow = () => {
      const down = { ultra: 'high', high: 'medium', medium: 'low' }[S?.settings?.quality || 'high']
      if (!screenIs.touch || !this.running || !down) return
      S.settings.quality = down
      this.applySettings()
      this.ui?.toast(`Graphics set to ${GFXQ[down].label.toLowerCase()} to keep it smooth. Settings has the rest.`)
    }
    const hud = document.getElementById('hud')
    const fill = h('i')
    const note = h('span', 'Laying the ground…')
    showArt(hud)
    const loading = h('div.loading.art', h('div.ld-card', h('div.logo.huge', 'HOLDOUT'), h('div.ld-bar', fill), note, h('p.ld-tip', 'Tip: give every survivor a job that suits them. A farmer farms half again as fast.')))
    hud.append(loading)
    await new Promise((r) => setTimeout(r, 30))
    const steps = ['Laying the ground', 'Growing the woods', 'Sawing the timber', 'Rusting the steel', 'Hanging the lights', 'Waking the dead']
    await pregenerate((f) => {
      fill.style.width = `${Math.round(f * 70)}%`
      note.textContent = `${steps[Math.min(steps.length - 1, Math.floor(f * steps.length))]}…`
    })
    note.textContent = 'Building the camp…'
    fill.style.width = '80%'
    await new Promise((r) => setTimeout(r, 30))
    // multiplayer: the title screen asked to host or join (kept across reloads)
    // an invite link goes straight in when we know what to call them
    const link = this.linkCode()
    if (link && me().name) {
      writeIntent({ mode: 'join', code: link })
      this.clearLink()
    } else if (link) writeIntent(null)
    const intent = readIntent()
    let saved = null
    if (intent?.mode === 'join') {
      note.textContent = `Joining ${recentCamps().find((c) => c.code === intent.code)?.name || `camp ${intent.code}`}…`
      try {
        const who = me()
        this.net = new Session(this, 'client', intent.code, who)
        await this.net.join()
      } catch (e) {
        this.net?.close()
        this.net = null
        NET.role = 'solo'
        writeIntent(null)
        if (e.message === 'version' && this.freshPage(intent.code)) return
        this.joinFailed = joinError(e.message)
      }
    }
    if (this.net) {
      saved = S
    } else if (intent?.mode === 'host') {
      NET.role = 'host'
      NET.pid = me().pid
      saved = intent.fresh ? null : hasSave(MP_SAVE_KEY)
      if (saved) {
        load(saved)
        this.catchUp()
      } else {
        newGame()
        initSchedules()
        S.mode = intent.gameMode === 'once' ? 'once' : 'restock'
        setSite(intent.site || 'lumber')
        // keep the graphics settings from single player
        const solo = hasSave()
        if (solo?.settings) S.settings = { ...S.settings, ...solo.settings }
      }
      if (!S.mp) initMp(newCode(), { ...me(), name: intent.name || me().name })
    } else {
      saved = hasSave()
      if (saved) {
        load(saved)
        this.catchUp()
      } else {
        newGame()
        initSchedules()
      }
    }
    this.makeCity()
    // a first visit picks its graphics level from the graphics card: an
    // integrated chip starts on Medium (pixel ratio 1, lighter effects)
    if (!saved && !S.settings.qualityPicked) {
      S.settings.qualityPicked = true
      if (screenIs.phone && ((navigator.deviceMemory || 8) <= 3 || (navigator.hardwareConcurrency || 8) <= 4) && !screenIs.ios) S.settings.quality = 'low'
      else if (screenIs.touch || this.pipe.integratedGPU()) S.settings.quality = 'medium'
    }
    this.applySettings(true)
    this.base = new BaseScene(this)
    this.scene = this.base
    this.base.enter()
    view.input.handler = null
    fill.style.width = '100%'
    await new Promise((r) => setTimeout(r, 60))
    loading.remove()
    if (intent && (this.net || NET.role === 'host')) this.startNet(intent)
    else this.title(saved)
    // compile the shaders the camp will need while nothing is happening
    setTimeout(() => warmUp(this), 2500)
    view.input.onKey = (e) => {
      if (this.onKey(e)) e._handled = true
    }
    view.input.onPing = (x, y) => this.ping(x, y)
    // right-click belongs to the game everywhere, not just on the 3D view:
    // never the browser's menu (text fields keep theirs, for paste)
    window.addEventListener('contextmenu', (e) => {
      if (!e.target.closest?.('input, textarea, [contenteditable="true"]')) e.preventDefault()
    })
    initFps()
    const loop = (t) => {
      requestAnimationFrame(loop)
      if (paceFrame(t)) this.frame(t)
    }
    requestAnimationFrame(loop)
    this.startTicker()
    const unlock = () => {
      initAudio()
      initMusic()
    }
    window.addEventListener('pointerdown', unlock)
    window.addEventListener('keydown', unlock)
    // an iPhone lets sound start only once a finger comes up
    window.addEventListener('pointerup', unlock)
    window.addEventListener('click', unlock)
    window.addEventListener('beforeunload', (e) => {
      if (this.running) save()
      this.noteCamp()
      // Ctrl crouches in first person: a stray Ctrl+W asks before it closes
      if (this.fp?.active && this.fp.crouch) e.preventDefault()
    })
    // friends hear at once that this player has gone
    window.addEventListener('pagehide', () => {
      // a phone may never say beforeunload
      if (this.running && !this.leaving) save()
      this.net?.leaving()
    })
    // an invite link opened in a tab that already has the game
    window.addEventListener('hashchange', () => {
      if (!this.linkCode()) return
      if (this.running) save()
      if (me().name || this.running) location.reload()
      else this.showInvite(this.linkCode())
    })
    document.addEventListener('visibilitychange', () => document.hidden && this.running && save())
  }
  // The city is the same for the whole camp: its locations seed radio events.
  makeCity() {
    this.city = genCity(S.seed)
    setCity(this.city)
    S.cityLocs = this.city.locs.map((l) => ({ id: l.id, type: l.type, level: l.level, name: l.name, district: l.lot?.district || 'residential', ...(l.minor ? { minor: true } : {}) }))
  }
  // Let camp time pass in one go (travel to and from a run).
  fastForward(minutes) {
    let left = minutes / GAME_MIN_PER_SEC
    while (left > 0 && !S.over) {
      const step = Math.min(1, left)
      econTick(step)
      left -= step
    }
  }
  resize() {
    const w = window.innerWidth
    const hh = window.innerHeight
    const was = `${screenIs.phone}|${screenIs.side}|${screenIs.touch}`
    readScreen(w, hh)
    const turned = was !== `${screenIs.phone}|${screenIs.side}|${screenIs.touch}`
    this.pipe.resize(w, hh)
    view.camera.aspect = w / hh
    view.camera.updateProjectionMatrix()
    // the interface size, held down so the side bar still fits the window
    const want = S?.settings?.uiScale || 1
    // (a phone has its own layout, made to its size)
    const ui = screenIs.phone ? Math.min(want, 1.15) : Math.min(want, Math.max(0.9, (hh - 20) / 740))
    document.documentElement.style.setProperty('--ui', ui.toFixed(3))
    // the side bar is tall: it grows only while it stays clear of the top bar
    document.documentElement.style.setProperty('--navui', screenIs.phone ? 1 : Math.min(ui, Math.max(1, (hh - 150) / 730)).toFixed(3))
    if (turned) this.ui?.relayout()
    else this.ui?.coverLabels?.()
  }
  applySettings(first = false) {
    const st = S.settings
    // a guest's settings are their own, kept apart from the shared camp
    if (NET.role === 'client') {
      try {
        localStorage.setItem('holdout.mpsettings', JSON.stringify(st))
      } catch {}
    }
    setMusicVolume(st.music ?? 0.5)
    const q = st.quality || 'high'
    const tilt = st.tilt !== false
    this.pipe.setAutoRes(st.autoRes !== false)
    const changedQ = q !== this.pipe.quality || tilt !== this.pipe.tiltShift
    this.pipe.tiltShift = tilt
    if (changedQ || first) this.pipe.setQuality(q)
    this.resize()
    view.input.edgePan = st.edgePan !== false
    setSound(st.sound !== false)
    setVolume(st.volume ?? 0.8)
    if (this.base && !first) {
      this.base.atmo.setShadowSize(this.pipe.Q.shadow)
      this.base.world.grassCount = this.grassCount()
      this.base.world.rebuildGrass()
    }
  }
  // ---------------------------------------------------------------- title
  title(saved) {
    // the camp that was just left goes now that its embers are safely stored
    if (saved && justLeft()) {
      wipeSave()
      saved = null
    }
    const legacy = hasLegacy()
    this.savedCamp = saved
    const el = h(
      'div.title',
      h(
        'div.tcard',
        h('div.logo.huge', 'HOLDOUT'),
        h('p.tag', 'The city fell weeks ago. A handful of you got out. Keep them alive.'),
        h(
          'ul.tfeat',
          h('li', h('b', 'Scavenge by day. '), 'Lead your people into a dark, silent city. Every room is unknown until someone walks in, and every shot draws the dead.'),
          h('li', h('b', 'Hold the wall by night. '), 'The dead come at dusk. Build your camp, arm your crew and stand on the wall.'),
          h('li', h('b', 'Your camp lives on. '), 'It keeps working while you are away, and friends can join yours with a link.'),
          h('li', h('b', 'Grow a stronghold. '), 'Workshops, production lines, the old radio mast: a campaign for weeks, not hours.'),
        ),
        h(
          'div.tbtns',
          // a first camp starts straight away (the lumber yard, places restock);
          // where to camp and what is left of the city are for those who ask
          this.rejoinButton(saved),
          saved ? h('button.btn.big' + (this.lastShared(saved) ? '' : '.go'), { onclick: () => this.start(false) }, `${this.lastShared(saved) ? 'Solo camp' : 'Continue'} · Day ${day()}`) : legacy ? h('button.btn.go.big', { onclick: () => this.chooseMode() }, 'New camp') : h('button.btn.go.big', { onclick: () => ((S.mode = 'restock'), this.pickSite('lumber'), this.start(false)) }, 'Start'),
          saved ? h('button.btn.big.ghost', { onclick: (e) => this.confirmNew(e.currentTarget) }, 'New camp') : legacy ? null : h('button.btn.big.ghost', { onclick: () => this.chooseMode() }, 'Custom camp'),
          legacy ? legacyButton(this) : null,
          this.weeklyButton(),
          h('button.btn.big.ghost', { onclick: () => this.showLobby() }, 'Play with friends'),
          h('button.btn.big.ghost', { onclick: () => this.ui?.openSettings() ?? this.quickSettings() }, 'Settings'),
        ),
        h('p.fine', screenIs.touch ? 'Drag to look around, pinch to zoom, hold anything to see what it is. Progress saves in this browser.' : 'Progress saves in this browser.', this.countsNote()),
      ),
    )
    showArt(document.getElementById('hud'))
    document.getElementById('hud').append(el)
    this.titleEl = el
    this.artFrames = 0
    booted()
    // the camp behind the title is a backdrop: no name tags over it
    document.body.classList.add('at-title')
    view.rig.jump(56, 58, 54)
    sendPending()
    const again = takeNote('again')
    const next = takeNote('next')
    const from = saved || this.linkCode() || location.hash === '#weekly' ? null : arrival()
    if (from) return void this.showLegacy(from)
    if (next && !saved) return void this.chooseMode()
    if (again?.week === weekNo()) return void this.playWeekly(again)
    if (location.hash === '#weekly') this.showWeekly()
    if (this.joinFailed) this.showLobby(this.joinFailed)
    else if (this.linkCode()) this.showInvite(this.linkCode())
  }
  // A new camp: where, what is left of the city and, once a camp has ended,
  // what the ones before it left (ui/legacy.js).
  chooseMode() {
    sfx('click')
    const legacy = hasLegacy()
    this.swapCard((back) =>
      newCampCard(this, {
        back,
        legacy,
        start: (o) => {
          if (!legacy) return (S.mode = o.mode), this.pickSite(o.site), this.start(false)
          this.enterCamp(() => startCamp(o), 'Lighting the fire…').then(() => {
            used()
            reached('camp2')
          })
        },
      }),
    )
  }
  // Another card in place of the title card, until `back`.
  swapCard(make) {
    const card = this.titleEl.querySelector('.tcard')
    for (const el of [...this.titleEl.querySelectorAll('.tcard')]) if (el !== card) el.remove()
    card.hidden = true
    const el = make(() => (el.remove(), (card.hidden = false)))
    this.titleEl.append(el)
  }
  showLegacy(o = {}) {
    sfx('click')
    legacyTab('lessons')
    this.swapCard((back) => legacyCard(this, { back, ...o }))
  }
  // The camp is done with: back to the title screen for the next one.
  // One that paid its embers is only wiped there (title), so a browser that
  // loses what was stored last never loses both.
  nextCamp() {
    this.running = false
    if (!justLeft()) wipeSave()
    writeIntent(null)
    leaveNote('next', 1)
    this.reloadSoon()
  }
  // What was just stored gets a moment to land first, with nothing being
  // drawn: a browser busy drawing can lose it.
  reloadSoon() {
    this.leaving = true
    document.body.append(h('div.leaving'))
    setTimeout(() => location.reload(), 500)
  }
  // The multiplayer card, in place of the title card.
  showLobby(error = null, code = '') {
    const card = this.titleEl.querySelector('.tcard')
    card.hidden = true
    const lob = lobbyCard(this, { error, code, saved: !!hasSave(), back: () => (lob.remove(), (card.hidden = false)) })
    this.titleEl.append(lob)
  }
  // Opened from an invite link by someone new: a name, and in they go.
  async showInvite(code) {
    this.clearLink()
    if ((await carrierKind()) !== 'ws') return this.showLobby(null, code)
    const card = this.titleEl.querySelector('.tcard')
    card.hidden = true
    const inv = inviteCard(this, code, () => (inv.remove(), (card.hidden = false)))
    this.titleEl.append(inv)
  }
  linkCode() {
    return /^#join([A-Za-z0-9]{5})$/.exec(location.hash)?.[1].toUpperCase() || null
  }
  clearLink() {
    try {
      history.replaceState(null, '', location.pathname + location.search)
    } catch {
      location.hash = ''
    }
  }
  // Was the camp with friends the last thing played here?
  lastShared(saved) {
    const c = recentCamps()[0]
    return c && c.at > (saved?.saved || 0) ? c : null
  }
  rejoinButton(saved) {
    const c = this.lastShared(saved)
    if (!c) return null
    return h('button.btn.go.big', {
      onclick: async (e) => {
        const b = e.currentTarget
        b.disabled = true
        const why = await this.joinCamp(c.code)
        b.disabled = false
        if (why) this.showLobby(joinError(why), c.code)
      },
    }, `Rejoin ${c.name || c.code}`)
  }
  // The camp runs a newer build than this page: fetch it, once.
  freshPage(code) {
    try {
      if (+sessionStorage.getItem('holdout.fresh') > Date.now() - 60e3) return false
      sessionStorage.setItem('holdout.fresh', Date.now())
    } catch {
      return false
    }
    writeIntent({ mode: 'join', code })
    location.reload()
    return true
  }
  // ---------------------------------------------------------------- with friends
  // Each of these resolves with nothing when it worked, or with the reason.
  // Into a friend's camp from the title screen, without a reload.
  async joinCamp(code) {
    const known = recentCamps().find((c) => c.code === code)?.name
    const card = this.cover(`Joining ${known || `camp ${code}`}…`)
    const was = this.scene
    this.scene = null
    const net = new Session(this, 'client', code, me())
    try {
      await net.join()
    } catch (e) {
      net.close()
      NET.role = 'solo'
      NET.pid = null
      this.scene = was
      card.remove()
      if (e.message === 'version' && this.freshPage(code)) return null
      return e.message || 'offline'
    }
    this.net = net
    // that was about the solo camp
    this.awayReport = null
    try {
      this.rebuild()
      this.startNet({ mode: 'join' })
    } finally {
      card.remove()
    }
    return null
  }
  // A camp on the server: a new one, or `state`, one that lived elsewhere.
  async openShared({ state = null, code, name, mode, site }) {
    // a new one starts with your lessons, and with whoever is coming along
    const mine = !state && hasLegacy()
    if (mine) {
      const was = S
      try {
        state = startCamp({ mode, site })
      } finally {
        setState(was)
      }
    }
    const r = await this.sendCamp({ state: state && JSON.stringify(state), code, name, mode, site })
    if (r.why) return r.why
    if (mine) used()
    const why = await this.joinCamp(r.code)
    if (!why) setTimeout(() => this.ui.openInvite(), 900)
    return why
  }
  async sendCamp(o) {
    const p = me()
    try {
      const r = await serverCall({ op: 'create', pid: p.pid, pname: p.name, public: false, ...o })
      return r.op === 'created' ? { code: r.code } : { why: r.why || 'busy' }
    } catch {
      return { why: 'offline' }
    }
  }
  // Host in this browser (inside Claude, the single file, or by choice).
  async hostCamp({ fresh, mode, site, name }) {
    const old = fresh ? null : hasSave(MP_SAVE_KEY)
    await this.enterCamp(
      () => {
        NET.role = 'host'
        NET.pid = me().pid
        if (old) {
          load(old)
          this.catchUp()
        } else if (hasLegacy()) {
          startCamp({ mode, site })
          used()
        } else {
          newGame()
          initSchedules()
          S.mode = mode === 'once' ? 'once' : 'restock'
          setSite(site || 'lumber')
        }
        if (!S.mp) initMp(newCode(), me())
        if (name) S.mp.name = name
      },
      old ? 'Opening your camp…' : undefined,
      () => this.startNet({ mode: 'host' }),
    )
    return null
  }
  // Why this camp can't be opened to friends this minute, if it can't.
  shareWhyNot() {
    if (S.weekly) return 'The weekly challenge is played alone.'
    if (S.over) return 'This camp has fallen.'
    if (S.raid) return 'Not while the camp is under attack.'
    if (!this.titleEl && (this.scene !== this.base || this.mission || this.starting)) return 'Come back to camp first.'
    return null
  }
  // The camp being played right now opens its gates. It moves to the server
  // (or this browser starts hosting it) while it stays on screen: nothing
  // reloads, nothing is rebuilt. The solo save stays behind as a copy.
  async shareCamp({ name } = {}) {
    const no = this.shareWhyNot()
    if (no) return no
    const p = me()
    save()
    if ((await carrierKind()) !== 'ws') {
      if (this.titleEl) this.start()
      NET.role = 'host'
      NET.pid = p.pid
      initMp(newCode(), p)
      if (name) S.mp.name = name
      this.startNet({ mode: 'host' }, true)
      save()
      setTimeout(() => this.ui.openInvite(), 600)
      return null
    }
    const wasRunning = this.running
    this.running = false
    const back = (why) => {
      this.net?.close()
      this.net = null
      NET.role = 'solo'
      NET.pid = null
      this.running = wasRunning
      return why
    }
    const r = await this.sendCamp({ state: JSON.stringify(S), name: name || `${p.name}'s camp` })
    if (r.why) return back(r.why)
    if (this.titleEl) {
      this.start()
      this.running = false
    }
    this.net = new Session(this, 'client', r.code, p)
    this.net.adopt = true
    try {
      await this.net.join()
    } catch (e) {
      back(e.message)
      this.running = true
      return e.message
    }
    this.running = true
    this.startNet({ mode: 'join' }, true)
    setTimeout(() => this.ui.openInvite(), 500)
    return null
  }
  noteCamp() {
    if (NET.role === 'client' && this.net?.H && S?.mp) noteCamp({ code: this.net.code, name: S.mp.name || `${S.mp.players[S.mp.host]?.name || 'A friend'}'s camp`, day: day(), kind: S.mp.server ? 'server' : 'hosted' })
  }
  // Hosting or joining: straight into the camp, then open the connection.
  startNet(intent, playing = false) {
    if (!playing) this.start()
    this.coop = new Coop(this)
    // a reload of this tab comes straight back
    writeIntent(NET.role === 'host' ? { mode: 'host' } : { mode: 'join', code: this.net.code })
    if (NET.role === 'host') {
      this.net = new Session(this, 'host', S.mp.code, { ...me(), name: S.mp.players[me().pid]?.name || intent.name || me().name })
      if (!S.mp.players[NET.pid]) initMp(S.mp.code, me())
      this.net.host().then(
        () => !playing && this.ui.toast(`Hosting camp ${S.mp.code}. Friends join with this code.`, 'good'),
        (e) => this.ui.netProblem(e.message),
      )
    } else {
      this.noteCamp()
      if (!playing) this.ui.toast(S.mp.server ? `Welcome to ${S.mp.name || 'the camp'}` : `Joined ${S.mp.players[S.mp.host]?.name || 'the host'}'s camp`, 'good')
      // back after a while: what happened since
      const left = S.mp.players[NET.pid]?.left
      if (left != null && S.time - left >= 6 * 60) setTimeout(() => this.ui.sinceModal(left), 900)
    }
    this.ui.netReady()
    reached(NET.role === 'host' || S.mp.admin === NET.pid ? 'invite' : 'join')
  }
  // Leave a multiplayer camp for the title screen (the host saves first).
  leaveNet() {
    if (NET.role === 'host') save()
    this.noteCamp()
    this.net?.close()
    writeIntent(null)
    setTimeout(() => location.reload(), 250)
  }
  // A friend's co-op run sets out with some of this player's survivors:
  // build the same street and follow the leader's game.
  startCoopRemote(run) {
    if (this.mission || this.starting) return this.coop?.leave(run.id)
    const loc = this.city.locs.find((l) => l.id === run.locId)
    if (!loc) return
    if (this.scene === this.map) {
      this.map.close()
      this.scene = this.base
    }
    if (this.scene === this.base) this.baseCam = view.rig.save()
    this.base.cancelPlacing?.()
    this.ui.closePanel()
    this.ui.closeModal()
    this.ui.toggleBuild(false)
    this.ui.showCamp(false)
    const ids = Object.values(run.roster).flat()
    const lo = { ...run.loadout }
    if (lo.stash === -1) lo.stash = Infinity
    const card = this.missionCard(loc)
    setTimeout(() => {
      this.starting = false
      // the run may have ended while the card was going up
      if (this.coop.active?.id !== run.id) return this.missionFailed(card, null, 'The run was over before your squad got there.')
      try {
        this.mission = new Mission(this, loc, ids, { ...lo, coop: { run, role: 'joiner', seed: run.seed } })
      } catch (e) {
        return this.missionFailed(card, e)
      }
      this.enterMission(this.mission, card)
      this.coop.flushPending(this.mission)
    }, 40)
  }
  endCoopRemote(report) {
    const m = this.mission
    if (!m?.remote || m.ending) return
    m.ending = true
    m.over = true
    setTimeout(() => {
      m.dispose()
      this.mission = null
      this.scene = this.base
      if (this.baseCam) view.rig.restore(this.baseCam)
      this.base.enter()
      view.input.handler = this.base
      this.ui.showCamp(true)
      if (report?.title) this.ui.missionReport({ loot: {}, items: [], lost: [], injured: [], ...report })
      bus.emit('change')
    }, 600)
  }
  // ---------------------------------------------------------------- pings
  // Mark a spot for friends: in camp everyone sees it, on a co-op run the
  // friends on that run. Returns false when there is nobody to show.
  ping(sx = view.input.mouse.x, sy = view.input.mouse.y) {
    if (NET.role === 'solo' || !this.net || !this.running) return false
    const m = this.scene === this.mission && this.mission?.coop && !this.mission.over ? this.mission : null
    if (this.scene !== this.base && !m) return false
    const p = groundAt(sx, sy)
    if (!p) return false
    const now = performance.now()
    if (now - (this.lastPing || 0) < 600) return true
    this.lastPing = now
    const d = { k: 'ping', x: Math.round(p.x * 10) / 10, z: Math.round(p.z * 10) / 10, w: m ? m.coop.run.id : 'camp' }
    this.net.relay(m ? m.coopPeers() : '*', d)
    this.showPing(NET.pid, d)
    return true
  }
  showPing(pid, d) {
    if (!Number.isFinite(d.x) || !Number.isFinite(d.z)) return
    const m = this.mission
    const inCamp = d.w === 'camp' && this.scene === this.base && !this.titleEl
    const onRun = m && this.scene === m && m.coop?.run.id === d.w
    if (!inCamp && !onRun) return
    const P = playerOf(pid)
    this.pings.add(inCamp ? this.base.scene : m.scene, d.x, inCamp ? 0 : m.floorY(d.x, d.z), d.z, P?.color || '#e8dcc0', pid === NET.pid ? 'You' : P?.name || 'Someone')
    sfx('ping', 120)
  }
  // An always-on camp hands this player a horde to fight live for everyone.
  captainRaid(R) {
    // the host's word arrives before its diff saying so: trust the message
    if (this.scene !== this.base || this.mission || this.mapLoading || this.base.mode === 'raid') return false
    this.base.cancelPlacing()
    this.ui.closePanel()
    this.ui.closeModal()
    this.net.captain = true
    this.base.startRaid(R)
    S.raid.captain = NET.pid
    this.ui.toast('The horde is here and you have the defence. Everyone is watching.', 'bad')
    return true
  }
  netGone(why) {
    if (this.goneShown) return
    if (why === 'version' && this.freshPage(this.net.code)) return
    this.goneShown = true
    this.running = false
    this.ui?.netGone(why)
  }
  quickSettings() {
    this.ui = new UI(this)
    this.ui.showCamp(false)
    this.ui.openSettings()
  }
  // Asked in the page: some hosts never show the browser's own dialogs.
  confirmNew(btn) {
    if (day() >= MIN_DAYS) return btn ? (sfx('click'), this.swapCard((back) => moveOnTitle(this, { back }))) : this.ui?.openMoveOn()
    if (!btn) return this.ui?.confirm('Start a new camp?', 'Your current camp will be lost.', 'Start over', () => this.newGame(), { danger: true })
    if (btn.dataset.sure) return this.nextCamp()
    btn.dataset.sure = '1'
    btn.classList.add('danger')
    btn.textContent = `Lose this camp (day ${day()})?`
    sfx('select')
    setTimeout(() => {
      delete btn.dataset.sure
      btn.classList.remove('danger')
      btn.textContent = 'New camp'
    }, 5000)
  }
  // ---------------------------------------------------------------- the weekly challenge
  weeklyButton() {
    const n = weekNo()
    const b = weeklyBook()[n]
    const run = weeklySave()
    const sub = run ? 'Run in progress' : b?.rank ? `Place ${b.rank} of ${b.of}` : b?.best ? `Best ${b.best.toLocaleString('en')}` : weekly(n).name
    return h('button.btn.big.ghost.weekbtn', { onclick: () => this.showWeekly() }, h('i', { html: icon('star') }), h('span', 'Weekly challenge', h('small', sub)))
  }
  showWeekly() {
    sfx('click')
    const card = this.titleEl.querySelector('.tcard')
    card.hidden = true
    const w = weeklyCard(this, { back: () => (w.remove(), (card.hidden = false)) })
    this.titleEl.append(w)
  }
  playWeekly({ week, ticket, resume }) {
    return this.enterCamp(() => (resume ? load(resume) : startWeekly(week, ticket)), resume ? 'Back to the challenge…' : 'Setting up the week…').then(() => {
      if (!resume) this.ui.toast(`${weekly(week).name}: seven days. Your score is in the top bar.`, 'good')
    })
  }
  // The week is up, or the camp fell: the score is booked and handed in at
  // once, whatever is still going on, and the save is done with.
  weeklyCounted() {
    if (this.weekDone) return
    this.stopSkip('')
    reached('weekend')
    const got = bookRun()
    got.embers = payWeekly(S.weekly.week, tierOf(got.score)?.id)
    this.weekDone = { got, sent: handIn({ ticket: S.weekly.ticket, n: weeklyScore().n }) }
    wipeSave()
    if (this.scene !== this.base) (this.mission?.toast || this.ui.toast).call(this.mission?.toast ? this.mission : this.ui, 'The week is up: your score is in. Come home to see it.', 'good')
  }
  // Back in camp with nothing going on: the results.
  weeklyOver() {
    this.weekShown = true
    this.running = false
    this.base.cancelPlacing?.()
    this.ui.toggleBuild(false)
    weeklyEnd(this.ui, this.weekDone.got, this.weekDone.sent)
  }
  // Back to the title screen, or straight into another go.
  async leaveWeekly(again = false) {
    if (again) {
      const n = weekNo()
      try {
        leaveNote('again', { week: n, ticket: await ticketFor(n) })
      } catch {}
    } else if (this.running) save()
    this.running = false
    this.reloadSoon()
  }
  // From the title screen into another camp, without loading the page again:
  // `setup` puts the camp in place, the scene is rebuilt round it.
  async enterCamp(setup, text = 'Building the camp…', go = () => this.start()) {
    const card = this.cover(text)
    await new Promise((r) => setTimeout(r, 60))
    const mine = S.settings
    this.awayReport = null
    try {
      setup()
      S.settings = { ...S.settings, ...mine }
      this.rebuild()
      go()
    } finally {
      card.remove()
    }
  }
  cover(text) {
    const card = h('div.loading', h('div.ld-card', h('div.logo.big', 'HOLDOUT'), h('span', text)))
    document.getElementById('hud').append(card)
    return card
  }
  // The scene for the camp now in S, in place of the one before.
  rebuild() {
    this.makeCity()
    this.map = null
    this.base.dispose()
    this.base = new BaseScene(this)
    this.scene = this.base
    this.applySettings(true)
    this.base.enter()
  }
  // A new camp's site: its stores, and the land drawn round it.
  pickSite(id) {
    setSite(id)
    if (id === 'lumber') return
    this.base.dispose()
    this.base = new BaseScene(this)
    this.scene = this.base
    this.base.enter()
  }
  // On the website, say what is counted and where to turn it off.
  countsNote() {
    const el = h('span')
    onServer().then((yes) => yes && (el.textContent = ' Anonymous play counts help improve it; Settings turns them off.'))
    return el
  }
  start() {
    initAudio()
    initMusic()
    sfx('click')
    this.titleEl?.remove()
    this.titleEl = null
    dropArt()
    document.body.classList.remove('at-title')
    if (!this.ui) this.ui = new UI(this)
    this.ui.showCamp(true)
    view.input.handler = this.base
    this.running = true
    this.bindEvents()
    save()
    if (S.weekly) reached('weekly')
    else campOpened()
    if (S.time < 9 * 60 && day() === 1 && !S.weekly) setTimeout(() => this.ui.toast('Click a station to see its workers, or press B to build.'), 1200)
    if (this.awayReport) {
      const r = this.awayReport
      this.awayReport = null
      setTimeout(() => this.ui.awayModal(r), 600)
    }
  }
  newGame() {
    wipeSave()
    writeIntent(null)
    this.reloadSoon()
  }
  // While the game is closed the crew keeps working, at a fraction of the
  // pace: two hours away is a day's production, up to three days. The camp
  // clock stands still, so no horde ever hits an empty camp.
  catchUp() {
    const away = (Date.now() - (S.saved || Date.now())) / 1000
    if (away < 120) return
    const sim = Math.min(away / OFFLINE_DIV, OFFLINE_MAX_DAYS * SEC_PER_DAY)
    const before = { ...S.res }
    const keep = { time: S.time, weather: { ...S.weather } }
    for (let left = sim; left > 0; left -= 1) econTick(Math.min(1, left), { offline: true })
    S.time = keep.time
    S.weather = keep.weather
    const diff = Object.entries(S.res).map(([k, v]) => [k, v - (before[k] || 0)]).filter(([, v]) => Math.abs(v) >= 1).sort((a, b) => Math.abs(b[1]) - Math.abs(a[1]))
    const hrs = away / 3600
    this.awayReport = { away, days: sim / SEC_PER_DAY, diff }
    log(`While you were away (${hrs >= 1 ? `${hrs.toFixed(1)} h` : `${Math.round(away / 60)} min`}) the crew kept working: ${diff.slice(0, 6).map(([k, v]) => `${v > 0 ? '+' : ''}${Math.round(v)} ${RES[k].name.toLowerCase()}`).join(', ') || 'nothing much changed'}.`, 'story')
  }
  bindEvents() {
    if (this.bound) return
    this.bound = true
    bus.on('recruit', () => {
      sfx('radio')
      if (this.scene === this.base && !S.raid) this.ui.toast('Someone is waiting at the gate.', 'story')
      notify('Someone is at the gate', 'A survivor wants to join the camp.')
    })
    bus.on('raidWarn', (intel) => {
      sfx('alarm')
      this.ui.toast(`${intel.name} within the hour! Get your defenders home.`, 'bad')
      notify('The horde is coming', `${intel.name} within the hour. Get your defenders home.`)
    })
    bus.on('raidStart', (R) => {
      notify('The horde is here', `${R.count} infected at the wall.`)
      if (this.scene === this.base && !this.map?.isOpen) {
        this.ui.closePanel()
        this.ui.closeModal()
        this.base.startRaid(R)
        S.speed = Math.max(1, S.speed || 1)
      } else {
        // the squad is out: the camp fights on its own
        autoResolveRaid(R)
        scheduleRaid()
      }
    })
    bus.on('raidResolved', (r) => {
      const rep = { ...r, won: r.ratio >= 0.55, killed: Math.round(r.count * Math.min(1, r.ratio)) }
      if (this.scene !== this.base) {
        this.mission?.toast?.(`A horde of ${r.count} hit the camp while you were out!`, 'bad')
        this.pendingRaidReport = rep
      } else this.ui.raidReport(rep)
    })
    // liberating the city: districts and milestones, and the end of it all
    bus.on('district', (d) => this.ui.toast(`${DISTRICTS[d] || 'A district'} is clear. People came out of hiding with supplies.`, 'good'))
    bus.on('liberation', (m) => {
      if (m.at < 1) return this.ui.toast(`Liberation: ${m.name}. ${m.desc}`, 'good')
      sfx('complete')
      save()
      backupSave()
      setTimeout(() => this.ui.cityVictory(), 900)
    })
    bus.on('victory', ({ held }) => {
      sfx('complete')
      save()
      backupSave()
      setTimeout(() => this.ui.victory(held), 900)
    })
    bus.on('signalPhase', (p) => {
      if (p >= 5) this.ui.toast('The Signal reaches the coast. Every dead thing in the city heard it too. Hold one more night.', 'bad')
      else this.ui.toast(`The Signal: phase ${p} complete`, 'good')
    })
    bus.on('gameover', () => {
      if (!S.weekly) reached('fell')
      if (S.weekly) {
        weeklyFell()
        return this.weeklyCounted()
      }
      this.running = false
      // a camp of your own leaves its embers now; a shared one the last of them
      if (NET.role === 'solo') this.fallen = bank('fell')
      else payShare()
      this.ui.gameOver()
    })
    bus.on('weeklyDone', () => this.weeklyCounted())
    bus.on('victory', () => {
      reached('victory')
      payShare()
    })
    bus.on('death', (s) => this.ui.toast(`${s.first} is dead.`, 'bad'))
    bus.on('achievement', (a) => {
      sfx('levelup')
      const n = payFeat(a.id)
      this.ui.toast(`Achievement: ${a.name}. ${a.desc}${n ? ` ${n} embers.` : ''}`, 'good')
    })
    bus.on('birthday', (s) => this.ui.toast(`It's ${s.first}'s birthday: ${s.age} today.`, 'good'))
    bus.on('happening', (e) => this.ui.toast(e.kind === 'feast' ? 'A big haul came home: throw a feast? (see the brief)' : `${e.name} is gone. Hold a funeral? (see the brief)`, e.kind === 'feast' ? 'good' : ''))
    bus.on('newDay', () => {
      save()
      backupSave()
      const n = payShare()
      if (n) this.ui.toast(`Dawn. ${n} ember${n === 1 ? '' : 's'} for your legacy.`, 'good')
      else if (NET.role === 'solo' && !S.weekly && day() === MIN_DAYS && !hasLegacy()) this.ui.toast('This camp will leave something behind now, whatever happens to it. See Legacy in the menu.', 'story')
    })
  }
  // First person on or off, in the scene in play (a run, the camp).
  toggleFirstPerson(on = !this.fp.active) {
    if (!on) {
      if (this.fp.active) this.fp.exit(false, this.fp.host !== this.scene)
      return false
    }
    const sc = this.scene
    if (this.titleEl || this.ending || !sc?.fpCan) return false
    if (!sc.fpCan()) {
      const msg = sc.fpWhyNot?.() || 'Nobody here can be played in first person right now.'
      if (sc.toast) sc.toast(msg)
      else this.ui?.toast(msg, '')
      return false
    }
    this.ui?.closePanel?.()
    return this.fp.enter(sc)
  }
  // ---------------------------------------------------------------- input
  onKey(e) {
    if (e.key === 'Enter' && e.altKey) {
      e.preventDefault()
      toggleFullscreen(this.ui)
      return true
    }
    if (this.titleEl) return false
    // ` or F5: first person and back
    if ((e.code === 'Backquote' || e.key === '`' || e.key === 'F5') && !e.ctrlKey && !e.metaKey && !e.altKey) {
      e.preventDefault?.()
      if (!e.repeat) this.toggleFirstPerson()
      return true
    }
    if (this.ui?.onKey(e)) return true
    const k = e.key
    if (k.toLowerCase() === 'q' && !e.ctrlKey && !e.metaKey && this.ping()) return true
    if (this.scene === this.base && !S.raid && !this.base.placing) {
      if (k === ' ') {
        e.preventDefault()
        this.setSpeed(S.speed ? 0 : this.lastSpeed || 1)
        return true
      }
      if (k === '1' || k === '2' || k === '3') {
        this.setSpeed({ 1: 1, 2: 2, 3: 4 }[k])
        return true
      }
      if (k === '4') {
        this.skipAhead()
        return true
      }
      if ((k === 'z' || k === 'Z') && (e.ctrlKey || e.metaKey) && this.lastPlaced) {
        e.preventDefault?.()
        this.undoPlace()
        return true
      }
    }
    return false
  }
  setSpeed(v) {
    this.skip = null
    if (NET.role === 'client') {
      if (!this.net?.canPace()) return this.ui?.toast('The camp’s admin sets the pace while they are here.', '')
      this.net.setSpeed(v)
      sfx('click')
      return
    }
    if (S.raid && v > 1) v = 1
    if (v) this.lastSpeed = v
    S.speed = v
    sfx('click')
    this.ui?.updateTop()
  }
  // Skip ahead: the camp runs fast until the build is done, or to dawn (or
  // dusk); a horde getting close, someone at the gate, a call from the city
  // or a new problem stops it early.
  skipAhead() {
    if (NET.role === 'client') return this.ui?.toast('Only the host can skip ahead.', '')
    if (this.skip) return this.stopSkip('')
    if (!S || S.raid || this.scene !== this.base || S.over) return
    const I = raidIntel()
    if (I && I.in < 90) return this.ui?.toast('The horde is too close to skip ahead.', 'bad')
    const hr = hour()
    const building = this.isBuilding()
    const night = hr >= 18 || hr < 6
    const d0 = Math.floor(S.time / DAY_MIN) * DAY_MIN
    this.skip = {
      building,
      until: building ? null : d0 + (hr < 6 ? 6 * 60 : hr >= 18 ? DAY_MIN + 6 * 60 : 18 * 60),
      why: night ? 'dawn' : 'dusk',
      prev: S.speed || 1,
      bad: alerts(this.ui).filter((a) => a.sev === 'bad').map((a) => a.key),
      evs: this.liveEvents(),
      wev: eventNow()?.id,
      boss: bossNow()?.kind,
      gate: !!S.recruit?.pending,
      cap: S.time + DAY_MIN,
      t: 0,
    }
    S.speed = SKIP_SPEED
    sfx('click')
    this.ui?.toast(building ? 'Skipping ahead until the build is done' : `Skipping ahead to ${this.skip.why}`, '')
    this.ui?.updateTop()
  }
  isBuilding() {
    return S.stations.some((st) => st.building && !st.building.owed) || !!S.fence.building || !!S.expanding
  }
  liveEvents() {
    return (S.events || []).filter((e) => e.expires > S.time).map((e) => e.locId + ':' + e.kind)
  }
  stopSkip(msg, kind = '') {
    if (!this.skip) return
    if (S.speed === SKIP_SPEED) S.speed = this.skip.prev
    this.skip = null
    if (msg) this.ui?.toast(msg, kind)
    if (msg && document.hidden) notify('Holdout', msg)
    this.ui?.updateTop()
  }
  checkSkip(dt) {
    const k = this.skip
    if (!k || (k.t -= dt) > 0) return
    k.t = 0.2
    if (S.speed !== SKIP_SPEED) return (this.skip = null)
    if (S.raid || S.over || this.scene !== this.base) return this.stopSkip('')
    if (this.ui.modalRoot.children.length) return this.stopSkip('')
    const I = raidIntel()
    if (I && I.in < 60) return this.stopSkip(`Stopped: ${I.known ? I.name : 'the horde'} is an hour out.`, 'bad')
    if (S.recruit?.pending && !k.gate) return this.stopSkip('Stopped: someone is at the gate.', 'good')
    if (this.liveEvents().some((e) => !k.evs.includes(e))) return this.stopSkip('Stopped: a call came in from the city.', '')
    if (eventNow() && eventNow().id !== k.wev) return this.stopSkip(`Stopped: ${EVENTS[eventNow().kind].name}`, '')
    if (bossNow() && bossNow().kind !== k.boss) return this.stopSkip('')
    const fresh = alerts(this.ui).find((a) => a.sev === 'bad' && !k.bad.includes(a.key))
    if (fresh) return this.stopSkip(`Stopped: ${fresh.text}.`, 'bad')
    if (k.building && !this.isBuilding()) return this.stopSkip('Skipped ahead: the build is done.', 'good')
    if (k.until != null && S.time >= k.until) return this.stopSkip(`Skipped ahead to ${k.why}.`, 'good')
    if (S.time >= k.cap) return this.stopSkip('Skipped a whole day.', '')
  }
  // ---------------------------------------------------------------- camp actions
  placeStation(type, x, z, rot) {
    const cost = buildCost(type)
    if (!canAfford(cost)) {
      this.ui.toast('Not enough resources', 'bad')
      sfx('error')
      return false
    }
    pay(cost)
    const st = newStation(type, x, z, rot)
    sfx('build')
    this.lastPlaced = { ids: [st.id], at: performance.now() }
    this.ui.toast(`${STATIONS[type].name}: construction started`, '', { label: 'Undo', fn: () => this.undoPlace() })
    return true
  }
  // Changed your mind: a station (or a whole copied line) placed in the last
  // few seconds comes back down with everything it cost.
  undoPlace() {
    const L = this.lastPlaced
    this.lastPlaced = null
    if (!L || performance.now() - L.at > UNDO_MS) return
    const list = S.stations.filter((x) => L.ids.includes(x.id) && x.level === 0 && x.building)
    if (!list.length) return
    for (const st of list) {
      for (const s of workersOf(st)) s.job = null
      for (const l of (S.links || []).filter((x) => x.from === st.id || x.to === st.id)) removeLink(l, 1)
      if (!st.building.owed) gain(costTo(st.type, st.building.to))
    }
    S.stations = S.stations.filter((x) => !list.includes(x))
    const gone = new Set(list.map((x) => x.id))
    S.beltPlans = (S.beltPlans || []).filter((p) => ![p.st, p.from, p.to].some((id) => gone.has(id)))
    bus.emit('stations')
    bus.emit('change')
    sfx('click')
    this.ui.toast(`${list.length > 1 ? `${list.length} stations` : STATIONS[list[0].type].name} taken down, cost returned`)
  }
  // ---------------------------------------------------------------- scenes
  openMap(locId) {
    if (S.raid) return this.ui.toast('Not while the camp is under attack!', 'bad')
    if (this.mapLoading) return
    this.base.cancelPlacing()
    this.ui.closePanel()
    this.ui.toggleBuild(false)
    const go = () => {
      this.ui.showCamp(false)
      this.baseCam = view.rig.save()
      this.map.open()
      this.scene = this.map
      view.input.handler = this.map
      const loc = locId && this.city.locs.find((l) => l.id === locId)
      if (loc) this.map.select(loc)
    }
    if (this.map) return go()
    // first visit: build the city behind a short loading card
    this.mapLoading = true
    const card = h('div.loading.soft', h('div.ld-card', h('div.logo', 'ASHFORD'), h('span', 'Surveying the city…')))
    document.getElementById('hud').append(card)
    setTimeout(() => {
      let ok = false
      try {
        this.map = new CityMap(this)
        ok = true
      } finally {
        if (!ok) {
          card.remove()
          this.mapLoading = false
        }
      }
      // its shaders and geometry get ready behind the card too
      const r = this.pipe.renderer
      const show = () => {
        if (!this.mapLoading) return
        preRender(r, this.map.scene, view.camera)
        card.remove()
        this.mapLoading = false
        go()
      }
      compileFor(r, this.map.scene, view.camera).then(show)
      setTimeout(show, 6000)
    }, 60)
  }
  closeMap() {
    this.map?.close()
    this.scene = this.base
    view.rig.restore(this.baseCam)
    this.base.enter()
    view.input.handler = this.base
    this.ui.showCamp(true)
  }
  startMission(loc, ids, loadout = {}) {
    if (!loadout.coop && this.coop?.joined) this.coop.leave()
    this.map?.close()
    this.ui.showCamp(false)
    // alone, the trip there passes in a blink; with friends, time is shared
    if (NET.role === 'solo') this.fastForward(loadout.travel || 0)
    // the card goes up first and the street is built behind it
    const card = this.missionCard(loc)
    setTimeout(() => {
      this.starting = false
      try {
        runStart(ids.map((id) => getS(id)))
        this.mission = new Mission(this, loc, ids, loadout)
      } catch (e) {
        this.missionFailed(card, e)
        return
      }
      const run = loadout.coop?.run
      if (run) this.net?.say(null, `${Object.keys(run.roster).map((p) => S.mp.players[p]?.name || 'Someone').join(' and ')} set out together for ${loc.name} with ${ids.length} survivors.`)
      else if (NET.role !== 'solo') this.net?.say(null, `${this.net.name} set out for ${loc.name} with ${ids.length} ${ids.length === 1 ? 'survivor' : 'survivors'}.`)
      this.enterMission(this.mission, card)
      completeGoal('firstRun')
      save()
    }, 40)
  }
  missionCard(loc) {
    this.scene = null
    view.input.handler = null
    this.starting = true
    const card = h('div.loading.soft', h('div.ld-card', h('div.logo', loc?.name || 'The city'), h('span', 'Heading in…')))
    document.getElementById('hud').append(card)
    return card
  }
  // a street that could not be built: back to camp rather than stuck
  missionFailed(card, e, why = 'The squad could not get there. Try again.') {
    if (e) console.error('holdout: the run could not start', e)
    card?.remove()
    this.starting = false
    this.mission = null
    this.scene = this.base
    if (this.baseCam) view.rig.restore(this.baseCam)
    this.base.enter()
    view.input.handler = this.base
    this.ui.showCamp(true)
    this.ui.toast(why, 'bad')
  }
  // The street is built; its shaders compile in the background behind a
  // short card (a street has dozens, and compiling them in the first frame
  // froze the game), then the run begins.
  enterMission(m, card = this.missionCard(m.loc)) {
    this.starting = false
    let done = false
    const go = () => {
      if (done) return
      done = true
      card.remove()
      if (this.mission !== m || m.over) return
      this.scene = m
      view.input.handler = m
    }
    // one still update first: the street sets up its torches and the sky's
    // light on its first frame, and shaders depend on both
    try {
      m.update(0)
    } catch {}
    compileFor(this.pipe.renderer, m.scene, view.camera).then(() => {
      if (done || this.mission !== m) return
      preRender(this.pipe.renderer, m.scene, view.camera)
      // let the card paint over that before the street appears
      setTimeout(go, 30)
    })
    // never wait on it for long
    setTimeout(go, 6000)
  }
  endMission(report) {
    const m = this.mission
    // there and back again
    if (S.stats && m.loadout?.km) S.stats.km = (S.stats.km || 0) + m.loadout.km * 2
    // the vehicle comes home a little more worn
    const v = vehicleOf(m.loadout?.vehId)
    if (v) {
      v.out = false
      wearVehicle(v, m.loadout.km || 1)
      bus.emit('vehicles')
    }
    setTimeout(() => {
      m.dispose()
      this.mission = null
      if (NET.role === 'solo') this.fastForward(m.loadout?.travel || 0)
      else this.net?.say(null, `${this.net.name}'s squad ${report.result === 'extracted' ? 'made it home from' : report.result === 'wiped' ? 'was lost at' : 'came back from'} ${m.loc?.name || 'the city'}.`)
      this.scene = this.base
      if (this.baseCam) view.rig.restore(this.baseCam)
      this.base.enter()
      this.base.fence.openGate(8)
      view.input.handler = this.base
      this.ui.showCamp(true)
      this.ui.missionReport(report)
      if (this.pendingRaidReport) {
        this.ui.raidReport(this.pendingRaidReport)
        this.pendingRaidReport = null
      }
      if (this.ui.bossLater) {
        bossBanner(this.ui, this.ui.bossLater)
        this.ui.bossLater = null
      }
      bus.emit('change')
      save()
    }, report.result === 'extracted' ? 400 : 1600)
  }
  // ---------------------------------------------------------------- loop
  // A hidden tab gets no animation frames. With friends connected the camp
  // must not stop, so a tiny worker clock keeps the simulation and the
  // connection going (without drawing) while the tab is in the background.
  startTicker() {
    try {
      const src = URL.createObjectURL(new Blob(['setInterval(() => postMessage(0), 100)'], { type: 'text/javascript' }))
      this.ticker = new Worker(src)
      this.ticker.onmessage = () => {
        if (document.hidden && this.net && this.running) this.frame(performance.now(), true)
      }
    } catch {
      this.ticker = null
    }
  }
  frame(t, hidden = false) {
    if (this.leaving) return
    const dt = Math.max(0, Math.min(hidden ? 1 : 0.1, (t - this.last) / 1000))
    if (!hidden) fpsFrame(t - this.last)
    this.last = t
    const inBase = this.scene === this.base
    // On a run the camp clock slows so a run costs hours, not half a day.
    // With friends the camp keeps one pace for everyone, set by the host.
    const mp = NET.role !== 'solo'
    const speed = this.running ? (mp ? (S.raid ? 1 : S.speed ?? 1) : inBase ? (S.raid ? 1 : S.speed ?? 1) : this.mission ? 0.35 : S.speed ?? 1) : 1
    const paused = mp ? !speed : this.mission?.paused || (inBase && speed === 0)
    const simDt = dt * (speed || 0)
    if (this.running && !paused && simDt > 0 && NET.role === 'client') this.net.guestTick(simDt)
    else if (this.running && !paused && simDt > 0) {
      // the camp's economy steps ten times a second, not every frame: the
      // same time passes, at a fraction of the cost in a big late-game camp
      this.econAcc = (this.econAcc || 0) + simDt
      if (this.econAcc >= 0.1 || S.raid) {
        let left = this.econAcc
        this.econAcc = 0
        while (left > 0) {
          const step = Math.min(0.25, left)
          econTick(step)
          left -= step
        }
      }
      this.saveT -= dt
      if (this.saveT <= 0) {
        this.saveT = 20
        save()
      }
      // achievements: a look every few seconds
      this.achT = (this.achT ?? 3) - dt
      if (this.achT <= 0) {
        this.achT = 3
        checkAchievements()
      }
    }
    this.net?.update(dt)
    if (NET.role === 'client' && (this.noteT = (this.noteT ?? 60) - dt) <= 0) {
      this.noteT = 60
      this.noteCamp()
    }
    if (this.skip) this.checkSkip(dt)
    if (this.weekDone && !this.weekShown && inBase && !S.raid && !this.starting) this.weeklyOver()
    if (hidden) {
      // a horde fight still plays out (and streams to friends) unseen, and
      // so does a run this player leads for friends
      if (S.raid && this.scene === this.base) this.base.update(dt, simDt)
      else if (this.mission?.coop && !this.mission.remote && this.scene === this.mission) this.mission.update(Math.min(dt, 0.1))
      return
    }
    if (this.ending) {
      // the camera drifts slowly round what is left
      view.rig.follow = null
      view.rig.yawGoal += dt * 0.05
      view.rig.distGoal = Math.min(view.rig.fitDist(view.rig.maxDist) * 0.8, view.rig.distGoal + dt * 1.5)
    } else if (!this.titleEl && !this.fp.active) view.input.update(dt)
    else if (this.titleEl) view.rig.yawGoal += dt * 0.04
    // first person drives the camera itself (and leaves if the scene changed
    // under it: off to the map, home from a run)
    if (this.fp.active && this.fp.host !== this.scene) this.fp.exit(true, true)
    if (this.fp.active) this.fp.update(dt)
    else view.rig.update(dt)
    // the title picture covers the camp: once it has been drawn a few times
    // (which readies its shaders) there is no need to go on
    if (this.titleEl && artOn() && this.artFrames++ > 40) return void this.titleMusic(dt)
    const scene = this.scene
    // a moment of slow motion (the last of a horde falling)
    let slow = 1
    if (this.slowmo > 0) {
      this.slowmo -= dt
      slow = 0.3
    }
    if (scene) {
      scene.update(dt * slow, (this.titleEl ? dt : simDt) * slow)
      if (scene.render) scene.render(dt)
      else this.pipe.render(scene.scene, view.camera, dt)
      this.pings.update(dt, scene.scene)
      view.labels.update(dt, view.camera, scene.scene)
      this.pipe.adapt(dt)
    }
    this.ui?.update(dt)
    this.titleMusic(dt)
  }
  titleMusic(dt) {
    this.moodT = (this.moodT ?? 0) - dt
    if (this.moodT <= 0) {
      this.moodT = 0.5
      setMood(this.musicMood())
    }
  }
  // What the soundtrack should be playing.
  musicMood() {
    if (this.titleEl || !S) return 'menu'
    if (this.ending) return 'night'
    const h = hour()
    const dark = h >= 20 || h < 5.5
    if (this.mission && this.scene === this.mission) return this.mission.hordeOn ? 'danger' : 'tense'
    if (S.raid) return 'danger'
    if (this.scene === this.base) {
      const I = raidIntel()
      if (I && I.in < 60) return 'tense'
    }
    return dark ? 'night' : 'calm'
  }
}

const game = new Game()
window.__holdout = game
window.__view = view
// handles for tests and profiling
window.__dbg = { compileFor, soundLog, killSurvivor, boss: sightBoss, event: startEvent, choose }
Object.defineProperty(window, '__S', { get: () => S })
window.__belts = belts
window.__state = stateMod
window.__econ = econMod
window.__story = storyMod
window.__recon = reconMod
window.__weather = WX
game.boot()
