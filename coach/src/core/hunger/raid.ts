// HUNGER raids: a timer the player starts ("raid started", "30 minutes left",
// "extract in 12") so the coach can warn before time runs out, and raid notes:
// what the player saw and where ("player at the church", "heard shots by the
// mill"), kept for this raid only. Nothing is read from the game for either;
// the player says it.

export interface RaidClock {
  /** When the raid ends (ms), as the player said. */
  readonly endsAt: number
  /** When it was set (ms). */
  readonly setAt: number
}

/** Warn this many minutes before the end. */
export const RAID_WARN_AT: readonly number[] = [10, 5, 2, 1]

/**
 * "raid started" (with the raid length), "30 minutes left", "extract in 12", "10 min to go",
 * "timer says 24:30": the new clock, or null when the question is not about the timer.
 */
export function parseRaidClock(question: string, now: number, raidMinutes: number | null): RaidClock | null | 'stop' {
  const q = question.toLowerCase().replace(/^coach[,\s]+/, '').trim()
  if (/\b(extracted|i'?m out|got out|made it out|raid (?:is )?over|i died|stop (?:the )?(?:raid )?timer|cancel (?:the )?(?:raid )?timer)\b/.test(q)) return 'stop'
  const clock = q.match(/\b(\d{1,2}):(\d{2})\b(?=.*\b(left|remaining|on the clock|timer)\b)|\btimer (?:says|shows|is at)\s+(\d{1,2}):(\d{2})\b/)
  if (clock) {
    const m = Number(clock[1] ?? clock[4])
    const s = Number(clock[2] ?? clock[5])
    if (m < 120 && s < 60) return { endsAt: now + (m * 60 + s) * 1000, setAt: now }
  }
  const left = q.match(/\b(\d{1,3})\s*(?:min(?:ute)?s?|m)\b\s*(?:left|remaining|to go|on the clock)\b|\b(?:extract|extraction|raid ends?|time'?s up)\s+in\s+(\d{1,3})\s*(?:min(?:ute)?s?|m)?\b/)
  if (left) {
    const m = Number(left[1] ?? left[2])
    if (m > 0 && m < 240) return { endsAt: now + m * 60_000, setAt: now }
  }
  if (/\b(raid (?:has )?started|starting (?:a |the )?raid|start(?:ed)? (?:the )?(?:raid )?timer|just (?:loaded|spawned) in)\b|^i'?m in(?: the raid)?[.!]*$/.test(q)) {
    const said = q.match(/\b(\d{1,3})\s*(?:min(?:ute)?s?|m)\b/)
    const m = said ? Number(said[1]) : raidMinutes
    if (m && m > 0 && m < 240) return { endsAt: now + m * 60_000, setAt: now }
    return null
  }
  return null
}

/** Minutes left (may be negative once over). */
export const minutesLeft = (c: RaidClock, now: number) => (c.endsAt - now) / 60_000

/** The warning due between two checks (the threshold just crossed), or null. */
export function raidWarningDue(c: RaidClock, prev: number, now: number): number | null {
  const a = minutesLeft(c, prev)
  const b = minutesLeft(c, now)
  return RAID_WARN_AT.find((w) => a > w && b <= w) ?? null
}

export function raidWarningText(minutes: number): string {
  if (minutes <= 1) return 'About a minute left in the raid. Get to an extract now.'
  if (minutes <= 2) return 'Two minutes left in the raid. Drop what slows you and head for the nearest extract.'
  if (minutes <= 5) return 'Five minutes left in the raid. Stop looting and move to an extract.'
  return `${minutes} minutes left in the raid. Start heading towards an extract.`
}

export function raidClockLine(c: RaidClock | null, now: number): string {
  if (!c) return 'No raid timer running. Say "raid started" (or "30 minutes left") and I will warn you 10, 5, 2 and 1 minutes before the end.'
  const m = minutesLeft(c, now)
  if (m <= 0) return 'The raid time you gave me is up.'
  const whole = Math.floor(m)
  const s = Math.round((m - whole) * 60)
  return `About ${whole} min${s ? ` ${s} s` : ''} left in the raid (by the time you gave me). I will warn you at ${RAID_WARN_AT.filter((w) => w < m).join(', ')} minutes.`
}

export function isRaidClockQuestion(q: string): boolean {
  return /\b(how (?:long|much time)(?: is| do i have)? left|time left|how long until (?:extract|the end)|raid timer)\b/i.test(q)
}

// --- Raid notes ----------------------------------------------------------------------------------

export interface RaidNote {
  readonly id: string
  readonly kind: 'player' | 'shots' | 'danger' | 'loot' | 'note'
  /** Where, as the player said ("the church", "north mill"). */
  readonly where: string
  readonly text: string
  readonly at: number
}

/** "I saw two players at the church", "heard shots by the mill", "good loot in the manor", "boss in the crypt". */
export function parseRaidNote(question: string, now: number): RaidNote | null {
  const q = question.trim().replace(/^coach[,\s]+/i, '')
  const l = q.toLowerCase()
  if (/^(where|what|any|how|is|are|did|do|can|should)\b/.test(l) || /\?\s*$/.test(l)) return null
  const where = q.match(/\b(?:at|in|by|near|around|inside|behind|on)\s+(?:the\s+)?([A-Za-z][\w' -]{1,40}?)(?:\s+(?:heading|going|moving|running)\b.*)?[.!]*$/)?.[1]?.trim()
  if (!where) return null
  const id = `note-${now.toString(36)}`
  if (/\b(heard|hear)\b.*\b(shots?|shooting|gunfire|fight|musket)\b/.test(l)) return { id, kind: 'shots', where, text: 'Shots heard', at: now }
  const people = l.match(/\b(?:saw|seen|spotted|there'?s|there (?:is|are)|ran into|got shot (?:at )?by)\b(?:\s+(?:a|an|one|two|three|four|\d+|a couple of|a group of|a squad of))?\s*(players?|guys?|people|someone|squad|team|duo|group|rats?)\b/) ?? l.match(/^(?:a|one|two|three|four|\d+|a couple of|a group of|a squad of|a)\s+(players?|guys?|people|squad|team|duo|group|rats?)\b/)
  if (people) {
    const n = l.match(/\b(two|three|four|\d+|couple|group|squad|duo)\b/)?.[1]
    const text = `${n ? (({ two: '2', three: '3', four: '4', couple: '2', duo: '2', group: 'A group of', squad: 'A squad of' }) as Record<string, string>)[n] ?? n : 'A'} ${n && !['group', 'squad'].includes(n) ? 'players' : n ? 'players' : 'player'}`.replace(/^A players/, 'Players')
    return { id, kind: /\bshot\b/.test(l) ? 'danger' : 'player', where, text, at: now }
  }
  if (/\b(boss|elite|camper|ambush|trap)\b/.test(l)) return { id, kind: 'danger', where, text: q.replace(/\s+(?:at|in|by|near|around|inside|behind|on)\s+.*$/i, '').slice(0, 60), at: now }
  if (/\b(good|great|lots of|high[- ]tier)\s+loot\b|\bloot (?:room|spot)\b/.test(l)) return { id, kind: 'loot', where, text: 'Good loot', at: now }
  if (/^(note|remember|mark)\b/.test(l)) return { id, kind: 'note', where, text: q.replace(/^(note|remember|mark)\s+(that\s+)?/i, '').replace(/\s+(?:at|in|by|near|around|inside|behind|on)\s+.*$/i, '').slice(0, 60) || 'Note', at: now }
  return null
}

export function notesLine(notes: readonly RaidNote[], now: number): string {
  if (!notes.length) return 'Nothing noted this raid. Tell me what you see: "two players at the church", "heard shots by the mill".'
  return `This raid: ${[...notes].reverse().slice(0, 6).map((n) => `${n.text} at ${n.where}, ${Math.max(0, Math.round((now - n.at) / 60_000))} min ago`).join('; ')}.`
}

export function isNotesQuestion(q: string): boolean {
  return /\b(what (?:have|did) i (?:see|seen|note|hear|heard)|my notes|raid notes|who(?:'s| is) around|any players)\b/i.test(q)
}

// --- Party size ----------------------------------------------------------------------------------

export type Party = 1 | 2 | 3
export const PARTY_NAMES: Readonly<Record<Party, string>> = { 1: 'Solo', 2: 'Duo', 3: 'Trio' }

/** "I'm solo", "we're a duo", "playing as a trio", "party of 3", "me and a friend": the party size, or null. */
export function parseParty(question: string): Party | null {
  const q = question.toLowerCase().replace(/^coach[,\s]+/, '').trim()
  if (/\?\s*$/.test(q) || /^(what|how|is|are|should|can|which|where)\b/.test(q)) return null
  if (/\b(trio|three of us|party of (?:3|three)|squad of (?:3|three)|3[- ]?(?:stack|man|person)|me and two (?:friends|mates|others))\b/.test(q)) return 3
  if (/\b(duo|two of us|party of (?:2|two)|squad of (?:2|two)|2[- ]?(?:stack|man|person)|me and (?:a|my) (?:friend|mate|buddy|partner))\b/.test(q)) return 2
  if (/\b(solo|by myself|on my own|alone|just me|solo queue|1[- ]?man)\b/.test(q) && /\b(i'?m|i am|going|playing|play|queue|queuing|it'?s|im|now|set|party)\b/.test(q)) return 1
  return null
}

/** Party size from the setting ("Solo", "Duo", "Trio"). */
export function partyFrom(v: unknown): Party {
  const s = String(v ?? '').toLowerCase()
  return s.startsWith('trio') || s === '3' ? 3 : s.startsWith('duo') || s === '2' ? 2 : 1
}

/** What changes with party size, for answers. */
export function partyAdvice(p: Party): string[] {
  if (p === 1)
    return [
      'Solo: since Hotfix 1 solos are matched with other solos. Nobody covers your reload or revives you, so fight from cover and disengage early.',
      'Carry your own healing for every fight and an escape route; take the quieter route to the balloon.',
    ]
  return [
    `${p === 2 ? 'Duo' : 'Trio'}: queues are split by party size, so you meet parties of your size. Split roles (one ranged, ${p === 3 ? 'two' : 'one'} melee or a second gun), and stagger reloads so someone is always loaded.`,
    'At the balloon the first player in starts a shared timer, but each of you must use the balloon yourself: one leaving does not take the others.',
    'Carry a spare dressing and an ampoule for a teammate; call out bleeds and poison early.',
  ]
}
