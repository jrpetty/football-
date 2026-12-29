// Camera rig, mouse/keyboard/touch input, world-space picking and the HTML
// label layer pinned to world positions.
import * as THREE from 'three'
import { clamp, lerp } from '../core/util.js'
import { buzz } from '../core/touch.js'

export const view = { camera: null, rig: null, input: null, labels: null, canvas: null, fp: null }

export function initView(canvas) {
  view.canvas = canvas
  view.camera = new THREE.PerspectiveCamera(32, 1, 0.5, 600)
  view.rig = new CamRig(view.camera)
  view.input = new Input(canvas, view.rig)
  view.labels = new Labels(document.getElementById('labels'))
  return view
}

// ---------------------------------------------------------------- camera
export class CamRig {
  constructor(camera) {
    this.camera = camera
    this.target = new THREE.Vector3(48, 0, 48)
    this.goal = this.target.clone()
    // the height the camera looks at: the floor in view in a tall building
    this.levelY = 0
    this.yaw = Math.PI / 4
    this.yawGoal = this.yaw
    this.pitch = 0.9
    this.pitchGoal = 0.9
    this.dist = 34
    this.distGoal = 34
    this.minDist = 8
    this.maxDist = 75
    // pitch when zoomed in, pitch when zoomed out, zoom span between them
    this.pitchCfg = [0.6, 0.86, 30]
    this.bounds = { x0: 0, z0: 0, x1: 96, z1: 96 }
    this.shake = 0
    this.glide = null // a flick still running, metres a second
    // how far the middle of the view sits from the middle of the screen, in
    // screens: a phone's sheet covers half of it
    this.shiftX = this.shiftY = this.sx = this.sy = 0
    this.follow = null
    this.apply()
  }
  // Remember and restore the framing when switching scenes.
  save() {
    return { x: this.goal.x, z: this.goal.z, dist: this.distGoal, yaw: this.yawGoal, min: this.minDist, max: this.maxDist, pc: [...this.pitchCfg], b: { ...this.bounds }, far: this.camera.far }
  }
  restore(st) {
    if (!st) return
    this.minDist = st.min
    this.maxDist = st.max
    this.pitchCfg = st.pc
    this.bounds = st.b
    this.camera.far = st.far
    this.camera.updateProjectionMatrix()
    this.levelY = 0
    this.goal.set(st.x, 0, st.z)
    this.target.copy(this.goal)
    this.dist = this.distGoal = st.dist
    this.yaw = this.yawGoal = st.yaw
    this.apply()
  }
  setBounds(x0, z0, x1, z1) {
    this.bounds = { x0, z0, x1, z1 }
    this.clampGoal()
  }
  clampGoal() {
    const b = this.bounds
    this.goal.x = clamp(this.goal.x, b.x0, b.x1)
    this.goal.z = clamp(this.goal.z, b.z0, b.z1)
  }
  fitDist(d) {
    const a = window.innerWidth / window.innerHeight
    return a < 1 ? d * Math.min(1.8, 1 / a) : d
  }
  jump(x, z, dist) {
    this.glide = null
    this.goal.set(x, this.levelY, z)
    this.clampGoal()
    this.target.copy(this.goal)
    if (dist) this.dist = this.distGoal = this.fitDist(dist)
    this.apply()
  }
  focus(x, z, dist) {
    this.glide = null
    this.goal.set(x, this.levelY, z)
    this.clampGoal()
    if (dist) this.distGoal = this.fitDist(dist)
  }
  zoom(f) {
    this.distGoal = clamp(this.distGoal * f, this.minDist, this.fitDist(this.maxDist))
  }
  // Moves the picture, not the camera: aiming and picking follow by themselves.
  applyShift(dt) {
    const k = 1 - Math.exp(-dt * 11)
    this.sx += (this.shiftX - this.sx) * k
    this.sy += (this.shiftY - this.sy) * k
    if (Math.abs(this.shiftX - this.sx) + Math.abs(this.shiftY - this.sy) < 0.002) (this.sx = this.shiftX), (this.sy = this.shiftY)
    const c = this.camera
    const W = window.innerWidth
    const H = window.innerHeight
    if (!this.sx && !this.sy) {
      if (c.view?.enabled) c.clearViewOffset()
      return
    }
    const x = this.sx * W
    const y = this.sy * H
    const v = c.view
    if (!v?.enabled || v.offsetX !== x || v.offsetY !== y || v.fullWidth !== W || v.fullHeight !== H) c.setViewOffset(W, H, x, y, W, H)
  }
  update(dt) {
    if (this.sx || this.sy || this.shiftX || this.shiftY) this.applyShift(dt)
    // a flick carries on a little after the finger has gone
    const g = this.glide
    if (g) {
      this.goal.x += g.x * dt
      this.goal.z += g.z * dt
      this.clampGoal()
      const f = Math.exp(-dt * 4.2)
      g.x *= f
      g.z *= f
      if (this.follow || Math.hypot(g.x, g.z) < this.dist * 0.03) this.glide = null
      else {
        this.target.x = this.goal.x
        this.target.z = this.goal.z
      }
    }
    if (this.follow) {
      const p = typeof this.follow === 'function' ? this.follow() : this.follow
      if (p) {
        this.goal.x = p.x
        this.goal.z = p.z
        this.clampGoal()
      }
    }
    this.goal.y = this.levelY
    const k = 1 - Math.exp(-dt * 9)
    this.target.lerp(this.goal, k)
    this.yaw = lerp(this.yaw, this.yawGoal, k)
    this.dist = lerp(this.dist, this.distGoal, k)
    // zoomed in, tilt the camera towards the horizon a little for drama
    const pc = this.pitchCfg
    const zt = clamp((this.dist - this.minDist) / pc[2], 0, 1)
    this.pitchGoal = lerp(pc[0], pc[1], zt)
    this.pitch = lerp(this.pitch, this.pitchGoal, k)
    this.shake = Math.max(0, this.shake - dt * 2.5)
    this.apply()
  }
  apply() {
    const c = this.camera
    const cp = Math.cos(this.pitch)
    c.position.set(this.target.x + this.dist * cp * Math.sin(this.yaw), this.target.y + this.dist * Math.sin(this.pitch), this.target.z + this.dist * cp * Math.cos(this.yaw))
    if (this.shake > 0) {
      const s = this.shake * 0.3
      c.position.x += (Math.random() - 0.5) * s
      c.position.y += (Math.random() - 0.5) * s
    }
    c.lookAt(this.target.x, this.target.y + 0.5, this.target.z)
    c.updateMatrixWorld()
  }
}

// ---------------------------------------------------------------- picking
const _ray = new THREE.Raycaster()
const _ndc = new THREE.Vector2()
const _plane = new THREE.Plane(new THREE.Vector3(0, 1, 0), 0)
export function screenRay(sx, sy) {
  const r = view.canvas.getBoundingClientRect()
  _ndc.set(((sx - r.left) / r.width) * 2 - 1, -((sy - r.top) / r.height) * 2 + 1)
  _ray.setFromCamera(_ndc, view.camera)
  return _ray
}
export function groundAt(sx, sy, y = 0) {
  const r = screenRay(sx, sy)
  _plane.constant = -y
  const out = new THREE.Vector3()
  return r.ray.intersectPlane(_plane, out) ? out : null
}
// A fingertip is wider than a cursor: while one is tapping, `finger.r` is how
// far round it to feel for something when there is nothing right under it.
export const finger = { r: 0 }
const RING = [[1, 0], [-1, 0], [0, 1], [0, -1], [0.7, 0.7], [-0.7, 0.7], [0.7, -0.7], [-0.7, -0.7]]
export function feel(sx, sy, test) {
  const hit = test(sx, sy)
  if (hit || !finger.r) return hit
  for (const k of [0.5, 1])
    for (const [x, y] of RING) {
      const near = test(sx + x * finger.r * k, sy + y * finger.r * k)
      if (near) return near
    }
  return null
}
export const pickAt = (sx, sy, objects) => feel(sx, sy, (x, y) => pickExact(x, y, objects))
function pickExact(sx, sy, objects) {
  const r = screenRay(sx, sy)
  const hits = r.intersectObjects(objects, true)
  for (const h of hits) {
    let o = h.object
    while (o) {
      if (o.userData.pick) return { pick: o.userData.pick, point: h.point }
      o = o.parent
    }
  }
  return null
}
export function toScreen(p) {
  const v = new THREE.Vector3(p.x, p.y, p.z).project(view.camera)
  return { x: (v.x * 0.5 + 0.5) * window.innerWidth, y: (-v.y * 0.5 + 0.5) * window.innerHeight, behind: v.z > 1 }
}

// ---------------------------------------------------------------- input
const HOLD_MS = 420
export const isFinger = (e) => e.pointerType === 'touch' || e.pointerType === 'pen'
export class Input {
  constructor(canvas, rig) {
    this.canvas = canvas
    this.rig = rig
    this.handler = null
    this.pointers = new Map()
    this.keys = new Set()
    this.drag = null
    this.pinch = null
    this.mouse = { x: 0, y: 0, inside: false }
    this.edgePan = true
    canvas.addEventListener('pointerdown', (e) => this.down(e))
    // The browser would take a quick drag for a page still scrolling and drop
    // the next tap on a button: tell it these touches are ours.
    const ours = (e) => e.cancelable && e.preventDefault()
    canvas.addEventListener('touchstart', ours, { passive: false })
    document.getElementById('labels')?.addEventListener('touchmove', ours, { passive: false })
    // The names that float over the world are part of it for a finger: a drag or
    // a pinch may start on one, while a tap still presses it.
    document.getElementById('labels')?.addEventListener('pointerdown', (e) => isFinger(e) && this.down(e, true))
    window.addEventListener('pointermove', (e) => this.move(e))
    window.addEventListener('pointerup', (e) => this.up(e))
    window.addEventListener('pointercancel', (e) => this.up(e, true))
    canvas.addEventListener('contextmenu', (e) => e.preventDefault())
    canvas.addEventListener('pointerleave', () => (this.mouse.inside = false))
    // two quick taps come through here too, from up() below
    canvas.addEventListener('dblclick', (e) => performance.now() - (this.tapT || -1e9) > 700 && this.handler?.onDouble?.(e.clientX, e.clientY))
    canvas.addEventListener(
      'wheel',
      (e) => {
        e.preventDefault()
        if (view.fp?.active) return
        rig.zoom(Math.pow(1.0013, e.deltaY))
      },
      { passive: false },
    )
    window.addEventListener('keydown', (e) => {
      if (e.target instanceof HTMLInputElement || e.target instanceof HTMLSelectElement || e.target instanceof HTMLTextAreaElement) return
      this.keys.add(e.key.toLowerCase())
      // first person takes its keys first (E, the squad, throwables...)
      if (view.fp?.active && view.fp.onKey(e)) {
        e._handled = true
        // the toggle itself still reaches the game
        if (e.code !== 'Backquote' && e.key !== 'F5') return
      }
      this.onKey?.(e)
      this.handler?.onKey?.(e)
    })
    window.addEventListener('keyup', (e) => this.keys.delete(e.key.toLowerCase()))
    window.addEventListener('blur', () => this.keys.clear())
  }
  down(e, onLabel = false) {
    // first person reads the mouse itself (pointer lock)
    if (view.fp?.active) return
    if (!onLabel) this.canvas.setPointerCapture?.(e.pointerId)
    this.pointers.set(e.pointerId, { x: e.clientX, y: e.clientY, sx: e.clientX, sy: e.clientY, button: e.button })
    const touch = isFinger(e)
    if (touch && document.activeElement?.matches?.('input, textarea')) document.activeElement.blur()
    this.rig.glide = null
    clearTimeout(this.holdT)
    if (this.pointers.size === 2) {
      if (this.drag?.custom) this.handler?.onDragCancel?.()
      this.startPinch()
      this.drag = null
      return
    }
    if (onLabel) {
      this.drag = { touch, label: true, p0: groundAt(e.clientX, e.clientY, this.rig.target.y), moved: false, x: e.clientX, y: e.clientY, button: 0, custom: false }
      return
    }
    if (this.pointers.size === 1) {
      // Alt+click marks the spot for friends
      if (e.altKey && e.button === 0 && this.onPing?.(e.clientX, e.clientY)) {
        this.pointers.delete(e.pointerId)
        this.drag = null
        return
      }
      const rotate = e.button === 1 || (e.button === 2 && !this.handler?.rightClickCommands)
      const right = e.button === 2
      this.drag = { rotate, right, touch, p0: groundAt(e.clientX, e.clientY, this.rig.target.y), moved: false, x: e.clientX, y: e.clientY, button: e.button, custom: false }
      if (!rotate && !right && this.handler?.onPress?.(e.clientX, e.clientY, e)) this.drag.custom = true
      // a finger held still does what hovering and the right button do for a mouse
      if (touch && !this.drag.custom && this.handler?.onHold) {
        const dr = this.drag
        const { clientX: x, clientY: y } = e
        this.holdT = setTimeout(() => {
          if (this.drag !== dr || dr.moved || view.fp?.active) return
          finger.r = 12
          const r = this.handler?.onHold?.(x, y)
          finger.r = 0
          if (!r) return
          buzz(14)
          dr.held = true
          // the handler may take the rest of the drag (picking a building up)
          if (r === 'drag') dr.custom = true
        }, HOLD_MS)
      }
    }
  }
  // Two fingers: spread to zoom, twist to turn, slide to move, all at once,
  // with the ground staying under them.
  startPinch() {
    const [a, b] = [...this.pointers.values()]
    this.pinch = { d: Math.max(20, Math.hypot(a.x - b.x, a.y - b.y)), ang: Math.atan2(b.y - a.y, b.x - a.x), dist: this.rig.distGoal, yaw: this.rig.yawGoal, turn: 0, p0: groundAt((a.x + b.x) / 2, (a.y + b.y) / 2, this.rig.target.y) }
  }
  movePinch() {
    const P = this.pinch
    const R = this.rig
    const [a, b] = [...this.pointers.values()]
    const d = Math.max(20, Math.hypot(a.x - b.x, a.y - b.y))
    let turn = Math.atan2(b.y - a.y, b.x - a.x) - P.ang
    while (turn > Math.PI) turn -= Math.PI * 2
    while (turn < -Math.PI) turn += Math.PI * 2
    // a pinch is never quite straight: it takes a real twist to turn the view
    const FREE = 0.16
    P.turn = P.turning ? turn - P.free : 0
    if (!P.turning && Math.abs(turn) > FREE) {
      P.turning = true
      P.free = Math.sign(turn) * FREE
    }
    R.follow = null
    R.dist = R.distGoal = clamp((P.dist * P.d) / d, R.minDist, R.fitDist(R.maxDist))
    R.yaw = R.yawGoal = P.yaw + P.turn
    R.apply()
    const cur = P.p0 && groundAt((a.x + b.x) / 2, (a.y + b.y) / 2, R.target.y)
    if (!cur) return
    R.goal.x += P.p0.x - cur.x
    R.goal.z += P.p0.z - cur.z
    R.clampGoal()
    R.target.x = R.goal.x
    R.target.z = R.goal.z
    R.apply()
  }
  move(e) {
    if (view.fp?.active) return
    const touch = isFinger(e)
    // a finger resting near the edge is not a mouse pushing against it
    if (!touch) {
      this.mouse.x = e.clientX
      this.mouse.y = e.clientY
    }
    this.mouse.inside = !touch && e.target === this.canvas
    const p = this.pointers.get(e.pointerId)
    if (!p) {
      if (e.target === this.canvas) this.handler?.onHover?.(e.clientX, e.clientY)
      return
    }
    p.x = e.clientX
    p.y = e.clientY
    if (this.pinch && this.pointers.size >= 2) {
      return this.movePinch()
    }
    const dr = this.drag
    if (!dr) return
    const dx = e.clientX - dr.x
    if (!dr.moved && Math.hypot(e.clientX - p.sx, e.clientY - p.sy) > (dr.touch ? 10 : 6)) {
      dr.moved = true
      clearTimeout(this.holdT)
    }
    if (!dr.moved) return
    if (dr.custom) {
      dr.cx = e.clientX
      dr.cy = e.clientY
      this.handler?.onDragMove?.(e.clientX, e.clientY)
      return
    }
    if (dr.held) return
    if (dr.rotate || dr.right) {
      // right-drag (or middle-drag) rotates
      this.rig.yawGoal -= dx * 0.006
      this.rig.yaw = this.rig.yawGoal
      this.rig.apply()
      dr.rotated = true
    } else if (dr.p0) {
      const cur = groundAt(e.clientX, e.clientY, this.rig.target.y)
      if (cur) {
        this.rig.follow = null
        const mx = dr.p0.x - cur.x
        const mz = dr.p0.z - cur.z
        // how fast it is going, for the glide when a finger lets go
        if (dr.touch) {
          const now = e.timeStamp // when the finger moved, not when a busy phone got to it
          const dt = Math.max(4, now - (dr.t ?? now - 16)) / 1000
          const k = Math.min(1, dt * 14)
          dr.vx = (dr.vx || 0) + (mx / dt - (dr.vx || 0)) * k
          dr.vz = (dr.vz || 0) + (mz / dt - (dr.vz || 0)) * k
          dr.t = now
        }
        this.rig.goal.x += mx
        this.rig.goal.z += mz
        this.rig.clampGoal()
        this.rig.target.copy(this.rig.goal)
        this.rig.apply()
      }
    }
    dr.x = e.clientX
    dr.y = e.clientY
  }
  up(e, cancel) {
    const p = this.pointers.get(e.pointerId)
    this.pointers.delete(e.pointerId)
    clearTimeout(this.holdT)
    if (this.pinch) {
      this.drag = null
      if (this.pointers.size >= 2) return this.startPinch()
      this.pinch = null
      // the finger still down goes on dragging the ground
      const q = [...this.pointers.values()][0]
      if (q) this.drag = { touch: true, p0: groundAt(q.x, q.y, this.rig.target.y), moved: true, x: q.x, y: q.y, button: 0, custom: false }
      return
    }
    const dr = this.drag
    this.drag = null
    if (!p || !dr) return
    if (cancel) {
      if (dr.custom) this.handler?.onDragCancel?.()
      return
    }
    if (dr.touch && dr.moved && !dr.custom && !dr.held && e.timeStamp - (dr.t || 0) < 90) {
      const v = Math.hypot(dr.vx || 0, dr.vz || 0)
      const max = this.rig.dist * 3.2
      if (v > this.rig.dist * 0.25) this.rig.glide = { x: dr.vx * Math.min(1, max / v), z: dr.vz * Math.min(1, max / v) }
    }
    if (dr.custom) {
      this.handler?.onRelease?.(e.clientX, e.clientY, dr.moved)
      if (dr.moved) return
    }
    if (dr.moved || dr.held || dr.label) return
    const { clientX: x, clientY: y } = e
    if (!dr.touch) return this.handler?.onTap?.(x, y, { button: dr.button, shift: e.shiftKey, ctrl: e.ctrlKey || e.metaKey, touch: false })
    const now = performance.now()
    const twice = now - (this.tapT || -1e9) < 320 && Math.hypot(x - this.tapX, y - this.tapY) < 30
    this.tapT = now
    this.tapX = x
    this.tapY = y
    finger.r = 16
    try {
      this.handler?.onTap?.(x, y, { button: 0, shift: false, ctrl: false, touch: true })
      if (twice) this.handler?.onDouble?.(x, y)
    } finally {
      finger.r = 0
    }
  }
  update(dt) {
    const k = this.keys
    let mx = 0
    let mz = 0
    if (k.has('w') || k.has('arrowup')) mz -= 1
    if (k.has('s') || k.has('arrowdown')) mz += 1
    if (k.has('a') || k.has('arrowleft')) mx -= 1
    if (k.has('d') || k.has('arrowright')) mx += 1
    // something being dragged to the edge of the screen takes the view along
    const dr = this.drag
    if (dr?.custom && dr.touch && dr.moved && dr.cx != null && this.handler?.dragPans?.()) {
      const m = 46
      const top = 100
      const low = window.innerHeight - 120
      const ex = dr.cx < m ? dr.cx / m - 1 : dr.cx > window.innerWidth - m ? 1 - (window.innerWidth - dr.cx) / m : 0
      const ey = dr.cy < top ? dr.cy / top - 1 : dr.cy > low ? Math.min(1, (dr.cy - low) / 60) : 0
      if (ex || ey) {
        mx += ex * 0.8
        mz += ey * 0.8
        this.handler.onDragMove?.(dr.cx, dr.cy)
      }
    }
    // edge scrolling with the mouse (PC)
    if (this.edgePan && this.mouse.inside && !this.drag && document.hasFocus()) {
      const m = 6
      if (this.mouse.x <= m) mx -= 1
      if (this.mouse.x >= window.innerWidth - m) mx += 1
      if (this.mouse.y <= m) mz -= 1
      if (this.mouse.y >= window.innerHeight - m) mz += 1
    }
    if (mx || mz) {
      this.rig.follow = null
      const y = this.rig.yaw
      const sp = this.rig.dist * (k.has('shift') ? 1.8 : 0.95) * dt
      const fx = -Math.sin(y)
      const fz = -Math.cos(y)
      const rx = Math.cos(y)
      const rz = -Math.sin(y)
      this.rig.goal.x += (rx * mx - fx * mz) * sp
      this.rig.goal.z += (rz * mx - fz * mz) * sp
      this.rig.clampGoal()
    }
    if (k.has('q')) this.rig.yawGoal += dt * 1.7
    if (k.has('e')) this.rig.yawGoal -= dt * 1.7
    if (k.has('=') || k.has('+')) this.rig.zoom(1 - dt * 1.2)
    if (k.has('-')) this.rig.zoom(1 + dt * 1.2)
  }
}

// ---------------------------------------------------------------- labels
const _v = new THREE.Vector3()
export class Labels {
  constructor(layer) {
    this.layer = layer
    this.items = new Set()
    // screen rectangles the interface covers (the UI keeps them current):
    // a label there hides instead of showing through a panel or the bar
    this.blockers = []
  }
  // declutter: one of a crowd of name tags; where they overlap only the
  // most important (selected, hurt, then nearest) shows
  add(el, pos, { offsetY = 0, life = 0, rise = 0, scene = null, maxDist = 0, declutter = false } = {}) {
    el.classList.add('wl-inner')
    const wrap = document.createElement('div')
    wrap.className = 'wl'
    wrap.appendChild(el)
    this.layer.appendChild(wrap)
    const item = { el, wrap, pos, offsetY, life, age: 0, rise, scene, hidden: false, maxDist, declutter, remove: () => this.remove(item) }
    this.items.add(item)
    return item
  }
  remove(item) {
    if (!item) return
    item.wrap.remove()
    this.items.delete(item)
  }
  clearScene(scene) {
    for (const it of [...this.items]) if (it.scene === scene) this.remove(it)
  }
  float(scene, pos, html, cls = '') {
    const el = document.createElement('div')
    el.className = 'float ' + cls
    el.innerHTML = html
    return this.add(el, new THREE.Vector3(pos.x, pos.y, pos.z), { life: 1.7, rise: 1.2, scene })
  }
  update(dt, camera, activeScene) {
    const w = window.innerWidth
    const h = window.innerHeight
    const cam = camera.position
    // touch the DOM only when something changed: a still camera writes nothing
    const show = (it, on) => {
      if (it.shown === on) return
      it.shown = on
      it.wrap.style.display = on ? '' : 'none'
    }
    const B = this.blockers
    // a label stands centred above its point: it is under a rectangle when
    // any of its box (about 80 by 30 px) would be
    const covered = (x, y) => {
      for (const r of B) if (x >= r.left - 40 && x <= r.right + 40 && y >= r.top && y <= r.bottom + 30) return true
      return false
    }
    const anchors = []
    const crowd = []
    for (const it of this.items) {
      if (it.life) {
        it.age += dt
        if (it.age >= it.life) {
          this.remove(it)
          continue
        }
      }
      const visible = !it.scene || it.scene === activeScene
      let p = typeof it.pos === 'function' ? it.pos() : it.pos?.isObject3D ? it.pos.getWorldPosition(_v) : it.pos
      // a scene can draw things somewhere other than where they are (a tall
      // building's floors) and hide what is off the floor in view
      const sd = it.scene?.userData
      if (p && sd?.mapPos) p = sd.mapPos(p)
      if (!visible || !p || it.hidden || (sd?.labelGate && !it.anyFloor && !sd.labelGate(p))) {
        show(it, false)
        continue
      }
      if (it.maxDist && cam.distanceTo(p) > it.maxDist) {
        show(it, false)
        continue
      }
      _v.set(p.x, p.y + it.offsetY + (it.rise ? (it.age / it.life) * it.rise : 0), p.z)
      _v.project(camera)
      if (_v.z > 1 || _v.x < -1.15 || _v.x > 1.15 || _v.y < -1.15 || _v.y > 1.15) {
        show(it, false)
        continue
      }
      const x = (_v.x * 0.5 + 0.5) * w
      const y = (-_v.y * 0.5 + 0.5) * h
      if (covered(x, y)) {
        show(it, false)
        continue
      }
      if (it.declutter) {
        const c = it.el.classList
        crowd.push({ it, x, y, k: (c.contains('sel') ? 2 : c.contains('hurt') ? 1 : 0) - _v.z })
        continue
      }
      this.place(it, x, y, show)
      // a station's status tag is somewhere name tags must not sit
      const sc = it.el.classList
      if (sc.contains('slabel') && !sc.contains('empty')) anchors.push({ x, y })
    }
    // name tags that would overlap: the most important of each cluster wins
    crowd.sort((a, b) => b.k - a.k)
    const kept = []
    for (const c of crowd) {
      // a name tag under a station's status tag steps down below it
      if (anchors.some((o) => Math.abs(o.x - c.x) < 90 && Math.abs(o.y - c.y) < 34)) c.y += 34
      const clash = kept.some((o) => Math.abs(o.x - c.x) < 62 && Math.abs(o.y - c.y) < 26)
      if (clash) {
        show(c.it, false)
        continue
      }
      kept.push(c)
      this.place(c.it, c.x, c.y, show)
    }
  }
  place(it, x, y, show) {
    show(it, true)
    const tr = `translate3d(${x.toFixed(1)}px,${y.toFixed(1)}px,0)`
    if (tr !== it.tr) {
      it.tr = tr
      it.wrap.style.transform = tr
    }
    if (it.life) {
      const o = Math.min(1, (1 - it.age / it.life) * 2.2).toFixed(2)
      if (o !== it.op) {
        it.op = o
        it.wrap.style.opacity = o
      }
    }
  }
}
