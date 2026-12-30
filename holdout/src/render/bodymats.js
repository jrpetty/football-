// The materials people and the dead wear. Everything cut from the body mesh
// keeps the body's own texture coordinates (attribute bodyUv, xy), so art
// baked in Blender on that one body fits every person and every garment:
//   skin   pores, creases, veins, brows and stubble; torn flesh on the dead
//   cloth  folds and shading from simulated clothes, blood and mud
// bodyUv.zw are two 16-bit numbers that are the same over a whole part:
//   skin   z: wounds the body has (8 bits) + 256 when dead
//             + 512 * stubble (0..15) + 8192 at corners under hair
//                                         w: hair colour, 5:6:5
//   cloth  z: folds (0 soft, 1 heavy) + 2 * blood (0..15) + 32 * mud (0..15)
//             + 512 * which way the blood went (0..3)
// Parts that are not cut from the body have bodyUv = 0 and stay as they were.
import * as THREE from 'three'
import { mat, MAT_DEFS, withWeather } from './materials.js'
import { artTex, hasArt } from './art.js'

const PARS_V = /* glsl */ `
attribute vec4 bodyUv;
varying vec2 vBody;
flat varying vec2 vBits;
`
const PARS_F = /* glsl */ `
varying vec2 vBody;
flat varying vec2 vBits;
float bits(float v, float lo, float n) { return mod(floor(v / lo), n); }
// tilt the normal by a map laid out on the body
vec3 bodyBump(vec2 t, vec3 n) {
  vec3 q0 = dFdx(-vViewPosition), q1 = dFdy(-vViewPosition);
  vec2 s0 = dFdx(vBody), s1 = dFdy(vBody);
  vec3 a = cross(q1, n), b = cross(n, q0);
  vec3 T = a * s0.x + b * s1.x, B = a * s0.y + b * s1.y;
  float d = max(dot(T, T), dot(B, B));
  return d == 0.0 ? n : normalize(n + (T * t.x + B * t.y) * inversesqrt(d));
}
`
const vert = (sh) => {
  sh.vertexShader = sh.vertexShader
    .replace('#include <common>', '#include <common>\n' + PARS_V)
    .replace('#include <begin_vertex>', '#include <begin_vertex>\nvBody = bodyUv.xy;\nvBits = floor(bodyUv.zw * 65535.0 + 0.5);')
}
const tex = (sh, names) => {
  for (const [u, n] of Object.entries(names)) sh.uniforms[u] = { value: artTex(n) }
  return Object.keys(names).map((u) => `uniform sampler2D ${u};\n`).join('')
}

function skin(sh) {
  vert(sh)
  sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nvarying float vScalp;').replace('#include <project_vertex>', 'vScalp = mod(floor(vBits.x / 8192.0), 2.0);\n#include <project_vertex>')
  const U = tex(sh, { bSkinC: 'skinC', bSkinN: 'skinN', bSkinM: 'skinM', bGoreC: 'goreC', bGoreN: 'goreN', bDirt: 'dirtM' })
  sh.fragmentShader = sh.fragmentShader
    .replace('#include <common>', '#include <common>\nvarying float vScalp;\n' + U + PARS_F)
    .replace('#include <color_fragment>', /* glsl */ `#include <color_fragment>
float bOn = step(0.0005, vBody.x);
vec3 bN = texture2D(bSkinN, vBody).xyz;
vec3 bM = texture2D(bSkinM, vBody).xyz;
float bDead = bits(vBits.x, 256.0, 2.0);
float bGore = 0.0;
vec2 bTilt = (bN.xy * 2.0 - 1.0) * bOn;
if (bOn > 0.5) {
  vec3 mulC = texture2D(bSkinC, vBody).rgb * 2.0;
  // dark skin flushes less than pale skin
  float pale = clamp(dot(diffuseColor.rgb, vec3(0.5)) * 2.6, 0.45, 1.0);
  mulC = mix(vec3(dot(mulC, vec3(0.3, 0.5, 0.2))), mulC, mix(pale, 0.35, bDead));
  diffuseColor.rgb *= mulC;
  vec3 hairC = vec3(bits(vBits.y, 2048.0, 32.0) / 31.0, bits(vBits.y, 32.0, 64.0) / 63.0, bits(vBits.y, 1.0, 32.0) / 31.0);
  hairC *= hairC;
  diffuseColor.rgb = mix(diffuseColor.rgb, hairC, max(bM.y * 0.92, min(0.9, bM.z * pow(bits(vBits.x, 512.0, 16.0) / 15.0, 1.4) * 1.7)));
  if (bDead > 0.5) {
    vec4 gn = texture2D(bGoreN, vBody);
    float id = floor(gn.a * 8.0);
    float has = bits(vBits.x, exp2(id), 2.0);
    float e = (gn.b - 0.5) * has - (1.0 - has) * 0.5;
    vec3 gc = texture2D(bGoreC, vBody).rgb;
    // dried blood run down from the wounds, and grime
    vec3 dm = texture2D(bDirt, vBody).rgb;
    float dry = smoothstep(0.5, 0.62, mix(dm.g, dm.r, bits(vBits.x, 2.0, 2.0)));
    diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.055, 0.009, 0.006), dry * 0.86);
    diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.06, 0.045, 0.03), smoothstep(0.45, 0.9, dm.b) * 0.45);
    // bruised, veined skin round a wound, then the ragged edge, then what is inside
    diffuseColor.rgb *= mix(vec3(1.0), vec3(0.42, 0.2, 0.2), smoothstep(-0.34, -0.03, e));
    bGore = smoothstep(-0.012, 0.012, e);
    diffuseColor.rgb = mix(diffuseColor.rgb, gc * 0.72, bGore);
    bTilt = mix(bTilt, (gn.xy * 2.0 - 1.0) * 1.3, smoothstep(-0.06, 0.02, e) * has);
  }
}`)
    .replace('#include <roughnessmap_fragment>', /* glsl */ `#include <roughnessmap_fragment>
if (bOn > 0.5) roughnessFactor = mix(bM.x + bDead * 0.06, 0.34, bGore * 0.85);`)
    .replace('#include <normal_fragment_maps>', /* glsl */ `#include <normal_fragment_maps>
if (bOn > 0.5) normal = bodyBump(bTilt, normal);`)
    .replace('#include <aomap_fragment>', /* glsl */ `#include <aomap_fragment>
{
  float bAo = mix(1.0, bN.z * 0.45 + 0.55, bOn);
  float skinRim = 1.0 - saturate(dot(normal, normalize(vViewPosition)));
  skinRim = skinRim * skinRim * skinRim;
  vec3 skinWarm = mix(vec3(1.0, 0.46, 0.32), vec3(0.7, 0.75, 0.6), bDead);
  reflectedLight.indirectDiffuse *= bAo * (1.0 + skinWarm * (0.16 + skinRim * 0.55));
  reflectedLight.directDiffuse *= 1.0 + skinWarm * skinRim * 0.35;
  reflectedLight.directSpecular *= bAo;
  // a sky's worth of sheen makes skin look like wet clay
  reflectedLight.indirectSpecular *= mix(0.42 * bAo, 0.9, bGore);
  // the scalp under hair is in the shade of it and never shines
  float bHair = vScalp * (1.0 - bGore);
  reflectedLight.directSpecular *= 1.0 - bHair * 0.95;
  reflectedLight.indirectSpecular *= 1.0 - bHair * 0.95;
  reflectedLight.directDiffuse *= 1.0 - bHair * 0.45;
  reflectedLight.indirectDiffuse *= 1.0 - bHair * 0.35;
}`)
}
// Light goes a little way into skin: the edge of a shadow is soft and red.
const SSS = /* glsl */ `
#undef RE_Direct
void RE_Direct_Skin(const in IncidentLight L, const in vec3 P, const in vec3 N, const in vec3 V, const in vec3 cN, const in PhysicalMaterial m, inout ReflectedLight r) {
  RE_Direct_Physical(L, P, N, V, cN, m, r);
  float nl = dot(N, L.direction);
  vec3 wrap = saturate((vec3(nl) + vec3(0.34, 0.1, 0.05)) / vec3(1.34, 1.1, 1.05)) - saturate(nl) * vec3(0.94, 1.0, 1.0);
  r.directDiffuse += max(wrap, 0.0) * L.color * BRDF_Lambert(m.diffuseColor) * 0.8;
}
#define RE_Direct RE_Direct_Skin
`

function cloth(sh) {
  vert(sh)
  const U = tex(sh, { bFoldS: 'foldS', bFoldH: 'foldH', bDirt: 'dirtM' })
  sh.fragmentShader = sh.fragmentShader
    .replace('#include <common>', '#include <common>\n' + U + PARS_F)
    .replace('#include <color_fragment>', /* glsl */ `#include <color_fragment>
float bOn = step(0.0005, vBody.x);
vec3 bF = mix(texture2D(bFoldS, vBody).xyz, texture2D(bFoldH, vBody).xyz, bits(vBits.x, 1.0, 2.0));
float bWet = 0.0;
float bShade = 1.0;
vec2 bTilt = vec2(0.0);
if (bOn > 0.5) {
  bTilt = (bF.xy * 2.0 - 1.0) * 1.7;
  vec3 dm = texture2D(bDirt, vBody).rgb;
  bShade = bF.z;
  float blood = bits(vBits.x, 2.0, 16.0) / 15.0;
  float mud = bits(vBits.x, 32.0, 16.0) / 15.0;
  float way = bits(vBits.x, 512.0, 4.0);
  // wear: the high ridges of the folds fade, the valleys hold dirt
  diffuseColor.rgb *= mix(0.74, 1.1, smoothstep(0.45, 1.0, bShade));
  diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.105, 0.075, 0.048), smoothstep(1.02 - mud, 1.32 - mud, dm.b + (1.0 - bShade) * 0.25) * 0.85);
  float bl = way < 1.5 ? dm.r : dm.g;
  if (way > 0.5 && way < 1.5) bl = max(bl, dm.g * 0.9);
  bWet = blood > 0.0 ? smoothstep(1.0 - blood, 1.1 - blood * 0.95, bl) : 0.0;
  diffuseColor.rgb = mix(diffuseColor.rgb, mix(vec3(0.075, 0.008, 0.006), vec3(0.035, 0.007, 0.005), smoothstep(0.5, 1.0, bl)), bWet * 0.93);
}`)
    .replace('#include <roughnessmap_fragment>', /* glsl */ `#include <roughnessmap_fragment>
roughnessFactor = mix(roughnessFactor, 0.5, bWet * 0.7);`)
    .replace('#include <normal_fragment_maps>', /* glsl */ `#include <normal_fragment_maps>
if (bOn > 0.5) normal = bodyBump(bTilt, normal);`)
    .replace('#include <aomap_fragment>', /* glsl */ `#include <aomap_fragment>
if (bOn > 0.5) {
  reflectedLight.indirectDiffuse *= bShade;
  reflectedLight.indirectSpecular *= bShade * bShade;
  reflectedLight.directDiffuse *= 0.5 + 0.5 * bShade;
}`)
}

// Strands: the shine runs across the hair, not round the card, and the card
// itself is lit as the head it lies on.
function strand(sh) {
  vert(sh)
  sh.fragmentShader = sh.fragmentShader
    .replace('#include <common>', '#include <common>\nvarying vec2 vBody;\nvec3 hairDir;\nfloat hairTone;\nfloat hairShade;')
    .replace('#include <map_fragment>', /* glsl */ `
vec4 hA = texture2D(map, vMapUv);
{
  // thin things must not thin out further away
  vec2 px = fwidth(vMapUv) * 1024.0;
  float lod = max(0.0, log2(max(px.x, px.y)));
  // every strand starts and ends on its own
  float along = vBody.x;
  diffuseColor.a = hA.a * (1.0 + min(lod, 2.0) * 0.3) * step(hA.g * 0.16, along + 0.01) * step(along, 1.03 - hA.g * 0.3);
  hairTone = hA.g;
  hairShade = hA.r;
  diffuseColor.rgb *= (0.3 + 0.8 * hA.r) * (0.72 + 0.56 * hA.g);
}`)
    .replace('#include <normal_fragment_maps>', /* glsl */ `
normal = normalize(vNormal);
{
  vec3 q0 = dFdx(-vViewPosition), q1 = dFdy(-vViewPosition);
  vec2 s0 = dFdx(vMapUv), s1 = dFdy(vMapUv);
  vec3 a = cross(q1, normal), b = cross(normal, q0);
  vec3 U = a * s0.x + b * s1.x, V = a * s0.y + b * s1.y;
  hairDir = normalize(V + vec3(1e-6));
  // the inside of a head of hair is in its own shade
  if (dot(normal, normalize(vViewPosition)) < -0.05) diffuseColor.rgb *= 0.4;
  normal = normalize(normal + normalize(U + vec3(1e-6)) * (hA.b - 0.5) * 0.9);
}`)
    .replace('#include <lights_physical_pars_fragment>', /* glsl */ `#include <lights_physical_pars_fragment>
#undef RE_Direct
void RE_Direct_Hair(const in IncidentLight L, const in vec3 P, const in vec3 N, const in vec3 V, const in vec3 cN, const in PhysicalMaterial m, inout ReflectedLight r) {
  float nl = saturate((dot(N, L.direction) + 0.25) / 1.25);
  r.directDiffuse += nl * L.color * BRDF_Lambert(m.diffuseColor);
  vec3 H = normalize(L.direction + V);
  float sh = (hairTone - 0.5) * 0.22;
  float d1 = dot(normalize(hairDir + N * (sh + 0.06)), H), d2 = dot(normalize(hairDir + N * (sh - 0.1)), H);
  float s1 = pow(max(1.0 - d1 * d1, 0.0), 60.0), s2 = pow(max(1.0 - d2 * d2, 0.0), 14.0);
  r.directSpecular += nl * L.color * hairShade * (vec3(0.035) * s1 + m.diffuseColor * 0.42 * s2);
}
#define RE_Direct RE_Direct_Hair
`)
    .replace('#include <aomap_fragment>', /* glsl */ `#include <aomap_fragment>
reflectedLight.indirectDiffuse *= 0.55 + 0.45 * hairShade;
reflectedLight.indirectSpecular *= 0.3 * hairShade;`)
}

const KIND = { strand: 'strand', skin: 'skin', cloth: 'cloth', clothDS: 'cloth', plaid: 'cloth', camo: 'cloth', denim: 'cloth', leather: 'cloth', knit: 'cloth' }
const cache = new Map()
// The body version of a shared material; others are returned as they are.
export function bodyMat(m) {
  const key = m.userData.key
  const kind = KIND[key]
  if (!kind || !hasArt('skinC')) return m
  if (cache.has(key)) return cache.get(key)
  if (kind === 'strand') {
    const h = new THREE.MeshStandardMaterial({ vertexColors: true, map: artTex('hairA'), alphaTest: 0.32, side: THREE.DoubleSide, roughness: 0.62 })
    h.userData = { ...m.userData }
    h.onBeforeCompile = strand
    h.customProgramCacheKey = () => 'body-hair2'
    cache.set(key, h)
    return h
  }
  const c = mat(key).clone()
  c.userData = { ...m.userData }
  if (kind === 'skin') {
    c.map = c.normalMap = c.roughnessMap = null
    c.onBeforeCompile = (sh) => {
      skin(sh)
      sh.fragmentShader = sh.fragmentShader.replace('#include <lights_physical_pars_fragment>', '#include <lights_physical_pars_fragment>\n' + SSS)
    }
    c.customProgramCacheKey = () => 'body-skin1'
  } else if (MAT_DEFS[key].clean) {
    c.onBeforeCompile = cloth
    c.customProgramCacheKey = () => 'body-cloth1'
  } else withWeather(c, key, cloth, 'body1')
  cache.set(key, c)
  return c
}
