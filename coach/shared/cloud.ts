// Cloud feature types shared by the main process and the renderer. The
// renderer never sees the API key: only whether one is set.

import type { TierStats } from '../src/core/vision/tiers.ts'

export interface CloudSettings {
  readonly enabled: boolean
  readonly visionModel: string
  readonly answerModel: string
  /** Stop all cloud calls for the rest of the session once this much has been spent (estimate, USD). */
  readonly sessionCapUsd: number
  /**
   * Thinking before each screen reading: 'auto' lets the model think briefly
   * (low effort); 'off' turns it off where the model allows it (Sonnet 5.5,
   * Haiku 5.5). Opus 5.5 always thinks a little.
   */
  readonly visionThinking: VisionThinking
  /** Once the opponent's faction is known, send only this matchup's part of the roster with each frame (less to pay for, same names). */
  readonly matchupReference: boolean
  /** A monthly spending budget in USD (0: none). The app warns as it is approached. */
  readonly monthlyBudgetUsd: number
  /** Stop all cloud calls once the monthly budget is reached (else only warn). */
  readonly stopAtBudget: boolean
  /**
   * Smart reading: every look is read by the fast model (Haiku 5.5, no thinking) and only looks that
   * need it (fights, deaths, scouted names, results, new screens, a regular check) also by `visionModel`.
   */
  readonly smartReading: boolean
  /**
   * Who answers (questions, the Companion, reviews): Claude with your API key, ChatGPT with your OpenAI key, or
   * an AI you run yourself (Ollama, LM Studio, llama.cpp, vLLM, Jan… anything that speaks the OpenAI-style
   * /v1/chat/completions) on this computer or your home network. A local AI costs nothing per call; research
   * with web search stays Claude's.
   */
  readonly provider: AiProvider
  /** Who reads the screen: the same three choices, picked on its own (your own AI reading, Claude answering…). */
  readonly visionProvider: AiProvider
  /** The ChatGPT model for answers and the Companion (from your OpenAI account's list). */
  readonly openaiModel: string
  /** The ChatGPT model that reads the screen (it must take pictures); empty: the same as openaiModel. */
  readonly openaiVisionModel: string
  /** The local AI's address, up to /v1 (only this computer or a private network address). */
  readonly localUrl: string
  /** The local model for answers and the Companion. */
  readonly localModel: string
  /** The local model that reads the screen (it must take images); empty: the same as localModel. */
  readonly localVisionModel: string
  /**
   * Give your own AI the whole game reference. Off (the default): a short one, so the instructions fit the few
   * thousand tokens of context most local models are loaded with.
   */
  readonly localFullReference?: boolean
}

export type AiProvider = 'claude' | 'local' | 'openai'

export const AI_PROVIDERS: readonly AiProvider[] = ['local', 'claude', 'openai']

/** OpenAI's API: the only address a ChatGPT key is ever sent to. */
export const OPENAI_BASE_URL = 'https://api.openai.com/v1'

export const PROVIDER_LABEL: Record<AiProvider, string> = { local: 'Your own AI', claude: 'Claude', openai: 'ChatGPT' }

export type VisionThinking = 'auto' | 'off'

export const DEFAULT_CLOUD: CloudSettings = {
  enabled: false,
  visionModel: 'claude-opus-5-5',
  answerModel: 'claude-opus-5-5',
  sessionCapUsd: 2,
  visionThinking: 'auto',
  matchupReference: true,
  monthlyBudgetUsd: 0,
  stopAtBudget: false,
  smartReading: true,
  provider: 'claude',
  visionProvider: 'claude',
  openaiModel: '',
  openaiVisionModel: '',
  localUrl: 'http://127.0.0.1:11434/v1',
  localModel: '',
  localVisionModel: '',
  localFullReference: false,
}

/** Whether one AI is set up: a key for Claude or ChatGPT (and a ChatGPT model), a model named for your own AI. */
export function providerReady(c: CloudStatus, p: AiProvider): boolean {
  if (p === 'local') return !!c.settings.localModel
  if (p === 'openai') return !!c.openaiKey?.set && !!c.settings.openaiModel
  return c.key.set
}

/** Whether answers can run: switched on, and the AI that answers set up. */
export function aiReady(c: CloudStatus): boolean {
  return c.available && c.settings.enabled && providerReady(c, c.settings.provider)
}

/** Whether screen reading can run: switched on, and the AI that reads the screen set up. */
export function visionReady(c: CloudStatus): boolean {
  return c.available && c.settings.enabled && providerReady(c, c.settings.visionProvider ?? c.settings.provider)
}

/** The name an answer is credited to: the Claude model, ChatGPT's model, or your own AI's model. */
export function answerName(c: CloudStatus): string {
  const s = c.settings
  return s.provider === 'local' ? `your own AI (${s.localModel})` : s.provider === 'openai' ? `ChatGPT (${s.openaiModel})` : s.answerModel
}

/** The name of what reads the screen. */
export function visionName(c: CloudStatus, claudeLabel: string): string {
  const s = c.settings
  const p = s.visionProvider ?? s.provider
  return p === 'local'
    ? `your own AI (${s.localVisionModel || s.localModel}), on your own network`
    : p === 'openai'
      ? `ChatGPT (${s.openaiVisionModel || s.openaiModel}) with your OpenAI key`
      : `${claudeLabel} with your key`
}

/** Claude is in use for something (web research and the cost estimates only apply to it). */
export function usingClaude(c: CloudStatus): boolean {
  return c.settings.provider === 'claude' || (c.settings.visionProvider ?? c.settings.provider) === 'claude'
}

/** An OpenAI API key's shape (sk-… or sk-proj-…), never an Anthropic one. */
export const OPENAI_KEY_SHAPE = /^sk-(?!ant-)[A-Za-z0-9_-]{20,400}$/

/**
 * A local AI's address, cleaned: http(s) to this computer (localhost, 127.x, ::1) or a private network
 * (10.x, 172.16–31.x, 192.168.x, *.local, *.lan, a bare machine name), with no user name or password in it.
 * Anything on the internet is refused: screen pictures never leave your own network this way.
 */
export function localAiUrl(raw: string): string | null {
  let u: URL
  try {
    u = new URL(raw.trim())
  } catch {
    return null
  }
  if ((u.protocol !== 'http:' && u.protocol !== 'https:') || u.username || u.password || u.search || u.hash) return null
  const h = u.hostname.toLowerCase().replace(/^\[|\]$/g, '')
  const ip = h.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/)
  const ok = ip
    ? ip.slice(1).every((n) => Number(n) <= 255) &&
      (ip[1] === '127' || ip[1] === '10' || (ip[1] === '192' && ip[2] === '168') || (ip[1] === '172' && Number(ip[2]) >= 16 && Number(ip[2]) <= 31) || (ip[1] === '169' && ip[2] === '254'))
    : h === 'localhost' || h === '::1' || /^f[cd][0-9a-f]{2}:/.test(h) || /^fe80:/.test(h) || /^[a-z0-9-]+$/.test(h) || /\.(local|lan|home|internal|localhost)$/.test(h)
  if (!ok) return null
  return `${u.origin}${u.pathname.replace(/\/+$/, '')}`
}

/** This session's spend, and the month's for the budget. */
export interface CloudSpend {
  readonly usd: number
  readonly calls: number
  readonly capUsd: number
  readonly vision?: VisionUsage
  /** USD per hour at the pace of the last few minutes of calls, or null. */
  readonly ratePerHour?: number | null
  /** This month's spend so far, all sessions (estimate). */
  readonly monthUsd?: number
  readonly monthlyBudgetUsd?: number
}

/** What screen readings actually used this session, from the API's own token counts. */
export interface VisionUsage {
  readonly calls: number
  readonly usd: number
  readonly input: number
  readonly cacheRead: number
  readonly cacheWrite: number
  readonly output: number
  /** Part of the output spent thinking, when the API reports it. */
  readonly thinking: number
  /** Smart reading: looks read by the fast model, those also read by the chosen one and why, and how often the two agreed. */
  readonly tiers?: TierStats
}

export type CloudResult<T> =
  | ({ readonly ok: true; readonly costUsd: number } & T)
  | { readonly ok: false; readonly error: string; readonly retryAfterMs?: number; readonly fatal?: boolean }

export interface ResearchBrief {
  readonly gameTitle: string
  readonly text: string
  readonly sources: readonly { readonly url: string; readonly title: string }[]
  readonly createdAt: string
  readonly model: string
}

export interface KeyStatus {
  readonly set: boolean
  readonly last4: string | null
  /** Saved for future runs (encrypted). */
  readonly persisted: boolean
  readonly encryptionAvailable: boolean
}

export interface CloudStatus {
  /** False in the browser preview: cloud features need the desktop app. */
  readonly available: boolean
  readonly settings: CloudSettings
  /** The Anthropic key (Claude). */
  readonly key: KeyStatus
  /** The OpenAI key (ChatGPT); never sent anywhere but api.openai.com. */
  readonly openaiKey: KeyStatus
  readonly spend: CloudSpend
}


/** The DayZ companion's conversation with Claude, one call at a time (the renderer runs the tools). */
export type CompanionBlock =
  | { readonly type: 'text'; readonly text: string }
  | { readonly type: 'tool_use'; readonly id: string; readonly name: string; readonly input: Record<string, unknown> }
  | { readonly type: 'tool_result'; readonly tool_use_id: string; readonly content: string }

export interface CompanionMessage {
  readonly role: 'user' | 'assistant'
  readonly content: string | readonly CompanionBlock[]
}
