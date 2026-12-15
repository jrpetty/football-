// A local AI the player runs themselves (Ollama, LM Studio, llama.cpp, vLLM, Jan…), spoken to over the
// OpenAI-style /v1/chat/completions that all of them offer. Main process only. The address is checked to be
// this computer or a private network (shared/cloud.ts localAiUrl) before every call, so screen pictures and
// questions never go to the internet this way. Nothing here touches the game.

import type { z } from 'zod/v4'
import { z as zod } from 'zod/v4'
import { localAiUrl, type CompanionBlock, type CompanionMessage } from '../../shared/cloud.ts'

export type LocalResult<T> = ({ ok: true } & T) | { ok: false; error: string; fatal?: boolean; retryAfterMs?: number }

type Part = { type: 'text'; text: string } | { type: 'image_url'; image_url: { url: string } }
type ChatMessage =
  | { role: 'system' | 'user'; content: string | Part[] }
  | { role: 'assistant'; content: string | null; tool_calls?: { id: string; type: 'function'; function: { name: string; arguments: string } }[] }
  | { role: 'tool'; tool_call_id: string; content: string }

export interface LocalTool {
  readonly name: string
  readonly description: string
  readonly input_schema: unknown
}

interface ChatReply {
  readonly text: string
  readonly toolCalls: { id: string; name: string; input: Record<string, unknown> }[]
  readonly finish: string | null
}

/** Local models are slower than the cloud: a screen reading may take a while on a home GPU. */
const TIMEOUT_MS = 120_000

export class LocalAi {
  private readonly baseUrl: string
  private readonly fetchImpl: typeof fetch

  constructor(baseUrl: string, fetchImpl: typeof fetch = fetch) {
    this.baseUrl = baseUrl
    this.fetchImpl = fetchImpl
  }

  private base(): string | null {
    return localAiUrl(this.baseUrl)
  }

  /** The models the server has (GET /models), to check it is there and to pick from. */
  async models(): Promise<LocalResult<{ models: string[] }>> {
    const base = this.base()
    if (!base) return { ok: false, error: 'The local AI address must be this computer or your home network.', fatal: true }
    try {
      const res = await this.fetchImpl(`${base}/models`, { signal: AbortSignal.timeout(10_000) })
      if (!res.ok) return { ok: false, error: `The local AI answered ${res.status}. Check the address (it usually ends in /v1).` }
      const body = (await res.json()) as { data?: { id?: unknown }[]; models?: { name?: unknown; model?: unknown }[] }
      const ids = (body.data ?? []).map((m) => m.id).concat((body.models ?? []).map((m) => m.name ?? m.model))
      return { ok: true, models: ids.filter((x): x is string => typeof x === 'string').slice(0, 200) }
    } catch (err) {
      return { ok: false, error: reach(err) }
    }
  }

  /** Text (and a picture) in, structured JSON out, checked against the schema. */
  async json<S extends z.ZodType>(model: string, system: string, user: string, schema: S, image: string | null, clean: (raw: unknown) => unknown = (x) => x): Promise<LocalResult<{ value: z.infer<S> }>> {
    const jsonSchema = zod.toJSONSchema(schema, { target: 'draft-7' }) as Record<string, unknown>
    const ask = (format: boolean) =>
      this.chat(
        model,
        [
          { role: 'system', content: `${system}\n\nReply with one JSON object only, no other text, matching this JSON schema:\n${JSON.stringify(jsonSchema)}` },
          { role: 'user', content: image ? [{ type: 'image_url', image_url: { url: `data:image/jpeg;base64,${image}` } }, { type: 'text', text: user }] : user },
        ],
        format ? { response_format: { type: 'json_schema', json_schema: { name: 'reply', schema: jsonSchema } } } : {},
      )
    let r = await ask(true)
    // Some servers do not take a schema: ask again with it in the instructions only.
    if (!r.ok && /\b(400|422)\b/.test(r.error)) r = await ask(false)
    if (!r.ok) return r
    const raw = parseJson(r.text)
    if (raw === undefined) return { ok: false, error: 'The local AI did not reply with JSON.' }
    const parsed = schema.safeParse(clean(raw))
    return parsed.success ? { ok: true, value: parsed.data } : { ok: false, error: 'The local AI reply did not match what was asked for.' }
  }

  /** A plain answer (with a picture when there is one). */
  async text(model: string, system: string, user: string, image: string | null): Promise<LocalResult<{ text: string }>> {
    const r = await this.chat(model, [
      { role: 'system', content: system },
      { role: 'user', content: image ? [{ type: 'image_url', image_url: { url: `data:image/jpeg;base64,${image}` } }, { type: 'text', text: user }] : user },
    ])
    if (!r.ok) return r
    const text = stripThinking(r.text)
    return text ? { ok: true, text } : { ok: false, error: 'The local AI gave an empty answer.' }
  }

  /** One turn of the Companion: the AI answers or asks for the app's tools (the renderer runs them). */
  async companion(model: string, system: string, tools: readonly LocalTool[], messages: readonly CompanionMessage[]): Promise<LocalResult<{ content: CompanionBlock[]; stop: string | null }>> {
    const withTools = await this.chat(model, [{ role: 'system', content: system }, ...toOpenAi(messages)], {
      tools: tools.map((t) => ({ type: 'function', function: { name: t.name, description: t.description, parameters: t.input_schema } })),
    })
    // A model without tool use: answer from what it knows instead.
    const r = !withTools.ok && /\b(400|422)\b/.test(withTools.error) ? await this.chat(model, [{ role: 'system', content: system }, ...toOpenAi(messages, true)]) : withTools
    if (!r.ok) return r
    const text = stripThinking(r.text)
    const content: CompanionBlock[] = [...(text ? [{ type: 'text' as const, text }] : []), ...r.toolCalls.map((c) => ({ type: 'tool_use' as const, ...c }))]
    if (!content.length) return { ok: false, error: 'The local AI gave an empty answer.' }
    return { ok: true, content, stop: r.toolCalls.length ? 'tool_use' : 'end_turn' }
  }

  private async chat(model: string, messages: ChatMessage[], extra: Record<string, unknown> = {}): Promise<LocalResult<ChatReply>> {
    const base = this.base()
    if (!base) return { ok: false, error: 'The local AI address must be this computer or your home network.', fatal: true }
    if (!model) return { ok: false, error: 'Pick a local model in Settings.', fatal: true }
    try {
      const res = await this.fetchImpl(`${base}/chat/completions`, {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ model, messages, stream: false, temperature: 0.2, ...extra }),
        signal: AbortSignal.timeout(TIMEOUT_MS),
      })
      if (res.status === 429) return { ok: false, error: 'The local AI is busy.', retryAfterMs: 10_000 }
      if (!res.ok) {
        const detail = (await res.text().catch(() => '')).replace(/\s+/g, ' ').slice(0, 200)
        return { ok: false, error: `The local AI answered ${res.status}${detail ? `: ${detail}` : ''}`, ...(res.status === 404 ? { fatal: true } : {}) }
      }
      const body = (await res.json()) as {
        choices?: { message?: { content?: unknown; tool_calls?: { id?: unknown; function?: { name?: unknown; arguments?: unknown } }[] }; finish_reason?: unknown }[]
      }
      const choice = body.choices?.[0]
      const msg = choice?.message
      const text = typeof msg?.content === 'string' ? msg.content : ''
      const toolCalls = (msg?.tool_calls ?? []).flatMap((c, i) => {
        const name = typeof c.function?.name === 'string' ? c.function.name : null
        if (!name) return []
        const args = c.function?.arguments
        const input = typeof args === 'string' ? parseJson(args) : args
        return [{ id: typeof c.id === 'string' && c.id ? c.id.slice(0, 100) : `call_${Date.now().toString(36)}_${i}`, name: name.slice(0, 64), input: input && typeof input === 'object' ? (input as Record<string, unknown>) : {} }]
      })
      return { ok: true, text, toolCalls, finish: typeof choice?.finish_reason === 'string' ? choice.finish_reason : null }
    } catch (err) {
      return { ok: false, error: reach(err) }
    }
  }
}

/** The Companion's conversation in the OpenAI shape (tool uses as tool_calls, results as tool messages). */
export function toOpenAi(messages: readonly CompanionMessage[], textOnly = false): ChatMessage[] {
  const out: ChatMessage[] = []
  for (const m of messages) {
    if (typeof m.content === 'string') {
      out.push({ role: m.role, content: m.content })
      continue
    }
    const text = m.content.flatMap((b) => (b.type === 'text' ? [b.text] : [])).join('\n')
    if (m.role === 'assistant') {
      const calls = m.content.flatMap((b) => (b.type === 'tool_use' ? [{ id: b.id, type: 'function' as const, function: { name: b.name, arguments: JSON.stringify(b.input) } }] : []))
      if (textOnly) {
        if (text) out.push({ role: 'assistant', content: text })
      } else out.push({ role: 'assistant', content: text || null, ...(calls.length ? { tool_calls: calls } : {}) })
      continue
    }
    for (const b of m.content) {
      if (b.type !== 'tool_result') continue
      if (textOnly) out.push({ role: 'user', content: `(The app's data: ${b.content})` })
      else out.push({ role: 'tool', tool_call_id: b.tool_use_id, content: b.content })
    }
    if (text) out.push({ role: 'user', content: text })
  }
  return out
}

/** The JSON in a reply: the whole of it, or inside a ``` block, or from the first { to the last }. */
export function parseJson(text: string): unknown {
  const t = stripThinking(text)
  const tries = [t, t.match(/```(?:json)?\s*([\s\S]*?)```/)?.[1] ?? '', t.slice(t.indexOf('{'), t.lastIndexOf('}') + 1)]
  for (const s of tries) {
    if (!s.trim()) continue
    try {
      return JSON.parse(s)
    } catch {
      /* the next way */
    }
  }
  return undefined
}

/** Reasoning models write their thinking in <think> tags first: only the answer is wanted. */
function stripThinking(text: string): string {
  return text.replace(/<think>[\s\S]*?<\/think>/gi, '').trim()
}

function reach(err: unknown): string {
  const name = err instanceof Error ? err.name : ''
  if (name === 'TimeoutError' || name === 'AbortError') return 'The local AI took too long to answer.'
  return 'Could not reach the local AI. Is it running, and is the address right?'
}
