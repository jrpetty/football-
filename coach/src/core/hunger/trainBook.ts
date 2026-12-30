// "Train it": what you and your squad have noticed on the maps, put in by hand. Each note is a kind (loot, trap,
// players seen…), a spot and how many times it was noted. They are your own notes about past raids: used for the
// map briefing, drawn on the map, and shared with your squad by a code. Nothing here is read from the game.

export const NOTE_KINDS = [
  { id: 'loot', name: 'Good loot', glyph: '◆', colour: '#f5c542', one: 'good loot', bad: false },
  { id: 'players', name: 'Players seen', glyph: '☻', colour: '#ff6b6b', one: 'players seen', bad: true },
  { id: 'shots', name: 'Shots heard', glyph: '✹', colour: '#ff9f43', one: 'shots heard', bad: true },
  { id: 'infected', name: 'Infected', glyph: '☣', colour: '#9be36b', one: 'infected', bad: true },
  { id: 'trap', name: 'Trap', glyph: '✖', colour: '#ff7ac6', one: 'a trap', bad: true },
  { id: 'danger', name: 'Danger', glyph: '⚠', colour: '#e5484d', one: 'danger', bad: true },
  { id: 'spawn', name: 'Spawn point', glyph: '⚑', colour: '#8ab4ff', one: 'a spawn point', bad: false },
  { id: 'balloon', name: 'Balloon', glyph: '◯', colour: '#5fc4d8', one: 'a balloon', bad: false },
  { id: 'quiet', name: 'Quiet way', glyph: '☾', colour: '#2fb3a6', one: 'a quiet way', bad: false },
  { id: 'note', name: 'Note', glyph: '✎', colour: '#b3bdcb', one: 'a note', bad: false },
] as const

export type NoteKind = (typeof NOTE_KINDS)[number]['id']
const KIND = new Map<string, (typeof NOTE_KINDS)[number]>(NOTE_KINDS.map((k) => [k.id, k]))
export const noteKind = (id: string) => KIND.get(id) ?? NOTE_KINDS[NOTE_KINDS.length - 1]!
export const isNoteKind = (v: unknown): v is NoteKind => typeof v === 'string' && KIND.has(v)

export interface MapNote {
  readonly id: string
  readonly map: string
  readonly x: number
  readonly y: number
  /** Atlas fractions ('a') or fractions of your own map picture ('p'). */
  readonly s: 'a' | 'p'
  readonly kind: NoteKind
  /** How many times it was noted there. */
  readonly n: number
  readonly text?: string
  readonly at: number
  /** From a squadmate's code. */
  readonly from?: string
}

export interface TrainBook {
  readonly version: 1
  readonly notes: readonly MapNote[]
}

export const EMPTY_TRAIN: TrainBook = { version: 1, notes: [] }
export const MAX_NOTES = 1500
export const MAX_NOTE_TEXT = 80
/** Notes of one kind this close together (metres) are the same spot: the count goes up. */
export const MERGE_M = 40

function isNote(v: unknown): v is MapNote {
  if (!v || typeof v !== 'object') return false
  const e = v as Record<string, unknown>
  return (
    typeof e.id === 'string' && /^[a-z0-9-]{3,40}$/.test(e.id) &&
    typeof e.map === 'string' && /^[a-z0-9-]{1,40}$/.test(e.map) &&
    typeof e.x === 'number' && e.x >= 0 && e.x <= 1 && typeof e.y === 'number' && e.y >= 0 && e.y <= 1 &&
    (e.s === 'a' || e.s === 'p') && isNoteKind(e.kind) &&
    typeof e.n === 'number' && Number.isInteger(e.n) && e.n >= 1 && e.n <= 999 &&
    (e.text === undefined || (typeof e.text === 'string' && e.text.length <= MAX_NOTE_TEXT)) &&
    typeof e.at === 'number' && Number.isFinite(e.at) &&
    (e.from === undefined || (typeof e.from === 'string' && e.from.length <= 30)) &&
    Object.keys(e).every((k) => ['id', 'map', 'x', 'y', 's', 'kind', 'n', 'text', 'at', 'from'].includes(k))
  )
}

export function isTrainBook(v: unknown): v is TrainBook {
  if (!v || typeof v !== 'object') return false
  const b = v as { version?: unknown; notes?: unknown }
  return b.version === 1 && Array.isArray(b.notes) && b.notes.length <= MAX_NOTES && b.notes.every(isNote)
}

let seq = 0
const noteId = (at: number) => `n${at.toString(36)}-${(seq++ % 1296).toString(36)}`
const clean = (t: string) => t.replace(/[\u0000-\u001f<>]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, MAX_NOTE_TEXT)

/** Add a note; one of the same kind within MERGE_M counts up instead (and takes the new words, if any). */
export function addNote(book: TrainBook, n: { map: string; x: number; y: number; s: 'a' | 'p'; kind: NoteKind; text?: string; from?: string; n?: number; takeMost?: boolean }, widthM: number, at: number): { book: TrainBook; note: MapNote; merged: boolean } {
  const text = n.text ? clean(n.text) : ''
  const near = book.notes.find((o) => o.map === n.map && o.s === n.s && o.kind === n.kind && Math.hypot(o.x - n.x, o.y - n.y) * widthM <= MERGE_M)
  if (near) {
    // A squadmate's code carries their count: take the larger, so pasting the same code twice changes nothing.
    const note: MapNote = { ...near, n: Math.min(999, n.takeMost ? Math.max(near.n, n.n ?? 1) : near.n + (n.n ?? 1)), at, ...(text ? { text } : {}) }
    return { book: { version: 1, notes: book.notes.map((o) => (o === near ? note : o)) }, note, merged: true }
  }
  const note: MapNote = { id: noteId(at), map: n.map, x: Math.min(1, Math.max(0, n.x)), y: Math.min(1, Math.max(0, n.y)), s: n.s, kind: n.kind, n: Math.min(999, Math.max(1, n.n ?? 1)), at, ...(text ? { text } : {}), ...(n.from ? { from: n.from.slice(0, 30) } : {}) }
  const notes = [...book.notes, note]
  return { book: { version: 1, notes: notes.length > MAX_NOTES ? notes.sort((a, b) => b.at - a.at).slice(0, MAX_NOTES) : notes }, note, merged: false }
}

export const removeNote = (book: TrainBook, id: string): TrainBook => ({ version: 1, notes: book.notes.filter((n) => n.id !== id) })
export const clearNotes = (book: TrainBook, map: string | null): TrainBook => ({ version: 1, notes: map ? book.notes.filter((n) => n.map !== map) : [] })

// --- Share by code -------------------------------------------------------------------------------

const b64u = (s: string) => btoa(unescape(encodeURIComponent(s))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
const unb64u = (s: string) => decodeURIComponent(escape(atob(s.replace(/-/g, '+').replace(/_/g, '/'))))

/** A map's notes as one code to paste to your squad (their own notes are kept; yours are added or counted up). */
export function notesCode(book: TrainBook, map: string): string | null {
  const list = book.notes.filter((n) => n.map === map)
  if (!list.length) return null
  const rows = list.slice(0, 400).map((n) => [NOTE_KINDS.findIndex((k) => k.id === n.kind), Math.round(n.x * 10000), Math.round(n.y * 10000), n.s === 'a' ? 1 : 0, n.n, n.text ?? ''])
  return `HN1.${b64u(JSON.stringify([map, rows]))}`
}

export function readNotesCode(code: string): { map: string; notes: { kind: NoteKind; x: number; y: number; s: 'a' | 'p'; n: number; text?: string }[] } | null {
  // The code as pasted: on its own, with words after it ("… have fun"), or broken over lines by a chat app.
  const whole = /HN1\.([A-Za-z0-9_-]{8,200000})/
  for (const text of [code, code.replace(/\s+/g, '')]) {
    const m = whole.exec(text)
    const got = m ? notesFrom(m[1]!) : null
    if (got) return got
  }
  return null
}

function notesFrom(body: string): { map: string; notes: { kind: NoteKind; x: number; y: number; s: 'a' | 'p'; n: number; text?: string }[] } | null {
  try {
    const v = JSON.parse(unb64u(body)) as unknown
    if (!Array.isArray(v) || typeof v[0] !== 'string' || !/^[a-z0-9-]{1,40}$/.test(v[0]) || !Array.isArray(v[1]) || v[1].length > 400) return null
    const notes: { kind: NoteKind; x: number; y: number; s: 'a' | 'p'; n: number; text?: string }[] = []
    for (const r of v[1] as unknown[]) {
      if (!Array.isArray(r) || r.length < 5) return null
      const [k, x, y, s, n, text] = r as unknown[]
      const kind = typeof k === 'number' ? NOTE_KINDS[k] : undefined
      if (!kind || typeof x !== 'number' || typeof y !== 'number' || x < 0 || x > 10000 || y < 0 || y > 10000 || typeof n !== 'number' || !Number.isInteger(n) || n < 1 || n > 999) return null
      const t = typeof text === 'string' ? clean(text) : ''
      notes.push({ kind: kind.id, x: x / 10000, y: y / 10000, s: s === 1 ? 'a' : 'p', n, ...(t ? { text: t } : {}) })
    }
    return { map: v[0], notes }
  } catch {
    return null
  }
}

/** Take in a squadmate's code. How many were new and how many counted up. */
export function mergeNotes(book: TrainBook, code: string, widthFor: (map: string) => number, at: number, from = 'squad'): { book: TrainBook; map: string; added: number; merged: number } | null {
  const got = readNotesCode(code)
  if (!got) return null
  let b = book
  let added = 0
  let merged = 0
  for (const n of got.notes) {
    const r = addNote(b, { map: got.map, ...n, from, takeMost: true }, widthFor(got.map), at)
    b = r.book
    if (r.merged) merged++
    else added++
  }
  return { book: b, map: got.map, added, merged }
}

// --- What the notes say --------------------------------------------------------------------------

export interface NoteLine {
  readonly kind: NoteKind
  readonly n: number
  readonly x: number
  readonly y: number
  readonly s: 'a' | 'p'
  readonly text?: string
}

/** The spots noted most, by kind: the busiest few of each. */
export function notesSummary(book: TrainBook, map: string, each = 3): { readonly kind: NoteKind; readonly total: number; readonly top: readonly NoteLine[] }[] {
  const out: { kind: NoteKind; total: number; top: NoteLine[] }[] = []
  for (const k of NOTE_KINDS) {
    const list = book.notes.filter((n) => n.map === map && n.kind === k.id).sort((a, b) => b.n - a.n || b.at - a.at)
    if (!list.length) continue
    out.push({ kind: k.id, total: list.reduce((a, n) => a + n.n, 0), top: list.slice(0, each).map((n) => ({ kind: n.kind, n: n.n, x: n.x, y: n.y, s: n.s, ...(n.text ? { text: n.text } : {}) })) })
  }
  return out
}

/** A sentence or two for the briefing. `where` names a spot ("near the Mill"); null leaves the place out. */
export function notesText(book: TrainBook, map: string, where: (n: NoteLine) => string | null): string {
  const sum = notesSummary(book, map, 2)
  if (!sum.length) return ''
  const bits: string[] = []
  for (const s of sum.slice(0, 5)) {
    const k = noteKind(s.kind)
    const places = s.top.map((t) => {
      const w = where(t)
      return `${w ?? 'a spot you marked'}${t.n > 1 ? ` (${t.n} times)` : ''}${t.text ? `: ${t.text}` : ''}`
    })
    bits.push(`${k.name}: ${places.join('; ')}.`)
  }
  return `From your squad's notes. ${bits.join(' ')}`
}

/** How wary to be near a point (0 = nothing noted): bad kinds noted within `withinM`, nearer and more often counting more. */
export function noteRisk(book: TrainBook, map: string, p: { x: number; y: number }, s: 'a' | 'p', widthM: number, withinM = 120): number {
  let risk = 0
  for (const n of book.notes) {
    if (n.map !== map || n.s !== s || !noteKind(n.kind).bad) continue
    const d = Math.hypot(n.x - p.x, n.y - p.y) * widthM
    if (d <= withinM) risk += Math.min(5, n.n) * (1 - d / withinM)
  }
  return risk
}
