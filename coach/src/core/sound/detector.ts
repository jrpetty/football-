// Listening to the game's sound, on this PC, in memory. It hears what a player hears and says the same things a
// player could: a shot or an explosion, about how near (near, mid or far: from how loud and how dull it is), how
// many, and a sound you have taught it (the last-balloon call). It never works out a direction or a position, it
// does not listen to words, and nothing here is recorded: samples come in, a few numbers come out.

export const FFT = 1024
export const HOP = 512
export const MELS = 24
/** Taught sounds are compared in steps this long (ms), over at most this many steps (4 s). */
export const STEP_MS = 50
export const MAX_STEPS = 80

export type Nearness = 'near' | 'mid' | 'far'

export interface SoundEvent {
  readonly kind: 'shot' | 'explosion' | 'fight' | 'heard'
  readonly at: number
  /** Peak level, dB below full scale (0 is as loud as it gets). */
  readonly level: number
  readonly near: Nearness
  /** How sure (0..1). */
  readonly conf: number
  /** It matches the sound of your own gun (taught), so it is not counted as someone else's. */
  readonly yours?: true
  /** For a taught sound: its id and name. For a fight: how many shots. */
  readonly id?: string
  readonly name?: string
  readonly shots?: number
  /** The shape of the sound (24 numbers), for "that was not a shot" and "that is my gun". */
  readonly shape: readonly number[]
  /** How dull it was (0, 3 or 8: far sounds lose their top end), for a shot or an explosion. */
  readonly dull?: number
}

export interface SoundTemplate {
  readonly id: string
  readonly name: string
  /** What hearing it means: the last balloon (sets the raid clock), or just a note. */
  readonly does: 'balloon' | 'note'
  /** Steps × MELS loudness numbers (0..255), base64. */
  readonly frames: string
  readonly steps: number
}

export interface SoundTuning {
  /** How loud your own shot is (dB below full scale): the yardstick for "near". Null until taught. */
  readonly ref: number | null
  /** The shape of your own shot (24 numbers 0..1), when taught. */
  readonly own: readonly number[] | null
  /** Extra strictness (dB): goes up each time you say "that was not a shot". */
  readonly strict: number
  /** Shapes you said were not shots (footsteps, doors): ignored from then on. */
  readonly rejects: readonly (readonly number[])[]
  /** Nudges from "that was close" / "that was far" (dB). */
  readonly nudge: number
  /** Shots you gave a distance for ("that one was about 300 m"): they set where near, mid and far begin. */
  readonly refs?: readonly ShotRef[]
}

/** One reference shot: how far you said it was, how loud it was (dB below full scale) and how dull (0, 3 or 8). */
export interface ShotRef {
  readonly m: number
  readonly level: number
  readonly dull: number
}

export const MAX_REFS = 24
/** With reference shots, near is under NEAR_UNDER_M metres and far is over FAR_OVER_M. */
export const NEAR_UNDER_M = 100
export const FAR_OVER_M = 300

export const DEFAULT_TUNING: SoundTuning = { ref: null, own: null, strict: 0, rejects: [], nudge: 0 }
export const MAX_REJECTS = 16

// --- Maths ---------------------------------------------------------------------------------------

const hann = new Float32Array(FFT)
for (let i = 0; i < FFT; i++) hann[i] = 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / (FFT - 1))
const rev = new Uint16Array(FFT)
{
  const bits = Math.log2(FFT)
  for (let i = 0; i < FFT; i++) {
    let r = 0
    for (let b = 0; b < bits; b++) r |= ((i >> b) & 1) << (bits - 1 - b)
    rev[i] = r
  }
}
const cosT = new Float32Array(FFT / 2)
const sinT = new Float32Array(FFT / 2)
for (let i = 0; i < FFT / 2; i++) {
  cosT[i] = Math.cos((2 * Math.PI * i) / FFT)
  sinT[i] = Math.sin((2 * Math.PI * i) / FFT)
}

/** Power spectrum (FFT/2 bins) of one windowed frame. */
export function powerSpectrum(frame: Float32Array, out: Float32Array, re: Float32Array, im: Float32Array): void {
  for (let i = 0; i < FFT; i++) {
    re[rev[i]!] = frame[i]! * hann[i]!
    im[i] = 0
  }
  for (let size = 2; size <= FFT; size <<= 1) {
    const half = size >> 1
    const step = FFT / size
    for (let i = 0; i < FFT; i += size)
      for (let j = 0, k = 0; j < half; j++, k += step) {
        const tr = re[i + j + half]! * cosT[k]! + im[i + j + half]! * sinT[k]!
        const ti = im[i + j + half]! * cosT[k]! - re[i + j + half]! * sinT[k]!
        re[i + j + half] = re[i + j]! - tr
        im[i + j + half] = im[i + j]! - ti
        re[i + j] += tr
        im[i + j] += ti
      }
  }
  for (let i = 0; i < FFT / 2; i++) out[i] = (re[i]! * re[i]! + im[i]! * im[i]!) / (FFT * FFT)
}

const mel = (hz: number) => 2595 * Math.log10(1 + hz / 700)
const melInv = (m: number) => 700 * (10 ** (m / 2595) - 1)

/** Which spectrum bins each of the 24 bands covers, for a sample rate (60 Hz to 8 kHz, or as high as the rate allows). */
export function melEdges(rate: number): Uint16Array {
  const top = Math.min(8000, rate / 2 - 1)
  const edges = new Uint16Array(MELS + 1)
  for (let i = 0; i <= MELS; i++) {
    const hz = melInv(mel(60) + ((mel(top) - mel(60)) * i) / MELS)
    edges[i] = Math.min(FFT / 2 - 1, Math.max(i ? edges[i - 1]! + 1 : 1, Math.round((hz / rate) * FFT)))
  }
  return edges
}

const db = (p: number) => 10 * Math.log10(p + 1e-12)

function cosine(a: readonly number[] | Float32Array, b: readonly number[] | Float32Array): number {
  let d = 0
  let na = 0
  let nb = 0
  for (let i = 0; i < a.length; i++) {
    d += a[i]! * b[i]!
    na += a[i]! * a[i]!
    nb += b[i]! * b[i]!
  }
  return na && nb ? d / Math.sqrt(na * nb) : 0
}

// --- Taught sounds -------------------------------------------------------------------------------

export function framesText(steps: readonly Float32Array[]): string {
  let s = ''
  for (const f of steps) for (let i = 0; i < MELS; i++) s += String.fromCharCode(Math.max(0, Math.min(255, Math.round((f[i]! + 100) * 2.55))))
  return btoa(s)
}

export function framesOf(t: { frames: string; steps: number }): Float32Array[] | null {
  try {
    const s = atob(t.frames)
    if (s.length !== t.steps * MELS || t.steps < 4 || t.steps > MAX_STEPS) return null
    const out: Float32Array[] = []
    for (let k = 0; k < t.steps; k++) {
      const f = new Float32Array(MELS)
      for (let i = 0; i < MELS; i++) f[i] = s.charCodeAt(k * MELS + i) / 2.55 - 100
      out.push(f)
    }
    return out
  } catch {
    return null
  }
}

/** Steps with each band's own average taken off (so a quieter or louder playing still matches), flattened. */
function shapeOf(steps: readonly Float32Array[]): Float32Array {
  const n = steps.length
  const out = new Float32Array(n * MELS)
  for (let b = 0; b < MELS; b++) {
    let m = 0
    for (let k = 0; k < n; k++) m += steps[k]![b]!
    m /= n
    for (let k = 0; k < n; k++) out[k * MELS + b] = steps[k]![b]! - m
  }
  return out
}

/** How alike a stretch of sound is to a taught one (−1..1). */
export function likeSound(a: readonly Float32Array[], b: readonly Float32Array[]): number {
  if (a.length !== b.length || !a.length) return 0
  return cosine(shapeOf(a), shapeOf(b))
}

/** Cut a taught sound down to its loud part (so silence around it is not part of what is matched). */
export function trimSteps(steps: readonly Float32Array[]): Float32Array[] {
  if (!steps.length) return []
  const loud = steps.map((f) => Math.max(...f))
  const top = Math.max(...loud)
  const floor = [...loud].sort((x, y) => x - y)[Math.floor(loud.length * 0.2)]!
  const cut = Math.max(floor + 6, top - 30)
  let a = loud.findIndex((v) => v >= cut)
  let b = loud.length - 1 - [...loud].reverse().findIndex((v) => v >= cut)
  if (a < 0) return []
  a = Math.max(0, a - 1)
  b = Math.min(steps.length - 1, b + 2)
  return steps.slice(a, Math.min(b + 1, a + MAX_STEPS)).map((f) => Float32Array.from(f))
}

// --- The engine ----------------------------------------------------------------------------------

interface Pending {
  at: number
  frames: number
  peak: number
  peakFrame: number
  env: number[]
  low: number
  mid: number
  high: number
  shape: Float32Array
  attack: number
}

const FIGHT_SHOTS = 5
const FIGHT_MS = 15_000

export class SoundEngine {
  readonly rate: number
  tuning: SoundTuning
  private templates: { t: SoundTemplate; steps: Float32Array[]; shape: Float32Array; last: number }[] = []
  private buf = new Float32Array(FFT)
  private fill = 0
  private re = new Float32Array(FFT)
  private im = new Float32Array(FFT)
  private spec = new Float32Array(FFT / 2)
  private prev = new Float32Array(MELS)
  private edges: Uint16Array
  private frameMs: number
  private fluxHist: number[] = []
  private floor = -80
  private pending: Pending | null = null
  private lastOnset = -1e9
  private shots: number[] = []
  private lastFight = -1e9
  private stepAcc = new Float32Array(MELS)
  private stepN = 0
  private stepEvery: number
  private steps: Float32Array[] = []
  private frameNo = 0
  /** The level right now (dB below full scale), for the meter. */
  level = -100

  constructor(rate: number, tuning: SoundTuning = DEFAULT_TUNING, templates: readonly SoundTemplate[] = []) {
    this.rate = rate
    this.tuning = tuning
    this.edges = melEdges(rate)
    this.frameMs = (HOP / rate) * 1000
    this.stepEvery = Math.max(1, Math.round(STEP_MS / this.frameMs))
    this.setTemplates(templates)
  }

  setTemplates(list: readonly SoundTemplate[]): void {
    this.templates = []
    for (const t of list) {
      const steps = framesOf(t)
      if (steps) this.templates.push({ t, steps, shape: shapeOf(steps), last: -1e9 })
    }
  }

  /** The last `ms` of sound as steps (for teaching a sound from what was just heard). */
  recent(ms: number): Float32Array[] {
    const n = Math.min(this.steps.length, Math.round(ms / (this.stepEvery * this.frameMs)))
    return this.steps.slice(this.steps.length - n).map((f) => Float32Array.from(f))
  }

  /** Samples in (mono, −1..1), the time the block ended (ms). Events out. */
  push(samples: Float32Array, endAt: number): SoundEvent[] {
    const out: SoundEvent[] = []
    const blockMs = (samples.length / this.rate) * 1000
    let i = 0
    while (i < samples.length) {
      const take = Math.min(samples.length - i, FFT - this.fill)
      this.buf.set(samples.subarray(i, i + take), this.fill)
      this.fill += take
      i += take
      if (this.fill < FFT) break
      const at = endAt - blockMs + (i / this.rate) * 1000
      this.frame(at, out)
      this.buf.copyWithin(0, HOP)
      this.fill = FFT - HOP
    }
    return out
  }

  private frame(at: number, out: SoundEvent[]): void {
    this.frameNo++
    powerSpectrum(this.buf, this.spec, this.re, this.im)
    const bands = new Float32Array(MELS)
    let total = 0
    let low = 0
    let mid = 0
    let high = 0
    const lowTop = Math.round((250 / this.rate) * FFT)
    const midTop = Math.round((2000 / this.rate) * FFT)
    for (let b = 0; b < MELS; b++) {
      let p = 0
      for (let k = this.edges[b]!; k < this.edges[b + 1]!; k++) {
        const v = this.spec[k]!
        p += v
        if (k < lowTop) low += v
        else if (k < midTop) mid += v
        else high += v
      }
      total += p
      bands[b] = db(p)
    }
    // A full-scale sine is about −6 dB here; +6 puts 0 at "as loud as it gets".
    const level = db(total) + 6
    // A broken sample (not a number) must not poison the running levels: leave this frame out.
    if (!Number.isFinite(level)) return
    this.level = level
    // Spectral flux: how much louder each band got since the last frame.
    let flux = 0
    for (let b = 0; b < MELS; b++) {
      const d = bands[b]! - Math.max(this.prev[b]!, -90)
      if (d > 0) flux += d
    }
    flux /= MELS
    this.prev = bands
    // The quiet level: follows down quickly, up slowly.
    this.floor = level < this.floor ? this.floor * 0.9 + level * 0.1 : Math.min(level, this.floor + 0.02 * (this.frameMs / 10))
    // Taught sounds: steps of 50 ms, compared against the latest stretch.
    for (let b = 0; b < MELS; b++) this.stepAcc[b] += bands[b]!
    if (++this.stepN >= this.stepEvery) {
      const f = new Float32Array(MELS)
      for (let b = 0; b < MELS; b++) f[b] = Math.max(-100, this.stepAcc[b]! / this.stepN)
      this.stepAcc.fill(0)
      this.stepN = 0
      this.steps.push(f)
      if (this.steps.length > 120) this.steps.shift()
      this.matchTemplates(at, out)
    }

    const hist = this.fluxHist
    const mean = hist.length ? hist.reduce((a, v) => a + v, 0) / hist.length : 0
    const sd = hist.length ? Math.sqrt(hist.reduce((a, v) => a + (v - mean) ** 2, 0) / hist.length) : 0
    hist.push(flux)
    if (hist.length > 140) hist.shift()

    // An onset: a sudden jump well above the usual, and clearly above the quiet level.
    const strict = this.tuning.strict
    const onset = this.frameNo > 20 && flux > Math.max(6 + strict * 0.3, mean + 3.2 * sd + 2) && level > Math.max(-62 + strict, this.floor + 14 + strict) && at - this.lastOnset > 90
    const p = this.pending
    if (p) {
      // The next shot of a burst lands on the tail of this one: close this one here, so each is counted.
      if (onset && p.frames * this.frameMs >= 90) {
        this.finish(p, out)
      } else {
        p.frames++
        p.env.push(level)
        // The peak belongs to the attack (the first 70 ms). A louder sound later is another sound, not this one's peak.
        if (level > p.peak && p.frames * this.frameMs <= 70) {
          p.peak = level
          p.peakFrame = p.frames
          p.low = low / (total || 1)
          p.mid = mid / (total || 1)
          p.high = high / (total || 1)
        }
        if (p.frames <= 3) for (let b = 0; b < MELS; b++) p.shape[b] = Math.max(p.shape[b]!, bands[b]!)
        if (p.frames * this.frameMs >= 900 || (p.frames * this.frameMs >= 180 && level < p.peak - 26)) this.finish(p, out)
        return
      }
    }
    if (onset) {
      this.lastOnset = at
      this.pending = { at, frames: 1, peak: level, peakFrame: 1, env: [level], low: low / (total || 1), mid: mid / (total || 1), high: high / (total || 1), shape: Float32Array.from(bands), attack: flux }
    }
  }

  /** A sound is over (it died away, or the next one began): say what it was, and count a burst of shots as a fight. */
  private finish(p: Pending, out: SoundEvent[]): void {
    this.pending = null
    const e = this.classify(p)
    if (!e) return
    out.push(e)
    if (e.kind === 'shot' && !e.yours) {
      this.shots.push(e.at)
      this.shots = this.shots.filter((t) => e.at - t <= FIGHT_MS)
      if (this.shots.length >= FIGHT_SHOTS && e.at - this.lastFight > 30_000) {
        this.lastFight = e.at
        out.push({ kind: 'fight', at: e.at, level: e.level, near: e.near, conf: Math.min(1, this.shots.length / 8), shots: this.shots.length, shape: e.shape })
      }
    }
  }

  private classify(p: Pending): SoundEvent | null {
    const ms = this.frameMs
    // How long it takes to fall 20 dB from the peak.
    let fall = p.env.length
    for (let i = p.peakFrame; i < p.env.length; i++)
      if (p.env[i]! < p.peak - 20) {
        fall = i
        break
      }
    const decay = (fall - p.peakFrame + 1) * ms
    const rise = p.peakFrame * ms
    // The shape, 0..1 per band relative to its loudest band.
    const top = Math.max(...p.shape)
    const shape = Array.from(p.shape, (v) => Math.max(0, Math.min(1, (v - (top - 50)) / 50)))
    if (this.tuning.rejects.some((r) => cosine(r, shape) >= 0.985)) return null
    // Wide: energy across many bands, not a tone or a click in one.
    const wide = shape.filter((v) => v > 0.45).length / MELS
    if (rise > 70) return null
    const kind: 'shot' | 'explosion' = p.low > 0.6 && decay >= 300 ? 'explosion' : 'shot'
    // A shot rings on, even a far one; a click with no tail (a footstep, a UI tick) is not one.
    if (kind === 'shot' && (wide < 0.4 || decay > 800 || decay < 45)) return null
    // Near, mid or far: how loud against your own shot (or full scale), and how dull (far sounds lose their top end).
    const ref = (this.tuning.ref ?? -6) + this.tuning.nudge
    const drop = ref - p.peak
    const dull = p.high < 0.03 ? 8 : p.high < 0.1 ? 3 : 0
    const far = drop + dull
    // With reference shots you gave distances for, those decide the band; else the yardstick does.
    const near: Nearness = bandFromRefs(this.tuning, p.peak, dull) ?? (far < 14 ? 'near' : far < 32 ? 'mid' : 'far')
    const own = this.tuning.own
    const yours = !!own && this.tuning.ref !== null && cosine(own, shape) >= 0.975 && Math.abs(p.peak - this.tuning.ref) <= 5
    const conf = Math.max(0.2, Math.min(1, (p.attack - 5) / 14)) * (wide > 0.6 ? 1 : 0.8)
    return { kind, at: p.at, level: Math.round(p.peak * 10) / 10, near, conf: Math.round(conf * 100) / 100, shape, dull, ...(yours ? { yours: true as const } : {}) }
  }

  private matchTemplates(at: number, out: SoundEvent[]): void {
    for (const t of this.templates) {
      const n = t.steps.length
      if (this.steps.length < n || at - t.last < 20_000) continue
      const win = this.steps.slice(this.steps.length - n)
      // Skip near-silence: nothing to match.
      let loud = -100
      for (const f of win) for (let b = 0; b < MELS; b++) if (f[b]! > loud) loud = f[b]!
      if (loud < -70) continue
      const sim = cosine(shapeOf(win), t.shape)
      if (sim >= 0.72) {
        t.last = at
        out.push({ kind: 'heard', at, level: Math.round(loud), near: 'mid', conf: Math.round(sim * 100) / 100, id: t.t.id, name: t.t.name, shape: [] })
      }
    }
  }
}

// --- Tuning from what you tell it ----------------------------------------------------------------

export function notAShot(t: SoundTuning, e: { shape: readonly number[] }): SoundTuning {
  return { ...t, strict: Math.min(12, t.strict + 1), rejects: e.shape.length === MELS ? [...t.rejects, [...e.shape]].slice(-MAX_REJECTS) : t.rejects }
}

export function myShot(t: SoundTuning, e: { shape: readonly number[]; level: number }): SoundTuning {
  return { ...t, ref: e.level, own: e.shape.length === MELS ? [...e.shape] : t.own }
}

/** "That was close" / "that was far": moves the yardstick so that one would be called that. */
export function wasNear(t: SoundTuning, e: { near: Nearness }, said: Nearness): SoundTuning {
  const rank = { near: 0, mid: 1, far: 2 }
  const d = rank[said] - rank[e.near]
  return d ? { ...t, nudge: Math.max(-24, Math.min(24, t.nudge + d * 6)) } : t
}

// Reference shots. Sound falls off by about 20 dB for each ten times the distance, and loses its top end, so a
// shot's loudness and dullness say roughly how far it was once you have told the app the distance of a few.
// What comes out is still only near, mid or far: no metres, and no direction.

const faintness = (level: number, dull: number) => -level + dull

/** Which band a sound falls in by your reference shots, or null with none. Only the band leaves this file. */
function bandFromRefs(t: SoundTuning, level: number, dull: number): Nearness | null {
  const refs = t.refs ?? []
  if (!refs.length) return null
  const xs = refs.map((r) => faintness(r.level, r.dull))
  const ys = refs.map((r) => Math.log10(r.m))
  const mx = xs.reduce((a, b) => a + b, 0) / xs.length
  const my = ys.reduce((a, b) => a + b, 0) / ys.length
  let sxx = 0
  let sxy = 0
  for (let i = 0; i < xs.length; i++) {
    sxx += (xs[i]! - mx) ** 2
    sxy += (xs[i]! - mx) * (ys[i]! - my)
  }
  // The slope from your references when they are spread out enough to trust; else the textbook 20 dB a decade.
  const spread = Math.max(...xs) - Math.min(...xs)
  const slope = refs.length >= 2 && spread >= 3 && sxx > 0 ? Math.max(0.02, Math.min(0.12, sxy / sxx)) : 0.05
  const logM = my + slope * (faintness(level, dull) + t.nudge - mx)
  return logM < Math.log10(NEAR_UNDER_M) ? 'near' : logM <= Math.log10(FAR_OVER_M) ? 'mid' : 'far'
}

/** "That shot was about 300 m": keep it as a reference (newest kept, MAX_REFS at most). Null: not a usable distance. */
export function shotWas(t: SoundTuning, e: { readonly level: number; readonly dull?: number }, metres: number): SoundTuning | null {
  if (!Number.isFinite(metres) || metres < 5 || metres > 3000) return null
  const ref: ShotRef = { m: Math.round(metres), level: Math.round(e.level * 10) / 10, dull: e.dull ?? 0 }
  return { ...t, refs: [...(t.refs ?? []), ref].slice(-MAX_REFS) }
}

/** What your references add up to, in a line: how many, and whether they agree (a louder shot should be the nearer one). */
export function refsNote(t: SoundTuning): { readonly odd: number | null; readonly text: string } {
  const refs = t.refs ?? []
  if (!refs.length) return { odd: null, text: '' }
  if (refs.length === 1) return { odd: null, text: 'One reference: it works from the usual fall-off with distance. One or two more, nearer and further, make it surer.' }
  // The pair most at odds: one both fainter (by 4 dB or more) and said to be much nearer than the other.
  let odd: number | null = null
  let worst = 0
  for (let i = 0; i < refs.length; i++)
    for (let j = 0; j < refs.length; j++) {
      const fainter = faintness(refs[i]!.level, refs[i]!.dull) - faintness(refs[j]!.level, refs[j]!.dull)
      const nearer = Math.log10(refs[j]!.m / refs[i]!.m)
      if (fainter >= 4 && nearer >= 0.18 && fainter * nearer > worst) {
        worst = fainter * nearer
        odd = i
      }
    }
  if (odd !== null) return { odd, text: `Two of these disagree: the ${refs[odd]!.m} m one was quieter than one you said was further away. A different gun, or a wall in between, does that: remove the odd one out.` }
  const ms = refs.map((r) => r.m)
  const wide = Math.max(...ms) / Math.min(...ms) >= 3
  return { odd: null, text: wide ? `${refs.length} references that agree, from ${Math.min(...ms)} m to ${Math.max(...ms)} m.` : `${refs.length} references, all at about the same distance: add one much nearer or much further.` }
}

export const dropRef = (t: SoundTuning, i: number): SoundTuning => ({ ...t, refs: (t.refs ?? []).filter((_, k) => k !== i) })

/** Which band a distance you typed falls in. */
export const bandOfMetres = (m: number): Nearness => (m < NEAR_UNDER_M ? 'near' : m <= FAR_OVER_M ? 'mid' : 'far')
export const BAND_WORDS: Record<Nearness, string> = { near: `Under ${NEAR_UNDER_M} m`, mid: `${NEAR_UNDER_M} to ${FAR_OVER_M} m`, far: `Over ${FAR_OVER_M} m` }

/** A distance said or typed: "300", "300 m", "about 300 metres", "half a k" is not read. Null: none. */
export function metresSaid(q: string): number | null {
  const m = /\b(\d{1,4})\s*(m|metres?|meters?)\b/i.exec(q) ?? /^\s*(\d{1,4})\s*$/.exec(q)
  if (!m) return null
  const n = Number(m[1])
  return n >= 5 && n <= 3000 ? n : null
}

export function isTuning(v: unknown): v is SoundTuning {
  if (!v || typeof v !== 'object') return false
  const t = v as Record<string, unknown>
  const shape = (s: unknown) => Array.isArray(s) && s.length === MELS && s.every((n) => typeof n === 'number' && n >= 0 && n <= 1)
  return (
    (t.ref === null || (typeof t.ref === 'number' && t.ref <= 12 && t.ref >= -100)) &&
    (t.own === null || shape(t.own)) &&
    typeof t.strict === 'number' && t.strict >= 0 && t.strict <= 12 &&
    Array.isArray(t.rejects) && t.rejects.length <= MAX_REJECTS && t.rejects.every(shape) &&
    typeof t.nudge === 'number' && Math.abs(t.nudge) <= 24 &&
    (t.refs === undefined ||
      (Array.isArray(t.refs) && t.refs.length <= MAX_REFS &&
        t.refs.every((r: unknown) => {
          if (!r || typeof r !== 'object') return false
          const x = r as Record<string, unknown>
          return Object.keys(x).length === 3 && typeof x.m === 'number' && Number.isInteger(x.m) && x.m >= 5 && x.m <= 3000 && typeof x.level === 'number' && x.level <= 12 && x.level >= -100 && (x.dull === 0 || x.dull === 3 || x.dull === 8)
        })))
  )
}

export function isTemplate(v: unknown): v is SoundTemplate {
  if (!v || typeof v !== 'object') return false
  const t = v as Record<string, unknown>
  return typeof t.id === 'string' && /^[a-z0-9-]{2,40}$/.test(t.id) && typeof t.name === 'string' && t.name.length >= 1 && t.name.length <= 40 && (t.does === 'balloon' || t.does === 'note') && typeof t.steps === 'number' && Number.isInteger(t.steps) && t.steps >= 4 && t.steps <= MAX_STEPS && typeof t.frames === 'string' && t.frames.length <= 4 * Math.ceil((MAX_STEPS * MELS) / 3) && framesOf({ frames: t.frames, steps: t.steps }) !== null
}

// --- Counts for the raid summary -----------------------------------------------------------------

export interface SoundCounts {
  readonly shots: number
  readonly near: number
  readonly mid: number
  readonly far: number
  readonly explosions: number
  readonly fights: number
  readonly yours: number
}

export const NO_SOUNDS: SoundCounts = { shots: 0, near: 0, mid: 0, far: 0, explosions: 0, fights: 0, yours: 0 }

export function countSound(c: SoundCounts, e: SoundEvent): SoundCounts {
  if (e.kind === 'explosion') return { ...c, explosions: c.explosions + 1 }
  if (e.kind === 'fight') return { ...c, fights: c.fights + 1 }
  if (e.kind !== 'shot') return c
  if (e.yours) return { ...c, yours: c.yours + 1 }
  return { ...c, shots: c.shots + 1, [e.near]: c[e.near] + 1 }
}

/** Take one event back out of the count (it was told to be something else). */
export function uncountSound(c: SoundCounts, e: SoundEvent): SoundCounts {
  const less = (n: number) => Math.max(0, n - 1)
  if (e.kind === 'explosion') return { ...c, explosions: less(c.explosions) }
  if (e.kind === 'fight') return { ...c, fights: less(c.fights) }
  if (e.kind !== 'shot') return c
  if (e.yours) return { ...c, yours: less(c.yours) }
  return { ...c, shots: less(c.shots), [e.near]: less(c[e.near]) }
}

export function soundLine(c: SoundCounts): string {
  if (!c.shots && !c.explosions && !c.yours) return 'No shots heard.'
  const bits = [
    c.shots ? `${c.shots} shot${c.shots === 1 ? '' : 's'} from others heard (${[c.near ? `${c.near} near` : '', c.mid ? `${c.mid} mid` : '', c.far ? `${c.far} far` : ''].filter(Boolean).join(', ')})` : '',
    c.explosions ? `${c.explosions} explosion${c.explosions === 1 ? '' : 's'}` : '',
    c.fights ? `${c.fights} busy fight${c.fights === 1 ? '' : 's'}` : '',
    c.yours ? `${c.yours} of your own shots` : '',
  ].filter(Boolean)
  return `${bits.join(', ')}.`.replace(/^./, (ch) => ch.toUpperCase())
}

/** What to say for one event, in a few words. No direction, no place: only what a listener could tell. */
export function soundSaid(e: SoundEvent): string | null {
  if (e.yours) return null
  if (e.kind === 'shot') return e.near === 'near' ? 'Shot, close.' : e.near === 'mid' ? 'Shot, mid range.' : 'Shot, far off.'
  if (e.kind === 'explosion') return e.near === 'near' ? 'Explosion, close.' : 'Explosion.'
  if (e.kind === 'fight') return `A fight: ${e.shots} shots in a quarter of a minute.`
  if (e.kind === 'heard') return `Heard: ${e.name}.`
  return null
}
