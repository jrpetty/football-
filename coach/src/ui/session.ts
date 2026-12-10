// The renderer's session controller. It owns, for one capture session, the
// frame source, the analysis worker, the speech controller and the cloud-vision
// relay; and, across sessions, the player's opt-in data for the selected pack
// (match history, stored patterns, notes, research) and the "ask the coach"
// conversation. React reads one immutable state object (useSyncExternalStore).

import type { OverheadInfo, PlayerNotes, SightlineBridge } from '../../shared/bridge.ts'
import { companionTurn, HELP_EXAMPLES, localReply, type Card, type CompanionContext, type ToolEffects, type Topic } from '../core/dayz/companion.ts'
import type { CompanionMessage } from '../../shared/cloud.ts'
import { KIT, kitFrom, kitLine, mapOf, parseKitUpdate, parseSetSpot, type Spot } from '../core/dayz/assistant.ts'
import { pointInfo } from '../core/dayz/mapView.ts'
import type { DayzMapId } from '../core/dayz/places.ts'
import { trailStep, type TrailLife } from '../core/dayz/trail.ts'
import { mapPreference } from '../core/dayz/ask.ts'
import { dueWarning, parseRestarts, warningText } from '../core/dayz/server.ts'
import { hungerReply, hungerSaid, mapIdFrom, type HungerCtx } from '../core/hunger/companion.ts'
import { MAPS as HUNGER_MAPS } from '../core/hunger/data.ts'
import { partyFrom, PARTY_NAMES, raidWarningDue, raidWarningText, type Party, type RaidClock, type RaidNote } from '../core/hunger/raid.ts'
import { fitView, onSaved, usableFit, type Gray } from '../core/map/viewAlign.ts'
import { boxText, cropFrame, grayOfBlob, parseBox, WHOLE, type Box } from './liveMap.ts'
import { isPinBook, livePins, makePin, pinCode, readPinCode, type Pin, type PinDraft, type PinKind } from '../core/pins.ts'
import { lineHills } from '../core/dayz/heights.ts'
import { getFootPace, setFootPace, straightSeconds } from '../core/dayz/travel.ts'
import { distance } from '../core/dayz/places.ts'
import { aroundLine, isMarkBook, learnedPace, liveMarks, makeMark, MARK_INFO, markSaid, paceSample, parsePlaceList, readShareCode, shareCode, type Mark, type MarkDraft, type MarkKind } from '../core/dayz/marks.ts'
import type { CloudStatus, ResearchBrief } from '../../shared/cloud.ts'
import type { MatchRecord } from '../core/analyses/matchRecorder.ts'
import { defaultContext, type SessionReport } from '../core/engine.ts'
import type { PatternSnapshot, PatternVerdict } from '../core/patterns.ts'
import type { GameProfile } from '../core/profile/schema.ts'
import { answerLocally, buildDigest, classify, lookupKind, needsScreen } from '../core/qa/ask.ts'
import { statusLabel } from '../core/policy/registry.ts'
import { visionPrefsFor, type CoachSettings } from '../core/settings.ts'
import type { CoachingMessage, DecisionRecord, GameEvent, MessageCategory, RoundResult, TimelineEntry } from '../core/types.ts'
import { ReplaySource, ScreenCaptureSource, SimulatedSource, type FrameSink, type FrameSource, type Surface } from '../capture/sources.ts'
import { aoe2GameReplay, aoe4GameReplay, demoMapFrom, fcMatchReplay, mw4MatchReplay } from '../sim/visionReplay.ts'
import { mw4DemoPicture, type DemoOfficial } from '../sim/mw4Minimap.ts'
import { fcDemoPicture } from '../sim/fcMatch.ts'
import { cs2MatchReplay } from '../sim/cs2Match.ts'
import { RADAR_COLOURS, type RadarColour } from '../core/pitch/radar.ts'
import { KIND_OUT, type Alignment } from '../core/map/official.ts'
import { localReview, reviewSpeech, type MatchReview } from '../core/review.ts'
import { LISTEN_OFF, VoiceInput, type ListenState } from './voiceInput.ts'
import { NO_PROGRESS, ProgressStore, type ProgressState } from './progressStore.ts'
import { matchSummary } from '../core/notify.ts'
import { commentaryStartLine } from '../core/commentary.ts'
import { tone } from './tones.ts'
import { NeuralPlayer } from '../speech/neural.ts'
import { createBrowserSpeech, type SpeechController } from '../speech/speech.ts'
import type { FromWorker, ToWorker, VisionConfig, WorkerStatus } from '../worker/protocol.ts'
import type { StoredMosaic } from '../core/map/minimap.ts'
import { findMap } from '../core/analyses/mapModel.ts'
import { analyzeOverhead, decodeImage, encodePng, mapForFile, MIN_OVERHEAD_SCORE, placeOnOverhead, type DecodedImage, type OverheadAnalysis } from './overhead.ts'
import { hasLayout, layoutPicture } from './layouts.ts'
import { fromBase64 } from '../core/map/minimap.ts'
import { liveModes, policyFor } from './policy.ts'
import { iconFieldsFor } from '../core/hud/icons.ts'
import { hudFieldsFor } from '../core/hud/reader.ts'
import { compareWithPlayer, compareWithSummary, type TruthReport } from '../core/truth/aoe4world.ts'
import { autoMomentFor, RecentFrames, type AutoMomentInfo } from '../core/autoMoments.ts'

/** A JPEG scaled down to `width` (the original when it is smaller, or when scaling is not available). */
async function downscaleJpeg(jpeg: ArrayBuffer, width: number): Promise<ArrayBuffer> {
  try {
    const bmp = await createImageBitmap(new Blob([jpeg], { type: 'image/jpeg' }))
    if (bmp.width <= width) {
      bmp.close()
      return jpeg
    }
    const canvas = new OffscreenCanvas(width, Math.round((bmp.height * width) / bmp.width))
    canvas.getContext('2d')!.drawImage(bmp, 0, 0, canvas.width, canvas.height)
    bmp.close()
    return await (await canvas.convertToBlob({ type: 'image/jpeg', quality: 0.75 })).arrayBuffer()
  } catch {
    return jpeg
  }
}

/** Frames allowed in flight to the worker before the source skips sampling. */
const MAX_IN_FLIGHT = 2
const TIMELINE_CAP = 1500
const CAPTIONS_CAP = 40
const CONVERSATION_CAP = 60
/** Marked moments kept per session (each is a ~100 KB screenshot in memory). */
const MOMENTS_CAP = 24
/** Automatic snapshots kept per session (deaths, fights lost), downscaled to about 60 KB each. */
const AUTO_MOMENTS_CAP = 40
/** Automatic snapshots are scaled to this width. */
const AUTO_MOMENT_WIDTH = 960
/** A voice question this soon after marking a moment becomes that moment's note. */
const MOMENT_NOTE_WINDOW_MS = 20_000

export type Phase = 'idle' | 'starting' | 'capturing'
export type SourceChoice = 'screen' | 'simulation' | 'replay-fc' | 'replay-aoe' | 'replay-mw4' | 'replay-aoe4' | 'replay-cs2'

export type SpeechState = 'waiting' | 'speaking' | 'finished' | 'interrupted' | 'expired' | 'unavailable' | 'shown'

/** Something the coach said or showed. */
export interface Caption {
  readonly id: string
  readonly at: number
  readonly text: string
  readonly category: MessageCategory
  readonly evidence: string
  readonly author: CoachingMessage['author']
  readonly requestedByPlayer: boolean
  readonly decision: DecisionRecord
  readonly speech: SpeechState
}

export interface QaEntry {
  readonly id: string
  readonly question: string
  readonly via: 'text' | 'voice'
  readonly askedAt: string
  readonly status: 'thinking' | 'answered' | 'held' | 'not-delivered' | 'error'
  readonly answer: string | null
  readonly author: CoachingMessage['author'] | null
  /** Why it is held, not delivered, or failed; or where the answer came from. */
  readonly note: string | null
  readonly costUsd: number
  /** The engine topic, to match a held answer when it is released. */
  readonly topic: string | null
  /** DayZ companion: what the answer puts on the companion's screen (a map, a place, a gun, an item, a plan…). */
  readonly card?: Card | null
}

/** A moment the player marked during play, to ask about after the match. Kept in memory only. */
export interface Moment {
  readonly id: string
  /** Source-clock time. */
  readonly at: number
  readonly markedAt: string
  /** Object URL of the downscaled screenshot (this session only; never written to disk). */
  readonly imageUrl: string | null
  readonly context: { readonly score: { player: number; opponent: number } | null; readonly screen: string | null; readonly phase: string | null }
  /** What the player said about it (a voice question right after marking). */
  readonly note: string | null
  /** Taken automatically (a death, a fight lost), with what was read about it; absent for a marked moment. */
  readonly auto?: AutoMomentInfo
  readonly review: { readonly status: 'idle' | 'reviewing' | 'done' | 'error'; readonly text: string | null; readonly costUsd: number }
}

export interface SessionState {
  readonly phase: Phase
  readonly source: { readonly kind: FrameSource['kind']; readonly label: string; readonly surface: Surface } | null
  readonly startedAt: number | null
  /** The source clock reading when capture began; timeline times are relative to it. */
  readonly clockOrigin: number
  readonly status: WorkerStatus | null
  readonly report: SessionReport | null
  readonly timeline: readonly TimelineEntry[]
  readonly captions: readonly Caption[]
  readonly framesSkipped: number
  readonly error: string | null
  readonly visionCostUsd: number
  /** Matches that ended in this session. */
  readonly matches: readonly MatchRecord[]
  /** Whether the long-term data was saved at the end of the last session. */
  readonly saved: { readonly tendencies: boolean; readonly matches: number } | null

  // Player data for the selected pack (loaded only when the player opted in to keeping it).
  readonly profileId: string | null
  readonly history: readonly MatchRecord[]
  readonly snapshot: PatternSnapshot | null
  readonly notes: PlayerNotes | null
  readonly research: ResearchBrief | null
  readonly researching: boolean
  /** Maps stitched from the minimap, by map name (lower case). A demo's are synthetic and never saved. */
  readonly mosaics: Readonly<Record<string, ShownMosaic>>
  /** DayZ: the towns of road signs read, life by life, and where each life ended (this session only). */
  readonly trail: readonly TrailLife[]
  /** DayZ: where the player says they are (a town or grid they set), and what they have (the kit checklist). */
  readonly spot: (Spot & { readonly map: DayzMapId }) | null
  readonly kit: readonly string[]
  /** DayZ: the player's own map marks (sightings, base, stash, car…), kept on disk. */
  readonly marks: readonly Mark[]
  /** DayZ: a mark told about without where: the next click on a map places it. */
  readonly pendingMark: (MarkDraft & { readonly map: DayzMapId }) | null
  /** Pins the player put on their own map pictures (HUNGER and other packs without a built-in map). */
  readonly pins: readonly Pin[]
  /** A pin told about without where: the next click on the map places it. */
  readonly pendingPin: (Omit<PinDraft, 'where'> & { readonly map: string; readonly where: string | null }) | null
  /** Each map picture's width in metres (the player set it), and where they put themselves, by map id. */
  readonly mapScales: Readonly<Record<string, number>>
  readonly myPos: Readonly<Record<string, { readonly x: number; readonly y: number }>>
  /** Map pictures by map id (object URLs): saved ones, or held from the screen for this session. */
  readonly mapPictures: Readonly<Record<string, { readonly url: string; readonly kept: boolean }>>
  /** HUNGER: the in-game map as last seen on screen (kept in memory), with your marker; whether it lined up with your saved picture. */
  readonly liveView: Readonly<Record<string, { readonly url: string; readonly pos: { readonly x: number; readonly y: number } | null; readonly at: number; readonly aligned: boolean }>>
  /** Your position read during an expedition, held until it ends (unless you chose live). */
  readonly heldPos: { readonly map: string; readonly pos: { readonly x: number; readonly y: number }; readonly at: number } | null
  /** What the live map did last ("Found you on your saved picture", "Map open, no marker seen"…). */
  readonly liveNote: string | null
  /** HUNGER: the raid clock the player started, and what they noted this raid. */
  readonly raidClock: RaidClock | null
  readonly raidNotes: readonly RaidNote[]
  /** DayZ: the last server restart warning (for the screen). */
  readonly restartNotice: { readonly text: string; readonly at: number } | null
  /** DayZ: the player's pace on foot against the estimate, one number per timed trip between spots. */
  readonly pace: readonly number[]
  /** Official overhead map images kept for this game, by map id. */
  readonly overheads: Readonly<Record<string, OverheadInfo>>
  /** The map whose official image is being imported or downloaded. */
  readonly overheadBusy: string | null

  readonly conversation: readonly QaEntry[]
  readonly talk: 'idle' | 'recording' | 'transcribing'
  readonly talkError: string | null
  /** Always listening (when chosen in Settings). */
  readonly listen: ListenState
  /** AoE4World history, practice plan and build orders for the selected pack. */
  readonly progress: ProgressState
  readonly moments: readonly Moment[]
  /** A short confirmation (e.g. "Moment marked"), cleared after a few seconds. */
  readonly toast: string | null
  /** The coach's review of the session (built on request). */
  readonly review: ReviewState
}

export type ShownMosaic = StoredMosaic & { readonly synthetic?: boolean }

export type { ListenState } from './voiceInput.ts'

/** The stitched map for a map name, if there is one. */
export function mosaicFor(mosaics: Readonly<Record<string, ShownMosaic>>, map: string | null | undefined): ShownMosaic | null {
  return map ? (mosaics[map.toLowerCase()] ?? null) : null
}

export interface ReviewState {
  readonly status: 'idle' | 'working' | 'ready'
  readonly review: MatchReview | null
  /** Why Claude's review is not shown (the local one is). */
  readonly note: string | null
  readonly costUsd: number
}

const NO_REVIEW: ReviewState = { status: 'idle', review: null, note: null, costUsd: 0 }

const INITIAL: SessionState = {
  phase: 'idle',
  source: null,
  startedAt: null,
  clockOrigin: 0,
  status: null,
  report: null,
  timeline: [],
  captions: [],
  framesSkipped: 0,
  error: null,
  visionCostUsd: 0,
  matches: [],
  saved: null,
  profileId: null,
  history: [],
  snapshot: null,
  notes: null,
  research: null,
  researching: false,
  mosaics: {},
  trail: [],
  spot: null,
  kit: [],
  marks: [],
  pendingMark: null,
  pace: [],
  restartNotice: null,
  pins: [],
  pendingPin: null,
  mapScales: {},
  myPos: {},
  mapPictures: {},
  raidClock: null,
  raidNotes: [],
  liveView: {},
  heldPos: null,
  liveNote: null,
  overheads: {},
  overheadBusy: null,
  conversation: [],
  talk: 'idle',
  talkError: null,
  listen: LISTEN_OFF,
  progress: NO_PROGRESS,
  moments: [],
  toast: null,
  review: NO_REVIEW,
}

type Mutable<T> = { -readonly [K in keyof T]?: T[K] }

let seq = 0
const uid = (p: string) => `${p}-${Date.now().toString(36)}-${(++seq).toString(36)}`

export class CoachSession {
  private state: SessionState = INITIAL
  private readonly listeners = new Set<() => void>()
  private readonly bridge: SightlineBridge
  readonly speech: SpeechController
  private worker: Worker | null = null
  /** Cloud vision runs for this session (screen capture, cloud on, key set, a pack that reads the screen). */
  private visionEnabled = false
  private source: FrameSource | null = null
  private inFlight = 0
  private settings: CoachSettings | null = null
  private profile: GameProfile | null = null
  private readonly voice: VoiceInput
  /** AoE4World history, practice plan and build orders (the Progress screen calls it). */
  readonly progress: ProgressStore
  /** The latest cloud status, for questions heard while always listening. */
  private cloud: CloudStatus | null = null
  private snapshotSeq = 0
  /** Look-when-asked: looks asked for and their answers. */
  private lookSeq = 0
  /** DayZ companion: the last thing talked about, for follow-ups. */
  private topic: Topic = null
  private readonly looks = new Map<number, (ok: boolean) => void>()
  private readonly snapshots = new Map<number, (s: { jpeg: ArrayBuffer; frameAt: number } | null) => void>()
  /** Screenshots of marked moments, by moment id (memory only). */
  private readonly momentImages = new Map<string, ArrayBuffer>()
  /** The last frames sent for screen reading, to snapshot the one a death or lost fight was read from. */
  private recentFrames = new RecentFrames<ArrayBuffer>(12)
  private toastTimer: ReturnType<typeof setTimeout> | null = null
  /** What the current (or last) session watched: only real play's maps are saved. */
  private sourceKind: string | null = null
  /** Stops forwarding the game's own data feed (Counter-Strike 2) when capture stops. */
  private unsubGameState: (() => void) | null = null
  private readonly mosaicSavedAt = new Map<string, number>()

  constructor(bridge: SightlineBridge) {
    this.bridge = bridge
    this.speech = createBrowserSpeech(
      {
        onStart: (id) => this.updateSpeech(id, 'speaking'),
        onEnd: (id, outcome) => this.updateSpeech(id, outcome === 'error' ? 'unavailable' : outcome),
      },
      new NeuralPlayer((req) => bridge.synthesize(req)),
    )
    this.progress = new ProgressStore({
      bridge,
      profile: () => this.profile,
      settings: () => this.settings,
      matches: () => {
        const seen = new Set<string>()
        return [...this.state.history, ...this.state.matches].filter((m) => m.gameProfileId === this.profile?.id && !seen.has(m.id) && seen.add(m.id))
      },
      get: () => this.state.progress,
      set: (patch) => this.set({ progress: { ...this.state.progress, ...patch } }),
    })
    this.voice = new VoiceInput({
      bridge,
      speech: this.speech,
      settings: () => this.settings,
      cloud: () => this.cloud,
      talk: () => this.state.talk,
      listen: () => this.state.listen,
      set: (patch) => this.set(patch),
      ask: (text, cloud) => this.ask(text, 'voice', cloud),
      heard: (text) => this.noteOnRecentMoment(text),
      capturing: () => this.worker !== null,
    })
  }

  // --- React integration --------------------------------------------------------

  subscribe = (fn: () => void): (() => void) => {
    this.listeners.add(fn)
    return () => this.listeners.delete(fn)
  }

  getState = (): SessionState => this.state

  private set(patch: Mutable<SessionState>): void {
    this.state = { ...this.state, ...patch }
    for (const fn of this.listeners) fn()
  }

  /** Session-relative time on the source clock, for the timeline and Q&A. */
  now(): number {
    return this.source?.now() ?? 0
  }

  // --- Selected pack and player data -----------------------------------------------

  /** Called when the selected pack or settings change. Loads opt-in data when the pack changes. */
  async select(profile: GameProfile, settings: CoachSettings): Promise<void> {
    const changedPack = this.profile !== null && this.profile.id !== profile.id
    const changedOptIn = this.settings?.saveTendencies !== settings.saveTendencies
    const first = this.profile === null
    this.profile = profile
    this.settings = settings
    // The chosen voice applies straight away, not only once capture starts.
    this.speech.configure(settings.voice)
    this.voice.sync()
    // Questions are about one game; a new game starts a new conversation.
    if (changedPack && this.state.phase === 'idle') this.set({ conversation: [] })
    if (first || changedPack || changedOptIn) await this.reloadPlayerData()
  }

  async reloadPlayerData(): Promise<void> {
    const profile = this.profile
    if (!profile) return
    const id = profile.id
    const [history, snapshot, notes, research, stitched, kept] = await Promise.all([
      this.bridge.loadMatches(id).catch(() => []),
      this.bridge.loadTendencies(id).catch(() => null),
      this.bridge.loadNotes(id).catch(() => null),
      this.bridge.loadResearch(id).catch(() => null),
      profile.positioning?.minimap ? this.bridge.loadMosaics(id).catch(() => []) : Promise.resolve([]),
      profile.knowledge.maps?.length ? this.bridge.listOverheads(id).catch(() => []) : Promise.resolve([]),
    ])
    const book = id === 'dayz' ? await this.bridge.loadDoc('marks', id).catch(() => null) : null
    if (id === 'hunger') void this.loadHunger()
    if (this.profile?.id !== id) return
    if (id === 'dayz') {
      const pace = isMarkBook(book) ? [...(book.pace ?? [])] : []
      setFootPace(learnedPace(pace) ?? 1)
      this.set({ marks: isMarkBook(book) ? liveMarks(book.marks, Date.now()) : [], pace })
    }
    const mosaics = Object.fromEntries(stitched.map((m) => [m.map.toLowerCase(), m]))
    const overheads = Object.fromEntries(kept.map((o) => [o.mapId, o]))
    this.set({ profileId: id, history, snapshot, notes, research, mosaics, overheads, ...(this.state.report?.profileId !== id ? { report: null, review: NO_REVIEW } : {}) })
    await this.progress.load()
  }

  // --- Official overhead maps ------------------------------------------------------------------

  private overheadCache = new Map<string, { savedAt: string; png: Promise<Uint8Array | null>; url: Promise<string | null>; analysis?: Promise<OverheadAnalysis | null> }>()

  /**
   * Imports official overhead map images the player picked or dropped. `mapId`: all for that map;
   * else each file's name says which map it is. Each must look like a tactical map.
   */
  async importOverheads(files: readonly File[], mapId?: string): Promise<{ name: string; ok: boolean; message: string }[]> {
    const profile = this.profile
    const maps = profile?.knowledge.maps ?? []
    if (!profile || !maps.length) return files.map((f) => ({ name: f.name, ok: false, message: 'This game has no maps to import for.' }))
    const out: { name: string; ok: boolean; message: string }[] = []
    for (const f of files.slice(0, 40)) {
      const id = mapId ?? mapForFile(f.name, maps)
      const map = maps.find((m) => m.id === id)
      if (map && map.radar?.lowerBelowZ !== undefined && /(^|[^a-z])lower([^a-z]|$)/i.test(f.name)) {
        out.push({ name: f.name, ok: false, message: `That is the lower level's radar of ${map.name}. Import the main one: the lower level stays its own piece of the stitched map.` })
        continue
      }
      if (!map) {
        out.push({ name: f.name, ok: false, message: 'Which map is it? Name the file after the map (e.g. "cachette.png"), or import it from that map\'s row.' })
        continue
      }
      if (f.size > 40 * 1024 * 1024) {
        out.push({ name: f.name, ok: false, message: 'Too large (over 40 MB).' })
        continue
      }
      this.set({ overheadBusy: map.id })
      try {
        const img = await decodeImage(f)
        out.push({ name: f.name, ...(await this.keepOverhead(map.id, map.name, img)) })
      } catch {
        out.push({ name: f.name, ok: false, message: 'Not an image this app can read (PNG, JPEG or WebP).' })
      } finally {
        this.set({ overheadBusy: null })
      }
    }
    return out
  }

  /** Downloads a map's official overhead map from its official page (desktop app). Returns what happened. */
  async downloadOverhead(mapId: string): Promise<{ ok: boolean; message: string }> {
    const profile = this.profile
    const map = profile?.knowledge.maps?.find((m) => m.id === mapId)
    if (!profile || !map || this.state.overheadBusy) return { ok: false, message: 'Busy.' }
    this.set({ overheadBusy: mapId })
    try {
      const r = await this.bridge.fetchOverhead(profile.id, mapId).catch((e: unknown) => ({ ok: false as const, error: String(e) }))
      if (!r.ok) return { ok: false, message: r.error }
      // The image on the page that is most like a tactical map.
      let best: { img: DecodedImage; score: number } | null = null
      for (const c of r.candidates) {
        try {
          const img = await decodeImage(c.bytes)
          const a = await analyzeOverhead(img)
          if (a.score >= MIN_OVERHEAD_SCORE && (!best || a.score > best.score)) best = { img, score: a.score }
        } catch {
          // Not an image: the next one.
        }
      }
      if (!best) return { ok: false, message: `None of the ${r.candidates.length} image${r.candidates.length === 1 ? '' : 's'} on the official page is an overhead map. Open the page, save the map image and import it.` }
      return await this.keepOverhead(map.id, map.name, best.img)
    } finally {
      this.set({ overheadBusy: null })
    }
  }

  private async keepOverhead(mapId: string, name: string, img: DecodedImage): Promise<{ ok: boolean; message: string }> {
    const profile = this.profile!
    const a = await analyzeOverhead(img)
    if (a.score < MIN_OVERHEAD_SCORE) {
      return { ok: false, message: `This does not look like ${name}'s overhead map (${Math.round(a.score * 100)}% like a tactical map; a screenshot of the game is not one). Use the official tac map image.` }
    }
    const png = await encodePng(img)
    if (!(await this.bridge.saveOverhead(profile.id, mapId, png).catch(() => false))) return { ok: false, message: 'Could not save the image.' }
    const info: OverheadInfo = { mapId, bytes: png.byteLength, savedAt: new Date().toISOString() }
    this.set({ overheads: { ...this.state.overheads, [mapId]: info } })
    this.syncOfficial(this.state.report?.map?.minimap?.map ?? null)
    return { ok: true, message: `${name}: official overhead map kept (${img.width}×${img.height}, ${Math.round(a.playable * 100)}% of it in bounds).` }
  }

  async removeOverhead(mapId: string): Promise<void> {
    if (!this.profile) return
    await this.bridge.deleteOverhead(this.profile.id, mapId).catch(() => undefined)
    const next = { ...this.state.overheads }
    delete next[mapId]
    this.set({ overheads: next })
    this.syncOfficial(this.state.report?.map?.minimap?.map ?? null)
  }

  async openOverheadPage(mapId: string): Promise<boolean> {
    return this.profile ? this.bridge.openOverheadPage(this.profile.id, mapId).catch(() => false) : false
  }

  private overheadEntry(mapId: string) {
    const info = this.state.overheads[mapId]
    const profile = this.profile
    if (!info || !profile) return null
    const hit = this.overheadCache.get(mapId)
    if (hit?.savedAt === info.savedAt) return hit
    if (hit) void hit.url.then((u) => u && URL.revokeObjectURL(u))
    const png = this.bridge.loadOverhead(profile.id, mapId).catch(() => null)
    const url = png.then((b) => (b ? URL.createObjectURL(new Blob([b as Uint8Array<ArrayBuffer>], { type: 'image/png' })) : null))
    const entry: { savedAt: string; png: Promise<Uint8Array | null>; url: Promise<string | null>; analysis?: Promise<OverheadAnalysis | null> } = { savedAt: info.savedAt, png, url }
    this.overheadCache.set(mapId, entry)
    return entry
  }

  /** A map's official overhead map picture (an object URL), for thumbnails. */
  overheadPicture(mapId: string): Promise<string | null> {
    return this.overheadEntry(mapId)?.url ?? Promise.resolve(null)
  }

  /** A map's official overhead map for the views: the picture (an object URL) and its analysis. */
  async overhead(mapId: string): Promise<{ url: string; analysis: OverheadAnalysis } | null> {
    const e = this.overheadEntry(mapId)
    if (!e) return null
    e.analysis ??= e.png.then(async (b) => (b ? analyzeOverhead(await decodeImage(b)) : null)).catch(() => null)
    const [url, analysis] = await Promise.all([e.url, e.analysis])
    return url && analysis ? { url, analysis } : null
  }

  /**
   * Places a saved stitched map on its official overhead map after the fact (it was stitched
   * before the image was kept, or on another picture), and saves the placements with it. Not while
   * capturing: the session's own copy places itself. Returns how many pieces were placed.
   */
  async placeStored(mosaic: ShownMosaic, mapId: string): Promise<number> {
    const profile = this.profile
    if (!profile || mosaic.synthetic || this.state.phase !== 'idle' || !this.state.overheads[mapId]) return 0
    const png = await this.bridge.loadOverhead(profile.id, mapId).catch(() => null)
    if (!png) return 0
    const img = await decodeImage(png)
    const pieces = mosaic.pieces.map((p) => ({ piece: p.id, x0: p.x0, y0: p.y0, w: p.w, h: p.h, lum: fromBase64(p.mean), weight: fromBase64(p.weight) }))
    const r = await placeOnOverhead(img, pieces).catch(() => null)
    if (!r || this.profile?.id !== profile.id) return 0
    // Placements by hand on this picture stay.
    const manual = mosaic.alignedTo?.id === r.officialId ? Object.fromEntries(Object.entries(mosaic.aligned ?? {}).filter(([, a]) => a.manual)) : {}
    const next: StoredMosaic = { ...mosaic, aligned: { ...r.aligned, ...manual }, alignedTo: { w: r.srcW, h: r.srcH, id: r.officialId } }
    await this.storeMosaic(next)
    return Object.keys(r.aligned).length
  }

  /** Saves a placement adjusted by hand (the overhead view's check). */
  async adjustStored(mosaic: ShownMosaic, piece: number, a: Alignment): Promise<void> {
    if (mosaic.synthetic || this.state.phase !== 'idle' || !mosaic.alignedTo) return
    await this.storeMosaic({ ...mosaic, aligned: { ...(mosaic.aligned ?? {}), [String(piece)]: { ...a, manual: true } } })
  }

  private async storeMosaic(m: StoredMosaic): Promise<void> {
    const key = m.map.toLowerCase()
    this.set({ mosaics: { ...this.state.mosaics, [key]: m } })
    if (this.profile) await this.bridge.saveMosaic(this.profile.id, m).catch(() => false)
  }

  /** The demo walks on the official overhead map the player kept (see openSource). */
  private demoOnOfficial = false

  private async demoOfficial(mapId: string): Promise<DemoOfficial | null> {
    const png = this.profile ? await this.bridge.loadOverhead(this.profile.id, mapId).catch(() => null) : null
    if (!png) return null
    try {
      const img = await decodeImage(png)
      const a = await analyzeOverhead(img)
      if (a.score < MIN_OVERHEAD_SCORE) return null
      return demoPictureFrom(img, a)
    } catch {
      return null
    }
  }

  /** The map's real layout as the demo's radar art and the picture the worker places it on (no overview kept). */
  private demoLayout: { readonly map: string; readonly img: DecodedImage } | null = null

  private async demoOnLayout(mapId: string, mapName: string): Promise<DemoOfficial | null> {
    const profile = this.profile
    if (!profile || !hasLayout(profile.id, mapId)) return null
    const lp = await layoutPicture(profile.id, mapId).catch(() => null)
    if (!lp) return null
    this.demoLayout = { map: mapName, img: lp.image }
    return demoPictureFrom(lp.image, lp.analysis)
  }

  /** What official image the worker has for each map (by map name), so it is sent once. */
  private officialSent = new Map<string, string>()

  /** Gives the worker the official overhead map of the map being played (real play only). */
  private syncOfficial(mapName: string | null): void {
    const profile = this.profile
    if (!mapName || !profile || !this.worker || (this.sourceKind !== 'screen' && !this.demoOnOfficial)) return
    const game = findMap(profile.knowledge.maps, mapName)
    const info = game ? this.state.overheads[game.id] : undefined
    const k = mapName.toLowerCase()
    // The demo on a map's drawn layout: the worker places the demo's radar on that same drawing.
    const drawn = this.sourceKind !== 'screen' && this.demoLayout && this.demoLayout.map.toLowerCase() === k ? this.demoLayout : null
    const tag = drawn ? 'layout' : (info?.savedAt ?? '')
    if ((this.officialSent.get(k) ?? '') === tag) return
    this.officialSent.set(k, tag)
    const worker = this.worker
    if (drawn) {
      const data = new Uint8ClampedArray(drawn.img.data)
      return this.post({ type: 'official', map: mapName, image: { data, width: drawn.img.width, height: drawn.img.height } }, [data.buffer])
    }
    if (!info || !game) return this.post({ type: 'official', map: mapName, image: null })
    void (async () => {
      const png = await this.bridge.loadOverhead(profile.id, game.id).catch(() => null)
      const img = png ? await decodeImage(png).catch(() => null) : null
      if (this.worker !== worker) return
      if (!img) return this.post({ type: 'official', map: mapName, image: null })
      this.post({ type: 'official', map: mapName, image: img }, [img.data.buffer])
    })()
  }

  async saveNotes(notes: PlayerNotes): Promise<boolean> {
    if (!this.profile) return false
    const ok = await this.bridge.saveNotes(this.profile.id, notes).catch(() => false)
    if (ok) this.set({ notes })
    return ok
  }

  async setVerdict(episodeId: string, verdict: PatternVerdict | null): Promise<void> {
    if (!this.profile) return
    const snapshot = await this.bridge.setPatternVerdict(this.profile.id, episodeId, verdict).catch(() => null)
    if (snapshot) this.set({ snapshot })
  }

  async deletePattern(episodeId: string): Promise<void> {
    if (!this.profile) return
    const snapshot = await this.bridge.deletePattern(this.profile.id, episodeId).catch(() => null)
    this.set({ snapshot })
  }

  async deleteMatch(id: string): Promise<void> {
    if (!this.profile) return
    await this.bridge.deleteMatch(this.profile.id, id).catch(() => undefined)
    this.set({ history: this.state.history.filter((m) => m.id !== id) })
  }

  // --- Checking the coach against the real game ---------------------------------------

  /** Attach a check to a match (saved one or this session's) and keep it. */
  private async keepTruth(id: string, truth: TruthReport): Promise<MatchRecord | null> {
    const find = (list: readonly MatchRecord[]) => list.find((m) => m.id === id)
    const record = find(this.state.history) ?? find(this.state.matches)
    if (!record) return null
    const updated: MatchRecord = { ...record, truth }
    this.set({
      history: this.state.history.map((m) => (m.id === id ? updated : m)),
      matches: this.state.matches.map((m) => (m.id === id ? updated : m)),
    })
    if (this.settings?.saveTendencies) await this.bridge.saveMatch(updated).catch(() => false)
    return updated
  }

  /** AoE4World's summary of the real game against what the coach read in it. Returns a message for the player. */
  async checkWithAoe4world(id: string): Promise<{ ok: boolean; message: string }> {
    const profileId = this.settings?.aoe4world.profileId ?? null
    const record = [...this.state.history, ...this.state.matches].find((m) => m.id === id)
    if (!profileId) return { ok: false, message: 'Set your AoE4World profile first.' }
    if (!record) return { ok: false, message: 'That match is gone.' }
    const r = await this.bridge.aoe4worldSummary(profileId, record.endedAt, record.durationSec).catch(() => ({ ok: false as const, error: 'Could not reach AoE4World.' }))
    if (!r.ok) return { ok: false, message: r.error }
    const truth = compareWithSummary(record, r.player, r.gameId)
    await this.keepTruth(id, truth)
    // The new game joins the history (and the practice plan).
    void this.progress.sync()
    const judged = truth.lines.filter((l) => l.ok !== null)
    return { ok: true, message: `Checked against AoE4World: ${judged.filter((l) => l.ok).length} of ${judged.length} right.` }
  }

  /** The player's own numbers (from the post-game statistics) against the coach's checkpoints. */
  async enterRealNumbers(id: string, real: Readonly<Record<number, number>>): Promise<void> {
    const record = [...this.state.history, ...this.state.matches].find((m) => m.id === id)
    if (record) await this.keepTruth(id, compareWithPlayer(record, real))
  }

  /** After a real match (not a demo), with a Discord webhook set: the match summary to the player's channel. */
  private postSummaries(records: readonly MatchRecord[]): void {
    const d = this.settings?.discord
    const profile = this.profile
    if (!d?.webhook || !d.afterMatch || !profile || this.sourceKind !== 'screen') return
    const review = this.state.report?.profileId === profile.id ? localReview(profile, this.state.report) : null
    for (const r of records) {
      void this.bridge
        .discordPost(matchSummary(profile, r, review, { practice: this.progress.practiceLine() }))
        .then((res) => (res.ok ? undefined : this.flash(`Discord: ${res.error}`)))
        .catch(() => undefined)
    }
  }

  /** Settings: a test message to the webhook. */
  async testDiscord(): Promise<{ ok: true } | { ok: false; error: string }> {
    return this.bridge.discordPost('Sightline Coach is connected. A summary of each match will arrive here when it ends.').catch(() => ({ ok: false as const, error: 'Could not send.' }))
  }

  /** After a match, when the player asked for it: check with AoE4World once its summary is ready (a few tries). */
  private scheduleTruthChecks(records: readonly MatchRecord[]): void {
    const a = this.settings?.aoe4world
    if (!a?.auto || !a.profileId || this.sourceKind !== 'screen') return
    for (const r of records) {
      if (r.gameProfileId !== 'aoe4') continue
      const tries = [3, 8, 20].map((min) => min * 60_000)
      const attempt = (i: number) =>
        setTimeout(() => {
          const current = [...this.state.history, ...this.state.matches].find((m) => m.id === r.id)
          if (!current || current.truth) return
          void this.checkWithAoe4world(r.id).then((res) => {
            if (!res.ok && i + 1 < tries.length) attempt(i + 1)
          })
        }, tries[i])
      attempt(0)
    }
  }

  /** Forgets what was learned from this game's saved matches (the rest of each record stays). Returns how many were changed. */
  async forgetLearned(): Promise<number> {
    if (!this.profile) return 0
    let changed = 0
    const history: MatchRecord[] = []
    for (const m of this.state.history) {
      if (!m.scout) {
        history.push(m)
        continue
      }
      const { scout: _forgotten, ...rest } = m
      if (await this.bridge.saveMatch(rest).catch(() => false)) changed++
      history.push(rest)
    }
    this.set({ history })
    return changed
  }

  async runResearch(focus: string): Promise<string | null> {
    const profile = this.profile
    if (!profile || this.state.researching) return null
    this.set({ researching: true })
    try {
      const r = await this.bridge.research({ profileId: profile.id, gameTitle: profile.game.title, focus })
      if (!r.ok) return r.error
      if (this.profile?.id === profile.id) this.set({ research: r.brief })
      this.flash(`Research done: ${r.costUsd < 0.01 ? 'under $0.01' : `$${r.costUsd.toFixed(2)}`} (estimate).`)
      return null
    } catch (err) {
      return String(err)
    } finally {
      this.set({ researching: false })
    }
  }

  /** Forgets a map stitched from the minimap (not during capture: the session still holds it). */
  async forgetMosaic(map: string): Promise<void> {
    if (!this.profile || this.state.phase !== 'idle') return
    await this.bridge.deleteMosaic(this.profile.id, map).catch(() => undefined)
    const next = { ...this.state.mosaics }
    delete next[map.toLowerCase()]
    this.set({ mosaics: next })
  }

  async deleteResearch(): Promise<void> {
    if (!this.profile) return
    await this.bridge.deleteResearch(this.profile.id).catch(() => undefined)
    this.set({ research: null })
  }

  // --- Capture -----------------------------------------------------------------------

  /**
   * Start a session. For the screen source, the platform shows its consent
   * flow; a cancelled or denied request leaves the session idle.
   */
  async start(kind: SourceChoice, profile: GameProfile, settings: CoachSettings, cloud: CloudStatus, opts: { speed?: number } = {}): Promise<void> {
    if (this.state.phase !== 'idle') return
    this.profile = profile
    this.settings = settings
    // Frames held for snapshots belong to the last session (a lost fight closed after stopping still had its frame).
    this.recentFrames = new RecentFrames<ArrayBuffer>(12)
    const samePack = this.state.profileId === profile.id
    this.set({ phase: 'starting', error: null })
    if (!samePack) await this.reloadPlayerData()
    this.set({
      ...INITIAL,
      phase: 'starting',
      profileId: profile.id,
      history: this.state.history,
      snapshot: this.state.snapshot,
      notes: this.state.notes,
      research: this.state.research,
      mosaics: this.state.mosaics,
      overheads: this.state.overheads,
      conversation: samePack ? this.state.conversation : [],
      listen: this.state.listen,
      progress: this.state.progress,
    })
    this.speech.configure(settings.voice)

    const policy = policyFor(profile, settings)
    const context = this.contextFor(profile, settings)
    this.visionEnabled = kind === 'screen' && cloud.available && cloud.settings.enabled && cloud.key.set && !!profile.vision
    const vision = this.visionConfig(profile, settings)
    if (vision.enabled) await this.bridge.resetCloudSession().catch(() => undefined)

    const screens = vision.enabled ? await this.bridge.loadScreens(profile.id).catch(() => null) : null
    // HUD numbers read on this PC: only in real play with the model on (it is what teaches and checks them).
    const hudFields = vision.enabled ? hudFieldsFor(profile.hudNumbers, settings.hud[profile.id]) : []
    const hudBook = hudFields.length ? await this.bridge.loadHudBook(profile.id).catch(() => null) : null
    this.clearMoments()

    const worker = new Worker(new URL('../worker/pipeline.worker.ts', import.meta.url), { type: 'module' })
    worker.onmessage = (e: MessageEvent<FromWorker>) => this.onWorker(e.data)
    worker.onerror = (e) => this.set({ error: `Analysis stopped: ${e.message}` })
    this.worker = worker
    this.inFlight = 0
    this.officialSent.clear()
    this.post({
      type: 'start',
      profile,
      settings,
      policy,
      history: settings.saveTendencies ? this.state.snapshot : null,
      matchHistory: settings.saveTendencies ? this.state.history : [],
      context,
      vision,
      screens,
      // A demo stitches its own synthetic map from scratch; real play continues the maps learned before.
      mosaics: kind === 'screen' ? Object.values(this.state.mosaics).filter((m) => !m.synthetic) : [],
      hud: hudFields.length ? { fields: hudFields, book: hudBook, saves: settings.hudSaves } : null,
      // Status icons by colour: free, so in any real capture, with or without cloud features.
      icons: kind === 'screen' ? iconFieldsFor(profile.hudIcons, settings.hud[profile.id]) : [],
      // The build trainer's build for the player's civilisation, and the practice focus.
      training: { build: this.progress.activeBuild(), practice: this.progress.practiceLine() },
      now: 0,
    })

    const sink: FrameSink = {
      ready: () => this.inFlight < MAX_IN_FLIGHT,
      skipped: () => this.set({ framesSkipped: this.state.framesSkipped + 1 }),
      bitmap: (bitmap, timestamp) => {
        this.inFlight++
        this.post({ type: 'bitmap', bitmap, timestamp }, [bitmap])
      },
      pixels: (frame) => {
        this.inFlight++
        this.post({ type: 'pixels', frame }, [frame.data.buffer as ArrayBuffer])
      },
      observations: (observations, now) => this.post({ type: 'observations', observations, now }),
      gameState: (payload, now) => this.post({ type: 'game-state', payload, now }),
      problem: (reason) => this.post({ type: 'capture-problem', reason, now: this.now() }),
    }
    const onEnded = () => void this.stop()

    try {
      this.source = await this.openSource(kind, sink, onEnded, opts.speed ?? 1)
    } catch (err) {
      worker.terminate()
      this.worker = null
      const denied = err instanceof DOMException && (err.name === 'NotAllowedError' || err.name === 'AbortError')
      this.set({ phase: 'idle', error: denied ? null : `Could not start capture: ${String(err)}` })
      return
    }
    const source = this.source
    this.sourceKind = source.kind
    // Playing for real with a game that has its own data feed: its updates go to the engine on the
    // capture's clock, only while capturing (the listener itself is off until turned on in Settings).
    this.unsubGameState?.()
    this.unsubGameState = kind === 'screen' && this.profile?.gameState ? this.bridge.onGameState((payload) => this.source === source && sink.gameState(payload, source.now())) : null
    this.speech.setClock(() => source.now())
    this.bridge.setCaptureState(true, source.label)
    this.set({
      phase: 'capturing',
      source: { kind: source.kind, label: source.label, surface: source.surface },
      startedAt: Date.now(),
      clockOrigin: source.kind === 'screen' ? source.now() : 0,
    })
    // Commentary on: say whether it can talk in this game and mode, so silence is never a mystery.
    if (settings.commentary && !settings.muted) {
      const line = commentaryStartLine(profile, settings, policy, liveModes(profile, settings))
      this.speech.enqueue({ id: uid('commentary-status'), text: line, category: 'descriptive', priority: 'normal', expiresAt: null })
    }
  }

  private async openSource(kind: SourceChoice, sink: FrameSink, onEnded: () => void, speed: number): Promise<FrameSource> {
    const seed = Date.now() % 100_000
    this.demoOnOfficial = false
    this.demoLayout = null
    switch (kind) {
      case 'screen':
        return ScreenCaptureSource.start(sink, onEnded)
      case 'simulation':
        return new SimulatedSource(sink, onEnded, { speed })
      case 'replay-fc': {
        const replay = fcMatchReplay({ seed, realMinutes: 4 })
        // A synthetic 2D radar in its usual place, in the colours the player set (Blue and Red when
        // left at Default or set to Black), so the pitch views fill as in real play.
        const pitch = this.profile?.pitch
        const football = replay.truth.football as Parameters<typeof fcDemoPicture>[0] | undefined
        const ctx = this.profile ? (this.settings?.context[this.profile.id] ?? {}) : {}
        const colour = (k: string | undefined, fallback: RadarColour) => {
          const v = k ? ctx[k] : undefined
          return RADAR_COLOURS[typeof v === 'string' && v in RADAR_COLOURS ? (v as RadarColour) : fallback]
        }
        const ours = colour(pitch?.oursColourKey, 'blue')
        const theirs = colour(pitch?.theirsColourKey, ours === RADAR_COLOURS.red ? 'blue' : 'red')
        const picture =
          pitch && football
            ? fcDemoPicture(football, { seed, region: this.settings?.minimap[this.profile!.id] ?? pitch.radar, colours: [ours, theirs === ours ? RADAR_COLOURS.orange : theirs] })
            : null
        return new ReplaySource(sink, onEnded, replay, {
          speed,
          label: 'EA SPORTS FC — synthetic replay (not a real match)',
          ...(picture ? { frames: (t: number) => picture.frame(t, 960, 540) } : {}),
        })
      }
      case 'replay-aoe':
        return new ReplaySource(sink, onEnded, aoe2GameReplay({ seed, realMinutes: 4 }), { speed, label: 'Age of Empires II — synthetic replay (not a real game)' })
      case 'replay-mw4':
      {
        // A real map from the pack (a core map with links and a power position), walked by a synthetic player.
        // With an official overhead map kept for one, the demo walks on that picture: what the coach
        // stitches, places and pins is then shown on the real map (still not a real match).
        const maps = this.profile?.knowledge.maps ?? []
        const core = maps.filter((m) => m.type === 'core')
        const pick = (list: typeof maps) => list.map(demoMapFrom).find((m) => !!m) ?? null
        const map = pick(core.filter((m) => this.state.overheads[m.id])) ?? pick(core)
        const game = maps.find((m) => m.name === map?.name)
        const official = game && this.state.overheads[game.id] && this.profile?.positioning?.minimap ? await this.demoOfficial(game.id) : null
        this.demoOnOfficial = !!official
        const replay = mw4MatchReplay({ seed, realMinutes: 4, map })
        // A synthetic minimap in its usual place, so the map is stitched and deaths are pinned as in real play.
        const mm = this.profile?.positioning?.minimap
        const picture = mm
          ? mw4DemoPicture(replay, {
              seed,
              region: this.settings?.minimap[this.profile!.id] ?? mm.region,
              callouts: game?.callouts,
              official,
            })
          : null
        return new ReplaySource(sink, onEnded, replay, {
          speed,
          label: `Modern Warfare 4${map ? ` on ${map.name}` : ''} — synthetic replay (not a real match)`,
          ...(picture ? { frames: (t: number) => picture.frame(t) } : {}),
        })
      }
      case 'replay-aoe4':
        return new ReplaySource(sink, onEnded, aoe4GameReplay({ seed, realMinutes: 4 }), { speed, label: 'Age of Empires IV — synthetic replay (not a real game)' })
      case 'replay-cs2': {
        // An Active Duty map from the pack, a short synthetic match: the game's own data (as Game State
        // Integration sends it), the screen's readings, and a synthetic radar to stitch, as in real play.
        const maps = (this.profile?.knowledge.maps ?? []).filter((m) => m.type === 'active duty')
        const pickMap = (list: typeof maps) => list.map((m) => ({ m, demo: demoMapFrom(m) })).find((x) => !!x.demo) ?? null
        const chosen = pickMap(maps.filter((m) => this.state.overheads[m.id])) ?? pickMap(maps)
        if (!chosen) throw new Error('The Counter-Strike 2 pack has no map to play the demo on.')
        // On the overview the player kept, else on the drawing of the map's real layout.
        const official = this.profile?.positioning?.minimap ? ((this.state.overheads[chosen.m.id] ? await this.demoOfficial(chosen.m.id) : null) ?? (await this.demoOnLayout(chosen.m.id, chosen.m.name))) : null
        this.demoOnOfficial = !!official
        const replay = cs2MatchReplay({ seed, map: chosen.demo!, mapId: `de_${chosen.m.id}` })
        const mm = this.profile?.positioning?.minimap
        const picture = mm ? mw4DemoPicture(replay, { seed, region: this.settings?.minimap[this.profile!.id] ?? mm.region, callouts: chosen.m.callouts, official }) : null
        return new ReplaySource(sink, onEnded, replay, {
          speed,
          label: `Counter-Strike 2 on ${chosen.m.name} — synthetic replay (not a real match)`,
          ...(picture ? { frames: (t: number) => picture.frame(t) } : {}),
        })
      }
    }
  }

  /** Stop immediately: capture first, then speech and the microphone, then let the worker finish up. */
  async stop(): Promise<void> {
    const source = this.source
    const worker = this.worker
    if (!source && !worker) return
    this.unsubGameState?.()
    this.unsubGameState = null
    this.source = null
    source?.stop()
    this.speech.stopAll()
    this.cancelTalk()
    this.bridge.setCaptureState(false, null)
    this.set({ phase: 'idle', source: null })
    if (!worker) return

    const stopped = await new Promise<Extract<FromWorker, { type: 'stopped' }> | null>((resolve) => {
      const timeout = setTimeout(() => resolve(null), 2000)
      worker.addEventListener('message', (e: MessageEvent<FromWorker>) => {
        if (e.data.type === 'stopped') {
          clearTimeout(timeout)
          resolve(e.data)
        }
      })
      worker.postMessage({ type: 'stop', now: source?.now() ?? 0 } satisfies ToWorker)
    })
    worker.terminate()
    if (this.worker === worker) this.worker = null
    if (!stopped) return
    // The session is over: so is the life it was in (not a death).
    const open = this.state.trail.at(-1)
    this.set({ report: stopped.report, ...(open && !open.end ? { trail: [...this.state.trail.slice(0, -1), { ...open, end: { died: false, near: open.stops.at(-1)?.name ?? null, at: Date.now() } }] } : {}) })
    let tendencies = false
    if (this.settings?.saveTendencies) {
      tendencies = await this.bridge.saveTendencies(stopped.snapshot).catch(() => false)
      if (tendencies) this.set({ snapshot: stopped.snapshot })
    }
    this.set({ saved: { tendencies, matches: this.state.saved?.matches ?? 0 } })
  }

  // Server restart warnings: checked every 20 seconds while DayZ is the pack and restart times are set.
  private restartTimer: ReturnType<typeof setInterval> | null = null
  private restartCheckedAt = new Date()

  private checkRestart(): void {
    const prev = this.restartCheckedAt
    const now = new Date()
    this.restartCheckedAt = now
    const settings = this.settings
    if (settings && this.profile?.id === 'hunger') this.checkRaidClock(prev.getTime(), now.getTime())
    if (!settings || this.profile?.id !== 'dayz') return
    const restarts = parseRestarts(String(settings.context.dayz?.restarts ?? ''))
    const due = dueWarning(restarts, prev, now)
    if (due === null) return
    const at = new Date(now.getTime() + due * 60_000)
    const text = warningText(due, new Date(Math.round(at.getTime() / 60_000) * 60_000))
    this.set({ restartNotice: { text, at: now.getTime() } })
    // A clock the player set, not anything read from the game: said unless muted or in a tournament.
    if (!settings.muted && !settings.tournament) this.speech.enqueue({ id: uid('restart'), text, category: 'post_event', priority: 'high', expiresAt: null })
  }

  updateSettings(settings: CoachSettings): void {
    if (!this.restartTimer && typeof setInterval === 'function') {
      this.restartTimer = setInterval(() => this.checkRestart(), 20_000)
      // In Node (tests) the timer must not keep the process alive.
      ;(this.restartTimer as { unref?: () => void }).unref?.()
    }
    const mutedNow = settings.muted && !this.settings?.muted
    const relink = settings.aoe4world.profileId !== this.settings?.aoe4world.profileId || settings.saveTendencies !== this.settings?.saveTendencies
    this.settings = settings
    if (relink) void this.progress.load()
    this.speech.configure(settings.voice)
    if (mutedNow) this.speech.stopAll()
    this.voice.sync()
    const profile = this.profile
    if (this.worker && profile) {
      this.post({ type: 'settings', settings, policy: policyFor(profile, settings), context: this.contextFor(profile, settings), now: this.now() })
      // A new refresh time or detail applies from the next frame, without restarting capture.
      this.post({ type: 'vision-config', vision: this.visionConfig(profile, settings), now: this.now() })
    }
  }

  /** Screen reading for this pack: the player's refresh time, looks at once and detail over the pack's defaults. */
  private visionConfig(profile: GameProfile, settings: CoachSettings): VisionConfig {
    const v = visionPrefsFor(profile, settings)
    return { enabled: this.visionEnabled, intervalMs: v.intervalMs, maxInFlight: v.maxInFlight, maxWidth: v.maxWidth, onDemand: v.onDemand }
  }

  markBoundary(kind: 'round-end' | 'match-end', result: RoundResult): void {
    if (!this.worker || !this.source) return
    this.post({ type: 'boundary', kind, result, now: this.source.now() })
  }

  /** Silence current speech without changing settings. */
  quiet(): void {
    this.speech.stopAll()
  }

  /** A still for the alignment check; the caller must close it. */
  still(): Promise<ImageBitmap | null> {
    return this.source?.still() ?? Promise.resolve(null)
  }

  /** The player's context for a screen reading, plus the opponent's faction once it was read (for the matchup's reference). */
  private visionContext(profile: GameProfile, settings: CoachSettings): Record<string, string | number> {
    const report = this.state.report?.profileId === profile.id ? this.state.report : null
    const faction = report?.intel?.faction?.id
    // Shooters: the map once read, so each look carries that map's callouts.
    const mapKey = profile.positioning?.mapKey
    const map = mapKey ? report?.context[mapKey] : undefined
    return { ...this.contextFor(profile, settings), ...(faction ? { opponentFaction: faction } : {}), ...(mapKey && typeof map === 'string' ? { [mapKey]: map } : {}) }
  }

  private contextFor(profile: GameProfile, settings: CoachSettings): Record<string, string | number> {
    return { ...defaultContext(profile), ...(settings.context[profile.id] ?? {}) }
  }

  // --- Ask the coach ------------------------------------------------------------------

  /**
   * Answer a question: locally from the structured data when possible, else by
   * Claude from a compact digest (if cloud features are on). While capturing,
   * the answer goes through the same policy as any message: during restricted
   * play it is held until the match ends.
   */
  async ask(question: string, via: 'text' | 'voice', cloud: CloudStatus): Promise<void> {
    const q = question.trim().slice(0, 500)
    const profile = this.profile
    const settings = this.settings
    if (!q || !profile || !settings) return
    const id = uid('qa')
    this.pushQa({ id, question: q, via, askedAt: new Date().toISOString(), status: 'thinking', answer: null, author: null, note: null, costUsd: 0, topic: null })

    let report = this.state.report?.profileId === profile.id ? this.state.report : emptyReport(profile)
    const history = settings.saveTendencies ? this.state.history : []
    // DayZ: "I'm at Turovo" sets your spot; "I found a knife" ticks your kit. Answered at once, from what you said.
    if (profile.id === 'dayz') {
      const saidReply = this.dayzSaid(q)
      if (saidReply) {
        const said = saidReply.text
        this.patchQa(id, { status: 'answered', answer: said, author: 'template', note: 'From what you told the coach.', card: saidReply.card })
        if (via === 'voice' && !settings.muted && !settings.tournament && settings.mode !== 'silent') this.speech.enqueue({ id: `answer-${id}`, text: said, category: 'post_event', priority: 'normal', expiresAt: null })
        return
      }
      // Your spot and kit go with the question, for "what now", "take me to" and the nearest place for an item.
      const spot = this.companionContext().spot
      report = { ...report, context: { ...report.context, ...(spot ? { spotX: spot.x, spotY: spot.y, spotLabel: spot.label, spotMap: mapOf(spot).id } : {}), kit: this.state.kit.join(',') } }
    }
    // HUNGER: the raid timer, raid notes and pins from what you said; then the reference, with a card.
    if (profile.id === 'hunger') {
      const ctx = this.hungerContext()
      const told = hungerSaid(q, ctx)
      if (told) {
        this.applyHungerSaid(told)
        this.patchQa(id, { status: 'answered', answer: told.text, author: 'template', note: 'From what you told the coach.', card: null })
        if (via === 'voice' && !settings.muted && !settings.tournament && settings.mode !== 'silent') this.speech.enqueue({ id: `answer-${id}`, text: told.text, category: 'post_event', priority: 'normal', expiresAt: null })
        return
      }
    }
    if (profile.id === 'hunger') report = { ...report, context: { ...report.context, party: PARTY_NAMES[partyFrom(settings.context.hunger?.party)] } }
    const intent = classify(q, profile)
    // Looking only when asked: a question about what is on screen right now takes one look first (the only spend).
    if (this.lookingOnlyWhenAsked() && needsScreen(q, profile)) {
      this.patchQa(id, { note: 'Looking at your screen…' })
      const seen = await this.lookNow()
      this.patchQa(id, { note: null })
      if (seen) report = this.state.report?.profileId === profile.id ? this.state.report : report
    }
    const local = answerLocally(intent, profile, report, history)
    // DayZ companion: its own reply (follow-ups, help, kit, the map) or the local answer, with a card for its screen.
    const hunger = profile.id === 'hunger' ? hungerReply(q, this.hungerContext()) : null
    const companion = profile.id === 'dayz' ? localReply(q, this.companionContext(), profile, this.topic, local) : hunger ? { text: hunger.text, card: hunger.card, topic: null } : null
    if (companion) {
      this.topic = companion.topic
      this.patchQa(id, { card: companion.card })
    }
    // A DayZ place, gun or survival answer from the built-in data alone (nothing read off the screen) is a look-up,
    // which the game's policy may allow during play like opening a map or a wiki.
    const lookup = local ? (lookupKind(intent, profile, report.context) ?? undefined) : hunger ? (hunger.lookup ?? undefined) : companion ? 'places' : undefined
    let text: string
    let author: CoachingMessage['author'] = 'template'
    let costUsd = 0
    let note: string | null = 'Answered on this computer from what the coach recorded.'
    if (companion) text = companion.text
    else if (local) text = local
    else if (profile.id === 'dayz' && cloud.available && cloud.settings.enabled && cloud.key.set) {
      // An open question: Claude, with the companion's tools (the app's own data), and its cards on the screen.
      const r = await this.companionTurn(id, q, profile)
      if (!r.ok) {
        this.patchQa(id, { status: 'error', note: r.error })
        return
      }
      text = r.text
      author = 'ai'
      costUsd = r.costUsd
      note = `Answered by ${cloud.settings.answerModel}${r.tools.length ? `, using ${[...new Set(r.tools)].map((t) => t.replace(/_/g, ' ')).join(', ')}` : ''} (the app's own data; no screen).`
    } else if (cloud.available && cloud.settings.enabled && cloud.key.set) {
      const policy = policyFor(profile, settings)
      const mode = profile.modes.find((m) => m.id === settings.profileModeId)
      const digest = buildDigest({
        profile,
        modeLabel: mode?.label ?? null,
        policyLine: `${statusLabel(policy.status)}. ${policy.reasons[0] ?? ''}`,
        report,
        history,
        notes: this.state.notes,
        research: this.state.research,
      })
      // Asking during play: Claude sees the screen too, so "what should I do here?" can be answered.
      const shot = this.state.source?.kind === 'screen' ? await this.snapshot(1280) : null
      const r = await this.bridge
        .ask({ profileId: profile.id, question: q, digest, ...(shot ? { image: shot.jpeg } : {}) })
        .catch((err: unknown) => ({ ok: false as const, error: String(err) }))
      if (!r.ok) {
        this.patchQa(id, { status: 'error', note: r.error })
        return
      }
      text = r.text
      author = 'ai'
      costUsd = r.costUsd
      note = `Answered by ${cloud.settings.answerModel} from ${shot ? 'your screen and ' : ''}this session's recorded data${history.length ? ' and your match history' : ''}.`
    } else if (profile.id === 'dayz') {
      text = 'I did not catch that one. On this computer I know places, routes, loot, guns, survival and your kit: try "where do I find a canteen", "take me to the nearest water" or "what now?". For open chat about anything, add your Claude API key in Settings.'
      this.patchQa(id, { card: { type: 'help', examples: HELP_EXAMPLES } })
      note = null
    } else {
      text =
        'Without Claude I can answer from what I recorded: where things happen, how your fights go, your mistakes, patterns, statistics and how a match went. ' +
        'For other questions, add your Claude API key in Settings.'
      note = null
    }

    // Not capturing: nobody is mid-match in front of the coach, so answer directly.
    if (!this.worker || !this.source) {
      this.patchQa(id, { status: 'answered', answer: text, author, note, costUsd })
      // Asked out loud: answer out loud.
      if (via === 'voice' && !settings.muted) this.speech.enqueue({ id: `answer-${id}`, text, category: 'post_event', priority: 'normal', expiresAt: null })
      return
    }
    const now = this.source.now()
    this.patchQa(id, { status: 'thinking', answer: text, author, note, costUsd, topic: `answer:${now}` })
    this.post({ type: 'answer', question: q, text, author, now, ...(lookup ? { lookup } : {}) })
  }

  /** DayZ: set where the player is (null to forget). */
  setSpot(spot: (Spot & { readonly map: DayzMapId }) | null): void {
    this.placeSpot(spot)
  }

  // Your pace: the last spot you set and when, to time the trip to the next one.
  private lastSpot: { x: number; y: number; map: DayzMapId; at: number } | null = null

  /** Set the spot, and learn the player's pace from the time since the last one (a fair trip only). */
  private placeSpot(spot: (Spot & { readonly map: DayzMapId }) | null): void {
    this.set({ spot })
    if (!spot) return
    const now = Date.now()
    const last = this.lastSpot
    this.lastSpot = { x: spot.x, y: spot.y, map: spot.map, at: now }
    if (!last || last.map !== spot.map) return
    const d = distance(last, spot)
    // The estimate at the default pace (times are divided by the learned pace).
    const expected = straightSeconds(d, 'foot', false, lineHills(spot.map, last, spot)) * getFootPace()
    const k = paceSample(expected, (now - last.at) / 1000, d)
    if (k === null) return
    const pace = [...this.state.pace, k].slice(-20)
    setFootPace(learnedPace(pace) ?? 1)
    this.set({ pace })
    void this.saveMarks(this.state.marks)
  }

  /** Forget the learned pace (back to the estimate). */
  resetPace(): void {
    setFootPace(1)
    this.set({ pace: [] })
    void this.saveMarks(this.state.marks)
  }

  /** DayZ: tick or untick a kit item. */
  setKit(id: string, has: boolean): void {
    const kit = new Set(this.state.kit)
    if (has) kit.add(id)
    else kit.delete(id)
    this.set({ kit: [...kitFrom([...kit].join(','))] })
  }

  /** What the companion knows of the player: their spot, kit, map and marks. */
  private companionContext(): CompanionContext {
    const context = this.state.report?.profileId === 'dayz' ? this.state.report.context : {}
    const now = Date.now()
    // The map: the one the spot is on, else the one chosen or read.
    const map = this.state.spot?.map ?? mapPreference({ ...(this.settings?.context.dayz ?? {}), ...context }) ?? 'chernarus'
    const prefs = this.settings?.context.dayz ?? {}
    return { spot: this.state.spot, kit: this.state.kit, map, marks: liveMarks(this.state.marks, now), now, beginner: prefs.level === 'New to DayZ', restarts: parseRestarts(String(prefs.restarts ?? '')) }
  }

  // --- HUNGER: raid clock, raid notes, pins and map pictures ---------------------------------

  /** The map being raided: the one read on a loading screen, else the setting. */
  hungerMap(): string {
    const read = this.state.report?.profileId === 'hunger' ? this.state.report.context.mapName : undefined
    const set = this.settings?.context.hunger?.map
    return mapIdFrom(typeof read === 'string' ? read : null) ?? mapIdFrom(typeof set === 'string' ? set : null) ?? HUNGER_MAPS[0]?.id ?? 'map'
  }

  private hungerContext(): HungerCtx {
    const map = this.hungerMap()
    const minutes = Number(this.settings?.context.hunger?.raidMinutes ?? 25)
    return { now: Date.now(), map, raid: this.state.raidClock, raidMinutes: Number.isFinite(minutes) && minutes > 0 ? minutes : null, notes: this.state.raidNotes, pins: livePins(this.state.pins.filter((p) => p.game === 'hunger'), Date.now()), hasPicture: !!this.state.mapPictures[map], party: partyFrom(this.settings?.context.hunger?.party), me: this.state.myPos[map] ?? null, widthM: this.state.mapScales[map] ?? null, aspect: this.mapAspects.get(map) ?? null, weapon: typeof this.state.report?.context.weaponInHands === 'string' ? this.state.report.context.weaponInHands : null }
  }

  /** The app saves settings; the session asks it to (a party size said out loud). */
  settingsPatcher: ((patch: Partial<CoachSettings>) => void) | null = null

  /** HUNGER: solo, duo or trio (the Companion's buttons, Coach settings, or said out loud). */
  setParty(p: Party): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), party: PARTY_NAMES[p] } } })
  }

  private applyHungerSaid(told: NonNullable<ReturnType<typeof hungerSaid>>): void {
    if (told.type === 'party') this.setParty(told.party)
    else if (told.type === 'me') this.setMyPos('hunger', this.hungerMap(), told.at)
    else if (told.type === 'raid') this.setRaidClock(told.clock)
    else if (told.type === 'note') {
      this.set({ raidNotes: [...this.state.raidNotes, told.note].slice(-50) })
      if (told.pin) this.addPin(told.pin)
    } else if (told.type === 'pin') this.addPin(told.pin)
    else if (told.type === 'place') {
      this.set({ pendingPin: { kind: told.draft.kind, label: told.draft.label, loot: told.draft.loot, where: told.draft.where, map: this.hungerMap() } })
      if (told.draft.where) this.set({ raidNotes: [...this.state.raidNotes, { id: uid('note'), kind: 'note', where: told.draft.where, text: told.draft.label, at: Date.now() } as RaidNote].slice(-50) })
    }
  }

  /** Start (or stop, with null) the raid clock; a new raid starts new notes. */
  setRaidClock(clock: RaidClock | null): void {
    this.set(clock && !this.state.raidClock ? { raidClock: clock, raidNotes: [] } : { raidClock: clock })
  }

  clearRaidNotes(): void {
    this.set({ raidNotes: [] })
  }

  private checkRaidClock(prev: number, now: number): void {
    const clock = this.state.raidClock
    const settings = this.settings
    if (!clock || !settings) return
    if (now > clock.endsAt + 120_000) {
      this.set({ raidClock: null })
      return
    }
    const due = raidWarningDue(clock, prev, now)
    if (due === null) return
    const text = raidWarningText(due)
    this.set({ restartNotice: { text, at: now } })
    // A clock the player started, not anything read from the game: said unless muted or in a tournament.
    if (!settings.muted && !settings.tournament) this.speech.enqueue({ id: uid('raid'), text, category: 'post_event', priority: 'high', expiresAt: null })
  }

  private async loadHunger(): Promise<void> {
    const book = await this.bridge.loadDoc('pins', 'hunger').catch(() => null)
    const pins = isPinBook(book) ? livePins(book.pins, Date.now()) : []
    const pictures: Record<string, { url: string; kept: boolean }> = { ...this.state.mapPictures }
    for (const m of HUNGER_MAPS) {
      if (pictures[m.id]) continue
      const png = await this.bridge.loadOverhead('hunger', m.id).catch(() => null)
      if (png) {
        const blob = new Blob([new Uint8Array(png)], { type: 'image/png' })
        pictures[m.id] = { url: URL.createObjectURL(blob), kept: true }
        this.measureShape(m.id, blob)
        this.mapBlobs.set(m.id, blob)
        this.savedGrays.delete(m.id)
      }
    }
    if (this.profile?.id === 'hunger') this.set({ pins: [...this.state.pins.filter((p) => p.game !== 'hunger'), ...pins], mapPictures: pictures, mapScales: isPinBook(book) ? { ...(book.scales ?? {}) } : {}, myPos: isPinBook(book) ? { ...(book.me ?? {}) } : {} })
  }

  private async savePins(game: string): Promise<void> {
    const extra = game === this.profile?.id ? { ...(Object.keys(this.state.mapScales).length ? { scales: this.state.mapScales } : {}), ...(Object.keys(this.state.myPos).length ? { me: this.state.myPos } : {}) } : {}
    await this.bridge.saveDoc('pins', game, { version: 1, pins: livePins(this.state.pins.filter((p) => p.game === game), Date.now()), ...extra }).catch(() => false)
  }

  addPin(p: Pin): void {
    this.set({ pins: [...this.state.pins, p], pendingPin: null })
    void this.savePins(p.game)
  }

  removePins(ids: readonly string[]): void {
    const gone = this.state.pins.filter((p) => ids.includes(p.id))
    if (!gone.length) return
    this.set({ pins: this.state.pins.filter((p) => !ids.includes(p.id)) })
    for (const g of new Set(gone.map((p) => p.game))) void this.savePins(g)
  }

  /** "Paid off again": count a visit to a loot pin. */
  bumpPin(id: string): void {
    const p = this.state.pins.find((x) => x.id === id)
    if (!p) return
    this.set({ pins: this.state.pins.map((x) => (x.id === id ? { ...x, hits: (x.hits ?? 0) + 1 } : x)) })
    void this.savePins(p.game)
  }

  /** Open one of the allowed official pages (the press kit) in the browser. */
  openLink(url: string): Promise<boolean> {
    return this.bridge.openLink(url).catch(() => false)
  }

  // Each map picture's shape (height / width), noted when it loads, for distances said out loud.
  private readonly mapAspects = new Map<string, number>()
  noteMapShape(map: string, w: number, h: number): void {
    if (w > 0 && h > 0) this.mapAspects.set(map, h / w)
  }

  private measureShape(map: string, blob: Blob): void {
    if (typeof createImageBitmap !== 'function') return
    void createImageBitmap(blob).then(
      (b) => (this.noteMapShape(map, b.width, b.height), b.close()),
      () => undefined,
    )
  }

  /** A map picture's full width in metres (null forgets it). */
  setMapScale(game: string, map: string, widthM: number | null): void {
    const { [map]: _old, ...rest } = this.state.mapScales
    this.set({ mapScales: widthM && widthM > 1 && widthM < 100_000 ? { ...rest, [map]: Math.round(widthM) } : rest })
    void this.savePins(game)
  }

  /** Where the player is on a map picture (null forgets it). */
  setMyPos(game: string, map: string, p: { x: number; y: number } | null): void {
    const { [map]: _old, ...rest } = this.state.myPos
    this.set({ myPos: p ? { ...rest, [map]: { x: Math.min(1, Math.max(0, p.x)), y: Math.min(1, Math.max(0, p.y)) } } : rest })
    void this.savePins(game)
  }

  /** Start placing a pin of a kind (null cancels). */
  startPin(kind: PinKind | null, label: string, map: string): void {
    this.set({ pendingPin: kind ? { kind, label, loot: [], where: null, map } : null })
  }

  placePendingPin(game: string, x: number, y: number): Pin | null {
    const d = this.state.pendingPin
    if (!d) return null
    const p = makePin(game, d.map, x, y, d.kind, d.label, Date.now(), { note: d.where ?? undefined, loot: d.loot })
    this.addPin(p)
    return p
  }

  pinsCode(ids: readonly string[]): string {
    return pinCode(this.state.pins.filter((p) => ids.includes(p.id)))
  }

  importPins(code: string): number | null {
    const got = readPinCode(code, Date.now())
    if (!got) return null
    const fresh = got.filter((g) => !this.state.pins.some((p) => p.game === g.game && p.map === g.map && Math.abs(p.x - g.x) < 0.002 && Math.abs(p.y - g.y) < 0.002 && p.kind === g.kind))
    if (fresh.length) {
      this.set({ pins: [...this.state.pins, ...fresh] })
      for (const g of new Set(fresh.map((p) => p.game))) void this.savePins(g)
    }
    return fresh.length
  }

  /**
   * A map picture: kept (saved on this PC) when it came from a file the player chose; held for
   * this session only when it came from the screen (captured frames are never written to disk).
   */
  async setMapPicture(game: string, map: string, png: Blob, keep: boolean): Promise<boolean> {
    if (keep) {
      const ok = await this.bridge.saveOverhead(game, map, new Uint8Array(await png.arrayBuffer())).catch(() => false)
      if (!ok) return false
    }
    const old = this.state.mapPictures[map]
    if (old) URL.revokeObjectURL(old.url)
    this.measureShape(map, png)
    this.mapBlobs.set(map, png)
    this.savedGrays.delete(map)
    this.set({ mapPictures: { ...this.state.mapPictures, [map]: { url: URL.createObjectURL(png), kept: keep } } })
    return true
  }

  async forgetMapPicture(game: string, map: string): Promise<void> {
    const old = this.state.mapPictures[map]
    if (old?.kept) await this.bridge.deleteOverhead(game, map).catch(() => undefined)
    if (old) URL.revokeObjectURL(old.url)
    const { [map]: _gone, ...rest } = this.state.mapPictures
    this.mapBlobs.delete(map)
    this.savedGrays.delete(map)
    this.set({ mapPictures: rest })
  }

  // --- HUNGER live map: your marker on the in-game map, onto your saved picture ---------------

  private mapBlobs = new Map<string, Blob>()
  private savedGrays = new Map<string, Promise<Gray | null>>()
  private locating = false
  private lastLocate = 0

  private savedGray(map: string): Promise<Gray | null> | null {
    const blob = this.mapBlobs.get(map)
    if (!blob) return null
    let g = this.savedGrays.get(map)
    if (!g) {
      g = grayOfBlob(blob)
      this.savedGrays.set(map, g)
    }
    return g
  }

  /** Where the in-game map is on the screen (fractions of the frame); the whole frame when not set. */
  mapBox(): Box {
    return parseBox(this.settings?.context.hunger?.mapBox) ?? WHOLE
  }

  setMapBox(b: Box | null): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), mapBox: b ? boxText(b) : '' } } })
  }

  /** May your position from the screen show during an expedition? Your choice; otherwise it waits for the end. */
  private liveAllowed(): boolean {
    const phase = this.state.status?.visible.phase
    return this.settings?.context.hunger?.livePosition === 'Live (my decision)' || !(phase === 'round' || phase === 'combat')
  }

  /** The marker (fractions of the frame) on the map picture: crop, find the view on your saved picture, place yourself. */
  private async liveLocate(markerX: number, markerY: number): Promise<void> {
    const now = Date.now()
    if (this.locating || now - this.lastLocate < 2500) return
    this.locating = true
    this.lastLocate = now
    try {
      const frame = this.state.source?.kind === 'screen' ? await this.snapshot(2560) : null
      if (!frame) return
      const box = this.mapBox()
      const mx = (markerX - box.x) / box.w
      const my = (markerY - box.y) / box.h
      const crop = await cropFrame(frame.jpeg, box)
      if (!crop) return
      const map = this.hungerMap()
      const inside = mx >= 0 && mx <= 1 && my >= 0 && my <= 1
      let pos: { x: number; y: number } | null = inside ? { x: mx, y: my } : null
      let aligned = false
      const saved = this.savedGray(map)
      if (saved) {
        const g = await saved
        const fit = g ? await fitView(crop.gray, g, () => new Promise((r) => setTimeout(r, 0))) : null
        if (g && usableFit(fit) && pos) {
          const p = onSaved(fit, pos.x * crop.gray.w, pos.y * crop.gray.h)
          pos = { x: p.x / g.w, y: p.y / g.h }
          aligned = pos.x >= 0 && pos.x <= 1 && pos.y >= 0 && pos.y <= 1
          if (!aligned) pos = null
        } else if (g && usableFit(fit)) aligned = true
      } else {
        // No saved picture: the live map is the picture for this session (frames are never saved).
        await this.setMapPicture('hunger', map, crop.png, false)
        aligned = true
      }
      const old = this.state.liveView[map]
      if (old) URL.revokeObjectURL(old.url)
      const view = { url: URL.createObjectURL(crop.png), pos: inside ? { x: mx, y: my } : null, at: now, aligned }
      const note = !inside ? 'Map open, but your marker was not inside the map area. Check Set map area.' : aligned ? 'Found you on your map.' : 'Map seen, but it did not line up with your saved picture: showing the live view.'
      this.set({ liveView: { ...this.state.liveView, [map]: view }, liveNote: note })
      if (pos && aligned) {
        if (this.liveAllowed()) this.setMyPos('hunger', map, pos)
        else this.set({ heldPos: { map, pos, at: now }, liveNote: 'Position read from your map; it shows when the expedition ends (Coach settings: live is your choice).' })
      }
    } finally {
      this.locating = false
    }
  }

  /** Watch for the in-game map: screen reading looks every few seconds while capturing (it spends; off = only when asked). */
  setWatchMap(on: boolean): void {
    const v = this.settings?.vision ?? {}
    this.settingsPatcher?.({ vision: { ...v, hunger: { ...(v.hunger ?? {}), onDemand: !on } } })
  }

  watchingMap(): boolean {
    return this.settings?.vision?.hunger?.onDemand === false
  }

  /** "Locate me": one look at the screen now (the in-game map should be open), then place yourself. */
  async locateNow(): Promise<string> {
    if (this.state.source?.kind !== 'screen') return 'Start capture first, open the in-game map, then press Locate me.'
    const seen = await this.lookNow()
    const c = this.state.report?.profileId === 'hunger' ? this.state.report.context : {}
    if (!seen) return 'Could not look at the screen just now (screen reading needs your Claude key in Settings).'
    if (c.mapOpen !== 'open') return 'The in-game map does not look open. Open it (so your marker shows) and press Locate me again.'
    if (typeof c.markerX !== 'number' || typeof c.markerY !== 'number') return 'The map is open, but your own marker was not found. Click where you are on the Map tab instead.'
    this.lastLocate = 0
    await this.liveLocate(c.markerX, c.markerY)
    return this.state.liveNote ?? 'Done.'
  }

  /** The current screen frame (while capturing), to crop the in-game map out of; kept in memory only. */
  async screenFrame(): Promise<Blob | null> {
    const shot = this.state.source?.kind === 'screen' ? await this.snapshot(2560) : null
    return shot ? new Blob([shot.jpeg], { type: 'image/jpeg' }) : null
  }

  // --- DayZ map marks ------------------------------------------------------------------------

  private async saveMarks(marks: readonly Mark[]): Promise<void> {
    if (this.profile?.id !== 'dayz') return
    await this.bridge.saveDoc('marks', 'dayz', { version: 1, marks: liveMarks(marks, Date.now()), ...(this.state.pace.length ? { pace: this.state.pace } : {}) }).catch(() => false)
  }

  /** Add one of the player's marks (and keep it). */
  addMark(m: Mark): void {
    const marks = [...liveMarks(this.state.marks, Date.now()), m]
    this.set({ marks, pendingMark: null })
    void this.saveMarks(marks)
  }

  /** Remove marks by id. */
  removeMarks(ids: readonly string[]): void {
    if (!ids.length) return
    const marks = this.state.marks.filter((m) => !ids.includes(m.id))
    this.set({ marks })
    void this.saveMarks(marks)
  }

  /** Start placing a mark: the next click on a map puts it there. Null cancels. */
  startMark(kind: MarkKind | null, label?: string, map: DayzMapId = 'chernarus'): void {
    this.set({ pendingMark: kind ? { kind, label: label?.trim() || MARK_INFO[kind].label, map } : null })
  }

  /** Mark a spot on the map as one of the kinds (from the map's "Mark as…"). */
  markAt(p: { x: number; y: number; label: string }, kind: MarkKind, map: DayzMapId): Mark {
    const m = makeMark({ kind, label: MARK_INFO[kind].label }, { x: p.x, y: p.y, where: p.label }, map, Date.now())
    this.addMark(m)
    return m
  }

  /** The click that places the waiting mark. */
  placePendingMark(p: { x: number; y: number; label: string }, map: DayzMapId): Mark | null {
    const d = this.state.pendingMark
    if (!d) return null
    const m = makeMark(d, { x: p.x, y: p.y, where: p.label }, map, Date.now())
    this.addMark(m)
    return m
  }

  /** Traders and places pasted as a list (one per line: "Name: grid or town"); what was added and what was skipped. */
  importPlaces(text: string, map: DayzMapId): { added: number; skipped: readonly string[] } {
    const { marks: got, skipped } = parsePlaceList(text, mapOf({ map }), Date.now())
    const fresh = got.filter((g) => !this.state.marks.some((m) => m.label.toLowerCase() === g.label.toLowerCase() && m.map === g.map))
    if (fresh.length) {
      const marks = [...this.state.marks, ...fresh]
      this.set({ marks })
      void this.saveMarks(marks)
    }
    return { added: fresh.length, skipped }
  }

  /** A code for friends with the marks chosen (all when none given). */
  marksCode(ids?: readonly string[]): string {
    return shareCode(ids ? this.state.marks.filter((m) => ids.includes(m.id)) : this.state.marks)
  }

  /** Add a friend's marks from their code: how many, or null when it is not a code. */
  importMarks(code: string): number | null {
    const got = readShareCode(code, Date.now())
    if (!got) return null
    const fresh = got.filter((g) => !this.state.marks.some((m) => m.kind === g.kind && m.x === g.x && m.y === g.y && m.label === g.label))
    if (fresh.length) {
      const marks = [...this.state.marks, ...fresh]
      this.set({ marks })
      void this.saveMarks(marks)
    }
    return fresh.length
  }

  /** One open question to Claude with the companion's tools (src/core/dayz/companion.ts runs the loop). */
  private async companionTurn(id: string, q: string, profile: GameProfile): Promise<{ ok: true; text: string; costUsd: number; tools: string[] } | { ok: false; error: string }> {
    const effects: ToolEffects = {
      setSpot: (s) => this.placeSpot({ ...s, map: mapOf(s).id }),
      setKit: (have, lost) => {
        const kit = new Set(this.state.kit)
        have.forEach((k) => kit.add(k))
        lost.forEach((k) => kit.delete(k))
        this.set({ kit: [...kitFrom([...kit].join(','))] })
      },
      addMark: (m) => this.addMark(m),
      removeMarks: (ids) => this.removeMarks(ids),
    }
    const r = await companionTurn({
      question: q,
      history: this.state.conversation.filter((e) => e.id !== id && e.status === 'answered' && e.answer).map((e) => ({ question: e.question, answer: e.answer! })),
      ctx: this.companionContext(),
      topic: this.topic,
      profile,
      effects,
      chat: (messages) => this.bridge.companionChat({ profileId: profile.id, messages: messages as readonly CompanionMessage[] }).catch((err: unknown) => ({ ok: false as const, error: String(err) })),
      onCard: (card) => this.patchQa(id, { card }),
    })
    if (r.ok) this.topic = r.topic
    return r
  }

  /** "I'm at …" or "I found …": the reply (and its card), after updating the spot or the kit; null for anything else. */
  private dayzSaid(q: string): { text: string; card: Card | null } | null {
    const spot = parseSetSpot(q, this.companionContext().map)
    if (spot) {
      const map = mapOf(spot)
      this.placeSpot({ ...spot, map: map.id })
      const info = pointInfo(map, spot)
      const heads = aroundLine(liveMarks(this.state.marks, Date.now()), spot, map.id, Date.now())
      return { text: `Got it: you're at ${spot.label}${map.id !== 'chernarus' ? ` on ${map.name}` : ''}. ${info.line}${heads ? ` ${heads}` : ''} Ask "what now?" or "take me to the nearest water".`, card: { type: 'map', map: map.id, title: 'You', focus: { x: spot.x, y: spot.y, label: spot.label } } }
    }
    const kit = parseKitUpdate(q)
    if (kit) {
      const have = new Set(this.state.kit)
      kit.have.forEach((k) => have.add(k))
      kit.lost.forEach((k) => have.delete(k))
      this.set({ kit: [...kitFrom([...have].join(','))] })
      const names = [...kit.have, ...kit.lost].map((k) => KIT.find((x) => x.id === k)!.label.toLowerCase())
      return { text: `${kit.have.length ? 'Ticked' : 'Unticked'}: ${names.join(', ')}. ${kitLine(have)}`, card: { type: 'kit', have: KIT.filter((k) => have.has(k.id)).map((k) => k.label), missing: KIT.filter((k) => !have.has(k.id)).map((k) => k.label) } }
    }
    // Marks: "I saw two players near Gorka", "my base is …", "parked the car here", "clear sightings".
    const ctx = this.companionContext()
    const said = markSaid(q, { spot: ctx.spot, map: ctx.map, marks: this.state.marks, now: Date.now() })
    if (said?.type === 'add') {
      this.addMark(said.mark)
      return { text: said.text, card: { type: 'map', map: said.mark.map, title: said.mark.label, focus: { x: said.mark.x, y: said.mark.y, label: said.mark.label } } }
    }
    if (said?.type === 'pick') {
      this.set({ pendingMark: { ...said.draft, map: ctx.map } })
      return { text: said.text, card: { type: 'pick', map: ctx.map, title: `Mark: ${said.draft.label}`, kind: said.draft.kind, label: said.draft.label } }
    }
    if (said?.type === 'remove') {
      this.removeMarks(said.ids)
      return { text: said.text, card: null }
    }
    return null
  }

  /** Screen reading is on and set to look only when asked. */
  lookingOnlyWhenAsked(): boolean {
    return !!this.worker && !!this.profile && !!this.settings && this.visionEnabled && visionPrefsFor(this.profile, this.settings).onDemand
  }

  /** Look-when-asked: one look at the screen now. Resolves true once its readings are in, false if it could not be made in time. */
  lookNow(timeoutMs = 15_000): Promise<boolean> {
    if (!this.worker) return Promise.resolve(false)
    const requestId = ++this.lookSeq
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        this.looks.delete(requestId)
        resolve(false)
      }, timeoutMs)
      this.looks.set(requestId, (ok) => {
        clearTimeout(timer)
        resolve(ok)
      })
      this.post({ type: 'look-now', requestId })
    })
  }

  /** The latest cloud status (questions heard while always listening are asked with it). */
  setCloud(cloud: CloudStatus): void {
    this.cloud = cloud
  }

  // --- Voice input (src/ui/voiceInput.ts) -------------------------------------------------

  /** Ready check: resolves true when the talk key reaches the app within 15 s (nothing is recorded). */
  testTalkKey(): Promise<boolean> {
    return this.voice.testTalkKey()
  }

  /** Ready check: open the microphone for a moment and report the loudest level heard (0..1). */
  testMic(): Promise<{ ok: true; peak: number } | { ok: false; error: string }> {
    return this.voice.testMic()
  }

  /** The talk key: a press starts recording; the next tap, or letting go of a held key, asks. */
  talkKey(action: 'start' | 'stop', cloud: CloudStatus): Promise<void> {
    return this.voice.talkKey(action, cloud)
  }

  /** The talk button: first click starts recording, the second stops and asks. */
  toggleTalk(cloud: CloudStatus): Promise<void> {
    return this.voice.toggleTalk(cloud)
  }

  cancelTalk(): void {
    this.voice.cancelTalk()
  }

  /** Pause or resume always-listening from the top bar (not saved: it is on again next time). */
  setListeningPaused(paused: boolean): void {
    this.voice.setPaused(paused)
  }

  /** Try opening the microphone again after a problem. */
  retryListening(): void {
    this.voice.retry()
  }

  /** Input level for the meter in Settings (0..1), or null when not listening. */
  listenLevel(): { level: number; threshold: number; speaking: boolean } | null {
    return this.voice.level()
  }

  clearConversation(): void {
    this.set({ conversation: [] })
  }

  // --- Marked moments ------------------------------------------------------------------

  /** Bookmark the current screen to ask about after the match (the "mark" key). */
  async markMoment(): Promise<void> {
    if (!this.worker || !this.source) {
      this.flash('Start capture to mark moments.')
      return
    }
    const at = this.source.now()
    const shot = this.state.source?.kind === 'screen' ? await this.snapshot(1024) : null
    const id = uid('moment')
    if (shot) this.momentImages.set(id, shot.jpeg)
    const st = this.state.status
    const moment: Moment = {
      id,
      at,
      markedAt: new Date().toISOString(),
      imageUrl: shot ? URL.createObjectURL(new Blob([shot.jpeg], { type: 'image/jpeg' })) : null,
      context: { score: st?.score ?? null, screen: st?.vision.screen?.name ?? null, phase: st?.visible.phase ?? null },
      note: null,
      review: { status: 'idle', text: null, costUsd: 0 },
    }
    const moments = this.capMoments([...this.state.moments, moment])
    this.set({
      moments,
      timeline: [...this.state.timeline, { type: 'notice', at, level: 'info', text: 'You marked this moment. Review it after the match.' }],
    })
    this.flash(`Moment marked${this.settings?.voiceInput ? ' — press your talk key to add what you were thinking' : ''}.`)
    tone('mark')
  }

  /**
   * Ask Claude to review a marked moment: the screenshot, the player's note and
   * the session data. During restricted play this waits until the match ends.
   */
  async reviewMoment(id: string, cloud: CloudStatus): Promise<void> {
    const profile = this.profile
    const settings = this.settings
    const m = this.state.moments.find((x) => x.id === id)
    if (!profile || !settings || !m || m.review.status === 'reviewing') return
    const blocked = this.reviewBlocked()
    if (blocked) {
      this.flash(blocked)
      return
    }
    if (!(cloud.available && cloud.settings.enabled && cloud.key.set)) {
      this.patchMoment(id, { review: { status: 'error', text: 'Reviewing a moment needs cloud features (Settings).', costUsd: 0 } })
      return
    }
    this.patchMoment(id, { review: { status: 'reviewing', text: null, costUsd: 0 } })
    const report = this.state.report?.profileId === profile.id ? this.state.report : emptyReport(profile)
    const policy = policyFor(profile, settings)
    const digest = buildDigest({
      profile,
      modeLabel: profile.modes.find((x) => x.id === settings.profileModeId)?.label ?? null,
      policyLine: `${statusLabel(policy.status)}. ${policy.reasons[0] ?? ''}`,
      report,
      history: settings.saveTendencies ? this.state.history : [],
      notes: this.state.notes,
      research: this.state.research,
    })
    const ctx = [
      m.context.score ? `Score at the time: ${m.context.score.player}-${m.context.score.opponent}.` : '',
      m.context.screen ? `Screen: ${m.context.screen}.` : '',
      m.note ? `The player said: "${m.note}".` : 'The player did not add a note; work out the decision from the screen.',
    ]
      .filter(Boolean)
      .join(' ')
    const image = this.momentImages.get(id)
    const r = await this.bridge
      .ask({ profileId: profile.id, question: ctx, digest, review: true, ...(image ? { image } : {}) })
      .catch((err: unknown) => ({ ok: false as const, error: String(err) }))
    if (!r.ok) {
      this.patchMoment(id, { review: { status: 'error', text: r.error, costUsd: 0 } })
      return
    }
    this.patchMoment(id, { review: { status: 'done', text: r.text, costUsd: r.costUsd } })
    if (!settings.muted) this.speech.enqueue({ id: `review-${id}`, text: r.text, category: 'post_event', priority: 'normal', expiresAt: null })
  }

  /**
   * The coach's review of this session: built on this computer from the
   * findings and the playbook straight away; when cloud features are on and
   * the player asks for it, Claude writes a deeper one from the same data.
   */
  async reviewSession(cloud: CloudStatus, opts: { deep: boolean }): Promise<void> {
    const profile = this.profile
    const settings = this.settings
    if (!profile || !settings || this.state.review.status === 'working') return
    const blocked = this.reviewBlocked()
    if (blocked) {
      this.flash(blocked)
      return
    }
    const report = this.state.report?.profileId === profile.id ? this.state.report : emptyReport(profile)
    const local = localReview(profile, report)
    const canDeep = cloud.available && cloud.settings.enabled && cloud.key.set
    if (!opts.deep || !canDeep) {
      this.set({ review: { status: 'ready', review: local, note: opts.deep ? 'Claude reviews need cloud features (Settings); this one was built on this computer.' : null, costUsd: 0 } })
      return
    }
    this.set({ review: { status: 'working', review: local, note: null, costUsd: 0 } })
    const policy = policyFor(profile, settings)
    const digest = buildDigest({
      profile,
      modeLabel: profile.modes.find((x) => x.id === settings.profileModeId)?.label ?? null,
      policyLine: `${statusLabel(policy.status)}. ${policy.reasons[0] ?? ''}`,
      report,
      history: settings.saveTendencies ? this.state.history : [],
      notes: this.state.notes,
      research: this.state.research,
    })
    const r = await this.bridge.reviewMatch({ profileId: profile.id, digest }).catch((err: unknown) => ({ ok: false as const, error: String(err) }))
    if (this.profile?.id !== profile.id) return
    this.set({
      review: r.ok
        ? { status: 'ready', review: r.review, note: null, costUsd: r.costUsd }
        : { status: 'ready', review: local, note: `Claude's review failed (${r.error}); this one was built on this computer.`, costUsd: 0 },
    })
  }

  /** Read the review aloud (replacing anything the coach is saying). */
  readReview(): void {
    const r = this.state.review.review
    if (!r || this.settings?.muted) return
    this.speech.stopAll()
    this.speech.enqueue({ id: uid('review'), text: reviewSpeech(r), category: 'post_event', priority: 'normal', expiresAt: null })
  }

  /** Why a moment cannot be reviewed right now (restricted live play), or null. */
  reviewBlocked(): string | null {
    const st = this.state.status
    if (!this.worker || !st) return null
    if (st.window === 'during_play' && !st.policy.scope.includes('live')) return 'Moment reviews open after the match in this mode, so they never coach you mid-game where that is not allowed.'
    if (st.window === 'round_break' && !st.policy.scope.includes('round_break') && !st.policy.scope.includes('live')) return 'Moment reviews open after the match in this mode.'
    return null
  }

  deleteMoment(id: string): void {
    const m = this.state.moments.find((x) => x.id === id)
    if (m) this.dropMomentImage(m)
    this.set({ moments: this.state.moments.filter((x) => x.id !== id) })
  }

  clearMoments(): void {
    for (const m of this.state.moments) this.dropMomentImage(m)
    if (this.state.moments.length) this.set({ moments: [] })
  }

  /** At most MOMENTS_CAP marked and AUTO_MOMENTS_CAP automatic moments: the oldest of a kind go first. */
  private capMoments(moments: Moment[]): Moment[] {
    let out = moments
    for (const [auto, cap] of [
      [false, MOMENTS_CAP],
      [true, AUTO_MOMENTS_CAP],
    ] as const) {
      while (out.filter((m) => !!m.auto === auto).length > cap) {
        const oldest = out.find((m) => !!m.auto === auto)!
        this.dropMomentImage(oldest)
        out = out.filter((m) => m !== oldest)
      }
    }
    return out
  }

  /** A death or lost fight: a snapshot from the frame it was read from (real play with screen reading only). */
  private async autoMoment(ev: GameEvent): Promise<void> {
    const profile = this.profile
    if (!profile || !this.settings?.autoMoments || this.sourceKind !== 'screen') return
    const info = autoMomentFor(profile, ev)
    if (!info) return
    const frame = this.recentFrames.take(ev.at)
    if (!frame) return
    const jpeg = await downscaleJpeg(frame, AUTO_MOMENT_WIDTH)
    const id = uid('auto')
    this.momentImages.set(id, jpeg)
    const st = this.state.status
    const moment: Moment = {
      id,
      at: ev.at,
      markedAt: new Date().toISOString(),
      imageUrl: URL.createObjectURL(new Blob([jpeg], { type: 'image/jpeg' })),
      context: { score: st?.score ?? null, screen: st?.vision.screen?.name ?? null, phase: st?.visible.phase ?? null },
      note: null,
      review: { status: 'idle', text: null, costUsd: 0 },
      auto: info,
    }
    this.set({ moments: this.capMoments([...this.state.moments, moment]) })
  }

  private dropMomentImage(m: Moment): void {
    if (m.imageUrl) URL.revokeObjectURL(m.imageUrl)
    this.momentImages.delete(m.id)
  }

  private noteOnRecentMoment(text: string): void {
    const last = this.state.moments.filter((m) => !m.auto).at(-1)
    if (!last || last.note || !this.source || this.source.now() - last.at > MOMENT_NOTE_WINDOW_MS) return
    this.patchMoment(last.id, { note: text.slice(0, 300) })
  }

  private patchMoment(id: string, patch: Partial<Moment>): void {
    this.set({ moments: this.state.moments.map((m) => (m.id === id ? { ...m, ...patch } : m)) })
  }

  /** The latest captured frame as a JPEG (whole screen, downscaled), or null (no frames, e.g. a replay). */
  private snapshot(maxWidth: number): Promise<{ jpeg: ArrayBuffer; frameAt: number } | null> {
    if (!this.worker) return Promise.resolve(null)
    const requestId = ++this.snapshotSeq
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        this.snapshots.delete(requestId)
        resolve(null)
      }, 3000)
      this.snapshots.set(requestId, (s) => {
        clearTimeout(timer)
        resolve(s)
      })
      this.post({ type: 'snapshot', requestId, maxWidth })
    })
  }

  private flash(text: string): void {
    if (this.toastTimer) clearTimeout(this.toastTimer)
    this.set({ toast: text })
    this.toastTimer = setTimeout(() => this.set({ toast: null }), 4000)
  }

  private pushQa(e: QaEntry): void {
    this.set({ conversation: [...this.state.conversation, e].slice(-CONVERSATION_CAP) })
  }

  private patchQa(id: string, patch: Partial<QaEntry>): void {
    this.set({ conversation: this.state.conversation.map((e) => (e.id === id ? { ...e, ...patch } : e)) })
  }

  // --- Worker output ------------------------------------------------------------

  private post(msg: ToWorker, transfer: Transferable[] = []): void {
    this.worker?.postMessage(msg, transfer)
  }

  private onWorker(msg: FromWorker): void {
    switch (msg.type) {
      case 'error':
        this.set({ error: msg.message })
        return
      case 'vision-frame':
        void this.relayVision(msg.frameAt, msg.jpeg)
        return
      case 'screens':
        void this.bridge.saveScreens(msg.catalog).catch(() => false)
        return
      case 'hud-book':
        // Only from real play: a demo's digits are not the player's HUD.
        if (this.profile && this.sourceKind === 'screen') void this.bridge.saveHudBook(this.profile.id, msg.book).catch(() => false)
        return
      case 'mosaic': {
        // The source is already gone when the last map of a session arrives.
        const real = this.sourceKind === 'screen'
        const shown: ShownMosaic = real ? msg.mosaic : { ...msg.mosaic, synthetic: true }
        const key = msg.mosaic.map.toLowerCase()
        this.set({ mosaics: { ...this.state.mosaics, [key]: shown } })
        // On disk at most every 30 s while playing, and always the last one of a session.
        const now = Date.now()
        if (real && this.profile && (!this.source || now - (this.mosaicSavedAt.get(key) ?? 0) >= 30_000)) {
          this.mosaicSavedAt.set(key, now)
          void this.bridge.saveMosaic(this.profile.id, msg.mosaic).catch(() => false)
        }
        return
      }
      case 'snapshot': {
        const resolve = this.snapshots.get(msg.requestId)
        this.snapshots.delete(msg.requestId)
        resolve?.(msg.jpeg ? { jpeg: msg.jpeg, frameAt: msg.frameAt } : null)
        return
      }
      case 'look-done': {
        const resolve = this.looks.get(msg.requestId)
        this.looks.delete(msg.requestId)
        resolve?.(msg.ok)
        return
      }
      case 'stopped':
        return
      case 'output':
        break
    }
    if (msg.frameDone) this.inFlight = Math.max(0, this.inFlight - 1)

    const patch: Mutable<SessionState> = {}
    // DayZ: a road sign read adds its town to this life's trail; the end of a life closes it.
    if (this.profile?.id === 'dayz' && (msg.report || msg.matches.length)) {
      const context = msg.report?.context ?? this.state.report?.context ?? {}
      const sign = typeof context.roadSign === 'string' ? context.roadSign : null
      const ended = msg.matches.at(-1)
      const prefer = mapPreference({ ...(this.settings?.context.dayz ?? {}), ...context })
      const trail = trailStep(this.state.trail, { sign, prefer, lifeEnded: ended ? { died: ended.result === 'loss' } : null, now: Date.now() })
      if (trail !== this.state.trail) patch.trail = trail
      // A death: the new character starts with nothing, and somewhere else.
      if (ended?.result === 'loss') {
        // Where you died, as near as the coach knows: your last spot (or the last sign read), to go back for your gear.
        const last = this.state.spot ?? (() => {
          const life = (patch.trail ?? this.state.trail).at(-1)
          const stop = life?.stops.at(-1)
          return life && stop ? { x: stop.x, y: stop.y, label: stop.name, map: life.map } : null
        })()
        if (last) {
          const now = Date.now()
          const body = makeMark({ kind: 'body', label: 'Where you died' }, { x: last.x, y: last.y, where: `${last.label} (your last spot)` }, last.map, now)
          const marks = [...this.state.marks.filter((m) => m.kind !== 'body'), body]
          patch.marks = marks
          void this.saveMarks(marks)
        }
        patch.kit = []
        patch.spot = null
      }
    }
    if (msg.status) patch.status = msg.status
    if (msg.report) patch.report = msg.report
    // HUNGER: the in-game map open with your marker: where you are (live if you chose it, else after the expedition).
    if (this.profile?.id === 'hunger' && msg.report) {
      const c = msg.report.context
      if (c.mapOpen === 'open' && typeof c.markerX === 'number' && typeof c.markerY === 'number') void this.liveLocate(c.markerX, c.markerY)
      const phase = (msg.status ?? this.state.status)?.visible.phase
      if (this.state.heldPos && phase && phase !== 'round' && phase !== 'combat') {
        const h = this.state.heldPos
        queueMicrotask(() => (this.setMyPos('hunger', h.map, h.pos), this.set({ heldPos: null, liveNote: 'The expedition is over: your last position from the map is on the Map tab.' })))
      }
    }
    if (msg.report?.map?.minimap?.map) this.syncOfficial(msg.report.map.minimap.map)
    if (msg.entries.length) {
      const timeline = [...this.state.timeline, ...msg.entries]
      patch.timeline = timeline.length > TIMELINE_CAP ? timeline.slice(-TIMELINE_CAP) : timeline
      const captions = [...this.state.captions]
      let conversation = this.state.conversation
      for (const e of msg.entries) {
        if (e.type !== 'message') continue
        const d = e.decision.decision
        const spoken = msg.utterances.some((u) => u.id === e.message.id)
        if (d === 'spoken' || d === 'text-only') {
          captions.push({
            id: e.message.id,
            at: e.at,
            text: e.message.text,
            category: e.message.category,
            evidence: e.message.evidenceSummary,
            author: e.message.author,
            requestedByPlayer: !!e.message.requestedByPlayer,
            decision: e.decision,
            speech: spoken && !this.settings?.muted ? (this.speech.available ? 'waiting' : 'unavailable') : 'shown',
          })
        }
        if (e.message.requestedByPlayer) {
          conversation = settleAnswer(conversation, e.message, e.decision)
          // Held for after the match: a tone, so the player knows it was heard.
          if (e.decision.decision === 'queued') tone('held')
        }
      }
      patch.captions = captions.slice(-CAPTIONS_CAP)
      for (const e of msg.entries) if (e.type === 'event') void this.autoMoment(e.event)
      if (conversation !== this.state.conversation) patch.conversation = conversation
    }
    if (msg.matches.length) {
      patch.matches = [...this.state.matches, ...msg.matches]
      void this.saveMatches(msg.matches)
      this.scheduleTruthChecks(msg.matches)
    }
    if (Object.keys(patch).length) this.set(patch)
    if (msg.matches.length) {
      this.progress.refreshPlan()
      this.postSummaries(msg.matches)
    }

    if (msg.cancel.length) this.speech.cancel(msg.cancel)
    for (const u of msg.utterances) {
      if (this.settings?.muted) continue
      this.speech.enqueue(u)
    }
  }

  private async saveMatches(records: readonly MatchRecord[]): Promise<void> {
    if (!this.settings?.saveTendencies) return
    let saved = 0
    for (const r of records) if (await this.bridge.saveMatch(r).catch(() => false)) saved++
    if (!saved) return
    this.set({
      history: [...this.state.history, ...records],
      saved: { tendencies: this.state.saved?.tendencies ?? false, matches: (this.state.saved?.matches ?? 0) + saved },
    })
  }

  /** Cloud vision: one sampled frame → the main process → back to the worker, validated there. */
  private async relayVision(frameAt: number, jpeg: ArrayBuffer): Promise<void> {
    const profile = this.profile
    const settings = this.settings
    const worker = this.worker
    if (!profile || !settings || !worker) return
    const r = await this.bridge
      .analyzeFrame({ profileId: profile.id, jpeg, context: this.visionContext(profile, settings) })
      .catch((err: unknown) => ({ ok: false as const, error: String(err) }))
    // The session may have stopped (or a new one started) while the request was out.
    if (this.worker !== worker || !this.source) return
    // Kept briefly, to snapshot a death or lost fight read from this frame (memory only).
    if (this.sourceKind === 'screen' && settings.autoMoments && r.ok && r.response.events.length) this.recentFrames.keep(frameAt, jpeg)
    const arrivedAt = this.source.now()
    if (r.ok) {
      this.set({ visionCostUsd: this.state.visionCostUsd + r.costUsd })
      this.post({ type: 'vision-result', frameAt, arrivedAt, response: r.response, error: null })
    } else {
      this.post({
        type: 'vision-result',
        frameAt,
        arrivedAt,
        response: null,
        error: r.error,
        ...('retryAfterMs' in r && r.retryAfterMs !== undefined ? { retryAfterMs: r.retryAfterMs } : {}),
        ...('fatal' in r && r.fatal ? { fatal: true } : {}),
      })
    }
  }

  private updateSpeech(id: string, speech: SpeechState): void {
    // Not hearing itself: the always-on microphone pauses while the coach talks.
    this.voice.resume()
    if (!this.state.captions.some((c) => c.id === id)) return
    this.set({ captions: this.state.captions.map((c) => (c.id === id ? { ...c, speech } : c)) })
  }
}

/** Match a delivered (or held) answer back to its question by the engine topic. */
function settleAnswer(conversation: readonly QaEntry[], message: CoachingMessage, decision: DecisionRecord): readonly QaEntry[] {
  const i = conversation.findIndex((q) => q.topic === message.topic && (q.status === 'thinking' || q.status === 'held'))
  if (i < 0) return conversation
  const q = conversation[i]
  const next: QaEntry =
    decision.decision === 'queued'
      ? { ...q, status: 'held', note: `Held until the match ends: ${decision.reasons[0] ?? 'live coaching is not allowed here.'}` }
      : decision.decision === 'suppressed'
        ? { ...q, status: 'not-delivered', note: decision.reasons[0] ?? 'Not delivered.' }
        : { ...q, status: 'answered' }
  return conversation.map((e, k) => (k === i ? next : e))
}

export function emptyReport(profile: GameProfile): SessionReport {
  return { profileId: profile.id, record: { won: 0, lost: 0, drawn: 0, unread: 0 }, score: null, heatmaps: [], factors: [], benchmarks: [], battles: [], context: {}, intel: null, learned: null, map: null, mistakes: [], insights: [], matches: [] }
}

/** A kept overview or a drawn layout as the demo's radar art: the picture, its bounds and what is in bounds. */
function demoPictureFrom(img: DecodedImage, a: OverheadAnalysis): DemoOfficial {
  return {
    picture: { data: img.data, w: img.width, h: img.height },
    box: { x0: a.box.x0 / a.k, y0: a.box.y0 / a.k, x1: a.box.x1 / a.k, y1: a.box.y1 / a.k },
    inBounds: (x, y) => {
      const X = Math.round(x * a.k)
      const Y = Math.round(y * a.k)
      return X >= 0 && Y >= 0 && X < a.w && Y < a.h && a.kind[Y * a.w + X] !== KIND_OUT
    },
  }
}
