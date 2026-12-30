// Procedural textures as three.js textures. The generators live in texraw.js
// (plain arrays, no three.js); at startup they run on worker threads, several
// at once, so the loading bar moves and the page stays responsive. Anything
// asked for later (or with no workers) is generated here on the spot.
import * as THREE from 'three'
import { GEN, SIZES } from './texraw.js'
import { loadArt, artTex } from './art.js'

// Sets made in Blender instead (see src/art/land.js). packed: the normal
// picture keeps height in its blue channel.
const BAKED = {
  dirt: ['landDirt', true],
  mud: ['landMud', true],
  grass: ['landTurf', true],
  gravel: ['landGravel', true],
  forest: ['landForest', true],
  bark: ['landBark', true],
  rock: ['landRock', true],
  leafcard: ['landLeaf'],
  needlecard: ['landNeedle'],
}

function toTextures(raw) {
  const { n } = raw
  const mk = (data, srgb) => {
    const tx = new THREE.DataTexture(data, n, n, THREE.RGBAFormat)
    tx.wrapS = tx.wrapT = THREE.RepeatWrapping
    tx.magFilter = THREE.LinearFilter
    tx.minFilter = THREE.LinearMipmapLinearFilter
    tx.generateMipmaps = true
    tx.anisotropy = 8
    tx.colorSpace = srgb ? THREE.SRGBColorSpace : THREE.NoColorSpace
    tx.needsUpdate = true
    return tx
  }
  return { map: mk(raw.albedo, raw.srgb), normalMap: mk(raw.normal, false), roughnessMap: raw.rmap ? mk(raw.rmap, false) : null }
}
const cache = new Map()
// Get (and lazily generate) a texture set by name.
export function texSet(name) {
  const B = BAKED[name]
  if (B) return { map: artTex(B[0]), normalMap: artTex(B[0] + 'N'), roughnessMap: null, packed: !!B[1] }
  if (name === 'weeds') return { map: artTex('landGrass'), normalMap: null, roughnessMap: null }
  if (!cache.has(name)) cache.set(name, toTextures(GEN[name](SIZES[name] || 512)))
  return cache.get(name)
}
export const TEX_NAMES = Object.keys(GEN)

// Generate everything up front: on worker threads when the page can start
// them (the worker's code is built into the page, see build.mjs), otherwise
// here, yielding between textures so the loading bar can move.
export async function pregenerate(onProgress) {
  // the Blender art decodes off the main thread while the rest is made
  const art = loadArt()
  const names = TEX_NAMES.filter((n) => !cache.has(n))
  let done = 0
  const step = (name) => onProgress?.(++done / names.length, name)
  const src = typeof __TEXWORKER__ === 'string' ? __TEXWORKER__ : null
  let url = null
  const workers = []
  try {
    if (src && typeof Worker !== 'undefined') {
      url = URL.createObjectURL(new Blob([src], { type: 'text/javascript' }))
      const k = Math.max(1, Math.min(4, (navigator.hardwareConcurrency || 2) - 1))
      for (let i = 0; i < k; i++) workers.push(new Worker(url))
    }
  } catch {
    workers.length = 0
  }
  if (workers.length) {
    // biggest first, so the slow ones do not hold up the end
    const queue = [...names].sort((a, b) => (SIZES[b] || 512) - (SIZES[a] || 512))
    try {
      await Promise.all(
        workers.map(
          (w) =>
            new Promise((resolve, reject) => {
              const next = () => {
                const name = queue.shift()
                if (!name) return resolve()
                w.onmessage = (e) => {
                  cache.set(e.data.name, toTextures(e.data.raw))
                  step(e.data.name)
                  next()
                }
                w.onerror = (e) => reject(e)
                w.postMessage({ name })
              }
              next()
            }),
        ),
      )
    } catch {
      // a worker failed: whatever is left is made here
    }
    for (const w of workers) w.terminate()
    if (url) URL.revokeObjectURL(url)
  }
  for (const name of names) {
    if (cache.has(name)) continue
    texSet(name)
    step(name)
    await new Promise((r) => setTimeout(r, 0))
  }
  await art
}

// ---------------------------------------------------------------- canvas helpers
// Text signs, decals and labels drawn on canvas.
export function signTexture(text, { w = 512, h = 128, bg = '#20231e', fg = '#e8e0c8', font = '700 72px "Saira Condensed", "Arial Narrow", sans-serif', border = null, worn = true } = {}) {
  const c = document.createElement('canvas')
  c.width = w
  c.height = h
  const g = c.getContext('2d')
  g.fillStyle = bg
  g.fillRect(0, 0, w, h)
  if (border) {
    g.strokeStyle = border
    g.lineWidth = h * 0.06
    g.strokeRect(h * 0.05, h * 0.05, w - h * 0.1, h - h * 0.1)
  }
  g.fillStyle = fg
  g.font = font
  g.textAlign = 'center'
  g.textBaseline = 'middle'
  g.fillText(text, w / 2, h / 2 + 4, w * 0.9)
  if (worn) {
    // weathering: scratches and grime
    for (let i = 0; i < 260; i++) {
      g.fillStyle = `rgba(0,0,0,${Math.random() * 0.18})`
      g.fillRect(Math.random() * w, Math.random() * h, Math.random() * 12 + 1, Math.random() * 3 + 1)
    }
    const gr = g.createLinearGradient(0, 0, 0, h)
    gr.addColorStop(0, 'rgba(0,0,0,0)')
    gr.addColorStop(1, 'rgba(40,25,10,0.35)')
    g.fillStyle = gr
    g.fillRect(0, 0, w, h)
  }
  const t = new THREE.CanvasTexture(c)
  t.colorSpace = THREE.SRGBColorSpace
  t.anisotropy = 8
  return t
}
