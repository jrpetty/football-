// The only code in Sightline that talks to the network. It runs in the
// Electron main process, holds the player's API key (never sent to the
// renderer), refuses to do anything unless the player switched cloud features
// on, enforces a per-session spend cap, and talks only to api.anthropic.com
// (the base URL is fixed so an environment variable cannot redirect it), or,
// when the player chose a local AI, only to that AI on their own computer or
// home network (local.ts; the address is checked before each call).
//
// Uses:
//   - describe a sampled frame into the pack's schema (vision recogniser),
//     including what screen it is, so new menus are understood and remembered;
//   - answer a player's question from a structured digest of the session,
//     optionally with the current screen (the player asked about it);
//   - review a moment the player marked (screen + note), after the match;
//   - research a game with web search: a cited brief, and a large structured
//     knowledge base (modes, maps, screens, HUD, roster, mechanics…).

import Anthropic from '@anthropic-ai/sdk'
import { betaZodOutputFormat } from '@anthropic-ai/sdk/helpers/beta/zod'
import { z } from 'zod/v4'
import { costOf, modelPrice, servedPrice, type Usage } from '../../src/core/vision/cost.ts'
import type { UsageCall, UsageFeature } from '../../src/core/usage.ts'
import { EXAMPLE_VALUE, PHASES, visionExample, visionSystemPrompt, visionUserText, type PromptExtras, type VisionResponse } from '../../src/core/vision/contract.ts'
import { SCREEN_KINDS } from '../../src/core/vision/screens.ts'
import { addTierStats, AUDIT_EVERY, compareReadings, detailSpec, FAST_VISION_MODEL, knownScreenNames, needsDetail, normReading, NO_TIER_STATS, RECHECK_KEY_MS } from '../../src/core/vision/tiers.ts'
import { cleanKnowledge, KNOWLEDGE_SECTIONS, playbookText, type KnowledgeBase, type KnowledgeSectionId } from '../../src/core/knowledge/base.ts'

/** Prompt budget for the pack's coaching playbook in answers and reviews. */
const PLAYBOOK_CHARS = 32_000

/**
 * Your own AI is usually loaded with a few thousand tokens of context; past that a server drops the start of the
 * prompt, which is where its instructions are. So it gets a short reference unless the player says it has room.
 */
const HOME = { visionKnowledge: 4000, screens: 1500, playbook: 3000, knowledge: 5000, digest: 6000 } as const

/** Text cut to a budget at the end of a line. */
function clip(text: string, max: number): string {
  if (text.length <= max) return text
  const cut = text.slice(0, max)
  const nl = cut.lastIndexOf('\n')
  return (nl > max * 0.6 ? cut.slice(0, nl) : cut).trimEnd()
}
import type { GameProfile } from '../../src/core/profile/schema.ts'
import { localAiUrl, OPENAI_BASE_URL, type AiProvider, type CloudResult, type CloudSettings, type CloudSpend, type CompanionBlock, type CompanionMessage, type ResearchBrief, type VisionThinking, type VisionUsage } from '../../shared/cloud.ts'
import { COMPANION_SYSTEM, COMPANION_TOOLS } from '../../src/core/dayz/companion.ts'
import { HUNGER_SYSTEM, HUNGER_TOOLS } from '../../src/core/hunger/toolDefs.ts'
import { LocalAi } from './local.ts'

export { DEFAULT_CLOUD } from '../../shared/cloud.ts'
export type { CloudResult, CloudSettings, ResearchBrief }

export const ANTHROPIC_BASE_URL = 'https://api.anthropic.com'

/** The subset of the SDK client this service uses (a fake can be injected in tests). */
export type CloudClient = Pick<Anthropic, 'beta' | 'models'>

export class CloudService {
  private readonly getKey: () => string | null
  private readonly getSettings: () => CloudSettings
  private readonly makeClient: (key: string) => CloudClient
  private client: { key: string; client: CloudClient } | null = null
  private localAi: { url: string; ai: LocalAi } | null = null
  private openAi: LocalAi | null = null
  private readonly fetchImpl: typeof fetch | undefined
  private readonly getOpenAiKey: () => string | null
  private readonly openaiBase: string
  private spentUsd = 0
  private calls = 0
  private vision: VisionUsage = NO_VISION_USAGE
  /** Smart reading: names (pack:key) the chosen model last read, and when. */
  private confirmed = new Map<string, { value: string; at: number }>()
  /** Recent calls (time, USD), for the spending rate right now. */
  private recent: { at: number; usd: number }[] = []
  private readonly onCall: (call: UsageCall) => void
  private readonly monthSpend: () => number
  private readonly now: () => number

  constructor(
    getKey: () => string | null,
    getSettings: () => CloudSettings,
    makeClient: (key: string) => CloudClient = (apiKey) => new Anthropic({ apiKey, baseURL: ANTHROPIC_BASE_URL, maxRetries: 1, timeout: 30_000 }),
    /** Every call's usage, for the ledger kept across sessions; and this month's spend so far, for the monthly budget. */
    opts: {
      readonly onCall?: (call: UsageCall) => void
      readonly monthSpend?: () => number
      readonly now?: () => number
      readonly fetch?: typeof fetch
      /** The OpenAI key (ChatGPT), from its own store in the main process. */
      readonly openaiKey?: () => string | null
      /** OpenAI's address; only a stand-in on this computer may replace it (tests). */
      readonly openaiBase?: string
    } = {},
  ) {
    this.getKey = getKey
    this.getSettings = getSettings
    this.makeClient = makeClient
    this.onCall = opts.onCall ?? (() => undefined)
    this.monthSpend = opts.monthSpend ?? (() => 0)
    this.now = opts.now ?? (() => Date.now())
    this.fetchImpl = opts.fetch
    this.getOpenAiKey = opts.openaiKey ?? (() => null)
    this.openaiBase = opts.openaiBase && (opts.openaiBase === OPENAI_BASE_URL || isLoopbackStandIn(opts.openaiBase)) ? opts.openaiBase : OPENAI_BASE_URL
  }

  get spend(): CloudSpend {
    const s = this.getSettings()
    // Spending rate over the last five minutes of calls, once there are a few to go on.
    const now = this.now()
    const window = this.recent.filter((r) => now - r.at <= RATE_WINDOW_MS)
    const span = window.length >= 3 ? Math.max(60_000, now - window[0].at) : 0
    return {
      usd: this.spentUsd,
      calls: this.calls,
      capUsd: s.sessionCapUsd,
      vision: this.vision,
      ratePerHour: span ? (window.reduce((t, r) => t + r.usd, 0) / span) * 3_600_000 : null,
      monthUsd: this.monthSpend(),
      monthlyBudgetUsd: s.monthlyBudgetUsd,
    }
  }

  /**
   * Check the key with a free call (listing models), whether or not cloud
   * features are switched on. Returns the model ids the key can use.
   */
  async testKey(which?: AiProvider): Promise<{ ok: true; models: string[] } | { ok: false; error: string }> {
    const s = this.getSettings()
    const p = which ?? s.provider
    if (p === 'local') {
      const r = await this.local().models()
      return r.ok ? { ok: true, models: r.models } : { ok: false, error: r.error }
    }
    if (p === 'openai') {
      const r = await this.openai().models()
      // Only the models that chat (not pictures, speech or embeddings).
      return r.ok ? { ok: true, models: r.models.filter((m) => /^(gpt-|o\d|chatgpt)/i.test(m) && !/(audio|realtime|transcribe|tts|image|search|embedding)/i.test(m)).sort() } : { ok: false, error: r.error }
    }
    const key = this.getKey()
    if (!key) return { ok: false, error: 'No API key is set.' }
    try {
      const page = await this.makeClient(key).models.list({ limit: 100 })
      return { ok: true, models: page.data.map((m) => m.id) }
    } catch (err) {
      const e = describeError(err)
      return { ok: false, error: e.error }
    }
  }

  resetSession(): void {
    this.spentUsd = 0
    this.calls = 0
    this.vision = NO_VISION_USAGE
    this.confirmed = new Map()
    this.recent = []
  }

  async analyzeFrame(
    profile: GameProfile,
    image: { readonly base64: string; readonly mediaType: 'image/jpeg' },
    context: Readonly<Record<string, string | number>>,
    extras: PromptExtras = {},
  ): Promise<CloudResult<{ response: VisionResponse }>> {
    const ready = this.ready('vision')
    if (!ready.ok) return ready
    const s = this.getSettings()
    if (!ready.client) {
      const short = this.shortFor('vision')
      const ex: PromptExtras = short ? { ...(extras.screens ? { screens: clip(extras.screens, HOME.screens) } : {}), ...(extras.knowledge ? { knowledge: clip(extras.knowledge, HOME.visionKnowledge) } : {}) } : extras
      const r = await ready.ai.json(ready.model, visionSystemPrompt(profile, ex), visionUserText(profile, context), visionSchema(profile), image.base64, (raw) => cleanLocalReading(profile, raw), { example: visionExample(profile) })
      this.counted()
      return r.ok ? { ok: true, costUsd: 0, response: r.value as VisionResponse } : r
    }
    const tiers = this.vision.tiers ?? NO_TIER_STATS
    if (!s.smartReading || s.visionModel === FAST_VISION_MODEL || tiers.off) return this.look(ready.client, profile, image, context, extras, s.visionModel, s.visionThinking, 'single')
    // Smart reading: the fast model first; the chosen model on the same frame only when the look needs it.
    const fast = await this.look(ready.client, profile, image, context, extras, FAST_VISION_MODEL, 'off', 'fast')
    if (!fast.ok) return fast.fatal ? this.look(ready.client, profile, image, context, extras, s.visionModel, s.visionThinking, 'single') : fast
    const now = this.now()
    const confirmed = (key: string, value: string) => {
      const c = this.confirmed.get(`${profile.id}:${key}`)
      return !!c && (c.value === normReading(value) || now - c.at < RECHECK_KEY_MS)
    }
    const why = needsDetail(profile, fast.response, { known: knownScreenNames(extras.screens), audit: (tiers.fast + 1) % AUDIT_EVERY === 0, confirmed })
    if (!why || !this.ready('vision').ok) {
      this.vision = { ...this.vision, tiers: addTierStats(this.vision.tiers ?? NO_TIER_STATS, true, null) }
      return fast
    }
    const detail = await this.look(ready.client, profile, image, context, extras, s.visionModel, s.visionThinking, 'detail')
    if (detail.ok) {
      const keys = detailSpec(profile).keys
      for (const st of detail.response.state) if (keys.has(st.key)) this.confirmed.set(`${profile.id}:${st.key}`, { value: normReading(st.value), at: now })
      // A name sent on but not read by the chosen model: not asked again for a while.
      for (const st of fast.response.state) if (keys.has(st.key) && !this.confirmed.has(`${profile.id}:${st.key}`)) this.confirmed.set(`${profile.id}:${st.key}`, { value: '', at: now })
    }
    this.vision = { ...this.vision, tiers: addTierStats(this.vision.tiers ?? NO_TIER_STATS, true, why, detail.ok ? compareReadings(profile, fast.response, detail.response) : undefined) }
    // If the chosen model fails, the fast reading still counts.
    return detail.ok ? { ok: true, costUsd: fast.costUsd + detail.costUsd, response: detail.response } : fast
  }

  /** One screen reading by one model. The detail model's reference is cached for an hour, as it is asked only now and then. */
  private async look(
    client: CloudClient,
    profile: GameProfile,
    image: { readonly base64: string; readonly mediaType: 'image/jpeg' },
    context: Readonly<Record<string, string | number>>,
    extras: PromptExtras,
    model: string,
    thinkingMode: VisionThinking,
    tier: 'single' | 'fast' | 'detail',
  ): Promise<CloudResult<{ response: VisionResponse }>> {
    const thinking = visionThinkingParam(model, thinkingMode)
    try {
      const msg = await client.beta.messages.parse({
        model,
        max_tokens: 4000,
        // The lowest thinking setting is Sonnet 5.5's own; no fallback model would accept it.
        ...(thinking ? { thinking: thinking as unknown as Anthropic.Beta.Messages.BetaThinkingConfigParam } : fallbackParams(model)),
        output_config: { effort: 'low', format: betaZodOutputFormat(visionSchema(profile)) },
        system: [{ type: 'text', text: visionSystemPrompt(profile, extras), cache_control: tier === 'detail' ? { type: 'ephemeral', ttl: '1h' } : { type: 'ephemeral' } }],
        messages: [
          {
            role: 'user',
            content: [
              { type: 'image', source: { type: 'base64', media_type: image.mediaType, data: image.base64 } },
              { type: 'text', text: visionUserText(profile, context) },
            ],
          },
        ],
      })
      const costUsd = this.charge('vision', model, msg, profile.id)
      this.vision = addVisionUsage(this.vision, costUsd, msg.usage)
      if (msg.stop_reason === 'refusal') return { ok: false, error: 'The model declined to describe this frame.' }
      if (!msg.parsed_output) return { ok: false, error: 'The model response did not match the schema.' }
      return { ok: true, costUsd, response: msg.parsed_output }
    } catch (err) {
      return describeError(err)
    }
  }

  /**
   * Answer a player's question from a structured session digest — and, when
   * the player asked about what is on screen right now (or reviews a marked
   * moment), from that screen too.
   */
  async ask(
    profile: GameProfile,
    question: string,
    digest: string,
    opts: { image?: { readonly base64: string }; knowledge?: string; review?: boolean } = {},
  ): Promise<CloudResult<{ text: string }>> {
    const ready = this.ready()
    if (!ready.ok) return ready
    const model = this.getSettings().answerModel
    const short = !ready.client && this.shortFor('answer')
    const prompt =
      `Session data (JSON, from what was visible on screen):\n${short ? clip(digest, HOME.digest) : digest}\n\n` +
      (opts.image ? (opts.review ? 'The image is the screen at a moment the player marked during play.\n' : 'The image is the player\'s screen right now.\n') : '') +
      (opts.review ? `Review this marked moment. ${question.slice(0, 1000)}` : `Player's question: ${question.slice(0, 1000)}`)
    if (!ready.client) {
      const r = await ready.ai.text(ready.model, answerSystemPrompt(profile, opts.knowledge ?? '', !!opts.review, short), prompt, opts.image?.base64 ?? null)
      this.counted()
      return r.ok ? { ok: true, costUsd: 0, text: r.text } : r
    }
    try {
      const msg = await ready.client.beta.messages.create({
        model,
        max_tokens: 16_000,
        ...fallbackParams(model),
        output_config: { effort: 'medium' },
        system: [{ type: 'text', text: answerSystemPrompt(profile, opts.knowledge ?? '', !!opts.review), cache_control: ANSWER_CACHE }],
        messages: [
          {
            role: 'user',
            content: opts.image
              ? [
                  { type: 'image', source: { type: 'base64', media_type: 'image/jpeg', data: opts.image.base64 } },
                  { type: 'text', text: prompt },
                ]
              : prompt,
          },
        ],
      })
      const costUsd = this.charge(opts.review ? 'review' : 'answer', model, msg, profile.id)
      if (msg.stop_reason === 'refusal') return { ok: false, error: 'The model declined to answer that question.' }
      const text = msg.content.flatMap((b) => (b.type === 'text' ? [b.text] : [])).join(' ').trim()
      return text ? { ok: true, costUsd, text } : { ok: false, error: 'Empty answer.' }
    } catch (err) {
      return describeError(err)
    }
  }

  /**
   * The companion (DayZ or HUNGER): one turn of an open conversation. Claude may answer or call the
   * companion's tools (fixed here for each game; the renderer runs them on its own data and sends the
   * results back). Low effort and a cached prefix (instructions, reference, tools) keep each turn cheap.
   */
  async companionChat(profile: GameProfile, messages: readonly CompanionMessage[], knowledge: string): Promise<CloudResult<{ content: CompanionBlock[]; stop: string | null }>> {
    const ready = this.ready()
    if (!ready.ok) return ready
    const model = this.getSettings().answerModel
    const hunger = profile.id === 'hunger'
    const defs = hunger ? HUNGER_TOOLS : COMPANION_TOOLS
    const short = !ready.client && this.shortFor('answer')
    const system = [
      hunger ? HUNGER_SYSTEM : COMPANION_SYSTEM,
      profile.knowledge.prohibitedAdvice.length ? `Never give: ${profile.knowledge.prohibitedAdvice.join('; ')}.` : '',
      profile.knowledge.playbook?.length ? `Survival playbook (general knowledge, not observations):\n${playbookText(profile.knowledge.playbook, short ? HOME.playbook : 12_000)}` : '',
      knowledge ? `Game reference (background, may be out of date):\n${short ? clip(knowledge, HOME.knowledge) : knowledge.slice(0, 20_000)}` : '',
    ]
      .filter(Boolean)
      .join('\n\n')
    if (!ready.client) {
      const r = await ready.ai.companion(ready.model, system, defs, messages)
      this.counted()
      return r.ok ? { ok: true, costUsd: 0, content: r.content, stop: r.stop } : r
    }
    const tools = defs.map((t, i) => ({ ...t, input_schema: t.input_schema as Anthropic.Beta.BetaTool.InputSchema, ...(i === defs.length - 1 ? { cache_control: ANSWER_CACHE } : {}) }))
    try {
      const msg = await ready.client.beta.messages.create({
        model,
        max_tokens: 4000,
        ...fallbackParams(model),
        output_config: { effort: 'low' },
        system: [{ type: 'text', text: system, cache_control: ANSWER_CACHE }],
        tools,
        messages: messages.map((m) => ({ role: m.role, content: typeof m.content === 'string' ? m.content : (m.content as Anthropic.Beta.BetaContentBlockParam[]) })),
      })
      const costUsd = this.charge('answer', model, msg, profile.id)
      if (msg.stop_reason === 'refusal') return { ok: false, error: 'The model declined to answer that.' }
      const content: CompanionBlock[] = msg.content.flatMap((b): CompanionBlock[] =>
        b.type === 'text' ? [{ type: 'text', text: b.text }] : b.type === 'tool_use' ? [{ type: 'tool_use', id: b.id, name: b.name, input: (b.input ?? {}) as Record<string, unknown> }] : [],
      )
      return { ok: true, costUsd, content, stop: msg.stop_reason ?? null }
    } catch (err) {
      return describeError(err)
    }
  }

  /**
   * A coach's review of the session from the digest and the pack's playbook:
   * headline, strengths, up to three things to work on (evidence, principle,
   * fix, drill). Structured output; the caller validates it again.
   */
  async reviewMatch(profile: GameProfile, digest: string, knowledge: string): Promise<CloudResult<{ review: unknown }>> {
    const ready = this.ready()
    if (!ready.ok) return ready
    const model = this.getSettings().answerModel
    if (!ready.client) {
      const short = this.shortFor('answer')
      const r = await ready.ai.json(ready.model, answerSystemPrompt(profile, knowledge, true, short), `Session data (JSON, from what was visible on screen):\n${short ? clip(digest, HOME.digest) : digest}\n\n${REVIEW_TASK}`, reviewSchema, null, undefined, { example: REVIEW_EXAMPLE })
      this.counted()
      return r.ok ? { ok: true, costUsd: 0, review: r.value } : r
    }
    try {
      const msg = await ready.client.beta.messages.parse({
        model,
        max_tokens: 16_000,
        ...fallbackParams(model),
        output_config: { effort: 'medium', format: betaZodOutputFormat(reviewSchema) },
        system: [{ type: 'text', text: answerSystemPrompt(profile, knowledge, true), cache_control: ANSWER_CACHE }],
        messages: [
          {
            role: 'user',
            content: `Session data (JSON, from what was visible on screen):\n${digest}\n\n${REVIEW_TASK}`,
          },
        ],
      })
      const costUsd = this.charge('review', model, msg, profile.id)
      if (msg.stop_reason === 'refusal') return { ok: false, error: 'The model declined to review this session.' }
      if (!msg.parsed_output) return { ok: false, error: 'The review did not match the expected shape.' }
      return { ok: true, costUsd, review: msg.parsed_output }
    } catch (err) {
      return describeError(err)
    }
  }

  /** Research a game on the web: fundamentals, common mistakes, what good looks like, dated patch notes, with sources. */
  async research(gameTitle: string, focus: string): Promise<CloudResult<{ brief: ResearchBrief }>> {
    const ready = this.ready('claude')
    if (!ready.ok) return ready
    const model = this.getSettings().answerModel
    if (!ready.client) return { ok: false, error: 'Research searches the web, which needs Claude (your API key): switch to Claude in Settings for it.', fatal: true }
    if (model.startsWith('claude-haiku')) return { ok: false, error: 'Research needs Opus or Sonnet (web search with filtering).', fatal: true }
    const messages: Anthropic.Beta.BetaMessageParam[] = [
      {
        role: 'user',
        content:
          `Research ${gameTitle.slice(0, 120)} for a player who wants coaching${focus ? ` (their focus: ${focus.slice(0, 300)})` : ''}. ` +
          'Write a brief of at most 450 words with four headed sections: Fundamentals that rarely change; Common mistakes and how to spot them on screen; What good play looks like; Current patch or meta notes (each with the date or version it applies to). ' +
          'Prefer official sources, established guides and respected players. Say when sources disagree. Do not include exploits or anything against the game\'s rules.',
      },
    ]
    try {
      let costUsd = 0
      const sources = new Map<string, string>()
      const texts: string[] = []
      for (let turn = 0; turn < 4; turn++) {
        const msg = await ready.client.beta.messages.create({
          model,
          max_tokens: 16_000,
          ...fallbackParams(model),
          output_config: { effort: 'medium' },
          tools: [{ type: 'web_search_20260209', name: 'web_search', max_uses: 6 }],
          messages,
        })
        costUsd += this.charge('research', model, msg, null)
        for (const block of msg.content) {
          if (block.type === 'text') texts.push(block.text)
          if (block.type === 'web_search_tool_result' && Array.isArray(block.content)) {
            for (const r of block.content) if (r.type === 'web_search_result') sources.set(r.url, r.title)
          }
        }
        if (msg.stop_reason === 'refusal') return { ok: false, error: 'The model declined this research request.' }
        if (msg.stop_reason !== 'pause_turn') break
        messages.push({ role: 'assistant', content: msg.content })
      }
      const text = texts.join('').trim()
      if (!text) return { ok: false, error: 'No research text came back.' }
      return {
        ok: true,
        costUsd,
        brief: { gameTitle, text, sources: [...sources].slice(0, 20).map(([url, title]) => ({ url, title })), createdAt: new Date().toISOString(), model },
      }
    } catch (err) {
      return describeError(err)
    }
  }

  /**
   * Build a large, structured knowledge base for a game: research with web
   * search and fetch (current version, modes, maps, menus, HUD, roster,
   * mechanics, strategy, mistakes), then convert the notes into sections in a
   * few structured calls. Cited and dated. One-off cost per game.
   */
  async buildKnowledge(
    profile: GameProfile,
    focus: string,
    onProgress: (stage: string) => void = () => {},
  ): Promise<CloudResult<{ knowledge: KnowledgeBase }>> {
    const ready = this.ready('claude')
    if (!ready.ok) return ready
    const model = this.getSettings().answerModel
    if (!ready.client) return { ok: false, error: 'Building game knowledge searches the web, which needs Claude (your API key): switch to Claude in Settings for it.', fatal: true }
    if (model.startsWith('claude-haiku')) return { ok: false, error: 'Building game knowledge needs Opus or Sonnet (web search with filtering).', fatal: true }
    const title = profile.game.title
    let costUsd = 0
    const sources = new Map<string, string>()
    try {
      // 1. Research.
      onProgress('Researching on the web')
      const messages: Anthropic.Beta.BetaMessageParam[] = [{ role: 'user', content: knowledgeResearchPrompt(profile, focus) }]
      const notes: string[] = []
      for (let turn = 0; turn < 8; turn++) {
        const msg = await ready.client.beta.messages.create({
          model,
          max_tokens: 20_000,
          ...fallbackParams(model),
          output_config: { effort: 'medium' },
          tools: [
            { type: 'web_search_20260209', name: 'web_search', max_uses: 20 },
            { type: 'web_fetch_20260209', name: 'web_fetch', max_uses: 12 },
          ],
          messages,
        })
        costUsd += this.charge('knowledge', model, msg, profile.id)
        for (const block of msg.content) {
          if (block.type === 'text') notes.push(block.text)
          if (block.type === 'web_search_tool_result' && Array.isArray(block.content)) {
            for (const r of block.content) if (r.type === 'web_search_result') sources.set(r.url, r.title)
          }
        }
        if (msg.stop_reason === 'refusal') return { ok: false, error: 'The model declined this research request.' }
        if (msg.stop_reason !== 'pause_turn') break
        messages.push({ role: 'assistant', content: msg.content })
        onProgress(`Researching on the web (${sources.size} sources so far)`)
      }
      const research = notes.join('').trim()
      if (research.length < 500) return { ok: false, error: 'The research came back too thin to build a knowledge base.' }

      // 2. Structure, a few sections at a time (the notes are cached between calls).
      const groups: KnowledgeSectionId[][] = [['overview', 'modes', 'maps'], ['screens', 'hud'], ['roster'], ['mechanics', 'strategy', 'mistakes', 'glossary']]
      const sections: unknown[] = []
      let gameVersion = 'unknown'
      for (const [i, group] of groups.entries()) {
        onProgress(`Organising knowledge (${i + 1}/${groups.length})`)
        const msg = await ready.client.beta.messages.parse({
          model,
          max_tokens: 16_000,
          ...fallbackParams(model),
          output_config: { effort: 'low', format: betaZodOutputFormat(knowledgeSchema(group)) },
          system: [
            {
              type: 'text',
              text: `You turn research notes about ${title} into a reference for a gameplay coach that reads the player's screen. Use only facts in the notes; keep each detail to one or two short sentences; mark uncertain facts with "(unverified)". Never include cheats, exploits or anything against the game's rules.\n\nResearch notes:\n${research.slice(0, 120_000)}`,
              cache_control: { type: 'ephemeral' },
            },
          ],
          messages: [{ role: 'user', content: `Fill these sections as completely as the notes allow: ${group.map((g) => `${g} (${KNOWLEDGE_SECTIONS.find((s) => s.id === g)!.title})`).join('; ')}.` }],
        })
        costUsd += this.charge('knowledge', model, msg, profile.id)
        if (msg.parsed_output) {
          sections.push(...msg.parsed_output.sections)
          if (msg.parsed_output.gameVersion && gameVersion === 'unknown') gameVersion = msg.parsed_output.gameVersion
        }
      }
      const knowledge = cleanKnowledge(
        { gameVersion, sections },
        { packId: profile.id, gameTitle: title, model, createdAt: new Date().toISOString(), sources: [...sources].map(([url, t]) => ({ url, title: t })) },
      )
      if (!knowledge.sections.length) return { ok: false, error: 'No knowledge could be structured from the research.' }
      return { ok: true, costUsd, knowledge }
    } catch (err) {
      return describeError(err)
    }
  }

  /**
   * The AI for a job: screen reading ('vision') or answers ('answer') go to the one chosen for each; 'claude' is
   * research with web search, Claude's only. Your own AI and ChatGPT come back as an OpenAI-style client.
   */
  private ready(job: 'vision' | 'answer' | 'claude' = 'answer'): Ready {
    const s = this.getSettings()
    if (!s.enabled) return { ok: false, error: 'Cloud features are switched off.', fatal: true }
    const p: AiProvider = job === 'claude' ? 'claude' : job === 'vision' ? (s.visionProvider ?? s.provider) : s.provider
    // A local AI: free, so no spend cap; it needs a model named.
    if (p === 'local') return s.localModel ? { ok: true, client: null, ai: this.local(), model: job === 'vision' ? s.localVisionModel || s.localModel : s.localModel } : { ok: false, error: 'Pick a local model in Settings.', fatal: true }
    // ChatGPT: billed by OpenAI to your account (see its usage page); the app counts the calls.
    if (p === 'openai') {
      if (!this.getOpenAiKey()) return { ok: false, error: 'No OpenAI key is set (Settings → AI vision & answers).', fatal: true }
      if (!s.openaiModel) return { ok: false, error: 'Pick a ChatGPT model in Settings.', fatal: true }
      return { ok: true, client: null, ai: this.openai(), model: job === 'vision' ? s.openaiVisionModel || s.openaiModel : s.openaiModel }
    }
    if (this.spentUsd >= s.sessionCapUsd) {
      return { ok: false, error: `Session spend cap of $${s.sessionCapUsd.toFixed(2)} reached; cloud calls are paused until the next session (or raise the cap on the Usage & cost page).`, fatal: true }
    }
    if (s.stopAtBudget && s.monthlyBudgetUsd > 0 && this.monthSpend() >= s.monthlyBudgetUsd) {
      return { ok: false, error: `Monthly budget of $${s.monthlyBudgetUsd.toFixed(2)} reached; cloud calls are paused until next month (or raise it on the Usage & cost page).`, fatal: true }
    }
    const key = this.getKey()
    if (!key) return { ok: false, error: 'No API key is set.', fatal: true }
    if (this.client?.key !== key) this.client = { key, client: this.makeClient(key) }
    return { ok: true, client: this.client.client }
  }

  private openai(): LocalAi {
    if (!this.openAi) {
      const base = this.openaiBase
      this.openAi = new LocalAi(base, this.fetchImpl, { name: 'ChatGPT', check: (u) => (u === base ? u : null), key: this.getOpenAiKey, noTemperature: true, needsKey: 'No OpenAI key is set (Settings → AI vision & answers).' })
    }
    return this.openAi
  }

  /** Whether this job runs on your own AI with the short reference (see HOME). */
  private shortFor(job: 'vision' | 'answer'): boolean {
    const s = this.getSettings()
    return (job === 'vision' ? (s.visionProvider ?? s.provider) : s.provider) === 'local' && !s.localFullReference
  }

  private local(): LocalAi {
    const url = this.getSettings().localUrl
    if (this.localAi?.url !== url) this.localAi = { url, ai: new LocalAi(url, this.fetchImpl) }
    return this.localAi.ai
  }

  /** A local AI call: counted, nothing to pay. */
  private counted(): void {
    this.calls++
  }

  /** Bills one response at the price of the model that served it, and records it in the ledger. */
  private charge(feature: UsageFeature, requested: string, msg: { readonly usage: Usage; readonly model?: string | null }, pack: string | null): number {
    const served = msg.model && servedPrice(msg.model) ? msg.model : requested
    const u = msg.usage
    const usd = costOf(served, u)
    this.spentUsd += usd
    this.calls++
    const now = this.now()
    this.recent = [...this.recent.filter((r) => now - r.at <= RATE_WINDOW_MS), { at: now, usd }]
    this.onCall({
      at: new Date(now),
      feature,
      model: served,
      pack,
      usd,
      input: u.input_tokens,
      cacheRead: u.cache_read_input_tokens ?? 0,
      cacheWrite: u.cache_creation_input_tokens ?? 0,
      output: u.output_tokens,
      thinking: u.output_tokens_details?.thinking_tokens ?? 0,
      webSearches: u.server_tool_use?.web_search_requests ?? 0,
    })
    return usd
  }
}

type Ready =
  | { readonly ok: true; readonly client: CloudClient }
  | { readonly ok: true; readonly client: null; readonly ai: LocalAi; readonly model: string }
  | { readonly ok: false; readonly error: string; readonly fatal: true }

/** A stand-in for OpenAI on this computer (tests only): http on 127.0.0.1 or localhost. */
function isLoopbackStandIn(url: string): boolean {
  const ok = localAiUrl(url)
  if (!ok) return false
  const h = new URL(ok).hostname
  return h === '127.0.0.1' || h === 'localhost'
}

/**
 * Answers and reviews come minutes apart, past the default 5-minute cache: their reference (the playbook
 * and game knowledge) is cached for an hour, so a second question within the hour reads it at a tenth
 * of the price instead of writing it again.
 */
const ANSWER_CACHE = { type: 'ephemeral', ttl: '1h' } as const

/** The spending rate is measured over this window of recent calls. */
const RATE_WINDOW_MS = 5 * 60_000

const NO_VISION_USAGE: VisionUsage = { calls: 0, usd: 0, input: 0, cacheRead: 0, cacheWrite: 0, output: 0, thinking: 0 }

function addVisionUsage(u: VisionUsage, usd: number, usage: Usage): VisionUsage {
  return {
    ...u,
    calls: u.calls + 1,
    usd: u.usd + usd,
    input: u.input + usage.input_tokens,
    cacheRead: u.cacheRead + (usage.cache_read_input_tokens ?? 0),
    cacheWrite: u.cacheWrite + (usage.cache_creation_input_tokens ?? 0),
    output: u.output + usage.output_tokens,
    thinking: u.thinking + (usage.output_tokens_details?.thinking_tokens ?? 0),
  }
}

/**
 * Thinking for screen readings. 'auto' sends nothing (adaptive thinking at the
 * request's low effort). 'off': Sonnet 5.5's lowest setting is "between_tools"
 * (no extended thinking; it rejects "disabled"); Haiku 5.5 accepts "disabled"
 * at low effort; Opus 5.5 cannot turn thinking off, so it stays at low effort.
 */
export function visionThinkingParam(model: string, mode: VisionThinking): { type: 'between_tools' | 'disabled' } | null {
  if (mode !== 'off') return null
  if (model.startsWith('claude-sonnet-5-5')) return { type: 'between_tools' }
  if (model.startsWith('claude-haiku-5-5')) return { type: 'disabled' }
  return null
}

/** Server-side refusal fallback where the model supports it (not Haiku). */
function fallbackParams(model: string): { betas?: Anthropic.Beta.AnthropicBeta[]; fallbacks?: 'default' } {
  return modelPrice(model).fallbacks ? { betas: ['server-side-fallback-2026-07-01'], fallbacks: 'default' } : {}
}

/** The structured-output schema for one pack: enums where the pack defines them. */
export function visionSchema(profile: GameProfile) {
  const v = profile.vision!
  const keys = v.state.map((s) => s.key)
  const types = v.events.map((e) => e.type)
  const cells = [...new Set((profile.zones ?? []).flatMap((z) => z.cells.map((c) => c.id)))]
  const attrKeys = [...new Set(v.events.flatMap((e) => (e.attributes ?? []).map((a) => a.key)))]
  const oneOf = (list: string[]) => (list.length ? z.enum(list as [string, ...string[]]) : z.string())
  return z.object({
    phase: z.enum(PHASES as [string, ...string[]]),
    phaseConfidence: z.number(),
    visibleOutcome: z.enum(['success', 'failure', 'unknown']).nullable(),
    visibleHealth: z.number().nullable(),
    state: z.array(z.object({ key: oneOf(keys), value: z.string(), confidence: z.number() })),
    events: z.array(
      z.object({
        type: oneOf(types),
        zone: oneOf(cells).nullable(),
        attributes: z.array(z.object({ key: oneOf(attrKeys), value: z.string() })),
        confidence: z.number(),
        evidence: z.string(),
      }),
    ),
    unreadable: z.string(),
    screen: z.object({ name: z.string(), kind: z.enum(SCREEN_KINDS as unknown as [string, ...string[]]), summary: z.string() }).nullable(),
  })
}

/** What a session review is to say (Claude and a local AI alike). */
const REVIEW_TASK =
  'Write the coach\'s review of this session as structured output, not as speech. ' +
  'headline: one sentence naming the single most important thing, with its count. ' +
  'strengths: up to two things that went well, each with the count that shows it (empty if none). ' +
  'focus: up to three things to work on, most important first, only where the data shows them; evidence quotes the counts exactly; principle says what good players do instead; fix is one imperative sentence; drill is a short practice idea or null; playbook is the matching playbook entry id or null. ' +
  'nextMatch: one sentence to carry into the next match. Fight details read from killcams or replays are probable, not certain: say "likely" where it matters. No causal claims.'

/** A well-formed review, to show a model the shape (never shown to the player). */
const REVIEW_EXAMPLE = {
  headline: 'One sentence on the most important thing, with its count from the data.',
  strengths: ['Something that went well, with the count that shows it.'],
  focus: [{ evidence: 'The counts from the data, quoted exactly.', principle: 'What good players do instead.', fix: 'One instruction, as a sentence.', drill: null, playbook: null }],
  nextMatch: 'One sentence to carry into the next match.',
}

/**
 * A local model's screen reading, tidied before the check: smaller models leave fields out, guess names the
 * pack does not have or give numbers as text. Anything not in the pack is dropped rather than kept.
 */
export function cleanLocalReading(profile: GameProfile, raw: unknown): unknown {
  if (!raw || typeof raw !== 'object') return raw
  const o = raw as Record<string, unknown>
  const v = profile.vision!
  const keys = new Set(v.state.map((st) => st.key))
  const types = new Set(v.events.map((e) => e.type))
  const cells = new Set((profile.zones ?? []).flatMap((zn) => zn.cells.map((c) => c.id)))
  const attrKeys = new Set(v.events.flatMap((e) => (e.attributes ?? []).map((a) => a.key)))
  const num = (x: unknown, d: number) => (typeof x === 'number' && Number.isFinite(x) ? x : typeof x === 'string' && x.trim() && Number.isFinite(Number(x)) ? Number(x) : d)
  const arr = (x: unknown) => (Array.isArray(x) ? (x as unknown[]).filter((e): e is Record<string, unknown> => !!e && typeof e === 'object') : [])
  const str = (x: unknown) => (typeof x === 'string' ? x : typeof x === 'number' || typeof x === 'boolean' ? String(x) : '')
  const screen = o.screen && typeof o.screen === 'object' ? (o.screen as Record<string, unknown>) : null
  return {
    phase: PHASES.includes(o.phase as never) ? o.phase : 'unknown',
    phaseConfidence: num(o.phaseConfidence, 0.5),
    visibleOutcome: o.visibleOutcome === 'success' || o.visibleOutcome === 'failure' || o.visibleOutcome === 'unknown' ? o.visibleOutcome : null,
    visibleHealth: Number.isFinite(num(o.visibleHealth, NaN)) ? num(o.visibleHealth, NaN) : null,
    state: arr(o.state)
      .filter((st) => keys.has(str(st.key)) && str(st.value).trim() && str(st.value) !== EXAMPLE_VALUE && !/^<[^>]*>$/.test(str(st.value).trim()))
      .map((st) => ({ key: str(st.key), value: str(st.value), confidence: num(st.confidence, 0.6) })),
    events: arr(o.events)
      .filter((e) => types.has(str(e.type)))
      .map((e) => ({
        type: str(e.type),
        zone: cells.has(str(e.zone)) ? str(e.zone) : null,
        attributes: arr(e.attributes).filter((a) => attrKeys.has(str(a.key))).map((a) => ({ key: str(a.key), value: str(a.value) })),
        confidence: num(e.confidence, 0.6),
        evidence: str(e.evidence),
      })),
    unreadable: str(o.unreadable),
    screen: screen && str(screen.name) && SCREEN_KINDS.includes(screen.kind as never) ? { name: str(screen.name), kind: screen.kind, summary: str(screen.summary) } : null,
  }
}

const reviewSchema = z.object({
  headline: z.string(),
  strengths: z.array(z.string()),
  focus: z.array(
    z.object({
      evidence: z.string(),
      principle: z.string(),
      fix: z.string(),
      drill: z.string().nullable(),
      playbook: z.string().nullable(),
    }),
  ),
  nextMatch: z.string(),
})

function knowledgeSchema(group: readonly KnowledgeSectionId[]) {
  return z.object({
    gameVersion: z.string(),
    sections: z.array(z.object({ id: z.enum(group as unknown as [string, ...string[]]), items: z.array(z.object({ name: z.string(), detail: z.string() })) })),
  })
}

function knowledgeResearchPrompt(profile: GameProfile, focus: string): string {
  const modes = profile.modes.map((m) => m.label).join('; ')
  return [
    `Research ${profile.game.title} thoroughly for a gameplay coach app that watches the player's screen and coaches them. Today's date matters: find the CURRENT version, season and patch, and prefer the newest information.`,
    'Write detailed notes (as long as needed, aim for thoroughness) covering:',
    '1. Overview: current version/season/patch and recent major changes, with dates.',
    `2. Modes (the app knows these: ${modes}) and how each plays, including ranked rules.`,
    '3. Maps: names of current maps/map pool and what is distinctive about each.',
    '4. Menus and screens: main menu structure, loadout/build screens, lobby, loading, scoreboard, end-of-match/summary screens — what each looks like and what information it shows.',
    '5. HUD: where each element sits on screen (minimap, score, timer, health, ammo, resources, population, killfeed…) and any settings that move it.',
    '6. Roster: every weapon/unit/civilisation/class/equipment/streak etc. with its type and role, as complete a list as you can verify.',
    '7. Mechanics and key numbers (costs, timings, caps, damage models) that matter for coaching.',
    '8. Strategy: fundamentals and what good play looks like at different skill levels.',
    '9. Common mistakes and how each one can be spotted on screen.',
    '10. Glossary of community terms.',
    focus ? `The player especially wants: ${focus.slice(0, 300)}.` : '',
    'Use official sources (publisher/developer sites, patch notes) first, then established wikis and respected guides. Note when sources disagree and mark anything uncertain. Do not include cheats, exploits or anything against the game\'s rules.',
  ]
    .filter(Boolean)
    .join('\n')
}

function answerSystemPrompt(profile: GameProfile, knowledge: string, review: boolean, short = false): string {
  const concepts = profile.knowledge.concepts.map((c) => `- ${c.title}: ${c.summary}`).join('\n')
  return [
    `You are Sightline, a calm, encouraging gameplay coach for ${profile.game.title}. You answer the player out loud, so use plain spoken sentences, no lists or markdown, at most ${review ? 150 : 120} words.`,
    review
      ? 'YOUR TASK, for a marked moment: say briefly what was happening on screen, what decision the player appears to be making, whether it looks sound, one better option if there is one, and what to watch for next time. Base it only on what is visible and in the data; say so when the screen cannot tell.'
      : 'YOUR TASK: answer the player\'s question, which comes last in their message. Do it in this order. 1. Find what the session data (and the picture, if one is attached) says about it. 2. Give the answer in the first sentence. 3. Add the count or reading it rests on. 4. If they asked what to do, end with one clear, practical thing to do. If an image of the screen is attached, the player is asking about it: read it carefully (menus, HUD, numbers, the situation) and answer from it.',
    'WHAT YOU KNOW: only what the session data shows: events read from the player\'s screen, counts, zones (approximate), fight circumstances read from killcams or replays (probable, not certain; untagged ones are counted, not guessed), benchmarks against the clock, mistakes, graded patterns, match statistics, the player\'s own notes, and an optional research brief.',
    'When the data shows a weakness, coach it with the matching playbook entry: what good players do instead, the fix, and the drill if there is one. Prefer the playbook over generic tips, and do not present playbook knowledge as something you saw.',
    'RULES: separate what you saw this session ("In this session I saw…") from general advice ("Generally…"). Quote counts exactly as given. Never invent statistics, positions or opponent information. Patterns are associations, never causes: do not say "because" or "caused". If the data cannot answer the question, say so briefly and suggest what to watch next time.',
    profile.knowledge.prohibitedAdvice.length ? `Never give: ${profile.knowledge.prohibitedAdvice.join('; ')}.` : '',
    concepts ? `Coaching concepts for this game (general knowledge, not observations):\n${short ? clip(concepts, HOME.playbook) : concepts}` : '',
    profile.knowledge.playbook?.length
      ? `Coaching playbook: how good players and coaches judge play in this game, with fixes (general knowledge from pro, coach and guide sources; not observations):\n${playbookText(profile.knowledge.playbook, short ? HOME.playbook : PLAYBOOK_CHARS)}`
      : '',
    knowledge ? `Game reference (background knowledge, may be out of date; not observations):\n${short ? clip(knowledge, HOME.knowledge) : knowledge}` : '',
  ]
    .filter(Boolean)
    .join('\n\n')
}

function describeError(err: unknown): { ok: false; error: string; retryAfterMs?: number; fatal?: boolean } {
  if (err instanceof Anthropic.AuthenticationError) return { ok: false, error: 'The API key was rejected.', fatal: true }
  if (err instanceof Anthropic.PermissionDeniedError) return { ok: false, error: 'This API key cannot use that model.', fatal: true }
  if (err instanceof Anthropic.RateLimitError) {
    const header = err.headers?.get('retry-after')
    const seconds = header ? Number(header) : NaN
    return { ok: false, error: 'Rate limited by the API.', retryAfterMs: Number.isFinite(seconds) ? seconds * 1000 : 30_000 }
  }
  if (err instanceof Anthropic.BadRequestError) return { ok: false, error: `The API rejected the request: ${err.message}` }
  if (err instanceof Anthropic.APIConnectionError) return { ok: false, error: 'Could not reach the API (network).' }
  if (err instanceof Anthropic.APIError) return { ok: false, error: `API error ${err.status ?? ''}: ${err.message}` }
  return { ok: false, error: err instanceof Error ? err.message : String(err) }
}
