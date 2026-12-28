// Where a great one is about to hit, drawn on the ground: a ring round it, a
// lane down which it will run, or a fan in front of it. It fills as the blow
// gets nearer and flashes as it lands, so the shape and the filling say
// everything and the colour is only a help.
import * as THREE from 'three'

const VERT = `
varying vec2 vP;
uniform vec2 size;
uniform float shift;
void main() {
  vP = vec2(position.x * size.x, position.y * size.y + shift);
  gl_Position = projectionMatrix * modelViewMatrix * vec4(vP.x, 0.0, vP.y, 1.0);
}`
const FRAG = `
precision highp float;
varying vec2 vP;
uniform vec3 color;
uniform float k, time, fade, r, len, arc, land;
uniform int kind;
void main() {
  float d;      // metres inside the edge (positive inside)
  float along;  // 0..1, how far the filling has to go
  if (kind == 0) { float q = length(vP); d = r - q; along = q / r; }
  else if (kind == 1) {
    d = min(r - abs(vP.x), min(vP.y, len - vP.y));
    along = clamp(vP.y / len, 0.0, 1.0);
  } else {
    float q = length(vP);
    float a = abs(atan(vP.x, vP.y));
    d = min(r - q, (arc * 0.5 - a) * max(q, 0.35));
    along = q / r;
  }
  if (d < -0.12) discard;
  float aa = fwidth(d) + 0.012;
  float inside = smoothstep(-aa, aa, d);
  float edge = smoothstep(0.13 + aa, 0.13 - aa, abs(d - 0.07));
  float full = smoothstep(k + 0.012, k - 0.012, along);
  float front = smoothstep(0.05, 0.0, abs(along - k)) * step(0.02, k);
  // hazard stripes; in a lane they point the way
  float st = kind == 1 ? (vP.y - abs(vP.x) * 0.8 - time * 2.4) : (vP.x + vP.y);
  float tri = abs(fract(st * 0.62) - 0.5) * 2.0;
  float sw = fwidth(st * 0.62) * 2.0 + 0.02;
  float stripe = smoothstep(0.5 - sw, 0.5 + sw, tri);
  float beat = 0.82 + 0.18 * sin(time * (7.0 + k * 16.0));
  float a = inside * (0.10 + full * (0.17 + stripe * 0.20)) + edge * 0.95 * beat + front * inside * 0.45;
  vec3 c = mix(color, vec3(1.6, 1.35, 1.0), clamp(edge * 0.25 + front * 0.4 + land, 0.0, 1.0));
  gl_FragColor = vec4(c * (1.0 + edge * 0.7 + land * 1.4), clamp(a + land * inside * 0.55, 0.0, 0.95) * fade);
}`
const GEO = new THREE.PlaneGeometry(1, 1)
// what the plane covers for each shape: [w, h, how far in front its middle is]
function cover(o) {
  const pad = 0.4
  if (o.shape === 'lane') return [o.r * 2 + pad, o.len + pad, o.len / 2]
  return [o.r * 2 + pad, o.r * 2 + pad, 0]
}

export class Telegraph {
  // o: { shape, r, len, arc, dur, color }
  constructor(scene, o) {
    this.o = o
    this.t = 0
    this.dur = o.dur
    this.landT = -1
    this.done = false
    const [w, h, s] = cover(o)
    this.mat = new THREE.ShaderMaterial({
      vertexShader: VERT,
      fragmentShader: FRAG,
      transparent: true,
      depthWrite: false,
      side: THREE.DoubleSide,
      polygonOffset: true,
      polygonOffsetFactor: -4,
      polygonOffsetUnits: -4,
      uniforms: {
        size: { value: new THREE.Vector2(w, h) },
        shift: { value: s },
        color: { value: new THREE.Color(o.color || '#ff4a1e').multiplyScalar(1.5) },
        k: { value: 0 },
        time: { value: 0 },
        fade: { value: 0 },
        land: { value: 0 },
        r: { value: o.r },
        len: { value: o.len || 0 },
        arc: { value: o.arc || 1 },
        kind: { value: o.shape === 'lane' ? 1 : o.shape === 'cone' ? 2 : 0 },
      },
    })
    this.mesh = new THREE.Mesh(GEO, this.mat)
    this.mesh.frustumCulled = false
    this.mesh.renderOrder = 3
    this.scene = scene
    scene.add(this.mesh)
  }
  place(x, y, z, yaw = 0) {
    this.mesh.position.set(x, y + 0.075, z)
    this.mesh.rotation.y = yaw
  }
  // it lands: one flash, then gone
  land() {
    if (this.landT < 0) this.landT = 0
  }
  cancel() {
    if (this.landT < 0) this.landT = 0.2
  }
  // k: how near the blow is, if something else keeps the time
  update(dt, k = null) {
    this.t += dt
    const u = this.mat.uniforms
    u.time.value = this.t
    if (this.landT >= 0) {
      this.landT += dt
      u.k.value = 1
      u.land.value = Math.max(0, 1 - this.landT / 0.16)
      u.fade.value = Math.max(0, 1 - this.landT / 0.42)
      if (this.landT > 0.42) this.dispose()
      return
    }
    u.k.value = Math.min(1, k ?? this.t / this.dur)
    u.fade.value = Math.min(1, this.t / 0.14)
  }
  dispose() {
    if (this.done) return
    this.done = true
    this.scene.remove(this.mesh)
    this.mat.dispose()
  }
}

// Is a point in the shape? pad widens it (a body has a width).
export function inShape(m, x0, z0, yaw, x, z, pad = 0) {
  const dx = x - x0
  const dz = z - z0
  const s = Math.sin(yaw)
  const c = Math.cos(yaw)
  const fwd = dx * s + dz * c
  const side = dx * c - dz * s
  if (m.shape === 'lane') return Math.abs(side) < m.r + pad && fwd > -pad && fwd < m.len + pad
  const d = Math.hypot(dx, dz)
  if (d > m.r + pad) return false
  if (m.shape === 'circle' || d < 0.5) return true
  return Math.abs(Math.atan2(side, fwd)) < m.arc / 2 + pad / Math.max(0.6, d)
}
// The nearest way out of it, with a little room to spare.
export function wayOut(m, x0, z0, yaw, x, z, room = 0.9) {
  const dx = x - x0
  const dz = z - z0
  const s = Math.sin(yaw)
  const c = Math.cos(yaw)
  const side = dx * c - dz * s
  const d = Math.hypot(dx, dz)
  if (m.shape === 'lane') {
    const go = (side < 0 ? -1 : 1) * (m.r + room) - side
    return { x: x + c * go, z: z - s * go }
  }
  if (m.shape === 'cone' && d > 0.3 && m.r + room - d > d * (m.arc / 2)) {
    // round the side of the fan
    const a = yaw + (side < 0 ? -1 : 1) * (m.arc / 2 + room / Math.max(0.8, d))
    return { x: x0 + Math.sin(a) * d, z: z0 + Math.cos(a) * d }
  }
  const a = d > 0.05 ? Math.atan2(dx, dz) : Math.random() * 6.28
  return { x: x0 + Math.sin(a) * (m.r + room), z: z0 + Math.cos(a) * (m.r + room) }
}
