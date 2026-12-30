// The HUNGER companion's replies: the raid timer ("raid started", "how long
// left"), raid notes ("two players at the mill", "what have I seen"), pins on
// the player's own map picture ("chest in the barn", "where did I find gold
// rings", "my pins"), and everything in the built-in reference, each with a
// card for the Companion's screen.

import type { Card } from '../dayz/companion.ts'
import type { LookupKind } from '../policy/registry.ts'
import { makePin, pinAgo, pinDraftIn, pinLook, pinNamed, pinsLine, pinsWithLoot, type MarkerStyle, type Pin, type PinDraft } from '../pins.ts'
import { hungerAnswer } from './answers.ts'
import { MAPS, norm, poiNamed, WEAPON_RANGES } from './data.ts'
import { direction, metres, metresText, reachLine } from '../range.ts'
import { isNotesQuestion, isRaidClockQuestion, notesLine, PARTY_NAMES, partyAdvice, parseParty, parseRaidClock, parseRaidNote, raidClockLine, type Party, type RaidClock, type RaidNote } from './raid.ts'

export interface HungerCtx {
  readonly now: number
  /** The map being raided (its id), from the setting or a loading screen. */
  readonly map: string
  readonly raid: RaidClock | null
  readonly raidMinutes: number | null
  readonly notes: readonly RaidNote[]
  /** The player's pins on this game's maps, and the marker types of their own. */
  readonly pins: readonly Pin[]
  readonly markerStyles?: readonly MarkerStyle[]
  /** Whether the player has a picture of this map (pins need one to be seen). */
  readonly hasPicture: boolean
  /** Solo, duo or trio, as the player set it. */
  readonly party: Party
  /** For distances: where the player put themselves on this map, the picture's width in metres and its shape (height / width), and the weapon in hand. */
  readonly me?: { readonly x: number; readonly y: number } | null
  readonly widthM?: number | null
  readonly aspect?: number | null
  readonly weapon?: string | null
}

/** Something the player said that changes what the coach keeps (timer, notes, pins). */
export type HungerSaid =
  | { readonly type: 'party'; readonly party: Party; readonly text: string }
  | { readonly type: 'me'; readonly at: { readonly x: number; readonly y: number }; readonly text: string }
  | { readonly type: 'raid'; readonly clock: RaidClock | null; readonly text: string }
  | { readonly type: 'note'; readonly note: RaidNote; readonly pin: Pin | null; readonly text: string }
  | { readonly type: 'pin'; readonly pin: Pin; readonly text: string }
  | { readonly type: 'place'; readonly draft: PinDraft; readonly text: string }

export interface HungerReply {
  readonly text: string
  readonly card: Card | null
  readonly lookup: LookupKind | null
}

const mapName = (id: string) => MAPS.find((m) => m.id === id)?.name ?? id

/** What the player told the coach: a raid clock, a note, a pin. Null for questions. */
export function hungerSaid(question: string, ctx: HungerCtx): HungerSaid | null {
  // "I'm at Gunline Fort": you, on the map, at a place you pinned.
  const at = question.trim().replace(/^coach[,\s]+/i, '').match(/^(?:i'?m|i am|im)\s+(?:at|in|by|near|on)\s+(?:the\s+)?(.+?)[.!]*$/i)?.[1]
  if (at && !parseParty(question)) {
    const p = pinNamed(at, ctx.pins.filter((x) => x.map === ctx.map))
    if (p) return { type: 'me', at: { x: p.x, y: p.y }, text: `Got it: you're at ${p.label} on ${mapName(ctx.map)}. Ask "how far is …" for a distance.` }
  }
  const party = parseParty(question)
  if (party) return { type: 'party', party, text: `Got it: ${PARTY_NAMES[party].toLowerCase()}${party > 1 ? ` (${party} of you)` : ''}. ${partyAdvice(party)[0]}` }
  const clock = parseRaidClock(question, ctx.now, ctx.raidMinutes)
  if (clock === 'stop') return { type: 'raid', clock: null, text: ctx.raid ? 'Raid timer stopped.' : 'No raid timer was running.' }
  if (clock) return { type: 'raid', clock, text: raidClockLine(clock, ctx.now) }
  if (/^(raid started|i'?m in|starting a raid|start(?:ed)? (?:the )?timer)\b/i.test(question.trim()) && !ctx.raidMinutes) return { type: 'raid', clock: null, text: 'How long is the raid? Say "30 minutes left", or set the expedition length in Coach settings.' }
  const onMap = ctx.pins.filter((p) => p.map === ctx.map)
  // A sighting goes in the raid notes; on the map too when it names a place you pinned.
  const note = parseRaidNote(question, ctx.now)
  if (note && (note.kind === 'player' || note.kind === 'shots' || note.kind === 'danger')) {
    const at = pinNamed(note.where, onMap)
    const pin = at ? makePin('hunger', ctx.map, nudge(at.x), nudge(at.y), note.kind === 'player' ? 'player' : note.kind === 'shots' ? 'shots' : 'danger', note.text, ctx.now, { note: note.where }) : null
    return { type: 'note', note, pin, text: `Noted: ${note.text.charAt(0).toLowerCase()}${note.text.slice(1)} at ${note.where}.${pin ? ' On your map too.' : ''}` }
  }
  const draft = pinDraftIn(question)
  if (draft) {
    const at = draft.where ? pinNamed(draft.where, onMap) : null
    if (at) {
      const pin = makePin('hunger', ctx.map, nudge(at.x), nudge(at.y), draft.kind, draft.label, ctx.now, { note: draft.where ?? undefined, loot: draft.loot })
      return { type: 'pin', pin, text: `Pinned on ${mapName(ctx.map)}: ${draft.label.charAt(0).toLowerCase()}${draft.label.slice(1)} at ${draft.where}.` }
    }
    const poi = draft.where ? poiNamed(draft.where) : null
    const where = poi ? poi.poi.name : draft.where
    return {
      type: 'place',
      draft: { ...draft, where },
      text: ctx.hasPicture
        ? `Click where it is on your ${mapName(ctx.map)} map to pin ${draft.label.charAt(0).toLowerCase()}${draft.label.slice(1)}${where ? ` (${where})` : ''}.`
        : `To pin it, add a picture of ${mapName(ctx.map)} on the Map tab (a screenshot of the in-game map), then click the spot. I have noted it${where ? ` at ${where}` : ''} for now.`,
    }
  }
  if (note) return { type: 'note', note, pin: null, text: `Noted: ${note.text.charAt(0).toLowerCase()}${note.text.slice(1)} at ${note.where}.` }
  return null
}

/** A little to one side, so a pin dropped at a named pin does not hide it. */
const nudge = (v: number) => Math.min(1, Math.max(0, v + 0.014 + Math.random() * 0.008))

/** Questions: the timer, the notes, the pins, then the reference. */
export function hungerReply(question: string, ctx: HungerCtx): HungerReply | null {
  const q = question.toLowerCase().replace(/^coach[,\s]+/, '').trim()
  if (isRaidClockQuestion(q)) return { text: raidClockLine(ctx.raid, ctx.now), card: null, lookup: null }
  if (isNotesQuestion(q)) return { text: notesLine(ctx.notes, ctx.now), card: ctx.notes.length ? { type: 'list', title: 'This raid', rows: [...ctx.notes].reverse().map((n) => [`${n.text} at ${n.where}`, `${Math.max(0, Math.round((ctx.now - n.at) / 60_000))} min ago`]) } : null, lookup: null }
  const onMap = ctx.pins.filter((p) => p.map === ctx.map)
  const found = q.match(/\bwhere (?:did|have) (?:i|we) (?:find|found|get|got|see|seen)\s+(?:a |an |some |the |my )?(.+?)[?.!]*$/)?.[1]
  if (found) {
    const hits = pinsWithLoot(found, ctx.pins)
    return {
      text: hits.length ? `${found.charAt(0).toUpperCase() + found.slice(1)}: ${hits.slice(0, 5).map((p) => `${p.note ?? p.label} on ${mapName(p.map)}${p.hits ? ` (${p.hits + 1} times)` : ''}`).join('; ')}.` : `No pin says where you found ${found}. Say "found ${found} in the manor" next time and I will remember.`,
      card: hits.length ? { type: 'list', title: `Where you found ${found}`, rows: hits.map((p) => [p.note ?? p.label, mapName(p.map)]) } : null,
      lookup: null,
    }
  }
  if (/\b(my pins|show (?:my )?pins|what (?:have i|did i) pin|pins on)\b/.test(q)) {
    const look = (p: Pin) => pinLook(p, ctx.markerStyles)
    return { text: pinsLine(onMap, mapName(ctx.map), ctx.now, ctx.markerStyles), card: onMap.length ? { type: 'list', title: `Your pins: ${mapName(ctx.map)}`, rows: onMap.map((p) => [p.label, `${look(p).name}${p.note ? ` · ${p.note}` : ''}${look(p).sighting ? ` · ${pinAgo(p.at, ctx.now)}` : ''}`]) } : null, lookup: null }
  }
  // "Where's my chest / the extract I pinned".
  if (/\b(where(?:'s| is| was)|take me to|how do i get to)\b.*\b(my|i pinned|i marked)\b/.test(q)) {
    const p = pinNamed(q.replace(/\b(where'?s|where is|where was|take me to|how do i get to|my|i pinned|i marked|the)\b/g, ' '), onMap)
    if (p) return { text: `${p.label}${p.note ? ` at ${p.note}` : ''}: it is pinned on your ${mapName(p.map)} map (Map tab).`, card: null, lookup: null }
  }
  // "How far is the extract / Gunline Fort (from me)?", "can my Brown Betty reach the mill?"
  const far = q.match(/\b(?:how far (?:is|to|away is)|distance to|can (?:i|my \w[\w ]*?) (?:hit|reach|shoot)|is)\s+(?:the\s+)?(.+?)(?:\s+(?:from me|from here|away|in range))?[?.!]*$/)
  if (far && /\b(how far|distance|reach|hit|shoot|in range)\b/.test(q)) {
    const target = pinNamed(far[1], onMap)
    if (target) {
      if (!ctx.me) return { text: `Where are you? Say "I'm at" a place you pinned, or set yourself with the range finder on the Map tab.`, card: null, lookup: null }
      if (!ctx.widthM || !ctx.aspect) return { text: `Set the scale of your ${mapName(ctx.map)} picture first (Map tab, Set scale), then I can give metres.`, card: null, lookup: null }
      const size = { w: 1000, h: 1000 * ctx.aspect }
      const m = metres(ctx.me, target, size, ctx.widthM)
      const gun = (ctx.weapon && WEAPON_RANGES.find((w) => w.name.toLowerCase() === ctx.weapon!.toLowerCase())) || WEAPON_RANGES.find((w) => q.includes(w.name.toLowerCase())) || null
      return { text: `${target.label}: ${metresText(m)} ${direction(ctx.me, target, size)}.${gun ? ` ${reachLine(gun, m)}` : ''}`, card: null, lookup: null }
    }
  }
  const a = hungerAnswer(question, ctx.party)
  return a ? { text: a.text, card: a.card, lookup: a.lookup } : null
}

/** The map id named on a loading screen or in the settings ("Sarlat Farm" → "sarlat-farm"). */
export function mapIdFrom(name: string | null | undefined): string | null {
  if (!name) return null
  const n = norm(name)
  return MAPS.find((m) => n.includes(norm(m.name)) || norm(m.name).includes(n))?.id ?? null
}
