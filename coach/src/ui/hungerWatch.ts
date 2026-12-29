// HUNGER: the watcher. It feeds each reading of your own HUD to the pure parts (core/hunger/watch.ts and arrive.ts)
// and decides what to do with what they notice: start and end the raid for you, show and say one short line at a
// time, and keep a note of how the raid went. During an expedition nothing is shown or said unless live help is on
// by your choice; the note on how it went is kept, as numbers, and shown when the expedition is over.

import type { Atlas } from '../core/hunger/atlas.ts'
import { haulNote, leaveNote, placeAt, placeNote } from '../core/hunger/arrive.ts'
import type { Expedition, Outcome } from '../core/hunger/expeditionBook.ts'
import type { StashBook } from '../core/hunger/quests.ts'
import { questsReady, worthOf } from '../core/hunger/raidFlow.ts'
import type { RaidClock } from '../core/hunger/raid.ts'
import { RaidTrace, type MomentKind } from '../core/hunger/replay.ts'
import type { BarStatus } from '../core/hunger/hudBars.ts'
import { RaidSense, RaidWatch, watchLine, type Reading, type Readings, type Urgency, type WatchReport } from '../core/hunger/watch.ts'

export const TALK_LEVELS = ['Everything', 'Urgent only', 'Nothing'] as const
export type TalkLevel = (typeof TALK_LEVELS)[number]

export interface HudRow {
  readonly key: string
  readonly label: string
  readonly value: string
  readonly tone: 'ok' | 'warn' | 'bad' | ''
}

export interface WatchState {
  /** What it noticed this raid, newest first. */
  readonly notices: readonly { readonly n: number; readonly text: string; readonly urgency: Urgency; readonly at: number }[]
  /** Your HUD as last read (only when it may be shown). */
  readonly hud: readonly HudRow[]
  readonly hudAt: number | null
  /** A raid it saw start on its own (without a raid timer when live help is held). */
  readonly startedAt: number | null
  /** The raid seems over, and how it ended was not seen. */
  readonly overAt: number | null
  /** The raid it logged for you, which you can still take back. */
  readonly auto: { readonly id: string; readonly outcome: Outcome; readonly at: number } | null
  /** What it saw over the last raid. */
  readonly debrief: { readonly id: string; readonly text: string } | null
}

export const WATCH_START: WatchState = { notices: [], hud: [], hudAt: null, startedAt: null, overAt: null, auto: null, debrief: null }

export interface WatchHost {
  get(): WatchState
  set(patch: Partial<WatchState>): void
  setting(key: string): string | number | undefined
  /** Whether live help may show now. */
  live(): boolean
  say(text: string, urgent: boolean): void
  clock(): RaidClock | null
  book(): StashBook
  raids(): readonly Expedition[]
  /** Your map's places, and where you are on it (with when that was read or said). */
  atlas(): Atlas | null
  me(): { readonly x: number; readonly y: number; readonly at: number } | null
  /** The balloons you said are up on this map. */
  balloons(): readonly string[]
  /** Start the raid it saw start; end the one it saw end. */
  raidStarted(at: number): void
  raidEnded(outcome: Outcome): void
}

/** One value off the screen, as the worker reports it. */
type Value = { readonly value: string | number | boolean; readonly observedAt: number } | undefined

const HUD_KEYS = ['health', 'bleeding', 'poisoned', 'maimed', 'armour', 'energy', 'ammoLoaded', 'ammoSpare', 'extractCountdown', 'supplies'] as const
const MAX_NOTICES = 6
/** Your spot is worth using for the way out while it is this fresh. */
const FRESH_POS_MS = 90_000
/** Fewer looks than this in a raid say nothing about it. */
const MIN_LOOKS = 5

const words = (v: unknown) => String(v).replace(/_/g, ' ')

/** The readings as rows for the screen: only what was read. */
export function hudRows(r: Readings): HudRow[] {
  const rows: HudRow[] = []
  const v = (k: string) => r[k]?.value
  const health = v('health')
  const pct = v('healthPct')
  if (typeof pct === 'number') rows.push({ key: 'health', label: 'Health', value: `${pct}%`, tone: pct > 50 ? 'ok' : pct > 25 ? 'warn' : 'bad' })
  else if (health !== undefined) rows.push({ key: 'health', label: 'Health', value: words(health), tone: health === 'ok' ? 'ok' : health === 'low' ? 'warn' : 'bad' })
  const armour = v('armour')
  if (armour !== undefined) rows.push({ key: 'armour', label: 'Armour', value: words(armour), tone: armour === 'full' ? 'ok' : armour === 'broken' ? 'bad' : armour === 'damaged' ? 'warn' : '' })
  for (const [k, label] of [['bleeding', 'Bleeding'], ['poisoned', 'Poison']] as const) if (v(k) !== undefined && v(k) !== 'none') rows.push({ key: k, label, value: words(v(k)), tone: 'bad' })
  if (v('maimed') === true) rows.push({ key: 'maimed', label: 'Maim', value: 'yes', tone: 'bad' })
  const [loaded, spare] = [v('ammoLoaded'), v('ammoSpare')]
  if (loaded !== undefined) rows.push({ key: 'ammo', label: 'Shots', value: spare !== undefined ? `${loaded} loaded, ${spare} spare` : `${loaded} loaded`, tone: loaded === 0 ? 'bad' : spare === 0 ? 'warn' : '' })
  const energy = v('energy')
  if (energy !== undefined) rows.push({ key: 'energy', label: 'Energy', value: words(energy), tone: energy === 'empty' ? 'bad' : energy === 'low' ? 'warn' : 'ok' })
  if (v('extractCountdown') !== undefined) rows.push({ key: 'balloon', label: 'Balloon', value: `${Math.round(Number(v('extractCountdown')))} s`, tone: 'warn' })
  return rows
}

export class HungerWatch {
  private readonly host: WatchHost
  private readonly sense = new RaidSense()
  private watch: RaidWatch | null = null
  private trace: RaidTrace | null = null
  private states = new Set<string>()
  private looks = 0
  private lastLook = 0
  private n = 0
  /** Said once a raid: places reached, time to leave, the haul, quests ready. */
  private placesSaid = new Set<string>()
  private readyBefore = new Set<string>()
  private handIn = new Set<string>()
  private haulSaid = false
  private leaveSaid: 'soon' | 'now' | null = null
  private lastInfoAt = 0

  constructor(host: WatchHost) {
    this.host = host
  }

  handsFree(): boolean {
    return this.host.setting('handsFree') !== 'Off'
  }

  talk(): TalkLevel {
    const v = this.host.setting('watchTalk')
    return TALK_LEVELS.find((t) => t === v) ?? 'Everything'
  }

  /** A raid is on, by the screen or by your word. */
  running(): boolean {
    return this.sense.running
  }

  private begin(at = Date.now()): void {
    this.watch = new RaidWatch()
    this.trace = new RaidTrace(at)
    this.states.clear()
    this.looks = 0
    this.placesSaid.clear()
    this.readyBefore = new Set(questsReady(this.host.book()).map((q) => q.id))
    this.haulSaid = false
    this.leaveSaid = null
    this.host.set({ notices: [], overAt: null, auto: null, hud: [], hudAt: null })
  }

  /** You started the raid timer (or it was started here). */
  told(): void {
    if (!this.sense.running) this.sense.told(true, Date.now())
    this.begin(this.sense.since ?? Date.now())
  }

  /** Something for the raid's replay: an item, a place, a gun, a kill. Kept, and shown after the raid. */
  mark(k: MomentKind, what?: string): void {
    this.trace?.mark(k, Date.now(), what)
  }

  /** The raid is being logged: what was seen over it (null when it was hardly watched). */
  close(outcome: Outcome): { readonly report: WatchReport; readonly text: string; readonly trace: RaidTrace | null } | null {
    const w = this.watch
    const trace = this.trace
    this.trace = null
    const enough = this.looks >= MIN_LOOKS
    this.watch = null
    this.sense.told(false, Date.now())
    this.host.set({ hud: [], hudAt: null, startedAt: null, overAt: null })
    if (!w || !enough) return null
    const report = w.report()
    return { report, text: watchLine(report, outcome, w.lasting()), trace }
  }

  /** Capture stopped, or another game: nothing is known from here. A raid under way is not logged. */
  reset(): void {
    this.watch = null
    this.trace = null
    this.sense.told(false, Date.now())
    this.host.set({ ...WATCH_START, debrief: this.host.get().debrief })
  }

  private note(text: string, urgency: Urgency, inChateau = false): void {
    const at = Date.now()
    if (!inChateau && !this.host.live()) return
    this.host.set({ notices: [{ n: ++this.n, text, urgency, at }, ...this.host.get().notices].slice(0, MAX_NOTICES) })
    const talk = this.talk()
    if (talk === 'Nothing' || (talk === 'Urgent only' && urgency !== 'urgent')) return
    if (urgency === 'info') this.lastInfoAt = at
    this.host.say(text, urgency === 'urgent')
  }

  /** The readings on screen now: the raid's start and end first, then your own state in it. */
  look(values: Readonly<Record<string, Value>>, mapOpen: boolean, bars: BarStatus | null = null): void {
    const now = Date.now()
    const read = (k: string): Reading | null => (values[k] ? { value: values[k]!.value, at: values[k]!.observedAt } : null)
    const view = values.inventoryView?.value
    const phase = read('phase')
    const e = this.sense.feed({ phase, outcome: typeof values.visibleOutcome?.value === 'string' ? values.visibleOutcome.value : null, mapOpen, hub: view === 'stash' || view === 'trader' }, now)
    if (e?.type === 'start') {
      this.begin(e.at)
      if (this.handsFree()) {
        this.host.set({ startedAt: e.at })
        this.host.raidStarted(e.at)
      }
    } else if (e?.type === 'end') {
      if (this.handsFree()) return this.host.raidEnded(e.outcome)
      this.host.set({ overAt: now })
    } else if (e?.type === 'over') this.host.set({ overAt: now, hud: [], hudAt: null })
    if (!this.sense.running || !this.watch) return
    const hud: Partial<Record<string, Reading>> = {}
    for (const k of HUD_KEYS) {
      const r = read(k)
      if (r) hud[k] = r
    }
    if (bars?.showing && bars.pct !== null) hud.healthPct = { value: bars.pct, at: bars.at }
    const newest = Math.max(0, ...Object.values(hud).map((r) => r!.at))
    if (newest > this.lastLook) {
      this.lastLook = newest
      this.looks++
    }
    this.watch.feed(hud, now)
    this.follow(hud, now)
    if (this.host.live()) this.host.set({ hud: hudRows(hud), hudAt: Object.keys(hud).length ? now : this.host.get().hudAt })
    else if (this.host.get().hud.length) this.host.set({ hud: [], hudAt: null })
  }

  /** The readings into the raid's replay (kept as numbers; shown when the raid is over). */
  private follow(hud: Readings, now: number): void {
    const t = this.trace
    if (!t || !this.watch) return
    if (typeof hud.healthPct?.value === 'number') t.pct(hud.healthPct.value, now)
    else if (typeof hud.health?.value === 'string') t.step(hud.health.value, now)
    const on = new Set<string>(this.watch.states())
    for (const [id, k] of [['bleeding', 'bleeding'], ['poisoned', 'poisoned'], ['maimed', 'maimed'], ['armour', 'armour'], ['empty', 'empty']] as const) if (on.has(id) && !this.states.has(id)) t.mark(k, now)
    if (hud.extractCountdown && !this.states.has('balloon')) t.mark('balloon', now)
    this.states = new Set([...on, ...(hud.extractCountdown ? ['balloon'] : [])])
  }

  /** You were put on the map: what is worth knowing about the place, once a raid each. */
  placed(): void {
    if ((!this.sense.running && !this.host.clock()) || !this.host.live()) return
    const [atlas, me] = [this.host.atlas(), this.host.me()]
    if (!atlas || !me) return
    this.leaving()
    const at = placeAt(atlas, me)
    if (at) this.mark('place', at.n)
    if (!at || this.placesSaid.has(at.n) || Date.now() - this.lastInfoAt < 6000) return
    this.placesSaid.add(at.n)
    const p = placeNote(atlas, at, this.host.book(), this.host.raids())
    if (p) this.note(p.text, 'info')
  }

  /** Every so often, and when you move: whether it is time to leave. */
  leaving(): void {
    const clock = this.host.clock()
    if (!clock || this.leaveSaid === 'now' || !this.host.live()) return
    const [atlas, me] = [this.host.atlas(), this.host.me()]
    const now = Date.now()
    if (!atlas || !me || now - me.at > FRESH_POS_MS) return
    const l = leaveNote(atlas, me, (clock.endsAt - now) / 60_000, this.host.balloons())
    if (!l || l.level === this.leaveSaid) return
    this.leaveSaid = l.level
    this.note(l.text, 'urgent')
  }

  /** Your stash was just counted: quests it now holds everything for, once each. */
  counted(): void {
    const ready = questsReady(this.host.book())
    const fresh = ready.filter((q) => !this.handIn.has(q.id))
    this.handIn = new Set(ready.map((q) => q.id))
    if (!fresh.length) return
    const names = fresh.slice(0, 3).map((q) => q.name)
    this.note(`Your stash has everything for ${names.length > 1 ? `${names.slice(0, -1).join(', ')} and ${names.at(-1)}` : names[0]}${fresh.length > 3 ? ` and ${fresh.length - 3} more` : ''}. Hand it in before you go.`, 'info', true)
  }

  /** Something went into this raid's haul: a quest that now has all it needs, or a haul worth getting out with. */
  gained(): void {
    if ((!this.sense.running && !this.host.clock()) || !this.host.live()) return
    const book = this.host.book()
    const ready = questsReady(book)
    const fresh = ready.filter((q) => !this.readyBefore.has(q.id))
    for (const q of ready) this.readyBefore.add(q.id)
    if (fresh.length) return this.note(`That is everything for ${fresh[0].name}. Get out with it.`, 'info')
    if (this.haulSaid) return
    const h = haulNote(worthOf(book.haul).copper, this.host.raids())
    if (!h) return
    this.haulSaid = true
    this.note(h, 'info')
  }
}
