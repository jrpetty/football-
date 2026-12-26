# How Gauntlet should look

One idea: **the app is quiet so the contestants can be loud.** Everything Gauntlet itself draws (menus, buttons,
cards, labels) is ink on graphite, or ink on paper in the light theme. Strong colour is reserved for the AI
models taking part and their scores. When someone glances at a screen, the colour takes them to the result.

## Rules

1. **Colour means something.** A model's colour marks that model (badge, bar, the category it won). Green, amber
   and red mark right, partly right and wrong. Gold is the Business area, rose is Everyday Life, medals are
   medals. Nothing else is coloured: no tinted icon tiles, no rainbow category cells, no coloured borders for
   decoration. `--accent` is ink (white on dark, black on light), used for the one filled button and the
   current tab.
2. **Results first.** The top of a page answers the question the page is for. Setup details (fingerprints, commit,
   protocol, environment, settings) go in a closed "Run details" style disclosure at the bottom.
3. **One layer of boxes.** A card holds content; it does not hold more bordered cards. Inside a card separate things
   with space, a hairline (`--border`) or a flat `--surface-2` fill. Never a border and a fill and a shadow together.
4. **Few words.** A page has a title and at most one short subtitle sentence. No label above the title that repeats
   the tab. Longer explanations live in the Help panel, a tooltip or a closed `<details>`. If a sentence tells
   the reader what they can already see, delete it.
5. **Sentence case.** No all-capitals labels and no wide letter-spacing.
6. **Readable.** Body text is 15px, the smallest text is 12px (0.8rem). Long text sits at 70 characters or less per line.
7. **One filled button per view.** Everything else is a quiet button (`.btn`), or a ghost one (`.btn.ghost`).

## Type

* `--font-sans` (Inter) for reading. Weights 400, 550 and 650.
* `--font-display` (Archivo) for headings, model names at large sizes and every big figure. Figures add
  `font-stretch: var(--num-stretch)` and `font-variant-numeric: tabular-nums` so they line up like a scoreboard.
* `--font-mono` only for things that are really code: ids, hashes, answers in code, terminal output.

## Shape, space and movement

* Radii: `--r-sm` 6 for chips, `--r-md` 8 for buttons and inputs, `--r-lg` 12 for cards. Pills only for people-like tags.
* Spacing comes from `--s-1` … `--s-8` (4 to 64px). Blocks on a page sit 24px apart; inside a card use 16 or 24px.
* No glows, gradients, blurs, tinted shadows, or stripes down the side of a card.
* Movement only when something changes (a bar filling, a drawer opening). Nothing loops except the "live" dot.

## Checks for every screen

Dark, light, phone (390px, no sideways scroll, 44px tap targets) and Broadcast. Text contrast at least 4.5:1.
"Demo data" labels always stay visible.
