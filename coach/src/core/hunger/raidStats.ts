// HUNGER: what your raid records say about your guns and your deaths. For each gun you took in: how many raids,
// how often you got out, what you brought out; for each thing that killed you: how often; and one tip after a
// raid, from your own records (the place you die most, the gun you get out with most, how much you lose). Every
// number is from the raids you logged on this computer; nothing is read from the game here.

import { CATALOGUE, moneyText } from './catalogue.ts'
import { ENEMIES, WEAPONS } from './data.ts'
import { itemCount, mapName, raidMinutes, whereName, type Expedition } from './expeditions.ts'
import { watchPattern } from './watch.ts'
import { deathHabit } from './replay.ts'

/** The guns to pick from: the researched arsenal and every weapon in the catalogue, by name. */
export function gunNames(): string[] {
  return [...new Set([...WEAPONS.map((w) => w.name), ...CATALOGUE.filter((c) => c.category === 'weapon').map((c) => c.name)])].sort((a, b) => a.localeCompare(b))
}

/** What can kill you, as one-tap answers: players first, the enemies by name, then the rest. */
export function killerChoices(): string[] {
  const enemies = [...new Set(ENEMIES.map((e) => e.name))].slice(0, 12)
  return ['Players', ...enemies, 'Bleeding', 'Hunger or thirst', 'A fall', 'A trap', "Don't know"]
}

const pct = (a: number, b: number) => (b ? Math.round((a / b) * 100) : 0)

export interface GunRow {
  readonly gun: string
  readonly raids: number
  readonly out: number
  readonly died: number
  /** Share got out (0 to 1). */
  readonly outRate: number
  /** Items brought out per raid got out of (null with none). */
  readonly itemsOut: number | null
  /** Seen in your hands in these raids (from screen reading). */
  readonly used: number
}

/** Each gun you took in (or were seen using), with how those raids went; most raids first. */
export function gunStats(list: readonly Expedition[]): GunRow[] {
  const rows = new Map<string, { raids: number; out: number; died: number; items: number[]; used: number }>()
  for (const e of list) {
    const guns = new Set([...(e.kit ?? []), ...(e.gunsUsed ?? [])])
    for (const g of guns) {
      const r = rows.get(g) ?? { raids: 0, out: 0, died: 0, items: [], used: 0 }
      r.raids++
      if (e.outcome === 'extracted') {
        r.out++
        r.items.push(itemCount(e))
      } else r.died++
      if (e.gunsUsed?.includes(g)) r.used++
      rows.set(g, r)
    }
  }
  return [...rows]
    .map(([gun, r]) => ({ gun, raids: r.raids, out: r.out, died: r.died, outRate: r.raids ? r.out / r.raids : 0, itemsOut: r.items.length ? r.items.reduce((s, n) => s + n, 0) / r.items.length : null, used: r.used }))
    .sort((a, b) => b.raids - a.raids || b.outRate - a.outRate || a.gun.localeCompare(b.gun))
}

/** What killed you, counted, most first (the deaths with it noted). */
export function killerStats(list: readonly Expedition[]): { killer: string; n: number }[] {
  const n = new Map<string, number>()
  for (const e of list) if (e.outcome === 'died' && e.killedBy) n.set(e.killedBy, (n.get(e.killedBy) ?? 0) + 1)
  return [...n].map(([killer, k]) => ({ killer, n: k })).sort((a, b) => b.n - a.n || a.killer.localeCompare(b.killer))
}

export interface KillRow {
  readonly who: string
  readonly kills: number
  /** Raids with a kill count for them. */
  readonly raids: number
  readonly perRaid: number
  readonly best: number
}

/** Player kills by who got them (you and your squad), most first; from the raids with kills told. */
export function killStats(list: readonly Expedition[]): KillRow[] {
  const rows = new Map<string, { kills: number; raids: number; best: number }>()
  for (const e of list)
    for (const [who, n] of Object.entries(e.kills ?? {})) {
      const r = rows.get(who) ?? { kills: 0, raids: 0, best: 0 }
      rows.set(who, { kills: r.kills + n, raids: r.raids + 1, best: Math.max(r.best, n) })
    }
  return [...rows]
    .map(([who, r]) => ({ who, kills: r.kills, raids: r.raids, perRaid: r.raids ? r.kills / r.raids : 0, best: r.best }))
    .sort((a, b) => b.kills - a.kills || a.who.localeCompare(b.who))
}

/** "Jon got 3 kills", "I had 2 kills", "Jimmy 1 kill", "we got 4 kills": who and how many, or null. */
export function killsSaid(q: string, squad: readonly string[]): { who: string; n: number } | null {
  const words: Record<string, number> = { no: 0, zero: 0, none: 0, one: 1, a: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10 }
  const m = q.trim().match(/^(i|me|[a-z][\w'-]{0,29})\s+(?:got|had|has|did|made|scored|with)?\s*(\d{1,2}|no|zero|none|one|a|two|three|four|five|six|seven|eight|nine|ten)\s+(?:player\s+)?kills?\b/i)
  // "got a kill", "Jon killed a player", "I just killed someone", "killed two": one (or the number said).
  const k = m ? null : q.trim().match(/^(?:(i|me|[a-z][\w'-]{0,29})\s+)?(?:just\s+)?(?:got|killed|downed|dropped)\s+(?:a|one|1|(\d{1,2}|two|three|four|five))?\s*(?:kill|player|players|guy|guys|someone|him|her|them|one)\b/i)
  if (!m && !k) return null
  if (k) {
    const who = (k[1] ?? 'i').toLowerCase()
    const n = !k[2] ? 1 : /^\d+$/.test(k[2]) ? Number(k[2]) : words[k[2].toLowerCase()]
    if (who === 'i' || who === 'me') return { who: 'You', n }
    const name = squad.find((x) => x.toLowerCase() === who)
    return name ? { who: name, n } : null
  }
  // "got 2 kills" with no one named is you.
  const raw = /^(got|had|did|made|scored|just)$/i.test(m![1]) ? 'i' : m![1].toLowerCase()
  const n = /^\d+$/.test(m![2]) ? Number(m![2]) : words[m![2].toLowerCase()]
  if (n === undefined || n > 99) return null
  if (raw === 'i' || raw === 'me') return { who: 'You', n }
  const name = squad.find((x) => x.toLowerCase() === raw)
  return name ? { who: name, n } : null
}

/** Deaths without a place or a cause noted, to fill in (latest first). */
export function deathsToFill(list: readonly Expedition[]): Expedition[] {
  return list.filter((e) => e.outcome === 'died' && (!e.at || !e.killedBy)).sort((a, b) => b.endedAt - a.endedAt)
}

/**
 * One tip after a raid, from your records: the most telling of the place you keep dying, what keeps killing you,
 * the gun you do best with, how much you lose, or how quick raids go. Null with too little to go on.
 */
export function raidTip(list: readonly Expedition[], e: Expedition): string | null {
  const same = list.filter((x) => x.map === e.map)
  // What your deaths have in common, when this one had it too (from the raids the coach watched).
  const pattern = e.outcome === 'died' ? watchPattern(list) : null
  if (pattern && e.watch?.end.includes(pattern.code)) return `${pattern.text} ${pattern.fix}`
  // Already hurt before the end, or gone in seconds: the habit the replays show.
  const habit = e.outcome === 'died' && e.replay ? deathHabit(list) : null
  if (habit) return `${habit.text} ${habit.fix}`
  // The place you die most on this map, when this death was there too.
  if (e.outcome === 'died' && e.place) {
    const here = same.filter((x) => x.outcome === 'died' && x.place === e.place).length
    if (here >= 2) return `That is ${here} deaths near ${e.place}. Next time on ${mapName(e.map)}, go round it, or go in ready (healed, reloaded, listening).`
  }
  const killers = killerStats(list)
  if (e.outcome === 'died' && e.killedBy && killers[0]?.killer === e.killedBy && killers[0].n >= 3) {
    return e.killedBy === 'Players'
      ? `Players have killed you ${killers[0].n} times. Fewer fights you did not pick: listen before you loot, and leave loud places early.`
      : `${e.killedBy} has killed you ${killers[0].n} times. Ask the Companion "how do I beat ${e.killedBy}?" before the next raid.`
  }
  const guns = gunStats(list).filter((g) => g.raids >= 3)
  if (guns.length >= 2) {
    const best = [...guns].sort((a, b) => b.outRate - a.outRate)[0]
    const mine = e.kit?.[0] ? guns.find((g) => g.gun === e.kit![0]) : undefined
    if (mine && best.gun !== mine.gun && best.outRate - mine.outRate >= 0.2)
      return `You get out ${pct(best.out, best.raids)}% of the time with the ${best.gun}, ${pct(mine.out, mine.raids)}% with the ${mine.gun}. Worth taking the ${best.gun} next.`
  }
  if (e.outcome === 'died' && (e.worth ?? 0) > 0) {
    const lost = list.filter((x) => x.outcome === 'died' && x.worth).map((x) => x.worth!)
    const avg = lost.reduce((s, x) => s + x, 0) / Math.max(1, lost.length)
    if (lost.length >= 3 && e.worth! > avg * 1.5) return `You lost about ${moneyText(e.worth!)} this time, well over your usual. With a big haul, head out early rather than one more stop.`
  }
  const mins = raidMinutes(e)
  if (e.outcome === 'died' && mins !== null && mins < 5) return 'You died in the first few minutes. Spawns can be close: move away from yours before you loot.'
  const out = same.filter((x) => x.outcome === 'extracted').length
  if (same.length >= 5) return `On ${mapName(e.map)} you have got out ${out} of ${same.length} times.${out / same.length < 0.4 ? ' Try a shorter route out (Plan my raid) and leave with time to spare.' : ' Keep doing what works.'}`
  return null
}

/** The records as a table (one row a raid) for a spreadsheet. */
export function recordsCsv(list: readonly Expedition[]): string {
  const q = (v: unknown) => {
    const s = v === undefined || v === null ? '' : String(v)
    // A leading = + - @ would run as a formula in a spreadsheet: keep it as text.
    const safe = /^[=+\-@]/.test(s) ? `'${s}` : s
    return /[",\n]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe
  }
  const head = ['ended', 'map', 'result', 'minutes', 'place', 'x', 'y', 'killed by', 'kills', 'guns taken', 'guns used', 'items', 'worth (copper)', 'haul', 'quests', 'party', 'note']
  const rows = [...list]
    .sort((a, b) => a.endedAt - b.endedAt)
    .map((e) => [
      new Date(e.endedAt).toISOString(),
      whereName(e),
      e.outcome === 'extracted' ? 'got out' : 'died',
      raidMinutes(e)?.toFixed(1) ?? '',
      e.place ?? '',
      e.at?.x.toFixed(4) ?? '',
      e.at?.y.toFixed(4) ?? '',
      e.killedBy ?? '',
      Object.entries(e.kills ?? {})
        .map(([who, n]) => `${who} ${n}`)
        .join('; '),
      (e.kit ?? []).join('; '),
      (e.gunsUsed ?? []).join('; '),
      itemCount(e),
      e.worth ?? '',
      Object.entries(e.haul)
        .map(([k, n]) => `${n} ${k}`)
        .join('; '),
      (e.quests ?? []).join('; '),
      e.party ?? '',
      e.note ?? '',
    ])
  return [head, ...rows].map((r) => r.map(q).join(',')).join('\r\n')
}

/** Questions about your guns and what kills you, answered from your records ("what kills me most", "my best gun"). */
export function recordsReply(q: string, list: readonly Expedition[]): string | null {
  const s = q.toLowerCase()
  if (/\b(what|who)\b.*\b(kill(s|ed)?|die to)\b.*\b(me|i)\b.*\b(most|usually|often)\b|\bwhat kills me\b/.test(s)) {
    const k = killerStats(list)
    if (!k.length) return 'No cause noted for your deaths yet. After a death, tap what killed you on the raid recap.'
    return `What has killed you: ${k.slice(0, 4).map((x) => `${x.killer} ${x.n}`).join(', ')}. From the deaths you noted.`
  }
  // "How many shots to kill a bloat" is about the game, not your tally.
  if (/\b(kills?|kill count|fragg?(ed|ing)?)\b/.test(s) && /\b(how many|who|most|total|our|my|stats?)\b/.test(s) && !/\b(shots?|hits?|bullets?|rounds?|arrows?|swings?|to kill|does it take)\b/.test(s)) {
    const all = killStats(list)
    // The one asked about first ("how many kills has Jon got").
    const named = all.find((x) => x.who !== 'You' && new RegExp(`\\b${x.who.toLowerCase().replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}\\b`).test(s))
    const k = named ? [named, ...all.filter((x) => x !== named)] : all
    if (!k.length) return 'No kills told yet. After a raid, the recap asks how many each of you got.'
    return `Player kills: ${k.slice(0, 4).map((x) => `${x.who === 'You' ? 'you' : x.who} ${x.kills} in ${x.raids} ${x.raids === 1 ? 'raid' : 'raids'} (best ${x.best})`).join(', ')}.`
  }
  if (/\b(best|which|what)\b.*\b(gun|weapon)s?\b.*\b(best|most|me|with)\b|\bmy guns\b|\bgun stats\b/.test(s)) {
    const g = gunStats(list).filter((x) => x.raids >= 1)
    if (!g.length) return 'No guns noted yet. Pick the guns you take in under Next up (before a raid) and they go with each raid.'
    const rows = g.slice(0, 4).map((x) => `${x.gun}: out ${pct(x.out, x.raids)}% of ${x.raids}`)
    return `${rows.join('; ')}. ${g.some((x) => x.raids >= 3) ? '' : 'A few raids each say little yet.'}`.trim()
  }
  return null
}
