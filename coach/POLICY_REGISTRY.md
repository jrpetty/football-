# Policy registry

The registry decides **when the coach may say anything** in a given game and
mode. Screen capture working is never treated as permission.

- Source of truth: [`src/policy/registry.json`](src/policy/registry.json),
  validated at load (`src/core/policy/registry.ts`).
- It is shown in the app under **Policy & privacy**.

> This is a maintained record, not legal advice. **Every entry below must be
> reviewed by a person before release.** The build environment could not
> fetch some publisher pages directly, and several entries are Sightline's
> own conservative judgement rather than publisher statements.

## Statuses

| Status | During play | Round breaks | After the match |
| --- | --- | --- | --- |
| `approved_for_scope` | only if `scope` includes `live` | only if `scope` includes `round_break` | only if `scope` includes `post_match` |
| `noncompetitive_only` | yes, **only** in a mode declared offline, single-player and non-competitive | same | yes |
| `post_match_only` | no | no | yes |
| `needs_publisher_review` | no | no | yes |
| `disabled` | no | no | no |

A status only sets the ceiling. Within it, the player's coaching mode applies:
Competitive-safe never gives live tips, and Training is the only mode that
can. The governor (`src/core/policy/governor.ts`) then decides each message
on four further checks:
- **category:** descriptive, reflective, post-event, training or live
  tactical;
- **delivery window:** during play, round break, post-match or idle;
- **evidence grade and confidence;**
- **pacing:** cooldown, repetition and the per-minute cap.

## Fail-closed rules

1. **Unknown game or mode → `needs_publisher_review`.** The coach gives a
   post-match review only. The one exception is a mode the player declares
   offline and single-player, which matches the `default/offline-single-player`
   rule below.
2. **Stale review → `needs_publisher_review`.** A review counts as stale when
   `reviewedAt` is older than `reviewMaxAgeDays` (180).
3. **Tournament switch on → `disabled`** for every game. Event rules can be
   stricter than publisher rules.
4. **"Not sure" which mode → treated as competitive.**
5. **Precedence:** the exact mode of the game, then an offline single-player
   class rule for that game, then the game's `*` entry, then the cross-game
   offline single-player rule.

6. **Look-ups during play (`lookupsDuringPlay`).** An entry may name kinds
   of look-up the player can ask for during play even where coaching waits.
   Kinds: `places` (where a town is, the way between two, the nearest
   water to a named place), `guns` (look, round, magazines, range, where it
   spawns, comparisons) and `survival` (the pack's mechanics reference),
   all answered from the app's built-in data. Nothing read off the screen
   goes into them; answers built from the last road sign read ("where am
   I", "how far from here") or the gun in hand ("what gun is this") still
   wait. Every allowance states its rationale, who decided
   and when, and is shown on Policy & privacy. The tournament switch, a stale
   review or a disabled entry remove it.

These rules have tests in `test/policy.test.ts`, including an exhaustive
1,000-case matrix asserting that nothing is ever delivered outside the policy
scope or the chosen mode.

## Entries (reviewed 2026-10-27)

| Entry | Status | Basis | Source and verification | Still needs |
| --- | --- | --- | --- | --- |
| `valorant/all` (every mode, including the practice range) | `post_match_only` | Publisher | Riot's third-party application policy (support.riotgames.com). It lists as unacceptable apps that "draw conclusions for you during gameplay". **Seen as a search excerpt; the page could not be fetched directly.** | A person to confirm the current wording. **No live tactical coaching for VALORANT in any mode.** |
| `league-of-legends/all` | `post_match_only` | Publisher | The same Riot list on the League support pages. **Search excerpt.** | Human confirmation. No pack ships for this title; the generic pack would run post-match only. |
| `ea-fc/offline-vs-cpu` (Kick-Off vs CPU, House Rules, offline Tournaments, Manager and Player Career, Practice Arena) | `noncompetitive_only` | **Internal** | No EA statement found. This is Sightline's judgement that tips in offline play against the CPU, outside Ultimate Team, cannot disadvantage another player. | Product/legal sign-off; ideally EA's view. |
| `ea-fc/all-other-modes` (Ultimate Team including Squad Battles, Drafts and Live Events vs AI, Rivals/Champions, Rush, Seasons, Co-Op, Clubs, The Grounds, friendlies) | `needs_publisher_review` | Publisher (absence) | EA's rules prohibit "specialized software" giving an unfair advantage; the 2022 PC user agreement describes prohibited programs as ones that "intercept or collect information from the game"; FC Pro 27 rules ban third-party "helper" applications. No statement on screen-only coaching tools was found. Ultimate Team modes against the AI earn rewards, and Squad Battles is ranked. **Search excerpts.** | EA's position. Until then, post-match only. |
| `cs2/offline-practice` (Practice with bots, Workshop maps, your own server with bots only) | `noncompetitive_only` | **Internal** | No Valve statement on coaching tools found. Sightline's judgement: tips on a local server with bots alone cannot disadvantage another player. | Product/legal sign-off. |
| `cs2/all-other-modes` (Premier, Competitive, Wingman, Rush, Casual, Deathmatch, Arms Race, Retakes, community servers, FACEIT) | `needs_publisher_review` | Publisher (absence) | VAC bans software that modifies or reads the game; the Steam Subscriber Agreement covers unauthorised third-party software; Valve added light in-game map guides to Competitive in March 2026 but not to Premier. Game State Integration is Valve's own feature and sends only the player's own state while playing. Tournament rules forbid outside help during matches. **Search excerpts.** | Valve's position. Until then, post-match only. |
| `aoe2-de/offline-vs-ai` (campaign, skirmish vs AI) | `noncompetitive_only` | **Internal** | No Microsoft/World's Edge statement found. Sightline's judgement. | Product/legal sign-off. |
| `dayz/offline` (Community Offline Mode, private server on your own) | `noncompetitive_only` | **Internal** | No Bohemia statement found. Sightline's judgement: no other players are affected. | Product/legal sign-off. |
| `dayz/online` (official and community public servers) | `needs_publisher_review` | Publisher (absence) | Bohemia's server hosting rules bar hosts from adding third-party tools; its content usage rules allow original tools that do not use its IP. No statement on player-side coaching or map tools was found. **Search excerpts.** | Bohemia's position. Until then, review after each life or the session. Community servers set their own rules. **Look-ups** from the built-in data (places, guns, survival) are answered during play when asked (the player's decision, 2026-11-14; not Bohemia approval). **Map marks** (sightings, base, stash, car…) are the player's own notes from what they say or click, like marking a paper map: nothing read off the screen, no other player's position inferred, nothing said unprompted (a recent sighting is mentioned only inside an answer the player asked for). **Server restart warnings** are an alarm clock the player sets (their server's schedule), said at 15, 5 and 1 minutes; nothing read from the game. |
| `hunger/online` (all expeditions; online only at launch) | `needs_publisher_review` | Publisher (EULA, read directly) | EULA 4.2.5: players may not "combine, integrate or align, any third-party software, components or add-on features with the Software, in any manner whatsoever"; Code of Conduct 18.1 lists "the use of any program, script, macro, or client-side hack" as cheating. Kernel-level Easy Anti-Cheat. No offline, private or practice mode. | Good Fun Corporation's position on screen-only companions. Until then: screen reading is for review after each expedition only; no live tips; look-ups wait while capturing (answered at once when not capturing, like a wiki). **Raid timer** and **raid notes** are the player's own clock and notes (said, never read from the game). **Pins** are the player's own marks on the map. **Live help during expeditions** (Coach settings) is the player's decision, off by default: off, while capturing during an expedition, answers with their cards and map drawings wait for the end, and so does anything read from the screen (position from the in-game map, the quest tracker, a pick-up prompt); what the player says is recorded at once. Map pictures and place positions from hungermap.wiki are built into the app (a fan atlas of the game's own data and map art, credited on the Map tab; not kept in this public repository); the site is contacted only when the player asks for an update. |
| `aoe2-de/all-other-modes` (ranked 1v1, ranked team, unranked lobbies) | `needs_publisher_review` | Publisher (absence) | World's Edge works with Capture Age, a spectator tool. No statement on player-side coaching tools was found. **Search excerpt.** | World's Edge's position. Until then, post-match only. |
| `cod-mw4/offline` (Campaign; private match vs bots only) | `noncompetitive_only` | **Internal** | No Activision statement found. Sightline's judgement: tips in the campaign or against bots alone cannot disadvantage another player. | Product/legal sign-off. |
| `cod-mw4/online` (Multiplayer, Ranked Play, DMZ, Warzone) | `needs_publisher_review` | Publisher (absence) | Activision's Security and Enforcement Policy targets attempts to manipulate the game, to "reveal information that should not be known", or to automate actions. An older title policy also bans "unauthorized third-party software to gain an unfair advantage". **Search excerpts; the full current text was not retrieved.** | Activision's position on screen-only coaching. Until then, post-match only. |
| `aoe4/offline-vs-ai` (Campaign / Historical Battles, Art of War, The Crucible, skirmish vs AI) | `noncompetitive_only` | **Internal** | No Microsoft/World's Edge statement found. Sightline's judgement. | Product/legal sign-off. |
| `aoe4/all-other-modes` (Ranked 1v1/team, Quick Match, lobbies) | `needs_publisher_review` | Publisher (absence) | The Xbox Community Standards and the Microsoft Services Agreement prohibit cheating and tampering software. No statement on coaching tools was found. **Search excerpts.** | World's Edge's position. Until then, post-match only. |
| `synthetic-arena/practice` | `approved_for_scope` (live, round break, post-match) | Internal | A fictional game; Sightline is its "publisher". | None. It exists to demonstrate live tips. |
| `synthetic-arena/ranked` | `approved_for_scope` (round break, post-match) | Internal | Fictional. | None. It demonstrates a competitive scope. |
| `synthetic-arena/casual` | `needs_publisher_review` | Internal | Fictional. | None. It demonstrates fail-closed behaviour. |
| `default/offline-single-player` (any game, mode declared offline single-player) | `noncompetitive_only` | **Internal** | Sightline's judgement. A game-specific entry always takes precedence (for example, VALORANT's practice range stays post-match only). | Product/legal sign-off. |

## Adding or changing an entry

1. Read the publisher's current terms, EULA, third-party application or
   anti-cheat policy, and any esports rules. Quote the exact passage in
   `sources[].excerpt`, give the URL, and set `verification` to `direct` only
   if a person read the page.
2. Choose the most conservative status the sources support. Absence of a
   prohibition is not permission: use `needs_publisher_review`.
3. Set `reviewedAt` and `reviewer`. The registry validator rejects:
   - an `approved_for_scope` entry without a `scope`;
   - a `publisher` basis without sources;
   - an `internal` basis without a `rationale`;
   - live approval for a real game that rests on an internal decision rather
     than publisher material.
4. Run `npm test`.
