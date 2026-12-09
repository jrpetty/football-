# HUNGER pack data

Reference data for HUNGER (Good Fun Corporation; Early Access since 3 December 2026), read 2026-12-09 at Early Access launch plus Hotfix 1. Every fact in these files carries the indexes of its sources (the `sources` array in each file).

- `world.json`: the three launch maps (Sarlat Farm, Jacques Bridge, Sombre Forest) with named places and balloon extraction points, extraction rules, the Chateau, traders, quests, enemies and bosses, weather and rotation.
- `arsenal.json`: weapons (firearms and melee), ammunition, armour, how combat works.
- `items.json`: items (medicine, food, armour plates, tongs, keys, bags, Lockboxes, materials), inventory and death rules, crafting stations and recipes, money, progression, rarity.
- `rules.json`: the policy findings (anti-cheat, EULA), mechanics, controls, tips, glossary, roadmap.

## How it was gathered, and its limits

Web research on 2026-12-09: the Steam store page and news, the studio's Missives, the Steam EULA (read directly), fan guides, wikis and reviews. Map names and many numbers come from fan sites in the first week of Early Access; where sources disagree the files say so, and low-confidence facts are marked in their sources. Names, numbers and maps can change with patches.

Not used: the fan sites' interactive maps, loot databases and map images. Their data is mined from the game files and none carries a reuse licence (for example the HUNGER Helper repository has no licence), and the map images are Good Fun Corporation's. So the app has no built-in map pictures: the player adds a screenshot of the in-game map and pins their own spots on it.

## Map pictures and the range finder

No map picture is built in. The player imports a screenshot of the in-game map (or takes the screen for the session), and can open Good Fun Corporation's press kit (bit.ly/HUNGERpresskit, as listed by fan guides) from the Map tab to save an image. Map sizes are not published, so the range finder's scale is set by the player per map (two points and their distance, or the width); weapon ranges are the community figures in `arsenal.json`.

## Policy

HUNGER uses kernel-level Easy Anti-Cheat. Its EULA (Steam, version 4) says players will not "combine, integrate or align, any third-party software, components or add-on features with the Software, in any manner whatsoever" (4.2.5), and its Code of Conduct counts "the use of any program, script, macro, or client-side hack" as cheating (18.1). Sightline never touches the game (screen pixels only, no memory reading, input or overlay), but live tips during an expedition could still be read as an advantage from a program, so the policy entry `hunger/online` holds them: screen reading is for review after each expedition, and look-ups wait while capturing. See POLICY_REGISTRY.md.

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
