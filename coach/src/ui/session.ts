// The renderer's session controller. It owns, for one capture session, the
// frame source, the analysis worker, the speech controller and the cloud-vision
// relay; and, across sessions, the player's opt-in data for the selected pack
// (match history, stored patterns, notes, research) and the "ask the coach"
// conversation. React reads one immutable state object (useSyncExternalStore).

import { itemPictures } from './itemPictures.ts'
import { printsFor } from './itemPrints.ts'
import { takeFrom, type StashSeen } from '../core/hunger/stashEye.ts'
import type { OverheadInfo, PlayerNotes, SightlineBridge } from '../../shared/bridge.ts'
import { companionTurn, HELP_EXAMPLES, localReply, type Card, type CompanionContext, type ToolEffects, type Topic } from '../core/dayz/companion.ts'
import { aiReady, answerName, visionReady, type CompanionMessage } from '../../shared/cloud.ts'
import { KIT, kitFrom, kitLine, mapOf, parseKitUpdate, parseSetSpot, type Spot } from '../core/dayz/assistant.ts'
import { pointInfo } from '../core/dayz/mapView.ts'
import type { DayzMapId } from '../core/dayz/places.ts'
import { trailStep, type TrailLife } from '../core/dayz/trail.ts'
import { mapPreference } from '../core/dayz/ask.ts'
import { dueWarning, parseRestarts, warningText } from '../core/dayz/server.ts'
import { hungerReply, hungerSaid, mapIdFrom, type HungerCtx } from '../core/hunger/companion.ts'
import { MAPS as HUNGER_MAPS } from '../core/hunger/data.ts'
import { partyFrom, PARTY_NAMES, raidWarningDue, raidWarningText, type Party, type RaidClock, type RaidNote } from '../core/hunger/raid.ts'
import { EMPTY_KEY_LOG, UNNAMED_KEY, noteCheck, noteFind, type KeyLog } from '../core/hunger/keyLog.ts'
import { keyFoundSaid } from '../core/hunger/keyLogView.ts'
import { spawnOpener, type Opener } from '../core/hunger/opener.ts'
import { DEFAULT_CHECK_VIEW, checkMarks, keyRound, keySpots, readCheckView, viewChecks, type CheckMark, type CheckView, type KeyRound, type ViewSet } from '../core/hunger/checks.ts'
import { anchorsFrom, EXACT_ALIGN, fitAlign, fromPicture, isAtlasBook, isAtlasMap, isPictureMap, levelOf, locationNamed, nearestLocation, PICTURE_MAPS, pictureWidthM, roundM, schematicAlign, schematicSvg, toPicture, withKeySpots, type Align, type Atlas, type AtlasMapId, type HPath, type HSpot } from '../core/hunger/atlas.ts'
import { addToHaul, addToStash, completeQuest, EMPTY_STASH, extractHaul, isStashBook, itemNamed, loseHaul, markActive, markDone, myQuests, pickupAdvice, questById, undoComplete, usedBetween, usedLine, type StashBook, type Used } from '../core/hunger/quests.ts'
import { countLine, worthOf, worthText } from '../core/hunger/raidFlow.ts'
import { gunNames, killsSaid, recordsCsv, recordsReply } from '../core/hunger/raidStats.ts'
import { craftAnswer } from '../core/hunger/crafting.ts'
import { sessionCard, sessionCardText } from '../core/hunger/shareCard.ts'
import { noteKind, notesText, NOTE_KINDS, type NoteKind } from '../core/hunger/trainBook.ts'
import { metresSaid, soundLine } from '../core/sound/detector.ts'
import { TRAIN_START, TrainHub, type TrainState } from './train.ts'
import { HungerWatch, WATCH_START, type TalkLevel, type WatchState } from './hungerWatch.ts'
import { briefingText, deathReview, mapBriefing, moneyLine, moneyStats, weekSummary, type DeathReview, type MapBriefing, type Money, type WeekSummary } from '../core/hunger/raidReview.ts'
import { BOARD, boardLine, boardProgress, boardSquare, isBeaten, readBoard, setBeaten, type BoardSquare } from '../core/hunger/board.ts'
import { CHALLENGE_LIST, challengeCode, challengeText, GAME_MODE_LIST, goalCheck, readChallengeCode, resultLine, rollChallenge, tallySaid, weeklyChallenge, type Challenge, type ChallengeCode, type ChallengeMode } from '../core/hunger/challenge.ts'
import { parseItemList, stashFromSeen, verdictLine, verdicts, type SeenItem } from '../core/hunger/inventory.ts'
import { stashReply, stashSaid } from '../core/hunger/stashSaid.ts'
import { EMPTY_QUIZ, isQuizBook, recordAnswer, type QuizBook } from '../core/hunger/quiz.ts'
import { addExpedition, cleanNote, expeditionId, expeditionReply, isExpeditionBook, MAX_GUNS, MAX_KILLERS, MAX_PATH, noteFromWords, placeSaid, type Expedition, type ExpeditionSpot, type Outcome } from '../core/hunger/expeditions.ts'
import { mapAsk, mapSaid, objectiveAnswer, QUESTS_DRAWN, questMapAnswer, routeToPoint, type KeyFind, type MapAnswer, type MapCtx, type MapShow, type RouteMemo } from '../core/hunger/mapAsk.ts'
import { askAnything, searchAll } from '../core/hunger/ask.ts'
import { hmapCard, hungerTurn, runHungerTool, type HungerToolEnv } from '../core/hunger/tools.ts'
import { LINK_HELD, LINK_WRITES } from '../core/hunger/linkTools.ts'
import { raidLogText, seenText } from '../core/hunger/linkAnswers.ts'
import { imageType, stitchTiles } from './mapTiles.ts'
import { balloons, costGrid, dangersFrom, gridPath, type Danger, type RouteMode, type Sighting } from '../core/hunger/routes.ts'
import { planRaid as planRaidRoute, questRaids, questRaidsLine, raidPlanDrawing, raidPlanLine, spawnPoints, type RaidPlan } from '../core/hunger/raidPlan.ts'
import { withLevelMark } from '../core/hunger/levelMarks.ts'
import type { LookupKind } from '../core/policy/registry.ts'
import type { LineupPoint } from '../core/pinBook.ts'
import { fitView, onSaved, usableFit, type Gray } from '../core/map/viewAlign.ts'
import { boxText, cropFrame, grayOfBlob, parseBox, WHOLE, type Box } from './liveMap.ts'
import { isMarkerStyle, isPin, isPinBook, livePins, makeMarkerStyle, makePin, MAX_MARKER_STYLES, pinCode, pinLook, readPinCodeFull, type MarkerStyle, type Pin, type PinDraft, type PinKind } from '../core/pins.ts'
import type { ScreenStatus, ScreenView } from '../../electron/secondScreen.ts'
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
import type { CoachingMessage, DecisionRecord, GameEvent, GamePhase, MessageCategory, RoundResult, TimelineEntry } from '../core/types.ts'
import { captureFor, ReplaySource, ScreenCaptureSource, SimulatedSource, type FrameSink, type FrameSource, type Surface } from '../capture/sources.ts'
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
import { findMarker, learnMarker, parsePrint, printText, type MarkerPrint, type Rgba } from '../core/hunger/youMarker.ts'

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

/**
 * A map picture by map id: kept (saved on this PC), held from the screen for this session, or (HUNGER) built
 * into the app. Exact: the fan atlas's own map art, which lines up with the place positions as it is.
 */
export interface MapPicture {
  readonly url: string
  readonly kept: boolean
  readonly exact?: boolean
  readonly builtIn?: boolean
}

export interface SessionState extends TrainState {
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
  readonly pendingPin: (Omit<PinDraft, 'where'> & { readonly map: string; readonly where: string | null; readonly style?: string }) | null
  /** Marker types the player made, by game (HUNGER's Pins tab). */
  readonly markerStyles: Readonly<Record<string, readonly MarkerStyle[]>>
  /** Each map picture's width in metres (the player set it), and where they put themselves, by map id. */
  readonly mapScales: Readonly<Record<string, number>>
  readonly myPos: Readonly<Record<string, { readonly x: number; readonly y: number; readonly space?: 'atlas' }>>
  /** Map pictures by map id (object URLs): saved ones, held from the screen for this session, or (HUNGER) built into the app. */
  readonly mapPictures: Readonly<Record<string, MapPicture>>
  /** HUNGER: the in-game map as last seen on screen (kept in memory), with your marker; whether it lined up with your saved picture. */
  readonly liveView: Readonly<Record<string, { readonly url: string; readonly pos: { readonly x: number; readonly y: number } | null; readonly at: number; readonly aligned: boolean }>>
  /** Your position read during an expedition, held until it ends (unless you chose live). */
  /** Where this raid started, as you told it (the place tracker starts from there). */
  readonly raidSpawn: { readonly map: string; readonly key: string; readonly label: string; readonly at: number } | null
  readonly heldPos: { readonly map: string; readonly pos: { readonly x: number; readonly y: number; readonly space?: 'atlas' }; readonly at: number } | null
  /** What the live map did last ("Found you on your saved picture", "Map open, no marker seen"…). */
  readonly liveNote: string | null
  /** HUNGER: the raid clock the player started, and what they noted this raid. */
  readonly raidClock: RaidClock | null
  readonly raidNotes: readonly RaidNote[]
  /** HUNGER: place positions by map (hungermap.wiki: built into the app, or fetched again by the player and kept on this PC). */
  readonly atlases: Readonly<Partial<Record<AtlasMapId, Atlas>>>
  /** HUNGER: the maps whose place positions shown are the ones built into the app. */
  readonly builtInAtlases: Readonly<Record<string, true>>
  /** HUNGER: the maps with a picture built into the app (shown unless the player chose another). */
  readonly builtInPictures: Readonly<Record<string, true>>
  /** The map whose place positions are being fetched, and what the last fetch said. */
  readonly atlasBusy: string | null
  /** HUNGER: the map whose picture is being fetched from the fan atlas. */
  readonly pictureBusy: string | null
  /** HUNGER: "Get every map" under way: maps done of all of them, and how many could not be had. */
  readonly everyMap: { readonly done: number; readonly total: number; readonly failed: number } | null
  /** HUNGER: the check for map updates under way (asking the site, then fetching what changed), or null. */
  readonly mapCheck: { readonly phase: 'checking' | 'updating'; readonly done: number; readonly total: number } | null
  readonly atlasNote: string | null
  /** HUNGER: the stash book (what is in the stash, this raid's haul, quests done and on), kept on this PC. */
  readonly stash: StashBook
  /** HUNGER: the expedition log (each raid's map, result, haul, quests ticked and where it ended), kept with "Remember my games". */
  readonly expeditions: readonly Expedition[]
  /** False when "Remember my games" is off: the log lasts until the app closes (or the game changes). */
  readonly expeditionsKept: boolean
  /** The expedition logged last this session (the Map tab offers to mark where it ended). */
  readonly lastExpedition: { readonly id: string; readonly at: number } | null
  /** HUNGER: the raid just logged, for the quick questions pop-up (null when answered or closed). */
  readonly askAbout: string | null
  /** HUNGER: player kills said during this raid, by who ("You", a squadmate). */
  readonly raidKills: Readonly<Record<string, number>>
  /** HUNGER: what the coach notices on your own HUD, the raid it logged for you, and how the last raid went. */
  readonly watch: WatchState
  /** HUNGER challenge mode: the challenge rolled for the next raid, and whether you took it on. */
  readonly challenge: { readonly c: Challenge; readonly taken: boolean; readonly code: string; readonly weekly?: boolean } | null
  /** HUNGER game modes: the tally this raid ("chased", "parried", or +1). */
  readonly modeCount: number
  /** HUNGER: what the map quiz remembers (per map, each place: right, wrong, the last answer), kept on this PC. */
  readonly quiz: QuizBook
  /** HUNGER: what the Map tab draws: the last answer (places, a quest, a route, a loot run), in atlas fractions. */
  readonly mapShow: (MapShow & { readonly at: number }) | null
  /** HUNGER: the last raid plan (the Map tab's Plan tab): the quests ticked, the start, the raid length, the route. Not saved. */
  readonly raidPlan: RaidPlanState | null
  /** HUNGER: this raid on the map: balloons up (by map), places looted, the loot run being followed. */
  readonly raidMap: RaidMap
  /** HUNGER: what the check list shows (kinds, reach, kept on the map). Remembered on this PC. */
  readonly checkView: CheckView
  /** HUNGER: your own key log: checks and finds per key spot. Kept with the raid records (Remember my games). */
  readonly keyLog: KeyLog
  /** HUNGER: what to open this raid with, from the spawn you picked (the nearest key spawns, the ones on the way to a quest). */
  readonly spawnOpener: (Opener & { readonly map: string; readonly at: number }) | null
  /** HUNGER: places clicked on the player's own picture to line it up with the atlas, by map. */
  readonly lineup: Readonly<Record<string, readonly LineupPoint[]>>
  /** HUNGER: the last pick-up seen on screen (live help only) and what the coach said about it. */
  readonly pickupNote: { readonly item: string; readonly text: string; readonly at: number } | null
  /** HUNGER: the item grid last read off the screen (the stash, the backpack, a trader) and what to do with those items. */
  readonly itemsRead: { readonly view: 'stash' | 'backpack' | 'trader'; readonly items: readonly SeenItem[]; readonly unknown: readonly string[]; readonly line: string; readonly at: number; /** Read on this PC: slots with something in them, and how many of those it was not sure of. */ readonly slots?: { readonly filled: number; readonly unsure: number } } | null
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

/** HUNGER: how close a key spawn is before the coach says so (metres). */
const KEY_CALL_M = 120

/** HUNGER: this raid on the map. */
export interface RaidMap {
  /** Balloons the player said are up, by map (balloon keys). */
  readonly active: Readonly<Record<string, readonly string[]>>
  /** Places looted this raid. */
  readonly visited: readonly string[]
  /** Key spawns and other checks ticked this raid (their ids). */
  readonly checked: readonly string[]
  /** Keys a key spot gave you this raid (your own word). */
  readonly found: readonly KeyFind[]
  /** The loot run being followed (for "where next"). */
  readonly route: RouteMemo | null
}

// What the check list shows is remembered on this PC (a convenience only).
const CHECK_VIEW_KEY = 'sightline.hunger.checkView'
function savedCheckView(): CheckView {
  try {
    return readCheckView(JSON.parse(localStorage.getItem(CHECK_VIEW_KEY) ?? 'null'))
  } catch {
    return DEFAULT_CHECK_VIEW
  }
}

export const NO_RAID_MAP: RaidMap = { active: {}, visited: [], checked: [], found: [], route: null }

/** HUNGER: a raid plan and what it was made from ('best', 'here' or a spawn's key for the start). */
export interface RaidPlanState {
  readonly map: AtlasMapId
  readonly picks: readonly string[]
  readonly start: string
  readonly raidMin: number
  readonly plan: RaidPlan
  readonly text: string
}

/** HUNGER: what the Map tab draws on: the player's picture (lined up with the atlas when it can be) or the plain map. */
/** The second screen's colours for the built-in pin kinds (a marker type of the player's own has its own). */
const PIN_COLOURS: Readonly<Partial<Record<PinKind, string>>> = { loot: '#f2c94c', chest: '#c8834a', key: '#f5e04f', boss: '#ff5d5d', enemy: '#ff8a5c', extract: '#5ee08a', spawn: '#8ab4ff', trader: '#4fd1e0', quest: '#c76bff', resource: '#7bd88f', danger: '#ff5d5d', player: '#ff7ac6', shots: '#ffb02e', note: '#d0d4da' }

export interface MapSurface {
  readonly kind: 'picture' | 'plain'
  readonly url: string
  /** Saved on this PC (a picture from the screen is held for this session only). */
  readonly kept: boolean
  /** Height / width. */
  readonly aspect: number
  /** Atlas → picture; null without place positions. */
  readonly align: Align | null
  readonly atlas: Atlas | null
  /** The picture's width in metres: from the atlas once lined up, else the scale the player set. */
  readonly widthM: number | null
  /** Places that line the picture up with the atlas (named pins and line-up clicks). */
  readonly anchors: number
}

export type { ListenState } from './voiceInput.ts'

export interface ReviewState {
  readonly status: 'idle' | 'working' | 'ready'
  readonly review: MatchReview | null
  /** Why Claude's review is not shown (the local one is). */
  readonly note: string | null
  readonly costUsd: number
}

const NO_REVIEW: ReviewState = { status: 'idle', review: null, note: null, costUsd: 0 }

const INITIAL: SessionState = {
  ...TRAIN_START,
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
  markerStyles: {},
  mapScales: {},
  myPos: {},
  mapPictures: {},
  raidClock: null,
  raidNotes: [],
  atlases: {},
  builtInAtlases: {},
  builtInPictures: {},
  atlasBusy: null,
  pictureBusy: null,
  everyMap: null,
  mapCheck: null,
  atlasNote: null,
  stash: EMPTY_STASH,
  expeditions: [],
  expeditionsKept: false,
  lastExpedition: null,
  askAbout: null,
  raidKills: {},
  watch: WATCH_START,
  challenge: null,
  modeCount: 0,
  quiz: EMPTY_QUIZ,
  mapShow: null,
  raidPlan: null,
  raidMap: NO_RAID_MAP,
  checkView: DEFAULT_CHECK_VIEW,
  keyLog: EMPTY_KEY_LOG,
  spawnOpener: null,
  lineup: {},
  pickupNote: null,
  itemsRead: null,
  liveView: {},
  raidSpawn: null,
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

/** What belongs to one capture: starting another clears these and nothing else of the same game. */
const CAPTURE_ONLY: readonly (keyof SessionState)[] = [
  'source', 'startedAt', 'clockOrigin', 'status', 'report', 'timeline', 'captions', 'framesSkipped', 'error', 'visionCostUsd',
  'matches', 'saved', 'trail', 'spot', 'pendingMark', 'restartNotice', 'pendingPin', 'atlasNote', 'pickupNote', 'itemsRead',
  'liveView', 'liveNote', 'talk', 'talkError', 'moments', 'toast', 'review', 'sceneSeen', 'sceneNote', 'soundNote',
]

let seq = 0
const uid = (p: string) => `${p}-${Date.now().toString(36)}-${(++seq).toString(36)}`

/** The first sentence of a reply (a confirmation without the advice after it). */
const firstSentence = (text: string) => text.match(/^.*?[.!?](?=\s|$)/)?.[0] ?? text

/** A map answer's drawing as a Companion card. */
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
    itemPictures.init(bridge)
    this.bridge = bridge
    this.state = { ...this.state, checkView: savedCheckView() }
    bridge.onClaudeCall((id, tool, args) => {
      void this.claudeCall(tool, args)
        .catch(() => ({ text: 'Sightline could not answer that.', error: true }))
        .then((a) => bridge.claudeAnswer(id, a))
        .catch(() => undefined)
    })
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
    // Game sound is for one game: a switch stops it.
    if (changedPack) this.train.stopListening()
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
  async start(kind: SourceChoice, profile: GameProfile, settings: CoachSettings, cloud: CloudStatus, opts: { speed?: number; name?: string } = {}): Promise<void> {
    if (this.state.phase !== 'idle') return
    this.profile = profile
    this.settings = settings
    // Frames held for snapshots belong to the last session (a lost fight closed after stopping still had its frame).
    this.recentFrames = new RecentFrames<ArrayBuffer>(12)
    const samePack = this.state.profileId === profile.id
    this.set({ phase: 'starting', error: null })
    if (!samePack) await this.reloadPlayerData()
    // Same game: only what belongs to one capture starts again. The player's own data (kit, pins, map
    // pictures, stash, raid clock, challenge, taught places, notes and sounds) is theirs and stays.
    const fresh = Object.fromEntries(CAPTURE_ONLY.map((k) => [k, INITIAL[k]])) as Partial<SessionState>
    this.set({
      ...(samePack ? { ...this.state, ...fresh } : INITIAL),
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
    this.visionEnabled = kind === 'screen' && visionReady(cloud) && !!profile.vision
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
    this.stashEyeN = 0
    this.stashEyeOn = false
    this.stashEyePrints = -1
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
      bars: kind === 'screen' && profile.id === 'hunger',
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
      this.source = await this.openSource(kind, sink, onEnded, opts.speed ?? 1, opts.name)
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
    this.startFindMe()
    // Commentary on: say whether it can talk in this game and mode, so silence is never a mystery.
    if (settings.commentary && !settings.muted) {
      const line = commentaryStartLine(profile, settings, policy, liveModes(profile, settings))
      this.speech.enqueue({ id: uid('commentary-status'), text: line, category: 'descriptive', priority: 'normal', expiresAt: null })
    }
  }

  private async openSource(kind: SourceChoice, sink: FrameSink, onEnded: () => void, speed: number, name?: string): Promise<FrameSource> {
    const seed = Date.now() % 100_000
    this.demoOnOfficial = false
    this.demoLayout = null
    switch (kind) {
      case 'screen':
        return ScreenCaptureSource.start(sink, onEnded, { ...captureFor(this.profile?.id), ...(name ? { name } : {}) })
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
    this.watcher.reset()
    this.stopFindMe()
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
    if (settings && this.profile?.id === 'hunger') (this.checkRaidClock(prev.getTime(), now.getTime()), this.watcher.leaving(), this.afterHold())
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
    const keepNow = settings.saveTendencies && !this.settings?.saveTendencies
    this.settings = settings
    if (relink) void this.progress.load()
    // "Remember my games" just turned on: this session's expedition log is kept from now.
    if (keepNow && this.profile?.id === 'hunger') void this.saveExpeditions()
    else if (this.state.expeditionsKept !== settings.saveTendencies) this.set({ expeditionsKept: settings.saveTendencies })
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
    // HUNGER: what you told the coach (your stash and haul, quests, where you are, balloons up, places looted, the raid
    // clock, notes, pins), kept at once; then questions, answered on this computer where it can.
    if (profile.id === 'hunger') {
      const told = this.hungerTold(q)
      if (told) {
        this.patchQa(id, { status: 'answered', answer: told.text, author: 'template', note: 'From what you told the coach.', card: told.card })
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
    // HUNGER: the stash and quests, the map (places, routes, loot runs), damage and health, items, the reference.
    let hunger = profile.id === 'hunger' ? this.hungerLocal(q) : null
    const local = hunger ? null : answerLocally(intent, profile, report, history)
    // The loose catch-all search only without Claude: with Claude on, an open question goes to it (it has the same look-ups).
    if (profile.id === 'hunger' && !hunger && !local && !(aiReady(cloud))) {
      const last = searchAll(q, this.state.stash)
      if (last) hunger = { text: last.text, card: last.card, lookup: 'items', map: null }
    }
    // HUNGER while capturing, live help not allowed now: the answer waits for the end of the expedition, and so do
    // its card and anything it would draw on the map.
    const hold = profile.id === 'hunger' && !!this.worker && !!this.source && !this.liveAllowed()
    // DayZ companion: its own reply (follow-ups, help, kit, the map) or the local answer, with a card for its screen.
    const companion = profile.id === 'dayz' ? localReply(q, this.companionContext(), profile, this.topic, local) : hunger ? { text: hunger.text, card: hunger.card, topic: null } : null
    if (companion) {
      this.topic = companion.topic
      if (hold) this.heldHunger.set(id, { card: companion.card, map: hunger?.map ?? null })
      else {
        this.patchQa(id, { card: companion.card })
        if (hunger?.map) this.applyMapAnswer(hunger.map)
      }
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
    else if (profile.id === 'dayz' && aiReady(cloud)) {
      // An open question: Claude, with the companion's tools (the app's own data), and its cards on the screen.
      const r = await this.companionTurn(id, q, profile)
      if (!r.ok) {
        this.patchQa(id, { status: 'error', note: r.error })
        return
      }
      text = r.text
      author = 'ai'
      costUsd = r.costUsd
      note = `Answered by ${answerName(cloud)}${r.tools.length ? `, using ${[...new Set(r.tools)].map((t) => t.replace(/_/g, ' ')).join(', ')}` : ''} (the app's own data; no screen).`
    } else if (profile.id === 'hunger' && aiReady(cloud) && !(this.state.source?.kind === 'screen' && needsScreen(q, profile))) {
      // An open HUNGER question: Claude with the HUNGER tools (the maps, routes, quests, stash, damage; no screen).
      const r = await this.hungerTurn(id, q, hold)
      if (!r.ok) {
        this.patchQa(id, { status: 'error', note: r.error })
        return
      }
      text = r.text
      author = 'ai'
      costUsd = r.costUsd
      note = `Answered by ${answerName(cloud)}${r.tools.length ? `, using ${[...new Set(r.tools)].map((t) => t.replace(/_/g, ' ')).join(', ')}` : ''} (the app's own data; no screen).`
    } else if (aiReady(cloud)) {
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
      note = `Answered by ${answerName(cloud)} from ${shot ? 'your screen and ' : ''}this session's recorded data${history.length ? ' and your match history' : ''}.`
    } else if (profile.id === 'hunger') {
      text =
        'I did not catch that one. On this computer I know the maps, places and quests, routes and loot runs, damage and health, items, traders and your stash: try "where are the watchtowers", "safest way out", "loot run for money", "do I need flour", "how much health does a Brute have" or "how many shots to kill a Shambler with the Brown Betty". For open chat about anything, add your Claude API key in Settings.'
      this.patchQa(id, { card: { type: 'help', examples: HELP_EXAMPLES } })
      note = null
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

    // Not capturing: nobody is mid-match in front of the coach, so answer directly. HUNGER with live help allowed
    // now (your choice in Coach settings, or plainly out of an expedition): an answer from the app's own data, directly.
    const liveHunger = profile.id === 'hunger' && !hold
    if (!this.worker || !this.source || liveHunger) {
      const why = this.liveChosen() ? 'Live help (Coach settings).' : 'Out of an expedition.'
      this.patchQa(id, { status: 'answered', answer: text, author, note: liveHunger && this.source ? `${note ?? ''}${note ? ' ' : ''}${why}`.trim() : note, costUsd })
      // Asked out loud: answer out loud.
      if (via === 'voice' && !settings.muted && !(this.source && (settings.tournament || settings.mode === 'silent'))) this.speech.enqueue({ id: `answer-${id}`, text, category: 'post_event', priority: 'normal', expiresAt: null })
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
    const now = Date.now()
    const minutes = Number(this.settings?.context.hunger?.raidMinutes ?? 25)
    const surface = this.surfaceFor(map)
    // Pins on this map, where they show on its surface (picture or plain map); pins on other maps as kept.
    const pins = livePins(this.state.pins.filter((p) => p.game === 'hunger'), now).flatMap((p) => {
      if (p.map !== map) return [p]
      const at = this.onSurface(map, p)
      return at ? [{ ...p, x: at.x, y: at.y }] : []
    })
    const me = this.state.myPos[map]
    return { now, map, raid: this.state.raidClock, raidMinutes: Number.isFinite(minutes) && minutes > 0 ? minutes : null, notes: this.state.raidNotes, pins, markerStyles: this.state.markerStyles.hunger ?? [], hasPicture: !!surface, party: partyFrom(this.settings?.context.hunger?.party), me: me ? this.onSurface(map, me) : null, widthM: surface?.widthM ?? null, aspect: surface?.aspect ?? null, weapon: this.heldWeapon() }
  }

  /** The weapon in hand, as the HUD showed it (HUNGER). */
  private heldWeapon(): string | null {
    const w = this.state.report?.profileId === 'hunger' ? this.state.report.context.weaponInHands : undefined
    return typeof w === 'string' ? w : null
  }

  /** The app saves settings; the session asks it to (a party size said out loud). */
  settingsPatcher: ((patch: Partial<CoachSettings>) => void) | null = null

  /** HUNGER: the map being played (the Map tab's map buttons, or Coach settings). A map name read off the screen wins. */
  setHungerMap(id: string): void {
    const name = HUNGER_MAPS.find((m) => m.id === id)?.name
    const ctx = this.settings?.context ?? {}
    if (!name || ctx.hunger?.map === name) return
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), map: name } } })
  }

  /** HUNGER: solo, duo or trio (the Companion's buttons, Coach settings, or said out loud). */
  setParty(p: Party): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), party: PARTY_NAMES[p] } } })
  }

  private applyHungerSaid(told: NonNullable<ReturnType<typeof hungerSaid>>): void {
    if (told.type === 'party') this.setParty(told.party)
    else if (told.type === 'me') this.placeMe(this.hungerMap(), told.at)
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
    if (clock) this.lastClock = clock
    const fresh = !!clock && !this.state.raidClock
    if (fresh) {
      this.raidNo++
      this.raidPath = []
      this.gunsSeen.clear()
      this.set({ raidKills: {} })
      this.train.raidStarted()
    }
    // A new raid: new notes, and the map's raid state (balloons up, places looted, the run) starts again.
    if (fresh) this.keyCalled.clear()
    this.set(fresh ? { raidClock: clock, raidNotes: [], raidMap: NO_RAID_MAP, raidSpawn: null, spawnOpener: null } : { raidClock: clock })
    if (fresh) (this.watcher.told(), this.plotForRaid())
    if (!clock) this.afterHold()
  }

  /**
   * A raid starts: the quests you are on are drawn on its map, when they have spots there. A drawing that is not of
   * quests (a raid plan, a route) stays; quests with no spot on this map draw nothing (the map does not move away).
   */
  private plotForRaid(): void {
    const show = this.state.mapShow
    if ((show && !show.quests) || !this.liveAllowed()) return
    const quests = myQuests(this.state.stash).slice(0, QUESTS_DRAWN)
    const map = this.hungerMap()
    if (!quests.length || !isAtlasMap(map)) return
    const a = questMapAnswer(quests, this.mapCtx(), map)
    if (a.show) this.set({ mapShow: { ...a.show, mine: true, at: Date.now() } })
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
    const pictures: Record<string, MapPicture> = { ...this.state.mapPictures }
    // The maps built into the app (scripts/build-hunger-maps.py).
    this.bundle = await this.bridge.hungerBundle().catch(() => null)
    const builtAt = Date.parse(this.bundle?.madeAt ?? '')
    // Every map's kept picture: the three maps and the levels under them.
    const kept = new Map((await this.bridge.listOverheads('hunger').catch(() => [])).map((o) => [o.mapId, Date.parse(o.savedAt)]))
    for (const id of PICTURE_MAPS) {
      if (pictures[id] || !kept.has(id)) continue
      // The site's picture downloaded before this app was built: the same map art, built in, takes its place.
      if (isPinBook(book) && book.exact?.[id] && this.bundle?.pictures.includes(id) && (kept.get(id) ?? NaN) < builtAt) {
        const p = await this.builtInPicture(id)
        if (p) {
          pictures[id] = p
          void this.bridge.deleteOverhead('hunger', id).catch(() => undefined)
          continue
        }
      }
      const bytes = await this.bridge.loadOverhead('hunger', id).catch(() => null)
      if (bytes) {
        const blob = new Blob([new Uint8Array(bytes)], { type: imageType(bytes) })
        pictures[id] = { url: URL.createObjectURL(blob), kept: true, ...(isPinBook(book) && book.exact?.[id] ? { exact: true } : {}) }
        this.measureShape(id, blob)
        this.mapBlobs.set(id, blob)
        this.savedGrays.delete(id)
      }
    }
    // The maps built into the app fill in the rest: every map is there with nothing to download.
    for (const id of this.bundle?.pictures ?? []) {
      if (pictures[id]) continue
      const p = await this.builtInPicture(id)
      if (p) pictures[id] = p
    }
    // Place positions: built in, or fetched again from hungermap.wiki (the newer wins); and the stash book.
    const atlasDoc = await this.bridge.loadDoc('atlas', 'hunger').catch(() => null)
    const { atlases, builtInAtlases } = this.withBuiltInAtlases(isAtlasBook(atlasDoc) ? atlasDoc.maps : {})
    const stashDoc = await this.bridge.loadDoc('stash', 'hunger').catch(() => null)
    const expDoc = await this.bridge.loadDoc('expeditions', 'hunger').catch(() => null)
    const quizDoc = await this.bridge.loadDoc('quiz', 'hunger').catch(() => null)
    if (this.profile?.id === 'hunger')
      this.set({
        pins: [...this.state.pins.filter((p) => p.game !== 'hunger'), ...pins],
        mapPictures: pictures,
        mapScales: isPinBook(book) ? { ...(book.scales ?? {}) } : {},
        myPos: isPinBook(book) ? { ...(book.me ?? {}) } : {},
        lineup: isPinBook(book) ? { ...(book.lineup ?? {}) } : {},
        markerStyles: { ...this.state.markerStyles, hunger: isPinBook(book) ? [...(book.styles ?? [])] : [] },
        atlases,
        builtInAtlases,
        builtInPictures: Object.fromEntries((this.bundle?.pictures ?? []).map((id) => [id, true as const])),
        stash: isStashBook(stashDoc) ? stashDoc : EMPTY_STASH,
        expeditions: isExpeditionBook(expDoc) ? [...expDoc.expeditions] : [],
        keyLog: isExpeditionBook(expDoc) && expDoc.keyLog ? expDoc.keyLog : EMPTY_KEY_LOG,
        expeditionsKept: !!this.settings?.saveTendencies,
        quiz: isQuizBook(quizDoc) ? quizDoc : EMPTY_QUIZ,
      })
    await this.train.load()
    // Sharing to a phone or tablet still on (the window was reloaded): keep sending it what to show.
    void this.screenStatus().catch(() => undefined)
  }

  // HUNGER: the maps built into the app (scripts/build-hunger-maps.py), as the main process reads them.
  private bundle: Awaited<ReturnType<SightlineBridge['hungerBundle']>> = null

  /** A built-in map picture, ready to show (null when the app has none for that map). */
  private async builtInPicture(id: string): Promise<MapPicture | null> {
    const bytes = await this.bridge.bundledMapPicture(id).catch(() => null)
    if (!bytes) return null
    const blob = new Blob([new Uint8Array(bytes)], { type: imageType(bytes) })
    this.mapAspects.delete(id)
    this.measureShape(id, blob)
    this.mapBlobs.set(id, blob)
    this.savedGrays.delete(id)
    return { url: URL.createObjectURL(blob), kept: false, exact: true, builtIn: true }
  }

  /** Place positions fetched by the player, with the built-in ones where those are newer or the only ones. */
  private withBuiltInAtlases(fetched: Readonly<Partial<Record<AtlasMapId, Atlas>>>): { atlases: Partial<Record<AtlasMapId, Atlas>>; builtInAtlases: Record<string, true> } {
    const atlases: Partial<Record<AtlasMapId, Atlas>> = { ...fetched }
    const builtInAtlases: Record<string, true> = {}
    for (const [id, a] of Object.entries(this.bundle?.atlases ?? {})) {
      if (!isAtlasMap(id)) continue
      const mine = atlases[id]
      if (mine && Date.parse(mine.fetchedAt) >= Date.parse(a.fetchedAt)) {
        // A copy fetched by an older version of the app does not say which spots can hold keys.
        atlases[id] = withKeySpots(mine, a)
        continue
      }
      atlases[id] = a
      builtInAtlases[id] = true
    }
    return { atlases, builtInAtlases }
  }

  private async savePins(game: string): Promise<void> {
    const exact = Object.entries(this.state.mapPictures).flatMap(([m, p]) => (p.exact && p.kept ? [m] : []))
    const extra =
      game === this.profile?.id
        ? {
            ...(Object.keys(this.state.mapScales).length ? { scales: this.state.mapScales } : {}),
            ...(Object.keys(this.state.myPos).length ? { me: this.state.myPos } : {}),
            ...(game === 'hunger' && Object.keys(this.state.lineup).length ? { lineup: this.state.lineup } : {}),
            ...(game === 'hunger' && exact.length ? { exact: Object.fromEntries(exact.map((m) => [m, true as const])) } : {}),
          }
        : {}
    const styles = this.state.markerStyles[game] ?? []
    await this.bridge.saveDoc('pins', game, { version: 1, pins: livePins(this.state.pins.filter((p) => p.game === game), Date.now()), ...extra, ...(styles.length ? { styles } : {}) }).catch(() => false)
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

  /** The map box as it shows in the app's window, as a PNG (null when it could not be taken). */
  captureMapImage(rect: { x: number; y: number; width: number; height: number }): Promise<Uint8Array | null> {
    return this.bridge.captureMapImage(rect).catch(() => null)
  }

  /** Save a PNG where the player chooses. */
  /** HUNGER: every raid record as a spreadsheet table, saved where the player picks. */
  saveRecordsCsv(): Promise<{ ok: boolean; name?: string; error?: string }> {
    const day = new Date().toISOString().slice(0, 10)
    return this.bridge.saveCsv(recordsCsv(this.state.expeditions), `hunger-raids-${day}`).catch((err: unknown) => ({ ok: false, error: String(err) }))
  }

  saveMapImage(png: Uint8Array, name: string): Promise<{ ok: boolean; name?: string; error?: string }> {
    return this.bridge.saveMapImage(png, name).catch((err: unknown) => ({ ok: false, error: String(err) }))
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

  /** Where the player is on a map picture, or on the atlas (space 'atlas'); null forgets it. */
  setMyPos(game: string, map: string, p: { x: number; y: number; space?: 'atlas' } | null): void {
    if (p) this.posAt[map] = Date.now()
    if (p && game === 'hunger') this.notePath(map, p)
    else delete this.posAt[map]
    const { [map]: _old, ...rest } = this.state.myPos
    this.set({ myPos: p ? { ...rest, [map]: { x: Math.min(1, Math.max(0, p.x)), y: Math.min(1, Math.max(0, p.y)), ...(p.space === 'atlas' ? { space: 'atlas' as const } : {}) } } : rest })
    void this.savePins(game)
    if (p && game === 'hunger') (this.keyCallout(map), this.watcher.placed())
  }

  /** Key spawns already called out this raid (their ids). */
  private readonly keyCalled = new Set<string>()

  /**
   * HUNGER: in a raid, when the spot you are shown at comes near a key spawn not ticked yet, say so once (Coach
   * settings: "Say when a key spawn is near"). From the map data and your own spot; held with live help.
   */
  private keyCallout(map: string): void {
    const st = this.settings
    if (!this.state.raidClock || !st || st.context.hunger?.keyCalls === 'Off' || !this.liveAllowed()) return
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : undefined
    const me = this.meAtlas(map)
    if (!atlas || !me) return
    const near = keySpots(atlas, me, this.state.raidMap.checked).filter((c) => c.must && !c.done && c.m <= KEY_CALL_M && !this.keyCalled.has(c.id))
    if (!near.length) return
    for (const c of near) this.keyCalled.add(c.id)
    const k = near[0]
    const text = `${near.length === 1 ? 'Key spawn' : `${near.length} key spawns`} close: ${near.length === 1 ? '' : 'the nearest '}${roundM(k.m)} metres ${k.dir}${k.u ? ', below ground' : ''}. Worth a check.`
    this.flash(text)
    if (!st.muted && !st.tournament && st.mode !== 'silent') this.speech.enqueue({ id: uid('keyspot'), text, category: 'post_event', priority: 'normal', expiresAt: Date.now() + 20_000 })
  }

  /** HUNGER: you, at a point clicked on (or said for) the map's surface: kept on the atlas when the surface is the plain map. */
  placeMe(map: string, p: { x: number; y: number } | null): void {
    this.setMyPos('hunger', map, p ? this.fromSurface(map, p) : null)
  }

  /** The map's spawn points, each named by the place next to it. */
  spawns(map: string = this.hungerMap()): readonly { readonly key: string; readonly label: string }[] {
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : undefined
    return atlas ? spawnPoints(atlas).map((b) => ({ key: b.key, label: b.label.replace(/^Spawn /, '') })) : []
  }

  /**
   * "I spawned here": you are put on the map there (your own word, so it shows in any raid), and the place tracker
   * starts from it: a view is only believed when you could have run there since. With learning on, the view at the
   * spawn is learnt too.
   */
  spawnedAt(key: string, map: string = this.hungerMap()): string {
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : undefined
    const b = atlas ? spawnPoints(atlas).find((x) => x.key === key) : undefined
    if (!b) return 'That spawn point is not on this map.'
    const now = Date.now()
    const pos = { x: b.spot.x, y: b.spot.y, space: 'atlas' as const }
    // What to open the raid with: the nearest key spawns, and the ones on the way to a quest you are on.
    // Held with the check list while live help is off during an expedition (fails closed).
    const st = this.settings
    const opener = atlas && this.state.raidClock && this.liveAllowed() ? spawnOpener(atlas, b.spot, { book: this.state.stash, checked: this.state.raidMap.checked, log: this.state.keyLog }) : null
    const say = !!opener && !!st && st.context.hunger?.keyCalls !== 'Off'
    // Said here once, so "key spawn close" does not say the same spots again.
    if (opener && say) for (const k of opener.keys) if (k.m <= KEY_CALL_M) for (const id of k.ids) this.keyCalled.add(id)
    this.setMyPos('hunger', map, pos)
    this.notePath(map, pos)
    this.train.onSpawn(map, { x: b.spot.x, y: b.spot.y, s: 'a' }, now)
    this.set({ raidSpawn: { map, key, label: b.label, at: now }, spawnOpener: opener ? { ...opener, map, at: now } : null })
    if (opener && say && st && !st.muted && !st.tournament && st.mode !== 'silent') this.speech.enqueue({ id: uid('spawn-open'), text: opener.short, category: 'post_event', priority: 'normal', expiresAt: now + 25_000 })
    const follows = this.train.seeOn() && this.state.source?.kind === 'screen'
    return `Start set: ${b.label.replace(/^Spawn /, '')}. ${follows ? 'It follows you from here through the views it has learnt.' : 'To be followed from here, turn on "Place me from the view" under Train it and capture the game.'} Opening your map in game puts you exactly.`
  }

  /** "I spawned near the mill": the spawn point by the place named. Null: not that. */
  private spawnSaid(q: string): string | null {
    const m = /(?:i|we)(?:'ve| have)? (?:just )?spawned(.*)$|spawn(?:ed)? (?:is|was)? ?(?:at|near|by|next to)(.*)$/i.exec(q)
    // "Do players spawn near the mill?" is a question, not where you started.
    if (!m || /^\s*(do|does|did|where|what|which|can|could|is|are|how|who|why|when)\b/i.test(q) || /\?\s*$/.test(q)) return null
    const map = this.hungerMap()
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : undefined
    if (!atlas) return 'This map has no place positions yet, so I cannot set a spawn on it.'
    const place = locationNamed(atlas, m[1] ?? m[2] ?? '')
    if (!place) return 'Which place did you spawn by? Say "I spawned near" and a place on this map, or pick it under Next up.'
    const near = spawnPoints(atlas).map((b) => ({ b, d: Math.hypot(b.spot.x - place.x, b.spot.y - place.y) })).sort((a, b) => a.d - b.d)[0]
    if (!near || near.d * atlas.widthM > 400) return `No spawn point is known within 400 m of ${place.n}. Open your map in game and I will read where you are.`
    const set = this.spawnedAt(near.b.key, map)
    const opener = this.state.spawnOpener
    return opener && opener.map === map ? `Start set: ${near.b.label.replace(/^Spawn /, '')}. ${opener.text}` : set
  }

  /** Draw the spawn opener on the map (its "Show on map"). */
  showOpener(): string {
    const o = this.state.spawnOpener
    if (!o) return 'Nothing to show.'
    if (!this.liveAllowed()) return 'Not drawn: live help is off during expeditions (Coach settings).'
    this.showOnMap(o.show)
    return 'On your map: the nearest key spawns from your spawn.'
  }

  dismissOpener(): void {
    if (this.state.spawnOpener) this.set({ spawnOpener: null })
  }

  /** HUNGER: a pin of a kind (or a marker type of the player's own) at a point on the map's surface ("Pin here"). */
  pinHere(map: string, kind: PinKind, label: string, p: { x: number; y: number }, style?: string): Pin | null {
    this.startPin(kind, label, map, style)
    return this.placePendingPin('hunger', p.x, p.y)
  }

  /** Start placing a pin of a kind, or of a marker type of the player's own (null cancels). */
  startPin(kind: PinKind | null, label: string, map: string, style?: string): void {
    this.set({ pendingPin: kind ? { kind: style ? 'note' : kind, label, loot: [], where: null, map, ...(style ? { style } : {}) } : null })
  }

  // --- HUNGER: the map on a phone or tablet on the home network (read only) ---------------------------

  private viewedMap: string | null = null
  private screenTimer: ReturnType<typeof setInterval> | null = null
  private screenSent = ''
  /** The map (or level) the Map tab shows: the second screen shows the same. */
  setViewedMap(map: string): void {
    this.viewedMap = map
  }

  async screenStart(): Promise<ScreenStatus> {
    const s = await this.bridge.screenStart().catch(() => null)
    this.pushScreen(!!s?.on)
    return s ?? { on: false, urls: [], port: null, code: null, devices: 0, wrong: 0, error: 'Could not start sharing.' }
  }

  async screenStop(): Promise<ScreenStatus> {
    this.pushScreen(false)
    return this.bridge.screenStop()
  }

  async screenStatus(): Promise<ScreenStatus> {
    const s = await this.bridge.screenStatus()
    if (s.on && !this.screenTimer) this.pushScreen(true)
    if (!s.on && this.screenTimer) this.pushScreen(false)
    return s
  }

  screenNewCode(): Promise<ScreenStatus> {
    return this.bridge.screenNewCode()
  }

  /** While sharing: what the second screen shows, sent when it changes (looked at once a second). */
  private pushScreen(on: boolean): void {
    if (this.screenTimer) clearInterval(this.screenTimer)
    this.screenTimer = null
    this.screenSent = ''
    if (!on) return
    const send = () => {
      const v = this.screenView()
      const j = JSON.stringify(v)
      if (j === this.screenSent) return
      this.screenSent = j
      void this.bridge.screenView(v).catch(() => false)
    }
    send()
    this.screenTimer = setInterval(send, 1000)
  }

  /**
   * What the second screen shows: the map the Map tab shows, its picture when it is kept on this PC or built
   * into the app (a picture from the screen is held in this window only and is not sent), the pins, where you
   * are, what is drawn (only what the Map tab draws: routes follow the live-help rule there) and the raid
   * timer. All in fractions of the picture.
   */
  screenView(): ScreenView | null {
    const map = this.viewedMap ?? this.hungerMap()
    const surface = this.surfaceFor(map)
    if (!surface) return null
    const pic = this.state.mapPictures[map]
    const picture = surface.kind === 'picture' && pic ? (pic.builtIn ? ('built-in' as const) : pic.kept ? ('kept' as const) : null) : null
    const P = (p: { x: number; y: number }) => (surface.align ? toPicture(surface.align, surface.aspect, p) : null)
    const show = this.state.mapShow?.map === map ? this.state.mapShow : null
    const styles = this.state.markerStyles.hunger ?? []
    const pins = livePins(this.state.pins.filter((p) => p.game === 'hunger' && p.map === map), Date.now()).flatMap((p) => {
      const at = this.onSurface(map, p, surface)
      if (!at) return []
      const look = pinLook(p, styles)
      return [{ x: at.x, y: at.y, glyph: look.glyph, colour: look.colour ?? PIN_COLOURS[p.kind] ?? '#d0d4da', label: p.label }]
    })
    const spots = (show?.spots ?? []).flatMap((s) => {
      const q = s.cat === 'you' ? null : P(s)
      return q ? [{ x: q.x, y: q.y, label: s.label, step: s.step ?? null, cat: s.cat }] : []
    })
    const paths = (show?.paths ?? []).flatMap((path) => {
      const pts = path.pts.flatMap((p) => {
        const q = P(p)
        return q ? [[q.x, q.y] as const] : []
      })
      return pts.length >= 2 ? [{ pts, kind: path.kind }] : []
    })
    const mine = this.state.myPos[map]
    const level = levelOf(map)
    return {
      map,
      name: level?.name ?? HUNGER_MAPS.find((m) => m.id === map)?.name ?? map,
      picture,
      aspect: surface.aspect,
      title: show?.title ?? null,
      caption: show?.caption ?? null,
      raidEndsAt: this.state.raidClock?.endsAt ?? null,
      pins,
      spots,
      paths,
      me: mine ? this.onSurface(map, mine, surface) : null,
    }
  }

  /** Start placing a level mark ("Way down"): its marker type joins the player's own the first time, theirs to change. */
  startLevelMark(map: string, typeId: string): boolean {
    const next = withLevelMark(this.state.markerStyles.hunger ?? [], typeId)
    const s = next?.find((x) => x.id === typeId)
    if (!next || !s) return false
    if (next !== this.state.markerStyles.hunger) {
      this.set({ markerStyles: { ...this.state.markerStyles, hunger: next } })
      void this.savePins('hunger')
    }
    this.startPin('note', s.name, map, s.id)
    return true
  }

  /** A marker type of the player's own: its name, symbol and colour (null when one of those will not do). */
  addMarkerStyle(game: string, name: string, glyph: string, colour: string): MarkerStyle | null {
    const list = this.state.markerStyles[game] ?? []
    const s = list.length < MAX_MARKER_STYLES ? makeMarkerStyle(name, glyph, colour, Date.now()) : null
    if (!s) return null
    this.set({ markerStyles: { ...this.state.markerStyles, [game]: [...list, s] } })
    void this.savePins(game)
    return s
  }

  /** Change a marker type's name, symbol or colour: every marker of that type follows. */
  updateMarkerStyle(game: string, id: string, patch: { name?: string; glyph?: string; colour?: string }): boolean {
    const list = this.state.markerStyles[game] ?? []
    const old = list.find((s) => s.id === id)
    const next = old ? { ...old, name: (patch.name ?? old.name).trim().slice(0, 40), glyph: (patch.glyph ?? old.glyph).trim(), colour: (patch.colour ?? old.colour).toLowerCase() } : null
    if (!next || !isMarkerStyle(next)) return false
    this.set({ markerStyles: { ...this.state.markerStyles, [game]: list.map((s) => (s.id === id ? next : s)) } })
    void this.savePins(game)
    return true
  }

  /** Delete a marker type: its markers stay, as notes under their own names. */
  removeMarkerStyle(game: string, id: string): void {
    const list = this.state.markerStyles[game] ?? []
    if (!list.some((s) => s.id === id)) return
    this.set({
      markerStyles: { ...this.state.markerStyles, [game]: list.filter((s) => s.id !== id) },
      pins: this.state.pins.map((p) => {
        if (p.game !== game || p.style !== id) return p
        const { style: _gone, ...rest } = p
        return rest
      }),
    })
    void this.savePins(game)
  }

  /** Change a marker: its name, its note, and its kind or marker type of the player's own. */
  editPin(id: string, patch: { label?: string; note?: string; kind?: PinKind; style?: string }): boolean {
    const p = this.state.pins.find((x) => x.id === id)
    if (!p) return false
    if (patch.style && !(this.state.markerStyles[p.game] ?? []).some((s) => s.id === patch.style)) return false
    const { style: _style, note: _note, ...base } = p
    const style = patch.style ?? (patch.kind ? undefined : p.style)
    const note = (patch.note ?? p.note ?? '').trim().slice(0, 300)
    const next = { ...base, kind: patch.style ? ('note' as const) : (patch.kind ?? p.kind), label: (patch.label ?? p.label).trim().slice(0, 120) || p.label, ...(note ? { note } : {}), ...(style ? { style } : {}) }
    if (!isPin(next)) return false
    this.set({ pins: this.state.pins.map((x) => (x.id === id ? next : x)) })
    void this.savePins(p.game)
    return true
  }

  /** Move a marker to a point on its map's surface (kept on the atlas on HUNGER's plain map or exact picture). */
  movePin(id: string, x: number, y: number): boolean {
    const p = this.state.pins.find((q) => q.id === id)
    if (!p) return false
    const at = p.game === 'hunger' ? this.fromSurface(p.map, { x, y }) : { x, y }
    const { space: _space, ...base } = p
    const next = { ...base, x: Math.min(1, Math.max(0, at.x)), y: Math.min(1, Math.max(0, at.y)), ...(at.space ? { space: at.space } : {}) }
    if (!isPin(next)) return false
    this.set({ pins: this.state.pins.map((q) => (q.id === id ? next : q)) })
    void this.savePins(p.game)
    return true
  }

  placePendingPin(game: string, x: number, y: number): Pin | null {
    const d = this.state.pendingPin
    if (!d) return null
    // HUNGER's plain map is drawn from the atlas: a pin placed on it is kept in atlas fractions.
    const at = game === 'hunger' ? this.fromSurface(d.map, { x, y }) : { x, y }
    const p = makePin(game, d.map, at.x, at.y, d.kind, d.label, Date.now(), { note: d.where ?? undefined, loot: d.loot, ...(at.space ? { space: at.space } : {}), ...(d.style ? { style: d.style } : {}) })
    this.addPin(p)
    return p
  }

  pinsCode(ids: readonly string[]): string {
    return pinCode(this.state.pins.filter((p) => ids.includes(p.id)), Object.values(this.state.markerStyles).flat())
  }

  importPins(code: string): number | null {
    const got = readPinCodeFull(code, Date.now())
    if (!got) return null
    const fresh = got.pins.filter((g) => !this.state.pins.some((p) => p.game === g.game && p.map === g.map && Math.abs(p.x - g.x) < 0.002 && Math.abs(p.y - g.y) < 0.002 && p.kind === g.kind && p.style === g.style))
    if (fresh.length) {
      // The squad's own marker types come along (one already here keeps its look).
      const styles = { ...this.state.markerStyles }
      for (const g of new Set(fresh.map((p) => p.game))) {
        const mine = styles[g] ?? []
        const used = new Set(fresh.filter((p) => p.game === g && p.style).map((p) => p.style))
        const add = got.styles.filter((s) => used.has(s.id) && !mine.some((m) => m.id === s.id))
        if (add.length) styles[g] = [...mine, ...add].slice(0, MAX_MARKER_STYLES)
      }
      // A marker whose type did not fit stays, as a note.
      const pins = fresh.map((p) => {
        if (!p.style || (styles[p.game] ?? []).some((s) => s.id === p.style)) return p
        const { style: _gone, ...rest } = p
        return rest
      })
      this.set({ pins: [...this.state.pins, ...pins], markerStyles: styles })
      for (const g of new Set(fresh.map((p) => p.game))) void this.savePins(g)
    }
    return fresh.length
  }

  /**
   * A map picture: kept (saved on this PC) when it came from a file the player chose or from the fan
   * atlas; held for this session only when it came from the screen (captured frames are never written
   * to disk). Exact: the fan atlas's own map picture, which lines up with the place positions as it is.
   */
  async setMapPicture(game: string, map: string, png: Blob, keep: boolean, exact = false): Promise<boolean> {
    if (keep) {
      const ok = await this.bridge.saveOverhead(game, map, new Uint8Array(await png.arrayBuffer())).catch(() => false)
      if (!ok) return false
    }
    const old = this.state.mapPictures[map]
    if (old) URL.revokeObjectURL(old.url)
    // A new picture's shape is measured afresh (the old one's would misplace things until then).
    this.mapAspects.delete(map)
    this.measureShape(map, png)
    this.mapBlobs.set(map, png)
    this.savedGrays.delete(map)
    this.set({ mapPictures: { ...this.state.mapPictures, [map]: { url: URL.createObjectURL(png), kept: keep, ...(exact ? { exact: true } : {}) } } })
    if (exact || old?.exact) void this.savePins(game)
    return true
  }

  async forgetMapPicture(game: string, map: string): Promise<void> {
    const old = this.state.mapPictures[map]
    // A HUNGER map built into the app goes back to its built-in picture (the game's own art, lined up exactly).
    const builtInNext = game === 'hunger' && !old?.builtIn && !!this.bundle?.pictures.includes(map)
    // Pins and your position kept on the atlas's own picture (or a lined-up one, with the built-in picture next)
    // move onto the atlas where they sit now, so the next picture or the plain map shows them in the same places.
    const moved = !!old?.exact || builtInNext
    if (moved) this.pointsToAtlas(map)
    if (old?.kept) await this.bridge.deleteOverhead(game, map).catch(() => undefined)
    if (old) URL.revokeObjectURL(old.url)
    const { [map]: _gone, ...rest } = this.state.mapPictures
    this.mapBlobs.delete(map)
    this.savedGrays.delete(map)
    this.set({ mapPictures: rest })
    if (builtInNext) {
      const p = await this.builtInPicture(map)
      if (p && !this.state.mapPictures[map]) this.set({ mapPictures: { ...this.state.mapPictures, [map]: p } })
    }
    if (moved) void this.savePins(game)
  }

  /**
   * Pins and your position kept on a map's current picture, moved onto the atlas where they sit now
   * (through the picture's line-up), so a different picture or the plain map shows them in the same places.
   */
  private pointsToAtlas(map: string): void {
    const surface = this.surfaceFor(map)
    if (surface?.kind !== 'picture' || !surface.align) return
    const move = <T extends { x: number; y: number; space?: 'atlas' }>(p: T): T => {
      if (p.space === 'atlas') return p
      const a = this.toAtlas(map, p, surface)
      return a && a.x >= 0 && a.x <= 1 && a.y >= 0 && a.y <= 1 ? { ...p, x: a.x, y: a.y, space: 'atlas' } : p
    }
    const me = this.state.myPos[map]
    this.set({
      pins: this.state.pins.map((p) => (p.game === 'hunger' && p.map === map ? move(p) : p)),
      ...(me ? { myPos: { ...this.state.myPos, [map]: move(me) } } : {}),
    })
  }

  // --- HUNGER: place atlas, the map's answers, stash and quests ------------------------------------

  /** Fetch a map's place positions from hungermap.wiki (on the player's click) and keep them on this PC. */
  async fetchAtlas(map: string): Promise<string> {
    if (!isAtlasMap(map)) return 'Place positions are not available for that map.'
    this.set({ atlasBusy: map, atlasNote: null })
    const r = await this.bridge.fetchAtlas(map).catch((err: unknown) => ({ ok: false as const, error: String(err) }))
    if (!r.ok) {
      this.set({ atlasBusy: null, atlasNote: r.error })
      return r.error
    }
    const count = (c: string) => r.atlas.spots.filter((s) => s.c === c).length
    const note = `${r.atlas.name}: ${count('location')} places, ${count('extract')} balloon spots, ${count('quest')} quest spots, ${count('container')} containers.`
    const { [map]: _built, ...builtInAtlases } = this.state.builtInAtlases
    this.set({ atlases: { ...this.state.atlases, [map]: r.atlas }, builtInAtlases, atlasBusy: null, atlasNote: note })
    return note
  }

  /**
   * HUNGER: a map's picture from hungermap.wiki (the fan atlas; built from the game's own map art), on the
   * player's click: its tiles, put together here and kept on this PC. On the three maps it lines up exactly
   * with the place positions (fetched first when they are not here yet); a level under a map has the
   * picture only. "Remove picture" deletes it.
   */
  async fetchMapPicture(map: string): Promise<string> {
    if (!isPictureMap(map)) return 'The map picture is not available for that map.'
    if (this.state.pictureBusy) return 'Already getting a map picture.'
    const r = await this.getMapPicture(map)
    this.set({ atlasNote: r.note })
    return r.note
  }

  private async getMapPicture(map: string): Promise<{ ok: boolean; note: string }> {
    this.set({ pictureBusy: map, atlasNote: null })
    const done = (ok: boolean, note: string) => {
      this.set({ pictureBusy: null })
      return { ok, note }
    }
    const level = levelOf(map)
    if (!level && isAtlasMap(map) && !this.state.atlases[map]) {
      await this.fetchAtlas(map)
      if (!this.state.atlases[map]) return done(false, this.state.atlasNote ?? 'Could not get the place positions.')
    }
    const r = await this.bridge.fetchMapTiles(map).catch((err: unknown) => ({ ok: false as const, error: String(err) }))
    if (!r.ok) return done(false, r.error)
    const picture = await stitchTiles(r.tiles, r.cols, r.rows).catch(() => null)
    if (!picture) return done(false, 'The map picture could not be put together.')
    // Anything kept on the picture it replaces moves onto the atlas first, so it stays where it was.
    if (!level) this.pointsToAtlas(map)
    if (!(await this.setMapPicture('hunger', map, picture, true, true))) return done(false, 'The map picture could not be saved on this PC (disk full?).')
    if (level) return done(true, `${level.name}: the map picture is saved on this PC. The atlas has no place positions or scale for levels; set the scale by hand for distances.`)
    return done(true, `${this.state.atlases[map as AtlasMapId]?.name ?? map}: the map picture is saved on this PC, with every place lined up on it.`)
  }

  /**
   * HUNGER: every map's picture (the three maps with their place positions, and the 15 levels under them),
   * on the player's click, one map at a time. A map that already has a picture keeps it (a screenshot of
   * the player's own is never replaced); one of the three maps without place positions gets those.
   * Returns what it did.
   */
  async fetchEveryMap(): Promise<string> {
    if (this.state.pictureBusy || this.state.everyMap) return 'Already getting a map picture.'
    const todo = PICTURE_MAPS.filter((id) => !this.state.mapPictures[id] || (isAtlasMap(id) && !this.state.atlases[id]))
    if (!todo.length) {
      const note = `All ${PICTURE_MAPS.length} maps are already on this PC.`
      this.set({ atlasNote: note })
      return note
    }
    let failed = 0
    let last = ''
    this.set({ everyMap: { done: 0, total: todo.length, failed: 0 } })
    for (const [i, id] of todo.entries()) {
      const r =
        this.state.mapPictures[id] && isAtlasMap(id)
          ? await this.fetchAtlas(id).then((note) => ({ ok: !!this.state.atlases[id], note }))
          : await this.getMapPicture(id)
      if (!r.ok) {
        failed++
        last = r.note
        // Offline, or the site has moved: the rest would go the same way.
        if (/^Could not reach|moved to another site/.test(r.note)) {
          failed = todo.length - i + failed - 1
          break
        }
      }
      this.set({ everyMap: { done: i + 1, total: todo.length, failed } })
      // Gentle on the fan site: a short pause between maps.
      if (i < todo.length - 1) await new Promise((res) => setTimeout(res, 250))
    }
    const got = todo.length - failed
    const note = failed ? `Got ${got} of ${todo.length} maps; ${failed} could not be had. Last problem: ${last} Press it again to try those.` : `Done: all ${PICTURE_MAPS.length} maps are on this PC (${got} fetched now).`
    this.set({ everyMap: null, atlasNote: note })
    return note
  }

  /**
   * HUNGER: after a game patch, ask hungermap.wiki whether each map picture and place-position file the app
   * has (built in, or fetched before) is still the one it serves, and fetch again only the ones that changed.
   * A screenshot of the player's own is never replaced. Returns what it did.
   */
  async checkMapUpdates(): Promise<string> {
    if (this.state.pictureBusy || this.state.everyMap || this.state.mapCheck) return 'Already busy with the maps.'
    const pics = this.state.mapPictures
    const sources = PICTURE_MAPS.map((id) => ({
      id,
      picture: pics[id]?.builtIn ? ('built-in' as const) : pics[id]?.exact && pics[id]?.kept ? ('fetched' as const) : ('other' as const),
      atlas: !isAtlasMap(id) || !this.state.atlases[id] ? ('other' as const) : this.state.builtInAtlases[id] ? ('built-in' as const) : ('fetched' as const),
    }))
    this.set({ mapCheck: { phase: 'checking', done: 0, total: sources.length }, atlasNote: null })
    const r = await this.bridge.checkMapUpdates(sources).catch((err: unknown) => ({ ok: false as const, error: String(err) }))
    if (!r.ok) {
      this.set({ mapCheck: null, atlasNote: r.error })
      return r.error
    }
    const name = (id: string) => levelOf(id)?.name ?? HUNGER_MAPS.find((m) => m.id === id)?.name ?? id
    const redo = (v: string) => v === 'changed' || v === 'unknown'
    const todo = r.maps.filter((m) => redo(m.picture) || redo(m.atlas))
    const updated: string[] = []
    const problems: string[] = []
    for (const [i, m] of todo.entries()) {
      this.set({ mapCheck: { phase: 'updating', done: i, total: todo.length } })
      const what: string[] = []
      if (redo(m.atlas)) {
        const before = this.state.atlases[m.id as AtlasMapId]
        const note = await this.fetchAtlas(m.id)
        if (this.state.atlases[m.id as AtlasMapId] !== before) what.push('place positions')
        else problems.push(`${name(m.id)}: ${note}`)
      }
      if (redo(m.picture)) {
        const p = await this.getMapPicture(m.id)
        if (p.ok) what.push('picture')
        else problems.push(`${name(m.id)}: ${p.note}`)
      }
      if (what.length) updated.push(`${name(m.id)} (${what.join(' and ')})`)
      // Gentle on the fan site: a short pause between maps.
      if (i < todo.length - 1) await new Promise((res) => setTimeout(res, 250))
    }
    const asked = r.maps.filter((m) => m.picture !== 'skipped' || m.atlas !== 'skipped')
    const changed = todo.filter((m) => m.picture === 'changed' || m.atlas === 'changed').length
    const unsure = todo.length - changed
    const silent = r.maps.filter((m) => m.picture === 'failed' || m.atlas === 'failed').length
    const same = asked.length - todo.length - silent
    const own = sources.filter((s) => s.picture === 'other' && pics[s.id]).map((s) => name(s.id))
    const parts = [
      ...(changed ? [`${changed} had changed on the site`] : []),
      ...(unsure ? [`${unsure} had no record of which version ${unsure === 1 ? 'it was' : 'they were'}, so ${unsure === 1 ? 'it was' : 'they were'} fetched once (later checks can tell)`] : []),
      ...(silent ? [`${silent} did not answer (press it again to try ${silent === 1 ? 'that one' : 'those'})`] : []),
    ]
    const note = !asked.length
      ? 'No map here is from hungermap.wiki to check.'
      : `${!todo.length && !silent ? `All ${asked.length} maps are the same as on hungermap.wiki.` : `Checked ${asked.length} maps with hungermap.wiki: ${same} the same; ${parts.join('; ')}.`}${updated.length ? ` Updated: ${updated.join(', ')}.` : ''}${problems.length ? ` Not updated: ${problems.slice(0, 3).join(' ')}` : ''}${own.length ? ` Your own screenshot${own.length === 1 ? '' : 's'} (${own.join(', ')}) ${own.length === 1 ? 'is' : 'are'} kept as ${own.length === 1 ? 'it is' : 'they are'}.` : ''}`
    this.set({ mapCheck: null, atlasNote: note })
    return note
  }

  /** Delete the kept place positions (every map). */
  async forgetAtlases(): Promise<void> {
    await this.bridge.saveDoc('atlas', 'hunger', { version: 1, maps: {} }).catch(() => false)
    const { atlases, builtInAtlases } = this.withBuiltInAtlases({})
    const back = Object.keys(builtInAtlases).length > 0
    this.set({ atlases, builtInAtlases, atlasNote: back ? 'Fetched place positions deleted; the ones built into the app are back.' : 'Place positions deleted from this PC.', mapShow: null })
  }

  private readonly plainUrls = new Map<string, string>()
  /** The plain map (a grid; places are drawn over it) for a map without a picture. */
  private plainUrl(atlas: Atlas): string {
    const key = `${atlas.map}|${atlas.fetchedAt}`
    let url = this.plainUrls.get(key)
    if (!url) {
      url = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(schematicSvg(atlas))}`
      this.plainUrls.set(key, url)
    }
    return url
  }

  /** What the Map tab draws on for a map: your picture (lined up with the atlas when it can be), else the plain map. */
  surfaceFor(map: string): MapSurface | null {
    const atlas = isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null
    const pic = this.state.mapPictures[map]
    if (pic) {
      const aspect = this.mapAspects.get(map) ?? 1
      // The fan atlas's own map picture covers the same square as its place positions.
      if (pic.exact && atlas && Math.abs(aspect - 1) < 0.02) return { kind: 'picture', url: pic.url, kept: pic.kept, aspect: 1, align: EXACT_ALIGN, atlas, widthM: atlas.widthM, anchors: 0 }
      const named = atlas ? anchorsFrom(this.state.pins.filter((p) => p.game === 'hunger' && p.map === map && p.space !== 'atlas'), atlas) : []
      const anchors = [...named, ...(this.state.lineup[map] ?? [])]
      const align = atlas ? fitAlign(anchors, aspect, atlas.widthM) : null
      const manual = this.state.mapScales[map] ?? null
      const widthM = atlas && align && (align.n >= 2 || !manual) ? pictureWidthM(align, atlas) : manual
      return { kind: 'picture', url: pic.url, kept: pic.kept, aspect, align, atlas, widthM, anchors: anchors.length }
    }
    if (!atlas) return null
    const align = schematicAlign(atlas)
    return { kind: 'plain', url: this.plainUrl(atlas), kept: true, aspect: 1, align, atlas, widthM: Math.round(atlas.widthM / align.s), anchors: 0 }
  }

  /** A point kept in picture or atlas fractions, on the map's surface (null when it cannot be placed there). */
  onSurface(map: string, p: { x: number; y: number; space?: 'atlas' }, surface: MapSurface | null = this.surfaceFor(map)): { x: number; y: number } | null {
    if (!surface) return null
    if (p.space === 'atlas') return surface.align ? toPicture(surface.align, surface.aspect, p) : null
    return surface.kind === 'picture' ? { x: p.x, y: p.y } : null
  }

  /** A point on the map's surface, as it is kept: atlas fractions on the plain map and the atlas's own picture, picture fractions on your picture. */
  fromSurface(map: string, p: { x: number; y: number }): { x: number; y: number; space?: 'atlas' } {
    const s = this.surfaceFor(map)
    return (s?.kind === 'plain' || s?.align?.exact) && s.align ? { ...fromPicture(s.align, s.aspect, p), space: 'atlas' } : { x: p.x, y: p.y }
  }

  /** A point kept in picture or atlas fractions, on the atlas (null without place positions). */
  toAtlas(map: string, p: { x: number; y: number; space?: 'atlas' }, surface: MapSurface | null = this.surfaceFor(map)): { x: number; y: number } | null {
    if (p.space === 'atlas') return { x: p.x, y: p.y }
    return surface?.kind === 'picture' && surface.align ? fromPicture(surface.align, surface.aspect, p) : null
  }

  /** Where you are on a map: in atlas fractions, and on its surface. */
  meAtlas(map: string): { x: number; y: number } | null {
    const me = this.state.myPos[map]
    return me ? this.toAtlas(map, me) : null
  }

  meOnSurface(map: string): { x: number; y: number } | null {
    const me = this.state.myPos[map]
    return me ? this.onSurface(map, me) : null
  }

  /** What the map's answers need: the map, place positions, where you are, your stash, this raid. */
  private mapCtx(): MapCtx {
    const map = this.hungerMap()
    const now = Date.now()
    const surface = this.surfaceFor(map)
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : undefined
    const sightings: Sighting[] = []
    for (const p of livePins(this.state.pins, now)) {
      if (p.game !== 'hunger' || p.map !== map || !(p.kind === 'player' || p.kind === 'shots' || p.kind === 'danger')) continue
      const a = this.toAtlas(map, p, surface)
      if (a) sightings.push({ ...a, kind: p.kind, label: p.label, ageMin: (now - p.at) / 60_000 })
    }
    if (atlas)
      for (const n of this.state.raidNotes) {
        if (!(n.kind === 'player' || n.kind === 'shots' || n.kind === 'danger')) continue
        const loc = locationNamed(atlas, n.where)
        if (loc) sightings.push({ x: loc.x, y: loc.y, kind: n.kind, label: `${n.text} at ${n.where}`, ageMin: (now - n.at) / 60_000 })
      }
    const clock = this.state.raidClock
    const left = clock ? Math.max(0, (clock.endsAt - now) / 60_000) : null
    const length = Number(this.settings?.context.hunger?.raidMinutes ?? 25)
    const objective = this.state.report?.profileId === 'hunger' && typeof this.state.report.context.questObjective === 'string' ? this.state.report.context.questObjective : null
    const me = this.state.myPos[map]
    return {
      map,
      atlases: this.state.atlases,
      me: me ? this.toAtlas(map, me, surface) : null,
      book: this.state.stash,
      sightings,
      minutesIn: left !== null && Number.isFinite(length) && length > 0 ? Math.max(0, length - left) : null,
      minutesLeft: left,
      party: partyFrom(this.settings?.context.hunger?.party),
      active: this.state.raidMap.active[map] ?? [],
      visited: this.state.raidMap.visited,
      checked: this.state.raidMap.checked,
      view: this.state.checkView,
      keyLog: this.state.keyLog,
      found: this.state.raidMap.found,
      route: this.state.raidMap.route,
      objective,
      raidLength: Number.isFinite(length) && length > 0 ? length : 25,
    }
  }

  /** Apply what a map answer changes (your spot, balloons up, places looted, the run) and draw it. */
  private applyMapAnswer(a: MapAnswer): void {
    const map = this.hungerMap()
    if (a.me) this.setMyPos('hunger', map, { ...a.me, space: 'atlas' })
    const rm = this.state.raidMap
    if (a.active || a.visited || a.route !== undefined) this.set({ raidMap: { ...rm, active: a.active ? { ...rm.active, [map]: a.active } : rm.active, visited: a.visited ?? rm.visited, route: a.route !== undefined ? a.route : rm.route } })
    if (a.checked || a.found) this.syncRaidKeys(map, a.checked ?? rm.checked, a.found ?? rm.found)
    if (a.view) this.setCheckView(a.view)
    if (a.clear) this.set({ mapShow: null })
    else if (a.show) this.set({ mapShow: { ...a.show, at: Date.now() } })
    if (a.raidPlan) this.set({ raidPlan: { map: a.raidPlan.map, picks: a.raidPlan.ids, start: a.raidPlan.startKind === 'here' ? 'here' : 'best', raidMin: a.raidPlan.raidMin, plan: a.raidPlan, text: raidPlanLine(a.raidPlan) } })
  }

  /** Show something on the Map tab (the Quests tab's "Show on map", the layer buttons); null clears it. */
  showOnMap(show: MapShow | null): void {
    this.set({ mapShow: show ? { ...show, at: Date.now() } : null })
  }

  /**
   * HUNGER: the way from where you are to a point on a map (somewhere clicked on the Map tab, in atlas
   * fractions), drawn on it. A route is live help: during an expedition it shows only when live help is
   * on, like any map answer. Returns what to say.
   */
  routeToSpot(map: string, at: { x: number; y: number }, label: string, mode: RouteMode = 'best'): string {
    const ctx = this.mapCtx()
    const here = map === ctx.map
    const a = routeToPoint({ ...ctx, map, me: this.meAtlas(map), sightings: here ? ctx.sightings : [], minutesIn: here ? ctx.minutesIn : null }, at, label, mode)
    if (!a) return 'Routes need the place positions for this map.'
    if (!this.liveAllowed()) return 'Not drawn: live help is off during expeditions (Coach settings). Ask again when the expedition ends.'
    if (a.show) this.set({ mapShow: { ...a.show, at: Date.now() } })
    return a.text
  }

  /**
   * HUNGER: plan a raid on a map (the Map tab's Plan tab): one route through the quests ticked that fits the
   * raid time, from the start chosen ('best' spawn, 'here', or a spawn's key), and what to pack. Drawn on the
   * map. A route is live help: during an expedition it shows only when live help is on. Returns what to say.
   */
  planRaid(map: AtlasMapId, picks: readonly string[], start: string, raidMin: number): string {
    const atlas = this.state.atlases[map]
    if (!atlas) return 'Plans need the place positions for this map.'
    if (!this.liveAllowed()) return 'Not drawn: live help is off during expeditions (Coach settings). Plan between raids, or ask again when the expedition ends.'
    const ctx = this.mapCtx()
    const here = ctx.map === map
    const me = start === 'here' ? this.meAtlas(map) : null
    const plan = planRaidRoute(atlas, {
      ids: picks,
      book: this.state.stash,
      raidMin: Math.max(1, Math.min(120, raidMin)),
      start: me ? { kind: 'here', at: me } : start === 'best' || start === 'here' ? { kind: 'best' } : { kind: 'spawn', key: start },
      dangers: dangersFrom(atlas, here ? ctx.sightings : [], here ? ctx.minutesIn : null),
      active: here ? ctx.active : [],
    })
    if (!plan) return 'Tick a quest with an objective on this map.'
    const text = raidPlanLine(plan)
    const show = raidPlanDrawing(plan)
    this.set({
      raidPlan: { map, picks, start, raidMin: plan.raidMin, plan, text },
      mapShow: { map, title: 'Raid plan', caption: `${plan.stops.length} stop${plan.stops.length === 1 ? '' : 's'}, about ${Math.round(plan.totalMin)} min`, ...show, at: Date.now() },
    })
    return text
  }

  /** Forget the raid plan and take it off the map. */
  clearRaidPlan(): void {
    this.set({ raidPlan: null, ...(this.state.mapShow?.title === 'Raid plan' ? { mapShow: null } : {}) })
  }

  /**
   * Show quests on the Map tab (the Quests tab's "Show on map"): their spots in a short order. The answer's words come
   * back (what each needs, where it is); "needsAtlas" says the map's place positions are not on this PC yet.
   */
  showQuests(ids: readonly string[], mine = false): { text: string; shown: boolean; needsAtlas: string | null } {
    const quests = ids.map((id) => questById(id)).filter((q): q is NonNullable<typeof q> => !!q)
    const a = questMapAnswer(quests, this.mapCtx())
    if (a.show) this.set({ mapShow: { ...a.show, ...(mine ? { mine } : {}), at: Date.now() } })
    return { text: a.text, shown: !!a.show, needsAtlas: a.needsAtlas ?? null }
  }

  /**
   * HUNGER: the quests you are on, plotted on the map (the Main screen's and the Quests tab's button); quests already
   * done are left out. The drawing keeps up: a quest you start goes on it, one you finish comes off.
   */
  plotMyQuests(): { text: string; shown: boolean; needsAtlas: string | null } {
    const ids = myQuests(this.state.stash).map((q) => q.id)
    if (!ids.length) return { text: 'You are not on any quests yet. Press “I’m on it” on a quest, or say “I’m on the watchtowers quest”.', shown: false, needsAtlas: null }
    const r = this.showQuests(ids, true)
    return ids.length > QUESTS_DRAWN ? { ...r, text: `The first ${QUESTS_DRAWN} of your ${ids.length} quests. ${r.text}` } : r
  }

  /**
   * A drawing of quests keeps up with the quest list: a quest ticked done comes off the map, and "your quests" takes on
   * one you start. It stays on the same map and keeps its framing; with nothing left to draw, the drawing goes.
   */
  private followQuests(): void {
    const show = this.state.mapShow
    const drawn = show?.quests
    if (!show || !drawn) return
    const book = this.state.stash
    const want = show.mine ? myQuests(book).slice(0, QUESTS_DRAWN).map((q) => q.id) : drawn.filter((id) => !book.done.includes(id))
    const quests = want.map((id) => questById(id)).filter((q): q is NonNullable<typeof q> => !!q)
    const a = quests.length ? questMapAnswer(quests, this.mapCtx(), show.map) : null
    // The same quests drawn as before (only the ones with a spot on this map count): leave the drawing as it is.
    const next = a?.show?.quests ?? []
    if (a?.show && next.length === drawn.length && next.every((id, i) => id === drawn[i])) return
    this.set({ mapShow: a?.show ? { ...a.show, ...(show.mine ? { mine: true } : {}), at: show.at } : null })
  }

  /** Ask the map (the Map tab's box and buttons): the same as asking the coach, so live help rules apply. */
  askMap(question: string, cloud: CloudStatus): Promise<void> {
    return this.ask(question, 'text', cloud)
  }

  /** Mark a balloon up or not up this raid (the Map tab's list). */
  setBalloon(map: string, key: string, up: boolean): void {
    const rm = this.state.raidMap
    const list = rm.active[map] ?? []
    this.set({ raidMap: { ...rm, active: { ...rm.active, [map]: up ? [...new Set([...list, key])] : list.filter((k) => k !== key) } } })
  }

  /** Mark a place looted (or not) this raid. */
  setLooted(label: string, looted: boolean): void {
    const rm = this.state.raidMap
    this.set({ raidMap: { ...rm, visited: looted ? [...new Set([...rm.visited, label])] : rm.visited.filter((v) => v !== label) } })
  }

  /** Tick a check (a key spawn, a door, a container) done this raid, or untick it. */
  setChecked(id: string, done: boolean, map: string = this.hungerMap()): void {
    const rm = this.state.raidMap
    // Unticked: a key it was said to give this raid goes with the tick.
    this.syncRaidKeys(map, done ? [...new Set([...rm.checked, id])].slice(-200) : rm.checked.filter((v) => v !== id), done ? rm.found : rm.found.filter((f) => f.id !== id))
  }

  /**
   * This raid's ticks and finds, and your key log with them: a key spot newly ticked is one more check there,
   * a key newly found is one more find (a tick or a find taken back comes off again). Other ticks only move.
   */
  private syncRaidKeys(map: string, checked: readonly string[], found: readonly KeyFind[]): void {
    const rm = this.state.raidMap
    let log = this.state.keyLog
    const key = (id: string) => id.startsWith('k:')
    const same = (a: KeyFind, b: KeyFind) => a.id === b.id && a.key === b.key
    // Finds taken back first (a find needs its check), then ticks, then new finds.
    for (const f of rm.found) if (!found.some((x) => same(x, f))) log = noteFind(log, map, f.id, f.key, -1)
    for (const id of rm.checked) if (key(id) && !checked.includes(id)) log = noteCheck(log, map, id, -1)
    for (const id of checked) if (key(id) && !rm.checked.includes(id)) log = noteCheck(log, map, id, 1)
    const day = new Date().toISOString().slice(0, 10)
    for (const f of found) if (!rm.found.some((x) => same(x, f))) log = noteFind(log, map, f.id, f.key, 1, day)
    const changed = log !== this.state.keyLog
    this.set({ raidMap: { ...rm, checked, found }, ...(changed ? { keyLog: log } : {}) })
    if (changed) void this.saveExpeditions()
  }

  /** "Found a key" on a key spot's line: the spot is ticked and the key counted in your key log. */
  foundKey(id: string, key: string | null, map: string = this.hungerMap()): void {
    const rm = this.state.raidMap
    if (rm.found.some((f) => f.id === id)) return
    this.syncRaidKeys(map, [...new Set([...rm.checked, id])].slice(-200), [...rm.found, { id, key: (key ?? UNNAMED_KEY).slice(0, 60) }])
  }

  /** Take back this raid's "found a key" on a spot (the tick stays). */
  unfoundKey(id: string, map: string = this.hungerMap()): void {
    const rm = this.state.raidMap
    this.syncRaidKeys(map, rm.checked, rm.found.filter((f) => f.id !== id))
  }

  /** Forget your key log (every map). This raid's ticks stay. */
  clearKeyLog(): void {
    this.set({ keyLog: EMPTY_KEY_LOG, raidMap: { ...this.state.raidMap, found: [] } })
    void this.saveExpeditions()
  }

  /**
   * HUNGER: what is worth checking around you on a map, key spawns first, and the map's key round. From the place
   * positions and where you are (a spot you gave, or one that may be shown): what can be there, not what is there
   * now. `held` when it comes from live help that is off during an expedition.
   */
  checksNow(map: string): { readonly set: ViewSet | null; readonly round: KeyRound | null; readonly held: boolean; readonly located: boolean } {
    const atlas = isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null
    if (!atlas) return { set: null, round: null, held: false, located: false }
    const me = this.meAtlas(map)
    const checked = this.state.raidMap.checked
    const round = keyRound(atlas, me, checked, this.state.keyLog)
    // Held like any HUNGER answer while live help is off during an expedition (fails closed).
    const held = !this.liveAllowed()
    return { set: held ? null : viewChecks(atlas, me, { book: this.state.stash, checked, log: this.state.keyLog }, this.state.checkView), round: held ? null : round, held, located: !!me }
  }

  /** Change what the check list shows (kinds, reach, kept on the map, ticked lines). Remembered on this PC. */
  setCheckView(patch: Partial<CheckView>): void {
    const view = readCheckView({ ...this.state.checkView, ...patch })
    this.set({ checkView: view })
    try {
      localStorage.setItem(CHECK_VIEW_KEY, JSON.stringify(view))
    } catch {
      // Storage unavailable: the choice lasts until the app closes.
    }
  }

  /**
   * The check list as marks for the map, when the player keeps it there: the kinds and reach of the view,
   * measured from where they are, so it follows them. Held like the list itself (fails closed).
   */
  checkOverlay(map: string): readonly CheckMark[] {
    if (!this.state.checkView.onMap) return []
    const set = this.checksNow(map).set
    return set ? checkMarks(set.checks) : []
  }

  /** Forget this raid's map state (balloons up, places looted, the run) and the drawing. */
  resetRaidMap(): void {
    this.keyCalled.clear()
    this.set({ raidMap: NO_RAID_MAP, mapShow: null, spawnOpener: null })
  }

  /** Line your picture up with the atlas: a named place clicked on the picture. Two or more line it up. */
  addLineup(map: string, a: { x: number; y: number }, p: { x: number; y: number }, label: string): void {
    const list = (this.state.lineup[map] ?? []).filter((k) => k.label !== label)
    this.set({ lineup: { ...this.state.lineup, [map]: [...list, { a, p, label }].slice(-12) } })
    void this.savePins('hunger')
  }

  clearLineup(map: string): void {
    const { [map]: _gone, ...rest } = this.state.lineup
    this.set({ lineup: rest })
    void this.savePins('hunger')
  }

  // The stash book: saved a moment after the last change.
  private stashTimer: ReturnType<typeof setTimeout> | null = null
  // Each raid started gets a number, so an untick knows whether a raid's haul is still the one items came off.
  private raidNo = 0
  // What each quest ticked done in this session took (the drop in its items), whether you were on it, and in which
  // raid: an untick by any route (Undo, the Quests tab, "not done X", the coach) puts the items back. Not kept after
  // a restart.
  private took = new Map<string, { used: readonly Used[]; active: boolean; raid: number | null }>()

  /** A new stash book. Returns true when unticking a quest put back items that ticking it took. */
  setStash(next: StashBook): boolean {
    const prev = this.state.stash
    const before = new Set(prev.done)
    const ticked = next.done.filter((id) => !before.has(id))
    const after = new Set(next.done)
    const unticked = prev.done.filter((id) => !after.has(id))
    // One quest ticked: what it took is the drop in its items (two at once could share an item, so neither is kept).
    if (ticked.length === 1) this.took.set(ticked[0], { used: usedBetween(ticked[0], prev, next), active: prev.active.includes(ticked[0]), raid: this.state.raidClock ? this.raidNo : null })
    let book = next
    let back = false
    for (const id of unticked) {
      const t = this.took.get(id)
      this.took.delete(id)
      if (!t?.used.length) continue
      // Off this raid's haul and still in that raid: back in the haul. Otherwise that haul has gone (into the stash, or
      // lost), so the items go back in the stash.
      const sameRaid = t.raid !== null && !!this.state.raidClock && t.raid === this.raidNo
      book = undoComplete(book, id, sameRaid ? t.used : t.used.map((u) => ({ item: u.item, stash: u.stash + u.haul, haul: 0 })), false)
      back = true
    }
    this.set({ stash: book })
    this.followQuests()
    if (ticked.length) this.noteTicked(ticked)
    if (unticked.length) this.noteUnticked(unticked)
    if (this.stashTimer) clearTimeout(this.stashTimer)
    this.stashTimer = setTimeout(() => {
      this.stashTimer = null
      void this.bridge.saveDoc('stash', 'hunger', this.state.stash).catch(() => false)
    }, 400)
    return back
  }

  /** The expedition ended: this raid's haul goes into the stash (extracted) or is lost (died). */
  endHaul(extracted: boolean): string {
    this.flushPickups()
    const b = this.state.stash
    const n = Object.values(b.haul).reduce((s, x) => s + x, 0)
    const again = this.amendAuto(extracted ? 'extracted' : 'died')
    if (again) return again
    this.recordExpedition(extracted ? 'extracted' : 'died', b.haul)
    this.setStash(extracted ? extractHaul(b) : loseHaul(b))
    this.resetRaidMap()
    const logged = ' Logged in your expeditions (Progress).'
    const worth = worthText(worthOf(b.haul))
    if (extracted) return (n ? `Added ${n} item${n === 1 ? '' : 's'} from this raid to your stash${worth ? `, ${worth}` : ''}.` : 'Extracted. Nothing was noted in this raid\'s haul.') + logged
    return (n ? `This raid's haul (${n} item${n === 1 ? '' : 's'}${worth ? `, ${worth}` : ''}) is gone.` : 'Noted.') + logged
  }

  /**
   * HUNGER: one item counted in (+1) or out (−1) with a click: this raid's haul while a raid timer is set, else the
   * stash. Returns what to say: how many you have and what your quests still want of it.
   */
  countItem(item: string, delta: number): string {
    const inRaid = !!this.state.raidClock
    const b = this.state.stash
    this.setStash(inRaid ? addToHaul(b, item, delta) : addToStash(b, item, delta))
    return countLine(item, this.state.stash, inRaid)
  }

  /**
   * HUNGER: a quest finished (Done): ticked off, off the map, and the items it needs taken out of the stash (handed
   * in, or left where it said). Returns what to say, and Undo, which puts it all back.
   */
  finishQuest(id: string): { text: string; undo: (() => string) | null } {
    const q = questById(id)
    const b = this.state.stash
    if (!q || b.done.includes(id)) return { text: q ? `${q.name} is already done.` : 'No such quest.', undo: null }
    const drawn = !!this.state.mapShow?.quests?.includes(id)
    const { book, used } = completeQuest(b, id)
    this.setStash(book)
    return { text: `${q.name}: done.${drawn ? ' It is off the map.' : ''}${used.length ? ` ${usedLine(used)}` : ''}`, undo: () => this.unfinishQuest(id) }
  }

  /** HUNGER: a quest unticked (Undo, the Quests tab): not done, on it again if you were, and what it took put back. */
  unfinishQuest(id: string): string {
    const q = questById(id)
    const b = this.state.stash
    if (!q || !b.done.includes(id)) return q ? `${q.name} is not ticked.` : 'No such quest.'
    const wasOn = !!this.took.get(id)?.active
    const back = this.setStash(wasOn ? markActive(markDone(b, id, false), id) : markDone(b, id, false))
    return `${q.name}: not done after all.${back ? ' Its items are back.' : ''}`
  }

  // --- HUNGER: the expedition log ---------------------------------------------------------------

  // Quests ticked since the last expedition ended; when the player last put themselves on each map; the last raid clock.
  private questsSince: string[] = []
  /** This raid's places (each time you were put on the map), and the guns seen in your hands: kept with the raid. */
  private raidPath: { map: string; p: ExpeditionSpot; at: number }[] = []
  private gunsSeen = new Set<string>()
  private posAt: Record<string, number> = {}
  private lastClock: RaidClock | null = null

  /** Quests just ticked: with the raid logged a moment ago (handed in at the Chateau), else with the raid under way. */
  private noteTicked(ids: readonly string[]): void {
    const last = this.state.lastExpedition
    const e = last ? this.state.expeditions.find((x) => x.id === last.id) : undefined
    if (last && e && Date.now() - last.at < 45 * 60_000 && !(this.lastClock && this.lastClock.setAt > last.at)) {
      this.replaceExpedition({ ...e, quests: [...new Set([...(e.quests ?? []), ...ids])].slice(0, 100) })
      return
    }
    this.questsSince = [...new Set([...this.questsSince, ...ids])].slice(-100)
  }

  /** Quests unticked (Undo, or ticked by mistake): no longer logged with this raid, or with the raid just logged. */
  private noteUnticked(ids: readonly string[]): void {
    const gone = new Set(ids)
    this.questsSince = this.questsSince.filter((id) => !gone.has(id))
    const last = this.state.lastExpedition
    const e = last ? this.state.expeditions.find((x) => x.id === last.id) : undefined
    if (!last || !e?.quests?.some((id) => gone.has(id)) || Date.now() - last.at >= 45 * 60_000) return
    const { quests, ...rest } = e
    const left = quests.filter((id) => !gone.has(id))
    this.replaceExpedition(left.length ? { ...rest, quests: left } : rest)
  }

  /** Log the expedition that just ended: map, result, the haul as it was, quests ticked, and where it ended when known. */
  private recordExpedition(outcome: Outcome, haul: Readonly<Record<string, number>>, said?: string): Expedition {
    const now = Date.now()
    const map = this.hungerMap()
    const atlas = isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null
    const prev = this.state.lastExpedition?.at ?? 0
    // The start, from a raid timer set for this raid (said with time left, it is worked back from the raid length).
    const clock = this.state.raidClock ?? this.lastClock
    const length = Number(this.settings?.context.hunger?.raidMinutes ?? 25)
    let startedAt: number | undefined
    if (clock && clock.setAt > prev && clock.setAt <= now && now - clock.setAt < 3 * 3600_000) {
      const fromEnd = Number.isFinite(length) && length > 0 ? clock.endsAt - length * 60_000 : clock.setAt
      startedAt = Math.max(Math.min(clock.setAt, fromEnd), now - 3 * 3600_000)
    }
    // Where: the place said ("I died at the mill"), else where the player last put themselves on this map in this raid.
    const named = said ? placeSaid(said, atlas) : null
    let at: ExpeditionSpot | undefined = named ? { x: named.x, y: named.y, space: 'atlas' } : undefined
    let place = named?.place
    const me = this.state.myPos[map]
    if (!at && me && (this.posAt[map] ?? 0) >= (startedAt ?? Math.max(prev, now - 45 * 60_000))) {
      at = { x: me.x, y: me.y, ...(me.space === 'atlas' ? { space: 'atlas' as const } : {}) }
      const a = this.toAtlas(map, me)
      place = a && atlas ? nearestLocation(atlas, a)?.n : undefined
    }
    const note = said ? noteFromWords(said, named?.place ?? null) : undefined
    const kit = this.raidKit().slice(0, MAX_GUNS)
    const used = [...this.gunsSeen].slice(0, MAX_GUNS)
    const since = startedAt ?? Math.max(prev, now - 45 * 60_000)
    const walked = this.raidPath.filter((x) => x.map === map && x.at >= since).slice(-MAX_PATH)
    const path = walked.map((x) => x.p)
    const kept = Object.fromEntries(
      Object.entries(haul)
        .map(([k, n]) => [k, Math.round(n)] as const)
        .filter(([k, n]) => k.length <= 80 && n >= 1 && n <= 1_000_000),
    )
    const worth = Math.round(worthOf(kept).copper)
    const kills = Object.fromEntries(Object.entries(this.state.raidKills).slice(0, MAX_KILLERS))
    // The stash after this raid (what was brought out goes into it).
    const after: Record<string, number> = { ...this.state.stash.stash }
    if (outcome === 'extracted') for (const [k, n] of Object.entries(kept)) after[k] = (after[k] ?? 0) + n
    const stashWorth = Math.round(worthOf(after).copper)
    const seen = this.watcher.close(outcome)
    const replay = seen?.trace?.close(now, path.length >= 2 ? walked.map((x) => x.at) : []) ?? null
    const e: Expedition = {
      id: expeditionId(now),
      map,
      endedAt: now,
      ...(startedAt ? { startedAt } : {}),
      outcome,
      haul: kept,
      ...(this.questsSince.length ? { quests: this.questsSince.slice(0, 100) } : {}),
      ...(at ? { at } : {}),
      ...(place ? { place } : {}),
      party: partyFrom(this.settings?.context.hunger?.party),
      ...(note ? { note } : {}),
      ...(kit.length ? { kit } : {}),
      ...(used.length ? { gunsUsed: used } : {}),
      ...(path.length >= 2 ? { path } : {}),
      ...(worth > 0 ? { worth } : {}),
      ...(Object.keys(kills).length ? { kills } : {}),
      stashWorth,
      ...(this.state.raidSounds.shots || this.state.raidSounds.explosions ? { sounds: { shots: this.state.raidSounds.shots, near: this.state.raidSounds.near, mid: this.state.raidSounds.mid, far: this.state.raidSounds.far, explosions: this.state.raidSounds.explosions, fights: this.state.raidSounds.fights } } : {}),
      ...(this.state.challenge?.taken ? { challenge: this.challengeResult(outcome, kept, worth, kills, startedAt, now) } : {}),
      ...(seen ? { watch: seen.report } : {}),
      ...(replay ? { replay } : {}),
    }
    this.set({ watch: { ...this.state.watch, auto: null, debrief: seen?.text ? { id: e.id, text: seen.text } : null } })
    this.questsSince = []
    this.raidPath = []
    this.gunsSeen.clear()
    // The raid is over: the timer stops.
    this.set({ expeditions: addExpedition(this.state.expeditions, e), lastExpedition: { id: e.id, at: now }, raidClock: null, raidKills: {}, modeCount: 0, askAbout: this.settings?.context.hunger?.askAfter === 0 ? null : e.id, ...(this.state.challenge?.taken ? { challenge: null } : {}) })
    void this.saveExpeditions()
    queueMicrotask(() => (this.train.release(), this.afterHold()))
    if (e.challenge?.done) this.boardBeaten(e.challenge.code, e.id)
    return e
  }

  // --- HUNGER: raids started and ended for you ---------------------------------------------------

  /** The raid logged for you, with what it takes to put it right or take it back. */
  private autoRaid: { readonly id: string; readonly at: number; readonly outcome: Outcome; readonly haul: Readonly<Record<string, number>>; readonly before: Pick<SessionState, 'raidClock' | 'raidKills' | 'raidMap' | 'raidNotes' | 'modeCount' | 'challenge' | 'lastExpedition'> } | null = null

  /** The screen shows a raid has begun: its timer starts when live help is your choice, else only its start is noted for the record. */
  private autoStart(at: number): void {
    if (this.state.raidClock && this.raidRunning(Date.now())) return
    const length = Number(this.settings?.context.hunger?.raidMinutes ?? 25)
    const clock: RaidClock = { setAt: at, endsAt: at + (Number.isFinite(length) && length > 0 ? length : 25) * 60_000 }
    if (!this.liveChosen()) {
      this.lastClock = clock
      return
    }
    if (this.state.raidClock) this.set({ raidClock: null })
    this.setRaidClock(clock)
    this.set({ watch: { ...this.state.watch, startedAt: at } })
    this.flash('Raid started: the timer is running.')
  }

  /** The death or extraction screen: the raid is logged as if you had pressed the button, with a way to take it back. */
  private autoEnd(outcome: Outcome): void {
    const { raidClock, raidKills, raidMap, raidNotes, modeCount, challenge, lastExpedition } = this.state
    this.flushPickups()
    const haul = this.state.stash.haul
    this.endHaul(outcome === 'extracted')
    const id = this.state.lastExpedition?.id
    if (!id) return
    const at = Date.now()
    this.autoRaid = { id, at, outcome, haul, before: { raidClock, raidKills, raidMap, raidNotes, modeCount, challenge, lastExpedition } }
    this.set({ watch: { ...this.state.watch, auto: { id, outcome, at } } })
    const text = `Raid logged: ${outcome === 'extracted' ? 'you got out' : 'you died'}.${this.state.watch.debrief ? ` ${this.state.watch.debrief.text}` : ''}`
    this.flash(text)
    if (this.watcher.talk() === 'Everything') this.watchSay(text, false)
  }

  /** The raid just logged for you, when what you say now is about that one (not a raid since). */
  private autoNow(): { readonly a: NonNullable<CoachSession['autoRaid']>; readonly e: Expedition } | null {
    const a = this.autoRaid
    if (!a || Date.now() - a.at > 10 * 60_000 || this.state.lastExpedition?.id !== a.id || this.state.raidClock || this.watcher.running()) return null
    const e = this.state.expeditions.find((x) => x.id === a.id)
    return e ? { a, e } : null
  }

  /** A raid's haul into the stash (+1) or back out of it (−1). */
  private haulToStash(haul: Readonly<Record<string, number>>, sign: 1 | -1): void {
    this.setStash(Object.entries(haul).reduce((b, [item, n]) => addToStash(b, item, sign * n), this.state.stash))
  }

  /**
   * "I died at the mill", or Got out, just after the raid was logged for you: the same raid, not a second one. What
   * you say goes with it; when you say it ended the other way, the log and the stash are put right.
   */
  private amendAuto(outcome: Outcome, said?: string): string | null {
    const now = this.autoNow()
    if (!now) return null
    const { a, e } = now
    this.autoRaid = null
    // Picked up and told since: part of the same raid.
    const late = this.state.stash.haul
    const haul = { ...a.haul }
    for (const [k, n] of Object.entries(late)) haul[k] = (haul[k] ?? 0) + n
    if (e.outcome !== outcome) this.haulToStash(a.haul, outcome === 'extracted' ? 1 : -1)
    this.setStash(outcome === 'extracted' ? extractHaul(this.state.stash) : loseHaul(this.state.stash))
    const atlas = isAtlasMap(e.map) ? (this.state.atlases[e.map] ?? null) : null
    const named = said ? placeSaid(said, atlas) : null
    const note = said ? noteFromWords(said, named?.place ?? null) : undefined
    const kept = Object.fromEntries(Object.entries(haul).filter(([k, n]) => k.length <= 80 && n >= 1 && n <= 1_000_000))
    const worth = Math.round(worthOf(kept).copper)
    const { killedBy, worth: _w, ...rest } = e
    this.replaceExpedition({
      ...rest,
      outcome,
      haul: kept,
      stashWorth: Math.round(worthOf(this.state.stash.stash).copper),
      ...(worth > 0 ? { worth } : {}),
      ...(killedBy && outcome === 'died' ? { killedBy } : {}),
      ...(named ? { at: { x: named.x, y: named.y, space: 'atlas' as const }, place: named.place } : {}),
      ...(note ? { note } : {}),
    })
    if (e.outcome !== outcome && e.challenge?.done) this.setExpeditionChallenge(e.id, null)
    this.set({ watch: { ...this.state.watch, auto: null, ...(e.outcome !== outcome && this.state.watch.debrief ? { debrief: null } : {}) } })
    const where = named ? ` near ${named.place}` : ''
    return e.outcome === outcome ? `That raid was already logged as ${outcome === 'died' ? 'died' : 'got out'}${where ? `; added: ${where.trim()}` : ''}.` : `Put right: ${outcome === 'died' ? 'you died' : 'you got out'}${where} on that raid.`
  }

  /** Take back the raid logged for you: off the log, its haul back in hand, the timer and notes as they were. */
  undoAutoRaid(): string {
    const now = this.autoNow()
    this.autoRaid = null
    if (!now) return 'That raid can no longer be taken back here: remove it under Progress.'
    const { a, e } = now
    if (e.challenge?.done) this.setExpeditionChallenge(e.id, false)
    if (a.outcome === 'extracted') this.haulToStash(a.haul, -1)
    this.setStash(Object.entries(a.haul).reduce((b, [item, n]) => addToHaul(b, item, n), this.state.stash))
    this.questsSince = [...(e.quests ?? []), ...this.questsSince]
    this.removeExpedition(a.id)
    this.set({ ...a.before, askAbout: null, watch: { ...this.state.watch, auto: null, debrief: null } })
    return 'Taken back: that raid is not logged and your haul is as it was.'
  }

  /** Said over the raid's start or end, or to a notice: never when muted, in a tournament or in silent mode. */
  private watchSay(text: string, urgent: boolean): void {
    const st = this.settings
    if (!st || st.muted || st.tournament || st.mode === 'silent') return
    this.speech.enqueue({ id: uid('watch'), text, category: 'post_event', priority: urgent ? 'high' : 'normal', expiresAt: Date.now() + (urgent ? 6000 : 15_000) })
  }

  readonly watcher: HungerWatch = new HungerWatch({
    get: () => this.state.watch,
    set: (patch) => this.set({ watch: { ...this.state.watch, ...patch } }),
    setting: (key) => this.settings?.context.hunger?.[key],
    live: () => this.liveAllowed(),
    say: (text, urgent) => this.watchSay(text, urgent),
    clock: () => this.state.raidClock,
    book: () => this.state.stash,
    raids: () => this.state.expeditions,
    atlas: () => {
      const map = this.hungerMap()
      return isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null
    },
    me: () => {
      const map = this.hungerMap()
      const p = this.meAtlas(map)
      return p ? { x: p.x, y: p.y, at: this.posAt[map] ?? 0 } : null
    },
    balloons: () => this.state.raidMap.active[this.hungerMap()] ?? [],
    raidStarted: (at) => this.autoStart(at),
    raidEnded: (outcome) => this.autoEnd(outcome),
  })

  /** Hands-free raids on or off; how much is said out loud. Kept in Coach settings. */
  setHandsFree(on: boolean): void {
    this.setHungerSetting('handsFree', on ? 'On' : 'Off')
  }

  setWatchTalk(level: TalkLevel): void {
    this.setHungerSetting('watchTalk', level)
  }

  /** Live help during expeditions: your decision, or after each one. */
  setLiveHelp(live: boolean): void {
    this.setHungerSetting('livePosition', live ? 'Live (my decision)' : 'After the expedition')
  }

  private setHungerSetting(key: string, value: string): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), [key]: value } } })
  }

  private replaceExpedition(e: Expedition): void {
    if (!this.state.expeditions.some((x) => x.id === e.id)) return
    this.set({ expeditions: addExpedition(this.state.expeditions, e) })
    void this.saveExpeditions()
  }

  /** Saved with "Remember my games" on (the main process refuses otherwise); tried once more when settings were still being written. */
  private async saveExpeditions(retry = true): Promise<void> {
    const kept = !!this.settings?.saveTendencies
    if (this.state.expeditionsKept !== kept) this.set({ expeditionsKept: kept })
    if (!kept) return
    const ok = await this.bridge.saveDoc('expeditions', 'hunger', { version: 1, expeditions: this.state.expeditions, ...(Object.keys(this.state.keyLog.maps).length ? { keyLog: this.state.keyLog } : {}) }).catch(() => false)
    if (!ok && retry) setTimeout(() => void this.saveExpeditions(false), 800)
  }

  /** Where an expedition ended, clicked on a map or a level under it (null forgets where). The nearest named place goes with it. */
  setExpeditionSpot(id: string, mapOrLevel: string, p: { x: number; y: number } | null): void {
    const e = this.state.expeditions.find((x) => x.id === id)
    if (!e) return
    const { at: _a, place: _p, level: _l, ...rest } = e
    if (!p) return this.replaceExpedition(rest)
    const level = levelOf(mapOrLevel)
    const map = level ? level.parent : mapOrLevel
    if (!level && !isPictureMap(map)) return
    const kept = this.fromSurface(mapOrLevel, { x: Math.min(1, Math.max(0, p.x)), y: Math.min(1, Math.max(0, p.y)) })
    const atlas = !level && isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null
    const a = level ? null : this.toAtlas(map, kept)
    const place = a && atlas ? nearestLocation(atlas, a)?.n : undefined
    this.replaceExpedition({ ...rest, map, ...(level ? { level: level.id } : {}), at: kept, ...(place ? { place } : {}) })
  }

  /** Change an expedition: its result, map or note (an empty note removes it). */
  editExpedition(id: string, patch: { readonly outcome?: Outcome; readonly map?: string; readonly note?: string | null }): void {
    const e = this.state.expeditions.find((x) => x.id === id)
    if (!e) return
    const { note: _n, ...rest } = e
    const note = patch.note === undefined ? e.note : cleanNote(patch.note)
    const moved = patch.map && patch.map !== e.map && isAtlasMap(patch.map)
    const base = moved ? (({ at: _a, place: _p, level: _l, ...r }) => r)(rest) : rest
    this.replaceExpedition({ ...base, ...(patch.outcome ? { outcome: patch.outcome } : {}), ...(moved ? { map: patch.map as string } : {}), ...(note ? { note } : {}) })
  }

  /** What killed you, or the guns you took in, for one expedition (an empty value removes it). */
  setExpeditionDetails(id: string, patch: { readonly killedBy?: string | null; readonly kit?: readonly string[] }): void {
    const e = this.state.expeditions.find((x) => x.id === id)
    if (!e) return
    const { killedBy: _k, kit: _g, ...rest } = e
    const killedBy = patch.killedBy === undefined ? e.killedBy : patch.killedBy?.trim().slice(0, 60) || undefined
    const kit = patch.kit === undefined ? e.kit : [...new Set(patch.kit.map((g) => g.trim().slice(0, 60)).filter(Boolean))].slice(0, MAX_GUNS)
    this.replaceExpedition({ ...rest, ...(killedBy ? { killedBy } : {}), ...(kit?.length ? { kit } : {}) })
  }

  /** Your squadmates' names (kept between raids, in Coach settings), for kills after a raid. */
  squadNames(): string[] {
    const v = this.settings?.context.hunger?.squad
    return typeof v === 'string' && v ? v.split('|').filter(Boolean).slice(0, MAX_KILLERS - 1) : []
  }

  setSquadNames(names: readonly string[]): void {
    const kept: string[] = []
    for (const n of [...new Set(names.map((x) => x.replace(/[|<>]/g, ' ').trim().slice(0, 30)).filter((x) => x && x.toLowerCase() !== 'you'))]) {
      if ([...kept, n].join('|').length > 80 || kept.length >= MAX_KILLERS - 1) break
      kept.push(n)
    }
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), squad: kept.join('|') } } })
  }

  /** How many player kills one of you got in an expedition (null removes the count). */
  setExpeditionKills(id: string, who: string, n: number | null): void {
    const e = this.state.expeditions.find((x) => x.id === id)
    if (!e) return
    const { kills: _k, ...rest } = e
    const name = who.trim().slice(0, 30)
    if (!name) return
    const { [name]: _old, ...others } = e.kills ?? {}
    const kills = n === null ? others : { ...others, [name]: Math.max(0, Math.min(99, Math.round(n))) }
    if (Object.keys(kills).length > MAX_KILLERS) return
    this.replaceExpedition({ ...rest, ...(Object.keys(kills).length ? { kills } : {}) })
  }

  /** The quick questions pop-up is done with (answered, skipped or closed). */
  closeAsk(): void {
    if (this.state.askAbout) this.set({ askAbout: null })
  }

  /** Whether the quick questions pop up when a raid ends (on unless turned off). */
  askAfterOn(): boolean {
    return this.settings?.context.hunger?.askAfter !== 0
  }

  setAskAfter(on: boolean): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), askAfter: on ? 1 : 0 } } })
  }

  /** HUNGER: the briefing card for a map (bosses, where you die and get out most). */
  briefing(map: string = this.hungerMap()): MapBriefing {
    return mapBriefing(map, isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null, this.state.expeditions)
  }

  /** HUNGER: the quests you are on, split into raids by map. */
  questRaidPlan(): ReturnType<typeof questRaids> {
    const atlases = Object.values(this.state.atlases).filter((a): a is Atlas => !!a)
    const min = Number(this.settings?.context.hunger?.raidMinutes ?? 25)
    return questRaids(atlases, this.state.stash, Number.isFinite(min) && min > 0 ? min : 25)
  }

  /** HUNGER: where your latest deaths on a map bunch up, or null. */
  deathReviewFor(map: string = this.hungerMap()): DeathReview | null {
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : null
    if (!atlas) return null
    return deathReview(map, atlas, this.state.expeditions, (e, p) => this.toAtlas(e.map, p))
  }

  /** Draw a death review on the map: where your deaths bunch up, and a way round it to the place you get out most. */
  showDeathReview(map: string = this.hungerMap()): string {
    const r = this.deathReviewFor(map)
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : null
    if (!r || !atlas) return 'Not enough deaths with a place on this map to see a pattern yet.'
    // During an expedition, drawings are live help: only when it is your choice.
    if (this.state.raidClock && !this.liveAllowed()) return r.text
    const deaths = this.state.expeditions
      .filter((e) => e.map === map && e.outcome === 'died' && e.at && !e.level)
      .slice(-r.looked)
      .map((e) => this.toAtlas(map, e.at!))
      .filter((p): p is { x: number; y: number } => !!p)
    const spots: HSpot[] = deaths.map((p, i) => ({ label: i === deaths.length - 1 ? 'Your latest death' : 'You died here', x: p.x, y: p.y, cat: 'pin', note: 'death' }))
    spots.push({ label: `Deaths bunch up${r.place ? ` near ${r.place}` : ''}`, x: r.at.x, y: r.at.y, cat: 'trap' })
    // A way round: from where those raids came from (or the nearest spawn) to the balloon you use most, keeping well away.
    const avoid: Danger = { x: r.at.x, y: r.at.y, w: 8, rM: Math.max(120, r.within * 1.5), kind: 'hotspot', why: `where you keep dying${r.place ? ` near ${r.place}` : ''}` }
    const from = r.from ?? spawnPoints(atlas).map((b) => b.spot).sort((a, b) => Math.hypot(a.x - r.at.x, a.y - r.at.y) - Math.hypot(b.x - r.at.x, b.y - r.at.y))[0] ?? null
    const outPlace = mapBriefing(map, atlas, this.state.expeditions).outNear[0]?.place
    const all = balloons(atlas)
    const outSpot = outPlace ? locationNamed(atlas, outPlace) : null
    const far = [...all].sort((a, b) => Math.hypot(b.spot.x - r.at.x, b.spot.y - r.at.y) - Math.hypot(a.spot.x - r.at.x, a.spot.y - r.at.y))
    const to = outSpot ? ([...all].sort((a, b) => Math.hypot(a.spot.x - outSpot.x, a.spot.y - outSpot.y) - Math.hypot(b.spot.x - outSpot.x, b.spot.y - outSpot.y))[0] ?? far[0]) : far[0]
    const paths: HPath[] = []
    if (from && to) {
      const pts = gridPath(costGrid(atlas, [...dangersFrom(atlas, []), avoid], 'safest'), from, to.spot)
      if (pts.length >= 2) paths.push({ pts, label: `A way round to ${to.label}`, kind: 'extract' })
    }
    this.showOnMap({ map: map as AtlasMapId, title: 'Where you keep dying', caption: r.place ? `near ${r.place}` : undefined, spots, paths })
    return `${r.text}${paths.length ? ' A way round is drawn on the map.' : ''}`
  }

  /** HUNGER: the money side of your raids. */
  money(): Money {
    return moneyStats(this.state.expeditions)
  }

  /** HUNGER: the last 7 days against the 7 before. */
  week(now = Date.now()): WeekSummary {
    return weekSummary(this.state.expeditions, now)
  }

  /** "Keep my raid records on this PC": turns on Remember my games (the log is then saved at once). */
  keepRecords(): void {
    this.settingsPatcher?.({ saveTendencies: true })
  }

  /** Challenge mode (off unless turned on): a random kit and house rules for the next raid. */
  challengesOn(): boolean {
    return this.settings?.context.hunger?.challenges === 1
  }

  setChallengesOn(on: boolean): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), challenges: on ? 1 : 0 } } })
    if (!on && this.state.challenge) this.set({ challenge: null })
  }

  /** Roll a challenge from what you own (the stash and the guns you take in), for you and your squad. */
  rollChallenge(mode: ChallengeMode = 'any', seed = (Date.now() ^ Math.floor(Math.random() * 0x7fffffff)) >>> 0, pick?: string): Challenge {
    const map = this.hungerMap()
    const have = [...Object.entries(this.state.stash.stash).filter(([, n]) => n > 0).map(([k]) => k), ...this.raidKit()]
    const party = partyFrom(this.settings?.context.hunger?.party)
    const people = ['You', ...this.squadNames().slice(0, party - 1)]
    while (people.length < party) people.push(`Squadmate ${people.length}`)
    const c = rollChallenge({ have, people, map, ...(this.myName() ? { me: this.myName() } : {}), atlas: isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null, seed, mode, ...(pick ? { pick } : this.state.challenge ? { not: this.state.challenge.c.id } : {}) })
    this.set({ challenge: { c, taken: false, code: challengeCode(c, isAtlasMap(map) ? map : null) } })
    return c
  }

  /** A challenge code from a squadmate (or the week's): the same challenge or game mode, on its map. Null: not a code. */
  useChallengeCode(text: string, weekly = false): (Challenge & { readonly note: string }) | null {
    const code = readChallengeCode(text)
    if (!code) return null
    const r = this.codeRolled(code, weekly)
    return { ...r.c, note: r.note }
  }

  /** This week's challenge (the same for everyone this week). */
  weeklyChallenge(now = Date.now()): Challenge & { readonly note: string } {
    const r = this.codeRolled(weeklyChallenge(now), true)
    return { ...r.c, note: r.note }
  }

  /** What this week's challenge is, without rolling it. */
  weeklyTitle(now = Date.now()): string {
    const w = weeklyChallenge(now)
    return GAME_MODE_LIST.find((g) => g.id === w.id)?.title ?? 'Challenge'
  }

  /** A code rolled, and what to say about it: the challenge, the map it moved you to, and when it could not be the sender's. */
  codeRolled(code: ChallengeCode, weekly: boolean): { c: Challenge; said: string; note: string } {
    const before = this.hungerMap()
    const c = this.rollFromCode(code, weekly)
    const bits: string[] = []
    if (code.map && code.map !== before) bits.push(`The map is now ${this.hungerMapName(code.map)}: the code is for it.`)
    if (c.id !== code.id) {
      const meant = CHALLENGE_LIST.find((g) => g.id === code.id)?.title
      bits.push(`${meant ? `The code is for "${meant}"` : 'The code is for another challenge'}, which does not fit your party size here, so this is a different one. Set the party size to match your squad and enter the code again.`)
    }
    const note = bits.join(' ')
    return { c, said: [challengeText(c), note].filter(Boolean).join(' '), note }
  }

  private rollFromCode(code: ChallengeCode, weekly: boolean): Challenge {
    if (code.map && code.map !== this.hungerMap()) this.setHungerMap(code.map)
    const map = code.map ?? this.hungerMap()
    const party = partyFrom(this.settings?.context.hunger?.party)
    const people = ['You', ...this.squadNames().slice(0, party - 1)]
    while (people.length < party) people.push(`Squadmate ${people.length}`)
    const have = [...Object.entries(this.state.stash.stash).filter(([, n]) => n > 0).map(([k]) => k), ...this.raidKit()]
    const c = rollChallenge({ have, people, map, ...(this.myName() ? { me: this.myName() } : {}), atlas: isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null, seed: code.seed, mode: code.game ? 'game' : 'any', pick: code.id, quests: Math.max(2, this.state.stash.active.length) })
    this.set({ challenge: { c, taken: false, code: challengeCode(c, code.map), ...(weekly ? { weekly: true } : {}) } })
    return c
  }

  /** Your name on result lines (kept in Coach settings; empty: "Me"). */
  myName(): string {
    const v = this.settings?.context.hunger?.me
    return typeof v === 'string' && v.trim() ? v.trim().slice(0, 30) : ''
  }

  setMyName(name: string): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), me: name.replace(/[|<>·:]/g, ' ').trim().slice(0, 30) } } })
  }

  /** The line to paste to your squad for a raid played with a challenge code. Null without one. */
  resultFor(id: string): string | null {
    const e = this.state.expeditions.find((x) => x.id === id)
    if (!e?.challenge?.code) return null
    return resultLine(e.challenge.code, e.challenge.title, { ...(e.challenge.done === undefined ? {} : { done: e.challenge.done }), ...(e.challenge.score === undefined ? {} : { score: e.challenge.score }), out: e.outcome === 'extracted', kills: e.kills?.You ?? 0, worth: e.outcome === 'extracted' ? (e.worth ?? 0) : 0 }, this.myName() || 'Me')
  }

  /** Take the rolled challenge on: your kit becomes the guns you take in, and it is asked about when the raid ends. */
  takeChallenge(): void {
    const ch = this.state.challenge
    if (!ch) return
    const mine = ch.c.kit.find((k) => k.who === 'You')?.take ?? []
    if (mine.length) this.setRaidKit(mine)
    this.set({ challenge: { ...ch, taken: true }, modeCount: 0 })
  }

  /** A game mode by name ("play Shot chaser"), or at random. */
  playGameMode(id?: string, seed = (Date.now() ^ Math.floor(Math.random() * 0x7fffffff)) >>> 0): Challenge {
    const map = this.hungerMap()
    const party = partyFrom(this.settings?.context.hunger?.party)
    const people = ['You', ...this.squadNames().slice(0, party - 1)]
    while (people.length < party) people.push(`Squadmate ${people.length}`)
    const have = [...Object.entries(this.state.stash.stash).filter(([, n]) => n > 0).map(([k]) => k), ...this.raidKit()]
    const c = rollChallenge({ have, people, map, ...(this.myName() ? { me: this.myName() } : {}), atlas: isAtlasMap(map) ? (this.state.atlases[map] ?? null) : null, seed, mode: 'game', quests: this.state.stash.active.length, ...(id ? { pick: id } : this.state.challenge ? { not: this.state.challenge.c.id } : {}) })
    this.set({ challenge: { c, taken: false, code: challengeCode(c, isAtlasMap(map) ? map : null) } })
    return c
  }

  /** Party size (1 to 3), as set. */
  squadSize(): number {
    return partyFrom(this.settings?.context.hunger?.party)
  }

  /** One more (or one fewer) on the game mode's tally. */
  tallyMode(d: number): void {
    this.set({ modeCount: Math.max(0, Math.min(999, this.state.modeCount + d)) })
  }

  /** How the game mode taken on stands now ("Shots chased: 2 of 3."), or null. */
  goalNow(now = Date.now()): { done: boolean | null; line: string } | null {
    const g = this.state.challenge?.taken ? this.state.challenge.c.goal : null
    if (!g) return null
    const clock = this.state.raidClock
    const haul = this.state.stash.haul
    return goalCheck(g, {
      count: this.state.modeCount,
      kills: Object.values(this.state.raidKills).reduce((a, b) => a + b, 0),
      haul,
      worth: worthOf(haul).copper,
      quests: this.questsSince.length,
      minIn: clock ? (now - clock.setAt) / 60_000 : null,
      minLeft: clock ? (clock.endsAt - now) / 60_000 : null,
      out: null,
    })
  }

  /** The challenge on the raid's record: a game mode is scored from what you counted and said, where it can be. */
  private challengeResult(outcome: Outcome, haul: Readonly<Record<string, number>>, worth: number, kills: Readonly<Record<string, number>>, startedAt: number | undefined, now: number): NonNullable<Expedition['challenge']> {
    const c = this.state.challenge!.c
    const base = { title: c.title.slice(0, 60), ...(c.game ? { game: true as const } : {}), code: this.state.challenge!.code }
    if (!c.goal) return base
    const clock = this.state.raidClock
    const r = goalCheck(c.goal, {
      count: this.state.modeCount,
      kills: Object.values(kills).reduce((a, b) => a + b, 0),
      haul,
      worth,
      quests: this.questsSince.length,
      minIn: clock ? (now - clock.setAt) / 60_000 : startedAt ? (now - startedAt) / 60_000 : null,
      minLeft: clock ? (clock.endsAt - now) / 60_000 : null,
      out: outcome === 'extracted',
    })
    return { ...base, ...(r.done === null ? {} : { done: r.done }), ...(c.goal.kind === 'count' ? { score: Math.min(999, this.state.modeCount) } : {}) }
  }

  dropChallenge(): void {
    if (this.state.challenge) this.set({ challenge: null })
  }

  /** The challenge's stops and balloon on the map (between raids, or live when it is your choice). */
  showChallenge(): string {
    const ch = this.state.challenge?.c
    const map = this.hungerMap()
    if (!ch || (!ch.stops.length && !ch.out)) return 'Nothing to draw for this challenge.'
    if (this.state.raidClock && !this.liveAllowed()) return 'Not drawn: live help is off during expeditions (Coach settings). It is drawn between raids.'
    if (!isAtlasMap(map)) return 'Pick a map first.'
    const spots: HSpot[] = ch.stops.map((p, i) => ({ label: `${i + 1}. ${p.label}`, x: p.x, y: p.y, cat: 'pin', note: 'challenge' }))
    if (ch.out) spots.push({ label: `Out: ${ch.out.label}`, x: ch.out.x, y: ch.out.y, cat: 'extract' })
    const pts = [...ch.stops, ...(ch.out ? [ch.out] : [])].map((p) => ({ x: p.x, y: p.y }))
    const paths: HPath[] = pts.length >= 2 ? [{ pts, label: ch.title, kind: 'run' }] : []
    this.showOnMap({ map: map as AtlasMapId, title: `Challenge: ${ch.title}`, caption: ch.blurb, spots, paths })
    return `${ch.title} is drawn on the map.`
  }

  /** Whether you beat the challenge in an expedition (null: not said). */
  setExpeditionChallenge(id: string, done: boolean | null): void {
    const e = this.state.expeditions.find((x) => x.id === id)
    if (!e?.challenge) return
    const { done: _was, ...rest } = e.challenge
    // The mode, its score and its code stay with the raid; only "beaten" changes.
    this.replaceExpedition({ ...e, challenge: { ...rest, ...(done === null ? {} : { done }) } })
    if (done) this.boardBeaten(e.challenge.code, e.id)
    // "No" on the raid that ticked the square (a mis-click put right) takes the tick back; an older win stays.
    else if (this.boardTick?.raid === e.id) (this.setBoardSquare(this.boardTick.n, false), (this.boardTick = null))
  }

  // --- The challenge board: the same squares for everyone, a map at a time --------------------------

  private boardTick: { n: number; raid: string } | null = null

  /** Which board squares are beaten (kept in Coach settings as one number, so it needs no raid log). */
  boardMask(): number {
    return readBoard(this.settings?.context.hunger?.board)
  }

  setBoardSquare(n: number, beaten: boolean): void {
    const next = setBeaten(this.boardMask(), n, beaten)
    if (next === this.boardMask()) return
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), board: next } } })
  }

  resetBoard(): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), board: 0 } } })
    this.boardTick = null
  }

  /** A raid beat a challenge: when it is a board square, the square is ticked. */
  private boardBeaten(code: string | undefined, raid: string): void {
    const sq = code ? boardSquare(code) : null
    if (!sq || isBeaten(this.boardMask(), sq.n)) return
    this.setBoardSquare(sq.n, true)
    this.boardTick = { n: sq.n, raid }
    const p = boardProgress(setBeaten(this.boardMask(), sq.n, true))
    const map = p.maps.find((m) => m.map === sq.map)
    this.flash(`Board: "${sq.title}" beaten. ${p.done} of ${p.total}${map?.cleared ? `, and ${this.hungerMapName(sq.map)} is cleared` : ''}.`)
  }

  /** Load a board square: its challenge, on its map, ready to take on. */
  playBoard(n: number): { c: Challenge; note: string } | null {
    const sq = BOARD[n]
    const code = sq ? readChallengeCode(sq.code) : null
    if (!sq || !code) return null
    if (!this.challengesOn()) this.setChallengesOn(true)
    const r = this.codeRolled(code, false)
    return { c: r.c, note: r.note }
  }

  /** The square the challenge now loaded belongs to, or null. */
  boardNow(): BoardSquare | null {
    return this.state.challenge ? boardSquare(this.state.challenge.code) : null
  }

  hungerMapName(map: string): string {
    return this.profile?.knowledge.maps?.find((m) => m.id === map)?.name ?? map.replace(/-/g, ' ')
  }

  boardLine(): string {
    return boardLine(this.boardMask(), (m) => this.hungerMapName(m), this.myName())
  }

  /** The guns you take in (kept between raids, in Coach settings). */
  raidKit(): string[] {
    const v = this.settings?.context.hunger?.kit
    return typeof v === 'string' && v ? v.split('|').filter(Boolean) : []
  }

  /** Set the guns you take in: as many as fit in a setting (80 characters). */
  setRaidKit(guns: readonly string[]): void {
    const kept: string[] = []
    for (const g of [...new Set(guns.map((x) => x.replace(/\|/g, ' ').trim()).filter(Boolean))]) {
      if ([...kept, g].join('|').length > 80 || kept.length >= MAX_GUNS) break
      kept.push(g)
    }
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), kit: kept.join('|') } } })
  }

  /** A place you were in this raid (each time you are put on the map): at most one every 20 s, the last MAX_PATH kept. */
  private notePath(map: string, p: { x: number; y: number; space?: 'atlas' }): void {
    if (!this.state.raidClock) return
    const now = Date.now()
    const last = this.raidPath.at(-1)
    const spot: ExpeditionSpot = { x: Math.min(1, Math.max(0, p.x)), y: Math.min(1, Math.max(0, p.y)), ...(p.space === 'atlas' ? { space: 'atlas' as const } : {}) }
    if (last && last.map === map && Math.hypot(last.p.x - spot.x, last.p.y - spot.y) < 0.004) return
    if (last && last.map === map && now - last.at < 20_000) this.raidPath[this.raidPath.length - 1] = { map, p: spot, at: now }
    else this.raidPath.push({ map, p: spot, at: now })
    if (this.raidPath.length > MAX_PATH * 2) this.raidPath = this.raidPath.slice(-MAX_PATH)
  }

  /** A gun seen in your hands, matched to a known name (kept with the raid it was seen in). */
  private noteGun(read: string): void {
    const w = read.trim().toLowerCase()
    if (w.length < 3 || this.gunsSeen.size >= MAX_GUNS) return
    const known = gunNames()
    const hit = known.find((g) => g.toLowerCase() === w) ?? known.find((g) => w.includes(g.toLowerCase()) || g.toLowerCase().includes(w))
    if (hit && !this.gunsSeen.has(hit)) (this.gunsSeen.add(hit), this.watcher.mark('gun', hit))
  }

  removeExpedition(id: string): void {
    if (!this.state.expeditions.some((x) => x.id === id)) return
    this.set({ expeditions: this.state.expeditions.filter((x) => x.id !== id), ...(this.state.lastExpedition?.id === id ? { lastExpedition: null } : {}) })
    void this.saveExpeditions()
  }

  clearExpeditions(): void {
    this.set({ expeditions: [], lastExpedition: null })
    void this.saveExpeditions()
  }

  // --- HUNGER: the map quiz ---------------------------------------------------------------------

  private quizSaving = false
  private quizDirty = false

  /** One quiz answer, remembered for the map (saved at once). */
  recordQuiz(map: string, key: string, ok: boolean): void {
    this.set({ quiz: recordAnswer(this.state.quiz, map, key, ok, Date.now()) })
    void this.saveQuiz()
  }

  /** Forget what the quiz remembers for a map. */
  resetQuiz(map: string): void {
    const { [map]: _gone, ...rest } = this.state.quiz.maps
    this.set({ quiz: { version: 1, maps: rest } })
    void this.saveQuiz()
  }

  /** One write at a time (they share a file); answers given while one is under way go in the next. */
  private async saveQuiz(): Promise<void> {
    this.quizDirty = true
    if (this.quizSaving) return
    this.quizSaving = true
    while (this.quizDirty) {
      this.quizDirty = false
      await this.bridge.saveDoc('quiz', 'hunger', this.state.quiz).catch(() => false)
    }
    this.quizSaving = false
  }

  /** The window is closing or reloading: write what is still waiting on its moment's pause. */
  flushSaves(): void {
    if (!this.stashTimer) return
    clearTimeout(this.stashTimer)
    this.stashTimer = null
    void this.bridge.saveDoc('stash', 'hunger', this.state.stash).catch(() => false)
  }

  /** HUNGER: something the player told the coach, applied at once (their own records). Advice in the reply waits like any answer. */
  /** Kills said: during a raid they add up for it; after one they set the count on the raid just logged. */
  /** One more (or one fewer) player kill this raid, for you or a squadmate (the +1 in Next up). */
  addRaidKill(who: string, d: 1 | -1): void {
    if (!this.state.raidClock) return
    const n = Math.max(0, Math.min(99, (this.state.raidKills[who] ?? 0) + d))
    const { [who]: _old, ...rest } = this.state.raidKills
    const next = n ? { ...rest, [who]: n } : rest
    if (Object.keys(next).length <= MAX_KILLERS) this.set({ raidKills: next })
    if (d === 1) this.watcher.mark('kill', who === 'You' ? undefined : `by ${who}`)
  }

  /** A game mode's tally said in the raid ("chased", "parried"). */
  private tallyTold(q: string): string | null {
    const ch = this.state.challenge
    if (!ch?.taken || !this.state.raidClock) return null
    const n = tallySaid(q, ch.c.goal)
    if (!n) return null
    this.tallyMode(n)
    return this.goalNow()?.line ?? null
  }

  private killsTold(q: string): string | null {
    const said = killsSaid(q, this.squadNames())
    if (said && this.state.raidClock) {
      const n = (this.state.raidKills[said.who] ?? 0) + Math.max(1, said.n)
      if (Object.keys({ ...this.state.raidKills, [said.who]: n }).length <= MAX_KILLERS) this.set({ raidKills: { ...this.state.raidKills, [said.who]: Math.min(99, n) } })
      this.watcher.mark('kill', said.who === 'You' ? undefined : `by ${said.who}`)
      const total = this.state.raidKills[said.who] ?? n
      return `${said.who === 'You' ? 'Kill' : `${said.who}: kill`} noted (${total} this raid).`
    }
    const lastE = this.state.expeditions.find((x) => x.id === this.state.lastExpedition?.id)
    if (said && lastE && Date.now() - lastE.endedAt < 6 * 3600_000) {
      this.setExpeditionKills(lastE.id, said.who, said.n)
      return `Noted: ${said.who === 'You' ? 'you' : said.who} ${said.n} ${said.n === 1 ? 'kill' : 'kills'} on that raid.`
    }
    return null
  }

  private hungerTold(q: string): { text: string; card: Card | null } | null {
    const tally = this.tallyTold(q)
    if (tally) return { text: tally, card: null }
    const kills = this.killsTold(q)
    if (kills) return { text: kills, card: null }
    // "Found a gold key": logged against the key spot it came from (your key log), and counted in the haul as before.
    const kf = keyFoundSaid(q)
    const kfMap = this.hungerMap()
    const from = kf && isAtlasMap(kfMap) && this.state.atlases[kfMap] ? mapSaid(q, this.mapCtx()) : null
    if (kf && from) {
      this.applyMapAnswer({ ...from, show: null })
      const haul = stashSaid(kf.key ? `found a ${kf.key}` : 'found a key', this.state.stash)
      if (haul && !haul.ended) this.setStash(haul.book)
      return { text: haul && !haul.ended ? `${from.text} ${haul.text}` : from.text, card: null }
    }
    const stash = stashSaid(q, this.state.stash)
    if (stash) {
      if (stash.ended) {
        const again = this.amendAuto(stash.ended, stash.said)
        if (again) return { text: again, card: null }
        const e = this.recordExpedition(stash.ended, this.state.stash.haul, stash.said)
        this.setStash(stash.book)
        this.resetRaidMap()
        return { text: `${stash.text} ${e.place ? `Logged: ${e.outcome === 'died' ? 'died' : 'out'} near ${e.place}.` : 'Logged in your expeditions.'}`, card: null }
      }
      // "Not done X": as it was before, on it again if you were (what ticking it took comes back in setStash).
      const left = new Set(stash.book.done)
      const reopened = this.state.stash.done.filter((id) => !left.has(id) && this.took.get(id)?.active)
      const back = this.setStash(reopened.reduce((b, id) => markActive(b, id), stash.book))
      return { text: back ? `${stash.text} Its items are back.` : stash.text, card: null }
    }
    const m = mapSaid(q, this.mapCtx())
    if (m) {
      // Recorded either way; the drawing and any "next stop" only when live help is allowed now.
      const live = this.liveAllowed()
      this.applyMapAnswer(live ? m : { ...m, show: null })
      return { text: live ? m.text : firstSentence(m.text), card: live && m.show ? hmapCard(m.show) : null }
    }
    const spawned = this.spawnSaid(q)
    if (spawned) return { text: spawned, card: null }
    // "Mark a trap here" is a squad note (Train it); other "mark ... here" lines are pins.
    const noted = this.noteSaid(q)
    if (noted) return { text: noted, card: null }
    const told = hungerSaid(q, this.hungerContext())
    if (told) {
      this.applyHungerSaid(told)
      return { text: told.text, card: null }
    }
    return null
  }

  /** HUNGER questions answered on this computer: the stash and quests, the map, damage and health, items, the reference. */
  private hungerLocal(q: string): { text: string; card: Card | null; lookup: LookupKind | null; map: MapAnswer | null } | null {
    if (/\b(what|anything)\b.*\b(can i|could i|to)\b.*\b(craft|make|cook|brew)\b|\bcraft(ing)? (plan|list)\b/i.test(q)) return { text: craftAnswer(this.state.stash), card: null, lookup: 'items', map: null }
    if (/\b(brief(ing)?|brief me|what('s| is) on (this|the) map|map card)\b/i.test(q)) return { text: [briefingText(this.briefing()), this.notesLine()].filter(Boolean).join(' '), card: null, lookup: null, map: null }
    if (/\b(plan (my|the) quests|quests? (over|across|in) (several|more|multiple) raids|which raids?|split (my )?quests)\b/i.test(q)) return { text: questRaidsLine(this.questRaidPlan()), card: null, lookup: null, map: null }
    if (/\b(challenge mode|challenges)\b/i.test(q) && /\b(turn|switch|put)\b.*\b(on|off)\b|\b(on|off)\b.*\b(challenge mode|challenges)\b/i.test(q)) {
      const on = !/\boff\b/i.test(q)
      this.setChallengesOn(on)
      return { text: on ? 'Challenge mode is on. Say "roll a challenge", or press Roll in Next up.' : 'Challenge mode is off.', card: null, lookup: null, map: null }
    }
    const trained = this.trainSaid(q)
    if (trained) return { text: trained, card: null, lookup: null, map: null }
    // A question about the game ("should I try the last balloon", "can I kill all the infected with a knife") is not
    // a request to start a challenge; and one taken on for the raid being played is not swapped by a passing remark.
    const asksAbout = /^\s*(how|what|where|who|when|why|which|should|is|are|do|does|did|will|would|has|have|can i|could i)\b/i.test(q)
    const plain = (text: string) => ({ text, card: null, lookup: null, map: null })
    const onOne = () => (this.state.challenge?.taken && this.state.raidClock ? `You are on "${this.state.challenge.c.title}" this raid. Roll another when the raid ends, or from Next up.` : null)
    if (/\b(challenge )?board\b/i.test(q) && /\b(challenge|next|how|where|my|our|the) .{0,20}\bboard\b|\bboard (challenge|square|progress)\b/i.test(q) && !/\b(skate|floor|key|black|white|notice|on board|board up|boarded)\b/i.test(q)) {
      const p = boardProgress(this.boardMask(), this.hungerMap())
      if (/\b(next|play|start|give me|load)\b/i.test(q) && !asksAbout) {
        const busy = onOne()
        if (busy) return plain(busy)
        if (!p.next) return plain('The board is done: all 24 beaten.')
        const r = this.playBoard(p.next.n)
        return plain(r ? `Board square ${p.next.n + 1}, on ${this.hungerMapName(p.next.map)}. ${challengeText(r.c)}` : 'That square could not be loaded.')
      }
      return plain(`${this.boardLine()}${p.next ? ` Next: "${p.next.title}" on ${this.hungerMapName(p.next.map)}. Say "next board challenge" to load it.` : ' All beaten.'}`)
    }
    if (/\bchallenge code\b|\bcode (for|of) (this|the|my|our) (challenge|game mode)\b/i.test(q) && !readChallengeCode(q)) {
      const ch = this.state.challenge
      return plain(ch ? `The code for "${ch.c.title}" is ${ch.code}. It is on the challenge card, with a button to copy it.` : 'No challenge is rolled yet. Roll one, and its code is on the card.')
    }
    const coded = readChallengeCode(q)
    if (coded) {
      const busy = onOne()
      if (busy) return plain(busy)
      if (!this.challengesOn()) this.setChallengesOn(true)
      return plain(this.codeRolled(coded, false).said)
    }
    if (/\b(weekly challenge|this week'?s challenge|challenge of the week)\b/i.test(q)) {
      const busy = onOne()
      if (busy) return plain(busy)
      if (!this.challengesOn()) this.setChallengesOn(true)
      return plain(`This week's: ${this.codeRolled(weeklyChallenge(Date.now()), true).said}`)
    }
    if (!asksAbout && /\b(game modes?|play (a |me a )?(game mode|mode)|(play|start|try) [a-z' ]{3,20})\b/i.test(q)) {
      const named = GAME_MODE_LIST.find((g) => new RegExp(`\\b${g.title.toLowerCase().replace(/[^a-z ]/g, '')}\\b`).test(q.toLowerCase().replace(/[^a-z ]/g, '')))
      if (named || /\bgame modes?\b|\bplay (a |me a )?(game mode|mode)\b/i.test(q)) {
        if (!this.challengesOn()) return { text: 'Challenge mode is off. Say "turn on challenge mode", or press Challenge mode in Next up.', card: null, lookup: null, map: null }
        const busy = onOne()
        if (busy) return plain(busy)
        return { text: challengeText(this.playGameMode(named?.id)), card: null, lookup: null, map: null }
      }
    }
    if (/\b(zombies?|infected)\b.{0,12}\b(challenge|mode|hunt)\b|\b(kill|clear) (every|all the|as many) (zombies?|infected)\b/i.test(q) && !asksAbout) {
      if (!this.challengesOn()) return { text: 'Challenge mode is off. Say "turn on challenge mode", or press Challenge mode in Next up.', card: null, lookup: null, map: null }
      const busy = onOne()
      if (busy) return plain(busy)
      return { text: challengeText(this.playGameMode(/\b(every|all|in sight|clear)\b/i.test(q) ? 'no-survivors' : 'exterminator')), card: null, lookup: null, map: null }
    }
    if (/\b((roll|give me|gimme|new|another)\b.{0,30}\bchallenge|(guns?|pistols?|rifles?|long guns?)[ -]only (challenge|run|raid)|(budget|cheapest) gun (challenge|run|raid)|challenge me|random kit|kit randomi[sz]er|randomi[sz]e (my )?kit|re-?roll)\b/i.test(q) && !asksAbout) {
      if (!this.challengesOn()) return { text: 'Challenge mode is off. Say "turn on challenge mode", or press Challenge mode in Next up.', card: null, lookup: null, map: null }
      const busy = onOne()
      if (busy) return plain(busy)
      const mode: ChallengeMode = /\b(guns?|pistols?|rifles?|long guns?)[ -]only\b|\b(budget|cheapest) gun\b/i.test(q) ? 'guns' : /\b(hard|tough|difficult)\b/i.test(q) ? 'hard' : /\b(fun|easy)\b/i.test(q) ? 'fun' : 'any'
      // "Pistol only", "rifle only", "budget gun": that one by name.
      const gun = mode !== 'guns' ? undefined : /\bpistols?[ -]only\b/i.test(q) ? 'pistols-only' : /\b(rifles?|long guns?)[ -]only\b/i.test(q) ? 'long-guns' : /\b(budget|cheapest) gun\b/i.test(q) ? 'budget-gun' : undefined
      return { text: challengeText(this.rollChallenge(mode, undefined, gun)), card: null, lookup: null, map: null }
    }
    if (/\b(death review|where do i keep dying|why do i keep dying|review my deaths)\b/i.test(q)) return { text: this.showDeathReview(), card: null, lookup: null, map: null }
    if (/\b(money|copper|silver|gold|earn(ed|ing)?|profit|per hour)\b/i.test(q) && /\b(how much|my|per hour|made|tracker|best)\b/i.test(q) && !/\bworth\b.*\b(item|this)\b/i.test(q)) return { text: moneyLine(this.money()), card: null, lookup: null, map: null }
    if (/\b(share card|session (card|summary)|how was (tonight|the session|my session)|tonight'?s session)\b/i.test(q)) {
      const c = sessionCard(this.state.expeditions, Date.now())
      return { text: c ? `${sessionCardText(c, this.myName())} The picture is under Progress: Share card.` : 'No raids logged in the last day, so there is no session to share yet.', card: null, lookup: null, map: null }
    }
    if (/\b(my week|this week|weekly|week summary|how was (my|the) week)\b/i.test(q)) return { text: this.week().text, card: null, lookup: null, map: null }
    const rec = recordsReply(q, this.state.expeditions)
    if (rec) return { text: rec, card: null, lookup: null, map: null }
    const stash = stashReply(q, this.state.stash)
    if (stash) return { text: stash.text, card: stash.rows ? { type: 'list', title: stash.title ?? 'Your stash', rows: stash.rows } : null, lookup: 'items', map: null }
    const log = expeditionReply(q, this.state.expeditions, (m) => (isAtlasMap(m) ? (this.state.atlases[m] ?? null) : null), Date.now(), this.hungerMap())
    if (log) return { text: log.text, card: null, lookup: null, map: null }
    const m = mapAsk(q, this.mapCtx())
    if (m) return { text: m.text, card: m.show ? hmapCard(m.show) : null, lookup: 'places', map: m }
    const any = askAnything(q, this.heldWeapon())
    if (any) return { text: any.text, card: any.card, lookup: /\b(damage|shots?|kill|hits?|range)\b/i.test(q) ? 'guns' : /\b(health|hp)\b/i.test(q) ? 'survival' : 'items', map: null }
    const ref = hungerReply(q, this.hungerContext())
    return ref ? { ...ref, map: null } : null
  }

  // HUNGER answers held while capturing: their cards and map drawings, shown when the answer is released.
  private readonly heldHunger = new Map<string, { card: Card | null; map: MapAnswer | null }>()

  private releaseHeldHunger(): void {
    for (const [id, h] of this.heldHunger) {
      const e = this.state.conversation.find((x) => x.id === id)
      if (!e || e.status === 'not-delivered' || e.status === 'error') this.heldHunger.delete(id)
      else if (e.status === 'answered') {
        this.heldHunger.delete(id)
        if (h.card) this.patchQa(id, { card: h.card })
        if (h.map) this.applyMapAnswer(h.map)
      }
    }
  }

  // What the screen showed last (the quest tracker, an item being picked up), so each change is handled once.
  private lastObjective: string | null = null
  private lastPickup: { item: string; at: number } | null = null
  private lastPickupSaid = 0

  /** Live help only: a new objective in your quest tracker shows its quest on the map; a pick-up says if you need it. */
  private watchHungerScreen(context: Readonly<Record<string, string | number>>): void {
    const obj = typeof context.questObjective === 'string' ? context.questObjective.trim() : ''
    const raw = typeof context.pickupItem === 'string' ? context.pickupItem.trim() : ''
    // An item grid open (the stash, the backpack, a trader), and items going into your bag.
    const view = context.inventoryView
    const grid = [context.inventoryItems, context.inventoryItems2].filter((x): x is string => typeof x === 'string' && !!x.trim()).join('; ')
    if ((view === 'stash' || view === 'backpack' || view === 'trader') && grid) this.readItems(view, grid)
    if (typeof context.pickedUp === 'string' && context.pickedUp.trim()) this.pickedUpSeen(context.pickedUp)
    if (this.heldPickups.length && this.liveAllowed()) this.flushPickups()
    if (!obj && !raw) return
    if (!this.liveAllowed()) return
    if (obj && obj !== this.lastObjective) {
      this.lastObjective = obj
      const a = objectiveAnswer(obj, this.mapCtx())
      if (a?.show) this.set({ mapShow: { ...a.show, caption: `From your quest tracker: "${obj}"`, at: Date.now() } })
    }
    const item = raw ? itemNamed(raw) : null
    if (!item) return
    const now = Date.now()
    if (this.lastPickup && this.lastPickup.item === item && now - this.lastPickup.at < 120_000) return
    this.lastPickup = { item, at: now }
    const text = pickupAdvice(item, this.state.stash)
    this.set({ pickupNote: { item, text, at: now } })
    const s = this.settings
    // Said out loud at most every 20 seconds, and never when muted, in a tournament or in silent mode.
    if (s && !s.muted && !s.tournament && s.mode !== 'silent' && now - this.lastPickupSaid > 20_000) {
      this.lastPickupSaid = now
      this.speech.enqueue({ id: uid('pickup'), text, category: 'post_event', priority: 'normal', expiresAt: now + 15_000 })
    }
  }

  // HUNGER: item grids and picked-up notices read off the screen.
  private lastGrid: { text: string; at: number } | null = null
  private lastPicked: { text: string; at: number } | null = null
  private lastItemsSaid = 0
  // Picked up while live help waits (an expedition, held): added to the haul once it may show, or when the raid ends.
  private heldPickups: SeenItem[] = []

  /**
   * An item grid on screen. The Chateau stash (out of an expedition) sets the count of each item seen (items on
   * another page are left as they were); any grid gets what to do with its items: need next, save, don't need.
   * During an expedition this is live help, so it waits unless live help is allowed.
   */
  private readItems(view: 'stash' | 'backpack' | 'trader', text: string): void {
    const now = Date.now()
    // The stash was just read slot by slot on this PC: that is the better reading.
    if (view === 'stash' && now - this.stashEyeAt < 120_000) return
    if (this.lastGrid && this.lastGrid.text === text && now - this.lastGrid.at < 60_000) return
    this.lastGrid = { text, at: now }
    const { items, unknown } = parseItemList(text)
    if (!items.length) return
    if (view === 'stash' && !this.expedition.on) this.setStash(stashFromSeen(this.state.stash, items))
    if (!this.liveAllowed()) return
    this.showItems(view, items, unknown)
  }

  /** What to do with the items on screen: on the Main screen, and said at most once a minute. */
  private showItems(view: 'stash' | 'backpack' | 'trader', items: readonly SeenItem[], unknown: readonly string[], slots?: { filled: number; unsure: number }): void {
    const now = Date.now()
    const book = this.state.stash
    // A backpack or trader grid: judged as if those items were yours, on top of the stash.
    const judged = view === 'stash' ? book : items.reduce((b, s) => ({ ...b, stash: { ...b.stash, [s.item]: Math.max(b.stash[s.item] ?? 0, s.count) } }), book)
    const line = verdictLine(judged, items.map((s) => s.item))
    this.set({ itemsRead: { view, items, unknown, line, at: now, ...(slots ? { slots } : {}) } })
    const s = this.settings
    if (s && !s.muted && !s.tournament && s.mode !== 'silent' && now - this.lastItemsSaid > 60_000) {
      this.lastItemsSaid = now
      const v = verdicts(judged).filter((x) => items.some((i) => i.item === x.item))
      const n = (k: string) => v.filter((x) => x.verdict === k).length
      const spare = v.filter((x) => x.spare > 0).length
      const said = `${view === 'stash' ? 'Your stash' : view === 'backpack' ? 'Your bag' : 'These'}: ${n('next')} needed next, ${n('save')} to save, ${spare} you don't need.`
      this.speech.enqueue({ id: uid('items'), text: said, category: 'post_event', priority: 'normal', expiresAt: now + 20_000 })
    }
  }

  // The stash read on this PC (src/core/hunger/stashEye.ts): on between expeditions, once there are item pictures.
  private stashEyeAt = -Infinity
  private stashEyeN = 0
  private stashEyeOn = false
  private stashEyePrints = -1

  private syncStashEye(barShowing: boolean): void {
    const pics = itemPictures.get()
    const on = this.sourceKind === 'screen' && pics.status === 'ready' && !this.expedition.on && !this.state.raidClock && !barShowing
    if (on && this.stashEyePrints !== pics.version) {
      const worker = this.worker
      this.stashEyePrints = pics.version
      void printsFor(pics.version).then((prints) => {
        if (this.worker === worker && worker) this.post({ type: 'stash-eye', on: this.stashEyeOn, prints })
      })
    }
    if (on === this.stashEyeOn) return
    this.stashEyeOn = on
    this.post({ type: 'stash-eye', on, prints: null })
  }

  /** The open stash as read on this PC: the counts it is sure of go into your stash, and what to do with them shows. */
  private stashSeen(seen: StashSeen | null): void {
    if (!seen || seen.n === this.stashEyeN) return
    this.stashEyeN = seen.n
    if (this.expedition.on || this.state.raidClock) return
    const items = takeFrom(seen, this.state.stash.stash)
    const have = this.state.stash.stash
    if (items.some((i) => (have[i.item] ?? 0) !== i.count)) this.setStash(stashFromSeen(this.state.stash, items))
    this.stashEyeAt = Date.now()
    // The stash is only in the Chateau, so seeing it open says you are out of an expedition.
    if (!seen.items.length || !this.liveAllowed('menu')) return
    this.showItems('stash', seen.items, [], { filled: seen.filled, unsure: seen.unsure })
    this.watcher.counted()
  }

  /** "Picked up" on screen during a raid: into this raid's haul (now when live help is allowed, else when it may show). */
  private pickedUpSeen(text: string): void {
    const now = Date.now()
    if (this.lastPicked && this.lastPicked.text === text && now - this.lastPicked.at < 15_000) return
    this.lastPicked = { text, at: now }
    if (!this.expedition.on && !this.state.raidClock) return
    const got = parseItemList(text).items[0]
    if (!got) return
    this.watcher.mark('item', got.count > 1 ? `${got.count} ${got.item}` : got.item)
    if (!this.liveAllowed()) {
      this.heldPickups.push(got)
      return
    }
    this.setStash(addToHaul(this.state.stash, got.item, got.count))
    this.watcher.gained()
  }

  private flushPickups(): void {
    const held = this.heldPickups
    this.heldPickups = []
    if (held.length) this.setStash(held.reduce((b, s) => addToHaul(b, s.item, s.count), this.state.stash))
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

  // HUNGER: whether an expedition is on, from the phases read off the screen. The map and the inventory read as
  // menus, so they do not end one; the death or extraction screen does (or a long spell in the menus).
  private expedition = { on: false, lastPlayAt: 0 }

  private trackExpedition(phase: GamePhase | undefined, mapOpen: unknown, now: number): void {
    if (phase === 'round' || phase === 'combat') this.expedition = { on: true, lastPlayAt: now }
    else if (phase === 'match_end') this.expedition = { on: false, lastPlayAt: this.expedition.lastPlayAt }
    else if (phase === 'menu' && mapOpen !== 'open' && this.expedition.on && now - this.expedition.lastPlayAt > 180_000 && !this.raidRunning(now)) this.expedition = { ...this.expedition, on: false }
  }

  private raidRunning(now: number): boolean {
    const c = this.state.raidClock
    return !!c && now < c.endsAt
  }

  /**
   * HUNGER live help (your position from the map screen, map and route answers, the quest in your tracker, pick-ups).
   * Always when not capturing. While capturing: when you chose live in Coach settings (your decision), or when the
   * screen plainly shows you are out of an expedition. Unknown means it waits (fails closed).
   */
  liveAllowed(phase: GamePhase | undefined = this.state.status?.visible.phase, mapOpen: unknown = this.state.report?.context.mapOpen): boolean {
    if (this.settings?.context.hunger?.livePosition === 'Live (my decision)') return true
    if (!this.worker || !this.source) return true
    if (this.expedition.on || this.raidRunning(Date.now()) || mapOpen === 'open') return false
    return phase === 'menu' || phase === 'match_end' || phase === 'round_end'
  }

  /**
   * Whether what comes from the game itself (the view, its sound) waits for the end of the expedition. With the
   * screen not captured there is no phase to read, so the raid clock is what says you are in one.
   */
  gameHeld(): boolean {
    if (this.liveChosen()) return false
    return !!this.state.raidClock || this.expedition.on || !this.liveAllowed()
  }

  /** Whether live help is on by your choice (Coach settings). */
  liveChosen(): boolean {
    return this.settings?.context.hunger?.livePosition === 'Live (my decision)'
  }

  // --- Train it: places learnt from the view, squad notes, game sound ---------------------------------

  readonly train: TrainHub = new TrainHub({
    get: () => this.state,
    set: (patch) => this.set(patch),
    loadDoc: (kind) => this.bridge.loadDoc(kind, 'hunger'),
    saveDoc: (kind, doc) => this.bridge.saveDoc(kind, 'hunger', doc),
    ctx: (key) => this.settings?.context.hunger?.[key],
    setCtx: (key, value) => {
      const ctx = this.settings?.context ?? {}
      this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), [key]: value } } })
    },
    map: () => this.hungerMap(),
    space: (map) => this.trainSpace(map),
    keep: (map, p) => {
      if (!this.surfaceFor(map)) return null
      const k = this.fromSurface(map, p)
      const a = k.space === 'atlas' ? k : this.toAtlas(map, k)
      return a ? { x: a.x, y: a.y, s: 'a' } : { x: k.x, y: k.y, s: 'p' }
    },
    show: (map, p) => this.onSurface(map, p.s === 'a' ? { x: p.x, y: p.y, space: 'atlas' } : { x: p.x, y: p.y }),
    frame: async (w) => (this.state.source?.kind === 'screen' ? ((await this.snapshot(w))?.jpeg ?? null) : null),
    capturing: () => this.profile?.id === 'hunger' && this.state.source?.kind === 'screen',
    held: () => this.gameHeld(),
    inRaid: () => !!this.state.raidClock || this.expedition.on,
    place: (map, p, r) => {
      const pos = p.s === 'a' ? { x: p.x, y: p.y, space: 'atlas' as const } : { x: p.x, y: p.y }
      if (this.liveAllowed()) {
        this.setMyPos('hunger', map, pos)
        this.set({ liveNote: `Recognised where you are from the view (within about ${r} m).` })
        return true
      }
      this.notePath(map, pos)
      this.set({ heldPos: { map, pos, at: Date.now() }, liveNote: 'Recognised where you are from the view; it shows when the expedition ends (Coach settings: live is your choice).' })
      return false
    },
    say: (text, key) => {
      const st = this.settings
      this.set({ liveNote: text })
      if (st && !st.muted && !st.tournament && st.mode !== 'silent') this.speech.enqueue({ id: uid(key), text, category: 'post_event', priority: 'normal', expiresAt: Date.now() + 6000 })
    },
    lastBalloon: () => {
      const now = Date.now()
      const text = 'Last balloon call heard: ten minutes on the clock.'
      this.setRaidClock({ endsAt: now + 10 * 60_000, setAt: this.state.raidClock?.setAt ?? now })
      this.set({ liveNote: text })
      const st = this.settings
      if (st && !st.muted && !st.tournament) this.speech.enqueue({ id: uid('balloon'), text, category: 'post_event', priority: 'high', expiresAt: now + 20_000 })
    },
    armSound: () => this.bridge.armGameSound(),
  })

  /** How places and notes are kept on a map: on the atlas when the map is lined up with it, else on your picture; and its width in metres. */
  private trainSpace(map: string): { s: 'a' | 'p'; widthM: number } {
    const surface = this.surfaceFor(map)
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : undefined
    if (atlas && (!surface || surface.align)) return { s: 'a', widthM: atlas.widthM }
    return { s: 'p', widthM: surface?.widthM ?? this.state.mapScales[map] ?? 1000 }
  }

  /** Your squad's notes on a map, in a sentence or two (for the briefing). */
  notesLine(map: string = this.hungerMap()): string {
    const atlas = isAtlasMap(map) ? this.state.atlases[map] : undefined
    return notesText(this.state.train, map, (n) => {
      const near = atlas && n.s === 'a' ? nearestLocation(atlas, n) : null
      return near ? `near ${near.n}` : null
    })
  }

  /** Draw a map's notes on the Map tab. */
  showNotes(map: string = this.hungerMap()): string {
    if (this.state.raidClock && !this.liveAllowed()) return 'Not drawn: live help is off during expeditions (Coach settings). It is drawn between raids.'
    const spots: HSpot[] = []
    for (const n of this.state.train.notes) {
      if (n.map !== map || n.s !== 'a') continue
      const k = noteKind(n.kind)
      spots.push({ label: `${k.glyph} ${k.name}${n.n > 1 ? ` ×${n.n}` : ''}`, x: n.x, y: n.y, cat: 'pin', ...(n.text ? { note: n.text } : {}) })
    }
    if (!spots.length || !isAtlasMap(map)) return 'No notes to draw on this map yet. Add some under Train it.'
    this.showOnMap({ map, title: 'Your squad\u2019s notes', caption: `${spots.length} spot${spots.length === 1 ? '' : 's'}`, spots: spots.slice(0, 120), paths: [] })
    return `Drew ${spots.length} note${spots.length === 1 ? '' : 's'} on the map.`
  }

  /** Things said about the trainer: learning places, squad notes, game sound. Null when it is about none of them. */
  private trainSaid(q: string): string | null {
    const t = this.train
    if (/\b(start|turn on|begin)\b.{0,20}\blearn(ing)? (the )?(places|map|views)\b|\blearn (the )?(places|map) (while|as) (i|we) play\b/i.test(q)) return (t.setLearn(true), 'Learning places while you play: each time your marker is read off the in-game map, the views around it are learnt as numbers. No pictures are kept.')
    if (/\b(stop|turn off)\b.{0,20}\blearn(ing)? (the )?(places|map|views)\b/i.test(q)) return (t.setLearn(false), 'Stopped learning places. What it has learnt is kept until you forget it under Train it.')
    if (/\b(what (have|did) you (learnt?|learned)|how much (of the map )?(do you know|have you learnt?|have you learned)|place coverage)\b/i.test(q)) {
      const c = t.coverage(this.hungerMap())
      return c.views ? `On this map: ${c.views} learnt view${c.views === 1 ? '' : 's'} (${c.taught} taught by you, ${c.fixes} from your marker, ${c.paths} from between readings), covering about ${c.percent}% of the map.` : 'Nothing learnt on this map yet. Turn on "Learn places while I play" under Train it, and open the in-game map now and then.'
    }
    if (/\b(our|squad|map) notes\b|\bnotes (on|for|about) (this|the) map\b|\bwhat do we know about (this|the) map\b/i.test(q)) return /\b(show|draw|plot)\b/i.test(q) ? this.showNotes() : this.notesLine() || 'No notes on this map yet. Add them under Train it, or say "mark a trap here".'
    const noted = this.noteSaid(q)
    if (noted) return noted
    if (/\b(listen to|hear) the game\b|\b(start|turn on) (the )?game sound\b|\bstart listening to the game\b/i.test(q)) {
      if (!t.soundOn()) return 'Game sound is off. Turn it on under Train it, Sound: it hears the PC\u2019s sound on this PC only, and nothing is recorded.'
      void t.listen()
      return 'Starting to listen to the game sound.'
    }
    if (/\bstop (listening to|hearing) the game\b|\b(stop|turn off) (the )?game sound\b/i.test(q)) return (t.stopListening(), 'Stopped listening to the game sound.')
    // About a sound it just heard: only while it is listening, and only one from the last half minute.
    const hearing = this.state.listening
    if (hearing && /\b(that|it) was(n'?t| not) a (gun)?shot\b|^\W*not a (gun)?shot\W*$/i.test(q)) {
      const n = t.latestShot(Date.now(), 30_000, { yours: true })
      return n === null ? 'It has not heard a shot in the last half minute.' : t.tell(n, 'not')
    }
    if (hearing && /\bthat was (my|my own) (gun|shot)\b|\bthat'?s my (gun|shot)\b/i.test(q)) {
      const n = t.latestShot(Date.now(), 30_000, { explosions: false })
      return n === null ? 'Fire a shot while it is listening, then say this again.' : t.tell(n, 'mine')
    }
    // "That shot was 300 metres": a reference for where near, mid and far begin (never a distance to a shooter).
    const farSaid = hearing ? /\bthat (shot|one|bang|explosion)?\s*(was|is|came from)\s+(about |around |roughly )?(\d{1,4})\s*(m|metres?|meters?)\b/i.exec(q) : null
    if (farSaid) {
      const m = metresSaid(farSaid[0])
      const n = t.latestShot()
      if (m === null) return 'Give a distance between 5 and 3000 metres.'
      return n === null ? 'It has not heard a shot in the last half minute. Turn on game sound under Train it, then say it right after the shot.' : t.tellDistance(n, m)
    }
    const how = hearing ? /\bthat (shot|one|bang|gunshot) was (close|near|mid|mid range|far|far away|distant)\b/i.exec(q) : null
    if (how) {
      const n = t.latestShot(Date.now(), 30_000, { explosions: false })
      return n === null ? 'It has not heard a shot in the last half minute.' : t.tell(n, /close|near/i.test(how[2]!) ? 'near' : /mid/i.test(how[2]!) ? 'mid' : 'far')
    }
    if (/\bwhat (did|have) you (hear|heard)\b|\b(shots?|gunfire|explosions?) (heard|did you hear|have you heard)\b|\bhow many (shots|explosions) (did|have) (you|i|we) (hear|heard)\b|\bheard any (shots|gunfire)\b/i.test(q)) {
      if (!this.state.listening && !this.state.raidSounds.shots) return 'It is not listening to the game sound. Turn it on under Train it, Sound.'
      if (this.gameHeld()) return 'It is counting what it hears; the count shows when the expedition ends (Coach settings: live is your choice).'
      return `This raid: ${soundLine(this.state.raidSounds)}`
    }
    return null
  }

  /** "Mark a trap here": a squad note where you are. Null: not that. */
  private noteSaid(q: string): string | null {
    const mark = /\b(?:mark|note|add)\b\s+(?:an?\s+|the\s+|some\s+)?(good loot|loot|players?(?: seen)?|shots?(?: heard)?|infected|traps?|danger|spawn(?: point)?|balloon|quiet(?: way)?)\b.{0,12}\bhere\b[:,.]?\s*(.*)$/i.exec(q)
    if (!mark) return null
    const w = mark[1]!.toLowerCase()
    const kind = (NOTE_KINDS.find((k) => w.startsWith(k.id.slice(0, 4)) || k.name.toLowerCase().startsWith(w.slice(0, 4)))?.id ?? 'note') as NoteKind
    return this.noteHere(kind, mark[2] ?? '')
  }

  // Notes said in an expedition with live help off: put on the map when it ends, like your position.
  private heldNotes: { map: string; pos: { x: number; y: number; space?: 'atlas' }; kind: NoteKind; text: string }[] = []

  /** A note where you are now ("mark a trap here"). */
  private noteHere(kind: NoteKind, text: string): string {
    const map = this.hungerMap()
    if (this.gameHeld()) {
      // Where you are is itself held: the note waits with it, from the last reading of your map (two minutes at most).
      const h = this.state.heldPos
      if (!h || h.map !== map || Date.now() - h.at > 120_000) return 'I have not read where you are in the last two minutes: open your map in game for a moment, then say it again.'
      this.heldNotes = [...this.heldNotes, { map, pos: h.pos, kind, text }].slice(-40)
      return `${noteKind(kind).name}: noted where you are. It goes on the map when the expedition ends.`
    }
    const me = this.state.myPos[map]
    const at = me ? this.onSurface(map, me) : null
    if (!at) return 'I do not know where you are on the map: put yourself on it first, or add the note under Train it.'
    const r = this.train.addNote(map, at, kind, text)
    return r.ok ? `${noteKind(kind).name}: ${r.text}` : r.text
  }

  /** Nothing holds help back any more: sounds heard and notes said during the expedition show. */
  private afterHold(): void {
    if (this.gameHeld()) return
    this.train.sync()
    if (!this.heldNotes.length) return
    const notes = this.heldNotes
    this.heldNotes = []
    for (const n of notes) {
      const at = this.onSurface(n.map, n.pos)
      if (at) this.train.addNote(n.map, at, n.kind, n.text)
    }
  }

  /** The marker (fractions of the frame) on the map picture: crop, find the view on your saved picture, place yourself. */
  private async liveLocate(markerX: number, markerY: number, given?: { jpeg: ArrayBuffer | Blob; crop?: Awaited<ReturnType<typeof cropFrame>> }): Promise<void> {
    const now = Date.now()
    this.train.sawMap(now)
    if (this.locating || now - this.lastLocate < 2500) return
    this.locating = true
    this.lastLocate = now
    try {
      const frame = given ?? (this.state.source?.kind === 'screen' ? await this.snapshot(2560) : null)
      if (!frame) return
      const box = this.mapBox()
      const mx = (markerX - box.x) / box.w
      const my = (markerY - box.y) / box.h
      const crop = given?.crop ?? (await cropFrame(frame.jpeg, box))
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
        // A sure reading of where you are: the views around this moment can be learnt from it.
        const a = this.toAtlas(map, pos)
        this.train.onFix(map, a ? { x: a.x, y: a.y, s: 'a' } : { x: pos.x, y: pos.y, s: 'p' }, now)
        if (this.liveAllowed()) this.setMyPos('hunger', map, pos)
        else (this.notePath(map, pos), this.set({ heldPos: { map, pos, at: now }, liveNote: 'Position read from your map; it shows when the expedition ends (Coach settings: live is your choice).' }))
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
    // Your marker taught: looked for on this PC first (free, nothing sent).
    if (this.markerPrint()) {
      const f = await this.snapshot(2560)
      if (f) {
        const said = await this.findMeIn(f.jpeg)
        if (said && /^(Found you|Position read)/.test(said)) return said
      }
      if (!this.cloud || !visionReady(this.cloud)) return this.state.liveNote ?? 'Your marker was not found. Is the in-game map open?'
    }
    const seen = await this.lookNow()
    const c = this.state.report?.profileId === 'hunger' ? this.state.report.context : {}
    if (!seen) return 'Could not look at the screen just now (screen reading needs your Claude key in Settings).'
    if (c.mapOpen !== 'open') return 'The in-game map does not look open. Open it (so your marker shows) and press Locate me again.'
    if (typeof c.markerX !== 'number' || typeof c.markerY !== 'number') return 'The map is open, but your own marker was not found. Click where you are on the Map tab instead.'
    this.lastLocate = 0
    await this.liveLocate(c.markerX, c.markerY)
    return this.state.liveNote ?? 'Done.'
  }

  // --- Your marker, found on this PC ------------------------------------------------------

  /** The print of your marker on the in-game map (learnt once; a few numbers, never a picture). */
  markerPrint(): MarkerPrint | null {
    return parsePrint(this.settings?.context.hunger?.youMarker)
  }

  /** Whether the app looks for your marker on this PC while capturing (on unless turned off). */
  findMeOn(): boolean {
    return this.settings?.context.hunger?.findMe !== 0
  }

  setFindMe(on: boolean): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), findMe: on ? 1 : 0 } } })
  }

  /** The map area of a frame or screenshot, for showing it and teaching the marker on it. */
  async mapAreaOf(picture: ArrayBuffer | Blob): Promise<{ url: string; rgba: Rgba } | null> {
    const crop = await cropFrame(picture, this.mapBox())
    return crop ? { url: URL.createObjectURL(crop.png), rgba: crop.rgba } : null
  }

  /** Whether a map area was set (else the whole screen is read). */
  hasMapBox(): boolean {
    return !!parseBox(this.settings?.context.hunger?.mapBox)
  }

  /**
   * Check how well a screenshot with the in-game map open reads on this PC: the map area cropped out, and your
   * marker looked for in it. Nothing is placed or kept; the picture stays in memory.
   */
  async checkMapReading(picture: Blob): Promise<{ url: string; rgba: Rgba; width: number; found: { x: number; y: number; sure: boolean; score: number } | null; level: 'good' | 'unsure' | 'missing' | 'untaught'; text: string } | null> {
    const area = await this.mapAreaOf(picture)
    if (!area) return null
    const print = this.markerPrint()
    const small = area.rgba.width < 360 || area.rgba.height < 360 ? ' The map area is small in this picture: a bigger map on screen reads better.' : ''
    if (!print) return { ...area, width: area.rgba.width, found: null, level: 'untaught', text: `Click right on your own marker in the picture to teach it.${small}` }
    const f = findMarker(area.rgba, print)
    const found = f ? { x: f.x, y: f.y, sure: f.sure, score: f.score } : null
    if (f?.sure) return { ...area, width: area.rgba.width, found, level: 'good', text: `Found your marker (the green ring on the picture). Check it is on you.${small}` }
    if (f) return { ...area, width: area.rgba.width, found, level: 'unsure', text: `Found something like your marker, but not clearly. Click your marker below to teach it again on this picture, or make the map area tighter.${small}` }
    return { ...area, width: area.rgba.width, found: null, level: 'missing', text: `Your marker was not found. Is the map open in this picture, and does the map area cover all of it? If so, click your marker to teach it again.${small}` }
  }

  /** Learn your marker from a click on it (fractions of the map area). What happened, in words. */
  teachMarker(rgba: Rgba, fx: number, fy: number): { ok: boolean; text: string; found?: { x: number; y: number; sure: boolean } | null } {
    const print = learnMarker(rgba, fx * rgba.width, fy * rgba.height)
    if (!print) return { ok: false, text: 'Nothing stands out from the map there. Click right on your own marker.' }
    const again = findMarker(rgba, print)
    const back = again && Math.hypot((again.x - fx) * rgba.width, (again.y - fy) * rgba.height) <= Math.max(6, print.r * rgba.width * 1.5)
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), youMarker: printText(print), findMe: 1 } } })
    const found = again ? { x: again.x, y: again.y, sure: again.sure } : null
    return back && again?.sure
      ? { ok: true, found, text: 'Learnt your marker. Next time the in-game map is open, the app finds you on this PC.' }
      : { ok: true, found, text: 'Learnt it, but other things on this map look a lot like it, so it may not be sure where you are. Try teaching it on a calmer part of the map.' }
  }

  forgetMarker(): void {
    const ctx = this.settings?.context ?? {}
    this.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), youMarker: '' } } })
  }

  /**
   * Look for your marker on this PC in a frame (or a screenshot): crop the map area, find the marker, and when
   * sure, place you (through the same checks as Locate me: lined up with your map picture, held during an
   * expedition unless live is your choice). Null when it could not look; otherwise what happened.
   */
  async findMeIn(picture: ArrayBuffer | Blob, quiet = false): Promise<string | null> {
    const print = this.markerPrint()
    if (!print) return 'Show the app your marker first (Teach my marker).'
    const box = this.mapBox()
    const crop = await cropFrame(picture, box)
    if (!crop) return null
    const f = findMarker(crop.rgba, print)
    if (!f || !f.sure) {
      if (!quiet) this.set({ liveNote: f ? 'Something like your marker is there, but not clearly enough to place you. Is the in-game map open?' : 'Your marker was not found. Is the in-game map open, and the map area set?' })
      return this.state.liveNote
    }
    this.lastLocate = 0
    await this.liveLocate(box.x + f.x * box.w, box.y + f.y * box.h, { jpeg: picture, crop })
    return this.state.liveNote ?? 'Done.'
  }

  /** While capturing: a look every few seconds for your marker, on this PC, only when it was taught and is on. */
  private findMeTimer: ReturnType<typeof setInterval> | null = null
  private findMeBusy = false

  private startFindMe(): void {
    this.stopFindMe()
    if (this.profile?.id !== 'hunger' || this.state.source?.kind !== 'screen') return
    this.train.start()
    this.findMeTimer = setInterval(() => {
      if (this.findMeBusy || this.locating || !this.findMeOn() || !this.markerPrint() || this.state.source?.kind !== 'screen') return
      this.findMeBusy = true
      void this.snapshot(2560)
        .then((f) => (f ? this.findMeIn(f.jpeg, true) : null))
        .catch(() => null)
        .finally(() => (this.findMeBusy = false))
    }, 3000)
  }

  private stopFindMe(): void {
    if (this.findMeTimer) clearInterval(this.findMeTimer)
    this.findMeTimer = null
    this.train.stop()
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

  /**
   * One open HUNGER question to Claude with the HUNGER tools (src/core/hunger/tools.ts runs them on the app's data).
   * Held (capturing, live help off): what the tools would show waits with the answer; what the player told the app
   * (stash, quests, where they are) is kept at once, as when they say it.
   */
  private async hungerTurn(id: string, q: string, hold: boolean): Promise<{ ok: true; text: string; costUsd: number; tools: string[] } | { ok: false; error: string }> {
    const env = this.toolEnv(hold)
    return hungerTurn({
      question: q,
      history: this.state.conversation.filter((e) => e.id !== id && e.status === 'answered' && e.answer).map((e) => ({ question: e.question, answer: e.answer! })),
      env,
      chat: (messages) => this.bridge.companionChat({ profileId: 'hunger', messages: messages as readonly CompanionMessage[] }).catch((err: unknown) => ({ ok: false as const, error: String(err) })),
      onShow: (out) => {
        if (hold) {
          const prev = this.heldHunger.get(id)
          this.heldHunger.set(id, { card: out.card ?? prev?.card ?? null, map: out.map?.show ? out.map : (prev?.map ?? out.map ?? null) })
          return
        }
        if (out.card) this.patchQa(id, { card: out.card })
        if (out.map) this.applyMapAnswer(out.map)
      },
    })
  }

  /** What the HUNGER tools run on: the raid and stash as they are now. */
  private toolEnv(hold: boolean): HungerToolEnv {
    const ctx = this.mapCtx()
    return {
      // What the screen showed (the quest tracker) goes only when live help allows it.
      ctx: hold ? { ...ctx, objective: null } : ctx,
      held: this.heldWeapon(),
      local: (text) => {
        const r = this.hungerLocal(text)
        if (r) return r
        const loose = searchAll(text, this.state.stash)
        return loose ? { text: loose.text, card: loose.card, map: null } : null
      },
      setStash: (b) => this.setStash(b),
      saved: () => this.state.stash,
      record: (a) => this.applyMapAnswer({ ...a, show: null }),
    }
  }

  /**
   * A question from the player's own Claude app, over the local link (electron/claudeLink.ts): the same tools as the
   * Companion, on the same data. While live help is held, only what the player says is written down; the rest waits.
   */
  async claudeCall(tool: string, args: Readonly<Record<string, unknown>>): Promise<{ text: string; jpeg?: Uint8Array; error?: boolean }> {
    if (this.profile?.id !== 'hunger') return { text: `Sightline has ${this.profile?.game.title ?? 'no game'} chosen. These tools are for HUNGER: the player can pick it in Sightline.`, error: true }
    const hold = !this.liveAllowed()
    if (tool === 'raid_log' && !hold) return { text: raidLogText(this.state.expeditions, Number(args.latest ?? 8), this.state.expeditionsKept) }
    if (tool === 'seen_now' && !hold) {
      const w = this.state.watch
      const last = [...this.state.expeditions].sort((a, b) => b.endedAt - a.endedAt)[0] ?? null
      return { text: seenText({ watching: this.state.source?.kind === 'screen' && this.visionEnabled && !!this.settings && !!this.profile && !visionPrefsFor(this.profile, this.settings).onDemand, hud: w.hud, hudAt: w.hudAt, notices: w.notices, last, debrief: w.debrief?.text ?? null }, Date.now()) }
    }
    if (tool === 'screen_picture' && !hold) {
      if (this.state.source?.kind !== 'screen') return { text: 'Sightline is not watching the screen: the player starts that under Coach settings.', error: true }
      const shot = await this.snapshot(1280)
      return shot ? { text: 'The captured screen, taken now.', jpeg: new Uint8Array(shot.jpeg) } : { text: 'No picture could be taken now.', error: true }
    }
    if (hold && !LINK_WRITES.has(tool)) return { text: LINK_HELD }
    const out = runHungerTool(tool, { ...args }, this.toolEnv(hold))
    if (!hold && out.map) this.applyMapAnswer(out.map)
    return { text: hold ? firstSentence(out.text) : out.text }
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
    if (!(aiReady(cloud))) {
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
    const canDeep = aiReady(cloud)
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
    let hungerScreen: Readonly<Record<string, string | number>> | null = null
    if (this.profile?.id === 'hunger' && msg.report) {
      const c = msg.report.context
      const phase = (msg.status ?? this.state.status)?.visible.phase
      this.trackExpedition(phase, c.mapOpen, Date.now())
      if (typeof c.weaponInHands === 'string') this.noteGun(c.weaponInHands)
      if (c.mapOpen === 'open' && typeof c.markerX === 'number' && typeof c.markerY === 'number') void this.liveLocate(c.markerX, c.markerY)
      if (this.state.heldPos && this.liveAllowed(phase, c.mapOpen)) {
        const h = this.state.heldPos
        queueMicrotask(() => (this.setMyPos('hunger', h.map, h.pos), this.afterHold(), this.set({ heldPos: null, liveNote: 'The expedition is over: your last position from the map is on the Map tab.' }), this.train.release()))
      }
      hungerScreen = c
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
    // HUNGER: answers released after the expedition bring their cards and drawings; the quest tracker and pick-ups (live help only).
    if (this.profile?.id === 'hunger') {
      if (this.heldHunger.size) this.releaseHeldHunger()
      if (hungerScreen) {
        this.watchHungerScreen(hungerScreen)
        const vis = this.state.status?.vision
        if (vis) this.syncStashEye(vis.bars?.showing === true), this.stashSeen(vis.stash)
        const seen = this.state.status?.visible
        if (seen && this.sourceKind === 'screen') this.watcher.look(seen.values, hungerScreen.mapOpen === 'open', this.state.status?.vision.bars ?? null)
      }
    }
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
