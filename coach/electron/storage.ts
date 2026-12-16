// On-disk storage for the Electron shell. Everything written here is small,
// structured JSON. No frames, thumbnails, audio, OCR text or transcripts are
// ever written.
//
//   settings.json            coach settings (not personal)
//   cloud.json               cloud on/off, models, spend cap (not personal)
//   secret.bin               API key, OS-encrypted (see cloud/keystore.ts)
//   tendencies/<pack>.json   opt-in pattern counts            ┐ player data:
//   history/<pack>.json      opt-in match records             │ encrypted with
//   notes/<pack>.json        opt-in notes and goals           │ safeStorage when available
//   aoe4world/<pack>.json    opt-in: the player's AoE4World games and their facts
//   practice/<pack>.json     opt-in: the practice plan
//   builds/<pack>.json       saved build orders (made by the player) ┘
//   research/<pack>.json     cited research briefs (public web content)
//   knowledge/<pack>.kb.gz   game knowledge base built by research (gzip JSON; public web content)
//   knowledge/<pack>.screens.json  screens learned from the player's screen: 64-bit
//                            fingerprints + names (no images); deleted with player data
//   knowledge/<pack>.hud.json  the shapes of the HUD's digits on the player's screen (12×12
//                            grey levels per character, no images); deleted with player data
//   knowledge/<pack>.maps/<map>.json.gz  maps stitched from the player's minimap (the
//                            minimap's picture of the map, callouts and heights; no
//                            frames); deleted with player data
//   knowledge/<pack>.official/<map>.png  official overhead map images the player imported (.webp: a HUNGER map picture from the atlas's tiles)
//                            or downloaded (the game's published tactical maps; public
//                            content, never bundled); removed per map
//
// Inputs come from the renderer and are re-validated here.

import { mkdir, readFile, readdir, rename, rm, stat, writeFile } from 'node:fs/promises'
import { join } from 'node:path'
import { isMatchRecord, type MatchRecord } from '../src/core/analyses/matchRecorder.ts'
import { deletePattern, migrateSnapshot, setVerdict, type PatternSnapshot, type PatternVerdict } from '../src/core/patterns.ts'
import { DEFAULT_SETTINGS, sanitizeSettings, type CoachSettings } from '../src/core/settings.ts'
import { MODELS } from '../src/core/vision/cost.ts'
import { cleanLedger, type UsageLedger } from '../src/core/usage.ts'
import { isScreenCatalog, type ScreenCatalog } from '../src/core/vision/screens.ts'
import { isGlyphBookData, type GlyphBookData } from '../src/core/hud/glyphs.ts'
import { isAoe4History } from '../src/core/aoe4/history.ts'
import { isBuildLibrary } from '../src/core/aoe4/buildOrder.ts'
import { isPracticePlan } from '../src/core/analyses/practice.ts'
import { isMarkBook } from '../src/core/dayz/markBook.ts'
import { isPinBook } from '../src/core/pinBook.ts'
import { isStashBook } from '../src/core/hunger/stashBook.ts'
import { isAtlasBook } from '../src/core/hunger/atlas.ts'
import { isExpeditionBook } from '../src/core/hunger/expeditionBook.ts'
import { isQuizBook } from '../src/core/hunger/quizBook.ts'
import { isSceneBook } from '../src/core/hunger/scenePrint.ts'
import { isTrainBook } from '../src/core/hunger/trainBook.ts'
import { isSoundBook } from '../src/core/sound/soundBook.ts'
import { cleanMosaic, type StoredMosaic } from '../src/core/map/minimap.ts'
import { isKnowledgeBase, type KnowledgeBase } from '../src/core/knowledge/base.ts'
import { gunzipSync, gzipSync } from 'node:zlib'
import type { Cipher } from './cloud/keystore.ts'
import { DEFAULT_CLOUD, localAiUrl, type AiProvider, type CloudSettings, type ResearchBrief } from '../shared/cloud.ts'

/** A stitched map, as JSON, at most this long (a large map is about 1 MB). */
const MAX_MOSAIC_CHARS = 6_000_000
/** An official overhead map image (a 2048 px tactical map is 2–6 MB as PNG). */
const MAX_OVERHEAD_BYTES = 30 * 1024 * 1024
const MAP_ID = /^[a-z0-9][a-z0-9-]{0,47}$/
const PNG_SIGNATURE = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]
const isPng = (b: Uint8Array) => b.byteLength > 64 && PNG_SIGNATURE.every((v, i) => b[i] === v)
/** RIFF....WEBP */
const isWebp = (b: Uint8Array) => b.byteLength > 64 && b[0] === 0x52 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x46 && b[8] === 0x57 && b[9] === 0x45 && b[10] === 0x42 && b[11] === 0x50
/** A kept map picture is a PNG, or a WebP (kept smaller); never both for one map. */
const OVERHEAD_EXTS = ['png', 'webp'] as const
const PROFILE_ID = /^[a-z0-9][a-z0-9_-]{0,63}$/
const MAX_PROFILE_BYTES = 512 * 1024
const MAX_PROFILES = 50
const MAX_MATCHES = 200
const MAX_NOTES_CHARS = 4000

export interface PlayerNotes {
  readonly goals: string
  readonly notes: string
  readonly updatedAt: string
}

/** Folders of player data: deleted with "Forget", included in the export. */
const PLAYER_DIRS = ['tendencies', 'history', 'notes', 'aoe4world', 'practice', 'builds', 'marks', 'pins', 'stash', 'atlas', 'expeditions', 'quiz', 'scenes', 'train', 'sounds'] as const

type DocKind = 'aoe4world' | 'practice' | 'builds' | 'marks' | 'pins' | 'stash' | 'atlas' | 'expeditions' | 'quiz' | 'scenes' | 'train' | 'sounds'
const DOC_CHECK: Record<DocKind, (v: unknown) => boolean> = { aoe4world: isAoe4History, practice: isPracticePlan, builds: isBuildLibrary, marks: isMarkBook, pins: isPinBook, stash: isStashBook, atlas: isAtlasBook, expeditions: isExpeditionBook, quiz: isQuizBook, scenes: isSceneBook, train: isTrainBook, sounds: isSoundBook }
const isDocKind = (v: unknown): v is DocKind => v === 'aoe4world' || v === 'practice' || v === 'builds' || v === 'marks' || v === 'pins' || v === 'stash' || v === 'atlas' || v === 'expeditions' || v === 'quiz' || v === 'scenes' || v === 'train' || v === 'sounds'

export class Storage {
  readonly root: string
  readonly profilesDir: string
  private readonly cipher: Cipher | null

  constructor(root: string, cipher: Cipher | null = null) {
    this.root = root
    this.profilesDir = join(root, 'profiles')
    this.cipher = cipher?.available ? cipher : null
  }

  get encrypted(): boolean {
    return this.cipher !== null
  }

  async init(): Promise<void> {
    for (const d of ['profiles', 'tendencies', 'history', 'notes', 'research', 'knowledge']) await mkdir(join(this.root, d), { recursive: true })
  }

  // --- Settings ------------------------------------------------------------------------

  async loadSettings(): Promise<CoachSettings> {
    return sanitizeSettings(await this.readJson(join(this.root, 'settings.json')), DEFAULT_SETTINGS)
  }

  async saveSettings(input: unknown): Promise<CoachSettings> {
    const clean = sanitizeSettings(input, await this.loadSettings())
    await this.writeJson(join(this.root, 'settings.json'), clean)
    return clean
  }

  async loadCloud(): Promise<CloudSettings> {
    return sanitizeCloud(await this.readJson(join(this.root, 'cloud.json')), DEFAULT_CLOUD)
  }

  async saveCloud(input: unknown): Promise<CloudSettings> {
    const clean = sanitizeCloud(input, await this.loadCloud())
    await this.writeJson(join(this.root, 'cloud.json'), clean)
    return clean
  }

  // --- Usage (numbers only: tokens and estimated USD per day, feature, model, game) ----------------

  async loadUsage(): Promise<UsageLedger> {
    return cleanLedger(await this.readJson(join(this.root, 'usage.json')))
  }

  async saveUsage(ledger: UsageLedger): Promise<void> {
    await this.writeJson(join(this.root, 'usage.json'), ledger)
  }

  // --- Long-term memory (opt-in) -----------------------------------------------------------

  async loadTendencies(profileId: unknown): Promise<PatternSnapshot | null> {
    if (!isProfileId(profileId)) return null
    const v = migrateSnapshot(await this.readPrivate(this.path('tendencies', profileId)))
    return v && v.profileId === profileId ? v : null
  }

  /** Refuses (returns false) unless the player has opted in to long-term memory. */
  async saveTendencies(snapshot: unknown): Promise<boolean> {
    if (!(await this.optedIn())) return false
    const s = migrateSnapshot(snapshot)
    if (!s || !isProfileId(s.profileId)) return false
    await this.writePrivate(this.path('tendencies', s.profileId), s)
    return true
  }

  async setPatternVerdict(profileId: unknown, episodeId: unknown, verdict: unknown): Promise<PatternSnapshot | null> {
    const s = await this.loadTendencies(profileId)
    if (!s || typeof episodeId !== 'string' || episodeId.length > 64) return s
    const v: PatternVerdict | null = verdict === 'dismissed' || verdict === 'disputed' ? verdict : null
    const next = setVerdict(s, episodeId, v, new Date())
    await this.writePrivate(this.path('tendencies', s.profileId), next)
    return next
  }

  async deletePattern(profileId: unknown, episodeId: unknown): Promise<PatternSnapshot | null> {
    const s = await this.loadTendencies(profileId)
    if (!s || typeof episodeId !== 'string' || episodeId.length > 64) return s
    const next = deletePattern(s, episodeId, new Date())
    await this.writePrivate(this.path('tendencies', s.profileId), next)
    return next
  }

  async loadMatches(profileId: unknown): Promise<MatchRecord[]> {
    if (!isProfileId(profileId)) return []
    const v = await this.readPrivate(this.path('history', profileId))
    return Array.isArray(v) ? v.filter(isMatchRecord).filter((m) => m.gameProfileId === profileId) : []
  }

  async saveMatch(record: unknown): Promise<boolean> {
    if (!(await this.optedIn()) || !isMatchRecord(record) || !isProfileId(record.gameProfileId)) return false
    const list = (await this.loadMatches(record.gameProfileId)).filter((m) => m.id !== record.id)
    list.push(record)
    await this.writePrivate(this.path('history', record.gameProfileId), list.slice(-MAX_MATCHES))
    return true
  }

  async deleteMatch(profileId: unknown, id: unknown): Promise<void> {
    if (!isProfileId(profileId)) return
    const list = (await this.loadMatches(profileId)).filter((m) => typeof id === 'string' && m.id !== id)
    await this.writePrivate(this.path('history', profileId), list)
  }

  async loadNotes(profileId: unknown): Promise<PlayerNotes | null> {
    if (!isProfileId(profileId)) return null
    const v = (await this.readPrivate(this.path('notes', profileId))) as Partial<PlayerNotes> | null
    return v && typeof v.goals === 'string' && typeof v.notes === 'string' ? { goals: v.goals, notes: v.notes, updatedAt: String(v.updatedAt ?? '') } : null
  }

  async saveNotes(profileId: unknown, notes: unknown): Promise<boolean> {
    if (!isProfileId(profileId) || !(await this.optedIn())) return false
    const n = notes as Partial<PlayerNotes> | null
    if (!n || typeof n.goals !== 'string' || typeof n.notes !== 'string') return false
    await this.writePrivate(this.path('notes', profileId), {
      goals: n.goals.slice(0, MAX_NOTES_CHARS),
      notes: n.notes.slice(0, MAX_NOTES_CHARS),
      updatedAt: new Date().toISOString(),
    })
    return true
  }

  // --- Player documents: AoE4World history, practice plan, build orders ----------------------

  async loadDoc(kind: unknown, profileId: unknown): Promise<unknown> {
    if (!isDocKind(kind) || !isProfileId(profileId)) return null
    const v = await this.readPrivate(this.path(kind, profileId))
    return DOC_CHECK[kind](v) ? v : null
  }

  /** The AoE4World history, the practice plan and the HUNGER expedition log are kept only with "Remember my games" on; build orders, map marks, pins, the stash, the map quiz and what the player taught the app (learnt views as numbers, map notes, sound tuning and the clips they saved) whenever the player saves them (the player made them). */
  async saveDoc(kind: unknown, profileId: unknown, doc: unknown): Promise<boolean> {
    if (!isDocKind(kind) || !isProfileId(profileId) || !DOC_CHECK[kind](doc)) return false
    // Build orders and map marks are kept whenever the player saves them.
    if (kind !== 'builds' && kind !== 'marks' && kind !== 'pins' && kind !== 'stash' && kind !== 'atlas' && kind !== 'quiz' && kind !== 'scenes' && kind !== 'train' && kind !== 'sounds' && !(await this.optedIn())) return false
    if (JSON.stringify(doc).length > 4_000_000) return false
    await mkdir(join(this.root, kind), { recursive: true })
    await this.writePrivate(this.path(kind, profileId), doc)
    return true
  }

  /** Delete long-term player data for one pack, or for every pack when null. */
  async forgetPlayerData(profileId: unknown): Promise<void> {
    if (profileId === null) {
      for (const name of await readdir(join(this.root, 'knowledge')).catch(() => [] as string[])) {
        if (name.endsWith('.screens.json') || name.endsWith('.hud.json') || name.endsWith('.maps')) await rm(join(this.root, 'knowledge', name), { recursive: true, force: true })
      }
    } else if (isProfileId(profileId)) {
      await rm(this.screensPath(profileId), { force: true })
      await rm(this.hudPath(profileId), { force: true })
      await rm(this.mapsDir(profileId), { recursive: true, force: true })
    }
    for (const dir of PLAYER_DIRS) {
      if (profileId === null) {
        await rm(join(this.root, dir), { recursive: true, force: true })
        await mkdir(join(this.root, dir), { recursive: true })
      } else if (isProfileId(profileId)) {
        await rm(this.path(dir, profileId), { force: true })
      }
    }
  }

  /** Every piece of stored player data, decrypted, as one JSON document (for the player to keep). */
  async exportPlayerData(): Promise<string> {
    const out: Record<string, unknown> = { exportedAt: new Date().toISOString(), encryptedAtRest: this.encrypted }
    for (const dir of PLAYER_DIRS) {
      const entries: Record<string, unknown> = {}
      for (const name of await readdir(join(this.root, dir)).catch(() => [] as string[])) {
        if (!name.endsWith('.json')) continue
        entries[name.slice(0, -5)] = await this.readPrivate(join(this.root, dir, name))
      }
      out[dir] = entries
    }
    return JSON.stringify(out, null, 2)
  }

  // --- Research briefs (public web content, cited) -------------------------------------------

  async loadResearch(profileId: unknown): Promise<ResearchBrief | null> {
    if (!isProfileId(profileId)) return null
    const v = (await this.readJson(this.path('research', profileId))) as Partial<ResearchBrief> | null
    return v && typeof v.text === 'string' && Array.isArray(v.sources) ? (v as ResearchBrief) : null
  }

  async saveResearch(profileId: unknown, brief: ResearchBrief): Promise<void> {
    if (!isProfileId(profileId)) return
    await this.writeJson(this.path('research', profileId), brief)
  }

  async deleteResearch(profileId: unknown): Promise<void> {
    if (isProfileId(profileId)) await rm(this.path('research', profileId), { force: true })
  }

  // --- Game knowledge: learned screens and the researched knowledge base ---------------------

  async loadScreens(profileId: unknown): Promise<ScreenCatalog | null> {
    if (!isProfileId(profileId)) return null
    const v = await this.readJson(this.screensPath(profileId))
    return isScreenCatalog(v) && v.packId === profileId ? v : null
  }

  async saveScreens(catalog: unknown): Promise<boolean> {
    if (!isScreenCatalog(catalog) || !isProfileId(catalog.packId)) return false
    // Compact on disk: one line, no indentation (≈200 bytes per screen).
    const path = this.screensPath(catalog.packId)
    const tmp = `${path}.${process.pid}.tmp`
    await writeFile(tmp, JSON.stringify(catalog), 'utf8')
    await rename(tmp, path)
    return true
  }

  async loadHudBook(profileId: unknown): Promise<GlyphBookData | null> {
    if (!isProfileId(profileId)) return null
    const v = await this.readJson(this.hudPath(profileId))
    return isGlyphBookData(v) ? v : null
  }

  async saveHudBook(profileId: unknown, book: unknown): Promise<boolean> {
    if (!isProfileId(profileId) || !isGlyphBookData(book)) return false
    await mkdir(join(this.root, 'knowledge'), { recursive: true })
    const path = this.hudPath(profileId)
    const tmp = `${path}.${process.pid}.tmp`
    await writeFile(tmp, JSON.stringify(book), 'utf8')
    await rename(tmp, path)
    return true
  }

  async loadKnowledge(profileId: unknown): Promise<KnowledgeBase | null> {
    if (!isProfileId(profileId)) return null
    try {
      const v = JSON.parse(gunzipSync(await readFile(this.knowledgePath(profileId))).toString('utf8'))
      return isKnowledgeBase(v) && v.packId === profileId ? v : null
    } catch {
      return null
    }
  }

  /** Stored gzip-compressed: a large knowledge base shrinks to a fraction of its size. */
  async saveKnowledge(kb: KnowledgeBase): Promise<void> {
    if (!isKnowledgeBase(kb) || !isProfileId(kb.packId)) throw new Error('Invalid knowledge base')
    const path = this.knowledgePath(kb.packId)
    const tmp = `${path}.${process.pid}.tmp`
    await writeFile(tmp, gzipSync(Buffer.from(JSON.stringify(kb), 'utf8'), { level: 9 }))
    await rename(tmp, path)
  }

  async deleteKnowledge(profileId: unknown): Promise<void> {
    if (isProfileId(profileId)) await rm(this.knowledgePath(profileId), { force: true })
  }

  async knowledgeBytes(profileId: unknown): Promise<number> {
    if (!isProfileId(profileId)) return 0
    return (await stat(this.knowledgePath(profileId)).catch(() => null))?.size ?? 0
  }

  // --- Maps stitched from the minimap ---------------------------------------------------

  async loadMosaics(profileId: unknown): Promise<StoredMosaic[]> {
    if (!isProfileId(profileId)) return []
    const out: StoredMosaic[] = []
    for (const name of (await readdir(this.mapsDir(profileId)).catch(() => [] as string[])).slice(0, 80)) {
      if (!name.endsWith('.json.gz')) continue
      try {
        const m = cleanMosaic(JSON.parse(gunzipSync(await readFile(join(this.mapsDir(profileId), name))).toString('utf8')))
        if (m) out.push(m)
      } catch {
        // A damaged file is skipped.
      }
    }
    return out
  }

  async saveMosaic(profileId: unknown, input: unknown): Promise<boolean> {
    const m = cleanMosaic(input)
    if (!isProfileId(profileId) || !m || !m.map.trim()) return false
    const json = JSON.stringify(m)
    if (json.length > MAX_MOSAIC_CHARS) return false
    await mkdir(this.mapsDir(profileId), { recursive: true })
    const path = this.mosaicPath(profileId, m.map)
    const tmp = `${path}.${process.pid}.tmp`
    await writeFile(tmp, gzipSync(Buffer.from(json, 'utf8'), { level: 6 }))
    await rename(tmp, path)
    return true
  }

  async deleteMosaic(profileId: unknown, map: unknown): Promise<void> {
    if (isProfileId(profileId) && typeof map === 'string' && map.trim()) await rm(this.mosaicPath(profileId, map), { force: true })
  }

  // --- Official overhead maps (images the player imported or downloaded) -----------------

  async listOverheads(profileId: unknown): Promise<{ mapId: string; bytes: number; savedAt: string }[]> {
    if (!isProfileId(profileId)) return []
    const out: { mapId: string; bytes: number; savedAt: string }[] = []
    for (const name of (await readdir(this.officialDir(profileId)).catch(() => [] as string[])).slice(0, 120)) {
      const ext = OVERHEAD_EXTS.find((e) => name.endsWith(`.${e}`))
      const mapId = ext ? name.slice(0, -(ext.length + 1)) : ''
      if (!MAP_ID.test(mapId) || out.some((o) => o.mapId === mapId)) continue
      const st = await stat(join(this.officialDir(profileId), name)).catch(() => null)
      if (st?.isFile()) out.push({ mapId, bytes: st.size, savedAt: st.mtime.toISOString() })
    }
    return out
  }

  async loadOverhead(profileId: unknown, mapId: unknown): Promise<Uint8Array | null> {
    if (!isProfileId(profileId) || typeof mapId !== 'string' || !MAP_ID.test(mapId)) return null
    for (const ext of OVERHEAD_EXTS) {
      const buf = await readFile(join(this.officialDir(profileId), `${mapId}.${ext}`)).catch(() => null)
      if (buf && (ext === 'png' ? isPng(buf) : isWebp(buf))) return new Uint8Array(buf)
    }
    return null
  }

  /** Keeps a map picture (PNG or WebP), in place of any other kept for that map. */
  async saveOverhead(profileId: unknown, mapId: unknown, image: unknown): Promise<boolean> {
    if (!isProfileId(profileId) || typeof mapId !== 'string' || !MAP_ID.test(mapId) || !(image instanceof Uint8Array)) return false
    const ext = isPng(image) ? 'png' : isWebp(image) ? 'webp' : null
    if (image.byteLength > MAX_OVERHEAD_BYTES || !ext) return false
    await mkdir(this.officialDir(profileId), { recursive: true })
    const path = join(this.officialDir(profileId), `${mapId}.${ext}`)
    const tmp = `${path}.${process.pid}.tmp`
    await writeFile(tmp, image)
    await rename(tmp, path)
    for (const other of OVERHEAD_EXTS) if (other !== ext) await rm(join(this.officialDir(profileId), `${mapId}.${other}`), { force: true })
    return true
  }

  async deleteOverhead(profileId: unknown, mapId: unknown): Promise<void> {
    if (isProfileId(profileId) && typeof mapId === 'string' && MAP_ID.test(mapId)) for (const ext of OVERHEAD_EXTS) await rm(join(this.officialDir(profileId), `${mapId}.${ext}`), { force: true })
  }

  private officialDir(profileId: string): string {
    return join(this.root, 'knowledge', `${profileId}.official`)
  }

  private mapsDir(profileId: string): string {
    return join(this.root, 'knowledge', `${profileId}.maps`)
  }

  /** One file per map, named from the map's name (letters and digits only). */
  private mosaicPath(profileId: string, map: string): string {
    const slug = map.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 60) || 'map'
    return join(this.mapsDir(profileId), `${slug}.json.gz`)
  }

  private hudPath(profileId: string): string {
    return join(this.root, 'knowledge', `${profileId}.hud.json`)
  }

  private screensPath(profileId: string): string {
    return join(this.root, 'knowledge', `${profileId}.screens.json`)
  }

  private knowledgePath(profileId: string): string {
    return join(this.root, 'knowledge', `${profileId}.kb.gz`)
  }

  // --- User packs --------------------------------------------------------------------------

  /** Raw JSON of user-installed packs (validated before use). */
  async listUserProfiles(): Promise<unknown[]> {
    const names = (await readdir(this.profilesDir).catch(() => [] as string[])).filter((n) => n.endsWith('.json')).slice(0, MAX_PROFILES)
    const out: unknown[] = []
    for (const name of names) {
      const path = join(this.profilesDir, name)
      const info = await stat(path).catch(() => null)
      if (!info?.isFile() || info.size > MAX_PROFILE_BYTES) continue
      const v = await this.readJson(path)
      if (v !== null) out.push(v)
    }
    return out
  }

  // --- Internals -------------------------------------------------------------------------------

  private async optedIn(): Promise<boolean> {
    return (await this.loadSettings()).saveTendencies
  }

  private path(dir: string, profileId: string): string {
    return join(this.root, dir, `${profileId}.json`)
  }

  private async readJson(path: string): Promise<unknown> {
    try {
      return JSON.parse(await readFile(path, 'utf8'))
    } catch {
      return null
    }
  }

  /** Reads both encrypted envelopes and (older or unencrypted) plain JSON. */
  private async readPrivate(path: string): Promise<unknown> {
    const v = (await this.readJson(path)) as { enc?: unknown; data?: unknown } | null
    if (v && v.enc === 'safeStorage' && typeof v.data === 'string') {
      if (!this.cipher) return null // encrypted by an OS key we cannot use here
      try {
        return JSON.parse(this.cipher.decrypt(Buffer.from(v.data, 'base64')))
      } catch {
        return null
      }
    }
    return v
  }

  private async writePrivate(path: string, value: unknown): Promise<void> {
    if (!this.cipher) return this.writeJson(path, value)
    await this.writeJson(path, { enc: 'safeStorage', data: this.cipher.encrypt(JSON.stringify(value)).toString('base64') })
  }

  /** Write-then-rename, so a crash never leaves a half-written file. */
  private async writeJson(path: string, value: unknown): Promise<void> {
    const tmp = `${path}.${process.pid}.tmp`
    await writeFile(tmp, JSON.stringify(value, null, 2), 'utf8')
    await rename(tmp, path)
  }
}

export function isProfileId(v: unknown): v is string {
  return typeof v === 'string' && PROFILE_ID.test(v)
}

/** A local model's name as the server lists it ("llava:13b", "qwen2.5-vl-7b-instruct", "org/model.gguf"). */
function localModelName(v: unknown, fallback: string): string {
  if (typeof v !== 'string') return fallback
  const t = v.trim()
  return t === '' || /^[\w.:/@+-]{1,120}$/.test(t) ? t : fallback
}

const isProvider = (v: unknown): v is AiProvider => v === 'local' || v === 'claude' || v === 'openai'

export function sanitizeCloud(input: unknown, base: CloudSettings): CloudSettings {
  if (typeof input !== 'object' || input === null) return base
  const o = input as Record<string, unknown>
  const model = (v: unknown, fallback: string) => (typeof v === 'string' && MODELS.some((m) => m.id === v) ? v : fallback)
  const cap = typeof o.sessionCapUsd === 'number' && Number.isFinite(o.sessionCapUsd) ? Math.min(100, Math.max(0.1, o.sessionCapUsd)) : base.sessionCapUsd
  return {
    enabled: typeof o.enabled === 'boolean' ? o.enabled : base.enabled,
    visionModel: model(o.visionModel, base.visionModel),
    answerModel: model(o.answerModel, base.answerModel),
    sessionCapUsd: Math.round(cap * 100) / 100,
    visionThinking: o.visionThinking === 'off' || o.visionThinking === 'auto' ? o.visionThinking : base.visionThinking,
    matchupReference: typeof o.matchupReference === 'boolean' ? o.matchupReference : base.matchupReference,
    monthlyBudgetUsd:
      typeof o.monthlyBudgetUsd === 'number' && Number.isFinite(o.monthlyBudgetUsd) ? Math.round(Math.min(10_000, Math.max(0, o.monthlyBudgetUsd)) * 100) / 100 : base.monthlyBudgetUsd,
    stopAtBudget: typeof o.stopAtBudget === 'boolean' ? o.stopAtBudget : base.stopAtBudget,
    smartReading: typeof o.smartReading === 'boolean' ? o.smartReading : base.smartReading,
    provider: isProvider(o.provider) ? o.provider : base.provider ?? DEFAULT_CLOUD.provider,
    // Settings from before screen reading had its own choice: the one AI did both.
    visionProvider: isProvider(o.visionProvider) ? o.visionProvider : isProvider(o.provider) && !('visionProvider' in o) ? o.provider : isProvider(base.visionProvider) ? base.visionProvider : (base.provider ?? DEFAULT_CLOUD.visionProvider),
    openaiModel: localModelName(o.openaiModel, base.openaiModel ?? ''),
    openaiVisionModel: localModelName(o.openaiVisionModel, base.openaiVisionModel ?? ''),
    localUrl: typeof o.localUrl === 'string' ? (localAiUrl(o.localUrl) ?? base.localUrl ?? DEFAULT_CLOUD.localUrl) : base.localUrl ?? DEFAULT_CLOUD.localUrl,
    localModel: localModelName(o.localModel, base.localModel ?? ''),
    localVisionModel: localModelName(o.localVisionModel, base.localVisionModel ?? ''),
    localFullReference: typeof o.localFullReference === 'boolean' ? o.localFullReference : (base.localFullReference ?? false),
  }
}
