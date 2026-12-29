# Sightline Coach

**An AI coach that watches your game with you.**
- It reads whatever is on your screen: menus, HUD, scoreboards, the action.
- It remembers your matches.
- It talks to you in a natural voice, and you talk back with a key on your
  keyboard.
- It tells you where things go wrong: where you die or concede, when you're
  housed or idle, which habits cost you.
- It reads how you lose fights (in the open, sprinting, out-ranged, alone,
  from below) and turns each finding into a fix from a playbook researched
  from pro players, coaches, official guides and forums.
- You can mark a moment mid-game and ask about that decision after the match.

It works by looking at the screen, never by touching the game:
- no memory reading, injection, overlays or input;
- it stays within what each game allows: live tips in campaigns and against
  AI or bots, post-match coaching in online and ranked play;
- it fails closed.

> **Status:** v14, Windows-first.
>
> **Game packs:**
> - Call of Duty: Modern Warfare 4;
> - Counter-Strike 2;
> - Age of Empires IV;
> - EA SPORTS FC (FC 27);
> - Age of Empires II: DE;
> - a generic pack where Claude works out any other game;
> - a synthetic demo.
>
> **Not verified yet:**
> - real Anthropic API calls (there was no key in the build environment);
> - recognition accuracy on real game screens;
> - Windows hardware with each game's anti-cheat active.
>
> See [TODO.md](TODO.md) and [docs/QA.md](docs/QA.md).

## Get it

**Windows installer.** Each push builds `Sightline-Coach-Setup-<version>.exe`
on GitHub Actions:
1. Open the **Sightline coach Windows installer** workflow.
2. Open the latest run, then download the **Sightline-Coach-Windows**
   artifact.

Pushing a tag such as `coach-v0.2.0` attaches the installer to a GitHub
release.

The installer is not code-signed yet, so Windows SmartScreen will say
"unknown publisher": click *More info → Run anyway*. A signing certificate
removes the warning (see [docs/ANTI_CHEAT.md](docs/ANTI_CHEAT.md)).

**If it does not open:** run the installer, or the app from a folder you extracted, never a file
inside a zip (right-click the zip → *Extract All* first). Only one copy runs at a time: close any open
Sightline Coach (or restart the PC) before opening a new version. If start-up fails, a message says
why; the details are in `%APPDATA%\Sightline Coach\logs\main.log`.

**From source:**

```bash
cd coach
npm install
npm start              # build + run the desktop app
npm run dist:win       # build the Windows installer (on Windows)
npm test               # 112 tests (2 more run with the model archives present)
npm run dev            # browser preview (no cloud, voice or global keys)
```

## First run

A short setup walks you through four things:
1. **Connect Claude.** Paste your Anthropic API key (console.anthropic.com →
   API keys). A free test call confirms it works.
   - The key is stored encrypted on your PC and sent only to Anthropic.
   - **Pick an AI for each job** (Settings → AI vision & answers): one
     reads the screen, one answers questions and talks in the Companion.
     Each can be your own AI, Claude or **ChatGPT** (your OpenAI API key
     from platform.openai.com, kept encrypted and sent only to
     api.openai.com; **Test** lists your chat models; calls are billed to
     your OpenAI account, so the app counts them but does not price them).
     For example: your own AI reads the screen for free while Claude or
     ChatGPT answers. A green dot shows which are set up.
   - **Your own AI** (Settings → AI vision & answers → Your own AI):
     any AI you run with an OpenAI-style address ending in /v1, on this PC
     or another one at home. That covers Ollama
     (`http://127.0.0.1:11434/v1`), LM Studio (`http://127.0.0.1:1234/v1`),
     llama.cpp, vLLM and Jan. **Save & test** lists its models. Name one
     for answers and the Companion, and a vision model (Qwen2.5-VL,
     Gemma 3, LLaVA…) to read the screen. Nothing is paid per call, and
     pictures stay on your own network: only addresses on this PC or a
     private network are accepted. Building game knowledge searches the
     web, so it still needs Claude. Small local models read busy screens
     less well than Claude, and a slow PC may need longer between looks
     (Screen reading).
   - **Find AIs on this PC** (same panel, "Local AIs on this PC"). One
     button looks for the local AIs you already have: Ollama, LM Studio,
     Jan, GPT4All, KoboldCpp, Text Generation WebUI, llama.cpp or
     LocalAI, and vLLM, each at its usual address on this computer.
     Every one that answers is listed with its models, and **Use this
     AI** connects it in one click: it becomes the AI for answers and
     the Companion, a model that takes pictures (picked by its name)
     reads the screen, and AI is switched on. An app that is installed
     but not answering is named, with how to start its server. **What
     fits this PC** reads the PC's memory and graphics card and lists
     models that would run on it, with the Ollama command to copy; if
     the card's memory cannot be read you pick it from a list. The app
     downloads no model itself. Sizes are rough, and the picks are made
     from model names, so change them under Your own AI if they are not
     the ones you want.
   - **What every AI is told.** Each job has a plain brief: its role,
     the task as numbered steps, the rules, and the fields to fill.
     Screen reading: the screen first, then each state key (left out
     when it cannot be read, never guessed), then events only with a
     visible cue. Answers: find it in the session data, answer in the
     first sentence, give the count it rests on, end with one thing to
     do. The Companion: a "which tool for what the player says" guide
     with example arguments for every tool. Your own AI and ChatGPT
     also get how a JSON reply must be written, a well-formed example
     for that game, and a reminder beside the question; a reply in the
     wrong shape is sent back once, saying what was wrong (without the
     picture). A tool call a model writes into its answer (`<tool_call>`,
     `[TOOL_CALLS]`, a fenced block) is read as a call; a model that
     cannot call tools is told so and answers from the reference only.
     Your own AI gets a short reference so the brief fits a small
     context; **Send the full game reference** turns that off. Load
     local models with a context length of 8,000 tokens or more.
2. **Pick your game and mode.** For example, MW4 Campaign or AoE IV Ranked
   1v1.
3. **Voice.**
   - Download the natural voice *Jenny* (67 MB, runs on your PC).
   - Turn on talking to the coach (a 108 MB local speech model).
   - Choose your keys. Defaults:
     - **F8** to talk (press, speak, press again);
     - **F9** to mark a moment;
     - **Ctrl+Shift+F12** to stop.
4. **Build game knowledge** (optional, on the Ask screen). Claude researches
   the game for a few minutes, typically $1–4 once.

Then press **Choose the game window**, play, and listen.

## What it does

- **Watches live.**
  - Every few seconds one downscaled frame (or only the pack's HUD crops)
    goes to Claude with your key.
  - Claude reports what it sees into the pack's fixed schema: scores, timers,
    resources, kills and deaths, and what screen this is.
  - Every answer is validated, and treated as an observation with a
    confidence, never as a fact.
- **Understands new screens and remembers them.**
  - The first time it meets a menu, loading screen or scoreboard, Claude
    names it and says what it is for.
  - Sightline stores a 64-bit fingerprint of it, about 200 bytes and no
    image.
  - Next time it recognises that screen on your PC, for free.
- **Knows the game before it starts.**
  - Each pack ships a curated, dated reference: modes, maps, screens, HUD,
    roster, mechanics.
    - MW4 (launch, Oct 2026): all 33 launch weapons with class, fire rate,
      magazine, best range, community time-to-kill where published,
      strengths, weaknesses, how to beat each and its meta build; 11
      lethals, 9 tacticals, 18 perks, 12 field upgrades and 18 killstreaks
      with how each works and how to counter it; all 23 maps in the game on 28 Oct 2026 (12 core and Shipment, Kill Block, 4 Gunfight, 3 Ground War, Hajin for DMZ and Zodiac for Warzone) with 253 named
      areas (callouts), links, power positions, sightlines and Hardpoint
      rotations; movement, mechanics and every mode's rules.
    - AoE IV covers all 25 civilisations, landmarks and economy numbers.
    - Counter-Strike 2 (game files of 22 Oct 2026, Premier Season Five):
      - **Guns:** all 34, with the numbers worked out from the game's own
        weapon file: damage at 5–50 m to the head (with and without a
        helmet), body (with and without kevlar), stomach and legs, hits and
        time to kill, how far one headshot kills through a helmet, how far
        the first shot stays on a head standing and crouched (scoped for
        sniper rifles), how far it misses while running, armour
        penetration, speed and reload. The AK-47's 4 body hits through
        kevlar (0.30 s) and helmet one-tap to about 69 m, the M4A4's 5 and
        no helmet one-tap, the M4A1-S's 4 up close and 5 at 20 m match the
        well-known figures. A sortable table puts every gun side by side.
      - **Grenades:** smoke, flash, HE, molotov, incendiary and decoy,
        each with how it works (fuses, fire spread and duration, how
        smoke puts out fire, flash strength, HE damage through armour),
        how to use it and the usual mistakes, throwing (jump-throws, the
        three throw strengths, the line-up reticle), team utility and the
        utility patches since 2023. Details that rest only on CS:GO's
        code or a single guide (50 of 236, spray patterns included) are
        marked unverified, with the reason.
      - **Maps:** the seven Active Duty maps (Ancient, Anubis, Cache,
        Dust II, Inferno, Mirage, Nuke), each with its **real layout**
        built from the game's own nav mesh (the walkable floor the game
        uses for bots: 1,969–3,040 floor areas a map, with heights; Nuke's
        upper and lower levels apart). The coach draws it from above in its
        own style and in 3D at the real heights, so every map view works
        without importing anything, and no game art is shipped. Every
        callout spot and every one of Valve's grenade spots stands on that
        floor (checked in the tests). 186 callouts, links, power positions,
        sightlines, bomb sites and the radar coordinates; and **227 grenade
        lineups**: 44
        from Valve's own guide in the game files with the exact spot to
        stand and where it lands, and 183 from lineup guides (where to
        stand and aim, the throw, what it does), plus 38 executes and
        retakes that put them in order. 86 are marked unverified, each
        with the reason (often: the aim is not described in words).
      - The economy (loss bonus, rewards, plant bonus), timings, HUD, 13
        modes, 51 playbook entries and 426 reference items.
    - FC 27 (Title Update 1.1.0): 23 modes, the radar and HUD, FC IQ
      roles and tactics, skill moves, set pieces, 13 formations with how
      each looks on the radar, its weak spots and how to beat it, 55
      playbook entries and real-football benchmarks (block heights, team
      length and width, line distances, shot values by zone).
  - **Build game knowledge** adds a much larger, cited knowledge base that
    Claude researches on the web. It is stored compressed and fed to Claude
    within size budgets, so cost stays bounded.
- **Analyses that matter.**
  - **MW4 positioning and gunfights:** every death is read from the
    killcam for cover, movement, range, height, nearby teammates, reloading
    and how many enemies; every kill for range, movement and height. The
    coach compares fights won and lost ("You lost 6 of 7 fights at long
    range"), counts avoidable circumstances ("8 of your 12 deaths came while
    you were in the open"), and notices deaths seconds after your own kill.
    Killcams are reconstructions, so findings are "likely", and unreadable
    ones are counted, never guessed. Plus where you die and what kills you.
  - **MW4: the real map, stitched from your minimap, with every death
    pinned to the spot.** With a fixed (north-up) minimap, each frame's
    minimap is a window onto the same overhead map. The coach matches each
    window against what it has stitched so far, which follows you to about
    a pixel, then paints the window in. The map grows as you play and is
    kept for your next match on it.
    - After a respawn it finds you again on the known map. A spawn on
      unexplored ground starts a new piece, which joins the rest once you
      walk onto ground already seen.
    - Only windows with your arrow at the centre are used, so death screens
      and menus are never stitched.
    - Each death is pinned where your own minimap was just before it cut
      away. Each killer is placed where the killcam's minimap ended, or
      roughly at the callout the killcam named.
    - Also on the map: your kills, your path life by life, enemy pings, and
      callouts and heights where they were read.

    In Insights → The map:
    - **Overhead:** a tactical map with glowing walls. Zoom, pan, hover a
      marker for details, toggle the layers, and play a match back.
    - **3D:** structures stand up from the minimap's own shapes, and upper
      floors and roofs are raised where you were seen. Red beams mark
      deaths, amber arcs with tracers show the line of fire, and your
      trails and callout labels sit on top. You can orbit the view.
    - **What it says:** "Most deaths in one spot: 4 of 11 near Courtyard,
      3 of them shot from the north-east. Pre-aim or smoke the north-east
      before you cross it." It also says where your kills cluster, where
      enemy pings show up, and when deaths come soon after spawning.

    During play where live tips are allowed, the Coach screen shows a live
    mini-map centred on you. Settings → Minimap aligns the minimap box on a
    still (it checks your arrow is at the centre) and forgets a map. With a
    rotating minimap, deaths are placed by area only. The MW4 demo draws a
    synthetic minimap, so you can watch a map being built. Tested on
    synthetic maps; not yet checked on real MW4 minimaps.
  - **MW4: everything on the official overhead map.** Give the coach a
    map's official tac map (Settings → Official overhead maps) and it places
    your stitched minimap on it by itself while you play: the scale and
    position are found by matching the two, and then every frame is pinned
    to the official map, so the stitched map no longer drifts. Deaths,
    kills, killers, paths, pings and callouts are then drawn on the real
    map, overhead and in 3D (a floor plan raised from the official drawing).
    - Ambiguity is refused, not guessed: a placement must beat the best one
      elsewhere by a clear margin (two look-alike wings tie, so a piece
      that has only seen the shared middle stays unplaced until you walk
      somewhere only one wing has), and a placement from a single minimap
      view is shown only once the next frames bear it out. The map view says
      what share of your points is placed; the Stitched view shows them all.
    - **Check placement** lays your stitched map over the official one (its
      walls should sit on the official walls), with nudge buttons to adjust
      it by hand.
    - Maps stitched before you added the official map are placed on it
      afterwards, once.
    - The images are the publisher's artwork, so the app does not ship
      them. On the desktop app, **Download** fetches the map's official
      guide page (named in the pack) and keeps the image on it that looks
      most like a tactical map; or open the page, save the image and
      import it (drag and drop works; files are matched to maps by name).
      Each image must look like a tactical map to be kept (a screenshot of
      the game is refused). Kept on this computer only.
    - Accuracy, measured on the 20 real official map images with simulated
      minimaps in three art styles: every point placed, none in the wrong
      place, 95% within 0.62% of the playable area's width (a few pixels on
      a 2048 px map); the worst single point was 3% off (a moment of lost
      tracking). Not yet measured on real MW4 minimap captures.
      With an official map kept, the MW4 demo walks on it, so you can watch
      the whole flow.
  - **MW4: knows where you are, and learns the map by watching.** Each look
    names the area you are in (a callout of the current map, from your own
    view: buildings, signs, objectives, minimap) and your height (ground,
    upper floor, roof, underground); killcams give the killer's spot and
    weapon; enemy pings give where they tend to be. From that the coach
    builds a model of each map: time and kills and deaths per area, the
    routes you take, the height layers, and held angles (where killers shot
    from and where you died). Insights draws it from the pack's rough
    layout and your routes, top-down or in 3D by height, with red arrows
    for held angles and rings on power positions. It tells you where you
    die and from where ("Most deaths at Central Containers, 6 of them shot
    from Armory"), your best area, where enemies show up, your time on
    power positions, spawn deaths ("4 deaths within 15 s of the one before:
    they are holding your spawn's exits"), time between deaths, and
    whether your weapon suits the fights you take with it ("M4 is built for
    mid-long range, but you lost 5 of 6 close-range fights with it, mostly
    to SMGs"). Against bots it calls a held angle on the second death from
    it, and death lines say where and from where. Ask about any weapon,
    perk, streak or map ("how do I beat the Rezi 12?", "best M4 build?",
    "power positions on Rooftops?", "where am I?"). The Coach screen shows
    where you are; Insights has the arsenal, searchable, with your record
    and what killed you. The map is a sketch, not a survey: positions come
    from rough 3×3 grid placements and the routes you take.
  - **AoE IV battles:** each fight is followed across the frames where your
    army is fighting, and read for where it happened (near their Town
    Center or Keep, near your defences, open field, choke, sacred site),
    the unit matchup, army size, whether your ranged units were screened,
    clumping under Mangonel fire, their siege left alone, and reinforcements
    trickling in. A fight is called won or lost only when what the frames
    show and your army size (population minus villagers) agree; the rest
    are "unclear". The coach then compares fights won and lost ("All 3
    fights lost came near their Town Center, towers or Keep") and gives the
    fix, with the reasoning behind it (arrow ranges, bonus damage, armor
    math, Update 17.0 changes).
  - **AoE IV economy:** your villager count against one Town Center that
    never stops (21 at 5:00, 36 at 10:00). There is no comparison with two-
    or three-Town-Center play, and no advice to build more Town Centers.
    The count is taken only from the one villager total the screen shows,
    never added up from the workers beside each resource (that leaves out
    villagers building, walking or carrying). A checkpoint is stated only
    when at least two separate readings agree, and a reading above your
    population is thrown out. Also covered: housed time, idle villagers,
    floating resources judged against what the next age costs, and age-up
    timing. The map and your opponent's civilisation are read from the
    loading screen and kept for the review.
  - **AoE II:** housed time, idle villagers, floating resources, and age-up
    timing against your targets.
  - **EA FC 27:** where you concede and score and how, the first defensive
    mistake in each goal replay (a defender pulled out of the line, an
    unmarked far-post runner, an open cutback lane…), where you lose the
    ball, and stats against warning lines.
  - **EA FC 27: the whole pitch, from the radar.** The 2D radar at the
    bottom of the screen shows every player and the ball; the coach reads
    them about twice a second, on this computer, with no cloud call:
    - every player to about a metre and the ball, both teams told apart
      by the radar colours you set (or worked out from the first goal when
      left at Default), which end each team defends (half-time included);
    - possession and territory, lost and won balls and how fast you won
      them back, shots with the usual value of where they were taken,
      kick-offs, and the seconds before every goal;
    - each team's average shape with and without the ball, and the
      formation it makes: the ten outfield players are matched against 18
      shapes (4-4-2 to 5-2-1-2), so the opponent's 4-3-1-2 is named and
      linked to how to beat it;
    - your back line's height (low block, mid block, high line), the
      team's length and width, the gap between defence and midfield, and
      how often someone was within 5 m of the ball, against real-football
      tracking figures (FC publishes none).

    In Insights → The pitch: both shapes on a pitch, heat, lost and won
    balls and shots, every goal played back, and a floodlit 3D stadium with
    the shapes or a goal. The Coach screen shows the radar live in offline
    modes. Settings → Radar: align the box on a still (what is read is drawn
    on it) and the game settings to use (2D radar; two strong radar colours
    such as Blue and Red: Black cannot be told from the dark radar).
    Measured on simulated radars: 95–99% of players found within about a
    metre, the right team for 97% or more, the ball in about 97% of frames,
    possession within about 3% of the truth, every goal found; the formation
    reader names the right shape every time with players 1 m off their
    places on average, 98% at 2 m. Not yet checked on real FC captures:
    how FC draws the ball and the player you control is not documented.
  - **Counter-Strike 2: the game's own data, the death panel and the
    radar.**
    - **Game State Integration** (Settings → Game data, off until you turn
      it on): Counter-Strike 2 sends your own state to a listener on this
      computer (127.0.0.1 only, with this computer's token). The coach then
      counts every kill and death exactly, knows if you were flashed or
      reloading when you died, and keeps each round: your money, what you
      spent, the buy it made (pistol, eco, force, full), kills, headshots,
      damage, when you died and with how many grenades unused, and the
      result. While you play the game sends nothing about other players,
      so nothing hidden is ever known. Save the cfg file from Settings into
      the game's cfg folder once and restart the game.
    - **Every death read for how it happened** (with cloud vision): traded
      or not, one enemy or two, moving or still, blind, through smoke or a
      wall, the range, alone or with a teammate, the opening duel or not,
      utility first, what you were doing (peeking, holding, crossing,
      reloading, defusing), the buy against theirs, the numbers, what
      killed you and deaths straight after your own kill: 16 factors, each
      with its fix. Killer Replay is off in Premier and Competitive, so
      these come from the death panel, the freeze-cam, the kill feed and
      the radar. A death the game reported gets the screen's details added,
      never counted twice.
    - **Rounds and economy** (Insights): a round strip (won or lost, your
      buy, kills, death, grenades thrown of those carried), your money
      against what you carried in, and lines on forcing ("you force-bought
      5 times and lost 4; 3 times you could not buy the round after"),
      pistol rounds, early deaths and each side.
    - **Your grenades, from the game's data:** what you carried each round
      by kind, what you threw, what was still in your hands when you died,
      how often you were flashed blind (and for how long) and caught fire.
      Lines such as "As T you threw 3 of the 8 grenades you carried; 2 were
      still in your hands when you died (1 smoke, 1 flash)", full buys
      without a smoke or a flash, being flashed and standing in fire, each
      linked to its playbook entry. Whose flash it was is not in the data.
    - **Grenade lineups** (Insights): each map's lineups drawn from where
      they are thrown to where they land, on the game's overview once you
      import it (else on a sketch of the callouts), filtered by side and
      grenade; pick an execute or retake to see its grenades numbered in
      throw order. Ask "what smokes for an A execute on Mirage?" or "where
      do I throw the Xbox smoke?" and the coach answers from them.
    - **The radar stitched, with deaths pinned to the spot,** as for MW4
      (Radar Is Rotating: No). Every map view shows the map's real layout
      from the start (Insights → The map: from above, in 3D, by level on
      Nuke; your areas, deaths, kills and killers' arrows at their real
      places; grenade lineups on it). To have your own minimap placed on
      the map while you play, import the game's radar overview from the
      game files (the app does not ship Valve's images): the stitched radar
      is matched against the game's own art. The demo draws its radar from
      the real layout and is placed on it. Nuke's lower level is kept as its own piece of the map.
      Measured on the real overviews with a
      simulated radar (30 runs): no point placed in the wrong spot, 95%
      within 0.6% of the map's width in 29 runs (2.6% once, on Nuke), and
      68–93% of points placed while playing (17% once, on Cache: unclear
      pieces wait rather than guess). Not yet checked on real CS2 radar
      captures.
    - Live tips only in Practice, Workshop maps and your own server with
      bots; Premier, Competitive, Wingman, FACEIT and the rest are reviewed
      after the match.
  - **Patterns** like "deaths after pushing alone": graded, with
    counterexamples.
- **Advice that comes with a fix, and the reason.** Each pack has a playbook
  (MW4 30 entries, CS2 51, AoE IV 41, FC 27 55) of what good players do, what it looks like
  on screen, the fix and a drill, with its sources (pro, coach, official,
  guide, forum). Every finding the coach speaks carries its fix, once.
- **The coach's review.** After a session, Insights gives a headline, what
  went well, and the three things most worth working on, each with the
  count, the principle, the fix and a drill. It is built on your PC; with
  cloud features on, Claude can write a deeper one from the same data.
  "Read it to me" speaks it.
- **Live commentary** (🎙 in the top bar). Short spoken lines as things
  happen:
  - a fight starting and how it ended ("Fight lost near their Town Center,
    towers or Keep. Army 34 to 16.");
  - a death and how it happened, or a goal;
  - a scouted building ("They have a Stable: expect Horsemen or Knights.
    Spearmen answer them.");
  - a villager checkpoint, or your age-up ("You reached the Feudal Age at
    4:48.");
  - what it sees of a mistake ("Housed at 40 of 40."), unless Training
    mode already gives the tip.

  After a quiet spell (about a minute), it reads out what is on screen now:
  "8:09, population 76 of 84, Feudal Age, food 291, wood 251, gold 122."
  That way silence never means it stopped watching.

  It speaks during play only where the game and mode allow it: campaigns,
  or against the AI or bots. In ranked or online play, or with the game
  mode not set, it says so out loud when capture starts ("Commentary is on,
  but in Ranked 1v1 I stay quiet until the match ends…"), and you get the
  review after. The 🎙 button then turns amber: "Commentary: after the
  match", or "set your mode".
- **Why didn't it say that?** A list on the live Coach screen of the lines
  the coach had but kept to itself, newest first, each with the deciding
  reason: the rules for this game and mode, pacing, low confidence, or the
  moment passed.
- **Ready check** (Coach screen, before you start). One list says what will
  happen this session: the game mode and whether it allows live tips,
  whether you can hear the coach (it plays a line), live commentary, the
  speech model, your microphone (a 2.5 s level test), your talk key (press
  it; nothing is recorded), always listening, Claude, the HUD numbers you
  marked and the AoE4World check. Each line that is not ready has a button
  that fixes it or goes to the right setting.
- **Checks itself against the real game** (History → "Is the coach reading
  your games right?"). What the coach read, compared with what really
  happened:
  - AoE IV: AoE4World's summary of the match. Link your AoE4World profile
    once (Ready check → Link, or here, by name or profile number) and every
    Ranked and Quick Match game is checked a few minutes after it ends. It
    has your exact villagers every 20 s, your age-up times and resources.
    Only public Ranked and Quick Match games are on AoE4World.
  - Any match: type your villagers at 5, 10 and 15 minutes from the
    post-game statistics.
  - Counter-Strike 2: the screen readings against the game's own data
    (Game State Integration), during play.

  Each match shows "12 of 13 right" with every line (the coach's number,
  the real one), and the totals over your checked matches. Nothing is sent
  to AoE4World but your profile number (and the name you type when you
  search for yourself), never during a match.
- **Reads HUD numbers on this PC** (Settings → Screen reading → "Read
  numbers on this PC"). Mark where a number sits (AoE IV: food, wood,
  gold, stone, population, villagers, idle villagers and the game clock;
  scores and clocks for MW4, CS2 and FC 27).
  Sightline then learns the game's digits from the model's own readings:
  a digit shape is learned only when two readings agree, and a number is
  trusted only after it agreed with the model at least 8 times (95% or
  more). Trusted numbers update every frame on your PC, and with "Save
  cost" on the model is asked half as often. The learned digit shapes (a
  few kilobytes, no screenshots) are kept in `hud.json`.

  *Measured on six fonts: trusted after 15 to 21 model readings; 93–100% of
  numbers read; none read wrong.*
- **Progress** (its own tab).
  - **Your whole AoE IV history.** With your AoE4World profile linked, the
    coach reads every public Ranked and Quick Match game you play, also the
    ones without the coach running. It shows:
    - **Your week** against the 4 weeks before: games and wins; Feudal and
      Castle times; villagers at 10:00; the matchup going worst, with what
      they made in the losses. For example: "Feudal Age 44 s faster than the
      4 weeks before (4:38 against 5:22; 6 games this week, 19 before)."
    - **Trends**, game by game, for all civilisations or one.
    - **Win rates** by matchup, civilisation and map.

    The summaries are read slowly (one every 1.5 s, at most 30 per sync) and
    each is fetched once, as AoE4World asks of apps.
  - **Build-order trainer (AoE IV).** A build is made from a real game: one
    of yours, any AoE4World game you paste, or a suggested recent win by a
    high-rated player with your civilisation. It holds the age-ups, the first
    of each building, unit and technology, and villager counts, with their
    times.
    - Against the AI, the coach calls the next steps as you play: "Build:
      Barracks at 3:10, then Feudal Age (Council Hall) by 4:30."
    - After any game, each step shows as on time, early, late or not made,
      biggest gaps first: "Feudal Age 0:45 late (5:15; the build 4:30)."

    The game's record has no information on which resource each villager
    worked, so builds don't claim it.
  - **Practice plans.** The two or three weaknesses that stand out in your
    recent games: villagers at 10:00, Feudal and Castle times, or a
    recurring mistake (housed, idle villagers, floating).
    - Each comes with a target set from your own numbers, a drill and 3
      games. Games count for the focus that was current when you played them.
    - It then shows before and after: "3 of 3 games: 34 villagers against 29
      before (target 33). Target reached."
    - The focus is said at the start of a game where live coaching is
      allowed, and shown on the Coach screen.
- **Upgrade timings (AoE IV).** Under the build you train with on
  Progress: Wheelbarrow (Mill), Textiles (Town Center) and the twelve
  Blacksmith upgrades from your last game's AoE4World summary (so after the
  match only). Each sits beside the build's own step and the time in the
  whole game the build came from, which goes on past the build's last step
  (the high-rated player's Castle Age Blacksmith, for example). Red is 45 s
  or more behind; the biggest gaps are written out: "Bloomery: not
  researched (the build at 10:10)."
- **Key moments, automatically.** Each death (shooters) and each fight lost
  (AoE IV) keeps a snapshot: the frame the coach read it from, already sent
  for screen reading, so it costs nothing extra. After the match, flick
  through them on the Decisions page beside what was read about each one
  ("Cover when you died: In the open"), and ask for a review of any of them.
  In memory for this session only (at most 40, about 60 KB each), never
  written to disk; switch it off in Settings → Memory.
- **Opponent card (AoE IV).** One screen on the civilisation you face:
  - their usual plans age by age, with timings and how to answer them;
  - their strengths and weak windows;
  - their unique units, with what beats them for your civilisation;
  - your own plan for the age.

  Before the match, pick their civilisation from the loading screen (any
  mode). During play it opens by itself where live coaching is allowed. It
  comes from the coach's notes on each civilisation, not from your
  opponent's own games.

  **Their record (optional, before the match only).** Type their name and
  the coach looks up what anyone can see on AoE4World:
  - their rating, the civilisations they play and how often they win with
    each, and their last 10 results;
  - how they opened in their last three 1v1 games: landmark, Feudal time
    and first two military units.

  Their most-played civilisation is picked as a first guess. Nothing is
  looked up during play, and nothing is looked up unless you ask.
- **Counter-Strike 2 demo review** (Progress tab, in the desktop app).
  Open a match demo (.dem), from the game (Watch → Your Matches) or from
  FACEIT, and pick yourself once (your SteamID is remembered). The coach
  reads the demo on your PC in about two seconds and shows:
  - rounds won and lost; kills, deaths and assists; damage a round; KAST;
    headshot kills;
  - opening duels won and lost; your trade kills, and your deaths a
    teammate traded within 5 seconds;
  - grenades thrown, enemies and teammates flashed;
  - where you died, most first, and your kills by weapon;
  - your kills and deaths on the map's real layout, upper and lower level
    on Nuke;
  - a table of every round: side, result, kills, damage, opening duel,
    where you died and to what, your buy against your team's;
  - the two or three things most worth working on, with their numbers. For
    example: "You died first in 6 of 19 rounds (won 1 of 7 opening duels),
    2 times at Trophy. Peek with a teammate ready to trade, or let them
    take first contact."

  Knife rounds and warm-up before the match start are left out. A demo
  holds both teams' positions, so it is only ever read after the match.
- **Match summary to your phone (Discord, optional).** Make a webhook in
  your own Discord server (Server settings → Integrations → Webhooks), paste
  it in Settings → Discord, and after each captured match the coach posts a
  short summary: the result, the numbers it read against the benchmarks,
  age-up times, fights, mistakes, the review's points to work on and your
  practice focus. Discord delivers it to your phone like any message. Only
  that text is sent, only to that webhook; the Test button sends a sample.
- **DayZ: places and survival.** Ask the coach about any place on
  Chernarus, Livonia or Sakhal (pick your map on the Coach screen):
  - **"Where is Typobo?"** finds Turovo. Signs on Chernarus and Sakhal are
    in Cyrillic, and the coach understands a sign typed as it looks (р is
    r, у is u, в is v), its proper spelling, the Cyrillic itself, or a
    nickname (Cherno, Elektro, NWAF). It answers with the region, the grid
    reference, the nearest towns with distance and direction, what is in
    the town (military, police, medical, industrial and other buildings,
    loot tier), and the nearest water pump, medical building and fuel.
  - **"How do I get from Cherno to NWAF?"**: distance, direction and the
    towns on the way. **"Nearest water to Turovo"**, hospital, fuel,
    police, military, helicopter crash spots, lighthouses, contaminated
    zones. **"Where am I?"** from the last road sign read off your screen.
  - **The map** (Map, in the side bar when DayZ is picked): Bohemia
    Interactive's own top-down map of Chernarus, Livonia or Sakhal, with
    town names (and their Cyrillic signs), a 1 km grid numbered the way
    players share grids, water pumps, medical, military, police, fuel,
    helicopter crash spots and gas zones, each layer on or off. Drag to
    move, scroll or + / − to zoom, click a spot for its grid, the nearest
    town and water. Find a town by any spelling ("Typobo") or a grid
    ("135 012"), or a route ("Cherno to NWAF") to draw the line between.
    **Where you are:** click "I'm here", or type a town or grid; "Zoom to
    me" flies there. Offline the coach also puts you at the last road sign
    it read (DayZ shows no position on its own map, so a sign or you is
    how it knows). On public servers a spot you set shows any time, the
    one from signs after the life or the session. Place answers on the Ask
    screen have a "Show on map" button.
  - **Companion** (in the side bar when DayZ is picked): a chat you talk
    to openly, typed or out loud (talk key, or always listening with
    "Coach…"), beside its own screen. Whatever you ask comes up there at
    once: a map with your spot, a route over roads and fields, or pins
    where an item spawns; a place card (grid, Cyrillic sign, nearest water,
    hospital, police, military); a gun card (look, stats, where to aim at
    each range, where it spawns); an item card (building types, tiers,
    nearest towns with those buildings); your next steps as a numbered
    plan on the map; survival advice with the fix; your kit to tick; side-
    by-side comparisons. It remembers what you were just talking about
    ("take me there", "how far is it", "show it on the map", "where does it
    spawn"). Earlier answers can be put back on the screen, and "Open on
    the big map" opens the full Map.
    **How long it takes:** every going-somewhere answer ("take me to",
    "how long to get to Berezino", "what now", routes, loot runs, the
    nearest place for an item) says roughly how long the trip is, jogging,
    with sprints, and (for longer trips) by car ("about 18 min jogging (15
    with sprints), 7 min by car"); on the screen and the Map the time is
    worked out over the ground, on foot or by car. The speeds are
    estimates (jogging about 16 km/h, which costs no stamina; with sprints
    whenever stamina lets you, about 19 km/h on average, less when heavily
    loaded, since how long you can sprint depends on stamina and weight; a car about
    65 km/h on roads, 30 off them): Bohemia's files give no metres per
    second, so treat them as rough.
    **Marks:** tell it what you saw or what is yours and it goes on the
    map where you said ("Coach, I saw two players heading north near
    Gorka", "heard shots east of Elektro", "sniper on the hill north of
    Cherno", "my base is 500 m north of Gorka", "I buried a barrel here",
    "parked the Olga at Berezino", "meet at Green Mountain", "remember the
    tower at 040 100 has a camper"). A town, a grid, "here" (your spot) or
    "500 m north of" a town all work; with no place in it, you click the
    spot on the map. Or pick a kind under **Your marks** on the Map and
    click, or click any spot and choose "Mark as…". Then: "take me to my
    base / car / stash / meeting point" (way and time), "where is my
    car", "what have I seen near Gorka", "show my marks", "clear
    sightings", "undo last mark". Sightings show how long ago, fade after
    half an hour and go after a few hours (danger and shots after a day);
    routes and "I'm at …" mention recent ones close by. When a life ends
    in death, where you were last is marked so you can go back for your
    gear. Marks are kept on your PC; **Share with squad** copies a code
    your friends paste in. Marks are only what you told it or clicked:
    nothing is read off the screen and nobody's position is guessed.
    **Hills:** routes and times weigh slopes (slower uphill on foot, a
    car slows on steep climbs) and answers say the climb ("mostly
    uphill, about 450 m of climbing"). The heights come from the heights
    of about 230,000 buildings, trees and objects in Bohemia's files.
    **Your pace:** set your spot as you travel and the coach times the
    trips between spots; once it has three fair ones (no long stops, no
    drives) every time follows your own pace (shown on the Map; Reset
    there).
    **All three maps:** your spot, "what now", "take me to" and where
    items spawn work on Livonia and Sakhal too ("I'm at Brena" moves you
    to Livonia). Sakhal has no water pumps in the game files, so water
    answers say to melt snow or boil open water.
    **Crafting, cars and bases:** "how do I make a splint", "what can I
    make with rags" (from the 143 recipes the game's scripts register),
    "what does the Olga need to run" (battery, plug, radiator, wheels,
    fuel tank), "what do I need to build a fence / watchtower / gate /
    flag pole" (each stage's materials and tools), "how do code locks
    work", "how does raiding work", "how does the flag pole work". Each
    comes up as a card.
    **Beginner mode** (Coach settings, "Your DayZ experience: New to
    DayZ"): plainer answers with game words explained, "I'm new, where do
    I start?" (a first-hour walkthrough), and "what does KOS mean" for
    any word players use.
    **Server restarts:** type your server's restart times in Coach
    settings ("00:00 06:00 12:00 18:00" or "every 4 hours from 02:00");
    the coach warns 15, 5 and 1 minutes before (out loud unless muted),
    shows a countdown on the Companion and answers "when is the next
    restart".
    **Traders and places** of a community server: "mark the trader at
    Green Mountain", or paste a list under Your marks ("Green Mountain
    Trader: 037 050", one per line); then "take me to the Green Mountain
    trader".
    Questions it knows are answered on your PC, free and instant. Anything
    else (with your Claude key) goes to Claude, which answers in plain
    conversation and can call the app's own tools: places, routes, nearest
    of anything, item spawns, guns, comparisons, survival advice, your
    plan, loot runs, your spot and kit; its tools put their cards on the
    screen. No screenshots are sent for this. On public servers, Claude's
    replies wait for the end of the life like any other answer; the cards
    from the app's own data show at once.
- **HUNGER** (Good Fun Corporation's extraction game, Early Access): a
  **Companion** you ask anything, typed or said, each answer with a card:
  "where are the watchtowers", "I have the Along The Watchtowers quest,
  where is it", "safest way out", "fastest route to the extraction zone",
  "loot run for money", "where next", "do I need flour", "what should I
  keep", "how much health does a Brute have", "how many shots to kill a
  Shambler with the Brown Betty", "Jager damage at 80 m", "Brown Betty vs
  Jager", "how do I beat Pitchskin", "who sells keys", "what do I lose
  when I die", "I'm new, how do I start?". Map answers come with a small
  map that opens the **Map** tab. **Party size** (Solo, Duo, Trio): one
  tap, Coach settings, or "we're a duo". **Raid timer**: "raid started" or
  "30 minutes left", warnings at 10, 5, 2 and 1 minutes; routes and loot
  runs fit the time left. **Raid notes**: "two players at Gunline Fort",
  "heard shots by the mill".
  - **The side menu with HUNGER**: Main screen, Map, Quests & stash,
    Challenges, Companion, Train it and Progress; **More** folds away
    Insights, Decisions, Ask the coach, History, Session timeline and
    Usage & cost; at the foot, **Coach settings** (the game, map, party
    size, live help and capture: the Coach screen of other games),
    Settings and Policy & privacy. The button in the top bar says when
    help is given ("Help after the raid" or "Live help") and opens the
    policy page.
  - **What I'm noticing** (Main screen, beside the map): with your screen
    shared and **Keep watching** on, the coach follows the raid by itself.
    It starts the raid timer when it sees a raid begin, logs the raid when
    it sees you get out or die (one press puts it right or undoes it), and
    when it only sees the menus it asks how it ended. It does not call out what
    you can see yourself (your health, a bleed, an empty gun). It says what
    the game does not: what a place has for your quests when you get there
    (and the boss that can be there, and your own deaths near it), when to
    leave for your balloon by the distance and the time left, when what you
    carry finishes a quest, when the haul is worth getting out with, and,
    in the Chateau, which quests your stash can now hand in. The recap then
    says what it saw: how long you bled, how often you were low and what
    was wrong when you died, and your tip uses the pattern over your raids. Say out loud: everything, urgent only or nothing. All of it
    waits for the end of the raid unless you chose Live (my decision).
    Watching the whole time costs AI looks; the panel shows about how much
    an hour, and an AI on your own PC is free.
  - **With no AI at all**: get the item pictures, share your screen, and
    your stash is counted while it is open (items and how many, on this PC,
    free), and your health bar is followed for the **raid replay**: after a
    raid, a line of your health with the hits and what happened, which you
    can play back or slide along. A slot it is not sure of is left out and
    said so. Measured on the developers' own published pre-release footage,
    not yet on the released game.
  - **Your Claude plan** (Settings): your own Claude app, signed in with
    your Pro, Max or Ultra plan, can use Sightline as a tool. Turn on **Let
    my Claude app use Sightline**, press **Add to my Claude app** (or copy
    the command for Claude Code), then ask Claude "why do I keep dying?" or
    "plan my next raid": it looks up your maps, quests, stash and raids on
    this PC and can note what you tell it. A picture of your screen only
    with its own switch. **Plan usage** shows how much of your 5-hour and
    weekly limits is used and when they start again, here and on Usage &
    cost. The numbers come from Claude Code's status line, so they need
    Claude Code on this PC and change while it is in use. Anthropic does not
    let other apps spend a plan, so Sightline's own screen reading and
    answers still use an API key, ChatGPT or an AI on your PC.
  - **Main screen** (where the app opens with HUNGER): the map, the
    Companion and the quests you are on together, with the raid timer,
    Got out and Died, and your party size along the top. A question asked
    there is drawn on the map beside it. Each quest says where to go and
    what you are still short of, with Show and Done; **Plot on map** draws
    every quest you are on, leaving out the ones already done, and a quest
    ticked done comes off the map by itself (a quest you start goes on).
    **Done** hands in what the quest needs: its items come out of the stash
    (then this raid's haul), with **Undo**; unticking it anywhere (the
    Quests tab, or saying "not done Making Dough") puts them back while
    the app is open. **Next up**, at the top, changes with the raid.
    Before one: which map has the quests you are on (one click to switch,
    and the Map tab follows), what to take in (items a quest has you leave
    on the map, like Bait the Bloat's Grey Ham) and what is still to find,
    each with +1 to count one, and Plan my raid. **Start raid** draws your
    quests on the map by itself. In the raid: the time left (start heading
    for a balloon at 10 minutes, go at 5, with Safest way out), what to
    look out for, and what you carry with about what it is worth; +1 and −
    count into this raid's haul. For half an hour after it: what it brought
    out or lost and about what that was worth, quests that now have what
    they need, what is spare, and the map with most of your quests next.
    The **quick questions** under the question box change too: between
    raids, What do my quests need?, Plan my raid, What should I take?, What
    can I sell?, How am I doing?; in a raid, How long left?, Where next?,
    Where are the balloons?, Safest way out, What do my quests need?.
    **Your stash** (under Next up, between raids) sorts every item you
    own: need next (a quest you are on), save (a quest that opens soon,
    crafting, your kit) or you don't need (with about what the spare ones
    sell for). With your screen shared, Sightline reads item grids as you
    open them: your stash in the Chateau sets the counts by itself, your
    bag or a trader's list is judged against your stash, and the "added to
    your inventory" notice during a raid counts the item into this raid's
    haul. In a raid those readings are held until it ends unless you chose
    Live (my decision). It reads only the picture you share: nothing is
    read from the game itself, and HUNGER is watched at 2 frames a second
    with graphics acceleration off in the app, to leave the game alone.
    On a wide screen: quests, map, Companion side by side; narrower, the
    map beside the rest; the map's own panels (Plan, Raid, Layers, Pins,
    Quiz, Setup) sit under it.
  - **Map tab.** Ask the map (or tap Safest way out, Fastest way out, Loot
    run, My quests, Balloons, Bosses, Locked doors, Where next) and the
    answer is drawn on it: places and quest spots highlighted with a short
    order to visit them, routes with arrows, distance and rough time, loot
    runs with numbered stops ending at a balloon. **Every map is built
    in**: the three surface maps and their fifteen underground levels (The
    Undercroft, Jacques Folly, The Pit and the caves), with the surface
    maps' place positions, from hungermap.wiki, a fan atlas built from the
    game's data and map art: the game's own map art, lined up exactly,
    with nothing to download or click (Setup can update a map from the
    site after a game patch; `npm run maps` makes them for a build, and
    they are not kept in this repository). A **scale bar** from the
    game's map sizes; hover for where you are pointing; click anywhere
    for what is there, a way to it, I'm here or a pin; **Find a place** by
    name; zoom with the wheel, + and −, or a double-click. Or draw on
    **your own screenshot** of the in-game map (line it up by clicking two
    named places), or on a plain map drawn from the positions alone. **Layers**:
    places, balloons, quest spots, bosses, locked doors, dungeons, traps,
    resources, player spawns. **Where you are**: "I'm at Black Wood Mill",
    click I'm here, or open the in-game map while capturing and press
    Locate me (or let it watch for the map). **Find me on this PC**: show
    the app your own marker once (Setup → Teach my marker: click it on a
    picture of the open in-game map); from then on, whenever the in-game
    map is open while capturing, it finds the marker on this PC every 3
    seconds (whichever way it points; no screen reading service, nothing
    sent) and places you, held until the expedition ends unless live help
    is your choice. A screenshot of the open map works too (Raid → From a
    screenshot). **Check my map reading** (Setup, or Start here on the
    Main screen): one screenshot with the map open; it shows the map area
    it reads, finds your marker or says what to fix (map area, teach it
    again by clicking it), all on this PC. The wheel over a map zooms it, never the page.
    **Start here** on the Main screen: map pictures, item pictures, the
    reading check, your stash, keeping your raid records, the guns you take
    in and screen watching, one button each, ticked off as you go.
    **Raid recap** after each raid: where you went and where it ended (tap
    the map when a death spot is not known), what killed you (one tap), the
    guns taken in and seen in your hands, the haul and its rough worth,
    quests ticked and one tip from your own records. Quick questions on it:
    player kills for you and each squadmate by name (+/−, names kept for
    next time), or say "Jon got 3 kills" to the Companion. Progress → Expeditions
    adds **Your guns** (raids, out alive, items out with each), **Player
    kills** (by who, per raid, best raid), **What
    kills you**, **Fill in your deaths** and **Save as a spreadsheet**
    (CSV). Records are kept with "Keep my raid records on this PC" (the
    same switch as Remember my games). **Craft & trade** (Quests & stash):
    what you can make now (quest needs first), what you are one item short
    of with where to get it and what spare to sell to cover it, and spare
    worth selling; or ask "what can I craft?". Values are rough catalogue
    guides; shop prices can differ. **The quick questions pop up** the
    moment you press Died or Got out (or say it): one at a time, each with
    Skip, then gone; "Don't ask after raids" turns them off. **Say it in
    the raid** instead of alt-tabbing: "got a kill", "Jon got a kill",
    "player at the mill", "picked up 2 flour"; Next up shows the kills so
    far with +1. **Briefing** (Next up, before a raid, or "brief me"): the
    map's bosses and how to beat them, where you die most and where you get
    out most. **Plan my quests over raids** splits the quests you are on by
    map and raid ("Raid 1, Sombre Forest: …"). **Death review** ("where do
    I keep dying?", after a death, and on Progress): "3 of your last 5
    deaths were within 100 m of Pale Quarry, all to players", with a way
    round drawn on the map. Progress adds **Money** (brought out, lost,
    per hour of timed raids, best map and way out, your stash's worth over
    time) and **Your week** (raids, got out, money and kills a raid for
    each of you against the week before, best gun and map). **Challenge
    mode** (off until you press it in Next up, or say "turn on challenge
    mode"): Fun, Hard or Either, then Roll for a random kit from what you
    own (your stash and the guns you take in) for you and each squadmate,
    with house rules: Roulette, Duellist, Knife party, Grenadier, Tour
    guide (go here, then there, then out at one balloon, drawn on the
    map), Big swing, Bargain bin, Five rounds, Swap meet, Treasure run,
    Matching outfits; and hard ones: No shooting, Worst blade only (the
    Pricker, if you own one), Dry feet (you cannot touch water), Bare
    bones, Iron stomach, Long way home and Boss hunt. Some fun ones add a
    twist. **Gun only** (its own button, or say "gun only challenge"):
    One gun, Pistols only, Long guns only and Budget gun (the cheapest
    gun you own), each with no melee weapon and no grenades; roll one at
    random or pick it by name (or say "pistol only challenge"); with no gun
    in your stash it rolls from every gun in the game and says so. Take
    it on, and its rules show in the raid; afterwards the quick
    questions ask if you beat it ("Beaten 3 of 5 challenges"). Nothing
    watches the game: the rules are yours to keep. **Game modes**
    (Challenge mode → Game modes, pick one or Random, or say "play Shot
    chaser"): ways to play a raid built on how HUNGER works. Shot chaser
    (gunfire alerts the whole map: go to every shot), Deadsmoke diver (go
    to the red-smoke balloon, not away), Last balloon (out with three
    minutes or less on the timer), Speedrun (out early), Ghost (no player
    kills, out with loot), Hoarder (bring out a set worth), Scavenger hunt
    (three named finds), Quest sprint (two quests in one raid), Bounty
    hunter (a player kill, then out), Puppet master (lead the infected
    onto another party), Parry king, Bloat bowling, Diplomat (proximity
    chat first), Trap dodger, Exterminator (kill as many infected as you
    can: ten, fifteen or twenty beats it; say "zombie", or "three
    zombies", for each) and Every zombie in sight (any infected you see
    dies before you move on; twelve and out; say "zombie challenge" or
    "kill every zombie in sight" to start one); with a squad, VIP escort, Lone wolves and
    Hide and seek. In the raid Next up shows how it stands ("Shots chased:
    2 of 3") with +1; say "chased", "parried", "popped", "lured" and so
    on. When the raid ends the app scores what it can from what you
    counted and said (kills, haul, worth, quests, the raid timer, got out
    or died) and asks you to confirm; the rest it asks. **Way out**: safest keeps
    away from the players and shots you reported, bosses and busy places;
    fastest is the shortest run; best is a balance; tell it which balloons
    are up ("the balloon near Sarlat Village is up"). **Loot runs** score
    places by their containers for what you want (money, weapons, armour,
    medical, ammo, keys, food, materials, your quests), then "looted the
    mill" moves you to the next stop. **Damage rings** round you for the
    gun in hand (or the one you pick): damage at each range from community
    measurements. **Range finder**: click yourself and a target for metres,
    direction and the gun's damage there. **Pins** of your own (loot spots,
    chests, keys, bosses, players seen) and squad share codes.
  - **Challenge codes, the weekly challenge and squad results.** Every
    challenge and game mode has a code (`HG-XXXX-XXXX-XXXX-X`): Copy
    code, a squadmate types it under "Use code" (or says "use code
    HG-…"), and they get the same challenge on the same map, with a kit
    from their own stash. **This week** is one game mode and map, the
    same for everyone until Monday. After a coded raid, "Compare with
    your squad" gives your result as one line to paste in chat; paste
    theirs back and the app ranks them (beaten, score, got out, kills).
    Nothing is sent by the app: codes and results travel by your own
    copy and paste.
  - **Challenge board** (Challenges in the side menu). Twenty-four
    squares, eight on each map (Sarlat Farm, Jacques Bridge, Sombre
    Forest), easier first, the same for everyone: each square is a
    challenge code, so a squad racing the board plays the same thing.
    Click a square (or "Play the next one"), take it on, and beat it in
    a raid: it ticks itself when you answer "Yes, beat it" after the
    raid, or mark it by hand. Ranks at 1, 6, 12, 18 and all 24; a map
    with all eight is cleared. "Copy my progress" gives one line for
    your squad. Say "challenge board" or "next board challenge". What is
    kept is one number on this PC.
  - **Share card.** Progress (and Next up after a raid) → Share card
    draws your latest session as a picture: raid by raid, got out,
    player kills by who, what you brought out, challenges, maps. Copy
    picture, Save as PNG or Copy as text. Made on this PC from your own
    expedition log.
  - **Train it** (its own tab). Three things you can teach the app, all
    kept on this PC and all forgettable:
    - **Places: recognise where I am from the view.** The app describes
      a game view as 270 numbers (the directions of edges across a grid
      and coarse colour: never a picture, and it cannot be turned back
      into one). With "Learn places while I play" on, each time your own
      marker is read off the in-game map the views just before and after
      are learnt at that spot, and the views between two readings are
      learnt along the line between them. You can also teach by hand:
      stand still, press "Teach: I am here" and click the map, or use a
      screenshot. When a later view looks like learnt ones, and several
      looks in a row agree on a spot you could have reached, the app
      puts **you** on the map without the in-game map being open (held
      until the expedition ends unless live help is your choice, like
      every other reading). "Where is this?" tests a view and shows the
      candidates. Views that look the same all over the map (menus, the
      inventory, plain forest) are marked and never used. Honest limits:
      it needs two or three views per spot, forest and fog look alike so
      it stays quiet there, and night or weather change the picture. It
      was tuned on made-up scenes and has not been tried on real HUNGER
      footage; the coverage numbers show how much it has to go on. It
      only ever places the player; nothing looks for other players.
    - **Map notes.** Pick a kind (good loot, players seen, shots heard,
      infected, trap, danger, spawn point, balloon, quiet way, note) and
      click the map; the same spot clicked again counts up. Notes go in
      the map briefing ("From your squad's notes…"), draw on the Map tab
      ("show our notes"), and travel to your squad as one code. Say
      "mark a trap here" to note where you are.
    - **I spawned here.** For the first five minutes of a raid, Next up
      asks "Where did you spawn?" with the map's spawn points (or say
      "I spawned near the mill"). You are put there (your own word), it
      starts this raid's path, and the place tracker starts from it: a
      recognised view is only believed at a spot you could have run to
      since. With learning on, the view at the spawn is learnt too.
    - **Check near you.** In a raid, Next up lists what is worth checking
      around the spot you are shown at, each with how far and which way.
      **Key spawns come first and are marked "Must check"**: the spots
      whose loot table can hold a dungeon key (silver, gold, the Undercroft
      Key, the Bishop's Crypt, Bloodbox and Ambrose's Tithe keys and the
      rest), with each key's share ("Silver Key 28%, Gold Key 10%") and
      "below ground" when they are in the dungeon. After them: vaults a
      named key opens, locked doors and whether you carry the key,
      containers that can hold what your quests are short of, and the
      best containers close by (within 100 m; key spawns within 200 m).
      Tick each one as you clear it, or say "checked the key spot"; the
      count ("Key spawns: 2 of 7 checked") starts again each raid. Ask
      "what should I check here", "what is worth looting at the mill",
      "where do keys spawn" or "where can I find a gold key"; the Map tab
      has a **Key spawns** layer. **Toggles** above the list choose what
      you see: a switch per kind (key spawns, small-chance keys, vaults,
      locked doors, quest items, loot) with how many of each are in reach;
      how far it looks (**Near me**, **Wider**: 250 m and 400 m for key
      spawns, or the **Whole map**); **On the map**, which keeps what is
      switched on drawn on your map and following you, key spawns
      numbered and ticked ones marked; and **Hide ticked**. "Keys only"
      and "Everything" are one click. The same toggles are on the Map
      tab (Layers), work by voice ("only show keys", "hide loot", "show
      doors too", "checks on the map", "check the whole map", "near me
      only") and through the AI, and are remembered on this PC. When you come within about 120 m of a key spawn you have not
      ticked, the coach says so once (Coach settings: "Say when a key
      spawn is near"). Before a raid the same panel shows where the map's
      key spawns are. It is where things *can* be, from the game's loot
      tables in the fan atlas: not what is there now, and nothing about
      other players beyond the plain caution that key spots are busy.
      **Spawn opener:** the moment you pick your spawn, a "From your
      spawn" card (and one spoken line) gives the nearest key spawns
      with how far and which way (spawns side by side are one stop), and,
      for the two quests you are on where it costs least, a key
      spawn that is on the way with how many metres it adds. "Show on
      map" draws them. **Key log:** when a spot gives you a key, press
      **Found a key** on its line (or say "found a gold key", or "found
      a key at the mill"). Every tick of a key spot counts as a check
      and every find as a key, so each spot shows your own rate ("3
      keys in 12 checks") next to the loot-table chance, and "my key
      log" reads the map's total and your best spot. It is your own
      count, kept with your raid records only when Remember my games is
      on, and "Clear my key log" empties it.
      During an expedition it is held with the rest of live help unless
      live is your choice.
    - **Sound.** Off until you turn it on; Windows only for now. The
      app hears what the PC plays, in memory, and says what a listener
      could: a shot or explosion, about how near (near, mid or far, from
      how loud and how dull it is against your own shot), a busy fight
      (five shots in fifteen seconds), and a sound you taught it (press
      "That was the last-balloon call" within four seconds of hearing
      it: next time, the raid clock goes to ten minutes). It does **not**
      work out direction or anyone's position, does not listen to words,
      and records nothing. Tell it "Not a shot", "My gun" or "Was far"
      and it adjusts. During an expedition what it hears is counted and
      shown at the end, unless live help is your choice. The **sound
      trainer** saves the last four seconds as a clip only when you
      press Save (a clip can hold voice chat: the app says so), and
      quizzes you on your clips. **Reference shots**: show it how far
      shots are. Have a squadmate fire from a distance you know and type
      the metres beside that shot (or say "that shot was 300 metres").
      From then on near means under 100 m, mid 100 to 300 m and far over
      300 m, fitted to your references (two or three at different
      distances work best; a louder gun reads as nearer; if two of them
      cannot both be right, it says which is the odd one out). It still says
      only near, mid or far: no metres to a shooter, no direction, and it
      does not use where you are or which way you face. **Measure it on
      the map**: instead of typing the metres, click where you stood and
      where your squadmate fired from, and the distance between your two
      clicks is used for the latest shot heard. Both points are yours to
      give; it is only for reference shots. Save a clip with
      its distance and the **distance quiz** plays it back and asks how
      far it was, so you learn to judge it yourself. Untested on real
      HUNGER audio: the detector is tuned on synthetic shots.
  - **Item pictures and Scan my stash.** Quests & stash → Download item
    pictures fetches every item's picture from Hunger Codex (© Good Fun
    Corporation) on your click and keeps them on this PC; they show beside
    items everywhere. **Scan my stash**: on the shared screen (or a
    screenshot) drag a box over the stash grid and say its columns and
    rows; each slot is matched with the pictures on this PC; sure ones are
    taken, unsure ones offer the closest three; counts come from the
    screen reading when it named the item, else one per slot, and can be
    changed. Tested on made-up pictures so far: real screens may read
    less well.
  - **Quests & stash tab.** Every quest by giver with its steps, what it
    needs and how many you have (+ and − to count), "I'm on it" and
    "Done", and "Show on map". What to bring, what comes next, what to
    keep and what is spare. Your stash and this raid's haul, by search or
    out loud ("I have 30 flour in my stash", "I found 3 rye", "I
    extracted", "I died"). When the screen shows you picking something up,
    it can say "You have 30 Flour in your stash: enough for your quests.
    Do you need more?". When the quest tracker in the corner changes
    ("Visit all 4 watchtowers"), that quest's spots light up on the map.
  - **Claude, when it is on**: open questions go to Claude with fifteen
    tools that read the app's own data (the map, routes, loot runs,
    quests, items, enemies, damage, your stash, what you said this raid);
    their drawings go on the map. No screenshot is sent unless the
    question is about the screen. Low effort and a cached prefix keep each
    question cheap; everything above works without it.
  - **Live help during expeditions** is your choice (Coach settings), off
    by default: HUNGER's EULA bars third-party software aligned with the
    game, and Good Fun Corporation has not said live help is fine. Off,
    while capturing during an expedition, answers and anything read from
    the screen (your position, the quest tracker, pick-ups) wait for the
    end of the expedition; what you tell the coach is kept at once, and
    your picture, pins and layers stay on screen. Out of an expedition,
    answers come at once. Screen reading of the HUD (health, armour,
    bleed, poison, Maim, the extraction countdown) is for the review after
    each expedition (see POLICY_REGISTRY.md). No map pictures are built
    in: they belong to Good Fun Corporation.
  - **Survival assistant (Chernarus).** Tell it where you are ("Coach,
    I'm at Turovo", "I'm at 135 012", or click "I'm here" on the map) and
    what you have ("Coach, I found a knife and some rags", or tick your
    kit on the Map screen; it clears when you die). Then:
    - **"What now?"**: your next steps for what you are missing, in the
      order that keeps you alive (water, the houses of the nearest town for
      tools, clothes, food and a bag, medical, a police station for a first
      gun, military for rifles and ammo), drawn as one route from your spot.
    - **"Take me to the nearest hospital / water / police / military"**, a
      town, or "a place with morphine": distance and direction, drawn.
    - **Where any item spawns**, from Bohemia's loot table for Chernarus
      (600 items: building types, loot tiers, how many at a time) and the
      tier of every spot on the map: "where do I find a canteen", "where
      can I get 7.62x39 ammo", "where can I get a backpack", "what spawns
      in police stations", with the nearest good place from your spot. It
      says where things can spawn, not what is there now.
    - Routes keep out of gas zones (on foot only as a last resort, by car
      never). All from your PC; online these count as look-ups (map and
      loot-table facts, from a spot you set), answered during play.
  - **Loot runs:** "Plan a route from Berezino hitting a hospital, a
    police station and military" picks one of each (the shortest order,
    from the game's own building list), optionally "and back" or "ending
    at" a town, and draws it on the map through numbered stops.
  - **Routes over the ground**, not straight lines: on foot they take
    roads where they help, cross fields, go through forest when it saves
    enough and keep out of lakes and the sea; by car they keep to roads.
    The ground is read from Bohemia's map picture (roads, open ground,
    forest, water), so small paths and bridges can be missed, and
    Sakhal's roads barely show. Applies to loot runs, "Cherno to NWAF"
    and routes you **draw yourself** (Draw a route, then click points;
    each leg's length is shown).
  - **Where you have been:** each life as a dotted line through the towns
    whose signs were read, with an ✕ where it ended in death; on public
    servers a life's trail shows once it is over.
  - **Free status tips:** mark where DayZ's status icons are (Settings →
    Read status icons on this PC) and the coach reads their colours on
    your PC every second, with no cloud look and no API key: offline it
    says "drink", "bandage", "get warm" even while screen reading looks
    only when you ask. It reads only the steady part of each box (the icon,
    not the world behind it), says nothing when unsure, and stops using an
    icon that disagrees with the cloud model when the model does look.
  - Survival questions (cholera, salmonella, splints, blood types, gas
    zones, bleeding, stamina) from the pack's own reference.
  - **Guns (60 of them).** "What does the KA-M look like?" (shape, stock,
    magazine, what real gun it is), "Mosin range" (zeroed at 100 m, aim
    about 59 cm high at 300 m and 1.2 m at 400 m, worked out from the
    game's own speed and drag for the round), "Where can I find an M4?"
    (where it spawns on the map you are on, its loot tier and about how
    many there are), "What attachments go on the AKM?", "What uses
    7.62x39?", "Mosin vs SVD", "Best sniper" or "best pistol" (hardest
    hitting that actually spawns, and the easiest of those to find). Real
    names (AKM, SKS, SVD, Glock, MP5) work as well as the game's (KA-M,
    SK 59/66, VSD, Mlock-91, SG5-K). Jamming, weapon condition and
    zeroing are in the reference.
  - With screen reading on, the coach reads the status icons (health,
    blood, water, energy, temperature, bleeding, broken bones, sickness)
    and road signs: offline, it tells you to bandage, drink, eat, get warm
    or splint, names each town as you pass its sign, and names the gun you
    pick up with its round, magazines and drop. On public servers
    that waits for the end of the life or the session, except look-ups
    from the built-in data, answered straight away like opening a map or
    the wiki: places ("where is Typobo?", "Cherno to NWAF", "nearest water
    to Turovo"), guns ("Mosin range", "where can I find an M4?", "Mosin vs
    SVD") and survival ("how do I treat cholera?", "how do I make a
    splint?"). Anything from your screen still waits on public servers:
    "where am I?" and "how far from here" (the road sign), "what gun is
    this?" (the gun in hand), and every tip about your survivor's state.

  All answered on your PC, no cloud needed. Places: Chernarus 97,
  Livonia 34, Sakhal 60, from the DayZ Wiki (CC BY-NC-SA), each checked
  against the game's own buildings; a few with no position or a wrong one
  on the wiki are left out (e.g. Gieraltów, Topolin and Sitnik on
  Livonia). Water pumps, medical, police, fire stations, military,
  lighthouses, crash and police-car spots, contaminated zones and spawns:
  Bohemia Interactive's server files (ADPL-SA). Guns: the wiki's weapon
  pages and ammunition table (DayZ 1.12 numbers), with spawns, magazines
  and attachments from the same server files; no pictures are bundled,
  each answer can point to the gun's wiki page. Both licences are
  non-commercial: see `src/profiles/dayz/README.md`.
- **Your usual.** Once three of your matches have a reading at a
  checkpoint, the coach compares you with yourself as well as with the
  curve: "At 10:00 you had 31 villagers; one Town Center that never stops
  has 36. Your usual is 28 villagers (your last 6 games with this
  civilisation)."
  It uses the real number from a checked match where there is one.
- **Town Center idle time (AoE IV).** From the villager counter at the top
  left, read every second once the coach has learned its digits on your PC
  (every few seconds from the cloud model until then). A villager takes 20
  seconds at one Town Center (19 to 23 for some civilisations), so when the
  counter goes longer than that without rising, the Town Center stood idle
  for the difference.
  - After the match, in Insights, the review and the Discord summary:
    "Town Center idle 1:40 in total, the longest 35 s at 6:10", with every
    stretch on a strip across the game.
  - Against the AI, once a villager is about 15 s overdue: "No new villager
    for 37 seconds. Keep the Town Center working." Said once per stretch.
  - **Not counted as idle:**
    - time at full population (200);
    - time housed. Only the time a villager was ready and waiting for space
      counts, as its own number ("Housed with a villager waiting: 25 s").
      That shows when the villager appears the moment you add a house;
    - stretches where villagers died (a loss hides a villager made);
    - gaps in the readings;
    - everything from 100 villagers on (players report the counter shows no
      more than 100, and most stop making villagers near there).

  Each change of the counter must be confirmed by the next reading, so one
  misread number makes neither a villager nor an idle Town Center. Gaps of
  a few seconds between villagers are not counted (up to 3 s at one reading
  a second, twice the interval when readings are slower). Researching Textiles or
  training a scout at the Town Center counts as idle, since the screen can't
  tell it apart (Wheelbarrow is researched at the Mill). A second Town Center makes the idle time read low, never high.
- **Villagers on each resource (AoE IV).** The small numbers beside food,
  wood, gold and stone (turn on the game's "Show Advanced Resource" UI
  option; mark them in Settings → Read numbers on this PC to read them every
  second).
  - A build order can hold the split it wants by a few times. Type it in, or
    take it from your last game the coach watched (what was read every 2
    minutes). Against the AI, at each time the coach says the biggest
    shortfall: "Build wants 6 on wood by 4:00, you have 3." After a game,
    Progress shows each time against what you had.
  - Gold for the Castle Age, in Feudal: from what your gold villagers
    actually gather (the gold count going up, left out while you spend), when
    the 600 gold will be there against the build's Castle time, and how many
    more on gold would make it: "Gold for Castle: 180 of 600 with 2 on gold,
    there around 11:40; the build ages up at 9:30. About 3 more on gold."
    Without a build, nobody on gold for a minute in Feudal is said once. 600
    is the usual Castle cost; a civilisation that ages up differently is not
    told apart.
- **Villager curves per civilisation (AoE IV).** From the training times
  in the game files: Order of the Dragon Gilded Villagers take 23 s (about
  2.6 a minute), French villagers 19 s, Viking villagers 22 s, the rest
  20 s. Golden Horde villagers take 37 s in the game files; until that is
  checked in real games their count is not judged, and the session says
  so. Water maps use the same curve, since boats come from the Dock and
  do not slow the Town Center.
- **Knows the opponent (AoE IV).** Their civilisation is read from the
  loading screen, and every civilisation's unique units, landmarks and
  bonuses are in the pack, including upcoming ones. When your screen shows
  their buildings or army, the coach works out what those buildings can make
  for that civilisation, and which of your units beat them (for your own
  civilisation). Ages are respected: a unit is expected only once they can
  have reached its age (Wynguard Footmen need the Imperial Age; English
  Men-at-Arms come in the Dark Age, other civs' in the Castle Age), answers are
  ones you can build at your age (with the better later one marked, e.g.
  "Arbalétriers from the Castle Age"), and their age-ups are announced with
  what becomes possible. Their age comes from the screen when it shows it,
  else a lower bound from what they have fielded, else yours (said as an
  assumption). Nothing in the fog of war is guessed.
- **Reads their plan (AoE IV).** Every civilisation has its usual plans
  for each age, from Dark to Imperial: openings, the timings to watch,
  their power spikes, and how to respond. When something you scouted
  matches one of those plans (a Council Hall and an Archery Range for
  English, say), the coach calls the likely plan with its timing, the
  response and the evidence ("Read: …, Feudal. <the response>. Seen:
  Council Hall, Archery Range."). A plan
  is called only once the screen supports it (a landmark counts most,
  then units, then buildings and cues like a tower at your gold or a
  second Town Center). Before that it gives what that civilisation
  usually does, marked as their usual plan rather than a read. It also
  gives your own civilisation's plan for your current age, and their
  next timing window.
- **You set how it looks, per game** (Settings → Screen reading, and the
  "Look every" control on the Coach screen, before and during capture,
  which also shows how long replies take and warns when they are slower
  than your pace). Look every 1–20 seconds (the defaults are 2.5 s for MW4 and FC, 3 s for AoE),
  how many looks run at once (auto keeps a short interval even when a
  reply takes longer), and the detail of each look (768 to 1600 pixels
  wide). Changes apply from the next look, even mid-game. With Sonnet 5.5
  or Haiku 5.5 you can turn thinking off for screen readings; once the
  opponent's civilisation is read, each look carries only this matchup's
  units and buildings. Settings shows the estimate and, after a few looks,
  the measured cost per look and per hour.
- **Learns from what it sees, across games.** Each game is filed under
  what it was (AoE: the opponent's civilisation, yours, the map; MW4: the
  map and mode; FC: the opponent and their formation), and the coach keeps
  what each side was seen doing:
  - AoE IV and II: their buildings and army in the order they first showed
    up on your screen, their age-ups, your own buildings (your build order,
    without what you start with), your army and your age-ups. Later it
    tells you their usual order and army mix against you, yours, and what
    went with wins and losses ("When they had Council Hall: you lost 2 of
    2"). Each civilisation's plans are linked to your games: the plans you
    met against them and the plans you played as your civilisation, by
    their landmarks or unique units ("Met in 3 of your last 5 games").
  - MW4: what killed you and from what range on each map, the enemy's
    killstreaks, and your kills and deaths with each weapon you held.
  - FC: how each opponent scored against you (crosses, cutbacks…), your
    defending on those goals, how you scored and how you lost the ball.
  When the next game of that kind starts it says what it learned ("Your
  last 3 games against English: …"), where live coaching is allowed;
  otherwise it waits for Insights. Settings → Learning, per game: learn
  on or off, recall at the start of a game on or off, how many games of
  that kind before it recalls anything, and forget what was learned. Ask "what do they usually build?" or
  "what's my usual build?". It keeps learning between sessions with
  "Remember my games" on. "First seen" means first on your screen, not
  when it was made.
- **Talks with you.**
  - Natural neural voices run on your PC: Jenny (British, fast on any PC),
    or Kokoro's 9 American and British voices (best quality, needs a
    quicker CPU).
  - Ask anything: "What should I do here?", "Where am I dying most?", "How
    many villagers should I have at ten minutes?". It answers out loud. Two
    ways (Settings → Voice input):
    - **Talk key** (F8 by default): hold it while you ask and let go, or tap
      it, ask, and tap it again. A rising tone means it is listening, a
      falling tone that it is thinking. Bind it to any key in Settings →
      Keyboard: an F-key, a letter, Caps Lock, a numpad or media key, alone
      or with Ctrl, Alt or Shift. A key on its own that the game also uses
      stops reaching the game while Sightline runs (the setting says so).
      Mouse buttons need a low-level input hook that anti-cheat can flag,
      so map a side button to a spare key (F13–F24) in your mouse software
      and bind that.
    - **Always listening**: the microphone stays open and it hears you
      whenever you speak. By default only speech that starts with "Coach"
      is a question ("Coach, what beats knights?"; just "Coach" and it waits
      a few seconds for the question), so talk to your team is not. It
      pauses while it is talking itself, and the top-bar button pauses it.
      Best with a headset.
  - Speech recognition runs on your PC: Moonshine tiny (108 MB, fast) or
    Moonshine base (251 MB, more accurate), with the Silero voice detector,
    which keeps game sound and music out before anything is transcribed.

    *Measured on 45 recorded questions: tiny 44 right, base 45. The voice
    detector found no speech in synthetic game sound.*
  - If something is wrong (voice input off, no microphone, the speech model
    not downloaded), it says so, out loud when you are not mid-match.
  - During capture, Claude sees your screen with the question.
  - Common questions are answered on your PC from the recorded data.
- **Decisions.** Press your mark key mid-game. After the match Claude looks
  at that exact screen, plus what you said about it, and tells you:
  - what was happening;
  - whether the decision was sound;
  - what to try next time.
- **Plays fair.** A [policy registry](POLICY_REGISTRY.md) decides when the
  coach may speak:
  - live tips only where no other players are affected;
  - post-match review in every online mode;
  - VALORANT: post-match only, always;
  - tournament switch: all output off.
- **Memory you control** (opt-in):
  - match records, patterns and notes are encrypted on your PC;
  - patterns fade over time;
  - you can mark any pattern wrong or delete it, export everything, or
    forget everything.
  - Frames, video and audio are never stored. Marked moments stay in memory
    for the session only.

## Anti-cheat

Sightline is designed to look like OBS or Discord to anti-cheat:
- it is a separate program using the OS's window-capture API;
- standard global hotkeys;
- no injection, no overlay, no input, no driver, no admin rights.

Nobody can promise a game will never object, and Sightline never tries to
hide. Details, and per-game notes for RICOCHET (MW4) and AoE IV, are in
[docs/ANTI_CHEAT.md](docs/ANTI_CHEAT.md).

## Cost

Your Anthropic account pays for cloud vision, answers, reviews, research and
knowledge building. **Usage & cost** (in the side bar) shows:
- what you have spent this session, today, in the last 7 days, this month
  (with a projection to the month's end) and in all;
- a 30-day chart by feature, and where the month went by feature, model and
  game, with token counts;
- what playing each game costs per look, per hour and per typical match, at
  your settings, with each model;
- what an answer, a review, a research run and a knowledge build cost,
  before you run them;
- the session cap and a monthly budget (warn from 80%, optionally stop);
- the prices used and the date they were checked.

How it is counted: every reply carries its exact token counts (input, cache
reads and writes, output with thinking, web searches). The app multiplies
them by the list price of the model that actually served the reply. If a
request falls back to another model, that model's price is used. Haiku's
higher rate above 100K-token prompts and $10 per 1,000 web searches are
included. Only the numbers are kept, on this computer, for 400 days.

Taxes, credits and discounts are not included. The Console's bill is the
final word.

**Only when I ask: nothing spent while you don't ask.** Pick "Only when
I ask" in "Look every" (Coach screen) or Settings → Screen reading, the
default for DayZ. Capture keeps running and always-listening voice keeps
working, both on your PC at no cost, but no look goes to the cloud until
you ask something about your screen ("Coach, where am I?", "what gun is
this?"). Then it takes one look (about half a cent with Haiku for the
look; the app shows the figure) and answers. Questions it can answer from
what it knows (places, routes, guns, survival, your stats) cost nothing,
and open questions go to Claude only when you ask them. The trade-off:
live tips and commentary that need a steady view (bleeding, road signs as
you pass them, fights) stop while it is on; pick a look every few seconds
offline if you want those.

**Smart reading (on by default) cuts screen reading by about 75–85%.** Every
look is read by Haiku 5.5 (the fastest, cheapest model, no thinking). The
model you chose reads the same frame only when it needs its care:
- fights, deaths and killcams (their details);
- enemy units and buildings, the opponent's civilisation, the map and mode,
  a killer's spot and weapon (names that must match exactly; a name it
  already read the same is not sent again);
- result banners, menus and loading screens not seen before;
- one look in 25, as a check.

Where both read a frame, their numbers are compared (Settings → Screen
reading shows how often they agreed). If Haiku disagrees on more than one in
five, every look goes to your chosen model for the rest of the session, and
the app says so. Other savings: a reading leaves out the screen's description
unless the screen is new; answers and reviews keep their reference in the
1-hour cache, so a second question within the hour reads it at a tenth of
the price.

| Game (default look), Smart reading on | Opus 5.5 for detail | Sonnet 5.5 for detail |
| --- | --- | --- |
| Modern Warfare 4, per hour | $4.60–6.00 | $2.80–3.25 |
| Modern Warfare 4, 10-minute match | $0.80–1.05 | $0.49–0.56 |
| Age of Empires IV, per hour | $4.25–5.45 | $2.75–3.10 |
| Age of Empires IV, 30-minute game | $2.20–2.80 | $1.40–1.60 |
| EA SPORTS FC, per hour | $3.85–5.25 | $2.30–2.70 |
| Counter-Strike 2, per hour | $4.60–6.00 | $2.80–3.25 |

These assume one look in five also goes to the chosen model; the Settings
page shows this session's real share and measured cost.

Without Smart reading, at the packs' default settings, at list prices, from
no thinking to a little (still screens are skipped, so real play usually
costs less):

| Game (default look) | Opus 5.5 | Sonnet 5.5 | Haiku 5.5 |
| --- | --- | --- | --- |
| Modern Warfare 4 (2.5 s), per hour | $20–27 | $11–13 | $0.56–0.67 |
| Modern Warfare 4, 10-minute match | $3.40–4.60 | $1.89–2.25 | $0.09–0.11 |
| Age of Empires IV (3 s), per hour | $18–24 | $11–13 | $0.55–0.64 |
| Age of Empires IV, 30-minute game | $9.30–12.30 | $5.55–6.45 | $0.28–0.32 |
| EA SPORTS FC (2.5 s), per hour | $17–24 | $9–11 | $0.46–0.57 |
| Counter-Strike 2 (2.5 s), per hour | $20–27 | $11–13 | $0.56–0.67 |
| Counter-Strike 2, 40-minute match | $13.50–18.30 | $7.50–8.95 | $0.38–0.45 |

The FC radar and Counter-Strike 2's Game State Integration cost nothing:
both are read on this computer.

Each look writes about 350 tokens, so output is most of the cost on Opus and
Sonnet. After 20 looks of a game with a model, the app shows what those
looks actually cost instead of the estimate.

Other jobs:

| Job | Opus 5.5 | Sonnet 5.5 |
| --- | --- | --- |
| Answer | $0.03–0.16 | $0.01–0.08 |
| Review | $0.11–0.22 | $0.06–0.11 |
| Research | $0.17–0.72 | $0.10–0.42 |
| Knowledge build | $1.50–4.40 | $0.85–2.40 |

On Haiku, an answer costs under a cent. Research and knowledge building need
Opus or Sonnet.

The per-session cap (default $2) stops all calls when it is reached. On Opus,
Modern Warfare 4 reaches it in about 5 minutes. Raise it on the Usage & cost
page (up to $20), or pick Sonnet or Haiku for long sessions. Known menus cost
nothing after the first time.

## Layout

```
coach/
  electron/        main process: consent, network lock, encrypted storage, global keys,
                   cloud (key, Claude calls, knowledge builder), models (download/verify),
                   local speech recognition and neural voices (worker threads)
  shared/          bridge contract, IPC channels, cloud and voice types
  src/core/        engine: observations, visible-state fusion, frame health, analyses, evidence,
                   pattern memory, policy, planner, Q&A, vision contract/sampler/screens, knowledge base,
                   fight factors, benchmarks, the coach's review; map/: the map stitched from the
                   minimap, pins on it, the official overhead map and placing on it, what the map
                   views draw
  src/policy/      registry.json (publisher-policy records)
  src/profiles/    game packs (JSON, validated at load)
  src/worker/      analysis worker (frame queue, screen memory, vision relay, snapshots)
  src/capture/     screen, simulation and replay sources
  src/speech/      speech queue with neural or system voice; talk-key gesture; recorder;
                   always-listening voice detection
  src/ui/          React UI
  build/           installer icon
  test/            node:test suites
  docs/            architecture, privacy, anti-cheat, pack authoring, QA guide
```

## Read next

- [docs/ANTI_CHEAT.md](docs/ANTI_CHEAT.md): what the app does and never does
- [POLICY_REGISTRY.md](POLICY_REGISTRY.md): what the coach may do per game and mode, with sources
- [docs/QA.md](docs/QA.md): the manual QA guide
- [TODO.md](TODO.md): what is verified and what is not
- [plan.md](plan.md): the architecture and design
- [docs/PRIVACY_AND_INTEGRITY.md](docs/PRIVACY_AND_INTEGRITY.md)
