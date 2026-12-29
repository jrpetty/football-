// HUNGER: what the coach notices by watching your own HUD. Two parts, both fed with the readings the screen reader
// already makes (never anything about other players):
//  - RaidSense: when an expedition starts and how it ended, so you do not have to say it;
//  - RaidWatch: your health, bleeding, poison, Maim, armour, ammunition and energy followed over the raid, for the
//    notes on how it went afterwards. Nothing of it is called out while you play: you can see your own HUD.
// A reading that is not on screen is unknown, not "fine".

export type Health = 'ok' | 'low' | 'very_low' | 'critical'

/** One reading: its value, and when it was seen (any clock, the same for all). */
export interface Reading {
  readonly value: string | number | boolean
  readonly at: number
}
export type Readings = Readonly<Partial<Record<string, Reading>>>

// --- When a raid starts and ends --------------------------------------------------------------------------------

export type RaidEvent = { readonly type: 'start'; readonly at: number } | { readonly type: 'end'; readonly outcome: 'extracted' | 'died' } | { readonly type: 'over' }

/** Under this long after the start, an end screen is not believed (a leftover screen, or a misread one). */
export const MIN_RAID_MS = 45_000
/** Out in the menus this long with no end screen seen: the raid is over, and how is for you to say. */
export const MENU_OVER_MS = 90_000

/**
 * Starts and ends of expeditions, from the phase read off the screen. A start takes two looks at play; an end takes
 * the death or extraction screen, seen after a raid that was seen to run. The Chateau's stash or a trader on screen
 * after play means the raid is over even when its end screen was missed.
 */
export class RaidSense {
  private on = false
  private startedAt = 0
  private play = { n: 0, first: 0, lastAt: -1 }
  private endSeenAt = -1
  /** Play seen on screen since it started: a timer set in the lobby is not a raid that can end yet. */
  private played = false
  private menuSince: number | null = null
  /** A raid ended and the menus have not been seen since: play on screen is a squadmate's (you are watching them). */
  private needMenu = false

  get running(): boolean {
    return this.on
  }

  /** The raid's start (the first look at play), while one is on. */
  get since(): number | null {
    return this.on ? this.startedAt : null
  }

  /** You said it started or ended: what the screen shows next is judged from there. */
  told(on: boolean, now: number): void {
    if (on && this.on) return
    this.needMenu = !on && (this.on || this.needMenu)
    this.on = on
    this.played = false
    this.startedAt = on ? now : 0
    this.play = { n: 0, first: 0, lastAt: this.play.lastAt }
    this.menuSince = null
  }

  /**
   * One look. `phase` and `outcome` as read (null when not on screen), `mapOpen` while the in-game map covers the
   * view (it reads as a menu), `hub` when the Chateau's stash or a trader is open.
   */
  feed(look: { readonly phase: Reading | null; readonly outcome: string | null; readonly mapOpen: boolean; readonly hub: boolean }, now: number): RaidEvent | null {
    const p = look.phase
    if (!p) return null
    if (p.value === 'round' || p.value === 'combat') {
      this.menuSince = null
      // The same reading held over is one look, not two.
      if (p.at === this.play.lastAt || this.needMenu) return null
      this.play = { n: this.play.n + 1, first: this.play.n ? this.play.first : now, lastAt: p.at }
      if (this.on) this.played = true
      if (this.on || this.play.n < 2) return null
      this.on = true
      this.played = true
      this.startedAt = this.play.first
      return { type: 'start', at: this.startedAt }
    }
    if (p.value === 'match_end') {
      this.play = { ...this.play, n: 0 }
      if (!this.on || !this.played || p.at === this.endSeenAt) return null
      this.endSeenAt = p.at
      if (now - this.startedAt < MIN_RAID_MS) return null
      if (look.outcome !== 'success' && look.outcome !== 'failure') return null
      this.on = false
      this.needMenu = true
      return { type: 'end', outcome: look.outcome === 'success' ? 'extracted' : 'died' }
    }
    if (p.value === 'menu' && !look.mapOpen) {
      this.needMenu = false
      this.play = { ...this.play, n: 0 }
      if (!this.on || !this.played) return null
      this.menuSince ??= now
      const long = now - this.startedAt >= MIN_RAID_MS
      if (long && (look.hub || now - this.menuSince >= MENU_OVER_MS)) {
        this.on = false
        this.menuSince = null
        return { type: 'over' }
      }
    }
    return null
  }
}

// --- What happens to you in the raid ----------------------------------------------------------------------------

/** What was still going on when the raid ended (kept with the raid record, for patterns over many raids). */
export const END_CODES = ['bleeding', 'poisoned', 'maimed', 'no-armour', 'empty-gun', 'winded'] as const
export type EndCode = (typeof END_CODES)[number]

/** Seconds in each state over a raid, how often your health dropped fast, and what was still going on at the end. */
export interface WatchReport {
  readonly bled: number
  readonly poisoned: number
  readonly low: number
  readonly broken: number
  readonly drops: number
  readonly end: readonly EndCode[]
}

export function isWatchReport(v: unknown): v is WatchReport {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const r = v as Record<string, unknown>
  const n = (x: unknown) => typeof x === 'number' && Number.isInteger(x) && x >= 0 && x <= 21_600
  return (
    Object.keys(r).every((k) => ['bled', 'poisoned', 'low', 'broken', 'drops', 'end'].includes(k)) &&
    n(r.bled) &&
    n(r.poisoned) &&
    n(r.low) &&
    n(r.broken) &&
    n(r.drops) &&
    Array.isArray(r.end) &&
    r.end.length <= END_CODES.length &&
    new Set(r.end).size === r.end.length &&
    r.end.every((c) => (END_CODES as readonly unknown[]).includes(c))
  )
}

export type Urgency = 'urgent' | 'info'

export type CondId = 'bleeding' | 'health' | 'poisoned' | 'maimed' | 'armour' | 'empty' | 'winded'

interface Cond {
  /** First and latest look it was seen in, and how many looks. */
  since: number
  last: number
  lastAt: number
  n: number
}

const HEALTH: Readonly<Record<Health, number>> = { ok: 3, low: 2, very_low: 1, critical: 0 }
const healthLevel = (v: unknown): number | null => (typeof v === 'string' && v in HEALTH ? HEALTH[v as Health] : null)

/** A state not seen again for this long is taken as unknown and dropped. */
const LOST_MS = 25_000
/** Time between two looks counted towards a state's total: a gap in the readings is not filled in. */
const MAX_STEP_MS = 15_000
const secs = (ms: number) => Math.round(ms / 1000)
/** "40 seconds", "2 minutes", "1 min 20 s". */
export function spanWords(s: number): string {
  if (s < 90) return `${s} second${s === 1 ? '' : 's'}`
  const m = Math.floor(s / 60)
  const r = Math.round((s % 60) / 10) * 10
  return r && m < 5 ? (r === 60 ? `${m + 1} minutes` : `${m} min ${r} s`) : `${Math.round(s / 60)} minutes`
}

const list = (xs: readonly string[]) => (xs.length <= 1 ? (xs[0] ?? '') : `${xs.slice(0, -1).join(', ')} and ${xs.at(-1)}`)
export class RaidWatch {
  private conds = new Map<CondId, Cond>()
  private totals: Record<CondId, number> = { bleeding: 0, health: 0, poisoned: 0, maimed: 0, armour: 0, empty: 0, winded: 0 }
  private drops = 0
  private healthLog: { level: number; at: number; t: number }[] = []
  private pctLog: { pct: number; at: number; t: number }[] = []
  private lastLook = -Infinity

  private seen(id: CondId, on: boolean | null, r: Reading | undefined, now: number): void {
    const c = this.conds.get(id)
    if (on === null || !r) {
      if (c && now - c.last > LOST_MS) this.conds.delete(id)
      return
    }
    if (!on) {
      // Gone: the time up to this look counts, as it was there at the one before.
      if (c && r.at !== c.lastAt) this.totals[id] += Math.min(MAX_STEP_MS, Math.max(0, now - c.last))
      this.conds.delete(id)
      return
    }
    if (!c) {
      this.conds.set(id, { since: now, last: now, lastAt: r.at, n: 1 })
      return
    }
    if (r.at !== c.lastAt) {
      this.totals[id] += Math.min(MAX_STEP_MS, Math.max(0, now - c.last))
      c.last = now
      c.lastAt = r.at
      c.n++
    }
  }

  /** One look at your HUD. */
  feed(r: Readings, now: number): void {
    if (Object.values(r).some((x) => x && now >= this.lastLook)) this.lastLook = now
    const text = (k: string) => (typeof r[k]?.value === 'string' ? (r[k]!.value as string) : null)
    const num = (k: string) => (typeof r[k]?.value === 'number' ? (r[k]!.value as number) : null)
    const is = (k: string, on: (v: string) => boolean) => (text(k) === null ? null : on(text(k)!))
    const level = healthLevel(r.health?.value)
    this.seen('bleeding', is('bleeding', (v) => v !== 'none'), r.bleeding, now)
    this.seen('health', level === null ? null : level <= 1, r.health, now)
    this.seen('poisoned', is('poisoned', (v) => v !== 'none'), r.poisoned, now)
    this.seen('maimed', typeof r.maimed?.value === 'boolean' ? r.maimed.value : null, r.maimed, now)
    this.seen('armour', is('armour', (v) => v === 'broken'), r.armour, now)
    const loaded = num('ammoLoaded')
    this.seen('empty', loaded === null ? null : loaded === 0, r.ammoLoaded, now)
    this.seen('winded', is('energy', (v) => v === 'empty'), r.energy, now)
    // The bar's length, when it is read on this PC, says how much went and how fast; else the four steps do.
    const pct = num('healthPct')
    if (pct !== null) this.watchPct(pct, r.healthPct!, now)
    else this.watchHealth(level, r.health, now)
  }

  /** Counts your health falling two steps or more within 15 seconds (once per fall). */
  private watchHealth(level: number | null, r: Reading | undefined, now: number): void {
    if (level === null || !r || this.healthLog.at(-1)?.at === r.at) return
    this.healthLog = [...this.healthLog.filter((h) => now - h.t <= 15_000), { level, at: r.at, t: now }]
    if (Math.max(...this.healthLog.map((h) => h.level)) - level < 2) return
    this.healthLog = [{ level, at: r.at, t: now }]
    this.drops++
  }

  /** Counts a third of your health or more going within 5 seconds, leaving you at two thirds or less (once per fall). */
  private watchPct(pct: number, r: Reading, now: number): void {
    if (this.pctLog.at(-1)?.at === r.at) return
    this.pctLog = [...this.pctLog.filter((h) => now - h.t <= 5_000), { pct, at: r.at, t: now }]
    if (pct > 66 || Math.max(...this.pctLog.map((h) => h.pct)) - pct < 34) return
    this.pctLog = [{ pct, at: r.at, t: now }]
    this.drops++
  }

  /** The states going on now, seen at least twice (for the raid's replay). */
  states(): readonly CondId[] {
    return [...this.conds].filter(([, c]) => c.n >= 2).map(([id]) => id)
  }

  /** The raid in seconds and counts, and what was still going on at the last look. */
  report(): WatchReport {
    const still = (id: CondId) => {
      const c = this.conds.get(id)
      return !!c && this.lastLook - c.last <= LOST_MS && c.n >= 2
    }
    const s = (id: CondId) => Math.min(21_600, secs(this.totals[id]))
    const end = ([['bleeding', 'bleeding'], ['poisoned', 'poisoned'], ['maimed', 'maimed'], ['armour', 'no-armour'], ['empty', 'empty-gun'], ['winded', 'winded']] as const).filter(([id]) => still(id)).map(([, code]) => code)
    return { bled: s('bleeding'), poisoned: s('poisoned'), low: s('health'), broken: s('armour'), drops: Math.min(21_600, this.drops), end }
  }

  /** How long each state still going on has lasted (seconds), for the note about the end of a raid. */
  lasting(): Partial<Record<EndCode, number>> {
    const of = (id: CondId) => (this.conds.has(id) ? secs(this.conds.get(id)!.last - this.conds.get(id)!.since) : 0)
    return { bleeding: of('bleeding'), poisoned: of('poisoned'), maimed: of('maimed'), 'no-armour': of('armour'), 'empty-gun': of('empty'), winded: of('winded') }
  }
}

// --- After the raid ---------------------------------------------------------------------------------------------

const END_WORDS: Readonly<Record<EndCode, string>> = { bleeding: 'bleeding', poisoned: 'poisoned', maimed: 'maimed', 'no-armour': 'without working armour', 'empty-gun': 'holding an empty gun', winded: 'out of energy' }
const FIXES: Readonly<Record<EndCode, string>> = {
  bleeding: 'Take two dressings in, and dress the bleed before you move again.',
  poisoned: 'Take an antidote in, and shoot Bloats from a distance.',
  maimed: 'Take a brace in, and use it before the next fight.',
  'no-armour': 'Break off and repair once your armour goes, before the next fight.',
  'empty-gun': 'Reload out of sight after every shot, before you move.',
  winded: 'Keep some energy back: short blocks, and step away when the bar is low.',
}

/** What the coach saw over the raid, in a sentence or two ('' when it saw nothing worth saying). */
export function watchLine(r: WatchReport, outcome: 'extracted' | 'died', lasting: Partial<Record<EndCode, number>> = {}): string {
  const parts: string[] = []
  if (r.end.length) {
    const bits = r.end.map((c) => `${END_WORDS[c]}${(lasting[c] ?? 0) >= 10 ? ` (${spanWords(lasting[c]!)})` : ''}`)
    parts.push(`${outcome === 'died' ? 'When you died you were' : 'You got out'} ${list(bits)}.`)
  }
  const over = [r.bled >= 15 ? `bleeding for ${spanWords(r.bled)}` : '', r.low >= 15 ? `on very low health for ${spanWords(r.low)}` : '', r.poisoned >= 15 ? `poisoned for ${spanWords(r.poisoned)}` : '', r.broken >= 30 ? `without working armour for ${spanWords(r.broken)}` : ''].filter(Boolean)
  if (over.length) parts.push(`Over the raid you were ${list(over)}.`)
  if (r.drops >= 2) parts.push(`Your health dropped fast ${r.drops} times.`)
  return parts.join(' ')
}

export interface WatchPattern {
  readonly code: EndCode
  readonly n: number
  readonly of: number
  readonly text: string
  readonly fix: string
}

/** What your latest deaths have in common, from the raids the coach watched: at least 2, and 2 in every 5. Null without one. */
export function watchPattern(raids: readonly { readonly outcome: string; readonly endedAt: number; readonly watch?: WatchReport }[], last = 8): WatchPattern | null {
  const deaths = raids
    .filter((e) => e.outcome === 'died' && e.watch)
    .sort((a, b) => b.endedAt - a.endedAt)
    .slice(0, last)
  if (deaths.length < 3) return null
  const top = END_CODES.map((code) => ({ code, n: deaths.filter((e) => e.watch!.end.includes(code)).length })).sort((a, b) => b.n - a.n)[0]
  if (top.n < 2 || top.n / deaths.length < 0.4) return null
  return { ...top, of: deaths.length, text: `In ${top.n} of your last ${deaths.length} deaths the coach watched, you were ${END_WORDS[top.code]} at the end.`, fix: FIXES[top.code] }
}
