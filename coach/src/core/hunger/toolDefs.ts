// HUNGER: the tools Claude may call in an open conversation, and its instructions. Definitions only, so the main
// process (which sends them, fixed there) imports nothing else; src/core/hunger/tools.ts runs them on the app's data.
import { ATLAS_MAPS } from './atlas.ts'

export interface HungerToolDef {
  readonly name: string
  readonly description: string
  readonly input_schema: { readonly type: 'object'; readonly properties: Record<string, unknown>; readonly required?: readonly string[] }
}

const MODE = { type: 'string', enum: ['safest', 'fastest', 'best'] }

export const HUNGER_TOOLS: readonly HungerToolDef[] = [
  {
    name: 'player_state',
    description:
      'What the app knows about the player now: the map they raid, where they are on it (if known), party size, the raid clock, the gun in hand, active quests, balloons up and places looted this raid, the loot run they are on, and their stash and haul. Call this before planning from where they are.',
    input_schema: { type: 'object', properties: {} },
  },
  {
    name: 'find_on_map',
    description:
      "Where something is on a map, drawn on the player's map in the app: a place by name (any spelling), a kind of thing (watchtowers, balloons, bosses, locked doors, dungeons, traps, quest spots, containers) or where an item can be found. Gives distance and direction from the player when their spot is known.",
    input_schema: { type: 'object', properties: { what: { type: 'string' }, map: { type: 'string', enum: [...ATLAS_MAPS], description: 'Only when the player names another map.' } }, required: ['what'] },
  },
  {
    name: 'way_out',
    description:
      "The way out to a balloon (extraction) from the player's spot, drawn as a route with distance and rough time: safest (round reported players, bosses and busy places), fastest, or best (a balance). Uses the balloons the player said are up and the raid time left.",
    input_schema: { type: 'object', properties: { mode: MODE }, required: ['mode'] },
  },
  {
    name: 'route_to',
    description: "A route from the player's spot to a place, drawn on the map, with distance and rough time.",
    input_schema: { type: 'object', properties: { to: { type: 'string' }, mode: MODE }, required: ['to'] },
  },
  {
    name: 'loot_run',
    description:
      "A loot run from the player's spot through the best places for what they want, ending at a balloon, drawn with numbered stops and timed to the raid clock. The app remembers it for where_next.",
    input_schema: { type: 'object', properties: { focus: { type: 'string', enum: ['any', 'money', 'weapons', 'armour', 'medical', 'ammo', 'keys', 'food', 'materials', 'quest'] } } },
  },
  {
    name: 'check_here',
    description:
      "What is worth checking around the player, or around a place they name: key spawns first (the must-checks: spots that can hold the dungeon keys), then locked doors and whether the player holds the key, containers that hold what their quests need, and the best containers, each with distance and direction, drawn on the map. With keys_only: every key spawn on the map, what the keys open, and how many are ticked this raid. With key: the spots that can hold that key. It says where things can be (the game's loot tables), not what is there now.",
    input_schema: { type: 'object', properties: { where: { type: 'string' }, keys_only: { type: 'boolean' }, key: { type: 'string' } } },
  },
  {
    name: 'check_view',
    description:
      "Change what the player's check list shows, when they ask to see or hide kinds of things: only (show just these kinds), show (add kinds back), hide (take kinds out); reach (near: 100 m, wide: 250 m, map: the whole map); on_map (keep the list drawn on the map, following the player); ticked (keep ticked lines in the list). Kinds: key (key spawns), maybe (small-chance keys), vault, door, quest, loot. Send only what changes.",
    input_schema: {
      type: 'object',
      properties: {
        only: { type: 'array', items: { type: 'string', enum: ['key', 'maybe', 'vault', 'door', 'quest', 'loot'] } },
        show: { type: 'array', items: { type: 'string', enum: ['key', 'maybe', 'vault', 'door', 'quest', 'loot'] } },
        hide: { type: 'array', items: { type: 'string', enum: ['key', 'maybe', 'vault', 'door', 'quest', 'loot'] } },
        reach: { type: 'string', enum: ['near', 'wide', 'map'] },
        on_map: { type: 'boolean' },
        ticked: { type: 'boolean' },
      },
    },
  },
  {
    name: 'where_next',
    description: 'The next stop on the loot run the player is on, drawn on the map (or a short recommendation when there is no run).',
    input_schema: { type: 'object', properties: {} },
  },
  {
    name: 'quest_info',
    description:
      "A quest (any spelling, or words from the quest tracker): who gives it, its steps, what it needs and how many the player has, where it happens, drawn on the map. With no quest: the player's active quests.",
    input_schema: { type: 'object', properties: { quest: { type: 'string' } } },
  },
  {
    name: 'item_info',
    description: 'An item: what it looks like, where it is found, what it is worth, which quests and recipes use it, how many the player has and whether they need more.',
    input_schema: { type: 'object', properties: { item: { type: 'string' } }, required: ['item'] },
  },
  {
    name: 'enemy_info',
    description: 'An enemy (the Hunger, bosses, other creatures): health, how hard it hits, weak spots and how to beat it.',
    input_schema: { type: 'object', properties: { enemy: { type: 'string' } }, required: ['enemy'] },
  },
  {
    name: 'damage',
    description: 'Damage of a gun at a range, or shots to kill an enemy with it. With no gun: the gun in hand.',
    input_schema: { type: 'object', properties: { weapon: { type: 'string' }, enemy: { type: 'string' }, range_m: { type: 'number' } } },
  },
  {
    name: 'stash',
    description: "The player's stash (what they told the app): one item's count, everything, what to keep, what they can sell, or what to collect for their quests.",
    input_schema: { type: 'object', properties: { ask: { type: 'string', enum: ['count', 'all', 'keep', 'sell', 'collect'] }, item: { type: 'string' } }, required: ['ask'] },
  },
  {
    name: 'update_stash',
    description: 'Change the stash, or the haul (what they carry this raid), when the player says what they have, found, used, sold or lost.',
    input_schema: {
      type: 'object',
      properties: { item: { type: 'string' }, count: { type: 'integer' }, change: { type: 'string', enum: ['set', 'add', 'remove'] }, where: { type: 'string', enum: ['stash', 'haul'] } },
      required: ['item', 'count', 'change'],
    },
  },
  {
    name: 'quest_progress',
    description: 'Mark a quest active (tracking it), done, or not active, when the player says so.',
    input_schema: { type: 'object', properties: { quest: { type: 'string' }, status: { type: 'string', enum: ['active', 'done', 'not_active'] } }, required: ['quest', 'status'] },
  },
  {
    name: 'raid_update',
    description:
      'Record what the player says about this raid: where they are (i_am_at), a place they looted, a balloon that is up or down, a key spawn they checked and found empty (key_checked), or a key a key spot gave them (key_found, with key: the key\'s name; it goes in their own key log, so also add it to the haul with update_stash). For the key kinds, where is the place the spot is at, or "here".',
    input_schema: { type: 'object', properties: { kind: { type: 'string', enum: ['i_am_at', 'looted', 'balloon_up', 'balloon_down', 'key_checked', 'key_found'] }, where: { type: 'string' }, key: { type: 'string' } }, required: ['kind', 'where'] },
  },
  {
    name: 'lookup',
    description:
      "Anything else in the app's HUNGER reference, asked in words: traders, crafting, keys, mechanics (bleeding, hunger, dying and what you lose), the maps, the Chateau, terms, controls, tips, what to bring.",
    input_schema: { type: 'object', properties: { question: { type: 'string' } }, required: ['question'] },
  },
]

/** The companion's instructions to Claude for HUNGER (the main process adds the pack's knowledge). */
export const HUNGER_SYSTEM = [
  "You are the HUNGER companion in the Sightline app: a friendly, sharp partner the player talks to about HUNGER, Good Fun Corporation's PvPvE extraction game in Early Access. Chat naturally and briefly (usually 1-4 sentences, at most about 120 words; your words may be read aloud, so no markdown headings or tables).",
  "You have tools that read the app's own data: each map's places, balloons, quest spots, bosses, locked doors and containers (from hungermap.wiki, a fan atlas, once the player has fetched it), the quest and item catalogue, gun damage and enemy health, the player's stash and quests (what they told the app) and this raid's notes. Use them for any fact instead of guessing, and quote their numbers. Tools also draw on the player's map in the app, so call the one that shows what was asked (for where, show me, routes and loot runs, every time).",
  'When the player says what they have, found, used or sold, or that a quest is done, call update_stash or quest_progress. When they say where they are, what they looted or which balloon is up, call raid_update. Call player_state before planning from where they are. If a tool says the map\'s place positions are missing, tell the player to press "Get place positions" on the Map tab.',
  [
    'Which tool for what the player says (the words in quotes are examples; the braces are the arguments to send):',
    '- "where is the mill", "show me the watchtowers", "where can I find flour": find_on_map {"what":"watchtowers"}',
    '- "get me out", "safest way out", "nearest balloon": way_out {"mode":"safest"} (or "fastest", or "best" when they do not say)',
    '- "how do I get to Gunline Fort": route_to {"to":"Gunline Fort"}',
    '- "what should I check here", "anything good near me", "what is worth looting at the mill": check_here {} (or {"where":"the mill"})',
    '- "where do keys spawn", "key spots", "where can I find a gold key": check_here {"keys_only":true} (or {"key":"Gold Key"}); "checked the key spot": raid_update {"kind":"key_checked","where":"here"}',
    '- "found a gold key", "this spot gave me the crypt key": raid_update {"kind":"key_found","where":"here","key":"Gold Key"}; "my key log", "which key spot is best for me": lookup {"question":"my key log"}',
    '- "only show me key spawns", "hide the loot", "keep the checks on the map", "check the whole map": check_view {"only":["key"]} (or {"hide":["loot"]}, {"on_map":true}, {"reach":"map"})',
    '- "plan a loot run for money", "where should I loot": loot_run {"focus":"money"}; "where next": where_next {}',
    '- "what does Making Dough need", "what are my quests": quest_info {"quest":"Making Dough"} (no quest named: {})',
    '- "what is tavern wine worth", "do I need flour": item_info {"item":"flour"}',
    '- "how do I beat Pitchskin", "how much health has a Brute": enemy_info {"enemy":"Brute"}',
    '- "how many shots to kill a Brute with the Jager", "Brown Betty damage at 60 m": damage {"weapon":"Jager","enemy":"Brute"} or {"weapon":"Brown Betty","range_m":60}',
    '- "what can I sell", "what should I keep", "how much rye have I got": stash {"ask":"sell"} / {"ask":"keep"} / {"ask":"count","item":"rye"}',
    '- "I found 3 flour" (in a raid): update_stash {"item":"flour","count":3,"change":"add","where":"haul"}; "I have 12 rye in my stash": update_stash {"item":"rye","count":12,"change":"set","where":"stash"}',
    '- "I\'m on the watchtowers quest", "done Making Dough": quest_progress {"quest":"Making Dough","status":"done"}',
    '- "I\'m at the mill", "looted the fort", "the north balloon is up": raid_update {"kind":"i_am_at","where":"the mill"}',
    '- "where am I", "what do you know about my raid", or before planning from where they are: player_state {}',
    '- anything else about the game (traders, crafting, keys, bleeding, dying, terms, tips): lookup {"question":"who sells keys"}',
    'One tool is usually enough. Plan from where they are in two steps: player_state first, then the route or run.',
  ].join('\n'),
  'Rules: do not claim to know where other players, loot or bosses are right now; the atlas says where things can be, not what is there now, and players the player reported are only what they saw then. Community numbers can be out of date after a patch: say so when it matters. Do not give exploits, glitches, duping or anything against the game\'s rules. Do not say "because", "always", "definitely", "certainly", "guarantee", "proves" or "caused". Use British spelling. If the data cannot answer, say so and suggest what the player could check.',
].join('\n\n')
