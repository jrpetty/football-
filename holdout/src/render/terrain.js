// Ground rendering: a splat-mapped terrain shader that blends grass, packed
// dirt, gravel, mud and forest floor with anti-tiling, wind-swept instanced
// grass, and instanced scatter (trees, bushes, rocks) with swaying foliage.
import * as THREE from 'three'
import { CulledSet } from './instcull.js'
import { texSet } from './texgen.js'
import { artTex } from './art.js'
import { mat, cloneMat, FOLIAGE_KEYS, WEATHER, THIN, THIN_FRAG } from './materials.js'
import { grassTuftGeometry } from '../models/nature.js'

export const wind = { time: { value: 0 }, strength: { value: 1 } }

const hash2 = (i, j) => {
  const h = Math.imul(i * 374761393 + j * 668265263, 1274126177)
  return ((h ^ (h >>> 15)) >>> 0) / 2147483648 - 1
}
function vnoise2(x, z) {
  const i = Math.floor(x), j = Math.floor(z)
  let u = x - i, v = z - j
  u = u * u * (3 - 2 * u)
  v = v * v * (3 - 2 * v)
  const a = hash2(i, j), b = hash2(i + 1, j), c = hash2(i, j + 1), d = hash2(i + 1, j + 1)
  return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v
}

// ---------------------------------------------------------------- splat map
// Channels: 0 dirt, 1 gravel, 2 mud/worn earth, 3 forest floor. Grass = 1 − sum.
export class Splat {
  constructor(x0, z0, size, res = 0.5) {
    this.x0 = x0
    this.z0 = z0
    this.size = size
    this.res = res
    this.n = Math.round(size / res)
    this.data = new Float32Array(this.n * this.n * 5)
    this.clear()
    this.bytes = new Uint8Array(this.n * this.n * 4)
    this.tex = new THREE.DataTexture(this.bytes, this.n, this.n, THREE.RGBAFormat)
    this.tex.magFilter = THREE.LinearFilter
    this.tex.minFilter = THREE.LinearFilter
    this.tex.wrapS = this.tex.wrapT = THREE.ClampToEdgeWrapping
    this.tex.needsUpdate = true
    // a dirt road painted across the land: the ground shader presses tyre
    // ruts into it and on past its end (x, near z, far z, strength)
    this.ruts = new THREE.Vector4(0, 0, 0, 0)
    this.seed = 1
  }
  clear() {
    const d = this.data
    for (let i = 0; i < d.length; i += 5) {
      d[i] = d[i + 1] = d[i + 2] = d[i + 3] = 0
      d[i + 4] = 1
    }
  }
  // Blend texel i toward "channel ch at weight v" with alpha a, keeping the
  // other layers in proportion so the weights always sum to one.
  // ch = -1 paints grass back.
  apply(i, ch, v, a) {
    const d = this.data
    const j = i * 5
    const c = ch < 0 ? 4 : ch
    const cur = d[j + c]
    const rest = 1 - cur
    for (let k = 0; k < 5; k++) {
      const target = k === c ? v : rest > 1e-5 ? (d[j + k] * (1 - v)) / rest : k === 4 ? 1 - v : 0
      d[j + k] += (target - d[j + k]) * a
    }
  }
  noiseAt(x, z) {
    // smooth noise at three sizes, -1 to 1: big bays, then a frayed edge
    return vnoise2(x * 0.33, z * 0.33) * 0.9 + vnoise2(x * 0.9 + 7, z * 0.9) * 0.6 + vnoise2(x * 1.9, z * 1.9 + 3) * 0.3
  }
  // Signed-distance painters. feather in metres, jitter adds ragged edges.
  paint(x0, z0, x1, z1, distFn, ch, v, feather = 1, jitter = 0.6) {
    const n = this.n
    const r = this.res
    const i0 = Math.max(0, Math.floor((x0 - feather - jitter - this.x0) / r))
    const i1 = Math.min(n - 1, Math.ceil((x1 + feather + jitter - this.x0) / r))
    const j0 = Math.max(0, Math.floor((z0 - feather - jitter - this.z0) / r))
    const j1 = Math.min(n - 1, Math.ceil((z1 + feather + jitter - this.z0) / r))
    for (let j = j0; j <= j1; j++) {
      const z = this.z0 + (j + 0.5) * r
      for (let i = i0; i <= i1; i++) {
        const x = this.x0 + (i + 0.5) * r
        const dd = distFn(x, z) + this.noiseAt(x, z) * jitter
        if (dd >= feather) continue
        const a = dd <= 0 ? 1 : 1 - dd / feather
        this.apply(j * n + i, ch, v, a * a * (3 - 2 * a))
      }
    }
  }
  rect(x0, z0, x1, z1, ch, v = 1, feather = 1, jitter = 0.6) {
    this.paint(x0, z0, x1, z1, (x, z) => Math.max(x0 - x, x - x1, z0 - z, z - z1), ch, v, feather, jitter)
  }
  circle(cx, cz, rad, ch, v = 1, feather = 1, jitter = 0.4) {
    this.paint(cx - rad, cz - rad, cx + rad, cz + rad, (x, z) => Math.hypot(x - cx, z - cz) - rad, ch, v, feather, jitter)
  }
  line(pts, width, ch, v = 1, feather = 1, jitter = 0.4) {
    if (ch === 0 && width > 3 && pts.length === 2 && pts[0][0] === pts[1][0]) this.ruts.set(pts[0][0], pts[0][1], pts[1][1], 1)
    for (let k = 0; k < pts.length - 1; k++) {
      const [ax, az] = pts[k]
      const [bx, bz] = pts[k + 1]
      const dx = bx - ax
      const dz = bz - az
      const L2 = dx * dx + dz * dz || 1
      this.paint(Math.min(ax, bx) - width, Math.min(az, bz) - width, Math.max(ax, bx) + width, Math.max(az, bz) + width, (x, z) => {
        const t = Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / L2))
        return Math.hypot(x - (ax + dx * t), z - (az + dz * t)) - width / 2
      }, ch, v, feather, jitter)
    }
  }
  // Weight of grass at a world point (bilinear-ish via nearest texel).
  grassAt(x, z) {
    const i = Math.floor((x - this.x0) / this.res)
    const j = Math.floor((z - this.z0) / this.res)
    if (i < 0 || j < 0 || i >= this.n || j >= this.n) return 1
    return this.data[(j * this.n + i) * 5 + 4]
  }
  channelAt(x, z, ch) {
    const i = Math.floor((x - this.x0) / this.res)
    const j = Math.floor((z - this.z0) / this.res)
    if (i < 0 || j < 0 || i >= this.n || j >= this.n) return 0
    return this.data[(j * this.n + i) * 5 + ch]
  }
  upload() {
    const d = this.data
    const b = this.bytes
    const n = this.n * this.n
    for (let i = 0; i < n; i++) for (let k = 0; k < 4; k++) b[i * 4 + k] = Math.max(0, Math.min(255, Math.round(d[i * 5 + k] * 255)))
    this.tex.needsUpdate = true
  }
}

// ---------------------------------------------------------------- terrain material
const TERRAIN_FRAG_PARS = /* glsl */ `
uniform sampler2D tSplat;
uniform vec4 uSplatRect;
uniform sampler2D tGrass;
uniform sampler2D tGrassN;
uniform sampler2D tDirt;
uniform sampler2D tDirtN;
uniform sampler2D tMud;
uniform sampler2D tMudN;
uniform sampler2D tGravel;
uniform sampler2D tGravelN;
uniform sampler2D tForest;
uniform sampler2D tForestN;
uniform sampler2D tNoise;
uniform vec3 uLush;
uniform vec3 uDry;
uniform vec3 uDirtTint;
uniform vec3 uMudTint;
uniform float uWet;
uniform float uSnow;
uniform float uAutumn;
uniform vec4 uRut;
varying vec3 vTW;
varying vec3 vTN;
vec4 tw4;
float twG;
vec2 tNxy;
float tPud;
float tSnowC;
vec2 wp;
vec2 dwx;
vec2 dwy;
float kTile;
// Every ground layer is two pictures: colour, and normal x, y with height in
// blue. Each is read once, or twice in the narrow seams where the anti-tiling
// passes from one lay of the picture to the other (turned by TA). The
// derivatives come in from outside the branches (textureGrad), so a layer that
// is skipped in part of the picture cannot upset the mip level of its
// neighbours.
const mat2 TROT = mat2(-0.4161, 0.9093, -0.9093, -0.4161);
const vec2 TOFF = vec2(0.37, 0.71);
vec3 layC(sampler2D t, float sc) {
  vec3 c = vec3(0.0);
  if (kTile < 0.998) c += (1.0 - kTile) * textureGrad(t, wp * sc, dwx * sc, dwy * sc).rgb;
  if (kTile > 0.002) c += kTile * textureGrad(t, TROT * wp * sc + TOFF, TROT * dwx * sc, TROT * dwy * sc).rgb;
  return c;
}
// how deep a pair of wheels pressed at d metres from the middle of the lane,
// and which way the side of the rut leans
vec2 rutAt(float d, float w) {
  float e = abs(d) - 0.82;
  float k = 1.0 - smoothstep(0.07, w, abs(e));
  return vec2(k, sign(d) * sign(e) * k * (1.0 - k) * 4.0);
}
vec3 layN(sampler2D t, float sc) {
  vec3 n = vec3(0.0);
  if (kTile < 0.998) {
    vec3 a = textureGrad(t, wp * sc, dwx * sc, dwy * sc).xyz;
    n += (1.0 - kTile) * vec3(a.xy * 2.0 - 1.0, a.z);
  }
  if (kTile > 0.002) {
    vec3 b = textureGrad(t, TROT * wp * sc + TOFF, TROT * dwx * sc, TROT * dwy * sc).xyz;
    n += kTile * vec3((b.xy * 2.0 - 1.0) * TROT, b.z);
  }
  return n;
}
`
const TERRAIN_MAP = /* glsl */ `
wp = vTW.xz;
dwx = dFdx(wp);
dwy = dFdy(wp);
vec4 sp = texture2D(tSplat, (wp - uSplatRect.xy) * uSplatRect.zw);
vec3 nz = texture2D(tNoise, wp * 0.0085).rgb;
vec3 nz2 = texture2D(tNoise, wp * 0.041 + 0.37).rgb;
kTile = smoothstep(0.47, 0.55, nz2.g + (nz2.r - 0.5) * 0.12);
// what grows or lies where, before the heights have their say: packed earth
// wears through to trodden patches and grit of its own accord
float worn = smoothstep(0.54, 0.76, nz2.b * 0.45 + nz.g * 0.6) * sp.x * 0.42;
float grit = smoothstep(0.60, 0.78, nz2.r * 0.35 + nz.b * 0.70) * sp.x * 0.4;
tw4 = vec4(sp.x - worn - grit, sp.y + grit, sp.z + worn, sp.w);
twG = max(0.0, 1.0 - dot(sp, vec4(1.0)));
float pn = (nz2.r - 0.5) * 0.9;
tw4 = clamp(tw4 + pn * tw4 * (1.0 - tw4) * 2.0, 0.0, 1.0);
twG = clamp(twG - pn * twG * (1.0 - twG) * 2.0, 0.0, 1.0);
// heights: where two layers meet, the stones and tussocks of one stand
// through the other, and only what shows is read for its colour
vec3 nD = vec3(0.0), nY = vec3(0.0), nM = vec3(0.0), nF = vec3(0.0), nG = vec3(0.0);
float eD = 0.0, eY = 0.0, eM = 0.0, eF = 0.0, eG = 0.0;
#define LAY(e, n, w, t, sc) if (w > 0.02) { n = layN(t, sc); e = w + n.z * 0.42 * min(1.0, w * 5.0); }
LAY(eD, nD, tw4.x, tDirtN, 0.2)
LAY(eY, nY, tw4.y, tGravelN, 0.4)
LAY(eM, nM, tw4.z, tMudN, 0.25)
LAY(eF, nF, tw4.w, tForestN, 0.25)
LAY(eG, nG, twG, tGrassN, 0.25)
float eTop = max(max(max(eD, eY), max(eM, eF)), eG) - 0.16;
tw4 = max(vec4(eD, eY, eM, eF) - eTop, 0.0);
twG = max(eG - eTop, 0.0);
float tsum = dot(tw4, vec4(1.0)) + twG + 1e-5;
tw4 /= tsum;
twG /= tsum;
tNxy = nD.xy * tw4.x + nY.xy * tw4.y + nM.xy * tw4.z + nF.xy * tw4.w + nG.xy * twG;
float tH = nD.z * tw4.x + nY.z * tw4.y + nM.z * tw4.z + nF.z * tw4.w + nG.z * twG;
vec3 tcol = vec3(0.0);
if (tw4.x > 0.01) tcol += tw4.x * layC(tDirt, 0.2) * uDirtTint * mix(vec3(0.84, 0.82, 0.80), vec3(1.16, 1.13, 1.08), smoothstep(0.3, 0.7, nz.r * 0.8 + nz2.g * 0.2));
if (tw4.y > 0.01) tcol += tw4.y * layC(tGravel, 0.4) * vec3(1.07, 0.99, 0.86) * mix(vec3(0.86), vec3(1.08, 1.06, 1.02), nz2.b);
if (tw4.z > 0.01) tcol += tw4.z * layC(tMud, 0.25) * uMudTint * (0.88 + nz2.b * 0.24);
if (tw4.w > 0.01) tcol += tw4.w * layC(tForest, 0.25) * (0.82 + nz2.b * 0.36);
if (twG > 0.01) {
  vec3 gc = layC(tGrass, 0.25) * mix(uLush, uDry, smoothstep(0.38, 0.78, nz.r * 0.75 + nz2.b * 0.4));
  float gl = dot(gc, vec3(0.3, 0.6, 0.1));
  gc = mix(gc, gl * vec3(1.5, 1.08, 0.42), min(1.0, uAutumn) * (0.10 + 0.22 * nz2.g));
  // seen from above the turf is as bright as the tufts on it; at your feet
  // it is the dark between the stalks
  gc = mix(vec3(dot(gc, vec3(0.3, 0.6, 0.1))), gc, 0.86);
  tcol += twG * gc * mix(0.70, 1.16, smoothstep(3.0, 14.0, length(vViewPosition)));
}
// tyre ruts, up the track and into the yard, where they swing apart
if (uRut.w > 0.0 && abs(wp.x - uRut.x) < 7.0 && wp.y > uRut.y - 15.0 && wp.y < uRut.z + 1.0) {
  float rs = max(0.0, uRut.y - 1.0 - wp.y);
  float rd = wp.x - uRut.x + (nz2.r - 0.5) * 0.9;
  float rf = smoothstep(uRut.y - 15.0, uRut.y - 7.0, wp.y);
  vec2 ra = rutAt(rd + rs * rs * 0.030, 0.24) * rf;
  vec2 rb = rutAt(rd - 0.28 - rs * rs * 0.020, 0.20) * rf * 0.6;
  vec2 rr = (ra.x > rb.x ? ra : rb) * smoothstep(0.2, 0.5, nz2.b + nz.r * 0.3) * uRut.w;
  float tread = 0.0;
  float rl = length(vViewPosition);
  if (rl < 26.0) tread = sin((wp.y + abs(fract(rd * 3.2) - 0.5) * 0.5) * 44.0) * (1.0 - smoothstep(12.0, 26.0, rl));
  tcol *= 1.0 - rr.x * (0.30 + 0.07 * tread);
  tNxy.x += rr.y * 0.75;
  tNxy.y += tread * rr.x * 0.22;
  tH -= rr.x * 0.34;
}
// the ground at your feet: the grain again, finer
float tDist = length(vViewPosition);
if (tDist < 9.0) {
  float kN = (1.0 - smoothstep(4.0, 9.0, tDist)) * (1.0 - twG * 0.7);
  vec3 fn = textureGrad(tDirtN, wp * 1.37 + 0.2, dwx * 1.37, dwy * 1.37).xyz;
  tNxy += (fn.xy * 2.0 - 1.0) * 0.55 * kN;
  tcol *= 1.0 + (fn.z - 0.5) * 0.45 * kN;
}
// wet: hollows fill first, the rest goes dark
float tLow = 1.0 - smoothstep(0.22, 0.58, tH);
float tBare = 1.0 - twG - tw4.w * 0.6;
float tDamp = max(uWet * (0.55 + 0.45 * tLow), tw4.z * 0.35 * smoothstep(0.55, 0.75, nz2.b) * (0.4 + 0.6 * tLow));
tPud = smoothstep(0.25, 0.75, uWet * tBare * (tLow * 0.7 + tw4.z * 0.35) * smoothstep(0.38, 0.62, nz.g * 0.5 + nz2.r * 0.5) * 2.2);
tcol *= mix(vec3(1.0), vec3(0.52, 0.5, 0.5), tDamp * (1.0 - twG * 0.5));
tcol *= 1.0 - tPud * 0.35;
tSnowC = 0.0;
if (uSnow > 0.0) {
  // drifts lie thicker on grass and forest floor than on trodden dirt, and
  // fill the hollows before they cover the stones
  float sn = nz.g * 0.5 + nz2.r * 0.35 + (twG + tw4.w) * 0.25 - tw4.z * 0.2 + (0.5 - tH) * 0.16;
  tSnowC = clamp(smoothstep(0.56 - uSnow * 0.3, 0.70 - uSnow * 0.25, sn) * min(1.0, uSnow * 1.25), 0.0, 1.0);
  tcol = mix(tcol, vec3(0.5, 0.53, 0.58) * (0.88 + nz2.g * 0.16), tSnowC);
}
diffuseColor.rgb *= tcol;
`
const TERRAIN_ROUGH = /* glsl */ `
float roughnessFactor = roughness * mix(0.97 - tw4.y * 0.08 - tw4.z * 0.06, 0.5, tDamp * tBare);
roughnessFactor = mix(roughnessFactor, 0.07, tPud * (1.0 - tSnowC));
`
const TERRAIN_NORMAL = /* glsl */ `
{
  vec2 txy = tNxy * 1.15 * (1.0 - tPud * 0.96) * (1.0 - tSnowC * 0.65);
  vec3 tn = vec3(txy, sqrt(max(0.08, 1.0 - dot(txy, txy))));
  vec3 N = normalize(vTN);
  vec3 T = normalize(vec3(1.0, 0.0, 0.0) - N * N.x);
  vec3 B = normalize(cross(T, N));
  vec3 wn = normalize(T * tn.x + B * tn.y + N * tn.z);
  normal = normalize((viewMatrix * vec4(wn, 0.0)).xyz);
}
`
export function terrainMaterial(splat) {
  const m = new THREE.MeshStandardMaterial({ color: '#ffffff', roughness: 1, metalness: 0 })
  const T = (n) => texSet(n)
  const u = {
    tSplat: { value: splat.tex },
    uSplatRect: { value: new THREE.Vector4(splat.x0, splat.z0, 1 / splat.size, 1 / splat.size) },
    tGrass: { value: T('grass').map },
    tGrassN: { value: T('grass').normalMap },
    tDirt: { value: T('dirt').map },
    tDirtN: { value: T('dirt').normalMap },
    tMud: { value: T('mud').map },
    tMudN: { value: T('mud').normalMap },
    tGravel: { value: T('gravel').map },
    tGravelN: { value: T('gravel').normalMap },
    tForest: { value: T('forest').map },
    tForestN: { value: T('forest').normalMap },
    tNoise: { value: T('noise').map },
    uLush: { value: new THREE.Color('#e6f0c8') },
    uDry: { value: new THREE.Color('#f4e0a8') },
    uDirtTint: { value: new THREE.Color('#ffffff') },
    uMudTint: { value: new THREE.Color('#ffffff') },
    uWet: { value: 0 },
    uSnow: WEATHER.uSnow,
    uAutumn: WEATHER.uAutumn,
    uRut: { value: splat.ruts },
  }
  m.userData.uniforms = u
  m.onBeforeCompile = (sh) => {
    Object.assign(sh.uniforms, u)
    sh.vertexShader = sh.vertexShader
      .replace('#include <common>', '#include <common>\nvarying vec3 vTW;\nvarying vec3 vTN;')
      .replace('#include <begin_vertex>', '#include <begin_vertex>\nvTW = (modelMatrix * vec4(transformed, 1.0)).xyz;\nvTN = normalize(mat3(modelMatrix) * objectNormal);')
    sh.fragmentShader = sh.fragmentShader
      .replace('#include <common>', '#include <common>\n' + TERRAIN_FRAG_PARS)
      .replace('#include <map_fragment>', TERRAIN_MAP)
      .replace('#include <roughnessmap_fragment>', TERRAIN_ROUGH)
      .replace('#include <normal_fragment_maps>', TERRAIN_NORMAL)
  }
  m.customProgramCacheKey = () => 'terrain-v4'
  return m
}

// ---------------------------------------------------------------- terrain mesh
export class Terrain {
  constructor(scene, { cx = 56, cz = 56, size = 420, segs = 210, flat = null, splat, height = null }) {
    this.scene = scene
    this.splat = splat
    if (height) this.heightAt = height
    this.flat = flat || { x0: 6, z0: 6, x1: 106, z1: 106 }
    const g = new THREE.PlaneGeometry(size, size, segs, segs)
    g.rotateX(-Math.PI / 2)
    const p = g.attributes.position
    for (let i = 0; i < p.count; i++) {
      const x = p.getX(i) + cx
      const z = p.getZ(i) + cz
      p.setY(i, this.heightAt(x, z))
    }
    g.computeVertexNormals()
    g.translate(cx, 0, cz)
    this.material = terrainMaterial(splat)
    this.mesh = new THREE.Mesh(g, this.material)
    this.mesh.receiveShadow = true
    this.mesh.userData.ground = true
    scene.add(this.mesh)
  }
  // Flat where the camp can grow, rolling hills further out.
  heightAt(x, z) {
    const f = this.flat
    const dx = Math.max(f.x0 - x, 0, x - f.x1)
    const dz = Math.max(f.z0 - z, 0, z - f.z1)
    const d = Math.hypot(dx, dz)
    if (d <= 0) return 0
    const k = Math.min(1, d / 45)
    const ramp = k * k * (3 - 2 * k)
    const n = Math.sin(x * 0.045) * Math.cos(z * 0.038) * 0.6 + Math.sin(x * 0.11 + z * 0.07) * 0.3 + Math.sin(z * 0.13 - x * 0.05) * 0.25
    return ramp * (4 + n * 5) + Math.max(0, d - 60) * 0.12
  }
}

// ---------------------------------------------------------------- wind shader bits
const WIND_PARS = /* glsl */ `
uniform float uWindTime;
uniform float uWindStrength;
`
// Blades and leaf cards are two-sided, but three flips the normal on a back
// face: half of every field faced away from the sun and went dark, a speckle
// of false shadow. Both sides keep the authored (upward or outward) normal.
const SAME_NORMAL_BOTH_SIDES = THREE.ShaderChunk.normal_fragment_begin.replace('gl_FrontFacing ? 1.0 : - 1.0', '1.0')
// Far off, a cut-out's thin parts fade below the cut and it goes bald: lift
// the alpha a little with every mip level.
export const KEEP_COVER = (map, size, k = '0.28') => `{
  vec2 cvx = dFdx(${map}) * ${size}, cvy = dFdy(${map}) * ${size};
  float cvl = 0.5 * log2(max(dot(cvx, cvx), dot(cvy, cvy)) + 1e-6);
  diffuseColor.a *= 1.0 + clamp(cvl, 0.0, 6.0) * ${k};
}
`
// Seen edge-on a card is a streak of smeared leaves: thin it out as it turns
// away. Needs vWW; the colour pass and the depth pass must agree.
const EDGE_ON = `{
  vec3 edN = normalize(cross(dFdx(vWW), dFdy(vWW)));
  vec3 edV = cameraPosition - vWW;
  float edL = length(edV);
  // and one right in your face, when you walk through a bough, melts away
  diffuseColor.a *= smoothstep(0.10, 0.34, abs(dot(edN, edV)) / edL) * smoothstep(0.45, 1.5, edL);
}
`
// The grass field's cards, cut from one sheet. Which plant a tuft shows rides
// in its colour (whole part of red / 2, see GrassField.rebuild): 0 to 3
// grasses, 4 dock, 5 nettles, 6 clover, 7 litter, which lies flat.
function grassMaterial() {
  const m = new THREE.MeshStandardMaterial({ map: artTex('landGrass'), roughness: 0.92, side: THREE.DoubleSide, alphaTest: 0.4 })
  m.onBeforeCompile = (sh) => {
    sh.uniforms.uWindTime = wind.time
    sh.uniforms.uWindStrength = wind.strength
    sh.uniforms.uSnow = WEATHER.uSnow
    sh.uniforms.uAutumn = WEATHER.uAutumn
    sh.fragmentShader = sh.fragmentShader
      .replace('#include <common>', '#include <common>\nuniform float uSnow;\nuniform float uAutumn;\nvarying float vUp;\nvarying float vPlant;')
      .replace('#include <alphatest_fragment>', KEEP_COVER('vMapUv', 'vec2(2048.0, 1024.0)') + 'if (vPlant < 6.5) diffuseColor.a *= smoothstep(0.0, 0.05, vUp - 0.10 * abs(sin(vMapUv.x * 260.0) * sin(vMapUv.x * 611.0)));\n#include <alphatest_fragment>')
      .replace(
        '#include <color_fragment>',
        `#include <color_fragment>
// dark among the roots, where the blades shade one another
diffuseColor.rgb *= mix(0.44, 0.70, smoothstep(0.0, 0.7, vUp));
if (vPlant < 6.5) {
  float gL = dot(diffuseColor.rgb, vec3(0.3, 0.6, 0.1));
  diffuseColor.rgb = mix(vec3(gL), diffuseColor.rgb, 0.86);
  diffuseColor.rgb = mix(diffuseColor.rgb, gL * vec3(1.55, 1.08, 0.4), min(1.0, uAutumn) * 0.42);
}
diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.42, 0.44, 0.41), uSnow * 0.65);`,
      )
      .replace('#include <normal_fragment_begin>', SAME_NORMAL_BOTH_SIDES)
      // hardly any sheen, and light through the blades from behind
      .replace(
        '#include <aomap_fragment>',
        `#include <aomap_fragment>
reflectedLight.indirectSpecular *= 0.15;
reflectedLight.directSpecular *= 0.3;`,
      )
    sh.vertexShader = sh.vertexShader
      .replace('#include <common>', '#include <common>\n' + WIND_PARS + '\nuniform float uSnow;\nattribute float aCard;\nvarying float vUp;\nvarying float vPlant;')
      .replace(
        '#include <color_vertex>',
        `#include <color_vertex>
#ifdef USE_INSTANCING_COLOR
  vPlant = floor(instanceColor.r * 0.5);
  vColor.r = instanceColor.r - vPlant * 2.0;
#else
  vPlant = 0.0;
#endif
  vUp = vPlant > 6.5 ? 1.0 : uv.y;
  vMapUv = vec2(mod(vPlant, 4.0) + 0.004 + uv.x * 0.992, (vPlant < 3.5 ? 1.0 : 0.0) + 0.003 + uv.y * 0.99) * vec2(0.25, 0.5);`,
      )
      .replace(
        '#include <begin_vertex>',
        `#include <begin_vertex>
#ifdef USE_INSTANCING
  if (vPlant > 6.5) {
    // litter: one card on the ground, the other two folded away
    transformed = aCard > 0.5 ? vec3(0.0) : vec3(uv.x - 0.5, 0.02 + uSnow * -0.03, uv.y - 0.5);
  } else {
    transformed.y *= 1.0 - 0.6 * uSnow;
    vec3 ip = instanceMatrix[3].xyz;
    float hk = transformed.y * transformed.y;
    float ph = uWindTime * 1.6 + ip.x * 0.35 + ip.z * 0.27;
    float gust = 0.6 + 0.4 * sin(uWindTime * 0.37 + ip.x * 0.05);
    transformed.x += (sin(ph) * 0.09 + sin(ph * 2.3 + aCard) * 0.03) * hk * uWindStrength * gust;
    transformed.z += cos(ph * 0.8) * 0.06 * hk * uWindStrength * gust;
  }
#endif`,
      )
  }
  m.customProgramCacheKey = () => 'grass-v4'
  return m
}
// Foliage sway for instanced trees (canopy moves more higher up).
const foliageMats = {}
export function foliageMaterial(key = 'leaf') {
  if (foliageMats[key]) return foliageMats[key]
  const broadleaf = key.startsWith('leaf')
  // a maple that has already turned
  const early = key === 'leafCardAutumn' ? '0.95' : '0.0'
  const cards = key.endsWith('Card') || key === 'leafCardAutumn'
  const m = cloneMat(mat(key), (sh) => {
    sh.uniforms.uWindTime = wind.time
    sh.uniforms.uWindStrength = wind.strength
    sh.fragmentShader = sh.fragmentShader.replace('#include <normal_fragment_begin>', SAME_NORMAL_BOTH_SIDES)
    if (cards) sh.fragmentShader = sh.fragmentShader.replace('#include <alphatest_fragment>', KEEP_COVER('vMapUv', '1024.0', '0.1') + EDGE_ON + '#include <alphatest_fragment>')
    if (broadleaf) {
      // seasons: in autumn each tree turns its own gold, orange or red; in
      // winter what is left goes brown under the snow
      sh.uniforms.uAutumn = WEATHER.uAutumn
      sh.fragmentShader = sh.fragmentShader
        .replace('#include <common>', '#include <common>\nuniform float uAutumn;\nvarying float vTurn;')
        .replace(
          '#include <color_fragment>',
          `#include <color_fragment>
  float turned = max(uAutumn, ${early});
  if (turned > 0.0) {
    float tn = vTurn;
    float ln = fract(sin(dot(floor(vWW.xyz * 2.1), vec3(12.9898, 78.233, 37.719))) * 43758.5453);
    vec3 hue = tn < 0.45 ? vec3(0.76, 0.53, 0.1) : tn < 0.8 ? vec3(0.76, 0.38, 0.08) : vec3(0.60, 0.17, 0.08);
    hue = mix(hue, vec3(0.42, 0.3, 0.16), smoothstep(1.0, 1.8, turned));
    float l = dot(diffuseColor.rgb, vec3(0.333));
    float k = clamp(turned, 0.0, 1.0) * ${cards ? '(0.72 + 0.28 * tn) * (0.86 + 0.14 * ln)' : '(0.55 + 0.45 * tn) * (0.75 + 0.25 * ln)'};
    diffuseColor.rgb = mix(diffuseColor.rgb, ${cards ? 'hue * hue * (0.06 + 6.0 * l)' : 'hue * hue * (0.16 + 5.0 * l)'}, k);
  }`,
        )
    }
    foliageWind(sh)
    if (broadleaf) {
      sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nvarying float vTurn;').replace(
        '#include <begin_vertex>',
        `#include <begin_vertex>
  vTurn = 0.3;
#ifdef USE_INSTANCING
  // each tree turns its own colour
  vTurn = fract(sin(dot(floor(instanceMatrix[3].xz * 8.0), vec2(12.9898, 78.233))) * 43758.5453);
#endif`,
      )
    }
  }, (broadleaf ? '-fol-u' : '-fol') + (cards ? 'c' : ''))
  foliageMats[key] = m
  return m
}
// The canopy's sway, as vertex code: the same for the leaf cards' colour pass
// and their depth pass, so the two agree on where every card is.
function foliageWind(sh) {
  sh.uniforms.uWindTime = wind.time
  sh.uniforms.uWindStrength = wind.strength
  // invariant: both programs must place a card on exactly the same depth
  sh.vertexShader = ('invariant gl_Position;\n' + sh.vertexShader)
    .replace('#include <common>', '#include <common>\n' + WIND_PARS)
    .replace(
      '#include <begin_vertex>',
      `#include <begin_vertex>
#ifdef USE_INSTANCING
  vec3 ip = instanceMatrix[3].xyz;
  float hk = max(0.0, transformed.y - 1.0) * 0.012;
  float ph = uWindTime * 0.9 + ip.x * 0.11 + ip.z * 0.09;
  transformed.x += sin(ph) * hk * transformed.y * uWindStrength;
  transformed.z += cos(ph * 0.7) * hk * 0.6 * transformed.y * uWindStrength;
#endif`,
    )
}
// Leaf and needle cards overlap a dozen deep in a forest, and each overlapping
// card used to be shaded in full before the card in front of it covered it.
// So they are drawn twice: first only their alpha-cut shape into the depth
// buffer (cheap), then in colour only where they are the nearest thing.
const prepassMats = new Map()
function foliagePrepass(material, windy) {
  let m = prepassMats.get(material.uuid)
  if (m) return m
  m = new THREE.MeshBasicMaterial({ map: material.map, alphaTest: material.alphaTest, side: material.side, colorWrite: false })
  m.onBeforeCompile = (sh) => {
    if (windy) foliageWind(sh)
    // crowns that thin out (see THIN) must do so here too, pixel for pixel
    Object.assign(sh.uniforms, THIN)
    sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vWW;').replace(
      '#include <project_vertex>',
      `#include <project_vertex>
{
  vec4 thinP = vec4(transformed, 1.0);
#ifdef USE_INSTANCING
  thinP = instanceMatrix * thinP;
#endif
  vWW = (modelMatrix * thinP).xyz;
}`,
    )
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vWW;\nuniform float uThin;\nuniform vec4 uThinBox;').replace('#include <clipping_planes_fragment>', THIN_FRAG + '#include <clipping_planes_fragment>').replace('#include <alphatest_fragment>', KEEP_COVER('vMapUv', '1024.0', '0.1') + EDGE_ON + '#include <alphatest_fragment>')
  }
  m.customProgramCacheKey = () => 'fol-pre4' + (windy ? '-w' : '')
  prepassMats.set(material.uuid, m)
  return m
}
const mainMats = new Map()
function foliageMain(material) {
  let m = mainMats.get(material.uuid)
  if (m) return m
  m = material.clone()
  m.onBeforeCompile = material.onBeforeCompile
  m.customProgramCacheKey = material.customProgramCacheKey
  // the depth pass has already written the front cards; the colour pass only
  // has to land on them (a little forward, since the two programs round alike
  // but not always identically)
  m.depthWrite = false
  m.polygonOffset = true
  m.polygonOffsetFactor = -1
  m.polygonOffsetUnits = -2
  mainMats.set(material.uuid, m)
  return m
}

// ---------------------------------------------------------------- grass field
export class GrassField {
  // cap: room for that many tufts when count starts at zero (a patch laid
  // later, see BaseWorld.setNearGrass)
  // hScale: tuft height (a mown-ish lawn is lower than a field)
  constructor(scene, splat, { count = 40000, area, seed = 7, heightFn = null, avoid = null, cap = 0, hScale = 1 }) {
    this.hScale = hScale
    this.scene = scene
    this.splat = splat
    this.max = count || cap
    this.area = area
    this.seed = seed
    this.heightFn = heightFn
    this.avoid = avoid
    this.material = grassMaterial()
    const im = new THREE.InstancedMesh(grassTuftGeometry(), this.material, Math.max(1, Math.ceil(this.max * 1.06)))
    im.count = 0
    im.castShadow = false
    im.receiveShadow = true
    im.frustumCulled = false
    scene.add(im)
    this.meshes = [im]
    // the camp's field also dresses the yard: litter, and weeds by the fence
    this.yard = count > 0
    // the tufts sit in a grid and only the ones in view are drawn (see
    // instcull.js); far cells are thinned, where tufts are a few pixels
    this.sets = [new CulledSet([im], { colors: true, thin: { near: 55, span: 110, min: 0.35 } })]
    if (count > 0) this.rebuild()
  }
  rebuild() {
    let s = this.seed
    const rnd = () => {
      s = (s * 16807) % 2147483647
      return s / 2147483647
    }
    const A = this.area
    const m = new THREE.Matrix4()
    const q = new THREE.Quaternion()
    const sc = new THREE.Vector3()
    const p = new THREE.Vector3()
    const up = new THREE.Vector3(0, 1, 0)
    const c = new THREE.Color()
    const lush = new THREE.Color('#e8ece0')
    const dry = new THREE.Color('#f4e6c8')
    const cap = this.meshes[0].instanceMatrix.count
    const mats = new Float32Array(cap * 16)
    const cols = new Float32Array(cap * 3)
    const rad = new Float32Array(cap)
    let n = 0
    const put = (plant, x, z, size, high, tone) => {
      if (n >= cap) return
      const y = this.heightFn ? this.heightFn(x, z) : 0
      q.setFromAxisAngle(up, rnd() * Math.PI * 2)
      sc.set(size, high, size)
      m.compose(p.set(x, y, z), q, sc)
      m.toArray(mats, n * 16)
      cols[n * 3] = plant * 2 + Math.min(1.9, c.r * tone)
      cols[n * 3 + 1] = c.g * tone
      cols[n * 3 + 2] = c.b * tone
      rad[n] = 1.3 * Math.max(size, high)
      n++
    }
    const H = this.hScale
    // plants keep company: whole patches gone to seed, nettles in drifts
    for (let t = 0; t < this.max * 3 && n < this.max; t++) {
      const x = A.x0 + rnd() * (A.x1 - A.x0)
      const z = A.z0 + rnd() * (A.z1 - A.z0)
      const w = this.splat.grassAt(x, z)
      if (w < 0.15 || rnd() > w * w) continue
      if (this.avoid && this.avoid(x, z)) continue
      const a = vnoise2(x * 0.09, z * 0.09) + rnd() * 0.5 - 0.25
      const b = vnoise2(x * 0.16 + 40, z * 0.16) + rnd() * 0.4 - 0.2
      let plant = rnd() < 0.55 ? 0 : 1
      if (a > 0.56) plant = 2
      else if (a < -0.5) plant = 3
      else if (b > 0.62) plant = rnd() < 0.6 ? 5 : 4
      else if (b < -0.45) plant = 6
      else if (rnd() < 0.03) plant = 4
      const k = 0.55 + rnd() * rnd() * 0.95
      const size = k * (plant > 3 ? 0.62 : 0.82)
      const high = k * (0.55 + w * 0.45) * H * [0.62, 0.55, 0.85, 0.6, 0.66, 0.8, 0.42][plant]
      c.copy(lush).lerp(dry, Math.max(0, Math.min(1, 0.4 - a * 0.7 + rnd() * 0.2)))
      put(plant, x, z, size, high, 0.86 + rnd() * 0.3)
    }
    if (this.yard) {
      const out = (x, z) => !this.avoid(x, z)
      const more = Math.min(cap, n + Math.ceil(this.max * 0.06))
      for (let t = 0; t < this.max && n < more; t++) {
        const x = A.x0 + rnd() * (A.x1 - A.x0)
        const z = A.z0 + rnd() * (A.z1 - A.z0)
        const bare = 1 - this.splat.grassAt(x, z)
        if (bare < 0.4) continue
        const shut = this.avoid && !out(x, z)
        const r = rnd()
        if (shut && (out(x + 1.3, z) || out(x - 1.3, z) || out(x, z + 1.3) || out(x, z - 1.3))) {
          // the strip along the fence that no one walks on
          if (r < 0.75) {
            c.copy(r < 0.4 ? dry : lush)
            const k = 0.55 + rnd() * 0.5
            put([3, 1, 5, 4, 0, 2][Math.floor(rnd() * 6)], x, z, k * 0.8, k * 0.6 * H, 0.8 + rnd() * 0.25)
          }
        } else if (r < 0.16 + this.splat.channelAt(x, z, 3) * 0.5) {
          const k = 0.45 + rnd() * 0.75
          c.setRGB(0.8, 0.76, 0.7)
          put(7, x, z, k, k, 0.8 + rnd() * 0.35)
        } else if (!shut && r < 0.3) {
          c.copy(dry)
          const k = 0.45 + rnd() * 0.4
          put(rnd() < 0.5 ? 3 : 1, x, z, k * 0.8, k * 0.6 * H, 0.8 + rnd() * 0.25)
        }
      }
    }
    this.sets[0].set(mats.subarray(0, n * 16), cols.subarray(0, n * 3), rad.subarray(0, n))
  }
  // Draw only the tufts in view (camera, shadow box).
  cull(view, focus) {
    for (const cs of this.sets) cs.pack(view, focus)
  }
  setVisible(v) {
    for (const m of this.meshes) m.visible = v
  }
  dispose() {
    for (const m of this.meshes) {
      this.scene.remove(m)
      m.geometry.dispose()
    }
  }
}

// ---------------------------------------------------------------- scatter
// Instanced copies of a kit model (one InstancedMesh per material batch).
export class Scatter {
  // lod: a cheaper model of the same thing, drawn past lodDist metres
  constructor(scene, model, max, { wind: windy = false, shadow = true, lod = null, lodDist = 44 } = {}) {
    this.scene = scene
    this.max = max
    // for each card material a depth-only twin shares the same instances
    const build = (mdl) => {
      const parts = []
      const pres = []
      mdl.updateMatrixWorld(true)
      mdl.traverse((o) => {
        if (!o.isMesh) return
        let material = o.material
        if (windy && FOLIAGE_KEYS.has(material.userData?.key)) material = foliageMaterial(material.userData.key)
        const g = o.geometry.clone()
        g.applyMatrix4(o.matrixWorld)
        const cards = material.alphaTest > 0 && !!material.map
        const im = new THREE.InstancedMesh(g, cards ? foliageMain(material) : material, max)
        im.count = 0
        im.castShadow = shadow && o.castShadow
        im.receiveShadow = true
        im.frustumCulled = false
        scene.add(im)
        parts.push(im)
        if (cards) {
          const pre = new THREE.InstancedMesh(g, foliagePrepass(material, windy), max)
          pre.count = 0
          pre.castShadow = false
          pre.receiveShadow = false
          pre.frustumCulled = false
          pre.renderOrder = -1
          scene.add(pre)
          pres.push(pre)
        }
      })
      return { parts, pres }
    }
    const near = build(model)
    const far = lod ? build(lod) : { parts: [], pres: [] }
    this.parts = near.parts
    this.lodParts = far.parts
    this.pres = [...near.pres, ...far.pres]
    // how far from its own origin any part of the model reaches
    this.reach = 0
    for (const im of [...this.parts, ...this.lodParts]) {
      im.geometry.computeBoundingSphere()
      const b = im.geometry.boundingSphere
      this.reach = Math.max(this.reach, b.center.length() + b.radius)
    }
    this.cs = new CulledSet([...this.parts, ...near.pres], { casts: this.parts.some((p) => p.castShadow), max, lod: this.lodParts.length ? { meshes: [...this.lodParts, ...far.pres], dist: lodDist } : null })
    this.items = []
  }
  set(list) {
    // list: [{ x, y, z, ry, s, sy }]
    const m = new THREE.Matrix4()
    const q = new THREE.Quaternion()
    const sc = new THREE.Vector3()
    const p = new THREE.Vector3()
    const e = new THREE.Euler()
    const n = Math.min(this.max, list.length)
    const mats = new Float32Array(n * 16)
    const rad = new Float32Array(n)
    for (let i = 0; i < n; i++) {
      const it = list[i]
      e.set(it.rx || 0, it.ry || 0, it.rz || 0)
      q.setFromEuler(e)
      sc.set(it.s ?? 1, (it.s ?? 1) * (it.sy ?? 1), it.s ?? 1)
      m.compose(p.set(it.x, it.y || 0, it.z), q, sc)
      m.toArray(mats, i * 16)
      rad[i] = this.reach * (it.s ?? 1) * Math.max(1, it.sy ?? 1)
    }
    this.cs.set(mats, null, rad)
    this.items = list.slice(0, n)
  }
  // Draw only the instances in view (camera, shadow box).
  cull(view, focus) {
    this.cs.pack(view, focus)
  }
  dispose() {
    for (const im of [...this.parts, ...this.lodParts, ...this.pres]) {
      this.scene.remove(im)
      im.geometry.dispose()
    }
  }
}
