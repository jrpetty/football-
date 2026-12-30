// What the sound engine keeps on this PC: how it was tuned, the sounds you taught it (as numbers, not audio), and
// the short clips you chose to save for the sound trainer. Clips are the only audio ever kept: each one is saved
// by you pressing Save, four seconds at telephone quality, and you can delete any of them.

import { BAND_WORDS, bandOfMetres, DEFAULT_TUNING, isTemplate, isTuning, type SoundTemplate, type SoundTuning } from './detector.ts'

export const CLIP_RATE = 8000
export const CLIP_MS = 4000
export const MAX_CLIPS = 24
export const MAX_TEMPLATES = 8
export const CLIP_LABELS = ['Rifle shot', 'Pistol shot', 'Shotgun', 'Explosion', 'Last balloon', 'Infected', 'Footsteps', 'Door', 'Other'] as const

export interface SoundClip {
  readonly id: string
  readonly label: string
  readonly at: number
  /** Telephone-quality sound (8 kHz, one byte a sample), base64. */
  readonly u: string
  /** How far away you said it was (metres), for the distance quiz. */
  readonly m?: number
}

export interface SoundBook {
  readonly version: 1
  readonly tuning: SoundTuning
  readonly templates: readonly SoundTemplate[]
  readonly clips: readonly SoundClip[]
}

export const EMPTY_SOUNDS: SoundBook = { version: 1, tuning: DEFAULT_TUNING, templates: [], clips: [] }
const MAX_CLIP_B64 = 4 * Math.ceil(((CLIP_RATE * CLIP_MS) / 1000 + 16) / 3)

export function isSoundBook(v: unknown): v is SoundBook {
  if (!v || typeof v !== 'object') return false
  const b = v as Record<string, unknown>
  return (
    b.version === 1 && isTuning(b.tuning) &&
    Array.isArray(b.templates) && b.templates.length <= MAX_TEMPLATES && b.templates.every(isTemplate) &&
    Array.isArray(b.clips) && b.clips.length <= MAX_CLIPS &&
    b.clips.every((c: unknown) => {
      if (!c || typeof c !== 'object') return false
      const e = c as Record<string, unknown>
      return typeof e.id === 'string' && /^[a-z0-9-]{3,40}$/.test(e.id) && typeof e.label === 'string' && e.label.length >= 1 && e.label.length <= 30 && typeof e.at === 'number' && Number.isFinite(e.at) && typeof e.u === 'string' && e.u.length >= 400 && e.u.length <= MAX_CLIP_B64 && /^[A-Za-z0-9+/]+=*$/.test(e.u) && (e.m === undefined || (typeof e.m === 'number' && Number.isInteger(e.m) && e.m >= 5 && e.m <= 3000))
    })
  )
}

/** Samples at any rate → 8 kHz (averaging, so nothing above telephone quality folds back in). */
export function toClipRate(samples: Float32Array, rate: number): Float32Array {
  const k = rate / CLIP_RATE
  const n = Math.floor(samples.length / k)
  const out = new Float32Array(n)
  for (let i = 0; i < n; i++) {
    const a = Math.floor(i * k)
    const b = Math.max(a + 1, Math.floor((i + 1) * k))
    let s = 0
    for (let j = a; j < b; j++) s += samples[j]!
    out[i] = s / (b - a)
  }
  return out
}

/** One byte a sample (µ-law), base64. */
export function clipText(samples: Float32Array): string {
  let s = ''
  for (let i = 0; i < samples.length; i++) {
    const x = Math.max(-1, Math.min(1, samples[i]!))
    const m = Math.sign(x) * (Math.log(1 + 255 * Math.abs(x)) / Math.log(256))
    s += String.fromCharCode(Math.round((m + 1) * 127.5))
  }
  return btoa(s)
}

export function clipSamples(u: string): Float32Array | null {
  try {
    const s = atob(u)
    const out = new Float32Array(s.length)
    for (let i = 0; i < s.length; i++) {
      const m = s.charCodeAt(i) / 127.5 - 1
      out[i] = Math.sign(m) * ((256 ** Math.abs(m) - 1) / 255)
    }
    return out
  } catch {
    return null
  }
}

let seq = 0
export function addClip(book: SoundBook, samples: Float32Array, rate: number, label: string, at: number, metres?: number): SoundBook | null {
  if (book.clips.length >= MAX_CLIPS) return null
  const small = toClipRate(samples.subarray(Math.max(0, samples.length - Math.round((rate * CLIP_MS) / 1000))), rate)
  if (small.length < CLIP_RATE / 4) return null
  // Bring a quiet clip up so it can be heard in the trainer.
  let peak = 0
  for (let i = 0; i < small.length; i++) peak = Math.max(peak, Math.abs(small[i]!))
  if (peak > 0.001 && peak < 0.5) for (let i = 0; i < small.length; i++) small[i]! *= 0.5 / peak
  const clip: SoundClip = { id: `c${at.toString(36)}-${(seq++ % 1296).toString(36)}`, label: label.replace(/[\u0000-\u001f<>]/g, ' ').trim().slice(0, 30) || 'Other', at, u: clipText(small), ...(metres !== undefined && Number.isFinite(metres) && metres >= 5 && metres <= 3000 ? { m: Math.round(metres) } : {}) }
  return { ...book, clips: [...book.clips, clip] }
}

export const removeClip = (book: SoundBook, id: string): SoundBook => ({ ...book, clips: book.clips.filter((c) => c.id !== id) })

/** A trainer question: a clip, and up to four labels to choose from (the right one among them). */
export function clipQuestion(book: SoundBook, rand: () => number, not?: string): { readonly clip: SoundClip; readonly choices: readonly string[] } | null {
  const labels = [...new Set(book.clips.map((c) => c.label))]
  if (book.clips.length < 2 || labels.length < 2) return null
  const pool = book.clips.filter((c) => c.id !== not)
  const clip = pool[Math.floor(rand() * pool.length)] ?? book.clips[0]!
  const others = labels.filter((l) => l !== clip.label).sort(() => rand() - 0.5).slice(0, 3)
  return { clip, choices: [clip.label, ...others].sort(() => rand() - 0.5) }
}

/** A distance question: a clip you gave a distance for, and the three bands to choose from. Null with fewer than two such clips. */
export function distanceQuestion(book: SoundBook, rand: () => number, not?: string): { readonly clip: SoundClip; readonly choices: readonly string[]; readonly answer: string } | null {
  const have = book.clips.filter((c) => c.m !== undefined)
  if (have.length < 2) return null
  const pool = have.filter((c) => c.id !== not)
  const clip = pool[Math.floor(rand() * pool.length)] ?? have[0]!
  return { clip, choices: [BAND_WORDS.near, BAND_WORDS.mid, BAND_WORDS.far], answer: BAND_WORDS[bandOfMetres(clip.m!)] }
}
