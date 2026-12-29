// Copy and paste in the camp. Pick stations (Shift+drag a box, Shift+click,
// or the copy tool, which takes a station's whole line), then put the copy
// down as many times as you like: every station and belt shows as a ghost
// under the cursor, R turns the lot, and what is still too dear waits as a
// drawing until the store can pay (see game/blueprint.js).
import * as THREE from 'three'
import { view, pickAt, groundAt, toScreen } from '../render/view.js'
import { stationModel } from '../models/stations.js'
import { STATIONS } from '../game/data.js'
import { S, stationSize, canAfford } from '../game/state.js'
import { beltBlocked, isDepot } from '../game/belts.js'
import { capture, copyable, lineOf, turned, putDown, settlePlans, planCost, planLocked, planName, freeHatches, spareHatches, storageCost, COPY_MAX } from '../game/blueprint.js'
import { buildBelt } from './basebelts.js'
import { sfx } from '../core/audio.js'
import { h } from '../core/util.js'
import { byHand } from '../core/touch.js'
import { plural } from '../ui/common.js'

const ghost = (color, emissive, k, opacity) => new THREE.MeshStandardMaterial({ color, emissive, emissiveIntensity: k, transparent: true, opacity, depthWrite: false })
const OK = ghost('#9ae6a0', '#3a8a4a', 0.5, 0.55)
const BAD = ghost('#ff8a8a', '#a02020', 0.6, 0.5)
const BELT_OK = ghost('#8af0b0', '#2a9a5a', 0.7, 0.5)
const BELT_MOVES = ghost('#ffd98a', '#b07a1a', 0.7, 0.5) // will have to find another way
const BELT_CUT = BAD // an end has no ground in front of it
const paint = (o, m) => o.traverse((x) => x.isMesh && (x.material = m))
const _p = new THREE.Vector3()

export const CopyMixin = {
  // ---------------------------------------------------------------- choosing what to copy
  startCopyTool() {
    this.cancelPlacing()
    this.cancelLinking()
    this.cancelBeltTool()
    this.multi?.clear()
    this.select(null)
    this.copyTool = true
    this.game.ui?.showLinkBar('Copy a line', 'Click a station to take its whole line, or drag a box round the ones you want', () => this.cancelCopyTool(), null, null, 'copy')
    sfx('click')
  },
  cancelCopyTool() {
    this.box?.el.remove()
    this.box = null
    if (!this.copyTool) return
    this.copyTool = false
    this.multi?.clear()
    this.game.ui?.hideLinkBar()
  },
  onCopyTap(x, y, e) {
    if (e.button === 2) return this.cancelCopyTool()
    const pk = pickAt(x, y, [...this.stationViews.values()].map((v) => v.group))?.pick
    if (pk?.type !== 'station') return
    if (!copyable(pk.st)) {
      this.game.ui?.toast(`The ${STATIONS[pk.st.type].name} can't be copied: a camp has only one`, 'bad')
      return sfx('error')
    }
    this.copyThese(lineOf(pk.st))
  },
  // The box a drag draws, in screen space.
  startBox(x, y) {
    const el = h('div.selbox', { hidden: true })
    this.game.ui?.root.append(el)
    this.game.ui?.hoverTip(null)
    this.box = { x0: x, y0: y, el, was: new Set(this.multi || []) }
    return true
  },
  dragBox(x, y) {
    const B = this.box
    if (!B) return
    const [x0, x1] = [Math.min(B.x0, x), Math.max(B.x0, x)]
    const [y0, y1] = [Math.min(B.y0, y), Math.max(B.y0, y)]
    B.el.hidden = false
    Object.assign(B.el.style, { left: x0 + 'px', top: y0 + 'px', width: x1 - x0 + 'px', height: y1 - y0 + 'px' })
    // stations light up as the box reaches them
    this.multi = new Set(B.was)
    for (const v of this.stationViews.values()) {
      const p = toScreen(_p.set(v.cx, 0.6, v.cz))
      if (!p.behind && p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1) this.multi.add(v.st.id)
    }
    if (this.multi.size !== B.n) {
      if (B.n != null && this.multi.size > B.n) sfx('snap')
      B.n = this.multi.size
    }
  },
  endBox(moved) {
    const B = this.box
    this.box = null
    B?.el.remove()
    if (!B || !moved) return
    const picked = S.stations.filter((s) => this.multi?.has(s.id))
    if (this.selectTool) return this.game.ui?.selectCount(this.multi.size)
    if (this.copyTool) {
      if (picked.some(copyable)) this.copyThese(picked)
      else this.multi.clear()
      return
    }
    this.select(null)
    if (picked.length >= 2) this.game.ui?.openMulti()
    else if (picked.length === 1) {
      this.multi.clear()
      this.select(picked[0].id)
      this.game.ui?.openStation(picked[0].id)
    }
    if (picked.length) sfx('select')
  },
  // Ctrl+C and Ctrl+V.
  onCopyKey(k, e) {
    if (S.raid || this.fpOn || this.placing || this.linking || this.beltTool) return
    if (k === 'v') {
      e.preventDefault?.()
      if (this.clip) return this.startPasting(this.clip)
      this.game.ui?.toast('Nothing copied yet: select stations (Shift+drag a box round them), then Ctrl+C')
      return
    }
    // copying text on a panel stays the browser's business
    if (String(window.getSelection?.() || '')) return
    const ids = this.multi?.size ? this.multi : new Set(this.selected ? [this.selected] : [])
    const bp = capture(S.stations.filter((s) => ids.has(s.id)))
    if (!bp) return this.game.ui?.toast(ids.size ? 'That can\'t be copied: a camp has only one' : 'Select what to copy first: Shift+drag a box round it', ids.size ? 'bad' : '')
    e.preventDefault?.()
    this.clip = bp
    sfx('snap')
    this.game.ui?.toast(`Copied ${this.sayPlan(bp)}. Ctrl+V to place it.`, 'good')
  },
  sayPlan(bp) {
    const n = bp.ln.length + bp.ext.length
    return `${plural(bp.st.length, 'station')}${n ? ` and ${plural(n, 'belt')}` : ''}`
  },
  // Copy these stations and go straight to putting the copy down.
  copyThese(list) {
    const bp = capture(list)
    if (!bp) return sfx('error')
    this.cancelCopyTool()
    this.multi?.clear()
    this.select(null)
    this.clip = bp
    this.startPasting(bp)
    const ones = list.filter((s) => !copyable(s))
    if (ones.length) this.game.ui?.toast(`Left out the ${[...new Set(ones.map((s) => STATIONS[s.type].name))].join(' and the ')}: a camp has only one`)
    else if (list.length > COPY_MAX) this.game.ui?.toast(`A copy holds ${COPY_MAX} stations: the rest were left out`)
  },

  // ---------------------------------------------------------------- putting it down
  startPasting(bp) {
    const no = planLocked(bp)
    if (no) {
      sfx('error')
      return this.game.ui?.toast(`This line has a ${STATIONS[no]?.name || 'station'} the camp can't build yet`, 'bad')
    }
    this.cancelPlacing()
    this.cancelLinking()
    this.cancelBeltTool()
    this.game.ui?.closePanel()
    this.placing = { paste: bp, r: 0, same: true, name: bp.name || planName(bp), ghost: new THREE.Group(), x: 0, z: 0, ok: false }
    this.scene.add(this.placing.ghost)
    this.cursor.visible = true
    this.game.ui?.hoverTip(null)
    this.layGhosts()
    this.game.ui?.showPasteBar(this.placing)
    const r = view.canvas.getBoundingClientRect()
    const M = view.input.mouse
    const p = groundAt(M.inside ? M.x : r.width / 2, M.inside ? M.y : r.height * byHand(0.5, 0.42))
    if (p) this.updatePaste(p.x, p.z)
    sfx('click')
  },
  layGhosts() {
    const P = this.placing
    this.endPaste()
    P.L = turned(P.paste, P.r)
    P.parts = P.L.st.map((s) => {
      const g = stationModel(s.type, P.same ? s.level : 1)
      g.traverse((o) => {
        if (!o.isMesh) return
        o.castShadow = o.receiveShadow = false
        o.userData.pick = null
      })
      paint(g, OK)
      const [w, d] = stationSize(s)
      g.position.set(s.x + w / 2, 0, s.z + d / 2)
      g.rotation.y = (s.rot * Math.PI) / 2
      P.ghost.add(g)
      return { s, g, w, d, mat: OK }
    })
    P.belts = P.L.ln.map((l) => {
      const g = buildBelt(l, new Set(), BELT_OK)
      P.ghost.add(g)
      return { l, g, mat: BELT_OK }
    })
    P.tx = null
    P.full = Math.max(0, P.L.ext.length - freeHatches() - spareHatches(P.L))
  },
  // Belts are built afresh for each copy; station models are shared.
  endPaste() {
    const P = this.placing
    const shared = new Set()
    for (const q of P.belts || []) q.g.traverse((o) => o.isMesh && o.geometry.type !== 'BoxGeometry' && shared.add(o.geometry))
    for (const g of shared) g.dispose()
    P.ghost.clear()
    P.parts = P.belts = null
  },
  turnPaste() {
    const P = this.placing
    P.r = (P.r + 1) & 3
    this.layGhosts()
    this.updatePaste(P.x, P.z)
    sfx('click')
  },
  // Same levels as the original, or everything at level 1 (cheaper).
  pasteLevels(same) {
    const P = this.placing
    if (!P?.paste || P.same === same) return
    P.same = same
    this.layGhosts()
    this.updatePaste(P.x, P.z)
    this.game.ui?.showPasteBar(P)
    sfx('click')
  },
  updatePaste(px, pz) {
    const P = this.placing
    const { w, d } = P.L
    P.x = px
    P.z = pz
    const tx = Math.round(px - w / 2)
    const tz = Math.round(pz - d / 2)
    if (tx === P.tx && tz === P.tz) return
    P.tx = tx
    P.tz = tz
    P.ghost.position.set(tx, 0, tz)
    P.bad = 0
    for (const q of P.parts) {
      const ok = this.canPlace(tx + q.s.x, tz + q.s.z, q.w, q.d)
      if (!ok) P.bad++
      if (q.mat !== (ok ? OK : BAD)) paint(q.g, (q.mat = ok ? OK : BAD))
    }
    // a belt whose way is blocked goes down all the same, by another way
    // (one whose pod faces a wall or a building can't be laid at all)
    P.moves = 0
    P.cut = 0
    const own = this.grid.owner
    const shut = (x, z) => beltBlocked(x + tx, z + tz) || !!own[this.grid.i(x + tx, z + tz)]?.type
    for (const q of P.belts) {
      let m = BELT_OK
      const T = q.l.tiles
      for (let i = 0; i < T.length && m === BELT_OK; i += 2) if (shut(T[i], T[i + 1])) m = BELT_MOVES
      if (m !== BELT_OK && (shut(T[0], T[1]) || shut(T[T.length - 2], T[T.length - 1]))) m = BELT_CUT
      if (m === BELT_MOVES) P.moves++
      if (m === BELT_CUT) P.cut++
      if (q.mat !== m) paint(q.g, (q.mat = m))
    }
    for (const e of P.L.ext) if (e.px != null && shut(e.px, e.pz)) P.cut++
    P.ok = !P.bad
    P.cost = planCost(P.paste, P.same)
    if (!P.full) for (const [k, v] of Object.entries(storageCost(P.L, tx, tz))) P.cost[k] = (P.cost[k] || 0) + v
    const c = this.cursor
    c.position.set(tx + w / 2, 0, tz + d / 2)
    c.userData.tiles.scale.set(w, d, 1)
    c.userData.edge.scale.set(w, 1, d)
    c.userData.tiles.material.color.set(P.ok ? '#7cc36a' : '#d8384a')
    c.userData.edge.material.color.set(P.ok ? '#c8ffb0' : '#ff9a9a')
    this.game.ui?.pasteOk(P)
  },
  confirmPaste(keep = false) {
    const P = this.placing
    const all = canAfford(P.cost)
    const under = new Set()
    for (const q of P.parts) for (const l of this.beltsUnder(P.tx + q.s.x, P.tz + q.s.z, q.w, q.d)) under.add(l)
    const made = putDown(P.L, P.tx, P.tz, P.same)
    this.rerouteAround([...under])
    settlePlans()
    this.repaint()
    // up they come, one after another
    this.rises ??= []
    made.forEach((st, i) => {
      const v = this.stationViews.get(st.id)
      if (!v) return
      v.group.scale.setScalar(0.001)
      this.rises.push({ id: st.id, t: -i * 0.07 })
    })
    sfx('build')
    const wait = made.filter((s) => s.building.owed).length
    this.game.lastPlaced = { ids: made.map((s) => s.id), at: performance.now() }
    this.game.ui?.toast(all ? `${P.name}: construction started` : wait ? `${P.name}: ${plural(wait, 'station')} of ${made.length} will start as the materials come in` : `${P.name}: started; some belts wait for materials`, '', { label: 'Undo', fn: () => this.game.undoPlace() })
    if (keep) {
      P.tx = null
      P.full = Math.max(0, P.L.ext.length - freeHatches() - spareHatches(P.L))
      this.updatePaste(P.x, P.z)
      this.game.ui?.showPasteBar(P)
    } else this.cancelPlacing()
    return true
  },
  updateRises(dt) {
    if (!this.rises?.length) return
    this.rises = this.rises.filter((r) => {
      const v = this.stationViews.get(r.id)
      if (!v) return false
      const was = r.t
      r.t += dt
      if (r.t < 0) return true
      if (was <= 0) {
        this.fx.dust(_p.set(v.cx, 0.3, v.cz).clone(), 10, '#b8a888')
        sfx('snap', 30)
      }
      const u = Math.min(1, r.t / 0.38) - 1
      v.group.scale.setScalar(Math.max(0.001, 1 + 2.4 * u * u * u + 1.4 * u * u)) // eases past full size and settles
      if (r.t < 0.38) return true
      v.group.scale.setScalar(1)
      return false
    })
  },
  lineDone() {
    this.celebrate(3)
    sfx('complete')
  },
  // How many stations a "copy line" from here would take (0: it can't).
  lineSize(st) {
    return copyable(st) ? (isDepot(st) ? 1 : lineOf(st).length) : 0
  },
}
