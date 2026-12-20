import assert from 'node:assert/strict'
import { test } from 'node:test'
import { findLocalAis, gpuNameFrom, installedLocalAis, parseNvidia } from '../electron/cloud/discover.ts'
import { localAiUrl } from '../shared/cloud.ts'
import { fitFor, KNOWN_LOCAL_AIS, looksVision, MODEL_IDEAS, pickModels, type PcSpec } from '../shared/localAis.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'

test('local AIs: every known app is looked for on this computer only, at its own port', () => {
  assert.equal(new Set(KNOWN_LOCAL_AIS.map((k) => k.url)).size, KNOWN_LOCAL_AIS.length)
  for (const k of KNOWN_LOCAL_AIS) {
    assert.match(k.url, /^http:\/\/127\.0\.0\.1:\d+\/v1$/)
    assert.equal(localAiUrl(k.url), k.url)
    assert.ok(!BANNED_CLAIMS.test(k.start), k.start)
  }
})

test('local AIs: only the ones that answer with a list of models are found; nothing is sent', async () => {
  const asked: { url: string; init: RequestInit | undefined }[] = []
  const fake = (async (url: string, init?: RequestInit) => {
    asked.push({ url, init })
    if (url === 'http://127.0.0.1:11434/v1/models') return new Response(JSON.stringify({ object: 'list', data: [{ id: 'qwen2.5:7b' }, { id: 'gemma3:12b' }, { id: 'nomic-embed-text:latest' }, { id: 7 }] }))
    if (url === 'http://127.0.0.1:1234/v1/models') return new Response(JSON.stringify({ data: [] }))
    // Something else on a port a local AI uses: a web page, an error, a JSON that is not a list.
    if (url === 'http://127.0.0.1:8080/v1/models') return new Response('<html>router</html>')
    if (url === 'http://127.0.0.1:8000/v1/models') return new Response('{}', { status: 404 })
    if (url === 'http://127.0.0.1:5000/v1/models') return new Response(JSON.stringify({ hello: 'world' }))
    throw new TypeError('fetch failed')
  }) as typeof fetch
  const found = await findLocalAis(fake)
  assert.deepEqual(
    found.map((f) => [f.id, f.url, f.models]),
    [
      ['ollama', 'http://127.0.0.1:11434/v1', ['qwen2.5:7b', 'gemma3:12b', 'nomic-embed-text:latest']],
      ['lmstudio', 'http://127.0.0.1:1234/v1', []],
    ],
  )
  assert.equal(asked.length, KNOWN_LOCAL_AIS.length)
  for (const a of asked) {
    assert.match(a.url, /^http:\/\/127\.0\.0\.1:\d+\/v1\/models$/)
    assert.ok(!a.init?.method && !a.init?.body && !a.init?.headers, 'a plain GET with no key and no body')
  }
})

test('local AIs: a model for answers and one for the screen are picked by name', () => {
  assert.deepEqual(pickModels(['nomic-embed-text:latest', 'llama3.2:3b', 'qwen2.5:14b', 'gemma3:4b', 'gemma3:12b']), { answers: 'qwen2.5:14b', vision: 'gemma3:12b' })
  // Only a vision model: it does both. Only a text model: no screen reading.
  assert.deepEqual(pickModels(['llava:13b']), { answers: 'llava:13b', vision: 'llava:13b' })
  assert.deepEqual(pickModels(['mistral:7b']), { answers: 'mistral:7b', vision: null })
  assert.deepEqual(pickModels(['bge-m3', 'whisper-large']), { answers: null, vision: null })
  assert.deepEqual(pickModels([]), { answers: null, vision: null })
  for (const yes of ['llama3.2-vision:11b', 'qwen2.5vl:7b', 'Qwen2.5-VL-7B-Instruct-GGUF', 'minicpm-v:8b', 'moondream', 'gemma-3-12b-it', 'mistral-small3.1:24b', 'pixtral-12b']) assert.ok(looksVision(yes), yes)
  for (const no of ['qwen2.5:7b', 'llama3.1:8b', 'gemma3:1b', 'gemma2:9b', 'nomic-embed-vision', 'deepseek-r1:8b', 'phi4-mini']) assert.ok(!looksVision(no), no)
})

test('local AIs: what fits is worked out from the graphics card, or from memory without one', () => {
  const pc = (ramGb: number, vramGb: number | null): PcSpec => ({ ramGb, cpu: 'Test CPU', gpus: vramGb === null ? [] : [{ name: 'Test card', vramGb }] })
  const card8 = fitFor(pc(16, 8))
  assert.deepEqual([card8.on, card8.budgetGb, card8.answers?.tag, card8.vision?.tag], ['gpu', 6, 'qwen2.5:7b', 'gemma3:4b'])
  const card24 = fitFor(pc(64, 24))
  assert.deepEqual([card24.on, card24.budgetGb, card24.answers?.tag, card24.vision?.tag], ['gpu', 22, 'qwen2.5:32b', 'gemma3:27b'])
  assert.ok(card24.ideas.every((m) => m.fits))
  // No card known: half the PC's memory, and it says it is slow.
  const none = fitFor(pc(16, null))
  assert.deepEqual([none.on, none.budgetGb, none.answers?.tag, none.vision?.tag], ['ram', 8, 'qwen2.5:7b', 'qwen2.5vl:7b'])
  assert.match(none.line, /slow/)
  // The card's memory given by the player wins over "not known".
  assert.equal(fitFor({ ramGb: 16, cpu: '', gpus: [{ name: 'Radeon RX 6800', vramGb: null }] }, 16).budgetGb, 14)
  // Too little for any of them: said plainly.
  const tiny = fitFor(pc(4, null))
  assert.deepEqual([tiny.answers, tiny.vision], [null, null])
  assert.match(tiny.line, /too little/)
  for (const f of [card8, card24, none, tiny]) assert.ok(!BANNED_CLAIMS.test(f.line), f.line)
  assert.equal(new Set(MODEL_IDEAS.map((m) => m.tag)).size, MODEL_IDEAS.length)
})

test('local AIs: installed apps are named from their usual folders, and the card from what the PC reports', () => {
  const win = (there: string[]) => installedLocalAis((p) => there.includes(p), { LOCALAPPDATA: 'C:\\Users\\me\\AppData\\Local', APPDATA: 'C:\\Users\\me\\AppData\\Roaming' }, 'win32', 'C:\\Users\\me')
  assert.deepEqual(win([]), [])
  const seen: string[] = []
  installedLocalAis((p) => (seen.push(p), false), { LOCALAPPDATA: 'L', APPDATA: 'R' }, 'win32', 'H')
  assert.ok(seen.length >= 8 && seen.every((p) => /ollama|lm.?studio|jan|gpt4all|nomic/i.test(p)), 'only the apps’ own folders are looked at')
  assert.deepEqual(installedLocalAis((p) => /ollama/i.test(p) || /nomic\.ai/.test(p), { LOCALAPPDATA: 'L', APPDATA: 'R' }, 'win32', 'H'), ['ollama', 'gpt4all'])
  assert.deepEqual(parseNvidia('NVIDIA GeForce RTX 3070, 8192\r\nNVIDIA GeForce RTX 4090, 24564\n\n'), [
    { name: 'NVIDIA GeForce RTX 3070', vramGb: 8 },
    { name: 'NVIDIA GeForce RTX 4090', vramGb: 24 },
  ])
  assert.deepEqual(parseNvidia('nvidia-smi has failed'), [])
  assert.equal(gpuNameFrom('ANGLE (AMD, AMD Radeon RX 6800 XT Direct3D11 vs_5_0 ps_5_0, D3D11)'), 'AMD Radeon RX 6800 XT')
  assert.equal(gpuNameFrom('ANGLE (Google, Vulkan 1.3.0 (SwiftShader Device (Subzero) (0x0000C0DE)), SwiftShader driver)'), null)
})
