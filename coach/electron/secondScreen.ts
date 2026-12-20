// The map on a phone or tablet on the player's home network: a small read-only web page served from this
// PC while the player has it on (off at every start). Overlays on the game are off-limits, so this is the
// way to see the map without leaving the game. A device pairs with a six-digit code shown in the app (a
// few wrong tries and the code changes); paired devices get a random token kept in memory only, gone
// when sharing stops. Only devices on the local network are answered, and only under this PC's own
// addresses (no other host name, so a web page elsewhere cannot reach it through its own name). The page
// shows the map the Map tab shows, the pins, where you are, what is drawn and the raid timer: nothing
// else is served (no screen frames, no keys, no files), and nothing can be changed from it.

import { randomBytes, randomInt, timingSafeEqual } from 'node:crypto'
import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http'
import { networkInterfaces } from 'node:os'

/** What the page draws, in fractions of the map picture (the window builds it from what the Map tab shows). */
export interface ScreenView {
  readonly map: string
  readonly name: string
  /** Which picture to serve for it: the one kept on this PC, the one built into the app, or none. */
  readonly picture: 'kept' | 'built-in' | null
  /** Height / width of the picture (or of the plain map). */
  readonly aspect: number
  readonly title: string | null
  readonly caption: string | null
  /** When the raid timer runs out (this PC's clock), or null. */
  readonly raidEndsAt: number | null
  readonly pins: readonly { readonly x: number; readonly y: number; readonly glyph: string; readonly colour: string; readonly label: string }[]
  readonly spots: readonly { readonly x: number; readonly y: number; readonly label: string; readonly step: number | null; readonly cat: string }[]
  readonly paths: readonly { readonly pts: readonly (readonly [number, number])[]; readonly kind: string }[]
  readonly me: { readonly x: number; readonly y: number } | null
}

export interface ScreenStatus {
  readonly on: boolean
  /** The addresses to open on the phone (one per network this PC is on). */
  readonly urls: readonly string[]
  /** The port it answers on while on. */
  readonly port: number | null
  readonly code: string | null
  readonly devices: number
  /** Wrong codes tried since the code was made. */
  readonly wrong: number
  readonly error: string | null
}

const PORT = 8731
const CODE_TRIES = 5
const CODE_MS = 10 * 60_000
const MAX_DEVICES = 4
const DEVICE_IDLE_MS = 12 * 60 * 60_000
const MAX_BODY = 200
/** Pairing tries from one address in a minute. */
const ADDR_TRIES = 10

/** An address on this computer or its local network (private, link-local or loopback; IPv4 inside IPv6 too). */
export function isLocalAddress(addr: string | undefined): boolean {
  if (!addr) return false
  const a = addr.toLowerCase().replace(/^::ffff:/, '')
  const v4 = a.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/)
  if (v4) {
    const [p, q] = [Number(v4[1]), Number(v4[2])]
    return p === 10 || p === 127 || (p === 172 && q >= 16 && q <= 31) || (p === 192 && q === 168) || (p === 169 && q === 254)
  }
  return a === '::1' || /^f[cd][0-9a-f]{2}:/.test(a) || /^fe[89ab][0-9a-f]:/.test(a)
}

/** This PC's addresses on its local networks (IPv4), for the page's address and the host names allowed. */
export function lanAddresses(): string[] {
  const out: string[] = []
  for (const list of Object.values(networkInterfaces())) for (const n of list ?? []) if (n.family === 'IPv4' && !n.internal && isLocalAddress(n.address) && !n.address.startsWith('169.254.')) out.push(n.address)
  return [...new Set(out)]
}

const same = (a: string, b: string) => a.length === b.length && timingSafeEqual(Buffer.from(a), Buffer.from(b))
const newCode = () => String(randomInt(0, 1_000_000)).padStart(6, '0')

const HEADERS = {
  'cache-control': 'no-store',
  'x-content-type-options': 'nosniff',
  'referrer-policy': 'no-referrer',
  'x-frame-options': 'DENY',
  'cross-origin-resource-policy': 'same-origin',
  'content-security-policy': "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' blob:; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
} as const

export class SecondScreen {
  private server: Server | null = null
  private port = 0
  /** The code to pair with: its wrong tries count towards changing it. */
  private code: { value: string; tries: number; at: number } | null = null
  /** Wrong codes tried since sharing started (the app shows it). */
  private wrong = 0
  private readonly devices = new Map<string, number>()
  private readonly tries = new Map<string, { n: number; at: number }>()
  private view: ScreenView | null = null
  private error: string | null = null
  private readonly page: { html: string; js: string; css: string }
  private readonly picture: (map: string, source: 'kept' | 'built-in') => Promise<Uint8Array | null>
  private readonly addresses: () => string[]

  constructor(page: { html: string; js: string; css: string }, picture: (map: string, source: 'kept' | 'built-in') => Promise<Uint8Array | null>, addresses: () => string[] = lanAddresses) {
    this.page = page
    this.picture = picture
    this.addresses = addresses
  }

  status(): ScreenStatus {
    if (this.code && Date.now() - this.code.at > CODE_MS) this.code = { value: newCode(), tries: 0, at: Date.now() }
    const on = !!this.server
    return { on, urls: on ? this.addresses().map((a) => `http://${a}:${this.port}`) : [], port: on ? this.port : null, code: on ? (this.code?.value ?? null) : null, devices: on ? this.devices.size : 0, wrong: on ? this.wrong : 0, error: this.error }
  }

  /** Start sharing: a new code, no devices paired. On the usual port when it is free, else any free one. */
  async start(port = PORT): Promise<ScreenStatus> {
    if (this.server) return this.status()
    this.error = null
    this.devices.clear()
    this.wrong = 0
    this.code = { value: newCode(), tries: 0, at: Date.now() }
    const listen = (p: number) =>
      new Promise<Server>((resolve, reject) => {
        const s = createServer((req, res) => void this.answer(req, res).catch(() => this.send(res, 500, 'text/plain', 'Something went wrong.')))
        s.headersTimeout = 10_000
        s.requestTimeout = 15_000
        s.maxHeadersCount = 40
        s.once('error', reject)
        s.listen(p, '0.0.0.0', () => resolve(s))
      })
    try {
      this.server = await listen(port).catch(() => listen(0))
      const a = this.server.address()
      this.port = a && typeof a === 'object' ? a.port : port
    } catch {
      this.server = null
      this.code = null
      this.error = 'Could not open the address on this PC (another program may be using it).'
    }
    return this.status()
  }

  /** Stop sharing: the page stops answering and every paired device is forgotten. */
  stop(): ScreenStatus {
    this.server?.close()
    this.server?.closeAllConnections()
    this.server = null
    this.devices.clear()
    this.tries.clear()
    this.code = null
    return this.status()
  }

  newCode(): ScreenStatus {
    if (this.server) this.code = { value: newCode(), tries: 0, at: Date.now() }
    return this.status()
  }

  setView(v: ScreenView | null): void {
    this.view = v
  }

  private send(res: ServerResponse, status: number, type: string, body: string | Uint8Array): void {
    if (res.headersSent) return void res.end()
    res.writeHead(status, { ...HEADERS, 'content-type': type, 'content-length': Buffer.byteLength(body) })
    res.end(body)
  }

  private json(res: ServerResponse, status: number, body: unknown): void {
    this.send(res, status, 'application/json; charset=utf-8', JSON.stringify(body))
  }

  /** The host names the page answers to: this PC's own addresses with the port (never a name that points here from elsewhere). */
  private hostOk(host: string | undefined): boolean {
    if (!host) return false
    const h = host.toLowerCase()
    return [...this.addresses(), '127.0.0.1', 'localhost'].some((a) => h === `${a}:${this.port}`)
  }

  private device(req: IncomingMessage): boolean {
    const token = (req.headers.authorization ?? '').match(/^Bearer ([A-Za-z0-9_-]{22})$/)?.[1]
    if (!token) return false
    for (const [t, at] of this.devices) {
      if (Date.now() - at > DEVICE_IDLE_MS) this.devices.delete(t)
      else if (same(t, token)) {
        this.devices.set(t, Date.now())
        return true
      }
    }
    return false
  }

  private async answer(req: IncomingMessage, res: ServerResponse): Promise<void> {
    // Only this computer and its local network, and only under this PC's own addresses.
    if (!isLocalAddress(req.socket.remoteAddress) || !this.hostOk(req.headers.host)) {
      this.send(res, 403, 'text/plain', 'Not here.')
      return void req.socket.destroy()
    }
    const url = new URL(req.url ?? '/', 'http://x')
    if (req.method === 'GET' && url.pathname === '/') return this.send(res, 200, 'text/html; charset=utf-8', this.page.html)
    if (req.method === 'GET' && url.pathname === '/screen.js') return this.send(res, 200, 'text/javascript; charset=utf-8', this.page.js)
    if (req.method === 'GET' && url.pathname === '/screen.css') return this.send(res, 200, 'text/css; charset=utf-8', this.page.css)
    if (req.method === 'POST' && url.pathname === '/pair') return this.pair(req, res)
    if (req.method === 'GET' && url.pathname === '/api/view') {
      if (!this.device(req)) return this.json(res, 401, { error: 'Pair this device again.' })
      const v = this.view
      return this.json(res, 200, v ? { ...v, raidLeftMs: v.raidEndsAt ? Math.max(0, v.raidEndsAt - Date.now()) : null } : null)
    }
    if (req.method === 'GET' && url.pathname === '/api/picture') {
      if (!this.device(req)) return this.json(res, 401, { error: 'Pair this device again.' })
      const v = this.view
      if (!v?.picture || url.searchParams.get('map') !== v.map) return this.send(res, 404, 'text/plain', 'No picture.')
      const bytes = await this.picture(v.map, v.picture)
      if (!bytes) return this.send(res, 404, 'text/plain', 'No picture.')
      const webp = bytes[8] === 0x57 && bytes[9] === 0x45 && bytes[10] === 0x42 && bytes[11] === 0x50
      return this.send(res, 200, webp ? 'image/webp' : 'image/png', bytes)
    }
    if (req.method !== 'GET' && req.method !== 'POST') return this.send(res, 405, 'text/plain', 'No.')
    this.send(res, 404, 'text/plain', 'Not here.')
  }

  private async pair(req: IncomingMessage, res: ServerResponse): Promise<void> {
    const addr = req.socket.remoteAddress ?? ''
    const t = this.tries.get(addr)
    const n = t && Date.now() - t.at < 60_000 ? t.n + 1 : 1
    this.tries.set(addr, { n, at: n === 1 ? Date.now() : (t?.at ?? Date.now()) })
    if (n > ADDR_TRIES) return this.json(res, 429, { error: 'Too many tries: wait a minute.' })
    if (!(req.headers['content-type'] ?? '').startsWith('application/json')) return this.json(res, 415, { error: 'Not a code.' })
    let body = ''
    for await (const chunk of req) {
      body += chunk
      if (body.length > MAX_BODY) return this.json(res, 413, { error: 'Not a code.' })
    }
    let code = ''
    try {
      const raw = JSON.parse(body) as { code?: unknown }
      code = typeof raw.code === 'string' ? raw.code.replace(/\s/g, '') : ''
    } catch {
      // Not a code.
    }
    const c = this.status().code
    if (!c || !/^\d{6}$/.test(code) || !same(code, c)) {
      this.wrong++
      if (this.code) {
        // A few wrong tries and the code changes (the app shows the new one, with its own few tries).
        const tries = this.code.tries + 1
        this.code = tries >= CODE_TRIES ? { value: newCode(), tries: 0, at: Date.now() } : { ...this.code, tries }
      }
      return this.json(res, 403, { error: 'That is not the code on the PC.' })
    }
    if (this.devices.size >= MAX_DEVICES) return this.json(res, 409, { error: `${MAX_DEVICES} devices are paired already: stop sharing on the PC and start again.` })
    const token = randomBytes(16).toString('base64url')
    this.devices.set(token, Date.now())
    // A code pairs one device: the next one gets a new code.
    this.code = { value: newCode(), tries: 0, at: Date.now() }
    this.json(res, 200, { token })
  }
}
