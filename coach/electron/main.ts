// The Electron main process. Its job is narrow and mostly defensive:
//
//  - one window, sandboxed, context-isolated, with no Node in the renderer;
//  - screen capture only through the OS/Chromium display-capture path, and
//    only for a source the player explicitly picked moments before;
//  - the renderer cannot reach the network: every http(s)/ws request from it
//    is cancelled. The only network code is the opt-in cloud service (player's
//    own key, api.anthropic.com only) and the opt-in speech-model download,
//    both here in main;
//  - permissions: display capture always; the microphone only when the player
//    turned on voice input;
//  - small JSON storage, with player data encrypted by the OS when possible.
//
// It never enumerates processes, opens a game process, hooks input, or draws
// over any other window.

import {
  app,
  BrowserWindow,
  desktopCapturer,
  dialog,
  globalShortcut,
  ipcMain,
  Menu,
  safeStorage,
  session,
  shell,
  type DesktopCapturerSource,
  type IpcMainInvokeEvent,
} from 'electron'
import { fileURLToPath } from 'node:url'
import { basename, dirname, join } from 'node:path'
import { CHANNELS } from '../shared/channels.ts'
import type { CaptureSource, PlatformInfo } from '../shared/bridge.ts'
import { DEFAULT_CLOUD, localAiUrl, OPENAI_KEY_SHAPE, type CloudSettings, type CloudStatus, type CompanionBlock, type CompanionMessage } from '../shared/cloud.ts'
import { emptyLedger, recordCall, summarizeUsage, type UsageLedger } from '../src/core/usage.ts'
import { validateProfile, type GameProfile } from '../src/core/profile/schema.ts'
import { validateReview } from '../src/core/review.ts'
import type { CoachSettings, Hotkeys } from '../src/core/settings.ts'
import { BUILT_IN_PROFILES } from '../src/profiles/index.ts'
import { KeyStore, type Cipher } from './cloud/keystore.ts'
import { CloudService } from './cloud/service.ts'
import { scanLocalAis } from './cloud/discover.ts'
import { CaptureConsent, isSourceId } from './consent.ts'
import type { PromptExtras } from '../src/core/vision/contract.ts'
import { screensForPrompt } from '../src/core/vision/screens.ts'
import { arsenalText, knowledgeStats, knowledgeText, mapsIndexText, mapText, rosterText, type KnowledgeBase } from '../src/core/knowledge/base.ts'
import { findMap } from '../src/core/analyses/mapModel.ts'
import type { KnowledgeStatus } from '../shared/bridge.ts'
import type { VoiceModelStatus as ModelStatus } from '../shared/bridge.ts'
import { MAX_SYNTH_CHARS, NEURAL_VOICES, type ModelState, type TtsModelKey, type TtsStatus } from '../shared/voices.ts'
import { ASR_MODELS, installVad, isInstalled, isVadInstalled, installModel, removeModel, TTS_MODELS, type AsrModelKey } from './models.ts'
import { fetchOverhead, overheadPage } from './overhead.ts'
import { fetchAtlas, fetchMapTiles } from './atlas.ts'
import { deleteItemPictures, fetchItemPictures, loadItemPictures } from './itemPictures.ts'
import { bundledPicture, bundleTags, hungerBundle, hungerMapsDir } from './hungerMaps.ts'
import { checkMaps, MapTagStore, type MapSource } from './mapTags.ts'
import { SecondScreen, type ScreenView } from './secondScreen.ts'
import { ClaudeLink, writeAddOn, type LinkAnswer } from './claudeLink.ts'
import { ClaudeUsage } from './claudeUsage.ts'
import { SCREEN_CSS, SCREEN_HTML, SCREEN_JS } from './screenPage.ts'
import { localTileTags } from './atlas.ts'
import { findCs2CfgFolder, GSI_CFG_NAME, GsiServer } from './gsi.ts'
import { writeFile } from 'node:fs/promises'
import { appendFileSync, mkdirSync, readFileSync, renameSync, statSync } from 'node:fs'
import { TtsThread } from './tts/engine.ts'
import { RecognizerThread, SAMPLE_RATE, MAX_SECONDS } from './stt/recognizer.ts'
import { isProfileId, Storage } from './storage.ts'
import { SinglePress, TalkKeyGesture } from '../src/speech/talkKey.ts'
import { discordPost } from './discord.ts'
import { readDemo } from './cs2demo.ts'
import { aoe4worldFacts, aoe4worldGameBuild, aoe4worldGames, aoe4worldOpponent, aoe4worldSearch, aoe4worldSuggestBuild, aoe4worldSummary } from './aoe4world.ts'

const here = dirname(fileURLToPath(import.meta.url))
const DEV_URL = process.env.VITE_DEV_SERVER_URL ?? null
const APP_TITLE = 'Sightline Coach'

/**
 * Start-up problems and errors nothing else caught go to logs/main.log in the data folder: kept on this PC,
 * never sent anywhere, about the last 256 KB (the log before that is kept as main.old.log).
 */
function logProblem(what: string, err: unknown): void {
  try {
    const dir = join(app.getPath('userData'), 'logs')
    const file = join(dir, 'main.log')
    mkdirSync(dir, { recursive: true })
    try {
      if (statSync(file).size > 256_000) renameSync(file, join(dir, 'main.old.log'))
    } catch {
      // No log yet.
    }
    appendFileSync(file, `${new Date().toISOString()} ${what}: ${err instanceof Error ? (err.stack ?? err.message) : String(err)}\n`)
  } catch {
    // Nowhere to write it.
  }
}

/**
 * Start-up could not finish: say so, then leave. A window that never shows looks like an app that never
 * opened, and a copy left running unseen would stop the next try from opening.
 */
function startupFailed(err: unknown): void {
  logProblem('Start-up', err)
  const message = err instanceof Error ? err.message : String(err)
  dialog.showErrorBox(`${APP_TITLE} could not start`, `${message}\n\nClose any other copy of ${APP_TITLE} (or restart the PC) and try again. The details are in ${join(app.getPath('userData'), 'logs', 'main.log')}.`)
  app.exit(1)
}

process.on('uncaughtException', (err) => logProblem('Uncaught', err))
process.on('unhandledRejection', (err) => logProblem('Unhandled', err))

const MAX_JPEG_BYTES = 3 * 1024 * 1024
/** Knowledge in the recogniser's prompt (sent every few seconds, cached) and in answers (rarer, can be much larger). */
const VISION_KNOWLEDGE_CHARS = 14_000
const ANSWER_KNOWLEDGE_CHARS = 60_000
/** Unit and building names with how to tell them apart, for the recogniser (strategy games). */
const VISION_ROSTER_CHARS = 44_000
/** The full roster with counters and civilisations, for answers. */
const ANSWER_ROSTER_CHARS = 100_000
/** One map's callouts and how they look, with each look (shooters). */
const VISION_MAP_CHARS = 9_000
/** Weapon, equipment and streak names with how to tell them apart, with each look. */
const VISION_ARSENAL_CHARS = 11_000
/** How every weapon, perk and streak works, for answers. */
const ANSWER_ARSENAL_CHARS = 60_000
/** Every map in short (the current map in full goes in the digest), for answers. */
const ANSWER_MAPS_CHARS = 20_000
/** The one map a question names, in full (callouts, lineups, executes). */
const ANSWER_MAP_CHARS = 14_000

const consent = new CaptureConsent()
/** A second, separate grant for hearing the PC's sound output (game sound). */
const soundConsent = new CaptureConsent()
/** The sources last shown in the picker. Only these can be chosen. */
let offered = new Map<string, DesktopCapturerSource>()
let storage: Storage
let keys: KeyStore
/** The OpenAI key (ChatGPT), in its own encrypted file. */
let openaiKeys: KeyStore
let cloud: CloudService
let cloudSettings: CloudSettings = DEFAULT_CLOUD
let settings: CoachSettings | null = null
/** The second screen's server (made with the window's handlers). */
let secondScreen: SecondScreen | null = null
let claudeLink: ClaudeLink | null = null

/** What the window sends for the second screen, checked and trimmed: numbers in range, short strings, capped lists. */
function screenViewFrom(raw: unknown): ScreenView | null {
  const v = raw as Record<string, unknown> | null
  if (!v || typeof v !== 'object' || typeof v.map !== 'string' || !/^[a-z0-9-]{1,40}$/.test(v.map)) return null
  const n = (x: unknown) => (typeof x === 'number' && Number.isFinite(x) ? Math.min(1.5, Math.max(-0.5, x)) : null)
  const str = (x: unknown, max: number) => (typeof x === 'string' ? x.slice(0, max) : '')
  const pt = (p: unknown) => {
    const q = p as { x?: unknown; y?: unknown } | null
    const x = n(q?.x)
    const y = n(q?.y)
    return x === null || y === null ? null : { x, y }
  }
  const list = (x: unknown, max: number) => (Array.isArray(x) ? x.slice(0, max) : [])
  return {
    map: v.map,
    name: str(v.name, 60),
    picture: v.picture === 'kept' || v.picture === 'built-in' ? v.picture : null,
    aspect: typeof v.aspect === 'number' && v.aspect > 0.1 && v.aspect < 10 ? v.aspect : 1,
    title: typeof v.title === 'string' ? v.title.slice(0, 80) : null,
    caption: typeof v.caption === 'string' ? v.caption.slice(0, 160) : null,
    raidEndsAt: typeof v.raidEndsAt === 'number' && Number.isFinite(v.raidEndsAt) ? v.raidEndsAt : null,
    pins: list(v.pins, 300).flatMap((p: unknown) => {
      const at = pt(p)
      const q = p as { glyph?: unknown; colour?: unknown; label?: unknown }
      return at ? [{ ...at, glyph: str(q.glyph, 4), colour: /^#[0-9a-f]{6}$/i.test(String(q.colour)) ? String(q.colour) : '#d0d4da', label: str(q.label, 60) }] : []
    }),
    spots: list(v.spots, 200).flatMap((s: unknown) => {
      const at = pt(s)
      const q = s as { label?: unknown; step?: unknown; cat?: unknown }
      return at ? [{ ...at, label: str(q.label, 60), step: typeof q.step === 'number' && q.step > 0 && q.step < 100 ? Math.round(q.step) : null, cat: str(q.cat, 20) }] : []
    }),
    paths: list(v.paths, 40).flatMap((p: unknown) => {
      const q = p as { pts?: unknown; kind?: unknown }
      const pts = list(q.pts, 2000).flatMap((x: unknown) => {
        const a = Array.isArray(x) ? pt({ x: x[0], y: x[1] }) : null
        return a ? [[a.x, a.y] as const] : []
      })
      return pts.length >= 2 ? [{ pts, kind: ['run', 'extract', 'alt'].includes(String(q.kind)) ? String(q.kind) : 'run' }] : []
    }),
    me: pt(v.me),
  }
}

let recognizer: RecognizerThread | null = null
let modelStatus: ModelStatus = { installed: false, installing: false, progress: 0, error: null, sizeMb: Math.round(ASR_MODELS.tiny.archiveBytes / 1e6), model: 'tiny', vad: false }
/** The recognition model chosen in Settings. */
const asrKey = (): AsrModelKey => settings?.speechModel ?? 'tiny'

/** Re-read whether the chosen recognition model and the voice detector are installed. */
async function refreshModelStatus(): Promise<void> {
  const root = app.getPath('userData')
  const key = asrKey()
  const changed = modelStatus.model !== key
  modelStatus = {
    ...modelStatus,
    model: key,
    sizeMb: Math.round(ASR_MODELS[key].archiveBytes / 1e6),
    installed: await isInstalled(root, ASR_MODELS[key]),
    vad: await isVadInstalled(root),
    ...(changed ? { installing: false, progress: 0, error: null } : {}),
  }
  if (changed) {
    recognizer?.close()
    recognizer = null
  }
}

function newRecognizer(): RecognizerThread {
  return new RecognizerThread(app.getPath('userData'), asrKey(), modelStatus.vad)
}
let tts: TtsThread | null = null
const ttsModels: Record<TtsModelKey, ModelState> = {
  jenny: { installed: false, installing: false, progress: 0, error: null, sizeMb: Math.round(TTS_MODELS.jenny.archiveBytes / 1e6) },
  kokoro: { installed: false, installing: false, progress: 0, error: null, sizeMb: Math.round(TTS_MODELS.kokoro.archiveBytes / 1e6) },
}
/** Measured synthesis speed per model (compute seconds per second of speech), smoothed. */
const ttsRtf: Partial<Record<TtsModelKey, number>> = {}
let win: BrowserWindow | null = null
/** Counter-Strike 2 Game State Integration: off until the player turns it on. */
let gsi: GsiServer | null = null
/** Global keys currently registered (accelerator), or null when the OS refused one (another app owns it). */
const shortcuts: Record<keyof Hotkeys, string | null> = { talk: null, mark: null, stop: null }
const shortcutErrors: string[] = []

/** The talk key: tap to start and stop, or hold while speaking (the OS reports a held key over and over). */
const talkGesture = new TalkKeyGesture()
let talkTimer: ReturnType<typeof setInterval> | null = null
const singlePress = { mark: new SinglePress(), stop: new SinglePress() }

function talkKey(action: 'start' | 'stop' | null): void {
  if (action) win?.webContents.send(CHANNELS.pushToTalk, action)
  // Watch for the release of a held key (no more repeats) while there is one to watch for.
  if (talkGesture.watching && !talkTimer) {
    talkTimer = setInterval(() => {
      talkKey(talkGesture.tick(Date.now()))
      if (!talkGesture.watching && talkTimer) {
        clearInterval(talkTimer)
        talkTimer = null
      }
    }, 40)
  }
}

/** (Re-)register the player's global keys. They work while the game has focus; the OS gives them to Sightline only. */
function registerShortcuts(keys: Hotkeys): void {
  globalShortcut.unregisterAll()
  shortcutErrors.length = 0
  const actions: Record<keyof Hotkeys, () => void> = {
    talk: () => talkKey(talkGesture.press(Date.now())),
    mark: () => singlePress.mark.press(Date.now()) && win?.webContents.send(CHANNELS.markMoment),
    stop: () => singlePress.stop.press(Date.now()) && win?.webContents.send(CHANNELS.stopRequested),
  }
  for (const name of ['stop', 'talk', 'mark'] as const) {
    const accel = keys[name]
    let ok = false
    try {
      ok = globalShortcut.register(accel, actions[name])
    } catch {
      ok = false
    }
    shortcuts[name] = ok ? accel : null
    if (!ok) shortcutErrors.push(`${shortcutLabel(accel)} is already used by another program; choose a different ${name} key.`)
  }
}

/** macOS 15+ has a system picker that Electron can show (ScreenCaptureKit). */
function hasSystemPicker(): boolean {
  if (process.platform !== 'darwin') return false
  const major = Number.parseInt(process.getSystemVersion().split('.')[0] ?? '0', 10)
  return major >= 15
}

function isTrustedSender(e: IpcMainInvokeEvent | Electron.IpcMainEvent): boolean {
  const url = e.senderFrame?.url ?? ''
  return url.startsWith('file://') || (DEV_URL !== null && url.startsWith(DEV_URL))
}

function handle(channel: string, fn: (...args: unknown[]) => unknown): void {
  ipcMain.handle(channel, (e, ...args) => {
    if (!isTrustedSender(e)) throw new Error('Untrusted sender')
    return fn(...args)
  })
}

function osCipher(): Cipher {
  return {
    available: safeStorage.isEncryptionAvailable(),
    encrypt: (text) => safeStorage.encryptString(text),
    decrypt: (data) => safeStorage.decryptString(data),
  }
}

function hardenSession(): void {
  const s = session.defaultSession

  // The renderer cannot send anything anywhere.
  s.webRequest.onBeforeRequest({ urls: ['http://*/*', 'https://*/*', 'ws://*/*', 'wss://*/*'] }, (details, callback) => {
    const allowed = DEV_URL !== null && (details.url.startsWith(DEV_URL) || details.url.startsWith(DEV_URL.replace(/^http/, 'ws')))
    callback({ cancel: !allowed })
  })

  // Display capture always (gated by the consent token below). Chromium asks
  // for "media" with no media types on the getDisplayMedia path. Microphone
  // ("audio" only) is allowed solely when the player enabled voice input;
  // cameras are always refused.
  s.setPermissionRequestHandler((_wc, permission, callback, details) => {
    if (permission === 'display-capture') return callback(true)
    if (permission !== 'media' || !('mediaTypes' in details)) return callback(false)
    const types = details.mediaTypes ?? []
    if (types.length === 0) return callback(true)
    callback(types.length === 1 && types[0] === 'audio' && settings?.voiceInput === true)
  })
  s.setPermissionCheckHandler((_wc, permission) => permission === 'display-capture' || (permission === 'media' && settings?.voiceInput === true))

  s.setDisplayMediaRequestHandler(
    (_request, callback) => {
      // Grant only the source the player just chose in the picker; otherwise deny.
      const sourceId = consent.take()
      const source = sourceId ? offered.get(sourceId) : undefined
      if (source) return callback({ video: source })
      // Game sound: only after the player switched it on and pressed Listen (one request per press), and only
      // on Windows, where the PC's own sound output can be heard without any driver. The page stops the picture
      // track at once: it is asked for only so that the sound can come with it.
      if (soundConsent.take() && process.platform === 'win32' && settings?.context?.hunger?.gameSound === 1) {
        void desktopCapturer
          .getSources({ types: ['screen'], thumbnailSize: { width: 1, height: 1 } })
          .then((screens) => callback(screens[0] ? { video: screens[0], audio: 'loopback' } : {}))
          .catch(() => callback({}))
        return
      }
      callback({})
    },
    // On macOS 15+ the OS shows its own picker and permission prompt instead.
    { useSystemPicker: true },
  )
}

function createWindow(): void {
  win = new BrowserWindow({
    width: 1360,
    height: 880,
    minWidth: 1000,
    minHeight: 660,
    title: APP_TITLE,
    backgroundColor: '#0b0e14',
    show: false,
    autoHideMenuBar: true,
    webPreferences: {
      preload: join(here, 'preload.cjs'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      webSecurity: true,
      spellcheck: false,
      // Analysis must keep running while the game, not this window, has focus.
      backgroundThrottling: false,
    },
  })
  win.once('ready-to-show', () => win?.show())
  // Should the page not draw within a few seconds (a slow or troubled graphics driver, say), show the window
  // anyway: a window that never shows looks like an app that never opened.
  const made = win
  setTimeout(() => {
    if (!made.isDestroyed() && !made.isVisible() && !made.isMinimized()) made.show()
  }, 5000)
  made.webContents.on('did-fail-load', (_e, code, description, url, mainFrame) => {
    if (!mainFrame || code === -3 || made.isDestroyed()) return
    logProblem('The page did not load', `${code} ${description} ${url}`)
    made.show()
  })
  let redraws = 0
  made.webContents.on('render-process-gone', (_e, details) => {
    logProblem('The page stopped', details.reason)
    if (details.reason === 'clean-exit' || made.isDestroyed()) return
    // Draw it again (twice at most), and show the window whatever happens.
    if (redraws++ < 2) made.webContents.reload()
    made.show()
  })
  win.on('closed', () => (win = null))
  // The window title is the capture indicator; the page must not overwrite it.
  win.on('page-title-updated', (e) => e.preventDefault())
  // The coach never navigates and never opens other windows.
  win.webContents.on('will-navigate', (e) => e.preventDefault())
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }))

  if (DEV_URL) void win.loadURL(DEV_URL)
  else void win.loadFile(join(here, '..', '..', 'dist', 'index.html'))
}

/** Packs are resolved here from built-ins and validated user packs; the renderer only names one. */
async function resolveProfile(id: unknown): Promise<GameProfile | null> {
  if (!isProfileId(id)) return null
  const builtIn = BUILT_IN_PROFILES.find((p) => p.id === id)
  if (builtIn) return builtIn
  for (const raw of await storage.listUserProfiles()) {
    const r = validateProfile(raw)
    if (r.ok && r.profile.id === id) return r.profile
  }
  return null
}

function sanitizeContext(v: unknown): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  if (typeof v !== 'object' || v === null) return out
  for (const [k, x] of Object.entries(v).slice(0, 20)) {
    if (!/^[a-zA-Z][a-zA-Z0-9]{0,40}$/.test(k)) continue
    if ((typeof x === 'number' && Number.isFinite(x)) || (typeof x === 'string' && x.length <= 80)) out[k] = x
  }
  return out
}

/** What the cloud has cost, across sessions (numbers only); written a few seconds after a call, not on every one. */
let usage: UsageLedger = emptyLedger()
let usageTimer: ReturnType<typeof setTimeout> | null = null
function saveUsageSoon(): void {
  if (usageTimer) return
  usageTimer = setTimeout(() => {
    usageTimer = null
    void storage.saveUsage(usage).catch(() => undefined)
  }, 5000)
}

function cloudStatus(): CloudStatus {
  return { available: true, settings: cloudSettings, key: keys.status, openaiKey: openaiKeys.status, spend: cloud.spend }
}

function shortcutLabel(accel: string): string {
  return accel.replace('CommandOrControl', process.platform === 'darwin' ? 'Cmd' : 'Ctrl')
}

/** Background knowledge and learned screens for prompts, built once per pack (they change rarely, so the prompt stays cacheable). */
const promptCache = new Map<string, string>()
const building = new Map<string, { stage: string; error: string | null }>()
const lastBuildCost = new Map<string, number>()

async function visionExtras(profile: GameProfile, context: Readonly<Record<string, string | number>>): Promise<PromptExtras> {
  // Once the opponent's faction is known, only this matchup's roster goes with each frame. The prompt then
  // changes once per match (one cache write) and stays the same for every later frame.
  const intel = profile.intel
  const opponent = cloudSettings.matchupReference && intel && typeof context.opponentFaction === 'string' ? context.opponentFaction : null
  const mine = intel?.playerFactionContext ? context[intel.playerFactionContext] : undefined
  const matchup = opponent ? [opponent, ...(typeof mine === 'string' && mine ? [mine] : [])] : null
  // Shooters: once the map is read, its callouts (so each look can say where the player is); before that, the map names.
  const maps = profile.knowledge.maps ?? []
  const mapName = profile.positioning && typeof context[profile.positioning.mapKey] === 'string' ? (context[profile.positioning.mapKey] as string) : null
  const map = findMap(maps, mapName)
  const key = `vision:${profile.id}${matchup ? `:${matchup.join('|')}` : ''}${map ? `@${map.id}` : ''}`
  let knowledge = promptCache.get(key)
  if (knowledge === undefined) {
    const kb = await storage.loadKnowledge(profile.id)
    // A compact slice for the recogniser (it runs every few seconds): how to recognise screens and the HUD, and the names of things.
    knowledge = knowledgeText(knowledgeSources(profile, kb), { budget: VISION_KNOWLEDGE_CHARS, sections: ['screens', 'hud', 'modes', 'maps', 'roster', 'overview'] })
    // Strategy games: the exact unit and building names to report, and how to tell them apart.
    if (profile.knowledge.roster) knowledge += `\n${rosterText(profile.knowledge.roster, { budget: VISION_ROSTER_CHARS, detail: 'vision', ages: profile.intel?.ages, ...(matchup ? { factions: matchup } : {}) })}`
    if (maps.length) knowledge += `\n${map ? mapText(map, { budget: VISION_MAP_CHARS, detail: 'vision' }) : mapsIndexText(maps, { budget: 4600, detail: 'vision' })}`
    if (profile.knowledge.arsenal?.length) knowledge += `\n${arsenalText(profile.knowledge.arsenal, { budget: VISION_ARSENAL_CHARS, detail: 'vision' })}`
    promptCache.set(key, knowledge)
  }
  const screensKey = `screens:${profile.id}`
  let screens = promptCache.get(screensKey)
  if (screens === undefined) {
    screens = screensForPrompt(await storage.loadScreens(profile.id))
    promptCache.set(screensKey, screens)
  }
  return { knowledge, screens }
}

async function answerKnowledge(profile: GameProfile): Promise<string> {
  const key = `answer:${profile.id}`
  let text = promptCache.get(key)
  if (text === undefined) {
    const kb = await storage.loadKnowledge(profile.id)
    text = knowledgeText(knowledgeSources(profile, kb), { budget: ANSWER_KNOWLEDGE_CHARS })
    if (profile.knowledge.roster) text += `\n${rosterText(profile.knowledge.roster, { budget: ANSWER_ROSTER_CHARS, detail: 'answer', ages: profile.intel?.ages })}`
    if (profile.knowledge.arsenal?.length) text += `\n${arsenalText(profile.knowledge.arsenal, { budget: ANSWER_ARSENAL_CHARS, detail: 'answer' })}`
    if (profile.knowledge.maps?.length) text += `\n${mapsIndexText(profile.knowledge.maps, { budget: ANSWER_MAPS_CHARS, detail: 'answer' })}`
    const screens = screensForPrompt(await storage.loadScreens(profile.id), 40)
    if (screens) text += `\n## Screens seen in this player's games\n${screens}`
    promptCache.set(key, text)
  }
  return text
}

function knowledgeSources(profile: GameProfile, kb: KnowledgeBase | null) {
  return [
    { label: 'pack', sections: profile.knowledge.reference ?? [] },
    ...(kb ? [{ label: 'research', sections: kb.sections }] : []),
  ]
}

async function knowledgeStatus(id: unknown): Promise<KnowledgeStatus> {
  const profileId = typeof id === 'string' ? id : ''
  const kb = await storage.loadKnowledge(profileId)
  const b = building.get(profileId)
  return {
    building: !!b && b.stage !== 'Failed',
    stage: b?.stage ?? null,
    error: b?.error ?? null,
    knowledge: kb
      ? { gameVersion: kb.gameVersion, createdAt: kb.createdAt, model: kb.model, ...knowledgeStats(kb), sources: kb.sources.length, bytes: await storage.knowledgeBytes(profileId), costUsd: lastBuildCost.get(profileId) ?? null, sectionsList: kb.sections.map((s) => ({ id: s.id, items: s.items.slice(0, 200) })) }
      : null,
    screens: (await storage.loadScreens(profileId))?.screens.length ?? 0,
  }
}

function isJpeg(v: unknown): v is ArrayBuffer {
  if (!(v instanceof ArrayBuffer) || v.byteLength < 4 || v.byteLength > MAX_JPEG_BYTES) return false
  const b = new Uint8Array(v, 0, 3)
  return b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff
}

/** Load the chosen neural voice in the background, so the first thing the coach says is not delayed by model loading. */
function warmVoice(): void {
  // The recogniser too, so the first question is answered without a model-loading pause.
  if (settings?.voiceInput && modelStatus.installed && !recognizer) {
    recognizer = newRecognizer()
    void recognizer.transcribe(new Float32Array(1600)).catch(() => undefined)
  }
  const voice = NEURAL_VOICES.find((v) => v.id === settings?.voice.voiceURI)
  if (!voice || !ttsModels[voice.model].installed) return
  tts ??= new TtsThread(app.getPath('userData'))
  void tts.synthesize(voice.model, 'Ready.', voice.sid, 1).catch(() => undefined)
}

function registerIpc(): void {
  handle(CHANNELS.info, (): PlatformInfo => ({
    shell: 'electron',
    platform: process.platform,
    appVersion: app.getVersion(),
    systemPicker: hasSystemPicker(),
    stopShortcut: shortcuts.stop ? shortcutLabel(shortcuts.stop) : null,
    talkShortcut: shortcuts.talk ? shortcutLabel(shortcuts.talk) : null,
    markShortcut: shortcuts.mark ? shortcutLabel(shortcuts.mark) : null,
    shortcutErrors: [...shortcutErrors],
  }))

  // --- Capture -------------------------------------------------------------------------
  handle(CHANNELS.listSources, async (): Promise<CaptureSource[]> => {
    const list = () =>
      desktopCapturer.getSources({ types: ['window', 'screen'], thumbnailSize: { width: 320, height: 180 }, fetchWindowIcons: false })
    let sources = await list()
    // The OS screen capturer can fail to initialise on first use (seen with
    // X11) and silently omit every screen. There is always at least one, so
    // retry once when none came back.
    if (!sources.some((s) => s.id.startsWith('screen:'))) {
      await new Promise((r) => setTimeout(r, 300))
      sources = await list()
    }
    // Never offer to capture the coach itself.
    const shareable = sources.filter((s) => !s.name.startsWith(APP_TITLE))
    offered = new Map(shareable.map((s) => [s.id, s]))
    return shareable.map((s) => ({
      id: s.id,
      name: s.name,
      kind: s.id.startsWith('screen:') ? 'screen' : 'window',
      thumbnail: s.thumbnail.isEmpty() ? '' : s.thumbnail.toDataURL(),
    }))
  })
  handle(CHANNELS.armGameSound, () => {
    if (process.platform !== 'win32') return { ok: false, error: 'Game sound works on Windows only for now.' }
    if (settings?.context?.hunger?.gameSound !== 1) return { ok: false, error: 'Game sound is switched off.' }
    soundConsent.choose('screen:0:0')
    return { ok: true }
  })
  handle(CHANNELS.chooseSource, (id) => {
    if (!isSourceId(id) || !offered.has(id)) throw new Error('Invalid capture source')
    consent.choose(id)
  })
  ipcMain.on(CHANNELS.talkEnded, (e) => {
    if (isTrustedSender(e)) talkGesture.reset()
  })
  ipcMain.on(CHANNELS.captureState, (e, active: unknown, label: unknown) => {
    if (!isTrustedSender(e) || !win) return
    const name = typeof label === 'string' ? label.slice(0, 120) : ''
    win.setTitle(active === true ? `● Capturing ${name} — ${APP_TITLE}` : APP_TITLE)
  })

  // --- Settings and player data ---------------------------------------------------------
  handle(CHANNELS.loadSettings, async () => (settings = await storage.loadSettings()))
  handle(CHANNELS.saveSettings, async (s) => {
    const before = settings
    settings = await storage.saveSettings(s)
    if (JSON.stringify(before?.hotkeys) !== JSON.stringify(settings.hotkeys)) registerShortcuts(settings.hotkeys)
    if (before?.speechModel !== settings.speechModel) await refreshModelStatus()
    if (before?.voice.voiceURI !== settings.voice.voiceURI || before?.voiceInput !== settings.voiceInput || before?.speechModel !== settings.speechModel) warmVoice()
    return settings
  })
  handle(CHANNELS.loadTendencies, (id) => storage.loadTendencies(id))
  handle(CHANNELS.saveTendencies, (snap) => storage.saveTendencies(snap))
  handle(CHANNELS.setPatternVerdict, (id, ep, v) => storage.setPatternVerdict(id, ep, v))
  handle(CHANNELS.deletePattern, (id, ep) => storage.deletePattern(id, ep))
  handle(CHANNELS.loadMatches, (id) => storage.loadMatches(id))
  handle(CHANNELS.saveMatch, (r) => storage.saveMatch(r))
  handle(CHANNELS.deleteMatch, (id, m) => storage.deleteMatch(id, m))
  handle(CHANNELS.loadNotes, (id) => storage.loadNotes(id))
  handle(CHANNELS.saveNotes, (id, n) => storage.saveNotes(id, n))
  handle(CHANNELS.forgetPlayerData, (id) => storage.forgetPlayerData(id))
  handle(CHANNELS.exportPlayerData, () => storage.exportPlayerData())
  handle(CHANNELS.storageInfo, () => ({ encrypted: storage.encrypted }))
  handle(CHANNELS.listUserProfiles, () => storage.listUserProfiles())
  handle(CHANNELS.openProfilesFolder, async () => {
    await shell.openPath(storage.profilesDir)
  })

  // --- Cloud (opt-in, player's key) -----------------------------------------------------------
  handle(CHANNELS.cloudStatus, () => cloudStatus())
  handle(CHANNELS.usageSummary, () => summarizeUsage(usage, new Date()))
  handle(CHANNELS.forgetUsage, async () => {
    usage = emptyLedger()
    await storage.saveUsage(usage)
  })
  handle(CHANNELS.setCloudSettings, async (s) => {
    const url = typeof s === 'object' && s ? (s as { localUrl?: unknown }).localUrl : undefined
    if (url !== undefined && (typeof url !== 'string' || !localAiUrl(url))) throw new Error('The local AI address must be http:// or https:// on this computer or your home network (for example http://127.0.0.1:11434/v1).')
    cloudSettings = await storage.saveCloud({ ...cloudSettings, ...(typeof s === 'object' && s ? s : {}) })
    return cloudStatus()
  })
  handle(CHANNELS.setApiKey, async (k) => {
    await keys.set(typeof k === 'string' ? k : null)
    return cloudStatus()
  })
  handle(CHANNELS.setOpenAiKey, async (k) => {
    await openaiKeys.set(typeof k === 'string' ? k : null)
    return cloudStatus()
  })
  handle(CHANNELS.resetCloudSession, () => cloud.resetSession())
  handle(CHANNELS.testCloud, (which) => cloud.testKey(which === 'local' || which === 'claude' || which === 'openai' ? which : undefined))
  handle(CHANNELS.scanLocalAis, () => scanLocalAis(() => app.getGPUInfo('complete')))
  handle(CHANNELS.analyzeFrame, async (req) => {
    const r = req as { profileId?: unknown; jpeg?: unknown; context?: unknown } | null
    const profile = await resolveProfile(r?.profileId)
    if (!profile?.vision) return { ok: false, error: 'This pack has no vision schema.', fatal: true }
    if (!(r?.jpeg instanceof ArrayBuffer) || r.jpeg.byteLength === 0 || r.jpeg.byteLength > MAX_JPEG_BYTES) {
      return { ok: false, error: 'Invalid frame.', fatal: true }
    }
    return cloud.analyzeFrame(profile, { base64: Buffer.from(r.jpeg).toString('base64'), mediaType: 'image/jpeg' }, sanitizeContext(r.context), await visionExtras(profile, sanitizeContext(r.context)))
  })
  handle(CHANNELS.ask, async (req) => {
    const r = req as { profileId?: unknown; question?: unknown; digest?: unknown; image?: unknown; review?: unknown } | null
    const profile = await resolveProfile(r?.profileId)
    if (!profile) return { ok: false, error: 'Unknown pack.', fatal: true }
    if (typeof r?.question !== 'string' || !r.question.trim() || typeof r.digest !== 'string') return { ok: false, error: 'Invalid question.', fatal: true }
    let image: { base64: string } | undefined
    if (r.image !== undefined && r.image !== null) {
      if (!isJpeg(r.image)) return { ok: false, error: 'Invalid screen image.', fatal: true }
      image = { base64: Buffer.from(r.image).toString('base64') }
    }
    // A map named in the question: its callouts, lineups and executes travel with the question
    // (not in the cached knowledge, so the cache still holds).
    const q = r.question.slice(0, 1000)
    const named = (profile.knowledge.maps ?? []).find((m) => [m.name, ...(m.aliases ?? [])].some((n) => n.length >= 4 && new RegExp(`\\b${n.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}\\b`, 'i').test(q)))
    const digest = named ? `${mapText(named, { budget: ANSWER_MAP_CHARS, detail: 'answer' })}\n\n${r.digest}`.slice(0, 40_000 + ANSWER_MAP_CHARS) : r.digest.slice(0, 40_000)
    return cloud.ask(profile, q, digest, { image, review: r.review === true, knowledge: await answerKnowledge(profile) })
  })

  handle(CHANNELS.companionChat, async (req) => {
    const r = req as { profileId?: unknown; messages?: unknown } | null
    const profile = await resolveProfile(r?.profileId)
    if (!profile || (profile.id !== 'dayz' && profile.id !== 'hunger')) return { ok: false, error: 'The companion is for DayZ and HUNGER.', fatal: true }
    const messages = sanitizeCompanion(r?.messages)
    if (!messages) return { ok: false, error: 'Invalid conversation.', fatal: true }
    return cloud.companionChat(profile, messages, await answerKnowledge(profile))
  })
  handle(CHANNELS.reviewMatch, async (req) => {
    const r = req as { profileId?: unknown; digest?: unknown } | null
    const profile = await resolveProfile(r?.profileId)
    if (!profile) return { ok: false, error: 'Unknown pack.', fatal: true }
    if (typeof r?.digest !== 'string') return { ok: false, error: 'Invalid session data.', fatal: true }
    const res = await cloud.reviewMatch(profile, r.digest.slice(0, 40_000), await answerKnowledge(profile))
    if (!res.ok) return res
    const review = validateReview(profile, res.review)
    return review ? { ok: true, costUsd: res.costUsd, review } : { ok: false, error: 'The review did not pass the checks (size, wording or playbook links).' }
  })

  // --- Counter-Strike 2 Game State Integration: a listener on 127.0.0.1, off until turned on ---------
  handle(CHANNELS.gsiStatus, () => gsi?.status() ?? null)
  handle(CHANNELS.gsiConfigure, async (cfg) => (gsi ? gsi.configure(cfg) : null))
  handle(CHANNELS.gsiCfg, async () => ({ text: gsi?.cfgText() ?? '', fileName: GSI_CFG_NAME, folder: await findCs2CfgFolder() }))
  handle(CHANNELS.gsiSaveCfg, async () => {
    if (!gsi || !win) return { ok: false, error: 'Not ready.' }
    const folder = await findCs2CfgFolder()
    const r = await dialog.showSaveDialog(win, {
      title: 'Save the Game State Integration file',
      defaultPath: join(folder ?? app.getPath('documents'), GSI_CFG_NAME),
      filters: [{ name: 'Counter-Strike cfg', extensions: ['cfg'] }],
    })
    if (r.canceled || !r.filePath) return { ok: false }
    try {
      await writeFile(r.filePath, gsi.cfgText(), 'utf8')
      return { ok: true, path: r.filePath }
    } catch (err) {
      return { ok: false, error: `Could not save it: ${err instanceof Error ? err.message : String(err)}` }
    }
  })

  // A match demo, read on this computer after the match (never during one).
  handle(CHANNELS.cs2DemoOpen, async () => {
    if (!win) return { ok: false, error: 'Not ready.' }
    const cfg = await findCs2CfgFolder()
    const r = await dialog.showOpenDialog(win, {
      title: 'Open a Counter-Strike 2 demo',
      defaultPath: cfg ? join(cfg, '..', 'replays') : app.getPath('downloads'),
      filters: [{ name: 'Counter-Strike 2 demo', extensions: ['dem'] }],
      properties: ['openFile'],
    })
    const file = r.filePaths[0]
    if (r.canceled || !file) return { ok: false }
    const d = await readDemo(file)
    return d.ok ? { ok: true, file: basename(file), data: d.data } : d
  })

  // --- Game knowledge: learned screens, and the researched knowledge base ------------------------
  handle(CHANNELS.loadScreens, (id) => storage.loadScreens(id))
  handle(CHANNELS.loadHudBook, (id) => storage.loadHudBook(id))
  handle(CHANNELS.saveHudBook, (id, book) => storage.saveHudBook(id, book))
  handle(CHANNELS.aoe4worldSummary, (id, endedAt, d) => aoe4worldSummary(id, endedAt, d))
  handle(CHANNELS.aoe4worldSearch, (q) => aoe4worldSearch(q))
  handle(CHANNELS.aoe4worldGames, (id) => aoe4worldGames(id))
  handle(CHANNELS.aoe4worldFacts, (id, ids) => aoe4worldFacts(id, ids))
  handle(CHANNELS.aoe4worldGameBuild, (link) => aoe4worldGameBuild(link))
  handle(CHANNELS.aoe4worldSuggestBuild, (civ) => aoe4worldSuggestBuild(civ))
  handle(CHANNELS.loadDoc, (kind, id) => storage.loadDoc(kind, id))
  handle(CHANNELS.aoe4worldOpponent, (id) => aoe4worldOpponent(id))
  // Only to the webhook in the saved settings: the window cannot send anywhere else.
  handle(CHANNELS.discordPost, async (text) => discordPost((await storage.loadSettings()).discord.webhook, text))
  handle(CHANNELS.saveDoc, (kind, id, doc) => storage.saveDoc(kind, id, doc))
  handle(CHANNELS.loadMosaics, (id) => storage.loadMosaics(id))
  handle(CHANNELS.saveMosaic, (id, m) => storage.saveMosaic(id, m))
  handle(CHANNELS.deleteMosaic, (id, map) => storage.deleteMosaic(id, map))
  // Official overhead maps: kept on this computer, fetched only when the player asks.
  handle(CHANNELS.listOverheads, (id) => storage.listOverheads(id))
  handle(CHANNELS.loadOverhead, (id, mapId) => storage.loadOverhead(id, mapId))
  // HUNGER: which version of each map the app has, as hungermap.wiki tags it (to check for updates).
  const mapTags = new MapTagStore(join(app.getPath('userData'), 'hunger-map-tags.json'))
  handle(CHANNELS.saveOverhead, async (id, mapId, png) => {
    const ok = await storage.saveOverhead(id, mapId, png)
    // A map picture from the site, saved: the tags of the tiles it was made from are its tags now.
    if (ok && id === 'hunger' && typeof mapId === 'string') await mapTags.pictureSaved(mapId)
    return ok
  })
  handle(CHANNELS.deleteOverhead, (id, mapId) => storage.deleteOverhead(id, mapId))
  handle(CHANNELS.fetchOverhead, async (id, mapId) => {
    const page = overheadPage(await resolveProfile(id), mapId)
    if (!page) return { ok: false, error: 'This map has no official page to download from. Import an image instead.' }
    return fetchOverhead(page)
  })
  // A few fixed pages only (HUNGER's press kit, store page and site, the fan atlas its maps come from, and Claude's own usage and download pages): nothing else can be opened this way.
  handle(CHANNELS.openLink, async (url) => {
    const allowed = ['https://bit.ly/HUNGERpresskit', 'https://store.steampowered.com/app/1752080/HUNGER/', 'https://playhunger.com/', 'https://hungermap.wiki/', 'https://claude.ai/settings/usage', 'https://claude.com/download']
    if (typeof url !== 'string' || !allowed.includes(url)) return false
    await shell.openExternal(url)
    return true
  })
  // HUNGER place positions: one fixed file per map from hungermap.wiki, kept on this PC.
  handle(CHANNELS.fetchAtlas, (mapId) => fetchAtlas(storage, mapId, fetch, mapTags))
  // HUNGER map pictures: that map's tiles from the same site, on the player's click; the window puts them together.
  handle(CHANNELS.fetchMapTiles, async (mapId) => {
    const r = await fetchMapTiles(mapId)
    if (!r.ok) return r
    mapTags.holdTiles(String(mapId), r.tags)
    return { ok: true, cols: r.cols, rows: r.rows, tiles: r.tiles }
  })
  // HUNGER maps built into the app (scripts/build-hunger-maps.py): read only, nothing fetched.
  const hungerMaps = hungerMapsDir(app.getAppPath())
  handle(CHANNELS.hungerBundle, () => hungerBundle(hungerMaps))
  // HUNGER item pictures: fetched on the player's click only, kept in their data folder.
  const pictureDir = () => join(storage.root, 'knowledge', 'hunger.items')
  let fetchingPictures: Promise<unknown> | null = null
  handle(CHANNELS.fetchItemPictures, async () => {
    fetchingPictures ??= fetchItemPictures(pictureDir()).finally(() => (fetchingPictures = null))
    return fetchingPictures
  })
  handle(CHANNELS.loadItemPictures, () => loadItemPictures(pictureDir()))
  handle(CHANNELS.deleteItemPictures, () => deleteItemPictures(pictureDir()))
  handle(CHANNELS.bundledMapPicture, (mapId) => bundledPicture(hungerMaps, mapId))
  // HUNGER: ask hungermap.wiki whether each map the app has is still the one it serves (304 when it is), on the player's click.
  handle(CHANNELS.checkMapUpdates, async (raw) => {
    const where = ['built-in', 'fetched', 'other']
    const sources: MapSource[] = (Array.isArray(raw) ? raw.slice(0, 32) : []).flatMap((s: unknown) => {
      const m = s as { id?: unknown; picture?: unknown; atlas?: unknown } | null
      return m && typeof m.id === 'string' && where.includes(String(m.picture)) && where.includes(String(m.atlas)) ? [{ id: m.id, picture: m.picture, atlas: m.atlas } as MapSource] : []
    })
    const [built, mine] = await Promise.all([bundleTags(hungerMaps), mapTags.all()])
    return checkMaps(sources, (s) => ({ picture: s.picture === 'built-in' ? built[s.id] : mine[s.id], atlas: s.atlas === 'built-in' ? built[s.id] : mine[s.id] }), fetch, undefined, localTileTags)
  })
  // HUNGER: the map on a phone or tablet on the home network, while the player has it on (off at every start).
  secondScreen = new SecondScreen({ html: SCREEN_HTML, js: SCREEN_JS, css: SCREEN_CSS }, (map, source) => (source === 'kept' ? storage.loadOverhead('hunger', map) : bundledPicture(hungerMaps, map)))
  const screen = secondScreen
  handle(CHANNELS.screenStart, () => screen.start())
  handle(CHANNELS.screenStop, () => screen.stop())
  handle(CHANNELS.screenStatus, () => screen.status())
  handle(CHANNELS.screenNewCode, () => screen.newCode())
  handle(CHANNELS.screenView, (v) => {
    screen.setView(screenViewFrom(v))
    return true
  })
  // The player's own Claude app asking about HUNGER, on this computer only, while they have it on (electron/claudeLink.ts).
  // Each question goes to the window, which answers it under the same live-help rule as everything else.
  const claudeDir = join(app.getPath('userData'), 'claude')
  const asked = new Map<number, (a: LinkAnswer) => void>()
  let askedSeq = 0
  claudeLink = new ClaudeLink(join(claudeDir, 'link.json'), app.getVersion(), (tool, args) => {
    const to = win?.webContents
    if (!to) return Promise.resolve({ text: 'The Sightline window is closed.', error: true })
    const id = ++askedSeq
    return new Promise<LinkAnswer>((resolve) => {
      asked.set(id, resolve)
      setTimeout(() => asked.delete(id), 30_000).unref()
      to.send(CHANNELS.claudeCall, id, tool, args)
    })
  })
  const link = claudeLink
  void link.load().catch((err: unknown) => logProblem('Claude link', err))
  handle(CHANNELS.claudeAnswer, (id, raw) => {
    const resolve = typeof id === 'number' ? asked.get(id) : undefined
    const a = raw as { text?: unknown; jpeg?: unknown; error?: unknown } | null
    if (!resolve || !a || typeof a.text !== 'string') return false
    asked.delete(id as number)
    const jpeg = a.jpeg instanceof Uint8Array && a.jpeg.byteLength <= 3_000_000 && a.jpeg[0] === 0xff && a.jpeg[1] === 0xd8 ? a.jpeg : undefined
    resolve({ text: a.text.slice(0, 40_000), ...(jpeg ? { jpeg } : {}), ...(a.error === true ? { error: true } : {}) })
    return true
  })
  handle(CHANNELS.claudeLinkStatus, () => link.status())
  handle(CHANNELS.claudeLinkSet, (raw) => {
    const p = raw as { on?: unknown; picture?: unknown } | null
    return link.set({ ...(typeof p?.on === 'boolean' ? { on: p.on } : {}), ...(typeof p?.picture === 'boolean' ? { picture: p.picture } : {}) })
  })
  handle(CHANNELS.claudeLinkNewKey, () => link.newKey())
  handle(CHANNELS.claudeLinkAddOn, async () => {
    try {
      const path = await writeAddOn(claudeDir, link.keyFile, app.getVersion())
      const problem = await shell.openPath(path)
      if (problem) shell.showItemInFolder(path)
      return { opened: !problem }
    } catch (err) {
      return { opened: false, error: `Could not make the add-on file: ${err instanceof Error ? err.message : String(err)}` }
    }
  })
  // How much of their Claude plan is used, as Claude Code on this computer tells its status line (electron/claudeUsage.ts).
  const planUsage = new ClaudeUsage(claudeDir)
  handle(CHANNELS.claudeUsageStatus, () => planUsage.status())
  handle(CHANNELS.claudeUsageConnect, () => planUsage.connect())
  handle(CHANNELS.claudeUsageDisconnect, () => planUsage.disconnect())
  // The map as it shows in the app's own window (never the game's screen), and saving it where the player chooses.
  handle(CHANNELS.captureMapImage, async (rect) => {
    const r = rect as { x?: unknown; y?: unknown; width?: unknown; height?: unknown } | null
    if (!win || !r || ![r.x, r.y, r.width, r.height].every((n) => typeof n === 'number' && Number.isFinite(n))) return null
    const zoom = win.webContents.getZoomFactor()
    const [cw, ch] = win.getContentSize()
    const x = Math.max(0, Math.round((r.x as number) * zoom))
    const y = Math.max(0, Math.round((r.y as number) * zoom))
    const width = Math.min(cw - x, Math.round((r.width as number) * zoom))
    const height = Math.min(ch - y, Math.round((r.height as number) * zoom))
    if (width < 16 || height < 16) return null
    const img = await win.webContents.capturePage({ x, y, width, height })
    return img.isEmpty() ? null : new Uint8Array(img.toPNG())
  })
  handle(CHANNELS.saveMapImage, async (png, name) => {
    const isPng = png instanceof Uint8Array && png.byteLength > 64 && png.byteLength <= 60_000_000 && png[0] === 0x89 && png[1] === 0x50 && png[2] === 0x4e && png[3] === 0x47
    if (!win || !isPng) return { ok: false, error: 'That is not a picture.' }
    const base = (typeof name === 'string' ? name : '').replace(/\.png$/i, '').replace(/[^A-Za-z0-9 ._-]+/g, '-').replace(/^[-. ]+/, '').slice(0, 80) || 'map'
    let folder: string
    try {
      folder = app.getPath('pictures')
    } catch {
      folder = app.getPath('documents')
    }
    const r = await dialog.showSaveDialog(win, { title: 'Save the picture', defaultPath: join(folder, `${base}.png`), filters: [{ name: 'PNG picture', extensions: ['png'] }] })
    if (r.canceled || !r.filePath) return { ok: false }
    try {
      await writeFile(r.filePath, png)
      return { ok: true, name: basename(r.filePath) }
    } catch (err) {
      return { ok: false, error: `Could not save it: ${err instanceof Error ? err.message : String(err)}` }
    }
  })
  handle(CHANNELS.saveCsv, async (text, name) => {
    if (!win || typeof text !== 'string' || text.length > 20_000_000) return { ok: false, error: 'Nothing to save.' }
    const base = (typeof name === 'string' ? name : '').replace(/\.csv$/i, '').replace(/[^A-Za-z0-9 ._-]+/g, '-').replace(/^[-. ]+/, '').slice(0, 80) || 'records'
    const r = await dialog.showSaveDialog(win, { title: 'Save your raid records', defaultPath: join(app.getPath('documents'), `${base}.csv`), filters: [{ name: 'Spreadsheet (CSV)', extensions: ['csv'] }] })
    if (r.canceled || !r.filePath) return { ok: false }
    try {
      // A byte-order mark so Excel reads the names (accents, dashes) right.
      await writeFile(r.filePath, `\ufeff${text}`, 'utf8')
      return { ok: true, name: basename(r.filePath) }
    } catch (err) {
      return { ok: false, error: `Could not save it: ${err instanceof Error ? err.message : String(err)}` }
    }
  })
  handle(CHANNELS.openOverheadPage, async (id, mapId) => {
    const page = overheadPage(await resolveProfile(id), mapId)
    if (!page) return false
    await shell.openExternal(page.url.toString())
    return true
  })
  handle(CHANNELS.saveScreens, async (catalog) => {
    const ok = await storage.saveScreens(catalog)
    if (ok) promptCache.clear()
    return ok
  })
  handle(CHANNELS.knowledgeStatus, async (id) => knowledgeStatus(id))
  handle(CHANNELS.buildKnowledge, async (req) => {
    const r = req as { profileId?: unknown; focus?: unknown } | null
    const profile = await resolveProfile(r?.profileId)
    if (!profile) throw new Error('Unknown pack.')
    if (building.has(profile.id)) return knowledgeStatus(profile.id)
    building.set(profile.id, { stage: 'Starting', error: null })
    void cloud
      .buildKnowledge(profile, typeof r?.focus === 'string' ? r.focus.slice(0, 300) : '', (stage) => building.set(profile.id, { stage, error: null }))
      .then(async (result) => {
        if (result.ok) {
          await storage.saveKnowledge(result.knowledge)
          promptCache.clear()
          building.delete(profile.id)
          lastBuildCost.set(profile.id, result.costUsd)
        } else building.set(profile.id, { stage: 'Failed', error: result.error })
      })
      .catch((e: unknown) => building.set(profile.id, { stage: 'Failed', error: e instanceof Error ? e.message : String(e) }))
    return knowledgeStatus(profile.id)
  })
  handle(CHANNELS.deleteKnowledge, async (id) => {
    await storage.deleteKnowledge(id)
    promptCache.clear()
    return knowledgeStatus(id)
  })
  handle(CHANNELS.research, async (req) => {
    const r = req as { profileId?: unknown; gameTitle?: unknown; focus?: unknown } | null
    if (!isProfileId(r?.profileId) || typeof r.gameTitle !== 'string' || !r.gameTitle.trim()) return { ok: false, error: 'Invalid request.', fatal: true }
    const result = await cloud.research(r.gameTitle.slice(0, 120), typeof r.focus === 'string' ? r.focus.slice(0, 300) : '')
    if (result.ok) await storage.saveResearch(r.profileId, result.brief)
    return result
  })
  handle(CHANNELS.loadResearch, (id) => storage.loadResearch(id))
  handle(CHANNELS.deleteResearch, (id) => storage.deleteResearch(id))

  // --- Voice input (opt-in, local recognition) -------------------------------------------------
  handle(CHANNELS.voiceStatus, () => modelStatus)
  handle(CHANNELS.installVoiceModel, async () => {
    if (!settings?.voiceInput) return { ...modelStatus, error: 'Turn on voice input first.' }
    if (modelStatus.installing || (modelStatus.installed && modelStatus.vad)) return modelStatus
    modelStatus = { ...modelStatus, installing: true, progress: 0, error: null }
    const root = app.getPath('userData')
    const key = asrKey()
    // The recognition model (if missing) and the small voice detector that keeps game sound out.
    void (modelStatus.installed ? Promise.resolve() : installModel(root, ASR_MODELS[key], (p) => (modelStatus = { ...modelStatus, progress: p })))
      .then(() => (modelStatus.vad ? undefined : installVad(root)))
      .then(async () => {
        if (asrKey() !== key) return
        recognizer?.close()
        recognizer = null
        modelStatus = { ...modelStatus, installed: true, vad: await isVadInstalled(root), installing: false, progress: 1 }
        warmVoice()
      })
      .catch((e: unknown) => (modelStatus = { ...modelStatus, installing: false, error: e instanceof Error ? e.message : String(e) }))
    return modelStatus
  })
  handle(CHANNELS.removeVoiceModel, async () => {
    recognizer?.close()
    recognizer = null
    await removeModel(app.getPath('userData'), ASR_MODELS[asrKey()])
    modelStatus = { ...modelStatus, installed: false, progress: 0 }
    return modelStatus
  })
  handle(CHANNELS.transcribe, async (pcm, verify) => {
    if (!settings?.voiceInput) throw new Error('Voice input is off.')
    if (!modelStatus.installed) throw new Error('The speech model is not installed.')
    if (!(pcm instanceof Float32Array) || pcm.length === 0 || pcm.length > SAMPLE_RATE * MAX_SECONDS) throw new Error('Invalid audio.')
    recognizer ??= newRecognizer()
    return recognizer.transcribe(pcm, verify === true)
  })

  // --- Neural voices (local text-to-speech) ----------------------------------------------------
  const ttsStatus = (): TtsStatus => ({ available: true, models: { ...ttsModels }, realTimeFactor: { ...ttsRtf } })
  const isTtsKey = (k: unknown): k is TtsModelKey => k === 'jenny' || k === 'kokoro'
  handle(CHANNELS.ttsStatus, () => ttsStatus())
  handle(CHANNELS.installTts, async (key) => {
    if (!isTtsKey(key)) throw new Error('Unknown voice model')
    const m = ttsModels[key]
    if (m.installing || m.installed) return ttsStatus()
    ttsModels[key] = { ...m, installing: true, progress: 0, error: null }
    void installModel(app.getPath('userData'), TTS_MODELS[key], (p) => (ttsModels[key] = { ...ttsModels[key], progress: p }))
      .then(() => (ttsModels[key] = { ...ttsModels[key], installed: true, installing: false, progress: 1 }))
      .catch((e: unknown) => (ttsModels[key] = { ...ttsModels[key], installing: false, error: e instanceof Error ? e.message : String(e) }))
    return ttsStatus()
  })
  handle(CHANNELS.removeTts, async (key) => {
    if (!isTtsKey(key)) throw new Error('Unknown voice model')
    tts?.close()
    tts = null
    await removeModel(app.getPath('userData'), TTS_MODELS[key])
    ttsModels[key] = { ...ttsModels[key], installed: false, progress: 0 }
    delete ttsRtf[key]
    return ttsStatus()
  })
  handle(CHANNELS.synthesize, async (req) => {
    const r = req as { voice?: unknown; text?: unknown; speed?: unknown } | null
    const voice = NEURAL_VOICES.find((v) => v.id === r?.voice)
    if (!voice) throw new Error('Unknown voice')
    if (!ttsModels[voice.model].installed) throw new Error('That voice is not installed.')
    const text = typeof r?.text === 'string' ? r.text.trim().slice(0, MAX_SYNTH_CHARS) : ''
    if (!text) throw new Error('Nothing to say.')
    const speed = typeof r?.speed === 'number' && Number.isFinite(r.speed) ? Math.min(2, Math.max(0.5, r.speed)) : 1
    tts ??= new TtsThread(app.getPath('userData'))
    const { result, ms } = await tts.synthesize(voice.model, text, voice.sid, speed)
    const seconds = result.samples.length / result.sampleRate
    if (seconds > 0.5) {
      const rtf = ms / 1000 / seconds
      ttsRtf[voice.model] = ttsRtf[voice.model] === undefined ? rtf : ttsRtf[voice.model]! * 0.7 + rtf * 0.3
    }
    return result
  })
}

// The app tests (e2e/) run with their own, empty data folder so they never touch the player's.
if (process.env.SIGHTLINE_USER_DATA) app.setPath('userData', process.env.SIGHTLINE_USER_DATA)

// Sightline draws without the graphics card: running beside a full-screen game, Chromium's GPU process shares the
// card with it, and players saw the game freeze or crash with the app open. To use the card again, put
// {"gpu": true} in graphics.json in the app's data folder.
if (!gpuWanted()) app.disableHardwareAcceleration()

function gpuWanted(): boolean {
  try {
    const v: unknown = JSON.parse(readFileSync(join(app.getPath('userData'), 'graphics.json'), 'utf8'))
    return typeof v === 'object' && v !== null && (v as { gpu?: unknown }).gpu === true
  } catch {
    return false
  }
}

if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  app.on('second-instance', () => {
    // Opened again while running: bring this window back, shown even if it never was.
    if (!win || win.isDestroyed()) return
    if (win.isMinimized()) win.restore()
    win.show()
    win.focus()
  })

  // No webviews or extra windows, whatever a page tries.
  app.on('web-contents-created', (_e, contents) => {
    contents.on('will-attach-webview', (e) => e.preventDefault())
  })

  void app.whenReady().then(async () => {
    const root = app.getPath('userData')
    const cipher = osCipher()
    storage = new Storage(root, cipher)
    await storage.init()
    settings = await storage.loadSettings()
    cloudSettings = await storage.loadCloud()
    keys = new KeyStore(join(root, 'secret.bin'), cipher)
    await keys.load()
    openaiKeys = new KeyStore(join(root, 'secret-openai.bin'), cipher, OPENAI_KEY_SHAPE, 'That does not look like an OpenAI API key (sk-…).')
    await openaiKeys.load()
    usage = await storage.loadUsage()
    cloud = new CloudService(() => keys.get(), () => cloudSettings, undefined, {
      onCall: (call) => {
        recordCall(usage, call)
        saveUsageSoon()
      },
      monthSpend: () => summarizeUsage(usage, new Date()).thisMonth.usd,
      openaiKey: () => openaiKeys.get(),
      // Tests only: a stand-in for OpenAI on this computer (anything else is ignored by the service).
      ...(process.env.SIGHTLINE_OPENAI_BASE ? { openaiBase: process.env.SIGHTLINE_OPENAI_BASE } : {}),
    })
    // The parts a PC can lack (a port in use, a folder it cannot read) are logged and skipped: the window opens
    // without them.
    try {
      gsi = new GsiServer(root, (body) => win?.webContents.send(CHANNELS.gameState, body))
      await gsi.init()
    } catch (err) {
      logProblem('CS2 game state', err)
    }
    await refreshModelStatus().catch((err: unknown) => logProblem('Voice models', err))
    for (const key of ['jenny', 'kokoro'] as const) ttsModels[key] = { ...ttsModels[key], installed: await isInstalled(root, TTS_MODELS[key]).catch(() => false) }

    if (!DEV_URL) Menu.setApplicationMenu(null)
    hardenSession()
    registerIpc()
    createWindow()

    // Global keys, so the player never has to alt-tab out of a game.
    try {
      registerShortcuts(settings.hotkeys)
      warmVoice()
    } catch (err) {
      logProblem('Keys or voice', err)
    }
  }).catch(startupFailed)

  app.on('will-quit', () => {
    // Should closing hang (a voice engine, say), leave anyway after a few seconds: a copy left running unseen
    // would stop the next one from opening.
    setTimeout(() => app.exit(0), 5000).unref()
    secondScreen?.stop()
    claudeLink?.stop()
    // The last few seconds of usage, not yet written.
    if (usageTimer) {
      clearTimeout(usageTimer)
      usageTimer = null
      void storage.saveUsage(usage).catch(() => undefined)
    }
    globalShortcut.unregisterAll()
    void gsi?.stop()
    recognizer?.close()
    tts?.close()
  })
  app.on('window-all-closed', () => app.quit())
}

/** The companion conversation from the renderer: only text, tool calls and tool results, bounded in size. */
function sanitizeCompanion(raw: unknown): CompanionMessage[] | null {
  if (!Array.isArray(raw) || raw.length === 0 || raw.length > 40) return null
  const out: CompanionMessage[] = []
  for (const m of raw) {
    if (!m || typeof m !== 'object') return null
    const { role, content } = m as { role?: unknown; content?: unknown }
    if (role !== 'user' && role !== 'assistant') return null
    if (typeof content === 'string') {
      if (!content.trim() || content.length > 4000) return null
      out.push({ role, content })
      continue
    }
    if (!Array.isArray(content) || content.length === 0 || content.length > 24) return null
    const blocks: CompanionBlock[] = []
    for (const b of content) {
      const o = b as Record<string, unknown>
      if (o?.type === 'text' && typeof o.text === 'string' && o.text.length <= 4000) blocks.push({ type: 'text', text: o.text })
      else if (o?.type === 'tool_use' && typeof o.id === 'string' && typeof o.name === 'string' && o.input && typeof o.input === 'object' && JSON.stringify(o.input).length <= 2000) blocks.push({ type: 'tool_use', id: o.id.slice(0, 100), name: o.name.slice(0, 64), input: o.input as Record<string, unknown> })
      else if (o?.type === 'tool_result' && typeof o.tool_use_id === 'string' && typeof o.content === 'string' && o.content.length <= 8000) blocks.push({ type: 'tool_result', tool_use_id: o.tool_use_id.slice(0, 100), content: o.content })
      else return null
    }
    out.push({ role, content: blocks })
  }
  return out
}
