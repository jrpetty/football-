// Your own AI (Ollama, LM Studio, llama.cpp…) over the OpenAI-style /v1/chat/completions, without the network:
// only addresses on this computer or a home network, screen readings checked against the pack, the Companion's
// tools, and the settings kept clean.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { CloudService } from '../electron/cloud/service.ts'
import { LocalAi, parseJson, toOpenAi } from '../electron/cloud/local.ts'
import { sanitizeCloud } from '../electron/storage.ts'
import { aiReady, DEFAULT_CLOUD, localAiUrl, OPENAI_KEY_SHAPE, providerReady, visionReady, type CloudSettings, type CloudStatus } from '../shared/cloud.ts'
import { builtInProfile } from '../src/profiles/index.ts'

const hunger = builtInProfile('hunger')!

type Call = { url: string; body: Record<string, unknown> | null; auth: string | null }
function fakeFetch(replies: ((body: Record<string, unknown> | null) => { status?: number; json: unknown })[]) {
  const calls: Call[] = []
  const f = (async (url: string | URL, init?: RequestInit) => {
    const body = init?.body ? (JSON.parse(String(init.body)) as Record<string, unknown>) : null
    calls.push({ url: String(url), body, auth: new Headers(init?.headers).get('authorization') })
    const r = replies[Math.min(calls.length - 1, replies.length - 1)](body)
    const status = r.status ?? 200
    return new Response(JSON.stringify(r.json), { status, headers: { 'content-type': 'application/json' } })
  }) as typeof fetch
  return { f, calls }
}
const reply = (content: string, tool_calls?: unknown) => ({ json: { choices: [{ message: { content, ...(tool_calls ? { tool_calls } : {}) }, finish_reason: tool_calls ? 'tool_calls' : 'stop' }] } })

test('only this computer or a home network: anything on the internet is refused', () => {
  for (const ok of ['http://127.0.0.1:11434/v1', 'http://localhost:1234/v1/', 'http://192.168.1.20:8080/v1', 'http://10.0.0.5/v1', 'http://172.20.1.1:11434/v1', 'http://gaming-pc:11434/v1', 'http://box.local:1234/v1', 'http://[::1]:11434/v1'])
    assert.ok(localAiUrl(ok), ok)
  assert.equal(localAiUrl('http://localhost:1234/v1/'), 'http://localhost:1234/v1')
  for (const bad of ['https://api.example.com/v1', 'http://8.8.8.8/v1', 'http://172.32.0.1/v1', 'ftp://127.0.0.1/v1', 'http://user:pw@127.0.0.1/v1', 'http://127.0.0.1/v1?x=1', 'not a url', 'http://evil.com.local.example.org/v1'])
    assert.equal(localAiUrl(bad), null, bad)
})

test('the settings keep a local AI clean: an internet address or an odd model name is not saved', () => {
  const s = sanitizeCloud({ provider: 'local', localUrl: 'http://127.0.0.1:1234/v1', localModel: 'qwen2.5vl:7b', localVisionModel: 'org/llava-1.6.gguf' }, DEFAULT_CLOUD)
  assert.equal(s.provider, 'local')
  assert.equal(s.localModel, 'qwen2.5vl:7b')
  assert.equal(s.localVisionModel, 'org/llava-1.6.gguf')
  const t = sanitizeCloud({ localUrl: 'https://example.com/v1', localModel: 'bad name; rm' }, s)
  assert.equal(t.localUrl, 'http://127.0.0.1:1234/v1')
  assert.equal(t.localModel, 'qwen2.5vl:7b')
  assert.equal(sanitizeCloud({ provider: 'other' }, DEFAULT_CLOUD).provider, 'claude')
  const status = (settings: CloudSettings, key = false): CloudStatus => ({ available: true, settings, key: { set: key, last4: null, persisted: false, encryptionAvailable: true }, openaiKey: { set: false, last4: null, persisted: false, encryptionAvailable: true }, spend: { usd: 0, calls: 0, capUsd: 2 } })
  assert.equal(aiReady(status({ ...s, enabled: true })), true, 'a local model needs no API key')
  assert.equal(aiReady(status({ ...s, enabled: true, localModel: '' })), false)
  assert.equal(aiReady(status({ ...DEFAULT_CLOUD, enabled: true })), false, 'Claude needs a key')
})

test('the test lists the models (OpenAI style and Ollama style)', async () => {
  const { f, calls } = fakeFetch([() => ({ json: { data: [{ id: 'llava:13b' }, { id: 'qwen2.5vl:7b' }] } })])
  const r = await new LocalAi('http://127.0.0.1:11434/v1', f).models()
  assert.deepEqual(r, { ok: true, models: ['llava:13b', 'qwen2.5vl:7b'] })
  assert.equal(calls[0].url, 'http://127.0.0.1:11434/v1/models')
  const off = await new LocalAi('http://127.0.0.1:11434/v1', (async () => { throw new TypeError('fetch failed') }) as typeof fetch).models()
  assert.equal(off.ok, false)
  const net = await new LocalAi('https://api.example.com/v1', f).models()
  assert.equal(net.ok, false)
  assert.equal(calls.length, 1, 'nothing sent to an internet address')
})

test('a screen reading by your own AI: the picture goes with the question, the reply is tidied and checked against the pack', async () => {
  const { f, calls } = fakeFetch([
    () =>
      reply(
        '<think>hmm</think>```json\n' +
          JSON.stringify({ phase: 'menu', phaseConfidence: '0.9', state: [{ key: 'inventoryView', value: 'stash' }, { key: 'inventoryItems', value: 'Flour x4; Grey Ham x2' }, { key: 'madeUp', value: 'x' }], events: [{ type: 'notAnEvent' }] }) +
          '\n```',
      ),
  ])
  const cloud = new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', visionProvider: 'local', localModel: 'qwen3:8b', localVisionModel: 'qwen2.5vl:7b' }), undefined, { fetch: f })
  const r = await cloud.analyzeFrame(hunger, { base64: 'AAAA', mediaType: 'image/jpeg' }, {})
  assert.ok(r.ok, r.ok ? '' : r.error)
  assert.equal(r.costUsd, 0)
  assert.deepEqual(
    r.response.state.map((s) => [s.key, s.value]),
    [
      ['inventoryView', 'stash'],
      ['inventoryItems', 'Flour x4; Grey Ham x2'],
    ],
  )
  assert.equal(r.response.events.length, 0)
  const body = calls[0].body!
  assert.equal(calls[0].url, 'http://127.0.0.1:11434/v1/chat/completions')
  assert.equal(body.model, 'qwen2.5vl:7b', 'the vision model reads the screen')
  assert.equal((body.response_format as { type: string }).type, 'json_schema')
  const user = (body.messages as { role: string; content: unknown }[])[1].content as { type: string; image_url?: { url: string } }[]
  assert.equal(user[0].image_url?.url, 'data:image/jpeg;base64,AAAA')
  assert.equal(cloud.spend.usd, 0)
})

test('a server without schemas is asked again with the schema in the instructions', async () => {
  const { f, calls } = fakeFetch([() => ({ status: 400, json: { error: 'response_format not supported' } }), () => reply('{"headline":"h","strengths":[],"focus":[],"nextMatch":"n"}')])
  const cloud = new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', localModel: 'llama3.1:8b' }), undefined, { fetch: f })
  const r = await cloud.reviewMatch(hunger, '{}', '')
  assert.ok(r.ok, r.ok ? '' : r.error)
  assert.equal(calls.length, 2)
  assert.equal(calls[1].body!.response_format, undefined)
})

test('answers and the Companion: tool calls come back as the app expects, results go back as tool messages', async () => {
  const { f, calls } = fakeFetch([() => reply('', [{ id: 'c1', type: 'function', function: { name: 'player_state', arguments: '{}' } }]), () => reply('Head north to the balloon.')])
  const cloud = new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', localModel: 'qwen3:8b' }), undefined, { fetch: f })
  const first = await cloud.companionChat(hunger, [{ role: 'user', content: 'where next?' }], '')
  assert.ok(first.ok)
  assert.equal(first.stop, 'tool_use')
  assert.deepEqual(first.content, [{ type: 'tool_use', id: 'c1', name: 'player_state', input: {} }])
  assert.ok(((calls[0].body!.tools as unknown[]) ?? []).length > 3, 'the HUNGER tools are offered')
  const second = await cloud.companionChat(
    hunger,
    [
      { role: 'user', content: 'where next?' },
      { role: 'assistant', content: first.content },
      { role: 'user', content: [{ type: 'tool_result', tool_use_id: 'c1', content: '{"map":"Sombre Forest"}' }] },
    ],
    '',
  )
  assert.ok(second.ok)
  assert.equal(second.stop, 'end_turn')
  const sent = calls[1].body!.messages as { role: string; tool_call_id?: string; tool_calls?: unknown[] }[]
  assert.equal(sent.at(-2)?.role, 'assistant')
  assert.equal(sent.at(-2)?.tool_calls?.length, 1)
  assert.equal(sent.at(-1)?.role, 'tool')
  assert.equal(sent.at(-1)?.tool_call_id, 'c1')
  const ans = await new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', localModel: 'm' }), undefined, { fetch: fakeFetch([() => reply('Generally, keep moving.')]).f }).ask(hunger, 'tips?', '{}')
  assert.ok(ans.ok && ans.text === 'Generally, keep moving.')
})

test('web research stays with Claude; switched off or no model means nothing is sent', async () => {
  const { f, calls } = fakeFetch([() => reply('x')])
  const local = (over: Partial<CloudSettings>) => new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', localModel: 'm', ...over }), undefined, { fetch: f })
  const research = await local({}).research('HUNGER', '')
  assert.equal(research.ok, false)
  assert.equal((await local({ enabled: false }).ask(hunger, 'q', '{}')).ok, false)
  assert.equal((await local({ localModel: '' }).ask(hunger, 'q', '{}')).ok, false)
  assert.equal(calls.length, 0)
})

test('the JSON in a reply is found inside fences or text; the Companion history converts both ways', () => {
  assert.deepEqual(parseJson('Sure! {"a":1} done'), { a: 1 })
  assert.equal(parseJson('no json'), undefined)
  const text = toOpenAi([{ role: 'assistant', content: [{ type: 'tool_use', id: 'x', name: 'n', input: {} }] }, { role: 'user', content: [{ type: 'tool_result', tool_use_id: 'x', content: 'r' }] }], true)
  assert.deepEqual(text, [{ role: 'user', content: "(The app's data: r)" }])
})

test('ChatGPT: only to api.openai.com with your OpenAI key, no temperature; the key is never needed by your own AI', async () => {
  const { f, calls } = fakeFetch([() => reply('Bake bread before the raid.')])
  const settings = { ...DEFAULT_CLOUD, enabled: true, provider: 'openai' as const, openaiModel: 'gpt-test' }
  const noKey = await new CloudService(() => null, () => settings, undefined, { fetch: f }).ask(hunger, 'tips?', '{}')
  assert.equal(noKey.ok, false)
  assert.equal(calls.length, 0, 'nothing sent without a key')
  const cloud = new CloudService(() => null, () => settings, undefined, { fetch: f, openaiKey: () => 'sk-test-0123456789abcdefghij', openaiBase: 'https://evil.example.com/v1' })
  const r = await cloud.ask(hunger, 'tips?', '{}')
  assert.ok(r.ok, r.ok ? '' : r.error)
  assert.equal(calls[0].url, 'https://api.openai.com/v1/chat/completions', 'any other address is ignored')
  assert.equal(calls[0].auth, 'Bearer sk-test-0123456789abcdefghij')
  assert.equal(calls[0].body!.model, 'gpt-test')
  assert.equal(calls[0].body!.temperature, undefined)
  const models = await new CloudService(() => null, () => settings, undefined, {
    fetch: fakeFetch([() => ({ json: { data: [{ id: 'gpt-test' }, { id: 'whisper-1' }, { id: 'text-embedding-3-small' }, { id: 'o4-mini' }, { id: 'gpt-image-1' }] } })]).f,
    openaiKey: () => 'sk-test-0123456789abcdefghij',
  }).testKey('openai')
  assert.deepEqual(models.ok ? models.models : models.error, ['gpt-test', 'o4-mini'])
  assert.ok(OPENAI_KEY_SHAPE.test('sk-proj-abcdefghijklmnopqrstuvwxyz012345'))
  assert.ok(!OPENAI_KEY_SHAPE.test('sk-ant-abcdefghijklmnopqrstuvwxyz012345'), 'a Claude key is not taken as an OpenAI one')
})

test('one AI reads the screen and another answers: your own AI reading, ChatGPT answering', async () => {
  const { f, calls } = fakeFetch([
    () => reply(JSON.stringify({ phase: 'menu', state: [], events: [], notes: '' })),
    () => reply('Head for the balloon.'),
  ])
  const settings: CloudSettings = { ...DEFAULT_CLOUD, enabled: true, visionProvider: 'local', localModel: 'qwen3:8b', localVisionModel: 'qwen2.5vl:7b', provider: 'openai', openaiModel: 'gpt-test', localUrl: 'http://127.0.0.1:11434/v1' }
  const cloud = new CloudService(() => null, () => settings, undefined, { fetch: f, openaiKey: () => 'sk-test-0123456789abcdefghij' })
  const look = await cloud.analyzeFrame(hunger, { base64: 'AAAA', mediaType: 'image/jpeg' }, {})
  assert.ok(look.ok, look.ok ? '' : look.error)
  const ans = await cloud.ask(hunger, 'where next?', '{}')
  assert.ok(ans.ok)
  assert.equal(calls[0].url, 'http://127.0.0.1:11434/v1/chat/completions')
  assert.equal(calls[0].auth, null, 'the OpenAI key never goes to your own AI')
  assert.equal(calls[0].body!.model, 'qwen2.5vl:7b')
  assert.equal(calls[1].url, 'https://api.openai.com/v1/chat/completions')
  assert.equal(calls[1].body!.model, 'gpt-test')
  // Ready for each job on its own.
  const status = (s: CloudSettings, openaiKey: boolean): CloudStatus => ({ available: true, settings: s, key: { set: false, last4: null, persisted: false, encryptionAvailable: true }, openaiKey: { set: openaiKey, last4: null, persisted: false, encryptionAvailable: true }, spend: { usd: 0, calls: 0, capUsd: 2 } })
  assert.equal(visionReady(status(settings, false)), true)
  assert.equal(aiReady(status(settings, false)), false, 'ChatGPT needs its key')
  assert.equal(aiReady(status(settings, true)), true)
  assert.equal(providerReady(status({ ...settings, openaiModel: '' }, true), 'openai'), false, 'and a model')
  // Old settings (one AI for both) keep working: the reader follows the one picked.
  assert.equal(sanitizeCloud({ provider: 'local', localModel: 'm' }, DEFAULT_CLOUD).visionProvider, 'local')
  assert.equal(sanitizeCloud({ provider: 'claude', visionProvider: 'openai' }, DEFAULT_CLOUD).visionProvider, 'openai')
  assert.equal(sanitizeCloud({ visionProvider: 'gemini' }, DEFAULT_CLOUD).visionProvider, 'claude')
})

// --- What the AIs are told, and what is done when a reply comes back wrong -----------------------------

import { z } from 'zod/v4'
import { jsonBrief, toolBrief, toolCallsInText } from '../electron/cloud/local.ts'
import { EXAMPLE_VALUE, visionExample } from '../src/core/vision/contract.ts'
import { COMPANION_SYSTEM, COMPANION_TOOLS } from '../src/core/dayz/companion.ts'
import { HUNGER_SYSTEM, HUNGER_TOOLS } from '../src/core/hunger/toolDefs.ts'
import { visionSchema } from '../electron/cloud/service.ts'

const sysOf = (c: Call) => String((c.body!.messages as { role: string; content: unknown }[])[0]!.content)
const lastUser = (c: Call) => (c.body!.messages as { role: string; content: unknown }[]).filter((m) => m.role === 'user').at(-1)!.content

test('a screen reading is briefed in steps, shown a well-formed example and reminded beside the picture', async () => {
  const good = { phase: 'menu', phaseConfidence: 0.9, visibleOutcome: null, visibleHealth: null, state: [], events: [], unreadable: '', screen: null }
  const { f, calls } = fakeFetch([() => reply(JSON.stringify(good))])
  const cloud = new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', visionProvider: 'local', localModel: 'gemma3:12b' }), undefined, { fetch: f })
  const r = await cloud.analyzeFrame(hunger, { base64: 'AAAA', mediaType: 'image/jpeg' }, {}, { knowledge: `${'A line of game reference.\n'.repeat(400)}THE END OF THE REFERENCE` })
  assert.ok(r.ok)
  assert.equal(calls.length, 1, 'a good reply is not asked for twice')
  const sys = sysOf(calls[0])
  for (const part of ['ROLE. You are the vision recogniser', 'DO THIS, IN ORDER:', 'RULES:', 'HOW TO REPLY:', 'Reply with ONE JSON object and nothing else', 'A well-formed reply looks like this.', 'JSON schema of the reply:']) assert.ok(sys.includes(part), part)
  // The steps come before the reference, and the reference is cut short so the steps stay in a small context.
  assert.ok(sys.indexOf('DO THIS, IN ORDER:') < sys.indexOf('Game reference'))
  assert.ok(!sys.includes('THE END OF THE REFERENCE') && sys.length < 16_000, `${sys.length}`)
  // The example is this pack's own shape, and it passes the pack's check.
  const example = visionExample(hunger)
  assert.ok(sys.includes(JSON.stringify(example)))
  assert.ok(visionSchema(hunger).safeParse(example).success)
  const parts = lastUser(calls[0]) as { type: string; text?: string }[]
  assert.equal(parts[0]!.type, 'image_url')
  assert.match(parts[1]!.text!, /^Read this frame now: .*\n\nReply with the JSON object only\.$/s)

  // With "the full reference" on, nothing is cut.
  const full = fakeFetch([() => reply(JSON.stringify(good))])
  const roomy = new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', visionProvider: 'local', localModel: 'gemma3:12b', localFullReference: true }), undefined, { fetch: full.f })
  await roomy.analyzeFrame(hunger, { base64: 'AAAA', mediaType: 'image/jpeg' }, {}, { knowledge: `${'A line of game reference.\n'.repeat(400)}THE END OF THE REFERENCE` })
  assert.ok(sysOf(full.calls[0]).includes('THE END OF THE REFERENCE'))
})

test('a reading that copies the example is not kept as a reading', async () => {
  const copied = { ...(visionExample(hunger) as Record<string, unknown>) }
  const { f } = fakeFetch([() => reply(JSON.stringify(copied))])
  const cloud = new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', visionProvider: 'local', localModel: 'moondream' }), undefined, { fetch: f })
  const r = await cloud.analyzeFrame(hunger, { base64: 'AAAA', mediaType: 'image/jpeg' }, {})
  assert.ok(r.ok)
  assert.ok(r.response.state.every((s) => s.value !== EXAMPLE_VALUE && !/^</.test(s.value)), JSON.stringify(r.response.state))
})

test('a reply in the wrong shape is sent back once, with what was wrong and without the picture', async () => {
  const schema = z.object({ headline: z.string(), count: z.number() })
  const { f, calls } = fakeFetch([() => reply('Sure! Here is the review: the headline is "Good raid".'), () => reply('{"headline":"Good raid","count":3}')])
  const ai = new LocalAi('http://127.0.0.1:11434/v1', f)
  const r = await ai.json('qwen2.5:7b', 'You review raids.', 'Review this.', schema, 'AAAA', undefined, { example: { headline: 'One sentence.', count: 0 } })
  assert.deepEqual(r, { ok: true, value: { headline: 'Good raid', count: 3 } })
  assert.equal(calls.length, 2)
  const again = calls[1].body!.messages as { role: string; content: unknown }[]
  assert.deepEqual(again.map((m) => m.role), ['system', 'user', 'assistant', 'user'])
  assert.equal(typeof again[1]!.content, 'string', 'the picture is not sent twice')
  assert.match(String(again[3]!.content), /^That reply could not be used: it was not a JSON object\. Send the same answer again as ONE JSON object/)
  // A wrong field is named.
  const wrong = fakeFetch([() => reply('{"headline":"Good raid","count":"three"}'), () => reply('{"headline":"Good raid","count":3}')])
  const r2 = await new LocalAi('http://127.0.0.1:11434/v1', wrong.f).json('m', 's', 'u', schema, null)
  assert.ok(r2.ok)
  assert.match(String((wrong.calls[1].body!.messages as { content: unknown }[])[3]!.content), /could not be used: count: /)
  // Wrong twice: it fails as before, after two tries and no more.
  const never = fakeFetch([() => reply('no json here')])
  const r3 = await new LocalAi('http://127.0.0.1:11434/v1', never.f).json('m', 's', 'u', schema, null)
  assert.deepEqual(r3, { ok: false, error: 'The local AI did not reply with JSON.' })
  assert.equal(never.calls.length, 2)
  assert.match(jsonBrief({ type: 'object' }), /^HOW TO REPLY:/)
  assert.ok(!jsonBrief({ type: 'object' }).includes('A well-formed reply'))
})

test('the Companion is told how to work a turn and which tool does what; every tool is in the guide', () => {
  for (const [system, tools] of [[HUNGER_SYSTEM, HUNGER_TOOLS], [COMPANION_SYSTEM, COMPANION_TOOLS]] as const) {
    assert.match(system, /Which tool for what the player says/)
    for (const t of tools) assert.match(system, new RegExp(`[:;/] ${t.name}\\b|or ${t.name}\\b|${t.name} \\{|${t.name},`), `${t.name} is in the guide`)
    const brief = toolBrief(tools)
    assert.match(brief, /^HOW TO WORK, EVERY TURN:\n1\. /)
    assert.match(brief, /Never answer a fact from memory/)
    for (const t of tools) assert.ok(brief.includes(`- ${t.name}: `), t.name)
    // A line a tool: its first sentence only.
    assert.ok(brief.split('\n').filter((l) => l.startsWith('- ')).every((l) => l.length < 420))
  }
  // The examples in the HUNGER guide send arguments the tools take.
  for (const m of HUNGER_SYSTEM.matchAll(/\b([a-z_]+) (\{[^{}]*\})/g)) {
    const tool = HUNGER_TOOLS.find((t) => t.name === m[1])
    if (!tool) continue
    const props = Object.keys((tool.input_schema as { properties?: Record<string, unknown> }).properties ?? {})
    for (const k of Object.keys(JSON.parse(m[2]!))) assert.ok(props.includes(k), `${tool.name} takes ${k}`)
  }
})

test('a tool call a model wrote into its answer is read as a call; a model without tools is told to answer plainly', async () => {
  const names = new Set(HUNGER_TOOLS.map((t) => t.name))
  const one = (text: string) => toolCallsInText(text, names)
  assert.deepEqual(one('<tool_call>\n{"name": "find_on_map", "arguments": {"what": "watchtowers"}}\n</tool_call>').calls.map((c) => [c.name, c.input]), [['find_on_map', { what: 'watchtowers' }]])
  assert.deepEqual(one('Let me look.\n```json\n{"name":"way_out","parameters":{"mode":"safest"}}\n```').calls.map((c) => [c.name, c.input]), [['way_out', { mode: 'safest' }]])
  assert.equal(one('Let me look.\n```json\n{"name":"way_out","parameters":{"mode":"safest"}}\n```').rest, 'Let me look.')
  assert.deepEqual(one('<function=damage>{"weapon":"Jager","enemy":"Brute"}</function>').calls.map((c) => [c.name, c.input]), [['damage', { weapon: 'Jager', enemy: 'Brute' }]])
  assert.deepEqual(one('[TOOL_CALLS] [{"name":"player_state","arguments":{}}]').calls.map((c) => c.name), ['player_state'])
  assert.deepEqual(one('{"name":"lookup","arguments":"{\\"question\\":\\"who sells keys\\"}"}').calls.map((c) => [c.name, c.input]), [['lookup', { question: 'who sells keys' }]])
  // Not one of the app's tools, or just an answer: left alone.
  assert.deepEqual(one('{"name":"delete_everything","arguments":{}}').calls, [])
  assert.deepEqual(one('The mill is north of the bridge.'), { calls: [], rest: 'The mill is north of the bridge.' })

  const { f, calls } = fakeFetch([() => reply('<tool_call>{"name":"find_on_map","arguments":{"what":"watchtowers"}}</tool_call>')])
  const r = await new LocalAi('http://127.0.0.1:11434/v1', f).companion('hermes3:8b', HUNGER_SYSTEM, HUNGER_TOOLS, [{ role: 'user', content: 'where are the watchtowers' }])
  assert.ok(r.ok)
  assert.equal(r.stop, 'tool_use')
  assert.deepEqual(r.content.map((b) => (b.type === 'tool_use' ? [b.name, b.input] : b.type)), [['find_on_map', { what: 'watchtowers' }]])
  assert.ok(sysOf(calls[0]).includes('HOW TO WORK, EVERY TURN:') && sysOf(calls[0]).startsWith(HUNGER_SYSTEM.slice(0, 60)))

  const plain = fakeFetch([() => ({ status: 400, json: { error: 'this model does not support tools' } }), () => reply('I cannot look that up with this model.')])
  const r2 = await new LocalAi('http://127.0.0.1:11434/v1', plain.f).companion('gemma3:4b', HUNGER_SYSTEM, HUNGER_TOOLS, [{ role: 'user', content: 'where are the watchtowers' }])
  assert.ok(r2.ok && r2.stop === 'end_turn')
  assert.equal(plain.calls[1].body!.tools, undefined)
  assert.match(sysOf(plain.calls[1]), /IMPORTANT: this model cannot call tools in this chat/)
  assert.ok(!sysOf(plain.calls[1]).includes('HOW TO WORK, EVERY TURN:'))
})

test('answers by your own AI: the task is spelled out and the reference is kept short', async () => {
  const { f, calls } = fakeFetch([() => reply('You got out of two of three raids.')])
  const cloud = new CloudService(() => null, () => ({ ...DEFAULT_CLOUD, enabled: true, provider: 'local', localModel: 'qwen2.5:7b' }), undefined, { fetch: f })
  const r = await cloud.ask(hunger, 'how am I doing?', '{"raids":3}', { knowledge: `${'A line of game reference.\n'.repeat(1000)}THE END OF THE REFERENCE` })
  assert.ok(r.ok)
  const sys = sysOf(calls[0])
  assert.match(sys, /YOUR TASK: answer the player's question, which comes last in their message\./)
  assert.match(sys, /2\. Give the answer in the first sentence\./)
  assert.ok(!sys.includes('THE END OF THE REFERENCE'))
  assert.match(String(lastUser(calls[0])), /Player's question: how am I doing\?$/)
})
