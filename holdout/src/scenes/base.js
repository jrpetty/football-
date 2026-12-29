// The camp scene. Terrain and the world around it, the wall and gate, every
// station, the people living here, building placement, expansion plots,
// day/night lighting with a pool of real lights, weather, and horde attacks
// (raid logic lives in baseraid.js).
import { CampEvents } from './baseevents.js'
import * as THREE from 'three'
import { Atmosphere, nightFactor, isNight } from '../render/sky.js'
import { FX, tickFlames } from '../render/fx.js'
import { view, pickAt, groundAt, toScreen, isFinger } from '../render/view.js'
import { screenIs, buzz } from '../core/touch.js'
import { setNightGlow, WEATHER, THIN } from '../render/materials.js'
import { wind } from '../render/terrain.js'
import { Grid, BLOCK } from '../core/grid.js'
import { BaseWorld } from './baseworld.js'
import { FenceView } from './basefence.js'
import { StationView } from './basestation.js'
import { StationBatcher } from './basebatch.js'
import { CampPeople } from './basepeople.js'
import { RaidMixin } from './baseraid.js'
import { RaidNetMixin } from './raidnet.js'
import { netMarkers } from '../ui/netui.js'
import { BeltMixin, nearestPod } from './basebelts.js'
import { BaseFPMixin } from './basefp.js'
import { WorksMixin } from './baseworks.js'
import { isDefense } from '../game/defense.js'
import { campTier } from '../game/state.js'
import { DefenseMixin } from './basedefense.js'
import { CopyMixin } from './basecopy.js'
import { stationModel } from '../models/stations.js'
import { makeSurvivorCharacter } from '../world/agents.js'
import { STATIONS, RES, EXPANSIONS } from '../game/data.js'
import { NET, S, BASE, bounds, hour, stationSize, workersOf, gateTiles, expansionAvailable, expansionCost, season, leafTurn } from '../game/state.js'
import { power } from '../game/economy.js'
import { sfx, setAmbience } from '../core/audio.js'
import { bus, h, rand, clamp, fmt } from '../core/util.js'
import { icon } from '../ui/icons.js'

export const GHOST_OK = new THREE.MeshStandardMaterial({ color: '#9ae6a0', emissive: '#3a8a4a', emissiveIntensity: 0.5, transparent: true, opacity: 0.55, depthWrite: false })
export const GHOST_BAD = new THREE.MeshStandardMaterial({ color: '#ff8a8a', emissive: '#a02020', emissiveIntensity: 0.6, transparent: true, opacity: 0.5, depthWrite: false })
const LIGHTS = 6
const _tint = new THREE.Vector3(1, 1, 1)

export class BaseScene {
  constructor(game) {
    this.game = game
    this.scene = new THREE.Scene()
    this.atmo = new Atmosphere(this.scene, game.pipe.renderer, { shadowSize: game.pipe.Q.shadow })
    this.fx = new FX(this.scene)
    this.grid = new Grid(BASE.W, BASE.H)
    this.world = new BaseWorld(this, { seed: S.seed % 100000, grass: game.grassCount() })
    this.fence = new FenceView(this)
    this.stationViews = new Map()
    this.batcher = new StationBatcher(this.scene)
    this.people = new CampPeople(this)
    this.squad = []
    this.zombies = []
    this.wanderers = []
    this.placing = null
    this.hovered = null
    this.selected = null
    this.selectedPerson = null
    this.t = 0
    this.time = 0
    this.mode = 'base'
    // dynamic lights
    this.lights = []
    for (let i = 0; i < LIGHTS; i++) {
      const l = new THREE.PointLight('#ffb060', 0, 10, 1.8)
      l.position.set(0, -20, 0)
      this.scene.add(l)
      this.lights.push(l)
    }
    this.spots = []
    for (let i = 0; i < 4; i++) {
      const s = new THREE.SpotLight('#f0f4ff', 0, 30, 0.6, 0.5, 1.4)
      s.position.set(0, -20, 0)
      this.scene.add(s, s.target)
      this.spots.push(s)
    }
    // the first-person torch, there from the start (off): a light added later
    // would make every material in the camp compile its shader again
    this.fpTorchL = new THREE.SpotLight('#fff2dc', 0, 22, 0.55, 0.55, 1.3)
    this.fpTorchL.castShadow = false
    this.fpTorchL.position.set(0, -20, 0)
    this.scene.add(this.fpTorchL, this.fpTorchL.target)
    this.cursor = this.makeCursor()
    this.plotLabels = new Map()
    this.offs = []
    const on = (ev, fn) => this.offs.push(bus.on(ev, fn))
    on('stations', () => {
      this.world.buildPennants()
      this.syncStations()
      this.syncBelts?.()
    })
    on('built', (st) => {
      this.syncStations()
      const v = this.stationViews.get(st.id)
      if (v && this.active) {
        this.fx.dust(new THREE.Vector3(v.cx, 0.4, v.cz), 14, '#b8a888')
        this.fx.burst(new THREE.Vector3(v.cx, 1.2, v.cz), '#c8b88a', 18, 3, 1, 3)
        sfx('complete')
      }
      this.repaint()
    })
    on('fence', () => this.fence.refresh())
    on('change', () => this.people.sync())
    on('nickname', () => this.people.sync())
    on('recruitJoined', () => {
      this.fence.openGate(8)
      this.people.sync()
    })
    on('produced', (st, out) => this.showProduce(st, out))
    on('stride', (st) => st && this.strideFx(st))
    on('mended', (st, i, k) => this.onMended(st, i, k))
    on('medal', () => this.world.buildPennants())
    on('milestone', () => {
      this.world.buildPennants()
      const t = campTier()
      if (this.tierWas != null && t > this.tierWas) this.celebrate(3 + t)
      this.tierWas = t
    })
    this.tierWas = campTier()
    on('expanded', () => this.onExpanded())
    on('expansions', () => this.world.refresh(true))
    on('links', () => this.syncBelts())
    on('lineDone', () => this.active && this.lineDone())
    on('vehicles', () => this.world.buildVehicles())
    this.syncStations()
    this.initWorks()
    this.initBelts()
    this.fence.refresh()
    this.repaint()
    this.world.refresh(true)
    this.world.rebuildGrass()
    this.world.buildDecor()
    this.people.sync()
    this.events = new CampEvents(this)
  }
  dispose() {
    for (const off of this.offs) off()
    this.events?.dispose()
    this.disposeBelts()
    view.labels.clearScene(this.scene)
    this.atmo.dispose()
    this.batcher.dispose()
    this.game.pipe.forget(this.scene)
  }
  get active() {
    return this.game.scene === this
  }
  get rightClickCommands() {
    return !!S.raid
  }
  enter() {
    const b = bounds()
    view.rig.minDist = 9
    view.rig.maxDist = 78
    view.rig.setBounds(b.x0 - 14, b.z0 - 14, b.x1 + 14, b.z1 + 18)
    if (!this.entered) {
      const fire = S.stations.find((s) => s.type === 'campfire')
      view.rig.jump(fire ? fire.x + 2 : 56, fire ? fire.z + 3 : 58, 42)
    }
    this.entered = true
    this.snowInit = false
    this.leafInit = false
    this.syncStations()
    this.people.sync()
    this.fence.refresh()
  }
  repaint() {
    this.world.repaint()
  }
  onExpanded() {
    this.fence.refresh()
    this.repaint()
    this.world.refresh(true)
    this.world.rebuildGrass()
    this.clearDecorGrid()
    this.world.buildDecor()
    const b = bounds()
    view.rig.setBounds(b.x0 - 14, b.z0 - 14, b.x1 + 14, b.z1 + 18)
    sfx('complete')
  }

  clearDecorGrid() {
    const g = this.grid
    for (let i = 0; i < g.owner.length; i++) if (g.owner[i] === 'decor') {
      g.cost[i] = 0
      g.opaque[i] = 0
      g.owner[i] = null
    }
  }

  // ---------------------------------------------------------------- stations
  syncStations() {
    const seen = new Set()
    // clear station tiles, then re-block current footprints
    const g = this.grid
    for (let i = 0; i < g.owner.length; i++) {
      const o = g.owner[i]
      if (o && typeof o === 'object' && o.type) {
        g.cost[i] = 0
        g.opaque[i] = 0
        g.owner[i] = null
      }
    }
    for (const st of S.stations) {
      seen.add(st.id)
      let v = this.stationViews.get(st.id)
      if (!v) {
        v = new StationView(this, st)
        this.stationViews.set(st.id, v)
      } else {
        v.st = st
        v.refresh()
      }
      const [w, d] = stationSize(st)
      g.fillRect(st.x, st.z, w, d, BLOCK, 0, st)
    }
    for (const [id, v] of this.stationViews) {
      if (!seen.has(id)) {
        v.dispose()
        this.stationViews.delete(id)
      }
    }
  }
  showProduce(st, out) {
    if (!this.active || view.rig.dist > 48) return
    if (!out || !Object.keys(out).length) return
    const v = this.stationViews.get(st.id)
    if (!v) return
    this.workMade(st, v, out)
    const [k, n] = Object.entries(out)[0]
    view.labels.float(this.scene, new THREE.Vector3(v.cx, 2.4, v.cz), `<i class="ri" style="--c:${RES[k].color}">${icon(k === 'pammo' || k === 'rammo' || k === 'shells' ? 'ammo' : k) || ''}</i>+${n} ${RES[k].short || RES[k].name}`, 'res')
  }

  // ---------------------------------------------------------------- placement
  // Where the player points in camp, for friends to see: x, z, and what they
  // are about to put down there. Null when the pointer is off the ground.
  pointer() {
    if (!this.active || this.game.scene !== this || this.game.fp?.active) return null
    const P = this.placing
    if (P?.type && P.tx != null) return [P.tx + STATIONS[P.type].size[P.rot & 1] / 2, P.tz + STATIONS[P.type].size[1 - (P.rot & 1)] / 2, P.type, P.rot]
    const M = view.input.mouse
    if (!M.inside) return null
    const p = groundAt(M.x, M.y)
    return p && Math.abs(p.x) < 400 && Math.abs(p.z) < 400 ? [Math.round(p.x * 10) / 10, Math.round(p.z * 10) / 10] : null
  }
  makeCursor() {
    const g = new THREE.Group()
    const tiles = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.MeshBasicMaterial({ color: '#7cc36a', transparent: true, opacity: 0.28, depthWrite: false }))
    tiles.rotation.x = -Math.PI / 2
    tiles.position.y = 0.04
    g.add(tiles)
    const edge = new THREE.LineSegments(new THREE.EdgesGeometry(new THREE.BoxGeometry(1, 0.02, 1)), new THREE.LineBasicMaterial({ color: '#c8ffb0' }))
    edge.position.y = 0.05
    g.add(edge)
    g.userData = { tiles, edge }
    g.visible = false
    this.scene.add(g)
    return g
  }
  startPlacing(type, move = null) {
    this.cancelPlacing()
    const ghost = stationModel(type, move ? move.level : 1)
    ghost.traverse((o) => {
      if (o.isMesh) {
        o.material = GHOST_OK
        o.castShadow = false
        o.receiveShadow = false
        o.userData.pick = null
      }
    })
    this.scene.add(ghost)
    const rot = move ? move.rot || 0 : 0
    this.placing = { type, rot, ghost, x: 0, z: 0, ok: false, move }
    ghost.rotation.y = (rot * Math.PI) / 2
    this.cursor.visible = true
    this.game.ui?.hoverTip(null)
    if (move) {
      const v = this.stationViews.get(move.id)
      if (v) v.setVisible(false)
    }
    const r = view.canvas.getBoundingClientRect()
    if (screenIs.touch) {
      // no cursor to follow: start on free ground in the middle of the view,
      // or where it already stands
      if (move) {
        const [w, d] = stationSize(move)
        this.updatePlacingAt(move.x + w / 2, move.z + d / 2)
      } else this.placeNear()
    } else this.updatePlacing(view.input.mouse.x || r.width / 2, view.input.mouse.y || r.height / 2)
    this.game.ui?.showPlaceBar(STATIONS[type].name, !!move)
  }
  // Put the ghost on the nearest free ground to the middle of the screen (or
  // to where it is now).
  placeNear(from = groundAt(window.innerWidth / 2, window.innerHeight * 0.45)) {
    const P = this.placing
    const at = from || { x: view.rig.target.x, z: view.rig.target.z }
    this.updatePlacingAt(at.x, at.z)
    if (P.ok || P.paste) return
    const [w0, d0] = STATIONS[P.type].size
    const [w, d] = P.rot & 1 ? [d0, w0] : [w0, d0]
    let best = null
    let bd = 1e9
    for (let i = -22; i <= 22; i++)
      for (let j = -22; j <= 22; j++) {
        const q = i * i + j * j
        if (q < bd && this.canPlace(P.tx + i, P.tz + j, w, d, P.move)) {
          bd = q
          best = [P.tx + i, P.tz + j]
        }
      }
    if (!best) return
    this.updatePlacingAt(best[0] + w / 2, best[1] + d / 2)
    // a long way off: bring it into view
    const s = toScreen({ x: best[0] + w / 2, y: 0.5, z: best[1] + d / 2 })
    if (s.behind || s.x < 40 || s.x > window.innerWidth - 40 || s.y < 120 || s.y > window.innerHeight - 200) view.rig.focus(best[0] + w / 2, best[1] + d / 2)
  }
  cancelPlacing() {
    this.grab = null
    this.endSelectTool()
    this.cancelCopyTool()
    if (!this.placing) return
    if (this.placing.move) {
      const v = this.stationViews.get(this.placing.move.id)
      if (v) v.setVisible(true)
    }
    this.scene.remove(this.placing.ghost)
    if (this.placing.paste) this.endPaste()
    this.hideReach()
    this.placing = null
    this.cursor.visible = false
    this.game.ui?.hidePlaceBar()
  }
  rotatePlacing() {
    if (!this.placing) return
    if (this.placing.paste) return this.turnPaste()
    this.placing.rot = (this.placing.rot + 1) & 3
    this.placing.ghost.rotation.y = (this.placing.rot * Math.PI) / 2
    this.updatePlacingAt(this.placing.x, this.placing.z)
    sfx('click')
  }
  updatePlacing(sx, sy) {
    const p = groundAt(sx, sy)
    if (p) this.updatePlacingAt(p.x, p.z)
  }
  updatePlacingAt(px, pz) {
    const P = this.placing
    if (P.paste) return this.updatePaste(px, pz)
    const [w0, d0] = STATIONS[P.type].size
    const [w, d] = P.rot & 1 ? [d0, w0] : [w0, d0]
    const x = Math.round(px - w / 2)
    const z = Math.round(pz - d / 2)
    P.x = px
    P.z = pz
    P.tx = x
    P.tz = z
    P.ok = this.canPlace(x, z, w, d, P.move)
    P.ghost.position.set(x + w / 2, 0, z + d / 2)
    this.showReach(P.type, P.move ? P.move.level : 1, x + w / 2, z + d / 2)
    const mat = P.ok ? GHOST_OK : GHOST_BAD
    if (P.mat !== mat) {
      P.mat = mat
      P.ghost.traverse((o) => o.isMesh && (o.material = mat))
    }
    const c = this.cursor
    c.position.set(x + w / 2, 0, z + d / 2)
    c.userData.tiles.scale.set(w, d, 1)
    c.userData.edge.scale.set(w, 1, d)
    c.userData.tiles.material.color.set(P.ok ? '#7cc36a' : '#d8384a')
    c.userData.edge.material.color.set(P.ok ? '#c8ffb0' : '#ff9a9a')
    this.game.ui?.placeOk(P.ok)
  }
  canPlace(x, z, w, d, move = null) {
    const b = bounds()
    if (x < b.x0 + 2 || z < b.z0 + 2 || x + w > b.x1 - 1 || z + d > b.z1 - 1) return false
    // keep a lane open from the gate
    const g = gateTiles(b)
    if (x < g[2] + 3 && x + w > g[0] - 2 && z + d > b.z1 - 5) return false
    // belts in the way are re-routed round it once it's down
    const grid = this.grid
    for (let i = x - 1; i <= x + w; i++) {
      for (let j = z - 1; j <= z + d; j++) {
        const own = grid.owner[grid.i(i, j)]
        const isMe = move && own === move
        const inner = i >= x && i < x + w && j >= z && j < z + d
        if (inner && !isMe && !grid.open(i, j)) return false
        if (!inner && own && typeof own === 'object' && own.type && !isMe) return false
      }
    }
    return true
  }
  confirmPlacing(keep = false) {
    const P = this.placing
    if (!P || !P.ok) {
      sfx('error')
      return false
    }
    if (P.paste) return this.confirmPaste(keep)
    const [pw, pd] = P.rot & 1 ? [STATIONS[P.type].size[1], STATIONS[P.type].size[0]] : STATIONS[P.type].size
    const under = this.beltsUnder(P.tx, P.tz, pw, pd, P.move || null)
    if (P.move) {
      const st = P.move
      st.x = P.tx
      st.z = P.tz
      st.rot = P.rot
      this.cancelPlacing()
      this.syncStations()
      this.afterMove(st)
      this.rerouteAround(under)
      this.repaint()
      sfx('build')
      bus.emit('change')
      return true
    }
    const ok = this.game.placeStation(P.type, P.tx, P.tz, P.rot)
    if (ok) {
      this.rerouteAround(under)
      this.repaint()
      if (!keep) this.cancelPlacing()
      else if (screenIs.touch) this.placeNear({ x: P.x, z: P.z })
    }
    return ok
  }

  // ---------------------------------------------------------------- expansions
  updatePlots() {
    const want = new Set()
    for (const X of EXPANSIONS) {
      const building = S.expanding?.id === X.id
      if (!building && !expansionAvailable(X.id)) continue
      want.add(X.id)
      let L = this.plotLabels.get(X.id)
      if (!L) {
        const el = h('div.plot', { onclick: () => this.game.ui?.openExpansion(X.id) }, h('div.pl-name'), h('div.pl-sub'), h('div.sl-bar', h('i')))
        L = view.labels.add(el, new THREE.Vector3(), { offsetY: 0.6, scene: this.scene, maxDist: 110 })
        this.plotLabels.set(X.id, L)
      }
      const r = this.world.expansionLand(X.id)
      L.pos.set((r.x0 + r.x1) / 2, this.world.terrain.heightAt((r.x0 + r.x1) / 2, (r.z0 + r.z1) / 2), (r.z0 + r.z1) / 2)
      const el = L.el
      el.querySelector('.pl-name').textContent = building ? `Clearing ${X.name}` : `+ ${X.name}`
      const bar = el.querySelector('.sl-bar')
      if (building) {
        bar.style.display = ''
        bar.firstChild.style.width = `${(1 - S.expanding.left / S.expanding.total) * 100}%`
        el.querySelector('.pl-sub').textContent = ''
      } else {
        bar.style.display = 'none'
        const c = expansionCost(X.id)
        el.querySelector('.pl-sub').textContent = Object.entries(c).map(([k, v]) => `${fmt(v)} ${RES[k].short || RES[k].name.toLowerCase()}`).join(' · ')
      }
      el.classList.toggle('building', building)
    }
    for (const [id, L] of this.plotLabels) {
      if (!want.has(id)) {
        L.remove()
        this.plotLabels.delete(id)
      }
    }
  }

  // ---------------------------------------------------------------- the gate visitor
  updateVisitor(dt) {
    const p = S.recruit.pending
    if (p && !S.raid) {
      if (!this.visitor || this.visitor.id !== p.s.id) {
        this.removeVisitor()
        const ch = makeSurvivorCharacter(p.s)
        const g = gateTiles()
        const b = bounds()
        ch.root.position.set(g[1] + 0.5 + rand(-0.6, 0.6), 0, b.z1 + 2.8)
        ch.root.rotation.y = Math.PI
        ch.root.traverse((o) => {
          if (o.isMesh) {
            o.castShadow = true
            o.userData.pick = { type: 'visitor' }
          }
        })
        this.scene.add(ch.root)
        const el = h('div.alabel.visitor', { onclick: () => this.game.ui?.showRecruit() }, h('span.nm', 'Someone at the gate'))
        this.visitor = { id: p.s.id, ch, label: view.labels.add(el, () => ch.root.position, { offsetY: 2.3, scene: this.scene }) }
      }
      this.visitor.ch.update(dt, Math.sin(this.t * 0.4) > -0.3 ? 'wave' : 'idle', {})
    } else this.removeVisitor()
  }
  removeVisitor() {
    if (!this.visitor) return
    this.scene.remove(this.visitor.ch.root)
    this.visitor.label.remove()
    this.visitor.ch.dispose()
    this.visitor = null
  }

  // ---------------------------------------------------------------- input
  pickables() {
    const list = [...this.stationViews.values()].map((v) => v.group)
    for (const v of this.beltViews.values()) list.push(v.group)
    list.push(...this.podGroups())
    for (const w of this.people.workers) list.push(w.root)
    if (this.visitor) list.push(this.visitor.ch.root)
    if (this.events) list.push(...this.events.picks())
    if (this.world.vehGroup) list.push(...this.world.vehGroup.children)
    return list
  }
  // Shift+drag (or the copy tool) draws a box round stations
  onPress(x, y, e) {
    if (isFinger(e) && !S.raid) {
      if (this.placing) return this.grabGhost(x, y)
      // a belt can be drawn straight from pod to pod
      if (this.beltTool) return this.pullBelt(x, y)
      if (this.linking) return false
      if (this.selectTool) return this.startBox(x, y)
    }
    if (e.button !== 0 || S.raid || this.placing || this.linking || this.beltTool || !(e.shiftKey || this.copyTool)) return false
    return this.startBox(x, y)
  }
  onDragMove(x, y) {
    if (this.grab) return this.dragGhost(x, y)
    if (this.pulling) return this.linking && this.onLinkHover(x, y)
    this.dragBox(x, y)
  }
  onRelease(x, y, moved) {
    if (this.grab) return void (this.grab = null)
    if (this.pulling) {
      this.pulling = false
      if (moved && this.linking) this.offerLink(x, y)
      return
    }
    this.endBox(moved)
  }
  onDragCancel() {
    this.grab = null
    this.pulling = false
    this.box?.el.remove()
    this.box = null
  }
  // dragging one of these to the edge of the screen moves the view with it
  dragPans() {
    return !!(this.grab || this.pulling)
  }
  // ---- a finger on the ghost: it follows, held by where it was grabbed
  grabGhost(x, y) {
    const P = this.placing
    const g = groundAt(x, y)
    if (!g) return false
    const [w, d] = P.paste ? [P.L.w, P.L.d] : P.rot & 1 ? [...STATIONS[P.type].size].reverse() : STATIONS[P.type].size
    const cx = P.tx + w / 2
    const cz = P.tz + d / 2
    // small things get a bigger handle
    const r = Math.max(1.4, view.rig.dist * 0.04)
    if (Math.abs(g.x - cx) > w / 2 + r || Math.abs(g.z - cz) > d / 2 + r) return false
    this.grab = { dx: cx - g.x, dz: cz - g.z }
    return true
  }
  dragGhost(x, y) {
    const P = this.placing
    const g = P && groundAt(x, y)
    if (!g) return
    const was = P.tx * 4096 + P.tz
    this.updatePlacingAt(g.x + this.grab.dx, g.z + this.grab.dz)
    if (P.tx * 4096 + P.tz !== was) buzz(5)
  }
  // Holding a finger on something: what a mouse learns by hovering. A
  // building is picked up instead, ready to be put somewhere else.
  onHold(x, y) {
    if (S.raid || this.placing || this.linking || this.beltTool || this.copyTool || this.selectTool) return false
    const pk = pickAt(x, y, this.pickables())?.pick
    if (pk?.type === 'station' && !pk.st.building && !STATIONS[pk.st.type].fixed) {
      this.game.ui.closePanel()
      this.startPlacing(pk.st.type, pk.st)
      sfx('select')
      return this.grabGhost(x, y) ? 'drag' : true
    }
    this.hoverT = 0
    this.onHover(x, y)
    this.hovered = null
    this.game.ui?.fadeTip()
    return !!pk
  }
  // Choosing several stations with a finger: tap each, or drag a box.
  startSelectTool() {
    this.cancelPlacing()
    this.cancelLinking()
    this.cancelBeltTool()
    this.game.ui?.closePanel()
    this.select(null)
    this.multi = new Set()
    this.selectTool = true
    this.game.ui?.showLinkBar('Select stations', 'Tap each one, or drag a box round them', () => this.endSelectTool(), null, null, 'select')
    sfx('click')
  }
  endSelectTool(open = false) {
    if (!this.selectTool) return
    this.selectTool = false
    this.game.ui?.hideLinkBar()
    if (open && this.multi?.size) this.game.ui?.openMulti()
    else this.multi?.clear()
  }
  onSelectTap(x, y) {
    const pk = pickAt(x, y, [...this.stationViews.values()].map((v) => v.group))?.pick
    if (pk?.type !== 'station') return
    if (this.multi.has(pk.st.id)) this.multi.delete(pk.st.id)
    else this.multi.add(pk.st.id)
    sfx('select')
    buzz()
    this.game.ui?.selectCount(this.multi.size)
  }
  onTap(x, y, e) {
    if (this.copyTool) return this.onCopyTap(x, y, e)
    if (this.selectTool) return this.onSelectTap(x, y)
    if (this.linking) return this.onLinkTap(x, y, e)
    if (this.beltTool) {
      if (e.button === 2) return this.cancelBeltTool()
      const ph = this.podHit(x, y)
      if (ph) return this.startFromPod(ph.st, ph.p)
      return
    }
    if (this.placing) {
      // a finger taps to say where; the Place button (or a tap on the ghost)
      // puts it down, so a stray touch never builds anything
      if (e.touch) {
        if (this.grabGhost(x, y)) {
          this.grab = null
          return void this.confirmPlacing()
        }
        sfx('click')
        return this.updatePlacing(x, y)
      }
      this.updatePlacing(x, y)
      if (e.button === 2) return this.cancelPlacing()
      this.confirmPlacing(e.shift)
      return
    }
    if (S.raid) return this.mode === 'raid' ? this.onRaidTap(x, y, e) : this.mirrorTap(x, y, e)
    if (e.button === 2) return
    const hit = pickAt(x, y, this.pickables())
    const pk = hit?.pick
    if (pk?.type === 'visitor') {
      this.game.ui?.showRecruit()
      sfx('click')
    } else if (pk?.type === 'event') {
      this.game.ui?.openEvent()
      sfx('click')
    } else if (pk?.type === 'trophy') {
      this.game.ui?.openHorde()
      sfx('click')
    } else if (pk?.type === 'station') {
      // Shift-click: build a selection to work on all at once
      if (e.shift || e.ctrl) {
        this.multi ??= new Set()
        if (this.selected && !this.multi.size) this.multi.add(this.selected)
        if (this.multi.has(pk.st.id)) this.multi.delete(pk.st.id)
        else this.multi.add(pk.st.id)
        this.select(null)
        sfx('select')
        if (this.multi.size >= 2) this.game.ui?.openMulti()
        else if (this.multi.size === 1) this.game.ui?.openStation([...this.multi][0])
        else this.game.ui?.closePanel()
        return
      }
      this.multi?.clear()
      this.select(pk.st.id)
      this.game.ui?.openStation(pk.st.id)
      sfx('click')
    } else if (pk?.type === 'person') {
      this.selectedPerson = pk.s.id
      this.game.ui?.openSurvivor(pk.s.id)
      sfx('click')
    } else if (pk?.type === 'vehicle') {
      this.game.ui?.openMotorPool()
      sfx('click')
    } else if (pk?.type === 'pods') {
      const p = this.podHit(x, y)
      if (p) this.startFromPod(p.st, p.p)
      else {
        this.select(pk.st.id)
        this.game.ui?.openStation(pk.st.id)
      }
      sfx('click')
    } else if (pk?.type === 'belt') {
      // a belt opens its own panel; where it was clicked is where a splitter would go
      const l = pk.link
      const tx = Math.floor(hit.point.x)
      const tz = Math.floor(hit.point.z)
      let on = false
      for (let i = 0; i < l.tiles.length; i += 2) if (l.tiles[i] === tx && l.tiles[i + 1] === tz) on = true
      this.select(null)
      this.game.ui?.openBelt(l, on ? [tx, tz] : null)
      sfx('click')
    } else {
      const p = groundAt(x, y)
      const b = bounds()
      const nearFence = p && (Math.abs(p.x - b.x0 - 0.5) < 1.2 || Math.abs(p.x - b.x1 - 0.5) < 1.2 || Math.abs(p.z - b.z0 - 0.5) < 1.2 || Math.abs(p.z - b.z1 - 0.5) < 1.2) && p.x > b.x0 - 1 && p.x < b.x1 + 2 && p.z > b.z0 - 1 && p.z < b.z1 + 2
      const plot = p && this.plotAt(p.x, p.z)
      if (nearFence) this.game.ui?.openFence()
      else if (plot) this.game.ui?.openExpansion(plot)
      else {
        this.select(null)
        this.selectedPerson = null
        this.game.ui?.closePanel()
      }
    }
  }
  plotAt(x, z) {
    for (const X of EXPANSIONS) {
      if (!expansionAvailable(X.id) && S.expanding?.id !== X.id) continue
      const r = this.world.expansionLand(X.id)
      if (x > r.x0 && x < r.x1 && z > r.z0 && z < r.z1) return X.id
    }
    return null
  }
  select(id) {
    this.selected = id
    const st = id && S.stations.find((x) => x.id === id)
    if (st && isDefense(st)) this.reachOf(st)
    else if (!this.placing) this.hideReach()
  }
  onHover(x, y) {
    if (this.placing) return this.updatePlacing(x, y)
    if (this.linking) return this.onLinkHover(x, y)
    if (this.beltTool) {
      const ph = this.podHit(x, y)
      document.body.style.cursor = ph ? 'pointer' : ''
      this.game.ui?.hoverTip(ph ? this.podTip(ph.st, ph.p) : null, x, y)
      return
    }
    const now = performance.now()
    if (now - (this.hoverT || 0) < 60) return
    this.hoverT = now
    if (S.raid) return this.mode === 'raid' || this.aiming ? this.onRaidHover?.(x, y) : null
    const hit = pickAt(x, y, this.pickables())
    const pk = hit?.pick
    this.hovered = pk?.type === 'station' ? pk.st.id : null
    document.body.style.cursor = pk ? 'pointer' : ''
    let tip = null
    if (pk?.type === 'station') {
      const st = pk.st
      const D = STATIONS[st.type]
      const ws = workersOf(st)
      const status = st.building ? `Under construction · ${Math.round((1 - st.building.left / st.building.total) * 100)}%` : st.stalled || (ws.length ? ws.map((s) => s.first).join(', ') : D.workers[Math.max(0, st.level - 1)] ? 'Nobody assigned' : D.desc.split('.')[0] + '.')
      tip = `<b>${D.name}${st.level ? ` <em>L${st.level}</em>` : ''}</b><span>${status}</span>`
    } else if (pk?.type === 'person') {
      const s = pk.s
      tip = `<b>${s.name}</b><span>${s.status === 'injured' ? 'Injured' : s.job ? STATIONS[S.stations.find((x) => x.id === s.job)?.type]?.name || '' : 'No job'}</span>`
    } else if (pk?.type === 'visitor') tip = '<b>Someone at the gate</b><span>Click to talk</span>'
    else if (pk?.type === 'event' || pk?.type === 'trophy') tip = this.events.tip(pk)
    else if (pk?.type === 'belt') tip = this.beltTip(pk.link)
    else if (pk?.type === 'pods') {
      const p = nearestPod(pk.st, hit.point.x, hit.point.z)
      tip = p ? this.podTip(pk.st, p) : null
    }
    else if (pk?.type === 'vehicle') {
      const v = (S.vehicles || []).find((x) => x.id === pk.id)
      if (v) tip = `<b>${v.name}</b><span>${v.broken ? 'Dead: needs a battery, tyres and parts' : `Condition ${Math.round(v.cond)}%`}</span><small>Click for the motor pool</small>`
    }
    this.game.ui?.hoverTip(tip, x, y)
  }
  onKey(e) {
    if (e._handled) return
    const k = e.key.toLowerCase()
    if ((k === 'c' || k === 'v') && (e.ctrlKey || e.metaKey)) return this.onCopyKey(k, e)
    if (this.copyTool) {
      if (k === 'escape') this.cancelCopyTool()
      return
    }
    if (this.linking) {
      if (k === 'escape') this.cancelLinking(this.linking.fromPanel)
      if (k === 'backspace' && this.linking?.via.length) this.popBend()
      return
    }
    if (this.beltTool) {
      if (k === 'escape') this.cancelBeltTool()
      return
    }
    if (this.placing) {
      if (k === 'r') this.rotatePlacing()
      if (k === 'escape') this.cancelPlacing()
      if (k === 'enter') this.confirmPlacing()
      return
    }
    if (S.raid) return this.onRaidKey?.(e)
  }

  // ---------------------------------------------------------------- lights
  updateLights(dt, night) {
    const anchors = []
    for (const v of this.stationViews.values()) v.lightAnchors(night, anchors)
    if (night > 0.25) for (const p of this.world.decorLights || []) anchors.push({ x: p.x + 0.44, y: 1.95, z: p.z, color: '#ffb060', intensity: 2 * night, dist: 7 })
    this.events?.lights(night, anchors)
    this.nightLights(anchors)
    const f = view.rig.target
    for (const a of anchors) a.score = a.intensity / (1 + ((a.x - f.x) ** 2 + (a.z - f.z) ** 2) / 300)
    anchors.sort((a, b) => b.score - a.score)
    for (let i = 0; i < this.lights.length; i++) {
      const L = this.lights[i]
      const a = anchors[i]
      if (!a || a.score < 0.05) {
        L.intensity = 0
        L.position.y = -20
        continue
      }
      L.position.set(a.x, a.y, a.z)
      L.color.set(a.color)
      L.distance = a.dist * 1.2
      const fl = a.flicker ? 0.82 + Math.sin(this.t * 13 + i) * 0.08 + Math.sin(this.t * 7.7 + i * 3) * 0.1 : 1
      L.intensity = a.intensity * 2.2 * fl
    }
    // floodlights sweep the perimeter at night when powered
    const pinfo = power()
    const floods = night > 0.3 ? S.stations.filter((st) => st.type === 'floodlight' && pinfo.powered.has(st.id)) : []
    const b = bounds()
    const cx = (b.x0 + b.x1) / 2
    const cz = (b.z0 + b.z1) / 2
    this.spots.forEach((sp, i) => {
      const st = floods[i]
      if (!st) {
        sp.intensity = 0
        sp.position.y = -20
        return
      }
      const x = st.x + 0.5
      const z = st.z + 0.5
      const dx = x - cx
      const dz = z - cz
      const dl = Math.hypot(dx, dz) || 1
      sp.position.set(x, 3.6, z)
      sp.target.position.set(x + (dx / dl) * 12, 0, z + (dz / dl) * 12)
      sp.intensity = 60 * night
      const v = this.stationViews.get(st.id)
      const lamp = v?.pivots?.lamp
      if (lamp) lamp.rotation.y = Math.atan2(dx, dz)
    })
  }

  // ---------------------------------------------------------------- loop
  update(dt, simDt) {
    this.t += dt
    this.time += simDt
    const hr = hour()
    const night = nightFactor(hr)
    this.atmo.setWeather(S.weather?.type || 'clear')
    const a = this.atmo.update(hr, view.rig.target, view.rig.dist, dt)
    this.game.pipe.exposure = a.exposure
    // a Blood Moon stains the night red, from an hour before it comes
    const bm = night * (S.raid?.blood ? 1 : S.nextRaid?.blood && S.nextRaid.at - S.time < 90 ? clamp(1 - (S.nextRaid.at - S.time) / 90, 0, 1) : 0)
    this.bloodK = (this.bloodK || 0) + (bm - (this.bloodK || 0)) * Math.min(1, dt * 0.8)
    _tint.set(1 + this.bloodK * 0.32, 1 - this.bloodK * 0.22, 1 - this.bloodK * 0.26)
    this.game.pipe.grade(this.scene, { saturation: a.saturation * 1.2 * (1 + this.bloodK * 0.2), tint: _tint })
    setNightGlow(night)
    tickFlames(this.t)
    wind.time.value = this.t
    wind.strength.value = S.weather?.type === 'rain' ? 1.8 : S.weather?.type === 'overcast' ? 1.3 : 1
    const rain = S.weather?.type === 'rain' ? 1 : 0
    const snowing = S.weather?.type === 'snow' ? 1 : 0
    this.fx.setLight(1 - night * 0.8)
    this.fx.setRain(rain * 0.9, view.rig.target)
    this.fx.setSnow(snowing, view.rig.target)
    // snow settles through winter and melts in spring
    const snowGoal = season().heat ? (snowing ? 1 : 0.72) : 0
    if (!this.snowInit) {
      WEATHER.uSnow.value = snowGoal
      this.snowInit = true
    }
    WEATHER.uSnow.value += (snowGoal - WEATHER.uSnow.value) * Math.min(1, simDt * 0.012)
    WEATHER.uSnowHole.value.set(0, 0, 0, 0)
    WEATHER.uAutumn.value += (leafTurn() - WEATHER.uAutumn.value) * (this.leafInit ? Math.min(1, simDt * 0.01) : 1)
    this.leafInit = true
    this.world.terrain.material.userData.uniforms.uWet.value += ((rain ? 0.85 : 0) - this.world.terrain.material.userData.uniforms.uWet.value) * Math.min(1, dt * 0.05)
    if (this.world.refresh()) this.repaintT = 0
    this.world.cull(view.camera, this.atmo.sun, view.rig.target)
    if (S.expanding) {
      this.repaintT = (this.repaintT ?? 0) - dt
      if (this.repaintT <= 0) {
        this.repaintT = 4
        this.repaint()
      }
    }
    this.fence.update(dt)
    const ctx = {
      simDt,
      // first person: no roof lifts off for a camera that is not up there
      camDist: this.fpOn ? 80 : view.rig.dist,
      focus: view.rig.target,
      hovered: this.hovered,
      selected: this.selected,
      multi: this.multi,
      night,
      nearCam: (x, z) => Math.hypot(x - view.rig.target.x, z - view.rig.target.z) < view.rig.dist * 1.1 + 10,
    }
    for (const v of this.stationViews.values()) {
      if (v.key !== `${v.st.level}|${v.st.building?.to || 0}${v.st.building?.owed ? 'w' : ''}|${v.st.rot}|${v.st.x},${v.st.z}`) v.refresh()
      v.update(dt, ctx)
    }
    this.updateLights(dt, night)
    this.updateBelts(dt, simDt)
    this.updateWorks(dt, simDt)
    this.updateFlares(dt)
    this.updateRises(dt)
    this.tickDefenseViews(dt)
    // a guest's camp mirrors the host's: raids arrive as a stream, and the
    // stragglers at the wall belong to the host's simulation
    const captain = this.game.net?.captain
    if (NET.role === 'client' && !captain) {
      if (S.raid || this.mirror) this.updateMirror(dt)
      if (!S.raid) this.people.update(dt, simDt)
    } else if (S.raid && this.mode === 'raid') {
      this.updateRaid(simDt)
      if (NET.role === 'host' || captain) this.raidStream(dt)
    } else if (S.raid) {
      // the host's horde is being fought by someone else: watch it
      this.updateMirror(dt)
    } else {
      this.people.update(dt, simDt)
      this.updateWanderers?.(simDt, night)
    }
    if (S.raid) this.tickNightViews(dt)
    else if (THIN.uThin.value) this.thinTrees(dt)
    this.tickFallen(simDt)
    this.warmHorde(dt)
    if (NET.role !== 'solo') netMarkers(this, dt)
    this.updateVisitor(dt)
    this.events?.update(dt, simDt, night)
    this.updatePlots()
    // batched station parts catch up with everything that moved them
    for (const v of this.stationViews.values()) v.syncBatch()
    this.fx.setViewport(window.innerHeight, view.camera.fov)
    // the horde is drawn as one crowd
    this.drawCrowd(this.mirror ? [...this.mirror.z.values()] : S.raid ? this.zombies : this.fallen)
    // smoke, sparks and dust hang still while the camp is paused
    this.fx.update(simDt > 0 || S.raid ? dt : 0)
    // the wind bed, only when its level changes (each call schedules audio)
    const amb = S.raid ? 0.06 : 0.035
    if (amb !== this.ambLevel) {
      this.ambLevel = amb
      setAmbience(amb)
    }
  }
}
Object.assign(BaseScene.prototype, RaidMixin, RaidNetMixin, BeltMixin, BaseFPMixin, WorksMixin, DefenseMixin, CopyMixin)
