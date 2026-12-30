// HUNGER: your own health and armour bars, read off each captured frame on this PC. Free and about twice a second,
// so a sudden drop is seen at once instead of at the next AI look. Pure: pixels in, numbers out; nothing is kept.
//
// What it looks for (measured on the game's own gameplay footage at 1080p, so a later version may differ): near the
// bottom of the screen, a thin red bar with a bright pink line along its top and its bottom, a dark red middle and
// nine small ticks that split it in ten; and steel-coloured armour bars just above it, starting at the same left
// edge. The bar is not always in the same place, so it is searched for. The red part is taken to shrink towards the
// left as you lose health. Fail closed: no bar with that make-up, no reading; and readings the AI disagrees with
// (check) stop being used.

import type { Frame, Observation } from '../types.ts'

/** The full bar's width and height as shares of the picture's height. */
export const BAR_W = 402 / 1080
export const BAR_H = 12 / 1080
/** One armour bar's width, and the gap between two, as shares of the picture's height. */
export const PLATE_W = 80 / 1080

export interface BarRead {
  /** Left edge, top edge and red length, in the picture's pixels. */
  readonly x: number
  readonly y: number
  readonly len: number
  readonly thick: number
  /** Distance between two ticks when they show (a tenth of the full bar), in pixels. */
  readonly tick: number | null
  /** The steel armour bars' total length, in pixels (0: none showing). */
  readonly armour: number
}

const px = (f: Frame, x: number, y: number) => (y * f.width + x) * 4

/** Any red of the bar: its lines or its middle. */
function red(f: Frame, i: number): boolean {
  const r = f.data[i]
  const g = f.data[i + 1]
  const b = f.data[i + 2]
  return r >= 88 && r - g >= 62 && r - b >= 40 && b >= g - 6
}
/** Half-transparent steel: grey, a little towards blue-green, never warm. */
function steel(f: Frame, i: number): boolean {
  const r = f.data[i]
  const g = f.data[i + 1]
  const b = f.data[i + 2]
  return g >= 72 && b >= 72 && g >= r - 4 && b >= r - 2 && Math.max(r, g, b) - Math.min(r, g, b) <= 52
}

/** The bar in one frame, or null. */
export function findBar(f: Frame): BarRead | null {
  const u = f.height / 1080
  const y0 = Math.floor(f.height * 0.82)
  const y1 = Math.floor(f.height * 0.97)
  const xa = Math.floor(f.width / 2 - f.height * 0.3)
  const xb = Math.ceil(f.width / 2 + f.height * 0.36)
  if (xa < 0 || xb > f.width || f.height < 500) return null
  const minLen = Math.max(6, Math.round(14 * u))
  const gap = Math.max(1, Math.round(2 * u))
  // Rows holding a long enough red run, joined into bands of the bar's height.
  let best: BarRead | null = null
  let bestScore = 0
  const runs: ({ a: number; b: number } | null)[] = []
  for (let y = y0; y < y1; y++) {
    let a = -1
    let last = -1
    let top: { a: number; b: number } | null = null
    const close = () => {
      if (a >= 0 && last - a + 1 >= minLen && (!top || last - a > top.b - top.a)) top = { a, b: last }
    }
    for (let x = xa; x < xb; x++) {
      if (!red(f, px(f, x, y))) continue
      if (a < 0 || x - last > gap + 1) {
        close()
        a = x
      }
      last = x
    }
    close()
    runs.push(top)
  }
  const want = 12 * u
  for (let s = 0; s < runs.length; ) {
    const r0 = runs[s]
    if (!r0) {
      s++
      continue
    }
    let e = s
    while (e + 1 < runs.length && runs[e + 1] && Math.abs(runs[e + 1]!.a - r0.a) <= 2 + gap && Math.abs(runs[e + 1]!.b - r0.b) <= 3 + gap) e++
    const thick = e - s + 1
    if (thick >= want * 0.6 && thick <= want * 1.55) {
      const mid = runs[s + Math.floor(thick / 2)]!
      const score = makeUp(f, y0 + s, thick, mid.a, mid.b)
      if (score > 0.7 && score * (mid.b - mid.a) > bestScore) {
        bestScore = score * (mid.b - mid.a)
        best = { x: mid.a, y: y0 + s, len: mid.b - mid.a + 1, thick, tick: ticks(f, y0 + s, thick, mid.a, mid.b), armour: 0 }
      }
    }
    s = e + 1
  }
  if (!best || best.len > f.height * BAR_W * 1.6) return null
  return { ...best, armour: plates(f, best) }
}

/** The share of columns made up like the bar: a bright line on top and at the bottom, a dark red middle, and no red outside. */
function makeUp(f: Frame, y: number, thick: number, a: number, b: number): number {
  let ok = 0
  let n = 0
  const at = (x: number, yy: number, c: number) => f.data[px(f, x, yy) + c]
  for (let x = a; x <= b; x++) {
    n++
    let hiT = 0
    let hiB = 0
    let lowR = 255
    let lowG = 255
    const third = Math.max(2, Math.round(thick / 3))
    for (let k = 0; k < thick; k++) {
      const r = at(x, y + k, 0)
      if (k < third) hiT = Math.max(hiT, r)
      else if (k >= thick - third) hiB = Math.max(hiB, r)
      else {
        lowR = Math.min(lowR, r)
        lowG = Math.min(lowG, at(x, y + k, 1))
      }
    }
    if (hiT - lowR < 18 || hiB - lowR < 18 || lowG > 45) continue
    // Just outside, above and below: not the same red (a red cloth or a sunset has no edge there).
    const above = px(f, x, Math.max(0, y - 2))
    const below = px(f, x, Math.min(f.height - 1, y + thick + 1))
    if ((red(f, above) && f.data[above] > lowR) || (red(f, below) && f.data[below] > lowR)) continue
    ok++
  }
  return n ? ok / n : 0
}

/** The ticks in the bar's dark middle: their even spacing, when at least two show clearly. */
function ticks(f: Frame, y: number, thick: number, a: number, b: number): number | null {
  const row: number[] = []
  const k0 = Math.round(thick * 0.35)
  const k1 = Math.max(k0 + 1, Math.round(thick * 0.65))
  for (let x = a; x <= b; x++) {
    let v = 0
    for (let k = k0; k < k1; k++) v += f.data[px(f, x, y + k)] + f.data[px(f, x, y + k) + 1] * 1.5
    row.push(v / (k1 - k0))
  }
  // How much each column stands out from the ones a few to its sides.
  const d = Math.max(2, Math.round((4 * f.height) / 1080))
  const peak = row.map((v, i) => (i >= d && i + d < row.length ? v - Math.max(row[i - d], row[i + d]) : 0))
  const lo = (f.height * BAR_W) / 10 / 1.7
  const hi = ((f.height * BAR_W) / 10) * 1.7
  let best: { s: number; v: number } | null = null
  for (let s = lo; s <= hi; s += 0.2) {
    const n = Math.floor((row.length - 3) / s)
    if (n < 2) break
    let v = 0
    let hits = 0
    for (let j = 1; j <= n; j++) {
      const c = Math.round(j * s)
      const p = Math.max(peak[c - 1] ?? 0, peak[c] ?? 0, peak[c + 1] ?? 0)
      v += Math.min(40, p)
      if (p > 12) hits++
    }
    if (hits / n < 0.75) continue
    if (!best || v / n > best.v) best = { s, v: v / n }
  }
  return best?.s ?? null
}

/** The steel bars above, from the same left edge: how far they are filled in all, in pixels. */
function plates(f: Frame, bar: BarRead): number {
  const u = f.height / 1080
  let most = 0
  for (let up = Math.round(9 * u); up <= Math.round(26 * u); up++) {
    const y = bar.y - up
    if (y < 1) break
    let filled = 0
    let miss = 0
    let end = 0
    for (let x = bar.x + 1; x < f.width && x - bar.x < f.height * BAR_W; x++) {
      if (steel(f, px(f, x, y))) {
        filled++
        miss = 0
        end = x
      } else if (++miss > 5 * u + 1) break
    }
    const span = end - bar.x
    if (filled < 20 * u || filled < span * 0.85) continue
    // An edge above it: a pale sky or wall behind the HUD has none.
    let edge = 0
    let n = 0
    for (let x = bar.x + 2; x < end; x += 2) {
      n++
      const here = f.data[px(f, x, y) + 1]
      const above = Math.min(f.data[px(f, x, y - Math.max(2, Math.round(5 * u))) + 1], f.data[px(f, x, Math.min(bar.y - 1, y + Math.max(2, Math.round(7 * u)))) + 1])
      if (here - above > 22) edge++
    }
    if (n && edge / n >= 0.6) most = Math.max(most, span)
  }
  return most
}

export type BarHealth = 'ok' | 'low' | 'very_low' | 'critical'
/** The same steps the AI uses: over half, a quarter to a half, a tenth to a quarter, under a tenth. */
export const healthOf = (pct: number): BarHealth => (pct > 50 ? 'ok' : pct > 25 ? 'low' : pct > 10 ? 'very_low' : 'critical')

export interface BarStatus {
  /** The bar is on screen now (seen in the last two frames). */
  readonly showing: boolean
  /** Your health in percent, and your armour as a share of the most you have had since you started sharing (null: not read). */
  readonly pct: number | null
  readonly armour: number | null
  /** The frame it was last read in (capture clock). */
  readonly at: number
  /** Looks where the AI read the health of the same moment too, and how many agreed. */
  readonly checks: number
  readonly agreed: number
  /** It disagreed too often: no longer used. */
  readonly stopped: boolean
}

const CHECKS_MIN = 5
const AGREE_SHARE = 0.7
/** The AI's step may differ when the bar is this near a boundary (percentage points). */
const NEAR_EDGE = 8
const SAY_EVERY_MS = 2_000
const KEEP = 24

/**
 * The bar followed over the frames: two frames with it in the same place before it is read, a new value taken when
 * two frames agree on it, and the full bar's width learned from its ticks.
 */
export class BarReader {
  private last: BarRead | null = null
  private missed = 0
  private pct: number | null = null
  private pending: number | null = null
  private full: { h: number; w: number } | null = null
  private plateMax = 0
  private plate: number | null = null
  private plateLow = 0
  private readAt = 0
  private said: { health: string; armour: string | null; pct: number; at: number } | null = null
  private log: { t: number; pct: number }[] = []
  private history: boolean[] = []
  private checks = 0
  private agreed = 0
  /** Something the AI should look at now: a hit, or the bar coming or going (a menu, a death, back in play). */
  private wantLook = false

  /** One frame. Returns the readings to pass on (none when nothing is new). */
  read(frame: Frame, profileId: string): Observation[] {
    const b = findBar(frame)
    const h = frame.height
    if (!b) {
      if (this.last && ++this.missed === 2) {
        this.wantLook ||= this.pct !== null
        this.last = null
        this.pct = this.pending = this.plate = null
        this.said = null
      }
      return []
    }
    const same = this.last !== null && Math.abs(this.last.x - b.x) <= h * 0.006 && Math.abs(this.last.y - b.y) <= h * 0.006
    this.missed = 0
    if (!same) {
      this.wantLook ||= this.last === null
      this.last = b
      this.pct = this.pending = null
      return []
    }
    this.last = b
    if (b.tick !== null) this.full = { h, w: b.tick * 10 }
    const w = this.full?.h === h ? this.full.w : h * BAR_W
    const now = Math.max(1, Math.min(100, Math.round((b.len / w) * 100)))
    const before = this.pct
    // A new value counts once the next frame is near it too; small steps are taken as they come.
    if (this.pct === null || Math.abs(now - this.pct) <= 4 || (this.pending !== null && Math.abs(now - this.pending) <= 12)) this.pct = now
    this.pending = now
    if (before !== null && this.pct !== before) this.wantLook ||= before - this.pct >= 15
    this.readAt = frame.timestamp
    this.readPlates(b.armour, h)
    this.log = [...this.log.slice(1 - KEEP), { t: frame.timestamp, pct: this.pct }]
    if (this.stopped) return []
    return this.observations(frame.timestamp, profileId)
  }

  private readPlates(len: number, h: number): void {
    const share = len / h
    if (share > this.plateMax + 0.004) this.plateMax = share
    if (!this.plateMax) return
    const v = Math.min(1, share / this.plateMax)
    // Bright ground behind the HUD can hide the steel for a moment: gone is believed after five frames.
    if (v < 0.03) {
      if (++this.plateLow >= 5) this.plate = 0
      return
    }
    this.plateLow = 0
    this.plate = Math.round(v * 100) / 100
  }

  private observations(t: number, profileId: string): Observation[] {
    if (this.pct === null) return []
    const health = healthOf(this.pct)
    const armour = this.plate === null ? null : this.plate >= 0.97 ? 'full' : this.plate > 0 ? 'damaged' : 'broken'
    const s = this.said
    if (s && s.health === health && s.armour === armour && Math.abs(s.pct - this.pct) < 3 && t - s.at < SAY_EVERY_MS) return []
    this.said = { health, armour, pct: this.pct, at: t }
    const one = (key: string, value: string, evidence: string): Observation => ({
      id: `bar-${key}-${t}`,
      timestampMs: t,
      gameProfileId: profileId,
      sourceRegion: `bar:${key}`,
      kind: 'state',
      eventType: key,
      value,
      confidence: 0.85,
      freshnessMs: 0,
      evidence: [evidence],
      source: 'pixel',
    })
    return [one('health', health, `health bar about ${this.pct}% full (read on this PC)`), ...(armour ? [one('armour', armour, `armour bars ${armour} (read on this PC)`)] : [])]
  }

  /** The AI read the frame of `frameAt`: compare its health step with the one read here at that moment. */
  check(frameAt: number, observations: readonly Observation[]): void {
    const ai = observations.find((o) => o.kind === 'state' && o.eventType === 'health')?.value
    const mine = this.log.filter((l) => Math.abs(l.t - frameAt) <= 1100).sort((a, b) => Math.abs(a.t - frameAt) - Math.abs(b.t - frameAt))[0]
    if (typeof ai !== 'string' || !mine) return
    const agree = [mine.pct, mine.pct - NEAR_EDGE, mine.pct + NEAR_EDGE].some((p) => healthOf(p) === ai)
    this.checks++
    if (agree) this.agreed++
    this.history = [...this.history.slice(-29), agree]
  }

  private get stopped(): boolean {
    return this.history.length >= CHECKS_MIN && this.history.filter(Boolean).length / this.history.length < AGREE_SHARE
  }

  /** Whether the AI should look now (asked once per event). */
  takeLook(): boolean {
    const v = this.wantLook && !this.stopped
    this.wantLook = false
    return v
  }

  status(): BarStatus {
    const off = this.stopped
    return { showing: this.pct !== null, pct: off ? null : this.pct, armour: off ? null : this.plate, at: this.readAt, checks: this.checks, agreed: this.agreed, stopped: off }
  }
}
