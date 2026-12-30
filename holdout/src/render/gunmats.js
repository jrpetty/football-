// Weapons that have been carried for weeks: the finish rubbed off along every
// edge (found from how fast the surface turns), scratches, smudges, chips.
// The wear itself is a tiling picture made by tools/blender/people/wear.py.
import { artTex, hasArt } from './art.js'
import { unpackNormal } from './materials.js'

// key -> [what shows through, how rough it is, how metal, how much rubs off]
const UNDER = {
  gunmetal: ['0.44, 0.43, 0.41', 0.3, 0.9, 1],
  steel: ['0.62, 0.61, 0.58', 0.24, 0.95, 0.7],
  polymer: ['0.115, 0.112, 0.105', 0.55, 0, 0.8],
  stockwood: ['0.36, 0.225, 0.125', 0.72, 0, 0.9],
}
const cache = new Map()
export function wornMat(m) {
  const key = m.userData?.key
  if (!UNDER[key] || !m.map || !hasArt('wearM')) return m
  if (cache.has(key)) return cache.get(key)
  const c = m.clone()
  c.userData = { ...m.userData }
  c.onBeforeCompile = (sh, r) => {
    m.onBeforeCompile(sh, r)
    rubbed(sh, key)
  }
  c.customProgramCacheKey = () => 'worn1-' + key + (m.customProgramCacheKey?.() || '')
  cache.set(key, c)
  return c
}
function rubbed(sh, key) {
  const [col, rough, metal, amt] = UNDER[key]
  {
    sh.uniforms.gWear = { value: artTex('wearM') }
    sh.fragmentShader = sh.fragmentShader
      .replace('#include <common>', '#include <common>\nuniform sampler2D gWear;\nfloat gRub;\nvec3 gM;')
      .replace('#include <color_fragment>', /* glsl */ `#include <color_fragment>
{
  gM = texture2D(gWear, vMapUv * 1.7).rgb;
  vec3 fine = texture2D(gWear, vMapUv * 5.3 + 0.37).rgb;
  vec3 dn = fwidth(normalize(vNormal)), dp = fwidth(vViewPosition);
  float foot = length(dp);
  // one over the radius the surface turns through, in metres
  float turn = length(dn) / max(foot, 1e-6);
  float edge = smoothstep(150.0, 620.0, turn * (0.35 + gM.b * 1.1 + fine.b * 0.35)) * (1.0 - smoothstep(0.0009, 0.0028, foot));
  gRub = clamp(edge * (0.35 + 0.9 * fine.b) + gM.r * 0.5 + smoothstep(0.87, 0.93, gM.b) * 0.55 * fine.g, 0.0, 1.0) * ${amt.toFixed(2)};
  diffuseColor.rgb = mix(diffuseColor.rgb, vec3(${col}), gRub * 0.85);
  // dust and old oil lie in patches
  diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.16, 0.135, 0.105), smoothstep(0.55, 1.0, gM.g) * 0.16);
}`)
      .replace('#include <roughnessmap_fragment>', `#include <roughnessmap_fragment>
roughnessFactor = clamp(mix(roughnessFactor + (gM.g - 0.45) * 0.34, ${rough.toFixed(2)}, gRub), 0.08, 1.0);`)
      .replace('#include <metalnessmap_fragment>', `#include <metalnessmap_fragment>
metalnessFactor = mix(metalnessFactor, ${metal.toFixed(2)}, gRub);`)
  }
}
// In first person the weapon and hands fill the view and the world's own
// weathering is left out: c is a plain copy of the shared material m.
export function closeUp(c, m) {
  const key = m.userData.key
  const skin = key === 'skin'
  if (!hasArt('wearM') || !(skin || (UNDER[key] && m.map))) return c
  const packed = m.userData.packed
  c.onBeforeCompile = (sh) => {
    if (packed) unpackNormal(sh)
    if (skin) pored(sh)
    else rubbed(sh, key)
  }
  c.customProgramCacheKey = () => 'close1-' + key + (packed ? 'p' : '')
  return c
}
function pored(sh) {
  sh.uniforms.gPores = { value: artTex('pores') }
  sh.fragmentShader = sh.fragmentShader
    .replace('#include <common>', '#include <common>\nuniform sampler2D gPores;\nvec3 gP;')
    .replace('#include <color_fragment>', `#include <color_fragment>
gP = texture2D(gPores, vMapUv * 7.0).xyz;
{
  float mot = texture2D(gPores, vMapUv * 1.9 + 0.3).z;
  // blood under the skin, dirt worked into the creases
  diffuseColor.rgb *= mix(vec3(1.0, 0.80, 0.74), vec3(1.05, 1.06, 1.06), smoothstep(0.25, 0.7, mot));
  diffuseColor.rgb *= 0.72 + 0.5 * gP.z;
}`)
    .replace('#include <roughnessmap_fragment>', `#include <roughnessmap_fragment>
roughnessFactor = 0.62 - 0.2 * (gP.z - 0.5);`)
    .replace('#include <normal_fragment_maps>', `#include <normal_fragment_maps>
{
  vec3 q0 = dFdx(-vViewPosition), q1 = dFdy(-vViewPosition);
  vec2 s0 = dFdx(vMapUv), s1 = dFdy(vMapUv);
  vec3 a = cross(q1, normal), b = cross(normal, q0);
  vec3 T = a * s0.x + b * s1.x, B = a * s0.y + b * s1.y;
  float d = max(dot(T, T), dot(B, B));
  vec2 t = (gP.xy * 2.0 - 1.0) * 0.75;
  if (d > 0.0) normal = normalize(normal + (T * t.x + B * t.y) * inversesqrt(d));
}`)
    .replace('#include <aomap_fragment>', `#include <aomap_fragment>
{
  float rim = 1.0 - saturate(dot(normal, normalize(vViewPosition)));
  rim *= rim * rim;
  reflectedLight.indirectDiffuse *= 1.0 + vec3(1.0, 0.46, 0.32) * (0.12 + rim * 0.5);
  reflectedLight.indirectSpecular *= 0.45;
}`)
}
