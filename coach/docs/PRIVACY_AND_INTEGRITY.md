# Privacy and competitive integrity

## What Sightline can touch

| Capability | Status | Enforced by |
| --- | --- | --- |
| Pixels of a window or screen the player picked | Yes | OS/Chromium display capture. Single-use consent in `electron/consent.ts` and `electron/main.ts`. A whole-screen share is warned about, in the picker and for the whole session |
| Game process memory, files, modules, handles | **No** | No such API is used or exposed. The renderer is sandboxed and has no Node |
| Renderer network access | **No** | Every `http(s)`/`ws(s)` request from the page is cancelled in `hardenSession()`; the CSP is `connect-src 'self'` |
| Network from the main process | **Only if the player opts in** | Three services, all off by default: (1) cloud features, which call `api.anthropic.com` with the player's own key, with a fixed `baseURL`, or `api.openai.com/v1` with the player's own OpenAI key when they picked ChatGPT for a job (the key is kept in its own file, encrypted by the OS like the Anthropic one, never shown to the page, and sent only to that fixed address; `electron/cloud/service.ts` `openai()`), or, when the player chose their own AI for a job, that AI's OpenAI-style address, accepted only on this computer or a private network (loopback, 10.x, 172.16–31.x, 192.168.x, link-local, `.local`/`.lan`, a bare machine name; no user name or password in it; checked when saved and before every call, `shared/cloud.ts` `localAiUrl`, `electron/cloud/local.ts`); (2) one-time model downloads (speech recognition and natural voices) from GitHub releases, each checked against a pinned SHA-256; (3) on a click of **Download** for an official overhead map: the map's guide page named in the pack and the images on it, https only, on that site family only (`callofduty.com`, `activision.com`, or the community page `mw4camos.com`), size-capped; (4) AoE IV only, once the player has found themselves on AoE4World (History → "Is the coach reading your games right?"): `aoe4world.com` over https, after a match and never during one, to fetch the public summary of that match. The address carries the player's AoE4World profile number (and, for the search, the name they typed); redirects off the site and replies over 8 MB are refused (`electron/aoe4world.ts`). With the profile linked: the player's public games list (up to 200 games) and the summaries of their recent games, one request every 1.5 s, at most 30 per sync, each fetched once. For a build order, on request: one game the player pastes, or AoE4World's public list of recent Ranked games and the summary of one of them. Before a match, when the player types an opponent's name and picks them: that player's public games list (50 games) and the summaries of their last three 1v1 games; never during a match, never unless asked; (5) Discord, only once the player pastes a webhook of their own server (Settings → Discord): after a captured match, the match summary text to that webhook (only `discord.com`/`discordapp.com` `/api/webhooks/…` addresses are accepted; mentions are disabled; redirects refused; `electron/discord.ts`); (6) HUNGER only, on the player's click: the fan atlas `hungermap.wiki` over https, for the three maps' place-position files and the tiles of the map pictures (`electron/atlas.ts`), and on **Check for map updates** the same files asked with the version tags the site gave them, so an unchanged file answers 304 with nothing in it (`electron/mapTags.ts`); redirects off the site are refused and nothing about the player is in the requests; (7) HUNGER only, on a click of **Download item pictures**: `hunger-codex.com` over https, its items list page and the item pictures on it (PNG only, size-capped, at most four at once, kept in `knowledge/hunger.items/`; `electron/itemPictures.ts`); its robots.txt allows these pages. Scan my stash and Find me on this PC run on this PC only: frames are read in memory and never kept; your marker is kept as a short print (its colours, size and ring shares, under 80 characters in the settings), never as a picture. Nothing else about the player is sent |
| A listener on the home network for the HUNGER phone or tablet screen | **Only while the player has it on** (Map → Setup → Phone or tablet; off at every start) | `electron/secondScreen.ts`: an HTTP page on this PC's local addresses that answers only devices on the local network (private, link-local or loopback addresses) and only under this PC's own address with its port (no other host name), pairs a device with a six-digit code shown in the app (five wrong tries change it; ten tries a minute per address), gives a paired device a random token held in memory only (forgotten on Stop sharing or when the app closes; at most four devices), and serves only the page and what the Map tab shows: the map picture (built in or kept), the pins, where you are, what is drawn and the raid timer. Read only; no screen frames, keys or files; strict page rules (no inline script, nothing from elsewhere) |
| A local listener for the player's own Claude app | **Only if the player turns it on** (Settings → Your Claude plan) | `electron/claudeLink.ts`: MCP over HTTP on 127.0.0.1 only (never the network), off by default. It answers only with this computer's random 256-bit key (kept in `userData/claude/link.json`, readable by the player's account only; **Make a new key** replaces it), only under its own address, never a request from a web page (any `Origin` is refused), 64 KB a request, four at once. It offers the HUNGER look-ups the Companion uses, the raid log and what the coach reads on the HUD; it can write only the stash, a quest's state, the haul, a place the player says they are at and which kinds of place the map lists. A picture of the captured window only with its own switch, only when asked for, never written to disk. During an expedition it follows the live help setting like the rest of the app. What Claude is told goes to Anthropic through the player's own app and account; Sightline sends nothing there itself and never sees, asks for or keeps a Claude login |
| The settings of Claude Code | **Only when the player presses Connect plan usage** | `electron/claudeUsage.ts`: adds one `statusLine` command to `~/.claude/settings.json` (a copy is kept beside it as `settings.json.before-sightline`; a status line of the player's own is never replaced; a file that cannot be read is left alone) and **Disconnect** takes it out. Claude Code runs that command on this computer and hands it its status; it keeps only the 5-hour and weekly percentages, when they reset and the time, in `userData/claude/plan-usage.json`. No request is made anywhere |
| Looking for local AIs on this PC | **Only when the player presses Find AIs on this PC** | `electron/cloud/discover.ts`, read-only: (1) a plain `GET /v1/models` to eight fixed addresses on `127.0.0.1` (the usual ports of Ollama, LM Studio, Jan, GPT4All, KoboldCpp, Text Generation WebUI, llama.cpp/LocalAI, vLLM), 1.5 seconds each, with no key and no body; (2) whether each app's usual install folder exists (nothing in it is read); (3) the PC's memory, processor name and graphics card (`nvidia-smi` when present, else the card name Chromium reports). Nothing leaves the computer, nothing is saved, and no model is downloaded by the app. Connecting one sets the local AI address and model names in the AI settings, the same as typing them. |
| A local listener for Counter-Strike 2's Game State Integration | **Only if the player turns it on** (Settings → Game data) | `electron/gsi.ts`: an HTTP listener on 127.0.0.1 only (never the network), off by default, that accepts an update only with this computer's random token, refuses anything over 512 KB, and passes updates to the window. Nothing is sent to the game. The cfg file the game reads is saved by the player through a save dialog; no other game file is touched. While playing, the game sends only the player's own state (no positions, no other players) |
| Keyboard/mouse input, automation, aiming | **No** | No input API is used and no keyboard hook. Three global keys (you choose them) only start and stop talking, mark a moment, and stop capture. A held talk key is told from a tap by the operating system's own repeated reports of that one key; no other key is seen. See [ANTI_CHEAT.md](ANTI_CHEAT.md) |
| Drawing over the game | **No** | The app has one normal window. Nothing is ever composited onto other windows |
| Camera | **No** | The permission handler refuses it |
| Microphone | **Only with voice input on.** With the talk key, only while talking. With **Always listening** (opt-in), while the app runs | Permission is granted for audio-only requests, and only while `voiceInput` is on. With the talk key, the stream closes when recording stops (at most 15 s). With Always listening, the stream stays open until you switch it off, pause it (top bar) or close the app. Speech is found by loudness on this computer and checked by a local voice detector (Silero), which drops game sound and music before anything is transcribed; each stretch is transcribed locally and then dropped. Only a question (with the wake word on, speech that starts with "Coach") is acted on, and only its words go to Claude, as with a typed question |
| Hidden information (fog of war, enemy positions off-screen) | **No** | Only what is on screen is read. The vision prompt and the validator accept only the pack's declared, visible fields |

## Data lifecycle

| Data | Where | How long |
| --- | --- | --- |
| Captured frames | Video element → ImageBitmap → worker → discarded | Milliseconds. At most 2 in flight; dropped (and `close()`d) when analysis falls behind |
| Sampled frames for cloud vision (opt-in) | Downscaled JPEG (or only the pack's HUD crops) → main process → Anthropic API (with Smart reading, read by Haiku 5.5 and, for some frames, the same frame again by the chosen model) | Not stored by Sightline. Anthropic's API data policy applies to the request |
| Voice input audio (opt-in: talk key or always listening) | Renderer memory → main → local recogniser (worker thread) | Discarded after transcription. Never stored or sent. The last thing heard is shown as text in Settings (memory only) |
| Questions and digests sent to Claude (opt-in) | Main process → Anthropic API | Not stored by Sightline beyond the in-memory conversation |
| The coach's review | Built in renderer memory from the session's counts. **Deeper review with Claude** sends the same structured digest (no images) when you click it | Until the next session or a game change |
| Session timeline, conversation | Renderer memory | Until the next session, a game change, or app close |
| Key moments (each death or fight lost, automatic; Settings → Memory) | The frame already sampled for screen reading, downscaled to 960 px, in renderer memory, with what was read about it | This session only: never written to disk, at most 40. Sent to Anthropic only when you ask for its review |
| Marked moments (the mark key) | A downscaled screenshot in renderer memory, plus your note | This session only: never written to disk. Deletable one by one; sent to Anthropic only when you ask for a review |
| A question asked during capture (cloud on) | The current screen, downscaled, sent with the question to Anthropic | Not stored by Sightline |
| Learned screens (menus, loading screens, scoreboards) | `userData/knowledge/<pack>.screens.json`: a 64-bit fingerprint, name and one-line summary per screen (~200 bytes each, at most 400). No images | Until "Forget everything" or deleting that game's data |
| Game knowledge base (when you build one) | `userData/knowledge/<pack>.kb.gz`, gzip-compressed JSON of public web research, with sources | Until deleted on the Ask screen |
| Neural voice and speech models | `userData/models/…`, downloaded once on request, checksum-verified | Until removed in Settings |
| Settings, cloud settings | `userData/settings.json`, `userData/cloud.json` | Until changed. There is no key in these files |
| API key | `userData` key file, encrypted with OS `safeStorage`. If the OS cannot encrypt, it is held in memory for the session only | Until removed in Settings |
| Match records (including per-match fight-factor counts, benchmark readings and AoE IV Town Center idle stretches: numbers only), pattern counts, notes (opt-in, off by default) | `userData/history/`, `tendencies/`, `notes/`, encrypted with `safeStorage` where available (the UI says which) | Until deleted per game, per pattern or per match, or with "Forget everything". Exportable as JSON |
| Maps stitched from the minimap (packs with a minimap) | `userData/knowledge/<pack>.maps/<map>.json.gz`: the minimap's own picture of each map (grey levels), and the callouts and heights placed on it. No frames, no other part of the screen. Demo maps are never saved | Until "Forget everything", forgetting that game's data, or forgetting the map in Settings → Minimap |
| Official overhead maps (packs with maps) | `userData/knowledge/<pack>.official/<map>.png`: the published tactical map images the player imported or downloaded, re-encoded as PNG. Public artwork, not player data; never bundled with the app and never uploaded. Placements of stitched maps on them are kept with the stitched maps | Until removed in Settings → Official overhead maps |
| Counter-Strike 2 game data (Game State Integration, opt-in) | Main process → window → worker, while capturing only | Not stored as such. What the coach draws from it (each round's buy, kills, damage, death and result, and the player's own grenades carried, thrown and held at death, times flashed and caught fire) is kept in the match record when match history is on. `userData/gsi.json` holds only whether the listener is on, its port and its token |
| The football radar (EA SPORTS FC) | Read from the captured frame in the worker, on this computer | The frame is discarded as usual. The match record (when history is on) keeps numbers: average shapes, heat counts, events with their pitch positions, and the last seconds before each goal as positions only |
| HUD digit shapes (Settings → "Read numbers on this PC") | `userData/knowledge/<pack>.hud.json`: where the player marked each number, and the learned shape of each digit as 12×12 grey levels (a few kilobytes). No frames or screenshots | Until "Forget everything" or deleting that game's data |
| AoE4World history (AoE IV, linked profile; "Remember my games") | `userData/aoe4world/aoe4.json`, encrypted like the match history: per public game the date, map, civilisations, result and rating, and for recent games the villager counts at 3–15 minutes, age-up times, the build (times of buildings, units and technologies) and the opponent's three most-made units. Without "Remember my games", memory only | Until "Forget", or deleting that game's data |
| Practice plan ("Remember my games") | `userData/practice/<pack>.json`, encrypted: the foci, targets and each game's number | Until ended, "Forget", or deleting that game's data |
| HUNGER expedition log ("Remember my games") | `userData/expeditions/hunger.json`, encrypted like the match history: per raid the map (and level), when it ended and started (from the player's raid timer), got out or died, the haul's items and counts, quests ticked, party size, where it ended (a point on the map and the nearest named place) and the player's note; what the coach saw on the HUD over the raid, as totals only (seconds bleeding, poisoned, low or with a broken limb, sudden health drops, what was wrong at the end), and for the raid replay up to 240 points of the player's own health over the raid and up to 80 moments (a hit, a heal, an item or place name) with their times, never a picture; and, for raid records, the guns taken in (picked by the player), what killed them (one tap), player kills by who got them (the player and squadmates' names they typed, kept in the settings for next time), the places they were put on the map during the raid (up to 80 points) and the haul's catalogue value. Also the stash's catalogue value just after the raid (for the money tracker), kills said out loud during the raid ("got a kill", "Jon got a kill": counted in memory, put on the raid when it ends) and, with challenge mode turned on, the challenge's name and whether the player said they beat it. Challenge mode's on/off, the quick questions' on/off and the squad names are short settings values. The guns seen in hand come from screen reading when it is on (the weapon name the HUD shows); everything else is what the player said, picked or pressed. **Save as a spreadsheet** writes a CSV only where the player picks in a save dialog. Without "Remember my games", memory only | Until removed one by one, "Clear the log", "Forget", or deleting that game's data |
| HUNGER map versions | `userData/hunger-map-tags.json`: the version tags (ETags) hungermap.wiki gave the map tiles and place-position files fetched on this PC, to check for map updates. Nothing about the player | Until the data folder is deleted |
| Start-up problems | `userData/logs/main.log` (and `main.old.log`): the time and the error when the app could not start, a page did not load or stopped, or an error nothing else caught (the message and where in the code). No game data, no keys, nothing the player typed; never sent anywhere | Until the data folder is deleted (about the last 256 KB is kept) |
| HUNGER map quiz | `userData/quiz/hunger.json`, encrypted where available: per map, the places asked about, with how often each was right and wrong, the last answer and when. Kept whenever the quiz is used (the player's own practice, like the stash) | Until "Start again from nothing" for a map, "Forget", or deleting that game's data |
| HUNGER learnt places (Train it → Places; "Learn places while I play" is off by default) | `userData/scenes/hunger.json`, encrypted where available: per learnt view, the map, a point on it, when, how it was learnt (your marker, between two marker readings, or taught by you) and the view as 270 numbers (edge directions on a 10×4 grid and coarse colour on a 5×2 grid). **No frame, screenshot or thumbnail**, and the numbers cannot be turned back into a picture. At most 1,500 views a map. Frames and pasted screenshots are read in memory and discarded | Until "Forget near a click", "Forget this map", "Forget all", "Forget", or deleting that game's data |
| HUNGER map notes (Train it → Map notes) | `userData/train/hunger.json`, encrypted where available: the notes the player clicked onto the map (kind, point, count, up to 80 characters of their words, and "squad" for ones from a code). Shared only by a code the player copies and pastes themselves | Until removed, "Clear this map", "Forget", or deleting that game's data |
| Game sound (Train it → Sound; off by default, Windows only) | The PC's sound output is heard in the window **in memory only**: the last 4.2 seconds are held to teach a sound or save a clip, then overwritten. Nothing is recorded, written or sent, and speech is never transcribed. `userData/sounds/hunger.json` keeps: the tuning (the loudness and 24-number shape of the player's own shot, shapes they said were not shots, and up to 24 **reference shots**: the distance in metres the player typed or said, with how loud and how dull that shot was, and nothing else: no place, no time, no direction), taught sounds as numbers (up to 80 steps × 24 loudness values, not audio), and **clips the player saved by pressing "Save the last 4 s"** (up to 24, four seconds each at 8 kHz, one byte a sample, with the distance in metres if the player gave one). A clip holds whatever was playing, voice chat included; the app says so beside the button | Until a clip or taught sound is deleted, "Forget all taught sounds, tuning and clips", "Forget", or deleting that game's data |
| Challenge codes, results, share card | A code holds only which challenge, which map and a random seed. A result line and the share card are made from the player's own expedition log and leave the PC only when the player copies or saves them. The player's name for results is in `settings.json` (up to 30 characters, "Me" if empty) | With the settings / the expedition log |
| Build orders | `userData/builds/<pack>.json`, encrypted: the builds the player saved (from their own games or public AoE4World games) and the one in use per civilisation | Until deleted, "Forget", or deleting that game's data |
| Counter-Strike 2 demos (the player opens one) | Read on this computer in a worker thread (`electron/cs2demo.ts`, demoparser2); the file is never changed or sent. What the window gets: the map, players' names and SteamIDs, rounds, kills, damage, blinds, grenade detonations with positions, and each round's buys | Memory only, until the app closes; the player's own SteamID is kept in `settings.json` to find them in the next demo |
| Discord webhook (opt-in) | `userData/settings.json` (the address is the key to post in that channel; it is shown as a password field) | Until removed in Settings → Discord |
| Readings checked against the real game | In the match record (history opt-in): the coach's readings every 20 s (numbers only), and the comparison with AoE4World's summary or with the numbers the player typed. AoE4World's raw reply is not kept | With the match record |
| Usage history (cloud calls only) | `userData/usage.json`, plain JSON: per day, feature, model and game, the number of calls, token counts and estimated USD. No prompts, screens or answers | 400 days, kept whatever the memory setting (it is a spending record); cleared with "Forget the usage history" on the Usage & cost page |
| Research briefs (when the player runs research) | `userData/research/<pack>.json`, plain JSON. Public web guidance about the game, not player data | Until deleted |

- Stored files are written atomically and validated on read.
- Pack ids are pattern-checked, which prevents path traversal.
- The main process refuses to save player data unless the stored setting
  says the player opted in, whatever the renderer asks.

## Competitive integrity policy

1. **When the coach may speak is decided by the policy registry**
   ([POLICY_REGISTRY.md](../POLICY_REGISTRY.md)), per game and mode, and it
   fails closed:
   - an unknown game or mode, "not sure", or a stale review → post-match
     review only;
   - tournament play → nothing at all.
2. **Live tips exist only in Training mode**, and only where the resolved
   policy includes live play. Today that means:
   - offline play against the CPU/AI in the FC and AoE II packs, which is
     Sightline's internal policy and needs sign-off;
   - a declared offline single-player mode of an unlisted game;
   - the fictional Synthetic Arena.
3. **VALORANT is post-match only in every mode.**
4. Everywhere else:
   - live tips become notes for the review;
   - reflective speech happens only at a visible (or player-marked) round or
     match end;
   - speech still playing when the next round starts is cut off;
   - answers to the player's own questions are held until the match ends.
5. The OS's permission to capture the screen is **not** the publisher's
   permission. The app says so on the Policy & privacy screen.

### What we have not verified

- **Publisher policies.** No publisher has been asked. Several registry
  entries rest on search excerpts or on Sightline's own judgement; each needs
  human review before release.
- **Anti-cheat compatibility.** Sightline uses the same OS capture path as
  streaming and recording software and never interacts with game processes.
  Whether a given anti-cheat or tournament ruleset permits a coaching app at
  all is a per-title, per-event question.
- **Recognising where the player is, and game sound (HUNGER, Train it).**
  Both are new and neither has been put to the publisher or checked against
  the game's anti-cheat rules. What they do and do not do:
  - Place recognition places **only the player**, from the player's own
    screen, at a spot the game's own map would also show them. It reads
    nothing but captured frames, and during an expedition its result is
    held until the end unless the player chose live help (their decision,
    shown as such). It never looks for other players.
  - Game sound uses the operating system's loopback of the PC's own sound
    output (Windows), the path recording software uses, granted one press
    at a time and only with the switch on. It reports what a listener could:
    a shot or explosion, near / mid / far from loudness and dullness, a count.
    **It works out no direction and no position** (stereo is mixed to one
    channel before anything is measured). Reference shots the player gives
    a distance for ("that one was 300 m") only set where near (under 100 m),
    mid and far (over 300 m) begin: what comes out is still one of those
    three words, never metres to a shooter, and it is not combined with
    where the player is or which way they face. During an expedition what it
    hears is counted and shown at the end unless live help is the player's
    choice.
  - "I spawned here" and "Measure it on the map" take only what the player
    clicks. The spawn pick puts the player at the spawn point they chose and
    gives the place tracker its start. The measure is the distance between
    two points the player clicked (where they stood, where a squadmate fired
    a reference shot from); it sets the near / mid / far limits like a typed
    distance does. Neither works out, draws or stores where anyone else is.
  - "Check near you" and the key spawn list use two things only: the fan
    atlas's map data built into the app (which loose-loot spots roll from a
    keys table, and each key's share of that table) and the player's own
    shown spot or a place they name. It lists where a key or a container
    can be, never what is there now, and never where another player is: the
    one line about other players is a fixed caution that key spots are
    busy. Ticks are the player's own and last one raid. The toggles (which
    kinds show, how far the list looks, kept on the map or not) are a
    choice saved in this PC's app storage and nowhere else; drawn on the
    map they are the same list, held the same way. During an
    expedition the list, its map drawing and the spoken "key spawn close"
    line are held with the rest of live help unless live is the player's
    choice.
  - The spawn opener uses the spawn the player picks themselves and the
    same map data: the nearest key spawns and the ones on the way to their
    own active quests. It is held with live help like the list. The key log
    is the player's own count (ticks of key spots and the keys they say a
    spot gave them), by map and spot, with no times beyond the day of the
    last find and nothing about anyone else. It is written to disk only
    inside the raid records file, so only with Remember my games on, and
    "Clear my key log" empties it.
  - Neither was tuned on real HUNGER footage or audio (only synthetic
    scenes and sounds), so how well they work in the game is not known yet.
- **Blocked capture.** Some games block capture (protected or excluded
  windows give black frames) or use exclusive fullscreen. The coach then
  reports that it cannot see, and infers nothing. It does not try to work
  around the block.

## Honesty in what it says

- It reasons only about visible events and records the evidence for each,
  for example "scoreboard 1–1 → 1–2" or "goal replay on screen · confidence
  91%".
- An unknown value is unknown, not zero. Readings expire, and a stale state
  stops all inference.
- **A vision model's answer is an observation, not a fact.** It is validated
  against the pack, carries a confidence, and needs confirmation where it
  matters: a goal needs a scoreboard change read twice, or once with high
  confidence.
- **Claims are graded,** with counterexamples shown. Wording strength follows
  the grade, and templates never use causal or absolute words; a test
  enforces this.
- **AI-phrased answers are labelled,** and are built only from the recorded
  numbers.
