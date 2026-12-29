// Visual effects: soft particles (fire, smoke, embers, sparks, dust), debris,
// blood decals, tracers, muzzle flashes, explosions, flames and rain.
import * as THREE from 'three'
import { view } from './view.js'

// ---------------------------------------------------------------- shared textures
function radialTex(stops, size = 64) {
  const c = document.createElement('canvas')
  c.width = c.height = size
  const g = c.getContext('2d')
  const gr = g.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2)
  for (const [o, col] of stops) gr.addColorStop(o, col)
  g.fillStyle = gr
  g.fillRect(0, 0, size, size)
  const t = new THREE.CanvasTexture(c)
  return t
}
let SOFT = null
let PUFF = null
function softTex() {
  if (!SOFT) SOFT = radialTex([[0, 'rgba(255,255,255,1)'], [0.35, 'rgba(255,255,255,0.55)'], [1, 'rgba(255,255,255,0)']])
  return SOFT
}
function puffTex() {
  if (PUFF) return PUFF
  const s = 128
  const c = document.createElement('canvas')
  c.width = c.height = s
  const g = c.getContext('2d')
  for (let i = 0; i < 14; i++) {
    const x = s / 2 + (Math.random() - 0.5) * s * 0.4
    const y = s / 2 + (Math.random() - 0.5) * s * 0.4
    const r = s * (0.18 + Math.random() * 0.2)
    const gr = g.createRadialGradient(x, y, 0, x, y, r)
    gr.addColorStop(0, 'rgba(255,255,255,0.35)')
    gr.addColorStop(1, 'rgba(255,255,255,0)')
    g.fillStyle = gr
    g.fillRect(0, 0, s, s)
  }
  PUFF = new THREE.CanvasTexture(c)
  return PUFF
}
let BLOOD = null
function bloodTex() {
  if (BLOOD) return BLOOD
  const s = 128
  const c = document.createElement('canvas')
  c.width = c.height = s
  const g = c.getContext('2d')
  g.fillStyle = '#fff'
  for (let i = 0; i < 16; i++) {
    const r = 5 + Math.random() * 22
    const a = Math.random() * Math.PI * 2
    const d = Math.random() * 28
    g.beginPath()
    g.arc(64 + Math.cos(a) * d, 64 + Math.sin(a) * d, r, 0, Math.PI * 2)
    g.fill()
  }
  for (let i = 0; i < 26; i++) {
    const a = Math.random() * Math.PI * 2
    const d = 36 + Math.random() * 24
    g.beginPath()
    g.arc(64 + Math.cos(a) * d, 64 + Math.sin(a) * d, 1 + Math.random() * 3, 0, Math.PI * 2)
    g.fill()
  }
  BLOOD = new THREE.CanvasTexture(c)
  return BLOOD
}
let SCORCH = null
function scorchTex() {
  if (!SCORCH) SCORCH = radialTex([[0, 'rgba(255,255,255,0.95)'], [0.5, 'rgba(255,255,255,0.6)'], [1, 'rgba(255,255,255,0)']], 128)
  return SCORCH
}
let RING = null
export function ringTex() {
  if (RING) return RING
  const c = document.createElement('canvas')
  c.width = c.height = 128
  const g = c.getContext('2d')
  g.strokeStyle = '#fff'
  g.lineWidth = 6
  g.beginPath()
  g.arc(64, 64, 56, 0, Math.PI * 2)
  g.stroke()
  g.globalAlpha = 0.5
  g.lineWidth = 2
  g.beginPath()
  g.arc(64, 64, 46, 0, Math.PI * 2)
  g.stroke()
  RING = new THREE.CanvasTexture(c)
  return RING
}

// ---------------------------------------------------------------- soft particle cloud
const PVERT = /* glsl */ `
attribute float size;
attribute vec4 pcolor;
attribute float spin;
uniform float scale;
varying vec4 vColor;
varying float vSpin;
#include <fog_pars_vertex>
void main() {
  vColor = pcolor;
  vSpin = spin;
  vec4 mvPosition = modelViewMatrix * vec4(position, 1.0);
  gl_PointSize = size * scale / -mvPosition.z;
  gl_Position = projectionMatrix * mvPosition;
  #include <fog_vertex>
}`
const PFRAG = /* glsl */ `
uniform sampler2D map;
uniform float light;
varying vec4 vColor;
varying float vSpin;
#include <fog_pars_fragment>
void main() {
  vec2 c = gl_PointCoord - 0.5;
  float s = sin(vSpin), co = cos(vSpin);
  vec2 uv = vec2(c.x * co - c.y * s, c.x * s + c.y * co) + 0.5;
  vec4 t = texture2D(map, uv);
  gl_FragColor = vec4(vColor.rgb * light, vColor.a * t.a);
  if (gl_FragColor.a < 0.003) discard;
  #include <fog_fragment>
}`

class Cloud {
  constructor(scene, { max = 600, additive = false, texture }) {
    this.max = max
    this.n = 0
    const g = new THREE.BufferGeometry()
    this.pos = new Float32Array(max * 3)
    this.size = new Float32Array(max)
    this.col = new Float32Array(max * 4)
    this.spin = new Float32Array(max)
    g.setAttribute('position', new THREE.BufferAttribute(this.pos, 3).setUsage(THREE.DynamicDrawUsage))
    g.setAttribute('size', new THREE.BufferAttribute(this.size, 1).setUsage(THREE.DynamicDrawUsage))
    g.setAttribute('pcolor', new THREE.BufferAttribute(this.col, 4).setUsage(THREE.DynamicDrawUsage))
    g.setAttribute('spin', new THREE.BufferAttribute(this.spin, 1).setUsage(THREE.DynamicDrawUsage))
    g.setDrawRange(0, 0)
    this.mat = new THREE.ShaderMaterial({
      uniforms: THREE.UniformsUtils.merge([THREE.UniformsLib.fog, { map: { value: texture }, scale: { value: 600 }, light: { value: 1 } }]),
      vertexShader: PVERT,
      fragmentShader: PFRAG,
      transparent: true,
      depthWrite: false,
      blending: additive ? THREE.AdditiveBlending : THREE.NormalBlending,
      fog: true,
    })
    this.mat.uniforms.map.value = texture
    this.points = new THREE.Points(g, this.mat)
    this.points.frustumCulled = false
    this.points.renderOrder = additive ? 3 : 2
    scene.add(this.points)
    this.list = []
  }
  spawn(p) {
    if (this.list.length >= this.max) this.list.shift()
    this.list.push(p)
  }
  update(dt, camScale) {
    this.mat.uniforms.scale.value = camScale
    let n = 0
    for (let i = this.list.length - 1; i >= 0; i--) {
      const p = this.list[i]
      p.age += dt
      if (p.age >= p.life) {
        this.list.splice(i, 1)
        continue
      }
    }
    for (const p of this.list) {
      const t = p.age / p.life
      p.vy += (p.g ?? 0) * dt
      p.vx *= 1 - (p.drag ?? 0) * dt
      p.vz *= 1 - (p.drag ?? 0) * dt
      p.x += p.vx * dt
      p.y += p.vy * dt
      p.z += p.vz * dt
      if (p.floor && p.y < 0.02) {
        p.y = 0.02
        p.vy *= -0.2
      }
      this.pos[n * 3] = p.x
      this.pos[n * 3 + 1] = p.y
      this.pos[n * 3 + 2] = p.z
      this.size[n] = p.s0 + (p.s1 - p.s0) * t
      const fade = t < (p.fadeIn ?? 0.1) ? t / (p.fadeIn ?? 0.1) : 1 - Math.pow((t - (p.fadeIn ?? 0.1)) / (1 - (p.fadeIn ?? 0.1)), p.fadePow ?? 1.4)
      const c0 = p.c0
      const c1 = p.c1 || c0
      this.col[n * 4] = c0.r + (c1.r - c0.r) * t
      this.col[n * 4 + 1] = c0.g + (c1.g - c0.g) * t
      this.col[n * 4 + 2] = c0.b + (c1.b - c0.b) * t
      this.col[n * 4 + 3] = p.a * fade
      this.spin[n] = (p.rot || 0) + (p.vr || 0) * p.age
      n++
    }
    const g = this.points.geometry
    g.setDrawRange(0, n)
    g.attributes.position.needsUpdate = true
    g.attributes.size.needsUpdate = true
    g.attributes.pcolor.needsUpdate = true
    g.attributes.spin.needsUpdate = true
  }
}

// ---------------------------------------------------------------- flames
// Animated flame on a camera-facing quad: noise-distorted teardrop shape.
const FVERT = /* glsl */ `
varying vec2 vUv;
uniform float seed;
void main() {
  vUv = uv;
  vec4 mv = modelViewMatrix * vec4(0.0, 0.0, 0.0, 1.0);
  vec2 scale = vec2(length(modelMatrix[0].xyz), length(modelMatrix[1].xyz));
  mv.xy += (position.xy) * scale;
  gl_Position = projectionMatrix * mv;
}`
const FFRAG = /* glsl */ `
varying vec2 vUv;
uniform float time;
uniform float seed;
uniform float intensity;
float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
  vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
  return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}
float fbm(vec2 p) {
  float s = 0.0;
  float a = 0.5;
  for (int i = 0; i < 4; i++) { s += a * noise(p); p = p * 2.03 + vec2(1.7, 9.2); a *= 0.5; }
  return s;
}
// Three tongues of flame licking up through rising, warped turbulence; the
// colour comes from the heat: deep red at the edges, orange, yellow, and a
// white-hot core low down.
void main() {
  vec2 uv = vUv;
  float t = time + seed * 10.0;
  vec2 q = vec2(uv.x * 3.2, uv.y * 2.4 - t * 2.1);
  float warp = fbm(q * 1.6 + vec2(0.0, -t * 0.7));
  float n = fbm(q + vec2(warp * 0.9, 0.0));
  float x = (uv.x - 0.5) * 2.0;
  float tongues = 0.0;
  for (int k = 0; k < 3; k++) {
    float fk = float(k);
    float off = (fk - 1.0) * 0.34 + sin(t * 1.3 + fk * 2.1 + seed * 6.0) * 0.07;
    float top = 0.62 + 0.3 * (0.5 + 0.5 * sin(t * 3.1 + fk * 1.9 + seed * 3.0)) - abs(fk - 1.0) * 0.12;
    float w = (max(0.0, 1.0 - uv.y / top) * 0.46 + 0.03) * smoothstep(-0.12, 0.2, uv.y);
    float d = abs(x - off * (1.0 - uv.y * 0.8) + (n - 0.5) * 0.7 * uv.y);
    tongues = max(tongues, 1.0 - smoothstep(w * 0.35, w, d));
  }
  float shape = tongues * smoothstep(0.0, 0.16 + 0.12 * n, uv.y);
  float heat = shape * (1.05 - uv.y) * (0.55 + 0.75 * n);
  if (heat < 0.02) discard;
  vec3 col = vec3(1.0, 0.16, 0.03) * smoothstep(0.0, 0.25, heat)
    + vec3(0.0, 0.42, 0.08) * smoothstep(0.2, 0.55, heat)
    + vec3(0.0, 0.32, 0.5) * smoothstep(0.5, 0.95, heat);
  float a = clamp(heat * 1.7, 0.0, 1.0);
  gl_FragColor = vec4(col * intensity, a);
}`
const flameMats = []
// solid: hides what is behind it, so a big fire keeps its colour by day.
export function makeFlame(w = 0.6, h = 1, intensity = 3, solid = false) {
  const m = new THREE.ShaderMaterial({
    uniforms: { time: { value: 0 }, seed: { value: Math.random() }, intensity: { value: intensity } },
    vertexShader: FVERT,
    fragmentShader: FFRAG,
    transparent: true,
    depthWrite: false,
    blending: solid ? THREE.NormalBlending : THREE.AdditiveBlending,
  })
  flameMats.push(m)
  const g = new THREE.PlaneGeometry(1, 1)
  g.translate(0, 0.5, 0)
  const mesh = new THREE.Mesh(g, m)
  mesh.scale.set(w, h, 1)
  mesh.renderOrder = 4
  mesh.frustumCulled = false
  mesh.userData.flame = true
  return mesh
}
// a flame that is done with
export function dropFlame(mesh) {
  const i = flameMats.indexOf(mesh.material)
  if (i >= 0) flameMats.splice(i, 1)
  mesh.geometry.dispose()
  mesh.material.dispose()
}
export function tickFlames(t) {
  for (const m of flameMats) m.uniforms.time.value = t
}

// ---------------------------------------------------------------- FX manager
const _up = new THREE.Vector3(0, 1, 0)
const C = (h) => new THREE.Color(h)
const clamp01 = (v) => Math.max(0, Math.min(1, v))
// A strip along +z from the start that always turns its face to the eye, so
// it reads as a bar of light from the side and from behind the lamp alike.
let BEAM_GEO = null
function beamMesh() {
  if (!BEAM_GEO) {
    const g = new THREE.PlaneGeometry(2, 1, 1, 18)
    g.translate(0, 0.5, 0)
    g.rotateX(Math.PI / 2)
    BEAM_GEO = g
  }
  const color = { value: new THREE.Color() }
  const k = { value: 1 }
  const len = { value: 1 }
  const mat = new THREE.ShaderMaterial({
    uniforms: { color, k, len },
    transparent: true,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
    side: THREE.DoubleSide,
    vertexShader: `varying float vX; varying float vT; varying float vD; uniform float k; uniform float len;
void main() { vT = position.z; vX = position.x; vec3 p = (modelViewMatrix * vec4(0.0, 0.0, position.z, 1.0)).xyz; vec3 ax = normalize((modelViewMatrix * vec4(0.0, 0.0, 1.0, 0.0)).xyz);
vec3 sd = cross(ax, normalize(-p)); float l = length(sd); sd = l > 0.001 ? sd / l : vec3(1.0, 0.0, 0.0); float w = (0.16 + 0.2 * k) * mix(0.45, 1.0, smoothstep(0.0, 1.2 / len, vT)); vD = length(p); w *= clamp(vD * 0.2, 1.0, 2.0); gl_Position = projectionMatrix * vec4(p + sd * vX * w, 1.0); }`,
    fragmentShader: `varying float vX; varying float vT; varying float vD; uniform vec3 color; uniform float k; uniform float len;
void main() { float x = abs(vX); float core = exp(-x * x * 60.0); float halo = pow(1.0 - x, 2.0);
float ends = smoothstep(0.0, 0.25 / len, vT) * smoothstep(0.0, 0.2 / len, 1.0 - vT); float fl = 0.9 + 0.1 * sin(vT * len * 3.0 - k * 40.0);
vec3 c = color * halo * 1.5 + vec3(1.0, 0.86, 0.55) * core * 2.6; float a = pow(k, 0.8) * ends * fl * smoothstep(0.2, 0.8, vD); gl_FragColor = vec4(c * a * 1.25, a); }`,
  })
  const m = new THREE.Mesh(BEAM_GEO, mat)
  m.frustumCulled = false
  m.renderOrder = 5
  return { m, color, k, len }
}
// A front of pressure: a curved sheet of air a sixth of the way round, bright
// along its leading band and gone at its ends, that grows as it travels.
let WAVE_GEO = null
const WAVE_ARC = 1.3
function waveMesh() {
  WAVE_GEO ||= new THREE.CylinderGeometry(1, 1, 1, 40, 1, true, -WAVE_ARC / 2, WAVE_ARC)
  const k = { value: 0 }
  const m = new THREE.Mesh(
    WAVE_GEO,
    new THREE.ShaderMaterial({
      uniforms: { k },
      transparent: true,
      depthWrite: false,
      side: THREE.DoubleSide,
      vertexShader: 'varying vec2 vU;\nvoid main() { vU = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }',
      fragmentShader: `varying vec2 vU; uniform float k;
void main() { float s = smoothstep(0.0, 0.3, vU.x) * smoothstep(0.0, 0.3, 1.0 - vU.x); float y = vU.y * 2.0 - 1.0;
float band = exp(-y * y * 22.0) + 0.5 * exp(-y * y * 3.2) * (0.72 + 0.28 * sin(vU.y * 60.0)); band *= 1.0 - smoothstep(0.75, 1.0, abs(y));
vec3 c = mix(vec3(1.0, 0.16, 0.05), vec3(1.7, 1.25, 0.95), exp(-y * y * 60.0)); gl_FragColor = vec4(c, min(1.0, band * s * k * 1.15)); }`,
    }),
  )
  m.renderOrder = 4
  m.frustumCulled = false
  return { m, k }
}
// a thin ring on the ground that passes under walls
let EYE_GEO = null
function eyeMesh() {
  EYE_GEO ||= new THREE.RingGeometry(0.486, 0.5, 96).rotateX(-Math.PI / 2)
  const m = new THREE.Mesh(EYE_GEO, new THREE.MeshBasicMaterial({ color: new THREE.Color('#7fe0ff').multiplyScalar(1.7), transparent: true, depthWrite: false, depthTest: false, blending: THREE.AdditiveBlending, side: THREE.DoubleSide }))
  m.renderOrder = 6
  return m
}
const TRACER_GEO = new THREE.BoxGeometry(0.03, 0.03, 1)
export class FX {
  constructor(scene) {
    this.scene = scene
    // debris chunks
    this.maxDebris = 500
    this.debris = new THREE.InstancedMesh(new THREE.IcosahedronGeometry(0.038, 0), new THREE.MeshStandardMaterial({ roughness: 0.6, flatShading: true }), this.maxDebris)
    this.debris.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
    this.debris.frustumCulled = false
    this.debris.count = 0
    this.debris.castShadow = false
    scene.add(this.debris)
    this.pool = []
    this.glow = new Cloud(scene, { max: 900, additive: true, texture: softTex() })
    this.smokeC = new Cloud(scene, { max: 500, additive: false, texture: puffTex() })
    this.decals = []
    this.tracers = []
    this.tracerPool = []
    this.rings = []
    this.beams = []
    this.beamPool = []
    this.waves = []
    this.wavePool = []
    this.eyes = []
    this.eyePool = []
    this.emitters = []
    this.lights = []
    // flashes (muzzle, explosion) share two lights: every light in a scene is
    // paid for on every lit pixel, lit or not
    for (let i = 0; i < 2; i++) {
      const l = new THREE.PointLight('#ffb060', 0, 9, 2)
      l.position.set(0, -50, 0)
      scene.add(l)
      this.lights.push({ l, t: 0, dur: 0.1, peak: 0 })
    }
    this._m = new THREE.Matrix4()
    this._q = new THREE.Quaternion()
    this._s = new THREE.Vector3()
    this._p = new THREE.Vector3()
    this.camScale = 600
    this.rain = null
  }
  setViewport(heightPx, fovDeg) {
    this.camScale = heightPx / (2 * Math.tan(THREE.MathUtils.degToRad(fovDeg) / 2))
  }
  // ---- debris & blood
  burst(pos, color, n = 10, speed = 3, life = 0.8, up = 2.5, size = 1) {
    const col = color instanceof THREE.Color ? color : C(color)
    for (let i = 0; i < n; i++) {
      if (this.pool.length >= this.maxDebris) this.pool.shift()
      const a = Math.random() * Math.PI * 2
      const sp = speed * (0.3 + Math.random() * 0.7)
      this.pool.push({ x: pos.x, y: pos.y, z: pos.z, vx: Math.cos(a) * sp, vy: up * (0.4 + Math.random()), vz: Math.sin(a) * sp, life, age: 0, rot: Math.random() * 6, size: size * (0.6 + Math.random() * 0.8), color: col })
    }
  }
  blood(pos, big = false) {
    // droplets thrown off, and a quick dark mist where the blow landed
    this.burst(new THREE.Vector3(pos.x, pos.y || 1, pos.z), '#4e0a0a', big ? 16 : 7, 2.4, 0.7, 2, 0.45)
    for (let i = 0; i < (big ? 5 : 2); i++) {
      this.smokeC.spawn({ x: pos.x + (Math.random() - 0.5) * 0.15, y: (pos.y || 1) + Math.random() * 0.2, z: pos.z + (Math.random() - 0.5) * 0.15, vx: (Math.random() - 0.5) * 1.2, vy: Math.random() * 0.6, vz: (Math.random() - 0.5) * 1.2, life: 0.35 + Math.random() * 0.2, age: 0, s0: 0.14, s1: big ? 0.75 : 0.45, a: 0.55, c0: C('#5c0b0b'), c1: C('#2e0505'), rot: Math.random() * 6, vr: 0, fadeIn: 0.02 })
    }
    if (big || Math.random() < 0.5) this.decal(pos, big ? 1.2 : 0.6, '#4a0c0c', bloodTex())
  }
  decal(pos, size, color, map, opacity = 0.85) {
    let d
    if (this.decals.length > 80) d = this.decals.shift()
    else {
      d = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.MeshStandardMaterial({ transparent: true, depthWrite: false, polygonOffset: true, polygonOffsetFactor: -4, roughness: 0.4 }))
      d.rotation.x = -Math.PI / 2
      d.renderOrder = 1
      this.scene.add(d)
    }
    // a new shader only when the decal gains or loses a texture
    if (!d.material.map !== !map) d.material.needsUpdate = true
    d.material.map = map
    d.material.color.set(color)
    d.material.opacity = opacity
    d.position.set(pos.x + (Math.random() - 0.5) * 0.3, 0.012 + this.decals.length * 0.0001, pos.z + (Math.random() - 0.5) * 0.3)
    d.rotation.z = Math.random() * 6
    d.scale.setScalar(size * (0.7 + Math.random() * 0.6))
    this.decals.push(d)
  }
  // ---- guns
  // Tracers come from a pool: a shot used to make (and throw away) a mesh,
  // a geometry and a material of its own.
  tracer(from, to, color = '#ffd890') {
    const len = from.distanceTo(to)
    let m = this.tracerPool.pop()
    if (!m) m = new THREE.Mesh(TRACER_GEO, new THREE.MeshBasicMaterial({ transparent: true, blending: THREE.AdditiveBlending, depthWrite: false }))
    m.material.color.set(color).multiplyScalar(4)
    m.material.opacity = 0.9
    m.scale.set(1, 1, len)
    m.position.copy(from).lerp(to, 0.5)
    m.lookAt(to)
    this.scene.add(m)
    this.tracers.push({ m, t: 0.06 })
  }
  // ---- the named weapons (world/named.js)
  // Daybreak: a bar of light, hot white in the middle, that hangs a moment
  beam(from, to, color = '#ff9d1c') {
    const len = Math.max(0.1, from.distanceTo(to))
    const b = this.beamPool.pop() || beamMesh()
    b.color.value.set(color)
    b.k.value = 1
    b.len.value = len
    b.m.position.copy(from)
    b.m.lookAt(to)
    b.m.scale.set(1, 1, len)
    this.scene.add(b.m)
    this.beams.push({ b, t: 0, dur: 0.42 })
    const d = to.clone().sub(from).normalize()
    // (in your own hands the lamp is right in front of you: no wall of glare)
    const near = Math.min(1, view.camera.position.distanceTo(from) / 4)
    this.glow.spawn({ x: from.x, y: from.y, z: from.z, vx: 0, vy: 0, vz: 0, life: near < 0.4 ? 0.1 : 0.2, age: 0, s0: 1.5 * near, s1: 0.5 * near, a: near < 0.4 ? 0.5 : 0.9, c0: C('#fff0c8').multiplyScalar(2.6), fadeIn: 0.01 })
    this.glow.spawn({ x: to.x, y: to.y, z: to.z, vx: 0, vy: 0, vz: 0, life: 0.32, age: 0, s0: 1.7, s1: 0.4, a: 0.9, c0: C('#ffd890').multiplyScalar(2.6), c1: C(color), fadeIn: 0.01 })
    // dust burning in it
    const n = Math.min(26, Math.round(len * 2.4))
    for (let i = 0; i < n; i++) {
      const t = Math.random() * len
      this.glow.spawn({ x: from.x + d.x * t, y: from.y + d.y * t, z: from.z + d.z * t, vx: (Math.random() - 0.5) * 0.9, vy: 0.2 + Math.random() * 0.8, vz: (Math.random() - 0.5) * 0.9, g: 0.3, life: 0.5 + Math.random() * 0.7, age: 0, s0: 0.07, s1: 0.02, a: 1, c0: C('#ffe2a0').multiplyScalar(2.6), c1: C('#ff8a30'), fadeIn: 0.02 })
    }
    this.sparks(to, 9, '#ffd070')
    this.flash(to.clone().addScaledVector(d, -0.4), '#ffc870', 26, 0.22, 11)
  }
  // Last Call: rings of pressure rolling out, and the street's dust with them
  wave(from, dir, len = 8) {
    for (let i = 0; i < 5; i++) {
      const w = this.wavePool.pop() || waveMesh()
      w.m.position.set(from.x, from.y - 0.25, from.z)
      w.m.rotation.y = Math.atan2(dir.x, dir.z)
      w.m.visible = false
      this.scene.add(w.m)
      this.waves.push({ w, len, t: -i * 0.075, dur: 0.5, k: 1 - i * 0.17 })
    }
    this.flash(from, '#ff8a60', 14, 0.12, 9)
    const yaw = Math.atan2(dir.x, dir.z)
    for (let i = 0; i < 22; i++) {
      const a = yaw + (Math.random() - 0.5) * 1.15
      const sp = len * (1.4 + Math.random() * 1.6)
      const r = 0.6 + Math.random() * len * 0.45
      this.smokeC.spawn({ x: from.x + Math.sin(a) * r, y: Math.max(0.15, from.y - 1.15 + Math.random() * 0.3), z: from.z + Math.cos(a) * r, vx: Math.sin(a) * sp, vy: 0.5 + Math.random() * 0.9, vz: Math.cos(a) * sp, drag: 3.6, life: 0.9 + Math.random() * 0.7, age: 0, s0: 0.35, s1: 1.7, a: 0.3, c0: C('#b0a690'), c1: C('#8e887a'), rot: Math.random() * 6, vr: 0.7, fadeIn: 0.06 })
    }
    for (let i = 0; i < 10; i++) {
      const a = yaw + (Math.random() - 0.5) * 1.1
      const sp = 4 + Math.random() * 6
      this.pool.length < this.maxDebris && this.pool.push({ x: from.x + Math.sin(a) * 1.5, y: 0.1, z: from.z + Math.cos(a) * 1.5, vx: Math.sin(a) * sp, vy: 1.5 + Math.random() * 2.5, vz: Math.cos(a) * sp, life: 0.8, age: 0, rot: Math.random() * 6, size: 0.5 + Math.random() * 0.6, color: C('#7a7264') })
    }
  }
  // Third Eye: where the shot went in, an eye opens and looks around
  eye(pos) {
    for (let i = 0; i < 2; i++) {
      const m = this.eyePool.pop() || eyeMesh()
      m.position.set(pos.x, 0.06 + Math.max(0, pos.y > 2.6 ? pos.y - 1.2 : 0), pos.z)
      this.scene.add(m)
      this.eyes.push({ m, t: -i * 0.22, dur: 1.15, size: 30 - i * 9 })
    }
    this.glow.spawn({ x: pos.x, y: pos.y, z: pos.z, vx: 0, vy: 0, vz: 0, life: 0.3, age: 0, s0: 0.4, s1: 1.7, a: 0.9, c0: C('#9fe8ff').multiplyScalar(2.2), c1: C('#3aa0ff'), fadeIn: 0.05 })
  }
  // Old Flame: a rolling breath of fire from both barrels
  dragon(from, dir, len = 7) {
    const d = dir.clone().normalize()
    this.flash(from.clone().addScaledVector(d, 1.2), '#ff9a40', 55, 0.3, 15)
    // the body of it: rolling, opaque enough to read against a bright street
    for (let i = 0; i < 52; i++) {
      const life = 0.34 + Math.random() * 0.4
      const sp = (len / life) * (0.3 + Math.random() * 0.9) * 1.2
      this.smokeC.spawn({ x: from.x, y: from.y, z: from.z, vx: d.x * sp + (Math.random() - 0.5) * sp * 0.42, vy: d.y * sp + (Math.random() - 0.42) * sp * 0.24, vz: d.z * sp + (Math.random() - 0.5) * sp * 0.42, g: 1.4, drag: 1.4, life, age: 0, s0: 0.2, s1: 1.15 + Math.random() * 0.6, a: 0.9, c0: C(i % 3 ? '#ff9a22' : '#ffd060').multiplyScalar(2.1), c1: C(i % 4 ? '#c22a06' : '#3a1a10').multiplyScalar(i % 4 ? 1.3 : 0.6), rot: Math.random() * 6, vr: (Math.random() - 0.5) * 7, fadeIn: 0.02 })
    }
    for (let i = 0; i < 26; i++) {
      const life = 0.32 + Math.random() * 0.36
      const sp = (len / life) * (0.35 + Math.random() * 0.85) * 1.25
      const k = 0.24
      this.glow.spawn({ x: from.x, y: from.y, z: from.z, vx: d.x * sp + (Math.random() - 0.5) * sp * k, vy: d.y * sp + (Math.random() - 0.4) * sp * k * 0.6, vz: d.z * sp + (Math.random() - 0.5) * sp * k, g: 1.6, drag: 1.5, life, age: 0, s0: 0.2, s1: 1.1, a: 0.5, c0: C('#ffb648').multiplyScalar(1.5), c1: C('#ff3408').multiplyScalar(0.7), fadeIn: 0.02 })
    }
    for (let i = 0; i < 18; i++) {
      const sp = len * (1.2 + Math.random() * 1.8)
      this.glow.spawn({ x: from.x, y: from.y, z: from.z, vx: d.x * sp + (Math.random() - 0.5) * 3.4, vy: d.y * sp + Math.random() * 3, vz: d.z * sp + (Math.random() - 0.5) * 3.4, g: -5, floor: true, life: 0.7 + Math.random() * 0.8, age: 0, s0: 0.075, s1: 0.02, a: 1, c0: C('#ffc860').multiplyScalar(3), c1: C('#ff4a10'), fadeIn: 0.01 })
    }
    for (let i = 0; i < 9; i++) {
      const t = len * (0.25 + Math.random() * 0.6)
      this.smokeC.spawn({ x: from.x + d.x * t, y: from.y + d.y * t + 0.2, z: from.z + d.z * t, vx: d.x * 1.4, vy: 1.3 + Math.random(), vz: d.z * 1.4, life: 1.5 + Math.random(), age: 0, s0: 0.6, s1: 2.2, a: 0.34, c0: C('#2a2624'), c1: C('#5a5550'), rot: Math.random() * 6, vr: 0.5, fadeIn: 0.2 })
    }
  }
  flash(pos, color = '#ffb060', peak = 14, dur = 0.08, dist = 9) {
    const L = this.lights.reduce((a, b) => (a.t < b.t ? a : b))
    L.l.position.copy(pos)
    L.l.color.set(color)
    L.l.distance = dist
    L.peak = peak
    L.dur = dur
    L.t = dur
  }
  muzzle(pos) {
    this.glow.spawn({ x: pos.x, y: pos.y, z: pos.z, vx: 0, vy: 0, vz: 0, life: 0.07, age: 0, s0: 0.9, s1: 0.4, a: 1, c0: C('#ffd27a').multiplyScalar(3), fadeIn: 0.01 })
    for (let i = 0; i < 3; i++) this.glow.spawn({ x: pos.x, y: pos.y, z: pos.z, vx: (Math.random() - 0.5) * 3, vy: Math.random() * 2, vz: (Math.random() - 0.5) * 3, g: -6, life: 0.25, age: 0, s0: 0.08, s1: 0.03, a: 1, c0: C('#ffcf70').multiplyScalar(2) })
    this.smokeC.spawn({ x: pos.x, y: pos.y, z: pos.z, vx: (Math.random() - 0.5) * 0.4, vy: 0.5, vz: (Math.random() - 0.5) * 0.4, life: 0.9, age: 0, s0: 0.25, s1: 0.9, a: 0.25, c0: C('#b8b4ac'), rot: Math.random() * 6, vr: 0.5 })
    this.flash(pos)
  }
  // ---- fire, smoke, sparks
  // A jet of burning fuel: bright and thin at the nozzle, rolling and dark
  // where it breaks up at the end of its reach.
  flameJet(from, dir, len, dt) {
    this.jetAcc = (this.jetAcc || 0) + dt * 70
    while (this.jetAcc > 1) {
      this.jetAcc--
      const life = 0.42 + Math.random() * 0.16
      const sp = (len / life) * (0.85 + Math.random() * 0.25)
      const k = 0.13
      const vx = dir.x * sp + (Math.random() - 0.5) * sp * k
      const vz = dir.z * sp + (Math.random() - 0.5) * sp * k
      this.glow.spawn({ x: from.x, y: from.y, z: from.z, vx, vy: (Math.random() - 0.35) * sp * k, vz, g: 1.4, life, age: 0, s0: 0.22, s1: 1.7, a: 0.8, c0: C('#ffd890').multiplyScalar(2.6), c1: C('#ff3c08').multiplyScalar(0.8), fadeIn: 0.02 })
      if (Math.random() < 0.16) this.smokeC.spawn({ x: from.x + vx * life * 0.8, y: from.y + 0.6, z: from.z + vz * life * 0.8, vx: vx * 0.06, vy: 1.5, vz: vz * 0.06, life: 1.6, age: 0, s0: 0.8, s1: 2.4, a: 0.34, c0: C('#2a2624'), c1: C('#55504c'), rot: Math.random() * 6, vr: 0.6, fadeIn: 0.15 })
    }
  }
  smoke(pos, { size = 1, life = 3, color = '#6e6a64', a = 0.4, vy = 0.8, spread = 0.3 } = {}) {
    this.smokeC.spawn({ x: pos.x + (Math.random() - 0.5) * spread, y: pos.y, z: pos.z + (Math.random() - 0.5) * spread, vx: (Math.random() - 0.5) * 0.3 + 0.15, vy: vy * (0.7 + Math.random() * 0.6), vz: (Math.random() - 0.5) * 0.3, life: life * (0.8 + Math.random() * 0.4), age: 0, s0: size * 0.5, s1: size * 2.2, a, c0: C(color), c1: C('#9a9894'), rot: Math.random() * 6, vr: (Math.random() - 0.5) * 0.6, fadeIn: 0.15 })
  }
  ember(pos, spread = 0.3) {
    this.glow.spawn({ x: pos.x + (Math.random() - 0.5) * spread, y: pos.y, z: pos.z + (Math.random() - 0.5) * spread, vx: (Math.random() - 0.5) * 0.6, vy: 1 + Math.random() * 1.5, vz: (Math.random() - 0.5) * 0.6, g: -0.2, life: 1.2 + Math.random(), age: 0, s0: 0.07, s1: 0.02, a: 1, c0: C('#ffb050').multiplyScalar(3), c1: C('#ff4010'), fadeIn: 0.05 })
  }
  // a breath of warm light round the base of a fire, rising and fading
  fireGlow(pos, size = 1.4) {
    this.glow.spawn({ x: pos.x + (Math.random() - 0.5) * 0.2, y: pos.y, z: pos.z + (Math.random() - 0.5) * 0.2, vx: 0, vy: 0.35, vz: 0, life: 0.7 + Math.random() * 0.4, age: 0, s0: size, s1: size * 1.25, a: 0.16, c0: C('#ff8a34').multiplyScalar(1.6), c1: C('#ff4a10'), fadeIn: 0.25 })
  }
  sparks(pos, n = 8, color = '#ffc860') {
    for (let i = 0; i < n; i++) {
      const a = Math.random() * Math.PI * 2
      this.glow.spawn({ x: pos.x, y: pos.y, z: pos.z, vx: Math.cos(a) * (1 + Math.random() * 3), vy: 1 + Math.random() * 3, vz: Math.sin(a) * (1 + Math.random() * 3), g: -9.8, floor: true, life: 0.4 + Math.random() * 0.4, age: 0, s0: 0.06, s1: 0.02, a: 1, c0: C(color).multiplyScalar(3), fadeIn: 0.01 })
    }
  }
  // a flare bursting high up: a ring of slow bright stars and a wash of light
  starburst(pos, color) {
    this.flash(new THREE.Vector3(pos.x, pos.y, pos.z), color, 90, 0.7, 42)
    for (let i = 0; i < 46; i++) {
      const u = Math.random() * 2 - 1
      const a = Math.random() * Math.PI * 2
      const s = 5 + Math.random() * 1.6
      const r = Math.sqrt(1 - u * u) * s
      this.glow.spawn({ x: pos.x, y: pos.y, z: pos.z, vx: Math.cos(a) * r, vy: u * s + 1, vz: Math.sin(a) * r, g: -2.4, drag: 1.1, life: 1.3 + Math.random() * 0.8, age: 0, s0: 0.32, s1: 0.05, a: 1, c0: C(color).multiplyScalar(3.2), fadeIn: 0.02 })
    }
  }
  dust(pos, n = 6, color = '#a89a80') {
    for (let i = 0; i < n; i++) this.smoke(new THREE.Vector3(pos.x, pos.y ?? 0.2, pos.z), { size: 0.5, life: 1.2, color, a: 0.35, vy: 0.4, spread: 0.6 })
  }
  explosion(pos, r = 3) {
    this.flash(new THREE.Vector3(pos.x, 1.2, pos.z), '#ffa040', 60, 0.35, 16)
    for (let i = 0; i < 26; i++) {
      const a = Math.random() * Math.PI * 2
      const s = Math.random() * r * 2.5
      this.glow.spawn({ x: pos.x, y: 0.5, z: pos.z, vx: Math.cos(a) * s, vy: Math.random() * 4, vz: Math.sin(a) * s, drag: 3, life: 0.5 + Math.random() * 0.3, age: 0, s0: 1.4, s1: 0.4, a: 1, c0: C('#ffc060').multiplyScalar(4), c1: C('#ff3a10'), fadeIn: 0.02 })
    }
    for (let i = 0; i < 16; i++) this.smoke(new THREE.Vector3(pos.x, 0.6, pos.z), { size: 2.2, life: 3.5, color: '#3a3632', a: 0.55, vy: 1.6, spread: r })
    this.sparks(new THREE.Vector3(pos.x, 0.6, pos.z), 24)
    this.burst(new THREE.Vector3(pos.x, 0.5, pos.z), '#3a3530', 24, 6, 1.2, 5, 1.4)
    this.decal(pos, r * 1.5, '#0e0c0a', scorchTex(), 0.8)
  }
  ring(pos, color = '#e8c070', size = 1.2) {
    const m = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.MeshBasicMaterial({ map: ringTex(), color: new THREE.Color(color).multiplyScalar(1.6), transparent: true, depthWrite: false }))
    m.rotation.x = -Math.PI / 2
    m.position.set(pos.x, 0.05, pos.z)
    m.renderOrder = 2
    this.scene.add(m)
    this.rings.push({ m, t: 0, size })
  }
  // Persistent emitters (campfire, chimneys, exhausts). fn(fx, dt) is called each frame.
  addEmitter(fn) {
    const e = { fn, acc: 0, on: true }
    this.emitters.push(e)
    return e
  }
  removeEmitter(e) {
    this.emitters = this.emitters.filter((x) => x !== e)
  }
  // ---- rain
  // Smoke and dust are lit by the scene, not glowing: dim them at night
  // (glows, sparks and embers keep their own light).
  setLight(k) {
    this.smokeC.mat.uniforms.light.value = k
  }
  setRain(intensity, focus) {
    if (intensity <= 0) {
      if (this.rain) this.rain.mesh.visible = false
      this.rainOn = 0
      return
    }
    this.rainOn = intensity
    if (!this.rain) {
      const n = 3000
      const g = new THREE.BoxGeometry(0.012, 0.6, 0.012)
      const m = new THREE.MeshBasicMaterial({ color: '#a8b8c8', transparent: true, opacity: 0.35, depthWrite: false })
      const mesh = new THREE.InstancedMesh(g, m, n)
      mesh.frustumCulled = false
      mesh.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
      this.scene.add(mesh)
      const drops = []
      for (let i = 0; i < n; i++) drops.push({ x: (Math.random() - 0.5) * 70, y: Math.random() * 30, z: (Math.random() - 0.5) * 70, v: 14 + Math.random() * 6 })
      this.rain = { mesh, drops }
    }
    this.rain.mesh.visible = true
    this.rainFocus = focus
  }
  // Snowfall: slow flakes drifting and swaying around the camera focus.
  setSnow(intensity, focus) {
    if (intensity <= 0) {
      if (this.snow) this.snow.mesh.visible = false
      this.snowOn = 0
      return
    }
    this.snowOn = intensity
    if (!this.snow) {
      const n = 2800
      const g = new THREE.OctahedronGeometry(0.035, 0)
      const m = new THREE.MeshBasicMaterial({ color: '#f2f6ff', transparent: true, opacity: 0.9, depthWrite: false })
      const mesh = new THREE.InstancedMesh(g, m, n)
      mesh.frustumCulled = false
      mesh.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
      this.scene.add(mesh)
      const flakes = []
      for (let i = 0; i < n; i++) flakes.push({ x: (Math.random() - 0.5) * 70, y: Math.random() * 24, z: (Math.random() - 0.5) * 70, v: 0.7 + Math.random() * 0.9, ph: Math.random() * 6.28, s: 0.6 + Math.random() * 0.9 })
      this.snow = { mesh, flakes, t: 0 }
    }
    this.snow.mesh.visible = true
    this.snowFocus = focus
  }
  update(dt) {
    if (this.snow && this.snowOn > 0) {
      const S = this.snow
      S.t += dt
      const f = this.snowFocus || { x: 0, z: 0 }
      const cnt = Math.floor(S.flakes.length * this.snowOn)
      for (let i = 0; i < cnt; i++) {
        const d = S.flakes[i]
        d.y -= d.v * dt
        d.x += Math.sin(S.t * 0.9 + d.ph) * 0.35 * dt + 0.25 * dt
        d.z += Math.cos(S.t * 0.7 + d.ph * 1.3) * 0.25 * dt
        if (d.y < 0) {
          d.y += 24
          d.x = (Math.random() - 0.5) * 70
          d.z = (Math.random() - 0.5) * 70
        }
        this._m.makeScale(d.s, d.s, d.s).setPosition(f.x + d.x, d.y, f.z + d.z)
        S.mesh.setMatrixAt(i, this._m)
      }
      S.mesh.count = cnt
      S.mesh.instanceMatrix.needsUpdate = true
    }
    // debris
    let n = 0
    for (let i = this.pool.length - 1; i >= 0; i--) {
      const p = this.pool[i]
      p.age += dt
      if (p.age >= p.life) {
        this.pool.splice(i, 1)
        continue
      }
      p.vy -= 9.8 * dt
      p.x += p.vx * dt
      p.y += p.vy * dt
      p.z += p.vz * dt
      if (p.y < 0.03) {
        p.y = 0.03
        p.vy *= -0.3
        p.vx *= 0.6
        p.vz *= 0.6
      }
      p.rot += dt * 8
      const s = p.size * (1 - p.age / p.life)
      this._q.setFromAxisAngle(_up, p.rot)
      this._s.set(s, s, s)
      this._m.compose(this._p.set(p.x, p.y, p.z), this._q, this._s)
      this.debris.setMatrixAt(n, this._m)
      this.debris.setColorAt(n, p.color)
      n++
    }
    this.debris.count = n
    this.debris.instanceMatrix.needsUpdate = true
    if (this.debris.instanceColor) this.debris.instanceColor.needsUpdate = true
    for (const e of this.emitters) if (e.on) e.fn(this, dt)
    this.glow.update(dt, this.camScale)
    this.smokeC.update(dt, this.camScale)
    for (let i = this.tracers.length - 1; i >= 0; i--) {
      const t = this.tracers[i]
      t.t -= dt
      if (t.t <= 0) {
        this.scene.remove(t.m)
        this.tracerPool.push(t.m)
        this.tracers.splice(i, 1)
      }
    }
    for (let i = this.beams.length - 1; i >= 0; i--) {
      const B = this.beams[i]
      B.t += dt
      B.b.k.value = Math.max(0, 1 - B.t / B.dur)
      if (B.t < B.dur) continue
      this.scene.remove(B.b.m)
      this.beamPool.push(B.b)
      this.beams.splice(i, 1)
    }
    for (let i = this.waves.length - 1; i >= 0; i--) {
      const w = this.waves[i]
      w.t += dt
      const k = clamp01(w.t / w.dur)
      w.w.m.visible = w.t > 0
      const at = 1 - (1 - k) ** 1.8
      const r = 0.45 + at * w.len
      w.w.m.scale.set(r, 0.7 + at * 1.7, r)
      w.w.k.value = (1 - k) ** 0.8 * w.k
      if (k < 1) continue
      this.scene.remove(w.w.m)
      this.wavePool.push(w.w)
      this.waves.splice(i, 1)
    }
    for (let i = this.eyes.length - 1; i >= 0; i--) {
      const e = this.eyes[i]
      e.t += dt
      const k = clamp01(e.t / e.dur)
      e.m.visible = e.t > 0
      e.m.scale.setScalar(0.6 + (1 - (1 - k) ** 3) * e.size)
      e.m.material.opacity = (1 - k) ** 1.5 * 0.85
      if (k < 1) continue
      this.scene.remove(e.m)
      this.eyePool.push(e.m)
      this.eyes.splice(i, 1)
    }
    for (const L of this.lights) {
      if (L.t > 0) {
        L.t -= dt
        L.l.intensity = Math.max(0, L.peak * (L.t / L.dur))
      } else L.l.intensity = 0
    }
    for (let i = this.rings.length - 1; i >= 0; i--) {
      const r = this.rings[i]
      r.t += dt
      const k = r.t / 0.5
      r.m.scale.setScalar(r.size * (0.4 + k * 0.8))
      r.m.material.opacity = 1 - k
      if (k >= 1) {
        this.scene.remove(r.m)
        r.m.material.dispose()
        r.m.geometry.dispose()
        this.rings.splice(i, 1)
      }
    }
    if (this.rain && this.rainOn > 0) {
      const f = this.rainFocus || { x: 0, z: 0 }
      const cnt = Math.floor(this.rain.drops.length * this.rainOn)
      for (let i = 0; i < cnt; i++) {
        const d = this.rain.drops[i]
        d.y -= d.v * dt
        if (d.y < 0) {
          d.y += 30
          d.x = (Math.random() - 0.5) * 70
          d.z = (Math.random() - 0.5) * 70
        }
        this._m.makeTranslation(f.x + d.x + d.y * 0.08, d.y, f.z + d.z)
        this.rain.mesh.setMatrixAt(i, this._m)
      }
      this.rain.mesh.count = cnt
      this.rain.mesh.instanceMatrix.needsUpdate = true
    }
  }
  // Everything this made, for a scene that is going away (a run ends).
  dispose() {
    for (const d of this.decals) d.material.dispose()
    for (const t of this.tracers) t.m.material.dispose()
    for (const m of this.tracerPool) m.material.dispose()
    for (const b of [...this.beams.map((x) => x.b), ...this.beamPool]) b.m.material.dispose()
    for (const w of [...this.waves.map((x) => x.w), ...this.wavePool]) w.m.material.dispose()
    for (const m of [...this.eyes.map((x) => x.m), ...this.eyePool]) m.material.dispose()
    for (const c of [this.glow, this.smokeC]) {
      c.points.geometry.dispose()
      c.mat.dispose()
    }
    this.debris.geometry.dispose()
    this.debris.material.dispose()
    this.debris.dispose()
    if (this.rain) {
      this.rain.mesh.geometry.dispose()
      this.rain.mesh.material.dispose()
      this.rain.mesh.dispose?.()
    }
  }
}
