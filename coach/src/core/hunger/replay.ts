// HUNGER: the raid replay. While a raid is watched, your own health over time and the moments that matter (hits,
// bleeding, what you picked up, places you were put on the map) are noted as a few numbers and names; after the raid
// they are shown as a line you can move along, next to where you were on the map. Only ever about you. Kept with the
// raid record, so under the same "keep my raid records" choice. (No imports: the main process checks these too.)

export const MOMENTS = ['hit', 'bleeding', 'poisoned', 'maimed', 'armour', 'empty', 'healed', 'balloon', 'item', 'place', 'gun', 'kill'] as const
export type MomentKind = (typeof MOMENTS)[number]

export interface Moment {
  /** Seconds into the raid. */
  readonly t: number
  readonly k: MomentKind
  /** The item, place or gun. */
  readonly what?: string
  /** A hit or a heal: how many percent of your health. */
  readonly n?: number
}

export interface Replay {
  readonly secs: number
  /** [seconds into the raid, health in percent], in order. */
  readonly health: readonly (readonly [number, number])[]
  /** The health came from the AI's four steps, not from the bar's length: drawn as rough. */
  readonly rough?: true
  readonly moments: readonly Moment[]
  /** Seconds into the raid for each spot of the record's path (same order and length). */
  readonly path?: readonly number[]
}

export const MAX_HEALTH = 240
export const MAX_MOMENTS = 80
const MAX_SECS = 21_600

export function isReplay(v: unknown): v is Replay {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const r = v as Record<string, unknown>
  if (!Object.keys(r).every((k) => ['secs', 'health', 'rough', 'moments', 'path'].includes(k))) return false
  const secs = (x: unknown): x is number => typeof x === 'number' && Number.isInteger(x) && x >= 0 && x <= MAX_SECS
  const pct = (x: unknown) => typeof x === 'number' && Number.isInteger(x) && x >= 0 && x <= 100
  const rising = (xs: readonly number[]) => xs.every((x, i) => i === 0 || x >= xs[i - 1])
  if (!secs(r.secs) || (r.rough !== undefined && r.rough !== true)) return false
  if (!Array.isArray(r.health) || r.health.length > MAX_HEALTH || !r.health.every((h) => Array.isArray(h) && h.length === 2 && secs(h[0]) && pct(h[1]))) return false
  if (!rising(r.health.map((h) => h[0] as number))) return false
  if (!Array.isArray(r.moments) || r.moments.length > MAX_MOMENTS) return false
  for (const m of r.moments as unknown[]) {
    if (!m || typeof m !== 'object' || Array.isArray(m)) return false
    const x = m as Record<string, unknown>
    if (!Object.keys(x).every((k) => ['t', 'k', 'what', 'n'].includes(k)) || !secs(x.t) || !(MOMENTS as readonly unknown[]).includes(x.k)) return false
    if (x.what !== undefined && !(typeof x.what === 'string' && x.what.trim().length > 0 && x.what.length <= 60 && !/[\u0000-\u001f<>]/.test(x.what))) return false
    if (x.n !== undefined && !pct(x.n)) return false
  }
  return r.path === undefined || (Array.isArray(r.path) && r.path.length <= 80 && r.path.every(secs) && rising(r.path as number[]))
}

/** The middle of each step the AI reads, for a rough line when the bar itself could not be read. */
const STEP: Readonly<Record<string, number>> = { ok: 75, low: 38, very_low: 18, critical: 5 }

/** A hit: this much health (percent) or more gone within this long. */
const HIT_PCT = 12
const HIT_MS = 1_500
const HEAL_PCT = 15

/** Notes a raid as it goes. Times are in ms on any one clock. */
export class RaidTrace {
  readonly start: number
  private health: [number, number][] = []
  private fine = false
  private moments: Moment[] = []
  private hit: { from: number; at: number; last: number; low: number; m: number } | null = null
  private bottom: { pct: number; at: number } | null = null
  private once = new Set<string>()
  private end: number
  /** When your health was last read, changed or not. */
  private read = 0

  constructor(start: number) {
    this.start = start
    this.end = start
  }

  private t(now: number): number {
    this.end = Math.max(this.end, now)
    return Math.min(MAX_SECS, Math.max(0, Math.round((now - this.start) / 1000)))
  }

  /** Health in percent off the bar. */
  pct(p: number, now: number): void {
    if (!this.fine) {
      // The bar is readable after all: its numbers replace the rough steps.
      this.fine = true
      this.health = []
    }
    const v = Math.max(0, Math.min(100, Math.round(p)))
    const last = this.health.at(-1)
    this.follow(v, last?.[1] ?? null, now)
    this.put(v, now, 3)
  }

  /** Health as one of the AI's four steps, when the bar is not read here. */
  step(level: string, now: number): void {
    if (this.fine || !(level in STEP)) return
    this.put(STEP[level], now, 1)
  }

  private put(v: number, now: number, least: number): void {
    const t = this.t(now)
    this.read = t
    const last = this.health.at(-1)
    const near = last && Math.abs(last[1] - v) < least
    if (near && t - last[0] < 20) return
    // A sudden change after a quiet stretch: the line stays level up to it, then falls.
    if (last && !near && t - last[0] > 3) this.health.push([t - 1, last[1]])
    if (last && last[0] === t) {
      this.health.pop()
      // The end of a level stretch in the same second: kept, a second earlier.
      if (!near && (this.health.at(-1)?.[0] ?? t) < t - 1) this.health.push([t - 1, last[1]])
    }
    this.health.push([t, v])
    while (this.health.length > MAX_HEALTH) this.thin()
  }

  /** Drop the point the line would miss least. */
  private thin(): void {
    let at = 1
    let least = Infinity
    for (let i = 1; i < this.health.length - 1; i++) {
      const [a, b, c] = [this.health[i - 1], this.health[i], this.health[i + 1]]
      const on = c[0] === a[0] ? a[1] : a[1] + ((c[1] - a[1]) * (b[0] - a[0])) / (c[0] - a[0])
      const cost = Math.abs(b[1] - on) + (c[0] - a[0]) / 1000
      if (cost < least) {
        least = cost
        at = i
      }
    }
    this.health.splice(at, 1)
  }

  /** Hits and heals: falls close together are one hit, with all it took. */
  private follow(v: number, before: number | null, now: number): void {
    if (before === null) return
    const h = this.hit
    if (v < before && h && now - h.last <= HIT_MS * 2) {
      h.last = now
      h.low = v
      if (h.m >= 0) this.moments[h.m] = { ...this.moments[h.m], n: h.from - v }
      else if (h.from - v >= HIT_PCT) h.m = this.push({ t: this.t(h.at), k: 'hit', n: h.from - v })
    } else if (v < before) {
      this.hit = { from: before, at: now, last: now, low: v, m: -1 }
      if (before - v >= HIT_PCT) this.hit.m = this.push({ t: this.t(now), k: 'hit', n: before - v })
    }
    if (!this.bottom || v < this.bottom.pct || now - this.bottom.at > 60_000) this.bottom = { pct: v, at: now }
    else if (v - this.bottom.pct >= HEAL_PCT) {
      const last = this.moments.at(-1)
      const gain = v - this.bottom.pct
      if (last?.k === 'healed' && this.t(now) - last.t < 20) this.moments[this.moments.length - 1] = { ...last, n: Math.min(100, (last.n ?? 0) + gain) }
      else this.push({ t: this.t(now), k: 'healed', n: gain })
      this.bottom = { pct: v, at: now }
    }
  }

  private push(m: Moment): number {
    if (this.moments.length >= MAX_MOMENTS) return -1
    this.moments.push(m)
    return this.moments.length - 1
  }

  /** Something that happened: a named thing once in 20 seconds. */
  mark(k: MomentKind, now: number, what?: string): void {
    const t = this.t(now)
    const name = what?.replace(/[\u0000-\u001f<>]/g, '').trim().slice(0, 60)
    if ((k === 'gun' || k === 'place') && this.once.has(`${k}:${name}`)) return
    if (k !== 'kill' && this.moments.some((m) => m.k === k && m.what === (name || undefined) && t - m.t < 20)) return
    this.once.add(`${k}:${name}`)
    this.push({ t, k, ...(name ? { what: name } : {}) })
  }

  /** The replay, when there is something to show. `path`: when each spot of the record's path was noted. */
  close(now: number, path: readonly number[] = []): Replay | null {
    const secs = this.t(now)
    if (secs < 30 || (this.health.length < 3 && !this.moments.length)) return null
    // Level to the last look at it, not only to the last change.
    const last = this.health.at(-1)
    if (last && this.read > last[0] && this.health.length < MAX_HEALTH) this.health.push([Math.min(this.read, secs), last[1]])
    const at = path.map((p) => Math.min(secs, Math.max(0, Math.round((p - this.start) / 1000))))
    return {
      secs,
      health: this.health.map(([t, v]) => [t, v] as const),
      ...(this.fine || !this.health.length ? {} : { rough: true as const }),
      moments: [...this.moments].sort((a, b) => a.t - b.t),
      ...(at.length >= 2 && at.length <= 80 ? { path: at } : {}),
    }
  }
}

// --- Reading a replay back ---------------------------------------------------------------------------------------

export const clockText = (s: number) => `${Math.floor(s / 60)}:${String(Math.round(s) % 60).padStart(2, '0')}`

/** Health at a time: along the line between the two readings around it. Null before the first one. */
export function healthAt(r: Replay, t: number): number | null {
  const i = r.health.findIndex((h) => h[0] > t)
  if (i === 0 || !r.health.length) return null
  if (i < 0) return r.health.at(-1)![1]
  const [a, b] = [r.health[i - 1], r.health[i]]
  if (r.rough) return a[1]
  return Math.round(a[1] + ((b[1] - a[1]) * (t - a[0])) / (b[0] - a[0] || 1))
}

/** Which spot of the path you were last put at by a time (its index), or null before the first. */
export function spotAt(r: Replay, t: number): number | null {
  if (!r.path?.length || r.path[0] > t) return null
  let i = 0
  while (i + 1 < r.path.length && r.path[i + 1] <= t) i++
  return i
}

const WORDS: Readonly<Record<MomentKind, string>> = { hit: 'Hit', bleeding: 'Started bleeding', poisoned: 'Poisoned', maimed: 'Maimed', armour: 'Armour broken', empty: 'Gun empty', healed: 'Healed', balloon: 'Balloon timer started', item: 'Picked up', place: 'At', gun: 'Using', kill: 'Kill' }
export function momentText(m: Moment): string {
  if (m.k === 'hit') return `Hit for ${m.n ?? 0}%`
  if (m.k === 'healed') return `Healed ${m.n ?? 0}%`
  return m.what ? `${WORDS[m.k]} ${m.what}` : WORDS[m.k]
}

const span = (s: number) => (s < 90 ? `${s} seconds` : `${Math.round(s / 60)} minutes`)

/** What the line says, in up to three short sentences. */
export function replayNotes(r: Replay, outcome: 'extracted' | 'died'): string[] {
  const out: string[] = []
  if (r.rough || r.health.length < 3) return out
  const worst = r.moments.filter((m) => m.k === 'hit').sort((a, b) => (b.n ?? 0) - (a.n ?? 0))[0]
  if (worst && (worst.n ?? 0) >= 20) out.push(`Biggest hit: ${worst.n}% of your health, ${clockText(worst.t)} in.`)
  if (outcome === 'died') {
    // How long you had been hurt when it ended.
    let since: number | null = null
    for (const [t, v] of r.health) since = v <= 50 ? (since ?? t) : null
    if (since !== null) {
      const s = r.secs - since
      out.push(s >= 20 ? `You had been at half health or less for ${span(s)} when you died.` : `You went from over half health to dead in about ${Math.max(1, s)} seconds.`)
    }
  } else {
    const low = r.health.reduce((a, b) => (b[1] < a[1] ? b : a))
    if (low[1] <= 40) out.push(`Closest call: ${low[1]}% health, ${clockText(low[0])} in.`)
  }
  let hurt = 0
  for (let i = 1; i < r.health.length; i++) if ((r.health[i - 1][1] + r.health[i][1]) / 2 <= 50) hurt += r.health[i][0] - r.health[i - 1][0]
  if (hurt >= 60) out.push(`${span(hurt)[0].toUpperCase()}${span(hurt).slice(1)} at half health or less over the raid.`)
  return out.slice(0, 3)
}

/** Over your last deaths with a replay: whether you were already hurt well before the end, or it went at once. Null without a clear habit. */
export function deathHabit(raids: readonly { readonly outcome: string; readonly endedAt: number; readonly replay?: Replay }[], last = 10): { readonly n: number; readonly of: number; readonly text: string; readonly fix: string } | null {
  const deaths = raids
    .filter((e) => e.outcome === 'died' && e.replay && !e.replay.rough && e.replay.health.length >= 3)
    .sort((a, b) => b.endedAt - a.endedAt)
    .slice(0, last)
  if (deaths.length < 4) return null
  const before = deaths.map((e) => healthAt(e.replay!, Math.max(0, e.replay!.secs - 20)))
  const hurt = before.filter((v) => v !== null && v <= 60).length
  const whole = before.filter((v) => v !== null && v > 85).length
  if (hurt / deaths.length >= 0.5) return { n: hurt, of: deaths.length, text: `In ${hurt} of your last ${deaths.length} deaths you were already hurt (60% health or less) 20 seconds before the end.`, fix: 'Heal to nearly full before you move on or take another fight.' }
  if (whole / deaths.length >= 0.5) return { n: whole, of: deaths.length, text: `In ${whole} of your last ${deaths.length} deaths you were near full health 20 seconds before the end.`, fix: 'These fights go fast: stay beside cover, and break off after the first hit.' }
  return null
}
