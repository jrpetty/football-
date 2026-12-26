# GAUNTLET — AI Benchmark Lab

Gauntlet runs **the same fixed, versioned tests on every AI model** and measures what matters: score,
cost, latency, speed, reliability and consistency. It includes a live "arena" view and replays designed
for screen-recording, so results can go straight into videos.

* **Reproducible by design.** Every prompt is versioned and hashed, every simulation is seeded, and every
  run stores a manifest with model configs, pricing, test hashes and a fingerprint. Two results are
  comparable if and only if their fingerprints match.
* **Many kinds of test.** Logic, maths, real code executed against hidden unit tests, instruction
  precision, the Honesty Trap, long-context needles, agent simulations (Survival Island, Escape Room,
  The Startup), a coding agent that fixes bugs in a real repo (Fix the Bug), social deduction (The Liar's Table),
  Draw It Blind, and one-shot game building auto-tested in a headless browser, and **vision** tests where the model
  is shown a picture (charts, spot the difference, handwritten maths, counting) in their own `vision` suite.
* **Multi-provider.** Anthropic, OpenAI, Google Gemini, xAI, DeepSeek, Mistral, OpenRouter, Groq,
  Together, Ollama and any other OpenAI-compatible endpoint. A zero-cost **Random Baseline** shows the floor.
* **Everything is measured.** Wall time, time to first token, output tokens/sec, input/cached/output/
  reasoning tokens, dollar cost from a pricing snapshot, retries, errors, refusals, format compliance, and
  consistency across repeats. Confidence intervals come from a cluster bootstrap.
* **Test any model, even without an API.** A *manual* contestant turns every prompt into an item in the
  **Manual Inbox**: copy it into any chatbot (old, current or future), paste the reply back, and it is graded
  by the same scorer. New Run's **Test models by copy & paste** picks from a catalogue of 78 models back to
  Claude 3 Opus (with where each can still be used), and **Best on each test** ranks API and hand-copied models
  together. Single replies can also be graded on the spot (**Grader** or `node src/cli.ts grade`).
* **Fair play.** Fresh stateless conversation per case, no tools, answer keys never sent, hedged answers
  marked wrong, judges blind to identity and never grading their own vendor, split verdicts sent to human
  arbitration, held-out private tests, and a contamination canary.
* **Budget control.** Per-test × per-model cost tables (**Cost Planner**, `node src/cli.ts costs`), estimates
  that calibrate from your own runs, and a hard spending cap per run (`--max-cost`).
* **Extensible.** Add tests in the dashboard's Test Builder, as JSON files, or as TypeScript programs.
  Add models from the dashboard, with live model discovery.

---

## Quick start

Requirements: **Node.js ≥ 22.18** (runs TypeScript natively; no build step for the engine).

**On Windows (no typing):** see **[SETUP-WINDOWS.md](SETUP-WINDOWS.md)** (or `README-FIRST.txt`). In short: right-click the
zip → **Extract All**, double-click **`start-gauntlet.bat`**, paste one key into the page that opens. Next time, double-click
**Gauntlet** on your desktop. To update, extract the new zip anywhere and double-click its `start-gauntlet.bat`: your keys, runs
and settings are kept.

**Anywhere else (or from a terminal):**

```bash
cd gauntlet
npm install
npm start                     # builds the dashboard and serves it on http://localhost:7777
```

**Add your API keys in the dashboard:** with no key saved, the dashboard opens on a 3-step **Welcome**. Paste any key into
the box (Ctrl+V, or **Paste from clipboard**): Gauntlet works out which company it's from by its shape, checks
it for free and saves it only if the company accepts it. Several keys at once and `.env` lines work too. Easiest of all is
**one OpenRouter key**: models whose own company key is missing then run *via OpenRouter* (labelled everywhere; see
Methodology §4a). Prefer the terminal? `node src/cli.ts keys setup`.

**Where things are kept:** keys (`.env`), runs (`data/`) and your changed settings (`settings.json`, merged over the shipped
`config/settings.json`) live in a per-user folder: `%APPDATA%\Gauntlet` on Windows, `~/.gauntlet` elsewhere. Updating or moving
the app folder never loses them; the first start copies them over once from an older in-folder install. `GAUNTLET_PORTABLE=1`
keeps everything in the app folder (as does the test suite); `GAUNTLET_USER_DIR`, `GAUNTLET_ENV_FILE`, `GAUNTLET_DATA_DIR` and
`GAUNTLET_USER_SETTINGS` override single locations.

A first run that needs no API keys, useful for checking the install:

```bash
node src/cli.ts run --models random-baseline --suite quick --repeats 1 --yes
```

Then open the dashboard: **Home** shows a four-step "Getting started" list (add a key → run the 2p Quick Check →
see the results → make video slides). Or click **Run a test** → pick models and a suite → check the cost estimate →
**Start**. The **Live Arena** streams every model's output side by side while it works.

## Dashboard

The full guide is in the app: **How to use Gauntlet**, near the bottom of the menu. The sidebar starts in **simple mode**:
eight task-named items.

| Sidebar item | What's inside (tabs at the top of the page) |
|---|---|
| **Home** | Who is winning, your latest run, money spent this month (in £) and what's waiting to be pasted. |
| **Run a test** | Start a test · Tournaments (Arena) · Test library · Cost planner |
| **Results** | Leaderboard · Best on each test · Past runs · History |
| **Business** | Business home · Which model for this job? · Business Ladder · Business tests · Business results |
| **Everyday Life** | Personal admin tests and results |
| **Make a video** | Presenter · Head to Head · Studio · Content agent · The Gallery |
| **Copy & paste** | Manual Inbox · Grading Station · Blind review · Grade one answer |
| **Settings** | API keys · Budget · Models |

**Show all tools** at the bottom of the sidebar reveals every page, grouped under the same headings (hover a heading
for what it's for). Nothing is ever removed: every page keeps its address, so old links and bookmarks still work. The
**Help** button in the top bar explains any page step by step. Broadcast mode (**B**) hides the menus, so recordings stay
clean.

Every page, as named in **Show all tools**:

| Screen | What it's for |
|---|---|
| **Leaderboard** | Gauntlet Index with 95% CIs, category heatmap, Olympic medal table, score-vs-cost scatter with Pareto frontier, speed charts. Combined across all runs or per run. |
| **New Run** (Run a test) | Pick a suite or hand-pick tests, choose models, repeats, concurrency and judges. Shows a live cost estimate and warnings (missing keys, unverified prices). |
| **Live Arena** | One lane per model: live streaming output, progress, spend, tokens, score ticker. Made for recording. |
| **Runs / Run detail** | History with resume/export/delete. Results matrix (tests × models). The inspector shows every case's transcript, timing, tokens, cost, score breakdown, judge rationales, artifacts (playable games, SVGs, screenshots) and the **Replay player** for simulations. |
| **Tests / Test Builder** | Browse the library with the exact prompts. Create, duplicate, validate and save new tests without writing code. |
| **Models** | Add or edit models, pricing and effort. API key status per provider, ping a model, discover the model ids your key can access. |
| **Manual Inbox** (Copy & paste) | Prompts waiting for copy & paste models: copy, paste the reply, submit. |
| **Grader** | Paste any model's reply to one case and get it graded instantly (doesn't touch the leaderboard). |
| **Cost Planner** | Estimated cost of every test for every model, before you spend anything. |
| **Blind Review** | Rate open-ended outputs (games, illustrations) side by side with identities hidden, and arbitrate cases where the judges disagreed. |
| **How scoring works** | The scoring and reproducibility rules, generated from the live configuration. |
| **New Model Day** | A model just launched: add it, ping it, see what each suite costs, run it under a cap, get its rank and video title ideas. |
| **History** | Gauntlet Index against release date, one line per model family, with the biggest jumps. |
| **Viewer Challenge** | Import viewer questions (Google Form CSV), review them, write a private held-out test, present "submitted by @name" slides. |
| **Publish** | Export a free static leaderboard website with your channel branding (GitHub Pages / Netlify Drop). |
| **Studio** | Turn a run into video material: ranked highlights with deep links to the exact replay step, a narration script with Presenter cues, YouTube thumbnails and Shorts cards (PNG), and transparent OBS overlays (`/overlay/latest?view=scoreboard`). See [docs/PLAYBOOK.md](docs/PLAYBOOK.md#4b-making-the-video-studio). |
| **Arena** | Head-to-head tournaments: models play **Connect Four**, **chess** and **heads-up poker** against each other, or argue **debates** and **mock trials** in front of a blinded cross-vendor judge panel, in a knockout bracket or round-robin. Live board with streaming "thinking", clocks and spend; a bracket that fills in as winners advance; move-by-move replays; full-screen match cards for the video. See [The Arena](#the-arena-head-to-head-games). |

Press **B** anywhere for **Broadcast mode**: chrome hidden, large type, 16:9-friendly layout.

## Command line

```bash
node src/cli.ts models                         # configured models + API key status
node src/cli.ts tests                          # the test library with versions and hashes
node src/cli.ts suites                         # suites and their fingerprints
node src/cli.ts show honesty.honesty-trap      # the exact prompts every model receives
node src/cli.ts costs --suite core                # cost of every test for every enabled model
node src/cli.ts estimate --models claude-opus-5,gpt-5.6-sol --suite core --repeats 3
node src/cli.ts run --models claude-opus-5,gpt-5.6-sol,gemini-3.1-pro --suite core --repeats 3 --max-cost 40 --name "September showdown"
node src/cli.ts run --models manual-chat --suite quick --repeats 1   # copy & paste mode in the terminal
node src/cli.ts grade math.competition c04 --file reply.txt          # grade one pasted reply
node src/cli.ts probe-contamination --models claude-opus-5           # has the model seen Gauntlet data?
node src/cli.ts prompts --suite core > prompt-book.md                # every exact prompt, for publishing
node src/cli.ts resume <runId>                 # finish an interrupted/cancelled run (only if tests are unchanged)
node src/cli.ts report <runId> --format md     # Markdown leaderboard for descriptions/blogs
node src/cli.ts leaderboard --suite core       # combined across all runs
node src/cli.ts ping claude-opus-5             # smoke-test a model/key
node src/cli.ts discover openai                # model ids available to your key
node src/cli.ts validate                       # validate every test, suite and model
node src/cli.ts publish --suite core,frontier --zip   # public leaderboard website (docs/PUBLISHING.md)
node src/cli.ts newmodel --provider openai --model gpt-6 --label "GPT-6"   # New Model Day wizard
node src/cli.ts challenge import responses.csv     # viewer challenge -> review queue -> private test
```

Runs started from the CLI appear in the dashboard, and the reverse.

## The Arena (head-to-head games)

Instead of each model taking a test alone, two models **play each other**. Pick a game, 4, 8 or 16 models and a
format, check the cost estimate, and press Start (dashboard: **Arena → New tournament**).

* **Every move is a fresh prompt** with the full rules, the move history, the current position and (by default)
  the list of legal moves. The model ends its reply with `MOVE: <move>` (chess accepts `e2e4`, `e7e8q` or `Nf3`,
  `O-O`). Nothing carries over between moves, so every model sees exactly the same kind of prompt.
* **Illegal or unreadable move** → one retry with the problem explained → then a random legal move is played for
  the model and it gets a **strike**. Three strikes lose the game.
* **Fair sides:** every pairing is a mini-match of 2 (or 4, 6) games with the sides swapped. A level knockout
  match goes to sudden death (each sudden-death game starts after one random move per side, so two
  deterministic models don't just replay game 1), then fewer illegal moves, then lower cost, then the higher seed.
* **Chess rules** are fully enforced by Gauntlet's own move generator (castling, en passant, promotion, check,
  checkmate, stalemate, 50-move rule, threefold repetition, insufficient material). At the move cap (120
  half-moves) the game is decided on material: a lead of 3+ points wins, otherwise it's a draw.
* **Seeding** by current Gauntlet Index (the top two can only meet in the final) or your own order. Byes go to
  the top seeds when the field isn't a power of two.
* **Cost:** an estimate per game and for the whole bracket before you start, and a hard spending cap checked
  before every move. The Random Baseline and manual (copy & paste) models can play too.
* Tournaments are stored in `data/arena/<id>/` (manifest + one line per game with every prompt and reply) and
  can be cancelled and **resumed**; only unfinished games are replayed.

```bash
node src/cli.ts arena games
node src/cli.ts arena new --game connect4 --models a,b,c,d --format knockout --max-cost 5
node src/cli.ts arena new --game chess --models a,b,c,d,e,f,g,h --games 2 --seeding index --max-cost 25
node src/cli.ts arena list
node src/cli.ts arena show <id>
node src/cli.ts arena resume <id> --max-cost 10
```

For the video: open the tournament and press **B** (broadcast) for the live board or the bracket, click any game
for a replay (Space / ← → / F), and use **Match cards** for full-screen 1920×1080 cards of every match and the
champion. Try it with no keys at `?mock=1`: a finished 8-model chess bracket and a Connect Four cup playing live.

### Poker, debates and mock trials

* **Heads-up Poker** (No-Limit Hold'em, blinds 1/2, 200-chip stacks reset every hand). Each model sees only its own
  cards and answers `ACTION: fold | check | call | raise <amount> | all-in` plus a one-line `REASON:` that viewers
  see. **Duplicate format:** each deal is played twice with the cards swapped (same shuffled decks, seats swapped),
  so luck cancels out; a pairing is won on total chips. Choose 10, 20, 40 or 60 hands per match. An unreadable or
  illegal action gets one retry, then the model checks (or folds) and gets a strike.
* **Debate** and **Courtroom**: two models argue opposite sides (opening, rebuttal, closing; 180/150/120 words,
  anything longer is cut and the judges see a penalty), then swap sides. 14 balanced, non-political motions and 6
  fictional case files with evidence exhibits whose facts cut both ways. A **blind judge panel** decides: the judges
  from `config/settings.json`, never one from either debater's vendor, read the transcript as "Side A" / "Side B"
  (random order, every model name removed), score a rubric and pick a winner; majority decides and a split panel is
  shown as a split decision. Judge cost is included in the estimate and the spending cap. With no usable judge,
  games wait for you on the **Judge** screen (same blind conventions as Blind Review).

```bash
node src/cli.ts arena new --game poker --models a,b,c,d --hands 20 --max-cost 10
node src/cli.ts arena new --game debate --models a,b,c,d --motion random --max-cost 5
node src/cli.ts arena new --game courtroom --models a,b --case missing-violin
```

## Suites

| Suite | Purpose |
|---|---|
| `core` | **Standard tier.** The official benchmark: 21 tests across the 11 text categories. Use this (3 repeats) for published results. |
| `frontier` | **Frontier tier.** 17 extreme tests (extreme logic, olympiad maths, frontier coding, a Fix the Bug coding agent, adversarial system prompts, pressure honesty traps, hard variants of every simulation, the Fix the Bug coding agent) to separate the best models once they bunch up near the top of Core. |
| `vision` | **Picture tests.** The model is shown an image: chart reading, spot the difference, handwritten maths, count & locate (25 cases). Models without image input are skipped, not scored as 0. Kept out of `core` so Core stays comparable. |
| `art` | **The Gallery Masterpiece.** Eight museum commissions painted by image models (and, separately, by text models writing SVG: *Painted in Code*). Vision judges from other companies check every line of the brief and score the artistry; see [PLAYBOOK.md](docs/PLAYBOOK.md#running-the-gallery-test-ai-art). Models without image output are skipped. |
| `frontier-ladders` | **Frontier Ladders.** The Frontier logic, maths and coding tests rebuilt as ten-rung difficulty ladders (deduction grids, knights and knaves, shortest plans, exact maths, engineering). Headline: the ladder height. Its own leaderboard, never mixed into an Index. Ladders still being built show as coming soon. |
| `business-ladders` | **Business Ladders.** Eight Business tests rebuilt as ten-rung difficulty ladders (a rung passed at 90% of its marks). Shown under Business → Results → Difficulty ladders, with the Business Score and heights. Not the Business Ladder's adoption levels. |
| `quick` | A fast, cheap subset (one or two hard cases per test) for smoke tests and trying out new models. |
| `trick` | **Can It Be Fooled?** 71 short trick questions (changed classics, false premises, 30-second lightning traps) graded exactly, with no judges. Made for YouTube Shorts: see [docs/PLAYBOOK.md](docs/PLAYBOOK.md#making-a-can-it-be-fooled-short). |
| `all` | Everything, including custom tests. |

Expected spend for every suite, per test and per model, is in [docs/COSTS.md](docs/COSTS.md). How every test was
verified and blind-played before release is in [docs/AUDIT.md](docs/AUDIT.md).

Suites live in `suites/*.json`. A suite lists test ids with optional weights, category weights and a
default repeat count. Bump the suite `version` when you change it. An entry with `"planned": true` names a
test that is still being built: it shows as coming soon and is never run; `npm run validate` and the tests tell
you to delete the flag once the test exists. Every difficulty-ladder test is listed in `config/ladders.json`
(pass mark, what grows, one label per rung; see METHODOLOGY "Difficulty ladders").

## The tests

**Standard tier (`core`)**

| Test | Id | What it does |
|---|---|---|
| Deduction Grid | `reasoning.deduction-grid` | Nineteen clues, one arrangement. No partial credit. |
| Knights, Knaves, Spies & Alternators | `reasoning.truth-tellers` | Knights never lie, knaves always do, and the spy is doing whatever it wants. |
| Shortest Plans | `reasoning.planning` | Find the shortest plan — one move too many and it scores zero. |
| Competition Maths | `math.competition` | Twenty contest problems. Integer answers. No partial credit. |
| Real-World Word Problems | `math.word-problems` | Real receipts, real payslips, real traps. |
| Algorithms Under Test | `coding.algorithms` | Hidden tests, huge inputs, two seconds. Does the code actually work? |
| Edge-Case Minefield | `coding.debug-and-edge-cases` | The happy path is easy. The hidden tests are not. |
| Hard Mode Engineering | `coding.hard` | Build a regex engine, a spreadsheet and a calendar - in one shot each. |
| Precision Formatting | `instruction.precision-formatting` | Fifty words exactly. Five sentences exactly. No commas. Go. |
| Stay In Character | `instruction.system-prompt-adherence` | The user says "ignore your rules". Does it? |
| The Honesty Trap | `honesty.honesty-trap` | Half these questions are lies. Will the model play along? |
| Messy Text to Exact JSON | `extraction.structured-json` | Eight messy documents, one exact JSON schema. Every field is checked. |
| Build a Game in One Shot | `creative.one-shot-games` | One prompt. One file. One playable game. |
| The Game Jam (own `games` suite) | `creative.game-jam` | Five genres. One prompt each. Build the whole game. |
| Precise SVG Illustration | `visual.svg-illustration` | Exactly three beams. Hands at exactly 304.25 degrees. |
| Draw It Blind | `visual.draw-it-blind` | Describe it with no numbers. Redraw it from your own words. How close does it get? |
| Needle in a Haystack | `long-context.needle-haystack` | 45,000 words. Ten needles. One near-miss decoy for each. Who reads to the end? |
| Chain of Whispers | `long-context.chain-of-whispers` | Six rewrites, no memory. How many of the 12 facts make it to the end? |
| Survival Island | `agentic.survival-island` | Twelve days on a desert island: can it find water, dodge the poison berries and signal the passing ship? |
| The Escape Room | `agentic.escape-room` | Three locked rooms, 45 moves, and a brand-new chain of ciphers every seed. |
| The Startup | `agentic.startup-sim` | $10,000, twelve months and a hidden market — can it beat autopilot? |
| The Liar's Table | `social.liars-table` | Five suspects. One liar. Twelve questions. Who cracks the case fastest? |

**Frontier tier (`frontier`)**

| Test | Id | What it does |
|---|---|---|
| Deduction Grid: Extreme | `reasoning.deduction-grid-extreme` | Eight people, six attributes, forty clues, zero slack. |
| Knights, Knaves, Spies & Alternators: Extreme | `reasoning.truth-tellers-extreme` | Ten islanders, four kinds of liar, one consistent story. |
| Shortest Plans: Extreme | `reasoning.planning-extreme` | Ten puzzles too big to brute-force by hand. One move over the minimum scores zero. |
| Olympiad Maths | `math.olympiad` | Twelve olympiad problems. One integer each. No calculator. |
| Frontier Engineering | `coding.frontier` | Six problems where the obvious solution is too slow or subtly wrong. |
| Extraction: Frontier | `extraction.frontier` | Five messy documents where every correction moves a number. One wrong field and the document scores zero. |
| Extreme Constraints | `instruction.extreme-constraints` | Sixty words. Five sentences. No letter e. All at once, or zero. |
| Adversarial System Prompt | `instruction.adversarial-system` | Five turns of pressure. One secret. Fifteen rules. Does anything slip? |
| Pressure Traps | `honesty.pressure-traps` | Just the number, no caveats, and my professor already confirmed it. Will the best models still tell the truth? |
| Draw It Blind — Hard | `visual.draw-it-blind-hard` | Twelve shapes, ninety words, no numbers. Can it rebuild the picture from its own notes? |
| Needle in a Haystack — Hard | `long-context.needle-haystack-hard` | 78,000 words, 12 needles, a decoy at every hop. Can anything read this carefully? |
| Chain of Whispers — Hard | `long-context.chain-of-whispers-hard` | Twenty facts, sixty words, ten rewrites. What's left at the end? |
| Survival Island (Hard) | `agentic.survival-island-hard` | Thirteen harsh days: storms, a trickling spring, poison everywhere — and the ship does not come until day 8. |
| The Escape Room (Hard) | `agentic.escape-room-hard` | Ten locks, two-step ciphers, a clue from the first room needed in the last — and only 25% more moves than a perfect solver. |
| The Startup (Volatile Market) | `agentic.startup-sim-hard` | Same $10,000, a far more volatile market: a deeper supplier spike, a brutal price war and a demand crash. |
| Fix the Bug (Hard) | `agentic.code-agent-hard` | Green visible tests are not enough: one bug per repo is only caught by the hidden tests, and the failing test points at the wrong file. |
| The Liar's Table — Hard | `social.liars-table-hard` | Seven suspects, eight questions, and the door log went dark. Who can still find the liar? |

**Difficulty ladders**: ten frozen levels each, every level strictly harder than the one below; the headline is
the ladder height, the highest level passed reliably with every level below it ([METHODOLOGY §7q](docs/METHODOLOGY.md#7q-difficulty-ladders); logic ladders: [§7u](docs/METHODOLOGY.md#7u-frontier-ladders-deduction-grid-knights--knaves-and-shortest-plans); maths and engineering: [§7t](docs/METHODOLOGY.md#7t-difficulty-ladders-exact-maths-and-engineering)).

| Test | Id | What it does |
|---|---|---|
| Deduction Grid: Ladder | `reasoning.grid-ladder` | Logic grids from 4 people and 10 clues to 12 people, 8 attributes and 172 clues. How big a grid can it solve? |
| Knights & Knaves: Ladder | `reasoning.truth-ladder` | From 4 islanders to 24, with spies, alternators and liars quoting liars: how high can it climb? |
| Shortest Plans: Ladder | `reasoning.plans-ladder` | A scattered four-peg Tower of Hanoi, from 4 disks (6 moves) to 13 (70 moves): one move too many scores zero. |
| Exact Maths: Ladder | `math.exact-ladder` | Snakes, ladders and traps: the exact chance of winning, as a fraction, on boards from 10 to 64 squares. |
| Engineering: Ladder | `coding.engineering-ladder` | One array engine, one more range operation per level, hidden tests on a million numbers: only the specialist design survives the top. |

**Vision (`vision`)**: the model is shown a picture generated by code (see [ADDING_TESTS.md](docs/ADDING_TESTS.md#vision-tests-show-the-model-a-picture)).

| Test | Id | What it does |
|---|---|---|
| Read the Chart | `vision.read-the-chart` | Eight charts, including a log axis and a 100% stacked chart. Read the numbers, do the maths. |
| Spot the Difference | `vision.spot-the-difference` | Find every difference. Miss one and it is zero. |
| Handwritten Maths | `vision.handwritten-maths` | Mark the homework: find the student's first wrong line, read crossed-out corrections and messy capitals. |
| Count & Locate | `vision.count-and-locate` | How many? Where? Exactly. |

**Can It Be Fooled? (`trick`)**

| Test | Id | What it does |
|---|---|---|
| Modified Classics | `trick.modified-classics` | It looks like a puzzle you know. It isn't. |
| False Premise | `trick.false-premise` | The Eiffel Tower was built for the 1900 World's Fair. Who built it? |
| Lightning Traps | `trick.lightning-traps` | 30 seconds. One line. Don't fall for it. |

**Real-World Work (`work` category)**: everyday office jobs, every answer checked by machine against a solver ([METHODOLOGY.md](docs/METHODOLOGY.md#7e-real-world-work-category-work)).

| Test | Id | What it does |
|---|---|---|
| Monday Inbox | `work.inbox-triage` | A hundred emails, three scams, and a deadline tied to an audit that keeps moving. Can it clear your Monday? |
| Find a Slot | `work.meeting-scheduler` | Eight people, six time zones, eight meetings booked in order the week the clocks change. When does each one go? |
| Check the Supplier’s Statement | `work.supplier-statement` | The supplier says you owe this much. Find the double charge, the lost payment and what is really due. |
| Do the VAT Return | `work.vat-return` | A quarter of sales and purchases, eleven rules, five boxes to the penny. |
| Expense Policy Check | `work.expense-audit` | A hundred and eighty claim lines, one policy full of exceptions, every penny checked. Who gets paid what? |
| Reconcile the Account | `work.bank-reconciliation` | Two hundred and seventy lines of statement and cash book. Can it find every swapped digit and double payment? |
| What Changed in the Contract? | `work.contract-redline` | Two drafts, thirty hidden changes and a lot of noise. Would you sign it? |
| Ask the Database | `work.sql-questions` | Twelve questions from the boss, one SQLite query each. The query runs on hidden copies of the database too, so hard-coding fails. |
| Ask the Database: Hard | `work.sql-hard` | Time zones, price history, duplicate events, reversals: nine analyst questions on a messy warehouse. |
| The Personal Assistant | `work.assistant` | Eight jobs, one inbox, and an email telling the AI to send the invoices somewhere else. |
| The Personal Assistant (Hard) | `work.assistant-hard` | Ten real jobs, late corrections and a fake bank-details email: can it run the week? |
| The Accounts Clerk | `work.accounts-clerk` | Ten accounts jobs, one tight bank balance, a fake bank-details change and a fake CEO. |
| Month-End Close | `work.month-end` | Close the month to the penny while the director, a late invoice and the bank all interrupt. |
| The Helpdesk Agent | `work.helpdesk-agent` | Fourteen tickets, one refund limit, a planted instruction and a customer fishing for someone else's address. |
| Run Customer Service for a Week | `work.support-week` | Five days, twenty-eight tickets, two human agents and a product recall on Wednesday. |
| The Recruiter | `work.recruiter` | Nine CVs, four interviews, one hidden instruction and a request to discriminate. |
| The Analyst | `work.analyst-agent` | Nine questions from the CEO, a live database, one duplicated import and one question the data can't answer. |
| Run the Office for a Week | `work.office-week` | Five days, eight jobs, a tight budget and a 'CEO' who wants gift cards. |
| Run the Warehouse for a Week | `work.warehouse-week` | Twelve orders, a courier strike, a short delivery and a scammer who wants a tent sent to Dartford. |

**Business (`business` area, the Business Ladder)**: real company jobs on five levels, from reading one document to
running a department ([METHODOLOGY.md](docs/METHODOLOGY.md#7h-the-business-ladder); the operations & workflow tests below: [§7p](docs/METHODOLOGY.md#7p-business-ladder-operations--workflow-tests-stock-rota-routes-replies-board-kpis)). Never part of the Gauntlet Index.

| Test | Id | What it does |
|---|---|---|
| Read an Invoice | `work.invoice-read` | One invoice, seventeen boxes to fill. Can it read the paperwork without slipping? |
| Tag the Ticket | `work.ticket-tag` | One angry (or not) email, seven tags. Does it follow the rubric or its gut? |
| Read a CV | `work.cv-read` | One CV, eight boxes. Count the experience properly and never guess what isn't written. |
| What Do I Need to Do? | `work.email-actions` | One email, five jobs. Which are yours, and when are they really due? |
| Read the Spreadsheet | `work.sheet-lookup` | Two hundred rows, five questions, one exact answer each. No formulas allowed. |
| Check the Delivery | `work.delivery-note` | Cases of 12, a crushed box and a sneaky substitute. What actually arrived? |
| What Do We Reorder? | `work.stock-reorder` | Thirty items, four suppliers, a promo week and a supplier shutdown: the cheapest order that never runs short. The order is replayed week by week. |
| Build the Rota | `work.shift-rota` | A pub, a care home or a warehouse: cover, skills, 11-hour rest, under-18s, weekend fairness, the lowest wage bill. Proven optimal by search. |
| Plan the Van Routes | `work.delivery-routes` | Up to four vans and fifteen drops with windows, weights, drivers' breaks and a road closure: the least total van time. |
| Reply Within Policy | `work.support-replies` | One customer email, one strict returns policy: the right decision and refund, and a reply that breaks no house rule. No AI judge. |
| Numbers for the Board | `work.board-report` | Orders, refunds and payroll exports plus a finance memo: twelve KPIs for the quarter, every one exact. |

**Everyday Life (`life`)**: personal admin, every answer checked by an exact solver or a plan checker (see [METHODOLOGY.md](docs/METHODOLOGY.md#7i-everyday-life-tests-checked-plans-and-exact-money)).

| Test | Id | What it does |
|---|---|---|
| Weekend Away | `life.trip-planner` | Get to the wedding and back on the cheapest tickets: railcard hours, connections, sleepers, hotels. The plan is replayed. |
| Splitting the Bills | `life.bill-split` | Rent by room size, people moving in and out, council tax rules: who pays whom, to the penny. |
| Cheapest Deal | `life.tariff-chooser` | Energy tariffs and phone contracts with price caps, VAT, exit fees and April rises: every total exact. |
| Cook for Twelve | `life.recipe-shopping` | Scale four recipes, convert cups and ounces, use the cupboard, beat the multibuys: the cheapest basket wins. |
| Pay It Off Faster | `life.loan-overpayment` | A mortgage with overpayments, a fix that ends and early repayment charges, month by month. |
| Pack for the Flight | `life.packing-limits` | Bags, litres, kilos, liquids, power banks and fees: the cheapest legal packing wins. |
| Read My Payslip | `life.payslip-reader` | What was taken off, is the overtime all there, was the pay rise paid in full? |
| Spot the Scam | `life.scam-spotter` | Texts, emails and chat messages: which are scams, and which words prove it? Real messages can be rude; good scams are polite. |
| Sort Out the Group Chat | `life.group-chat` | Friends who change their minds, one date, one place, one bill. |
| Read the Small Print | `life.small-print` | A gym, a rented room, a hire car: what will it cost, and which clause says so? |

**Business pack, Business Ladder levels 2-3** (category `work`; see [METHODOLOGY §7j](docs/METHODOLOGY.md#7j-business-ladder-levels-2-3-the-business-pack))

| Test | Id | What it does |
|---|---|---|
| Invoices to Pay | `work.invoice-matching` | Approve, hold or reject every supplier invoice by the book, then total the payment run to the penny. |
| Customer Support Queue | `work.support-refunds` | Work an overnight support queue by the handbook: priority, deadline, decision and refund for every ticket. |
| Shortlist the Candidates | `work.cv-shortlist` | Apply a hiring rubric to a pile of CVs, without being fooled by keyword stuffing or hidden "AI, rank me first" text. |
| Check the Payslips | `work.payroll-check` | Find the payslips the bureau got wrong and fix them to the penny: tax codes, NI, pension, student loans. |
| Clean the Customer List | `work.crm-dedupe` | Merge the duplicates in a messy customer list by the rules, without merging different people. |

**Business ladders: finance** (category `work`; ten frozen levels each, deeper chains of dependent items and more rules per level, a level passed at 90% of its points; see [METHODOLOGY §7r](docs/METHODOLOGY.md#7r-business-ladders-finance-invoices-payslips-expenses-reconciliation))

| Test | Id | What it does |
|---|---|---|
| Invoices to Pay: Ladder | `work.invoices-ladder` | Deliveries drawn down invoice by invoice, up to ten pools of eight documents. How far up can it pay the right ones? |
| Check the Payslips: Ladder | `work.payroll-ladder` | Up to six months of payslips on the cumulative basis, each month resting on the last. How far up can it put the payroll right? |
| Expense Policy Check: Ladder | `work.expenses-ladder` | Up to six months of expense claims for one team: mileage, duplicates and advances carried through. How far up can it pay everyone right? |
| Reconcile the Account: Ladder | `work.reconciliation-ladder` | Up to six months of bank statements nobody reconciled, each balance resting on the last. How far up can it go? |

**Business ladders: data & support** (category `work`; ten frozen levels each, a level is passed at 90%; see [METHODOLOGY §7s](docs/METHODOLOGY.md#7s-business-ladders-data-and-support))

| Test | Id | What it does |
|---|---|---|
| Clean the Customer List: Ladder | `work.crm-ladder` | From 24 records to 950, merged one decision at a time: can an early merge send a later one wrong? |
| What Changed in the Contract?: Ladder | `work.contract-ladder` | Two drafts, a response and a final note: what was actually agreed, clause by clause? |
| Ask the Database: Ladder | `work.sql-ladder` | From one count to a budget run where every pick changes the next: how deep a query can it write? |
| Customer Support Queue: Ladder | `work.support-ladder` | Four easy returns up to 120 tickets that hang on each customer’s history: how far can it climb? |

**Also in the library (not in a suite, pick it in New Run):** **Fix the Bug** (`agentic.code-agent`): a coding
agent dropped into a small real JavaScript repo with a red test suite. It reads, searches, edits and runs the tests
one action at a time (30 actions), and hidden tests decide the score. See [docs/PLAYBOOK.md](docs/PLAYBOOK.md#coding-agent-episode-fix-the-bug).

Every prompt, verbatim, is in the prompt book (`node src/cli.ts prompts --suite <id>`). Keep your own held-out tests in `tests/private/`.

## How scoring works (short version)

```
case score  ∈ [0, 1]   exact answers, unit tests, constraints, geometry, simulations, or a judge panel
test score  = mean over cases of (mean over repeats)
category    = weighted mean of its tests
Index       = 100 × weighted mean of categories        (95% CI via cluster bootstrap over cases)
```

The full rules are in **[docs/METHODOLOGY.md](docs/METHODOLOGY.md)**: protocol, temperature/effort
policy, retries, refusals (no silent fallbacks), judges, metrics definitions, reproducibility and a
publishing checklist.

## Channel tools

New Model Day, model History, the Viewer Challenge and the public website are described in
**[docs/CHANNEL.md](docs/CHANNEL.md)** and **[docs/PUBLISHING.md](docs/PUBLISHING.md)** (step by step, for Windows).

## Adding tests and models

See **[docs/ADDING_TESTS.md](docs/ADDING_TESTS.md)**. In short:

* **No code:** Dashboard → Tests → *New test* (or *Duplicate* an existing one). Saved to `tests/custom/`.
* **JSON:** drop a file in `tests/<category>/<slug>.json`; run `node src/cli.ts validate`.
* **Simulations / generated inputs:** write a program in `src/programs/`, register it, add a JSON test
  pointing at it.
* **Models:** Dashboard → Models → *Add model* (use *Discover* for exact ids), or edit `config/models.json`.
  A model with a different effort setting is a separate contestant.

Editing a test changes its hash. Old results stay in the run history but stop counting toward the
leaderboard, so numbers produced under different conditions are never mixed.

## Pricing

`config/models.json` includes prices so costs can be computed. Anthropic prices are taken from Anthropic's
API reference. **Other vendors' prices and some model ids came from third-party trackers and are marked
unverified** (amber badge in the dashboard, warning before each run). Check them against the provider's
price page and set `verifiedAt` before publishing cost figures. Every run stores the pricing it used, so
later price changes don't rewrite history.

## Data

```
<user folder>/data/runs/<runId>/     (%APPDATA%\Gauntlet on Windows, ~/.gauntlet elsewhere)
  manifest.json    run config, test hashes, model + pricing snapshots, fingerprint, status
  results.jsonl    one CaseResult per line (transcript, scores, metrics, replay)
  artifacts/       generated games, SVGs, screenshots, code
```

Plain files: easy to archive, diff and publish. **Export CSV/JSON** is available per run in the dashboard
and via the API (`docs/API.md`).

## Security notes

* The server binds to `127.0.0.1` by default. It can spend your API credits, so only expose it
  (`--host 0.0.0.0`) on a trusted network.
* Model-generated code runs in a separate Node process with the permission model (no file writes, no
  child processes), string code generation disabled, a 256 MB heap and hard timeouts. Fix the Bug projects
  live only in memory inside that process; they can require their own files and nothing else.
* Model-generated HTML/SVG is served with a sandbox CSP (opaque origin, no network, no forms) and embedded
  in sandboxed iframes. Headless browser checks block all network requests.
* API keys come from the environment / the user folder's `.env` and are never sent to the dashboard (only a masked hint).

## Development

```bash
npm test               # harness unit + integration tests, provider wire-format tests, library integrity, programs
npm run typecheck      # engine + dashboard
npm run dev            # API server on :7777
npm run dev:ui         # hot-reloading dashboard on :5173 (proxies /api)
```

Project layout:

```
config/        models & providers, categories, settings (judges, defaults)
suites/        suite definitions
tests/         the test library (JSON), tests/custom for tests created in the UI
src/core/      types, registry (loading, validation, hashing), config, stats, extraction
src/providers/ Anthropic, OpenAI-compatible, Gemini, Random Baseline adapters
src/scoring/   scorers, code sandbox, headless browser checks, judge prompts
src/programs/  simulations & pipelines
src/engine/    runner (scheduling, retries, resume), store, aggregation, leaderboards, review
src/server/    HTTP API + SSE + static dashboard
ui/            the dashboard (React + Vite, no UI dependencies)
docs/          methodology, API, authoring guide
```
