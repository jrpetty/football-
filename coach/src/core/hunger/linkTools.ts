// HUNGER: what the player's own Claude app can ask Sightline for over the local link (electron/claudeLink.ts): the
// same tools the app's Companion uses, plus the raid log, what the coach sees on the player's HUD now, and (only with
// its own switch on) one picture of the screen. Definitions only, so the main process and the small bridge file it
// writes for the Claude app can both use them.

import { HUNGER_TOOLS, type HungerToolDef } from './toolDefs.ts'

const EXTRA: readonly HungerToolDef[] = [
  {
    name: 'raid_log',
    description: "The player's own raid records in Sightline: how often they get out, by map; what kills them and where; what the coach saw on their HUD when they died; and their latest raids. Use it for 'how am I doing', 'why do I keep dying', 'what should I change'.",
    input_schema: { type: 'object', properties: { latest: { type: 'number', description: 'How many of the latest raids to list (1 to 30, usually 8).' } } },
  },
  {
    name: 'seen_now',
    description: "What Sightline last read on the player's own HUD (health, bleeding, poison, armour, shots, energy, the balloon timer), what it noticed this raid, and how their last raid went. Only the player's own HUD: never other players.",
    input_schema: { type: 'object', properties: {} },
  },
]

export const SCREEN_TOOL: HungerToolDef = {
  name: 'screen_picture',
  description: "One picture of the player's captured screen, taken now, to look at with them (a tooltip, a trader's list, their stash). Call it only when the player asks about what is on their screen. Read what is plainly there; do not try to find other players in it.",
  input_schema: { type: 'object', properties: {} },
}

/** Every tool the link offers; the screen picture only with its switch on. */
export function linkTools(picture: boolean): readonly HungerToolDef[] {
  return [...HUNGER_TOOLS, ...EXTRA, ...(picture ? [SCREEN_TOOL] : [])]
}

/** The tools that write down what the player says (in Sightline, on their PC); everything else only reads. */
export const LINK_WRITES: ReadonlySet<string> = new Set(['update_stash', 'quest_progress', 'raid_update', 'check_view'])

/** How Claude should use them (sent when it connects). */
export const LINK_INSTRUCTIONS = [
  "Sightline is the player's own coaching app for HUNGER (Good Fun Corporation's PvPvE extraction game). These tools read its data on their computer: the maps and what can be where, quests, items, their stash, their raid and their raid records. Use them for any fact about the game or the player instead of guessing, and quote their numbers. What a tool finds on the map is drawn on the map in Sightline too.",
  'Call player_state before planning from where they are, raid_log before advice on how they play. When they say what they found, used or sold, that a quest is done, or where they are, record it with update_stash, quest_progress or raid_update.',
  'If a tool says an answer is held, an expedition is on and the player keeps live help off: tell them so and do not look for a way round it. Where things can be is not what is there now, and never claim to know where other players are. No exploits, glitches or anything against the game’s rules. Keep answers short: they may be read between raids.',
].join('\n\n')

/** What a tool says instead of its answer while an expedition is on and live help is off. */
export const LINK_HELD = 'Held: an expedition is on and the player keeps live help off, so this waits until it ends. (Live help is a setting in Sightline: the player’s own decision.)'
