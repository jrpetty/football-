// "Train it": the three things the player can teach the app, and what the app does with them.
//  1. Places: what the game view looks like at spots on the map (numbers, never pictures), learnt while you play
//     from your own marker on the in-game map, or taught by clicking the map. A view seen again places YOU.
//  2. Map notes: what you and your squad noticed, put on the map by hand.
//  3. Sound: the game's sound heard on this PC, in memory (shots, explosions, a taught sound), with no direction.
// Everything that comes from the screen or the sound during a raid goes through the host's live rule: shown or
// said now only when live help is allowed, else kept for when the raid ends.

import { addScenes, EMPTY_SCENES, isSceneBook, matchScene, sceneCoverage, sceneIndex, SceneLearner, scenePrintOf, SceneTracker, type SceneBook, type SceneIndex, type SceneMatch } from '../core/hunger/scenePrint.ts'
import { addNote, clearNotes, EMPTY_TRAIN, isTrainBook, mergeNotes, notesCode, removeNote, type MapNote, type NoteKind, type TrainBook } from '../core/hunger/trainBook.ts'
import { countSound, dropRef, FAR_OVER_M, framesText, myShot, NEAR_UNDER_M, NO_SOUNDS, notAShot, shotWas, SoundEngine, soundSaid, trimSteps, uncountSound, wasNear, type Nearness, type SoundCounts, type SoundEvent, type SoundTemplate } from '../core/sound/detector.ts'
import { addClip, clipSamples, CLIP_RATE, EMPTY_SOUNDS, isSoundBook, MAX_CLIPS, MAX_TEMPLATES, removeClip, type SoundBook } from '../core/sound/soundBook.ts'
import { smallRgba } from './liveMap.ts'

export interface HeardRow {
  readonly n: number
  readonly kind: SoundEvent['kind']
  readonly at: number
  readonly near: Nearness
  readonly level: number
  readonly conf: number
  readonly yours: boolean
  readonly name?: string
  readonly shots?: number
}

export interface TrainState {
  readonly scenes: SceneBook
  /** The last look at the game view: where it seemed to be (on the map's surface), and whether that was sure. */
  readonly sceneSeen: { readonly map: string; readonly x: number; readonly y: number; readonly space: 'a' | 'p'; readonly r: number; readonly agree: number; readonly score: number; readonly at: number; readonly placed: boolean; readonly held: boolean; readonly why: string } | null
  readonly sceneNote: string | null
  readonly train: TrainBook
  readonly sounds: SoundBook
  readonly listening: boolean
  readonly soundNote: string | null
  /** What was heard lately (newest first; held back during a raid unless live help is allowed). */
  readonly heard: readonly HeardRow[]
  readonly raidSounds: SoundCounts
}

export const TRAIN_START: TrainState = { scenes: EMPTY_SCENES, sceneSeen: null, sceneNote: null, train: EMPTY_TRAIN, sounds: EMPTY_SOUNDS, listening: false, soundNote: null, heard: [], raidSounds: NO_SOUNDS }

export interface TrainHost {
  get(): TrainState
  set(patch: Partial<TrainState>): void
  loadDoc(kind: 'scenes' | 'train' | 'sounds'): Promise<unknown>
  saveDoc(kind: 'scenes' | 'train' | 'sounds', doc: unknown): Promise<boolean>
  ctx(key: string): string | number | undefined
  setCtx(key: string, value: string | number): void
  map(): string
  /** Atlas fractions when the map is lined up with the atlas ('a'), else fractions of the map picture ('p'); and the width in metres. */
  space(map: string): { s: 'a' | 'p'; widthM: number }
  /** A point on the map as shown (the surface) → as kept, and back. Null when it cannot be shown. */
  keep(map: string, p: { x: number; y: number }): { x: number; y: number; s: 'a' | 'p' } | null
  show(map: string, p: { x: number; y: number; s: 'a' | 'p' }): { x: number; y: number } | null
  frame(maxW: number): Promise<ArrayBuffer | null>
  capturing(): boolean
  /** In an expedition with live help not chosen: what comes from the game (the view, its sound) waits for the end. */
  held(): boolean
  inRaid(): boolean
  /** Place the player (live when allowed, else held until the raid ends). True when shown now. */
  place(map: string, p: { x: number; y: number; s: 'a' | 'p' }, r: number): boolean
  say(text: string, key: string): void
  /** The last balloon was heard: the raid clock goes to ten minutes left. */
  lastBalloon(): void
  armSound(): Promise<{ ok: boolean; error?: string }>
}

const SAVE_MS = 4000

export class TrainHub {
  private readonly host: TrainHost
  private learner = new SceneLearner()
  private tracker = new SceneTracker()
  private index: SceneIndex | null = null
  private indexOf: SceneBook | null = null
  private mapSeenAt = 0
  private busy = false
  private timer: ReturnType<typeof setInterval> | null = null
  private saveTimers = new Map<string, ReturnType<typeof setTimeout>>()

  constructor(host: TrainHost) {
    this.host = host
  }

  async load(): Promise<void> {
    const [sc, tr, so] = await Promise.all([this.host.loadDoc('scenes').catch(() => null), this.host.loadDoc('train').catch(() => null), this.host.loadDoc('sounds').catch(() => null)])
    this.host.set({ scenes: isSceneBook(sc) ? sc : EMPTY_SCENES, train: isTrainBook(tr) ? tr : EMPTY_TRAIN, sounds: isSoundBook(so) ? so : EMPTY_SOUNDS })
    this.engine?.setTemplates(this.host.get().sounds.templates)
  }

  private save(kind: 'scenes' | 'train' | 'sounds', now = false): void {
    const old = this.saveTimers.get(kind)
    if (old) clearTimeout(old)
    const go = () => {
      this.saveTimers.delete(kind)
      const s = this.host.get()
      void this.host.saveDoc(kind, kind === 'scenes' ? s.scenes : kind === 'train' ? s.train : s.sounds).catch(() => false)
    }
    if (now) go()
    else this.saveTimers.set(kind, setTimeout(go, SAVE_MS))
  }

  // --- Places -----------------------------------------------------------------------------------

  /** Learn places while you play (off until you turn it on). */
  learnOn(): boolean {
    return this.host.ctx('learnPlaces') === 1
  }

  setLearn(on: boolean): void {
    this.host.setCtx('learnPlaces', on ? 1 : 0)
    if (!on) this.learner.reset()
  }

  /** Place me from the game view when it is recognised (on unless turned off; needs learnt views). */
  seeOn(): boolean {
    return this.host.ctx('seePlaces') !== 0
  }

  setSee(on: boolean): void {
    this.host.setCtx('seePlaces', on ? 1 : 0)
    if (!on) (this.tracker.reset(), this.host.set({ sceneSeen: null }))
  }

  start(): void {
    this.stop()
    this.timer = setInterval(() => void this.tick(), 2500)
  }

  stop(): void {
    if (this.timer) clearInterval(this.timer)
    this.timer = null
    this.learner.reset()
    this.tracker.reset()
  }

  /** The in-game map is on screen now (so the frame is not a game view). */
  sawMap(at = Date.now()): void {
    this.mapSeenAt = at
  }

  /** Your marker was read off the in-game map: where you are, for sure. Views around that moment are learnt. */
  onFix(map: string, kept: { x: number; y: number; s: 'a' | 'p' }, at = Date.now()): void {
    this.mapSeenAt = at
    this.tracker.known(kept.x, kept.y, at)
    if (!this.learnOn()) return
    const sp = this.host.space(map)
    if (sp.s !== kept.s) return
    this.take(this.learner.fix({ map, x: kept.x, y: kept.y, s: kept.s, at }, sp.widthM), sp.widthM)
  }

  /** Where the raid starts, told by you: the tracker starts from there, and with learning on the view there is learnt. */
  onSpawn(map: string, kept: { x: number; y: number; s: 'a' | 'p' }, at = Date.now()): void {
    this.tracker.known(kept.x, kept.y, at)
    if (!this.learnOn()) return
    const sp = this.host.space(map)
    if (sp.s !== kept.s) return
    this.take(this.learner.fix({ map, x: kept.x, y: kept.y, s: kept.s, at }, sp.widthM), sp.widthM)
  }

  private take(add: ReturnType<SceneLearner['fix']>, widthM: number): number {
    if (!add.length) return 0
    const r = addScenes(this.host.get().scenes, add, widthM)
    if (r.added || r.common || r.updated) {
      this.host.set({ scenes: r.book, sceneNote: r.added ? `Learnt ${r.added} view${r.added === 1 ? '' : 's'} of where you are.` : this.host.get().sceneNote })
      this.save('scenes')
    }
    return r.added
  }

  private indexFor(map: string): SceneIndex {
    const book = this.host.get().scenes
    const sp = this.host.space(map)
    if (!this.index || this.indexOf !== book || this.index.map !== map || this.index.space !== sp.s || this.index.widthM !== sp.widthM) {
      this.index = sceneIndex(book, map, sp.s, sp.widthM)
      this.indexOf = book
    }
    return this.index
  }

  /** One look at the game view: learn from it (when on), and place you when it is recognised. */
  async tick(now = Date.now()): Promise<void> {
    if (this.busy || !this.host.capturing()) return
    const learn = this.learnOn()
    const map = this.host.map()
    const see = this.seeOn() && this.host.get().scenes.scenes.some((s) => s.map === map)
    if (!learn && !see) return
    // The in-game map was just on screen: that frame is the map, not the world.
    if (now - this.mapSeenAt < 4500) return
    this.busy = true
    try {
      const jpeg = await this.host.frame(640)
      if (!jpeg) return
      const rgba = await smallRgba(jpeg, 480)
      const print = rgba ? scenePrintOf(rgba) : null
      if (!print) return
      await this.seen(print.v, map, now, learn, see)
    } finally {
      this.busy = false
    }
  }

  /** A game view's print, now (the tick, and the tests). */
  async seen(v: Uint8Array, map: string, now: number, learn = this.learnOn(), see = this.seeOn()): Promise<void> {
    const sp = this.host.space(map)
    if (learn) this.take(this.learner.view(v, now), sp.widthM)
    if (!see) return
    const idx = this.indexFor(map)
    const m = matchScene(v, idx)
    const placed = this.tracker.push(m, now, idx.widthM)
    if (placed) {
      const live = this.host.place(map, { x: placed.x, y: placed.y, s: idx.space }, placed.r)
      this.host.set({ sceneSeen: { map, x: placed.x, y: placed.y, space: idx.space, r: placed.r, agree: placed.agree, score: m?.score ?? 0, at: now, placed: true, held: !live, why: live ? `Recognised where you are from the view (within about ${placed.r} m).` : 'Recognised where you are; it shows when the expedition ends (Coach settings: live is your choice).' } })
    } else if (m && !this.host.held()) {
      const old = this.host.get().sceneSeen
      // A guess is only shown in the trainer, and never replaces a placing from the last 20 s.
      if (!old?.placed || now - old.at > 20_000) this.host.set({ sceneSeen: { map, x: m.x, y: m.y, space: idx.space, r: m.r, agree: m.agree, score: m.score, at: now, placed: false, held: false, why: m.sure ? 'Looks familiar: one more look to be sure.' : m.why } })
    }
  }

  private async printOf(picture?: Blob | null): Promise<Uint8Array | string> {
    const src = picture ?? (this.host.capturing() ? await this.host.frame(640) : null)
    if (!src) return 'Start capture with the game on screen first, or use a screenshot.'
    const rgba = await smallRgba(src, 480)
    if (!rgba) return 'That picture could not be read.'
    const p = scenePrintOf(rgba)
    return p ? p.v : 'That view is too dark or flat to tell places apart (a loading screen?).'
  }

  /** Teach: "this view (now, or this screenshot) is here" (a point on the map as shown). */
  async teach(map: string, at: { x: number; y: number }, picture?: Blob | null): Promise<{ ok: boolean; text: string }> {
    const kept = this.host.keep(map, at)
    if (!kept) return { ok: false, text: 'That map has no picture to click on yet.' }
    const v = await this.printOf(picture)
    if (typeof v === 'string') return { ok: false, text: v }
    const sp = this.host.space(map)
    const added = this.take([{ v, fix: { map, x: kept.x, y: kept.y, s: kept.s, at: Date.now() }, r: 12, src: 'taught' }], sp.widthM)
    this.save('scenes', true)
    return { ok: true, text: added ? 'Learnt this view here. A few more from the same spot, facing other ways, make it surer.' : 'It already knows this view from here.' }
  }

  /** "Where is this?": what the library makes of a view (now, or a screenshot). Nothing is placed. */
  async whereIs(map: string, picture?: Blob | null): Promise<{ ok: boolean; text: string; match?: SceneMatch; at?: { x: number; y: number } | null; top?: { x: number; y: number; score: number }[] }> {
    if (this.host.held()) return { ok: false, text: 'In an expedition: it says where a view is when the expedition ends (Coach settings: live is your choice).' }
    const v = await this.printOf(picture)
    if (typeof v === 'string') return { ok: false, text: v }
    const idx = this.indexFor(map)
    if (!idx.rows.length) return { ok: false, text: 'Nothing learnt on this map yet.' }
    const m = matchScene(v, idx)
    if (!m) return { ok: true, text: 'This does not look like anywhere it has learnt.' }
    const show = (p: { x: number; y: number }) => this.host.show(map, { ...p, s: idx.space })
    const top = m.top.map((t) => ({ p: show(t), score: t.score })).filter((t): t is { p: { x: number; y: number }; score: number } => !!t.p).map((t) => ({ ...t.p, score: t.score }))
    return { ok: true, match: m, at: show(m), top, text: `${m.sure ? `Sure: within about ${m.r} m of the ring.` : `Not sure. ${m.why}`} Best likeness ${Math.round(m.score * 100)}%.` }
  }

  /** Learnt views on a map, as points on the map as shown. */
  sceneDots(map: string): { x: number; y: number; src: string; common: boolean }[] {
    const out: { x: number; y: number; src: string; common: boolean }[] = []
    for (const s of this.host.get().scenes.scenes) {
      if (s.map !== map) continue
      const p = this.host.show(map, s)
      if (p) out.push({ ...p, src: s.src, common: !!s.common })
    }
    return out
  }

  coverage(map: string) {
    return sceneCoverage(this.host.get().scenes, map)
  }

  /** Forget learnt views: all, one map's, or those within `metres` of a point on the map as shown. */
  forgetScenes(map: string | null, near?: { x: number; y: number }, metres = 60): number {
    const book = this.host.get().scenes
    let keep = book.scenes
    if (map && near) {
      const k = this.host.keep(map, near)
      const sp = this.host.space(map)
      if (!k) return 0
      keep = book.scenes.filter((s) => s.map !== map || s.s !== k.s || Math.hypot(s.x - k.x, s.y - k.y) * sp.widthM > metres)
    } else keep = map ? book.scenes.filter((s) => s.map !== map) : []
    const n = book.scenes.length - keep.length
    if (n) {
      this.host.set({ scenes: { version: 1, scenes: keep }, sceneSeen: null })
      this.save('scenes', true)
    }
    return n
  }

  // --- Map notes --------------------------------------------------------------------------------

  addNote(map: string, at: { x: number; y: number }, kind: NoteKind, text = ''): { ok: boolean; text: string } {
    const kept = this.host.keep(map, at)
    if (!kept) return { ok: false, text: 'That map has no picture to click on yet.' }
    const r = addNote(this.host.get().train, { map, ...kept, kind, ...(text.trim() ? { text } : {}) }, this.host.space(map).widthM, Date.now())
    this.host.set({ train: r.book })
    this.save('train', true)
    return { ok: true, text: r.merged ? `Noted again: ${r.note.n} times there now.` : 'Noted.' }
  }

  removeNote(id: string): void {
    this.host.set({ train: removeNote(this.host.get().train, id) })
    this.save('train', true)
  }

  clearNotes(map: string | null): void {
    this.host.set({ train: clearNotes(this.host.get().train, map) })
    this.save('train', true)
  }

  notes(map: string): { note: MapNote; at: { x: number; y: number } | null }[] {
    return this.host.get().train.notes.filter((n) => n.map === map).map((note) => ({ note, at: this.host.show(map, note) }))
  }

  notesCode(map: string): string | null {
    return notesCode(this.host.get().train, map)
  }

  useNotesCode(code: string): string {
    const r = mergeNotes(this.host.get().train, code, (m) => this.host.space(m).widthM, Date.now())
    if (!r) return 'That is not a notes code. They start with HN1.'
    this.host.set({ train: r.book })
    this.save('train', true)
    return `Added ${r.added} note${r.added === 1 ? '' : 's'}${r.merged ? `, and ${r.merged} counted up` : ''} on ${r.map.replace(/-/g, ' ')}.`
  }

  // --- Sound ------------------------------------------------------------------------------------

  private engine: SoundEngine | null = null
  private stream: MediaStream | null = null
  private audio: AudioContext | null = null
  private node: ScriptProcessorNode | null = null
  private ring: Float32Array | null = null
  private ringAt = 0
  private ringRate = 48000
  // Each event keeps the number it was given (rows on the panel are told about by number).
  private events: { n: number; e: SoundEvent; counted: boolean }[] = []
  private eventNo = 0
  private lastSaid = 0
  private waiting = 0
  private starting = false
  /** Not listened to until then: a clip being played back is not the game. */
  private deafUntil = 0
  /** The level now (dB below full scale), for the meter; read by the panel on a timer. */
  level = -100

  soundOn(): boolean {
    return this.host.ctx('gameSound') === 1
  }

  setSoundOn(on: boolean): void {
    this.host.setCtx('gameSound', on ? 1 : 0)
    if (!on) this.stopListening()
  }

  /** Start hearing the PC's sound output (Windows). The picture that comes with the request is dropped at once. */
  async listen(): Promise<string> {
    if (!this.soundOn()) return 'Game sound is switched off.'
    if (this.stream || this.starting) return 'Already listening.'
    this.starting = true
    try {
      return await this.open()
    } finally {
      this.starting = false
    }
  }

  private async open(): Promise<string> {
    const armed = await this.host.armSound().catch((e: unknown) => ({ ok: false, error: String(e) }))
    if (!armed.ok) {
      this.host.set({ soundNote: armed.error ?? 'Game sound could not start.' })
      return armed.error ?? 'Game sound could not start.'
    }
    try {
      const stream = await navigator.mediaDevices.getDisplayMedia({ video: true, audio: true })
      for (const t of stream.getVideoTracks()) (t.stop(), stream.removeTrack(t))
      // Switched off (or the game changed) while the request was open: nothing is listened to.
      if (!this.soundOn()) {
        for (const t of stream.getTracks()) t.stop()
        return 'Game sound is switched off.'
      }
      if (!stream.getAudioTracks().length) {
        for (const t of stream.getTracks()) t.stop()
        throw new Error('no sound came with it')
      }
      const audio = new AudioContext()
      const src = audio.createMediaStreamSource(stream)
      const node = audio.createScriptProcessor(4096, 2, 1)
      // Nothing is played back: the node's output stays silent.
      const mute = audio.createGain()
      mute.gain.value = 0
      src.connect(node)
      node.connect(mute)
      mute.connect(audio.destination)
      node.onaudioprocess = (ev) => {
        const a = ev.inputBuffer.getChannelData(0)
        const b = ev.inputBuffer.numberOfChannels > 1 ? ev.inputBuffer.getChannelData(1) : a
        const mono = new Float32Array(a.length)
        for (let i = 0; i < a.length; i++) mono[i] = (a[i]! + b[i]!) / 2
        this.feed(mono, audio.sampleRate, Date.now())
      }
      stream.getAudioTracks()[0]!.addEventListener('ended', () => this.stopListening())
      this.stream = stream
      this.audio = audio
      this.node = node
      this.host.set({ listening: true, soundNote: 'Listening to the game sound on this PC. Nothing is recorded.' })
      return 'Listening.'
    } catch (e) {
      const text = `Game sound could not start: ${e instanceof Error ? e.message : String(e)}.`
      this.host.set({ listening: false, soundNote: text })
      return text
    }
  }

  stopListening(): void {
    if (this.node) this.node.onaudioprocess = null
    for (const t of this.stream?.getTracks() ?? []) t.stop()
    void this.audio?.close().catch(() => undefined)
    this.stream = null
    this.audio = null
    this.node = null
    this.engine = null
    this.ring = null
    this.level = -100
    if (this.host.get().listening) this.host.set({ listening: false, soundNote: 'Stopped listening.' })
  }

  /** Samples in (mono), from the capture or a test. */
  feed(samples: Float32Array, rate: number, endAt: number): void {
    if (!this.engine || this.engine.rate !== rate) {
      const s = this.host.get().sounds
      this.engine = new SoundEngine(rate, s.tuning, s.templates)
      this.ring = new Float32Array(Math.round(rate * 4.2))
      this.ringAt = 0
      this.ringRate = rate
    }
    // The last four seconds, in memory, so that "Save the last 4 s" and "Teach this sound" have something to take.
    const ring = this.ring!
    for (let i = 0; i < samples.length; i++) {
      ring[this.ringAt] = samples[i]!
      this.ringAt = (this.ringAt + 1) % ring.length
    }
    if (endAt < this.deafUntil) return
    const got = this.engine.push(samples, endAt)
    this.level = this.engine.level
    for (const e of got) this.heardOne(e)
  }

  private heardOne(e: SoundEvent): void {
    const live = !this.host.held()
    const inRaid = this.host.inRaid()
    if (inRaid) this.host.set({ raidSounds: countSound(this.host.get().raidSounds, e) })
    this.events = [{ n: ++this.eventNo, e, counted: inRaid }, ...this.events].slice(0, 30)
    if (!live) {
      // Kept for the end of the raid: counted above, nothing shown or said now.
      this.waiting++
      return
    }
    this.waiting = 0
    this.showHeard()
    if (e.kind === 'heard') {
      const t = this.host.get().sounds.templates.find((x) => x.id === e.id)
      if (t?.does === 'balloon' && inRaid) {
        this.host.lastBalloon()
        return
      }
    }
    const said = soundSaid(e)
    const now = e.at
    // A line at most every 8 s for single shots; a fight or a taught sound is said at once.
    if (said && (e.kind !== 'shot' || now - this.lastSaid > 8000) && (e.kind !== 'shot' || e.conf >= 0.5)) {
      this.lastSaid = now
      this.host.say(said, `sound-${e.kind}`)
    }
  }

  private showHeard(): void {
    this.host.set({ heard: this.events.slice(0, 12).map(({ n, e }) => ({ n, kind: e.kind, at: e.at, near: e.near, level: e.level, conf: e.conf, yours: !!e.yours, ...(e.name ? { name: e.name } : {}), ...(e.shots ? { shots: e.shots } : {}) })) })
  }

  /** The raid ended (or live help came on): what was held back can show. */
  release(): void {
    if (this.waiting) {
      this.waiting = 0
      this.showHeard()
    }
  }

  /** Called on a timer: what was held shows as soon as nothing holds it. */
  sync(): void {
    if (this.waiting && !this.host.held()) this.release()
  }

  raidStarted(): void {
    this.host.set({ raidSounds: NO_SOUNDS })
    this.waiting = 0
    for (const x of this.events) x.counted = false
  }

  private eventNumbered(n: number): SoundEvent | null {
    return this.events.find((x) => x.n === n)?.e ?? null
  }

  /** The row's event as you told it, with this raid's count kept in step. */
  private retell(e: SoundEvent, to: SoundEvent): void {
    const row = this.events.find((x) => x.e === e)
    if (!row) return
    if (row.counted) this.host.set({ raidSounds: countSound(uncountSound(this.host.get().raidSounds, e), to) })
    row.e = to
  }

  /** Tell it about something it heard: not a shot, my own gun, or how near it really was. */
  tell(n: number, what: 'not' | 'mine' | Nearness): string {
    const e = this.eventNumbered(n)
    if (!e) return 'That one is too old to change.'
    const s = this.host.get().sounds
    const tuning = what === 'not' ? notAShot(s.tuning, e) : what === 'mine' ? myShot(s.tuning, e) : wasNear(s.tuning, e, what)
    this.host.set({ sounds: { ...s, tuning } })
    if (this.engine) this.engine.tuning = tuning
    this.save('sounds', true)
    const shown = !this.host.held()
    if (what === 'not') {
      const row = this.events.find((x) => x.e === e)
      if (row?.counted) this.host.set({ raidSounds: uncountSound(this.host.get().raidSounds, e) })
      this.events = this.events.filter((x) => x.e !== e)
      if (shown) this.showHeard()
      return 'Noted: sounds like that are left out from now on.'
    }
    // The row says what you told it, and this raid's count follows.
    this.retell(e, what === 'mine' ? { ...e, yours: true } : { ...e, near: what })
    if (shown) this.showHeard()
    return what === 'mine' ? 'Learnt your own shot: it is the yardstick for "near", and it is not counted as someone else\'s.' : `Noted: sounds like that count as ${what}.`
  }

  private lastSeconds(ms: number): Float32Array | null {
    const ring = this.ring
    if (!ring) return null
    const n = Math.min(ring.length, Math.round((this.ringRate * ms) / 1000))
    const out = new Float32Array(n)
    for (let i = 0; i < n; i++) out[i] = ring[(this.ringAt - n + i + ring.length * 2) % ring.length]!
    return out
  }

  /** Teach a sound from the last four seconds (the last-balloon call, or any sound to be told about). Kept as numbers. */
  teachSound(name: string, does: 'balloon' | 'note'): string {
    if (!this.engine) return 'Start listening first, then press this just after the sound plays.'
    const s = this.host.get().sounds
    if (s.templates.length >= MAX_TEMPLATES && !s.templates.some((t) => t.does === does && does === 'balloon')) return `It can keep ${MAX_TEMPLATES} taught sounds: forget one first.`
    const steps = trimSteps(this.engine.recent(4000))
    if (steps.length < 6) return 'It did not hear a clear sound in the last four seconds. Press it right after the sound.'
    const clean = name.replace(/[\u0000-\u001f<>]/g, ' ').trim().slice(0, 40) || (does === 'balloon' ? 'Last balloon' : 'Sound')
    const t: SoundTemplate = { id: does === 'balloon' ? 'balloon' : `t${Date.now().toString(36)}`, name: clean, does, frames: framesText(steps), steps: steps.length }
    const templates = [...s.templates.filter((x) => x.id !== t.id), t]
    this.host.set({ sounds: { ...s, templates } })
    this.engine.setTemplates(templates)
    this.save('sounds', true)
    return `Learnt "${clean}" (${(steps.length * 0.05).toFixed(1)} s). ${does === 'balloon' ? 'When it plays in a raid, the clock goes to ten minutes.' : 'It will tell you when it hears it.'}`
  }

  forgetSound(id: string): void {
    const s = this.host.get().sounds
    const templates = s.templates.filter((t) => t.id !== id)
    this.host.set({ sounds: { ...s, templates } })
    this.engine?.setTemplates(templates)
    this.save('sounds', true)
  }

  /** Save the last four seconds as a clip for the sound trainer. The only audio ever kept; it may hold voices. */
  /** "That shot was about 300 m": kept as a reference for where near, mid and far begin. */
  tellDistance(n: number, metres: number): string {
    const e = this.eventNumbered(n)
    if (!e || (e.kind !== 'shot' && e.kind !== 'explosion')) return 'Pick a shot it heard in the last little while.'
    const s = this.host.get().sounds
    const tuning = shotWas(s.tuning, e, metres)
    if (!tuning) return 'Give a distance between 5 and 3000 metres.'
    this.host.set({ sounds: { ...s, tuning } })
    if (this.engine) this.engine.tuning = tuning
    this.save('sounds', true)
    const k = tuning.refs?.length ?? 0
    return `Kept as a reference at ${Math.round(metres)} m (${k} so far). Near is under ${NEAR_UNDER_M} m, far is over ${FAR_OVER_M} m.`
  }

  /** The newest shot heard, for "that shot was 300 metres". */
  latestShot(now = Date.now(), withinMs = 30_000, o: { explosions?: boolean; yours?: boolean } = {}): number | null {
    const row = this.events.find(({ e }) => (e.kind === 'shot' || (o.explosions !== false && e.kind === 'explosion')) && (o.yours || !e.yours))
    return !row || now - row.e.at > withinMs ? null : row.n
  }

  dropRef(i: number): void {
    const s = this.host.get().sounds
    const tuning = dropRef(s.tuning, i)
    this.host.set({ sounds: { ...s, tuning } })
    if (this.engine) this.engine.tuning = tuning
    this.save('sounds', true)
  }

  saveClip(label: string, metres?: number): string {
    const last = this.lastSeconds(4000)
    if (!last) return 'Start listening first.'
    const s = this.host.get().sounds
    if (s.clips.length >= MAX_CLIPS) return `The trainer keeps ${MAX_CLIPS} clips: delete one first.`
    const next = addClip(s, last, this.ringRate, label, Date.now(), metres)
    if (!next) return 'Nothing to save yet.'
    this.host.set({ sounds: next })
    this.save('sounds', true)
    return 'Saved the last four seconds as a clip on this PC.'
  }

  removeClip(id: string): void {
    this.host.set({ sounds: removeClip(this.host.get().sounds, id) })
    this.save('sounds', true)
  }

  private player: AudioContext | null = null
  playClip(id: string): void {
    const c = this.host.get().sounds.clips.find((x) => x.id === id)
    const data = c ? clipSamples(c.u) : null
    if (!data || typeof AudioContext === 'undefined') return
    this.player ??= new AudioContext()
    const buf = this.player.createBuffer(1, data.length, CLIP_RATE)
    buf.getChannelData(0).set(data)
    const src = this.player.createBufferSource()
    src.buffer = buf
    src.connect(this.player.destination)
    src.start()
    // Its own playback comes back through the PC's sound: not listened to until it has finished.
    this.deafUntil = Date.now() + (data.length / CLIP_RATE) * 1000 + 400
  }

  resetTuning(): void {
    const s = this.host.get().sounds
    const sounds = { ...s, tuning: EMPTY_SOUNDS.tuning }
    this.host.set({ sounds })
    if (this.engine) this.engine.tuning = sounds.tuning
    this.save('sounds', true)
  }

  /** Forget everything taught about sound (tuning, taught sounds, clips). */
  forgetSounds(): void {
    this.host.set({ sounds: EMPTY_SOUNDS, heard: [] })
    this.events = []
    this.engine?.setTemplates([])
    if (this.engine) this.engine.tuning = EMPTY_SOUNDS.tuning
    this.save('sounds', true)
  }
}
