# HUNGER pack data

Reference data for HUNGER (Good Fun Corporation; Early Access since 3 December 2026), read 2026-12-09 at Early Access launch plus Hotfix 1. Every fact in these files carries the indexes of its sources (the `sources` array in each file).

- `world.json`: the three launch maps (Sarlat Farm, Jacques Bridge, Sombre Forest) with named places and balloon extraction points, extraction rules, the Chateau, traders, quests, enemies and bosses, weather and rotation.
- `arsenal.json`: weapons (firearms and melee), ammunition, armour, how combat works.
- `items.json`: items (medicine, food, armour plates, tongs, keys, bags, Lockboxes, materials), inventory and death rules, crafting stations and recipes, money, progression, rarity.
- `rules.json`: the policy findings (anti-cheat, EULA), mechanics, controls, tips, glossary, roadmap.
- `quests.json`: 99 quests and their givers (steps, items needed, places, rewards, tips), read 2026-12-10 from Hunger Codex (a fan wiki whose data comes from game build EA-1.0-51749). Facts restated in our own words.
- `catalogue.json`: the item catalogue (what each item looks like, where it comes from, what it is worth, which quests and recipes use it), from the same wiki's item, container and profession pages.

## How it was gathered, and its limits

Web research on 2026-12-09: the Steam store page and news, the studio's Missives, the Steam EULA (read directly), fan guides, wikis and reviews. Map names and many numbers come from fan sites in the first week of Early Access; where sources disagree the files say so, and low-confidence facts are marked in their sources. Names, numbers and maps can change with patches.

Built into the app: every map picture (the three maps and the fifteen levels under them) and the three maps' place positions, from hungermap.wiki, a fan atlas built from the game's own data and map art. `scripts/build-hunger-maps.py` (`npm run maps`) makes them into `build-assets/hunger-maps/`, which the app build packs in. That folder is not in the repository: the map art is Good Fun Corporation's, the repository is public, and neither the art nor the site's data carries a reuse licence (nor does the HUNGER Helper repository). Not used: the fan sites' interactive maps and loot databases.

## Place positions (hungermap.wiki)

Routes, loot runs, "where is …" and quest highlights need where things are on each map. The three maps' public data files from hungermap.wiki (a fan atlas built from the game's data) are built into the app, dated when the app was built. "Refresh" (Map tab, Setup) downloads one map's file again when the player presses it, for a newer copy after a game update, and keeps it in the player's data folder; the newer of the two is used, and "Back to the built-in place positions" deletes the fetched copies. In an app built without the maps, "Get place positions" downloads them the same way. Only the three fixed map files can be fetched, from that site only (a redirect elsewhere is not followed). What the app keeps from each file: named places, balloon spots, quest objectives (with the game's quest ids), bosses, locked doors, dungeon entrances, traps, gathering nodes, containers and player spawns, as fractions of the map square, plus the map's width in metres from the file's world-to-picture transform. Sites that block automated readers (HUNGER ATLAS, game8) are not used.

The positions are drawn on the map picture from the same site (lined up exactly, below), on the player's own screenshot once it is lined up (two named places clicked on it), or on a plain map drawn from the positions alone. Routes go round the players and shots the player reported, bosses, traps and busy places; they are rough guides on a grid, not the game's paths.

## Map pictures and the range finder

Every map's picture is built in (above): the game's own map art as hungermap.wiki shows it, put together from the site's zoom-3 tiles when the app is built (2048 pixels square for a surface map, 2048 by 1024 for a level; WebP, about 15 MB for all 18). It covers the same square as the place positions, so places sit on it exactly with nothing to download or click, and the Map tab credits Good Fun Corporation and the site under it. A level's picture fills the map box (the box takes the picture's shape). Other ways to get a picture:

- **Update from hungermap.wiki** (Setup), for a newer picture after a game update, or **Get the map picture** in an app built without the maps (on the plain map, in the empty state as "Get the map for …", or Setup): downloads that map's tiles from hungermap.wiki when the player presses it (zoom 3 of the site's map: the 64 WebP tiles of 256 pixels for a surface map, the 32 that hold the picture for a level, four at a time, from that site only, each checked to be an image, all of them or none), puts them together in the window as one WebP picture (2048 pixels square for a surface map, about 1.5 MB kept; 2048 by 1024 for a level, about 0.7 MB) and keeps it in the player's data folder; "Back to the built-in map" deletes it ("Remove picture" in an app built without the maps). A picture downloaded before the app was built is the same map art, so the built-in one takes its place and the download is deleted; one downloaded after (an update) is kept. A screenshot of the player's own is kept until they go back to the built-in map. **Get every map** (Setup, or the link in the empty state) fetches every map still missing in one go, a quarter of a second apart: the three surface maps with their place positions and the fifteen levels, about 15 MB in all. A map that already has a picture (a screenshot, say) only gets its place positions, so nothing the player made is replaced; if a map cannot be had, the rest are still fetched and pressing it again tries the missing ones. The site builds its maps from the game's own map art, which is Good Fun Corporation's; the Map tab says so under the picture and links to the site. The tiles cover the same square as the place positions (checked by drawing all 25 named places of Sombre Forest over the stitched picture: each sits on its building or label), so the picture is lined up exactly, needs no clicking, and its scale comes from the place positions. Pins and your position made on it are kept on the atlas, so they stay put if the picture is removed or replaced.
- **A screenshot of the in-game map** (Steam: F12 with the map open), imported and lined up by clicking two named places, or **the screen** for the session only (captured frames are never written to disk).
- Good Fun Corporation's **press kit** (bit.ly/HUNGERpresskit, as listed by fan guides), opened from the Map tab, to save an image by hand.

**Levels.** Each surface map has its underground levels under it, as the site lists them: The Undercroft I–IV under Sarlat Farm, Jacques Folly I–IV under Jacques Bridge, The Pit I–IV and the three cave locations under Sombre Forest. They are picked from the row under the map names, or from a dungeon's panel ("The levels below"). The site publishes no place positions or scale for levels, so a level has no routes or layers, and distances on it need the scale set by hand (Setup: two points and their distance, or the width). Checked on all fifteen: the 32 tiles hold the whole picture (the rows above and below are blank on every level) and nothing is cut off at the edges.

**To scale.** A scale bar sits at the bottom left whenever the scale is known. On a surface map it comes from the width in the place-position file: Sarlat Farm 1000 m, Jacques Bridge 1132 m and Sombre Forest 1350 m across, from the game's own world-to-map numbers as the site publishes them, not paced out in game (QA 24.20). On a screenshot it comes from the line-up or the width the player sets; without place positions, map sizes are not published, so the range finder's scale is set by the player per map (two points and their distance, or the width); weapon ranges are the community figures in `arsenal.json`.

**Using the map.** Drag to move; the wheel, the + and − keys or a double-click to zoom; 0 for the whole map; the arrow keys to pan. Hovering shows where the pointer is ("About 120 m north-west of Black Wood Mill · about 450 m from you"). A click anywhere opens **What's here**: the nearest named place, how far it is from you, and Take me there or Safest way there (a route drawn to that spot; during an expedition only when live help is on), I'm here, Range to it, or Pin here. **Find a place** (above the map) jumps to a place, dungeon, boss or balloon by name.

## Your markers

Pins are the player's own marks on any map or level (Pins tab, What's here → Pin here, or said: "chest in the barn"). Besides the fourteen kinds (loot, chest, key, boss, extract, danger, players seen and so on), the player can make **marker types of their own**: a name, a symbol (a letter, a sign or an emoji, one or two characters) and a colour, up to 60. Every marker can be edited (name, note, kind or type), moved (Move, then a click where it goes), shown or hidden by its kind or type, and removed; changing a type's symbol or colour changes all its markers; deleting a type keeps its markers, as notes. Markers and types are kept in the player's data folder (the pins file) and stay until removed (sightings of players, shots and danger fade after 90 minutes, as before). **Share with squad** copies a code with the map's pins and the marker types they use; pasting it on another PC adds both (a code from an older version still reads).

**Save image** (the Map tab's tools) saves the map as it shows (the zoom, the drawing, the markers, you, the scale bar) as a PNG where the player chooses, with a strip under it giving the map, the day and the map art's credit, to share with a squad. It is a picture of the app's own window, taken by Electron; the game's screen is never in it.

## Expedition log

Each raid is logged when it ends: when the player says "I extracted" or "I died" (with where, if they like: "I died at Basin Bridge Redoubt", "we got out at the balloon by Gunline Fort"), or presses **Got out** or **Died** (the Map tab's Plan tab, or the Quests tab). The log keeps the map, when it ended, how long it lasted (when the raid timer was running), the haul as it was (brought out or lost), the quests ticked during it or straight after it (handed in at the Chateau), the party size, where it ended and a note. Where comes from the place said, else from where the player last put themselves on the map in that raid; **Mark where it ended** sets or moves it with a click, on a level too. Nothing is read from the game for it, and saying "I died" also stops the raid timer.

The **Progress** tab shows the log: expeditions logged, how often the player gets out, items brought out per raid and lost per death, the average raid, the last ten against the ten before, each map's numbers and the place deaths happen most ("You die most near Basin Bridge Redoubt: 3 of your 5 deaths on Sombre Forest", only when a place comes up twice or more), and every expedition with its haul, quests, minutes and note (add or change a note, change the result, remove one, or clear the log). The Map tab's Layers tab draws where raids ended: a soft patch for each, deeper where several overlap, with a cross for a death and an arrow for getting out; click one for that raid. Asked out loud: "how am I doing?", "where do I die most?", "where did I die?", "how did my last raid go?".

The log follows **Remember my games** (Settings → Memory), like the match history: on, it is kept in the player's data folder, encrypted where the system allows; off (the default), it lasts until the app closes, and the Progress tab says so. "Forget" deletes it with the rest of the game's data.

## Policy

HUNGER uses kernel-level Easy Anti-Cheat. Its EULA (Steam, version 4) says players will not "combine, integrate or align, any third-party software, components or add-on features with the Software, in any manner whatsoever" (4.2.5), and its Code of Conduct counts "the use of any program, script, macro, or client-side hack" as cheating (18.1). Sightline never touches the game (screen pixels only, no memory reading, input or overlay), but live tips during an expedition could still be read as an advantage from a program, so the policy entry `hunger/online` holds them: screen reading is for review after each expedition, and look-ups wait while capturing. See POLICY_REGISTRY.md.

Live help during expeditions is a setting the player chooses (Coach settings: "Live help during expeditions"), off by default. Off, while capturing during an expedition: answers to questions wait for the end of the expedition, with their cards and map drawings, and so does anything read from the screen (position from the in-game map, the quest tracker, a pick-up prompt). What the player tells the app (stash counts, quests done, where they are, balloons up, places looted) is recorded at once, and their own picture, pins and layers stay on screen. Out of an expedition (menus, the Chateau, after extracting or dying), answers come at once.

## Official sources

- [HUNGER on Steam (store page, app 1752080) — seen via search snippets only](https://store.steampowered.com/app/1752080)
- [GOOD FUN CORP Launches HUNGER into Early Access on Steam (press release) — seen via search snippets only](https://www.gamespress.com/GOOD-FUN-CORP-Launches-HUNGER-into-Early-Access-on-Steam)
- [HUNGER - Missive XIII - Extraction + Development Update (Steam News) — seen via search snippets and fan relays](https://store.steampowered.com/news/app/1752080/view/521987679886245897)
- [HUNGER - Hotfix 1 Deployed (Steam News) — seen via search snippets only](https://store.steampowered.com/news/app/1752080/view/678516939583129258)
- [HUNGER - Missive XXIII (Steam News, open beta changelog) — seen via search snippets only](https://store.steampowered.com/news/app/1752080/view/678516304865396091)
- [HUNGER on Steam (store page)](https://store.steampowered.com/app/1752080/HUNGER/)
- [HUNGER - Missive VII - Stamina and Energy (Steam News)](https://store.steampowered.com/news/app/1752080/view/515234183000359014)
- [HUNGER - Missive X - The Stash + Development Update (Steam News)](https://store.steampowered.com/news/app/1752080/view/526488194423718482)
- [Hunger EULA (Steam, version 4) - text not retrieved](https://store.steampowered.com/eula/1752080_eula_0)
- [HUNGER Tech Test 3 - 29th June - Patch Notes](https://store.steampowered.com/news/app/1752080/view/687509549434798576)
- [Missive XXIV - Early Access is now LIVE!](https://store.steampowered.com/news/app/1752080/view/678516304865397741)
- [Missive XXI - Pricing, Editions, and Cosmetic Schemas](https://store.steampowered.com/news/app/1752080/view/678516304865394742)
- [HUNGER - First Helpings (Steam DLC)](https://store.steampowered.com/app/5430490/HUNGER_First_Helpings/)
- [HUNGER Creator Program (Keymailer)](https://www.keymailer.co/goodfuncorp/HUNGERcreatorprogram)
- [Privacy Policy - HUNGER - Good Fun Corporation](https://playhunger.com/privacy-policy/)
- [Developing Server Rules (Discord)](https://discord.com/community/developing-server-rules)

Plus 153 guides, wikis, reviews and forum posts listed in the files.
