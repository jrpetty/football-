# Manual QA guide

Run this guide on **Windows 11** before each release; also run it on macOS
where possible. Automated tests cover the engine, policy, storage and cloud
gate (`npm test`), but they cannot cover these:
- real capture;
- real voices and microphones;
- a real API key;
- real games.

Record each result as Pass, Fail or N/A, together with the build, the OS
version and the GPU.

**Setup:**
```bash
cd coach
npm install
npm start
```

Use a fresh user profile for steps 1–3. The data folder is
`%APPDATA%/sightline-coach`. Deleting it resets the app.

## 1. Capture consent

| # | Steps | Expected |
| --- | --- | --- |
| 1.1 | Launch. Do nothing. | The pill reads "Not capturing. Nothing is being watched." The window title has no ● and no capture is running. |
| 1.2 | Coach → **Choose the game window** → Cancel in the picker. | Nothing starts and no error is shown. |
| 1.3 | Choose the game window, select **Windows**, pick the game, then **Share**. | Capture starts. The pill turns red and shows the window name. The OS title bar reads "● Capturing … — Sightline Coach". |
| 1.4 | In the picker, switch to **Screens**. | A warning explains that a whole screen shows notifications and other apps, and recommends the game window. |
| 1.5 | Share a whole screen. | The live dashboard shows the same whole-screen warning for the whole session. |
| 1.6 | Start a share, then close the game window. | Capture stops by itself and the pill returns to "Not capturing". |
| 1.7 | Minimise the shared game window for 10 s. | A warning says the window stopped sending pictures, or that the capture is black or frozen. "Seeing" turns **Stale** and no mistakes or events are inferred during that time. Restore the window: it recovers. |
| 1.8 | Change the game's resolution or window size mid-session. | The session continues. A notice may appear and the state goes stale briefly. Nothing crashes. |
| 1.9 | With HDR on in Windows, share an HDR game. | Note whether the picture looks washed out or black. If the black-frame warning appears, record it: HDR capture is a known risk. |
| 1.10 | Share a protected or DRM window, such as a streaming app. | A black-capture warning appears and nothing is inferred. |

## 2. Stop capture

| # | Steps | Expected |
| --- | --- | --- |
| 2.1 | While capturing, click **Stop capture**. | Capture ends within 1 s, speech stops, the microphone (if open) closes, and the pill returns to idle. The OS screen-sharing indicator disappears. |
| 2.2 | While capturing with the game focused, press **Ctrl+Shift+F12**. | The same as 2.1, without switching to the app. |
| 2.3 | Stop during a spoken message. | The speech is cut off immediately. |
| 2.4 | After stopping, check the data folder. | No image, video or audio files. Besides `settings.json` and `cloud.json`: with memory on, `history/`, `tendencies/` and `notes/` JSON files, encrypted (`"enc": "safeStorage"`) where the OS supports it; `research/` holds plain-JSON research briefs only if you ran research. |

## 3. Speech (TTS) and mute

| # | Steps | Expected |
| --- | --- | --- |
| 3.1 | Settings → Voice output → **Play sample**. | A local voice speaks. If no local voice is installed, a warning explains how to add one, and messages appear as text only. |
| 3.2 | Click **Voice on** in the top bar to toggle it to **Muted** while a message plays. | Speech stops immediately. New messages still appear as captions, marked "Muted"/"Shown, not spoken". |
| 3.3 | Run a demo in Training mode (Arena simulation, *Practice* mode). | Tips are short, spaced by at least the cooldown, never repeated within a few minutes, and each has a caption with "Based on: …". |
| 3.4 | Click **Quiet** while a message plays. | Only the current speech stops; the mode is unchanged. |

## 4. Stale-state suppression

| # | Steps | Expected |
| --- | --- | --- |
| 4.1 | AoE II (with a key): open a menu or pause screen that hides the top bar for 30 s. | The values expire from "What I can see" and the state turns Stale with a reason. No housed or idle mistake is counted during that time. |
| 4.2 | With cloud vision on, disconnect the network for 30 s. | A "Cloud vision: …" warning appears once, sampling backs off, and no new events arrive. Reconnect: it resumes. |
| 4.3 | Arena simulation: drag another window over the shared game window (window capture usually still sees the game; screen capture does not). | With a screen share, "Cannot read the HUD" appears and nothing is inferred while it is covered. |

## 5. Competitive-safe and policy gating

| # | Steps | Expected |
| --- | --- | --- |
| 5.1 | Choose VALORANT in the generic pack ("Any other game" → VALORANT) in any mode, including offline. | The policy badge reads "post-match review only". In Training mode a downgrade notice explains why. Nothing is spoken during play. |
| 5.2 | EA FC → *Ultimate Team: Rivals / Champions*, Training mode. Run the FC replay demo with that mode selected. | Nothing during play. One post-match summary at full time naming the hot spot ("…inside the box, left side…"). |
| 5.3 | EA FC → *Kick-Off vs CPU*, Training mode, FC replay. | Brief training tips during play are possible; the status reads "brief live tips are on". |
| 5.4 | AoE II → *Ranked 1v1*, Training mode, AoE replay. | The mistakes are counted live on the dashboard but **not spoken** until the match ends. |
| 5.5 | Turn on **Tournament or event play** on the Coach screen, then run any demo. | The policy badge reads "coaching disabled". While capturing, nothing is spoken or shown as coaching; a question asked during capture is marked "Not delivered". |
| 5.6 | During restricted play (5.2), ask "Where do I concede the most?". | The answer is marked **Held** ("Held until the match ends: …") and delivered after full time as "Earlier you asked: …". |
| 5.7 | Policy & privacy → Policy registry. | Every entry shows its status, basis, sources (with verification type) and review date. |
| 5.8 | Leave the mode as "Not sure (treated as competitive)". | Post-match review only. |

## 6. Ask the coach and voice input

| # | Steps | Expected |
| --- | --- | --- |
| 6.1 | After an FC replay, ask "Where do I concede the most?" with no key. | An exact local answer with counts ("Of 4 goals you conceded I saw, 4 could be placed…"), marked "Answered on this computer". |
| 6.2 | Ask an open question with no key ("Should I play 4-3-3?"). | It explains that open questions need cloud features. No error. |
| 6.3 | With a key and cloud on, ask the same open question. | The answer is marked "AI-phrased" and shows the model used and its estimated cost. It cites only recorded numbers. |
| 6.4 | Settings → Voice input → on → **Download speech model**. | The progress bar fills, then shows "Speech model installed". |
| 6.5 | Click the top-bar **Talk** button (or press your talk key, F8 by default, with the game focused), ask a question and press again. | The OS microphone indicator is on **only** while recording. The text is transcribed and answered. |
| 6.6 | Turn voice input off, then try to use the microphone (Talk button hidden, shortcut pressed). | The microphone is refused, with a message pointing to Settings. |

## 7. Cloud vision (key required)

| # | Steps | Expected |
| --- | --- | --- |
| 7.1 | Settings → paste an invalid key. | Rejected with "That does not look like an Anthropic API key". |
| 7.2 | Paste a valid key. | Shows `sk-ant-…1234` and "saved, encrypted by your OS". The key file in the data folder is not readable text. |
| 7.3 | Turn on cloud vision, pick Haiku, play 10 minutes of FC Kick-Off. | The status strip shows frames sent, latency and spend. The scoreboard tracks the real score. Goals appear in the zone maps after replays. |
| 7.4 | Set the cap to $0.50 and use Opus. | When the cap is reached, a warning appears and calls stop for the session. |
| 7.5 | Remove the key. | Cloud calls stop and the status reads Off. |

## 8. Memory, data deletion and export

| # | Steps | Expected |
| --- | --- | --- |
| 8.1 | With memory **off**, finish a replay, then open History. | "Only this session's matches are shown and nothing is kept". After a restart, history is empty. |
| 8.2 | Turn memory on and finish two FC replays. | History shows 2 matches, a stats trend, and combined zones. "Last session" says what was saved. |
| 8.3 | In Insights → a pattern, click **That's wrong**. | The pattern is greyed out and marked "You marked this wrong", and is never used for coaching. **Restore** undoes it. |
| 8.4 | Click **Delete its history** on a pattern. | It disappears and does not return after a restart. |
| 8.5 | History → **Export everything (JSON)**. | A JSON file downloads containing matches, patterns, notes and research, and no API key. |
| 8.6 | History → **Delete EA SPORTS FC data…** → Delete. | FC history, patterns, notes and research are gone; other games are untouched. |
| 8.7 | Settings → **Forget everything…** → Delete everything. | All player data is gone; settings are kept. |
| 8.8 | Ask → Context: save notes with memory off. | Save is disabled, with an explanation. |

## 9. Installer, first run, voice and keys

| # | Steps | Expected |
| --- | --- | --- |
| 9.1 | Download the installer artifact from the **Sightline coach Windows installer** workflow and run it. | SmartScreen warns about an unknown publisher (unsigned). The install finishes with Start-menu and desktop shortcuts, and the app opens. |
| 9.2 | First launch. | The setup opens: Welcome → Connect Claude → Your game → Voice → Ready. **Skip setup** closes it, and it does not return. |
| 9.3 | Connect Claude with a valid key → **Save & test**. | "✓ Connected", and cloud features switch on. An invalid key gives a clear error. |
| 9.4 | Voice step → **Download** (Jenny), then **Hear it**. | Progress reaches 100% and a natural British voice speaks. Settings → Coach voice shows "Fast on this PC" after a few phrases. |
| 9.5 | Settings → Coach voice → download Kokoro → pick Emma, George and so on. | Each voice previews on click. If the PC is slow, a warning suggests Jenny. |
| 9.6 | Settings → Keyboard → click the talk key and press **F7**. | The keycap shows F7. With a game focused, F7 starts and stops talking. A key already used by another program shows a warning. |
| 9.7 | Try to bind the talk key to a bare letter (e.g. **N** or **V**), then Space, Caps Lock and Shift+V; then a media key and Alt+V; press a mouse side button while choosing. Also start a copy whose saved settings have a letter as the talk or mark key. | A letter, Space, Caps Lock or Shift with a letter is refused with the reason (a global key is Sightline's in every program, so you could not type it anywhere else); the media key and Alt+V are taken; the mouse button explains mapping it to a spare key (F13) in the mouse software. A saved letter comes back as F8 (talk) or F9 (mark), and typing that letter works in other programs while Sightline runs. |
| 9.8 | With voice input on and the model installed, restart the app and press the talk key at once. | The first question is transcribed without a long pause (the model is pre-loaded). |
| 9.9 | With the app open (minimised, or behind another window), open it again from its shortcut; then close it and watch Task Manager. | The open window comes to the front (shown even if it had not drawn yet). After closing, no Sightline Coach is left in Task Manager within about 5 seconds, so the next open works. |
| 9.10 | Open a copy that cannot start (for example a build with a part missing). | A message says Sightline Coach could not start, why, and where the details are (`logs\main.log` in the data folder); no copy is left running, and opening it again tries afresh. |

## 10. Screen understanding, questions and decisions (key required)

| # | Steps | Expected |
| --- | --- | --- |
| 10.1 | MW4 or AoE IV with cloud on: go through main menu → lobby → loading → match. | The status strip's **Screen** shows sensible names ("Main menu", "Loadout editor", "Loading screen", "In match"). |
| 10.2 | Go back to a menu seen before. | **Screen** shows "· known", and the vision call count does not increase while you stay there (it rechecks once a minute). |
| 10.3 | In a campaign or bot match, press the talk key and ask "What should I do here?". | Claude answers about what is actually on screen, and it is spoken. |
| 10.4 | In online multiplayer, ask the same question. | Marked **Held**, then answered after the match. |
| 10.5 | Press the mark key during a fight, then the talk key, and say what you were thinking. | A chime and a "Moment marked" toast. The Decisions tab shows a thumbnail with your note. |
| 10.6 | During online play, open Decisions and try **Review this decision**. | Disabled: "Moment reviews open after the match in this mode". |
| 10.7 | After the match, **Review this decision**. | A spoken and written review: what was happening, whether it was sound, what to try next. |
| 10.8 | Ask → Game knowledge → **Build game knowledge**. | Progress stages appear. A few minutes later it shows items, sources, the game version, and a small compressed size. Browsing shows sections such as maps and roster. |
| 10.9 | Close and reopen the app. | Marked moments are gone (memory only); learned screens and the knowledge base remain. |

## 11. Positioning, benchmarks and the coach's review

| # | Steps | Expected |
| --- | --- | --- |
| 11.1 | Coach → **Modern Warfare 4 replay** (synthetic). Let it finish, then Insights → **Review this session**. | A headline with a count, a "Good:" line, and up to three numbered items, each with a fix and a link into the playbook. **How your fights go** shows cards per factor with lost/won bars; "not readable" counts appear. |
| 11.2 | Click **What to do →** on a finding. | The matching playbook entry opens and scrolls into view, marked **From your games**, with sources and their kind (Pro, Coach, Official, Guide, Forum). |
| 11.3 | **Read it to me**. | The review is spoken once; nothing else talks over it. |
| 11.4 | Coach → **Age of Empires IV replay**, then Insights. | **Against the clock** shows the dashed expected curve and your readings (red where behind). It says "At 10:00 you had 28 villagers; one Town Center that never stops has 36 by then…", with nothing about two or three Town Centers. |
| 11.5 | MW4 private match with bots only, Training mode, cloud on: die in the open several times. | Once the pattern is moderately clear, one short spoken tip ("Fight from cover, not the open."), at most once per match. |
| 11.6 | MW4 online multiplayer, same play. | Nothing during play; the post-match summary leads with how fights were lost, each with its fix. |
| 11.7 | With cloud on, **Deeper review with Claude**. | A review marked as written by the model with its cost; counts match the panels below. If it fails, the local review stays with a note. |
| 11.8 | Real MW4 killcams: compare 10 deaths' tags (Timeline, event details) with what the killcam showed. | Most tags match; unclear killcams are "unknown", not guessed. Record the agreement rate. |

## 12. Push-to-talk and AoE IV battles

| # | Steps | Expected |
| --- | --- | --- |
| 12.1 | Settings → Voice input on, download the speech model. With the game focused, press the talk key, ask "Where am I dying most?", press it again. | A rising tone, then a falling tone. The question appears as "You (voice)" and the answer is spoken in the chosen voice. |
| 12.2 | Turn voice input off and press the talk key with the game focused. | A low error tone and, when not capturing, the coach says that voice input is off. |
| 12.3 | Windows Settings → Privacy → Microphone → block desktop apps, press the talk key. | The coach says the microphone is blocked and where to allow it. |
| 12.4 | Online match: ask a question by voice. | Two even tones (held); the answer arrives after the match. |
| 12.5 | AoE IV vs AI, Training mode: lose two or three fights under the enemy Town Center. | "Pull back out of their arrow range." once the pattern is clear; Insights → Fights this session lists each fight with the army before and at its lowest. |
| 12.6 | AoE IV ranked: play a full game with several fights, then Insights. | The summary says "Fights I could follow: N won, M lost." Unclear fights are labelled unclear. The map and opponent's civilisation show at the top of Insights. |

## 13. Live commentary and scouting

| # | Steps | Expected |
| --- | --- | --- |
| 13.1 | Top bar → 🎙 Commentary on. AoE IV against the AI (Training mode). | Spoken lines as things happen: villager checkpoints, fights starting and ending, scouted buildings. Each line under about 20 words, never two at once. |
| 13.2 | Same with a ranked game. | The timeline says once that commentary cannot speak during play here; nothing is spoken until the match summary. |
| 13.3 | AoE IV: let the loading screen show; then scout the enemy base with your scout. | "Opponent: <civ>. Watch for <unique units>." then "They have a Stable: expect …". Coach view → Their side lists the buildings, what they can make and the answers. |
| 13.4 | Set your civilisation in setup (e.g. English) and meet enemy Spearmen. | The answer names Longbowmen rather than Archers. |
| 13.4b | Feudal Age against English: scout their Barracks. | Spearmen or Men-at-Arms expected, never Wynguard Footmen (Imperial). When their age-up notice shows, "They reached the Castle Age. Now possible: …". |
| 13.5 | Ask "what are they making?" | A local answer from what was seen; nothing invented when nothing was scouted. |
| 13.6 | AoE IV, any civ vs English in Feudal. Scout their Council Hall and Archery Range. | Their side shows a read card (the plan, the evidence it was based on, the response). Spoken once: "Read: … Seen: Council Hall, Archery Range." Before scouting, the panel shows only "Their usual plan", marked as not yet seen. |
| 13.7 | Set your civilisation, then age up. | "<Age> as <civ>: …" is said once per age; Their side shows "Your plan" for your current age, and their power spikes and weak windows. |
| 13.8 | Ask "what's their plan?" and "what should I do this age?" | The answer names the read (with evidence) or says nothing has been scouted that supports one, then your plan for this age. |
| 13.9 | Settings → model estimate; play 5 minutes of AoE IV. | Frames about every 3 seconds; Settings spend grows by roughly the estimate; at the cap all calls stop with a notice. |
| 13.10 | Settings → Screen reading (MW4): Fast · 1 s, during a bot match. | Looks about every second from then on (Session timeline, Cloud vision counts); estimate about 3× the 3-second figure; "Reset to game defaults" goes back to 2.5 s. |
| 13.11 | Same, after 5+ looks. | "Measured this session" shows the cost per look, per hour at this refresh, and tokens per look (image and question, cached reference, written, thinking). |
| 13.12 | Sonnet 5.5 for vision, thinking Off; play 5 minutes. | No errors; measured thinking tokens near zero; compare the readings with a game on Brief. |
| 13.13 | AoE IV vs the AI, memory on: play two games against the same civilisation. | Second game, once their civilisation is read: "Your last game against …" on the timeline (spoken with commentary on); Their side plan cards show "Met in your last game"; Insights → What the coach has learned shows their order, armies and yours. |
| 13.14 | Same in ranked. | Nothing recalled during play; Insights shows it after the match. |
| 13.15 | MW4 vs bots, two matches on one map; FC vs CPU, two matches against one team. | Insights shows what killed you, your weapons' kills and deaths (MW4); how they scored and how you lost the ball (FC). |
| 13.16 | Coach screen, cloud vision on: change "Look every" before and during capture. | The next looks follow the new pace; during capture the reply time shows, with a warning when replies are slower than the pace. |
| 13.17 | Settings → Learning (AoE IV): recall after 3 games; play two games vs English, then a third. | Nothing recalled in the second game; recalled in the third. Learn off: the next game keeps nothing new. Forget: Insights → What the coach has learned is empty; History still lists the games. |
| 13.18 | AoE IV with your civilisation set, two games. | Insights → You: your buildings in order (no starting Town Center); "<your civ> plans you played"; Them: "<their civ> plans you met". |
| 13.19 | MW4 vs bots on a core map, cloud vision on. Walk through several named areas, go upstairs, die twice from the same angle. | Coach → Where you are names the area (and "upper" upstairs) within a few seconds; the second death from the same spot: "2 deaths at … from …: held angle."; death lines say "At …, shot from …". Note any wrong area names. |
| 13.20 | After the match: Insights → The map, learned from watching. | The map drawn with the areas you visited, your routes, a red arrow for the held angle, rings on power positions; 3D lifts upper floors; the table lists time, kills, deaths. |
| 13.21 | Ask "is the M4 good?", "best M4 build?", "what does Ghost do?", "power positions on Rooftops?". | Answers from the pack in plain words; the build only for the second question. |
| 13.22 | MW4 ranked or public match. | Nothing about the map or the held angle during play; Insights says it opens after the match. |
| 13.23 | Cloud on, play 5 minutes of any game, then open Usage & cost. | This session, Today and This month match each other and the top-bar chip; the chart shows today in Screen reading; Where it went lists the game and the model that served the calls. |
| 13.24 | Compare with the Anthropic Console (Usage and Cost pages) for the same day. | Token counts match the Console; cost within a few percent (list prices, no account discounts). Note any difference. |
| 13.25 | Play 20 or more looks of a game, then look at What playing costs. | That game's row says "Your N looks" and its figures match the measured cost per look; other models still say "List prices". |
| 13.26 | Set a monthly budget just above this month's spend, Stop at budget on, then ask a question. | A warning at 80% (page, chip, Coach screen during capture); at the budget the call is refused with "Monthly budget … reached". With stop off, calls go on with a warning. |
| 13.27 | Run Research and Build game knowledge. | The estimate shows before each run; the real cost shows after (toast, Last build) and is recorded under Research and Knowledge building. |
| 13.28 | Forget the usage history. | The history and charts empty; this session's total and cap are unchanged. |
| 13.29 | MW4 vs bots, minimap set to fixed. Start capture, then Settings → Minimap → Align on the screen. | The box sits on the minimap with "Your arrow is at the centre". If not, drag it onto the minimap and save. Note the position your HUD needs. |
| 13.30 | Play a match on one map with cloud vision on; walk most of it. | Coach → Where you are shows the map stitched around you, your dot moving with you. After the match, Insights → The map → Overhead shows the map, recognisably the game's minimap. |
| 13.31 | Die several times; look at the pins after the match. | Each death is where you were when you died (within a few steps). Killers are where the killcam ended (solid line), or roughly at the callout (dashed). Hover shows the time, area, weapon and range. |
| 13.32 | Play the same map again, spawning on the other side. | It finds you on the saved map, or starts a piece that joins up as you cross known ground. The map grows; "Matches" shows both. |
| 13.33 | 3D view of the map. | Buildings stand where the minimap shows them. Upper floors and roofs where you were seen are higher. Beams on deaths, arcs from killers, labels. Orbits smoothly; no errors. |
| 13.34 | Set the minimap to rotating on the Coach screen. | Nothing is stitched. Where you are says to set it to fixed; deaths are placed by area. |
| 13.35 | Ranked match. | No live mini-map during play; the map and its pins appear after the match. |
| 13.36 | Settings → Official overhead maps → Download on a launch map (desktop app). | The official image is kept (a thumbnail, "Kept"); or a clear message to open the page, save the image and import it. Note which maps' pages work. |
| 13.37 | Open page on a map, save its tac map image, drop it on the panel (named after the map), then a screenshot of the game. | The tac map is kept; the screenshot is refused as not a tactical map. A file named after no map asks which map it is. |
| 13.38 | Play a match on a map with its official map kept (fixed minimap). | Coach → Where you are shows the official map with your dot on the right spot within the first minute of walking. Insights → The map: Official view, "100% placed" (or a share with the reason). |
| 13.39 | Die in recognisable spots (a doorway, a window, a container). | Each death pin sits on that spot of the official map. Note the error in metres for each. |
| 13.40 | Check placement. | The stitched map's walls sit on the official walls everywhere you walked. If not: note where, nudge it, and confirm the pins move with it. |
| 13.41 | A symmetric map (Shipment, Library): spawn on one side, then the other. | No piece is drawn on the wrong side; a piece that saw only the shared middle stays unplaced until you reach a part only one side has. |
| 13.42 | 3D view on the official map. | Walls and buildings stand on the official drawing; out of bounds is lower and dimmed; pins and arcs on top; no errors. |
| 13.43 | FC: in the game set Radar 2D, User Radar Colour Blue, Opponent Radar Colour Red; pick the same on the Coach screen. Kick-Off vs CPU; Settings → Radar → Align on the screen. | The still shows the pitch outline drawn on the radar and a dot on each player ("Radar read: … 11 and 11 players"). If not, fit the box and note the position your screen needs. |
| 13.44 | Play a half. Coach → The radar. | Every player and the ball where the radar shows them, your team attacking right (after half-time too). Possession moves with the ball. |
| 13.45 | After the match: Insights → The pitch (Shape, Heat, Lost & won, Goals, 3D). | Shapes look like your formation and the opponent's (note the formation named). Lost balls where you lost them; every goal listed and its seconds played back; the stadium shows the shapes. Note what is wrong. |
| 13.46 | FC radar colours left at Default; then set to Black. | Default: a warning on the Coach screen and in Settings; teams told apart and yours worked out after the first goal. Black: the warning says Black cannot be read. |
| 13.47 | CS2: Settings → Game data → Listen; Save the cfg file (into …\game\csgo\cfg); restart CS2 (the console shows "Loading Game State Integration"). | The panel shows updates arriving. Nothing arrives with the listener off; a request without the token (e.g. curl to 127.0.0.1) is refused (403). |
| 13.48 | CS2 Practice with bots, capture on, Game data on. Get kills, die flashed once and once while reloading. | Coach → Rounds: each round with your buy, kills, death. Insights after the match: the round strip, the money chart, and deaths flashed and reloading counted under the factors. |
| 13.49 | CS2: Radar Is Rotating: No, Radar Centers The Player: Yes, Radar Map Zoom 0.5. Export the map's radar overview from the game files and import it in Settings → Official overhead maps. | The overview is kept; the preview shows the pack's callouts labelled where they are (on maps with callout positions). Play: the stitched radar is placed on it; deaths pinned on the overview. Note any wrong placement. |
| 13.50 | CS2 Premier or Competitive match with capture on. | No live tips, no live rounds strip during the match ("open after the match"); everything appears after it. |

## 14. CS2 grenades, layouts and guns

| # | Steps | Expected |
|---|---|---|
| 14.1 | CS2: Insights → Grenade lineups. Pick each map, then T, CT, and each grenade type; pick an execute. | Lineups drawn from where they are thrown to where they land (solid for Valve's, dashed for the rest); the execute's grenades numbered in order. With the map's overview imported, they sit on it. Note any that land in the wrong place. |
| 14.2 | In Practice, throw five Valve lineups (marked Valve) and five researched ones, following Stand, Aim and Throw. | Each lands where the coach says. Note the ones that do not (map, name, where it went). |
| 14.3 | Ask: "what smokes for an A execute on Mirage?", "where do I throw the Xbox smoke?", "how long does a smoke last?", "how many body shots does the M4A1-S need?" | Each answered from the pack: the execute in order; the lineup with stand, aim and throw; about 18 s of cover; 4 up close, 5 at 20 m. |
| 14.4 | CS2 Practice with Game data on: buy two flashes and a smoke, throw one flash, get flashed by a bot, stand in a molotov, die holding the rest. | Insights → Rounds: the round says 1 of 3 thrown, flashed once, caught fire once, 2 held at death; the grenade table matches. |
| 14.6 | CS2 with no overview imported: Insights → The map, each Active Duty map; From above, 3D, and on Nuke Upper and Lower level. | The real layout of each map (walls round the floor, darker low, paler high), callouts on the floor; 3D at real heights; Nuke's lower level shows B, Ramp's bottom, Secret and Decon with their callouts. Note any area missing or misplaced. |
| 14.7 | Play a CS2 Practice match with Radar Is Rotating: No and no overview imported, then import the overview and play again. | First match: the stitched radar on its own (no placement on the drawing); the areas list on the real map by callout. After importing: the minimap placed on the game's overview. |
| 14.5 | Insights → Arsenal → AK-47, then Compare guns. | The damage table (142 to the head at 5 m, 110 through a helmet, 4 body hits through kevlar) and the compare table sort by each column. |

## 15. AoE IV readings

| # | Steps | Expected |
|---|---|---|
| 15.1 | Play an AoE IV game against the AI with capture on. At 5, 10 and 15 minutes, note your real villager count (the HUD's villager total, or the post-game statistics). | Insights → Against the clock shows the same numbers, give or take one, or no point at all where the count was not clearly read. Note any point more than one off, with its time and what the HUD showed. |
| 15.2 | In the same game, get housed once, leave a villager idle, and bank 2,500 resources in Feudal. | Housed, idle villagers and floating (Feudal) each counted once. Floating is not flagged with 1,500 banked in Feudal, or 3,000 in Castle. |
| 15.3 | Ask: "how many villagers should I have at 10 minutes?" and "should I go 3 TC?" | 36 against one Town Center that never stops, and no advice to add Town Centers. |

## 16. Talking to the coach and live commentary

| # | Steps | Expected |
|---|---|---|
| 16.1 | Settings → Voice input on, Talk key. In a game, hold the talk key, ask "how many villagers should I have at ten minutes?", let go. | One rising tone when pressed, one falling tone when let go (no flicker of tones while held). The answer: "One Town Center that never stops has 36 villagers at 10:00…". |
| 16.2 | Tap the talk key, wait two seconds, ask, wait two seconds, tap it again. | The question is understood (the quiet before and after is trimmed off). |
| 16.3 | Settings → Always listening, "Only when I start with Coach" on. Say "Coach, what beats knights?", then talk to a friend without "Coach". | The first is asked and answered; the second shows as "(not for the coach)" in Settings and nothing else happens. Say just "Coach", then the question within a few seconds: asked. |
| 16.4 | Always listening, while the coach is talking. | It does not answer itself. The top-bar button pauses and resumes listening. |
| 16.5 | Always listening through speakers (no headset) with game sound. | Note how often game sound is taken for speech (Settings → Last heard). |
| 16.6 | Commentary on, AoE IV, mode Skirmish vs AI, start capture. | "Commentary on. I will call out what I see." Then lines as things happen, and when nothing has happened for about a minute, a status line ("8:09, population 76 of 84, Feudal Age, …"). Your age-up is said. |
| 16.7 | Commentary on, mode Ranked 1v1 (or mode not set), start capture. | It says why it stays quiet and where it can talk; the 🎙 button is amber ("after the match" or "set your mode"); nothing is said during play. |

## 17. Accessibility and layout

- Every control is reachable by keyboard, with a visible focus ring.
- Screen readers announce capture-state changes (the pill is
  `role="status"`), and captions use `aria-live`.
- No horizontal scrolling at window widths of 1024, 1280 and 1440 px.
- With reduced motion turned on in the OS, there is no pulsing or animation.

## 18. Ready check, checks against the real game, and HUD numbers

| # | Steps | Expected |
|---|---|---|
| 18.1 | Coach screen, before starting: go down the Ready check. Press "Test" for the microphone and the talk key (press your talk key when asked). | Each line is right for your setup. The microphone line shows a level when you speak; the talk key line says it works within a second of pressing. A line that is not ready has a button that fixes it or opens the right setting. |
| 18.2 | AoE IV: Coach screen → Ready check → "Link" (or History → "Is the coach reading your games right?") → find yourself on AoE4World by name. "Check each match automatically" is on. Play a Ranked or Quick Match game with capture on. | A few minutes after the match it shows "N of M right (AoE4World)". Open it: the coach's villagers at 5, 10 and 15 minutes beside AoE4World's, and your age-up times. Note every ✗ with the two numbers. |
| 18.3 | After a skirmish (not on AoE4World), "Enter my numbers" from the post-game statistics. | The same table, marked "your numbers". |
| 18.4 | Settings → Screen reading → "Read numbers on this PC": mark food, wood, gold, stone, population, villagers and the clock on a screenshot of your HUD. Play 10 minutes with cloud features on. | The table fills in: each number reaches "trusted" after a few dozen model readings, with its agreement at 95% or more. Note any number that stays untrusted and what the HUD looks like there (font, scale, colour). |
| 18.5 | With "Save cost once every marked number is read here" on, play on. | Usage & cost shows about half the looks per minute once every marked number is trusted; if one stops agreeing, the normal rate comes back. |
| 18.6 | Play the Order of the Dragon (or Golden Horde) against the AI. | The villager curve uses 23 s Gilded Villagers (19 at 5:00, 32 at 10:00). Golden Horde: the session says the villager count is not judged. |
| 18.7 | Commentary on, voice muted, a game against the AI. Open "Why didn't it say that?" on the Coach screen. | Lines appear in "Coach said" without repeating; the held-back list shows lines with a reason (pacing, muted, the rules for the mode). |
| 18.8 | Settings → Voice input: switch the speech model to "More accurate (Moonshine base)" and ask three questions with game sound on. | It downloads once (251 MB) and answers; game sound alone is not transcribed as a question. |

## 19. Progress, build orders, practice and the opponent card

| # | Steps | Expected |
|---|---|---|
| 19.1 | AoE IV with your AoE4World profile linked: open Progress. | "Reading your games list…", then summaries one every second or two (at most 30). Your week, trends and win rates appear. Check two of the numbers against AoE4World's own pages for those games (Feudal time, villagers). |
| 19.2 | Progress → Build orders → your civilisation → "Suggest one". | A build named after a high-rated player, with its steps (ages, first buildings, units, technologies, villagers). Note the player's rating and whether the steps look like a sensible opening. |
| 19.3 | "From one of my games": pick a win. Then play a skirmish against the AI with that civilisation. | During play, "Build: …" lines a few seconds before each step (spoken unless muted), none twice, and "End of the build" at the end. After the match, Progress shows each step on time, early, late or not made. |
| 19.4 | Paste an AoE4World game link and read it. | Both players listed; using one saves their build and sets it for that civilisation. |
| 19.5 | Ranked 1v1 with a build set. | No build calls during play ("Why didn't it say that?" lists them with the reason); the Training panel says so. |
| 19.6 | Progress → Practice plan → Start the plan; play 3 games. | The focus is said at the start of each game against the AI and shown on the Coach screen; after 3 games, before and after with "Target reached" or not, and the next focus starts. |
| 19.7 | Coach screen before a match: Opponent card → pick their civilisation. In a skirmish, start capture on the loading screen. | The card: their plans by age with timings and answers, strengths and weak windows, unique units with what beats them for your civilisation, and your plan. During the skirmish it opens by itself once the loading screen is read. |
| 19.8 | Settings → Coach screen civilisation: Order of the Dragon; play against the AI. | The villager curve is 2.6 a minute (32 at 10:00, not 36). Golden Horde: the session says the villager count is not judged. |

## 20. Demo review, opponent record and Discord

| # | Steps | Expected |
|---|---|---|
| 20.1 | CS2: download a match (Watch → Your Matches, or a FACEIT demo). Progress → Demo review → Open a demo; pick yourself. | Read in a few seconds. Check rounds won–lost and your kills–deaths against the in-game scoreboard; check two rounds' deaths (where, which weapon) against the demo itself. The SteamID is remembered for the next demo. |
| 20.2 | Same demo on Nuke: switch Upper / Lower level. | Kills and deaths land on walkable areas; B site and Secret marks on the lower level. |
| 20.3 | AoE IV, Coach screen before a match: type an opponent's name, Look up, pick them. | Their rating, civilisations with win rates, last results and up to three openings. Compare with their AoE4World page. Nothing is looked up after capture starts. |
| 20.4 | Settings → Discord: paste a webhook from your own server, Save, Send a test. Then finish a captured match. | The test message arrives on your phone; after the match, the summary with the result and points to work on. A non-Discord address is refused. |

## 21. Villagers on each resource and Town Center idle time

| # | Steps | Expected |
|---|---|---|
| 21.1 | AoE IV: turn on Options → UI → "Show Advanced Resource". Settings → Read numbers on this PC: mark the villager counter (top left) and the four numbers beside the resources; play a skirmish until each is trusted. | The four numbers and the villager total are read; note any field that never becomes trusted, and the HUD scale. |
| 21.2 | Against the AI, in Training mode: stop making villagers for about a minute at 5:00, then carry on. | About 35 s after the last villager: "No new villager for … seconds." once. Insights → Town Center: one stretch starting about 20 s after that villager, its length within 2–3 s of what you timed. |
| 21.3 | Get housed with a villager queued for 30 s, then build a house. Separately, get housed with nothing queued (army production) for 30 s. | "Housed with a villager waiting: about 30 s"; the second is listed under "Not counted", and neither adds to the idle time. |
| 21.4 | Reach 200 population and stay there a minute. Then lose 5 villagers to a raid while the Town Center keeps working. | Neither adds idle time; the raid stretch is listed under "Not counted" (villagers lost). |
| 21.5 | Progress → Build orders → the build in use → Villagers on each resource: add 4:00 with 8 food, 8 wood, 2 gold; save. Play it against the AI with 5 on wood at 4:00. | At 4:00: "Build wants 8 on wood by 4:00, you have 5." After the game the same line under "Your last game the coach watched". |
| 21.6 | Same build with Castle at 9:00. In Feudal keep only 1 on gold. | Once the gold rate is measured (about a minute in): "Gold for Castle: … with 1 on gold, there around …; the build ages up at 9:00. About N more on gold." At most twice. |

## 22. Smart reading, upgrade timings and key moments

| # | Steps | Expected |
|---|---|---|
| 22.1 | AoE IV with your AoE4World profile linked and a build in use: play a Ranked game where you research Wheelbarrow and a few Blacksmith upgrades. Progress → Build orders → Upgrade timings. | Each upgrade you got, at the time AoE4World shows for it, beside the build and their game. Note any Blacksmith upgrade missing from the table that you did research (its icon name was not matched). |
| 22.2 | Call of Duty against bots (or any match) with screen reading on: die a few times. After the match, Decisions. | Key moments: one per death, the killcam or death screen, with cover, movement and range where read. Left and right arrows move between them. Nothing about them in the app's data folder. |
| 22.3 | Play 10 minutes of AoE IV with screen reading on and Smart reading on. Settings → Screen reading. | "Smart reading: N of M looks also read by …" and how often the two agreed; the measured cost per hour. Compare with the same 10 minutes with Smart reading off. Note any reading that looked worse (numbers, fights, names). |

## 23. DayZ

| # | Steps | Expected |
|---|---|---|
| 23.1 | Pick DayZ and your map on the Coach screen. Ask: "where is Typobo?", "how do I get from Cherno to NWAF?", "nearest water to Turovo". | Turovo in the far north-east with grid 135 012; Vybor Air Base about 8.2 km north of Chernogorsk; a water pump about 100 m from Turovo. Compare one answer with an in-game map. |
| 23.2 | Offline (Community Offline Mode), screen reading and commentary on: walk past a town sign. | Within a few seconds: the town's name (and Cyrillic), the nearest town and water pump. "Where am I?" then names it. Note any sign read wrong. |
| 23.3 | Offline: get a bleeding wound; let water drop to red. | "You're bleeding. Bandage it now." while it bleeds; "Drink now. Thirst is critical." Note if an icon's colour is misread. |
| 23.4 | Official server: the same. | Nothing said during play; the review after death or Stop lists the bleeding and thirst. |
| 23.4b | Official server, capturing: ask "where is Typobo?", "Mosin range", "how do I treat cholera?", then "where am I?" after passing a sign and "what gun is this?" holding one. | The first three answered straight away (spoken unless muted or Silent); "where am I?" and "what gun is this?" marked Held until the life or session ends. Policy & privacy → DayZ shows "Look-ups during play" (places, guns, survival mechanics) with the reason. |
| 23.5 | Ask: "Mosin range", "where can I find an M4?", "what does the KA-M look like?", "mosin vs svd", "best sniper". Offline, zero a Mosin at 100 m and shoot a target at 300 m. | Hold about 59 cm high at 300 m (note how far off it lands); the M4-A1 in contaminated zones on Chernarus; the KA-M's AK shape; same round, the VSD fires faster, the Mosin far easier to find. |
| 23.6 | Offline, screen reading and commentary on: pick up a gun with the HUD showing. | Within a few seconds: its name, round, magazines and drop (e.g. "Mosin 91/30: 7.62x54mmR, holds 5; 59 cm high at 300 m."). Note a name read wrong. |
| 23.7 | DayZ picked: Map. Find "Typobo", then "Cherno to NWAF"; click a spot; set your spot to a town you are standing in and "Zoom to me". Switch to Livonia and Sakhal. | The map image matches the in-game map (compare a town and a coastline); Turovo in the far north-east; a dashed line Chernogorsk → Vybor Air Base; the clicked spot's grid matches the in-game map's grid. Note anything misplaced. |
| 23.8 | DayZ, cloud vision on, "Only when I ask" (default): capture 10 minutes without asking. Then say "Coach, where am I?" by a town sign. | Usage & cost shows no looks for the 10 minutes; one look after the question, then the answer names the town. |
| 23.9 | Settings → Read status icons on this PC: mark the water, energy, health, blood and temperature icons (and the bleeding badge's spot) on a still. Offline, cloud features off, screen reading on: let water drop to red; get cold; bleed. | Each box's colour shown when marking matches the icon; the table's "Reads now" follows the icon; "Drink now", "get warm" and "bandage" spoken with no cloud look. Note any colour misread (snow, sky or lights behind an icon). |
| 23.10 | Map: "Cherno to NWAF" on foot and by car; a loot run from Elektro; draw a route across a lake. | On foot crosses fields and uses roads; by car follows the main roads; neither crosses the sea; the drawn route goes round the lake. Note roads or bridges it missed. |
| 23.11 | Chernarus: say "Coach, I'm at" a town you are in; "Coach, what now?"; "Coach, take me to the nearest water"; "Coach, where do I find a canteen?"; "Coach, I found a knife"; open Map. | It repeats your spot and grid; the plan starts with the nearest water pump and goes through houses, medical, police, military; the water pump it names is where it says in game; the canteen answer names building types and a nearby town that has them; the kit shows the knife ticked; the plan's line follows roads and fields. Die: the kit clears. |
| 23.12 | Companion (Claude key set): talk openly, e.g. "I just spawned near Elektro, what should I do?", "is the KA-M better than the M4 for me?", "I'm thirsty and bleeding, help", "take me there", "show me Berezino". Also without a key. | Natural replies that quote the app's numbers; the screen shows the matching card or map each time (a plan, a comparison, advice, a route); "take me there" follows the last place; with no key, known questions still answered with cards and others get the help card. Usage & cost shows the chat under answers. |
| 23.13 | In game, time a jog between two towns the app gives a time for (e.g. "Coach, how long to get to Kozlovka?"), and a drive on the main road. | The real time is within about a quarter of what it said for jogging on open ground and roads; note the gap for forest, hills and driving. |
| 23.14 | Marks: say "Coach, I saw two players heading north near" a town you can see; "my base is 500 m north of" a town; "I buried a barrel here" (spot set); "I saw a fresh spawn" and click the map; "take me to my base"; restart the app; die once with your spot set. | Each mark lands where you said (check it on the map against the game); the click places the fresh spawn; the base route gives a time; marks are still there after a restart; sightings fade after 30 min; after the death "take me to my body" points at your last spot. Note phrases it did not understand. |
| 23.15 | Set your server's restart times in Coach settings (one a few minutes ahead to test). Keep the app open. | A warning 15, 5 and 1 minutes before (spoken unless muted), a countdown chip on the Companion; "when is the next restart" gives the right time. |
| 23.16 | Set your spot at one town, jog to the next (no stops) and set it again; repeat three times. | The Map shows "Your pace on foot … (3 trips)"; route times change to match; Reset puts them back. A drive or a long loot stop is not counted. |
| 23.17 | Ask "what do I need to build a fence / a watchtower", "how do I make a splint", "what does the Olga need"; build one part and repair one car in game. | Materials and tools match the in-game prompts (note any that differ, especially watchtower panels and roof); the car starts with the parts listed. |
| 23.18 | On Livonia say "I'm at" a town, then "what now?" and "where do I find a canteen"; on Sakhal ask for the nearest water. | Answers and the map use Livonia; Sakhal says there are no pumps and what to do instead. |
| 23.19 | Turn on beginner mode; ask "I'm new, where do I start?", "what does KOS mean", "where do I find a canteen". | The first-hour card; the glossary answer; jargon explained in brackets. |
| 23.20 | Paste two traders under Your marks; ask "take me to" one by name. | Both on the map; the way and time to the one named. |

## 24. HUNGER

| # | Step | Expected |
|---|---|---|
| 24.1 | Pick HUNGER. On the Companion ask "Brown Betty vs Jager", "how do I beat Pitchskin", "best loot on Sarlat Farm", "how do I extract", "who sells keys", "I'm new, how do I start?". | Each answer with its card (Pitchskin: the boss, not the lore note of that name; "how much is Pitchskin worth" is the note); note anything that differs from the game. |
| 24.2 | Tap Duo, then say "I'm solo"; ask "what should I bring to Sombre Forest". | The party buttons follow; the answer says solo and its advice. |
| 24.3 | Say "raid started" at the start of an expedition. | A countdown on the Companion and Map; warnings at 10, 5, 2 and 1 minutes (spoken unless muted); "how long left" answers. |
| 24.4 | Take a screenshot of the in-game map (F12 in Steam), import it on the Map tab and crop it; pin Gunline Fort from Named places; say "two players at Gunline Fort" and "chest in the barn". | The picture is kept after a restart; the sighting lands next to the fort; the chest asks for a click; pins line up with the game's map. |
| 24.5 | Capture an expedition and die or extract. | Nothing is said during the expedition; afterwards the review lists bleeds, poison, low health; the match records extracted or died. |
| 24.6 | On the Map tab: Set scale (two points you have paced, or the width), then Range finder: click yourself and a target 50 m away in game; say "I'm at" a pinned place and "how far is" another. | The distance is within about 10% of the game; the ring matches the weapon's damage drop-off you see; the spoken distance matches. |
| 24.7 | Map tab, Sombre Forest: press Get place positions; ask "where are the watchtowers". | One download, then the plain map; four towers highlighted with a short order; the places match the in-game map. |
| 24.8 | Import your screenshot of the in-game map; Setup → Line up: click two named places far apart on it. | The places, balloons and quest spots land on your picture within a few metres; the scale reads the map's width. |
| 24.9 | Say "I'm at" a place, then tap Safest way out and Fastest way out; say "the balloon near … is up" and ask again. | Routes drawn with arrows, metres and rough minutes; safest keeps away from reported players and bosses; the balloon you named is used. Time a run in game: rough minutes within about 30%. |
| 24.10 | Start the raid timer, ask "loot run for money", follow it saying "looted …" at each stop; ask "where next". | Numbered stops ending at a balloon, fitted to the time left; each "looted" names the next stop; the Raid tab ticks them. |
| 24.11 | Quests & stash: tick "I'm on it" for Along The Watchtowers, press Show on map; count items with + and −; say "I have 30 flour in my stash", then "do I need more flour". | Its spots on the map; counts kept after a restart; the answer says how many you have and what the quests need. |
| 24.12 | Coach settings: Live help during expeditions = Live (my decision). Capture an expedition: open the in-game map; pick up an item; accept a quest. | Your position from the map; "You have … Do you need more?" for the pick-up (at most every 20 s); the tracker's quest lights up on the map. |
| 24.13 | Same with live help off (the default). | Nothing is said or drawn during the expedition; answers and drawings arrive after it ends; what you said (stash, looted, balloons) is kept at once. |
| 24.14 | Ask "how much health does a Brute have", "how many shots to kill a Shambler with the Brown Betty", "Jager damage at 80 m"; turn on Damage rings with yourself placed. | Figures as the Companion shows them, marked as fan data; rings at the gun's ranges round you. |
| 24.15 | With a Claude API key: ask "what should I do with 20 minutes left and a bag of flour?" and "plan me a quiet run near the mill". | Claude answers briefly using the app's tools (named under the answer); drawings appear on the map; Usage shows a few cents or less per question. |
| 24.16 | Setup → Refresh (place positions), then Back to the built-in place positions; ask "where are the watchtowers". | The refresh says what it got; afterwards the fetched copy is gone and the built-in positions answer (Setup dates them when the app was built). |
| 24.17 | An app built without the maps (no `build-assets/hunger-maps`): Map tab, a map with only the plain map: press Get the map picture. Ask "loot run for money" and "safest way out"; place yourself. Restart the app. Then Setup → Remove picture. | The game's own map art in a few seconds, credited under it; stops, routes and You on the right buildings with no lining up; Setup says it lines up exactly and gives the width from the place positions; still there after the restart; removed, the plain map comes back with you still placed. |
| 24.18 | A fresh install (no data folder), with the network unplugged: open the Map tab; open Sarlat Farm → Undercroft II, Jacques Bridge → Jacques Folly IV, Sombre Forest → The Pit I and the first cave location; open The Pit from its dungeon panel ("The levels below"). Ask "safest way out". Compare each map with the in-game map. | Every map is there at once with nothing downloaded, credited "Built into the app"; each level fills the map box with no empty band; each surface map shows a scale bar; the answer is drawn; Setup says all 18 maps are built in. |
| 24.19 | On a surface map: hover; click a spot; press Take me there, then Safest way there; Pin here; Find a place: "Black Wood Mill"; press +, −, 0 and the arrows; double-click. Repeat Take me there while capturing an expedition with live help off. | The readout follows the pointer; What's here names the nearest place and the distance from you; each route ends at the spot; the pin is still there after a restart; Find jumps to the place; keys and double-click zoom and move the map; with live help off nothing is drawn and it says so. |
| 24.20 | In game, run between two named places with a known straight line (for example two watchtowers) and time it, or compare the in-game map's own scale if it has one, with Range to it on the Map tab. | The distances agree to within about a tenth; if not, note the map and both figures (the scale comes from the site's numbers, not from the game directly). |
| 24.21 | Setup → Update from hungermap.wiki on a surface map; restart the app; then Back to the built-in map. Do the same with a screenshot of your own (Replace with a screenshot, line it up, add a pin). | The site's picture replaces the built-in one and is still there after the restart; Back to the built-in map brings the built-in picture back, with your position and pins where they were. |
| 24.22 | With a map open, maximise the window, then restore it; zoom in and do it again. | The whole map stays whole and in the middle; a zoomed-in view keeps the same place in the middle. |
| 24.23 | Install this version over one where you had pressed Get every map (keep the data folder); open the Map tab and look through the maps. | Every map shows the built-in picture (the downloads from before were the same art and are removed); a screenshot of your own stays, with Back to the built-in map on Setup. |
| 24.24 | Pins tab → New marker type: a name, a symbol, a colour; place two on a map and one on a level; edit one (name, note), Move it, hide the type, change the type's symbol; Share with squad and paste the code on a second PC; restart. | The markers show the symbol in the colour; edits, the move and the type change show at once; hidden ones disappear and come back; the second PC gets the type and the markers; all still there after the restart. |
| 24.25 | On a surface map with a route drawn and a marker of your own, zoom in a little and press Save image; save it to the desktop; open it; then do it on a 150% Windows display. | A PNG of the map as it showed (route, markers, you, scale bar) with a strip under it: the map's name, the day and the map art credit; sharper at 150%; nothing from the game's screen in it. |
| 24.26 | With "Remember my games" on: start the raid timer, pick up a few items (say them), then say "I died at" and a place on the map; next raid, extract and press Got out on the Map tab, then Mark where it ended; open Progress; restart the app. | The first is logged as a death near that place with the haul lost and the timer stopped; the second as got out where you clicked; Progress shows 2 logged, 50% out, the haul, the minutes and the map row; the Layers tab draws a cross and an arrow there; both still there after the restart. |
| 24.27 | Turn "Remember my games" off, end a raid (Died), look at Progress, then close and reopen the app. Turn it on again and end another. | Progress says the log is not saved; the raid logged with it off is gone after reopening; with it on again the next one is kept. Settings → Forget removes the log. |
| 24.29 | Map → Plan on each of the three maps: tick two or three quests, plan a 30-minute raid from the best spawn, then from a spawn of your choice, then an 8-minute raid; compare the route with the in-game map; say "plan my raid". | Numbered stops through every objective, from the spawn to a balloon, with legs, minutes and locked doors; the time fits with two minutes spare; the short raid names what was left out; the packing list names the keys and quest items with what your stash holds; the route makes sense on the ground (paths, cliffs and walls are not known to the app). |
| 24.30 | Open a level (The Pit II), Pins → Level marks: place a way down and a key room; restyle Way down; ask "where is the way down" and "where is the boss"; mark a way up on a cave; Share every level's marks; paste the code on a second PC (or after removing the marks). | Each mark lands where clicked and joins Your marker types; the level button counts them; the answers name your marks or say none is marked; the restyle shows on the marks; the code carries every level under the map and each mark lands on its own level. |
| 24.31 | Map → Setup → Check for map updates, twice; then after a game patch (or with one map's picture fetched again from an older copy). | The first press says every map is the same as on hungermap.wiki (or fetches once the maps it has no record of); the second is quick and says all the same; after a change only that map is fetched again, named in the answer; your own screenshot is kept. |
| 24.32 | Map → Setup → Show the map on a phone or tablet; on a phone on the same Wi-Fi open the address and type a wrong code, then the right one; open a level and draw a route on the PC; Stop sharing. Also from a device on another network (mobile data), and with the PC's firewall prompt. | The phone shows the same map, pins, you and the route within a second or two, and the raid timer; a wrong code is refused and five change the code; the app counts the device and shows a new code; another network cannot open it; after Stop sharing the phone asks to pair again. |
| 24.28 | Map → Quiz on each of the three maps: a round of Find it (click some places right, some wrong), then a round of Name it; Again with the ones missed; restart the app. | During a round no names, layers or pins show and hovering says nothing; a click on the place says spot on with the metres, a wrong one shows the place, a line and which way; Name it marks one spot with four names; the score and the misses at the end; "You know N of M" is the same after the restart; the ones missed come up more in the next rounds. |
| 24.33 | With HUNGER chosen, close and reopen the app; then pick another game on Coach and back again. Look at the Main screen at full screen, then with the window half the screen wide and narrower. | It opens on the Main screen: the map, the Companion and your quests together, the raid timer, Got out, Died and the party size along the top (still there when you scroll). Picking HUNGER again does not move you off Coach. Wide: quests, map, Companion side by side; half-width: the map beside the rest; narrow: one column. |
| 24.34 | Main screen: say "I'm on" two quests with places on the map you are on; press Plot on map; press Show on one, then Plot on map again; tick one Done; say "I'm on" a third; end the raid (Got out) and press Plot on map. Do the same with Show my quests on the map on the Quests tab, and by saying "show my quests on the map". | Plot on map draws every quest you are on and stays pressed; Show draws just that one. The quest ticked Done is off the list and off the map at once (the map does not jump); the one you start goes on. A done quest is not drawn again. The end of the raid clears the drawing. |
| 24.35 | Main screen, Next up: with two quests on Sombre Forest (one of them Bait the Bloat) and Sarlat Farm picked, press Sombre Forest in Next up; press +1 by Grey Ham; press Done on Bait the Bloat, then Undo; take your quests off the map and press Start raid; press +1 by an item under Look out for, then − under Carrying, then +1 again; let the timer run under 10 and under 5 minutes (or say "8 minutes left", then "4 minutes left"); Stop, then Got out. Again with Died. | Before: it names the map with your quests and the Map tab moves there too; Take in lists Grey Ham as have/need with a warning when short; +1 adds to the stash and says what is still needed. Done says the Grey Ham came out of the stash; Undo puts it and the quest back (on the map too). Start raid draws your quests by itself. In the raid the time line says start heading out, then go now, with Safest way out; +1 and − count in this raid's haul with about what it is worth. After: what you got out with (or lost) and about what it was worth, a quest that now has what it needs, the next map; the note along the top gives the worth too. |
| 24.36 | The quick questions under the question box on the Main screen: before a raid, and with the raid timer running; press each. Then with 10 Flour in the stash and Making Dough picked: say "what do my quests need", "finished making dough", "not done making dough"; press Done on it on the Quests tab and untick it there. | Between raids: What do my quests need?, Plan my raid, What should I take?, What can I sell?, How am I doing?; in a raid: How long left?, Where next?, Where are the balloons?, Safest way out, What do my quests need?; each answered on this computer. "What do my quests need" lists your quests' items first, then the next ones', with no repeats. "Finished making dough" takes the 10 Flour (said); "not done" puts it back and you are on the quest again; the Quests tab does the same. After a restart, unticking puts nothing back (the app does not know what was handed in). |
| 24.37 | With the screen shared and HUNGER picked, between raids: open your stash in the Chateau and scroll it; open the Main screen's Your stash. Then start a raid, pick up an item (the game's "added to inventory" notice), and end the raid with Got out. Repeat once with Live (my decision). | The stash counts match what was on screen (items not shown are left as they were; names it cannot match are listed as not recognised). Your stash sorts every item into Need next, Save and You don't need, the last with about what it sells for; one spoken summary at most a minute. In the raid with the default setting nothing is said or shown about the item until the raid ends, then it is in the haul; with Live it shows at once. The game keeps running smoothly; the app never writes a picture to disk. |
| 24.38 | Run Ollama (or LM Studio) with a vision model and a chat model. Settings → AI vision & answers → My own AI: try `https://api.example.com/v1`, then `http://127.0.0.1:11434/v1`, Save & test; pick the models, Enable. Ask the Companion an open question; share the screen and open your stash in HUNGER. Then switch back to Claude. | The internet address is refused with a message; the home one lists the server's models. The badge reads On · your own AI. Answers say "Answered by your own AI (model)"; the screen reading works from the vision model (slower than Claude on most PCs). Build game knowledge says it needs Claude. Nothing is charged on Usage & cost. Back on Claude, everything works with the key as before. |
| 24.39 | Map tab and Main screen: move the mouse over the map and turn the wheel both ways; then over the side panel. | Over the map the wheel zooms in and out round the pointer and the page does not move; elsewhere the page scrolls as usual. |
| 24.40 | Quests & stash → Download item pictures; then Delete and Download again. Open Main screen, Quests and the Companion card for an item. | "N item pictures on this PC" (about 460); pictures beside items in lists, counts on them; Delete removes them all; nothing is downloaded without the click. |
| 24.41 | Between raids, open your stash in the Chateau, share the screen, press Scan my stash; drag the box over the grid, set columns and rows, Read the slots; pick from the unsure ones; Save to my stash. Repeat on a screenshot. | Most full slots are found with a green outline; empty ones are left; unsure ones offer three pictures; counts editable; "Saved N items to your stash." The game keeps running smoothly; no picture is written to disk. |
| 24.42 | Set map area, then Setup → Teach my marker with the in-game map open: click your marker. Turn round in game, open the map again while capturing; then try Raid → From a screenshot. Repeat with Live (my decision). | "Learnt your marker"; a green ring on it. With the map open you are placed within a few seconds, wherever you are and whichever way you face; nothing spoken or shown until the expedition ends unless live is your choice. Plain map clicked says nothing stands out. CPU use stays low (one look every 3 s). |
| 24.43 | Look round every tab in HUNGER and in another game. | The new look: warm colours in HUNGER, icons in the side bar, smooth page changes, readable text everywhere; nothing cut off or overlapping. |
| 24.44 | Settings → AI vision & answers: Reads the screen → Your own AI, Answers → ChatGPT. Paste a Claude key into the OpenAI box, then a real OpenAI key; Test; pick a model. Start capture in HUNGER, ask the Companion something. Then Answers → Claude, Reads → ChatGPT; then all three Your own AI. | The Claude key is refused for ChatGPT. Test lists your chat models only. The badge reads "On · reads: Your own AI · answers: ChatGPT"; screen reading goes to your own AI and answers say "Answered by ChatGPT (model)". Each mix works; a green dot marks each AI that is set up. Web research still uses Claude. Removing the OpenAI key stops ChatGPT calls at once. |
| 24.45 | HUNGER Map → Setup → Check my map reading: pick a screenshot of the open in-game map (first time: set the map area), then one of the stash or a plain picture. | "Reads well" with a green ring on your marker; a picture without it says "Not found" and what to check; clicking your marker teaches it again and re-checks. Nothing saved as a picture. |
| 24.46 | Main screen → Start here: press each button in turn; Hide; Show Start here. | Each step ticks off when done (map pictures, item pictures, map check, stash, records, guns, watching); "All set" when every one is; hidden until shown again. |
| 24.47 | Pick a gun under Start here, start a raid, press Died. In the recap tap the map where you died and tap Players; press Keep my raid records. Restart the app. | The recap shows Died, the gun, the haul and its worth, a red dot where you tapped, Players pressed; a tip after a few raids. After a restart Progress → Expeditions shows the gun under Your guns and Players under What kills you. |
| 24.48 | Progress → Expeditions → Fill in your deaths: pick one, place it, pick a cause. Then Save as a spreadsheet; open the file in Excel. | The death leaves the list once both are set. The CSV opens with one row per raid; a note starting with = shows as text, not a formula. |
| 24.49 | Quests & stash with a counted stash: Craft & trade. Ask the Companion "what can I craft?". | Make now (quest needs marked), One item short with where to get it and what to sell, Spare to sell with a rough total; the Companion says the same in a few lines. |
| 24.50 | Pick Duo, start a raid, press Died or Got out. In the recap type a squadmate's name, press + for your kills and theirs. Say "Jon got 3 kills". Ask "how many kills has Jon got?". | Quick questions count up as you answer; the name is offered again next raid; the said kills replace the count; Progress → Player kills shows each of you with kills, raids, per raid and best raid; the CSV has a kills column. |
| 24.51 | Start a raid, then press Died (or say "I died"). | The quick questions pop up at once: "Quick questions · 1 of n", one question at a time (your kills, each squadmate's, what killed you, where, guns taken in), each with Skip; the last one closes it; "Don't ask after raids" stops them. |
| 24.52 | In a raid say "got a kill", then "Jon got a kill", and press +1 under Kills in Next up. | "Kill noted (1 this raid)."; Next up shows You and Jon with their counts; the pop-up after the raid has them already. "got 2 flour" is a pickup, not a kill. |
| 24.53 | Between raids on Sombre Forest, read Next up's Briefing; ask "brief me". | Pitchskin with how to beat it, where you die and get out most (after a few raids there). |
| 24.54 | With quests on two maps, press Plan my quests over raids. | Raid 1 on the map with most of them, the rest in later raids, each with Pick this map. |
| 24.55 | Die three times near one place on a map, then ask "where do I keep dying?". | "3 of your last n deaths on … were within 100 m of …, all to players"; Show a way round draws the deaths, the bunch and a path round it to your usual balloon (between raids only, unless live help is your choice). |
| 24.56 | After a few raids, open Progress. | Your week (this week against the week before) and Money (brought out, lost, per hour, best map and way out, stash worth chart with each point's value on hover). |
| 24.57 | In Next up press Challenge mode, pick Hard, Roll, Re-roll; say "roll me a fun challenge"; Take it on; start a raid; get out. | Off by default. Kits come only from what you own (or every weapon, said so, when you own none); a re-roll gives a different one; Tour guide and Long way home draw on the map; the rules show during the raid; the pop-up asks "Did you beat the challenge?" and Next up shows Beaten n of m. Turn off hides it again. |
| 24.58 | Challenge mode → Game modes → Shot chaser → Take it on; Start raid; say "chased", press +1 twice; press Died. Also say "play Bloat bowling". | Next up shows "Shots chased: 3 of 3."; the pop-up says "Shot chaser: beaten, by your count (3). Right?"; Beaten n of m goes up; the record keeps the score. Squad modes show only with a duo or trio; Quest sprint only with two quests on. "got a kill" stays a kill, not a tally. |
| 24.59 | Challenge mode → Game modes → Speedrun: note the code under the card. Pick another mode, type the code (lower case) under Use code. Type HG-AAAA-AAAA-AAAA-A. Press This week. Say "use code <the code>". | A code like HG-XXXX-XXXX-XXXX-X with Copy code. Typed back it says "Code read: Speedrun." and shows the same code; a wrong one says it is not a challenge code. This week rolls the week's mode and map, tagged "This week", the same all week. |
| 24.60 | Take a coded challenge on, play a raid, end it. Open "Compare with your squad", set your name, copy your result; paste two result lines (one for another code). | Your line reads "<code> · <name>: <title>, beaten/not beaten/not scored, …". The table ranks the lines for this code (beaten, score, got out, kills); the other code's line is counted as left out. The raid keeps the code. |
| 24.61 | After a raid or two, Progress → Share card (also in Next up after a raid, and say "share card"). Copy picture, Save as PNG, Copy as text. | A 1200×675 picture: headline, a block per raid (green out, red died), raids, got out, player kills, brought out, kills by who, challenges, maps. Pastes into Discord; the PNG saves where the dialog says. Nothing is sent. |
| 24.62 | Train it → Places. Check both switches. Use a screenshot…, pick a game screenshot, press Teach: I am here, click the map; teach the same one again; teach another elsewhere; pick the first again and press Where is this?; pick a black picture; Forget near a click. | Learning is off by default. "Learnt this view here.", then "It already knows this view from here." Views and coverage count up, a dot per view. Where is this? rings the taught spot with a likeness; one view alone is "Not sure… one more from here". A black picture is refused. Forget removes views within 60 m. The saved file holds numbers only, no picture. |
| 24.63 | With capture on, your marker taught and "Learn places while I play" on: open the in-game map, close it, run 100 m, open it again. Later, come back to the spot without the map. | "Learnt n views of where you are." after each reading; green dots at the readings, grey between. Back at the spot, after two or three looks: "Recognised where you are from the view (within about n m)." (after the expedition, unless live is your choice). In plain forest it stays quiet. NOT YET TRIED ON THE REAL GAME. |
| 24.64 | Train it → Map notes: Trap, type a few words, click the map twice on one spot; Good loot elsewhere; Show on the Map tab; Copy squad code; paste a code; say "brief me" and "mark a trap here". | "Noted." then "Noted again: 2 times there now."; the list shows Trap ×2; the briefing adds "From your squad's notes. …"; the notes draw on the Map tab; a pasted code adds or counts up; rubbish is refused. |
| 24.65 | Train it → Sound (Windows): switch Game sound on, Listen; fire a shot, press My gun; let a far shot play, press Was far; play music, press Not a shot; play the last-balloon call, press the 🎈 button; play it again in a raid; Save the last 4 s twice with different labels, Quiz me. | Off by default; Listen is disabled until the switch is on. Shots and explosions list with near/mid/far and no direction; "Your shot" is not counted as others'. The taught call puts the raid clock to ten minutes. In an expedition with live help off, the list is hidden and counts show at the end ("Heard: n shots…" on the recap). Clips play and delete; the quiz marks right and wrong. Off Windows: "Game sound works on Windows only for now." NOT YET TRIED ON THE REAL GAME. |
| 24.66 | Challenge mode → Gun only → Roll, a few times; then with only blades in your stash. Say "gun only challenge". | One gun, Pistols only, Long guns only or Budget gun: one gun each from what you own, a "no melee weapon" rule, no blades or grenades in the kit. With no gun owned it rolls from every gun in the game and says so. A code made for one of them reads back as the same challenge; codes made before this version still read as they did. |
| 24.67 | Say "zombie challenge", take it on, start a raid; say "zombie", "three zombies", "how many zombies are here?"; press +1; end the raid. Then say "kill every zombie in sight". | Exterminator: the tally goes up by 1 and by 3, the question is answered and not counted; at the target the end-of-raid question is ticked as beaten, got out or not. Every zombie in sight (hard): twelve and out. |
| 24.68 | Train it → Sound (Windows), listening: have a squadmate fire at about 50 m, 150 m and 400 m; type each distance beside its shot ("It was this far"), or say "that shot was 150 metres" within half a minute. Then let other shots play. Remove one reference. Save two clips with a distance; Distance quiz. | Each is listed under Reference shots (metres, dB). Later shots read near under 100 m, mid, far over 300 m by those references: still one of the three words, no metres and no direction, on screen or spoken. A distance under 5 or over 3000 is refused. The distance quiz plays a clip and marks the band; it is disabled with fewer than two clips that have a distance. NOT YET TRIED ON THE REAL GAME. |
| 24.69 | Gun only: press Pistols only, then Budget gun; say "pistol only challenge". In an Exterminator raid press +5. Give two reference shots that cannot both be right (the quieter one nearer). After a session with no haul counted, open the Share card. | The named challenge is the one rolled (with no pistol owned, another gun-only one). +5 adds five (shown for tallies of ten or more). The references card says two disagree and marks the odd one. The share card's fourth tile shows quests, challenges or time in raids, not an empty tile; "Got out" shows the longest run in a row when it is two or more. |
| 24.70 | Side menu: Challenges. Press Play the next one, Take it on, start a raid, end it and answer Yes, beat it. Back on Challenges press Copy my progress; say "challenge board". Click a square on another map. Reset board (two clicks). | 24 squares, 8 a map, hard ones marked. The square loads into the card below and the map changes to the square's map (said). After the raid the square is ticked, a toast says "Board: … beaten. 1 of 24", the rank reads Recruit and the bar moves. The copied line names each map's count and the rank. A square cannot be loaded while a challenge is taken on (it says so). Reset empties the board. |
| 24.71 | Main screen: Start raid. Under Next up pick a spawn ("Where did you spawn?"); then press Change and pick another; say "I spawned near" and a place. Ask "do players spawn near the mill?". Train it → Sound → Measure it on the map: click twice, Use N m for the latest shot. | You are put on the map at that spawn and the line reads "Started …"; a question does not move it. The measure shows the metres between your two clicks; with no shot heard in five minutes it says so; with one, the distance becomes a reference shot. Nothing is drawn for any other player and the app still says only near, mid or far. |
| 24.72 | Side menu with HUNGER, then with another game. Fold and open More; restart the app. Top bar: click the "Help after the raid" button. Settings: use Jump to. Main screen: tick everything under Start here. | HUNGER: Main screen, Map, Quests & stash, Challenges, Companion, Train it, Progress; More holds Insights, Decisions, Ask the coach, History, Session timeline, Usage & cost; Coach settings (the game, map, party and capture), Settings, Policy & privacy at the foot. More stays as you left it and opens itself when you are on one of its screens. The top-bar button opens Policy & privacy. Jump to scrolls to the section. Start here folds itself once every step is ticked. |
| 24.73 | With Ollama or LM Studio running (LM Studio: Developer → start the server) open Settings → AI vision & answers → Find AIs on this PC. Press Use this AI. Close the AI app and press Look again. With no NVIDIA card, pick your card's memory from the list. Press a Copy "ollama pull …" link. | The running app is listed with its address, how many models it has and which were picked for answers and for the screen (none for the screen when no model takes pictures, and it says so). Use this AI fills the address and model boxes under Your own AI, switches AI on, and the badge reads "On · your own AI". Closed, it shows as installed but not answering, with how to start it. What fits this PC names the memory and card; models too big are greyed. The command is copied; the app downloads nothing. |
| 24.74 | Your own AI connected (a tool-calling model and a vision model), context length 8,000 or more. Ask the Companion "where are the watchtowers", "safest way out", "I found 3 flour"; capture a menu and a raid for a minute; ask "how am I doing". Repeat the Companion questions with a small model without tool calling. Turn on Send the full game reference with a 32,000 context. | The Companion calls the app's tools (the map draws, the haul changes) and answers in a few sentences with the tool's numbers. Screen readings name the screen and only the values on it; nothing reads `<the value as shown on screen>`. Without tool calling it says it cannot look that up with this model, and invents no place. With the full reference on, answers draw on the whole reference. |
| 24.75 | Main screen, a map with place positions, live help as your choice (or the game not captured). Before a raid look at Next up. Start raid, pick your spawn, then say "I'm at" a place by a dungeon (Sarlat Farm: The Undercroft). Tick a key spawn; say "checked the key spot"; Ask "what should I check here", "what is worth looting at" a place, "where do keys spawn", "where can I find a gold key", "where can I find the bloodbox key" on Sarlat Farm. Walk (or place yourself) within 120 m of an unticked key spawn. End the raid and start another. Map tab: tick the Key spawns layer. Coach settings: turn "Say when a key spawn is near" off. Repeat in a raid with live help off while capturing. | Before the raid: "Key spawns on" the map, by place, with what they can hold. In the raid: "Check near you" with the key spawns first, marked Must check, each with metres, direction, "below ground" and the keys with their shares; then doors (with whether you hold the key), quest containers, the best containers. Ticks move to the end and the count rises; a new raid starts at 0. The map numbers the key spawns and draws them as gold keys. A key from another map says which map it spawns on. Near an unticked key spawn the coach says "Key spawn close…" once (not with the setting off). With live help off the panel says the list waits for the end of the expedition. Nothing says a key is there now or where a player is. |
| 24.76 | In a raid with your spot known (as 24.75). In Check near you: click each kind's toggle off and on; Keys only; Everything; Wider; Whole map; tick On the map; tick a key spawn; Hide ticked. Say "only show keys", "hide loot", "show doors too", "show everything to check", "check the whole map", "near me only", "take the checks off the map". Open the Map tab, Layers. Close the app and open it again. Before a raid (no spot), tick On the map. | Each toggle shows how many lines of its kind are in reach and hides or shows them in the list. Keys only leaves the key spawns; the line under the list says how many lines are switched off. Wider and Whole map list more, with no cap. On the map draws what is switched on: key spawns as numbered gold keys, small-chance keys hollow, vaults purple, doors by their metal, loot as boxes (each kind named once); the map flies to them once, then they follow you as you move; a ticked one is dimmed with a tick, or gone with Hide ticked. The spoken changes do the same and the toggles follow. The Map tab's Layers shows the same toggles ("What to check"). The choice is still there after a restart. With no spot the reach is the whole map and distances are left out. With live help off during an expedition nothing is listed or drawn. |
| 24.77 | Start a raid on a map with key spawns and pick your spawn (with a quest you are on that has a spot on the map). Press Show on map, then Close. Say where you are, then on a key spawn line press Found a key and pick the key; press Undo; say "found a gold key"; say "my key log". Open "Your key log". End the raid, start another. Press Clear my key log. Repeat with Remember my games off and restart the app. | A "From your spawn" card lists up to three key spawns, nearest first, with metres and direction, and a line per quest with a key spawn on the way and the metres it adds; one spoken line says the nearest (not with key callouts off). Show on map draws them numbered; Close removes the card; it goes by itself after five minutes. Found a key ticks the spot, shows "Found this raid: <key>" and "Yours: 1 key in 1 check"; Undo takes the find back and leaves the tick. The spoken find is logged against the nearest key spot that can hold that key and the key joins the haul. "My key log" gives checks, finds, the best spot (from three checks) and the keys found. In the next raid nothing is ticked and each spot still shows your rate. Clear empties it. With Remember my games off the log is gone after a restart; with it on it is still there. With live help off during an expedition there is no opener. |
