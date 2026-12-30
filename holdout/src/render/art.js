// Art made in Blender (see tools/blender): pictures (WebP) and meshes (packed
// binary), built into the page. The files are listed in src/art/index.js;
// loadArt() decodes them all at boot, before anything is drawn, so the rest
// of the game can ask for them on the spot.
import * as THREE from 'three'
import { IMAGES, BLOBS } from '../art/index.js'

const tex = new Map()
const px = new Map()

const bytesOf = (b64) => {
  const s = atob(b64)
  const a = new Uint8Array(s.length)
  for (let i = 0; i < s.length; i++) a[i] = s.charCodeAt(i)
  return a
}
const strip = (url) => url.slice(url.indexOf(',') + 1)

// o: { srgb, wrap: repeat, aniso, data: keep the pixels for the CPU }
// A phone has little graphics memory and small pixels: half the size will do
// for its pictures (the ones kept for the CPU stay whole).
const SMALL = (() => {
  try {
    return matchMedia('(pointer: coarse)').matches && Math.min(screen.width, screen.height) < 700
  } catch {
    return false
  }
})()
async function decode(name, { url, ...o }) {
  const blob = new Blob([bytesOf(strip(url))], { type: 'image/webp' })
  const how = { imageOrientation: 'flipY', premultiplyAlpha: 'none', colorSpaceConversion: 'none' }
  let bmp = await createImageBitmap(blob, how)
  if (SMALL && !o.data && bmp.width >= 1024) {
    const half = await createImageBitmap(blob, { ...how, resizeWidth: bmp.width >> 1, resizeHeight: bmp.height >> 1, resizeQuality: 'high' }).catch(() => null)
    if (half) (bmp.close(), (bmp = half))
  }
  if (o.data) {
    const c = document.createElement('canvas')
    c.width = bmp.width
    c.height = bmp.height
    const g = c.getContext('2d', { willReadFrequently: true })
    g.drawImage(bmp, 0, 0)
    px.set(name, g.getImageData(0, 0, bmp.width, bmp.height))
  }
  const t = new THREE.Texture(bmp)
  // an ImageBitmap cannot be flipped on upload: it was flipped above
  t.flipY = false
  t.colorSpace = o.srgb ? THREE.SRGBColorSpace : THREE.NoColorSpace
  t.wrapS = t.wrapT = o.wrap ? THREE.RepeatWrapping : THREE.ClampToEdgeWrapping
  t.minFilter = THREE.LinearMipmapLinearFilter
  t.anisotropy = o.aniso || 4
  t.needsUpdate = true
  tex.set(name, t)
}
let going = null
export function loadArt(onProgress) {
  if (going) return going
  const list = Object.entries(IMAGES)
  let n = 0
  going = Promise.all(list.map(([k, o]) => decode(k, o).then(() => onProgress?.(++n / list.length))))
  return going
}
export const artTex = (name) => {
  const t = tex.get(name)
  if (!t) throw new Error('art not loaded: ' + name)
  return t
}
export const hasArt = (name) => tex.has(name)
export const artPixels = (name) => px.get(name)
// Packed binaries arrive as Uint8Array.
export const artBlob = (name) => BLOBS[name]
