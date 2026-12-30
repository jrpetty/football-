// Shared PBR materials. Every material uses vertex colours as a tint, so one
// material (one draw call after merging) covers many differently coloured parts.
// Opaque surfaces also get a world-space weathering layer (see WEATHER_FRAG).
import * as THREE from 'three'
import { texSet } from './texgen.js'

// key: { tex, scale (metres per texture repeat), rough, metal, ... }
export const MAT_DEFS = {
  plain: { rough: 0.82 },
  gloss: { rough: 0.32 },
  carGlass: { rough: 0.16, metal: 0.1 },
  plastic: { rough: 0.5 },
  rubber: { rough: 0.95 },
  skin: { tex: 'skinTex', scale: 0.4, rough: 0.68, clean: true },
  cloth: { tex: 'cloth2', scale: 0.32, rough: 0.92, normalScale: 0.55 },
  clothDS: { tex: 'cloth2', scale: 0.32, rough: 0.92, normalScale: 0.55, side: THREE.DoubleSide },
  plaid: { tex: 'plaid', scale: 0.27, rough: 0.92, normalScale: 0.55, side: THREE.DoubleSide },
  camo: { tex: 'camoTex', scale: 0.5, rough: 0.92, normalScale: 0.55, side: THREE.DoubleSide },
  denim: { tex: 'denim', scale: 0.26, rough: 0.9, normalScale: 0.6 },
  leather: { tex: 'leather', scale: 0.3, rough: 0.62, normalScale: 0.7 },
  knit: { tex: 'knit', scale: 0.09, rough: 0.96, normalScale: 0.8 },
  hair: { tex: 'hairTex', scale: 0.14, rough: 0.74, normalScale: 0.45, clean: true, side: THREE.DoubleSide },
  canvas: { tex: 'fabric', scale: 1.2, rough: 0.95, side: THREE.DoubleSide },
  wood: { tex: 'wood', scale: 1.4, rough: 0.8, grain: true },
  planks: { tex: 'planks', scale: 2.4, rough: 0.7 },
  metal: { tex: 'metal', scale: 1, rough: 0.5, metal: 0.55 },
  paint: { tex: 'paint', scale: 1.6, rough: 0.55, metal: 0.12 },
  carPaint: { tex: 'paint', scale: 1.6, rough: 0.34, metal: 0.18, normalScale: 0.35 },
  headLens: { rough: 0.08, metal: 0.55 },
  steel: { rough: 0.32, metal: 0.85 },
  // guns and tools, seen close: finer grain than walls and cars
  gunmetal: { tex: 'metal', scale: 0.3, rough: 0.46, metal: 0.62, normalScale: 0.3 },
  polymer: { tex: 'leather', scale: 0.05, rough: 0.74, normalScale: 0.12 },
  stockwood: { tex: 'wood', scale: 0.5, rough: 0.5, normalScale: 0.4, grain: true },
  castiron: { tex: 'concrete', scale: 0.4, rough: 0.7, metal: 0.35, normalScale: 0.5 },
  chrome: { rough: 0.15, metal: 1, clean: true },
  rust: { tex: 'rust', scale: 1, rough: 0.92, metal: 0.25 },
  corrugated: { tex: 'corrugated', scale: 2, rough: 0.66, metal: 0.4, normalScale: 0.7, side: THREE.DoubleSide },
  roofmetal: { tex: 'roofmetal', scale: 3, rough: 0.6, metal: 0.38, normalScale: 0.75 },
  concrete: { tex: 'concrete', scale: 3, rough: 0.9 },
  pavers: { tex: 'pavers', scale: 2, rough: 0.88 },
  // the road textures carry their own wear; world-space weathering on a
  // big flat road reads as camouflage paint
  asphalt: { tex: 'asphalt', scale: 6, rough: 0.85, clean: true },
  road: { tex: 'asphaltWorn', scale: 7, rough: 0.9, clean: true },
  brick: { tex: 'brick', scale: 2.2, rough: 0.9 },
  siding: { tex: 'siding', scale: 1.6, rough: 0.72 },
  plaster: { tex: 'plaster', scale: 2.5, rough: 0.92 },
  tiles: { tex: 'tiles', scale: 2, rough: 0.4 },
  wallTiles: { tex: 'tiles', scale: 1.1, rough: 0.28 },
  paperStripe: { tex: 'paperStripe', scale: 1.5, rough: 0.86 },
  paperFloral: { tex: 'paperFloral', scale: 1.1, rough: 0.88 },
  checker: { tex: 'checker', scale: 2.4, rough: 0.35 },
  carpet: { tex: 'carpet', scale: 1.5, rough: 1 },
  linoleum: { tex: 'linoleum', scale: 2.5, rough: 0.55 },
  shingles: { tex: 'shingles', scale: 2.5, rough: 0.9 },
  bark: { tex: 'bark', scale: 1.4, rough: 0.95, grain: true },
  dirt: { tex: 'dirt', scale: 5, rough: 0.95 },
  grass: { tex: 'grass', scale: 4, rough: 0.96 },
  gravel: { tex: 'gravel', scale: 2.5, rough: 0.9 },
  rock: { tex: 'rock', scale: 1.7, rough: 0.92 },
  leaf: { tex: 'foliage', scale: 0.7, rough: 0.8, normalScale: 0.7 },
  // alpha-cut foliage cards (UVs 0..1 per card)
  leafCard: { tex: 'leafcard', scale: 1, rough: 0.75, normalScale: 0.6, alphaTest: 0.45, side: THREE.DoubleSide },
  leafCardAutumn: { tex: 'leafcard', scale: 1, rough: 0.75, normalScale: 0.6, alphaTest: 0.45, side: THREE.DoubleSide },
  needleCard: { tex: 'needlecard', scale: 1, rough: 0.8, normalScale: 0.6, alphaTest: 0.4, side: THREE.DoubleSide },
  weedCard: { tex: 'weeds', scale: 1, rough: 0.85, alphaTest: 0.42, side: THREE.DoubleSide },
  needle: { tex: 'needles', scale: 0.5, rough: 0.82, normalScale: 0.8 },
  mapGlass: { rough: 0.14, metal: 0.55, clean: true },
  curtain: { tex: 'curtain', scale: 6, rough: 1, metal: 0.5, clean: true },
  roofTar: { tex: 'gravel', scale: 3, rough: 0.95 },
  glass: { rough: 0.05, metal: 0.2, transparent: true, opacity: 0.38, clean: true },
  water: { tex: 'water', scale: 7, normalScale: 0.4, rough: 0.08, metal: 0.1, transparent: true, opacity: 0.8, clean: true },
  // Emissive light sources; bloom picks these up.
  glowWarm: { emissive: '#ffbe6a', ei: 3.2, rough: 0.5, clean: true },
  glowWhite: { emissive: '#fff6e0', ei: 4, rough: 0.5, clean: true },
  glowRed: { emissive: '#ff2a12', ei: 4, rough: 0.5, clean: true },
  glowGreen: { emissive: '#30ff60', ei: 3.5, rough: 0.5, clean: true },
  glowBlue: { emissive: '#4ab0ff', ei: 3, rough: 0.5, clean: true },
  glowAmber: { emissive: '#ffa020', ei: 3.5, rough: 0.5, clean: true },
  glowPurple: { emissive: '#c070ff', ei: 3.2, rough: 0.5, clean: true },
  fire: { emissive: '#ff8a2a', ei: 6, rough: 1, transparent: true, opacity: 0.9, noShadow: true, clean: true },
  // Lit only at night (scenes drive the intensity with setNightGlow).
  nightGlow: { emissive: '#ffb45a', ei: 3.5, rough: 0.5, night: true, clean: true },
  window: { emissive: '#ffa850', ei: 1.6, rough: 0.15, metal: 0.1, night: true, clean: true },
  embers: { emissive: '#ff5a14', ei: 3, rough: 0.9, clean: true },
}

const cache = new Map()
export function mat(key) {
  if (cache.has(key)) return cache.get(key)
  const d = MAT_DEFS[key] || MAT_DEFS.plain
  const p = {
    color: '#ffffff',
    vertexColors: true,
    roughness: d.rough ?? 0.8,
    metalness: d.metal ?? 0,
    flatShading: !!d.flat,
  }
  if (d.tex) {
    const t = texSet(d.tex)
    p.map = t.map
    if (t.normalMap) p.normalMap = t.normalMap
    p.normalScale = new THREE.Vector2(d.normalScale ?? 1, d.normalScale ?? 1)
    if (t.roughnessMap && d.rough != null) p.roughnessMap = t.roughnessMap
  }
  if (d.emissive) {
    p.emissive = new THREE.Color(d.emissive)
    p.emissiveIntensity = d.ei ?? 2
  }
  if (d.transparent) {
    p.transparent = true
    p.opacity = d.opacity ?? 1
    p.depthWrite = false
  }
  if (d.side) p.side = d.side
  if (d.alphaTest) p.alphaTest = d.alphaTest
  const m = new THREE.MeshStandardMaterial(p)
  m.userData.key = key
  m.userData.packed = !!(d.tex && texSet(d.tex).packed)
  m.userData.noShadow = !!d.noShadow
  if (!d.clean) withWeather(m, key)
  if (key === 'skin') skinShader(m)
  if (d.night) {
    m.userData.night = d.ei
    m.emissiveIntensity = 0
  }
  cache.set(key, m)
  return m
}
export const texScale = (key) => MAT_DEFS[key]?.scale ?? 1
export const FOLIAGE_KEYS = new Set(['leaf', 'needle', 'leafCard', 'leafCardAutumn', 'needleCard', 'weedCard'])
export const texGrain = (key) => !!MAT_DEFS[key]?.grain
// 0 = day (lamps off, windows dark), 1 = full night.
export function setNightGlow(k) {
  for (const m of cache.values()) if (m.userData.night != null) m.emissiveIntensity = m.userData.night * k
}
export function allMaterials() {
  return [...cache.values()]
}

// ---------------------------------------------------------------- weathering
// Nothing out here is factory clean. Every opaque prop gets, in world space:
// broad tonal and hue drift so flat colours never read as plastic, grime that
// creeps up from the ground on walls and legs, dust settling on upward faces
// and faint rain streaks running down vertical surfaces. Driven by one tiling
// noise texture sampled triplanar, so it costs no UVs and no extra geometry.
// uSnowHole: a world-space xz rectangle (x0, z0, x1, z1) kept free of snow
// below 3.4 m, so building interiors on runs stay dry.
// uAutumn: 0 green, 1 full autumn colour, up to 2 for winter brown.
export const WEATHER = { tNoise: { value: null }, uWeather: { value: 1 }, uSnow: { value: 0 }, uSnowHole: { value: new THREE.Vector4(0, 0, 0, 0) }, uAutumn: { value: 0 } }
// First person on a run: inside these boxes (x0, z0, x1, z1, up to a
// height) the sky's light comes in through the windows, not down through
// the roof, so the ambient and reflected sky light are dimmed. Off (K = 0)
// for the top-down view, which has no ceilings.
export const INDOOR = {
  uIndoorK: { value: 0 },
  uIndoorN: { value: 0 },
  uIndoorR: { value: Array.from({ length: 8 }, () => new THREE.Vector4()) },
  uIndoorTop: { value: new Array(8).fill(0) },
  // first person sees the ground and walls edge-on, where a rough surface
  // would mirror the bright horizon of the sky's light: rough things keep
  // only a little of that reflection (glossy cars and glass keep theirs)
  uFpSpec: { value: 0 },
}
const INDOOR_FRAG = /* glsl */ `
if (uFpSpec > 0.0) reflectedLight.indirectSpecular *= 1.0 - uFpSpec * 0.8 * smoothstep(0.3, 0.72, max(roughness, roughnessFactor));
if (uIndoorK > 0.0) {
  float ins = 0.0;
  for (int k = 0; k < 8; k++) {
    if (k >= uIndoorN) break;
    vec4 R = uIndoorR[k];
    if (vWW.x > R.x && vWW.x < R.z && vWW.z > R.y && vWW.z < R.w && vWW.y < uIndoorTop[k]) ins = 1.0;
  }
  float kk = ins * uIndoorK;
  // what light there is has bounced off floors and walls: dimmer, warmer
  reflectedLight.indirectDiffuse *= mix(vec3(1.0), vec3(0.34, 0.3, 0.26), kk);
  reflectedLight.indirectSpecular *= 1.0 - 0.8 * kk;
}
`
const WEATHER_VERT = /* glsl */ `
{
  vec4 wwp = vec4(transformed, 1.0);
  #ifdef USE_BATCHING
  wwp = batchingMatrix * wwp;
  #endif
  #ifdef USE_INSTANCING
  wwp = instanceMatrix * wwp;
  #endif
  vWW = (modelMatrix * wwp).xyz;
  vWN = normalize((vec4(transformedNormal, 0.0) * viewMatrix).xyz);
}
`
const WEATHER_FRAG = /* glsl */ `
if (uWeather > 0.0 || uSnow > 0.0) {
  vec3 bw = pow(abs(vWN), vec3(4.0));
  bw /= (bw.x + bw.y + bw.z + 1e-4);
  vec3 p = vWW * 0.22;
  vec3 nA = texture2D(tWNoise, p.zy).rgb * bw.x + texture2D(tWNoise, p.xz).rgb * bw.y + texture2D(tWNoise, p.xy).rgb * bw.z;
  vec3 q = vWW * 1.3 + 0.31;
  float nB = texture2D(tWNoise, q.zy).g * bw.x + texture2D(tWNoise, q.xz).g * bw.y + texture2D(tWNoise, q.xy).g * bw.z;
  float up = smoothstep(0.55, 0.92, vWN.y);
  if (uWeather > 0.0) {
  // broad tone and a slight warm/cool drift
  float tone = 1.0 + ((nA.r - 0.5) * 0.2 + (nB - 0.5) * 0.06) * uWeather;
  diffuseColor.rgb *= tone * mix(vec3(1.0), vec3(1.05, 1.0, 0.92), clamp((nA.b - 0.5) * 1.8, -1.0, 1.0) * uWeather);
  // grime from the ground up (not on floors and roads themselves)
  float gh = 0.35 + nA.g * 0.55;
  float g = (1.0 - smoothstep(0.0, gh, vWW.y)) * (1.0 - up) * uWeather;
  diffuseColor.rgb = mix(diffuseColor.rgb, diffuseColor.rgb * vec3(0.6, 0.53, 0.45), g * 0.6);
  // dust on top faces
  diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.44, 0.4, 0.33), up * smoothstep(0.45, 0.85, nA.g) * 0.08 * uWeather);
  // rain streaks down walls
  float side = 1.0 - abs(vWN.y);
  float st = texture2D(tWNoise, vec2((vWW.x + vWW.z) * 1.9, vWW.y * 0.07)).g;
  diffuseColor.rgb *= 1.0 - side * smoothstep(0.56, 0.86, st) * 0.16 * uWeather;
  }
  // winter: snow settles on whatever faces up, patchy where the noise is
  // low, and a little frost greys the sides
  float inside = step(uSnowHole.x, vWW.x) * step(vWW.x, uSnowHole.z) * step(uSnowHole.y, vWW.z) * step(vWW.z, uSnowHole.w) * step(vWW.y, 3.4);
  if (uSnow > 0.0 && inside < 0.5) {
    float sUp = smoothstep(0.3, 0.8, vWN.y);
    float cover = smoothstep(0.78 - uSnow * 0.36, 1.0 - uSnow * 0.3, nA.g * 0.55 + nB * 0.25 + sUp * 0.42);
    diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.56, 0.59, 0.64), sUp * cover * min(1.0, uSnow * 1.2));
    diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.46, 0.5, 0.55), (1.0 - sUp) * 0.08 * uSnow);
  }
}
`
// Foliage gets a lighter weathering: leaves and needles have no grime line or
// rain streaks, so one read of the noise gives the broad tone and drift, and
// snow adds one more.
const WEATHER_FRAG_LITE = /* glsl */ `
if (uWeather > 0.0 || uSnow > 0.0) {
  vec3 fn = texture2D(tWNoise, vWW.xz * 0.22).rgb;
  diffuseColor.rgb *= (1.0 + (fn.r - 0.5) * 0.2 * uWeather) * mix(vec3(1.0), vec3(1.05, 1.0, 0.92), clamp((fn.b - 0.5) * 1.8, -1.0, 1.0) * uWeather);
  if (uSnow > 0.0) {
    float inside = step(uSnowHole.x, vWW.x) * step(vWW.x, uSnowHole.z) * step(uSnowHole.y, vWW.z) * step(vWW.z, uSnowHole.w) * step(vWW.y, 3.4);
    if (inside < 0.5) {
      float sUp = smoothstep(0.3, 0.8, vWN.y);
      float nB = texture2D(tWNoise, vWW.xz * 1.3 + 0.31).g;
      float cover = smoothstep(0.78 - uSnow * 0.36, 1.0 - uSnow * 0.3, fn.g * 0.55 + nB * 0.25 + sUp * 0.42);
      diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.56, 0.59, 0.64), sUp * cover * min(1.0, uSnow * 1.2));
      diffuseColor.rgb = mix(diffuseColor.rgb, vec3(0.46, 0.5, 0.55), (1.0 - sUp) * 0.08 * uSnow);
    }
  }
}
`
// Patch a shader object (from onBeforeCompile) with the weathering layer.
// late: for alpha-tested materials (leaf and needle cards) the weathering runs
// after the alpha test, so the half of a card that is cut away is thrown out
// before its seven noise reads, not after.
// While a horde is at the wall the crowns of the trees around it thin out, so
// what comes between them can be seen from above. uThin: how much, 0 to 1;
// uThinBox: where (x0, z0, x1, z1).
export const THIN = { uThin: { value: 0 }, uThinBox: { value: new THREE.Vector4() } }
export const THIN_FRAG = /* glsl */ `
if (uThin > 0.0 && vWW.y > 0.6 && vWW.x > uThinBox.x && vWW.z > uThinBox.y && vWW.x < uThinBox.z && vWW.z < uThinBox.w) {
  float thinN = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715))));
  if (thinN < uThin * smoothstep(0.6, 1.5, vWW.y) * 0.9) discard;
}
`
export function weatherShader(sh, late = false, lite = false) {
  if (!WEATHER.tNoise.value) WEATHER.tNoise.value = texSet('noise').map
  sh.uniforms.tWNoise = WEATHER.tNoise
  sh.uniforms.uWeather = WEATHER.uWeather
  sh.uniforms.uSnow = WEATHER.uSnow
  sh.uniforms.uSnowHole = WEATHER.uSnowHole
  Object.assign(sh.uniforms, INDOOR)
  if (lite) Object.assign(sh.uniforms, THIN)
  sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vWW;\nvarying vec3 vWN;').replace('#include <project_vertex>', WEATHER_VERT + '#include <project_vertex>')
  sh.fragmentShader = sh.fragmentShader
    .replace('#include <common>', '#include <common>\nvarying vec3 vWW;\nvarying vec3 vWN;\nuniform sampler2D tWNoise;\nuniform float uWeather;\nuniform float uSnow;\nuniform vec4 uSnowHole;\nuniform float uIndoorK;\nuniform float uFpSpec;\nuniform int uIndoorN;\nuniform vec4 uIndoorR[8];\nuniform float uIndoorTop[8];')
    .replace(late ? '#include <alphatest_fragment>' : '#include <color_fragment>', (late ? '#include <alphatest_fragment>\n' : '#include <color_fragment>\n') + (lite ? WEATHER_FRAG_LITE : WEATHER_FRAG))
    .replace('#include <clipping_planes_fragment>', (lite ? THIN_FRAG : '') + '#include <clipping_planes_fragment>')
    .replace('#include <aomap_fragment>', '#include <aomap_fragment>\n' + INDOOR_FRAG + (lite ? LEAF_LIGHT : ''))
  // leaves carry their crown's normal: both faces of a card are lit by it
  if (lite) sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nuniform float uThin;\nuniform vec4 uThinBox;').replace('#include <normal_fragment_begin>', THREE.ShaderChunk.normal_fragment_begin.replace(/float faceDirection = [^;]+;/, 'float faceDirection = 1.0;'))
}
// Light through leaves: hardly any sheen (it is all sky, and turns trees
// blue), a yellow-green glow on the side away from the sun.
const LEAF_LIGHT = /* glsl */ `
reflectedLight.indirectSpecular *= 0.12;
reflectedLight.directSpecular *= 0.4;
reflectedLight.indirectDiffuse *= vec3(1.1, 1.06, 0.74);
#if NUM_DIR_LIGHTS > 0
{
  float thru = max(0.0, -dot(normal, directionalLights[0].direction)) * 0.35 + 0.1;
  reflectedLight.directDiffuse += directionalLights[0].color * diffuseColor.rgb * vec3(0.9, 1.0, 0.35) * thru * 0.3183;
}
#endif
// foliage is never as pure a green as its texture under a bright sun
float leafD = dot(reflectedLight.directDiffuse, vec3(0.3, 0.6, 0.1));
float leafI = dot(reflectedLight.indirectDiffuse, vec3(0.3, 0.6, 0.1));
reflectedLight.directDiffuse = mix(vec3(leafD), reflectedLight.directDiffuse, 0.66) * vec3(0.95, 0.88, 0.8);
reflectedLight.indirectDiffuse = mix(vec3(leafI), reflectedLight.indirectDiffuse, 0.66) * vec3(0.95, 0.9, 0.84);
`
// Skin: light scatters under it, so its edges glow a little warm where they
// turn away from the eye, in step with the light around (a soft sheen at
// noon, nothing at all in the dark). Plain plastic otherwise.
function skinShader(m) {
  m.onBeforeCompile = (sh) => {
    sh.fragmentShader = sh.fragmentShader.replace(
      '#include <aomap_fragment>',
      `#include <aomap_fragment>
{
  float skinRim = 1.0 - saturate(dot(normal, normalize(vViewPosition)));
  skinRim = skinRim * skinRim * skinRim;
  vec3 skinWarm = vec3(1.0, 0.58, 0.42);
  reflectedLight.indirectDiffuse += reflectedLight.indirectDiffuse * skinWarm * (0.18 + skinRim * 0.7);
  reflectedLight.directDiffuse += reflectedLight.directDiffuse * skinWarm * skinRim * 0.35;
  // a sky's worth of sheen makes skin look like wet clay
  reflectedLight.indirectSpecular *= 0.4;
}`
    )
  }
  m.customProgramCacheKey = () => 'skin-v2'
}
// A normal picture with height in its blue: z comes from x and y.
export function unpackNormal(sh) {
  sh.fragmentShader = sh.fragmentShader.replace('#include <normal_fragment_maps>', THREE.ShaderChunk.normal_fragment_maps.replace('mapN.xy *= normalScale;', 'mapN.z = sqrt(max(0.05, 1.0 - dot(mapN.xy, mapN.xy)));\n\tmapN.xy *= normalScale;'))
}
// Give a material the weathering layer; extra patches run after it.
export function withWeather(m, key, extra = null, cacheKey = '') {
  m.onBeforeCompile = (sh, r) => {
    weatherShader(sh, m.alphaTest > 0, FOLIAGE_KEYS.has(key))
    if (m.userData.packed) unpackNormal(sh)
    extra?.(sh, r)
  }
  // the patch is the same for every material of a kind: share one program
  // per kind (three's own key still splits by maps, flags and alpha test).
  // A material with an extra patch keeps a key of its own.
  const lite = FOLIAGE_KEYS.has(key)
  m.customProgramCacheKey = extra ? () => 'wx5-' + key + cacheKey : () => 'wx5-' + (lite ? 'f' : 'n') + (m.alphaTest > 0 ? 'a' : '') + (m.userData.packed ? 'p' : '')
  m.userData.weather = true
  return m
}
// Clone a shared material keeping its weathering (Material.clone drops shader patches).
export function cloneMat(m, extra = null, cacheKey = '') {
  const c = m.clone()
  if (m.userData.weather) withWeather(c, m.userData.key, extra, cacheKey)
  else if (extra) {
    c.onBeforeCompile = extra
    c.customProgramCacheKey = () => 'x-' + m.userData.key + cacheKey
  }
  return c
}
