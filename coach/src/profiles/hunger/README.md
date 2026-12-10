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

Not bundled: the fan sites' interactive maps, loot databases and map images. Their data is mined from the game files and none carries a reuse licence (for example the HUNGER Helper repository has no licence), and the map images are Good Fun Corporation's. So the app ships no map pictures and no place positions: the player can fetch place positions and a map picture for their own use (below), or add a screenshot of the in-game map.

## Place positions (hungermap.wiki, fetched by the player)

Routes, loot runs, "where is …" and quest highlights need where things are on each map. The app does not ship that data. On the Map tab, "Get place positions" downloads one map's public data file from hungermap.wiki (a fan atlas built from the game's data) when the player presses it, keeps it in the player's data folder, and "Delete place positions" removes it. Only the three fixed map files can be fetched, from that site only (a redirect elsewhere is not followed). What the app keeps from each file: named places, balloon spots, quest objectives (with the game's quest ids), bosses, locked doors, dungeon entrances, traps, gathering nodes, containers and player spawns, as fractions of the map square, plus the map's width in metres from the file's world-to-picture transform. Sites that block automated readers (HUNGER ATLAS, game8) are not used.

The positions are drawn on the map picture from the same site (lined up exactly, below), on the player's own screenshot once it is lined up (two named places clicked on it), or on a plain map drawn from the positions alone. Routes go round the players and shots the player reported, bosses, traps and busy places; they are rough guides on a grid, not the game's paths.

## Map pictures and the range finder

No map picture is built in. Three ways to get one:

- **Get the map picture** (Map tab: on the plain map, in the empty state as "Get the map for …", or Setup): downloads that map's tiles from hungermap.wiki when the player presses it (zoom 3 of the site's map: 64 WebP tiles of 256 pixels, about 1.5 MB, four at a time, from that site only, each checked to be an image, all of them or none), puts them together in the window as one 2048-pixel PNG and keeps it in the player's data folder; "Remove picture" deletes it. The site builds its maps from the game's own map art, which is Good Fun Corporation's; the Map tab says so under the picture and links to the site. The tiles cover the same square as the place positions (checked by drawing all 25 named places of Sombre Forest over the stitched picture: each sits on its building or label), so the picture is lined up exactly, needs no clicking, and its scale comes from the place positions. Pins and your position made on it are kept on the atlas, so they stay put if the picture is removed or replaced.
- **A screenshot of the in-game map** (Steam: F12 with the map open), imported and lined up by clicking two named places, or **the screen** for the session only (captured frames are never written to disk).
- Good Fun Corporation's **press kit** (bit.ly/HUNGERpresskit, as listed by fan guides), opened from the Map tab, to save an image by hand.

On a screenshot without place positions, map sizes are not published, so the range finder's scale is set by the player per map (two points and their distance, or the width); weapon ranges are the community figures in `arsenal.json`.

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
