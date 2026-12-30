// The link for the player's own Claude app: a small MCP server on this computer only (127.0.0.1), off until the
// player turns it on. Claude Desktop or Claude Code, signed in by the player with their own plan, connects to it and
// can use Sightline's HUNGER tools. Sightline never sees a Claude login, sends no request to Claude here, and cannot
// use the player's plan by itself: it only answers when their Claude app asks.
//
// Kept safe: it listens on the loopback address only, needs a random key on every request (kept in the app's data
// folder), answers only under its own address (so no web page can reach it through another name), and refuses any
// request a browser page sent (they carry an Origin). The tools run in the app's window under the same live-help
// rule as everything else; nothing here can reach the game, a file, or an API key.

import { randomBytes, randomUUID, timingSafeEqual } from 'node:crypto'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http'
import { dirname, join } from 'node:path'
import { crc32 } from 'node:zlib'
import { LINK_INSTRUCTIONS, LINK_WRITES, linkTools } from '../src/core/hunger/linkTools.ts'

export interface LinkAnswer {
  readonly text: string
  /** A JPEG, for the screen picture. */
  readonly jpeg?: Uint8Array
  readonly error?: boolean
}

export interface ClaudeLinkStatus {
  readonly on: boolean
  readonly url: string | null
  /** The line to paste in a terminal for Claude Code. */
  readonly command: string | null
  /** Whether Claude may ask for a picture of the captured screen. */
  readonly picture: boolean
  /** When a Claude app last asked for something, and which one it said it was. */
  readonly lastAsked: number | null
  readonly client: string | null
  readonly calls: number
  readonly error: string | null
}

interface Kept {
  readonly version: 1
  readonly on: boolean
  readonly picture: boolean
  readonly port: number
  readonly token: string
}

const PORT = 8732
const MAX_BODY = 64 * 1024
const MAX_BUSY = 4
const CALL_MS = 25_000
const PROTOCOLS = ['2025-11-25', '2025-06-18', '2025-03-26', '2024-11-05']
const NAME = 'sightline'

const same = (a: string, b: string) => a.length === b.length && timingSafeEqual(Buffer.from(a), Buffer.from(b))
const newToken = () => randomBytes(32).toString('base64url')

function isKept(v: unknown): v is Kept {
  const k = v as Kept | null
  return !!k && k.version === 1 && typeof k.on === 'boolean' && typeof k.picture === 'boolean' && Number.isInteger(k.port) && k.port > 1023 && k.port < 65_536 && typeof k.token === 'string' && /^[A-Za-z0-9_-]{43}$/.test(k.token)
}

type Rpc = { readonly jsonrpc?: unknown; readonly id?: unknown; readonly method?: unknown; readonly params?: unknown }

export class ClaudeLink {
  private server: Server | null = null
  private kept: Kept = { version: 1, on: false, picture: false, port: PORT, token: newToken() }
  private error: string | null = null
  private lastAsked: number | null = null
  private client: string | null = null
  private calls = 0
  private busy = 0
  private readonly file: string
  private readonly run: (name: string, args: Record<string, unknown>) => Promise<LinkAnswer>
  private readonly version: string
  private readonly onAsked: () => void

  constructor(file: string, version: string, run: (name: string, args: Record<string, unknown>) => Promise<LinkAnswer>, onAsked: () => void = () => undefined) {
    this.file = file
    this.version = version
    this.run = run
    this.onAsked = onAsked
  }

  /** Where the port and key are kept (the bridge file for the Claude app reads it). */
  get keyFile(): string {
    return this.file
  }

  /** At app start: on again when the player left it on. */
  async load(): Promise<void> {
    const raw = await readFile(this.file, 'utf8').then((t) => JSON.parse(t) as unknown).catch(() => null)
    if (isKept(raw)) this.kept = raw
    if (this.kept.on) await this.listen()
  }

  private async save(): Promise<void> {
    await mkdir(dirname(this.file), { recursive: true })
    const tmp = `${this.file}.tmp`
    await writeFile(tmp, JSON.stringify(this.kept), { encoding: 'utf8', mode: 0o600 })
    await rename(tmp, this.file)
  }

  status(): ClaudeLinkStatus {
    const on = !!this.server
    const url = `http://127.0.0.1:${this.kept.port}/mcp`
    return {
      on,
      url: on ? url : null,
      command: on ? `claude mcp add --scope user --transport http ${NAME} ${url} --header "Authorization: Bearer ${this.kept.token}"` : null,
      picture: this.kept.picture,
      lastAsked: this.lastAsked,
      client: this.client,
      calls: this.calls,
      error: this.error,
    }
  }

  async set(patch: { readonly on?: boolean; readonly picture?: boolean }): Promise<ClaudeLinkStatus> {
    this.kept = { ...this.kept, ...(patch.on !== undefined ? { on: patch.on } : {}), ...(patch.picture !== undefined ? { picture: patch.picture } : {}) }
    if (this.kept.on) await this.listen()
    else this.stop()
    await this.save().catch(() => (this.error = 'The link could not be saved: it works until the app closes.'))
    return this.status()
  }

  /** A new key: whatever used the old one has to be connected again (Claude Code; the Claude app reads the new one by itself). */
  async newKey(): Promise<ClaudeLinkStatus> {
    this.kept = { ...this.kept, token: newToken() }
    await this.save().catch(() => (this.error = 'The new key could not be saved.'))
    return this.status()
  }

  private async listen(): Promise<void> {
    if (this.server) return
    this.error = null
    const open = (port: number) =>
      new Promise<Server>((resolve, reject) => {
        const s = createServer((req, res) => void this.answer(req, res).catch(() => this.send(res, 500, { error: 'Something went wrong.' })))
        s.headersTimeout = 10_000
        s.requestTimeout = 15_000
        s.maxHeadersCount = 40
        s.once('error', reject)
        s.listen(port, '127.0.0.1', () => resolve(s))
      })
    try {
      this.server = await open(this.kept.port).catch(() => open(0))
      const a = this.server.address()
      const port = a && typeof a === 'object' ? a.port : this.kept.port
      if (port !== this.kept.port) {
        this.kept = { ...this.kept, port }
        await this.save().catch(() => undefined)
      }
    } catch {
      this.server = null
      this.error = 'Could not open the link on this PC.'
    }
  }

  stop(): void {
    this.server?.close()
    this.server?.closeAllConnections()
    this.server = null
  }

  private send(res: ServerResponse, status: number, body: unknown): void {
    if (res.headersSent) return void res.end()
    const text = body === null ? '' : JSON.stringify(body)
    res.writeHead(status, { 'cache-control': 'no-store', 'x-content-type-options': 'nosniff', ...(text ? { 'content-type': 'application/json' } : {}), 'content-length': Buffer.byteLength(text) })
    res.end(text)
  }

  private async answer(req: IncomingMessage, res: ServerResponse): Promise<void> {
    const host = (req.headers.host ?? '').toLowerCase()
    if (![`127.0.0.1:${this.kept.port}`, `localhost:${this.kept.port}`].includes(host) || req.headers.origin !== undefined) return this.send(res, 403, { error: 'Not here.' })
    const token = (req.headers.authorization ?? '').match(/^Bearer ([A-Za-z0-9_-]{43})$/)?.[1]
    if (!token || !same(token, this.kept.token)) return this.send(res, 401, { error: 'This needs the key from Sightline (Settings, Your Claude plan).' })
    if ((req.url ?? '').split('?')[0] !== '/mcp') return this.send(res, 404, { error: 'Not here.' })
    if (req.method !== 'POST') return this.send(res, 405, { error: 'POST only.' })
    if (!(req.headers['content-type'] ?? '').startsWith('application/json')) return this.send(res, 415, { error: 'JSON only.' })
    const chunks: Buffer[] = []
    let size = 0
    for await (const c of req as AsyncIterable<Buffer>) {
      size += c.length
      if (size > MAX_BODY) return this.send(res, 413, { error: 'Too long.' })
      chunks.push(c)
    }
    let msg: Rpc
    try {
      msg = JSON.parse(Buffer.concat(chunks).toString('utf8')) as Rpc
    } catch {
      return this.send(res, 400, { jsonrpc: '2.0', id: null, error: { code: -32700, message: 'Not JSON.' } })
    }
    if (!msg || typeof msg !== 'object' || Array.isArray(msg) || msg.jsonrpc !== '2.0' || typeof msg.method !== 'string') return this.send(res, 400, { jsonrpc: '2.0', id: null, error: { code: -32600, message: 'One JSON-RPC message at a time.' } })
    // A notification: nothing to answer.
    if (msg.id === undefined) return this.send(res, 202, null)
    if (typeof msg.id !== 'string' && typeof msg.id !== 'number') return this.send(res, 400, { jsonrpc: '2.0', id: null, error: { code: -32600, message: 'Not a message.' } })
    this.send(res, 200, { jsonrpc: '2.0', id: msg.id, ...(await this.rpc(msg.method, msg.params)) })
  }

  private async rpc(method: string, params: unknown): Promise<{ result: unknown } | { error: { code: number; message: string } }> {
    const p = (params && typeof params === 'object' && !Array.isArray(params) ? params : {}) as Record<string, unknown>
    if (method === 'initialize') {
      const info = p.clientInfo as { name?: unknown } | undefined
      this.client = typeof info?.name === 'string' ? info.name.replace(/[^\w .()/-]/g, '').slice(0, 40) || null : null
      this.asked()
      return { result: { protocolVersion: PROTOCOLS.includes(String(p.protocolVersion)) ? p.protocolVersion : PROTOCOLS[1], capabilities: { tools: {} }, serverInfo: { name: NAME, title: 'Sightline Coach', version: this.version }, instructions: LINK_INSTRUCTIONS } }
    }
    if (method === 'ping') return { result: {} }
    if (method === 'tools/list') return { result: { tools: mcpTools(this.kept.picture) } }
    if (method !== 'tools/call') return { error: { code: -32601, message: 'Not something this can do.' } }
    const name = String(p.name ?? '')
    if (!linkTools(this.kept.picture).some((t) => t.name === name)) return { error: { code: -32602, message: 'No such tool (or its switch is off in Sightline).' } }
    if (this.busy >= MAX_BUSY) return { result: { content: [{ type: 'text', text: 'Too many questions at once: ask again in a moment.' }], isError: true } }
    this.busy++
    this.calls++
    this.asked()
    let timer: ReturnType<typeof setTimeout> | undefined
    try {
      const args = (p.arguments && typeof p.arguments === 'object' && !Array.isArray(p.arguments) ? p.arguments : {}) as Record<string, unknown>
      const late = new Promise<LinkAnswer>((r) => (timer = setTimeout(() => r({ text: 'Sightline took too long to answer. Its window may be closed or busy.', error: true }), CALL_MS)))
      const a = await Promise.race([this.run(name, args), late])
      return { result: { content: [...(a.jpeg ? [{ type: 'image', data: Buffer.from(a.jpeg).toString('base64'), mimeType: 'image/jpeg' }] : []), { type: 'text', text: a.text }], ...(a.error ? { isError: true } : {}) } }
    } catch {
      return { result: { content: [{ type: 'text', text: 'Sightline could not answer that.' }], isError: true } }
    } finally {
      clearTimeout(timer)
      this.busy--
    }
  }

  private asked(): void {
    this.lastAsked = Date.now()
    this.onAsked()
  }
}

/** The tools as MCP describes them. */
export function mcpTools(picture: boolean): { name: string; description: string; inputSchema: unknown; annotations: { readOnlyHint: boolean; destructiveHint: boolean; openWorldHint: boolean } }[] {
  return linkTools(picture).map((t) => ({ name: t.name, description: t.description, inputSchema: t.input_schema, annotations: { readOnlyHint: !LINK_WRITES.has(t.name), destructiveHint: false, openWorldHint: false } }))
}

// --- The add-on file for the Claude app (.mcpb: a zip with a manifest and a small script) ----------------------

/**
 * The script the Claude app runs. It passes each message on to Sightline and its answer back; it holds no key, only
 * where Sightline keeps it. With Sightline closed it still lists the tools and says to open the app.
 */
export function bridgeScript(tools: unknown, version: string): string {
  return `'use strict'
// Passes messages between the Claude app and Sightline Coach on this computer. Made by Sightline Coach.
const fs = require('node:fs')
const http = require('node:http')
const TOOLS = ${JSON.stringify(tools)}
const INFO = { name: '${NAME}', title: 'Sightline Coach', version: ${JSON.stringify(version)} }
const out = (m) => process.stdout.write(JSON.stringify(m) + '\\n')
function link() {
  const k = JSON.parse(fs.readFileSync(process.env.SIGHTLINE_LINK, 'utf8'))
  if (!k.on || !Number.isInteger(k.port) || typeof k.token !== 'string') throw new Error('off')
  return k
}
function pass(msg) {
  return new Promise((resolve, reject) => {
    const k = link()
    const body = JSON.stringify(msg)
    const req = http.request({ host: '127.0.0.1', port: k.port, path: '/mcp', method: 'POST', timeout: 30000, headers: { 'content-type': 'application/json', accept: 'application/json', 'content-length': Buffer.byteLength(body), authorization: 'Bearer ' + k.token } }, (res) => {
      const parts = []
      res.on('data', (c) => parts.push(c))
      res.on('error', reject)
      res.on('end', () => {
        if (res.statusCode === 202) return resolve(null)
        try {
          resolve(JSON.parse(Buffer.concat(parts).toString('utf8')))
        } catch (e) {
          reject(e)
        }
      })
    })
    req.on('timeout', () => req.destroy(new Error('late')))
    req.on('error', reject)
    req.end(body)
  })
}
async function one(msg) {
  let r = null
  try {
    r = await pass(msg)
  } catch {
    r = null
  }
  if (msg.id === undefined) return
  if (r && r.jsonrpc === '2.0' && (r.result !== undefined || r.error)) return out({ ...r, id: msg.id })
  const ok = (result) => out({ jsonrpc: '2.0', id: msg.id, result })
  if (msg.method === 'initialize') return ok({ protocolVersion: (msg.params && msg.params.protocolVersion) || '2025-06-18', capabilities: { tools: {} }, serverInfo: INFO })
  if (msg.method === 'ping') return ok({})
  if (msg.method === 'tools/list') return ok({ tools: TOOLS })
  if (msg.method === 'tools/call') return ok({ content: [{ type: 'text', text: 'Sightline Coach is not open, or its Claude link is off. Open it (Settings, Your Claude plan) and ask again.' }], isError: true })
  out({ jsonrpc: '2.0', id: msg.id, error: { code: -32601, message: 'Not something this can do.' } })
}
let rest = ''
process.stdin.setEncoding('utf8')
process.stdin.on('data', (d) => {
  rest += d
  const lines = rest.split('\\n')
  rest = lines.pop()
  for (const l of lines) {
    if (!l.trim()) continue
    let m
    try {
      m = JSON.parse(l)
    } catch {
      continue
    }
    if (m && typeof m === 'object' && !Array.isArray(m)) void one(m)
  }
})
process.stdin.on('end', () => process.exit(0))
`
}

/** A zip with its files stored as they are (no compression). */
export function zip(files: readonly { readonly name: string; readonly data: string }[]): Buffer {
  const parts: Buffer[] = []
  const dir: Buffer[] = []
  let at = 0
  for (const f of files) {
    const name = Buffer.from(f.name, 'utf8')
    const data = Buffer.from(f.data, 'utf8')
    const crc = crc32(data)
    const head = Buffer.alloc(30)
    head.writeUInt32LE(0x04034b50, 0)
    head.writeUInt16LE(20, 4)
    head.writeUInt16LE(0x0800, 6)
    // 1 January 1980: the same file every time.
    head.writeUInt16LE(0x21, 12)
    head.writeUInt32LE(crc, 14)
    head.writeUInt32LE(data.length, 18)
    head.writeUInt32LE(data.length, 22)
    head.writeUInt16LE(name.length, 26)
    const c = Buffer.alloc(46)
    c.writeUInt32LE(0x02014b50, 0)
    c.writeUInt16LE(20, 4)
    head.copy(c, 6, 4, 30)
    c.writeUInt32LE(at, 42)
    parts.push(head, name, data)
    dir.push(c, name)
    at += head.length + name.length + data.length
  }
  const central = Buffer.concat(dir)
  const end = Buffer.alloc(22)
  end.writeUInt32LE(0x06054b50, 0)
  end.writeUInt16LE(files.length, 8)
  end.writeUInt16LE(files.length, 10)
  end.writeUInt32LE(central.length, 12)
  end.writeUInt32LE(at, 16)
  return Buffer.concat([...parts, central, end])
}

/** The add-on for the Claude app, pointing at where this app keeps its key. */
export function addOn(keyFile: string, version: string): Buffer {
  const tools = mcpTools(false)
  const manifest = {
    manifest_version: '0.3',
    name: 'sightline-coach',
    display_name: 'Sightline Coach (HUNGER)',
    version,
    description: 'Ask Claude about your HUNGER raids, quests, stash and maps, from Sightline Coach on this computer.',
    author: { name: 'Sightline Coach' },
    server: { type: 'node', entry_point: 'server/index.js', mcp_config: { command: 'node', args: ['${__dirname}/server/index.js'], env: { SIGHTLINE_LINK: keyFile } } },
    tools: tools.map((t) => ({ name: t.name, description: t.description.slice(0, 200) })),
    tools_generated: true,
    compatibility: { platforms: ['win32', 'darwin', 'linux'], runtimes: { node: '>=16.0.0' } },
  }
  return zip([
    { name: 'manifest.json', data: `${JSON.stringify(manifest, null, 2)}\n` },
    { name: 'server/index.js', data: bridgeScript(tools, version) },
  ])
}

/** Write the add-on file and say where it is. */
export async function writeAddOn(dir: string, keyFile: string, version: string): Promise<string> {
  await mkdir(dir, { recursive: true })
  const path = join(dir, 'Sightline Coach.mcpb')
  const tmp = `${path}.${randomUUID().slice(0, 8)}.tmp`
  await writeFile(tmp, addOn(keyFile, version))
  await rename(tmp, path)
  return path
}
